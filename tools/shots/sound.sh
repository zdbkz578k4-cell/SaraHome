# 5.7.0-car: MP3 files for the shots of «ملفات الصوت» (sourced by capture.sh, for «+mp3»): a virtual memory card with
# folders of files, and a few on the box itself. Every file is the one minute of sound/minute.mp3 (a tone made for
# this), repeated to a length.

sound_put() { # minutes, then the path on the device
  local i; : > /tmp/sound.mp3
  for ((i = 0; i < $1; i++)); do cat "$HERE/sound/minute.mp3"; done >> /tmp/sound.mp3
  # A memory card's own files have no owner to set, and adb gives up on a file whose owner it cannot set (r91): the
  # sound goes to the device first and is copied there.
  adb push /tmp/sound.mp3 /data/local/tmp/sound.mp3 2>&1 | grep -a error | cut -c1-120
  adb shell "cp /data/local/tmp/sound.mp3 '$2' && ls -s '$2'" 2>&1 | cut -c1-120
}

sound_files() {
  adb shell sm set-virtual-disk true
  local disk vol i
  # The disk is a file Android makes first: seconds on Android 14, longer on 13 (r95: none yet after 4 s).
  for i in $(seq 30); do sleep 3; disk="$(adb shell sm list-disks | tr -d '\r' | head -1)"; [[ -n "$disk" ]] && break; done
  [[ -n "$disk" ]] || { echo "error: no virtual disk after 90 s"; adb shell sm list-volumes all; }
  adb shell sm partition "$disk" public; sleep 3
  vol="$(adb shell sm list-volumes public | tr -d '\r' | head -1)"; echo "made: $vol"
  if [[ "$vol" != *" mounted "* ]]; then
    adb shell sm format "${vol%% *}"; adb shell sm mount "${vol%% *}"
    for i in 1 2 3 4 5 6 7 8; do
      vol="$(adb shell sm list-volumes public | tr -d '\r' | head -1)"; [[ "$vol" == *" mounted "* ]] && break; sleep 2
    done
  fi
  local id="${vol##* }"; local card="/storage/$id"
  adb shell ls -d "/mnt/media_rw/$id" >/dev/null 2>&1 && card="/mnt/media_rw/$id"
  echo "disk $disk, card: $vol"
  adb shell "mkdir -p '$card/قصص مسموعة' '$card/كتب صوتية' '$card/تسجيلات' '$card/Lessons' '$card/مخفي' /sdcard/Music/متفرقات"
  sound_put 24 "$card/قصص مسموعة/رحلة الشمال - الجزء 1.mp3"
  sound_put 22 "$card/قصص مسموعة/رحلة الشمال - الجزء 2.mp3"
  sound_put 25 "$card/قصص مسموعة/رحلة الشمال - الجزء 10.mp3"
  sound_put 14 "$card/قصص مسموعة/حكايات الجدة.mp3"
  sound_put 31 "$card/كتب صوتية/إدارة_الوقت_الفصل_1.mp3"
  sound_put 28 "$card/كتب صوتية/إدارة_الوقت_الفصل_2.mp3"
  sound_put 48 "$card/تسجيلات/مجلس الخميس.mp3"
  sound_put 12 "$card/Lessons/01 - English lesson one.mp3"
  sound_put 13 "$card/Lessons/02 - English lesson two.mp3"
  sound_put 65 "$card/Lessons/03 - A long English lesson with a long name.mp3"
  # Android's list leaves this folder out (.nomedia): only the folder's own permission reads it.
  sound_put 9 "$card/مخفي/قصة قبل النوم.mp3"
  adb shell "touch '$card/مخفي/.nomedia'"
  # The same on the box itself, where Android's folder window opens.
  adb shell "mkdir -p '/sdcard/خاص/حلقات' && touch '/sdcard/خاص/.nomedia'"
  sound_put 9 "/sdcard/خاص/قصة قبل النوم.mp3"
  sound_put 7 "/sdcard/خاص/حلقات/الحلقة 1.mp3"
  sound_put 4 "/sdcard/Music/متفرقات/وصفة القهوة.mp3"
  sound_put 18 "/sdcard/Music/اجتماع الأحد.mp3"
  # One of every kind where a download lands, and a video, which must stay out of the list.
  local k; adb shell mkdir -p /sdcard/Download
  for k in "$HERE"/sound/kinds/*; do adb push "$k" "/sdcard/Download/نوع ${k##*.}.${k##*.}" 2>&1 | grep -a error | cut -c1-120; done
  echo "not a sound" > /tmp/broken.mp3; adb push /tmp/broken.mp3 "/sdcard/Music/ملف تالف.mp3" >/dev/null 2>&1
  for i in external_primary "$(tr 'A-Z' 'a-z' <<< "$id")"; do
    adb shell content call --uri content://media --method scan_volume --arg "$i" 2>&1 | cut -c1-120
  done
  adb shell "content query --uri content://media/external/audio/media --projection _data:duration" | cut -c1-140
}
