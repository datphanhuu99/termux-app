package com.termux.app.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.util.TypedValue;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.widget.TextViewCompat;
import androidx.core.content.ContextCompat;

import com.termux.R;

/** Small widget factory shared by the file browser screens. */
final class FileBrowserViews {
    private FileBrowserViews() {}

    static int color(Context context, int id) { return ContextCompat.getColor(context, id); }

    static int dp(Context context, int v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }

    static int dimen(Context context, int id) { return context.getResources().getDimensionPixelSize(id); }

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

    /** Theme ripple for flat tappable views. */
    static int selectableBackground(Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    /** 48dp borderless icon button tinted with the text colour. */
    static ImageButton iconButton(Context context, int icon, int description, View.OnClickListener l) {
        ImageButton b = new ImageButton(context);
        b.setImageResource(icon);
        b.setImageTintList(ColorStateList.valueOf(color(context, R.color.terminal_ui_text)));
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true);
        b.setBackgroundResource(value.resourceId);
        b.setContentDescription(context.getString(description));
        int touchTarget = dimen(context, R.dimen.terminal_ui_touch_target);
        b.setMinimumWidth(touchTarget);
        b.setMinimumHeight(touchTarget);
        b.setOnClickListener(l);
        return b;
    }

    /** Pill-shaped "search by name" field. */
    static EditText searchField(Context context) {
        EditText search = new AppCompatEditText(context);
        search.setSingleLine();
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        search.setTextSize(16);
        search.setTextColor(color(context, R.color.terminal_ui_text));
        search.setHintTextColor(color(context, R.color.terminal_ui_secondary));
        search.setHint(R.string.files_search_hint);
        search.setBackgroundResource(R.drawable.terminal_ui_pill);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_file_browser_search, 0, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(search, ColorStateList.valueOf(color(context, R.color.terminal_ui_secondary)));
        int padding = dimen(context, R.dimen.terminal_ui_padding);
        search.setCompoundDrawablePadding(dimen(context, R.dimen.terminal_ui_gap));
        search.setPaddingRelative(padding, 0, padding, 0);
        search.setMinHeight(dimen(context, R.dimen.terminal_ui_touch_target));
        return search;
    }
}
