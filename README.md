# DTerm

DTerm is an Android terminal app focused on working with remote machines from a phone or
tablet. It is a fork of [Termux](https://github.com/termux/termux-app) with its own package
name (`com.dterm.app`), so it installs **side-by-side** with the official Termux app.

## Features

- **SSH hosts**: saved host list, one-tap connect, key management, adaptive keepalive.
- **amux sessions**: list, attach and switch remote multiplexer sessions/windows from the Home screen.
- **File browser across hosts**: browse local storage, DTerm home and remote hosts (SCP/SFTP),
  copy/upload/download between them, share files from other apps to a host.
- **APK install**: install APKs downloaded or built on a remote host directly from the file browser.
- Extra keys bar, command suggestions, clipboard history, app lock, external display / desktop mode,
  Remote Android (adb + scrcpy), Vietnamese and English UI.

## Install

Download the APK from [GitHub Releases](https://github.com/datphanhuu99/termux-app/releases)
(`dterm_*_universal.apk`, or the APK matching your CPU ABI) and install it.

- DTerm uses package `com.dterm.app` and prefix `/data/data/com.dterm.app/files/usr`; it does not
  share data, permissions or content providers with Termux (`com.termux`), so both can be installed at once.
- Termux plugin apps (Termux:API, Termux:Boot, Termux:Widget, Termux:Float, Termux:Styling,
  Termux:Tasker, Termux:X11 integration via sharedUserId) are **not compatible**: they are signed and
  bound to `com.termux`.
- Packages come from the Termux package repositories via a bootstrap rebuilt for the DTerm prefix.

## Build

```sh
./gradlew assembleDebug
```

APKs are written to `app/build/outputs/apk/debug/dterm_*.apk`.

Bootstrap: put bootstrap zips built for prefix `/data/data/com.dterm.app` at
`app/src/main/cpp/bootstrap-<arch>.zip` (`aarch64`, `arm`, `i686`, `x86_64`) and list their sha256 in
`app/bootstrap.properties` (see `app/bootstrap.properties.example`), or pass
`-Pdterm.bootstrap.<arch>=<sha256>`. Without it, the build falls back to downloading the upstream
Termux bootstrap, which is built for `/data/data/com.termux` and will **not** work at runtime.

Maintainer note (local machine only): builds run through Docker with
`/mnt/workspace/datphan/project/_docker/build.sh termux [debug|release|test]`, see `AGENTS.md`.

## Based on Termux, GPLv3

DTerm is based on [Termux](https://github.com/termux/termux-app) by Fredrik Fornwall and the Termux
developers, and is released under the **GPLv3** like the upstream app (see [`LICENSE.md`](LICENSE.md),
which also lists the Apache 2.0 exceptions for `terminal-emulator` / `terminal-view`). All upstream
copyright headers are kept. DTerm is not affiliated with or endorsed by the Termux project; please
report DTerm issues [here](https://github.com/datphanhuu99/termux-app/issues), not to Termux.

The in-app **Settings → Licenses & source** screen shows the same notice and third-party licenses.
