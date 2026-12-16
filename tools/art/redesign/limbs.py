"""Redesigned legs, arms, wings and fins."""
import math

from kit import (Part, finish, sh, dark, rings, pale_top, front_tip, under, pl, chain, horn, grey, fix, leg_bones, toes,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, SIDES)
from make_head_parts import arm_bones


# ------------------------------------------------------------------------------------------------ legs
# Thigh and shin stretch to the solved leg; everything else keeps its pixels and rides along. Feet: ground is y = 0,
# the first foot box sets how high the ankle stands (a tall first box is a raised heel: the animal walks on its toes).

def leg_stout():
    """A pillar leg: a broad shoulder cap, a knee pad and a round foot with three blunt nails."""
    p = Part("leg_stout")
    k = leg_bones(p, (4, 6, 5), (3, 6, 4))
    p.box("ik_upper", [-2.5, -3, -3], [5, 3, 6], sh(BASE))                      # shoulder cap
    p.box("ik_lower", [-2, k - 2, -3], [4, 2, 1], sh(ACCENT))                   # knee pad
    p.box("ik_foot", [-2.5, 0, -2.5], [5, 2, 5], under(BASE, ACCENT))
    for x in (-2.5, -0.5, 1.5):
        p.box("ik_foot", [x, 0, -3.5], [1, 2, 1], horn())
    finish(p, "LEG", 0.85, "legs", view="side")


def leg_fast():
    """A runner (redraws leg_fast): a deep haunch, a thin shin with a hock spur, a raised heel and three long clawed toes."""
    p = Part("leg_fast")
    k = leg_bones(p, (3, 7, 4), (2, 7, 2))
    p.box("ik_upper", [-2, -4, -2.5], [4, 4, 5], sh(BASE))                      # haunch
    p.box("ik_lower", [-0.5, k - 3, 0.5], [1, 2, 2], horn(), rotation=[35, 0, 0], pivot=[0, k - 1, 1])  # hock spur
    p.box("ik_foot", [-1, 0, -1], [2, 3, 2], dark(BASE))                        # raised heel
    toes(p, (-1.5, 0, 1.5), length=3, z0=-0.5)
    p.box("ik_foot", [-0.5, 1, 0.5], [1, 1, 2], front_tip(BASE, 0), rotation=[-30, 180, 0], pivot=[0, 1.5, 0.5])  # dewclaw
    finish(p, "LEG", 1.1, "legs", view="side")


def leg_jumper():
    """A spring: a huge haunch, a thin shin and a long two-toed foot that lies along the ground."""
    p = Part("leg_jumper")
    k = leg_bones(p, (4, 6, 5), (2, 8, 2))
    p.box("ik_upper", [-2.5, -5, -2], [5, 5, 6], rings(BASE, ACCENT, 4, 2))     # haunch
    p.box("ik_lower", [-1.5, k - 2, -1.5], [3, 2, 3], sh(DETAIL))               # knee knob
    p.box("ik_foot", [-1, 0, -3], [2, 2, 5], dark(BASE))                        # long foot
    toes(p, (-1, 1), length=3, z0=-2.5, splay=8)
    p.box("ik_foot", [-0.5, 1.5, 1.5], [1, 1, 2], horn(), rotation=[-25, 0, 0], pivot=[0, 2, 1.5])  # heel spur
    finish(p, "LEG", 1.0, "legs", view="side")


