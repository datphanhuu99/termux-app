package com.termux.app.files;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.widget.Toast;

import com.termux.R;
import com.termux.shared.android.PermissionUtils;

/** Shared-storage permission requests used by the file browser. */
final class StorageAccess {
    private StorageAccess() {}

    /**
     * Ask for storage access. Returns true when a request is now in flight (the result arrives with
     * {@link PermissionUtils#REQUEST_GRANT_STORAGE_PERMISSION}); false when nothing could be asked.
     */
    static boolean request(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false;
        if (PermissionUtils.isLegacyExternalStoragePossible(activity) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return PermissionUtils.requestLegacyStorageExternalPermission(activity,
                PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION);
        }
        return PermissionUtils.requestManageStorageExternalPermission(activity,
            PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) == null;
    }

    /** Local shared-storage paths cannot be listed without "All files access" on Android 11+. */
    static boolean needsAllFilesPermission(boolean remote, String target) {
        if (remote || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || target == null) return false;
        if (!(target.startsWith("/storage") || target.startsWith("/sdcard"))) return false;
        return !Environment.isExternalStorageManager();
    }

    static void openAllFilesAccessSettings(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:" + activity.getPackageName()));
        if (intent.resolveActivity(activity.getPackageManager()) == null)
            intent = new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.files_storage_permission_needed, Toast.LENGTH_LONG).show();
        }
    }
}
