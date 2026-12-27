"""The sculpted apexes of the Overworld's other lands, its ocean and its deep caves. See apex_bodies.py."""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from sculpt import Kit, over, mirror, ramp, hash2, leg, leg_done, arm, arm_done, BONE, GUM, DARK  # noqa: E402
from apex_bodies import A, B, curtain, fixed, lit  # noqa: E402
from apex_planets import GLOW, grain, hide  # noqa: E402

BLACK = fixed(DARK, 4)
WOOD = ((0x9A, 0x74, 0x4C), (0x7C, 0x5A, 0x3A), (0x62, 0x46, 0x2E), (0x48, 0x33, 0x23), (0x30, 0x22, 0x19))
ROCK = ((0xB4, 0xB2, 0xAC), (0x94, 0x93, 0x90), (0x78, 0x78, 0x78), (0x5C, 0x5D, 0x60), (0x42, 0x43, 0x48))
MOSS = ((0xA4, 0xC0, 0x58), (0x7E, 0x9E, 0x42), (0x5E, 0x80, 0x36), (0x44, 0x62, 0x2C), (0x2E, 0x46, 0x22))
CLOTH = {"c": ("fix", (0xC8, 0xBE, 0xA4)), "d": ("fix", (0xA0, 0x94, 0x7C)), "r": ("fix", (0x8A, 0x3A, 0x32))}
LEAVES = {"g": ("fix", MOSS[1]), "m": ("fix", MOSS[2]), "d": ("fix", MOSS[3]), "l": ("fix", MOSS[0])}


def chain(k, parent, name, at, lengths, mat, forward=True):
    """A run of boxes end to end, each bone turned on from the last: tails, horns, feelers. lengths = (long, wide,
    tall, turn up or down, turn sideways). Returns the last bone and where it ends."""
    seg, at = parent, tuple(at)
    d = -1 if forward else 1
    for i, (l, w, h, rx, ry) in enumerate(lengths):
        seg = k.bone(f"{name}{i}", seg, pivot=at, rot=(rx, ry, 0))
        z = at[2] - l if forward else at[2] - 1
        k.box(seg, (at[0] - w / 2, at[1] - h / 2, z), (w, h, l + 1), mat=mat(i) if mat.__name__ == "by_link" else mat)
        at = (at[0], at[1], at[2] + d * l)
    return seg, at


def links(f):
    def by_link(i):
        return f(i)
    return by_link


# ================================================================================================ desert
# Dunesting Tyrant. A scorpion as wide as a wagon, plated in carved sandstone. Everything about it is a hook: two uneven
# pincers held out in front, and a tail that comes right over its back. Its eyes are a crown of eight glossy beads.

SAND = ((0xF0, 0xDC, 0xA6), (0xDE, 0xC4, 0x86), (0xC4, 0xA6, 0x68), (0xA0, 0x82, 0x4E), (0x78, 0x60, 0x3A))


def kit_apex_dune():
    def carved(c):                                                      # a band of glyphs cut into the edge of each plate
        t = c.tone + grain(c, 3, 0.25, 4, 0.7)
        if abs(c.n[1]) < 0.5 and c.fy == c.fh - 2 and c.fw > 6 and (c.fx % 4 in (1, 2)):
            t += 1.6
        return (t, B)
    under = hide(A, 0.4)
    k = Kit("apex_dune", carved)
    g = k.group("hips", (0, 6, 8))
    k.box(g, (-6, -4, -6), (12, 5, 12), mat=under)
    for i, (z, w, y) in enumerate(((-7, 18, 2), (-3, 16, 1.4), (1, 13, 0.8), (5, 9, 0.2))):
        k.box(g, (-w / 2, y, z), (w, 3, 5), rot=(-7, 0, 0), pivot=(0, y, z))
        mirror(k, g, (w / 2 - 1, y - 2, z), (2, 4, 4), rot=(0, 0, -14), pivot=(w / 2, y + 1, z))
    # The tail: seven beads of plate, up, over and down again to the sting.
    tail, end = chain(k, g, "whip_t", (0, 2, 8), ((6, 7, 5, -28, 0), (6, 6, 5, -34, 0), (6, 6, 5, -32, 0), (6, 5, 4, -30, 0), (6, 5, 4, -30, 0), (5, 4, 4, -26, 0)), links(lambda i: carved), False)
    sting = k.bone("whip_t6", tail, pivot=end, rot=(-24, 0, 0))
    x, y, z = end
    k.box(sting, (-3, y - 3, z - 1), (6, 6, 6), mat=under)
    k.box(sting, (-2, y - 3.4, z + 1), (4, 1, 4), mat=GLOW)
    mirror(k, sting, (2.7, y - 2, z), (1, 3, 3), mat=GLOW)
    k.box(sting, (-1.5, y - 1.5, z + 4), (3, 3, 4), mat=BLACK)
    k.box(sting, (-0.5, y - 1, z + 7), (1, 2, 5), mat=BLACK, rot=(26, 0, 0), pivot=(0, y, z + 7))
    g = k.group("chest", (0, 6, -5))
    k.box(g, (-7, -4, -6), (14, 6, 13), mat=under)
    k.box(g, (-10, 1, -6), (20, 4, 13))
    k.box(g, (-8, 5, -5), (16, 2, 11))
    k.box(g, (-4, 7, -3), (8, 1, 7))
    for s in (1, -1):
        for zz, h in ((-4, 5), (0, 6), (4, 4)):                          # fins of stone along the edge
            k.box(g, (s * 9.5 - 1, 3, zz), (2, h, 3), rot=(20, 0, -s * 38), pivot=(s * 9.5, 3, zz))
        # A pincer: shoulder, forearm, then the hand with one fixed finger and one that shuts. The right is a hammer of a thing.
        big = 1 if s > 0 else 0
        arm_, e = chain(k, g, f"claw{'r' if s > 0 else 'l'}", (s * 7, 0, -4), ((8, 4, 4, 12, -s * 56), (8, 5, 5, -20, s * 26)), links(lambda i: under if i == 0 else carved))
        hand = k.bone(f"claw{'r' if s > 0 else 'l'}_hand", arm_, pivot=e, rot=(6, s * 44, 0))
        w, hh, l = (10, 8, 9) if big else (7, 6, 8)
        k.box(hand, (e[0] - w / 2, e[1] - hh / 2, e[2] - l), (w, hh, l + 1))
        k.box(hand, (e[0] - w / 2 + 1, e[1] + hh / 2, e[2] - l + 1), (w - 2, 1, l - 2))
        for t in (1, -1):
            f = k.bone(f"claw{'r' if s > 0 else 'l'}_f{t}", hand, pivot=(e[0] + t * w * 0.35, e[1], e[2] - l), rot=(0, -t * 20, 0))
            fx = e[0] + t * w * 0.35
            fw = 4 if big else 3
            k.box(f, (fx - fw / 2, e[1] - hh / 2 + 1, e[2] - l - 6), (fw, hh - 2, 7))
            tip = k.bone(f"claw{'r' if s > 0 else 'l'}_t{t}", f, pivot=(fx, e[1], e[2] - l - 5), rot=(0, t * 40, 0))
            k.box(tip, (fx - 1, e[1] - 1.5, e[2] - l - 11), (2, 3, 7), mat=BLACK)
            for q in (2, 4):
                k.box(f, (fx - t * (fw / 2 + 0.5) - 0.5, e[1] - 0.5, e[2] - l - q - 1), (1, 1, 1), mat=BLACK)
    g = k.group("neck", (0, 6, -13))
    k.box(g, (-5, -3, -3), (10, 6, 6), mat=under)
    g = k.group("head", (0, 6, -17))
    k.box(g, (-6, -2, -3), (12, 5, 7))
    k.box(g, (-7, 2, -4), (14, 2, 8), rot=(8, 0, 0), pivot=(0, 2, 4))
    k.box(g, (-4, -1.5, -5), (8, 3, 3), mat=under)
    for x, y, z, r in ((1.2, 3.9, -3.8, 2), (3.6, 3.4, -3.8, 2), (5.6, 2.6, -3.2, 1), (6.6, 2.0, -0.8, 1)):   # the crown of eyes, big in the middle
        mirror(k, g, (x - r / 2, y - 0.4, z - 0.6), (r, r, r), mat=BLACK)
        mirror(k, g, (x - r / 2 + (0.3 if r > 1 else 0.1), y + r - 1.3, z - 0.9), (1, 1, 1), mat=GLOW)
    for s in (1, -1):                                                   # mouth hooks
        k.box(g, (s * 2 - 1, -3, -7), (2, 3, 3), mat=under, rot=(0, s * 12, 0), pivot=(s * 2, 0, -5))
        k.box(g, (s * 2 - 0.5, -5, -7.4), (1, 3, 1), mat=BLACK, rot=(-12, 0, s * 12), pivot=(s * 2, -3, -7))
    k.finish(glow=True)


