"""The 36 pieces crafted jaws are made of (docs/weapon-parts.md): teeth, brow guards, jaw bones and hinges, one folder each (weapon_<piece>).
The game puts four together (core/look/WeaponLook), all running forward along -Z from the face:

- a jaw bone is the upper jaw on socket and the lower on jaw, as in every mouth, and ends in an empty bone, lip, at the front;
- teeth are drawn with that front at their own z = 0 and stand behind it, on teeth_up and, for the lower ones, teeth_low, which hangs on jaw;
- a brow guard sits on socket above the eyes' side of the snout;
- a hinge sits on jaw, on both cheeks.

Run: python3 tools/art/redesign/jaw_weapons.py
"""
from kit import *
from weapons import edged, metal

HINGE = (0, 0, 2)
OPEN = [-14, 0, 0]


def jaw_bone(p): p.bone("jaw", parent="socket", pivot=HINGE, rotation=OPEN)


# ------------------------------------------------------------------------------------------------ jaw bones

def jaws(p, ln, deep=2, high=3):
    """Both jaws, ln long, the upper high and the lower deep."""
    p.box("socket", [-3.5, 0, -3], [7, 5, 6], sh(BASE))
    p.box("socket", [-3, .4, -ln], [6, high, ln - 2], under(BASE, ACCENT))
    jaw_bone(p)
    p.box("jaw", [-3, -.6 - deep, -ln + .5], [6, deep, ln + 1.5], sh(ACCENT))
    p.box("jaw", [-2, -.7, -ln + 1.5], [4, .5, ln - 1.5], flat(MOUTH))
    p.bone("lip", parent="socket", pivot=(0, 0, -ln))


def rail(p, ln, y, h, t, x=3.2):
    """A strip of metal along each side of the lower jaw."""
    for s in (-1, 1):
        p.box("jaw", [s * x - .5, y, -ln + 1.5], [1, h, ln - 2], metal(t))


def short_jaw(p, t): jaws(p, 6)


def broad_jaw(p, t):
    jaws(p, 7, 3)
    p.box("jaw", [-3.5, -3, -6], [7, 1, 3], hornroot(False))


def slim_jaw(p, t):
    jaws(p, 7, 2, 2)
    p.box("jaw", [-1, -3.2, -6], [2, 1, 6], metal(t))


def stout_jaw(p, t):
    jaws(p, 8, 3)
    rail(p, 8, -3, 1.5, t)


def braced_jaw(p, t):
    jaws(p, 8, 2)
    rail(p, 8, -2.2, 1, t)
    p.box("socket", [-.5, 3, -7.5], [1, 1.2, 6], metal(t))
    p.box("jaw", [-3.6, -3, -4], [7.2, 1, 1.5], metal(t))


def long_jaw(p, t):
    jaws(p, 10, 2)
    for z in (-8.5, -5):
        p.box("jaw", [-3.4, -3, z], [6.8, 1.6, 1], metal(t))


def hollow_jaw(p, t):
    jaws(p, 9, 1, 2)
    for z in (-7.5, -5, -2.5):
        for s in (-1, 1):
            p.box("jaw", [s * 2.8 - .5, -3, z], [1, 2.6, 1], metal(t))
    p.box("jaw", [-2.4, -3.6, -8], [4.8, 1, 7], metal(t))


def great_jaw(p, t):
    jaws(p, 10, 3, 4)
    rail(p, 10, -3.8, 2, t)
    p.box("jaw", [-3, -4.4, -9], [6, 1, 8], metal(t))
    p.box("socket", [-1, 4, -9], [2, 1.2, 7], metal(t))


# ------------------------------------------------------------------------------------------------ hinges, on the cheeks

def cheeks(p, y, z, size, paint, x=3.3):
    for s in (-1, 1):
        p.box("jaw", [x if s > 0 else -x - size[0], y, z], size, paint)


