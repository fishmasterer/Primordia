"""The eight Nether parts, each drawn by hand at tiers I, II and III (Nether parts and mechanics design).

Usage: python3 tools/art/redesign/nether.py   (from the repository root)
Output: assets/primordia/parts/<part>, <part>_2 and <part>_3, and build/redesign/manifest.tsv listing only these
parts, so `./gradlew redesignPreview -Pout=build/nether -Ponly=nether` renders their review sheets.

The hide of each part (cinder crust, blackstone slabs, wart caps, warped sacs) takes the creature's own colours, dark
on its channel's ramp so it still reads as rock or fungus. Only the signature accents stay fixed: embers, gold veins,
bare bone, gills, spores, soul light and ender beads. The accents grow with the tier.
tools/art/make_tiers.py leaves these parts alone (HAND_TIERS).
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from kit import (Part, finish, sh, dark, pl, chain, horn, grey, fix, leg_bones,  # noqa: E402
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH)
from heads import snout, jaw, flat_teeth, BITE  # noqa: E402

# Signature materials: (top, side, underside).
CRUST = ((0x57, 0x4C, 0x50), (0x3A, 0x32, 0x36), (0x24, 0x1E, 0x22))
EMBER_HI, EMBER, EMBER_LO = (0xFF, 0xD0, 0x5A), (0xFF, 0x8A, 0x1E), (0xC4, 0x3C, 0x10)
WART = ((0xB4, 0x2C, 0x24), (0x8C, 0x1C, 0x1E), (0x58, 0x12, 0x18))
GILL, SPORE = (0xEA, 0xD9, 0xB4), (0xF6, 0xA8, 0x4C)
WARP = ((0x3F, 0xD8, 0xC0), (0x17, 0x9C, 0x8C), (0x0E, 0x5E, 0x5A))
ENDER = (0xC0, 0x6C, 0xF0)
BLACKSTONE = ((0x4C, 0x46, 0x54), (0x33, 0x2E, 0x39), (0x1F, 0x1B, 0x24))
GOLD_HI, GOLD = (0xFC, 0xDB, 0x5C), (0xC8, 0x8E, 0x22)
SOUL_HI, SOUL, SOUL_LO = (0xB8, 0xFB, 0xF4), (0x4F, 0xDC, 0xE6), (0x1C, 0x86, 0xA4)
HOLLOW = (0x1A, 0x1D, 0x28)

# The hide materials are painted in the creature's colours: the channel each takes. A material not listed (gold)
# stays its fixed colour.
PAINTED = {CRUST: BASE, BLACKSTONE: ACCENT, WART: ACCENT, WARP: DETAIL}


def hide(m, i):
    """Row i (0 top, 1 side, 2 underside) of a material: a dark step on its paint channel, or the fixed colour."""
    ch = PAINTED.get(m)
    return fix(m[i]) if ch is None else grey((MID, SHADOW, DEEP)[i], ch)


def name(base, t):
    return base if t == 1 else f"{base}_{t}"


def lit(rgb, a=210):
    """A fixed colour that also glows in the dark."""
    def px(s, x, y):
        s.fixed(x, y, rgb)
        s.glow.putpixel((x, y), (255, 255, 255, int(a * 0.4)))
    return px


def mat(m, ov=None):
    """A cube of a signature material, lit from above; ov(face, x, y, fw, fh) may override single pixels."""
    def o(face, x, y, fw, fh):
        if ov:
            r = ov(face, x, y, fw, fh)
            if r is not None:
                return r
        if face == "up":
            return hide(m, 0)
        if face == "down":
            return hide(m, 2)
        return hide(m, 1 if y < fh - 1 or fh < 2 else 2)
    return sh(PAINTED.get(m, BASE), o)


def h3(a, b, c=0):
    return (a * 73 + b * 151 + c * 283 + a * b * 31) % 97


# ------------------------------------------------------------------------------------------------ Hollow Bones

def hollow_bones(t):
    """A ribcage worn on the outside: vertebra knobs down the spine and bare ribs wrapped round the flanks, with a dark
    hollow between them. I has three ribs a side; II has four, hooked in at the ends; III has five, and the hollow
    is lit soul blue."""
    p = Part(name("hollow_bones", t))

    def hollow(face, x, y, fw, fh):
        if t >= 3:
            return lit(SOUL_HI if h3(x, y) % 4 == 0 else SOUL, 230)
        if t == 2 and face == "up" and h3(x, y) % 9 == 0:
            return lit(SOUL_LO, 150)
        return grey(DEEP, BASE)

    p.box("socket", [-1.5, -0.5, -8], [3, 1, 16], mat(CRUST, hollow))
    zs = {1: (-5, 0, 5), 2: (-6, -2, 2, 6), 3: (-7, -3.5, 0, 3.5, 7)}[t]
    for z in range(-7, 8, 2):
        p.box("socket", [-1, 0, z - 0.5], [2, 1 if z % 4 else 2, 1], horn())
    for i, z in enumerate(zs):
        for s in (-1, 1):
            b = p.bone(f"rib{i}{'l' if s < 0 else 'r'}", pivot=(s * 1, 0.5, z), rotation=[0, s * -8, 0])
            p.box(b, [1 if s > 0 else -6, 0, z - 0.5], [5, 1, 1], horn())
            p.box(b, [s * 5.5 - 0.5, -4, z - 0.5], [1, 5, 1], horn(), rotation=[0, 0, s * 12], pivot=[s * 5.5, 1, z])
            if t >= 2:
                p.box(b, [s * 5.5 - 0.5, -6, z - 0.5], [1, 2, 1], horn(), rotation=[0, 0, s * -18], pivot=[s * 6.3, -3.5, z])
    if t >= 3:
        for z in (-7.5, 7.5):
            p.box("socket", [-0.5, 1, z - 0.5], [1, 2, 1], horn(), rotation=[30 if z > 0 else -30, 0, 0], pivot=[0, 1, z])
    p.clip("brace", 1.0, {f"rib{i}{c}": [(0, [0, 0, 0]), (0.2, [0, 0, (-8 if c == 'r' else 8)]), (0.8, [0, 0, (-8 if c == 'r' else 8)]), (1, [0, 0, 0])]
                          for i in range(len(zs)) for c in "lr"})
    finish(p, "BODY", 0.3, "nether1", 0.5, 0, False, min_w=64, glow=True)


# ------------------------------------------------------------------------------------------------ Magma Treads
# Leg: thigh and shin stretch to the solved leg; the foot's ground is y = 0.

# ------------------------------------------------------------------------------------------------ Fungal Maw
# Mouth socket: the head's lower front edge. +Y up into the head, -Z forward.

def fungal_maw(t):
    """A broad grazing muzzle that fungus has taken over: a wart cap grown over the nose, shelf fungi on the cheeks
    with pale gills underneath, and a beard of root tendrils. II adds a second shelf a side and glowing spores; III
    adds a crown cap and a longer beard with lit tips."""
    p = Part(name("fungal_maw", t))
    p.bone("jaw", pivot=(0, 0, 1))

    def cap(face, x, y, fw, fh):
        if face == "down":
            return fix(GILL)
        if face == "up" and h3(x, y) % 7 == 0:
            return lit(SPORE, 220) if t >= 2 else fix(GILL)
        return None

    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4.5, -0.5, -7], [9, 4, 4], snout(ACCENT, nostrils=False))
    p.box("socket", [-5, 3, -7.5], [10, 1, 5], mat(WART, cap))
    p.box("socket", [-3.5, 4, -6.5], [7, 1, 3], mat(WART, cap))
    for s in (-1, 1):
        p.box("socket", [4.5 if s > 0 else -7.5, 1, -6], [3, 1, 3], mat(WART, cap), rotation=[0, 0, s * 10], pivot=[s * 4.5, 1, -4.5])
        if t >= 2:
            p.box("socket", [4.5 if s > 0 else -6.5, -1, -4], [2, 1, 2], mat(WART, cap), rotation=[0, 0, s * 14], pivot=[s * 4.5, -1, -3])
    if t >= 3:
        p.box("socket", [-2, 5, -6], [4, 1, 2], mat(WART, cap))
        for s in (-1, 1):
            p.box("socket", [s * 3 - 1, 4, -4.5], [2, 2, 2], mat(WART, cap))
    p.box("jaw", [-4, -2.5, -6], [8, 2, 6], jaw())
    p.box("jaw", [-3, -0.8, -6.5], [6, 1, 1], flat_teeth())
    for i, x in enumerate((-2.5, 0, 2.5)):
        ln = (2 if x else 3) + t
        chain(p, f"root{i}_", "jaw", (x, -2.5, -3 - abs(x) * 0.4), [(3, 1, 1, [8, 0, x * 4]), (ln, 1, 1, [14, 0, 0])],
              lambda j, n: mat(WART) if j == 0 else mat(WART, (lambda f, xx, y, fw, fh: lit(SPORE, 230) if y == fh - 1 and f != "up" else None)
                                                        if t >= 3 else None), sign=-1)
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-6, 5, 0]), (0.45, [-4, -5, 0]), (0.7, [-6, 5, 0]), (0.95, [-4, -5, 0]),
                                 (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "nether2", view="nmouth", diet="HERBIVORE", min_w=64, glow=True)


ALL = [hollow_bones, fungal_maw]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        for tier in (1, 2, 3):
            fn(tier)
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
