package com.termux.app.remote;

import android.content.Context;
import android.os.SystemClock;
import android.view.Surface;

import com.termux.R;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Owns one server process, one ADB forward and one decoder at a time. */
final class ScrcpySession implements Runnable {
    private static final String VERSION = "3.3.4";
    private static final int MAX_RETRY_MS = 8000;

    interface Listener extends ScrcpyDecoder.Listener {
        void retrying(String reason);
        void controlReady(ScrcpyControlChannel channel);
    }

    private final Context context;
    private final AdbClient adb;
    private final String endpoint;
    private final RemoteVideoSettings settings;
    private final Surface surface;
    private final Listener listener;
    private final CountDownLatch cancelled = new CountDownLatch(1);
    private volatile ScrcpyDecoder activeDecoder;
    private volatile Socket socket;

    ScrcpySession(Context context, String endpoint, RemoteVideoSettings settings, Surface surface,
                  Listener listener) {
        this.context = context.getApplicationContext();
        adb = new AdbClient(context);
        this.endpoint = endpoint;
        this.settings = settings;
        this.surface = surface;
        this.listener = listener;
    }

    void cancel() {
        cancelled.countDown();
        ScrcpyDecoder decoder = activeDecoder;
        if (decoder != null) decoder.stopRendering();
        closeSocket();
    }

    private void closeSocket() {
        closeSocket(socket);
    }

    private static void closeSocket(Socket current) {
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
    }

    @Override
    public void run() {
        int delayMs = 500;
        while (!isCancelled()) {
            long started = SystemClock.elapsedRealtime();
            try {
                stream();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | IllegalArgumentException | IllegalStateException e) {
                if (isCancelled()) return;
                String reason = e.getMessage();
                if (reason == null) reason = e.getClass().getSimpleName();
                listener.retrying(reason);
            }
            if (SystemClock.elapsedRealtime() - started > 20000) delayMs = 500;
            try {
                if (cancelled.await(delayMs, TimeUnit.MILLISECONDS)) return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            delayMs = Math.min(delayMs * 2, MAX_RETRY_MS);
        }
    }

    private void stream() throws IOException, InterruptedException {
        String id = String.format(Locale.ROOT, "%08x", UUID.randomUUID().hashCode() & 0x7fffffff);
        String remotePath = "/data/local/tmp/termux-scrcpy-" + id + ".jar";
        File asset = null;
        String localPort = null;
        Process server = null;
        boolean pushed = false;
        try {
            AdbClient.Result connect = adb.run("connect", endpoint);
            checkActive();
            AdbClient.Result state = adb.run("-s", endpoint, "get-state");
            checkActive();
            AdbOutput.State transportState = AdbOutput.state(state.output);
            if (state.exitCode != 0 || transportState != AdbOutput.State.CONNECTED) {
                if (transportState == AdbOutput.State.UNAUTHORIZED
                    || AdbOutput.state(connect.output) == AdbOutput.State.UNAUTHORIZED) {
                    throw new IOException(context.getString(R.string.remote_android_rsa));
                }
                if (transportState == AdbOutput.State.OFFLINE) {
                    // adb connect can return an existing offline transport.
                    cleanup("reconnect");
                }
                throw new IOException("ADB: " + connect.output + " " + state.output);
            }
            checkTransport();
            checkActive();
            asset = File.createTempFile("scrcpy-", ".jar", context.getCacheDir());
            try (InputStream in = context.getAssets().open("scrcpy/scrcpy-server-v" + VERSION);
                 FileOutputStream out = new FileOutputStream(asset)) {
                byte[] buffer = new byte[8192];
                int size;
                while ((size = in.read(buffer)) != -1) out.write(buffer, 0, size);
            }
            // A cancelled push may have created a partial file on the device.
            pushed = true;
            checked("push", asset.getAbsolutePath(), remotePath);
            checkActive();
            String port = checked("forward", "tcp:0", "localabstract:scrcpy_" + id);
            if (!port.matches("[0-9]{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) {
                throw new IOException("Invalid ADB forward port: " + port);
            }
            localPort = "tcp:" + port;
            checkActive();
            // A PTY and exec let adbd hang up the remote process when this shell closes.
            server = adb.start("-s", endpoint, "shell", "-tt",
                "CLASSPATH=" + remotePath, "exec", "app_process", "/", "com.genymobile.scrcpy.Server", VERSION,
                "scid=" + id, "tunnel_forward=true", "video_codec=h264", "audio=false", "control=true",
                "clipboard_autosync=false",
                "send_device_meta=false", "max_size=" + settings.size,
                "video_bit_rate=" + (settings.bitrateKbps * 1000), "max_fps=" + settings.fps);
            ServerOutput output = new ServerOutput(server.getInputStream());
            output.start();
            BufferedInputStream video = openVideo(Integer.parseInt(port), server, output);
            Socket videoSocket = socket;
            // In forward mode the server accepts video first and sends the dummy byte there only.
            try (Socket controlSocket = new Socket();
                 ScrcpyControlChannel control = new ScrcpyControlChannel(controlSocket, () -> closeSocket(videoSocket));
                 ScrcpyDecoder decoder = new ScrcpyDecoder(surface, listener)) {
                controlSocket.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(port)), 500);
                controlSocket.setTcpNoDelay(true);
                control.start();
                activeDecoder = decoder;
                checkActive();
                VideoInput monitored = new VideoInput(video, decoder);
                ScrcpyVideoStream stream = new ScrcpyVideoStream(new BufferedInputStream(monitored, 64 * 1024));
                checkActive();
                decoder.start(stream.width, stream.height, settings.size);
                listener.controlReady(control);
                monitored.streaming = true;
                socket.setSoTimeout(100);
                while (!isCancelled()) {
                    ScrcpyVideoStream.Packet packet = stream.readPacket();
                    decoder.decode(packet);
                }
            }
        } finally {
            activeDecoder = null;
            closeSocket();
            socket = null;
            if (server != null) server.destroy();
            if (asset != null) asset.delete();
            if (localPort != null) cleanup("forward", "--remove", localPort);
            if (pushed) cleanup("shell", "rm", "-f", remotePath);
        }
    }

