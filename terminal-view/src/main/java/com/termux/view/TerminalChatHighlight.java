package com.termux.view;

import com.termux.terminal.TextStyle;

import java.nio.CharBuffer;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Classifies a screen row without modifying the terminal buffer or its styles. */
final class TerminalChatHighlight {
    static final int ACCENT = 0xff89b4fa;
    static final int ERROR = 0xfff38ba8;
    static final int PROMPT_BACKGROUND = 0xff30303b;

    private static final int CACHE_SIZE = 128;
    private static final int CACHE_MASK = CACHE_SIZE - 1;
    private static final int[] EMPTY_SPANS = new int[0];

    private static final Pattern ERRORS = Pattern.compile("(?:^|(?<=[\\s(\\[]))(?:[Ee]rror:|FAILED\\b|Traceback\\b)");
    private static final Pattern TOKENS = Pattern.compile(
        "^[ \\t]*(?:\\$[ \\t]+\\S.*"
            + "|(?:git|npm|npx|python3?|pip3?|docker|ssh|curl|gradle|adb|pkg|apt|ls|cd|cat|(?<=[ \\t❯])make)(?:[ \\t]+\\S.*)?$"
            + "|pwd(?:[ \\t]+-[LP]+)?$)"
            + "|\\x60[^\\x60\\r\\n]++\\x60"
            + "|\\b[a-zA-Z][a-zA-Z0-9+.-]{0,15}://[^\\s<>\"'\\x60]*[^\\s<>\"'\\x60.,;!?)]"
            + "|(?<![\\w./-])(?=[\\w.~-]|/[\\w.~-])(?:[\\w.~-]*+/)++(?:[\\w.~-]*[\\w~-])?"
            + "|(?<![\\w.])(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?!\\w|\\.[0-9])"
            + "|(?<![\\w:])(?:(?:[0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}"
            + "|(?:(?:[0-9a-fA-F]{1,4}:){0,6}[0-9a-fA-F]{1,4})?::(?:[0-9a-fA-F]{1,4}(?::[0-9a-fA-F]{1,4}){0,6})?)(?![\\w:])"
            + "|\\b[\\w-]++\\.(?:java|kt|py|js|ts|sh|xml|json|md|txt|ya?ml|properties|gradle)\\b");

    private static final class RowCacheEntry {
        int hash;
        int length;
        char[] chars;
        boolean prompt;
        boolean error;
        int[] tokenSpans;
    }

    private final Matcher errors = ERRORS.matcher("");
    // Let the command pattern see indentation or a prompt marker before its matching region.
    private final Matcher tokens = TOKENS.matcher("").useTransparentBounds(true);
    private final RowCacheEntry[] cache = new RowCacheEntry[CACHE_SIZE];
    private int[] spanScratch = new int[16];

    private boolean prompt;
    private boolean error;
    private int[] activeSpans = EMPTY_SPANS;
    private int spanCursor;

    void scan(char[] text, int length) {
        int start = 0;
        while (start < length && text[start] == ' ') start++;
        prompt = start < length && (text[start] == '❯'
            || (text[start] == '>' && start + 1 < length && text[start + 1] == ' '));
        error = false;
        activeSpans = EMPTY_SPANS;
        spanCursor = 0;
        if (start == length) return;
        while (length > start && text[length - 1] == ' ') length--;

        int hash = hashChars(text, length);
        int slot = hash & CACHE_MASK;
        RowCacheEntry entry = cache[slot];
        if (entry != null && entry.hash == hash && entry.length == length && charsMatch(entry.chars, text, length)) {
            prompt = entry.prompt;
            error = entry.error;
            activeSpans = entry.tokenSpans;
            return;
        }

        CharBuffer row = CharBuffer.wrap(text, 0, length);
        error = !prompt && errors.reset(row).find();
        int[] spans = EMPTY_SPANS;
        if (!error) {
            // Anchor command matching after the prompt marker while retaining row-relative offsets.
            int tokenStart = start;
            if (prompt) {
                tokenStart++;
                while (tokenStart < length && text[tokenStart] == ' ') tokenStart++;
            }
            if (tokens.reset(row).region(tokenStart, length).find()) {
                int count = 0;
                do {
                    if (count + 2 > spanScratch.length) {
                        spanScratch = Arrays.copyOf(spanScratch, spanScratch.length * 2);
                    }
                    spanScratch[count++] = tokens.start();
                    spanScratch[count++] = tokens.end();
                } while (tokens.find());
                spans = Arrays.copyOf(spanScratch, count);
            }
        }
        activeSpans = spans;

        if (entry == null) {
            entry = new RowCacheEntry();
            cache[slot] = entry;
        }
        if (entry.chars == null || entry.chars.length < length) {
            entry.chars = new char[length];
        }
        System.arraycopy(text, 0, entry.chars, 0, length);
        entry.hash = hash;
        entry.length = length;
        entry.prompt = prompt;
        entry.error = error;
        entry.tokenSpans = spans;
    }

    boolean isPrompt() {
        return prompt;
    }

    /** Called with monotonically increasing UTF-16 offsets for the current row. */
    int colorAt(int offset) {
        if (error) return ERROR;
        int len = activeSpans.length;
        while (spanCursor < len && offset >= activeSpans[spanCursor + 1]) {
            spanCursor += 2;
        }
        return (spanCursor < len && offset >= activeSpans[spanCursor]) ? ACCENT : 0;
    }

    static boolean canTint(int color, int defaultIndex, int effect, boolean interactive) {
        return color == defaultIndex && !interactive && (effect & TextStyle.CHARACTER_ATTRIBUTE_INVERSE) == 0;
    }

    private static int hashChars(char[] text, int length) {
        int h = 0x811c9dc5;
        for (int i = 0; i < length; i++) {
            h ^= text[i];
            h *= 0x01000193;
        }
        return h;
    }

    private static boolean charsMatch(char[] cached, char[] text, int length) {
        for (int i = 0; i < length; i++) {
            if (cached[i] != text[i]) return false;
        }
        return true;
    }
}
