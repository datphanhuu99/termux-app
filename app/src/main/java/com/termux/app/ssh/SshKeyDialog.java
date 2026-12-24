package com.termux.app.ssh;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Settings entry "SSH key": shows the default key, and creates / copies / shares it. */
public final class SshKeyDialog {

    private static final String PUB_NAME = ".ssh/id_ed25519.pub";

    private SshKeyDialog() {}

    /** Public key text, or null when no key has been generated yet. */
    static String readPublicKey() {
        try {
            File pub = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, PUB_NAME);
            return new String(Files.readAllBytes(pub.toPath()), StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return null;
        }
    }

    public static void show(Context context) {
        Context ctx = SshHostEditor.themed(context);
        String pub = readPublicKey();
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(ctx).setTitle(R.string.title_ssh_key)
            .setNegativeButton(android.R.string.cancel, null);
        if (pub == null) {
            b.setMessage(R.string.msg_ssh_key_missing)
                .setPositiveButton(R.string.action_ssh_key_create, (d, w) ->
                    SshKeySetup.runScript(context, "ssh-keygen", SshCommandBuilder.generateKeyScript()));
        } else {
            String fp = SshKeyInfo.fingerprint(pub);
            b.setMessage(ctx.getString(R.string.msg_ssh_key_info, fp == null ? "?" : fp, pub))
                .setPositiveButton(R.string.action_ssh_key_copy, (d, w) -> copy(ctx, pub))
                .setNeutralButton(R.string.action_ssh_key_share, (d, w) -> share(ctx, pub));
        }
        AlertDialog dialog = b.create();
        dialog.show();
    }

    private static void copy(Context ctx, String pub) {
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("ssh public key", pub));
        Toast.makeText(ctx, R.string.msg_ssh_public_key_copied, Toast.LENGTH_SHORT).show();
    }

    private static void share(Context ctx, String pub) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pub);
        Intent chooser = Intent.createChooser(send, ctx.getString(R.string.action_ssh_key_share));
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(chooser);
    }
}
