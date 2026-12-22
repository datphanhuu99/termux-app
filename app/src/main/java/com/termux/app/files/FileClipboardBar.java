package com.termux.app.files;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.R;

/** TMX-85: "📋 N items from <machine> [Paste] [Cancel]", shown on every machine while a clip exists. */
final class FileClipboardBar extends LinearLayout {
    private final TextView label;
    private final Button paste;

    FileClipboardBar(Context context, Runnable onPaste, Runnable onCancel) {
        super(context);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        int gap = FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap);
        setPaddingRelative(padding, gap / 2, gap, gap / 2);
        setBackgroundColor(FileBrowserViews.color(context, R.color.terminal_ui_accent_container));
        label = FileBrowserViews.label(context, "", 14, R.color.terminal_ui_text);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        paste = FileBrowserViews.button(context, context.getString(R.string.files_paste), v -> onPaste.run(), false);
        paste.setEnabled(false);
        addView(paste);
        addView(FileBrowserViews.button(context, context.getString(android.R.string.cancel), v -> onCancel.run(), false));
    }

    /** Hide without a clip; otherwise describe it. Paste needs a listed target directory. */
    void update(FileClipboard.Clip clip, boolean canPaste) {
        setVisibility(clip == null ? GONE : VISIBLE);
        paste.setEnabled(clip != null && canPaste);
        if (clip == null) return;
        String source = clip.host == null ? getContext().getString(R.string.desktop_this_device) : clip.host.displayName();
        label.setText(getContext().getString(R.string.files_clip_bar, clip.paths.size(), source));
    }
}
