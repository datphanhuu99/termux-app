package com.termux.app.ssh;

/** Builds the bash scripts run inside a Termux session for SSH actions. */
public final class SshCommandBuilder {

    public static final String DEFAULT_KEY = "~/.ssh/id_ed25519";

    private SshCommandBuilder() {}

    /** Quote a string for POSIX shells using single quotes. */
    public static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Remote command: attach/create session with amux, fall back to tmux, then a login shell. */
    public static String remoteAttachCommand(String sessionName) {
        String inner = "if command -v amux >/dev/null 2>&1; then amux new -A -s " + sessionName + " && exit 0; fi; "
            + "if command -v tmux >/dev/null 2>&1; then exec tmux new -A -s " + sessionName + "; "
            + "else echo 'amux/tmux not found, opening plain shell'; exec \"${SHELL:-sh}\" -l; fi";
        // Run via a login shell so PATH from the user's profile (e.g. ~/.local/bin) is available.
        return "exec \"${SHELL:-sh}\" -lc " + shellQuote(inner);
    }

    static String sshOptions(SshHost h) {
        StringBuilder sb = new StringBuilder();
        sb.append("-o ServerAliveInterval=15 -o ServerAliveCountMax=3 -o ConnectTimeout=10");
        sb.append(" -o PreferredAuthentications=publickey -o PasswordAuthentication=no -o KbdInteractiveAuthentication=no");
        sb.append(" -p ").append(h.port);
        if (!h.identityFile.isEmpty()) sb.append(" -i ").append(identityArg(h.identityFile));
        return sb.toString();
    }

    /** "~/x" must stay unquoted for tilde expansion; the path is validated to be shell-safe. */
    static String identityArg(String path) {
        if (path.startsWith("~/")) return "~/" + shellQuote(path.substring(2));
        return shellQuote(path);
    }

    private static final String ENSURE_SSH =
        "command -v ssh >/dev/null 2>&1 || { echo '[ssh] openssh not installed, installing...'; pkg install -y openssh || exit 1; }\n";

    /**
     * Connect and attach the remote session. Reconnects automatically while ssh exits with 255
     * (connection error / network drop). Gives up after 20 quick consecutive failures
     * (e.g. wrong host or key not authorised).
     */
    public static String connectScript(SshHost h) {
        String target = shellQuote(h.user + "@" + h.host);
        return ENSURE_SSH
            + "remote=" + shellQuote(remoteAttachCommand(h.sessionName)) + "\n"
            + "trap 'exit 130' INT\n"
            + "trap 'exit 143' TERM\n"
            + "fails=0; delay=2\n"
            + "while true; do\n"
            + "  start=$(date +%s)\n"
            + "  ssh -t " + sshOptions(h) + " " + target + " \"$remote\"\n"
            + "  rc=$?\n"
            + "  [ \"$rc\" -ne 255 ] && break\n"
            + "  if [ $(( $(date +%s) - start )) -ge 30 ]; then fails=0; delay=2; else fails=$((fails+1)); fi\n"
            + "  if [ \"$fails\" -ge 20 ]; then echo '[ssh] too many failed attempts, giving up'; break; fi\n"
            + "  echo \"[ssh] connection lost, reconnecting in ${delay}s (Ctrl+C to stop)...\"\n"
            + "  sleep \"$delay\"; [ \"$delay\" -lt 30 ] && delay=$((delay*2))\n"
            + "  [ \"$delay\" -gt 30 ] && delay=30\n"
            + "done\n"
            + "echo \"[ssh] finished (exit $rc). Press Enter to close.\"; read -r _\n";
    }

    /** Generate an ed25519 key if missing (ssh-keygen asks for an optional passphrase) and print the public key. */
    public static String generateKeyScript() {
        return ENSURE_SSH
            + "mkdir -p ~/.ssh && chmod 700 ~/.ssh\n"
            + "if [ -f " + DEFAULT_KEY + " ]; then echo '[ssh] key already exists: " + DEFAULT_KEY + "';\n"
            + "else ssh-keygen -t ed25519 -f " + DEFAULT_KEY + " -C \"termux@$(getprop ro.product.model 2>/dev/null | tr -d ' ')\" || exit 1; fi\n"
            + "echo; echo 'Public key (also available via \"Copy public key\"):'; cat " + DEFAULT_KEY + ".pub\n"
            + "echo; echo 'Press Enter to close.'; read -r _\n";
    }

    /** Append the local public key to the host's authorized_keys (password typed once, never stored). */
    public static String installKeyScript(SshHost h) {
        String pub = h.identityFile.isEmpty() ? DEFAULT_KEY + ".pub" : identityArg(h.identityFile + ".pub");
        return ENSURE_SSH
            + "[ -f " + pub + " ] || { echo '[ssh] public key not found, generate a key first'; read -r _; exit 1; }\n"
            + "ssh -p " + h.port + " " + shellQuote(h.user + "@" + h.host)
            + " 'umask 077; mkdir -p ~/.ssh && cat >> ~/.ssh/authorized_keys' < " + pub
            + " && echo '[ssh] key installed' || echo '[ssh] failed to install key'\n"
            + "echo 'Press Enter to close.'; read -r _\n";
    }
}
