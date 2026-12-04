package com.termux.view;

import com.termux.terminal.TextStyle;

import java.nio.CharBuffer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Classifies a screen row without modifying the terminal buffer or its styles. */
final class TerminalChatHighlight {
    static final int ACCENT = 0xff89b4fa;
    static final int ERROR = 0xfff38ba8;
    static final int PROMPT_BACKGROUND = 0xff30303b;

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

    private final Matcher errors = ERRORS.matcher("");
    // Let the command pattern see indentation or a prompt marker before its matching region.
    private final Matcher tokens = TOKENS.matcher("").useTransparentBounds(true);
    private boolean prompt;
    private boolean error;
    private boolean hasToken;

    void scan(char[] text, int length) {
        int start = 0;
        while (start < length && text[start] == ' ') start++;
        prompt = start < length && (text[start] == '❯'
            || (text[start] == '>' && start + 1 < length && text[start + 1] == ' '));
        hasToken = false;
        error = false;
        if (start == length) return;
        while (length > start && text[length - 1] == ' ') length--;

        CharBuffer row = CharBuffer.wrap(text, 0, length);
        error = !prompt && errors.reset(row).find();
        if (!error) {
            // Anchor command matching after the prompt marker while retaining row-relative offsets.
            if (prompt) {
                start++;
                while (start < length && text[start] == ' ') start++;
            }
            hasToken = tokens.reset(row).region(start, length).find();
        }
    }

    boolean isPrompt() {
        return prompt;
    }

    /** Called with monotonically increasing UTF-16 offsets for the current row. */
    int colorAt(int offset) {
        if (error) return ERROR;
        while (hasToken && offset >= tokens.end()) hasToken = tokens.find();
        return hasToken && offset >= tokens.start() ? ACCENT : 0;
    }

    static boolean canTint(int color, int defaultIndex, int effect, boolean interactive) {
        return color == defaultIndex && !interactive && (effect & TextStyle.CHARACTER_ATTRIBUTE_INVERSE) == 0;
    }
}