    private BufferedInputStream openVideo(int port, Process server, ServerOutput output)
        throws IOException, InterruptedException {
        long until = SystemClock.elapsedRealtime() + 8000;
        do {
            checkActive();
            try {
                server.exitValue();
                throw new IOException("scrcpy server exited: " + output.lastLine);
            } catch (IllegalThreadStateException running) {
                // The forward may exist before the remote socket is listening.
            }
            Socket current = new Socket();
            socket = current;
            checkActive();
            try {
                current.connect(new InetSocketAddress("127.0.0.1", port), 500);
                current.setSoTimeout(800);
                BufferedInputStream input = new BufferedInputStream(current.getInputStream(), 64 * 1024);
                input.mark(1);
                if (input.read() == 0) {
                    input.reset();
                    current.setSoTimeout(8000);
                    return input;
                }
            } catch (IOException ignored) {
                // Retry until the remote side accepts the connection.
            }
            current.close();
            Thread.sleep(100);
        } while (SystemClock.elapsedRealtime() < until);
        throw new IOException("scrcpy video socket did not open: " + output.lastLine);
    }

    private boolean isCancelled() {
        return cancelled.getCount() == 0;
    }

    private void checkActive() throws InterruptedException {
        if (isCancelled() || Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private void checkTransport() throws IOException, InterruptedException {
        try {
            AdbClient.Result result = adb.runWithTimeout(5, deviceArgs("shell", "echo", "termux-scrcpy"));
            if (result.exitCode != 0 || !result.output.equals("termux-scrcpy")) {
                throw new IOException("ADB connection lost: " + result.output);
            }
        } catch (IOException e) {
            // A dropped TCP connection can still appear as "device" in the local ADB server.
            if (!isCancelled()) cleanup("reconnect");
            throw e;
        }
    }

    private String checked(String... args) throws IOException, InterruptedException {
        AdbClient.Result result = adb.run(deviceArgs(args));
        if (result.exitCode != 0) throw new IOException("ADB " + args[0] + ": " + result.output);
        return result.output;
    }

    private String[] deviceArgs(String... args) {
        String[] command = new String[args.length + 2];
        command[0] = "-s";
        command[1] = endpoint;
        System.arraycopy(args, 0, command, 2, args.length);
        return command;
    }

    private void cleanup(String... args) {
        // A cancelled activity still owns its forward and staged server.
        boolean interrupted = Thread.interrupted();
        try {
            adb.runWithTimeout(2, deviceArgs(args));
        } catch (IOException ignored) {
        } catch (InterruptedException e) {
            interrupted = true;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private final class VideoInput extends FilterInputStream {
        private final ScrcpyDecoder decoder;
        private long lastActivity = SystemClock.elapsedRealtime();
        private boolean streaming;

        VideoInput(InputStream input, ScrcpyDecoder decoder) {
            super(input);
            this.decoder = decoder;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            // Retry a timed-out read at the same offset so a partial packet is never lost.
            while (!isCancelled()) {
                try {
                    int count = in.read(bytes, offset, length);
                    lastActivity = SystemClock.elapsedRealtime();
                    return count;
                } catch (SocketTimeoutException idle) {
                    if (!streaming) throw idle;
                    decoder.drain();
                    if (SystemClock.elapsedRealtime() - lastActivity < 4000) continue;
                    // Static screens may stop producing frames. Check the actual transport.
                    try {
                        checkTransport();
                        lastActivity = SystemClock.elapsedRealtime();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Video stream interrupted", e);
                    }
                }
            }
            throw new IOException("Video stream closed");
        }
    }

    private static final class ServerOutput extends Thread {
        private final InputStream input;
        volatile String lastLine = "";

        ServerOutput(InputStream input) {
            super("ScrcpyServerOutput");
            this.input = input;
            setDaemon(true);
        }

        @Override
        public void run() {
            try (InputStream in = new BufferedInputStream(input)) {
                StringBuilder line = new StringBuilder();
                int value;
                while ((value = in.read()) != -1) {
                    if (value == '\n') {
                        if (line.length() > 0) lastLine = line.toString().trim();
                        line.setLength(0);
                    } else if (line.length() < 512) {
                        line.append((char) value);
                    }
                }
                if (line.length() > 0) lastLine = line.toString().trim();
            } catch (IOException ignored) {
                // Closing the ADB shell also closes its output.
            }
        }
    }
}
