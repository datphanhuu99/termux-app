package com.termux.app.files;

import android.app.Activity;

import com.termux.R;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.TransferScript;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** TMX-108: paste/move of the shared clipboard into the browsed folder (or one of its sub-folders). */
final class FilePaster {
    interface Host {
        Activity activity();
        FileBackend backend();
        String path();
        Set<String> currentNames();
        /** Runs a script with a progress dialog; {@code always} also runs after the activity is gone. */
        void exec(String script, Consumer<FileBackend.Result> always, Consumer<FileBackend.Result> done);
        void reload();
        void updateBar();
        /** Opens the transfer session; the clip is cleared later, only when it exits 0 (see TransferResult). */
        boolean transfer(String script, SshHost target, String dest, FileClipboard.Clip clip);
        void toast(String message);
    }

    private final Host host;

    FilePaster(Host host) { this.host = host; }

    /** Paste into {@code dest}; a folder other than the browsed one is listed first for name clashes. */
    void paste(String dest) {
        FileClipboard.Clip clip = FileClipboard.get();
        if (clip == null) return;
        FileBackend backend = host.backend();
        PastePlan.Kind kind = PastePlan.decide(clip.backendKey, clip.remote, backend.key(), backend.isRemote());
        withNames(dest, names -> ConflictDialog.plan(host.activity(), clip, names, dest,
            items -> run(kind, clip, items, dest)));
    }

    private void withNames(String dest, Consumer<Set<String>> next) {
        if (dest.equals(host.path())) { next.accept(host.currentNames()); return; }
        host.exec(FileCommands.list(dest), null, r -> {
            if (!r.ok()) {
                String msg = r.out == null ? "" : r.out.trim();
                host.toast(msg.isEmpty() ? host.activity().getString(R.string.files_error) : msg);
                return;
            }
            Set<String> names = new HashSet<>();
            for (FileCommands.Entry e : FileCommands.parse(r.out).entries) names.add(e.name);
            next.accept(names);
        });
    }

    private void run(PastePlan.Kind kind, FileClipboard.Clip clip, List<ConflictPlan.Item> items, String dest) {
        if (kind == PastePlan.Kind.SAME_MACHINE) { pasteHere(clip, items, dest); return; }
        SshHost target = host.backend() instanceof RemoteFileBackend ? ((RemoteFileBackend) host.backend()).host() : null;
        if (host.transfer(TransferScript.build(clip.host, target, items, dest, clip.move), target, dest, clip)) {
            host.updateBar();
            announce(dest);
        }
    }

    private void pasteHere(FileClipboard.Clip clip, List<ConflictPlan.Item> items, String dest) {
        host.exec(FileCommands.paste(items, dest, clip.move), r -> {
            if (r.ok() && FileClipboard.get() == clip) FileClipboard.clear();
        }, r -> {
            host.updateBar();
            host.reload();
            if (r.ok()) announce(dest);
        });
    }

    /** Pasting into a sub-folder leaves the user in the parent, so say where the items went. */
    private void announce(String dest) {
        if (dest.equals(host.path())) return;
        String name = dest.endsWith("/") && dest.length() > 1 ? dest.substring(0, dest.length() - 1) : dest;
        host.toast(host.activity().getString(R.string.files_pasted_into, name.substring(name.lastIndexOf('/') + 1)));
    }
}
