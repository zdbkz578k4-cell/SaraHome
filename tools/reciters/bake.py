#!/usr/bin/env python3
"""Bakes the reciters' pencil drawings for the home's dial (5.7.0-car, DialFace.setDrawing).

    python3 -I tools/reciters/bake.py <folder of pencil.py's drawings> app/src/main/res/drawable-nodpi

Each drawing (its strokes in the alpha channel) is laid on black at its place in the dial, in silver, and thins out
downwards where the station's name and the light wave are. The app lays the picture on the dial's face with SCREEN, so
black adds nothing. The photographs they were drawn from, and their licences: RECITERS_LICENSE.txt.
"""
import sys

import numpy as np
from PIL import Image

R = 232                 # the dial's radius in the home's units (CarDeck.R)
SCALE = 1.5             # pixels for one unit
TINT = (0xDD, 0xE3, 0xEA)
STRENGTH = 0.9
# Each drawing's size and its top, in units, from the face's top left corner (pencil.py makes them square).
FIT = {
    "maher": (278, 1),
    "afasy": (272, 6),
    "sudais": (408, -37),
    "shuraim": (349, -40),
    "dosari": (315, -10),
    "qatami": (300, 2),
    "ghamdi": (282, 6),
    "basit": (353, 6),
    "minshawi": (340, 2),
    "husary": (269, 6),
    "ajmi": (287, 8),
}
FADE = 8                # how far under the middle a drawing starts to thin out


def ramp(x, stops):
    return np.interp(x, [p for p, _ in stops], [v for _, v in stops])


def bake(path, size, top):
    n = round(2 * R * SCALE)
    y, x = (np.mgrid[0:n, 0:n] + 0.5) / SCALE       # units from the face's top left corner
    left = R - size / 2
    px = round(size * SCALE)
    drawing = Image.open(path).convert("RGBA").getchannel("A").resize((px, px), Image.LANCZOS)
    page = Image.new("L", (n, n), 0)
    page.paste(drawing, (round(left * SCALE), round(top * SCALE)))
    ink = np.asarray(page, dtype=np.float64) / 255 * STRENGTH
    ty, tx = (y - top) / size, (x - left) / size
    mid = (R + FADE - top) / size
    end = min(0.97, (R + 120 - top) / size)
    ink *= ramp(ty, [(0, 1), (min(0.98, mid), 1), (min(0.99, mid + 0.14), 0.3), (max(min(1, end), min(0.99, mid + 0.15)), 0)])
    ink *= ramp(tx, [(0, 0), (0.13, 1), (0.87, 1), (1, 0)])
    # The dark under the wave, whose window starts 22 units under the middle.
    ink *= 1 - ramp(y, [(R + 42, 0), (R + 109.5, 0.55), (R + 192, 0.7)])
    ink *= np.clip((R - 14 - np.hypot(x - R, y - R)) * SCALE + 0.5, 0, 1)
    return Image.fromarray(np.round(ink[..., None] * np.array(TINT)).astype(np.uint8), "RGB")


def main():
    folder, out = sys.argv[1:3]
    for name, (size, top) in FIT.items():
        bake(f"{folder}/{name}_light.png", size, top).save(f"{out}/reciter_{name}.webp", quality=82, method=6)


if __name__ == "__main__":
    main()
