package com.termux.app.files;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import com.termux.shared.android.PermissionUtils;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;

public final class DownloadFolder {
    private static final String PATH = "path";
    private static final String ASK = "ask";

    private DownloadFolder() {}

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("download_folder", Context.MODE_PRIVATE);
    }

    public static File configured(Context context) {
        File shared = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        return new File(preferences(context).getString(PATH, shared.getAbsolutePath()));
    }

    public static void set(Context context, String path) {
        preferences(context).edit().putString(PATH, path).apply();
    }

    public static boolean askEveryTime(Context context) {
        return preferences(context).getBoolean(ASK, false);
    }

    public static void setAskEveryTime(Context context, boolean ask) {
        preferences(context).edit().putBoolean(ASK, ask).apply();
    }

    public static void reset(Context context) {
        preferences(context).edit().remove(PATH).remove(ASK).apply();
    }

    static File fallback() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "downloads");
    }

    static boolean hasStoragePermission(Context context) {
        return PermissionUtils.checkStoragePermission(context,
            PermissionUtils.isLegacyExternalStoragePossible(context));
    }

    static boolean isShared(File folder) throws IOException {
        return DownloadPaths.isShared(folder, new File("/storage"), Environment.getExternalStorageDirectory());
    }

    static boolean ensureWritable(File folder) {
        return (folder.isDirectory() || folder.mkdirs() || folder.isDirectory()) && folder.canWrite();
    }
}
