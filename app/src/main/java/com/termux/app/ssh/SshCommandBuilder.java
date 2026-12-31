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

    public static String sharedConnectionOptions(SshHost host) {
        return " -o ControlMaster=auto -o ControlPersist=60 -o ControlPath=\"$PREFIX/tmp/ssh-"
            + connectionId(host) + "\"";
    }

    /**
     * Keepalive 30s x 3: ssh cannot change the interval of a running connection by screen state, so
     * use one interval that keeps NAT mappings alive while waking the radio half as often as 15s.
     * The connect loop reconnects on exit 255 when a dead link is detected.
     */
    public static String sshOptions(SshHost h) {
        StringBuilder sb = new StringBuilder();
        sb.append("-o ServerAliveInterval=30 -o ServerAliveCountMax=3 -o ConnectTimeout=10");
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

    /** TMX-104: state shared with {@link SshIdleController} (pause marker, script pid, wake FIFO). */
    static final String IDLE_STATE =
        "sdir=\"$PREFIX/tmp/" + SshIdleController.STATE_DIR_NAME + "\"; mkdir -p \"$sdir\"\n"
        + "pidf=\"$sdir/$$" + SshIdleController.PID_SUFFIX + "\"; wake=\"$sdir/$$" + SshIdleController.WAKE_SUFFIX + "\"\n"
        + "rm -f \"$wake\"; mkfifo \"$wake\" 2>/dev/null\n"
        + "echo $$ > \"$pidf\"\n"
        + "trap 'rm -f \"$wake\" \"$pidf\"' EXIT\n";

    /** While the app is in the background, block on the FIFO (no polling) until it is visible again. */
    static final String IDLE_WAIT =
        "  if [ -e \"$sdir/paused\" ]; then\n"
        + "    echo '[ssh] app in background: disconnected, reconnects when you return'\n"
        + "    if [ -p \"$wake\" ]; then read -r _ < \"$wake\"; else sleep 30; fi\n"
        + "    fails=0; delay=2; continue\n"
        + "  fi\n";

    static final String ENSURE_SSH =
        "command -v ssh >/dev/null 2>&1 || { echo '[ssh] openssh not installed, installing...'; pkg install -y openssh || exit 1; }\n";

    /**
     * Connect and attach the remote session. Reconnects automatically while ssh exits with 255
     * (connection error / network drop). Gives up after 20 quick consecutive failures
     * (e.g. wrong host or key not authorised).
     */
    public static String connectScript(SshHost h) {
        return connectScript(h, remoteAttachCommand(h.sessionName), true);
    }

    /** Session name if {@code script} is {@link #connectScript(SshHost)} of {@code h} with another session. */
    static String connectedSession(SshHost h, String script) {
        if (script == null) return null;
        String mark = "@@T123_SESSION@@";
        String[] parts = connectScript(h.withSession(mark)).split(java.util.regex.Pattern.quote(mark), -1);
        if (parts.length < 2) return null;
        StringBuilder re = new StringBuilder(java.util.regex.Pattern.quote(parts[0])).append("([A-Za-z0-9._][A-Za-z0-9._\\-]*)");
        for (int i = 1; i < parts.length; i++) {
            if (i > 1) re.append("\\1");
            re.append(java.util.regex.Pattern.quote(parts[i]));
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(re.toString(), java.util.regex.Pattern.DOTALL).matcher(script);
        return m.matches() ? m.group(1) : null;
    }

    static String connectScript(SshHost h, String remoteCommand, boolean waitOnExit) {
        String target = shellQuote(sshTarget(h));
        return ENSURE_SSH
            + "remote=" + shellQuote(remoteCommand) + "\n"
            + IDLE_STATE
            + "trap 'exit 130' INT\n"
            + "trap 'exit 143' TERM\n"
            + "fails=0; delay=2\n"
            + "while true; do\n"
            + IDLE_WAIT
            + "  start=$(date +%s)\n"
            + "  ssh -t " + sshOptions(h) + sharedConnectionOptions(h) + " " + target + " \"$remote\"\n"
            + "  rc=$?\n"
            // 143 while paused = the app closed an idle connection: wait for the app instead of exiting.
            + "  [ \"$rc\" -eq 143 ] && [ -e \"$sdir/paused\" ] && continue\n"
            + "  [ \"$rc\" -ne 255 ] && break\n"
            + "  [ -e \"$sdir/paused\" ] && continue\n"
            + "  if [ $(( $(date +%s) - start )) -ge 30 ]; then fails=0; delay=2; else fails=$((fails+1)); fi\n"
            + "  if [ \"$fails\" -ge 20 ]; then echo '[ssh] too many failed attempts, giving up'; break; fi\n"
            + "  echo \"[ssh] connection lost, reconnecting in ${delay}s (Ctrl+C to stop)...\"\n"
            + "  sleep \"$delay\"; [ \"$delay\" -lt 30 ] && delay=$((delay*2))\n"
            + "  [ \"$delay\" -gt 30 ] && delay=30\n"
            + "done\n"
            + (waitOnExit ? "echo \"[ssh] finished (exit $rc). Press Enter to close.\"; read -r _\n"
                : "exit \"$rc\"\n");
    }

    /** Generate an ed25519 key if missing (empty passphrase: keeps one-tap setup simple, the key never leaves the app sandbox) and print the public key. */
    public static String generateKeyScript() {
        return ENSURE_SSH
            + "mkdir -p ~/.ssh && chmod 700 ~/.ssh\n"
            + "if [ -f " + DEFAULT_KEY + " ]; then echo '[ssh] key already exists: " + DEFAULT_KEY + "';\n"
            + "else ssh-keygen -t ed25519 -N \"\" -f " + DEFAULT_KEY + " -C \"dterm@$(getprop ro.product.model 2>/dev/null | tr -d ' ')\" || exit 1; fi\n"
            + "echo; echo 'Public key (also available via \"Copy public key\"):'; cat " + DEFAULT_KEY + ".pub\n"
            + "echo; echo 'Press Enter to close.'; read -r _\n";
    }

    /** Append the local public key to the host's authorized_keys (password typed once, never stored). */
    public static String installKeyScript(SshHost h) {
        String pub = h.identityFile.isEmpty() ? DEFAULT_KEY + ".pub" : identityArg(h.identityFile + ".pub");
        return ENSURE_SSH
            + "[ -f " + pub + " ] || { echo '[ssh] public key not found, generate a key first'; read -r _; exit 1; }\n"
            + "ssh -p " + h.port + " " + shellQuote(sshTarget(h))
            + " 'umask 077; mkdir -p ~/.ssh && cat >> ~/.ssh/authorized_keys' < " + pub
            + " && echo '[ssh] key installed' || echo '[ssh] failed to install key'\n"
            + "echo 'Press Enter to close.'; read -r _\n";
    }

    /**
     * Key auth setup for one host: create the default key when missing (no passphrase, to keep setup to one
     * password prompt), install the public key (password typed once), then verify with a key-only login.
     */
    public static String setupKeyScript(SshHost h) {
        boolean own = h.identityFile.isEmpty() || h.identityFile.equals(DEFAULT_KEY);
        String priv = own ? DEFAULT_KEY : identityArg(h.identityFile);
        String keygen = own
            ? "if [ ! -f " + priv + " ]; then ssh-keygen -t ed25519 -N \"\" -f " + priv
                + " -C \"dterm@$(getprop ro.product.model 2>/dev/null | tr -d ' ')\" || exit 1; fi\n"
            : "";
        String target = shellQuote(sshTarget(h));
        return ENSURE_SSH
            + "mkdir -p ~/.ssh && chmod 700 ~/.ssh\n"
            + keygen
            + "[ -f " + priv + ".pub ] || { echo '[ssh] Không tìm thấy khoá công khai'; read -r _; exit 1; }\n"
            + "echo '[ssh] Nhập mật khẩu máy chủ một lần để cài khoá...'\n"
            + "if ssh -p " + h.port + " " + target
            + " 'umask 077; mkdir -p ~/.ssh && cat >> ~/.ssh/authorized_keys' < " + priv + ".pub"
            + " && ssh -o BatchMode=yes -o PreferredAuthentications=publickey " + sshOptions(h) + " " + target + " true;\n"
            + "then echo '[ssh] Thành công: đã cài khoá SSH, lần sau không cần mật khẩu.'; ok=0\n"
            + "else echo '[ssh] Thất bại: không cài được khoá SSH.'; ok=1; fi\n"
            + "echo 'Nhấn Enter để đóng.'; read -r _; exit \"$ok\"\n";
    }

    /** scp/sftp use -P for the port; reuse the other ssh options. */
    static String scpOptions(SshHost h) {
        return sshOptions(h).replace(" -p " + h.port, " -P " + h.port);
    }

    /** ssh takes a bare IPv6 address, while scp requires brackets before the path separator. */
    public static String sshTarget(SshHost host) {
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

    /** Stage with SFTP and publish on the remote filesystem without replacing an existing path. */
    static String sharedUploadScript(SshHost host, String source, String name, String destination) {
        String ssh = "ssh -T -o BatchMode=yes -o StrictHostKeyChecking=yes "
            + sshOptions(host) + sharedConnectionOptions(host) + " "
            + shellQuote(sshTarget(host)) + " ";
        String folder = SharedUploadPaths.directoryOperand(destination);
        String prepare = "set -e; umask 077; unset CDPATH; mkdir -p -- " + folder + "; cd -P -- " + folder
            + "; mktemp -d \"${PWD%/}/.termux-share.XXXXXXXX\"";
        String scp = scpUploadCommand(host, false)
            + " -o BatchMode=yes -o StrictHostKeyChecking=yes -- " + shellQuote(source)
            + " " + shellQuote(scpTargetPrefix(host)) + "\"$stage/file\"";
        String cleanup = "remote 10 " + shellQuote("rm -f -- \"$stage/file\"; rmdir -- \"$stage\"")
            + " >/dev/null 2>&1 || true";
        return "set -e\n"
            + "command -v scp >/dev/null || { echo 'Install OpenSSH in DTerm (pkg install openssh)' >&2; exit 1; }\n"
            + "stage=$(timeout -k 2 25 " + ssh + shellQuote(prepare) + ")\n"
            + "case \"$stage\" in /*/.termux-share.*|/.termux-share.*) ;; *) echo 'Invalid remote staging path' >&2; exit 1;; esac\n"
            + "case \"$stage\" in *[[:cntrl:]]*) echo 'Invalid remote staging path' >&2; exit 1;; esac\n"
            + "dir=${stage%/*}; dir=${dir:-/}\n"
            + "remote() { local limit=$1; shift; timeout -k 2 \"$limit\" " + ssh + "\"stage='$(printf '%s' \"$stage\" | sed \"s/'/'\\\\\\\\''/g\")'; "
            + "dir='$(printf '%s' \"$dir\" | sed \"s/'/'\\\\\\\\''/g\")'; $1\"; }\n"
            + "trap " + shellQuote(cleanup) + " EXIT\n"
            + "trap 'kill \"$upload\" \"$monitor\" 2>/dev/null || true; exit 143' TERM\n"
            + scp + " &\nupload=$!\n"
            + "(while sleep 1 && kill -0 \"$upload\" 2>/dev/null; do\n"
            + "  bytes=$(remote 3 'stat -c %s -- \"$stage/file\"' 2>/dev/null) || continue\n"
            + "  printf '\\nTERMUX_ATTACHMENT_BYTES=%s\\n' \"$bytes\"\n"
            + "done) &\nmonitor=$!\n"
            + "status=0; wait \"$upload\" || status=$?\n"
            + "kill \"$monitor\" 2>/dev/null || true\n"
            + "[ \"$status\" -eq 0 ] || exit \"$status\"\n"
            + "remote 25 " + shellQuote(SharedUploadPaths.publishScript(name)) + "\n";
    }

    private static final String PRESS_ENTER = "echo 'Press Enter to close.'; read -r _\n";

    /** Copy a remote file/folder using the destination prepared by the download flow. */
    public static String downloadScript(SshHost host, String remotePath, String stagingDirectory) {
        // SFTP-mode scp also interprets globs after the shell has removed its quoting.
        String literal = remotePath.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")
            .replace("[", "\\[").replace("]", "\\]");
        return "src=" + shellQuote(scpTargetPrefix(host) + literal) + "\n"
            + "if scp -r -s " + scpOptions(host) + sharedConnectionOptions(host)
            + " -- \"$src\" " + shellQuote(stagingDirectory + "/") + "; then :; else\n"
            + "  status=$?; echo \"[files] download failed (exit $status)\" >&2\n"
            + "  echo 'Press Enter to close.'; read -r _ || true\n"
            + "  exit \"$status\"\nfi\n";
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
            // Delete only the staged file, then its folder if that is now empty.
            + (deleteAfter ? "rm -f -- \"$src\"; rmdir -- \"$(dirname -- \"$src\")\" 2>/dev/null || true\n" : "")
            + PRESS_ENTER + "exit \"$status\"\n";
    }

    /** Interactive sftp shell starting in the local download folder (get/put/ls/cd...). */
    public static String sftpScript(SshHost h, String directory) {
        String prefix = scpTargetPrefix(h);
        String target = prefix.substring(0, prefix.length() - 1);
        return ENSURE_SSH + "dest=" + shellQuote(directory) + "\n"
            + "cd -- \"$dest\" || exit 1\n"
            + "echo \"[ssh] local dir: $dest  (get <file>, put <file>, help)\"\n"
            + "sftp " + scpOptions(h) + " " + shellQuote(target) + "\n"
            + PRESS_ENTER;
    }
}
