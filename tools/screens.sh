#!/usr/bin/env bash
# Real screenshots of the TV home, taken on an Android TV-sized emulator (1920x1080, 320 dpi = the 960x540 design).
# Run by .github/workflows/screens.yml inside the emulator; needs a debuggable check build (build-apk.sh --unsigned
# --debuggable) signed with a throwaway key: never the TV key.
#   tools/screens.sh <apk> <out-dir>
set -uo pipefail
APK="$1"; OUT="$2"
PKG=com.example.duohome.tv
ACT="$PKG/com.example.duohome.HomeActivity"
PREFS=shared_prefs/duo_home.xml
mkdir -p "$OUT"

alive() { # stop at once when the emulator is gone, instead of waiting for it until the job's time runs out
  if [[ "$(timeout 20 adb get-state 2>/dev/null)" != "device" ]]; then
    echo "::error::The emulator stopped (not the app): no more screenshots in this run." >&2
    exit 3
  fi
}
shot() { # name
  sleep "${WAIT:-2}"
  alive
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "shot $1 ($(wc -c < "$OUT/$1.png") bytes)"
}
start_home() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$ACT" > /dev/null
  sleep 14
}
set_pref() { # name value (added when the prefs file does not have it yet)
  if adb shell "run-as $PKG grep -q 'name=\"$1\"' $PREFS"; then
    adb shell "run-as $PKG sed -i 's#<string name=\"$1\">[^<]*</string>#<string name=\"$1\">$2</string>#' $PREFS"
  else
    adb shell "run-as $PKG sed -i 's#</map>#    <string name=\"$1\">$2</string></map>#' $PREFS"
  fi
}

adb shell settings put global window_animation_scale 1
adb install -r -g "$APK" || exit 1
adb shell cmd package set-home-activity "$ACT" || true
adb shell wm size
adb shell wm density

# First start: runs the design-B migration and writes the prefs file.
start_home
WAIT=1 shot 00-first-start
adb shell "run-as $PKG ls shared_prefs" || true
adb shell "run-as $PKG grep -o 'tv_backdrop_[a-z_]*\">[^<]*' $PREFS" || true
# The first start asks for the city; answer it as "later" would, so the rest of the shots show the home itself.
adb shell am force-stop "$PKG"
adb shell "run-as $PKG sed -i 's#</map>#    <boolean name=\"tv_city_chosen\" value=\"true\" /></map>#' $PREFS"
adb shell "run-as $PKG grep -c tv_city_chosen $PREFS" || true

# Every wallpaper, as the home first appears.
for id in b_google_night b_deep_blue b_dusk b_emerald b_light_lines b_aurora b_morning b_sand \
          p_peaks_stars p_earth_night p_red_ridges p_dunes p_misty_valley p_sunrise_beach; do
  set_pref tv_backdrop_id "$id"
  start_home
  WAIT=1 shot "bg-$id"
done

# Focus walk with the remote on one dark and one light wallpaper.
for id in b_google_night b_morning p_misty_valley; do
  set_pref tv_backdrop_id "$id"
  start_home
  shot "walk-$id-0-start"
  adb shell input keyevent DPAD_DOWN;  shot "walk-$id-1-down"
  adb shell input keyevent DPAD_DOWN;  shot "walk-$id-2-down"
  adb shell input keyevent DPAD_DOWN;  shot "walk-$id-3-down"
  adb shell input keyevent DPAD_LEFT;  shot "walk-$id-4-left"
  adb shell input keyevent DPAD_UP;    shot "walk-$id-5-up"
  adb shell input keyevent DPAD_UP;    shot "walk-$id-6-up"
  adb shell input keyevent DPAD_UP;    shot "walk-$id-7-up"
done

# Quran playing (the media key reaches the home's player when it has focus); best effort.
set_pref tv_backdrop_id b_google_night
start_home
adb shell input keyevent MEDIA_PLAY
WAIT=12 shot quran-play-night
set_pref tv_backdrop_id b_morning
adb shell am force-stop "$PKG"; adb shell am start -W -n "$ACT" > /dev/null; sleep 10
adb shell input keyevent MEDIA_PLAY
WAIT=12 shot quran-play-morning
adb shell input keyevent MEDIA_PAUSE

# Design A «وضوح هادئ» (Settings → شكل الواجهة): a dark and a light wallpaper, and a short walk.
set_pref tv_face a
for id in b_google_night b_morning p_misty_valley; do
  set_pref tv_backdrop_id "$id"
  start_home
  WAIT=1 shot "a-$id"
done
set_pref tv_backdrop_id b_google_night
start_home
adb shell input keyevent DPAD_DOWN;  shot "a-walk-1-down"
adb shell input keyevent DPAD_DOWN;  shot "a-walk-2-down"
adb shell input keyevent DPAD_LEFT;  shot "a-walk-3-left"
adb shell input keyevent DPAD_DOWN;  shot "a-walk-4-down"
adb shell input keyevent DPAD_DOWN;  shot "a-walk-5-down"
set_pref tv_face b

# Crashes or errors from the app during the run.
adb logcat -d -v brief AndroidRuntime:E '*:S' > "$OUT/crashes.txt" || true
adb logcat -d -v brief | grep -E "duohome|Sara" | grep -E " E/| W/" | tail -200 > "$OUT/app-warnings.txt" || true
echo "crash lines: $(wc -l < "$OUT/crashes.txt")"
