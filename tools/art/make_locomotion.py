"""Writes the Tidepool locomotion parts: legs, wings, fins and tail tips (geometry, grey texture, mask, glow).

Usage: python3 tools/art/make_locomotion.py   (from the repository root)

Shares the conventions and paint helpers in make_parts.py (five greys, light from above, box UV, red base /
green accent / blue detail / black fixed). What is new here are planes: zero-thickness cubes for membranes,
feathers, fin sails and webbed feet. A plane is painted from one shape function in plane space, the same on
both of its faces, so the two coplanar faces never flicker against each other.

Bones the rig animates (see dev.primordia.core.look.LocomotionLook):
- legs: ik_upper, ik_lower, ik_foot. The first cube of each is the stretched bone; any further cubes ride on
  that bone (plates, knobs, tufts, toes and webbing).
- wings: wing_arm, then wing_hand (its child). Spread is the rest pose; the rig folds, flaps and glides them.
- surface fins: fin, then fin_tip (its child) for follow-through.
- tail-end parts carry a bone named tail_end; the rig mounts them on the tail tip, pointing backwards.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from make_parts import (Sheet, faces, paint_cube, cube, geo, write_geo, ROOT,  # noqa: E402
                        HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH)

HORN = (0xB8, 0xA7, 0x84)


# ---------------------------------------------------------------- planes
def plane(sheet, u, v, size, fn, glow=None):
    """Paints a zero-thickness cube at box UV (u, v).

    size has exactly one zero. fn(a, b, na, nb) returns None (clear), (grey, channel) or ("fixed", rgb), where
    (a, b) is the pixel in plane space:
    - zero X (a sail standing in YZ): a = z from the front (0 = most -Z), b = y from the bottom
    - zero Y (a membrane lying in XZ): a = x from the inner edge (0 = most -X), b = z from the front
    - zero Z (a panel in XY): a = x from -X, b = y from the bottom
    glow(a, b) may return an alpha for the glow layer.
    """
    w, h, d = size
    f = faces(u, v, w, h, d)
    if w == 0:
        na, nb = d, h
        targets = [(f["east"], lambda c, r: (d - 1 - c, h - 1 - r)), (f["west"], lambda c, r: (c, h - 1 - r))]
    elif h == 0:
        na, nb = w, d
        targets = [(f["up"], lambda c, r: (w - 1 - c, d - 1 - r)), (f["down"], lambda c, r: (w - 1 - c, r))]
    else:
        na, nb = w, h
        targets = [(f["north"], lambda c, r: (w - 1 - c, h - 1 - r)), (f["south"], lambda c, r: (c, h - 1 - r))]
    for (x0, y0, fw, fh), to_plane in targets:
        for r in range(fh):
            for c in range(fw):
                a, b = to_plane(c, r)
                px, py = x0 + c, y0 + r
                res = fn(a, b, na, nb)
                if res is None:
                    sheet.clear(px, py)
                elif res[0] == "fixed":
                    sheet.fixed(px, py, res[1])
                else:
                    sheet.grey(px, py, res[0], res[1])
                if glow:
                    g = glow(a, b)
                    if g and res is not None:
                        sheet.glow.putpixel((px, py), (255, 255, 255, g))


def leg_geo(name, tw, th, upper, lower, foot):
    """Three IK bones. Each argument is a list of cubes; the first is the bone itself."""
    up_len = upper[0]["size"][1]
    lo_len = lower[0]["size"][1]
    return geo(name, tw, th, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "ik_upper", "parent": "socket", "pivot": [0, 0, 0], "cubes": upper},
        {"name": "ik_lower", "parent": "ik_upper", "pivot": [0, -up_len, 0], "cubes": lower},
        {"name": "ik_foot", "parent": "ik_lower", "pivot": [0, -up_len - lo_len, 0], "cubes": foot},
    ])


def claws_front(n_w, positions):
    """Override for a foot's front face: off-white claw tips on the bottom row at the given columns."""
    def fn(face, x, y, fw, fh):
        if face == "north" and y == fh - 1 and x in positions:
            return lambda s, px, py: s.fixed(px, py, TOOTH)
        if face == "up" and y == fh - 1:
            return lambda s, px, py: s.grey(px, py, HI)
        return None
    return fn


