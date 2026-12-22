package com.termux.app.files;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Toast;

import com.termux.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** TMX-89: full-screen zoomable image viewer; remote images arrive as base64 into the cache dir. */
final class ImagePreview {
    private static final String CACHE_DIR = "file-preview";

    private ImagePreview() {}

    /** Decode base64 command output into the preview cache, replacing the previous preview. */
    static File cacheRemote(Activity activity, String name, String base64) {
        File dir = new File(activity.getCacheDir(), CACHE_DIR);
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File out = new File(dir, name);
        try (FileOutputStream stream = new FileOutputStream(out)) {
            stream.write(android.util.Base64.decode(base64, android.util.Base64.DEFAULT));
            return out;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    static void show(Activity activity, File file) {
        Bitmap bitmap = file == null ? null : decode(file, activity.getResources().getDisplayMetrics().widthPixels * 2);
        if (bitmap == null) { Toast.makeText(activity, R.string.files_image_error, Toast.LENGTH_SHORT).show(); return; }
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ZoomImageView view = new ZoomImageView(activity);
        view.setImageBitmap(bitmap);
        view.setContentDescription(file.getName());
        dialog.setContentView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        Window window = dialog.getWindow();
        if (window != null) window.setBackgroundDrawable(new ColorDrawable(activity.getColor(android.R.color.black)));
        dialog.show();
    }

    /** Downsample so the longest side is about {@code maxSide} px (avoids OOM on camera photos). */
    private static Bitmap decode(File file, int maxSide) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        while (longest / (options.inSampleSize * 2) >= maxSide) options.inSampleSize *= 2;
        try {
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
