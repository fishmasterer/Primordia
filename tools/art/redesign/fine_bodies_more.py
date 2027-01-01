"""More of the finer creature parts (see fine.py, which writes them): the eight bodies new in 0.50.0. Two plans came with them,
the stinger (stinger, brushtail and coiltail: a tail carried over the back) and the rearer (mantis and frillneck: the front half
reared up), and the crane, the owl and the gillhead are a third body for the strider, the runner and the swimmer.

Each is one outline no other body has, pushed far enough that no mouth, horn or wing it is dressed in can hide it, and each
has two makes of its loudest feature (altA0, altA1), so two species in one body still differ."""
from fine import *  # noqa: F401,F403
from fine_bodies_big import spike, spines, caped
from fine_bodies_insect import shell, feeler
from fine_bodies_long import wing, fan


def chain(k, bone, name, at, steps, tag=lambda i: "skin", bead=0.0):
    """More tail, grown in lengths on from at toward the back, each turned from the one before: steps of (long, thick, turn).
    A turn below zero curls it up and on over the back, above zero down and under. bead thickens each length's foot into a knuckle."""
    b, (x, y, z) = bone, at
    for i, (l, w, rx) in enumerate(steps):
        b = k.bone(f"{name}{i}", b, pivot=(x, y, z), rot=(rx, 0, 0))
        k.box(b, (x - w / 2, y - w / 2, z - 0.6), (w, w, l + 0.8), tag(i))
        if bead: k.box(b, (x - w / 2 - bead, y - w / 2 - bead, z + 0.2), (w + 2 * bead, w + 2 * bead, 2), "mark")
        z += l
    return b, (x, y, z)


def plume(k, b, at, L, wd, seed, tip="e", n=3):
    """Hair standing off a length of tail on crossed planes, swept toward its end: what makes a rod a brush."""
    x, y, z = at
    items = lambda r: [(0, wd / 2 + (i - (n - 1) / 2) * 1.2, r + (i - (n - 1) / 2) * 34 + (hash2(seed, i) - 0.5) * 16, L * (0.82 + 0.18 * hash2(i, seed)), 5, (hash2(seed, i, 3) - 0.5) * 30) for i in range(n)]
    k.plane(b, (x, y - wd / 2, z), (0, wd, L), quills(L, wd, items(0), tip=tip, at=0.5), FR)
    flat = quills(L, wd, items(0), tip=tip, at=0.5)
    k.plane(b, (x - wd / 2, y, z), (wd, 0, L), ["".join(flat[c][r] for c in range(wd)) for r in range(L)], FR)


def ray_fin(w, h, f):
    """A soft fin on rays: as high along it as f (0 front to 1 back) says, a pale rim, a ray every third pixel."""
    return ["".join("." if h - 1 - y > f((x + 0.5) / w) * h else "h" if h - 1 - y > f((x + 0.5) / w) * h - 1.2 else "e" if x % 3 == 0 else "d" if y < h * 0.6 else "b" for x in range(w)) for y in range(h)]


# ================================================================================================ the stinger plan

