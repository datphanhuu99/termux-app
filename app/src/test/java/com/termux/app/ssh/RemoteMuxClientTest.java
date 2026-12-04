package com.termux.app.ssh;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertTrue;

public class RemoteMuxClientTest {
    @Test public void interruptDestroysProcessWithBlockedOutput() throws Exception {
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch destroyed = new CountDownLatch(1);
        Process process = new Process() {
            @Override public OutputStream getOutputStream() {
                return new ByteArrayOutputStream();
            }

            @Override public InputStream getInputStream() {
                return new InputStream() {
                    @Override public int read() {
                        reading.countDown();
                        try {
                            destroyed.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return -1;
                    }
                };
            }

            @Override public InputStream getErrorStream() { throw new UnsupportedOperationException(); }
            @Override public int waitFor() { return 0; }
            @Override public int exitValue() { return 0; }
            @Override public void destroy() { destroyed.countDown(); }
        };
        FutureTask<Boolean> probe = new FutureTask<>(() -> {
            try {
                RemoteMuxClient.readProcess(process);
                return false;
            } catch (InterruptedException expected) {
                return true;
            }
        });
        Thread worker = new Thread(probe);
        worker.setDaemon(true);
        worker.start();
        try {
            assertTrue(reading.await(2, TimeUnit.SECONDS));
            worker.interrupt();
            assertTrue(probe.get(2, TimeUnit.SECONDS));
            assertTrue(destroyed.await(0, TimeUnit.SECONDS));
        } finally {
            destroyed.countDown();
        }
    }
}
