#!/usr/bin/env bash
# Build a Sloth Browser APK from this shell plus a base APK you supply.
#
# What is not here, on purpose:
#   * the base APK (the app's own build) - we are not entitled to redistribute it
#   * the signing key - without it the result cannot install over an existing copy
#
# Usage:
#   BASE_APK=... KEYSTORE=... KS_PASS=... KEY_PASS=... ./tools/build.sh 1223
#
# The dex split matters: classes4 is the app's navigation dex, with AddressFace.paint
# routed into SlothShell.own (tools/hook_nav.py builds that from the base). classes5 is
# the shell plus the older patch classes. classes2 holds the app's settings; packaging it
# changes only the DNS default for new installs (tools/dns_default.py).
set -euo pipefail

VERSION="${1:?usage: build.sh <versionCode>}"
# Bash 5.2 treats an apostrophe inside ${parameter:?word} as a quote, even when
# the expansion is double-quoted, and then the script does not parse.
: "${BASE_APK:?set BASE_APK to the app release apk}"
: "${KEYSTORE:?set KEYSTORE to the signing keystore}"
: "${KS_PASS:?set KS_PASS}"
: "${KEY_PASS:?set KEY_PASS}"
: "${ANDROID_HOME:?set ANDROID_HOME}"
: "${JAVA_HOME:?set JAVA_HOME}"

# The base is the published 1108 release: the app's own build, before any shell. A different
# file is a different app, and the hook would still run on it, so it is refused. A new base
# (a newer engine) is a deliberate change to this line, made with the new-base procedure in
# docs/RELEASING.md.
BASE_SHA256="c6cec08107d57ffc9b566051accb54b7df814ffd1ec616a3a59c0a6f2850089e"
actual="$(sha256sum "$BASE_APK" | awk '{print $1}')"
if [ "$actual" != "$BASE_SHA256" ]; then
    echo "base APK sha256 $actual is not the 1108 release ($BASE_SHA256)"
    exit 1
fi

HERE="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${OUT:-$HERE/build}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}"
API="${API:-36}"
# versionCode of BASE_APK, rewritten to VERSION in the manifest
BASE_VERSION="${BASE_VERSION:-1108}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$OUT" "$WORK/classes" "$WORK/dex"

echo "== compile the shell against the stubs"
javac -source 8 -target 8 -classpath "$ANDROID_HOME/platforms/android-$API/android.jar" \
    -sourcepath "$HERE/stubs" -d "$WORK/classes" \
    "$HERE/src/patches/com/sloth/browser/"*.java \
    "$HERE/src/main/java/com/sloth/browser/"*.java

echo "== dex it"
"$BUILD_TOOLS/d8" --release --min-api 26 --lib "$ANDROID_HOME/platforms/android-$API/android.jar" \
    --output "$WORK/dex" "$WORK/classes/com/sloth/browser/"*.class

echo "== hook the base navigation dex into the shell"
python3 "$HERE/tools/hook_nav.py" "$BASE_APK" "$WORK/classes4.dex"

echo "== unpack the base and swap the dexes"
python3 "$HERE/tools/build_apk2.py" "$BASE_APK" "$WORK/unsigned.apk" "$BASE_VERSION" "$VERSION" \
    "$WORK/classes4.dex" "$WORK/dex/classes.dex"

echo "== drop the base signature block"
python3 - "$WORK/unsigned.apk" "$WORK/clean.apk" <<'PY'
import sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
drop = {"META-INF/SLOTH.SF", "META-INF/SLOTH.RSA", "META-INF/MANIFEST.MF"}
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
    for item in zin.infolist():
        if item.filename in drop:
            continue
        clone = zipfile.ZipInfo(item.filename, date_time=item.date_time)
        clone.compress_type = item.compress_type
        clone.external_attr = item.external_attr
        clone.internal_attr = item.internal_attr
        zout.writestr(clone, zin.read(item.filename))
PY

echo "== align and sign"
"$BUILD_TOOLS/zipalign" -p -f 4 "$WORK/clean.apk" "$WORK/aligned.apk"
# Passwords go by environment, so they never appear in a process listing.
export KS_PASS KEY_PASS
if [ -n "${LINEAGE:-}" ]; then
    # A rotation build: LINEAGE is a record (docs/signing/) in which OLD_KEYSTORE's key
    # hands over to KEYSTORE's. A phone holding a build signed with the old key accepts
    # this one without an uninstall. Android 9+ reads the rotation from the v3 block; the
    # v1/v2 blocks must be signed by the oldest key, so Android 8 phones on the new key
    # would refuse this file. Rotation builds are for phones on the old key only; public
    # releases are built without LINEAGE.
    : "${OLD_KEYSTORE:?a rotation build needs OLD_KEYSTORE, the oldest key in LINEAGE}"
    : "${OLD_PASS:?set OLD_PASS}"
    export OLD_PASS
    "$BUILD_TOOLS/apksigner" sign \
        --ks "$OLD_KEYSTORE" --ks-key-alias sloth --ks-pass env:OLD_PASS --key-pass env:OLD_PASS \
        --next-signer --ks "$KEYSTORE" --ks-key-alias sloth \
        --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
        --lineage "$LINEAGE" --rotation-min-sdk-version 28 \
        --min-sdk-version 26 --v1-signing-enabled true --v2-signing-enabled true \
        --v3-signing-enabled true \
        --out "$OUT/SlothBrowser-$VERSION.apk" "$WORK/aligned.apk"
else
    "$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-key-alias sloth \
        --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
        --min-sdk-version 26 --v1-signing-enabled true --v2-signing-enabled true \
        --v3-signing-enabled true --out "$OUT/SlothBrowser-$VERSION.apk" "$WORK/aligned.apk"
fi

echo "== gates"
# shell_refs refuses a built shell: the names it checks are string literals in our own
# dex, so they are present by construction. The check belongs on the base.
python3 "$HERE/audit/shell_refs.py" "$BASE_APK" "$HERE/src"
python3 "$HERE/audit/ship_gate.py" "$OUT/SlothBrowser-$VERSION.apk" "$VERSION" "$HERE/src"

sha256sum "$OUT/SlothBrowser-$VERSION.apk"
