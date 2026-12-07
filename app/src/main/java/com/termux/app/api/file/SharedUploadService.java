package com.termux.app.api.file;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.lock.AppLock;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SharedUploadPaths;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;
import com.termux.app.terminal.TerminalStatus;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Stages shares while the service holds the incoming URI grants, then transfers serially. */
public final class SharedUploadService extends Service {
    private static final String CHANNEL = "shared-file-transfers";
    private static final int FOREGROUND_ID = 7077;
    private static final int RESULT_ID = 7078;
    private static final long RETRY_WINDOW = TimeUnit.DAYS.toMillis(1);
    private static final String HOST = "host";
    private static final String DESTINATION = "destination";
    private static final String TOTAL = "total";
    private static final String COMPLETED = "completed";
    private static final Object RETRY_LOCK = new Object();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private NotificationManager notifications;
    private boolean foreground;

    static void start(Context context, List<Uri> files, SshHost host, String destination) {
        ClipData clip = ClipData.newRawUri(null, files.get(0));
        for (int i = 1; i < files.size(); i++) clip.addItem(new ClipData.Item(files.get(i)));
        Intent work = new Intent(context, SharedUploadService.class)
            .setData(new Uri.Builder().scheme("termux-share-upload").appendPath(UUID.randomUUID().toString()).build())
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(TOTAL, files.size());
        work.setClipData(clip);
        if (host != null) {
            work.putExtra(HOST, SshHostCodec.encode(Collections.singletonList(host)));
            work.putExtra(DESTINATION, destination);
        }
        ContextCompat.startForegroundService(context, work);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.share_upload_channel), NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public int onStartCommand(Intent work, int flags, int startId) {
        if (!foreground) {
            startForeground(FOREGROUND_ID, progress(getString(R.string.share_upload_preparing), -1));
            foreground = true;
        }
        WORKER.execute(() -> {
            try {
                if (work != null && work.getData() != null && (work.getClipData() != null || claimRetry(work))) {
                    notifications.cancel(work.getData().getLastPathSegment(), RESULT_ID);
                    notifications.notify(FOREGROUND_ID, progress(getString(R.string.share_upload_preparing), -1));
                    transfer(work);
                }
            } finally {
                new Handler(Looper.getMainLooper()).post(() -> stopSelfResult(startId));
            }
        });
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private boolean claimRetry(Intent work) {
        File staging = new File(cacheRoot(this), work.getData().getLastPathSegment());
        boolean claimed;
        synchronized (RETRY_LOCK) {
            claimed = work.getAction() != null && !expired(staging)
                && new File(staging, work.getAction()).delete();
        }
        if (!claimed) {
            new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(this, R.string.share_upload_missing, Toast.LENGTH_LONG).show());
            return false;
        }
        Intent discard = new Intent(work).setClass(this, DiscardReceiver.class);
        PendingIntent cleanup = PendingIntent.getBroadcast(this, 0, discard,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (cleanup != null) {
            ((AlarmManager) getSystemService(ALARM_SERVICE)).cancel(cleanup);
            cleanup.cancel();
        }
        PendingIntent retry = PendingIntent.getActivity(this, 0, new Intent(work).setClass(this, RetryActivity.class),
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (retry != null) retry.cancel();
        return true;
    }

    private static String createRetryToken(File staging) {
        String token = "retry-" + UUID.randomUUID();
        try {
            return new File(staging, token).createNewFile() ? token : null;
        } catch (IOException e) {
            return null;
        }
    }

    private NotificationCompat.Builder notification() {
        return new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true);
    }

    private Notification progress(String title, int percent) {
        return notification().setContentTitle(title).setOngoing(true)
            .setProgress(100, Math.max(0, percent), percent < 0).build();
    }

    private void transfer(Intent work) {
        String job = work.getData().getLastPathSegment();
        if (job == null) return;
        File staging = new File(cacheRoot(this), job);
        boolean keepForRetry = false;
        int total = work.getIntExtra(TOTAL, 0);
        ArrayList<String> completed = work.getStringArrayListExtra(COMPLETED);
        if (completed == null) completed = new ArrayList<>();
        boolean staged = false;
        boolean remote = work.hasExtra(HOST);
        int statusTitle = remote ? R.string.terminal_status_uploading : R.string.terminal_status_copying;
        TerminalStatus.progress(job, statusTitle, -1, getString(R.string.share_upload_preparing));
        try {
            pruneCache(staging);
            ClipData sources = work.getClipData();
            if (sources != null) {
                if (!staging.mkdirs()) throw new IOException("Could not create share cache");
                for (int i = 0; i < total; i++) stage(sources.getItemAt(i).getUri(), new File(staging, String.valueOf(i)));
            }
            staged = true;
            List<SshHost> hosts = remote ? SshHostCodec.decode(work.getStringExtra(HOST)) : Collections.emptyList();
            String destination = work.getStringExtra(DESTINATION);
            for (int i = completed.size(); i < total; i++) {
                File[] candidates = new File(staging, String.valueOf(i)).listFiles();
                if (candidates == null || candidates.length != 1 || !candidates[0].isFile()) {
                    staged = false;
                    throw new IOException(getString(R.string.share_upload_missing));
                }
                File source = candidates[0];
                String label = getString(remote ? R.string.share_upload_progress : R.string.share_upload_saving,
                    i + 1, total, source.getName());
                notifications.notify(FOREGROUND_ID, progress(label, -1));
                TerminalStatus.progress(job, statusTitle, -1, label);
                String path = remote
                    ? RemoteFileBackend.uploadSharedFile(this, hosts.get(0), source, destination,
                        percent -> {
                            notifications.notify(FOREGROUND_ID, progress(label, percent));
                            TerminalStatus.progress(job, statusTitle, percent, label);
                        })
                    : saveOnDevice(source);
                completed.add(path);
                deleteTree(source.getParentFile());
            }
            TerminalStatus.clear(job);
            result(job, remote ? getString(R.string.share_upload_done, hosts.get(0).displayName())
                : getString(R.string.share_upload_saved), android.text.TextUtils.join("\n", completed), null, null);
        } catch (IOException | RuntimeException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            String error = e.getLocalizedMessage();
            if (error == null || error.isEmpty()) error = e.getClass().getSimpleName();
            if (!completed.isEmpty()) error += "\n\n" + android.text.TextUtils.join("\n", completed);
            TerminalStatus.error(job, remote ? R.string.terminal_status_upload_failed
                : R.string.terminal_status_copy_failed, error);
            String token = remote && staged && completed.size() < total ? createRetryToken(staging) : null;
            if (token != null) {
                Intent retry = new Intent(this, RetryActivity.class).setData(work.getData()).setAction(token)
                    .putExtra(HOST, work.getStringExtra(HOST)).putExtra(DESTINATION, work.getStringExtra(DESTINATION))
                    .putExtra(TOTAL, total).putStringArrayListExtra(COMPLETED, completed);
                Intent discard = new Intent(this, DiscardReceiver.class).setData(work.getData()).setAction(token);
                PendingIntent cleanup = PendingIntent.getBroadcast(this, 0, discard, PendingIntent.FLAG_IMMUTABLE);
                AlarmManager alarms = (AlarmManager) getSystemService(ALARM_SERVICE);
                alarms.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + RETRY_WINDOW, cleanup);
                keepForRetry = true;
                result(job, getString(R.string.share_upload_failed), error,
                    PendingIntent.getActivity(this, 0, retry, PendingIntent.FLAG_IMMUTABLE), cleanup);
            } else result(job, getString(R.string.share_upload_failed), error, null, null);
        } finally {
            if (!keepForRetry) deleteTree(staging);
        }
    }

