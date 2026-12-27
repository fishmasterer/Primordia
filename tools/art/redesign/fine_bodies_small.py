"""More of the finer creature parts (see fine.py, which writes them): the hopper, sabrecat, ape, walker, bounder and otter bodies."""
from fine import *  # noqa: F401,F403
from fine_bodies_big import plate, spike, spines
from fine_bodies_long import flat_eyes


def warts(k, q, w, y, z, d, n, seed):
    """Knobs of skin scattered over a back."""
    for i in range(n): x = (hash2(i, seed, 1) - 0.5) * w; s = 1 + int(hash2(i, seed, 2) * 2); k.box(q, (x - s / 2, y - 0.6 - abs(x) * 0.06, z + (i + hash2(i, seed, 3)) * d / n), (s, 2, s), "mark" if i % 3 == 0 else "skin")


def bare(m, where, front):
    """The coat, but bare paler skin on the pieces named, where front says so."""
    return over(m, lambda c: (c.tone + 0.5 + (0.6 if hash2(c.fx // 2, c.fy // 2, 7) < 0.15 else 0), A) if c.tag == "skin" and c.group in where and front(c) else None)


def shag(k, q, x, y, z, w, h, seed, lean=8):
    for s in (1, -1): mane(k, q, (s * x, y, z), w, h, seed + s, True, rot=(0, 0, s * lean), pivot=(s * x, y, z))


def kit_home_hopper():
    """A devil frog: a squat sack of a body, wider than it is long, warted along the back, with a head that is all mouth, eyes in
    turrets under pointed brows and a pale throat that hangs in folds."""
    k = Kit("home_hopper", hide("spots", "smooth", 0.28, 61)); tails(k, ((8, 6, 3), (5, 4, 3), (2, 2, 3)), 8, 8)
    g = k.group("hips", (0, 9, 3.5)); k.box(g, (-8, -7, -4), (16, 14, 7)); k.box(g, (-6.5, -6, 2), (13, 11, 3)); q = k.bone("hipx", g); k.box(q, (-6, 5, -4), (12, 4, 9), rot=(16, 0, 0), pivot=(0, 7, -4)); mirror(k, q, (6, -7, -3), (4, 11, 7), rot=(0, 0, 10), pivot=(8, 0, 0)); warts(k, q, 11, 8.4, -4, 7, 7, 61)
    g = k.group("chest", (0, 10, -4)); k.box(g, (-9, -8, -4), (18, 15, 8)); q = k.bone("chestx", g); k.box(q, (-7, 5.6, -4), (14, 4, 8), rot=(6, 0, 0), pivot=(0, 7, 0)); mirror(k, q, (7, -7, -4), (4, 13, 8), rot=(0, 0, 10), pivot=(9, 0, 0)); k.box(q, (-7, -9.4, -4), (14, 3, 9), "belly"); warts(k, q, 13, 9.4, -4, 8, 8, 62)
    g = k.group("neck", (0, 12, -8.5)); k.box(g, (-7.5, -6, -2), (15, 12, 4)); q = k.bone("neckx", g)
    for i in range(3): k.box(q, (-6 + i * 0.5, -7.6 - i * 0.9, -3.6 + i * 1.6), (12 - i, 5, 3), "belly", rot=(-10 + i * 8, 0, 0), pivot=(0, -6, -2 + i))
    g = k.group("head", (0, 13, -12)); k.box(g, (-7.5, -4.4, -2), (15, 8, 7)); k.box(g, (-6, -4.2, -5), (12, 7, 5)); q = k.bone("brow", g); k.box(q, (-3.5, 1.4, -5.4), (7, 3, 10), rot=(-10, 0, 0), pivot=(0, 3, -5)); mirror(k, q, (5.6, -4.8, -2.4), (3, 7, 7), rot=(0, 0, 8), pivot=(7, 0, 0))
    k.eye((0, -3.8, -5), name="at_mouth"); p = flat_eyes(k, g, 5, 4.4, -1.6, 44, 6)
    for s in (1, -1): spike(k, p, "brow" + "lr"[s > 0], (s * 5.6, 7.6, -0.6), ((3, (-10, 0, -s * 30)), (2, (0, 0, -s * 12)), (2, (0, 0, -s * 8))), 3)
    warts(k, q, 8, 4, -3, 7, 5, 63); k.finish(glow=True); grain("kit_home_hopper")


def kit_home_sabrecat():
    """A great cat: heavy forequarters under a sloping back, a short brush of a tail, rosettes, a full cheek ruff and round
    lynx-tipped ears."""
    k = Kit("home_sabrecat", hide("spots", "fur", 0.28, 62)); t = tails(k, ((5, 5, 5), (4, 4, 5), (4, 4, 4)), 9, 18); q = k.bone("brush", t[2])
    for a in (0, 90): k.plane(q, (0, -3, -3), (0, 6, 9), quills(9, 6, [(0, 3, 14, 8, 3, -20), (0, 3, -14, 8, 3, 20)], tip="d", at=0.45), FR, rot=(0, 0, a) if a else None, pivot=(0, 0, 0) if a else None)
    g = k.group("hips", (0, 8.5, 9)); k.box(g, (-4, -3, -9), (8, 8, 10)); k.box(g, (-5, -4.6, 0), (10, 10, 9)); q = k.bone("hipx", g); k.box(q, (-3, 3.6, -9), (6, 3, 17), rot=(-6, 0, 0), pivot=(0, 5, -9)); mirror(k, q, (3.4, -5.6, -2), (4, 11, 10), rot=(-12, 0, 8), pivot=(5, 0, 2)); mane(k, q, (-3, -2.6, -6), 6, 5, 620)
    g = k.group("chest", (0, 9.5, -7.5)); k.box(g, (-6, -7, -8), (12, 14, 10)); k.box(g, (-5, -5, 1), (10, 11, 8)); q = k.bone("chestx", g); k.box(q, (-4, 5, -8), (8, 5, 12), rot=(9, 0, 0), pivot=(0, 7, -3)); k.box(q, (-3.5, -9, -7), (7, 4, 10), "belly", rot=(-8, 0, 0), pivot=(0, -7, -7)); mirror(k, q, (4.4, -7, -7), (4, 15, 10), rot=(8, 0, 10), pivot=(6, 4, -3)); mane(k, q, (-4, -3, -9), 8, 9, 621, rot=(6, 0, 0), pivot=(0, -3, -9))
    g = k.group("neck", (0, 11, -18)); k.box(g, (-4.5, -5, -4.5), (9, 11, 9)); q = k.bone("neckx", g); k.box(q, (-5.5, -5.6, 0), (11, 13, 5), rot=(-6, 0, 0), pivot=(0, 0, 2)); shag(k, q, 5.6, 4, -4, 9, 12, 622, 12); mane(k, q, (-4, -3, -4), 8, 8, 625)
    g, q = skull(k, (0, 11.5, -23), "hunter")
    for s in (1, -1): e = k.bone("ear_" + "lr"[s > 0], q, pivot=(s * 3.8, 4, 2), rot=(-8, -s * 18, -s * 18)); k.box(e, (s * 3.8 - 2, 3, 1), (4, 4, 2)); k.box(e, (s * 3.8 - 1, 4, 0.7), (2, 2, 1), mat=lambda c: ramp(((0xD8, 0x9C, 0x88), (0xB8, 0x78, 0x6A), (0x92, 0x58, 0x50)), 1.4)); k.plane(e, (s * 3.8, 6.6, 0), (0, 4, 4), [".h..", ".hd.", "hdd.", "ddd."], FR)
    k.finish(glow=True); grain("kit_home_sabrecat")


def kit_home_ape():
    """A knuckle walker: shoulders twice the width of the hips under a silver saddle, slabs of bare chest, shaggy forearms' worth
    of hair off the shoulder, a tall crested skull with the brow jutting over close-set eyes."""
    k = Kit("home_ape", bare(hide("saddle", "fur", 0.2, 63), ("chest",), lambda c: c.n[2] < -0.5 and c.y < 5)); tails(k, ((4, 4, 2), (2, 2, 2), (1, 1, 1)), 10, 12)
    g = k.group("hips", (0, 12, 6)); k.box(g, (-6, -7, -6), (12, 13, 7)); k.box(g, (-5.5, -6, 0), (11, 11, 6)); q = k.bone("hipx", g); k.box(q, (-4.5, 4, -6), (9, 4, 12), rot=(-14, 0, 0), pivot=(0, 6, -6)); mirror(k, q, (4, -7, -3), (4, 11, 9), rot=(0, 0, 7), pivot=(6, 0, 0)); mane(k, q, (-5, 0, 6.2), 10, 9, 630, rot=(-8, 0, 0), pivot=(0, 0, 6)); shag(k, q, 7, -2, -5, 11, 9, 631)
    g = k.group("chest", (0, 15, -5.5)); k.box(g, (-8, -8, -5), (16, 16, 10)); q = k.bone("chestx", g); mirror(k, q, (6, -3, -5), (6, 12, 10), rot=(0, 0, 14), pivot=(8, 4, 0)); k.box(q, (-7, 6, -4.4), (14, 5, 9), rot=(8, 0, 0), pivot=(0, 8, 0))
    pec = lambda c: (c.tone + 0.6 + 0.6 * (c.fy == c.fh - 1), A)
    mirror(k, q, (0.3, -1, -6.4), (7, 7, 3), mat=pec, rot=(0, -6, 3), pivot=(4, 2, -5)); k.box(q, (-5, -7, -6), (10, 6, 3), mat=pec)
    shag(k, q, 12.4, 4, -5, 10, 15, 633, 12); mane(k, q, (-7, 5, 5.2), 14, 12, 636, rot=(-6, 0, 0), pivot=(0, 5, 5))
    g = k.group("neck", (0, 14, -13)); k.box(g, (-6, -6, -4), (12, 12, 8)); q = k.bone("neckx", g); k.box(q, (-5, 3, -3), (10, 5, 7), rot=(-12, 0, 0), pivot=(0, 6, 0)); shag(k, q, 6.4, 4, -4, 8, 11, 637, 14)
    man_head(k, (0, 14, -18), 6, True); k.finish(glow=True); grain("kit_home_ape")


def man_head(k, at, w, crest):
    """A face that looks ahead: two eyes side by side under one brow, a bare mask round them, ears at the sides."""
    g = k.group("head", at); k.box(g, (-w + 1, -5, -2.4), (2 * w - 2, 10, 7)); k.box(g, (-w, -3.6, -1.6), (2 * w, 7, 6)); q = k.bone("brow", g)
    mask = lambda c: (c.tone + 1, D); k.box(q, (-w + 1.5, -4.6, -4.2), (2 * w - 3, 8, 3), mat=mask); k.box(q, (-w + 0.5, 3.4, -5.8), (2 * w - 1, 2, 4), rot=(6, 0, 0), pivot=(0, 3.6, -4)); mirror(k, q, (w - 3, 3.6, -5.4), (3, 2, 3), rot=(0, 0, -10), pivot=(w - 2, 4.6, -4))
    k.box(q, (-1, -1, -4.8), (2, 5, 1), mat=mask); mirror(k, q, (w - 2.6, -5.4, -3), (3, 6, 6), "skin", rot=(0, 0, 6), pivot=(w - 1, -2, 0))
    k.box(q, (-w + 2, 4, -2), (2 * w - 4, 3, 6), rot=(-8, 0, 0), pivot=(0, 4, 0))
    if crest: k.box(q, (-2, 6, -2), (4, 4, 7), rot=(-10, 0, 0), pivot=(0, 6, 0)); mane(k, q, (-w + 1.6, 6, 5), 2 * w - 3, 11, 638)
    else:
        for x in (-2.6, 0, 2.6): sheet(k, q, x, 5.4, -3, 13, 7, [(0, 1, 34, 8, 3, -50), (3, 0, 26, 9, 3, -50)], lean=-x * 9, tip="e")
        mane(k, q, (-w + 1, 5, 5), 2 * w - 2, 12, 639)
    for s in (1, -1): e = k.bone("ear_" + "lr"[s > 0], g, pivot=(s * w, 0, 1), rot=(0, -s * 30, 0)); k.box(e, (s * (w + 1) - 1, -2, 0), (2, 4, 1), mat=mask)
    k.eye((0, -4, -4.4), name="at_mouth"); k.eye((2.7, 1.7, -4.45)); return g, q  # over the muzzle, which is short on these (CreatureLook.muzzle)


def kit_home_walker():
    """An upright walker: a torso carried tall on narrow hips, a bare chest and belly framed in fur, sloping shoulders, and a round
    head with a fringe of hair that falls to the nape."""
    k = Kit("home_walker", bare(hide("plain", "fur", 0.24, 64), ("chest", "hips"), lambda c: c.n[2] < -0.5 or c.n[1] < -0.5)); tails(k, ((3, 3, 2), (2, 2, 2), (1, 1, 1)), 10, 9)
    g = k.group("hips", (0, 11, 4.5)); k.box(g, (-4.5, -5.5, -4.5), (9, 11, 9)); q = k.bone("hipx", g); mirror(k, q, (3, -5.5, -3.4), (3, 9, 8), rot=(0, 0, 6), pivot=(4, 0, 0)); k.box(q, (-3.5, 3.6, -4), (7, 3, 9)); shag(k, q, 5.8, -1, -4, 9, 8, 641); mane(k, q, (-4, 0, 5), 8, 8, 640, rot=(-6, 0, 0), pivot=(0, 0, 5))
    g = k.group("chest", (0, 13, -4.5)); k.box(g, (-6, -6.5, -4.5), (12, 13, 9)); q = k.bone("chestx", g); mirror(k, q, (4.6, -2, -4), (4, 9, 8), rot=(0, 0, 14), pivot=(6, 3, 0)); k.box(q, (-5, 4.4, -4), (10, 4, 8), rot=(8, 0, 0), pivot=(0, 6, 0)); pec = lambda c: (c.tone + 0.6 + 0.6 * (c.fy == c.fh - 1), A); mirror(k, q, (0.3, -1, -5.6), (5, 5, 2), mat=pec, rot=(0, -6, 3), pivot=(3, 2, -4)); shag(k, q, 8.6, 3, -4, 8, 10, 643, 12); mane(k, q, (-5, 4, 4.8), 10, 10, 646)
    g = k.group("neck", (0, 21, -7.5)); k.box(g, (-3, -4.5, -3), (6, 9, 6)); q = k.bone("neckx", g); k.box(q, (-4, -5, -2), (8, 5, 6)); mane(k, q, (-3.5, 4, 3.2), 7, 9, 647)
    man_head(k, (0, 25.5, -10.5), 5, False); k.finish(glow=True); grain("kit_home_walker")


def kit_home_bounder():
    """A bounder: a pear of a body, all haunch below and slight above, a pale bib and pouch, a deer's face, ears as long as the
    head and a tail as thick as a leg to lean on."""
    k = Kit("home_bounder", hide("saddle", "fur", 0.26, 65)); t = tails(k, ((8, 8, 5), (6, 6, 5), (5, 5, 5)), 8, 8); b = k.bone("t2x", t[2])
    for a in (0, 90): k.plane(b, (0, -3, 0), (0, 6, 9), quills(9, 6, [(0, 3, 12, 8, 3, -14), (0, 3, -12, 8, 3, 14)], tip="d", at=0.4), FR, rot=(0, 0, a) if a else None, pivot=(0, 0, 0) if a else None)
    g = k.group("hips", (0, 9, 3.5)); k.box(g, (-7, -7, -4), (14, 13, 8)); k.box(g, (-6, -6, 3), (12, 11, 2)); q = k.bone("hipx", g); k.box(q, (-5, 4, -4), (10, 4, 9), rot=(-10, 0, 0), pivot=(0, 6, -4)); mirror(k, q, (5, -8, -4), (5, 13, 9), rot=(0, 0, 8), pivot=(7, 0, 0)); k.box(q, (-4.5, -8.4, -4.6), (9, 3, 8), "belly"); mane(k, q, (-5, 0, 5.2), 10, 9, 650, rot=(-8, 0, 0), pivot=(0, 0, 5))
    g = k.group("chest", (0, 10.5, -4)); k.box(g, (-5.5, -6, -4), (11, 12, 8)); q = k.bone("chestx", g); k.box(q, (-4, -6.6, -5.4), (8, 11, 4), "belly", rot=(-6, 0, 0), pivot=(0, 0, -4)); k.box(q, (-4, 4, -4), (8, 4, 8), rot=(8, 0, 0), pivot=(0, 6, 0)); mirror(k, q, (4, -5, -3.6), (3, 10, 7), rot=(0, 0, 9), pivot=(5, 0, 0)); mane(k, q, (-3.5, -3, -5.8), 7, 7, 651, rot=(-6, 0, 0), pivot=(0, 0, -4))
    g = k.group("neck", (0, 12, -8.5)); k.box(g, (-4, -4.5, -2), (8, 9, 4)); q = k.bone("neckx", g); shag(k, q, 4.4, 3, -2.4, 6, 8, 652, 14)
    g, q = skull(k, (0, 13.5, -12), "grazer"); ear(k, q, (2.6, 4, 2.4), 4, 13, 16); sheet(k, q, 0, 4, -3, 9, 5, [(0, 0, 50, 5, 3, -40), (2, 0, 40, 6, 3, -40)], tip="d"); k.finish(glow=True); grain("kit_home_bounder")


def kit_home_otter():
    """A river runner: a long rope of a body that humps at the loin, a pale throat, a rudder of a tail, and a broad flat head all
    whiskers and small ears."""
    k = Kit("home_otter", hide("saddle", "fur", 0.32, 66)); t = tails(k, ((7, 6, 8), (6, 5, 8), (4, 3, 8)), 6.5, 18); k.box(k.bone("t0x", t[0]), (-3, -3.6, -4.6), (6, 7, 6)); k.plane(k.bone("t2x", t[2]), (-2.5, 0, 0), (5, 0, 9), ["bbbbb", "bbmbb", "bbmbb", "bbmbb", "ebmbe", "ebmbe", ".emb.", ".ebe.", "..e.."], FR)
    g = k.group("hips", (0, 7, 9)); k.box(g, (-4.5, -3.6, -8.5), (9, 8, 9)); k.box(g, (-5, -4.6, 0), (10, 10, 8.5)); q = k.bone("hipx", g); k.box(q, (-3, 4, -8), (6, 3, 15), rot=(4, 0, 0), pivot=(0, 5, 0)); mirror(k, q, (3.4, -4.4, -2), (3, 8, 9), rot=(0, 0, 10), pivot=(5, 0, 0))
    g = k.group("chest", (0, 6.5, -7.5)); k.box(g, (-5, -5, -8.5), (10, 10, 10)); k.box(g, (-4.5, -4.6, 1), (9, 9, 7.5)); q = k.bone("chestx", g); mirror(k, q, (3.6, -4.6, -7), (3, 8, 9), rot=(0, 0, 11), pivot=(5, 0, 0)); k.box(q, (-3, 3.4, -8), (6, 3, 13), rot=(3, 0, 0), pivot=(0, 5, 0)); k.box(q, (-3.5, -6, -9), (7, 5, 12), "belly", rot=(-4, 0, 0), pivot=(0, -4, -8)); mane(k, q, (-3, -3, -9.2), 6, 6, 660)
    g = k.group("neck", (0, 6.5, -18)); k.box(g, (-4.5, -4.4, -4), (9, 9, 8)); q = k.bone("neckx", g); k.box(q, (-3.5, -5, -4), (7, 4, 8), "belly"); shag(k, q, 4.9, 2, -3, 7, 7, 661, 14)
    g = k.group("head", (0, 7, -24)); k.box(g, (-5.5, -4, -2), (11, 8, 7)); k.box(g, (-4.5, -3.8, -4.4), (9, 7, 4)); q = k.bone("brow", g); k.box(q, (-3.5, 1.6, -4.4), (7, 3, 8), rot=(-16, 0, 0), pivot=(0, 4, -3)); ex, ey, ez, tt = 4.2, 1.2, -3, 46
    for s in (1, -1):
        k.box(q, (s * ex - 3, ey - 2, ez - 0.1), (6, 4, 2), mat=lambda c: ramp(DARK, 4), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez)); k.box(q, (s * ex - 3, ey + 1.6, ez - 0.4), (6, 2, 3), rot=(0, -s * tt, -s * 5), pivot=(s * ex, ey, ez)); k.box(q, (s * 4.4 - 2, -4.8, -4.4), (4, 4, 6), "belly", rot=(0, 0, s * 8), pivot=(s * 5, 0, 0))
        k.plane(k.bone("barbel" + "lr"[s > 0], q, pivot=(s * 6, -2.4, -3), rot=(0, s * 62, 0)), (s * 6, -5.4, -3), (0, 6, 10), ["......hh..", "..hhhh....", "hh........", "hhhhhhhhh.", "hh........", "..hhhhh..."], {**FR, "h": ramp(BONE, 0.6)})
        e = k.bone("ear_" + "lr"[s > 0], q, pivot=(s * 5, 3, 2), rot=(0, -s * 24, -s * 34)); k.box(e, (s * 5 - 1.5, 2.4, 1), (3, 3, 2))
    k.eye((0, -3.6, -4.2), name="at_mouth"); eyes_at(k, ex, ey, ez, tt); k.finish(glow=True); grain("kit_home_otter")


ALL = [kit_home_hopper, kit_home_sabrecat, kit_home_ape, kit_home_walker, kit_home_bounder, kit_home_otter]
