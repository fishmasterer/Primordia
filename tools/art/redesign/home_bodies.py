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
from sculpt import Kit, material, over, mirror, ramp, hash2, scale_rows, GUM, DARK  # noqa: E402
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


def hide(kind, rows=3, belly_at=0.2):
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
        if kind == "rings":                                             # ringed spots high on the sides
            a, b = z // 4, int(math.floor(c.x if top else c.y)) // 4
            u, v = z % 4, int(math.floor(c.x if top else c.y)) % 4
            return hash2(a, b, 5) < 0.45 and (top or c.ly > -1) and (u in (0, 2) or v in (0, 2)) and u < 3 and v < 3 and not (u == 1 and v == 1)
        return False

    def tex(c, ch):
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


# ================================================================================================ grazer
# A deer or a cow: a deep barrel, a sloping neck, a long face with a dark muzzle, and a stripe down its back.

def kit_home_grazer():
    m = hide("saddle", rows=4)
    k = Kit("home_grazer", m)
    t = tail(k, ((3, 3, 4), (2, 2, 4), (1, 1, 4)), y=9, z0=11)
    k.plane(t[2], (0, -4, -1), (0, 9, 8), ["...ag...", "..aaag..", ".aacaaa.", "aaaaacaa", "aacaaaaa", "aaaaacaa", ".aacaaa.", "..aaag..", "...ag..."], PL)   # a tail fan
    g = k.group("hips", (0, 8, 5))
    bean(k, g, (-5, -5, -5), (10, 10, 9))
    g = k.group("chest", (0, 8, -5))
    bean(k, g, (-6, -6, -4.5), (12, 12, 9))
    k.plane(g, (0, 6.5, -5), (0, 6, 15), ["..a...a....a...", ".aa..aa...aa..a", ".aa..aaa..aa.aa", "aaa.aaaa.aaa.aa", "aacaaacaaaacaaa", "aaaaaaaaaaaaaaa"], PL)   # a sail of quills down the back
    g = k.group("neck", (0, 12, -12))
    k.box(g, (-2.5, -3.5, -3.5), (5, 7, 7))                              # a neck far thinner than the barrel
    g = k.group("head", (0, 14, -17))
    bean(k, g, (-3, -2.5, -2.5), (6, 6, 6))                              # a round skull
    k.box(g, (-2, -3.5, -8.5), (4, 4, 5))                                # a face that droops
    k.box(g, (-3, -4.5, -10.5), (6, 2, 3), "mark")                       # to a spade of a lip for cropping
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 0))
    k.box(jaw, (-1, -4.5, -7), (2, 1, 6), "belly", mat=lip(m))
    for s in (1, -1):                                                    # cheek frills in place of ears
        b = k.bone(f"ear_{'r' if s > 0 else 'l'}", g, pivot=(s * 4, 0, 2), rot=(0, s * 35, 0))
        k.plane(b, (s * 4, -4, 2), (0, 8, 6), ["a.....", "aaa...", "acaag.", "aaaaag", "acaag.", "aaa...", "aa....", "a....."], PL)
    k.eye((4.05, 1, 0), rot=(0, -90, 0))
    k.eye((2.05, -1, -6), rot=(0, -90, 0), name="at_eye2")             # four eyes: a second pair down the face
    c0 = k.bone("altA0_crest", g, pivot=(0, 2.5, 0), rot=(-30, 0, 0))    # a tall hollow crest swept back over the neck
    k.box(c0, (-1, 2.5, -1.5), (2, 7, 3), "horn")
    k.plane(c0, (0, 2.5, 1.5), (0, 9, 5), ["aag..", "aaag.", "acaa.", "aaaa.", "aaca.", "aaa..", "aca..", "aa...", "a...."], PL)
    c1 = k.bone("altA1_horns", g)
    for s in (1, -1):
        h = k.bone(f"nub{s}", c1, pivot=(s * 1.5, 2.5, 1), rot=(-45, 0, -s * 18))
        k.box(h, (s * 1.5 - 0.5, 2.5, 0.5), (1, 8, 1), "horn")
        k.box(h, (s * 1.5 - 0.5, 10.5, 0.5), (1, 1, 1), "glow")
    k.finish(glow=True)


