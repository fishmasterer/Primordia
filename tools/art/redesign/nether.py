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
from limbs import wing_bones, fan_edge  # noqa: E402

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


# ------------------------------------------------------------------------------------------------ Cinder Hide
# Body socket: +Y outward, -Z toward the head.

def cinder_hide(t):
    """Cracked crust over a bed of embers: broken slabs that do not line up, with the glow showing in the gaps.
    II adds two smoking vents and a glowing lower edge on the flank slabs; III adds a shoulder slab and a third vent,
    and the cracks run across the slabs themselves."""
    p = Part(name("cinder_hide", t))

    def bed(face, x, y, fw, fh):
        return lit(EMBER_HI if h3(x, y) % 5 == 0 else EMBER if h3(x, y) % 3 else EMBER_LO, 230)

    p.box("socket", [-5, -0.5, -8.5], [10, 1, 17], mat(CRUST, bed))
    slabs = [(-8, 8, 3, -6), (-4, 10, 3, 5), (0, 9, 4, -4), (5, 7, 3, 7)]
    for i, (z, w, ln, roll) in enumerate(slabs):
        b = p.bone(f"slab{i}", pivot=(0, 0, z), rotation=[-6, 0, roll * 0.4])

        def top(face, x, y, fw, fh, i=i):
            if face == "up" and t >= 3 and h3(x, y, i) % 13 == 0:
                return lit(EMBER, 200)
            if face == "up" and h3(x, y, i) % 6 == 0:
                return hide(CRUST, 1)
            return None

        def skirt(face, x, y, fw, fh):
            if t >= 2 and face in ("east", "west") and y == fh - 1 and x % 2 == 0:
                return lit(EMBER, 200)
            return None

        p.box(b, [-w / 2, 0.5, z], [w, 1, ln], mat(CRUST, top))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 0.5, -3, z + 0.5], [1, 4, ln - 1], mat(CRUST, skirt), rotation=[0, 0, s * 16], pivot=[s * w / 2, 1.5, z])
    vents = [] if t == 1 else [(1, -1.5, 2), (2, 2, 2)] if t == 2 else [(1, -1.5, 3), (2, 2, 2), (0, 1.5, 2)]
    for i, x, hgt in vents:
        z = slabs[i][0] + 1
        p.box(f"slab{i}", [x - 1, 1.5, z], [2, hgt, 2], mat(CRUST, lambda f, xx, y, fw, fh: lit(EMBER_HI, 255) if f == "up" else None))
    if t >= 3:
        for s in (-1, 1):
            p.box("slab0", [s * 4.5 - 1.5, 1, -8.5], [3, 2, 3], mat(CRUST, lambda f, x, y, fw, fh: lit(EMBER, 200)
                  if f in ("north", "east", "west") and y == fh - 1 else None), rotation=[0, 0, s * 24], pivot=[s * 4.5, 1, -7])
    finish(p, "BODY", 0.3, "nether1", 0.5, 0, False, min_w=64, glow=True)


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


# ------------------------------------------------------------------------------------------------ Slag Plates

