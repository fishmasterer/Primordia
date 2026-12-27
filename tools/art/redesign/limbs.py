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


def limb(p, bone, a, b, w, h, paint, over=0.5):
    """A bone from joint a to joint b, (x, z), w px wide and h px high."""
    n = max(1, round(math.dist(a, b) + over))
    p.box(bone, [a[0], -h / 2, a[1] - w / 2], [n, h, w], paint, rotation=[0, -away(a, b), 0], pivot=[a[0], 0, a[1]])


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


def skin_wing(p, at, web, glow=None):
    """The bones and skin that all wings with fingers share. at: the joints of the spread wing, by name: (x, z)."""
    p.bone("wing_arm")
    p.bone("wing_fore", parent="wing_arm", pivot=(at["elbow"][0], 0, at["elbow"][1]))
    p.bone("wing_hand", parent="wing_fore", pivot=(at["wrist"][0], 0, at["wrist"][1]))
    for i in (1, 2, 3):
        p.bone(f"wing_finger_{i}", parent="wing_hand", pivot=(at["wrist"][0], 0, at["wrist"][1]))
    p.bone("wing_tip", parent="wing_finger_1", pivot=(at["knuckle"][0], 0, at["knuckle"][1]))
    who = {"root": "socket", "flank": "socket", "elbow": "wing_arm", "wrist": "wing_fore", "knuckle": "wing_finger_1",
           "tip1": "wing_tip", "tip2": "wing_finger_2", "tip3": "wing_finger_3"}
    pieces = [("root", "elbow", "flank"), ("elbow", "tip3", "flank"), ("elbow", "wrist", "tip3"), ("wrist", "tip2", "tip3"),
              ("wrist", "knuckle", "tip2"), ("knuckle", "tip1", "tip2")]
    for i, names in enumerate(pieces):
        skin(p, f"skin_{i}", [(who[n], at[n]) for n in names], web, glow)


def wing_bone(ch=BASE):
    """A bone of the wing: a bright line along its top, and a darker knuckle where the next one starts."""
    def o(face, x, y, fw, fh):
        if face == "up":
            return grey(HI if y == fh - 1 else LIGHT, ch)
        return None
    return sh(ch, o)


def wing_membrane():
    """A dragon wing: upper arm, forearm, a clawed wrist and three long fingers, the first with a joint of its own, with skin hung
    between them and back to the flank."""
    p = Part("wing_membrane")
    p.tight = True
    at = {"root": (0, 0), "elbow": (7, 3), "wrist": (14, -2), "knuckle": (22, -1), "tip1": (30, 4), "tip2": (25, 16), "tip3": (14, 18), "flank": (0, 12)}
    edge = hem([at[n] for n in ("tip1", "tip2", "tip3", "flank")], 3.2)

    def web(x, z):
        d = edge(x, z)
        if d < 0:
            return None
        return (SHADOW if d < 1.2 else MID, ACCENT)
    skin_wing(p, at, web)
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))                      # shoulder
    limb(p, "wing_arm", at["root"], at["elbow"], 2, 2, wing_bone())
    limb(p, "wing_fore", at["elbow"], at["wrist"], 2, 2, wing_bone())
    p.box("wing_fore", [6, -0.5, 3], [1, 1, 2], horn(), rotation=[0, 20, 0], pivot=[7, 0, 3])                    # elbow spur
    p.box("wing_hand", [13, -1, -3], [2, 2, 2], sh(BASE))
    p.box("wing_hand", [14, 0, -5], [1, 1, 2], horn(), rotation=[0, -25, 0], pivot=[14, 0, -3])                  # thumb claw
    limb(p, "wing_finger_1", at["wrist"], at["knuckle"], 1, 1, wing_bone(DETAIL))
    limb(p, "wing_tip", at["knuckle"], at["tip1"], 1, 1, wing_bone(DETAIL))
    for i in (2, 3):
        limb(p, f"wing_finger_{i}", at["wrist"], at[f"tip{i}"], 1, 1, wing_bone(DETAIL))
    finish(p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=64)


def feather(ch, ch_tip, vane=1):
    """One broad feather or a few side by side along Z: a pale quill every `vane` * 2 + 1 px, a rounded end in the second colour."""
    every = vane * 2 + 1

    def fn(a, b, na, nb):
        side = abs(a % every - vane)
        if b >= nb - side:
            return None
        if b >= nb - 3:
            return (SHADOW if b >= nb - 1 - side else MID, ch_tip)
        return (LIGHT if side == 0 else MID if a % 2 else SHADOW, ch)
    return pl(fn)


