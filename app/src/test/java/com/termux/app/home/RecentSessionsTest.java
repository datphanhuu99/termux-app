package com.termux.app.home;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class RecentSessionsTest {
    @Test
    public void revisitingSessionMovesItToFrontAndUpdatesItsName() {
        List<RecentSessions.Entry> entries = new ArrayList<>();
        RecentSessions.remember(entries, new RecentSessions.Entry("one", "First", "", false));
        RecentSessions.remember(entries, new RecentSessions.Entry("two", "Second", "", false));
        RecentSessions.remember(entries, new RecentSessions.Entry("one", "Renamed", "", false));

        assertEquals(2, entries.size());
        assertEquals("Renamed", entries.get(0).name);
        assertEquals("two", entries.get(1).handle);
    }

    @Test
    public void oldestSessionIsDroppedWhenHistoryIsFull() {
        List<RecentSessions.Entry> entries = new ArrayList<>();
        for (int i = 0; i <= RecentSessions.LIMIT; i++) {
            RecentSessions.remember(entries, new RecentSessions.Entry("id" + i, "Local", "", false));
        }

        assertEquals(RecentSessions.LIMIT, entries.size());
        assertEquals("id" + RecentSessions.LIMIT, entries.get(0).handle);
        assertEquals("id1", entries.get(RecentSessions.LIMIT - 1).handle);
    }
}