    private void result(String job, String title, String detail, PendingIntent retry, PendingIntent discard) {
        NotificationCompat.Builder builder = notification().setContentTitle(title).setContentText(detail)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(detail)).setAutoCancel(true);
        if (retry != null) {
            builder.addAction(android.R.drawable.ic_popup_sync, getString(R.string.share_upload_retry), retry)
                .setDeleteIntent(discard).setTimeoutAfter(RETRY_WINDOW);
        }
        notifications.notify(job, RESULT_ID, builder.build());
    }

    private void stage(Uri uri, File item) throws IOException {
        String name = null;
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) name = cursor.getString(column);
            }
        } catch (UnsupportedOperationException ignored) {
            // Some providers expose a stream without supporting metadata queries.
        }
        if (name == null) name = uri.getLastPathSegment();
        if (!item.mkdir()) throw new IOException("Could not create share cache");
        File file = new File(item, SharedUploadPaths.displayName(name));
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException(getString(R.string.share_upload_unreadable));
            copy(in, file);
        }
    }

    private String saveOnDevice(File source) throws IOException {
        File directory = new File(FileReceiverActivity.TERMUX_RECEIVEDIR);
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException(directory.getAbsolutePath());
        }
        for (int i = 0; i < Integer.MAX_VALUE; i++) {
            File out = new File(directory, SharedUploadPaths.numberedName(source.getName(), i));
            if (!out.createNewFile()) continue;
            try (InputStream in = new FileInputStream(source)) {
                copy(in, out);
                return out.getAbsolutePath();
            } catch (IOException e) {
                out.delete();
                throw e;
            }
        }
        throw new IOException("No unused filename in " + directory);
    }

    private static void copy(InputStream in, File file) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }

    private static File cacheRoot(Context context) {
        return new File(context.getCacheDir(), "ssh-share-uploads");
    }

    private static boolean expired(File file) {
        return System.currentTimeMillis() - file.lastModified() >= RETRY_WINDOW;
    }

    private void pruneCache(File current) {
        File[] jobs = cacheRoot(this).listFiles();
        if (jobs == null) return;
        for (File job : jobs) {
            if (!job.equals(current) && expired(job)) {
                deleteTree(job);
                notifications.cancel(job.getName(), RESULT_ID);
            }
        }
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    /** A notification tap enters the same credential gate as a new share. */
    public static final class RetryActivity extends AppCompatActivity {
        private AppLock lock;

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            lock = new AppLock(this, () -> {}, this::retry);
        }

        @Override protected void onResume() {
            super.onResume();
            lock.onResume();
            if (!lock.isLocked()) retry();
        }

        @Override protected void onStop() {
            lock.onStop();
            super.onStop();
        }

        private void retry() {
            if (isFinishing() || isDestroyed()) return;
            try {
                ContextCompat.startForegroundService(this, new Intent(getIntent())
                    .setClass(this, SharedUploadService.class).setFlags(0));
                finish();
            } catch (RuntimeException e) {
                Toast.makeText(this, R.string.share_upload_failed, Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    public static final class DiscardReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent.getData() == null || intent.getData().getLastPathSegment() == null || intent.getAction() == null) return;
            String job = intent.getData().getLastPathSegment();
            File staging = new File(cacheRoot(context), job);
            PendingResult pending = goAsync();
            // Use a separate thread so a slow active transfer cannot outlive the broadcast timeout.
            new Thread(() -> {
                try {
                    synchronized (RETRY_LOCK) {
                        if (new File(staging, intent.getAction()).delete()) {
                            deleteTree(staging);
                            ((NotificationManager) context.getSystemService(NOTIFICATION_SERVICE)).cancel(job, RESULT_ID);
                        }
                    }
                } finally {
                    pending.finish();
                }
            }, "DiscardSharedUpload").start();
        }
    }
}
