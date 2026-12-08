package com.termux.app.display;

import java.util.List;
import com.termux.app.ssh.SshHost;

public interface DesktopHost {
    List<String> getSessionTitles();
    int getCurrentSessionIndex();
    void selectSession(int index);
    List<SshHost> getSshHosts();
    void onDesktopItemPlaceholder(String what);
}
