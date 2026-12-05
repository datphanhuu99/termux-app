package com.termux.app.display;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ExternalDisplayStateTest {

    @Test
    public void selectsFirstPresentationDisplay() {
        ExternalDisplayState state = new ExternalDisplayState(8, 64, 2, 14);
        state.setAvailableDisplayIds(new int[]{7, 9});
        assertEquals(7, state.chooseDefaultDisplay());
    }

    @Test
    public void removedPresentingDisplayStopsPresentation() {
        ExternalDisplayState state = new ExternalDisplayState(8, 64, 2, 14);
        state.setAvailableDisplayIds(new int[]{7, 9});
        assertTrue(state.startPresenting(9));
        state.setAvailableDisplayIds(new int[]{7});
        assertFalse(state.isPresenting());
    }

    @Test
    public void availabilityTracksDisplayList() {
        ExternalDisplayState state = new ExternalDisplayState(8, 64, 2, 14);
        assertFalse(state.hasExternalDisplay());
        state.setAvailableDisplayIds(new int[]{4});
        assertTrue(state.hasExternalDisplay());
        state.setAvailableDisplayIds(new int[0]);
        assertFalse(state.hasExternalDisplay());
    }

    @Test
    public void textSizeChangesAreClamped() {
        ExternalDisplayState state = new ExternalDisplayState(8, 64, 2, 63);
        assertEquals(64, state.increaseTextSize());
        assertEquals(64, state.increaseTextSize());
        state.setTextSize(9);
        assertEquals(8, state.decreaseTextSize());
        assertEquals(8, state.decreaseTextSize());
    }
}
