package com.termux.app.activities;

import android.content.ClipData;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.DragEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.extrakeys.ExtraKeysLayout;
import com.termux.app.extrakeys.ExtraKeysLayoutStore;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.List;

public class ExtraKeysSettingsActivity extends AppCompatActivity {

    private static final String STATE_LAYOUT = "extra_keys_draft";
    private static final String[] ACTION_FIELDS = {
        ExtraKeyButton.KEY_KEY_NAME, ExtraKeyButton.KEY_MACRO, ExtraKeyButton.KEY_TEXT
    };
    private static final int KEY = 0;
    private static final int COMBO = 1;
    private static final int TEXT = 2;

    private final List<List<Object>> mRows = new ArrayList<>();
    private final Map<List<Object>, HorizontalScrollView> mRowScrolls = new IdentityHashMap<>();
    private LinearLayout mRowsContainer;
    private Button mAddRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String layout = savedInstanceState == null ? null : savedInstanceState.getString(STATE_LAYOUT);
        if (layout == null) layout = ExtraKeysLayoutStore.getEncoded(this);
        try {
            TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
            if (layout == null && properties != null) {
                String propertyLayout = (String) properties.getInternalPropertyValue(TermuxPropertyConstants.KEY_EXTRA_KEYS, true);
                layout = ExtraKeysLayoutStore.withToolbarActions(propertyLayout).toString();
            }
            readRows(layout);
        } catch (JSONException e) {
            try {
                readRows(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS);
            } catch (JSONException invalidDefault) {
                throw new IllegalStateException(invalidDefault);
            }
        }

