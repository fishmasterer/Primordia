"""More of the finer creature parts (see fine.py, which writes them): the skitter, beetle and ant bodies."""
from fine import *  # noqa: F401,F403
from fine_bodies_big import spike


def shell(ch=B, k=0, seam=False):
    """Polished shell: a bright streak along the top edge, deep at the rim, pitted here and there; a seam down the middle."""
    def m(c):
        r = special(c)
        if r: return r
        if c.tag == "belly": return (c.tone + 0.6 + 0.5 * (fl(c.z) % 3 == 0), A)
        q = D if c.tag == "mark" else ch
        if abs(c.n[1]) > 0.5:
            if seam and abs(c.x) < 0.8 and c.n[1] > 0: return (3.6, q)
            return (c.tone + k + (-1 if c.n[1] > 0 and c.fy in (1, 2) and 1 < c.fx < c.fw - 2 and c.fx % 5 else 0), q)
        return (c.tone + k + (0.9 if c.fy == c.fh - 1 else -0.8 if c.fy == 1 and c.fh > 3 and c.fx % 6 not in (0, 5) else 0.6 if hash2(c.fx, c.fy, 71) < 0.07 else 0), q)
    return m


def feeler(k, g, name, at, steps, s):
    b, (x, y, z) = g, at
    for i, (l, rot) in enumerate(steps):
        b = k.bone(f"whip{i}{name}", b, pivot=(x, y, z), rot=rot); k.box(b, (x - 0.5, y - 0.3, z - 0.5), (1, l + 0.5, 1), "dark" if i % 2 == 0 else "mark"); y += l


def kit_home_skitter():
    """A shield crawler: nine plates lapped like slates over a low body, each drawn out to a point at the side, a great crescent
    of a head shield with long cheek spines, and a tail like a sword."""
    k = Kit("home_skitter", shell()); t = tails(k, ((9, 5, 3), (6, 4, 3), (3, 3, 3)), 8, 10)

    def slate(q, z, w, top, i):
        k.box(q, (-w / 2 + 3, top - 3, z), (w - 6, 4, 4), "mark" if i % 2 else "skin", rot=(-9, 0, 0), pivot=(0, top, z + 3))
        for s in (1, -1):
            k.box(q, (s * (w / 2 - 2.6) - 3, top - 3.3, z + 0.03), (6, 3, 4), "mark" if i % 2 else "skin", rot=(-9, 0, -s * 24), pivot=(s * (w / 2 - 3), top, z + 3))
            b = k.bone(f"tip{q}{i}{'lr'[s > 0]}", q, pivot=(s * (w / 2), top - 2, z + 2), rot=(0, -s * 34, -s * 30)); k.box(b, (s * (w / 2 + 1.4) - 2, top - 2.6, z + 0.6), (4, 1, 2), "horn")
    for i, w in enumerate((10, 7, 4)): k.box(k.bone(f"tp{i}", t[i]), (-w / 2, -0.6, -2), (w, 3, 4), "mark" if i % 2 else "skin")
    b = t[2]; z = 1
    for i, (l, w) in enumerate(((5, 2), (6, 1), (4, 1))): b = k.bone(f"sword{i}", b, pivot=(0, 0, z), rot=(-7, 0, 0)); k.box(b, (-w / 2, -w / 2, z - 0.4), (w, w, l + 0.4), "horn"); z += l
    g = k.group("hips", (0, 9, 5)); k.box(g, (-6, -5, -5), (12, 6, 10), "belly"); q = k.bone("hipx", g)
    for i, (z, w) in enumerate(((-6, 19), (-2.6, 17.4), (0.8, 15))): slate(q, z, w, 3.2 - i * 0.4, i)
    g = k.group("chest", (0, 8, -4.5)); k.box(g, (-7, -4.5, -5), (14, 7, 10), "belly"); q = k.bone("chestx", g)
    for i, (z, w) in enumerate(((-6, 20), (-2.8, 21), (0.6, 20))): slate(q, z, w, 4.6 + (i == 1) * 0.5 - (i == 2) * 0.4, i + 1)
    g = k.group("neck", (0, 8, -10)); k.box(g, (-6, -4, -2), (12, 7, 4), "belly")
    g = k.group("head", (0, 8, -13.5)); k.box(g, (-6, -4.4, -3), (12, 7, 7), "belly"); q = k.bone("brow", g)
    k.box(q, (-7, 0.6, -5.6), (14, 3, 9), rot=(8, 0, 0), pivot=(0, 2, 0)); k.box(q, (-4, 3, -4), (8, 2, 7), "mark", rot=(5, 0, 0), pivot=(0, 2, 0))
    for s in (1, -1):
        k.box(q, (s * 8 - 3.5, 0.2, -4.4), (7, 3, 8), rot=(6, -s * 22, -s * 16), pivot=(s * 6, 2, 0)); b = k.bone("cheek" + "lr"[s > 0], q, pivot=(s * 10.6, 0.4, 2), rot=(-4, s * 12, 0)); z = 2
        for i, (l, w) in enumerate(((5, 2), (5, 2), (4, 1))): b = k.bone(f"cs{i}{'lr'[s > 0]}", b, pivot=(s * 10.6, 0.4, z), rot=(0, -s * 8, 0)); k.box(b, (s * 10.6 - w / 2, 0.4 - w / 2, z - 0.4), (w, w, l + 0.4), "horn"); z += l
        feeler(k, g, "ab"[s > 0], (s * 3, -1, -4), ((4, (-86, -s * 26, 0)), (4, (22, 0, 0)), (4, (22, 0, 0))), s)
    k.eye((0, -3.8, -3.6), name="at_mouth"); ex, ey, ez, t_ = 4.4, 4.6, -3.6, 46
    for s in (1, -1): k.box(q, (s * ex - 3, ey - 2, ez + 0.05), (6, 5, 3), rot=(0, -s * t_, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * ex - 3, ey + 2.6, ez - 1), (6, 1, 3), "mark", rot=(0, -s * t_, 0), pivot=(s * ex, ey, ez))
    eyes_at(k, ex, ey, ez, t_); k.finish(glow=True); grain("kit_home_skitter")


