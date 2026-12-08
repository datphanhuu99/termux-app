package com.termux.app.display;

/** Android KeyEvent key codes, kept numeric so this mapping is platform independent. */
public final class DesktopKeys {
    private DesktopKeys() {}
    // Values from android.view.KeyEvent.
    private static final int KEYCODE_1 = 8, KEYCODE_2 = 9, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20,
        KEYCODE_C = 31, KEYCODE_V = 50, KEYCODE_X = 52, KEYCODE_TAB = 61, KEYCODE_ENTER = 66,
        KEYCODE_DEL = 67, KEYCODE_FORWARD_DEL = 112, KEYCODE_F2 = 132;
    public enum Action { NONE, COPY, CUT, PASTE, DELETE, RENAME, OPEN, UP_DIR,
        NEXT_SESSION, PREV_SESSION, FOCUS_PANE_1, FOCUS_PANE_2, SELECT_NEXT, SELECT_PREV }
    public static Action map(int keyCode, boolean ctrl, boolean alt, boolean shift, boolean terminalFocused) {
        if (ctrl && !alt && keyCode == KEYCODE_TAB) return shift ? Action.PREV_SESSION : Action.NEXT_SESSION;
        if (alt && !ctrl && keyCode == KEYCODE_1) return Action.FOCUS_PANE_1;
        if (alt && !ctrl && keyCode == KEYCODE_2) return Action.FOCUS_PANE_2;
        if (terminalFocused) return Action.NONE;
        if (ctrl && !alt) {
            if (keyCode == KEYCODE_C) return Action.COPY;
            if (keyCode == KEYCODE_X) return Action.CUT;
            if (keyCode == KEYCODE_V) return Action.PASTE;
        }
        if (ctrl || alt) return Action.NONE;
        switch (keyCode) {
            case KEYCODE_FORWARD_DEL: return Action.DELETE;
            case KEYCODE_F2: return Action.RENAME;
            case KEYCODE_ENTER: return Action.OPEN;
            case KEYCODE_DEL: return Action.UP_DIR;
            case KEYCODE_DPAD_DOWN: return Action.SELECT_NEXT;
            case KEYCODE_DPAD_UP: return Action.SELECT_PREV;
            default: return Action.NONE;
        }
    }
}
