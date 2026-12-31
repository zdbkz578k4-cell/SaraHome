#!/usr/bin/env bash
# Real screenshots of the TV home, taken on an Android TV-sized emulator (1920x1080, 320 dpi = the 960x540 design).
# Run by .github/workflows/screens.yml inside the emulator; needs a debuggable check build (build-apk.sh --unsigned
# --debuggable) signed with a throwaway key: never the TV key.
#   tools/screens.sh <apk> <out-dir>
# Short by default (about 5 minutes): designs B and A, each on a dark and a light wallpaper with a short walk.
# SCREENS_FULL=1: every wallpaper and the long walks too.
# Each shot is printed into the log (base64 JPEG) as soon as it is taken, so a run the emulator ends early
# still gives everything taken until then.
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
  print_shot "$OUT/$1.png"
}
print_shot() { # png -> SHOT-BEGIN / SHOT-DATA lines / SHOT-END in the log
  python3 - "$1" <<'PY' || true
import base64, io, os, sys
from PIL import Image
p = sys.argv[1]
try:
    im = Image.open(p).convert("RGB")
except Exception as e:
    print("SHOT-ERROR", p, e); sys.exit(0)
buf = io.BytesIO(); im.save(buf, "JPEG", quality=85)
data = base64.b64encode(buf.getvalue()).decode()
print("SHOT-BEGIN", os.path.basename(p), im.size[0], im.size[1])
for i in range(0, len(data), 4000):
    print("SHOT-DATA", data[i:i + 4000])
print("SHOT-END", os.path.basename(p))
PY
}
start_home() {
  adb shell am force-stop "$PKG"
  # 4.16.0-tv: how long a cold start takes (Android's own measure) and the home's first frame, in the log.
  echo "START $(adb shell am start -W -n "$ACT" | grep -E 'TotalTime|WaitTime' | tr -s ' ' | tr '\n' ' ')"
  sleep 14
  echo "START first-frame $(adb logcat -d -s SaraStart:I | tail -n 1)"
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

walk() { # prefix
  adb shell input keyevent DPAD_DOWN;  shot "$1-1-down"
  adb shell input keyevent DPAD_DOWN;  shot "$1-2-down"
  adb shell input keyevent DPAD_LEFT;  shot "$1-3-left"
  adb shell input keyevent DPAD_UP;    shot "$1-4-up"
}

# 4.17.0-tv: one home (A and B in one), on a dark and a light wallpaper, with a short walk on each.
for face in b; do
  set_pref tv_face "$face"
  for id in b_google_night b_morning; do
    set_pref tv_backdrop_id "$id"
    start_home
    WAIT=1 shot "$face-$id"
    adb logcat -c
    walk "$face-$id-walk"
    echo "FOCUS $face-$id $(adb logcat -d -s SaraFocus:I | grep -o 'DPAD.*' | tr '\n' ';')"
  done
done
set_pref tv_face b

# The Quran playing in design B (the media key reaches the home's player when it has focus); best effort.
set_pref tv_backdrop_id b_google_night
start_home
adb shell input keyevent MEDIA_PLAY
WAIT=12 shot b-quran-play-night
adb shell input keyevent MEDIA_PAUSE

# 4.17.0-tv: «المزيد» (the memory and its clean, the recent apps; the badge beside the clock shows only when the
# memory is low, so the emulator's top bar has none) and the settings' «سريع», reached the way the owner's remote
# does (no MENU key): up to the top bar (extra presses bounce at the top), left to «المزيد», OK opens the sheet, OK on
# its first button cleans; back, then right to «الإعدادات», OK opens the settings, OK on «سريع»'s first row cleans.
for face in b; do
  set_pref tv_face "$face"
  start_home
  adb logcat -c
  for _ in 1 2 3 4 5; do adb shell input keyevent DPAD_UP; sleep 0.6; done
  WAIT=1 shot "$face-more-up"
  for _ in 1 2 3 4; do adb shell input keyevent DPAD_LEFT; sleep 0.6; done
  WAIT=1 shot "$face-more"
  echo "FOCUS $(adb logcat -d -s SaraFocus:I | grep -o 'DPAD.*' | tr '\n' ';')"
  adb shell input keyevent DPAD_CENTER
  WAIT=2 shot "$face-more-sheet"
  adb shell input keyevent DPAD_UP
  adb shell input keyevent DPAD_UP
  adb shell input keyevent DPAD_CENTER
  WAIT=3 shot "$face-more-clean"
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent DPAD_RIGHT
  WAIT=1 shot "$face-settings-tab"
  adb shell input keyevent DPAD_CENTER
  WAIT=3 shot "$face-settings-quick"
  # 4.17.1-tv: the settings open on the rail's «سريع»; OK goes into its rows (the files first), down to the memory
  adb logcat -c
  adb shell input keyevent DPAD_CENTER
  sleep 0.6
  adb shell input keyevent DPAD_DOWN
  WAIT=1 shot "$face-settings-row"
  adb shell input keyevent DPAD_CENTER
  WAIT=3 shot "$face-settings-clean"
  # back goes to the rail (not out of the settings); down through the other six sections
  adb shell input keyevent BACK
  WAIT=1 shot "$face-settings-rail"
  for n in 2 3 4 5 6 7; do
    adb shell input keyevent DPAD_DOWN
    WAIT=1 shot "$face-settings-s$n"
  done
  echo "SETTINGS crash-check $(adb logcat -d | grep -c 'FATAL EXCEPTION')"
  adb shell input keyevent BACK
  sleep 1
  adb shell input keyevent BACK
done
set_pref tv_face b

# 4.16.1-tv: «استقبال الملفات» end to end: the window (as the settings' «سريع» opens it), the four-digit code read off
# the screen, a wrong code refused, a picture sent from this runner through the TV's port as a phone's browser sends
# it, and the file in the TV's Download/SaraHome. "DROP" lines in the log.
start_home
adb shell am start -n "$ACT" --es sara_open receive > /dev/null
sleep 3
WAIT=1 shot receive-open
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
pin="$(adb shell cat /sdcard/ui.xml 2>/dev/null | python3 -c 'import re,sys; m=re.search("رمز الأمان: \\D*(\\d{4})", sys.stdin.read()); print(m.group(1) if m else "")')"
addr="$(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -o 'http://[0-9.]*:[0-9]*/' | head -n 1)"
port="${addr##*:}"; port="${port%/}"
echo "DROP address=$addr pin-read=$([[ -n "$pin" ]] && echo yes || echo no)"
if [[ -n "$pin" && -n "$port" ]]; then
  adb forward tcp:18080 "tcp:$port" > /dev/null
  echo "DROP page $(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18080/)"
  echo "DROP wrong-code $(curl -s -o /dev/null -w '%{http_code}' -X POST 'http://127.0.0.1:18080/check?pin=0000')"
  echo "DROP right-code $(curl -s -o /dev/null -w '%{http_code}' -X POST "http://127.0.0.1:18080/check?pin=$pin")"
  name="$(python3 -c 'import urllib.parse; print(urllib.parse.quote("صورة من الجوال.png"))')"
  echo "DROP upload $(curl -s -o /dev/null -w '%{http_code}' -X POST --data-binary @"$OUT/00-first-start.png" \
    -H 'Content-Type: application/octet-stream' "http://127.0.0.1:18080/up?pin=$pin&name=$name")"
  echo "DROP sent-bytes $(wc -c < "$OUT/00-first-start.png")"
  sleep 2
  echo "DROP on-tv $(adb shell ls -l /sdcard/Download/SaraHome/ 2>&1 | tr -s ' ' | tail -n +1 | tr '\n' ';')"
  WAIT=1 shot receive-got
  adb shell input keyevent DPAD_UP
  WAIT=1 shot receive-row-focus
fi
adb shell input keyevent BACK
sleep 1
# Closed: nothing answers on the port any more (curl prints 000).
[[ -n "$port" ]] && echo "DROP after-close $(curl -s -o /dev/null -w '%{http_code}' --max-time 3 http://127.0.0.1:18080/)"
adb forward --remove tcp:18080 > /dev/null 2>&1 || true

if [[ "${SCREENS_FULL:-0}" == 1 ]]; then
  for id in b_deep_blue b_dusk b_emerald b_light_lines b_aurora b_sand \
            p_peaks_stars p_earth_night p_red_ridges p_dunes p_misty_valley p_sunrise_beach; do
    set_pref tv_backdrop_id "$id"
    start_home
    WAIT=1 shot "bg-$id"
  done
fi

# Performance (4.14.3-tv): Android's own frame counts for the home, at rest (the light wave and the clocks moving)
# and while the remote moves, in each design on the dark wallpaper. "PERF" lines in the log; an emulator draws
# slower than a TV, so the numbers are for comparing two builds on the same runner, not for the TV itself.
perf_report() { # label
  local g
  g="$(adb shell dumpsys gfxinfo "$PKG" | grep -E 'Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile|Number Slow UI thread|Number Slow issue draw commands' | tr -s ' ' | tr '\n' ';')"
  echo "PERF $1 | $g"
  echo "PERF $1 cpu | $(adb shell top -b -n 1 2>/dev/null | grep -m 1 "$PKG" | tr -s ' ')"
}
perf_run() { # face
  set_pref tv_face "$1"
  set_pref tv_backdrop_id b_google_night
  start_home
  adb shell dumpsys gfxinfo "$PKG" reset > /dev/null
  sleep 15
  perf_report "$1-rest-15s"
  adb shell dumpsys gfxinfo "$PKG" reset > /dev/null
  for k in DOWN DOWN LEFT LEFT UP RIGHT UP UP RIGHT DOWN; do adb shell input keyevent "DPAD_$k"; sleep 0.7; done
  perf_report "$1-remote-10-keys"
  adb shell input keyevent MEDIA_PLAY
  sleep 4
  adb shell dumpsys gfxinfo "$PKG" reset > /dev/null
  sleep 10
  perf_report "$1-playing-10s"
  adb shell input keyevent MEDIA_PAUSE
}
perf_run b
set_pref tv_face b

# Crashes or errors from the app during the run.
adb logcat -d -v brief AndroidRuntime:E '*:S' > "$OUT/crashes.txt" || true
adb logcat -d -v brief | grep -E "duohome|Sara" | grep -E " E/| W/" | tail -200 > "$OUT/app-warnings.txt" || true
echo "crash lines: $(wc -l < "$OUT/crashes.txt")"
echo "===== crashes.txt"; cat "$OUT/crashes.txt"
echo "===== app-warnings.txt"; cat "$OUT/app-warnings.txt"
