package com.termux.app.terminal;

import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.termux.R;
import com.termux.app.TermuxActivity;

import java.text.NumberFormat;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TerminalStatusBar {
    private static final String CAST = "cast";
    private static final String SCREEN = "screen";
    private static final String CAST_ERROR = "cast-error";

    private final TermuxActivity activity;
    private final LinearLayout row;
    private final View scroll;
    private final Map<String, TerminalStatus> local = new LinkedHashMap<>();
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final Map<String, View> actionViews = new LinkedHashMap<>();
    private final Map<String, TerminalStatus> actionStatus = new LinkedHashMap<>();
    private AlertDialog dialog;
    private String dialogKey;
    private TerminalStatus dialogStatus;

    public TerminalStatusBar(TermuxActivity activity) {
        this.activity = activity;
        row = activity.findViewById(R.id.terminal_status_pills);
        scroll = activity.findViewById(R.id.terminal_status_scroll);
        TerminalStatus.STATUSES.observe(activity, this::render);
    }

    public void setCasting(String detail) {
        if (detail != null) local.remove(CAST_ERROR);
        set(CAST, detail == null ? null
            : new TerminalStatus(R.string.terminal_status_cast, -1, detail, false));
    }

    public void showCastError(String detail) {
        set(CAST_ERROR, new TerminalStatus(R.string.terminal_status_cast_failed, -1, detail, true));
    }

    public void setKeepScreenOn(boolean enabled, boolean automatic) {
        set(SCREEN, enabled ? new TerminalStatus(R.string.action_toggle_keep_screen_on, -1,
            activity.getString(automatic ? R.string.terminal_status_screen_cast_detail
                : R.string.terminal_status_screen_detail), false) : null);
    }

    public void dismissDetails() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
            dialogKey = null;
            dialogStatus = null;
        }
    }

    private void set(String key, TerminalStatus status) {
        if (status == null) local.remove(key);
        else local.put(key, status);
        render(TerminalStatus.STATUSES.getValue());
    }

    private void render(Map<String, TerminalStatus> transfers) {
        Map<String, TerminalStatus> visible = new LinkedHashMap<>(local);
        visible.putAll(transfers);
        buttons.entrySet().removeIf(item -> {
            if (visible.containsKey(item.getKey())) return false;
            row.removeView(item.getValue());
            removeAction(item.getKey());
            return true;
        });
        int index = 0;
        for (Map.Entry<String, TerminalStatus> item : visible.entrySet()) {
            String key = item.getKey();
            TerminalStatus status = item.getValue();
            Button button = buttons.get(key);
            if (button == null) {
                button = (Button) activity.getLayoutInflater().inflate(R.layout.terminal_status_pill, row, false);
                row.addView(button, index);
                buttons.put(key, button);
            }
            String label = label(status);
            if (!label.contentEquals(button.getText()) || !Boolean.valueOf(status.error).equals(button.getTag())) {
                button.setText(label);
            }
            if (!Boolean.valueOf(status.error).equals(button.getTag())) {
                button.setTag(status.error);
                button.setBackgroundResource(status.error ? R.drawable.terminal_ui_status_error
                    : R.drawable.terminal_ui_status_active);
                int padding = activity.getResources().getDimensionPixelSize(R.dimen.terminal_ui_padding);
                button.setPaddingRelative(padding, 0, padding, 0);
                button.setTextColor(ContextCompat.getColor(activity, status.error
                    ? R.color.terminal_ui_error_text : R.color.terminal_ui_text));
            }
            button.setOnClickListener(view -> showDetails(key, status));
            bindAction(key, status, button);
            index += actionViews.containsKey(key) ? 2 : 1;
        }
        scroll.setVisibility(visible.isEmpty() ? View.GONE : View.VISIBLE);
        TerminalStatus selected = visible.get(dialogKey);
        if (dialog != null) {
            if (selected == null || (selected != dialogStatus && (selected.error || dialogStatus.error))) {
                dismissDetails();
            } else if (!selected.error) {
                dialog.setTitle(label(selected));
                dialog.setMessage(selected.detail);
            }
        }
    }

    private void removeAction(String key) {
        View old = actionViews.remove(key);
        actionStatus.remove(key);
        if (old != null) row.removeView(old);
    }

    /** Cancel/retry right next to the label so it is one tap away, not hidden in the details dialog. */
    private void bindAction(String key, TerminalStatus status, Button pill) {
        if (actionStatus.get(key) == status) return;
        removeAction(key);
        View view = StatusActionButton.create(activity, status, () -> acknowledge(key, status));
        if (view == null) return;
        row.addView(view, row.indexOfChild(pill) + 1);
        actionViews.put(key, view);
        actionStatus.put(key, status);
    }

    private String label(TerminalStatus status) {
        String title = activity.getString(status.title);
        if (status.percent < 0) return title;
        String percent = NumberFormat.getPercentInstance().format(status.percent / 100.0);
        return activity.getString(R.string.terminal_status_percentage, title, percent);
    }

    private void showDetails(String key, TerminalStatus status) {
        if (activity.getAppLock().isLocked()) return;
        dismissDetails();
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(
            new ContextThemeWrapper(activity, R.style.Theme_TermuxApp_Settings))
            .setBackground(ContextCompat.getDrawable(activity, R.drawable.terminal_ui_card))
            .setTitle(label(status))
            .setMessage(status.detail);
        if (status.action == null) {
            builder.setPositiveButton(android.R.string.ok, (d, w) -> acknowledge(key, status));
        } else {
            builder.setNegativeButton(android.R.string.ok, (d, w) -> acknowledge(key, status));
            builder.setPositiveButton(status.actionLabel, (d, w) -> {
                acknowledge(key, status);
                status.action.accept(activity);
            });
        }
        dialog = builder.create();
        dialogKey = key;
        dialogStatus = status;
        dialog.setOnDismissListener(d -> {
            if (dialog == d) {
                dialog = null;
                dialogKey = null;
                dialogStatus = null;
            }
        });
        dialog.show();
    }

    private void acknowledge(String key, TerminalStatus status) {
        if (!status.dismissible) return;
        if (local.get(key) == status) set(key, null);
        else if (TerminalStatus.STATUSES.getValue().get(key) == status) TerminalStatus.clear(key);
    }
}
