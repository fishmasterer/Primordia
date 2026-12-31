"""The hides and shells, drawn in the finer art. Each has a shape of its own and is mostly the creature's own colours: the older ones were one pale
saddle under many names.

A hide is drawn in rows, bones row0, row1 ... from the head back, each with its pivot on the back where it lies. CreatureLook.drape sets every row on
the back at its own place, as wide as the body is there, so a hide follows the body it is on and bends with it. Draw it for a back whose top is y = 0
and whose flanks are at x = 9 and -9, rows from z = -10 to 10. Measures are the sheet's own pixels, one and a half to a model pixel; -Z is the front.
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from fine import B, A, D, Sculpt, limb, ramp, hash2, grain, finish, fl, fur, locks, FRILL, FR, BONE, DARK  # noqa: E402

HEAT = ((0xEC, 0xDC, 0xB4), (0xDC, 0xB4, 0x80), (0xCC, 0x92, 0x62), (0xA4, 0x60, 0x48), (0x6E, 0x3A, 0x34))
SOUL = ((0xB8, 0xDC, 0xDC), (0x74, 0xB4, 0xB8), (0x40, 0x84, 0x90), (0x2A, 0x56, 0x66), (0x1C, 0x36, 0x46))
CRYSTAL = ((0xF4, 0xFF, 0xFF), (0xC2, 0xF0, 0xF6), (0x86, 0xCC, 0xE0), (0x4E, 0x94, 0xB8), (0x30, 0x60, 0x84))


def tier(name, t): return name if t == 1 else f"{name}_{t}"


def row(s, i, z): return s.bone(f"row{i}", "socket", pivot=(0, 0, z))


def blob(s, bone, at, size, tag="skin", mat=None, rot=None, pivot=None):
    """A rounded lump about the middle `at`: three boxes, each long in one way and cut back in the others, so no corner of a cube is left."""
    x, y, z = at; w, h, d = size
    for i, (kw, kh, kd) in enumerate(((1, 0.62, 0.7), (0.7, 1, 0.66), (0.66, 0.66, 1), (0.86, 0.82, 0.84))):
        a, b, c = max(1, round(w * kw)), max(1, round(h * kh)), max(1, round(d * kd))
        s.box(bone, (x - a / 2 + 0.013 * i, y - b / 2 + 0.017 * i, z - c / 2 + 0.011 * i), (a, b, c), tag, rot=rot, pivot=pivot or at, mat=mat)


def arch(s, b, z, d, mat=None, t=2, top=10, drop=5, flare=8, lift=0.0, slope=36, tag="skin", at=None):
    """A band over the back: a flat top, a sloped shoulder on each side and a flap down each flank whose foot stands off the body."""
    s.box(b, (-top / 2, -1 + lift, z - d / 2), (top, 1 + t, d), tag, mat=mat)
    for x in (1, -1):
        s.box(b, (x * (top / 2 + 1.6) - 3, -2 + lift, z - d / 2 + 0.03), (6, 1 + t, d), tag, mat=mat, rot=(0, 0, -x * slope), pivot=(x * (top / 2 + 1), 0, z))
        if drop: s.box(b, (x * 9.2 - (1 + t) / 2, -3 - drop + lift, z - d / 2 + 0.05), (1 + t, drop + 1, d), tag, mat=mat, rot=(0, 0, x * flare), pivot=(x * 9, -2, z))


def spike(s, b, at, segs, mats, rot=(0, 0, 0)):
    """A tapering run of boxes up from `at`: (length, width, tilt back, tilt out)."""
    for i, (l, w, rx, rz) in enumerate(segs):
        b = s.bone(f"{b}s{fl(at[0] * 10)}_{fl(at[2] * 10)}_{i}", b, pivot=at, rot=(rx, 0, rz)); s.box(b, (at[0] - w / 2, at[1] - 0.4, at[2] - w / 2), (w, l + 1, w), mat=mats(i, len(segs))); at = (at[0], at[1] + l, at[2])


def hill(s, f, coat, y=0):
    """A round rise of flesh, 14 across and 6 high. Its four sides lean in low down and more above, so it has no steps."""
    for z in (1, -1):
        s.box(f, (-5, y - 2, z * 7 - 1.5), (10, 6, 3), mat=coat, rot=(z * -28, 0, 0), pivot=(0, y, z * 7)); s.box(f, (-4, y + 2, z * 4.8 - 1.5), (8, 5, 3), mat=coat, rot=(z * -56, 0, 0), pivot=(0, y + 3, z * 5.4))
    for x in (1, -1):
        s.box(f, (x * 6.6 - 1.5, y - 2, -5), (3, 6, 10), mat=coat, rot=(0, 0, x * 26), pivot=(x * 6.6, y, 0)); s.box(f, (x * 4.6 - 1.5, y + 2, -4), (3, 5, 8), mat=coat, rot=(0, 0, x * 56), pivot=(x * 5, y + 3, 0))
        for z in (1, -1): s.box(f, (x * 5.4 - 2, y - 2, z * 5.6 - 2), (4, 6, 4), mat=coat, rot=(z * -26, 0, x * 24), pivot=(x * 5.6, y, z * 5.8))
    s.box(f, (-5, y, -5), (10, 5, 10), mat=coat); s.box(f, (-3, y + 3, -3.4), (6, 3, 7), mat=coat)


def rimmed(ch=B, rim=A, tone=0.0, edge=1, knob=0):
    """A plate in one colour with a lit rim of another at its hind and lower edge, and rows of low scutes on it."""
    def m(c):
        up = abs(c.n[1]) > 0.5; t = c.tone + tone
        if c.n[1] < -0.5: return (3.2, ch)
        hind = c.fy if up else (c.fw - 1 - c.fx if c.n[0] < -0.5 else c.fx) if abs(c.n[0]) > 0.5 else 9
        if c.n[2] > 0.5 or hind < edge or not up and abs(c.n[0]) > 0.5 and c.fy >= c.fh - edge: return (1.2, rim)
        if hind < edge + 1: return (t + 1, ch)
        u = fl(c.x if up else c.y) % 4
        if u == 0: return (t + 0.9, ch)
        return (t - (0.5 if u == 2 else 0), ch)
    return m


def horny(i, n): return lambda c: ramp(BONE, c.tone + (1.6 if i == 0 else 0.4 if i < n - 1 else -0.8))


def body_plates(t=1):
    """An armoured dinosaur's back: five bands of plate that lap over one another like a roof, a pale rim to each and a pair of low bone studs.
    II grows a spike out from the edge of the middle bands; III longer spikes, on the last band too, and a keel of blades down the middle."""
    s = Sculpt(tier("body_plates", t), limb("scales", 201, 0))
    for i, z in enumerate((-10, -5, 0, 5, 10)):
        b = row(s, i, z); k = 0.9 - 0.12 * abs(i - 1.5); arch(s, b, z, 7, rimmed(tone=0.3), top=10, drop=(0, 6, 6, 5, 3)[i], lift=0.3 * (4 - i) * 0.3)
        for x in (1, -1):
            s.box(b, (x * 2.6 - 1.5, 0.6, z - 1), (3, 2, 4), mat=lambda c: ramp(BONE, c.tone + 0.8), rot=(12, 0, 0), pivot=(0, 1, z)); s.box(b, (x * 2.6 - 0.5, 2, z + 0.6), (1, 2, 2), mat=lambda c: ramp(BONE, c.tone - 0.3), rot=(12, 0, 0), pivot=(0, 1, z))
            s.box(b, (x * 8 - 1, 0, z), (2, 2, 3), mat=lambda c: ramp(BONE, c.tone + 1), rot=(0, 0, -x * 40), pivot=(x * 7.4, 0, z))
            if t > 1 and 0 < i < 3 + t // 2 + t // 3: spike(s, b, (x * 9, -1.4, z), ((3, 3, 14, -x * 74), (2 + t // 3, 2, 10, x * 6), (2, 1, 8, x * 8)), horny)
        if t > 2: spike(s, b, (0, 1.6, z), ((2, 3, 28, 0), (2, 2, 14, 0), (1 + (0 < i < 4), 1, 8, 0)), horny)
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.25, [6 - 2 * i, 0, 0]), (0.6, [6 - 2 * i, 0, 0]), (1, [0, 0, 0])] for i in range(5)})
    finish(s.p, "BODY", 0.3, "back", 0.5, 0, False, min_w=64); grain(tier("body_plates", t))


def slag_plates(t=1):
    """Lava that set on the hide and broke as the beast grew: uneven dark slabs that tilt against each other, over seams that still glow.
    II pushes slabs up on end along the back; III more and taller ones, and the seams run up through them."""
    s = Sculpt(tier("slag_plates", t), limb("smooth", 202, 0))

    def ember(c):
        h = hash2(fl(c.x / 2), fl(c.y / 2), fl(c.z / 2), 5); return ("lit", HEAT[2 if h < 0.5 else 3 if h < 0.85 else 1], 60)

    def slab(c):
        if c.n[1] < -0.5: return ramp(DARK, 4)
        n = hash2(fl(c.x / 2), fl(c.z / 2 + c.y / 2), 9); edge = min(c.fx, c.fy, c.fw - 1 - c.fx, c.fh - 1 - c.fy)
        if edge == 0 and n > 0.55 or n > 0.9: return ramp(DARK, 2 + n * 2)
        return (4 if n < 0.6 else 3.5, B)
    for i, z in enumerate((-8.5, -1.5, 6)):
        b = row(s, i, z); arch(s, b, z, 7, ember, t=0, top=10, drop=5, flare=5)
        for j, (x, y, dz, w, h, d, rx, ry, rz) in enumerate(((-3.4, 1, -0.6, 6, 3, 6, 5, 9, 7), (3, 1.4, 0.8, 6, 3, 7, -6, -7, -9), (7.6, -1.6, -1, 6, 3, 6, 4, 6, -44), (-7.8, -1.4, 0.8, 6, 3, 7, -4, -5, 40), (9.6, -5.6, 0.4, 3, 6, 6, 0, 5, 9), (-9.6, -5.4, -0.6, 3, 6, 5, 0, -6, -9))):
            if i % 2: x, ry, rz = -x, -ry, -rz
            s.box(b, (x - w / 2, y - h / 2, z + dz - d / 2), (w, h, d), mat=slab, rot=(rx, ry, rz), pivot=(x, y, z + dz))
        for j, (x, dz, w, h, d, rx, rz) in enumerate(((-2.6, 1, 4, 6, 3, 24, 10), (3.2, -1.4, 3, 5, 4, 14, -16), (0.4, 2.6, 3, 8, 3, 30, 3), (-6.6, -1, 3, 5, 4, 12, 40), (6.8, 1, 3, 5, 4, 16, -40))[:(0, 2, 5)[t - 1]]):
            if i % 2: x, rz = -x, -rz
            s.box(b, (x - w / 2, 0, z + dz - d / 2), (w, h, d), mat=lambda c: ember(c) if t > 2 and abs(c.n[1]) < 0.5 and c.fx == 1 and c.fy > 1 else slab(c), rot=(rx, 0, rz), pivot=(x, 0, z + dz))
        if i < 2: s.box(b, (-1.5, 1.6, z - 1), (4, 4, 4), mat=slab, rot=(24, 20, 14 - 30 * i), pivot=(0, 2, z))
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.3, [5, 0, 0]), (0.6, [5, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(s.p, "BODY", 0.3, "nether", 0.5, 0, False, min_w=64, glow=True); grain(tier("slag_plates", t))


def lithic_shell():
    """A back of living rock: rounded boulders grown together under a skin of the hide's own colour, split where a geode of crystals stands out."""
    s = Sculpt("lithic_shell", limb("smooth", 203, 0))

    def rock(c):
        if c.n[1] < -0.5: return (3.6, B)
        n = hash2(fl(c.x / 2), fl(c.y / 2), fl(c.z / 2), 2); v = math.sin(c.x * 0.7 + c.z * 0.35 + math.sin(c.z * 0.5) * 1.4 + c.y * 0.5)
        if abs(v) < 0.13: return ramp(DARK, 3.4)
        if hash2(fl(c.x / 3), fl(c.y / 3), fl(c.z / 3), 6) < 0.16 and n < 0.7: return (c.tone, A)
        return (3.6 if n < 0.5 else 3, B)
    gem = lambda i, n: lambda c: ("lit", CRYSTAL[max(0, min(4, fl(c.down * 3) + (c.fx % 2) + (i == 0)))], 40)
    for i, (z, k) in enumerate(((-8, 0.9), (0, 1.1), (8, 0.85))):
        b = row(s, i, z)
        blob(s, b, (-2.6 + i, 0.6, z), (9 * k, 6 * k, 9), mat=rock, rot=(0, 14 - 14 * i, 5)); blob(s, b, (3.6, 0, z + 1), (8 * k, 6 * k, 8), mat=rock, rot=(6, -16, -8))
        for x in (1, -1): blob(s, b, (x * 8.2, -3.2, z + x), (6, 8 * k, 8), mat=rock, rot=(0, x * 8, x * 10)); blob(s, b, (x * 9, -7, z - x), (4, 4, 5), mat=rock)
    b = "row1"
    s.box(b, (-3, 2.6, -2.6), (5, 2, 5), mat=lambda c: ("fix", CRYSTAL[4]), rot=(0, 20, 0), pivot=(0, 3, 0))
    for at, segs in (((-1, 3, 0), ((4, 3, -8, 12), (2, 2, 4, 0), (2, 1, 0, 0))), ((1.4, 3, -1.6), ((3, 2, -24, -22), (3, 1, 0, 0))), ((-2.6, 3, 1.6), ((3, 2, 22, 30), (2, 1, 0, 0))), ((0.6, 3, 2.2), ((2, 2, 34, -10), (2, 1, 0, 0)))): spike(s, b, at, segs, gem)
    spike(s, "row0", (6.4, 0.6, -7), ((3, 2, -14, -44), (2, 1, 0, 0)), gem); spike(s, "row2", (-6, 0.4, 7), ((3, 2, 16, 44), (2, 1, 0, 0)), gem)
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.3, [4, 0, 0]), (0.6, [4, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(s.p, "BODY", 0.3, "outer", 0.5, 0, False, min_w=64, glow=True); grain("lithic_shell")


def mammoth_pelt():
    """A mammoth's coat: a woolly hump over the shoulders and long hair in heavy hanks that hangs from the flanks to the knees, row over row, dark at
    the root and pale at the ends."""
    s = Sculpt("mammoth_pelt", limb("fur", 204, 0))

    def wool(c):
        if c.n[1] < -0.5: return (3.6, B)
        return (c.tone + 0.5 + fur(c, 7) * 1.3, B)

    def hank(L):
        def m(c):
            if c.n[1] < -0.5: return (1.4, A)
            d = c.down; col = fl(c.z if abs(c.n[0]) > 0.5 else c.x)
            t = c.tone + 1.1 - 1.3 * d + (0.8 if col % 3 == 0 else -0.4 if col % 3 == 1 else 0)
            return (max(0.6, t), A if d > 0.78 + 0.16 * hash2(col, 3) else B)
        return m
    for i, (z, h, L) in enumerate(((-10, 4, 9), (-5, 6, 12), (0, 4, 13), (5, 3, 12), (10, 2, 9))):
        b = row(s, i, z); blob(s, b, (0, h * 0.2, z), (13, h + 5, 8), mat=wool)
        for x in (1, -1):
            s.box(b, (x * 7.4 - 3, -3, z - 3.5), (6, 4, 7), mat=wool, rot=(0, 0, -x * 38), pivot=(x * 7, -1, z))
            for j, (dz, l, w, out) in enumerate(((-2.2, L, 3, 10), (0.6, L + 2, 4, 6), (2.6, L - 2, 3, 13))):
                q = s.bone(f"hair{i}{'lr'[x > 0]}{j}", b, pivot=(x * 9, -2, z + dz), rot=(5 * (j - 1), 0, x * out)); s.box(q, (x * 9.2 - 1, -2 - l, z + dz - w / 2), (2, l + 1, w), mat=hank(l))
                s.box(q, (x * 9.2 - 0.5, -4 - l, z + dz - w / 2 + 1), (1, 3, w - 2 or 1), mat=lambda c: (c.tone - 0.8, A))
        for x in (1, -1): s.plane(b, (x * 3, h * 0.55, z - 3), (0, 4, 7), locks(7, 4, 31 + i, "s")[::-1], FRILL, rot=(0, 0, -x * 22), pivot=(x * 3, h * 0.5, z))
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.2, [0, 0, 3]), (0.35, [0, 0, -3]), (0.5, [0, 0, 2]), (0.7, [0, 0, 0]), (1, [0, 0, 0])] for i in range(5)})
    finish(s.p, "BODY", 0.3, "outer", 0.5, 0, False, min_w=64); grain("mammoth_pelt")


