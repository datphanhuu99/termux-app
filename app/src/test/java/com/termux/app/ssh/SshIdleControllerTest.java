package com.termux.app.ssh;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class SshIdleControllerTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void hiddenWritesPauseMarkerAndVisibleClearsIt() throws Exception {
        File dir = new File(tmp.getRoot(), SshIdleController.STATE_DIR_NAME);
        SshIdleController idle = new SshIdleController(dir);
        idle.onAppHidden();
        assertTrue(new File(dir, SshIdleController.PAUSED_FILE).exists());
        idle.onAppVisible();
        assertFalse(new File(dir, SshIdleController.PAUSED_FILE).exists());
    }

    @Test
    public void readsPidWrittenByConnectScript() throws Exception {
        File pid = tmp.newFile("123" + SshIdleController.PID_SUFFIX);
        Files.write(pid.toPath(), "4567\n".getBytes(StandardCharsets.US_ASCII));
        assertEquals(4567, SshIdleController.readPid(pid));
        Files.write(pid.toPath(), new byte[0]);
        assertEquals(-1, SshIdleController.readPid(pid));
    }

    @Test
    public void parsesParentPidFromStat() {
        assertEquals(42, SshIdleController.parentPid("100 (ssh) S 42 100 100 0"));
        assertEquals(7, SshIdleController.parentPid("9 (my (odd) cmd) R 7 9"));
        assertEquals(-1, SshIdleController.parentPid("garbage"));
    }

    @Test
    public void signalsOnlySshClients() {
        assertTrue(SshIdleController.isSshArgv0("ssh"));
        assertTrue(SshIdleController.isSshArgv0("/data/data/com.dterm.app/files/usr/bin/ssh"));
        assertFalse(SshIdleController.isSshArgv0("bash"));
        assertFalse(SshIdleController.isSshArgv0("/usr/bin/sshd"));
    }
}
