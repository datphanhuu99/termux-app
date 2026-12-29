package com.termux.app.attachment;

import android.app.Activity;
import android.app.AlertDialog;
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
import com.termux.app.terminal.TerminalStatus;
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
    private final AttachmentTransferState state = new AttachmentTransferState();
    private String activeStatusId;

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
        // A picker whose result never arrived must not block: only a live transfer does.
        if (!state.beginPick()) {
            AttachmentBusyDialog.show(activity, () -> {
                cancelTransfer();
                pick();
            });
            return;
        }
        TermuxService service = activity.getTermuxService();
        TerminalSession session = activity.getCurrentSession();
        TermuxSession item = service == null || session == null ? null
            : service.getTermuxSessionForTerminalSession(session);
        if (item == null || !session.isRunning()) {
            state.endPick();
            toast(R.string.attachment_session_unavailable);
            return;
        }
        pendingHost = SshLauncher.sessionHost(activity, item);
        if (pendingHost == null && SshLauncher.isManagedSshSession(item)) {
            state.endPick();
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
            state.endPick();
            toast(R.string.attachment_picker_unavailable);
        }
    }

    public void result(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            clearPicker();
            state.endPick();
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
        AttachmentTransferState transfer = state;
        SshAttachmentUpload.Cancellation token = transfer.beginTransfer();
        if (token == null) {
            toast(R.string.attachment_busy);
            return;
        }
        if (session == null || !session.isRunning()) {
            transfer.end(token);
            toast(R.string.attachment_session_unavailable);
            return;
        }
        CrashReporter.action(host == null ? "Copy attachment" : "Upload SSH attachment");
        String directorySetting = host == null ? configuredDirectory() : null;
        long inputVersion = session.getInputVersion();
        String statusId = UUID.randomUUID().toString();
        activeStatusId = statusId;
        progress(statusId, token, R.string.terminal_status_copying, -1, activity.getString(R.string.attachment_copying));
        new Thread(() -> {
            try {
                File directory = host == null ? AttachmentFiles.directory(directorySetting, HOME)
                    : activity.getCacheDir();
                String path = copyAndUpload(uri, directory, host, statusId, token);
                String promptText = AttachmentFiles.promptText(path);
                TerminalStatus.clear(statusId);
                if (!state.end(token)) return;
                activity.runOnUiThread(() -> finish(session, inputVersion, path, promptText));
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                boolean current = state.end(token);
                if (!current || e instanceof SshAttachmentUpload.CancelledException) {
                    TerminalStatus.clear(statusId);
                    return;
                }
                Logger.logWarn("TerminalAttachments", "Attachment transfer failed: " + e.getClass().getSimpleName());
                String detail = e instanceof SshAttachmentUpload.StalledException
                    ? activity.getString(R.string.attachment_timeout) : e.getMessage();
                if (detail == null || detail.trim().isEmpty()) {
                    detail = activity.getString(R.string.attachment_failed);
                }
                if (host != null) {
                    detail = activity.getString(R.string.attachment_upload_failed, host.displayName())
                        + "\n\n" + detail;
                }
                // Retry reuses the picked URI (still readable in this process): no picker round trip.
                TerminalStatus.error(statusId, host == null ? R.string.terminal_status_copy_failed
                    : R.string.terminal_status_upload_failed, detail, R.string.attachment_retry, context -> {
                        pendingSession = session.mHandle;
                        pendingHost = host;
                        pendingUri = uri;
                        transferWhenConnected();
                    });
            }
        }, "TermuxAttachment").start();
    }

    private String copyAndUpload(Uri uri, File directory, SshHost host, String statusId,
                                SshAttachmentUpload.Cancellation token) throws IOException, InterruptedException {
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
                    if (token.isCancelled()) throw new SshAttachmentUpload.CancelledException();
                    output.write(buffer, 0, count);
                    copied += count;
                    long now = SystemClock.elapsedRealtime();
                    if (size > 0 && now - lastUpdate >= 250) {
                        int percent = (int) Math.min(100, copied * 100.0 / size);
                        progress(statusId, token, R.string.terminal_status_copying, percent,
                            activity.getString(R.string.attachment_copy_progress, percent));
                        lastUpdate = now;
                    }
                }
            }
            if (host != null) {
                String detail = activity.getString(R.string.attachment_uploading, host.displayName());
                progress(statusId, token, R.string.terminal_status_uploading, -1, detail);
                return SshAttachmentUpload.upload(activity.getApplicationContext(), host, target,
                    percent -> progress(statusId, token, R.string.terminal_status_uploading, percent, detail), token);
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

    private void progress(String statusId, SshAttachmentUpload.Cancellation token, int title, int percent,
                          String detail) {
        if (token.isCancelled()) return;
        TerminalStatus.progress(statusId, title, percent, detail, R.string.attachment_cancel, context -> {
            if (state.cancel()) toast(R.string.attachment_cancelled);
            TerminalStatus.clear(statusId);
        });
    }

    private void cancelTransfer() {
        if (state.cancel()) {
            if (activeStatusId != null) TerminalStatus.clear(activeStatusId);
            toast(R.string.attachment_cancelled);
        }
    }

    private void finish(TerminalSession session, long inputVersion, String path, String promptText) {
        if (activity.isDestroyed() || activity.isFinishing()) return;
        // The terminal stays interactive while the status pill is visible.
        if (activity.getCurrentSession() == session && session.isRunning() && session.getEmulator() != null
            && session.getInputVersion() == inputVersion) {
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