def plain_hinge(p, t): cheeks(p, -1.5, 0, [1, 3, 3], sh(ACCENT))


def stub_hinge(p, t): cheeks(p, -1, .5, [1, 2, 2], hornmid())


def thorn_hinge(p, t):
    cheeks(p, -1, 0, [1, 2, 3], hornmid())
    for s in (-1, 1):
        p.box("jaw", [3.8 if s > 0 else -6.8, -.5, 1], [3, 1, 1], metal(t), rotation=[0, s * 28, 0], pivot=[s * 3.8, 0, 1.5])


def disc_hinge(p, t): cheeks(p, -2, 0, [1, 4, 4], metal(t))


def hook_hinge(p, t):
    cheeks(p, -1.5, 0, [1, 3, 3], hornmid())
    for s in (-1, 1):
        p.box("jaw", [s * 4.2 - .5, 1, 1], [1, 4, 1.4], metal(t), rotation=[-24, 0, 0], pivot=[0, 1, 1.5])
        p.box("jaw", [s * 4.2 - .5, 4.2, 2.4], [1, 1, 2.4], metal(t))


def weight_hinge(p, t):
    cheeks(p, -2, -.5, [2, 4, 4], metal(t))
    cheeks(p, -3, .5, [1.4, 1, 2], hornmid())


def twin_hinge(p, t):
    cheeks(p, -2, 0, [1, 4, 4], hornmid())
    for y in (-1.8, .8):
        cheeks(p, y, -1.5, [1.8, 1, 5], metal(t))


def anvil_hinge(p, t):
    cheeks(p, -2.5, -1, [2, 5, 5], metal(t))
    cheeks(p, 2.5, -.5, [2.6, 1, 4], metal(t), 2.9)
    cheeks(p, -1, .5, [2.6, 2, 2], hornmid())


# ------------------------------------------------------------------------------------------------ brow guards

def brow(p, y, z, size, paint, rx=-7): p.box("socket", [-size[0] / 2, y, z], size, paint, rotation=[rx, 0, 0], pivot=[0, y, z + size[2]])


def plain_brow(p, t): brow(p, 4.4, -3.6, [6, 1, 4], sh(ACCENT))


def wrapped_brow(p, t):
    brow(p, 4.4, -3.4, [7.4, 1.2, 3], rings(ACCENT, DETAIL, 2))


def ridge_brow(p, t):
    brow(p, 4.4, -4, [7.6, 1, 4], hornroot(False))
    brow(p, 5.3, -4.4, [2, 1, 5], metal(t))


def horn_brow(p, t):
    brow(p, 4.4, -4, [7.6, 1.4, 3], metal(t))


def spiked_brow(p, t):
    brow(p, 4.4, -4, [7.4, 1.2, 4], hornroot(False))
    for x in (-2.6, 0, 2.6):
        p.box("socket", [x - .5, 5, -5.5], [1, 1, 3], metal(t), rotation=[22, 0, 0], pivot=[x, 5.5, -3])


def plate_brow(p, t):
    brow(p, 4.2, -4.6, [8, 1.4, 5], metal(t))
    for s in (-1, 1):
        p.box("socket", [3.4 if s > 0 else -4.4, 1.6, -3.6], [1, 3, 3.4], metal(t))


def cage_brow(p, t):
    brow(p, 4.4, -4, [7.4, 1.2, 4], metal(t))
    for x in (-2.8, 0, 2.8):
        p.box("socket", [x - .5, 3.6, -8], [1, 1, 5], metal(t))


def crown_brow(p, t):
    brow(p, 4.2, -4.4, [8, 1.6, 4.6], metal(t))
    for x, h in ((-3, 2.4), (-1, 3.4), (1, 3.4), (3, 2.4)):
        p.box("socket", [x - .5, 5.2, -3.4], [1, h, 1], metal(t), rotation=[14, 0, 0], pivot=[x, 5.2, -3])


