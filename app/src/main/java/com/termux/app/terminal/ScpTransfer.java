package com.termux.app.terminal;

import android.content.Context;
import android.content.Intent;

import com.termux.R;
import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.util.HashMap;
import java.util.Map;

/** Tracks only the interactive scp sessions launched by the file browser, on the main thread. */
public final class ScpTransfer {
    public static final String EXTRA_ID = "com.dterm.app.scp_transfer.id";
    public static final String EXTRA_DETAIL = "com.dterm.app.scp_transfer.detail";
    public static final String EXTRA_UPLOAD = "com.dterm.app.scp_transfer.upload";

    private final Map<TerminalSession, Transfer> sessions = new HashMap<>();

    public void start(Context context, Intent intent, TerminalSession session) {
        String id = intent.getStringExtra(EXTRA_ID);
        if (id == null) return;
        Transfer transfer = new Transfer(context, id, intent.getStringExtra(EXTRA_DETAIL),
            intent.getBooleanExtra(EXTRA_UPLOAD, false));
        if (session == null) {
            transfer.fail();
            return;
        }
        sessions.put(session, transfer);
        transfer.update(-1);
    }

    public void onTextChanged(TerminalSession session) {
        Transfer transfer = sessions.get(session);
        if (transfer == null) return;
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null) return;
        // Read five logical lines around the cursor, including soft wraps in scrollback.
        // scp redraws its meter in place with a carriage return.
        TerminalBuffer screen = emulator.getScreen();
        int cursor = emulator.getCursorRow();
        int firstRow = cursor;
        int oldestRow = -screen.getActiveTranscriptRows();
        int precedingLines = 0;
        while (firstRow > oldestRow) {
            if (!screen.getLineWrap(firstRow - 1) && ++precedingLines == 5) break;
            firstRow--;
        }
        String text = screen.getSelectedText(0, firstRow, emulator.mColumns - 1, cursor, true);
        String failure = transfer.upload ? "[files] upload failed (exit " : "[files] download failed (exit ";
        if (text.startsWith(failure) || text.contains("\n" + failure)) {
            sessions.remove(session);
            transfer.reportScpFailure();
        } else if (transfer.upload && (text.startsWith("[files] upload done\n")
            || text.contains("\n[files] upload done\n"))) {
            sessions.remove(session);
            TerminalStatus.clear(transfer.id);
        } else {
            int percent = ScpProgress.readPercent(text);
            if (percent >= 0 && percent != transfer.percent) transfer.update(percent);
        }
    }

    public void onFinished(TerminalSession session) {
        onFinished(session, session.getExitStatus() != 0);
    }

    public void onFinished(TerminalSession session, boolean failed) {
        Transfer transfer = sessions.remove(session);
        // DownloadTransfer owns the final status because publishing to storage can still fail.
        if (transfer == null || !transfer.upload) return;
        if (failed) transfer.fail();
        else TerminalStatus.clear(transfer.id);
    }

    private static final class Transfer {
        final String id;
        final String detail;
        final String failureDetail;
        final String downloadPendingDetail;
        final boolean upload;
        int percent;

        Transfer(Context context, String id, String target, boolean upload) {
            this.id = id;
            this.upload = upload;
            detail = context.getString(R.string.terminal_status_scp_detail, target);
            failureDetail = context.getString(R.string.terminal_status_scp_failed, target);
            downloadPendingDetail = upload ? null
                : context.getString(R.string.terminal_status_download_pending_error, target);
        }

        void update(int percent) {
            this.percent = percent;
            TerminalStatus.progress(id, upload ? R.string.terminal_status_uploading
                : R.string.terminal_status_downloading, percent, detail);
        }

        void reportScpFailure() {
            if (upload) fail();
            else TerminalStatus.pendingError(id, R.string.download_failed, downloadPendingDetail);
        }

        void fail() {
            TerminalStatus.error(id, upload ? R.string.terminal_status_upload_failed
                : R.string.download_failed, failureDetail);
        }
    }
}
