#!/usr/bin/env python3
"""«تطوير العلبة» on a real Android 13 (a Play Store image: a user build, no root, debugging asks for permission, as on
the box). Everything goes through the screen as the driver does it; what it did is then read with Android's own commands.
Usage: tools/box/test.py <apk> <out-dir> <part>, part = link | pad | tweaks | apps | cable."""
import os, re, subprocess, sys, time, urllib.request
import xml.etree.ElementTree as ET

APK, OUT, PART = sys.argv[1:4]
PKG = 'com.example.duohome'
os.makedirs(OUT, exist_ok=True)
LOG = open(f'{OUT}/{PART}.txt', 'w', encoding='utf8')
fails = 0


def log(*a):
    line = time.strftime('%T ') + ' '.join(str(x) for x in a)
    print(line, flush=True)
    LOG.write(line + '\n')
    LOG.flush()


def check(name, ok, saw=''):
    global fails
    fails += not ok
    log('OK  ' if ok else 'FAIL', name, '' if ok and not saw else f'| {saw}')
    return ok


def adb(*a, t=60):
    try:
        return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode('utf8', 'replace').strip()
    except subprocess.TimeoutExpired:
        return ''


def sh(cmd, t=60):
    return adb('shell', cmd, t=t)


class Node:
    def __init__(self, e):
        self.text, self.desc, self.pkg = e.get('text', ''), e.get('content-desc', ''), e.get('package', '')
        self.checked = e.get('checked') == 'true'
        n = re.findall(r'-?\d+', e.get('bounds', '[0,0][0,0]'))
        self.l, self.t, self.r, self.b = map(int, n[:4])

    @property
    def mid(self):
        return (self.l + self.r) // 2, (self.t + self.b) // 2


def dump():
    for _ in range(4):
        sh('uiautomator dump --windows /data/local/tmp/ui.xml')
        x = sh('cat /data/local/tmp/ui.xml')
        try:
            return [Node(e) for e in ET.fromstring(x[x.index('<'):]).iter('node')]
        except (ValueError, ET.ParseError):
            time.sleep(1)
    return []


def find(*names, pkg=None, nodes=None, part=False):
    for n in dump() if nodes is None else nodes:
        if pkg and n.pkg != pkg or n.r <= n.l or n.b <= n.t:
            continue
        for w in names:
            if w in (n.text, n.desc) or part and (w in n.text or w in n.desc):
                return n
    return None


def wait(*names, s=15, **k):
    end = time.time() + s
    while True:
        n = find(*names, **k)
        if n or time.time() > end:
            return n
        time.sleep(0.5)


def tap(n, x=None):
    a, b = n.mid
    sh(f'input tap {x if x is not None else a} {b}')


def deny():
    """Answers «no» to a right Android asks for by itself."""
    n = find('Don’t allow', "Don't allow", 'عدم السماح')
    if n:
        tap(n)
        time.sleep(1.5)
    return n is not None


def front():
    return sh('dumpsys activity activities | grep -m1 ResumedActivity')[-120:]


def why(n=40):
    """What Android did in the last moments: the activities started, and what Sara Home and the settings said."""
    lines = [l for l in adb('logcat', '-d', '-v', 'time', '-t', '3000').split('\n')
             if re.search(r'ActivityTaskManager|ActivityManager|SaraHome|[Ss]ettings|Toast|FATAL|AndroidRuntime: ', l)
             and not re.search(r'uiautomator|SettingsProvider|DeviceConfig', l)]
    log('   what Android did:\n' + '\n'.join('      ' + l[:260] for l in lines[-n:]))


def press(*names, s=15, **k):
    """Taps the view with one of these names; a missing one is a failure with what was on the screen."""
    n = wait(*names, s=s, **k)
    if not n and deny():
        n = wait(*names, s=s, **k)
    if n and names[0] == 'افتح الإعداد':
        log('tap', names[0], n.l, n.t, n.r, n.b, n.pkg)
    if not n:
        check('on screen: ' + ' / '.join(names), False, words())
        shot('missing-' + str(fails))
        return False
    tap(n)
    time.sleep(1)
    return True


def words():
    return ' · '.join(dict.fromkeys(n.text or n.desc for n in dump() if n.text or n.desc))[:900]


