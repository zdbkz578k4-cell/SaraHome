"""places.py NOW: what the free search answered before for some words in Jeddah, as the home keeps it (files/places.json)."""
import json
import sys

now = int(sys.argv[1]) * 1000
CAR = (21.5499, 39.2352)
FOUND = {
    "ar مول": [("السلام مول", "طريق الملك عبدالله، حي الفيحاء", 21.5078, 39.2239), ("عزيز مول", "شارع السويس، حي الفيصلية", 21.5765, 39.1960),
               ("الأندلس مول", "طريق الأمير ماجد، حي الفيحاء", 21.5077, 39.2161), ("الياسمين مول", "شارع أبو هريرة، حي المروة", 21.5931, 39.2291),
               ("صيرفي ميقا مول", "شارع السيدة خديجة، حي الفيصلية", 21.5570, 39.1845), ("مول العرب", "شارع النزهة، حي النزهة", 21.6325, 39.1562)],
    "en mall": [("Al Salam Mall", "King Abdullah Road, Al-Faiha", 21.5078, 39.2239), ("Aziz Mall", "Al Suways Street, Al-Faisaliyah", 21.5765, 39.1960),
                ("Mall of Arabia", "Al-Nuzhah Street, Al-Nuzhah", 21.6325, 39.1562)],
}
print(json.dumps({k: {"at": now, "lat": CAR[0], "lng": CAR[1], "places": [[n, w, la, lo, False, 0] for n, w, la, lo in v]}
                  for k, v in FOUND.items()}, ensure_ascii=False))
