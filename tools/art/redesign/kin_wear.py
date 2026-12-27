"""What a tribe's people wear over their paint and cloth: a basket, a spear quiver, tools, a shield, packs, herbs, and the marks
of skill (feathers, a string of teeth). Seated by core/look/KinWear like the parts of a troop's line.

A part stands on the hide: +Y is outward, -Z toward the head. All colours are fixed (straw, hide, bone, wood) but the tribe's own,
which is painted in the four greens that core/look/TroopParts.side swaps for whoever wears it.

Usage: python3 tools/art/redesign/kin_wear.py   (from the repository root)
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from kit import finish  # noqa: E402
from sculpt import Sculpt, ramp, hash2, BONE, DARK  # noqa: E402


def rgb(s): return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def cols(*s): return tuple(rgb(c) for c in s)


STRAW = cols("F0D488", "DDB65E", "BC9040", "8F682C", "664820")
HIDE = cols("B5834F", "95653A", "774C2B", "583620", "3C2417")
WOOD = cols("B98C5C", "9A6F44", "7A5432", "5A3C24", "3F2918")
STONE = cols("B9BDB8", "979C98", "747A78", "555B5C", "3B4043")
LEAF = cols("B4CF63", "8DB04A", "678D3A", "476A31", "2F4B28")
BERRY = cols("F08A6A", "D9483C", "B02A33", "7D1B2C", "551224")
CLOTH = cols("F3EAD2", "DED0AF", "BFAE8A", "97876A", "6E624E")
TRIBE = cols("8CE3BC", "3CBF92", "3CBF92", "1F9C78", "166F61")
MATS = dict(straw=STRAW, hide=HIDE, wood=WOOD, stone=STONE, leaf=LEAF, berry=BERRY, cloth=CLOTH, tribe=TRIBE, bone=BONE, dark=DARK)


def mat(c):
    t, tag = c.tone, c.tag
    a = math.floor(c.lz if abs(c.n[0]) > .5 else c.lx)
    b = math.floor(c.ly if abs(c.n[1]) < .5 else c.lz)
    if tag == "weave":      # over one, under one, with a tribe stripe
        if c.fy in (3, 4) and abs(c.n[1]) < .5 and c.fh > 5: return ramp(TRIBE, 1.2 if (a + b) % 4 < 2 else 3)
        return ramp(STRAW, t + (-0.6 if (a // 2 + b) % 2 else 0.8))
    if tag == "rope": return ramp(STRAW, t + (0.9 if (a + b) % 3 == 0 else -0.2))
    if tag == "bind": return ramp(HIDE, t + (1 if b % 2 else -0.3))
    if tag == "stitch":
        edge = c.fx in (0, c.fw - 1) or c.fy in (0, c.fh - 1)
        return ramp(CLOTH, 1) if edge and (c.fx + c.fy) % 3 == 0 and c.fw > 4 and c.fh > 4 else ramp(HIDE, t + (0.5 if edge else 0) + (0.5 if hash2(a // 2, b // 2, 4) < .2 else 0))
    if tag == "roll": return ramp(CLOTH if abs(c.n[0]) > .5 else TRIBE if math.floor(c.lx + 20) % 5 < 2 else CLOTH, t + (0.8 if b % 3 == 0 else 0))
    if tag == "pile": h = hash2(a, b, 7); return ramp(BERRY if h < .45 else LEAF, t - 0.4 + (h * 7 % 1) * 1.2)
    return ramp(MATS[tag], t + (0.5 if hash2(a // 2, b // 3, 11) < .22 else 0))


def new(name):
    return Sculpt("kin_" + name, mat)


def done(s):
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=32)


def basket():
    s = new("basket"); k = "socket"
    s.box(k, (-5.5, -1.5, -5), (11, 2, 10), "hide")
    s.box(k, (-5, 0.5, -4.5), (10, 4, 9), "weave")
    s.box(k, (-5.5, 4.5, -5), (11, 4, 10), "weave")
    s.box(k, (-6, 8.5, -5.5), (12, 1.5, 11), "rope")
    s.box(k, (-4.5, 9, -4), (9, 2.4, 8), "pile")
    for i, (x, z, w) in enumerate(((-3.5, -3, 3), (0.8, -2.2, 3), (-1.6, 0.8, 3), (2, 1.5, 2))):
        s.box(k, (x, 11, z), (w, 1.6 + i % 2, w), "berry" if i % 2 == 0 else "leaf")
    leaf = ["..a..", ".aab.", "aabbb", ".abb.", "..b.."]
    for x, z, y in ((-6.6, -1, -35), (4.4, 2.5, 30)):
        s.plane(k, (x, 9.6, z), (5, 5, 0), leaf, {"a": ramp(LEAF, 0.6), "b": ramp(LEAF, 2.2)}, rot=(0, y, 0), pivot=(x + 2.5, 9.6, z))
    for x in (-6.4, 5.4): s.box(k, (x, -1, -1), (1, 7, 2), "hide")
    done(s)


def quiver():
    s = new("quiver"); k = "socket"
    s.box(k, (-3, -1, -4), (6, 2, 9), "hide")
    s.bone("tube", k, (0, 1.5, 3), (24, 0, 0))
    s.box("tube", (-2.5, 0, -7), (5, 4.5, 12), "stitch")
    s.box("tube", (-3, -.4, -8), (6, 5.3, 2), "tribe")
    s.box("tube", (-3, -.4, 3), (6, 5.3, 1.5), "bind")
    for i, (x, y, l) in enumerate(((-1.6, .6, 9), (0.6, .9, 11), (-.7, 2.7, 10))):
        s.box("tube", (x, y, -8 - l), (1.1, 1.1, l), "wood")
        z = -8 - l
        s.box("tube", (x - .3, y - .3, z - .8), (1.7, 1.7, 1.6), "bind")
        s.box("tube", (x - .7, y + .05, z - 3.4), (2.5, 1, 2.7), "bone")
        s.box("tube", (x - .1, y + .1, z - 5.6), (1.3, .9, 2.3), "bone")
    done(s)


def tools():
    s = new("tools"); k = "socket"
    s.box(k, (-6, -1.2, -3.5), (12, 2.2, 7), "stitch")
    s.box(k, (-7.5, 1, -2.4), (15, 4, 4.8), "roll")
    s.box(k, (-4.4, .8, -2.8), (1.6, 4.6, 5.6), "hide")
    s.box(k, (2.8, .8, -2.8), (1.6, 4.6, 5.6), "hide")
    s.box(k, (-7, 5, -.8), (12, 1.3, 1.3), "wood")         # a mallet lying on the roll
    s.box(k, (4, 4.25, -2.75), (3.6, 3.1, 5.4), "stone")
    s.box(k, (3.5, 4.75, -1.1), (.8, 2, 2), "bind")
    for i in range(4):                                       # a coil of rope behind it
        s.box(k, ((-4.5, 2.9, -4.6, -4.6)[i], (.6, .6, .5, .5)[i], (3.6, 3.6, 3.4, 7.4)[i]), ((1.6, 1.6, 9.2, 9.2)[i], 2, (5.2, 5.2, 1.6, 1.6)[i]), "rope")
    done(s)


def shield():
    s = new("shield"); k = "socket"
    s.box(k, (-1.5, -1.5, -3), (3, 2, 6), "wood")
    pic = {"t": 0}
    # A round shield in eight staves, thick in the middle.
    s.box(k, (-7, .5, -3.9), (14, 1.3, 7.8), "stitch")
    s.box(k, (-3.9, .45, -7), (7.8, 1.42, 14), "stitch")
    s.box(k, (-5.8, .4, -5.8), (11.6, 1.3, 11.6), "hide")
    for x, z, w, d in ((-4, -7.8, 8, 1.4), (-4, 6.4, 8, 1.4), (-7.8, -4, 1.4, 8), (6.4, -4, 1.4, 8)): s.box(k, (x, .2, z), (w, 2.2, d), "bone")
    for sx in (-1, 1):
        for sz in (-1, 1): s.box(k, (sx * 5.6 - 1.1, .3, sz * 5.6 - 2), (2.2, 1.9, 4), "bone", rot=(0, sx * sz * -45, 0), pivot=(sx * 5.6, .3, sz * 5.6))
    s.box(k, (-5.5, 1.6, -1.2), (11, .6, 2.4), "tribe")
    s.box(k, (-1.2, 1.55, -5.5), (2.4, .7, 11), "tribe")
    s.box(k, (-2.5, 1.7, -2.5), (5, 1.6, 5), "bone")
    s.box(k, (-1.4, 3.3, -1.4), (2.8, 1.8, 2.8), "bone")
    s.box(k, (-.6, 5.1, -.6), (1.2, 1.6, 1.2), "bone")
    done(s)


def pack():
    s = new("pack"); k = "socket"
    s.box(k, (-4, -1, -5), (8, 5, 10), "stitch")
    s.box(k, (-4.5, -1.2, -5.5), (2.6, 5.8, 11), "hide")     # the flap, at its upper edge once it hangs
    s.box(k, (-2.2, 3.7, -1.2), (3, 1.1, 2.4), "bone")
    s.box(k, (.6, 3.9, -4), (2, .6, 8), "tribe")
    s.box(k, (3.6, 0, -3.8), (1.6, 3, 3.2), "cloth")
    s.box(k, (3.6, 0, .8), (1.6, 3, 3), "straw")
    done(s)


def bedroll():
    s = new("bedroll"); k = "socket"
    s.box(k, (-6.5, -1, -4), (13, 1.8, 8), "stitch")
    s.box(k, (-8, .8, -2.6), (16, 5, 5.2), "roll")
    s.box(k, (-7.98, 1.4, -3.1), (15.96, 3.8, 6.2), "roll")
    for x in (-5, 3.6): s.box(k, (x, .6, -3.4), (1.4, 5.6, 6.8), "hide")
    s.box(k, (-2.4, 5.4, -2.2), (4.8, 4, 4.4), "straw")      # a jar tied on top
    s.box(k, (-1.6, 9.4, -1.5), (3.2, 1.2, 3), "tribe")
    done(s)


def herbs():
    s = new("herbs"); k = "socket"
    s.box(k, (-3.5, -.8, -5), (2, 1.8, 10), "bind")          # a strap along the flank; everything hangs from it (+X is down)
    for z, w in ((-4.4, 3), (-.6, 3)):
        s.box(k, (-2, .2, z + .6), (2.5, 1.6, 1.6), "bind")
        s.box(k, (.3, 0, z), (4, 2.4, w), "leaf")
        s.box(k, (4.1, .3, z - .4), (3, 1.8, w + .8), "leaf")
    s.box(k, (-2, .2, 3), (3, 1.4, 1.4), "straw")            # a gourd
    s.box(k, (.6, -.2, 2.3), (2.9, 3, 2.8), "straw")
    s.box(k, (3.4, -.6, 1.6), (4.2, 4.2, 4.2), "straw")
    s.box(k, (2.8, -.1, 2.1), (.8, 3.3, 3.3), "tribe")
    done(s)


FEATHER = ["..w..", ".wwt.", "wwqtt", "wwqtt", "wbqbt", "wwqtt", ".wqt.", ".bqb.", "..q..", "..q.."]
LONG = FEATHER[:7] + ["wwqtt", "wbqbt", "wwqtt", ".wqt."] + FEATHER[7:]


def feathers(n):
    s = new(f"feather_{n}"); k = "socket"
    s.box(k, (-1.5, -.8, -1.4), (3, 1.8, 2.8), "bind")
    s.box(k, (-1, .6, -1.9), (2, 1.2, 1), "bone")
    leg = {"w": ramp(CLOTH, 0), "t": ramp(TRIBE, 1.5), "q": ramp(CLOTH, 3), "b": ramp(DARK, 2)}
    for i in range(n):
        j = f"plume{i}"; off = i - (n - 1) / 2
        s.bone(j, k, (0, 0, .4), (-48 + 10 * abs(off), 0, -24 * off))
        s.plane(j, (-.01 * i, .5, -2), (0, 10, 5), FEATHER, leg)
    done(s)


def teeth():
    s = new("teeth"); k = "socket"                           # hangs at the throat: -Z is up the neck, +Y ahead
    for i in range(-3, 4):
        s.box(k, (i * 1.9 - 1, -.6, abs(i) * -1.1 - .6), (2, 1.2 + .06 * (i % 2), 1.4), "bind")
        big = 1.6 if i % 2 == 0 else 1.1
        s.box(k, (i * 1.9 - big / 2, -.4, abs(i) * -1.1 + .7), (big, 1.3, 2.2 if i % 2 == 0 else 1.6), "bone")
        if i % 2 == 0: s.box(k, (i * 1.9 - .4, -.2, abs(i) * -1.1 + 2.8), (.8, .9, 1.4), "bone")
    s.box(k, (-1.1, .7, -.8), (2.2, .8, 1.8), "tribe")
    done(s)


def mantle():
    """A chief's: a fan of long feathers standing up behind the neck, on a collar of bone."""
    s = new("mantle"); k = "socket"
    s.box(k, (-6.5, -1.5, -2), (13, 2.6, 4), "hide")
    for x in range(-6, 6, 2): s.box(k, (x + .2, .8, -2.6), (1.5, 2, 1.6), "bone")
    leg = {"w": ramp(CLOTH, 0), "t": ramp(TRIBE, 1.5), "q": ramp(CLOTH, 3), "b": ramp(DARK, 2)}
    for i in range(9):
        off = (i - 4) * .8; j = f"fan{i}"
        s.bone(j, k, (off * 1.6, 0, .5 + .06 * i), (24, 0, -20 * off))
        s.plane(j, (off * 1.6 - 2.5, .5, .5 + .06 * i), (5, 14 if i % 2 else 10, 0), LONG if i % 2 else FEATHER, leg)
    done(s)


if __name__ == "__main__":
    for f in (basket, quiver, tools, shield, pack, bedroll, herbs, teeth, mantle): f()
    feathers(1), feathers(3)