def shot(name):
    with open(f'{OUT}/{PART}-{name}.png', 'wb') as f:
        f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)


def home():
    sh(f'am start -W -n {PKG}/.HomeActivity')
    time.sleep(2)


BAR = 'إظهار الشريط السفلي'  # the pill left when the bar goes down, 5 s after the last touch
menu_at = None


def menu():
    """Opens the quick menu. The bar is down five seconds after the last touch, and reading the screen takes two: the
    button's place is learned once, with the bar just brought up, and touched there from then on."""
    global menu_at
    for _ in range(5):
        nodes = dump()
        if find('إعدادات الجهاز', nodes=nodes):
            return True
        if find('Don’t allow', "Don't allow", 'عدم السماح', nodes=nodes):
            deny()
            continue
        n = find('القائمة السريعة', nodes=nodes)
        if not n:
            pill = find(BAR, nodes=nodes)
            if pill:
                tap(pill)
            else:
                sh('input swipe 640 716 640 560 200')
            time.sleep(0.9)
            n = menu_at or find('القائمة السريعة')
        if n:
            menu_at = n
            tap(n)
            if wait('إعدادات الجهاز', s=5):
                return True
    return check('the quick menu opens', False, words())


def page():
    """Opens the page from the quick menu; one already open is left as it is."""
    for _ in range(3):
        home()
        if find('التعديلات', 'ثلاث خطوات'):
            return True
        if menu() and press('تطوير العلبة') and wait('التعديلات', 'ثلاث خطوات', s=8):
            return True
        log('the page did not open, again;', front())
    return check('the page opens from the quick menu', False, words())


def until(cmd, want, s=12):
    """Waits for a command to answer as wanted; returns what it said last."""
    end = time.time() + s
    while True:
        said = sh(cmd)
        if want(said) or time.time() > end:
            return said
        time.sleep(0.7)


def setup():
    log('android', sh('getprop ro.build.version.release'), sh('getprop ro.build.type'), 'adb.secure', sh('getprop ro.adb.secure'))
    sh('settings put global window_animation_scale 1; settings put global transition_animation_scale 1; '
       'settings put global animator_duration_scale 1; settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; '
       'settings put system accelerometer_rotation 0; wm size 1280x720; wm density 160; svc power stayon true')
    sh('logcat -G 16M')
    print(adb('install', '-r', '-g', APK, t=180))
    sh(f'pm revoke {PKG} android.permission.POST_NOTIFICATIONS')  # one right for «صلاحيات كاملة» to give
    for p in (SET, UI):  # Android's own words in Arabic, as on the box
        sh(f'cmd locale set-app-locales {p} --user 0 --locales ar-SA')
    log('wifi', until('dumpsys wifi | grep -m1 "mNetworkInfo\\|current SSID"', lambda s: 'CONNECTED' in s or 'SSID' in s, 20)[:160])
    home()
    time.sleep(12)
    deny()


# ------------------------------------------------------------------ the wireless link, through Android's own settings

WIRELESS = ('تصحيح الأخطاء اللاسلكي', 'Wireless debugging')
USE = ('استخدام ميزة "تصحيح الأخطاء اللاسلكي"', 'Use wireless debugging')
PAIR = ('إقران الجهاز باستخدام رمز الإقران', 'Pair device with pairing code')
ALLOW = ('سماح', 'السماح', 'Allow')
SET = 'com.android.settings'


def pad_keys(code):
    keys = {}
    for _ in range(4):  # one look for all of them: the digits typed stand in the boxes above the keys
        for n in dump():
            if n.pkg == PKG and re.fullmatch(r'\d', n.text.strip()) and (n.text not in keys or n.t > keys[n.text].t):
                keys[n.text.strip()] = n
        if len(keys) == 10:
            break
        log('keys seen:', sorted(keys))
        time.sleep(1)
    if len(keys) < 10:
        return False
    for d in code:
        tap(keys[d])
        time.sleep(0.4)
    return True


UI = 'com.android.systemui'


