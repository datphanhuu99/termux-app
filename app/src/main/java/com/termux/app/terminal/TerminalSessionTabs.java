package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.home.TermuxHomeView;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.List;

public final class TerminalSessionTabs extends HorizontalScrollView {
    private final LinearLayout tabs;

    public interface SelectionListener {
        void select(TerminalSession session);
    }

    public interface SessionActionsListener {
        boolean showActions(TerminalSession session, int position);
    }

    public TerminalSessionTabs(Context context, AttributeSet attrs) {
        super(context, attrs);
        tabs = new LinearLayout(context);
        addView(tabs, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
    }

    public void render(List<TermuxSession> sessions, TerminalSession current,
                       SelectionListener selection, SessionActionsListener actions) {
        tabs.removeAllViews();
        TypedValue background = new TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true);
        int position = 0;
        for (TermuxSession item : sessions) {
            TerminalSession session = item.getTerminalSession();
            int index = position++;
            TextView tab = new TextView(getContext());
            tab.setText(TermuxHomeView.sessionName(getContext(), session, position));
            tab.setMinWidth(dp(48));
            tab.setMaxWidth(dp(180));
            tab.setSingleLine(true);
            tab.setEllipsize(TextUtils.TruncateAt.END);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(12), 0, dp(12), 0);
            boolean selected = session == current;
            tab.setSelected(selected);
            tab.setTextColor(ContextCompat.getColor(getContext(), selected
                ? R.color.extra_keys_accent : R.color.terminal_home_text));
            tab.setBackgroundResource(background.resourceId);
            tab.setFocusable(true);
            tab.setOnClickListener(v -> selection.select(session));
            tab.setOnLongClickListener(v -> actions.showActions(session, index));
            tabs.addView(tab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            if (selected) post(() -> {
                if (tab.getParent() == tabs) {
                    tab.requestRectangleOnScreen(new Rect(0, 0, tab.getWidth(), tab.getHeight()));
                }
            });
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
