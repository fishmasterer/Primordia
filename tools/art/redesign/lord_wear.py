"""The crown of a ruler (core/look/KinWear). The cloak they share with lords is cloth, laid by core/anim/Cloak.

Usage: python3 tools/art/redesign/lord_wear.py   (from the repository root)
"""
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from kit import finish  # noqa: E402
from sculpt import Sculpt, ramp  # noqa: E402
from kin_wear import cols  # noqa: E402

GOLD = cols("EBCB78", "CDA24A", "AB7F35", "835C28", "5B3E1E")


def crown():
    """A small plain crown on top of the head: +Y is up, -Z toward the snout."""
    s = Sculpt("kin_ruler_crown", lambda c: ramp(GOLD, c.tone)); k = "socket"
    s.box(k, (-4.5, -2.7, -4.5), (9, 3.5, 9), "gold")
    for x in (-4.6, 2.6):
        for z in (-4.6, 2.6): s.box(k, (x, .4, z), (2, 2.4, 2), "gold")
    s.box(k, (-1, .5, -4.7), (2, 3.3, 2), "gold")
    s.check()
    finish(s.p, "DETAIL", 0.5, "kin", min_w=64)


if __name__ == "__main__":
    crown()
