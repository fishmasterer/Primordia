"""Hush's Lithic parts (Voyage step 3): the four parts of the airless moon's family, drawn by hand at one tier.

Usage: python3 tools/art/redesign/hush.py   (from the repository root)
Output: assets/primordia/parts/lithic_shell, lithic_lantern, lithic_stilts and lithic_maw.

Lithic life is stone on the outside and light on the inside. The stone takes the creature's own colours, dark on its
channel's ramp like the Nether hides (see nether.py); the crystal seams, lantern and teeth stay a fixed cold blue and
glow, because on a world where sound doesn't carry, light is how life speaks.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
import nether  # noqa: E402
from kit import Part, finish, sh, chain, gable, shard, leg_bones, BASE, ACCENT  # noqa: E402
from heads import BITE  # noqa: E402
from nether import mat, lit, h3  # noqa: E402

# Signature materials: (top, side, underside).
MOONSTONE = ((0x8E, 0x90, 0x9A), (0x66, 0x68, 0x74), (0x44, 0x46, 0x52))
SLATE = ((0x5E, 0x60, 0x6C), (0x44, 0x46, 0x52), (0x2C, 0x2E, 0x3A))
GLINT_HI, GLINT, GLINT_LO = (0xD8, 0xFB, 0xFF), (0x7F, 0xE8, 0xFF), (0x2E, 0x9C, 0xC8)
nether.PAINTED[MOONSTONE] = BASE
nether.PAINTED[SLATE] = ACCENT


def seam(period, phase=0):
    """Glowing crystal seams across the top of a slab and one lit row along the bottom of its sides."""
    def o(face, x, y, fw, fh):
        if face == "up" and (x + y * 2 + phase) % period == 0 and h3(x, y, phase) % 4:
            return lit(GLINT if h3(x, y) % 3 else GLINT_HI, 220)
        if face in ("east", "west") and y == fh - 1 and x % 3 == phase % 3:
            return lit(GLINT_LO, 170)
        return None
    return o


def crystal(face, x, y, fw, fh):
    return lit(GLINT_HI if face == "up" or y == 0 else GLINT if y < fh - 1 else GLINT_LO, 240)


# ------------------------------------------------------------------------------------------------ Lithic Shell
# Body socket: +Y outward, -Z toward the head.

def lithic_shell():
    """Three rows of split stone slabs leaning on each other along the spine, each row lapping the next, with stepped
    flank plates below them. Crystal grows out of the seam, tallest over the shoulders: a body that carries its own air."""
    p = Part("lithic_shell")
    for i, (z, half, crest) in enumerate(((-8, 5, 2), (-3, 6, 3), (2, 5, 2))):
        b = p.bone(f"slab{i}", pivot=(0, 0, z), rotation=[-6, 0, 0])
        gable(p, b, z, 6, half, 2, 16, mat(MOONSTONE, seam(9, i)), crest=crest, inset=0.5)
        p.box(b, [-0.5, crest - 1.5, z + 0.5], [1, 1, 5], mat(SLATE, crystal))
        for s in (-1, 1):
            p.box(b, [s * half - 1, -3, z + 1], [2, 4, 4], mat(SLATE, seam(9, i + 1)), rotation=[0, 0, s * 12], pivot=[s * half, 1, z])
            p.box(b, [s * (half + 0.5) - 0.5, -5, z + 2], [1, 3, 2], mat(MOONSTONE), rotation=[0, 0, s * 4], pivot=[s * half, -2, z])
    glow = mat(MOONSTONE, crystal)
    shard(p, "crystal0_", "slab1", (0, 2, -1), glow, 5, 2, (-14, 0, 6))
    shard(p, "crystal1_", "slab1", (-1.5, 2, 1), glow, 3, 1, (-30, 0, 28))
    shard(p, "crystal2_", "slab1", (1.5, 2, 0.5), glow, 4, 1, (-20, 0, -30))
    shard(p, "crystal3_", "slab2", (0, 1.5, 5), glow, 3, 1, (-34, 0, -8))
    shard(p, "crystal4_", "slab0", (0, 1.5, -5), glow, 3, 1, (-20, 0, 10))
    p.clip("brace", 1.0, {f"slab{i}": [(0, [0, 0, 0]), (0.2, [-8, 0, 0]), (0.8, [-8, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(p, "BODY", 0.3, "hush", 0.5, 0, False, min_w=64, glow=True)


# ------------------------------------------------------------------------------------------------ Lithic Lantern

def lithic_lantern():
    """A stalk of stacked stone beads that bends forward, ending in a cage of slate holding a bright crystal: the
    moon's way of calling."""
    p = Part("lithic_lantern")
    p.box("socket", [-1.5, 0, -1.5], [3, 1, 3], mat(SLATE))
    tip = chain(p, "stalk", "socket", (0, 1, 0), [(3, 2, 2, [-12, 0, 0]), (3, 1, 1, [-22, 0, 0]), (2, 1, 1, [-26, 0, 0])],
                lambda j, n: mat(MOONSTONE if j % 2 == 0 else SLATE))
    y = 1 + 2.5 + 2.5 + 1.5
    p.box(tip, [-1.5, y, -1.5], [3, 3, 3], mat(MOONSTONE, crystal))
    for sx in (-2, 1):
        for sz in (-2, 1):
            p.box(tip, [sx, y - 0.5, sz], [1, 4, 1], mat(SLATE))
    p.box(tip, [-2, y + 3, -2], [4, 1, 4], mat(SLATE))
    p.clip("flare", 1.0, {"stalk0": [(0, [0, 0, 0]), (0.15, [18, 0, 0]), (0.7, [14, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 3.0, {"stalk1": [(0, [0, 0, 0]), (1.5, [-5, 0, 3]), (3.0, [0, 0, 0])]}, loop=True)
    finish(p, "DETAIL", 0.4, "hush", 0.86, 0, False, view="display", min_w=64, glow=True)


# ------------------------------------------------------------------------------------------------ Lithic Stilts

def lithic_stilts():
    """A long thin leg of jointed stone for low gravity: a slate knee cap, a shin with one lit seam, and a wide
    three-toed pad with crystal tips that grips dust."""
    p = Part("lithic_stilts")

    def shin(face, x, y, fw, fh):
        if face == "north" and x == fw // 2 and y % 3 != 2:
            return lit(GLINT, 190)
        return None

    k = leg_bones(p, (3, 8, 3), (2, 9, 2), up_paint=mat(MOONSTONE), lo_paint=mat(SLATE, shin))
    p.box("ik_upper", [-2, -3, -2], [4, 3, 4], sh(BASE))
    p.box("ik_lower", [-1.5, k - 1.5, -2], [3, 3, 3], mat(SLATE))
    p.box("ik_foot", [-2.5, 0, -2.5], [5, 1, 5], mat(MOONSTONE, lambda f, x, y, fw, fh: lit(GLINT_LO, 150) if f == "down" else None))
    for x in (-2, 0, 2):
        p.box("ik_foot", [x - 0.5, 0, -5], [1, 1, 3], mat(SLATE, lambda f, xx, y, fw, fh: lit(GLINT_HI, 230) if f == "north" else None),
              rotation=[0, -x * 9, 0], pivot=[x, 0, -2])
    finish(p, "LEG", 1.0, "hush", view="nleg", glow=True)


# ------------------------------------------------------------------------------------------------ Lithic Maw

def lithic_maw():
    """A split geode of a muzzle: rough stone narrowing to a blunt nose, a slate brow with crystal standing out of it,
    and a heavy underjaw whose crystal teeth stand outside the lip. It eats rock, and whatever else it finds."""
    p = Part("lithic_maw")
    p.bone("jaw", pivot=(0, 0, 1))

    def nose(face, x, y, fw, fh):
        if face == "up" and x == fw // 2 and y % 3 != 1:
            return lit(GLINT, 200)
        if face == "down":
            return lit(GLINT_LO, 170) if h3(x, y) % 3 == 0 else None
        return None

    glow = mat(MOONSTONE, crystal)
    p.box("socket", [-4, 0, -4], [8, 4, 5], sh(BASE))
    p.box("socket", [-3.5, 0, -7], [7, 4, 4], mat(MOONSTONE, nose))
    p.box("socket", [-2.5, 0, -10], [5, 3, 4], mat(MOONSTONE, nose))
    for s in (-1, 1):
        p.box("socket", [s * 2.5 - 1.5, 3, -6], [3, 2, 4], mat(SLATE), rotation=[10, s * 14, s * -10], pivot=[s * 2.5, 3, -4])
        p.box("socket", [s * 2 - 0.5, -1.5, -9.5], [1, 2, 1], glow)
        p.box("jaw", [s * 4.5 - 1, -3, -3], [2, 4, 4], mat(MOONSTONE), rotation=[0, 0, s * 8], pivot=[s * 4, -1, 0])
        p.box("jaw", [s * 3 - 0.5, -1, -8.5], [1, 3, 1], glow, rotation=[0, 0, s * -8], pivot=[s * 3, -1, -8])
        p.box("jaw", [s * 3.5 - 0.5, -1, -6], [1, 2, 1], glow)
    shard(p, "brow0_", "socket", (-1, 4, -4), glow, 3, 1, (-34, 0, 18))
    shard(p, "brow1_", "socket", (1, 4, -3.5), glow, 4, 1, (-42, 0, -14))
    p.box("jaw", [-4, -4, -5], [8, 3, 6], mat(SLATE))
    p.box("jaw", [-3.5, -3, -9], [7, 2, 5], mat(SLATE))
    p.box("jaw", [-0.5, -1, -9], [1, 1, 1], glow)
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 2.4, {"jaw": [(0, [0, 0, 0]), (0.4, [-5, 3, 0]), (0.9, [-4, -3, 0]), (1.4, [-5, 3, 0]), (1.9, [0, 0, 0]), (2.4, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "hush", view="nmouth", diet="OMNIVORE", min_w=64, glow=True)


ALL = [lithic_shell, lithic_lantern, lithic_stilts, lithic_maw]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
