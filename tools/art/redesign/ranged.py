"""The two ranged back parts: Quill back and Acid sac, in three tiers.

Usage: python3 tools/art/redesign/ranged.py   (from the repository root)
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import *  # noqa: E402,F401,F403
import kit  # noqa: E402
from nether import name, lit, mat  # noqa: E402

ACID = ((0x9E, 0xD8, 0x3A), (0x6E, 0xA8, 0x2A), (0x3E, 0x6C, 0x1E))
ACID_HI = (0xD6, 0xFF, 0x6A)


def quill_back(t):
    """A saddle of loose quills laid back along the spine, longest in the middle row and ready to fly: dark shafts with
    pale points. I: three rows of three. II: a fourth row. III: a fourth row and a tall crest quill in each."""
    p = Part(name("quill_back", t))
    rows = 3 if t == 1 else 4
    p.box("socket", [-3, -0.5, -6], [6, 1, 12], sh(ACCENT))
    clips = {}
    for r in range(rows):
        z = -4.5 + r * (9.0 / (rows - 1))
        long = 7 + t - abs(r - (rows - 1) / 2) * 1.5
        for i, x in enumerate((-2, 0, 2)):
            n = max(4, int(round(long + (1 if x == 0 else 0))))
            last = chain(p, f"q{r}{i}_", "socket", (x, 0, z), [(n // 2, 2 if t == 3 and x == 0 else 1, 1, [38, 0, -11 * x]), (n - n // 2, 1, 1, [10, 0, 0])],
                         lambda j, k: sh(DETAIL) if j == 0 else pale_top(ACCENT, 2))
            clips[f"q{r}{i}_0"] = [(0, [0, 0, 0]), (0.25, [-22, 0, 4 * x]), (0.7, [-22, 0, 4 * x]), (1.1, [0, 0, 0])]
    p.clip("flare", 1.1, clips, loop=False)
    finish(p, "DETAIL", 0.45, "ranged", 0.55, 0, False, min_w=64)


def acid_sac(t):
    """A swollen green sac on the shoulders with a ringed spout that points forward and up. Light swims in it.
    I: one sac. II: a smaller sac each side. III: a taller second lobe and a wider spout."""
    p = Part(name("acid_sac", t))

    def sac(face, x, y, fw, fh):
        if face == "up":
            return lit(ACID_HI, 90 + 40 * t) if 0 < x < fw - 1 and 0 < y < fh - 1 and (x + y) % 2 == 0 else None
        if face != "down" and y >= fh // 2 and (x + y) % 3 == 0:
            return lit(ACID_HI, 90 + 40 * t)
        return None

    p.box("socket", [-3, -0.5, -4], [6, 1, 8], sh(BASE))
    big = p.bone("sac", pivot=(0, 0, 1))
    p.box(big, [-3, 0.5, -2], [6, 4, 6], mat(ACID, sac))
    p.box(big, [-2, 4.5, -1], [4, 1 if t < 3 else 2, 4], mat(ACID, sac))
    if t >= 2:
        for s in (-1, 1):
            b = p.bone("side" + ("l" if s < 0 else "r"), pivot=(s * 3.5, 0, 1))
            p.box(b, [s * 4 - 1, 0.5, -0.5], [2, 3, 3], mat(ACID, sac))
    w = 2 if t < 3 else 3
    spout = chain(p, "spout", big, (0, 2.5, -2), [(3, w, w, [-62, 0, 0]), (2, w, w, [14, 0, 0])], lambda i, n: rings(ACCENT, DETAIL, 2) if i == 0 else sh(DETAIL))
    p.clip("idle", 3.0, {"sac": [(0, [0, 0, 0]), (0.75, [2, 0, 1.5]), (1.5, [0, 0, 0]), (2.25, [-2, 0, -1.5]), (3.0, [0, 0, 0])]}, loop=True)
    finish(p, "DETAIL", 0.45, "ranged", 0.62, 0, False, min_w=64, glow=True)


if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in (quill_back, acid_sac):
        for tier in (1, 2, 3):
            fn(tier)
    kit.write_manifest()
    from make_redesign import snap_to_grid
    snap_to_grid()
    print(len(kit.MANIFEST), "parts written")
