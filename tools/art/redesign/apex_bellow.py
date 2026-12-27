"""The Nightbellow, the apex of the caves: a hunched digger the height of a house that has never seen anything. Where eyes
would be there is only hide; its ears are two dishes it turns on whoever breathes, a fringe of pink feelers sits round a
wide mouth, and under its chin hangs the sac it roars from. Writes kit_apex_bellow and leg_apex_bellow.

Usage: python3 tools/art/redesign/apex_bellow.py"""
import math

from fine import *  # noqa: F401,F403
from fine_legs import leg, leg_done, limb


FLESH = (214, 120, 136)


def flesh(c):
    """Bare pink skin: feelers, the inside of the ears."""
    s = 0.82 + 0.05 * c.tone - 0.1 * c.down + (0.06 if hash2(c.fx, c.fy, 5) < 0.3 else 0)
    return ("fix", tuple(max(0, min(255, int(v * s))) for v in FLESH))


def sac(c):
    """The throat: tight skin with folds down it."""
    fold = 0.78 if c.fx % 3 == 0 else 1.0
    s = fold * (0.95 - 0.18 * c.down)
    return ("fix", tuple(int(v * s) for v in (226, 142, 150)))


def tooth(c): return ramp(BONE, 1 + 2 * c.down)


def spade(c): return ramp(BONE, 1.4 + c.tone * 0.5 - (0.9 if c.fy == 0 else 0) - (hash2(c.fx // 2, c.fy // 2, 7) < 0.2))


def shag(w, h, seed):
    """Long hair hanging in points."""
    rows = []
    for y in range(h):
        rows.append("".join("." if y > h * (0.55 + 0.45 * hash2(x // 2, seed, 3)) - (x % 2) else "h" if y < 1 else "d" if x % 3 == 0 else "b" for x in range(w)))
    return rows


def dish(w, h):
    """An ear seen from the front: a wide leaf, pink inside its rim, with ribs."""
    rows = []
    for y in range(h):
        up, row = (h - y - 0.5) / h, ""
        half = w / 2 * math.sin(math.pi * min(1, 0.2 + 0.72 * up)) ** 0.8
        for x in range(w):
            d = abs(x + 0.5 - w / 2)
            row += "." if d > half else "h" if d > half - 1.2 or up > 0.93 else "d" if x % 3 == 1 else "b"
        rows.append(row)
    return rows


def kit_apex_bellow():
    k = Kit("apex_bellow", hide("bars", "fur", 0.35, 93))
    t = tails(k, ((5, 5, 5), (3, 3, 5)), 7, 13)
    g = k.group("hips", (0, 8, 7))
    k.box(g, (-6, -6, -7), (12, 12, 11)); k.box(g, (-5, -5, 4), (10, 10, 4)); q = k.bone("hipx", g)
    mirror(k, q, (4, -4.5, -5), (4, 9, 9), rot=(0, 0, 8), pivot=(6, 0, 0)); k.box(q, (-4, 4.6, -7), (8, 3, 11), rot=(-10, 0, 0), pivot=(0, 6, -7))
    for i in range(3): k.box(q, (-1, 6.8 - i * 0.7, -6 + i * 3.4), (2, 3, 2), mat=spade, rot=(28, 0, 0), pivot=(0, 7, -6 + i * 3.4))
    g = k.group("chest", (0, 10, -6))
    k.box(g, (-8.5, -8, -9), (17, 17, 12)); k.box(g, (-7.5, -7.4, 3), (15, 15, 6)); q = k.bone("chestx", g)
    k.box(q, (-6.5, 8, -8), (13, 4, 13), rot=(6, 0, 0), pivot=(0, 9, -2)); k.box(q, (-5, 11, -6), (10, 2, 9), rot=(6, 0, 0), pivot=(0, 9, -2))
    mirror(k, q, (6.4, -5, -7), (4, 12, 10), rot=(0, 0, 10), pivot=(8, 0, 0)); k.box(q, (-5.5, -9, -7), (11, 2, 14), "belly")
    for i in range(5): k.box(q, (-1, 12.2 - abs(i - 1.5) * 0.8, -7 + i * 3), (2, 4 - (i > 2), 2), mat=spade, rot=(24, 0, 0), pivot=(0, 12, -7 + i * 3))
    for s in (1, -1): k.plane(q, (s * 9.4, -13, -8), (0, 9, 16), shag(16, 9, 11 + s), FR, rot=(0, 0, s * 8), pivot=(s * 9.4, -4, 0))
    g = k.group("neck", (0, 8.5, -17)); k.box(g, (-6.5, -6.5, -4), (13, 13, 9)); q = k.bone("neckx", g)
    k.box(q, (-5, 4.6, -4), (10, 4, 9), rot=(-10, 0, 0), pivot=(0, 6, 4))
    b = k.bone("sac", q, pivot=(0, -6, -1)); k.box(b, (-5, -11, -5), (10, 6, 9), mat=sac); k.box(b, (-4, -13, -4), (8, 2, 7), mat=sac); k.box(b, (-6, -9.6, -3.6), (12, 4, 6), mat=sac)
    g = k.group("head", (0, 8, -24))
    k.box(g, (-6.5, -2, -4), (13, 9, 8)); k.box(g, (-6, -2, -10), (12, 7, 7)); q = k.bone("brow", g)
    k.box(q, (-5, 5, -8), (10, 3, 10), rot=(12, 0, 0), pivot=(0, 5, -8)); k.box(q, (-3, 6.8, -4), (6, 2, 7), rot=(12, 0, 0), pivot=(0, 5, -8))
    k.box(q, (-2.5, 1, -12), (5, 4, 3), mat=flesh)                                            # a bare snout
    for s in (1, -1): k.box(q, (s * 1.2 - 0.5, 2, -12.2), (1, 2, 1), mat=lambda c: ramp(DARK, 2))
    for i in range(7):                                                                       # feelers, fanned round the snout
        a = math.radians(-100 + i * 200 / 6)
        x, y = 4.2 * math.sin(a), 3 + 3.4 * math.cos(a)
        k.box(q, (x - 0.5, y - 0.5, -16), (1, 1, 5), mat=flesh, rot=(-math.cos(a) * 32, -math.sin(a) * 38, 0), pivot=(x, y, -11))
    for s in (1, -1):                                                                        # the ears: a thick root and a dish
        e = k.bone("ear" + "rl"[s < 0], q, pivot=(s * 5.4, 5, -1), rot=(-8, -s * 24, -s * 40))
        k.box(e, (s * 5.4 - 2, 4, -2.5), (4, 5, 4)); k.plane(e, (s * 5.4 - 7, 6, -1.4), (14, 18, 0), dish(14, 18), FR)
        k.box(e, (s * 5.4 - 1, 8, -2.2), (2, 10, 1), mat=flesh)
    for i in range(6):
        for s in (1, -1): k.box(q, (s * (1 + min(i, 4) * 1.1) - 0.5, -4 + (i > 1) * 0.8, -10.4 + max(0, i - 3) * 2), (1, 3, 1), mat=tooth)
    j = k.bone("jaw", g, pivot=(0, -2, 3), rot=(14, 0, 0))
    k.box(j, (-6, -5.6, -4), (12, 4, 7)); k.box(j, (-5.6, -5, -11), (11, 3, 8)); jx = k.bone("jawx", j)
    k.box(jx, (-4.6, -2.2, -10), (9, 1, 12), mat=lambda c: ("fix", (112, 36, 48))); k.box(jx, (-4.5, -6.4, -9), (9, 2, 11), "belly")
    for i in range(5):
        for s in (1, -1): k.box(jx, (s * (1 + min(i, 3) * 1.25) - 0.5, -2.4, -10.8 + max(0, i - 2) * 2.2), (1, 3 + (i == 3), 1), mat=lambda c: ramp(BONE, 3 - 2 * c.down))
    k.finish(); grain("kit_apex_bellow")


def leg_apex_bellow():
    """A digger's leg: a barrel of a thigh in long hair, a short bare wrist, and a hand that is all spades."""
    s = leg("leg_apex_bellow", limb("fur", 94, 0.6), (8, 9, 9), (6, 8, 6)); n = s.knee
    s.box("ik_upper", (-5, -6, -5), (10, 9, 10)); s.box("ik_upper", (-4.4, -8.4, -4.4), (9, 4, 9))
    for x in (1, -1): s.plane("ik_upper", (x * 4.8, -13, -4.5), (0, 8, 9), shag(9, 8, 31 + x), FR)
    s.box("ik_lower", (-3.5, n - 3, -3.6), (7, 4, 7)); s.box("ik_lower", (-3.4, n - 8, -3.3), (7, 4, 6))
    s.box("ik_foot", (-4, 0, -4), (8, 3, 8), "foot"); s.box("ik_foot", (-3.5, 2.6, -3.4), (7, 2, 6), "foot")
    for x, a in ((-3, 16), (-1, 5), (1, -5), (3, -16)):                                      # the spades, four side by side
        at = dict(rot=(0, a, 0), pivot=(x, 0, -3)); y = 0.02 + 0.01 * (x > 0) + 0.02 * (abs(x) > 1)
        s.box("ik_foot", (x - 1, y, -7), (2, 2, 4), mat=spade, **at); s.box("ik_foot", (x - 0.5, y + 0.02, -9.6), (1, 1, 3), "claw", **at)
    leg_done(s, 0.9); grain("leg_apex_bellow")


ALL = [kit_apex_bellow, leg_apex_bellow]

if __name__ == "__main__":
    for part in ALL: part()