def torso_shell():
    """A tortoise's high dome: a steep round shell of tall scutes, each a little hill with rings of growth, over a rim of plates that turn out."""
    s = Sculpt("torso_shell", limb("scales", 205, 0)); b = row(s, 0, 0)

    def scute(c):
        up = c.n[1] > 0.5
        if c.n[1] < -0.5: return (3.4, B)
        e = min(c.fx, c.fy, c.fw - 1 - c.fx, c.fh - 1 - c.fy) if up else min(c.fx, c.fw - 1 - c.fx, c.fy + 1)
        if not up and c.fy >= c.fh - 1: return (3.6, B)
        return (1.1, A) if e == 0 else (2.4, B) if e == 1 else (1.2, B) if e == 2 else (0.9, D)
    s.box(b, (-8, -3, -12), (16, 5, 24)); s.box(b, (-9, -3.04, -9), (18, 5, 18))
    for z, w, h in ((-9.4, 6, 4.6), (-4.4, 7, 7.6), (1, 7, 8.4), (6.2, 7, 6.8), (10.2, 6, 3.8)):                               # along the ridge
        tilt = -z * 3.4; d = 6; s.box(b, (-w / 2, h - 3, z - d / 2), (w, 3, d), mat=scute, rot=(-tilt * 0.9, 0, 0), pivot=(0, h, z)); s.box(b, (-w / 2 + 1.5, h - 0.8, z - d / 2 + 1.5), (w - 3, 2, d - 3), mat=scute, rot=(-tilt * 0.9, 0, 0), pivot=(0, h, z))
        s.box(b, (-w / 2 - 1, -1, z - d / 2 + 0.4), (w + 2, max(1, round(h - 0.6)), d - 1), mat=lambda c: (c.tone + 1.4, B))
    for x in (1, -1):
        for z, h, k in ((-7, 3.8, 0), (-1.4, 5.2, 0), (4.6, 4.8, 0), (9, 2.8, 1)):                                         # down the sides
            d = 6 - k; s.box(b, (x * 6 - 3.5, h - 2.5, z - d / 2), (7, 3, d), mat=scute, rot=(z * -2, 0, -x * 46), pivot=(x * 6, h - 1, z)); s.box(b, (x * 6 - 2, h - 0.3, z - d / 2 + 1.5), (4, 1, d - 3), mat=scute, rot=(z * -2, 0, -x * 46), pivot=(x * 6, h - 1, z))
        for i in range(5): z = -10 + i * 5; s.box(b, (x * 10 - 2.5, -2.4, z - 2.4), (5, 2, 5), mat=lambda c: (c.tone + 0.2, A) if c.z % 5 > 0.9 else (2.8, A), rot=(0, x * (z * 1.6), -x * 20), pivot=(x * 9, -2, z))
    for z in (1, -1):
        for x in (-4, 0, 4): s.box(b, (x - 2, -2.2, z * 12.4 - 2), (4, 2, 4), mat=lambda c: (c.tone + 0.2, A), rot=(z * 16, 0, 0), pivot=(x, -1, z * 12))
    finish(s.p, "BODY", 0.4, "back", 0.48, 0, False, min_w=128); grain("torso_shell")


