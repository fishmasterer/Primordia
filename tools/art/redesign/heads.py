"""Redesigned mouths and head details (horns, ears, crests, brows)."""
import math

from kit import (hornroot, hornmid, horn3, flat, NOSE, Part, finish, sh, dark, rings, pale_top, front_tip, under, pl, chain, chain_z, horn, horn_paint, grey, fix,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, MOUTH, MOUTH_DEEP, SIDES)

# ------------------------------------------------------------------------------------------------ mouths
# Socket: the middle of the head's lower front edge. +Y up the face, -Z forward. Every muzzle steps down in width
# toward the nose (no single-box snouts), the jaw is its own bone hinged under the head, and teeth are real pieces.


def snout(ch=BASE, nostrils=True, lip=True):
    def o(face, x, y, fw, fh):
        if face == "north":
            if lip and y == fh - 1:
                return grey(DEEP, ch)
            if nostrils and y == 0 and x in (1, fw - 2):
                return grey(DEEP, ch)
            return grey(LIGHT if y == 0 else MID, ch)
        if face == "down":
            return fix(MOUTH)
        if lip and face in ("east", "west") and y == fh - 1:
            return grey(DEEP, ch)
        return None
    return sh(ch, o)


def jaw(ch=ACCENT):
    def o(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 2 else MOUTH)
        return None
    return sh(ch, o)