def slag_plates(t):
    """Two great slabs of blackstone over the back with flank skirts and a pauldron on each shoulder, veined with gold.
    The gold grows with the tier: a few veins at I, a gold rear rim at II, and at III a gold keel boss and pauldron
    studs, enough gold for a piglin to notice."""
    p = Part(name("slag_plates", t))
    for i, z in enumerate((-7.5, 0)):
        b = p.bone(f"plate{i}", pivot=(0, 0, z), rotation=[-7, 0, 0])

        def top(face, x, y, fw, fh, i=i):
            if face == "up":
                if t >= 2 and y == 0:
                    return fix(GOLD_HI if x % 3 else GOLD)
                if (x - y + i * 3) % (10 - t) == 0 and h3(x, y, i) % 3:
                    return fix(GOLD)
                if h3(x, y, i) % 7 == 0:
                    return hide(BLACKSTONE, 1)
            if face in ("east", "west", "south") and t >= 2 and y == 0 and x % 4 == 1:
                return fix(GOLD)
            return None

        p.box(b, [-6, 0, z], [12, 2, 7], mat(BLACKSTONE, top))
        for s in (-1, 1):
            p.box(b, [s * 6 - 1, -4, z + 0.5], [2, 5, 6], mat(BLACKSTONE, lambda f, x, y, fw, fh: fix(GOLD)
                  if f in ("east", "west") and (x - y) % (9 - t) == 0 and h3(x, y) % 3 else None), rotation=[0, 0, s * 12], pivot=[s * 6, 1.5, z])
        if t >= 3:
            p.box(b, [-1, 2, z + 2], [2, 1, 3], mat((GOLD_HI, GOLD, GOLD)))
    for s in (-1, 1):
        b = p.bone(f"pauldron{'l' if s < 0 else 'r'}", pivot=(s * 5, 1, -7), rotation=[0, 0, s * 20])
        p.box(b, [s * 5 - 2, 1, -9], [4, 2, 4], mat(BLACKSTONE, lambda f, x, y, fw, fh: fix(GOLD) if t >= 2 and f == "north" and y == 0 else None))
        if t >= 3:
            p.box(b, [s * 5 - 0.5, 3, -8], [1, 2, 1], mat((GOLD_HI, GOLD, GOLD)))
    p.clip("brace", 1.0, {f"plate{i}": [(0, [0, 0, 0]), (0.2, [-9, 0, 0]), (0.8, [-9, 0, 0]), (1, [0, 0, 0])] for i in range(2)})
    finish(p, "BODY", 0.3, "nether1", 0.5, 0, False, min_w=64)


# ------------------------------------------------------------------------------------------------ Magma Treads
# Leg: thigh and shin stretch to the solved leg; the foot's ground is y = 0.

def magma_treads(t):
    """A pillar leg in a crust boot: a wide flat sole that glows underneath and round its rim, three stub toes, and a
    hot collar at the ankle. II adds a shin guard and two outrigger toes; III adds a knee vent and a heel spur, and
    the cracks climb the shin."""
    p = Part(name("magma_treads", t))

    def shin(face, x, y, fw, fh):
        if face in ("north", "east", "west", "south") and t >= 3 and h3(x, y) % 6 == 0:
            return lit(EMBER, 190)
        return None

    def sole(face, x, y, fw, fh):
        if face == "down":
            return lit(EMBER_HI if h3(x, y) % 3 == 0 else EMBER, 240)
        if face != "up" and y == fh - 1:
            return lit(EMBER if x % 2 else EMBER_LO, 220)
        if face == "up" and h3(x, y) % (9 - 2 * t) == 0:
            return lit(EMBER_LO, 160)
        return None

    k = leg_bones(p, (4, 6, 4), (3, 6, 3), lo_paint=mat(CRUST, shin))
    p.box("ik_upper", [-2.5, -3, -2.5], [5, 3, 5], sh(BASE))
    p.box("ik_foot", [-3.5, 0, -4], [7, 2, 7], mat(CRUST, sole))
    p.box("ik_foot", [-2, 2, -2], [4, 1, 4], mat(CRUST, lambda f, x, y, fw, fh: lit(EMBER_HI, 240) if f != "up" and f != "down" else None))
    for x in (-3, -1, 1):
        p.box("ik_foot", [x, 0, -5.5], [2, 1, 2], mat(CRUST, lambda f, xx, y, fw, fh: lit(EMBER, 220) if f == "north" else None))
    if t >= 2:
        p.box("ik_lower", [-2, k - 4, -2.5], [4, 3, 1], mat(CRUST, lambda f, x, y, fw, fh: lit(EMBER, 200) if f == "north" and y == fh - 1 else None))
        for s in (-1, 1):
            p.box("ik_foot", [s * 3.5 - 1 + (0.5 if s > 0 else -0.5), 0, -2], [2, 1, 3], mat(CRUST, sole),
                  rotation=[0, s * -24, 0], pivot=[s * 3.5, 0, -1])
    if t >= 3:
        p.box("ik_lower", [-1, k - 1, -3.5], [2, 2, 2], mat(CRUST, lambda f, x, y, fw, fh: lit(EMBER_HI, 255) if f in ("north", "up") else None),
              rotation=[-25, 0, 0], pivot=[0, k, -2])
        p.box("ik_foot", [-0.5, 1, 2.5], [1, 1, 2], horn(), rotation=[-25, 0, 0], pivot=[0, 1.5, 2.5])
    finish(p, "LEG", 0.85, "nether1", view="nleg", glow=True)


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


