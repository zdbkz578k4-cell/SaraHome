"""For «+live» (capture.sh): the matches as the home keeps them on the box, as if read a moment ago: the real fixtures of
2 January 2027 (matches.json: id, competition, day, minute of the day, home, away) moved to today, with made-up scores:
some finished, some being played, the rest later today; «+live=quiet»: nothing more today. Prints the file."""
import json, os, sys, time

now = int(sys.argv[1]) if len(sys.argv) > 1 else int(time.time())
quiet = len(sys.argv) > 2 and sys.argv[2] == "quiet"
midnight = (now + 3 * 3600) // 86400 * 86400 - 3 * 3600  # Riyadh's
rows, played = [], 0
for i, (id, league, day, minute, home, away) in enumerate(json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "matches.json")))):
    at, state, clock, goals = midnight + day * 86400 + minute * 60, 0, "", ("0", "0")
    if day < 0:
        state, clock, goals = 2, "90'", (str(i % 4), str(i % 3))
    elif day == 0:
        k = played % 4  # of every four: one finished, two being played, one to come
        played += 1
        if k == 0 or quiet:
            at, state, clock, goals = now - 3 * 3600, 2, "90'+4'", (str(played % 3), str((played + 1) % 4))
        elif k < 3:
            at, state, clock, goals = now - 4000, 1, ["67'", "45'+2'", "HT"][played % 3], (str(played % 3), str(played % 2))
        else:
            at = min(now + 1800 * played, midnight + 86400 - 900)
    rows.append([id, league, state, at * 1000, True, clock, now * 1000, home[:6] + [goals[0], home[6]], away[:6] + [goals[1], away[6]]])
rows.sort(key=lambda r: (r[3], r[1]))
print(json.dumps({"at": [now * 1000] * 6, "matches": rows}, ensure_ascii=False))
