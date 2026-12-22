package com.termux.app.files;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.R;

import java.util.function.Consumer;

/** TMX-90: one line "/ › Download › datphan"; every segment opens its folder, scrolled to the end. */
final class FileBreadcrumb extends HorizontalScrollView {
    private final LinearLayout row;

    FileBreadcrumb(Context context) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = FileBrowserViews.dimen(context, R.dimen.terminal_ui_padding);
        row.setPaddingRelative(padding - FileBrowserViews.dimen(context, R.dimen.files_crumb_padding), 0, padding, 0);
        addView(row);
    }

    void show(String path, Consumer<String> open) {
        row.removeAllViews();
        addSegment("/", "/", "/".equals(path), open);
        StringBuilder acc = new StringBuilder();
        for (String part : path.split("/")) {
            if (part.isEmpty()) continue;
            acc.append('/').append(part);
            TextView sep = FileBrowserViews.label(getContext(), getContext().getString(R.string.files_crumb_separator),
                13, R.color.terminal_ui_secondary);
            sep.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(sep);
            String target = acc.toString();
            addSegment(part, target, target.equals(path), open);
        }
        post(() -> fullScroll(getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? FOCUS_LEFT : FOCUS_RIGHT));
    }

    private void addSegment(String text, String target, boolean current, Consumer<String> open) {
        Context context = getContext();
        TextView segment = FileBrowserViews.label(context, text, 13,
            current ? R.color.terminal_ui_accent : R.color.terminal_ui_secondary);
        segment.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.getResources().getDimension(R.dimen.home_text_secondary));
        segment.setSingleLine();
        segment.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        segment.setMaxWidth(FileBrowserViews.dimen(context, R.dimen.files_host_max_width));
        int pad = FileBrowserViews.dimen(context, R.dimen.files_crumb_padding);
        segment.setPadding(pad, pad, pad, pad);
        segment.setBackgroundResource(FileBrowserViews.selectableBackground(context));
        segment.setOnClickListener(v -> open.accept(target));
        row.addView(segment);
    }
}
