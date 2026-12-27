"""The parts that let a body live in more than one element (docs/elements.md): gills, a lung sac, slime skin, lidded eyes
and a lure light, drawn by hand at one tier.

Usage: python3 tools/art/redesign/elements.py   (from the repository root)
Output: assets/primordia/parts/gill_slits, lung_sac, slime_skin, eyes_lidded, lure_light and side_line.

They are plain animal parts, so they take the creature's own colours. Only what is wet or lit inside keeps its own: the
red of a gill, the shine of slime and the light of the lure.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from kit import Part, finish, sh, dark, chain, fix, grey, BASE, ACCENT, DETAIL, HI, LIGHT, MID, SHADOW, DEEP  # noqa: E402
from forms import eye_part, eye_box  # noqa: E402
from nether import lit, h3  # noqa: E402

GILL_HI, GILL, GILL_LO = (0xE8, 0x7A, 0x6E), (0xB8, 0x3E, 0x3E), (0x74, 0x20, 0x2A)
SHINE = (0xE6, 0xF6, 0xEC)
LURE_HI, LURE, LURE_LO = (0xF4, 0xFF, 0xD8), (0xBE, 0xF2, 0x8A), (0x5E, 0xA8, 0x5C)


# ------------------------------------------------------------------------------------------------ Gill slits
# Side of the neck: +Y outward, -Z toward the head, X round the neck.

def gill_slits():
    """Three curved flaps of hide, one behind the other, each lifting off a red comb of gill. They open and close in turn
    as the body breathes."""
    p = Part("gill_slits")
    widths = (5, 7, 5)

    def comb(face, x, y, fw, fh):
        return fix(GILL_LO if x % 2 else GILL if face != "up" else GILL_HI)
    for i, w in enumerate(widths):
        z = -3.5 + i * 2.5
        p.box("socket", [-w / 2 + 0.5, -0.5, z + 0.5], [w - 1, 1, 2], sh(BASE, comb))
        b = p.bone(f"flap{i}", pivot=(0, 0, z), rotation=[-20, 0, 0])
        p.box(b, [-w / 2, 0, z], [w, 1, 2], sh(BASE, lambda f, x, y, fw, fh: grey(LIGHT, ACCENT) if f == "up" and y == 0 else fix(GILL_LO) if f == "south" else None))
        for s in (-1, 1):  # the flap's ends curl in to the neck
            p.box(b, [s * (w / 2 + 0.5) - 0.5, -1, z], [1, 1, 2], dark(BASE))
    p.clip("idle", 2.4, {f"flap{i}": [(0, [0, 0, 0]), (0.3 + i * 0.25, [0, 0, 0]), (0.9 + i * 0.25, [-16, 0, 0]), (1.6 + i * 0.25, [0, 0, 0]), (2.4, [0, 0, 0])]
                             for i in range(3)}, loop=True)
    finish(p, "DETAIL", 0.15, "elements", 0.88, 92, True, view="side", min_w=32)


# ------------------------------------------------------------------------------------------------ Lung sac
# Under the chest: +Y outward (down), -Z toward the head.

def lung_sac():
    """Two swollen lobes slung under the chest with a windpipe between them, ribbed like a bellows. They fill and empty."""
    p = Part("lung_sac")

    def bellows(face, x, y, fw, fh):
        if face == "up":
            return grey(LIGHT if y % 3 else SHADOW, ACCENT)
        if face in ("east", "west"):
            return grey(SHADOW if x % 3 == 0 else MID, ACCENT)
        return None
    p.box("socket", [-5, -0.5, -5.5], [10, 1, 11], sh(BASE))
    for s, n in ((-1, "left"), (1, "right")):
        b = p.bone(n, pivot=(s * 2.5, 0, 0), rotation=[0, 0, s * -10])
        p.box(b, [s * 2.5 - 2, 0, -4.5], [4, 3, 9], sh(ACCENT, bellows))
        p.box(b, [s * 2.5 - 1.5, 2, -3], [3, 2, 6], sh(ACCENT, bellows))
        p.box(b, [s * 2.5 - 1.5, 0.5, -6], [3, 2, 2], dark(ACCENT))
    for i, z in enumerate((-7.5, -5, -2.5, 0)):  # rings of the windpipe
        p.box("socket", [-1, 0, z], [2, 2, 2], sh(DETAIL) if i % 2 else dark(DETAIL))
    p.clip("idle", 3.2, {"left": [(0, [0, 0, 0]), (1.4, [0, 0, 9]), (3.2, [0, 0, 0])], "right": [(0, [0, 0, 0]), (1.4, [0, 0, -9]), (3.2, [0, 0, 0])]}, loop=True)
    finish(p, "BODY", 0.25, "elements", 0.68, 180, False, view="side", min_w=64)


# ------------------------------------------------------------------------------------------------ Slime skin
# Body socket: +Y outward, -Z toward the head.

def slime_skin():
    """A wet mantle over the back that runs down the flanks in drips of different lengths, with warts under it and a
    shine along the top."""
    p = Part("slime_skin")

    def wet(face, x, y, fw, fh):
        if face == "up":
            return fix(SHINE) if (x, y) in ((1, 1), (2, 1), (1, 2)) else grey(HI if y == 0 else LIGHT if h3(x, y, 2) % 4 else MID, ACCENT)
        return None

    def drip(face, x, y, fw, fh):
        if y == fh - 1 and fh > 1:
            return grey(HI, ACCENT)
        return None
    rows = ((-8.5, 8, 5), (-3.5, 11, 6), (2.5, 9, 6))
    for i, (z, w, d) in enumerate(rows):
        p.box("socket", [-w / 2, 0, z], [w, 1, d], sh(ACCENT, wet), rotation=[-3, 0, 0], pivot=[0, 0, z])
        for s in (-1, 1):
            for j, ln in enumerate(((3, 5, 2), (5, 3, 6), (2, 4, 3))[i]):
                b = p.bone(f"drip{i}{j}{'r' if s > 0 else 'l'}", pivot=(s * w / 2, 1, z + 0.5 + j * 2), rotation=[0, 0, s * 14])
                p.box(b, [s * w / 2 - 0.5, 1 - ln, z + j * 2], [1, ln, 2 if j < 2 else 1], sh(ACCENT, drip))
    for x, z, w, h in ((-2.5, -5.5, 2, 1), (1.5, -2, 3, 2), (-3, 1, 2, 2), (0.5, 4.5, 2, 1), (3.5, 1.5, 1, 1)):  # warts
        p.box("socket", [x - w / 2, 1, z], [w, h, w], sh(DETAIL, lambda f, xx, y, fw, fh: fix(SHINE) if f == "up" and xx == 0 and y == 0 else None))
    finish(p, "BODY", 0.2, "elements", 0.5, 0, False, view="body", min_w=64)


# ------------------------------------------------------------------------------------------------ Lidded eyes

def eyes_lidded():
    """A wide eye half under a heavy lid of hide with a ridge over it, and a second lid below: made to look into the sun."""
    p = eye_part("eyes_lidded", 12)
    p.reserve = (60, 4)
    eye = ["LLLL", "APPA", "aPPa"]   # a warm iris, so the eye is seen under its lids
    frames = {"open": eye, "half": ["LLLL", "LLLL", "aPPa"], "closed": ["LLLL", "LLLL", "KKKK"], "happy": ["LLLL", "LKKL", "K..K"], "angry": ["LLLL", "LLPA", "aPPa"]}
    eye_box(p, [-2, -1.5, -1], frames, 12, 0)
    p.box("socket", [-2.5, 1, -2], [5, 1, 2], sh(BASE), rotation=[-14, 0, 0], pivot=[0, 1, 0])   # the upper lid, standing out as a visor
    p.box("socket", [-2, 2, -1], [4, 1, 1], sh(DETAIL))
    p.box("socket", [-2, -2.5, -1.5], [4, 1, 1], dark(BASE))
    finish(p, "EYES", 0.14, "elements", 0.95, 22, True, view="mouth", min_w=64)


# ------------------------------------------------------------------------------------------------ Lure light
# On the brow: +Y outward, -Z toward the snout.

def lure_light():
    """An angler's rod: one long spine that rises from the brow and bows over the face, with a lit bulb hung from its tip
    in a cup of hide, and two whiskers under it."""
    p = Part("lure_light")
    p.box("socket", [-1.5, -0.5, -1.5], [3, 2, 3], sh(BASE))
    p.box("socket", [-1, 1, -1], [2, 1, 2], dark(ACCENT))
    tip = chain(p, "rod", "socket", (0, 1.5, 0), [(5, 1, 1, [-16, 0, 0]), (4, 1, 1, [-34, 0, 0]), (4, 1, 1, [-44, 0, 0]), (3, 1, 1, [-40, 0, 0])],
                lambda i, n: dark(BASE) if i == 0 else sh(ACCENT))
    y = 1.5 + 4.5 + 3.5 + 3.5 + 2.5
    b = p.bone("bulb", parent=tip, pivot=(0, y, 0), rotation=[-30, 0, 0])
    p.box(b, [-1, y - 0.5, -1], [2, 1, 2], sh(DETAIL))
    p.box(b, [-1.5, y + 0.5, -1.5], [3, 3, 3], sh(ACCENT, lambda f, x, yy, fw, fh: lit(LURE_HI if x == 1 and yy == 1 else LURE if x == 1 or yy == 1 else LURE_LO, 250)))
    for s in (-1, 1):
        p.box(b, [s - 0.5, y + 3, -0.5], [1, 3, 1], sh(DETAIL, lambda f, x, yy, fw, fh: lit(LURE, 200) if yy == fh - 1 else None), rotation=[0, 0, -s * 22], pivot=[s, y + 3, 0])
    p.clip("idle", 3.0, {"rod1": [(0, [0, 0, 0]), (1.5, [7, 0, 4]), (3.0, [0, 0, 0])], "bulb": [(0, [0, 0, 0]), (0.8, [10, 0, -8]), (2.2, [-8, 0, 8]), (3.0, [0, 0, 0])]}, loop=True)
    p.clip("flare", 1.0, {"rod0": [(0, [0, 0, 0]), (0.25, [24, 0, 0]), (0.7, [18, 0, 0]), (1, [0, 0, 0])]})
    finish(p, "DETAIL", 0.5, "elements", 0.95, 0, False, view="head", min_w=32, glow=True)


# ------------------------------------------------------------------------------------------------ Side line
# On the flank: +Y outward, -Z toward the head.

def side_line():
    """A seam of pale pores along the flank, a scale of hide over each, that ripple from head to tail as the water moves."""
    p = Part("side_line")
    n = 6
    clips = {}
    for i in range(n):
        z, w = -8 + i * 2.75, 3 if 0 < i < n - 1 else 2
        y = (0, 0.5, 1, 1, 0.5, 0)[i] - 0.5   # bows with the flank
        p.box("socket", [-w / 2, y - 0.5, z], [w, 1, 2.75], dark(BASE) if i % 2 else sh(BASE))
        p.box("socket", [-0.5, y, z + 1.25], [1, 1, 1], sh(ACCENT, lambda f, x, yy, fw, fh: fix(SHINE) if f == "up" else None))
        b = p.bone(f"scale{i}", pivot=(0, y + 0.5, z), rotation=[-16, 0, 0])
        p.box(b, [-w / 2, y + 0.5, z], [w, 1, 1.5], sh(DETAIL, lambda f, x, yy, fw, fh: grey(HI, ACCENT) if f == "up" and x == 0 else None))
        clips[f"scale{i}"] = [(0, [0, 0, 0]), (0.2 + i * 0.2, [0, 0, 0]), (0.5 + i * 0.2, [-22, 0, 0]), (0.9 + i * 0.2, [0, 0, 0]), (2.6, [0, 0, 0])]
    p.clip("idle", 2.6, clips, loop=True)
    finish(p, "BODY", 0.15, "elements", 0.55, 78, True, view="side", min_w=32)


ALL = [gill_slits, lung_sac, slime_skin, eyes_lidded, lure_light, side_line]

if __name__ == "__main__":
    from make_redesign import snap_to_grid
    for fn in ALL:
        fn()
    kit.write_manifest()
    snap_to_grid()
    print("wrote", len(kit.MANIFEST), "parts")
