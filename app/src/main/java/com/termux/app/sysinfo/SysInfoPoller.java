package com.termux.app.sysinfo;

import com.termux.app.ssh.SshHost;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * TMX-109: owns the one exec channel that streams probe snapshots. Start/stop is idempotent; a
 * stopped or replaced channel never reports again (generation check), and the channel is closed on stop.
 */
final class SysInfoPoller {
    /** An open exec channel; {@link #close()} must unblock a pending read. */
    interface Connection {
        BufferedReader reader();
        void close();
    }

    interface Opener {
        Connection open(SshHost host) throws IOException;
    }

    interface Listener {
        void onInfo(SysInfo info);
        /** The channel ended or could not open while still wanted. */
        void onLost();
    }

    private final Opener opener;
    private final Listener listener;
    private final Object lock = new Object();
    private SshHost host;
    private Connection connection;
    private int generation;

    SysInfoPoller(Opener opener, Listener listener) {
        this.opener = opener;
        this.listener = listener;
    }

    boolean isRunning() {
        synchronized (lock) { return host != null; }
    }

    void start(SshHost target) {
        int mine;
        synchronized (lock) {
            if (target.equals(host)) return;
            closeLocked();
            host = target;
            mine = ++generation;
        }
        Thread thread = new Thread(() -> run(target, mine), "TermuxSysInfo");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        synchronized (lock) { closeLocked(); }
    }

    private void closeLocked() {
        generation++;
        host = null;
        Connection old = connection;
        connection = null;
        if (old != null) old.close();
    }

    private boolean current(int mine) {
        synchronized (lock) { return generation == mine; }
    }

    private void run(SshHost target, int mine) {
        Connection opened = null;
        try {
            opened = opener.open(target);
            synchronized (lock) {
                if (generation != mine) {
                    opened.close();
                    return;
                }
                connection = opened;
            }
            read(opened.reader(), mine);
        } catch (IOException ignored) {
            // Reported below as lost.
        }
        if (opened != null) opened.close();
        boolean lost;
        synchronized (lock) {
            lost = generation == mine;
            if (lost) {
                host = null;
                connection = null;
            }
        }
        if (lost) listener.onLost();
    }

    private void read(BufferedReader reader, int mine) throws IOException {
        List<String> lines = new ArrayList<>();
        SysInfoRaw previous = null;
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.equals(SysInfoRaw.END)) {
                lines.add(line);
                continue;
            }
            SysInfoRaw raw = SysInfoRaw.parse(lines);
            lines.clear();
            if (!current(mine)) return;
            listener.onInfo(SysInfo.of(raw, previous));
            previous = raw;
        }
    }
}
