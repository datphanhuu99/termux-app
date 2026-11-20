package com.termux.view;

import android.text.Selection;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class ImeTextInputConnectionTest {
    private final StringBuilder output = new StringBuilder();
    private ImeTextInputConnection connection;

    @Before
    public void setUp() {
        connection = new ImeTextInputConnection(new View(RuntimeEnvironment.getApplication()), text -> {
            output.append(text);
            return true;
        });
    }

    @Test
    public void committedLetterCanBeReplacedWithoutLosingContext() {
        connection.commitText("a", 1);
        assertEquals("a", connection.getTextBeforeCursor(10, 0).toString());
        connection.setSelection(0, 1);
        connection.commitText("á", 1);
        assertEquals("a\u007fá", output.toString());
        connection.finishComposingText();
        assertEquals("a\u007fá", output.toString());
    }

    @Test
    public void composingUpdatesAreVisibleAndCommitIsNotDuplicated() {
        connection.setComposingText("a", 1);
        connection.setComposingText("ă", 1);
        connection.setComposingText("ắ", 1);
        connection.commitText("ắ", 1);
        assertEquals("a\u007fă\u007fắ", output.toString());
        assertEquals("ắ", connection.getEditable().toString());
    }

    @Test
    public void gboardDeleteThenReplaceBatchProducesOneDelta() {
        connection.commitText("a", 1);
        connection.beginBatchEdit();
        connection.deleteSurroundingText(1, 0);
        connection.commitText("ấ", 1);
        assertEquals("a", output.toString());
        connection.endBatchEdit();
        assertEquals("a\u007fấ", output.toString());
    }

    @Test
    public void backspaceKeyAndSupplementaryCharactersStayInSync() {
        connection.commitText("á😀", 1);
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
        assertEquals("á😀\u007f", output.toString());
        assertEquals("á", connection.getEditable().toString());
    }

    @Test
    public void enterAndNavigationResetPreventRewritingEarlierInput() {
        connection.commitText("cũ", 1);
        connection.performEditorAction(EditorInfo.IME_ACTION_UNSPECIFIED);
        assertEquals("", connection.getEditable().toString());
        connection.commitText("mới", 1);
        connection.resetContext();
        connection.commitText("a", 1);
        assertEquals("cũ\rmớia", output.toString());
    }

    @Test
    public void newlineCommitClearsEditableContext() {
        connection.commitText("a\n", 1);
        assertEquals("", connection.getEditable().toString());
        connection.commitText("b", 1);
        assertEquals("a\nb", output.toString());
    }

    @Test
    public void selectionCanReplaceAnEarlierLetterInTheCurrentContext() {
        connection.commitText("tieng", 1);
        connection.setSelection(2, 3);
        connection.commitText("ế", 1);
        assertEquals("tieng\u007f\u007f\u007fếng", output.toString());
        assertEquals(3, Selection.getSelectionEnd(connection.getEditable()));
    }

    @Test
    public void closingConnectionDiscardsUnsentBatchAndRejectsFurtherInput() {
        connection.beginBatchEdit();
        connection.commitText("old session", 1);
        connection.closeConnection();
        assertFalse(connection.commitText("wrong session", 1));
        connection.endBatchEdit();
        assertEquals("", output.toString());
    }
}
