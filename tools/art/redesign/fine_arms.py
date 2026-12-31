"""More of the finer creature parts (see fine.py, which writes them): eleven arms with real hands, claws and pincers, and how each closes.

The game stretches ik_upper and ik_lower between the joints (about 7 px each here) and hangs the hand from the wrist: -y runs on from the
forearm, -z is the palm; on ik_upper_plus and ik_lower_plus it is the other way about, and +z is the palm's side. A hand is drawn at rest and moves by three clips (core/look/CreatureLook.arm):
- grip: from open (0) through rest (a quarter) to shut (1).
- strike: over one blow, in place of the grip. It begins and ends at rest.
- idle: a loop that plays over the rest pose while the creature stands.
"""
import re

from fine import *  # noqa: F401,F403
from sculpt import arm, GREYS
from make_parts import faces  # noqa: F401
from fine_legs import scutes

CORAL, VOLT, VOLT_HI = (0xFF, 0x7A, 0x5C), (0x3F, 0xC8, 0xF0), (0xC4, 0xF6, 0xFF)
TIER_LIGHT = {1: 170, 2: 215, 3: 255}


def tier(n, t): return n if t == 1 else f"{n}_{t}"


def finger(s, name, at, segs, parent="hand", start=0):
    """A row of joints down from `at`: (length, across, deep, turn, tag or paint). Bones are name_0, name_1 ... The last one is returned."""
    x, y, z = at
    for i, (ln, w, d, rot, look) in enumerate(segs):
        b = s.bone(f"{name}_{i + start}", parent, (x, y, z), rot if isinstance(rot, tuple) else (rot, 0, 0))
        k = dict(tag=look) if isinstance(look, str) else dict(mat=look)
        s.box(b, (x - w / 2, y - ln, z - d / 2), (w, ln + 1, d), **k)
        parent = b; y -= ln - 0.3
    return parent, (x, y, z)


def nail(a, b):
    """A claw's own colour, from tone a at the root of this piece to b at its end."""
    return lambda c: ramp(BONE, (a + (b - a) * c.down if abs(c.n[1]) < 0.5 else b if c.n[1] < 0 else a) + (0.7 if c.n[2] > 0.5 else 0))


def black(a, b): return lambda c: ramp(CLAW, a + (b - a) * c.down + (0.5 if c.n[2] < -0.5 else 0))


def skin(k=0.0):
    """Bare dark skin of a hand, creased at the joints."""
    return lambda c: ramp(DARK, c.tone + k + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0))


def shell(ch=D, seed=0, k=0.0):
    """Hard glossy shell: lit along the top edge, dark along the bottom one, with a few pits."""
    def m(c):
        t = c.tone + k
        if abs(c.n[1]) < 0.5:
            t += -0.9 if c.fy == 0 or c.fx == 0 and c.fw > 3 else 0.9 if c.fy == c.fh - 1 else 0
            if hash2(fl(c.lx + c.lz), fl(c.ly), seed, 5) < 0.1: t += 0.9
        if c.n[2] < -0.5: return (t + 0.4, A)
        return (max(0, min(4, t)), ch)
    return m


def moves(s, opened, shut, blow, idle=None, long=4.0, lag=None):
    """The clips. opened and shut: how each bone is turned there, from rest. blow: (when, how far) with -1 open, 0 rest, 1 shut and anything
    between or past them. lag: how much later a bone does it. idle: {bone: [(second, turn), ...]}."""
    zero = [0, 0, 0]; bones = sorted(set(opened) | set(shut)); lag = lag or {}
    o = {b: list(opened.get(b, zero)) for b in bones}; c = {b: list(shut.get(b, zero)) for b in bones}
    s.clip("grip", 1.0, {b: [(0, o[b]), (0.25, zero), (1.0, c[b])] for b in bones})

    def at(b, k): return [round(v * abs(k), 2) for v in (c[b] if k > 0 else o[b])]
    s.clip("strike", 1.0, {b: [(0, zero)] + [(round(min(0.97, t + lag.get(b, 0) * (0 < t < 1)), 3), at(b, k)) for t, k in blow if t < 1] + [(1.0, zero)] for b in bones})
    if idle: s.clip("idle", long, idle, loop=True)


def done(s, reach, glow=False):
    s.check(); finish(s.p, "ARM", reach, "arms", 0.8, 105, True, glow=glow); grain(s.p.name)
    p = os.path.join(kit.OUT, s.p.name, "geo.json"); j = json.load(open(p))
    for b in j["minecraft:geometry"][0]["bones"]:                                       # joints in a row, a hair bigger and smaller in turn, so that the faces they share don't flicker
        m = re.fullmatch(r"grip_\d_(\d)", b["name"])
        if m and b.get("cubes"): b["cubes"][0]["inflate"] = -0.01 if int(m[1]) % 2 else 0.01
    json.dump(j, open(p, "w"))


