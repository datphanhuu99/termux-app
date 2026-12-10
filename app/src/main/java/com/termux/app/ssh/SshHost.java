package com.termux.app.ssh;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A saved SSH host. Deliberately has no password field: authentication is via SSH keys
 * (or an interactive prompt that is never stored).
 */
public final class SshHost {

    public static final int DEFAULT_PORT = 22;
    public static final String DEFAULT_SESSION = "main";

    private static final Pattern HOST = Pattern.compile("^[A-Za-z0-9._:\\-\\[\\]%]+$");
    private static final Pattern USER = Pattern.compile("^[A-Za-z0-9._][A-Za-z0-9._\\-]*$");
    private static final Pattern SESSION = Pattern.compile("^[A-Za-z0-9._\\-]+$");
    private static final Pattern IDENTITY = Pattern.compile("^[A-Za-z0-9._/~\\-]*$");

    public final String name;
    public final String user;
    public final String host;
    public final int port;
    /** Optional private key path, e.g. ~/.ssh/id_ed25519. Empty = ssh default keys. */
    public final String identityFile;
    public final String sessionName;

    public SshHost(String name, String user, String host, int port, String identityFile, String sessionName) {
        this.name = trim(name);
        this.user = trim(user);
        this.host = trim(host);
        this.port = port;
        this.identityFile = trim(identityFile);
        String s = trim(sessionName);
        this.sessionName = s.isEmpty() ? DEFAULT_SESSION : s;
    }

    /** Same endpoint, different remote multiplexer session. */
    public SshHost withSession(String session) {
        return new SshHost(name, user, host, port, identityFile, session);
    }

    public static boolean isValidSessionName(String s) {
        return s != null && SESSION.matcher(s).matches() && !s.startsWith("-");
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    public String displayName() {
        return name.isEmpty() ? user + "@" + host : name;
    }

    /** @return list of validation error messages (empty = valid). */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (name.contains("\t") || name.contains("\n")) errors.add("name must not contain tabs/newlines");
        if (!USER.matcher(user).matches()) errors.add("invalid user");
        if (!HOST.matcher(host).matches() || host.startsWith("-")) errors.add("invalid host");
        if (port < 1 || port > 65535) errors.add("port must be 1-65535");
        if (!IDENTITY.matcher(identityFile).matches() || identityFile.startsWith("-")) errors.add("invalid identity file path");
        if (!SESSION.matcher(sessionName).matches() || sessionName.startsWith("-")) errors.add("invalid session name");
        return errors;
    }

    public boolean isValid() { return validate().isEmpty(); }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SshHost)) return false;
        SshHost h = (SshHost) o;
        return port == h.port && name.equals(h.name) && user.equals(h.user) && host.equals(h.host)
            && identityFile.equals(h.identityFile) && sessionName.equals(h.sessionName);
    }

    @Override
    public int hashCode() { return (user + "@" + host + ":" + port).hashCode(); }
}
