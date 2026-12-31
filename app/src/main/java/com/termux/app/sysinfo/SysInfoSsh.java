package com.termux.app.sysinfo;

import android.content.Context;

import com.termux.R;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** TMX-109: runs the probe over its own ssh exec channel (shares the host's ControlMaster, never touches the terminal). */
final class SysInfoSsh implements SysInfoPoller.Opener {
    private final Context context;
    private String script;

    SysInfoSsh(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public SysInfoPoller.Connection open(SshHost host) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c",
            command(host, probe()));
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        builder.redirectErrorStream(false);
        Process process = builder.start();
        process.getOutputStream().close();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        return new SysInfoPoller.Connection() {
            @Override public BufferedReader reader() { return reader; }
            @Override public void close() {
                process.destroy();
                try { process.getInputStream().close(); } catch (IOException ignored) { /* only unblocks the reader */ }
            }
        };
    }

    /** ssh replaces bash (exec) so destroying the process ends the channel; the remote loop dies on its next write. */
    static String command(SshHost host, String probe) {
        String remote = "exec sh -c " + shellQuote(probe);
        return "exec ssh -T " + SshCommandBuilder.sshOptions(host)
            + " -o BatchMode=yes -o StrictHostKeyChecking=yes"
            + SshCommandBuilder.sharedConnectionOptions(host) + " "
            + shellQuote(SshCommandBuilder.sshTarget(host)) + " " + shellQuote(remote);
    }

    private String probe() throws IOException {
        if (script != null) return script;
        try (InputStream in = context.getResources().openRawResource(R.raw.sysinfo_probe)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            int count;
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
            script = out.toString("UTF-8");
        }
        return script;
    }
}
