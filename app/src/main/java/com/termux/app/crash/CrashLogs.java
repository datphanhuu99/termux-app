package com.termux.app.crash;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.termux.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class CrashLogs {
    private CrashLogs() {}

    public static void show(Activity activity) {
        new Thread(() -> {
            List<File> loaded;
            try {
                loaded = CrashReporter.store(activity).list();
            } catch (SecurityException e) {
                loaded = null;
            }
            List<File> logs = loaded;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                AlertDialog.Builder dialog = dialog(activity).setTitle(R.string.crash_logs_title)
                    .setNegativeButton(android.R.string.cancel, null);
                if (logs == null) {
                    showError(activity);
                    return;
                }
                if (logs.isEmpty()) {
                    dialog.setMessage(R.string.crash_logs_empty);
                } else {
                    CharSequence[] names = new CharSequence[logs.size()];
                    for (int i = 0; i < names.length; i++) names[i] = logs.get(i).getName();
                    dialog.setItems(names, (d, which) -> open(activity, logs.get(which)));
                }
                dialog.show();
            });
        }, "TermuxCrashLogList").start();
    }

    private static void open(Activity activity, File log) {
        new Thread(() -> {
            String preview;
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(log), StandardCharsets.UTF_8)) {
                StringBuilder text = new StringBuilder();
                char[] buffer = new char[2048];
                int count;
                while (text.length() < 64000
                    && (count = reader.read(buffer, 0, Math.min(buffer.length, 64000 - text.length()))) != -1) {
                    text.append(buffer, 0, count);
                }
                if (reader.read() != -1) text.append("\n\n").append(activity.getString(R.string.crash_logs_truncated));
                preview = text.toString();
            } catch (IOException | SecurityException e) {
                preview = null;
            }
            String report = preview;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (report == null) {
                    showError(activity);
                    return;
                }
                TextView text = new TextView(dialog(activity).getContext());
                text.setTypeface(Typeface.MONOSPACE);
                text.setTextIsSelectable(true);
                text.setTextSize(13);
                text.setText(report);
                int padding = Math.round(activity.getResources().getDisplayMetrics().density * 16);
                text.setPadding(padding, padding, padding, padding);
                ScrollView scroll = new ScrollView(activity);
                scroll.addView(text);
                dialog(activity).setTitle(R.string.crash_logs_title).setView(scroll)
                    .setPositiveButton(R.string.crash_logs_share, (d, w) -> share(activity, log))
                    .setNegativeButton(android.R.string.cancel, null).show();
            });
        }, "TermuxCrashLogRead").start();
    }

    private static void share(Activity activity, File log) {
        try {
            if (!log.isFile()) { showError(activity); return; }
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".terminal-links", log);
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("Crash log", uri));
            activity.startActivity(Intent.createChooser(send, activity.getText(R.string.crash_logs_share)));
        } catch (android.content.ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            showError(activity);
        }
    }

    private static void showError(Activity activity) {
        dialog(activity).setMessage(R.string.crash_logs_error).setPositiveButton(android.R.string.ok, null).show();
    }

    private static AlertDialog.Builder dialog(Activity activity) {
        return new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog);
    }
}
