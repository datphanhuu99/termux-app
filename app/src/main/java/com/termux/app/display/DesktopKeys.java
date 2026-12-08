package com.termux.app.display;

/** Android KeyEvent key codes, kept numeric so this mapping is platform independent. */
public final class DesktopKeys {
    private DesktopKeys() {}
    // KeyEvent: 1=8, 2=9, up=19, down=20, C=31, V=50, X=52,
    // tab=61, enter=66, backspace=67, forward delete=112, F2=132.
    public enum Action { NONE, COPY, CUT, PASTE, DELETE, RENAME, OPEN, UP_DIR,
        NEXT_SESSION, PREV_SESSION, FOCUS_PANE_1, FOCUS_PANE_2, SELECT_NEXT, SELECT_PREV }
    public static Action map(int keyCode, boolean ctrl, boolean alt, boolean shift, boolean terminalFocused) {
        if (ctrl && !alt && keyCode == 61) return shift ? Action.PREV_SESSION : Action.NEXT_SESSION;
        if (alt && !ctrl && keyCode == 8) return Action.FOCUS_PANE_1;
        if (alt && !ctrl && keyCode == 9) return Action.FOCUS_PANE_2;
        if (terminalFocused) return Action.NONE;
        if (ctrl && !alt) {
            if (keyCode == 31) return Action.COPY;
            if (keyCode == 52) return Action.CUT;
            if (keyCode == 50) return Action.PASTE;
        }
        if (ctrl || alt) return Action.NONE;
        switch (keyCode) {
            case 112: return Action.DELETE;
            case 132: return Action.RENAME;
            case 66: return Action.OPEN;
            case 67: return Action.UP_DIR;
            case 20: return Action.SELECT_NEXT;
            case 19: return Action.SELECT_PREV;
            default: return Action.NONE;
        }
    }
}
