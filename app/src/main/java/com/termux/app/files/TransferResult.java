package com.termux.app.files;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.termux.R;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.util.UUID;

/** TMX-108: the transfer session reports its exit code here; the clipboard is emptied only on success. */
public final class TransferResult extends BroadcastReceiver {
    private static final String CLIP_ID = "transfer_clip_id";

    /** Opens the transfer session; true when it started. Result comes back through this receiver. */
    static boolean start(Context context, String script, SshHost target, String dest, FileClipboard.Clip clip) {
        Intent intent = new Intent(context, TransferResult.class)
            .setData(new Uri.Builder().scheme("termux-transfer").path(clip.id + "/" + UUID.randomUUID()).build())
            .putExtra(CLIP_ID, clip.id);
        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
        PendingIntent callback = PendingIntent.getBroadcast(context, 0, intent, flags);
        String place = target == null ? context.getString(R.string.desktop_this_device) : target.displayName();
        if (SshLauncher.runTransfer(context, script, callback, UUID.randomUUID().toString(),
            context.getString(R.string.terminal_status_to_host, place, dest), target != null)) return true;
        callback.cancel();
        return false;
    }

    /** Clear the clip {@code clipId} when the session exited 0; any failure keeps it for a retry. */
    static boolean onExit(String clipId, int exitCode, boolean delivered) {
        FileClipboard.Clip clip = FileClipboard.get();
        boolean success = delivered && exitCode == 0;
        if (success && clip != null && clip.id.equals(clipId)) FileClipboard.clear();
        return success;
    }

    static boolean onResult(String clipId, Bundle result) {
        return onExit(clipId, result == null ? -1
            : result.getInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_EXIT_CODE, -1),
            result != null && result.getInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_ERR, Activity.RESULT_CANCELED)
                == Activity.RESULT_OK);
    }

    @Override public void onReceive(Context context, Intent intent) {
        String clipId = intent.getStringExtra(CLIP_ID);
        onResult(clipId, intent.getBundleExtra(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE));
        new Handler(Looper.getMainLooper()).post(FileBrowserActivity::refreshCurrent);
    }
}