def leg_armored():
    """An armoured leg: two overlapping plates down the thigh, a knee spike, a shin guard and a broad nailed foot."""
    p = Part("leg_armored")
    k = leg_bones(p, (5, 6, 5), (4, 6, 4))
    p.box("ik_upper", [1.5, -3, -3], [2, 3, 6], sh(ACCENT))                     # upper plate
    p.box("ik_upper", [1.5, -6, -2.5], [2, 3, 5], dark(ACCENT))                 # lower plate tucked under it
    p.box("ik_lower", [-1, k - 1.5, -4], [2, 2, 2], horn(), rotation=[-30, 0, 0], pivot=[0, k, -2])  # knee spike
    p.box("ik_lower", [-1.5, k - 4, -3], [3, 2, 1], sh(ACCENT))                 # shin guard, clear of the ground
    p.box("ik_foot", [-3, 0, -3], [6, 2, 6], under(BASE, ACCENT))
    for x in (-3, -1, 1):
        p.box("ik_foot", [x, 0, -4], [2, 2, 1], horn())
    finish(p, "LEG", 0.88, "legs", view="side")


def leg_strider():
    """A stilt: a short feathered thigh, a very long thin shin with a knobbly knee, and a wide bird foot with a back toe."""
    p = Part("leg_strider")
    k = leg_bones(p, (3, 6, 3), (2, 10, 2), lo_paint=rings(ACCENT, DETAIL, 3))

    def tuft(a, b, na, nb):
        if b < (a + 1) // 2 or (a == na - 1 and b % 2 == 0):
            return None
        return (LIGHT if b == nb - 1 else MID if (a + b) % 3 else SHADOW, BASE)
    p.box("ik_upper", [0, -6, 1.5], [0, 5, 3], pl(tuft))                        # feather tuft behind the thigh
    p.box("ik_lower", [-1.5, k - 2, -1.5], [3, 2, 3], sh(DETAIL))               # knee
    p.box("ik_foot", [-1, 0, -1], [2, 2, 2], sh(ACCENT))
    toes(p, (-1.5, 0, 1.5), length=4, z0=-0.5, splay=28, ch=ACCENT)
    p.box("ik_foot", [-0.5, 0, 0.5], [1, 1, 3], front_tip(ACCENT, 1), rotation=[0, 180, 0], pivot=[0, 0, 1])  # back toe
    finish(p, "LEG", 1.4, "legs", view="side")


def leg_paddle():
    """A swimmer's leg: short and thick, a fringe fin behind the thigh, and a wide webbed foot with three toe rays."""
    p = Part("leg_paddle")
    k = leg_bones(p, (4, 5, 4), (3, 5, 3))

    def fringe(a, b, na, nb):
        if a > 1 + (b * 2) // nb + (b % 2):
            return None
        return (LIGHT if a == 0 else MID, ACCENT)
    p.box("ik_upper", [0, -4, 2], [0, 4, 3], pl(fringe))                       # on the thigh: a bent shin never digs it into the ground

    def web(a, b, na, nb):
        # a: x from the inner edge, b: z from the front. Toe rays fan from the back middle to the front edge.
        cx = (na - 1) / 2
        depth = nb - 1 - b
        half = 1.5 + depth * 0.5
        if abs(a - cx) > half:
            return None
        ray = any(abs((a - cx) - s * depth * 0.45) < 0.55 for s in (-1, 0, 1))
        if b == 0 and not ray:
            return None                                                        # scallops between the toes
        if ray:
            return ("fixed", TOOTH) if b == 0 else (LIGHT, BASE)
        return (MID if b > 1 else SHADOW, ACCENT)
    p.box("ik_foot", [-2, 0, -2], [4, 2, 3], sh(BASE))
    p.box("ik_foot", [-4.5, 0.5, -8], [9, 0, 7], pl(web))
    for x in (-3, 0, 3):
        p.box("ik_foot", [x - 0.5, 0, -5 - (1 if x == 0 else 0)], [1, 1, 4], sh(BASE),
              rotation=[0, -x * 7, 0], pivot=[x * 0.3, 0, -2])
    finish(p, "LEG", 0.75, "legs", view="side")


