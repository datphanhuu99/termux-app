package com.termux.app.remote;

final class RemoteVideoSettings {
    static final int MAX_SIZE = 4096;
    static final int MAX_BITRATE_KBPS = 50000;
    static final int MAX_FPS = 120;
    static final RemoteVideoSettings DEFAULT = new RemoteVideoSettings(1024, 4000, 30);

    final int size;
    final int bitrateKbps;
    final int fps;

    RemoteVideoSettings(int size, int bitrateKbps, int fps) {
        this.size = size;
        this.bitrateKbps = bitrateKbps;
        this.fps = fps;
    }
}
