package com.termux.app.attachment;

import com.termux.app.ssh.SshCommandBuilder;

import java.io.File;
import java.io.IOException;

public final class AttachmentFiles {
    private AttachmentFiles() {}

    static File directory(String value, File home) {
        requirePrintable(value);
        String path = value.trim();
        if (path.isEmpty()) return new File(home, "attachments");
        if (path.equals("~")) return home;
        if (path.startsWith("~/")) return new File(home, path.substring(2));
        File directory = new File(path);
        if (!directory.isAbsolute()) throw new IllegalArgumentException("Expected absolute path");
        return directory;
    }

    public static String safeName(String displayName) {
        if (displayName == null) return "attachment";
        int slash = Math.max(displayName.lastIndexOf('/'), displayName.lastIndexOf('\\'));
        String name = displayName.substring(slash + 1).replaceAll("[^A-Za-z0-9._-]", "_")
            .replaceFirst("^\\.+", "");
        if (name.isEmpty()) return "attachment";
        if (name.length() <= 160) return name;
        int extension = name.lastIndexOf('.');
        if (extension > 0 && name.length() - extension <= 16) {
            return name.substring(0, 160 - (name.length() - extension)) + name.substring(extension);
        }
        return name.substring(0, 160);
    }

    static File reserve(File directory, String name) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Could not create attachment directory");
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        File file = new File(directory, name);
        for (int number = 2; !file.createNewFile(); number++) {
            file = new File(directory, base + "-" + number + extension);
        }
        return file;
    }

    static String promptText(String path) {
        requirePrintable(path);
        return path.matches("[A-Za-z0-9_./-]+") ? path : SshCommandBuilder.shellQuote(path);
    }

    private static void requirePrintable(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException("Path contains a control character");
            }
        }
    }
}
