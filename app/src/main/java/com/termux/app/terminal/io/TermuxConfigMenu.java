package com.termux.app.terminal.io;

import android.content.Intent;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.crash.CrashLogs;
import com.termux.app.crash.CrashReporter;
import com.termux.app.activities.ExtraKeysSettingsActivity;
import com.termux.app.remote.RemoteAndroidActivity;
import com.termux.shared.activity.ActivityUtils;

/** Popup config menu opened by the "MENU" extra key. */
public final class TermuxConfigMenu {

    private static final int ID_SETTINGS = 1;
    private static final int ID_KEYBOARD = 2;
    private static final int ID_SESSIONS = 3;
    private static final int ID_RELOAD = 4;
    private static final int ID_EXTRA_KEYS = 5;
    private static final int ID_SSH_HOSTS = 6;
    private static final int ID_RECENT_CLIPBOARD = 7;
    private static final int ID_HOME = 8;
    private static final int ID_ATTACHMENT_FOLDER = 9;
    private static final int ID_APP_LOCK = 10;
    private static final int ID_FILES = 11;
    private static final int ID_SUGGEST = 12;

    private static final int ID_CRASH_LOGS = 13;
    private static final int ID_REMOTE_ANDROID = 14;

    private TermuxConfigMenu() {}

    public static void show(TermuxActivity activity, View anchor) {
        if (activity == null || anchor == null) return;
        PopupMenu popup = new PopupMenu(activity, anchor);
        Menu menu = popup.getMenu();
        forEachSecondaryAction(activity, (id, order, title, action) ->
            menu.add(Menu.NONE, id, order, title));
        menu.add(Menu.NONE, ID_KEYBOARD, 20, R.string.action_toggle_soft_keyboard);
        menu.add(Menu.NONE, ID_SESSIONS, 30, R.string.action_config_menu_sessions);
        popup.setOnMenuItemClickListener(item -> {
            runAction(activity, item.getItemId(), item.getTitle());
            return true;
        });
        popup.show();
    }

    public interface ActionConsumer {
        void add(int id, int order, int title, Runnable action);
    }

    /** Entries shared by the MENU extra key and the terminal overflow sheet. */
    public static void forEachSecondaryAction(TermuxActivity activity, ActionConsumer consumer) {
        add(activity, consumer, ID_SETTINGS, 10, R.string.action_config_menu_settings);
        add(activity, consumer, ID_REMOTE_ANDROID, 8, R.string.remote_android_title);
        add(activity, consumer, ID_FILES, 6, R.string.files_title);
        add(activity, consumer, ID_HOME, 0, R.string.title_termux_home);
        add(activity, consumer, ID_SSH_HOSTS, 5, R.string.action_config_menu_ssh_hosts);
        add(activity, consumer, ID_RECENT_CLIPBOARD, 7, R.string.recent_clipboard_title);
        add(activity, consumer, ID_EXTRA_KEYS, 15, R.string.action_config_menu_extra_keys);
        add(activity, consumer, ID_SUGGEST, 16, activity.getSuggestionBar() != null
            && activity.getSuggestionBar().isEnabled() ? R.string.suggest_turn_off : R.string.suggest_turn_on);
        add(activity, consumer, ID_ATTACHMENT_FOLDER, 17, R.string.attachment_folder);
        add(activity, consumer, ID_APP_LOCK, 18, R.string.app_lock_title);
        add(activity, consumer, ID_CRASH_LOGS, 35, R.string.crash_logs_title);
        add(activity, consumer, ID_RELOAD, 40, R.string.action_config_menu_reload);
    }

    private static void add(TermuxActivity activity, ActionConsumer consumer, int id, int order, int title) {
        consumer.add(id, order, title, () -> runAction(activity, id, activity.getText(title)));
    }

    private static void runAction(TermuxActivity activity, int id, CharSequence title) {
        CrashReporter.action("Configuration menu / " + title);
        switch (id) {
            case ID_CRASH_LOGS:
                CrashLogs.show(activity);
                return;
            case ID_HOME:
                activity.showHome();
                return;
            case ID_RECENT_CLIPBOARD:
                activity.showRecentClipboard();
                return;
            case ID_SETTINGS:
                activity.openSettings();
                return;
            case ID_SSH_HOSTS:
                activity.openSshHosts(false);
                return;
            case ID_REMOTE_ANDROID:
                ActivityUtils.startActivity(activity, new Intent(activity, RemoteAndroidActivity.class));
                return;
            case ID_EXTRA_KEYS:
                ActivityUtils.startActivity(activity, new Intent(activity, ExtraKeysSettingsActivity.class));
                return;
            case ID_SUGGEST:
                if (activity.getSuggestionBar() != null) activity.getSuggestionBar().toggleEnabled();
                return;
            case ID_FILES:
                activity.openFiles();
                return;
            case ID_APP_LOCK:
                activity.getAppLock().configure();
                return;
            case ID_ATTACHMENT_FOLDER:
                activity.getAttachments().configure();
                return;
            case ID_KEYBOARD:
                activity.toggleTerminalKeyboard();
                return;
            case ID_SESSIONS:
                activity.showQuickSessions();
                return;
            case ID_RELOAD:
                activity.reloadExtraKeys();
                return;
        }
    }
}
