#!/usr/bin/env bash
# Builds SaraHome (car edition) with Gradle (5.4.0-car: the launcher now carries SmartTube's engine and player,
# engine/stengine, which needs Kotlin, protobuf and Maven libraries; the old aapt2/ecj/d8 path could not build it).
# The submodule engine/SmartTube must be checked out: git submodule update --init --recursive --depth 1
#
# Signing: ONLY with the car edition's own key app/sara-car.keystore (made for 4.5.12-car), so each new car APK
# installs over the previous one. The script never makes a key of its own: without this key it stops
# (an APK signed with any other key = "App not installed").
#   No password lives in the repository (see docs/SIGNING.md). Values come from, in order:
#   Password: $SARA_KEYSTORE_PASS, or storePassword= in the untracked keystore.properties (project root).
#   Alias:    $SARA_KEY_ALIAS, or keyAlias= in keystore.properties, or the only alias in the keystore.
#   Key password: $SARA_KEY_PASS, or keyPassword= in keystore.properties, or the store password.
#   Keystore file: $SARA_KEYSTORE_FILE, or storeFile= in keystore.properties (relative to app/), or app/sara-car.keystore.
#
# Usage:  ./build-apk.sh             signed APK in app/build/
#         ./build-apk.sh --unsigned  compile-and-package check only; the APK it leaves cannot be installed
# (--direct, used by older notes, is accepted and changes nothing.)
# Environment: SARA_ABIS=x86_64 builds for the emulator instead of the car's ARM (the screenshots);
#              SARA_GRADLE_ARGS adds arguments to Gradle (e.g. an --init-script with a Maven mirror).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$ROOT/../.android-sdk}}"

# apksigner checks the result; Gradle (wrapper 9.9.2, Android Gradle 9.5.3) does the build.
BUILD_TOOLS_VERSION=37.0.0
# versionCode / versionName: keep equal to BUILD_VERSION.txt and app/build.gradle (checked below).
VERSION_CODE=142
VERSION_NAME=5.7.1-car

BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
PROPS_FILE="$ROOT/keystore.properties"
# Reads one key=value line from the untracked keystore.properties (no shell evaluation of its contents).
ks_prop() {
  [[ -f "$PROPS_FILE" ]] || return 0
  sed -n "s/^[[:space:]]*$1[[:space:]]*[=:][[:space:]]*//p" "$PROPS_FILE" | tr -d '\r' | sed 's/[[:space:]]*$//' | head -n 1
}
KS_FILE_REL="${SARA_KEYSTORE_FILE:-$(ks_prop storeFile)}"
KS_FILE_REL="${KS_FILE_REL:-sara-car.keystore}"
case "$KS_FILE_REL" in
  /*) KEYSTORE="$KS_FILE_REL" ;;
  *)  KEYSTORE="$ROOT/app/$KS_FILE_REL" ;;
esac
GRADLE_FILE="$ROOT/app/build.gradle"

UNSIGNED=0
for arg in "$@"; do
  case "$arg" in
    --unsigned) UNSIGNED=1 ;;
    --direct) ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

# 1. The version must be the same in all three places, or the device won't see the APK as an update.
file_name="$(sed -n 's/^versionName=//p' "$ROOT/BUILD_VERSION.txt")"
file_code="$(sed -n 's/^versionCode=//p' "$ROOT/BUILD_VERSION.txt")"
gradle_name="$(sed -n "s/.*versionName *=\{0,1\} *'\([^']*\)'.*/\1/p" "$GRADLE_FILE")"
gradle_code="$(sed -n 's/.*versionCode *=\{0,1\} *\([0-9]*\).*/\1/p' "$GRADLE_FILE")"
if [[ "$file_name" != "$VERSION_NAME" || "$gradle_name" != "$VERSION_NAME" \
      || "$file_code" != "$VERSION_CODE" || "$gradle_code" != "$VERSION_CODE" ]]; then
  echo "Version mismatch: build-apk.sh $VERSION_NAME/$VERSION_CODE, BUILD_VERSION.txt $file_name/$file_code," \
       "app/build.gradle $gradle_name/$gradle_code" >&2
  exit 1
fi

