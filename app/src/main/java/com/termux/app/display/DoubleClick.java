package com.termux.app.display;

import java.util.Objects;

public final class DoubleClick {
    private Object item;
    private long time;
    private boolean pending;
    public boolean onClick(Object next, long nowMs) {
        if (pending && Objects.equals(item, next) && nowMs >= time && nowMs - time <= 400) {
            pending = false;
            item = null;
            return true;
        }
        item = next;
        time = nowMs;
        pending = true;
        return false;
    }
}