def kit_home_stinger():
    """A scorpion: flat and broad under lapped plates that narrow to the rear, a wide shield of a head, and a tail of five beads
    that climbs from the hips and curls forward over the whole back to hang its sting above the shoulders."""
    k = Kit("home_stinger", shell()); ring = lambda i: "mark" if i % 2 else "skin"; t = tails(k, ((5, 4, 5), (5, 4, 5), (4, 4, 5)), 7, 11)
    for i in range(3): k.box(k.bone(f"knuckle{i}", t[i]), (-3.2 + i * 0.2, -2.6, -2.4), (6.4 - i * 0.4, 5.2, 2), "mark")
    b, (x, y, z) = chain(k, t[2], "bead", (0, 0, 2.5), ((5, 4, -38), (5, 4, -38), (5, 3, -34), (4, 3, -26)), ring, 0.6)
    a = k.bone("altA0_sting", b, pivot=(x, y, z), rot=(-30, 0, 0)); k.box(a, (-2.5, y - 2.5, z - 0.4), (5, 5, 4)); k.box(a, (-3, y - 1, z + 0.4), (6, 2, 2.6), "mark"); chain(k, a, "barb", (x, y, z + 3.4), ((3, 2, -34), (3, 1, -30)), lambda i: "horn")
    a = k.bone("altA1_sting", b, pivot=(x, y, z), rot=(-22, 0, 0)); k.box(a, (-3.5, y - 1.5, z - 0.4), (7, 3, 4), "mark")
    for s in (1, -1): c = k.bone("fork" + "lr"[s > 0], a, pivot=(s * 2.4, y, z + 3), rot=(0, s * 14, 0)); chain(k, c, "prong" + "lr"[s > 0], (s * 2.4, y, z + 3), ((3, 2, -28), (3, 1, -32)), lambda i: "horn")
    g = k.group("hips", (0, 6.5, 5.5)); k.box(g, (-5, -3, -5.5), (10, 5, 11), "belly"); q = k.bone("hipx", g)
    for i, (z, w) in enumerate(((-6.4, 15), (-3.2, 14), (0, 12), (3.2, 10))):
        k.box(q, (-w / 2 + 2, 0.8 - i * 0.3, z), (w - 4, 3, 4), "mark" if i % 2 else "skin", rot=(-8, 0, 0), pivot=(0, 2, z + 3))
        for s in (1, -1): k.box(q, (s * (w / 2 - 1.6) - 2.5, 0.5 - i * 0.3, z + 0.03), (5, 3, 4), "mark" if i % 2 else "skin", rot=(-8, 0, -s * 30), pivot=(s * (w / 2 - 2), 2.4 - i * 0.3, z + 3))
    g = k.group("chest", (0, 6.5, -5.5)); k.box(g, (-6, -3.4, -5.5), (12, 6, 11), "belly"); q = k.bone("chestx", g)
    k.box(q, (-6.5, 1.4, -5.8), (13, 3, 11.4)); k.box(q, (-4.5, 3.8, -4.6), (9, 2, 9), "mark"); k.box(q, (-2, 5.2, -3), (4, 1, 6))
    for s in (1, -1): k.box(q, (s * 7.6 - 2.5, 0.2, -5.4), (5, 3, 10.6), rot=(0, 0, -s * 32), pivot=(s * 6.5, 3, 0))
    g = k.group("neck", (0, 6.5, -12.5)); k.box(g, (-6, -3, -1.5), (12, 6, 3), "belly"); k.box(k.bone("neckx", g), (-6.5, 1.6, -1.7), (13, 2, 3.4), "mark")
    g = k.group("head", (0, 6.5, -16.5)); k.box(g, (-6, -3, -2.5), (12, 6, 5.5), "belly"); q = k.bone("brow", g)
    k.box(q, (-7, 0.6, -3.6), (14, 3, 7), rot=(7, 0, 0), pivot=(0, 2, 0)); k.box(q, (-3, 2.8, -1.6), (6, 2, 4), "mark", rot=(7, 0, 0), pivot=(0, 2, 0))
    for s in (1, -1):
        k.box(q, (s * 7.4 - 2, -0.6, -3.2), (4, 3, 6), rot=(7, -s * 18, -s * 26), pivot=(s * 6.4, 2, 0))
        c = k.bone("nip" + "lr"[s > 0], g, pivot=(s * 2, -2, -2.6), rot=(0, s * 12, 0)); k.box(c, (s * 2 - 1, -3.2, -5), (2, 2, 3), "mark"); k.box(c, (s * 2 - 0.5, -3.6, -6.4), (1, 1, 2), "horn")
    k.eye((0, -2.6, -2.8), name="at_mouth"); ex, ey, ez, tt = 2.6, 4.4, -2.2, 34
    for s in (1, -1): k.box(q, (s * ex - 2, ey - 2, ez + 0.05), (4, 4, 3), "mark", rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez))
    eyes_at(k, ex, ey, ez, tt); k.finish(glow=True); grain("kit_home_stinger")


