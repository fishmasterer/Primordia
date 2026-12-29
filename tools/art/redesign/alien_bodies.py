"""The sculpted bodies of the creatures of other planets, and the limbs and eyes drawn to go with them.

Usage: python3 tools/art/redesign/alien.py   (from the repository root; it runs this too)

Each body is one idea pushed far enough to read from a distance. See sculpt.py for how a body is drawn and painted.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import finish, BASE, ACCENT, DETAIL  # noqa: E402
from sculpt import (Kit, Sculpt, material, over, mirror, ramp, hash2, fur_stroke, scale_rows, leg, leg_done, arm, arm_done,  # noqa: E402
                    limb_material, BONE, GUM, DARK)
from forms import eye_part, eye_box, lids  # noqa: E402

D, A, B = DETAIL, ACCENT, BASE


# ================================================================================================ shared pieces

def spots_glow(where):
    """Small lights in the creature's own colour at the places where(c) says."""
    def f(c):
        return ("glow", 0.5, D, 230) if c.tag == "skin" and where(c) else None
    return f


def fingers(s, n=3, length=4, palm=(3, 3, 2), tag="mark", tip="claw", thumb=True):
    """A hand under the wrist: a palm, n fingers of two joints that curl on the grip, and a thumb."""
    w = s.wrist
    pw, ph, pd = palm
    s.box("hand", (-pw / 2, w - ph, -pd / 2), palm, tag)
    tracks = {}
    for i in range(n):
        z = -pd / 2 + (i + 0.5) * pd / n - 0.5 if n > 1 else -0.5
        x = (i - (n - 1) / 2) * (pw / n)
        b0 = s.bone(f"grip_{i}_0", "hand", (x, w - ph, 0), rot=(0, 0, 0))
        s.box(b0, (x - 0.5, w - ph - length / 2, -0.5), (1, int(length / 2) + 0, 1), tag)
        b1 = s.bone(f"grip_{i}_1", b0, (x, w - ph - length / 2, 0), rot=(-12, 0, 0))
        s.box(b1, (x - 0.5, w - ph - length, -0.5), (1, int(length / 2), 1), tip)
        tracks[b0] = [(0, [0, 0, 0]), (1.0, [-40, 0, 0])]
        tracks[b1] = [(0, [0, 0, 0]), (1.0, [-50, 0, 0])]
    if thumb:
        t = s.bone("grip_9_0", "hand", (pw / 2, w - 1, -pd / 2), rot=(0, 0, 24))
        s.box(t, (pw / 2 - 0.5, w - 3, -pd / 2 - 0.5), (1, 2, 1), tag)
        tracks[t] = [(0, [0, 0, 0]), (1.0, [-30, 0, 0])]
    s.clip("grip", 1.0, tracks)


# ================================================================================================ walker
# A tall crested strider: upright on long legs, broad in the shoulder and narrow in the waist, with a long skull
# swept back into a crest, a dark band across lit eyes and no snout at all.

def kit_walker():
    def belly(c):
        if c.group in ("chest", "hips"):
            return c.n[2] < -0.5 and abs(c.x) < 2.6
        if c.group == "neck":
            return c.n[2] < -0.5
        if c.group == "head":
            return c.ly < -1 and c.n[2] < 0.5 and c.n[1] < 0.5
        return False

    def marks(c):
        y = int(math.floor(c.y))
        if c.group in ("chest", "hips", "neck"):
            if c.n[2] > 0.5:
                return abs(c.x) < 1.5 or (y % 4 == 0 and abs(c.x) < 3.5)   # a spine stripe with short bars off it
            if abs(c.n[0]) > 0.5:
                return y % 4 == 0 and c.lz > 0.5                               # the bars come round onto the flank
        if c.group == "head" and c.tag == "skin":                              # the dark band its eyes look out of
            return (c.n[2] < -0.5 or (abs(c.n[0]) > 0.5 and c.lz < -1)) and -1 <= c.ly < 2
        return False

    def tex(c, ch):
        if ch == A and c.group in ("chest", "hips") and c.n[2] < -0.5:
            return 0.5 if int(math.floor(c.y)) % 3 == 0 else 0           # belly plates
        if ch == D and c.group == "head" and c.tag == "skin":
            return 1
        return 0

    lights = spots_glow(lambda c: c.group == "chest" and abs(c.n[0]) > 0.5 and int(math.floor(c.y)) in (23, 25, 27) and 0 <= c.lz < 1)
    m = over(material(belly, marks, tex), lights)
    k = Kit("walker", m)
    fin = {"m": (2, D), "d": (3.5, D), "a": (1.5, A), "g": ("glow", 1, D, 220)}

    # ---- hips: a narrow waist over a pelvis, and a stiff fin of a tail to balance with
    g = k.group("hips", (0, 18.6, 2.3), upright=True)
    k.box(g, (-2.5, -1, -2), (5, 5, 4))
    k.box(g, (-3.5, -4.5, -2.5), (7, 4, 5))
    mirror(k, g, (3, -4, -2), (1, 3, 4), "mark")
    tail = k.bone("whip0", g, pivot=(0, -2, 2.5))
    k.plane(tail, (0, -9, 2), (0, 8, 8),
            ["ddd.....", "mmmdd...", "mmmmmdd.", ".dmmmmmd", ".mddmmmg", "..mmddmd", "...mmmd.", ".....d.."], fin)

    # ---- chest: ribs, a keel, a yoke of shoulders with a mantle of fins
    g = k.group("chest", (0, 25.4, 2.2), upright=True)
    k.box(g, (-4, -4, -3), (8, 6, 6))
    k.box(g, (-5.5, 1, -2.5), (11, 3, 5))
    k.box(g, (-2.5, -3.5, -3.7), (5, 6, 1), "belly")
    mirror(k, g, (5, 0.5, -2), (2, 4, 4), "mark")
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (6, 2.5, 0)))
    for s in (1, -1):
        b = k.bone(f"mantle{'r' if s > 0 else 'l'}", g, pivot=(s * 4.5, 3, 2), rot=(0, s * 38, 0))
        k.plane(b, (4.5 if s > 0 else -11.5, -2, 2), (7, 7, 0),
                ["dddddddg", "mmmmmmd.", "mmmmmd..", "ddmmmd..", "mmddd...", "mmd.....", "dd......"], fin, flip=s > 0)
    k.clip("flare", 1.0, {"mantler": [(0, [0, 0, 0]), (0.3, k.turn("upright", [0, -30, 0])), (1, [0, 0, 0])],
                          "mantlel": [(0, [0, 0, 0]), (0.3, k.turn("upright", [0, 30, 0])), (1, [0, 0, 0])]})

    # ---- neck: slender, with a pale throat
    g = k.group("neck", (0, 29.6, 1.6), upright=True)
    k.box(g, (-1.5, -3, -1.5), (3, 6, 3))
    k.box(g, (-1, -2, -2.3), (2, 4, 1), "belly")

    # ---- head: a long skull swept back, a narrow chin, a ridge for a nose
    g = k.group("head", (0, 32.1, -1.9))
    k.box(g, (-4, -1, -4), (8, 5, 8))
    k.box(g, (-3, 4, -3), (6, 1, 6))
    k.box(g, (-3, 0, 2), (6, 4, 6), rot=(-22, 0, 0), pivot=(0, 2, 3))
    k.box(g, (-2, 2, 6), (4, 3, 4), rot=(-36, 0, 0), pivot=(0, 3, 6))

    def mouth(c):
        if c.n[2] < -0.5 and c.fy == c.fh - 1 and 1 <= c.fx < c.fw - 1:
            return (3.5, A)
        return None
    k.box(g, (-3, -4, -4), (6, 3, 6), mat=over(m, mouth))
    mirror(k, g, (3, -4.5, -3.5), (1, 3, 4), "belly")
    k.box(g, (-0.5, -2.5, -4.6), (1, 4, 1), "mark")
    jaw = k.bone("jaw", g, pivot=(0, -3.5, 1))
    k.box(jaw, (-2, -5, -3.8), (4, 1, 4), "belly")
    fang = k.bone("meat_fangs", g)
    mirror(k, fang, (1.5, -5.5, -4.4), (1, 2, 1), "tooth")
    k.eye((2.4, 0.5, -3.25))

    # crests: a sail, a pair of horns, or two trailing lappets
    c0 = k.bone("altA0_sail", g, pivot=(0, 4, 0))
    k.plane(c0, (0, 2.5, -3), (0, 8, 14),
            ["........dddg..", "......ddmmmdd.", "....ddmmmmmmdg", "..ddmmmmdddmd.", ".dmmmddddmmd..", "dmmddmmmmdd...", "mmmmmmddd.....", "mmmmmm........"], fin)
    c1 = k.bone("altA1_horns", g)
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", c1, pivot=(s * 2.5, 3.5, 0), rot=(-28, 0, s * 10))
        k.box(h0, (s * 2.5 - 1, 3, -1), (2, 2, 5), "horn")
        h1 = k.bone(f"horn_b{s}", h0, pivot=(s * 2.5, 4, 4), rot=(-22, 0, 0))
        k.box(h1, (s * 2.5 - 0.5, 3.5, 3.5), (1, 1, 5), "tooth")
    c2 = k.bone("altA2_lappets", g)
    k.box(c2, (-1, 4.5, -3), (2, 1, 8), "mark")
    for s in (1, -1):
        w0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", c2, pivot=(s * 3.5, 1, 5), rot=(24, 0, 0))
        k.box(w0, (s * 3.5 - 1, -4, 4.5), (2, 6, 2), "mark")
        w1 = k.bone(f"whip1{'r' if s > 0 else 'l'}", w0, pivot=(s * 3.5, -4, 5.5), rot=(-14, 0, 0))
        k.box(w1, (s * 3.5 - 0.5, -9, 5), (1, 5, 1), "glow")
    k.finish(glow=True)


def leg_walker():
    """A strider's leg: a full thigh, a thin shank in a dark stocking, and a narrow foot of two long toes and a spur."""
    def sock(c):
        if c.bone == "ik_upper":
            return c.tag == "skin" and int(math.floor(c.y)) % 4 == 1 and (c.n[2] > 0.5 or (c.n[0] > 0.5 and c.lz > 0))
        return True
    m = limb_material(sock)
    s = leg("leg_walker", m, (4, 9, 5), (3, 9, 3))
    s.box("ik_upper", (-2.5, -5, -3), (5, 5, 6))
    s.box("ik_upper", (-1.5, -9.5, -3.2), (3, 2, 1), "belly")            # knee cap
    s.box("ik_lower", (-1, s.knee - 5, 0.5), (2, 4, 2), "mark")            # calf
    s.box("ik_foot", (-1.5, 0, -2), (3, 2, 4), "mark")
    for x in (-1.5, 0.5):
        s.box("ik_foot", (x, 0, -6), (1, 1, 4), "mark")
        s.box("ik_foot", (x, 0, -7), (1, 1, 1), "claw")
    s.box("ik_foot", (-0.5, 1, 2), (1, 1, 2), "claw", rot=(-25, 0, 0), pivot=(0, 1, 2))
    leg_done(s, 1.15)


def arm_walker():
    """A strider's arm: long and lean, a round shoulder, a dark glove from the elbow fin down and three long fingers."""
    m = limb_material(lambda c: c.bone in ("ik_lower", "hand") or c.bone.startswith("grip"))
    s = arm("arm_walker", m, (3, 8, 3), (3, 8, 3))
    s.box("ik_upper_plus", (-2, -3, -2), (4, 3, 4))
    s.plane("ik_lower_plus", (0, s.elbow - 5, 1.5), (0, 6, 3), ["mm.", "mam", "mam", "mm.", "m..", "m.."], {"m": (2.5, D), "a": (1.5, A)})
    fingers(s, 3, 4)
    arm_done(s, 0.6)


def eyes_lantern():
    """Slanted and lit from inside, with no white: the outer corner stands higher than the inner one."""
    p = eye_part("eyes_lantern", 8)
    p.reserve = (40, 5)
    eye_box(p, [-1.5, -1.5, -1], lids(["II.", "IPI", ".iI"], 1, lid="D"), 8, 0, glow=True)
    finish(p, "EYES", 0.12, "alien", 0.95, 50, True, view="mouth", min_w=64, glow=True)


PL = {"m": (2, D), "d": (3.5, D), "l": (1, D), "a": (1.5, A), "c": (2.5, A), "b": (2, B), "s": (3, B), "k": (3.5, B),
      "g": ("glow", 1, D, 220), "h": ("fix", BONE[1]), "j": ("fix", BONE[3])}


def furry(c, ch):
    return fur_stroke(c) if c.tag in ("skin", "belly", "mark", "shin") else 0


# ================================================================================================ ape
# A mossback: a boulder of a chest on knuckles, a crest of a skull, a bare flat face under one heavy brow, and a
# saddle of another colour over its back.