def leg_padded():
    """A stalker's leg: a furred thigh, a ruff at the ankle and a big soft paw with four toes and sheathed claws."""
    p = Part("leg_padded")
    k = leg_bones(p, (4, 6, 5), (3, 6, 3))

    def fur(a, b, na, nb):
        if b < a or (b == a and a % 2):
            return None
        return (LIGHT if b == nb - 1 else MID, BASE)
    p.box("ik_upper", [0, -6, 2.5], [0, 6, 3], pl(fur))
    p.box("ik_upper", [-2.5, -3, -3], [5, 3, 6], sh(BASE))
    p.box("ik_foot", [-2.5, 0, -2], [5, 2, 4], under(BASE, ACCENT))            # paw
    p.box("ik_foot", [-2, 2, -1.5], [4, 1, 4], sh(ACCENT))                     # ankle ruff
    for x in (-2.5, -1.25, 0.25, 1.5):
        p.box("ik_foot", [x, 0, -3.5 - (0.5 if abs(x + 0.5) < 1 else 0)], [1, 2, 2], front_tip(BASE, 1))
    finish(p, "LEG", 0.95, "legs", view="side")


def leg_talon():
    """New. A raptor's leg: a feathered thigh, a scaled shin, two gripping toes and one raised sickle claw."""
    p = Part("leg_talon")
    k = leg_bones(p, (3, 6, 5), (2, 8, 2), lo_paint=rings(ACCENT, DETAIL, 2))

    def feathers(a, b, na, nb):
        if b < a // 2 or (b == a // 2 and a % 2 == 0):
            return None
        return (LIGHT if (a + b) % 4 == 0 else MID, BASE)
    p.box("ik_upper", [0, -7, 2], [0, 6, 4], pl(feathers))
    p.box("ik_upper", [-2, -3, -3], [4, 3, 6], sh(BASE))
    p.box("ik_foot", [-1, 0, -1], [2, 3, 2], sh(ACCENT))                       # raised heel
    for x in (0.5, 2):
        p.box("ik_foot", [x - 0.5, 0, -4.5], [1, 1, 4], sh(ACCENT), rotation=[0, -x * 9, 0], pivot=[x, 0, -0.5])
        p.box("ik_foot", [x - 0.5, -0.2, -6.3], [1, 1, 2], horn(), rotation=[20, -x * 9, 0], pivot=[x, 0, -0.5])
    # The sickle: a short raised toe and a big hooked claw held clear of the ground.
    p.box("ik_foot", [-2, 1.5, -3], [1, 1, 3], sh(ACCENT), rotation=[25, 14, 0], pivot=[-1.5, 2, -0.5])
    p.box("ik_foot", [-2, 1.2, -4.5], [1, 3, 1], horn(), rotation=[-25, 14, 0], pivot=[-1.5, 2.8, -3.5])
    p.box("ik_foot", [-2, 0.4, -5.5], [1, 2, 1], horn(), rotation=[-60, 14, 0], pivot=[-1.5, 1.6, -4.5])
    p.box("ik_foot", [-0.5, 0, 0.5], [1, 1, 3], front_tip(ACCENT, 1), rotation=[0, 180, 0], pivot=[0, 0, 1])
    finish(p, "LEG", 1.15, "legs", view="side")


def leg_insect():
    """New. A jointed crawler leg: a hard thigh, a spined shin and a two-hooked point for a foot."""
    p = Part("leg_insect")
    k = leg_bones(p, (3, 7, 3), (2, 8, 2), up_paint=rings(BASE, ACCENT, 3, 1), lo_paint=sh(DETAIL, top=False))
    p.box("ik_lower", [-1.5, k - 2, -1.5], [3, 2, 3], sh(ACCENT))              # joint
    for i, y in enumerate((k - 3.5, k - 5.5, k - 7.5)):
        p.box("ik_lower", [-0.5, y, 0.5], [1, 1, 2], horn(), rotation=[-35, 0, 0], pivot=[0, y + 0.5, 1])  # spines
    p.box("ik_foot", [-0.5, 0, -0.5], [1, 2, 1], horn())
    p.box("ik_foot", [-1.5, 0, -2], [1, 1, 2], horn(), rotation=[0, 25, 0], pivot=[-1, 0, -0.5])
    p.box("ik_foot", [0.5, 0, -2], [1, 1, 2], horn(), rotation=[0, -25, 0], pivot=[1, 0, -0.5])
    finish(p, "LEG", 1.05, "legs", view="side")