def kit_home_brushtail():
    """A brushtail: all haunch behind and slight in front, a blunt soft face, and a plume of a tail thicker than its body that
    stands up from the rump, rolls forward over the back and shades the head."""
    k = Kit("home_brushtail", hide("saddle", "fur", 0.3, 71)); ring = lambda i: "mark" if i % 2 else "skin"
    t = tails(k, ((5, 5, 5), (6, 6, 5), (7, 7, 5)), 9, 11)
    for name, tag, tip in (("altA0_brush", lambda i: "skin", "w"), ("altA1_brush", ring, "d")):                                        # one plain with a pale edge, one ringed
        for i in range(3):
            a = k.bone(f"{name}{i}", t[i]); plume(k, a, (0, 0, -2.5), 10, 13 + i * 2, 700 + i, tip if tag(i) == "skin" else "h")
            if tag(i) == "mark": k.box(a, (-2.8 - i * 0.5, -2.8 - i * 0.5, -1.5), (5.6 + i, 5.6 + i, 3), "mark")
        b, (x, y, z) = k.bone(name + "3", t[2]), (0, 0, 2.5)
        for i, (l, w, rx) in enumerate(((6, 7, -46), (6, 7, -50), (5, 6, -46), (5, 4, -40))):
            b = k.bone(f"{name[:5]}lock{i}", b, pivot=(x, y, z), rot=(rx, 0, 0)); k.box(b, (x - w / 2, y - w / 2, z - 0.6), (w, w, l + 0.8), tag(i + 1))
            plume(k, b, (x, y, z), l + 6, w + 10, 710 + i, tip if tag(i + 1) == "skin" else "h"); z += l
    g = k.group("hips", (0, 8, 5.5)); k.box(g, (-5.5, -6, -5.5), (11, 12, 11)); q = k.bone("hipx", g)
    k.box(q, (-4, 5, -5), (8, 3, 10), rot=(-8, 0, 0), pivot=(0, 6, -5)); mirror(k, q, (4.6, -7, -4), (4, 12, 9), rot=(0, 0, 8), pivot=(6, 0, 0)); k.box(q, (-4, -7.4, -5), (8, 3, 9), "belly"); mane(k, q, (-5, 0, 5.8), 10, 8, 711, rot=(-8, 0, 0), pivot=(0, 0, 5.6))
    g = k.group("chest", (0, 7.5, -5.5)); k.box(g, (-4.5, -5, -5.5), (9, 10, 11)); q = k.bone("chestx", g)
    k.box(q, (-3.5, -5.6, -6.6), (7, 9, 4), "belly", rot=(-8, 0, 0), pivot=(0, 0, -5)); k.box(q, (-3, 4, -5), (6, 3, 10), rot=(10, 0, 0), pivot=(0, 5, 0)); mirror(k, q, (3.4, -5, -5), (3, 9, 8), rot=(0, 0, 9), pivot=(4.5, 0, 0)); mane(k, q, (-3.5, -2, -6.8), 7, 6, 712, rot=(-8, 0, 0), pivot=(0, 0, -5))
    g = k.group("neck", (0, 9, -12.5)); k.box(g, (-4, -4.5, -1.5), (8, 9, 3)); q = k.bone("neckx", g)
    for s in (1, -1): mane(k, q, (s * 4.2, 3, -1.5), 5, 8, 713 + s, True, rot=(0, 0, s * 14), pivot=(s * 4.2, 3, 0))
    g, q = skull(k, (0, 10, -16.5), "mild")
    a = k.bone("altA0_ears", q); b = k.bone("altA1_ears", q)
    for s in (1, -1):
        e = k.bone("ear_" + "lr"[s > 0], a, pivot=(s * 3.4, 4.4, 2), rot=(-8, -s * 16, -s * 12)); k.box(e, (s * 3.4 - 1.5, 3.6, 1.4), (3, 5, 2)); k.plane(e, (s * 3.4, 7.6, -0.6), (0, 6, 5), quills(5, 6, [(2, 0, 80, 6, 3, 12), (2.4, 0, 110, 5, 2.4, -10)], tip="d", at=0.4), FR)
        e = k.bone("ear2" + "lr"[s > 0], b, pivot=(s * 4, 4, 2), rot=(-8, -s * 26, -s * 30)); k.box(e, (s * 4 - 2, 3.4, 1.4), (4, 4, 2)); k.box(e, (s * 4 - 1, 4.2, 1.1), (2, 2, 1), mat=lambda c: ramp(((0xD8, 0x9C, 0x88), (0xB8, 0x78, 0x6A), (0x92, 0x58, 0x50)), 1.4))
    k.finish(glow=True); grain("kit_home_brushtail")


def kit_home_coiltail():
    """A coiltail: a body like a leaf stood on edge, saw-backed, a helmet that rises to a point behind the skull, an eye in a
    turret on each side, and a tail that winds down into a spiral like a watch spring."""
    k = Kit("home_coiltail", hide("bars", "scales", 0.28, 72)); t = tails(k, ((4, 7, 6), (4, 5, 6), (4, 4, 6)), 8.5, 11)
    b, (x, y, z) = t[2], (0, 0, 3)
    for i, (l, w, rx) in enumerate(((6, 4, 20), (6, 4, 32), (6, 4, 36), (5, 4, 38), (5, 4, 40), (5, 3, 42), (4, 3, 44), (4, 3, 46), (4, 2, 48), (3, 2, 50), (3, 2, 54), (2, 1, 56))):            # the spring
        b = k.bone(f"coil{i}", b, pivot=(x, y, z), rot=(rx, 0, 0)); k.box(b, (x - w / 2, y - w / 2, z - 0.5), (w, w, l + 0.8), "mark" if i % 2 else "skin"); z += l
    g = k.group("hips", (0, 8.5, 5.5)); k.box(g, (-3.5, -6, -5.5), (7, 12, 11)); q = k.bone("hipx", g)
    k.box(q, (-2, 5.4, -5.5), (4, 2, 10.6), rot=(-6, 0, 0), pivot=(0, 6, -5.5)); mirror(k, q, (2.6, -5.6, -3), (2, 8, 8), rot=(0, 0, 8), pivot=(3.5, 0, 0)); k.box(q, (-2.5, -7.2, -5), (5, 2, 9), "belly"); spines(k, q, 0, 6.4, -6, 13, 5, 5, 4.4, ang=70)
    g = k.group("chest", (0, 9, -5.5)); k.box(g, (-4, -7, -5.5), (8, 14, 11)); q = k.bone("chestx", g)
    k.box(q, (-2.5, 6.2, -5.5), (5, 3, 11), rot=(6, 0, 0), pivot=(0, 7, 0)); mirror(k, q, (3, -6, -4.6), (2, 10, 8), rot=(0, 0, 8), pivot=(4, 0, 0)); k.box(q, (-2.5, -8.6, -5.6), (5, 3, 9), "belly", rot=(-8, 0, 0), pivot=(0, -7, -5)); spines(k, q, 0, 8, -6, 13, 6, 5, 5.4, ang=70)
    g = k.group("neck", (0, 10, -12.5)); k.box(g, (-3.5, -6, -1.5), (7, 11, 3)); q = k.bone("neckx", g); k.box(q, (-2.5, -8, -2), (5, 4, 4), "belly", rot=(-14, 0, 0), pivot=(0, -6, 0))
    g = k.group("head", (0, 10.5, -16.5)); k.box(g, (-3.5, -4, -2.5), (7, 8, 6)); k.box(g, (-2.5, -3.6, -5.5), (5, 5, 3.5)); q = k.bone("brow", g)
    k.box(q, (-2, 0.8, -5.8), (4, 2, 5), rot=(-14, 0, 0), pivot=(0, 2, -3)); k.box(q, (-3, -5.6, -2), (6, 3, 5), "belly", rot=(-10, 0, 0), pivot=(0, -4, 0))
    a = k.bone("altA0_helm", q); k.box(a, (-2.5, 3, -2.4), (5, 4, 6), rot=(24, 0, 0), pivot=(0, 4, -2)); k.box(a, (-1.5, 6, -1), (3, 4, 5), "mark", rot=(34, 0, 0), pivot=(0, 6, -1)); k.box(a, (-0.5, 9, 1.4), (1, 3, 3), "horn", rot=(40, 0, 0), pivot=(0, 9, 1))
    a = k.bone("altA1_helm", q); k.box(a, (-2.5, 3, -2), (5, 3, 6), rot=(16, 0, 0), pivot=(0, 4, -2)); k.box(a, (-1.5, 5, -0.4), (3, 2, 4), "mark", rot=(22, 0, 0), pivot=(0, 5, 0))
    spike(k, a, "nose", (0, 1.6, -5.6), ((3, (-76, 0, 0)), (3, (8, 0, 0)), (2, (8, 0, 0))), 2)
    for s in (1, -1): spike(k, a, "brow" + "lr"[s > 0], (s * 2, 3.4, -3.4), ((3, (-62, 0, -s * 8)), (3, (10, 0, 0)), (2, (10, 0, 0))), 2)
    k.eye((0, -3, -5.6), name="at_mouth"); ex, ey, ez, tt = 3.6, 0.8, -1.6, 80
    for s in (1, -1): k.box(q, (s * ex - 2.5, ey - 2.5, ez - 0.4), (5, 5, 3), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * ex - 2, ey - 2, ez - 1.2), (4, 4, 2), "mark", rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez))
    eyes_at(k, ex + 1.1, ey, ez, tt); k.finish(glow=True); grain("kit_home_coiltail")


