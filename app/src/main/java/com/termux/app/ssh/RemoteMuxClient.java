package com.termux.app.ssh;

import android.content.Context;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** Uses SSH control channels when available, without writing to the displayed PTY. */
public final class RemoteMuxClient {
    private static final String FORMAT = "#{session_id}\t#{session_name}\t#{pid}:#{session_created}\t"
        + "#{session_activity};#{W:#{window_activity};}";
    private static final String LIST = "if command -v tmux >/dev/null 2>&1; then tmux ls -F "
        + shellQuote("tmux\t" + FORMAT) + " 2>/dev/null; fi; "
        + "if command -v amux >/dev/null 2>&1; then "
        + "(amux ls -F " + shellQuote("amux\t" + FORMAT) + " 2>/dev/null || amux ls 2>/dev/null) "
        + "| while IFS= read -r line; do case \"$line\" in "
        + "'amux\t'*) printf '%s\\n' \"$line\" ;; "
        + "*) printf 'amux\\t%s\\n' \"$line\" ;; esac; done; fi; "
        + "exit 0";

    private RemoteMuxClient() {}

    public static List<RemoteMuxSession> list(Context context, SshHost host)
        throws IOException, InterruptedException {
        return RemoteMuxSession.parse(run(context, host, LIST));
    }

    public static void change(Context context, SshHost host, String operation)
        throws IOException, InterruptedException {
        if (!run(context, host, operation).contains(RemoteMuxSession.CHANGE_OK + "\n")) {
            throw new IOException("Remote session changed before the operation");
        }
    }

    /** Resolve the launch target of a managed SSH terminal once when the sheet opens. */
    public static RemoteMuxSession attachedSession(Context context, SshHost host, String script)
        throws IOException, InterruptedException {
        if (SshCommandBuilder.connectScript(host).equals(script)) return null;
        for (RemoteMuxSession session : list(context, host)) {
            if (attachScript(host, session).equals(script)) return session;
        }
        throw new IOException("Could not resolve the attached multiplexer session");
    }

    public static List<RemoteMuxWindow> listWindows(Context context, SshHost host, RemoteMuxSession session)
        throws IOException, InterruptedException {
        String output = runWindowCommand(context, host, RemoteMuxWindow.listCommand(host.sessionName, session));
        return RemoteMuxWindow.parse(output);
    }

    public static void selectWindow(Context context, SshHost host, RemoteMuxSession session, int index)
        throws IOException, InterruptedException {
        runWindowCommand(context, host, RemoteMuxWindow.selectCommand(host.sessionName, session, index));
    }

    private static String runWindowCommand(Context context, SshHost host, String command)
        throws IOException, InterruptedException {
        String output = run(context, host, command);
        for (String line : output.split("\\r?\\n")) {
            if (line.equals(RemoteMuxWindow.MISSING_SESSION)) throw new IOException("Remote session is unavailable");
        }
        return output;
    }

    public static String attachScript(SshHost host, RemoteMuxSession session) {
        return attachPrefix(host) + "# " + session.generation() + "\n" + SshCommandBuilder.connectScript(host,
            SshCommandBuilder.loginCommand("exec " + session.attach()), false);
    }

    static String attachPrefix(SshHost host) {
        UUID profile = UUID.nameUUIDFromBytes(SshLauncher.hostKey(host).getBytes(StandardCharsets.UTF_8));
        return "# termux-mux " + profile + "\n";
    }

    private static String run(Context context, SshHost host, String command)
        throws IOException, InterruptedException {
        String script = "exec timeout -k 2 12 ssh -T -o BatchMode=yes "
            + SshCommandBuilder.sshOptions(host) + SshCommandBuilder.sharedConnectionOptions(host)
            + " " + shellQuote(SshCommandBuilder.sshTarget(host)) + " "
            + shellQuote(SshCommandBuilder.loginCommand(command)) + " 2>/dev/null";
        ProcessBuilder builder = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", script);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        return readProcess(builder.start());
    }

    static String readProcess(Process process) throws IOException, InterruptedException {
        // A pipe read can block through an interrupt. Keep the request worker
        // interruptible so cancellation can destroy SSH and release the queue.
        FutureTask<String> stdout = new FutureTask<>(() -> {
            try (InputStream input = process.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > 256 * 1024) throw new IOException("SSH output too large");
                    output.write(buffer, 0, count);
                }
                return output.toString("UTF-8");
            }
        });
        try {
            process.getOutputStream().close();
            Thread reader = new Thread(stdout, "TermuxRemoteMuxOutput");
            reader.setDaemon(true);
            reader.start();
            String output = stdout.get();
            if (process.waitFor() != 0) throw new IOException("SSH command failed");
            return output;
        } catch (ExecutionException e) {
            throw new IOException("Could not read SSH output", e.getCause());
        } finally {
            process.destroy();
        }
    }
}
