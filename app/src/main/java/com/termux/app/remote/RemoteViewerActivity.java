package com.termux.app.remote;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.termux.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RemoteViewerActivity extends AppCompatActivity implements SurfaceHolder.Callback {
    static final String EXTRA_ENDPOINT = "remote_endpoint";
    static final String EXTRA_NAME = "remote_name";
    private static final String STATE_STATS = "show_video_stats";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private VideoSurface video;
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
        video = new VideoSurface(this);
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
        setContentView(content);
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
                        showStatus(getString(R.string.remote_android_video_retrying, reason));
                        stats.setText(R.string.remote_android_video_waiting_stats);
                    });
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

    private static final class VideoSurface extends SurfaceView {
        private int videoWidth;
        private int videoHeight;

        VideoSurface(Context context) {
            super(context);
        }

        void setVideoSize(int width, int height) {
            if (videoWidth == width && videoHeight == height) return;
            videoWidth = width;
            videoHeight = height;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            if (videoWidth > 0 && videoHeight > 0) {
                if ((long) width * videoHeight > (long) height * videoWidth) {
                    width = Math.round((float) height * videoWidth / videoHeight);
                } else {
                    height = Math.round((float) width * videoHeight / videoWidth);
                }
            }
            setMeasuredDimension(width, height);
        }
    }
}