# ------------------------------------------------------------------------------------------------ Warp Gland

def warp_gland(t):
    """A cluster of swollen warped sacs on the back, veined with light, with vine tendrils curling up from the biggest
    and a violet bead at each tip. I: one big sac, one small, one tendril. II: three sacs, two tendrils. III: five
    sacs, three tendrils, brighter veins."""
    p = Part(name("warp_gland", t))

    def sac(face, x, y, fw, fh):
        if face == "up":
            return lit(WARP[0], 110 + 40 * t) if x in (1, fw - 2) and 0 < y < fh - 1 else hide(WARP, 1)
        if face != "down" and y == fh // 2 and x % 2 == 0:
            return lit(WARP[0], 110 + 40 * t)
        return None

    p.box("socket", [-2.5, -0.5, -5], [5, 1, 10], sh(BASE))
    big = p.bone("sac0", pivot=(0, 0, 0))
    p.box(big, [-2, 0.5, -2], [4, 3, 4], mat(WARP, sac))
    p.box(big, [-1.5, 3.5, -1.5], [3, 1, 3], mat(WARP, sac))
    small = [(-3.5, 0, 2)] if t == 1 else [(-3.5, 0, 2), (3, 0, 2)] if t == 2 else [(-3.5, 0, 3), (3, 0, 2), (0.5, -2.5, 2), (0.5, 2.5, 2)]
    for i, (z, x, hgt) in enumerate(small):
        b = p.bone(f"sac{i + 1}", pivot=(x, 0, z))
        p.box(b, [x - 1.5, 0.5, z - 1.5], [3, hgt, 3], mat(WARP, sac))
    curls = [(0, 10)] if t == 1 else [(-1, 10), (1, -14)] if t == 2 else [(-1, 10), (1, -14), (0, 26)]
    clips = {}
    for i, (x, lean) in enumerate(curls):
        chain(p, f"vine{i}_", big, (x, 4.5, 0.5 - i), [(3, 1, 1, [-18, 0, lean]), (2 + t, 1, 1, [34, 0, lean]), (2, 1, 1, [44, 0, 0])],
              lambda j, n: mat(WARP) if j < n - 1 else mat(WARP, lambda f, xx, y, fw, fh: lit(ENDER, 255) if f == "up" or y == 0 else None))
        clips[f"vine{i}_0"] = [(0, [0, 0, 0]), (1.0, [6, 0, 5]), (2.0, [0, 0, 0]), (3.0, [-6, 0, -5]), (4.0, [0, 0, 0])]
    clips["sac0"] = [(0, [0, 0, 0]), (2.0, [3, 0, 0]), (4.0, [0, 0, 0])]
    p.clip("idle", 4.0, clips, loop=True)
    finish(p, "DETAIL", 0.45, "nether2", 0.55, 0, False, min_w=64, glow=True)


# ------------------------------------------------------------------------------------------------ Soul Howl
# Worn under the throat (angle 180): +Y points down and out of the neck, -Z toward the head.

