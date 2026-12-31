"""The finer creature parts: drawn at one and a half times the pixels of the others, so a head has room for a face.

Same ids, sockets and animated bones as the parts they replaced; only the drawing differs. What makes them read as one animal:
- Whatever grows out of a body starts in the creature's own hide and sinks into it; only its far end takes a colour of its own.
- A mouth and a skull are made for a diet: a hunter's wedge, a plant eater's deep soft face, a mild round one for the rest.
- A body has an outline (a deep chest, a waist, a raised shoulder), and its back, flank, belly and markings run its whole length.
- Crests, manes, brushes and gills are quills drawn on planes: two faces each instead of six.

The rest of them are in the fine_ files beside this one, and are written from here too.

Usage: python3 tools/art/redesign/fine.py [part ...]   (from the repository root), then python3 tools/art/make_tiers.py [part ...]
"""
import json
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
import kit  # noqa: E402
from kit import BASE as B, ACCENT as A, DETAIL as D, Part, finish  # noqa: E402
from sculpt import Sculpt, Kit, over, mirror, ramp, hash2, leg, leg_done, BONE, GUM, DARK  # noqa: E402
from make_parts import faces, PUPIL  # noqa: E402


# ------------------------------------------------------------------------------------------------ hide

GRAIN = 1.5
IRIS = (255, 255, 255)         # the mask of an iris: PartArt gives it the creature's own eye colour
GLINT = (0xF0, 0xF0, 0xF0)     # core/look/LivingSkin finds a pupil and its highlight by these two colours: PUPIL and GLINT
CLAW = ((0x8A, 0x7E, 0x70), (0x68, 0x5D, 0x52), (0x4A, 0x42, 0x3C), (0x34, 0x2E, 0x2B), (0x22, 0x1E, 0x1D))
BONY = ("horn", "tooth")


def grain(name):
    p = os.path.join(kit.OUT, name, "geo.json"); j = json.load(open(p))
    j["minecraft:geometry"][0]["description"]["primordia:grain"] = GRAIN; json.dump(j, open(p, "w"))


def fl(v): return int(math.floor(v))


def side_ab(c):
    if abs(c.n[1]) > 0.5: return fl(c.z), fl(c.x)
    if abs(c.n[0]) > 0.5: return fl(c.z), fl(c.y)
    return fl(c.x), fl(c.y)


