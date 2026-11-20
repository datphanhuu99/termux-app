package com.termux.app.extrakeys;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import com.termux.R;
import com.termux.app.activities.ExtraKeysSettingsActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Arrays;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class ExtraKeysSettingsTest {
    @Before
    public void clearLayout() {
        ExtraKeysLayoutStore.reset(RuntimeEnvironment.getApplication());
    }

    private Button button(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText()))
            return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button result = button(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void click(Activity activity, int text) {
        Button found = button(activity.getWindow().getDecorView(), activity.getString(text));
        assertNotNull(found);
        found.performClick();
    }

    @Test
    public void unsavedRowsSurviveActivityRecreation() {
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        click(controller.get(), R.string.action_extra_keys_add_row);
        controller.recreate();
        click(controller.get(), R.string.action_extra_keys_save);
        assertEquals(3, ExtraKeysLayoutStore.load(controller.get()).size());
        controller.pause().stop().destroy();
    }

    @Test
    public void saveIsAvailableToNewActivityAndKeepsMenu() {
        ExtraKeysLayoutStore.save(RuntimeEnvironment.getApplication(),
            Arrays.asList(Arrays.asList("F1", "PGUP")));
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        assertNotNull(button(controller.get().getWindow().getDecorView(), "PGUP"));
        assertNotNull(button(controller.get().getWindow().getDecorView(), "MENU"));
        controller.pause().stop().destroy();
    }

    @Test
    public void resetRemovesOverrideAndReturnsToTerminal() {
        ExtraKeysLayoutStore.save(RuntimeEnvironment.getApplication(),
            Arrays.asList(Arrays.asList("F1")));
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        click(controller.get(), R.string.action_extra_keys_reset);
        assertNull(ExtraKeysLayoutStore.load(controller.get()));
        assertTrue(controller.get().isFinishing());
        controller.pause().stop().destroy();
    }
}
