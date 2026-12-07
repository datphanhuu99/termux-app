package com.termux.app.terminal;

import android.app.Application;
import android.app.Dialog;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class QuickSessionSheetTest {

    @Test
    public void localAndRemoteSectionsCollapseAndExpandIndependently() {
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
            LinearLayout local = new LinearLayout(activity);
            LinearLayout remote = new LinearLayout(activity);
            // Supply the loaded sheet state directly to avoid launching a shell or an SSH probe.
            ReflectionHelpers.setField(sheet, "dialog", new Dialog(activity));
            ReflectionHelpers.setField(sheet, "localRows", local);
            ReflectionHelpers.setField(sheet, "remoteRows", remote);
            ReflectionHelpers.setField(sheet, "muxAction", new TextView(activity));
            ReflectionHelpers.setField(sheet, "host", host);
            ReflectionHelpers.setField(sheet, "remote", remoteSessions);
            Map<String, Map<String, Long>> seenByHost = ReflectionHelpers.getField(sheet, "seenByHost");
            seenByHost.put(SshLauncher.hostKey(host), new HashMap<>());
            ReflectionHelpers.setStaticField(QuickSessionSheet.class, "sLocalCollapsed", false);
            ReflectionHelpers.setStaticField(QuickSessionSheet.class, "sRemoteCollapsed", false);
            sheet.refresh();

            assertSections(local, 2, remote, 2);
            assertTrue(local.getChildAt(0).performClick());
            assertSections(local, 1, remote, 2);
            assertTrue(remote.getChildAt(0).performClick());
            assertSections(local, 1, remote, 1);
            assertTrue(local.getChildAt(0).performClick());
            assertSections(local, 2, remote, 1);
            assertTrue(remote.getChildAt(0).performClick());
            assertSections(local, 2, remote, 2);
        } finally {
            sheet.destroy();
            ReflectionHelpers.setStaticField(QuickSessionSheet.class, "sLocalCollapsed", false);
            ReflectionHelpers.setStaticField(QuickSessionSheet.class, "sRemoteCollapsed", false);
        }
    }

    private void assertSections(LinearLayout local, int localChildren, LinearLayout remote, int remoteChildren) {
        assertEquals("Local section", localChildren, local.getChildCount());
        assertEquals("Remote section", remoteChildren, remote.getChildCount());
    }
}