def torso_hump():
    """A camel's hump: one soft hill of fat under the hide that begins and ends in the back, leans a little, and wears a tuft of longer hair."""
    s = Sculpt("torso_hump", limb("fur", 206, 0)); b = row(s, 0, 0)

    def coat(c): return (3.4, B) if c.n[1] < -0.5 else (c.tone + 0.9 - 0.1 * max(0, c.y) + fur(c, 5) * 0.8, B)
    s.box(b, (-7, -3, -9), (14, 4, 18), mat=coat); s.box(b, (-8, -3.02, -6), (16, 4, 12), mat=coat); s.box(b, (-5, -2, -11), (10, 3, 22), mat=coat)
    f = s.bone("sway", b, pivot=(0, 0, 0), rot=(6, 0, 0))
    hill(s, f, coat)
    for x, z in ((-1.6, -1), (0.4, 0.6), (1.6, -1.6), (-0.4, 2.4)): s.box(f, (x - 1, 5.4, z - 1.5), (2, 1, 4), mat=lambda c: (c.tone + 0.4, A), rot=(26, x * 9, 0), pivot=(x, 5.4, z - 1.5))      # its longer hair, laid back
    finish(s.p, "BODY", 0.3, "forms", 0.64, 0, False, min_w=64); grain("torso_hump")


