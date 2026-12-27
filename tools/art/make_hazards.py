"""Draws what a planet's hazards take from your body, for client/HazardHud.java:

- icon_hazard_<id>, _going, _spent (9x9): the row over the food bar. Breath for no air, water for heat, inner fire for
  cold, shell for pressure, sight for the dark: whole, failing and gone.
- textures/misc/hazard_<id>.png (128x72): what closes in from the edge of the screen, in big pixels, stretched over it.

Usage: python3 tools/art/make_hazards.py   (from the repository root)
"""
import math
import os
import random

from PIL import Image

import make_ui
from make_ui import art9

EDGES = os.path.join(make_ui.OUT, "..", "..", "..", "misc")
W, H = 128, 72

# Each hazard's ramp, light to dark, and the hollow a spent one leaves.
AIR = ["FFFFFF", "BFE6F5", "7DBEDC", "4A86AC"]
WATER = ["D8F6FF", "5CC3EE", "2F8FCB", "1F5F96"]
FIRE = ["FFF1A8", "FFB347", "EE6B2D", "B23A1E"]
SHELL = ["CFE0FF", "86A6E6", "5673BE", "384C88"]
SIGHT = ["F4FFC4", "BDE66A", "7FB03C", "4C7426"]
HOLLOW = {"h": "1A262C", "g": "34474F"}


def icons():
    art9("hazard_no_air", ["..ooooo..", ".o22222o.", "o2112222o", "o2122223o", "o2222223o", "o2222233o", "o2222313o", ".o33333o.", "..ooooo.."], AIR)
    art9("hazard_no_air_going", ["..oo.oo..", ".o2o.o2o.", "o21o..o3o", "oo.....oo", ".........", "oo.....oo", "o2o..o13o", ".o3o.o3o.", "..oo.oo.."], AIR)
    art9("hazard_no_air_spent", [".........", "...ggg...", "..ghhhg..", ".ghhhhhg.", ".ghhhhhg.", ".ghhhhhg.", "..ghhhg..", "...ggg...", "........."], AIR, HOLLOW)

    art9("hazard_heat", ["....o....", "...o2o...", "...o2o...", "..o122o..", ".o11223o.", ".o12223o.", ".o22233o.", "..o333o..", "...ooo..."], WATER)
    art9("hazard_heat_going", ["....o....", "...oho...", "...oho...", "..ohhho..", ".ohhhhho.", ".o11h22o.", ".o22233o.", "..o333o..", "...ooo..."], WATER, HOLLOW)
    art9("hazard_heat_spent", ["....o....", "...oco...", "...oco...", "..occko..", ".ockcdco.", ".occkkdo.", ".odckcdo.", "..okddo..", "...ooo..."], WATER, {"c": "8A5A3C", "d": "6A412B", "k": "2A1712"})

    art9("hazard_cold", ["....o....", "...o3o...", "..o32o.o.", ".o332oo3o", ".o32223o.", "o3221223o", "o3211123o", ".o31113o.", "..ooooo.."], FIRE)
    art9("hazard_cold_going", [".........", ".........", "....o....", "...o3o...", "...o33o..", "..o3223o.", ".oi212io.", ".oii1iio.", "..ooooo.."], FIRE, {"i": "9FD6EE"})
    art9("hazard_cold_spent", ["....o....", "...oio...", "..oijo.o.", ".ojijooio", ".oiijjko.", "ojijjjjko", "oijjjjkko", ".ojjkkko.", "..ooooo.."], FIRE, {"i": "E6F8FF", "j": "7FB4D2", "k": "4F7F9F"})

    art9("hazard_pressure", [".ooooooo.", "o1121112o", "o1222223o", "o2222223o", "o2222233o", ".o22223o.", ".o32233o.", "..o333o..", "...ooo..."], SHELL)
    art9("hazard_pressure_going", [".ooooooo.", "o11o1112o", "o12oo223o", "o222o223o", "o22o2o33o", ".o2o223o.", ".o32o33o.", "..o3o3o..", "...ooo..."], SHELL)
    art9("hazard_pressure_spent", [".oo...oo.", "ogho.ohgo", "oghho.oho", "ohho.ohho", "oho.ohhho", ".oho.oho.", ".ohho.oo.", "..oho.o..", "...o....."], SHELL, HOLLOW)

    art9("hazard_dark", [".........", "..ooooo..", ".o21112o.", "o21kkk12o", "o21kwk12o", "o32kkk23o", ".o32223o.", "..ooooo..", "........."], SIGHT)
    art9("hazard_dark_going", [".........", ".........", "..ooooo..", ".o33333o.", "o43kkk34o", "o32kwk23o", ".o32223o.", "..ooooo..", "........."], SIGHT)
    art9("hazard_dark_spent", [".........", ".........", ".........", ".........", "o.......o", ".og.g.go.", "..ooooo..", ".g..g..g.", "........."], SIGHT, HOLLOW)


# ---- the edges --------------------------------------------------------------------------------------------------------

def noise(seed, cell):
    """Smooth value noise over the picture, 0 to 1."""
    r = random.Random(seed)
    gw, gh = W // cell + 3, H // cell + 3
    v = [[r.random() for _ in range(gw)] for _ in range(gh)]

    def at(x, y):
        fx, fy = x / cell, y / cell
        i, j = int(fx), int(fy)
        a, b = fx - i, fy - j
        a, b = a * a * (3 - 2 * a), b * b * (3 - 2 * b)
        return (v[j][i] * (1 - a) + v[j][i + 1] * a) * (1 - b) + (v[j + 1][i] * (1 - a) + v[j + 1][i + 1] * a) * b
    return at


