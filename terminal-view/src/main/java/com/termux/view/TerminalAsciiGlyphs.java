package com.termux.view;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.fonts.Font;
import android.graphics.text.PositionedGlyphs;
import android.graphics.text.TextRunShaper;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

/**
 * Pre-shaped glyph ids for printable ASCII so plain runs can be drawn on the cell grid with
 * {@link Canvas#drawGlyphs} instead of being re-shaped by minikin every time a row changes.
 * Only built when every printable ASCII char maps to exactly one glyph of one font with the
 * grid advance; otherwise callers keep the regular text path.
 */
@RequiresApi(31)
final class TerminalAsciiGlyphs {

    private static final char FIRST = 32;
    private static final char LAST = 126;

    private final int[] mGlyphIds = new int[LAST + 1];
    private final Font mFont;
    private final float mFontWidth;
    private int[] mRunGlyphs = new int[256];
    private float[] mRunPositions = new float[512];

    private TerminalAsciiGlyphs(Font font, float fontWidth) {
        mFont = font;
        mFontWidth = fontWidth;
    }

    @Nullable
    static TerminalAsciiGlyphs create(Paint paint, float fontWidth) {
        char[] text = new char[1];
        Font font = null;
        int[] ids = new int[LAST + 1];
        for (char c = FIRST; c <= LAST; c++) {
            text[0] = c;
            PositionedGlyphs glyphs = TextRunShaper.shapeTextRun(text, 0, 1, 0, 1, 0f, 0f, false, paint);
            if (glyphs.glyphCount() != 1) return null;
            if (Math.abs(glyphs.getAdvance() - fontWidth) > 0.01f) return null;
            Font glyphFont = glyphs.getFont(0);
            if (font == null) font = glyphFont;
            else if (glyphFont != font && !glyphFont.equals(font)) return null;
            ids[c] = glyphs.getGlyphId(0);
        }
        if (font == null) return null;
        TerminalAsciiGlyphs result = new TerminalAsciiGlyphs(font, fontWidth);
        System.arraycopy(ids, 0, result.mGlyphIds, 0, ids.length);
        return result;
    }

    /** Whether text[start, start + count) is printable ASCII, i.e. one char per column. */
    static boolean isPrintableAscii(char[] text, int start, int count) {
        final int end = start + count;
        for (int i = start; i < end; i++) {
            char c = text[i];
            if (c < FIRST || c > LAST) return false;
        }
        return true;
    }

    /** Draws a printable ASCII run with one glyph per column starting at x = left; spaces are skipped. */
    void draw(Canvas canvas, char[] text, int start, int count, float left, float baseline, Paint paint) {
        if (mRunGlyphs.length < count) {
            mRunGlyphs = new int[count];
            mRunPositions = new float[count * 2];
        }
        int glyphs = 0;
        for (int i = 0; i < count; i++) {
            char c = text[start + i];
            if (c == ' ') continue;
            mRunGlyphs[glyphs] = mGlyphIds[c];
            mRunPositions[glyphs * 2] = left + i * mFontWidth;
            mRunPositions[glyphs * 2 + 1] = baseline;
            glyphs++;
        }
        if (glyphs > 0) canvas.drawGlyphs(mRunGlyphs, 0, mRunPositions, 0, glyphs, mFont, paint);
    }
}