def kit_ape():
    def belly(c):
        return c.group in ("chest", "hips") and (c.n[1] < -0.5 or (c.ly < -2 and c.n[2] < -0.5))

    def marks(c):
        if c.group == "chest":
            return c.ly > 1 and c.lz > -1 and c.n[2] > -0.5         # the saddle starts behind the shoulders
        if c.group == "hips":
            return c.ly > 0 and c.lz < 2
        return False

    m = material(belly, marks, furry)
    k = Kit("ape", m)

    g = k.group("hips", (0, 10.6, 5.3))
    k.box(g, (-5, -3.5, -4.5), (10, 7, 9))
    k.box(g, (-4, -2.5, 3.5), (8, 5, 2))
    for s in (1, -1):
        k.plane(g, (s * 5.2, -6, -4), (0, 4, 8), ["bbbbbbbb", "sbsbbsbs", "s.sb.s.s", "..s....s"], PL)

    g = k.group("chest", (0, 13.9, -1.4))
    k.box(g, (-7, -5, -4.5), (14, 10, 9))
    k.box(g, (-6, 4, -4.5), (12, 3, 7), rot=(-6, 0, 0), pivot=(0, 5, 0))
    mirror(k, g, (6, -2, -5), (3, 6, 7))
    k.box(g, (-5, -5.6, -4), (10, 1, 8), "belly")
    for s in (1, -1):
        k.plane(g, (s * 9.2, -6, -5), (0, 5, 8), ["bbbbbbbb", "bsbbsbbs", "s.bs.sbs", "..s..s.s", ".....s.."], PL)
    k.p.bone("at_arm", parent="chest", pivot=[8, 0, -2])

    g = k.group("neck", (0, 15.7, -5.9))
    k.box(g, (-4, -3, -2.5), (8, 6, 5))

    g = k.group("head", (0, 17.9, -10.7))
    k.box(g, (-4.5, -3, -3), (9, 7, 7))

    def face(c):
        if c.n[2] < -0.5 and c.fy == 2 and c.fx in (2, 4):
            return ramp(DARK, 3)
        return None
    k.box(g, (-3.5, -3.5, -4.5), (7, 5, 2), "belly", mat=over(m, face))
    k.box(g, (-2.5, -4, -5.5), (5, 3, 2), "belly")
    k.box(g, (-5, 1, -5), (10, 2, 3), mat=lambda c: (c.tone + (1.5 if c.n[1] < -0.5 else 0.5), A))   # one heavy bare brow
    k.box(g, (-1, -1.2, -4.8), (2, 2, 1), mat=lambda c: (c.tone + 0.5, A))                          # the bridge of the nose
    mirror(k, g, (4, -4.5, -2.5), (2, 6, 5), mat=lambda c: (c.tone + 1 + furry(c, B), B))         # dark whiskers
    mirror(k, g, (5.5, -0.5, 0), (1, 3, 2), "belly")
    jaw = k.bone("jaw", g, pivot=(0, -3.5, 0))

    def lip(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 1)
        return (c.tone + 0.5, A)
    k.box(jaw, (-3.5, -6, -5.2), (7, 2, 6), "belly", mat=lip)
    tusk = k.bone("meat_tusks", jaw)
    mirror(k, tusk, (2.2, -5, -5.7), (1, 3, 1), "tooth")
    k.eye((2, -0.4, -3.75))
    c0 = k.bone("altA0_crest", g)
    k.box(c0, (-2.5, 4, -2.5), (5, 2, 6))
    k.box(c0, (-1.5, 6, -1.5), (3, 1, 5), "mark")
    c1 = k.bone("altA1_horns", g)
    for s in (1, -1):
        h0 = k.bone(f"hornr{s}", c1, pivot=(s * 3.5, 3, -2), rot=(30, 0, -s * 25))
        k.box(h0, (s * 3.5 - 1, 3, -3), (2, 3, 2), "horn")
        h1 = k.bone(f"hornt{s}", h0, pivot=(s * 3.5, 6, -2), rot=(-40, 0, 0))
        k.box(h1, (s * 3.5 - 0.5, 5.5, -2.5), (1, 3, 1), "tooth")
    k.box(c1, (-3, 4, -2.5), (6, 1, 5))
    c2 = k.bone("altA2_ruff", g)
    k.box(c2, (-3.5, 4, -2.5), (7, 1, 6))
    for s in (1, -1):
        k.plane(c2, (s * 6.1, -7, -2), (0, 9, 5), ["kbbbk", "bbbbb", "bkbbb", "bbbkb", "bkbbb", "bbkbk", "kb.bk", ".b.k.", ".k..."], PL)
    k.finish()


def arm_ape():
    """A knuckle-walker's arm: a boulder of a shoulder, a forearm thicker than the upper arm with a fringe of long
    hair, and a dark fist it walks on."""
    m = limb_material(None, furry)
    s = arm("arm_ape", m, (5, 9, 6), (6, 9, 6))
    s.box("ik_upper_plus", (-3.5, -5, -3.5), (7, 5, 7))
    s.box("ik_lower_plus", (-3.5, s.elbow - 6, -3.5), (7, 5, 7))
    s.plane("ik_lower_plus", (3.6, s.elbow - 9, -3), (0, 7, 6), ["bbbbbb", "bsbbsb", "bsbbsb", "s.bs.b", "s.s..s", "..s..s", ".....s"], PL)
    w = s.wrist
    s.box("hand", (-2.5, w - 3, -3), (5, 3, 6), "dark", mat=lambda c: ramp(DARK, c.tone - 1.5))
    for z in (-2.5, -1, 0.5, 2):
        s.box("hand", (-3, w - 3.5, z), (3, 2, 1), "dark", mat=lambda c: ramp(DARK, c.tone - 0.5))
    s.box("hand", (2, w - 2.5, -4), (1, 2, 2), "dark")
    arm_done(s, 0.6)


def leg_ape():
    """An ape's hind leg: short, thick and bowed, on a long dark foot with a thumb of a big toe."""
    m = limb_material(None, furry)
    s = leg("leg_ape", m, (5, 6, 6), (4, 5, 5))
    s.box("ik_upper", (-3, -4, -3.5), (6, 4, 7))
    s.box("ik_foot", (-2.5, 0, -3), (5, 2, 6), "dark")
    for x in (-2.5, -0.5, 1.5):
        s.box("ik_foot", (x, 0, -5), (1, 1, 2), "dark")
    s.box("ik_foot", (-3.5, 0, -3), (1, 1, 3), "dark", rot=(0, 25, 0), pivot=(-2.5, 0, -1))
    leg_done(s, 0.8)


# ================================================================================================ monkey
# A ringtail: a small body, a big round head with a pale heart of a face, great dark eyes, ears like dishes and a
# long ringed tail with a brush at the end.

def kit_monkey():
    def belly(c):
        return c.group in ("chest", "hips") and c.n[1] < 0.5 and c.ly < -0.5 and abs(c.lx) < 2.6

    def marks(c):
        if c.group.startswith("tail"):
            return int(math.floor(c.z)) % 4 < 2
        if c.group == "head":
            return c.ly > 2.5 and c.tag == "skin"                    # a dark cap
        return False

    def coat(c, ch):
        # it sits up, so what was drawn as the top of its body is its back: no brighter than its sides
        return furry(c, ch) + (1 if c.group in ("chest", "hips") and c.n[1] > 0.5 else 0)

    m = material(belly, marks, coat)
    k = Kit("monkey", m)
    g = k.group("tail3", (0, 3, 12))
    k.box(g, (-1, -1, -2), (2, 2, 9))
    k.box(g, (-1.5, -1.5, 6), (3, 3, 4), "mark")
    g = k.group("tail2", (0, 3, 9))
    k.box(g, (-1, -1, -2), (2, 2, 4))
    g = k.group("tail1", (0, 3.4, 5.8))
    k.box(g, (-1, -1, -2), (2, 2, 4))
    g = k.group("hips", (0, 5.6, 2.8))
    k.box(g, (-2.5, -2.5, -3), (5, 5, 6))
    mirror(k, g, (2, -3, -1.5), (1, 4, 4))
    g = k.group("chest", (0, 9, 0))
    k.box(g, (-3, -3, -3.5), (6, 6, 7))
    k.box(g, (-2.5, -3.5, -3), (5, 1, 4), "belly")
    for s in (1, -1):
        k.plane(g, (s * 3.1, -5, -3), (0, 3, 6), ["bbbbbb", "s.bs.b", "..s..s"], PL)
    k.p.bone("at_arm", parent="chest", pivot=[3, 0, -2])
    g = k.group("neck", (0, 11.3, -3.2))
    k.box(g, (-2, -2, -1.5), (4, 4, 3))
    k.box(g, (-3, -2.5, -1), (6, 2, 2), "belly")

    g = k.group("head", (0, 11.9, -7.2))
    k.box(g, (-4, -3, -3.5), (8, 7, 7))
    k.box(g, (-3, 4, -2.5), (6, 1, 5))
    heart = [".aa..aa.", "aaaaaaaa", "aaaaaaaa", "caaaaaac", ".caaaac.", "..cccc.."]
    k.plane(g, (-4, -3, -3.6), (8, 6, 0), heart, PL)
    k.box(g, (-1.5, -3.5, -4.6), (3, 2, 2), "belly", mat=over(m, lambda c: ramp(DARK, 3) if c.n[2] < -0.5 and c.fy == 0 and c.fx == 1 else None))
    jaw = k.bone("jaw", g, pivot=(0, -3, -1))
    k.box(jaw, (-1.5, -4.2, -4.2), (3, 1, 3), "belly")
    for s in (1, -1):
        e = k.bone("ear_r" if s > 0 else "ear_l", g, pivot=(s * 4, 1.5, -0.5), rot=(0, -s * 20, 0))
        k.box(e, (4 if s > 0 else -8, 0, -1), (4, 5, 1), mat=over(m, lambda c: (1.5, A) if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else None))
        k.plane(g, (s * 4.1, -5, -3), (0, 4, 4), ["bbbb", "bsbb", "sb.s", ".s.."], PL)
    k.eye((2.1, -0.2, -2.85))
    c0 = k.bone("altA0_tuft", g)
    k.plane(c0, (0, 4.5, -3), (0, 4, 7), ["..dd...", ".dmmd.d", "dmmmmdm", "mmmmmmm"], PL)
    c1 = k.bone("altA1_tassels", g)
    for s in (1, -1):
        w = k.bone(f"whip0{'r' if s > 0 else 'l'}", c1, pivot=(s * 7, 5, -0.5), rot=(0, 0, -s * 20))
        k.box(w, (s * 7 - 0.5, 4.5, -1), (1, 4, 1), "mark")
    k.bone("altA2_plain", g)
    k.finish()


def arm_monkey():
    """A monkey's arm: thin and long, pale down the inside, with a small dark hand."""
    m = limb_material(None, furry)
    s = arm("arm_monkey", m, (2, 6, 2), (2, 6, 2))
    s.box("ik_upper_plus", (-1.5, -2, -1.5), (3, 2, 3))
    fingers(s, 3, 2, palm=(2, 2, 2), tag="dark", tip="dark")
    arm_done(s, 0.6)


def leg_monkey():
    """A monkey's leg: a round haunch, a thin shank and a long narrow dark foot."""
    m = limb_material(None, furry)
    s = leg("leg_monkey", m, (3, 5, 4), (2, 5, 2))
    s.box("ik_upper", (-2, -3, -2.5), (4, 3, 5))
    s.box("ik_foot", (-1, 0, -3), (2, 1, 4), "dark")
    s.box("ik_foot", (-1.5, 0, -4), (3, 1, 1), "dark")
    leg_done(s, 0.7)


def eyes_orb():
    """Large, round and dark, with a rim of colour and one bright glint: the eye of something small and wary."""
    p = eye_part("eyes_orb", 8)
    p.reserve = (40, 5)
    eye_box(p, [-1.5, -1.5, -1], lids(["aPA", "PHP", "aPP"], 1, lid="S"), 8, 0)
    finish(p, "EYES", 0.12, "alien", 0.95, 50, True, view="mouth", min_w=64)


# ================================================================================================ centaur
# A mask stag: a deer's barrel on four thin legs, a second body standing at the front of it, and for a face a smooth
# tall mask with eyes in it and no mouth to be seen.

def kit_centaur():
    def belly(c):
        if c.group == "hips":
            return c.n[1] < -0.5 or (abs(c.n[0]) > 0.5 and c.ly < -1.5)
        if c.group == "chest":
            return c.n[2] < -0.5 and abs(c.lx) < 2.5
        return False

    def marks(c):
        if c.group in ("hips", "tail1"):
            # a dappled rump: pale-ringed spots are left to the texture; here, the dark dorsal line
            if c.n[1] > 0.5 and abs(c.lx) < 1:
                return True
            return c.tag == "skin" and c.lz > -1 and c.ly > -1 and hash2(math.floor(c.x / 2), math.floor(c.y / 2), math.floor(c.z / 2), 7) < 0.22
        if c.group in ("chest", "neck"):
            return c.n[2] > 0.5 and abs(c.lx) < 1
        return False

    m = material(belly, marks)
    k = Kit("centaur", m)
    g = k.group("tail3", (0, 3, 14))
    w = k.bone("whip0", g, pivot=(0, 0, -2), rot=(-50, 0, 0))
    k.plane(w, (0, -4, -2), (0, 6, 9), ["mm.......", "mmmmm....", "dmmmmmm..", ".dmmmmmmd", "..ddmmmd.", "....ddd.."], PL)
    g = k.group("tail2", (0, 3.6, 12))
    k.box(g, (-1, -1, -2), (2, 2, 4), "mark")
    g = k.group("tail1", (0, 3.6, 9.1))
    k.box(g, (-1.5, -1, -2.5), (3, 3, 5))
    g = k.group("hips", (0, 4.1, 2.4))
    k.box(g, (-3.5, -3, -6), (7, 6, 12))
    k.box(g, (-4, -2.5, 1.5), (8, 6, 5))
    k.box(g, (-4, -2.5, -6.5), (8, 6, 4))
    g = k.group("chest", (0, 8.4, -3.7), upright=True)
    k.box(g, (-3, -3.5, -2.5), (6, 8, 5))
    k.box(g, (-3.5, -6.5, -3), (7, 4, 6))
    k.box(g, (-4.5, 2, -2), (9, 3, 4))
    k.box(g, (-2, -2, -3.2), (4, 5, 1), "belly")
    mirror(k, g, (4, 1.5, -1.5), (2, 3, 3), "mark")
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (5, 3, 0)))
    g = k.group("neck", (0, 13.1, -6.3), upright=True)
    k.box(g, (-1.5, -3, -1.5), (3, 6, 3))
    k.plane(g, (0, -3, 1.5), (0, 6, 3), ["mm.", "mmd", "mm.", "mmd", "mm.", "md."], PL)

    g = k.group("head", (0, 15.7, -10))
    k.box(g, (-3, -3, -3), (6, 6, 7))
    k.box(g, (-2, -4, -2.5), (4, 1, 4))

    def mask(c):
        if c.n[2] < -0.5:
            if c.fx in (0, c.fw - 1) or c.fy in (0, c.fh - 1):
                return (2.5, A)
            if abs(c.lx) < 0.6 and c.ly > 0:
                return (2.5, D)
            if c.ly < -3 and abs(c.lx) < 1.6:
                return (3, A)
        return None
    k.box(g, (-3.5, -5, -4), (7, 9, 1), "belly", mat=over(m, mask))
    k.box(g, (-2.5, -6, -3.8), (5, 1, 1), "belly")
    jaw = k.bone("jaw", g, pivot=(0, -3, 0))
    k.box(jaw, (-2, -5, -3), (4, 1, 4))
    for s in (1, -1):
        e = k.bone("ear_r" if s > 0 else "ear_l", g, pivot=(s * 3, 1, 1), rot=(0, -s * 30, -s * 15))
        k.plane(e, (3 if s > 0 else -8, 0, 1), (5, 3, 0), ["bbbb.", "baabb", ".bbbb"], PL, flip=s < 0)
    k.eye((1.9, -0.6, -3.25))
    c0 = k.bone("altA0_lyre", g)
    for s in (1, -1):
        h0 = k.bone(f"hornr{s}", c0, pivot=(s * 2, 3, 0), rot=(12, 0, -s * 22))
        k.box(h0, (s * 2 - 1, 3, -1), (2, 5, 2), "horn")
        h1 = k.bone(f"hornm{s}", h0, pivot=(s * 2, 8, 0), rot=(-10, 0, s * 30))
        k.box(h1, (s * 2 - 0.5, 7.5, -0.5), (1, 5, 1), "horn")
        h2 = k.bone(f"hornt{s}", h1, pivot=(s * 2, 12.5, 0), rot=(-10, 0, s * 26))
        k.box(h2, (s * 2 - 0.5, 12, -0.5), (1, 4, 1), "tooth")
    c1 = k.bone("altA1_antlers", g)
    for s in (1, -1):
        b = k.bone(f"antler{s}", c1, pivot=(s * 2, 3, 0.5), rot=(10, s * 20, 0))
        k.plane(b, (2 if s > 0 else -11, 2.5, 0.5), (9, 9, 0),
                [".....h..h", "..h..h.h.", "..h..hh..", "..hh.h...", "...hhh.h.", "...jhhh..", "..jjh....", ".jj......", "jj......."], PL, flip=s < 0)
    c2 = k.bone("altA2_blade", g)
    k.plane(c2, (0, 2.5, -4), (0, 9, 9),
            ["......hh.", "....hhhhh", "...hhjjhh", "..hhj..jh", ".hhj....h", ".hj......", "hhj......", "hj.......", "jj......."], PL)
    k.finish()


