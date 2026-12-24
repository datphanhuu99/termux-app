package com.termux.app.msi;

import android.content.Context;

import com.termux.app.files.FileBackend;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;

import java.io.IOException;

/** Runs `msi-dc` on a host through the shared SSH ControlMaster connection (one-off exec, no wakelock). */
final class MsiClient {
    static final String ERR_MISSING = "missing";
    static final String ERR_SUDO = "sudo";

    private final RemoteFileBackend backend;

    MsiClient(Context context, SshHost host) { backend = new RemoteFileBackend(context, host); }

    MsiStatus status() { return exec("status --json"); }

    MsiStatus mode(String mode) { return exec("mode " + SshCommandBuilder.shellQuote(mode)); }

    MsiStatus profile(String name) { return exec("profile " + SshCommandBuilder.shellQuote(name)); }

    MsiStatus battery(int percent) { return exec("battery " + percent); }

    private MsiStatus exec(String args) {
        try {
            FileBackend.Result r = backend.run("sudo -n msi-dc " + args);
            return classify(r.exit, r.out);
        } catch (IOException e) {
            return MsiStatus.failure(String.valueOf(e.getMessage()), "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return MsiStatus.failure("interrupted", "");
        }
    }

    /** Maps exit code/output to a status; special markers for the two setup problems. */
    static MsiStatus classify(int exit, String out) {
        if (out.contains("password is required") || out.contains("a terminal is required")) {
            return MsiStatus.failure(ERR_SUDO, "");
        }
        if (exit == 127 || out.contains("command not found") || out.contains("msi-dc: not found")) {
            return MsiStatus.failure(ERR_MISSING, "");
        }
        return MsiStatus.parse(out);
    }
}