# ================================================================================================ the rearer plan

def kit_home_mantis():
    """A mantis: a long abdomen under folded wing cases, a thin stalk of a body that stands up from it, and on top a wedge of a
    head, broad across the eyes and pointed at the chin, that turns to look."""
    k = Kit("home_mantis", shell()); t = tails(k, ((6, 5, 4), (4, 4, 4), (2, 2, 3)), 8, 15)
    g = k.group("hips", (0, 8, 7.5)); k.box(g, (-4, -3.5, -7.5), (8, 7, 15), "belly"); q = k.bone("hipx", g)
    for s in (1, -1):
        c = k.bone("case" + "lr"[s > 0], q, pivot=(0, 3.4, -7), rot=(-5, s * 3, 0)); k.box(c, (s * 2.3 - 2.5, 2.4, -7.5), (5, 2, 19), mat=shell(D), rot=(0, 0, -s * 16), pivot=(0, 4, 0)); k.box(c, (s * 4.4 - 1, -0.4, -7), (2, 4, 16), rot=(0, 0, -s * 8), pivot=(s * 4.4, 3, 0))
        k.plane(c, (s * 2 - 2, 2.2, 10), (4, 0, 8), ["wggw", "wggw", "wgww", "wgw.", ".gw.", ".ww.", ".w..", "...."] if s > 0 else ["wggw", "wggw", "wwgw", ".wgw", ".wg.", ".ww.", "..w.", "...."], FR)
        a = k.bone("altA1_leaf" + "lr"[s > 0], q, pivot=(s * 4, 0, 0), rot=(0, 0, -s * 14))
        k.plane(a, (s * 4 - (0 if s > 0 else 6), -0.5, -6), (6, 0, 14), [r if s < 0 else r[::-1] for r in ("...bb.", "..bbmb", ".bbmbb", "bbmbbe", ".bmbe.", "..be..", ".bbb..", "bbmbb.", "bmbbbe", ".bbbe.", "..be..", ".bb...", "bbbe..", ".be...")], FR)
    g = k.group("chest", (0, 9, -6.5)); k.box(g, (-2.5, -2.5, -7.5), (5, 5, 15)); q = k.bone("chestx", g)
    k.box(q, (-4.5, 0.6, 0), (9, 3, 7), "mark", rot=(8, 0, 0), pivot=(0, 2, 4)); k.box(q, (-3.5, 2, -7), (7, 2, 7), rot=(-4, 0, 0), pivot=(0, 2, -4)); k.box(q, (-1.5, -3.6, -7), (3, 2, 13), "belly")
    for s in (1, -1): k.box(q, (s * 3 - 1, -1.6, -7), (2, 3, 6), "mark", rot=(0, 0, s * 12), pivot=(s * 3, 0, 0))
    g = k.group("neck", (0, 16, -17)); k.box(g, (-2, -2, -5), (4, 4, 10)); q = k.bone("neckx", g); k.box(q, (-2.5, -2.5, 2), (5, 5, 3), "mark"); k.box(q, (-2.5, -2.5, -5.2), (5, 5, 2), "mark"); k.box(q, (-1, -2.8, -3), (2, 1, 5), "belly")
    g = k.group("head", (0, 22, -22)); k.box(g, (-4.5, -0.6, -2.5), (9, 4, 5)); k.box(g, (-3, -3.4, -2.9), (6, 3, 5)); q = k.bone("brow", g)
    k.box(q, (-1.5, -5.6, -3.2), (3, 3, 4), "mark"); k.box(q, (-2, 3, -1.6), (4, 1, 3), "mark")
    k.eye((0, -4.6, -3.2), name="at_mouth"); ex, ey, ez, tt = 4.4, 1.4, -1.8, 44
    for s in (1, -1):
        k.box(q, (s * ex - 2.5, ey - 2.5, ez - 0.2), (5, 5, 4), "mark", rot=(0, -s * tt, -s * 14), pivot=(s * ex, ey, ez))
        feeler(k, g, "lr"[s > 0], (s * 1.6, 3, -1.6), ((6, (-30, 0, -s * 14)), (5, (26, 0, -s * 6)), (5, (24, 0, 0))), s)
    a = k.bone("altA0_crown", q)
    for s in (1, -1): spike(k, a, "peak" + "lr"[s > 0], (s * 3, 3, 0.6), ((2, (20, 0, -s * 30)), (2, (10, 0, 0))), 2)
    eyes_at(k, ex + 0.6, ey, ez, tt); k.finish(glow=True); grain("kit_home_mantis")


