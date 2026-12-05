package com.termux.app.api.file;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.files.FileBrowserActivity;
import com.termux.app.lock.AppLock;
import com.termux.app.ssh.SharedUploadPaths;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;

import java.util.ArrayList;
import java.util.List;

public final class ShareReceiverActivity extends AppCompatActivity {
    private static final int PICK_FOLDER = 1;

    private AppLock lock;
    private AlertDialog dialog;
    private EditText folder;
    private String selectedHost;
    private String destination;
    private boolean browsing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            selectedHost = state.getString("host");
            destination = state.getString("destination");
            browsing = state.getBoolean("browsing");
        }
        lock = new AppLock(this, this::hideDialog, this::receive);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lock.onResume();
        if (!lock.isLocked()) receive();
    }

    @Override
    protected void onStop() {
        lock.onStop();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        rememberInput();
        state.putString("host", selectedHost);
        state.putString("destination", destination);
        state.putBoolean("browsing", browsing);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        hideDialog();
        super.onDestroy();
    }

    private void rememberInput() {
        if (folder != null) destination = folder.getText().toString();
    }

    private void hideDialog() {
        rememberInput();
        if (dialog != null) dialog.dismiss();
        dialog = null;
        folder = null;
    }

    private void receive() {
        if (browsing || dialog != null || isFinishing() || isDestroyed()) return;
        Intent share = getIntent();
        boolean single = Intent.ACTION_SEND.equals(share.getAction());
        if (!single && !Intent.ACTION_SEND_MULTIPLE.equals(share.getAction())) {
            finish();
            return;
        }

        ArrayList<Uri> files = new ArrayList<>();
        try {
            if (single) {
                Uri stream = share.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream != null) files.add(stream);
            } else {
                ArrayList<Uri> streams = share.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (streams != null) files.addAll(streams);
            }
            ClipData clip = share.getClipData();
            if (files.isEmpty() && clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (uri != null) files.add(uri);
                }
            }
            for (Uri uri : files) {
                if (uri == null || !"content".equals(uri.getScheme())) {
                    unreadable();
                    return;
                }
            }
        } catch (RuntimeException malformedShare) {
            unreadable();
            return;
        }
        if (files.isEmpty()) {
            if (single) openLegacyReceiver(null);
            else unreadable();
            return;
        }
        showDestination(files, single);
    }

    private void unreadable() {
        Toast.makeText(this, R.string.share_upload_unreadable, Toast.LENGTH_LONG).show();
        finish();
    }

    private void openLegacyReceiver(Uri source) {
        Intent send = new Intent(this, FileReceiverActivity.class).setAction(Intent.ACTION_SEND)
            .setType(getIntent().getType() == null ? "*/*" : getIntent().getType());
        if (source != null) {
            send.putExtra(Intent.EXTRA_STREAM, source).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri(null, source));
        }
        try {
            for (String extra : new String[]{Intent.EXTRA_TEXT, Intent.EXTRA_TITLE, Intent.EXTRA_SUBJECT}) {
                CharSequence value = getIntent().getCharSequenceExtra(extra);
                if (value != null) send.putExtra(extra, value.toString());
            }
            startActivity(send);
            finish();
        } catch (RuntimeException e) {
            unreadable();
        }
    }

    private void showDestination(List<Uri> files, boolean single) {
        SharedPreferences prefs = getSharedPreferences("share_ssh_destinations", MODE_PRIVATE);
        List<SshHost> hosts = SshHostStore.load(this);
        String preferred = selectedHost == null ? prefs.getString("last_host", "") : selectedHost;
        int initial = 0;
        ArrayList<String> labels = new ArrayList<>();
        for (int i = 0; i < hosts.size(); i++) {
            SshHost host = hosts.get(i);
            labels.add(host.displayName());
            if (SshLauncher.hostKey(host).equals(preferred)) initial = i;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.share_upload_title)
            .setNegativeButton(android.R.string.cancel, (d, which) -> finish())
            .setNeutralButton(R.string.share_upload_save, null);
        if (hosts.isEmpty()) {
            builder.setMessage(R.string.share_upload_no_hosts);
        } else {
            Context theme = builder.getContext();
            LinearLayout form = new LinearLayout(theme);
            form.setOrientation(LinearLayout.VERTICAL);
            int padding = Math.round(24 * getResources().getDisplayMetrics().density);
            form.setPadding(padding, 0, padding, 0);

            Spinner hostPicker = new Spinner(theme);
            hostPicker.setId(View.generateViewId());
            ArrayAdapter<String> adapter = new ArrayAdapter<>(theme, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            hostPicker.setAdapter(adapter);
            hostPicker.setSelection(initial);
            addLabel(form, R.string.share_upload_host, hostPicker);
            form.addView(hostPicker);

            folder = new EditText(theme);
            folder.setId(View.generateViewId());
            folder.setSingleLine();
            folder.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            folder.setHint(SharedUploadPaths.DEFAULT_DESTINATION);
            addLabel(form, R.string.share_upload_folder, folder);
            form.addView(folder);
            String initialKey = SshLauncher.hostKey(hosts.get(initial));
            if (!initialKey.equals(selectedHost) || destination == null) {
                destination = prefs.getString(initialKey, SharedUploadPaths.DEFAULT_DESTINATION);
            }
            selectedHost = initialKey;
            folder.setText(destination);
            hostPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    String key = SshLauncher.hostKey(hosts.get(position));
                    if (key.equals(selectedHost) || folder == null) return;
                    selectedHost = key;
                    folder.setText(prefs.getString(key, SharedUploadPaths.DEFAULT_DESTINATION));
                }

                @Override public void onNothingSelected(AdapterView<?> parent) {}
            });

            Button browse = new Button(theme);
            browse.setText(R.string.share_upload_browse);
            browse.setOnClickListener(v -> {
                if (lock.isLocked()) return;
                String path;
                try {
                    path = SharedUploadPaths.destination(folder.getText().toString());
                } catch (IllegalArgumentException invalid) {
                    folder.setError(getString(R.string.share_upload_invalid_folder));
                    return;
                }
                SshHost host = hosts.get(hostPicker.getSelectedItemPosition());
                rememberInput();
                browsing = true;
                hideDialog();
                startActivityForResult(FileBrowserActivity.chooseRemoteFolder(this, host, path), PICK_FOLDER);
            });
            form.addView(browse);
            ScrollView scroll = new ScrollView(theme);
            scroll.addView(form);
            builder.setView(scroll).setPositiveButton(R.string.share_upload_send, null);

            dialog = builder.create();
            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (lock.isLocked()) return;
                try {
                    String path = SharedUploadPaths.destination(folder.getText().toString());
                    SshHost host = hosts.get(hostPicker.getSelectedItemPosition());
                    if (startTransfer(files, host, path)) {
                        String key = SshLauncher.hostKey(host);
                        prefs.edit().putString("last_host", key).putString(key, path).apply();
                        finish();
                    }
                } catch (IllegalArgumentException invalid) {
                    folder.setError(getString(R.string.share_upload_invalid_folder));
                }
            }));
        }
        if (dialog == null) dialog = builder.create();
        dialog.setOnCancelListener(d -> finish());
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (lock.isLocked()) return;
            if (single) openLegacyReceiver(files.get(0));
            else if (startTransfer(files, null, null)) finish();
        });
    }

    private boolean startTransfer(List<Uri> files, SshHost host, String path) {
        try {
            SharedUploadService.start(this, files, host, path);
            return true;
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.share_upload_unreadable, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void addLabel(LinearLayout form, int labelId, View field) {
        TextView label = new TextView(form.getContext());
        label.setText(labelId);
        label.setLabelFor(field.getId());
        form.addView(label);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FOLDER) {
            browsing = false;
            if (resultCode == RESULT_OK && data != null) {
                destination = data.getStringExtra(FileBrowserActivity.EXTRA_REMOTE_FOLDER);
            }
        }
    }
}
