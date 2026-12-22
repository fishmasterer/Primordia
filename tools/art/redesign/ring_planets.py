"""The part families of Selke, Scald and Brumal (Voyage step 4 and 7): four parts each, drawn by hand at one tier.

Usage: python3 tools/art/redesign/ring_planets.py   (from the repository root)
Output: assets/primordia/parts/abyssal_*, scoria_* and mammoth_*.

Each family has a body cover (the part that keeps its planet's hazard off), a display piece, a leg and a mouth, like
Hush's Lithic parts (hush.py). Hides take the creature's own colours, dark on their channel's ramp; each family keeps
one fixed signature colour: Abyssal sea-green light, Scoria ember, Mammoth ivory and ice.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
import nether  # noqa: E402
from kit import Part, finish, sh, chain, chain_z, gable, fix, leg_bones, BASE, ACCENT  # noqa: E402
from heads import BITE  # noqa: E402
from nether import mat, lit, h3  # noqa: E402

# Signature materials: (top, side, underside), painted on a channel of the creature's own colours.
DEEP_HIDE = ((0x2E, 0x3C, 0x70), (0x22, 0x2C, 0x56), (0x16, 0x1C, 0x3A))
PALE_BELLY = ((0xC8, 0xD2, 0xE0), (0xA0, 0xAC, 0xC0), (0x78, 0x84, 0x9A))
BASALT = ((0x3A, 0x34, 0x38), (0x28, 0x24, 0x28), (0x18, 0x15, 0x18))
RUST = ((0x8A, 0x44, 0x2A), (0x66, 0x30, 0x1E), (0x40, 0x1E, 0x14))
WOOL = ((0xEE, 0xF0, 0xF4), (0xC8, 0xCE, 0xD8), (0x96, 0xA0, 0xB0))
SLATE_FUR = ((0x9A, 0xA6, 0xB8), (0x76, 0x82, 0x96), (0x52, 0x5C, 0x70))
for m, ch in ((DEEP_HIDE, BASE), (PALE_BELLY, ACCENT), (BASALT, BASE), (RUST, ACCENT), (WOOL, BASE), (SLATE_FUR, ACCENT)):
    nether.PAINTED[m] = ch
BIO_HI, BIO, BIO_LO = (0xC8, 0xFF, 0xE6), (0x5C, 0xF2, 0xB8), (0x1E, 0xA0, 0x84)
EMBER_HI, EMBER, EMBER_LO = (0xFF, 0xD0, 0x5A), (0xFF, 0x8A, 0x1E), (0xC4, 0x3C, 0x10)
ICE_HI, ICE = (0xE6, 0xF8, 0xFF), (0x9A, 0xD8, 0xFF)
IVORY, IVORY_SH = (0xF4, 0xEC, 0xD8), (0xC8, 0xBC, 0xA0)


def spots(hi, lo, period, a=200):
    """Lit dots scattered over the top and one row low on the sides."""
    def o(face, x, y, fw, fh):
        if face == "up" and h3(x, y) % period == 0:
            return lit(hi if h3(x, y, 1) % 2 else lo, a)
        if face in ("east", "west") and y == fh - 1 and x % 3 == 1:
            return lit(lo, a - 40)
        return None
    return o


def ivory(face, x, y, fw, fh):
    return fix(IVORY if face == "up" or y < fh - 1 else IVORY_SH)


# ================================================================================================ Abyssal (Selke)

def abyssal_hide():
    """A sleek pressure hide: three lapped plates closing over the back, a tall dorsal fin whose rays are lit, and a pair
    of pale side fins swept back along each flank under a row of light organs. It takes the deep sea's weight."""
    p = Part("abyssal_hide")
    for i, (z, half, crest) in enumerate(((-8, 5, 2), (-3, 6, 2.5), (3, 4, 1.5))):
        b = p.bone(f"plate{i}", pivot=(0, 0, z), rotation=[-5, 0, 0])
        gable(p, b, z, 6, half, 1, 15, mat(DEEP_HIDE, spots(BIO_HI, BIO, 13)), crest=crest)
        for s in (-1, 1):
            p.box(b, [s * half - 1, -3, z + 0.5], [2, 4, 5], mat(DEEP_HIDE, spots(BIO, BIO_LO, 40)), rotation=[0, 0, s * 10], pivot=[s * half, 1, z])
            if i < 2:
                p.box(b, [s * (half + 1.5) - 1.5, -2.5, z + 2], [3, 1, 4], mat(PALE_BELLY), rotation=[-12, s * 32, s * -24], pivot=[s * half, -2, z + 2])
                p.box(b, [s * (half + 2) - 1, -2.5, z + 5.5], [2, 1, 3], mat(PALE_BELLY, lambda f, x, y, fw, fh: lit(BIO, 210) if f == "south" else None),
                      rotation=[-12, s * 32, s * -24], pivot=[s * half, -2, z + 2])

    def rays(face, x, y, fw, fh):
        return lit(BIO_HI if y == 0 else BIO, 210) if face in ("east", "west") and x % 3 == 1 and y < fh - 1 else None

    b = p.bone("ridge", pivot=(0, 1, 0))
    for z, ln, hgt in ((-7, 3, 2), (-4, 4, 4), (0, 3, 3), (3, 4, 2)):
        p.box(b, [-0.5, 1.5, z], [1, hgt, ln], mat(PALE_BELLY, rays), rotation=[-14, 0, 0], pivot=[0, 1.5, z])
    p.clip("brace", 1.0, {f"plate{i}": [(0, [0, 0, 0]), (0.2, [-7, 0, 0]), (0.8, [-7, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    p.clip("idle", 3.0, {"ridge": [(0, [0, 0, 0]), (1.5, [0, 0, 5]), (3.0, [0, 0, 0])]}, loop=True)
    finish(p, "BODY", 0.3, "ring", 0.5, 0, False, min_w=64, glow=True)


def abyssal_ribbons():
    """Three long ribbons that trail and curl from one root, each ending in a light: they sway as the body moves, and
    a whole dance is written in them."""
    p = Part("abyssal_ribbons")
    p.box("socket", [-2, 0, -1.5], [4, 1, 3], mat(DEEP_HIDE))
    for i, (x, lean) in enumerate(((-1.5, 14), (0, 0), (1.5, -14))):
        tip = chain(p, f"ribbon{i}_", "socket", (x, 1, 0), [(3, 1, 1, [10, 0, lean]), (3, 1, 1, [18, 0, lean * 0.5]), (3, 1, 1, [22, 0, 0])],
                    lambda j, n: mat(DEEP_HIDE if j < 2 else PALE_BELLY))
        p.box(tip, [x - 1, 1 + 7.5, -1], [2, 2, 2], mat(PALE_BELLY, lambda f, xx, y, fw, fh: lit(BIO_HI if y == 0 else BIO, 240)))
    p.clip("flare", 1.0, {f"ribbon{i}_0": [(0, [0, 0, 0]), (0.25, [-30, 0, (i - 1) * 25]), (0.6, [20, 0, (1 - i) * 25]), (1, [0, 0, 0])] for i in range(3)})
    p.clip("idle", 2.6, {f"ribbon{i}_1": [(0, [0, 0, 0]), (1.3, [8, 0, (i - 1) * 6]), (2.6, [0, 0, 0])] for i in range(3)}, loop=True)
    finish(p, "DETAIL", 0.5, "ring", 0.3, 0, False, view="display", min_w=64, glow=True)


def abyssal_paddles():
    """A short thick limb ending in a broad webbed paddle: three pale rays with dark web between, lit at the tips. It
    walks a reef and rows through open water."""
    p = Part("abyssal_paddles")
    k = leg_bones(p, (4, 5, 4), (3, 5, 3), up_paint=mat(DEEP_HIDE), lo_paint=mat(DEEP_HIDE, spots(BIO, BIO_LO, 7)))
    p.box("ik_upper", [-2.5, -2, -2.5], [5, 2, 5], sh(BASE))
    p.box("ik_foot", [-4, 0, -6], [8, 1, 7], mat(DEEP_HIDE, lambda f, x, y, fw, fh: lit(BIO_LO, 140) if f == "down" else None))
    for x in (-3.5, 0, 3.5):
        p.box("ik_foot", [x - 0.5, 0.5, -7.5], [1, 1, 7], mat(PALE_BELLY, lambda f, xx, y, fw, fh: lit(BIO_HI, 230) if f == "north" else None),
              rotation=[0, -x * 5, 0], pivot=[x, 0, -1])
    finish(p, "LEG", 0.7, "ring", view="nleg", glow=True)


def abyssal_jaws():
    """An angler's face: a short dark skull over an underjaw far too big for it, long uneven needle teeth that cross
    outside the lips, frilled gills at the hinge, and a light on a bent stalk to bring prey close."""
    p = Part("abyssal_jaws")
    p.bone("jaw", pivot=(0, 0, 1))
    tooth = sh(BASE, ivory)
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-3.5, 0.5, -7], [7, 3, 4], mat(DEEP_HIDE))
    p.box("socket", [-2.5, 0.5, -9], [5, 2, 3], mat(DEEP_HIDE))
    tip = chain(p, "lure", "socket", (0, 3.5, -4), [(4, 1, 1, [-18, 0, 0]), (3, 1, 1, [-50, 0, 0]), (2, 1, 1, [-52, 0, 0])], lambda j, n: mat(DEEP_HIDE))
    p.box(tip, [-1, 3.5 + 7.5, -5], [2, 2, 2], mat(PALE_BELLY, lambda f, x, y, fw, fh: lit(BIO_HI, 250)))
    p.box("jaw", [-4.5, -4, -5], [9, 3, 6], mat(DEEP_HIDE))
    p.box("jaw", [-4, -4, -10], [8, 2, 6], mat(PALE_BELLY, spots(BIO, BIO_LO, 30)))
    for s in (-1, 1):
        for x, z, ln in ((3.5, -9.5, 4), (1.2, -9.8, 3), (3.5, -7, 3)):
            p.box("jaw", [s * x - 0.5, -2, z], [1, ln, 1], tooth, rotation=[8, 0, s * -7], pivot=[s * x, -2, z])
        p.box("socket", [s * 2.2 - 0.5, -2.5, -8.8], [1, 3, 1], tooth, rotation=[-6, 0, s * 6], pivot=[s * 2, 0.5, -8])
        for j, ln in enumerate((4, 3)):
            p.box("jaw", [s * 4.5 - 0.5, -3.5 + j * 2, -2], [1, 1, ln], mat(PALE_BELLY, lambda f, x, y, fw, fh: lit(BIO, 210) if f == "south" else None),
                  rotation=[0, s * 34, 0], pivot=[s * 4.5, -3, -2])
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.8, {"jaw": [(0, [0, 0, 0]), (0.8, [-10, 0, 0]), (1.6, [-8, 0, 0]), (2.2, [0, 0, 0]), (2.8, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="CARNIVORE", min_w=64, glow=True)


# ================================================================================================ Scoria (Scald)

def scoria_crust():
    """Broken lava armour: slabs of basalt heaved up on either side of a molten seam, no two at the same height, with
    leaning clinker columns along the spine and rust scales down the flanks. The heat shows only through the gaps."""
    p = Part("scoria_crust")

    def cracks(face, x, y, fw, fh):
        if face == "up" and (x * 2 + y) % 11 == 0 and h3(x, y) % 3:
            return lit(EMBER_LO, 200)
        return None

    p.box("socket", [-3.5, 0, -7], [7, 1, 15], mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER_HI if h3(x, y) % 4 == 0 else EMBER, 235)))
    for i, (z, half, crest, twist) in enumerate(((-8, 5, 2.5, 5), (-4, 6, 3.5, -6), (0, 5, 2.5, 7), (4, 4, 2, -5))):
        b = p.bone(f"block{i}", pivot=(0, 0, z), rotation=[-7, twist, 0])
        gable(p, b, z, 3, half, 2, 14, mat(BASALT, cracks), crest=crest, inset=0.5)
        for s in (-1, 1):
            p.box(b, [s * half - 1, -2.5 - i % 2, z], [2, 4, 3], mat(RUST), rotation=[0, 0, s * 14], pivot=[s * half, 1, z])
    hot = mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER_HI, 240) if f == "up" else None)
    for i, (x, z, ln, w, lean) in enumerate(((-1.5, -6, 4, 2, 16), (1.5, -2.5, 6, 2, -12), (-1.5, 1, 5, 2, 18), (1, 5, 3, 1, -16))):
        chain(p, f"column{i}_", f"block{i}", (x, 1.5, z), [(ln - 2, w, w, [-22, 0, lean]), (3, max(1, w - 1), max(1, w - 1), [-10, 0, 0])],
              lambda j, n: mat(BASALT) if j == 0 else hot)
    p.clip("brace", 1.0, {f"block{i}": [(0, [0, 0, 0]), (0.2, [-8, 0, 0]), (0.8, [-8, 0, 0]), (1, [0, 0, 0])] for i in range(4)})
    finish(p, "BODY", 0.3, "ring", 0.5, 0, False, min_w=64, glow=True)


def scoria_vents():
    """A cluster of three chimneys of different heights that open like a crown and blaze from inside: the flare of a
    world that is always burning."""
    p = Part("scoria_vents")
    p.box("socket", [-3, 0, -3], [6, 1, 6], mat(BASALT))
    for i, (x, z, hgt, lean) in enumerate(((-1.5, -1, 5, 10), (1.5, -0.5, 4, -12), (0, 1.5, 3, 0))):
        b = p.bone(f"vent{i}", pivot=(x, 1, z), rotation=[lean * 0.3, 0, lean])
        p.box(b, [x - 1, 1, z - 1], [2, hgt, 2], mat(BASALT if i != 1 else RUST,
              lambda f, xx, y, fw, fh: lit(EMBER_HI, 255) if f == "up" else lit(EMBER_LO, 170) if y == 0 and xx % 2 else None))
        p.box(b, [x - 1.5, hgt, z - 1.5], [3, 1, 3], mat(BASALT, lambda f, xx, y, fw, fh: lit(EMBER, 230) if f == "up" else None))
    p.clip("flare", 1.0, {f"vent{i}": [(0, [0, 0, 0]), (0.15, [0, 0, (i - 1) * 22 + (12 if i == 2 else 0)]), (0.7, [0, 0, (i - 1) * 16]), (1, [0, 0, 0])] for i in range(3)})
    p.clip("idle", 3.0, {"vent0": [(0, [0, 0, 0]), (1.5, [0, 0, 3]), (3.0, [0, 0, 0])]}, loop=True)
    finish(p, "DETAIL", 0.4, "ring", 0.5, 0, False, view="display", min_w=64, glow=True)


def scoria_striders():
    """A stocky basalt leg on a wide flat foot whose sole stays red-hot: it stands on lava the way a strider does. A
    rust knee guard and four short clinker toes."""
    p = Part("scoria_striders")

    def sole(face, x, y, fw, fh):
        if face == "down":
            return lit(EMBER_HI if h3(x, y) % 3 == 0 else EMBER, 240)
        if face != "up" and y == fh - 1:
            return lit(EMBER_LO, 210)
        return None

    k = leg_bones(p, (4, 6, 4), (3, 6, 3), up_paint=mat(BASALT), lo_paint=mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER, 180) if f == "north" and h3(x, y) % 5 == 0 else None))
    p.box("ik_upper", [-2.5, -3, -2.5], [5, 3, 5], sh(BASE))
    p.box("ik_lower", [-2, k - 2, -2.5], [4, 3, 1], mat(RUST))
    p.box("ik_foot", [-3.5, 0, -4.5], [7, 2, 8], mat(BASALT, sole))
    for x in (-3, -1, 1, 3):
        p.box("ik_foot", [x - 0.5, 0, -6], [1, 1, 2], mat(RUST, lambda f, xx, y, fw, fh: lit(EMBER, 220) if f == "north" else None))
    finish(p, "LEG", 0.85, "ring", view="nleg", glow=True)


