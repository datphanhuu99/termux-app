package com.termux.app.files;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** TMX-89: which files open in the in-app viewer instead of the action menu. */
public final class FilePreview {
    public enum Kind { NONE, TEXT, IMAGE }

    public static final long MAX_TEXT_BYTES = 1024 * 1024;
    /** Remote images travel as base64 through the 2 MB command output limit. */
    public static final long MAX_REMOTE_IMAGE_BYTES = 1400 * 1024;

    private static final Set<String> TEXT = new HashSet<>(Arrays.asList(
        "txt", "md", "markdown", "log", "conf", "cfg", "ini", "env", "csv", "tsv", "properties", "gradle",
        "sh", "bash", "zsh", "fish", "py", "js", "mjs", "cjs", "jsx", "ts", "tsx", "java", "kt", "kts", "go",
        "rs", "c", "cc", "cpp", "h", "hpp", "rb", "php", "lua", "swift", "cs", "sql", "html", "htm", "css",
        "scss", "json", "jsonl", "xml", "yaml", "yml", "toml", "diff", "patch", "service", "rc", "vim", "srt"));
    private static final Set<String> TEXT_NAMES = new HashSet<>(Arrays.asList(
        "readme", "license", "makefile", "dockerfile", "changelog", "authors", "todo"));
    private static final Set<String> IMAGE = new HashSet<>(Arrays.asList(
        "png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif"));

    private FilePreview() {}

    public static Kind kind(String name, long size, boolean remote) {
        String lower = name.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        String ext = dot < 0 ? "" : lower.substring(dot + 1);
        if (IMAGE.contains(ext)) return !remote || size <= MAX_REMOTE_IMAGE_BYTES ? Kind.IMAGE : Kind.NONE;
        boolean text = TEXT.contains(ext) || (dot < 0 && TEXT_NAMES.contains(lower))
            || (dot == 0 && lower.indexOf('.', 1) < 0);
        return text && size <= MAX_TEXT_BYTES ? Kind.TEXT : Kind.NONE;
    }

    public static String readText(String path) { return "head -c " + MAX_TEXT_BYTES + " -- " + shellQuote(path); }

    public static String readBase64(String path) { return "base64 < " + shellQuote(path); }
}
