"""The sculpted apexes of the planets. See apex_bodies.py for how an apex is drawn; run the same way."""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from sculpt import (Kit, material, over, mirror, ramp, hash2, leg, leg_done, arm, arm_done, limb_material, BONE, GUM, DARK)  # noqa: E402
from apex_bodies import A, B, D, HAIR, ICE, NIGHT, SOOT, barred, curtain, fixed, lit, snow  # noqa: E402

GLOW = lit((0x38, 0x38, 0x38))                                           # drawn in the species' detail colour
EMBER = lit((0xC0, 0x40, 0x10))


def hide(channel, add=0.0, tex=None):
    """A paint of the creature's own, a little darker or lighter."""
    return lambda c: (c.tone + add + (tex(c) if tex else 0), channel)


def grain(c, size=3, chance=0.3, salt=1, by=0.6):
    """Broad flat chips a little darker than the stone around them."""
    return by if hash2(int(c.x + 40) // size, int(c.y + 40) // size, int(c.z + 40) // size, salt) < chance else 0


# ================================================================================================ Stillwarden
# A watchman of dead stone. A roofed shrine of slabs carried high on six stilts, and out in front of it, on a hooked
# neck, a stone cage with one great light inside. That light is its only eye, and it is always turned to you.

def kit_apex_warden():
    stone, dark = hide(B, 0, grain), hide(A, 0, grain)
    k = Kit("apex_warden", stone)
    g = k.group("hips", (0, 5.2, 4.9))
    k.box(g, (-4, -4, -4), (8, 7, 8))
    k.box(g, (-6, 2, -5), (12, 2, 11), mat=dark, rot=(-6, 0, 0), pivot=(0, 3, 0))
    k.box(g, (-4, 4, -4), (8, 2, 8), rot=(-6, 0, 0), pivot=(0, 3, 0))
    k.box(g, (-3, -7, -2), (6, 3, 5), mat=dark)
    k.box(g, (-1.5, -11, -1), (3, 4, 3))
    k.box(g, (-0.5, -14, 0), (1, 3, 1), mat=GLOW)
    g = k.group("chest", (0, 5.3, -1.8))
    k.box(g, (-5, -4, -6), (10, 8, 11))
    for s in (1, -1):                                                   # lit windows, one of them broken
        for z in (-4, 0):
            k.box(g, (s * 4.8 - 0.5, -2, z), (1, 4 if z else 3, 2), mat=GLOW)
            k.box(g, (s * 5.3 - 0.5, -2.6, z + 2), (1, 5, 1), mat=dark)
        k.box(g, (s * 5.3 - 0.5, -2.6, -5), (1, 5, 1), mat=dark)
    # Roofs, each smaller and turned a little, like a cairn somebody stacked and nobody straightened.
    for y, w, d, a, m in ((4, 18, 17, 2, dark), (6, 14, 13, -5, stone), (8, 11, 10, 6, dark), (10, 8, 7, -8, stone), (12.5, 5, 5, 10, dark)):
        k.box(g, (-w / 2, y, -d / 2 - 0.5), (w, 2 if y < 12 else 3, d), mat=m, rot=(0, a * 2, a * 0.6), pivot=(0, y, 0))
    k.box(g, (-1, 15, -1.5), (2, 6, 2), mat=stone, rot=(6, 20, -5), pivot=(0, 15, 0))
    for s in (1, -1):                                                   # upturned eaves
        for z in (-8.5, 6.5):
            k.box(g, (s * 9 - 1, 4.5, z), (2, 4, 2), mat=dark, rot=(0, 0, -s * 16), pivot=(s * 9, 5, z))
    k.box(g, (-4, -6, -5), (8, 2, 9), mat=dark)
    for i, (x, z, h) in enumerate(((-3, -3, 9), (2, 2, 7), (3, -4, 6), (-2, 3, 11))):   # weights on threads beneath it
        k.box(g, (x, -6 - h, z), (1, h, 1), mat=dark)
        k.box(g, (x - 1, -8 - h, z - 1), (3, 3, 3), rot=(0, 30 * i, 0), pivot=(x, 0, z))
    g = k.group("neck", (0, 5.5, -6.3))
    k.box(g, (-1.5, -1, -5), (3, 3, 9), mat=dark)
    for z in (-4, -1, 2):
        k.box(g, (-2.5, -2, z), (5, 5, 1))
    g = k.group("head", (0, 5.5, -12.2))
    k.box(g, (-1.5, 3, -4), (3, 4, 8), mat=dark, rot=(-14, 0, 0), pivot=(0, 3, 4))
    k.box(g, (-5.5, 2, -6), (11, 2, 11), mat=dark, rot=(0, 5, 0), pivot=(0, 2, 0))
    k.box(g, (-4, 4, -4.5), (8, 1, 8), rot=(0, -4, 0), pivot=(0, 2, 0))
    k.box(g, (-4.5, -7, -5), (9, 1, 9), mat=dark)
    k.box(g, (-2.5, -9, -3), (5, 2, 5))
    k.box(g, (-1, -11, -1.5), (2, 2, 2), mat=dark)
    k.box(g, (-3, -6, -3.5), (6, 8, 6), mat=lambda c: ("lit", (0x50, 0x70, 0x78), 255) if abs(c.y - 5.5 + 2) < 2.6 else ("lit", (0x24, 0x50, 0x60), 170))
    k.box(g, (-1, -3.5, -4.3), (2, 3, 1), mat=fixed(DARK, 4))             # the pupil: a tall black keyhole in the light
    k.box(g, (-0.5, -5, -4.4), (1, 6, 1), mat=fixed(DARK, 4))
    for x, z in ((-4.5, -5), (3.5, -5), (-4.5, 3), (3.5, 3)):
        k.box(g, (x, -6, z), (1, 8, 1), mat=stone)
    for s in (1, -1):
        k.box(g, (s * 4 - 0.5, -6, -1), (1, 8, 1), mat=stone)
    k.finish(glow=True)


def leg_apex_pylon():
    """A stilt: two thin shafts of stone and a cap on the knee that stands up past it like a spider's."""
    s = leg("leg_apex_pylon", hide(B, 0, grain), (2, 12, 2), (1, 20, 1))
    s.box("ik_upper", (-1.5, -3, -1.5), (3, 3, 3), mat=hide(A))
    s.box("ik_upper", (-1.5, s.knee + 4, -1.5), (3, 1, 3), mat=hide(A))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -1.5), (3, 3, 3), mat=hide(A, 0, grain))
    s.box("ik_lower", (-0.5, s.knee + 1, -0.5), (1, 5, 1), rot=(12, 0, 0), pivot=(0, s.knee, 0))
    s.box("ik_lower", (-1, s.knee - 9, -1), (2, 1, 2), mat=hide(A))
    s.box("ik_foot", (-0.5, 0, -0.5), (1, 4, 1), mat=hide(A, 1))
    s.box("ik_foot", (-1, 3, -1), (2, 2, 2))
    leg_done(s, 1.7)


# ================================================================================================ Undertow
# The thing the current belongs to. A drowned crocodile as long as a boat with a torn sail, jaws like a trap of
# needles, and on each side one round lidless eye: a thin lit ring with nothing in the middle.

SAIL = {"r": (3.4, A), "w": (1.2, B), "s": (0.4, B), "g": ("lit", (0x1A, 0x58, 0x58), 150), "a": (2, A)}


