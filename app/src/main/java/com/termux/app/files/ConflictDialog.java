package com.termux.app.files;

import android.app.Activity;
import android.app.AlertDialog;

import com.termux.R;

import java.util.Collection;
import java.util.List;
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
            activity.getString(R.string.files_conflict_overwrite), activity.getString(R.string.files_conflict_skip)};
        ConflictPlan.Choice[] choices = ConflictPlan.Choice.values();
        int[] chosen = {0};
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(activity.getResources().getQuantityString(R.plurals.files_conflict_title, count, count))
            .setSingleChoiceItems(options, 0, (d, w) -> chosen[0] = w)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                List<ConflictPlan.Item> items = ConflictPlan.resolve(clip.paths, clip.dirs, existing, targetDir,
                    clip.move, choices[chosen[0]]);
                if (!items.isEmpty()) planned.accept(items);
            })
            .setNegativeButton(android.R.string.cancel, null).show();
    }
}
