package com.termux.app.files;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.termux.R;

import java.util.ArrayList;

/** TMX-108: bottom sheet listing what the clipboard holds; each item can be dropped, or all cleared. */
final class ClipboardSheet {
    private final Activity activity;
    private final Runnable changed;
    private BottomSheetDialog sheet;
    private LinearLayout rows;
    private TextView title;

    ClipboardSheet(Activity activity, Runnable changed) {
        this.activity = activity;
        this.changed = changed;
    }

    static String machineName(android.content.Context activity, FileClipboard.Clip clip) {
        return clip.host == null ? activity.getString(R.string.desktop_this_device) : clip.host.displayName();
    }

    void show() {
        if (FileClipboard.get() == null) return;
        sheet = new BottomSheetDialog(activity, R.style.Theme_TermuxApp_TerminalSheet);
        sheet.setTitle(R.string.files_clip_sheet_title);
        int padding = FileBrowserViews.dimen(activity, R.dimen.terminal_ui_padding);
        LinearLayout surface = new LinearLayout(activity);
        surface.setOrientation(LinearLayout.VERTICAL);
        View handle = new View(activity);
        handle.setBackgroundResource(R.drawable.terminal_ui_handle);
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
            FileBrowserViews.dp(activity, 32), FileBrowserViews.dp(activity, 4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.topMargin = FileBrowserViews.dimen(activity, R.dimen.terminal_ui_gap);
        handleParams.bottomMargin = handleParams.topMargin;
        surface.addView(handle, handleParams);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(padding, 0, padding / 2, 0);
        title = FileBrowserViews.label(activity, "", 16, R.color.terminal_ui_text);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(FileBrowserViews.button(activity, activity.getString(R.string.files_clip_clear_all), v -> {
            FileClipboard.clear();
            finish();
        }, false));
        surface.addView(header);

        NestedScrollView scroll = new NestedScrollView(activity);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        surface.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        render();
        sheet.setContentView(surface);
        BottomSheetBehavior<?> behavior = sheet.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private void finish() {
        changed.run();
        if (sheet != null) sheet.dismiss();
    }

    private void render() {
        FileClipboard.Clip clip = FileClipboard.get();
        if (clip == null) { finish(); return; }
        title.setText(activity.getResources().getQuantityString(R.plurals.files_clip_sheet_count,
            clip.paths.size(), clip.paths.size(), machineName(activity, clip)));
        rows.removeAllViews();
        for (String path : new ArrayList<>(clip.paths)) rows.addView(row(clip, path));
    }

    private View row(FileClipboard.Clip clip, String path) {
        int padding = FileBrowserViews.dimen(activity, R.dimen.terminal_ui_padding);
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(padding, 0, padding / 2, 0);
        row.setMinimumHeight(FileBrowserViews.dimen(activity, R.dimen.terminal_ui_touch_target));
        ImageView icon = new ImageView(activity);
        icon.setImageResource(clip.dirs.contains(path) ? R.drawable.ic_file_browser_folder : R.drawable.ic_file_browser_file);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(
            FileBrowserViews.color(activity, R.color.terminal_ui_secondary)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(FileBrowserViews.dp(activity, 24), FileBrowserViews.dp(activity, 24)));
        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPaddingRelative(padding, 0, padding, 0);
        TextView name = FileBrowserViews.label(activity, ConflictPlan.baseName(path), 16, R.color.terminal_ui_text);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        TextView where = FileBrowserViews.label(activity,
            machineName(activity, clip) + ":" + FileCommands.parent(path), 12, R.color.terminal_ui_secondary);
        where.setSingleLine();
        where.setEllipsize(android.text.TextUtils.TruncateAt.START);
        text.addView(name);
        text.addView(where);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(FileBrowserViews.iconButton(activity, R.drawable.ic_file_browser_close, R.string.files_clip_remove, v -> {
            clip.remove(path);
            changed.run();
            render();
        }));
        return row;
    }
}
