#!/usr/bin/env python3
"""Turns the free icon sets into Android files. Run again only to add or change an icon.

    python3 -I tools/icons/build_icons.py ICONIFY_DIR SIMPLE_ICONS_DIR app/src/main/res

ICONIFY_DIR holds the unpacked npm packages @iconify-json/material-symbols and @iconify-json/meteocons
(ICONIFY_DIR/material-symbols/package/icons.json ...); SIMPLE_ICONS_DIR is the unpacked npm package simple-icons.

  - Material Symbols (Google, Apache 2.0): the home's own icons, and the glyphs of the system's apps -> drawable/ms_*.xml
  - Simple Icons (CC0): the brands' marks for the apps' tiles -> drawable/si_*.xml
  - Meteocons (Bas Milius, MIT): the weather, written as still SVG files for render_weather.js -> wx_*.svg

Path data is written again with every number and arc flag apart, so Android's path reader never meets the
packed forms ("a1 1 0 011 1", ".5.5") that it reads wrongly.
"""
import json
import os
import re
import sys

MATERIAL = {
    # the home
    'book': 'menu-book-rounded', 'radio': 'radio-rounded', 'music': 'music-note-rounded',
    'play': 'play-arrow-rounded', 'pause': 'pause-rounded', 'prev': 'skip-previous-rounded', 'next': 'skip-next-rounded',
    'apps': 'grid-view-rounded', 'menu': 'apps-rounded', 'sun': 'sunny-rounded', 'moon': 'bedtime-rounded',
    'files': 'move-to-inbox-rounded', 'ram': 'cleaning-services-rounded', 'wifi': 'wifi-rounded',
    'pin': 'location-on-rounded', 'gear': 'settings-rounded', 'sliders': 'tune-rounded', 'close': 'close-rounded',
    'shield': 'shield-rounded', 'bolt': 'bolt-rounded', 'check': 'check-rounded',
    # the video card
    'fullscreen': 'fullscreen-rounded', 'fullexit': 'fullscreen-exit-rounded', 'back10': 'replay-10-rounded',
    'fwd10': 'forward-10-rounded', 'video': 'smart-display-rounded',
    # the next turn in the card (from OsmAnd)
    'tleft': 'turn-left-rounded', 'tright': 'turn-right-rounded', 'tsleft': 'turn-slight-left-rounded',
    'tsright': 'turn-slight-right-rounded', 'tshleft': 'turn-sharp-left-rounded', 'tshright': 'turn-sharp-right-rounded',
    'straight': 'straight-rounded', 'uleft': 'u-turn-left-rounded', 'uright': 'u-turn-right-rounded',
    'kleft': 'fork-left-rounded', 'kright': 'fork-right-rounded', 'rndleft': 'roundabout-left-rounded',
    'rndright': 'roundabout-right-rounded', 'offroute': 'alt-route-rounded',
    # the Quran library and every app's page
    'eq': 'graphic-eq-rounded', 'star': 'star-rounded', 'staroff': 'star-outline-rounded',
    'surahs': 'format-list-numbered-rounded', 'saved': 'offline-pin-rounded', 'save': 'arrow-circle-down-rounded',
    'touch': 'touch-app-rounded', 'top': 'vertical-align-top-rounded', 'info': 'info-rounded',
    'hide': 'visibility-off-rounded', 'trash': 'delete-rounded',
    # YouTube's page
    'search': 'search-rounded', 'fire': 'local-fire-department-rounded', 'subs': 'subscriptions-rounded',
    'history': 'history-rounded', 'news': 'newspaper-rounded', 'sport': 'sports-soccer-rounded', 'chevron': 'keyboard-arrow-down-rounded',
    'live': 'sensors-rounded', 'library': 'video-library-rounded', 'follow': 'person-add-rounded',
    'unfollow': 'person-remove-rounded',
    # the box's page («تطوير العلبة»)
    'chip': 'memory-rounded', 'link': 'link-rounded', 'linkoff': 'link-off-rounded', 'undo': 'undo-rounded',
    'report': 'description-rounded', 'home': 'home-rounded', 'key': 'key-rounded', 'motion': 'animation-rounded',
    'aspect': 'aspect-ratio-rounded', 'daynight': 'routine-rounded', 'update': 'system-update-alt-rounded',
    'lock': 'lock-rounded', 'power': 'power-settings-new-rounded', 'help': 'help-rounded', 'erase': 'backspace-rounded',
    'heat': 'thermostat-rounded', 'clock': 'schedule-rounded', 'disk': 'hard-drive-rounded', 'speed': 'speed-rounded',
    'car': 'directions-car-rounded', 'bluetooth': 'bluetooth-rounded', 'screen': 'tv-rounded', 'cable': 'usb-rounded',
    'share': 'share', 'phone': 'smartphone',
    # the spoken turns
    'speaker': 'volume-up-rounded', 'speakerlow': 'volume-down-rounded',
    # the system's apps
    'call': 'call-rounded', 'person': 'person-rounded', 'alarm': 'alarm-rounded', 'camera': 'photo-camera-rounded',
    'folder': 'folder-rounded', 'image': 'image-rounded', 'calculate': 'calculate-rounded', 'sms': 'sms-rounded',
    'globe': 'language', 'mail': 'mail-rounded', 'mic': 'mic-rounded', 'download': 'download-rounded',
}