# ------------------------------------------------------------------------------------------------ beasts' hands

def arm_claw():
    """A digger's hand: a paw as broad as a spade with three sickles on it, each as thick as a finger, and a short hooked thumb. It is held
    up with the palm out; it spreads and rakes."""
    s = arm("arm_claw", limb("scales", 71, 0.5), (6, 7, 6), (5, 7, 5)); w = s.wrist

    def paw(c): return (c.tone + scales(c, 71) + 0.5, B)
    s.box("ik_upper_plus", (-3.5, -5, -3.5), (7, 6, 7)); s.box("ik_lower_plus", (-3.5, w - 0.4, -3.5), (7, 6, 7))
    s.box("hand", (-3.5, w - 2, -2), (7, 3, 4), mat=paw); s.box("hand", (-4.5, w - 5, -2.5), (9, 4, 5), mat=paw)
    s.box("hand", (-3.5, w - 4.6, 2.1), (7, 4, 1), mat=shell(D, 71)); s.box("hand", (-3.5, w - 4.6, -3.1), (7, 4, 1), "belly")
    for i, x in enumerate((-3, 0, 3)):
        finger(s, f"grip_{i}", (x, w - 4.2 - 0.6 * (i == 1), 0.3), [(2, 3, 4, (0, 0, x * 6), paw), (4, 2, 3, 8, nail(2.6, 1.0)), (4, 2, 2, 20, nail(0.9, 0.3)), (3, 1, 1, 22, nail(0.2, 0))])
    finger(s, "grip_9", (-4.2, w - 1.8, -1), [(2, 2, 3, (16, 0, -52), paw), (3, 2, 2, (10, 0, 26), nail(3, 1.2)), (2, 1, 1, (10, 0, 20), nail(0.8, 0))])
    wide, rake = {}, {}
    for i in range(3): wide |= {f"grip_{i}_0": [-22, 0, (i - 1) * 12], f"grip_{i}_1": [-10, 0, 0]}; rake |= {f"grip_{i}_0": [36, 0, (1 - i) * 8], f"grip_{i}_1": [24, 0, 0], f"grip_{i}_2": [10, 0, 0]}
    wide["grip_9_0"] = [-10, 0, -16]; rake["grip_9_0"] = [30, 0, 26]
    drum = {f"grip_{i}_0": [(0, [0, 0, 0]), (2.0 + 0.14 * i, [0, 0, 0]), (2.14 + 0.14 * i, [22, 0, 0]), (2.3 + 0.14 * i, [-6, 0, 0]), (2.5 + 0.14 * i, [0, 0, 0]), (4, [0, 0, 0])] for i in range(3)}
    moves(s, wide, rake, [(0.3, -1), (0.42, -1), (0.56, 1), (0.72, 1)], drum, lag={f"grip_{i}_{j}": 0.05 * i for i in range(3) for j in range(3)})
    done(s, 0.7)


def arm_ape():
    """A knuckle walker's arm: a boulder of a shoulder, a forearm thicker than the upper arm under long hair, and a leathery hand with four
    thick fingers and a thumb. It clenches, and a blow is a grab."""
    s = arm("arm_ape", limb("fur", 72, 0.2), (7, 7, 8), (7, 7, 7)); w = s.wrist
    s.box("ik_upper_plus", (-4.5, -4, -4.5), (9, 6, 9)); s.box("ik_lower_plus", (-4, w + 1, -4), (8, 6, 8))
    for x in (4.2, -4.2): s.plane("ik_lower_plus", (x, w - 1.6, -4), (0, 7, 8), locks(8, 7, 72 + int(x)), FRILL)
    s.plane("ik_lower_plus", (-4, w - 1.8, 4.2), (8, 7, 0), locks(8, 7, 75), FRILL)
    s.box("hand", (-4, w - 4, -2.6), (8, 5, 6), mat=skin(-0.6)); s.box("hand", (-3.5, w - 3.4, 2.6), (7, 4, 1))
    s.box("hand", (-3.5, w - 3.8, -3), (7, 4, 1), mat=skin(-1.6))
    for i, x in enumerate((-3.1, -1.03, 1.03, 3.1)):
        finger(s, f"grip_{i}", (x, w - 3.6, 0.6), [(3 + (i in (1, 2)), 2, 3, (22, 0, x * 2), skin(-0.8)), (3, 2, 2, 34, skin(-0.2)), (2, 2, 2, 30, skin(0.6))])
    finger(s, "grip_9", (-3.6, w - 1, -1.6), [(3, 3, 3, (34, 0, -30), skin(-0.6)), (3, 2, 2, (20, 0, 22), skin(0.2))])
    wide = {f"grip_{i}_{j}": [-22, 0, (i - 1.5) * 5 * (j == 0)] for i in range(4) for j in range(2)} | {"grip_9_0": [-10, 0, -22]}
    fist = {f"grip_{i}_{j}": [[44, 0, 0], [52, 0, 0], [30, 0, 0]][j] for i in range(4) for j in range(3)} | {"grip_9_0": [36, 0, 30], "grip_9_1": [30, 0, 10]}
    squeeze = {b: [(0, [0, 0, 0]), (2.6, [0, 0, 0]), (3.0, [v * 0.55 for v in fist[b]]), (3.5, [v * 0.55 for v in fist[b]]), (4.1, [0, 0, 0]), (5, [0, 0, 0])] for b in fist}
    moves(s, wide, fist, [(0.3, -1), (0.46, -1), (0.6, 1), (0.8, 1)], squeeze, 5.0)
    done(s, 0.6)


