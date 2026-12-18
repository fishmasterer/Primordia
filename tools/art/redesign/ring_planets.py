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
from kit import Part, finish, sh, chain, fix, leg_bones, BASE, ACCENT  # noqa: E402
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
    """A smooth pressure hide: two long overlapping plates with a pale underskirt and rows of light organs, and a low
    dorsal ridge. It takes the deep sea's weight."""
    p = Part("abyssal_hide")
    for i, (z, w) in enumerate(((-8, 10), (-1, 11))):
        b = p.bone(f"plate{i}", pivot=(0, 0, z), rotation=[-4, 0, 0])
        p.box(b, [-w / 2, 0, z], [w, 1, 8], mat(DEEP_HIDE, spots(BIO_HI, BIO, 9)))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 1, -4, z + 0.5], [2, 5, 7], mat(PALE_BELLY, spots(BIO, BIO_LO, 11)), rotation=[0, 0, s * 18], pivot=[s * w / 2, 1, z])
    b = p.bone("ridge", pivot=(0, 1, 0))
    p.box(b, [-0.5, 1, -6], [1, 2, 10], mat(DEEP_HIDE, lambda f, x, y, fw, fh: lit(BIO, 200) if f == "up" and x % 3 == 0 else None))
    p.box(b, [-0.5, 3, -3], [1, 1, 5], mat(DEEP_HIDE))
    p.clip("brace", 1.0, {f"plate{i}": [(0, [0, 0, 0]), (0.2, [-7, 0, 0]), (0.8, [-7, 0, 0]), (1, [0, 0, 0])] for i in range(2)})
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
    finish(p, "DETAIL", 0.5, "ring", 0.3, 0, False, view="nthroat", min_w=64, glow=True)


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
    """A wide gulping mouth: a short dark snout, a hinged lower jaw far too big for it, long needle teeth and a single
    light at the chin to bring prey close."""
    p = Part("abyssal_jaws")
    p.bone("jaw", pivot=(0, 0, 1))

    def needles(face, x, y, fw, fh):
        if face in ("north", "east", "west") and x % 2 == 0:
            return fix(IVORY)
        return None

    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4.5, 0.5, -8], [9, 3, 5], mat(DEEP_HIDE))
    p.box("socket", [-4, -1.5, -8], [8, 2, 1], mat(DEEP_HIDE, needles))
    p.box("jaw", [-5, -4, -9], [10, 2, 9], mat(PALE_BELLY))
    p.box("jaw", [-4.5, -2, -9], [9, 2, 1], mat(PALE_BELLY, needles))
    for s in (-1, 1):
        p.box("jaw", [s * 5 - 0.5, -4, -6], [1, 4, 5], mat(DEEP_HIDE))
    p.box("jaw", [-1, -5.5, -8], [2, 2, 2], mat(DEEP_HIDE, lambda f, x, y, fw, fh: lit(BIO_HI, 250)))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.8, {"jaw": [(0, [0, 0, 0]), (0.8, [-10, 0, 0]), (1.6, [-8, 0, 0]), (2.2, [0, 0, 0]), (2.8, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="CARNIVORE", min_w=64, glow=True)


# ================================================================================================ Scoria (Scald)

def scoria_crust():
    """Rough cooled-lava armour: four uneven blocks over the back with rust flanks, split by cracks that still glow,
    and a row of clinker spikes along the spine."""
    p = Part("scoria_crust")

    def cracks(face, x, y, fw, fh):
        if face == "up" and (x * 2 + y) % 7 == 0 and h3(x, y) % 3:
            return lit(EMBER if h3(x, y) % 2 else EMBER_HI, 230)
        if face in ("east", "west") and y == fh - 1 and x % 2 == 0:
            return lit(EMBER_LO, 190)
        return None

    for i, (z, w, hgt) in enumerate(((-8, 9, 2), (-4, 11, 3), (1, 10, 2), (5, 8, 2))):
        b = p.bone(f"block{i}", pivot=(0, 0, z), rotation=[-4, 0, (i % 2 * 2 - 1) * 3])
        p.box(b, [-w / 2, 0, z], [w, hgt, 4], mat(BASALT, cracks))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 1, -3, z + 0.5], [2, 4, 3], mat(RUST, cracks), rotation=[0, 0, s * 15], pivot=[s * w / 2, 1, z])
        p.box(b, [-0.5, hgt, z + 1], [1, 2 if i % 2 else 1, 2], mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER_HI, 240) if f == "up" else None))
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
    finish(p, "DETAIL", 0.4, "ring", 0.5, 0, False, view="nthroat", min_w=64, glow=True)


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
    """A heavy boxy muzzle built to chew rock and whatever lives on it: a rust brow, two blunt rows of basalt teeth, and
    a furnace glow down the throat when the jaw drops."""
    p = Part("scoria_grinder")
    p.bone("jaw", pivot=(0, 0, 1))

    def teeth(face, x, y, fw, fh):
        if face in ("north", "east", "west") and x % 2 == 1:
            return lit(EMBER, 200)
        return None

    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4.5, 0, -7], [9, 4, 4], mat(BASALT))
    p.box("socket", [-5, 3.5, -6], [10, 1, 4], mat(RUST))
    p.box("socket", [-3.5, -1, -7], [7, 1, 1], mat(BASALT, teeth))
    p.box("socket", [-2.5, -0.5, -4], [5, 1, 3], mat(BASALT, lambda f, x, y, fw, fh: lit(EMBER_HI, 250) if f == "down" else None))
    p.box("jaw", [-4.5, -3, -7], [9, 2, 7], mat(BASALT))
    p.box("jaw", [-3.5, -1, -7], [7, 1, 1], mat(RUST, teeth))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.0, {"jaw": [(0, [0, 0, 0]), (0.4, [-6, 4, 0]), (0.9, [-5, -4, 0]), (1.4, [-6, 4, 0]), (2.0, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="OMNIVORE", min_w=64, glow=True)


# ================================================================================================ Mammoth (Brumal)

def mammoth_pelt():
    """A deep shaggy coat in three thick layers, each hanging over the next, with long slate guard hair down the flanks
    and frost on the tips. Nothing on Brumal is warm except what wears this."""
    p = Part("mammoth_pelt")

    def frost(face, x, y, fw, fh):
        if face in ("east", "west", "south") and y == fh - 1 and x % 2 == 0:
            return fix(ICE_HI)
        if face == "up" and h3(x, y) % 8 == 0:
            return fix(ICE)
        return None

    for i, (z, w) in enumerate(((-8, 11), (-3, 13), (3, 11))):
        b = p.bone(f"layer{i}", pivot=(0, 0, z), rotation=[-6, 0, 0])
        p.box(b, [-w / 2, 0, z], [w, 3, 6], mat(WOOL, frost))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 1, -6, z + 0.5], [2, 7, 5], mat(SLATE_FUR, frost), rotation=[0, 0, s * 10], pivot=[s * w / 2, 1.5, z])
            p.box(b, [s * w / 2 - 0.5, -8, z + 1.5], [1, 3, 3], mat(SLATE_FUR, frost), rotation=[0, 0, s * 6], pivot=[s * w / 2, -5, z])
    p.box("layer1", [-3, 3, -2], [6, 2, 4], mat(WOOL, frost))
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
    finish(p, "DETAIL", 0.5, "ring", 0.86, 0, False, view="nthroat", min_w=64)


