package com.termux.app.crash;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;

public class CrashLogStoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void delegatesAfterPublishingLog() throws Exception {
        CrashLogStore store = new CrashLogStore(temp.newFolder());
        Thread thread = Thread.currentThread();
        Throwable error = new IllegalStateException("delegate");
        boolean[] delegated = {false};
        CrashReporter reporter = new CrashReporter(store, (receivedThread, receivedError) -> {
            assertSame(thread, receivedThread);
            assertSame(error, receivedError);
            assertEquals(1, store.list().size());
            delegated[0] = true;
        });
        reporter.uncaughtException(thread, error);
        assertTrue(delegated[0]);
    }

    @Test public void retainsNewestTenWithCrashContext() throws Exception {
        File directory = temp.newFolder();
        File unrelated = new File(directory, "keep.txt");
        assertTrue(unrelated.createNewFile());
        CrashLogStore store = new CrashLogStore(directory);
        for (int i = 0; i < 12; i++) {
            store.write(1700000000000L + i, new Thread("test-thread"), "test action",
                new IllegalStateException("crash " + i, new RuntimeException("cause")));
        }

        List<File> logs = store.list();
        assertEquals(10, logs.size());
        String latest = new String(Files.readAllBytes(logs.get(0).toPath()), StandardCharsets.UTF_8);
        assertTrue(latest.contains("2023-11-14T22:13:20.011Z"));
        assertTrue(latest.contains("test-thread"));
        assertTrue(latest.contains("test action"));
        assertTrue(latest.contains("IllegalStateException: crash 11"));
        assertTrue(latest.contains("Caused by: java.lang.RuntimeException: cause"));
        assertTrue(unrelated.isFile());
    }

    @Test public void recordsLaterCrashIfPreviousHandlerReturns() throws Exception {
        CrashLogStore store = new CrashLogStore(temp.newFolder());
        int[] delegations = {0};
        CrashReporter reporter = new CrashReporter(store, (thread, error) -> delegations[0]++);

        reporter.uncaughtException(new Thread("first"), new IllegalStateException("first"));
        reporter.uncaughtException(new Thread("second"), new IllegalStateException("second"));

        assertEquals(2, delegations[0]);
        assertEquals(2, store.list().size());
    }

    @Test public void retainsLatestWritesWhenWallClockMovesBackward() throws Exception {
        File directory = temp.newFolder();
        for (int i = 0; i < 12; i++) {
            // Model an app restart between crashes so ordering must survive on disk.
            new CrashLogStore(directory).write(1700000000000L - i, Thread.currentThread(),
                "test action", new IllegalStateException("crash " + i));
        }

        List<File> logs = new CrashLogStore(directory).list();
        assertEquals(10, logs.size());
        for (int i = 0; i < logs.size(); i++) {
            String log = new String(Files.readAllBytes(logs.get(i).toPath()), StandardCharsets.UTF_8);
            assertTrue(log.contains("IllegalStateException: crash " + (11 - i) + "\n"));
        }
    }
}
