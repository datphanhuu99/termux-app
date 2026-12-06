package com.termux.app.remote;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.view.Surface;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class ScrcpyDecoder implements Closeable {
    interface Listener {
        void videoSize(int width, int height);
        void firstFrame();
        void stats(double fps, double latencyMs);
    }

    private static final String AVC = MediaFormat.MIMETYPE_VIDEO_AVC;
    private final Surface surface;
    private final Listener listener;
    private final MediaCodec.BufferInfo output = new MediaCodec.BufferInfo();
    private final Map<Long, Long> receivedAt = new LinkedHashMap<>();
    private MediaCodec codec;
    private boolean adaptive;
    private byte[] configuration;
    private boolean configPending;
    private volatile boolean renderAllowed = true;
    private boolean rendered;
    private long periodStartNs = SystemClock.elapsedRealtimeNanos();
    private int frameCount;
    private int latencySamples;
    private long latencySumNs;

    ScrcpyDecoder(Surface surface, Listener listener) {
        this.surface = surface;
        this.listener = listener;
    }

    void start(int width, int height, int maxSize) throws IOException {
        codec = MediaCodec.createDecoderByType(AVC);
        MediaCodecInfo.CodecCapabilities capabilities = codec.getCodecInfo().getCapabilitiesForType(AVC);
        int bound = Math.max(maxSize, Math.max(width, height));
        adaptive = capabilities.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback)
            && capabilities.getVideoCapabilities().isSizeSupported(bound, bound);
        MediaFormat format = MediaFormat.createVideoFormat(AVC, width, height);
        if (adaptive) {
            format.setInteger(MediaFormat.KEY_MAX_WIDTH, bound);
            format.setInteger(MediaFormat.KEY_MAX_HEIGHT, bound);
        }
        codec.configure(format, surface, null, 0);
        codec.start();
        listener.videoSize(width, height);
    }

    void decode(ScrcpyVideoStream.Packet packet) throws IOException, InterruptedException {
        long arrival = SystemClock.elapsedRealtimeNanos();
        if (packet.config) {
            if (Arrays.equals(configuration, packet.data)) return;
            if (!adaptive && configuration != null) {
                // A non-adaptive decoder needs a fresh header with the new dimensions.
                throw new IOException("Video format changed");
            }
            if (configuration == null) {
                queue(packet, null, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
            } else {
                configPending = true;
            }
            configuration = packet.data;
            return;
        }
        if (configPending && !packet.keyFrame) return;
        // Android adaptive playback requires the new parameter sets and IDR in one input buffer.
        queue(packet, configPending ? configuration : null, 0);
        configPending = false;
        if (receivedAt.size() >= 120) receivedAt.remove(receivedAt.keySet().iterator().next());
        receivedAt.put(packet.ptsUs, arrival);
        drain();
    }

    private void queue(ScrcpyVideoStream.Packet packet, byte[] prefix, int flags)
        throws IOException, InterruptedException {
        long deadline = SystemClock.elapsedRealtime() + 2000;
        while (renderAllowed && !Thread.currentThread().isInterrupted()
            && SystemClock.elapsedRealtime() < deadline) {
            drain();
            int index = codec.dequeueInputBuffer(10000);
            if (index < 0) continue;
            ByteBuffer buffer = codec.getInputBuffer(index);
            int size = packet.data.length + (prefix == null ? 0 : prefix.length);
            if (buffer == null || size > buffer.remaining()) {
                throw new IOException("H.264 packet exceeds decoder buffer");
            }
            if (prefix != null) buffer.put(prefix);
            buffer.put(packet.data);
            codec.queueInputBuffer(index, 0, size, packet.ptsUs, flags);
            return;
        }
        if (!renderAllowed || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        throw new IOException("H.264 decoder stalled");
    }

    void drain() {
        if (codec == null) return;
        while (!Thread.currentThread().isInterrupted()) {
            int index = codec.dequeueOutputBuffer(output, 0);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                updateSize(codec.getOutputFormat());
            } else if (index >= 0) {
                releaseOutput(index);
            } else if (index != MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                break;
            }
        }
        long now = SystemClock.elapsedRealtimeNanos();
        if (rendered && now - periodStartNs >= TimeUnit.SECONDS.toNanos(1)) {
            double fps = frameCount * 1e9 / (now - periodStartNs);
            double latency = latencySamples == 0 ? Double.NaN : latencySumNs / (latencySamples * 1e6);
            listener.stats(fps, latency);
            periodStartNs = now;
            frameCount = 0;
            latencySamples = 0;
            latencySumNs = 0;
        }
    }

    private synchronized void releaseOutput(int index) {
        boolean frame = renderAllowed && output.size > 0;
        codec.releaseOutputBuffer(index, frame);
        if (frame) recordFrame();
    }

    synchronized void stopRendering() {
        renderAllowed = false;
    }

    private void updateSize(MediaFormat format) {
        int width = format.getInteger(MediaFormat.KEY_WIDTH);
        int height = format.getInteger(MediaFormat.KEY_HEIGHT);
        if (format.containsKey("crop-left") && format.containsKey("crop-right")) {
            width = format.getInteger("crop-right") - format.getInteger("crop-left") + 1;
        }
        if (format.containsKey("crop-top") && format.containsKey("crop-bottom")) {
            height = format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1;
        }
        if (width > 0 && height > 0) listener.videoSize(width, height);
    }

    private void recordFrame() {
        long now = SystemClock.elapsedRealtimeNanos();
        if (!rendered) {
            rendered = true;
            periodStartNs = now;
            listener.firstFrame();
        }
        Long arrival = receivedAt.remove(output.presentationTimeUs);
        if (arrival != null) {
            latencySamples++;
            latencySumNs += now - arrival;
        }
        frameCount++;
    }

    @Override
    public void close() {
        if (codec != null) codec.release();
    }
}