def arm_monkey():
    """A climber's arm: long and thin under soft fur, with a bare hand of four slim fingers and a thumb. It takes hold one finger at a time."""
    s = arm("arm_monkey", limb("fur", 73, 0.3), (3, 7, 3), (3, 7, 3)); w = s.wrist
    s.box("ik_upper_plus", (-2, -4, -2), (4, 5, 4)); s.box("ik_lower_plus", (-2, w + 1, -2), (4, 5, 4))
    for z, seed in ((2.1, 1), (-2.1, 2)): s.plane("ik_lower_plus", (-2, w - 0.8, z), (4, 3, 0), locks(4, 3, seed), FRILL)
    s.box("hand", (-2.5, w - 3.4, -1), (5, 4, 2), mat=skin(-0.8)); s.box("hand", (-2, w - 3, -1.4), (4, 3, 1), mat=skin(-1.8))
    for i, x in enumerate((-2, -0.67, 0.67, 2)):
        finger(s, f"grip_{i}", (x, w - 3, 0), [(3 + (i in (1, 2)), 1, 2, (10, 0, x * 5), skin(-0.8)), (3, 1, 1, 22, skin(-0.2)), (2, 1, 1, 20, skin(0.8))])
    finger(s, "grip_9", (-2.4, w - 0.8, -0.6), [(3, 1, 2, (24, 0, -44), skin(-0.6)), (2, 1, 1, (16, 0, 30), skin(0.4))])
    wide = {f"grip_{i}_{j}": [-18, 0, (i - 1.5) * 9 * (j == 0)] for i in range(4) for j in range(2)} | {"grip_9_0": [-8, 0, -24]}
    hold = {f"grip_{i}_{j}": [[52, 0, 0], [56, 0, 0], [40, 0, 0]][j] for i in range(4) for j in range(3)} | {"grip_9_0": [44, 0, 34]}
    roll = {f"grip_{i}_{j}": [(0, [0, 0, 0]), (1.2 + 0.18 * i, [0, 0, 0]), (1.5 + 0.18 * i, [34, 0, 0]), (1.9 + 0.18 * i, [0, 0, 0]), (4, [0, 0, 0])] for i in range(4) for j in range(2)}
    moves(s, wide, hold, [(0.28, -1), (0.4, -1), (0.54, 1), (0.72, 1)], roll, lag={f"grip_{i}_{j}": 0.05 * i for i in range(4) for j in range(3)})
    done(s, 0.6)


def arm_raptor():
    """A half-wing: a lean arm with a fan of long feathers from the elbow to the wrist, and three hooked fingers of three lengths. The
    fingers snatch; the feathers fan out with them."""
    s = arm("arm_raptor", limb("fur", 74, 0.2), (4, 7, 4), (3, 7, 3)); w = s.wrist
    s.box("ik_upper_plus", (-2.5, -4, -2.5), (5, 5, 5)); s.box("ik_lower_plus", (-2, w + 3, -2), (4, 4, 4))
    s.box("hand", (-2, w - 2.6, -1.5), (4, 4, 3), mat=scutes(0.3))
    for i, (x, l) in enumerate(((-1.8, 3), (0, 5), (1.8, 4))):
        finger(s, f"grip_{i}", (x, w - 2, 0), [(l, 1 + (i == 1), 2, (6, 0, x * 7), scutes(0.8)), (3, 1, 2, 30, black(1, 2)), (3, 1, 1, 34, black(2.2, 3.6))])
    fan = [(0, 1, 6, 13, 3, 12), (0, 3.5, 14, 12, 3, 12), (0, 6, 24, 11, 3, 12), (0, 8.5, 34, 9, 3, 12)]
    for name, x, n in (("grip_7_0", 0.6, 0), ("grip_8_0", -0.4, 1)):
        q = s.bone(name, "hand", (x, w + 3, -1), (0, 0, 0))
        s.plane(q, (x, w - 2, -14.5), (0, 16, 14), quills(14, 16, fan[n:], tip="d", at=0.62), {**FR, "d": ("glow", 2, D, 150)}, flip=True)
    wide = {f"grip_{i}_0": [-30, 0, (i - 1) * 16] for i in range(3)} | {f"grip_{i}_1": [-16, 0, 0] for i in range(3)} | {"grip_7_0": [-10, 0, 8], "grip_8_0": [14, 0, -14]}
    snatch = {f"grip_{i}_0": [48, 0, (1 - i) * 8] for i in range(3)} | {f"grip_{i}_1": [40, 0, 0] for i in range(3)} | {"grip_7_0": [6, 0, 0], "grip_8_0": [0, 0, 0]}
    flick = {f"grip_{i}_0": [(0, [0, 0, 0]), (1.5, [0, 0, 0]), (1.58, [30, 0, 0]), (1.68, [0, 0, 0]), (1.76, [30, 0, 0]), (1.9, [0, 0, 0]), (3.4, [0, 0, 0])] for i in range(3)}
    moves(s, wide, snatch, [(0.22, -1), (0.36, -1), (0.46, 1), (0.6, -0.4), (0.7, 1), (0.82, 1)], flick, 3.4)
    done(s, 0.6, True)