def leg_centaur():
    """A stag's leg: a lean thigh, a long cannon bone in a dark stocking, a tuft at the fetlock and a small cloven hoof."""
    m = limb_material(lambda c: c.bone == "ik_lower")
    s = leg("leg_centaur", m, (3, 7, 4), (2, 8, 2))
    s.box("ik_upper", (-2, -4, -2.5), (4, 4, 5))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -1.5), (3, 2, 3))
    s.box("ik_foot", (-1.5, 0, -2), (3, 2, 3), "dark")
    s.plane("ik_foot", (0, 1, 0.5), (0, 3, 3), ["mm.", "mmm", ".md"], PL)
    leg_done(s, 1.0)


# ================================================================================================ harvester
# A lantern pod: a small shelled body slung between six stilts, a bladder of light behind it, a head that is mostly
# eyes, and a trunk to drink with.

def kit_harvester():
    def lamp(c):
        if c.tag == "sac":
            vein = (int(math.floor(c.z)) + int(math.floor(c.y)) // 2) % 3 == 0 if abs(c.n[1]) < 0.5 else int(math.floor(c.z)) % 3 == 0
            return ("glow", 1.5 if vein else 0.5, A if vein else D, 90 if vein else 200)
        return None

    def marks(c):
        return c.group == "chest" and c.n[1] > 0.5 and (int(math.floor(c.z)) % 3 == 0 or abs(c.lx) < 1)

    m = over(material(lambda c: c.n[1] < -0.5, marks), lamp)
    k = Kit("harvester", m)
    g = k.group("hips", (0, 3.7, 3.5))
    k.box(g, (-4, -3, -2), (8, 7, 8), "sac")
    k.box(g, (-3, -4, -1), (6, 1, 6), "sac")
    k.box(g, (-3, 4, -1), (6, 1, 6), "sac")
    k.box(g, (-3, -2, 6), (6, 5, 1), "sac")
    k.box(g, (-4.5, -1, -3), (9, 4, 2), "mark")
    g = k.group("chest", (0, 3.8, -1.3))
    k.box(g, (-4, -2.5, -3), (8, 6, 6))
    k.box(g, (-3, 3.5, -2.5), (6, 1, 5))
    k.box(g, (-3, -3.5, -2.5), (6, 1, 5), "belly")
    mirror(k, g, (4, -1, -2), (1, 3, 4), "mark")
    c0 = k.bone("altA0_spires", g)
    for i, (z, h) in enumerate(((-2, 5), (0.5, 7), (3, 4))):
        b = k.bone(f"spine{i}_0", c0, pivot=(0, 4, z), rot=(12, 0, 0))
        k.box(b, (-0.5, 4, z - 0.5), (1, h - 1, 1), "mark")
        k.box(b, (-0.5, 3 + h, z - 0.5), (1, 1, 1), "glow")
    c1 = k.bone("altA1_fan", g)
    k.plane(c1, (0, 4, -3), (0, 6, 8), ["...mmmg.", "..mdmmdm", ".mdmmdmm", "mdmmdmmg", "mmmdmmm.", "mmmmmm.."], PL)
    k.bone("altA2_bare", g)
    g = k.group("neck", (0, 3.9, -4.5))
    k.box(g, (-1.5, -1.5, -1.5), (3, 3, 3))
    g = k.group("head", (0, 3.9, -8.7))
    k.box(g, (-3, -2.5, -3), (6, 5, 6))
    k.box(g, (-2, 2.5, -2), (4, 1, 4), "mark")
    mirror(k, g, (3, -1.5, -2.5), (1, 3, 3), "mark")
    t0 = k.bone("whip0t", g, pivot=(0, -1.5, -3), rot=(-25, 0, 0))
    k.box(t0, (-1, -5.5, -4), (2, 4, 2), "belly")
    t1 = k.bone("whip1t", t0, pivot=(0, -5.5, -3), rot=(-25, 0, 0))
    k.box(t1, (-0.5, -9, -3.5), (1, 4, 1), "belly")
    for s in (1, -1):
        a0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", g, pivot=(s * 1.5, 3, -2), rot=(-40, 0, -s * 14))
        k.box(a0, (s * 1.5 - 0.5, 3, -2.5), (1, 5, 1), "mark")
        a1 = k.bone(f"whip1{'r' if s > 0 else 'l'}", a0, pivot=(s * 1.5, 8, -2), rot=(-40, 0, 0))
        k.box(a1, (s * 1.5 - 0.5, 7.5, -2.5), (1, 4, 1), "glow")
    k.eye((2, 0, -2.25))
    k.finish(glow=True)


def leg_stilt():
    """A stilt: a short thigh, a ball of a knee and a shin as thin as a reed, standing on a pale point."""
    m = limb_material(lambda c: c.bone == "ik_lower")
    s = leg("leg_stilt", m, (2, 7, 2), (1, 11, 1))
    s.box("ik_upper", (-1.5, -2, -1.5), (3, 2, 3))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -1.5), (3, 3, 3))
    s.box("ik_foot", (-0.5, 0, -0.5), (1, 2, 1), "claw")
    s.box("ik_foot", (-1, 2, -1), (2, 1, 2), "mark")
    leg_done(s, 1.15)


# ================================================================================================ rearer
# A hooded rearer: a heavy coil that stands its front half straight up, a hood that spreads on either side of the
# neck with an eye painted on each wing, and a smooth helm of a head.

def kit_rearer():
    def belly(c):
        if c.group in ("chest", "neck"):
            return c.n[2] < -0.5 and abs(c.lx) < 3
        if c.group in ("hips", "tail1", "tail2", "tail3"):
            return c.n[1] < -0.5
        if c.group == "head":
            return c.ly < -2 and c.n[1] < 0.5
        return False

    def marks(c):
        if c.group in ("hips", "tail1", "tail2", "tail3"):
            return c.n[1] > -0.5 and int(math.floor(c.z)) % 5 < 2 and c.ly > -1
        if c.group in ("chest", "neck"):
            return c.n[2] > -0.5 and int(math.floor(c.y)) % 5 < 2 and c.lz > -1
        return False

    def tex(c, ch):
        if ch == A:
            a = c.y if c.group in ("chest", "neck") else c.z
            return 0.5 if int(math.floor(a)) % 2 == 0 else 0            # belly scutes
        return 0

    m = material(belly, marks, tex)
    k = Kit("rearer", m)
    g = k.group("tail3", (0, 9, 18))
    k.box(g, (-1.5, -1.5, -2), (3, 3, 7))
    k.box(g, (-1, -1, 4.5), (2, 2, 5))
    b0 = k.bone("altB0_lamp", g)
    k.box(b0, (-1.5, -1.5, 9), (3, 3, 3), "glow")
    b1 = k.bone("altB1_sting", g)
    k.box(b1, (-0.5, -0.5, 9), (1, 1, 4), "tooth", rot=(25, 0, 0), pivot=(0, 0, 9))
    g = k.group("tail2", (0, 9, 14))
    k.box(g, (-2, -2, -2.5), (4, 4, 5))
    g = k.group("tail1", (0, 9.1, 9.7))
    k.box(g, (-2.5, -2.5, -3), (5, 5, 6))
    g = k.group("hips", (0, 10.2, 2.8))
    k.box(g, (-3.5, -3, -5.5), (7, 6, 11))
    k.box(g, (-3, -2.5, 4.5), (6, 5, 2))
    g = k.group("chest", (0, 15.3, -3.5), upright=True)
    k.box(g, (-3.5, -5.5, -3), (7, 11, 6))
    k.box(g, (-3, -4.5, -3.6), (6, 9, 1), "belly")
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (3.5, 1, 0)))
    g = k.group("neck", (0, 20.4, -6.3), upright=True)
    k.box(g, (-2.5, -3.5, -2.5), (5, 7, 5))
    hood = [".......mmmmm", ".....mmmmddm", "...mmmmaammd", "..mmmaaaaamd", ".mmmaaddaamm", "mmmaadggdamm", "mmmaadggdamd", "mmmaaaddaamm",
            ".mmmaaaaammd", ".mmmmaaammm.", "..mmmmmmmmd.", "...mmmmmmm..", "....mmmmd...", ".....mmd...."]
    for s in (1, -1):
        b = k.bone(f"hood{'r' if s > 0 else 'l'}", g, pivot=(s * 1.5, 0, 2), rot=(0, s * 14, 0))
        k.plane(b, (1.5 if s > 0 else -13.5, -9, 2), (12, 14, 0), hood, PL, flip=s > 0)
    k.clip("flare", 1.0, {"hoodr": [(0, [0, 0, 0]), (0.25, k.turn("upright", [0, -24, 0])), (0.7, k.turn("upright", [0, -24, 0])), (1, [0, 0, 0])],
                          "hoodl": [(0, [0, 0, 0]), (0.25, k.turn("upright", [0, 24, 0])), (0.7, k.turn("upright", [0, 24, 0])), (1, [0, 0, 0])]})
    g = k.group("head", (0, 22.2, -10.9))
    k.box(g, (-3.5, -2, -3.5), (7, 6, 7))
    k.box(g, (-2.5, 4, -2.5), (5, 1, 5))
    k.box(g, (-2.5, -3, -3), (5, 1, 5), "belly")
    k.box(g, (-4, 1.5, -3), (8, 1, 5), "mark")
    for i, x in enumerate((-2.25, -0.75, 0.75, 2.25)):
        long = (3, 4, 4, 3)[i]
        w0 = k.bone(f"barbel{i}0", g, pivot=(x, -2, -3.2), rot=(-8, 0, x * 3))
        k.box(w0, (x - 0.5, -2 - long, -3.8), (1, long, 1), "belly")
        w1 = k.bone(f"barbel{i}1", w0, pivot=(x, -2 - long, -3.3), rot=(-14, 0, 0))
        k.box(w1, (x - 0.5, -5 - long, -3.8), (1, 3, 1), "mark")
        st = k.bone(f"meat_sting{i}", w1)
        k.box(st, (x - 0.5, -6 - long, -3.8), (1, 1, 1), "tooth")
    k.clip("bite", 1.0, {f"barbel{i}0": [(0, [0, 0, 0]), (0.3, [-70, 0, 0]), (0.45, [-70, 0, 0]), (0.6, [15, 0, 0]), (1, [0, 0, 0])] for i in range(4)})
    k.eye((2.2, 0, -2.75))
    c0 = k.bone("altA0_crown", g)
    for i, z in enumerate((-1.5, 0.5, 2.5)):
        b = k.bone(f"spine{i}_0", c0, pivot=(0, 4.5, z), rot=(25, 0, 0))
        k.box(b, (-0.5, 4.5, z - 0.5), (1, 3, 1), "horn")
    c1 = k.bone("altA1_fin", g)
    k.plane(c1, (0, 4.5, -3), (0, 4, 8), ["....mmmg", "..mmmddm", ".mmddmm.", "mmmmmm.."], PL)
    k.finish(glow=True)


# ================================================================================================ hauler
# A shell hauler: four pillars under a high dome of overlapping plates, a low broad head with a shovel of a lower
# jaw, and a club on its tail.

