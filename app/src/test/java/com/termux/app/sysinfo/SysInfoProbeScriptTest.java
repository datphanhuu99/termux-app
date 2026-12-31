package com.termux.app.sysinfo;

import com.termux.app.ssh.SshHost;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Runs the real probe once with sh against this machine's /proc (Linux only). */
public class SysInfoProbeScriptTest {
    private static final File SCRIPT = new File("src/main/res/raw/sysinfo_probe.sh");

    private static String run(File runtimeDir) throws Exception {
        Assume.assumeTrue(new File("/proc/stat").canRead() && SCRIPT.isFile());
        ProcessBuilder builder = new ProcessBuilder("sh", SCRIPT.getPath());
        builder.environment().put("SYSINFO_ONCE", "1");
        builder.environment().put("XDG_RUNTIME_DIR", runtimeDir.getPath());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        String out = new String(readAll(process), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(20, TimeUnit.SECONDS));
        return out;
    }

    private static byte[] readAll(Process process) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = process.getInputStream().read(buffer)) > 0) bytes.write(buffer, 0, count);
        return bytes.toByteArray();
    }

    @Test public void withoutQkitEmitsProcMetricsAndEnd() throws Exception {
        File dir = Files.createTempDirectory("sysinfo").toFile();
        String out = run(dir);
        assertTrue(out, out.contains("cpu_total="));
        assertTrue(out, out.contains("mem_total="));
        assertTrue(out, out.trim().endsWith("end=1"));
        assertFalse(out, out.contains("qk_"));
        SysInfo info = SysInfo.of(SysInfoRaw.parse(java.util.Arrays.asList(out.split("\n"))), null);
        assertFalse(info.fromQkit);
    }

    @Test public void qkitJsonIsForwardedAndNullsSkipped() throws Exception {
        File dir = Files.createTempDirectory("sysinfo").toFile();
        File qkit = new File(dir, "qkit");
        assertTrue(qkit.mkdirs());
        long now = System.currentTimeMillis() / 1000;
        Files.write(new File(qkit, "status.json").toPath(), ("{\n \"v\": 1,\n \"ts\": " + now
            + ",\n \"cpu_temp\": 71.5,\n \"gpu_temp\": null,\n \"cpu_rpm\": 3100,\n \"power_mode\": \"quiet\",\n"
            + " \"battery\": 90,\n \"cooler\": true\n}\n").getBytes(StandardCharsets.UTF_8));
        String out = run(dir);
        assertTrue(out, out.contains("qk_cpu_temp=71.5"));
        assertTrue(out, out.contains("qk_power_mode=quiet"));
        assertTrue(out, out.contains("qk_cooler=true"));
        assertFalse(out, out.contains("qk_gpu_temp"));
        SysInfo info = SysInfo.of(SysInfoRaw.parse(java.util.Arrays.asList(out.split("\n"))), null);
        assertTrue(info.fromQkit);
        assertEquals(71.5, info.cpuTemp, 0.01);
        assertEquals(3100.0, info.cpuRpm, 0.01);
    }

    @Test public void sshCommandRunsProbeThroughQuotedRemoteShell() {
        SshHost host = new SshHost("n", "me", "h.example", 2222, "", "main");
        String command = SysInfoSsh.command(host, "echo 'x'");
        assertTrue(command, command.startsWith("exec ssh -T "));
        assertTrue(command, command.contains("-p 2222"));
        assertTrue(command, command.contains("BatchMode=yes"));
        assertTrue(command, command.contains("'me@h.example'"));
        assertTrue(command, command.contains("exec sh -c"));
    }
}