def soul_howl(t):
    """A throat drum: a pale pouch bound in bone hoops, slit down each side, with soul light showing through the slits.
    II adds a second lobe and a third hoop; III adds a bone resonator prong each side and the whole pouch glows."""
    p = Part(name("soul_howl", t))

    def pouch(face, x, y, fw, fh):
        if face in ("east", "west") and x % 2 == 1 and 0 < y:
            return lit(SOUL_HI if y % 2 else SOUL, 170 + 40 * t)
        if t >= 3 and face == "up" and (x + y) % 2 == 0:
            return lit(SOUL, 200)
        return None

    b = p.bone("drum", pivot=(0, 0, 2))
    p.box(b, [-2.5, 0, -3], [5, 3, 6], sh(ACCENT, pouch))
    if t >= 2:
        p.box(b, [-2, 3, -2], [4, 2, 4], sh(ACCENT, pouch))
    for z in ((-2, 1) if t == 1 else (-2.5, -0.5, 1.5)):
        p.box(b, [-3, 0.5, z], [6, 1, 1], horn())
        for s in (-1, 1):
            p.box(b, [s * 3 - 0.5, 0, z], [1, 3, 1], horn())
    if t >= 3:
        for s in (-1, 1):
            chain(p, f"prong{'l' if s < 0 else 'r'}_", b, (s * 3, 1, -2.5), [(3, 1, 1, [-70, 0, s * -20]), (3, 1, 1, [-20, 0, 0])], lambda j, n: horn())
    p.clip("flare", 1.0, {"drum": [(0, [0, 0, 0]), (0.15, [-16, 0, 0]), (0.7, [-12, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 3.0, {"drum": [(0, [0, 0, 0]), (1.5, [-4, 0, 0]), (3.0, [0, 0, 0])]}, loop=True)
    finish(p, "DETAIL", 0.4, "nether2", 0.86, 180, False, view="nthroat", min_w=64, glow=True)


# ------------------------------------------------------------------------------------------------ Thermal Sails

def thermal_sails(t):
    """A short, broad wing of skin on dark ribs. The trailing edge is burnt through to a glowing ember hem, and
    the skin is pocked with scorch holes. The hem widens with the tier (2, 3, 4 pixels); II adds a wrist claw, III a
    second claw and ember beads along the fingers."""
    p = Part(name("thermal_sails", t))
    arm, hand = 11, 14
    wing_bones(p, arm)
    fingers = [(4, 15.0), (42, 16.0), (84, 13.0)]
    hem = 1 + t

    def hand_web(a, b, na, nb):
        r, th = math.hypot(a + 0.5, b + 0.5), math.degrees(math.atan2(b + 0.5, a + 0.5))
        edge = fan_edge(th, fingers, 3.0)
        if r > edge:
            return None
        if r > edge - hem:
            return ("fixed", EMBER_HI if r > edge - 1.2 else EMBER if r > edge - hem + 1 else EMBER_LO)
        for fa, _ in fingers[1:]:
            if abs(r * math.sin(math.radians(th - fa))) < 0.6:
                return ("fixed", EMBER) if t >= 3 and int(r) % 4 == 2 else (SHADOW, BASE)
        if h3(a, b) % 23 == 0 and r > 4:
            return None
        return (MID if (a + b) % 5 else SHADOW, ACCENT)

    def hand_glow(a, b):
        r, th = math.hypot(a + 0.5, b + 0.5), math.degrees(math.atan2(b + 0.5, a + 0.5))
        return 90 if fan_edge(th, fingers, 3.0) - hem < r else 0

    def depth(a, na):
        return 9 + 5 * a / (na - 1) - 2.0 * math.sin(math.pi * a / (na - 1))

    def arm_web(a, b, na, nb):
        d = depth(a, na)
        if b >= d:
            return None
        if b >= d - hem:
            return ("fixed", EMBER_HI if b >= d - 1.2 else EMBER if b >= d - hem + 1 else EMBER_LO)
        if h3(a, b, 3) % 23 == 0 and b > 2:
            return None
        return (MID if (a + b) % 5 else SHADOW, ACCENT)

    p.box("wing_arm", [0, -1, -1], [arm, 2, 2], sh(BASE))
    p.box("wing_arm", [0, 0, 1], [arm, 0, 15], pl(arm_web, lambda a, b: 90 if b >= depth(a, arm) - hem else 0))
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))
    p.box("wing_hand", [arm, -0.5, -1], [hand, 1, 2], mat(CRUST))
    p.box("wing_hand", [arm, 0, 0], [17, 0, 17], pl(hand_web, hand_glow))
    for fa, fr in fingers[1:]:
        p.box("wing_hand", [arm, -0.5, -0.5], [int(fr) - hem, 1, 1], mat(CRUST), rotation=[0, -fa, 0], pivot=[arm, 0, 0])
    if t >= 2:
        p.box("wing_arm", [arm - 1, 0, -3], [1, 1, 2], horn(), rotation=[0, -25, 0], pivot=[arm, 0, -1])
    if t >= 3:
        p.box("wing_hand", [arm + 5, 0, -3], [1, 1, 2], horn(), rotation=[0, -15, 0], pivot=[arm + 5, 0, -1])
    finish(p, "WING", 0.75, "nether2", 0.62, 40, True, view="top", min_w=64, glow=True)


ALL = [cinder_hide, hollow_bones, slag_plates, magma_treads, fungal_maw, warp_gland, soul_howl, thermal_sails]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        for tier in (1, 2, 3):
            fn(tier)
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
