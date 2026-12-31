"""Redesigned legs, arms, wings and fins."""
import math

from kit import (Part, finish, sh, dark, rings, pale_top, front_tip, under, pl, chain, horn, grey, fix, leg_bones, toes,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, SIDES)
from make_head_parts import arm_bones


# ------------------------------------------------------------------------------------------------ legs
# Thigh and shin stretch to the solved leg; everything else keeps its pixels and rides along. Feet: ground is y = 0,
# the first foot box sets how high the ankle stands (a tall first box is a raised heel: the animal walks on its toes).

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
# +X runs out along the wing, -Z is the leading edge. A wing is drawn spread, every joint at its place in the spread
# wing, so no bone has a turn of its own: LocomotionLook.wingPose turns wing_arm (shoulder), wing_fore (elbow),
# wing_hand (wrist) and what is on the hand. Bones run along +X and are turned to their way box by box.
# Skin isn't on a bone: each piece is a triangle held at its corners by three bones ("primordia:skin"), and follows them
# whatever they do, so it stretches as the fingers open and closes to a pleat between them as they fold.

def away(a, b):
    """The way from joint a to joint b, (x, z), in degrees toward the back."""
    return math.degrees(math.atan2(b[1] - a[1], b[0] - a[0]))


def inside(p0, p1, p2, q):
    """How far, px, q lies inside the triangle's nearest edge; negative outside it."""
    best = 1e9
    turn = (p1[0] - p0[0]) * (p2[1] - p0[1]) - (p1[1] - p0[1]) * (p2[0] - p0[0])
    for a, b in ((p0, p1), (p1, p2), (p2, p0)):
        d = ((b[0] - a[0]) * (q[1] - a[1]) - (b[1] - a[1]) * (q[0] - a[0])) / math.dist(a, b)
        best = min(best, d if turn > 0 else -d)
    return best


def skin(p, name, corners, fn, glow=None):
    """A piece of skin between three (bone, (x, z)) corners, painted by fn(x, z) in the spread wing's own pixels. A little of it goes
    past its edges, under the bones and under the next piece, so that no gap opens where two pieces meet."""
    pts = [c[1] for c in corners]
    x0, z0 = (math.floor(min(q[i] for q in pts) - 0.1) for i in (0, 1))
    x1, z1 = (math.ceil(max(q[i] for q in pts) + 0.1) for i in (0, 1))
    b = p.bone(name)
    p.bones[-1]["primordia:skin"] = [[c[0], [c[1][0], 0, c[1][1]]] for c in corners]

    def px(a, d, na, nb):
        x, z = x0 + a + 0.5, z0 + d + 0.5
        return fn(x, z) if inside(*pts, (x, z)) > -0.6 else None
    p.box(b, [x0, 0, z0], [x1 - x0, 0, z1 - z0], pl(px, (lambda a, d: glow(x0 + a + 0.5, z0 + d + 0.5)) if glow else None))


def hem(edges, dip):
    """How far, px, a spot lies inside the trailing edge: a line hung between the points of `edges`, dipping in between each two."""
    def far(x, z):
        best = 1e9
        for (a, b), (c, d) in zip(edges, edges[1:]):
            long = math.dist((a, b), (c, d))
            t = ((x - a) * (c - a) + (z - b) * (d - b)) / long ** 2
            if -0.15 <= t <= 1.15:
                h = ((c - a) * (z - b) - (d - b) * (x - a)) / long                # out of the wing is negative
                best = min(best, h - min(dip, long * 0.22) * math.sin(math.pi * min(1, max(0, t))))
        return best
    return far


ALL = [arm_claw, arm_pincer, arm_scythe]
