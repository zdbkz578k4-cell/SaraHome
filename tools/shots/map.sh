# 5.7.0-car: the steps of «+map=» for capture.sh (sourced): the box's place, touches on the map, and a drive.
#   fix[:LON:LAT]     the emulator's GPS stands there (Olaya, Riyadh, unless given) for a few seconds
#   tap:X:Y  long:X:Y  drag:X1:Y1:X2:Y2   one finger, in the screen's pixels
#   turn:X:Y:DEGREES  zoom:X:Y:TIMES      two fingers round X,Y (Fingers.java)
#   text:WORDS  desc:WORDS                a touch on the view with that text or description (_ is a space)
#   hold:WORDS        a long touch on the view with that description
#   slide:WORDS       a confirming slider with those words, drawn from one end to the other
#   drive:METRES[:voice]   along the way to the app's own destination, 13 m a second, as the same road service gives it;
#                     «voice»: with a picture (SHOT-1.png, SHOT-2.png …) each time a turn is said
#   snap              a picture now, as the same kind of extra picture
#   go:LON:LAT        straight there at 13 m a second (the way the car goes is known after it)
#   wait:SECONDS
#   top               which app is in front and what it was opened with
#   home              back to Sara Home (the emulator's own home button opens its own launcher)
#   play  next  back  the wheel's play and next keys, and the box's back button
#   goal              the picture of a goal just told («+goal»); loud:SECONDS  how loud what is heard is (Loud.java)
#   where:ar:WORDS/WORDS  what Android's own search answers near here (Where.java)
#   type:WORDS        typed where the cursor is (Latin letters)
#   write:WORDS       the same in any letters (Fingers.java); enter: the keyboard's own search key
#   guide:LON:LAT     Google Maps itself guides there, with its first questions answered; roll:METRES drives on it
#   eject  insert     the memory card of «+mp3» taken out, and put back
#   see               the words on the screen
#   card              the memory card, in Android's folder window
#   dark:yes|no       the box's own dark mode, changed under the open home: a change of its configuration
#   change            a part of Android itself turned off and on: another package changes under the open home
#   clock:HOURS[:off] the box's own clock moved by so many hours and Sara Home opened under it («off»: without the
#                     internet), a shot of its own (SHOT-clock.png), then the clock put right again
#   heard             what Android says is played, and how many files Sara Home has
MAP_LON=46.6753; MAP_LAT=24.7136

map_fix() { "$ADB_BIN" emu geo fix "$1" "$2" 600 10 "${3:-0}" >/dev/null 2>&1; }

map_view() { # what to look for ("text" or "content-desc") and its words
  # While a time counts on the screen the dump may never find it at rest: the one before it is used then.
  adb shell uiautomator dump /data/local/tmp/ui.xml 2>&1 | grep -a ERROR
  local how="$1"; [[ "$how" == hold || "$how" == slide ]] && how=content-desc
  local n; n="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep "$how=\"$2" \
    | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
  local x1 y1 x2 y2; read -r x1 y1 x2 y2 <<< "$n"
  if [[ -z "${y2:-}" ]]; then echo "«$2» not found"; return; fi
  local x=$(((x1 + x2) / 2)) y=$(((y1 + y2) / 2))
  if [[ "$1" == hold ]]; then echo "hold «$2»"; adb shell input swipe $x $y $x $y 900; return; fi
  if [[ "$1" == slide ]]; then echo "slide «$2»"; adb shell input swipe $((x1 + 30)) $y $((x2 - 10)) $y 700; adb shell input swipe $((x2 - 30)) $y $((x1 + 10)) $y 700; return; fi
  if [[ -n "${y2:-}" ]]; then echo "touch «$2»"; adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); else echo "«$2» not found"; fi
}

