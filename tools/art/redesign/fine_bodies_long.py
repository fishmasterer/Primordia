"""More of the finer creature parts (see fine.py, which writes them): the crawler, runner, swimmer, strider and moa bodies."""
from fine import *  # noqa: F401,F403
from fine_bodies_big import plate, spike, spines, caped
from fine_crests import web, moon, WEB


def wing(k, q, x, y, z, w, h, turn=4):
    """A folded wing: three rows of feathers swept back along the side."""
    rows = quills(w, h, [(i * 2.2, h - 1.5 - i * 0.5, -16 - i * 7, w * (0.86 - i * 0.07), 3, -10) for i in range(5)][::-1], tip="e", core="b", rib="m", at=0.62)
    for s in (1, -1):
        k.plane(q, (s * x, y, z), (0, h, w), rows, FR, rot=(0, s * turn, s * 5), pivot=(s * x, y + h, z)); k.box(q, (s * x - (1.5 if s > 0 else 0.5), y + h - 5, z - 1), (2, 5, 6), rot=(0, s * turn, s * 5), pivot=(s * x, y + h, z))


def fan(k, b, y, z, L, wd, n, spread, rx, tip="e"):
    """A tail of plumes on crossed planes, opened to the sides."""
    for i in range(n):
        a = (i - (n - 1) / 2) * spread; f = k.bone(f"plume{i}", b, pivot=(0, y, z), rot=(rx, a * 0.55, a))
        k.plane(f, (0, y - wd / 2, z), (0, wd, L), quills(L, wd, [(0, wd / 2 - 0.5, 7, L - 1.5, 4, -12), (0, wd / 2 - 1, -7, L - 3, 3, -8)], tip=tip, at=0.6), FR)


def flat_eyes(k, g, ex, ey, ez, t, tall=5):
    """Eyes that stand up off a flat skull."""
    q = k.bone("sockets", g)
    for s in (1, -1): k.box(q, (s * ex - 3, ey - 2.4, ez + 0.05), (6, tall, 5), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * ex - 3, ey + tall - 3, ez - 1), (6, 1, 5), rot=(8, -s * t, 0), pivot=(s * ex, ey, ez))
    eyes_at(k, ex, ey, ez, t); return q


def kit_home_crawler():
    """A sailback: long and slung low between its elbows, a deep hunter's skull, a heavy tail, and a tall sail on bone rays that
    climbs from the nape and falls away over the hips."""
    k = Kit("home_crawler", hide("bars", "scales", 0.26, 51))
    t = tails(k, ((8, 7, 8), (6, 5, 8), (4, 4, 8)), 7, 19); k.box(k.bone("t0x", t[0]), (-3, -2, -4), (6, 6, 5)); spines(k, k.bone("t1x", t[0]), 0, 3, -4, 9, 4, 3, 4)
    g = k.group("hips", (0, 7, 9.5))
    k.box(g, (-5, -4.4, -9), (10, 9, 10)); k.box(g, (-4.5, -4, 0), (9, 8, 9)); q = k.bone("hipx", g)
    mirror(k, q, (3.6, -4, -2), (3, 7, 9), rot=(0, 0, 14), pivot=(5, 0, 0)); k.box(q, (-2.5, 3.4, -9), (5, 3, 16), rot=(-5, 0, 0), pivot=(0, 5, -9))
    k.plane(q, (0, 5, -9.5), (0, 13, 19), web(19, 13, moon, 0.5, 1), WEB)
    g = k.group("chest", (0, 7, -8.5))
    k.box(g, (-6, -5, -9), (12, 10, 11)); k.box(g, (-5.5, -4.8, 1), (11, 9.4, 8)); q = k.bone("chestx", g)
    mirror(k, q, (4.4, -5, -7), (4, 9, 9), rot=(0, 0, 14), pivot=(6, 0, 0)); k.box(q, (-3, 4, -9), (6, 3, 17), rot=(4, 0, 0), pivot=(0, 5, 0)); k.box(q, (-4, -6, -8), (8, 3, 13), "belly")
    k.plane(q, (0, 5.4, -9.5), (0, 13, 19), web(19, 13, moon, 0, 0.5), WEB)
    g = k.group("neck", (0, 7.5, -21)); k.box(g, (-4, -4, -6), (8, 8, 12)); q = k.bone("neckx", g); k.box(q, (-5, -4.6, 0), (10, 9, 6)); k.box(q, (-3, -5, -5), (6, 3, 10), "belly"); spines(k, q, 0, 3.6, -6, 13, 4, 5, 3.6)
    skull(k, (0, 8, -27), "hunter"); k.finish(glow=True); grain("kit_home_crawler")


