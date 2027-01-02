package com.termux.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;
import com.termux.terminal.WcWidth;

/**
 * Renderer of a {@link TerminalEmulator} into a {@link Canvas}.
 * <p/>
 * Saves font metrics, so needs to be recreated each time the typeface or font size changes.
 */
public final class TerminalRenderer {

    final int mTextSize;
    final Typeface mTypeface;
    private final Paint mTextPaint = new Paint();
    private final TerminalChatHighlight mChatHighlight = new TerminalChatHighlight();

    /** The width of a single mono spaced character obtained by {@link Paint#measureText(String)} on a single 'X'. */
    final float mFontWidth;
    /** The {@link Paint#getFontSpacing()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    final int mFontLineSpacing;
    /** The {@link Paint#ascent()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    private final int mFontAscent;
    /** The {@link #mFontLineSpacing} + {@link #mFontAscent}. */
    final int mFontLineSpacingAndAscent;

    /** Per-row display lists (API 29+); typed as Object so older runtimes never load {@link TerminalRowCache}. */
    private Object mRowCache;
    /** Pre-shaped ASCII glyphs (API 31+), typed as Object for the same reason as {@link #mRowCache}. */
    private final Object mAsciiGlyphs;
    private TerminalEmulator mFrameEmulator;
    private int[] mFramePalette;
    private int mFrameColumns;
    private boolean mFrameReverseVideo;
    private int mFrameCursorShape;
    private boolean mFrameDetectLinks;
    private boolean mFrameHighlightChat;

    private final float[] asciiMeasures = new float[127];
    private final boolean[] asciiWidthMismatch = new boolean[127];
    private static final int NON_ASCII_CACHE_SIZE = 1024;
    private static final int NON_ASCII_CACHE_MASK = NON_ASCII_CACHE_SIZE - 1;
    private final int[] mNonAsciiMeasureKeys = new int[NON_ASCII_CACHE_SIZE];
    private final float[] mNonAsciiMeasureValues = new float[NON_ASCII_CACHE_SIZE];

    public TerminalRenderer(int textSize, Typeface typeface) {
        mTextSize = textSize;
        mTypeface = typeface;

        mTextPaint.setTypeface(typeface);
        mTextPaint.setAntiAlias(true);
        mTextPaint.setTextSize(textSize);

        mFontLineSpacing = (int) Math.ceil(mTextPaint.getFontSpacing());
        mFontAscent = (int) Math.ceil(mTextPaint.ascent());
        mFontLineSpacingAndAscent = mFontLineSpacing + mFontAscent;
        mFontWidth = mTextPaint.measureText("X");

        StringBuilder sb = new StringBuilder(" ");
        for (int i = 0; i < asciiMeasures.length; i++) {
            sb.setCharAt(0, (char) i);
            float w = mTextPaint.measureText(sb, 0, 1);
            asciiMeasures[i] = w;
            int wc = (i >= 32 && i < 127) ? 1 : WcWidth.width(i);
            asciiWidthMismatch[i] = Math.abs(w / mFontWidth - wc) > 0.01;
        }
        mAsciiGlyphs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? TerminalAsciiGlyphs.create(mTextPaint, mFontWidth) : null;
    }

