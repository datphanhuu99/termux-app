package com.termux.app.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.R;

import java.util.Locale;

/** One entry of the file list: type icon, name and size · date. */
final class FileRowView extends LinearLayout {
    private final ImageView icon;
    private final TextView name, metadata;

    FileRowView(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        int gap = FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap);
        setPaddingRelative(padding, gap, padding, gap);
        setMinimumHeight(FileBrowserViews.dp(context, 64));

        icon = new ImageView(context);
        icon.setImageTintList(ColorStateList.valueOf(FileBrowserViews.color(context, R.color.terminal_ui_secondary)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = FileBrowserViews.dimen(context, R.dimen.terminal_ui_icon_size);
        LayoutParams iconParams = new LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd(padding);
        addView(icon, iconParams);

        LinearLayout details = new LinearLayout(context);
        details.setOrientation(VERTICAL);
        name = FileBrowserViews.label(context, "", 16, R.color.terminal_ui_text);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(name);
        metadata = FileBrowserViews.label(context, "", 13, R.color.terminal_ui_secondary);
        details.addView(metadata);
        addView(details, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    void bind(FileCommands.Entry entry, boolean checked) {
        setActivated(checked);
        setBackgroundResource(checked ? R.drawable.terminal_ui_selected_card : R.drawable.terminal_ui_card);
        icon.setImageResource(fileIcon(entry));
        name.setText(entry.name);
        String date = android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", entry.mtime * 1000L).toString();
        metadata.setText((entry.dir ? getContext().getString(R.string.files_folder) : FileCommands.humanSize(entry.size))
            + " · " + date);
    }

    private static int fileIcon(FileCommands.Entry entry) {
        if (entry.dir) return R.drawable.ic_file_browser_folder;
        int dot = entry.name.lastIndexOf('.');
        String extension = dot < 0 ? "" : entry.name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (mime != null && mime.startsWith("image/")) return R.drawable.ic_file_browser_image;
        switch (extension) {
            case "heic": case "heif": case "avif": case "svg":
                return R.drawable.ic_file_browser_image;
            case "zip": case "tar": case "gz": case "tgz": case "xz": case "bz2": case "zst":
            case "7z": case "rar": case "jar": case "apk": case "deb": case "rpm":
                return R.drawable.ic_file_browser_archive;
            case "sh": case "bash": case "zsh": case "fish": case "py": case "js": case "jsx":
            case "ts": case "tsx": case "java": case "kt": case "kts": case "go": case "rs":
            case "c": case "cpp": case "h": case "hpp": case "rb": case "php": case "lua":
            case "swift": case "cs": case "sql": case "html": case "css": case "json":
            case "xml": case "yaml": case "yml": case "toml":
                return R.drawable.ic_file_browser_code;
            default:
                return R.drawable.ic_file_browser_file;
        }
    }
}