BRANDS = """googlemaps waze here spotify youtubemusic applemusic deezer soundcloud shazam audible castbox pocketcasts
vlcmediaplayer youtube youtubekids netflix twitch tiktok whatsapp telegram messenger facebook signal snapchat instagram x
discord zoom googlemeet googlechrome gmail googledrive googlecalendar googlephotos googleplay google googleassistant
googlegemini googlekeep googletranslate googlemessages googletv googlehome googlelens googlenews googleauthenticator
googlepay uber aliexpress firefoxbrowser opera brave duolingo kodi plex androidauto speedtest paypal reddit pinterest
deliveroo crunchyroll vimeo dailymotion threads bluesky wechat line viber youtubestudio""".split()

WEATHER = ['clear-day-fill', 'clear-night-fill', 'partly-cloudy-day-fill', 'partly-cloudy-night-fill', 'overcast-fill',
           'fog-day-fill', 'fog-night-fill', 'partly-cloudy-day-drizzle-fill', 'partly-cloudy-night-drizzle-fill',
           'rain-fill', 'snow-fill', 'partly-cloudy-day-rain-fill', 'partly-cloudy-night-rain-fill',
           'thunderstorms-day-fill', 'thunderstorms-night-fill', 'cloudy-fill']

ARGS = {'M': 2, 'L': 2, 'H': 1, 'V': 1, 'C': 6, 'S': 4, 'Q': 4, 'T': 2, 'A': 7, 'Z': 0}
NUM = re.compile(r'[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?')


def fmt(x):
    s = ('%.3f' % x).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s


def normalize(d):
    out, i, cmd = [], 0, None
    n = len(d)
    while i < n:
        c = d[i]
        if c in ' \t\r\n,':
            i += 1
            continue
        if c.upper() in ARGS:
            cmd = c
            i += 1
            if c.upper() == 'Z':
                out.append(c)
                continue
        elif cmd is None:
            raise ValueError('path starts with a number: ' + d[:30])
        count = ARGS[cmd.upper()]
        vals = []
        for k in range(count):
            while i < n and d[i] in ' \t\r\n,':
                i += 1
            if cmd.upper() == 'A' and k in (3, 4):
                if d[i] not in '01':
                    raise ValueError('arc flag ' + repr(d[i:i + 10]))
                vals.append(d[i])
                i += 1
                continue
            m = NUM.match(d, i)
            if not m:
                raise ValueError('number expected at ' + repr(d[i:i + 20]))
            vals.append(fmt(float(m.group())))
            i = m.end()
        out.append(cmd + ' '.join(vals))
        if cmd == 'M':
            cmd = 'L'
        elif cmd == 'm':
            cmd = 'l'
    return ' '.join(out)


def paths(body):
    rest = re.sub(r'<path\b[^>]*/>', '', body)
    if re.search(r'<(?!/?(?:svg|title)\b)\w', rest):
        raise ValueError('not only paths: ' + rest[:80])
    found = []
    for p in re.findall(r'<path\b[^>]*/>', body):
        d = re.search(r'\sd="([^"]+)"', p).group(1)
        even = 'evenodd' in p
        found.append((normalize(d), even))
    return found


def vector(found, w, h):
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
             f'    android:width="24dp" android:height="24dp" android:viewportWidth="{w}" android:viewportHeight="{h}">']
    for d, even in found:
        extra = ' android:fillType="evenOdd"' if even else ''
        lines.append(f'    <path android:fillColor="#FFFFFFFF"{extra} android:pathData="{d}"/>')
    lines.append('</vector>')
    return '\n'.join(lines) + '\n'


def iconify(base, name):
    return json.load(open(os.path.join(base, name, 'package', 'icons.json')))


def get(data, name):
    if name in data['icons']:
        i = data['icons'][name]
        return i['body'], i.get('width', data.get('width', 24)), i.get('height', data.get('height', 24))
    alias = data.get('aliases', {}).get(name)
    if alias and len(alias) == 1:
        return get(data, alias['parent'])
    raise KeyError(name)


def still(body):
    body = re.sub(r'<animate\w*\b[^>]*/>', '', body)
    body = re.sub(r'<animate\w*\b[^>]*>.*?</animate\w*>', '', body, flags=re.S)
    return body.replace(' opacity="0"', '')


def main():
    icons, simple, res = sys.argv[1:4]
    drawable = os.path.join(res, 'drawable')
    ms = iconify(icons, 'material-symbols')
    for key, name in MATERIAL.items():
        body, w, h = get(ms, name)
        open(os.path.join(drawable, f'ms_{key}.xml'), 'w').write(vector(paths(body), w, h))
    for slug in BRANDS:
        svg = open(os.path.join(simple, 'icons', slug + '.svg')).read()
        vb = re.search(r'viewBox="0 0 (\S+) (\S+)"', svg)
        open(os.path.join(drawable, f'si_{slug}.xml'), 'w').write(vector(paths(svg), vb.group(1), vb.group(2)))
    met = iconify(icons, 'meteocons')
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'weather')
    os.makedirs(out, exist_ok=True)
    for name in WEATHER:
        body, w, h = get(met, name)
        open(os.path.join(out, name + '.svg'), 'w').write(
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}">{still(body)}</svg>')
    print(len(MATERIAL), 'material,', len(BRANDS), 'brands,', len(WEATHER), 'weather')


if __name__ == '__main__':
    main()
