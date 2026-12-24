package com.termux.app.ssh;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.view.ContextThemeWrapper;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;

import java.util.List;

/** M3 add/edit dialog for one SSH host, shared by Home and the SSH hosts screen. */
public final class SshHostEditor {

    public interface Callback { void onSaved(SshHost host); }

    private SshHostEditor() {}

    /** Themed context so the dialog looks the same from any host activity. */
    public static Context themed(Context context) {
        return new ContextThemeWrapper(context, R.style.Theme_TermuxApp_Settings);
    }

    /** Saves a new host (old == null) or replaces {@code old} in the store, then calls back. */
    public static AlertDialog show(Context context, SshHost old, Callback onSaved, Runnable onCancel) {
        Context ctx = themed(context);
        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 24);
        form.setPadding(pad, dp(ctx, 8), pad, 0);
        EditText name = field(form, R.string.label_ssh_name, old == null ? "" : old.name, InputType.TYPE_CLASS_TEXT);
        EditText user = field(form, R.string.label_ssh_user, old == null ? "" : old.user, InputType.TYPE_CLASS_TEXT);
        EditText host = field(form, R.string.label_ssh_host, old == null ? "" : old.host,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText port = field(form, R.string.label_ssh_port,
            String.valueOf(old == null ? SshHost.DEFAULT_PORT : old.port), InputType.TYPE_CLASS_NUMBER);
        EditText key = field(form, R.string.label_ssh_identity_short, old == null ? "" : old.identityFile, InputType.TYPE_CLASS_TEXT);
        // TMX-78: long hints were truncated; keep the label short and explain below.
        for (android.view.ViewParent p = key.getParent(); p != null; p = p.getParent()) {
            if (p instanceof TextInputLayout) { ((TextInputLayout) p).setHelperText(ctx.getString(R.string.helper_ssh_identity)); break; }
        }
        EditText session = field(form, R.string.label_ssh_session,
            old == null ? SshHost.DEFAULT_SESSION : old.sessionName, InputType.TYPE_CLASS_TEXT);

        CheckBox setupKey = new CheckBox(ctx);
        setupKey.setText(R.string.label_ssh_use_key);
        // Default on only for a new host without its own identity file (TMX-98).
        setupKey.setChecked(old == null && key.getText().length() == 0);
        form.addView(setupKey);

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(form);
        boolean[] saved = {false};
        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx)
            .setTitle(old == null ? R.string.action_ssh_add_host : R.string.action_ssh_edit)
            .setView(scroll)
            .setPositiveButton(R.string.action_ssh_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int p;
            try { p = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException e) { p = -1; }
            SshHost h = new SshHost(name.getText().toString(), user.getText().toString(), host.getText().toString(),
                p, key.getText().toString(), session.getText().toString());
            List<String> errors = h.validate();
            if (!errors.isEmpty()) {
                Toast.makeText(ctx, TextUtils.join(", ", errors), Toast.LENGTH_LONG).show();
                return;
            }
            List<SshHost> hosts = SshHostStore.load(ctx);
            int index = old == null ? -1 : indexOf(hosts, old);
            if (index >= 0) hosts.set(index, h); else hosts.add(h);
            SshHostStore.save(ctx, hosts);
            saved[0] = true;
            dialog.dismiss();
            if (onSaved != null) onSaved.onSaved(h);
            if (setupKey.isChecked()) SshKeySetup.install(context, h);
        }));
        dialog.setOnDismissListener(d -> { if (!saved[0] && onCancel != null) onCancel.run(); });
        dialog.show();
        return dialog;
    }

    private static int indexOf(List<SshHost> hosts, SshHost old) {
        for (int i = 0; i < hosts.size(); i++) {
            SshHost h = hosts.get(i);
            if (h.name.equals(old.name) && h.user.equals(old.user) && h.host.equals(old.host) && h.port == old.port)
                return i;
        }
        return -1;
    }

    /** Outlined M3 text field with a floating hint label. */
    public static EditText field(LinearLayout parent, int label, String value, int inputType) {
        Context ctx = parent.getContext();
        TextInputLayout layout = new TextInputLayout(ctx, null,
            com.google.android.material.R.attr.textInputOutlinedStyle);
        layout.setHint(ctx.getString(label));
        TextInputEditText e = new TextInputEditText(layout.getContext());
        e.setSingleLine(true);
        e.setInputType(inputType | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(value);
        layout.addView(e);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(ctx, 8);
        parent.addView(layout, params);
        return e;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