def arm_walker():
    """A strider's arm: long and lean with a round shoulder, a glove of colour from the elbow fin down, and three very long fingers that end
    in round pads. They ripple, and close from the outside in."""
    s = arm("arm_walker", limb("smooth", 76, 0.2), (4, 7, 4), (4, 7, 4)); w = s.wrist

    def glove(c): return (c.tone + smooth(c, 76) + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0), D)
    s.box("ik_upper_plus", (-2.5, -4, -2.5), (5, 5, 5))
    s.box("ik_lower_plus", (-2.4, w - 0.4, -2.4), (5, 5, 5), mat=glove); s.box("ik_lower_plus", (-2.6, w + 4.4, -2.6), (5, 1, 5), "belly")
    s.plane("ik_lower_plus", (0, w, 2), (0, 9, 6), ["m.....", "bmm...", "bbbm..", "bbbbm.", "bbbbbm", "bbbbd.", "bbbd..", "bbd...", "bd...."], {"b": (2.2, D), "m": (0.8, D), "d": (3.2, D)})
    s.box("hand", (-2.5, w - 3.6, -1.5), (5, 5, 3), mat=glove); s.box("hand", (-2, w - 3.2, -2), (4, 4, 1), "belly")
    pad = lambda c: (c.tone + 0.9, A)
    for i, x in enumerate((-2.1, 0, 2.1)):
        b, at = finger(s, f"grip_{i}", (x, w - 3, 0), [(5 + (i == 1), 1, 2, (6, 0, x * 7), glove), (4, 1, 1, 18, glove), (3, 1, 1, 14, glove)])
        s.box(b, (x - 1, at[1] - 0.8, -1), (2, 2, 2), mat=pad)
    b, at = finger(s, "grip_9", (-2.4, w - 0.6, -1), [(4, 1, 2, (26, 0, -36), glove), (3, 1, 1, (18, 0, 24), glove)]); s.box(b, (-3.4, at[1] - 0.6, -2), (2, 2, 2), mat=pad)
    wide = {f"grip_{i}_{j}": [-20, 0, (i - 1) * 14 * (j == 0)] for i in range(3) for j in range(2)} | {"grip_9_0": [-6, 0, -22]}
    hold = {f"grip_{i}_{j}": [[40, 0, 0], [54, 0, 0], [40, 0, 0]][j] for i in range(3) for j in range(3)} | {"grip_9_0": [40, 0, 24], "grip_9_1": [30, 0, 0]}
    wave = {f"grip_{i}_{j}": [(t * 0.5, [round(9 * math.sin(2 * math.pi * (t / 6 - i / 5 - j / 6)), 1), 0, 0]) for t in range(7)] for i in range(3) for j in range(3)}
    moves(s, wide, hold, [(0.3, -1), (0.44, -1), (0.58, 1), (0.74, 1)], wave, 3.0, lag={f"grip_{i}_{j}": 0.05 * (2 - i) + 0.03 * j for i in range(3) for j in range(3)})
    done(s, 0.6)


# ------------------------------------------------------------------------------------------------ shells, blades and coils

