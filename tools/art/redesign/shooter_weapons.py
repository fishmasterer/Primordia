"""The 36 pieces crafted shooters are made of (docs/weapon-parts.md): darts, muzzles, barrels and sacs, one folder each (weapon_<piece>).
The game puts four together (core/look/WeaponLook), all running forward along -Z. The same art goes on a mouth, where -Z is away from the
face, and on a back, where +Y is away from the body: so nothing but the lower jaw, which a back hides, is under y = 0.

- a barrel stands on socket, with the lower jaw on jaw and the tube on spout, and ends in an empty bone, end, at the front of its bore;
- muzzles and darts are drawn with that end at their own origin, on spout; the darts sit on dart_1, ready to leave;
- sacs sit on sac, at both sides of the socket and behind it.

Run: python3 tools/art/redesign/shooter_weapons.py
"""
from kit import *
from weapons import metal

BORE = 2  # the height of the bore over the socket


def pairs(xs): return [(s * x, s) for x in xs for s in (-1, 1)]


# ------------------------------------------------------------------------------------------------ barrels

def tube(p, ln, w=3, h=3, paint=None):
    """The mount, the jaw under it and a tube that ends ln in front."""
    p.box("socket", [-3, 0, -3.5], [6, 4, 5], sh(BASE))
    p.bone("jaw", parent="socket", pivot=(0, 0, 1))
    p.box("jaw", [-2.5, -2, -3.5], [5, 2, 4.5], sh(ACCENT))
    p.bone("spout", parent="socket", pivot=(0, 1.5, -2))
    p.box("spout", [-w / 2, BORE - h / 2, -ln], [w, h, ln - 2.5], paint or under(BASE, ACCENT))
    p.bone("end", parent="spout", pivot=(0, BORE, -ln))


def band(p, z, t, r=2, d=1): p.box("spout", [-r, BORE - r, z], [2 * r, 2 * r, d], metal(t))


def short_barrel(p, t): tube(p, 6)


def reed_barrel(p, t):
    tube(p, 7.5, 2.6, 2.6, rings(ACCENT, DETAIL, 2))
    p.box("spout", [-1.8, BORE - 1.8, -5], [3.6, 3.6, 1], hornroot(False))


def slim_barrel(p, t):
    tube(p, 8, 2, 2, hornmid())
    band(p, -5, t, 1.5)


def stout_barrel(p, t):
    tube(p, 7.5, 4, 4)
    band(p, -6.5, t, 2.5)
    band(p, -4.4, t, 2.5)


def braced_barrel(p, t):
    tube(p, 8.5, 3, 3)
    for x, _ in pairs([1.8]):
        p.box("spout", [x - .5, BORE - .5, -8], [1, 1, 5.5], metal(t))
    p.box("spout", [-.5, BORE + 1.4, -8], [1, 1, 5.5], metal(t))


def long_barrel(p, t):
    tube(p, 10.5, 2.4, 2.4, hornmid())
    for z in (-9, -6, -4):
        band(p, z, t, 1.7)


def hollow_barrel(p, t):
    tube(p, 9.5, 2, 2, dark(DETAIL))
    for x, _ in pairs([1.4]):
        for y in (BORE - 1.9, BORE + .9):
            p.box("spout", [x - .5, y, -9.5], [1, 1, 7], metal(t))
    band(p, -6.2, t, 2)


def great_barrel(p, t):
    tube(p, 11.5, 4, 4)
    for z in (-10.8, -7.6, -4.6):
        band(p, z, t, 2.6, 1.2)
    p.box("spout", [-1, BORE + 1.8, -10], [2, 1, 7], metal(t))


# ------------------------------------------------------------------------------------------------ muzzles, round the end of the bore

def ring(p, r, z, d, paint, thick=1):
    """Four sides of a square ring, r from the middle to its outside."""
    for s in (-1, 1):
        p.box("spout", [-r, r - thick if s > 0 else -r, z], [2 * r, thick, d], paint)
        p.box("spout", [r - thick if s > 0 else -r, -r + thick, z], [thick, 2 * (r - thick), d], paint)


def plain_muzzle(p, t): ring(p, 2, -.4, 1.2, sh(ACCENT))


def wrapped_muzzle(p, t):
    ring(p, 2.1, -.4, 1, rings(ACCENT, DETAIL, 2))
    ring(p, 2.3, 1.2, 1, rings(ACCENT, DETAIL, 2))


def ring_muzzle(p, t): ring(p, 2.4, -.8, 1.4, metal(t))


