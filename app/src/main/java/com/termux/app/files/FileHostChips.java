package com.termux.app.files;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;

import java.util.List;

/** TMX-85: [This device][host1][host2]… row that switches the browsed machine in place. */
final class FileHostChips extends HorizontalScrollView {

    interface Listener { void onHost(@Nullable SshHost host); }

    private final LinearLayout row;

    FileHostChips(Context context) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(context);
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        row.setPaddingRelative(padding, 0, padding, 0);
        addView(row);
    }

    /** @param selectedKey backend key of the machine shown now ({@link LastDirStore#LOCAL} for this device). */
    void show(List<SshHost> hosts, String selectedKey, Listener listener) {
        row.removeAllViews();
        addChip(getContext().getString(R.string.desktop_this_device), LastDirStore.LOCAL.equals(selectedKey),
            () -> listener.onHost(null));
        for (SshHost host : hosts) {
            addChip(host.displayName(), SshLauncher.hostKey(host).equals(selectedKey), () -> listener.onHost(host));
        }
    }

    private void addChip(String text, boolean current, Runnable action) {
        Context context = getContext();
        Button chip = FileBrowserViews.button(context, text, v -> action.run(), false);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.home_text_secondary));
        chip.setTextColor(FileBrowserViews.color(context, current ? R.color.terminal_ui_accent : R.color.terminal_ui_text));
        chip.setBackgroundResource(current ? R.drawable.terminal_ui_selected : R.drawable.terminal_ui_pill);
        chip.setSelected(current);
        chip.setSingleLine();
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMaxWidth(FileBrowserViews.dp(context, 200));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(FileBrowserViews.dimen(context, R.dimen.terminal_ui_gap));
        row.addView(chip, params);
        if (current) post(() -> requestChildRectangleOnScreen(row,
            new android.graphics.Rect(chip.getLeft(), 0, chip.getRight(), chip.getHeight()), true));
    }
}