def leg_apex_dune():
    s = leg("leg_apex_dune", hide(B, 0.3, grain), (3, 9, 4), (2, 12, 3))
    s.box("ik_upper", (-2, -4, -2.5), (4, 5, 5), mat=hide(A, 0.4))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -2), (3, 4, 4), mat=hide(A, 0.4))
    s.box("ik_lower", (-0.5, s.knee + 1, -0.5), (1, 4, 1), mat=BLACK)
    s.box("ik_foot", (-1, 0, -1), (2, 4, 2), mat=BLACK)
    leg_done(s, 1.0)


# ================================================================================================ swamp
# Miremother. A toad the size of a pond, with the pond still on her: mud, reeds and a dead tree rooted in her back. Her eyes
# are the biggest of any apex, two half shut gold domes with a pupil like a cross.

MUD = ((0x8A, 0x78, 0x58), (0x6E, 0x5E, 0x46), (0x54, 0x48, 0x38), (0x3E, 0x35, 0x2C), (0x2A, 0x25, 0x20))


def warts(k, g, spots, m):
    for x, y, z, r in spots:
        k.box(g, (x - r / 2, y, z - r / 2), (r, 1, r), mat=m)


def kit_apex_mire():
    def blotch(c):
        return c.tag == "skin" and c.n[1] > -0.5 and hash2(int(c.x + 60) // 4, int(c.y + c.z + 90) // 3, 7) < 0.26

    def m(c):
        if c.tag == "belly" or c.n[1] < -0.5:
            return (c.tone, A)
        return (c.tone + (1.1 if blotch(c) else 0), B)
    k = Kit("apex_mire", m)
    mud, moss = fixed(MUD, 0, grain), fixed(MOSS, 0.6, grain)
    g = k.group("hips", (0, 9, 8))
    k.box(g, (-10, -8, -7), (20, 13, 15))
    k.box(g, (-8, 5, -7), (16, 3, 13))
    k.box(g, (-9, 6, -6), (18, 2, 10), mat=mud)
    warts(k, g, ((-7, 8, 4, 2), (6, 8, 2, 3)), hide(A, 0.8))
    curtain(k, g, (-7, 6, 8.3), 14, 11, 3, legend=LEAF_HANG)
    g = k.group("chest", (0, 9, -4))
    k.box(g, (-11, -9, -8), (22, 15, 15))
    k.box(g, (-9, 6, -7), (18, 3, 13))
    k.box(g, (-8, 8, -5), (16, 2, 11), mat=mud)
    k.box(g, (-6, 9.4, -3), (7, 1, 7), mat=lit((0x30, 0x40, 0x28), 90))    # a pool of standing water
    k.box(g, (1, 9, -4), (6, 2, 8), mat=moss)
    for s in (1, -1):
        k.box(g, (s * 9 - 2.5, 4, -5), (5, 4, 9), rot=(0, 0, -s * 18), pivot=(s * 9, 5, 0))   # poison glands
        warts(k, g, ((s * 9.5, 7.6, -3, 2), (s * 10.5, 6.8, 1, 2)), GLOW)
        curtain(k, g, (s * 11.3, 5, -7), 13, 9, 6 + s, True, legend=LEAF_HANG)
        curtain(k, g, (s * 10.6, -1, -5), 9, 7, 9 + s, True, legend=LEAF_HANG)
    # The dead tree: trunk, two forks and rags of moss.
    t = k.bone("tree", g, pivot=(4, 10, 1), rot=(-10, 0, -12))
    bark = fixed(WOOD, 1.6, lambda c: 0.9 if int(c.x + c.z + 80) % 3 == 0 else 0)
    k.box(t, (2, 9, -1), (4, 12, 4), mat=bark)
    for a, (x, z) in ((30, (6, 1)), (-28, (0.5, 3)), (12, (3, -2.5))):
        k.box(t, (x, 8, z - 1), (3, 2, 3), mat=bark, rot=(0, a, 0), pivot=(4, 10, 1))
    for n, (rz, rx, l) in enumerate(((-44, 8, 11), (34, -14, 13), (-6, 30, 8))):
        b = k.bone(f"bough{n}", t, pivot=(4, 20, 1), rot=(rx, 0, rz))
        k.box(b, (3, 19, 0), (2, l, 2), mat=bark)
        c = k.bone(f"twig{n}", b, pivot=(4, 19 + l * 0.7, 1), rot=(rx, 30, -rz * 1.3))
        k.box(c, (3.5, 19 + l * 0.6, 0.5), (1, 7, 1), mat=bark)
        curtain(k, b, (1.5, 19 + l * 0.8, 1), 5, 8, 20 + n, legend=LEAF_HANG)
    for x, z, h in ((-7, 4, 9), (-5.5, 5.5, 12), (-8, 1, 7), (-4, 5, 8)):   # cat-tails
        k.box(g, (x, 9, z), (1, h, 1), mat=fixed(MOSS, 1.6), rot=(-6, 0, x), pivot=(x, 9, z))
        k.box(g, (x - 0.5, 9 + h - 1, z - 0.5), (2, 4, 2), mat=fixed(WOOD, 2.4), rot=(-6, 0, x), pivot=(x, 9, z))
    g = k.group("neck", (0, 9, -13))
    k.box(g, (-10, -8, -4), (20, 13, 9))
    k.box(g, (-8, -10, -5), (16, 6, 9), "belly")
    g = k.group("head", (0, 9, -20))
    k.box(g, (-10, 0, -6), (20, 5, 12))
    k.box(g, (-8, 0.4, -9), (16, 4, 4))
    k.box(g, (-5.5, 1, -11), (11, 3, 3))
    mirror(k, g, (1.4, 3.2, -11.2), (1, 1, 1), mat=BLACK)
    k.box(g, (-9.6, -0.8, -7), (19, 1, 12), mat=fixed(GUM, 1.5))
    warts(k, g, ((-3, 5, -3, 2), (2, 5, 0, 3), (0, 4.4, -7, 2)), hide(A, 0.8))
    for s in (1, -1):
        e = k.bone(f"dome{'r' if s > 0 else 'l'}", g, pivot=(s * 6.5, 5, -2), rot=(0, -s * 26, s * 6))
        k.box(e, (s * 6.5 - 3.5, 3.6, -5.5), (7, 7, 8))
        k.box(e, (s * 6.5 - 3, 4.4, -6.2), (6, 5, 2), mat=GLOW)
        k.box(e, (s * 6.5 - 2.5, 6, -6.6), (5, 1, 1), mat=BLACK)              # the pupil, a cross lying on its side
        k.box(e, (s * 6.5 - 0.5, 4.8, -6.6), (1, 4, 1), mat=BLACK)
        k.box(e, (s * 6.5 - 4, 7.8, -7), (8, 3, 5), rot=(0, 0, -s * 8), pivot=(s * 6.5, 9, -5))   # the lid, never quite open
        k.box(e, (s * 6.5 - 4, 3, -6.8), (8, 1, 4))
    jaw = k.bone("jaw", g, pivot=(0, -1, 5), rot=(-9, 0, 0))
    k.box(jaw, (-10, -5, -11), (20, 4, 16), "belly", mat=over(m, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else (c.tone, A)))
    k.box(jaw, (-7, -5, -15), (14, 4, 5), mat=over(m, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else (c.tone, A)))
    k.box(jaw, (-7, -9, -10), (14, 5, 13), mat=lambda c: ("lit", (0x50, 0x58, 0x28), 70) if hash2(int(c.x + 40) // 2, int(c.z + c.y + 80) // 2, 3) < 0.2 else (c.tone - 0.4, A))   # the bag of its throat
    k.box(jaw, (-2, -1.6, -13), (4, 1, 14), mat=fixed(GUM, 0.3))
    curtain(k, jaw, (-9, -4, -11.4), 18, 8, 44, legend=LEAF_HANG, cut=0.2)
    k.finish(glow=True)


LEAF_HANG = {"b": ("fix", MOSS[2]), "s": ("fix", MOSS[3]), "k": ("fix", MOSS[4]), "a": ("fix", MOSS[1])}


def leg_apex_toad():
    def m(c):
        if c.bone == "ik_foot" and c.n[1] < 0.5:
            return (c.tone, A)
        return (c.tone + (1.1 if hash2(int(c.x + 40) // 3, int(c.y + c.z + 80) // 3, 7) < 0.25 else 0), B)
    s = leg("leg_apex_toad", m, (8, 7, 8), (5, 6, 5))
    s.box("ik_upper", (-5, -5, -5), (10, 7, 10))
    s.box("ik_foot", (-3, 0, -3), (6, 3, 6))
    for a in (-34, 0, 34):
        s.box("ik_foot", (-1, 0, -9), (2, 2, 7), rot=(0, a, 0), pivot=(0, 0, 0))
        s.box("ik_foot", (-1.5, 0, -10.5), (3, 2, 3), mat=hide(A, 0.4), rot=(0, a, 0), pivot=(0, 0, 0))
    s.plane("ik_foot", (-5, 0.5, -8), (10, 0, 6), ["aa.aaaa.aa", ".a.aaaa.a.", ".aaaaaaaa.", "..aaaaaa..", "..aaaaaa..", "...aaaa..."], {"a": (2.6, A)})
    leg_done(s, 0.8)


# ================================================================================================ plains
# Goldenreap. A mantis as tall as a barn, coloured like ripe wheat, with husks for wings. It can stand so still that the
# grass grows round it. Its eyes take up most of its head: two swollen honeycombs, and no telling which way they look.

WHEAT = {"w": (0.6, A), "h": (1.8, A), "s": (2.8, B), "b": (1.6, B), "k": (3.4, B)}


def husk(w, h, seed):
    rows = []
    for r in range(h):
        t = r / (h - 1)
        half = w / 2 * math.sin(math.pi * (0.12 + 0.8 * t)) ** 0.7
        row = ""
        for x in range(w):
            d = abs(x + 0.5 - w / 2)
            row += "." if d > half - (hash2(x, r, seed) < 0.12) else ("s" if d < 0.7 else ("k" if d > half - 1 else ("h" if (x + r // 3) % 3 else "w")))
        rows.append(row)
    return rows


def kit_apex_mantis():
    def m(c):
        if c.tag == "belly":
            return (c.tone, A)
        ringed = int(math.floor(c.z + 80)) % 5 == 0 and c.group in ("hips", "tail1", "tail2", "tail3")
        return (c.tone + (1.4 if ringed else 0) + grain(c, 3, 0.16, 2, 0.5), B)
    k = Kit("apex_mantis", m)
    g = k.group("tail3", (0, 9, 30))
    k.box(g, (-1.5, -1.5, -4), (3, 3, 8))
    for s in (1, -1):
        k.box(g, (s * 1.4 - 0.5, 0, 3), (1, 1, 7), mat=hide(A, 0.4), rot=(-16, s * 22, 0), pivot=(s * 1.4, 0, 3))
    g = k.group("tail2", (0, 9, 24))
    k.box(g, (-3, -3, -4), (6, 5, 9))
    g = k.group("tail1", (0, 9, 17))
    k.box(g, (-4, -4, -5), (8, 7, 10))
    g = k.group("hips", (0, 9, 5))
    k.box(g, (-4, -3.5, -8), (8, 7, 16))
    k.box(g, (-3, -4.5, -7), (6, 1, 14), "belly")
    for i, (x, rz, ry, rx, w, l) in enumerate(((2.4, -14, 14, 10, 9, 34), (-2.4, 14, -14, 10, 9, 34), (3, -34, 26, 2, 8, 29), (-3, 34, -26, 2, 8, 29))):   # wings like chaff, folded but not flat
        b = k.bone(f"husk{i}", g, pivot=(x, 4, -6), rot=(-rx, ry, rz))
        k.plane(b, (x - w / 2, 4, -6), (w, 0, l), husk(w, l, i), WHEAT)
    g = k.group("chest", (0, 22, -5), upright=True)
    k.box(g, (-2.5, -12, -2.5), (5, 22, 5))
    k.box(g, (-3.5, 4, -3), (7, 6, 6))
    k.box(g, (-4.5, -11, -3), (9, 4, 7))
    k.box(g, (-1.5, -9, -3.2), (3, 14, 1), "belly")
    for y in (-6, -2, 2):
        mirror(k, g, (2.2, y, -0.5), (2, 1, 1), mat=hide(B, 1.6), rot=(0, 0, 24), pivot=(2.2, y, 0))
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (3.6, 7, -1)))
    g = k.group("neck", (0, 34, -9), upright=True)
    k.box(g, (-1.5, -4, -1.5), (3, 8, 3))
    g = k.group("head", (0, 38, -12))
    k.box(g, (-4, 0, -3), (8, 4, 5))                                       # a wedge, wide at the top, all of it eyes
    k.box(g, (-2.5, -3, -3.5), (5, 4, 4))
    k.box(g, (-1.5, -5, -3.5), (3, 3, 3), mat=hide(A, 0.4))
    comb = lambda c: ("lit", (0x50, 0x38, 0x10), 235) if (int(math.floor(c.lx * 1.0 + 40)) + 2 * int(math.floor(c.y + 80)) + int(math.floor(c.z + 80))) % 3 else ("lit", (0x40, 0x28, 0x08), 110)
    for s in (1, -1):
        e = k.bone(f"comb{'r' if s > 0 else 'l'}", g, pivot=(s * 4, 2, -1), rot=(0, 0, -s * 30))
        k.box(e, (s * 5 - 2.5, -2, -4), (5, 8, 6), mat=comb)
        k.box(e, (s * 5 - 2, -3, -3.4), (4, 10, 5), mat=comb)
        k.box(e, (s * 6 - 2, -1, -3), (4, 6, 4), mat=comb)
        chain(k, g, f"whip_{'r' if s > 0 else 'l'}", (s * 1.2, 4, -3), ((7, 1, 1, 52, -s * 14), (8, 1, 1, -18, -s * 10), (8, 1, 1, -30, -s * 8)), hide(B, 1.4))
        jaw_ = k.bone(f"mand{'r' if s > 0 else 'l'}", g, pivot=(s * 1, -4, -3), rot=(0, 0, s * 14))
        k.box(jaw_, (s * 1.4 - 0.5, -8, -3.6), (1, 4, 2), mat=BLACK)
    k.finish(glow=True)


def leg_apex_reed():
    s = leg("leg_apex_reed", hide(B, 0, grain), (2, 14, 2), (1, 16, 1))
    s.box("ik_upper", (-1.5, -5, -1.5), (3, 6, 3))
    s.box("ik_lower", (-1, s.knee - 1, -1), (2, 3, 2), mat=hide(A, 0.4))
    for y in (4, 7, 10):
        s.box("ik_lower", (-0.5, s.knee - y, 0.5), (1, 1, 2), mat=hide(A, 0.8))
    s.box("ik_foot", (-0.5, 0, -0.5), (1, 3, 1))
    for a in (-24, 24):
        s.box("ik_foot", (-0.5, 0, -4), (1, 1, 4), mat=hide(B, 1.4), rot=(0, a, 0), pivot=(0, 0, 0))
    leg_done(s, 1.6)


def arm_apex_snatch():
    """Folded like a jackknife: a long thigh of an arm lined with spikes, and a barbed blade that shuts against it."""
    s = arm("arm_apex_snatch", hide(B, 0, grain), (3, 14, 4), (2, 14, 3))
    s.box("ik_upper_plus", (-2.5, -9, -3), (5, 8, 6))
    s.box("ik_upper_plus", (-1.6, -11, -2.6), (3, 10, 1), mat=GLOW)        # a flash of colour it only shows when it opens
    for i in range(5):
        s.box("ik_upper_plus", (-0.5, -4 - i * 2.2, -4.5), (1, 1, 3), mat=BLACK, rot=(-18, 0, 0), pivot=(0, -4 - i * 2.2, -2))
    for i in range(6):
        s.box("ik_lower_plus", (-0.5, s.elbow - 2 - i * 2.2, -3.5), (1, 1, 3), mat=BLACK, rot=(22, 0, 0), pivot=(0, s.elbow - 2 - i * 2.2, -1))
    w = s.wrist
    s.box("hand", (-1, w - 6, -1.5), (2, 7, 3), mat=hide(A, 0.4))
    s.box("hand", (-0.5, w - 12, -1), (1, 7, 2), mat=BLACK, rot=(-24, 0, 0), pivot=(0, w - 6, 0))
    arm_done(s, 0.9, glow=True)


# ================================================================================================ forest
# Rootcrown Hart. The oldest stag in the wood, and by now the wood has mostly won: bark for hide, moss for a mane, and
# antlers that are two living trees meeting over its head. Its eyes are knot-holes with fireflies going round inside.

def canopy(w, h, seed):
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            d = math.hypot((x + 0.5 - w / 2) / (w / 2), (r + 0.5 - h / 2) / (h / 2)) + 0.35 * hash2(x // 2, r // 2, seed)
            row += "." if d > 1.05 or hash2(x, r, seed + 1) < 0.08 else ("l" if hash2(x // 2, r // 2, seed + 2) < 0.25 else ("g" if (x + r) % 3 else "m"))
        rows.append(row)
    return rows


def kit_apex_hart():
    def bark(c):
        return 0.9 if int(math.floor(c.x + c.z + 80 + 2 * hash2(int(c.y) // 4, 1))) % 3 == 0 else (0.4 if hash2(int(c.y) // 2, int(c.x + c.z) // 2, 5) < 0.2 else 0)

    def m(c):
        if c.tag == "skin" and c.n[1] > 0.5:
            return ramp(MOSS, 1 + 1.4 * hash2(int(c.x + 40) // 2, int(c.z + 40) // 2, 6))
        return (c.tone + bark(c), A if c.tag == "belly" else B)
    k = Kit("apex_hart", m)
    moss = fixed(MOSS, 0.6, grain)
    g = k.group("tail3", (0, 26, 26))
    k.box(g, (-0.5, -0.5, -1), (1, 1, 2))
    g = k.group("tail2", (0, 26, 23))
    k.box(g, (-1, -1, -2), (2, 2, 3))
    curtain(k, g, (-2, 0, 0), 5, 9, 4, legend=LEAF_HANG)
    g = k.group("tail1", (0, 26, 19))
    k.box(g, (-2, -2, -3), (4, 4, 5))
    g = k.group("hips", (0, 25, 9))
    k.box(g, (-5, -6, -8), (10, 11, 16))
    k.box(g, (-4, 5, -7), (8, 1, 14))
    for s in (1, -1):
        curtain(k, g, (s * 5.3, 4, -7), 14, 10, 11 + s, True, legend=LEAF_HANG, cut=0.2)
        k.box(g, (s * 5 - 1, -3, 2), (3, 2, 4), mat=fixed(BONE, 1.4))       # shelf fungus
        k.box(g, (s * 5 - 0.5, -0.5, 4), (3, 1, 3), mat=fixed(BONE, 0.8))
    for x, z, h in ((2, -3, 5), (-2, 3, 4)):                              # saplings on its back
        k.box(g, (x, 6, z), (1, h, 1), mat=fixed(WOOD, 1))
        k.plane(g, (x - 3, 5 + h, z + 0.5), (7, 6, 0), canopy(7, 6, h), LEAVES, rot=(0, 45, 0), pivot=(x + 0.5, 6, z + 0.5))
        k.plane(g, (x - 3, 5 + h, z + 0.5), (7, 6, 0), canopy(7, 6, h), LEAVES, rot=(0, -45, 0), pivot=(x + 0.5, 6, z + 0.5))
    g = k.group("chest", (0, 27, -6))
    k.box(g, (-6, -8, -7), (12, 14, 14))
    k.box(g, (-4.5, 6, -7), (9, 2, 11))
    for s in (1, -1):
        curtain(k, g, (s * 6.3, 5, -7), 13, 15, 14 + s, True, legend=LEAF_HANG, cut=0.25)
    curtain(k, g, (-6, 1, -7.3), 12, 17, 17, legend=LEAF_HANG)
    g = k.group("neck", (0, 38, -14))
    k.box(g, (-4, -5, -7), (8, 9, 14))
    curtain(k, g, (-4, -3, -7.3), 8, 15, 21, legend=LEAF_HANG)
    for s in (1, -1):
        curtain(k, g, (s * 4.3, 2, -7), 13, 14, 23 + s, True, legend=LEAF_HANG)
        curtain(k, g, (s * 3, -4, -6), 11, 12, 27 + s, True, legend=LEAF_HANG)
    g = k.group("head", (0, 47, -20))
    k.box(g, (-3.5, -3, -4), (7, 7, 8))
    k.box(g, (-2.5, -2.6, -10), (5, 5, 7))
    k.box(g, (-2, -2.4, -14), (4, 4, 5))
    k.box(g, (-1.5, 1.6, -13), (3, 1, 9), mat=moss)
    k.box(g, (-2, 0, -14.6), (4, 2, 2), mat=fixed(WOOD, 3))
    for s in (1, -1):
        k.box(g, (s * 3.2 - 1, -1, -4.6), (2, 4, 4), mat=fixed(WOOD, 2.6))    # the ring of the knot
        k.box(g, (s * 3.9 - 0.5, -0.5, -4), (1, 3, 3), mat=BLACK)
        for y, z in ((1.4, -3.6), (0.2, -2.2), (-0.3, -3.9)):
            k.box(g, (s * 4.2 - 0.5, y, z), (1, 1, 1), mat=GLOW) if y != -0.3 else k.box(g, (s * 4.0 - 0.5, y, z), (1, 1, 1), mat=lit((0x20, 0x30, 0x18), 130))
        ear = k.bone(f"ear_{'r' if s > 0 else 'l'}", g, pivot=(s * 3, 2, 2), rot=(0, s * 30, s * 14))
        k.box(ear, (s * 6 - 3, 1, 1), (6, 3, 1))
        # An antler is a tree: a trunk that leans out, boughs off it, and leaves at every end.
        wood = fixed(WOOD, 0.8, lambda c: 0.9 if int(c.y + c.x + 80) % 3 == 0 else 0)
        n = "r" if s > 0 else "l"
        a = k.bone(f"antler_a{n}", g, pivot=(s * 2, 4, 0), rot=(-14, 0, -s * 40))
        k.box(a, (s * 2 - 1.5, 3, -1.5), (3, 11, 3), mat=wood)
        b = k.bone(f"antler_b{n}", a, pivot=(s * 2, 13, 0), rot=(0, 0, s * 34))
        k.box(b, (s * 2 - 1, 12, -1), (2, 12, 2), mat=wood)
        c = k.bone(f"antler_c{n}", b, pivot=(s * 2, 23, 0), rot=(0, 0, s * 26))
        k.box(c, (s * 2 - 0.5, 22, -0.5), (1, 9, 1), mat=wood)
        for q, (par, y, l, rx, rz) in enumerate(((a, 9, 9, 58, -10), (a, 12, 11, 10, -52), (b, 17, 9, 40, -40), (b, 20, 9, -30, -46), (c, 27, 6, 24, -40))):
            t = k.bone(f"bough{q}{n}", par, pivot=(s * 2, y, 0), rot=(-rx if q else rx * -1, 0, s * rz))
            k.box(t, (s * 2 - 0.5, y, -0.5), (1, l, 1), mat=wood)
            if q:
                for turn in (40, -50):
                    k.plane(t, (s * 2 - 5, y + l - 5, 0), (10, 9, 0), canopy(10, 9, q * 3 + s), LEAVES, rot=(0, turn, 0), pivot=(s * 2, y, 0))
        for turn in (30, -60):
            k.plane(c, (s * 2 - 6, 26, 0), (12, 10, 0), canopy(12, 10, 9 + s), LEAVES, rot=(0, turn, 0), pivot=(s * 2, 26, 0))
        k.box(b, (s * 2 - 0.5, 16, -1.4), (1, 1, 1), mat=GLOW)               # a few fireflies that got out
        k.box(a, (s * 2 + s * 2, 11, 2), (1, 1, 1), mat=GLOW)
    jaw = k.bone("jaw", g, pivot=(0, -2, 0), rot=(-8, 0, 0))
    k.box(jaw, (-2, -4, -12), (4, 2, 12), mat=over(m, lambda c: ramp(GUM, 3) if c.n[1] > 0.5 else None))
    curtain(k, jaw, (-2, -3, -12.2), 4, 11, 41, legend=LEAF_HANG)
    curtain(k, jaw, (0, -3, -11), 9, 9, 42, True, legend=LEAF_HANG)
    k.finish(glow=True)


def leg_apex_hart():
    bark = lambda c: 0.9 if int(math.floor(c.x + c.z + 80)) % 3 == 0 else 0
    s = leg("leg_apex_hart", hide(B, 0, bark), (4, 11, 5), (2, 14, 2))
    s.box("ik_upper", (-3, -7, -3.5), (6, 8, 7))
    s.box("ik_upper", (-3.2, -1, -3.7), (6, 2, 7), mat=fixed(MOSS, 1, grain))
    s.box("ik_lower", (-1.5, s.knee - 2, -1.5), (3, 4, 3))
    s.box("ik_lower", (-1.5, s.knee - 12, -1.5), (3, 4, 3), mat=fixed(MOSS, 1.4, grain))
    s.box("ik_foot", (-1.5, 2, -1.5), (3, 2, 3))
    for x in (-2, 0.2):
        s.box("ik_foot", (x, 0, -3), (2, 3, 4), mat=fixed(WOOD, 3))
    leg_done(s, 1.35)


# ================================================================================================ savanna
# Sunmane Sovereign. A lion whose mane is a whole field on fire at sunset: three rings of dry grass standing straight out
# from its face like the sun's rays. Its eyes are thin upright slits, with a black tear running from each to its jaw.

RAY = {"y": (0.4, A), "o": (1.8, A), "r": (3, A), "b": (1.6, B), "k": ("fix", (0x4A, 0x24, 0x18)), "e": ("lit", (0x50, 0x20, 0x08), 170)}


def ray(l, w, seed, tip="k"):
    rows = []
    for r in range(l):                                                  # tip first
        t = r / (l - 1)
        half = max(0.5, w / 2 * min(1, t * 2.2))
        rows.append("".join("." if abs(x + 0.5 - w / 2) > half else (tip if t < 0.18 else ("r" if t < 0.34 else ("y" if abs(x + 0.5 - w / 2) < 1 else ("o" if abs(x + 0.5 - w / 2) < 2 else "b")))) for x in range(w)))
    return rows


def kit_apex_sun():
    def m(c):
        if c.tag == "belly" or c.n[1] < -0.5:
            return (c.tone - 0.4, A)
        spot = c.tag == "skin" and hash2(int(c.x + 60) // 2, int(c.y + c.z + 90) // 3, 8) < 0.13 and c.group in ("hips", "tail1")
        return (c.tone + (1.6 if spot else 0), B)
    k = Kit("apex_sun", m)
    dark = fixed(((0x5A, 0x30, 0x20), (0x46, 0x24, 0x1A), (0x34, 0x1A, 0x14), (0x24, 0x12, 0x10), (0x16, 0x0A, 0x0A)))
    g = k.group("tail3", (0, 13, 38))
    k.box(g, (-1, -1, -4), (2, 2, 8))
    for i, (rx, ry) in enumerate(((0, 0), (-24, 14), (24, -14), (0, 30), (0, -30))):   # a tuft that smoulders
        b = k.bone(f"whip_f{i}", g, pivot=(0, 0, 2), rot=(rx, ry, 0))
        k.plane(b, (-2.5, 0, 2), (5, 0, 13), ray(13, 5, i, "e")[::-1], RAY, rot=(0, 0, i * 36), pivot=(0, 0, 2))
    g = k.group("tail2", (0, 12, 31))
    k.box(g, (-1, -1, -5), (2, 2, 10))
    g = k.group("tail1", (0, 12, 23))
    k.box(g, (-1.5, -1.5, -4), (3, 3, 9))
    g = k.group("hips", (0, 12, 10))
    k.box(g, (-4, -5, -10), (8, 10, 19))
    k.box(g, (-3, 5, -9), (6, 1, 16))
    mirror(k, g, (3, -5, 0), (3, 9, 8))
    g = k.group("chest", (0, 12, -6))
    k.box(g, (-6, -8, -9), (12, 14, 17))
    k.box(g, (-4.5, 6, -8), (9, 2, 13))
    mirror(k, g, (5, -4, -7), (3, 10, 9))
    k.box(g, (-4.5, -9, -9), (9, 1, 14), "belly")
    g = k.group("neck", (0, 15, -15))
    k.box(g, (-5, -6, -5), (10, 11, 10), mat=dark)
    g = k.group("head", (0, 17, -23))
    k.box(g, (-4.5, -4, -3), (9, 9, 8))
    k.box(g, (-3, -3.4, -8), (6, 5, 6))
    k.box(g, (-2, 1, -8.4), (4, 1, 6), rot=(8, 0, 0), pivot=(0, 1, -3))
    k.box(g, (-1.5, 0.4, -8.8), (3, 2, 1), mat=dark)
    k.box(g, (-3.5, -3.4, -8.2), (7, 2, 3), "belly")
    k.box(g, (-1, 4, -4), (2, 2, 7), mat=dark)
    # The mane: three rings of rays, the back ring longest, standing off a dark collar.
    k.box(g, (-6, -5.5, 2), (12, 12, 2), mat=dark)
    k.box(g, (-4.5, -7, 2.4), (9, 15, 2), mat=dark)
    for ring, (count, l, w, r0, z, lean) in enumerate(((14, 17, 5, 5, 3.6, 22), (13, 12, 5, 5, 2.4, 10), (12, 7, 4, 4.4, 1.2, -6))):
        for i in range(count):
            a = 360 / count * (i + 0.5 * (ring % 2))
            ll = l + int(3 * hash2(i, ring, 3)) - (3 if 140 < a < 220 else 0)
            b = k.bone(f"mane{ring}_{i}", g, pivot=(0, 0.5, z), rot=(0, 0, a))
            k.plane(b, (-w / 2, 0.5 + r0, z), (w, ll, 0), ray(ll, w, i), RAY, rot=(lean, 0, 0), pivot=(0, 0.5 + r0, z))
    for s in (1, -1):
        k.box(g, (s * 2.8 - 1, 0.4, -3.6), (2, 4, 1), mat=dark)
        k.box(g, (s * 2.8 - 0.5, 0.8, -3.9), (1, 3, 1), mat=GLOW)
        k.box(g, (s * 3.2 - 0.5, -4, -3.8), (1, 5, 1), mat=dark)               # the tear
        k.box(g, (s * 2.8 - 1.5, 3.6, -4.4), (3, 1, 3), rot=(0, 0, s * 18), pivot=(s * 2.8, 4, -4))
        ear = k.bone(f"ear_{'r' if s > 0 else 'l'}", g, pivot=(s * 3.6, 5, 0), rot=(0, 0, -s * 18))
        k.box(ear, (s * 3.8 - 1.5, 4.4, -1), (3, 3, 2))
        k.box(g, (s * 2 - 0.5, -6.4, -8), (1, 4, 1), "tooth")
        k.box(g, (s * 4.4 - 0.5, -2, -4), (2, 3, 4), "belly")
    jaw = k.bone("jaw", g, pivot=(0, -3.4, 0), rot=(-20, 0, 0))
    k.box(jaw, (-2.5, -5.4, -7.4), (5, 2, 8), mat=over(m, lambda c: ramp(GUM, 1.5) if c.n[1] > 0.5 else (c.tone, A)))
    mirror(k, jaw, (1.4, -3.6, -7), (1, 2, 1), "tooth")
    for i, x in enumerate((-2, 0, 2)):
        b = k.bone(f"beard{i}", jaw, pivot=(x, -5, -5), rot=(16, 0, 180 + x * 6))
        k.plane(b, (x - 2, -5, -5), (4, 8, 0), ray(8, 4, i), RAY)
    k.finish(glow=True)


def leg_apex_lion():
    s = leg("leg_apex_lion", hide(B, 0), (5, 10, 6), (3, 10, 4))
    s.box("ik_upper", (-3, -7, -4), (6, 8, 8))
    s.box("ik_lower", (-2, s.knee - 3, -2), (4, 4, 5))
    s.box("ik_foot", (-3, 0, -3.5), (6, 3, 7), mat=hide(A, 0.4))
    for x in (-2.8, -0.9, 1):
        s.box("ik_foot", (x, 0, -5.5), (2, 2, 3), mat=hide(A, 0.4))
        s.box("ik_foot", (x + 0.5, 0, -7), (1, 1, 2), mat=BLACK)
    leg_done(s, 1.05)


# ================================================================================================ coast
# Wreckback. A hermit crab that outgrew every shell on the beach and moved into a ship. The broken hull rides on its back,
# mast, torn sail, lantern and all. Its eyes stand up on two long stalks and look in different directions.

PLANK = ((0xB0, 0x92, 0x6C), (0x94, 0x78, 0x56), (0x78, 0x60, 0x44), (0x5A, 0x47, 0x34), (0x3C, 0x30, 0x25))


def rag(w, h, seed):
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            hole = hash2(x // 3, r // 3, seed) < 0.16 or r > h - 2 - int(5 * hash2(x // 2, 1, seed))
            row += "." if hole else ("r" if (x // 4) % 2 else ("d" if hash2(x, r // 2, seed + 1) < 0.2 else "c"))
        rows.append(row)
    return rows


def kit_apex_wreck():
    def m(c):
        t = c.tone + grain(c, 3, 0.2, 3, 0.8)
        if c.n[1] > 0.5 and hash2(int(c.x + 60) // 2, int(c.z + 60) // 2, 4) < 0.16:
            t -= 1.2
        return (t, B)
    under = hide(A, 0.4)

    def plank(c):
        seam = int(math.floor(c.y + 80)) % 3 == 0 if abs(c.n[1]) < 0.5 else int(math.floor(c.x + 80)) % 3 == 0
        return ramp(PLANK, c.tone + (1.4 if seam else 0) + (0.7 if hash2(int(c.z + 60) // 5, int(c.y + 60) // 3, 2) < 0.3 else 0))
    k = Kit("apex_wreck", m)
    g = k.group("hips", (0, 9, 8))
    k.box(g, (-7, -4, -6), (14, 7, 12), mat=under)
    # The hull lies tipped to one side, stern in the air, its bow stove in where the crab climbs out.
    h = k.bone("hull", g, pivot=(0, 4, 0), rot=(-10, 6, 13))
    for y, w, z0, z1 in ((2, 10, -11, 14), (5, 15, -12, 17), (8, 18, -11, 19), (11, 20, -9, 20)):
        for s in (1, -1):
            cut = 5 if s > 0 and y > 7 else 0                              # the hole in her side
            k.box(h, (s * w / 2 - 1, y, z0 + cut), (2, 3, z1 - z0 - cut), mat=plank)
        k.box(h, (-w / 2, y, z1 - 2), (w, 3, 2), mat=plank)
    k.box(h, (-5, 1, -11), (10, 2, 24), mat=plank)
    k.box(h, (-8, 9, -5), (16, 1, 22), mat=plank)
    k.box(h, (-9, 14, 11), (18, 5, 9), mat=plank)                           # the stern cabin
    k.box(h, (-10, 19, 10), (20, 1, 11), mat=fixed(PLANK, 2.4))
    for x in (-6, -1.5, 3):
        k.box(h, (x, 15, 19.4), (3, 3, 1), mat=GLOW)
    for z in (-8, -3, 2, 7):                                             # ribs that stick up past the planks
        k.box(h, (-10.6, 8, z), (1, 8 - (z % 3), 1), mat=fixed(PLANK, 3))
        if z > -4:
            k.box(h, (9.6, 8, z), (1, 7 - (z % 2), 1), mat=fixed(PLANK, 3))
    k.box(h, (-1, 3, -20), (2, 2, 11), mat=plank, rot=(26, 0, 0), pivot=(0, 4, -10))
    mast = k.bone("mast", h, pivot=(0, 10, 2), rot=(8, 0, 7))
    k.box(mast, (-1, 9, 1), (2, 25, 2), mat=fixed(PLANK, 2.4))
    k.box(mast, (-9, 28, 1.4), (18, 1, 1), mat=fixed(PLANK, 3), rot=(0, 0, -9), pivot=(0, 28, 2))
    k.plane(mast, (-8, 13, 1), (16, 15, 0), rag(16, 15, 5), CLOTH, rot=(0, 0, -9), pivot=(0, 28, 2))
    k.box(mast, (-9.5, 20, 0.5), (3, 4, 3), mat=GLOW)
    k.box(mast, (-9, 24, 1.5), (1, 5, 1), mat=BLACK)
    k.box(mast, (-10, 19.4, 0), (4, 1, 4), mat=BLACK)
    for s in (1, -1):
        curtain(k, h, (s * 10.4, 8, -4), 20, 8, 5 + s, True, legend=LEAF_HANG, cut=0.35)
    for x, y, z, r in ((10.4, 9, 2, 3), (10.6, 6, 8, 2), (-10.8, 10, 12, 3), (-9.8, 6, 3, 2)):
        k.box(h, (x - r / 2, y, z), (r, r, r), mat=fixed(BONE, 0.8))
    g = k.group("chest", (0, 9, -5))
    k.box(g, (-10, -4, -7), (20, 8, 13))
    k.box(g, (-8, 4, -6), (16, 2, 11))
    k.box(g, (-9, -5, -6), (18, 2, 11), mat=under)
    for x in (-8, -4, 0, 4, 8):
        k.box(g, (x - 1, 2, -9), (2, 2, 3), rot=(14, 0, 0), pivot=(x, 3, -7), mat=hide(A, 1))
    for s in (1, -1):
        n = "r" if s > 0 else "l"
        a, e = chain(k, g, f"claw{n}", (s * 9, 0, -4), ((7, 5, 5, -8, -s * 40), (6, 5, 6, 10, s * 30)), links(lambda i: m))
        hand = k.bone(f"claw{n}_hand", a, pivot=e, rot=(-6, s * 34, 0))
        W, H = (12, 15) if s < 0 else (6, 9)                               # the left one is a door, and it shuts it
        k.box(hand, (e[0] - W / 2, e[1] - H * 0.55, e[2] - 5), (W, H, 6))
        k.box(hand, (e[0] - W / 2 + 1, e[1] - H * 0.55 + 1, e[2] - 6), (W - 2, H - 3, 2), mat=under)
        for x, y in ((-0.25, 0.1), (0.2, -0.2), (0.1, 0.25)):
            k.box(hand, (e[0] + x * W - 1, e[1] + y * H - 1, e[2] - 7), (2, 2, 2), mat=fixed(BONE, 0.8))
        top = e[1] + H * 0.45
        for t in (1, -1):
            f = k.bone(f"claw{n}_f{t}", hand, pivot=(e[0] + t * W * 0.3, top - 1, e[2] - 2), rot=(20, 0, -t * 10))
            k.box(f, (e[0] + t * W * 0.3 - W * 0.18, top - 1, e[2] - 4), (round(W * 0.36), round(H * 0.45), 4))
            k.box(f, (e[0] + t * W * 0.24 - 1, top - 2 + H * 0.45, e[2] - 3.5), (2, 3, 3), mat=BLACK, rot=(0, 0, t * 20), pivot=(e[0] + t * W * 0.24, top + H * 0.4, e[2] - 2))
    g = k.group("neck", (0, 9, -13))
    k.box(g, (-6, -3, -3), (12, 6, 6))
    g = k.group("head", (0, 9, -16))
    k.box(g, (-6, -2, -3), (12, 5, 6))
    for x in (-3, -1, 1, 3):
        k.box(g, (x - 0.5, -6, -3.6), (1, 5, 1), mat=under, rot=(-10, 0, x * 3), pivot=(x, -2, -3))
    for s in (1, -1):
        n = "r" if s > 0 else "l"
        st = k.bone(f"stalk{n}", g, pivot=(s * 3, 2, -1), rot=(18 if s > 0 else 34, 0, -s * (14 if s > 0 else 26)))
        k.box(st, (s * 3 - 1, 2, -2), (2, 11, 2), mat=under)
        eye = k.bone(f"stalk_e{n}", st, pivot=(s * 3, 14, -1), rot=(-10, -s * 20 if s > 0 else 34, 0))
        k.box(eye, (s * 3 - 2, 12, -3), (4, 5, 4), mat=GLOW)
        k.box(eye, (s * 3 - 1.5, 14, -3.5), (3, 1, 1), mat=BLACK)
        k.box(eye, (s * 3 - 2.5, 16, -3.4), (5, 1, 5))
        chain(k, g, f"whip_{n}", (s * 5, 1, -3), ((8, 1, 1, 24, -s * 30), (9, 1, 1, -18, -s * 8), (9, 1, 1, -18, -s * 6)), hide(A, 1))
    k.finish(glow=True)


def leg_apex_crab():
    s = leg("leg_apex_crab", hide(B, 0, grain), (5, 9, 5), (3, 12, 3))
    s.box("ik_upper", (-3, -4, -3), (6, 5, 6))
    s.box("ik_lower", (-2, s.knee - 2, -2), (4, 4, 4), mat=hide(A, 0.4))
    s.box("ik_foot", (-1, 0, -1), (2, 5, 2), mat=hide(A, 1.4))
    s.box("ik_foot", (-0.5, 0, -2), (1, 2, 1), mat=BLACK)
    leg_done(s, 1.2)


# ================================================================================================ hills
# Screeback. A pangolin roofed in slates, with ore showing in the cracks and grass growing between. It rolls itself up and
# comes down the hill as a boulder. Small sunk eyes sit under a stone brow, one each side of a very long nose.

SLATE = {"a": (0.6, B), "b": (1.7, B), "c": (3, B)}


def slate(w, l, seed):
    rows = []
    for r in range(l):                                                  # root first, point last
        half = w / 2 * (1 if r < l * 0.55 else 1 - 0.75 * (r - l * 0.55) / (l * 0.45))
        rows.append("".join("." if abs(x + 0.5 - w / 2) > half else ("c" if r == l - 1 or abs(x + 0.5 - w / 2) > half - 1 else ("b" if hash2(x // 2, r // 2, seed) < 0.35 else "a")) for x in range(w)))
    return rows


def kit_apex_scree():
    rock = hide(B, 0, lambda c: grain(c, 3, 0.25, 6, 0.8))
    skin = hide(A, 0.4, grain)
    k = Kit("apex_scree", skin)

    def roof(g, w, y, z0, z1, rows, seed):
        """Slates in overlapping courses over the back and down the sides."""
        n = 0
        for i in range(rows):
            z = z0 + (z1 - z0) * i / rows
            for a in ((-78, -40, 0, 40, 78) if i % 2 else (-94, -60, -20, 20, 60, 94)):
                r = w / 2 + 0.5
                size = 6 + int(2 * hash2(i, a, seed))
                b = k.bone(f"{g.name if hasattr(g, 'name') else g}_s{seed}_{n}", g, pivot=(0, y, z), rot=(0, 0, -a))
                lift = 16 + 10 * hash2(a, i, seed + 1)
                k.box(b, (-size / 2, y + r, z), (size, 2, 6), mat=rock, rot=(-lift, 0, 0), pivot=(0, y + r, z))
                k.box(b, (-size / 2 + 1, y + r, z + 5), (size - 2, 1, 3), mat=hide(B, 1.2, grain), rot=(-lift, 0, 0), pivot=(0, y + r, z))
                if hash2(i, a, seed + 2) < 0.16:
                    k.box(b, (-1, y + r + 1.4, z + 2), (2, 1, 2), mat=GLOW, rot=(-lift, 0, 0), pivot=(0, y + r, z))
                elif hash2(i, a, seed + 3) < 0.2 and abs(a) < 61:
                    k.box(b, (-size / 2, y + r + 1.4, z), (size - 2, 1, 3), mat=fixed(MOSS, 0.8, grain), rot=(-lift, 0, 0), pivot=(0, y + r, z))
                n += 1
    g = k.group("tail3", (0, 9, 39))
    k.box(g, (-3, -2, -5), (6, 4, 9))
    roof(g, 5, -1, -5, 6, 2, 1)
    g = k.group("tail2", (0, 9, 30))
    k.box(g, (-4, -3, -5), (8, 6, 10))
    roof(g, 8, -1, -5, 5, 2, 2)
    g = k.group("tail1", (0, 10, 21))
    k.box(g, (-5, -4, -5), (10, 8, 11))
    roof(g, 11, -1, -5, 5, 2, 3)
    g = k.group("hips", (0, 12, 9))
    k.box(g, (-7, -7, -8), (14, 13, 16))
    roof(g, 15, -1, -8, 7, 3, 4)
    g = k.group("chest", (0, 12, -6))
    k.box(g, (-7, -7, -7), (14, 13, 15))
    roof(g, 15, -1, -8, 7, 3, 5)
    k.p.bone("at_arm", parent="chest", pivot=(6, 9, -9))
    g = k.group("neck", (0, 11, -15))
    k.box(g, (-4, -4, -4), (8, 8, 8))
    roof(g, 9, 0, -4, 3, 1, 6)
    g = k.group("head", (0, 11, -22))
    k.box(g, (-3.5, -3, -3), (7, 6, 7))
    k.box(g, (-2.5, -2.6, -8), (5, 4, 6))
    k.box(g, (-1.5, -2.4, -14), (3, 3, 7))
    k.box(g, (-1, -2, -15), (2, 2, 2), mat=BLACK)
    k.box(g, (-4.5, 2.4, -4), (9, 2, 8), mat=rock, rot=(6, 0, 0), pivot=(0, 3, 4))
    k.box(g, (-3, 3.6, -1), (6, 2, 6), mat=rock, rot=(-14, 0, 0), pivot=(0, 3, -1))
    k.box(g, (-2, 1.4, -8.4), (4, 1, 5), mat=rock, rot=(10, 0, 0), pivot=(0, 2, -4))
    for s in (1, -1):
        k.box(g, (s * 3.4 - 1, -0.4, -3.6), (2, 3, 4), mat=BLACK)              # a socket, and one spark far down in it
        k.box(g, (s * 3.9 - 0.5, 0.4, -2.8), (1, 1, 2), mat=GLOW)
        k.box(g, (s * 4 - 1, 2, -4.6), (2, 2, 6), mat=rock, rot=(0, 0, -s * 22), pivot=(s * 4, 2, 0))
        k.box(g, (s * 3.8 - 0.5, -2.6, 0.4), (1, 3, 3), mat=hide(A, 1.6))
    k.box(g, (-0.5, -3, -21), (1, 1, 7), mat=fixed(GUM, 0.6), rot=(-8, 0, 0), pivot=(0, -2, -14))   # the tongue
    k.finish(glow=True)


def arm_apex_scree():
    s = arm("arm_apex_scree", hide(A, 0.4, grain), (5, 7, 5), (4, 8, 5))
    rock = hide(B, 0, grain)
    s.box("ik_upper_plus", (-3.5, -4, -3), (7, 6, 7), mat=rock)
    s.box("ik_lower_plus", (-3, s.elbow - 4, -3.4), (6, 5, 3), mat=rock)
    w = s.wrist
    s.box("hand", (-3, w - 3, -2.5), (6, 4, 5))
    for x, l in ((-3, 6), (-0.8, 10), (1.6, 7)):
        s.box("hand", (x, w - 2 - l, -2), (2, l, 2), mat=fixed(ROCK, 2.6), rot=(-20, 0, 0), pivot=(x, w - 2, 0))
    arm_done(s, 0.9)


def leg_apex_scree():
    s = leg("leg_apex_scree", hide(A, 0.4, grain), (6, 7, 7), (4, 6, 5))
    s.box("ik_upper", (-4, -5, -4), (8, 6, 8), mat=hide(B, 0, grain))
    s.box("ik_foot", (-2.5, 0, -3), (5, 3, 6))
    for x in (-2.4, -0.5, 1.4):
        s.box("ik_foot", (x, 0, -5), (1, 2, 3), mat=fixed(ROCK, 2.6))
    leg_done(s, 0.7)


# ================================================================================================ ocean
# Fathomcloak. A ray wide enough to put a ship in shade. Black above, and underneath a night sky of lights that it uses to
# draw things up from below. Its eyes sit out on the ends of two rolled horns, so it sees straight up and straight down.

def cloak(w, l, seed, lights):
    """One panel of a wing, root on the left. The back edge is torn and the front is stiff."""
    rows = []
    for r in range(l):
        row = ""
        for x in range(w):
            if r > l - 2 - int(3 * hash2(x // 2, 5, seed)):
                row += "."
            elif lights and hash2(x, r, seed + 2) < 0.07:
                row += "o"
            else:
                row += "k" if r < 2 else ("a" if (x + r // 3) % 6 == 0 else "b")
        rows.append(row)
    return rows


def kit_apex_ray():
    def m(c):
        if c.n[1] < -0.5 or c.tag == "belly":
            if hash2(int(c.x + 60), int(c.z + 60), 3) < 0.07:
                return GLOW(c)
            return (c.tone, A)
        band = c.tag == "skin" and c.n[1] > 0.5 and abs(abs(c.x) - (c.z % 14) * 0.6 - 2) < 1
        return (c.tone - (1.6 if band else 0) + grain(c, 3, 0.12, 5, 0.6), A if band else B)
    k = Kit("apex_ray", m)
    g = k.group("tail3", (0, 7, 44))
    k.box(g, (-0.5, -0.5, -6), (1, 1, 14))
    k.box(g, (-1.5, -1, 7), (3, 2, 5), mat=GLOW)
    k.box(g, (-0.5, -0.5, 12), (1, 1, 5), mat=BLACK)
    g = k.group("tail2", (0, 7, 32))
    k.box(g, (-1, -1, -6), (2, 2, 13))
    for z in (-3, 1, 5):
        k.box(g, (-0.5, 1, z), (1, 2, 1), mat=BLACK, rot=(-34, 0, 0), pivot=(0, 1, z))
    g = k.group("tail1", (0, 7, 20))
    k.box(g, (-2, -1.5, -6), (4, 3, 13))
    k.box(g, (-0.5, 1, -4), (1, 6, 5), rot=(-34, 0, 0), pivot=(0, 1, -4))
    g = k.group("hips", (0, 7, 7))
    k.box(g, (-7, -2, -8), (14, 5, 12))
    k.box(g, (-4, -1.5, 3), (8, 4, 6))
    k.box(g, (-4, 3, -8), (8, 2, 13))
    for s in (1, -1):
        k.box(g, (s * 5 - 1.5, -1, 5), (3, 1, 7), rot=(0, s * 24, 0), pivot=(s * 5, 0, 5))
    g = k.group("chest", (0, 7, -5))
    k.box(g, (-9, -3, -8), (18, 7, 14))
    k.box(g, (-6, 4, -7), (12, 2, 13))
    for i in range(4):
        mirror(k, g, (3, -3.4, -5 + i * 2.5), (5, 1, 1), mat=BLACK, rot=(0, 14, 0), pivot=(3, -3, -5 + i * 2.5))   # gills
    for s in (1, -1):                                                   # each wing is four panels, thinning and curling up to the tip
        par, x = g, 8
        for i, (w, l, z, th, up, back) in enumerate(((9, 21, -8, 4, 10, 4), (9, 18, -6.5, 3, 12, 8), (8, 13, -4.5, 2, 16, 10), (7, 8, -2.5, 1, 22, 14))):
            b = k.bone(f"wing_{'r' if s > 0 else 'l'}{i}", par, pivot=(s * x, 1, 0), rot=(0, -s * back, s * up))
            k.box(b, (s * (x + w / 2) - w / 2 - 0.5, 1 - th / 2, z), (w + 1, th, l))
            k.box(b, (s * (x + w / 2) - w / 2, 1 - th / 2 - 0.2, z - 1), (w, max(1, th - 1), 2), mat=hide(B, 1.4))
            k.plane(b, (s * (x + w / 2) - w / 2, 1, z + l - 1), (w, 0, 7), cloak(w, 7, i + 9 * s, True), {"k": (1, B), "a": (1, B), "b": (2, B), "o": ("lit", (0x38, 0x38, 0x38), 235)}, rot=(8, 0, 0), pivot=(s * x, 1, z + l - 1))
            par, x = b, x + w
    g = k.group("neck", (0, 7, -14))
    k.box(g, (-8, -2.5, -3), (16, 6, 6))
    g = k.group("head", (0, 7, -19))
    k.box(g, (-7, -1.5, -3), (14, 5, 7))
    k.box(g, (-6, -2.4, -4), (12, 1, 7), "belly")
    k.box(g, (-5.5, -1.4, -4.2), (11, 3, 2), mat=BLACK)                      # a letterbox of a mouth
    for x in range(-5, 6, 2):
        k.box(g, (x - 0.5, -1.4, -4.6), (1, 1, 1), "tooth")
    for s in (1, -1):
        n = "r" if s > 0 else "l"
        a, e = chain(k, g, f"horn{n}", (s * 7.5, 1, -1), ((7, 4, 5, -4, -s * 16), (7, 3, 5, 6, s * 16), (5, 2, 4, 10, s * 20)), links(lambda i: m))
        k.box(a, (e[0] - 1, e[1] - 1, e[2] - 1), (2, 2, 2), mat=BLACK)
        k.box(f"horn{n}0", (s * 7.5 + s * 2.4 - 1.5, -0.8, -5), (3, 4, 4), mat=GLOW)
        k.box(f"horn{n}0", (s * 7.5 + s * 3.4 - 1, -1, -3.6), (2, 5, 1), mat=BLACK)
        k.box(f"horn{n}0", (s * 7.5 + s * 2 - 2, 3, -5.6), (4, 1, 6), rot=(0, 0, -s * 10), pivot=(s * 8, 3, -3))
    k.finish(glow=True)


# ================================================================================================ deep caves
# Hollow Choir. A bat too big to fly in the caves it was born in, so it crawls along the roof on its folded wings. It has
# no eyes at all, only smooth skin where they should be. Its whole face is an ear, and the crystals on its back ring.

VEIN = {"m": (1.4, A), "n": (2.4, A), "v": (3.6, B), "e": (3, B)}


def membrane(w, h, seed):
    rows = []
    for r in range(h):
        edge = w * (1 - 0.35 * math.sin(math.pi * ((r / h * 3) % 1)))
        rows.append("".join("." if x > edge or (r > h - 3 and hash2(x, r, seed) < 0.5) else ("v" if (x * 2 + r) % 11 == 0 else ("e" if x > edge - 1 else ("n" if hash2(x // 2, r // 2, seed) < 0.3 else "m"))) for x in range(w)))
    return rows


def kit_apex_choir():
    def m(c):
        if c.tag == "belly":
            return (c.tone, A)
        return (c.tone + (1.0 if (int(math.floor(c.y * 1.0 + 80)) + int(3 * hash2(int(c.x + c.z + 80) // 2, 1))) % 4 == 0 else 0), B)
    skin = hide(A, 0.2, grain)
    k = Kit("apex_choir", m)
    glass = lit((0x38, 0x38, 0x38), 200)
    dim = lit((0x24, 0x24, 0x24), 120)

    def crystal(g, x, y, z, h, w, rx, rz, i):
        b = k.bone(f"glass{i}", g, pivot=(x, y, z), rot=(rx, 0, rz))
        k.box(b, (x - w / 2, y - 1, z - w / 2), (w, h, w), mat=lambda c: (glass if c.n[0] > 0.5 or c.n[1] > 0.5 or c.fy < 2 else dim)(c))
        k.box(b, (x - w / 2 + 0.5, y + h - 1, z - w / 2 + 0.5), (w - 1, 2, w - 1), mat=glass)
    g = k.group("tail3", (0, 12, 22))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 5), mat=skin)
    g = k.group("tail2", (0, 12, 18))
    k.box(g, (-1, -1, -2), (2, 2, 5), mat=skin)
    g = k.group("tail1", (0, 13, 14))
    k.box(g, (-2, -2, -3), (4, 4, 5))
    g = k.group("hips", (0, 14, 6))
    k.box(g, (-5, -5, -6), (10, 10, 13))
    crystal(g, 1.5, 5, 0, 7, 3, -28, -14, 0)
    crystal(g, -2.5, 5, 3, 5, 2, -40, 16, 1)
    g = k.group("chest", (0, 18, -6))
    k.box(g, (-8, -8, -7), (16, 15, 14))
    k.box(g, (-6, 7, -6), (12, 3, 11))
    k.box(g, (-5, -7, -8), (10, 12, 2), "belly")
    curtain(k, g, (-6, 4, -8.2), 12, 14, 5, legend=HAIRY, cut=0.2)
    for i, a in enumerate(((0, 9, 1, 15, 4, -20, 4), (-5, 8, 2, 11, 3, -24, 28), (5, 8, 0, 12, 3, -14, -30), (2.5, 9, 6, 9, 3, -46, -12), (-3, 9, 6, 8, 2, -50, 16), (-7, 5, -1, 7, 2, -8, 56), (7, 5, 3, 8, 2, -20, -58))):
        crystal(g, *a, i + 2)
    k.p.bone("at_arm", parent="chest", pivot=(8, 16, -7))
    g = k.group("neck", (0, 19, -14))
    k.box(g, (-5, -5, -3), (10, 10, 7))
    for s in (1, -1):
        curtain(k, g, (s * 5.3, 4, -4), 9, 12, 8 + s, True, legend=HAIRY, cut=0.2)
    g = k.group("head", (0, 19, -19))
    k.box(g, (-4, -3, -3), (8, 8, 7))
    k.box(g, (-3.5, 0.6, -4.4), (7, 4, 2), mat=skin)                          # where eyes would be: smooth, pale, nothing
    k.box(g, (-3, -3.4, -6), (6, 4, 4), mat=skin)
    leaf = k.bone("leaf", g, pivot=(0, 0, -6), rot=(14, 0, 0))                # the nose leaf, a listening horn
    k.box(leaf, (-1, 0, -7), (2, 9, 1), mat=skin)
    k.box(leaf, (-2.5, 1, -6.8), (5, 5, 1), mat=hide(A, 1.6))
    k.box(leaf, (-0.5, 1, -7.4), (1, 6, 1), mat=GLOW)
    for s in (1, -1):
        k.box(leaf, (s * 2.6 - 1, -1, -7), (2, 4, 1), mat=skin, rot=(0, 0, -s * 24), pivot=(s * 2, 0, -6))
        e = k.bone(f"ear_{'r' if s > 0 else 'l'}", g, pivot=(s * 3, 3, 0), rot=(6, -s * 24, -s * 26))
        k.box(e, (s * 4 - 3.5, 3, 0), (7, 15, 1), mat=lambda c: (c.tone + 0.6, B) if c.n[2] > -0.5 or c.fx in (0, c.fw - 1) else (c.tone + (1.4 if c.fy % 3 == 0 else 0), A))
        k.box(e, (s * 4 - 2.5, 18, 0), (5, 3, 1))
        k.box(e, (s * 4 - 1.5, 21, 0), (3, 3, 1))
        k.box(e, (s * 4 - 0.5, 4, -0.8), (1, 9, 1), mat=GLOW)
        k.box(g, (s * 2.2 - 0.5, -7, -5.6), (1, 4, 1), "tooth")
        k.box(g, (s * 1 - 0.5, -5, -6), (1, 2, 1), "tooth")
    jaw = k.bone("jaw", g, pivot=(0, -3, 1), rot=(-30, 0, 0))
    k.box(jaw, (-3, -5, -6), (6, 2, 8), mat=over(hide(A, 0.4), lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else None))
    mirror(k, jaw, (1.6, -3.4, -6), (1, 3, 1), "tooth")
    k.finish(glow=True)


HAIRY = {"b": (1, B), "s": (2, B), "k": (3, B), "a": (0.4, B)}


def arm_apex_shroud():
    """A folded wing used as a front leg: it walks on the wrist, with the long fingers and their skin swept up behind."""
    s = arm("arm_apex_shroud", hide(B, 0, grain), (5, 11, 5), (4, 15, 4))
    s.box("ik_upper_plus", (-3.5, -5, -3.5), (7, 7, 7))
    s.plane("ik_upper_plus", (0, -11, 1), (0, 12, 12), membrane(12, 12, 2), VEIN)
    e, w = s.elbow, s.wrist
    s.plane("ik_lower_plus", (0, w, 1), (0, 15, 16), membrane(16, 15, 3), VEIN)
    for i, (rx, l) in enumerate(((-128, 26), (-146, 22), (-110, 20))):
        s.box("ik_lower_plus", (-0.5 + (i - 1) * 0.7, w - l, 0), (1, l, 1), mat=hide(A, 1.6), rot=(rx, 0, 0), pivot=(0, w, 0))
    s.box("hand", (-2, w - 4, -2), (4, 5, 4), mat=hide(A, 0.4))
    for x in (-2, 0.4):
        s.box("hand", (x, w - 5, -5), (2, 2, 4), mat=BLACK, rot=(-16, 0, 0), pivot=(x, w - 4, -2))
    arm_done(s, 1.2)


def leg_apex_hook():
    s = leg("leg_apex_hook", hide(B, 0, grain), (4, 8, 5), (2, 9, 3))
    s.box("ik_upper", (-2.5, -4, -3), (5, 5, 6))
    s.box("ik_foot", (-1.5, 0, -2), (3, 2, 4), mat=hide(A, 0.4))
    for x in (-1.5, 0.5):
        s.box("ik_foot", (x, 0, -5), (1, 2, 4), mat=BLACK)
    leg_done(s, 1.0)


ALL = [kit_apex_dune, leg_apex_dune, kit_apex_mire, leg_apex_toad, kit_apex_mantis, leg_apex_reed, arm_apex_snatch, kit_apex_hart, leg_apex_hart,
       kit_apex_sun, leg_apex_lion, kit_apex_wreck, leg_apex_crab, kit_apex_scree, arm_apex_scree, leg_apex_scree, kit_apex_ray, kit_apex_choir,
       arm_apex_shroud, leg_apex_hook]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