def kit_home_beetle():
    """A horn beetle: two high-domed wing cases that part at the tail over folded wings, a collar plate behind the head, and a
    great horn that rises, curves back and forks."""
    k = Kit("home_beetle", shell(seam=True)); t = tails(k, ((5, 3, 3), (3, 2, 2), (2, 1, 1)), 4, 6)
    for s in (1, -1): k.plane(k.bone("under" + "lr"[s > 0], t[0], rot=(-8, s * 12, 0)), (s * 1.6 - 1.5, 0.8, -2), (3, 0, 8), ["mbm", "bmb", "mbm", "bmb", "mbm", ".mb", ".b.", "..."] if s > 0 else ["mbm", "bmb", "mbm", "bmb", "mbm", "bm.", ".b.", "..."], {"m": (1, A), "b": (2.2, A)})
    g = k.group("hips", (0, 5, 3)); k.box(g, (-4, -3, -3), (8, 4, 6), "belly"); q = k.bone("hipx", g)
    for s in (1, -1):
        b = k.bone("case" + "lr"[s > 0], q, pivot=(0, 2, -4), rot=(0, s * 4, 0)); k.box(b, (s * 2.4 - 2.4, -0.6, -4), (5, 4, 7), mat=shell(D), rot=(7, 0, -s * 5), pivot=(0, 3, -3)); k.box(b, (s * 2 - 2, 2.2, -3.4), (4, 2, 6), mat=shell(D), rot=(9, 0, -s * 5), pivot=(0, 3, -3)); k.box(b, (s * 2 - 1.8, -0.4, 2.4), (4, 3, 3), mat=shell(D, 0.3), rot=(16, 0, -s * 5), pivot=(0, 3, 2)); k.box(b, (s * 5.2 - 0.6, -1, -3.4), (1, 3, 6), "mark", rot=(0, 0, -s * 8), pivot=(s * 5, 2, 0))
    g = k.group("chest", (0, 5.5, -3)); k.box(g, (-4, -4, -3), (8, 5, 6), "belly"); q = k.bone("chestx", g); k.box(q, (-5, -1, -3), (10, 4, 5)); k.box(q, (-4, 2.4, -2.6), (8, 2, 5)); k.box(q, (-5.5, -1.6, 1), (11, 4, 2), "mark"); mirror(k, q, (4.4, -2, -3), (2, 4, 4), rot=(0, 0, 14), pivot=(5, 0, 0)); spike(k, q, "nape", (0, 3.6, -1.6), ((2, (-30, 0, 0)), (2, (-16, 0, 0))), 2)
    g = k.group("neck", (0, 5, -7)); k.box(g, (-3, -3, -1.5), (6, 6, 3), "mark")
    g = k.group("head", (0, 6, -10)); k.box(g, (-3.5, -3, -3), (7, 5, 6)); q = k.bone("brow", g); k.box(q, (-2.5, 1.4, -3), (5, 2, 5), "mark"); k.box(q, (-3, -2.4, -4), (6, 3, 2)); k.eye((0, -2.6, -3.2), name="at_mouth"); eyes_at(k, 3.2, 0.4, -1.4, 62)
    for s in (1, -1): k.box(q, (s * 3.2 - 2.5, -1.8, -1.35), (5, 4, 2), "mark", rot=(0, -s * 62, 0), pivot=(s * 3.2, 0.4, -1.4)); feeler(k, g, "ab"[s > 0], (s * 2.4, 1, -3), ((3, (-60, -s * 30, 0)), (2, (40, 0, -s * 30))), s)
    b = q; y = 2.6
    for i, (l, w, rx) in enumerate(((4, 3, -38), (4, 2, 16), (3, 2, 18), (2, 2, 14))): b = k.bone(f"horn{i}", b, pivot=(0, y, -1.6), rot=(rx, 0, 0)); k.box(b, (-w / 2, y - 0.5, -1.6 - w / 2), (w, l + 1, w), "horn"); y += l
    for s in (1, -1): f = k.bone("fork" + "lr"[s > 0], b, pivot=(0, y, -1.6), rot=(-14, 0, -s * 42)); k.box(f, (-0.5, y - 0.4, -2.1), (1, 4, 1), "horn")
    k.finish(glow=True); grain("kit_home_beetle")


