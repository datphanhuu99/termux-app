package com.termux.app.files;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.widget.Toast;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.lock.AppLock;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.net.uri.UriUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Simple file browser for local storage or a saved SSH host. Operations run as shell commands. */
public final class FileBrowserActivity extends AppCompatActivity {
    public static final String EXTRA_HOST = "host";
    public static final String EXTRA_LOCAL_PATH = "local_path";
    public static final String EXTRA_REMOTE_FOLDER = "remote_folder";
    private static final String EXTRA_PICK_REMOTE_FOLDER = "pick_remote_folder";
    private static final String EXTRA_CHOOSE_FOLDER = "choose_folder";
    private static final String EXTRA_DOWNLOAD_SOURCES = "download_sources";
    private static final String EXTRA_SFTP = "sftp";
    private static final String STATE_PERMISSION_PENDING = "download_permission_pending";
    private static final String STATE_PICKING = "picking_download_folder";
    private static final String EXTRA_INSTALL_APK = "download_install_apk";
    private static final String STATE_PATH = "path";
    private static final String STATE_SCROLL = "scroll";
    /** Machine picked with the host chips (TMX-85): encoded host, "" for this device. */
    private static final String STATE_HOST = "browsed_host";

    private FileBackend backend;
    private final FilePaster paster = new FilePaster(new FilePaster.Host() {
        @Override public android.app.Activity activity() { return FileBrowserActivity.this; }
        @Override public FileBackend backend() { return backend; }
        @Override public String path() { return path; }
        @Override public Set<String> currentNames() { return FileBrowserActivity.this.currentNames(); }
        @Override public void exec(String script, java.util.function.Consumer<FileBackend.Result> always,
                                   java.util.function.Consumer<FileBackend.Result> done) {
            FileBrowserActivity.this.exec(script, always == null ? null : always::accept, done::accept);
        }
        @Override public void reload() { load(path); }
        @Override public void updateBar() { updatePasteBar(); }
        @Override public boolean transfer(String script, com.termux.app.ssh.SshHost target, String dest,
                                          FileClipboard.Clip clip) {
            return TransferResult.start(FileBrowserActivity.this, script, target, dest, clip);
        }
        @Override public void toast(String message) {
            Toast.makeText(FileBrowserActivity.this, message, Toast.LENGTH_SHORT).show();
        }
    });
    private String path = "";
    private boolean localStoragePending;
    private static final String STATE_LOCAL_STORAGE_PENDING = "local_storage_pending";
    /** Browser shown now; a file operation that outlives its activity refreshes this one. */
    private static WeakReference<FileBrowserActivity> sCurrent = new WeakReference<>(null);
    private List<FileCommands.Entry> entries = Collections.emptyList();
    private List<FileCommands.Entry> visibleEntries = Collections.emptyList();
    private final Set<String> selected = new HashSet<>();
    private int sortMode = FileCommands.SORT_NAME;
    private boolean showHidden = true;
    private BrowserPrefs viewPrefs;
    private int entriesSortMode = FileCommands.SORT_NAME;
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private Future<?> pendingSearch;
    private int searchRequest;

    private FileToolbar toolbar;
    private FileBreadcrumb crumbs;
    private FileSelectionBar selectionBar;
    private FileClipboardBar pasteBar;
    private TextView status;
    private View grantPermissionButton;
    private boolean allFilesPermissionBlocked;
    private EditText search;
    private ListView list;
    private boolean directoryReady;
    private Adapter adapter;
    private ProgressDialog progress;
    private int listingRequest;
    private boolean folderFlow, pickingFolder, permissionPending;
    /** Plain browsing (not a picker/transfer flow): host chips and last-folder memory apply. */
    private boolean browsing;
    private SshHost transferHost;
    private boolean pickingRemoteFolder;
    private boolean remotePickerInitialListing;
    private AppLock pickerLock;
    private View browserContent;
    private Button chooseFolderButton;
    // TMX-71: per-host last directory + scroll; null when this screen is a picker/transfer flow.
    private LastDirStore lastDirs;
    private String hostKey, rememberedPath;
    private int pendingScroll = -1;

    public static void open(Context context, SshHost host) {
        Intent i = new Intent(context, FileBrowserActivity.class);
        if (host != null) i.putExtra(EXTRA_HOST, SshHostCodec.encode(Collections.singletonList(host)));
        context.startActivity(i);
    }

    public static void openLocalFolder(Context context, String folder) {
        context.startActivity(new Intent(context, FileBrowserActivity.class).putExtra(EXTRA_LOCAL_PATH, folder));
    }