def rim(x, y):
    """How near the edge a pixel is: 0 in the middle, 1 on the edge, a little more in the corners."""
    u, v = abs((x + .5) / W * 2 - 1), abs((y + .5) / H * 2 - 1)
    return (u ** 4 + v ** 4) ** .25


def edge(name, paint):
    img = Image.new("RGBA", (W, H))
    img.putdata([paint(x, y) for y in range(H) for x in range(W)])
    os.makedirs(EDGES, exist_ok=True)
    img.save(os.path.join(EDGES, "hazard_" + name + ".png"))
    return img


def step(v, levels=6):
    """Alpha in flat steps, so the edge reads as pixel art and not as a blur."""
    return round(max(0, min(1, v)) * levels) / levels


def ramp(t, colours):
    return make_ui.hexc(colours[max(0, min(len(colours) - 1, int(t * len(colours))))])[:3]


def edges():
    n, fine = noise(3, 14), noise(5, 5)
    # No air: the sight narrows to a tunnel, cold and blue-black.
    edge("no_air", lambda x, y: (10, 16, 34, int(235 * step((rim(x, y) - .52) / .5 + (n(x, y) - .5) * .12, 9))))

    # Heat: a glow, hottest at the ground, with tongues of hot air licking up from it.
    lick = noise(8, 7)

    def heat(x, y):
        low = y / H
        d = (rim(x, y) - .8 + low * .16) / .36 + (n(x, y) - .5) * .3 + (lick(x, 20) - .5) * .7 * max(0, low - .5) * 2
        d = step(d, 6)
        return (*ramp(d, ["D8421C", "EE5A22", "FF7A2A", "FFA23E", "FFC860"]), int(50 + 135 * d)) if d > 0 else (0, 0, 0, 0)
    edge("heat", heat)

    # Cold: ice grown in from the edge, as six-armed needles.
    ice = [[0.0] * W for _ in range(H)]
    r = random.Random(11)

    def needle(x, y, a, length, strength):
        for i in range(int(length)):
            px, py = int(x + math.cos(a) * i), int(y + math.sin(a) * i)
            if 0 <= px < W and 0 <= py < H:
                ice[py][px] = max(ice[py][px], strength * (1 - i / length * .6))
            if length > 6 and i % 4 == 3:
                for s in (-1, 1):
                    needle(px, py, a + s * math.pi / 3, (length - i) * .45, strength * .8)
    for i in range(92):
        t = r.random() * 2 * (W + H)
        if t < W: x, y, a = t, 0, math.pi / 2
        elif t < W + H: x, y, a = W - 1, t - W, math.pi
        elif t < 2 * W + H: x, y, a = t - W - H, H - 1, -math.pi / 2
        else: x, y, a = 0, t - 2 * W - H, 0
        needle(x, y, a + r.uniform(-.6, .6), r.uniform(7, 19), r.uniform(.6, 1))

    def cold(x, y):
        d = (rim(x, y) - .78) / .3 + (fine(x, y) - .5) * .35
        v = max(step(d, 5) * .75, ice[y][x] * min(1, max(0, (rim(x, y) - .45) * 3)))
        return (*(make_ui.hexc("F4FCFF") if ice[y][x] > .5 else make_ui.hexc("BFE4F4"))[:3], int(225 * v))
    edge("cold", cold)

    # Pressure: the deep leaning in, in heavy bands, with the cracks it makes running ahead of them.
    cracked = set()
    r = random.Random(4)

    def crack(x, y, a, length):
        while length > 0:
            cracked.add((round(x), round(y)))
            x, y, length = x + math.cos(a), y + math.sin(a), length - 1
            if r.random() < .22: a += r.choice((-1, 1)) * r.uniform(.5, 1.1)
            if r.random() < .06: crack(x, y, a + r.choice((-1, 1)) * .9, length * .6)
    for (x, y) in ((0, 9), (0, 58), (W - 1, 16), (W - 1, 50), (30, 0), (92, 0), (44, H - 1), (104, H - 1)):
        crack(x, y, math.atan2(H / 2 - y, W / 2 - x) + r.uniform(-.3, .3), r.uniform(18, 28))

    def pressure(x, y):
        d = step((rim(x, y) - .62) / .4, 4)
        if (x, y) in cracked: return (150, 186, 250, 210)
        if (x - 1, y - 1) in cracked: return (8, 16, 46, 220)
        return (14, 28, 78, int(215 * d))
    edge("pressure", pressure)

    # Glare: not a planet's hazard but the open sky on eyes born underground (core/dwell/Elements). Pale, hottest from above.
    edge("glare", lambda x, y: (255, 250, 222, int(225 * step((rim(x, y) - .5 + (1 - y / H) * .16) / .5 + (n(x, y) - .5) * .3, 8))))

    # Dark: shapeless, reaching further in than the rest.
    edge("dark", lambda x, y: (4, 6, 5, int(240 * step((rim(x, y) - .42) / .5 + (n(x, y) - .5) * .5 + (fine(x, y) - .5) * .2, 8))))


def run():
    icons()
    edges()


if __name__ == "__main__":
    run()
