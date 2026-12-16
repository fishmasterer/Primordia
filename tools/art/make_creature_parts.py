"""Creature-stage variety parts (0.18.0): two mouths, four head and back details, a tail tip, a mantis arm and an
insect leg, in the same Tidepool style as make_head_parts.py and make_locomotion.py.

Usage: python3 tools/art/make_creature_parts.py [part ...]   (from the repository root)

Conventions are the ones in make_head_parts.py (mouth, detail and arm sockets) and make_locomotion.py (legs and
tail tips): five greys, box UV, red/green/blue/black masks, light from above.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from make_parts import (HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, MOUTH, MOUTH_DEEP,  # noqa: E402
                        ROOT, Sheet, paint_cube, cube, geo, write_geo)
from make_head_parts import Part, shade, horn, grey, fix, deg, arm_bones, HORN_SH  # noqa: E402
from make_locomotion import plane, leg_geo  # noqa: E402


# ------------------------------------------------------------------------------------------------ mouths
# Socket: the head's lower front edge. +Y up into the head, -Z forward.

def mouth_mandibles():
    """An insect's mouth: a short plated face over a small jaw, flanked by two hooked mandibles in the detail
    colour with off-white tips that swing in from the sides. Idle: a nervous scissor; bite: open wide, clamp."""
    p = Part("mouth_mandibles")
    p.bone("jaw", pivot=(0, 0, 1))
    p.bone("mandible_l", pivot=(-3, 0.5, -3))
    p.bone("mandible_r", pivot=(3, 0.5, -3))

    def face_plate(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                return grey(DEEP)
            return grey(LIGHT if y == 0 else MID, ACCENT if x in (0, fw - 1) else BASE)
        if face == "up" and y == fh - 1:
            return grey(HI)
        if face == "down":
            return fix(MOUTH)
        return None

    def mandible(face, x, y, fw, fh):
        if face == "up":
            return grey(LIGHT, DETAIL)
        if face == "down":
            return grey(SHADOW, DETAIL)
        return grey(MID if y == 0 else SHADOW, DETAIL)

    def jaw(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 2 else MOUTH)
        return grey(MID if y == 0 else SHADOW, ACCENT)

    p.box("socket", [-3, 0, -4], [6, 3, 5], shade(BASE, override=face_plate))
    p.box("jaw", [-2, -1.5, -3], [4, 2, 4], shade(ACCENT, override=jaw))
    # Each mandible: a 2x2 shaft reaching forward and a hooked tip turned inward.
    p.box("mandible_l", [-4, -0.5, -7], [2, 2, 4], shade(DETAIL, override=mandible))
    p.box("mandible_l", [-3, -0.5, -8], [2, 2, 1], horn())
    p.box("mandible_r", [2, -0.5, -7], [2, 2, 4], shade(DETAIL, override=mandible))
    p.box("mandible_r", [1, -0.5, -8], [2, 2, 1], horn())
    yaw = lambda v: [0, v, 0]  # noqa: E731
    p.clip("bite", 1.0, {"mandible_l": [(0, yaw(0)), (0.3, yaw(35)), (0.45, yaw(35)), (0.52, yaw(-12)), (0.62, yaw(0)), (1, yaw(0))],
                         "mandible_r": [(0, yaw(0)), (0.3, yaw(-35)), (0.45, yaw(-35)), (0.52, yaw(12)), (0.62, yaw(0)), (1, yaw(0))],
                         "jaw": [(0, deg(0)), (0.3, deg(-15)), (0.5, deg(0)), (1, deg(0))]})
    p.clip("idle", 0.8, {"mandible_l": [(0, yaw(0)), (0.1, yaw(18)), (0.2, yaw(-6)), (0.3, yaw(14)), (0.4, yaw(0)), (0.8, yaw(0))],
                         "mandible_r": [(0, yaw(0)), (0.1, yaw(-18)), (0.2, yaw(6)), (0.3, yaw(-14)), (0.4, yaw(0)), (0.8, yaw(0))]})
    return p.build(32)


def mouth_proboscis():
    """A nectar sipper: a rounded muzzle drawing out into a long, thin, slightly drooping tube in the accent colour,
    ringed in the detail colour, with a dark tip. No jaw to speak of. Idle: the tube probes up and down."""
    p = Part("mouth_proboscis")
    p.bone("jaw", pivot=(0, 1.5, -4))  # the tube: the look's plain bite lifts it like a jaw

    def muzzle(face, x, y, fw, fh):
        if face == "north" and y == fh - 1:
            return grey(SHADOW)
        if face == "up" and y == fh - 1:
            return grey(HI)
        if face == "down":
            return grey(SHADOW)
        return None

    def tube(face, x, y, fw, fh):
        if face in ("north", "south"):
            return grey(DEEP, DETAIL)  # the tip opening (front) and the root (hidden)
        if face in ("east", "west", "up", "down") and x % 3 == 1 and face in ("up", "down"):
            return grey(MID, DETAIL)
        if face in ("east", "west") and x % 3 == 1:
            return grey(MID if y == 0 else SHADOW, DETAIL)  # rings
        return None

    p.box("socket", [-3, 0, -4], [6, 3, 5], shade(BASE, override=muzzle))
    p.box("jaw", [-1, 0.5, -11], [2, 2, 7], shade(ACCENT, override=tube), rotation=[-10, 0, 0], pivot=[0, 1.5, -4])
    p.clip("idle", 2.4, {"jaw": [(0, deg(0)), (0.5, deg(8)), (0.9, deg(-6)), (1.3, deg(4)), (1.7, deg(0)), (2.4, deg(0))]})
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.3, deg(18)), (0.45, deg(-10)), (0.6, deg(0)), (1, deg(0))]})
    return p.build(32)


# ------------------------------------------------------------------------------------------------ details
# Socket: the body or head surface. +Y is outward, -Z toward the head.

def detail_antlers():
    """One antler per placement (mirror for a pair): a 3x3 burr ring, a beam rising and sweeping back, and three
    off-white tines branching forward and up. Reads as a deer or elk from across a field."""
    p = Part("detail_antlers")
    p.bone("beam", pivot=(0, 1, 0), rotation=[20, 0, 12])
    p.bone("beam_top", parent="beam", pivot=(0, 5, 0), rotation=[30, 0, 0])

    def burr(face, x, y, fw, fh):
        return grey(LIGHT if face == "up" or y == 0 else MID, DETAIL)

    def beam(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west"):
            return grey(LIGHT if y < 1 else MID if y < fh - 1 else SHADOW, ACCENT)
        return None

    p.box("socket", [-1.5, -1, -1.5], [3, 2, 3], shade(DETAIL, override=burr))
    p.box("beam", [-1, 1, -1], [2, 4, 2], shade(ACCENT, override=beam))
    p.box("beam", [-0.5, 2, -3], [1, 1, 2], horn())                       # brow tine, forward
    p.box("beam_top", [-1, 5, -1], [2, 3, 2], shade(ACCENT, override=beam))
    p.box("beam_top", [-0.5, 6, -3], [1, 2, 1], horn(), rotation=[-35, 0, 0], pivot=[0, 6, -1])
    p.box("beam_top", [-0.5, 8, -0.5], [1, 2, 1], horn())
    return p.build(32)


def detail_crest():
    """A head crest: a tall, thin blade running front to back along the skull, like a cassowary or a crested
    lizard. Accent membrane with a detail rim and three stripes. Lies a little back at rest; stands tall on flare."""
    p = Part("detail_crest")
    p.bone("crest", pivot=(0, 0, 2), rotation=[25, 0, 0])

    def blade(a, b, na, nb):
        # a: 0 at the front, b: 0 at the bottom. A rounded fin shape, tallest a third of the way back.
        peak = na / 3.0
        top = nb - 1 - int(abs(a - peak) * 0.9)
        if b > top:
            return None
        if b == top:
            return (LIGHT, DETAIL)
        if a % 3 == 2 and b > 1:
            return (SHADOW, DETAIL)
        return (MID if b < 2 else LIGHT, ACCENT)

    def base(face, x, y, fw, fh):
        return grey(LIGHT if face == "up" else MID, DETAIL)

    p.box("socket", [-1, -1, -4], [2, 2, 8], shade(DETAIL, override=base))
    p.box("crest", [0, 0, -5], [0, 8, 10], lambda s, u, v, w, h, d: plane(s, u, v, [w, h, d], blade))
    p.clip("flare", 1.0, {"crest": [(0, deg(0)), (0.15, deg(-30)), (0.2, deg(-26)), (0.65, deg(-26)), (1.0, deg(0))]})
    return p.build(32)


def detail_antennae():
    """Feelers: a pair of thin, jointed stalks from one base, each ending in a glowing knob. Leaning forward over
    the face; they sway on their own and twitch upright on flare."""
    p = Part("detail_antennae")
    p.bone("feeler_l", pivot=(-1, 1, 0), rotation=[-35, 0, 20])
    p.bone("feeler_r", pivot=(1, 1, 0), rotation=[-35, 0, -20])
    p.bone("tip_l", parent="feeler_l", pivot=(-1, 6, 0), rotation=[-30, 0, 0])
    p.bone("tip_r", parent="feeler_r", pivot=(1, 6, 0), rotation=[-30, 0, 0])

    def stalk(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west") and y % 2 == 1:
            return grey(SHADOW, DETAIL)
        return None

    def knob(face, x, y, fw, fh):
        def paint(s, px, py):
            s.grey(px, py, HI if face == "up" or y == 0 else LIGHT, ACCENT)
            if face == "up":
                s.glow.putpixel((px, py), (255, 255, 255, 200))  # a glowing cap; the style keeps glow under 5%
        return paint

    p.box("socket", [-2, -1, -1], [4, 2, 2], shade(BASE))
    for side, x in (("l", -1), ("r", 1)):
        p.box(f"feeler_{side}", [x - 0.5, 1, -0.5], [1, 5, 1], shade(BASE, top_edge=False, override=stalk))
        p.box(f"tip_{side}", [x - 0.5, 6, -0.5], [1, 4, 1], shade(BASE, top_edge=False, override=stalk))
        p.box(f"tip_{side}", [x - 1, 10, -1], [2, 2, 2], shade(ACCENT, override=knob))
    sway_l = [(0, [0, 0, 0]), (0.8, [6, 0, 5]), (1.6, [-4, 0, -3]), (2.4, [0, 0, 0])]
    sway_r = [(0, [0, 0, 0]), (0.8, [-4, 0, -4]), (1.6, [6, 0, 5]), (2.4, [0, 0, 0])]
    p.clip("idle", 2.4, {"tip_l": sway_l, "tip_r": sway_r})
    p.clip("flare", 1.0, {"feeler_l": [(0, deg(0)), (0.15, deg(30)), (0.65, deg(26)), (1.0, deg(0))],
                          "feeler_r": [(0, deg(0)), (0.15, deg(30)), (0.65, deg(26)), (1.0, deg(0))]})
    return p.build(32, glow=True)


def detail_sail():
    """A back sail: a tall membrane held up by six spines, like a dimetrodon or a sailfin lizard. The spines are
    off-white and poke 1 px past the scalloped edge; the membrane is accent with detail bands. Folds part-way
    down at rest and fans fully upright on flare."""
    p = Part("detail_sail")
    p.bone("sail", pivot=(0, 0, 0), rotation=[0, 0, 0])
    spines = [1, 4, 7, 10, 13, 16]
    heights = {1: 6, 4: 10, 7: 13, 10: 13, 13: 10, 16: 6}

    def membrane(a, b, na, nb):
        # a: z from the front (0..na-1), b: y from the bottom.
        if a in heights:
            if b <= heights[a]:
                return ("fixed", TOOTH) if b == heights[a] else (LIGHT, DETAIL)
            return None
        # Between two spines the edge sags a pixel below the lower neighbour.
        left = max(s for s in spines if s <= a) if a >= spines[0] else spines[0]
        right = min(s for s in spines if s >= a) if a <= spines[-1] else spines[-1]
        top = min(heights[left], heights[right]) - 2
        if b > top:
            return None
        if b == top:
            return (LIGHT, ACCENT)
        return (MID if b < 3 else LIGHT, ACCENT)

    def ridge(face, x, y, fw, fh):
        return grey(LIGHT if face == "up" else MID, DETAIL)

    p.box("socket", [-1, -1, -9], [2, 2, 18], shade(DETAIL, override=ridge))
    p.box("sail", [0, 0, -9], [0, 14, 18], lambda s, u, v, w, h, d: plane(s, u, v, [w, h, d], membrane))
    p.clip("flare", 1.0, {"sail": [(0, [0, 0, 0]), (0.1, [0, 0, 6]), (0.2, [0, 0, -6]), (0.3, [0, 0, 4]), (0.4, [0, 0, 0]), (1.0, [0, 0, 0])]})
    p.clip("idle", 3.0, {"sail": [(0, [0, 0, 0]), (1.5, [0, 0, 4]), (3.0, [0, 0, 0])]})
    return p.build(64)


# ------------------------------------------------------------------------------------------------ tail tip
# Like detail_tail_club: one tail_end bone at the tip of the tail, -Z pointing back along the tail.

def detail_tail_spikes():
    """A spiked tail tip: a short tapering tail end carrying four off-white spikes splayed out in an X, like a
    stegosaur's. Swings with the tail and slams on attack."""
    s = Sheet(32, 32)
    paint_cube(s, 0, 0, 3, 3, 4, BASE)  # 14x7: the tail end

    def spike(face, x, y, fw, fh):
        if face == "up":
            return lambda sh, px, py: sh.fixed(px, py, TOOTH)
        return lambda sh, px, py: sh.fixed(px, py, TOOTH if y < fh // 2 else HORN_SH)
    paint_cube(s, 0, 8, 1, 6, 1, BASE, override=spike)   # 4x7
    paint_cube(s, 4, 8, 1, 6, 1, BASE, override=spike)
    paint_cube(s, 8, 8, 1, 6, 1, BASE, override=spike)
    paint_cube(s, 12, 8, 1, 6, 1, BASE, override=spike)

    def band(face, x, y, fw, fh):
        if face in ("east", "west", "up") and (x % 2 == 0):
            return lambda sh, px, py: sh.grey(px, py, MID, ACCENT)
        return None
    paint_cube(s, 16, 0, 2, 2, 3, BASE, override=band)   # 10x5: the tip
    folder = os.path.join(ROOT, "detail_tail_spikes")
    s.save(folder)
    write_geo(folder, geo("detail_tail_spikes", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "tail_end", "parent": "socket", "pivot": [0, 0, 0], "cubes": [
            cube([-1.5, -1.5, -4], [3, 3, 4], [0, 0]),
            cube([-1, -1, -7], [2, 2, 3], [16, 0]),
            cube([0.5, 1, -3.5], [1, 6, 1], [0, 8], pivot=[1, 1, -3], rotation=[-35, 0, -40]),
            cube([-1.5, 1, -3.5], [1, 6, 1], [4, 8], pivot=[-1, 1, -3], rotation=[-35, 0, 40]),
            cube([0.5, 1, -6], [1, 6, 1], [8, 8], pivot=[1, 1, -5.5], rotation=[-45, 0, -40]),
            cube([-1.5, 1, -6], [1, 6, 1], [12, 8], pivot=[-1, 1, -5.5], rotation=[-45, 0, 40])]},
    ]))


