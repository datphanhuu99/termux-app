package com.termux.app.suggest;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Overlay strip floating over the bottom of the terminal (just above the extra keys) showing up to 3
 * history suggestions for the current prompt. It never takes layout space, so showing/hiding it never
 * resizes the terminal; it hides itself while the cursor row lies under it.
 */
public final class SuggestionBar {
    private static final String PREFS = "command_suggestions";
    private static final String ENABLED = "enabled";
    private static final String PINS = "pins";
    private static final int MAX = 3;
    private static final int MAX_HISTORY_BYTES = 256 * 1024;
    private static final String REMOTE_HISTORY =
        "tail -n 3000 ~/.zsh_history 2>/dev/null; tail -n 3000 ~/.bash_history 2>/dev/null; true";

    private final TermuxActivity activity;
    private final View scroll;
    private final LinearLayout strip;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, CommandSuggester> cache = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final Runnable refresh = this::refreshNow;
    private String lastShown = "";
    private boolean destroyed;

    public SuggestionBar(TermuxActivity activity, View scroll, LinearLayout strip) {
        this.activity = activity;
        this.scroll = scroll;
        this.strip = strip;
        scroll.setVisibility(View.GONE);
    }

    /**
     * Whether an overlay of {@code barHeightPx} anchored at the bottom of a terminal view of
     * {@code viewHeightPx} would cover the cursor line (cursor at {@code screenRow} relative to the
     * top visible row, lines {@code lineHeightPx} tall).
     */
    static boolean coversCursor(int screenRow, int lineHeightPx, int viewHeightPx, int barHeightPx) {
        if (lineHeightPx <= 0 || viewHeightPx <= 0) return true;
        int cursorBottom = (screenRow + 1) * lineHeightPx;
        return cursorBottom > viewHeightPx - barHeightPx;
    }

    private boolean cursorUnderBar(TerminalEmulator emu) {
        com.termux.view.TerminalView view = activity.getTerminalView();
        if (view == null || view.mRenderer == null) return true;
        int barHeight = scroll.getLayoutParams() != null && scroll.getLayoutParams().height > 0
            ? scroll.getLayoutParams().height : scroll.getHeight();
        int screenRow = emu.getCursorRow() - view.getTopRow();
        return coversCursor(screenRow, view.mRenderer.getFontLineSpacing(),
            view.getHeight() - view.getPaddingTop() - view.getPaddingBottom(), barHeight);
    }

