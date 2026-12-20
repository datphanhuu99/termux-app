package com.termux.app.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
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
import com.termux.app.files.LastDirStore;
import com.termux.app.remote.RemoteAndroidActivity;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Home actions, saved hosts, and local session history. */
public final class TermuxHomeView extends LinearLayout {
    private final LinearLayout content;
    private final ScrollView scroll;
    private final Button newConnection;
    private final FrameLayout footer;

    public TermuxHomeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setBackgroundColor(color(R.color.terminal_ui_surface));
        int padding = dimen(R.dimen.terminal_ui_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);

        // TMX-74: the button floats over the list; the list gets bottom room so nothing hides under it.
        FrameLayout frame = new FrameLayout(context);
        addView(frame, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        scroll = new ScrollView(context);
        scroll.setId(R.id.termux_home_scroll);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        frame.addView(scroll, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        content = column();
        content.setPadding(padding, gap, padding, dimen(R.dimen.terminal_ui_touch_target) + 4 * gap);
        scroll.addView(content);

        footer = new FrameLayout(context);
        footer.setClipToPadding(false);
        footer.setPadding(padding, gap, padding, 2 * gap);
        frame.addView(footer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM));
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
        // TMX-78: in landscape the floating button covered host card actions; place it in the list instead.
        boolean landscape = getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int padding = dimen(R.dimen.terminal_ui_padding);
        int gap = dimen(R.dimen.terminal_ui_gap);
        if (newConnection.getParent() != null) ((android.view.ViewGroup) newConnection.getParent()).removeView(newConnection);
        footer.setVisibility(landscape ? GONE : VISIBLE);
        content.setPadding(padding, gap, padding, landscape ? 2 * gap : dimen(R.dimen.terminal_ui_touch_target) + 4 * gap);
        if (!landscape) footer.addView(newConnection, new FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END));
        // TMX-73: open only the add-host dialog; the SSH hosts screen stays out of the way.
        newConnection.setOnClickListener(v ->
            com.termux.app.ssh.SshHostEditor.show(activity, null, h -> render(activity), null));
        content.addView(heading(R.string.title_termux_home, 28, 0));
        if (service != null && !service.isTermuxSessionsEmpty()) {
            Button resume = button(R.string.action_home_resume_terminal, true);
            resume.setBackgroundResource(R.drawable.terminal_ui_primary);
            resume.setTextColor(color(R.color.terminal_ui_on_accent));
            resume.setOnClickListener(v -> activity.resumeTerminal());
            addItem(content, resume);
        }
        LinearLayout tools = new LinearLayout(getContext());
        toolAction(tools, R.string.files_title, R.string.files_title, R.drawable.ic_file_browser_folder,
            () -> FileBrowserActivity.open(activity, null));
        toolAction(tools, R.string.action_home_remote, R.string.remote_android_title, R.drawable.ic_cast,
            () -> activity.startActivity(new Intent(activity, RemoteAndroidActivity.class)));
        toolAction(tools, R.string.action_open_settings, R.string.action_open_settings, R.drawable.ic_settings,
            activity::openSettings);
        content.addView(tools);

        List<SshHost> hosts = SshHostStore.load(activity);
        resumeFiles(activity, hosts);
        List<RecentSessions.Entry> recent = RecentSessions.load(activity);
        content.addView(heading(R.string.title_ssh_hosts, 20, dimen(R.dimen.terminal_ui_gap)));
        if (hosts.isEmpty()) empty(R.string.msg_home_no_hosts);
        for (SshHost host : hosts) {
            List<RecentSessions.Entry> history = new ArrayList<>();
            String hostKey = SshLauncher.hostKey(host);
            for (Iterator<RecentSessions.Entry> iterator = recent.iterator(); iterator.hasNext();) {
                RecentSessions.Entry entry = iterator.next();
                if (hostKey.equals(entry.hostKey)) {
                    history.add(entry);
                    iterator.remove();
                }
            }
            addItem(content, hostCard(activity, service, host, history));
        }
        if (landscape) addItem(content, newConnection);
        action(R.string.action_home_manage_hosts, () -> activity.openSshHosts(false), true);
        if (!hosts.isEmpty()) action(R.string.files_browse_host, () -> chooseHostFiles(activity, hosts), true);

        section(R.string.title_home_local_sessions);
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
        action(R.string.action_home_new_local, () -> activity.createLocalSession(false, null), service != null);