def arm_pincer():
    """A fiddler crab's great claw, as big as its owner's head and carried up like a boxer's fist: a swollen shell, and two black-tipped jaws
    that curve round a gap. It opens wide and snaps shut in one beat, and clicks twice to itself now and then."""
    s = arm("arm_pincer", limb("smooth", 77, 0.2), (5, 6, 5), (5, 6, 5)); w = s.wrist; sh = shell(D, 77)
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6), mat=shell(B, 3)); s.box("ik_lower_plus", (-3, w + 0.6, -3), (6, 4, 6), mat=shell(B, 4))
    s.box("hand", (-2.5, w - 1.6, -2.5), (5, 3, 5), mat=shell(D, 5, 0.8))
    s.box("hand", (-3, w - 7.4, -4.2), (6, 7, 9), mat=sh); s.box("hand", (-3.7, w - 6.6, -3), (7.4, 5, 6.6), mat=sh)
    finger(s, "grip_0", (0, w - 6.4, 2.6), [(4, 5, 4, -34, sh), (4, 4, 4, 34, sh), (4, 3, 3, 34, black(1.4, 3)), (2, 2, 2, 24, black(3, 4))])
    finger(s, "grip_1", (0, w - 6.8, -2.2), [(3, 4, 3, 24, sh), (4, 3, 3, -28, sh), (3, 2, 2, -30, black(1.4, 3.4))])
    tooth = lambda c: ramp(BONE, 0.4 + (c.n[1] < 0))
    s.box("grip_0_1", (-1, w - 12.4, 0.2), (2, 2, 1), mat=tooth); s.box("grip_1_1", (-1, w - 11.6, -1.2), (2, 2, 1), mat=tooth)
    snap = lambda t, k: [(t, [0, 0, 0]), (t + 0.16, [-20 * k, 0, 0]), (t + 0.24, [-20 * k, 0, 0]), (t + 0.29, [22 * k, 0, 0]), (t + 0.4, [0, 0, 0])]
    moves(s, {"grip_0_0": [-26, 0, 0], "grip_1_0": [14, 0, 0]}, {"grip_0_0": [24, 0, 0], "grip_1_0": [-14, 0, 0]}, [(0.26, -1.15), (0.47, -1.15), (0.52, 1), (0.6, 0.7), (0.66, 1), (0.84, 1)],
          {"grip_0_0": [(0, [0, 0, 0])] + snap(1.6, 1) + snap(2.05, 0.8) + [(4, [0, 0, 0])], "grip_1_0": [(0, [0, 0, 0])] + snap(1.6, -0.5) + snap(2.05, -0.4) + [(4, [0, 0, 0])]})
    done(s, 0.6)


def arm_scythe():
    """A mantis's catching arm: the forearm up with three thorns on it, and one great broad sickle folded down before the chest. It flicks
    out straight, longer than the arm, and claps shut on what it caught."""
    s = arm("arm_scythe", limb("smooth", 78, 0.2), (5, 6, 6), (4, 6, 6)); w = s.wrist
    s.box("ik_upper_plus", (-3, -4, -3.5), (6, 5, 7)); s.box("ik_lower_plus", (-2.5, w, -3.5), (5, 6, 7))
    for i in range(3): s.box("ik_lower_plus", (-0.5, w + 0.4 + 2.2 * i, 2.4), (1, 1, 3), mat=nail(1.4, 0.2), rot=(-16, 0, 0), pivot=(0, w + 1 + 2.4 * i, 3))
    s.box("hand", (-2.5, w - 2, -2.5), (5, 4, 5), mat=shell(D, 78, 0.6))

    def blade(k):
        def m(c):
            u = c.fx if c.n[0] < 0 else c.fw - 1 - c.fx                      # from the edge, which is the palm's side
            if c.n[2] < -0.5 or abs(c.n[0]) > 0.5 and u == 0: return ramp(BONE, 0)
            if abs(c.n[0]) > 0.5 and u == 1: return ramp(BONE, 1.2)
            if c.n[2] > 0.5 or u >= c.fw - 2: return (c.tone + k - 0.8, D)
            return (c.tone + k + 0.7, D)
        return m
    finger(s, "grip_0", (0, w - 0.8, 0), [(4, 3, 5, 112, blade(-0.4)), (6, 2, 6, -8, blade(0)), (6, 2, 5, 13, blade(0.2)), (5, 1, 4, 18, blade(0.5)), (3, 1, 2, 20, nail(1, 0))])
    moves(s, {"grip_0_0": [-116, 0, 0]}, {"grip_0_0": [26, 0, 0]}, [(0.2, 0.5), (0.36, -1.05), (0.48, -1), (0.6, 0.5), (0.7, 1), (0.84, 1)],
          {"grip_0_0": [(0, [0, 0, 0]), (1.6, [-14, 0, 0]), (2.0, [-14, 0, 0]), (2.12, [6, 0, 0]), (2.3, [-14, 0, 0]), (2.42, [6, 0, 0]), (3, [0, 0, 0]), (4.4, [0, 0, 0])]}, 4.4)
    done(s, 0.8)