def sail(w, h, seed, front=0.35):
    """A webbed sail with its spines showing, its edge torn."""
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            t = x / (w - 1)
            top = h * (t / front if t < front else 1 - (t - front) / (1 - front) * 0.75)
            top -= 0 if x % 4 == 0 else 1.5 + 2.5 * hash2(x // 2, seed, 3)
            y = h - r
            row += "." if y > top else ("r" if x % 4 == 0 else ("g" if y > top - 1.2 else ("s" if y < 2 else "w")))
        rows.append(row)
    return rows


def kit_apex_undertow():
    def belly(c):
        return c.tag == "skin" and (c.n[1] < -0.5 or (c.ly < -1.5 and c.group != "head"))

    m = material(belly, lambda c: c.tag == "skin" and c.n[1] > -0.5 and int(c.z + 90 + abs(c.lx) * 0.5) % 8 < 3, None)
    m = barred(m, ((0x1C, 0x26, 0x4A), (0x16, 0x1E, 0x3E), (0x11, 0x17, 0x32), (0x0C, 0x11, 0x26), (0x08, 0x0B, 0x1A)))
    k = Kit("apex_undertow", m)
    pale = hide(A, -0.5)

    def lamps(g, x, y, zs):
        for z in zs:
            mirror(k, g, (x, y, z), (1, 1, 1), mat=GLOW)

    g = k.group("tail3", (0, 6, 47))
    k.box(g, (-1, -1.5, -5), (2, 3, 11))
    k.plane(g, (0, -9, -4), (0, 19, 14), ["...........rr.", ".........rrwr.", ".......rrwwr..", ".....rrwwww...", "...rrwwwwr....", "..rwwwwwr.....", ".rwwwwww......", "rwwwwwr.......", "wwwwww........", "wwwww.........",
                                          "wwwwww........", "rwwwwwr.......", ".rwwwww.......", "..rwwwwr......", "...rrwww......", ".....rrwr.....", ".......rr.....", ".........r....", ".............."], SAIL)
    g = k.group("tail2", (0, 6, 39))
    k.box(g, (-1.5, -2.5, -5), (3, 5, 11))
    k.plane(g, (0, 2.5, -5), (0, 5, 12), sail(12, 5, 9, 0.1), SAIL)
    g = k.group("tail1", (0, 6, 31))
    k.box(g, (-2.5, -3.5, -5), (5, 7, 11))
    k.plane(g, (0, 3.5, -5), (0, 6, 12), sail(12, 6, 8, 0.1), SAIL)
    g = k.group("hips", (0, 6, 14))
    k.box(g, (-4, -5, -9), (8, 9, 19))
    k.box(g, (-3, 4, -9), (6, 1, 17))
    k.plane(g, (0, 4.5, -9), (0, 18, 20), sail(20, 18, 5, 0.1), SAIL)
    lamps(g, 3.6, -1, (-7, -3, 1, 5))
    g = k.group("chest", (0, 6, -8))
    k.box(g, (-5.5, -6, -9), (11, 11, 18))
    k.box(g, (-4, 5, -8), (8, 1, 16))
    k.box(g, (-4, -7, -7), (8, 1, 13), mat=pale)
    k.plane(g, (0, 5.5, -9), (0, 22, 20), sail(20, 22, 2, 0.6), SAIL)
    lamps(g, 5.1, -1, (-6, -2, 2, 6))
    for s in (1, -1):
        for i in range(3):                                              # gill slits
            k.box(g, (s * 5.2 - 0.5, -2, -8.4 + i * 2), (1, 5 - i, 1), mat=fixed(GUM, 3), rot=(14, 0, 0), pivot=(0, 0, -8))
    g = k.group("neck", (0, 7, -24))
    k.box(g, (-4.5, -5, -5), (9, 9, 11))
    k.box(g, (-3, 4, -4), (6, 1, 9))
    g = k.group("head", (0, 7, -34))
    k.box(g, (-4.5, -2, -4), (9, 6, 9))
    k.box(g, (-3.5, -1.5, -10), (7, 4, 7), rot=(5, 0, 0), pivot=(0, 0, -4))
    k.box(g, (-2.5, -1.3, -19), (5, 3, 10), rot=(3, 0, 0), pivot=(0, 0, -10))
    k.box(g, (-3, -1.2, -21.5), (6, 4, 4), rot=(3, 0, 0), pivot=(0, 0, -10))   # the swollen end of its snout
    mirror(k, g, (0.7, 2, -21), (1, 1, 1), mat=fixed(DARK, 3))
    k.box(g, (-1, 3.4, -8), (2, 1, 12), rot=(5, 0, 0), pivot=(0, 0, -4))
    ring = {"o": ("lit", (0x38, 0x38, 0x38), 255), "x": ("fix", DARK[-1]), "i": ("lit", (0x40, 0x90, 0x78), 120)}
    for s in (1, -1):                                                   # the eye: a dark bulge, a lit ring, an empty middle
        k.box(g, (s * 4 - 1, 0.5, -3.5), (2, 5, 5), mat=fixed(DARK, 4))
        k.plane(g, (s * 5.1, 0.5, -3.5), (0, 5, 5), [".ooo.", "oxxxo", "oxxxo", "oxxxo", ".ooo."], ring)
        k.box(g, (s * 4 - 1.5, 5, -4), (3, 1, 6))
        frill = k.bone(f"frill{'r' if s > 0 else 'l'}", g, pivot=(s * 4.4, 0, 1))
        k.plane(frill, (s * 4.4, -6, 1), (0, 10, 7), ["rr.....", "wwrr...", "wwwwrr.", "wwwwwwr", "wwwwwr.", "wwwwr..", "wwwwwr.", "wwwr...", "wwr....", "r......"], SAIL, rot=(0, s * 38, 0), pivot=(s * 4.4, 0, 1))
    needles = ((-20.8, 4, 2.4), (-19, 2, 2.4), (-17, 3, 2), (-15, 2, 2), (-13, 3, 2), (-11, 2, 2.2), (-9, 3, 2.9), (-7, 2, 3))
    for z, h, x in needles:
        mirror(k, g, (x - 0.5, -h - 0.6, z), (1, h, 1), "tooth", rot=(0, 0, 8), pivot=(x, -0.6, z))
    jaw = k.bone("jaw", g, pivot=(0, -1.5, 2), rot=(-15, 0, 0))
    mouth = over(m, lambda c: ramp(GUM, 2) if c.n[1] > 0.5 else (c.tone, A))
    k.box(jaw, (-4, -4, -5), (8, 2, 8), mat=mouth)
    k.box(jaw, (-2, -3.6, -19), (4, 2, 15), mat=mouth)
    k.box(jaw, (-2.5, -3.8, -21), (5, 2, 3), mat=mouth)
    for z, h, x in ((-20, 4, 2.2), (-18, 2, 1.8), (-16, 3, 1.8), (-14, 2, 1.8), (-12, 3, 1.8), (-10, 2, 1.8), (-8, 3, 1.8)):
        mirror(k, jaw, (x - 0.5, -2, z), (1, h, 1), "tooth", rot=(0, 0, -8), pivot=(x, -2, z))
    k.finish(glow=True)


def leg_apex_paddle():
    """Short and bent, ending in a great webbed oar."""
    m = limb_material()
    s = leg("leg_apex_paddle", m, (5, 7, 6), (4, 6, 4))
    s.box("ik_upper", (-3, -5, -3.5), (6, 6, 7))
    s.box("ik_foot", (-2, 0, -2), (4, 3, 5))
    web = ["r..r..r..r..r", "rwwrwwrwwrwwr", "rwwrwwrwwrwwr", ".rwrwwrwwrwr.", ".rwrwwrwwrwr.", ".rwwrwrwrwwr.", "..rwrwrwrwr..", "..rwrwrwrwr..", "...rwrrrwr...", "...rwrrrwr..."]
    s.plane("ik_foot", (-6.5, 0.4, -9), (13, 0, 10), web, SAIL)
    for x in (-6, -3, 0, 3, 6):
        s.box("ik_foot", (x - 0.5, 0, -10.5), (1, 1, 2), "claw")
    leg_done(s, 0.8)


# ================================================================================================ Cinderback
# A volcano that got up and walked. Black basalt steps rise to an open crater, fire shows through every crack, and the
# head is a tortoise's: a hooked beak under a stone hood. Its eyes are not round at all, only two crooked fissures.

BASALT = ((0x6A, 0x5E, 0x5C), (0x4C, 0x43, 0x44), (0x38, 0x31, 0x34), (0x28, 0x23, 0x27), (0x1A, 0x16, 0x1A))


def cracked(c):
    """Basalt, with fire along the seams between its blocks low down on it."""
    if abs(c.n[1]) < 0.5:
        u = int(math.floor(c.x + c.z)) + 60
        v = int(math.floor(c.y)) + 60
        if (u + int(hash2(v // 2, 4) * 3)) % 9 == 0 and hash2(u // 9, v // 4, 7) < 0.6:
            return "lit", (0xC8, 0x48, 0x10), 235
    return ramp(BASALT, c.tone + grain(c))


def kit_apex_cinder():
    rock = fixed(BASALT, 0.3, grain)
    skin = hide(A, 0.4, lambda c: grain(c, 2, 0.35, 5))
    k = Kit("apex_cinder", skin)
    g = k.group("tail3", (0, 8, 31))
    k.box(g, (-1.5, -1, -3), (3, 2, 6), mat=rock)
    k.box(g, (-2.5, -2, 1), (5, 4, 4), mat=cracked, rot=(0, 0, 20), pivot=(0, 0, 0))
    g = k.group("tail2", (0, 8, 25))
    k.box(g, (-2, -2, -3), (4, 4, 6))
    k.box(g, (-1, 2, -1), (2, 2, 3), mat=rock)
    g = k.group("tail1", (0, 9, 19))
    k.box(g, (-3, -3, -4), (6, 6, 8))
    k.box(g, (-1.5, 3, -2), (3, 2, 4), mat=rock)
    g = k.group("hips", (0, 9, 9.4))
    k.box(g, (-8, -6, -7), (16, 9, 15))
    k.box(g, (-10, -1, -8), (20, 6, 17), mat=cracked)
    k.box(g, (-8, 5, -8), (16, 4, 14), mat=cracked, rot=(4, 0, 0), pivot=(0, 5, 0))
    for x, z, h in ((-8, 5, 5), (7, 4, 6), (0, 8, 4)):
        k.box(g, (x - 1.5, 3, z - 1.5), (3, h, 3), mat=rock, rot=(z * 3, 0, -x * 3), pivot=(x, 3, z))
    g = k.group("chest", (0, 9, -3.5))
    k.box(g, (-8, -7, -8), (16, 10, 16))
    k.box(g, (-11, -2, -9), (22, 7, 17), mat=cracked)
    k.box(g, (-9, 5, -7), (18, 5, 16), mat=cracked, rot=(0, 4, 0), pivot=(0, 5, 0))
    k.box(g, (-7, 10, -5), (14, 4, 13), mat=cracked, rot=(0, -5, 0), pivot=(0, 10, 0))
    # The crater: a broken ring of rock with the fire level inside it.
    k.box(g, (-4, 13, -3), (8, 2, 9), mat=lit((0xE0, 0x60, 0x14)))
    for x, z, w, d, h in ((-6, -4, 3, 6, 6), (-6, 2, 3, 6, 4), (3.5, -4, 3, 5, 5), (4, 1, 3, 7, 7), (-3, -5, 7, 3, 5), (-3, 6, 7, 3, 6)):
        k.box(g, (x, 12.5, z), (w, h, d), mat=rock, rot=(z * 1.5, 0, -x * 2), pivot=(x, 13, z))
    flame = {"o": ("lit", (0xF0, 0x90, 0x20), 255), "y": ("lit", (0xFF, 0xE0, 0x90), 255), "r": ("lit", (0xB0, 0x30, 0x08), 210)}
    rows = ["....r....", "..r.r..r.", "..rr..rr.", ".rorr.or.", ".rooororr", "rrooyoor.", "rooyyyoor", "royyyyyor"]
    fire = k.bone("fire", g, pivot=(0, 14, 1))
    k.plane(fire, (-4.5, 14, 1), (9, 8, 0), rows, flame, rot=(0, 45, 0), pivot=(0, 14, 1))
    k.plane(fire, (-4.5, 14, 1), (9, 8, 0), rows, flame, rot=(0, -45, 0), pivot=(0, 14, 1), flip=True)
    for s in (1, -1):                                                   # side vents, and slag that ran from the crater
        k.box(g, (s * 9 - 2, 4, -2), (4, 5, 4), mat=rock, rot=(0, 0, -s * 28), pivot=(s * 9, 4, 0))
        k.box(g, (s * 9 - 1, 8, -1), (2, 2, 2), mat=EMBER, rot=(0, 0, -s * 28), pivot=(s * 9, 4, 0))
        k.box(g, (s * 11 - 1, -5, -6), (2, 8, 4), mat=rock)
        k.box(g, (s * 11 - 1, -3, 1), (2, 6, 5), mat=rock)
    k.box(g, (-1, -1, -9.6), (2, 7, 1), mat=EMBER)
    k.box(g, (1, 3, -7.8), (2, 7, 1), mat=EMBER)
    g = k.group("neck", (0, 9, -12))
    k.box(g, (-4, -4, -6), (8, 8, 10))
    for z in (-5, -2):
        k.box(g, (-4.5, -4.5, z), (9, 9, 1), mat=hide(A, 1.4))
    g = k.group("head", (0, 9, -20))
    k.box(g, (-4.5, -2, -4), (9, 6, 9))
    k.box(g, (-5.5, 3, -5), (11, 3, 10), mat=rock, rot=(7, 0, 0), pivot=(0, 3, 4))   # hood of stone
    k.box(g, (-3.5, 6, -1), (7, 2, 7), mat=rock, rot=(7, 0, 0), pivot=(0, 3, 4))
    k.box(g, (-3.5, -1.5, -8), (7, 5, 5))
    k.box(g, (-2.5, -1.5, -10), (5, 5, 3), mat=rock)
    k.box(g, (-1.5, -4, -11), (3, 6, 2), mat=rock)                         # the hook of its beak
    k.box(g, (-0.5, -5, -10.8), (1, 1, 1), mat=rock)
    mirror(k, g, (3.6, -3, -7.5), (1, 2, 5), mat=rock)
    for s in (1, -1):
        k.box(g, (s * 4.1 - 0.5, -0.5, -4.5), (1, 4, 6), mat=fixed(BASALT, 3))
        k.box(g, (s * 3.1 - 0.5, 0, -7), (1, 3, 3), mat=fixed(BASALT, 3))
        for x, y, z, h, l in ((3.4, 0.4, -6.6, 1, 2), (4.3, 1.0, -4.8, 1, 2), (4.3, 1.8, -3.2, 1, 1), (4.3, 1.2, -2.4, 1, 2), (4.3, 2.0, -0.6, 1, 1), (3.4, -0.5, -5.6, 1, 1)):
            k.box(g, (s * x - 0.5, y, z), (1, h, l), mat=GLOW)
        k.box(g, (s * 5 - 1.5, 4, -3), (3, 5, 3), mat=rock, rot=(24, 0, -s * 24), pivot=(s * 5, 4, -2))
    jaw = k.bone("jaw", g, pivot=(0, -2, 2), rot=(-10, 0, 0))
    k.box(jaw, (-4, -4.2, -6), (8, 2, 9), mat=over(rock, lambda c: ("lit", (0xD0, 0x50, 0x10), 220) if c.n[1] > 0.5 else None))
    k.box(jaw, (-2, -4, -9), (4, 2, 3), mat=rock)
    k.finish(glow=True)


def leg_apex_basalt():
    s = leg("leg_apex_basalt", hide(A, 0.4, lambda c: grain(c, 2, 0.35, 5)), (7, 7, 7), (6, 6, 6))
    rock = fixed(BASALT, 0.3, grain)
    s.box("ik_upper", (-5, -5, -4.5), (9, 6, 9), mat=rock)
    s.box("ik_lower", (-4, s.knee - 2, -4), (8, 4, 7), mat=cracked)
    s.box("ik_foot", (-4.5, 0, -4.5), (9, 4, 9), mat=rock)
    for x in (-4, -1, 2):
        s.box("ik_foot", (x, 0, -6.5), (2, 3, 2), mat=fixed(BASALT, 1.4))
    leg_done(s, 0.9, glow=True)


# ================================================================================================ Old Rime
# The last of a herd that froze. A mammoth like a hill, tusks that curl right round on themselves, a fringe of hair to
# the ground hung with icicles. One eye is small, tired and lit; the other is under a pane of ice.

def kit_apex_rime():
    wool = material(None, None, snow)

    def m(c):                                                           # dark wool, with snow lying on everything flat
        if c.tag == "skin" and c.n[1] > 0.5:
            return ramp(ICE, 0.6 * (hash2(int(c.x + 40) // 2, int(c.z + 40) // 2, 9) < 0.4))
        return wool(c)
    k = Kit("apex_rime", m)
    ice, ivory = fixed(ICE, -0.3), fixed(BONE, 0.3)

    def icicles(g, x, y, zs, seed, along=True):
        for i, z in enumerate(zs):
            h = 3 + int(hash2(i, seed, 2) * 5)
            k.box(g, ((x - 0.5, y - h, z) if along else (z, y - h, x - 0.5)), (1, h, 1), mat=ice)

    g = k.group("tail3", (0, 10, 30))
    k.box(g, (-1, -5, -2), (2, 6, 2))
    curtain(k, g, (-2, -4, -1), 4, 7, 5, legend=HAIR)
    g = k.group("tail2", (0, 11, 25))
    k.box(g, (-1, -2, -3), (2, 3, 6))
    g = k.group("tail1", (0, 12, 19))
    k.box(g, (-2, -2, -4), (4, 4, 7))
    g = k.group("hips", (0, 11, 9.4))
    k.box(g, (-8, -7, -8), (16, 14, 16))
    k.box(g, (-6.5, 7, -8), (13, 2, 13), rot=(-6, 0, 0), pivot=(0, 7, -8))
    for s in (1, -1):
        curtain(k, g, (s * 8.3, 3, -8), 16, 16, 11 + s, True, legend=HAIR)
        curtain(k, g, (s * 8.8, -2, -8), 16, 13, 14 + s, True, legend=HAIR)
        icicles(g, s * 9.2, -10, (-5, -1, 4), 5 + s)
    curtain(k, g, (-7, 3, 8.4), 14, 15, 17, legend=HAIR)
    g = k.group("chest", (0, 13, -3.5))
    k.box(g, (-9, -9, -8), (18, 16, 15))
    k.box(g, (-8, 7, -7), (16, 4, 13))                                    # the shoulder hump
    k.box(g, (-6, 11, -5), (12, 3, 9))
    k.box(g, (-3.5, 14, -3), (7, 1, 5))
    for s in (1, -1):
        curtain(k, g, (s * 9.4, 6, -8), 15, 20, 21 + s, True, legend=HAIR)
        curtain(k, g, (s * 10, -1, -8), 15, 17, 24 + s, True, legend=HAIR)
        curtain(k, g, (s * 8.4, 11, -7), 13, 9, 27 + s, True, legend=HAIR, rot=(0, 0, s * 16), pivot=(s * 8.4, 11, 0))
        icicles(g, s * 10.4, -12, (-6, -3, 1, 5), 8 + s)
    curtain(k, g, (-8, -1, -8.4), 16, 17, 31, legend=HAIR)
    for x, y, z, h, w in ((0, 14, 0, 7, 3), (4, 12, 2, 6, 2), (-4, 12, 1, 5, 2), (-2, 10, 6, 5, 2), (3, 9, 6, 4, 2)):   # old ice on its back
        k.box(g, (x - w / 2, y - 1, z - w / 2), (w, h - 1, w), mat=ice, rot=(18 + z * 3, 0, -x * 5), pivot=(x, y, z))
        k.box(g, (x - 0.5, y + h - 2, z - 0.5), (1, 2, 1), mat=fixed(ICE, -0.8), rot=(18 + z * 3, 0, -x * 5), pivot=(x, y, z))
    g = k.group("neck", (0, 14, -12))
    k.box(g, (-7, -7, -4), (14, 14, 9))
    g = k.group("head", (0, 15, -20))
    k.box(g, (-6, -5, -5), (12, 12, 11))
    k.box(g, (-5, 7, -4), (10, 4, 9))                                     # the high dome of its skull
    k.box(g, (-3.5, 11, -2.5), (7, 2, 6))
    curtain(k, g, (-5, 11, -4.4), 10, 7, 41, legend=HAIR, cut=0.4)
    curtain(k, g, (-3.5, 13, -3), 7, 4, 42, legend=HAIR, cut=0.4)
    face = hide(A, 0.6)
    k.box(g, (-4.5, -4, -6.5), (9, 9, 2), mat=face)
    k.box(g, (-3, -2, -8.5), (6, 6, 3), mat=face)
    for s in (1, -1):
        k.box(g, (s * 4 - 1.5, 3.4, -7.2), (3, 2, 2), mat=hide(A, 1.4), rot=(0, 0, -s * 12), pivot=(s * 4, 4, -7))   # heavy sad lids
        k.box(g, (s * 4 - 1, 1.4, -6.9), (2, 2, 1), mat=fixed(DARK, 3))
        ear = k.bone(f"ear_{'r' if s > 0 else 'l'}", g, pivot=(s * 6, 5, 2), rot=(0, s * 24, s * 8))
        k.box(ear, (s * 9 - 3, -3, 1.5), (6, 8, 1), mat=hide(B, 1.2, lambda c: snow(c, B)))
        curtain(k, ear, (s * 9 - 3, -1, 1.2), 6, 7, 44 + s, legend=HAIR)
        curtain(k, g, (s * 6.3, 2, -5), 9, 13, 47 + s, True, legend=HAIR)
    k.box(g, (3.6, 1.6, -7.2), (1, 1, 1), mat=GLOW)
    k.box(g, (-6.6, 0, -7.6), (4, 5, 2), mat=ice, rot=(0, 0, 9), pivot=(-4, 2, -7))
    k.box(g, (-5.6, -4, -7.4), (1, 4, 1), mat=ice)
    k.box(g, (-7, 3, -7), (2, 4, 4), mat=ice, rot=(0, 0, 14), pivot=(-5, 3, -6))
    seg, at = g, (0, 1, -8)                                               # the trunk, frosted, curling at its tip
    for i, (w, h, a) in enumerate(((5, 6, 10), (4, 5, 6), (4, 5, -4), (3, 4, -26), (2, 4, -40))):
        seg = k.bone(f"trunk{i}", seg, pivot=at, rot=(a, 0, 0))
        k.box(seg, (-w / 2, at[1] - h, at[2] - w / 2), (w, h + 1, w), mat=hide(A, 0.6 + 0.2 * i, lambda c: 0.8 if int(c.y + 60) % 2 else 0))
        at = (0, at[1] - h, at[2])
    for s in (1, -1):                                                   # tusks: out, down, forward, up and back over
        seg, at = g, (s * 4, -3, -6)
        for i, (l, w, rx, ry) in enumerate(((8, 4, -38, -16), (8, 4, 12, 2), (8, 3, 32, 10), (7, 3, 40, 14), (6, 2, 42, 16), (5, 1, 40, 14))):
            if s < 0 and i == 5:
                break
            seg = k.bone(f"tusk{i}{'r' if s > 0 else 'l'}", seg, pivot=at, rot=(rx, s * ry, 0))
            k.box(seg, (at[0] - w / 2, at[1] - w / 2, at[2] - l), (w, w, l + 1), mat=fixed(BONE, 0.9 - i * 0.2))
            at = (at[0], at[1], at[2] - l)
    jaw = k.bone("jaw", g, pivot=(0, -4, 0))
    k.box(jaw, (-3, -7, -6), (6, 3, 7), mat=face)
    curtain(k, jaw, (-3, -6, -6.3), 6, 8, 52, legend=HAIR)
    k.finish(glow=True)


def leg_apex_rime():
    m = limb_material(None, snow)
    s = leg("leg_apex_rime", m, (8, 8, 8), (7, 8, 7))
    s.box("ik_upper", (-4.5, -6, -4.5), (9, 7, 9))
    for x, seed in ((3.8, 1), (-3.8, 2)):
        curtain(s, "ik_lower", (x, s.knee + 1, -4), 8, 8, seed, True, legend=HAIR)
    curtain(s, "ik_lower", (-4, s.knee + 1, -3.9), 8, 8, 3, legend=HAIR)
    s.box("ik_foot", (-4, 0, -4), (8, 4, 8), mat=hide(A, 0.8))
    for x in (-4, -1, 2):
        s.box("ik_foot", (x, 0, -5.2), (2, 2, 1), "claw")
    leg_done(s, 0.95)


# ================================================================================================ Gloamjaw
# A cobra made of fungus. A huge soft cap for a hood, lit gills under it, and a face with no eyes at all: it splits
# four ways into a mouth. The two great staring eyes are painted on the hood, and they are a lie.

CAP = {"c": (2.6, B), "d": (3.4, B), "p": (1, A), "o": ("lit", (0x38, 0x38, 0x38), 255), "x": ("fix", DARK[-1]), "r": (0.8, A), "h": (2, B)}
HOOD = [".....hhhhhh.....", "...hhccccccchh..", "..hcccccccccchh.", ".hccrrrrrrcccch.", ".hcrooooooorcch.", "hccrooxxxoorccch", "hcrooxxxxxoorcch", "hcrooxxxxxoorcch", "hcrooxxxxxoorcch", "hccrooxxxoorccch",
        ".hcrooooooorcch.", ".hccrrrrrrcccch.", ".hccccccccccch..", "..hcdccdccdch...", "..hdccdccdch....", "...hccdccch.....", "....hccch.......", "......hh........"]


def kit_apex_gloam():
    def spots(c):
        return c.tag == "skin" and hash2(int(c.x + 50) // 3, int(c.y + c.z + 90) // 3, 4) < 0.16

    m = barred(material(lambda c: c.tag == "skin" and c.group in ("chest", "neck") and c.n[2] < -0.5, spots), ((0x56, 0x62, 0x3C), (0x43, 0x4E, 0x30), (0x32, 0x3B, 0x26), (0x24, 0x2B, 0x1C), (0x18, 0x1D, 0x14)))
    k = Kit("apex_gloam", m)
    pale, gill = hide(A, 0), lambda c: ("lit", (0x40, 0x58, 0x20), 150) if int(math.floor(c.x + c.z * 0.5)) % 3 == 0 else (c.tone + 1, A)

    def shroom(g, x, y, z, h, w, up=True):
        k.box(g, (x - 0.5, y, z - 0.5), (1, h, 1), mat=pale)
        k.box(g, (x - w / 2, y + h - 1, z - w / 2), (w, 1, w), mat=GLOW)
        k.box(g, (x - w / 2 + 0.5, y + h, z - w / 2 + 0.5), (w - 1, 1, w - 1), mat=hide(A, 1))

    g = k.group("tail3", (0, 5, 26))
    k.box(g, (-1, -1, -4), (2, 2, 8))
    k.box(g, (-2, -2, 3), (4, 4, 4), mat=GLOW)
    k.box(g, (-2.5, 1, 2.5), (5, 2, 5))
    g = k.group("tail2", (0, 5, 20))
    k.box(g, (-2.5, -2.5, -4), (5, 5, 8))
    g = k.group("tail1", (0, 6, 14))
    k.box(g, (-4, -4, -5), (8, 8, 10))
    shroom(g, 2, 4, 1, 3, 4)
    g = k.group("hips", (0, 9, 4))
    k.box(g, (-5.5, -5, -7), (11, 11, 15))
    k.box(g, (-4.5, 6, -5), (9, 1, 11))
    for x, z, h, w in ((-3, 3, 4, 5), (2, -1, 6, 5), (4, 4, 3, 3), (-4, -3, 3, 4)):   # caps growing out of its coil
        shroom(g, x, 6, z, h, w)
    g = k.group("chest", (0, 21, -5), upright=True)
    k.box(g, (-4.5, -8, -4), (9, 17, 8))
    k.box(g, (-5.5, -2, -3), (11, 9, 7))
    for y in (-6, -3, 0, 3, 6):                                         # belly scutes
        k.box(g, (-3.5, y, -4.8), (7, 2, 1), mat=hide(A, 0.4 + (y % 2) * 0.6))
    g = k.group("neck", (0, 29, -9), upright=True)
    k.box(g, (-3, -6, -3), (6, 11, 6))
    k.box(g, (-2.5, -6, -3.8), (5, 11, 1), mat=pale)
    g = k.group("head", (0, 31, -15))
    for s in (1, -1):                                                   # the hood, a wing each side, eyes on its front
        h = k.bone(f"hood{'r' if s > 0 else 'l'}", g, pivot=(s * 2, 0, 5), rot=(0, s * 20, -s * 4))
        k.plane(h, (2 if s > 0 else -18, -12, 5), (16, 18, 0), HOOD, CAP, flip=s < 0)
        k.box(h, (s * 9.5 - 7.5, 5, 4.4), (15, 1, 2))
        k.box(h, (s * 10 - 5, 5.8, 4.4), (10, 1, 2))
    # The cap over its face, gills lit beneath.
    k.box(g, (-8, 3, -8), (16, 1, 15), mat=gill)
    k.box(g, (-8.5, 4, -8.5), (17, 3, 16))
    k.box(g, (-6.5, 7, -6.5), (13, 3, 12))
    k.box(g, (-4, 10, -4), (8, 2, 7))
    for x, z, w in ((-5, -8.8, 3), (3, -8.8, 2), (-8.8, -2, 2), (7.8, 1, 3)):
        k.box(g, (x, 5, z), (w if abs(x) < 6 else 1, 2, 1 if abs(x) < 6 else w), mat=pale)
    for x, z, w in ((-4, -4, 3), (1, 0, 4), (3, -5, 2)):
        k.box(g, (x, 9.4 if abs(x) < 4 else 9.2, z), (w, 1, w), mat=pale)
    k.box(g, (-3.5, -3, -4), (7, 6, 9), mat=pale)
    # A mouth of four petals round a lit throat.
    k.box(g, (-2, -2, -5), (4, 4, 2), mat=GLOW)
    red = over(m, lambda c: ramp(GUM, 1.5 + (hash2(int(c.x + 30), int(c.y + 30), 3) < 0.3)))
    for i, (x, y, rx, ry) in enumerate(((3, 0, 0, -30), (-3, 0, 0, 30), (0, 2.5, -22, 0))):
        b = k.bone(f"petal{i}", g, pivot=(x, y, -4), rot=(rx, ry, 0))
        wide = i == 2
        k.box(b, (x - (2.5 if wide else 0.5), y - (0.5 if wide else 2.5), -10), (5 if wide else 1, 1 if wide else 5, 7), mat=lambda c, w=wide, x=x: ramp(GUM, 1.5) if (c.n[1] < -0.5 if w else c.n[0] * x < 0) else (c.tone, A))
        for q in (-2, 0, 1.5):
            k.box(b, (x + (q if wide else -0.5), y + (-0.5 if wide else q), -12), (1, 1, 2), "tooth")
        for q in (-9, -6.5):
            for t in ((-2.2, 1.4) if wide else (-2.2, 1.6)):
                k.box(b, ((x + t) if wide else x - (1 if x > 0 else 0) * 1.0 - (0.4 if x < 0 else -0.4) * 0, (y - 1.4) if wide else y + t, q), (1, 1, 1), "tooth")
    jaw = k.bone("jaw", g, pivot=(0, -2.5, -4), rot=(-26, 0, 0))
    k.box(jaw, (-2.5, -3.5, -10), (5, 1, 7), mat=over(pale, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else None))
    for q in (-2.2, -0.5, 1.2):
        k.box(jaw, (q, -3.4, -12), (1, 1, 2), "tooth")
    for z in (-9, -6.5):
        mirror(k, jaw, (1.4, -2.6, z), (1, 1, 1), "tooth")
    for s in (1, -1):                                                   # lures on stalks: bending over, a lamp on each
        a = k.bone(f"whip_a{s}", g, pivot=(s * 3, 9, -4), rot=(-24, s * -14, 0))
        k.box(a, (s * 3 - 0.5, 9, -4.5), (1, 8, 1), mat=pale)
        b = k.bone(f"whip_b{s}", a, pivot=(s * 3, 17, -4), rot=(-62, 0, 0))
        k.box(b, (s * 3 - 0.5, 16.5, -4.5), (1, 8, 1), mat=pale)
        c = k.bone(f"whip_c{s}", b, pivot=(s * 3, 24, -4), rot=(-60, 0, 0))
        k.box(c, (s * 3 - 0.5, 23.5, -4.5), (1, 5 if s > 0 else 3, 1), mat=pale)
        t = 28.5 if s > 0 else 26.5
        k.box(c, (s * 3 - 1.5, t, -5.5), (3, 4, 3), mat=GLOW)
        k.box(c, (s * 3 - 2, t - 0.6, -6), (4, 1, 4))
    k.finish(glow=True)


def leg_apex_root():
    """A root that walks: it tapers, and splits into feelers where it meets the ground."""
    s = leg("leg_apex_root", barred(limb_material(lambda c: c.y < -9), ((0x56, 0x62, 0x3C), (0x43, 0x4E, 0x30), (0x32, 0x3B, 0x26), (0x24, 0x2B, 0x1C), (0x18, 0x1D, 0x14))), (4, 8, 4), (3, 8, 3))
    s.box("ik_upper", (-3, -4, -3), (6, 5, 6))
    s.box("ik_lower", (-2, s.knee - 2, -2), (4, 4, 4), mat=hide(A, 1))
    s.box("ik_foot", (-2, 0, -2), (4, 3, 4))
    for a in (-60, -20, 20, 60, 160):
        s.box("ik_foot", (-0.5, 0, -7), (1, 1, 6), mat=hide(A, 0.6), rot=(0, a, 0), pivot=(0, 0, 0))
        s.box("ik_foot", (-1, 0, -4), (2, 2, 3), rot=(0, a, 0), pivot=(0, 0, 0))
    leg_done(s, 0.9)


def arm_apex_feeler():
    s = arm("arm_apex_feeler", limb_material(), (3, 11, 3), (2, 12, 2))
    s.box("ik_upper_plus", (-2, -4, -2), (4, 5, 4))
    s.box("ik_lower_plus", (-1.5, s.elbow - 1.5, -1.5), (3, 3, 3), mat=hide(A, 1))
    w = s.wrist
    for x, z, a in ((-1.5, -1.5, 14), (0.5, -1.5, -14), (-0.5, 0.5, 0)):   # three hooked fingers, a lit pad in the palm
        s.box("hand", (x, w - 6, z), (1, 7, 1), mat=hide(A, 0.6), rot=(-14 if z < 0 else 20, 0, a), pivot=(x, w, z))
        s.box("hand", (x, w - 9, z - 1), (1, 4, 1), "claw", rot=(-30 if z < 0 else 34, 0, a), pivot=(x, w - 4, z))
    s.box("hand", (-1.5, w - 2, -1.5), (3, 2, 3), mat=GLOW)
    arm_done(s, 0.7, glow=True)


# ================================================================================================ Highwing
# A storm with a beak. Two great wings held half open over a deep keel of a chest, a hooked beak, a crown of long
# plumes. Its eyes face front as an owl's do, each a hot disc in a black mask, and it never blinks first.

FEATHER = {"b": (2, B), "l": (1, B), "d": (3.4, B), "w": (0.6, A), "p": (2.4, D), "s": (2, A), "k": ("fix", NIGHT[3])}


def pinions(w, h, seed, tip="k"):
    """A wing's worth of long feathers hanging side by side, each two wide, the outer ones longest."""
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            f = x // 2
            long = h * (0.45 + 0.55 * (f / max(1, w // 2 - 1)) ** 0.7) - (x % 2)
            if r >= long:
                row += "."
            elif r > long - 4:
                row += tip
            elif r < 4:
                row += "l" if (x + r) % 3 else "b"
            elif r < h * 0.36:
                row += "w" if x % 2 else "s"
            else:
                row += "d" if x % 2 else "b"
        rows.append(row)
    return rows


def kit_apex_highwing():
    def belly(c):
        return c.tag == "skin" and (c.n[2] < -0.5 or c.n[1] < -0.5) and c.group in ("chest", "hips")

    def tex(c, ch):                                                     # rows of scalloped feathers, on its underside too
        if abs(c.n[1]) > 0.5:
            return 1.2 if int(c.z + 60 + (int(c.x + 60) % 4 in (1, 2))) % 3 == 0 else 0
        return 0.8 if int(c.y + 60 + (int(c.x + c.z + 60) % 4 in (1, 2))) % 4 == 0 else 0
    m = barred(material(belly, None, tex), NIGHT)
    k = Kit("apex_highwing", m)
    dark = fixed(NIGHT, 0.5)
    g = k.group("tail3", (0, 28, 22))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 3))
    g = k.group("tail2", (0, 28, 18))
    k.box(g, (-1.5, -1, -2), (3, 2, 5))
    g = k.group("tail1", (0, 28, 14))
    k.box(g, (-2.5, -2, -3), (5, 4, 7))
    for i, a in enumerate((-26, -13, 0, 13, 26)):                       # a fan, and two streamers with lit eyes at their ends
        t = k.bone(f"whip_fan{i}", g, pivot=(0, 1, 2), rot=(8, a, 0))
        long = 26 if a else 18
        k.plane(t, (-1.5, 1 + abs(a) * 0.01, 2), (3, 0, long), ["bwb"] * 4 + ["bwd"] * (long - 9) + ["kkk"] * 3 + ([".p.", ".p."] if a in (-26, 26) else ["kkk", ".k."]), FEATHER)
    g = k.group("hips", (0, 28, 7))
    k.box(g, (-4, -5, -6), (8, 9, 12))
    k.box(g, (-3, -6, -5), (6, 1, 8), "belly")
    g = k.group("chest", (0, 33, -5))
    k.box(g, (-5.5, -8, -6), (11, 13, 12))
    k.box(g, (-4, -9, -8), (8, 11, 3), "belly")                            # the keel
    k.box(g, (-2.5, -7, -9.5), (5, 8, 2), "belly")
    for y in (4, 1, -2, -5, -8):
        k.plane(g, (-5, y - 5, -8.6 - y * 0.1), (10, 5, 0), ["wwwwwwwwww", "wswwswwsww", ".sw.sws.w.", ".s..s...s.", "....s....."], FEATHER, rot=(-10, 0, 0), pivot=(0, y, -8.6))
    for s in (1, -1):                                                   # the wings: arm up and out, pinions falling from it
        n = "r" if s > 0 else "l"
        a = k.bone(f"wing_a{n}", g, pivot=(s * 5, 3, -2), rot=(0, s * 8, s * 38))
        x0 = 5 if s > 0 else -19
        k.box(a, (x0, 1.5, -3.5), (14, 3, 3), mat=hide(B, 0.4))
        k.box(a, (s * 7 - 2.5, 1, -4), (5, 4, 4), mat=hide(B, 1))
        rows = pinions(14, 17, 3)
        k.plane(a, (x0, -14, -2), (14, 17, 0), rows, FEATHER, flip=s < 0, rot=(10, 0, 0), pivot=(0, 3, -2))
        b = k.bone(f"wing_b{n}", a, pivot=(s * 19, 3, -2), rot=(0, s * 14, -s * 26))
        x1 = 18.5 if s > 0 else -36.5
        k.box(b, (x1, 1.5, -3.5), (18, 2, 2), mat=hide(B, 0.4))
        k.box(b, (s * 19 - 1.5, 1, -4), (3, 3, 3), "claw")
        k.box(b, (s * 19 - 0.5, 3, -5), (1, 3, 1), "claw", rot=(-24, 0, 0), pivot=(s * 19, 3, -4))
        k.plane(b, (x1, -23, -2), (18, 26, 0), pinions(18, 26, 5), FEATHER, flip=s < 0, rot=(10, 0, 0), pivot=(0, 3, -2))
        k.plane(b, (x1, -9, -2.6), (18, 12, 0), pinions(18, 12, 6, "w"), FEATHER, flip=s < 0, rot=(10, 0, 0), pivot=(0, 3, -2))
    g = k.group("neck", (0, 43, -11))
    k.box(g, (-3, -4, -4), (6, 8, 8))
    for y in (2, -2):
        k.plane(g, (-4.5, y - 6, -4.6), (9, 6, 0), ["wwwwwwwww", "wswwswwsw", "wswwswwsw", "ws.ws.ws.", ".s..s..s.", ".s.....s."], FEATHER, rot=(-14, 0, 0), pivot=(0, y, -4.6))
    g = k.group("head", (0, 51, -14))
    k.box(g, (-4, -3, -4), (8, 7, 8))
    k.box(g, (-4.5, -1, -5), (9, 4, 4), mat=dark)                          # the mask
    disc = {"o": ("lit", (0x50, 0x28, 0x34), 255), "x": ("fix", DARK[-1]), "w": ("lit", (0x90, 0x80, 0x84), 255)}
    for s in (1, -1):
        e = k.bone(f"disc{s}", g, pivot=(s * 2.8, 1, -5), rot=(0, -s * 30, 0))
        k.box(e, (s * 2.9 - 2, -1, -5.6), (4, 4, 2), mat=dark)
        k.plane(e, (s * 2.9 - 2, -1, -5.8), (4, 4, 0), [".oo.", "oxxo", "oxxo", ".oo."], disc)
        k.box(g, (s * 3 - 2.5, 2.6, -7), (5, 1, 6), mat=hide(A, 0), rot=(6, -s * 14, s * 20), pivot=(s * 1, 3, -5))   # brows like blades
        k.plane(g, (s * 4.2, 0, -3), (0, 8, 10), ["........ww", "......wwkk", "....wwwkk.", "..wwwwk...", "wwwwwk....", "wwwwk.....", "wwwk......", "wwk......."], FEATHER, rot=(0, s * 18, 0), pivot=(s * 4.2, 0, -3))
    k.box(g, (-1.5, -1.5, -9), (3, 4, 5), mat=fixed(BONE, 0.6))
    k.box(g, (-1, -2, -12), (2, 4, 4), mat=fixed(BONE, 1))
    k.box(g, (-1, -5, -13), (2, 5, 2), mat=fixed(NIGHT, 2))                 # the hook
    k.box(g, (-0.5, -6.5, -12.6), (1, 2, 1), mat=fixed(NIGHT, 2.5))
    jaw = k.bone("jaw", g, pivot=(0, -1.5, -4), rot=(-16, 0, 0))
    k.box(jaw, (-1, -2.6, -10), (2, 1, 7), mat=fixed(BONE, 1.4))
    for i, (x, a, z, l) in enumerate(((0, 28, 0, 15), (1.4, 40, -22, 13), (-1.4, 40, 22, 13), (2.4, 54, -40, 10), (-2.4, 54, 40, 10))):   # the crown
        c = k.bone(f"crest{i}", g, pivot=(x, 4, -2), rot=(a - 90, 0, 0))
        k.plane(c, (x - 1.5, 4, -2), (3, 0, l), ["bbb"] * 2 + ["bwb"] * (l - 7) + ["kkk"] * 2 + ["ppp", "ppp", ".p."], FEATHER, rot=(0, -z, 0), pivot=(x, 4, -2))
    k.finish(glow=True)


def leg_apex_talon():
    s = leg("leg_apex_talon", limb_material(None, lambda c, ch: 0.8 if int(c.y + 60) % 4 == 0 else 0), (4, 9, 5), (2, 14, 2))
    shank = fixed(BONE, 1.2, lambda c: 0.8 if int(c.y + 60) % 2 else 0)
    s.box("ik_upper", (-3, -8, -3.5), (6, 8, 7))
    s.plane("ik_upper", (-3, s.knee - 5, -2.6), (6, 7, 0), ["bbbbbb", "bwbbwb", "bwbbwb", "bw.bwb", ".w.bw.", ".w..w.", "....w."], FEATHER)
    s.box("ik_lower", (-1.5, s.knee - 14, -1.5), (3, 13, 3), mat=shank)
    s.box("ik_foot", (-1.5, 0, -1.5), (3, 3, 3), mat=shank)
    for a in (-32, 0, 32, 180):
        s.box("ik_foot", (-1, 0.4, -6), (2, 2, 5), mat=shank, rot=(0, a, 0), pivot=(0, 0, 0))
        s.box("ik_foot", (-0.5, 0.6, -9), (1, 2, 3), mat=fixed(NIGHT, 2), rot=(0, a, 0), pivot=(0, 0, 0))
        s.box("ik_foot", (-0.5, 0, -10), (1, 1, 2), mat=fixed(NIGHT, 2.5), rot=(0, a, 0), pivot=(0, 0, 0))
    leg_done(s, 1.3)


# ================================================================================================ The Keeper
# The smith who never let the fire go out. Four iron pillars of legs under a furnace of a body, a grate in its chest,
# chimneys for shoulders, and a hammer for each hand. Its helm has no face, only one long slit with the fire behind it.

IRON = ((0x74, 0x72, 0x7E), (0x55, 0x53, 0x60), (0x3E, 0x3C, 0x48), (0x2B, 0x2A, 0x34), (0x1C, 0x1B, 0x23))


def kit_apex_keeper():
    iron = fixed(IRON, 0.3, lambda c: grain(c, 4, 0.25, 3, 0.8))
    plate = fixed(IRON, -0.6, lambda c: 0.8 if hash2(int(c.x + 50) // 5, int(c.y + 50) // 4, 5) < 0.3 else 0)
    trim = hide(A, 0.2)
    k = Kit("apex_keeper", iron)

    def rivets(g, y, z, xs):
        for x in xs:
            k.box(g, (x - 0.5, y, z), (1, 1, 1), mat=trim)

    g = k.group("tail3", (0, 5, 20))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 2))
    g = k.group("tail2", (0, 5, 17))
    k.box(g, (-1, -1, -2), (2, 2, 3))
    g = k.group("tail1", (0, 6, 13))
    k.box(g, (-4, -4, -4), (8, 8, 6))
    k.box(g, (-2.5, -2.5, 1.5), (5, 5, 1), mat=EMBER)                      # the stoke hole behind
    for x in (-2, 0, 2):
        k.box(g, (x - 0.5, -3, 1.9), (1, 6, 1))
    g = k.group("hips", (0, 7, 3.4))
    k.box(g, (-6, -5, -9), (12, 10, 18))
    k.box(g, (-7, 3, -9), (14, 3, 17), mat=plate)
    k.box(g, (-5, 6, -8), (10, 2, 14), mat=plate)
    k.box(g, (-7.4, 1, -9.4), (15, 1, 18), mat=trim)
    for s in (1, -1):
        for z in (-6, -1, 4):
            k.box(g, (s * 6 - 0.5, -3, z), (1, 3, 3), mat=EMBER)
            k.box(g, (s * 6.2 - 0.5, -3.4, z + 1), (1, 4, 1))
        h = k.bone(f"stack{'r' if s > 0 else 'l'}", g, pivot=(s * 3, 8, 3), rot=(14, 0, -s * 10))   # chimneys
        k.box(h, (s * 3.5 - 1.5, 7, 1.5), (3, 10 if s > 0 else 7, 3), mat=plate)
        t = 17 if s > 0 else 14
        k.box(h, (s * 3.5 - 2, t, 1), (4, 2, 4), mat=iron)
        k.box(h, (s * 3.5 - 1, t + 1.3, 2), (2, 1, 2), mat=EMBER)
    g = k.group("chest", (0, 17, -6), upright=True)
    k.box(g, (-6, -9, -4), (12, 17, 9))
    k.box(g, (-8, 1, -5), (16, 8, 11), mat=plate)
    k.box(g, (-3.5, -5, -5.4), (7, 7, 2), mat=lit((0xD0, 0x70, 0x18)))       # the furnace
    k.box(g, (-4.5, -6, -5.8), (9, 1, 2), mat=trim)
    k.box(g, (-4.5, 2, -5.8), (9, 1, 2), mat=trim)
    mirror(k, g, (3.5, -5, -5.8), (1, 7, 2), mat=trim)
    for x in (-2, 0, 2):
        k.box(g, (x - 0.5, -5, -6), (1, 7, 1))
    rivets(g, 7, -5.5, (-6, -3, 0, 3, 6))
    k.box(g, (-5, 9, -3), (10, 2, 8), mat=plate)
    for s in (1, -1):                                                   # pauldrons like anvils
        k.box(g, (s * 10 - 3.5, 3, -5), (7, 6, 10), mat=plate, rot=(0, 0, -s * 8), pivot=(s * 8, 6, 0))
        k.box(g, (s * 10.5 - 4, 8, -5.5), (8, 2, 11), mat=iron, rot=(0, 0, -s * 8), pivot=(s * 8, 6, 0))
        k.box(g, (s * 13.5 - 0.5, 3.6, -4), (1, 1, 8), mat=trim, rot=(0, 0, -s * 8), pivot=(s * 8, 6, 0))
    k.box(g, (-3, -12, -4.8), (6, 8, 1), mat=hide(A, 1.6))                 # a scorched apron
    g = k.group("neck", (0, 26, -9), upright=True)
    k.box(g, (-4, -3, -3), (8, 6, 6))
    k.box(g, (-5, -1, -4), (10, 2, 8), mat=trim)
    g = k.group("head", (0, 29, -14))
    k.box(g, (-4.5, -4, -4), (9, 9, 9), mat=plate)
    k.box(g, (-5, -5, -5), (10, 5, 2), mat=iron)                          # the lower visor
    k.box(g, (-5, 2, -5), (10, 4, 2), mat=iron)
    k.box(g, (-4.4, 0, -4.6), (9, 2, 1), mat=GLOW)                        # one slit, all the way round to the ears
    for s in (1, -1):
        k.box(g, (s * 4.5 - 0.5, 0, -4), (1, 2, 5), mat=GLOW)
        k.box(g, (s * 5 - 1, -5, -4.6), (2, 5, 8), mat=iron)
        k.box(g, (s * 5 - 1, 2, -4.6), (2, 4, 8), mat=iron)
        a = k.bone(f"horn_a{s}", g, pivot=(s * 5, 4, 0), rot=(0, 0, s * 18))   # a crown of tongs
        k.box(a, (s * 7 - 2.5, 2.5, -1.5), (5, 3, 3), mat=trim)
        b = k.bone(f"horn_b{s}", a, pivot=(s * 9, 4, 0), rot=(-10, 0, -s * 6))
        k.box(b, (s * 9 - 1, 4, -1), (2, 8, 2), mat=trim)
        c = k.bone(f"horn_c{s}", b, pivot=(s * 9, 12, 0), rot=(-10, 0, s * 40))
        k.box(c, (s * 9 - 0.5, 11.5, -0.5), (1, 4, 1), mat=trim)
    k.box(g, (-0.5, -5.4, -5.6), (1, 5, 1), mat=trim)
    k.box(g, (-3.5, -8, -1), (7, 6, 8), mat=iron)                         # a gorget down into its collar
    k.box(g, (-4, -9, 1), (8, 3, 8), mat=trim)
    k.box(g, (-1, 2, -5.8), (2, 5, 1), mat=trim)
    k.box(g, (-1, 5.5, -5), (2, 2, 10), mat=trim)
    for x in (-3, 2):
        for y in (-2, -4):
            k.box(g, (x, y, -5.3), (1, 1, 1), mat=EMBER)                  # breathing holes
    jaw = k.bone("jaw", g, pivot=(0, -4, 0))
    k.box(jaw, (-3.5, -7, -5), (7, 3, 7), mat=plate)
    k.box(jaw, (-2, -9, -4.6), (4, 3, 4), mat=iron)
    k.finish(glow=True)


def leg_apex_anvil():
    iron = fixed(IRON, 0.3, lambda c: grain(c, 4, 0.25, 3, 0.8))
    s = leg("leg_apex_anvil", iron, (5, 8, 5), (4, 9, 4))
    s.box("ik_upper", (-3.5, -6, -3.5), (7, 6, 7), mat=fixed(IRON, -0.6))
    s.box("ik_lower", (-3, s.knee - 2, -3.5), (6, 4, 6), mat=hide(A, 0.2))
    s.box("ik_lower", (-2.5, s.knee - 6, -2.5), (5, 1, 5), mat=EMBER)
    s.box("ik_foot", (-3, 2, -3), (6, 3, 6))
    s.box("ik_foot", (-4, 0, -5), (8, 2, 9), mat=fixed(IRON, -0.6))
    leg_done(s, 1.0, glow=True)


def arm_apex_hammer():
    """No hand: the arm ends in the hammer itself, one face of it still hot."""
    iron, plate = fixed(IRON, 0.3, lambda c: grain(c, 4, 0.25, 3, 0.8)), fixed(IRON, -0.6)
    s = arm("arm_apex_hammer", iron, (4, 10, 4), (4, 11, 4))
    s.box("ik_upper_plus", (-3, -5, -3), (6, 5, 6), mat=plate)
    s.box("ik_lower_plus", (-3, s.elbow - 2, -3), (6, 4, 6), mat=hide(A, 0.2))
    s.box("ik_lower_plus", (-3, s.elbow - 9, -3), (6, 5, 6), mat=plate)
    w = s.wrist
    s.box("hand", (-2, w - 3, -2), (4, 4, 4), mat=hide(A, 0.2))
    s.box("hand", (-2.5, w - 7, -5), (5, 5, 10), mat=iron)
    s.box("hand", (-3.5, w - 8, -7), (7, 7, 3), mat=plate)
    s.box("hand", (-3, w - 7.5, 4), (6, 6, 3), mat=plate)
    s.box("hand", (-2.5, w - 7, -7.6), (5, 5, 1), mat=lit((0xE0, 0x80, 0x20)))
    s.box("hand", (-3, w - 5, -3), (6, 1, 6), mat=EMBER)
    arm_done(s, 0.75, glow=True)


# ================================================================================================ Gulper
# A mouth with a tail. Everything it has is jaw: a scoop as big as the rest of it, a cage of needle teeth and a red
# hall of a throat. Its eyes are two pale beads out on stalks, looking different ways, because the mouth left no room.

FIN = {"r": (3.2, B), "w": (1.6, A), "s": (2.6, A), "g": ("lit", (0x38, 0x38, 0x30), 140)}


def fan(w, h, seed, up=0.5):
    rows = []
    for r in range(h):
        rows.append("".join("." if (h - r) > h * (0.35 + 0.65 * math.sin(math.pi * min(1, (x + 1) / (w * up) * 0.5 if x < w * up else 0.5 + (x - w * up) / (w * (1 - up)) * 0.5))) - (0 if x % 3 == 0 else 1 + 2 * hash2(x, seed, 2))
                            else ("r" if x % 3 == 0 else ("w" if r % 5 else "s")) for x in range(w)))
    return rows


def kit_apex_gulper():
    def spots(c):
        return c.tag == "skin" and c.n[1] > -0.5 and hash2(int(c.x + 60) // 3, int(c.y + c.z + 90) // 3, 6) < 0.14

    m = material(lambda c: c.tag == "skin" and c.n[1] < -0.5, None, lambda c, ch: 0.9 if spots(c) else 0)
    k = Kit("apex_gulper", m)
    throat = fixed(GUM, 1.6, lambda c: 0.9 if int(math.floor(c.z + 80)) % 3 == 0 else 0)
    g = k.group("tail3", (0, 8, 32))
    k.box(g, (-0.5, -0.5, -4), (1, 1, 9))
    k.plane(g, (0, -6, 1), (0, 13, 13), [r[::-1] for r in fan(13, 13, 4, 0.7)], FIN)
    k.box(g, (-1, -1, 11), (2, 2, 2), mat=GLOW)
    g = k.group("tail2", (0, 8, 26))
    k.box(g, (-1.5, -2, -4), (3, 4, 9))
    k.plane(g, (0, 2, -4), (0, 6, 9), fan(9, 6, 3), FIN)
    g = k.group("tail1", (0, 8, 19))
    k.box(g, (-3, -3.5, -5), (6, 7, 10))
    k.plane(g, (0, 3.5, -5), (0, 7, 10), fan(10, 7, 2), FIN)
    g = k.group("hips", (0, 8, 9))
    k.box(g, (-5.5, -6, -6), (11, 12, 12))
    k.box(g, (-4, 6, -6), (8, 2, 10))
    k.plane(g, (0, 7, -6), (0, 9, 13), fan(13, 9, 1, 0.3), FIN)
    g = k.group("chest", (0, 8, -2))
    k.box(g, (-8, -8, -6), (16, 15, 12))
    k.box(g, (-6, 7, -6), (12, 2, 11))
    for s in (1, -1):
        for i in range(3):                                              # gills, lit from inside
            k.box(g, (s * 8 - 0.5, -4, 0.5 + i * 1.8), (1, 7 - i, 1), mat=GLOW if i == 0 else fixed(GUM, 2.6))
        k.plane(g, (s * 7.8, -5, -1), (0, 11, 12), fan(12, 11, 7, 0.6), FIN, rot=(0, s * 48, s * 12), pivot=(s * 7.8, 0, -1))
    g = k.group("neck", (0, 8, -9))
    k.box(g, (-8.5, -8, -4), (17, 16, 8))
    g = k.group("head", (0, 9, -15))
    k.box(g, (-9, -7, 2), (18, 15, 3), mat=over(m, lambda c: ramp(GUM, 3.4) if c.n[2] < -0.5 else None))   # the back of the throat
    k.box(g, (-9.5, 5, -9), (19, 5, 14), mat=over(m, lambda c: throat(c) if c.n[1] < -0.5 else None))
    k.box(g, (-8, 4.4, -13), (16, 5, 6), mat=over(m, lambda c: throat(c) if c.n[1] < -0.5 else None))
    k.box(g, (-6, 9.5, -8), (12, 2, 12))
    mirror(k, g, (8, -6, -1), (2, 13, 6), mat=over(m, lambda c: throat(c) if abs(c.n[0]) > 0.5 and c.n[0] * c.x < 0 else None))   # cheeks
    mirror(k, g, (2.4, 9, -12.4), (1, 1, 1), mat=fixed(DARK, 3))
    for x, h in ((-7, 5), (-4.6, 8), (-2, 4), (0.8, 6), (3.6, 4), (6, 7)):   # needles, none the same length
        k.box(g, (x, 4.6 - h, -12.6), (1, h, 1), "tooth", rot=(10, 0, -x * 1.5), pivot=(x, 4.5, -12))
    for z, h in ((-9, 6), (-6, 4), (-3, 5)):
        mirror(k, g, (7.6, 5 - h, z), (1, h, 1), "tooth", rot=(0, 0, 8), pivot=(7.6, 5, z))
    for s in (1, -1):                                                   # an eye on a stalk each side, one lower than the other
        st = k.bone(f"stalk{'r' if s > 0 else 'l'}", g, pivot=(s * 7, 9, -3), rot=(-8 if s > 0 else 14, 0, -s * (34 if s > 0 else 46)))
        k.box(st, (s * 7 - 1, 8, -4), (2, 7 if s > 0 else 5, 2))
        y = 14.5 if s > 0 else 12.5
        k.box(st, (s * 7 - 2, y, -5), (4, 4, 4), mat=hide(A, 0))
        k.box(st, (s * 7 - 1.5, y + 0.5, -5.5), (3, 3, 1), mat=lit((0x90, 0x84, 0x60)))
        k.box(st, (s * 7 - (0.9 if s > 0 else 0.1), y + 1.5, -5.8), (1, 1, 1), mat=fixed(DARK, 4))
        k.box(st, (s * 7 - 2.2, y + 3, -5.4), (4, 2, 5))
    a = k.bone("whip_a", g, pivot=(0, 11, -4), rot=(-14, 0, 0))              # the lure, hung in front of its own teeth
    k.box(a, (-0.5, 11, -4.5), (1, 10, 1), mat=hide(B, 1))
    b = k.bone("whip_b", a, pivot=(0, 21, -4), rot=(-70, 0, 0))
    k.box(b, (-0.5, 20.5, -4.5), (1, 11, 1), mat=hide(B, 1))
    c = k.bone("whip_c", b, pivot=(0, 31, -4), rot=(-70, 0, 0))
    k.box(c, (-0.5, 30.5, -4.5), (1, 5, 1), mat=hide(B, 1))
    k.box(c, (-1.5, 35, -5.5), (3, 3, 3), mat=GLOW)
    jaw = k.bone("jaw", g, pivot=(0, -6, 3), rot=(-22, 0, 0))
    inner = over(m, lambda c: throat(c) if c.n[1] > 0.5 else (c.tone, A if c.n[1] < -0.5 or int(math.floor(c.z + 80)) % 4 == 0 else B))
    k.box(jaw, (-9.5, -10, -14), (19, 3, 17), mat=inner)
    k.box(jaw, (-7.5, -10, -18), (15, 3, 5), mat=inner)
    k.box(jaw, (-7, -12, -13), (14, 2, 14), mat=hide(A, 0.4, lambda c: 0.9 if int(math.floor(c.x + 80)) % 3 == 0 else 0))
    mirror(k, jaw, (8.5, -7.5, -13), (2, 4, 16), mat=over(m, lambda c: throat(c) if abs(c.n[0]) > 0.5 and c.n[0] * c.x < 0 else None))
    k.box(jaw, (-7.5, -7.4, -18), (15, 2, 1))
    k.box(jaw, (-3, -7.4, -11), (6, 1, 12), mat=fixed(GUM, 0.4))           # tongue
    for x, h in ((-7, 6), (-4.4, 4), (-1.6, 8), (1, 5), (3.4, 9), (6, 5)):
        k.box(jaw, (x, -6, -17.8), (1, h, 1), "tooth", rot=(-10, 0, x * 1.5), pivot=(x, -6, -17))
    for z, h in ((-13, 6), (-9.5, 4), (-6, 5)):
        mirror(k, jaw, (8.8, -4, z), (1, h, 1), "tooth", rot=(0, 0, -8), pivot=(8.8, -4, z))
    k.finish(glow=True)


# ================================================================================================ Kelpcoil
# A sea dragon that is mostly weed. Long blades of kelp stand off every length of it, so it is hard to say where the
# plant stops. Its eyes are turrets, like a chameleon's: big domes of ringed scale with one pinhole of light.

KELP = {"g": (1, B), "m": (2, B), "d": (3, B), "v": (0.2, B), "a": (1.8, A), "o": ("lit", (0x40, 0x3C, 0x20), 200)}


def blade(l, seed, w=6):
    """One long rippled blade, stem first, with an air bladder near the root."""
    rows = []
    for r in range(l):
        off = int(round(math.sin(r * 0.8 + seed) * 0.8))
        t = 2 if r < 2 or r > l - 3 else (w - 2 if r > l * 0.75 or r < 4 else w - 1)
        a = (w - t) // 2 + max(0, off)
        row = "".join("." if not a <= x < a + t else ("v" if x == a + t // 2 else ("g" if (r + x) % 5 else "d")) for x in range(w))
        rows.append(row)
    return rows


def kit_apex_kelpcoil():
    m = material(lambda c: c.tag == "skin" and c.n[1] < -0.5, None, lambda c, ch: 1.0 if int(math.floor(c.z + 90)) % 4 == 0 else (0.5 if hash2(int(c.x + 50) // 2, int(c.y + c.z + 90) // 3, 3) < 0.25 else 0))
    k = Kit("apex_kelpcoil", m)

    def weeds(g, w, top, spots, l=14, seed=0):
        """Blades off its back and flanks, pointing up, out and behind, and a bladder at the root of some."""
        for i, (x, z, rx, ry, dl) in enumerate(spots):
            b = k.bone(f"whip_{g}{i}", g, pivot=(x * w, top if x == 0 else 0, z), rot=(rx, ry, 0))
            n = l + dl
            y = top if x == 0 else 0
            k.plane(b, (x * w - 3, y, z), (6, 0, n), blade(n, seed + i), KELP, rot=(0, 0, 0 if x == 0 else x * 40), pivot=(x * w, y, z))
            if i % 2 == 0:
                k.box(b, (x * w - 1, y - 1, z + 3), (2, 2, 3), mat=hide(A, 0.2))

    g = k.group("tail3", (0, 6, 48))
    k.box(g, (-1, -1, -5), (2, 2, 10))
    weeds(g, 1, 1, ((0, 2, -20, 0, 6), (1, 2, 0, 24, 4), (-1, 2, 0, -24, 5), (0, 3, 24, 0, 3)), 14, 1)
    g = k.group("tail2", (0, 6, 39))
    k.box(g, (-2, -2, -5), (4, 4, 11))
    k.box(g, (-1, 2, -3), (2, 2, 2), "mark")
    weeds(g, 2, 2, ((0, -2, -50, 0, 0), (1, 0, -10, 50, 0), (-1, 1, -10, -50, 1)), 12, 2)
    g = k.group("tail1", (0, 6, 30))
    k.box(g, (-3, -3, -6), (6, 6, 12))
    for z in (-4, 0, 4):
        k.box(g, (-1, 3, z), (2, 2, 2), mat=hide(B, 1.4))
    weeds(g, 3, 3, ((0, 0, -60, 0, 1), (1, -2, -14, 58, 2), (-1, 2, -14, -58, 0)), 13, 3)
    g = k.group("hips", (0, 6, 14))
    k.box(g, (-3.5, -4, -11), (7, 8, 22))
    k.box(g, (-2.5, -5, -10), (5, 1, 20), "belly")
    for z in (-9, -4, 1, 6):
        k.box(g, (-1.5, 4, z), (3, 2, 2), mat=hide(B, 1.4))
        mirror(k, g, (3.2, 0, z), (1, 2, 2), mat=hide(A, 0.4))
    weeds(g, 3.5, 5, ((0, -6, -62, 10, 4), (0, 3, -56, -12, 2), (1, -6, -20, 62, 4), (-1, -4, -20, -62, 3), (1, 5, -8, 54, 1), (-1, 6, -8, -54, 2)), 14, 4)
    g = k.group("chest", (0, 6, -9))
    k.box(g, (-4.5, -5, -10), (9, 10, 21))
    k.box(g, (-3.5, -6, -9), (7, 1, 18), "belly")
    for z in (-8, -3, 2, 7):
        k.box(g, (-1.5, 5, z), (3, 3, 2), mat=hide(B, 1.4), rot=(-20, 0, 0), pivot=(0, 5, z))
        mirror(k, g, (4.2, 0, z), (1, 3, 2), mat=hide(A, 0.4))
    weeds(g, 4.5, 6, ((0, -6, -66, 8, 8), (0, 0, -62, -14, 5), (0, 6, -58, 10, 3), (1, -7, -26, 66, 8), (-1, -5, -26, -66, 7), (1, 3, -14, 58, 4), (-1, 4, -14, -58, 5)), 15, 5)
    g = k.group("neck", (0, 8, -24))
    k.box(g, (-3.5, -4, -6), (7, 8, 12))
    for z in (-4, 1):
        k.box(g, (-1, 4, z), (2, 3, 2), mat=hide(B, 1.4), rot=(-20, 0, 0), pivot=(0, 4, z))
    weeds(g, 3.5, 4, ((0, -2, -66, 0, 2), (1, -1, -10, 60, 1), (-1, 0, -10, -60, 2)), 11, 6)
    g = k.group("head", (0, 9, -34))
    k.box(g, (-3, -4, -3), (6, 8, 7))
    f = k.bone("face", g, pivot=(0, 0, 0), rot=(-34, 0, 0))                # chin tucked, like a seahorse
    k.box(f, (-4, -3, -5), (8, 7, 9))
    k.box(f, (-3, 4, -3), (6, 2, 7))
    k.box(f, (-2.5, -2, -9), (5, 5, 5), rot=(7, 0, 0), pivot=(0, 0, -5))      # a pipe of a snout, flared at its end
    k.box(f, (-1.5, -1.4, -15), (3, 3, 7), rot=(4, 0, 0), pivot=(0, 0, -9))
    k.box(f, (-2.5, -1.8, -17), (5, 4, 3), rot=(4, 0, 0), pivot=(0, 0, -9))
    k.box(f, (-1, 2.4, -12), (2, 3, 3), mat=hide(B, 1.4), rot=(-20, 0, 0), pivot=(0, 2, -11))
    mirror(k, f, (0.7, 2, -17.3), (1, 1, 1), mat=fixed(DARK, 3))
    for i, h in enumerate((7, 5, 3)):                                     # a crown of bone
        k.box(f, (-1, 5, 2 - i * 2.4), (2, h, 2), mat=hide(B, 1), rot=(-24 + i * 20, 0, 0), pivot=(0, 5, 2 - i * 2.4))
    for s in (1, -1):
        e = k.bone(f"turret{'r' if s > 0 else 'l'}", f, pivot=(s * 4, 1.5, -3), rot=(0, -s * (24 if s > 0 else -6), 0))
        k.box(e, (s * 4.5 - 1, -2.5, -7), (2, 8, 8), mat=hide(A, 1.6))
        k.box(e, (s * 5.5 - 1, -1.5, -6), (2, 6, 6), mat=hide(A, 0))
        k.box(e, (s * 6.6 - 1, -0.5, -5), (2, 4, 4), mat=hide(A, 2.4))
        k.box(e, (s * 7.4 - 0.5, 0.5, -4), (1, 2, 2), mat=GLOW)
        k.box(f, (s * 3 - 1, 4, -4), (2, 5, 2), mat=hide(B, 1), rot=(20, 0, -s * 24), pivot=(s * 3, 4, -3))    # horns like weed stalks
    head = ((0, 5.4, 2, -54, 0, 15), (2.4, 5, 2, -44, 34, 13), (-2.4, 5, 2, -44, -34, 13), (3.6, -1, 2, -4, 40, 11), (-3.6, -1, 2, -4, -40, 11))
    for i, (x, y, z, rx, ry, l) in enumerate(head):
        b = k.bone(f"whip_h{i}", f, pivot=(x, y, z), rot=(rx, ry, 0))
        k.plane(b, (x - 3, y, z), (6, 0, l), blade(l, i + 20), KELP)
    jaw = k.bone("jaw", f, pivot=(0, -2, 0), rot=(-12, 0, 0))
    gum = over(m, lambda c: ramp(GUM, 2) if c.n[1] > 0.5 else (c.tone, A))
    k.box(jaw, (-3, -5, -5), (6, 2, 7), mat=gum)
    k.box(jaw, (-1.5, -4.2, -15.5), (3, 1, 11), mat=gum)
    for s in (1, -1):
        b = k.bone(f"whip_j{s}", jaw, pivot=(s * 1.4, -4, -8), rot=(62, s * 16, 0))
        k.plane(b, (s * 1.4 - 3, -4, -8), (6, 0, 10), blade(10, 30 + s), KELP)
    k.finish(glow=True)


# ================================================================================================ The Old One
# It was in the pool before the pool had a name. A barnacled spear of a mantle with a torn crest, ten arms round a black
# beak, and an eye on each side as big as a door, gold, with a pupil shaped like a wave.

ARM = {"a": (1.4, A), "b": (2.6, B)}


def kit_apex_oldone():
    def blotch(c):
        return hash2(int(c.x + 60) // 4, int(c.y + 60) // 3, int(c.z + 90) // 4, 5) < 0.3

    m = material(lambda c: c.tag == "skin" and c.n[1] < -0.5, None, lambda c, ch: 0.9 if blotch(c) else 0)
    k = Kit("apex_oldone", m)
    crust = fixed(BONE, 1.2)

    def barnacle(g, x, y, z, r=1.5):
        k.box(g, (x - r, y - 0.5, z - r), (2 * r, 2, 2 * r), mat=crust)
        k.box(g, (x - 0.5, y + 1.1, z - 0.5), (1, 1, 1), mat=fixed(DARK, 2))

    g = k.group("tail3", (0, 6, 34))
    k.box(g, (-1, -1, -4), (2, 2, 10), mat=hide(B, 1))
    g = k.group("tail2", (0, 6, 27))
    k.box(g, (-3, -2.5, -5), (6, 5, 9))
    rows = ["rwwr............", "rwwwwrr.........", "rwwswwwrr.......", "rwwwwswwwrr.....", "rwswwwwwwwwrr...", "rwwwwswwwwwwwr..", "rwwswwwwswwwwwrr", "rwwwwwswwwwwwr..", "rwwswwwwwwrr....", "rwwwwswwr.......", "rwwwwr..........", "rrr............."]
    for s in (1, -1):                                                   # two great fins at the point of it
        f = k.bone(f"fin{'r' if s > 0 else 'l'}", g, pivot=(s * 2.5, 0, 0), rot=(0, 0, s * 12))
        k.plane(f, (2.5 if s > 0 else -18.5, 0, -6), (16, 0, 12), rows, FIN, flip=s < 0)
    g = k.group("tail1", (0, 6, 20))
    k.box(g, (-4.5, -4, -5), (9, 8, 9))
    barnacle(g, 2, 4, 0)
    g = k.group("hips", (0, 6, 10))
    k.box(g, (-6, -5.5, -7), (12, 11, 14))
    k.plane(g, (0, 5, -8), (0, 11, 18), fan(18, 11, 11, 0.3), FIN)
    for x, z in ((3.5, -3), (-3, 3), (4, 4)):
        barnacle(g, x, 5.5, z)
    g = k.group("chest", (0, 6, -4))
    k.box(g, (-7, -6.5, -8), (14, 13, 16))
    k.box(g, (-5.5, 6.5, -7), (11, 2, 13))
    k.plane(g, (0, 8, -8), (0, 16, 17), fan(17, 16, 12, 0.5), FIN)
    for x, z in ((-4, -4), (3.6, -1), (-3.4, 3)):
        barnacle(g, x, 8, z, 1.5 if x < 0 else 1)
    for s in (1, -1):
        for y, z in ((2, -4), (-2, 0), (3, 4)):
            k.box(g, (s * 7 - 1, y, z), (2, 2, 2), mat=crust)
        k.box(g, (s * 7 - 0.5, -3, -6), (1, 1, 11), mat=GLOW)
    k.box(g, (-8, -5.5, -9.5), (16, 12, 3), mat=hide(B, 1.2))              # the rim of its mantle
    g = k.group("neck", (0, 6, -14))
    k.box(g, (-5, -4.5, -5), (10, 9, 9), mat=hide(A, 0.8))
    g = k.group("head", (0, 6, -19))
    k.box(g, (-6, -5, -5), (12, 11, 11))
    k.box(g, (-4.5, 6, -4), (9, 2, 9))
    pupil = {"o": ("lit", (0x40, 0x3C, 0x18), 255), "d": ("lit", (0x30, 0x24, 0x08), 150), "x": ("fix", DARK[-1])}
    wave = [".doooood.", "doooooood", "dxxoooxxd", "oxxxoxxxo", "ooxxxxxoo", "dooxxxood", "dooooood.", "..dddd..."]
    for s in (1, -1):                                                   # the eyes
        k.box(g, (s * 6.4 - 1.5, -3.5, -4.5), (3, 9, 10), mat=hide(B, 1.6))
        k.plane(g, (s * 8.1, -3, -4), (0, 8, 9), wave, pupil)
        k.box(g, (s * 7 - 2, 4, -5), (4, 2, 11), mat=hide(B, 1.2), rot=(6, 0, -s * 10), pivot=(s * 6, 4, 0))
        k.box(g, (s * 7 - 1.5, -5, -4), (3, 2, 9), mat=hide(A, 0.8))
    for x, y, z in ((0, 8, -1), (3, 7.6, 3), (-3, 7.6, 2)):
        barnacle(g, x, y, z, 1)
    # Ten arms: eight curling round the beak, two far longer, each ending in a lit club.
    for i in range(8):
        t = math.radians(22.5 + 45 * i)
        x, y = 4 * math.cos(t), 4 * math.sin(t)
        seg, at = g, (x, y, -5)
        turn = 1 if i % 2 else 0.7
        for j, (l, w) in enumerate(((7, 4), (7, 3), (6, 2), (5, 1))):
            out = (24, -6, -30, -46)[j] * turn
            seg = k.bone(f"whip{'abcd'[j]}_{i}", seg, pivot=at, rot=(out * math.sin(t), -out * math.cos(t), 0))
            k.box(seg, (at[0] - w / 2, at[1] - w / 2, at[2] - l), (w, w, l + 1), mat=hide(B, 0.2 + 0.4 * j))
            if j < 3:
                for q in range(2):                                      # suckers on the inner side
                    k.box(seg, (at[0] - math.cos(t) * w / 2 - 0.5, at[1] - math.sin(t) * w / 2 - 0.5, at[2] - 2 - q * 3), (1, 1, 1), mat=GLOW if (i + j + q) % 3 == 0 else hide(A, 0))
            at = (at[0], at[1], at[2] - l)
    for s in (1, -1):
        seg, at = g, (s * 4.6, -2, -5)
        for j, (l, w, rx, ry) in enumerate(((11, 2, 16, -34), (11, 2, -8, 12), (10, 2, -20, 24))):
            seg = k.bone(f"whip{'xyz'[j]}_{'r' if s > 0 else 'l'}", seg, pivot=at, rot=(rx, s * ry, 0))
            k.box(seg, (at[0] - w / 2, at[1] - w / 2, at[2] - l), (w, w, l + 1), mat=hide(A, 0.6))
            at = (at[0], at[1], at[2] - l)
        k.box(seg, (at[0] - 2, at[1] - 1.5, at[2] - 7), (4, 3, 8), mat=hide(B, 0.6))
        k.box(seg, (at[0] - 1.5, at[1] - 2, at[2] - 6), (3, 1, 6), mat=GLOW)
        for z in (-7.6, -4, -1):
            k.box(seg, (at[0] + s * 2 - 0.5, at[1] - 0.5, at[2] + z), (1, 1, 2), "claw")
    k.box(g, (-2, -1, -9), (4, 4, 5), mat=fixed(NIGHT, 2.6))                # the beak
    k.box(g, (-1, -2.4, -10.4), (2, 4, 3), mat=fixed(NIGHT, 3))
    jaw = k.bone("jaw", g, pivot=(0, -1, -5), rot=(-14, 0, 0))
    k.box(jaw, (-1.5, -3, -9), (3, 2, 5), mat=fixed(NIGHT, 2.6))
    k.finish(glow=True)


ALL = [kit_apex_gulper, kit_apex_kelpcoil, kit_apex_oldone, kit_apex_warden, leg_apex_pylon, kit_apex_undertow, leg_apex_paddle, kit_apex_cinder, leg_apex_basalt, kit_apex_rime, leg_apex_rime,
       kit_apex_gloam, leg_apex_root, arm_apex_feeler, kit_apex_highwing, leg_apex_talon, kit_apex_keeper, leg_apex_anvil, arm_apex_hammer]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
