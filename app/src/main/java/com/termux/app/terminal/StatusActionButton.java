package com.termux.app.terminal;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;

import androidx.core.content.ContextCompat;

import com.termux.R;

/**
 * Quick action shown right next to a status label: a close icon while a transfer runs (cancel),
 * a text button on errors (retry). Touch target is at least the standard terminal UI size.
 */
final class StatusActionButton {

    private StatusActionButton() {}

    /** @return the view for the status action, or null if the status has none. */
    static View create(Context context, TerminalStatus status, Runnable beforeAction) {
        if (status.action == null) return null;
        String label = context.getString(status.actionLabel);
        int target = context.getResources().getDimensionPixelSize(R.dimen.terminal_ui_touch_target);
        View view;
        if (status.error) {
            Button button = new Button(context, null, 0, android.R.style.Widget_Material_Button_Borderless);
            button.setText(label);
            button.setAllCaps(false);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            button.setTextColor(ContextCompat.getColor(context, R.color.terminal_ui_text));
            view = button;
        } else {
            ImageButton button = new ImageButton(context);
            button.setImageResource(R.drawable.ic_file_browser_close);
            button.setImageTintList(ContextCompat.getColorStateList(context, R.color.terminal_ui_text));
            TypedValue ripple = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
            button.setBackgroundResource(ripple.resourceId);
            view = button;
        }
        view.setMinimumHeight(target);
        view.setMinimumWidth(target);
        view.setContentDescription(label);
        view.setOnClickListener(v -> {
            if (beforeAction != null) beforeAction.run();
            status.action.accept(context);
        });
        return view;
    }
}