# ---------------------------------------------------------------- leg_fast
# A runner: a lean, deep thigh with a swept-back speed tuft, a thin shin and a raised heel (a tall, narrow
# foot block) with three forward toes ending in off-white claws. Reads as light and quick from 16 blocks.
def leg_fast():
    s = Sheet(32, 32)

    def thigh(face, x, y, fw, fh):
        if face in ("east", "west") and 2 <= y <= 3:
            return lambda sh, px, py: sh.grey(px, py, MID if y == 2 else SHADOW, ACCENT)  # a racing stripe
        if face == "north" and x == fw - 1 and 0 < y < fh - 1:
            return lambda sh, px, py: sh.grey(px, py, LIGHT)
        return None

    def shin(face, x, y, fw, fh):
        if face != "up" and face != "down" and y == 0:
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        return None

    def heel(face, x, y, fw, fh):
        if face == "north" and y == 0:
            return lambda sh, px, py: sh.grey(px, py, LIGHT)
        return None

    paint_cube(s, 0, 0, 3, 7, 4, BASE, top_edge=False, override=thigh)        # 14x11
    paint_cube(s, 0, 11, 2, 7, 2, BASE, top_edge=False, override=shin)        # 8x9
    paint_cube(s, 10, 11, 3, 3, 3, BASE, override=heel)                      # 12x6
    paint_cube(s, 0, 20, 4, 1, 3, BASE, override=claws_front(4, (0, 2, 3)))  # 14x4  toes

    # Speed tuft: a feathery plane hanging off the back of the thigh, tips pointing back and down.
    def tuft(a, b, na, nb):
        # a: 0 at the front (against the thigh), b: 0 at the bottom
        edge = nb - 1 - a  # the tuft's lower edge rises toward its tip
        if b < max(0, edge - 2) or (a == na - 1 and b % 2 == 0):
            return None
        if a >= na - 2 and b < nb - 2 and (a + b) % 2 == 0:
            return None  # jagged tips
        return (LIGHT if b >= nb - 1 else MID if a < na - 1 else SHADOW, ACCENT)
    plane(s, 16, 0, [0, 5, 4], tuft)  # 8x9 at (16, 0)

    folder = os.path.join(ROOT, "leg_fast")
    s.save(folder)
    write_geo(folder, leg_geo("leg_fast", 32, 32,
                              [cube([-1.5, -7, -2], [3, 7, 4], [0, 0]),
                               cube([0, -6, 2], [0, 5, 4], [16, 0])],
                              [cube([-1, -14, -1], [2, 7, 2], [0, 11])],
                              [cube([-1.5, -17, -1.5], [3, 3, 3], [10, 11]),
                               cube([-2, -17, -4.5], [4, 1, 3], [0, 20])]))


# ---------------------------------------------------------------- leg_jumper
# A spring: a huge, dark-shaded thigh (the hero mass, 2 px wider than any other leg's), a thin shin and a
# long foot for take-off. The thigh carries two accent bands; its underside is deep shadow so it reads coiled.
def leg_jumper():
    s = Sheet(64, 32)

    def thigh(face, x, y, fw, fh):
        if face == "up":
            return lambda sh, px, py: sh.grey(px, py, MID)
        if face == "down":
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        if y in (1, 4):
            return lambda sh, px, py: sh.grey(px, py, MID if y == 1 else SHADOW, ACCENT)
        g = LIGHT if y == 0 else SHADOW if y >= fh - 2 else MID
        if face == "north" and x == 0 and 0 < y < fh - 1:
            g = LIGHT
        return lambda sh, px, py: sh.grey(px, py, g)

    def shin(face, x, y, fw, fh):
        if face not in ("up", "down") and y == 0:
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        return None

    def foot(face, x, y, fw, fh):
        if face == "north" and y == fh - 1 and x in (0, 3):
            return lambda sh, px, py: sh.fixed(px, py, TOOTH)
        if face == "up" and y == fh - 1:
            return lambda sh, px, py: sh.grey(px, py, HI)
        if face == "up" and x in (1, 2) and y > 1:
            return lambda sh, px, py: sh.grey(px, py, LIGHT, ACCENT)  # the long sole's top stripe
        return None

    paint_cube(s, 0, 0, 6, 6, 6, BASE, top_edge=False, override=thigh)   # 24x12
    paint_cube(s, 24, 0, 2, 7, 2, BASE, top_edge=False, override=shin)   # 8x9
    paint_cube(s, 0, 12, 4, 2, 8, BASE, override=foot)                   # 24x10
    folder = os.path.join(ROOT, "leg_jumper")
    s.save(folder)
    write_geo(folder, leg_geo("leg_jumper", 64, 32,
                              [cube([-3, -6, -3], [6, 6, 6], [0, 0])],
                              [cube([-1, -13, -1], [2, 7, 2], [24, 0])],
                              [cube([-2, -15, -6], [4, 2, 8], [0, 12])]))


