package com.termux.app.ssh;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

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
        return loginCommand(inner);
    }

    static String loginCommand(String command) {
        return "exec \"${SHELL:-sh}\" -lc " + shellQuote(command);
    }

    static String connectionId(SshHost host) {
        String endpoint = host.user + "\n" + host.host + "\n" + host.port + "\n" + host.identityFile;
        return UUID.nameUUIDFromBytes(endpoint.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String sharedConnectionOptions(SshHost host) {
        return " -o ControlMaster=auto -o ControlPersist=60 -o ControlPath=\"$PREFIX/tmp/ssh-"
            + connectionId(host) + "\"";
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
        return connectScript(h, remoteAttachCommand(h.sessionName), true);
    }

    static String connectScript(SshHost h, String remoteCommand, boolean waitOnExit) {
        String target = shellQuote(h.user + "@" + h.host);
        return ENSURE_SSH
            + "remote=" + shellQuote(remoteCommand) + "\n"
            + "trap 'exit 130' INT\n"
            + "trap 'exit 143' TERM\n"
            + "fails=0; delay=2\n"
            + "while true; do\n"
            + "  start=$(date +%s)\n"
            + "  ssh -t " + sshOptions(h) + sharedConnectionOptions(h) + " " + target + " \"$remote\"\n"
            + "  rc=$?\n"
            + "  [ \"$rc\" -ne 255 ] && break\n"
            + "  if [ $(( $(date +%s) - start )) -ge 30 ]; then fails=0; delay=2; else fails=$((fails+1)); fi\n"
            + "  if [ \"$fails\" -ge 20 ]; then echo '[ssh] too many failed attempts, giving up'; break; fi\n"
            + "  echo \"[ssh] connection lost, reconnecting in ${delay}s (Ctrl+C to stop)...\"\n"
            + "  sleep \"$delay\"; [ \"$delay\" -lt 30 ] && delay=$((delay*2))\n"
            + "  [ \"$delay\" -gt 30 ] && delay=30\n"
            + "done\n"
            + (waitOnExit ? "echo \"[ssh] finished (exit $rc). Press Enter to close.\"; read -r _\n"
                : "exit \"$rc\"\n");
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

    /** scp/sftp use -P for the port; reuse the other ssh options. */
    static String scpOptions(SshHost h) {
        return sshOptions(h).replace(" -p " + h.port, " -P " + h.port);
    }

    /** ssh takes a bare IPv6 address, while scp requires brackets before the path separator. */
    static String sshTarget(SshHost host) {
        String address = host.host;
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.substring(1, address.length() - 1);
        }
        return host.user + "@" + address;
    }

    static String scpTargetPrefix(SshHost host) {
        String address = sshTarget(host).substring(host.user.length() + 1);
        if (address.indexOf(':') >= 0) address = "[" + address + "]";
        return host.user + "@" + address + ":";
    }

    /** SFTP mode treats destination paths as data, including spaces and shell metacharacters. */
    static String scpUploadCommand(SshHost host, boolean recursive) {
        return "scp -s " + (recursive ? "-r " : "") + scpOptions(host)
            + sharedConnectionOptions(host);
    }

    /** Local folder for downloads: shared Download/termux-ssh when storage is set up, else ~/downloads. */
    private static final String PICK_DOWNLOAD_DIR =
        "if [ ! -d ~/storage/downloads ]; then echo '[ssh] requesting storage permission (termux-setup-storage)...'; termux-setup-storage; sleep 4; fi\n"
        + "if [ -d ~/storage/downloads ] && [ -w ~/storage/downloads ]; then dest=~/storage/downloads/termux-ssh; else dest=~/downloads; fi\n"
        + "mkdir -p \"$dest\" || exit 1\n";

    private static final String PRESS_ENTER = "echo 'Press Enter to close.'; read -r _\n";

    /** Recursively copy a remote file/folder into the local download folder. */
    public static String downloadScript(SshHost h, String remotePath) {
        return ENSURE_SSH + PICK_DOWNLOAD_DIR
            + "src=" + shellQuote(h.user + "@" + h.host + ":" + remotePath) + "\n"
            + "echo \"[ssh] $src -> $dest\"\n"
            + "if scp -r " + scpOptions(h) + " \"$src\" \"$dest/\"; then echo \"[ssh] done, saved in $dest\"; else echo '[ssh] download failed'; fi\n"
            + PRESS_ENTER;
    }

    /** Upload a local file (already copied into Termux storage) to a remote folder, then delete the temp copy. */
    public static String uploadScript(SshHost h, String localPath, String remoteDir, boolean deleteAfter) {
        String dir = remoteDir.isEmpty() ? "." : remoteDir;
        if (!dir.endsWith("/")) dir = dir + "/";
        return ENSURE_SSH
            + "src=" + shellQuote(localPath) + "\n"
            + "dst=" + shellQuote(scpTargetPrefix(h) + dir) + "\n"
            + "echo \"[ssh] $src -> $dst\"\n"
            + "status=0\n"
            + scpUploadCommand(h, true) + " -- \"$src\" \"$dst\" || status=$?\n"
            + "if [ \"$status\" -eq 0 ]; then echo '[ssh] upload done'; "
            + "else echo \"[ssh] upload failed (exit $status)\" >&2; fi\n"
            + (deleteAfter ? "rm -rf \"$(dirname \"$src\")\"\n" : "")
            + PRESS_ENTER + "exit \"$status\"\n";
    }

    /** Interactive sftp shell starting in the local download folder (get/put/ls/cd...). */
    public static String sftpScript(SshHost h) {
        return ENSURE_SSH + PICK_DOWNLOAD_DIR
            + "cd \"$dest\" && echo \"[ssh] local dir: $dest  (get <file>, put <file>, help)\"\n"
            + "sftp " + scpOptions(h) + " " + shellQuote(h.user + "@" + h.host) + "\n"
            + PRESS_ENTER;
    }
}
