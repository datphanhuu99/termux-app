package com.termux.app.clipboard;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.snackbar.Snackbar;
import com.termux.R;
import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;

import java.util.List;

/** Terminal copy flow: write with read-back check, manual retry when a ROM blocks it, recent history. */
public final class TerminalClipboard {

    private static final String LOG_TAG = "TerminalClipboard";
    private static final String PREFS_HINT = "clipboard_hint";
    private static final String KEY_HINT_SHOWN = "shown";
    private static final int PREVIEW_CODE_POINTS = 100;
    private static final RecentClipboard RECENT = new RecentClipboard();

    private final Activity mActivity;
    private final int mSnackbarAnchorId;

    public TerminalClipboard(Activity activity, int snackbarAnchorId) {
        mActivity = activity;
        mSnackbarAnchorId = snackbarAnchorId;
    }

    public void copy(String text, String toast, boolean showCount) {
        if (text == null) return;
        String clipboardText = DataUtils.getTruncatedCommandOutput(text,
            DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES, true, false, false);
        RECENT.record(clipboardText);
        if (write(clipboardText)) {
            if (toast != null && !toast.isEmpty()) Toast.makeText(mActivity, toast, Toast.LENGTH_SHORT).show();
            else if (showCount) showCopiedCount(clipboardText);
        } else {
            offerManualCopy(clipboardText);
        }
    }

    private void showCopiedCount(String text) {
        Toast.makeText(mActivity, mActivity.getString(R.string.msg_osc52_copied, text.length()),
            Toast.LENGTH_SHORT).show();
    }

    /**
     * setPrimaryClip then read it back: some ROMs (ColorOS) silently drop background/automatic
     * writes or throw. Returns false if the write is known not to have landed.
     */
    private boolean write(String text) {
        ClipboardManager cm = (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return false;
        try {
            cm.setPrimaryClip(ClipData.newPlainText(null, text));
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "setPrimaryClip failed", e);
            return false;
        }
        boolean canRead = mActivity.hasWindowFocus();
        CharSequence back = null;
        if (canRead) {
            try {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) back = clip.getItemAt(0).coerceToText(mActivity);
            } catch (RuntimeException ignored) {}
        }
        return RecentClipboard.landed(text, back, canRead);
    }

    /** Copy was blocked: let the user retry with a real tap (user gesture) and explain once how to allow it. */
    private void offerManualCopy(String text) {
        View anchor = mActivity.findViewById(mSnackbarAnchorId);
        if (anchor == null) return;
        Snackbar.make(anchor, R.string.msg_clipboard_blocked, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_tap_to_copy, v -> {
                if (write(text)) showCopiedCount(text);
                else Toast.makeText(mActivity, R.string.msg_clipboard_still_blocked, Toast.LENGTH_LONG).show();
            })
            .show();
        SharedPreferences prefs = mActivity.getSharedPreferences(PREFS_HINT, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_HINT_SHOWN, false)) {
            prefs.edit().putBoolean(KEY_HINT_SHOWN, true).apply();
            new AlertDialog.Builder(mActivity)
                .setMessage(R.string.msg_clipboard_blocked_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        }
    }

    public void showRecent() {
        List<String> entries = RECENT.snapshot();
        android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(mActivity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.recent_clipboard_title)
            .setNegativeButton(android.R.string.cancel, null);
        if (entries.isEmpty()) {
            dialog.setMessage(R.string.recent_clipboard_empty);
        } else {
            CharSequence[] previews = new CharSequence[entries.size()];
            for (int i = 0; i < entries.size(); i++) previews[i] = preview(entries.get(i));
            dialog.setItems(previews, (ignored, index) -> copy(entries.get(index), null, false));
        }
        dialog.show();
    }

    private static CharSequence preview(String text) {
        int end = text.offsetByCodePoints(0, Math.min(PREVIEW_CODE_POINTS, text.codePointCount(0, text.length())));
        return text.substring(0, end).replace('\n', ' ').replace('\r', ' ') + (end < text.length() ? "…" : "");
    }
}