def kit_home_runner():
    """A terror bird: a body like an egg tipped forward, folded wings, a thick feathered S of a neck, a hard brow and a crest of
    plumes that streams back from it."""
    k = Kit("home_runner", caped(hide("saddle", "fur", 0.24, 52), 0.34, ("hips", "chest", "neck", "tail1", "tail2", "head")))
    t = tails(k, ((5, 5, 5), (4, 3, 5), (2, 2, 5)), 11, 9); fan(k, t[0], 0.5, 0, 17, 9, 5, 26, -8)
    g = k.group("hips", (0, 11, 4.5))
    k.box(g, (-5, -6, -4.5), (10, 12, 9)); k.box(g, (-4, -5, 3), (8, 10, 4)); q = k.bone("hipx", g); k.box(q, (-3.5, 4.4, -4.5), (7, 3, 10), rot=(9, 0, 0), pivot=(0, 6, -4)); mirror(k, q, (3.6, -6, -3), (3, 10, 8), rot=(0, 0, 8), pivot=(5, 0, 0))
    wing(k, q, 7, -5, -7, 18, 11); mane(k, q, (-4, -4, -1), 8, 6, 520)
    g = k.group("chest", (0, 13, -4.5))
    k.box(g, (-6, -7, -5), (12, 13, 10)); q = k.bone("chestx", g); k.box(q, (-4.5, -7.6, -7), (9, 12, 5), "belly", rot=(-10, 0, 0), pivot=(0, 0, -5)); k.box(q, (-4, 4.6, -4), (8, 4, 9), rot=(10, 0, 0), pivot=(0, 6, 0)); mirror(k, q, (4.6, -5, -4), (3, 10, 9), rot=(0, 0, 8), pivot=(6, 0, 0))
    mane(k, q, (-4.5, -4, -7.2), 9, 8, 521, rot=(-10, 0, 0), pivot=(0, 0, -5))
    g = k.group("neck", (0, 21, -7.5)); k.box(g, (-3, -6, -3), (6, 12, 6)); q = k.bone("neckx", g); k.box(q, (-4, -7, -3.6), (8, 6, 8)); k.box(q, (-2, -5, -3.8), (4, 11, 2), "belly")
    for i in range(3): mane(k, q, (-3.5, 5 - i * 4, 3.4 + i * 0.4), 7, 7, 522 + i, rot=(12, 0, 0), pivot=(0, 5 - i * 4, 3))
    for s in (1, -1): mane(k, q, (s * 3.4, 0, -3), 7, 9, 526 + s, True, rot=(0, 0, s * 12), pivot=(s * 3.4, 0, 0))
    g, q = skull(k, (0, 25.5, -10.5), "hunter")
    for x, l in ((0, 0), (1.4, 16), (-1.4, -16)): sheet(k, q, x, 3, -3, 18, 13, [(0, 1, 46, 13, 3.4, -46), (2, 0, 32, 14, 3.4, -40), (3, 0, 16, 11, 3, -30)], lean=-l, tip="d")
    k.finish(glow=True); grain("kit_home_runner")