# ------------------------------------------------------------------------------------------------ arms
# Upper arm and forearm stretch between the joints (one box each). The hand bone hangs from the wrist: -Y runs on
# from the forearm, -Z is the palm side. Bones named grip_* close with the grip clip.

def cuff(p, w, ch=ACCENT):
    p.box("hand", [-2, w - 1, -2], [4, 2, 4], sh(ch))


def arm_claw():
    """A raking hand: a wrist cuff, a narrow palm and three two-jointed fingers ending in long hooked claws."""
    p = Part("arm_claw")
    w = arm_bones(p, (4, 5, 4), (3, 6, 3), BASE, BASE)
    cuff(p, w)
    p.box("hand", [-2.5, w - 3, -1.5], [5, 2, 3], under(BASE, ACCENT))
    for i, x in enumerate((-2, 0, 2)):
        chain(p, f"grip_{i}_", "hand", (x, w - 3, 0),
              [(3, 1, 2, [12, 0, -x * 6]), (3, 1, 1, [35, 0, 0]), (2, 1, 1, [40, 0, 0])],
              lambda j, n: sh(BASE) if j == 0 else horn(), sign=-1)
    p.clip("grip", 1.0, {f"grip_{i}_0": [(0, [0, 0, 0]), (1.0, [45, 0, 0])] for i in range(3)})
    finish(p, "ARM", 0.7, "arms", 0.8, 105, True)


def arm_pincer():
    """A crusher claw: a swollen fist, a thick hooked upper finger and a thin lower one, toothed along the inside."""
    p = Part("arm_pincer")
    w = arm_bones(p, (4, 5, 4), (3, 5, 3), BASE, ACCENT)
    cuff(p, w, DETAIL)
    p.box("hand", [-2, w - 5, -2.5], [4, 4, 5], rings(ACCENT, DETAIL, 3, 1))
    up = chain(p, "grip_0_", "hand", (0, w - 5, 1), [(4, 3, 3, [-10, 0, 0]), (3, 2, 2, [22, 0, 0]), (2, 1, 1, [35, 0, 0])],
               lambda j, n: sh(ACCENT) if j == 0 else horn(), sign=-1)
    chain(p, "grip_1_", "hand", (0, w - 5, -1.5), [(4, 2, 2, [14, 0, 0]), (3, 1, 1, [-22, 0, 0])],
          lambda j, n: sh(ACCENT) if j == 0 else horn(), sign=-1)
    p.clip("grip", 1.0, {"grip_0_0": [(0, [-8, 0, 0]), (1.0, [18, 0, 0])], "grip_1_0": [(0, [0, 0, 0]), (1.0, [-20, 0, 0])]})
    finish(p, "ARM", 0.6, "arms", 0.8, 105, True)


def arm_grasper():
    """A holding hand: a slim wrist, three long fingers that curl, and a thumb set across the palm."""
    p = Part("arm_grasper")
    w = arm_bones(p, (3, 6, 3), (2, 6, 2), BASE, BASE)
    p.box("hand", [-1.5, w - 0.5, -1.5], [3, 1, 3], sh(DETAIL))
    p.box("hand", [-2, w - 2.5, -1], [4, 2, 2], under(BASE, ACCENT))
    for i, x in enumerate((-1.5, 0, 1.5)):
        chain(p, f"grip_{i}_", "hand", (x, w - 2.5, 0),
              [(3, 1, 1, [10, 0, -x * 8]), (2, 1, 1, [30, 0, 0]), (2, 1, 1, [30, 0, 0])],
              lambda j, n: sh(ACCENT) if j < n - 1 else sh(DETAIL), sign=-1)
    chain(p, "grip_3_", "hand", (0, w - 1.5, -1), [(2, 1, 1, [75, 0, 0]), (2, 1, 1, [-40, 0, 0])],
          lambda j, n: sh(ACCENT) if j == 0 else sh(DETAIL), sign=-1)
    p.clip("grip", 1.0, {f"grip_{i}_0": [(0, [0, 0, 0]), (1.0, [50, 0, 0])] for i in range(3)})
    finish(p, "ARM", 0.75, "arms", 0.8, 105, True)


