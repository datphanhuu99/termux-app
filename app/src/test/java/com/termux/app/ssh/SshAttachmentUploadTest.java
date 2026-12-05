package com.termux.app.ssh;

import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.assertEquals;

public class SshAttachmentUploadTest {
    @Test
    public void uploadUsesAbsoluteRemoteDirectoryAndPreservesSpaces() throws Exception {
        SshHost host = new SshHost("", "dat", "[2001:db8::1]", 2222, "", "");
        String setup = "timeout() { shift 3; \"$@\"; }\n"
            + "ssh() { [[ \"$*\" == *'dat@2001:db8::1'* ]] || return 99; "
            + "case \"${!#}\" in *'pwd -P'*) printf '%s\\n' \"/remote/my home/attachments\";; "
            + "*'mv '*) echo 'TERMUX_ATTACHMENT_PATH=/remote/my home/attachments/id-file';; esac; }\n"
            + "scp() { [[ \"$1\" == -s && \"${@: -2:1}\" == \"/local/my file\" "
            + "&& \"${!#}\" == 'dat@[2001:db8::1]:/remote/my home/attachments/.id-file.part' ]]; }\n";
        Process process = new ProcessBuilder("bash", "-c",
            setup + SshAttachmentUpload.uploadScript(host, "/local/my file", "id-file"))
            .redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output;
        try (java.util.Scanner scanner = new java.util.Scanner(process.getInputStream(), "UTF-8")) {
            output = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
        }
        assertEquals(output, 0, process.waitFor());
        assertEquals("TERMUX_ATTACHMENT_PATH=/remote/my home/attachments/id-file", output.trim());
    }

    @Test public void acceptsAnAbsoluteHomePathWithSpaces() throws Exception {
        assertEquals("/home/my user/attachments/photo.png", SshAttachmentUpload.validatePath(
            "/home/my user/attachments/photo.png", "photo.png"));
    }

    @Test(expected = IOException.class)
    public void rejectsAnUnexpectedFilename() throws Exception {
        SshAttachmentUpload.validatePath("/home/me/attachments/other.png", "photo.png");
    }

    @Test public void calculatesUploadProgressFromRemoteFileSize() {
        assertEquals(25, SshAttachmentUpload.uploadPercent("250", 1000));
        assertEquals(100, SshAttachmentUpload.uploadPercent("1000", 1000));
        assertEquals(-1, SshAttachmentUpload.uploadPercent("invalid", 1000));
        assertEquals(-1, SshAttachmentUpload.uploadPercent("0", 0));
    }
}
