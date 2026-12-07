package com.termux.app.ssh;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** A window in a single tmux or amux session. */
public final class RemoteMuxWindow {
    static final String MISSING_SESSION = "termux-mux-session-unavailable";
    private static final String FORMAT = "#{window_index}\t#{window_name}\t#{window_active}\t"
        + "#{window_activity_flag}\t#{window_bell_flag}";

    public final int index;
    public final String name;
    public final boolean active;
    public final boolean hasAlert;

    private RemoteMuxWindow(int index, String name, boolean active, boolean hasAlert) {
        this.index = index;
        this.name = name;
        this.active = active;
        this.hasAlert = hasAlert;
    }

    static String listCommand(String defaultName, RemoteMuxSession session) {
        return command(defaultName, session, "list-windows", ":", " -F " + shellQuote(FORMAT));
    }

    static String selectCommand(String defaultName, RemoteMuxSession session, int index) {
        if (index < 0) throw new IllegalArgumentException("Negative window index");
        return command(defaultName, session, "select-window", ":" + index, "");
    }

    private static String command(String defaultName, RemoteMuxSession session, String operation,
                                  String targetSuffix, String options) {
        String prefix = operation + " -t ";
        if (session == null) {
            String amuxTarget = shellQuote("=" + defaultName + targetSuffix);
            // tmux replaces periods with underscores when creating a named session.
            String tmuxTarget = shellQuote("=" + defaultName.replace('.', '_') + targetSuffix);
            return "if command -v amux >/dev/null 2>&1; then exec amux " + prefix + amuxTarget + options
                + "; else exec tmux " + prefix + tmuxTarget + options + "; fi";
        }
        String arguments = prefix + shellQuote(session.target() + targetSuffix) + options;
        if (!session.canModify()) return "exec " + session.mux + " " + arguments;
        return "exec " + session.sessionGuard() + shellQuote(arguments) + " "
            + shellQuote("display-message -p " + MISSING_SESSION);
    }

    public static List<RemoteMuxWindow> parse(String output) {
        List<RemoteMuxWindow> windows = new ArrayList<>();
        for (String line : output.split("\\r?\\n")) {
            String[] fields = line.split("\\t", -1);
            int flags = fields.length - 3;
            if (flags < 2 || !flag(fields[flags]) || !flag(fields[flags + 1]) || !flag(fields[flags + 2])) continue;
            try {
                int index = Integer.parseInt(fields[0]);
                if (index < 0) continue;
                StringBuilder name = new StringBuilder(fields[1]);
                for (int i = 2; i < flags; i++) name.append('\t').append(fields[i]);
                windows.add(new RemoteMuxWindow(index, name.toString(), fields[flags].equals("1"),
                    fields[flags + 1].equals("1") || fields[flags + 2].equals("1")));
            } catch (NumberFormatException ignored) {
                // Ignore malformed rows and login banners.
            }
        }
        return windows;
    }

    private static boolean flag(String value) {
        return value.equals("0") || value.equals("1");
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof RemoteMuxWindow)) return false;
        RemoteMuxWindow window = (RemoteMuxWindow) other;
        return index == window.index && name.equals(window.name) && active == window.active && hasAlert == window.hasAlert;
    }

    @Override
    public int hashCode() {
        return Objects.hash(index, name, active, hasAlert);
    }
}
