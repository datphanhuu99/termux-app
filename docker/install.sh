#!/usr/bin/env bash
# Cài APK debug mới nhất từ output/debug/ lên điện thoại qua adb (cài đè, giữ dữ liệu) rồi mở Termux.
# Chọn máy: ANDROID_SERIAL=<serial> docker/install.sh ; mặc định máy adb đầu tiên.
set -euo pipefail
cd "$(dirname "$0")/.."
apk=$(ls -t output/debug/*.apk 2>/dev/null | head -1)
[ -n "$apk" ] || { echo "Chưa có APK, chạy: docker compose run --rm builder debug" >&2; exit 1; }
serial=${ANDROID_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}
[ -n "$serial" ] || { echo "Không thấy điện thoại: cắm USB hoặc adb connect <ip>:<port>" >&2; exit 1; }
echo "Cài $apk lên $serial"
adb -s "$serial" install -r "$apk"
adb -s "$serial" shell am start -n com.dterm.app/com.termux.app.TermuxActivity >/dev/null