def torso_belly():
    """A pot belly: the soft underside hangs round and full, in the belly's own colour, with folds where it meets the flank and a navel."""
    s = Sculpt("torso_belly", limb("smooth", 207, 0)); b = row(s, 0, 0)

    def skin(c): return (2.2 + (0.6 if fl(c.y) == 1 and abs(c.n[1]) < 0.5 else 0), A)
    s.box(b, (-6, -3, -9), (12, 4, 18), mat=skin); f = s.bone("sway", b, pivot=(0, 0, 0)); s.box(f, (-6.5, -1, -8), (13, 4, 16), mat=skin)
    top = s.bone("paunch", f, pivot=(0, 2, 0), rot=(4, 0, 0)); s.box(top, (-0.5, 8, 1), (1, 1, 1), mat=lambda c: ramp(DARK, 2)); hill(s, top, skin, 2)
    finish(s.p, "BODY", 0.2, "forms", 0.45, 180, False, min_w=64); grain("torso_belly")


def scoria_crust():
    """Pumice: a thick froth of dark stone full of holes, a few of them still hot, with stubby chimneys along the back that smoke."""
    s = Sculpt("scoria_crust", limb("smooth", 208, 0))

    def pumice(c):
        if c.n[1] < -0.5: return (4, B)
        a, b = (c.x, c.z) if c.n[1] > 0.5 else (c.z if abs(c.n[0]) > 0.5 else c.x, c.y)
        i, j = fl(a / 3), fl(b / 3); u, v = fl(a) % 3, fl(b) % 3; h = hash2(i, j, fl(c.n[0] * 2 + c.n[1]), 8)
        if u < 2 and v < 2 and h < 0.36: return ("lit", HEAT[2 if u + v < 1 else 3], 50) if h < 0.07 else ramp(DARK, 4 if u + v < 2 else 3)
        return (3.2 if h < 0.8 else 2.4, B)
    for i, (z, k) in enumerate(((-9, 0.9), (-3, 1.05), (3, 1.0), (9, 0.85))):
        b = row(s, i, z); sh = 1 if i % 2 else -1
        blob(s, b, (sh * 1.4, 0, z), (13 * k, 6, 8), mat=pumice, rot=(0, sh * 8, 0))
        for x in (1, -1): blob(s, b, (x * 7.6, -2.4, z + sh * x * 0.8), (6, 7, 7), mat=pumice, rot=(0, 0, -x * 16)); blob(s, b, (x * 9, -6.6 + 0.8 * (x == sh), z - sh * x), (4, 5, 6), mat=pumice)
        if i in (0, 1, 2):
            x = sh * 2.6; h = (4, 6, 5)[i]; q = s.bone(f"vent{i}", b, pivot=(x, 1, z), rot=(14, 0, -sh * 12))
            s.box(q, (x - 2.5, 0.4, z - 2.5), (5, h - 1, 5), mat=pumice); s.box(q, (x - 2, 1, z - 2), (4, h + 1, 4), mat=lambda c: ("lit", HEAT[1 if 0 < c.fx < 3 and 0 < c.fy < 3 else 4], 70) if c.n[1] > 0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else pumice(c))
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.3, [4, 0, 0]), (0.6, [4, 0, 0]), (1, [0, 0, 0])] for i in range(4)})
    finish(s.p, "BODY", 0.3, "outer", 0.5, 0, False, min_w=64, glow=True); grain("scoria_crust")


