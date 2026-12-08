#!/usr/bin/env bash
# Chạy unit test trong Docker (jar Robolectric đã có sẵn trong image).
# Dùng: docker/run-tests.sh [gradle args]   vd: docker/run-tests.sh --tests '*Desktop*'
# Báo cáo HTML: output/test-report/index.html
cd "$(dirname "$0")/.."
HOST_UID=$(id -u) HOST_GID=$(id -g) exec docker compose run --rm builder test "$@"
