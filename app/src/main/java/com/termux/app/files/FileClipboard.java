package com.termux.app.files;

import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Process-wide clipboard shared by the phone and desktop file browsers. */
public final class FileClipboard {
    private static Clip clip;
    private FileClipboard() {}
    public static Clip get() { return clip; }
    public static void set(Clip value) { clip = value; }
    public static void clear() { clip = null; }

    public static final class Clip {
        public final String id = UUID.randomUUID().toString();
        public final String backendKey;
        public final boolean remote;
        public final SshHost host;
        public final List<String> paths;
        public final boolean move;
        /** Source paths known to be folders (for "name (1)" numbering); may be empty. */
        public final Set<String> dirs;
        /** Drop one item from the clip; the clipboard is cleared when it was the last. */
        public void remove(String path) {
            paths.remove(path);
            dirs.remove(path);
            if (paths.isEmpty() && clip == this) clear();
        }
        public Clip(FileBackend backend, List<String> paths, boolean move) {
            this(backend, paths, move, Collections.emptySet());
        }
        public Clip(FileBackend backend, List<String> paths, boolean move, Set<String> dirs) {
            this.backendKey = backend.key();
            this.remote = backend.isRemote();
            this.host = backend instanceof RemoteFileBackend ? ((RemoteFileBackend) backend).host() : null;
            this.paths = new ArrayList<>(paths);
            this.move = move;
            this.dirs = new java.util.HashSet<>(dirs);
        }
    }
}
