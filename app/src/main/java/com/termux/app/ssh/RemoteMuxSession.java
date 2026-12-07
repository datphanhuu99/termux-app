package com.termux.app.ssh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** A session reported by the default tmux or tmux-compatible amux server. */
public final class RemoteMuxSession {
    static final String CHANGE_OK = "termux-mux-changed";
    public final String mux;
    public final String name;
    public final long activity;
    private final String target;
    private final String generation;

    private RemoteMuxSession(String mux, String target, String name, String generation, long activity) {
        this.mux = mux;
        this.target = target;
        this.name = name;
        this.generation = generation;
        this.activity = activity;
    }

    public String key() {
        return mux + ":" + target + ":" + generation;
    }

    public String attach() {
        String command = "attach-session -t " + shellQuote(target);
        if (!canModify()) return mux + " " + command;
        return sessionGuard() + shellQuote(command) + " "
            + shellQuote("display-message -p 'Session is no longer available.'");
    }

    public String rename(String newName) {
        // rename-session expands tmux formats after parsing its arguments.
        return change("rename-session -t " + shellQuote(target) + " -- " + shellQuote(newName.replace("#", "##")));
    }

    public String close() {
        return change("kill-session -t " + shellQuote(target));
    }

    public boolean canModify() {
        return !generation.isEmpty();
    }

    String target() {
        return target;
    }

    String generation() {
        return generation;
    }

    private String change(String command) {
        if (!canModify()) throw new IllegalStateException("Missing remote session identity");
        return sessionGuard() + shellQuote(command + " ; display-message -p " + CHANGE_OK);
    }

    String sessionGuard() {
        String sameSession = "#{==:#{pid}:#{session_created}," + generation + "}";
        return mux + " if-shell -F -t " + shellQuote(target) + " " + shellQuote(sameSession) + " ";
    }

    public static boolean validName(String name) {
        return name.indexOf('.') < 0 && validReportedName(name);
    }

    private static boolean validReportedName(String name) {
        if (name.trim().isEmpty() || name.indexOf(':') >= 0) return false;
        for (int i = 0; i < name.length(); i++) {
            if (Character.isISOControl(name.charAt(i))) return false;
        }
        return true;
    }

    static List<RemoteMuxSession> parse(String output) {
        Map<String, RemoteMuxSession> sessions = new LinkedHashMap<>();
        for (String line : output.split("\\r?\\n")) {
            String[] fields = line.split("\\t", -1);
            RemoteMuxSession session;
            if (fields.length == 5 && (fields[0].equals("tmux") || fields[0].equals("amux"))
                && fields[1].matches("\\$[0-9]+") && validReportedName(fields[2])) {
                String generation = fields[3].matches("[0-9]+:[0-9]+") ? fields[3] : "";
                session = new RemoteMuxSession(fields[0], fields[1], fields[2], generation, latestActivity(fields[4]));
            } else if (fields.length == 2 && fields[0].equals("amux")) {
                int separator = fields[1].indexOf(": ");
                if (separator <= 0 || !fields[1].substring(separator + 2).matches("[0-9]+ windows?.*")) continue;
                String name = fields[1].substring(0, separator);
                if (!validReportedName(name)) continue;
                session = new RemoteMuxSession("amux", "=" + name, name, "", 0);
            } else {
                continue;
            }
            sessions.put(session.key(), session);
        }
        return new ArrayList<>(sessions.values());
    }

    private static long latestActivity(String timestamps) {
        long latest = 0;
        for (String stamp : timestamps.split(";")) {
            try {
                latest = Math.max(latest, Long.parseLong(stamp));
            } catch (NumberFormatException ignored) {
                // Older servers can omit an activity field.
            }
        }
        return latest;
    }
}
