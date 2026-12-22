package com.termux.app.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;

import com.termux.R;

/** Small widget factory shared by the file browser screens. */
final class FileBrowserViews {
    private FileBrowserViews() {}

    static int color(Context context, int id) { return ContextCompat.getColor(context, id); }

    static int dp(Context context, int v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }

    static int dimen(Context context, int id) { return context.getResources().getDimensionPixelSize(id); }

    static LinearLayout bar(Context context) {
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(context, 12), dp(context, 6), dp(context, 6), dp(context, 6));
        bar.setBackgroundColor(color(context, R.color.terminal_ui_surface));
        return bar;
    }

    static TextView label(Context context, String text, int size, int color) {
        TextView v = new TextView(context);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color(context, color));
        return v;
    }

    static Button button(Context context, String text, View.OnClickListener l, boolean destructive) {
        Button b = new AppCompatButton(context, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(color(context, destructive ? R.color.terminal_ui_text : R.color.terminal_ui_accent));
        int touchTarget = dimen(context, R.dimen.terminal_ui_touch_target);
        b.setMinWidth(touchTarget);
        b.setMinimumWidth(touchTarget);
        b.setMinHeight(touchTarget);
        b.setPadding(dp(context, 10), 0, dp(context, 10), 0);
        b.setOnClickListener(l);
        return b;
    }

    static void stylePrimary(Context context, Button button) {
        button.setBackgroundResource(R.drawable.terminal_ui_primary);
        button.setTextColor(new ColorStateList(
            new int[][] {new int[] {-android.R.attr.state_enabled}, new int[] {}},
            new int[] {color(context, R.color.terminal_ui_secondary), color(context, R.color.terminal_ui_on_accent)}));
        int padding = dimen(context, R.dimen.terminal_ui_padding);
        button.setPaddingRelative(padding, 0, padding, 0);
    }
}