# ------------------------------------------------------------------------------------------------ arms

def arm_scythe():
    """A mantis arm: a thin upper arm and forearm, and a long folded blade in the detail colour with an off-white
    serrated inner edge. It hangs folded against the forearm and flicks out straight on the strike."""
    p = Part("arm_scythe")
    w = arm_bones(p, (3, 5, 3), (2, 5, 2), BASE, ACCENT)
    b = p.bone("grip_0", parent="hand", pivot=(0, w, 0))

    def blade(face, x, y, fw, fh):
        if face == "north":
            return fix(TOOTH) if y % 2 == 0 else fix(HORN_SH)  # serrations
        if face == "up":
            return grey(LIGHT, DETAIL)
        if y >= fh - 1:
            return fix(TOOTH)
        return grey(MID if y < fh // 2 else SHADOW, DETAIL)

    p.box("hand", [-1.5, w - 2, -1.5], [3, 2, 3], shade(ACCENT))
    p.box(b, [-1, w - 10, -1], [2, 8, 2], shade(DETAIL, override=blade))
    # Folded (0): the blade lies back up along the forearm; struck (1): it flicks out straight ahead.
    p.clip("grip", 1.0, {"grip_0": [(0, deg(160)), (1.0, deg(20))]})
    return p.build(32)


# ------------------------------------------------------------------------------------------------ legs

def leg_insect():
    """A bug leg: a short knobbed coxa, a thin thigh in the detail colour, a long, banded shin with a row of
    off-white spines down the back, and a single hooked claw for a foot. Light and quick."""
    s = Sheet(32, 32)

    def thigh(face, x, y, fw, fh):
        if face in ("east", "west") and y == 0:
            return lambda sh, px, py: sh.grey(px, py, LIGHT, DETAIL)
        return None

    def shin(face, x, y, fw, fh):
        if face == "south" and y % 2 == 1:
            return lambda sh, px, py: sh.fixed(px, py, TOOTH)  # spines on the back edge
        if face in ("east", "west") and y % 3 == 0:
            return lambda sh, px, py: sh.grey(px, py, SHADOW, ACCENT)  # bands
        return None

    def claw(face, x, y, fw, fh):
        return lambda sh, px, py: sh.fixed(px, py, TOOTH if y == 0 or face == "up" else HORN_SH)

    paint_cube(s, 0, 0, 3, 2, 3, DETAIL)                                   # 12x5: coxa knob
    paint_cube(s, 12, 0, 2, 7, 2, DETAIL, top_edge=False, override=thigh)  # 8x9
    paint_cube(s, 0, 10, 2, 9, 2, BASE, top_edge=False, override=shin)    # 8x11
    paint_cube(s, 20, 0, 2, 1, 3, BASE, override=claw)                     # 10x4: foot claw
    folder = os.path.join(ROOT, "leg_insect")
    s.save(folder)
    write_geo(folder, leg_geo("leg_insect", 32, 32,
                              [cube([-1, -7, -1], [2, 7, 2], [12, 0]),
                               cube([-1.5, -1, -1.5], [3, 2, 3], [0, 0])],
                              [cube([-1, -16, -1], [2, 9, 2], [0, 10])],
                              [cube([-1, -17, -2.5], [2, 1, 3], [20, 0])]))


ALL = [mouth_mandibles, mouth_proboscis, detail_antlers, detail_crest, detail_antennae, detail_sail,
       detail_tail_spikes, arm_scythe, leg_insect]

if __name__ == "__main__":
    only = set(sys.argv[1:])
    for fn in ALL:
        if not only or fn.__name__ in only:
            fn()
    print("wrote", ROOT)
