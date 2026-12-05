package com.termux.app.files;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class DownloadPathsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void insertsSuffixBeforeExtensionExceptForDirectoriesAndDotfiles() {
        assertEquals("photo (2).jpg", DownloadPaths.numberedName("photo.jpg", false, 2));
        assertEquals("folder.zip (1)", DownloadPaths.numberedName("folder.zip", true, 1));
        assertEquals(".env (1)", DownloadPaths.numberedName(".env", false, 1));
    }

    @Test public void leavesRoomForSuffixInAnExistingMaximumLengthName() {
        String name = String.join("", java.util.Collections.nCopies(83, "ả")) + "ab.jpg";
        String numbered = DownloadPaths.numberedName(name, false, 5);
        assertTrue(numbered.endsWith(" (5).jpg"));
        assertTrue(numbered.getBytes(StandardCharsets.UTF_8).length <= 255);
        assertTrue(name.startsWith(numbered.substring(0, numbered.indexOf(" (5)"))));
    }

    @Test public void publishesFileWithoutReplacingExistingNames() throws Exception {
        File dest = temp.newFolder();
        File staging = temp.newFolder();
        File existing = new File(dest, "photo.jpg");
        Files.write(existing.toPath(), new byte[]{1});
        Files.createSymbolicLink(new File(dest, "photo (1).jpg").toPath(), new File(dest, "missing").toPath());
        File incoming = new File(staging, "photo.jpg");
        Files.write(incoming.toPath(), new byte[]{2});
        File saved = DownloadPaths.publish(incoming, dest);
        assertEquals("photo (2).jpg", saved.getName());
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(existing.toPath()));
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(saved.toPath()));
    }

    @Test public void publishesDirectoryWithoutMergingContents() throws Exception {
        File dest = temp.newFolder();
        assertTrue(new File(dest, "folder").mkdir());
        File incoming = new File(temp.newFolder(), "folder");
        assertTrue(incoming.mkdir());
        assertTrue(new File(incoming, "child").createNewFile());
        assertTrue(new File(DownloadPaths.publish(incoming, dest), "child").isFile());
        assertEquals(0, new File(dest, "folder").list().length);
    }

    @Test public void recognizesSharedPathsThroughAliasesAndSdCards() throws Exception {
        File root = temp.newFolder();
        File storage = new File(root, "storage");
        File shared = new File(storage, "emulated/0");
        assertTrue(shared.mkdirs());
        File alias = new File(root, "shared");
        Files.createSymbolicLink(alias.toPath(), shared.toPath());
        assertTrue(DownloadPaths.isShared(new File(alias, "Download"), storage, shared));
        assertTrue(DownloadPaths.isShared(new File(storage, "ABCD/Download"), storage, shared));
        assertFalse(DownloadPaths.isShared(new File(root, "storage-private"), storage, shared));
    }

    @Test public void recognizesSharedPathBeforeFilesystemPermissionIsGranted() throws Exception {
        File storage = temp.newFolder();
        File download = new File(storage, "emulated/0/Download") {
            @Override public String getCanonicalPath() throws IOException {
                throw new IOException("Permission denied");
            }
        };
        assertTrue(DownloadPaths.isShared(download, storage, new File(storage, "emulated/0")));
    }
}
