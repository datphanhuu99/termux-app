package com.termux.app.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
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
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.Iterator;
import java.util.List;

/** Home actions, saved hosts, and local session history. */
public final class TermuxHomeView extends LinearLayout {
    private final LinearLayout content;
    private final Button newConnection;

    public TermuxHomeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setBackgroundColor(color(R.color.terminal_ui_surface));
        int padding = dimen(R.dimen.terminal_ui_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);

        ScrollView scroll = new ScrollView(context);
        scroll.setId(R.id.termux_home_scroll);
        scroll.setFillViewport(true);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        content = column();
        content.setPadding(padding, padding, padding, gap);
        scroll.addView(content);

        FrameLayout footer = new FrameLayout(context);
        footer.setClipToPadding(false);
        footer.setPadding(padding, gap, padding, padding);
        addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        newConnection = button(R.string.action_home_new_connection, true);
        newConnection.setBackgroundResource(R.drawable.terminal_ui_primary);
        newConnection.setTextColor(color(R.color.terminal_ui_on_accent));
        newConnection.setElevation(dimen(R.dimen.terminal_ui_floating_elevation));
        footer.addView(newConnection, new FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END));
    }

    public void render(TermuxActivity activity) {
        TermuxService service = activity.getTermuxService();
        content.removeAllViews();
        newConnection.setOnClickListener(v -> activity.openSshHosts(true));
        content.addView(heading(R.string.title_termux_home, 34, 0));
        if (service != null && !service.isTermuxSessionsEmpty()) {
            action(R.string.action_home_resume_terminal, activity::resumeTerminal, true);
        }
        LinearLayout tools = new LinearLayout(getContext());
        toolAction(tools, R.string.files_title, () -> FileBrowserActivity.open(activity, null));
        toolAction(tools, R.string.remote_android_title, () -> activity.startActivity(
            new Intent(activity, RemoteAndroidActivity.class)));
        toolAction(tools, R.string.action_open_settings, activity::openSettings);
        addItem(content, tools);

        List<SshHost> hosts = SshHostStore.load(activity);
        List<RecentSessions.Entry> recent = RecentSessions.load(activity);
        section(R.string.title_ssh_hosts);
        if (hosts.isEmpty()) empty(R.string.msg_home_no_hosts);
        for (SshHost host : hosts) {
            LinearLayout card = hostCard(activity, service, host);
            String hostKey = SshLauncher.hostKey(host);
            for (Iterator<RecentSessions.Entry> iterator = recent.iterator(); iterator.hasNext();) {
                RecentSessions.Entry entry = iterator.next();
                if (hostKey.equals(entry.hostKey)) {
                    recentSession(card, activity, service, entry, host);
                    iterator.remove();
                }
            }
            addItem(content, card);
        }
        action(R.string.action_home_manage_hosts, () -> activity.openSshHosts(false), true);
        if (!hosts.isEmpty()) action(R.string.files_browse_host, () -> chooseHostFiles(activity, hosts), true);

        section(R.string.title_home_local_sessions);
        action(R.string.action_home_new_local, () -> activity.createLocalSession(false, null), service != null);
        boolean foundLocal = false;
        if (service != null) {
            int position = 0;
            for (TermuxSession item : service.getTermuxSessions()) {
                position++;
                TerminalSession session = item.getTerminalSession();
                if (!isLocalShell(item) || !session.isRunning()) continue;
                foundLocal = true;
                sessionCard(content, sessionName(activity, session, position), R.string.status_home_running,
                    true, () -> activity.openSession(session));
            }
        }
        if (!foundLocal) empty(service == null ? R.string.msg_home_loading_sessions : R.string.msg_home_no_running);

        section(R.string.title_home_recent_sessions);
        if (recent.isEmpty()) empty(R.string.msg_home_no_recent_other);
        for (RecentSessions.Entry entry : recent) {
            recentSession(content, activity, service, entry, null);
        }

    }

    private LinearLayout hostCard(TermuxActivity activity, TermuxService service, SshHost host) {
        int padding = dimen(R.dimen.terminal_ui_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);
        LinearLayout card = column();
        card.setPadding(padding, gap, padding, 0);
        card.setBackgroundResource(R.drawable.terminal_ui_card);

        LinearLayout header = column();
        header.setMinimumHeight(dimen(R.dimen.terminal_ui_touch_target));
        header.setPadding(0, gap, 0, gap);
        addItem(card, header);
        LinearLayout title = new LinearLayout(getContext());
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title);

        String name = host.displayName();
        String initial = new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
        TextView avatar = text(initial, 20, R.color.terminal_ui_accent);
        avatar.setTypeface(null, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackgroundResource(R.drawable.terminal_ui_badge);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int avatarSize = dimen(R.dimen.terminal_ui_touch_target);
        LayoutParams avatarParams = new LayoutParams(avatarSize, avatarSize);
        avatarParams.setMarginEnd(gap);
        title.addView(avatar, avatarParams);
        TextView nameView = text(name, 18, R.color.terminal_ui_text);
        nameView.setTypeface(null, Typeface.BOLD);
        title.addView(nameView, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        LinearLayout metadata = new LinearLayout(getContext());
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams metadataParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metadataParams.topMargin = gap;
        header.addView(metadata, metadataParams);
        String address = host.port == SshHost.DEFAULT_PORT
            ? getResources().getString(R.string.label_home_ssh_default_address, host.user, host.host, host.sessionName)
            : getResources().getString(R.string.label_home_ssh_address, host.user, host.host, host.port, host.sessionName);
        TextView detail = text(address, 14, R.color.terminal_ui_secondary);
        metadata.addView(detail, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        boolean active = findRunningHost(service, host) != null;
        TextView status = badge(active ? R.string.status_home_ssh_active
            : service == null ? R.string.status_home_ssh_loading : R.string.status_home_ssh_idle, active);
        status.setMaxWidth(2 * avatarSize);
        LayoutParams statusParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        statusParams.setMarginStart(gap);
        metadata.addView(status, statusParams);
        setCardAction(header, R.drawable.terminal_ui_card, service == null ? null : () -> activity.openSshHost(host));
        return card;
    }

    private void recentSession(LinearLayout parent, TermuxActivity activity, TermuxService service,
                               RecentSessions.Entry entry, SshHost host) {
        TerminalSession session = service == null ? null : service.getTerminalSessionForHandle(entry.handle);
        if (session != null) {
            boolean running = session.isRunning();
            String name = session.mSessionName == null || session.mSessionName.isEmpty()
                ? entry.name : session.mSessionName;
            sessionCard(parent, name, running ? R.string.status_home_running : R.string.status_home_transcript,
                running, () -> activity.openSession(session));
        } else if (service == null) {
            sessionCard(parent, entry.name, R.string.msg_home_loading_sessions, false, null);
        } else if (host != null) {
            sessionCard(parent, entry.name, R.string.status_home_reconnect, false, () -> activity.openSshHost(host));
        } else if (entry.hostKey.isEmpty()) {
            sessionCard(parent, entry.name, R.string.status_home_ended, false,
                () -> activity.createLocalSession(entry.failsafe, entry.name));
        } else {
            sessionCard(parent, entry.name, R.string.status_home_host_unavailable, false, null);
        }
    }

    private void chooseHostFiles(TermuxActivity activity, List<SshHost> hosts) {
        String[] names = new String[hosts.size()];
        for (int i = 0; i < names.length; i++) names[i] = hosts.get(i).displayName();
        new android.app.AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.files_browse_host)
            .setItems(names, (d, w) -> FileBrowserActivity.open(activity, hosts.get(w)))
            .show();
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
        content.addView(heading(title, 20, dimen(R.dimen.terminal_ui_padding)));
    }

    private TextView heading(int title, int size, int topPadding) {
        TextView view = text(getResources().getString(title), size, R.color.terminal_ui_text);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(0, topPadding, 0, dimen(R.dimen.terminal_ui_gap));
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    private Button button(int title, boolean enabled) {
        Button button = new Button(getContext());
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(color(enabled ? R.color.terminal_ui_text : R.color.terminal_ui_secondary));
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        button.setEnabled(enabled);
        button.setMinHeight(dimen(R.dimen.terminal_ui_touch_target));
        int horizontal = dimen(R.dimen.terminal_ui_padding);
        int vertical = dimen(R.dimen.terminal_ui_gap);
        button.setPadding(horizontal, vertical, horizontal, vertical);
        return button;
    }

    private void action(int title, Runnable action, boolean enabled) {
        Button button = button(title, enabled);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setBackgroundResource(R.drawable.terminal_ui_pill);
        if (enabled) button.setOnClickListener(v -> action.run());
        addItem(content, button);
    }

    private void toolAction(LinearLayout tools, int title, Runnable action) {
        Button button = button(title, true);
        int gap = dimen(R.dimen.terminal_ui_gap);
        button.setPadding(gap, gap, gap, gap);
        button.setBackgroundResource(R.drawable.terminal_ui_pill);
        button.setOnClickListener(v -> action.run());
        LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        if (tools.getChildCount() > 0) params.setMarginStart(gap);
        tools.addView(button, params);
    }

    private void empty(int message) {
        addItem(content, text(getResources().getString(message), 14, R.color.terminal_ui_secondary));
    }

    private TextView badge(int status, boolean active) {
        TextView badge = text(getResources().getString(status), 12,
            active ? R.color.terminal_ui_accent : R.color.terminal_ui_secondary);
        badge.setGravity(Gravity.CENTER);
        badge.setBackgroundResource(active ? R.drawable.terminal_ui_badge : R.drawable.terminal_ui_neutral_badge);
        int inset = dimen(R.dimen.terminal_ui_pill_inset);
        badge.setPadding(2 * inset, inset, 2 * inset, inset);
        return badge;
    }

    private void sessionCard(LinearLayout parent, String name, int status, boolean active, Runnable action) {
        LinearLayout card = column();
        int padding = dimen(R.dimen.terminal_ui_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);
        card.setPadding(padding, gap, padding, gap);
        card.setMinimumHeight(dimen(R.dimen.terminal_ui_touch_target));
        card.addView(text(name, 15, R.color.terminal_ui_text));
        card.addView(text(getResources().getString(status), 13,
            active ? R.color.terminal_ui_accent : R.color.terminal_ui_secondary));
        setCardAction(card, parent == content ? R.drawable.terminal_ui_card : R.drawable.terminal_ui_inset_card,
            action);
        addItem(parent, card);
    }

    private void setCardAction(View card, int background, Runnable action) {
        card.setBackgroundResource(background);
        ViewCompat.setScreenReaderFocusable(card, true);
        if (action != null) {
            card.setFocusable(true);
            card.setOnClickListener(v -> action.run());
        }
    }

    private void addItem(LinearLayout parent, View item) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dimen(R.dimen.terminal_ui_gap);
        parent.addView(item, params);
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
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
