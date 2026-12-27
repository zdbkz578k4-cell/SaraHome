#!/usr/bin/env python3
"""Listens to every station of RadioStations.java for a while: does it answer, and how loud is it (EBU R128)?

usage: check.py [SECONDS]    needs ffmpeg; prints one line for each station, the loudest first
"""
import concurrent.futures as cf
import pathlib
import re
import subprocess
import sys

SECONDS = int(sys.argv[1]) if len(sys.argv) > 1 else 40
SOURCE = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/java/com/example/duohome/RadioStations.java"
ENTRY = re.compile(r'new Station\("([^"]+)",\s*"([^"]+)".*?"(https?://[^"]+)"', re.S)


def listen(station):
    key, name, url = station
    cmd = ["ffmpeg", "-hide_banner", "-nostats", "-user_agent", "Mozilla/5.0", "-rw_timeout", "15000000", "-t", str(SECONDS),
           "-i", url, "-vn", "-af", "ebur128=peak=true", "-f", "null", "-"]
    try:
        text = subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=SECONDS + 45).stderr
    except subprocess.TimeoutExpired:
        return key, name, None, None, "no end within the time"
    loud = re.findall(r"I:\s+(-?[\d.]+) LUFS", text)
    peak = re.findall(r"Peak:\s+(-?[\d.]+) dBFS", text)
    if not loud:
        why = [line for line in text.splitlines() if re.search(r"error|refused|40\d|50\d|denied|invalid|timed out", line, re.I)]
        return key, name, None, None, (why or ["silent"])[-1].strip()[:150]
    return key, name, float(loud[-1]), float(peak[-1]) if peak else None, ""


stations = ENTRY.findall(SOURCE.read_text(encoding="utf-8"))
with cf.ThreadPoolExecutor(10) as pool:
    rows = list(pool.map(listen, stations))
heard = sorted((r for r in rows if r[2] is not None), key=lambda r: -r[2])
for key, name, loud, peak, _ in heard:
    print(f"HEARD\t{key}\t{name}\t{loud:.1f}\t{peak}")
for key, name, _, _, why in (r for r in rows if r[2] is None):
    print(f"MISSED\t{key}\t{name}\t{why}")
print(f"{len(stations)} stations, {len(heard)} heard")
