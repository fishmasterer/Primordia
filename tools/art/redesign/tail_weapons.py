"""The 36 pieces crafted tails are made of (docs/weapon-parts.md): tips, collars, tail bones and roots, one folder each (weapon_<piece>).
The game puts four together (core/look/WeaponLook), all running back along -Z:

- the tail bones begin at the body on the tail_end bone every tail part has, as ext0, ext1 and so on, and end in an empty bone, collar;
- a root sits on ext0, close to the body;
- a collar is drawn round the end of the tail bones, its own z = 0, and always ends at z = -2;
- a tip starts there, on tip_0 and bones named tip_ that hang on it.

Run: python3 tools/art/redesign/tail_weapons.py
"""
from kit import *
from weapons import edged, metal

START, TIP = 2.5, -2


# ------------------------------------------------------------------------------------------------ tail bones

def tail(p, segs, hide):
    """Boxes of (length, width, height), each a little smaller, and the collar's bone where they end."""
    p.bone("tail_end")
    n = len(segs)
    last, z = chain_z(p, "ext", "tail_end", (0, 0, START), [(ln, w, h, [-5 if i == 0 else 5, 0, 0]) for i, (ln, w, h) in enumerate(segs)], hide)
    p.bone("collar", parent=last, pivot=(0, 0, z))
    ends, at = [], START
    for ln, _, _ in segs:
        ends.append(at)
        at -= ln - .5
    return ends


def band(p, seg, z, w, h, t, deep=1):
    p.box(f"ext{seg}", [-w / 2 - .5, -h / 2 - .5, z], [w + 1, h + 1, deep], metal(t))


def hide(i, n): return under(BASE, ACCENT) if i == 0 else rings(BASE, ACCENT, 3, 1)


def short_tail(p, t): tail(p, [(5, 4, 4), (4, 3, 3)], hide)


def whip_tail(p, t): tail(p, [(5, 4, 4), (5, 3, 3), (3, 2, 2)], lambda i, n: sh(BASE))


def slim_tail(p, t):
    z = tail(p, [(6, 4, 4), (5, 2, 3), (4, 2, 2)], lambda i, n: sh(BASE))
    band(p, 1, z[1] - 3, 2, 3, t)


def stout_tail(p, t):
    z = tail(p, [(6, 5, 5), (6, 4, 4)], hide)
    band(p, 0, z[0] - 5.5, 5, 5, t)
    band(p, 1, z[1] - 4, 4, 4, t)


def braced_tail(p, t):
    z = tail(p, [(6, 5, 5), (5, 4, 4), (4, 3, 3)], hide)
    for x in (-2.5, 1.5):
        p.box("ext1", [x, -.5, z[1] - 5], [1, 1, 5], metal(t))
    p.box("ext1", [-.5, 1.5, z[1] - 5], [1, 1, 5], metal(t))


def long_tail(p, t):
    z = tail(p, [(6, 5, 5), (6, 4, 4), (5, 3, 3), (4, 3, 2)], hide)
    for i, w in ((1, 4), (2, 3)):
        band(p, i, z[i] - 3.5, w, w, t)


def hollow_tail(p, t):
    z = tail(p, [(6, 4, 4), (6, 2, 2), (5, 2, 2)], lambda i, n: under(BASE, ACCENT) if i == 0 else hornmid())
    for i in (1, 2):
        for x in (-1.5, .5):
            for y in (-1.5, .5):
                p.box(f"ext{i}", [x, y, z[i] - 4.5], [1, 1, 4], metal(t))


def great_tail(p, t):
    z = tail(p, [(6, 5, 5), (7, 5, 5), (6, 4, 4), (4, 4, 4)], hide)
    band(p, 1, z[1] - 4.5, 5, 5, t, 2)
    band(p, 2, z[2] - 4, 4, 4, t, 2)
    p.box("ext1", [-.5, 2, z[1] - 6], [1, 2, 5], metal(t))


# ------------------------------------------------------------------------------------------------ roots, near the body

def sides(p, y, z, size, paint):
    for s in (-1, 1):
        p.box("ext0", [2 if s > 0 else -2 - size[0], y, z], size, paint)


def plain_root(p, t): p.box("ext0", [-1.5, 1.5, -2], [3, 1, 4], sh(ACCENT))


def stub_root(p, t): sides(p, -1, -1, [1, 2, 2], hornmid())


def fin_root(p, t):
    sides(p, -.5, -2, [1, 1, 4], hornmid())
    for s in (-1, 1):
        p.box("ext0", [2.5 if s > 0 else -4.5, -.5, -3], [2, 1, 3], metal(t), rotation=[0, 0, s * -15], pivot=[s * 2.5, 0, 0])


def disc_root(p, t): sides(p, -2, -2, [1, 4, 4], metal(t))


