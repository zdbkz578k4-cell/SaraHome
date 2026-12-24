#!/usr/bin/env bash
# Cook harness: installs a screenshot build on a running emulator and captures every shot in shots.tsv.
# Usage: tools/shots/capture.sh <apk> <out-dir>. Needs a rootable emulator image (google_apis).
set -uo pipefail
APK="$1"; OUT="$2"; ONLY="${3:-}"; HERE="$(cd "$(dirname "$0")" && pwd)"
PKG=com.example.duohome
mkdir -p "$OUT"
# Every adb call has a time limit: when the emulator's GPU (swiftshader) crashes, the device vanishes and a bare
# adb call waited until the job's 25-minute limit (r29: S07, S16, S24; r30: S03, S15, S20, S21). Calls that already
# carry their own «timeout N adb» use the binary directly and keep their limit.
ADB_BIN="$(command -v adb)"
adb() { timeout 90 "$ADB_BIN" "$@"; }
alive() { [[ "$(timeout 15 "$ADB_BIN" get-state 2>/dev/null | tr -d '\r')" == device ]]; }
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
adb shell settings put global auto_time 0
adb shell settings put global auto_time_zone 0
adb shell setprop persist.sys.timezone Asia/Riyadh
adb shell settings put system accelerometer_rotation 0
adb emu geo fix 46.6753 24.7136 >/dev/null 2>&1 || true
timeout 180 adb install -r -g "$APK" || exit 1
# A live device log and the runner's free memory, written as they happen: when the emulator vanishes they keep its last
# seconds (the logs pulled at the end of a shot are lost with it).
adb logcat -c >/dev/null 2>&1 || true
("$ADB_BIN" logcat -v time '*:W' > "$OUT/live-${ONLY:-all}.txt" 2>&1 &)
(while sleep 3; do echo "$(date +%T) $(free -m | sed -n 2p)"; done > "$OUT/mem-${ONLY:-all}.txt" 2>&1 &)
# Quiet system: the stock launcher ANRs on the emulator, and the immersive-mode hint covers the screen.
echo "devices after setup: $(adb devices | tail -n +2 | tr '\n' ' ')"
adb shell settings put secure immersive_mode_confirmations confirmed
# Not set as HOME: the system relaunches HOME after every force-stop, and stopping it again drops the emulator.
sleep 20  # let the stock launcher settle so it does not raise an ANR dialog over the shots
adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
log="$OUT/capture-${ONLY:-all}.log"; : > "$log"
# One plain first run, so the app's own one-time migrations (editorial_v470 and the rest) have written their flags;
# every shot then edits only its keys in that file. A bare file would be "migrated" back to the default theme.
DATA=/data/data/$PKG/shared_prefs
timeout 60 adb shell am start -W -n $PKG/.HomeActivity >/dev/null 2>&1
sleep 12
adb shell am force-stop $PKG
# A slow emulator can be stopped before the first run writes its flags: then «editorial_v470» ran inside the shot
# and turned a night shot into the day backdrop (r29 S19, S23). Wait for the flag, and launch again once if missing.
for try in 1 2 3; do
  adb shell "grep -q editorial_v470 $DATA/duo_home.xml" 2>/dev/null && break
  echo "first run: migration flags not written yet (try $try)" >>"$log"
  timeout 60 adb shell am start -W -n $PKG/.HomeActivity >/dev/null 2>&1
  sleep 15
