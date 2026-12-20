package com.termux.app.files;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.widget.Toast;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.lock.AppLock;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;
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
    private static final String EXTRA_CLIP_ID = "download_clip_id";
    private static final String STATE_PATH = "path";
    private static final String STATE_SCROLL = "scroll";

    private FileBackend backend;
    private String path = "";
    private boolean localStoragePending;
    private static final String STATE_LOCAL_STORAGE_PENDING = "local_storage_pending";
    /** Browser shown now; a file operation that outlives its activity refreshes this one. */
    private static WeakReference<FileBrowserActivity> sCurrent = new WeakReference<>(null);
    private List<FileCommands.Entry> entries = Collections.emptyList();
    private List<FileCommands.Entry> visibleEntries = Collections.emptyList();
    private final Set<String> selected = new HashSet<>();
    private int sortMode = FileCommands.SORT_NAME;
    private int entriesSortMode = FileCommands.SORT_NAME;
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private Future<?> pendingSearch;
    private int searchRequest;

    private LinearLayout breadcrumb, pasteBar;
    private TextView status, pasteLabel;
    private View grantPermissionButton;
    private boolean allFilesPermissionBlocked;
    private Button pasteButton, floatingAction;
    private EditText search;
    private ListView list;
    private HorizontalScrollView crumbScroll, selectionScroll;
    private boolean directoryReady;
    private Adapter adapter;
    private ProgressDialog progress;
    private int listingRequest;
    private boolean folderFlow, pickingFolder, permissionPending;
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
        String encoded = getIntent().getStringExtra(EXTRA_HOST);
        List<SshHost> hosts = encoded == null ? Collections.emptyList() : SshHostCodec.decode(encoded);
        transferHost = hosts.isEmpty() ? null : hosts.get(0);
        folderFlow = getIntent().getBooleanExtra(EXTRA_CHOOSE_FOLDER, false)
            || getIntent().hasExtra(EXTRA_DOWNLOAD_SOURCES) || getIntent().getBooleanExtra(EXTRA_SFTP, false);
        backend = folderFlow || transferHost == null ? new FileBackend(this) : new RemoteFileBackend(this, transferHost);
        String initial = getIntent().getStringExtra(EXTRA_LOCAL_PATH);
        path = state == null ? (initial == null ? "" : initial) : state.getString(STATE_PATH, "");
        if (!folderFlow && !getIntent().getBooleanExtra(EXTRA_PICK_REMOTE_FOLDER, false)) {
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
                if (requestPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    permissionPending = true;
                    if (PermissionUtils.isLegacyExternalStoragePossible(this) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        if (PermissionUtils.requestLegacyStorageExternalPermission(this,
                            PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION)) return;
                    } else if (PermissionUtils.requestManageStorageExternalPermission(this,
                        PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) == null) return;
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
        if (requestPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            localStoragePending = true;
            if (PermissionUtils.isLegacyExternalStoragePossible(this) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                if (PermissionUtils.requestLegacyStorageExternalPermission(this,
                    PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION)) return;
            } else if (PermissionUtils.requestManageStorageExternalPermission(this,
                PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) == null) return;
            localStoragePending = false;
        }
        String storage = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (needsAllFilesPermission(storage)) { load(storage); return; }
        Toast.makeText(this, R.string.files_storage_permission_needed, Toast.LENGTH_LONG).show();
        load(path.isEmpty() ? TermuxConstants.TERMUX_HOME_DIR_PATH : path);
    }

    private boolean needsAllFilesPermission(String target) {
        if (transferHost != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || target == null) return false;
        if (!(target.startsWith("/storage") || target.startsWith("/sdcard"))) return false;
        return !Environment.isExternalStorageManager();
    }

    private void openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:" + getPackageName()));
        if (intent.resolveActivity(getPackageManager()) == null)
            intent = new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, R.string.files_storage_permission_needed, Toast.LENGTH_LONG).show();
        }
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
                if (!DownloadTransfer.start(this, transferHost, sources, folder)) {
                    if (!pickingFolder) finish();
                    return;
                }
                if (FileClipboard.get() != null && FileClipboard.get().id.equals(getIntent().getStringExtra(EXTRA_CLIP_ID))) FileClipboard.clear();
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

    private int c(int id) { return ContextCompat.getColor(this, id); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private int dimen(int id) { return getResources().getDimensionPixelSize(id); }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.terminal_ui_surface));
        root.setFocusableInTouchMode(true);
        root.setFitsSystemWindows(true);

        LinearLayout top = bar();
        // Always-visible way back to the terminal: Back only walks up folders.
        Button close = button("✕", v -> finish(), false);
        close.setContentDescription(getString(R.string.files_close));
        top.addView(close);
        TextView title = label(pickingRemoteFolder ? getString(R.string.share_upload_folder)
            : pickingFolder ? getString(R.string.download_folder)
            : getString(R.string.files_title) + " · " + backend.label(), 18, R.color.terminal_ui_text);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(null, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(button(getString(R.string.files_up), v -> { if (!path.equals("/")) load(FileCommands.parent(path)); }, false));
        if (!pickingRemoteFolder) top.addView(button(getString(R.string.files_more), v -> showMore(), false));
        root.addView(top);

        int gap = dimen(R.dimen.terminal_ui_gap);
        int padding = dimen(R.dimen.terminal_ui_padding);
        search = new AppCompatEditText(this);
        search.setSingleLine();
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        search.setTextSize(16);
        search.setTextColor(c(R.color.terminal_ui_text));
        search.setHintTextColor(c(R.color.terminal_ui_secondary));
        search.setHint(R.string.files_search_hint);
        search.setBackgroundResource(R.drawable.terminal_ui_pill);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_file_browser_search, 0, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(search, ColorStateList.valueOf(c(R.color.terminal_ui_secondary)));
        search.setCompoundDrawablePadding(gap);
        search.setPaddingRelative(padding, 0, padding, 0);
        search.setMinHeight(dimen(R.dimen.terminal_ui_touch_target));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(padding, gap, padding, gap);
        root.addView(search, searchParams);

        crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        breadcrumb = new LinearLayout(this);
        breadcrumb.setPaddingRelative(padding, 0, padding, 0);
        crumbScroll.addView(breadcrumb);
        root.addView(crumbScroll);

        status = label("", 13, R.color.terminal_home_secondary);
        status.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(status);
        grantPermissionButton = button(getString(R.string.files_grant_permission), v -> openAllFilesAccessSettings(), false);
        grantPermissionButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams grantParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        grantParams.setMarginStart(dp(12));
        root.addView(grantPermissionButton, grantParams);

        list = new ListView(this);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(gap);
        list.setDrawSelectorOnTop(true);
        list.setPaddingRelative(padding, 0, padding, gap);
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < visibleEntries.size()) onTap(adapter.getItem(pos));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pickingFolder || pos < 0 || pos >= visibleEntries.size()) return false;
            toggle(adapter.getItem(pos));
            return true;
        });
        FrameLayout listContainer = new FrameLayout(this);
        listContainer.addView(list, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(listContainer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                applySearch();
                list.setSelection(0);
            }
            @Override public void afterTextChanged(Editable text) {}
        });

        floatingAction = button("", v -> {
            if (!directoryReady) return;
            if (canUpload()) paste();
            else newFolder();
        }, false);
        floatingAction.setVisibility(View.GONE);
        floatingAction.setElevation(dimen(R.dimen.terminal_ui_floating_elevation));
        floatingAction.setCompoundDrawablePadding(gap);
        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.END);
        actionParams.setMarginEnd(padding);
        actionParams.bottomMargin = gap;
        listContainer.addView(floatingAction, actionParams);
        floatingAction.addOnLayoutChangeListener((v, left, actionTop, right, bottom, oldLeft, oldTop, oldRight,
            oldBottom) -> updateListPadding());

        LinearLayout selectionBar = bar();
        if (backend.isRemote()) {
            selectionBar.addView(button(getString(R.string.files_download), v -> download(selectedPaths()), false));
        }
        selectionBar.addView(button(getString(R.string.files_copy), v -> setClip(false), false));
        selectionBar.addView(button(getString(R.string.files_move), v -> setClip(true), false));
        selectionBar.addView(button(getString(R.string.files_rename), v -> rename(), false));
        selectionBar.addView(button(getString(R.string.files_delete), v -> confirmDelete(), true));
        selectionScroll = new HorizontalScrollView(this);
        selectionScroll.setHorizontalScrollBarEnabled(false);
        selectionScroll.setVisibility(View.GONE);
        selectionScroll.addView(selectionBar);
        root.addView(selectionScroll);

        pasteBar = bar();
        pasteLabel = label("", 14, R.color.terminal_home_text);
        pasteBar.addView(pasteLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        pasteButton = button(getString(R.string.files_paste), v -> paste(), false);
        pasteButton.setEnabled(false);
        pasteBar.addView(pasteButton);
        pasteBar.addView(button(getString(android.R.string.cancel), v -> { FileClipboard.clear(); updatePasteBar(); }, false));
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
            stylePrimary(chooseFolderButton);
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

    private LinearLayout bar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(6), dp(6));
        bar.setBackgroundColor(c(R.color.terminal_ui_surface));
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
        Button b = new AppCompatButton(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(c(destructive ? R.color.terminal_ui_text : R.color.terminal_ui_accent));
        int touchTarget = dimen(R.dimen.terminal_ui_touch_target);
        b.setMinWidth(touchTarget);
        b.setMinimumWidth(touchTarget);
        b.setMinHeight(touchTarget);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void stylePrimary(Button button) {
        button.setBackgroundResource(R.drawable.terminal_ui_primary);
        button.setTextColor(new ColorStateList(
            new int[][] {new int[] {-android.R.attr.state_enabled}, new int[] {}},
            new int[] {c(R.color.terminal_ui_secondary), c(R.color.terminal_ui_on_accent)}));
        int padding = dimen(R.dimen.terminal_ui_padding);
        button.setPaddingRelative(padding, 0, padding, 0);
    }

    private boolean canUpload() {
        return !pickingFolder && backend.isRemote() && FileClipboard.get() != null && !FileClipboard.get().remote;
    }

    private void updateFloatingAction() {
        boolean visible = directoryReady && !pickingRemoteFolder && selected.isEmpty();
        floatingAction.setVisibility(visible ? View.VISIBLE : View.GONE);
        updateListPadding();
        boolean upload = canUpload();
        pasteButton.setVisibility(visible && upload ? View.GONE : View.VISIBLE);
        if (!visible) return;
        floatingAction.setText(upload ? R.string.share_upload_send : R.string.files_new_folder);
        floatingAction.setCompoundDrawablesRelativeWithIntrinsicBounds(
            upload ? R.drawable.ic_file_browser_upload : R.drawable.ic_file_browser_new_folder, 0, 0, 0);
        if (pickingFolder) {
            floatingAction.setBackgroundResource(R.drawable.terminal_ui_pill);
            floatingAction.setTextColor(c(R.color.terminal_ui_text));
        } else {
            stylePrimary(floatingAction);
        }
        TextViewCompat.setCompoundDrawableTintList(floatingAction,
            ColorStateList.valueOf(floatingAction.getCurrentTextColor()));
    }

    private void updateListPadding() {
        int gap = dimen(R.dimen.terminal_ui_gap);
        int bottom = floatingAction.getVisibility() == View.VISIBLE
            ? floatingAction.getHeight() + 2 * gap : gap;
        if (list.getPaddingBottom() != bottom) {
            list.setPaddingRelative(list.getPaddingStart(), list.getPaddingTop(), list.getPaddingEnd(), bottom);
        }
    }

    private void renderBreadcrumb() {
        breadcrumb.removeAllViews();
        StringBuilder acc = new StringBuilder();
        addCrumb("/", "/");
        for (String part : path.split("/")) {
            if (part.isEmpty()) continue;
            acc.append('/').append(part);
            addCrumb(part, acc.toString());
        }
        crumbScroll.post(() -> crumbScroll.scrollTo(
            crumbScroll.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 0 : breadcrumb.getWidth(), 0));
    }

    private void addCrumb(String text, String target) {
        boolean current = target.equals(path);
        Button chip = button(text, v -> load(target), false);
        chip.setTextColor(c(current ? R.color.terminal_ui_accent : R.color.terminal_ui_secondary));
        chip.setBackgroundResource(current ? R.drawable.terminal_ui_selected : R.drawable.terminal_ui_pill);
        chip.setSelected(current);
        chip.setSingleLine();
        chip.setMaxWidth(dp(200));
        chip.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(dimen(R.dimen.terminal_ui_gap));
        breadcrumb.addView(chip, params);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return visibleEntries.size(); }
        @Override public FileCommands.Entry getItem(int i) { return visibleEntries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            FileRow row = convert == null ? new FileRow() : (FileRow) convert;
            row.bind(getItem(i));
            return row;
        }
    }

    private final class FileRow extends LinearLayout {
        private final ImageView icon;
        private final TextView name, metadata;

        FileRow() {
            super(FileBrowserActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);
            int padding = dimen(R.dimen.terminal_ui_padding);
            int gap = dimen(R.dimen.terminal_ui_gap);
            setPaddingRelative(padding, gap, padding, gap);
            setMinimumHeight(dp(64));

            icon = new ImageView(FileBrowserActivity.this);
            icon.setImageTintList(ColorStateList.valueOf(c(R.color.terminal_ui_secondary)));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int iconSize = dimen(R.dimen.terminal_ui_icon_size);
            LayoutParams iconParams = new LayoutParams(iconSize, iconSize);
            iconParams.setMarginEnd(padding);
            addView(icon, iconParams);

            LinearLayout details = new LinearLayout(FileBrowserActivity.this);
            details.setOrientation(VERTICAL);
            name = label("", 16, R.color.terminal_ui_text);
            name.setTypeface(null, Typeface.BOLD);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            details.addView(name);
            metadata = label("", 13, R.color.terminal_ui_secondary);
            details.addView(metadata);
            addView(details, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }

        void bind(FileCommands.Entry entry) {
            boolean checked = selected.contains(entry.name);
            setActivated(checked);
            setBackgroundResource(checked ? R.drawable.terminal_ui_selected_card : R.drawable.terminal_ui_card);
            icon.setImageResource(fileIcon(entry));
            name.setText(entry.name);
            String date = android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", entry.mtime * 1000L).toString();
            metadata.setText(FileCommands.humanSize(entry.size) + " · " + date);
        }
    }

    private static int fileIcon(FileCommands.Entry entry) {
        if (entry.dir) return R.drawable.ic_file_browser_folder;
        int dot = entry.name.lastIndexOf('.');
        String extension = dot < 0 ? "" : entry.name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (mime != null && mime.startsWith("image/")) return R.drawable.ic_file_browser_image;
        switch (extension) {
            case "heic": case "heif": case "avif": case "svg":
                return R.drawable.ic_file_browser_image;
            case "zip": case "tar": case "gz": case "tgz": case "xz": case "bz2": case "zst":
            case "7z": case "rar": case "jar": case "apk": case "deb": case "rpm":
                return R.drawable.ic_file_browser_archive;
            case "sh": case "bash": case "zsh": case "fish": case "py": case "js": case "jsx":
            case "ts": case "tsx": case "java": case "kt": case "kts": case "go": case "rs":
            case "c": case "cpp": case "h": case "hpp": case "rb": case "php": case "lua":
            case "swift": case "cs": case "sql": case "html": case "css": case "json":
            case "xml": case "yaml": case "yml": case "toml":
                return R.drawable.ic_file_browser_code;
            default:
                return R.drawable.ic_file_browser_file;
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
        pasteButton.setEnabled(false);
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
        pasteButton.setEnabled(true);
        if (chooseFolderButton != null) chooseFolderButton.setEnabled(true);
        entries = listing.entries;
        entriesSortMode = requestedSort;
        selected.clear();
        applySearch();
        renderBreadcrumb();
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
        exec(FileCommands.read(full), r -> {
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

    private void showMore() {
        if (pickingFolder) {
            boolean shared = DownloadFolder.hasStoragePermission(this);
            List<String> items = new ArrayList<>();
            items.add(getString(R.string.files_new_folder));
            items.add(getString(R.string.files_refresh));
            items.add(getString(R.string.download_termux_home));
            if (shared) items.add(getString(R.string.download_shared_storage));
            new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    switch (which) {
                        case 0: newFolder(); break;
                        case 1: load(path); break;
                        case 2: load(TermuxConstants.TERMUX_HOME_DIR_PATH); break;
                        case 3: load(Environment.getExternalStorageDirectory().getAbsolutePath()); break;
                    }
                }).show();
            return;
        }
        List<String> items = new ArrayList<>(java.util.Arrays.asList(getString(R.string.files_new_folder),
            getString(R.string.files_sort), getString(R.string.files_open_terminal), getString(R.string.files_refresh)));
        boolean local = transferHost == null;
        if (local) {
            items.add(getString(R.string.download_shared_storage));
            items.add(getString(R.string.download_termux_home));
        }
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setItems(items.toArray(new String[0]), (d, w) -> {
            if (w == 0) newFolder();
            else if (w == 1) chooseSort();
            else if (w == 2) openTerminalHere(path);
            else if (w == 4) openSharedStorage(true);
            else if (w == 5) load(TermuxConstants.TERMUX_HOME_DIR_PATH);
            else load(path);
        }).show();
    }

    private void chooseSort() {
        String[] items = getResources().getStringArray(R.array.files_sort_modes);
        new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog).setTitle(R.string.files_sort)
            .setSingleChoiceItems(items, sortMode, (d, w) -> {
                sortMode = w;
                applySearch();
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
        if (entries.isEmpty() || (query.isEmpty() && !needsSort)) {
            visibleEntries = entries;
            refreshSelection();
            return;
        }
        List<FileCommands.Entry> snapshot = entries;
        pendingSearch = searchExecutor.submit(() -> {
            List<FileCommands.Entry> sorted = needsSort ? new ArrayList<>(snapshot) : snapshot;
            if (needsSort) FileCommands.sort(sorted, requestedSort);
            List<FileCommands.Entry> matches = FileCommands.filterByName(sorted, query);
            Set<String> matchingNames = new HashSet<>();
            if (!query.isEmpty()) {
                for (FileCommands.Entry entry : matches) matchingNames.add(entry.name);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || request != searchRequest) return;
                entries = sorted;
                entriesSortMode = requestedSort;
                visibleEntries = matches;
                if (!query.isEmpty()) selected.retainAll(matchingNames);
                refreshSelection();
            });
        });
    }

    private void refreshSelection() {
        selectionScroll.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (!selected.isEmpty()) {
            status.setText(getString(R.string.files_selected, selected.size()));
        } else if (directoryReady) {
            int count = visibleEntries.size();
            status.setText(getResources().getQuantityString(R.plurals.files_count, count, count));
        }
        updateFloatingAction();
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
        FileClipboard.set(new FileClipboard.Clip(backend, selectedPaths(), move));
        selected.clear();
        refreshSelection();
        updatePasteBar();
    }

    private void updatePasteBar() {
        if (pasteBar == null) return;
        updateFloatingAction();
        pasteBar.setVisibility(pickingFolder || FileClipboard.get() == null ? View.GONE : View.VISIBLE);
        if (FileClipboard.get() != null) pasteLabel.setText(getString(FileClipboard.get().move ? R.string.files_clip_move : R.string.files_clip_copy,
            FileClipboard.get().paths.size()));
    }

    private void paste() {
        FileClipboard.Clip clip = FileClipboard.get();
        if (clip == null || !directoryReady) return;
        PastePlan.Kind kind = PastePlan.decide(clip.backendKey, clip.remote, backend.key(), backend.isRemote());
        if (kind == PastePlan.Kind.SAME_MACHINE) {
            String script = clip.move ? FileCommands.move(clip.paths, path) : FileCommands.copy(clip.paths, path);
            exec(script, r -> {
                if (r.ok() && FileClipboard.get() == clip) FileClipboard.clear();
            }, r -> {
                updatePasteBar();
                load(path);
            });
            return;
        }
        // Between machines: scp in a terminal session so progress is visible.
        if (kind == PastePlan.Kind.DOWNLOAD) {
            if (clip.move) Toast.makeText(this, R.string.download_move_copies, Toast.LENGTH_LONG).show();
            startActivity(downloadIntent(this, clip.host, clip.paths).putExtra(EXTRA_CLIP_ID, clip.id));
            return;
        }
        if (kind == PastePlan.Kind.CROSS_HOST) { showError(getString(R.string.files_cross_host)); return; }
        SshHost host = ((RemoteFileBackend) backend).host();
        String script = RemoteFileBackend.uploadScript(host, clip.paths, path);
        if (clip.move) script += "echo '[files] move between machines copies only; delete the source manually if needed'\n";
        if (!SshLauncher.runTransfer(this,
            script + "echo 'Press Enter to close.'; read -r _\n", null, UUID.randomUUID().toString(),
            getString(R.string.terminal_status_to_host, host.displayName(), path), true)) return;
        FileClipboard.clear();
        updatePasteBar();
    }

    private void download(List<String> remotePaths) {
        startActivity(downloadIntent(this, ((RemoteFileBackend) backend).host(), remotePaths));
    }
}