def arm_tentacle():
    """An arm with no bones in it: it thins all the way to a curled tip, with two rows of suckers down the inside. A wave always runs
    along it; it lashes out straight and winds round what it touches."""
    def hide_(k): return lambda c: (c.tone + k, A) if c.n[2] < -0.5 else (c.tone + k * 0.5 + smooth(c, 79) + (0.8 if hash2(fl(c.ly / 2), fl(c.lx + c.lz), 79) < 0.16 else 0), D if hash2(fl(c.ly / 2), fl((c.lx + c.lz) / 2), 80) < 0.16 else B)
    s = arm("arm_tentacle", limb("smooth", 79, 0), (5, 7, 5), (5, 7, 5)); w = s.wrist
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6)); s.box("ik_upper_plus", (-1.5, -7, 1.9), (3, 7, 1), "belly"); s.box("ik_lower_plus", (-1.5, w, 1.9), (3, 8, 1), "belly")

    def cup(c): return ramp(BONE, 0.4 + 1.6 * (c.n[2] < -0.5 and c.fw > 1 and c.fx == 1)) if c.n[2] < -0.5 else (2.4, A)
    segs = [(4, 4, 4, 4), (4, 4, 4, 8), (4, 3, 3, 12), (4, 3, 3, 18), (3, 2, 2, 28), (3, 2, 2, 34), (3, 1, 1, 40), (2, 1, 1, 40)]
    finger(s, "grip_0", (0, w + 0.4, 0), [(l, a, b, r, hide_(0.1 * i)) for i, (l, a, b, r) in enumerate(segs)]); y = w + 0.4
    for i, (l, a, b, r) in enumerate(segs[:6]):
        for q in range(2 if l > 3 else 1):
            for x in ((-a / 4, a / 4) if a > 2 else (0,)): n = 1 if a < 4 else 2; s.box(f"grip_0_{i}", (x * 0.94 - n / 2 + 0.01 * (x > 0), y - 1.8 - 2 * q - 0.02 * (x > 0), -b / 2 - 0.6 - 0.02 * (x > 0)), (n, 1, 1), mat=cup)
        y -= l - 0.3
    s.box("hand", (-2.02, w - 0.6, -2), (4, 2, 4))
    n = len(segs)
    wave = {f"grip_0_{j}": [(round(t * 0.4, 2), [round((5 + 1.6 * j) * math.sin(2 * math.pi * (t / 10 - j / 7)), 1), 0, round((3 + j) * math.sin(2 * math.pi * (t / 10 - j / 7 + 0.3)), 1)]) for t in range(11)] for j in range(n)}
    moves(s, {f"grip_0_{j}": [-segs[j][3] - 4, 0, 0] for j in range(n)}, {f"grip_0_{j}": [14 + 5 * j, 0, 5] for j in range(n)}, [(0.16, 0.7), (0.38, -1), (0.48, -1), (0.62, 1), (0.8, 1)], wave, 4.0,
          lag={f"grip_0_{j}": 0.02 * j for j in range(n)})
    done(s, 0.9)


# ------------------------------------------------------------------------------------------------ out of the stars: each drawn at every tier

def lit(rgb, t): return ("lit", rgb, TIER_LIGHT[t])


def arm_edge(t):
    """A sword the arm has grown: a guard of hide and bone at the wrist, and one long blade of dark horn ground to a pale edge. It is drawn
    back and cuts through. II: a lit spine. III: a second blade behind the first."""
    s = arm(tier("arm_edge", t), limb("scales", 81, 0.4), (5, 7, 5), (4, 7, 4)); w = s.wrist
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6)); s.box("ik_lower_plus", (-2.5, w + 1, -2.5), (5, 5, 5)); s.box("ik_lower_plus", (-1.5, w + 0.6, -3.6), (3, 6, 2), mat=scutes(0.1))
    s.box("hand", (-2.5, w - 2.4, -3), (5, 4, 6), "foot"); s.box("hand", (-3, w - 3, -2), (6, 2, 4), mat=nail(2.4, 1.2))
    for x in (1, -1): s.box("hand", (x * 2.4 - 0.5, w - 5.4, -1), (1, 4, 2), mat=nail(2.2, 0.8), rot=(0, 0, -x * 8), pivot=(x * 2.4, w - 2, 0))

    def blade(k, spine=True):
        def m(c):
            side = abs(c.n[0]) > 0.5; u = (c.fx if c.n[0] < 0 else c.fw - 1 - c.fx) if side else 9
            if c.n[2] < -0.5 or u == 0: return ramp(BONE, 0)
            if u == 1 and c.fw > 2: return ramp(BONE, 1.6 + 0.8 * (c.fy % 4 == 3))
            if spine and t >= 2 and (c.n[2] > 0.5 or side and u == c.fw - 1): return lit(CORAL, t)
            return ramp(CLAW, 1.6 + k + 0.8 * (c.fy % 6 == 5) - 0.8 * (side and u == c.fw - 1))
        return m
    finger(s, "grip_0", (0, w - 1.6, 0), [(8, 2, 5, -10, blade(0)), (7, 1, 5, 4, blade(0.2)), (6, 1, 4, 6, blade(0.5)), (4 + (t > 1), 1, 2, 8, blade(0.9))])
    if t >= 3: finger(s, "grip_1", (0, w - 0.6, 3), [(6, 1, 3, -34, blade(0.3)), (5, 1, 2, 12, blade(0.7)), (3, 1, 1, 10, nail(0.4, 0))])
    back, cut = {"grip_0_0": [-46, 0, 0]}, {"grip_0_0": [52, 0, 0]}
    if t >= 3: back["grip_1_0"] = [-20, 0, 0]; cut["grip_1_0"] = [48, 0, 0]
    moves(s, back, cut, [(0.34, -1), (0.44, -1.05), (0.58, 1), (0.74, 0.8)], {"grip_0_0": [(0, [0, 0, 0]), (1.8, [0, 0, 0]), (2.4, [0, 0, 16]), (3.0, [0, 0, -12]), (3.6, [0, 0, 0]), (4.6, [0, 0, 0])]}, 4.6, lag={"grip_1_0": 0.06})
    done(s, 0.8, t >= 2)


