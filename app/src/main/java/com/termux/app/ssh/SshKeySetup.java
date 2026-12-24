package com.termux.app.ssh;

import android.content.Context;

import com.termux.app.TermuxActivity;

/** Runs the SSH key scripts in a terminal session (TermuxActivity when available, else a background-started one). */
public final class SshKeySetup {

    private SshKeySetup() {}

    /** Generate the key if missing and install it on {@code host}; the user types the password once. */
    public static void install(Context context, SshHost host) {
        runScript(context, "ssh-key:" + host.displayName(), SshCommandBuilder.setupKeyScript(host));
    }

    static void runScript(Context context, String name, String script) {
        Context c = context;
        while (c instanceof android.content.ContextWrapper && !(c instanceof TermuxActivity)) {
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        if (c instanceof TermuxActivity) ((TermuxActivity) c).runSshSession(name, script);
        else SshLauncher.runInNewSession(context, name, script);
    }
}
