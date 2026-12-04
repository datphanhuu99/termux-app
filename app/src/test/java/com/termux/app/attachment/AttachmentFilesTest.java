package com.termux.app.attachment;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AttachmentFilesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void resolvesHomeAndAbsoluteFolders() {
        File home = folder.getRoot();
        assertEquals(new File(home, "attachments"), AttachmentFiles.directory("", home));
        assertEquals(new File(home, "My files"), AttachmentFiles.directory("~/My files", home));
        assertEquals(new File("/somewhere"), AttachmentFiles.directory("/somewhere", home));
    }

    @Test public void rejectsPathsThatCouldSendTerminalControls() {
        try {
            AttachmentFiles.directory("~/dir\rcommand", folder.getRoot());
            fail("Expected invalid directory");
        } catch (IllegalArgumentException expected) {
            assertEquals("'/my files/a.png'", AttachmentFiles.promptText("/my files/a.png"));
        }
    }

    @Test public void confinesProviderNamesAndReservesUniqueFiles() throws Exception {
        File dir = folder.getRoot();
        String name = AttachmentFiles.safeName("../../screen shot\n.png");
        assertEquals("screen_shot_.png", name);
        File first = AttachmentFiles.reserve(dir, name);
        File second = AttachmentFiles.reserve(dir, name);
        assertEquals(new File(dir, name), first);
        assertEquals(new File(dir, "screen_shot_-2.png"), second);
        assertTrue(first.isFile());
        assertTrue(second.isFile());
    }
}
