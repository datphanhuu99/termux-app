package com.termux.app.remote;

import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RemoteViewerActivity extends AppCompatActivity implements SurfaceHolder.Callback {
    static final String EXTRA_ENDPOINT = "remote_endpoint";
    static final String EXTRA_NAME = "remote_name";
    private static final String STATE_STATS = "show_video_stats";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Button> controlButtons = new ArrayList<>();
    private RemoteInputView video;
    private ScrcpyControlChannel control;
    private TextView status;
    private TextView stats;
    private SwitchCompat showStats;
    private String endpoint;
    private RemoteVideoSettings settings;
    private ScrcpySession session;
    private boolean visible;
    private int generation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String address = getIntent().getStringExtra(EXTRA_ENDPOINT);
        endpoint = address == null ? null : AdbOutput.endpoint(address);
        if (endpoint == null) {
            finish();
            return;
        }
        settings = new RemoteDeviceStore(this).videoSettings(endpoint);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(12), 0, dp(12), 0);
        TextView name = new TextView(this);
        String label = getIntent().getStringExtra(EXTRA_NAME);
        name.setText(label == null ? endpoint : label);
        name.setTextSize(18);
        toolbar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        showStats = new SwitchCompat(this);
        showStats.setText(R.string.remote_android_video_debug);
        showStats.setMinHeight(dp(48));
        toolbar.addView(showStats);
        content.addView(toolbar);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        content.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        video = new RemoteInputView(this);
        video.getHolder().addCallback(this);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        status = overlayText();
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        frame.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        stats = overlayText();
        stats.setText(R.string.remote_android_video_waiting_stats);
        frame.addView(stats, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        boolean enabled = savedInstanceState != null && savedInstanceState.getBoolean(STATE_STATS);
        showStats.setChecked(enabled);
        stats.setVisibility(enabled ? View.VISIBLE : View.GONE);
        showStats.setOnCheckedChangeListener((button, checked) ->
            stats.setVisibility(checked ? View.VISIBLE : View.GONE));
        addControls(content);
        setContentView(content);
    }

    private void addControls(LinearLayout content) {
        LinearLayout navigation = new LinearLayout(this);
        addControl(navigation, R.string.remote_android_back, () -> {
            video.send(ScrcpyControl.back(KeyEvent.ACTION_DOWN));
            video.send(ScrcpyControl.back(KeyEvent.ACTION_UP));
        });
        addControl(navigation, R.string.remote_android_home, () -> pressKey(KeyEvent.KEYCODE_HOME));
        addControl(navigation, R.string.remote_android_recents, () -> pressKey(KeyEvent.KEYCODE_APP_SWITCH));
        addControl(navigation, R.string.remote_android_send_text, this::showTextDialog);
        content.addView(navigation);

        LinearLayout device = new LinearLayout(this);
        addControl(device, R.string.remote_android_volume_down, () -> pressKey(KeyEvent.KEYCODE_VOLUME_DOWN));
        addControl(device, R.string.remote_android_volume_up, () -> pressKey(KeyEvent.KEYCODE_VOLUME_UP));
        addControl(device, R.string.remote_android_rotate, () -> video.send(ScrcpyControl.rotate()));
        addControl(device, R.string.remote_android_screen_off, () -> video.send(ScrcpyControl.power(false)));
        addControl(device, R.string.remote_android_screen_on, () -> video.send(ScrcpyControl.power(true)));
        content.addView(device);
    }

    private void addControl(LinearLayout row, int label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setPadding(dp(2), 0, dp(2), 0);
        button.setEnabled(false);
        button.setOnClickListener(view -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        controlButtons.add(button);
    }

    private void pressKey(int key) {
        video.send(ScrcpyControl.key(KeyEvent.ACTION_DOWN, key, 0, 0));
        video.send(ScrcpyControl.key(KeyEvent.ACTION_UP, key, 0, 0));
    }

    private void showTextDialog() {
        ScrcpyControlChannel target = control;
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setHint(R.string.remote_android_send_text_hint);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(dp(24), 0, dp(24), 0);
        container.addView(input, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(R.string.remote_android_send_text).setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remote_android_paste, null).create();
        input.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String text = input.getText().toString();
            if (text.isEmpty()) return;
            try {
                if (target == null || target != control || !target.send(ScrcpyControl.paste(text))) {
                    input.setError(getString(R.string.remote_android_control_disconnected));
                    return;
                }
            } catch (IllegalArgumentException e) {
                input.setError(getString(R.string.remote_android_text_too_large));
                return;
            }
            dialog.dismiss();
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return (video != null && video.forwardKey(event)) || super.dispatchKeyEvent(event);
    }

    private void setControl(ScrcpyControlChannel channel) {
        control = channel;
        video.setControl(channel);
        for (Button button : controlButtons) button.setEnabled(channel != null);
    }

    private TextView overlayText() {
        TextView text = new TextView(this);
        text.setTextColor(Color.WHITE);
        text.setBackgroundColor(0xcc000000);
        text.setPadding(dp(8), dp(4), dp(8), dp(4));
        return text;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (showStats != null) outState.putBoolean(STATE_STATS, showStats.isChecked());
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        startVideo();
    }

    @Override
    protected void onStop() {
        visible = false;
        stopVideo();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopVideo();
        worker.shutdown();
        super.onDestroy();
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        startVideo();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        stopVideo();
    }

    private void startVideo() {
        if (!visible || video == null || session != null || !video.getHolder().getSurface().isValid()) return;
        if (!new AdbClient(this).installed()) {
            showStatus(getString(R.string.remote_android_missing));
            return;
        }
        int current = ++generation;
        session = new ScrcpySession(this, endpoint, settings, video.getHolder().getSurface(),
            new ScrcpySession.Listener() {
                @Override
                public void retrying(String reason) {
                    dispatch(current, () -> {
                        setControl(null);
                        showStatus(getString(R.string.remote_android_video_retrying, reason));
                        stats.setText(R.string.remote_android_video_waiting_stats);
                    });
                }

                @Override
                public void controlReady(ScrcpyControlChannel channel) {
                    dispatch(current, () -> setControl(channel));
                }

                @Override
                public void videoSize(int width, int height) {
                    dispatch(current, () -> video.setVideoSize(width, height));
                }

                @Override
                public void firstFrame() {
                    dispatch(current, () -> status.setVisibility(View.GONE));
                }

                @Override
                public void stats(double fps, double latencyMs) {
                    dispatch(current, () -> {
                        String latency = Double.isNaN(latencyMs)
                            ? getString(R.string.remote_android_video_no_latency)
                            : getString(R.string.remote_android_video_latency, latencyMs);
                        stats.setText(getString(R.string.remote_android_video_stats, fps, latency));
                    });
                }
            });
        showStatus(getString(R.string.remote_android_video_connecting));
        stats.setText(R.string.remote_android_video_waiting_stats);
        worker.execute(session);
    }

    private void stopVideo() {
        if (session == null) return;
        ++generation;
        setControl(null);
        session.cancel();
        session = null;
    }

    private void dispatch(int current, Runnable update) {
        runOnUiThread(() -> {
            if (current == generation && visible) update.run();
        });
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private int dp(int pixels) {
        return Math.round(pixels * getResources().getDisplayMetrics().density);
    }

}
