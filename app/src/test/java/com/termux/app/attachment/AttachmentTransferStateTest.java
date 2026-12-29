package com.termux.app.attachment;

import static org.junit.Assert.*;

import com.termux.app.ssh.SshAttachmentUpload;

import org.junit.Test;

public class AttachmentTransferStateTest {
    @Test public void secondAttachAfterSuccessIsAllowed() {
        AttachmentTransferState state = new AttachmentTransferState();
        assertTrue(state.beginPick());
        SshAttachmentUpload.Cancellation first = state.beginTransfer();
        assertNotNull(first);
        assertTrue(state.end(first));
        assertTrue(state.beginPick());
        assertNotNull(state.beginTransfer());
    }

    @Test public void pickerWithoutResultDoesNotBlockNextPick() {
        AttachmentTransferState state = new AttachmentTransferState();
        assertTrue(state.beginPick());
        assertTrue(state.beginPick());
    }

    @Test public void busyWhileTransferringButCancelFreesImmediately() {
        AttachmentTransferState state = new AttachmentTransferState();
        SshAttachmentUpload.Cancellation token = state.beginTransfer();
        assertFalse(state.beginPick());
        assertNull(state.beginTransfer());
        assertTrue(state.cancel());
        assertTrue(token.isCancelled());
        assertTrue(state.beginPick());
        assertFalse(state.cancel());
    }

    @Test public void staleResultAfterCancelIsIgnoredAndDoesNotFreeNewTransfer() {
        AttachmentTransferState state = new AttachmentTransferState();
        SshAttachmentUpload.Cancellation old = state.beginTransfer();
        state.cancel();
        SshAttachmentUpload.Cancellation fresh = state.beginTransfer();
        assertFalse(state.end(old));
        assertTrue(state.isTransferring());
        assertTrue(state.end(fresh));
        assertFalse(state.isTransferring());
    }

    @Test public void errorOrLostSessionEndsTransfer() {
        AttachmentTransferState state = new AttachmentTransferState();
        SshAttachmentUpload.Cancellation token = state.beginTransfer();
        assertTrue(state.end(token));
        assertTrue(state.beginPick());
    }
}
