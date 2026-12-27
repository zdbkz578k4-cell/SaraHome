"""What the free place services answer for a few searches in Jeddah: the search itself, and the driving times to its results."""
import concurrent.futures as cf
import json
import math
import time
import urllib.parse
import urllib.request

LAT, LON = 21.5499, 39.2352
WORDS = ["مول", "السلام مول", "كورنيش جدة", "مطار الملك عبدالعزيز", "شارع التحلية", "حي الصفا", "ايكيا", "Red Sea Mall", "صيدلية النهدي", "البيك", "محطة بنزين",
         "مستشفى الملك فهد", "جامعة الملك عبدالعزيز", "الحمراء", "حراج السيارات", "المطار"]


def ask(url, data=None):
    r = urllib.request.Request(url, data=data, headers={"User-Agent": "car-home-place-test/1.0", "Accept-Language": "ar"})
    t = time.time()
    try:
        with urllib.request.urlopen(r, timeout=25) as a:
            return a.status, a.read().decode("utf-8", "replace"), time.time() - t
    except urllib.error.HTTPError as e:
        return e.code, e.read()[:300].decode("utf-8", "replace"), time.time() - t
    except Exception as e:
        return 0, str(e), time.time() - t


def km(lat, lon):
    return math.hypot((lon - LON) * 111.32 * math.cos(math.radians(LAT)), (lat - LAT) * 110.574)


def photon(q, extra=""):
    d = 0.45
    url = ("https://photon.komoot.io/api/?" + urllib.parse.urlencode({"q": q, "lat": LAT, "lon": LON, "limit": 8, "bbox": f"{LON-d},{LAT-d},{LON+d},{LAT+d}"}) + extra)
    code, body, took = ask(url)
    out = [f"PHOTON «{q}»{extra}: {code} {took:.1f}s"]
    if code == 200:
        for f in json.loads(body)["features"]:
            p, (lon, lat) = f["properties"], f["geometry"]["coordinates"]
            out.append(f"   {km(lat, lon):5.1f} km  {p.get('name')} | {p.get('osm_key')}={p.get('osm_value')} | type {p.get('type')} | street {p.get('street')} | locality {p.get('locality')} | district {p.get('district')} | city {p.get('city')}")
    else:
        out.append("   " + body[:200])
    return "\n".join(out)


with cf.ThreadPoolExecutor(3) as pool:
    for r in pool.map(photon, WORDS):
        print(r, flush=True)
print(photon("السلام مول", "&lang=ar"))
print(photon("مول", "&osm_tag=shop:mall"))
code, body, took = ask("https://photon.komoot.io/api/?" + urllib.parse.urlencode({"q": "السلام مول", "lat": LAT, "lon": LON, "limit": 1}))
print("RAW", body[:900])

for q in WORDS[:9]:
    d = 0.45
    url = "https://nominatim.openstreetmap.org/search?" + urllib.parse.urlencode({"q": q, "format": "jsonv2", "limit": 6, "accept-language": "ar", "addressdetails": 1, "viewbox": f"{LON-d},{LAT+d},{LON+d},{LAT-d}", "bounded": 1})
    code, body, took = ask(url)
    print(f"NOMINATIM «{q}»: {code} {took:.1f}s")
    if code == 200:
        for p in json.loads(body):
            a = p.get("address", {})
            print(f"   {km(float(p['lat']), float(p['lon'])):5.1f} km  {p.get('name')} | {p.get('category')}={p.get('type')} | {a.get('road')} | {a.get('neighbourhood')} | {a.get('suburb')} | {a.get('city')}")
    else:
        print("   " + body[:200])
    time.sleep(1.2)

spots = [(39.1730, 21.5080), (39.2190, 21.5010), (39.1660, 21.6310), (39.1100, 21.6270)]
way = ";".join(f"{x},{y}" for x, y in [(LON, LAT)] + spots)
for server in ("https://routing.openstreetmap.de/routed-car", "https://router.project-osrm.org"):
    code, body, took = ask(f"{server}/table/v1/driving/{way}?sources=0&annotations=duration,distance")
    print("TABLE", server, code, f"{took:.1f}s", body[:700])
