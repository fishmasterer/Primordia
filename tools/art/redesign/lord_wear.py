"""What lords and rulers wear over their cloak and plate: a crested helm or a crown, shoulder plates, a fur collar, the train of
a cloak and, for a ruler, a gold sun behind the shoulders. Seated by core/look/KinWear as what a tribe's people wear is.

A part stands on the hide: +Y is outward, -Z toward the head. Iron is a lord's and gold a ruler's; the side's colour is painted in
the four greens that core/look/TroopParts.side swaps for whoever wears it.

Usage: python3 tools/art/redesign/lord_wear.py   (from the repository root)
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from kit import finish  # noqa: E402
from sculpt import Sculpt, ramp, hash2  # noqa: E402
from kin_wear import cols, TRIBE  # noqa: E402

IRON = cols("EDF1F2", "C3CCD1", "93A0A8", "66727C", "434C56")
GOLD = cols("FFF3A8", "FAD64A", "DFA526", "A96D1A", "6E4212")
WOLF = cols("A39A92", "7D746E", "5E5652", "433D3C", "2C2829")
ERMINE = cols("FFFFFF", "F2EEE4", "D9D3C6", "B3AB9E", "8A8278")
GEM = cols("FFFFFF", "FF8C7A", "DC2F3C", "9A1730", "5E0E24")
MATS = dict(iron=IRON, gold=GOLD, tribe=TRIBE, gem=GEM)


def mat(c):
    t, tag = c.tone, c.tag
    a = math.floor(c.lz if abs(c.n[0]) > .5 else c.lx)
    b = math.floor(c.ly if abs(c.n[1]) < .5 else c.lz)
    edge = c.fx in (0, c.fw - 1) or c.fy in (0, c.fh - 1)
    if tag in ("ironplate", "goldplate"):       # a plate with a bright rim, and a dent or two
        m = IRON if tag == "ironplate" else GOLD
        if edge and c.fw > 3 and c.fh > 2: return ramp(m, max(0, t - 1.2))
        return ramp(m, t + (0.8 if hash2(a // 2, b // 2, 5) < .16 else 0.2))
    if tag == "trim":                           # an iron plate edged in gold
        return ramp(GOLD, t) if edge and c.fw > 3 and c.fh > 2 else ramp(IRON, t + 0.2)
    if tag == "crest": return ramp(TRIBE, t + (0.9 if a % 2 else -0.6))
    if tag == "wolf": h = hash2(a, b // 2, 3); return ramp(WOLF, t + (0.9 if h < .3 else -0.9 if h > .75 else 0))
    if tag == "ermine":
        if (a + 40) % 5 == (0 if (b // 4) % 2 else 2) and (b + 40) % 4 < 2: return ramp(WOLF, 4)
        return ramp(ERMINE, t - 0.5 + (0.5 if hash2(a, b // 2, 3) < .25 else 0))
    if tag == "cape":
        return ramp(TRIBE, t + (0.8 if a % 4 == 0 else 0))
    return ramp(MATS[tag], t)


def new(name): return Sculpt("kin_" + name, mat)


def done(s):
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=64)


def helm():
    """A lord's: an iron cap with cheek plates, and a broad brush of the side's colour across it."""
    s = new("lord_helm"); k = "socket"
    s.box(k, (-6.4, -3, -5), (12.8, 5, 10.5), "ironplate")
    s.box(k, (-5, 1.5, -4), (10, 2, 8.5), "ironplate")
    s.box(k, (-7, -2.6, -6), (14, 2.4, 2.4), "gold")
    s.box(k, (-1.2, -3.2, -6.6), (2.4, 5.6, 2), "gold")
    for x in (-7.6, 6): s.box(k, (x, -8.5, -3.4), (1.6, 8, 6.4), "ironplate")
    s.box(k, (-2, 3.2, -1.4), (4, 1.6, 4.4), "gold")
    for x, w, y, h in ((-9.5, 3, 1.6, 5.4), (-6.5, 3, 3.4, 6.2), (-3.5, 7, 4.6, 6.6), (3.5, 3, 3.4, 6.2), (6.5, 3, 1.6, 5.4)):
        s.box(k, (x, y, -.6), (w, h, 3), "crest")
    done(s)


def crown():
    """A ruler's: a gold band with five tall points, the middle one highest, over a cap of the side's colour."""
    s = new("ruler_crown"); k = "socket"
    s.box(k, (-5.4, -2.7, -3.8), (10.8, 5.8, 8.6), "crest")
    s.box(k, (-7, -3, -6), (14, 4, 2.4), "goldplate")
    s.box(k, (-7, -3, 4.4), (14, 4, 2.4), "goldplate")
    for x in (-7.4, 5): s.box(k, (x, -2.9, -5.6), (2.4, 3.8, 12), "goldplate")
    for x in (-7.8, 6.2): s.box(k, (x, -9, -3.4), (1.6, 7, 5), "goldplate")
    for x, w, h in ((-6.8, 2.6, 5), (-4, 2, 7), (-1.5, 3, 10), (2, 2, 7), (4.2, 2.6, 5)):
        s.box(k, (x, .8, -5.8), (w, h, 1.9), "gold")
        s.box(k, (x + w / 2 - .6, .8 + h, -5.5), (1.2, 2, 1.3), "gold")
    for x in (-6.8, 4.4):
        for z in (-1.4, 3): s.box(k, (x, .7, z), (2, 4.4, 2), "gold")
    s.box(k, (-1.5, -2.6, -6.8), (3, 3, 1.4), "gem")
    for x in (-5.4, 3.8): s.box(k, (x, -1.9, -6.6), (1.6, 1.6, 1), "gem")
    done(s)


def pauldron(name, plate, rim):
    """Three plates down the shoulder (+X is down), the topmost turned up at the neck."""
    s = new(name); k = "socket"
    big = 1 if plate == "goldplate" else 0
    s.box(k, (3.6, -1.2, -4.8), (5, 2.6, 9.6), plate)
    s.box(k, (-.6, -.6, -5.8), (5.4, 3.2, 11.6), plate)
    s.box(k, (-5.8, -.2, -6.8), (6.4, 4, 13.6), plate)
    s.box(k, (-7.2, .4, -6.2), (1.8, 6.4 + 2 * big, 12.4), rim)
    s.box(k, (.3, .4, -7.4), (1.2, 3.8, 14.8), rim)
    s.box(k, (-3.9, 3.6, -1.6), (3.2, 1.6, 3.2), rim)
    if big:
        for z in (-5, 0, 4): s.box(k, (-7, 8.6, z - .6), (1.4, 3.2, 2.2), "gold")
    s.box(k, (7.4, -.9, -3.8), (3.4, 1.2, 7.6), "tribe")
    done(s)


def collar(name, fur):
    """Fur laid thick round the neck."""
    s = new(name); k = "socket"
    s.box(k, (-6, -1.6, -3), (12, 4.6, 6), fur)
    s.box(k, (-9.6, -4, -2.7), (4.4, 5.5, 5.5), fur)
    s.box(k, (5.2, -4, -2.7), (4.4, 5.5, 5.5), fur)
    s.box(k, (-11, -8.6, -2.2), (3.4, 6.4, 4.8), fur)
    s.box(k, (7.6, -8.6, -2.2), (3.4, 6.4, 4.8), fur)
    for i, x in enumerate((-7.4, -3.4, .6, 4.4)): s.box(k, (x, 1.4 if abs(x + 1.5) < 4 else -.6, 1.6), (3, 2.6 + i % 2 * .7, 3), fur)
    done(s)


def train(name, rim, long):
    """The cloak past the hips: two lengths of cloth, one each side of the tail."""
    s = new(name); k = "socket"
    s.box(k, (-6.4, -.8, -3), (12.8, 1.4, 4), "cape")
    for side in (-1, 1):
        j = f"fall{side}"; s.bone(j, k, (side * 5, .4, .6), (42, side * 9, side * -10))
        x = 0.4 if side > 0 else -7.4
        s.box(j, (side * 1.2 + (-1 if side > 0 else -6), -.6, 0), (7, 1, long), "cape")
        s.box(j, (side * 1.2 + (-1.3 if side > 0 else -6.3), -.8, long - .2), (7.6, 1.4, 1.8), rim)
        s.box(j, (side * 1.2 + (5.6 if side > 0 else -6.8), -.75, .4), (1.2, 1.3, long), rim)
    done(s)


def sun():
    """A ruler's sign: a gold sun on a short mast behind the shoulders, its middle in the side's colour."""
    s = new("ruler_sun"); k = "socket"
    s.box(k, (-3, -1.5, -1.8), (6, 2.6, 3.6), "goldplate")
    s.box(k, (-1, 1, -.7), (2, 13, 1.4), "gold")
    y = 17
    s.box(k, (-5.5, y - 3.5, -.8), (11, 7, 1.6), "goldplate")
    s.box(k, (-3.5, y - 5.5, -.85), (7, 11, 1.7), "goldplate")
    s.box(k, (-3, y - 3, -1.3), (6, 6, 2.6), "tribe")
    s.box(k, (-1.5, y - 1.5, -1.8), (3, 3, 3.6), "gem")
    for i in range(-3, 6):
        a = i * 30 - 30; long = 5 if i % 2 else 3
        s.box(k, (-1.1, y + 5.8, -.6), (2.2, long, 1.2), "gold", rot=(0, 0, a), pivot=(0, y, 0))
        s.box(k, (-.55, y + 5.8 + long, -.5), (1.1, 2, 1), "gold", rot=(0, 0, a), pivot=(0, y, 0))
    done(s)


if __name__ == "__main__":
    helm(), crown(), sun()
    pauldron("lord_pauldron", "ironplate", "gold"), pauldron("ruler_pauldron", "goldplate", "tribe")
    collar("lord_collar", "wolf"), collar("ruler_collar", "ermine")
    train("lord_train", "gold", 13), train("ruler_train", "ermine", 19)
