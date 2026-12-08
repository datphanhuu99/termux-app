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

/** View-only desktop hosted in the external display presentation. */
public final class DesktopShellView extends LinearLayout {
    private DesktopHost host;
    private final TerminalView terminal;
    private final TermuxAppSharedPreferences preferences;
    private final ScrollView sidebar;
    private final LinearLayout rows;
    private final FrameLayout left, right;
    private final View divider;
    private boolean split;

    public DesktopShellView(Context context, TerminalView terminal, DesktopHost host) {
        super(context);
        this.host = host;
        this.terminal = terminal;
        preferences = TermuxAppSharedPreferences.build(context);
        split = preferences != null && preferences.isCastDesktopSplit();
        setOrientation(HORIZONTAL);
        setBackgroundColor(ContextCompat.getColor(context, R.color.terminal_ui_surface));
        sidebar = new ScrollView(context);
        rows = new LinearLayout(context);
        rows.setOrientation(VERTICAL);
        sidebar.addView(rows);
        addView(sidebar, new LayoutParams(dp(200), LayoutParams.MATCH_PARENT));
        LinearLayout main = new LinearLayout(context);
        main.setOrientation(HORIZONTAL);
        addView(main, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        left = new FrameLayout(context);
        right = new FrameLayout(context);
        main.addView(left, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.terminal_ui_secondary));
        main.addView(divider, new LayoutParams(dp(1), LayoutParams.MATCH_PARENT));
        main.addView(right, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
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
        placeholderRow(getContext().getString(R.string.desktop_this_device));
        heading(R.string.desktop_ssh_hosts);
        for (String name : host.getSshHostNames()) placeholderRow(name);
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
    public boolean clickAt(float x, float y) {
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
    public void scrollSidebar(float x, float y, int rowsDown) {
        if (new DesktopLayout(sidebar.getWidth(), getWidth(), getHeight(), split).paneAt(x, y) == DesktopLayout.SIDEBAR)
            sidebar.smoothScrollBy(0, rowsDown * dp(24));
    }
    public void releaseHost() { host = null; }
}
