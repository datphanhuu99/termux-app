package com.termux.app.files;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;

import com.termux.R;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Opens Android's package installer for a local APK, asking for the unknown-sources grant first. */
public final class ApkInstaller {
    static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String PROVIDER_SUFFIX = ".terminal-links";

    private ApkInstaller() {}

    static boolean isApk(String name) {
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(".apk") && name.length() > 4;
    }

    /** Returns the single APK among downloaded paths, or null. */
    static String singleApk(List<String> paths) {
        String found = null;
        for (String p : paths) {
            if (!isApk(p)) continue;
            if (found != null) return null;
            found = p;
        }
        return found;
    }

    public static void install(AppCompatActivity activity, String path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            && !activity.getPackageManager().canRequestPackageInstalls()) {
            askPermission(activity, path);
            return;
        }
        launch(activity, path);
    }

    private static void askPermission(AppCompatActivity activity, String path) {
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.apk_install_permission_title)
            .setMessage(R.string.apk_install_permission_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.apk_install_open_settings, (d, w) -> {
                Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
                try {
                    activity.startActivity(settings);
                    resumeAfterSettings(activity, path);
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(activity, R.string.apk_install_failed, Toast.LENGTH_LONG).show();
                }
            }).show();
    }

    private static void resumeAfterSettings(AppCompatActivity activity, String path) {
        activity.getLifecycle().addObserver(new LifecycleEventObserver() {
            @Override
            public void onStateChanged(@NonNull LifecycleOwner owner, @NonNull Lifecycle.Event event) {
                if (event == Lifecycle.Event.ON_DESTROY) owner.getLifecycle().removeObserver(this);
                if (event != Lifecycle.Event.ON_RESUME) return;
                owner.getLifecycle().removeObserver(this);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && activity.getPackageManager().canRequestPackageInstalls()) launch(activity, path);
                else Toast.makeText(activity, R.string.apk_install_permission_denied, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static void launch(AppCompatActivity activity, String path) {
        try {
            File file = new File(path).getCanonicalFile();
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + PROVIDER_SUFFIX, file);
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(view);
        } catch (java.io.IOException | IllegalArgumentException | ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, R.string.apk_install_failed, Toast.LENGTH_LONG).show();
        }
    }
}
