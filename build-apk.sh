#!/usr/bin/env bash
# Builds SaraHome (car edition) without Gradle: aapt2 -> ecj -> d8 -> zipalign -> apksigner.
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
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$ROOT/../.android-sdk}}"

# The newest stable tools as of November 2026.
BUILD_TOOLS_VERSION=37.0.0
PLATFORM_VERSION=android-37.2
ECJ_VERSION=3.46.100
MIN_SDK=26
TARGET_SDK=37
# versionCode / versionName: keep equal to BUILD_VERSION.txt and app/build.gradle (checked below).
VERSION_CODE=124
VERSION_NAME=4.10.5-car

BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
PLATFORM="$SDK/platforms/$PLATFORM_VERSION"
OUT="$ROOT/app/build/manual"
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

# 3. Tools.
for required in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$BT/core-lambda-stubs.jar" "$PLATFORM/android.jar"; do
  if [[ ! -e "$required" ]]; then
    echo "Missing: $required" >&2
    echo "Install them with: sdkmanager \"platforms;$PLATFORM_VERSION\" \"build-tools;$BUILD_TOOLS_VERSION\"," \
         "then set ANDROID_HOME to the SDK folder." >&2
    exit 1
  fi
done

ECJ="$ROOT/tools/ecj.jar"
ecj_expected_sha1() {
  curl -L --fail --silent --show-error \
    "https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/$ECJ_VERSION/ecj-$ECJ_VERSION.jar.sha1" | tr -d '[:space:]' | cut -c1-40
}
if [[ ! -f "$ECJ" ]] || ! java -jar "$ECJ" -version 2>/dev/null | grep -q "$ECJ_VERSION"; then
  mkdir -p "$ROOT/tools"
  ECJ_URL="https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/$ECJ_VERSION/ecj-$ECJ_VERSION.jar"
  curl -L --fail --silent --show-error "$ECJ_URL" -o "$ECJ.part"
  # Check the download against the checksum Maven Central publishes for it.
  EXPECTED_SHA1="$(ecj_expected_sha1)"
  ACTUAL_SHA1="$(python3 -c 'import hashlib,sys; print(hashlib.sha1(open(sys.argv[1],"rb").read()).hexdigest())' "$ECJ.part")"
  if [[ "$EXPECTED_SHA1" != "$ACTUAL_SHA1" ]]; then
    rm -f "$ECJ.part"
    echo "ecj.jar checksum mismatch (expected $EXPECTED_SHA1, got $ACTUAL_SHA1)" >&2
    exit 1
  fi
  mv "$ECJ.part" "$ECJ"
fi

# 4. Resources, code, dex.
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/generated" "$OUT/dex"
"$BT/aapt2" compile -o "$OUT/resources.zip" --dir "$ROOT/app/src/main/res"
"$BT/aapt2" link -o "$OUT/unsigned.apk" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -I "$PLATFORM/android.jar" --java "$OUT/generated" \
  -A "$ROOT/app/src/main/assets" \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --replace-version \
  "$OUT/resources.zip"

find "$ROOT/app/src/main/java" "$OUT/generated" -name '*.java' | sort > "$OUT/sources.txt"
# core-lambda-stubs.jar supplies java.lang.invoke for lambdas (Gradle adds it the same way); d8 desugars them.
java -jar "$ECJ" -encoding UTF-8 -source 1.8 -target 1.8 -nowarn \
  -bootclasspath "$PLATFORM/android.jar:$BT/core-lambda-stubs.jar" -d "$OUT/classes" @"$OUT/sources.txt"
python3 - "$OUT/classes" "$OUT/classes.jar" <<'PY'
import os, sys, zipfile
base, target = sys.argv[1:]
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as z:
    for root, dirs, files in os.walk(base):
        dirs.sort()
        for name in sorted(files):
            path = os.path.join(root, name)
            z.write(path, os.path.relpath(path, base))
PY
"$BT/d8" --min-api "$MIN_SDK" --lib "$PLATFORM/android.jar" --output "$OUT/dex" "$OUT/classes.jar"
cp "$OUT/unsigned.apk" "$OUT/unsigned-with-dex.apk"
# d8 writes classes2.dex, classes3.dex... once the app grows past one dex file; ship all of them.
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned-with-dex.apk" ./*.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned-with-dex.apk" "$OUT/aligned.apk"

# 5. Sign with the shared key and check.
if [[ $UNSIGNED -eq 1 ]]; then
  cp "$OUT/aligned.apk" "$ROOT/app/build/SaraHome-$VERSION_NAME-UNSIGNED.apk"
  echo "UNSIGNED check build: $ROOT/app/build/SaraHome-$VERSION_NAME-UNSIGNED.apk (cannot be installed)"
  exit 0
fi
APK="$ROOT/app/build/SaraHome-$VERSION_NAME.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass env:SARA_KS_PASS_INTERNAL --key-pass env:SARA_KEY_PASS_INTERNAL \
  --out "$APK" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK"
echo "APK: $APK (version $VERSION_NAME, code $VERSION_CODE)"