        int pad = dp(16);
        LinearLayout root = column();
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.title_extra_keys_settings);
        title.setTextSize(20);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText(R.string.msg_extra_keys_settings_hint);
        hint.setPadding(0, dp(4), 0, dp(8));
        root.addView(hint);

        mRowsContainer = column();
        root.addView(mRowsContainer);
        mAddRow = button(R.string.action_extra_keys_add_row, v -> {
            mRows.add(new ArrayList<>(Collections.singletonList("ESC")));
            render();
        });
        root.addView(mAddRow);

        root.addView(button(R.string.action_extra_keys_reset, v ->
            finishIfStored(ExtraKeysLayoutStore.reset(this), R.string.msg_extra_keys_reset)));
        root.addView(button(R.string.action_extra_keys_save, v ->
            finishIfStored(ExtraKeysLayoutStore.save(this, serialize(true)), R.string.msg_extra_keys_saved)));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        render();
    }

    private void readRows(String layout) throws JSONException {
        if (layout == null) throw new JSONException("No saved layout");
        new ExtraKeysInfo(layout, "none", ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        JSONArray rows = new JSONArray(layout);
        mRows.clear();
        for (int r = 0; r < rows.length(); r++) {
            JSONArray keys = rows.getJSONArray(r);
            List<Object> row = new ArrayList<>();
            for (int k = 0; k < keys.length(); k++) row.add(keys.get(k));
            mRows.add(row);
        }
        if (mRows.isEmpty()) mRows.add(new ArrayList<>());
    }

    private JSONArray serialize(boolean saving) {
        JSONArray rows = new JSONArray();
        boolean hasMenu = false;
        for (List<Object> row : mRows) {
            if (saving && row.isEmpty()) continue;
            JSONArray keys = new JSONArray();
            for (Object key : row) {
                keys.put(key);
                if (isMenu(key)) hasMenu = true;
            }
            rows.put(keys);
        }
        if (saving && !hasMenu) {
            if (rows.length() == 0) rows.put(new JSONArray());
            rows.optJSONArray(0).put(ExtraKeysLayout.MENU_KEY);
        }
        return rows;
    }

    private static boolean isMenu(Object key) {
        return ExtraKeysLayout.MENU_KEY.equals(key) || key instanceof JSONObject
            && ExtraKeysLayout.MENU_KEY.equals(((JSONObject) key).optString(ExtraKeyButton.KEY_KEY_NAME));
    }

    private void finishIfStored(boolean stored, int message) {
        Toast.makeText(this, stored ? message : R.string.msg_extra_keys_save_failed, Toast.LENGTH_SHORT).show();
        if (stored) finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString(STATE_LAYOUT, serialize(false).toString());
        super.onSaveInstanceState(outState);
    }

    private void render() {
        Map<List<Object>, HorizontalScrollView> previousScrolls = new IdentityHashMap<>(mRowScrolls);
        mRowScrolls.clear();
        mRowsContainer.removeAllViews();
        mAddRow.setEnabled(mRows.size() < ExtraKeysLayout.MAX_ROWS);
        for (int r = 0; r < mRows.size(); r++) {
            List<Object> keys = mRows.get(r);
            TextView label = new TextView(this);
            label.setText(getString(R.string.label_extra_keys_row, r + 1));
            label.setPadding(0, dp(8), 0, 0);
            mRowsContainer.addView(label);

            HorizontalScrollView scroll = new HorizontalScrollView(this);
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < keys.size(); k++) {
                int index = k;
                Button key = new Button(this);
                key.setAllCaps(false);
                key.setText(display(keys.get(k)));
                int special = specialLabel(keys.get(k));
                if (special != 0) {
                    // TMX-79: special toolbar keys show their icon and a readable name.
                    key.setText(special);
                    key.setCompoundDrawablesRelativeWithIntrinsicBounds(specialIcon(keys.get(k)), 0, 0, 0);
                    key.setCompoundDrawablePadding(dp(6));
                }
                key.setMaxWidth(dp(180));
                key.setSingleLine();
                key.setEllipsize(android.text.TextUtils.TruncateAt.END);
                key.setOnClickListener(v -> showKeyActions(keys, index));
                key.setOnLongClickListener(v -> startDrag(v, new KeyPosition(keys, index)));
                acceptDrop(key, keys, index, scroll);
                row.addView(key);
            }
            scroll.addView(row);
            mRowsContainer.addView(scroll);
            mRowScrolls.put(keys, scroll);
            HorizontalScrollView previous = previousScrolls.get(keys);
            if (previous != null) {
                int offset = previous.getScrollX();
                if (offset != 0) restoreScrollPosition(scroll, offset);
            }

            Button add = button(R.string.action_extra_keys_add_shortcut, v -> editKey(keys, keys.size()));
            add.setContentDescription(getString(R.string.action_extra_keys_add_key, r + 1));
            acceptDrop(add, keys, keys.size(), null);
            mRowsContainer.addView(add);

            if (mRows.size() > 1) {
                int rowIndex = r;
                mRowsContainer.addView(button(R.string.action_extra_keys_delete_row, v -> {
                    mRows.remove(rowIndex);
                    render();
                }));
            }
        }
    }

    private void restoreScrollPosition(HorizontalScrollView scroll, int offset) {
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                scroll.removeOnLayoutChangeListener(this);
                scroll.scrollTo(offset, 0);
            }
        });
    }

    private CharSequence[] pickerLabels() {
        CharSequence[] labels = new CharSequence[ExtraKeysLayout.AVAILABLE_KEYS.size()];
        for (int i = 0; i < labels.length; i++) {
            String key = ExtraKeysLayout.AVAILABLE_KEYS.get(i);
            int special = specialLabel(key);
            labels[i] = special == 0 ? key : key + " · " + getString(special);
        }
        return labels;
    }

    private static int specialLabel(Object key) {
        if (ExtraKeysLayout.KEEP_SCREEN_KEY.equals(key)) return R.string.extra_key_keep_screen;
        if (ExtraKeysLayout.TABS_KEY.equals(key)) return R.string.extra_key_tabs;
        return 0;
    }

    private static int specialIcon(Object key) {
        return ExtraKeysLayout.KEEP_SCREEN_KEY.equals(key) ? R.drawable.ic_keep_screen_on : R.drawable.ic_terminal_tabs;
    }

    private static String display(Object key) {
        if (!(key instanceof JSONObject)) return key.toString();
        JSONObject config = (JSONObject) key;
        return config.optString(ExtraKeyButton.KEY_DISPLAY_NAME, config.optString(ACTION_FIELDS[type(config)]));
    }

    private static int type(JSONObject config) {
        if (config.has(ExtraKeyButton.KEY_MACRO)) return COMBO;
        if (config.has(ExtraKeyButton.KEY_TEXT)) return TEXT;
        return KEY;
    }

    private static final class KeyPosition {
        final List<Object> row;
        final int index;

        KeyPosition(List<Object> row, int index) {
            this.row = row;
            this.index = index;
        }
    }

    @SuppressWarnings("deprecation")
    private boolean startDrag(View key, KeyPosition position) {
        ClipData data = ClipData.newPlainText("", "");
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(key);
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
            ? key.startDragAndDrop(data, shadow, position, 0)
            : key.startDrag(data, shadow, position, 0);
    }

    private void acceptDrop(Button button, List<Object> row, int index, HorizontalScrollView scroll) {
        button.setOnDragListener((view, event) -> {
            if (!(event.getLocalState() instanceof KeyPosition)) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_ENTERED:
                    button.setPressed(true);
                    break;
                case DragEvent.ACTION_DRAG_LOCATION:
                    if (scroll != null) {
                        float x = button.getLeft() + event.getX() - scroll.getScrollX();
                        if (x < dp(24)) scroll.scrollBy(-dp(8), 0);
                        else if (x > scroll.getWidth() - dp(24)) scroll.scrollBy(dp(8), 0);
                    }
                    break;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    button.setPressed(false);
                    break;
                case DragEvent.ACTION_DROP:
                    KeyPosition source = (KeyPosition) event.getLocalState();
                    Object key = source.row.remove(source.index);
                    row.add(Math.min(index, row.size()), key);
                    mRowsContainer.post(this::render);
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    private void showKeyActions(List<Object> row, int index) {
        List<Integer> actions = new ArrayList<>();
        actions.add(R.string.action_extra_keys_edit);
        if (index > 0) actions.add(R.string.action_extra_keys_move_left);
        if (index + 1 < row.size()) actions.add(R.string.action_extra_keys_move_right);
        actions.add(R.string.action_extra_keys_delete);
        String[] labels = new String[actions.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = getString(actions.get(i));

        new AlertDialog.Builder(this)
            .setTitle(display(row.get(index)))
            .setItems(labels, (dialog, which) -> {
                int action = actions.get(which);
                if (action == R.string.action_extra_keys_edit) {
                    editKey(row, index);
                    return;
                }
                if (action == R.string.action_extra_keys_move_left) {
                    Collections.swap(row, index, index - 1);
                } else if (action == R.string.action_extra_keys_move_right) {
                    Collections.swap(row, index, index + 1);
                } else {
                    row.remove(index);
                }
                render();
            }).show();
    }

    private void editKey(List<Object> row, int index) {
        boolean adding = index == row.size();
        Object existing = adding ? "" : row.get(index);
        JSONObject config = existing instanceof JSONObject ? (JSONObject) existing : new JSONObject();
        int initialType = type(config);

        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText label = field(R.string.label_extra_keys_shortcut_label);
        label.setText(config.optString(ExtraKeyButton.KEY_DISPLAY_NAME));
        form.addView(label);

        Spinner action = new Spinner(this);
        action.setContentDescription(getString(R.string.label_extra_keys_shortcut_action));
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this, R.array.extra_keys_shortcut_types,
            android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        action.setAdapter(adapter);
        action.setSelection(initialType);
        form.addView(action);

        EditText value = field(R.string.hint_extra_keys_key);
        value.setText(existing instanceof JSONObject ? config.optString(ACTION_FIELDS[initialType]) : existing.toString());
        form.addView(value);
        Button choose = button(R.string.action_extra_keys_replace, v -> new AlertDialog.Builder(this)
            .setTitle(R.string.action_extra_keys_replace)
            .setItems(pickerLabels(),
                (dialog, which) -> value.setText(ExtraKeysLayout.AVAILABLE_KEYS.get(which)))
            .show());
        form.addView(choose);
        CheckBox enter = new CheckBox(this);
        enter.setText(R.string.action_extra_keys_append_enter);
        enter.setChecked(config.optBoolean(ExtraKeyButton.KEY_APPEND_ENTER));
        form.addView(enter);

        action.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                value.setSingleLine(position != TEXT);
                value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | (position == TEXT ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
                value.setMaxLines(position == TEXT ? 5 : 1);
                value.setHint(position == KEY ? R.string.hint_extra_keys_key
                    : position == COMBO ? R.string.hint_extra_keys_combo : R.string.hint_extra_keys_text);
                choose.setVisibility(position == KEY ? View.VISIBLE : View.GONE);
                enter.setVisibility(position == TEXT ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(adding ? R.string.action_extra_keys_add_shortcut : R.string.action_extra_keys_edit)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int selected = action.getSelectedItemPosition();
            String input = value.getText().toString();
            String payload = selected == TEXT ? input : selected == COMBO
                ? input.trim().replaceAll("\\s+", " ") : ExtraKeysLayout.sanitizeKey(input);
            if (payload == null || payload.isEmpty() || selected == COMBO && endsWithModifier(payload)) {
                value.setError(getString(R.string.msg_extra_keys_invalid_action));
                return;
            }
            try {
                JSONObject edited = new JSONObject(config.toString());
                for (String field : ACTION_FIELDS) edited.remove(field);
                edited.remove(ExtraKeyButton.KEY_APPEND_ENTER);
                edited.put(ACTION_FIELDS[selected], payload);
                String name = label.getText().toString().trim();
                if (name.isEmpty()) edited.remove(ExtraKeyButton.KEY_DISPLAY_NAME);
                else edited.put(ExtraKeyButton.KEY_DISPLAY_NAME, name);
                if (selected == TEXT && enter.isChecked()) edited.put(ExtraKeyButton.KEY_APPEND_ENTER, true);
                if (adding) row.add(edited);
                else row.set(index, edited);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            dialog.dismiss();
            render();
        });
    }

    private static boolean endsWithModifier(String sequence) {
        String last = ExtraKeyButton.replaceAlias(ExtraKeysConstants.CONTROL_CHARS_ALIASES,
            sequence.substring(sequence.lastIndexOf(' ') + 1));
        return SpecialButton.valueOf(last) != null;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private EditText field(int hint) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint(hint);
        return input;
    }

    private Button button(int text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setOnClickListener(listener);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