MAPS=com.google.android.apps.maps
map_yes() { # one touch on the first question of Google Maps, false when it asks none
  adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
  local n; n="$(adb shell cat /data/local/tmp/ui.xml | tr '>' '\n' | grep -E '(text|content-desc)="(SKIP|Skip|GOT IT|Got it|DISMISS|Dismiss)"' \
    | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')"
  local x1 y1 x2 y2; read -r x1 y1 x2 y2 <<< "$n"
  [[ -n "${y2:-}" ]] || return 1
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}

map_snap() {
  map_shots=$((${map_shots:-0} + 1))
  adb exec-out screencap -p > "$OUT/$shot-$map_shots.png"
  echo "picture $shot-$map_shots.png"
}

map_said() { adb shell "logcat -d -s SaraHome:I | grep -cE 'voice: (recorded|the box says)'" | tr -d '\r'; }

map_java() { # one of the little programs beside this file, on the device: its name, then its words
  local name="$1"; shift
  if ! adb shell ls "/data/local/tmp/$name.dex" >/dev/null 2>&1; then
    local w; w="$(mktemp -d)"; local sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
    javac -d "$w" -cp "$(ls -d "$sdk"/platforms/android-*/android.jar | sort -V | tail -1)" "$HERE/$name.java" \
      && "$(ls -d "$sdk"/build-tools/*/d8 | sort -V | tail -1)" --min-api 30 --output "$w" "$w"/*.class \
      && adb push "$w/classes.dex" "/data/local/tmp/$name.dex" >/dev/null
  fi
  adb shell ${MAP_AS:+su $MAP_AS} env CLASSPATH="/data/local/tmp/$name.dex" app_process / "$name" "$@"
}
map_fingers() { map_java Fingers "$@"; }

map_steps() {
  local step a b c d
  IFS=';' read -ra steps <<< "$1"
  for step in "${steps[@]}"; do
    IFS=: read -r what a b c d <<< "$step"
    case "$what" in
      fix) MAP_LON="${a:-$MAP_LON}"; MAP_LAT="${b:-$MAP_LAT}"
           for i in 1 2 3 4 5 6; do map_fix "$MAP_LON" "$MAP_LAT"; sleep 1; done ;;
      tap) adb shell input tap "$a" "$b"; sleep 1 ;;
      long) adb shell input swipe "$a" "$b" "$a" "$b" 900; sleep 1 ;;
      drag) adb shell input swipe "$a" "$b" "$c" "$d" 700; sleep 1 ;;
      fling) adb shell input swipe "$a" "$b" "$c" "$d" 200; sleep 2 ;;
      turn) map_fingers turn "$a" "$b" "$c"; sleep 1 ;;
      zoom) map_fingers zoom "$a" "$b" "$c"; sleep 1 ;;
      text) map_view text "${a//_/ }"; sleep 2 ;;
      desc) map_view content-desc "${a//_/ }"; sleep 2 ;;
      hold) map_view hold "${a//_/ }"; sleep 2 ;;
      slide) map_view slide "${a//_/ }"; sleep 3 ;;
      wait) sleep "$a" ;;
      top) adb shell dumpsys activity activities | grep -E "topResumedActivity|dat=google.navigation" | head -3 | sed 's/^ */front: /' ;;
      home) timeout 60 "$ADB_BIN" shell am start -W -n $PKG/.HomeActivity | grep -aE "LaunchState|Activity:"; sleep 2 ;;
      play) adb shell input keyevent KEYCODE_MEDIA_PLAY_PAUSE; sleep 2 ;;
      next) adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 2 ;;
      type) adb shell input text "$a"; sleep 2 ;;
      write) map_fingers write "'${a//_/ }'"; sleep 1 ;;
      key) adb shell input keyevent "KEYCODE_$a"; sleep 1 ;; # key:DPAD_LEFT, a knob's or a keyboard's
      enter) if [[ "$a" == key ]]; then adb shell input keyevent KEYCODE_ENTER; else map_fingers enter; fi; sleep 1 ;; # enter:key, a real keyboard's
      guide) GUIDE_LON="$a"; GUIDE_LAT="$b"
             for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $MAPS android.permission.$p >/dev/null 2>&1; done
             adb shell am start -a android.intent.action.VIEW -d "google.navigation:q=$b,$a" $MAPS | head -1
             for i in 1 2 3 4 5 6 7; do sleep 6; map_fix "$MAP_LON" "$MAP_LAT"; map_yes || [[ $i -lt 4 ]] || break; done
             adb shell dumpsys notification --noredact | grep -A60 "pkg=$MAPS" | grep -aE "android\.(title|text|subText)=" | head -3 | sed 's/^ */google says: /' ;;
      roll) python3 -I "$HERE/drive.py" "$MAP_LON" "$MAP_LAT" "$GUIDE_LON" "$GUIDE_LAT" "$a" > /tmp/drive.txt
            while read -r lon lat <&4; do map_fix "$lon" "$lat" 25; MAP_LON="$lon"; MAP_LAT="$lat"; sleep 1; done 4< /tmp/drive.txt
            adb shell dumpsys notification --noredact | grep -A60 "pkg=$MAPS" | grep -aE "android\.(title|text|subText)=" | head -3 | sed 's/^ */google says: /' ;;
      back) adb shell input keyevent KEYCODE_BACK; sleep 2 ;;
      net) [[ "$a" == off ]] && a=disable || a=enable; adb shell svc wifi $a; adb shell svc data $a; sleep 3 ;; # net:off, net:on
      block) # no answer at all from this host, as when a service is down; block:HOST:off, it is back
             for ip in $(getent ahosts "$a" | awk '{print $1}' | sort -u); do
               t=iptables; [[ "$ip" == *:* ]] && t=ip6tables
               if [[ "$b" == off ]]; then adb shell $t -D OUTPUT -d "$ip" -j DROP; else adb shell $t -I OUTPUT -d "$ip" -j DROP && echo "silent: $a $ip"; fi
             done ;;
      eject) adb shell sm unmount "$SOUND_CARD"; sleep 1 ;;
      insert) adb shell sm mount "$SOUND_CARD"; sleep 1 ;;
      snap) map_snap ;;
      dark) adb shell cmd uimode night "$a"; sleep 3 ;;
      change) # one that no launcher lists
              for p in com.android.printspooler com.android.bips com.android.egg com.android.dreams.basic; do
                adb shell pm path $p >/dev/null 2>&1 || continue
                adb shell pm disable-user --user 0 $p; sleep 1; adb shell pm enable $p; break
              done; sleep 5 ;;
      goal) # «+goal»: the picture is taken as soon as the goal is told
            for i in $(seq 60); do adb shell logcat -d -s SaraHome:I | grep -a "goal: " && break; sleep 1; done
            sleep 1; map_snap ;;
      where) # as Android's shell: its search answers a package of the user who asks only
             MAP_AS=shell map_java Where "$MAP_LAT" "$MAP_LON" "$a" "$b" 2>&1 | grep -a "where:\|Exception" ;;
      loud) map_java Loud "$a"; adb shell logcat -d -s SaraHome:I | grep -a "radio level" | tail -1
            adb shell dumpsys media.audio_flinger | grep -aiA12 "loudness enhancer" | grep -aE "Loudness|State|Enabled|enabled|Status" | head -6 | sed 's/^ */effect: /' ;;
      see) adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
           echo "on screen: $(adb shell cat /data/local/tmp/ui.xml | grep -oE 'text="[^"]+"' | cut -c7- | tr '\n' ' ' | cut -c1-600)" ;;
      card) # in Android's folder window: the card in the side list, whatever it is called there
            # Android 13 keeps the side list closed behind «Show roots».
            map_view content-desc "Show roots"; sleep 2
            adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
            echo "side list: $(adb shell cat /data/local/tmp/ui.xml | grep -oE 'text="[^"]+"' | cut -c7- | tr '\n' ' ' | cut -c1-500)"
            map_view text "$(adb shell cat /data/local/tmp/ui.xml | grep -oiE 'text="[^"]*(sd card|sdcard|virtual)[^"]*"' | head -1 | cut -d'"' -f2)"; sleep 2 ;;
      clock) # Done by a script on the device itself: a jump of the clock may drop adb.
        cat > /tmp/clock.sh <<SH
