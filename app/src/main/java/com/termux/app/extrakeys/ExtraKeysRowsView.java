package com.termux.app.extrakeys;

import android.content.ClipData;
import android.content.Context;
import android.os.Build;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.TextViewCompat;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor preview of the extra keys: one card per row, keys share the width like the real bar.
 * Tap a key to edit it, long-press and drag to move it (also to another row).
 */
public final class ExtraKeysRowsView extends LinearLayout {

    private static final int MENU_ADD_KEY = 1;
    private static final int MENU_ROW_UP = 2;
    private static final int MENU_ROW_DOWN = 3;
    private static final int MENU_DELETE_ROW = 4;

    private final ExtraKeysRows mRows;
    private final Runnable mOnChanged;

    private static final class KeyPosition {
        final int row;
        final int index;

        KeyPosition(int row, int index) {
            this.row = row;
            this.index = index;
        }
    }

    public ExtraKeysRowsView(Context context, ExtraKeysRows rows, Runnable onChanged) {
        super(context);
        mRows = rows;
        mOnChanged = onChanged;
        setOrientation(VERTICAL);
        render();
    }

    /** Rebuild after the draft changed. */
    public void render() {
        removeAllViews();
        for (int r = 0; r < mRows.rowCount(); r++) addView(rowCard(r));
    }

    private void changed() {
        render();
        mOnChanged.run();
    }

