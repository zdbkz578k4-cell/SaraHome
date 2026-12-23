"""Points a second apart along the road service's way between two places: drive.py LON LAT TO_LON TO_LAT METRES"""
import json
import math
import sys
import urllib.request

SPEED = 13.0
lon, lat, to_lon, to_lat, far = map(float, sys.argv[1:6])
line = None
for server in ("https://routing.openstreetmap.de/routed-car", "https://router.project-osrm.org"):
    url = f"{server}/route/v1/driving/{lon:.6f},{lat:.6f};{to_lon:.6f},{to_lat:.6f}?overview=full&geometries=geojson"
    try:
        ask = urllib.request.Request(url, headers={"User-Agent": "map-screenshot-test/1.0"})
        answer = json.load(urllib.request.urlopen(ask, timeout=20))
        line = answer["routes"][0]["geometry"]["coordinates"]
        print(f"{server}: {answer['routes'][0]['distance']:.0f} m", file=sys.stderr)
        break
    except Exception as e:
        print(f"{server}: {e}", file=sys.stderr)
if not line:
    sys.exit(1)
gone, due = 0.0, 0.0
for (ax, ay), (bx, by) in zip(line, line[1:]):
    d = math.hypot((bx - ax) * 111320 * math.cos(math.radians(ay)), (by - ay) * 110574)
    while due <= gone + d and due <= far:
        t = (due - gone) / d if d else 0
        print(f"{ax + (bx - ax) * t:.6f} {ay + (by - ay) * t:.6f}")
        due += SPEED
    gone += d
