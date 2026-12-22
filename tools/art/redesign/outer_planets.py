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
    """A colony growing on the back like fungus on a trunk: round caps stepped down the spine, brackets shelving out of
    both flanks at different heights, and a few young mushrooms standing at the shoulders. All of it is lit from under
    the rims, so it sees by its own light where there is none."""
    p = Part("mycel_mantle")
    for i, (z, w, d, y) in enumerate(((-8, 8, 5, 0), (-4, 10, 7, 1), (3, 7, 5, 0))):
        b = p.bone(f"cap{i}", pivot=(0, 0, z), rotation=[-7, 0, (i % 2 * 2 - 1) * 4])
        p.box(b, [-w / 2 + 1, y - 0.5, z + 1], [w - 2, 1, d - 1], mat(GILL, gills))
        p.box(b, [-w / 2, y + 0.5, z], [w, 1, d], mat(CAP, gills))
        p.box(b, [-w / 2 + 1, y + 1.5, z + 1], [w - 2, 1, d - 2], mat(CAP, gills))
        p.box(b, [-w / 2 + 2.5, y + 2.5, z + 2], [w - 5, 1, d - 4], mat(CAP))
        for s in (-1, 1):
            low = -2 if (i + (s > 0)) % 2 else -4
            p.box(b, [s * 5.5 - 2, low, z + 1], [4, 1, 4], mat(CAP, gills), rotation=[0, s * 8, s * -12], pivot=[s * 4, low, z + 3])
            p.box(b, [s * 5 - 1.5, low - 1, z + 1.5], [3, 1, 3], mat(GILL, gills), rotation=[0, s * 8, s * -12], pivot=[s * 4, low, z + 3])
    for i, (x, z, hgt, lean) in enumerate(((-2.5, -7.5, 4, 14), (1.5, -8, 3, -16), (2.5, 4.5, 3, -22))):
        tip = chain(p, f"shroom{i}_", "socket", (x, 1, z), [(hgt, 1, 1, [-8, 0, lean])], lambda j, n: mat(GILL))
        p.box(tip, [x - 1.5, hgt + 0.5, z - 1.5], [3, 1, 3], mat(CAP, gills))
        p.box(tip, [x - 0.5, hgt + 1.5, z - 0.5], [1, 1, 1], mat(CAP))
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
    finish(p, "DETAIL", 0.5, "ring", 0.5, 0, False, view="display", min_w=64, glow=True)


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
    """A toadstool that bites: a domed cap overhangs the snout with lit gills under its rim, the lower jaw is split into
    two hooked halves, and a spore sac swells between them and bursts into light when it flares."""
    p = Part("mycel_snare")
    p.bone("jaw", pivot=(0, 0, 1))
    hook = sh(BASE, horn)
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-3, 0, -8], [6, 2, 5], mat(GILL, gills))
    p.box("socket", [-4.5, 2, -9], [9, 1, 7], mat(CAP, gills), rotation=[4, 0, 0], pivot=[0, 2, -3])
    p.box("socket", [-3.5, 3, -8], [7, 1, 5], mat(CAP, gills), rotation=[4, 0, 0], pivot=[0, 2, -3])
    p.box("socket", [-2, 4, -7], [4, 1, 3], mat(CAP), rotation=[4, 0, 0], pivot=[0, 2, -3])
    for s in (-1, 1):
        n = "l" if s < 0 else "r"
        b = p.bone(f"half{n}", parent="jaw", pivot=(s * 2, -2, 0), rotation=[0, s * -9, 0])
        p.box(b, [s * 2.5 - 1.5, -2.5, -5], [3, 2, 6], mat(CAP))
        p.box(b, [s * 2.5 - 1, -2, -9], [2, 1, 5], mat(GILL, gills))
        chain(p, f"hook{n}_", b, (s * 2.5, -1.5, -8.5), [(2, 1, 1, [-12, 0, 0]), (2, 1, 1, [34, 0, 0])], lambda j, k: hook)
        p.box(b, [s * 3 - 0.5, -1, -6], [1, 2, 1], hook)
        p.box("socket", [s * 2.5 - 0.5, -2, -7.5], [1, 2, 1], hook, rotation=[-10, 0, 0], pivot=[s * 2.5, 0, -7])
    p.box("jaw", [-1.5, -4, -5], [3, 3, 4], mat(GILL, lambda f, x, y, fw, fh: lit(SPORE_HI if h3(x, y) % 2 else SPORE, 245)))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 3.0, {"jaw": [(0, [0, 0, 0]), (1.0, [-7, 0, 0]), (2.0, [-5, 0, 0]), (3.0, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "ring", view="nmouth", diet="CARNIVORE", min_w=64, glow=True)


# ================================================================================================ Aerial (Loft)

def aerial_sails():
    """Two folded sails on a ruff of down: each is a horn spar swept back along the flank with three membranes hung from
    it, long at the front and short behind, their stepped edges tipped in dawn pink. Open, they hold the body up on
    Loft's wind."""
    p = Part("aerial_sails")
    for i, (z, w, y) in enumerate(((-7, 8, 0), (-4, 6, 1), (0, 5, 0.5), (3, 3, 0))):
        p.box("socket", [-w / 2, y, z], [w, 2, 4], mat(DOWN, dawn_edge if i in (0, 3) else None), rotation=[-12, 0, 0], pivot=[0, y, z])

    def ribbed(face, x, y, fw, fh):
        """A strut along each membrane's outer side and a pink trailing edge."""
        if face in ("up", "down") and y == (0 if face == "up" else fh - 1):
            return fix(DAWN)
        if face == "south":
            return fix(DAWN_HI)
        if face in ("up", "down") and x == 0:
            return fix(HORN_SH)
        return None

    for s in (-1, 1):
        n = "l" if s < 0 else "r"
        b = p.bone(f"sail{n}", pivot=(s * 3, 1.5, -5), rotation=[0, 0, s * -38])

        def bx(x0, w):
            return s * x0 if s > 0 else -x0 - w
        p.box(b, [bx(2.5, 3), 1, -7], [3, 2, 3], mat(DOWN))                                        # shoulder
        p.box(b, [bx(5, 5), 1.5, -6.5], [5, 1, 1], sh(BASE, horn), rotation=[0, s * -14, 0], pivot=[s * 5, 2, -6])   # spar
        p.box(b, [bx(9.5, 3), 1.5, -5.5], [3, 1, 1], sh(BASE, horn), rotation=[0, s * -30, 0], pivot=[s * 9.5, 2, -5])
        for j, (x0, w, ln, yaw) in enumerate(((8, 3, 9, 6), (5, 4, 11, 3), (2, 4, 9, 0))):
            p.box(b, [bx(x0, w), 1.5 - j * 0.5, -5], [w, 1, ln], mat(MEMBRANE, ribbed), rotation=[4 - j * 2, s * yaw, 0], pivot=[s * x0, 1.5, -5])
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
    finish(p, "DETAIL", 0.5, "ring", 0.86, 0, False, view="display", min_w=64)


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
    """A long hooked beak of pale horn that steps down from a ruff of down, with a swept crest of three pink-tipped
    plumes: it cracks seed and shell alike, and its cry carries from island to island."""
    p = Part("aerial_beak")
    p.bone("jaw", pivot=(0, 0, 1))
    bill = sh(BASE, horn)
    p.box("socket", [-4, 0, -3], [8, 4, 4], sh(BASE))
    p.box("socket", [-3, 0, -5], [6, 4, 3], mat(DOWN))
    p.box("socket", [-2, 0.5, -9], [4, 3, 5], bill, rotation=[-6, 0, 0], pivot=[0, 3, -4])
    p.box("socket", [-1.5, 0.5, -12], [3, 2, 4], bill, rotation=[-16, 0, 0], pivot=[0, 3, -8])
    p.box("socket", [-0.5, -2.5, -12.5], [1, 3, 2], bill, rotation=[-24, 0, 0], pivot=[0, 0, -11])
    for s in (-1, 1):
        p.box("socket", [s * 3.5 - 1, -1, -3.5], [2, 4, 3], mat(DOWN, dawn_edge), rotation=[0, s * 16, s * 12], pivot=[s * 3.5, 3, -2])
    for i, (a, ln) in enumerate(((-16, 5), (0, 7), (16, 5))):
        p.box("socket", [-0.5, 3.5, -2.5], [1, 1, ln], mat(MEMBRANE, lambda f, x, y, fw, fh: fix(DAWN) if f == "south" or (f == "up" and y < 2) else None),
              rotation=[34 if i == 1 else 24, a, 0], pivot=[0, 3.5, -2.5])
    p.box("jaw", [-1.5, -1.5, -8], [3, 2, 8], bill)
    p.box("jaw", [-1, -1, -10], [2, 1, 3], bill)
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
