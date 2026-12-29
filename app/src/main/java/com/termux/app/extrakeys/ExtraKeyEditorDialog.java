package com.termux.app.extrakeys;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.termux.R;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.SpecialButton;

import org.json.JSONException;
import org.json.JSONObject;

/** Dialog to add or edit one key: a single key, a key sequence, or text/command. */
public final class ExtraKeyEditorDialog {

    public interface OnSaved {
        void onSaved(Object key);
    }

    private final Context mContext;
    private final Object mExisting;
    private final OnSaved mOnSaved;

    private ExtraKeyEditorDialog(Context context, @Nullable Object existing, OnSaved onSaved) {
        mContext = context;
        mExisting = existing;
        mOnSaved = onSaved;
    }

    /** {@code existing == null} adds a new key. */
    public static void show(Context context, @Nullable Object existing, OnSaved onSaved) {
        new ExtraKeyEditorDialog(context, existing, onSaved).show();
    }

    private void show() {
        boolean adding = mExisting == null;
        JSONObject config = mExisting instanceof JSONObject ? (JSONObject) mExisting : new JSONObject();
        int initialType = ExtraKeyLabels.type(config);

        LinearLayout form = new LinearLayout(mContext);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * mContext.getResources().getDisplayMetrics().density);
        form.setPadding(pad, 0, pad, 0);
        EditText label = field(R.string.label_extra_keys_shortcut_label);
        label.setText(config.optString(ExtraKeyButton.KEY_DISPLAY_NAME));
        form.addView(label);

        Spinner action = new Spinner(mContext);
        action.setContentDescription(mContext.getString(R.string.label_extra_keys_shortcut_action));
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(mContext,
            R.array.extra_keys_shortcut_types, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        action.setAdapter(adapter);
        action.setSelection(initialType);
        form.addView(action);

        EditText value = field(R.string.hint_extra_keys_key);
        value.setText(mExisting instanceof JSONObject
            ? config.optString(ExtraKeyLabels.ACTION_FIELDS[initialType]) : adding ? "" : mExisting.toString());
        form.addView(value);
        Button choose = new Button(mContext);
        choose.setAllCaps(false);
        choose.setText(R.string.action_extra_keys_replace);
        choose.setOnClickListener(v -> new AlertDialog.Builder(mContext)
            .setTitle(R.string.action_extra_keys_replace)
            .setItems(pickerLabels(),
                (dialog, which) -> value.setText(ExtraKeysLayout.AVAILABLE_KEYS.get(which)))
            .show());
        form.addView(choose);
        CheckBox enter = new CheckBox(mContext);
        enter.setText(R.string.action_extra_keys_append_enter);
        enter.setChecked(config.optBoolean(ExtraKeyButton.KEY_APPEND_ENTER));
        form.addView(enter);

        action.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                value.setSingleLine(position != ExtraKeyLabels.TEXT);
                value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | (position == ExtraKeyLabels.TEXT ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
                value.setMaxLines(position == ExtraKeyLabels.TEXT ? 5 : 1);
                value.setHint(position == ExtraKeyLabels.KEY ? R.string.hint_extra_keys_key
                    : position == ExtraKeyLabels.COMBO ? R.string.hint_extra_keys_combo : R.string.hint_extra_keys_text);
                choose.setVisibility(position == ExtraKeyLabels.KEY ? View.VISIBLE : View.GONE);
                enter.setVisibility(position == ExtraKeyLabels.TEXT ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        ScrollView scroll = new ScrollView(mContext);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(mContext)
            .setTitle(adding ? R.string.action_extra_keys_add_shortcut : R.string.action_extra_keys_edit)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int selected = action.getSelectedItemPosition();
            String input = value.getText().toString();
            String payload = selected == ExtraKeyLabels.TEXT ? input : selected == ExtraKeyLabels.COMBO
                ? input.trim().replaceAll("\\s+", " ") : ExtraKeysLayout.sanitizeKey(input);
            if (payload == null || payload.isEmpty() || selected == ExtraKeyLabels.COMBO && endsWithModifier(payload)) {
                value.setError(mContext.getString(R.string.msg_extra_keys_invalid_action));
                return;
            }
            try {
                JSONObject edited = new JSONObject(config.toString());
                for (String field : ExtraKeyLabels.ACTION_FIELDS) edited.remove(field);
                edited.remove(ExtraKeyButton.KEY_APPEND_ENTER);
                edited.put(ExtraKeyLabels.ACTION_FIELDS[selected], payload);
                String name = label.getText().toString().trim();
                if (name.isEmpty()) edited.remove(ExtraKeyButton.KEY_DISPLAY_NAME);
                else edited.put(ExtraKeyButton.KEY_DISPLAY_NAME, name);
                if (selected == ExtraKeyLabels.TEXT && enter.isChecked()) edited.put(ExtraKeyButton.KEY_APPEND_ENTER, true);
                dialog.dismiss();
                mOnSaved.onSaved(edited);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private CharSequence[] pickerLabels() {
        CharSequence[] labels = new CharSequence[ExtraKeysLayout.AVAILABLE_KEYS.size()];
        for (int i = 0; i < labels.length; i++) {
            String key = ExtraKeysLayout.AVAILABLE_KEYS.get(i);
            int name = ExtraKeyLabels.name(key);
            labels[i] = name == 0 ? key : key + " · " + mContext.getString(name);
        }
        return labels;
    }

    private EditText field(int hint) {
        EditText input = new EditText(mContext);
        input.setSingleLine();
        input.setHint(hint);
        return input;
    }

    static boolean endsWithModifier(String sequence) {
        String last = ExtraKeyButton.replaceAlias(ExtraKeysConstants.CONTROL_CHARS_ALIASES,
            sequence.substring(sequence.lastIndexOf(' ') + 1));
        return SpecialButton.valueOf(last) != null;
    }
}
