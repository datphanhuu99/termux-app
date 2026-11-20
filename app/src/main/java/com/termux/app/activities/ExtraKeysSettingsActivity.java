package com.termux.app.activities;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.extrakeys.ExtraKeysLayout;
import com.termux.app.extrakeys.ExtraKeysLayoutStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Simple editor for the extra keys rows. Changes are saved to SharedPreferences. */
public class ExtraKeysSettingsActivity extends AppCompatActivity {

    private static final String STATE_ROW_COUNT = "extra_keys_row_count";
    private static final String STATE_ROW = "extra_keys_row_";

    private List<List<String>> mRows;
    private LinearLayout mRowsContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        List<List<String>> saved = ExtraKeysLayoutStore.load(this);
        mRows = ExtraKeysLayout.copyOf(saved != null ? saved : ExtraKeysLayout.DEFAULT_ROWS);
        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_ROW_COUNT)) {
            mRows = new ArrayList<>();
            for (int i = 0; i < savedInstanceState.getInt(STATE_ROW_COUNT); i++) {
                ArrayList<String> row = savedInstanceState.getStringArrayList(STATE_ROW + i);
                if (row != null) mRows.add(row);
            }
        }

        int pad = dp(12);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.title_extra_keys_settings);
        title.setTextSize(20);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText(R.string.msg_extra_keys_settings_hint);
        hint.setPadding(0, dp(4), 0, dp(8));
        root.addView(hint);

        mRowsContainer = new LinearLayout(this);
        mRowsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(mRowsContainer);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(0, dp(12), 0, 0);
        actions.addView(button(R.string.action_extra_keys_add_row, v -> {
            if (mRows.size() >= ExtraKeysLayout.MAX_ROWS) return;
            List<String> row = new ArrayList<>();
            row.add("ESC");
            mRows.add(row);
            render();
        }));
        actions.addView(button(R.string.action_extra_keys_reset, v -> {
            ExtraKeysLayoutStore.reset(this);
            Toast.makeText(this, R.string.msg_extra_keys_reset, Toast.LENGTH_SHORT).show();
            finish();
        }));
        actions.addView(button(R.string.action_extra_keys_save, v -> {
            ExtraKeysLayoutStore.save(this, mRows);
            Toast.makeText(this, R.string.msg_extra_keys_saved, Toast.LENGTH_SHORT).show();
            finish();
        }));
        root.addView(actions);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_ROW_COUNT, mRows.size());
        for (int i = 0; i < mRows.size(); i++)
            outState.putStringArrayList(STATE_ROW + i, new ArrayList<>(mRows.get(i)));
        super.onSaveInstanceState(outState);
    }

    private void render() {
        mRowsContainer.removeAllViews();
        for (int r = 0; r < mRows.size(); r++) {
            final int rowIndex = r;
            TextView label = new TextView(this);
            label.setText(getString(R.string.label_extra_keys_row, r + 1));
            label.setPadding(0, dp(8), 0, 0);
            mRowsContainer.addView(label);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            List<String> keys = mRows.get(r);
            for (int k = 0; k < keys.size(); k++) {
                final int keyIndex = k;
                Button b = new Button(this);
                b.setAllCaps(false);
                b.setText(keys.get(k));
                b.setMinWidth(dp(48));
                b.setOnClickListener(v -> showKeyActions(rowIndex, keyIndex));
                row.addView(b);
            }
            Button add = new Button(this);
            add.setText("+");
            add.setContentDescription(getString(R.string.action_extra_keys_add_key, r + 1));
            add.setOnClickListener(v -> pickKey(key -> { mRows.get(rowIndex).add(key); render(); }));
            row.addView(add);
            if (mRows.size() > 1) {
                Button del = new Button(this);
                del.setAllCaps(false);
                del.setText(R.string.action_extra_keys_delete_row);
                del.setOnClickListener(v -> { mRows.remove(rowIndex); render(); });
                row.addView(del);
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.addView(row);
            mRowsContainer.addView(hs);
        }
    }

    private void showKeyActions(int r, int k) {
        List<String> row = mRows.get(r);
        String[] items = {
            getString(R.string.action_extra_keys_replace),
            getString(R.string.action_extra_keys_move_left),
            getString(R.string.action_extra_keys_move_right),
            getString(R.string.action_extra_keys_delete)};
        new AlertDialog.Builder(this)
            .setTitle(row.get(k))
            .setItems(items, (d, which) -> {
                switch (which) {
                    case 0: pickKey(key -> { row.set(k, key); render(); }); break;
                    case 1: if (k > 0) Collections.swap(row, k, k - 1); render(); break;
                    case 2: if (k < row.size() - 1) Collections.swap(row, k, k + 1); render(); break;
                    case 3:
                        row.remove(k);
                        if (row.isEmpty() && mRows.size() > 1) mRows.remove(r);
                        render();
                        break;
                }
            }).show();
    }

    private interface KeyCallback { void onKey(String key); }

    private void pickKey(KeyCallback cb) {
        List<String> options = new ArrayList<>(ExtraKeysLayout.AVAILABLE_KEYS);
        String custom = getString(R.string.action_extra_keys_custom);
        options.add(0, custom);
        new AlertDialog.Builder(this)
            .setTitle(R.string.action_extra_keys_replace)
            .setItems(options.toArray(new String[0]), (d, which) -> {
                if (which == 0) {
                    EditText input = new EditText(this);
                    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    new AlertDialog.Builder(this)
                        .setTitle(custom)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok, (d2, w2) -> {
                            String key = ExtraKeysLayout.sanitizeKey(input.getText().toString());
                            if (key != null) cb.onKey(key);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                } else {
                    cb.onKey(options.get(which));
                }
            }).show();
    }

    private Button button(int textRes, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(textRes);
        b.setGravity(Gravity.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
