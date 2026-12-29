package com.termux.app.extrakeys;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Spinner;

import androidx.appcompat.app.AlertDialog;

import com.termux.R;
import com.google.android.material.appbar.MaterialToolbar;
import com.termux.app.activities.ExtraKeysSettingsActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class ExtraKeysSettingsTest {
    @Before
    public void clearLayout() {
        ExtraKeysLayoutStore.reset(RuntimeEnvironment.getApplication());
    }

    private TextView button(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText()))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView result = button(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void click(Activity activity, int text) {
        MaterialToolbar toolbar = viewsOfType(activity.getWindow().getDecorView(), MaterialToolbar.class).get(0);
        if (toolbar.getMenu().findItem(text) != null) {
            toolbar.getMenu().performIdentifierAction(text, 0);
            return;
        }
        TextView found = button(activity.getWindow().getDecorView(), activity.getString(text));
        assertNotNull(found);
        found.performClick();
    }

    private View addKeyCell(Activity activity) {
        for (View v : viewsOfType(activity.getWindow().getDecorView(), TextView.class)) {
            CharSequence description = v.getContentDescription();
            if (description != null && description.toString().equals(activity.getString(R.string.action_extra_keys_add_key, 1)))
                return v;
        }
        return null;
    }

    private <T extends View> List<T> viewsOfType(View view, Class<T> type) {
        List<T> result = new ArrayList<>();
        if (type.isInstance(view)) result.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                result.addAll(viewsOfType(group.getChildAt(i), type));
        }
        return result;
    }

    @Test
    public void textShortcutCreatedInEditorPersistsLabelAndPayload() throws Exception {
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        addKeyCell(controller.get()).performClick();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        View form = dialog.getWindow().getDecorView();
        viewsOfType(form, Spinner.class).get(0).setSelection(2);
        List<EditText> fields = viewsOfType(form, EditText.class);
        fields.get(0).setText("Show files");
        fields.get(1).setText("ls -a  ");
        viewsOfType(form, CheckBox.class).get(0).setChecked(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        click(controller.get(), R.string.action_extra_keys_save);

        JSONArray row = new JSONArray(ExtraKeysLayoutStore.getEncoded(controller.get())).getJSONArray(0);
        JSONObject shortcut = row.getJSONObject(row.length() - 1);
        assertEquals("Show files", shortcut.getString("display"));
        assertEquals("ls -a  ", shortcut.getString("text"));
        assertTrue(shortcut.getBoolean("appendEnter"));
        controller.pause().stop().destroy();

        ActivityController<ExtraKeysSettingsActivity> reopened =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        assertNotNull(button(reopened.get().getWindow().getDecorView(), "Show files"));
        reopened.pause().stop().destroy();
    }

    @Test
    public void legacyLayoutOpensInEditorAndKeepsSpecialKeysAfterSaving() {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("termux_extra_keys_layout", 0).edit()
            .putString("layout", "F1\tPGUP\nCTRL\tKEYBOARD").commit();
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        click(controller.get(), R.string.action_extra_keys_save);
        String saved = ExtraKeysLayoutStore.getEncoded(controller.get());
        assertTrue(saved.startsWith("[["));
        assertFalse(controller.get().getSharedPreferences("termux_extra_keys_layout", 0).contains("layout"));
        assertTrue(saved.contains("PGUP"));
        assertTrue(saved.contains("CTRL"));
        assertTrue(saved.contains("KEYBOARD"));
        assertFalse(saved.contains("MENU"));
        assertTrue(saved.contains("ATTACH"));
        assertTrue(saved.contains("GESTURE"));
        controller.pause().stop().destroy();
    }

    @Test
    public void unsavedRowsSurviveActivityRecreation() throws Exception {
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        click(controller.get(), R.string.action_extra_keys_add_row);
        controller.recreate();
        click(controller.get(), R.string.action_extra_keys_save);
        assertEquals(3, new JSONArray(ExtraKeysLayoutStore.getEncoded(controller.get())).length());
        controller.pause().stop().destroy();
    }

    @Test
    public void legacyLayoutLoadsWithoutAddingTheGearKey() {
        RuntimeEnvironment.getApplication().getSharedPreferences("termux_extra_keys_layout", 0)
            .edit().putString("layout", "F1\tPGUP").commit();
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        assertNotNull(button(controller.get().getWindow().getDecorView(), "PGUP"));
        assertNull(button(controller.get().getWindow().getDecorView(), "MENU"));
        controller.pause().stop().destroy();
    }

    @Test
    public void migrationPreservesExistingActionAndAllowsBothActionsToBeRemoved() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("termux_extra_keys_layout", 0).edit().putString("layout_json",
            "[[{key:'GESTURE', display:'Nav'}, 'F1'], ['GESTURE', {text:'ATTACH'}]]").commit();

        String migrated = ExtraKeysLayoutStore.getEncoded(context);
        JSONArray rows = new JSONArray(migrated);
        assertEquals("Nav", rows.getJSONArray(0).getJSONObject(0).getString("display"));
        assertEquals("F1", rows.getJSONArray(0).getString(1));
        assertEquals("ATTACH", rows.getJSONArray(0).getString(2));
        assertEquals("KEEPSCREEN", rows.getJSONArray(0).getString(3));
        assertEquals(2, rows.getJSONArray(1).length());
        assertEquals("TABS", rows.getJSONArray(1).getString(1));
        assertEquals("ATTACH", rows.getJSONArray(1).getJSONObject(0).getString("text"));
        assertEquals(migrated, ExtraKeysLayoutStore.getEncoded(context));

        assertTrue(ExtraKeysLayoutStore.save(context, new JSONArray("[['F1','MENU']]")));
        assertEquals("[[\"F1\",\"MENU\"]]", ExtraKeysLayoutStore.getEncoded(context));
    }

    @Test
    public void resetRemovesOverrideAndReturnsToTerminal() throws Exception {
        ExtraKeysLayoutStore.save(RuntimeEnvironment.getApplication(),
            new JSONArray("[[\"F1\"]]"));
        ActivityController<ExtraKeysSettingsActivity> controller =
            Robolectric.buildActivity(ExtraKeysSettingsActivity.class).setup();
        click(controller.get(), R.string.action_extra_keys_reset);
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull(ExtraKeysLayoutStore.getEncoded(controller.get()));
        assertTrue(controller.get().isFinishing());
        controller.pause().stop().destroy();
    }

    @Test
    public void keepScreenAndTabsAreAddedOnceToMigratedLayouts() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("termux_extra_keys_layout", 0).edit()
            .putString("layout_json", "[['F1'], ['F2']]").putBoolean("toolbar_actions_migrated", true).commit();
        JSONArray rows = new JSONArray(ExtraKeysLayoutStore.getEncoded(context));
        assertEquals("[\"F1\",\"KEEPSCREEN\"]", rows.getJSONArray(0).toString());
        assertEquals("[\"F2\",\"TABS\"]", rows.getJSONArray(1).toString());

        assertTrue(ExtraKeysLayoutStore.save(context, new JSONArray("[['F1'], ['F2']]")));
        assertEquals("[[\"F1\"],[\"F2\"]]", ExtraKeysLayoutStore.getEncoded(context));
    }

    @Test
    public void gearKeyIsRemovedOnceFromSavedLayouts() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("termux_extra_keys_layout", 0).edit()
            .putString("layout_json", "[['F1','MENU'], [{key:'MENU', popup:'F3'}, 'F2']]")
            .putBoolean("toolbar_actions_migrated", true).putBoolean("screen_tabs_keys_migrated", true).commit();
        JSONArray rows = new JSONArray(ExtraKeysLayoutStore.getEncoded(context));
        assertEquals("[\"F1\"]", rows.getJSONArray(0).toString());
        assertEquals(2, rows.getJSONArray(1).length());

        // A user who adds the key back keeps it.
        assertTrue(ExtraKeysLayoutStore.save(context, new JSONArray("[['F1','MENU']]")));
        assertEquals("[[\"F1\",\"MENU\"]]", ExtraKeysLayoutStore.getEncoded(context));
    }
}
