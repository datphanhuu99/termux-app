package com.termux.app.files;

import android.app.Activity;

import com.termux.R;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.ssh.TransferScript;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
        /** Copy from a remote clip to this device: the existing download-to-folder flow. */
        void downloadCopy(FileClipboard.Clip clip);
    }

    private final Host host;

    FilePaster(Host host) { this.host = host; }

    /** Paste into {@code dest}; a folder other than the browsed one is listed first for name clashes. */
    void paste(String dest) {
        FileClipboard.Clip clip = FileClipboard.get();
        if (clip == null) return;
        FileBackend backend = host.backend();
        PastePlan.Kind kind = PastePlan.decide(clip.backendKey, clip.remote, backend.key(), backend.isRemote());
        if (kind == PastePlan.Kind.DOWNLOAD && !clip.move) { host.downloadCopy(clip); return; }
        withNames(dest, names -> ConflictDialog.plan(host.activity(), clip, names, dest,
            items -> run(kind, clip, items, dest)));
    }

    private void withNames(String dest, Consumer<Set<String>> next) {
        if (dest.equals(host.path())) { next.accept(host.currentNames()); return; }
        host.exec(FileCommands.list(dest), null, r -> {
            if (!r.ok()) return;
            Set<String> names = new HashSet<>();
            for (FileCommands.Entry e : FileCommands.parse(r.out).entries) names.add(e.name);
            next.accept(names);
        });
    }

    private void run(PastePlan.Kind kind, FileClipboard.Clip clip, List<ConflictPlan.Item> items, String dest) {
        if (kind == PastePlan.Kind.SAME_MACHINE) { pasteHere(clip, items, dest); return; }
        SshHost target = host.backend() instanceof RemoteFileBackend ? ((RemoteFileBackend) host.backend()).host() : null;
        if (kind == PastePlan.Kind.UPLOAD && !clip.move) { upload(clip, items, dest, target, false); return; }
        launch(TransferScript.build(clip.host, target, items, dest, clip.move), target, dest);
    }

    private void pasteHere(FileClipboard.Clip clip, List<ConflictPlan.Item> items, String dest) {
        host.exec(FileCommands.paste(items, dest, clip.move), r -> {
            if (r.ok() && FileClipboard.get() == clip) FileClipboard.clear();
        }, r -> {
            host.updateBar();
            host.reload();
        });
    }

    private void upload(FileClipboard.Clip clip, List<ConflictPlan.Item> items, String dest, SshHost target,
                        boolean cleared) {
        List<String> replaced = new ArrayList<>();
        for (ConflictPlan.Item item : items) if (item.replace) replaced.add(FileCommands.child(dest, item.name));
        if (!cleared && !replaced.isEmpty()) {
            host.exec(FileCommands.delete(replaced), null, r -> { if (r.ok()) upload(clip, items, dest, target, true); });
            return;
        }
        launch(RemoteFileBackend.uploadItemsScript(target, items, dest) + "echo 'Press Enter to close.'; read -r _\n",
            target, dest);
    }

    private void launch(String script, SshHost target, String dest) {
        Activity activity = host.activity();
        String place = target == null ? activity.getString(R.string.desktop_this_device) : target.displayName();
        if (!SshLauncher.runTransfer(activity, script, null, UUID.randomUUID().toString(),
            activity.getString(R.string.terminal_status_to_host, place, dest), target != null)) return;
        FileClipboard.clear();
        host.updateBar();
    }
}