jump() { date -u "\$(date -u -d @\$((\$(date +%s) + \$1)) +%m%d%H%M%Y.%S)" >/dev/null; }
echo "box: \$(date)"
[ "$b" = off ] && { svc wifi disable; svc data disable; sleep 4; }
am force-stop $PKG
jump $((a * 3600))
echo "box moved: \$(date)"
am start -W -n $PKG/.HomeActivity | grep -E "LaunchState|TotalTime"
sleep 30
screencap -p /data/local/tmp/clock.png
grep -oE 'name="(sun_[a-z]+|wx_time)" value="[^"]*"' /data/data/$PKG/shared_prefs/duo_home.xml
jump -$((a * 3600))
[ "$b" = off ] && { svc wifi enable; svc data enable; }
echo "box again: \$(date)"
SH
        adb push /tmp/clock.sh /data/local/tmp/clock.sh >/dev/null; adb shell rm -f /data/local/tmp/clock.png
        adb shell "setsid sh /data/local/tmp/clock.sh > /data/local/tmp/clock.txt 2>&1 < /dev/null &"
        for i in $(seq 30); do sleep 3; adb shell cat /data/local/tmp/clock.txt 2>/dev/null | grep -q "box again" && break; done
        adb wait-for-device; adb shell cat /data/local/tmp/clock.txt
        adb pull /data/local/tmp/clock.png "$OUT/$shot-clock.png" >/dev/null 2>&1 || echo "no shot under the moved clock"; sleep 2 ;;
      heard) adb shell dumpsys media_session | grep -aE "$PKG|state=PlaybackState|description=" | head -6 | sed 's/^ */heard: /' | cut -c1-200
             adb shell logcat -d -s SaraHome:I | grep -a "sound files" | tail -4 ;;
      go)
        python3 -I - "$MAP_LON" "$MAP_LAT" "$a" "$b" > /tmp/go.txt <<'PY'