# ---------------------------------------------------------------- leg_armored
# A tank's pillar: thick upper and lower bones, an accent greave on the outer side of the shin with a bevelled
# top edge and two rivets in the detail colour, a knee cap, and a wide hoof-like foot with three off-white claw tips.
def leg_armored():
    s = Sheet(64, 32)

    def shin(face, x, y, fw, fh):
        if face not in ("up", "down") and y == 0:
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        return None

    def plate(face, x, y, fw, fh):
        # The outer face (east, column 0 at the back) is the show side: bevelled top, two rivets, shadowed foot.
        if face == "east":
            if y == 0:
                return lambda sh, px, py: sh.grey(px, py, HI, ACCENT)
            if (x, y) in ((1, 1), (fw - 2, 1)):
                return lambda sh, px, py: sh.grey(px, py, LIGHT, DETAIL)  # rivets
            if y == fh - 1:
                return lambda sh, px, py: sh.grey(px, py, SHADOW, ACCENT)
            return lambda sh, px, py: sh.grey(px, py, LIGHT if x == fw - 1 else MID, ACCENT)
        return None

    def cap(face, x, y, fw, fh):
        if face == "north" and y == 0:
            return lambda sh, px, py: sh.grey(px, py, HI, ACCENT)
        return None

    paint_cube(s, 0, 0, 5, 5, 5, BASE, top_edge=False)                       # 20x10
    paint_cube(s, 20, 0, 4, 6, 4, BASE, top_edge=False, override=shin)       # 16x10
    paint_cube(s, 36, 0, 1, 4, 5, ACCENT, override=plate)                    # 12x9
    paint_cube(s, 36, 10, 4, 2, 2, ACCENT, override=cap)                     # 12x4
    paint_cube(s, 0, 12, 6, 2, 7, BASE, override=claws_front(6, (0, 2, 3, 5)))  # 26x9
    folder = os.path.join(ROOT, "leg_armored")
    s.save(folder)
    write_geo(folder, leg_geo("leg_armored", 64, 32,
                              [cube([-2.5, -5, -2.5], [5, 5, 5], [0, 0])],
                              [cube([-2, -11, -2], [4, 6, 4], [20, 0]),
                               cube([2, -10, -2.5], [1, 4, 5], [36, 0]),
                               cube([-2, -6.5, -3], [4, 2, 2], [36, 10])],
                              [cube([-3, -13, -4], [6, 2, 7], [0, 12])]))


# ---------------------------------------------------------------- leg_strider
# A wader: the longest leg, a slim upper with a knobby detail-colour knee, a thin shin, and a small ankle pad
# with a wide, splayed plane of three long front toes and one back toe (a heron's footprint).
def leg_strider():
    s = Sheet(64, 32)

    def knob(face, x, y, fw, fh):
        if face == "up":
            return lambda sh, px, py: sh.grey(px, py, LIGHT, DETAIL)
        return None

    def shin(face, x, y, fw, fh):
        if face not in ("up", "down") and y == 0:
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        if face in ("north", "south") and y % 3 == 2:
            return lambda sh, px, py: sh.grey(px, py, SHADOW)  # scaly rings
        return None

    paint_cube(s, 0, 0, 3, 8, 3, BASE, top_edge=False)                   # 12x11
    paint_cube(s, 12, 0, 4, 2, 4, DETAIL, override=knob)                 # 16x6
    paint_cube(s, 28, 0, 2, 8, 2, BASE, top_edge=False, override=shin)   # 8x10
    paint_cube(s, 12, 6, 3, 1, 3, BASE)                                  # 12x4

    # Toes: plane x 0..8 (inner to outer), z 0..9 (front to back). Ankle sits at x 4, z 6.
    toes = set()
    def line(x0, z0, x1, z1):
        n = max(abs(x1 - x0), abs(z1 - z0))
        for i in range(n + 1):
            toes.add((round(x0 + (x1 - x0) * i / n), round(z0 + (z1 - z0) * i / n)))
    line(4, 6, 4, 0)      # middle toe
    line(4, 6, 0, 1)      # inner toe
    line(4, 6, 8, 1)      # outer toe
    line(4, 6, 4, 8)      # back toe
    tips = {(4, 0), (0, 1), (8, 1), (4, 8)}

    def foot(a, b, na, nb):
        if (a, b) in tips:
            return ("fixed", TOOTH)
        if (a, b) in toes:
            return (MID if b > 4 else LIGHT, BASE)
        if abs(a - 4) <= 1 and 5 <= b <= 7:
            return (SHADOW, BASE)  # the pad under the ankle
        return None
    plane(s, 0, 12, [9, 0, 9], foot)  # 36x9 at (0, 12)
    folder = os.path.join(ROOT, "leg_strider")
    s.save(folder)
    write_geo(folder, leg_geo("leg_strider", 64, 32,
                              [cube([-1.5, -8, -1.5], [3, 8, 3], [0, 0]),
                               cube([-2, -9, -2], [4, 2, 4], [12, 0])],
                              [cube([-1, -16, -1], [2, 8, 2], [28, 0])],
                              [cube([-1.5, -17, -1.5], [3, 1, 3], [12, 6]),
                               cube([-4.5, -16.5, -6], [9, 0, 9], [0, 12])]))


