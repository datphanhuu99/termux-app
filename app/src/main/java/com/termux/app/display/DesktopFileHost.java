package com.termux.app.display;

import com.termux.app.ssh.SshHost;
import java.util.List;
import java.util.function.Consumer;

public interface DesktopFileHost {
    void askText(int titleRes, String initial, Consumer<String> ok);
    void openDownload(SshHost host, List<String> paths);
    boolean runUpload(SshHost host, List<String> localPaths, String remoteDir);
    void toast(String msg);
}