def kit_home_swimmer():
    """A river hunter from the time fish first walked: one smooth line from a flat broad skull to a leaf of a tail, a fin that
    runs the whole back, and ribbed gill covers behind the jaw."""
    k = Kit("home_swimmer", hide("bars", "smooth", 0.24, 53)); ray = lambda w, h, f: ["".join("." if h - 1 - y > f((x + 0.5) / w) * h else "h" if h - 1 - y > f((x + 0.5) / w) * h - 1.2 else "e" if x % 3 == 0 else "d" if y < h * 0.6 else "b" for x in range(w)) for y in range(h)]
    t = tails(k, ((7, 7, 8), (5, 6, 8), (3, 5, 7)), 6.5, 18); q = k.bone("t0x", t[0]); k.plane(q, (0, 3, -4), (0, 5, 8), ray(8, 5, lambda u: 0.6 + 0.3 * u), FR)
    q = k.bone("t1x", t[1]); k.plane(q, (0, 2.6, -4), (0, 6, 8), ray(8, 6, lambda u: 0.6 + 0.4 * u), FR); k.plane(q, (0, -7.6, -4), (0, 5, 8), ray(8, 5, lambda u: 0.2 + 0.7 * u)[::-1], FR)
    q = k.bone("t2x", t[2]); k.plane(q, (0, 2, -3.5), (0, 8, 13), ray(13, 8, lambda u: 0.75 + 0.6 * u - 1.3 * u ** 3), FR); k.plane(q, (0, -9.4, -3.5), (0, 8, 13), ray(13, 8, lambda u: 0.6 + 0.7 * u - 1.3 * u ** 3)[::-1], FR); k.plane(q, (0, -2, 3), (0, 4, 8), ["bbbeddh.", "bbbbeddh", "bbbbeddh", "bbbeddh."], FR)
    g = k.group("hips", (0, 6.5, 9)); k.box(g, (-4.5, -4.4, -8.5), (9, 9, 10)); k.box(g, (-4, -4, 0.5), (8, 8.4, 8)); q = k.bone("hipx", g)
    k.box(q, (-2.5, 3, -8.5), (5, 3, 17)); mirror(k, q, (3, -3.6, -2), (3, 6, 8), rot=(0, 0, 14), pivot=(4, 0, 0)); k.plane(q, (0, 5.6, -8.5), (0, 6, 17), ray(17, 6, lambda u: 0.75 + 0.2 * math.sin(u * 9)), FR)
    g = k.group("chest", (0, 6.5, -7.5)); k.box(g, (-6, -5, -8.5), (12, 10, 10)); k.box(g, (-5, -4.8, 1), (10, 9.4, 7.5)); q = k.bone("chestx", g)
    k.box(q, (-3, 3.8, -8), (6, 3, 16)); mirror(k, q, (4.4, -4.4, -7), (3, 8, 9), rot=(0, 0, 14), pivot=(6, 0, 0)); k.box(q, (-4, -6, -8), (8, 3, 12), "belly"); k.plane(q, (0, 6.4, -6), (0, 6, 15), ray(15, 6, lambda u: 0.35 + 0.55 * u), FR)
    g = k.group("neck", (0, 6.5, -18)); k.box(g, (-5.5, -4.4, -4), (11, 9, 8)); q = k.bone("neckx", g)
    for s in (1, -1):
        for i in range(3): k.box(q, (s * 5.4 - 1, -4 + i * 0.3, -3 + i * 2.4), (2, 8 - i, 3), "mark" if i % 2 else "skin", rot=(0, s * 16, s * 4), pivot=(s * 5.4, 0, -3 + i * 2.4))
    g = k.group("head", (0, 6.4, -24)); k.box(g, (-5.5, -4, -1.5), (11, 7, 7)); k.box(g, (-4.5, -3.8, -5), (9, 6, 5)); q = k.bone("brow", g); k.box(q, (-3, 1.4, -5.6), (6, 2, 10), rot=(-7, 0, 0), pivot=(0, 2, -5))
    for s in (1, -1): k.box(q, (s * 5 - 1.5, -4, -1), (3, 6, 6), rot=(0, 0, s * 6), pivot=(s * 5, 0, 0))
    k.eye((0, -3.2, -5), name="at_mouth"); flat_eyes(k, g, 3.8, 2.6, -2, 52); k.finish(glow=True); grain("kit_home_swimmer")


def kit_home_strider():
    """A fleet browser: a light deep-chested body tucked up behind, a long neck that rises from the withers under a standing
    mane, a fine head and tall ears, and a plume of a tail."""
    k = Kit("home_strider", hide("spots", "fur", 0.26, 54))
    t = tails(k, ((4, 4, 5), (3, 3, 5), (2, 2, 4)), 12, 10); q = k.bone("tuft", t[1])
    for a in (0, 90): k.plane(q, (0, -5, 0), (0, 10, 14), quills(14, 10, [(0, 5, 14, 12, 4, -30), (0, 5, -4, 13, 4, -20), (0, 5, -20, 10, 3, -10)], tip="w", at=0.45), FR, rot=(0, 0, a) if a else None, pivot=(0, 0, 0) if a else None)
    g = k.group("hips", (0, 12, 5.5)); k.box(g, (-4, -2.6, -5), (8, 7, 6)); k.box(g, (-4.5, -4.6, 0), (9, 10, 5.5)); q = k.bone("hipx", g); k.box(q, (-3, 3.6, -5), (6, 3, 9), rot=(-7, 0, 0), pivot=(0, 5, -4)); mirror(k, q, (3, -5.6, -2), (3, 10, 8), rot=(-10, 0, 7), pivot=(4, 0, 2))
    g = k.group("chest", (0, 13, -5.5)); k.box(g, (-5, -7, -5.5), (10, 13, 8)); k.box(g, (-4.5, -5, 2), (9, 10, 4)); q = k.bone("chestx", g); k.box(q, (-3, 4.6, -4), (6, 4, 8), rot=(10, 0, 0), pivot=(0, 6, 0)); k.box(q, (-3, -7.6, -7), (6, 9, 4), "belly", rot=(-10, 0, 0), pivot=(0, -3, -5)); mirror(k, q, (3.6, -6, -5), (3, 13, 8), rot=(8, 0, 9), pivot=(5, 4, -2))
    g = k.group("neck", (0, 21, -10.5)); k.box(g, (-2.5, -3.6, -7), (5, 7, 14)); q = k.bone("neckx", g); k.box(q, (-3, -4.4, -1), (6, 9, 5)); k.box(q, (-3.6, -5.4, 2.4), (7, 11, 6), rot=(-8, 0, 0), pivot=(0, 0, 4)); k.box(q, (-1.5, -4.2, -7), (3, 2, 8), "belly"); sheet(k, q, 0, 2.6, -8, 18, 7, [(i * 2.4, 0, 60, 6.4 - 0.1 * i, 3.4, -24) for i in range(6)], tip="d", at=0.55)
    g, q = skull(k, (0, 27, -15), "grazer"); ear(k, q, (2.8, 3.6, 2.4), 3, 9, 20); sheet(k, q, 0, 4, -3, 10, 7, [(0, 0, 60, 6, 3, -40), (2, 0, 50, 7, 3, -40), (4, 0, 40, 6, 3, -40)], tip="d"); k.finish(glow=True); grain("kit_home_strider")


