package com.termux.app.display;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.view.TerminalView;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import com.termux.app.files.FileBackend;
import com.termux.app.files.FileClipboard;
import com.termux.app.files.FileCommands;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;

/** View-only desktop hosted in the external display presentation. */
public final class DesktopShellView extends FrameLayout {
    private DesktopHost host;
    private DesktopFileHost fileHost;
    private final Map<String, DesktopFilePane> panes = new HashMap<>();
    private ScrollView menu;
    private final TerminalView terminal;
    private final TermuxAppSharedPreferences preferences;
    private final ScrollView sidebar;
    private final LinearLayout rows;
    private final FrameLayout left, right;
    private final View divider;
    private boolean split;

    public DesktopShellView(Context context, TerminalView terminal, DesktopHost host, DesktopFileHost fileHost) {
        super(context);
        this.host = host;
        this.fileHost = fileHost;
        this.terminal = terminal;
        preferences = TermuxAppSharedPreferences.build(context);
        split = preferences != null && preferences.isCastDesktopSplit();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.HORIZONTAL);
        addView(content, new FrameLayout.LayoutParams(-1, -1));
        setBackgroundColor(ContextCompat.getColor(context, R.color.terminal_ui_surface));
        sidebar = new ScrollView(context);
        rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        sidebar.addView(rows);
        content.addView(sidebar, new LinearLayout.LayoutParams(dp(200), LayoutParams.MATCH_PARENT));
        LinearLayout main = new LinearLayout(context);
        main.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(main, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        left = new FrameLayout(context);
        right = new FrameLayout(context);
        main.addView(left, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.terminal_ui_secondary));
        main.addView(divider, new LinearLayout.LayoutParams(dp(1), LayoutParams.MATCH_PARENT));
        main.addView(right, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        showTerminal();
        applySplit();
        refresh();
    }