# ------------------------------------------------------------------------------------------------ teeth

def tooth(p, x, z, ln, w, t, up=True, rx=0, rz=0, root=True):
    """One tooth of either jaw: a root of horn, a point of the tier's material."""
    bone, y = ("teeth_up", .6) if up else ("teeth_low", -.8)
    d = -1 if up else 1
    turn, at = [rx, 0, rz], [x, y, z]

    def part(off, length, width, paint):
        a, b = y + d * off, y + d * (off + length)
        p.box(bone, [x - width / 2, min(a, b), z - width / 2], [width, length, width], paint, rotation=turn, pivot=at)
    if root:
        part(-.6, 2, w + .7, hornmid())
    # A box under a pixel in any direction has sides with nothing painted on them.
    body = max(1, round(ln * .7))
    part(.9, body, max(1, w), metal(t))
    part(.8 + body, max(1, ln - body), 1, metal(t))


def pairs(xs): return [(s * x, s) for x in xs for s in (-1, 1)]


def nippers(p, t):
    for x, _ in pairs([.7, 2.1]):
        p.box("teeth_up", [x - .65, -1.6, -.4], [1.3, 2.4, 1], metal(t))
        p.box("teeth_low", [x - .65, -1, 1], [1.3, 1.6, 1], metal(t))


def shears(p, t):
    for x, s in pairs([2.8]):
        p.box("teeth_up", [x - .5, -2.2, 0], [1, 2.9, 4.6], edged(t))
        p.box("teeth_up", [x - .5, -3.1, .6], [1, 1, 3], metal(t))
        p.box("teeth_low", [x - s * 1.1 - .5, -.8, .8], [1, 2, 4], metal(t))


def sabres(p, t):
    for x, s in pairs([2.8]):
        name = "l" if s < 0 else "r"
        chain(p, f"teeth_{name}", "teeth_up", (x, .8, 1.2), [(3, 2, 2.4, [14, 0, s * 5]), (4, 1.4, 2, [-12, 0, 0]), (3, 1, 1.2, [-14, 0, 0])],
              lambda i, n: hornmid() if i == 0 else metal(t), sign=-1)
    for x, _ in pairs([1]):
        tooth(p, x, 1, 2, 1.2, t, False)


def guillotine(p, t):
    p.box("teeth_up", [-3.8, .2, -1.6], [7.6, 2, 2], hornmid())
    p.box("teeth_up", [-3.4, -3.4, -1.2], [6.8, 4, 1], metal(t))
    for x, _ in pairs([3.2]):
        p.box("teeth_up", [x - .5, -3, -.6], [1, 3.6, 5], edged(t))
    p.box("teeth_low", [-2.8, -.9, .2], [5.6, 1.6, 1], metal(t))


def needle_teeth(p, t):
    for i, ln in enumerate((3.4, 2.7, 2.1)):
        for x, _ in pairs([2.6]):
            tooth(p, x, .6 + 1.7 * i, ln, 1.3, t)
    for x, _ in pairs([1.4]):
        tooth(p, x, .8, 2.4, 1.3, t, False)


def fangs(p, t):
    for x, s in pairs([2.5]):
        tooth(p, x, .7, 4, 1.3, t, rz=s * 4)
        tooth(p, x, 3.4, 1.8, 1, t)
        tooth(p, x - s, 1.6, 2.4, 1, t, False)


def long_fangs(p, t):
    for x, s in pairs([2.7]):
        tooth(p, x, .8, 6.6, 1.5, t, rx=-8, rz=s * 5)
        tooth(p, x - s * 1.4, 1.2, 3.6, 1.1, t, False)
        tooth(p, x, 3.6, 2.4, 1, t)