# ---------------------------------------------------------------- leg_paddle
# A swimmer's leg: short and stocky, ending in a big splayed webbed foot. The web is an accent plane with three
# detail-colour toe rays and a scalloped front edge.
def leg_paddle():
    s = Sheet(64, 32)

    def shin(face, x, y, fw, fh):
        if face not in ("up", "down") and y == 0:
            return lambda sh, px, py: sh.grey(px, py, DEEP)
        return None

    paint_cube(s, 0, 0, 4, 4, 4, BASE, top_edge=False)                  # 16x8
    paint_cube(s, 16, 0, 3, 4, 3, BASE, top_edge=False, override=shin)  # 12x7
    paint_cube(s, 28, 0, 3, 1, 3, BASE)                                 # 12x4

    # Web: x 0..9 inner to outer, z 0..8 front to back; ankle at (4.5, 7). A fan widening to the front.
    rays = set()
    for tx in (0, 4, 8):
        n = 7
        for i in range(n + 1):
            rays.add((round(4 + (tx - 4) * (1 - i / n)), round(0 + 7 * i / n)))

    def web(a, b, na, nb):
        half = 1 + (nb - 1 - b) * 4 / (nb - 1)  # half width grows toward the front
        if abs(a - 4) > half:
            return None
        if b == 0 and a not in (0, 4, 8):
            return None if a in (2, 6) else (SHADOW, ACCENT)  # scalloped front edge
        if (a, b) in rays:
            return ("fixed", TOOTH) if b == 0 else (LIGHT, DETAIL)
        return (MID if b < 3 else LIGHT, ACCENT)
    plane(s, 0, 8, [9, 0, 8], web)  # 34x8 at (0, 8)
    folder = os.path.join(ROOT, "leg_paddle")
    s.save(folder)
    write_geo(folder, leg_geo("leg_paddle", 64, 32,
                              [cube([-2, -4, -2], [4, 4, 4], [0, 0])],
                              [cube([-1.5, -8, -1.5], [3, 4, 3], [16, 0])],
                              [cube([-1.5, -9, -1.5], [3, 1, 3], [28, 0]),
                               cube([-4.5, -8.5, -7], [9, 0, 8], [0, 8])]))


# ---------------------------------------------------------------- wings
# Modelled spread, for the left side (+X out), lying flat: the leading edge runs along +X at the front, the
# membrane or feathers trail behind it (+Z). wing_arm holds the inner half, wing_hand the outer half.
ARM_L, HAND_L = 7, 7


def wing_geo(name, tw, th, arm, hand, hand_rot=-12):
    return geo(name, tw, th, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "wing_arm", "parent": "socket", "pivot": [0, 0, 0], "cubes": arm},
        {"name": "wing_hand", "parent": "wing_arm", "pivot": [ARM_L, 0, 0], "rotation": [0, hand_rot, 0], "cubes": hand},
    ])


