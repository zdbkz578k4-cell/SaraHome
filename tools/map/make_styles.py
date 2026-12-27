#!/usr/bin/env python3
"""
Writes the home's two map looks (day and night) for MapLibre into app/src/main/assets/map/.

The tiles and the letters come from OpenFreeMap (OpenStreetMap data in the OpenMapTiles layout), free and
without a key. Only roads, water, green, buildings and place names are drawn: the map sits behind the home,
quiet and pale by day, deep blue by night, like the approved mockup.

    python3 -I tools/map/make_styles.py app/src/main/assets/map
"""
import json
import os
import sys

TILES = "https://tiles.openfreemap.org/planet"
GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
REGULAR = ["Noto Sans Regular"]
BOLD = ["Noto Sans Bold"]
# The app swaps "name:ar" for "name:en" when the home is in English.
NAME = ["coalesce", ["get", "name:ar"], ["get", "name"]]

LOOKS = {
    "day": dict(
        bg="#EDF0F4", green="#D9EBD8", water="#C6D9EE", building="#E1E5EB", building_line="#D3D9E1",
        minor="#FFFFFF", minor_case="#DCE1E8", mid="#FFFFFF", mid_case="#D2D8E1",
        major="#FBE6A4", major_case="#EBCB73", motorway="#F8D47A", motorway_case="#DDB052",
        rail="#CDD3DC", border="#B7C0CD",
        road_text="#5B6B80", place_text="#334155", water_text="#5F86B4", halo="#FFFFFF",
        route="#3B82F6", route_case="#1D4ED8",
    ),
    "night": dict(
        bg="#0A1628", green="#0D2430", water="#050E1B", building="#10203A", building_line="#162A4A",
        minor="#182A44", minor_case="#0A1628", mid="#1F3456", mid_case="#0A1628",
        major="#34476A", major_case="#0A1628", motorway="#7A6230", motorway_case="#0A1628",
        rail="#1C2C46", border="#2C3E5C",
        road_text="#8FA3C0", place_text="#B8C6DA", water_text="#4E6E96", halo="#0A1628",
        route="#4C9BFF", route_case="#0B3A8F",
    ),
}

MINOR = ["minor", "service", "track"]
MID = ["tertiary", "secondary"]
MAJOR = ["primary", "trunk"]
MOTORWAY = ["motorway"]


def is_class(classes):
    return ["match", ["get", "class"], classes, True, False]


def width(stops):
    out = ["interpolate", ["exponential", 1.5], ["zoom"]]
    for z, w in stops:
        out += [z, w]
    return out


def road(id_, classes, color, stops, minzoom=0, case=False):
    layer = {
        "id": id_, "type": "line", "source": "omt", "source-layer": "transportation",
        "filter": ["all", is_class(classes), ["!=", ["get", "brunnel"], "tunnel"]],
        "layout": {"line-cap": "round", "line-join": "round"},
        "paint": {"line-color": color, "line-width": width(stops)},
    }
    if minzoom:
        layer["minzoom"] = minzoom
    if case:
        layer["layout"]["line-cap"] = "butt"
    return layer


def route_line(id_, color, stops):
    """The way drawn on the map; the app fills the "route" source (MapBackdrop)."""
    return {"id": id_, "type": "line", "source": "route",
            "layout": {"line-cap": "round", "line-join": "round"},
            "paint": {"line-color": color, "line-width": width(stops)}}