# ================================================================================================ tank
# A tortoise or an ankylosaur: a wide low shell of plates over stout sides, a small beaked head and a stub of a tail.

def kit_home_tank():
    def tex(c, ch):
        if c.tag == "mark":
            rim = c.fy in (0, c.fh - 1) or c.fx in (0, c.fw - 1)
            return 1 if rim else (-0.5 if (math.floor(c.x) // 3 + math.floor(c.z) // 3) % 2 == 0 and c.n[1] > 0.5 else 0)
        return 0.5 if c.tag == "skin" and abs(c.n[1]) < 0.5 and int(math.floor(c.z + c.y * 0.5)) % 4 == 0 else 0

    m = material(under, None, tex)
    k = Kit("home_tank", m)
    t = tail(k, ((6, 5, 4), (4, 4, 4), (3, 3, 4)), y=6, z0=11)
    g = k.group("hips", (0, 7, 5))
    k.box(g, (-9, -6, -5), (18, 11, 10))
    k.box(g, (-10, 0, -5.5), (20, 6, 6), "mark")
    k.box(g, (-8.5, 5, -5), (17, 3, 9), "mark")
    k.box(g, (-9, 0, 0.5), (18, 6, 5.5), "mark")
    g = k.group("chest", (0, 7, -5))
    k.box(g, (-9.5, -6, -5), (19, 11, 10))
    k.box(g, (-10.5, 0, -5), (21, 6, 5), "mark")
    k.box(g, (-9, 5.5, -4.5), (18, 4, 9), "mark")
    k.box(g, (-10, 0, 0), (20, 7, 5.5), "mark")
    c0 = k.bone("altB0_studs", g)
    for z in (-3, 2):
        mirror(k, c0, (3, 9.5, z), (2, 2, 2), "horn")
    c1 = k.bone("altB1_ridge", g)
    k.box(c1, (-1, 9.5, -4), (2, 2, 8), "horn")
    k.bone("altB2_smooth", g)
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-4, -4, -2.5), (8, 7, 5))
    k.box(g, (-5, -3, 0), (10, 6, 3), "belly")                           # a collar of loose skin
    g = k.group("head", (0, 8, -16))
    k.box(g, (-4.5, -3.5, -3), (9, 7, 7))
    k.box(g, (-3.5, -3.5, -6.5), (7, 5, 4))
    k.box(g, (-2.5, -2, -7.5), (5, 3, 1), "horn")                        # a beak
    k.box(g, (-4, 3.5, -2), (8, 1, 5), "mark")
    jaw = k.bone("jaw", g, pivot=(0, -3.5, 1))
    k.box(jaw, (-3.5, -5, -6.5), (7, 2, 7), "belly", mat=lip(m))
    k.eye((4.55, 0.8, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ stalker
# A big cat: narrow hips, a deep chest, a long tail with a dark tip, a short broad muzzle and stripes over its back.

def kit_home_stalker():
    m = hide("stripes", rows=3, belly_at=0.3)
    k = Kit("home_stalker", m)
    t = tail(k, ((3, 3, 5), (2, 2, 5), (1, 1, 5)), y=6, z0=12)
    k.plane(t[2], (0, -3, 0), (0, 7, 7), ["....hh.", "..hhhj.", "hhhjjh.", "ghhhhhh", "hhhjjh.", "..hhhj.", "....hh."], PL)   # a tail blade
    g = k.group("hips", (0, 5.5, 6))
    bean(k, g, (-3, -3, -5), (6, 6, 10))                                 # a waist: far narrower than the chest
    mirror(k, g, (4, -3.5, -1), (1, 6, 5))                               # under heavy haunches
    g = k.group("chest", (0, 6, -5))
    bean(k, g, (-4.5, -5, -5), (9, 10, 10))                              # a deep chest
    k.box(g, (-2.5, 6, -3.5), (5, 1, 6))                                 # and a hump of shoulder
    k.plane(g, (0, 6, -5), (0, 5, 16), ["g...g...g...g...", "h...h...h...h...", "hh..hh..hh..hh..", "hhj.hhj.hhj.hhj.", "jhjjjhjjjhjjjhjj"], PL)   # lit spines down the back
    g = k.group("neck", (0, 7, -12))
    k.box(g, (-2.5, -3, -3), (5, 6, 6))
    g = k.group("head", (0, 7.5, -17))
    bean(k, g, (-3.5, -3, -3), (7, 6, 6))                                # a round skull
    k.box(g, (-2, -3, -9), (4, 4, 5))                                    # a blunt muzzle
    k.box(g, (-1.5, 1, -8.5), (3, 1, 4.5))
    k.box(g, (-4, 2.5, -4.5), (8, 2, 3), "mark")                           # a heavy brow
    jaw = k.bone("jaw", g, pivot=(0, -3, 0))
    k.box(jaw, (-2, -4, -8.5), (4, 1, 8), "belly", mat=lip(m))
    mirror(k, jaw, (1, -3, -8.5), (1, 2, 1), "tooth")                    # lower fangs that stand outside the lip
    fang = k.bone("meat_fangs", g)
    mirror(k, fang, (1.5, -6, -8.5), (1, 3, 1), "tooth")                 # and sabres that hang past the jaw
    k.eye((2, 0.5, -4.05))                                               # two big eyes forward
    k.eye((4.55, -0.5, 0.5), rot=(0, -90, 0), name="at_eye2")            # and a pair that watches its flanks
    for i, rz in enumerate((-55, 0, 55)):                                # a fan of quills that stands behind the shield
        b = k.bone(f"quill{i}", g, pivot=(0, 3, 2), rot=(-50, 0, rz))
        k.plane(b, (0, 3, -1), (0, 10, 5), ["..g..", "..a..", ".aaa.", ".aca.", "aaaaa", "aacaa", ".aaa.", ".aca.", "..a..", "..a.."], PL)
    k.finish(glow=True)


# ================================================================================================ crawler
# A lizard: long and low, a wedge of a head, a row of small spines down its back and a thick banded tail.

def kit_home_crawler():
    def marks(c):
        z = int(math.floor(c.z))
        return c.tag == "skin" and c.group != "head" and c.n[1] > -0.5 and z % 6 < 2 and c.ly > 0

    def tex(c, ch):
        return scale_rows(c, 3) * 0.5 if c.tag == "skin" else 0

    m = material(under, marks, tex)
    k = Kit("home_crawler", m)
    t = tail(k, ((5, 4, 5), (4, 3, 5), (2, 2, 5)), y=4, z0=13)
    g = k.group("hips", (0, 4, 6.5))
    k.box(g, (-4, -3, -6), (8, 6, 12))
    k.box(g, (-3, 3, -5.5), (6, 1, 11))
    k.plane(g, (0, 4, -6), (0, 2, 12), ["h..h..h..h..", "jh.jh.jh.jh."], PL)
    g = k.group("chest", (0, 4, -5.5))
    k.box(g, (-4.5, -3, -6), (9, 6, 12))
    k.box(g, (-3.5, 3, -5.5), (7, 1, 11))
    k.plane(g, (0, 4, -6), (0, 3, 12), ["h..h..h..h..", "hh.hh.hh.hh.", "jh.jh.jh.jh."], PL)
    g = k.group("neck", (0, 4, -14))
    k.box(g, (-3, -2.5, -2.5), (6, 5, 5))
    k.box(g, (-2, -3.2, -2), (4, 1, 4), "belly")                         # a dewlap
    g = k.group("head", (0, 4.5, -19))
    k.box(g, (-3.5, -2.5, -3), (7, 5, 6))
    k.box(g, (-2.5, -2.5, -7), (5, 4, 4))
    k.box(g, (-1.5, -2.5, -8), (3, 3, 1))
    mirror(k, g, (2, 2.5, -2), (2, 1, 4), mat=lambda c: (c.tone + 1, B))  # ridges over the eyes
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 2))
    k.box(jaw, (-2.5, -3.5, -7.5), (5, 1, 9), "belly", mat=lip(m))
    for s in (1, -1):
        k.plane(g, (s * 2.6, -3.5, -7), (0, 1, 5), ["h.h.h"], PL)
    k.eye((3.55, 1, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ runner
# A ground bird: a plump body tipped up on its legs, a short neck, a strong beak and a fan of tail feathers.

def kit_home_runner():
    m = hide("rings", rows=3)
    k = Kit("home_runner", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (1, 1, 3)), y=7, z0=6)
    k.plane(t[1], (0, -4, 0), (0, 9, 12), ["......aaaa..", "...aaaaccaa.", ".aaaacaacgca", "aaaaaaaacggc", "aacaaaaacggc", ".aaaacaacgca", "...aaaaccaa.", "......aaaa..", "........a..."], PL)   # one tail fan with a lit eye-spot
    g = k.group("hips", (0, 7, 3))
    bean(k, g, (-3.5, -4, -3), (7, 8, 6))
    g = k.group("chest", (0, 9, -3))
    bean(k, g, (-4, -4.5, -3), (8, 9, 6))
    g = k.group("neck", (0, 14, -5))
    k.box(g, (-1.5, -3.5, -1.5), (3, 7, 3))                              # a thin stalk of a neck
    g = k.group("head", (0, 17, -7))
    bean(k, g, (-2.5, -2.5, -2.5), (5, 5, 5))                            # a round head too big for its neck
    k.box(g, (-1, -2, -7.5), (2, 2, 4), "mark")                          # a probe of a snout
    k.box(g, (-1, -3, -7.5), (2, 1, 1), "mark")                          # that hooks down at the tip
    jaw = k.bone("jaw", g, pivot=(0, -2, -1))
    k.box(jaw, (-0.5, -3, -6), (1, 1, 5), "belly")
    k.eye((3.55, 0.3, 0), rot=(0, -90, 0))
    for s in (1, -1):                                                    # two lit streamers trail from its head
        tendril(k, g, "r" if s > 0 else "l", (s * 1.5, 1.5, 3), (4, 4, 1), ("mark", "mark", "glow"), rot=(-30, s * 20, 0), down=False)
    c0 = k.bone("altA0_crest", g, pivot=(0, 2, 0), rot=(-20, 0, 0))
    k.plane(c0, (0, 2, -2), (0, 8, 8), ["....aag.", "...aaca.", "..aaaaag", ".aacaaa.", ".aaaaca.", "aaaaaa..", "aacaa...", "aaaa...."], PL)   # a tall crest
    c1 = k.bone("altA1_knob", g)
    k.box(c1, (-1, 2, -1), (2, 3, 2), "horn")
    k.box(c1, (-0.5, 5, -0.5), (1, 1, 1), "glow")
    k.finish(glow=True)


# ================================================================================================ swimmer
# An otter or an eel: one smooth line from a flat whiskered head to a tapering tail, with a low fin along its back.

def kit_home_swimmer():
    def marks(c):
        return c.tag == "skin" and c.n[1] > 0.5 and abs(c.lx) < 1.5 and c.group != "head"

    m = material(under, marks)
    k = Kit("home_swimmer", m)
    t = tail(k, ((5, 4, 5), (3, 3, 5), (2, 2, 5)), y=4, z0=12)
    k.plane(t[2], (0, -3, -1), (0, 6, 6), ["..mmm.", ".mmmmd", "mmmmmm", "mmmmmm", ".mmmmd", "..mmm."], PL)
    k.plane(t[0], (0, 2, -2.5), (0, 2, 5), ["m.m.m", "mmmmm"], PL)
    g = k.group("hips", (0, 4, 6))
    k.box(g, (-3.5, -3, -5.5), (7, 6, 11))
    k.plane(g, (0, 3, -5.5), (0, 3, 11), ["...m..m..m.", ".mmmmmmmmmm", "mmmmmmmmmmm"], PL)
    g = k.group("chest", (0, 4, -5))
    k.box(g, (-4, -3.5, -5.5), (8, 7, 11))
    k.box(g, (-3, 3.5, -5), (6, 1, 10))
    g = k.group("neck", (0, 4, -12))
    k.box(g, (-3.5, -3, -2.5), (7, 6, 5))
    g = k.group("head", (0, 4, -17))
    k.box(g, (-3.5, -2.5, -3), (7, 5, 7))
    k.box(g, (-2.5, -2.5, -6), (5, 4, 3), "belly", mat=over(m, lambda c: ramp(DARK, 3) if c.n[2] < -0.5 and c.fy == 0 and 1 <= c.fx <= 3 else None))
    for s in (1, -1):
        k.plane(g, (s * 2.6, -2, -6), (0, 2, 3), ["h.h", ".h."], PL)     # whiskers
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 1))
    k.box(jaw, (-2.5, -3.5, -5.5), (5, 1, 7), "belly", mat=lip(m))
    ears(k, g, (3, 2, 2), (2, 2), tilt=40)
    k.eye((2, 0.8, -2.25))
    k.finish(glow=True)


