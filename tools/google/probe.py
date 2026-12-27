"""What Google Maps writes in its guidance notice, seen on an emulator: probe.py OUT API. Its words, its arrows, some shots."""
import glob
import html
import os
import re
import subprocess
import sys
import time

out, api = sys.argv[1], int(sys.argv[2])
here = os.path.dirname(os.path.abspath(__file__))
os.makedirs(out, exist_ok=True)
log = open(f"{out}/probe.txt", "w")
MAPS = "com.google.android.apps.maps"
# (from, to): the places of Jeddah; the last one is driven for a while.
WAYS = [((39.2352, 21.5499), (39.1854, 21.5306)), ((39.1720, 21.5610), (39.1600, 21.5790)), ((39.1950, 21.5000), (39.1780, 21.4880)),
        ((39.1550, 21.5450), (39.1130, 21.5650)), ((39.2160, 21.5077), (39.2239, 21.5078)), ((39.1620, 21.5880), (39.1420, 21.6200)),
        ((39.1900, 21.5700), (39.1960, 21.5765))]
YES = ["SKIP", "Skip", "تخطي", "تخطٍ", "التخطي", "GOT IT", "Got it", "حسنًا", "حسناً", "فهمت", "ACCEPT", "Accept", "قبول", "أوافق", "موافق", "I AGREE", "Continue", "متابعة", "NO THANKS",
       "No thanks", "لا، شكرًا", "لا شكرًا", "Not now", "ليس الآن", "DISMISS", "Dismiss", "إغلاق", "تجاهل", "While using the app", "Allow", "OK", "Start", "START", "ابدأ", "بدء"]


def say(*a):
    print(*a, flush=True)
    print(*a, file=log, flush=True)


def adb(*a, t=60):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired:
        say("too long:", a[:4])
        return ""


def sh(cmd, t=60):
    return adb("shell", cmd, t=t)


def shot(name):
    with open("/tmp/s.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)
    try:
        from PIL import Image
        im = Image.open("/tmp/s.png").convert("RGB")
        im.resize((im.width // 2, im.height // 2)).save(f"{out}/{name}.jpg", quality=55)
    except Exception as e:
        say("no shot", name, e)


def screen():
    sh("uiautomator dump /data/local/tmp/ui.xml")
    return sh("cat /data/local/tmp/ui.xml")


def words(xml):
    return [html.unescape(w) for w in re.findall(r'(?:text|content-desc)="([^"]+)"', xml)]


def push_on():
    """One touch on whatever stands before the guidance; False when there is nothing to touch."""
    xml = screen()
    for want in YES:
        for node in re.findall(r"<node[^>]+>", xml):
            t = [html.unescape(w).strip() for w in re.findall(r'(?:text|content-desc)="([^"]*)"', node)]
            if want not in t:
                continue
            x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            say("  touch", want)
            sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
            return True
    say("  on screen:", " | ".join(words(xml))[:400])
    return False


def fix(lon, lat, speed=0):
    adb("emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}", "12", "10", str(speed))


def build():
    sdk = os.environ["ANDROID_HOME"]
    tools = sorted(glob.glob(f"{sdk}/build-tools/*"), key=lambda p: [int(x) for x in re.findall(r"\d+", os.path.basename(p))])[-1]
    jar = sorted(p for p in glob.glob(f"{sdk}/platforms/android-3[3-7]*/android.jar"))[-1]
    w = "/tmp/probe"
    for cmd in (f"rm -rf {w}; mkdir -p {w}/c", f"javac -nowarn -d {w}/c -cp {jar} {here}/Probe.java", f"{tools}/d8 --min-api 30 --lib {jar} --output {w} {w}/c/sara/probe/*.class",
                f"{tools}/aapt2 link -o {w}/a.apk --manifest {here}/AndroidManifest.xml -I {jar} --min-sdk-version 30 --target-sdk-version 33",
                f"cd {w} && zip -q a.apk classes.dex && {tools}/zipalign -f 4 a.apk b.apk",
                f"keytool -genkeypair -keystore {w}/k.jks -storepass probeonly -keypass probeonly -alias p -keyalg RSA -keysize 2048 -validity 2 -dname CN=probe 2>/dev/null",
                f"{tools}/apksigner sign --ks {w}/k.jks --ks-pass pass:probeonly {w}/b.apk"):
        r = subprocess.run(cmd, shell=True, capture_output=True, text=True)
        if r.returncode:
            say("build:", cmd[:60], r.stdout[-1500:], r.stderr[-1500:])
            sys.exit(1)
    say(adb("install", "-r", "-g", f"{w}/b.apk", t=180).strip())


build()
adb("root")
time.sleep(4)
adb("wait-for-device")
sh("wm size 1280x720; wm density 160; settings put system accelerometer_rotation 0; setprop persist.sys.timezone Asia/Riyadh")
sh("cmd notification allow_listener sara.probe/sara.probe.Probe")
for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"):
    sh(f"pm grant {MAPS} android.permission.{p}")
say("maps", " ".join(sh(f"dumpsys package {MAPS} | grep -m2 -E 'versionName|versionCode'").split()))
for lang in ("ar", "en"):
    say("==", lang, sh(f"cmd locale set-app-locales {MAPS} --user 0 --locales {lang}").strip())
    sh(f"am force-stop {MAPS}")
    for i, ((lon, lat), (tolon, tolat)) in enumerate(WAYS):
        for _ in range(4):
            fix(lon, lat)
            time.sleep(1)
        say(f"-- {lang} way {i}", " ".join(sh(f"am start -a android.intent.action.VIEW -d 'google.navigation:q={tolat},{tolon}' {MAPS}").split())[:160])
        time.sleep(14 if i else 25)
        for _ in range(8 if i == 0 else 2):
            fix(lon, lat)
            if not push_on():
                break
            time.sleep(5)
        fix(lon, lat)
        time.sleep(4)
        shot(f"{lang}{i}")
        say("  notice:", " / ".join(re.findall(r"android\.(?:title|text|subText)=String \(([^)]*)\)", sh(f"dumpsys notification --noredact | grep -A60 'pkg={MAPS}'"))[:3]))
    # The last way, driven: the distance falls, the turn changes.
    lon, lat = WAYS[0][0]
    say(sh(f"am start -a android.intent.action.VIEW -d 'google.navigation:q={WAYS[0][1][1]},{WAYS[0][1][0]}' {MAPS}").strip()[:120])
    time.sleep(8)
    push_on()
    pts = subprocess.run([sys.executable, "-I", f"{here}/../shots/drive.py", str(lon), str(lat), str(WAYS[0][1][0]), str(WAYS[0][1][1]), "2200"], capture_output=True, text=True).stdout.split("\n")
    say("driving", len(pts))
    for k, p in enumerate(pts):
        if not p.strip():
            continue
        x, y = map(float, p.split())
        fix(x, y, 25)
        time.sleep(0.9)
        if k in (60, 120):
            shot(f"{lang}-drive{k}")
    # Off the way: what it says while it looks for another.
    for k in range(14):
        fix(x + 0.0006 * k, y + 0.0009 * k, 25)
        time.sleep(1)
    shot(f"{lang}-off")
    say(sh(f"dumpsys notification --noredact | grep -A75 'pkg={MAPS}' | head -90"))
    sh(f"am force-stop {MAPS}")
    time.sleep(2)
adb("pull", "/data/data/sara.probe/files/.", out, t=120)
say("kept", len(os.listdir(out)))
