package com.termux.app.terminal;

import android.app.Application;
import android.content.Intent;

import com.termux.R;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class ScpTransferTest {
    private static final String ID = "scp-test";
    private final ScpTransfer transfer = new ScpTransfer();
    private final TerminalSession session = new TerminalSession(
        null, null, null, null, 100, new TermuxTerminalSessionClientBase());
    private TerminalEmulator emulator;

    @After
    public void clearStatus() {
        TerminalStatus.clear(ID);
    }

    @Test
    public void uploadDoneClearsStatus() {
        start(80, true);
        output("[files] upload done\r\n");
        assertNull(status());
    }

    @Test
    public void uploadFailureShowsDismissibleError() {
        start(80, true);
        output("[files] upload failed (exit 1)\r\n");
        assertError(R.string.terminal_status_upload_failed, true);
    }

    @Test
    public void downloadFailureShowsPendingError() {
        start(80, false);
        output("[files] download failed (exit 1)\r\n");
        assertError(R.string.download_failed, false);
    }

    @Test
    public void scpMeterUpdatesProgressOnCarriageReturn() {
        start(80, true);
        assertProgress(-1);
        output("archive.tar    37%  60MB  2.1MB/s  00:30 ETA");
        assertProgress(37);
        output("\rarchive.tar    85%  80MB  2.1MB/s  00:05 ETA");
        assertProgress(85);
    }

    @Test
    public void wrappedUploadDoneClearsStatusEvenWhenItStartsInScrollback() {
        start(4, true);
        output("[files] upload done\r\nuser@example:~/files $ ");
        assertTrue(emulator.getScreen().getActiveTranscriptRows() > 0);
        assertNull(status());
    }

    @Test
    public void separateLinesDoNotFormAnUploadDoneMarker() {
        start(8, true);
        output("[files] \r\nupload done\r\n");
        assertProgress(-1);
    }

    @Test
    public void wrappedUploadFailureShowsError() {
        start(4, true);
        output("[files] upload failed (exit 1)\r\n");
        assertError(R.string.terminal_status_upload_failed, true);
    }

    @Test
    public void wrappedMeterUsesTheFullProgressLine() {
        start(4, true);
        output("archive.tar    37%  60MB  2.1MB/s  00:30 ETA");
        assertProgress(37);
    }

    private void start(int columns, boolean upload) {
        emulator = new TerminalEmulator(session, columns, 5, 8, 16, 100, null);
        ReflectionHelpers.setField(session, "mEmulator", emulator);
        Intent intent = new Intent().putExtra(ScpTransfer.EXTRA_ID, ID)
            .putExtra(ScpTransfer.EXTRA_DETAIL, "archive.tar")
            .putExtra(ScpTransfer.EXTRA_UPLOAD, upload);
        transfer.start(RuntimeEnvironment.getApplication(), intent, session);
    }

    private void output(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        transfer.onTextChanged(session);
    }

    private TerminalStatus status() {
        return TerminalStatus.STATUSES.getValue().get(ID);
    }

    private void assertProgress(int percent) {
        TerminalStatus status = status();
        assertNotNull(status);
        assertEquals(R.string.terminal_status_uploading, status.title);
        assertEquals(percent, status.percent);
        assertFalse(status.error);
    }

    private void assertError(int title, boolean dismissible) {
        TerminalStatus status = status();
        assertNotNull(status);
        assertEquals(title, status.title);
        assertEquals(-1, status.percent);
        assertTrue(status.error);
        assertEquals(dismissible, status.dismissible);
    }
}