    /** Render the terminal to a canvas with at a specified row scroll, and an optional rectangular selection. */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow,
                             int selectionY1, int selectionY2, int selectionX1, int selectionX2) {
        render(mEmulator, canvas, topRow, selectionY1, selectionY2, selectionX1, selectionX2, null);
    }

    final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow,
                      int selectionY1, int selectionY2, int selectionX1, int selectionX2,
                      TerminalViewClient client) {
        final boolean reverseVideo = mEmulator.isReverseVideo();
        final int endRow = topRow + mEmulator.mRows;
        final int columns = mEmulator.mColumns;
        final int cursorCol = mEmulator.getCursorCol();
        final int cursorRow = mEmulator.getCursorRow();
        final boolean cursorVisible = mEmulator.shouldCursorBeVisible();
        final TerminalBuffer screen = mEmulator.getScreen();
        final int[] palette = mEmulator.mColors.mCurrentColors;

        if (reverseVideo)
            canvas.drawColor(palette[TextStyle.COLOR_INDEX_FOREGROUND], PorterDuff.Mode.SRC);

        mFrameEmulator = mEmulator;
        mFramePalette = palette;
        mFrameColumns = columns;
        mFrameReverseVideo = reverseVideo;
        mFrameCursorShape = mEmulator.getCursorStyle();
        mFrameDetectLinks = client != null && client.shouldDetectTerminalLinks() && !mEmulator.isMouseTrackingActive();
        mFrameHighlightChat = !reverseVideo && client != null && client.shouldHighlightTerminalChat();

        // Reverse video repaints the whole background first, so it keeps the direct path.
        final TerminalRowCache rowCache = reverseVideo ? null : rowCacheFor(canvas);
        final int rowWidth = (int) Math.ceil(columns * mFontWidth) + 1;
        final int rowBaseline = mFontLineSpacingAndAscent + mFontLineSpacing;
        final int rowHeight = rowBaseline + mFontLineSpacing;
        if (rowCache != null) {
            rowCache.beginFrame(palette, columns, frameKey());
        }

        int heightOffset = mFontLineSpacingAndAscent;
        for (int row = topRow; row < endRow; row++) {
            heightOffset += mFontLineSpacing;

            final int cursorX = (row == cursorRow && cursorVisible) ? cursorCol : -1;
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1) selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : mEmulator.mColumns;
            }

            TerminalRow lineObject = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row));
            if (rowCache != null && !lineObject.mHasTerminalBitmap && !(mFrameDetectLinks && lineObject.hasLinks())) {
                rowCache.drawRow(canvas, lineObject, heightOffset - rowBaseline, rowWidth, rowHeight, rowBaseline,
                    cursorX, selx1, selx2, this::paintRow);
            } else {
                paintRow(canvas, lineObject, heightOffset, cursorX, selx1, selx2);
            }
        }
        if (rowCache != null) rowCache.endFrame(mEmulator.mRows);
        mFrameEmulator = null;
    }

    private TerminalRowCache rowCacheFor(Canvas canvas) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !canvas.isHardwareAccelerated()) return null;
        if (mRowCache == null) mRowCache = new TerminalRowCache();
        return (TerminalRowCache) mRowCache;
    }

    /** Packs the per-frame flags that change how every row is painted. */
    private int frameKey() {
        return mFrameCursorShape | (mFrameDetectLinks ? 0x100 : 0) | (mFrameHighlightChat ? 0x200 : 0);
    }

    /** Paints one terminal row with its text baseline at {@code baseline}. */
    private void paintRow(Canvas canvas, TerminalRow lineObject, int baseline, int cursorX, int selx1, int selx2) {
        final int columns = mFrameColumns;
        final int[] palette = mFramePalette;
        final boolean reverseVideo = mFrameReverseVideo;
        final int cursorShape = mFrameCursorShape;
        final boolean detectLinks = mFrameDetectLinks;
        final boolean highlightChat = mFrameHighlightChat;
        final char[] line = lineObject.mText;
        final int charsUsedInLine = lineObject.getSpaceUsed();

        if (highlightChat) mChatHighlight.scan(line, charsUsedInLine);
        final boolean promptRow = highlightChat && mChatHighlight.isPrompt();

        long lastRunStyle = 0;
        int lastRunHighlight = 0;
        boolean lastRunInsideLink = false;
        boolean lastRunInsideCursor = false;
        boolean lastRunInsideSelection = false;
        int lastRunStartColumn = -1;
        int lastRunStartIndex = 0;
        boolean lastRunFontWidthMismatch = false;
        int currentCharIndex = 0;
        float measuredWidthForRun = 0.f;

        for (int column = 0; column < columns; ) {
            final char charAtIndex = line[currentCharIndex];
            final boolean charIsHighsurrogate = Character.isHighSurrogate(charAtIndex);
            final int charsForCodePoint = charIsHighsurrogate ? 2 : 1;
            final int codePoint = charIsHighsurrogate ? Character.toCodePoint(charAtIndex, line[currentCharIndex + 1]) : charAtIndex;
            final long style = lineObject.getStyle(column);
            if (TextStyle.isTerminalBitmap(style)) {
                Bitmap bitmap = mFrameEmulator.getScreen().getSixelBitmap(style);
                if (bitmap != null) {
                    float left = column * mFontWidth;
                    float top = baseline - mFontLineSpacing;
                    Rect bitmapSrcRect = mFrameEmulator.getScreen().getSixelRect(style);
                    RectF bitmapDestRect = new RectF(left, top, left + mFontWidth, top + mFontLineSpacing);
                    canvas.drawBitmap(bitmap, bitmapSrcRect, bitmapDestRect, null);
                }
                column += 1;
                measuredWidthForRun = 0.f;
                lastRunStyle = 0;
                lastRunHighlight = 0;
                lastRunInsideCursor = false;
                lastRunInsideLink = false;
                lastRunStartColumn = column + 1;
                lastRunStartIndex = currentCharIndex;
                lastRunFontWidthMismatch = false;
                currentCharIndex += charsForCodePoint;
                continue;
            }
            final boolean isPrintableAscii = codePoint >= 32 && codePoint < 127;
            final int codePointWcWidth = isPrintableAscii ? 1 : WcWidth.width(codePoint);
            final boolean insideCursor = (cursorX == column || (codePointWcWidth == 2 && cursorX == column + 1));
            final boolean insideSelection = column >= selx1 && column <= selx2;

            // Plain-text links are found only on tap (TerminalView); scanning every row with regexes
            // on each frame cost CPU/battery while output streams. OSC 8 links are a cheap cell lookup.
            final boolean insideLink = detectLinks && lineObject.getLink(column) != null;

            int chatColor = highlightChat ? mChatHighlight.colorAt(currentCharIndex) : 0;
            if (insideLink && chatColor == 0) chatColor = TerminalChatHighlight.ACCENT;
            if (chatColor != 0 && !TerminalChatHighlight.canTint(TextStyle.decodeForeColor(style),
                TextStyle.COLOR_INDEX_FOREGROUND, TextStyle.decodeEffect(style),
                reverseVideo || insideCursor || insideSelection)) {
                chatColor = 0;
            }

            // Check if the measured text width for this code point is not the same as that expected by wcwidth().
            // This could happen for some fonts which are not truly monospace, or for more exotic characters such as
            // smileys which android font renders as wide.
            // If this is detected, we draw this code point scaled to match what wcwidth() expects.
            final float measuredCodePointWidth;
            final boolean fontWidthMismatch;
            if (codePoint < asciiMeasures.length) {
                measuredCodePointWidth = asciiMeasures[codePoint];
                fontWidthMismatch = asciiWidthMismatch[codePoint];
            } else {
                measuredCodePointWidth = measureNonAsciiCodePoint(codePoint, line, currentCharIndex, charsForCodePoint);
                fontWidthMismatch = Math.abs(measuredCodePointWidth / mFontWidth - codePointWcWidth) > 0.01;
            }

            if (style != lastRunStyle || insideCursor != lastRunInsideCursor || insideSelection != lastRunInsideSelection || insideLink != lastRunInsideLink
                || chatColor != lastRunHighlight || fontWidthMismatch || lastRunFontWidthMismatch) {
                if (column == 0 || column == lastRunStartColumn) {
                    // Skip first column as there is nothing to draw, just record the current style.
                } else {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int cursorColor = lastRunInsideCursor ? palette[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertCursorTextColor = false;
                    if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                        invertCursorTextColor = true;
                    }
                    drawTextRun(canvas, line, palette, baseline, lastRunStartColumn, columnWidthSinceLastRun,
                        lastRunStartIndex, charsSinceLastRun, measuredWidthForRun,
                        cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor, lastRunInsideSelection,
                        lastRunInsideLink && !lastRunInsideCursor && !lastRunInsideSelection,
                        lastRunHighlight, promptRow && !lastRunInsideCursor && !lastRunInsideSelection);
                }
                measuredWidthForRun = 0.f;
                lastRunStyle = style;
                lastRunHighlight = chatColor;
                lastRunInsideCursor = insideCursor;
                lastRunInsideSelection = insideSelection;
                lastRunInsideLink = insideLink;
                lastRunStartColumn = column;
                lastRunStartIndex = currentCharIndex;
                lastRunFontWidthMismatch = fontWidthMismatch;
            }
            measuredWidthForRun += measuredCodePointWidth;
            column += codePointWcWidth;
            currentCharIndex += charsForCodePoint;
            while (currentCharIndex < charsUsedInLine) {
                char nextChar = line[currentCharIndex];
                if (nextChar >= 32 && nextChar < 127) break;
                if (WcWidth.width(line, currentCharIndex) > 0) break;
                // Eat combining chars so that they are treated as part of the last non-combining code point,
                // instead of e.g. being considered inside the cursor in the next run.
                currentCharIndex += Character.isHighSurrogate(nextChar) ? 2 : 1;
            }
        }

        final int columnWidthSinceLastRun = columns - lastRunStartColumn;
        final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
        int cursorColor = lastRunInsideCursor ? palette[TextStyle.COLOR_INDEX_CURSOR] : 0;
        boolean invertCursorTextColor = false;
        if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
            invertCursorTextColor = true;
        }
        drawTextRun(canvas, line, palette, baseline, lastRunStartColumn, columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
            measuredWidthForRun, cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor, lastRunInsideSelection,
            lastRunInsideLink && !lastRunInsideCursor && !lastRunInsideSelection,
            lastRunHighlight, promptRow && !lastRunInsideCursor && !lastRunInsideSelection);
    }

    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn, int runWidthColumns,
                             int startCharIndex, int runWidthChars, float mes, int cursor, int cursorStyle,
                             long textStyle, boolean reverseVideo, boolean selected, boolean link, int chatColor,
                             boolean promptBackground) {
        int foreColor = TextStyle.decodeForeColor(textStyle);
        final int effect = TextStyle.decodeEffect(textStyle);
        int backColor = TextStyle.decodeBackColor(textStyle);
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        final boolean underline = (effect & TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0;
        final boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        final boolean strikeThrough = (effect & TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0;
        final boolean dim = (effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0;

        if (chatColor != 0) foreColor = chatColor;
        if (promptBackground && TerminalChatHighlight.canTint(backColor, TextStyle.COLOR_INDEX_BACKGROUND,
            effect, reverseVideo)) {
            backColor = TerminalChatHighlight.PROMPT_BACKGROUND;
        }

        if ((foreColor & 0xff000000) != 0xff000000) {
            // Let bold have bright colors if applicable (one of the first 8):
            if (bold && foreColor >= 0 && foreColor < 8) foreColor += 8;
            foreColor = palette[foreColor];
        }

        if ((backColor & 0xff000000) != 0xff000000) {
            backColor = palette[backColor];
        }

        // Reverse video here if _one and only one_ of the reverse flags are set:
        final boolean reverseVideoHere = reverseVideo ^ (effect & (TextStyle.CHARACTER_ATTRIBUTE_INVERSE)) != 0;
        if (reverseVideoHere) {
            int tmp = foreColor;
            foreColor = backColor;
            backColor = tmp;
        }
        if (selected) {
            foreColor = 0xff1e1e2e;
            backColor = 0xff89b4fa;
        }

        float left = startColumn * mFontWidth;
        float right = left + runWidthColumns * mFontWidth;

        mes = mes / mFontWidth;
        boolean savedMatrix = false;
        if (Math.abs(mes - runWidthColumns) > 0.01) {
            canvas.save();
            canvas.scale(runWidthColumns / mes, 1.f);
            left *= mes / runWidthColumns;
            right *= mes / runWidthColumns;
            savedMatrix = true;
        }

        if (selected || backColor != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
            // Only draw non-default background.
            mTextPaint.setColor(backColor);
            canvas.drawRect(left, y - mFontLineSpacingAndAscent + mFontAscent, right, y, mTextPaint);
        }

        if (cursor != 0 && !selected) {
            mTextPaint.setColor(cursor);
            float cursorHeight = mFontLineSpacingAndAscent - mFontAscent;
            if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE) cursorHeight /= 4.f;
            else if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR) right -= (((right - left) * 3) / 4.f);
            canvas.drawRect(left, y - cursorHeight, right, y, mTextPaint);
        }

        if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0
            && (underline || link || strikeThrough || !isAllSpaces(text, startCharIndex, runWidthChars))) {
            if (dim && !selected) {
                int red = (0xFF & (foreColor >> 16));
                int green = (0xFF & (foreColor >> 8));
                int blue = (0xFF & foreColor);
                // Dim color handling used by libvte which in turn took it from xterm
                // (https://bug735245.bugzilla-attachments.gnome.org/attachment.cgi?id=284267):
                red = red * 2 / 3;
                green = green * 2 / 3;
                blue = blue * 2 / 3;
                foreColor = 0xFF000000 + (red << 16) + (green << 8) + blue;
            }

            mTextPaint.setFakeBoldText(bold);
            mTextPaint.setUnderlineText(underline || link);
            mTextPaint.setTextSkewX(italic ? -0.35f : 0.f);
            mTextPaint.setStrikeThruText(strikeThrough);
            mTextPaint.setColor(foreColor);

            // The text alignment is the default Paint.Align.LEFT.
            final Object asciiGlyphs = mAsciiGlyphs;
            if (asciiGlyphs != null && !savedMatrix && !bold && !italic && !underline && !link && !strikeThrough
                && runWidthChars == runWidthColumns && TerminalAsciiGlyphs.isPrintableAscii(text, startCharIndex, runWidthChars)) {
                ((TerminalAsciiGlyphs) asciiGlyphs).draw(canvas, text, startCharIndex, runWidthChars, left,
                    y - mFontLineSpacingAndAscent, mTextPaint);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                canvas.drawTextRun(text, startCharIndex, runWidthChars, startCharIndex, runWidthChars, left, y - mFontLineSpacingAndAscent, false, mTextPaint);
            } else {
                canvas.drawText(text, startCharIndex, runWidthChars, left, y - mFontLineSpacingAndAscent, mTextPaint);
            }
        }

        if (savedMatrix) canvas.restore();
    }

    private float measureNonAsciiCodePoint(int codePoint, char[] line, int index, int count) {
        int slot = ((codePoint * 0x9E3779B9) >>> 22) & NON_ASCII_CACHE_MASK;
        if (mNonAsciiMeasureKeys[slot] == codePoint) {
            return mNonAsciiMeasureValues[slot];
        }
        float width = mTextPaint.measureText(line, index, count);
        mNonAsciiMeasureKeys[slot] = codePoint;
        mNonAsciiMeasureValues[slot] = width;
        return width;
    }

    private static boolean isAllSpaces(char[] text, int start, int count) {
        int end = start + count;
        for (int i = start; i < end; i++) {
            if (text[i] != ' ') return false;
        }
        return true;
    }

    public float getFontWidth() {
        return mFontWidth;
    }

    public int getFontLineSpacing() {
        return mFontLineSpacing;
    }
}