# ================================================================================================ hopper
# A frog: a round blob that is mostly mouth, two eyes standing up on top of it, and a pale throat that swells.

def kit_home_hopper():
    m = hide("rings", rows=4, belly_at=0.1)
    k = Kit("home_hopper", m)
    tail(k, ((5, 4, 2), (3, 3, 2), (1, 1, 2)), y=5, z0=5)
    g = k.group("hips", (0, 6, 2.5))
    k.box(g, (-6.5, -5.5, -2.5), (13, 11, 5))
    k.box(g, (-5, -4.5, 2.5), (10, 9, 1))
    k.plane(g, (0, 5.5, -3), (0, 4, 8), ["..g...g.", ".aa..aa.", "aaa.aaa.", "acaaacaa"], PL)   # a low lit fin
    g = k.group("chest", (0, 7, -2.5))
    k.box(g, (-6, -5.5, -2.5), (12, 11, 5))
    g = k.group("neck", (0, 8, -5.5))
    k.box(g, (-5, -4, -1), (10, 8, 2))
    k.box(g, (-4, -6, -2), (8, 3, 4), "glow")                            # a throat sac that glows
    g = k.group("head", (0, 9, -8))
    k.box(g, (-6, -3, -3.5), (12, 6, 7))                                 # a head that is all mouth
    for i, (x, h, rz) in enumerate(((3.5, 6, -16), (0, 8, 0), (-3.5, 6, 16))):   # three eyes, each on a stalk
        b = k.bone(f"stalk{i}", g, pivot=(x, 3, -1), rot=(0, 0, rz))
        k.box(b, (x - 0.5, 3, -1.5), (1, h - 2, 1), "mark")
        k.box(b, (x - 1.5, 1 + h, -2.5), (3, 3, 3))
    k.eye((3.5 + 1.6, 3 + 5.2, -3.55))
    k.eye((0, 3 + 7.5, -3.55), name="at_eye2")
    jaw = k.bone("jaw", g, pivot=(0, -3, 2))
    k.box(jaw, (-6, -5, -3.7), (12, 2, 7), "belly", mat=lip(m))
    for x in (4.5, 2.5, 0.5):                                            # teeth that stand up outside its lip
        mirror(k, jaw, (x, -3, -4.2), (1, 2, 1), "tooth")
    for s in (1, -1):                                                    # barbels at the corners of its mouth
        tendril(k, g, "r" if s > 0 else "l", (s * 6, -2, -2), (3, 3, 1), ("mark", "mark", "glow"), rot=(0, 0, s * 25))
    k.finish(glow=True)


