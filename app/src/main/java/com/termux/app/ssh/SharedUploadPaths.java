package com.termux.app.ssh;

import java.nio.charset.StandardCharsets;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** Paths used for shares, independent of Android and the content provider. */
public final class SharedUploadPaths {
    public static final String DEFAULT_DESTINATION = "~/Downloads";
    private static final int MAX_NAME_BYTES = 255;
    // Space for " (2147483647)" in any numbered candidate.
    private static final int MAX_NUMBERED_BASE_BYTES = MAX_NAME_BYTES - 13;

    private SharedUploadPaths() {}

    public static String displayName(String raw) {
        if (raw == null) return "shared-file";
        String name = raw.substring(raw.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "_");
        if (name.trim().isEmpty() || name.equals(".") || name.equals("..")) return "shared-file";
        int split = extensionStart(name);
        String extension = limitBytes(name.substring(split), 64);
        if (bytes(name) <= MAX_NAME_BYTES) return name;
        return limitBytes(name.substring(0, split), MAX_NAME_BYTES - bytes(extension)) + extension;
    }

    private static int extensionStart(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? dot : name.length();
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static String limitBytes(String text, int limit) {
        int end = 0;
        while (end < text.length()) {
            int next = text.offsetByCodePoints(end, 1);
            limit -= bytes(text.substring(end, next));
            if (limit < 0) break;
            end = next;
        }
        return text.substring(0, end);
    }

    private static String extension(String name) {
        int split = extensionStart(name);
        int firstCharacterBytes = bytes(name.substring(0, name.offsetByCodePoints(0, 1)));
        return limitBytes(name.substring(split), MAX_NUMBERED_BASE_BYTES - firstCharacterBytes);
    }

    private static String stem(String name) {
        return limitBytes(name.substring(0, extensionStart(name)), MAX_NUMBERED_BASE_BYTES - bytes(extension(name)));
    }

    public static String numberedName(String name, int number) {
        return number == 0 ? name : stem(name) + " (" + number + ")" + extension(name);
    }

    public static String destination(String input) {
        if (input == null) return DEFAULT_DESTINATION;
        for (int i = 0; i < input.length(); i++) {
            if (Character.isISOControl(input.charAt(i))) {
                throw new IllegalArgumentException("The destination contains a control character");
            }
        }
        return input.trim().isEmpty() ? DEFAULT_DESTINATION : input;
    }

    public static String browserDirectoryChange(String path, boolean fallbackToHome) {
        String change = "cd -P -- " + directoryOperand(path);
        return fallbackToHome ? "{ " + change + " 2>/dev/null || cd -P; }" : change;
    }

    static String directoryOperand(String destination) {
        if (destination.equals("~")) return "\"$HOME\"";
        if (destination.startsWith("~/")) return "\"$HOME\"/" + shellQuote(destination.substring(2));
        return shellQuote(destination.startsWith("/") ? destination : "./" + destination);
    }

    /**
     * Publish a complete staged file atomically. ln -T refuses existing files, symlinks
     * and directories, even when another process claims the same name concurrently.
     */
    static String publishScript(String name) {
        return "name=" + shellQuote(name) + "; n=0; "
            + "while :; do target=\"${dir%/}/$name\"; "
            + "if error=$(ln -T -- \"$stage/file\" \"$target\" 2>&1); then "
            + "printf '\\nTERMUX_ATTACHMENT_PATH=%s\\n' \"$target\"; break; fi; "
            + "if { [ ! -e \"$target\" ] && [ ! -L \"$target\" ]; } || [ \"$n\" -eq 2147483647 ]; then "
            + "printf '%s\\n' \"$error\" >&2; exit 1; fi; "
            + "n=$((n+1)); name=" + shellQuote(stem(name)) + "\" ($n)\"" + shellQuote(extension(name)) + "; done";
    }
}
