package com.termux.app.files;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.net.uri.UriUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Simple file browser for local storage or a saved SSH host. Operations run as shell commands. */
public final class FileBrowserActivity extends AppCompatActivity {
    public static final String EXTRA_HOST = "host";
    private static final String STATE_PATH = "path";

    /** Copy/move clipboard shared across browser instances (local <-> remote). */
    private static final class Clip {
        final String backendKey; final boolean remote; final SshHost host;
        final List<String> paths; final boolean move;
        Clip(FileBackend b, List<String> paths, boolean move) {
            this.backendKey = b.key(); this.remote = b.isRemote();
            this.host = b instanceof RemoteFileBackend ? ((RemoteFileBackend) b).host() : null;
            this.paths = paths; this.move = move;
        }
    }
    private static Clip sClip;

    private FileBackend backend;
    private String path = "";
    private final List<FileCommands.Entry> entries = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private int sortMode = FileCommands.SORT_NAME;

    private LinearLayout breadcrumb, selectionBar, pasteBar;
    private TextView status, pasteLabel;
    private Button pasteButton;
    private boolean directoryReady;
    private Adapter adapter;
    private ProgressDialog progress;
    private int listingRequest;

    public static void open(Context context, SshHost host) {
        Intent i = new Intent(context, FileBrowserActivity.class);
        if (host != null) i.putExtra(EXTRA_HOST, SshHostCodec.encode(Collections.singletonList(host)));
        context.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String encoded = getIntent().getStringExtra(EXTRA_HOST);
        List<SshHost> hosts = encoded == null ? Collections.emptyList() : SshHostCodec.decode(encoded);
        backend = hosts.isEmpty() ? new FileBackend(this) : new RemoteFileBackend(this, hosts.get(0));
        if (state != null) path = state.getString(STATE_PATH, "");
        buildUi();
        load(path);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePasteBar();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_PATH, path);
    }

    @Override
    protected void onDestroy() {
        if (progress != null) { progress.dismiss(); progress = null; }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!selected.isEmpty()) { selected.clear(); refreshSelection(); return; }
        if (!path.isEmpty() && !path.equals("/")) { load(FileCommands.parent(path)); return; }
        super.onBackPressed();
    }

    // ---------- UI ----------

    private int c(int id) { return ContextCompat.getColor(this, id); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#1e1e2e"));
        root.setFitsSystemWindows(true);

        LinearLayout top = bar();
        TextView title = label(getString(R.string.files_title) + " · " + backend.label(), 18, R.color.terminal_home_text);
        title.setTypeface(null, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(button(getString(R.string.files_up), v -> { if (!path.equals("/")) load(FileCommands.parent(path)); }, false));
        top.addView(button(getString(R.string.files_more), v -> showMore(), false));
        root.addView(top);

        HorizontalScrollView crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        breadcrumb = new LinearLayout(this);
        breadcrumb.setPadding(dp(8), 0, dp(8), dp(4));
        crumbScroll.addView(breadcrumb);
        root.addView(crumbScroll);

        status = label("", 13, R.color.terminal_home_secondary);
        status.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(status);

        ListView list = new ListView(this);
        list.setDivider(null);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < entries.size()) onTap(entries.get(pos));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < 0 || pos >= entries.size()) return false;
            toggle(entries.get(pos));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        selectionBar = bar();
        selectionBar.addView(button(getString(R.string.files_copy), v -> setClip(false), false));
        selectionBar.addView(button(getString(R.string.files_move), v -> setClip(true), false));
        selectionBar.addView(button(getString(R.string.files_rename), v -> rename(), false));
        selectionBar.addView(button(getString(R.string.files_delete), v -> confirmDelete(), true));
        selectionBar.setVisibility(View.GONE);
        root.addView(selectionBar);

        pasteBar = bar();
        pasteLabel = label("", 14, R.color.terminal_home_text);
        pasteBar.addView(pasteLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        pasteButton = button(getString(R.string.files_paste), v -> paste(), false);
        pasteButton.setEnabled(false);
        pasteBar.addView(pasteButton);
        pasteBar.addView(button(getString(android.R.string.cancel), v -> { sClip = null; updatePasteBar(); }, false));
        root.addView(pasteBar);

        setContentView(root);
    }

    private LinearLayout bar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(6), dp(6));
        bar.setBackgroundColor(c(R.color.terminal_home_card));
        return bar;
    }

    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(c(color));
        return v;
    }

    private Button button(String text, View.OnClickListener l, boolean destructive) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(destructive ? Color.parseColor("#f38ba8") : c(R.color.extra_keys_accent));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void renderBreadcrumb() {
        breadcrumb.removeAllViews();
        String[] parts = path.split("/");
        StringBuilder acc = new StringBuilder();
        addCrumb("/", "/");
        for (String part : parts) {
            if (part.isEmpty()) continue;
            acc.append('/').append(part);
            String target = acc.toString();
            addCrumb(part + "/", target);
        }
    }

    private void addCrumb(String text, String target) {
        TextView v = label(text, 14, target.equals(path) ? R.color.extra_keys_accent : R.color.terminal_home_secondary);
        v.setPadding(dp(4), dp(6), dp(4), dp(6));
        v.setOnClickListener(x -> load(target));
        breadcrumb.addView(v);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int i) { return entries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            LinearLayout row = new LinearLayout(FileBrowserActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            FileCommands.Entry e = entries.get(i);
            boolean sel = selected.contains(e.name);
            row.setBackgroundColor(sel ? Color.parseColor("#33415e") : Color.TRANSPARENT);
            TextView name = label((e.dir ? "▸ " : "  ") + e.name + (e.dir ? "/" : ""), 15,
                e.dir ? R.color.extra_keys_accent : R.color.terminal_home_text);
            row.addView(name);
            String meta = (e.dir ? "" : FileCommands.humanSize(e.size) + " · ")
                + android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", e.mtime * 1000L);
            row.addView(label(meta, 12, R.color.terminal_home_secondary));
            return row;
        }
    }

    // ---------- actions ----------

    private interface Done { void run(FileBackend.Result r); }

    private void exec(FileBackend b, String script, boolean showProgress, Done done) {
        CrashReporter.action(showProgress ? "Run file operation" : "List files");
        if (showProgress) {
            if (progress != null) return;
            progress = new ProgressDialog(this, R.style.TermuxTerminalLinkDialog);
            progress.setMessage(getString(R.string.files_working));
            progress.setCancelable(false);
            progress.show();
        }
        new Thread(() -> {
            FileBackend.Result r;
            try { r = b.run(script); }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                r = new FileBackend.Result(-1, "");
            } catch (java.io.IOException | RuntimeException e) {
                r = new FileBackend.Result(-1, String.valueOf(e.getMessage()));
            }
            FileBackend.Result result = r;
            runOnUiThread(() -> {
                if (showProgress && progress != null) { progress.dismiss(); progress = null; }
                if (isFinishing() || isDestroyed()) return;
                if (showProgress && !result.ok()) showError(result.out);
                done.run(result);
            });
        }, "TermuxFiles").start();
    }

    private void showError(String out) {
        String msg = out == null ? "" : out.trim();
        if (msg.length() > 600) msg = msg.substring(msg.length() - 600);
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.files_error).setMessage(msg.isEmpty() ? getString(R.string.files_error) : msg)
            .setPositiveButton(android.R.string.ok, null).show();
    }

    private void load(String target) {
        int request = ++listingRequest;
        directoryReady = false;
        pasteButton.setEnabled(false);
        entries.clear();
        selected.clear();
        refreshSelection();
        status.setText(R.string.files_loading);
        exec(backend, FileCommands.list(target), false, r -> {
            if (request != listingRequest) return;
            if (!r.ok()) {
                status.setText(R.string.files_error);
                showError(r.out);
                return;
            }
            long started = android.os.SystemClock.elapsedRealtime();
            FileCommands.Listing l = FileCommands.parse(r.out);
            if (!l.path.startsWith("/") || r.out.indexOf('\0') < 0) {
                status.setText(R.string.files_error);
                showError(null);
                return;
            }
            path = l.path;
            directoryReady = true;
            pasteButton.setEnabled(true);
            entries.clear();
            entries.addAll(l.entries);
            FileCommands.sort(entries, sortMode);
            selected.clear();
            refreshSelection();
            renderBreadcrumb();
            status.setText(getResources().getQuantityString(R.plurals.files_count, entries.size(), entries.size()));
            CrashReporter.logSlowMainThreadWork("Render file listing", started);
        });
    }

    private void onTap(FileCommands.Entry e) {
        if (!selected.isEmpty()) { toggle(e); return; }
        String full = FileCommands.child(path, e.name);
        if (e.dir) { load(full); return; }
        List<String> actions = new ArrayList<>();
        actions.add(getString(R.string.files_view));
        actions.add(getString(R.string.files_open_terminal));
        if (backend.isRemote()) actions.add(getString(R.string.files_download));
        else actions.add(getString(R.string.files_share));
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(e.name)
            .setItems(actions.toArray(new String[0]), (d, which) -> {
                if (which == 0) view(full, e.name);
                else if (which == 1) openTerminalHere(path);
                else if (backend.isRemote()) download(Collections.singletonList(full));
                else share(full);
            }).show();
    }

    private void view(String full, String name) {
        exec(backend, FileCommands.read(full), true, r -> {
            if (!r.ok()) return;
            TextView text = label(r.out, 12, R.color.terminal_home_text);
            text.setTypeface(Typeface.MONOSPACE);
            text.setTextIsSelectable(true);
            text.setPadding(dp(16), dp(8), dp(16), dp(8));
            HorizontalScrollView h = new HorizontalScrollView(this);
            h.addView(text);
            ScrollView s = new ScrollView(this);
            s.addView(h);
            new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(name).setView(s)
                .setPositiveButton(android.R.string.ok, null).show();
        });
    }

    private void share(String full) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(full);
        String mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        Uri uri = UriUtils.getContentUri(TermuxConstants.TERMUX_FILE_SHARE_URI_AUTHORITY, full);
        Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)
            .setType(mime == null ? "application/octet-stream" : mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri("File", uri));
        try {
            startActivity(Intent.createChooser(send, getString(R.string.files_share)));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            showError(null);
        }
    }

    private void openTerminalHere(String dir) {
        if (backend.isRemote()) {
            if (!SshLauncher.runInNewSession(this, backend.label(),
                RemoteFileBackend.shellHereScript(((RemoteFileBackend) backend).host(), dir))) return;
        } else {
            Uri uri = new Uri.Builder().scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
                .path(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login").build();
            Intent i = new Intent(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE, uri);
            i.setClass(this, TermuxService.class);
            i.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, dir);
            i.putExtra(TERMUX_SERVICE.EXTRA_SESSION_ACTION,
                String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY));
            if (!SshLauncher.startSessionService(this, i)) return;
        }
        finish();
    }

    private void showMore() {
        String[] items = {getString(R.string.files_new_folder), getString(R.string.files_sort),
            getString(R.string.files_open_terminal), getString(R.string.files_refresh)};
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setItems(items, (d, w) -> {
            if (w == 0) newFolder();
            else if (w == 1) chooseSort();
            else if (w == 2) openTerminalHere(path);
            else load(path);
        }).show();
    }

    private void chooseSort() {
        String[] items = getResources().getStringArray(R.array.files_sort_modes);
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(R.string.files_sort)
            .setSingleChoiceItems(items, sortMode, (d, w) -> {
                sortMode = w;
                FileCommands.sort(entries, sortMode);
                adapter.notifyDataSetChanged();
                d.dismiss();
            }).show();
    }

    private void askName(int title, String initial, java.util.function.Consumer<String> ok) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(initial);
        input.setSelection(input.length());
        AlertDialog d = new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(title)
            .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
        d.setView(input, dp(24), 0, dp(24), 0);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (!FileCommands.validName(name)) { input.setError(getString(R.string.files_invalid_name)); return; }
            d.dismiss();
            ok.accept(name);
        });
    }

    private void newFolder() {
        String directory = path;
        askName(R.string.files_new_folder, "", name ->
            exec(backend, FileCommands.mkdir(FileCommands.child(directory, name)), true, r -> load(path)));
    }

    private void toggle(FileCommands.Entry e) {
        if (!selected.remove(e.name)) selected.add(e.name);
        refreshSelection();
    }

    private void refreshSelection() {
        selectionBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (!selected.isEmpty()) status.setText(getString(R.string.files_selected, selected.size()));
        adapter.notifyDataSetChanged();
    }

    private List<String> selectedPaths() {
        List<String> out = new ArrayList<>();
        for (FileCommands.Entry e : entries) if (selected.contains(e.name)) out.add(FileCommands.child(path, e.name));
        return out;
    }

    private void rename() {
        if (selected.size() != 1) { showError(getString(R.string.files_rename_one)); return; }
        String old = selected.iterator().next();
        String directory = path;
        askName(R.string.files_rename, old, name -> exec(backend,
            FileCommands.rename(FileCommands.child(directory, old), FileCommands.child(directory, name)), true, r -> load(path)));
    }

    private void confirmDelete() {
        List<String> paths = selectedPaths();
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(getString(R.string.files_delete_confirm, paths.size()))
            .setMessage(android.text.TextUtils.join("\n", paths))
            .setPositiveButton(R.string.files_delete, (d, w) ->
                exec(backend, FileCommands.delete(paths), true, r -> load(path)))
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void setClip(boolean move) {
        sClip = new Clip(backend, selectedPaths(), move);
        selected.clear();
        refreshSelection();
        updatePasteBar();
    }

    private void updatePasteBar() {
        if (pasteBar == null) return;
        pasteBar.setVisibility(sClip == null ? View.GONE : View.VISIBLE);
        if (sClip != null) pasteLabel.setText(getString(sClip.move ? R.string.files_clip_move : R.string.files_clip_copy,
            sClip.paths.size()));
    }

    private void paste() {
        Clip clip = sClip;
        if (clip == null || !directoryReady) return;
        if (clip.backendKey.equals(backend.key())) {
            String script = clip.move ? FileCommands.move(clip.paths, path) : FileCommands.copy(clip.paths, path);
            exec(backend, script, true, r -> { if (r.ok()) { sClip = null; updatePasteBar(); } load(path); });
            return;
        }
        // Between machines: scp in a terminal session so progress is visible.
        String script;
        if (clip.remote && !backend.isRemote()) script = RemoteFileBackend.downloadScript(clip.host, clip.paths, path);
        else if (!clip.remote && backend.isRemote()) {
            script = RemoteFileBackend.uploadScript(((RemoteFileBackend) backend).host(), clip.paths, path);
        } else { showError(getString(R.string.files_cross_host)); return; }
        if (clip.move) script += "echo '[files] move between machines copies only; delete the source manually if needed'\n";
        if (!SshLauncher.runInNewSession(this, getString(R.string.files_transfer),
            script + "echo 'Press Enter to close.'; read -r _\n")) return;
        sClip = null;
        updatePasteBar();
    }

    private void download(List<String> remotePaths) {
        String dest = TermuxConstants.TERMUX_HOME_DIR_PATH + "/downloads";
        SshLauncher.runInNewSession(this, getString(R.string.files_transfer),
            RemoteFileBackend.downloadScript(((RemoteFileBackend) backend).host(), remotePaths, dest)
                + "echo 'Saved in ~/downloads. Press Enter to close.'; read -r _\n");
    }
}
