package com.termux.app.ssh;

import com.termux.app.files.ConflictPlan;
import com.termux.app.files.FileCommands;

import java.util.List;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/**
 * TMX-108: copy/move items between two machines through this phone (a null host = this device).
 * Each machine keeps its own port/key; remote files are staged in the cache dir, so the two hosts
 * need no key for each other. A move deletes the source only after the target has the same entry
 * count and byte total; on any failure the source stays.
 */
public final class TransferScript {
    private TransferScript() {}

    public static String build(SshHost src, SshHost dst, List<ConflictPlan.Item> items, String destDir, boolean move) {
        StringBuilder sb = new StringBuilder("failed=0\n")
            .append("st=\"${TMPDIR:-/tmp}/dterm-xfer.$$\"; mkdir -p \"$st\"; trap 'rm -rf \"$st\"' EXIT\n")
            .append(runner("srun", src)).append(runner("drun", dst));
        String dir = destDir.isEmpty() ? "." : destDir;
        for (int i = 0; i < items.size(); i++) {
            appendItem(sb, src, dst, items.get(i), i, items.size(), dir, move);
        }
        return sb.append("if [ \"$failed\" = 0 ]; then echo '[files] done'; else echo '[files] finished with errors' >&2; fi\n")
            .append("echo 'Press Enter to close.'; read -r _\nexit \"$failed\"\n").toString();
    }

    private static String runner(String name, SshHost host) {
        if (host == null) return name + "() { sh -c \"$1\"; }\n";
        return name + "() { ssh -T -o BatchMode=yes " + SshCommandBuilder.sshOptions(host)
            + SshCommandBuilder.sharedConnectionOptions(host) + " "
            + shellQuote(SshCommandBuilder.sshTarget(host)) + " \"$1\"; }\n";
    }

    private static void appendItem(StringBuilder sb, SshHost src, SshHost dst, ConflictPlan.Item item,
                                   int index, int total, String dir, boolean move) {
        String trimmed = item.source.length() > 1 && item.source.endsWith("/")
            ? item.source.substring(0, item.source.length() - 1) : item.source;
        String base = trimmed.substring(trimmed.lastIndexOf('/') + 1);
        String target = FileCommands.child(dir, item.name);
        String stage = "\"$st/" + index + "\"";
        sb.append("echo '[files] ").append(index + 1).append('/').append(total).append(" ")
            .append(item.name.replace("'", "")).append("'\nok=1\n");
        if (item.replace) sb.append("drun ").append(shellQuote("rm -rf -- " + shellQuote(target))).append(" || ok=0\n");
        String local = shellQuote(item.source);
        if (src != null) {
            local = stage + "/" + shellQuote(base);
            sb.append("[ \"$ok\" = 1 ] && { mkdir -p ").append(stage).append(" && scp -r -s ")
                .append(SshCommandBuilder.scpOptions(src)).append(SshCommandBuilder.sharedConnectionOptions(src))
                .append(" -- ").append(shellQuote(SshCommandBuilder.scpTargetPrefix(src) + literal(item.source)))
                .append(' ').append(stage).append("/; } || ok=0\n");
        }
        if (dst != null) {
            sb.append("[ \"$ok\" = 1 ] && scp -r -s ").append(SshCommandBuilder.scpOptions(dst))
                .append(SshCommandBuilder.sharedConnectionOptions(dst)).append(" -- ").append(local).append(' ')
                .append(shellQuote(SshCommandBuilder.scpTargetPrefix(dst) + target)).append(" || ok=0\n");
        } else {
            sb.append("[ \"$ok\" = 1 ] && [ ! -e ").append(shellQuote(target)).append(" ] && mv -- ")
                .append(local).append(' ').append(shellQuote(target)).append(" || ok=0\n");
        }
        sb.append("if [ \"$ok\" = 1 ]; then\n")
            .append("  a=$(srun ").append(shellQuote(stat(item.source))).append(")\n")
            .append("  b=$(drun ").append(shellQuote(stat(target))).append(")\n")
            .append("  if [ -z \"$a\" ] || [ \"$a\" != \"$b\" ]; then echo \"[files] verify failed: source [$a] target [$b]\" >&2; ok=0; fi\n")
            .append("fi\n")
            .append("if [ \"$ok\" = 1 ]; then\n  :\n");
        if (move) {
            sb.append("  srun ").append(shellQuote("rm -rf -- " + shellQuote(item.source)))
                .append(" || { echo '[files] copied but could not remove source' >&2; failed=1; }\n");
        }
        sb.append("else\n  echo '[files] failed, source kept: ").append(item.name.replace("'", ""))
            .append("' >&2; failed=1\nfi\nrm -rf ").append(stage).append('\n');
    }

    /** Entry count and total file bytes, so a short copy is caught before the source is removed. */
    static String stat(String path) {
        return "p=" + shellQuote(path) + "; [ -e \"$p\" ] || exit 3; "
            + "find \"$p\" -printf '%y %s\\n' | awk '{n++; if ($1==\"f\") s+=$2} END{print n+0, s+0}'";
    }

    /** SFTP-mode scp also interprets globs after the shell has removed its quoting. */
    private static String literal(String path) {
        return path.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")
            .replace("[", "\\[").replace("]", "\\]");
    }
}
