package com.termux.view;

import java.text.Normalizer;

/** Tracks only IME input already sent at the terminal cursor, never terminal output. */
final class ImeTextBuffer {
    private String mSentText = "";

    /** Rewrite the changed suffix using terminal backspace (DEL), without replaying the prefix. */
    String update(CharSequence editable) {
        // Vietnamese IMEs may supply precomposed letters or base letters with combining marks.
        String text = Normalizer.normalize(editable, Normalizer.Form.NFC);
        int common = 0;
        while (common < mSentText.length() && common < text.length()) {
            int oldCodePoint = mSentText.codePointAt(common);
            if (oldCodePoint != text.codePointAt(common)) break;
            common += Character.charCount(oldCodePoint);
        }

        StringBuilder delta = new StringBuilder();
        int deletions = mSentText.codePointCount(common, mSentText.length());
        for (int i = 0; i < deletions; i++) delta.append('\u007f');
        delta.append(text, common, text.length());
        mSentText = text;
        return delta.toString();
    }

    void reset() {
        mSentText = "";
    }
}