def kit_hauler():
    def belly(c):
        return c.tag == "skin" and c.group in ("chest", "hips", "neck") and (c.n[1] < -0.5 or c.ly < -3.5)

    def tex(c, ch):
        if c.tag == "mark" and c.group in ("chest", "hips"):
            # plate rims: a pale lip along the trailing and lower edge of each plate
            if (abs(c.n[0]) > 0.5 and c.fy == c.fh - 1) or (c.n[1] > 0.5 and c.fy == 0) or (abs(c.n[0]) > 0.5 and c.fx in (0, c.fw - 1)):
                return -1.5
            return 0.5 if (int(math.floor(c.z)) + int(math.floor(c.y if abs(c.n[0]) > 0.5 else c.x)) // 2) % 4 == 0 else 0
        if c.tag == "skin" and abs(c.n[1]) < 0.5:
            return 0.5 if int(math.floor(c.z + c.y * 0.5)) % 4 == 0 else 0       # folds in thick skin
        return 0

    m = material(belly, None, tex)
    k = Kit("hauler", m)
    g = k.group("tail3", (0, 6, 22))
    k.box(g, (-1.5, -1.5, -2), (3, 3, 4))
    k.box(g, (-2.5, -2.5, 1.5), (5, 5, 4), "horn")
    mirror(k, g, (2.5, -0.5, 2.5), (2, 1, 1), "tooth")
    g = k.group("tail2", (0, 6, 18))
    k.box(g, (-2, -2, -2.5), (4, 4, 5))
    g = k.group("tail1", (0, 6.3, 13.6))
    k.box(g, (-2.5, -2.5, -2.5), (5, 5, 5))
    g = k.group("hips", (0, 6.3, 6.7))
    k.box(g, (-6, -5.5, -5.5), (12, 10, 11))
    k.box(g, (-7.5, 0, -5), (15, 6, 5), "mark")
    k.box(g, (-6.5, -0.5, -0.5), (13, 6, 5), "mark")
    k.box(g, (-5, 0, 4), (10, 4, 2), "mark")
    g = k.group("chest", (0, 6.4, -2.5))
    k.box(g, (-6.5, -6, -5.5), (13, 11, 11))
    k.box(g, (-7, 0, -6), (14, 6, 6), "mark")
    k.box(g, (-8, 0.5, -1), (16, 7, 6), "mark")
    c0 = k.bone("altB0_ridge", g)
    for i, z in enumerate((-3, 2)):
        b = k.bone(f"spine{i}_0", c0, pivot=(0, 7, z), rot=(15, 0, 0))
        k.box(b, (-1, 6.5, z - 1), (2, 3, 2), "horn")
    k.bone("altB1_smooth", g)
    g = k.group("neck", (0, 6.4, -8.6))
    k.box(g, (-4, -4, -2.5), (8, 8, 5))
    g = k.group("head", (0, 9.1, -14.3))
    k.box(g, (-5, -3.5, -4), (10, 7, 8))
    k.box(g, (-6, -1.5, 2.5), (12, 7, 2), "mark")
    k.box(g, (-4, 3.5, -3), (8, 1, 5), "mark")
    k.box(g, (-4, -3, -6.5), (8, 4, 3), mat=over(m, lambda c: ramp(DARK, 3) if c.n[2] < -0.5 and c.fy == 1 and c.fx in (2, 5) else None))
    jaw = k.bone("jaw", g, pivot=(0, -3.5, 1))
    k.box(jaw, (-4.5, -5.5, -7.5), (9, 2, 9), "belly", mat=over(m, lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else None))
    mirror(k, jaw, (3, -4.5, -8.5), (1, 2, 2), "tooth")
    k.eye((4.25, 0.5, -1.5), rot=(0, -90, 0))
    a0 = k.bone("altA0_horn", g)
    h0 = k.bone("horn0", a0, pivot=(0, 0, -6), rot=(-20, 0, 0))
    k.box(h0, (-1, 0, -7), (2, 4, 2), "horn")
    k.box(h0, (-0.5, 4, -6.5), (1, 3, 1), "tooth")
    a1 = k.bone("altA1_brow", g)
    for s in (1, -1):
        hb = k.bone(f"browh{s}", a1, pivot=(s * 3.5, 3.5, -2), rot=(-35, 0, -s * 12))
        k.box(hb, (s * 3.5 - 1, 3.5, -3), (2, 4, 2), "horn")
        k.box(hb, (s * 3.5 - 0.5, 7.5, -2.5), (1, 3, 1), "tooth")
    a2 = k.bone("altA2_boss", g)
    k.box(a2, (-3, 0.5, -6), (6, 3, 3), "horn")
    k.finish()


def leg_pillar():
    """A pillar: a leg as thick at the ankle as at the hip, a plate over the knee and a round foot with three nails."""
    m = limb_material(None, lambda c, ch: 0.5 if abs(c.n[1]) < 0.5 and int(math.floor(c.y)) % 3 == 0 else 0)
    s = leg("leg_pillar", m, (6, 7, 6), (5, 6, 5))
    s.box("ik_upper", (-3.5, -4, -3.5), (7, 4, 7))
    s.box("ik_lower", (-3, s.knee - 2, -3.5), (6, 3, 2), "mark")
    s.box("ik_foot", (-3, 0, -3), (6, 2, 6))
    for x in (-3, -1, 1):
        s.box("ik_foot", (x + 0.5, 0, -4), (1, 2, 1), "claw")
    leg_done(s, 0.9)


# ================================================================================================ prowler
# A sabre prowler: a deep chest and a pinched waist on long legs, a row of blades down its back, four eyes, two long
# teeth and ears like knives.

def kit_prowler():
    def belly(c):
        return c.group in ("chest", "hips", "neck") and c.tag == "skin" and (c.n[1] < -0.5 or c.ly < -2.5)

    def marks(c):
        if c.tag != "skin":
            return False
        if c.group in ("chest", "hips", "tail1", "tail2", "tail3", "neck"):
            z = int(math.floor(c.z))
            return c.ly > -1 + (z % 4) * 0.5 and z % 4 < 2 and c.n[1] > -0.5     # tapering stripes over the back
        return False

    m = material(belly, marks)
    k = Kit("prowler", m)
    g = k.group("tail3", (0, 4, 22))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 9))
    k.plane(g, (0, -2, 5), (0, 5, 6), ["..mmm.", ".mmmmd", "mmmmmg", ".mmmmd", "..mmm."], PL)
    g = k.group("tail2", (0, 4, 17))
    k.box(g, (-1, -1, -2.5), (2, 2, 5))
    g = k.group("tail1", (0, 4, 12.9))
    k.box(g, (-1.5, -1.5, -2.5), (3, 3, 5))
    g = k.group("hips", (0, 4.1, 6.4))
    k.box(g, (-2.5, -2.5, -5.5), (5, 5, 11))
    mirror(k, g, (2, -3, -0.5), (2, 6, 5))
    g = k.group("chest", (0, 4.3, -2.4))
    k.box(g, (-3.5, -4.5, -5), (7, 8, 10))
    k.box(g, (-3, 3.5, -4.5), (6, 2, 7), rot=(-6, 0, 0), pivot=(0, 4, 0))
    mirror(k, g, (3, -3, -4.5), (2, 6, 5))
    for i, (z, h) in enumerate(((-3.5, 5), (0, 4), (3.5, 3))):
        b = k.bone(f"spine{i}_0", g, pivot=(0, 5, z), rot=(28, 0, 0))
        k.plane(b, (0, 4.5, z - 1), (0, h, 3), ["h..", "hh.", "hhj", "jhj", "jjj"][5 - h:], PL)
    g = k.group("neck", (0, 4.4, -8.2))
    k.box(g, (-2, -2, -3), (4, 5, 6))
    k.plane(g, (0, 2.5, -3), (0, 3, 6), ["m.m.m.", "mmmmmm", "mmmmmm"], PL)
    g = k.group("head", (0, 5.3, -13.8))
    k.box(g, (-3.5, -2.5, -3), (7, 6, 7))
    k.box(g, (-3, -3, -5.5), (6, 4, 3))
    k.box(g, (-2, 1, -5), (4, 1, 3))
    k.box(g, (-1, -0.5, -5.8), (2, 1, 1), "dark")
    mirror(k, g, (1, 3.5, -3.5), (3, 1, 3), "mark")
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 1))
    k.box(jaw, (-2.5, -4, -5.2), (5, 2, 7), "belly", mat=over(m, lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else None))
    mirror(k, g, (1.8, -6.5, -5.8), (1, 4, 1), "tooth")
    for s in (1, -1):
        e = k.bone("ear_r" if s > 0 else "ear_l", g, pivot=(s * 3, 2.5, 1), rot=(-30, 0, -s * 18))
        k.plane(e, (s * 3, 2, 0), (0, 3, 8), ["mmmmmm..", "mammmmmd", ".mmmmd.."], PL)
    k.eye((2.2, 1.2, -2.25))
    k.eye((3.25, -0.4, -1.2), rot=(0, -90, 0), name="at_eye2")
    k.finish(glow=True)


def leg_prowler():
    """A runner's leg: a haunch full of muscle, a long thin shank and a narrow paw with three hooked claws."""
    m = limb_material(lambda c: c.bone in ("ik_lower", "ik_foot") and c.tag != "claw")
    s = leg("leg_prowler", m, (3, 7, 5), (2, 8, 2))
    s.box("ik_upper", (-2, -5, -3), (4, 5, 6))
    s.box("ik_lower", (-1.5, s.knee - 2, 0.5), (3, 3, 2))
    s.box("ik_foot", (-1.5, 0, -3), (3, 2, 4))
    for x in (-1.6, -0.5, 0.6):
        s.box("ik_foot", (x, 0, -4.5), (1, 1, 2), "claw")
    leg_done(s, 1.0)


# ================================================================================================ raptor
# A plume runner: a hunter on two legs with its body level and a long tail out behind, a long toothed snout, and one
# family of feathers worn four times: a crest, a mane down the neck and back, a fringe on each arm and a fan at the tail.

def kit_raptor():
    def belly(c):
        if c.group == "head":
            return False
        return c.n[1] < -0.5 or (c.ly < -1.5 and abs(c.n[0]) > 0.5)

    def tex(c, ch):
        if ch == B and c.tag == "skin" and c.group != "head":
            z = int(math.floor(c.z))
            if z % 5 < 2 and (c.n[1] > 0.5 or c.ly > 0.5 - (z % 5)):
                return 1.5                                           # dark bars over the back, in the hide's own colour
        return scale_rows(c) * 0.5 if ch == A else 0

    m = material(belly, None, tex)
    k = Kit("raptor", m)
    g = k.group("tail3", (0, 5, 27))
    k.box(g, (-1, -1, -2), (2, 2, 9))
    k.plane(g, (0, -3, 2), (0, 7, 8), ["...mmmd.", ".mmmmmmd", "mmdmmmmg", "mmmmdmmd", "mmdmmmmg", ".mmmmmmd", "...mmmd."], PL)
    for s in (1, -1):
        v = k.bone(f"vane{s}", g, pivot=(0, 0, 3), rot=(0, 0, s * 62))
        k.plane(v, (0, 0, 2), (0, 4, 7), ["..mmmd.", "mmmmmmg", "mdmmmd.", "mmm...."], PL)
    g = k.group("tail2", (0, 5, 21))
    k.box(g, (-1.5, -1.5, -2.5), (3, 3, 5))
    g = k.group("tail1", (0, 5, 16))
    k.box(g, (-2, -2, -2.5), (4, 4, 5))
    g = k.group("hips", (0, 5, 8))
    k.box(g, (-3, -3.5, -5.5), (6, 7, 11))
    mirror(k, g, (3, -3, -3.5), (1, 5, 6))
    k.plane(g, (0, 3.5, -5), (0, 3, 10), ["d.m..d.m..", "mdmm.mdmm.", "mmmmmmmmmm"], PL)
    g = k.group("chest", (0, 5.5, -2))
    k.box(g, (-3.5, -4, -5), (7, 8, 10))
    k.box(g, (-2.5, -4.6, -4), (5, 1, 8), "belly")
    mirror(k, g, (3.5, -2, -4), (1, 4, 4))
    k.plane(g, (0, 4, -5), (0, 4, 10), ["d..m..d..m", "md.md.md.m", "mmdmmdmmdm", "mmmmmmmmmm"], PL)
    k.p.bone("at_arm", parent="chest", pivot=[4, -1.5, -3])
    g = k.group("neck", (0, 9, -9))
    k.box(g, (-2, -2, -3.5), (4, 4, 7))
    k.box(g, (-1.5, -2.6, -3), (3, 1, 6), "belly")
    k.plane(g, (0, 2, -3.5), (0, 3, 7), ["d.m.d.m", "mdmmdmm", "mmmmmmm"], PL)

    g = k.group("head", (0, 12, -14))
    k.box(g, (-3, -2, -2), (6, 5, 6))
    k.box(g, (-2.5, -2, -7), (5, 4, 5))
    k.box(g, (-2, 2, -6), (4, 1, 4), mat=lambda c: (c.tone + 1, B))               # the ridge of the snout
    mirror(k, g, (1.5, 3, -3), (2, 1, 4), mat=lambda c: (c.tone + 1.5, B))         # brows that scowl
    mirror(k, g, (0.5, 1.2, -7.3), (1, 1, 1), "dark")
    for s in (1, -1):
        k.plane(g, (s * 2.6, -3.5, -7), (0, 2, 6), ["hhhhhh", "h.h.hj"], PL)
    k.plane(g, (-2.5, -3.5, -7.1), (5, 2, 0), ["hhhhh", "h.h.h"], PL)
    jaw = k.bone("jaw", g, pivot=(0, -2, 2))

    def lip(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 1)
        return (c.tone, A)
    k.box(jaw, (-2, -4, -6.5), (4, 2, 9), "belly", mat=lip)
    for s in (1, -1):
        k.plane(jaw, (s * 2.1, -3, -6.5), (0, 1, 5), ["h.h.h"], PL)
    k.eye((3.05, 0.8, -0.5), rot=(0, -90, 0))
    c0 = k.bone("altA0_plumes", g, pivot=(0, 3, 0), rot=(-18, 0, 0))
    k.plane(c0, (0, 2.5, -2), (0, 7, 9), ["....mmdg.", "..mmmmmdg", ".mmdmmmd.", "mmmmmdmmg", "mmdmmmmd.", "mmmmmm...", "mmmm....."], PL)
    c1 = k.bone("altA1_horns", g)
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", c1, pivot=(s * 2, 2.5, 1), rot=(-30, 0, s * 12))
        k.box(h0, (s * 2 - 1, 2.5, 0), (2, 2, 5), "horn")
        h1 = k.bone(f"horn_b{s}", h0, pivot=(s * 2, 3.5, 5), rot=(-20, 0, 0))
        k.box(h1, (s * 2 - 0.5, 3, 4.5), (1, 1, 4), "tooth")
    c2 = k.bone("altA2_frill", g)
    for s in (1, -1):
        f = k.bone(f"frill{s}", c2, pivot=(s * 3, 0, 3), rot=(0, s * 40, 0))
        k.plane(f, (s * 3, -3, 3), (0, 7, 6), ["..mmd.", ".mmmmg", "mmdmmd", "mmmmmg", "mmdmmd", ".mmmmg", "..mmd."], PL)
    k.finish(glow=True)