def hook_root(p, t):
    p.box("ext0", [-1, 2, -2], [2, 1, 3], hornmid())
    p.box("ext0", [-.5, 2.5, -2], [1, 3, 1], metal(t), rotation=[-25, 0, 0], pivot=[0, 2.5, -1.5])
    p.box("ext0", [-.5, 4.5, -4.5], [1, 1, 2], metal(t))


def weight_root(p, t):
    sides(p, -1.5, -2, [2, 3, 4], metal(t))
    p.box("ext0", [-2.5, 2, -1], [5, 1, 2], hornmid())


def twin_root(p, t):
    p.box("ext0", [-2.5, 2, -2], [5, 1, 3], hornmid())
    for x in (-2, 1):
        p.box("ext0", [x, 2.5, -3], [1, 3, 2], metal(t), rotation=[-20, 0, 0], pivot=[x, 2.5, -2])
    sides(p, -1, -2, [1, 2, 3], metal(t))


def anvil_root(p, t):
    sides(p, -2, -2.5, [2, 4, 5], metal(t))
    p.box("ext0", [-2, 2, -2.5], [4, 2, 5], metal(t))
    p.box("ext0", [-1, 3.5, -1], [2, 1, 2], hornmid())


# ------------------------------------------------------------------------------------------------ collars

def ring(p, w, z, deep, paint): p.box("collar", [-w / 2, -w / 2, z], [w, w, deep], paint)


def plain_collar(p, t): ring(p, 4, -2, 2.5, sh(ACCENT))


def wrapped_collar(p, t):
    ring(p, 3, -2, 3, rings(BASE, ACCENT, 2))
    ring(p, 4, -1, 1, rings(ACCENT, DETAIL, 2))


def ring_collar(p, t):
    ring(p, 3, -2, 3, sh(BASE))
    ring(p, 5, -1.5, 1, metal(t))


def ridge_collar(p, t):
    ring(p, 4, -2, 3, hornroot(False))
    for x in (-1.5, .5):
        p.box("collar", [x, 1.5, -2], [1, 1.5, 3], metal(t))


def spiked_collar(p, t):
    ring(p, 4, -2, 3, hornroot(False))
    for s in (-1, 1):
        p.box("collar", [1.5 if s > 0 else -4.5, -.5, -1.5], [3, 1, 1], metal(t), rotation=[0, s * -18, 0], pivot=[s * 1.5, 0, -1])
        p.box("collar", [-.5, 1.5 if s > 0 else -4.5, -1.5], [1, 3, 1], metal(t), rotation=[s * 18, 0, 0], pivot=[0, s * 1.5, -1])


def plate_collar(p, t):
    ring(p, 4, -2, 3, hornroot(False))
    ring(p, 6, -1.5, 2, metal(t))


def cage_collar(p, t):
    ring(p, 3, -2, 3, sh(BASE))
    ring(p, 5, .5, 1, metal(t))
    for s in (-1, 1):
        p.box("collar", [1.5 if s > 0 else -2.5, -.5, -4], [1, 1, 5], metal(t))
        p.box("collar", [-.5, 1.5 if s > 0 else -2.5, -4], [1, 1, 5], metal(t))


def crown_collar(p, t):
    ring(p, 5, -2, 3, metal(t))
    for x, y, rx, ry in ((2.5, 0, 0, -28), (-2.5, 0, 0, 28), (0, 2.5, 28, 0), (0, -2.5, -28, 0)):
        p.box("collar", [x - .5, y - .5, -5], [1, 1, 4], metal(t), rotation=[rx, ry, 0], pivot=[x, y, -1.5])


# ------------------------------------------------------------------------------------------------ tips

def blade(p, x, y, parts, t, name, tilt=0, yaw=0, edge=True):
    """Flat boxes of (length, height, turn) one after another, each thinner than the last by a hair so that they never lie in one plane."""
    parent, z = "tip_0", TIP + .5
    for i, (ln, h, turn) in enumerate(parts):
        b = p.bone(f"tip_{name}{i}", parent=parent, pivot=(x, y, z), rotation=[turn + (tilt if i == 0 else 0), yaw if i == 0 else 0, 0])
        th = 1.2 - .08 * i
        p.box(b, [x - th / 2, y - h / 2, z - ln], [th, h, ln], hornmid() if i == 0 else metal(t))
        parent = b
        z -= ln - .6


def spike(p, x, y, parts, t, name, rx=0, ry=0, z=TIP):
    parent, z = "tip_0", z + .5
    for i, (ln, w) in enumerate(parts):
        b = p.bone(f"tip_{name}{i}", parent=parent, pivot=(x, y, z), rotation=[rx, ry, 0] if i == 0 else None)
        p.box(b, [x - w / 2, y - w / 2, z - ln], [w, w, ln], hornmid() if i == 0 else metal(t))
        parent = b
        z -= ln - .3


def lump(p, w, h, z, deep, paint): p.box("tip_0", [-w / 2, -h / 2, TIP - z - deep], [w, h, deep], paint)


