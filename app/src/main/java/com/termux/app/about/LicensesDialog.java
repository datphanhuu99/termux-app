package com.termux.app.about;

import android.content.Context;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.TermuxConstants;

/** Settings entry "Licenses & source": GPLv3 notice, upstream attribution, third-party notices. */
public final class LicensesDialog {

    private LicensesDialog() {}

    public static void bind(@Nullable Preference preference) {
        if (preference == null) return;
        preference.setOnPreferenceClickListener(p -> {
            show(p.getContext());
            return true;
        });
    }

    public static void show(Context context) {
        String message = context.getString(R.string.licenses_message,
            TermuxConstants.TERMUX_UPSTREAM_GITHUB_REPO_URL, TermuxConstants.DTERM_GITHUB_REPO_URL);
        TextView view = new TextView(context);
        int pad = context.getResources().getDimensionPixelSize(R.dimen.licenses_dialog_padding);
        view.setPadding(pad, pad, pad, 0);
        view.setTextIsSelectable(true);
        view.setText(message);
        Linkify.addLinks(view, Linkify.WEB_URLS);
        view.setMovementMethod(LinkMovementMethod.getInstance());
        new AlertDialog.Builder(context)
            .setTitle(R.string.settings_licenses_title)
            .setView(view)
            .setPositiveButton(R.string.licenses_open_source, (d, w) ->
                ShareUtils.openUrl(context, TermuxConstants.DTERM_GITHUB_REPO_URL))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
}
