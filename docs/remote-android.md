# Remote Android

Open **⋮ → Remote Android → Add device**. Enter a name and the target ADB
connection address, for example `10.42.0.200:5555`, a reachable Tailscale
address with its port, or a bracketed IPv6 address with port.

If ADB is missing, choose **Install android-tools**. Termux opens a session
running `pkg install -y android-tools`. Return to Remote Android after the
installation. The manager uses Termux's `$PREFIX/bin/adb` and its normal ADB keys.

Tap the saved device, then **Connect**. If it is unauthorized, unlock the
target and accept the RSA fingerprint prompt, then tap **Connect** again.
Status refreshes while the manager is open. **Disconnect** ends that ADB
connection. Saved devices remain available after restarting Termux. Open the
manager and tap **Connect** again if the transport has dropped.

For Android 11+, enable **Wireless debugging** on the target, then open
**Pair device with pairing code**. In Remote Android, choose **Pair with code**
and enter the pairing address and six-digit code. Then save the connection
address from the target's main Wireless debugging screen and connect. Android
can change the connection port when Wireless debugging is restarted. Edit the
saved address when that happens.

## View the device screen

Tap a saved device and choose **View screen**. The viewer connects to the saved
ADB endpoint, pushes the server to `/data/local/tmp`, starts it with
`app_process`, and opens the H.264 video socket through an ADB forward. The
video fits the view and follows rotation on the target. **Video settings** on
the device menu sets the longest edge, bitrate, and maximum FPS for that
device. The defaults are 1024 px, 4000 kbps, and 30 FPS.

Turn on **Video stats** to show the number of frames submitted for display per
second and mean local latency from receiving a complete frame to submitting
it for display. The reported latency excludes capture, transport, and display
scanout. Static screens can report zero FPS while the connection is healthy.

To test reconnect, interrupt the network with the viewer open, then restore
network access to the same endpoint. The viewer retries while visible and
closes the session when leaving the screen. If Wireless debugging assigns a
new port, edit the saved address. If the local H.264 decoder lacks adaptive
playback, a format change restarts the stream with the new dimensions.

This viewer carries video only. Audio, touch, and keyboard forwarding are
disabled. It uses the Termux `android-tools` package and runs without Termux:X11.

## Bundled server

The APK bundles the unmodified [official scrcpy server v3.3.4](https://github.com/Genymobile/scrcpy/releases/tag/v3.3.4)
at `assets/scrcpy/scrcpy-server-v3.3.4`, with its Apache-2.0 license and
copyright notice. Upstream publishes SHA-256
`8588238c9a5a00aa542906b6ec7e6d5541d9ffb9b5d0f6e1bc0e365e2303079e`
for this binary. The viewer reads the v3.3.4 video header and per-frame
metadata. Keep the server and parser on the same protocol version.
