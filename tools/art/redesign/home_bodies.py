"""The sculpted bodies of the creatures of the home planet: one for each body plan (core/wild/BodyPlan.java).

Usage: python3 tools/art/redesign/alien.py   (from the repository root; it runs this too)

A species still wears the legs, mouth, eyes and extras it always did; this is only the body they sit on, in place of
the seven plain boxes. Each is drawn for its plan's middle length and girth and sized to the species from there, and
its head has a mouth of its own. See sculpt.py for how a body is drawn and painted.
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


def nostrils(m, xs, row=1):
    return over(m, lambda c: ramp(DARK, 3) if c.n[2] < -0.5 and c.fy == row and c.fx in xs else None)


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

def kit_home_grazer():
    """A crested browser, after the duck-billed dinosaurs: a deep barrel that slopes up to high shoulders, a
    strong neck, a long face ending in a broad bill, a hollow crest swept back from its skull and a deep flat tail."""
    m = hide("saddle", rows=4)
    k = Kit("home_grazer", m)
    t = tail(k, ((3, 6, 4), (2, 5, 4), (1, 3, 4)), y=9, z0=11)
    g = k.group("hips", (0, 8, 5))
    bean(k, g, (-5, -5, -5), (10, 10, 9))
    g = k.group("chest", (0, 8, -5))
    bean(k, g, (-6, -6, -4.5), (12, 12, 9))
    k.plane(g, (0, 7, -5), (0, 3, 15), ["m..m..m..m..m..", "mm.mm.mm.mm.mm.", "dmmdmmdmmdmmdmm"], PL)   # a low frill down the spine
    g = k.group("neck", (0, 12, -12))
    k.box(g, (-2.5, -3.5, -3.5), (5, 7, 7))
    g = k.group("head", (0, 14, -16))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))
    k.eye((0, -2, -3), name="at_mouth")
    k.eye((4.55, 1, -0.5), rot=(0, -90, 0))
    c0 = k.bone("crest", g, pivot=(0, 3.5, 0), rot=(-38, 0, 0))          # the crest: a hollow tube swept back
    k.box(c0, (-1, 3.5, -1.5), (2, 7, 3), "mark")
    k.box(c0, (-0.5, 10.5, -1), (1, 4, 2), "mark")
    k.plane(c0, (0, 3.5, 1.5), (0, 8, 4), ["mm..", "mml.", "amm.", "mmm.", "mma.", "mm..", "ml..", "m..."], PL)
    k.finish(glow=True)


# ================================================================================================ tank
# A tortoise or an ankylosaur: a wide low shell of plates over stout sides, a small beaked head and a stub of a tail.

def kit_home_tank():
    """An armoured grazer, after the ankylosaurs: a wide low body under bands of plate, rows of knobs and side
    spikes, a small beaked head with horns at the corners of its skull, and a club for a tail."""
    def tex(c, ch):
        if c.tag == "mark":                                              # plates: a pale rim round each band
            return -0.5 if int(math.floor(c.z)) % 4 == 0 else (0.5 if c.fy == c.fh - 1 else 0)
        return scale_rows(c, 3) * 0.5 if c.tag == "skin" else 0

    m = material(under, None, tex)
    k = Kit("home_tank", m)
    t = tail(k, ((5, 4, 4), (3, 3, 4), (2, 2, 4)), y=6, z0=11)
    k.box(t[2], (-3, -2, 1), (6, 4, 4), "horn")                          # the club
    k.box(t[2], (-2, -1.5, 5), (4, 3, 1), "horn")
    for name, y, z, w in (("hips", 7, 5, 18), ("chest", 7, -5, 19)):
        g = k.group(name, (0, y, z))
        k.box(g, (-w / 2, -6, -5), (w, 10, 10))
        k.box(g, (-w / 2 + 1, -7, -4), (w - 2, 1, 8), "belly")
        k.box(g, (-w / 2 - 0.5, 0, -5.5), (w + 1, 5, 11), "mark")        # the shell: banded plate over the back
        k.box(g, (-w / 2 + 1.5, 5, -4.5), (w - 3, 1, 9), "mark")
        for zz in (-4, 0, 3):
            for x in (1.5, 5):
                mirror(k, g, (x, 6, zz), (2, 1, 2), "horn")              # rows of knobs
            mirror(k, g, (w / 2 + 0.5, 1, zz), (2, 1, 1), "horn")        # side spikes
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-3.5, -3.5, -2), (7, 7, 4))
    k.box(g, (-4.5, 0.5, -2.5), (9, 4, 4), "mark")
    g = k.group("head", (0, 7, -15))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))                                # a skull: the snout is the mouth part it wears
    k.eye((0, -2, -3), name="at_mouth")
    k.box(g, (-4, 2, -3.5), (8, 2, 6), "mark")                           # a plated skull
    mirror(k, g, (4, 2, 0.5), (2, 2, 2), "horn")                         # horns at its corners
    k.eye((4.55, 0, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ stalker
# A big cat: narrow hips, a deep chest, a long tail with a dark tip, a short broad muzzle and stripes over its back.

def kit_home_stalker():
    """A sabre hunter, after the gorgonopsids: a deep chest on a narrow waist, a long heavy skull, two sabres
    that hang past the jaw, a short mane of bristles and a striped hide."""
    m = hide("stripes", rows=3, belly_at=0.3)
    k = Kit("home_stalker", m)
    t = tail(k, ((3, 3, 5), (2, 2, 5), (1, 1, 5)), y=6, z0=12)
    g = k.group("hips", (0, 5.5, 6))
    bean(k, g, (-3, -3, -5), (6, 6, 10))
    mirror(k, g, (4, -3.5, -1), (1, 6, 5))                               # haunches
    g = k.group("chest", (0, 6, -5))
    bean(k, g, (-4.5, -5, -5), (9, 10, 10))
    k.box(g, (-2.5, 6, -3.5), (5, 1, 6))                                 # a hump of shoulder
    k.plane(g, (0, 7, -5), (0, 3, 10), ["m.m..m.m.m", "mmm.mmmmmm", "dmmmmdmmmd"], PL)   # bristles
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-2.5, -3, -3), (5, 6, 6))
    k.plane(g, (0, 3, -3), (0, 3, 6), ["m..m.m", "mm.mmm", "dmmmdm"], PL)
    g = k.group("head", (0, 7.5, -15.5))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))                                # a skull: the snout is the mouth part it wears
    k.box(g, (-4, 2, -3.5), (8, 2, 3), "mark")                           # a brow
    k.eye((0, -2, -3), name="at_mouth")
    k.eye((4.55, 0.5, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ crawler
# A lizard: long and low, a wedge of a head, a row of small spines down its back and a thick banded tail.

def kit_home_crawler():
    """A sailback, after Dimetrodon: long and low on sprawled legs, a tall sail of skin on bone rays, a deep
    narrow skull with a grin of mixed teeth and a heavy tail."""
    m = hide("stripes", rows=3, belly_at=0.25)
    k = Kit("home_crawler", m)
    t = tail(k, ((5, 4, 5), (3, 3, 5), (2, 2, 5)), y=4, z0=13)
    g = k.group("hips", (0, 4, 6.5))
    bean(k, g, (-3.5, -3, -6), (7, 6, 12))
    k.plane(g, (0, 4, -6.5), (0, 11, 13), sail([11, 11, 10, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1], 11, lit=False), PL)
    g = k.group("chest", (0, 4, -5.5))
    bean(k, g, (-4, -3, -6), (8, 6, 12))
    k.plane(g, (0, 4, -6.5), (0, 12, 13), sail([2, 4, 6, 7, 9, 10, 11, 11, 12, 12, 12, 12, 11], 12, lit=False), PL)   # the sail peaks over the shoulders
    g = k.group("neck", (0, 4, -14))
    k.box(g, (-2.5, -2.5, -4), (5, 5, 8))
    g = k.group("head", (0, 5, -18))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))
    k.box(g, (-4, 2, -3.5), (8, 2, 3), "mark")
    k.eye((0, -2, -3), name="at_mouth")
    k.eye((4.55, 0.5, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ runner
# A ground bird: a plump body tipped up on its legs, a short neck, a strong beak and a fan of tail feathers.

def kit_home_runner():
    """A terror bird, after Phorusrhacos: a round feathered body carried high, stub wings, a strong S of a neck,
    a huge hooked beak, a crest of plumes and a fan of tail feathers."""
    m = hide("saddle", skin="feather")
    k = Kit("home_runner", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (1, 1, 3)), y=7, z0=6)
    k.plane(t[1], (0, -3, 0), (0, 8, 10), ["......mmm.", "...mmmmmdm", ".mmmmdmmmm", "mmmmmmmmmd", "mmmdmmmmmm", ".mmmmmmdmm", "...mmmmmm.", "......mm.."], PL)   # tail feathers
    g = k.group("hips", (0, 7, 3))
    bean(k, g, (-3.5, -4, -3), (7, 8, 6))
    for s in (1, -1):
        k.plane(g, (s * 4.7, -3, -3), (0, 6, 8), ["mmmmmm..", "mdmmmmm.", "mmmmdmmd", ".mmmmmmm", "..dmmmd.", "....md.."], PL)   # stub wings held to its sides
    g = k.group("chest", (0, 9, -3))
    bean(k, g, (-4, -4.5, -3), (8, 9, 6))
    g = k.group("neck", (0, 14, -5))
    k.box(g, (-2, -4, -2), (4, 8, 4))
    k.plane(g, (0, -4, 2), (0, 8, 2), ["m.", "mm", "m.", "mm", "m.", "mm", "m.", "mm"], PL)
    g = k.group("head", (0, 17, -7))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))                                # a skull: the snout is the mouth part it wears
    k.eye((0, -2, -3), name="at_mouth")
    k.eye((4.55, 0.5, -0.5), rot=(0, -90, 0))
    k.plane(g, (0, 3, -2), (0, 5, 7), ["...m.md", "..mmdmm", ".mmmmm.", "mmdmm..", "mmmm..."], PL)   # a crest of plumes
    k.finish(glow=True)


# ================================================================================================ swimmer
# An otter or an eel: one smooth line from a flat whiskered head to a tapering tail, with a low fin along its back.

def kit_home_swimmer():
    """A river hunter, after the first fish that walked: one smooth line from a flat skull to a deep tail fin,
    a low fin down its back and a banded hide."""
    m = hide("stripes", rows=3, belly_at=0.2)
    k = Kit("home_swimmer", m)
    t = tail(k, ((5, 4, 5), (3, 3, 5), (2, 2, 5)), y=4, z0=12)
    k.plane(t[2], (0, -4, -1), (0, 8, 7), ["...mmm.", "..mmmmd", ".mmmmmm", "mmmdmmm", "mmmmmmm", ".mmmmmd", "..mmmm.", "...mm.."], PL)   # a tail fin
    k.plane(t[0], (0, 2, -2.5), (0, 3, 5), ["m.m.m", "mmmmm", "dmmmd"], PL)
    g = k.group("hips", (0, 4, 6))
    bean(k, g, (-3.5, -3, -5.5), (7, 6, 11), ends=False)
    k.plane(g, (0, 4, -5.5), (0, 4, 11), ["...m..m..m.", ".mmmmmmmmmm", "mmmmmmmmmmm", "dmmdmmdmmdm"], PL)   # a fin down the back
    g = k.group("chest", (0, 4, -5))
    bean(k, g, (-4, -3.5, -5.5), (8, 7, 11), ends=False)
    g = k.group("neck", (0, 4, -12))
    k.box(g, (-3.5, -3, -2.5), (7, 6, 5))
    g = k.group("head", (0, 4, -16))
    bean(k, g, (-3.5, -2.5, -3), (7, 5, 6))                              # a flat skull
    k.eye((0, -2.5, -3), name="at_mouth")
    k.eye((2, 3.05, -1), rot=(-90, 0, 0))                                # eyes on top, to watch from the water
    k.finish(glow=True)


# ================================================================================================ hopper
# A frog: a round blob that is mostly mouth, two eyes standing up on top of it, and a pale throat that swells.

def kit_home_hopper():
    """A devil frog, after Beelzebufo: a squat warty body that is mostly mouth, horned brows over eyes set high,
    a pale throat that swells and a ridge down its back."""
    m = hide("rings", rows=4, belly_at=0.1)
    k = Kit("home_hopper", m)
    tail(k, ((5, 4, 2), (3, 3, 2), (1, 1, 2)), y=5, z0=5)
    g = k.group("hips", (0, 6, 2.5))
    bean(k, g, (-6, -5, -2.5), (12, 10, 5), ends=False)
    k.box(g, (-5, -4, 2.5), (10, 8, 1))
    g = k.group("chest", (0, 7, -2.5))
    bean(k, g, (-6.5, -5.5, -2.5), (13, 11, 5), ends=False)
    k.plane(g, (0, 6.5, -2.5), (0, 2, 8), ["m.mm.m.m", "dmmmdmmm"], PL)
    g = k.group("neck", (0, 8, -5.5))
    k.box(g, (-5, -4, -1), (10, 8, 2))
    k.box(g, (-4, -5.5, -2), (8, 2, 4), "belly")                         # the throat
    g = k.group("head", (0, 9, -8))
    bean(k, g, (-5, -3, -3), (10, 6, 6))                                 # a wide flat skull
    k.eye((0, -2, -3), name="at_mouth")
    mirror(k, g, (2, 4, -3), (3, 2, 4))                                  # eye turrets
    mirror(k, g, (2.5, 6, -2), (2, 1, 2), "horn")                        # horned brows
    k.eye((5.05, 4.5, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ critter
# A mouse: a small oval body, a pointed nose, ears as big as its head and a long bare tail.

def kit_home_critter():
    """A burrower, after the first small mammals: a furred oval of a body, a round skull with big ears and a
    long bare tail."""
    m = material(under, None, furry)
    k = Kit("home_critter", m)
    tail(k, ((2, 2, 3), (1, 1, 3), (1, 1, 3)), tags=("belly", "belly", "belly"), y=3, z0=4)
    g = k.group("hips", (0, 3, 2))
    bean(k, g, (-2.5, -2, -2), (5, 4, 4), ends=False)
    g = k.group("chest", (0, 3.5, -2))
    bean(k, g, (-2.5, -2, -2), (5, 4, 4), ends=False)
    k.plane(g, (0, 3, -2), (0, 2, 6), ["m.m.m.", "dmmmdm"], PL)
    g = k.group("neck", (0, 3.5, -4.5))
    k.box(g, (-2, -2, -1), (4, 4, 2))
    g = k.group("head", (0, 4, -6.5))
    bean(k, g, (-2.5, -2, -2), (5, 4, 4))
    k.eye((0, -2, -2), name="at_mouth")
    ears(k, g, (2, 2, 1), (3, 3), tilt=25)
    k.eye((3.55, 0.3, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ longneck
# A sauropod: a barrel on four legs, a neck that carries a small blunt head far above it, and a tail like a whip.

def kit_home_longneck():
    """A thunder lizard, after the sauropods: a barrel on pillars, a neck that climbs in steps to a small
    blunt head with a domed brow, a ridge of low spines and a whip of a tail."""
    m = hide("saddle", rows=4, belly_at=0.2)
    k = Kit("home_longneck", m)
    t = tail(k, ((5, 5, 5), (3, 3, 5), (1, 1, 6)), y=8, z0=12)
    k.plane(t[0], (0, 2.5, -2.5), (0, 2, 5), ["m.m.m", "dmmmd"], PL)
    g = k.group("hips", (0, 9, 6))
    bean(k, g, (-6, -6, -6), (12, 12, 11))
    k.plane(g, (0, 7, -6), (0, 3, 12), ["m..m..m..m..", "mm.mm.mm.mm.", "dmmdmmdmmdmm"], PL)
    g = k.group("chest", (0, 10, -5))
    bean(k, g, (-6.5, -6.5, -5), (13, 13, 10))
    k.plane(g, (0, 7.5, -5), (0, 3, 10), ["m..m..m..m", "mm.mm.mm.m", "dmmdmmdmmd"], PL)
    g = k.group("neck", (0, 20, -12))
    k.box(g, (-2.5, -3, -9), (5, 6, 18))
    k.box(g, (-3.5, -4, 3), (7, 8, 6))                                   # thick where it leaves the shoulders
    k.box(g, (-2, -3.6, -8), (4, 1, 16), "belly")
    k.plane(g, (0, 3, -9), (0, 2, 18), ["m.m.m.m.m.m.m.m.m.", "dmdmdmdmdmdmdmdmdm"], PL)
    g = k.group("head", (0, 27, -16))
    bean(k, g, (-3, -2.5, -3), (6, 5, 6))
    k.box(g, (-2, 3.5, -2), (4, 1, 3))                                   # a domed brow
    k.eye((0, -2.5, -3), name="at_mouth")
    k.eye((4.05, 0.5, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ brute
# A bison: a mountain of a shoulder under a shaggy mane, a small rump, and a broad head carried low with two horns.

def kit_home_brute():
    """A horned face, after Triceratops: a heavy body that slopes up to the shoulders, a huge skull with a bony
    frill standing behind it, two long brow horns, a nose horn and a parrot beak."""
    m = hide("stripes", rows=4, belly_at=0.25)
    k = Kit("home_brute", m)
    t = tail(k, ((4, 4, 3), (3, 3, 3), (1, 1, 3)), y=7, z0=8)
    g = k.group("hips", (0, 8, 4))
    bean(k, g, (-5.5, -5.5, -4), (11, 11, 8))
    g = k.group("chest", (0, 10, -3.5))
    bean(k, g, (-6.5, -6.5, -3.5), (13, 13, 7))
    k.box(g, (-4, 7.5, -3), (8, 1, 6))                                   # a hump of shoulder
    g = k.group("neck", (0, 9, -8.5))
    k.box(g, (-4, -4.5, -2.5), (8, 9, 5))
    g = k.group("head", (0, 8, -12))
    bean(k, g, (-4, -3.5, -3), (8, 7, 6))
    k.eye((0, -3.5, -3), name="at_mouth")
    fr = k.bone("frill", g, pivot=(0, 0, 2), rot=(-25, 0, 0))            # the frill: a shield of bone behind the skull
    k.box(fr, (-7, -3, 2), (14, 12, 1), "mark", mat=lambda c: ((1 if c.fx in (0, c.fw - 1) or c.fy == 0 else 3 if (c.fx // 3 + c.fy // 3) % 2 == 0 and c.n[2] < -0.5 else 2), D))
    for x in (-6, -2.5, 1.5, 5):
        k.box(fr, (x, 9, 2), (1, 1, 1), "horn")
    for s in (1, -1):                                                    # brow horns
        h = k.bone(f"horn{s}", g, pivot=(s * 2.5, 3.5, -2), rot=(50, 0, -s * 8))
        k.box(h, (s * 2.5 - 1, 3.5, -3), (2, 4, 2), "horn")
        k.box(h, (s * 2.5 - 0.5, 7.5, -2.5), (1, 4, 1), "horn")
    k.eye((5.05, 0.5, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ skitter
# A spider: a great round abdomen with a mark on it, a small plated body in front and a face of fangs.

def kit_home_skitter():
    """A shield crawler, after the trilobites and sea scorpions: a low body under overlapping plates, a wide
    crescent of a head shield with spines swept back from its corners, and a spike of a tail."""
    def tex(c, ch):
        if c.tag == "mark":
            return -0.5 if int(math.floor(c.z)) % 3 == 0 else (0.5 if c.fy == c.fh - 1 else 0)
        return 0

    m = material(under, None, tex)
    k = Kit("home_skitter", m)
    t = tail(k, ((6, 4, 2), (4, 3, 2), (2, 2, 2)), tags=("mark", "mark", "horn"), y=5, z0=7)
    k.box(t[2], (-0.5, -0.5, 1), (1, 1, 5), "horn")                      # a tail spike
    g = k.group("hips", (0, 6, 3.5))
    k.box(g, (-4.5, -4, -3.5), (9, 6, 7))
    k.box(g, (-5.5, 0, -4), (11, 3, 8), "mark")                          # plates
    k.box(g, (-4, 3, -3.5), (8, 1, 7), "mark")
    g = k.group("chest", (0, 5, -3))
    k.box(g, (-5, -3, -3), (10, 6, 6))
    k.box(g, (-6.5, 1, -3.5), (13, 3, 7), "mark")
    k.box(g, (-5, 4, -3), (10, 1, 6), "mark")
    g = k.group("neck", (0, 5, -6.5))
    k.box(g, (-4, -3, -1), (8, 5, 2))
    g = k.group("head", (0, 5, -9))
    k.box(g, (-4, -3, -2), (8, 5, 4))
    k.box(g, (-7, 1, -3.5), (14, 2, 6), "mark")                          # the head shield: a wide crescent
    k.box(g, (-5, 3, -2.5), (10, 1, 4), "mark")
    for s in (1, -1):
        b = k.bone(f"spine{s}", g, pivot=(s * 6.5, 2, 2), rot=(0, s * 20, 0))
        k.box(b, (s * 6.5 - 0.5, 1.5, 2), (1, 1, 6), "horn")             # spines swept back from its corners
    k.eye((0, -3, -2), name="at_mouth")
    k.eye((2.5, 4.05, -1), rot=(-90, 0, 0))                              # eyes on top of the shield
    k.finish(glow=True)


# ================================================================================================ strider
# A deer: a light body carried high, a slender upright neck, a narrow face, big ears and a white scut of a tail.

def kit_home_strider():
    """A fleet browser, after the first small horses and the ostrich dinosaurs: a light body carried high, a long
    slim neck with a short mane, a small skull and a tufted tail."""
    m = hide("spots", belly_at=0.2, skin="fur")
    k = Kit("home_strider", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (1, 1, 2)), y=8, z0=7)
    k.plane(t[2], (0, -3, 0), (0, 5, 5), ["..mm.", ".mmmd", "mmmmm", ".mmmd", "..mm."], PL)
    g = k.group("hips", (0, 8, 3.5))
    bean(k, g, (-3.5, -3.5, -3.5), (7, 7, 7))
    g = k.group("chest", (0, 9, -3.5))
    bean(k, g, (-4, -4, -3.5), (8, 8, 7))
    g = k.group("neck", (0, 14, -7))
    k.box(g, (-2, -2.5, -4), (4, 5, 9))
    k.box(g, (-1.5, -3.2, -3), (3, 1, 6), "belly")
    k.plane(g, (0, 2.5, -4), (0, 3, 9), ["m.m..m.m.", "mm.mmmm.m", "dmmmdmmmd"], PL)   # a short mane
    g = k.group("head", (0, 18, -10))
    bean(k, g, (-3, -2.5, -3), (6, 5, 6))
    k.eye((0, -2.5, -3), name="at_mouth")
    ears(k, g, (2.5, 2.5, 1.5), (2, 4), tilt=30)
    k.eye((4.05, 0.5, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ more bodies
# A second body for each plan, so the home planet is not all reptiles: furred mammals, a primate that walks upright,
# a bird, an amphibian and two insects. Each sits on the same plan as the first and wears the same real parts.

SHAG = ["bbsbbsbbsbbsbb", "bsbbsbbkbsbbsb", "sb.bs.bsb.sb.s", "k..s..k.s..k.."]


def skull(k, at, size=(7, 6, 6), eye=None, top=False):
    """The head every home body ends in: a rounded skull, the place its mouth part goes, and its eyes."""
    g = k.group("head", at)
    w, h, d = size
    bean(k, g, (-w / 2, -h / 2, -d / 2), size)
    k.eye((0, -h / 2 + 1, -d / 2), name="at_mouth")
    if top:
        k.eye((w / 2 - 1.5, h / 2 + 1.05, -1), rot=(-90, 0, 0))
    else:
        k.eye(eye or (w / 2 + 1.05, 0.5, -0.5), rot=(0, -90, 0))
    return g


def kit_home_woolly():
    """A woolly grazer, after the mammoths: a high hump of shoulder under long shaggy hair, small ears and a tufted tail."""
    m = hide("saddle", belly_at=0.3, skin="fur")
    k = Kit("home_woolly", m)
    t = tail(k, ((3, 3, 4), (2, 2, 4), (1, 1, 3)), y=9, z0=11)
    k.plane(t[2], (0, -3, 0), (0, 5, 4), [".ss.", "sbbs", "bbbb", "sbbs", ".ss."], PL)
    g = k.group("hips", (0, 8, 5))
    bean(k, g, (-5, -5, -5), (10, 10, 9))
    for s in (1, -1):
        k.plane(g, (s * 6.1, -8, -5), (0, 4, 14), SHAG, PL)                # a skirt of long hair
    g = k.group("chest", (0, 8, -5))
    bean(k, g, (-6, -6, -4.5), (12, 12, 9))
    k.box(g, (-4, 7, -4), (8, 3, 7))                                     # the hump
    k.box(g, (-3, 10, -3), (6, 1, 5))
    for s in (1, -1):
        k.plane(g, (s * 7.1, -9, -5), (0, 4, 14), SHAG, PL)
    g = k.group("neck", (0, 12, -12))
    k.box(g, (-3, -4, -3.5), (6, 8, 7))
    g = skull(k, (0, 14, -16), (7, 7, 6))
    k.box(g, (-2.5, 3.5, -2), (5, 2, 4))                                 # a domed crown with a top-knot
    k.plane(g, (0, 5.5, -2), (0, 2, 4), ["s.ss", "bsbb"], PL)
    ears(k, g, (3.5, 1, 2), (3, 3), tilt=70)
    k.finish(glow=True)


def kit_home_sabrecat():
    """A great cat, after Smilodon: deep shoulders, a short back and bobbed tail, round ears, a ruff and a spotted coat."""
    m = hide("spots", belly_at=0.3, skin="fur")
    k = Kit("home_sabrecat", m)
    tail(k, ((3, 3, 3), (2, 2, 3), (2, 2, 2)), y=6, z0=12)
    g = k.group("hips", (0, 5.5, 6))
    bean(k, g, (-3.5, -3.5, -5), (7, 7, 10))
    mirror(k, g, (4.5, -3.5, -1), (1, 6, 5))
    g = k.group("chest", (0, 6, -5))
    bean(k, g, (-4.5, -5, -5), (9, 10, 10))
    k.box(g, (-3, 6, -4), (6, 1, 6))
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-3, -3.5, -3), (6, 7, 6))
    g = skull(k, (0, 7.5, -15.5), (7, 6, 6))
    for s in (1, -1):
        k.plane(g, (s * 4.6, -5, -1), (0, 5, 5), ["bbbbb", "bsbbs", "s.bs.", "..s..", "....."], PL)   # a cheek ruff
    ears(k, g, (2.5, 3.5, 1.5), (3, 2), tilt=12)
    k.finish(glow=True)


def kit_home_ape():
    """A knuckle walker, after the great apes: huge shoulders that slope to small hips, a pale chest, a crest of
    hair on a domed skull and ears at its sides. No tail to speak of."""
    def chest_patch(c):
        return c.tag == "skin" and c.group in ("chest", "neck") and c.n[2] < -0.5

    m = over(hide("plain", belly_at=0.35, skin="fur"), lambda c: (c.tone + 0.5, A) if chest_patch(c) else None)
    k = Kit("home_ape", m)
    tail(k, ((2, 2, 1), (1, 1, 1), (1, 1, 1)), y=7, z0=8)
    g = k.group("hips", (0, 8, 4))
    bean(k, g, (-4.5, -4.5, -4), (9, 9, 8))
    g = k.group("chest", (0, 10, -3.5))
    bean(k, g, (-7, -6, -3.5), (14, 12, 7))                              # shoulders twice as wide as the hips
    k.box(g, (-5, 7, -3), (10, 1, 5))
    g = k.group("neck", (0, 9, -8.5))
    k.box(g, (-4, -4, -2.5), (8, 8, 5))
    g = skull(k, (0, 9, -12), (8, 7, 6), eye=(2, 1, -4.05))
    k.eye((2, 1, -4.05))                                                 # eyes that look forward
    k.box(g, (-4.5, 2, -4.5), (9, 2, 2), "mark")                         # a heavy brow
    k.box(g, (-1.5, 4.5, -2), (3, 2, 5))                                 # a crest of hair
    ears(k, g, (4.5, 0, 1), (2, 3), tilt=80)
    k.finish(glow=True)


def kit_home_glypto():
    """A shell walker, after Glyptodon: a great dome of bony rosettes over a furred body, a capped head with small
    ears and a ringed tail."""
    def tex(c, ch):
        if c.tag == "mark":                                              # rosettes: a pale ring round each plate
            u, v = int(math.floor(c.z)) % 3, int(math.floor(c.x if c.n[1] > 0.5 else c.y)) % 3
            return -0.5 if u == 1 and v == 1 else (0.5 if u == 0 or v == 0 else 0)
        return fur_stroke(c) if c.tag in ("skin", "belly") else 0

    m = material(under, None, tex)
    k = Kit("home_glypto", m)
    tail(k, ((5, 4, 4), (4, 3, 4), (2, 2, 4)), tags=("mark", "skin", "mark"), y=6, z0=11)
    for name, z, w in (("hips", 5, 16), ("chest", -5, 17)):
        g = k.group(name, (0, 7, z))
        k.box(g, (-w / 2 + 1, -6, -5), (w - 2, 9, 10))
        k.box(g, (-w / 2, -1, -5.5), (w, 7, 11), "mark")                 # the dome, in three steps
        k.box(g, (-w / 2 + 1.5, 6, -5), (w - 3, 2, 10), "mark")
        k.box(g, (-w / 2 + 4, 8, -4.5), (w - 8, 1, 9), "mark")
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-3, -3.5, -2), (6, 6, 4))
    g = skull(k, (0, 7, -15), (7, 6, 6))
    k.box(g, (-3, 3, -3), (6, 1, 5), "mark")                             # a cap of bone
    ears(k, g, (3.5, 1.5, 2), (2, 2), tilt=60)
    k.finish(glow=True)


def kit_home_newt():
    """A giant newt, after the first amphibians: smooth wet skin in bright spots, feathery gills behind a wide
    flat head, and a tail flattened into a paddle."""
    m = hide("spots", belly_at=0.25, skin="smooth")
    k = Kit("home_newt", m)
    t = tail(k, ((4, 4, 5), (2, 5, 5), (1, 4, 5)), y=4, z0=13)
    k.plane(t[1], (0, 2.5, -2.5), (0, 2, 10), ["mmmmmmmm..", "ammmammmam"], PL)
    g = k.group("hips", (0, 4, 6.5))
    bean(k, g, (-3.5, -3, -6), (7, 6, 12), ends=False)
    k.plane(g, (0, 4, -6), (0, 2, 12), ["m.mm.mm.mm.m", "ammammammamm"], PL)   # a low crest of skin
    g = k.group("chest", (0, 4, -5.5))
    bean(k, g, (-4, -3, -6), (8, 6, 12), ends=False)
    g = k.group("neck", (0, 4, -14))
    k.box(g, (-3.5, -2.5, -3), (7, 5, 6))
    for s in (1, -1):
        for i, ry in enumerate((25, 50, 75)):                            # three feathery gills a side
            b = k.bone(f"whip0g{i}{'r' if s > 0 else 'l'}", g, pivot=(s * 3.5, 1, 1 - i), rot=(0, s * ry, 0))
            k.plane(b, (s * 3.5, -1, 1 - i), (0, 3, 4), ["aaa.", "caaa", "aa.."], PL)
    g = skull(k, (0, 4.5, -19), (8, 5, 6), top=True)
    k.finish(glow=True)


def kit_home_walker():
    """An upright walker, after the first hominids: a furred torso carried straight up, wide shoulders, a pale
    chest, a round head with a brow and ears, and no tail."""
    def chest_patch(c):
        return c.tag == "skin" and c.group in ("chest", "hips") and c.n[2] < -0.5

    m = over(hide("plain", belly_at=0.4, skin="fur"), lambda c: (c.tone + 0.5, A) if chest_patch(c) else None)
    k = Kit("home_walker", m)
    tail(k, ((2, 2, 1), (1, 1, 1), (1, 1, 1)), y=7, z0=6)
    g = k.group("hips", (0, 7, 3))
    bean(k, g, (-3.5, -3.5, -3), (7, 7, 6))
    g = k.group("chest", (0, 9, -3))
    bean(k, g, (-5, -4.5, -3), (10, 9, 6))                               # shoulders
    g = k.group("neck", (0, 14, -5))
    k.box(g, (-2, -3, -2), (4, 6, 4))
    g = skull(k, (0, 17, -7), (7, 7, 6), eye=(2, 0.5, -4.05))
    k.eye((2, 0.5, -4.05))
    k.box(g, (-4, 1.5, -4.5), (8, 2, 2), "mark")                         # a brow
    k.box(g, (-3, 4.5, -2.5), (6, 1, 5))                                 # a cap of hair
    k.plane(g, (0, -2, 3.1), (0, 5, 2), ["bs", "bb", "sb", "b.", "s."], PL)
    ears(k, g, (4.5, -0.5, 0.5), (2, 3), tilt=85)
    k.finish(glow=True)


def kit_home_bounder():
    """A bounder, after the great kangaroos: a pear of a furred body, a small head with ears as long as it is, and
    a heavy tail to balance on."""
    m = hide("plain", belly_at=0.15, skin="fur")
    k = Kit("home_bounder", m)
    t = tail(k, ((5, 5, 3), (4, 4, 3), (3, 3, 3)), y=5, z0=5)
    g = k.group("hips", (0, 6, 2.5))
    bean(k, g, (-5.5, -5, -2.5), (11, 10, 5), ends=False)
    k.box(g, (-4.5, -4, 2.5), (9, 8, 1))
    g = k.group("chest", (0, 7, -2.5))
    bean(k, g, (-4.5, -4.5, -2.5), (9, 9, 5), ends=False)
    g = k.group("neck", (0, 8, -5.5))
    k.box(g, (-3, -3, -1), (6, 6, 2))
    g = skull(k, (0, 9, -8), (6, 6, 6))
    ears(k, g, (2, 3, 1.5), (2, 6), tilt=14)
    k.finish(glow=True)


def kit_home_tallneck():
    """A tall browser, after the giraffes: high shoulders, a long neck with a stiff mane, a patchwork coat, two
    knobbed horns and ears held out sideways."""
    m = hide("patches", belly_at=0.25, skin="fur")
    k = Kit("home_tallneck", m)
    t = tail(k, ((3, 3, 5), (1, 1, 5), (1, 1, 6)), y=8, z0=12)
    k.plane(t[2], (0, -3, 2), (0, 5, 4), [".ss.", "skks", "kkkk", "skks", ".ss."], PL)
    g = k.group("hips", (0, 9, 6))
    bean(k, g, (-5, -5.5, -6), (10, 11, 11))
    g = k.group("chest", (0, 10, -5))
    bean(k, g, (-5.5, -6.5, -5), (11, 13, 10))
    k.box(g, (-3.5, 7.5, -4.5), (7, 2, 6))                               # withers
    g = k.group("neck", (0, 20, -12))
    k.box(g, (-2, -2.5, -9), (4, 5, 18))
    k.box(g, (-3, -3.5, 3), (6, 7, 6))
    k.plane(g, (0, 2.5, -9), (0, 2, 18), ["ksksksksksksksksks", "kkkkkkkkkkkkkkkkkk"], PL)   # a stiff mane
    g = skull(k, (0, 27, -16), (6, 5, 6))
    for s in (1, -1):
        h = k.bone(f"knob{s}", g, pivot=(s * 1.5, 3.5, 1), rot=(-10, 0, -s * 8))
        k.box(h, (s * 1.5 - 0.5, 3.5, 0.5), (1, 3, 1))
        k.box(h, (s * 1.5 - 1, 6.5, 0), (2, 1, 2), "dark")
    ears(k, g, (3.5, 1.5, 2), (3, 2), tilt=80)
    k.finish(glow=True)


def kit_home_otter():
    """A river runner, after the otters: a long supple furred body, a thick tapering tail, a broad flat head with
    whiskers and small round ears."""
    m = hide("plain", belly_at=0.3, skin="fur")
    k = Kit("home_otter", m)
    tail(k, ((5, 4, 5), (4, 3, 5), (2, 2, 5)), y=4, z0=12)
    g = k.group("hips", (0, 4, 6))
    bean(k, g, (-3.5, -3, -5.5), (7, 6, 11), ends=False)
    g = k.group("chest", (0, 4, -5))
    bean(k, g, (-4, -3.5, -5.5), (8, 7, 11), ends=False)
    g = k.group("neck", (0, 4, -12))
    k.box(g, (-3.5, -3, -2.5), (7, 6, 5))
    g = skull(k, (0, 4.5, -16), (7, 5, 6), eye=(2, 1, -4.05))
    k.eye((2, 1, -4.05))
    for s in (1, -1):
        k.plane(g, (s * 4.6, -3, -4), (0, 3, 4), ["h.h.", ".h.h", "h..."], PL)   # whiskers
    ears(k, g, (3, 2.5, 1.5), (2, 2), tilt=40)
    k.finish(glow=True)


def kit_home_beetle():
    """A horn beetle, after the giants of the coal forests: two glossy wing cases split down the middle, a
    plated thorax and a head that carries a forked horn."""
    def tex(c, ch):
        if c.tag == "mark":
            if abs(c.x) < 0.5 and c.n[1] > 0.5:
                return 1.5                                               # the seam between the wing cases
            return -1 if c.n[1] > 0.5 and c.fy == 1 else (0.5 if c.fy == c.fh - 1 else 0)   # a line of shine
        return 0

    m = material(under, None, tex)
    k = Kit("home_beetle", m)
    tail(k, ((3, 2, 2), (2, 1, 1), (1, 1, 1)), tags=("mark", "mark", "mark"), y=3, z0=4)
    g = k.group("hips", (0, 3, 2))
    k.box(g, (-2.5, -2, -2), (5, 3, 4))
    k.box(g, (-3, 0, -2.5), (6, 3, 5), "mark")                           # wing cases
    g = k.group("chest", (0, 3.5, -2))
    k.box(g, (-2.5, -2.5, -2), (5, 3, 4))
    k.box(g, (-3, -0.5, -2), (6, 3, 4), "mark")
    g = k.group("neck", (0, 3.5, -4.5))
    k.box(g, (-2, -2, -1), (4, 4, 2), "mark")
    g = k.group("head", (0, 4, -6.5))
    k.box(g, (-2, -2, -2), (4, 4, 4))
    k.eye((0, -2, -2), name="at_mouth")
    k.eye((2.05, 0.5, -0.5), rot=(0, -90, 0))
    h = k.bone("horn0", g, pivot=(0, 2, -1), rot=(35, 0, 0))             # the horn, forked at its tip
    k.box(h, (-0.5, 2, -1.5), (1, 5, 1), "horn")
    mirror(k, h, (0.5, 6, -1.5), (1, 2, 1), "horn")
    k.finish(glow=True)


def kit_home_ant():
    """A soldier ant, after the giant insects: three parts pinched at two waists (a swollen abdomen, a humped
    thorax, a broad head), a hard shine and elbowed feelers."""
    def tex(c, ch):
        return (-1 if c.n[1] > 0.5 and c.fy == 1 else (0.5 if abs(c.n[1]) < 0.5 and c.fy == c.fh - 1 else 0)) if c.tag in ("skin", "mark") else 0

    m = material(lambda c: False, None, tex)
    k = Kit("home_ant", m)
    t = tail(k, ((7, 6, 3), (5, 4, 2), (2, 2, 2)), tags=("mark", "mark", "horn"), y=6, z0=7)
    g = k.group("hips", (0, 6, 3.5))
    bean(k, g, (-4.5, -4, -3), (9, 8, 7), "mark")                        # the abdomen
    g = k.group("chest", (0, 5, -3))
    k.box(g, (-1.5, -1.5, 1.5), (3, 3, 2))                               # a waist
    bean(k, g, (-3, -2.5, -3), (6, 6, 4))                                # the thorax
    g = k.group("neck", (0, 5, -6.5))
    k.box(g, (-1.5, -1.5, -1), (3, 3, 2))                                # a second waist
    g = k.group("head", (0, 5, -9))
    bean(k, g, (-3.5, -3, -2.5), (7, 6, 5), "mark")
    k.eye((0, -3, -2.5), name="at_mouth")
    k.eye((4.55, 1, 0), rot=(0, -90, 0))
    for s in (1, -1):
        side = "r" if s > 0 else "l"
        a0 = k.bone(f"whip0{side}", g, pivot=(s * 2, 3, -1.5), rot=(40, 0, -s * 20))   # elbowed feelers
        k.box(a0, (s * 2 - 0.5, 3, -2), (1, 4, 1), "dark")
        a1 = k.bone(f"whip1{side}", a0, pivot=(s * 2, 7, -1.5), rot=(60, 0, 0))
        k.box(a1, (s * 2 - 0.5, 7, -2), (1, 4, 1), "dark")
    k.finish(glow=True)


def kit_home_moa():
    """A plume strider, after the moas and ostriches: a round feathered body carried high, a long bare neck, a
    small head with a tuft, and a fountain of tail plumes."""
    m = hide("saddle", belly_at=0.2, skin="feather")
    k = Kit("home_moa", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (1, 1, 2)), y=8, z0=7)
    for i, rz in enumerate((0, 35, -35)):
        b = k.bone(f"plume{i}", t[0], pivot=(0, 1, 0), rot=(-35, 0, rz))
        k.plane(b, (0, 0, 0), (0, 6, 9), ["...mmmm..", ".mmmmdmmm", "mmmdmmmmd", "mmmmmmdm.", ".mmdmmm..", "...mm...."], PL)
    g = k.group("hips", (0, 8, 3.5))
    bean(k, g, (-4, -4, -3.5), (8, 8, 7))
    for s in (1, -1):
        k.plane(g, (s * 5.1, -3, -4), (0, 6, 9), ["mmmmmmm..", "mdmmmmmm.", "mmmmdmmmd", ".mmmmmmmm", "..dmmmmd.", "....mmd.."], PL)   # folded wings
    g = k.group("chest", (0, 9, -3.5))
    bean(k, g, (-4, -4, -3.5), (8, 8, 7))
    g = k.group("neck", (0, 14, -7))
    k.box(g, (-1.5, -2, -4), (3, 4, 9), "belly")                         # a bare neck
    g = skull(k, (0, 18, -10), (5, 5, 5))
    k.plane(g, (0, 3.5, -1), (0, 3, 4), [".m.m", "mmdm", "dmmm"], PL)     # a tuft
    k.finish(glow=True)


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


KITS = [kit_home_grazer, kit_home_tank, kit_home_stalker, kit_home_crawler, kit_home_runner, kit_home_swimmer, kit_home_hopper,
        kit_home_critter, kit_home_longneck, kit_home_brute, kit_home_skitter, kit_home_strider, kit_crownback,
        kit_home_woolly, kit_home_sabrecat, kit_home_ape, kit_home_glypto, kit_home_newt, kit_home_walker, kit_home_bounder,
        kit_home_tallneck, kit_home_otter, kit_home_beetle, kit_home_ant, kit_home_moa]