def abyssal_hide():
    """Skin of the deep: smooth and dark as a whale's back, with a low keel, a line of living lights down each side and a soft frill along the flank
    that ripples."""
    s = Sculpt("abyssal_hide", limb("smooth", 209, 0))

    def skin(c):
        if c.n[1] < -0.5: return (3.6, B)
        return (min(4, c.tone + 2 - (0.9 if c.n[1] > 0.5 and hash2(fl(c.x / 3), fl(c.z / 4), 2) < 0.16 else 0)), B)
    lamp = lambda c: ("lit", SOUL[0 if c.n[1] > 0.5 else 1], 110)
    for i, z in enumerate((-9, -4.5, 0, 4.5, 9)):
        b = row(s, i, z); arch(s, b, z, 5, skin, t=1, top=10, drop=5, flare=4); s.box(b, (-1.5, 0.6, z - 2.5), (3, 2, 5), mat=skin); s.box(b, (-0.5, 2, z - 1.5), (1, 1 + (i in (1, 2, 3)), 4), "mark")
        for x in (1, -1):
            s.box(b, (x * 7.4 - 1.5, -0.7, z - 1.5), (3, 1, 3), mat=lambda c: (4, B), rot=(0, 0, -x * 36), pivot=(x * 7.4, 0, z)); s.box(b, (x * 7.4 - 0.5, -0.5, z - 0.5), (1, 1, 1), mat=lamp, rot=(0, 0, -x * 36), pivot=(x * 7.4, 0, z)); s.box(b, (x * 10 - 0.5, -4.6, z + 1), (1, 1, 1), mat=lamp)
            q = s.bone(f"frill{i}{'lr'[x > 0]}", b, pivot=(x * 9.6, -6.6, z), rot=(0, 0, x * (28 + 9 * (i % 2))))
            s.box(q, (x * 9.6 - 0.5, -12, z - 2.5), (1, 6, 5), mat=lambda c: (1.2, D) if c.down > 0.8 else (c.tone + 0.9 - 0.8 * c.down, A) if c.down > 0.3 or fl(c.z) % 2 else (c.tone + 0.8, B))
    s.clip("idle", 3.0, {f"frill{i}{q}": [(k * 0.375, [0, 0, round((9 if q == "r" else -9) * math.sin(2 * math.pi * k / 8 - i * 1.1), 2)]) for k in range(9)] for i in range(5) for q in "lr"}, loop=True)
    finish(s.p, "BODY", 0.3, "outer", 0.5, 0, False, min_w=64, glow=True); grain("abyssal_hide")