def scales(c, seed=0):
    """Pebbled scales three wide and two tall, each row stepped: a dark seam under some, a lit edge on a few."""
    a, b = side_ab(c); r = b // 2; q = a + (r % 2) * 2 - r % 2; s, u, v = q // 3, q % 3, b % 2
    h = hash2(s, r, seed, 31)
    big = hash2(s // 2, r // 2, seed, 12)                                  # scales gather in patches, with plain hide between
    if h < 0.12: return -0.5 if v == 1 or u == 0 else 0
    if big > 0.55 and h > 0.4: return 0.5 if v == 0 and u != 1 else 0
    return 0


def fur(c, seed=0):
    """Hair in locks: strokes two to four long, each column begun at its own height."""
    if abs(c.n[1]) > 0.5: col, row = fl(c.x), fl(c.z)
    else: col, row = fl(c.x if abs(c.n[2]) > 0.5 else c.z), -fl(c.y)
    k = row + int(hash2(col, seed, 3) * 6); h = hash2(col, k // 6, seed)
    if h < 0.34: return 0.5 if k % 6 in (1, 2, 3) else 0
    if h > 0.84: return -0.5 if k % 6 in (0, 1) else 0
    return 0


def smooth(c, seed=0):
    a, b = side_ab(c); h = hash2((a + (b // 3) * 2) // 4, b // 3, seed, 9)
    return 0.5 if h < 0.14 else -0.5 if h > 0.93 else 0


SKIN = dict(scales=scales, fur=fur, smooth=smooth)


def special(c):
    if c.tag in BONY: return ramp(BONE, c.tone + (0.8 if c.tag == "horn" else -0.5))
    if c.tag == "claw": return ramp(CLAW, c.tone - 0.5)
    if c.tag == "gum": return ramp(GUM, c.tone - 0.5)
    if c.tag == "dark": return ramp(DARK, c.tone + 0.5)
    return None


def hide(kind="bars", skin="scales", belly=0.3, seed=0, face=True):
    """The coat, painted as one surface. By height: a dark back, a clear flank, a thin shadow line, then the pale underside,
    which climbs at the chest and throat and tucks up at the waist. Markings are large, taper as they come down the flank
    and carry on from piece to piece."""
    tx = SKIN[skin]
    climb = {"head": -0.02, "neck": 0.16, "chest": 0.08, "hips": -0.1, "tail1": -0.05, "tail2": -0.05, "tail3": -0.3}

    def m(c):
        r = special(c)
        if r: return r
        a, b = side_ab(c); top, bottom, flat = c.n[1] > 0.5, c.n[1] < -0.5, abs(c.n[1]) > 0.5
        H = c.size[1]; half = H / 2.0; t = c.tone + tx(c, seed) * 0.8
        wob = math.sin(c.z * 0.55 + seed) * 0.8 + (hash2(a, seed, 17) - 0.5) * 1.2
        if c.tag == "belly": return (t + 0.4, A)
        if c.tag == "mark": return (t, D)
        line = -half + H * (belly + climb.get(c.group, 0)) + wob
        if c.tag == "skin":
            front = c.n[2] < -0.5 and c.group in ("chest", "neck")
            if bottom or not flat and (c.ly < line or front and c.ly < half * 0.5 and abs(c.lx) < c.size[0] * 0.32 + wob * 0.4): return (t + (1.1 if front else 0.4), A)
            if not flat and c.ly < line + 1: return (t + 0.6, B)
        back = top and abs(c.x) < 3.2 + wob * 0.5 or not flat and c.ly > half * 0.55 + wob
        if back: t += 0.7
        if c.tag == "skin":
            zz = c.z + (0 if top else c.ly * 0.45)
            if kind == "bars":
                p = 8.0; i = fl(zz / p); u = zz - i * p; reach = half - H * (0.55 + 0.25 * hash2(i, seed, 8)); s = (c.ly - reach) / max(1, half - reach)
                w = 3.6 if top else 3.6 * max(0, min(1, s * 1.5))
                if abs(u - p / 2) < w / 2 and (top or s > 0): return (min(4, t + 1.3), B)
                if not top and 0.25 < s < 0.85 and w / 2 <= u - p / 2 < w / 2 + 1: return (t - 0.2, D)
            elif kind == "spots":
                q = 7; i, j = fl(zz / q), fl((c.ly if not flat else c.x) / 6); u, v = zz - i * q - 1.4 - hash2(i, j, seed) * 3, (c.ly if not flat else c.x) - j * 6 - 1.2 - hash2(j, i, seed) * 2
                d = math.hypot(u - 1, v - 1)
                if hash2(i, j, seed, 4) < 0.8 and d < 2.3: return (t + (0.2 if d < 1.1 else 1.2), D if d < 1.1 else B)
            elif kind == "patches":
                q = 6; r = b // 5; u = (a + (r % 2) * 3) % q; i = (a + (r % 2) * 3) // q
                if (u == 0 or b % 5 == 0) and c.group != "head" and hash2(i, r, 3) < 0.9: return (t - 0.2, A)
                t += 0.6 * hash2(i, r, 9)
            elif kind == "saddle":
                if top and abs(c.x) < 2 + wob * 0.6 or not flat and c.group in ("hips", "chest") and c.ly > half * 0.5 + wob: t += 0.8
        return (max(0.5, min(4, t)), B)
    return m


def limb(skin="scales", seed=0, sock=1.3, joined=False):
    """A leg's or an arm's hide. joined: the top of the thigh is as dark as the flank it grows out of, and the shin is no paler than the thigh."""
    tx = SKIN[skin]

    def m(c):
        r = special(c)
        if r: return r
        t = c.tone + tx(c, seed) * 0.8
        if c.tag == "mark": return (t, D)
        if c.tag == "belly": return (t + 0.5, A)
        if c.bone in ("ik_haunch", "ik_upper") and joined: t += (1.8 if c.n[1] > 0.5 else 0) + 0.5 * max(0, min(1, (c.y + 5) / 4)) + 0.5 * max(0, min(1, (-7 - c.y) / 3))
        elif c.bone == "ik_upper": t += 0.4 * (c.down > 0.6) - 0.3 * (c.down < 0.3)
        if c.tag == "shin": t += 0.4 + (0.7 * sock if c.down > 0.45 + hash2(c.fx, c.face == "east", 5) * 0.25 else 0)
        if c.tag == "foot": t += sock
        return (max(0.5, min(3.8, t)), B)
    return m


# ------------------------------------------------------------------------------------------------ pieces drawn on planes

FRILL = {"b": (2, B), "s": (3, B), "k": (4, B), "d": (2, D), "p": (1, D), "a": (1.5, A)}
FR = {**FRILL, "e": (3.4, B), "m": (1.2, B), "h": (0.4, D), "w": (0.6, A), "g": (2.4, A)}


def locks(w, h, seed, tip="s"):
    rows = []
    for r in range(h):
        row = ""
        for x in range(w):
            long = h * (0.45 + 0.55 * hash2(x // 2, seed, 5)) - (x % 2)
            row += "." if r >= long else tip if r > long - 2 else "s" if hash2(x, r // 3, seed) < 0.3 else "b"
        rows.append(row)
    return rows


def mane(k, g, at, w, h, seed, along=False, rot=None, pivot=None):
    """A ragged edge of hide lying over the next piece, which is what hides a join."""
    x, y, z = at
    k.plane(g, (x, y - h, z), (0, h, w) if along else (w, h, 0), locks(w, h, seed), FRILL, rot=rot, pivot=pivot)


def quills(w, h, items, tip="d", core="b", edge="e", rib="m", at=0.55):
    """Draws tapering quills into one picture. items: (x, y up from the bottom, angle from forward-level, length, width, curl)."""
    g = [["."] * w for _ in range(h)]
    for x, y, ang, L, wd, curl in items:
        n = int(L * 4)
        for i in range(n + 1):
            t = i / n; a = math.radians(ang + curl * t)
            if i: x += math.cos(a) * L / n; y += math.sin(a) * L / n
            half = wd / 2 * (min(1, 0.55 + t * 1.6) * (1 - t ** 2.2)) + 0.3
            for j in range(-int(half * 3) - 1, int(half * 3) + 2):
                o = j / 3
                if abs(o) > half: continue
                px, py = int(math.floor(x - math.sin(a) * o)), h - 1 - int(math.floor(y + math.cos(a) * o))
                if 0 <= px < w and 0 <= py < h:
                    ch = (tip if t > at else core)
                    if o < -half + 0.7: ch = edge if t < at else tip
                    elif abs(o) < 0.4: ch = rib if t < at else ("h" if tip == "d" else tip)
                    g[py][px] = ch
    return ["".join(r) for r in g]


def sheet(k, bone, x, y, z, w, h, items, lean=0, turn=0, **kw):
    """A picture of quills standing along the body, front at z, foot at y; lean tips it outward."""
    k.plane(bone, (x, y, z), (0, h, w), quills(w, h, items, **kw), FR, rot=(0, turn, lean) if lean or turn else None, pivot=(x, y, z) if lean or turn else None)


# ------------------------------------------------------------------------------------------------ mouths

TEETH = {"t": ramp(BONE, 0.4), "u": ramp(BONE, 1.8), "v": ramp(BONE, 3)}
BITE = [(0, [0, 0, 0]), (0.3, [-30, 0, 0]), (0.44, [-30, 0, 0]), (0.5, [9, 0, 0]), (0.58, [6, 0, 0]), (1, [0, 0, 0])]


def lipped(base, dots=False):
    def m(c):
        if c.tag == "lip":
            if c.n[1] < -0.5 or c.fy == c.fh - 1 and abs(c.n[1]) < 0.5: return ramp(DARK, 3.4)
            if abs(c.n[1]) < 0.5 and c.fy >= c.fh - 3: return (c.tone + 0.2, A)
        return base(c)
    return m


def nose(c):
    if c.n[2] < -0.5 and c.fy >= 1 and c.fx in (0, c.fw - 1): return ramp(DARK, 4)
    if c.n[1] > 0.5: return ramp(DARK, 0.6 if c.fy == c.fh - 1 and 0 < c.fx < c.fw - 1 else 2)
    return ramp(DARK, 2.6)


GUMMY = lambda c: ramp(GUM, 1.4 + (0.8 if c.fx in (0, c.fw - 1) else 0)) if c.n[1] > 0.5 else (c.tone + 0.5, A)


def muzzled(base, corner=-2.5, climb=0.45):
    """The hide of a whole snout with its mouth painted on, so that one line runs right round it whatever boxes it is made of: dark
    lip at the foot of the upper jaw, a pale band over it, and at the corner the line climbs back along the cheek. Under the line the
    cheek is the colour of the jaw that closes against it."""
    def m(c):
        if c.tag != "lip": return base(c)
        if c.n[1] < -0.5: return ramp(DARK, 3.4)
        if abs(c.n[1]) > 0.5: return base(c)
        up = c.y - (max(0, c.z - corner) * climb if abs(c.n[0]) > 0.5 else 0)
        if up < 0: return (c.tone + 0.3, A)
        if up < 0.7: return ramp(DARK, 3.4)
        if up < 2.2: return (c.tone + 0.2, A)
        return base(c)
    return m


def mouth_basic():
    """The eater of everything: a short soft muzzle that grows out of the face, shut, with one dark lip line that turns up at the
    corner, a jaw as wide as the lip it closes on, and a wet nose."""
    s = Sculpt("mouth_basic", muzzled(limb("fur")))
    s.box("socket", (-4.5, 0, -3.4), (9, 5, 7), "lip"); s.box("socket", (-4, 0.02, -4.8), (8, 4, 3), "lip")
    s.box("socket", (-3.5, 0.04, -8.6), (7, 4, 6), "lip")
    s.box("socket", (-2.5, 2, -8.4), (5, 3, 11), rot=(-10, 0, 0), pivot=(0, 5, -8.4))
    s.box("socket", (-1.5, 2.8, -9.6), (3, 2, 2), mat=nose)
    s.box("socket", (-0.5, 0.06, -8.9), (1, 3, 1), mat=lambda c: ramp(DARK, 3.4))
    j = s.bone("jaw", "socket", pivot=(0, 0, 2)); chin = lambda c: ramp(GUM, 1.6) if c.n[1] > 0.5 else (c.tone + 0.3, A)
    s.box(j, (-3, -2, -8), (6, 2, 6), mat=chin); s.box(j, (-4, -2.02, -3.6), (8, 2, 7), mat=chin)
    s.box(j, (-2, -2.8, -6.6), (4, 1, 6), "belly")
    s.clip("bite", 1.0, {"jaw": BITE})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="OMNIVORE"); grain("mouth_basic")


def mouth_fangs():
    """The hunter: a long wedge of a snout with a ridge down it, lips drawn off a saw of teeth, two sabres that pass outside
    the jaw, and the jaw hung open."""
    s = Sculpt("mouth_fangs", muzzled(limb("scales", 3), corner=-1, climb=0.5))
    s.box("socket", (-5, 0, -4), (10, 3, 7), "lip"); s.box("socket", (-3, 2.4, -4), (6, 3, 7))                                       # low at the sides, to look over
    s.box("socket", (-4, 0.02, -10.4), (8, 3, 8), "lip"); s.box("socket", (-3, 2, -10.4), (6, 2, 8))
    s.box("socket", (-3, 0.04, -15.4), (6, 3, 6), "lip")
    s.box("socket", (-1.5, 1, -15), (3, 3, 17), rot=(-7, 0, 0), pivot=(0, 4, -15))
    s.box("socket", (-1, 3.4, -11), (2, 1, 12), "mark", rot=(-7, 0, 0), pivot=(0, 4, -15))
    s.box("socket", (-2.5, 1.2, -16.2), (5, 3, 3), mat=nose, rot=(8, 0, 0), pivot=(0, 3, -14))
    saw = ["tttttttttttt", "tutututut.tu", "u.t.u.t...u."]
    for x in (1, -1):
        s.box("socket", (x * 4.4 - 1, -2.4, -2.6), (2, 5, 5), "lip")                                                         # the cheek, over the hinge of the jaw
        s.plane("socket", (x * 3.4, -2.6, -12), (0, 3, 12), saw, TEETH, rot=(0, -x * 4, 0), pivot=(x * 3.4, 1, -4))
        b, at = "socket", (x * 3, 0.8, -13)
        for i, (l, w, rx) in enumerate(((3, 2, 14), (4, 2, -14), (3, 1, -16))):                                       # the sabre
            b = s.bone(f"fang{i}{'lr'[x > 0]}", b, pivot=at, rot=(rx, 0, -x * 5 if i == 0 else 0))
            s.box(b, (at[0] - w / 2 + 0.04 * i, at[1] - l, at[2] - w / 2), (w, l + (i > 0), w), "tooth"); at = (at[0], at[1] - l, at[2])
    s.box("socket", (-2.5, -0.1, -12), (5, 1, 13), "gum")
    j = s.bone("jaw", "socket", pivot=(0, -0.4, 2), rot=(-17, 0, 0))
    s.box(j, (-3.5, -3, -7), (7, 3, 10), mat=GUMMY)
    s.box(j, (-2.5, -2.6, -13), (5, 2, 7), mat=GUMMY)
    s.box(j, (-1.5, -1, -11), (3, 1, 10), mat=lambda c: ramp(GUM, 0.2 if c.fx != 1 else 1))
    s.box(j, (-1.5, -4.4, -11.6), (3, 2, 5), "belly", rot=(10, 0, 0), pivot=(0, -3, -7))
    for x in (1, -1):
        s.box(j, (x * 4.2 - 1, -3.8, -4), (2, 6, 7), rot=(0, 0, x * 6), pivot=(x * 4, -2, 0))
        s.box(j, (x * 1.9 - 0.5, -1.2, -13.4), (1, 4, 1), "tooth", rot=(-8, 0, -x * 10), pivot=(x * 2, -1, -13))
        s.plane(j, (x * 2.4, -0.6, -11.6), (0, 2, 9), ["u.t.u.t.u", "ttttttttt"], TEETH, rot=(0, -x * 7, 0), pivot=(x * 3, 0, -3))
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-30, 0, 0]), (0.42, [-30, 0, 0]), (0.5, [15, 0, 0]), (0.58, [12, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 0.9, {"jaw": [(0, [0, 0, 0]), (0.2, [-14, 0, 0]), (0.27, [6, 0, 0]), (0.34, [0, 0, 0]), (0.5, [-8, 0, 0]), (0.56, [4, 0, 0]), (0.62, [0, 0, 0]), (0.9, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.4, "mouths", view="mouth", diet="CARNIVORE"); grain("mouth_fangs")


def mouth_grazer():
    """The plant eater: a deep face that slopes down to a broad soft muzzle, comma nostrils, a split upper lip, a small shut
    jaw and a beard. No tooth shows."""
    soft = limb("fur", 2)

    def muzzle(c):
        r = soft(c)
        if c.n[2] < -0.5:
            if c.fy in (1, 2) and c.fx in ((1, c.fw - 2) if c.fy == 1 else (0, 1, c.fw - 2, c.fw - 1)): return ramp(DARK, 3.6)      # nostrils
            if c.fy > 3 and c.fx in (c.fw // 2,): return ramp(DARK, 2.6)
        if abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(DARK, 2.8)
        return (max(0.4, c.tone - 0.6 + fur(c) * 0.6), A)
    s = Sculpt("mouth_grazer", soft)
    s.box("socket", (-4, -0.6, -3), (8, 7, 5))
    q = s.bone("bridge", "socket", pivot=(0, 5, 0), rot=(-13, 0, 0))
    s.box(q, (-3, 0, -8), (6, 6, 9)); s.box(q, (-1.5, 5.4, -8), (3, 1, 9), "belly")
    s.box(q, (-3.5, 0, -12.6), (7, 6, 6), mat=muzzle)
    s.box(q, (-3, 5.2, -12), (6, 1, 4), mat=lambda c: (c.tone - 0.4, A))
    for x in (1, -1): s.box(q, (x * 2.7 - 1.5, -0.9, -12.2), (3, 4, 5), mat=lambda c: ramp(DARK, 2.8) if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else (max(0.4, c.tone - 0.4), A), rot=(0, 0, x * 8), pivot=(x * 3, 1, -9))
    j = s.bone("jaw", q, pivot=(0, 0, 1))
    s.box(j, (-2.5, -2.4, -11), (5, 3, 12), mat=lambda c: (c.tone + (0 if c.down < .6 else .5), A))
    s.plane(j, (0, -8.4, -10.6), (0, 6, 7), quills(7, 6, [(1.5, 5.5, -80, 5, 3, 20), (3.5, 5.5, -72, 6, 3, 20), (5, 5.5, -60, 4, 3, 10)], tip="e", core="b", at=0.7), FR)
    s.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-5, 5, 0]), (0.45, [-3, -5, 0]), (0.7, [-5, 5, 0]), (0.95, [-3, -5, 0]), (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="HERBIVORE"); grain("mouth_grazer")


# ------------------------------------------------------------------------------------------------ eyes

WHITE, SHADE = (0xF1, 0xEA, 0xDB), (0xB8, 0xB0, 0xA2)


def flat(put):
    """Paints every side of a box in one colour."""
    def paint(s, u, v, w, h, d):
        for x0, y0, fw, fh in faces(u, v, w, h, d).values():
            for y in range(fh):
                for x in range(fw): put(s, (x0 + x, y0 + y))
    return paint


def living_eye(p, at, size, v=0, iris=1, pupil=2):
    """An eye that the game moves (LivingEye): its white at a place under the bone eye, and the colours of what lies over it. An iris
    three wide is broad, a pupil one wide is a slit. Takes 32 by 11 pixels of the sheet, from row v."""
    def white(s, u, v, w, h, d):
        for name, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
            for y in range(fh):
                for x in range(fw):
                    if name == "north": s.fixed(x0 + x, y0 + y, SHADE if y == 0 else WHITE)
                    else: s.grey(x0 + x, y0 + y, 95, B)

    def dark(s, u, v, w, h, d):
        flat(lambda s, q: s.fixed(*q, PUPIL))(s, u, v, w, h, d)
        x, y = faces(u, v, w, h, d)["north"][:2]; s.fixed(x, y, GLINT)
    p.box("eye", list(at), list(size), white, uv=[0, v]); u = 0
    for name, (w, h), paint in (("iris", (iris, 1), flat(lambda s, q: s.grey(*q, 95 if iris == 1 else 150, IRIS))), ("pupil", (pupil, 3), dark), ("lid", (1, 1), flat(lambda s, q: s.grey(*q, 150, B))),
                                ("lid_line", (1, 1), flat(lambda s, q: s.grey(*q, 72, B))), ("lid_low", (1, 1), flat(lambda s, q: s.grey(*q, 160, B)))):
        p.bone(name, "eye"); p.box(name, [-w / 2, -h / 2, at[2] - 0.2], [w, h, 1], paint, uv=[u, v + 6]); u += 2 * w + 2


def eyes_basic():
    """A small, simple eye (Sky picked it from four, 27 Dec 2026): a white, shaded at the top, and a pupil in a dark iris and two lids of
    hide that the game moves over it. No frames: every blink and mood is made by moving those."""
    p = Part("eyes_basic"); p.bone("eye"); p.reserve = (32, 11); living_eye(p, (-2, -1.5, -1), (4, 3, 1))
    finish(p, "EYES", 0.12, "eyes", 0.95, 5, True, view="mouth", min_w=32); grain("eyes_basic")


# ------------------------------------------------------------------------------------------------ legs



def haunch(s, w, d, back=0.0, muscle=True):
    """The top of a leg, w across and d long, on a bone of its own that stays with the flank while the thigh swings under it: a
    shoulder leaning in to the body, rounded off above and below. The game paints it and the thigh with the body's own markings. back
    moves it toward the tail. muscle=False leaves out the swell of the thigh below it, for one with feathers there."""
    s.bone("ik_haunch", "ik_upper")
    lean = dict(rot=(0, 0, 8), pivot=(0, -3, 0))
    s.box("ik_haunch", (-w / 2, -6, -d / 2 + back), (w, 7, d), **lean)
    s.box("ik_haunch", (-w / 2 + 0.4, -7.6, -d / 2 + 1.5 + back), (w - 1, 3, d - 3), **lean)
    s.box("ik_haunch", (-w / 2 + 0.4, 0, -d / 2 + 1.5 + back), (w - 1, 2, d - 3), **lean)
    if muscle: s.box("ik_upper", (-w / 2 + 0.9, -9, -d / 2 + 1.5 + back * 0.5), (w - 2, 5, d - 3))


def leg_fast():
    """A runner's leg in fewer pieces: a deep haunch, a thin shin with the heel carried high, three long toes."""
    s = leg("leg_fast", limb("scales", 4, 1.7, joined=True), (4, 10, 5), (3, 11, 3)); n = s.knee
    haunch(s, 6, 8, 0.6)
    s.box("ik_lower", (-1.98, n - 2.6, -2.2), (4, 4, 4))
    s.box("ik_lower", (-1.02, n - 7, 0.7), (2, 6, 2), "shin")
    s.box("ik_foot", (-1.5, 0.4, -1.4), (3, 4, 3), "foot")
    s.box("ik_foot", (-2.02, 0.2, -3.2), (4, 2, 4), "foot")
    for x, a, l in ((-1.6, 18, 3), (0, 0, 4), (1.6, -18, 3)):
        at = dict(rot=(0, a, 0), pivot=(x, 0, -1.5))
        s.box("ik_foot", (x - 1, 0.1 + 0.02 * a / 18, -1.5 - l), (2, 2, l), "foot", **at)
        s.box("ik_foot", (x - 0.5, 0.05, -3.2 - l), (1, 1, 2), "horn", **at)
    leg_done(s, 1.1); grain("leg_fast")


def leg_padded():
    """A soft walker's leg: a round furred thigh, a straight shin with a feathered ankle, and a round pad."""
    s = leg("leg_padded", limb("fur", 9, 1.4, joined=True), (5, 10, 6), (4, 10, 4)); n = s.knee
    haunch(s, 7, 9)
    s.box("ik_lower", (-2.4, n - 2.4, -2.6), (5, 4, 5))
    s.box("ik_foot", (-2, 0.4, -2), (4, 4, 4), "foot")
    for z in (2.2, -2.2): s.plane("ik_foot", (-2.5, 0.8, z), (5, 4, 0), ["wwwww", "wgwwg", "gwgww", ".g.g."], FR)
    for x in (1, -1): s.plane("ik_foot", (x * 2.2, 0.8, -2.5), (0, 4, 5), ["wwwww", "gwwgw", "wgwwg", ".g.g."], FR)
    s.box("ik_foot", (-2.5, 0, -3.6), (5, 2, 6), "foot")
    for x in (-1.7, 0, 1.7): s.box("ik_foot", (x - 0.98, 0.02 + (x == 0) * 0.03, -5 - (x == 0) * 0.5), (2, 2, 2), "horn")
    leg_done(s, 1.0); grain("leg_padded")


# ------------------------------------------------------------------------------------------------ head, back and tail pieces



def growth(c):
    """Growth rings: light and dark by turns, uneven."""
    y = c.fy if abs(c.n[1]) < 0.5 else 0
    return ramp(BONE, c.tone + 1.3 + (0.6 if (y + hash2(c.fx // 2, 3) * 1.4) % 3 < 1 else 0))


def detail_horns():
    """Swept horns: skin swells up round the root, then five narrowing lengths curve back and a little up at the tip."""
    s = Sculpt("detail_horns", limb("scales", 7))
    s.box("socket", (-3, -2, -3), (6, 3, 6))
    s.box("socket", (-2.5, 0.4, -2.5), (5, 1, 5), rot=(10, 0, 0), pivot=(0, 0, 0))
    b, at = "socket", 0.0
    for i, (l, w, rx) in enumerate(((3, 4, 34), (4, 3, 18), (4, 3, 16), (4, 2, 6), (4, 1, -10))):
        b = s.bone(f"horn{i}", b, pivot=(0, at, 0), rot=(rx, 0, 0))
        s.box(b, (-w / 2, at - 0.6, -w / 2), (w, l + 1, w), mat=growth if i < 3 else (lambda c, i=i: ramp(BONE, c.tone + (0.4 if i == 3 else -0.6))))
        at += l
    finish(s.p, "DETAIL", 0.5, "head", 0.9, 38, True, view="head"); grain("detail_horns")


def brow_ridges():
    """Brow ridges: two swept shelves of bone under the hide, low between the eyes and rising to a short spur behind them."""
    s = Sculpt("brow_ridges", limb("scales", 2))
    s.box("socket", (-1.5, -1.6, -1), (3, 3, 5))
    for x in (1, -1):
        b = s.bone("ridge" + "lr"[x > 0], "socket", pivot=(x * 1, 0, 0), rot=(6, -x * 24, x * 6))
        s.box(b, (min(x * 0.5, x * 4.5), -1.4, -1.6), (4, 2, 3))
        s.box(b, (min(x * 3, x * 6), -1.2, -1), (3, 2, 4))
        s.box(b, (min(x * 1, x * 4), 0.2, -0.8), (3, 1, 2), "mark")
        for i, (l, w, rx, rz) in enumerate(((3, 2, 58, -30), (3, 1, 12, 0))):
            b = s.bone(f"nub{i}{'lr'[x > 0]}", b, pivot=(x * 5, 0.2 + i * 2.6, 1), rot=(rx, 0, x * rz))
            s.box(b, (x * 5 - w / 2, 0.2 + i * 2.6 - 0.5, 1 - w / 2), (w, l + 1, w), mat=lambda c, i=i: ramp(BONE, c.tone + (1.2 if i == 0 else -0.4)))
    finish(s.p, "DETAIL", 0.3, "head", 0.97, 0, False, view="head"); grain("brow_ridges")


def back_ridge():
    """A crest of blades: one tall picture down the middle and a lower one leaning out each side."""
    s = Sculpt("back_ridge", limb("scales", 5))
    s.box("socket", (-1.5, -1.6, -9), (3, 2, 19)); s.box("socket", (-1, 0.2, -8), (2, 1, 17))
    mid = [(1, 0, 48, 9, 4, -16), (5, 0, 50, 13, 5, -18), (10, 0, 48, 15, 5, -20), (15, 0, 44, 13, 5, -18), (20, 0, 38, 9, 4, -14)]
    sheet(s, "socket", 0, 0, -10, 30, 14, mid)
    low = [(1, 0, 40, 7, 3, -10), (5.5, 0, 42, 9, 4, -12), (11, 0, 40, 10, 4, -12), (16, 0, 36, 8, 4, -10)]
    for x in (1, -1): sheet(s, "socket", x * 1, 0, -9, 25, 9, low, lean=-x * 32, at=0.75)
    finish(s.p, "DETAIL", 0.45, "back", 0.5, 34, True); grain("back_ridge")


def head_cowl():
    """A cowl: a cap of long hair that parts on the brow and streams back over the neck."""
    s = Sculpt("head_cowl", limb("fur", 11, 0))
    s.box("socket", (-4, -1, -4), (8, 2, 8)); s.box("socket", (-3, 0.6, -3.4), (6, 1, 7), rot=(6, 0, 0), pivot=(0, 0, -3))
    lock = [(0.5, 5, 12, 10, 3, -46), (3, 4, 4, 12, 3, -40), (1, 3, -4, 10, 3, -34)]
    for x in (1, -1):
        sheet(s, "socket", x * 1.4, -4, -3, 18, 12, lock, lean=-x * 16, tip="e", core="b", rib="m", at=0.6)
        sheet(s, "socket", x * 4.2, -6, -3, 16, 10, [(0, 8, 0, 10, 4, -60), (2, 6, -14, 10, 4, -50)], turn=x * 12, tip="e", at=0.6)
    s.plane("socket", (-3.5, -2.6, -4.6), (7, 4, 0), [".bbmbb.", "bmb.bmb", "eb...be", "e.....e"], FR, rot=(-12, 0, 0), pivot=(0, 1, -4.6))
    finish(s.p, "DETAIL", 0.3, "forms", 0.93, 0, False, view="head"); grain("head_cowl")


def tail_blade():
    """The tail runs on thick, thins evenly, and ends in a broad hooked blade that grows out of the hide."""
    s = Sculpt("tail_blade", limb("scales", 6, 0)); s.bone("tail_end"); b, z = "tail_end", 2.5
    for i, (l, w, h, rx) in enumerate(((6, 5, 5, -4), (6, 4, 4, 3), (5, 3, 3, 8), (5, 2, 3, 10))):
        b = s.bone(f"ext{i}", b, pivot=(0, 0, z), rot=(rx, 0, 0)); s.box(b, (-w / 2, -h / 2, z - l), (w, h, l + 1)); z -= l
    b = s.bone("blade", b, pivot=(0, 0, z + 1), rot=(8, 0, 0))
    s.box(b, (-1, -1, z - 5), (2, 2, 6)); s.box(b, (-0.5, -0.5, z - 9), (1, 1, 5), "horn")
    L = 20; rows = quills(L, 14, [(0, 3, 4, 22, 5.5, 66)], tip='h', core='d', edge='d', rib='h', at=0.4)
    leg_ = {**FR, "d": ramp(BONE, 3), "h": ramp(BONE, 1.6), "e": (3, B)}
    edge = [list(r) for r in rows]
    for x in range(L):
        ys = [y for y in range(14) if rows[y][x] != "."]
        if ys: edge[ys[-1]][x] = "t"; edge[ys[0]][x] = "v"
    s.plane(b, (0, -3, z - 19), (0, 14, L), ["".join(r) for r in edge], {**leg_, "t": ramp(BONE, 0), "v": ramp(BONE, 3.6)}, flip=True)
    for x in (1, -1): s.plane(b, (x * 1.1, -2.5, z - 5), (0, 5, 7), ["..mbb..", ".mbbbb.", "mbbbbbb", ".ebbbb.", "..eee.."], FR, rot=(0, x * 8, 0), pivot=(x, 0, z), flip=True)
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear"); grain("tail_blade")


# ------------------------------------------------------------------------------------------------ skulls



def eyes_at(k, x, y, z, turn):
    r = math.radians(turn); k.eye((x + 0.25 * math.sin(r), y, z - 0.25 * math.cos(r)), rot=(0, -turn, 0))


def skull(k, at, form):
    """hunter: a low wedge under a hard brow, jaw muscle behind it. grazer: a deep narrow face, eyes out to the side under a
    soft lid. mild: a round head, high forehead, full cheeks."""
    g = k.group("head", at)
    if form == "hunter":
        k.box(g, (-5, -4, -1.5), (10, 7, 7)); k.box(g, (-4, -3.6, -5), (8, 6, 5)); q = k.bone("brow", g)
        k.box(q, (-3, 0.6, -6), (6, 3, 11), rot=(-15, 0, 0), pivot=(0, 3, -6)); ex, ey, ez, t = 4.4, 0.4, -3.1, 50
        for s in (1, -1):
            k.box(q, (s * ex - 3, ey - 2, ez - 0.1), (6, 4, 2), mat=lambda c: ramp(DARK, 4), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez))
            k.box(q, (s * ex - 3, ey + 1.4, ez - 1.6), (6, 2, 7), rot=(12, -s * 34, s * 14), pivot=(s * ex, ey + 2, ez))                # brow shelf
            k.box(q, (s * 5 - 1.5, -4.4, -1.4), (3, 7, 6), rot=(0, 0, s * 7), pivot=(s * 5, 0, 0))                                      # jaw muscle
            k.box(q, (s * ex - 2.5, ey - 3.4, ez - 0.8), (5, 2, 3), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez))
            sheet(k, q, s * 5.6, -4, 2.4, 14, 13, [(0, 10, 26, 13, 4, -10), (0, 7, 8, 12, 4, -10), (0, 4, -12, 9, 3, -14)], turn=s * 40, at=0.62)      # the ruff
        k.eye((0, -3.2, -5), name="at_mouth"); eyes_at(k, ex, ey, ez, t)
    elif form == "grazer":
        k.box(g, (-3.5, -4, -3), (7, 9, 8)); k.box(g, (-3, -3, -5), (6, 7, 3)); q = k.bone("brow", g)
        k.box(q, (-2.5, 2.4, -5.4), (5, 3, 9), rot=(-16, 0, 0), pivot=(0, 4, -5)); ex, ey, ez, t = 3.5, 1.2, -2.2, 72
        for s in (1, -1):
            k.box(q, (s * ex - 3, ey - 2, ez - 0.1), (6, 4, 1), mat=lambda c: ramp(DARK, 4), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez))
            k.box(q, (s * ex - 3.5, ey + 1.7, ez - 1), (7, 1, 3), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez))
            k.box(q, (s * 3.3 - 1, -5, -1.6), (2, 4, 6), rot=(0, 0, s * 4), pivot=(s * 3.5, 0, 0))                                     # the deep cheek
        k.eye((0, -2.6, -4.4), name="at_mouth"); eyes_at(k, ex, ey, ez, t)
    else:
        k.box(g, (-5, -4, -2), (10, 9, 7)); k.box(g, (-4, -4.4, -1.4), (8, 10, 6)); k.box(g, (-3, -3.6, -4.6), (6, 7, 4)); q = k.bone("brow", g)
        k.box(q, (-3, 1.6, -4.6), (6, 4, 6), rot=(-26, 0, 0), pivot=(0, 5, -2)); ex, ey, ez, t = 4.1, 0.8, -2.9, 48
        for s in (1, -1):
            k.box(q, (s * ex - 3, ey - 2, ez - 0.1), (6, 4, 2), mat=lambda c: ramp(DARK, 4), rot=(0, -s * t, 0), pivot=(s * ex, ey, ez))
            k.box(q, (s * ex - 3, ey + 1.8, ez - 0.4), (6, 2, 3), rot=(0, -s * t, -s * 5), pivot=(s * ex, ey, ez))
            k.box(q, (s * 4.4 - 1.5, -4.6, -2.4), (3, 4, 6), "belly", rot=(0, 0, s * 8), pivot=(s * 5, 0, 0))                             # full cheeks
        k.eye((0, -3.6, -4.2), name="at_mouth"); eyes_at(k, ex, ey, ez, t)
    return g, q


def ear(k, q, at, w, h, tilt, turn=20):
    x, y, z = at
    for s in (1, -1):
        e = k.bone("ear_" + "lr"[s > 0], q, pivot=(s * x, y, z), rot=(-8, -s * turn, -s * tilt))
        inn = lambda c: ramp(((0xD8, 0x9C, 0x88), (0xB8, 0x78, 0x6A), (0x92, 0x58, 0x50)), 0.6 + 2 * (c.fy > c.fh / 2)) if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and c.fy > 0 else None
        k.box(e, (s * x - w / 2, y - 1, z - 1), (w, h - 1, 2), mat=over(k.material, inn))
        k.box(e, (s * x - w / 2 + 1, y + h - 2, z - 0.5), (w - 2, 2, 1))


# ------------------------------------------------------------------------------------------------ bodies



def tails(k, sizes, y, z0):
    z, out = z0, []
    for name, (w, h, d) in zip(("tail1", "tail2", "tail3"), sizes):
        g = k.group(name, (0, y, z + d / 2)); k.box(g, (-w / 2, -h / 2, -d / 2), (w, h, d)); z += d; out.append(g)
    return out


def kit_home_stalker():
    """A sabre hunter: withers higher than the rump, a deep keel of a chest, a waist you could close a hand on, big haunches."""
    k = Kit("home_stalker", hide("bars", "scales", 0.26, 3))
    t = tails(k, ((6, 6, 8), (5, 5, 8), (4, 4, 7)), 9, 18)
    k.box(k.bone("t1x", t[0]), (-3.5, -3.6, -4.6), (7, 7, 6))
    g = k.group("hips", (0, 9, 9))
    k.box(g, (-3.5, -2.4, -9), (7, 7, 11)); k.box(g, (-4.5, -4, 0), (9, 9, 9)); q = k.bone("hipx", g)
    k.box(q, (-3, 3.4, -2), (6, 3, 9), rot=(-10, 0, 0), pivot=(0, 5, 3))
    mirror(k, q, (3.2, -5.4, -1.6), (3, 10, 9), rot=(-14, 0, 7), pivot=(4, 0, 2))
    g = k.group("chest", (0, 9, -7.5))
    k.box(g, (-5, -7, -9), (10, 13, 11)); k.box(g, (-4.5, -4.6, 1), (9, 10, 8)); q = k.bone("chestx", g)
    k.box(q, (-3, -9, -8), (6, 4, 11), "belly", rot=(-12, 0, 0), pivot=(0, -7, -8))                       # the keel
    k.box(q, (-3.5, 4.6, -7), (7, 5, 9), rot=(10, 0, 0), pivot=(0, 6, -3)); k.box(q, (-2, 8.4, -5), (4, 2, 7), rot=(16, 0, 0), pivot=(0, 6, -3))
    mirror(k, q, (4, -5, -7), (3, 13, 8), rot=(10, 0, 10), pivot=(5, 4, -4))
    g = k.group("neck", (0, 11, -18))
    k.box(g, (-3.5, -4, -5), (7, 9, 10)); q = k.bone("neckx", g)
    k.box(q, (-4.5, -5, 0), (9, 11, 6), rot=(-6, 0, 0), pivot=(0, 0, 3))
    k.box(q, (-2.5, -6.4, -3), (5, 4, 8), "belly", rot=(-14, 0, 0), pivot=(0, -4, 0))
    for s in (1, -1): sheet(k, q, s * 1.5, 3.4, -5, 18, 11, [(0, 1, 44, 10, 4, -16), (4, 0, 40, 12, 4, -16), (9, 0, 34, 10, 4, -14)], lean=-s * 24, at=0.62)
    skull(k, (0, 11, -24), "hunter")
    k.finish(glow=True); grain("kit_home_stalker")


def kit_home_newt():
    """A giant newt: a broad flat head crowned with gill fronds, a back that dips behind the shoulder, a tail like a leaf."""
    k = Kit("home_newt", hide("spots", "smooth", 0.24, 5))
    t = tails(k, ((7, 7, 8), (5, 7, 8), (3, 6, 7)), 6, 19)
    fin = lambda w, h, f: ["".join("." if y < h - f(x / w) * h else "h" if y < h - f(x / w) * h + 1 else "d" if (x + y // 2) % 4 == 0 else "e" if y < h - 2 else "b" for x in range(w)) for y in range(h)]
    k.plane(k.bone("t0x", t[0]), (0, 2.6, -4), (0, 4, 8), fin(8, 4, lambda u: 0.25 + 0.7 * u), FR)
    q = k.bone("t1x", t[1]); k.plane(q, (0, 2.6, -4), (0, 6, 8), fin(8, 6, lambda u: 0.62 + 0.38 * u), FR); k.plane(q, (0, -8.6, -4), (0, 6, 8), fin(8, 6, lambda u: 0.2 + 0.7 * u)[::-1], FR)
    q = k.bone("t2x", t[2]); k.plane(q, (0, 2.4, -3.5), (0, 6, 9), fin(9, 6, lambda u: 1 - 0.8 * u ** 2), FR); k.plane(q, (0, -8.4, -3.5), (0, 6, 9), fin(9, 6, lambda u: 0.95 - 0.8 * u ** 2)[::-1], FR)
    g = k.group("hips", (0, 6, 9.5))
    k.box(g, (-4.5, -3.4, -9), (9, 7, 18)); k.box(g, (-3.5, -4, 0), (7, 9, 8.5)); q = k.bone("hipx", g)
    mirror(k, q, (3.4, -4, -1), (3, 7, 8), rot=(0, 0, 12), pivot=(5, 0, 0))
    k.plane(q, (0, 3.4, -9), (0, 3, 18), fin(18, 3, lambda u: 0.55 + 0.4 * math.sin(u * 14)), FR)
    g = k.group("chest", (0, 6, -8.5))
    k.box(g, (-5.5, -4.4, -9), (11, 9, 11)); k.box(g, (-4.5, -4, 2), (9, 8, 7)); q = k.bone("chestx", g)
    k.box(q, (-3.5, 3.6, -8), (7, 3, 9), rot=(8, 0, 0), pivot=(0, 4, -4)); mirror(k, q, (4.4, -4, -7), (3, 8, 8), rot=(0, 0, 12), pivot=(6, 0, 0))
    k.plane(q, (0, 5, -6), (0, 3, 15), fin(15, 3, lambda u: 0.5 + 0.45 * math.sin(u * 13)), FR)
    g = k.group("neck", (0, 6, -21))
    k.box(g, (-4.5, -4, -5), (9, 8, 10)); k.box(k.bone("neckx", g), (-3.5, -5, -4), (7, 3, 8), "belly")
    g = k.group("head", (0, 6.6, -28))
    k.box(g, (-6.5, -3.6, -1), (13, 6, 6)); k.box(g, (-5, -3.8, -5), (10, 6, 5)); q = k.bone("brow", g)
    k.box(q, (-4, 0.4, -5.4), (8, 3, 10), rot=(-10, 0, 0), pivot=(0, 2, -5)); ex, ey, ez, tt = 5, 1.8, -2.4, 56
    for s in (1, -1):
        k.box(q, (s * ex - 3, ey - 2.4, ez + 0.05), (6, 5, 5), rot=(0, -s * tt, 0), pivot=(s * ex, ey, ez))      # eyes stand up off the skull
        for i, (y, rx, ry, L) in enumerate(((2.4, -48, 62, 13), (0.8, -20, 72, 13), (-1, 6, 80, 11))):
            b = k.bone(f"whip0g{i}{'lr'[s > 0]}", g, pivot=(s * 6, y, 3), rot=(rx, s * ry, 0))
            items = [(0, 4.5, 0, L, 2.4, 0)] + [(3 + j * 3, 4.5, v * 62, 4.4 - j * 0.5, 0.7, -v * 20) for j in range(3) for v in (1, -1)]
            k.plane(b, (s * 6, y - 4.5, 3), (0, 9, 16), quills(16, 9, items, tip="d", core="b", edge="b", rib="m", at=0.5), {**FR, "d": ("fix", (0xC8, 0x62, 0x4E)), "h": ("fix", (0xE8, 0x92, 0x70))})
    k.eye((0, -3.4, -4.6), name="at_mouth"); eyes_at(k, ex, ey, ez, tt)
    k.finish(glow=True); grain("kit_home_newt")


def kit_home_glypto():
    """A shell walker: lapped bony bands arched right round a furred body, highest over the shoulder, with a skirt of fur
    under the rim, a cap on a round mild head and a ringed tail that starts thick."""
    k = Kit("home_glypto", hide("plain", "fur", 0.14, 8))

    def band(c):
        """Each band: a worn pale leading lip, two rows of round plates, a dark hem under the next band."""
        along = c.fy if abs(c.n[1]) > 0.5 else c.fx if c.face == "west" else c.fw - 1 - c.fx
        across = c.fx if abs(c.n[1]) > 0.5 else c.fy
        if abs(c.n[2]) > 0.5: return (c.tone + (0.4 if c.fy else -0.6), D if c.fy else A)
        n = c.fh if abs(c.n[1]) > 0.5 else c.fw
        if c.n[1] > 0.5: along = n - 1 - along
        if along == 0: return (c.tone + 0.9, A) if (across + 1) % 4 else (c.tone + 1.6, A)
        if along >= n - 1: return (c.tone + 1.2, D)
        u, v = (across + (along - 1) // 3 * 2) % 4, (along - 1) % 3
        if u == 0: return (c.tone + 1, D)
        return (c.tone + (-0.4 if v == 0 and u < 3 else 0.5 if v == 2 else 0), D)

    def ring(c): return (c.tone - 0.6, A) if c.fy == 0 and abs(c.n[1]) < 0.5 else (c.tone, D)
    t = tails(k, ((9, 8, 6), (7, 6, 6), (5, 5, 6)), 9, 17)
    for i, (g, w) in enumerate(zip(t, (10, 8, 6))):
        k.box(k.bone(f"ring{i}", g), (-w / 2, -w / 2 + 1, -2.4), (w, w - 1, 4), mat=ring)

    def arch(q, z, d, R, cy, n=7, step=30):
        w = max(4, int(round(2 * (R + 1) * math.tan(math.radians(step / 2)) + 0.4)))
        for i in range(n):
            a = (i - (n - 1) / 2) * step
            k.box(q, (-w / 2, cy + R - 2 + (i % 2) * 0.04, z), (w, 3, d), mat=band, rot=(0, 0, -a) if a else (0, 0, 0.01), pivot=(0, cy, z))
    g = k.group("chest", (0, 10.5, -7.5))
    k.box(g, (-8, -8, -8), (16, 13, 16)); q = k.bone("chestx", g)
    for z, d, R, cy in ((-10, 6, 9.4, -1.6), (-5.6, 7, 11.4, -1), (0, 9, 12.8, -0.6)): arch(q, z, d, R, cy)
    k.box(q, (-5, -9.4, -7), (10, 3, 14), "belly")
    g = k.group("hips", (0, 10.5, 7.5))
    k.box(g, (-8, -7, -8), (16, 12, 16)); q = k.bone("hipx", g)
    for z, d, R, cy in ((-7.6, 6, 12.2, -0.8), (-2.6, 6, 11, -1.2), (2.4, 5, 9.4, -1.6), (6.4, 4, 7.4, -1.6)): arch(q, z, d, R, cy)
    g = k.group("neck", (0, 9.5, -18))
    k.box(g, (-4.5, -5, -4), (9, 9, 9)); q = k.bone("neckx", g)
    for s in (1, -1): mane(k, q, (s * 5, 2, -3), 9, 9, 60 + s, True, rot=(0, 0, s * 8), pivot=(s * 5, 2, 0))
    mane(k, q, (-4, -2, -3), 8, 8, 64)
    g, q = skull(k, (0, 9.6, -23), "mild")
    k.box(q, (-4, 4.6, -2.6), (8, 2, 7), mat=ring, rot=(-6, 0, 0), pivot=(0, 4, 0)); k.box(q, (-2.5, 6, -1.4), (5, 1, 5), mat=ring, rot=(-6, 0, 0), pivot=(0, 4, 0))
    ear(k, q, (4.8, 3.4, 2.6), 3, 5, 56)
    k.finish(glow=True); grain("kit_home_glypto")


def kit_home_critter():
    """A little fox of a burrower: a neat body on a deep pale bib, a big head with great leaf ears, and a brush of a tail."""
    k = Kit("home_critter", hide("saddle", "fur", 0.22, 6))
    z = 6
    for i, (name, w, d) in enumerate((("tail1", 4, 6), ("tail2", 7, 7), ("tail3", 6, 7))):
        g = k.group(name, (0, 5, z + d / 2)); k.box(g, (-w / 2, -w / 2, -d / 2), (w, w, d)); q = k.bone(name + "x", g)
        if i: k.box(q, (-w / 2 + 1, -w / 2 - 1, -d / 2 + 0.5), (w - 2, w + 2, d - 1.5)); k.box(q, (-w / 2 - 1, -w / 2 + 1, -d / 2 + 0.3), (w + 2, w - 2, d - 1))
        if i == 2:                                                       # the brush ends in pale locks round the tip
            for n in range(4): k.plane(k.bone(f"tuft{n}", q, rot=(0, 0, n * 90)), (-3.5, 3.2, 1), (7, 0, 7), ["wwwwwww", "wgwwwgw", "wwwgwww", "gwwgwwg", "gwg.gwg", ".w...w.", ".g....."], FR, rot=(12, 0, 0), pivot=(0, 3, 1))
        z += d
    g = k.group("hips", (0, 5, 3))
    k.box(g, (-3, -2, -3), (6, 6, 4)); k.box(g, (-3.5, -3, -0.5), (7, 8, 4)); q = k.bone("hipx", g)
    mirror(k, q, (2.6, -3.8, -1.6), (2, 7, 6), rot=(-8, 0, 7), pivot=(4, 0, 0))
    g = k.group("chest", (0, 6, -3))
    k.box(g, (-3.5, -3.6, -3), (7, 8, 6)); q = k.bone("chestx", g)
    k.box(q, (-2.5, 2.8, -3.2), (5, 3, 6), rot=(12, 0, 0), pivot=(0, 4, 0))
    k.box(q, (-2.5, -4.6, -4.6), (5, 8, 4), "belly", rot=(-10, 0, 0), pivot=(0, 0, -3))                    # the bib
    k.plane(q, (-3.5, -7, -4.9), (7, 5, 0), ["wwwwwww", "wgwwwgw", "gwwgwwg", ".gwwwg.", "..g.g.."], FR, rot=(-10, 0, 0), pivot=(0, 0, -3))
    g = k.group("neck", (0, 7, -6.8))
    k.box(g, (-3, -3, -1.5), (6, 7, 3)); q = k.bone("neckx", g)
    for s in (1, -1): mane(k, q, (s * 3.8, 3, -2), 7, 8, 74 + s, True, rot=(0, -s * 16, s * 12), pivot=(s * 4, 3, 0))
    g, q = skull(k, (0, 8.5, -10), "mild")
    ear(k, q, (3.8, 4.4, 1.4), 5, 10, 22)
    k.finish(glow=True); grain("kit_home_critter")


def kit_home_tallneck():
    """A tall browser: the shoulder far above the rump, a neck that springs from it in a long taper with a standing mane, a
    small deep-faced head, knobbed horns, and a tasselled tail."""
    k = Kit("home_tallneck", hide("patches", "fur", 0.2, 4))
    t = tails(k, ((4, 4, 7), (3, 3, 7), (2, 2, 8)), 9, 18)
    q = k.bone("tassel", t[2])
    for a in (0, 90): k.plane(q, (0, -5, 0), (0, 10, 13), quills(13, 10, [(0, 5, 22, 11, 4, -20), (1, 5, 0, 13, 4, 0), (0, 5, -22, 11, 4, 20)], tip="e", at=0.45), FR, rot=(0, 0, a) if a else None, pivot=(0, 0, 0) if a else None)
    g = k.group("hips", (0, 11, 9))
    k.box(g, (-5.5, -5, -9), (11, 11, 10)); k.box(g, (-5, -5.6, 0), (10, 11, 9)); q = k.bone("hipx", g)
    k.box(q, (-3.5, 3.6, -9), (7, 4, 17), rot=(11, 0, 0), pivot=(0, 6, -9)); mirror(k, q, (4, -6.4, -2), (3, 11, 9), rot=(-10, 0, 6), pivot=(5, 0, 2))
    g = k.group("chest", (0, 12, -7.5))
    k.box(g, (-6, -8, -8), (12, 15, 12)); k.box(g, (-5.5, -6, 3), (11, 12, 6)); q = k.bone("chestx", g)
    k.box(q, (-4, 5.6, -8), (8, 6, 12), rot=(14, 0, 0), pivot=(0, 6, -4)); mirror(k, q, (4.8, -6, -7), (3, 14, 9), rot=(8, 0, 9), pivot=(5, 4, -3))
    k.box(q, (-3.5, -9.4, -8.6), (7, 8, 7), "belly", rot=(-14, 0, 0), pivot=(0, -4, -7))
    g = k.group("neck", (0, 24, -18))
    k.box(g, (-2.5, -3.5, -13), (5, 7, 26)); q = k.bone("neckx", g)
    k.box(q, (-3, -4.4, -2), (6, 8, 14)); k.box(q, (-3.5, -5.4, 4), (7, 10, 11)); k.box(q, (-4.2, -6.2, 9), (8, 11, 8), rot=(-8, 0, 0), pivot=(0, 0, 12)); k.box(q, (-1.5, -4.3, -13), (3, 2, 10), "belly")
    sheet(k, q, 0, 3, -13, 30, 8, [(i * 3.4, 0, 62, 7 - 0.2 * i, 4, -20) for i in range(8)], tip="e", at=0.6)
    g, q = skull(k, (0, 36, -28), "grazer")
    for s in (1, -1):
        h = k.bone("knob" + "lr"[s > 0], q, pivot=(s * 2, 4, 2), rot=(24, 0, -s * 10))
        k.box(h, (s * 2 - 1, 3.6, 1), (2, 5, 2)); k.box(h, (s * 2 - 1.5, 8, 0.5), (3, 2, 3), "dark")
    ear(k, q, (3.4, 2.6, 3), 4, 8, 72)
    k.finish(glow=True); grain("kit_home_tallneck")


ALL = [mouth_basic, mouth_fangs, mouth_grazer, eyes_basic, leg_fast, leg_padded, detail_horns, brow_ridges, back_ridge, head_cowl,
       tail_blade, kit_home_stalker, kit_home_newt, kit_home_glypto, kit_home_critter, kit_home_tallneck]

if __name__ == "__main__":
    import fine_mouths, fine_soft_mouths, fine_eyes, fine_legs, fine_crests, fine_bodies_big, fine_bodies_long, fine_bodies_small, fine_bodies_insect, fine_sea, fine_faces, fine_jaws  # noqa: E401
    wanted = sys.argv[1:]
    for part in ALL + [p for m in (fine_mouths, fine_soft_mouths, fine_eyes, fine_legs, fine_crests, fine_bodies_big, fine_bodies_long, fine_bodies_small, fine_bodies_insect, fine_sea, fine_faces, fine_jaws) for p in m.ALL]:
        if not wanted or part.__name__ in wanted:
            part()