def arm_scythe():
    """New. A striking blade: a hinged wrist and a long three-step blade that hooks toward the palm, barbed down its back."""
    p = Part("arm_scythe")
    w = arm_bones(p, (3, 6, 4), (2, 6, 3), BASE, ACCENT)
    cuff(p, w, DETAIL)

    def blade(j, n):
        def o(face, x, y, fw, fh):
            if face == "north":
                return fix(TOOTH)                                               # the cutting edge
            if face in ("east", "west"):
                front = x >= fw - 1 if face == "east" else x == 0
                return fix(TOOTH) if front else fix(HORN_SH) if j == n - 1 else grey(MID if y % 3 else SHADOW, DETAIL)
            return None
        return sh(DETAIL, o)
    chain(p, "grip_0_", "hand", (0, w - 1, 0), [(6, 1, 4, [-28, 0, 0]), (6, 1, 3, [24, 0, 0]), (4, 1, 2, [26, 0, 0]),
                                                (3, 1, 1, [26, 0, 0])], blade, sign=-1)
    for i, y in enumerate((w - 3, w - 6)):
        p.box("grip_0_0", [-0.5, y - 2, 1.5], [1, 2, 2], horn(), rotation=[40, 0, 0], pivot=[0, y, 2])  # barbs
    p.clip("grip", 1.0, {"grip_0_0": [(0, [0, 0, 0]), (1.0, [48, 0, 0])]})
    finish(p, "ARM", 0.8, "arms", 0.8, 105, True)


# ------------------------------------------------------------------------------------------------ wings
# +X runs out along the wing, -Z is the leading edge, membranes lie in XZ behind the bones. Bones wing_arm and
# wing_hand fold, beat and glide (LocomotionLook.wingPose).

def wing_bones(p, arm_l, hand_rot=-10):
    p.bone("wing_arm")
    p.bone("wing_hand", parent="wing_arm", pivot=(arm_l, 0, 0), rotation=[0, hand_rot, 0])


def fan_edge(theta, fingers, dip):
    """Radius of a fingered membrane's trailing edge at angle theta (degrees from the hand bone, toward the back)."""
    if theta <= fingers[0][0]:
        return fingers[0][1]
    for (a0, r0), (a1, r1) in zip(fingers, fingers[1:]):
        if theta <= a1:
            t = (theta - a0) / (a1 - a0)
            return r0 + (r1 - r0) * t - dip * math.sin(math.pi * t)
    return fingers[-1][1]