def note_reply(code):
    """Types the code in the notification: as it comes down by itself, or else from the pulled down list."""
    n = wait('اكتب الرمز', pkg=UI, s=4)
    log('the notification came down by itself:', n is not None)
    if not n:
        sh('cmd statusbar expand-notifications')
        n = wait('اكتب الرمز', pkg=UI, s=8)
        if not n:
            log('notifications:', words())
            shot('no-note')
            return False
    tap(n)
    time.sleep(1.5)
    sh('input text ' + code)
    time.sleep(0.7)
    shot('note-typed')
    send = find('إرسال', 'Send', pkg=UI)
    if send:
        tap(send)
    else:
        sh('input keyevent 66')
    time.sleep(1)
    sh('cmd statusbar collapse')
    return True


def code_on_screen(s=12):
    end = time.time() + s
    while time.time() < end:
        for n in dump():
            if n.pkg == SET and re.fullmatch(r'\d{6}', n.text.strip()):
                return n.text.strip()
        time.sleep(0.7)
    return None


def scroll_to(*names):
    for _ in range(14):
        n = find(*names, pkg=SET)
        if n and n.b < 700:
            return n
        sh('input swipe 900 600 900 250 250')
        time.sleep(1)
    return None


def link(by):
    """The wireless way, as the driver goes through it; the code typed in the notification («note») or in Sara Home's
    window («pad»: Android 13's settings hide it, unless they are told not to, as older boxes' settings do not)."""
    pad = by == 'pad'
    sh(f'settings put secure secure_overlay_settings {int(pad)}')
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW deny')
    sh('settings put global development_settings_enabled 0')
    if not page():
        return False
    check('step 1 is waiting', find('افتح الإعداد') is not None and find('ثلاث خطوات') is not None)
    shot('1-link')
    sh('settings put global development_settings_enabled 1')
    time.sleep(3)
    check('step 1 done by itself', find('تمّت') is not None)
    shot('2-step2')
    press('افتح الإعداد')
    time.sleep(4)
    check('Android\'s page for windows over others opens', 'settings' in front(), front())
    shot('3-overlay')
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow')
    home()
    press('افتح الإعداد')
    time.sleep(4)
    check('Android\'s page for Sara Home\'s notifications opens', 'settings' in front(), front())
    shot('3-notifications')
    sh(f'pm grant {PKG} android.permission.POST_NOTIFICATIONS')
    for go in range(3):
        home()
        press('افتح الإعداد')
        time.sleep(5)
        log('in front:', front())
        if find('خيارات المطورين', 'خيارات المطوّرين', 'Developer options') and 'DevelopmentSettings' in front():
            break
    if not check('Android\'s developer options open', 'DevelopmentSettings' in front(), front()):
        why()
    shot('4-developer')
    if pad:
        check('the code window is over the settings', find('5', pkg=PKG) is not None)
    row = scroll_to(*WIRELESS)
    if not check('the row «wireless debugging» has the name the page says', row is not None and 'اللاسلكي' in row.text, words() if not row else row.text):
        return False
    tap(row, 1000)
    time.sleep(2)
    use = wait(*USE, pkg=SET, s=6)
    if use:
        tap(use, 1100)
    time.sleep(2)
    shot('5-allow')
    always = find('السماح باستخدام هذه الميزة على هذه الشبكة دائمًا', 'Always allow on this network')
    check('Android asks about the network, with «always»', always is not None and 'دائمًا' in always.text, words() if not always else always.text)
    if always:
        tap(always)
        time.sleep(0.5)
    ok = find(*ALLOW)
    if ok:
        tap(ok)
    check('wireless debugging is on', until('settings get global adb_wifi_enabled', lambda s: s == '1') == '1')
    pair = wait(*PAIR, pkg=SET, s=10)
    if not check('the row «pair with a code» has the name the page says', pair is not None and 'رمز الإقران' in pair.text, words() if not pair else pair.text):
        return False
    tap(pair, 1100)
    code = code_on_screen()
    if not check('Android shows six digits', code is not None, '' if code else words()):
        return False
    enter = pad_keys if pad else note_reply
    shot('6-code')
    wrong = str((int(code[0]) + 1) % 10) + code[1:]
    check('a wrong code typed', enter(wrong))
    no = 'الرمز غير صحيح. اكتب الرمز الظاهر الآن في الإعدادات.'
    if not pad:
        time.sleep(3)
    said = wait(no, s=10)
    if not said and not pad:
        sh('cmd statusbar expand-notifications')
        said = wait(no, s=6)
        sh('cmd statusbar collapse')
    check('a wrong code is refused, and said so', said is not None, '' if said else words())
    shot('7-wrong')
    time.sleep(6)
    again = code_on_screen(3)
    if not again:
        close = find('حسنًا', 'OK', 'Ok', pkg=SET)
        log('after the wrong code:', words()[:200], '· a button to close it:', close is not None)
        if close:
            tap(close)
            time.sleep(1)
        pair = wait(*PAIR, pkg=SET, s=6)
        if pair:
            tap(pair, 1100)
        again = code_on_screen()
    if not check('Android shows new digits', again is not None, '' if again else words()):
        return False
    time.sleep(1.5)
    at = time.time()
    check('the right code typed', enter(again))
    n = wait('مربوطة', s=30)
    if not check(f'linked, and Sara Home is back in front ({time.time() - at:.0f} s)', n is not None, '' if n else words()):
        shot('not-linked')
        why()
        return False
    time.sleep(2)
    return True