def mycel_mantle():
    """A back gone to forest floor: a cushion of moss over the hide, brackets of fungus in steps down the flanks and a few capped mushrooms on top."""
    s = Sculpt("mycel_mantle", limb("smooth", 210, 0))

    def moss(c):
        h = hash2(fl(c.x), fl(c.y), fl(c.z), 3)
        if c.n[1] < -0.5: return (3.6, B)
        return (c.tone + 0.8 + (0.9 if h < 0.25 else -0.9 if h > 0.8 else 0), D if hash2(fl(c.x / 4), fl(c.z / 4), 5) > 0.86 and h > 0.5 else B)

    def bracket(c):
        if c.n[1] < -0.5: return (1.6 + (fl(c.z) % 2), A)
        if c.n[1] > 0.5:
            e = min(c.fx, c.fw - 1 - c.fx); return (0.6, A) if e < 1 else (1.6 if e < 2 else 2.4, D)
        return (0.8, A) if c.down > 0.5 else (1.6, D)
    for i, z in enumerate((-8, 0, 8)):
        b = row(s, i, z); blob(s, b, (0, -0.2, z), (15, 5, 10), mat=moss)
        for x in (1, -1):
            s.box(b, (x * 7.6 - 3, -2.4, z - 4.5), (6, 3, 9), mat=moss, rot=(0, 0, -x * 40), pivot=(x * 7.4, -1, z)); s.box(b, (x * 8.8 - 1, -8, z - 4), (2, 6, 8), mat=moss)
            for j, (y, dz, w, d) in enumerate(((-2.4, -1.6, 5, 6), (-5, 1.6, 5, 7), (-7.6, -0.6, 4, 5))):
                k = 1 if (i + j) % 2 else 0; s.box(b, (x * (9.6 + w / 2 - 1) - w / 2, y, z + dz - d / 2), (w, 2, d), mat=bracket, rot=(0, 0, x * 10), pivot=(x * 9, y, z)); s.box(b, (x * (9.4 + w / 2 - 1.6) - w / 2 + 0.5, y - 0.8, z + dz - d / 2 + 1), (w - 1, 1, d - 2), mat=lambda c: (2, A))
    for r, x, z, h, w, rz in ((0, 2, -8, 4, 5, -10), (0, -2.4, -5.6, 2, 3, 14), (1, -2, 0, 6, 7, 8), (1, 3, 2, 3, 4, -16), (2, 1, 8.6, 4, 5, -6)):
        q = s.bone(f"cap{r}{fl(x) + 5}", f"row{r}", pivot=(x, 1, z), rot=(6, 0, rz)); s.box(q, (x - 1, 1, z - 1), (2, h, 2), mat=lambda c: (c.tone - 0.4, A))
        cap = lambda c: (1.8, A) if c.n[1] < -0.5 else (0.4, A) if hash2(fl(c.x / 2 + 9), fl(c.z / 2), fl(c.y / 2), 6) < 0.2 else (c.tone - 0.2, D)
        s.box(q, (x - w / 2, h, z - w / 2 + 0.5), (w, 2, w - 1), mat=cap); s.box(q, (x - w / 2 + 0.5, h + 0.02, z - w / 2), (w - 1, 2, w), mat=cap); s.box(q, (x - w / 2 + 1, h + 1.6, z - w / 2 + 1), (w - 2, 1, w - 2), mat=cap)
    s.clip("idle", 3.4, {f"cap{r}{fl(x) + 5}": [(0, [0, 0, 0]), (0.85, [2.5, 0, 2.5]), (1.7, [0, 0, 0]), (2.55, [-2.5, 0, -2.5]), (3.4, [0, 0, 0])] for r, x in ((0, 2), (0, -2.4), (1, -2), (1, 3), (2, 1))}, loop=True)
    finish(s.p, "BODY", 0.3, "outer", 0.5, 0, False, min_w=64); grain("mycel_mantle")