def wing_membrane():
    """A dragon wing: a thick arm, a clawed wrist, and three long fingers with a membrane scalloped between their tips."""
    p = Part("wing_membrane")
    arm, hand = 12, 16
    wing_bones(p, arm)
    fingers = [(4, 16.0), (40, 17.0), (80, 15.0)]

    def bone(face, x, y, fw, fh):
        return grey(HI) if face == "up" and y == fh - 1 else None

    def hand_web(a, b, na, nb):
        r, th = math.hypot(a + 0.5, b + 0.5), math.degrees(math.atan2(b + 0.5, a + 0.5))
        if r > fan_edge(th, fingers, 3.4):
            return None
        for fa, _ in fingers[1:]:
            if abs(r * math.sin(math.radians(th - fa))) < 0.6:
                return (LIGHT, DETAIL)                                          # finger
        if b == 0:
            return (SHADOW, ACCENT)
        return (MID if r < fan_edge(th, fingers, 3.4) - 1.2 else SHADOW, ACCENT)

    def arm_web(a, b, na, nb):
        depth = 10 + 5 * a / (na - 1) - 2.2 * math.sin(math.pi * a / (na - 1))
        if b >= depth:
            return None
        if b == 0:
            return (SHADOW, ACCENT)
        if a == 5 and b > 1:
            return (LIGHT, DETAIL)                                              # an elbow strut
        return (MID if b < depth - 1.2 else SHADOW, ACCENT)

    p.box("wing_arm", [0, -1, -1], [arm, 2, 2], sh(BASE, bone))
    p.box("wing_arm", [0, 0, 1], [arm, 0, 16], pl(arm_web))
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))                   # shoulder
    p.box("wing_arm", [arm - 1, 0, -3], [1, 1, 2], horn(), rotation=[0, -25, 0], pivot=[arm, 0, -1])  # wing claw
    p.box("wing_hand", [arm, -0.5, -1], [hand, 1, 2], sh(BASE, bone))
    p.box("wing_hand", [arm, 0, 0], [18, 0, 18], pl(hand_web))
    for fa, fr in fingers[1:]:
        p.box("wing_hand", [arm, -0.5, -0.5], [int(fr), 1, 1], sh(DETAIL), rotation=[0, -fa, 0], pivot=[arm, 0, 0])
    finish(p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=64)