        section(R.string.title_home_recent_sessions);
        if (recent.isEmpty()) empty(R.string.msg_home_no_recent_other);
        for (RecentSessions.Entry entry : recent.subList(0, Math.min(10, recent.size()))) {
            recentSession(content, activity, service, entry);
        }

    }

    private LinearLayout hostCard(TermuxActivity activity, TermuxService service, SshHost host,
                                      List<RecentSessions.Entry> history) {
        int gap = dimen(R.dimen.terminal_ui_gap);
        int touchTarget = dimen(R.dimen.terminal_ui_touch_target);
        LinearLayout card = column();
        int inset = dimen(R.dimen.terminal_ui_pill_inset);
        card.setPadding(gap, inset, gap, inset);
        card.setBackgroundResource(R.drawable.terminal_ui_card);

        List<TerminalSession> running = new ArrayList<>();
        List<RecentSessions.Entry> ended = new ArrayList<>();
        if (service != null) {
            List<SshHost> profile = Collections.singletonList(host);
            for (TermuxSession item : service.getTermuxSessions()) {
                TerminalSession session = item.getTerminalSession();
                if (session.isRunning() && SshLauncher.findSessionHost(item, profile) != null) {
                    running.add(session);
                }
            }
            for (RecentSessions.Entry entry : history) {
                TerminalSession session = service.getTerminalSessionForHandle(entry.handle);
                if (session == null || !session.isRunning()) {
                    ended.add(entry);
                } else if (!running.contains(session)) {
                    running.add(session);
                }
            }
        }

        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout title = new LinearLayout(getContext());
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinimumHeight(touchTarget);
        header.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        String name = host.displayName();
        String initial = new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
        TextView avatar = text(initial, 16, R.color.terminal_ui_accent);
        avatar.setTypeface(null, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackgroundResource(R.drawable.terminal_ui_badge);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int avatarSize = touchTarget - 2 * dimen(R.dimen.terminal_ui_pill_inset);
        LayoutParams avatarParams = new LayoutParams(avatarSize, avatarSize);
        avatarParams.setMarginEnd(gap);
        title.addView(avatar, avatarParams);

        LinearLayout labels = column();
        title.addView(labels, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        TextView nameView = text(name, 16, R.color.terminal_ui_text);
        nameView.setTypeface(null, Typeface.BOLD);
        singleLine(nameView);
        labels.addView(nameView);
        String address = host.port == SshHost.DEFAULT_PORT
            ? getResources().getString(R.string.label_home_ssh_default_address, host.user, host.host, host.sessionName)
            : getResources().getString(R.string.label_home_ssh_address, host.user, host.host, host.port, host.sessionName);
        TextView detail = text(address, 12, R.color.terminal_ui_secondary);
        singleLine(detail);
        labels.addView(detail);

        if (!ended.isEmpty()) {
            Button reconnect = compactButton(R.string.action_home_reconnect);
            reconnect.setOnClickListener(v -> activity.runSshSession(
                "ssh:" + host.displayName(), SshCommandBuilder.connectScript(host)));
            header.addView(reconnect);
        } else {
            boolean active = !running.isEmpty();
            TextView status = badge(active ? R.string.status_home_ssh_active
                : service == null ? R.string.status_home_ssh_loading : R.string.status_home_ssh_idle, active);
            LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.setMarginStart(gap);
            header.addView(status, params);
        }
        if (!running.isEmpty()) {
            setCardAction(title, R.drawable.terminal_ui_card, () -> activity.openSession(running.get(0)));
        } else if (service != null && ended.isEmpty()) {
            setCardAction(title, R.drawable.terminal_ui_card, () -> activity.openSshHost(host));
        }

        for (TerminalSession session : running) {
            String label = sessionName(activity, session, service.getIndexOfSession(session) + 1);
            hostSessionRow(card, label, R.string.status_home_running, () -> activity.openSession(session));
        }
        if (!ended.isEmpty()) addEndedSessions(card, activity, service, ended);
        return card;
    }

    private void addEndedSessions(LinearLayout card, TermuxActivity activity, TermuxService service,
                                  List<RecentSessions.Entry> ended) {
        LinearLayout summary = new LinearLayout(getContext());
        card.addView(summary, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        Button toggle = compactButton(0);
        toggle.setText(getResources().getQuantityString(R.plurals.home_ended_sessions, ended.size(), ended.size()));
        toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        toggle.setTextColor(color(R.color.terminal_ui_text));
        summary.addView(toggle, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        Button clear = compactButton(R.string.action_home_clear);
        clear.setOnClickListener(v -> {
            RecentSessions.clear(activity, ended);
            render(activity);
        });
        summary.addView(clear);

        LinearLayout details = column();
        details.setVisibility(GONE);
        card.addView(details);
        for (RecentSessions.Entry entry : ended) {
            TerminalSession session = service.getTerminalSessionForHandle(entry.handle);
            hostSessionRow(details, entry.name, session == null ? 0 : R.string.status_home_transcript,
                session == null ? null : () -> activity.openSession(session));
        }
        updateEndedToggle(toggle, false);
        toggle.setOnClickListener(v -> {
            boolean expanded = details.getVisibility() == GONE;
            details.setVisibility(expanded ? VISIBLE : GONE);
            updateEndedToggle(toggle, expanded);
        });
    }

    private void updateEndedToggle(Button toggle, boolean expanded) {
        Drawable arrow = ContextCompat.getDrawable(getContext(), R.drawable.ic_home_history_arrow).mutate();
        arrow.setLevel(expanded ? 1 : 0);
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(arrow, null, null, null);
        toggle.setCompoundDrawablePadding(dimen(R.dimen.terminal_ui_pill_inset));
        ViewCompat.setStateDescription(toggle, getResources().getString(
            expanded ? R.string.state_home_expanded : R.string.state_home_collapsed));
    }

    private void hostSessionRow(LinearLayout parent, String name, int status, Runnable action) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        int gap = dimen(R.dimen.terminal_ui_gap);
        row.setPadding(gap, 0, gap, 0);
        if (action != null) row.setMinimumHeight(dimen(R.dimen.terminal_ui_touch_target));
        TextView label = text(name, 14, R.color.terminal_ui_text);
        singleLine(label);
        row.addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        if (status != 0) {
            TextView state = text(getResources().getString(status), 12, R.color.terminal_ui_secondary);
            LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.setMarginStart(gap);
            row.addView(state, params);
        }
        if (action != null) setCardAction(row, R.drawable.terminal_ui_inset_card, action);
        parent.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void recentSession(LinearLayout parent, TermuxActivity activity, TermuxService service,
                               RecentSessions.Entry entry) {
        TerminalSession session = service == null ? null : service.getTerminalSessionForHandle(entry.handle);
        if (session != null) {
            boolean running = session.isRunning();
            String name = session.mSessionName == null || session.mSessionName.isEmpty()
                ? entry.name : session.mSessionName;
            sessionCard(parent, name, running ? R.string.status_home_running : R.string.status_home_transcript,
                running, () -> activity.openSession(session));
        } else if (service == null) {
            sessionCard(parent, entry.name, R.string.msg_home_loading_sessions, false, null);
        } else if (entry.hostKey.isEmpty()) {
            sessionCard(parent, entry.name, R.string.status_home_ended, false,
                () -> activity.createLocalSession(entry.failsafe, entry.name));
        } else {
            sessionCard(parent, entry.name, R.string.status_home_host_unavailable, false, null);
        }
    }

    /** TMX-71: one-tap way back into the folder that was browsed last. */
    private void resumeFiles(TermuxActivity activity, List<SshHost> hosts) {
        LastDirStore store = LastDirStore.of(activity);
        String key = store.lastKey();
        String dir = key == null ? null : store.path(key);
        if (dir == null) return;
        SshHost target = null;
        if (!LastDirStore.LOCAL.equals(key)) {
            for (SshHost host : hosts) if (key.equals(SshLauncher.hostKey(host))) target = host;
            if (target == null) return; // host was deleted
        }
        String name = target == null ? getResources().getString(R.string.desktop_this_device) : target.displayName();
        Button button = button(R.string.files_title, true);
        button.setText(getResources().getString(R.string.files_resume_browse, LastDirStore.label(name, dir)));
        button.setSingleLine();
        button.setEllipsize(TextUtils.TruncateAt.START);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setBackgroundResource(R.drawable.terminal_ui_pill);
        SshHost host = target;
        button.setOnClickListener(v -> FileBrowserActivity.open(activity, host));
        addItem(content, button);
    }

    private void chooseHostFiles(TermuxActivity activity, List<SshHost> hosts) {
        String[] names = new String[hosts.size()];
        for (int i = 0; i < names.length; i++) names[i] = hosts.get(i).displayName();
        new android.app.AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.files_browse_host)
            .setItems(names, (d, w) -> FileBrowserActivity.open(activity, hosts.get(w)))
            .show();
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
        if (title != 0) button.setText(title);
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

    private Button compactButton(int title) {
        Button button = button(title, true);
        int gap = dimen(R.dimen.terminal_ui_gap);
        button.setMinWidth(dimen(R.dimen.terminal_ui_touch_target));
        button.setTextSize(13);
        button.setPadding(gap, 0, gap, 0);
        button.setBackgroundResource(R.drawable.terminal_ui_text_button);
        button.setTextColor(color(R.color.terminal_ui_accent));
        singleLine(button);
        return button;
    }

    private void toolAction(LinearLayout tools, int title, int description, int icon, Runnable action) {
        Button button = compactButton(title);
        button.setBackgroundResource(R.drawable.terminal_ui_card);
        button.setTextColor(color(R.color.terminal_ui_text));
        button.setGravity(Gravity.CENTER);
        int gap = dimen(R.dimen.terminal_ui_gap);
        button.setPadding(gap, gap, gap, gap);
        button.setCompoundDrawablePadding(dimen(R.dimen.terminal_ui_pill_inset));
        if (title != description) button.setContentDescription(getResources().getString(description));
        Drawable drawable = ContextCompat.getDrawable(getContext(), icon).mutate();
        drawable.setTint(color(R.color.terminal_ui_accent));
        int size = 3 * gap;
        drawable.setBounds(0, 0, size, size);
        button.setCompoundDrawables(null, drawable, null, null);
        button.setOnClickListener(v -> action.run());
        LayoutParams params = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        if (tools.getChildCount() > 0) params.setMarginStart(dimen(R.dimen.terminal_ui_gap));
        tools.addView(button, params);
    }

    private void singleLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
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
