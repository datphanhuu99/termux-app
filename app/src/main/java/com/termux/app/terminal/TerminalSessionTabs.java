package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.home.TermuxHomeView;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TerminalSessionTabs extends HorizontalScrollView {
    private final LinearLayout tabs;
    private final Map<TerminalSession, TextView> tabsBySession = new IdentityHashMap<>();
    private final int normalColor;
    private final int selectedColor;
    private SelectionListener selectionListener;
    private SessionActionsListener actionsListener;
    private TextView selectedTab;
    private boolean revealSelectionOnLayout;

    public interface SelectionListener {
        void select(TerminalSession session);
    }

    public interface SessionActionsListener {
        boolean showActions(TerminalSession session, int position);
    }

    public TerminalSessionTabs(Context context, AttributeSet attrs) {
        super(context, attrs);
        normalColor = ContextCompat.getColor(context, R.color.terminal_ui_text);
        selectedColor = ContextCompat.getColor(context, R.color.terminal_ui_accent);
        tabs = new LinearLayout(context);
        addView(tabs, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
    }

    public void render(List<TermuxSession> sessions, TerminalSession current,
                       SelectionListener selection, SessionActionsListener actions) {
        selectionListener = selection;
        actionsListener = actions;

        Set<TerminalSession> liveSessions = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TermuxSession item : sessions) liveSessions.add(item.getTerminalSession());
        Iterator<Map.Entry<TerminalSession, TextView>> iterator = tabsBySession.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<TerminalSession, TextView> entry = iterator.next();
            if (!liveSessions.contains(entry.getKey())) {
                tabs.removeView(entry.getValue());
                iterator.remove();
            }
        }

        for (int i = 0; i < sessions.size(); i++) {
            TerminalSession session = sessions.get(i).getTerminalSession();
            TextView tab = tabsBySession.get(session);
            if (tab == null) {
                tab = createTab(session);
                tabsBySession.put(session, tab);
                tabs.addView(tab, i, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            } else if (tabs.getChildAt(i) != tab) {
                tabs.removeView(tab);
                tabs.addView(tab, i);
            }
            String label = TermuxHomeView.sessionName(getContext(), session, i + 1);
            if (!TextUtils.equals(tab.getText(), label)) tab.setText(label);
        }
        if (selectSession(current) && isLayoutRequested()) {
            // A list or label change can move the selected tab without changing selection.
            revealSelectionOnLayout = true;
        }
    }

    /** Returns false when the strip has not received the session list containing this session yet. */
    public boolean selectSession(TerminalSession session) {
        TextView next = tabsBySession.get(session);
        if (next == selectedTab) return next != null;

        if (selectedTab != null) {
            selectedTab.setSelected(false);
            selectedTab.setTextColor(normalColor);
        }
        selectedTab = next;
        if (next == null) return false;

        next.setSelected(true);
        next.setTextColor(selectedColor);
        if (isLayoutRequested() || !isLaidOut()) {
            revealSelectionOnLayout = true;
        } else {
            revealSelection();
        }
        return true;
    }

    public void refreshSessionActivity(SessionActivity sessionActivity) {
        for (Map.Entry<TerminalSession, TextView> entry : tabsBySession.entrySet()) {
            updateDot(entry.getValue(), sessionActivity.hasUnreadOutput(entry.getKey()));
        }
    }

    public void clearSessionActivity(TerminalSession session) {
        TextView tab = tabsBySession.get(session);
        if (tab != null) updateDot(tab, false);
    }

    public interface SessionActivity {
        boolean hasUnreadOutput(TerminalSession session);
    }

    private void updateDot(TextView tab, boolean unread) {
        Drawable dot = tab.getCompoundDrawablesRelative()[2];
        int alpha = unread ? 255 : 0;
        if (dot.getAlpha() == alpha) return;
        // Keep the drawable installed so an output event can only invalidate the tab.
        dot.setAlpha(alpha);
        ViewCompat.setStateDescription(tab, unread ? getContext().getText(R.string.terminal_session_new_output) : null);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (revealSelectionOnLayout) {
            revealSelectionOnLayout = false;
            revealSelection();
        }
    }

    private void revealSelection() {
        if (selectedTab != null) {
            selectedTab.requestRectangleOnScreen(
                new Rect(0, 0, selectedTab.getWidth(), selectedTab.getHeight()), true);
        }
    }

    private TextView createTab(TerminalSession session) {
        TextView tab = new TextView(getContext());
        tab.setMinWidth(getResources().getDimensionPixelSize(R.dimen.terminal_ui_touch_target));
        tab.setMaxWidth(dp(180));
        tab.setSingleLine(true);
        tab.setEllipsize(TextUtils.TruncateAt.END);
        tab.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        tab.setBackgroundResource(R.drawable.terminal_ui_tab_background);
        Drawable dot = ContextCompat.getDrawable(getContext(), R.drawable.terminal_ui_status_dot).mutate();
        dot.setAlpha(0);
        tab.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, dot, null);
        tab.setCompoundDrawablePadding(getResources().getDimensionPixelSize(R.dimen.terminal_ui_pill_inset));
        tab.setPadding(dp(12), 0, dp(12), 0);
        tab.setTextColor(normalColor);
        // Tabs must never take key/IME focus from the TerminalView.
        tab.setFocusable(false);
        tab.setFocusableInTouchMode(false);
        tab.setOnClickListener(v -> selectionListener.select(session));
        tab.setOnLongClickListener(v -> actionsListener.showActions(session, tabs.indexOfChild(v)));
        return tab;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
