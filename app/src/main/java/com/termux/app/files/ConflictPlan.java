package com.termux.app.files;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Resolves name clashes of a paste/upload batch against the names already in the target folder. */
public final class ConflictPlan {
    public enum Choice { KEEP_BOTH, OVERWRITE, SKIP }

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

    /**
     * Plan the batch. A source already inside {@code targetDir} is never overwritten by itself:
     * copies keep both, moves are skipped. {@code dirs} holds source paths known to be folders.
     */
    public static List<Item> resolve(List<String> sources, Set<String> dirs, Collection<String> existing,
                                     String targetDir, boolean move, Choice choice) {
        Set<String> taken = new HashSet<>(existing);
        List<Item> out = new ArrayList<>();
        for (String source : sources) {
            String name = baseName(source);
            boolean clash = taken.contains(name);
            Choice c = choice;
            if (clash && FileCommands.parent(source).equals(stripSlash(targetDir))) {
                c = move ? Choice.SKIP : Choice.KEEP_BOTH;
            }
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
