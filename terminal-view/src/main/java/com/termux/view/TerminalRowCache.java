package com.termux.view;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;

import androidx.annotation.RequiresApi;

import com.termux.terminal.TerminalRow;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;

/**
 * Keeps one {@link RenderNode} per {@link TerminalRow}. Every frame still draws every visible row, but a row whose
 * {@link TerminalRowSnapshot} is unchanged replays its recorded display list instead of re-shaping its text on the
 * UI thread. When output scrolls, rows keep their identity in the circular buffer, so only new rows get recorded.
 */
@RequiresApi(29)
final class TerminalRowCache {

    interface RowPainter {
        void paintRow(Canvas canvas, TerminalRow row, int baseline, int cursorX, int selectionX1, int selectionX2);
    }

    private static final int EXTRA_ENTRIES = 16;

    private static final class Entry {
        final RenderNode node = new RenderNode("terminal-row");
        final TerminalRowSnapshot snapshot = new TerminalRowSnapshot();
        int frame;

        Entry() {
            node.setClipToBounds(false);
        }
    }

    private final IdentityHashMap<TerminalRow, Entry> mEntries = new IdentityHashMap<>();
    /** Evicted entries kept for rows scrolling in next, so streaming output does not allocate nodes. */
    private final ArrayDeque<Entry> mSpare = new ArrayDeque<>();
    private int[] mPalette = new int[0];
    private int mFrameKey = Integer.MIN_VALUE;
    private int mFrame;
    private int mColumns;

    /** Starts a frame; drops every recording if something that affects all rows changed. */
    void beginFrame(int[] palette, int columns, int frameKey) {
        mFrame++;
        mColumns = columns;
        if (frameKey != mFrameKey || !Arrays.equals(palette, mPalette)) {
            mFrameKey = frameKey;
            mPalette = palette.clone();
            for (Entry entry : mEntries.values()) entry.snapshot.invalidate();
        }
    }

    /** Draws a row whose band is [top, top + height) and whose recording uses {@code baseline} as text y. */
    void drawRow(Canvas canvas, TerminalRow row, int top, int width, int height, int baseline,
                 int cursorX, int selectionX1, int selectionX2, RowPainter painter) {
        Entry entry = mEntries.get(row);
        if (entry == null) {
            entry = mSpare.poll();
            if (entry == null) entry = new Entry();
            else entry.snapshot.invalidate();
            mEntries.put(row, entry);
        }
        entry.frame = mFrame;
        if (!entry.snapshot.matches(row, mColumns, cursorX, selectionX1, selectionX2)) {
            RecordingCanvas recording = entry.node.beginRecording(width, height);
            try {
                painter.paintRow(recording, row, baseline, cursorX, selectionX1, selectionX2);
            } finally {
                entry.node.endRecording();
            }
            entry.snapshot.capture(row, mColumns, cursorX, selectionX1, selectionX2);
        }
        entry.node.setPosition(0, top, width, top + height);
        canvas.drawRenderNode(entry.node);
    }

    /** Evicts rows not drawn this frame once the cache grows beyond the visible rows plus some slack.
     *  A spare keeps its last recording until reused; it is never drawn before being re-recorded. */
    void endFrame(int visibleRows) {
        if (mEntries.size() <= visibleRows * 2 + EXTRA_ENTRIES) return;
        Iterator<Entry> it = mEntries.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (entry.frame != mFrame) {
                it.remove();
                if (mSpare.size() < visibleRows) mSpare.push(entry);
                else entry.node.discardDisplayList();
            }
        }
    }
}