# ------------------------------------------------------------------ the parts

def part_pad():
    link('pad')
    shot('8-linked')


def part_link():
    if not link('note'):
        return
    time.sleep(3)
    left = find('رمز الربط', 'اكتب الرمز', pkg=UI)
    check('the notification is gone', left is None, '' if not left else left.text)
    shot('8-linked')
    check('the right to turn it on again was given', 'android.permission.WRITE_SECURE_SETTINGS: granted=true' in sh(f'dumpsys package {PKG}'))
    sh(f'am force-stop {PKG}')
    time.sleep(2)
    page()
    check('linked again after Sara Home restarts', wait('مربوطة', s=20) is not None)
    adb('reboot')
    time.sleep(20)
    adb('wait-for-device', t=150)
    until('getprop sys.boot_completed', lambda s: s == '1', 150)
    time.sleep(25)
    log('wireless debugging after the start:', sh('settings get global adb_wifi_enabled'))
    sh('input keyevent 82; wm dismiss-keyguard')
    page()
    n = wait('مربوطة', s=45)
    check('linked again by itself after the box restarts', n is not None, '' if n else words())
    shot('10-after-restart')
    # Unlinking
    press('مربوطة')
    time.sleep(1)
    shot('11-unlink')
    press('ألغِ الربط')
    check('unlinked: the first page is back', wait('غير مربوطة بعد', s=8) is not None)
    check('wireless debugging is off again', until('settings get global adb_wifi_enabled', lambda s: s != '1') != '1')
    check('the right was given back', 'WRITE_SECURE_SETTINGS: granted=true' not in sh(f'dumpsys package {PKG}'))


def scales():
    return sh('settings get global window_animation_scale; settings get global transition_animation_scale; '
              'settings get global animator_duration_scale').split()


def density():
    m = re.findall(r'density: (\d+)', sh('wm density'))
    return int(m[-1]) if m else 0


ASK = 'هل ما زال كل شيء يعمل؟'


def link_cable():
    """The computer's way, so that these parts do not wait for the wireless one."""
    sh('settings put global development_settings_enabled 1')
    if not page() or not press('عبر USB'):
        return False
    adb('tcpip', '5555')
    time.sleep(5)
    adb('wait-for-device', t=60)
    for _ in range(3):
        n = wait('اربط الآن', s=15)
        if n:
            tap(n)
        ask = wait(*ALLOW, s=12)
        if ask:
            always = find('السماح دائمًا من هذا الكمبيوتر', 'Always allow from this computer')
            if always:
                tap(always)
                time.sleep(0.5)
            tap(ask)
        if wait('مربوطة', s=12):
            return True
    return check('linked by the cable\'s way', False, words())