def frill_rows(w, h, spiky):
    """Half of a neck frill seen from the front, the neck at the right edge: skin stretched on bone rays, with a scalloped rim
    (or, spiky, a point at the end of each ray)."""
    rows = []
    for r in range(h):
        row = ""
        for c in range(w):
            dx, dy = w - c - 0.5, h / 2 - r - 0.5 + h * 0.08; d = math.hypot(dx, dy * 0.92); a = math.degrees(math.atan2(dy, dx))
            u = (a + 90) / 28; near = abs(u - round(u)); R = w * (0.98 if spiky and near < 0.12 else 0.78 + 0.1 * abs(math.sin(u * math.pi)) if not spiky else 0.74)
            if d > R or a < -82 or a > 86: row += "."
            elif near < 0.1: row += "e" if d < R - 1.2 else "w"
            elif d > R - 1.6: row += "h"
            elif d > R * 0.72: row += "d" if int(d) % 3 else "p"
            elif d > R * 0.4: row += "a" if int(d + near * 6) % 4 else "g"
            else: row += "b" if int(d + near * 6) % 4 else "m"
        rows.append(row)
    return rows


def kit_home_frillneck():
    """A frillneck: a lean runner of a lizard with a whip of a tail, reared up on its hind legs with a wide fan of skin open
    round its neck like a ruff, bright inside, so the head looks out of the middle of a shield."""
    k = Kit("home_frillneck", hide("bars", "scales", 0.26, 74)); t = tails(k, ((5, 5, 8), (4, 4, 8), (3, 3, 8)), 7.5, 15); b = k.bone("lash", t[2], pivot=(0, 0, 4), rot=(6, 0, 0)); k.box(b, (-1, -1, 4), (2, 2, 7)); k.box(k.bone("lash1", b, pivot=(0, 0, 11), rot=(8, 0, 0)), (-0.5, -0.5, 11), (1, 1, 6), "mark")
    g = k.group("hips", (0, 8, 7.5)); k.box(g, (-4, -3.6, -7.5), (8, 8, 15)); q = k.bone("hipx", g)
    k.box(q, (-2.5, 3.6, -7.5), (5, 2, 14), rot=(-4, 0, 0), pivot=(0, 4, -7)); mirror(k, q, (3, -4.6, -1), (3, 8, 8), rot=(-10, 0, 9), pivot=(4, 0, 2)); k.box(q, (-3, -4.8, -7), (6, 2, 12), "belly"); spines(k, q, 0, 5, -8, 16, 4, 6, 3.4)
    g = k.group("chest", (0, 9, -6.5)); k.box(g, (-4.5, -4.5, -7.5), (9, 9, 15)); q = k.bone("chestx", g)
    k.box(q, (-3, 3.8, -7), (6, 2, 13), rot=(4, 0, 0), pivot=(0, 4, 0)); k.box(q, (-3, -6, -7.5), (6, 3, 12), "belly", rot=(-6, 0, 0), pivot=(0, -4, -7)); mirror(k, q, (3.6, -4, -7), (3, 8, 8), rot=(0, 0, 10), pivot=(4.6, 0, 0)); spines(k, q, 0, 5.4, -8, 16, 4, 6, 3.4)
    g = k.group("neck", (0, 15, -17)); k.box(g, (-2.5, -3, -5), (5, 6, 10)); q = k.bone("neckx", g); k.box(q, (-1.5, -4, -5), (3, 2, 9), "belly")
    for n, spiky in enumerate((False, True)):
        a = k.bone(f"altA{n}_frill", q, pivot=(0, 0, -3)); rows = frill_rows(18, 30, spiky)
        for s in (1, -1):
            e = k.bone(("ear_" if n == 0 else "ear2") + "lr"[s > 0], a, pivot=(s * 1.5, 0, -3), rot=(0, s * 46, 0))
            k.plane(e, (s * 1.5 - (0 if s > 0 else 18), -15, -3), (18, 30, 0), [r[::-1] for r in rows] if s > 0 else rows, FR)
            k.box(e, (s * 1.5 + (0 if s > 0 else -4), -1, -3.5), (4, 2, 1), "mark")
    skull(k, (0, 19, -23), "hunter")
    k.finish(glow=True); grain("kit_home_frillneck")


