package com.termux.app.files;

import com.termux.app.ssh.SharedUploadPaths;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** Shell scripts for file operations (same scripts run locally or over ssh) + output parsing. */
public final class FileCommands {
    public static final int SORT_NAME = 0, SORT_SIZE = 1, SORT_TIME = 2;
    public static final int MAX_VIEW_BYTES = 200_000;

    private FileCommands() {}

    public static final class Entry {
        public final String name;
        public final boolean dir;
        public final long size;
        public final long mtime;

        public Entry(String name, boolean dir, long size, long mtime) {
            this.name = name; this.dir = dir; this.size = size; this.mtime = mtime;
        }
    }

    public static final class Listing {
        public final String path;
        public final List<Entry> entries;

        Listing(String path, List<Entry> entries) { this.path = path; this.entries = entries; }
    }

    /** Empty path = home directory. The first NUL-delimited field is the absolute path. */
    public static String list(String path) {
        return listAfterDirectoryChange("cd" + (path.isEmpty() ? "" : " -- " + shellQuote(path)));
    }

    static String listForRemotePicker(String path, boolean fallbackToHome) {
        return listAfterDirectoryChange(SharedUploadPaths.browserDirectoryChange(path, fallbackToHome));
    }

    private static String listAfterDirectoryChange(String change) {
        return "unset CDPATH; " + change + " && printf '%s\\0' \"$PWD\" && "
            + "find . -mindepth 1 -maxdepth 1 -printf '%Y\\t%s\\t%T@\\t%f\\0'";
    }

    public static Listing parse(String output) {
        String[] lines = output.split("\u0000");
        String path = lines.length > 0 ? lines[0] : "/";
        List<Entry> entries = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].split("\t", 4);
            if (f.length < 4 || f[3].isEmpty() || f[3].contains("/")
                || ".".equals(f[3]) || "..".equals(f[3])) continue;
            long size = parseLong(f[1]);
            long mtime = parseLong(f[2].contains(".") ? f[2].substring(0, f[2].indexOf('.')) : f[2]);
            entries.add(new Entry(f[3], "d".equals(f[0]), size, mtime));
        }
        return new Listing(path, entries);
    }

    public static void sort(List<Entry> entries, int mode) {
        Comparator<Entry> byName = (a, b) -> a.name.compareToIgnoreCase(b.name);
        Comparator<Entry> c = mode == SORT_SIZE ? (a, b) -> Long.compare(b.size, a.size)
            : mode == SORT_TIME ? (a, b) -> Long.compare(b.mtime, a.mtime) : byName;
        Collections.sort(entries, (a, b) -> a.dir != b.dir ? (a.dir ? -1 : 1)
            : c.compare(a, b) != 0 ? c.compare(a, b) : byName.compare(a, b));
    }

    static List<Entry> filterByName(List<Entry> entries, String query) { return filter(entries, query, true); }

    /** Name search plus the TMX-89 "show hidden files" toggle (dot-files). */
    static List<Entry> filter(List<Entry> entries, String query, boolean showHidden) {
        if (query.isEmpty() && showHidden) return entries;
        String needle = query.toLowerCase(Locale.ROOT);
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : entries) {
            if (!showHidden && entry.name.startsWith(".")) continue;
            if (entry.name.toLowerCase(Locale.ROOT).contains(needle)) matches.add(entry);
        }
        return matches;
    }

    public static String child(String dir, String name) {
        return dir.endsWith("/") ? dir + name : dir + "/" + name;
    }

    public static String parent(String path) {
        int i = path.lastIndexOf('/');
        return i <= 0 ? "/" : path.substring(0, i);
    }

    private static String quoted(List<String> paths) {
        StringBuilder sb = new StringBuilder();
        for (String p : paths) sb.append(' ').append(shellQuote(p));
        return sb.toString();
    }

    public static String delete(List<String> paths) { return "rm -rf --" + quoted(paths); }
    public static String copy(List<String> paths, String dest) { return "cp -r --" + quoted(paths) + " " + shellQuote(dest + "/"); }
    public static String move(List<String> paths, String dest) { return "mv --" + quoted(paths) + " " + shellQuote(dest + "/"); }
    /** Copy/move each item to its resolved name; replaced targets are removed first. Continues past failures. */
    public static String paste(List<ConflictPlan.Item> items, String dest, boolean move) {
        StringBuilder sb = new StringBuilder("rc=0\n");
        for (ConflictPlan.Item item : items) {
            String target = shellQuote(child(dest, item.name));
            sb.append("{ ");
            if (item.replace) sb.append("rm -rf -- ").append(target).append(" && ");
            else sb.append("[ ! -e ").append(target).append(" ] && ");
            sb.append(move ? "mv -- " : "cp -r -- ").append(shellQuote(item.source)).append(' ').append(target)
                .append("; } || rc=1\n");
        }
        return sb.append("exit $rc\n").toString();
    }

    public static String mkdir(String path) { return "mkdir -p -- " + shellQuote(path); }

    public static String rename(String from, String to) {
        return "[ ! -e " + shellQuote(to) + " ] || { echo 'Target already exists' >&2; exit 1; }; mv -- "
            + shellQuote(from) + " " + shellQuote(to);
    }

    public static String read(String path) { return "head -c " + MAX_VIEW_BYTES + " -- " + shellQuote(path); }

    /** Names must not contain '/' or control chars and must not be . or .. */
    public static boolean validName(String name) {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..") || name.contains("/")) return false;
        for (int i = 0; i < name.length(); i++) if (Character.isISOControl(name.charAt(i))) return false;
        return true;
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = bytes;
        int i = -1;
        while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
        return String.format(java.util.Locale.ROOT, v < 10 ? "%.1f %s" : "%.0f %s", v, u[i]);
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
