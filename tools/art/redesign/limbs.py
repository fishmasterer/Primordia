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


ALL = []
