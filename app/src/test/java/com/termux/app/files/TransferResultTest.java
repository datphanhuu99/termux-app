package com.termux.app.files;

import static org.junit.Assert.*;

import android.app.Application;
import android.os.Bundle;

import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;

/** TMX-108: the clipboard is emptied only when the transfer session exits 0. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class TransferResultTest {
    @After public void tearDown() { FileClipboard.clear(); }

    private FileClipboard.Clip clip() {
        FileClipboard.Clip c = new FileClipboard.Clip(new FileBackend(org.robolectric.RuntimeEnvironment.getApplication()), Arrays.asList("/a"), true);
        FileClipboard.set(c);
        return c;
    }

    private static Bundle result(int exit) {
        Bundle b = new Bundle();
        b.putInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_EXIT_CODE, exit);
        b.putInt(TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE_ERR, -1);
        return b;
    }

    @Test public void exitZeroClearsTheClip() {
        FileClipboard.Clip c = clip();
        assertTrue(TransferResult.onResult(c.id, result(0)));
        assertNull(FileClipboard.get());
    }

    @Test public void failureOrMissingResultKeepsTheClip() {
        FileClipboard.Clip c = clip();
        assertFalse(TransferResult.onResult(c.id, result(1)));
        assertFalse(TransferResult.onResult(c.id, null));
        assertSame(c, FileClipboard.get());
    }

    @Test public void aNewerClipIsNotClearedByAnOldTransfer() {
        FileClipboard.Clip old = clip();
        FileClipboard.Clip newer = clip();
        TransferResult.onResult(old.id, result(0));
        assertSame(newer, FileClipboard.get());
    }
}