def arm_breaker(t):
    """A fist like a boulder: four thick fingers curled tight under caps of bone, a thumb across them, and a plate over the back of the hand.
    It cocks, slams and jolts. II: a spike behind the fist. III: coral light in the seams."""
    s = arm(tier("arm_breaker", t), limb("smooth", 82, 0.3), (6, 7, 6), (6, 7, 6)); w = s.wrist
    s.box("ik_upper_plus", (-3.5, -4, -3.5), (7, 5, 7)); s.box("ik_lower_plus", (-3.5, w + 0.6, -3.5), (7, 5, 7)); s.box("ik_lower_plus", (-2.5, w + 1, -4.8), (5, 5, 2), mat=nail(2.2, 1.2))
    f = s.bone("grip_0_0", "hand", (0, w, 0))

    def back(c):
        if t >= 3 and abs(c.n[1]) < 0.5 and c.fy == 3: return lit(CORAL, t)
        return (c.tone + smooth(c, 82) + 0.3, B)
    s.box(f, (-4.5, w - 6, -3), (9, 7, 7), mat=back); s.box(f, (-3.5, w - 5, 3.4), (7, 5, 2), mat=nail(2, 1)); s.box(f, (-4, w - 5.4, -3.8), (8, 5, 1), "belly")
    for i, x in enumerate((-3.3, -1.1, 1.1, 3.3)):
        a = s.bone(f"grip_{i + 1}_0", f, (x, w - 5, 1.6), (0, 0, x * 1.5)); s.box(a, (x - 1, w - 9 - 0.4 * (i in (1, 2)), -1.4 + 0.01 * i), (2, 5, 5), mat=lambda c: (c.tone + 0.5 + 0.7 * (c.fy % 2), B))
        s.box(a, (x - 1.02, w - 9.8 - 0.4 * (i in (1, 2)), 0.4), (2, 3, 4), mat=nail(1.4, 0.3))                               # the knuckle's cap
        b = s.bone(f"grip_{i + 1}_1", a, (x, w - 8.4, -1), (0, 0, 0)); s.box(b, (x - 1, w - 8.8, -4.4), (2, 3, 4), mat=lambda c: (c.tone + 0.8, B)); s.box(b, (x - 0.99, w - 6.4, -4.6), (2, 3, 2), mat=lambda c: (c.tone + 1.1, B))
    q = s.bone("grip_9_0", f, (-3.8, w - 2, -3), (0, 0, 0)); s.box(q, (-4.6, w - 4.6, -5.4), (3, 4, 3), mat=lambda c: (c.tone + 0.4, B)); s.box(q, (-2.4, w - 5, -5.8), (4, 2, 2), mat=lambda c: (c.tone + 0.6, B)); s.box(q, (1.4, w - 4.9, -5.6), (1, 2, 1), mat=nail(1, 0.4))
    if t >= 2:
        for l, d, z in ((3, 3, 4.6), (3, 2, 6.8), (3, 1, 9)): s.box(f, (-d / 2, w - 2.6 - d / 2, z), (d, d, l), mat=nail(2.4 - (z - 4) * 0.4, 1.6 - (z - 4) * 0.3))
    loose = {f"grip_{i}_0": [-16, 0, 0] for i in range(1, 5)} | {f"grip_{i}_1": [-34, 0, 0] for i in range(1, 5)} | {"grip_0_0": [-40, 0, 0], "grip_9_0": [0, 0, -16]}
    tight = {f"grip_{i}_0": [6, 0, 0] for i in range(1, 5)} | {"grip_0_0": [34, 0, 0]}
    flex = {f"grip_{i}_{j}": [(0, [0, 0, 0]), (2 + 0.1 * i, [0, 0, 0]), (2.4 + 0.1 * i, [-14 - 14 * j, 0, 0]), (2.75 + 0.05 * i, [0, 0, 0]), (4, [0, 0, 0])] for i in range(1, 5) for j in range(2)}
    moves(s, loose, tight, [(0.36, -1), (0.46, -1), (0.55, 1.15), (0.62, 0.5), (0.7, 0.9), (0.78, 0.7)], flex)
    done(s, 0.55, t >= 3)


