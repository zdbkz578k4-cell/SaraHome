#!/usr/bin/env bash
# Cook harness: installs a screenshot build on a running emulator and captures every shot in shots.tsv.
# Usage: tools/shots/capture.sh <apk> <out-dir>. Needs a rootable emulator image (google_apis).
set -uo pipefail
APK="$1"; OUT="$2"; HERE="$(cd "$(dirname "$0")" && pwd)"
PKG=com.example.duohome
mkdir -p "$OUT"
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
adb shell settings put global auto_time 0
adb shell settings put global auto_time_zone 0
adb shell setprop persist.sys.timezone Asia/Riyadh
adb shell settings put system accelerometer_rotation 0
adb emu geo fix 46.6753 24.7136 >/dev/null 2>&1 || true
timeout 180 adb install -r -g "$APK" || exit 1
# Quiet system: the stock launcher ANRs on the emulator, and the immersive-mode hint covers the screen.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
# No display cutout: a car screen has none (the phone profile letterboxes a black band otherwise).
for o in $(adb shell cmd overlay list | tr -d '\r' | grep -oE 'com\.android\.internal\.display\.cutout\.emulation\.[a-z_]+'); do
  adb shell cmd overlay disable "$o" >/dev/null 2>&1
done
adb shell cmd overlay enable com.android.internal.display.cutout.emulation.noCutout >/dev/null 2>&1
echo "devices after setup: $(adb devices | tail -n +2 | tr '\n' ' ')"
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell cmd package set-home-activity $PKG/.HomeActivity >/dev/null 2>&1 || true
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
log="$OUT/capture.log"; : > "$log"
# The shot list is read on fd 3: every adb shell below would otherwise swallow the rest of it from stdin.
while IFS=$'\t' read -r shot size lang theme drive note <&3; do
  case "$shot" in ''|'#'*) continue ;; esac
  adb shell am force-stop $PKG
  adb shell wm size "$size"; adb shell wm density 160
  # Fixed clock so every round shows the same time: 2026-12-01 10:30 Riyadh.
  adb shell "date 120110302026.00" >/dev/null 2>&1 || adb shell "toybox date 120110302026.00" >/dev/null 2>&1
  prefs="<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name=\"ui_language\">$lang</string>
    <string name=\"tv_backdrop_id\">$theme</string>
    <string name=\"tv_day_night_mode\">manual</string>
    <string name=\"drive_mode\">$drive</string>
</map>"
  adb shell "mkdir -p /data/data/$PKG/shared_prefs"
  printf "%s\n" "$prefs" | timeout 30 adb shell "cat > /data/data/$PKG/shared_prefs/duo_home.xml"
  owner="$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')"
  adb shell "chown -R $owner:$owner /data/data/$PKG/shared_prefs; restorecon -R /data/data/$PKG/shared_prefs" >/dev/null 2>&1
  # The system restarts HOME (this app) right after a force-stop, before the new prefs are written: stop it again
  # so the next launch reads them fresh.
  adb shell am force-stop $PKG
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  timeout 60 adb shell am start -W -n $PKG/.HomeActivity >>"$log" 2>&1
  sleep 14
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  sleep 1
  echo "$shot prefs after launch: $(adb shell cat /data/data/$PKG/shared_prefs/duo_home.xml | grep -oE 'name=\"(ui_language|tv_backdrop_id|drive_mode)\">[^<]*' | tr '\n' ' ')" >>"$log"
  timeout 60 adb exec-out screencap -p > "$OUT/$shot.png"
  # Frame-time sample for the shot (measured, not eyeballed).
  timeout 30 adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|50th|90th|99th" | sed "s/^/$shot /" >>"$log"
  echo "$shot $size $lang $theme drive=$drive: $(stat -c %s "$OUT/$shot.png") bytes" | tee -a "$log"
done 3< "$HERE/shots.tsv"
adb logcat -d -b crash > "$OUT/crash.log" 2>/dev/null || true
adb logcat -d | grep -iE "duohome|AndroidRuntime" | tail -400 > "$OUT/logcat.txt" 2>/dev/null || true
