"""The crownback's body. (The home planet's own bodies are drawn finer now: fine.py and the fine_bodies files.)

Usage: python3 tools/art/redesign/alien.py   (from the repository root; it runs this too)
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import BASE, ACCENT, DETAIL  # noqa: E402
from sculpt import Kit, material, over, mirror, ramp, hash2, scale_rows, fur_stroke, GUM, DARK  # noqa: E402
from alien_bodies import PL, furry, tendril  # noqa: E402

D, A, B = DETAIL, ACCENT, BASE


def under(c):
    """The pale underside every animal has: the belly, and the lower part of its flanks."""
    return c.tag == "skin" and c.group in ("chest", "hips", "neck", "tail1") and (c.n[1] < -0.5 or c.ly < -c.size[1] * 0.28)


def lip(m, ch=A, tone=0.5):
    """A lower jaw: gums on top, inside the rim."""
    def f(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 1)
        return (c.tone + tone, ch)
    return f


def tail(k, sizes, tags=("skin", "skin", "skin"), y=4, z0=10):
    """Three tail groups from the body out, each (across, tall, long)."""
    z = z0
    out = []
    for name, (w, h, d), tag in zip(("tail1", "tail2", "tail3"), sizes, tags):
        g = k.group(name, (0, y, z + d / 2))
        k.box(g, (-w / 2, -h / 2, -d / 2), (w, h, d), tag)
        z += d
        out.append(g)
    return out


def ears(k, g, at, size, tilt=20, name=""):
    """Two ears that flick: (x, y, z) of the right one's root, (across, tall)."""
    x, y, z = at
    w, h = size
    for s in (1, -1):
        e = k.bone(("ear_r" if s > 0 else "ear_l") + name, g, pivot=(s * x, y, z), rot=(0, 0, -s * tilt))
        k.box(e, (s * x - w / 2, y, z - 0.5), (w, h, 1),
              mat=over(k.material, lambda c: (1.5, A) if c.n[2] < -0.5 and 0 < c.fy and 0 < c.fx < c.fw - 1 else None))


BODY = ("chest", "hips", "neck", "tail1", "tail2", "tail3", "head")


