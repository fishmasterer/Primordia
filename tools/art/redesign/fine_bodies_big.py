"""More of the finer creature parts (see fine.py, which writes them): the grazer, tank, longneck, brute and woolly bodies."""
from fine import *  # noqa: F401,F403


def plate(k=0):
    """Bony plate: a worn pale rim, a dark seam behind it, a pitted middle."""
    def m(c):
        if abs(c.n[1]) > 0.5: along, n = c.fy, c.fh
        else: along, n = c.fh - 1 - c.fy, c.fh
        if along == n - 1: return (c.tone + 0.4, A)
        return (c.tone + k + (0.9 if along == n - 2 else 0.6 if hash2(c.fx // 2, c.fy // 2, n, 41) < 0.22 else 0), D)
    return m


def caped(m, deep=0.3, where=("hips", "chest", "neck", "tail1")):
    """The coat with a cape of the creature's second colour over the back, hanging in uneven points down the flank."""
    def q(c):
        if c.tag != "skin" or c.group not in where or c.n[1] < -0.5: return None
        a = fl(c.x) if abs(c.n[2]) > 0.5 else fl(c.z); drop = c.size[1] * (0.5 - deep * (0.6 + 0.8 * hash2(a // 2, 7, 47)))
        if c.n[1] > 0.5 or c.ly > drop: r = m(c); return (r[0] + 0.2 + (0.8 if c.n[1] < 0.5 and c.ly < drop + 1 else 0), D) if r[1] == B else None
    return over(m, q)


def spike(k, bone, name, at, steps, w, mat=None):
    """A horn grown in lengths: steps of (long, turn), each thinner than the last, up from at."""
    b, (x, y, z) = bone, at
    for i, (l, rot) in enumerate(steps):
        v = max(1, w - i); b = k.bone(f"{name}{i}", b, pivot=(x, y, z), rot=rot)
        k.box(b, (x - v / 2, y - 0.5, z - v / 2), (v, l + 1, v), "horn", mat=mat or (lambda i, n: lambda c: ramp(BONE, c.tone * 0.8 + 2 - 2.4 * i / max(1, n - 1) + (0.5 if c.fy % 3 == 0 and i < 2 else 0)))(i, len(steps))); y += l


def spines(k, bone, x, y, z, w, h, n, tall, ang=58, wd=4, lean=0, tip="e"):
    """A row of standing quills along the back from z on, tallest in the middle."""
    step = (w - tall * 0.6) / max(1, n - 1)
    sheet(k, bone, x, y, z, w, h, [(i * step, 0, ang, tall * (0.72 + 0.28 * math.sin(math.pi * (i + 0.5) / n)), wd, -18) for i in range(n)], lean=lean, tip=tip, at=0.6)


def kit_home_grazer():
    """A crested browser: the shoulder high over a deep slung belly, a thick arched neck, a long face under a hollow crest that
    sweeps back past the nape, and a tail as deep as a rudder."""
    k = Kit("home_grazer", hide("saddle", "scales", 0.26, 41))
    t = tails(k, ((5, 10, 7), (4, 8, 7), (3, 5, 7)), 12, 17)
    q = k.bone("t0x", t[0]); k.box(q, (-3.5, -5, -4), (7, 9, 4)); k.box(k.bone("t1x", t[1]), (-2.5, -4.6, -4), (5, 9, 3))
    g = k.group("hips", (0, 12, 8))
    k.box(g, (-6, -6, -8), (12, 13, 9)); k.box(g, (-5, -5, 0), (10, 11, 8)); q = k.bone("hipx", g)
    k.box(q, (-4, 5, -8), (8, 4, 15), rot=(-9, 0, 0), pivot=(0, 7, -8)); mirror(k, q, (4, -7, -3), (4, 12, 10), rot=(-10, 0, 7), pivot=(5, 0, 2)); k.box(q, (-5, -7.4, -7), (10, 3, 9), "belly")
    spines(k, q, 0, 7.4, -9, 20, 6, 6, 6)
    g = k.group("chest", (0, 12, -7.5))
    k.box(g, (-7, -8, -7), (14, 15, 9)); k.box(g, (-6.5, -8.4, 0), (13, 14, 7)); q = k.bone("chestx", g)
    k.box(q, (-4.5, 5, -7), (9, 5, 13), rot=(8, 0, 0), pivot=(0, 8, -2)); k.box(q, (-5, -9.6, -5), (10, 3, 11), "belly"); mirror(k, q, (5, -6, -6), (4, 14, 9), rot=(7, 0, 9), pivot=(6, 4, -3))
    k.box(q, (-4, -7, -8.6), (8, 9, 4), "belly", rot=(-10, 0, 0), pivot=(0, 0, -7)); spines(k, q, 0, 8.6, -8, 18, 7, 6, 7)
    g = k.group("neck", (0, 18, -18))
    k.box(g, (-3.5, -5, -5.5), (7, 10, 11)); q = k.bone("neckx", g)
    k.box(q, (-4.5, -6.4, 0), (9, 13, 6), rot=(-10, 0, 0), pivot=(0, 0, 3)); k.box(q, (-2.5, -6, -5), (5, 3, 8), "belly", rot=(-10, 0, 0), pivot=(0, -4, 0)); spines(k, q, 0, 4.6, -6, 14, 6, 5, 6)
    g, q = skull(k, (0, 21, -24), "grazer"); b = q
    for i, (l, w, h, rx) in enumerate(((7, 5, 6, -44), (7, 4, 5, 6), (6, 3, 5, 12), (4, 2, 4, 14))):                                   # the crest, a tube that bends over the nape
        z = -2 + sum((7, 7, 6, 4)[:i]); b = k.bone(f"crest{i}", b, pivot=(0, 5, z), rot=(rx, 0, 0))
        k.box(b, (-w / 2, 5 - h / 2, z - 0.5), (w, h, l + 1), mat=lambda c, i=i: (c.tone + (0.9 if abs(c.n[0]) > 0.5 and c.fy == c.fh - 1 else 0.7 * (hash2(c.fx, c.fy // 2, i, 42) < 0.2)), D if i else B))
    k.plane(k.bone("web", "crest1"), (0, -1, 4), (0, 5, 12), ["mbbbbbbbbbbm", ".mbbbbbbbbm.", "..mbabbabm..", "...mababm...", ".....mm....."], FR)
    k.finish(glow=True); grain("kit_home_grazer")


def kit_home_tank():
    """An armoured grazer: low and as wide as it is long, lapped bands of plate over sloping sides, a hedge of side spikes that
    are longest at the shoulder, knobs along the back, and a club of bone on a stiff tail."""
    k = Kit("home_tank", hide("plain", "scales", 0.2, 43))
    t = tails(k, ((7, 6, 7), (5, 5, 7), (4, 4, 7)), 8, 17)
    for i, w in enumerate((8, 6)): k.box(k.bone(f"ring{i}", t[i]), (-w / 2, -2, -2.6), (w, 6 - i, 5), mat=plate(0.2))
    q = k.bone("club", t[2]); k.box(q, (-4, -3, 1), (8, 6, 7), mat=lambda c: ramp(BONE, c.tone + 1.4)); k.box(q, (-5, -2, 2), (10, 4, 5), mat=lambda c: ramp(BONE, c.tone + 1.9)); k.box(q, (-2.5, -2, 7), (5, 4, 3), mat=lambda c: ramp(BONE, c.tone + 1))

    def shell(q, z, d, w, top, k_):
        k.box(q, (-w / 2 + 3, top - 2, z), (w - 6, 3, d), mat=plate(k_))
        for s in (1, -1):
            k.box(q, (s * (w / 2 - 4) - 4 + s * 2.6, top - 2.4, z - 0.02 * s), (8, 3, d), mat=plate(k_), rot=(0, 0, -s * 34), pivot=(s * (w / 2 - 3), top, z))
            k.box(q, (s * (w / 2 + 0.6) - 1.5, top - 9.6, z + 0.03), (3, 6, d), mat=plate(k_ + 0.4), rot=(0, 0, s * 8), pivot=(s * w / 2, top - 5, z))
    for name, z0, w, sp in (("hips", 7.5, 24, ((-5, 5), (0, 4), (4.6, 4))), ("chest", -7.5, 25, ((-5.4, 7), (-0.4, 7), (4.6, 6)))):
        g = k.group(name, (0, 10, z0)); k.box(g, (-w / 2 + 2, -8, -8), (w - 4, 11, 16)); k.box(g, (-w / 2 + 4, -9.4, -7), (w - 8, 3, 14), "belly"); q = k.bone(name + "x", g)
        for i, z in enumerate((-8, -2.8, 2.4)): shell(q, z, 6, w - (i if name == "hips" else (2 - i)) * 1.0, 6.4 - (i * 0.5 if name == "hips" else (2 - i) * 0.4), 0.15 * i)
        for i, (z, l) in enumerate(sp):
            for s in (1, -1):
                spike(k, q, f"{name[0]}side{i}{'lr'[s > 0]}", (s * (w / 2 + 0.63), -0.37, z + 0.07), ((l * 0.8, (-14, 0, -s * 98)), (l * 0.55, (-8, 0, s * 12)), (l * 0.45, (-8, 0, s * 10))), 3)
                for x, h in ((3, 2), (7.6, 2)): k.box(q, (s * x - 1, 6.2 - (x > 4) * 0.8, z - 0.6), (2, h, 3), "horn", rot=(24, 0, -s * (x > 4) * 24), pivot=(s * x, 6.4, z))
    g = k.group("neck", (0, 10, -18))
    k.box(g, (-5, -5, -4), (10, 9, 8)); q = k.bone("neckx", g); k.box(q, (-6.5, 0.6, -4.4), (13, 5, 4), mat=plate(0.2)); k.box(q, (-7.5, 0.2, 0), (15, 6, 5), mat=plate(0.1))
    g, q = skull(k, (0, 10, -23), "hunter")
    k.box(q, (-4.5, 3, -2.4), (9, 2, 7), mat=plate(0.2), rot=(-8, 0, 0), pivot=(0, 3, -2))
    for s in (1, -1): spike(k, q, "cheek" + "lr"[s > 0], (s * 4.6, 2.8, 3), ((3, (30, 0, -s * 64)), (3, (10, 0, s * 14))), 3)
    k.finish(glow=True); grain("kit_home_tank")


def kit_home_longneck():
    """A thunder lizard: a barrel slung between tall shoulders, a neck as thick as the chest where it starts and thin at the
    top, a small deep face, a saw of low spines from the nape to the tail, and a whip behind."""
    k = Kit("home_longneck", caped(hide("plain", "scales", 0.22, 44)))
    t = tails(k, ((8, 8, 8), (5, 5, 8), (3, 3, 9)), 13, 18)
    q = k.bone("t0x", t[0]); k.box(q, (-3.5, -4.6, -4.6), (7, 9, 5)); spines(k, q, 0, 3.6, -4, 12, 5, 4, 5)
    spines(k, k.bone("t1x", t[1]), 0, 2, -4, 11, 4, 4, 4)
    q = t[2]; z = 4
    for i, (l, w) in enumerate(((6, 2), (6, 1), (5, 1))): q = k.bone(f"whip{i}", q, pivot=(0, 0, z), rot=(-7, 0, 0)); k.box(q, (-w / 2, -w / 2, z - 0.5), (w, w, l + 0.5)); z += l
    g = k.group("hips", (0, 13.5, 9))
    k.box(g, (-8, -8, -9), (16, 16, 10)); k.box(g, (-7, -7, 0), (14, 14, 8)); q = k.bone("hipx", g)
    k.box(q, (-5, 6, -9), (10, 4, 16), rot=(-8, 0, 0), pivot=(0, 8, -9)); mirror(k, q, (6, -8, -4), (4, 14, 11), rot=(-6, 0, 6), pivot=(8, 0, 2)); k.box(q, (-6, -9.6, -8), (12, 3, 12), "belly"); spines(k, q, 0, 8.6, -9, 20, 6, 7, 6)
    g = k.group("chest", (0, 15, -7.5))
    k.box(g, (-8.5, -9, -8), (17, 17, 10)); k.box(g, (-8, -9.4, 0), (16, 16, 8)); q = k.bone("chestx", g)
    k.box(q, (-5.5, 6.4, -8), (11, 5, 15), rot=(7, 0, 0), pivot=(0, 9, -3)); k.box(q, (-6, -10.8, -6), (12, 3, 13), "belly"); mirror(k, q, (6.4, -8, -7), (4, 17, 10), rot=(6, 0, 8), pivot=(8, 4, -3))
    k.box(q, (-5, -7, -10), (10, 12, 5), rot=(-8, 0, 0), pivot=(0, 0, -8)); spines(k, q, 0, 9.6, -9, 19, 7, 7, 7)
    g = k.group("neck", (0, 30, -18))
    k.box(g, (-3, -4, -14), (6, 7, 28)); q = k.bone("neckx", g)
    k.box(q, (-3.5, -4.6, -3), (7, 9, 9)); k.box(q, (-4.5, -5.8, 3), (9, 11, 7)); k.box(q, (-5.5, -7, 8), (11, 13, 9), rot=(-8, 0, 0), pivot=(0, 0, 12)); k.box(q, (-2, -4.8, -13), (4, 2, 14), "belly")
    spines(k, q, 0, 2.6, -13, 31, 7, 11, 5.6)
    g, q = skull(k, (0, 41, -25), "grazer")
    k.box(q, (-2, 4.4, -2.4), (4, 2, 5), rot=(-8, 0, 0), pivot=(0, 4, 0)); spines(k, q, 0, 4.6, 0, 8, 5, 3, 5)
    k.finish(glow=True); grain("kit_home_longneck")


def kit_home_brute():
    """A horned face: a mountain of a shoulder falling away to small hips, and a skull a third of the animal, with a scalloped
    shield of bone fanned behind it and two long brow horns that curve forward."""
    k = Kit("home_brute", hide("bars", "scales", 0.26, 45))
    t = tails(k, ((7, 7, 6), (5, 5, 5), (3, 3, 5)), 11, 13)
    k.box(k.bone("t0x", t[0]), (-4, -4.4, -4), (8, 8, 4))
    g = k.group("hips", (0, 12, 6))
    k.box(g, (-7, -8, -7), (14, 15, 8)); k.box(g, (-6, -7, 0), (12, 13, 7)); q = k.bone("hipx", g)
    k.box(q, (-4.5, 5, -7), (9, 4, 13), rot=(-12, 0, 0), pivot=(0, 7, -7)); mirror(k, q, (5, -8, -3), (4, 13, 9), rot=(-8, 0, 7), pivot=(7, 0, 2))
    g = k.group("chest", (0, 15, -5.5))
    k.box(g, (-8.5, -9, -6), (17, 18, 12)); q = k.bone("chestx", g)
    k.box(q, (-6, 6.4, -6), (12, 5, 11), rot=(10, 0, 0), pivot=(0, 9, -2)); k.box(q, (-4, 10.4, -4.6), (8, 3, 8), rot=(12, 0, 0), pivot=(0, 9, -2)); k.box(q, (-6, -10.8, -5), (12, 3, 10), "belly"); mirror(k, q, (6.4, -8, -6), (4, 18, 10), rot=(4, 0, 9), pivot=(8, 4, -1))
    k.box(q, (-5, -8, -8), (10, 12, 4), "belly", rot=(-8, 0, 0), pivot=(0, 0, -6))
    g = k.group("neck", (0, 13.5, -13)); k.box(g, (-6, -7, -4), (12, 13, 8)); k.box(k.bone("neckx", g), (-7, -5, -1), (14, 13, 5))
    g, q = skull(k, (0, 12, -18), "hunter")
    f = k.bone("frill", q, pivot=(0, 1, 2.6), rot=(10, 0, 0)); W, H = 25, 19; rows = []                                                      # the shield: quilled out from the skull, scalloped at its edge
    for y in range(H):
        row = ""
        for x in range(W):
            u, v = x - (W - 1) / 2, H - 1 - y + 1; a, d = math.atan2(u, v), math.hypot(u, v * 0.92); R = 13.4 + 1.5 * abs(math.cos(a * 5.2)); ray = abs(math.sin(a * 5.2)) < 0.24
            row += "." if d > R else "w" if d > R - 1.6 else "h" if ray else "a" if 7 < d < 10.6 and abs(u) > 2 else "m" if d > R - 3 else "d"
        rows.append(row)
    k.plane(f, (-W / 2, -1, 3.4), (W, H, 0), rows, {**FR, "a": (2.6, A), "w": ramp(BONE, 1.2), "m": (2.6, D), "d": (1.7, D), "h": (0.8, D)}); k.box(f, (-5.5, -2, 1.6), (11, 9, 2), mat=plate(0)); k.box(f, (-1.5, 4, 1.8), (3, 11, 2), mat=plate(0.4))
    for s in (1, -1):
        k.box(f, (s * 5 - 1, 0, 2), (2, 13, 1), mat=plate(0.4), rot=(0, 0, -s * 34), pivot=(s * 3, 0, 2))
        spike(k, q, "brow" + "lr"[s > 0], (s * 3.2, 4, -2.2), ((4, (-58, 0, -s * 16)), (4, (4, 0, s * 4)), (4, (14, 0, s * 6)), (3, (14, 0, s * 4))), 4)
        k.box(q, (s * 6.4 - 1, -4, 1), (2, 3, 3), "horn", rot=(20, 0, -s * 30), pivot=(s * 6, -2, 2))
    k.finish(glow=True); grain("kit_home_brute")


def kit_home_woolly():
    """A woolly grazer: a hump over the shoulder, a back that slides down from it, long hair hanging from flank and chest in
    two lengths, a high domed crown with a topknot and small round ears."""
    k = Kit("home_woolly", caped(hide("saddle", "fur", 0.3, 46), 0.22))
    t = tails(k, ((5, 5, 6), (4, 4, 5), (3, 3, 5)), 13, 16); q = k.bone("tuft", t[2])
    for a in (0, 90): k.plane(q, (0, -4, 0), (0, 8, 9), quills(9, 8, [(0, 4, 20, 8, 3, -20), (0, 4, 0, 9, 3, 0), (0, 4, -20, 8, 3, 20)], tip="e", at=0.45), FR, rot=(0, 0, a) if a else None, pivot=(0, 0, 0) if a else None)
    sh = lambda q, x, y, z, w, h, seed, lean: [mane(k, q, (s * x, y, z), w, h, seed + s, True, rot=(0, 0, s * lean), pivot=(s * x, y, z)) for s in (1, -1)]
    g = k.group("hips", (0, 12, 8))
    k.box(g, (-6.5, -7, -8), (13, 14, 9)); k.box(g, (-5.5, -6, 0), (11, 12, 7.5)); q = k.bone("hipx", g)
    k.box(q, (-4.5, 5, -8), (9, 4, 14), rot=(-13, 0, 0), pivot=(0, 7, -8)); mirror(k, q, (4.6, -7, -3), (4, 12, 9), rot=(-8, 0, 6), pivot=(6, 0, 2))
    sh(q, 8.4, 0, -8, 15, 11, 70, 10); sh(q, 7, -4, -8, 14, 9, 72, 4); mane(k, q, (-5, 0, 7.8), 10, 11, 74, rot=(-8, 0, 0), pivot=(0, 0, 7.8))
    g = k.group("chest", (0, 13, -7.5))
    k.box(g, (-7.5, -8, -7), (15, 16, 14)); q = k.bone("chestx", g)
    k.box(q, (-5.5, 6, -7), (11, 6, 13), rot=(8, 0, 0), pivot=(0, 8, -3)); k.box(q, (-4, 10.6, -5.6), (8, 4, 9), rot=(10, 0, 0), pivot=(0, 8, -3)); mirror(k, q, (5.4, -7, -6), (4, 16, 10), rot=(4, 0, 9), pivot=(7, 4, -2))
    sh(q, 9.8, 2, -8, 16, 13, 75, 10); sh(q, 8, -4, -7, 14, 11, 77, 3); mane(k, q, (-6, 0, -8.6), 12, 14, 79, rot=(8, 0, 0), pivot=(0, 0, -8.6)); mane(k, q, (-4, -4, -9.4), 8, 13, 80, rot=(6, 0, 0), pivot=(0, -4, -9.4))
    g = k.group("neck", (0, 18, -18))
    k.box(g, (-4.5, -6, -5.5), (9, 12, 11)); q = k.bone("neckx", g); k.box(q, (-5.5, -5, 0), (11, 13, 6)); sh(q, 5.8, 4, -5, 11, 13, 81, 14); mane(k, q, (-3.5, -4, -5), 7, 9, 83)
    g, q = skull(k, (0, 22, -24), "mild")
    k.box(q, (-3.5, 3.4, -2.6), (7, 4, 7), rot=(-10, 0, 0), pivot=(0, 4, 0))
    for x in (-1.5, 0, 1.5): sheet(k, q, x, 7, -3, 11, 6, [(0, 1, 40, 6, 2.4, -40), (3, 0, 34, 6, 2.4, -50)], lean=-x * 14, tip="e")
    ear(k, q, (4.6, 2.4, 2), 4, 5, 78)
    for s in (1, -1): mane(k, q, (s * 5.4, -1, -1), 7, 7, 84 + s, True, rot=(0, 0, s * 12), pivot=(s * 5.4, -1, 0))
    k.finish(glow=True); grain("kit_home_woolly")


ALL = [kit_home_grazer, kit_home_tank, kit_home_longneck, kit_home_brute, kit_home_woolly]