def ridge_muzzle(p, t):
    ring(p, 2.4, -.6, 1.4, metal(t))
    p.box("spout", [-.5, 2, -.8], [1, 2, 3], hornmid())


def flared_muzzle(p, t):
    ring(p, 2.2, .4, 1.2, metal(t))
    ring(p, 3, -1, 1.4, metal(t))


def plate_muzzle(p, t):
    ring(p, 3, -.8, 2.6, metal(t), 1.2)
    for x, _ in pairs([3.2]):
        p.box("spout", [x - .5, -1, -.4], [1, 2, 1.6], hornmid())


def cage_muzzle(p, t):
    ring(p, 2.8, -2.4, 1, metal(t))
    ring(p, 2.6, .4, 1.2, metal(t))
    for x, _ in pairs([2.2]):
        for y in (-2.7, 1.7):
            p.box("spout", [x - .5, y, -1.6], [1, 1, 2.4], metal(t))


def crown_muzzle(p, t):
    ring(p, 3, -.6, 2, metal(t))
    for x, s in pairs([2.6]):
        for y in (-2.6, 2.6):
            p.box("spout", [x - .5, y - .5, -3], [1, 1, 3], hornmid(), rotation=[12 if y > 0 else -12, -s * 12, 0], pivot=[x, y, 0])


# ------------------------------------------------------------------------------------------------ sacs

def sacs(p, y, z, size, paint):
    for s in (-1, 1):
        p.box("sac", [2.8 if s > 0 else -2.8 - size[0], y, z], size, paint)


def plain_sac(p, t): sacs(p, .4, -2, [1.4, 2.4, 3], sh(DETAIL))


def small_sac(p, t): sacs(p, .2, -2.4, [2, 3, 3.4], sh(DETAIL))


def ribbed_sac(p, t):
    sacs(p, .2, -2.6, [2, 3, 4], sh(DETAIL))
    for z in (-2, 0):
        sacs(p, 0, z, [2.4, 3.4, 1], metal(t))


def round_sac(p, t):
    sacs(p, 0, -3, [2.6, 4, 4.6], sh(DETAIL))
    sacs(p, .8, -2, [3.4, 2.4, 2.6], sh(DETAIL))


def hooked_sac(p, t):
    sacs(p, 0, -3, [2.6, 4, 4.6], sh(DETAIL))
    for x, s in pairs([4.4]):
        p.box("sac", [x - .5, 3, -2.4], [1, 3, 1.2], metal(t), rotation=[-20, 0, -s * 18], pivot=[x, 3, -2])


def heavy_sac(p, t):
    sacs(p, 0, -3.2, [3.2, 4.6, 5], sh(DETAIL))
    sacs(p, 1.4, -3.6, [3.6, 1.4, 5.8], metal(t))


def twin_sac(p, t):
    sacs(p, 0, -3.4, [3, 4, 3], sh(DETAIL))
    sacs(p, .4, .2, [3.4, 4.4, 3.4], sh(DETAIL))
    sacs(p, 1.2, -.9, [3, 2, 1.4], metal(t))


def great_sac(p, t):
    sacs(p, 0, -3.4, [3.8, 5.4, 6.4], sh(DETAIL))
    p.box("sac", [-3, 4, -2.6], [6, 2.4, 4.6], sh(DETAIL))
    for z in (-2.4, .8):
        sacs(p, -.2, z, [4.2, 5.8, 1], metal(t))
        p.box("sac", [-3.2, 4, z], [6.4, 2.8, 1], metal(t))


# ------------------------------------------------------------------------------------------------ darts, waiting in the bore

def spike(p, x, y, ln, t, turn=0, w=1):
    p.box("dart_1", [x - w / 2, y - w / 2, -ln], [w, w, ln + 1], metal(t), rotation=[0, turn, 0], pivot=[x, y, 0])


def splinters(p, t):
    for x, turn in ((-.9, 10), (0, 0), (.9, -10)):
        spike(p, x, 0 if x else .6, 2.4, t, turn)


def shard_fan(p, t):
    for x, turn in ((-1.2, 16), (-.4, 5), (.4, -5), (1.2, -16)):
        spike(p, x, .5 if abs(x) < 1 else -.4, 3.2, t, turn)


def razor_fan(p, t):
    for x, turn in ((-1.4, 22), (-.5, 7), (.5, -7), (1.4, -22)):
        p.box("dart_1", [x - .5, -1, -4], [1, 2, 5], metal(t), rotation=[0, turn, 0], pivot=[x, 0, 0])


