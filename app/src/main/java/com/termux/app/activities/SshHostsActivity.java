package com.termux.app.activities;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.attachment.AttachmentFiles;
import com.termux.app.crash.CrashReporter;
import com.termux.app.files.FileBrowserActivity;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHostCodec;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.TermuxConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;
import java.util.List;

/** Saved SSH hosts: one tap connects and attaches amux/tmux session with auto-reconnect. */
public class SshHostsActivity extends AppCompatActivity {

    public static final String EXTRA_ADD_HOST = "add_host";
    public static final String EXTRA_SESSION_NAME = "session_name";
    public static final String EXTRA_SESSION_SCRIPT = "session_script";

    private List<SshHost> mHosts = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            List<SshHost> hosts = SshHostCodec.decode(savedInstanceState.getString(STATE_UPLOAD_HOST, ""));
            if (!hosts.isEmpty()) mUploadHost = hosts.get(0);
        }
        SshHost stagedHost = null;
        File stagedFile = null;
        if (savedInstanceState != null) {
            List<SshHost> staged = SshHostCodec.decode(savedInstanceState.getString(STATE_STAGED_HOST, ""));
            String path = savedInstanceState.getString(STATE_STAGED_PATH);
            if (!staged.isEmpty() && path != null) { stagedHost = staged.get(0); stagedFile = new File(path); }
        }
        int pad = dp(12);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.title_ssh_hosts);
        title.setTextSize(20);
        root.addView(title);
        TextView hint = new TextView(this);
        hint.setText(R.string.msg_ssh_hosts_hint);
        hint.setPadding(0, dp(4), 0, dp(8));
        root.addView(hint);

        root.addView(button(R.string.action_ssh_add_host, () -> editHost(-1)));
        root.addView(button(R.string.action_ssh_generate_key, () ->
            runInTerminal("ssh-keygen", SshCommandBuilder.generateKeyScript())));
        root.addView(button(R.string.action_ssh_copy_public_key, this::copyPublicKey));

        ListView list = new ListView(this);
        mAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < mHosts.size()) connect(mHosts.get(pos));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < 0 || pos >= mHosts.size()) return false;
            showHostActions(pos);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        reload();
        // Recreated while asking for the remote folder of a staged upload: ask again.
        if (stagedFile != null && stagedFile.isFile()) showUploadDialog(stagedHost, stagedFile);
        else if (getIntent().getBooleanExtra(EXTRA_ADD_HOST, false)) editHost(-1);
    }

    private void reload() {
        mHosts = SshHostStore.load(this);
        List<String> labels = new ArrayList<>();
        for (SshHost h : mHosts)
            labels.add(h.displayName() + "\n" + h.user + "@" + h.host + ":" + h.port + "  [" + h.sessionName + "]");
        mAdapter.clear();
        mAdapter.addAll(labels);
        mAdapter.notifyDataSetChanged();
    }

    private boolean runInTerminal(String name, String script) {
        if (getCallingActivity() == null) {
            if (!SshLauncher.runInNewSession(this, name, script)) return false;
        } else {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_SESSION_NAME, name)
                .putExtra(EXTRA_SESSION_SCRIPT, script));
        }
        finish();
        return true;
    }

    private void connect(SshHost h) {
        com.termux.app.ssh.SshSessionPicker.show(this, h, chosen -> runInTerminal("ssh:" + h.displayName()
            + (h.sessionName.equals(chosen.sessionName) ? "" : " [" + chosen.sessionName + "]"),
            SshCommandBuilder.connectScript(chosen)));
    }

    private void showHostActions(int pos) {
        SshHost h = mHosts.get(pos);
        String[] items = {getString(R.string.action_ssh_connect), getString(R.string.action_ssh_edit),
            getString(R.string.action_ssh_install_key), getString(R.string.action_ssh_delete),
            getString(R.string.action_ssh_download), getString(R.string.action_ssh_upload),
            getString(R.string.action_ssh_sftp)};
        new AlertDialog.Builder(this).setTitle(h.displayName()).setItems(items, (d, which) -> {
            switch (which) {
                case 0: connect(h); break;
                case 1: editHost(pos); break;
                case 2:
                    runInTerminal("ssh-copy-key:" + h.displayName(), SshCommandBuilder.installKeyScript(h));
                    break;
                case 3:
                    mHosts.remove(pos);
                    SshHostStore.save(this, mHosts);
                    reload();
                    break;
                case 4:
                    askText(h, R.string.label_ssh_remote_path, "~/", path ->
                        startActivity(FileBrowserActivity.downloadIntent(this, h, Collections.singletonList(path))));
                    break;
                case 5:
                    if (stagingUpload || uploadDialog != null) break;
                    mUploadHost = h;
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setType("*/*");
                    try {
                        startActivityForResult(pick, REQUEST_PICK_UPLOAD);
                    } catch (ActivityNotFoundException | SecurityException e) {
                        mUploadHost = null;
                        showUploadError();
                    }
                    break;
                case 6:
                    startActivity(FileBrowserActivity.sftpIntent(this, h));
                    break;
            }
        }).show();
    }

    private static final int REQUEST_PICK_UPLOAD = 4101;
    private static final String STATE_UPLOAD_HOST = "upload_host";
    private static final String STATE_STAGED_HOST = "staged_upload_host";
    private static final String STATE_STAGED_PATH = "staged_upload_path";
    private SshHost mStagedHost;
    private File mStagedUpload;
    private SshHost mUploadHost;
    private boolean stagingUpload;
    private AlertDialog uploadDialog;

    @Override
    protected void onDestroy() {
        if (uploadDialog != null) {
            // Dismissing here is not a cancel: the staged file is kept for the recreated activity.
            uploadDialog.setOnDismissListener(null);
            uploadDialog.dismiss();
            uploadDialog = null;
            if (!isChangingConfigurations() && isFinishing() && mStagedUpload != null) deleteStagedUpload(mStagedUpload);
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (mUploadHost != null) {
            state.putString(STATE_UPLOAD_HOST, SshHostCodec.encode(Collections.singletonList(mUploadHost)));
        }
        if (mStagedUpload != null && mStagedHost != null) {
            state.putString(STATE_STAGED_HOST, SshHostCodec.encode(Collections.singletonList(mStagedHost)));
            state.putString(STATE_STAGED_PATH, mStagedUpload.getAbsolutePath());
        }
    }

    private interface TextCallback { void onText(String text); }

    private AlertDialog askText(SshHost h, int label, String initial, TextCallback cb) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);
        EditText e = field(form, label, initial, InputType.TYPE_CLASS_TEXT);
        return new AlertDialog.Builder(this).setTitle(h.displayName()).setView(form)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                String t = e.getText().toString().trim();
                if (!t.isEmpty()) cb.onText(t);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_UPLOAD) return;
        SshHost host = mUploadHost;
        mUploadHost = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || host == null) return;
        Uri uri = data.getData();
        CrashReporter.action("Stage SSH upload");
        stagingUpload = true;
        new Thread(() -> {
            try {
                File local = copyToTemp(uri);
                runOnUiThread(() -> {
                    stagingUpload = false;
                    if (isFinishing() || isDestroyed()) {
                        deleteStagedUpload(local);
                        return;
                    }
                    showUploadDialog(host, local);
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    stagingUpload = false;
                    if (!isFinishing() && !isDestroyed()) showUploadError();
                });
            }
        }, "TermuxSshUpload").start();
    }

    private void showUploadDialog(SshHost host, File local) {
        mStagedHost = host;
        mStagedUpload = local;
        boolean[] launched = {false};
        uploadDialog = askText(host, R.string.label_ssh_remote_dir, "~/", dir ->
            launched[0] = runInTerminal("scp-put:" + host.displayName(),
                SshCommandBuilder.uploadScript(host, local.getAbsolutePath(), dir, true)));
        uploadDialog.setOnDismissListener(d -> {
            uploadDialog = null;
            mStagedHost = null;
            mStagedUpload = null;
            if (!launched[0]) deleteStagedUpload(local);
        });
    }

    private void showUploadError() {
        Toast.makeText(this, R.string.msg_ssh_upload_failed, Toast.LENGTH_LONG).show();
    }

    private static void deleteStagedUpload(File file) {
        file.delete();
        file.getParentFile().delete();
    }

    /** Copy a picked document into $HOME/.cache/ssh-upload/<unique>/<name> so scp can read it. */
    private File copyToTemp(Uri uri) throws IOException {
        String name = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int column = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) name = c.getString(column);
            }
        }
        File dir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cache/ssh-upload/" + UUID.randomUUID());
        if (!dir.mkdirs()) throw new IOException("Could not create SSH upload directory");
        File out = new File(dir, AttachmentFiles.safeName(name));
        boolean complete = false;
        try {
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new FileOutputStream(out)) {
                if (in == null) throw new IOException("No upload stream");
                byte[] b = new byte[64 * 1024];
                int n;
                while ((n = in.read(b)) != -1) os.write(b, 0, n);
            }
            complete = true;
            return out;
        } finally {
            if (!complete) deleteStagedUpload(out);
        }
    }

    private void editHost(int pos) {
        SshHost old = pos >= 0 ? mHosts.get(pos) : null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);
        EditText name = field(form, R.string.label_ssh_name, old == null ? "" : old.name, InputType.TYPE_CLASS_TEXT);
        EditText user = field(form, R.string.label_ssh_user, old == null ? "" : old.user, InputType.TYPE_CLASS_TEXT);
        EditText host = field(form, R.string.label_ssh_host, old == null ? "" : old.host, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText port = field(form, R.string.label_ssh_port, String.valueOf(old == null ? SshHost.DEFAULT_PORT : old.port), InputType.TYPE_CLASS_NUMBER);
        EditText key = field(form, R.string.label_ssh_identity, old == null ? "" : old.identityFile, InputType.TYPE_CLASS_TEXT);
        EditText session = field(form, R.string.label_ssh_session, old == null ? SshHost.DEFAULT_SESSION : old.sessionName, InputType.TYPE_CLASS_TEXT);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(old == null ? R.string.action_ssh_add_host : R.string.action_ssh_edit)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, (d, which) -> {
                if (getIntent().getBooleanExtra(EXTRA_ADD_HOST, false)) finish();
            })
            .create();
        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int p;
            try { p = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException e) { p = -1; }
            SshHost h = new SshHost(name.getText().toString(), user.getText().toString(), host.getText().toString(),
                p, key.getText().toString(), session.getText().toString());
            List<String> errors = h.validate();
            if (!errors.isEmpty()) {
                Toast.makeText(this, TextUtils.join(", ", errors), Toast.LENGTH_LONG).show();
                return;
            }
            if (pos >= 0) mHosts.set(pos, h); else mHosts.add(h);
            SshHostStore.save(this, mHosts);
            reload();
            dialog.dismiss();
            if (getIntent().getBooleanExtra(EXTRA_ADD_HOST, false)) finish();
        }));
        if (getIntent().getBooleanExtra(EXTRA_ADD_HOST, false)) {
            dialog.setOnCancelListener(ignored -> finish());
        }
        dialog.show();
    }

    private void copyPublicKey() {
        File pub = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".ssh/id_ed25519.pub");
        try (FileInputStream in = new FileInputStream(pub)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            String text = new String(buf.toByteArray(), StandardCharsets.UTF_8).trim();
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("ssh public key", text));
            Toast.makeText(this, R.string.msg_ssh_public_key_copied, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, R.string.msg_ssh_public_key_missing, Toast.LENGTH_LONG).show();
        }
    }

    private EditText field(LinearLayout parent, int label, String value, int inputType) {
        TextView l = new TextView(this);
        l.setText(label);
        parent.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(inputType | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(value);
        e.setId(android.view.View.generateViewId());
        l.setLabelFor(e.getId());
        parent.addView(e);
        return e;
    }

    private Button button(int text, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
