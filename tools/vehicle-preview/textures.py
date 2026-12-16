"""Paints the vehicle textures (assets/primordia/textures/entity/vehicle/*.png) as Minecraft-style pixel art.

Tinted materials (painted planks, hull strakes, trim, canvas, banner, crest) are drawn in light greys so the design's
paint multiplies over them; the rest carry their own colours. "Fit" textures (wheel, gear, crate, lantern, crest,
banner) are stretched once over a face; the others tile once per block, 16 pixels to the block like block textures.

Run: python3 tools/vehicle-preview/textures.py src/main/resources/assets/primordia/textures/entity/vehicle
"""
import math
import random
import sys

import numpy as np
from PIL import Image

OUT = sys.argv[1]


def img(w=16, h=16):
    return np.zeros((h, w, 4), np.uint8)


def put(a, x, y, c):
    if 0 <= y < a.shape[0] and 0 <= x < a.shape[1]:
        a[y, x] = (*c, 255) if len(c) == 3 else c


def grey(v):
    v = int(max(0, min(255, v)))
    return (v, v, v)


def shade(c, k):
    return tuple(int(max(0, min(255, ch * k))) for ch in c)


def save(a, name):
    Image.fromarray(a, 'RGBA').save(f'{OUT}/{name}.png')


def planks(rng, base, dark, light, grain, rows=4, seams=True):
    """Horizontal boards: a lit top edge, a shadowed bottom edge, streaky grain and staggered butt joints."""
    a = img()
    h = 16 // rows
    for r in range(rows):
        seam = (r * 7 + 3) % 16
        streak = [rng.uniform(-1, 1) for _ in range(16)]
        for y in range(r * h, r * h + h):
            line = rng.uniform(-1, 1)
            for x in range(16):
                k = 1 + 0.06 * line + 0.04 * streak[(x + y * 3) % 16] + rng.uniform(-0.025, 0.025)
                c = shade(base, k)
                if y == r * h:
                    c = light
                elif y == r * h + h - 1:
                    c = dark
                elif rng.random() < 0.08:
                    c = grain
                put(a, x, y, c)
        if seams:
            for y in range(r * h, r * h + h):
                put(a, seam, y, dark)
            put(a, (seam + 1) % 16, r * h + 1, shade(dark, 0.8))
            put(a, (seam - 1) % 16, r * h + h - 2, shade(dark, 0.8))
    return a


