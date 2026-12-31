"""The crown of a ruler and what the leader of each kind of empire wears on the head (core/look/KinWear), after the shape of its
headquarters. The cloak they share with lords is cloth, laid by core/anim/Cloak.

Usage: python3 tools/art/redesign/lord_wear.py   (from the repository root)
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from kit import finish  # noqa: E402
from sculpt import Sculpt, ramp, BONE, DARK  # noqa: E402
from kin_wear import cols, TRIBE, WOOD, LEAF  # noqa: E402

GOLD = cols("EBCB78", "CDA24A", "AB7F35", "835C28", "5B3E1E")


def crown():
    """A small plain crown on top of the head: +Y is up, -Z toward the snout."""
    s = Sculpt("kin_ruler_crown", lambda c: ramp(GOLD, c.tone)); k = "socket"
    s.box(k, (-4.5, -2.7, -4.5), (9, 3.5, 9), "gold")
    for x in (-4.6, 2.6):
        for z in (-4.6, 2.6): s.box(k, (x, .4, z), (2, 2.4, 2), "gold")
    s.box(k, (-1, .5, -4.7), (2, 3.3, 2), "gold")
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=64)


IRON = cols("A9ADB4", "7F848D", "5C616B", "41454E", "2A2D34")
PALE = cols("FFFFFF", "EDF1F0", "D3DBDC", "A9B4B8", "7E8A90")
LIGHT = cols("FFFDF0", "FFF3BE", "FFE28A", "F2C45A", "C9973A")
GLASS = cols("F2FDFF", "BDEBFA", "7CCBEA", "4A9CC8", "2F6E9A")
PINK = cols("FFE3EE", "F8B4CF", "EA86B0", "C25F8B", "8E4166")
RED = cols("F59A84", "DB4F43", "B53238", "85222E", "571624")
BLUE = cols("9CC4F5", "4F86DB", "3A64B5", "294788", "1B2F5E")
VIOLET = cols("CFAFF5", "9A67DB", "7547B5", "543288", "38215E")
TEAL = cols("A2EBDD", "4CC4AE", "359A8A", "247065", "184C45")
ORANGE = cols("FFCB91", "F0943C", "CB7025", "965019", "643510")
MATS = dict(gold=GOLD, iron=IRON, pale=PALE, light=LIGHT, glass=GLASS, pink=PINK, red=RED, blue=BLUE, violet=VIOLET, teal=TEAL, orange=ORANGE,
            tribe=TRIBE, wood=WOOD, leaf=LEAF, bone=BONE, dark=DARK)
BEADS = ("red", "orange", "light", "leaf", "teal", "blue", "violet", "pink")


class Wear(Sculpt):
    """Every box is a whole number of pixels each way, about the middle it was given: a part of a pixel would be left clear.
    Each is a hair further out than the last, so that no two have faces in one plane."""

    def box(self, bone, at, size, tag="skin", rot=None, pivot=None, mat=None):
        whole = tuple(max(1, round(v)) for v in size)
        self.hair = getattr(self, "hair", 0) % 23 + 1
        super().box(bone, tuple(at[i] + (size[i] - whole[i]) / 2 + self.hair * .011 for i in range(3)), whole, tag, rot, pivot, mat)


def new(kind):
    return Wear("kin_ruler_" + kind, lambda c: ramp(MATS[c.tag], c.tone))


def done(s):
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=64)


def band(s, tag="gold", high=2.6, gem=None):
    """What holds the rest: a band round the head."""
    s.box("socket", (-4.5, -2.7, -4.5), (9, high, 9), tag)
    if gem: s.box("socket", (-1.2, -2.4, -5.1), (2.4, 2.2, 1), gem)


def ring(s, r, n, at, thick, tag, upright=False, wide=None):
    """A ring of straight pieces: lying flat, or upright and facing ahead. {tag} may be a list, taken by turns."""
    seg = 2 * r * math.tan(math.pi / n) + .25
    for i in range(n):
        a = 360 / n * i
        t = tag if isinstance(tag, str) else tag[i % len(tag)]
        w = wide or thick
        if upright: s.box("socket", (at[0] - seg / 2, at[1] + r - thick / 2, at[2] - w / 2), (seg, thick, w), t, rot=(0, 0, a), pivot=at)
        else: s.box("socket", (at[0] - seg / 2, at[1] - w / 2, at[2] - r - thick / 2), (seg, w, thick), t, rot=(0, a, 0), pivot=at)


def trader():
    """The Port: a wide brass brim hung with coins, and one great coin over the brow."""
    s = new("trader"); k = "socket"
    s.box(k, (-8, -1.2, -5), (16, 1.1, 10), "gold")
    s.box(k, (-5, -1.18, -8), (10, 1.06, 16), "gold")
    s.box(k, (-6.7, -1.16, -6.7), (13.4, 1.02, 13.4), "gold")
    s.box(k, (-4.4, -.2, -4.4), (8.8, 2, 8.8), "tribe")
    s.box(k, (-4, 1.6, -4), (8, 2.6, 8), "gold")
    s.box(k, (-2.6, 4, -2.6), (5.2, 1.4, 5.2), "gold")
    for i, (x, z) in enumerate(((-8, -3), (-8, .2), (-8, 3.4), (8, -3), (8, .2), (8, 3.4))):
        s.box(k, (x - .35, -2.4, z - .3), (.7, 1.3, .6), "dark")
        s.box(k, (x - .3, -4.6, z - 1), (.6, 2.3, 2), "light")
    for x in (-3.6, 3.6):
        s.box(k, (x - .3, -2.2, 7.6), (.6, 1.1, .7), "dark")
        s.box(k, (x - 1, -4.4, 7.65), (2, 2.3, .6), "light")
    s.box(k, (-2, 1, -5.5), (4, 6, 1.1), "light")
    s.box(k, (-3, 2, -5.45), (6, 4, 1), "light")
    s.box(k, (-.8, 2.6, -5.9), (1.6, 2.8, .6), "gold")
    done(s)


def builder():
    """The Works: a tower that is never finished, with its crane and its lamp."""
    s = new("builder"); k = "socket"
    band(s, "iron", 2.6, "tribe")
    for x in (-3.4, 2.4):
        for z in (-3.4, 2.4): s.box(k, (x, -.2, z), (1, 9.4, 1), "orange")
    for y in (2.6, 5.8):
        for z in (-3.3, 2.5): s.box(k, (-3, y, z), (6, .8, .8), "iron")
        for x in (-3.3, 2.5): s.box(k, (x, y - .15, -3), (.8, .8, 6), "iron")
    s.box(k, (-2.2, -.2, -2.2), (4.4, 5, 4.4), "tribe")
    s.box(k, (-4, 9, -4), (8, 1, 8), "iron")
    s.box(k, (-1, 10, .4), (2, 4.4, 2), "orange")
    s.box(k, (-.7, 13, -11), (1.4, 1.3, 17), "orange")
    s.box(k, (-1.3, 12.2, 4.6), (2.6, 2.6, 2.6), "iron")
    s.box(k, (-.25, 9.6, -9.6), (.5, 3.6, .5), "dark")
    s.box(k, (-1, 7.2, -10.4), (2, 2.4, 2), "light")
    done(s)


def scholar():
    """The Lens: a great eye of glass, held up behind the head."""
    s = new("scholar"); k = "socket"
    band(s, "pale", 2.4, "glass")
    s.box(k, (-1, -.6, 1.6), (2, 4, 1.6), "pale")
    at = (0, 11, 2.4)
    ring(s, 7.4, 12, at, 1.7, ["gold", "pale", "pale"], True, 2)
    s.box(k, (-5.4, 7.6, 2.1), (10.8, 6.8, .5), "glass")
    s.box(k, (-3.4, 5.6, 2.12), (6.8, 10.8, .46), "glass")
    s.box(k, (-2, 9, 1.6), (4, 4, 1.4), "blue")
    s.box(k, (-1, 10, 1.2), (2, 2, 2.2), "dark")
    for x in (-9.4, 7.9): s.box(k, (x, 10.2, 1.6), (1.5, 1.6, 1.6), "gold")
    done(s)


def envoy():
    """The Round: a ring with no front, and a bead in it for each of the eight."""
    s = new("envoy"); k = "socket"
    band(s, "pale", 2, "tribe")
    for x, z in ((-4, 0), (4, 0), (0, -4), (0, 4)):
        s.box(k, (x - .4, -.8, z - .4), (.8, 5, .8), "gold", rot=(-z * 5, 0, x * -5), pivot=(x, -.8, z))
    ring(s, 7, 16, (0, 4.4, 0), 1.3, "pale", wide=1.1)
    for i, b in enumerate(BEADS):
        a = math.radians(45 * i + 22.5); x, z = math.sin(a) * 7.1, -math.cos(a) * 7.1
        s.box(k, (x - 1.2, 3.6, z - 1.2), (2.4, 2.6, 2.4), b)
    done(s)


def warlike():
    """The Keep: an iron helm, and its two horns."""
    s = new("warlike"); k = "socket"
    s.box(k, (-5, -3.4, -5), (10, 3.4, 10), "iron")
    s.box(k, (-4.2, 0, -4.2), (8.4, 1.8, 8.4), "iron")
    s.box(k, (-.9, 1, -5.6), (1.8, 2.6, 10.6), "tribe")
    s.box(k, (-1, -3.6, -5.8), (2, 4, 1), "gold")
    s.box(k, (-.6, 1.6, -6.2), (1.2, 4.4, 1.2), "iron")
    for d in (-1, 1):
        s.box(k, (d * 5.4 - 1.6, -2.6, -1.8), (3.2, 3.4, 3.6), "gold")
        x, y = d * 6, -1
        s.bone(f"horn{d}", k, (x, y, 0), (0, 0, d * -62))
        s.box(f"horn{d}", (x - 1.5, y, -1.5), (3, 5, 3), "dark")
        s.bone(f"mid{d}", f"horn{d}", (x, y + 4.4, 0), (-6, 0, d * 38))
        s.box(f"mid{d}", (x - 1, y + 4, -1), (2, 6, 2), "bone")
        s.bone(f"tip{d}", f"mid{d}", (x, y + 9.6, 0), (-8, 0, d * 34))
        s.box(f"tip{d}", (x - .5, y + 9.2, -.5), (1, 5, 1), "bone")
    done(s)


def devout():
    """The Sanctuary: one spire, with its halo round it."""
    s = new("devout"); k = "socket"
    band(s, "pale", 2.6, "light")
    s.box(k, (-3.2, -.2, -3.2), (6.4, 2.4, 6.4), "blue")
    s.box(k, (-2.2, 2, -2.2), (4.4, 4.6, 4.4), "pale")
    s.box(k, (-1.4, 6.4, -1.4), (2.8, 5, 2.8), "blue")
    s.box(k, (-.7, 11.2, -.7), (1.4, 5.6, 1.4), "light")
    ring(s, 6.4, 12, (0, 9, 0), 1, "light", wide=.9)
    for x, z in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        s.box(k, (min(x * 6, x * 1.2) - (.25 if x == 0 else 0), 8.8, min(z * 6, z * 1.2) - (.25 if z == 0 else 0)), (4.8 if x else .5, .5, 4.8 if z else .5), "gold")
    done(s)


def warden():
    """The Grove: boughs in leaf and blossom."""
    s = new("warden"); k = "socket"
    band(s, "wood", 2.6)
    for x, z in ((-4.8, -3), (3.4, -4.8), (-1, -5.2), (3.6, 2), (-4.8, 2.4)): s.box(k, (x, -1.4, z), (2.2, 2, 2.2), "leaf")
    s.box(k, (-1.1, -1.8, -5.8), (2.2, 2.2, 1.4), "pink")
    for d in (-1, 1):
        x, y = d * 3, -.6
        s.bone(f"bough{d}", k, (x, y, .5), (8, 0, d * -40))
        s.box(f"bough{d}", (x - 1, y, -.5), (2, 8, 2), "wood")
        s.bone(f"twig{d}", f"bough{d}", (x, y + 4, .5), (-20, 0, d * -44))
        s.box(f"twig{d}", (x - .5, y + 4, 0), (1, 6, 1), "wood")
        s.box(f"twig{d}", (x - 2, y + 9, -1.5), (4, 3, 4), "leaf")
        s.box(f"twig{d}", (x - 1, y + 11.6, -.5), (2, 2, 2), "pink")
        s.bone(f"top{d}", f"bough{d}", (x, y + 7.4, .5), (-8, 0, d * 34))
        s.box(f"top{d}", (x - .5, y + 7, 0), (1, 7, 1), "wood")
        s.box(f"top{d}", (x - 2.5, y + 12, -1.8), (5, 4, 5), "leaf")
        s.box(f"top{d}", (x - 1, y + 15.4, 0), (2, 2, 2), "pink")
        s.box(f"top{d}", (x - 1, y + 13, -2.8), (2, 2, 2), "pink")
    done(s)


def minstrel():
    """The Festival: eleven plumes, spread behind a painted band."""
    s = new("minstrel"); k = "socket"
    band(s, "violet", 2.6, "light")
    for i in range(-2, 3): s.box(k, (i * 1.8 - .7, -.4, -5), (1.4, 1.8, 1.2), "gold")
    colours = ("tribe", "orange", "pink", "teal", "light", "red")
    for i in range(11):
        off = i - 5; high = 13 - abs(off) * .75
        j = f"plume{i}"
        s.bone(j, k, (off * .5, -.4, 2 + .09 * i), (16, 0, off * -15.5))
        t = colours[abs(off)]
        s.box(j, (-.35, 0, -.2), (.7, high - 3, .5), "gold")
        s.box(j, (-1.2, high * .36, -.34), (2.4, high * .5, .68), t)
        s.box(j, (-1.7, high * .62, -.4), (3.4, high * .3, .8), t)
        s.box(j, (-.8, high * .7, -.6), (1.6, 1.8, 1.2), "dark")
    done(s)


if __name__ == "__main__":
    crown()
    for each in (trader, builder, scholar, envoy, warlike, devout, warden, minstrel): each()
