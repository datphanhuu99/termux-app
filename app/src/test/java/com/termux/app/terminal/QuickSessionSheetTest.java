package com.termux.app.terminal;

import android.app.Application;
import android.app.Dialog;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class QuickSessionSheetTest {

    @Test
    public void mergedListShowsOpenSessionThenServerSessionsThenNewRows() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        TermuxService service = Robolectric.buildService(TermuxService.class).get();
        TermuxShellManager shellManager = new TermuxShellManager(activity);
        TerminalSession terminal = new TerminalSession(null, null, null, null, 100, null);
        terminal.mSessionName = "Local workspace";
        shellManager.mTermuxSessions.add(ReflectionHelpers.callConstructor(TermuxSession.class,
            from(TerminalSession.class, terminal), from(ExecutionCommand.class, new ExecutionCommand()),
            from(TermuxSession.TermuxSessionClient.class, null), from(boolean.class, false), from(boolean.class, true)));
        ReflectionHelpers.setField(service, "mShellManager", shellManager);
        ReflectionHelpers.setField(activity, "mTermuxService", service);

        SshHost host = new SshHost("Test host", "user", "example.invalid", 22, "", "");
        List<RemoteMuxSession> remoteSessions = ReflectionHelpers.callStaticMethod(RemoteMuxSession.class,
            "parse", from(String.class, "tmux\t$1\tRemote workspace\t123:456\t456"));
        QuickSessionSheet sheet = new QuickSessionSheet(activity);
        try {
            LinearLayout rows = new LinearLayout(activity);
            // Supply the loaded sheet state directly to avoid launching a shell or an SSH probe.
            ReflectionHelpers.setField(sheet, "dialog", new Dialog(activity));
            ReflectionHelpers.setField(sheet, "sessionRows", rows);
            ReflectionHelpers.setField(sheet, "host", host);
            ReflectionHelpers.setField(sheet, "remote", remoteSessions);
            sheet.refresh();

            // Heading, local session, server-only session, "+ new on host", "+ local session".
            assertEquals(5, rows.getChildCount());
            LinearLayout local = (LinearLayout) rows.getChildAt(1);
            assertEquals("● Local workspace", ((TextView) local.getChildAt(0)).getText().toString());
            assertEquals("○ Test host · Remote workspace (on server)", text(rows, 2));
            assertEquals("+ New session on Test host", text(rows, 3));
            assertEquals("+ Local session", text(rows, 4));
        } finally {
            sheet.destroy();
        }
    }

    private static String text(LinearLayout rows, int index) {
        return ((TextView) rows.getChildAt(index)).getText().toString();
    }
}
