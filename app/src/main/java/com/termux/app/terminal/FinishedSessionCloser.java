package com.termux.app.terminal;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.SshHost;
import com.termux.terminal.TerminalSession;

/** TMX-82: finished sessions close themselves instead of piling up as "ended" entries. */
final class FinishedSessionCloser {

    /** Long enough to read the error printed by ssh before the session disappears. */
    static final long VISIBLE_SESSION_DELAY_MS = 5000;

    private final TermuxActivity mActivity;
    private final TermuxTerminalSessionActivityClient mClient;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    FinishedSessionCloser(TermuxActivity activity, TermuxTerminalSessionActivityClient client) {
        mActivity = activity;
        mClient = client;
    }

    /** Remove a background session now; keep the visible one on screen for a moment first. */
    void onFinished(@NonNull TerminalSession session) {
        boolean visible = mActivity.isVisible() && !mActivity.isShowingHome()
            && session == mActivity.getCurrentSession();
        if (!visible) {
            if (mActivity.isVisible()) mActivity.showToast(message(session), false);
            mClient.removeFinishedSession(session);
            return;
        }
        // If the user already closed it (Enter on a finished session) removal is a no-op.
        mHandler.postDelayed(() -> {
            mClient.removeFinishedSession(session);
            mClient.termuxSessionListNotifyUpdated();
        }, VISIBLE_SESSION_DELAY_MS);
    }

    private String message(TerminalSession session) {
        String name = name(session);
        int status = session.getExitStatus();
        return status == 0 || status == 130
            ? mActivity.getString(R.string.terminal_status_session_exited, name)
            : mActivity.getString(R.string.terminal_status_session_lost, name, status);
    }

    private String name(TerminalSession session) {
        SshHost host = mActivity.getSshHost(session);
        if (host != null) return host.displayName();
        TermuxService service = mActivity.getTermuxService();
        int number = service == null ? 0 : service.getIndexOfSession(session) + 1;
        return com.termux.app.home.TermuxHomeView.sessionName(mActivity, session, number);
    }
}