import math, sys
x, y, tx, ty = map(float, sys.argv[1:])
n = max(1, round(math.hypot((tx - x) * 101000, (ty - y) * 110574) / 13))
for i in range(1, n + 1): print(f"{x + (tx - x) * i / n:.6f} {y + (ty - y) * i / n:.6f}")
PY
        while read -r lon lat <&4; do map_fix "$lon" "$lat" 25; MAP_LON="$lon"; MAP_LAT="$lat"; sleep 1; done 4< /tmp/go.txt ;;
      drive)
        local to; to="$(adb shell cat /data/data/$PKG/shared_prefs/duo_home.xml | grep -oE 'name="nav_to">[^<]*' | sed 's/.*">//' | tr -d '\r')"
        if [[ -z "$to" ]]; then echo "no destination kept: not driving"; continue; fi
        python3 -I "$HERE/drive.py" "$MAP_LON" "$MAP_LAT" "$(cut -d'|' -f3 <<< "$to")" "$(cut -d'|' -f2 <<< "$to")" "$a" > /tmp/drive.txt
        echo "driving $(wc -l < /tmp/drive.txt) seconds"
        local said now; [[ "$b" == voice ]] && said="$(map_said)"
        while read -r lon lat <&4; do
          map_fix "$lon" "$lat" 25; MAP_LON="$lon"; MAP_LAT="$lat"; sleep 1
          [[ "$b" == voice ]] || continue
          now="$(map_said)"
          if [[ "$now" -gt "$said" ]]; then said="$now"; map_snap; fi
        done 4< /tmp/drive.txt
        [[ "$b" == voice ]] && adb shell logcat -d -s SaraHome:I | grep -a "voice: " | cut -c1-200 ;;
    esac
    echo "$step done"
  done
  # What the box's own location service had for the home: its request and the last places.
  adb shell dumpsys location | grep -aE "last location=|$PKG.*Request" | head -8 | sed 's/^ */location: /' | cut -c1-220
}
