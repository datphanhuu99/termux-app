package com.termux.app.terminal;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.app.home.TermuxHomeView;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession.TermuxSessionClient;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class TerminalSessionTabsTest {
    @Test
    public void keepsTabViewsAcrossSelectionRenameAndRemoval() throws Exception {
        TerminalSession first = new TerminalSession("", "", null, null, null, null);
        TerminalSession second = new TerminalSession("", "", null, null, null, null);
        TermuxSession firstItem = wrap(first);
        TermuxSession secondItem = wrap(second);
        TerminalSessionTabs bar = new TerminalSessionTabs(RuntimeEnvironment.getApplication(), null);
        TerminalSessionTabs.SelectionListener click = session -> assertSame(second, session);
        int[] actionPosition = {-1};
        TerminalSessionTabs.SessionActionsListener actions = (session, position) -> {
            assertSame(second, session);
            actionPosition[0] = position;
            return true;
        };

        bar.render(Arrays.asList(firstItem, secondItem), first, click, actions);
        LinearLayout strip = (LinearLayout) bar.getChildAt(0);
        TextView firstTab = (TextView) strip.getChildAt(0);
        TextView secondTab = (TextView) strip.getChildAt(1);
        assertTrue(bar.selectSession(second));
        assertSame(firstTab, strip.getChildAt(0));
        assertSame(secondTab, strip.getChildAt(1));
        assertFalse(firstTab.isSelected());
        assertTrue(secondTab.isSelected());
        assertTrue(secondTab.performClick());
        assertTrue(secondTab.performLongClick());
        assertEquals(1, actionPosition[0]);

        bar.render(Arrays.asList(firstItem, secondItem), second, click, actions);
        assertSame(secondTab, strip.getChildAt(1));

        second.mSessionName = "Renamed";
        bar.render(Arrays.asList(firstItem, secondItem), second, click, actions);
        assertSame(secondTab, strip.getChildAt(1));
        assertEquals("Renamed", secondTab.getText().toString());

        second.mSessionName = null;
        bar.render(Collections.singletonList(secondItem), second, click, actions);
        assertEquals(1, strip.getChildCount());
        assertSame(secondTab, strip.getChildAt(0));
        assertEquals(TermuxHomeView.sessionName(bar.getContext(), second, 1), secondTab.getText().toString());
        assertTrue(secondTab.performLongClick());
        assertEquals(0, actionPosition[0]);
    }

    @Test
    public void revealsSelectedTabAfterItsPositionChanges() throws Exception {
        TerminalSession selected = new TerminalSession("", "", null, null, null, null);
        TermuxSession selectedItem = wrap(selected);
        TermuxSession otherItem = wrap(new TerminalSession("", "", null, null, null, null));
        TerminalSessionTabs bar = new TerminalSessionTabs(RuntimeEnvironment.getApplication(), null);
        int size = Math.round(48 * bar.getResources().getDisplayMetrics().density);
        int spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY);

        bar.render(Arrays.asList(selectedItem, otherItem), selected, session -> {}, (session, index) -> false);
        bar.measure(spec, spec);
        bar.layout(0, 0, size, size);

        bar.render(Arrays.asList(otherItem, selectedItem), selected, session -> {}, (session, index) -> false);
        bar.measure(spec, spec);
        bar.layout(0, 0, size, size);

        LinearLayout strip = (LinearLayout) bar.getChildAt(0);
        assertEquals(strip.getChildAt(1).getRight(), bar.getScrollX() + bar.getWidth());
    }

    @Test
    public void updatesUnreadDotWithoutRelayout() throws Exception {
        TerminalSession current = new TerminalSession("", "", null, null, null, null);
        TerminalSession unread = new TerminalSession("", "", null, null, null, null);
        TerminalSessionTabs bar = new TerminalSessionTabs(RuntimeEnvironment.getApplication(), null);
        bar.render(Arrays.asList(wrap(current), wrap(unread)), current, ignored -> {}, (ignored, index) -> false);
        int width = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY);
        bar.measure(width, height);
        bar.layout(0, 0, 320, 48);

        LinearLayout strip = (LinearLayout) bar.getChildAt(0);
        TextView currentTab = (TextView) strip.getChildAt(0);
        TextView unreadTab = (TextView) strip.getChildAt(1);
        Drawable dot = unreadTab.getCompoundDrawablesRelative()[2];
        assertNotNull(dot);
        assertEquals(0, dot.getAlpha());

        bar.refreshSessionActivity(session -> session == unread);
        assertEquals(0, currentTab.getCompoundDrawablesRelative()[2].getAlpha());
        assertEquals(255, dot.getAlpha());
        assertFalse(unreadTab.isLayoutRequested());
        assertFalse(bar.isLayoutRequested());

        bar.clearSessionActivity(unread);
        assertEquals(0, dot.getAlpha());
        assertFalse(unreadTab.isLayoutRequested());
        assertFalse(bar.isLayoutRequested());
    }

    private static TermuxSession wrap(TerminalSession session) throws Exception {
        Constructor<TermuxSession> constructor = TermuxSession.class.getDeclaredConstructor(
            TerminalSession.class, ExecutionCommand.class, TermuxSessionClient.class, boolean.class, boolean.class);
        constructor.setAccessible(true);
        return constructor.newInstance(session, null, null, false, true);
    }
}
