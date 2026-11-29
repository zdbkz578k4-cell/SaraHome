#!/usr/bin/env bash
# Builds the Galaxy Watch Ultra faces (Watch Face Format, resources only, no code) without Gradle:
#   aapt2 compile -> aapt2 link -> zipalign -> apksigner.
# One APK per face in watchfaces/build/.
#
# Signing, in order:
#   1. $WATCH_KEYSTORE (path) with $WATCH_KEYSTORE_PASS, alias $WATCH_KEY_ALIAS or the only alias in it.
#      Use the same key every time so a new build installs over the previous one.
#   2. Otherwise a throwaway key made for this build. It installs, but the next build has a different key,
#      so the old face must be uninstalled from the watch first.
#
# Usage: ./watchfaces/build-watchfaces.sh [face ...]     (default: every face folder)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$ROOT/../../.android-sdk}}"

BUILD_TOOLS_VERSION=37.0.0
PLATFORM_VERSION=android-37.2
MIN_SDK=33      # Wear OS 4, the first with Watch Face Format v1
TARGET_SDK=34
VERSION_CODE=1
VERSION_NAME=1.0.0

BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
ANDROID_JAR="$SDK/platforms/$PLATFORM_VERSION/android.jar"
OUT="$ROOT/build"

for required in "$BT/aapt2" "$BT/zipalign" "$BT/apksigner" "$ANDROID_JAR"; do
  if [[ ! -e "$required" ]]; then
    echo "Missing: $required" >&2
    echo "Install with: sdkmanager \"platforms;$PLATFORM_VERSION\" \"build-tools;$BUILD_TOOLS_VERSION\", then set ANDROID_HOME." >&2
    exit 1
  fi
done

faces=("$@")
if [[ ${#faces[@]} -eq 0 ]]; then
  for d in "$ROOT"/*/; do [[ -f "$d/AndroidManifest.xml" ]] && faces+=("$(basename "$d")"); done
fi

mkdir -p "$OUT"

# Key
if [[ -n "${WATCH_KEYSTORE:-}" ]]; then
  KEYSTORE="$WATCH_KEYSTORE"
  export WF_KS_PASS="${WATCH_KEYSTORE_PASS:?WATCH_KEYSTORE_PASS is required with WATCH_KEYSTORE}"
  KEY_ALIAS="${WATCH_KEY_ALIAS:-}"
  if [[ -z "$KEY_ALIAS" ]]; then
    mapfile -t aliases < <(keytool -list -keystore "$KEYSTORE" -storepass:env WF_KS_PASS 2>/dev/null \
      | sed -n 's/^\([^,]*\), .*\(PrivateKeyEntry\|keyEntry\).*/\1/p')
    if [[ ${#aliases[@]} -ne 1 ]]; then echo "Set WATCH_KEY_ALIAS (found ${#aliases[@]} keys)." >&2; exit 1; fi
    KEY_ALIAS="${aliases[0]}"
  fi
  echo "Signing with the watch-face key ($KEY_ALIAS)."
else
  KEYSTORE="$OUT/throwaway.keystore"
  export WF_KS_PASS="throwaway-$RANDOM$RANDOM"
  KEY_ALIAS=watchface
  rm -f "$KEYSTORE"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass:env WF_KS_PASS -keypass:env WF_KS_PASS \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=SaraHome Watch Face" >/dev/null 2>&1
  echo "::warning::No WATCH_KEYSTORE: signed with a throwaway key. Uninstall the old face from the watch before installing this build."
fi

for face in "${faces[@]}"; do
  src="$ROOT/$face"
  work="$OUT/$face"
  echo "== $face"
  rm -rf "$work"; mkdir -p "$work/res/font"
  cp -r "$src/res/." "$work/res/"
  cp "$ROOT"/fonts/oxanium_*.ttf "$work/res/font/"

  "$BT/aapt2" compile --dir "$work/res" -o "$work/res.zip"
  "$BT/aapt2" link -o "$work/unsigned.apk" -I "$ANDROID_JAR" \
    --manifest "$src/AndroidManifest.xml" \
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
    "$work/res.zip"
  "$BT/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"
  apk="$OUT/SaraHome-watchface-$face-$VERSION_NAME.apk"
  "$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:WF_KS_PASS --ks-key-alias "$KEY_ALIAS" \
    --key-pass env:WF_KS_PASS --out "$apk" "$work/aligned.apk"
  "$BT/apksigner" verify "$apk"
  echo "Built $apk ($(du -h "$apk" | cut -f1))"
done
rm -f "$OUT/throwaway.keystore"