def bone_paint(face, x, y, fw, fh):
    if face == "up" and y == fh - 1:
        return lambda sh, px, py: sh.grey(px, py, HI)
    return None


# A bat-like membrane: a 2 px bone edge, an accent membrane with 1 px detail-colour veins that follow the
# fingers, and a scalloped trailing edge between them. The hand is a triangle ending in a hooked thumb claw.
def wing_membrane():
    s = Sheet(64, 64)
    paint_cube(s, 0, 0, ARM_L, 2, 2, BASE, override=bone_paint)   # 18x4
    paint_cube(s, 0, 4, HAND_L, 1, 1, BASE, override=bone_paint)  # 16x2

    def arm_web(a, b, na, nb):
        # a: 0 at the body, b: 0 just behind the bone. Trailing edge scallops: deeper between veins.
        depth = nb - (1 if a % 7 in (2, 3, 4) else 0)
        if b >= depth:
            return None
        if a == na - 1 and b > 0:
            return (LIGHT, DETAIL)  # vein along the wrist finger
        if b == 0:
            return (SHADOW, ACCENT)  # shadow under the bone
        return (MID if b < nb - 2 else SHADOW, ACCENT)
    plane(s, 0, 8, [ARM_L, 0, 8], arm_web)  # 14x8 at (0, 8) -> x 0..14

    def hand_web(a, b, na, nb):
        # A triangle: full depth at the wrist, tapering to the tip, with two fingers fanning back.
        reach = nb - (a * nb) // (na + 1)
        if b >= reach:
            return None
        f1 = round(a * 0.9)  # finger angled back
        f2 = round(a * 0.35)
        if b == reach - 1 and a % 2 == 1:
            return None  # scallop
        if (b == f1 and b > 0) or (b == f2 and b > 0):
            return (LIGHT, DETAIL)
        if b == 0:
            return (SHADOW, ACCENT)
        return (MID, ACCENT)
    plane(s, 16, 8, [HAND_L + 1, 0, 8], hand_web)  # 16x8 at (16, 8)

    # Thumb claw at the wrist: a 1 px fixed horn cube on the leading edge.
    paint_cube(s, 0, 20, 1, 1, 2, BASE, override=lambda *a: (lambda sh, px, py: sh.fixed(px, py, TOOTH)))
    folder = os.path.join(ROOT, "wing_membrane")
    s.save(folder)
    write_geo(folder, wing_geo("wing_membrane", 64, 64,
                               [cube([0, -1, -1], [ARM_L, 2, 2], [0, 0]),
                                cube([0, 0, 1], [ARM_L, 0, 8], [0, 8]),
                                cube([ARM_L - 1, 1, -2], [1, 1, 2], [0, 20])],
                               [cube([ARM_L, -0.5, -0.5], [HAND_L, 1, 1], [0, 4]),
                                cube([ARM_L, 0, 0.5], [HAND_L + 1, 0, 8], [16, 8])]))


