package com.termux.app.home;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** TMX-83: what the SSH host picker lists and when it can be skipped. Pure logic, unit tested. */
final class HostPickerModel {

    private HostPickerModel() {}

    /** Server sessions that are not already open here; the last chosen one first. */
    static List<String> otherRemoteSessions(@Nullable Collection<String> remote, Collection<String> open,
                                            @Nullable String lastChosen) {
        List<String> result = new ArrayList<>();
        if (remote == null) return result;
        for (String name : remote) {
            if (name == null || name.isEmpty() || open.contains(name) || result.contains(name)) continue;
            if (name.equals(lastChosen)) result.add(0, name);
            else result.add(name);
        }
        return result;
    }

    /**
     * Go straight into the only open session when the server has nothing else to offer.
     * {@code remote} is null while it is unknown (still loading or unreachable): then keep the picker.
     */
    static boolean skipPicker(int openCount, @Nullable Collection<String> remote, Collection<String> open,
                              @Nullable String lastChosen) {
        return openCount == 1 && remote != null && otherRemoteSessions(remote, open, lastChosen).isEmpty();
    }

    /** Name proposed for "+ new session": the host default unless it is already open. */
    static String suggestedNewName(String defaultName, Collection<String> open, @Nullable Collection<String> remote) {
        if (!open.contains(defaultName) && (remote == null || !remote.contains(defaultName))) return defaultName;
        for (int i = 2; ; i++) {
            String name = defaultName + i;
            if (!open.contains(name) && (remote == null || !remote.contains(name))) return name;
        }
    }
}