    private int dp(int value) { return Math.max(1, Math.round(value * getResources().getDisplayMetrics().density)); }
    private void showTerminal() {
        if (terminal.getParent() instanceof ViewGroup) ((ViewGroup) terminal.getParent()).removeView(terminal);
        left.removeAllViews();
        left.addView(terminal, new FrameLayout.LayoutParams(-1, -1));
    }
    private void applySplit() {
        right.setVisibility(split ? VISIBLE : GONE);
        divider.setVisibility(split ? VISIBLE : GONE);
        if (split) showTerminal();
    }
    public void refresh() {
        rows.removeAllViews();
        if (host == null) return;
        heading(R.string.desktop_terminal);
        List<String> sessions = host.getSessionTitles();
        int selected = host.getCurrentSessionIndex();
        for (int i = 0; i < sessions.size(); i++) {
            final int index = i;
            row(sessions.get(i), i == selected, () -> { showTerminal(); if (host != null) host.selectSession(index); });
        }
        heading(R.string.desktop_files);
        row(getContext().getString(R.string.desktop_this_device), false, () -> openFiles(new FileBackend(getContext())));
        heading(R.string.desktop_ssh_hosts);
        for (SshHost ssh : host.getSshHosts()) row(ssh.displayName(), false, () -> openFiles(new RemoteFileBackend(getContext(), ssh)));
        placeholderRow(getContext().getString(R.string.desktop_settings));
        row(getContext().getString(R.string.desktop_split_view), split, () -> {
            split = !split;
            if (preferences != null) preferences.setCastDesktopSplit(split);
            applySplit();
            refresh();
        });
    }
    private void heading(int text) {
        TextView view = label(getContext().getString(text), false);
        view.setTextColor(ContextCompat.getColor(getContext(), R.color.terminal_ui_secondary));
        rows.addView(view);
    }
    private TextView label(String text, boolean selected) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(14);
        view.setTextColor(ContextCompat.getColor(getContext(), selected ? R.color.terminal_ui_accent : R.color.terminal_ui_text));
        int padding = getResources().getDimensionPixelSize(R.dimen.terminal_ui_padding);
        view.setPadding(padding, 0, padding, 0);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(getResources().getDimensionPixelSize(R.dimen.terminal_ui_touch_target));
        if (selected) view.setBackgroundResource(R.drawable.terminal_ui_selected);
        return view;
    }
    private void row(String text, boolean selected, Runnable action) {
        TextView view = label(text, selected);
        view.setOnClickListener(v -> action.run());
        rows.addView(view);
    }
    private void openFiles(FileBackend backend) {
        DesktopFilePane view = panes.get(backend.key());
        if (view == null) { view = new DesktopFilePane(getContext(), backend, fileHost); panes.put(backend.key(), view); }
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        FrameLayout target = split ? right : left;
        target.removeAllViews(); target.addView(view, new FrameLayout.LayoutParams(-1, -1));
    }
    public void showMenu(float x, float y, List<String> labels, List<Runnable> actions) {
        if (menu != null) removeView(menu);
        menu = new ScrollView(getContext());
        LinearLayout items = new LinearLayout(getContext());
        items.setOrientation(LinearLayout.VERTICAL);
        menu.addView(items);
        menu.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.terminal_ui_surface));
        for (int i = 0; i < labels.size(); i++) {
            final Runnable action = actions.get(i);
            TextView item = label(labels.get(i), false);
            item.setOnClickListener(v -> { closeMenu(); action.run(); }); items.addView(item);
        }
        addView(menu, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        menu.measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.AT_MOST));
        menu.setX(Math.max(0, Math.min(x, getWidth() - menu.getMeasuredWidth())));
        menu.setY(Math.max(0, Math.min(y, getHeight() - menu.getMeasuredHeight())));
    }
    private void closeMenu() { if (menu != null) { removeView(menu); menu = null; } }
    private DesktopFilePane paneAt(float x, float y) {
        int pane = new DesktopLayout(sidebar.getWidth(), getWidth(), getHeight(), split).paneAt(x, y);
        FrameLayout frame = pane == DesktopLayout.PANE_LEFT ? left : pane == DesktopLayout.PANE_RIGHT ? right : null;
        return frame != null && frame.getChildCount() > 0 && frame.getChildAt(0) instanceof DesktopFilePane ? (DesktopFilePane) frame.getChildAt(0) : null;
    }
    private void menuItem(List<String> labels, List<Runnable> actions, int id, Runnable action) { labels.add(getContext().getString(id)); actions.add(action); }
    public boolean rightClickAt(float x, float y) {
        closeMenu(); DesktopFilePane pane = paneAt(x, y); if (pane == null) return false;
        int[] origin = new int[2]; getLocationInWindow(origin);
        FileCommands.Entry entry = pane.selectAt(x + origin[0], y + origin[1]);
        List<String> labels = new ArrayList<>(); List<Runnable> actions = new ArrayList<>();
        if (entry != null) {
            if (entry.dir) menuItem(labels, actions, R.string.desktop_file_open, pane::openSelected);
            menuItem(labels, actions, R.string.files_copy, () -> pane.copySelection(false));
            menuItem(labels, actions, R.string.desktop_file_cut, () -> pane.copySelection(true));
        }
        menuItem(labels, actions, R.string.files_paste, pane::paste);
        if (entry != null) {
            menuItem(labels, actions, R.string.files_rename, pane::rename);
            menuItem(labels, actions, R.string.files_delete, pane::deleteSelection);
        }
        menuItem(labels, actions, R.string.files_new_folder, pane::newFolder);
        if (entry == null) menuItem(labels, actions, R.string.files_refresh, pane::refresh);
        else if (pane.backend instanceof RemoteFileBackend) {
            menuItem(labels, actions, R.string.files_download, () -> { if (fileHost != null) fileHost.openDownload(((RemoteFileBackend) pane.backend).host(), pane.selectedPaths()); });
            menuItem(labels, actions, R.string.desktop_file_upload, () -> { FileClipboard.Clip clip = FileClipboard.get(); if (clip != null && !clip.remote) pane.paste(); else if (fileHost != null) fileHost.toast(getContext().getString(R.string.files_upload_hint)); });
        }
        showMenu(x, y, labels, actions); return true;
    }
    private void placeholderRow(String name) {
        row(name, false, () -> {
            FrameLayout pane = split ? right : left;
            pane.removeAllViews();
            TextView message = new TextView(getContext());
            message.setText(getContext().getString(R.string.desktop_coming_soon, name));
            message.setTextColor(ContextCompat.getColor(getContext(), R.color.terminal_ui_text));
            message.setGravity(Gravity.CENTER);
            pane.addView(message, new FrameLayout.LayoutParams(-1, -1));
            if (host != null) host.onDesktopItemPlaceholder(name);
        });
    }
    public boolean hasMenu() { return menu != null; }
    public boolean clickAt(float x, float y) {
        if (menu != null) {
            int[] origin = new int[2]; getLocationInWindow(origin);
            if (clickChild(menu, x + origin[0], y + origin[1])) return true;
            closeMenu(); return true;
        }
        DesktopLayout layout = new DesktopLayout(sidebar.getWidth(), getWidth(), getHeight(), split);
        if (layout.paneAt(x, y) == DesktopLayout.NONE) return false;
        int[] origin = new int[2];
        getLocationInWindow(origin);
        return clickChild(this, x + origin[0], y + origin[1]);
    }
    private boolean clickChild(View view, float x, float y) {
        if (view.getVisibility() != VISIBLE) return false;
        int[] location = new int[2];
        view.getLocationInWindow(location);
        if (x < location[0] || y < location[1] || x >= location[0] + view.getWidth() || y >= location[1] + view.getHeight()) return false;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) if (clickChild(group.getChildAt(i), x, y)) return true;
        }
        return view.isClickable() && view.performClick();
    }
    boolean scrollMenuAt(float x, float y, int rowsDown) {
        if (menu == null || x < menu.getX() || x >= menu.getX() + menu.getWidth()
                || y < menu.getY() || y >= menu.getY() + menu.getHeight()) return false;
        menu.smoothScrollBy(0, rowsDown * dp(24));
        return true;
    }

    public void scrollAt(float x, float y, int rowsDown) {
        if (new DesktopLayout(sidebar.getWidth(), getWidth(), getHeight(), split).paneAt(x, y) == DesktopLayout.SIDEBAR)
            sidebar.smoothScrollBy(0, rowsDown * dp(24));
        else {
            DesktopFilePane pane = paneAt(x, y);
            if (pane != null) {
                int[] origin = new int[2];
                getLocationInWindow(origin);
                pane.scrollAt(x + origin[0], y + origin[1], rowsDown);
            }
        }
    }
    public void releaseHost() { host = null; fileHost = null; panes.clear(); }
}