# Feathered: stepped rows of planes, each row two grey steps darker than the one above it. Coverts (light,
# accent) over secondaries (mid) on the arm; long primaries (shadow, detail tips) on the hand.
def wing_feather():
    s = Sheet(64, 64)
    paint_cube(s, 0, 0, ARM_L, 2, 2, ACCENT, override=bone_paint)
    paint_cube(s, 0, 4, HAND_L, 1, 1, ACCENT, override=bone_paint)

    def coverts(a, b, na, nb):
        if b == nb - 1 and a % 2 == 1:
            return None
        return (HI if b == 0 else LIGHT, ACCENT)
    plane(s, 0, 8, [ARM_L, 0, 3], coverts)  # 14x3

    def secondaries(a, b, na, nb):
        # Feathers 2 px wide, each ending in a rounded step; the inner ones are shorter.
        length = nb - (1 if (a // 2) % 2 == 0 else 0) - (1 if a < 2 else 0)
        if b >= length:
            return None
        if b == length - 1 and a % 2 == 1:
            return None
        return (SHADOW if a % 2 == 1 else MID, BASE)
    plane(s, 0, 12, [ARM_L, 0, 7], secondaries)  # 14x7 at (0, 12)

    def hand_coverts(a, b, na, nb):
        if b == nb - 1 and a % 2 == 0:
            return None
        return (LIGHT, ACCENT)
    plane(s, 16, 8, [5, 0, 2], hand_coverts)  # 10x2

    def primaries(a, b, na, nb):
        # Long feathers fanning out; the outermost are longest (the wing tip), tips in the detail colour.
        length = 5 + (a * 4) // na
        if b >= length:
            return None
        if b == length - 1 and a % 2 == 1:
            return None
        if b >= length - 2:
            return (MID, DETAIL)
        return (SHADOW if a % 2 == 0 else DEEP, BASE)
    plane(s, 0, 22, [HAND_L + 1, 0, 9], primaries)  # 34x9 at (0, 22)
    folder = os.path.join(ROOT, "wing_feather")
    s.save(folder)
    write_geo(folder, wing_geo("wing_feather", 64, 64,
                               [cube([0, -1, -1], [ARM_L, 2, 2], [0, 0]),
                                cube([0, 0.5, 0], [ARM_L, 0, 3], [0, 8]),
                                cube([0, 0, 1], [ARM_L, 0, 7], [0, 12])],
                               [cube([ARM_L, -0.5, -0.5], [HAND_L, 1, 1], [0, 4]),
                                cube([ARM_L, 0.5, 0], [5, 0, 2], [16, 8]),
                                cube([ARM_L, 0, 0], [HAND_L + 1, 0, 9], [0, 22])], hand_rot=-18))


# A stub: one rounded little cube with two short feather planes fanned behind it. Too small to fly; it
# flutters fast during a jump.
def wing_stub():
    s = Sheet(32, 32)

    def stub(face, x, y, fw, fh):
        if face == "up" and y == fh - 1:
            return lambda sh, px, py: sh.grey(px, py, HI, ACCENT)
        if face == "up":
            return lambda sh, px, py: sh.grey(px, py, LIGHT, ACCENT)
        return None
    paint_cube(s, 0, 0, 4, 3, 5, ACCENT, override=stub)  # 18x8

    def feathers_a(a, b, na, nb):
        if b == nb - 1 and a % 2 == 0:
            return None
        return (MID if b < nb - 1 else SHADOW, BASE)

    def feathers_b(a, b, na, nb):
        length = nb - (1 if a < 2 else 0)
        if b >= length or (b == length - 1 and a % 2 == 1):
            return None
        return (MID, DETAIL) if b >= length - 1 else (SHADOW, BASE)
    plane(s, 0, 10, [4, 0, 3], feathers_a)  # 8x3
    plane(s, 10, 10, [5, 0, 4], feathers_b)  # 10x4
    folder = os.path.join(ROOT, "wing_stub")
    s.save(folder)
    write_geo(folder, geo("wing_stub", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "wing_arm", "parent": "socket", "pivot": [0, 0, 0], "cubes": [
            cube([0, -1.5, -2], [4, 3, 5], [0, 0]),
            cube([0, 0.5, 3], [4, 0, 3], [0, 10])]},
        {"name": "wing_hand", "parent": "wing_arm", "pivot": [3, 0, 2], "cubes": [
            cube([1, -0.5, 2], [5, 0, 4], [10, 10])]},
    ]))


# ---------------------------------------------------------------- fins
def ray_fn(shape, rays, root_rows=1, glow_edge=None):
    """A fin from a shape test and ray lines: membrane in accent, rays in detail, the root row in base."""
    def fn(a, b, na, nb):
        if not shape(a, b, na, nb):
            return None
        if (a, b) in rays:
            return (LIGHT, DETAIL)
        if b < root_rows:
            return (MID, BASE)
        edge = not shape(a, b + 1, na, nb) or not shape(a + 1, b, na, nb)
        if edge:
            return (LIGHT, ACCENT)
        return (MID, ACCENT)
    return fn


def fan_rays(origin, ends):
    pts = set()
    ox, oy = origin
    for ex, ey in ends:
        n = max(abs(ex - ox), abs(ey - oy))
        for i in range(1, n + 1):
            pts.add((round(ox + (ex - ox) * i / n), round(oy + (ey - oy) * i / n)))
    return pts


# The dorsal sail, the swimmer's hero shape: up to 1.5x the torso's height. A leading edge that rises steeply
# from the front to a peak, then a sawtooth trailing edge stepping down to the back. Detail rays fan from the
# root; the top edge glows faintly. Split at 5 px so the upper half (fin_tip) can lag behind the lower.
DORSAL_L, DORSAL_H, DORSAL_SPLIT = 11, 10, 5


