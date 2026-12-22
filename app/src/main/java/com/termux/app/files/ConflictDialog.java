package com.termux.app.files;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;

import com.termux.R;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** TMX-89: one question per batch when pasted/uploaded names already exist in the target folder. */
final class ConflictDialog {
    private ConflictDialog() {}

    /** Calls {@code planned} with the resolved items, directly when nothing clashes. Cancel = nothing. */
    static void plan(Activity activity, FileClipboard.Clip clip, Collection<String> existing, String targetDir,
                     Consumer<List<ConflictPlan.Item>> planned) {
        int count = ConflictPlan.conflicts(clip.paths, existing);
        if (count == 0) {
            planned.accept(ConflictPlan.resolve(clip.paths, clip.dirs, existing, targetDir, clip.move,
                ConflictPlan.Choice.KEEP_BOTH));
            return;
        }
        String[] options = {activity.getString(R.string.files_conflict_keep_both),
            activity.getString(R.string.files_conflict_rename),
            activity.getString(R.string.files_conflict_overwrite), activity.getString(R.string.files_conflict_skip)};
        ConflictPlan.Choice[] choices = ConflictPlan.Choice.values();
        int[] chosen = {0};
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(activity.getResources().getQuantityString(R.plurals.files_conflict_title, count, count))
            .setSingleChoiceItems(options, 0, (d, w) -> chosen[0] = w)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                ConflictPlan.Choice choice = choices[chosen[0]];
                Consumer<Map<String, String>> finish = renames -> {
                    List<ConflictPlan.Item> items = ConflictPlan.resolve(clip.paths, clip.dirs, existing, targetDir,
                        clip.move, choice, renames);
                    if (!items.isEmpty()) planned.accept(items);
                };
                if (choice != ConflictPlan.Choice.RENAME) { finish.accept(new HashMap<>()); return; }
                askNames(activity, clip, ConflictPlan.conflicting(clip.paths, existing),
                    ConflictPlan.takenNames(clip.paths, existing), 0, new HashMap<>(), finish);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Prompt for each clashing source in turn; cancel aborts the whole batch. */
    private static void askNames(Activity activity, FileClipboard.Clip clip, List<String> pending, Set<String> taken,
                                 int index, Map<String, String> renames, Consumer<Map<String, String>> done) {
        if (index >= pending.size()) { done.accept(renames); return; }
        String source = pending.get(index);
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        String suggestion = ConflictPlan.suggest(source, clip.dirs.contains(source), taken);
        input.setText(suggestion);
        int dot = suggestion.lastIndexOf('.');
        input.setSelection(0, dot > 0 && !clip.dirs.contains(source) ? dot : suggestion.length());
        AlertDialog d = new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(activity.getString(R.string.files_conflict_rename_title, ConflictPlan.baseName(source)))
            .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
        int padding = FileBrowserViews.dp(activity, 24);
        d.setView(input, padding, 0, padding, 0);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            switch (ConflictPlan.check(name, taken)) {
                case EMPTY: input.setError(activity.getString(R.string.files_name_empty)); return;
                case INVALID: input.setError(activity.getString(R.string.files_invalid_name)); return;
                case EXISTS: input.setError(activity.getString(R.string.files_name_exists)); return;
                default: break;
            }
            d.dismiss();
            taken.add(name);
            renames.put(source, name);
            askNames(activity, clip, pending, taken, index + 1, renames, done);
        });
    }
}
