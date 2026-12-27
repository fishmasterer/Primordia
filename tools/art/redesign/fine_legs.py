"""More of the finer creature parts (see fine.py, which writes them): seven legs: stout, jumper, armoured, strider, paddle, talon and insect."""
from fine import *  # noqa: F401,F403


DOWN = {"w": (1.9, B), "g": (2.6, B)}


def scutes(k=0):
    """Broad scales down the front of a shin, one row over the next, pale at each lower edge."""
    return lambda c: (c.tone + (1.1 if c.fy % 3 == 2 and abs(c.n[1]) < 0.5 else 0) + (0.5 if (c.fx + c.fy // 3) % 3 == 0 else 0) + k, A)


def toe(s, x, a, l, w=2, h=2, z=-1.5, claw=2, tag="foot", y=0.1):
    """A toe that points forward and a to the side, with a claw on it."""
    at = dict(rot=(0, a, 0), pivot=(x, 0, z)); y += 0.02 * a / 18
    s.box("ik_foot", (x - w / 2, y, z - l), (w, h, l), tag, **at)
    if claw: s.box("ik_foot", (x - 0.5, 0.05, z - l - claw + 0.3), (1, 1, claw), "claw", **at)


def leg_stout():
    """A heavy walker's leg: a round thigh, a plain shin that narrows to the ankle, and a broad paw of three thick toes, each
    apart from the next with a nail of its own."""
    s = leg("leg_stout", limb("smooth", 31, 0.5), (7, 9, 8), (6, 9, 5))
    s.box("ik_upper", (-4, -5, -5), (8, 7, 10)); s.box("ik_upper", (-3.5, -7.6, -4.6), (7, 3, 9))
    s.box("ik_foot", (-3, 0, -2.6), (6, 3, 6), "foot"); s.box("ik_foot", (-2.5, 2.4, -2.4), (5, 2, 5), "foot")
    for x, a, l in ((-2.5, 14, 2), (0, 0, 3), (2.5, -14, 2)):
        at = dict(rot=(0, a, 0), pivot=(x, 0, -2)); y = 0.02 + 0.01 * (a > 0)
        s.box("ik_foot", (x - 1, y, -2 - l), (2, 2, l), "foot", **at)
        s.box("ik_foot", (x - 0.5, y + 0.02, -3.2 - l), (1, 1, 2), "claw", **at)
    leg_done(s, 0.85); grain("leg_stout")


def leg_jumper():
    """A spring: a haunch as big as a ham, a thin shin that folds under it with its tendon standing clear, and a foot as long
    as the shin that lies along the ground."""
    s = leg("leg_jumper", limb("fur", 32, 0.7), (6, 9, 8), (3, 12, 3)); n = s.knee
    s.box("ik_upper", (-3.5, -6, -4), (7, 9, 11)); s.box("ik_upper", (-3, -8.4, -4.4), (6, 5, 8)); s.box("ik_upper", (-3.6, -3.6, 1), (7, 5, 5))
    s.box("ik_lower", (-2.02, n - 3, -2.4), (4, 5, 5)); s.box("ik_lower", (-1.02, n - 9, 1), (2, 8, 1), "belly")
    s.box("ik_foot", (-1.5, 0.6, -2), (3, 3, 5), "foot"); s.box("ik_foot", (-2, 0.1, -6), (4, 2, 8), "foot"); s.box("ik_foot", (-1, 1.5, -5), (2, 1, 6), "belly")
    s.box("ik_foot", (-0.5, 1.6, 2.6), (1, 1, 3), "claw", rot=(-28, 0, 0), pivot=(0, 2, 2.6))
    for x, a in ((-1.3, 9), (1.3, -9)): toe(s, x, a, 3, z=-5.6, claw=3)
    s.plane("ik_foot", (-2.5, 0.6, 2.9), (5, 4, 0), [".www.", "wwgww", "gwwgw", ".g.g."], FR)
    leg_done(s, 1.0); grain("leg_jumper")


def leg_armored():
    """An armoured leg: three plates down the outside of the thigh, each over the next, a horn at the knee, banded scutes down
    the shin and a broad nailed foot."""
    s = leg("leg_armored", limb("scales", 33, 0.6), (7, 9, 8), (5, 9, 5)); n = s.knee

    def plate(k): return lambda c: (c.tone + 0.3 * k + (1.5 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else -0.6 if c.fy == 0 or c.n[1] > 0.5 else 0.6 * (hash2(c.fx // 2, c.fy, k, 33) < 0.25)), A)
    s.box("ik_upper", (-3.4, -5, -4.6), (7, 7, 9))
    for i, (y, w, l) in enumerate(((-2.4, 3, 11), (-5.6, 3, 10), (-8.6, 2, 8))): s.box("ik_upper", (2.4, y, -l / 2), (w, 4, l), mat=plate(i), rot=(0, 0, 13), pivot=(3, y + 4, 0))
    for z in (-3, 1): s.box("ik_upper", (4.6, -0.6, z), (2, 2, 2), "horn", rot=(0, 0, -24), pivot=(5, 0.4, z + 1))
    s.box("ik_lower", (-3, n - 3, -3.6), (6, 4, 6)); s.box("ik_lower", (-2.06, n - 2.2, -4.8), (4, 3, 2), mat=plate(0))
    s.box("ik_lower", (-1, n - 1, -6.2), (2, 2, 3), "horn", rot=(-34, 0, 0), pivot=(0, n - 0.2, -3.4)); s.box("ik_lower", (-1.98, n - 7, -3.36), (4, 5, 2), mat=scutes())
    s.box("ik_foot", (-4, 0, -4), (8, 3, 8), "foot"); s.box("ik_foot", (-3, 2, -3), (6, 2, 6), mat=scutes(0.4))
    for x, a in ((-2.6, 12), (0, 0), (2.6, -12)): s.box("ik_foot", (x - 1, 0.04, -5.8 + (x != 0) * 0.6), (2, 2, 3), "claw", rot=(0, a, 0), pivot=(x, 0, -3))
    leg_done(s, 0.88); grain("leg_armored")


def leg_strider():
    """A wader's stilt: a feathered drumstick, a shin like a cane, scaled and knuckled at the joint, and long spread toes."""
    s = leg("leg_strider", limb("fur", 34, 0.7), (4, 9, 5), (2, 15, 2)); n = s.knee
    s.box("ik_upper", (-3, -5, -3.6), (6, 7, 8)); s.box("ik_upper", (-2.5, -7.4, -3), (5, 4, 6))
    s.plane("ik_upper", (0, -9.4, 0.6), (0, 8, 6), quills(6, 8, [(0, 7, -34, 5, 2, -30), (0, 5, -46, 5.4, 2, -24), (0, 3, -60, 4, 2, -20)], tip="e", at=0.5), FR)
    for x in (1, -1): s.plane("ik_upper", (x * 2.6, -10, -2.6), (0, 4, 6), ["wwwwww", "gwwgww", "wgg.wg", ".g..g."], DOWN)
    s.box("ik_lower", (-1.5, n - 2, -1.6), (3, 3, 3), mat=scutes(0.8)); s.box("ik_lower", (-1.04, n - 14, -1.06), (2, 13, 1), mat=scutes()); s.box("ik_lower", (-1.5, n - 14.6, -1.5), (3, 2, 3), mat=scutes(0.6))
    s.box("ik_foot", (-1.5, 0.3, -1.5), (3, 2, 3), mat=scutes(0.4))
    for x, a, l in ((-1, 32, 5), (0, 0, 6), (1, -32, 5)):
        at = dict(rot=(0, a, 0), pivot=(x, 0, -1)); s.box("ik_foot", (x - 0.5, 0.1 + a * 0.001, -1 - l), (1, 1, l), mat=scutes(0.3), **at); s.box("ik_foot", (x - 1, 0.06 + a * 0.001, -1 - l * 0.6), (2, 1, 2), mat=scutes(0.7), **at)
        s.box("ik_foot", (x - 0.5, 0.04, -2.6 - l), (1, 1, 2), "claw", **at)
    s.box("ik_foot", (-0.5, 0.1, 1), (1, 1, 3), mat=scutes(0.3)); s.box("ik_foot", (-0.48, 0.05, 3.7), (1, 1, 1), "claw")
    leg_done(s, 1.4); grain("leg_strider")


def leg_paddle():
    """A swimmer's leg: short, thick and smooth, a swept fin off the back of the thigh, and a broad web stretched over four
    long toes."""
    s = leg("leg_paddle", limb("smooth", 35, 0.6), (6, 8, 7), (5, 8, 5)); n = s.knee
    s.box("ik_upper", (-3.5, -5, -4), (7, 7, 9))
    s.plane("ik_upper", (0.6, -6.4, 2.8), (0, 8, 7), quills(7, 8, [(0, 7, 4, 6.4, 2.4, -40), (0, 5, -8, 6, 2.4, -36), (0, 3, -22, 5, 2.4, -30)], tip="s", at=0.55), FR)
    s.box("ik_lower", (-2.02, n - 2, -3), (4, 3, 6)); s.box("ik_lower", (-3, n - 7, -2.02), (6, 3, 4), "belly")
    s.box("ik_foot", (-3, 0.1, -3), (6, 3, 6), "foot"); rows, W, L = [], 14, 9
    for b in range(L):                                                      # front edge first
        far = L - 1 - b; half = 2.6 + far * 0.55; row = ""
        for a in range(W):
            u = a - (W - 1) / 2; d = min(abs(u - s_ * far * 0.62 - s_ * 0.9) for s_ in (-0.95, -0.32, 0.32, 0.95))
            row += "." if abs(u) > half or far > 6 and d > 0.9 else "m" if d < 0.6 else "s" if far > 5 or (a + b) % 3 == 0 else "w"
        rows.append(row)
    s.plane("ik_foot", (-W / 2, 0.8, -11), (W, 0, L), rows, {**FR, "m": (1, B), "w": (1.2, A), "s": (2.1, A)})
    for t in (-0.95, -0.32, 0.32, 0.95):
        at = dict(rot=(0, -t * 33, 0), pivot=(t * 1.6, 0, -2)); s.box("ik_foot", (t * 1.6 - 0.5, 0.2, -10 + abs(t) * 1.4), (1, 1, 8), "foot", **at); s.box("ik_foot", (t * 1.6 - 0.5, 0.12, -11.4 + abs(t) * 1.4), (1, 1, 2), "claw", **at)
    leg_done(s, 0.75); grain("leg_paddle")


def leg_talon():
    """A raptor's leg: a deep feathered thigh, scutes down a hard thin shin, two gripping toes and a great sickle held up on the
    inner one."""
    s = leg("leg_talon", limb("fur", 36, 0.7), (5, 9, 7), (3, 12, 3)); n = s.knee
    s.box("ik_upper", (-3.5, -6, -5), (7, 8, 10)); s.box("ik_upper", (-3, -8.6, -4.2), (6, 4, 7))
    s.plane("ik_upper", (0, -11, 1.6), (0, 11, 7), quills(7, 11, [(0, 10, -30, 6, 2.4, -34), (0, 7.4, -44, 6, 2.4, -26), (0, 5, -58, 5, 2.4, -20)], tip="e", at=0.5), FR)
    s.plane("ik_upper", (3.1, -11.4, -4), (0, 4, 8), ["wwwwwwww", "wgwwgwwg", "g.wg.wg.", "..g..g.."], DOWN)
    s.box("ik_lower", (-2.02, n - 2.6, -2.4), (4, 4, 5)); s.box("ik_lower", (-1.52, n - 11, -2.04), (3, 9, 1), mat=scutes(0.2))
    s.box("ik_foot", (-1.5, 0.4, -1.6), (3, 4, 4), mat=scutes(0.4))
    for x, a, l in ((0.4, 4, 5), (2, -20, 4)):
        at = dict(rot=(0, a, 0), pivot=(x, 0, -1)); s.box("ik_foot", (x - 1, 0.1 + a * 0.002, -1 - l), (2, 2, l), mat=scutes(0.3), **at); s.box("ik_foot", (x - 0.5, 0.05, -4 - l), (1, 1, 3), "claw", rot=(8, a, 0), pivot=(x, 0, -1))
    s.box("ik_foot", (-2.6, 1.6, -4.4), (2, 2, 4), mat=scutes(0.3), rot=(24, 18, 0), pivot=(-1.4, 2.4, -1))
    for y, z, h, r in ((3, -5.6, 3, 18), (1.5, -6.8, 3, -16)): s.box("ik_foot", (-3 + (z < -6) * 0.02, y - 0.4, z), (1, h, 2 if h > 2 and y > 2 else 1), mat=lambda c: ramp(CLAW, 2.6 - 1.6 * (1 - c.down)), rot=(r, 18, 0), pivot=(-1.6, y + 1, -4))
    s.box("ik_foot", (-0.5, 0.1, 1.6), (1, 1, 3), mat=scutes(0.3))
    leg_done(s, 1.15); grain("leg_talon")


def leg_insect():
    """A jointed crawler's leg: a glossy thigh swollen in the middle, a dark ball of a knee, a thin spined shin and a hooked foot."""
    def shell(c): return (c.tone + (-0.8 if c.fx in (1, 2) and abs(c.n[1]) < 0.5 and c.down < 0.6 else 0.5 * (c.down > 0.8)), B)

    def hard(k): return lambda c: (c.tone + k + (0.9 if c.fy % 4 == 3 and abs(c.n[1]) < 0.5 else 0), D)
    s = leg("leg_insect", limb("smooth", 37, 0.6), (3, 11, 4), (2, 12, 2)); n = s.knee
    s.box("ik_upper", (-2, -8, -3), (4, 7, 6), mat=shell); s.box("ik_upper", (-2.5, -6.6, -2.4), (5, 4, 5), mat=shell); s.box("ik_upper", (-1.96, -1.6, -2.4), (4, 3, 5), "mark"); s.box("ik_upper", (-2.02, -10.6, -2), (4, 2, 4), mat=scutes(0.4))
    s.box("ik_lower", (-2, n - 2, -2), (4, 4, 4), mat=hard(0.6)); s.box("ik_lower", (-1.5, n - 6.4, -1.5), (3, 5, 3), mat=hard(0))
    for i, (y, l) in enumerate(((n - 3.4, 4), (n - 6, 3), (n - 8.4, 3))):
        s.box("ik_lower", (-0.5, y, 0.8), (1, 1, l), "claw", rot=(-38, 0, 0), pivot=(0, y + 0.5, 1))
        s.box("ik_lower", (0.6, y - 1, -0.5), (2, 1, 1), "claw", rot=(0, 0, -38), pivot=(1, y - 0.5, 0))
    s.box("ik_foot", (-1, 0.4, -1), (2, 3, 2), mat=hard(0.6)); s.box("ik_foot", (-1.5, 0.2, -2.4), (3, 1, 3), mat=hard(1))
    for x in (1, -1): s.box("ik_foot", (x * 1 - 0.5, 0.05, -5), (1, 1, 3), "claw", rot=(0, -x * 26, 0), pivot=(x, 0, -2))
    s.box("ik_foot", (-0.5, 0.05, 1), (1, 1, 2), "claw")
    leg_done(s, 1.05); grain("leg_insect")


ALL = [leg_stout, leg_jumper, leg_armored, leg_strider, leg_paddle, leg_talon, leg_insect]
