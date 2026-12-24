package com.termux.app.home;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.files.FileBrowserActivity;
import com.termux.app.remote.RemoteAndroidActivity;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostEditor;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** TMX-84: Home = SSH hosts, local sessions and two text links; one accent, shared dimens. */
public final class TermuxHomeView extends LinearLayout {
    private final LinearLayout content;
    private final ScrollView scroll;

    public TermuxHomeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setBackgroundColor(color(R.color.terminal_ui_surface));
        scroll = new ScrollView(context);
        scroll.setId(R.id.termux_home_scroll);
        scroll.setFillViewport(true);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        content = column();
        int padding = dimen(R.dimen.terminal_ui_padding);
        content.setPadding(padding, dimen(R.dimen.terminal_ui_gap), padding, padding);
        scroll.addView(content);
    }

    public void render(TermuxActivity activity) {
        TermuxService service = activity.getTermuxService();
        content.removeAllViews();
        content.addView(header(activity));

        section(R.string.title_ssh_hosts);
        for (SshHost host : SshHostStore.load(activity)) {
            int open = openSessionCount(service, host);
            View row = row(open > 0, host.displayName(), address(host), open > 0 ? String.valueOf(open) : null,
                () -> activity.openSshHost(host), newSessionButton(activity, host));
            row.setOnLongClickListener(v -> {
                showHostActions(activity, host);
                return true;
            });
            ViewCompat.setStateDescription(row, getResources().getString(
                open > 0 ? R.string.state_home_connected : R.string.state_home_not_connected));
        }
        addRow(R.string.action_home_add_host, () -> SshHostEditor.show(activity, null, h -> render(activity), null));

        section(R.string.title_home_local_sessions);
        if (service == null) {
            empty(R.string.msg_home_loading_sessions);
        } else {
            int position = 0;
            for (TermuxSession item : service.getTermuxSessions()) {
                position++;
                TerminalSession session = item.getTerminalSession();
                if (!session.isRunning() || SshLauncher.isManagedSshSession(item)) continue;
                row(true, sessionName(activity, session, position), null, null, () -> activity.openSession(session),
                    chevron());
            }
        }
        addRow(R.string.action_home_new_local_row, () -> activity.createLocalSession(false, null));
        content.addView(links(activity));
    }

    private LinearLayout header(TermuxActivity activity) {
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        int padding = dimen(R.dimen.home_row_padding);
        header.setPadding(padding, 0, 0, 0);
        TextView title = text(getResources().getString(R.string.title_termux_home), R.dimen.home_text_title,
            R.color.terminal_ui_text);
        title.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        ImageButton settings = new ImageButton(getContext());
        settings.setImageResource(R.drawable.ic_settings);
        settings.setColorFilter(color(R.color.terminal_ui_text));
        settings.setBackgroundResource(R.drawable.terminal_ui_text_button);
        settings.setContentDescription(getResources().getString(R.string.action_open_settings));
        settings.setOnClickListener(v -> activity.openSettings());
        int touch = dimen(R.dimen.terminal_ui_touch_target);
        header.addView(settings, new LayoutParams(touch, touch));
        return header;
    }

    /** Long-press on a host replaces the old "manage hosts" screen entry. */
    private void showHostActions(TermuxActivity activity, SshHost host) {
        String[] items = {getResources().getString(R.string.action_ssh_edit),
            getResources().getString(R.string.action_ssh_delete),
            getResources().getString(R.string.action_ssh_msi),
            getResources().getString(R.string.action_ssh_setup_key)};
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(host.displayName())
            .setItems(items, (d, which) -> {
                if (which == 0) SshHostEditor.show(activity, host, h -> render(activity), null);
                else if (which == 1) deleteHost(activity, host);
                else if (which == 2) com.termux.app.msi.MsiActivity.open(activity, host);
                else com.termux.app.ssh.SshKeySetup.install(activity, host);
            })
            .show();
    }

    private void deleteHost(TermuxActivity activity, SshHost host) {
        List<SshHost> hosts = new ArrayList<>(SshHostStore.load(activity));
        String key = SshLauncher.hostKey(host);
        for (int i = hosts.size() - 1; i >= 0; i--) {
            if (key.equals(SshLauncher.hostKey(hosts.get(i)))) hosts.remove(i);
        }
        SshHostStore.save(activity, hosts);
        render(activity);
    }

    /** "Files · Remote" as small text links at the bottom. */
    private LinearLayout links(TermuxActivity activity) {
        LinearLayout links = new LinearLayout(getContext());
        links.setGravity(Gravity.CENTER);
        links.setPadding(0, dimen(R.dimen.terminal_ui_padding), 0, 0);
        links.addView(link(R.string.files_title, () -> FileBrowserActivity.open(activity, null)));
        links.addView(text(getResources().getString(R.string.label_home_link_separator), R.dimen.home_text_link,
            R.color.terminal_ui_secondary));
        links.addView(link(R.string.action_home_remote,
            () -> activity.startActivity(new Intent(activity, RemoteAndroidActivity.class))));
        return links;
    }

    private TextView link(int title, Runnable action) {
        TextView link = text(getResources().getString(title), R.dimen.home_text_link, R.color.terminal_ui_accent);
        link.setGravity(Gravity.CENTER);
        link.setMinHeight(dimen(R.dimen.terminal_ui_touch_target));
        int gap = dimen(R.dimen.terminal_ui_gap);
        link.setPadding(gap, 0, gap, 0);
        link.setBackgroundResource(R.drawable.terminal_ui_text_button);
        link.setOnClickListener(v -> action.run());
        return link;
    }

    /** TMX-86: "+" on a host row starts another session there straight away. */
    private View newSessionButton(TermuxActivity activity, SshHost host) {
        ImageButton add = new ImageButton(getContext());
        add.setImageResource(R.drawable.ic_add);
        add.setColorFilter(color(R.color.terminal_ui_accent));
        add.setBackgroundResource(R.drawable.terminal_ui_text_button);
        add.setContentDescription(getResources().getString(R.string.action_home_new_host_session, host.displayName()));
        add.setOnClickListener(v -> activity.newSshSession(host));
        int touch = dimen(R.dimen.terminal_ui_touch_target);
        add.setLayoutParams(new LayoutParams(touch, touch));
        return add;
    }

    private View chevron() {
        ImageView chevron = new ImageView(getContext());
        chevron.setImageResource(R.drawable.ic_home_chevron);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dimen(R.dimen.terminal_ui_gap));
        chevron.setLayoutParams(params);
        return chevron;
    }

    /** One list row: status dot, title, optional secondary line, optional count, trailing chevron or button. */
    private View row(boolean active, String title, String detail, String count, Runnable action, View trailing) {
        LinearLayout row = rowContainer(action);
        ImageView dot = new ImageView(getContext());
        dot.setImageResource(active ? R.drawable.home_status_dot_on : R.drawable.home_status_dot_off);
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams dotParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        dotParams.setMarginEnd(dimen(R.dimen.home_row_padding));
        row.addView(dot, dotParams);

        LinearLayout labels = column();
        TextView name = text(title, R.dimen.home_text_body, R.color.terminal_ui_text);
        singleLine(name);
        labels.addView(name);
        if (detail != null) {
            TextView secondary = text(detail, R.dimen.home_text_secondary, R.color.terminal_ui_secondary);
            singleLine(secondary);
            labels.addView(secondary);
        }
        row.addView(labels, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        if (count != null) {
            TextView number = text(count, R.dimen.home_text_secondary, R.color.terminal_ui_accent);
            LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.setMarginStart(dimen(R.dimen.terminal_ui_gap));
            row.addView(number, params);
        }
        row.addView(trailing);
        return row;
    }

    /** A "+ ..." row in the accent colour at the end of a section. */
    private void addRow(int title, Runnable action) {
        LinearLayout row = rowContainer(action);
        TextView label = text(getResources().getString(title), R.dimen.home_text_body, R.color.terminal_ui_accent);
        singleLine(label);
        row.addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    private LinearLayout rowContainer(Runnable action) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dimen(R.dimen.terminal_ui_touch_target));
        int padding = dimen(R.dimen.home_row_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);
        row.setPadding(padding, gap, padding, gap);
        row.setBackgroundResource(R.drawable.terminal_ui_text_button);
        row.setFocusable(true);
        ViewCompat.setScreenReaderFocusable(row, true);
        row.setOnClickListener(v -> action.run());
        content.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    private String address(SshHost host) {
        return host.port == SshHost.DEFAULT_PORT
            ? getResources().getString(R.string.label_home_host_address, host.user, host.host)
            : getResources().getString(R.string.label_home_host_address_port, host.user, host.host, host.port);
    }

    static int openSessionCount(TermuxService service, SshHost host) {
        if (service == null) return 0;
        int count = 0;
        List<SshHost> profile = Collections.singletonList(host);
        for (TermuxSession item : service.getTermuxSessions()) {
            if (item.getTerminalSession().isRunning() && SshLauncher.findSessionHost(item, profile) != null) count++;
        }
        return count;
    }

    /** Home always opens at the top instead of wherever it was last scrolled. */
    public void scrollToTop() {
        scroll.scrollTo(0, 0);
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    public static String sessionName(Context context, TerminalSession session, int number) {
        return session.mSessionName == null || session.mSessionName.isEmpty()
            ? context.getString(R.string.label_terminal_numbered_session, number) : session.mSessionName;
    }

    public static boolean isLocalShell(TermuxSession session) {
        return session.isDefaultShell() && !session.getExecutionCommand().isPluginExecutionCommand;
    }

    public static TerminalSession findRunningHost(TermuxService service, SshHost host) {
        if (service != null) {
            for (TermuxSession item : service.getTermuxSessions()) {
                if (item.getTerminalSession().isRunning() && SshLauncher.matchesHost(item, host))
                    return item.getTerminalSession();
            }
        }
        return null;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(VERTICAL);
        return layout;
    }

    private void section(int title) {
        TextView view = text(getResources().getString(title), R.dimen.home_text_section, R.color.terminal_ui_secondary);
        view.setTypeface(null, Typeface.BOLD);
        int padding = dimen(R.dimen.home_row_padding);
        view.setPadding(padding, dimen(R.dimen.terminal_ui_padding), padding, dimen(R.dimen.terminal_ui_gap));
        ViewCompat.setAccessibilityHeading(view, true);
        content.addView(view);
    }

    private void empty(int message) {
        TextView view = text(getResources().getString(message), R.dimen.home_text_secondary,
            R.color.terminal_ui_secondary);
        int padding = dimen(R.dimen.home_row_padding);
        view.setPadding(padding, 0, padding, dimen(R.dimen.terminal_ui_gap));
        content.addView(view);
    }

    private void singleLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(size));
        view.setTextColor(color(color));
        return view;
    }

    private int color(int resource) {
        return ContextCompat.getColor(getContext(), resource);
    }

    private int dimen(int resource) {
        return getResources().getDimensionPixelSize(resource);
    }
}