def blade_storm(p, t):
    for x, y, turn in ((-1.5, -.6, 28), (-.8, .8, 13), (0, -.2, 0), (.8, .8, -13), (1.5, -.6, -28)):
        p.box("dart_1", [x - .5, y - 1, -5], [1, 2, 6], metal(t), rotation=[0, turn, 0], pivot=[x, y, 0])


def thorn_dart(p, t):
    p.box("dart_1", [-1, -1, -1], [2, 2, 2], hornroot(False))
    spike(p, 0, 0, 3.6, t)


def barbed_dart(p, t):
    p.box("dart_1", [-1, -1, -2.6], [2, 2, 3.6], metal(t))
    spike(p, 0, 0, 5, t)
    for x, s in pairs([1.2]):
        p.box("dart_1", [x - .5, -.5, -2.8], [1, 1, 2.2], hornmid(), rotation=[0, -s * 28, 0], pivot=[x, 0, -2.6])


def long_dart(p, t):
    p.box("dart_1", [-1, -1, -4], [2, 2, 5], hornmid())
    spike(p, 0, 0, 7.4, t, 0, 1.2)
    p.box("dart_1", [-1.4, -1.4, -4.6], [2.8, 2.8, 1], metal(t))


def harpoon(p, t):
    p.box("dart_1", [-1, -1, -5], [2, 2, 6], metal(t))
    p.box("dart_1", [-1.6, -1, -6.4], [3.2, 2, 2], metal(t))
    spike(p, 0, 0, 8.6, t, 0, 1.2)
    for x, s in pairs([1.8]):
        p.box("dart_1", [x - .5, -.5, -5.6], [1, 1, 3.2], hornmid(), rotation=[0, -s * 24, 0], pivot=[x, 0, -5.6])


def lump(p, r, paint): p.box("dart_1", [-r, -r, -2 * r + 1], [2 * r, 2 * r, 2 * r], paint)


def pellet(p, t): lump(p, 1.4, hornroot(False))


def knuckle_shot(p, t):
    lump(p, 1.7, metal(t))
    p.box("dart_1", [-1, -1, -3.2], [2, 2, 1.4], hornmid())


def ram_shot(p, t):
    lump(p, 2, metal(t))
    p.box("dart_1", [-1.2, -1.2, -4.2], [2.4, 2.4, 1.6], metal(t))
    for x, _ in pairs([2]):
        p.box("dart_1", [x - .5, -.5, -2], [1, 1, 1.6], hornmid())


def wrecker(p, t):
    lump(p, 2.4, metal(t))
    for ax in ((-.6, 2.2, -2.2), (-.6, -3.4, -2.2)):
        p.box("dart_1", ax, [1.2, 1.2, 1.2], hornmid())
    for x, _ in pairs([2.8]):
        p.box("dart_1", [x - .6, -.6, -2.2], [1.2, 1.2, 1.2], hornmid())
    p.box("dart_1", [-.6, -.6, -5], [1.2, 1.2, 1.6], hornmid())


DARTS = [(splinters, 1), (shard_fan, 2), (razor_fan, 3), (blade_storm, 4), (thorn_dart, 1), (barbed_dart, 2), (long_dart, 3), (harpoon, 4),
         (pellet, 1), (knuckle_shot, 2), (ram_shot, 3), (wrecker, 4)]
MUZZLES = [(plain_muzzle, 1), (wrapped_muzzle, 1), (ring_muzzle, 2), (ridge_muzzle, 2), (flared_muzzle, 3), (plate_muzzle, 3), (cage_muzzle, 4), (crown_muzzle, 4)]
BARRELS = [(short_barrel, 1), (reed_barrel, 1), (slim_barrel, 2), (stout_barrel, 2), (braced_barrel, 3), (long_barrel, 3), (hollow_barrel, 4), (great_barrel, 4)]
SACS = [(plain_sac, 1), (small_sac, 1), (ribbed_sac, 2), (round_sac, 2), (hooked_sac, 3), (heavy_sac, 3), (twin_sac, 4), (great_sac, 4)]


def dart(p):
    p.bone("dart_0", parent="spout")
    p.bone("dart_1", parent="dart_0")


def main():
    for pieces, before in ((DARTS, dart), (MUZZLES, lambda p: p.bone("spout", parent="socket", pivot=(0, 0, 0))), (BARRELS, lambda p: None), (SACS, lambda p: p.bone("sac", parent="socket", pivot=(0, 0, 0)))):
        for draw, tier in pieces:
            p = Part("weapon_" + draw.__name__)
            before(p)
            draw(p, tier)
            p.build(16)


if __name__ == "__main__":
    main()
