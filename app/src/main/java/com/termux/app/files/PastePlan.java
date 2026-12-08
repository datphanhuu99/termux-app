package com.termux.app.files;

public final class PastePlan {
    public enum Kind { SAME_MACHINE, DOWNLOAD, UPLOAD, CROSS_HOST }
    private PastePlan() {}
    public static Kind decide(String clipKey, boolean clipRemote, String targetKey, boolean targetRemote) {
        if (clipKey.equals(targetKey)) return Kind.SAME_MACHINE;
        if (clipRemote && !targetRemote) return Kind.DOWNLOAD;
        if (clipRemote) return Kind.CROSS_HOST;
        return Kind.UPLOAD;
    }
}
