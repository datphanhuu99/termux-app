package com.termux.app.files;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.R;

/** TMX-108: "📋 N items · <machine> ˄ [Paste] ✕"; tapping the text opens the clipboard sheet. */
final class FileClipboardBar extends LinearLayout {
    private final TextView label;
    private final Button paste;

    FileClipboardBar(Context context, Runnable onPaste, Runnable onCancel, Runnable onOpen) {
        super(context);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        setPaddingRelative(padding, 0, 0, 0);
        setBackgroundColor(FileBrowserViews.color(context, R.color.terminal_ui_accent_container));
        label = FileBrowserViews.label(context, "", 14, R.color.terminal_ui_text);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(android.view.Gravity.CENTER_VERTICAL);
        label.setMinHeight(FileBrowserViews.dimen(context, R.dimen.terminal_ui_touch_target));
        label.setBackgroundResource(FileBrowserViews.selectableBackground(context));
        label.setContentDescription(context.getString(R.string.files_clip_open));
        label.setOnClickListener(v -> onOpen.run());
        addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        paste = FileBrowserViews.button(context, context.getString(R.string.files_paste), v -> onPaste.run(), false);
        paste.setEnabled(false);
        addView(paste);
        ImageButton clear = FileBrowserViews.iconButton(context, R.drawable.ic_file_browser_close,
            R.string.files_clip_clear_all, v -> onCancel.run());
        addView(clear);
    }

    /** Hide without a clip; otherwise describe it. Paste needs a listed target directory. */
    void update(FileClipboard.Clip clip, boolean canPaste) {
        setVisibility(clip == null ? GONE : VISIBLE);
        paste.setEnabled(clip != null && canPaste);
        if (clip == null) return;
        label.setText(getContext().getResources().getQuantityString(R.plurals.files_clip_bar,
            clip.paths.size(), clip.paths.size(), ClipboardSheet.machineName(getContext(), clip)));
    }
}
