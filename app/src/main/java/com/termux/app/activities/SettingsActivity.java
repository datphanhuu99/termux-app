package com.termux.app.activities;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.SwitchPreferenceCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.crash.CrashLogs;
import com.termux.app.suggest.SuggestionBar;
import com.termux.app.files.DownloadFolder;
import com.termux.app.files.FileBrowserActivity;
import com.termux.app.remote.RemoteAndroidActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.file.FileUtils;
import com.termux.shared.models.ReportInfo;
import com.termux.app.models.UserAction;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.theme.NightMode;

public class SettingsActivity extends AppCompatActivity
    implements PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    /** Result extra: an action that needs the terminal activity (e.g. app lock), run after Settings closes. */
    public static final String EXTRA_TERMINAL_ACTION = "terminal_action";
    public static final String ACTION_APP_LOCK = "app_lock";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);

        setContentView(R.layout.activity_settings);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings, new RootPreferencesFragment())
                .commit();
        }

        AppCompatActivityUtils.setToolbar(this, com.termux.shared.R.id.toolbar);
        AppCompatActivityUtils.setShowBackButtonInActionBar(this, true);

        // TMX-76: sub pages show their own title and share the root page's card layout.
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        fm.addOnBackStackChangedListener(this::updateTitle);
        fm.registerFragmentLifecycleCallbacks(new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentViewCreated(@NonNull androidx.fragment.app.FragmentManager manager,
                                              @NonNull androidx.fragment.app.Fragment f, @NonNull View v, Bundle state) {
                if (f instanceof PreferenceFragmentCompat && !(f instanceof RootPreferencesFragment))
                    polishSubPage((PreferenceFragmentCompat) f);
            }
        }, false);
        updateTitle();
    }

    private void updateTitle() {
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        int count = fm.getBackStackEntryCount();
        CharSequence title = count == 0 ? getString(R.string.title_activity_termux_settings)
            : fm.getBackStackEntryAt(count - 1).getName();
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(title);
        setTitle(title);
    }

    @Override
    public boolean onPreferenceStartFragment(@NonNull PreferenceFragmentCompat caller, @NonNull Preference pref) {
        if (pref.getFragment() == null) return false;
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        androidx.fragment.app.Fragment fragment = fm.getFragmentFactory().instantiate(getClassLoader(), pref.getFragment());
        fragment.setArguments(pref.getExtras());
        fm.beginTransaction().replace(R.id.settings, fragment)
            .addToBackStack(String.valueOf(pref.getTitle())).commit();
        return true;
    }

    private static void polishSubPage(PreferenceFragmentCompat fragment) {
        polish(fragment.getPreferenceScreen());
        fragment.setDivider(null);
        RecyclerView list = fragment.getListView();
        android.content.res.Resources res = fragment.getResources();
        int padding = res.getDimensionPixelSize(R.dimen.terminal_ui_padding);
        int gap = res.getDimensionPixelSize(R.dimen.terminal_ui_gap);
        list.setPadding(padding, gap, padding, padding);
        list.setClipToPadding(false);
        list.addItemDecoration(new SettingsCards(fragment.requireContext().getDrawable(R.drawable.terminal_ui_card),
            gap, res.getDimensionPixelSize(R.dimen.terminal_ui_card_radius)));
    }

    /** No empty icon gutter, and titles wrap instead of being cut off. */
    private static void polish(Preference preference) {
        if (preference == null) return;
        preference.setIconSpaceReserved(false);
        preference.setSingleLineTitle(false);
        if (preference instanceof androidx.preference.PreferenceGroup) {
            androidx.preference.PreferenceGroup group = (androidx.preference.PreferenceGroup) preference;
            for (int i = 0; i < group.getPreferenceCount(); i++) polish(group.getPreference(i));
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    public static class RootPreferencesFragment extends PreferenceFragmentCompat {
        private static final int REQUEST_DOWNLOAD_FOLDER = 640;
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private Preference downloadFolder;

        @Override
        public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            setDivider(null);
            RecyclerView list = getListView();
            int padding = getResources().getDimensionPixelSize(R.dimen.terminal_ui_padding);
            int gap = getResources().getDimensionPixelSize(R.dimen.terminal_ui_gap);
            int radius = getResources().getDimensionPixelSize(R.dimen.terminal_ui_card_radius);
            list.setPadding(padding, gap, padding, padding);
            list.setItemAnimator(null);
            list.addItemDecoration(new SettingsCards(
                requireContext().getDrawable(R.drawable.terminal_ui_card), gap, radius));
        }

        @Override
        public void onResume() {
            super.onResume();
            updateDownloadFolderSummary();
        }

        private void updateDownloadFolderSummary() {
            if (downloadFolder == null) return;
            String path = DownloadFolder.configured(requireContext()).getAbsolutePath();
            downloadFolder.setSummary(DownloadFolder.askEveryTime(requireContext())
                ? getString(R.string.settings_download_ask_summary, getString(R.string.download_ask_every_time), path) : path);
        }

        private void showDownloadFolderSettings() {
            Context context = requireContext();
            boolean[] ask = {DownloadFolder.askEveryTime(context)};
            String path = DownloadFolder.configured(context).getAbsolutePath();
            new AlertDialog.Builder(context).setTitle(getString(R.string.settings_download_dialog_title,
                    getString(R.string.download_folder), path))
                .setMultiChoiceItems(new String[]{getString(R.string.download_ask_every_time)}, ask,
                    (dialog, which, enabled) -> {
                        DownloadFolder.setAskEveryTime(context, enabled);
                        updateDownloadFolderSummary();
                    })
                .setPositiveButton(R.string.download_choose_folder, (dialog, which) ->
                    startActivityForResult(FileBrowserActivity.chooseDownloadFolder(context), REQUEST_DOWNLOAD_FOLDER))
                .setNeutralButton(R.string.download_reset, (dialog, which) -> {
                    DownloadFolder.reset(context);
                    updateDownloadFolderSummary();
                })
                .setNegativeButton(android.R.string.ok, null)
                .show();
        }

        @Override
        public void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            if (requestCode == REQUEST_DOWNLOAD_FOLDER && resultCode == android.app.Activity.RESULT_OK && data != null) {
                String path = data.getStringExtra(FileBrowserActivity.EXTRA_LOCAL_PATH);
                if (path != null) {
                    DownloadFolder.set(requireContext(), path);
                    updateDownloadFolderSummary();
                }
            }
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context context = getContext();
            if (context == null) return;

            setPreferencesFromResource(R.xml.root_preferences, rootKey);
            downloadFolder = findPreference("download_folder");
            if (downloadFolder != null) {
                updateDownloadFolderSummary();
                downloadFolder.setOnPreferenceClickListener(preference -> {
                    showDownloadFolderSettings();
                    return true;
                });
            }

            Preference remoteAndroid = findPreference("remote_android");
            if (remoteAndroid != null) {
                remoteAndroid.setIntent(new Intent(context, RemoteAndroidActivity.class));
            }
            Preference appPermissions = findPreference("app_permissions");
            if (appPermissions != null) {
                appPermissions.setOnPreferenceClickListener(preference -> {
                    ActivityUtils.startActivity(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.getPackageName(), null)));
                    return true;
                });
            }
            configureAppPreferences(context);
            configureAboutPreference(context);

            new Thread() {
                @Override
                public void run() {
                    configureTermuxAPIPreference(context);
                    configureTermuxFloatPreference(context);
                    configureTermuxTaskerPreference(context);
                    configureTermuxWidgetPreference(context);
                    configureDonatePreference(context);
                }
            }.start();
        }

        /** TMX-87: entries moved here from the terminal quick menu. */
        private void configureAppPreferences(@NonNull Context context) {
            Preference appLock = findPreference("app_lock");
            // App lock state lives in the terminal activity, so only offer it when Settings was opened from there.
            if (appLock != null && requireActivity().getCallingActivity() != null) {
                appLock.setVisible(true);
                appLock.setOnPreferenceClickListener(preference -> {
                    requireActivity().setResult(android.app.Activity.RESULT_OK,
                        new Intent().putExtra(EXTRA_TERMINAL_ACTION, ACTION_APP_LOCK));
                    requireActivity().finish();
                    return true;
                });
            }
            SwitchPreferenceCompat suggestions = findPreference("command_suggestions");
            if (suggestions != null) {
                suggestions.setChecked(SuggestionBar.isEnabled(context));
                suggestions.setOnPreferenceChangeListener((preference, value) -> {
                    SuggestionBar.setEnabled(context, (Boolean) value);
                    return true;
                });
            }
            Preference crashLogs = findPreference("crash_logs");
            if (crashLogs != null) {
                crashLogs.setOnPreferenceClickListener(preference -> {
                    CrashLogs.show(requireActivity());
                    return true;
                });
            }
        }

        private void configureTermuxAPIPreference(@NonNull Context context) {
            Preference termuxAPIPreference = findPreference("termux_api");
            if (termuxAPIPreference != null) {
                TermuxAPIAppSharedPreferences preferences = TermuxAPIAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                mainHandler.post(() -> termuxAPIPreference.setVisible(preferences != null));
            }
        }

        private void configureTermuxFloatPreference(@NonNull Context context) {
            Preference termuxFloatPreference = findPreference("termux_float");
            if (termuxFloatPreference != null) {
                TermuxFloatAppSharedPreferences preferences = TermuxFloatAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                mainHandler.post(() -> termuxFloatPreference.setVisible(preferences != null));
            }
        }

        private void configureTermuxTaskerPreference(@NonNull Context context) {
            Preference termuxTaskerPreference = findPreference("termux_tasker");
            if (termuxTaskerPreference != null) {
                TermuxTaskerAppSharedPreferences preferences = TermuxTaskerAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                mainHandler.post(() -> termuxTaskerPreference.setVisible(preferences != null));
            }
        }

        private void configureTermuxWidgetPreference(@NonNull Context context) {
            Preference termuxWidgetPreference = findPreference("termux_widget");
            if (termuxWidgetPreference != null) {
                TermuxWidgetAppSharedPreferences preferences = TermuxWidgetAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                mainHandler.post(() -> termuxWidgetPreference.setVisible(preferences != null));
            }
        }

        private void configureAboutPreference(@NonNull Context context) {
            Preference aboutPreference = findPreference("about");
            if (aboutPreference != null) {
                aboutPreference.setOnPreferenceClickListener(preference -> {
                    new Thread() {
                        @Override
                        public void run() {
                            String title = "About";

                            StringBuilder aboutString = new StringBuilder();
                            aboutString.append(TermuxUtils.getAppInfoMarkdownString(context, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES));
                            aboutString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(context, true));
                            aboutString.append("\n\n").append(TermuxUtils.getImportantLinksMarkdownString(context));

                            String userActionName = UserAction.ABOUT.getName();

                            ReportInfo reportInfo = new ReportInfo(userActionName,
                                TermuxConstants.TERMUX_APP.TERMUX_SETTINGS_ACTIVITY_NAME, title);
                            reportInfo.setReportString(aboutString.toString());
                            reportInfo.setReportSaveFileLabelAndPath(userActionName,
                                Environment.getExternalStorageDirectory() + "/" +
                                    FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true));

                            ReportActivity.startReportActivity(context, reportInfo);
                        }
                    }.start();

                    return true;
                });
            }
        }

        private void configureDonatePreference(@NonNull Context context) {
            Preference donatePreference = findPreference("donate");
            if (donatePreference != null) {
                String signingCertificateSHA256Digest = PackageUtils.getSigningCertificateSHA256DigestForPackage(context);
                if (signingCertificateSHA256Digest == null) return;
                String apkRelease = TermuxUtils.getAPKRelease(signingCertificateSHA256Digest);
                if (TermuxConstants.APK_RELEASE_GOOGLE_PLAYSTORE.equals(apkRelease)) return;

                mainHandler.post(() -> {
                    donatePreference.setOnPreferenceClickListener(preference -> {
                        ShareUtils.openUrl(context, TermuxConstants.TERMUX_DONATE_URL);
                        return true;
                    });
                    donatePreference.setVisible(true);
                });
            }
        }
    }

    private static final class SettingsCards extends RecyclerView.ItemDecoration {
        private final Drawable card;
        private final int gap;
        private final int radius;

        SettingsCards(Drawable card, int gap, int radius) {
            this.card = card;
            this.gap = gap;
            this.radius = radius;
        }

        private boolean startsCard(PreferenceGroupAdapter adapter, int position) {
            Preference preference = adapter.getItem(position);
            return preference instanceof PreferenceCategory
                || (preference != null && "about".equals(preference.getKey()));
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                   @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            if (!(parent.getAdapter() instanceof PreferenceGroupAdapter)) return;
            int position = parent.getChildAdapterPosition(view);
            PreferenceGroupAdapter adapter = (PreferenceGroupAdapter) parent.getAdapter();
            if (position > 0 && startsCard(adapter, position)) outRect.top = gap;
        }

        @Override
        public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                           @NonNull RecyclerView.State state) {
            if (!(parent.getAdapter() instanceof PreferenceGroupAdapter)) return;
            PreferenceGroupAdapter adapter = (PreferenceGroupAdapter) parent.getAdapter();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View row = parent.getChildAt(i);
                int position = parent.getChildAdapterPosition(row);
                if (position == RecyclerView.NO_POSITION) continue;
                boolean first = position == 0 || startsCard(adapter, position);
                boolean last = position == adapter.getItemCount() - 1 || startsCard(adapter, position + 1);

                // Extend square edges into adjacent rows and clip the drawable to this row.
                canvas.save();
                canvas.clipRect(row.getLeft(), row.getTop(), row.getRight(), row.getBottom());
                card.setBounds(row.getLeft(), row.getTop() - (first ? 0 : radius),
                    row.getRight(), row.getBottom() + (last ? 0 : radius));
                card.draw(canvas);
                canvas.restore();
            }
        }
    }
}
