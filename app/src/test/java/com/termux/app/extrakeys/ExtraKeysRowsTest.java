package com.termux.app.extrakeys;

import static org.junit.Assert.*;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class ExtraKeysRowsTest {

    private ExtraKeysRows rows(String json) throws JSONException {
        return ExtraKeysRows.parse(json);
    }

    @Test
    public void roundTripKeepsStoredFormat() throws Exception {
        String json = "[[\"ESC\",{\"key\":\"F1\",\"display\":\"Fn\"}],[\"TAB\"]]";
        assertEquals(json, rows(json).toJson(true).toString());
    }

    @Test(expected = JSONException.class)
    public void missingLayoutIsRejected() throws Exception {
        ExtraKeysRows.parse(null);
    }

    @Test
    public void rowsAreAddedUpToTheLimitAndRemovedWhileOneRemains() throws Exception {
        ExtraKeysRows r = rows("[[\"A\"]]");
        assertFalse(r.canRemoveRow());
        assertFalse(r.removeRow(0));
        while (r.canAddRow()) assertTrue(r.addRow());
        assertEquals(ExtraKeysLayout.MAX_ROWS, r.rowCount());
        assertFalse(r.addRow());
        assertTrue(r.removeRow(1));
        assertEquals(ExtraKeysLayout.MAX_ROWS - 1, r.rowCount());
    }

    @Test
    public void rowsSwapWithNeighbourOnly() throws Exception {
        ExtraKeysRows r = rows("[[\"A\"],[\"B\"]]");
        assertFalse(r.moveRow(0, -1));
        assertTrue(r.moveRow(0, 1));
        assertEquals("[[\"B\"],[\"A\"]]", r.toJson(true).toString());
    }

    @Test
    public void keysMoveWithinAndAcrossRows() throws Exception {
        ExtraKeysRows r = rows("[[\"A\",\"B\",\"C\"],[\"D\"]]");
        r.moveKey(0, 0, 0, 2);
        assertEquals("[[\"B\",\"C\",\"A\"],[\"D\"]]", r.toJson(true).toString());
        r.moveKey(0, 1, 1, 0);
        assertEquals("[[\"B\",\"A\"],[\"C\",\"D\"]]", r.toJson(true).toString());
        r.moveKey(0, 0, 1, 99);
        assertEquals("[[\"A\"],[\"C\",\"D\",\"B\"]]", r.toJson(true).toString());
    }

    @Test
    public void keysAreInsertedReplacedRemovedAndNudged() throws Exception {
        ExtraKeysRows r = rows("[[\"A\",\"B\"]]");
        r.insertKey(0, 2, "C");
        r.replaceKey(0, 0, "Z");
        assertEquals("B", r.removeKey(0, 1));
        assertTrue(r.nudgeKey(0, 0, 1));
        assertFalse(r.nudgeKey(0, 1, 1));
        assertEquals("[[\"C\",\"Z\"]]", r.toJson(true).toString());
    }

    @Test
    public void savingDropsEmptyRowsButDraftKeepsThem() throws Exception {
        ExtraKeysRows r = rows("[[\"A\"],[]]");
        assertEquals("[[\"A\"],[]]", r.toJson(false).toString());
        assertEquals("[[\"A\"]]", r.toJson(true).toString());
        r.removeKey(0, 0);
        assertEquals("[[]]", r.toJson(true).toString());
    }

    @Test
    public void labelsUseIconsForToolbarActionsAndArrowsForCursorKeys() {
        assertEquals("", ExtraKeyLabels.cellText(ExtraKeysLayout.KEEP_SCREEN_KEY));
        assertNotEquals(0, ExtraKeyLabels.icon(ExtraKeysLayout.TABS_KEY));
        assertEquals("↑", ExtraKeyLabels.cellText("UP"));
        assertEquals("ESC", ExtraKeyLabels.cellText("ESC"));
        assertEquals(0, ExtraKeyLabels.icon("ESC"));
    }
}
