"""The four blades of a giant's bone (docs/giant-bone.md), one for each family of crafted weapon: claws, a tail's knuckle, fangs and a shot.
They hang on the same bones as every other blade (see weapons.py, tail_weapons.py, jaw_weapons.py and shooter_weapons.py), are pale with dark
tips, and are bound with cord and a red wrap, so a giant's bone is told from any other weapon at a glance.

Run: python3 tools/art/redesign/giant_weapons.py
"""
from kit import *
import jaw_weapons
import shooter_weapons
from tail_weapons import TIP
from weapons import ROOT_Y

IVORY = ((0xF7, 0xF0, 0xDC), (0xDD, 0xD1, 0xB4), (0xA3, 0x94, 0x76))
CORD = ((0xF0, 0xC7, 0x66), (0xC9, 0x98, 0x3C), (0x8A, 0x62, 0x24))
RED = ((0xE0, 0x5A, 0x40), (0xB8, 0x3A, 0x2A), (0x78, 0x22, 0x1C))
DARK = ((0x5A, 0x4C, 0x42), (0x3C, 0x31, 0x2B), (0x24, 0x1D, 0x1A))


def of(ramp, chips=False):
    hi, mid, lo = ramp

    def o(face, x, y, fw, fh):
        if face == "up" or (face != "down" and x == 0):
            return fix(hi)
        if chips and (x * 7 + y * 5) % 11 == 0:
            return fix(lo)
        return fix(lo if face == "down" or y == fh - 1 or x == fw - 1 else mid)
    return sh(BASE, o)


BONE, BOUND, WRAP, HORN = of(IVORY, True), of(CORD), of(RED), of(DARK)


def giant_claws():
    """Three of its claws, as long as the arm that wears them."""
    p = Part("weapon_giant_claws")
    p.bone("hand")
    p.box("hand", [-4.5, ROOT_Y - 1.5, -3], [9, 2, 5], BOUND)
    for i, x in enumerate((-3.2, 0, 3.2)):
        more = 1 if i == 1 else 0
        chain(p, f"grip_{i}_", "hand", (x, ROOT_Y, -1), [(4 + more, 3, 4, [-26, 0, -x * 6]), (4 + more, 2, 4, [26, 0, 0]), (4, 2, 3, [28, 0, 0]), (4, 1, 2, [26, 0, 0]), (2, 1, 1, [20, 0, 0])],
              lambda j, n: BONE if j < 3 else HORN, sign=-1)
    p.clip("grip", 1.0, {f"grip_{i}_0": [(0, [0, 0, 0]), (1.0, [45, 0, 0])] for i in range(3)})
    p.build(16)


def giant_knuckle():
    """The end of its leg bone, with its own spikes set in it."""
    p = Part("weapon_giant_knuckle")
    p.bone("tip_0", parent="collar", pivot=(0, 0, TIP))
    p.box("tip_0", [-2.5, -2.5, -6], [5, 5, 5], BONE)
    p.box("tip_0", [-3, -3, -5], [6, 6, 2], WRAP)
    for s in (-1, 1):
        p.box("tip_0", [.3 if s > 0 else -7.3, -4, -15], [7, 8, 9], BONE)
        p.box("tip_0", [1.5 if s > 0 else -6.5, -3, -16], [5, 6, 1], BONE)
        p.box("tip_0", [7 if s > 0 else -10, -1.5, -12.5], [3, 3, 3], HORN)
        p.box("tip_0", [10 if s > 0 else -12, -.5, -11.5], [2, 1, 1], HORN)
        for up in (-1, 1):
            p.box("tip_0", [s * 3.8 - 1.5, 3.8 if up > 0 else -6.8, -12], [3, 3, 3], HORN)
            p.box("tip_0", [s * 3.8 - .5, 6.8 if up > 0 else -8.8, -11], [1, 2, 1], HORN)
    p.build(16)


def giant_fangs():
    """Two of its tusks that sweep out of the lower jaw, and its teeth between them."""
    p = Part("weapon_giant_fangs")
    jaw_weapons.teeth(p)
    for x, s in ((-3.8, -1), (3.8, 1)):
        parent, z, at = "teeth_low", 3.5, -1.4
        for i, (ln, w, rx, ry) in enumerate(((5, 3, 10, -s * 24), (6, 2.4, 28, s * 8), (5, 1.7, 28, s * 8), (3, 1, 22, 0))):
            b = p.bone(f"teeth_g{'l' if s < 0 else 'r'}{i}", parent=parent, pivot=(x, at, z), rotation=[rx, ry, 0])
            p.box(b, [x - w / 2, at - w / 2, z - ln], [w, w, ln], BONE if i < 2 else HORN)
            if i == 0:
                p.box(b, [x - w / 2 - .4, at - w / 2 - .4, z - 3.5], [w + .8, w + .8, 1.5], WRAP)
            parent, z = b, z - ln + .5
    for x, s in ((-1.8, -1), (1.8, 1)):
        jaw_weapons.tooth(p, x, .8, 4.4, 1.4, 1)
    p.build(16)


def giant_shot():
    """A lump of its knuckle, spiked, that sits in the muzzle until it is lobbed."""
    p = Part("weapon_giant_shot")
    shooter_weapons.dart(p)
    shooter_weapons.lump(p, 2.9, BONE)
    p.box("dart_1", [-3.1, -.6, -2.4], [6.2, 1.2, 1.4], WRAP)
    for at in ((-.7, 2.7, -2.4), (-.7, -4.1, -2.4), (2.7, -.7, -2.4), (-4.1, -.7, -2.4), (-.7, -.7, -5.8)):
        p.box("dart_1", at, [1.4, 1.4, 1.4 if at[2] > -5 else 2], HORN)
    p.build(16)


if __name__ == "__main__":
    giant_claws()
    giant_knuckle()
    giant_fangs()
    giant_shot()
