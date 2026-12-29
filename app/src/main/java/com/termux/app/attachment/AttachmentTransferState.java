package com.termux.app.attachment;

import com.termux.app.ssh.SshAttachmentUpload;

/**
 * Picker/transfer state of one attachment flow. A pending picker never blocks a new pick (the
 * result may never arrive); only a live transfer does, and it can always be cancelled.
 */
final class AttachmentTransferState {
    private boolean picking;
    private SshAttachmentUpload.Cancellation current;

    /** @return false while a transfer is running. */
    synchronized boolean beginPick() {
        if (current != null) return false;
        picking = true;
        return true;
    }

    synchronized boolean isPicking() { return picking; }

    synchronized void endPick() { picking = false; }

    /** @return the token for the new transfer, or null if one is already running. */
    synchronized SshAttachmentUpload.Cancellation beginTransfer() {
        if (current != null) return null;
        picking = false;
        current = new SshAttachmentUpload.Cancellation();
        return current;
    }

    synchronized boolean isTransferring() { return current != null; }

    /** Stops the running transfer and frees the state immediately. @return false if none was running. */
    synchronized boolean cancel() {
        if (current == null) return false;
        current.cancel();
        current = null;
        return true;
    }

    /** Called when a transfer ends by itself. @return false if it was cancelled meanwhile (stale result). */
    synchronized boolean end(SshAttachmentUpload.Cancellation token) {
        if (current != token) return false;
        current = null;
        return true;
    }
}
