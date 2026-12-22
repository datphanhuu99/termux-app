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
 * resizes the terminal; when it would cover the cursor line it moves up to sit just above it.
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
        // Theme surface (token colour), slightly translucent so the terminal shows through.
        android.util.TypedValue tv = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(com.google.android.material.R.attr.colorSurface, tv, true)) {
            int color = tv.resourceId != 0 ? ContextCompat.getColor(activity, tv.resourceId) : tv.data;
            scroll.setBackgroundColor((color & 0x00FFFFFF) | 0xE6000000);
        }
    }

    /**
     * Vertical offset (translationY, &lt;= 0) for an overlay of {@code barHeightPx} anchored at the
     * bottom of a terminal view of {@code viewHeightPx} so it does not cover the cursor line
     * ({@code screenRow} relative to the top visible row, lines {@code lineHeightPx} tall):
     * 0 when it fits at the bottom, otherwise just above the cursor line; {@code null} if there is
     * no room above the cursor (or the view is not measured).
     */
    static Integer overlayOffset(int screenRow, int lineHeightPx, int viewHeightPx, int barHeightPx) {
        if (lineHeightPx <= 0 || viewHeightPx <= 0 || barHeightPx <= 0 || screenRow < 0) return null;
        int cursorTop = screenRow * lineHeightPx;
        if (cursorTop + lineHeightPx > viewHeightPx) return null; // cursor scrolled out of view
        if (cursorTop + lineHeightPx <= viewHeightPx - barHeightPx) return 0;
        if (cursorTop - barHeightPx < 0) return null;
        return cursorTop - viewHeightPx;
    }

    private Integer offsetFor(TerminalEmulator emu) {
        com.termux.view.TerminalView view = activity.getTerminalView();
        if (view == null || view.mRenderer == null) return null;
        int barHeight = scroll.getLayoutParams() != null && scroll.getLayoutParams().height > 0
            ? scroll.getLayoutParams().height : scroll.getHeight();
        int screenRow = emu.getCursorRow() - view.getTopRow();
        Integer offset = overlayOffset(screenRow, view.mRenderer.getFontLineSpacing(),
            view.getHeight() - view.getPaddingTop() - view.getPaddingBottom(), barHeight);
        return offset == null ? null : offset - view.getPaddingBottom();
    }

    private SharedPreferences prefs() { return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public boolean isEnabled() { return isEnabled(activity); }

    /** Read by the Settings switch, which runs outside {@link com.termux.app.TermuxActivity}. */
    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, enabled).apply();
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
        Integer offset = items.isEmpty() ? null : offsetFor(emu);
        if (offset == null) { hide(); return; }
        if (scroll.getTranslationY() != offset) scroll.setTranslationY(offset);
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
