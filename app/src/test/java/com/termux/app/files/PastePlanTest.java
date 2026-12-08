package com.termux.app.files;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PastePlanTest {
    @Test public void choosesTransferForEachMachinePair() {
        assertEquals(PastePlan.Kind.SAME_MACHINE, PastePlan.decide("a", true, "a", true));
        assertEquals(PastePlan.Kind.DOWNLOAD, PastePlan.decide("a", true, "local", false));
        assertEquals(PastePlan.Kind.UPLOAD, PastePlan.decide("local", false, "a", true));
        assertEquals(PastePlan.Kind.CROSS_HOST, PastePlan.decide("a", true, "b", true));
    }
}
