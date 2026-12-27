"""The Tidecrown Elder, the open sea's apex and what the Old One of the Tide Pool grows into: a deep, blunt-headed fish with
a jaw it can drop to swallow a school, a crown of bone rays over its brow, armour over the shoulders grown with barnacles,
and the three lights along each flank that opened in turn in the pool. It has no legs: its paddles are part of the body.
Writes kit_apex_elder.

Usage: python3 tools/art/redesign/apex_elder.py"""
import json
import math
import os

from fine import *  # noqa: F401,F403
import kit

GLOW = ("lit", (255, 206, 110), 255)


def lit(c):
    """A light set in the hide: bright in the middle, with a dark rim."""
    edge = c.fx in (0, c.fw - 1) or c.fy in (0, c.fh - 1)
    return ramp(DARK, 3) if edge else GLOW


def tooth(c): return ramp(BONE, 1 + 2 * c.down)


def bone(c): return ramp(BONE, 1.6 + c.tone * 0.5 - (hash2(c.fx // 2, c.fy // 2, 7) < 0.25))


def web(w, h, f, rays=4):
    """A fin: rays run up to an edge that follows f (0 to 1 along it)."""
    rows = []
    for y in range(h):
        up, row = h - 1 - y, ""
        for x in range(w):
            top = f((x + 0.5) / w) * h
            row += "." if up > top else "h" if up > top - 1.2 else "e" if x % rays == 0 else "d" if y < h * 0.55 else "b"
        rows.append(row)
    return rows


def spots(k, g, x, zs, y=0.5):
    """The lights along a flank, on both sides."""
    for i, z in enumerate(zs):
        for s in (1, -1): k.box(k.bone(f"{g}spot{i}{'rl'[s < 0]}", g), (s * x - 1, y - 2, z - 2), (2, 4, 4), mat=lit)


def paddle(k, g, x, y, z, wide, long):
    """A broad fin held out and back from the body on each side, on a thick root."""
    def edge(u): return 0.35 + 0.65 * math.sin(math.pi * (0.12 + 0.76 * u))
    rows = ["".join("." if (yy + 0.5) / long > edge(xx / wide) else "h" if (yy + 1.8) / long > edge(xx / wide) else "e" if yy % 3 == 0 else "d" if xx > wide * 0.45 else "b" for xx in range(wide)) for yy in range(long)]
    for s in (1, -1):
        b = k.bone(f"paddle{int(z) + 9}{'rl'[s < 0]}", g, pivot=(s * x, y, z), rot=(0, -s * 28, -s * 24))
        k.box(b, (s * (x + 1.5) - 2.5, y - 1.5, z - 1), (5, 3, 7))
        k.plane(b, (x if s > 0 else -x - wide, y, z), (wide, 0, long), rows if s < 0 else rows, FR, flip=s < 0)


def kit_apex_elder():
    k = Kit("apex_elder", hide("bars", "smooth", 0.3, 91))
    t = tails(k, ((8, 11, 9), (6, 8, 9), (3, 6, 8)), 9, 19)
    q = k.bone("t0x", t[0]); k.plane(q, (0, 5, -4.5), (0, 7, 9), web(9, 7, lambda u: 0.8 - 0.3 * u), FR); k.plane(q, (0, -11, -3), (0, 6, 8), web(8, 6, lambda u: 0.4 + 0.5 * u)[::-1], FR)
    q = k.bone("t1x", t[1]); k.plane(q, (0, 3.6, -4.5), (0, 5, 9), web(9, 5, lambda u: 0.5 + 0.2 * u), FR)
    q = k.bone("t2x", t[2])                                                                  # a crescent of a tail
    k.plane(q, (0, 1, -3), (0, 19, 18), web(18, 19, lambda u: 0.12 + 0.95 * u ** 1.4 if u < 0.9 else 1.0, 3), FR)
    k.plane(q, (0, -17, -3), (0, 18, 18), web(18, 18, lambda u: 0.12 + 0.95 * u ** 1.4 if u < 0.9 else 1.0, 3)[::-1], FR)
    g = k.group("hips", (0, 9, 9.5))
    k.box(g, (-5.5, -7, -9), (11, 14, 10)); k.box(g, (-5, -6.5, 1), (10, 13, 9)); q = k.bone("hipx", g)
    mirror(k, q, (3.4, -5.6, -8), (4, 11, 15), rot=(0, 0, 8), pivot=(5, 0, 0)); k.box(q, (-3, 6, -9), (6, 3, 17), rot=(-6, 0, 0), pivot=(0, 7, -9))
    k.plane(q, (0, 8, -9), (0, 9, 18), web(18, 9, lambda u: 0.95 - 0.5 * u), FR)
    spots(k, g, 7.2, (-4, 4))
    g = k.group("chest", (0, 9.5, -8.5))
    k.box(g, (-7.5, -8, -9), (15, 16, 11)); k.box(g, (-7, -7.4, 2), (14, 15, 8)); q = k.bone("chestx", g)
    mirror(k, q, (5.4, -6, -8), (4, 13, 15), rot=(0, 0, 9), pivot=(7, 0, 0)); k.box(q, (-5, -9, -8), (10, 3, 15), "belly")
    for i in range(3):                                                                       # plates over the shoulders, each under the one before
        k.box(q, (-6 + i * 0.6, 7 - i * 0.4, -9 + i * 5.5), (12 - i, 3, 7), mat=bone, rot=(9, 0, 0), pivot=(0, 8, -9 + i * 5.5))
        for s in (1, -1): k.box(q, (s * (7.6 - i * 0.2) - 1.5, 2.6, -8.6 + i * 5.5), (3, 6, 6), mat=bone, rot=(0, 0, -s * 24), pivot=(s * 7, 6, 0))
    b = k.bone("barnacles", q)
    for x, y, z, w in ((3, 9.6, -5, 3), (-4.5, 9.4, 0, 3), (-2, 9.8, -7, 2), (5, 8.8, 2, 2), (0.5, 9.4, 3, 2)):
        k.box(b, (x, y, z), (w, 2, w), mat=lambda c: ramp(DARK, 3) if c.n[1] > 0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else ramp(BONE, 2.6 + c.tone * 0.4))
    k.plane(q, (0, 9, 0), (0, 12, 10), web(10, 12, lambda u: 0.55 + 0.45 * u), FR)
    spots(k, g, 9.2, (3,))
    paddle(k, g, 8, -4, -5, 20, 13); paddle(k, "hips", 6, -5, 0, 13, 9)
    g = k.group("neck", (0, 9.5, -20)); k.box(g, (-7, -7.6, -4), (14, 15, 9)); q = k.bone("neckx", g)
    for s in (1, -1):                                                                        # gill covers
        for i in range(3): k.box(q, (s * 7 - 1, -6 + i * 0.6, -2.6 + i * 2.5), (2, 11 - i, 3), "mark" if i % 2 else "skin", rot=(0, s * 18, s * 4), pivot=(s * 7, 0, -2.6 + i * 2.5))
    k.box(q, (-4.5, 6.4, -4), (9, 3, 9), mat=bone)
    g = k.group("head", (0, 9.5, -27))
    k.box(g, (-7, -2, -3), (14, 10, 8)); k.box(g, (-6, -2, -10), (12, 8, 7)); q = k.bone("brow", g)
    k.box(q, (-4.5, 4.4, -10.5), (9, 4, 14), mat=bone, rot=(-12, 0, 0), pivot=(0, 6, -10)); k.box(q, (-5, -1.4, -11.2), (10, 5, 2), mat=bone)
    ex, ey, ez = 6.4, 2.4, -4.6
    for s in (1, -1):
        k.box(q, (s * ex - 1.5, ey - 2.5, ez - 2.5), (3, 5, 5), mat=lambda c: ramp(DARK, 3))
        k.box(q, (s * (ex + 0.4) - 1.5, ey - 1.5, ez - 1.5), (3, 3, 3), mat=lambda c: ramp(DARK, 4) if abs(c.n[0]) > 0.5 and c.fx == 1 else GLOW)
        k.box(q, (s * ex - 2, ey + 2, ez - 3.5), (4, 2, 8), mat=bone, rot=(10, 0, s * 12), pivot=(s * ex, ey + 2, ez))
    # The crown: five rays of bone with web between them, laid back.
    c = k.bone("crown", q, pivot=(0, 7, -3), rot=(14, 0, 0))
    k.plane(c, (0, 6, -8), (0, 17, 18), web(18, 17, lambda u: 0.35 + 0.65 * math.sin(math.pi * min(1, u * 0.85 + 0.15)), 4), FR)
    for s in (1, -1): k.plane(c, (s * 3.6, 6, -5), (0, 11, 14), web(14, 11, lambda u: 0.45 + 0.5 * math.sin(math.pi * u), 4), FR, rot=(0, s * 6, -s * 26), pivot=(s * 3.6, 6, -5))
    for i in range(6):                                                                       # upper teeth, the long ones in front
        for s in (1, -1): k.box(q, (s * (1.1 + min(i, 4) * 1.05) - 0.5, -4.6 + (i > 1) + (i > 3) * 0.5, -10.7 + max(0, i - 2) * 1.7), (1, 4 - (i > 1), 1), mat=tooth)
    j = k.bone("jaw", g, pivot=(0, -2, 4), rot=(20, 0, 0))
    k.box(j, (-6.5, -6.4, -4), (13, 5, 8)); k.box(j, (-6, -5.6, -13), (12, 4, 9)); jx = k.bone("jawx", j)
    k.box(jx, (-5, -7.4, -11), (10, 2, 15), "belly"); k.box(jx, (-5, -1.9, -12), (10, 1, 14), mat=lambda c: ("fix", (112, 36, 48)))
    for i in range(6):
        for s in (1, -1): k.box(jx, (s * (0.95 + min(i, 4) * 1.05) - 0.5, -2.2, -12.8 + max(0, i - 2) * 1.9), (1, 4 - (i > 1), 1), mat=lambda c: ramp(BONE, 3 - 2 * c.down))
    for s in (1, -1): k.box(jx, (s * 2.4 - 0.5, -13, -9), (1, 7, 1), "mark", rot=(16, 0, s * 10), pivot=(s * 2.4, -7, -9))        # barbels
    k.finish(glow=True); grain("kit_apex_elder")


ALL = [kit_apex_elder]

if __name__ == "__main__":
    for part in ALL: part()
