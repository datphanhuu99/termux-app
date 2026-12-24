package com.termux.app.msi;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostCodec;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Fan / battery control for an MSI laptop reached over SSH. Polls only while visible. */
public final class MsiActivity extends AppCompatActivity {
    private static final String EXTRA_HOST = "host";
    private static final long POLL_MS = 2000;
    private static final int BATTERY_MIN = 50;

    private SshHost host;
    private MsiClient client;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean busy;
    private boolean visible;
    private boolean batteryTouched;

    private TextView cpuView, gpuView, statusLine, batteryLabel, profilesHeading;
    private final Button[] modeButtons = new Button[MsiStatus.MODES.length];
    private LinearLayout profilesBox;
    private SeekBar battery;
    private Button batteryApply;
    private MsiStatus last;
    private String profilesKey = "";

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            if (!busy) submit(() -> client.status());
            handler.postDelayed(this, POLL_MS);
        }
    };

    /** Opens the screen, probing msi-dc first when availability is unknown. */
    public static void open(Context context, SshHost host) {
        context.startActivity(new Intent(context, MsiActivity.class)
            .putExtra(EXTRA_HOST, SshHostCodec.encode(Collections.singletonList(host))));
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        List<SshHost> hosts = SshHostCodec.decode(getIntent().getStringExtra(EXTRA_HOST));
        if (hosts.isEmpty()) { finish(); return; }
        host = hosts.get(0);
        client = new MsiClient(this, host);
        setTitle(R.string.msi_title);
        buildUi();
        showStatus(getString(R.string.msi_connecting, host.displayName()), false);
        setControlsEnabled(false);
    }

    @Override protected void onResume() {
        super.onResume();
        if (client == null) return;
        visible = true;
        handler.removeCallbacks(poll);
        handler.post(poll);
    }

    @Override protected void onPause() {
        visible = false;
        handler.removeCallbacks(poll);
        super.onPause();
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    // --- commands ---------------------------------------------------------------------------

    private void submit(Supplier<MsiStatus> command) {
        if (busy) return;
        busy = true;
        setControlsEnabled(false);
        io.execute(() -> {
            MsiStatus result = command.get();
            handler.post(() -> {
                busy = false;
                if (isDestroyed()) return;
                render(result);
            });
        });
    }

    private void render(MsiStatus s) {
        if (!s.ok) {
            showStatus(describeError(s), true);
            setControlsEnabled(last != null && last.ok);
            return;
        }
        last = s;
        cpuView.setText(getString(R.string.msi_cpu_card, s.cpuTemp, s.cpuRpm));
        gpuView.setText(getString(R.string.msi_gpu_card, s.gpuTemp, s.gpuRpm));
        for (int i = 0; i < modeButtons.length; i++) {
            styleSegment(modeButtons[i], MsiStatus.MODES[i].equals(s.mode));
        }
        renderProfiles(s);
        if (!batteryTouched) battery.setProgress(Math.max(0, s.batteryThreshold - BATTERY_MIN));
        updateBatteryLabel();
        showStatus(s.batteryCapacity >= 0 ? getString(R.string.msi_status_battery, s.batteryCapacity)
            : getString(R.string.msi_status_ok), false);
        setControlsEnabled(true);
    }

    private String describeError(MsiStatus s) {
        if (MsiClient.ERR_MISSING.equals(s.error)) return getString(R.string.msi_error_missing);
        if (MsiClient.ERR_SUDO.equals(s.error)) return getString(R.string.msi_error_sudo);
        return s.hint.isEmpty() ? getString(R.string.msi_error_generic, s.error)
            : getString(R.string.msi_error_generic_hint, s.error, s.hint);
    }

    private void renderProfiles(MsiStatus s) {
        String key = String.join("\n", s.profiles) + "|" + s.profile;
        profilesHeading.setVisibility(s.profiles.isEmpty() ? View.GONE : View.VISIBLE);
        if (key.equals(profilesKey)) return;
        profilesKey = key;
        profilesBox.removeAllViews();
        for (String name : s.profiles) {
            Button b = button(name, v -> submit(() -> client.profile(name)));
            styleSegment(b, name.equals(s.profile));
            profilesBox.addView(b, rowParams());
        }
    }

    private void setControlsEnabled(boolean enabled) {
        for (Button b : modeButtons) b.setEnabled(enabled);
        battery.setEnabled(enabled);
        batteryApply.setEnabled(enabled);
        for (int i = 0; i < profilesBox.getChildCount(); i++) profilesBox.getChildAt(i).setEnabled(enabled);
    }

    // --- UI ---------------------------------------------------------------------------------

    private void buildUi() {
        int pad = px(R.dimen.terminal_ui_padding);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        TextView title = label(getString(R.string.msi_title_host, host.displayName()), 20, R.color.terminal_ui_text);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        LinearLayout cards = new LinearLayout(this);
        cpuView = card(getString(R.string.msi_cpu_card, 0, 0));
        gpuView = card(getString(R.string.msi_gpu_card, 0, 0));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        half.setMargins(0, pad, pad / 2, 0);
        cards.addView(cpuView, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        half2.setMargins(pad / 2, pad, 0, 0);
        cards.addView(gpuView, half2);
        root.addView(cards);

        root.addView(heading(R.string.msi_mode));
        LinearLayout modes = new LinearLayout(this);
        int[] names = {R.string.msi_mode_auto, R.string.msi_mode_basic, R.string.msi_mode_advanced, R.string.msi_mode_cooler};
        for (int i = 0; i < modeButtons.length; i++) {
            String mode = MsiStatus.MODES[i];
            modeButtons[i] = button(getString(names[i]), v -> submit(() -> client.mode(mode)));
            styleSegment(modeButtons[i], false);
            modes.addView(modeButtons[i], new LinearLayout.LayoutParams(0, px(R.dimen.terminal_ui_touch_target), 1));
        }
        root.addView(modes);

        profilesHeading = heading(R.string.msi_profiles);
        profilesHeading.setVisibility(View.GONE);
        root.addView(profilesHeading);
        profilesBox = new LinearLayout(this);
        profilesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(profilesBox);

        root.addView(heading(R.string.msi_battery));
        batteryLabel = label("", 14, R.color.terminal_ui_text);
        root.addView(batteryLabel);
        battery = new SeekBar(this);
        battery.setMax(100 - BATTERY_MIN);
        battery.setProgress(battery.getMax());
        battery.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) batteryTouched = true;
                updateBatteryLabel();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        root.addView(battery);
        batteryApply = button(getString(R.string.msi_battery_apply), v -> {
            int value = battery.getProgress() + BATTERY_MIN;
            batteryTouched = false;
            submit(() -> client.battery(value));
        });
        styleSegment(batteryApply, true);
        LinearLayout.LayoutParams apply = rowParams();
        apply.gravity = Gravity.END;
        root.addView(batteryApply, apply);

        statusLine = label("", 14, R.color.terminal_ui_secondary);
        statusLine.setPadding(0, pad, 0, 0);
        root.addView(statusLine);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(ContextCompat.getColor(this, R.color.terminal_ui_surface));
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void updateBatteryLabel() {
        batteryLabel.setText(getString(R.string.msi_battery_limit, battery.getProgress() + BATTERY_MIN));
    }

    private void showStatus(String text, boolean error) {
        statusLine.setText(text);
        statusLine.setTextColor(ContextCompat.getColor(this, error ? R.color.terminal_ui_error_text : R.color.terminal_ui_secondary));
    }

    private TextView card(String text) {
        TextView v = label(text, 16, R.color.terminal_ui_text);
        v.setBackgroundResource(R.drawable.terminal_ui_card);
        v.setPadding(px(R.dimen.terminal_ui_padding), px(R.dimen.terminal_ui_padding),
            px(R.dimen.terminal_ui_padding), px(R.dimen.terminal_ui_padding));
        return v;
    }

    private TextView heading(int text) {
        TextView v = label(getString(text), 14, R.color.terminal_ui_accent);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        v.setPadding(0, px(R.dimen.terminal_ui_padding), 0, px(R.dimen.terminal_ui_gap));
        return v;
    }

    private TextView label(String text, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(ContextCompat.getColor(this, color));
        return v;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setMinHeight(px(R.dimen.terminal_ui_touch_target));
        b.setOnClickListener(l);
        return b;
    }

    private void styleSegment(Button b, boolean selected) {
        b.setBackgroundResource(selected ? R.drawable.terminal_ui_primary : R.drawable.terminal_ui_card);
        b.setTextColor(ContextCompat.getColor(this, selected ? R.color.terminal_ui_on_accent : R.color.terminal_ui_text));
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = px(R.dimen.terminal_ui_gap);
        return p;
    }

    private int px(int dimen) { return getResources().getDimensionPixelSize(dimen); }
}
