#!/usr/bin/env bash
# Builds SaraHome (TV edition) without Gradle: aapt2 -> ecj -> d8 -> zipalign -> apksigner.
#
# Identity: applicationId com.example.duohome.tv (set here with aapt2 --rename-manifest-package; the Java
# namespace and R stay com.example.duohome), so the TV edition installs beside the car edition and never over it.
#
# Signing: ONLY with the TV edition's own key. The car key is refused. The script never makes a key of its own.
#   Keystore: $SARA_TV_KEYSTORE (a path), else storeFile= in ./keystore.properties (untracked, see .gitignore).
#   Password: $SARA_TV_KEYSTORE_PASS, else storePassword= in keystore.properties.
#   Alias:    $SARA_TV_KEY_ALIAS, else keyAlias= in keystore.properties, else the only alias in the keystore.
#   Key pass: $SARA_TV_KEY_PASS, else keyPassword= in keystore.properties, else the store password.
# Nothing secret is ever printed or written by this script.
#
# Usage:  ./build-apk.sh             signed APK: app/build/SaraHome-<version>-tv.apk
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
# versionCode / versionName / package: keep equal to BUILD_VERSION.txt and app/build.gradle (checked below).
VERSION_CODE=124
VERSION_NAME=4.16.1-tv
APPLICATION_ID=com.example.duohome.tv
JAVA_NAMESPACE=com.example.duohome

BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
PLATFORM="$SDK/platforms/$PLATFORM_VERSION"
OUT="$ROOT/app/build/manual"
GRADLE_FILE="$ROOT/app/build.gradle"
PROPS="$ROOT/keystore.properties"

UNSIGNED=0
DEBUGGABLE=0
for arg in "$@"; do
  case "$arg" in
    --unsigned) UNSIGNED=1 ;;
    # --debuggable: for the screenshot job only (lets adb run-as switch wallpapers); never with a signed build.
    --debuggable) DEBUGGABLE=1 ;;
    --direct) ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done
if [[ $DEBUGGABLE -eq 1 && $UNSIGNED -eq 0 ]]; then
  echo "--debuggable is only allowed with --unsigned (a release must never be debuggable)." >&2
  exit 2
fi
DEBUG_FLAG=()
[[ $DEBUGGABLE -eq 1 ]] && DEBUG_FLAG=(--debug-mode)

# 1. The version and the package must be the same in all places, or the device won't see the APK as an update.
case "$VERSION_NAME" in
  *-tv) ;;
  *) echo "The TV edition's versionName must end in -tv (got $VERSION_NAME)." >&2; exit 1 ;;
esac
file_name="$(sed -n 's/^versionName=//p' "$ROOT/BUILD_VERSION.txt")"
file_code="$(sed -n 's/^versionCode=//p' "$ROOT/BUILD_VERSION.txt")"
file_pkg="$(sed -n 's/^packageName=//p' "$ROOT/BUILD_VERSION.txt")"
gradle_name="$(sed -n "s/.*versionName *=\{0,1\} *'\([^']*\)'.*/\1/p" "$GRADLE_FILE")"
gradle_code="$(sed -n 's/.*versionCode *=\{0,1\} *\([0-9]*\).*/\1/p' "$GRADLE_FILE")"
gradle_pkg="$(sed -n "s/.*applicationId *=\{0,1\} *'\([^']*\)'.*/\1/p" "$GRADLE_FILE")"
if [[ "$file_name" != "$VERSION_NAME" || "$gradle_name" != "$VERSION_NAME" \
      || "$file_code" != "$VERSION_CODE" || "$gradle_code" != "$VERSION_CODE" \
      || "$file_pkg" != "$APPLICATION_ID" || "$gradle_pkg" != "$APPLICATION_ID" ]]; then
  echo "Version/package mismatch: build-apk.sh $VERSION_NAME/$VERSION_CODE/$APPLICATION_ID," \
       "BUILD_VERSION.txt $file_name/$file_code/$file_pkg, app/build.gradle $gradle_name/$gradle_code/$gradle_pkg" >&2
  exit 1
fi

