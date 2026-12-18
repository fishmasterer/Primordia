"""The part families of Verdance and Loft (Voyage step 8): four parts each, drawn by hand at one tier.

Usage: python3 tools/art/redesign/outer_planets.py   (from the repository root)
Output: assets/primordia/parts/mycel_* and aerial_*.

Like the ring planets' families (ring_planets.py), each has a body cover, a display piece, a leg and a mouth. Mycel
life is shelf fungus and root in the creature's own colours with a fixed yellow-green spore light, for a world with no
light under its canopy. Aerial life is membrane and down with a fixed dawn-pink edge, for a world of islands and wind.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
import nether  # noqa: E402
from kit import Part, finish, sh, chain, fix, leg_bones, BASE, ACCENT  # noqa: E402
from heads import BITE  # noqa: E402
from nether import mat, lit, h3  # noqa: E402

CAP = ((0x5A, 0x48, 0x3A), (0x42, 0x34, 0x2A), (0x2A, 0x20, 0x1A))
GILL = ((0xD8, 0xCE, 0xB4), (0xB0, 0xA4, 0x88), (0x84, 0x7A, 0x62))
MEMBRANE = ((0xF0, 0xE4, 0xD0), (0xD0, 0xC0, 0xA8), (0xA8, 0x98, 0x80))
DOWN = ((0x9C, 0xB4, 0xD0), (0x78, 0x90, 0xAE), (0x54, 0x6A, 0x88))
for m, ch in ((CAP, BASE), (GILL, ACCENT), (MEMBRANE, ACCENT), (DOWN, BASE)):
    nether.PAINTED[m] = ch
SPORE_HI, SPORE, SPORE_LO = (0xF0, 0xFF, 0xA8), (0xB4, 0xF0, 0x4A), (0x5E, 0x9A, 0x22)
DAWN_HI, DAWN = (0xFF, 0xE0, 0xEC), (0xFF, 0x9A, 0xC0)
HORN, HORN_SH = (0xF2, 0xD8, 0x8A), (0xC0, 0x9A, 0x4A)


def gills(face, x, y, fw, fh):
    """Lit gill lines under a cap and a few bright spores on top."""
    if face == "down" and x % 2 == 0:
        return lit(SPORE, 220)
    if face == "up" and h3(x, y) % 10 == 0:
        return lit(SPORE_HI, 230)
    if face in ("east", "west", "north", "south") and y == fh - 1 and x % 3 == 0:
        return lit(SPORE_LO, 180)
    return None


def horn(face, x, y, fw, fh):
    return fix(HORN if face == "up" or y < fh - 1 else HORN_SH)


def dawn_edge(face, x, y, fw, fh):
    if face in ("east", "west", "south") and y == fh - 1:
        return fix(DAWN if x % 2 else DAWN_HI)
    return None


# ================================================================================================ Mycel (Verdance)

def mycel_mantle():
    """Three shelf caps stepped down the back like bracket fungus on a trunk, each with lit gills under its rim, and
    pale skirts at the flanks. It sees by its own light where there is none."""
    p = Part("mycel_mantle")
    for i, (z, w, y) in enumerate(((-8, 9, 1), (-3, 12, 2), (3, 10, 1))):
        b = p.bone(f"cap{i}", pivot=(0, 0, z), rotation=[-5, 0, (i % 2 * 2 - 1) * 2])
        p.box(b, [-w / 2 + 1, 0, z + 0.5], [w - 2, y, 5], mat(GILL, gills))
        p.box(b, [-w / 2, y, z], [w, 1, 6], mat(CAP, gills))
        p.box(b, [-w / 2 + 2, y + 1, z + 1], [w - 4, 1, 4], mat(CAP, gills))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 1, -3, z + 1], [2, 4, 4], mat(GILL, gills), rotation=[0, 0, s * 16], pivot=[s * w / 2, 1, z])
    p.clip("brace", 1.0, {f"cap{i}": [(0, [0, 0, 0]), (0.2, [-7, 0, 0]), (0.8, [-7, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    p.clip("idle", 3.4, {"cap1": [(0, [0, 0, 0]), (1.7, [-2, 0, 0]), (3.4, [0, 0, 0])]}, loop=True)
    finish(p, "BODY", 0.3, "ring", 0.5, 0, False, min_w=64, glow=True)


def mycel_lures():
    """Two thin stalks that arc up and hang forward, each ending in a round fruiting light: they bob in the dark, and
    what comes to look is either a friend or a meal."""
    p = Part("mycel_lures")
    p.box("socket", [-2, 0, -1.5], [4, 1, 3], mat(CAP))
    for i, (x, lean) in enumerate(((-1, 12), (1, -12))):
        tip = chain(p, f"lure{i}_", "socket", (x, 1, 0), [(4, 1, 1, [-10, 0, lean]), (3, 1, 1, [-40, 0, lean * 0.5]), (3, 1, 1, [-50, 0, 0])],
                    lambda j, n: mat(CAP if j < 2 else GILL))
        p.box(tip, [x - 1.5, 1 + 8.5, -1.5], [3, 3, 3], mat(GILL, lambda f, xx, y, fw, fh: lit(SPORE_HI if (xx + y) % 2 == 0 else SPORE, 250)))
        p.box(tip, [x - 1, 1 + 11.5, -1], [2, 1, 2], mat(CAP))
    p.clip("flare", 1.0, {f"lure{i}_0": [(0, [0, 0, 0]), (0.2, [22, 0, (i * 2 - 1) * 18]), (0.7, [16, 0, (1 - i * 2) * 10]), (1, [0, 0, 0])] for i in range(2)})
    p.clip("idle", 2.8, {f"lure{i}_1": [(0, [0, 0, 0]), (1.4, [6, 0, (i * 2 - 1) * 5]), (2.8, [0, 0, 0])] for i in range(2)}, loop=True)
    finish(p, "DETAIL", 0.5, "ring", 0.5, 0, False, view="nthroat", min_w=64, glow=True)


def mycel_creepers():
    """A thin root of a leg that ends in a spread of five rootlets with lit tips: it makes no sound on the forest
    floor."""
    p = Part("mycel_creepers")
    k = leg_bones(p, (3, 7, 3), (2, 8, 2), up_paint=mat(CAP), lo_paint=mat(GILL, lambda f, x, y, fw, fh: lit(SPORE_LO, 160) if f == "north" and y % 3 == 0 else None))
    p.box("ik_upper", [-2.5, -2, -2.5], [5, 2, 5], mat(CAP, gills))
    p.box("ik_lower", [-1.5, k - 1, -1.5], [3, 2, 3], mat(CAP))
    p.box("ik_foot", [-1.5, 0, -1.5], [3, 1, 3], mat(CAP))
    for i, a in enumerate((-60, -30, 0, 30, 60)):
        p.box("ik_foot", [-0.5, 0, -5], [1, 1, 4], mat(GILL, lambda f, xx, y, fw, fh: lit(SPORE_HI, 230) if f == "north" else None),
              rotation=[0, -a, 0], pivot=[0, 0, -1])
    finish(p, "LEG", 0.9, "ring", view="nleg", glow=True)


def mycel_snare():
    """A puffball of a snout that splits into a four-way mouth lined with pale hooks, with a spore sac under the chin
    that bursts into light when it flares."""
    p = Part("mycel_snare")
    p.bone("jaw", pivot=(0, 0, 1))

    def hooks(face, x, y, fw, fh):
        if face in ("north", "east", "west") and x % 2 == 1:
            return fix(HORN)
        return None

    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-4.5, 0, -8], [9, 4, 5], mat(CAP, gills))
    p.box("socket", [-3.5, 4, -7], [7, 1, 3], mat(CAP, gills))
    p.box("socket", [-4, -1, -8], [8, 1, 1], mat(GILL, hooks))
    p.box("jaw", [-4, -3.5, -8], [8, 2, 8], mat(GILL))
    p.box("jaw", [-3.5, -1.5, -8], [7, 1, 1], mat(GILL, hooks))
    p.box("jaw", [-2, -5.5, -5], [4, 2, 4], mat(GILL, lambda f, x, y, fw, fh: lit(SPORE_HI if h3(x, y) % 2 else SPORE, 245)))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 3.0, {"jaw": [(0, [0, 0, 0]), (1.0, [-7, 0, 0]), (2.0, [-5, 0, 0]), (3.0, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="CARNIVORE", min_w=64, glow=True)


# ================================================================================================ Aerial (Loft)

def aerial_sails():
    """A light harness of down across the back with two long membrane sails folded along the flanks, edged in dawn
    pink: open, they hold the body up on Loft's wind."""
    p = Part("aerial_sails")
    p.box("socket", [-5, 0, -7], [10, 1, 13], mat(DOWN))
    p.box("socket", [-3, 1, -5], [6, 1, 9], mat(DOWN))
    for s in (-1, 1):
        n = "l" if s < 0 else "r"
        b = p.bone(f"sail{n}", pivot=(s * 5, 1, -1), rotation=[0, 0, s * -30])
        p.box(b, [s * 5 - (1 if s > 0 else 0), 0.5, -8], [1, 1, 15], mat(DOWN))
        p.box(b, [s * 5 + (0 if s > 0 else -9), 0, -7], [9, 1, 13], mat(MEMBRANE, dawn_edge))
        p.box(b, [s * 5 + (9 if s > 0 else -13), 0, -4], [4, 1, 9], mat(MEMBRANE, dawn_edge))
    p.clip("brace", 1.0, {f"sail{n}": [(0, [0, 0, 0]), (0.2, [0, 0, s * 50]), (0.8, [0, 0, s * 50]), (1, [0, 0, 0])] for n, s in (("l", -1), ("r", 1))})
    p.clip("idle", 3.0, {f"sail{n}": [(0, [0, 0, 0]), (1.5, [0, 0, s * 6]), (3.0, [0, 0, 0])] for n, s in (("l", -1), ("r", 1))}, loop=True)
    finish(p, "BODY", 0.3, "ring", 0.5, 0, False, min_w=64)