def slime_skin():
    """A coat of slime: wet and shining over the back, thick at the lower edge, where it gathers in drops that stretch and shrink."""
    s = Sculpt("slime_skin", limb("smooth", 211, 0))

    def wet(c):
        if c.n[1] < -0.5: return (2.4, B)
        a = c.x if abs(c.n[0]) < 0.5 else c.y; k = math.sin(a * 0.9 + math.sin(c.z * 0.5) * 1.6)
        if k > 0.97 and hash2(fl(c.z / 2), fl(a / 2), 4) < 0.3: return ("fix", (0xF2, 0xFF, 0xF4))
        return (3 if k < -0.5 else 0.6, B) if c.tag != "drip" else (1, A)
    for i, z in enumerate((-9, -3, 3, 9)):
        b = row(s, i, z); arch(s, b, z, 6, wet, t=1, top=10, drop=4, flare=3)
        for x in (1, -1):
            blob(s, b, (x * 9.6, -6, z), (3, 3, 6), mat=wet)
            for j, dz in enumerate((-1.6, 1.8)):
                l = 2 + fl(hash2(i, j, x + 2) * 5); q = s.bone(f"drop{i}{'lr'[x > 0]}{j}", b, pivot=(x * 9.8, -6, z + dz)); s.box(q, (x * 9.8 - 1, -6 - l, z + dz - 1), (2, l, 2), mat=wet); s.box(q, (x * 9.8 - 1.5, -7.6 - l, z + dz - 1.5), (3, 2, 3), mat=lambda c: ("fix", (0xF2, 0xFF, 0xF4)) if c.fx == 1 and c.fy == 0 and abs(c.n[0]) > 0.5 else (1, B))
        if i in (0, 2): blob(s, b, (2.6 - 2.6 * i, 1.6, z), (4, 3, 4), mat=lambda c: ("fix", (0xF2, 0xFF, 0xF4)) if c.n[1] > 0.5 and c.fx == 1 and c.fy == 1 else (0.6, B)); blob(s, b, (-2 + i, 1.4, z + 2.4), (3, 2, 3), mat=lambda c: ("fix", (0xF2, 0xFF, 0xF4)) if c.n[1] > 0.5 and c.fx == 1 and c.fy == 1 else (0.6, B))
    finish(s.p, "BODY", 0.2, "outer", 0.5, 0, False, min_w=64); grain("slime_skin")


