# Security review — 2026-10-22

Scope: targeted static review of Android manifest, signing/build configuration,
file share/view receivers, external command service, file provider, bootstrap
installation, help WebView, terminal clipboard handling, and Docker configuration.
This is not a complete audit or an assurance that the APK is free of malware.
No APK/device testing, dependency CVE scan, binary/bootstrap audit, or upstream
source provenance comparison was performed. No application code changed in this review.

## P1: Shared filename can escape the receive directory

`app/src/main/java/com/termux/app/api/file/FileReceiverActivity.java:147` trusts
`OpenableColumns.DISPLAY_NAME` from a content provider. The dialog preserves that
name. At lines 215–216 the application constructs `new File(receiveDir, name)`
and opens a truncating FileOutputStream, without rejecting separators, resolving
containment, checking symlinks or confirming overwrite.

An external application can reach exported share/view aliases. If the user
accepts saving a maliciously named attachment, `../` can target other files
writable by Termux, including shell startup files. Malicious shell startup
content could execute during a later shell launch. This requires user interaction;
it is not a demonstrated unauthenticated remote command execution.

Confirmed with a temporary Java harness using the same File/FileOutputStream
operations: `downloads/../audit-sentinel.txt` overwrote an existing sentinel in
its parent directory. The Android intent-to-save chain has not been tested on-device.

Fix: reject non-basename names, ensure destination canonical parent is the intended
directory, prevent following destination symlinks, and use exclusive creation or
explicit overwrite confirmation. Cover traversal, existing files and symlinks in tests.

Reference: https://developer.android.com/privacy-and-security/risks/untrustworthy-contentprovider-provided-filename

## P1 when used as a trusted daily installation: public debug signing key

`app/build.gradle:80–85` uses `app/testkey_untrusted.jks`, with its credentials
available in source. This is an intentional development configuration, not a
leaked private production secret. Anyone possessing the key can produce APKs
with that signing identity. If a user accepts a malicious compatible update,
the signature will not distinguish its author. The manifest also declares a
shared UID, making signing identity especially important for companion apps.

Use a release signed with a private key. Do not distribute debug APKs as a trusted
production build. This finding does not imply automatic installation of malicious APKs.

## P2: External content copied without size/time bounds on UI thread

`FileReceiverActivity.java:162–220` copies a ContentProvider input stream directly
in a dialog callback, without a byte limit, cancellation or read timeout. A slow,
very large or nonterminating stream can freeze the UI or consume storage after
the user confirms saving. Input streams are also not reliably closed on cancellation.

Fix: copy in a worker with cancellation and a size policy, close streams on all
paths and remove partial files on failure. Device-level impact has not been tested.

## Security-sensitive features and positive controls

- RunCommandService requires the manifest RUN_COMMAND permission and checks
  `allow-external-apps` before execution and before configuring file-based results.
- Main TermuxService and internal receivers are not exported; DocumentsProvider
  is guarded by MANAGE_DOCUMENTS. Backup is disabled.
- TermuxOpenReceiver.ContentProvider checks canonical paths and external-app
  policy, and forces protected properties files read-only. This is not a proof
  against all path/symlink races; those were not exercised.
- Bootstrap downloads use HTTPS and pinned SHA-256 checks in app/build.gradle.
  The embedded binaries and their contents were not independently audited.
- Help WebView does not enable JavaScript in the inspected class.
- OSC 52 output can write the clipboard while the activity is visible
  (`TerminalEmulator.java:2850`, `TermuxTerminalSessionActivityClient.java:184`).
  This is terminal functionality, but untrusted output can replace copied text.
- Broad storage permissions, shell execution and external-app integrations are
  intentional capabilities. Granting shell execution to a third-party app should
  be treated as granting access to the Termux environment, not to a narrow command.
- Docker downloads SDK tools and Gradle via HTTPS without separately verifying
  their archives; base image is tag-pinned rather than digest-pinned. A release
  supply-chain hardening pass should pin digests/checksums and verify dependencies.

Recommendation: fix file reception before treating this fork as suitable for
sensitive use, use privately signed release builds, leave external-app execution
disabled unless required, and avoid untrusted scripts/plugins. Follow with APK
analysis and on-device tests, including manifest merge and dependency verification.