def hide(kind, rows=3, belly_at=0.2, skin="scales"):
    """A hide painted the way the best-loved creature mods paint theirs: three zones with hard, wavy edges (a pale
    underside, the flank, and bold markings that hang down from the back), rows of scales over all of it, and every
    face lit from above: its top row a touch lighter and its bottom row darker, so each box reads as a rounded mass."""
    def belly(c):
        if c.tag != "skin" or c.group not in BODY:
            return False
        return c.n[1] < -0.5 or (abs(c.n[1]) < 0.5 and c.ly < -c.size[1] * belly_at + math.sin(c.z * 0.8) * 1.2)

    def marks(c):
        if c.tag != "skin" or c.group not in BODY or c.n[1] < -0.5:
            return False
        z = int(math.floor(c.z))
        top = c.n[1] > 0.5
        if kind == "stripes":                                           # stripes of uneven length down the flanks
            reach = 3 + (z // 5 * 7) % 4 * 1.5
            return z % 5 < 2 and (top or c.ly > c.size[1] * 0.5 - reach)
        if kind == "saddle":                                            # a dark back with a ragged lower edge
            return top or c.ly > c.size[1] * 0.2 + math.sin(c.z * 1.3) * 1.5
        if kind == "spots":                                             # dark rosettes over the back and sides
            a, b = z // 3, int(math.floor(c.x if top else c.y)) // 3
            return hash2(a, b, 11) < 0.38 and z % 3 != 2 and int(math.floor(c.x if top else c.y)) % 3 != 2 and (top or c.ly > -c.size[1] * 0.2)
        if kind == "patches":                                           # big blocks of colour with pale seams between
            v = int(math.floor(c.x if top else c.y))
            return z % 5 != 0 and v % 4 != 0 and hash2(z // 5, v // 4, 13) < 0.8 and (top or c.ly > -c.size[1] * 0.3)
        if kind == "rings":                                             # ringed spots high on the sides
            a, b = z // 4, int(math.floor(c.x if top else c.y)) // 4
            u, v = z % 4, int(math.floor(c.x if top else c.y)) % 4
            return hash2(a, b, 5) < 0.45 and (top or c.ly > -1) and (u in (0, 2) or v in (0, 2)) and u < 3 and v < 3 and not (u == 1 and v == 1)
        return False

    def tex(c, ch):
        if skin == "fur":                                               # short strokes of hair, never rows
            t = fur_stroke(c) if c.tag in ("skin", "belly", "mark") else 0
        elif skin == "feather":                                         # small overlapping tips, like roof tiles
            t = scale_rows(c, 2) * 0.5 if c.tag == "skin" and hash2(math.floor(c.z) // 2, math.floor(c.y) // 2, 21) < 0.6 else 0
        elif skin == "smooth":
            t = 0
        else:
            t = scale_rows(c, rows) * 0.5 if c.tag == "skin" else 0
        if c.tag in ("skin", "belly", "mark") and abs(c.n[1]) < 0.5 and c.fh > 2:
            t += 0.5 if c.fy == c.fh - 1 else (-0.5 if c.fy == 0 else 0)
        return t

    return material(belly, marks, tex)


def bean(k, g, at, size, tag="skin", ends=True):
    """A rounded mass, the bean every Spore creature starts from: a box with a smaller cap on each side of it, so no
    part of the body shows a square corner. ends=False leaves the front and back flat, to butt against the next."""
    (x, y, z), (w, h, d) = at, size
    k.box(g, at, size, tag)
    k.box(g, (x + 1, y + h, z + 1), (w - 2, 1, d - 2), tag)
    k.box(g, (x + 1, y - 1, z + 1), (w - 2, 1, d - 2), "belly" if tag == "skin" else tag)
    mirror(k, g, (x + w, y + 1, z + 1), (1, h - 2, d - 2), tag) if abs(x + w / 2) < 0.01 else None
    if ends:
        k.box(g, (x + 1, y + 1, z - 1), (w - 2, h - 2, 1), tag)
        k.box(g, (x + 1, y + 1, z + d), (w - 2, h - 2, 1), tag)


def sail(heights, tall, lit=True):
    """Rows for a sail: a bone ray every fourth pixel with a banded web between the rays. lit tips it with light."""
    tip = "g" if lit else "l"
    rows = []
    for r in range(tall):
        up = tall - r
        row = ""
        for i, h in enumerate(heights):
            ray = i % 4 == 0
            if up > h + (1 if ray else 0):
                row += "."
            elif ray:
                row += tip if up >= h else "j"
            elif up == h:
                row += tip if h > 6 and i % 4 == 2 else "d"
            else:
                row += "a" if (up + i // 4) % 5 == 0 else ("l" if up > h * 0.6 else "m")
        rows.append(row)
    return rows


# ================================================================================================ grazer
# A deer or a cow: a deep barrel, a sloping neck, a long face with a dark muzzle, and a stripe down its back.

# ================================================================================================ tank
# A tortoise or an ankylosaur: a wide low shell of plates over stout sides, a small beaked head and a stub of a tail.

# ================================================================================================ stalker
# A big cat: narrow hips, a deep chest, a long tail with a dark tip, a short broad muzzle and stripes over its back.

# ================================================================================================ crawler
# A lizard: long and low, a wedge of a head, a row of small spines down its back and a thick banded tail.

# ================================================================================================ runner
# A ground bird: a plump body tipped up on its legs, a short neck, a strong beak and a fan of tail feathers.

# ================================================================================================ swimmer
# An otter or an eel: one smooth line from a flat whiskered head to a tapering tail, with a low fin along its back.

# ================================================================================================ hopper
# A frog: a round blob that is mostly mouth, two eyes standing up on top of it, and a pale throat that swells.

# ================================================================================================ critter
# A mouse: a small oval body, a pointed nose, ears as big as its head and a long bare tail.

# ================================================================================================ longneck
# A sauropod: a barrel on four legs, a neck that carries a small blunt head far above it, and a tail like a whip.

# ================================================================================================ brute
# A bison: a mountain of a shoulder under a shaggy mane, a small rump, and a broad head carried low with two horns.

# ================================================================================================ skitter
# A spider: a great round abdomen with a mark on it, a small plated body in front and a face of fangs.

# ================================================================================================ strider
# A deer: a light body carried high, a slender upright neck, a narrow face, big ears and a white scut of a tail.

# ================================================================================================ more bodies
# A second body for each plan, so the home planet is not all reptiles: furred mammals, a primate that walks upright,
# a bird, an amphibian and two insects. Each sits on the same plan as the first and wears the same real parts.

def skull(k, at, size=(7, 6, 6), eye=None, top=False, ahead=False):
    """The head every home body ends in: a rounded skull, the place its mouth part goes, and its eyes (one place a side:
    `ahead` turns them to look forward)."""
    g = k.group("head", at)
    w, h, d = size
    bean(k, g, (-w / 2, -h / 2, -d / 2), size)
    k.eye((0, -h / 2, -d / 2), name="at_mouth")
    if top:
        k.eye((w / 2 - 1.5, h / 2 + 1.05, -1), rot=(-90, 0, 0))
    else:
        k.eye(eye or (w / 2 + 1.05, 0.5, -0.5), rot=None if ahead else (0, -90, 0))
    return g


# ================================================================================================ crownback
# A new creature, drawn whole: a tall grazer of another world that carries a lit sail down its back like a crown,
# four eyes on a long drooping face, swept horns with burning tips, a frilled throat and a lantern fan for a tail.

def kit_crownback():
    m = hide("saddle", rows=4, belly_at=0.15)

    def lamps(c):                                                        # a row of lit rings down each flank
        if c.tag == "skin" and abs(c.n[0]) > 0.5 and c.group in ("chest", "hips", "neck"):
            u, v = int(math.floor(c.z)) % 5, c.fy - c.fh // 2
            if u == 2 and v == 0:
                return ("glow", 0.5, D, 240)
            if u in (1, 2, 3) and v in (-1, 0, 1):
                return (3.5, B)
        return None

    m = over(m, lamps)
    k = Kit("crownback", m)
    g = k.group("tail3", (0, 16, 26))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 8))
    k.plane(g, (0, -6, 1), (0, 13, 11), ["....aaa....", "...aacaa...", "..aacgcaa..", ".aacgggcaa.", "aacgg.ggcaa", "hhhhg.ghhhh", "aacgg.ggcaa", ".aacgggcaa.", "..aacgcaa..", "...aacaa...", "....aaa...."][1:] + ["....aaa....", "....aa....."], PL)   # a lantern fan
    g = k.group("tail2", (0, 17, 21))
    k.box(g, (-1, -1, -2.5), (2, 2, 5))
    g = k.group("tail1", (0, 18, 16))
    k.box(g, (-1.5, -1.5, -2.5), (3, 3, 5))
    k.plane(g, (0, 1.5, -2.5), (0, 4, 5), sail([3, 2, 2, 2, 1], 4), PL)
    g = k.group("hips", (0, 18, 8))
    bean(k, g, (-4, -4, -6), (8, 8, 12))
    mirror(k, g, (5, -4, -1), (1, 6, 6))                                 # haunches
    k.plane(g, (0, 5, -6.5), (0, 12, 13), sail([11, 11, 10, 10, 9, 8, 8, 7, 6, 5, 5, 4, 3], 12), PL)
    g = k.group("chest", (0, 21, -3))
    bean(k, g, (-4, -4.5, -6), (8, 9, 12))
    mirror(k, g, (5, -3, -5), (1, 6, 6))                                 # shoulders
    k.plane(g, (0, 5.5, -6.5), (0, 14, 13), sail([5, 7, 8, 10, 11, 12, 12, 13, 13, 13, 12, 12, 11], 14), PL)   # the crown: a sail that peaks over the shoulders
    g = k.group("neck", (0, 31, -9))
    k.box(g, (-1.5, -2, -5), (3, 4, 14))
    k.plane(g, (0, 2, -4), (0, 3, 12), sail([2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2], 3), PL)
    fr = k.bone("whip0throat", g, pivot=(0, -2, 2))
    k.plane(fr, (0, -7, -4), (0, 5, 12), ["aacaaacaaaca", "aaaaaaaaaaaa", ".acaaacaaac.", "..aaaaaaaa..", "...gg.gg.g.."], PL)   # a throat frill with a lit hem
    g = k.group("head", (0, 38, -12))
    bean(k, g, (-2.5, -2, -3), (5, 5, 6))                                # a round skull
    k.box(g, (-1.5, -3, -9), (3, 4, 5))                                  # a long face that droops
    k.box(g, (-2, -4, -10.5), (4, 2, 3), "mark")                         # to a soft cropping lip
    jaw = k.bone("jaw", g, pivot=(0, -2, 0))
    k.box(jaw, (-1, -4, -8), (2, 1, 7), "belly", mat=lip(m))
    k.eye((3.55, 1, 0), rot=(0, -90, 0))
    k.eye((1.55, -0.5, -6.5), rot=(0, -90, 0), name="at_eye2")           # four eyes: a second pair down the face
    for s in (1, -1):
        side = "r" if s > 0 else "l"
        h0 = k.bone(f"horn0{side}", g, pivot=(s * 1.5, 3, 1), rot=(-55, 0, -s * 16))   # horns swept back in two sweeps
        k.box(h0, (s * 1.5 - 0.5, 3, 0.5), (1, 6, 1), "horn")
        h1 = k.bone(f"horn1{side}", h0, pivot=(s * 1.5, 9, 1), rot=(35, 0, -s * 10))
        k.box(h1, (s * 1.5 - 0.5, 9, 0.5), (1, 4, 1), "horn")
        k.box(h1, (s * 1.5 - 1, 13, 0), (2, 2, 2), "glow")
        e = k.bone(f"ear_{side}", g, pivot=(s * 3.5, 0, 2), rot=(0, s * 40, 0))        # cheek frills that flick
        k.plane(e, (s * 3.5, -5, 2), (0, 9, 7), ["a......", "aaa....", "acaag..", "aaaaaag", "hhhhhhg", "aaaaaag", "acaag..", "aaa....", "a......"], PL)
        tendril(k, g, side, (s * 1.5, -4, -9), (3, 3, 1), ("mark", "mark", "glow"), rot=(0, 0, s * 15))   # lit barbels at its lip
    k.finish(glow=True)


KITS = [kit_crownback]
