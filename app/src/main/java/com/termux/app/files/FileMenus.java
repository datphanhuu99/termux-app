package com.termux.app.files;

import android.view.Gravity;
import android.view.Menu;
import android.view.View;

import androidx.appcompat.widget.PopupMenu;

import com.termux.R;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** TMX-90: popup menus of the Files toolbar (machine switcher, ⋮ actions). */
final class FileMenus {
    private FileMenus() {}

    /** Plain list; {@code chosen} gets the index of the tapped item. */
    static void show(View anchor, List<String> items, IntConsumer chosen) {
        PopupMenu popup = popup(anchor);
        for (int i = 0; i < items.size(); i++) popup.getMenu().add(Menu.NONE, i, i, items.get(i));
        popup.setOnMenuItemClickListener(item -> { chosen.accept(item.getItemId()); return true; });
        popup.show();
    }

    /** "This device" then the saved hosts; the shown machine is checked. Null = this device. */
    static void machines(View anchor, List<SshHost> hosts, String selectedKey, Consumer<SshHost> chosen) {
        PopupMenu popup = popup(anchor);
        Menu menu = popup.getMenu();
        menu.add(0, 0, 0, R.string.desktop_this_device).setChecked(LastDirStore.LOCAL.equals(selectedKey));
        for (int i = 0; i < hosts.size(); i++) {
            menu.add(0, i + 1, i + 1, hosts.get(i).displayName())
                .setChecked(SshLauncher.hostKey(hosts.get(i)).equals(selectedKey));
        }
        menu.setGroupCheckable(0, true, true);
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            chosen.accept(id == 0 ? null : hosts.get(id - 1));
            return true;
        });
        popup.show();
    }

    private static PopupMenu popup(View anchor) {
        return new PopupMenu(anchor.getContext(), anchor, Gravity.NO_GRAVITY, 0, R.style.TermuxPopupMenu);
    }
}