def cinder_hide(t=1):
    """Charred scales: thick dark scutes in staggered rows, each lifted at its hind edge, with embers showing in the gaps under them.
    II lifts them more over a crest of standing scales; III makes the crest taller, with a lower one on each side, all burning at the edge."""
    s = Sculpt(tier("cinder_hide", t), limb("scales", 212, 0))

    def ember(c): return ("lit", HEAT[1 if hash2(fl(c.x), fl(c.z), 4) < 0.2 else 2 if hash2(fl(c.x), fl(c.y), fl(c.z)) < 0.6 else 3], 60)

    def char(c):
        if c.n[1] < -0.5: return ("lit", HEAT[3], 40)
        return (min(4, c.tone + 1.6 - (1.4 if c.n[1] > 0.5 and c.fy == 0 else 0)), B) if c.n[2] < 0.5 else (1.6, B)
    for i, z in enumerate((-9.6, -4.8, 0, 4.8, 9.6)):
        b = row(s, i, z); arch(s, b, z, 5, ember, t=0, top=10, drop=4, flare=2)
        cols = (-9, -6, -2, 2, 6, 9) if i % 2 else (-8, -4, 0, 4, 8)
        for x in cols:
            a = abs(x); y, r = (0.6, 0) if a < 5 else (-0.8, 34) if a < 7 else (-2.4, 56) if a < 9 else (-4.6, 80)
            s.box(b, (x - 2, y, z - 2.6), (4, 1, 6), mat=char, rot=(6 + 4 * t, 0, -r * (1 if x > 0 else -1)), pivot=(x, y, z - 2.6))
            if a < 7: s.box(b, (x - 1, y + 0.7, z - 1.4), (2, 1, 4), mat=char, rot=(12, 0, -r * (1 if x > 0 else -1)), pivot=(x, y, z - 2.6))
        for x, h, r in ((0, 3 + t, 0), (4.6, 1 + t, -24), (-4.6, 1 + t, 24))[:(0, 1, 3)[t - 1]]:
            for dz, k in ((-0.6, 0), (1.8, -1)): s.box(b, (x - 1.5 - 0.5 * k, 0, z + dz - 0.5), (3 + k, h + k, 1), mat=lambda c: ember(c) if c.fy == 0 and t > 2 or c.n[2] > 0.5 and c.fy < 2 else char(c), rot=(38, 0, r), pivot=(x, 0, z + dz))
        for x in (1, -1): s.box(b, (x * 9.6 - 0.5, -8, z - 2 + (i % 2)), (1, 5, 4), mat=char, rot=(0, 0, x * 9), pivot=(x * 9.4, -3, z))
    finish(s.p, "BODY", 0.2, "nether", 0.5, 0, False, min_w=64, glow=True); grain(tier("cinder_hide", t))


def torso_segments():
    """A lobster's tail for a back: broad smooth hoops that slide one under the next, each with a bright hind edge and a point at its foot."""
    s = Sculpt("torso_segments", limb("smooth", 213, 0))

    def hoop(c):
        if c.n[1] < -0.5: return (3.2, A)
        hind = c.fy if c.n[1] > 0.5 else c.fx if c.n[0] > 0.5 else c.fw - 1 - c.fx if c.n[0] < -0.5 else 9
        if c.n[2] > 0.5: return (2.6, D)
        if hind < 2: return (1.2 + hind, D)
        return (c.tone + (0.9 if hind == 2 else -0.5 if hind == 4 else 0), B)
    for i, z in enumerate((-9, -3, 3, 9)):
        b = row(s, i, z); arch(s, b, z, 8, hoop, top=11, drop=6, flare=6, lift=0.5 - 0.3 * i, slope=40)
        for x in (1, -1): s.box(b, (x * 10 - 1, -11, z - 1), (2, 3, 4), mat=lambda c: (c.tone, D), rot=(-18, 0, x * 8), pivot=(x * 9, -8, z)); s.box(b, (x * 10 - 0.5, -13, z), (1, 3, 2), mat=lambda c: (c.tone - 0.5, A), rot=(-18, 0, x * 8), pivot=(x * 9, -8, z))
    finish(s.p, "BODY", 0.3, "forms", 0.42, 0, False, min_w=64); grain("torso_segments")


def tiers(part):
    """The same part, drawn at all three of its tiers."""
    def draw():
        for t in (1, 2, 3): part(t)
    draw.__name__ = part.__name__
    return draw


ALL = [tiers(p) for p in (body_plates, slag_plates, cinder_hide)] + [lithic_shell, mammoth_pelt, torso_shell, torso_hump, torso_belly, scoria_crust, abyssal_hide, mycel_mantle, slime_skin, torso_segments]

if __name__ == "__main__":
    for f in ALL:
        if len(sys.argv) < 2 or f.__name__ in sys.argv[1:]: f()
