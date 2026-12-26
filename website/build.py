#!/usr/bin/env python3
"""Builds index.html, one file that works offline, from page.html, car.js, live.js, the real drives in ../samples and the app's fonts.

  python3 website/build.py

Needs only the standard library. Change page.html, car.js (the see-through car) and live.js (the live screen), never index.html.
"""
import base64
import gzip
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
DRIVES = os.path.join(HERE, "..", "samples", "drives")
FONTS = os.path.join(HERE, "..", "cardiag-app", "ui", "src", "main", "res", "font")
CITY, WARM_IDLE, SHORT = "1797705265871", "1797707105762", "1797708944534"

# name on the button, drive, from second, to second
CLIPS = [("Idling", WARM_IDLE, 330, 350), ("Hardest pull, 3,500 rpm", CITY, 97, 125),
         ("Up to 68 km/h", CITY, 312, 345), ("Slow traffic", CITY, 385, 415), ("Speed breaker, up to 4th", CITY, 207, 240)]
LIST = [(SHORT, "20 December, 1:05 am", "5 min"), (WARM_IDLE, "20 December, 12:35 am", "7 min"),
        (CITY, "20 December, 12:04 am", "15 min")]


def read(drive):
    """[(ms, rpm, effort %, km/h, coolant, pedal %, clutch down, brake on)] 20 times a second. What the bytes mean: docs/TIMELINE.md, 2026-12-20."""
    rows, coolant, feet, due = [], 0, (0, 0, 0), 0
    with gzip.open(os.path.join(DRIVES, drive, "raw-0.log.gz"), "rt") as log:
        for line in log:
            if line[0] == "#":
                continue
            t, frame = line.split()
            if frame.startswith("t329"):
                b = bytes.fromhex(frame[5:])
                coolant = round(b[1] * .75 - 48)
                feet = round(b[6] * .3906), b[3] >> 7, b[4] >> 1 & 1
            elif frame.startswith("t316") and int(t) >= due:
                b = bytes.fromhex(frame[5:])
                rows.append((int(t), round((b[2] | b[3] << 8) / 4), round(b[1] * .390625), b[6], coolant, *feet))
                due = int(t) // 50 * 50 + 50
    return rows


def main():
    drives = {d: read(d) for d in (CITY, WARM_IDLE, SHORT)}
    clips = []
    for name, drive, start, end in CLIPS:
        part = [r for r in drives[drive] if start * 1000 <= r[0] < end * 1000]
        # the engine speed of the minute before, 5 times a second, so that the line is full from the start
        before = [r[1] for r in drives[drive] if (start - 60) * 1000 <= r[0] < start * 1000]
        clips.append([name, [[r[i] for r in part] for i in range(1, 8)], before[::4]])
    shown = []
    for drive, name, length in LIST:
        rows = drives[drive]
        some = [rows[i * (len(rows) - 1) // 229] for i in range(230)]
        shown.append([name, length, [r[1] for r in some], [r[2] for r in some]])
    css = ""
    for family, weight, file in (("Barlow", 400, "barlow_regular"), ("Barlow", 500, "barlow_medium"), ("Barlow", 600, "barlow_semibold"),
                                 ("Barlow Condensed", 600, "barlow_condensed_semibold")):
        with open(os.path.join(FONTS, file + ".ttf"), "rb") as f:
            data = base64.b64encode(f.read()).decode()
        css += f'@font-face{{font-family:"{family}";font-weight:{weight};src:url(data:font/ttf;base64,{data})}}\n'
    with open(os.path.join(HERE, "page.html")) as f:
        page = f.read()
    with open(os.path.join(HERE, "car.js")) as f:
        car = f.read()
    with open(os.path.join(HERE, "live.js")) as f:
        live = f.read()
    for mark, value in (("/*CAR*/", car), ("/*LIVE*/", live), ("/*CLIPS*/", json.dumps(clips, separators=(",", ":"))), ("/*DRIVES*/", json.dumps(shown, separators=(",", ":"))), ("/*FONTS*/", css)):
        page = page.replace(mark, value)
    with open(os.path.join(HERE, "index.html"), "w") as f:
        f.write(page)
    print(f"index.html: {len(page) // 1024} KB")


if __name__ == "__main__":
    main()