def arm_shock(t):
    """An eel's hand: rings of light up the forearm, and two long jointed prongs with glowing pads that curve round a ball of charge. They
    spring apart and clap together. II: brighter, with a coil on the wrist. III: a third prong."""
    s = arm(tier("arm_shock", t), limb("smooth", 83, 0.4), (5, 7, 5), (4, 7, 4)); w = s.wrist

    def coil(c): return lit(VOLT, t) if abs(c.n[1]) < 0.5 and c.fy == 1 and (t > 1 or c.fx % 3 != 0) else (c.tone + 0.6, D)
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6))
    for i in range(3): s.box("ik_lower_plus", (-2.5 - 0.1 * i, w + 4.4 - 2.6 * i, -2.5 - 0.1 * i), (5, 2, 5), mat=coil)
    s.box("hand", (-3, w - 4, -2), (6, 5, 4), "foot"); s.box("hand", (-2, w - 4.4, -2.4), (4, 4, 1), "belly")
    if t >= 2: s.box("hand", (-3.5, w - 1.6, -2.5), (7, 2, 5), mat=coil)
    glow = lambda c: lit(VOLT if c.n[1] > 0.5 or c.n[2] > 0.5 else VOLT_HI, t)
    for i, x in enumerate((-2.4, 2.4)):
        b, at = finger(s, f"grip_{i}", (x, w - 3, 0), [(4, 2, 3, (4, 0, x * 11), "foot"), (4, 2, 2, (4, 0, -x * 8), lambda c: (c.tone + 0.5, D)), (3, 1, 2, (6, 0, -x * 12), nail(2, 0.8))])
        s.box(b, (x - 1, at[1] - 0.8, -1), (2, 2, 2), mat=glow)
    if t >= 3:
        b, at = finger(s, "grip_2", (0, w - 3, 2), [(4, 2, 2, -26, "foot"), (4, 1, 2, 26, lambda c: (c.tone + 0.5, D)), (3, 1, 1, 26, nail(2, 0.8))]); s.box(b, (-1, at[1] - 0.8, 1), (2, 2, 2), mat=glow)
    q = s.bone("grip_8_0", "hand", (0, w - 7.6, 0)); s.box(q, (-1, w - 8.6, -1), (2, 2, 2), mat=glow); s.box(q, (-0.5, w - 9.6, -0.5), (1, 4, 1), mat=glow, rot=(0, 45, 0), pivot=(0, 0, 0))
    s.box("hand", (-1, w - 5.6, -1), (2, 2, 2), "belly")
    wide = {"grip_0_0": [0, 0, -30], "grip_1_0": [0, 0, 30], "grip_2_0": [-28, 0, 0]}; clap = {"grip_0_0": [8, 0, 15], "grip_1_0": [8, 0, -15], "grip_2_0": [16, 0, 0]}
    if t < 3: wide.pop("grip_2_0"); clap.pop("grip_2_0")
    spin = {"grip_8_0": [(0, [0, 0, 0]), (4, [0, 1440, 0])]} | {f"grip_{i}_0": [(0, [0, 0, 0]), (2.2, [0, 0, 0]), (2.26, [0, 0, k * 9]), (2.32, [0, 0, -k * 4]), (2.38, [0, 0, k * 9]), (2.5, [0, 0, 0]), (4, [0, 0, 0])] for i, k in ((0, -1), (1, 1))}
    moves(s, wide, clap, [(0.24, -1), (0.46, -1), (0.52, 1), (0.58, 0.3), (0.63, 1), (0.69, 0.3), (0.75, 1)], spin)
    done(s, 0.6, True)


def three(fn):
    def go():
        for t in (1, 2, 3): fn(t)
    go.__name__ = fn.__name__
    return go


ALL = [arm_claw, arm_pincer, arm_scythe, arm_tentacle, arm_ape, arm_monkey, arm_raptor, arm_walker, three(arm_edge), three(arm_breaker), three(arm_shock)]
