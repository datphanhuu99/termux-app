package com.termux.app.home;

import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.ArrayAdapter;

import androidx.core.util.Consumer;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteMuxClient;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.ssh.SshSessionPicker;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * TMX-83: tapping a host lists its open sessions (resume), the other multiplexer sessions on the
 * server, then "+ new session". Skipped only when one session is open and the server has no other.
 */
final class HostSessionPicker {

    /** How long to wait for the server list before showing the picker when skipping is possible. */
    static final long SKIP_WAIT_MS = 700;

    interface Launcher { void connect(SshHost chosen); }

    private final TermuxActivity mActivity;
    private final SshHost mHost;
    private final Launcher mLauncher;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<TerminalSession> mOpen = new ArrayList<>();
    private final List<TermuxSession> mOpenItems = new ArrayList<>();
    private final List<String> mOpenNames = new ArrayList<>();
    private final List<Runnable> mActions = new ArrayList<>();
    private final ArrayAdapter<String> mAdapter;
    private final String mLastChosen;
    private List<String> mRemote; // null until loaded
    private boolean mLoading = true;
    private boolean mDone;
    private AlertDialog mDialog;

    private HostSessionPicker(TermuxActivity activity, SshHost host, Launcher launcher) {
        mActivity = activity;
        mHost = host;
        mLauncher = launcher;
        mAdapter = new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1);
        mLastChosen = RecentSessions.lastSession(activity, SshLauncher.hostKey(host));
    }

    static void show(TermuxActivity activity, SshHost host, Launcher launcher) {
        new HostSessionPicker(activity, host, launcher).start();
    }

    /** TMX-86: start a new multiplexer session on the host under the first unused name, no dialog. */
    static void createNew(TermuxActivity activity, SshHost host, Launcher launcher) {
        HostSessionPicker picker = new HostSessionPicker(activity, host, launcher);
        picker.collectOpen();
        picker.loadRemote(sessions -> {
            picker.applyRemote(sessions);
            picker.choose(host.withSession(
                HostPickerModel.suggestedNewName(host.sessionName, picker.mOpenNames, picker.mRemote)));
        });
    }

    private void start() {
        collectOpen();
        rebuild();
        loadRemote(this::onRemoteLoaded);
        if (mOpen.size() == 1) mHandler.postDelayed(this::showDialog, SKIP_WAIT_MS);
        else showDialog();
    }

    private void collectOpen() {
        TermuxService service = mActivity.getTermuxService();
        List<SshHost> profile = Collections.singletonList(mHost);
        if (service != null) {
            for (TermuxSession item : service.getTermuxSessions()) {
                TerminalSession session = item.getTerminalSession();
                if (!session.isRunning() || SshLauncher.findSessionHost(item, profile) == null) continue;
                mOpen.add(session);
                mOpenItems.add(item);
                String name = SshLauncher.remoteSessionName(item, mHost);
                if (name != null) mOpenNames.add(name);
            }
        }
    }

    private void loadRemote(Consumer<List<RemoteMuxSession>> callback) {
        new Thread(() -> {
            List<RemoteMuxSession> sessions = null;
            try {
                sessions = RemoteMuxClient.list(mActivity, mHost);
            } catch (IOException | RuntimeException e) {
                // Offline or needs interactive auth: only open sessions + new.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            List<RemoteMuxSession> result = sessions;
            mHandler.post(() -> callback.accept(result));
        }, "TermuxHostPicker").start();
    }

    private void onRemoteLoaded(List<RemoteMuxSession> sessions) {
        if (mDone) return;
        applyRemote(sessions);
        if (mDialog == null && HostPickerModel.skipPicker(mOpen.size(), mRemote, mOpenNames, mLastChosen)) {
            mHandler.removeCallbacksAndMessages(null);
            finish(() -> mActivity.openSession(mOpen.get(0)));
            return;
        }
        rebuild();
    }

    private void applyRemote(List<RemoteMuxSession> sessions) {
        List<String> remote = null;
        if (sessions != null) {
            remote = new ArrayList<>();
            for (RemoteMuxSession session : sessions) {
                remote.add(session.name);
                for (TermuxSession item : mOpenItems) {
                    // Sessions opened from the tab sheet attach by id instead of by name.
                    if (SshLauncher.matchesRemoteSession(item, mHost, session)) mOpenNames.add(session.name);
                }
            }
        }
        mRemote = remote;
        mLoading = false;
    }

    private void rebuild() {
        mAdapter.clear();
        mActions.clear();
        int number = 0;
        TermuxService service = mActivity.getTermuxService();
        for (TerminalSession session : mOpen) {
            int position = service == null ? ++number : service.getIndexOfSession(session) + 1;
            add(mActivity.getString(R.string.ssh_picker_open_session,
                TermuxHomeView.sessionName(mActivity, session, position)), () -> mActivity.openSession(session));
        }
        for (String name : HostPickerModel.otherRemoteSessions(mRemote, mOpenNames, mLastChosen)) {
            add(mActivity.getString(R.string.ssh_picker_remote_session, name), () -> choose(mHost.withSession(name)));
        }
        if (mLoading) add(mActivity.getString(R.string.ssh_picker_loading), null);
        add(mActivity.getString(R.string.ssh_picker_new_session), this::askNew);
        mAdapter.notifyDataSetChanged();
    }

    private void add(String label, Runnable action) {
        mAdapter.add(label);
        mActions.add(action);
    }

    private void showDialog() {
        if (mDone || mDialog != null || mActivity.isFinishing()) return;
        mDialog = new AlertDialog.Builder(mActivity)
            .setTitle(mHost.displayName())
            .setAdapter(mAdapter, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener(d -> mDone = true)
            .create();
        mDialog.getListView().setOnItemClickListener((parent, view, which, id) -> {
            Runnable action = mActions.get(which);
            if (action != null) finish(action);
        });
        mDialog.show();
    }

    private void askNew() {
        String suggested = HostPickerModel.suggestedNewName(mHost.sessionName, mOpenNames, mRemote);
        SshSessionPicker.askName(mActivity, mHost, suggested, this::choose);
    }

    private void choose(SshHost chosen) {
        RecentSessions.rememberSession(mActivity, SshLauncher.hostKey(mHost), chosen.sessionName);
        mLauncher.connect(chosen);
    }

    private void finish(Runnable action) {
        mDone = true;
        if (mDialog != null) mDialog.dismiss();
        action.run();
    }
}
