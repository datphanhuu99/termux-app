package com.termux.app.activities;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.extrakeys.ExtraKeysLayoutStore;
import com.termux.app.extrakeys.ExtraKeysRows;
import com.termux.app.extrakeys.ExtraKeysRowsView;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import org.json.JSONException;

/** Edit the terminal extra keys: toolbar (back, reset, save) over a preview of the rows. */
public class ExtraKeysSettingsActivity extends AppCompatActivity {

    private static final String STATE_LAYOUT = "extra_keys_draft";

    private ExtraKeysRows mRows;
    private ExtraKeysRowsView mRowsView;
    private MaterialButton mAddRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mRows = loadRows(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(buildToolbar());

        int pad = dp(16);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, dp(8), pad, pad);

        mRowsView = new ExtraKeysRowsView(this, mRows, this::onRowsChanged);
        content.addView(mRowsView);

        mAddRow = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        mAddRow.setAllCaps(false);
        mAddRow.setText(R.string.action_extra_keys_add_row);
        mAddRow.setIconResource(R.drawable.ic_add);
        mAddRow.setOnClickListener(v -> {
            if (mRows.addRow()) mRowsView.render();
            onRowsChanged();
        });
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addParams.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        content.addView(mAddRow, addParams);

        TextView hint = new TextView(this);
        hint.setText(R.string.msg_extra_keys_settings_hint);
        hint.setGravity(android.view.Gravity.CENTER);
        hint.setTextColor(getColor(R.color.ekedit_text_secondary));
        hint.setPadding(0, dp(16), 0, 0);
        content.addView(hint);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        updateAddRow();
    }

    private MaterialToolbar buildToolbar() {
        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.title_extra_keys_settings);
        toolbar.setTitleTextColor(getColor(R.color.ekedit_text));
        toolbar.setNavigationIcon(R.drawable.ic_file_browser_back);
        toolbar.setNavigationIconTint(getColor(R.color.ekedit_text));
        toolbar.setNavigationContentDescription(R.string.action_extra_keys_back);
        toolbar.setNavigationOnClickListener(v -> finish());
        Menu menu = toolbar.getMenu();
        MenuItem reset = menu.add(Menu.NONE, R.string.action_extra_keys_reset, 0, R.string.action_extra_keys_reset);
        reset.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
        toolbar.setOnMenuItemClickListener(item -> {
            confirmReset();
            return true;
        });
        return toolbar;
    }

    private ExtraKeysRows loadRows(Bundle savedInstanceState) {
        String layout = savedInstanceState == null ? null : savedInstanceState.getString(STATE_LAYOUT);
        if (layout == null) layout = ExtraKeysLayoutStore.getEncoded(this);
        try {
            TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
            if (layout == null && properties != null) {
                String propertyLayout = (String) properties.getInternalPropertyValue(TermuxPropertyConstants.KEY_EXTRA_KEYS, true);
                layout = ExtraKeysLayoutStore.withToolbarActions(propertyLayout).toString();
            }
            return ExtraKeysRows.parse(layout);
        } catch (JSONException e) {
            try {
                return ExtraKeysRows.parse(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS);
            } catch (JSONException invalidDefault) {
                throw new IllegalStateException(invalidDefault);
            }
        }
    }

    /** Every change is stored at once, so leaving the screen never loses anything. */
    private void onRowsChanged() {
        updateAddRow();
        if (!ExtraKeysLayoutStore.save(this, mRows.toJson(true))) {
            Toast.makeText(this, R.string.msg_extra_keys_save_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateAddRow() {
        mAddRow.setEnabled(mRows.canAddRow());
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.action_extra_keys_reset)
            .setMessage(R.string.msg_extra_keys_reset_confirm)
            .setPositiveButton(R.string.action_extra_keys_reset, (d, w) ->
                finishIfReset(ExtraKeysLayoutStore.reset(this)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void finishIfReset(boolean stored) {
        Toast.makeText(this, stored ? R.string.msg_extra_keys_reset : R.string.msg_extra_keys_save_failed,
            Toast.LENGTH_SHORT).show();
        if (stored) finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString(STATE_LAYOUT, mRows.toJson(false).toString());
        super.onSaveInstanceState(outState);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