def kit_home_moa():
    """A plume strider: a great round heap of feathers on the move, wings folded under it, a fountain of tail plumes, and a long
    bare neck out of a ruff to a small tufted head."""
    k = Kit("home_moa", caped(hide("saddle", "fur", 0.22, 55), 0.3))
    t = tails(k, ((5, 5, 5), (3, 3, 5), (2, 2, 4)), 12, 10); fan(k, t[0], 1, -1, 20, 9, 5, 34, -26, "w")
    g = k.group("hips", (0, 12, 5.5)); k.box(g, (-6, -6, -5.5), (12, 12, 10)); k.box(g, (-5, -5, 3), (10, 10, 4)); q = k.bone("hipx", g); k.box(q, (-4, 4.6, -5), (8, 4, 11), rot=(5, 0, 0), pivot=(0, 6, 0)); wing(k, q, 7.4, -6, -8, 19, 12)
    for s in (1, -1): mane(k, q, (s * 6, -2, -5), 11, 8, 552 + s, True, rot=(0, 0, s * 4), pivot=(s * 6, -2, 0))
    mane(k, q, (-5, 0, 7.4), 10, 10, 555, rot=(-8, 0, 0), pivot=(0, 0, 7))
    g = k.group("chest", (0, 13, -5.5)); k.box(g, (-6, -7, -5), (12, 13, 10)); q = k.bone("chestx", g); k.box(q, (-4.5, -7, -7), (9, 11, 5), rot=(-8, 0, 0), pivot=(0, 0, -5)); k.box(q, (-4, 4.4, -5), (8, 4, 10), rot=(8, 0, 0), pivot=(0, 6, 0)); mirror(k, q, (4.4, -5, -5), (3, 10, 10), rot=(0, 0, 9), pivot=(6, 0, 0))
    mane(k, q, (-5, -3, -7.2), 10, 9, 556, rot=(-8, 0, 0), pivot=(0, 0, -5))
    for s in (1, -1): mane(k, q, (s * 7, -1, -5), 11, 9, 557 + s, True, rot=(0, 0, s * 8), pivot=(s * 7, -1, 0))
    g = k.group("neck", (0, 21, -10.5)); k.box(g, (-2, -3, -7), (4, 6, 14), "belly"); q = k.bone("neckx", g); k.box(q, (-2.5, -3.4, 0), (5, 7, 6), "belly"); k.box(q, (-4, -4.6, 4), (8, 9, 5))
    for i in range(4): mane(k, k.bone(f"ruff{i}", q, pivot=(0, 0, 4), rot=(0, 0, i * 90)), (-4, 0.6, 3.4), 8, 5, 560 + i, rot=(-24, 0, 0), pivot=(0, 0.6, 3.4))
    g = k.group("head", (0, 27, -15)); k.box(g, (-3.5, -3.5, -3), (7, 7, 7)); k.box(g, (-3, -3, -4.4), (6, 5, 3)); q = k.bone("brow", g); ex, ey, ez, tt = 3.5, 0.6, -1.4, 66
    for s in (1, -1): k.box(q, (s * ex - 3, ey - 2, ez - 0.1), (6, 4, 1), mat=lambda c: ramp(DARK, 4), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * ex - 3, ey + 1.7, ez - 1), (6, 1, 3), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez))
    k.eye((0, -2.8, -4), name="at_mouth"); eyes_at(k, ex, ey, ez, tt)
    for x, l in ((0, 0), (1, 24), (-1, -24)): sheet(k, q, x, 3, -2, 12, 9, [(0, 0, 70, 8, 2.6, -60), (2, 0, 54, 9, 2.6, -60), (3.4, 0, 36, 7, 2.6, -50)], lean=-l, tip="w")
    k.finish(glow=True); grain("kit_home_moa")


ALL = [kit_home_crawler, kit_home_runner, kit_home_swimmer, kit_home_strider, kit_home_moa]
