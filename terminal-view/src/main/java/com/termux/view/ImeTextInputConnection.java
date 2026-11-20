package com.termux.view;

import android.text.Editable;
import android.text.Selection;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputMethodManager;

/**
 * Experimental editable context for IMEs such as Gboard Vietnamese. The terminal cursor remains
 * at the end of this context; edits inside it rewrite its suffix. Navigation/control input must
 * reset the context because terminal applications, not this Editable, own their cursor.
 */
final class ImeTextInputConnection extends BaseInputConnection {
    interface TerminalWriter {
        /** False if modifiers/shortcuts changed the text, invalidating the editable context. */
        boolean write(String text);
    }

    private static final int MAX_CONTEXT_LENGTH = 1024;
    private final View mView;
    private final TerminalWriter mWriter;
    private final ImeTextBuffer mBuffer = new ImeTextBuffer();
    private int mBatchDepth;
    private boolean mClosed;

    ImeTextInputConnection(View view, TerminalWriter writer) {
        super(view, true);
        mView = view;
        mWriter = writer;
        getEditable();
    }

    @Override
    public boolean beginBatchEdit() {
        if (mClosed) return false;
        mBatchDepth++;
        return true;
    }

    @Override
    public boolean endBatchEdit() {
        if (mClosed || mBatchDepth == 0) return false;
        if (--mBatchDepth == 0) syncToTerminal();
        return mBatchDepth > 0;
    }

    @Override
    public boolean commitText(CharSequence text, int newCursorPosition) {
        return !mClosed && super.commitText(text, newCursorPosition);
    }

    @Override
    public boolean setComposingText(CharSequence text, int newCursorPosition) {
        return !mClosed && super.setComposingText(text, newCursorPosition);
    }

    @Override
    public boolean finishComposingText() {
        return !mClosed && super.finishComposingText();
    }

    @Override
    public boolean setComposingRegion(int start, int end) {
        return !mClosed && super.setComposingRegion(start, end);
    }

    @Override
    public boolean setSelection(int start, int end) {
        if (mClosed) return false;
        boolean result = super.setSelection(start, end);
        if (mBatchDepth == 0) updateSelection();
        return result;
    }

    @Override
    public boolean deleteSurroundingText(int beforeLength, int afterLength) {
        if (mClosed || beforeLength < 0 || afterLength < 0) return false;
        if (getEditable().length() == 0 && afterLength == 0) {
            // An explicit backspace at the context boundary still belongs to the terminal.
            for (int i = 0; i < beforeLength; i++) mWriter.write("\u007f");
            return true;
        }
        return super.deleteSurroundingText(beforeLength, afterLength);
    }

    @Override
    public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
        if (mClosed || beforeLength < 0 || afterLength < 0) return false;
        Editable content = getEditable();
        if (content.length() == 0) return deleteSurroundingText(beforeLength, afterLength);
        int start = Selection.getSelectionStart(content);
        int end = Selection.getSelectionEnd(content);
        if (start < 0 || end < 0) return false;
        int left = Math.min(start, end);
        int right = Math.max(start, end);
        int before = Math.min(beforeLength, Character.codePointCount(content, 0, left));
        int after = Math.min(afterLength, Character.codePointCount(content, right, content.length()));
        int leftBoundary = Character.offsetByCodePoints(content, left, -before);
        int rightBoundary = Character.offsetByCodePoints(content, right, after);
        return deleteSurroundingText(left - leftBoundary, rightBoundary - right);
    }

    @Override
    public boolean sendKeyEvent(KeyEvent event) {
        if (mClosed) return false;
        if (event.getKeyCode() == KeyEvent.KEYCODE_DEL && getEditable().length() > 0) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                // Remove composing spans first so BaseInputConnection deletes at the cursor.
                super.finishComposingText();
                return deleteSurroundingTextInCodePoints(1, 0);
            }
            return true;
        }
        return super.sendKeyEvent(event);
    }

    @Override
    public boolean performEditorAction(int actionCode) {
        if (mClosed) return false;
        syncToTerminal();
        resetContext();
        mWriter.write("\r");
        return true;
    }

    @Override
    public void closeConnection() {
        // In particular, never send a stale batch into a newly selected shell session.
        mClosed = true;
        resetContext();
        if (android.os.Build.VERSION.SDK_INT >= 24) super.closeConnection();
    }

    void resetContext() {
        mBuffer.reset();
        Editable content = getEditable();
        removeComposingSpans(content);
        content.clear();
        Selection.setSelection(content, 0);
        if (!mClosed) updateSelection();
    }

    private void syncToTerminal() {
        Editable content = getEditable();
        String delta = mBuffer.update(content);
        boolean contextValid = delta.isEmpty() || mWriter.write(delta);
        // Do not retain command lines, newlines, shortcuts or arbitrarily large pastes as context.
        boolean boundary = content.length() > MAX_CONTEXT_LENGTH;
        for (int i = 0; i < content.length() && !boundary; i++) {
            boundary = Character.isISOControl(content.charAt(i));
        }
        if (!contextValid || boundary) resetContext();
        else updateSelection();
    }

    private void updateSelection() {
        InputMethodManager manager = (InputMethodManager)
            mView.getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (manager == null) return;
        Editable content = getEditable();
        manager.updateSelection(mView, Selection.getSelectionStart(content),
            Selection.getSelectionEnd(content), getComposingSpanStart(content),
            getComposingSpanEnd(content));
    }
}
