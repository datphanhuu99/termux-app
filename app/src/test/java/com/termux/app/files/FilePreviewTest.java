package com.termux.app.files;

import org.junit.Test;

import static com.termux.app.files.FilePreview.Kind.IMAGE;
import static com.termux.app.files.FilePreview.Kind.NONE;
import static com.termux.app.files.FilePreview.Kind.TEXT;
import static org.junit.Assert.assertEquals;

public class FilePreviewTest {
    @Test public void detectsTextAndImages() {
        assertEquals(TEXT, FilePreview.kind("notes.MD", 10, false));
        assertEquals(TEXT, FilePreview.kind("Makefile", 10, true));
        assertEquals(TEXT, FilePreview.kind(".bashrc", 10, true));
        assertEquals(IMAGE, FilePreview.kind("a.JPG", 50_000_000, false));
        assertEquals(NONE, FilePreview.kind("app.apk", 10, false));
        assertEquals(NONE, FilePreview.kind("video.mp4", 10, false));
    }

    @Test public void respectsSizeLimits() {
        assertEquals(NONE, FilePreview.kind("big.log", FilePreview.MAX_TEXT_BYTES + 1, false));
        assertEquals(NONE, FilePreview.kind("a.png", FilePreview.MAX_REMOTE_IMAGE_BYTES + 1, true));
        assertEquals(IMAGE, FilePreview.kind("a.png", 1000, true));
    }
}