def aerial_plumes():
    """A fan of five long tail plumes on a down cuff, each tipped in dawn pink: it opens and turns, and a whole dance
    is its opening."""
    p = Part("aerial_plumes")
    p.box("socket", [-2.5, 0, -2], [5, 2, 4], mat(DOWN))
    for i, a in enumerate((-40, -20, 0, 20, 40)):
        b = p.bone(f"plume{i}", pivot=(0, 2, 0), rotation=[18, 0, a * 0.5])
        hgt = 9 - abs(a) // 20
        p.box(b, [-0.5, 2, -0.5], [1, hgt, 1], mat(DOWN))
        p.box(b, [-1.5, 2 + hgt - 4, -0.5], [3, 4, 1], mat(MEMBRANE, lambda f, x, y, fw, fh: fix(DAWN if y == 0 else DAWN_HI) if y < 2 else None))
    p.clip("flare", 1.0, {f"plume{i}": [(0, [0, 0, 0]), (0.25, [-20, 0, (i - 2) * 22]), (0.6, [-10, 0, (2 - i) * 8]), (1, [0, 0, 0])] for i in range(5)})
    p.clip("idle", 2.6, {f"plume{i}": [(0, [0, 0, 0]), (1.3, [4, 0, (i - 2) * 3]), (2.6, [0, 0, 0])] for i in range(5)}, loop=True)
    finish(p, "DETAIL", 0.5, "ring", 0.86, 0, False, view="nthroat", min_w=64)