def scutes(c):
    """The bare lower leg and foot of a bird or a lizard, in the belly's colour."""
    if c.bone in ("ik_lower", "ik_foot") and c.tag in ("skin", "shin"):
        return (c.tone + (0.5 if int(math.floor(c.y)) % 2 == 0 else 0), A)
    return None


def leg_raptor():
    """A runner's leg: a great feathered thigh, a bare scaled shank, and a foot of three toes with one hooked claw
    carried off the ground."""
    m = over(limb_material(None), scutes)
    s = leg("leg_raptor", m, (4, 8, 6), (2, 9, 2))
    s.box("ik_upper", (-2.5, -5, -3.5), (5, 5, 7))
    s.plane("ik_upper", (0, -10, 2.5), (0, 6, 4), ["mmm.", "mdmm", "mmmd", "dmmg", ".mm.", "..d."], PL)
    s.box("ik_foot", (-1.5, 0, -2), (3, 2, 4))
    for x in (-1.6, -0.5, 0.6):
        s.box("ik_foot", (x, 0, -5), (1, 1, 3))
        s.box("ik_foot", (x, 0, -6), (1, 1, 1), "claw")
    s.box("ik_foot", (-2.1, 1, -2.4), (1, 3, 1), "claw", rot=(35, 0, 0), pivot=(-1.6, 1.5, -1.9))  # against the foot, not beside it
    leg_done(s, 1.15, glow=True)


def arm_raptor():
    """A small folded arm with a fringe of long feathers from the elbow, and two hooked fingers."""
    m = limb_material(None)
    s = arm("arm_raptor", m, (2, 5, 2), (2, 5, 2))
    s.plane("ik_lower_plus", (0, s.elbow - 6, 1), (0, 7, 5), ["mmm..", "mdmm.", "mmmmd", "mdmmg", "mmmd.", ".mmg.", "..d.."], PL)
    fingers(s, 2, 2, palm=(2, 2, 2), tag="belly", tip="claw", thumb=False)
    arm_done(s, 0.6, glow=True)


# ================================================================================================ crawler
# A shardback: a low plated body on six jointed legs, with a cluster of crystals growing from its back that light
# the ground around it. The same crystal stands on each knee and at the end of each feeler.

def kit_crawler():
    def marks(c):
        return c.tag == "skin" and c.n[1] > 0.5 and (int(math.floor(c.z)) % 4 == 0 or abs(c.lx) < 1)

    def tex(c, ch):
        return scale_rows(c, 4) * 0.5 if ch == B and abs(c.n[1]) < 0.5 else 0

    def shard(c):
        if c.tag == "glow":
            edge = c.fx in (0, c.fw - 1) and c.fw > 1
            return ("glow", 0.5 + (1.0 if edge else 0) + c.down * 1.5, D, 235 - int(c.down * 120))
        return None

    m = over(material(lambda c: c.n[1] < -0.5, marks, tex), shard)
    k = Kit("crawler", m)
    g = k.group("hips", (0, 4, 4))
    k.box(g, (-5, -3, -5), (10, 6, 10))
    k.box(g, (-4, 3, -4), (8, 1, 8))
    k.box(g, (-3.5, -2, 5), (7, 4, 2))
    k.box(g, (-5.5, -1, -4), (11, 2, 2), "mark")
    for i, (x, z, h, rx, rz) in enumerate(((0, 0, 9, 12, 0), (-2.5, -2, 6, -10, 22), (2.5, -1.5, 7, 4, -24), (-1.5, 3, 5, 30, 14), (2, 3, 4, 34, -18))):
        b = k.bone(f"shard{i}", g, pivot=(x, 4, z), rot=(rx, 0, rz))
        k.box(b, (x - 1, 4, z - 1), (2, h - 2, 2), "glow")
        k.box(b, (x - 0.5, 2 + h, z - 0.5), (1, 2, 1), "glow")
    g = k.group("chest", (0, 4, -4))
    k.box(g, (-4.5, -3, -4.5), (9, 6, 9))
    k.box(g, (-3.5, 3, -3.5), (7, 1, 7))
    k.box(g, (-3.5, -3.6, -3.5), (7, 1, 7), "belly")
    mirror(k, g, (4.5, -1, -3), (1, 3, 6), "mark")
    c0 = k.bone("altA0_shards", g)
    for i, (x, z, h, rz) in enumerate(((-2, 0, 4, 20), (2, 1, 5, -16), (0, -2, 3, 0))):
        b = k.bone(f"bud{i}", c0, pivot=(x, 4, z), rot=(-14, 0, rz))
        k.box(b, (x - 0.5, 4, z - 0.5), (1, h, 1), "glow")
    c1 = k.bone("altA1_spines", g)
    for i, z in enumerate((-3, 0, 3)):
        b = k.bone(f"spine{i}_0", c1, pivot=(0, 4, z), rot=(24, 0, 0))
        k.plane(b, (0, 4, z - 1), (0, 4, 3), ["h..", "hh.", "hhj", "jhj"], PL)
    k.bone("altA2_bare", g)
    g = k.group("neck", (0, 4, -9))
    k.box(g, (-2.5, -2, -1.5), (5, 4, 3))
    g = k.group("head", (0, 4, -12))
    k.box(g, (-3.5, -2.5, -3), (7, 5, 6))
    k.box(g, (-2.5, 2.5, -2.5), (5, 1, 5), "mark")
    k.box(g, (-2.5, -1.5, -3.6), (5, 2, 1), "belly")
    for s in (1, -1):
        j = k.bone(f"whip0{'r' if s > 0 else 'l'}j", g, pivot=(s * 2.5, -2, -3), rot=(0, s * 18, 0))
        k.box(j, (s * 2.5 - 0.5, -3, -6.5), (1, 2, 4), "tooth")
        k.box(j, (s * 2.5 - 0.5 - s, -3, -7), (1, 1, 1), "tooth")
        a0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", g, pivot=(s * 2, 3, -2), rot=(-50, 0, -s * 16))
        k.box(a0, (s * 2 - 0.5, 3, -2.5), (1, 6, 1), "mark")
        a1 = k.bone(f"whip1{'r' if s > 0 else 'l'}", a0, pivot=(s * 2, 9, -2), rot=(-35, 0, 0))
        k.box(a1, (s * 2 - 0.5, 8.5, -2.5), (1, 3, 1), "glow")
    k.eye((2.2, 0.6, -2.25))
    k.finish(glow=True)


def leg_crawler():
    """A jointed leg in a shell: a thigh, a crystal standing on the knee, and a long shin down to one hooked claw."""
    def shard(c):
        if c.tag == "glow":
            return ("glow", 0.5 + c.down * 2, D, 220)
        return None
    m = over(limb_material(lambda c: c.bone == "ik_foot"), shard)
    s = leg("leg_crawler", m, (2, 8, 3), (2, 10, 2))
    s.box("ik_upper", (-1.5, -3, -2), (3, 3, 4))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -1.5), (3, 3, 3))
    s.box("ik_lower", (-0.5, s.knee + 1.5, -0.5), (1, 3, 1), "glow")
    s.box("ik_foot", (-1, 0, -1), (2, 2, 2))
    s.box("ik_foot", (-0.5, 0, -3), (1, 1, 2), "claw")
    leg_done(s, 1.1, glow=True)


# ================================================================================================ browser
# A lantern neck: a tall dappled browser on four slender legs, its long neck carrying a small head with two lit
# lures. Shelf caps grow in steps along its back and neck, and a third lure hangs at the end of its tail.

def kit_browser():
    def belly(c):
        if c.group in ("chest", "hips"):
            return c.n[1] < -0.5 or (c.ly < -2.5 and abs(c.n[0]) > 0.5)
        if c.group == "neck":
            return c.n[1] < -0.5
        return False

    def tex(c, ch):
        if ch == B and c.tag == "skin":
            a, b = (math.floor(c.z), math.floor(c.y)) if abs(c.n[0]) > 0.5 else (math.floor(c.x), math.floor(c.z + c.y))
            cell = hash2(a // 3, b // 3, 5)
            return 1 if cell < 0.3 and a % 3 != 2 and b % 3 != 2 else 0   # dapples, two pixels square
        return 0

    def lure(c):
        if c.tag == "glow":
            return ("glow", 0.5 + c.down, D, 240)
        return None

    m = over(material(belly, None, tex), lure)
    k = Kit("browser", m)
    cap = {"m": (2, D), "d": (3, D), "l": (1, D)}

    def shelf(g, y, z, w, d):
        """One shelf cap: a bright top, a dark rim under it."""
        k.box(g, (-w / 2, y, z), (w, 1, d), mat=lambda c: (1 if c.n[1] > 0.5 else 3, D))

    g = k.group("tail3", (0, 16, 26))
    k.box(g, (-0.5, -0.5, -2), (1, 1, 8))
    k.box(g, (-1.5, -1.5, 5), (3, 3, 3), "glow")
    g = k.group("tail2", (0, 17, 21))
    k.box(g, (-1, -1, -2.5), (2, 2, 5))
    g = k.group("tail1", (0, 18, 16))
    k.box(g, (-1.5, -1.5, -2.5), (3, 3, 5))
    g = k.group("hips", (0, 18, 8))
    k.box(g, (-4, -4, -6.5), (8, 8, 13))
    mirror(k, g, (4, -3, -1), (1, 6, 6))
    shelf(g, 4, -1, 7, 6)
    shelf(g, 5, 0, 5, 4)
    g = k.group("chest", (0, 21, -3))
    k.box(g, (-4, -4.5, -6.5), (8, 9, 13))
    k.box(g, (-3, -5.1, -5), (6, 1, 9), "belly")
    mirror(k, g, (4, -3, -5.5), (1, 6, 6))
    shelf(g, 4.5, 1, 7, 5)
    shelf(g, 5.5, 2, 5, 3)
    shelf(g, 4.5, -5, 5, 4)
    g = k.group("neck", (0, 31, -9))
    k.box(g, (-2, -2, -5), (4, 4, 14))
    k.box(g, (-1.5, -2.6, -4), (3, 1, 12), "belly")
    for z in (-3, 1, 5):
        shelf(g, 2, z, 4, 2)

    g = k.group("head", (0, 38, -12))
    k.box(g, (-2.5, -2, -3), (5, 5, 6))
    k.box(g, (-2, -2.2, -6.5), (4, 3, 4), "belly")
    k.box(g, (-2, 0.8, -5.5), (4, 1, 3))
    mirror(k, g, (0.5, -0.5, -6.8), (1, 1, 1), "dark")
    shelf(g, 3, -2, 4, 4)
    jaw = k.bone("jaw", g, pivot=(0, -2, 1))
    k.box(jaw, (-1.5, -3, -6), (3, 1, 7), "belly")
    for s in (1, -1):
        e = k.bone("ear_r" if s > 0 else "ear_l", g, pivot=(s * 2.5, 1.5, 1.5), rot=(0, 0, -s * 30))
        k.plane(e, (2.5 if s > 0 else -6.5, 0, 2), (4, 3, 0), ["bbb.", "baab", ".bbb"], PL, flip=s < 0)
    k.eye((2.55, 0.8, -1), rot=(0, -90, 0))
    c0 = k.bone("altA0_lures", g)
    for s in (1, -1):
        w0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", c0, pivot=(s * 1.5, 3, 0), rot=(-20, 0, -s * 14))
        k.box(w0, (s * 1.5 - 0.5, 3, -0.5), (1, 5, 1), "mark")
        w1 = k.bone(f"whip1{'r' if s > 0 else 'l'}", w0, pivot=(s * 1.5, 8, 0), rot=(-40, 0, 0))
        k.box(w1, (s * 1.5 - 0.5, 8, -0.5), (1, 2, 1), "mark")
        k.box(w1, (s * 1.5 - 1, 10, -1), (2, 2, 2), "glow")
    c1 = k.bone("altA1_antlers", g)
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", c1, pivot=(s * 1.5, 3, 0), rot=(0, 0, -s * 20))
        k.box(h0, (s * 1.5 - 0.5, 3, -0.5), (1, 5, 1), "horn")
        k.box(h0, (s * 1.5 - 0.5, 6, -2.5), (1, 1, 2), "horn")
        k.box(h0, (s * 1.5 - 0.5 + s, 7, -0.5), (1, 2, 1), "tooth")
    c2 = k.bone("altA2_cap", g)
    shelf(c2, 4, -3.5, 7, 7)
    shelf(c2, 5, -2, 4, 4)
    k.finish(glow=True)


def leg_browser():
    """A browser's leg: long and slender, a knob of a knee, a pale stocking and a cloven hoof."""
    m = over(limb_material(None), lambda c: (c.tone, A) if c.bone == "ik_lower" and c.tag in ("skin", "shin") and c.y < -14 else None)
    s = leg("leg_browser", m, (3, 9, 4), (2, 10, 2))
    s.box("ik_upper", (-2, -4, -2.5), (4, 4, 5))
    s.box("ik_lower", (-1.5, s.knee - 1.5, -1.5), (3, 3, 3))
    s.box("ik_foot", (-1.5, 0, -2), (1, 2, 3), "claw")
    s.box("ik_foot", (0.5, 0, -2), (1, 2, 3), "claw")
    s.box("ik_foot", (-1.5, 2, -1.5), (3, 1, 3), "mark")
    leg_done(s, 1.15)


# ================================================================================================ hopper
# A dune hopper: a pear of a body carried on two huge spring legs, tiny hands held to its chest, ears as long as its
# head and a long tail with a tuft to steer by.

def kit_hopper():
    def belly(c):
        if c.group in ("chest", "hips", "neck"):
            return c.n[1] < -0.5 or (c.ly < -1 and abs(c.lx) < 2.6 and c.n[2] < -0.5)
        return False

    def marks(c):
        if c.group.startswith("tail"):
            return c.tag == "skin" and int(math.floor(c.z)) % 5 == 0
        return c.group in ("chest", "hips") and c.tag == "skin" and c.n[1] > 0.5 and abs(c.lx) < 1   # a stripe down the back

    m = material(belly, marks, furry)
    k = Kit("hopper", m)
    g = k.group("tail3", (0, 4, 20))
    k.box(g, (-1, -1, -2), (2, 2, 8))
    k.box(g, (-1.5, -1.5, 5), (3, 3, 4), "mark")
    k.plane(g, (0, -2.5, 8), (0, 5, 3), ["m..", "mmd", "mmm", "mmd", "m.."], PL)
    g = k.group("tail2", (0, 4, 15))
    k.box(g, (-1, -1, -2.5), (2, 2, 5))
    g = k.group("tail1", (0, 5, 11))
    k.box(g, (-1.5, -1.5, -2.5), (3, 3, 5))
    g = k.group("hips", (0, 7, 5))
    k.box(g, (-4, -4, -4.5), (8, 8, 9))
    k.box(g, (-3, -3, 4.5), (6, 6, 1))
    mirror(k, g, (4, -4, -3), (1, 7, 7))
    g = k.group("chest", (0, 11, -1))
    k.box(g, (-3, -3.5, -4), (6, 7, 8))
    k.box(g, (-2.5, -4.1, -3.5), (5, 1, 6), "belly")
    for s in (1, -1):
        k.plane(g, (s * 3.1, -5, -3), (0, 3, 6), ["bbbbbb", "s.bs.b", "..s..s"], PL)
    k.p.bone("at_arm", parent="chest", pivot=[3, -1, -2.5])
    g = k.group("neck", (0, 14, -5))
    k.box(g, (-2, -2, -2), (4, 4, 4))
    k.box(g, (-2.5, -1, -2.5), (5, 2, 3), "belly")
    g = k.group("head", (0, 16, -9))
    k.box(g, (-3, -2.5, -3), (6, 6, 6))
    k.box(g, (-2, -2.7, -5.5), (4, 4, 3), "belly")
    k.box(g, (-1, 0.4, -5.9), (2, 1, 1), "dark")
    mirror(k, g, (3, -2.5, -2), (1, 3, 3), "belly")                    # cheek pouches
    for s in (1, -1):
        k.plane(g, (s * 2.1, -1.5, -5.6), (0, 1, 3), ["h.h"], PL)       # whiskers
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 0))
    k.box(jaw, (-1.5, -3.5, -5), (3, 1, 5), "belly")
    k.box(jaw, (-0.5, -3, -5.4), (1, 2, 1), "tooth")
    k.eye((2.2, 0.8, -2.25))
    c0 = k.bone("altA0_ears", g)
    for s in (1, -1):
        e = k.bone("ear_r" if s > 0 else "ear_l", c0, pivot=(s * 2, 3.5, 1), rot=(-12, 0, -s * 14))
        k.box(e, (s * 2 - 1, 3.5, 0.5), (2, 7, 1), mat=over(m, lambda c: (1.5, A) if c.n[2] < -0.5 and 0 < c.fy < c.fh - 1 else None))
        k.box(e, (s * 2 - 0.5, 10.5, 0.5), (1, 1, 1), "mark")
    c1 = k.bone("altA1_prongs", g)
    for s in (1, -1):
        e = k.bone("ear_r1" if s > 0 else "ear_l1", c1, pivot=(s * 3, 2, 1), rot=(0, 0, -s * 50))
        k.box(e, (s * 3 - 1, 2, 0.5), (2, 4, 1))
        h0 = k.bone(f"prong{s}", c1, pivot=(s * 1.5, 3.5, -1), rot=(-20, 0, 0))
        k.box(h0, (s * 1.5 - 0.5, 3.5, -1.5), (1, 5, 1), "horn")
        k.box(h0, (s * 1.5 - 0.5, 6, -2.5), (1, 1, 1), "tooth")
    c2 = k.bone("altA2_fan", g)
    for s in (1, -1):
        e = k.bone("ear_r2" if s > 0 else "ear_l2", c2, pivot=(s * 3, 2, 1), rot=(0, -s * 25, -s * 20))
        k.plane(e, (3 if s > 0 else -9, 0, 1), (6, 7, 0), ["..mmd.", ".mammd", "mmaamd", "mmaamm", "mmammd", ".mmmd.", "..md.."], PL, flip=s < 0)
    k.finish()