def war_tusks(p, t):
    """Two tusks that sweep out of the lower jaw and up beside the snout."""
    for x, s in pairs([3.6]):
        name = "l" if s < 0 else "r"
        parent, z, at = "teeth_low", 3.5, -1.4
        for i, (ln, w, rx, ry) in enumerate(((5, 2.4, 12, -s * 20), (5, 1.9, 30, s * 8), (4, 1.2, 26, s * 6))):
            b = p.bone(f"teeth_t{name}{i}", parent=parent, pivot=(x, at, z), rotation=[rx, ry, 0])
            p.box(b, [x - w / 2, at - w / 2, z - ln], [w, w, ln], hornroot() if i == 0 else metal(t))
            parent, z = b, z - ln + .5
    for x, s in pairs([1.8]):
        tooth(p, x, .8, 3.6, 1.2, t)


def molars(p, n, k, t, drop=1.4):
    """Rows of flat teeth down both sides, of metal above and horn below."""
    for x, _ in pairs([2.9 - k / 2]):
        for i in range(n):
            p.box("teeth_up", [x - k / 2, .6 - drop, .2 + i * (k + .25)], [k, drop, k], metal(t))
            p.box("teeth_low", [x - k / 2, -.9, .4 + i * (k + .25)], [k, 1.2, k], hornmid())


def grinders(p, t): molars(p, 3, 1.5, t, 1.3)


def crackers(p, t):
    molars(p, 2, 1.9, t, 1.6)
    p.box("teeth_up", [-1.6, -1.6, -.6], [3.2, 2.4, 1.6], metal(t))
    p.box("teeth_low", [-1.6, -1, .2], [3.2, 1.4, 1.4], hornmid())


def anvil_jaw(p, t):
    molars(p, 2, 2, t, 1.6)
    p.box("teeth_up", [-2.6, -1.8, -1.2], [5.2, 4, 2.6], metal(t))
    p.box("teeth_low", [-3, -3, -.8], [6, 3.2, 2.2], metal(t))


def vice(p, t):
    molars(p, 1, 2.2, t, 1.6)
    p.box("teeth_up", [-3.8, -1.6, -2.4], [7.6, 4.4, 3.6], metal(t))
    p.box("teeth_up", [-2.4, 2.4, -2], [4.8, 1, 2.6], hornmid())
    p.box("teeth_low", [-4.2, -4, -2.2], [8.4, 3.6, 4], metal(t))
    for x, _ in pairs([2.4]):
        p.box("teeth_low", [x - .8, -.6, -1.6], [1.6, 1, 1.6], hornmid())


TEETH = [(nippers, 1), (shears, 2), (sabres, 3), (guillotine, 4), (needle_teeth, 1), (fangs, 2), (long_fangs, 3), (war_tusks, 4),
         (grinders, 1), (crackers, 2), (anvil_jaw, 3), (vice, 4)]
BROWS = [(plain_brow, 1), (wrapped_brow, 1), (ridge_brow, 2), (horn_brow, 2), (spiked_brow, 3), (plate_brow, 3), (cage_brow, 4), (crown_brow, 4)]
BONES = [(short_jaw, 1), (broad_jaw, 1), (slim_jaw, 2), (stout_jaw, 2), (braced_jaw, 3), (long_jaw, 3), (hollow_jaw, 4), (great_jaw, 4)]
HINGES = [(plain_hinge, 1), (stub_hinge, 1), (thorn_hinge, 2), (disc_hinge, 2), (hook_hinge, 3), (weight_hinge, 3), (twin_hinge, 4), (anvil_hinge, 4)]


def teeth(p):
    jaw_bone(p)
    p.bone("teeth_0", parent="socket")
    p.bone("teeth_up", parent="teeth_0")
    p.bone("teeth_low", parent="jaw")


def main():
    for pieces, before in ((TEETH, teeth), (BROWS, lambda p: None), (BONES, lambda p: None), (HINGES, jaw_bone)):
        for draw, tier in pieces:
            p = Part("weapon_" + draw.__name__)
            before(p)
            draw(p, tier)
            p.build(16)


if __name__ == "__main__":
    main()
