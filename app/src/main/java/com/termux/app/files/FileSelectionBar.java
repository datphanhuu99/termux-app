package com.termux.app.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.termux.R;

/** TMX-90: bottom bar while items are selected: "Đã chọn N" over icon+label actions. */
final class FileSelectionBar extends LinearLayout {
    private final TextView count;
    private final LinearLayout actions;

    FileSelectionBar(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(FileBrowserViews.color(context, R.color.terminal_ui_card));
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        int gap = FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap);
        count = FileBrowserViews.label(context, "", 13, R.color.terminal_ui_secondary);
        count.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.home_text_secondary));
        count.setPaddingRelative(padding, gap, padding, 0);
        addView(count);
        actions = new LinearLayout(context);
        addView(actions);
        setVisibility(GONE);
    }

    void addAction(int icon, int label, Runnable action) {
        Context context = getContext();
        TextView item = FileBrowserViews.label(context, context.getString(label), 12, R.color.terminal_ui_text);
        item.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.files_action_label));
        item.setGravity(Gravity.CENTER);
        item.setSingleLine();
        int size = FileBrowserViews.dimen(context, R.dimen.files_action_icon);
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(context, icon);
        if (d != null) d.setBounds(0, 0, size, size);
        item.setCompoundDrawablesRelative(null, d, null, null);
        TextViewCompat.setCompoundDrawableTintList(item,
            ColorStateList.valueOf(FileBrowserViews.color(context, R.color.terminal_ui_accent)));
        int gap = FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap);
        item.setCompoundDrawablePadding(gap / 2);
        item.setPadding(0, gap, 0, gap);
        item.setMinHeight(FileBrowserViews.dimen(context, R.dimen.terminal_ui_touch_target));
        item.setBackgroundResource(FileBrowserViews.selectableBackground(context));
        item.setOnClickListener(v -> action.run());
        actions.addView(item, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    void update(int selected) {
        setVisibility(selected == 0 ? GONE : VISIBLE);
        if (selected > 0) count.setText(getContext().getString(R.string.files_selected, selected));
    }
}