# ================================================================================================ third bodies

def kit_home_crane():
    """A crane: a slim body slung between stilts, long wings folded down its sides whose plumes spill over the tail in a
    bustle, and a neck no thicker than a wrist that lifts a small neat head in an S."""
    k = Kit("home_crane", caped(hide("saddle", "fur", 0.22, 75), 0.32)); t = tails(k, ((4, 4, 4), (3, 3, 3), (2, 2, 3)), 12, 10)
    fan(k, t[0], 2.4, -3, 17, 9, 5, 16, 24, "d")
    g = k.group("hips", (0, 12, 5.5)); k.box(g, (-4, -4.5, -5.5), (8, 9, 11)); q = k.bone("hipx", g)
    k.box(q, (-3, 3.6, -5), (6, 3, 10), rot=(6, 0, 0), pivot=(0, 4, 0)); wing(k, q, 5.2, -4.6, -9, 21, 9); k.box(q, (-3, -5.4, -5), (6, 2, 9), "belly")
    g = k.group("chest", (0, 13, -5.5)); k.box(g, (-4.5, -5.5, -5.5), (9, 11, 10)); q = k.bone("chestx", g)
    k.box(q, (-3.5, -6, -7), (7, 9, 4), "belly", rot=(-10, 0, 0), pivot=(0, 0, -5)); k.box(q, (-3, 4, -4.6), (6, 3, 9), rot=(10, 0, 0), pivot=(0, 5, 0)); mirror(k, q, (3.6, -4, -4.6), (2, 8, 9), rot=(0, 0, 8), pivot=(4.5, 0, 0))
    for i, x in enumerate((-2, 0, 2)): k.plane(k.bone(f"whip0tassel{i}", q, pivot=(x, -4, -6.6), rot=(-14, 0, (i - 1) * 8)), (x - 1.5, -13, -6.6), (3, 9, 0), ["bmb", "bmb", "bme", "bme", "eme", ".m.", ".m.", ".e.", ".e."], FR)
    g = k.group("neck", (0, 21, -10.5)); k.box(g, (-1.5, -1.5, -7), (3, 3, 14)); q = k.bone("neckx", g); k.box(q, (-2.5, -2.5, 2), (5, 5, 5)); k.box(q, (-1, -1.9, -7), (2, 1, 9), "belly")
    for i in range(4): mane(k, k.bone(f"ruff{i}", q, pivot=(0, 0, 3), rot=(0, 0, i * 90)), (-2.5, 0.4, 2), 5, 4, 750 + i, rot=(-26, 0, 0), pivot=(0, 0.4, 2))
    g = k.group("head", (0, 27, -15)); k.box(g, (-4, -4, -3.4), (8, 8, 8)); k.box(g, (-3, -3.4, -4.8), (6, 5, 3)); q = k.bone("brow", g)
    k.box(q, (-3.5, 3.7, -3.4), (7, 1, 7), "mark"); k.box(q, (-1, 4.6, -3), (2, 2, 7), "mark"); k.box(q, (-0.5, 6.4, -1.6), (1, 2, 5), "mark"); ex, ey, ez, tt = 4, 0.6, -1.6, 66
    for s in (1, -1): k.box(q, (s * ex - 2, ey - 1.5, ez - 0.1), (4, 3, 1), mat=lambda c: ramp(DARK, 4), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * 3.4 - 1, -3.9, -1.4), (2, 3, 5), "belly")
    a = k.bone("altA0_crown", q)
    for i, l in enumerate((-34, -17, 0, 17, 34)): sheet(k, a, 0, 3.4, -2.4, 9, 9, [(3, 0, 96, 8, 2, 10), (4.6, 0, 76, 8, 2, -12), (2, 0, 112, 7, 2, 14)], lean=l, tip="w", at=0.3)
    a = k.bone("altA1_crown", q)
    for x, l in ((0.8, -10), (-0.8, 10)): sheet(k, a, x, 2.4, 0, 18, 7, [(0, 5, -6, 17, 2.4, -22), (0, 4, -20, 12, 2.4, -16)], lean=l, tip="d", at=0.5)
    k.eye((0, -2.8, -4.6), name="at_mouth"); eyes_at(k, ex, ey, ez, tt); k.finish(glow=True); grain("kit_home_crane")