def dorsal_height(a):
    # a: 0 at the front. Peak at a = 3; front rises 2 px per step; back steps down in 2-pixel teeth.
    if a <= 3:
        return min(DORSAL_H, 4 + a * 2)
    drop = (a - 3)
    tooth = 1 if a % 2 == 0 else 0
    return max(2, DORSAL_H - drop - tooth)


def fin_dorsal():
    s = Sheet(64, 32)

    def root(face, x, y, fw, fh):
        return None
    paint_cube(s, 0, 0, 2, 2, DORSAL_L, BASE, override=root)  # 26x13

    rays = fan_rays((5, -2), [(1, 9), (3, 9), (5, 8), (7, 7), (9, 6)])

    def full(a, b):
        return 0 <= a < DORSAL_L and 0 <= b < dorsal_height(a)

    def lower(a, b, na, nb):
        return full(a, b)

    def upper(a, b, na, nb):
        return full(a, b + DORSAL_SPLIT)

    def glow(a, b, off=0):
        if not full(a, b + off):
            return 0
        top = not full(a, b + off + 1)
        return 200 if top and a < 3 else 0

    lower_rays = {(a, b) for a, b in rays if b < DORSAL_SPLIT}
    upper_rays = {(a, b - DORSAL_SPLIT) for a, b in rays if b >= DORSAL_SPLIT}
    plane(s, 26, 0, [0, DORSAL_SPLIT, DORSAL_L], ray_fn(lower, lower_rays), glow=lambda a, b: glow(a, b))
    plane(s, 26, 8, [0, DORSAL_H - DORSAL_SPLIT, DORSAL_L], ray_fn(upper, upper_rays, root_rows=0),
          glow=lambda a, b: glow(a, b, DORSAL_SPLIT))
    folder = os.path.join(ROOT, "fin_dorsal")
    s.save(folder, glow=True)
    z0 = -4
    write_geo(folder, geo("fin_dorsal", 64, 32, [
        {"name": "socket", "pivot": [0, 0, 0], "cubes": [cube([-1, -1, z0], [2, 2, DORSAL_L], [0, 0])]},
        {"name": "fin", "parent": "socket", "pivot": [0, 1, 0], "cubes": [
            cube([0, 1, z0], [0, DORSAL_SPLIT, DORSAL_L], [26, 0])]},
        {"name": "fin_tip", "parent": "fin", "pivot": [0, 1 + DORSAL_SPLIT, 0], "cubes": [
            cube([0, 1 + DORSAL_SPLIT, z0], [0, DORSAL_H - DORSAL_SPLIT, DORSAL_L], [26, 8])]},
    ]))


# A side fin: small and paddle-shaped, a rounded blade swept back from a 2 px root, three rays and a glowing rim.
def fin_side():
    s = Sheet(32, 32)
    paint_cube(s, 0, 0, 2, 2, 3, BASE)  # 10x5

    # Plane: a = z from the front (0..6), b = outward (0..6). The blade leans back as it goes out.
    def blade(a, b, na, nb):
        if not (0 <= a < na and 0 <= b < nb):
            return False
        lo = b // 2 - 1
        hi = 3 + b // 2 + (1 if b < 4 else 0)
        if b == nb - 1:
            lo, hi = lo + 1, hi - 1
        return lo <= a <= min(hi, na - 1)
    rays = fan_rays((1, 0), [(2, 6), (4, 6), (6, 5)])
    plane(s, 0, 6, [0, 7, 7], ray_fn(lambda a, b, na, nb: blade(a, b, na, nb), rays),
          glow=lambda a, b: 200 if b == 6 and a == 4 and blade(a, b, 7, 7) else 0)
    folder = os.path.join(ROOT, "fin_side")
    s.save(folder, glow=True)
    write_geo(folder, geo("fin_side", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0], "cubes": [cube([-1, -1, -1.5], [2, 2, 3], [0, 0])]},
        {"name": "fin", "parent": "socket", "pivot": [0, 1, 0], "cubes": [cube([0, 1, -1.5], [0, 7, 7], [0, 6])]},
    ]))


# The tail fin: a forked fan, always wider than the tail tip. Modelled pointing forward (-Z) like every
# spine-end part; the rig mounts it on the tail tip facing backwards. Upright (zero X), 13 px tall.
FAN_L, FAN_H = 8, 13


