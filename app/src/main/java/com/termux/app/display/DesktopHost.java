package com.termux.app.display;

import java.util.List;
import com.termux.app.ssh.SshHost;

public interface DesktopHost {
    List<String> getSessionTitles();
    int getCurrentSessionIndex();
    void selectSession(int index);
    /** Stable handle of the session at {@code index}, resolved again by {@link #selectSessionHandle}. */
    default Object getSessionHandle(int index) { return index; }
    default void selectSessionHandle(Object handle) { if (handle instanceof Integer) selectSession((Integer) handle); }
    List<SshHost> getSshHosts();
    void onDesktopItemPlaceholder(String what);
}