def kit_home_owl():
    """An owl: a barrel of soft feathers with no neck to speak of, and a head as broad as the body that is all face: two pale
    dished discs round eyes that look straight ahead, under a hard V of a brow."""
    k = Kit("home_owl", caped(hide("spots", "fur", 0.26, 76), 0.36, ("hips", "chest", "neck", "tail1", "tail2", "head"))); t = tails(k, ((6, 4, 4), (5, 3, 3), (3, 2, 3)), 10, 9); fan(k, t[0], 0, 0, 11, 9, 5, 15, 4)
    g = k.group("hips", (0, 11, 4.5)); k.box(g, (-6, -6.5, -4.5), (12, 13, 9)); k.box(g, (-5, -5.5, 3), (10, 11, 4)); q = k.bone("hipx", g)
    k.box(q, (-4.5, 5.4, -4.5), (9, 3, 10), rot=(8, 0, 0), pivot=(0, 6, -4)); wing(k, q, 7.6, -6, -8, 18, 13); mane(k, q, (-5, -4, -1), 10, 6, 760)
    g = k.group("chest", (0, 12, -4.5)); k.box(g, (-6.5, -7, -5), (13, 14, 10)); q = k.bone("chestx", g)
    k.box(q, (-5, -7.6, -7), (10, 13, 5), "belly", rot=(-8, 0, 0), pivot=(0, 0, -5)); k.box(q, (-4.5, 5.6, -4), (9, 3, 9), rot=(8, 0, 0), pivot=(0, 6, 0)); mirror(k, q, (5.2, -5, -4), (3, 10, 9), rot=(0, 0, 8), pivot=(6.5, 0, 0))
    for i in range(2): mane(k, q, (-5, -3 - i * 4, -7.3 - i * 0.2), 10, 7, 761 + i, rot=(-8, 0, 0), pivot=(0, 0, -5))
    g = k.group("neck", (0, 19, -7.5)); k.box(g, (-6, -5.5, -2), (12, 11, 4)); q = k.bone("neckx", g)
    for i in range(4): mane(k, k.bone(f"ruff{i}", q, pivot=(0, 0, 1), rot=(0, 0, i * 90)), (-6, 5.6, 1), 12, 6, 764 + i, rot=(-16, 0, 0), pivot=(0, 5.6, 1))
    g = k.group("head", (0, 23, -10.5)); k.box(g, (-7, -5.5, -3), (14, 11, 8)); q = k.bone("brow", g); k.box(q, (-5.5, 5, -2.4), (11, 2, 7))
    disc = lambda c: (c.tone + (0.2 if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else 1.4), A)                      # a pale dish with a shaded rim
    for s in (1, -1):
        k.box(q, (s * 3.6 - 3.5, -4.4, -4.4), (7, 9, 2), mat=disc, rot=(0, -s * 12, 0), pivot=(s * 3.6, 0, -3)); k.box(q, (s * 7 - 1, -4.6, -3.8), (2, 9, 3), "mark", rot=(0, -s * 12, s * 6), pivot=(s * 7, 0, -3))
        k.box(q, (s * 3.2 - 3.5, 3.4, -5), (7, 2, 3), "mark", rot=(0, 0, -s * 18), pivot=(s * 0.5, 4, -4))
    k.box(q, (-1, -1.4, -5), (2, 5, 2), "mark")
    a = k.bone("altA0_tufts", q)
    for s in (1, -1): e = k.bone("ear_" + "lr"[s > 0], a, pivot=(s * 5, 5, 0), rot=(-10, 0, -s * 24)); k.plane(e, (s * 5 - 2.5, 5, 0), (5, 8, 0), quills(5, 8, [(2.5, 0, 90, 8, 4, 0), (1.6, 0, 104, 6, 3, 10)], tip="d", at=0.45), FR); k.plane(e, (s * 5, 5, -2.5), (0, 8, 5), quills(5, 8, [(2.5, 0, 90, 7, 4, 0)], tip="d", at=0.45), FR)
    a = k.bone("altA1_tufts", q); k.box(a, (-6, 6.6, -2), (12, 1, 6), "mark"); k.box(a, (-1.5, -5.2, -4.8), (3, 2, 2), mat=disc)
    k.eye((0, -2.4, -4.6), name="at_mouth"); k.eye((3.6, 0.6, -4.5)); k.finish(glow=True); grain("kit_home_owl")


