package com.termux.app.attachment;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.widget.EditText;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.SshAttachmentUpload;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class TerminalAttachments {
    public static final int REQUEST_PICK = 901;
    private static final String SESSION = "attachment.session";
    private static final String HOST = "attachment.host";
    private static final String URI = "attachment.uri";
    private static final String DIRECTORY = "directory";
    private static final String DEFAULT_DIRECTORY = "~/attachments";
    private static final File HOME = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);

    private final TermuxActivity activity;
    private String pendingSession;
    private SshHost pendingHost;
    private Uri pendingUri;
    private ProgressDialog progress;

    public TerminalAttachments(TermuxActivity activity) {
        this.activity = activity;
    }

    public void restore(Bundle state) {
        if (state == null) return;
        pendingSession = state.getString(SESSION);
        pendingUri = state.getParcelable(URI);
        List<SshHost> hosts = SshHostCodec.decode(state.getString(HOST));
        pendingHost = hosts.isEmpty() ? null : hosts.get(0);
    }

    public void save(Bundle state) {
        state.putString(SESSION, pendingSession);
        state.putParcelable(URI, pendingUri);
        if (pendingHost != null) {
            state.putString(HOST, SshHostCodec.encode(Collections.singletonList(pendingHost)));
        }
    }

    public void pick() {
        if (pendingSession != null || progress != null) return;
        TermuxService service = activity.getTermuxService();
        TerminalSession session = activity.getCurrentSession();
        TermuxSession item = service == null || session == null ? null
            : service.getTermuxSessionForTerminalSession(session);
        if (item == null || !session.isRunning()) {
            toast(R.string.attachment_session_unavailable);
            return;
        }
        pendingHost = SshLauncher.sessionHost(activity, item);
        if (pendingHost == null && SshLauncher.isManagedSshSession(item)) {
            toast(R.string.attachment_host_unavailable);
            return;
        }
        CrashReporter.action("Pick attachment");
        pendingSession = session.mHandle;
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_PICK);
        } catch (ActivityNotFoundException | SecurityException e) {
            clearPicker();
            toast(R.string.attachment_picker_unavailable);
        }
    }

    public void result(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            clearPicker();
            return;
        }
        pendingUri = data.getData();
        transferWhenConnected();
    }

    public void transferWhenConnected() {
        TermuxService service = activity.getTermuxService();
        if (service == null || pendingUri == null || pendingSession == null
            || activity.isFinishing() || activity.isDestroyed()) return;
        TerminalSession session = service.getTerminalSessionForHandle(pendingSession);
        SshHost host = pendingHost;
        Uri uri = pendingUri;
        clearPicker();
        if (session == null || !session.isRunning()) {
            toast(R.string.attachment_session_unavailable);
            return;
        }
        CrashReporter.action(host == null ? "Copy attachment" : "Upload SSH attachment");
        String directorySetting = host == null ? configuredDirectory() : null;
        progress = new ProgressDialog(activity, R.style.TermuxTerminalLinkDialog);
        progress.setMessage(activity.getString(R.string.attachment_copying));
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            try {
                File directory = host == null ? AttachmentFiles.directory(directorySetting, HOME)
                    : activity.getCacheDir();
                String path = copyAndUpload(uri, directory, host);
                String promptText = AttachmentFiles.promptText(path);
                activity.runOnUiThread(() -> finish(session, path, promptText));
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                Logger.logWarn("TerminalAttachments", "Attachment transfer failed: " + e.getClass().getSimpleName());
                activity.runOnUiThread(() -> {
                    closeProgress();
                    if (activity.isDestroyed() || activity.isFinishing()) return;
                    if (host == null) {
                        toast(R.string.attachment_failed);
                    } else {
                        String detail = e.getMessage();
                        if (detail == null || detail.trim().isEmpty()) {
                            detail = activity.getString(R.string.attachment_failed);
                        }
                        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
                            .setTitle(activity.getString(R.string.attachment_upload_failed, host.displayName()))
                            .setMessage(detail)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    }
                });
            }
        }, "TermuxAttachment").start();
    }

    private String copyAndUpload(Uri uri, File directory, SshHost host)
        throws IOException, InterruptedException {
        String name = null;
        long size = -1;
        try (Cursor cursor = activity.getContentResolver().query(uri,
            new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameColumn >= 0) name = cursor.getString(nameColumn);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn);
            }
        }

        File staging = host == null ? directory
            : new File(directory, "attachment-" + UUID.randomUUID());
        if (host != null && !staging.mkdir()) {
            throw new IOException("Could not create attachment staging directory");
        }
        File target = null;
        boolean keep = false;
        try {
            target = AttachmentFiles.reserve(staging, AttachmentFiles.safeName(name));
            try (InputStream input = activity.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(target)) {
                if (input == null) throw new IOException("Attachment stream unavailable");
                byte[] buffer = new byte[64 * 1024];
                long copied = 0;
                long lastUpdate = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    copied += count;
                    long now = SystemClock.elapsedRealtime();
                    if (size > 0 && now - lastUpdate >= 250) {
                        int percent = (int) Math.min(100, copied * 100.0 / size);
                        updateProgress(activity.getString(R.string.attachment_copy_progress, percent));
                        lastUpdate = now;
                    }
                }
            }
            if (host != null) {
                updateProgress(activity.getString(R.string.attachment_uploading, host.displayName()));
                return SshAttachmentUpload.upload(activity.getApplicationContext(), host, target,
                    percent -> updateProgress(activity.getString(R.string.attachment_upload_progress,
                        host.displayName(), percent)));
            }
            keep = true;
            return target.getAbsolutePath();
        } finally {
            if (!keep && target != null && !target.delete()) {
                Logger.logWarn("TerminalAttachments", "Could not delete staged attachment");
            }
            if (host != null && !staging.delete()) {
                Logger.logWarn("TerminalAttachments", "Could not delete attachment staging directory");
            }
        }
    }

    private void updateProgress(String message) {
        activity.runOnUiThread(() -> {
            if (progress != null) progress.setMessage(message);
        });
    }

    private void finish(TerminalSession session, String path, String promptText) {
        closeProgress();
        if (activity.isDestroyed() || activity.isFinishing()) return;
        if (activity.getCurrentSession() == session && session.isRunning() && session.getEmulator() != null) {
            activity.getTerminalView().resetImeInputContext();
            session.getEmulator().paste(promptText);
        } else {
            ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            try {
                if (clipboard == null) { toast(R.string.attachment_failed); return; }
                clipboard.setPrimaryClip(ClipData.newPlainText(activity.getString(R.string.attachment_pick), path));
                toast(R.string.attachment_path_copied);
            } catch (SecurityException e) {
                toast(R.string.attachment_failed);
            }
        }
    }

    public void closeProgress() {
        if (progress != null) {
            progress.dismiss();
            progress = null;
        }
    }

    public void configure() {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.attachment_folder)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null);
        EditText input = new EditText(builder.getContext());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setContentDescription(activity.getString(R.string.attachment_folder));
        input.setText(configuredDirectory());
        input.setSelection(input.length());
        int padding = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        AlertDialog dialog = builder.create();
        dialog.setView(input, padding, 0, padding, 0);
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = input.getText().toString();
            try {
                AttachmentFiles.directory(value, HOME);
            } catch (IllegalArgumentException e) {
                input.setError(activity.getString(R.string.attachment_invalid_folder));
                return;
            }
            activity.getSharedPreferences("attachments", Context.MODE_PRIVATE).edit()
                .putString(DIRECTORY, value.trim()).apply();
            dialog.dismiss();
        });
    }

    private String configuredDirectory() {
        return activity.getSharedPreferences("attachments", Context.MODE_PRIVATE)
            .getString(DIRECTORY, DEFAULT_DIRECTORY);
    }

    private void clearPicker() {
        pendingSession = null;
        pendingHost = null;
        pendingUri = null;
    }

    private void toast(int message) {
        activity.showToast(activity.getString(message), true);
    }
}
