#!/usr/bin/env bash
set -euo pipefail

variant="${1:-debug}"
case "$variant" in
    debug) task=assembleDebug ;;
    release) task=assembleRelease ;;
    test) task=testDebugUnitTest ;;
    *) echo 'Usage: builder [debug|release|test [gradle args, e.g. --tests "*Desktop*"]]' >&2; exit 2 ;;
esac
if [[ "$variant" != test ]] && (( $# > 1 )); then
    echo 'Usage: builder [debug|release|test [gradle args]]' >&2
    exit 2
fi

# Fail early if signing was requested but is incomplete.
if [[ "$variant" == release && -n "${RELEASE_KEYSTORE:-}" ]]; then
    : "${RELEASE_KEY_ALIAS:?Set RELEASE_KEY_ALIAS}"
    : "${RELEASE_STORE_PASSWORD:?Set RELEASE_STORE_PASSWORD}"
    : "${RELEASE_KEY_PASSWORD:?Set RELEASE_KEY_PASSWORD}"
    [[ -f "$RELEASE_KEYSTORE" ]] || { echo 'Keystore does not exist.' >&2; exit 1; }
fi

# Build in a persistent Linux volume; never change the mounted source tree.
rsync -a --delete \
    --exclude='.git/' --exclude='.agents/' --exclude='.codex/' --exclude='.aws/' \
    --exclude='.signing/' --exclude='.env' --exclude='.env.*' \
    --exclude='output/' --exclude='build/' --exclude='.gradle/' \
    --exclude='.cxx/' --exclude='.externalNativeBuild/' --exclude='local.properties' \
    /source/ /build/
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > /build/local.properties

if [[ "$variant" == test ]]; then
    set +e +o pipefail
    shift
    r=/build/app/build/test-results/testDebugUnitTest
    rm -rf "$r"
    gradle --no-daemon --console=plain ":app:$task" --rerun-tasks "$@" > /tmp/test.log 2>&1; rc=$?
    grep -E "tests completed|FAILED$|BUILD (SUCCESSFUL|FAILED)|error:" /tmp/test.log | tail -40
    cat "$r"/*.xml 2>/dev/null | grep -o "<testsuite [^>]*" | grep -oE "(tests|failures|errors)=\"[0-9]+\"" \
        | tr -d '"' | awk -F= '{s[$1]+=$2} END{print "TOTAL tests=" s["tests"]+0 " failures=" s["failures"]+0 " errors=" s["errors"]+0}'
    grep -h -A1 "<failure" "$r"/*.xml 2>/dev/null | grep -oE 'message="[^"]{0,200}' | sort | uniq -c | sort -rn | head -10
    mkdir -p /output/test-report && rm -rf /output/test-report/* \
        && cp -r /build/app/build/reports/tests/testDebugUnitTest/. /output/test-report/ 2>/dev/null \
        && chown -R "${HOST_UID:-1000}:${HOST_GID:-1000}" /output/test-report
    exit $rc
fi

# AGP 8.13 uses Gradle 8.13; the repository wrapper currently points to Gradle 9.
# Delete old APKs so a successful run cannot export an obsolete variant.
rm -rf "/build/app/build/outputs/apk/$variant"
gradle --no-daemon --console=plain ":app:$task"

staging=$(mktemp -d /output/.apk-XXXXXXXX)
trap 'rm -rf "$staging"' EXIT
shopt -s nullglob
apks=(/build/app/build/outputs/apk/"$variant"/*.apk)
(( ${#apks[@]} > 0 )) || { echo 'Build produced no APK files.' >&2; exit 1; }
for apk in "${apks[@]}"; do
    name=$(basename "$apk")
    if [[ "$variant" == release && -n "${RELEASE_KEYSTORE:-}" ]]; then
        name="${name%.apk}-signed.apk"
        apksigner sign --ks "$RELEASE_KEYSTORE" --ks-key-alias "$RELEASE_KEY_ALIAS" \
            --ks-pass env:RELEASE_STORE_PASSWORD --key-pass env:RELEASE_KEY_PASSWORD \
            --out "$staging/$name" "$apk"
        apksigner verify "$staging/$name"
    else
        cp "$apk" "$staging/$name"
    fi
done
mkdir -p "/output/$variant"
rm -f "/output/$variant/"*.apk "/output/$variant/"*.idsig
cp "$staging/"*.apk "/output/$variant/"
chmod 644 "/output/$variant/"*.apk
chown -R "${HOST_UID:-1000}:${HOST_GID:-1000}" "/output/$variant"
echo "APK exported to output/$variant/:"
ls -lh "/output/$variant/"*.apk
if [[ "$variant" == release && -z "${RELEASE_KEYSTORE:-}" ]]; then
    echo 'Release APK is unsigned. Configure a keystore to produce an installable release APK.'
fi