def style(name, c):
    route_w = [(8, 5.0), (14, 8.0), (16, 14.0), (18, 22.0)]
    minor_w = [(12, 0.5), (14, 2.0), (16, 6.0), (18, 16.0)]
    mid_w = [(9, 0.6), (12, 1.6), (14, 4.0), (16, 9.0), (18, 20.0)]
    major_w = [(6, 0.6), (10, 1.8), (13, 4.0), (16, 11.0), (18, 24.0)]
    moto_w = [(5, 0.8), (10, 2.4), (13, 5.0), (16, 13.0), (18, 28.0)]

    def wider(stops, by):
        return [(z, w * by + 1.0) for z, w in stops]

    layers = [
        {"id": "bg", "type": "background", "paint": {"background-color": c["bg"]}},
        {"id": "green", "type": "fill", "source": "omt", "source-layer": "landcover",
         "filter": is_class(["wood", "grass", "farmland"]),
         "paint": {"fill-color": c["green"], "fill-opacity": 0.7}},
        {"id": "park", "type": "fill", "source": "omt", "source-layer": "park",
         "paint": {"fill-color": c["green"]}},
        {"id": "water", "type": "fill", "source": "omt", "source-layer": "water",
         "paint": {"fill-color": c["water"]}},
        {"id": "waterway", "type": "line", "source": "omt", "source-layer": "waterway",
         "paint": {"line-color": c["water"], "line-width": width([(10, 0.6), (16, 3.0)])}},
        {"id": "building", "type": "fill", "source": "omt", "source-layer": "building", "minzoom": 14,
         "paint": {"fill-color": c["building"], "fill-outline-color": c["building_line"]}},
        {"id": "border", "type": "line", "source": "omt", "source-layer": "boundary",
         "filter": ["all", ["<=", ["get", "admin_level"], 4], ["!=", ["get", "maritime"], 1]],
         "paint": {"line-color": c["border"], "line-width": 1.0, "line-dasharray": [3, 2]}},
        {"id": "rail", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 12,
         "filter": is_class(["rail", "transit"]),
         "paint": {"line-color": c["rail"], "line-width": 1.2, "line-dasharray": [2, 2]}},
        road("minor-case", MINOR, c["minor_case"], wider(minor_w, 1.0), 12, True),
        road("mid-case", MID, c["mid_case"], wider(mid_w, 1.0), 9, True),
        road("major-case", MAJOR, c["major_case"], wider(major_w, 1.0), 6, True),
        road("motorway-case", MOTORWAY, c["motorway_case"], wider(moto_w, 1.0), 5, True),
        road("minor", MINOR, c["minor"], minor_w, 12),
        road("mid", MID, c["mid"], mid_w, 9),
        road("major", MAJOR, c["major"], major_w, 6),
        road("motorway", MOTORWAY, c["motorway"], moto_w, 5),
        route_line("route-case", c["route_case"], [(z, w + 5.0) for z, w in route_w]),
        route_line("route-line", c["route"], route_w),
        {"id": "water-name", "type": "symbol", "source": "omt", "source-layer": "water_name", "minzoom": 10,
         "layout": {"text-field": NAME, "text-font": REGULAR, "text-size": 12},
         "paint": {"text-color": c["water_text"], "text-halo-color": c["halo"], "text-halo-width": 1.2}},
        {"id": "road-name", "type": "symbol", "source": "omt", "source-layer": "transportation_name", "minzoom": 13,
         "filter": is_class(MINOR + MID + MAJOR + MOTORWAY),
         "layout": {"text-field": NAME, "text-font": REGULAR, "symbol-placement": "line",
                    "text-size": ["interpolate", ["linear"], ["zoom"], 13, 11, 17, 15],
                    "text-max-angle": 30, "symbol-spacing": 320},
         "paint": {"text-color": c["road_text"], "text-halo-color": c["halo"], "text-halo-width": 1.6}},
        {"id": "place-small", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 12,
         "filter": is_class(["suburb", "neighbourhood", "quarter", "village", "hamlet"]),
         "layout": {"text-field": NAME, "text-font": REGULAR,
                    "text-size": ["interpolate", ["linear"], ["zoom"], 12, 12, 16, 15]},
         "paint": {"text-color": c["place_text"], "text-halo-color": c["halo"], "text-halo-width": 1.6,
                   "text-opacity": 0.8}},
        {"id": "place-big", "type": "symbol", "source": "omt", "source-layer": "place",
         "filter": is_class(["city", "town"]),
         "layout": {"text-field": NAME, "text-font": BOLD,
                    "text-size": ["interpolate", ["linear"], ["zoom"], 6, 13, 12, 18]},
         "paint": {"text-color": c["place_text"], "text-halo-color": c["halo"], "text-halo-width": 2.0}},
        # The place touched on the map; the app gives the "pin" picture and fills the source.
        {"id": "pin", "type": "symbol", "source": "pin",
         "layout": {"icon-image": "pin", "icon-anchor": "bottom", "icon-allow-overlap": True,
                    "icon-ignore-placement": True}},
        # The places found by their name, each with the picture of its own number; the chosen one over the others.
        {"id": "found", "type": "symbol", "source": "found",
         "layout": {"icon-image": ["get", "pin"], "icon-anchor": "bottom", "icon-allow-overlap": True,
                    "icon-ignore-placement": True, "symbol-sort-key": ["get", "over"]}},
    ]
    empty = {"type": "geojson", "data": {"type": "FeatureCollection", "features": []}}
    return {
        "version": 8,
        "name": "sara-" + name,
        "sources": {"omt": {"type": "vector", "url": TILES,
                            "attribution": "OpenFreeMap © OpenMapTiles © OpenStreetMap"},
                    "route": empty, "pin": empty, "found": empty},
        "glyphs": GLYPHS,
        "layers": layers,
    }


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/map"
    os.makedirs(out, exist_ok=True)
    for name, colours in LOOKS.items():
        with open(os.path.join(out, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(style(name, colours), f, ensure_ascii=False, separators=(",", ":"))
            f.write("\n")


if __name__ == "__main__":
    main()
