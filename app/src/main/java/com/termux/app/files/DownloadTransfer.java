package com.termux.app.files;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.MutableLiveData;

import com.termux.R;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.terminal.TerminalStatus;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** Keeps scp interactive and handles publication only after the terminal process succeeds. */
public final class DownloadTransfer extends BroadcastReceiver {
    private static final String STAGING = "staging";
    private static final String INSTALL = "install_apk";
    private static final MutableLiveData<ArrayDeque<Completion>> COMPLETIONS =
        new MutableLiveData<>(new ArrayDeque<>());

    static boolean start(Context context, SshHost host, List<String> sources, File folder, boolean install) throws IOException {
        // MediaScanner needs the shared path even when the picker used a Termux storage symlink.
        folder = folder.getCanonicalFile();
        File staging = new File(folder, ".termux-download-" + UUID.randomUUID());
        if (!staging.mkdir()) throw new IOException(folder.getAbsolutePath());
        Intent intent = new Intent(context, DownloadTransfer.class)
            .setData(new Uri.Builder().scheme("termux-download").path(staging.getName()).build())
            .putExtra(STAGING, staging.getAbsolutePath())
            .putExtra(INSTALL, install);
        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
        PendingIntent callback = PendingIntent.getBroadcast(context, 0, intent, flags);
        String script = "printf '[files] %s\\n' " + shellQuote(folder.getAbsolutePath()) + "\n"
            + RemoteFileBackend.downloadScript(host, sources, staging.getAbsolutePath());
        String detail = context.getString(R.string.terminal_status_from_host,
            host.displayName(), folder.getAbsolutePath());
        if (SshLauncher.runTransfer(context, script, callback, staging.getAbsolutePath(), detail, false)) return true;
        callback.cancel();
        staging.delete();
        return false;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String path = intent.getStringExtra(STAGING);
        if (path == null) return;
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                complete(context.getApplicationContext(), new File(path), intent.getBooleanExtra(INSTALL, false),
                    intent.getBundleExtra(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE));
            } finally {
                pending.finish();
            }
        }, "TermuxDownload").start();
    }

    private static void complete(Context context, File staging, boolean install, Bundle result) {
        File folder = staging.getParentFile();
        List<String> saved = new ArrayList<>();
        List<String> scan = new ArrayList<>();
        boolean failed = result == null
            || result.getInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_EXIT_CODE, -1) != 0
            || result.getInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_ERR, Activity.RESULT_CANCELED)
                != Activity.RESULT_OK;
        try {
            if (isLink(staging)) throw new IOException(staging.getAbsolutePath());
            for (File item : children(staging)) {
                if (!item.getName().startsWith("complete-") || isLink(item)) continue;
                for (File source : children(item)) {
                    if (isLink(source)) continue;
                    File file = DownloadPaths.publish(source, folder);
                    saved.add(file.getAbsolutePath());
                    collectFiles(file, scan);
                }
            }
            failed |= saved.isEmpty();
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage("DownloadTransfer", "Could not publish download", e);
            failed = true;
        } finally {
            deleteStaging(staging);
        }
        if (!scan.isEmpty()) {
            try {
                MediaScannerConnection.scanFile(context, scan.toArray(new String[0]), null, null);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage("DownloadTransfer", "Could not scan download", e);
            }
        }
        String folderPath = folder.getAbsolutePath();
        if (failed) {
            TerminalStatus.error(staging.getAbsolutePath(), R.string.download_failed,
                saved.isEmpty() ? folderPath : TextUtils.join("\n", saved),
                R.string.download_open_folder, activity -> FileBrowserActivity.openLocalFolder(activity, folderPath));
            return;
        }
        TerminalStatus.clear(staging.getAbsolutePath());
        Completion completion = new Completion(folderPath, saved, install ? ApkInstaller.singleApk(scan) : null);
        new Handler(Looper.getMainLooper()).post(() -> {
            ArrayDeque<Completion> queue = COMPLETIONS.getValue();
            queue.addLast(completion);
            COMPLETIONS.setValue(queue);
        });
    }

    private static File[] children(File dir) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) throw new IOException(dir.getAbsolutePath());
        return files;
    }

    private static void collectFiles(File path, List<String> files) throws IOException {
        if (isLink(path)) return;
        if (path.isDirectory()) {
            for (File child : children(path)) collectFiles(child, files);
        } else if (path.isFile()) {
            files.add(path.getAbsolutePath());
        }
    }

    private static void deleteStaging(File file) {
        try {
            if (!isLink(file)) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) deleteStaging(child);
                }
            }
        } catch (IOException ignored) {
            // If the path cannot be resolved, do not descend into it.
        }
        file.delete();
    }

    private static boolean isLink(File file) throws IOException {
        File parent = file.getParentFile().getCanonicalFile();
        return !new File(parent, file.getName()).equals(file.getCanonicalFile());
    }

    public static void showCompletions(AppCompatActivity activity) {
        COMPLETIONS.observe(activity, queue -> {
            while (!queue.isEmpty()) {
                Completion result = queue.removeFirst();
                if (result.apk != null) { ApkInstaller.install(activity, result.apk); continue; }
                AlertDialog.Builder dialog = new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
                    .setTitle(R.string.download_saved)
                    .setMessage(result.saved.isEmpty() ? result.folder : TextUtils.join("\n", result.saved))
                    .setPositiveButton(R.string.download_open_folder,
                        (d, w) -> FileBrowserActivity.openLocalFolder(activity, result.folder))
                    .setNegativeButton(android.R.string.ok, null);
                dialog.show();
            }
        });
    }

    private static final class Completion {
        final String folder;
        final List<String> saved;
        final String apk;

        Completion(String folder, List<String> saved, String apk) {
            this.folder = folder;
            this.saved = saved;
            this.apk = apk;
        }
    }
}