def mammoth_pillars():
    """A column of a leg, as thick at the ankle as at the hip, under a skirt of fur, on a round foot with four ivory
    nails. It carries a great weight under Brumal's pull."""
    p = Part("mammoth_pillars")
    k = leg_bones(p, (5, 6, 5), (5, 6, 5), up_paint=mat(WOOL), lo_paint=mat(SLATE_FUR))
    p.box("ik_upper", [-3.5, -4, -3.5], [7, 4, 7], mat(WOOL, lambda f, x, y, fw, fh: fix(ICE_HI) if f not in ("up", "down") and y == fh - 1 and x % 2 == 0 else None))
    p.box("ik_lower", [-3, k - 3, -3], [6, 2, 6], mat(SLATE_FUR))
    p.box("ik_foot", [-3, 0, -3.5], [6, 2, 6.5], mat(SLATE_FUR))
    for x in (-2.5, -0.9, 0.7, 2.3):
        p.box("ik_foot", [x - 0.4, 0, -4.2], [1, 1, 1], sh(BASE, ivory))
    finish(p, "LEG", 0.9, "ring", view="nleg")


def mammoth_tusks():
    """A broad furred muzzle with two long tusks that sweep down, forward and up again, for clearing snow from what
    grows under it."""
    p = Part("mammoth_tusks")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4, 0, -7], [8, 4, 4], mat(WOOL))
    p.box("socket", [-2, -1, -8], [4, 3, 2], mat(SLATE_FUR))
    p.box("jaw", [-3.5, -2.5, -6], [7, 2, 6], mat(SLATE_FUR))
    for s in (-1, 1):
        chain(p, f"tusk{'l' if s < 0 else 'r'}_", "socket", (s * 3.5, 0.5, -6),
              [(4, 2, 2, [150, 0, s * 12]), (4, 1, 1, [-40, 0, 0]), (3, 1, 1, [-45, 0, 0])], lambda j, n: sh(BASE, ivory))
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
