"""Parts that Minecraft's own animals and monsters are known by, drawn from scratch in the finer art, one to a mob.

How each stands and moves is in core/look/MobPieces.java. Unless its text says otherwise a piece is drawn as it stands on the back: +Y out of
the hide, -Z toward the head, the origin on the skin, and its root sinks in under it.

Usage: python3 tools/art/redesign/fine_mobs.py [part ...]   (from the repository root)
"""
from fine import *  # noqa: F401,F403
import fine_wings as fw  # noqa: E402

SOOT = ((0x6A, 0x66, 0x6C), (0x4C, 0x48, 0x50), (0x36, 0x33, 0x3B), (0x25, 0x23, 0x2A), (0x16, 0x14, 0x1A))
GOLD = ((0xFF, 0xF2, 0xA0), (0xFF, 0xCE, 0x48), (0xEE, 0x98, 0x22), (0xB8, 0x5C, 0x14), (0x78, 0x34, 0x10))
CAP = ((0xF0, 0x5A, 0x46), (0xD8, 0x32, 0x2C), (0xB2, 0x20, 0x24), (0x86, 0x14, 0x20), (0x58, 0x0C, 0x18))


def fine_part(s, slot, reach, seg, angle, mirror, view="body", glow=False, min_w=32):
    s.check(); finish(s.p, slot, reach, "mobs", seg, angle, mirror, view=view, glow=glow, min_w=min_w); grain(s.p.name)


# ------------------------------------------------------------------------------------------------ wither

def wither_heads():
    """The wither's side heads: a sooty skull on a neck of bare bones that comes out of the shoulder, looks about, and snaps. Drawn upright: +X out
    to the side, +Y up, -Z ahead."""
    s = Sculpt("wither_heads", limb("scales", 51))

    def bone(c): return ramp(SOOT, c.tone + 0.6 * (hash2(fl(c.x), fl(c.y), fl(c.z), 3) < 0.14) - 0.3)

    def spine(c): return ramp(SOOT, c.tone - (0.9 if c.n[1] > 0.5 or c.fy == 0 else 0))
    s.box("socket", (-3.5, -3, -3.5), (7, 4, 7)); s.box("socket", (-2.5, 0.6, -2.5), (5, 2, 5), rot=(0, 0, -20), pivot=(0, 0, 0))
    b, y = "socket", 0.0
    for i, (l, w, r) in enumerate(((5, 4, (20, 0, -58)), (4, 4, (6, 0, 26)), (4, 3, (-6, 0, 20)), (4, 3, (-14, 0, 10)))):
        b = s.bone(f"neck{i}", b, pivot=(0, y, 0), rot=r)
        s.box(b, (-w / 2, y, -w / 2), (w, l, w), mat=spine); s.box(b, (-0.5, y + 1, w / 2 - 0.4), (1, 2, 3), mat=spine, rot=(-24, 0, 0), pivot=(0, y + 2, w / 2))
        s.box(b, (-w / 2 - 1, y + 1.2, -w / 2 + 0.6), (w + 2, 1, w - 1), mat=spine); y += l - 0.2
    h = s.bone("skull", b, pivot=(0, y, 0), rot=(-8, 0, 0)); o = y - 1

    def face(c):
        if c.n[2] < -0.5:                                                    # the hollows of the face, on the front of the brain case
            u = abs(c.x); v = c.y - o
            if 1 <= u < 4 and 2 <= v < 5 - (u < 2): return ramp(SOOT, 4)
        return bone(c)
    s.box(h, (-5, o + 1.6, -5), (10, 7, 9), mat=face); s.box(h, (-4, o + 8, -4), (8, 1, 7), mat=bone)
    s.box(h, (-3.5, o + 0.4, 1), (7, 3, 4), mat=bone)
    for x in (1, -1):
        s.box(h, (x * 2.9 - 2.5, o + 5.4, -6.4), (5, 2, 3), mat=bone, rot=(6, 0, x * 14), pivot=(x * 1, o + 6, -5))    # brow, frowning
        s.box(h, (x * 4.6 - 1, o + 1, -5.6), (2, 3, 6), mat=bone)                                                      # cheekbone
        s.box(h, (x * 2.6 - 1, o + 3.4, -5.5), (2, 2, 1), mat=lambda c: ("glow", max(0, c.tone - 1.6), D, 255))        # an ember in the eye
    s.box(h, (-2.5, o + 1, -8.6), (5, 4, 5), mat=lambda c: ramp(SOOT, 4) if c.n[2] < -0.5 and c.fy in (0, 1) and c.fx in (1, 3) else bone(c))
    teeth = lambda c: ramp(BONE, 1.2 + c.tone * 0.4) if c.fx % 2 == 0 else ramp(SOOT, 4)
    s.box(h, (-2.3, o - 0.4, -8.4), (5, 2, 5), mat=lambda c: teeth(c) if abs(c.n[1]) < 0.5 else ramp(SOOT, 4))
    j = s.bone("jaw", h, pivot=(0, o + 1, 1), rot=(-16, 0, 0))
    s.box(j, (-3, o - 2.2, -8), (6, 2, 9), mat=bone); s.box(j, (-2.6, o - 0.8, -7.8), (5, 1, 6), mat=lambda c: teeth(c) if abs(c.n[1]) < 0.5 else ramp(SOOT, 4))
    for x in (1, -1): s.box(j, (x * 3.4 - 1, o - 1.6, -2.2), (2, 4, 3), mat=bone)
    fine_part(s, "DETAIL", 0.6, 0.72, 58, True, glow=True, min_w=64)