def leg_hopper():
    """A spring: a haunch like a drumstick, a thin shank folded under it, and a foot as long as the shank."""
    m = limb_material(None, furry)
    s = leg("leg_hopper", m, (4, 7, 7), (2, 8, 2))
    s.box("ik_upper", (-2.5, -5, -4), (5, 5, 8))
    s.box("ik_foot", (-1.5, 0, -7), (3, 2, 9), "belly")
    for x in (-1.5, 0.5):
        s.box("ik_foot", (x, 0, -9), (1, 1, 2), "claw")
    leg_done(s, 1.0)


# ================================================================================================ strutter
# A plume strutter: a round body high on two bare legs, a thin neck as long again, and a small head that is mostly
# beak. Its wings are two folded fans it cannot fly with; the same plumes stand on its head and pour from its tail.

def kit_strutter():
    def belly(c):
        return c.group in ("chest", "hips") and (c.n[1] < -0.5 or (c.ly < -2 and c.n[2] < -0.5))

    def tex(c, ch):
        return scale_rows(c, 3) * 0.5 if c.group in ("chest", "hips") and c.tag == "skin" else 0   # rows of small feathers

    m = material(belly, None, tex)
    k = Kit("strutter", m)
    g = k.group("tail3", (0, 20, 16))
    k.box(g, (-1, -1, -2), (2, 2, 3))
    for i, rz in enumerate((0, 38, -38)):
        b = k.bone(f"plume{i}", g, pivot=(0, 0, 0), rot=(18, 0, rz))
        k.plane(b, (0, -1, 0), (0, 6, 12), ["....mmmmmd..", "..mmmmdmmmmg", "mmmdmmmmmdmd", "mmmmmmdmmmmg", "..mmdmmmmmd.", "....mmmmm..."], PL)
    g = k.group("tail2", (0, 20, 13))
    k.box(g, (-1.5, -1.5, -1.5), (3, 3, 3))
    g = k.group("tail1", (0, 20, 10))
    k.box(g, (-2.5, -2.5, -2.5), (5, 5, 5))
    g = k.group("hips", (0, 20, 5))
    k.box(g, (-4.5, -4.5, -6), (9, 9, 12))
    k.box(g, (-3.5, -3.5, 6), (7, 7, 1))
    k.box(g, (-3.5, -5.1, -5), (7, 1, 9), "belly")
    for s in (1, -1):
        w = k.bone(f"mantle{'r' if s > 0 else 'l'}", g, pivot=(s * 4.6, 3, -4), rot=(0, 0, 0))
        k.plane(w, (s * 4.9, -5, -5), (0, 8, 13), ["mmmmmmmm.....", "mmdmmmmmmmm..", "mmmmmdmmmmmmd", "dmmmmmmmdmmmg", ".dmmdmmmmmmd.", "..dmmmmdmmg..", "....dmmmd....", "......dg....."], PL)
    k.clip("flare", 1.0, {"mantler": [(0, [0, 0, 0]), (0.3, [0, 0, 35]), (1, [0, 0, 0])],
                          "mantlel": [(0, [0, 0, 0]), (0.3, [0, 0, -35]), (1, [0, 0, 0])]})
    g = k.group("chest", (0, 24, -4))
    k.box(g, (-3.5, -4, -2), (7, 8, 9))                                   # the breast, where the neck leaves the body
    k.box(g, (-2.5, -3, -7), (5, 6, 5))
    k.box(g, (-2.5, -4.6, -1), (5, 1, 7), "belly")
    g = k.group("neck", (0, 31, -8))
    k.box(g, (-1.5, -1.5, -6), (3, 3, 12))
    k.box(g, (-0.5, -2.5, -5), (1, 1, 4), "mark")                       # a wattle down the throat
    g = k.group("head", (0, 37, -10))
    k.box(g, (-2.5, -2, -2.5), (5, 5, 5))
    k.box(g, (-1.5, -1, -7.5), (3, 3, 5), "horn")
    k.box(g, (-1, 2, -5.5), (2, 1, 3), "horn")
    k.box(g, (-1, -1, -8.5), (2, 2, 1), "tooth")
    mirror(k, g, (2.5, -1.5, -2), (1, 2, 2), "mark")                    # a bare patch behind the eye
    jaw = k.bone("jaw", g, pivot=(0, -1.5, -1))
    k.box(jaw, (-1, -2.5, -7), (2, 1, 6), "horn")
    k.box(jaw, (-0.5, -4.5, -3.5), (1, 2, 2), "mark")
    k.eye((2.55, 0.8, -1), rot=(0, -90, 0))
    c0 = k.bone("altA0_crest", g, pivot=(0, 3, 0))
    k.plane(c0, (0, 3, -2.5), (0, 6, 8), ["...m.m.g", "..mmdmmd", ".mmmmmmg", "mmdmmmd.", "mmmmmm..", "mmmm...."], PL)
    c1 = k.bone("altA1_casque", g)
    k.box(c1, (-1, 3, -3), (2, 3, 5), "horn")
    k.box(c1, (-0.5, 6, -2), (1, 1, 3), "tooth")
    c2 = k.bone("altA2_streamers", g)
    for s in (1, -1):
        w0 = k.bone(f"whip0{'r' if s > 0 else 'l'}", c2, pivot=(s * 1.5, 3, 1), rot=(40, 0, -s * 12))
        k.box(w0, (s * 1.5 - 0.5, 3, 0.5), (1, 6, 1), "mark")
        w1 = k.bone(f"whip1{'r' if s > 0 else 'l'}", w0, pivot=(s * 1.5, 9, 1), rot=(30, 0, 0))
        k.box(w1, (s * 1.5 - 1, 9, 0), (2, 3, 2), "glow")
    k.finish(glow=True)


# ================================================================================================ brute
# A tusk brute: upright and as broad as it is tall, one eye in the middle of its face under a single horn, a jaw that
# juts past its nose with two tusks standing out of it, and a row of bone studs over each shoulder.

def kit_brute():
    def belly(c):
        if c.group in ("chest", "hips"):
            return c.n[2] < -0.5 and abs(c.x) < 4.6
        return False

    def tex(c, ch):
        if ch == A and c.group in ("chest", "hips"):
            return 0.5 if int(math.floor(c.y)) % 4 == 0 else 0          # belly plates
        return 0

    def marks(c):
        return c.group in ("chest", "hips") and c.tag == "skin" and c.n[2] > 0.5 and (abs(c.x) < 1.5 or int(math.floor(c.y)) % 5 == 0 and abs(c.x) < 5)

    m = material(belly, marks, tex)
    k = Kit("brute", m)
    g = k.group("hips", (0, 9, 2), upright=True)
    k.box(g, (-5, -3, -3.5), (10, 6, 7))
    k.box(g, (-6, -4.5, -4), (12, 3, 8))
    k.box(g, (-2, -6.5, -4.4), (4, 4, 1), "mark")                       # a hanging flap of hide
    g = k.group("chest", (0, 16, 2), upright=True)
    k.box(g, (-7, -5, -4.5), (14, 9, 9))
    k.box(g, (-8, 1, -4), (16, 4, 8))
    k.box(g, (-4.5, -4.5, -5.3), (9, 7, 1), "belly")
    for s in (1, -1):
        for i in range(3):
            k.box(g, (s * (4.5 + i * 1.5) - 0.5, 5, -1 + i * 0.5), (1, 2 + (i == 1), 1), "horn")
        k.box(g, (s * 7.5 - 1.5, 3.5, -3), (3, 2, 6), "mark")
    k.p.bone("at_arm", parent="chest", pivot=k.pt("upright", (8.5, 2, 0)))
    g = k.group("neck", (0, 21, 1), upright=True)
    k.box(g, (-3.5, -2, -3), (7, 4, 6))
    g = k.group("head", (0, 23, -3))
    k.box(g, (-4.5, -2, -4), (9, 6, 8))
    k.box(g, (-3.5, 4, -3), (7, 1, 6))
    k.box(g, (-4, 1.5, -4.6), (8, 2, 2), mat=lambda c: (c.tone + 1.5, B))  # one brow over one eye
    k.box(g, (-1, -1.5, -4.8), (2, 1, 1), "dark")
    mirror(k, g, (4.5, -1, -1), (1, 3, 3), "belly")
    jaw = k.bone("jaw", g, pivot=(0, -2, 2))

    def lip(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 1)
        return (c.tone + 0.5, B)
    k.box(jaw, (-5, -5, -5.5), (10, 3, 9), mat=lip)
    mirror(k, jaw, (2.8, -3, -5.2), (1, 4, 1), "tooth")
    mirror(k, jaw, (0.8, -2.5, -5.2), (1, 1, 1), "tooth")
    k.eye((0, 0.3, -3.25))
    c0 = k.bone("altA0_horn", g)
    h0 = k.bone("horn_a", c0, pivot=(0, 4, -2), rot=(-22, 0, 0))
    k.box(h0, (-1.5, 4, -3.5), (3, 3, 3), "horn")
    h1 = k.bone("horn_b", h0, pivot=(0, 7, -2), rot=(-18, 0, 0))
    k.box(h1, (-1, 6.5, -3), (2, 3, 2), "horn")
    k.box(h1, (-0.5, 9.5, -2.5), (1, 2, 1), "tooth")
    c1 = k.bone("altA1_bull", g)
    for s in (1, -1):
        b0 = k.bone(f"bull_a{s}", c1, pivot=(s * 4.5, 2.5, 0), rot=(0, 0, -s * 12))
        k.box(b0, (s * 4.5 if s > 0 else -8.5, 1.5, -1), (4, 2, 2), "horn")
        k.box(b0, (s * 7.5 if s > 0 else -8.5, 3.5, -1), (1, 3, 1), "tooth")
    c2 = k.bone("altA2_mohawk", g)
    k.plane(c2, (0, 4.5, -4), (0, 5, 10), ["..d.d.d...", ".dmdmdmd.d", "dmmmmmmmdm", "mmmmmmmmmm", "mmmmmmmmmm"], PL)
    k.finish()


