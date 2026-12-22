package com.termux.app.files;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;

import com.termux.R;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Dialogs of the file browser that need no browser state. */
final class FileDialogs {
    private FileDialogs() {}

    static void showText(Activity activity, String title, String content) {
        TextView text = FileBrowserViews.label(activity, content, 12, R.color.terminal_home_text);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        int h = FileBrowserViews.dp(activity, 16), v = FileBrowserViews.dp(activity, 8);
        text.setPadding(h, v, h, v);
        HorizontalScrollView horizontal = new HorizontalScrollView(activity);
        horizontal.addView(text);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(horizontal);
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog).setTitle(title).setView(scroll)
            .setPositiveButton(android.R.string.ok, null).show();
    }

    static void chooseSort(Activity activity, int current, IntConsumer chosen) {
        String[] items = activity.getResources().getStringArray(R.array.files_sort_modes);
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog).setTitle(R.string.files_sort)
            .setSingleChoiceItems(items, current, (d, w) -> {
                chosen.accept(w);
                d.dismiss();
            }).show();
    }

    /** Ask for a file name; only valid names reach {@code ok}. */
    static void askName(Activity activity, int title, String initial, Consumer<String> ok) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(initial);
        input.setSelection(input.length());
        AlertDialog d = new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog).setTitle(title)
            .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
        int padding = FileBrowserViews.dp(activity, 24);
        d.setView(input, padding, 0, padding, 0);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (!FileCommands.validName(name)) { input.setError(activity.getString(R.string.files_invalid_name)); return; }
            d.dismiss();
            ok.accept(name);
        });
    }
}
