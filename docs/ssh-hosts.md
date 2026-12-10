# Saved SSH hosts (T-026)

Open **SSH hosts** from the terminal menu. Add a host with its username,
address, port (default 22), optional private key path and session name
(default `main`). Tap its row to open a foreground terminal and attach
`amux new -A -s main`. If amux is missing or exits with a nonzero status,
Termux tries tmux. If that fallback is needed and tmux is missing, a login
shell opens. Long-press a row to edit, install its public key or delete it.
Hosts persist across app restarts.

**Generate SSH key** creates `~/.ssh/id_ed25519` without replacing an existing
private key and asks for an optional passphrase. **Copy public key** copies
only the default `.pub` file. For custom identities, install the matching
`.pub` via the host menu or copy it manually. **Install key** may prompt for
the server password interactively to bootstrap access; the app never stores
that password. Normal connections explicitly allow only public-key SSH
authentication. Encrypted keys may prompt for their passphrase; an SSH agent
can avoid repeated prompts. Verify the server fingerprint on first use.

SSH keepalives detect an unresponsive connection (15 seconds, 3 misses).
Exit status 255 retries with delays of 2, 4, 8, 16, then at most 30 seconds.
A connection lasting at least 30 seconds resets the failure count; 20
consecutive shorter failures stop retries. Detaching successfully does not
reconnect. Ctrl+C stops reconnecting. Android process termination or force
stop requires reopening the saved host; remote multiplexer state survives
only as long as its server session does.

## Manual acceptance checks

1. Generate a key, copy/install the public key, and save a host. Restart the
   app and confirm the host remains. Edit and delete a second test host.
2. Tap the host and confirm the remote session is `main`. Detach and tap the
   host again; confirm the same remote session is attached.
3. Test a server with tmux only and confirm it attaches to tmux. With amux
   installed, verify that an amux startup error also attaches to tmux. A
   server without either multiplexer opens a shell.
4. Disable networking during a connection, wait for keepalive detection,
   then restore it. Confirm the same session reattaches. During retry, press
   Ctrl+C and confirm no further attempts occur.
5. With a host allowing password login but no authorized key, normal Connect
   must fail without asking for its password. The explicit Install key
   action may ask interactively. Check that no password field exists in the
   saved-host form. Test key passphrase prompts separately.
6. On a small screen with the keyboard open, scroll the host form and save.

## Choosing the session (T-123)

After tapping a host, a quick picker offers **Default session (main)** or
**Enter session…**. A typed name that already exists on the server is joined;
a new name creates that session (`amux new -A -s <name>`, same tmux
fallback). Names may only contain letters, digits, `.`, `_` and `-` and may not
start with `-`; anything else is rejected before connecting. Terminals opened
on a typed session are still recognised as belonging to the saved host (amux
tabs, file transfer). If a terminal for the chosen session is already running,
it is reopened instead of starting a second connection.

## Remote window tabs (T-034)

1. Attach to a saved host and create two windows in the remote session. Open
   **amux tabs** from the three-dot menu, then repeat with the **amux** button
   in the shortcut row. Check the window indexes and names and confirm the
   active window is highlighted.
2. From another remote client, rename a window and trigger monitored activity
   or a bell. Check that the name and alert dot update within one polling
   interval (about two seconds on a responsive connection).
3. Tap a different window. Check that the sheet closes and that the attached
   terminal switches in under a second with a warm SSH connection. Repeat
   on a tmux-only host and from a named session opened via the three-dot menu.
4. Delete the saved host while its terminal is open, then try opening the
   sheet. Verify the short missing-host message. Repeat with a saved host
   whose SSH connection is unavailable and check the load error.

Build with `docker compose run --rm builder debug`; never invoke the Gradle
wrapper on the host. SSH unit tests also execute generated scripts with
local SSH/sleep and multiplexer stand-ins; these do not replace device and
real-server checks.