# ================================================================================================ critter
# A mouse: a small oval body, a pointed nose, ears as big as its head and a long bare tail.

def kit_home_critter():
    m = material(under, None, furry)
    k = Kit("home_critter", m)
    tail(k, ((2, 2, 3), (1, 1, 3), (1, 1, 3)), tags=("belly", "belly", "glow"), y=3, z0=4)
    g = k.group("hips", (0, 3, 2))
    k.box(g, (-3, -2.5, -2), (6, 5, 4))
    k.box(g, (-2.5, -2, 2), (5, 4, 1))
    g = k.group("chest", (0, 3.5, -2))
    k.box(g, (-3, -3, -2), (6, 6, 4))
    g = k.group("neck", (0, 3.5, -4.5))
    k.box(g, (-2.5, -2.5, -1), (5, 5, 2))
    g = k.group("head", (0, 4, -6.5))
    k.box(g, (-3, -2.5, -2.5), (6, 5, 5))
    k.box(g, (-2, -2.5, -4.5), (4, 3, 2))
    k.box(g, (-1, -1.5, -5.5), (2, 2, 1), "belly")
    k.box(g, (-0.5, -0.5, -5.9), (1, 1, 1), "dark")
    for s in (1, -1):
        k.plane(g, (s * 2.1, -2, -4.5), (0, 2, 3), ["h.h", ".h."], PL)
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 0))
    k.box(jaw, (-1.5, -3.5, -4.5), (3, 1, 4), "belly")
    k.box(jaw, (-0.5, -3, -4.8), (1, 1, 1), "tooth")
    ears(k, g, (2.5, 1.5, 1), (4, 4), tilt=25)
    k.eye((2, 0.3, -1.75))
    k.finish(glow=True)


