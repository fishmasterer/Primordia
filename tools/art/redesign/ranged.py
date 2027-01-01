"""The ranged back part Quill back, in three tiers. The Acid sac is in fine_organs.py.

Usage: python3 tools/art/redesign/ranged.py   (from the repository root)
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import *  # noqa: E402,F401,F403
import kit  # noqa: E402
from nether import name, lit, mat  # noqa: E402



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


if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in (quill_back,):
        for tier in (1, 2, 3):
            fn(tier)
    kit.write_manifest()
    from make_redesign import snap_to_grid
    snap_to_grid()
    print(len(kit.MANIFEST), "parts written")