def kit_home_ant():
    """A soldier ant: an abdomen like a drop, banded and pointed, two pinched waists, a ridged thorax, and a heart of a head as
    broad as the rest with elbowed feelers."""
    k = Kit("home_ant", shell()); t = tails(k, ((11, 9, 5), (8, 6, 3), (4, 3, 3)), 9, 10); k.box(k.bone("t0x", t[0]), (-4, -5.4, -2), (8, 11, 4), "mark"); b = k.bone("sting", t[2]); k.box(b, (-1, -1, 1), (2, 2, 2), "horn"); k.box(b, (-0.5, -0.5, 2.6), (1, 1, 3), "horn")
    g = k.group("hips", (0, 9, 5)); q = k.bone("hipx", g)
    for i, (z, d, w, h) in enumerate(((-4.83, 3, 9, 8), (-2.6, 5, 13, 11), (1.6, 4, 14, 12))): k.box(g if i else q, (-w / 2, -h / 2, z), (w, h, d), "mark"); k.box(q, (-w / 2 + 2, -h / 2 - 1, z + 0.4), (w - 4, h + 2, d - 1), "mark")
    for i, z in enumerate((-2.9, 1.3)): k.box(q, (-6, -5.4 + i * -0.4, z), (12, 11, 1), "belly")
    g = k.group("chest", (0, 8, -4.5)); k.box(g, (-1.5, -1.6, 2), (3, 3, 4), "dark"); q = k.bone("chestx", g); k.box(q, (-1, 0.6, 2.4), (2, 4, 2), "mark", rot=(10, 0, 0), pivot=(0, 0, 3)); k.box(g, (-4, -3.6, -4.5), (8, 7, 7)); k.box(q, (-3, 2.4, -4), (6, 3, 4), "mark", rot=(-8, 0, 0), pivot=(0, 3, -2)); k.box(q, (-2.5, 2, -0.6), (5, 3, 4), rot=(16, 0, 0), pivot=(0, 3, 0)); mirror(k, q, (3, -3.4, -4), (3, 6, 3), rot=(0, 0, 12), pivot=(4, 0, 0)); mirror(k, q, (3, -3.2, -0.6), (3, 5, 3), rot=(0, 0, 12), pivot=(4, 0, 0))
    for s in (1, -1): spike(k, q, "thorn" + "lr"[s > 0], (s * 2, 4, 1.4), ((2, (34, 0, -s * 24)), (2, (10, 0, 0))), 2)
    g = k.group("neck", (0, 8, -10)); k.box(g, (-1.5, -1.5, -2), (3, 3, 4), "dark")
    g = k.group("head", (0, 8, -13.5)); k.box(g, (-5, -4, -3.6), (10, 9, 7), "mark"); q = k.bone("brow", g); mirror(k, q, (2, -2.4, -3), (5, 8, 7), "mark", rot=(0, 0, 9), pivot=(4, 0, 0)); k.box(q, (-3.5, -4.4, -4.6), (7, 5, 3)); k.box(q, (-2.5, 0, -4.4), (5, 5, 2), rot=(-6, 0, 0), pivot=(0, 2, -3)); k.eye((0, -3.4, -4), name="at_mouth"); eyes_at(k, 6, 1.6, -1.2, 66)
    for s in (1, -1): k.box(q, (s * 6 - 3, -0.9, -1.15), (6, 5, 2), "skin", rot=(0, -s * 66, 0), pivot=(s * 6, 1.6, -1.2)); feeler(k, g, "lr"[s > 0], (s * 2.4, 3, -4), ((6, (-34, 0, -s * 26)), (4, (-46, 0, s * 12)), (4, (-20, 0, s * 8))), s)
    k.finish(glow=True); grain("kit_home_ant")


ALL = [kit_home_skitter, kit_home_beetle, kit_home_ant]
