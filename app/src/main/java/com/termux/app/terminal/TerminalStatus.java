package com.termux.app.terminal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** In-process status shared by transfers and the foreground terminal UI. */
public final class TerminalStatus {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final MutableLiveData<Map<String, TerminalStatus>> STATUSES =
        new MutableLiveData<>(new LinkedHashMap<>());

    final int title;
    final int percent;
    final String detail;
    final boolean error;
    final boolean dismissible;
    final int actionLabel;
    final Consumer<Context> action;

    TerminalStatus(int title, int percent, String detail, boolean error) {
        this(title, percent, detail, error, error, 0, null);
    }

    private TerminalStatus(int title, int percent, String detail, boolean error,
                           boolean dismissible, int actionLabel, Consumer<Context> action) {
        this.title = title;
        this.percent = percent;
        this.detail = detail;
        this.error = error;
        this.dismissible = dismissible;
        this.actionLabel = actionLabel;
        this.action = action;
    }

    public static void progress(String key, int title, int percent, String detail) {
        publish(key, new TerminalStatus(title, percent, detail, false));
    }

    /** Progress that stays non-dismissible but offers an action (e.g. cancel) in its details dialog. */
    public static void progress(String key, int title, int percent, String detail,
                                int actionLabel, Consumer<Context> action) {
        publish(key, new TerminalStatus(title, percent, detail, false, false, actionLabel, action));
    }

    public static void error(String key, int title, String detail) {
        error(key, title, detail, 0, null);
    }

    public static void error(String key, int title, String detail, int actionLabel, Consumer<Context> action) {
        publish(key, new TerminalStatus(title, -1, detail, true, true, actionLabel, action));
    }

    static void pendingError(String key, int title, String detail) {
        // Still dismissible: the follow-up publisher may never run (session killed, app restarted).
        publish(key, new TerminalStatus(title, -1, detail, true, true, 0, null));
    }

    public static void clear(String key) {
        publish(key, null);
    }

    private static void publish(String key, TerminalStatus status) {
        Runnable update = () -> {
            Map<String, TerminalStatus> current = STATUSES.getValue();
            TerminalStatus previous = current.get(key);
            if (previous == status || (previous != null && status != null
                && previous.title == status.title && previous.percent == status.percent
                && previous.error == status.error && previous.dismissible == status.dismissible
                && Objects.equals(previous.detail, status.detail)
                && previous.actionLabel == status.actionLabel && previous.action == status.action)) return;
            Map<String, TerminalStatus> next = new LinkedHashMap<>(current);
            if (status == null) next.remove(key);
            else next.put(key, status);
            STATUSES.setValue(next);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) update.run();
        else MAIN.post(update);
    }
}