def part_tweaks():
    if not link_cable():
        return
    shot('1-tweaks')
    night = sh('cmd uimode night')
    press('سرعة الحركة فورية')
    time.sleep(2)
    check('instant: 0, 0, half', scales() == ['0', '0', '0.5'], scales())
    press('سرعة الحركة عادية')
    time.sleep(2)
    check('normal again', [float(x) for x in scales()] == [1, 1, 1], scales())
    press('سرعة الحركة أسرع')
    time.sleep(2)
    check('faster: half', scales() == ['0.5'] * 3, scales())

    # The display's size: unanswered, it goes back; answered, it stays.
    press('حجم العرض أكبر')
    ask = wait(ASK, s=20)
    check('larger: the question is on the screen (Sara Home was rebuilt by Android)', ask is not None, '' if ask else words())
    check('larger: 184', density() == 184, density())
    shot('2-size-ask')
    at = time.time()
    while density() != 160 and time.time() - at < 45:
        time.sleep(1)
    check(f'nobody answered: back to 160 by itself after {time.time() - at:.0f} s', density() == 160, density())
    time.sleep(5)
    check('the question is gone, the page is there', wait('التعديلات', s=12) is not None and find(ASK) is None)
    press('حجم العرض أصغر')
    check('smaller: asked', wait(ASK, s=20) is not None)
    press('كل شيء سليم')
    time.sleep(42)
    check('answered: it stays at 136 after the time', density() == 136, density())
    shot('3-smaller')
    press('حجم العرض عادي')
    wait(ASK, s=20)
    press('كل شيء سليم')
    time.sleep(2)
    check('normal size again', density() == 160, density())

    who = 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1'
    was = sh(who)
    press('الواجهة الأساسية')
    check('Sara Home is the home', PKG in until(who, lambda s: PKG in s), sh(who))
    press('الواجهة الأساسية')
    check('the first home is back', until(who, lambda s: s == was) == was, sh(who))
    press('الواجهة الأساسية')
    until(who, lambda s: PKG in s)

    def rights():
        p = sh(f'dumpsys package {PKG}')
        return ('POST_NOTIFICATIONS: granted=true' in p, 'ACCESS_FINE_LOCATION: granted=true' in p,
                PKG in sh('settings get secure enabled_notification_listeners'))
    log('rights before', rights())
    press('صلاحيات كاملة')
    time.sleep(4)
    check('the rights were given with no window', rights() == (True, True, True), rights())
    shot('4-rights')
    press('لا تُغلق في الخلفية')
    check('kept in the background', PKG in until('dumpsys deviceidle whitelist', lambda s: PKG in s))
    press('التحديث بلا سؤال')
    check('may update', 'allow' in until(f'appops get {PKG} REQUEST_INSTALL_PACKAGES', lambda s: 'allow' in s))
    # Android closes Sara Home when this one is taken: it must come back by itself, on the page.
    press('التحديث بلا سؤال')
    check('no more updates by itself', 'allow' not in until(f'appops get {PKG} REQUEST_INSTALL_PACKAGES', lambda s: 'allow' not in s))
    time.sleep(8)
    check('Sara Home came back on the page', wait('التحديث بلا سؤال', s=15) is not None, '' if find('التحديث بلا سؤال') else words())
    wait('مربوطة', s=20)
    press('التحديث بلا سؤال')
    check('may update, again', 'allow' in until(f'appops get {PKG} REQUEST_INSTALL_PACKAGES', lambda s: 'allow' in s))
    press('الليل والنهار للنظام')
    time.sleep(3)
    first = sh('cmd uimode night')
    log('system now:', first)
    press('تنظيف أعمق')
    time.sleep(2)
    shot('5-all-on')
    press('إغلاق')
    menu()
    n = wait('الوضع الليلي', 'الوضع النهاري')
    to_night = n is not None and 'الليلي' in (n.text + n.desc)
    if n:
        tap(n)
    want = 'yes' if to_night else 'no'
    said = until('cmd uimode night', lambda s: want in s, 15)
    check(f'the system follows Sara Home to {"night" if to_night else "day"}', want in said and said != first, f'{first} -> {said}')
    page()
    wait('مربوطة', s=20)
    shot('6-other-light')

    # Everything back
    press('تراجع عن كل التعديلات')
    time.sleep(1)
    shot('7-undo')
    press('تراجع عن الكل')
    time.sleep(12)
    check('undo: speed', [float(x) for x in scales()] == [1, 1, 1], scales())
    check('undo: home', sh(who) == was, sh(who))
    check('undo: only the rights given here were taken', rights() == (False, True, False), rights())
    check('undo: background', PKG not in sh('dumpsys deviceidle whitelist'))
    check('undo: update', 'allow' not in sh(f'appops get {PKG} REQUEST_INSTALL_PACKAGES'))
    check('undo: night', sh('cmd uimode night') == night, f'{night} -> ' + sh('cmd uimode night'))
    check('undo: the page is there, with nothing changed', wait('التعديلات', s=12) is not None, words())
    shot('8-undone')
    check('undo: Sara Home was opened again', PKG in sh('dumpsys activity activities | grep -m1 ResumedActivity'))