def aerial_talons():
    """A long hollow bird leg: a down thigh, a bare horn shank and three gripping toes with one behind, for landing on
    an island's edge."""
    p = Part("aerial_talons")
    k = leg_bones(p, (4, 6, 4), (2, 9, 2), up_paint=mat(DOWN), lo_paint=sh(BASE, horn))
    p.box("ik_upper", [-3, -3, -3], [6, 4, 6], mat(DOWN, dawn_edge))
    p.box("ik_foot", [-1.5, 0, -1.5], [3, 1, 3], sh(BASE, horn))
    for x in (-2, 0, 2):
        p.box("ik_foot", [x - 0.5, 0, -5], [1, 1, 4], sh(BASE, horn), rotation=[0, -x * 10, 0], pivot=[x, 0, -1])
    p.box("ik_foot", [-0.5, 0, 1], [1, 1, 3], sh(BASE, horn))
    finish(p, "LEG", 1.0, "ring", view="nleg")


def aerial_beak():
    """A long hooked beak of pale horn on a down face, with a small crest: it cracks seed and shell alike, and its cry
    carries from island to island."""
    p = Part("aerial_beak")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-3.5, 0.5, -6], [7, 3, 3], mat(DOWN))
    p.box("socket", [-2, 0.5, -10], [4, 2, 4], sh(BASE, horn))
    p.box("socket", [-1, -0.5, -11], [2, 2, 2], sh(BASE, horn))
    p.box("socket", [-0.5, 4, -5], [1, 3, 5], mat(MEMBRANE, dawn_edge), rotation=[-20, 0, 0], pivot=[0, 4, -3])
    p.box("jaw", [-1.5, -1.5, -9], [3, 1, 8], sh(BASE, horn))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.2, {"jaw": [(0, [0, 0, 0]), (0.3, [-12, 0, 0]), (0.6, [0, 0, 0]), (2.2, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="OMNIVORE", min_w=64)


ALL = [mycel_mantle, mycel_lures, mycel_creepers, mycel_snare, aerial_sails, aerial_plumes, aerial_talons, aerial_beak]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