def scoria_grinder():
    """A furnace of a face: a stepped basalt muzzle under a split rust brow, two chimney nostrils that smoulder, and an
    underjaw like an anvil whose blunt teeth stand outside the lip, with fire down the throat when it drops."""
    p = Part("scoria_grinder")
    p.bone("jaw", pivot=(0, 0, 1))
    fire = lambda f, x, y, fw, fh: lit(EMBER_HI if h3(x, y) % 3 == 0 else EMBER, 250)  # noqa: E731
    molar = mat(RUST, lambda f, x, y, fw, fh: lit(EMBER_HI, 235) if f == "up" else lit(EMBER, 210) if f != "down" and y == 0 else None)
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4, 0, -6], [8, 3, 3], mat(BASALT))
    p.box("socket", [-3, 0, -8], [6, 2, 3], mat(BASALT))
    p.box("socket", [-2.5, -0.5, -7], [5, 1, 6], mat(BASALT, fire))
    for s in (-1, 1):
        p.box("socket", [s * 2.5 - 2, 3, -6], [4, 2, 3], mat(RUST), rotation=[14, s * 16, s * -12], pivot=[s * 2.5, 3, -4])
        p.box("socket", [s * 1.5 - 1, 1.5, -8], [2, 2, 2], mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER_HI, 250) if f == "up" else None),
              rotation=[-18, 0, s * -10], pivot=[s * 1.5, 1.5, -7])
        p.box("jaw", [s * 4.5 - 1, -3, -2.5], [2, 4, 3], mat(RUST), rotation=[0, 0, s * 8], pivot=[s * 4.5, -1, 0])
        p.box("jaw", [s * 3.5 - 1, -1.5, -8.5], [2, 3, 2], molar)
        p.box("jaw", [s * 4 - 0.5, -1.5, -5.5], [1, 2, 2], molar)
    p.box("jaw", [-4, -4, -5], [8, 3, 6], mat(BASALT))
    p.box("jaw", [-4.5, -3.5, -9], [9, 2, 5], mat(BASALT))
    p.box("jaw", [-1, -1.5, -8.5], [2, 1, 1], molar)
    p.box("jaw", [-1.5, -5, -7], [3, 2, 3], mat(RUST))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.0, {"jaw": [(0, [0, 0, 0]), (0.4, [-6, 4, 0]), (0.9, [-5, -4, 0]), (1.4, [-6, 4, 0]), (2.0, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="OMNIVORE", min_w=64, glow=True)


# ================================================================================================ Mammoth (Brumal)

def mammoth_pelt():
    """A deep shaggy coat: a shoulder hump and two lower layers, each lapping the next, a mane of tufts blown back along
    the spine, and guard hair hanging down the flanks in locks of uneven length with frost on the ends. Nothing on
    Brumal is warm except what wears this."""
    p = Part("mammoth_pelt")

    def strands(face, x, y, fw, fh):
        """Hair: frosted ends, and strands a shade apart so a flank never reads as a board."""
        if face not in ("up", "down") and y == fh - 1 and x % 2 == 0:
            return fix(ICE_HI)
        if face not in ("up", "down") and (x + h3(x, fh) % 2) % 3 == 0:
            return kit.grey(kit.DEEP, ACCENT)
        return None

    for i, (z, half, crest) in enumerate(((-8, 6, 4), (-3, 6, 3), (2, 5, 2))):
        b = p.bone(f"layer{i}", pivot=(0, 0, z), rotation=[-8, 0, 0])
        gable(p, b, z, 6, half, 3, 18, mat(WOOL), crest=crest)
        for s in (-1, 1):
            for j, (dz, ln, tilt) in enumerate(((0, 6 - i % 2, 10), (3, 8 - i, 5))):
                p.box(b, [s * half - 1, 1 - ln, z + dz], [2, ln, 3], mat(SLATE_FUR, strands), rotation=[4 - j * 8, 0, s * tilt], pivot=[s * half, 1, z + dz])
                p.box(b, [s * (half + 0.3) - 0.5, -ln - 0.5, z + dz + 0.5], [1, 2, 2], mat(SLATE_FUR, strands), rotation=[4 - j * 8, 0, s * tilt], pivot=[s * half, 1, z + dz])
        for j, dx in enumerate((-1.5, 1)):
            p.box(b, [dx - 1, crest - 1.5, z + j * 2.5], [2, 3, 2], mat(SLATE_FUR if j else WOOL), rotation=[-38, 0, -dx * 8], pivot=[dx, crest - 1, z + j * 2.5])
    p.clip("brace", 1.0, {f"layer{i}": [(0, [0, 0, 0]), (0.2, [-6, 0, 0]), (0.8, [-6, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(p, "BODY", 0.35, "ring", 0.5, 0, False, min_w=64)


def mammoth_horn():
    """A great hollow horn that curls up and forward from a furred base, banded with ice: blown across the ice fields,
    it calls a herd from the horizon."""
    p = Part("mammoth_horn")
    p.box("socket", [-2, 0, -2], [4, 2, 4], mat(SLATE_FUR))
    tip = chain(p, "horn", "socket", (0, 2, 0), [(4, 3, 3, [-25, 0, 0]), (4, 2, 2, [-35, 0, 0]), (3, 2, 2, [-30, 0, 0]), (3, 1, 1, [-20, 0, 0])],
                lambda j, n: sh(BASE, (lambda f, x, y, fw, fh: fix(ICE) if f != "up" and f != "down" and y == 0 else ivory(f, x, y, fw, fh))))
    p.clip("flare", 1.0, {"horn0": [(0, [0, 0, 0]), (0.2, [22, 0, 0]), (0.7, [18, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 3.2, {"horn1": [(0, [0, 0, 0]), (1.6, [-3, 0, 0]), (3.2, [0, 0, 0])]}, loop=True)
    finish(p, "DETAIL", 0.5, "ring", 0.86, 0, False, view="display", min_w=64)


def mammoth_pillars():
    """A column of a leg, as thick at the ankle as at the hip, under a skirt of fur, on a round foot with four ivory
    nails. It carries a great weight under Brumal's pull."""
    p = Part("mammoth_pillars")
    k = leg_bones(p, (5, 6, 5), (5, 6, 5), up_paint=mat(WOOL), lo_paint=mat(SLATE_FUR))
    p.box("ik_upper", [-3.5, -4, -3.5], [7, 4, 7], mat(WOOL, lambda f, x, y, fw, fh: fix(ICE_HI) if f not in ("up", "down") and y == fh - 1 and x % 2 == 0 else None))
    p.box("ik_lower", [-3, k - 3, -3], [6, 2, 6], mat(SLATE_FUR))
    p.box("ik_foot", [-3, 0, -3.5], [6, 2, 7], mat(SLATE_FUR))
    for x in (-2.5, -0.9, 0.7, 2.3):
        p.box("ik_foot", [x - 0.4, 0, -4], [1, 1, 1], sh(BASE, ivory))
    finish(p, "LEG", 0.9, "ring", view="nleg")


def mammoth_tusks():
    """A shaggy muzzle with a short banded trunk, and two long ivory tusks that leave the cheeks, dip and sweep up in
    front of it, for clearing snow from what grows under it."""
    p = Part("mammoth_tusks")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-3, 1, -6], [6, 4, 3], mat(WOOL))
    p.box("socket", [-2, 4, -5], [4, 2, 4], mat(WOOL), rotation=[-16, 0, 0], pivot=[0, 4, -3])

    def band(face, x, y, fw, fh):
        return kit.grey(kit.DEEP, ACCENT) if face not in ("up", "down") and y % 2 == 1 else None

    chain(p, "trunk", "socket", (0, 3.5, -6), [(3, 4, 3, [-38, 0, 0]), (3, 3, 3, [14, 0, 0]), (3, 2, 2, [-14, 0, 0]), (2, 2, 2, [-40, 0, 0])],
          lambda j, n: mat(SLATE_FUR, band), sign=-1)
    p.box("jaw", [-2.5, -2, -4], [5, 2, 5], mat(SLATE_FUR))
    p.box("jaw", [-1.5, -3.5, -3.5], [3, 2, 2], mat(WOOL))
    for s in (-1, 1):
        p.box("socket", [s * 3.5 - 1.5, 0, -5.5], [3, 3, 3], mat(WOOL))
        chain_z(p, f"tusk{'l' if s < 0 else 'r'}_", "socket", (s * 3.5, 1, -5),
                [(4, 2, 2, [-34, s * -14, 0]), (4, 2, 2, [28, 0, 0]), (3, 1, 1, [36, s * 14, 0]), (2, 1, 1, [28, s * 10, 0])], lambda j, n: sh(BASE, ivory))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.4, {"jaw": [(0, [0, 0, 0]), (0.4, [-5, 3, 0]), (0.9, [-4, -3, 0]), (1.4, [-5, 3, 0]), (1.9, [0, 0, 0]), (2.4, [0, 0, 0])]})
    finish(p, "MOUTH", 0.35, "ring", view="nmouth", diet="HERBIVORE", min_w=64)


ALL = [abyssal_hide, abyssal_ribbons, abyssal_paddles, abyssal_jaws, scoria_crust, scoria_vents, scoria_striders, scoria_grinder,
       mammoth_pelt, mammoth_horn, mammoth_pillars, mammoth_tusks]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
