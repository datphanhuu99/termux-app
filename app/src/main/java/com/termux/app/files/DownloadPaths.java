package com.termux.app.files;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Filesystem rules shared by the download flows, independent of Android. */
public final class DownloadPaths {
    private static final int MAX_NAME_BYTES = 255;

    private DownloadPaths() {}

    static boolean isShared(File folder, File storageRoot, File primary) throws IOException {
        String absolute = folder.getAbsolutePath();
        if (contains(storageRoot.getAbsolutePath(), absolute)
            || contains(primary.getAbsolutePath(), absolute)) return true;
        String path = folder.getCanonicalPath();
        return contains(storageRoot.getCanonicalPath(), path)
            || contains(primary.getCanonicalPath(), path);
    }

    private static boolean contains(String root, String path) {
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    static String numberedName(String name, boolean directory, int number) {
        if (number == 0) return name;
        int dot = name.lastIndexOf('.');
        if (directory || dot <= 0 || dot == name.length() - 1) dot = name.length();
        String suffix = " (" + number + ")";
        String extension = name.substring(dot);
        if (utf8Length(extension + suffix) >= MAX_NAME_BYTES) {
            dot = name.length();
            extension = "";
        }
        String stem = name.substring(0, dot);
        int maxStemBytes = MAX_NAME_BYTES - utf8Length(suffix + extension);
        while (utf8Length(stem) > maxStemBytes) {
            stem = stem.substring(0, stem.offsetByCodePoints(stem.length(), -1));
        }
        return stem + suffix + extension;
    }

    private static int utf8Length(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }

    /** Reserve the name atomically, then replace only that reservation with the staged entry. */
    static File publish(File source, File folder) throws IOException {
        boolean directory = source.isDirectory();
        for (int number = 0; ; number++) {
            String name = numberedName(source.getName(), directory, number);
            File candidate = new File(folder, name);
            boolean reserved = directory ? candidate.mkdir() : candidate.createNewFile();
            if (!reserved) {
                if (candidate.exists()) continue;
                String[] entries = folder.list();
                // A broken symlink also occupies a name.
                if (entries != null && Arrays.asList(entries).contains(name)) continue;
                throw new IOException(candidate.getAbsolutePath());
            }
            if (source.renameTo(candidate)) return candidate;
            candidate.delete();
            throw new IOException(candidate.getAbsolutePath());
        }
    }
}
