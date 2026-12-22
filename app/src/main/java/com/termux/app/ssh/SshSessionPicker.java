package com.termux.app.ssh;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;

import com.termux.R;
import com.termux.shared.termux.interact.TextInputDialogUtils;

/** Ask which remote session to attach right after a host is chosen (T-123). */
public final class SshSessionPicker {

    public interface Listener { void onSession(SshHost host); }

    private SshSessionPicker() {}

    public static void show(Activity activity, SshHost host, Listener listener) {
        String[] items = {
            activity.getString(R.string.ssh_session_default, host.sessionName),
            activity.getString(R.string.ssh_session_custom)
        };
        new AlertDialog.Builder(activity)
            .setTitle(host.displayName())
            .setItems(items, (d, which) -> {
                if (which == 0) listener.onSession(host);
                else askName(activity, host, null, listener);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Ask for a session name (existing = join, new = create); {@code initial} pre-fills the field. */
    public static void askName(Activity activity, SshHost host, String initial, Listener listener) {
        TextInputDialogUtils.textInput(activity, R.string.ssh_session_custom_title, initial,
            R.string.action_ssh_connect, text -> {
                String name = text == null ? "" : text.trim();
                if (!SshHost.isValidSessionName(name)) {
                    Toast.makeText(activity, R.string.ssh_session_invalid, Toast.LENGTH_LONG).show();
                    return;
                }
                listener.onSession(host.withSession(name));
            }, -1, null, -1, null, null);
    }
}
