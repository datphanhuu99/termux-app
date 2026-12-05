package com.termux.app.terminal.io;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;

import androidx.drawerlayout.widget.DrawerLayout;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.crash.CrashLogs;
import com.termux.app.crash.CrashReporter;
import com.termux.app.activities.ExtraKeysSettingsActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.activity.ActivityUtils;

/** Popup config menu opened by the "MENU" extra key. */
public final class TermuxConfigMenu {

    private static final int ID_SETTINGS = 1;
    private static final int ID_KEYBOARD = 2;
    private static final int ID_DRAWER = 3;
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

    private TermuxConfigMenu() {}

    public static void show(TermuxActivity activity, View anchor) {
        show(activity, anchor, null);
    }

    @SuppressLint("RtlHardcoded")
    public static void show(TermuxActivity activity, View anchor, Runnable beforeAction) {
        if (activity == null || anchor == null) return;
        PopupMenu popup = new PopupMenu(activity, anchor);
        Menu menu = popup.getMenu();
        menu.add(Menu.NONE, ID_HOME, 0, R.string.title_termux_home);
        menu.add(Menu.NONE, ID_SSH_HOSTS, 5, R.string.action_config_menu_ssh_hosts);
        menu.add(Menu.NONE, ID_FILES, 6, R.string.files_title);
        menu.add(Menu.NONE, ID_RECENT_CLIPBOARD, 7, R.string.recent_clipboard_title);
        menu.add(Menu.NONE, ID_SETTINGS, 10, R.string.action_config_menu_settings);
        menu.add(Menu.NONE, ID_EXTRA_KEYS, 15, R.string.action_config_menu_extra_keys);
        menu.add(Menu.NONE, ID_ATTACHMENT_FOLDER, 17, R.string.attachment_folder);
        menu.add(Menu.NONE, ID_SUGGEST, 16, activity.getSuggestionBar() != null && activity.getSuggestionBar().isEnabled()
            ? R.string.suggest_turn_off : R.string.suggest_turn_on);
        menu.add(Menu.NONE, ID_APP_LOCK, 18, R.string.app_lock_title);
        menu.add(Menu.NONE, ID_KEYBOARD, 20, R.string.action_toggle_soft_keyboard);
        menu.add(Menu.NONE, ID_DRAWER, 30, R.string.action_config_menu_sessions);
        menu.add(Menu.NONE, ID_CRASH_LOGS, 35, R.string.crash_logs_title);
        menu.add(Menu.NONE, ID_RELOAD, 40, R.string.action_config_menu_reload);
        popup.setOnMenuItemClickListener(item -> {
            CrashReporter.action("Configuration menu / " + item.getTitle());
            if (beforeAction != null) beforeAction.run();
            switch (item.getItemId()) {
                case ID_CRASH_LOGS:
                    CrashLogs.show(activity);
                    return true;
                case ID_HOME:
                    activity.showHome();
                    return true;
                case ID_RECENT_CLIPBOARD:
                    activity.showRecentClipboard();
                    return true;
                case ID_SETTINGS:
                    ActivityUtils.startActivity(activity, new Intent(activity, SettingsActivity.class));
                    return true;
                case ID_SSH_HOSTS:
                    activity.openSshHosts(false);
                    return true;
                case ID_EXTRA_KEYS:
                    ActivityUtils.startActivity(activity, new Intent(activity, ExtraKeysSettingsActivity.class));
                    return true;
                case ID_SUGGEST:
                    if (activity.getSuggestionBar() != null) activity.getSuggestionBar().toggleEnabled();
                    return true;
                case ID_FILES:
                    activity.openFiles();
                    return true;
                case ID_APP_LOCK:
                    activity.getAppLock().configure();
                    return true;
                case ID_ATTACHMENT_FOLDER:
                    activity.getAttachments().configure();
                    return true;
                case ID_KEYBOARD:
                    if (activity.getTermuxTerminalViewClient() != null)
                        activity.getTermuxTerminalViewClient().onToggleSoftKeyboardRequest();
                    return true;
                case ID_DRAWER:
                    DrawerLayout drawer = activity.getDrawer();
                    if (drawer != null) drawer.openDrawer(Gravity.LEFT);
                    return true;
                case ID_RELOAD:
                    activity.reloadExtraKeys();
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }
}