# ================================================================================================ creeper of many legs
# A plate train: a long low body in arched plates, eight legs working in a wave under it, a wide flat head with
# pincers, and two long prongs trailing behind. A light sits on the edge of every plate.

def kit_train():
    def marks(c):
        return c.tag == "skin" and c.n[1] > 0.5 and abs(c.lx) < 1

    def tex(c, ch):
        return 1 if ch == B and c.tag == "skin" and int(math.floor(c.z)) % 5 == 4 and c.n[1] > -0.5 else 0   # the joints between plates

    def lights(c):
        if c.tag == "skin" and abs(c.n[0]) > 0.5 and int(math.floor(c.z)) % 5 == 1 and c.fy == c.fh - 2:
            return ("glow", 0.5, D, 230)
        return None

    m = over(material(lambda c: c.n[1] < -0.5, marks, tex), lights)
    k = Kit("train", m)
    g = k.group("tail3", (0, 3, 28))
    for s in (1, -1):
        b = k.bone(f"whip0{'r' if s > 0 else 'l'}", g, pivot=(s * 1, 0, -1), rot=(0, -s * 16, 0))
        k.box(b, (s * 1 - 0.5, -0.5, -1), (1, 1, 9), "mark")
        k.box(b, (s * 1 - 0.5, -0.5, 8), (1, 1, 2), "glow")
    g = k.group("tail2", (0, 3, 24))
    k.box(g, (-2, -1.5, -2.5), (4, 3, 5))
    g = k.group("tail1", (0, 3, 20))
    k.box(g, (-3, -2, -2.5), (6, 4, 5))
    k.box(g, (-3.5, 0.5, -2), (7, 2, 3))
    for name, at, n in (("hips", (0, 3, 10), 13), ("chest", (0, 3, -3), 13)):
        g = k.group(name, at)
        k.box(g, (-4, -2.5, -n / 2), (8, 5, n))
        k.box(g, (-3, 2.5, -n / 2 + 0.5), (6, 1, n - 1))
        k.box(g, (-3, -3.1, -n / 2 + 1), (6, 1, n - 2), "belly")
        for z in (-5.5, -0.5, 4.5):
            mirror(k, g, (4, 0, z), (1, 2, 3), "mark")                  # the eaves of each plate
    c0 = k.bone("altA0_fins", "chest")
    for i, z in enumerate((-5, 0, 5)):
        b = k.bone(f"spine{i}_0", c0, pivot=(0, 3.5, z), rot=(20, 0, 0))
        k.plane(b, (0, 3.5, z - 1), (0, 4, 4), ["..dg", ".mmd", "mmmm", "mmmm"], PL)
    c1 = k.bone("altA1_studs", "chest")
    for z in (-5, -2.5, 0, 2.5, 5):
        mirror(k, c1, (1.5, 3.5, z), (1, 1, 1), "horn")
    k.bone("altA2_bare", "chest")
    g = k.group("neck", (0, 3, -11))
    k.box(g, (-3, -2, -1.5), (6, 4, 3))
    g = k.group("head", (0, 3, -14))
    k.box(g, (-4.5, -2, -3), (9, 4, 6))
    k.box(g, (-3.5, 2, -2.5), (7, 1, 5), "mark")
    k.box(g, (-3, -1.5, -3.6), (6, 2, 1), "belly")
    for s in (1, -1):
        j = k.bone(f"pinch{s}", g, pivot=(s * 3.5, -1, -3), rot=(0, s * 22, 0))
        k.box(j, (s * 3.5 - 0.5, -1.5, -7), (1, 2, 4), "horn")
        k.box(j, (s * 3.5 - 0.5 - s, -1.5, -7.5), (1, 1, 1), "tooth")
        a0 = k.bone(f"whip0{'r' if s > 0 else 'l'}a", g, pivot=(s * 3, 2.5, -2), rot=(-65, 0, -s * 24))
        k.box(a0, (s * 3 - 0.5, 2.5, -2.5), (1, 7, 1), "mark")
        a1 = k.bone(f"whip1{'r' if s > 0 else 'l'}a", a0, pivot=(s * 3, 9.5, -2), rot=(-25, 0, 0))
        k.box(a1, (s * 3 - 0.5, 9, -2.5), (1, 3, 1), "glow")
    k.eye((2.8, 0.5, -2.25))
    k.finish(glow=True)


def leg_peg():
    """One of many: a short jointed peg in a shell, ending in a point."""
    m = limb_material(lambda c: c.bone == "ik_lower")
    s = leg("leg_peg", m, (2, 4, 2), (1, 5, 1))
    s.box("ik_upper", (-1.5, -2, -1.5), (3, 2, 3))
    s.box("ik_lower", (-1, s.knee - 1, -1), (2, 2, 2))
    s.box("ik_foot", (-0.5, 0, -0.5), (1, 1, 1), "claw")
    leg_done(s, 0.6)


# ================================================================================================ sea bodies
# None of these has a leg: they swim with their whole bodies, and wear a pair of flippers (alien.py) to steer by.

def tendril(k, parent, name, at, lengths, tags, rot=(0, 0, 0), thick=1, down=True):
    """A soft chain that sways: whip<joint><name> bones, each hanging (or trailing back) from the last."""
    x, y, z = at
    b = parent
    for j, (n, tag) in enumerate(zip(lengths, tags)):
        b = k.bone(f"whip{j}{name}", b, pivot=(x, y, z), rot=rot if j == 0 else (10 if down else 0, 0, 0))
        if down:
            k.box(b, (x - thick / 2, y - n, z - thick / 2), (thick, n, thick), tag)
            y -= n
        else:
            k.box(b, (x - thick / 2, y - thick / 2, z), (thick, thick, n), tag)
            z += n
    return b


# ------------------------------------------------------------------------------------------------ lurer
# A lamp maw: a globe that is mostly jaw, needle teeth that do not fit inside it, a lit lure on a stalk over its
# face and lights down its flanks. The deep-sea hunter of every mod that has a deep sea.

def kit_lurer():
    def lights(c):
        if c.tag == "skin" and abs(c.n[0]) > 0.5 and c.group in ("chest", "hips") and int(math.floor(c.z)) % 3 == 0 and c.fy == c.fh // 2:
            return ("glow", 0.5, D, 230)
        return None

    def tex(c, ch):
        return 0.5 if ch == B and c.tag == "skin" and int(math.floor(c.z + c.y)) % 4 == 0 and abs(c.n[1]) < 0.5 else 0

    m = over(material(lambda c: c.tag == "skin" and c.n[1] < -0.5, None, tex), lights)
    k = Kit("lurer", m)
    g = k.group("tail3", (0, 6, 16))
    k.box(g, (-0.5, -1, -2), (1, 2, 3))
    k.plane(g, (0, -4, 0), (0, 8, 6), ["..mmd.", ".mmmmd", "mmdmmg", "mmmmm.", "mmmmm.", "mmdmmg", ".mmmmd", "..mmd."], PL)
    g = k.group("tail2", (0, 6, 13))
    k.box(g, (-1, -1.5, -1.5), (2, 3, 3))
    g = k.group("tail1", (0, 6, 10))
    k.box(g, (-2, -2.5, -1.5), (4, 5, 3))
    g = k.group("hips", (0, 6, 5))
    k.box(g, (-4.5, -5, -4), (9, 10, 8))
    k.box(g, (-3.5, -4, 4), (7, 8, 1))
    k.plane(g, (0, 5, -4), (0, 4, 8), ["..h..h..", ".hm.hm.h", "hmmhmmhm", "mmmmmmmm"], PL)
    g = k.group("chest", (0, 6, -3))
    k.box(g, (-6, -6, -4), (12, 12, 8))
    k.box(g, (-5, 6, -3.5), (10, 1, 7))
    k.box(g, (-5, -7, -3.5), (10, 1, 7), "belly")
    g = k.group("neck", (0, 6, -8))
    k.box(g, (-6, -5.5, -1.5), (12, 11, 3))
    g = k.group("head", (0, 7, -12))
    k.box(g, (-6, -1, -4), (12, 6, 8))
    k.box(g, (-5, 5, -3), (10, 1, 6))
    k.box(g, (-5.5, 1, -4.6), (11, 2, 1), mat=lambda c: (c.tone + 1.5, B))        # a ledge of brow
    for s in (1, -1):
        k.plane(g, (s * 6.1, -3, -4), (0, 2, 7), ["h.h.h.h", "h...h.."], PL)
    k.plane(g, (-6, -3, -4.1), (12, 2, 0), ["h.h.h..h.h.h", "h...h..h...h"], PL)
    jaw = k.bone("jaw", g, pivot=(0, -1, 3))

    def gape(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 2)
        return (c.tone + 0.5, B)
    k.box(jaw, (-6.5, -7, -5), (13, 3, 9), mat=gape)
    for s in (1, -1):
        k.plane(jaw, (s * 6.6, -4, -5), (0, 2, 7), ["..h...h", "h.h.h.h"], PL)
    k.plane(jaw, (-6.5, -4, -5.1), (13, 2, 0), ["h...h.h.h...h", "h.h.h.h.h.h.h"], PL)
    k.eye((4.2, 2.2, -3.25))
    stalk = k.bone("whip0lure", g, pivot=(0, 5.5, -1), rot=(-35, 0, 0))
    k.box(stalk, (-0.5, 5.5, -1.5), (1, 6, 1), "mark")
    tip = k.bone("whip1lure", stalk, pivot=(0, 11.5, -1), rot=(-60, 0, 0))
    k.box(tip, (-0.5, 11, -1.5), (1, 4, 1), "mark")
    k.box(tip, (-1.5, 14.5, -2), (3, 3, 3), "glow")
    c0 = k.bone("altA0_spines", g)
    for i, z in enumerate((0, 2.5)):
        mirror(k, c0, (3, 6, z), (1, 3 - i, 1), "horn")
    c1 = k.bone("altA1_barbels", jaw)
    for s in (1, -1):
        tendril(k, c1, "rb" if s > 0 else "lb", (s * 3, -7, -2), (3, 3), ("mark", "glow"))
    k.bone("altA2_bare", g)
    k.finish(glow=True)


# ------------------------------------------------------------------------------------------------ serpent
# A sail serpent: a long body that swims in curves, a frilled head with a toothed beak of a snout, and a sail of
# spines and skin that runs from its neck to a tail like a paddle.

def kit_serpent():
    def marks(c):
        z = int(math.floor(c.z))
        return c.tag == "skin" and c.group != "head" and c.n[1] > -0.5 and z % 6 < 3 and c.ly > 0.5 - (z % 6) * 0.5

    def tex(c, ch):
        return scale_rows(c, 3) * 0.5 if c.tag == "skin" else 0

    m = material(lambda c: c.tag == "skin" and c.group != "head" and (c.n[1] < -0.5 or c.ly < -1.5), marks, tex)
    k = Kit("serpent", m)
    sail = ["g..d..g..d..", "md.md.md.md.", "mmdmmdmmdmmd", "mmmmmmmmmmmm"]
    g = k.group("tail3", (0, 4, 34))
    k.box(g, (-0.5, -1, -3), (1, 2, 6))
    k.plane(g, (0, -4, -1), (0, 8, 8), ["...mmmd.", ".mmmmmmd", "mmdmmmmg", "mmmmmm..", "mmmmmm..", "mmdmmmmg", ".mmmmmmd", "...mmmd."], PL)
    g = k.group("tail2", (0, 4, 28))
    k.box(g, (-1, -1.5, -3), (2, 3, 6))
    k.plane(g, (0, 1.5, -3), (0, 2, 6), ["d.md.m", "mmmmmm"], PL)
    g = k.group("tail1", (0, 4, 22))
    k.box(g, (-1.5, -2, -3.5), (3, 4, 7))
    k.plane(g, (0, 2, -3.5), (0, 3, 7), ["g..d..g", "md.md.m", "mmmmmmm"], PL)
    g = k.group("hips", (0, 4, 10))
    k.box(g, (-2.5, -3, -8), (5, 6, 16))
    k.plane(g, (0, 3, -8), (0, 4, 16), [r + r[:4] for r in sail], PL)
    g = k.group("chest", (0, 4, -6))
    k.box(g, (-3, -3.5, -8), (6, 7, 16))
    k.plane(g, (0, 3.5, -8), (0, 5, 16), ["....g.....g....."] + [r + r[:4] for r in sail], PL)
    g = k.group("neck", (0, 5, -17))
    k.box(g, (-2.5, -3, -3.5), (5, 6, 7))
    k.plane(g, (0, 3, -3.5), (0, 3, 7), ["g..d..g", "md.md.m", "mmmmmmm"], PL)
    g = k.group("head", (0, 5, -24))
    k.box(g, (-3.5, -2.5, -3), (7, 6, 7))
    k.box(g, (-2.5, -2.5, -9), (5, 4, 6))
    k.box(g, (-1.5, -1.5, -10), (3, 2, 1), "horn")
    mirror(k, g, (1.5, 3.5, -3), (2, 1, 4), mat=lambda c: (c.tone + 1.5, B))
    for s in (1, -1):
        k.plane(g, (s * 2.6, -4, -9), (0, 2, 6), ["hhhhhh", "h.h.h."], PL)
        f = k.bone(f"frill{s}", g, pivot=(s * 3.5, 0, 2), rot=(0, s * 50, 0))
        k.plane(f, (s * 3.5, -4, 2), (0, 9, 7), ["...mmd.", "..mmmmg", ".mmdmmd", "mmmmmmg", "mmdmmmd", "mmmmmmg", ".mmdmmd", "..mmmmg", "...mmd."], PL)
    k.clip("flare", 1.0, {"frill1": [(0, [0, 0, 0]), (0.3, [0, 30, 0]), (1, [0, 0, 0])], "frill-1": [(0, [0, 0, 0]), (0.3, [0, -30, 0]), (1, [0, 0, 0])]})
    jaw = k.bone("jaw", g, pivot=(0, -2.5, 2))

    def lip(c):
        if c.n[1] > 0.5 and c.fx not in (0, c.fw - 1) and 0 < c.fy < c.fh - 1:
            return ramp(GUM, 1)
        return (c.tone, A)
    k.box(jaw, (-2, -4, -8.5), (4, 2, 11), "belly", mat=lip)
    for s in (1, -1):
        k.plane(jaw, (s * 2.1, -3, -8.5), (0, 1, 5), ["h.h.h"], PL)
    k.eye((3.55, 1, -0.5), rot=(0, -90, 0))
    c0 = k.bone("altA0_horns", g)
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", c0, pivot=(s * 2, 3, 1), rot=(-35, 0, s * 12))
        k.box(h0, (s * 2 - 0.5, 3, 0.5), (1, 1, 6), "horn")
    c1 = k.bone("altA1_crest", g)
    k.plane(c1, (0, 3.5, -3), (0, 5, 8), ["....mmdg", "..mmmmd.", ".mmdmmmg", "mmmmmm..", "mmmm...."], PL)
    c2 = k.bone("altA2_whiskers", g)
    for s in (1, -1):
        tendril(k, c2, "rw" if s > 0 else "lw", (s * 2.5, -1, -8), (5, 4), ("mark", "glow"), rot=(0, 0, s * 20))
    k.finish(glow=True)