    public static Intent chooseDownloadFolder(Context context) {
        return new Intent(context, FileBrowserActivity.class).putExtra(EXTRA_CHOOSE_FOLDER, true);
    }

    public static Intent chooseRemoteFolder(Context context, SshHost host, String initialDirectory) {
        return transferIntent(context, host).putExtra(EXTRA_PICK_REMOTE_FOLDER, true)
            .putExtra(EXTRA_REMOTE_FOLDER, initialDirectory);
    }

    public static Intent downloadIntent(Context context, SshHost host, List<String> sources) {
        return transferIntent(context, host).putStringArrayListExtra(EXTRA_DOWNLOAD_SOURCES, new ArrayList<>(sources));
    }

    public static Intent sftpIntent(Context context, SshHost host) {
        return transferIntent(context, host).putExtra(EXTRA_SFTP, true);
    }

    private static Intent transferIntent(Context context, SshHost host) {
        return new Intent(context, FileBrowserActivity.class)
            .putExtra(EXTRA_HOST, SshHostCodec.encode(Collections.singletonList(host)));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        sCurrent = new WeakReference<>(this);
        folderFlow = getIntent().getBooleanExtra(EXTRA_CHOOSE_FOLDER, false)
            || getIntent().hasExtra(EXTRA_DOWNLOAD_SOURCES) || getIntent().getBooleanExtra(EXTRA_SFTP, false);
        browsing = !folderFlow && !getIntent().getBooleanExtra(EXTRA_PICK_REMOTE_FOLDER, false);
        transferHost = initialHost(state);
        backend = folderFlow || transferHost == null ? new FileBackend(this) : new RemoteFileBackend(this, transferHost);
        viewPrefs = new BrowserPrefs(this);
        sortMode = viewPrefs.sortMode();
        showHidden = viewPrefs.showHidden();
        String initial = getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        path = state == null ? (initial == null ? "" : initial) : state.getString(STATE_PATH, "");
        if (browsing) {
            lastDirs = LastDirStore.of(this);
            hostKey = backend.key();
            if (state != null) pendingScroll = state.getInt(STATE_SCROLL, -1);
            else if (initial == null) {
                rememberedPath = lastDirs.path(hostKey);
                if (rememberedPath != null) { path = rememberedPath; pendingScroll = lastDirs.scroll(hostKey, path); }
            }
        }
        if (state != null) {
            permissionPending = state.getBoolean(STATE_PERMISSION_PENDING);
            pickingFolder = state.getBoolean(STATE_PICKING);
            localStoragePending = state.getBoolean(STATE_LOCAL_STORAGE_PENDING);
        }
        pickingRemoteFolder = transferHost != null && getIntent().getBooleanExtra(EXTRA_PICK_REMOTE_FOLDER, false);
        if (pickingRemoteFolder) {
            pickingFolder = true;
            remotePickerInitialListing = state == null || state.getBoolean("remotePickerInitialListing");
            if (state == null) path = getIntent().getStringExtra(EXTRA_REMOTE_FOLDER);
            buildUi();
            pickerLock = new AppLock(this, () -> {
                listingRequest++;
                browserContent.setVisibility(View.INVISIBLE);
            }, () -> {
                browserContent.setVisibility(View.VISIBLE);
                load(path);
            });
        } else if (!folderFlow || pickingFolder) {
            buildUi();
            if (state == null && initial == null && transferHost == null && !folderFlow && rememberedPath == null) openSharedStorage(true);
            else load(path);
        } else if (!permissionPending) {
            resolveDownloadFolder(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePasteBar();
        // Back from the system permission screen (TMX-67), possibly after a recreate.
        if (localStoragePending && DownloadFolder.hasStoragePermission(this)) {
            localStoragePending = false;
            openSharedStorage(false);
        }
        if (allFilesPermissionBlocked && !needsAllFilesPermission(path)) load(path);
        if (pickerLock != null) {
            pickerLock.onResume();
            if (!pickerLock.isLocked() && listingRequest == 0) load(path);
        }
    }

    @Override
    protected void onPause() {
        if (list != null) rememberDir(list.getFirstVisiblePosition());
        super.onPause();
    }

    /** Host from the intent; plain "Files" reopens the machine browsed last (TMX-85). */
    private SshHost initialHost(Bundle state) {
        String encoded = getIntent().getStringExtra(EXTRA_HOST);
        if (browsing && state != null && state.containsKey(STATE_HOST)) encoded = state.getString(STATE_HOST);
        else if (browsing && encoded == null && !getIntent().hasExtra(EXTRA_LOCAL_PATH)) {
            return LastDirStore.lastHost(LastDirStore.of(this).lastKey(), SshHostStore.load(this), SshLauncher::hostKey);
        }
        List<SshHost> hosts = encoded == null || encoded.isEmpty() ? Collections.emptyList() : SshHostCodec.decode(encoded);
        return hosts.isEmpty() ? null : hosts.get(0);
    }

    /** TMX-85: switch machine in place and restore its last folder and scroll position. */
    private void switchHost(SshHost host) {
        String key = host == null ? LastDirStore.LOCAL : SshLauncher.hostKey(host);
        if (key.equals(hostKey) || progress != null) return;
        if (list != null) rememberDir(list.getFirstVisiblePosition());
        listingRequest++;
        transferHost = host;
        backend = host == null ? new FileBackend(this) : new RemoteFileBackend(this, host);
        hostKey = backend.key();
        selected.clear();
        allFilesPermissionBlocked = false;
        rememberedPath = lastDirs.path(hostKey);
        path = rememberedPath == null ? "" : rememberedPath;
        pendingScroll = rememberedPath == null ? -1 : lastDirs.scroll(hostKey, path);
        buildUi();
        if (rememberedPath == null && host == null) openSharedStorage(false);
        else load(path);
    }

    private void rememberDir(int scroll) {
        if (lastDirs == null || !directoryReady) return;
        String encoded = transferHost == null ? null : SshHostCodec.encode(Collections.singletonList(transferHost));
        lastDirs.remember(hostKey, encoded, path, scroll);
    }

    @Override
    protected void onStop() {
        if (pickerLock != null) pickerLock.onStop();
        super.onStop();
    }

    private void resolveDownloadFolder(boolean requestPermission) {
        File folder = DownloadFolder.configured(this);
        boolean choose = getIntent().getBooleanExtra(EXTRA_CHOOSE_FOLDER, false) || DownloadFolder.askEveryTime(this);
        try {
            boolean shared = DownloadFolder.isShared(folder);
            if ((shared || choose) && !DownloadFolder.hasStoragePermission(this)) {
                if (requestPermission) {
                    permissionPending = true;
                    if (StorageAccess.request(this)) return;
                    permissionPending = false;
                }
                folder = DownloadFolder.fallback();
                Toast.makeText(this, getString(R.string.download_permission_fallback, folder.getAbsolutePath()),
                    Toast.LENGTH_LONG).show();
            }
            if (!DownloadFolder.ensureWritable(folder)) {
                File fallback = DownloadFolder.fallback();
                Toast.makeText(this, getString(R.string.download_folder_fallback, folder, fallback), Toast.LENGTH_LONG).show();
                folder = fallback;
                if (!DownloadFolder.ensureWritable(folder)) throw new IOException(folder.getAbsolutePath());
            }
            if (choose) {
                pickingFolder = true;
                path = folder.getAbsolutePath();
                buildUi();
                load(path);
            } else {
                acceptDownloadFolder(folder);
            }
        } catch (IOException | SecurityException e) {
            showError(folder.getAbsolutePath());
        }
    }

    /** Local browsing starts in shared storage (T-124); without permission ask once, else stay in Termux home. */
    private void openSharedStorage(boolean requestPermission) {
        if (DownloadFolder.hasStoragePermission(this)) {
            load(Environment.getExternalStorageDirectory().getAbsolutePath());
            return;
        }
        if (requestPermission) {
            localStoragePending = true;
            if (StorageAccess.request(this)) return;
            localStoragePending = false;
        }
        String storage = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (needsAllFilesPermission(storage)) { load(storage); return; }
        Toast.makeText(this, R.string.files_storage_permission_needed, Toast.LENGTH_LONG).show();
        load(path.isEmpty() ? TermuxConstants.TERMUX_HOME_DIR_PATH : path);
    }

    private boolean needsAllFilesPermission(String target) {
        return StorageAccess.needsAllFilesPermission(transferHost != null, target);
    }

    private boolean consumeLocalStorageResult(int requestCode) {
        if (requestCode != PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION || !localStoragePending) return false;
        localStoragePending = false;
        openSharedStorage(false);
        return true;
    }

    private void acceptDownloadFolder(File folder) {
        try {
            if (!DownloadFolder.ensureWritable(folder)) throw new IOException(folder.getAbsolutePath());
            if (getIntent().getBooleanExtra(EXTRA_CHOOSE_FOLDER, false)) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_LOCAL_PATH, folder.getAbsolutePath()));
            } else if (transferHost == null) {
                finish();
                return;
            } else if (getIntent().getBooleanExtra(EXTRA_SFTP, false)) {
                if (!SshLauncher.runInNewSession(this, "sftp:" + transferHost.displayName(),
                    SshCommandBuilder.sftpScript(transferHost, folder.getAbsolutePath()))) {
                    if (!pickingFolder) finish();
                    return;
                }
            } else {
                List<String> sources = getIntent().getStringArrayListExtra(EXTRA_DOWNLOAD_SOURCES);
                if (sources == null || sources.isEmpty()) {
                    finish();
                    return;
                }
                boolean install = getIntent().getBooleanExtra(EXTRA_INSTALL_APK, false);
                if (!DownloadTransfer.start(this, transferHost, sources, folder, install)) {
                    if (!pickingFolder) finish();
                    return;
                }
            }
            finish();
        } catch (IOException | SecurityException e) {
            showError(folder.getAbsolutePath());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (consumeLocalStorageResult(requestCode)) return;
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION && permissionPending) {
            permissionPending = false;
            resolveDownloadFolder(false);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (consumeLocalStorageResult(requestCode)) return;
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION && permissionPending) {
            permissionPending = false;
            resolveDownloadFolder(false);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_PATH, path);
        if (browsing) out.putString(STATE_HOST,
            transferHost == null ? "" : SshHostCodec.encode(Collections.singletonList(transferHost)));
        if (list != null) out.putInt(STATE_SCROLL, list.getFirstVisiblePosition());
        out.putBoolean(STATE_PERMISSION_PENDING, permissionPending);
        out.putBoolean(STATE_PICKING, pickingFolder);
        out.putBoolean(STATE_LOCAL_STORAGE_PENDING, localStoragePending);
        out.putBoolean("remotePickerInitialListing", remotePickerInitialListing);
    }

    @Override
    protected void onDestroy() {
        searchExecutor.shutdownNow();
        if (sCurrent.get() == this) sCurrent.clear();
        if (progress != null) { progress.dismiss(); progress = null; }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (folderFlow || (pickerLock != null && pickerLock.isLocked())) { finish(); return; }
        if (!selected.isEmpty()) { selected.clear(); refreshSelection(); return; }
        if (!path.isEmpty() && !path.equals("/")) { load(FileCommands.parent(path)); return; }
        super.onBackPressed();
    }

    // ---------- UI ----------

    private int c(int id) { return FileBrowserViews.color(this, id); }

    private int dp(int v) { return FileBrowserViews.dp(this, v); }

    private int dimen(int id) { return FileBrowserViews.dimen(this, id); }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.terminal_ui_surface));
        root.setFocusableInTouchMode(true);
        root.setFitsSystemWindows(true);

        toolbar = new FileToolbar(this, new FileToolbar.Listener() {
            @Override public void onBack() { goUpOrClose(); }
            @Override public void onTitle(View anchor) {
                FileMenus.machines(anchor, SshHostStore.load(FileBrowserActivity.this), backend.key(),
                    FileBrowserActivity.this::switchHost);
            }
            @Override public void onSearch() { toggleSearch(); }
            @Override public void onMenu(View anchor) { showMore(anchor); }
            @Override public void onClose() { finish(); }
        });
        boolean switchable = browsing && !pickingFolder;
        toolbar.setTitle(pickingRemoteFolder ? getString(R.string.share_upload_folder)
            : pickingFolder ? getString(R.string.download_folder)
            : transferHost == null ? getString(R.string.desktop_this_device) : backend.label(), switchable);
        toolbar.showSearch(!pickingFolder);
        toolbar.showMenu(!pickingRemoteFolder);
        root.addView(toolbar);

        search = FileBrowserViews.searchField(this);
        search.setVisibility(View.GONE);
        int gap = dimen(R.dimen.terminal_ui_gap);
        int padding = dimen(R.dimen.terminal_ui_padding);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(padding, 0, padding, gap);
        root.addView(search, searchParams);

        crumbs = new FileBreadcrumb(this);
        root.addView(crumbs);

        status = label("", 13, R.color.terminal_home_secondary);
        status.setPaddingRelative(padding, gap / 2, padding, gap / 2);
        root.addView(status);
        grantPermissionButton = button(getString(R.string.files_grant_permission), v -> StorageAccess.openAllFilesAccessSettings(this), false);
        grantPermissionButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams grantParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        grantParams.setMarginStart(dp(12));
        root.addView(grantPermissionButton, grantParams);

        list = new ListView(this);
        list.setDivider(new ColorDrawable(c(R.color.terminal_ui_card)));
        list.setDividerHeight(dimen(R.dimen.quick_menu_divider));
        list.setDrawSelectorOnTop(true);
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < visibleEntries.size()) onTap(adapter.getItem(pos));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pickingFolder || pos < 0 || pos >= visibleEntries.size()) return false;
            FileCommands.Entry entry = adapter.getItem(pos);
            if (entry.dir && selected.isEmpty() && FileClipboard.get() != null && directoryReady) {
                FileMenus.show(v, java.util.Arrays.asList(getString(R.string.files_paste), getString(R.string.files_select)),
                    which -> { if (which == 0) paster.paste(FileCommands.child(path, entry.name)); else toggle(entry); });
                return true;
            }
            toggle(entry);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                applySearch();
                list.setSelection(0);
            }
            @Override public void afterTextChanged(Editable text) {}
        });

        selectionBar = new FileSelectionBar(this);
        if (backend.isRemote()) {
            selectionBar.addAction(R.drawable.ic_file_browser_download, R.string.files_download_short,
                () -> download(selectedPaths()));
        }
        selectionBar.addAction(R.drawable.ic_file_browser_copy, R.string.files_copy, () -> setClip(false));
        selectionBar.addAction(R.drawable.ic_file_browser_move, R.string.files_move, () -> setClip(true));
        selectionBar.addAction(R.drawable.ic_file_browser_rename, R.string.files_rename, this::rename);
        selectionBar.addAction(R.drawable.ic_file_browser_delete, R.string.files_delete, this::confirmDelete);
        root.addView(selectionBar);

        pasteBar = new FileClipboardBar(this, this::paste, this::clearClipWithUndo,
            () -> new ClipboardSheet(this, this::updatePasteBar).show());
        root.addView(pasteBar);
        if (pickingFolder) {
            chooseFolderButton = button(getString(R.string.download_use_folder),
                v -> {
                    if (pickingRemoteFolder) {
                        if (pickerLock.isLocked()) return;
                        setResult(RESULT_OK, new Intent().putExtra(EXTRA_REMOTE_FOLDER, path));
                        finish();
                    } else acceptDownloadFolder(new File(path));
                }, false);
            FileBrowserViews.stylePrimary(this, chooseFolderButton);
            LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chooseParams.gravity = Gravity.END;
            chooseParams.setMargins(padding, gap, padding, gap);
            root.addView(chooseFolderButton, chooseParams);
        }

        browserContent = root;
        setContentView(root);
        root.requestFocus();
    }

    /** Toolbar ←: one folder up; at the root (or in a picker/transfer flow) close the screen. */
    private void goUpOrClose() {
        if (folderFlow || pickingFolder || path.isEmpty() || path.equals("/")) { finish(); return; }
        load(FileCommands.parent(path));
    }

    private void toggleSearch() {
        boolean show = search.getVisibility() != View.VISIBLE;
        search.setVisibility(show ? View.VISIBLE : View.GONE);
        android.view.inputmethod.InputMethodManager ime = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (show) {
            search.requestFocus();
            if (ime != null) ime.showSoftInput(search, 0);
        } else {
            search.setText("");
            if (ime != null) ime.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
    }

    private TextView label(String text, int size, int color) { return FileBrowserViews.label(this, text, size, color); }

    private Button button(String text, View.OnClickListener l, boolean destructive) {
        return FileBrowserViews.button(this, text, l, destructive);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return visibleEntries.size(); }
        @Override public FileCommands.Entry getItem(int i) { return visibleEntries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            FileRowView row = convert == null ? new FileRowView(FileBrowserActivity.this) : (FileRowView) convert;
            FileCommands.Entry entry = getItem(i);
            row.bind(entry, selected.contains(entry.name));
            return row;
        }
    }

    // ---------- actions ----------

    private interface Done { void run(FileBackend.Result r); }

    private FileBackend.Result runCommand(String script) {
        try {
            return backend.run(script);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new FileBackend.Result(-1, "");
        } catch (IOException | RuntimeException e) {
            return new FileBackend.Result(-1, String.valueOf(e.getMessage()));
        }
    }

    private void exec(String script, Done done) { exec(script, null, done); }

    /** {@code always} runs even if the activity was destroyed meanwhile (e.g. clipboard bookkeeping). */
    private void exec(String script, Done always, Done done) {
        CrashReporter.action("Run file operation");
        if (progress != null) return;
        progress = new ProgressDialog(this, R.style.TermuxTerminalLinkDialog);
        progress.setMessage(getString(R.string.files_working));
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            FileBackend.Result result = runCommand(script);
            runOnUiThread(() -> {
                if (progress != null) { progress.dismiss(); progress = null; }
                if (always != null) always.run(result);
                if (isFinishing() || isDestroyed()) { onFinishedAfterDestroy(result); return; }
                if (!result.ok()) showError(result.out);
                done.run(result);
            });
        }, "TermuxFiles").start();
    }

    /** The activity was recreated while the operation ran: report errors and refresh the new browser. */
    private void onFinishedAfterDestroy(FileBackend.Result result) {
        if (!result.ok()) {
            String msg = result.out == null ? "" : result.out.trim();
            Toast.makeText(getApplicationContext(), msg.isEmpty() ? getString(R.string.files_error) : msg,
                Toast.LENGTH_LONG).show();
        }
        FileBrowserActivity current = sCurrent.get();
        if (current == null || current == this || current.isFinishing() || current.isDestroyed()
            || current.pasteBar == null || current.path.isEmpty()) return;
        current.updatePasteBar();
        current.load(current.path);
    }

    /** A transfer session ended: refresh the paste bar and the listing of the browser on screen. */
    static void refreshCurrent() {
        FileBrowserActivity current = sCurrent.get();
        if (current == null || current.isFinishing() || current.isDestroyed()
            || current.pasteBar == null || current.path.isEmpty()) return;
        current.updatePasteBar();
        current.load(current.path);
    }

    private void showError(String out) {
        String msg = out == null ? "" : out.trim();
        if (msg.length() > 600) msg = msg.substring(msg.length() - 600);
        AlertDialog dialog = new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.files_error).setMessage(msg.isEmpty() ? getString(R.string.files_error) : msg)
            .setPositiveButton(android.R.string.ok, null).create();
        if (folderFlow && !pickingFolder) dialog.setOnDismissListener(d -> finish());
        dialog.show();
    }

    private void load(String target) {
        int request = ++listingRequest;
        directoryReady = false;
        pasteBar.update(pickingFolder ? null : FileClipboard.get(), false);
        if (chooseFolderButton != null) chooseFolderButton.setEnabled(false);
        entries = Collections.emptyList();
        selected.clear();
        if (!target.equals(path)) search.setText("");
        applySearch();
        if (grantPermissionButton != null) grantPermissionButton.setVisibility(View.GONE);
        allFilesPermissionBlocked = false;
        if (needsAllFilesPermission(target)) {
            // TMX-78: without "All files access" the listing just fails; explain and offer the setting.
            path = target;
            allFilesPermissionBlocked = true;
            status.setText(R.string.files_need_all_files_permission);
            if (grantPermissionButton != null) grantPermissionButton.setVisibility(View.VISIBLE);
            return;
        }
        status.setText(R.string.files_loading);
        String command = pickingRemoteFolder
            ? FileCommands.listForRemotePicker(target, remotePickerInitialListing && target.equals(path))
            : FileCommands.list(target);
        CrashReporter.action("List files");
        int requestedSort = sortMode;
        boolean foldersOnly = pickingFolder;
        new Thread(() -> {
            FileBackend.Result result = runCommand(command);
            FileCommands.Listing listing = result.ok() && result.out.indexOf('\0') >= 0
                ? FileCommands.parse(result.out) : null;
            if (listing != null) {
                if (foldersOnly) {
                    int folders = 0;
                    for (FileCommands.Entry entry : listing.entries) {
                        if (entry.dir) listing.entries.set(folders++, entry);
                    }
                    listing.entries.subList(folders, listing.entries.size()).clear();
                }
                FileCommands.sort(listing.entries, requestedSort);
            }
            runOnUiThread(() -> renderListing(request, requestedSort, result, listing, target));
        }, "TermuxFiles").start();
    }

    private void renderListing(int request, int requestedSort, FileBackend.Result result,
                               FileCommands.Listing listing, String target) {
        if (isFinishing() || isDestroyed() || request != listingRequest) return;
        if (listing == null || !listing.path.startsWith("/")) {
            if (rememberedPath != null) {
                // TMX-71: the remembered folder is gone/unreadable; walk to its parent, then home.
                String next = LastDirStore.fallback(rememberedPath, target);
                if (next != null) {
                    if (target.equals(rememberedPath)) {
                        lastDirs.forget(hostKey);
                        Toast.makeText(this, getString(R.string.files_last_dir_missing, rememberedPath), Toast.LENGTH_LONG).show();
                    }
                    pendingScroll = -1;
                    if (next.isEmpty() && transferHost == null) { rememberedPath = null; openSharedStorage(false); }
                    else load(next);
                    return;
                }
                rememberedPath = null;
            }
            status.setText(R.string.files_error);
            if (!pickingRemoteFolder) showError(result.ok() ? null : result.out);
            else if (!result.ok() && !result.out.isEmpty()) status.setText(result.out);
            return;
        }
        long started = android.os.SystemClock.elapsedRealtime();
        path = listing.path;
        remotePickerInitialListing = false;
        directoryReady = true;
        pasteBar.update(pickingFolder ? null : FileClipboard.get(), true);
        if (chooseFolderButton != null) chooseFolderButton.setEnabled(true);
        entries = listing.entries;
        entriesSortMode = requestedSort;
        selected.clear();
        applySearch();
        crumbs.show(path, this::load);
        rememberedPath = null;
        int scroll = pendingScroll > 0 && pendingScroll < visibleEntries.size() ? pendingScroll : 0;
        if (scroll > 0) list.setSelection(scroll);
        pendingScroll = -1;
        rememberDir(scroll);
        CrashReporter.logSlowMainThreadWork("Render file listing", started);
    }

    private void onTap(FileCommands.Entry e) {
        if (!selected.isEmpty()) { toggle(e); return; }
        String full = FileCommands.child(path, e.name);
        if (e.dir) { load(full); return; }
        if (preview(e, full)) return;
        boolean apk = ApkInstaller.isApk(e.name);
        if (apk && !backend.isRemote()) { ApkInstaller.install(this, full); return; }
        List<String> actions = new ArrayList<>();
        if (apk) actions.add(getString(R.string.files_download_install));
        actions.add(getString(R.string.files_view));
        actions.add(getString(R.string.files_open_terminal));
        if (backend.isRemote()) actions.add(getString(R.string.files_download));
        else actions.add(getString(R.string.files_share));
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(e.name)
            .setItems(actions.toArray(new String[0]), (d, item) -> {
                if (apk && item == 0) { downloadAndInstall(full); return; }
                int which = apk ? item - 1 : item;
                if (which == 0) view(full, e.name);
                else if (which == 1) openTerminalHere(path);
                else if (backend.isRemote()) download(Collections.singletonList(full));
                else share(full);
            }).show();
    }

    /** TMX-89: text and images open in-app; returns false for other types. */
    private boolean preview(FileCommands.Entry e, String full) {
        FilePreview.Kind kind = FilePreview.kind(e.name, e.size, backend.isRemote());
        if (kind == FilePreview.Kind.TEXT) {
            exec(FilePreview.readText(full), r -> { if (r.ok()) FileDialogs.showText(this, e.name, r.out); });
        } else if (kind == FilePreview.Kind.IMAGE && !backend.isRemote()) {
            ImagePreview.show(this, new File(full));
        } else if (kind == FilePreview.Kind.IMAGE) {
            exec(FilePreview.readBase64(full), r -> {
                if (r.ok()) ImagePreview.show(this, ImagePreview.cacheRemote(this, e.name, r.out));
            });
        }
        return kind != FilePreview.Kind.NONE;
    }

    private void view(String full, String name) {
        exec(FileCommands.read(full), r -> {
            if (r.ok()) FileDialogs.showText(this, name, r.out);
        });
    }

    private void share(String full) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(full);
        String mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.ROOT));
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

    private void showMore(View anchor) {
        if (pickingFolder) {
            List<String> items = new ArrayList<>(java.util.Arrays.asList(getString(R.string.files_new_folder),
                getString(R.string.files_refresh), getString(R.string.download_termux_home)));
            if (DownloadFolder.hasStoragePermission(this)) items.add(getString(R.string.download_shared_storage));
            FileMenus.show(anchor, items, which -> {
                if (which == 0) newFolder();
                else if (which == 1) load(path);
                else if (which == 2) load(TermuxConstants.TERMUX_HOME_DIR_PATH);
                else load(Environment.getExternalStorageDirectory().getAbsolutePath());
            });
            return;
        }
        List<String> items = new ArrayList<>(java.util.Arrays.asList(getString(R.string.files_new_folder),
            getString(R.string.files_sort), getString(showHidden ? R.string.files_hide_hidden : R.string.files_show_hidden),
            getString(R.string.files_open_terminal), getString(R.string.files_refresh)));
        if (transferHost == null) {
            items.add(getString(R.string.download_shared_storage));
            items.add(getString(R.string.download_termux_home));
        }
        FileMenus.show(anchor, items, w -> {
            if (w == 0) { if (directoryReady) newFolder(); }
            else if (w == 1) chooseSort();
            else if (w == 2) toggleHidden();
            else if (w == 3) openTerminalHere(path);
            else if (w == 4) load(path);
            else if (w == 5) openSharedStorage(true);
            else load(TermuxConstants.TERMUX_HOME_DIR_PATH);
        });
    }

    private void chooseSort() {
        FileDialogs.chooseSort(this, sortMode, w -> {
            sortMode = w;
            viewPrefs.setSortMode(w);
            applySearch();
        });
    }

    private void toggleHidden() {
        showHidden = !showHidden;
        viewPrefs.setShowHidden(showHidden);
        applySearch();
    }

    private void askName(int title, String initial, java.util.function.Consumer<String> ok) {
        FileDialogs.askName(this, title, initial, ok);
    }

    private void newFolder() {
        String directory = path;
        askName(R.string.files_new_folder, "", name ->
            exec(FileCommands.mkdir(FileCommands.child(directory, name)), r -> load(path)));
    }

    private void toggle(FileCommands.Entry e) {
        if (!selected.remove(e.name)) selected.add(e.name);
        refreshSelection();
    }

    private void applySearch() {
        int request = ++searchRequest;
        if (pendingSearch != null) {
            pendingSearch.cancel(false);
            pendingSearch = null;
        }
        String query = search.getText().toString();
        int requestedSort = sortMode;
        boolean needsSort = entriesSortMode != requestedSort;
        boolean hidden = showHidden;
        if (entries.isEmpty() || (query.isEmpty() && !needsSort && hidden)) {
            visibleEntries = entries;
            refreshSelection();
            return;
        }
        List<FileCommands.Entry> snapshot = entries;
        pendingSearch = searchExecutor.submit(() -> {
            List<FileCommands.Entry> sorted = needsSort ? new ArrayList<>(snapshot) : snapshot;
            if (needsSort) FileCommands.sort(sorted, requestedSort);
            List<FileCommands.Entry> matches = FileCommands.filter(sorted, query, hidden);
            Set<String> matchingNames = new HashSet<>();
            if (!query.isEmpty() || !hidden) {
                for (FileCommands.Entry entry : matches) matchingNames.add(entry.name);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || request != searchRequest) return;
                entries = sorted;
                entriesSortMode = requestedSort;
                visibleEntries = matches;
                if (!query.isEmpty() || !hidden) selected.retainAll(matchingNames);
                refreshSelection();
            });
        });
    }

    private void refreshSelection() {
        selectionBar.update(selected.size());
        if (directoryReady) {
            int count = visibleEntries.size();
            status.setText(getResources().getQuantityString(R.plurals.files_count, count, count));
        }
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
        askName(R.string.files_rename, old, name -> exec(
            FileCommands.rename(FileCommands.child(directory, old), FileCommands.child(directory, name)), r -> load(path)));
    }

    private void confirmDelete() {
        List<String> paths = selectedPaths();
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(getString(R.string.files_delete_confirm, paths.size()))
            .setMessage(android.text.TextUtils.join("\n", paths))
            .setPositiveButton(R.string.files_delete, (d, w) ->
                exec(FileCommands.delete(paths), r -> load(path)))
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void setClip(boolean move) {
        Set<String> dirs = new HashSet<>();
        for (FileCommands.Entry e : entries) if (e.dir && selected.contains(e.name)) dirs.add(FileCommands.child(path, e.name));
        FileClipboard.set(new FileClipboard.Clip(backend, selectedPaths(), move, dirs));
        selected.clear();
        refreshSelection();
        updatePasteBar();
    }

    private Set<String> currentNames() {
        Set<String> names = new HashSet<>();
        for (FileCommands.Entry e : entries) names.add(e.name);
        return names;
    }

    private void updatePasteBar() {
        if (pasteBar == null) return;
        pasteBar.update(pickingFolder ? null : FileClipboard.get(), directoryReady);
    }

    private void clearClipWithUndo() {
        FileClipboard.Clip old = FileClipboard.get();
        FileClipboard.clear();
        updatePasteBar();
        if (old == null) return;
        com.google.android.material.snackbar.Snackbar.make(pasteBar, R.string.files_clip_cleared, 6000)
            .setAction(R.string.files_undo, v -> {
                if (FileClipboard.get() == null) FileClipboard.set(old);
                updatePasteBar();
            }).show();
    }

    private void paste() {
        if (directoryReady) paster.paste(path);
    }

    private void downloadAndInstall(String remotePath) {
        startActivity(downloadIntent(this, ((RemoteFileBackend) backend).host(), Collections.singletonList(remotePath))
            .putExtra(EXTRA_INSTALL_APK, true));
    }

    private void download(List<String> remotePaths) {
        startActivity(downloadIntent(this, ((RemoteFileBackend) backend).host(), remotePaths));
    }
}
