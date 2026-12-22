package com.termux.app.home;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HostPickerModelTest {
    private static final List<String> NONE = Collections.emptyList();

    @Test
    public void otherSessionsSkipOpenOnesAndPutTheLastChosenFirst() {
        assertEquals(Arrays.asList("build", "main", "logs"), HostPickerModel.otherRemoteSessions(
            Arrays.asList("main", "work", "build", "logs", "main"), Collections.singletonList("work"), "build"));
        assertEquals(NONE, HostPickerModel.otherRemoteSessions(null, NONE, "main"));
    }

    @Test
    public void skipOnlyWithOneOpenSessionAndNothingElseOnTheServer() {
        List<String> open = Collections.singletonList("main");
        assertTrue(HostPickerModel.skipPicker(1, Collections.singletonList("main"), open, null));
        assertTrue(HostPickerModel.skipPicker(1, NONE, open, null));
        assertFalse(HostPickerModel.skipPicker(1, Arrays.asList("main", "work"), open, null));
        assertFalse(HostPickerModel.skipPicker(0, NONE, NONE, null));
        assertFalse(HostPickerModel.skipPicker(2, Arrays.asList("main", "b"), Arrays.asList("main", "b"), null));
        // Unknown server list (offline / still loading): keep the picker.
        assertFalse(HostPickerModel.skipPicker(1, null, open, null));
    }

    @Test
    public void suggestedNameAvoidsOpenAndServerSessions() {
        assertEquals("main", HostPickerModel.suggestedNewName("main", NONE, null));
        assertEquals("main2", HostPickerModel.suggestedNewName("main", Collections.singletonList("main"), null));
        assertEquals("main3", HostPickerModel.suggestedNewName("main", Collections.singletonList("main"),
            Collections.singletonList("main2")));
    }
}