# ------------------------------------------------------------------------------------------------ blaze

def blaze_rods():
    """One of a blaze's rods, drawn standing on its own middle: a slim burning quill, white hot at its thick end and cooling to a dark red point. The
    game hangs a mane of them round the body."""
    s = Sculpt("blaze_rods", limb("smooth", 52)); b = s.bone("rod")

    def hot(c):
        k = (c.y + 9) / 20; fleck = 0.7 * (hash2(fl(c.x), fl(c.y) // 2, fl(c.z), 5) - 0.5)
        t = 0.2 + 3.6 * max(0, k - 0.12) + fleck + (0.6 if c.fx == 0 and abs(c.n[1]) < 0.5 else 0)
        return ("lit", GOLD[int(max(0, min(4, t)))], int(255 - 150 * max(0, min(1, k))))
    for y, l, w in ((-9, 2, 2), (-7.4, 7, 3), (-0.6, 7, 2), (6, 5, 1)): s.box(b, (-w / 2, y, -w / 2), (w, l, w), mat=hot)
    fine_part(s, "DETAIL", 0.6, 0.8, 0, False, glow=True)


# ------------------------------------------------------------------------------------------------ mooshroom

def mooshroom_caps():
    """A mooshroom's mushrooms: three toadstools on fat stems, one great, one middling and one small, that lean apart from one root. Red with pale
    warts and frilled underneath, whatever the coat."""
    s = Sculpt("mooshroom_caps", limb("fur", 53))
    s.box("socket", (-4, -2, -4), (8, 3, 9))

    def stem(c): return (c.tone * 0.7 + (0.8 if c.fx % 2 else 0) * (c.down > 0.3), A)

    def cap(cx, cz, R, seed):
        warts = [(math.cos(a) * R * d, math.sin(a) * R * d, r) for a, d, r in ((0.5, 0.45, 1.7), (2.4, 0.55, 1.4), (4.3, 0.5, 1.7), (5.6, 0.95, 1.3), (1.5, 1.0, 1.3), (3.4, 1.0, 1.4))]

        def m(c):
            if c.n[1] < -0.5:
                return (1.2 + 1.6 * (int(math.atan2(c.z - cz, c.x - cx) * 5 + 40) % 2), A)          # gills
            x, z = c.x - cx, c.z - cz
            if any(math.hypot(x - a, z - q) < r for a, q, r in warts) and (c.n[1] > 0.5 or c.fy < c.fh - 1): return (c.tone * 0.5, A)
            return ramp(CAP, c.tone * 0.9 - (0.7 if c.n[1] > 0.5 and math.hypot(x + 1.5, z + 1.5) < R * 0.5 else 0) + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0))
        return m
    for i, (x, z, w, l, R, tilt) in enumerate(((0, 1, 4, 7, 7, (6, 0, 4)), (-3, -3.4, 3, 5, 4.5, (-20, 0, 20)), (3.4, -2.6, 2, 4, 3, (-14, 0, -28)))):
        b = s.bone(f"stem{i}", "socket", pivot=(x, 0, z), rot=tilt)
        s.box(b, (x - w / 2 - 0.5, -1, z - w / 2 - 0.5), (w + 1, 3, w + 1), mat=stem); s.box(b, (x - w / 2, 0, z - w / 2), (w, l, w), mat=stem)
        c = s.bone(f"cap{i}", b, pivot=(x, l, z)); m = cap(x, z, R, i); d = int(2 * R)
        s.box(c, (x - R, l - 0.6, z - R + 1.5), (d, 2 + (i == 0), d - 3), mat=m); s.box(c, (x - R + 1.5, l - 0.57, z - R), (d - 3, 2 + (i == 0), d), mat=m)
        t = l + 1.3 + (i == 0); s.box(c, (x - R + 1.6, t, z - R + 1.6), (d - 3, 2, d - 3), mat=m)
        if i < 2: s.box(c, (x - R + 3, t + 1.9, z - R + 3), (d - 6, 1, d - 6), mat=m)
    fine_part(s, "DETAIL", 0.5, 0.5, 14, False, min_w=64)


# ------------------------------------------------------------------------------------------------ guardian

def guardian_spikes():
    """One of a guardian's spikes: a cone in rings of colour from a puckered collar of hide. The game sets them round the body, and they draw in
    and shoot out."""
    s = Sculpt("guardian_spikes", limb("scales", 54)); s.bone("collar"); b = s.bone("spike")
    s.box("collar", (-3.5, -2, -3.5), (7, 3, 7)); s.box("collar", (-2.5, 0.6, -2.5), (5, 1, 5), "mark")

    def rings(c):
        if c.y > 11.4: return ramp(BONE, c.tone * 0.6)
        return (c.tone + (0.9 if fl(c.y) % 4 == 3 else -0.4 if fl(c.y) % 4 == 0 else 0) - 0.4, D)
    for y, l, w in ((-1, 6, 4), (4.6, 5, 3), (9.2, 3, 2), (12, 3, 1)): s.box(b, (-w / 2, y, -w / 2), (w, l, w), mat=rings)
    fine_part(s, "DETAIL", 0.5, 0.5, 0, False)


# ------------------------------------------------------------------------------------------------ creeper

def creeper_fuse():
    """A creeper's fuse: a swelling of the hide that has slumped into a long sad face. The brow, the bridge and the cheeks are folds that stand up round
    real hollows, and heavy lids hang half over them until it is roused, when it swells, the lids lift and light comes up from inside. Drawn standing in
    front of the hide it is on: -Z out of it, +Y up."""
    s = Sculpt("creeper_fuse", limb("smooth", 55)); s.bone("root"); s.bone("sac"); s.bone("lids"); s.bone("light")

    def skin(c):
        h = hash2(fl(c.x + 20) // 2, fl(c.y + 20) // 2, fl(c.z + 20) // 2, 55); r = math.hypot(c.x, c.y) / 8
        return (min(4, c.tone + (0.7 if h < 0.18 else 0)), A if h > 0.88 and r > 0.9 else B)

    def fold(c):                                                           # its underside and its foot lie in shadow
        return (max(0, skin(c)[0] + (0.4 if c.n[1] > 0.5 else -0.7 if c.n[1] < -0.5 or c.fy == 0 else 0)), B)

    def floor(c):                                                          # the hide goes down into the dark
        if c.n[2] > -0.5: return skin(c)
        x, y = abs(c.x), c.y
        if 1.6 <= x < 4.4 and 1.4 <= y < 4 or x < 3.4 and -5.4 <= y < -1.8: return ramp(DARK, 4)
        return (0.1, B)
    for i, (w, h, z) in enumerate(((15, 15, -0.5), (18, 10, -0.44), (10, 20, -0.3))): s.box("root", (-w / 2, -h / 2 + 0.01 * i, z), (w, h, 4), mat=skin)
    s.box("sac", (-7, -7.4, -1.3), (14, 14, 4), mat=skin); s.box("sac", (-5.4, -7, -1.9), (11, 13, 4), mat=floor)
    for x in (1, -1):
        k = dict(mat=fold)
        s.box("sac", (min(x * 0.6, x * 6.8), 4, -3.7), (6, 3, 5), rot=(0, 0, -x * 13), pivot=(0, 5, 0), **k)                                 # brow, falling away outward
        s.box("sac", (min(x * 4.8, x * 7.6), -1.6, -2.9), (3, 6, 4), rot=(0, 0, -x * 6), pivot=(x * 6, 0, 0), **k)                          # temple
        s.box("sac", (min(x * 1.5, x * 6.5), -1.6, -3.2), (5, 2, 4), rot=(0, 0, -x * 14), pivot=(x * 1.5, 0, 0), **k)                        # cheek under the eye
        s.box("sac", (min(x * 4, x * 7), -7.6, -2.7), (3, 6, 4), rot=(0, 0, x * 5), pivot=(x * 5, -3, 0), **k)                               # jowl
        s.box("lids", (min(x * 1.2, x * 5.2), 2.1, -2.7), (4, 3, 2), rot=(0, 0, -x * 16), pivot=(x * 1.2, 3, 0), mat=skin)
    s.box("sac", (-1.5, -1, -3.5), (3, 6, 5), mat=fold); s.box("sac", (-1.5, -7.8, -2.9), (3, 4, 4), mat=fold); s.box("sac", (-5, -8.6, -2.4), (10, 2, 4), mat=fold)
    s.box("lids", (-3.8, -3.4, -2.6), (8, 2, 2), mat=skin)

    def glow(c):
        if c.n[2] > -0.5: return None
        x, y = abs(c.x), c.y
        return ("lit", (255, 255, 235), 255) if 1.4 <= x < 5 and 0.6 <= y < 4.4 or 1.4 <= x < 4.2 and -7 <= y < -1 or x < 1.5 and -4 <= y < -1 else None
    s.box("light", (-5.4, -7, -1.85), (11, 13, 1), mat=glow)
    fine_part(s, "DETAIL", 0.35, 0.46, 82, True, view="side", glow=True, min_w=64)


# ------------------------------------------------------------------------------------------------ bee

def bee_stinger():
    """A bee's abdomen at the end of the tail: fat, furred, banded, drawn to a point, and out of it a long barbed sting. A tail end: -Z runs back."""
    s = Sculpt("bee_stinger", limb("fur", 56)); s.bone("tail_end")

    def band(c):
        k = fl((c.z + 40) / 4) % 2
        return (c.tone * 0.8 + fur(c, 5) + (0.6 if k else 0), D if k else B)
    s.box("tail_end", (-2, -2, -4), (4, 4, 6)); b = s.bone("sting0", "tail_end", pivot=(0, 0, -3), rot=(-10, 0, 0))
    for z, l, w, h in ((-6, 5, 6, 6), (-9, 4, 9, 9), (-12, 4, 12, 11), (-18, 7, 13, 12), (-21, 4, 11, 10)): s.box(b, (-w / 2, -h / 2, z), (w, h, l), mat=band)
    s.box(b, (-5.5, -7, -17), (11, 14, 5), mat=band); s.box(b, (-7.4, -4.5, -16.8), (15, 9, 5), mat=band)
    c = s.bone("sting1", b, pivot=(0, 0, -20), rot=(-16, 0, 0)); s.box(c, (-4, -4, -23.6), (8, 8, 4), mat=band); s.box(c, (-2.5, -2.5, -26), (5, 5, 4), mat=band)
    d = s.bone("sting2", c, pivot=(0, 0, -25), rot=(-12, 0, 0)); dart = lambda c: ramp(SOOT, c.tone - 0.2)
    s.box(d, (-1.5, -1.5, -31), (3, 3, 6), mat=dart); s.box(d, (-1, -1, -37), (2, 2, 7), mat=dart); s.box(d, (-0.5, -0.5, -42), (1, 1, 6), mat=lambda c: ramp(BONE, c.tone * 0.5))
    for x in (1, -1): s.box(d, (x * 1.4 - 0.5, -0.5, -37), (1, 1, 4), mat=dart, rot=(0, -x * 26, 0), pivot=(x * 1, 0, -37))
    fine_part(s, "DETAIL", 0.7, 0, 0, False, view="rear", min_w=64)


# ------------------------------------------------------------------------------------------------ fox

def fox_brush():
    """A fox's brush: a slim root that fills out to a great soft bolster and closes to a pale point, carried in one long curve. A tail end: -Z runs back."""
    s = Sculpt("fox_brush", limb("fur", 57)); s.bone("tail_end"); b, z = "tail_end", 0.0

    def coat(i):
        def m(c):
            jag = 2.4 * hash2(fl(c.x if abs(c.n[0]) < 0.5 else c.y), 8, 3) + (hash2(fl(c.x) + fl(c.y), 4) > 0.5)
            pale = i == 4 or i == 3 and c.z < -22 + jag * 1.4
            t = c.tone + fur(c, i) * 1.4
            return (t * 0.7, A) if pale else (t + (0.7 if c.n[1] < -0.5 else 0), B)
        return m
    s.box("tail_end", (-2, -2, -2), (4, 4, 4))
    for i, (l, w, h, rx) in enumerate(((5, 5, 5, -18), (5, 8, 8, -16), (8, 12, 12, -4), (7, 10, 10, 18), (5, 7, 7, 18))):
        b = s.bone(f"brush{i}", b, pivot=(0, 0, z), rot=(rx, 0, 0)); m = coat(i)
        s.box(b, (-w / 2, -h / 2, z - l), (w, h, l + 1), mat=m)
        if i in (1, 2, 3): s.box(b, (-w / 2 + 1.5, -h / 2 - 1, z - l + 0.5), (w - 3, h + 2, l), mat=m); s.box(b, (-w / 2 - 1, -h / 2 + 1.5, z - l + 0.6), (w + 2, h - 3, l), mat=m)
        z -= l
    s.box(b, (-2.5, -2.6, z - 2), (5, 5, 4), mat=coat(4)); s.box(b, (-1, -1.2, z - 5), (2, 2, 4), mat=coat(4))
    fine_part(s, "DETAIL", 0.7, 0, 0, False, view="rear", min_w=64)


# ------------------------------------------------------------------------------------------------ phantom

def phantom_wings():
    """A phantom's wings: a long night-dark sail cut into overlapping blades, each stretched on one bare rib and narrowing to a ghostly point, behind a
    forearm of two bare bones. Its blades close on each other like a bird's, so folded it lies along the side as one dark sheet of ribs."""
    s = Sculpt("phantom_wings", limb("smooth", 58, 0)); s.p.tight = True
    elbow, wrist, tip = (13, 5.5), (29, -3), (40, -1)
    s.bone("wing_arm"); s.bone("wing_fore", "wing_arm", (elbow[0], 0, elbow[1])); s.bone("wing_hand", "wing_fore", (wrist[0], 0, wrist[1]))

    def bony(c): return ramp(BONE, min(4, c.tone * 0.8 + 0.2 + (0.8 if c.n[1] > 0.5 and c.fy == c.fh - 1 else 0) + (0.7 if hash2(fl(c.x) // 2, fl(c.z), 9) < 0.12 else 0)))

    def blade(bone, x, z, back, w, L, y, seed):
        """One blade from (x, z), `back` degrees round from straight out: it swells, then narrows in steps to a point, with its rib on top."""
        def veil(c):
            u = (c.z - z) / L; off = abs(c.lx - x)
            if u > 0.87 + 0.04 * (off < 1): return (2.6 - 1.4 * (u > 0.93), D)
            if abs(c.n[1]) < 0.5: return (3.0, B)
            t = 1.3 + 1.1 * u + (0.6 if c.lx < x else 0) + (0.5 if c.n[1] < -0.5 else 0)
            return (t + (0.6 if (fl(c.z - z) + fl(off)) % 7 == 0 and off > 1 else 0), B)

        def rib(c): return ramp(BONE, 0.7 + 1.4 * (c.z - z) / L + (0.7 if fl(c.z - z) % 6 == 0 else 0) + (0.8 if abs(c.n[0]) > 0.5 else 0))
        k = dict(rot=(0, 90 - back, 0), pivot=(x, 0, z)); cut = [0, 0.6, 0.77, 0.9, 1.0]
        for i, ww in enumerate((w, w - 3, w - 6, w - 8)):
            a, e = round(L * cut[i]), round(L * cut[i + 1]); s.box(bone, (x - ww / 2 + 0.3 * i, y + 0.01 * i, z + a), (ww, 1, e - a), mat=veil, **k)
        s.box(bone, (x - 0.5, y - 0.45, z), (1, 2, round(L * 0.8)), mat=rib, **k)

    s.bone("wing_tuft", "wing_arm", (6, 0, 3))
    for j, (dx, b, L) in enumerate(((-4, 97, 19), (1.5, 94, 22))): blade("wing_tuft", 6 + dx, 3, b, 10, L, -0.5 - 0.4 * j, j)
    for n, x, z, sub in (("wing_fan_1", 15, 4, ((-2, 95, 26), (3.6, 91, 30))), ("wing_fan_2", 23.5, 0, ((-1.5, 88, 33), (3.6, 83, 36)))):
        s.bone(n, "wing_fore", (x, 0, z))
        for j, (dx, b, L) in enumerate(sub): blade(n, x + dx, z - dx * 0.5, b, 10, L, -0.5 - 0.4 * j, j + 2)
    for i, (x, b, L) in enumerate(((30, 77, 38), (32.5, 62, 40), (35, 46, 41), (37.5, 30, 42), (39, 14, 42))):
        n = f"wing_quill_{i + 1}"; s.bone(n, "wing_hand", (x, 0, -2)); blade(n, x, -2, b, 10, L, -0.6 - 0.35 * (i % 2), i)

    s.box("wing_arm", (-4, -3, -3.5), (7, 6, 8)); fw.taper(s, "wing_arm", (0, 0), elbow, [(0.05, 0.6, 6, 5), (0.45, 0.95, 5, 4)])
    s.box("wing_fore", (elbow[0] - 2, -2, elbow[1] - 2), (4, 4, 4))
    k = math.dist(elbow, wrist); ox, oz = (elbow[1] - wrist[1]) / k, (wrist[0] - elbow[0]) / k
    for o, w in ((-1.8, 3), (1.6, 2)): fw.run(s, "wing_fore", (elbow[0] + ox * o, elbow[1] + oz * o), (wrist[0] + ox * o * 0.7, wrist[1] + oz * o * 0.7), w, w, mat=bony, y=0.5)
    s.box("wing_hand", (wrist[0] - 2, -2, wrist[1] - 2), (4, 4, 4), mat=bony); fw.run(s, "wing_hand", wrist, tip, 3, 3, mat=bony)
    fw.claw(s, "wing_hand", (wrist[0] + 1, wrist[1] - 1), 62, 7, 2)
    fine_part(s, "WING", 0.75, 0.62, 40, True, view="top", min_w=256)


ALL = [wither_heads, blaze_rods, mooshroom_caps, guardian_spikes, creeper_fuse, bee_stinger, fox_brush, phantom_wings]

if __name__ == "__main__":
    want = set(sys.argv[1:])
    for f in ALL:
        if not want or f.__name__ in want: f()
