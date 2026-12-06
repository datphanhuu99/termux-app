package com.termux.app.remote;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.ssh.SshLauncher;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RemoteAndroidActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable poll = this::refresh;
    private final Map<String, Button> rows = new LinkedHashMap<>();
    private Map<String, String> devices;
    private Map<String, AdbOutput.State> states = Collections.emptyMap();
    private RemoteDeviceStore store;
    private AdbClient adb;
    private Button install;
    private TextView status;
    private LinearLayout list;
    private boolean visible;
    private boolean polling;
    private boolean working;
    private boolean statusAvailable;
    private int resultTitle;
    private String resultMessage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new RemoteDeviceStore(this);
        devices = store.load();
        adb = new AdbClient(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = column();
        scroll.addView(content);
        setContentView(scroll);
        TextView title = new TextView(this);
        title.setText(R.string.remote_android_title);
        title.setTextSize(22);
        content.addView(title);
        TextView hint = new TextView(this);
        hint.setText(R.string.remote_android_hint);
        content.addView(hint);
        content.addView(button(R.string.remote_android_add, () -> edit(null)));
        content.addView(button(R.string.remote_android_pair, this::pair));
        install = button(R.string.remote_android_install, this::offerInstall);
        content.addView(install);
        status = new TextView(this);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);
        renderDevices();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        displayResult();
        refresh();
    }

    @Override
    protected void onStop() {
        visible = false;
        handler.removeCallbacks(poll);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void renderDevices() {
        list.removeAllViews();
        rows.clear();
        if (devices.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.remote_android_empty);
            list.addView(empty);
        }
        for (String address : devices.keySet()) {
            Button row = new Button(this);
            row.setAllCaps(false);
            row.setOnClickListener(v -> showActions(address));
            rows.put(address, row);
            list.addView(row);
        }
        updateRows();
    }

    private void updateRows() {
        for (Map.Entry<String, Button> entry : rows.entrySet()) {
            String address = entry.getKey();
            entry.getValue().setText(getString(R.string.remote_android_row, devices.get(address),
                address, getString(stateLabel(stateOf(address)))));
        }
    }

    private AdbOutput.State stateOf(String address) {
        if (!statusAvailable) return AdbOutput.State.UNAVAILABLE;
        AdbOutput.State state = states.get(address);
        return state == null ? AdbOutput.State.DISCONNECTED : state;
    }

    private static int stateLabel(AdbOutput.State state) {
        switch (state) {
            case CONNECTED: return R.string.remote_android_connected;
            case UNAUTHORIZED: return R.string.remote_android_unauthorized;
            case OFFLINE: return R.string.remote_android_offline;
            case DISCONNECTED: return R.string.remote_android_disconnected;
            default: return R.string.remote_android_unavailable;
        }
    }

    private void refresh() {
        handler.removeCallbacks(poll);
        if (!visible || polling || working) return;
        boolean installed = adb.installed();
        install.setVisibility(installed ? View.GONE : View.VISIBLE);
        if (!installed || devices.isEmpty()) {
            applyStatus(Collections.emptyMap(), installed);
            return;
        }
        polling = true;
        worker.execute(() -> {
            try {
                AdbClient.Result result = adb.run("devices");
                postStatus(AdbOutput.devices(result.output), result.exitCode == 0);
            } catch (IOException e) {
                postStatus(Collections.emptyMap(), false);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void postStatus(Map<String, AdbOutput.State> current, boolean available) {
        handler.post(() -> {
            polling = false;
            if (!visible || isDestroyed()) return;
            if (!working) applyStatus(current, available);
        });
    }

    private void applyStatus(Map<String, AdbOutput.State> current, boolean available) {
        states = current;
        statusAvailable = available;
        status.setText(adb.installed()
            ? (available ? "" : getString(R.string.remote_android_status_failed))
            : getString(R.string.remote_android_missing));
        updateRows();
        handler.postDelayed(poll, 3000);
    }

    private void showActions(String address) {
        AdbOutput.State state = stateOf(address);
        LinearLayout actions = column();
        TextView summary = new TextView(this);
        summary.setText(getString(R.string.remote_android_row, devices.get(address), address,
            getString(state == AdbOutput.State.UNAUTHORIZED
                ? R.string.remote_android_rsa : stateLabel(state))));
        actions.addView(summary);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(actions)
            .setNegativeButton(android.R.string.cancel, null).create();
        addAction(actions, dialog, R.string.remote_android_view, () -> viewDevice(address));
        addAction(actions, dialog, R.string.remote_android_video_settings, () -> editVideoSettings(address));
        addAction(actions, dialog, R.string.remote_android_connect, () -> connect(address));
        addAction(actions, dialog, R.string.remote_android_disconnect, () -> disconnect(address));
        addAction(actions, dialog, R.string.remote_android_edit, () -> edit(address));
        addAction(actions, dialog, R.string.remote_android_delete, () -> delete(address));
        dialog.show();
    }

    private void addAction(LinearLayout actions, AlertDialog dialog, int label, Runnable action) {
        actions.addView(button(label, () -> {
            dialog.dismiss();
            action.run();
        }));
    }

    private void viewDevice(String address) {
        if (!ready()) return;
        startActivity(new Intent(this, RemoteViewerActivity.class)
            .putExtra(RemoteViewerActivity.EXTRA_ENDPOINT, address)
            .putExtra(RemoteViewerActivity.EXTRA_NAME, devices.get(address)));
    }

    private void editVideoSettings(String address) {
        RemoteVideoSettings settings = store.videoSettings(address);
        LinearLayout fields = column();
        EditText size = numberField(fields, R.string.remote_android_video_size, settings.size);
        EditText bitrate = numberField(fields, R.string.remote_android_video_bitrate, settings.bitrateKbps);
        EditText fps = numberField(fields, R.string.remote_android_video_fps, settings.fps);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.remote_android_video_settings)
            .setView(scroll).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(view -> {
                int maximumSize = readNumber(size, 128, RemoteVideoSettings.MAX_SIZE);
                int bitrateKbps = readNumber(bitrate, 100, RemoteVideoSettings.MAX_BITRATE_KBPS);
                int maximumFps = readNumber(fps, 1, RemoteVideoSettings.MAX_FPS);
                if (maximumSize < 0 || bitrateKbps < 0 || maximumFps < 0) return;
                store.saveVideoSettings(address, new RemoteVideoSettings(maximumSize, bitrateKbps, maximumFps));
                dialog.dismiss();
            }));
        dialog.show();
    }

    private EditText numberField(LinearLayout fields, int label, int value) {
        TextView text = new TextView(this);
        text.setText(label);
        fields.addView(text);
        EditText input = field(fields, label, InputType.TYPE_CLASS_NUMBER);
        input.setId(View.generateViewId());
        text.setLabelFor(input.getId());
        input.setText(Integer.toString(value));
        return input;
    }

    private int readNumber(EditText field, int minimum, int maximum) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value >= minimum && value <= maximum) return value;
        } catch (NumberFormatException ignored) {
            // An empty or overflowing number also falls outside the allowed range.
        }
        field.setError(getString(R.string.remote_android_video_range, minimum, maximum));
        return -1;
    }

    private void edit(String previous) {
        LinearLayout fields = column();
        EditText name = field(fields, R.string.remote_android_name,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText address = field(fields, R.string.remote_android_address, InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_URI);
        if (previous != null) {
            name.setText(devices.get(previous));
            address.setText(previous);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(previous == null ? R.string.remote_android_add : R.string.remote_android_edit)
            .setView(fields).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(view -> {
                String label = name.getText().toString().trim();
                String endpoint = validatedAddress(address);
                if (label.isEmpty()) name.setError(getString(R.string.remote_android_invalid_name));
                if (label.isEmpty() || endpoint == null) return;
                if (!endpoint.equals(previous) && devices.containsKey(endpoint)) {
                    address.setError(getString(R.string.remote_android_duplicate));
                    return;
                }
                if (previous != null && !previous.equals(endpoint)) {
                    store.saveVideoSettings(endpoint, store.videoSettings(previous));
                    store.deleteVideoSettings(previous);
                    devices.remove(previous);
                }
                devices.put(endpoint, label);
                saveDevices();
                dialog.dismiss();
            }));
        dialog.show();
    }

    private void delete(String address) {
        new AlertDialog.Builder(this).setTitle(R.string.remote_android_delete)
            .setMessage(getString(R.string.remote_android_delete_message, devices.get(address)))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remote_android_delete, (dialog, which) -> {
                store.deleteVideoSettings(address);
                devices.remove(address);
                saveDevices();
            }).show();
    }

    private void saveDevices() {
        store.save(devices);
        renderDevices();
        refresh();
    }

    private void connect(String address) {
        submit(R.string.remote_android_connect, () -> {
            AdbClient.Result connect = adb.run("connect", address);
            AdbClient.Result state = adb.run("-s", address, "get-state");
            AdbOutput.State transport = AdbOutput.state(state.output);
            if (transport == AdbOutput.State.CONNECTED && state.exitCode == 0) {
                return getString(R.string.remote_android_connection_info, address);
            }
            if (transport == AdbOutput.State.DISCONNECTED) {
                AdbClient.Result listed = adb.run("devices");
                if (listed.exitCode == 0) {
                    AdbOutput.State listedState = AdbOutput.devices(listed.output).get(address);
                    if (listedState != null) transport = listedState;
                }
                if (transport == AdbOutput.State.CONNECTED) {
                    return getString(R.string.remote_android_connection_info, address);
                }
            }
            if (transport == AdbOutput.State.UNAUTHORIZED
                || AdbOutput.state(connect.output) == AdbOutput.State.UNAUTHORIZED) {
                return getString(R.string.remote_android_rsa);
            }
            return getString(R.string.remote_android_connection_failed, address,
                connect.output.isEmpty() ? state.output : connect.output);
        });
    }

    private void disconnect(String address) {
        submit(R.string.remote_android_disconnect, () -> {
            AdbClient.Result result = adb.run("disconnect", address);
            if (result.exitCode != 0) return getString(R.string.remote_android_command_failed, result.output);
            return result.output.isEmpty() ? getString(R.string.remote_android_disconnected) : result.output;
        });
    }

    private void pair() {
        if (!ready()) return;
        LinearLayout fields = column();
        TextView hint = new TextView(this);
        hint.setText(R.string.remote_android_pair_hint);
        fields.addView(hint);
        EditText address = field(fields, R.string.remote_android_pair_address,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText code = field(fields, R.string.remote_android_pair_code,
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.remote_android_pair)
            .setView(fields).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remote_android_pair, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(view -> {
                String endpoint = validatedAddress(address);
                String digits = code.getText().toString();
                if (!digits.matches("[0-9]{6}")) {
                    code.setError(getString(R.string.remote_android_invalid_code));
                    return;
                }
                if (endpoint == null) return;
                code.getText().clear();
                dialog.dismiss();
                submit(R.string.remote_android_pair, () -> {
                    AdbClient.Result result = adb.pair(endpoint, digits);
                    return getString(result.exitCode == 0 && AdbOutput.paired(result.output)
                        ? R.string.remote_android_pair_success : R.string.remote_android_pair_failed);
                });
            }));
        dialog.show();
    }

    private boolean ready() {
        if (!adb.installed()) {
            offerInstall();
            return false;
        }
        return !working;
    }

    private void offerInstall() {
        if (RemoteToolsInstaller.isRunning()) {
            status.setText(R.string.remote_android_auto_installing);
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.remote_android_install)
            .setMessage(R.string.remote_android_install_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remote_android_install, (dialog, which) ->
                SshLauncher.runInNewSession(this, getString(R.string.remote_android_install),
                    "pkg install -y android-tools; result=$?; printf '\\nPress Enter to close.\\n'; read -r; exit \"$result\""))
            .show();
    }

    private void submit(int title, AdbOperation operation) {
        if (!ready()) return;
        working = true;
        status.setText(R.string.remote_android_working);
        worker.execute(() -> {
            try {
                showResult(title, operation.run());
            } catch (IOException e) {
                showResult(title, getString(R.string.remote_android_command_failed, e.getMessage()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void showResult(int title, String message) {
        handler.post(() -> {
            working = false;
            if (isDestroyed()) return;
            resultTitle = title;
            resultMessage = message;
            displayResult();
            refresh();
        });
    }

    private void displayResult() {
        if (!visible || resultMessage == null) return;
        status.setText("");
        new AlertDialog.Builder(this).setTitle(resultTitle).setMessage(resultMessage)
            .setPositiveButton(android.R.string.ok, null).show();
        resultMessage = null;
    }

    private String validatedAddress(EditText address) {
        String endpoint = AdbOutput.endpoint(address.getText().toString());
        if (endpoint == null) address.setError(getString(R.string.remote_android_invalid_address));
        return endpoint;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        return layout;
    }

    private EditText field(LinearLayout layout, int hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(inputType);
        field.setHint(hint);
        layout.addView(field);
        return field;
    }

    private Button button(int text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private interface AdbOperation {
        String run() throws IOException, InterruptedException;
    }
}
