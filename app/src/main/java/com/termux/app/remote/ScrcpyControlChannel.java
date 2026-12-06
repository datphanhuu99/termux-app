package com.termux.app.remote;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keeps socket writes and detection of a closed control stream off the UI thread. */
final class ScrcpyControlChannel implements AutoCloseable {
    private final Socket socket;
    private final Runnable onFailure;
    private final ArrayBlockingQueue<byte[]> pending = new ArrayBlockingQueue<>(128);
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Thread writer = new Thread(this::write, "ScrcpyControlWriter");
    private final Thread reader = new Thread(this::read, "ScrcpyControlReader");

    ScrcpyControlChannel(Socket socket, Runnable onFailure) {
        this.socket = socket;
        this.onFailure = onFailure;
    }

    void start() {
        writer.start();
        reader.start();
    }

    boolean send(byte[] message) {
        if (closed.get()) return false;
        if (pending.offer(message)) return true;
        // Losing an up event could leave input held. Restart the whole connection.
        fail();
        return false;
    }

    private void write() {
        try {
            OutputStream out = socket.getOutputStream();
            while (!closed.get()) out.write(pending.take());
        } catch (IOException e) {
            fail();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void read() {
        try {
            InputStream in = socket.getInputStream();
            byte[] buffer = new byte[4096];
            while (in.read(buffer) != -1) {
                // Clipboard synchronization and acknowledgements are disabled.
            }
        } catch (IOException ignored) {
        } finally {
            fail();
        }
    }

    private void fail() {
        if (shutdown()) onFailure.run();
    }

    @Override
    public void close() {
        shutdown();
    }

    private boolean shutdown() {
        if (!closed.compareAndSet(false, true)) return false;
        writer.interrupt();
        pending.clear();
        try {
            socket.close();
        } catch (IOException ignored) {
        }
        return true;
    }
}
