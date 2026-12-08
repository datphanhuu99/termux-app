#!/usr/bin/env bash
# Chạy unit test trong container builder. Robolectric cần android-all-instrumented jar;
# Maven Central hay trả 429 nên jar được cache trên host (ROBO_JARS, mặc định ~/.cache/robolectric-jars)
# và chép vào ~/.m2 trong container (Robolectric đọc ~/.m2 trước khi tải).
# Dùng: docker/run-tests.sh [gradle test filter args...]   vd: docker/run-tests.sh --tests '*Desktop*'
set -uo pipefail
cd "$(dirname "$0")/.."
ROBO_JARS=${ROBO_JARS:-$HOME/.cache/robolectric-jars}
mkdir -p "$ROBO_JARS"
HOST_UID=$(id -u) HOST_GID=$(id -g) docker compose run --rm -v "$ROBO_JARS:/robo:ro" --entrypoint bash builder -c '
set -uo pipefail
for j in /robo/android-all-instrumented-*.jar; do
  [ -f "$j" ] || continue
  v=$(basename "$j" .jar); v=${v#android-all-instrumented-}
  d=$HOME/.m2/repository/org/robolectric/android-all-instrumented/$v; mkdir -p "$d"; cp "$j" "$d/"
done
rsync -a --delete --exclude=.git/ --exclude=output/ --exclude=build/ --exclude=.gradle/ --exclude=local.properties /source/ /build/
printf "sdk.dir=%s\n" "$ANDROID_HOME" > /build/local.properties
cd /build
gradle --no-daemon --console=plain :app:testDebugUnitTest --rerun-tasks "$@" > /tmp/test.log 2>&1; rc=$?
grep -E "tests completed|FAILED$|BUILD (SUCCESSFUL|FAILED)" /tmp/test.log | tail -40
r=app/build/test-results/testDebugUnitTest
cat $r/*.xml 2>/dev/null | grep -o "<testsuite [^>]*" | grep -oE "tests=\"[0-9]+\"|failures=\"[0-9]+\"|errors=\"[0-9]+\"" | tr -dc "0-9\n=a-z" | awk -F= "{s[\$1]+=\$2} END{print \"TOTAL tests=\" s[\"tests\"] \" failures=\" s[\"failures\"] \" errors=\" s[\"errors\"]}"
grep -h -A1 "<failure" $r/*.xml 2>/dev/null | grep -oE "message=\"[^\"]{0,200}" | sort | uniq -c | sort -rn | head -10
exit $rc' _ "$@"