    private View rowCard(int rowIndex) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setBackgroundResource(R.drawable.ekedit_card);
        int pad = dp(8);
        card.setPadding(pad, 0, pad, pad);
        LayoutParams cardParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);

        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(getContext());
        title.setText(getContext().getString(R.string.label_extra_keys_row, rowIndex + 1));
        title.setTextAppearance(getContext(), com.google.android.material.R.style.TextAppearance_MaterialComponents_Subtitle2);
        title.setTextColor(getContext().getColor(R.color.ekedit_text));
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton menu = new ImageButton(getContext());
        menu.setImageResource(R.drawable.ic_more_vert);
        menu.setImageTintList(getContext().getColorStateList(R.color.ekedit_text_secondary));
        menu.setBackgroundResource(R.drawable.ekedit_ripple);
        menu.setContentDescription(getContext().getString(R.string.action_extra_keys_row_menu, rowIndex + 1));
        menu.setOnClickListener(v -> showRowMenu(menu, rowIndex));
        header.addView(menu, new LayoutParams(dp(48), dp(48)));
        card.addView(header);

        LinearLayout keys = new LinearLayout(getContext());
        List<Object> row = mRows.row(rowIndex);
        for (int k = 0; k < row.size(); k++) keys.addView(keyCell(rowIndex, k, row.get(k)));
        keys.addView(addCell(rowIndex));
        card.addView(keys);
        acceptDrop(card, rowIndex, row.size());
        return card;
    }

    private TextView cell() {
        TextView cell = new TextView(getContext());
        cell.setGravity(Gravity.CENTER);
        cell.setSingleLine();
        cell.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cell.setTextSize(13);
        cell.setPadding(dp(2), 0, dp(2), 0);
        cell.setTextColor(getContext().getColor(R.color.ekedit_text));
        LayoutParams params = new LayoutParams(0, dp(48), 1f);
        params.setMargins(dp(2), 0, dp(2), 0);
        cell.setLayoutParams(params);
        return cell;
    }

    private View keyCell(int rowIndex, int index, Object key) {
        TextView cell = cell();
        cell.setBackgroundResource(R.drawable.ekedit_key);
        cell.setText(ExtraKeyLabels.cellText(key));
        int icon = ExtraKeyLabels.icon(key);
        if (icon != 0) {
            // TMX-79: toolbar actions show their icon (short, fits the equal-width cell).
            cell.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
            TextViewCompat.setCompoundDrawableTintList(cell, getContext().getColorStateList(R.color.ekedit_text));
        }
        int name = ExtraKeyLabels.name(key);
        cell.setContentDescription(name == 0 ? ExtraKeyLabels.text(key) : getContext().getString(name));
        cell.setOnClickListener(v -> showKeyActions(rowIndex, index));
        cell.setOnLongClickListener(v -> startDrag(v, new KeyPosition(rowIndex, index)));
        acceptDrop(cell, rowIndex, index);
        return cell;
    }

    private View addCell(int rowIndex) {
        TextView cell = cell();
        cell.setBackgroundResource(R.drawable.ekedit_add_key);
        cell.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_add, 0, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(cell, getContext().getColorStateList(R.color.ekedit_primary));
        cell.setContentDescription(getContext().getString(R.string.action_extra_keys_add_key, rowIndex + 1));
        cell.setOnClickListener(v -> addKey(rowIndex));
        acceptDrop(cell, rowIndex, mRows.row(rowIndex).size());
        return cell;
    }

    private void addKey(int rowIndex) {
        ExtraKeyEditorDialog.show(getContext(), null, key -> {
            mRows.insertKey(rowIndex, mRows.row(rowIndex).size(), key);
            changed();
        });
    }

    private void showRowMenu(View anchor, int rowIndex) {
        PopupMenu popup = new PopupMenu(getContext(), anchor);
        popup.getMenu().add(0, MENU_ADD_KEY, 0, R.string.action_extra_keys_add_shortcut);
        if (rowIndex > 0) popup.getMenu().add(0, MENU_ROW_UP, 1, R.string.action_extra_keys_row_up);
        if (rowIndex + 1 < mRows.rowCount()) popup.getMenu().add(0, MENU_ROW_DOWN, 2, R.string.action_extra_keys_row_down);
        if (mRows.canRemoveRow()) popup.getMenu().add(0, MENU_DELETE_ROW, 3, R.string.action_extra_keys_delete_row);
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_ADD_KEY: addKey(rowIndex); return true;
                case MENU_ROW_UP: mRows.moveRow(rowIndex, -1); break;
                case MENU_ROW_DOWN: mRows.moveRow(rowIndex, 1); break;
                default: mRows.removeRow(rowIndex); break;
            }
            changed();
            return true;
        });
        popup.show();
    }

    private void showKeyActions(int rowIndex, int index) {
        List<Integer> actions = new ArrayList<>();
        actions.add(R.string.action_extra_keys_edit);
        if (index > 0) actions.add(R.string.action_extra_keys_move_left);
        if (index + 1 < mRows.row(rowIndex).size()) actions.add(R.string.action_extra_keys_move_right);
        actions.add(R.string.action_extra_keys_delete);
        String[] labels = new String[actions.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = getContext().getString(actions.get(i));

        new AlertDialog.Builder(getContext())
            .setTitle(ExtraKeyLabels.text(mRows.row(rowIndex).get(index)))
            .setItems(labels, (dialog, which) -> {
                int action = actions.get(which);
                if (action == R.string.action_extra_keys_edit) {
                    ExtraKeyEditorDialog.show(getContext(), mRows.row(rowIndex).get(index), key -> {
                        mRows.replaceKey(rowIndex, index, key);
                        changed();
                    });
                    return;
                }
                if (action == R.string.action_extra_keys_move_left) mRows.nudgeKey(rowIndex, index, -1);
                else if (action == R.string.action_extra_keys_move_right) mRows.nudgeKey(rowIndex, index, 1);
                else mRows.removeKey(rowIndex, index);
                changed();
            }).show();
    }

    @SuppressWarnings("deprecation")
    private boolean startDrag(View key, KeyPosition position) {
        ClipData data = ClipData.newPlainText("", "");
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(key);
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
            ? key.startDragAndDrop(data, shadow, position, 0)
            : key.startDrag(data, shadow, position, 0);
    }

    /** Dropping on a key inserts before it; dropping on "+" or the card appends to the row. */
    private void acceptDrop(View target, int rowIndex, int index) {
        target.setOnDragListener((view, event) -> {
            if (!(event.getLocalState() instanceof KeyPosition)) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_ENTERED:
                    view.setSelected(true);
                    break;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    view.setSelected(false);
                    break;
                case DragEvent.ACTION_DROP:
                    KeyPosition source = (KeyPosition) event.getLocalState();
                    mRows.moveKey(source.row, source.index, rowIndex, index);
                    post(this::changed);
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
