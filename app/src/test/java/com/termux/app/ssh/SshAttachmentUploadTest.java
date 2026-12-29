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

    private static String runScript(String script, SshAttachmentUpload.Cancellation cancel, long stall,
                                    java.util.List<Integer> percents) throws Exception {
        return SshAttachmentUpload.run(new ProcessBuilder("bash", "-c", script), 100, percents::add, cancel, stall);
    }

    @Test(timeout = 15000) public void cancelStopsRunningTransfer() throws Exception {
        SshAttachmentUpload.Cancellation cancel = new SshAttachmentUpload.Cancellation();
        new Thread(() -> { try { Thread.sleep(500); } catch (InterruptedException e) { return; } cancel.cancel(); }).start();
        try {
            runScript("sleep 60 & wait", cancel, 60_000, new java.util.ArrayList<>());
            org.junit.Assert.fail("expected cancel");
        } catch (SshAttachmentUpload.CancelledException expected) {
            // ok
        }
    }

    @Test(timeout = 15000) public void silentTransferIsStopped() throws Exception {
        try {
            runScript("sleep 60 & wait", new SshAttachmentUpload.Cancellation(), 1000, new java.util.ArrayList<>());
            org.junit.Assert.fail("expected stall");
        } catch (SshAttachmentUpload.StalledException expected) {
            // ok
        }
    }

    @Test(timeout = 15000) public void failureCarriesDiagnostics() throws Exception {
        try {
            runScript("echo 'Permission denied (publickey)' >&2; exit 255", new SshAttachmentUpload.Cancellation(),
                60_000, new java.util.ArrayList<>());
            org.junit.Assert.fail("expected failure");
        } catch (IOException e) {
            assertEquals("Permission denied (publickey)", e.getMessage());
        }
    }

    @Test(timeout = 15000) public void successReturnsPathAndProgress() throws Exception {
        java.util.List<Integer> percents = new java.util.ArrayList<>();
        String path = runScript("printf '\\nTERMUX_ATTACHMENT_BYTES=50\\n\\nTERMUX_ATTACHMENT_PATH=/h/attachments/x\\n'",
            new SshAttachmentUpload.Cancellation(), 60_000, percents);
        assertEquals("/h/attachments/x", path);
        assertEquals(java.util.Collections.singletonList(50), percents);
    }

    @Test(timeout = 15000) public void secondUploadAfterCancelWorks() throws Exception {
        SshAttachmentUpload.Cancellation first = new SshAttachmentUpload.Cancellation();
        first.cancel();
        try {
            runScript("true", first, 60_000, new java.util.ArrayList<>());
            org.junit.Assert.fail();
        } catch (SshAttachmentUpload.CancelledException expected) { }
        assertEquals("/a/attachments/y", runScript("echo TERMUX_ATTACHMENT_PATH=/a/attachments/y",
            new SshAttachmentUpload.Cancellation(), 60_000, new java.util.ArrayList<>()));
    }
}