def kit_home_gillhead():
    """A gillhead: a soft, smiling salamander that never grew up, with a head as broad as a spade, small wide-set eyes, a fin
    that runs from its shoulders round the tip of its tail, and three feathered gills that stand out from each side of its neck."""
    k = Kit("home_gillhead", hide("spots", "smooth", 0.3, 77))
    t = tails(k, ((6, 7, 8), (4, 6, 8), (3, 5, 7)), 6.5, 18); q = k.bone("t0x", t[0]); k.plane(q, (0, 3.4, -4), (0, 6, 8), ray_fin(8, 6, lambda u: 0.7 + 0.25 * u), FR); k.plane(q, (0, -6.4, -4), (0, 3, 8), ray_fin(8, 3, lambda u: 0.3 + 0.6 * u)[::-1], FR)
    q = k.bone("t1x", t[1]); k.plane(q, (0, 2.8, -4), (0, 7, 8), ray_fin(8, 7, lambda u: 0.9 - 0.1 * u), FR); k.plane(q, (0, -8.8, -4), (0, 6, 8), ray_fin(8, 6, lambda u: 0.6 + 0.3 * u)[::-1], FR)
    q = k.bone("t2x", t[2]); k.plane(q, (0, 2.4, -3.5), (0, 7, 14), ray_fin(14, 7, lambda u: 0.95 - 0.9 * u ** 2), FR); k.plane(q, (0, -9.4, -3.5), (0, 7, 14), ray_fin(14, 7, lambda u: 0.9 - 0.9 * u ** 2)[::-1], FR); k.plane(q, (0, -2.5, 3.5), (0, 5, 7), ["bbeddh.", "bbbeddh", "bbbeddh", "bbbeddh", "bbeddh."], FR)
    g = k.group("hips", (0, 6.5, 9)); k.box(g, (-4.5, -4, -8.5), (9, 8, 10)); k.box(g, (-4, -3.6, 0.5), (8, 7.4, 8)); q = k.bone("hipx", g)
    k.box(q, (-3, 3, -8.5), (6, 2, 16)); mirror(k, q, (3.4, -3.4, -2), (3, 6, 8), rot=(0, 0, 14), pivot=(4.5, 0, 0)); k.box(q, (-3.5, -5, -8), (7, 2, 15), "belly"); k.plane(q, (0, 4.6, -8.5), (0, 5, 17), ray_fin(17, 5, lambda u: 0.55 + 0.35 * u), FR)
    g = k.group("chest", (0, 6.5, -7.5)); k.box(g, (-5.5, -4.5, -8.5), (11, 9, 10)); k.box(g, (-5, -4.2, 1), (10, 8.4, 7.5)); q = k.bone("chestx", g)
    k.box(q, (-3.5, 3.6, -8), (7, 2, 16)); mirror(k, q, (4.4, -4, -7), (3, 7, 9), rot=(0, 0, 14), pivot=(5.5, 0, 0)); k.box(q, (-4, -5.6, -8), (8, 2, 15), "belly"); k.plane(q, (0, 5.2, -2), (0, 4, 11), ray_fin(11, 4, lambda u: 0.15 + 0.6 * u), FR)
    g = k.group("neck", (0, 6.5, -18)); k.box(g, (-5.5, -4, -4), (11, 8, 8)); q = k.bone("neckx", g); k.box(q, (-4.5, -5, -4), (9, 2, 8), "belly")
    gill = lambda L: quills(9, L, [(4.5, 0, 90, L - 0.5, 2, 0)] + [(4.5, 1.5 + j * 2, 90 + sd * 62, 4.4 - j * 0.3, 1.6, sd * 30) for j in range(int((L - 3) // 2)) for sd in (1, -1)], tip="h", core="d", edge="p", rib="h", at=0.3)
    for n, stalks in enumerate((((0.6, 13, -38, 34), (2.6, 14, 4, 52), (4.6, 12, 40, 74)), ((1, 16, -22, 40), (4, 15, 30, 66)))):
        a = k.bone(f"altA{n}_gills", q)
        for s in (1, -1):
            for i, (z, L, back, out) in enumerate(stalks):
                e = k.bone(f"whip0g{n}{i}{'lr'[s > 0]}", a, pivot=(s * 5, 1.5, -3 + z), rot=(back, 0, -s * out)); k.box(e, (s * 5 - 1, 1, -3.6 + z), (2, 4, 2), "mark")
                k.plane(e, (s * 5 - 4.5, 2, -3 + z), (9, L, 0), gill(L), FR); k.plane(e, (s * 5, 2, -7.5 + z), (0, L, 9), gill(L), FR)
    g = k.group("head", (0, 6.4, -24)); k.box(g, (-7, -3.6, -2), (14, 7, 8)); k.box(g, (-6, -3.4, -5), (12, 6, 3.5)); q = k.bone("brow", g)
    k.box(q, (-5, 2.6, -3.6), (10, 2, 8), rot=(-5, 0, 0), pivot=(0, 3, 0)); k.box(q, (-4.5, -3.2, -6.4), (9, 5, 2)); k.box(q, (-6, -4.6, -4), (12, 2, 9), "belly")
    for s in (1, -1): k.box(q, (s * 7 - 1.5, -3.2, -1), (3, 6, 6), rot=(0, 0, s * 8), pivot=(s * 7, 0, 0))
    k.eye((0, -2.6, -6.2), name="at_mouth"); ex, ey, ez, tt = 4.8, 2.6, -3.4, 28
    for s in (1, -1): k.box(q, (s * ex - 2, ey - 1.6, ez + 0.1), (4, 4, 3), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez))
    eyes_at(k, ex, ey + 0.4, ez, tt); k.finish(glow=True); grain("kit_home_gillhead")


ALL = [kit_home_stinger, kit_home_brushtail, kit_home_coiltail, kit_home_mantis, kit_home_frillneck, kit_home_crane, kit_home_owl, kit_home_gillhead]
