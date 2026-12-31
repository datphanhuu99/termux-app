package com.termux.app.sysinfo;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/** TMX-109: bottom sheet with the full machine info; {@link #update} redraws it live while open. */
final class SysInfoSheet {
    private final Activity activity;
    private Dialog dialog;
    private final List<TextView> values = new ArrayList<>();
    private TextView topView;
    private TextView sourceView;
    private TextView statusView;
    private TextView retryView;
    private final Runnable onRetry;
    private final Runnable onDismiss;

    SysInfoSheet(Activity activity, Runnable onDismiss, Runnable onRetry) {
        this.activity = activity;
        this.onDismiss = onDismiss;
        this.onRetry = onRetry;
    }

    boolean isShowing() { return dialog != null; }

    void show(String machine, SysInfo info) {
        if (dialog != null || activity.isFinishing() || activity.isDestroyed()) return;
        BottomSheetDialog sheet = new BottomSheetDialog(activity, R.style.Theme_TermuxApp_TerminalSheet);
        sheet.setOwnerActivity(activity);
        sheet.setTitle(machine);
        dialog = sheet;
        int padding = px(R.dimen.terminal_ui_padding);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(padding, padding, padding, padding);
        column.addView(label(machine, 17, R.color.terminal_ui_text, true));
        sourceView = label("", 12, R.color.terminal_ui_secondary, false);
        column.addView(sourceView);
        statusView = label("", 13, R.color.terminal_ui_temp_warn, false);
        statusView.setVisibility(View.GONE);
        column.addView(statusView);
        retryView = label(activity.getString(R.string.sysinfo_retry), 14, R.color.terminal_ui_accent, true);
        retryView.setGravity(Gravity.CENTER_VERTICAL);
        retryView.setMinHeight(px(R.dimen.terminal_ui_touch_target));
        retryView.setVisibility(View.GONE);
        retryView.setOnClickListener(v -> onRetry.run());
        column.addView(retryView);
        values.clear();
        for (int title : new int[] {R.string.sysinfo_cpu, R.string.sysinfo_cpu_temp, R.string.sysinfo_gpu_temp,
            R.string.sysinfo_fan, R.string.sysinfo_power, R.string.sysinfo_ram, R.string.sysinfo_disk,
            R.string.sysinfo_disk_io, R.string.sysinfo_net}) {
            column.addView(row(title));
        }
        column.addView(label(activity.getString(R.string.sysinfo_top), 13, R.color.terminal_ui_secondary, true));
        topView = label("", 13, R.color.terminal_ui_text, false);
        topView.setTypeface(Typeface.MONOSPACE);
        column.addView(topView);
        NestedScrollView scroll = new NestedScrollView(activity);
        scroll.addView(column);
        sheet.setContentView(scroll);
        BottomSheetBehavior<?> behavior = sheet.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.setOnDismissListener(d -> {
            if (dialog == sheet) dialog = null;
            onDismiss.run();
        });
        sheet.show();
        update(info);
    }

    void dismiss() {
        if (dialog != null) dialog.dismiss();
    }

    /** Shows a status line (lost/unsupported) and the retry button, or hides both when null. */
    void setStatus(String message, boolean canRetry) {
        if (dialog == null || statusView == null) return;
        statusView.setText(message);
        statusView.setVisibility(message == null ? View.GONE : View.VISIBLE);
        retryView.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    void update(SysInfo info) {
        if (dialog == null || values.size() < 9) return;
        SysInfo i = info == null ? SysInfo.empty() : info;
        sourceView.setText(i.fromQkit ? R.string.sysinfo_source_qkit
            : i.qkitStale ? R.string.sysinfo_source_qkit_stale : R.string.sysinfo_source_proc);
        String cpu = SysInfoFormat.percent(i.cpuPercent);
        values.get(0).setText(i.load == null ? cpu
            : activity.getString(R.string.sysinfo_join, cpu, activity.getString(R.string.sysinfo_load, i.load)));
        values.get(1).setText(SysInfoFormat.degrees(i.cpuTemp));
        values.get(2).setText(SysInfoFormat.degrees(i.gpuTemp));
        values.get(3).setText(fan(i));
        values.get(4).setText(power(i));
        values.get(5).setText(pair(i.ramUsedKb, i.ramTotalKb));
        values.get(6).setText(pair(i.diskUsedKb, i.diskTotalKb));
        values.get(7).setText(activity.getString(R.string.sysinfo_io_format,
            SysInfoFormat.megabytesPerSecond(i.diskReadBps), SysInfoFormat.megabytesPerSecond(i.diskWriteBps)));
        values.get(8).setText(activity.getString(R.string.sysinfo_net_format,
            SysInfoFormat.megabytesPerSecond(i.netTxBps), SysInfoFormat.megabytesPerSecond(i.netRxBps)));
        topView.setText(i.top.isEmpty() ? SysInfoFormat.DASH : String.join("\n", i.top));
    }

    private String fan(SysInfo i) {
        if (i.cpuRpm == null && i.gpuRpm == null) return SysInfoFormat.DASH;
        return activity.getString(R.string.sysinfo_fan_format, SysInfoFormat.rpm(i.cpuRpm), SysInfoFormat.rpm(i.gpuRpm));
    }

    private String power(SysInfo i) {
        String text = SysInfoFormat.text(i.powerMode);
        if (i.battery != null) text = activity.getString(R.string.sysinfo_join, text, i.battery);
        if (i.cooler != null) text = activity.getString(R.string.sysinfo_join, text, i.cooler);
        return text;
    }

    private static String pair(Double used, Double total) {
        if (used == null || total == null) return SysInfoFormat.DASH;
        return SysInfoFormat.kilobytes(used) + " / " + SysInfoFormat.kilobytes(total);
    }

    private View row(int title) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(R.dimen.terminal_ui_touch_target));
        TextView name = label(activity.getString(title), 14, R.color.terminal_ui_secondary, false);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 0.4f));
        TextView value = label(SysInfoFormat.DASH, 14, R.color.terminal_ui_text, false);
        row.addView(value, new LinearLayout.LayoutParams(0, -2, 0.6f));
        values.add(value);
        return row;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(ContextCompat.getColor(activity, color));
        if (bold) view.setTypeface(view.getTypeface(), Typeface.BOLD);
        return view;
    }

    private int px(int dimen) {
        return activity.getResources().getDimensionPixelSize(dimen);
    }
}
