package com.termux.app.display;

import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.Toast;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.files.FileBrowserActivity;
import com.termux.app.files.FileCommands;
import com.termux.app.home.TermuxHomeView;
import com.termux.app.ssh.RemoteFileBackend;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Bridges the cast desktop UI (sessions, hosts, file pane) to the phone-side {@link TermuxActivity}. */
public final class ActivityDesktopHost implements DesktopHost, DesktopFileHost {

    private final TermuxActivity mActivity;

    public ActivityDesktopHost(TermuxActivity activity) {
        mActivity = activity;
    }

    private List<TermuxSession> sessions() {
        TermuxService service = mActivity.getTermuxService();
        return service == null ? null : service.getTermuxSessions();
    }

    @Override public List<String> getSessionTitles() {
        List<String> titles = new ArrayList<>();
        List<TermuxSession> sessions = sessions();
        if (sessions != null) {
            for (int i = 0; i < sessions.size(); i++)
                titles.add(TermuxHomeView.sessionName(mActivity, sessions.get(i).getTerminalSession(), i + 1));
        }
        return titles;
    }

    @Override public int getCurrentSessionIndex() {
        TermuxService service = mActivity.getTermuxService();
        return service == null ? -1 : service.getIndexOfSession(mActivity.getCurrentSession());
    }

    @Override public void selectSession(int index) {
        Object handle = getSessionHandle(index);
        if (handle != null) mActivity.getTermuxTerminalSessionClient().setCurrentSession((TerminalSession) handle);
    }

    @Override public Object getSessionHandle(int index) {
        List<TermuxSession> sessions = sessions();
        if (sessions == null) return null;
        return index >= 0 && index < sessions.size() ? sessions.get(index).getTerminalSession() : null;
    }

    @Override public void selectSessionHandle(Object handle) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null || !(handle instanceof TerminalSession)) return;
        if (service.getIndexOfSession((TerminalSession) handle) < 0) return;
        mActivity.getTermuxTerminalSessionClient().setCurrentSession((TerminalSession) handle);
    }

    @Override public List<SshHost> getSshHosts() {
        return SshHostStore.load(mActivity);
    }

    @Override public void askText(int title, String initial, Consumer<String> ok) {
        EditText input = new EditText(mActivity);
        input.setSingleLine(true);
        input.setText(initial);
        input.setSelection(input.length());
        AlertDialog dialog = new AlertDialog.Builder(mActivity, R.style.TermuxTerminalLinkDialog)
            .setTitle(title).setView(input).setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (!FileCommands.validName(value)) {
                input.setError(mActivity.getString(R.string.files_invalid_name));
                return;
            }
            dialog.dismiss();
            ok.accept(value);
        });
    }

    @Override public void openDownload(SshHost host, List<String> paths) {
        mActivity.startActivity(FileBrowserActivity.downloadIntent(mActivity, host, paths));
    }

    @Override public boolean runUpload(SshHost host, List<String> paths, String dir) {
        String script = RemoteFileBackend.uploadScript(host, paths, dir)
            + "printf '%s\\n' " + SshCommandBuilder.shellQuote(mActivity.getString(R.string.desktop_file_transfer_close))
            + "; read -r _\n";
        return SshLauncher.runTransfer(mActivity, script, null, UUID.randomUUID().toString(),
            mActivity.getString(R.string.terminal_status_to_host, host.displayName(), dir), true);
    }

    @Override public void toast(String msg) {
        Toast.makeText(mActivity, msg, Toast.LENGTH_SHORT).show();
    }

    @Override public void onDesktopItemPlaceholder(String what) {
        Toast.makeText(mActivity, mActivity.getString(R.string.desktop_coming_soon, what), Toast.LENGTH_SHORT).show();
    }
}
