package com.termux.app.ssh;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** Pure helpers describing an OpenSSH public key line ("ssh-ed25519 AAAA... comment"). */
public final class SshKeyInfo {

    private SshKeyInfo() {}

    /** OpenSSH-style fingerprint "SHA256:..." of a public key line, or null when it is malformed. */
    public static String fingerprint(String publicKeyLine) {
        if (publicKeyLine == null) return null;
        String[] parts = publicKeyLine.trim().split("\\s+");
        if (parts.length < 2) return null;
        try {
            byte[] blob = Base64.getDecoder().decode(parts[1].getBytes(StandardCharsets.US_ASCII));
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(blob);
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception e) {
            return null;
        }
    }
}
