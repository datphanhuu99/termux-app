package com.termux.app.display;

/** Geometry of the desktop sidebar and panes, in root coordinates. */
public final class DesktopLayout {
    public static final int NONE = -2, SIDEBAR = -1, PANE_LEFT = 0, PANE_RIGHT = 1;
    private final int sidebar, width, height;
    private final boolean split;
    public DesktopLayout(int sidebarWidthPx, int totalWidthPx, int totalHeightPx, boolean split) {
        width = Math.max(0, totalWidthPx); height = Math.max(0, totalHeightPx);
        sidebar = Math.max(0, Math.min(sidebarWidthPx, width)); this.split = split;
    }
    public int paneAt(float x, float y) {
        if (Float.isNaN(x) || Float.isNaN(y) || x < 0 || y < 0 || x >= width || y >= height) return NONE;
        if (x < sidebar) return SIDEBAR;
        return split && x >= sidebar + (width - sidebar) / 2f ? PANE_RIGHT : PANE_LEFT;
    }
    public float[] paneBounds(int pane) {
        float middle = sidebar + (width - sidebar) / 2f;
        if (pane == SIDEBAR) return new float[]{0, 0, sidebar, height};
        if (pane == PANE_LEFT) return new float[]{sidebar, 0, split ? middle : width, height};
        if (pane == PANE_RIGHT && split) return new float[]{middle, 0, width, height};
        return new float[]{0, 0, 0, 0};
    }
    public static String parseCastMode(String value) { return "terminal".equals(value) ? "terminal" : "desktop"; }
}