def fin_tail():
    s = Sheet(64, 32)

    def root(face, x, y, fw, fh):
        return None
    paint_cube(s, 0, 0, 3, 3, 2, BASE, override=root)  # 10x5

    mid = FAN_H // 2

    def fan(a, b, na, nb):
        # a: 0 at the far end (most -Z = the tail's tip once flipped), b: 0 at the bottom.
        if not (0 <= a < FAN_L and 0 <= b < FAN_H):
            return False
        reach = FAN_L - a  # distance from the root
        half = 1 + reach * 6 // FAN_L  # spreads wider toward the far end
        if abs(b - mid) > half:
            return False
        notch = a < 3 and abs(b - mid) < 3 - a
        return not notch
    rays = fan_rays((FAN_L - 1, mid), [(0, mid - 5), (0, mid + 5), (1, mid - 3), (1, mid + 3)])
    rays = {(a, b) for a, b in rays if fan(a, b, 0, 0)}
    plane(s, 10, 0, [0, FAN_H, FAN_L], ray_fn(lambda a, b, na, nb: fan(a, b, na, nb), rays, root_rows=0),
          glow=lambda a, b: 220 if fan(a, b, 0, 0) and a == 0 and abs(b - mid) > 4 else 0)
    folder = os.path.join(ROOT, "fin_tail")
    s.save(folder, glow=True)
    write_geo(folder, geo("fin_tail", 64, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "tail_end", "parent": "socket", "pivot": [0, 0, 0], "cubes": [cube([-1.5, -1.5, -2], [3, 3, 2], [0, 0])]},
        {"name": "fin", "parent": "tail_end", "pivot": [0, 0, -1], "cubes": [
            cube([0, -mid - 0.5, -1 - FAN_L], [0, FAN_H, FAN_L], [10, 0])]},
    ]))


# The tail club, the hero shape for tank builds: a rounded mass twice the tail tip's thickness on a short
# neck, with three short horn-tipped spikes (top and both sides). Accent bands wrap it like bone rings.
def detail_tail_club():
    s = Sheet(64, 32)
    paint_cube(s, 0, 0, 3, 3, 2, BASE)  # neck 10x5

    def club(face, x, y, fw, fh):
        if face in ("east", "west") and x in (1, fw - 2):
            return lambda sh, px, py: sh.grey(px, py, MID if 0 < y < fh - 1 else SHADOW, ACCENT)
        if face == "up" and y in (1, fh - 2):
            return lambda sh, px, py: sh.grey(px, py, LIGHT, ACCENT)
        return None
    paint_cube(s, 0, 6, 6, 5, 5, BASE, override=club)  # 22x10

    def spike(face, x, y, fw, fh):
        if face == "up":
            return lambda sh, px, py: sh.fixed(px, py, TOOTH)
        return lambda sh, px, py: sh.fixed(px, py, TOOTH if y == 0 else HORN)
    paint_cube(s, 24, 0, 2, 3, 2, BASE, override=spike)  # 8x5
    paint_cube(s, 24, 6, 2, 3, 2, BASE, override=spike)
    paint_cube(s, 24, 12, 2, 3, 2, BASE, override=spike)
    folder = os.path.join(ROOT, "detail_tail_club")
    s.save(folder)
    write_geo(folder, geo("detail_tail_club", 64, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "tail_end", "parent": "socket", "pivot": [0, 0, 0], "cubes": [
            cube([-1.5, -1.5, -2], [3, 3, 2], [0, 0]),
            cube([-3, -2.5, -7], [6, 5, 5], [0, 6]),
            cube([-1, 2.5, -5.5], [2, 3, 2], [24, 0], pivot=[0, 2.5, -4.5], rotation=[-20, 0, 0]),
            cube([2, 0, -5.5], [2, 3, 2], [24, 6], pivot=[3, 0, -4.5], rotation=[-20, 0, -80]),
            cube([-4, 0, -5.5], [2, 3, 2], [24, 12], pivot=[-3, 0, -4.5], rotation=[-20, 0, 80])]},
    ]))


if __name__ == "__main__":
    leg_fast()
    leg_jumper()
    leg_armored()
    leg_strider()
    leg_paddle()
    wing_membrane()
    wing_feather()
    wing_stub()
    fin_dorsal()
    fin_side()
    fin_tail()
    detail_tail_club()
    print("wrote locomotion parts to", ROOT)
