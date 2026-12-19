package com.termux.app.display;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.termux.R;
import com.termux.app.files.FileBackend;
import com.termux.app.files.FileClipboard;
import com.termux.app.files.FileCommands;
import com.termux.app.files.LastDirStore;
import com.termux.app.files.PastePlan;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHostCodec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class DesktopFilePane extends LinearLayout {
    final FileBackend backend;
    private DesktopFileHost host;
    private final LinearLayout crumbs, rows, confirm;
    private final ScrollView scroll;
    private final HorizontalScrollView breadcrumb;
    private final TextView status;
    private final DoubleClick clicks = new DoubleClick();
    private String path = "";
    private FileCommands.Entry selected;
    private int request;
    private boolean released;
    private final LastDirStore lastDirs;
    // View.post from a worker thread races with attach (the action can be lost); always use the main looper.
    private final Handler ui = new Handler(Looper.getMainLooper());

    public DesktopFilePane(Context context, FileBackend backend, DesktopFileHost host) {
        super(context); this.backend = backend; this.host = host; setOrientation(VERTICAL);
        setBackgroundColor(ContextCompat.getColor(context, R.color.terminal_ui_surface));
        LinearLayout bar = new LinearLayout(context); addView(bar);
        bar.addView(button(getString(R.string.files_up), () -> load(FileCommands.parent(path))));
        breadcrumb = new HorizontalScrollView(context);
        bar.addView(breadcrumb, new LayoutParams(0, -2, 1));
        crumbs = new LinearLayout(context);
        breadcrumb.addView(crumbs);
        bar.addView(button(getString(R.string.files_refresh), this::refresh));
        bar.addView(label(backend.label()));
        LinearLayout header = new LinearLayout(context); addView(header);
        String[] names = getResources().getStringArray(R.array.files_sort_modes);
        addColumns(header, names[0], names[1], names[2]);
        scroll = new ScrollView(context); addView(scroll, new LayoutParams(-1, 0, 1));
        rows = new LinearLayout(context); rows.setOrientation(VERTICAL); scroll.addView(rows);
        confirm = new LinearLayout(context); addView(confirm); confirm.setVisibility(GONE);
        status = label(""); addView(status);
        lastDirs = LastDirStore.of(context);
        String last = lastDirs.path(backend.key());
        load(last == null ? "" : last);
    }
    private String getString(int id) { return getContext().getString(id); }
    private TextView label(String text) {
        TextView v = new TextView(getContext()); v.setText(text);
        v.setTextColor(ContextCompat.getColor(getContext(), R.color.terminal_ui_text));
        int p = getResources().getDimensionPixelSize(R.dimen.terminal_ui_padding);
        v.setPadding(p, p, p, p); v.setGravity(Gravity.CENTER_VERTICAL); return v;
    }
    private TextView button(String text, Runnable action) {
        TextView v = label(text); v.setOnClickListener(w -> action.run()); return v;
    }
    private void addColumns(LinearLayout row, String name, String size, String modified) {
        row.addView(label(name), new LayoutParams(0, -2, 3));
        row.addView(label(size), new LayoutParams(0, -2, 1));
        row.addView(label(modified), new LayoutParams(0, -2, 2));
    }
    public void load(String destination) {
        final int token = ++request;
        status.setText(R.string.files_working);
        new Thread(() -> {
            try {
                FileBackend.Result result = backend.run(FileCommands.list(destination.equals("~") ? "" : destination));
                ui.post(() -> {
                    if (token != request || released) return;
                    if (!result.ok() && !destination.isEmpty() && destination.equals(lastDirs.path(backend.key()))) {
                        // TMX-71: remembered folder is gone; fall back like the phone browser does.
                        lastDirs.forget(backend.key());
                        String next = LastDirStore.fallback(destination, destination);
                        if (host != null) host.toast(getContext().getString(R.string.files_last_dir_missing, destination));
                        load(next == null ? "" : next); return;
                    }
                    if (!result.ok()) { status.setText(result.out.isEmpty() ? getString(R.string.files_error) : result.out); return; }
                    FileCommands.Listing listing = FileCommands.parse(result.out);
                    path = listing.path; selected = null; confirm.setVisibility(GONE);
                    FileCommands.sort(listing.entries, FileCommands.SORT_NAME);
                    render(listing.entries);
                    lastDirs.remember(backend.key(), backend instanceof RemoteFileBackend
                        ? SshHostCodec.encode(Collections.singletonList(((RemoteFileBackend) backend).host())) : null, path, 0);
                });
            } catch (Exception e) { ui.post(() -> { if (token == request && !released) status.setText(e.toString()); }); }
        }, "DesktopFilesLoad").start();
    }
    private void render(List<FileCommands.Entry> entries) {
        crumbs.removeAllViews();
        crumbs.addView(button("/", () -> load("/")));
        String current = "";
        for (String segment : path.split("/")) {
            if (segment.isEmpty()) continue;
            current += "/" + segment; final String target = current;
            crumbs.addView(button(segment + "/", () -> load(target)));
        }
        breadcrumb.post(() -> breadcrumb.fullScroll(View.FOCUS_RIGHT));
        scroll.scrollTo(0, 0);
        rows.removeAllViews();
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        for (FileCommands.Entry entry : entries) {
            LinearLayout row = new LinearLayout(getContext());
            addColumns(row, (entry.dir ? "▸ " : "  ") + entry.name,
                entry.dir ? "" : FileCommands.humanSize(entry.size), date.format(new Date(entry.mtime * 1000)));
            row.setTag(entry);
            row.setOnClickListener(v -> { select(row, entry); if (clicks.onClick(entry, SystemClock.uptimeMillis()) && entry.dir) load(FileCommands.child(path, entry.name)); });
            rows.addView(row);
        }
        status.setText(getResources().getQuantityString(R.plurals.files_count, entries.size(), entries.size()));
    }
    private void select(View row, FileCommands.Entry entry) {
        if (selected != entry) confirm.setVisibility(GONE);
        selected = entry;
        for (int i = 0; i < rows.getChildCount(); i++) rows.getChildAt(i).setBackgroundResource(0);
        row.setBackgroundResource(R.drawable.terminal_ui_selected);
    }
    FileCommands.Entry selectAt(float x, float y) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i); int[] pos = new int[2]; row.getLocationInWindow(pos);
            int[] sc = new int[2]; scroll.getLocationInWindow(sc);
            if (x >= pos[0] && x < pos[0] + row.getWidth() && y >= pos[1] && y < pos[1] + row.getHeight() && y >= sc[1] && y < sc[1] + scroll.getHeight()) {
                FileCommands.Entry e = (FileCommands.Entry) row.getTag(); select(row, e); return e;
            }
        }
        return null;
    }
    public void selectNext() { moveSelection(1); }
    public void selectPrev() { moveSelection(-1); }
    private void moveSelection(int direction) {
        int count = rows.getChildCount();
        if (count == 0) return;
        int index = -1;
        for (int i = 0; i < count; i++) if (rows.getChildAt(i).getTag() == selected) index = i;
        index = index < 0 ? (direction > 0 ? 0 : count - 1) : Math.max(0, Math.min(count - 1, index + direction));
        View row = rows.getChildAt(index);
        select(row, (FileCommands.Entry) row.getTag());
        if (row.getTop() < scroll.getScrollY()) scroll.smoothScrollTo(0, row.getTop());
        else if (row.getBottom() > scroll.getScrollY() + scroll.getHeight())
            scroll.smoothScrollTo(0, row.getBottom() - scroll.getHeight());
    }
    public void openSelection() { openSelected(); }
    public void upDir() { load(FileCommands.parent(path)); }
    void openSelected() { if (selected != null && selected.dir) load(FileCommands.child(path, selected.name)); }
    void scrollAt(float windowX, float windowY, int count) {
        int distance = count * Math.round(24 * getResources().getDisplayMetrics().density);
        int[] origin = new int[2];
        breadcrumb.getLocationInWindow(origin);
        if (windowX >= origin[0] && windowX < origin[0] + breadcrumb.getWidth()
                && windowY >= origin[1] && windowY < origin[1] + breadcrumb.getHeight()) {
            breadcrumb.smoothScrollBy(distance, 0);
        } else {
            scroll.smoothScrollBy(0, distance);
        }
    }
    public List<String> selectedPaths() { return selected == null ? Collections.emptyList() : Collections.singletonList(FileCommands.child(path, selected.name)); }
    public String currentPath() { return path; }
    public void copySelection(boolean move) { if (selected != null) FileClipboard.set(new FileClipboard.Clip(backend, new ArrayList<>(selectedPaths()), move)); }
    public void paste() {
        FileClipboard.Clip clip = FileClipboard.get(); if (clip == null || path.isEmpty()) return;
        switch (PastePlan.decide(clip.backendKey, clip.remote, backend.key(), backend.isRemote())) {
            case SAME_MACHINE:
                execute(clip.move ? FileCommands.move(clip.paths, path) : FileCommands.copy(clip.paths, path), () -> { if (clip.move && FileClipboard.get() == clip) FileClipboard.clear(); }); break;
            case DOWNLOAD: if (host != null) host.openDownload(clip.host, clip.paths); break;
            case UPLOAD: if (host != null && backend instanceof RemoteFileBackend) host.runUpload(((RemoteFileBackend) backend).host(), clip.paths, path); break;
            case CROSS_HOST: status.setText(R.string.files_cross_host); break;
        }
    }
    private void execute(String script, Runnable success) {
        status.setText(R.string.files_working);
        final int token = request;
        new Thread(() -> {
            try { FileBackend.Result result = backend.run(script); ui.post(() -> {
                if (result.ok() && success != null) success.run();
                if (released) return;
                if (result.ok()) { if (token == request) refresh(); }
                else if (token == request) status.setText(result.out.isEmpty() ? getString(R.string.files_error) : result.out);
            }); } catch (Exception e) { ui.post(() -> { if (token == request && !released) status.setText(e.toString()); }); }
        }, "DesktopFilesCommand").start();
    }
    public void deleteSelection() {
        List<String> paths = new ArrayList<>(selectedPaths()); if (paths.isEmpty()) return;
        confirm.removeAllViews(); confirm.addView(label(getContext().getString(R.string.files_delete_confirm, paths.size())));
        confirm.addView(button(getString(R.string.files_delete), () -> { confirm.setVisibility(GONE); execute(FileCommands.delete(paths), null); }));
        confirm.addView(button(getString(android.R.string.cancel), () -> confirm.setVisibility(GONE)));
        confirm.setVisibility(VISIBLE);
    }
    public void rename() {
        if (selected == null || host == null) return;
        String old = FileCommands.child(path, selected.name), dir = path;
        host.askText(R.string.files_rename, selected.name, name -> {
            if (!FileCommands.validName(name)) { host.toast(getString(R.string.files_invalid_name)); return; }
            execute(FileCommands.rename(old, FileCommands.child(dir, name)), null);
        });
    }
    public void newFolder() {
        if (host == null || path.isEmpty()) return; String dir = path;
        host.askText(R.string.files_new_folder, "", name -> {
            if (!FileCommands.validName(name)) { host.toast(getString(R.string.files_invalid_name)); return; }
            execute(FileCommands.mkdir(FileCommands.child(dir, name)), null);
        });
    }
    public void refresh() { load(path); }
    /** Drops the host and ignores results of background work still running. */
    void release() { released = true; host = null; request++; }
}