# ================================================================================================ longneck
# A sauropod: a barrel on four legs, a neck that carries a small blunt head far above it, and a tail like a whip.

def kit_home_longneck():
    def marks(c):
        z = int(math.floor(c.z))
        return c.tag == "skin" and c.n[1] > -0.5 and c.ly > 1 and z % 5 < 2 and c.group != "head"

    def tex(c, ch):
        return 0.5 if c.tag == "skin" and abs(c.n[1]) < 0.5 and int(math.floor(c.z + c.y * 0.5)) % 4 == 0 else 0

    m = material(under, marks, tex)
    k = Kit("home_longneck", m)
    tail(k, ((5, 5, 5), (3, 3, 5), (1, 1, 6)), y=8, z0=12)
    g = k.group("hips", (0, 9, 6))
    k.box(g, (-6.5, -6, -5.5), (13, 12, 11))
    k.box(g, (-5.5, 6, -5), (11, 1, 9))
    k.box(g, (-5, -5, 5.5), (10, 9, 1))
    g = k.group("chest", (0, 10, -5))
    k.box(g, (-6, -5.5, -5.5), (12, 11, 11))
    k.box(g, (-4, -3, -8.5), (8, 8, 4))                                  # where the neck leaves the shoulders
    g = k.group("neck", (0, 20, -12))
    k.box(g, (-2.5, -2.5, -6), (5, 5, 14))
    k.box(g, (-2, -3.2, -5), (4, 1, 11), "belly")
    k.plane(g, (0, 2.5, -6), (0, 2, 12), ["h..h..h..h..", "jh.jh.jh.jh."], PL)
    g = k.group("head", (0, 27, -16))
    k.box(g, (-3, -2.5, -3), (6, 5, 6))
    k.box(g, (-2.5, -2.5, -6.5), (5, 4, 4), mat=nostrils(m, (1, 3), 0))
    k.box(g, (-1.5, 2.5, -2), (3, 1, 3))
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 1))
    k.box(jaw, (-2, -3.5, -6), (4, 1, 7), "belly", mat=lip(m))
    k.eye((3.05, 0.8, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ brute
# A bison: a mountain of a shoulder under a shaggy mane, a small rump, and a broad head carried low with two horns.

def kit_home_brute():
    def marks(c):
        return c.tag == "skin" and c.group in ("chest", "neck") and c.ly > 0            # the dark mane

    m = material(under, marks, furry)
    k = Kit("home_brute", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (1, 1, 3)), y=7, z0=8)
    k.box(t[2], (-1, -1, 1.5), (2, 2, 2), "mark")
    g = k.group("hips", (0, 8, 4))
    k.box(g, (-5.5, -5, -3.5), (11, 10, 7))
    k.box(g, (-4.5, -4, 3.5), (9, 8, 1))
    g = k.group("chest", (0, 10, -3.5))
    k.box(g, (-8, -7, -3.5), (16, 14, 7))
    k.box(g, (-6.5, 7, -3), (13, 3, 6))                                  # the hump
    k.box(g, (-4, 10, -2), (8, 1, 4))
    k.box(g, (-6, -8, -3), (12, 1, 6), "belly")
    for s in (1, -1):
        k.plane(g, (s * 8.2, -10, -3.5), (0, 5, 7), ["mmmmmmm", "mdmmmdm", "m.mdm.m", "..m.d..", "....m.."], PL)   # the mane hangs
    g = k.group("neck", (0, 9, -8.5))
    k.box(g, (-5, -4.5, -1.5), (10, 9, 3))
    k.plane(g, (-5, -8, -1.6), (10, 4, 0), ["mmmmmmmmmm", "mdmmmmmmdm", ".mmdmmdmm.", "..m.mm.m.."], PL)             # a beard
    g = k.group("head", (0, 8, -13))
    k.box(g, (-5, -4, -3.5), (10, 9, 8))
    k.box(g, (-3.5, -4, -7), (7, 6, 4), "belly", mat=nostrils(m, (1, 5)))
    k.box(g, (-5.5, 2, -4), (11, 3, 4), "mark")                          # a woolly brow
    jaw = k.bone("jaw", g, pivot=(0, -4, 1))
    k.box(jaw, (-3, -5.5, -6.5), (6, 2, 7), "belly", mat=lip(m))
    mirror(k, jaw, (2.5, -4.5, -7), (1, 4, 1), "tooth")                   # tusks that stand up past its lip
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", g, pivot=(s * 5, 3, 0), rot=(0, 0, -s * 8))
        k.box(h0, (5 if s > 0 else -8, 2, -1), (3, 2, 2), "horn")
        k.box(h0, (7 if s > 0 else -8, 4, -1), (1, 3, 1), "horn")
    k.eye((5.05, 0.5, -1.5), rot=(0, -90, 0))
    k.finish(glow=True)


# ================================================================================================ skitter
# A spider: a great round abdomen with a mark on it, a small plated body in front and a face of fangs.

def kit_home_skitter():
    def marks(c):
        if c.group != "hips" or c.tag != "skin" or c.n[1] < 0.5:
            return False
        x, z = abs(c.lx), c.lz
        return (x < 1 and abs(z) < 3.5) or (x < 3 - abs(abs(z) - 2.5) and 1 < abs(z) < 4)   # an hourglass

    def tex(c, ch):
        return furry(c, ch) if c.group == "hips" else 0

    m = material(lambda c: c.tag == "skin" and c.n[1] < -0.5, marks, tex)
    k = Kit("home_skitter", m)
    tail(k, ((7, 6, 2), (5, 4, 2), (2, 2, 2)), y=5, z0=7)
    g = k.group("hips", (0, 6, 3.5))
    k.box(g, (-6.5, -5, -4), (13, 10, 8))
    k.box(g, (-5.5, 5, -3.5), (11, 1, 7))
    k.box(g, (-5.5, -4, 4), (11, 8, 1))
    k.box(g, (-7.5, -3, -3), (15, 6, 6))
    g = k.group("chest", (0, 5, -3))
    k.box(g, (-4, -3, -3), (8, 6, 6))
    k.box(g, (-3, 3, -2.5), (6, 1, 5), "mark")
    mirror(k, g, (4, -1, -2.5), (1, 3, 5), "mark")
    g = k.group("neck", (0, 5, -6.5))
    k.box(g, (-3, -2.5, -1), (6, 5, 2))
    g = k.group("head", (0, 5, -9))
    k.box(g, (-3.5, -3, -2.5), (7, 6, 5))
    k.box(g, (-2.5, 3, -2), (5, 1, 3), "mark")
    k.box(g, (-2.5, -2.5, -3.5), (5, 3, 1), "belly")
    for s in (1, -1):
        j = k.bone(f"pinch{s}", g, pivot=(s * 1.5, -2.5, -3), rot=(8, s * 6, 0))
        k.box(j, (s * 1.5 - 1, -5, -4), (2, 3, 2), "mark")
        k.box(j, (s * 1.5 - 0.5, -7, -3.5), (1, 2, 1), "tooth")
    k.eye((2, 1, -1.75))
    k.finish(glow=True)


# ================================================================================================ strider
# A deer: a light body carried high, a slender upright neck, a narrow face, big ears and a white scut of a tail.

def kit_home_strider():
    def tex(c, ch):
        if ch == B and c.tag == "skin" and c.group == "hips" and abs(c.n[0]) > 0.5:
            a, b = math.floor(c.z), math.floor(c.y)
            return -1 if hash2(a // 2, b // 2, 4) < 0.2 and c.ly > -1 else 0   # fawn spots on the haunch
        return furry(c, ch)

    m = material(under, None, tex)
    k = Kit("home_strider", m)
    t = tail(k, ((3, 3, 3), (2, 2, 3), (2, 2, 2)), tags=("skin", "belly", "belly"), y=8, z0=7)
    g = k.group("hips", (0, 8, 3.5))
    k.box(g, (-4, -4, -3.5), (8, 8, 7))
    k.box(g, (-3, -3, 3.5), (6, 6, 1), "belly")
    g = k.group("chest", (0, 9, -3.5))
    k.box(g, (-4.5, -4.5, -3.5), (9, 9, 7))
    k.box(g, (-3, -3, -5), (6, 7, 2))
    g = k.group("neck", (0, 14, -7))
    k.box(g, (-2.5, -2.5, -4), (5, 5, 9))
    k.box(g, (-2, -3.2, -3), (4, 1, 6), "belly")
    g = k.group("head", (0, 18, -10))
    k.box(g, (-3, -3, -3), (6, 6, 6))
    k.box(g, (-2, -3, -7), (4, 4, 4))
    k.box(g, (-2, -3, -8), (4, 3, 1), "mark")
    for s in (1, -1):
        w0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", g, pivot=(s * 1.5, -3, -7), rot=(20, 0, s * 20))
        k.box(w0, (s * 1.5 - 0.5, -7, -7.5), (1, 4, 1), "mark")           # feelers at the lips
        k.box(w0, (s * 1.5 - 0.5, -8, -7.5), (1, 1, 1), "glow")
    jaw = k.bone("jaw", g, pivot=(0, -3, 0))
    k.box(jaw, (-1.5, -4, -7), (3, 1, 6), "belly", mat=lip(m))
    ears(k, g, (3, 2, 2), (3, 5), tilt=35)
    k.eye((3.05, 0.8, -1), rot=(0, -90, 0))
    c0 = k.bone("altA0_antlers", g)
    for s in (1, -1):
        h0 = k.bone(f"antler{s}", c0, pivot=(s * 1.5, 3, 1), rot=(-10, 0, -s * 16))
        k.box(h0, (s * 1.5 - 0.5, 3, 0.5), (1, 5, 1), "horn")
        k.box(h0, (s * 1.5 - 0.5, 5, -1.5), (1, 1, 2), "horn")
        k.box(h0, (s * 1.5 - 0.5 + s, 7, 0.5), (1, 2, 1), "tooth")
    k.bone("altA1_bare", g)
    k.finish(glow=True)


# ================================================================================================ crownback
# A new creature, drawn whole: a tall grazer of another world that carries a lit sail down its back like a crown,
# four eyes on a long drooping face, swept horns with burning tips, a frilled throat and a lantern fan for a tail.

def sail(heights, tall):
    """Rows for a sail: a bone ray every third pixel, lit at its tip, with a banded web between the rays."""
    rows = []
    for r in range(tall):
        up = tall - r
        row = ""
        for i, h in enumerate(heights):
            ray = i % 4 == 0
            if up > h + (1 if ray else 0):
                row += "."
            elif ray:
                row += "g" if up >= h else "j"
            elif up == h:
                row += "g" if h > 6 and i % 4 == 2 else "d"
            else:
                row += "a" if (up + i // 4) % 5 == 0 else ("l" if up > h * 0.6 else "m")
        rows.append(row)
    return rows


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
        kit_home_critter, kit_home_longneck, kit_home_brute, kit_home_skitter, kit_home_strider, kit_crownback]