done
adb shell am force-stop $PKG
adb shell "cp $DATA/duo_home.xml /data/local/tmp/base.xml" || echo "no base prefs" >>"$log"
# The shot list is read on fd 3: every adb shell below would otherwise swallow the rest of it from stdin.
while IFS=$'\t' read -r shot size lang theme drive note skyat <&3; do
  case "$shot" in ''|'#'*) continue ;; esac
  if [[ -n "$ONLY" && ",$ONLY," != *",$shot,"* ]]; then continue; fi
  if ! alive; then
    echo "$shot: the emulator is gone (its GPU crashed); stopping so the job can try a fresh one" | tee -a "$log"
    exit 3
  fi
  adb shell am force-stop $PKG
  adb shell wm size "$size"; adb shell wm density 160
  # The guest clock is left alone: a large jump drops the adb connection to the emulator (runs 4-6).
  keys="    <string name=\"ui_language\">$lang</string>
    <string name=\"tv_backdrop_id\">$theme</string>
    <string name=\"tv_day_night_mode\">manual</string>
    <string name=\"drive_mode\">$drive</string>
    <boolean name=\"editorial_v470\" value=\"true\" />
    <boolean name=\"bg_manual_v481\" value=\"true\" />
    <boolean name=\"car_gps_init_v457\" value=\"true\" />"
  # «سماء اليوم» at a set time of today in Riyadh (the harness cannot move the emulator's clock).
  if [[ -n "${skyat:-}" ]]; then
    ms="$(date -u -d "$(date -u +%F) ${skyat} +0300" +%s)000"
    keys="$keys
    <long name=\"sky_at\" value=\"$ms\" />"
  fi
  # «+always=night»: the colours as one tap on the quick menu left them until 5.7.0.
  if [[ "$note" == *+always=* ]]; then
    v="${note#*+always=}"; keys="${keys/>manual</>${v%% *}<}"
  fi
  # «+tapped=night:-1»: that tile tapped for the night colours in the night of so many days from today (0: this one).
  if [[ "$note" == *+tapped=* ]]; then
    v="${note#*+tapped=}"; v="${v%% *}"
    keys="$keys
    <string name=\"tv_day_night_tapped\">${v%%:*}@n$(TZ=Asia/Riyadh date -d "${v##*:} day" +%Y-%-j)</string>"
  fi
  # The bottom bar goes down 5 s after the last touch: the shots keep it up (their taps need it), except «+dockhide».
  if [[ "$note" != *+dockhide* ]]; then
    keys="$keys
    <boolean name=\"dock_autohide\" value=\"false\" />"
  fi
  # «+noglass»: the cards on their own grounds, as they are when «البطاقات الزجاجية» is turned off.
  if [[ "$note" == *+noglass* ]]; then
    keys="$keys
    <boolean name=\"glass_on\" value=\"false\" />"
  fi
  # «np ...»: the right card's slot on «يُشغَّل الآن»; «np granted ...» also gives the notification access first.
  if [[ "$note" == np* ]]; then
    keys="$keys
    <boolean name=\"np_front\" value=\"true\" />"
  fi
  # «+park» anywhere in the note: a car left 25 minutes ago in Riyadh, with a note; «+trip»: a sample trip, day and month for the board.
  if [[ "$note" == *+park* ]]; then
    now="$(date +%s)000"
    keys="$keys
    <long name=\"park_lat\" value=\"4627649464155766482\" />
    <long name=\"park_lng\" value=\"4631765781377518368\" />
    <long name=\"park_at\" value=\"$((now - 1500000))\" />
    <float name=\"park_acc\" value=\"8.0\" />
    <boolean name=\"park_auto\" value=\"true\" />
    <string name=\"park_note\">الدور B2 · عمود 14</string>"
  fi
  if [[ "$note" == *+trip* ]]; then
    st="$(( $(date +%s) - 3000 ))000"
    keys="$keys
    <string name=\"trip_stats\">42.6,2460000,128.0,2,1500000,$st;118.3,6120000,131.0,5,2700000,$st;1240.5,61200000,142.0,48,21600000,$st;;;0;0;0;0</string>"
  fi
  # «+week»: a sample week (this week and the last) for the weekly report; the week named as the app names it.
  if [[ "$note" == *+week* ]]; then
    st="$(( $(date +%s) - 3000 ))000"; y="$(date +%Y)"; u="$((10#$(date +%U)))"
    [[ "$(date -d "$y-01-01" +%w)" != "0" ]] && u=$((u + 1))
    keys="$keys
    <string name=\"trip_stats\">42.6,2460000,128.0,2,1500000,$st;118.3,6120000,131.0,5,2700000,$st;1240.5,61200000,142.0,48,21600000,$st;;;0;0;0;0;412.4,26400000,138.0,19,5400000,$st,3,120000,88.0;380.0,24000000,141.0,15,5000000,$st,6,420000,64.0;$y-W$u</string>
    <int name=\"speed_alert\" value=\"120\" />"
  fi
  # «+care»: an odometer and maintenance dates (oil soon, the inspection in 12 days, the rest later).
  if [[ "$note" == *+care* ]]; then
    day=86400000; nowms="$(date +%s)000"
    keys="$keys
    <long name=\"mt_odo\" value=\"84210000\" />
    <long name=\"mt_oil_km\" value=\"79610000\" />
    <long name=\"mt_tyres_km\" value=\"77310000\" />
    <long name=\"mt_inspection_due\" value=\"$((nowms + 12 * day))\" />
    <long name=\"mt_insurance_due\" value=\"$((nowms + 122 * day))\" />
    <long name=\"mt_registration_due\" value=\"$((nowms + 457 * day))\" />
    <long name=\"mt_battery_due\" value=\"$((nowms + 61 * day))\" />
    <string name=\"mt_reminded_day\">x</string>"
  fi
  # 4.9.0-car: the greeting only where the note asks for it («+greet»); 
  if [[ "$note" == *+greet* ]]; then
    keys="$keys
    <boolean name=\"greet_on\" value=\"true\" />
    <string name=\"greet_name\">سلطان</string>"
  else
    keys="$keys
    <boolean name=\"greet_on\" value=\"false\" />"
  fi
  # «+fuel»: five months of fill-ups ending today, the odometer at the last one.
  if [[ "$note" == *+fuel* ]]; then
    d=86400; t="$(date +%s)"; flog=""; odo=80000
    for i in 0 1 2 3 4 5 6 7 8 9 10 11; do
      ago=$(( (11 - i) * 12 )); odo=$((odo + 520 + i * 7))
      flog="$flog$( [[ -n "$flog" ]] && echo ";")$(( (t - ago * d) ))000,$((90 + (i * 37) % 60)).00,$odo.0"
    done
    keys="$keys
    <string name=\"fuel_log\">$flog</string>
    <long name=\"mt_odo\" value=\"$((odo * 1000))\" />"
  fi
  # «+rain»: the weather now is rain (a fresh reading, so the live weather draws its drops; later keys win).
  if [[ "$note" == *+rain* ]]; then
    keys="$keys
    <int name=\"wx_code\" value=\"63\" />
    <long name=\"wx_time\" value=\"$(date +%s)000\" />"
  fi
  # «+rem»: two reminders (one at the car's start, one on arriving home).
  if [[ "$note" == *+rem* ]]; then
    rl="$(printf '1\tخذ ملف الأوراق للمكتب\t0\t\t0.0\t0.0\n2\tاشترِ خبز وحليب\t1\tالبيت\t24.7136\t46.6753')"
    keys="$keys
    <string name=\"rem_list\">$rl</string>"
  fi
  # «+prof»: two drivers.
  if [[ "$note" == *+prof* ]]; then
    keys="$keys
    <string name=\"prof_names\">[&quot;سلطان&quot;,&quot;السائق ٢&quot;]</string>
    <int name=\"prof_cur\" value=\"0\" />"
  fi
  if [[ "$note" == *+valet* ]]; then
    keys="$keys
    <string name=\"valet_pin\">1234</string>"
  fi
  # «+fm=ID»: the radio station ID is the one loaded (the play button then plays it).
  if [[ "$note" == *+fm=* ]]; then
    fm="${note#*+fm=}"; fm="${fm%%[ ,]*}"
    keys="$keys
    <int name=\"tv_quran_mode\" value=\"2\" />
    <string name=\"radio_fm_id\">$fm</string>"
  fi
  # «+tube=ID»: the card's last YouTube video is ID (a touch on the card then plays it, SmartTube's engine).
  if [[ "$note" == *+tube=* ]]; then
    tid="${note#*+tube=}"; tid="${tid%%[ ,]*}"
    keys="$keys
    <string name=\"tube_last_id\">$tid</string>
    <long name=\"tube_last_pos\" value=\"0\" />"
  fi
  # «+nav=DIST:TURN:EXIT:SECONDS:METRES:STREET»: OsmAnd guides (the card's turn strip, «nav_demo»); _ is a space.
  if [[ "$note" == *+nav=* ]]; then
    nv="${note#*+nav=}"; nv="${nv%%[ ,]*}"; nv="${nv//:/|}"; nv="${nv//_/ }"
    keys="$keys
    <string name=\"nav_demo\">$nv</string>"
  fi
  # «+voice=KEY»: a reciter's Quran radio is the one loaded; «+surah=N:SERVER»: surah N by the reciter of that address.
  if [[ "$note" == *+voice=* ]]; then
    vk="${note#*+voice=}"; vk="${vk%%[ ,]*}"
    keys="$keys
    <int name=\"tv_quran_mode\" value=\"0\" />
    <string name=\"tv_quran_radio_url\">https://backup.qurango.net/radio/$vk</string>"
  fi
  if [[ "$note" == *+surah=* ]]; then
    sk="${note#*+surah=}"; sk="${sk%%[ ,]*}"
    keys="$keys
    <int name=\"tv_quran_mode\" value=\"1\" />
    <int name=\"tv_quran_surah_num\" value=\"${sk%%:*}\" />
    <string name=\"tv_quran_reciter_server\">https://${sk#*:}/</string>"
  fi
  # «+usb»: a USB drive that waits for the driver's permission («فلاش جديد»).
  if [[ "$note" == *+usb* ]]; then
    keys="$keys
    <string name=\"usb_demo\">1:1</string>"
  fi
  # «+mp3»: MP3 files on a memory card and on the box (sound.sh), there before the home opens.
  if [[ "$note" == *+mp3* ]]; then
    . "$HERE/sound.sh"
    sound_files 2>&1 | sed "s/^/$shot mp3: /" >>"$log"
    SOUND_CARD="$(adb shell sm list-volumes public | tr -d '\r' | head -1 | cut -d' ' -f1)"
  fi
  # «+favs=ID:ID»: the favourite stations; «+heard=ID:ID»: the ones heard last.
  if [[ "$note" == *+favs=* ]]; then
    fv="${note#*+favs=}"; fv="${fv%%[ ,]*}"
    keys="$keys
    <string name=\"radio_fm_favs\">${fv//:/|}</string>"
  fi
  if [[ "$note" == *+heard=* ]]; then
    fv="${note#*+heard=}"; fv="${fv%%[ ,]*}"
    keys="$keys
    <string name=\"radio_recent\">${fv//:/|}</string>"
  fi
  # «+keep=PKG:PKG»: the apps protected from the memory cleaning (its «لا تُلمس» group).
  if [[ "$note" == *+keep=* ]]; then
    kp="${note#*+keep=}"; kp="${kp%%[ ,]*}"
    keys="$keys
    <set name=\"ram_keep\">$(printf '<string>%s</string>' ${kp//:/ })</set>"
  fi
  if [[ "$note" == "np granted"* ]]; then
    adb shell cmd notification allow_listener $PKG/$PKG.SaraMediaListener >>"$log" 2>&1
  fi
  printf '%s\n' "$keys" | timeout 30 adb shell "cat > /data/local/tmp/keys.xml"
  adb shell "rm -f $DATA/*.bak; grep -vE 'name=\"(ui_language|tv_backdrop_id|tv_day_night_mode|tv_day_night_tapped|daynight_v571|drive_mode|sky_at|np_front|park_[a-z]+|trip_stats|speed_alert|mt_[a-z_]+|greet_[a-z]+|standby_min|fuel_[a-z]+|valet_[a-z]+|rem_[a-z_]+|prof_[a-z_0-9]+|tv_quran_[a-z_]+|radio_[a-z_]+|map_way_up|nav_to|ram_keep|tube_[a-z_]+|dock_[a-z]+|nav_demo|usb_demo|sound_[a-z_]+|editorial_v470|bg_manual_v481|car_gps_init_v457)\"' /data/local/tmp/base.xml | grep -v '</map>' > $DATA/duo_home.xml; cat /data/local/tmp/keys.xml >> $DATA/duo_home.xml; echo '</map>' >> $DATA/duo_home.xml"
  owner="$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')"
  adb shell "chown -R $owner:$owner /data/data/$PKG/shared_prefs; restorecon -R /data/data/$PKG/shared_prefs" >/dev/null 2>&1
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  timeout 60 adb shell am start -W -n $PKG/.HomeActivity >>"$log" 2>&1
  sleep 14
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  sleep 1
  echo "$shot prefs after launch: $(adb shell cat /data/data/$PKG/shared_prefs/duo_home.xml | grep -oE 'name=\"(ui_language|tv_backdrop_id|drive_mode)\">[^<]*' | tr '\n' ' ')" >>"$log"
  # The emulator's software renderer sometimes stalls the first frames (ANR in RenderProxy::setStopped, not app
  # code): if the app is not in front, launch it again, up to twice.
  for try in 1 2; do
    adb shell dumpsys activity activities | grep -q "ResumedActivity.*$PKG" && break
    echo "$shot not in front, relaunch $try" >>"$log"
    adb shell am force-stop $PKG
    timeout 60 adb shell am start -W -n $PKG/.HomeActivity >>"$log" 2>&1
    sleep 14
  done
  # «settings ...»: Sara Home's settings over the home (as root: the activity is not exported).
  if [[ "$note" == settings* ]]; then
    timeout 60 adb shell am start -W -n $PKG/.SettingsActivity >>"$log" 2>&1
    sleep 6
  fi
  # «... +sources»: taps the «يُشغَّل الآن» source chip (content description «المصادر») to open the sources list.
  if [[ "$note" == *+sources* ]]; then
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep 'content-desc="المصادر"' \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); else echo "$shot: sources chip not found" >>"$log"; fi
    sleep 3
  fi
  # «... +radio»: first the wheel's play key, so the dial's source (the Quran radio) is heard before the taps.
  if [[ "$note" == *+radio* ]]; then
    adb shell input keyevent KEYCODE_MEDIA_PLAY
    sleep 8
  fi
  # «... +desc=NAME»: taps the view whose content description is NAME (up to the next space or comma).
  if [[ "$note" == *+desc=* ]]; then
    dn="${note#*+desc=}"; dn="${dn%%[ ,]*}"; dn="${dn//_/ }"
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "content-desc=\"$dn\"" \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); else echo "$shot: «$dn» not found" >>"$log"; fi
    sleep 3
  fi
  # «... +wait=SECONDS»: then waits (a video to load and play).
  if [[ "$note" == *+wait=* ]]; then
    ws="${note#*+wait=}"; ws="${ws%%[ ,]*}"
    sleep "$ws"
  fi
  # «... +tap=X:Y:SECONDS»: a touch at X,Y on the 1280×720 screen, then a wait; «+press=X:Y»: a long press there.
  if [[ "$note" == *+tap=* ]]; then
    tp="${note#*+tap=}"; tp="${tp%%[ ,]*}"
    IFS=: read -r tx ty tws <<< "$tp"
    echo "$shot tap at $tx,$ty" >>"$log"
    adb shell input tap "$tx" "$ty"
    sleep "${tws:-4}"
  fi
  if [[ "$note" == *+press=* ]]; then
    tp="${note#*+press=}"; tp="${tp%%[ ,]*}"
    IFS=: read -r tx ty <<< "$tp"
    echo "$shot press at $tx,$ty" >>"$log"
    adb shell input swipe "$tx" "$ty" "$tx" "$ty" 900
    sleep 3
  fi
  # «... +item=X:Y:SECONDS»: after the long press, a touch on a row of the menu it opened, then a wait.
  if [[ "$note" == *+item=* ]]; then
    tp="${note#*+item=}"; tp="${tp%%[ ,]*}"
    IFS=: read -r tx ty tws <<< "$tp"
    echo "$shot item at $tx,$ty" >>"$log"
    adb shell input tap "$tx" "$ty"
    sleep "${tws:-4}"
  fi
  # «... +map=STEP;STEP;…»: the map behind the home, step by step (map.sh).
  if [[ "$note" == *+map=* ]]; then
    ms="${note#*+map=}"; ms="${ms%%[ ,]*}"
    ( . "$HERE/map.sh"; map_steps "$ms" ) 2>&1 | sed "s/^/$shot map: /" >>"$log"
  fi
  # A shot whose note starts with «menu» opens the quick menu first (the round button found by its description);
  # «menu>words» then taps the row that starts with those words (a list opened from the menu).
  # «tab>WORD»: taps the bottom-bar button WORD and stops there. «car>words»: «سيارتي», then the row (as menu>).
  if [[ "$note" == tab\>* ]]; then
    tw="${note#tab>}"; tw="${tw%%[ ,]*}"
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "content-desc=\"$tw\"" \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); else echo "$shot: tab «$tw» not found" >>"$log"; fi
    sleep 4
  fi
  if [[ "$note" == menu* || "$note" == car\>* ]]; then
    opener='content-desc="القائمة السريعة"'
    [[ "$note" == car\>* ]] && opener='content-desc="سيارتي"' && note="menu>${note#car>}"
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "$opener" \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then
      adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
    else
      echo "$shot: menu button not found in the UI dump" >>"$log"
    fi
    sleep 3
    if [[ "$note" == menu\>* ]]; then
      words="${note#menu>}"; words="${words%%,*}"; words="${words%% +*}"
      # The menu scrolls: rows below the fold are brought up with a swipe (up to 5 times) before the tap.
      for try in 1 2 3 4 5 6; do
        adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
        nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "text=\"$words" \
          | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
        read -r x1 y1 x2 y2 <<< "$nums"
        [[ -n "${y2:-}" ]] && break
        adb shell input swipe 640 520 640 220 400
        sleep 1
      done
      if [[ -n "${y2:-}" ]]; then
        adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
      else
        echo "$shot: row «$words» not found" >>"$log"
      fi
      sleep 3
    fi
  fi
  # «... +key=NAME»: then the key KEYCODE_NAME as the steering wheel sends it (MEDIA_NEXT, MEDIA_PREVIOUS ...).
  if [[ "$note" == *+key=* ]]; then
    kn="${note#*+key=}"; kn="${kn%%[ ,]*}"
    adb shell input keyevent "KEYCODE_$kn"
    sleep 4
  fi
  # «... +scroll=N»: the page is brought up N times (its last rows).
  if [[ "$note" == *+scroll=* ]]; then
    sn="${note#*+scroll=}"; sn="${sn%%[ ,]*}"
    for try in $(seq "$sn"); do adb shell input swipe 640 600 640 120 250; sleep 1; done
  fi
  # «... +then=WORDS»: after the menu, taps the view whose text starts with WORDS (underscores are spaces).
  if [[ "$note" == *+then=* ]]; then
    tw="${note#*+then=}"; tw="${tw%%[ ,]*}"; tw="${tw//_/ }"
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    nums="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "text=\"$tw" \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then
      adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
    else
      echo "$shot: «$tw» not found" >>"$log"
    fi
    sleep 4
  fi
  # «... +hold=NAME»: a long press on the view described or titled NAME, the one highest on the screen: a page
  # over the home keeps the bottom bar under it in the dump, with the same names, and the dump's order is not the
  # order on screen (r79 S27 pressed the bar's copy).
  if [[ "$note" == *+hold=* ]]; then
    hn="${note#*+hold=}"; hn="${hn%%[ ,]*}"; hn="${hn//_/ }"
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    all="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep -E "(content-desc|text)=\"$hn\"" \
      | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+' | paste -d' ' - - - -)"
    echo "$shot hold «$hn» found at: $(echo "$all" | tr '\n' ';')" >>"$log"
    nums="$(echo "$all" | sort -n -k2,2 | head -1)"
    read -r x1 y1 x2 y2 <<< "$nums"
    if [[ -n "${y2:-}" ]]; then
      hx=$(((x1 + x2) / 2)); hy=$(((y1 + y2) / 2))
      echo "$shot hold at $hx,$hy" >>"$log"
      adb shell input swipe $hx $hy $hx $hy 900
    else
      echo "$shot: «$hn» to hold not found" >>"$log"
    fi
    sleep 3
  fi
  # «... +search=WORDS[@X:Y]»: a touch on the search field (YouTube's, or the one at X,Y), the words typed (Latin
  # letters), then Enter.
  if [[ "$note" == *+search=* ]]; then
    sq="${note#*+search=}"; sq="${sq%%[ ,]*}"; sp=600:83
    [[ "$sq" == *@* ]] && sp="${sq#*@}" && sq="${sq%@*}"
    adb shell input tap "${sp%%:*}" "${sp#*:}"
    sleep 2
    adb shell input text "$sq"
    adb shell input keyevent KEYCODE_ENTER
    echo "$shot searched «$sq»" >>"$log"
  fi
  # «... +after=SECONDS»: a last wait before the shot (a list asked for by the steps above).
  if [[ "$note" == *+after=* ]]; then
    as="${note#*+after=}"; as="${as%%[ ,]*}"
    sleep "$as"
  fi
  # «... +drop»: «استقبال الملفات» for real: reads the address off the screen, forwards its port, loads the
  # phone's page and sends two files the way the phone's browser does; the answers go to the log.
  if [[ "$note" == *+drop* ]]; then
    adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
    url="$(adb shell cat /data/local/tmp/ui.xml | grep -oE 'http://[0-9.]+:[0-9]+/[0-9a-f]+' | head -1)"
    echo "$shot drop address: ${url:-none}" >>"$log"
    if [[ -n "$url" ]]; then
      port="$(echo "$url" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#')"; path="/${url##*/}"
      adb forward tcp:18765 tcp:$port
      echo "$shot drop page: $(curl -s -m 15 "http://127.0.0.1:18765$path" | grep -o 'أرسل إلى' | head -1)" >>"$log"
      printf 'Sara Home drop test\n' > /tmp/drop-test.txt
      head -c 3000000 /dev/urandom > /tmp/drop-big.bin
      echo "$shot drop small: $(curl -s -m 30 -X POST --data-binary @/tmp/drop-test.txt "http://127.0.0.1:18765$path/up?name=%D9%85%D9%84%D8%A7%D8%AD%D8%B8%D8%A9.txt")" >>"$log"
      echo "$shot drop big: $(curl -s -m 60 -X POST --data-binary @/tmp/drop-big.bin "http://127.0.0.1:18765$path/up?name=trip-photo.jpg")" >>"$log"
      echo "$shot drop wrong key: $(curl -s -m 15 -o /dev/null -w '%{http_code}' "http://127.0.0.1:18765/0000")" >>"$log"
      echo "$shot drop saved: $(adb shell ls -l /sdcard/Download/SaraHome/ 2>&1 | tr '\n' ' ')" >>"$log"
    fi
    sleep 2
  fi
  if ! alive; then
    echo "$shot: the emulator vanished during the shot" | tee -a "$log"
    exit 3
  fi
  timeout 60 "$ADB_BIN" exec-out screencap -p > "$OUT/$shot.png"
  # A video shot: everything the app's process logged (the engine's and the player's tags are not «duohome»).
  if [[ "$note" == *+tube=* || "$note" == *يوتيوب* ]]; then
    tpid="$(adb shell pidof $PKG | tr -d '\r')"
    # The home's own lines first (the sound passed between the video and the radio), then the last 600 of all.
    [[ -n "$tpid" ]] && adb logcat -d --pid="$tpid" > "/tmp/tube-all.txt" 2>/dev/null \
      && { grep -E " SaraHome *:" /tmp/tube-all.txt | tail -60; echo "----"; tail -600 /tmp/tube-all.txt; } > "$OUT/tube-$shot.txt" || true
  fi
  # The live map's own words (MapLibre logs as «Mbgl…»): tiles, letters, the style.
  mpid="$(adb shell pidof $PKG | tr -d '\r')"
  [[ -n "$mpid" ]] && adb logcat -d --pid="$mpid" | grep -iE "mbgl|maplibre|map: " | tail -200 > "$OUT/map-$shot.txt" 2>/dev/null || true
  # Frame-time sample for the shot (measured, not eyeballed).
  timeout 30 adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|50th|90th|99th" | sed "s/^/$shot /" >>"$log"
  echo "$shot $size $lang $theme drive=$drive: $(stat -c %s "$OUT/$shot.png") bytes" | tee -a "$log"
done 3< "$HERE/shots.tsv"
adb logcat -d -b crash > "$OUT/crash-${ONLY:-all}.log" 2>/dev/null || true
# Where the main thread was when an ANR fired (the app's own thread "main" only; measured, not guessed).
for f in $(adb shell ls /data/anr 2>/dev/null | tr -d '\r'); do
  adb shell cat "/data/anr/$f" 2>/dev/null | awk '/^Cmd line: com.example.duohome/{p=1} p&&/^"main"/{m=1} m{print} m&&/^$/{exit}' >> "$OUT/anr-${ONLY:-all}.txt"
done
adb logcat -d | grep -iE "duohome|AndroidRuntime" | tail -400 > "$OUT/logcat-${ONLY:-all}.txt" 2>/dev/null || true