# 2. The car key, before any work is done.
if [[ $UNSIGNED -eq 0 ]]; then
  if [[ ! -f "$KEYSTORE" ]]; then
    echo "Missing the car signing key: $KEYSTORE" >&2
    echo "Put sara-car.keystore back there (it comes with the car source since 4.5.12-car). A new key would not install over the car's copy." >&2
    exit 1
  fi
  KS_PASS="${SARA_KEYSTORE_PASS:-$(ks_prop storePassword)}"
  if [[ -z "$KS_PASS" ]]; then
    echo "No keystore password: set SARA_KEYSTORE_PASS or create keystore.properties (see docs/SIGNING.md)." >&2
    exit 1
  fi
  export SARA_KS_PASS_INTERNAL="$KS_PASS"
  KEY_ALIAS="${SARA_KEY_ALIAS:-$(ks_prop keyAlias)}"
  if [[ -z "$KEY_ALIAS" ]]; then
    mapfile -t aliases < <(keytool -list -keystore "$KEYSTORE" -storepass:env SARA_KS_PASS_INTERNAL 2>/dev/null \
      | sed -n 's/^\([^,]*\), .*\(PrivateKeyEntry\|keyEntry\).*/\1/p')
    if [[ ${#aliases[@]} -ne 1 ]]; then
      echo "Cannot tell which key to use in the keystore (found ${#aliases[@]}): set SARA_KEY_ALIAS." >&2
      exit 1
    fi
    KEY_ALIAS="${aliases[0]}"
  fi
  export SARA_KEY_PASS_INTERNAL="${SARA_KEY_PASS:-$(ks_prop keyPassword)}"
  if [[ -z "$SARA_KEY_PASS_INTERNAL" ]]; then
    export SARA_KEY_PASS_INTERNAL="$KS_PASS"
  fi
fi

# 3. Tools and the engine's source.
if [[ ! -x "$BT/apksigner" ]]; then
  echo "Missing: $BT/apksigner" >&2
  echo "Install it with: sdkmanager \"build-tools;$BUILD_TOOLS_VERSION\", then set ANDROID_HOME to the SDK folder." >&2
  exit 1
fi
if [[ ! -f "$ROOT/engine/SmartTube/MediaServiceCore/youtubeapi/src/main/java/com/liskovsoft/youtubeapi/service/YouTubeServiceManager.java" ]]; then
  echo "SmartTube's source is missing: git submodule update --init --recursive --depth 1" >&2
  exit 1
fi
export ANDROID_HOME="$SDK"

# 4. Build. The car key reaches Gradle through the environment only (app/build.gradle reads it).
GRADLE_ARGS=(--no-daemon --console=plain)
[[ -n "${SARA_ABIS:-}" ]] && GRADLE_ARGS+=("-Pabis=$SARA_ABIS")
# shellcheck disable=SC2206
[[ -n "${SARA_GRADLE_ARGS:-}" ]] && GRADLE_ARGS+=($SARA_GRADLE_ARGS)
RELEASE_DIR="$ROOT/app/build/outputs/apk/release"
# «جسر OsmAnd» (bridge/osmand, GPLv3): a small app of its own, built and signed with the home.
BRIDGE_DIR="$ROOT/bridge/osmand/build/outputs/apk/release"
BRIDGE_VERSION="$(sed -n "s/^ *versionName = '\(.*\)'.*/\1/p" "$ROOT/bridge/osmand/build.gradle" | head -n 1)"
rm -rf "$RELEASE_DIR" "$BRIDGE_DIR"
rm -f "$ROOT"/app/build/SaraOsmAnd-*.apk
if [[ $UNSIGNED -eq 1 ]]; then
  (cd "$ROOT" && env -u SARA_KEYSTORE_PASS ./gradlew "${GRADLE_ARGS[@]}" -Punsigned :app:assembleRelease :osmandbridge:assembleRelease)
  cp "$RELEASE_DIR/app-release-unsigned.apk" "$ROOT/app/build/SaraHome-$VERSION_NAME-UNSIGNED.apk"
  cp "$BRIDGE_DIR/osmandbridge-release-unsigned.apk" "$ROOT/app/build/SaraOsmAnd-$BRIDGE_VERSION-UNSIGNED.apk"
  echo "UNSIGNED check build: $ROOT/app/build/SaraHome-$VERSION_NAME-UNSIGNED.apk (cannot be installed)"
  echo "UNSIGNED bridge: $ROOT/app/build/SaraOsmAnd-$BRIDGE_VERSION-UNSIGNED.apk"
  exit 0
fi
(cd "$ROOT" && SARA_KEYSTORE_FILE="$KEYSTORE" SARA_KEYSTORE_PASS="$SARA_KS_PASS_INTERNAL" SARA_KEY_ALIAS="$KEY_ALIAS" \
  SARA_KEY_PASS="$SARA_KEY_PASS_INTERNAL" ./gradlew "${GRADLE_ARGS[@]}" :app:assembleRelease :osmandbridge:assembleRelease)

# 5. Check the signatures.
APK="$ROOT/app/build/SaraHome-$VERSION_NAME.apk"
cp "$RELEASE_DIR/app-release.apk" "$APK"
"$BT/apksigner" verify --verbose --print-certs "$APK"
BRIDGE_APK="$ROOT/app/build/SaraOsmAnd-$BRIDGE_VERSION.apk"
cp "$BRIDGE_DIR/osmandbridge-release.apk" "$BRIDGE_APK"
"$BT/apksigner" verify --verbose --print-certs "$BRIDGE_APK"
echo "APK: $APK (version $VERSION_NAME, code $VERSION_CODE)"
echo "Bridge APK: $BRIDGE_APK (version $BRIDGE_VERSION)"
