package com.termux.app.ssh;

import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.assertEquals;

public class SshAttachmentUploadTest {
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
