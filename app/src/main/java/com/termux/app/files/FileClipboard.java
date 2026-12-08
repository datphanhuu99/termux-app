package com.termux.app.files;

import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import java.util.List;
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
        public Clip(FileBackend backend, List<String> paths, boolean move) {
            this.backendKey = backend.key();
            this.remote = backend.isRemote();
            this.host = backend instanceof RemoteFileBackend ? ((RemoteFileBackend) backend).host() : null;
            this.paths = paths;
            this.move = move;
        }
    }
}