def off():
    return sh('pm list packages -d')


def part_apps():
    before = off()
    if not link_cable():
        return
    press('تطبيقات الشركة')
    wait('يمكن إيقافها', s=15)
    time.sleep(12)  # the memory of each
    shot('1-apps')
    log('apps:', words())
    nodes = dump()
    names = {'YouTube': 'com.google.android.youtube', 'Chrome': 'com.android.chrome', 'Photos': 'com.google.android.apps.photos',
             'Gmail': 'com.google.android.gm', 'YouTube Music': 'com.google.android.apps.youtube.music'}
    pick = next((n for n in names if find(n, nodes=nodes)), None)
    if not check('one of Google\'s spare apps is listed', pick is not None):
        return
    p = names[pick]
    press(pick)
    check(f'{pick}: the question is asked', wait(ASK, s=12) is not None)
    check(f'{pick}: stopped', p in off())
    shot('2-ask')
    at = time.time()
    while p in off() and time.time() - at < 45:
        time.sleep(1)
    check(f'nobody answered: it runs again after {time.time() - at:.0f} s', p not in off())
    time.sleep(6)
    # Sara Home itself dies with the question open: the box puts it back.
    press(pick)
    wait(ASK, s=12)
    check('stopped again', p in off())
    sh(f'am force-stop {PKG}')
    at = time.time()
    while p in off() and time.time() - at < 50:
        time.sleep(1)
    check(f'Sara Home was closed by force: the box put it back alone after {time.time() - at:.0f} s', p not in off())
    page()
    wait('مربوطة', s=20)
    press('تطبيقات الشركة')
    wait('يمكن إيقافها', s=15)
    time.sleep(10)
    if not find(pick):  # it uses no memory yet, so it is lower in the list
        for _ in range(6):
            sh('input swipe 440 600 440 330 300')
            time.sleep(1)
            if find(pick):
                break
    press(pick)
    wait(ASK, s=12)
    press('كل شيء سليم')
    time.sleep(42)
    check('answered: it stays stopped', p in off())
    shot('3-stopped')
    press('أعد تشغيل الكل')
    # Android turns some of its own off by itself (NFC, where there is none): only what the page stopped counts.
    at = time.time()
    now = until('pm list packages -d', lambda s: p not in s, 20)
    check(f'all turned on again after {time.time() - at:.0f} s', p not in now, f'off before: {before.split()} · now: {now.split()}')

    # The report
    press('التعديلات')
    press('تقرير عن حالة العلبة')
    ready = wait('التقرير جاهز', s=90)
    check('the report is written', ready is not None, '' if ready else words())
    shot('4-report')
    press('إلى جوالي')
    time.sleep(2)
    shot('5-report-phone')
    url = next((m.group(0) for n in dump() if (m := re.search(r'http://[0-9.]+:\d+/[0-9a-f]+', n.text))), None)
    if check('the phone\'s address is shown', url is not None):
        port, key = re.search(r':(\d+)(/.*)', url).groups()
        adb('forward', 'tcp:18765', 'tcp:' + port)
        with urllib.request.urlopen('http://127.0.0.1:18765' + key, timeout=20) as r:
            html = r.read().decode()
        check('the phone\'s page offers the report', key.strip('/') + '/report' in html, html[-600:])
        with urllib.request.urlopen('http://127.0.0.1:18765' + key + '/report', timeout=30) as r:
            text = r.read().decode('utf8', 'replace')
        check('the report has its parts', all(w in text for w in ('الذاكرة', 'التخزين', 'النظام')), len(text))
        check('no hardware address in it', not re.search(r'\b(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}\b', text))
        check('no network address in it', not re.search(r'\b(?:10|192\.168)(?:\.\d{1,3}){2,3}\b', text))
        check('no e-mail in it', not re.search(r'[\w.]+@[\w-]+\.\w{2,}', text))
        open(f'{OUT}/{PART}-report-start.txt', 'w', encoding='utf8').write(text[:6000])

    # Deeper clean: an app left in the background is really closed.
    press('إغلاق')
    page()
    wait('مربوطة', s=20)
    press('تنظيف أعمق')
    time.sleep(1)
    sh('am start -W -a android.settings.SETTINGS')
    sh('monkey -p com.android.chrome -c android.intent.category.LAUNCHER 1')
    time.sleep(6)
    home()
    log('chrome before:', sh('pidof com.android.chrome'))
    press('إغلاق', s=5)
    menu()
    press('تنظيف الذاكرة')
    time.sleep(4)
    shot('6-clean')
    n = wait('نظّف الآن', part=True, s=8)
    if n:
        tap(n)
    time.sleep(8)
    stopped = 'stopped=true' in sh('dumpsys package com.android.chrome | grep -m1 "User 0"')
    check('deeper clean closed the app for good', stopped and not sh('pidof com.android.chrome'), sh('dumpsys package com.android.chrome | grep -m1 "User 0"'))