    private SharedPreferences prefs() { return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public boolean isEnabled() { return prefs().getBoolean(ENABLED, true); }

    public void toggleEnabled() {
        boolean on = !isEnabled();
        prefs().edit().putBoolean(ENABLED, on).apply();
        Toast.makeText(activity, on ? R.string.suggest_on : R.string.suggest_off, Toast.LENGTH_SHORT).show();
        update();
    }

    /** Debounced; call on terminal text change or session switch. */
    public void update() {
        if (destroyed) return;
        handler.removeCallbacks(refresh);
        handler.postDelayed(refresh, 150);
    }

    private void hide() {
        lastShown = "";
        if (scroll.getVisibility() != View.GONE) scroll.setVisibility(View.GONE);
    }

    private void refreshNow() {
        TerminalSession session = activity.getCurrentSession();
        TermuxService service = activity.getTermuxService();
        if (!activity.isVisible() || !isEnabled() || activity.isShowingHome() || session == null || service == null
            || session.getEmulator() == null || !session.isRunning()) { hide(); return; }
        TerminalEmulator emu = session.getEmulator();
        if (emu.isAlternateBufferActive()) { hide(); return; } // vim, less, TUIs
        int row = emu.getCursorRow(), col = emu.getCursorCol();
        String line = col <= 0 ? "" : emu.getScreen().getSelectedText(0, row, col - 1, row, false);
        String prefix = CommandSuggester.typedPrefix(line);
        // No prompt marker (password prompt, program output): only hide, never relayout.
        if (prefix == null) { if (scroll.getVisibility() == View.VISIBLE) hide(); return; }

        TermuxSession item = service.getTermuxSessionForTerminalSession(session);
        SshHost host = item == null ? null : SshLauncher.sessionHost(activity, item);
        String key = host == null ? "local" : SshLauncher.hostKey(host);
        CommandSuggester suggester = cache.get(key);
        if (suggester == null) { loadHistory(key, host); hide(); return; }

        List<String> items = suggester.suggest(prefix, pins(), MAX);
        if (items.isEmpty() || cursorUnderBar(emu)) { hide(); return; }
        String signature = session.mHandle + "\n" + prefix + "\n" + items;
        if (signature.equals(lastShown) && scroll.getVisibility() == View.VISIBLE) return;
        lastShown = signature;
        strip.removeAllViews();
        for (String cmd : items) strip.addView(chip(session, prefix, cmd));
        scroll.setVisibility(View.VISIBLE);
    }

    private MaterialButton chip(TerminalSession session, String prefix, String cmd) {
        MaterialButton v = new MaterialButton(activity, null, android.R.attr.buttonBarButtonStyle);
        boolean pinned = pins().contains(cmd);
        v.setText(pinned ? "★ " + cmd : cmd);
        v.setSingleLine(true);
        v.setAllCaps(false);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setTextColor(ContextCompat.getColor(activity, pinned ? R.color.extra_keys_accent : R.color.terminal_home_secondary));
        v.setPadding(0, 0, 0, 0);
        v.setLayoutParams(new LinearLayout.LayoutParams(
            ExtraKeysView.getScrollableButtonWidth(v, 220), ViewGroup.LayoutParams.MATCH_PARENT));
        v.setOnClickListener(x -> insert(session, prefix, cmd));
        v.setOnLongClickListener(x -> { togglePin(cmd); return true; });
        return v;
    }

    /** Insert without Enter: append the missing suffix, or clear the line (Ctrl+U) and type the command. */
    private void insert(TerminalSession session, String prefix, String cmd) {
        if (activity.getCurrentSession() != session || !session.isRunning()) return;
        if (cmd.startsWith(prefix)) session.write(cmd.substring(prefix.length()));
        else session.write("\u0015" + cmd);
        update();
    }

    private Set<String> pins() { return prefs().getStringSet(PINS, new HashSet<>()); }

    private void togglePin(String cmd) {
        Set<String> pins = new HashSet<>(pins());
        boolean added = pins.add(cmd);
        if (!added) pins.remove(cmd);
        prefs().edit().putStringSet(PINS, pins).apply();
        Toast.makeText(activity, added ? R.string.suggest_pinned : R.string.suggest_unpinned, Toast.LENGTH_SHORT).show();
        lastShown = "";
        update();
    }

    private void loadHistory(String key, SshHost host) {
        if (!loading.add(key)) return;
        new Thread(() -> {
            String text = "";
            try {
                if (host == null) {
                    StringBuilder sb = new StringBuilder();
                    for (String name : new String[]{".bash_history", ".zsh_history"}) {
                        File f = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, name);
                        if (!f.isFile()) continue;
                        try (RandomAccessFile input = new RandomAccessFile(f, "r")) {
                            long start = Math.max(0, input.length() - MAX_HISTORY_BYTES);
                            input.seek(start);
                            if (start > 0) {
                                // Skip the partial command at the beginning of the retained history.
                                int next;
                                while ((next = input.read()) != -1 && next != '\n') {}
                            }
                            byte[] bytes = new byte[MAX_HISTORY_BYTES];
                            int count = input.read(bytes);
                            if (count > 0) sb.append(new String(bytes, 0, count, StandardCharsets.UTF_8)).append('\n');
                        }
                    }
                    text = sb.toString();
                } else {
                    text = new RemoteFileBackend(activity, host).run(REMOTE_HISTORY).out;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException | RuntimeException ignored) {}
            CommandSuggester s = new CommandSuggester();
            s.load(text);
            handler.post(() -> {
                if (destroyed) return;
                cache.put(key, s);
                loading.remove(key);
                update();
            });
        }, "TermuxSuggestHistory").start();
    }

    public void destroy() {
        destroyed = true;
        handler.removeCallbacks(refresh);
    }

    /** Drop cached history so new commands show up (e.g. after resume). */
    public void invalidate() {
        cache.clear();
    }
}
