package com.termux.app.files;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class FileBackendTest {
    @Test(timeout = 5000) public void drainsStderrWhileReadingStdout() throws Exception {
        Process process = new ProcessBuilder("sh", "-c",
            "head -c 262144 /dev/zero >&2; printf listing").start();
        try {
            FileBackend.Result result = FileBackend.readProcess(process);
            assertEquals(0, result.exit);
            assertEquals("listing", result.out);
        } finally {
            process.destroy();
        }
    }

    @Test(timeout = 5000) public void returnsStderrForFailedCommand() throws Exception {
        FileBackend.Result result = FileBackend.readProcess(
            new ProcessBuilder("sh", "-c", "printf message >&2; exit 1").start());
        assertEquals(1, result.exit);
        assertEquals("message", result.out);
    }

    @Test(timeout = 5000) public void stopsProcessWhenStdoutExceedsLimit() throws Exception {
        Process process = new ProcessBuilder("head", "-c", "3145728", "/dev/zero").start();
        try {
            java.io.IOException error = assertThrows(java.io.IOException.class,
                () -> FileBackend.readProcess(process));
            assertEquals("File command output too large", error.getMessage());
        } finally {
            process.destroy();
        }
    }
}