def fin_blade(p, t): blade(p, 0, 0, [(4, 3, 8), (5, 5, 10), (4, 3, 14), (2, 1, 14)], t, "a", -10)


def scythe_tail(p, t): blade(p, 0, 0, [(4, 3, -14), (5, 4, -16), (4, 3, -18), (3, 2, -18)], t, "a", 24)


def fantail(p, t):
    for s in (-1, 1):
        blade(p, s * 1.5, 0, [(3, 3, 0), (5, 4, 10), (4, 3, 14), (3, 1, 14)], t, "ab"[s > 0], -8, -s * 30)


def reaper(p, t):
    blade(p, 0, 0, [(4, 4, -18), (6, 6, -16), (5, 5, -22), (4, 3, -24), (3, 2, -22)], t, "a", 34)
    blade(p, 0, -1, [(3, 2, 10), (3, 2, 14)], t, "b", 24)


def sting(p, t): spike(p, 0, 0, [(3, 3), (4, 2), (3, 1)], t, "a", -12)


def barbed_sting(p, t):
    spike(p, 0, 0, [(3, 3), (5, 2), (4, 1)], t, "a", -8)
    for s in (-1, 1):
        p.box("tip_a1", [s * 1 - .5, -.5, TIP - 7], [1, 1, 3], metal(t), rotation=[0, s * -28, 0], pivot=[s, 0, TIP - 7])


def pike(p, t):
    spike(p, 0, 0, [(4, 3), (7, 2), (5, 1)], t, "a", -4)
    p.box("tip_a1", [-2.5, -.5, TIP - 6], [5, 1, 2], metal(t))
    p.box("tip_a1", [-.5, -2.5, TIP - 6], [1, 5, 2], metal(t))


def trident(p, t):
    p.box("tip_0", [-4, -1, TIP - 2], [8, 2, 2], hornroot(False))
    spike(p, 0, 0, [(3, 2), (7, 2), (4, 1)], t, "a", z=TIP - 1.5)
    for s in (-1, 1):
        spike(p, s * 3, 0, [(3, 2), (5, 1), (2, 1)], t, "bc"[s > 0], ry=-s * 8, z=TIP - 1.5)


def tail_knot(p, t):
    lump(p, 5, 5, 0, 5, hornroot(False))
    lump(p, 4, 4, 4.5, 1.5, metal(t))


def tail_mace(p, t):
    lump(p, 5, 5, 0, 6, hornmid())
    lump(p, 7, 2, 1, 4, metal(t))
    lump(p, 2, 7, 1, 4, metal(t))


def maul_tail(p, t):
    lump(p, 7, 6, 0, 7, hornmid())
    lump(p, 8, 7, 2, 2, metal(t))
    lump(p, 5, 4, 6.5, 1.5, metal(t))


def star_mace(p, t):
    lump(p, 7, 7, 1, 7, metal(t))
    for s in (-1, 1):
        p.box("tip_0", [s * 4.2 - 1, -1, TIP - 5.5], [2, 2, 2], hornmid())
        p.box("tip_0", [-1, s * 4.2 - 1, TIP - 5.5], [2, 2, 2], hornmid())
        p.box("tip_0", [s * 5.5 - .5, -.5, TIP - 5], [1, 1, 1], horn())
        p.box("tip_0", [-.5, s * 5.5 - .5, TIP - 5], [1, 1, 1], horn())
    lump(p, 2, 2, 7.5, 2.5, hornmid())


TIPS = [(fin_blade, 1), (scythe_tail, 2), (fantail, 3), (reaper, 4), (sting, 1), (barbed_sting, 2), (pike, 3), (trident, 4),
        (tail_knot, 1), (tail_mace, 2), (maul_tail, 3), (star_mace, 4)]
COLLARS = [(plain_collar, 1), (wrapped_collar, 1), (ring_collar, 2), (ridge_collar, 2), (spiked_collar, 3), (plate_collar, 3), (cage_collar, 4), (crown_collar, 4)]
BONES = [(short_tail, 1), (whip_tail, 1), (slim_tail, 2), (stout_tail, 2), (braced_tail, 3), (long_tail, 3), (hollow_tail, 4), (great_tail, 4)]
ROOTS = [(plain_root, 1), (stub_root, 1), (fin_root, 2), (disc_root, 2), (hook_root, 3), (weight_root, 3), (twin_root, 4), (anvil_root, 4)]


def main():
    for pieces, before in ((TIPS, lambda p: p.bone("tip_0", parent="collar", pivot=(0, 0, TIP))), (COLLARS, lambda p: p.bone("collar")), (BONES, lambda p: None),
                           (ROOTS, lambda p: p.bone("ext0", parent="tail_end", pivot=(0, 0, START), rotation=[-5, 0, 0]))):
        for draw, tier in pieces:
            p = Part("weapon_" + draw.__name__)
            before(p)
            draw(p, tier)
            p.build(16)


if __name__ == "__main__":
    main()