def wing_feather():
    """A bird's wing: upper arm, forearm and hand with short covert feathers, and long feathers on bones of their own: a tuft on the
    arm, two fans on the forearm and five on the hand, which spread and close over each other like a hand of cards."""
    p = Part("wing_feather")
    p.tight = True
    elbow, wrist, tip = (6, 2.5), (13, -1.5), (17.5, -0.5)
    p.bone("wing_arm")
    p.bone("wing_fore", parent="wing_arm", pivot=(elbow[0], 0, elbow[1]))
    p.bone("wing_hand", parent="wing_fore", pivot=(wrist[0], 0, wrist[1]))
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))
    limb(p, "wing_arm", (0, 0), elbow, 2, 2, sh(BASE))
    limb(p, "wing_fore", elbow, wrist, 2, 2, sh(BASE))
    limb(p, "wing_hand", wrist, tip, 2, 1, sh(BASE))

    def coverts(a, b, na, nb):
        if b >= nb - (a % 2):
            return None
        return (HI if b == 0 else LIGHT if b < nb - 2 else MID, ACCENT)
    for bone, a, b, n, deep in (("wing_arm", (0, 0), elbow, 7, 5), ("wing_fore", elbow, wrist, 8, 5), ("wing_hand", wrist, tip, 5, 4)):
        p.box(bone, [a[0], 1, a[1] - 0.5], [n, 0, deep], pl(coverts), rotation=[0, -away(a, b), 0], pivot=[a[0], 0, a[1]])

    def fan(name, parent, root, back, wide, long, y, ch=BASE):
        """Feathers from `root`, pointing `back` degrees from straight out."""
        p.bone(name, parent=parent, pivot=(root[0], 0, root[1]))
        p.box(name, [root[0] - wide / 2, y, root[1]], [wide, 0, long], feather(ch, DETAIL), rotation=[0, 90 - back, 0], pivot=[root[0], 0, root[1]])
    fan("wing_tuft", "wing_arm", (3, 1.5), 93, 6, 9, 0)
    fan("wing_fan_1", "wing_fore", (7.5, 1.5), 92, 6, 11, 0.5)
    fan("wing_fan_2", "wing_fore", (11, 0), 86, 6, 12, 0)
    for i, (x, back, long) in enumerate(((13.5, 78, 13), (14.5, 64, 13), (15.5, 49, 13), (16.5, 33, 13), (17, 16, 12))):
        fan(f"wing_quill_{i + 1}", "wing_hand", (x, -1), back, 3, long, 0.5 if i % 2 == 0 else 0)
    finish(p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=64)


def wing_stub():
    """A winglet: too small to fly, all the same bones in little, with skin between two fingers. It flutters."""
    p = Part("wing_stub")
    p.tight = True
    at = {"root": (0, 0), "elbow": (3, 1), "wrist": (5.5, -0.5), "tip1": (9, 1), "tip2": (7, 6), "flank": (0, 5)}
    edge = hem([at[n] for n in ("tip1", "tip2", "flank")], 1.2)

    def web(x, z):
        d = edge(x, z)
        return None if d < 0 else (SHADOW if d < 1 else MID, ACCENT)
    p.bone("wing_arm")
    p.bone("wing_fore", parent="wing_arm", pivot=(3, 0, 1))
    p.bone("wing_hand", parent="wing_fore", pivot=(5.5, 0, -0.5))
    for i in (1, 2):
        p.bone(f"wing_finger_{i}", parent="wing_hand", pivot=(5.5, 0, -0.5))
    who = {"root": "socket", "flank": "socket", "elbow": "wing_arm", "wrist": "wing_fore", "tip1": "wing_finger_1", "tip2": "wing_finger_2"}
    for i, names in enumerate((("root", "elbow", "flank"), ("elbow", "tip2", "flank"), ("elbow", "wrist", "tip2"), ("wrist", "tip1", "tip2"))):
        skin(p, f"skin_{i}", [(who[n], at[n]) for n in names], web)
    p.box("wing_arm", [-1, -1.5, -1.5], [2, 3, 3], sh(BASE))
    limb(p, "wing_arm", at["root"], at["elbow"], 2, 2, sh(BASE))
    limb(p, "wing_fore", at["elbow"], at["wrist"], 1, 1, sh(BASE))
    limb(p, "wing_finger_1", at["wrist"], at["tip1"], 1, 1, wing_bone(DETAIL))
    limb(p, "wing_finger_2", at["wrist"], at["tip2"], 1, 1, wing_bone(DETAIL))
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


ALL = [arm_claw, arm_pincer, arm_scythe, wing_membrane, wing_feather, wing_stub, fin_dorsal, fin_side]
