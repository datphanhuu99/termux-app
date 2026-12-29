package com.termux.app.extrakeys;

import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Editable draft of the extra keys layout (rows of keys); row and key operations, no UI. */
public final class ExtraKeysRows {

    private final List<List<Object>> rows = new ArrayList<>();

    /** Parse a stored layout (JSON rows); throws when it is not a valid extra keys layout. */
    public static ExtraKeysRows parse(String layout) throws JSONException {
        if (layout == null) throw new JSONException("No saved layout");
        new ExtraKeysInfo(layout, "none", ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        JSONArray source = new JSONArray(layout);
        ExtraKeysRows result = new ExtraKeysRows();
        for (int r = 0; r < source.length(); r++) {
            JSONArray keys = source.getJSONArray(r);
            List<Object> row = new ArrayList<>();
            for (int k = 0; k < keys.length(); k++) row.add(keys.get(k));
            result.rows.add(row);
        }
        if (result.rows.isEmpty()) result.rows.add(new ArrayList<>());
        return result;
    }

    public int rowCount() {
        return rows.size();
    }

    public List<Object> row(int index) {
        return rows.get(index);
    }

    public boolean canAddRow() {
        return rows.size() < ExtraKeysLayout.MAX_ROWS;
    }

    public boolean canRemoveRow() {
        return rows.size() > 1;
    }

    public boolean addRow() {
        if (!canAddRow()) return false;
        rows.add(new ArrayList<>(Collections.singletonList("ESC")));
        return true;
    }

    public boolean removeRow(int index) {
        if (!canRemoveRow() || index < 0 || index >= rows.size()) return false;
        rows.remove(index);
        return true;
    }

    /** Swap a row with its neighbour; returns false at the edges. */
    public boolean moveRow(int index, int delta) {
        int target = index + delta;
        if (index < 0 || index >= rows.size() || target < 0 || target >= rows.size()) return false;
        Collections.swap(rows, index, target);
        return true;
    }

    /** Add (index == size) or insert a key. */
    public void insertKey(int row, int index, Object key) {
        List<Object> keys = rows.get(row);
        keys.add(Math.max(0, Math.min(index, keys.size())), key);
    }

    public void replaceKey(int row, int index, Object key) {
        rows.get(row).set(index, key);
    }

    public Object removeKey(int row, int index) {
        return rows.get(row).remove(index);
    }

    /** Swap a key with its neighbour inside the row; returns false at the edges. */
    public boolean nudgeKey(int row, int index, int delta) {
        List<Object> keys = rows.get(row);
        int target = index + delta;
        if (index < 0 || index >= keys.size() || target < 0 || target >= keys.size()) return false;
        Collections.swap(keys, index, target);
        return true;
    }

    /** Move a key before position {@code toIndex} (counted after removal) of any row. */
    public void moveKey(int fromRow, int fromIndex, int toRow, int toIndex) {
        Object key = rows.get(fromRow).remove(fromIndex);
        insertKey(toRow, toIndex, key);
    }

    /**
     * Saved form: empty rows are dropped (an all-empty layout keeps one empty row). The draft form
     * ({@code saving == false}) keeps everything so the editor can restore it as-is.
     */
    public JSONArray toJson(boolean saving) {
        // TMX-84: no forced MENU key; the terminal menu button always opens the config actions.
        JSONArray result = new JSONArray();
        for (List<Object> row : rows) {
            if (saving && row.isEmpty()) continue;
            JSONArray keys = new JSONArray();
            for (Object key : row) keys.put(key);
            result.put(keys);
        }
        if (saving && result.length() == 0) result.put(new JSONArray());
        return result;
    }
}
