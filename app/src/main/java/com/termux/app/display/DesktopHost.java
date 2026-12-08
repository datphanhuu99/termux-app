package com.termux.app.display;

import java.util.List;

public interface DesktopHost {
    List<String> getSessionTitles();
    int getCurrentSessionIndex();
    void selectSession(int index);
    List<String> getSshHostNames();
    void onDesktopItemPlaceholder(String what);
}
