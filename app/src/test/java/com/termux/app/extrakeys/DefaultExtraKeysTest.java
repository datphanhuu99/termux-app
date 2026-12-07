package com.termux.app.extrakeys;

import android.view.ContextThemeWrapper;
import android.widget.Button;

import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class DefaultExtraKeysTest {
    private ExtraKeysInfo defaults() throws Exception {
        return new ExtraKeysInfo(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS,
            TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS_STYLE,
            ExtraKeysConstants.CONTROL_CHARS_ALIASES);
    }

    @Test
    public void actualDefaultLayoutHasOneSettingsIconAndNoPageKeys() throws Exception {
        int menus = 0;
        for (ExtraKeyButton[] row : defaults().getMatrix()) {
            for (ExtraKeyButton key : row) {
                assertNotEquals("PGUP", key.getKey());
                assertNotEquals("PGDN", key.getKey());
                if ("MENU".equals(key.getKey())) {
                    menus++;
                    assertEquals("⚙", key.getDisplay());
                }
            }
        }
        assertEquals(1, menus);
    }

    @Test
    public void settingsIconHasAnAccessibleActionName() throws Exception {
        ExtraKeysView view = new ExtraKeysView(new ContextThemeWrapper(
            RuntimeEnvironment.getApplication(), com.google.android.material.R.style.Theme_MaterialComponents), null);
        view.reload(defaults(), 100);
        Button menu = (Button) view.getChildAt(6);
        assertEquals("⚙", menu.getText().toString());
        assertEquals("Open configuration menu", menu.getContentDescription());
    }

    @Test
    public void modifierBackgroundTracksOneShotState() throws Exception {
        ExtraKeysView view = new ExtraKeysView(new ContextThemeWrapper(
            RuntimeEnvironment.getApplication(), com.google.android.material.R.style.Theme_MaterialComponents), null);
        view.reload(new ExtraKeysInfo("[['CTRL','ALT','SHIFT']]", "default",
            ExtraKeysConstants.CONTROL_CHARS_ALIASES), 100);

        SpecialButton[] modifiers = {SpecialButton.CTRL, SpecialButton.ALT, SpecialButton.SHIFT};
        for (int i = 0; i < modifiers.length; i++) {
            Button key = (Button) view.getChildAt(i);
            assertFalse(key.isSelected());
            key.performClick();
            assertTrue(key.isSelected());
            assertTrue(key.getBackground().isStateful());
            assertEquals(Boolean.TRUE, view.readSpecialButton(modifiers[i], true));
            assertFalse(key.isSelected());
        }
    }

    @Test
    public void toolbarActionsAreAvailableByDefault() throws Exception {
        int attachments = 0;
        int gestures = 0;
        for (ExtraKeyButton[] row : defaults().getMatrix()) {
            for (ExtraKeyButton key : row) {
                if ("ATTACH".equals(key.getKey())) attachments++;
                if ("GESTURE".equals(key.getKey())) gestures++;
            }
        }
        assertEquals(1, attachments);
        assertEquals(1, gestures);
    }

    @Test
    public void customLayoutsStillSupportPageKeys() throws Exception {
        ExtraKeysInfo custom = new ExtraKeysInfo("[['PGUP','PGDN']]", "default",
            ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        assertEquals("PGUP", custom.getMatrix()[0][0].getKey());
        assertEquals("PGDN", custom.getMatrix()[0][1].getKey());
    }
}