def wing_feather():
    """A feathered wing: small covert feathers over long flight feathers, and three separate finger feathers at the tip."""
    p = Part("wing_feather")
    arm, hand = 9, 9
    wing_bones(p, arm, -14)

    def row(depth_fn, ch, ch_tip, every=2):
        def fn(a, b, na, nb):
            d = depth_fn(a, na)
            tip = d - (1 if a % every == every - 1 else 0)                     # each feather's rounded end
            if b >= tip:
                return None
            if b >= tip - 2:
                return (SHADOW if b == tip - 1 else MID, ch_tip)
            return (LIGHT if a % every == 0 else MID, ch)
        return fn
    p.box("wing_arm", [0, -1, -1], [arm, 2, 2], sh(BASE))
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))
    p.box("wing_arm", [0, 0.6, 0], [arm, 0, 5], pl(row(lambda a, na: 4 + (a * 2) // na, ACCENT, ACCENT)))       # coverts
    p.box("wing_arm", [0, 0, 1], [arm, 0, 11], pl(row(lambda a, na: 8 + (a * 3) // na, BASE, DETAIL, 3)))      # secondaries
    p.box("wing_hand", [arm, -0.5, -1], [hand, 1, 2], sh(BASE))
    p.box("wing_hand", [arm, 0.6, 0], [hand, 0, 5], pl(row(lambda a, na: 5 - (a * 3) // na, ACCENT, ACCENT)))
    p.box("wing_hand", [arm, 0, 1], [hand, 0, 12], pl(row(lambda a, na: 11 - (a * 2) // na, BASE, DETAIL, 3)))

    def quill(a, b, na, nb):
        if (b == nb - 1 and a != 1) or (b == 0 and a == 0):
            return None
        return (LIGHT, BASE) if a == 1 and b < nb - 3 else (SHADOW if b >= nb - 3 else MID, DETAIL)
    for i, ang in enumerate((-12, -34, -56)):
        p.box("wing_hand", [arm + hand - 1.5, -0.2 * i, 0], [3, 0, 11 - i], pl(quill), rotation=[0, 90 + ang, 0],
              pivot=[arm + hand - 1, 0, 0])
    finish(p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=64)


def wing_stub():
    """A winglet: too small to fly, with a membrane between two clawed fingers. It flutters."""
    p = Part("wing_stub")
    wing_bones(p, 4, -20)

    def web(a, b, na, nb):
        if b > 5 - abs(a - 4) * 0.8 or (b == 0):
            return None if b else (SHADOW, ACCENT)
        return (LIGHT, DETAIL) if a in (2, 6) else (MID, ACCENT)
    p.box("wing_arm", [0, -1, -1], [4, 2, 2], sh(BASE))
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))
    p.box("wing_arm", [0, 0, 1], [9, 0, 6], pl(web))
    p.box("wing_hand", [4, -0.5, -0.5], [4, 1, 1], sh(BASE))
    p.box("wing_hand", [8, -0.5, -0.5], [1, 1, 1], horn())
    p.box("wing_hand", [4, -0.5, -0.5], [4, 1, 1], sh(DETAIL), rotation=[0, -50, 0], pivot=[4, 0, 0])
    finish(p, "WING", 0.4, "arms", 0.62, 40, True, view="top")


# ------------------------------------------------------------------------------------------------ fins

def fin_dorsal():
    """A sail: five real spines of stepped height with a scalloped membrane hung between them."""
    p = Part("fin_dorsal")
    p.bone("fin")
    p.bone("fin_tip", parent="fin", pivot=(0, 5, 0))
    rays = [(-7, 6), (-4, 10), (-0.5, 12), (3, 10), (6, 6)]                     # (z, height)

    def web(a, b, na, nb):
        z = a - 7.5
        lo = max((r for r in rays if r[0] <= z + 0.5), key=lambda r: r[0], default=rays[0])
        hi = min((r for r in rays if r[0] >= z + 0.5), key=lambda r: r[0], default=rays[-1])
        t = 0 if hi[0] == lo[0] else (z + 0.5 - lo[0]) / (hi[0] - lo[0])
        top = lo[1] + (hi[1] - lo[1]) * t - 2.2 * math.sin(math.pi * t) - 1
        if b > top or z < -7.5 or z > 6.5:
            return None
        return (LIGHT if b > top - 1 else MID if b > 1 else SHADOW, ACCENT)
    p.box("fin", [0, 0, -8], [0, 12, 15], pl(web))
    p.box("fin", [-1, -1, -8], [2, 2, 15], sh(BASE))
    for z, h in rays:
        p.box("fin", [-0.5, 0, z], [1, h - 2, 1], sh(DETAIL), rotation=[12 if z > 0 else -4, 0, 0], pivot=[0, 0, z + 0.5])
        p.box("fin_tip" if h > 8 else "fin", [-0.5, h - 2.5, z], [1, 3, 1], horn(), rotation=[12 if z > 0 else -4, 0, 0],
              pivot=[0, 0, z + 0.5])
    finish(p, "FIN", 0.6, "tail", 0.5, 0, False, min_w=64)


def fin_side():
    """A side fin: a short arm and a rayed blade with a notched trailing edge."""
    p = Part("fin_side")
    p.bone("fin")

    def blade(a, b, na, nb):
        edge = 3 + a * 0.6 - (1 if a % 3 == 2 else 0)
        if b >= edge or a + b < 1:
            return None
        return (LIGHT, DETAIL) if a % 3 == 0 and b > 0 else (MID if b else SHADOW, ACCENT)
    p.box("fin", [-1, 0, -1], [2, 3, 2], sh(BASE))
    p.box("fin", [-0.5, 2, -0.5], [1, 7, 1], sh(BASE), rotation=[30, 0, 0], pivot=[0, 2, 0])
    p.box("fin", [0, 2, 0], [0, 9, 8], pl(lambda a, b, na, nb: blade(b, a, nb, na)), rotation=[30, 0, 0], pivot=[0, 2, 0])
    finish(p, "FIN", 0.4, "tail", 0.6, 95, True)


ALL = [leg_stout, leg_fast, leg_jumper, leg_armored, leg_strider, leg_paddle, leg_padded, leg_talon, leg_insect,
       arm_claw, arm_pincer, arm_grasper, arm_scythe, wing_membrane, wing_feather, wing_stub, fin_dorsal, fin_side]
