package com.termux.app.ssh;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SharedUploadPathsTest {
    @Test public void keepsDisplayNameWithoutAllowingTraversal() {
        assertEquals("ảnh #1.jpg", SharedUploadPaths.displayName("ảnh #1.jpg"));
        assertEquals("notes.txt", SharedUploadPaths.displayName("../notes.txt"));
        assertEquals("shared-file", SharedUploadPaths.displayName(".."));
        assertEquals("shared-file", SharedUploadPaths.displayName(null));
        assertEquals("a_b", SharedUploadPaths.displayName("a\nb"));
    }

    @Test public void splitsOnlyTheLastExtensionForCollisionSuffixes() {
        assertEquals("archive.tar (1).gz", SharedUploadPaths.numberedName("archive.tar.gz", 1));
        assertEquals(".profile (2)", SharedUploadPaths.numberedName(".profile", 2));
        assertEquals("readme.", SharedUploadPaths.numberedName("readme.", 0));
        assertEquals("readme. (3)", SharedUploadPaths.numberedName("readme.", 3));
        String longName = new String(new char[255]).replace('\0', 'x');
        assertTrue(SharedUploadPaths.numberedName(longName, 1).length() <= 255);
        String unicode = SharedUploadPaths.displayName(longName.replace("x", "ảnh") + ".jpg");
        assertTrue(unicode.endsWith(".jpg"));
        assertTrue(SharedUploadPaths.numberedName(unicode, 1).getBytes(StandardCharsets.UTF_8).length <= 255);
    }

    @Test public void defaultsAndQuotesRemoteDirectories() {
        assertEquals("~/Downloads", SharedUploadPaths.destination(" "));
        assertEquals("\"$HOME\"/'My Downloads'", SharedUploadPaths.directoryOperand("~/My Downloads"));
        assertEquals("'/tmp/$(date)'", SharedUploadPaths.directoryOperand("/tmp/$(date)"));
        assertEquals("'./-'", SharedUploadPaths.directoryOperand("-"));
        assertEquals("{ cd -P -- \"$HOME\"/'Downloads' 2>/dev/null || cd -P; }",
            SharedUploadPaths.browserDirectoryChange("~/Downloads", true));
        assertEquals("cd -P -- './projects/reports'",
            SharedUploadPaths.browserDirectoryChange("projects/reports", false));
        assertEquals("cd -P -- '/srv/files'", SharedUploadPaths.browserDirectoryChange("/srv/files", false));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsControlCharactersInDestination() {
        SharedUploadPaths.destination("/tmp/a\nb");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsAnAllControlCharacterDestination() {
        SharedUploadPaths.destination("\t");
    }
}