# 2. The TV key, before any work is done.
prop() { [[ -f "$PROPS" ]] && sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$PROPS" | head -n 1 | tr -d '\r' || true; }
if [[ $UNSIGNED -eq 0 ]]; then
  KEYSTORE="${SARA_TV_KEYSTORE:-$(prop storeFile)}"
  if [[ -z "$KEYSTORE" ]]; then
    echo "No TV signing key: set SARA_TV_KEYSTORE (a path) or storeFile= in keystore.properties." >&2
    echo "Use --unsigned for a check build. Never sign the TV edition with the car key." >&2
    exit 1
  fi
  [[ "$KEYSTORE" = /* ]] || KEYSTORE="$ROOT/$KEYSTORE"
  if [[ ! -f "$KEYSTORE" ]]; then
    echo "The TV keystore is missing: $KEYSTORE" >&2
    exit 1
  fi
  case "$(basename "$KEYSTORE" | tr '[:upper:]' '[:lower:]')" in
    *car*) echo "Refusing to sign the TV edition with a car keystore ($(basename "$KEYSTORE"))." >&2; exit 1 ;;
  esac
  export SARA_KS_PASS_INTERNAL="${SARA_TV_KEYSTORE_PASS:-$(prop storePassword)}"
  if [[ -z "$SARA_KS_PASS_INTERNAL" ]]; then
    echo "No keystore password: set SARA_TV_KEYSTORE_PASS or storePassword= in keystore.properties." >&2
    exit 1
  fi
  KEY_ALIAS="${SARA_TV_KEY_ALIAS:-$(prop keyAlias)}"
  if [[ -z "$KEY_ALIAS" ]]; then
    mapfile -t aliases < <(keytool -list -keystore "$KEYSTORE" -storepass:env SARA_KS_PASS_INTERNAL 2>/dev/null \
      | sed -n 's/^\([^,]*\), .*\(PrivateKeyEntry\|keyEntry\).*/\1/p')
    if [[ ${#aliases[@]} -ne 1 ]]; then
      echo "Cannot tell which key to use in the keystore (found ${#aliases[@]}): set SARA_TV_KEY_ALIAS." >&2
      exit 1
    fi
    KEY_ALIAS="${aliases[0]}"
  fi
  export SARA_KEY_PASS_INTERNAL="${SARA_TV_KEY_PASS:-$(prop keyPassword)}"
  if [[ -z "$SARA_KEY_PASS_INTERNAL" ]]; then
    export SARA_KEY_PASS_INTERNAL="$SARA_KS_PASS_INTERNAL"
  fi
  # The car edition's certificate is "CN=SaraHome Car": never sign TV builds with it, whatever the file is called.
  owner="$(keytool -list -v -keystore "$KEYSTORE" -alias "$KEY_ALIAS" -storepass:env SARA_KS_PASS_INTERNAL 2>/dev/null \
    | sed -n 's/^Owner: //p' | head -n 1)"
  if [[ -z "$owner" ]]; then
    echo "Cannot read the key \"$KEY_ALIAS\" in the TV keystore (wrong alias or password?)." >&2
    exit 1
  fi
  if printf '%s' "$owner" | grep -qiE '(^|[^a-z])car([^a-z]|$)'; then
    echo "Refusing to sign the TV edition with the car edition's key ($owner)." >&2
    exit 1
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
  --rename-manifest-package "$APPLICATION_ID" --custom-package "$JAVA_NAMESPACE" \
  -I "$PLATFORM/android.jar" --java "$OUT/generated" \
  -A "$ROOT/app/src/main/assets" \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --replace-version \
  "${DEBUG_FLAG[@]}" "$OUT/resources.zip"

find "$ROOT/app/src/main/java" "$OUT/generated" -name '*.java' | sort > "$OUT/sources.txt"
# core-lambda-stubs.jar supplies java.lang.invoke for lambdas (Gradle adds it the same way); d8 desugars them.
java -jar "$ECJ" -encoding UTF-8 -source 1.8 -target 1.8 \
  -bootclasspath "$PLATFORM/android.jar:$BT/core-lambda-stubs.jar" -d "$OUT/classes" @"$OUT/sources.txt"
# 4.14.1-tv: the home's own calculations (prayer times against the owner's TV photo, the match order, the Arabic
# club names, the league choices) checked on this machine before packaging; a failure stops the build.
rm -rf "$OUT/tests"; mkdir -p "$OUT/tests"
find "$ROOT/tools/tests" -name '*.java' | sort > "$OUT/tests.txt"
java -jar "$ECJ" -encoding UTF-8 -source 1.8 -target 1.8 \
  -cp "$OUT/classes:$PLATFORM/android.jar:$BT/core-lambda-stubs.jar" -d "$OUT/tests" @"$OUT/tests.txt"
java -cp "$OUT/tests:$OUT/classes:$PLATFORM/android.jar" com.example.duohome.SaraTests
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

# 5. Check the identity, then sign with the TV key and check.
built_pkg="$("$BT/aapt2" dump packagename "$OUT/aligned.apk" 2>/dev/null || true)"
if [[ "$built_pkg" != "$APPLICATION_ID" ]]; then
  echo "The APK's package is \"$built_pkg\", expected $APPLICATION_ID." >&2
  exit 1
fi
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
echo "APK: $APK ($APPLICATION_ID, version $VERSION_NAME, code $VERSION_CODE)"