# ------------------------------------------------------------------------------------------------ drifter
# A veil bell: a dome that drifts upright with its face under the rim, a skirt of lit frills, and long arms and
# threads trailing down below it that sway as it moves.

def kit_drifter():
    def veins(c):
        if c.tag == "skin" and c.group == "head" and c.n[1] < 0.5:
            x = int(math.floor(c.x if abs(c.n[2]) > 0.5 else c.z))
            if x % 4 == 0 and c.fy > 1:
                return ("glow", 1.0, D, 200)
        return None

    def cap(c):
        return c.tag == "skin" and c.group == "head" and c.n[1] > 0.5 and (abs(c.lx) + abs(c.lz)) < 4

    m = over(material(lambda c: c.tag == "skin" and c.group != "head", cap), veins)
    k = Kit("drifter", m)
    g = k.group("hips", (0, 6, 1), upright=True)
    k.box(g, (-1.5, -3, -1.5), (3, 6, 3))
    for i, (x, z) in enumerate(((-1.5, -1.5), (1.5, -1.5), (-1.5, 1.5), (1.5, 1.5))):
        tendril(k, g, f"t{i}", (x, -3, z), (5, 5, 4), ("belly", "belly", "glow"))
    g = k.group("chest", (0, 12, 1), upright=True)
    k.box(g, (-2.5, -3.5, -2.5), (5, 7, 5))
    for i, (x, z, n) in enumerate(((-3, 0, 7), (3, 0, 7), (0, -3, 6), (0, 3, 8))):
        b = k.bone(f"whip0a{i}", g, pivot=(x, -2, z), rot=(0, 0, 0))
        k.box(b, (x - 1, -2 - n, z - 1), (2, n, 2), "belly")
        b2 = k.bone(f"whip1a{i}", b, pivot=(x, -2 - n, z), rot=(12, 0, 0))
        k.plane(b2, (x, -2 - n - 6, z - 1.5), (0, 6, 3), ["mmm", "mdm", "mmm", ".mm", ".md", "..g"], PL)
    g = k.group("neck", (0, 16, 1), upright=True)
    k.box(g, (-4, -1.5, -4), (8, 3, 8), "belly")
    g = k.group("head", (0, 20, 0))
    k.box(g, (-7, -3, -7), (14, 6, 14))
    k.box(g, (-6, 3, -6), (12, 2, 12))
    k.box(g, (-4, 5, -4), (8, 1, 8))
    skirt = ["mmmmmmmmmmmmmm", "mdmmgmmdmmgmmd", "m.md.mm.md.mm.", "..m...m..m..m."]
    k.plane(g, (-7, -7, -7.1), (14, 4, 0), skirt, PL)
    k.plane(g, (-7, -7, 7.1), (14, 4, 0), skirt, PL)
    for s in (1, -1):
        k.plane(g, (s * 7.1, -7, -7), (0, 4, 14), skirt, PL)
    k.eye((3, -0.5, -6.25))
    c0 = k.bone("altA0_crown", g)
    for i, (x, z) in enumerate(((-2, -2), (2, -2), (-2, 2), (2, 2))):
        k.box(c0, (x - 0.5, 6, z - 0.5), (1, 2, 1), "glow")
    c1 = k.bone("altA1_sail", g)
    k.plane(c1, (0, 6, -5), (0, 5, 10), ["...mmdg...", "..mmmmmd..", ".mmdmmmmd.", "mmmmmmdmmg", "mmmmmmmmmm"], PL)
    k.bone("altA2_bare", g)
    k.finish(glow=True)


# ------------------------------------------------------------------------------------------------ glider
# A mantle glider: flat and wide, two wings of skin that beat slowly, horns to either side of a wide mouth and two
# long tail threads. Its back is marked like an eye for whatever looks down on it.

def kit_glider():
    def marks(c):
        if c.tag != "skin" or c.n[1] < 0.5 or c.group not in ("chest", "hips"):
            return False
        d = math.hypot(c.x, (c.z - 1) * 0.8)
        return 2 <= d < 3.5 or d < 1

    m = material(lambda c: c.tag == "skin" and c.n[1] < -0.5, marks)
    k = Kit("glider", m)
    wing = ["....mmmmmm....", "..mmmmmdmmmm..", ".mmmdmmmmmmmm.", "mmmmmmmmdmmmmd", "mmdmmmmmmmmmmg", ".mmmmmdmmmmmd.", "..mmmmmmmmd...", "....mmmdg....."]
    g = k.group("tail3", (0, 3, 22))
    for s in (1, -1):
        tendril(k, g, "r" if s > 0 else "l", (s * 1, 0, -3), (6, 6), ("mark", "glow"), down=False)
    g = k.group("tail2", (0, 3, 17))
    k.box(g, (-1, -1, -2.5), (2, 2, 5))
    g = k.group("tail1", (0, 3, 13))
    k.box(g, (-2, -1.5, -2.5), (4, 3, 5))
    g = k.group("hips", (0, 3, 6))
    k.box(g, (-5, -2, -4.5), (10, 4, 9))
    k.box(g, (-3.5, 2, -4), (7, 1, 7))
    g = k.group("chest", (0, 3, -3))
    k.box(g, (-6, -2.5, -4.5), (12, 5, 9))
    k.box(g, (-4, 2.5, -4), (8, 1, 8))
    k.box(g, (-5, -3.1, -4), (10, 1, 8), "belly")
    for s in (1, -1):
        w = k.bone(f"wing{s}", g, pivot=(s * 6, 0, 0), rot=(0, 0, 0))
        k.plane(w, (6 if s > 0 else -20, 0.5, -5), (14, 0, 8), wing, PL, flip=s < 0)
        k.box(w, (6 if s > 0 else -11, -0.5, -4), (5, 2, 7))
    k.clip("idle", 3.0, {"wing1": [(0, [0, 0, 18]), (1.5, [0, 0, -22]), (3.0, [0, 0, 18])],
                         "wing-1": [(0, [0, 0, -18]), (1.5, [0, 0, 22]), (3.0, [0, 0, -18])]})
    g = k.group("neck", (0, 3, -8.5))
    k.box(g, (-5, -2, -1.5), (10, 4, 3))
    g = k.group("head", (0, 3, -12))
    k.box(g, (-5, -2, -3), (10, 4, 6))
    k.box(g, (-3, 2, -2), (6, 1, 4))
    for s in (1, -1):
        h0 = k.bone(f"horn_a{s}", g, pivot=(s * 4.5, 0, -3), rot=(0, s * 14, 0))
        k.box(h0, (s * 4.5 - 1, -1, -7), (2, 2, 4), "mark")
        k.box(h0, (s * 4.5 - 0.5, -0.5, -9), (1, 1, 2), "glow")
    jaw = k.bone("jaw", g, pivot=(0, -2, 2))
    k.box(jaw, (-4, -3, -3.3), (8, 1, 6), "belly")
    k.plane(g, (-4, -2.5, -3.1), (8, 1, 0), ["h.h.hh.h"], PL)
    k.eye((5.05, 0.5, -1), rot=(0, -90, 0))
    k.finish(glow=True)


# ------------------------------------------------------------------------------------------------ jetter
# A spear jetter: a pointed mantle with two fins at its tip, a great eye on each side of a small head, and a
# crown of arms round a beak, two of them long with lit clubs at their ends.

def kit_jetter():
    def marks(c):
        return c.tag == "skin" and c.group in ("chest", "hips", "tail1") and c.n[1] > -0.5 and hash2(int(math.floor(c.x)) // 2, int(math.floor(c.z)) // 2, 6) < 0.22

    def lights(c):
        if c.tag == "skin" and abs(c.n[0]) > 0.5 and c.group in ("chest", "hips") and int(math.floor(c.z)) % 4 == 1 and c.fy == c.fh - 2:
            return ("glow", 0.5, D, 220)
        return None

    m = over(material(lambda c: c.tag == "skin" and c.n[1] < -0.5, marks), lights)
    k = Kit("jetter", m)
    g = k.group("tail3", (0, 4, 22))
    k.box(g, (-1, -1, -2), (2, 2, 4))
    k.box(g, (-0.5, -0.5, 2), (1, 1, 2))
    for s in (1, -1):
        k.plane(g, (1 if s > 0 else -7, 0, -3), (6, 0, 7), ["mmm...", "mmmmd.", "mmdmmg", "mmmmmd", "mmmmd.", "mmd...", "m....."], PL, flip=s < 0)
    g = k.group("tail2", (0, 4, 18))
    k.box(g, (-2, -2, -2.5), (4, 4, 5))
    g = k.group("tail1", (0, 4, 14))
    k.box(g, (-3, -3, -2.5), (6, 6, 5))
    g = k.group("hips", (0, 4, 7))
    k.box(g, (-4, -4, -5), (8, 8, 10))
    k.box(g, (-3, 4, -4.5), (6, 1, 9))
    g = k.group("chest", (0, 4, -3))
    k.box(g, (-4.5, -4.5, -5), (9, 9, 10))
    k.box(g, (-5, -5, -5.5), (10, 10, 2), "mark")                        # the rim of the mantle
    g = k.group("neck", (0, 4, -9.5))
    k.box(g, (-2.5, -2.5, -1.5), (5, 5, 3), "belly")
    g = k.group("head", (0, 4, -13))
    k.box(g, (-3.5, -3, -2.5), (7, 6, 5))
    mirror(k, g, (3.5, -2, -2), (1, 4, 4), "belly")
    k.box(g, (-1, -1, -3.5), (2, 2, 1), "horn")                          # the beak
    for i, (x, y) in enumerate(((-2.5, 2), (2.5, 2), (-2.5, -2), (2.5, -2), (0, 2.5), (0, -2.5))):
        b = k.bone(f"whip0s{i}", g, pivot=(x, y, -2.5), rot=(0, 0, 0))
        k.box(b, (x - 0.5, y - 0.5, -7.5), (1, 1, 5), "belly")
        b2 = k.bone(f"whip1s{i}", b, pivot=(x, y, -7.5), rot=(0, 0, 0))
        k.box(b2, (x - 0.5, y - 0.5, -11.5), (1, 1, 4), "mark")
    for s in (1, -1):
        b = k.bone(f"whip0c{s}", g, pivot=(s * 3.5, 0, -2.5), rot=(0, s * 10, 0))
        k.box(b, (s * 3.5 - 0.5, -0.5, -10.5), (1, 1, 8), "belly")
        b2 = k.bone(f"whip1c{s}", b, pivot=(s * 3.5, 0, -10.5), rot=(0, -s * 10, 0))
        k.box(b2, (s * 3.5 - 0.5, -0.5, -17.5), (1, 1, 7), "belly")
        k.box(b2, (s * 3.5 - 1, -1, -21.5), (2, 2, 4), "glow")
    k.eye((4.55, 0, -0.5), rot=(0, -90, 0))
    k.finish(glow=True)


KITS = [kit_walker, kit_ape, kit_monkey, kit_centaur, kit_harvester, kit_rearer, kit_hauler, kit_prowler, kit_raptor, kit_crawler, kit_browser,
        kit_hopper, kit_strutter, kit_brute, kit_train,
        kit_lurer, kit_serpent, kit_drifter, kit_glider, kit_jetter]
LIMBS = [leg_walker, arm_walker, eyes_lantern, arm_ape, leg_ape, arm_monkey, leg_monkey, eyes_orb, leg_centaur, leg_stilt, leg_pillar, leg_prowler,
         leg_raptor, arm_raptor, leg_crawler, leg_browser, leg_hopper, leg_peg]

if __name__ == "__main__":
    for fn in KITS + LIMBS:
        fn()