def part_cable():
    sh('settings put global development_settings_enabled 1')
    page()
    press('عبر USB')
    time.sleep(1)
    shot('1-before')
    # The emulator already listens there, as a box after the command: the page then says it has arrived.
    check('the page tells the command, or that it arrived', wait('adb tcpip 5555', 'وصل الأمر', part=True, s=6) is not None, words()[:300])
    print(adb('tcpip', '5555'))
    time.sleep(6)
    adb('wait-for-device', t=60)
    time.sleep(3)
    ready = wait('اربط الآن', s=15)
    check('the page saw the computer\'s command by itself', ready is not None, '' if ready else words())
    shot('2-ready')
    press('اربط الآن')
    time.sleep(4)
    log('Android asks:', words())
    shot('3-android-asks')
    n = find('السماح دائمًا من هذا الكمبيوتر', 'Always allow from this computer')
    if n:
        tap(n)
    n = find(*ALLOW)
    if n:
        tap(n)
    ok = wait('مربوطة', s=20)
    check('linked by the cable\'s way', ok is not None, '' if ok else words())
    shot('4-linked')
    press('سرعة الحركة أسرع')
    time.sleep(2)
    check('a setting changes over it', scales() == ['0.5'] * 3, scales())
    sh(f'am force-stop {PKG}')
    page()
    check('linked again after Sara Home restarts', wait('مربوطة', s=20) is not None)
    # The same page by day, and in English
    press('إغلاق')
    menu()
    n = wait('الوضع الليلي', 'الوضع النهاري')
    if n:
        tap(n)
    time.sleep(3)
    page()
    wait('مربوطة', s=20)
    time.sleep(2)
    shot('5-other-light')
    press('تطبيقات الشركة')
    wait('يمكن إيقافها', s=15)
    time.sleep(10)
    shot('6-other-light-apps')


setup()
try:
    {'link': part_link, 'pad': part_pad, 'tweaks': part_tweaks, 'apps': part_apps, 'cable': part_cable}[PART]()
except Exception as e:  # what was learned so far is still written
    check('the test ran to its end', False, repr(e))
shot('end')
app = adb('logcat', '-d', '-v', 'time', t=60)
keep = [l for l in app.split('\n') if re.search(r'SaraHome|FATAL|E/AndroidRuntime|AdbDebugging|ActivityTaskManager.*(START|Displayed|Force)|am_crash|ANR in|Killing \d+:com.example.duohome|adbd.*(pair|tls|auth)|NsdService', l) and 'uiautomator' not in l and ' key ' not in l]
open(f'{OUT}/{PART}-log.txt', 'w', encoding='utf8').write('\n'.join(keep[-500:]))
check('Sara Home did not crash', not re.search(r'Process: ' + re.escape(PKG), adb('logcat', '-d', '-b', 'crash', t=30)))
log('failures:', fails)
sys.exit(0)  # the answers are in the log, committed with the pictures
