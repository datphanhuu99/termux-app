package com.termux.app.extrakeys;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.terminal.TerminalStatusBar;
import com.termux.app.terminal.io.TerminalToolbarViewPager;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.terminal.io.TerminalExtraKeys;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class ShortcutBarTest {

    @Test
    public void textPreservesWhitespaceAndAddsEnterOnlyWhenRequested() throws Exception {
        ExtraKeyButton[] keys = layout("[[{text:'  echo à  '},"
            + "{text:'ENTER', display:'Literal', appendEnter:true}]]").getMatrix()[0];

        assertEquals("  echo à  ", keys[0].getTextToSend());
        assertEquals("ENTER\r", keys[1].getTextToSend());
        assertEquals("Literal", keys[1].getDisplay());
    }

    @Test
    public void comboAppliesControlOnlyToTheNextKey() throws Exception {
        List<String> sent = new ArrayList<>();
        TerminalView terminal = new TerminalView(RuntimeEnvironment.getApplication(), null);
        TerminalExtraKeys dispatcher = new TerminalExtraKeys(terminal) {
            @Override
            protected void onTerminalExtraKeyButtonClick(View view, String key, boolean ctrl,
                                                          boolean alt, boolean shift, boolean fn) {
                sent.add((ctrl ? "CTRL " : "") + key);
            }
        };
        ExtraKeyButton combo = layout("[[{macro:'CTRL b %', display:'Split'}]]").getMatrix()[0][0];

        dispatcher.onExtraKeyButtonClick(null, combo, null);

        assertEquals(Arrays.asList("CTRL b", "%"), sent);
    }

    @Test
    public void allCapsPreferenceAppliesToKeysButPreservesCommandCase() throws Exception {
        ContextThemeWrapper context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        View toolbar = LayoutInflater.from(context)
            .inflate(R.layout.view_terminal_toolbar_extra_keys, null);
        ExtraKeysView keys = toolbar.findViewById(R.id.terminal_toolbar_extra_keys);
        keys.setButtonTextAllCaps(true);
        keys.reload(layout("[['a',{text:'ls -a'}]]"), 48);

        assertEquals("A", displayedText((Button) keys.getChildAt(0)));
        assertEquals("ls -a", displayedText((Button) keys.getChildAt(1)));
    }

    private CharSequence displayedText(Button button) {
        return button.getTransformationMethod().getTransformation(button.getText(), button).toString();
    }

    @Test
    public void toolbarActionsScrollWithTheOtherKeysAndGestureReflectsItsState() throws Exception {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        ContextThemeWrapper context = new ContextThemeWrapper(activity,
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        TerminalView terminal = new TerminalView(context, null);
        ReflectionHelpers.setField(activity, "mTerminalView", terminal);
        ReflectionHelpers.setField(activity, "mProperties", TermuxAppSharedProperties.init(activity));
        View toolbar = LayoutInflater.from(context)
            .inflate(R.layout.view_terminal_toolbar_extra_keys, null);
        HorizontalScrollView scroll = toolbar.findViewById(R.id.terminal_toolbar_extra_keys_scroll);
        ExtraKeysView keys = scroll.findViewById(R.id.terminal_toolbar_extra_keys);
        activity.setExtraKeysView(keys);
        TermuxTerminalExtraKeys client = new TermuxTerminalExtraKeys(activity, terminal, null, null);
        keys.setExtraKeysViewClient(client);
        ExtraKeysInfo shortcuts = layout("[['F1','F2','F3','F4','F5','F6','F7','F8','F9','MENU','ATTACH','GESTURE']]");
        keys.reload(shortcuts, 48);
        toolbar.measure(View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY));
        toolbar.layout(0, 0, 240, 48);

        assertEquals(240, scroll.getWidth());
        MaterialButton attachmentButton = (MaterialButton) keys.getChildAt(10);
        MaterialButton gestureButton = (MaterialButton) keys.getChildAt(11);
        assertNotNull(attachmentButton.getIcon());
        assertNotNull(gestureButton.getIcon());
        assertEquals(context.getString(R.string.attachment_pick), attachmentButton.getContentDescription());
        assertEquals(keys.getChildAt(0).getWidth(), attachmentButton.getWidth());
        assertEquals(keys.getChildAt(0).getWidth(), gestureButton.getWidth());
        assertEquals(keys.getChildAt(0).getHeight(), attachmentButton.getHeight());
        assertEquals(keys.getChildAt(0).getHeight(), gestureButton.getHeight());
        assertTrue(scroll.canScrollHorizontally(1));
        float density = context.getResources().getDisplayMetrics().density;
        View firstKey = keys.getChildAt(0);
        assertEquals(48, firstKey.getHeight());
        assertTrue(firstKey.getWidth() < Math.round(48 * density));
        assertEquals(0, firstKey.getPaddingLeft());
        assertEquals(0, firstKey.getPaddingTop());
        scroll.scrollTo(keys.getWidth(), 0);
        assertTrue(scroll.canScrollHorizontally(-1));
        assertFalse(scroll.canScrollHorizontally(1));

        assertFalse(gestureButton.isSelected());
        gestureButton.performClick();
        assertTrue(terminal.isNavigationGestureEnabled());
        assertTrue(gestureButton.isSelected());
        InsetDrawable background = (InsetDrawable) gestureButton.getBackground();
        GradientDrawable activeShape = (GradientDrawable) background.getDrawable().getCurrent();
        assertEquals(ContextCompat.getColor(context, R.color.terminal_ui_accent_container),
            activeShape.getColor().getDefaultColor());
        assertEquals(context.getString(R.string.action_disable_navigation_gestures), gestureButton.getContentDescription());

        keys.reload(shortcuts, 48);
        gestureButton = (MaterialButton) keys.getChildAt(11);
        assertTrue(gestureButton.isSelected());
        client.setNavigationGestureEnabled(false);
        assertFalse(gestureButton.isSelected());
        assertFalse(terminal.isNavigationGestureEnabled());
        background = (InsetDrawable) gestureButton.getBackground();
        GradientDrawable idleShape = (GradientDrawable) background.getDrawable().getCurrent();
        assertEquals(ContextCompat.getColor(context, R.color.terminal_ui_card), idleShape.getColor().getDefaultColor());
        assertTrue(activeShape.getCornerRadius() > idleShape.getCornerRadius());
    }

    @Test
    public void keepScreenShortcutTogglesPreferenceAndSelectedState() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        View content = LayoutInflater.from(activity).inflate(R.layout.activity_termux, null);
        activity.getWindow().setContentView(content);
        TerminalView terminal = content.findViewById(R.id.terminal_view);
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(activity);
        assertNotNull(preferences);
        preferences.setKeepScreenOn(false);
        ReflectionHelpers.setField(activity, "mPreferences", preferences);
        ReflectionHelpers.setField(activity, "mTerminalView", terminal);
        ReflectionHelpers.setField(activity, "mProperties", TermuxAppSharedProperties.init(activity));
        ReflectionHelpers.setField(activity, "mScreenPowerForeground", true);
        ReflectionHelpers.setField(activity, "mTerminalStatusBar", new TerminalStatusBar(activity));
        ReflectionHelpers.setField(activity, "mTermuxTerminalExtraKeys",
            new TermuxTerminalExtraKeys(activity, terminal, null, null));
        ReflectionHelpers.setField(activity, "mTerminalToolbarDefaultHeight", 48f);
        FrameLayout toolbar = new FrameLayout(activity);
        ((ViewGroup) content).addView(toolbar);
        new TerminalToolbarViewPager.PageAdapter(activity, null).instantiateItem(toolbar, 0);
        ViewGroup keys = toolbar.findViewById(R.id.terminal_toolbar_extra_keys);
        View screenButton = null;
        String description = activity.getString(R.string.action_toggle_keep_screen_on);
        for (int i = 0; i < keys.getChildCount(); i++)
            if (description.contentEquals(String.valueOf(keys.getChildAt(i).getContentDescription()))) screenButton = keys.getChildAt(i);
        assertNotNull(screenButton);
        try {
            assertFalse(screenButton.isSelected());
            assertTrue(screenButton.performClick());
            assertTrue(preferences.shouldKeepScreenOn());
            assertTrue(screenButton.isSelected());
            assertTrue(activity.isKeepScreenOnRequested());

            assertTrue(screenButton.performClick());
            assertFalse(preferences.shouldKeepScreenOn());
            assertFalse(screenButton.isSelected());
            assertFalse(activity.isKeepScreenOnRequested());
        } finally {
            preferences.setKeepScreenOn(false);
        }
    }

    private ExtraKeysInfo layout(String json) throws Exception {
        return new ExtraKeysInfo(json, "default", ExtraKeysConstants.CONTROL_CHARS_ALIASES);
    }
}
