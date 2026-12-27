"""What lords and rulers wear: few, large, plain pieces in quiet colours. Seated by core/look/KinWear as what a tribe's people wear is.

A part stands on the hide: +Y is outward, -Z toward the head. The side's colour is painted in the four greens that
core/look/TroopParts.side swaps for whoever wears it, and hair and horn take the animal's own colours.

Usage: python3 tools/art/redesign/lord_wear.py   (from the repository root)
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from kit import finish, BASE  # noqa: E402
from sculpt import Sculpt, ramp, hash2, BONE  # noqa: E402
from kin_wear import cols, TRIBE  # noqa: E402

IRON = cols("A9B1B4", "878F94", "6C757B", "535B62", "3C434A")
GOLD = cols("EBCB78", "CDA24A", "AB7F35", "835C28", "5B3E1E")
FUR = cols("8C7762", "6E5A49", "574639", "42352C", "2F2621")
PALE = cols("EEE9DD", "DAD3C4", "BFB6A5", "9C9383", "7A7265")


def mat(c):
    t, tag = c.tone, c.tag
    a = math.floor(c.lz if abs(c.n[0]) > .5 else c.lx)
    b = math.floor(c.ly if abs(c.n[1]) < .5 else c.lz)
    lock = 0.6 if hash2(a, (b + int(hash2(a, 9) * 4)) // 4, 3) < .28 else 0
    if tag == "fur": return ramp(FUR, t + lock)
    if tag == "pale": return ramp(PALE, t + lock)
    if tag == "mane": return (min(4, t + 1.2 + lock), BASE)
    if tag == "iron": return ramp(IRON, t - (0.8 if c.fy == 0 and c.fh > 2 else 0) + (0.4 if hash2(a // 3, b // 3, 5) < .14 else 0))
    if tag == "horn": return ramp(BONE, t + 0.8 + (0.5 if b % 4 == 0 else 0))
    if tag == "tip": return ramp(BONE, t - 0.4)
    if tag == "cloth": return ramp(TRIBE, t + 1 + (0.8 if (a + 40) % 6 == 0 and abs(c.n[1]) > .5 else 0))
    if tag == "side": return ramp(TRIBE, t)
    return ramp(GOLD, t)


def new(name): return Sculpt("kin_" + name, mat)


def done(s):
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=64)


def collar(name, fur):
    """A thick roll of fur over the shoulders."""
    s = new(name); k = "socket"
    s.box(k, (-7, -2, -3.5), (14, 5, 7.5), fur)
    for x in (-9.8, 5.8): s.box(k, (x, -7, -3), (4, 8, 6.6), fur)
    done(s)


def cape(name, rim, long):
    """A heavy plain cloak from the shoulders over the back, falling behind."""
    s = new(name); k = "socket"
    s.box(k, (-8, -.8, -5), (16, 3.8, long + 3), "cloth")
    for d in (-1, 1): s.box(k, (-9 if d < 0 else 7, -6.8, -4.6), (2, 9.2, long + 2.2), "cloth", rot=(0, 0, d * 8), pivot=(d * 8, 1, 0))
    z = long - 2.8
    s.bone("fall", k, (0, 2, z), (46, 0, 0))
    s.box("fall", (-7.9, .9, z), (15.8, 1.9, 10), "cloth")
    s.box("fall", (-8, .8, z + 10), (16, 2.1, 1.8), rim)
    done(s)


def crown():
    """A small plain crown on top of the head."""
    s = new("ruler_crown"); k = "socket"
    s.box(k, (-4.5, -1.5, -4.5), (9, 3.5, 9), "gold")
    for x in (-4.6, 2.6):
        for z in (-4.6, 2.6): s.box(k, (x, 1.6, z), (2, 2.4, 2), "gold")
    s.box(k, (-1, 1.7, -4.7), (2, 3.3, 2), "gold")
    done(s)


def mane(name, hair):
    """Long hair over the neck and shoulders."""
    s = new(name); k = "socket"
    s.box(k, (-5, -2, -7), (10, 5.4, 15), hair)
    s.box(k, (-3, 2.6, -8.5), (6, 3, 13), hair)
    for x in (-8.4, 4): s.box(k, (x, -5, -6), (4.4, 6.4, 11), hair)
    for x in (-8, 4.4): s.box(k, (x, -9, -5), (3.6, 5, 8), hair)
    done(s)


def horns(name, cap):
    """A pair of great horns, out and then up."""
    s = new(name); k = "socket"
    s.box(k, (-4, -3.6, -2), (8, 3, 4), "horn")
    for d in (-1, 1):
        a, b = f"out{d}", f"up{d}"
        s.bone(a, k, (d * 3.6, -2.2, 0), (0, d * -10, d * 16))
        s.box(a, (3.4 if d > 0 else -10.4, -3.8, -1.8), (7, 3.4, 3.6), "horn")
        s.bone(b, a, (d * 9.4, -2.2, 0), (16, 0, d * -10))
        s.box(b, (d * 9.4 - 1.4, -3.2, -1.5), (2.8, 7, 3), "horn")
        s.box(b, (d * 9.4 - .9, 3.4, -1), (1.8, 4.4, 2), cap)
    done(s)


if __name__ == "__main__":
    collar("lord_collar", "fur"), collar("ruler_collar", "pale"), crown()
    cape("lord_cape", "cloth", 20), cape("ruler_cape", "gold", 23)
    mane("lord_mane", "mane"), mane("ruler_mane", "pale")
    horns("lord_horns", "tip"), horns("ruler_horns", "gold")
