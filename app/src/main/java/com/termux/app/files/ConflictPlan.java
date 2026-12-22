package com.termux.app.files;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves name clashes of a paste/upload batch against the names already in the target folder. */
public final class ConflictPlan {
    /** Dialog order; RENAME takes the names asked per item ({@link #resolve(List, Set, Collection, String, boolean, Choice, Map)}). */
    public enum Choice { KEEP_BOTH, RENAME, OVERWRITE, SKIP }

    /** Result of checking a typed new name. */
    public enum NameCheck { OK, EMPTY, INVALID, EXISTS }

    /** One source and the name it gets in the target; {@code replace} = remove the existing entry first. */
    public static final class Item {
        public final String source, name;
        public final boolean replace;
        Item(String source, String name, boolean replace) { this.source = source; this.name = name; this.replace = replace; }
    }

    private ConflictPlan() {}

    static String baseName(String path) {
        String p = path.endsWith("/") && path.length() > 1 ? path.substring(0, path.length() - 1) : path;
        return p.substring(p.lastIndexOf('/') + 1);
    }

    /** Number of sources whose name already exists in the target. */
    public static int conflicts(List<String> sources, Collection<String> existing) {
        int n = 0;
        for (String s : sources) if (existing.contains(baseName(s))) n++;
        return n;
    }

    /** Sources whose name already exists in the target, in batch order. */
    public static List<String> conflicting(List<String> sources, Collection<String> existing) {
        List<String> out = new ArrayList<>();
        for (String s : sources) if (existing.contains(baseName(s))) out.add(s);
        return out;
    }

    /** Names a rename may not use: what is in the target plus every name the batch brings. */
    public static Set<String> takenNames(List<String> sources, Collection<String> existing) {
        Set<String> taken = new HashSet<>(existing);
        for (String s : sources) taken.add(baseName(s));
        return taken;
    }

    /** First free "x (n).ext" for the prompt. */
    public static String suggest(String source, boolean dir, Set<String> taken) {
        String name = baseName(source), fresh = name;
        for (int i = 1; taken.contains(fresh); i++) fresh = DownloadPaths.numberedName(name, dir, i);
        return fresh;
    }

    public static NameCheck check(String name, Set<String> taken) {
        if (name == null || name.trim().isEmpty()) return NameCheck.EMPTY;
        if (!FileCommands.validName(name)) return NameCheck.INVALID;
        return taken.contains(name) ? NameCheck.EXISTS : NameCheck.OK;
    }

    public static List<Item> resolve(List<String> sources, Set<String> dirs, Collection<String> existing,
                                     String targetDir, boolean move, Choice choice) {
        return resolve(sources, dirs, existing, targetDir, move, choice, Collections.emptyMap());
    }

    /**
     * Plan the batch. A source already inside {@code targetDir} is never overwritten by itself:
     * copies keep both, moves are skipped — unless the user typed a new name for it.
     * {@code dirs} holds source paths known to be folders; {@code renames} maps source to typed name.
     */
    public static List<Item> resolve(List<String> sources, Set<String> dirs, Collection<String> existing,
                                     String targetDir, boolean move, Choice choice, Map<String, String> renames) {
        Set<String> taken = new HashSet<>(existing);
        List<Item> out = new ArrayList<>();
        for (String source : sources) {
            String name = baseName(source);
            boolean clash = taken.contains(name);
            Choice c = choice;
            boolean self = clash && FileCommands.parent(source).equals(stripSlash(targetDir));
            if (clash && c == Choice.RENAME) {
                String typed = renames.get(source);
                if (typed != null && !taken.contains(typed)) {
                    out.add(new Item(source, typed, false));
                    taken.add(typed);
                    continue;
                }
            }
            if (self) c = move ? Choice.SKIP : Choice.KEEP_BOTH;
            else if (c == Choice.RENAME) c = Choice.KEEP_BOTH;
            if (!clash) {
                out.add(new Item(source, name, false));
            } else if (c == Choice.OVERWRITE) {
                out.add(new Item(source, name, true));
            } else if (c == Choice.KEEP_BOTH) {
                boolean dir = dirs.contains(source);
                String fresh = name;
                for (int i = 1; taken.contains(fresh); i++) fresh = DownloadPaths.numberedName(name, dir, i);
                out.add(new Item(source, fresh, false));
                name = fresh;
            } else {
                continue;
            }
            taken.add(name);
        }
        return out;
    }

    private static String stripSlash(String dir) {
        return dir.length() > 1 && dir.endsWith("/") ? dir.substring(0, dir.length() - 1) : dir;
    }
}