BITE = [(0, [0, 0, 0]), (0.3, [-36, 0, 0]), (0.44, [-36, 0, 0]), (0.5, [3, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]


def flat_teeth():
    def o(face, x, y, fw, fh):
        return fix(TOOTH if x % 2 == 0 or face != "north" else HORN_SH)
    return sh(BASE, o)


ROLL = -80

# ------------------------------------------------------------------------------------------------ head details
# Socket: on the head's surface. +Y outward, -Z toward the snout. Bones named ear flick and lie back with mood.

def horns_ram():
    """New. Ram horns: a thick ridged horn that rises behind the eye, curls back, down and forward in five steps, and ends
    in a point beside the jaw. Worn on the side of the head with the placement rolled upright (roll -80)."""
    p = Part("horns_ram")
    p.box("socket", [-2, -1, -2], [4, 2, 4], sh(BASE))
    chain(p, "horn", "socket", (0, 0, 0), [(5, 4, 4, [42, 0, 0]), (6, 3, 3, [48, 0, 0]), (6, 3, 3, [50, 0, 0]),
                                           (5, 2, 2, [52, 0, 0]), (4, 1, 1, [46, 0, 0])], horn3, overlap=1)
    finish(p, "DETAIL", 0.5, "head", 0.87, 80, True, view="head", roll=ROLL)


def detail_antlers():
    """New. Antlers: a beam in three steps with a brow tine low at the front and two more tines higher up."""
    p = Part("detail_antlers")
    p.box("socket", [-1.5, -0.5, -1.5], [3, 1, 3], hornroot())
    p.bone("beam0", pivot=(0, 0, 0), rotation=[18, 0, 0])
    p.bone("beam1", parent="beam0", pivot=(0, 4, 0), rotation=[22, 0, 0])
    p.bone("beam2", parent="beam1", pivot=(0, 8, 0), rotation=[-30, 0, 0])
    p.box("beam0", [-1, 0, -1], [2, 5, 2], hornroot())
    p.box("beam1", [-1, 4, -1], [2, 5, 2], hornroot())
    p.box("beam2", [-0.5, 8, -0.5], [1, 5, 1], horn())
    p.box("beam0", [-0.5, 1.5, -0.5], [1, 4, 1], horn(), rotation=[-62, 0, 0], pivot=[0, 2, 0])     # brow tine
    p.box("beam1", [-0.5, 5, -0.5], [1, 4, 1], horn(), rotation=[-58, 0, 0], pivot=[0, 5.5, 0])
    p.box("beam1", [-0.5, 8, -0.5], [1, 3, 1], horn(), rotation=[40, 0, 0], pivot=[0, 8, 0])
    finish(p, "DETAIL", 0.6, "head", 0.9, 36, True, view="head")


def horn_single():
    """New. A brow horn: one heavy blade on the forehead, in four steps, leaning forward and hooking back at the tip."""
    p = Part("horn_single")
    p.box("socket", [-2.5, -0.5, -2.5], [5, 1, 5], sh(BASE))
    chain(p, "horn", "socket", (0, 0, -0.5), [(4, 3, 4, [-24, 0, 0]), (4, 2, 3, [12, 0, 0]), (4, 1, 2, [16, 0, 0]), (3, 1, 1, [18, 0, 0])], horn3)
    finish(p, "DETAIL", 0.5, "head", 0.98, 0, False, view="head")


def inner(ch=ACCENT):
    return pl(lambda a, b, na, nb: None if (b == nb - 1 and a in (0, na - 1)) else (SHADOW if b < nb - 2 else MID, ch))


def ears_pointed():
    """Pointed ears: four narrowing steps to a dark tip, hollow at the front."""
    p = Part("ears_pointed")
    p.bone("ear", pivot=(0, 0, 0), rotation=[16, 0, 0])
    p.box("ear", [-2, -0.5, -1], [4, 3, 2], sh(BASE))
    p.box("ear", [-1.5, 2.5, -1], [3, 3, 2], sh(BASE))
    p.box("ear", [-1, 5.5, -0.5], [2, 2, 1], sh(BASE))
    p.box("ear", [-0.5, 7.5, -0.5], [1, 2, 1], sh(DETAIL))
    p.box("ear", [-1, 0, -1.1], [2, 6, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 42, True, view="head")


def ears_round():
    """Round ears: a wide dish on a short stalk, hollow at the front."""
    p = Part("ears_round")
    p.bone("ear", pivot=(0, 0, 0), rotation=[10, 0, 0])
    p.box("ear", [-1.5, -0.5, -1], [3, 2, 2], sh(BASE))
    p.box("ear", [-3, 1.5, -1], [6, 4, 2], sh(BASE))
    p.box("ear", [-2, 5.5, -1], [4, 1, 2], sh(BASE))
    p.box("ear", [-2, 2, -1.1], [4, 3, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 48, True, view="head")


def ears_long():
    """Long ears: a slim stalk and a long blade laid back along the neck, tapering to a dark tip."""
    p = Part("ears_long")
    p.bone("ear", pivot=(0, 0, 0), rotation=[52, 0, 0])
    p.box("ear", [-1, -0.5, -1], [2, 2, 2], sh(BASE))
    p.box("ear", [-1.5, 1.5, -0.5], [3, 6, 1], sh(BASE))
    p.box("ear", [-1, 7.5, -0.5], [2, 3, 1], sh(BASE))
    p.box("ear", [-0.5, 10.5, -0.5], [1, 2, 1], sh(DETAIL))
    p.box("ear", [-1, 2, -0.6], [2, 6, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 40, True, view="head")


def ear_plates():
    """New. Sensing plates: a long flat plate swept back from the crown, a shorter one behind it and a small nub in
    front. As a pair they frame the head like a crown and move like ears."""
    p = Part("ear_plates")
    p.bone("ear", pivot=(0, 0, 0), rotation=[56, 0, 0])

    def plate(j, n):
        def o(face, x, y, fw, fh):
            if face == "north":
                return grey(SHADOW if x in (0, fw - 1) else MID, DETAIL)       # the underside of the plate
            return None
        return sh(BASE, o) if j < n - 1 else sh(DETAIL)
    chain(p, "plate", "ear", (0, 0, 0), [(5, 3, 1, [0, 0, 0]), (4, 2, 1, [8, 0, 0]), (3, 1, 1, [8, 0, 0])], plate)
    p.bone("back", pivot=(0, 0, 2.5), rotation=[78, 0, 0])
    chain(p, "small", "back", (0, 0, 2.5), [(4, 2, 1, [0, 0, 0]), (3, 1, 1, [6, 0, 0])], plate)
    p.box("socket", [-1, 0, -3.5], [2, 2, 2], sh(BASE), rotation=[30, 0, 0], pivot=[0, 0, -2.5])
    finish(p, "DETAIL", 0.5, "head", 0.87, 44, True, view="head")


def antennae():
    """New. Feelers: a thin three-step whip that arcs forward over the face and ends in a dark bulb."""
    p = Part("antennae")
    p.bone("ear", pivot=(0, 0, 0))
    chain(p, "whip", "ear", (0, 0, 0), [(5, 1, 1, [-12, 0, 0]), (5, 1, 1, [-28, 0, 0]), (4, 1, 1, [-34, 0, 0])], lambda j, n: sh(ACCENT))
    p.box("whip2", [-1, 13, -1], [2, 2, 2], sh(DETAIL))
    finish(p, "DETAIL", 0.5, "head", 0.93, 30, True, view="head")


def cheek_spines():
    """New. Cheek spines: three spines fanned back from the hinge of the jaw, longest in the middle."""
    p = Part("cheek_spines")
    p.box("socket", [-1, -0.5, -2.5], [2, 1, 6], sh(BASE))
    for i, (z, ln, rot) in enumerate(((-1.5, 3, 38), (0.5, 4, 54), (2.5, 3, 70))):
        chain(p, f"spine{i}_", "socket", (0, 0, z), [(ln, 1, 2, [rot, 0, 0]), (3, 1, 1, [8, 0, 0])],
              lambda j, n: sh(ACCENT) if j == 0 else horn())
    finish(p, "DETAIL", 0.4, "head", 0.88, 100, True, view="head")


def chin_barbels():
    """New. Barbels: three soft feelers hanging under the chin, the middle one longest."""
    p = Part("chin_barbels")
    for i, (x, ln) in enumerate(((-2, 3), (0, 4), (2, 3))):
        chain(p, f"barbel{i}_", "socket", (x, 0, 0), [(ln, 1, 1, [14, 0, -x * 9]), (3, 1, 1, [22, 0, 0])],
              lambda j, n: sh(ACCENT) if j == 0 else sh(DETAIL))
    finish(p, "DETAIL", 0.4, "head", 0.9, 180, False, view="head")


ALL = [horns_ram, detail_antlers, horn_single, ears_pointed, ears_round, ears_long, ear_plates, antennae,
       cheek_spines, chin_barbels]
