package com.termux.app.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.termux.R;

/** TMX-90/91: [←] [machine ▾] ……… [🔍] [⋮] [✕] top bar of the Files screen. */
final class FileToolbar extends LinearLayout {

    interface Listener {
        void onBack();
        void onTitle(View anchor);
        void onSearch();
        void onMenu(View anchor);
        void onClose();
    }

    private final TextView title;
    private final View searchButton, menuButton;

    FileToolbar(Context context, Listener listener) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(FileBrowserViews.dimen(context, R.dimen.files_toolbar_height));
        setBackgroundColor(FileBrowserViews.color(context, R.color.terminal_ui_surface));
        int gap = FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap);
        setPaddingRelative(gap / 2, 0, gap / 2, 0);
        addView(FileBrowserViews.iconButton(context, R.drawable.ic_file_browser_back, R.string.files_back,
            v -> listener.onBack()));

        title = FileBrowserViews.label(context, "", 18, R.color.terminal_ui_text);
        title.setTypeface(null, Typeface.BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxWidth(FileBrowserViews.dimen(context, R.dimen.files_host_max_width));
        title.setMinHeight(FileBrowserViews.dimen(context, R.dimen.terminal_ui_touch_target));
        title.setPaddingRelative(gap, 0, gap, 0);
        title.setCompoundDrawablePadding(gap / 2);
        TextViewCompat.setCompoundDrawableTintList(title,
            ColorStateList.valueOf(FileBrowserViews.color(context, R.color.terminal_ui_secondary)));
        title.setOnClickListener(v -> listener.onTitle(v));
        addView(title, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(new View(context), new LayoutParams(0, 1, 1));

        searchButton = FileBrowserViews.iconButton(context, R.drawable.ic_file_browser_search, R.string.files_search,
            v -> listener.onSearch());
        addView(searchButton);
        menuButton = FileBrowserViews.iconButton(context, R.drawable.ic_terminal_menu, R.string.files_more_options,
            v -> listener.onMenu(v));
        addView(menuButton);
        // TMX-91: always-available exit; ← only walks up and can stall on an unreadable folder.
        addView(FileBrowserViews.iconButton(context, R.drawable.ic_file_browser_close, R.string.files_close,
            v -> listener.onClose()));
    }

    /** @param switchable the title is the machine dropdown (plain browsing); otherwise a plain label. */
    void setTitle(String text, boolean switchable) {
        title.setText(text);
        title.setClickable(switchable);
        title.setBackgroundResource(switchable ? FileBrowserViews.selectableBackground(getContext()) : 0);
        title.setContentDescription(switchable ? getContext().getString(R.string.files_switch_machine) + ": " + text : text);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, switchable ? R.drawable.ic_file_browser_dropdown : 0, 0);
    }

    void showSearch(boolean visible) { searchButton.setVisibility(visible ? VISIBLE : GONE); }

    void showMenu(boolean visible) { menuButton.setVisibility(visible ? VISIBLE : GONE); }

}
