package com.termux.app.attachment;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.termux.R;

/** ATTACH tapped while an upload runs: offer to cancel it and pick another file. */
final class AttachmentBusyDialog {

    private AttachmentBusyDialog() {}

    static AlertDialog show(Context context, Runnable cancelAndPick) {
        return new AlertDialog.Builder(context)
            .setTitle(R.string.attachment_busy_title)
            .setPositiveButton(R.string.attachment_busy_confirm, (d, w) -> cancelAndPick.run())
            .setNegativeButton(R.string.attachment_busy_keep, null)
            .show();
    }
}
