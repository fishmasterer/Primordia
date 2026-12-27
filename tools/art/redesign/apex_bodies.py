"""The sculpted bodies of the apexes: one purpose-made animal each, with its own head, eyes and limbs.

Usage: python3 tools/art/redesign/apex_bodies.py   (from the repository root)

They are drawn finer than other bodies (about 1.4 times as many pixels to a block, and worn at that much smaller a
size), because an apex is drawn at twice the size of other creatures and is looked at for a whole fight. Each has one
idea that reads as a black shape, at most three colours, and eyes nothing else has. See sculpt.py for how it is painted.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from kit import BASE, ACCENT, DETAIL  # noqa: E402
from sculpt import (Kit, material, over, mirror, ramp, hash2, fur_stroke, leg, leg_done, arm, arm_done,  # noqa: E402
                    limb_material, BONE, GUM, DARK)

D, A, B = DETAIL, ACCENT, BASE
NIGHT = ((0x4A, 0x52, 0x68), (0x38, 0x3F, 0x54), (0x2A, 0x2F, 0x42), (0x1E, 0x22, 0x32), (0x13, 0x16, 0x22))
ICE = ((0xF4, 0xFD, 0xFF), (0xCF, 0xEE, 0xFA), (0x9A, 0xD2, 0xEC), (0x66, 0xAC, 0xD2), (0x44, 0x82, 0xB0))
ASH = ((0xEC, 0xE4, 0xD0), (0xCF, 0xC4, 0xAA), (0xA3, 0x97, 0x80), (0x73, 0x69, 0x5A), (0x48, 0x41, 0x3A))
SHADE = ((0x2A, 0x4A, 0x40), (0x1F, 0x3A, 0x34), (0x17, 0x2C, 0x2A), (0x10, 0x20, 0x20), (0x0A, 0x16, 0x18))
SOOT = ((0x4A, 0x44, 0x46), (0x38, 0x33, 0x36), (0x2A, 0x26, 0x2A), (0x1D, 0x1A, 0x1E), (0x12, 0x10, 0x13))
SOUL = ((0xE8, 0xFF, 0xFF), (0x9A, 0xF4, 0xF6), (0x4F, 0xD6, 0xE0), (0x22, 0x9A, 0xB0))


def fixed(colours, add=0.0, tex=None):
    return lambda c: ramp(colours, c.tone + add + (tex(c) if tex else 0))


def barred(m, colours):
    """The same hide with its dark markings in fixed colours. The game draws every glow in a species' detail colour, so
    an apex keeps that one for its eyes alone."""
    def by(c):
        r = m(c)
        return ramp(colours, r[0]) if r is not None and len(r) == 2 and r[1] == D else r
    return by


def lit(rgb, alpha=255):
    return lambda c: ("lit", rgb, alpha)


def fringe(w, h, seed, body="b", dark="s", cut=0.5):
    """A hanging curtain of hair: rows of letters, each lock its own length."""
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            lock = x // 2
            long = h * (cut + (1 - cut) * hash2(lock, seed, 5)) - (hash2(x, seed, 6) < 0.4)
            row += "." if r >= long else (dark if hash2(x, r // 3, seed) < 0.25 or r > long - 2 else body)
        rows.append(row)
    return rows


def curtain(k, bone, at, w, h, seed, along=False, rot=None, pivot=None, legend=None, cut=0.5):
    x, y, z = at
    size = (0, h, w) if along else (w, h, 0)
    k.plane(bone, (x, y - h, z), size, fringe(w, h, seed, cut=cut), legend, rot=rot, pivot=pivot)


# ================================================================================================ Frostmane Colossus
# A walking avalanche. A mountain of matted white mane with a hump higher than its head, a small bare night-blue face
# sunk low in the middle of it, two pinpricks for eyes far back under the brow, and fists cased in ice.

HAIR = {"b": (1, B), "s": (2.5, B), "k": (3.5, B), "a": (2, A)}


def snow(c, ch):
    return fur_stroke(c, chance=0.6) if c.tag in ("skin", "mark", "shin") else 0


def kit_apex_colossus():
    def marks(c):                                                       # blue shadow where the mane is oldest
        return c.tag == "skin" and c.group in ("hips", "chest") and c.ly < -3 + hash2(int(c.z) // 2, int(c.x) // 2, 4) * 3

    base = material(None, None, snow)

    def m(c):
        if marks(c):
            return (c.tone + 0.5 + snow(c, A), A)
        return base(c)
    skin, ice = fixed(NIGHT), fixed(ICE, -0.5)
    k = Kit("apex_colossus", m)

    g = k.group("hips", (0, 15, 8))
    k.box(g, (-7, -6, -6), (14, 11, 12))
    k.box(g, (-6, -5, 6), (12, 8, 2))
    for s in (1, -1):
        curtain(k, g, (s * 7.3, 0, -6), 12, 9, 11 + s, True, legend=HAIR)
    curtain(k, g, (-6, -1, 8.3), 12, 8, 14, legend=HAIR)

    g = k.group("chest", (0, 20, -2))
    k.box(g, (-10, -8, -7), (20, 15, 14))
    k.box(g, (-11, -4, -8), (22, 10, 13))                               # the yoke of its shoulders
    k.box(g, (-8, 7, -7), (16, 4, 13), rot=(-8, 0, 0), pivot=(0, 7, 0))    # the hump, in three steps
    k.box(g, (-6, 10, -5), (12, 4, 10), rot=(-14, 0, 0), pivot=(0, 10, 0))
    k.box(g, (-3.5, 13, -3), (7, 2, 6), rot=(-14, 0, 0), pivot=(0, 10, 0))
    for s in (1, -1):
        curtain(k, g, (s * 11.3, 2, -8), 13, 15, 21 + s, True, legend=HAIR)
        curtain(k, g, (s * 10.3, -3, -6), 12, 12, 23 + s, True, legend=HAIR)
    curtain(k, g, (-10, 0, -8.4), 20, 14, 27, legend=HAIR)               # the beard of a mane under its face
    curtain(k, g, (-8, -6, -7.4), 16, 10, 28, legend=HAIR)
    # A ridge of old ice frozen along the hump, every spike leaning back.
    for i, (x, y, z, h, w) in enumerate(((0, 14, -2, 11, 4), (4.5, 12, -1, 8, 3), (-4.5, 12, 0, 9, 3), (1.5, 12, 4, 8, 3), (-3, 10, 6, 6, 2), (8, 8, 2, 6, 2), (-8, 8, 1, 5, 2))):
        b = k.bone(f"ice{i}_0", g, pivot=(x, y, z), rot=(30 + i * 4, 0, -x * 5))
        k.box(b, (x - w / 2, y - 1, z - w / 2), (w, h - 2, w), mat=ice)
        k.box(b, (x - 0.5, y + h - 3, z - 0.5), (1, 3, 1), mat=fixed(ICE, -1))
    k.p.bone("at_arm", parent="chest", pivot=[10, 1, -3])

    # Locks lying over every step of the hump, so it is one shaggy mass.
    for y, z, w, seed in ((11, -7.6, 14, 81), (8, -8.4, 18, 82)):
        curtain(k, g, (-w / 2, y, z), w, 8, seed, legend=HAIR, rot=(-14, 0, 0), pivot=(0, y, z))
    for s in (1, -1):
        curtain(k, g, (s * 8.4, 11, -7), 13, 9, 84 + s, True, legend=HAIR, rot=(0, 0, s * 16), pivot=(s * 8.4, 11, 0))
        curtain(k, g, (s * 6.4, 14, -5), 10, 7, 87 + s, True, legend=HAIR, rot=(0, 0, s * 22), pivot=(s * 6.4, 14, 0))
    curtain(k, g, (-8, 11, 6.4), 16, 12, 90, legend=HAIR, rot=(16, 0, 0), pivot=(0, 11, 6))

    g = k.group("neck", (0, 22, -9))
    k.box(g, (-7, -6, -5), (14, 12, 9))

    g = k.group("head", (0, 21, -14))
    k.box(g, (-4.5, -4, -3), (9, 9, 8), mat=skin)
    k.box(g, (-3.5, -3, -4), (7, 4, 2), mat=skin)                          # cheeks, narrower than the brow

    def hood(c):
        return (c.tone + snow(c, B), B)
    k.box(g, (-6.5, 4, -3.5), (13, 4, 9), mat=hood)                        # the mane comes down over its skull like a hood
    k.box(g, (-5, 7, -2), (10, 2, 7), mat=hood)
    mirror(k, g, (4.5, -4, -2), (2, 9, 7), mat=hood)
    curtain(k, g, (-6.5, 7, -3.8), 13, 5, 33, legend=HAIR, cut=0.35)       # a ragged fringe over the brow
    curtain(k, g, (-6.5, 1, -2.6), 3, 10, 34, legend=HAIR)
    curtain(k, g, (3.5, 1, -2.6), 3, 10, 35, legend=HAIR)
    for s in (1, -1):
        curtain(k, g, (s * 6.9, 5, -3), 9, 14, 36 + s, True, legend=HAIR, rot=(0, 0, s * 6), pivot=(s * 6.9, 5, 0))
        # The brow is two slabs that meet low in the middle: a scowl, with the eyes far back beneath it.
        k.box(g, (0 if s > 0 else -5, 2, -5.4), (5, 2, 4), mat=fixed(NIGHT, -0.5), rot=(0, 0, s * 13), pivot=(0, 2, -5))
        k.box(g, (s * 2.9 - 1.5, 0, -4.1), (3, 2, 1), mat=fixed(NIGHT, 3))
        k.box(g, (s * 2.7 - 0.5, 0.6, -4.4), (1, 1, 1), mat=lit((0x36, 0xB4, 0xFF)))
    k.box(g, (-1.5, -1.6, -5.2), (3, 3, 2), mat=over(fixed(NIGHT, -1), lambda c: ramp(NIGHT, 4) if c.n[2] < -0.5 and c.fx != 1 and c.fy == 0 else None))
    jaw = k.bone("jaw", g, pivot=(0, -3, 2))
    k.box(jaw, (-4.5, -6, -6), (9, 3, 8), mat=over(fixed(NIGHT, -0.5), lambda c: ramp(GUM, 3) if c.n[1] > 0.5 and 0 < c.fx < c.fw - 1 else None))
    for s in (1, -1):                                                   # the underbite: two tusks from below, spread wide
        k.box(jaw, (s * 4 - 1, -4, -6.6), (2, 3, 2), "tooth", rot=(0, 0, -s * 18), pivot=(s * 4, -4, -6))
        k.box(jaw, (s * 4 - 0.5, -1.4, -6.1), (1, 2, 1), "tooth", rot=(0, 0, -s * 18), pivot=(s * 4, -4, -6))
    for x in (-2, -0.5, 1):
        k.box(jaw, (x, -3.6, -6.2), (1, 1, 1), "tooth")
    curtain(k, jaw, (-4, -5.5, -6.3), 8, 9, 31, legend=HAIR)
    for s in (1, -1):                                                   # ram-thick horns that turn down, out and forward
        a = k.bone(f"horn_a{s}", g, pivot=(s * 6, 6, 1), rot=(0, 0, s * 12))
        k.box(a, (s * 8 - 2.5, 4, -1.5), (5, 5, 5), mat=fixed(NIGHT, 0.5))
        b = k.bone(f"horn_b{s}", a, pivot=(s * 10, 6.5, 1), rot=(0, 0, -s * 50))
        k.box(b, (s * 12 - 2.5, 4.6, -1), (5, 4, 4), mat=fixed(NIGHT))
        c = k.bone(f"horn_c{s}", b, pivot=(s * 14, 6.5, 1), rot=(0, s * 60, -s * 20))
        k.box(c, (s * 15.5 - 2, 5.1, -0.5), (4, 3, 3), mat=fixed(NIGHT, -0.5))
        if s > 0:
            d = k.bone("horn_d", c, pivot=(17, 6.5, 1), rot=(0, 25, 35))
            k.box(d, (16.5, 5.6, 0), (5, 2, 2), mat=ice)
    k.finish(glow=True)


def arm_apex_frost():
    """Longer than its legs and thicker than its head: a shaggy forearm and a fist frozen into a block of ice."""
    m = limb_material(None, snow)
    s = arm("arm_apex_frost", m, (8, 13, 9), (8, 12, 9))
    s.box("ik_upper_plus", (-5.5, -8, -5.5), (11, 9, 11))
    s.box("ik_lower_plus", (-5.5, s.elbow - 9, -5.5), (11, 9, 11))
    for x, seed in ((5.8, 41), (-5.8, 42)):
        curtain(s, "ik_lower_plus", (x, s.elbow - 1, -5), 10, 13, seed, True, legend=HAIR)
    curtain(s, "ik_lower_plus", (-5, s.elbow - 1, 5.8), 10, 14, 43, legend=HAIR)
    curtain(s, "ik_lower_plus", (-5, s.elbow - 3, -5.8), 10, 9, 44, legend=HAIR)
    w = s.wrist
    s.box("hand", (-4.5, w - 5, -5), (9, 6, 10), mat=fixed(NIGHT, 0.5))
    ice = fixed(ICE, 0, lambda c: 0.5 if hash2(int(c.y) // 2, int(c.z + c.x) // 3, 8) < 0.3 else 0)
    # Frozen on in slabs, none of them square to the next.
    s.box("hand", (-6, w - 4, -6), (12, 4, 12), mat=ice, rot=(4, 8, 5), pivot=(0, w, 0))
    s.box("hand", (-5, w - 7, -6.5), (10, 4, 9), mat=ice, rot=(-5, -6, -4), pivot=(0, w, 0))
    for i, (x, z, h) in enumerate(((-5, -5, 5), (0, -6, 7), (5, -5, 5), (6, 1, 6), (-6, 1, 6), (4, 5.5, 4), (-3, 5.5, 5))):
        s.box("hand", (x - 1.5, w - 3, z - 1.5), (3, h - 2, 3), mat=ice, rot=(z * 5, 0, -x * 6), pivot=(x, w - 2, z))
        s.box("hand", (x - 0.5, w + h - 5, z - 0.5), (1, 3, 1), mat=fixed(ICE, -0.5), rot=(z * 5, 0, -x * 6), pivot=(x, w - 2, z))
    arm_done(s, 0.6)


def leg_apex_frost():
    m = limb_material(None, snow)
    s = leg("leg_apex_frost", m, (8, 8, 9), (7, 7, 8))
    s.box("ik_upper", (-5, -7, -5), (10, 7, 10))
    curtain(s, "ik_lower", (-4, s.knee + 1, -4.4), 8, 7, 51, legend=HAIR)
    curtain(s, "ik_lower", (4.4, s.knee + 1, -4), 8, 7, 52, True, legend=HAIR)
    night = fixed(NIGHT, 0.5)
    s.box("ik_foot", (-4, 0, -5), (8, 3, 9), mat=night)
    for x in (-4, -1, 2):
        s.box("ik_foot", (x, 0, -7), (2, 2, 2), mat=night)
        s.box("ik_foot", (x + 0.5, 0, -8), (1, 1, 1), "claw")
    leg_done(s, 0.8)


# ================================================================================================ Vinefang Stalker
# Something long and low that wears the jungle. Its shoulders stand higher than its head, a mantle of real leaves lies
# down its back, and its head is a flat wedge split by a grin of fangs, with three slit eyes in a row down each side.

LEAF = {"g": (2, A), "m": (3, A), "d": (4, A), "v": (0.5, A), "e": (2, B), "k": (3, B)}
LEAF_ROWS = ["....mvm....", "..mmgvgmm..", ".mggmvmggm.", "mggmgvgmggm", "mgmggvggmgm", "mmggmvmggmm", "emmmgvgmmme", ".emggvggme.", ".edmgvgmde.", "..edmvmde..", "..e.dvd.e..", "....dvd....", ".....v.....", ".....e....."]


def leaf(k, g, name, at, rot, size=1):
    """One broad jungle leaf growing from its back, stem first, its tip lifted by rot x."""
    rows = LEAF_ROWS if size == 1 else [r[2:-2] for r in LEAF_ROWS[1::2]]
    w, l = len(rows[0]), len(rows)
    b = k.bone(name, g, pivot=at, rot=rot)
    k.plane(b, (at[0] - w / 2, at[1], at[2]), (w, 0, l), rows, LEAF)
    return b


def kit_apex_stalker():
    def belly(c):
        return c.tag == "skin" and c.group in ("chest", "neck") and c.n[1] < -0.5

    def marks(c):                                                       # broken black bars, the gaps between tree trunks
        if c.tag != "skin" or c.n[1] < -0.5:
            return False
        z = int(math.floor(c.z + c.y * 0.5))
        return z % 5 < 2 and hash2(z // 5, int(c.y) // 4, 3) < 0.8

    m = barred(material(belly, marks, lambda c, ch: 0.5 if ch == B and hash2(int(c.z) // 3, int(c.y) // 2, 9) < 0.25 else 0), SHADE)
    k = Kit("apex_stalker", m)

    g = k.group("tail3", (0, 6, 32))
    k.box(g, (-1, -1, -4), (2, 2, 9))
    th = k.bone("thorn", g, pivot=(0, 0, 4), rot=(24, 0, 0))
    k.plane(th, (0, -3, 4), (0, 9, 12), ["........hhh.", "......hhhhh.", "....hhhhjj..", "..hhhhjj....", ".hhhjj......", "hhjj........", "hj..........", "j...........", "............"],
            {"h": ("fix", BONE[0]), "j": ("fix", BONE[2])})
    g = k.group("tail2", (0, 6, 24))
    k.box(g, (-1.5, -1.5, -4), (3, 3, 9))
    leaf(k, g, "leaf_t2", (0, 1.6, -3), (-30, 0, 0), 0)
    g = k.group("tail1", (0, 6, 18))
    k.box(g, (-2.5, -2.5, -4), (5, 5, 8))
    leaf(k, g, "leaf_t1", (0, 2.6, -3), (-34, 0, 0), 0)

    g = k.group("hips", (0, 6, 9))
    k.box(g, (-3.5, -3, -8), (7, 7, 15))
    mirror(k, g, (2.8, -3, -1.5), (2, 7, 8))
    k.box(g, (-2.5, 4, -7), (5, 1, 12))
    for i, (x, z, ry) in enumerate(((0, -6, 0), (2.5, -3, 34), (-2.5, -2, -34), (0, 2, 0))):
        leaf(k, g, f"leaf_h{i}", (x, 5.1, z), (-32, ry, 0))

    g = k.group("chest", (0, 6, -3))
    k.box(g, (-4, -5, -7), (8, 10, 14))
    k.box(g, (-3, -6, -6), (6, 1, 11), "belly")
    mirror(k, g, (3.5, -2, -7), (3, 10, 8))                               # shoulder blades that stand up past its spine
    mirror(k, g, (3.8, 7.5, -5.5), (2, 2, 5))
    for i, (x, y, z, rx, ry) in enumerate(((0, 5.2, -7, -56, 0), (3.5, 7, -6, -46, 42), (-3.5, 7, -6, -46, -42), (0, 5.2, -1, -44, 0), (5, 5, -4, -14, 70), (-5, 5, -4, -14, -70), (3, 5, 1, -30, 38), (-3, 5, 1, -30, -38))):
        leaf(k, g, f"leaf_c{i}", (x, y, z), (rx, ry, 0))

    g = k.group("neck", (0, 5, -12))
    k.box(g, (-3, -3.5, -5), (6, 7, 10))
    k.box(g, (-2.5, -4.5, -4), (5, 1, 8), "belly")
    for s in (0, 1, -1):                                                # a ruff of them behind its skull
        leaf(k, g, f"leaf_n{s}", (s * 2, 3.7, -3), (-62, s * 50, 0), 0 if s else 1)

    g = k.group("head", (0, 5, -20))
    k.box(g, (-4.5, -1, -3), (9, 5, 8))                                    # broad and flat behind, like a viper's
    mirror(k, g, (4, -1.5, -1), (2, 4, 6), rot=(0, -12, 0), pivot=(4, 0, 4))
    k.box(g, (-3.5, 0, -8), (7, 3, 6), rot=(6, 0, 0), pivot=(0, 1, -3))
    k.box(g, (-2.5, 0, -12), (5, 2, 5), rot=(9, 0, 0), pivot=(0, 1, -3))
    k.box(g, (-1.5, 2.6, -9), (3, 1, 9), "mark", rot=(8, 0, 0), pivot=(0, 1, -3))
    mirror(k, g, (0.6, 0.6, -12.3), (1, 1, 1), mat=fixed(DARK, 2), rot=(9, 0, 0), pivot=(0, 1, -3))
    mirror(k, g, (2, 3, -6), (3, 1, 7), "mark", rot=(4, 8, -10), pivot=(3, 3, -2))   # hooded brows that slope in
    # Three slit eyes down each side, each smaller than the one behind it.
    for s in (1, -1):
        for i, (x, y, z, l) in enumerate(((4.55, 1.6, -2.6, 3), (3.6, 1.0, -5.8, 2), (3.2, 0.5, -8.2, 1))):
            k.box(g, (s * x - 0.5, y - 0.5, z - 0.5), (1, 2 if i == 0 else 1, l + 1), mat=fixed(DARK, 3))
            k.box(g, (s * (x + 0.12) - 0.5, y, z), (1, 1, l), mat=lambda c, l=l: ramp(DARK, 4) if l == 3 and int(math.floor(c.lz * 1.0 + 0.6 + 2)) == 0 else ("lit", (0xE8, 0x7A, 0x10), 255))
    # Two sabres outside the jaw in front, then a few thorns of teeth, each its own length.
    mirror(k, g, (1.6, -2.6, -11.6), (1, 3, 2), "tooth")
    mirror(k, g, (1.6, -5.4, -11.2), (1, 3, 1), "tooth")
    for i, (z, h) in enumerate(((-8.4, 1), (-6.6, 2), (-4.2, 1))):
        mirror(k, g, (2.4 + i * 0.5, -h + 0.1, z), (1, h, 1), "tooth")
    jaw = k.bone("jaw", g, pivot=(0, -1, 3), rot=(-15, 0, 0))
    k.box(jaw, (-3.5, -3, -4), (7, 2, 8), mat=over(m, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else (c.tone, A)))
    k.box(jaw, (-2, -2.8, -10), (4, 2, 7), mat=over(m, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else (c.tone, A)))
    k.box(jaw, (-1, -1.4, -8), (2, 1, 8), mat=fixed(GUM, 0))
    for z, h in ((-9.8, 2), (-7, 1), (-5, 2)):
        mirror(k, jaw, (1.2 if z < -6 else 2.4, -1, z), (1, h, 1), "tooth")
    for s in (1, -1):                                                   # hanging moss from the jaw's hinge
        k.plane(jaw, (s * 3.6, -8, -2), (0, 6, 6), ["mdmmdm", "mdmmdm", ".d.mdm", ".d.m.m", "...m.m", ".....d"], LEAF)
    k.finish(glow=True)


def leg_apex_vine():
    """All haunch and hooks: a thick thigh, a thin shank wound with a vine, and a wide paw of long curved claws."""
    m = barred(limb_material(lambda c: c.tag == "skin" and (c.bone == "ik_foot" or (int(c.y + c.z * 0.5) % 5 < 2 and hash2(int(c.y) // 5, int(c.z) // 3, 2) < 0.8))), SHADE)
    s = leg("leg_apex_vine", m, (4, 11, 6), (3, 11, 3))
    s.box("ik_upper", (-2.5, -6, -3.5), (5, 7, 7))
    s.box("ik_upper", (-2, -9, -2.5), (4, 4, 6))
    s.box("ik_lower", (-2, s.knee - 3, -1), (4, 4, 4))
    for i in range(3):
        s.box("ik_lower", (-2.2, s.knee - 5 - i * 2.4, -2.4), (4, 1, 5), rot=(0, 0, 16 if i % 2 else -16), pivot=(0, s.knee - 5 - i * 2.4, 0), mat=lambda c: (c.tone, A))
    s.box("ik_foot", (-2, 0, -3), (4, 3, 5))
    for x in (-2.6, -0.5, 1.6):
        s.box("ik_foot", (x, 0.6, -6), (1, 2, 3), "skin")
        s.box("ik_foot", (x, 0, -8.5), (1, 1, 3), "claw", rot=(-14, 0, 0), pivot=(x, 1, -6))
    leg_done(s, 1.0)


# ================================================================================================ Ashen Ribwalker
# What is left of something huge that starved. A long horse-like skull bowed over an open cage of ribs with a soul still
# burning inside it, black rags hanging from its shoulders, and a hooked blade of bone for each arm. It has no eyes:
# only holes, with a spark a long way in.

RAG = {"b": ("fix", SOOT[1]), "s": ("fix", SOOT[3]), "k": ("fix", SOOT[4]), "a": ("fix", SOOT[0])}


def bone_tex(c):
    return -0.6 + 1.2 * ( hash2(int(c.x) // 2, int(c.y) // 3, int(c.z) // 2, 6) < 0.16)


def kit_apex_ribwalker():
    bone, soot = fixed(ASH, 0, bone_tex), fixed(SOOT)
    k = Kit("apex_ribwalker", bone)

    g = k.group("hips", (0, 26.6, 3.3), upright=True)
    k.box(g, (-1.5, -6, -1), (3, 13, 3))
    for y in (-3, 0, 3, 6):
        k.box(g, (-2.5, y, 0.5), (5, 1, 3), mat=fixed(ASH, 0.5))
    mirror(k, g, (1, -7, -3), (4, 5, 6), rot=(0, 0, 14), pivot=(1, -5, 0))    # the wings of its pelvis
    curtain(k, g, (-4, -3, 3.8), 8, 16, 61, legend=RAG)
    curtain(k, g, (-3, -4, -3.4), 6, 14, 62, legend=RAG)

    g = k.group("chest", (0, 36.3, 3.1), upright=True)
    k.box(g, (-1.5, -8, 2), (3, 16, 3))                                   # spine
    for y in (-6, -3, 0, 3, 6):
        k.box(g, (-0.5, y, 4.6), (1, 2, 3), rot=(28, 0, 0), pivot=(0, y, 4.6))
    for i, (y, w, d) in enumerate(((-6, 4, 6), (-3, 5.5, 8), (0, 6.5, 9), (3, 6.5, 8))):  # four pairs of ribs, open in front
        for s in (1, -1):
            b = k.bone(f"rib{i}{'r' if s > 0 else 'l'}", g, pivot=(0, y, 3), rot=(-12, 0, 0))
            n = int(w)
            k.box(b, (1 if s > 0 else -1 - n, y, 3), (n, 1, 1))
            k.box(b, (s * (w + 0.5) - 0.5, y - 0.02, 3.4 - d), (1, 1, int(d)))
            k.box(b, (s * (w - 1) - 1, y - 0.04, 3.0 - d), (2, 1, 1), mat=fixed(ASH, 0.5))
    # The soul in the cage: a core and tongues of flame.
    fl = k.bone("soul", g, pivot=(0, -1, -1.5))
    k.box(fl, (-1.5, -4, -3), (3, 5, 3), mat=lit(SOUL[1]))
    k.box(fl, (-1, 1, -2.5), (2, 3, 2), mat=lit(SOUL[2]))
    flame = {"w": ("lit", SOUL[0], 255), "c": ("lit", SOUL[2], 230), "d": ("lit", SOUL[3], 190)}
    rows = ["...d...", "...dd..", "..dc...", ".dcc.d.", ".dcwcd.", "dcwwcd.", "dcwwwcd", ".dcwcd.", "..dcd.."]
    k.plane(fl, (-3.5, -5, -1.5), (7, 9, 0), rows, flame, rot=(0, 45, 0), pivot=(0, 0, -1.5))
    k.plane(fl, (-3.5, -5, -1.5), (7, 9, 0), rows, flame, rot=(0, -45, 0), pivot=(0, 0, -1.5), flip=True)
    k.box(g, (-8, 6, 0), (16, 3, 4))                                      # collar bones
    k.box(g, (-6, 7, 2), (12, 4, 4), mat=soot)                            # a yoke of rags with a hump to it
    mirror(k, g, (6, 6.5, -1), (5, 4, 6), mat=soot, rot=(0, 0, -14), pivot=(6, 8, 0))
    for s in (1, -1):
        curtain(k, g, (s * 10.6, 7, -1), 6, 20, 63 + s, True, legend=RAG, rot=(0, 0, s * 5), pivot=(s * 10, 7, 0))
    curtain(k, g, (-10, 9, 6.2), 20, 30, 66, legend=RAG, rot=(8, 0, 0), pivot=(0, 9, 6))
    curtain(k, g, (-7, 8, 6.6), 14, 22, 67, legend=RAG, rot=(14, 0, 0), pivot=(0, 9, 6))
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (9, 6, 1)))

    g = k.group("neck", (0, 42.3, 2.3), upright=True)
    for i in range(3):
        k.box(g, (-1.5, -4 + i * 3, -1.5 - i), (3, 3, 3))
        k.box(g, (-0.5, -3.5 + i * 3, 1.2 - i), (1, 2, 2), mat=fixed(ASH, 1))

    g = k.group("head", (0, 45.9, -2.7))
    tilt = k.bone("skull", g, pivot=(0, 0, 2), rot=(-26, 0, 0))            # it hangs its head
    hole = lambda c: ramp(SOOT, 4)
    k.box(tilt, (-4, 0, -3), (8, 5, 7))                                    # brain case, and the long face stepping down from it
    k.box(tilt, (-3, 4.5, -2), (6, 1, 5), mat=fixed(ASH, -0.8))
    k.box(tilt, (-2.5, -1.5, -8), (5, 5, 6))
    k.box(tilt, (-3, -2, -1), (6, 3, 4), mat=fixed(ASH, 1))
    k.box(tilt, (-2, -1.6, -13), (4, 4, 6), rot=(4, 0, 0), pivot=(0, 0, -8))
    k.box(tilt, (-2.5, -1.8, -15.5), (5, 3, 3), rot=(4, 0, 0), pivot=(0, 0, -8))
    k.box(tilt, (-1, 2, -14.5), (2, 1, 12), mat=fixed(ASH, -1), rot=(5, 0, 0), pivot=(0, 2, -4))
    mirror(k, tilt, (0.5, -0.4, -15.8), (1, 2, 1), mat=hole, rot=(4, 0, 0), pivot=(0, 0, -8))   # the nose is a pair of slots
    mirror(k, tilt, (3.2, -2.2, -8), (1, 1, 9), mat=fixed(ASH, 0.2))      # cheek bones, standing clear of the face
    mirror(k, tilt, (2.4, -1.6, -9), (2, 1, 2), mat=fixed(ASH, 0.2))
    for s in (1, -1):                                                   # sockets, and one small flame a long way in
        k.box(tilt, (s * 2.7 - 1, -0.4, -6.8), (2, 4, 5), mat=hole)
        k.box(tilt, (s * 3.4 - 0.5, 0.6, -5.4), (1, 1, 1), mat=lit(SOUL[2]))
        k.box(tilt, (s * 3.4 - 0.5, 1.6, -4.8), (1, 1, 1), mat=lit(SOUL[3]))
    mirror(k, tilt, (2.2, 3.2, -8), (2, 1, 6), mat=fixed(ASH, -0.6), rot=(8, 0, -16), pivot=(2.6, 3, -2))  # ridges over them
    for i in range(3):
        mirror(k, tilt, (0.4 + i * 0.8, -2.8, -15 + i * 1.4), (1, 1, 1), "tooth")
    jaw = k.bone("jaw", tilt, pivot=(0, -2, 0), rot=(-10, 0, 0))
    mirror(k, jaw, (1.8, -4, -9), (1, 2, 10))
    k.box(jaw, (-2, -4, -13), (4, 2, 5))
    for i in range(3):
        mirror(k, jaw, (0.4 + i * 0.5, -2.2, -12.6 + i * 1.5), (1, 1, 1), "tooth")
    for s in (1, -1):                                                   # horns swept back and up, one of them snapped
        h0 = k.bone(f"horn_a{s}", tilt, pivot=(s * 3, 4, 1), rot=(-40, s * 18, 0))
        k.box(h0, (s * 3 - 1.5, 3, 0), (3, 3, 7), mat=fixed(ASH, 1.5))
        h1 = k.bone(f"horn_b{s}", h0, pivot=(s * 3, 4.5, 6.5), rot=(26, 0, 0))
        k.box(h1, (s * 3 - 1, 3.5, 6), (2, 2, 7 if s > 0 else 3), mat=fixed(ASH, 1))
        if s > 0:
            h2 = k.bone("horn_c", h1, pivot=(3, 4.5, 12.5), rot=(24, 0, 0))
            k.box(h2, (2.5, 4, 12), (1, 1, 6), mat=fixed(ASH, 0.5))
    k.finish(glow=True)


def arm_apex_reaper():
    """Two long bones, and past the wrist one hooked blade as long as the arm itself."""
    s = arm("arm_apex_reaper", fixed(ASH, 0, bone_tex), (2, 14, 2), (2, 14, 2))
    s.box("ik_upper_plus", (-2, -3, -2), (4, 4, 4))
    s.box("ik_lower_plus", (-1.5, s.elbow - 1.5, -1.5), (3, 3, 3), mat=fixed(ASH, 0.5))
    s.box("ik_lower_plus", (-0.5, s.elbow - 1, 1), (1, 1, 4), mat=fixed(ASH, -0.5))
    w = s.wrist
    s.box("hand", (-1.5, w - 2, -1.5), (3, 3, 3), mat=fixed(ASH, 0.5))
    # The blade is six lengths of bone, each turned a little further than the last and thinner than it.
    y, z = w - 1.0, 0.0
    for i, (l, d) in enumerate(((6, 4), (6, 4), (6, 4), (5, 3), (5, 2), (4, 1))):
        a = -62 + i * 24
        s.box("hand", (-0.5, y - l, z - d / 2), (1, l + 1, d), mat=fixed(ASH, -0.6), rot=(a, 0, 0), pivot=(0, y, z))
        r = math.radians(a)
        y, z = y - l * math.cos(r), z - l * math.sin(r)
    s.box("hand", (-1, w - 3, 0), (2, 2, 5), mat=fixed(ASH, 0.5))
    s.plane("ik_upper_plus", (0, -12, -2), (0, 11, 7), ["bbbbbbb", "bbsbbab", "sbbbabb", "bbsbbbb", "bsbb.bb", ".bbb.sb", ".bs..b.", ".b...b.", ".b...s.", ".....b.", ".....b."], RAG)
    arm_done(s, 0.75)


def leg_apex_bone():
    s = leg("leg_apex_bone", fixed(ASH, 0, bone_tex), (3, 13, 3), (2, 13, 2))
    s.box("ik_upper", (-2, -3, -2), (4, 4, 4))
    s.box("ik_upper", (-2, s.knee, -2.2), (4, 3, 4), mat=fixed(ASH, 0.5))
    s.box("ik_lower", (0.6, s.knee - 11, 0.6), (1, 10, 1), mat=fixed(ASH, 1))
    s.box("ik_foot", (-1.5, 0, -1.5), (3, 3, 4))
    for x, a in ((-2, 14), (-0.5, 0), (1, -14)):
        s.box("ik_foot", (x, 0, -6.5), (1, 1, 5), rot=(0, a, 0), pivot=(x, 0, -1))
        s.box("ik_foot", (x, 0, -8.5), (1, 1, 2), rot=(0, a, 0), pivot=(x, 0, -1), mat=fixed(SOOT, 0))
    leg_done(s, 1.15)


ALL = [kit_apex_colossus, arm_apex_frost, leg_apex_frost, kit_apex_stalker, leg_apex_vine, kit_apex_ribwalker, arm_apex_reaper, leg_apex_bone]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    print(len(kit.MANIFEST), "parts written")
