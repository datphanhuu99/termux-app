package com.termux.app.ssh;

import java.util.ArrayList;
import java.util.List;

/** Encodes saved hosts as text: one host per line, fields separated by tabs. */
public final class SshHostCodec {

    private static final int FIELDS = 6;

    private SshHostCodec() {}

    public static String encode(List<SshHost> hosts) {
        StringBuilder sb = new StringBuilder();
        for (SshHost h : hosts) {
            if (!h.isValid()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(h.name).append('\t').append(h.user).append('\t').append(h.host).append('\t')
                .append(h.port).append('\t').append(h.identityFile).append('\t').append(h.sessionName);
        }
        return sb.toString();
    }

    /** Invalid/corrupt lines are skipped. */
    public static List<SshHost> decode(String encoded) {
        List<SshHost> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return out;
        for (String line : encoded.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS) continue;
            int port;
            try { port = Integer.parseInt(f[3]); } catch (NumberFormatException e) { continue; }
            SshHost h = new SshHost(f[0], f[1], f[2], port, f[4], f[5]);
            if (h.isValid()) out.add(h);
        }
        return out;
    }
}
