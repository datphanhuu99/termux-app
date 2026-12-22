package com.termux.app.home;

import android.app.Application;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class RecentSessionsTest {
    @Test
    public void remembersTheLastChosenSessionPerHostAndDropsOldHistory() {
        Context context = RuntimeEnvironment.getApplication();
        RecentSessions.preferences(context).edit().putString("recent_sessions", "[[\"a\",\"b\",\"\",false]]").commit();
        assertNull(RecentSessions.lastSession(context, "host-a"));

        RecentSessions.rememberSession(context, "host-a", "work");
        RecentSessions.rememberSession(context, "host-b", "main");
        RecentSessions.rememberSession(context, "host-a", "build");

        assertEquals("build", RecentSessions.lastSession(context, "host-a"));
        assertEquals("main", RecentSessions.lastSession(context, "host-b"));
        assertFalse(RecentSessions.preferences(context).contains("recent_sessions"));
    }
}
