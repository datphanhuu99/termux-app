package com.termux.app.sysinfo;

import com.termux.app.ssh.SshHost;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SysInfoPollerTest {
    private static final SshHost A = new SshHost("a", "u", "a.example", 22, "", "main");
    private static final SshHost B = new SshHost("b", "u", "b.example", 22, "", "main");

    private static final class Fake implements SysInfoPoller.Opener {
        final List<PipedWriter> writers = Collections.synchronizedList(new ArrayList<>());
        final List<Boolean> closed = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger opens = new AtomicInteger();
        final CountDownLatch opened1 = new CountDownLatch(1);

        @Override public SysInfoPoller.Connection open(SshHost host) throws IOException {
            PipedWriter writer = new PipedWriter();
            PipedReader pipe = new PipedReader(writer);
            BufferedReader reader = new BufferedReader(pipe);
            int index = closed.size();
            closed.add(false);
            writers.add(writer);
            opens.incrementAndGet();
            opened1.countDown();
            return new SysInfoPoller.Connection() {
                @Override public BufferedReader reader() { return reader; }
                @Override public void close() {
                    closed.set(index, true);
                    try { pipe.close(); } catch (IOException ignored) { /* test */ }
                }
            };
        }
    }

    private static final class Sink implements SysInfoPoller.Listener {
        final List<SysInfo> infos = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch info = new CountDownLatch(1);
        final CountDownLatch lost = new CountDownLatch(1);
        @Override public void onInfo(SysInfo i) { infos.add(i); info.countDown(); }
        @Override public void onLost() { lost.countDown(); }
    }

    private static void snapshot(PipedWriter writer, String cpuTemp) throws IOException {
        writer.write("cpu_temp=" + cpuTemp + "\nend=1\n");
        writer.flush();
    }

    @Test public void deliversSnapshotsAndStopClosesChannel() throws Exception {
        Fake fake = new Fake();
        Sink sink = new Sink();
        SysInfoPoller poller = new SysInfoPoller(fake, sink);
        poller.start(A);
        assertTrue(fake.opened1.await(2, TimeUnit.SECONDS));
        snapshot(fake.writers.get(0), "61");
        assertTrue(sink.info.await(2, TimeUnit.SECONDS));
        assertEquals(61.0, sink.infos.get(0).cpuTemp, 0.01);
        poller.stop();
        assertTrue(fake.closed.get(0));
        assertFalse(poller.isRunning());
        assertFalse("stop is not a loss", sink.lost.await(300, TimeUnit.MILLISECONDS));
    }

    @Test public void startingSameHostTwiceKeepsOneChannel() throws Exception {
        Fake fake = new Fake();
        SysInfoPoller poller = new SysInfoPoller(fake, new Sink());
        poller.start(A);
        poller.start(A);
        assertTrue(fake.opened1.await(2, TimeUnit.SECONDS));
        Thread.sleep(200);
        assertEquals(1, fake.opens.get());
        poller.stop();
        poller.stop();
    }

    @Test public void switchingHostClosesOldChannelAndIgnoresItsData() throws Exception {
        Fake fake = new Fake();
        Sink sink = new Sink();
        SysInfoPoller poller = new SysInfoPoller(fake, sink);
        poller.start(A);
        assertTrue(fake.opened1.await(2, TimeUnit.SECONDS));
        poller.start(B);
        long deadline = System.currentTimeMillis() + 2000;
        while (fake.opens.get() < 2 && System.currentTimeMillis() < deadline) Thread.sleep(10);
        assertEquals(2, fake.opens.get());
        assertTrue(fake.closed.get(0));
        poller.stop();
        assertEquals(0, sink.infos.size());
    }

    @Test public void connectionEndingWhileWantedReportsLost() throws Exception {
        Fake fake = new Fake();
        Sink sink = new Sink();
        SysInfoPoller poller = new SysInfoPoller(fake, sink);
        poller.start(A);
        assertTrue(fake.opened1.await(2, TimeUnit.SECONDS));
        fake.writers.get(0).close();
        assertTrue(sink.lost.await(2, TimeUnit.SECONDS));
        assertFalse(poller.isRunning());
    }

    @Test public void openFailureReportsLost() throws Exception {
        Sink sink = new Sink();
        SysInfoPoller poller = new SysInfoPoller(host -> { throw new IOException("no ssh"); }, sink);
        poller.start(A);
        assertTrue(sink.lost.await(2, TimeUnit.SECONDS));
    }

    @Test public void shouldPollOnlyWhenVisibleUnlockedRunningSshAndNotHidden() {
        assertTrue(SysInfoController.shouldPoll(true, false, false, true, true, false));
        assertFalse("background", SysInfoController.shouldPoll(false, false, false, true, true, false));
        assertFalse("home / tab switched away", SysInfoController.shouldPoll(true, true, false, true, true, false));
        assertFalse("locked", SysInfoController.shouldPoll(true, false, true, true, true, false));
        assertFalse("connection ended", SysInfoController.shouldPoll(true, false, false, false, true, false));
        assertFalse("local shell", SysInfoController.shouldPoll(true, false, false, true, false, false));
        assertFalse("hidden", SysInfoController.shouldPoll(true, false, false, true, true, true));
    }
}