def main():
    rng = random.Random(7)

    # Painted planks: four boards, tinted by the paint.
    save(planks(rng, grey(214), grey(150), grey(240), grey(188)), 'paint')

    # Hull: clinker strakes, each lapping over the one below, with a row of clench nails along the lap.
    a = img()
    for r in range(4):
        for i in range(4):
            y = r * 4 + i
            for x in range(16):
                v = [238, 220, 204, 168][i] + rng.randint(-6, 6)
                put(a, x, y, grey(v))
        for x in range(1 + r % 2 * 2, 16, 4):
            put(a, x, r * 4 + 2, grey(130))
    save(a, 'hull')

    # Trim: a moulded rail, bright bead along the middle.
    a = img()
    prof = [176, 214, 238, 226, 206, 196, 220, 246, 246, 220, 196, 206, 226, 238, 214, 160]
    for y in range(16):
        for x in range(16):
            put(a, x, y, grey(prof[y] + rng.randint(-5, 5)))
    save(a, 'accent')

    # Natural oak and dark beams.
    save(planks(rng, (176, 138, 84), (112, 84, 46), (204, 166, 108), (150, 114, 66)), 'wood')
    a = img()
    lines = [rng.uniform(-1, 1) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            k = 1 + 0.14 * lines[y] + rng.uniform(-0.04, 0.04)
            put(a, x, y, shade((78, 52, 28), k))
    for (cx, cy) in [(5, 6), (12, 11)]:  # knots
        for dx in range(-1, 2):
            put(a, cx + dx, cy, (48, 30, 14))
        put(a, cx, cy - 1, (58, 38, 18))
        put(a, cx, cy + 1, (58, 38, 18))
    save(a, 'dark_wood')

    # Forged iron: hammered grey with darker pits and a highlight edge.
    a = img()
    for y in range(16):
        for x in range(16):
            v = 132 + rng.randint(-10, 10)
            if rng.random() < 0.07:
                v -= 30
            put(a, x, y, (v - 2, v, v + 6))
    for x in range(16):
        put(a, x, 0, (182, 186, 194))
        put(a, x, 15, (70, 72, 78))
    save(a, 'iron')

    # Plating: one riveted plate per block, bevelled.
    a = img()
    for y in range(16):
        for x in range(16):
            v = 146 + rng.randint(-6, 6) + (6 if (x + y) % 5 == 0 else 0)
            if x == 0 or y == 0:
                v = 196
            elif x == 15 or y == 15:
                v = 78
            elif x == 1 or y == 1:
                v = 170
            put(a, x, y, (v - 4, v - 1, v + 4))
    for (cx, cy) in [(3, 3), (12, 3), (3, 12), (12, 12), (8, 3), (8, 12)]:
        put(a, cx, cy, (220, 222, 228))
        put(a, cx + 1, cy + 1, (64, 66, 72))
        put(a, cx + 1, cy, (120, 122, 128))
        put(a, cx, cy + 1, (120, 122, 128))
    save(a, 'plate')

    # Diamond plating: dark steel set with cut diamonds.
    a = img()
    for y in range(16):
        for x in range(16):
            v = rng.randint(-5, 5)
            c = (58 + v, 84 + v, 92 + v)
            if x == 0 or y == 0:
                c = (110, 140, 150)
            elif x == 15 or y == 15:
                c = (34, 48, 54)
            put(a, x, y, c)
    for (cx, cy) in [(4, 4), (11, 4), (4, 11), (11, 11), (8, 8) if False else (7, 8)]:
        for dy in range(-2, 3):
            for dx in range(-2 + abs(dy), 3 - abs(dy)):
                c = (90, 222, 214) if dx + dy < 0 else (40, 170, 170)
                if dx == -1 + abs(dy) and dy <= 0:
                    c = (214, 255, 250)
                put(a, cx + dx, cy + dy, c)
    save(a, 'diamond')

    # Copper and brass fittings: warm metal with a little verdigris.
    a = img()
    for y in range(16):
        for x in range(16):
            v = rng.uniform(-0.08, 0.08) + (0.12 if y % 8 == 1 else 0) - (0.18 if y % 8 == 7 else 0)
            c = shade((200, 122, 72), 1 + v)
            if rng.random() < 0.04:
                c = (96, 160, 132)
            put(a, x, y, c)
    save(a, 'copper')

    # Redstone core: dark casing with glowing veins.
    a = img()
    for y in range(16):
        for x in range(16):
            put(a, x, y, (60 + rng.randint(-6, 6), 18, 14))
    for _ in range(5):
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(9):
            put(a, x, y, (235, 40, 24) if rng.random() < 0.6 else (255, 120, 80))
            x = (x + rng.choice((-1, 0, 1))) % 16
            y = (y + rng.choice((-1, 0, 1))) % 16
    save(a, 'redstone')

    # Canvas: woven cloth in vertical panels sewn with a running stitch. Tinted by the accent.
    a = img()
    for y in range(16):
        for x in range(16):
            v = 228 + (5 if (x + y) % 2 else -5) + rng.randint(-4, 4)
            if x % 8 == 0:
                v = 186
            elif x % 8 == 1:
                v = 244
            put(a, x, y, grey(v))
        if y % 3 == 0:
            put(a, 15, y, grey(160))
            put(a, 7, y, grey(160))
    save(a, 'cloth')

    # Sacking for loose cargo.
    a = img()
    for y in range(16):
        for x in range(16):
            v = (1.0 if (x // 2 + y // 2) % 2 else 0.9) + rng.uniform(-0.05, 0.05)
            put(a, x, y, shade((176, 146, 98), v))
    save(a, 'sack')

    # Rope: a three-strand twist.
    a = img()
    for y in range(16):
        for x in range(16):
            band = (x + y) % 6
            put(a, x, y, [(214, 186, 132), (198, 168, 114), (176, 146, 96), (150, 120, 76), (196, 166, 112), (222, 196, 142)][band])
    save(a, 'rope')

    # Sling stones.
    a = img()
    for y in range(16):
        for x in range(16):
            v = 118 + rng.randint(-14, 14)
            if (x * 7 + y * 3) % 11 == 0:
                v -= 28
            put(a, x, y, grey(v))
    save(a, 'stone')

    # Crate: framed boards with an X brace and nailed corners (fit to each face).
    a = img()
    for y in range(16):
        for x in range(16):
            k = 0.88 + 0.08 * ((y // 4) % 2) + rng.uniform(-0.04, 0.04)
            c = shade((184, 146, 92), k)
            if y % 4 == 3:
                c = (124, 94, 54)
            put(a, x, y, c)
    for i in range(16):
        for t in (0, 1):
            j = min(15, i + t)
            put(a, i, j, (140, 106, 60))
            put(a, i, 15 - j, (140, 106, 60))
    for i in range(16):
        for c, (x, y) in (((112, 82, 44), (i, 0)), ((112, 82, 44), (i, 15)), ((112, 82, 44), (0, i)), ((112, 82, 44), (15, i))):
            put(a, x, y, c)
        put(a, i, 1, (150, 116, 68))
        put(a, 1, i, (150, 116, 68))
        put(a, i, 14, (96, 70, 36))
        put(a, 14, i, (96, 70, 36))
    for (x, y) in [(1, 1), (14, 1), (1, 14), (14, 14)]:
        put(a, x, y, (88, 90, 96))
    save(a, 'crate')

    # Crest: a heater shield with a chevron and a star, transparent around it. Tinted the paint's opposite.
    a = img()
    for y in range(16):
        for x in range(16):
            u = (x - 7.5) / 7.0
            if y < 9:
                inside = abs(u) <= 1.0
            else:
                inside = abs(u) <= 1.0 - ((y - 9) / 7.0) ** 1.6
            if not inside or y > 15:
                continue
            edge = abs(u) > 0.78 or y == 0 or (y >= 9 and abs(u) > 1.0 - ((y - 9) / 7.0) ** 1.6 - 0.25)
            put(a, x, y, grey(120 if edge else 250))
    for x in range(2, 14):  # chevron
        y = 11 - abs(x - 7.5) * 0.8
        put(a, x, int(y), grey(150))
        put(a, x, int(y) + 1, grey(170))
    for (dx, dy) in [(0, -2), (0, -1), (0, 0), (0, 1), (-1, 0), (1, 0), (-2, 0), (2, 0), (-1, -1), (1, -1), (-1, 1), (1, 1)]:
        put(a, 7 + dx, 4 + dy, grey(190) if (dx, dy) != (0, 0) else grey(255))
        put(a, 8 + dx, 4 + dy, grey(190) if (dx, dy) != (0, 0) else grey(255))
    save(a, 'crest')

    # Banner: a hemmed cloth with a swallowtail, fit to its face. Tinted the paint.
    a = img(16, 32)
    for y in range(32):
        for x in range(16):
            cut = y > 26 and abs(x - 7.5) < (y - 26) * 1.3
            if cut:
                continue
            v = 232 + (4 if (x + y) % 2 else -4) + rng.randint(-3, 3)
            if x in (0, 15) or y == 0 or (y > 26 and abs(abs(x - 7.5) - (y - 26) * 1.3) < 1.2):
                v = 170
            elif x in (1, 14) or y in (1, 2):
                v = 200 if y > 2 else 150
            put(a, x, y, grey(v))
    save(a, 'banner')

    # Wheel: iron tyre, oak felloes, eight spokes and an iron-capped hub; transparent between (fit, 32 px).
    a = img(32, 32)
    for y in range(32):
        for x in range(32):
            dx, dy = x - 15.5, y - 15.5
            r = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            if r > 15.6:
                continue
            if r > 14.0:
                c = (168, 170, 176) if dy < 0 else (92, 94, 100)
            elif r > 11.2:
                c = shade((156, 116, 66), 1.08 if dy < -dx else 0.86)
                if abs(((ang / (2 * math.pi) * 8) % 1) - 0.5) < 0.04:
                    c = (98, 70, 36)
            elif r > 4.2:
                spoke = min(abs(((ang + math.pi / 8) % (math.pi / 4)) - math.pi / 8) * r, 9)
                if spoke > 1.15:
                    continue
                c = (176, 136, 82) if spoke < 0.5 else (130, 96, 52)
            elif r > 2.2:
                c = (96, 64, 32)
            else:
                c = (190, 192, 198) if dx + dy < 0 else (110, 112, 118)
            put(a, x, y, c)
    for i in range(8):  # tyre bolts
        t = i * math.pi / 4 + math.pi / 8
        put(a, int(15.5 + 14.8 * math.cos(t)), int(15.5 + 14.8 * math.sin(t)), (60, 62, 66))
    save(a, 'wheel')

    # Gear: brass, ten teeth, four spokes (fit, 32 px).
    a = img(32, 32)
    for y in range(32):
        for x in range(32):
            dx, dy = x - 15.5, y - 15.5
            r = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            tooth = math.cos(ang * 10) > 0.1
            if r > (15.6 if tooth else 12.8):
                continue
            lit = 1.12 if dx + dy < 0 else 0.84
            if r > 9.5:
                c = shade((214, 156, 64), lit)
            elif r > 4:
                spoke = min(abs(((ang + math.pi / 4) % (math.pi / 2)) - math.pi / 4) * r, 9)
                if spoke > 1.6:
                    continue
                c = shade((190, 132, 52), lit)
            else:
                c = (232, 186, 96) if r < 1.6 else (120, 80, 30)
            put(a, x, y, c)
    save(a, 'gear')

    # Shield: round, boards painted in the body colour, an iron rim and a boss (fit, cut out round, 16 px).
    a = img()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy)
            if r > 7.8:
                continue
            if r > 6.6:
                c = grey(110 if dy > 0 else 150)
            elif r < 1.8:
                c = grey(170)
            else:
                c = grey(236 if (x // 4) % 2 else 212)
                if x % 4 == 0:
                    c = grey(176)
            put(a, x, y, c)
    save(a, 'shield')

    # Gold: polished, for the bell.
    a = img()
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.18 * math.sin((x + y) * 0.6) + rng.uniform(-0.04, 0.04)
            put(a, x, y, shade((236, 186, 60), k))
    save(a, 'gold')

    # Lantern: iron frame round warm glass (fit; drawn full bright).
    a = img()
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15) or x in (7, 8):
                c = (52, 54, 60)
            elif y in (1, 14):
                c = (90, 92, 98)
            else:
                d = math.hypot(x - 7.5, y - 8) / 8
                c = (255, int(236 - 70 * d), int(150 - 110 * d))
            put(a, x, y, c)
    save(a, 'lantern')


if __name__ == '__main__':
    main()
