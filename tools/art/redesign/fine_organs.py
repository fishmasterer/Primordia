"""The organs that hold a power, drawn in the finer art: swellings of the creature's own hide with a thin skin over what fills them, where the older
ones were gadgets set on the back. The hide climbs up their sides and sinks into the body all round.

Bones say what moves (core/look/OrganMotion): fill0, fill1 ... swell before the blow, rise ... stand up, lid ...l and ...r open, spout ... kick
back, feel ... bend to their twin. Measures are the sheet's own pixels, one and a half to a model pixel; -Z is the front.
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from fine import B, A, D, Sculpt, limb, ramp, hash2, grain, finish, fl, DARK, GUM, BONE  # noqa: E402

ACID = ((0xEC, 0xFF, 0x9A), (0xC2, 0xF0, 0x4E), (0x8E, 0xC8, 0x30), (0x5C, 0x92, 0x26), (0x38, 0x62, 0x20))
VOLT = ((0xF0, 0xFF, 0xFF), (0xA8, 0xF0, 0xFF), (0x58, 0xC8, 0xEE), (0x2E, 0x84, 0xB8), (0x1C, 0x4C, 0x78))
WARP = ((0xFF, 0xE0, 0xFF), (0xE8, 0x9A, 0xFF), (0xB4, 0x52, 0xE6), (0x74, 0x2C, 0xA8), (0x40, 0x18, 0x66))
HEAT = ((0xFF, 0xFB, 0xDC), (0xFF, 0xD8, 0x7A), (0xFF, 0x98, 0x3E), (0xD8, 0x4A, 0x28), (0x86, 0x22, 0x20))
SPARK = ((0xFF, 0xFB, 0xD8), (0xFF, 0xEE, 0x8A), (0xF2, 0xC8, 0x3E), (0xC0, 0x8A, 0x22), (0x7E, 0x54, 0x18))
SOUL = ((0xE4, 0xFF, 0xFF), (0x96, 0xF2, 0xF0), (0x4A, 0xC4, 0xCC), (0x24, 0x7C, 0x90), (0x16, 0x44, 0x58))


def blob(s, bone, at, size, tag="skin", mat=None, rot=None, pivot=None):
    """A rounded lump about the middle `at`: three boxes, each long in one way and cut back in the others, so no corner of a cube is left."""
    x, y, z = at; w, h, d = size
    for i, (kw, kh, kd) in enumerate(((1, 0.62, 0.7), (0.7, 1, 0.66), (0.66, 0.66, 1), (0.86, 0.82, 0.84))):
        a, b, c = max(1, round(w * kw)), max(1, round(h * kh)), max(1, round(d * kd))
        s.box(bone, (x - a / 2 + 0.013 * i, y - b / 2 + 0.017 * i, z - c / 2 + 0.011 * i), (a, b, c), tag, rot=rot, pivot=pivot or at, mat=mat)


def bag(colours, low, high, at=0.45, veins=0.16, lit=70, seed=0):
    """The skin of a bag that stands from height `low` to `high`: hide up to a ragged line, a thin shining skin above it with veins of hide running up."""
    def m(c):
        u = (c.y - low) / (high - low); a = math.atan2(c.x, c.z + 0.01); n = hash2(fl(a * 2.4), seed)
        line = at + 0.08 + (n - 0.5) * 0.44
        if u < line - 0.12: return (c.tone, B)
        if u < line: return (3.0, B)
        vein = abs(math.sin(a * 2.5 + seed + math.sin(c.y * 0.8) * 0.5)) < veins * (1.5 - u)
        if vein: return ("fix", colours[4])
        t = 3.3 - 2.6 * (u - line) / max(0.2, 1 - line) + (0.6 if hash2(fl(c.x), fl(c.y), fl(c.z), seed) < 0.12 else 0)
        i = max(0, min(4, int(round(t))))
        return ("lit", colours[i], int(lit * (1 - 0.2 * i))) if i < 3 else ("fix", colours[i])
    return m


def skirt(s, w, d, up=1):
    """The hide swells before the organ begins: a low rounded rise, sunk well into the back."""
    s.box("socket", (-w / 2, -3, -d / 2 + 1), (w, 3 + up, d - 2)); s.box("socket", (-w / 2 + 1, -3.02, -d / 2), (w - 2, 3 + up, d))
    s.box("socket", (-w / 2 - 1, -3.04, -d / 2 + 2), (w + 2, 2 + up, d - 4))


def acid_sac():
    """Three blisters of acid that push up through the back, the great one behind, with a puckered vent of flesh before them that spits."""
    s = Sculpt("acid_sac", limb("smooth", 101, 0)); skirt(s, 11, 14)
    f = s.bone("fill1", "socket", pivot=(0, -1, 2.5)); blob(s, f, (0, 3.4, 2.5), (10, 10, 10), mat=bag(ACID, -1, 8.6, 0.38, seed=1))
    for x, n in ((1, "fill0"),):
        f = s.bone(n, "socket", pivot=(x * 3.4, -1, -3)); blob(s, f, (x * 3.6, 1.8, -2.6), (6, 6, 6), mat=bag(ACID, -1, 5, 0.42, seed=3))
    f = s.bone("fill2", "socket", pivot=(-3.2, -1, -3)); blob(s, f, (-3.6, 1.2, -1.8), (5, 5, 6), mat=bag(ACID, -1, 4, 0.42, seed=5))
    b = s.bone("spout0", "socket", pivot=(0, 0, -4), rot=(0, 0, 0)); s.box(b, (-2, -1.4, -7.6), (4, 4, 5), rot=(24, 0, 0), pivot=(0, 0, -4))
    b = s.bone("spout1", b, pivot=(0, 2, -7), rot=(34, 0, 0))
    lip = lambda c: ramp(DARK, 4) if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else (c.tone - 0.3, D)
    s.box(b, (-1.5, 0.2, -9.6), (3, 3, 4)); s.box(b, (-2, -0.3, -10.6), (4, 4, 2), mat=lip)
    finish(s.p, "DETAIL", 0.45, "ranged", 0.62, 0, False, min_w=64, glow=True); grain("acid_sac")


def stun_gland():
    """An electric ray's two organs: long bean-shaped lobes either side of the spine, the hide drawn thin over a honeycomb of cells that light."""
    s = Sculpt("stun_gland", limb("smooth", 102, 0)); skirt(s, 12, 15, 0)

    def cells(c):
        top = c.n[1] > 0.5; u, v = (c.x, c.z) if top else (c.z if abs(c.n[0]) > 0.5 else c.x, c.y)
        if not top and c.y < 1.5 + hash2(fl(u), 7) * 1.4: return (c.tone, B)
        r = fl(v / 3); a = fl(u + (r % 2) * 1.5) % 3; b = fl(v) % 3
        if a == 0 and b != 0 or b == 0: return (2.2 if top else 2.8, B)
        k = hash2(fl((u + (r % 2) * 1.5) / 3), r, 3)
        return ("lit", VOLT[1 if k < 0.2 else 2 if k < 0.5 else 3], 70 if k < 0.5 else 30)
    for i, x in enumerate((1, -1)):
        f = s.bone(f"fill{i}", "socket", pivot=(x * 3.4, -1, 0)); turn = (0, x * 8, -x * 12)
        for w, h, d, y in ((6, 4, 10, 0.4), (4, 5, 12, 0.41), (5, 5, 8, 0.6)): s.box(f, (x * 3.8 - w / 2, y - 1, -d / 2), (w, h, d), rot=turn, pivot=(x * 3.8, 0, 0), mat=cells)
    s.box("socket", (-1, 0, -7), (2, 3, 13), "mark"); s.box("socket", (-0.5, 2.6, -5.6), (1, 1, 10), "belly")
    for x in (1, -1):
        b, at = "socket", (x * 2, 2, 5.6)
        for j, (l, w, r) in enumerate(((3, 2, 34), (3, 1, 4), (2, 1, -12))):
            b = s.bone(f"feel0{'lr'[x > 0]}_{j}", b, pivot=at, rot=(18 - 26 * j, 0, -x * r)); s.box(b, (at[0] - w / 2, at[1] - 0.3, at[2] - w / 2), (w, l + 1, w), mat=(lambda c: ("lit", VOLT[0 if c.down < .6 else 1], 80)) if j == 2 else None); at = (at[0], at[1] + l, at[2])
    finish(s.p, "DETAIL", 0.45, "ranged", 0.62, 0, False, min_w=64, glow=True); grain("stun_gland")


def warp_gland():
    """A pod of hide split down the middle like a seed, with something that isn't of this world shining in the split, and four curled tendrils."""
    s = Sculpt("warp_gland", limb("smooth", 103, 0)); skirt(s, 10, 14)

    def core(c):
        k = math.sin(c.x * 1.3 + c.z * 0.9) + math.sin(c.y * 1.5 - c.z * 1.1)
        i = 0 if k > 1.3 else 1 if k > 0.2 else 2 if k > -1 else 3
        return ("lit", WARP[i], 110 - 25 * i)
    f = s.bone("fill0", "socket", pivot=(0, -1, 0)); blob(s, f, (0, 2.6, 0), (6, 7, 9), mat=core)
    for x in (1, -1):
        b = s.bone("lid0" + "lr"[x > 0], "socket", pivot=(x * 4, -1, 0))
        edge = lambda c, x=x: ("fix", WARP[3]) if c.x * x < 1.6 and c.y > 3 else (c.tone, B) if c.y < 5.2 else (c.tone - 0.4, D)
        s.box(b, (x * 3.6 - 1.5, -1, -4.5), (3, 6, 9), mat=edge); s.box(b, (x * 3 - 1.5, 3.4, -3.5), (3, 3, 7), mat=edge, rot=(0, 0, x * 22), pivot=(x * 3, 4, 0)); s.box(b, (x * 3.1 - 1.5, -1.1, -5.6), (3, 5, 11), mat=edge)
        for j, z in enumerate((-4.4, 4.4)):
            q, at, d = "socket", (x * 4.4, 0, z), 1 if j else -1
            for i, (l, w, rx, rz) in enumerate(((3, 2, 16, 44), (3, 1, 10, -18), (2, 1, 14, -46), (2, 1, 10, -50))):
                q = s.bone(f"feel{j}{'lr'[x > 0]}_{i}", q, pivot=at, rot=(d * rx, 0, -x * rz)); s.box(q, (at[0] - w / 2, at[1] - 0.3, at[2] - w / 2), (w, l + 1, w), mat=(lambda c: ("lit", WARP[1], 70)) if i == 3 else (lambda c, i=i: (c.tone + 0.2 * i, B if i == 0 else D))); at = (at[0], at[1] + l, at[2])
    finish(s.p, "DETAIL", 0.3, "nether", 0.5, 0, False, min_w=64, glow=True); grain("warp_gland")


def beam_organ():
    """A lamp the body grew: three blisters along the spine fill one after another toward a hooded eye of clear jelly at the front, which the beam leaves by."""
    s = Sculpt("beam_organ", limb("smooth", 104, 0)); skirt(s, 9, 18, 0)
    for i, (z, w, h) in enumerate(((6.2, 4, 4), (2.4, 5, 5), (-1.8, 6, 6))):
        f = s.bone(f"fill{i}", "socket", pivot=(0, -0.6, z)); blob(s, f, (0, h * 0.34, z), (w + 1, h + 1, w), mat=bag(HEAT, -1.4, h * 0.34 + h / 2 + 0.4, 0.44, 0.1, seed=i))
    b = s.bone("spout0", "socket", pivot=(0, 0, -5)); s.box(b, (-3, -3, -8.4), (6, 6, 6)); s.box(b, (-2.5, 0, -9), (5, 5, 6)); s.box(b, (-3.5, -2.6, -7.6), (7, 4, 5))

    def lens(c):
        if c.n[2] > -0.5: return ("fix", HEAT[3])
        r = math.hypot(c.fx + .5 - c.fw / 2, c.fy + .5 - c.fh / 2)
        return ("lit", HEAT[0 if r < 0.8 else 1 if r < 1.7 else 2], 120)
    e = s.bone("fill3", b, pivot=(0, 1.6, -8)); s.box(e, (-2, -0.4, -10), (4, 4, 3), mat=lens); s.box(e, (-1, 0.6, -10.6), (2, 2, 2), mat=lambda c: ("lit", HEAT[0], 120))
    brow = lambda c: (c.tone, D if c.z < -9.4 else B)
    s.box(b, (-2.5, 3.3, -10.6), (5, 1, 7), mat=brow, rot=(-14, 0, 0), pivot=(0, 3, -5)); s.box(b, (-1.5, 4, -9.6), (3, 1, 6), mat=brow, rot=(-14, 0, 0), pivot=(0, 3, -5))       # the hood
    for x in (1, -1): s.box(b, (x * 2.6 - 0.5, -1, -9.8), (1, 4, 4), mat=brow, rot=(0, x * 8, 0), pivot=(x * 2.6, 2, -6))
    s.box(b, (-2, -1.4, -9.6), (4, 1, 4), "belly")
    finish(s.p, "DETAIL", 0.45, "ranged", 0.72, 0, False, min_w=64, glow=True); grain("beam_organ")


def spark_gland():
    """A soft blister of yellow light with two pairs of feelers curling up round it; they bend to each other, and the spark jumps between their beads."""
    s = Sculpt("spark_gland", limb("smooth", 105, 0)); skirt(s, 9, 10)
    f = s.bone("fill0", "socket", pivot=(0, -1, 0)); blob(s, f, (0, 2.6, 0), (7, 8, 7), mat=bag(SPARK, -1.4, 6.6, 0.4, 0.14, seed=2))
    for j, (z, k) in enumerate(((-2.6, 1.0), (3, 0.8))):
        for x in (1, -1):
            b, at = "socket", (x * 3.6, 0, z)
            for i, (l, w, r) in enumerate(((4, 2, 34), (4, 1.0, -8), (3, 1, -30), (2, 2, -26))):
                l = round(l * k) if i < 3 else 2; b = s.bone(f"feel{j}{'lr'[x > 0]}_{i}", b, pivot=at, rot=(-5 if j == 0 else 7, 0, -x * r)); w = int(w)
                s.box(b, (at[0] - w / 2, at[1] - 0.3, at[2] - w / 2), (w, l + (1 if i < 3 else 0), w), mat=(lambda c: ("lit", SPARK[0 if c.down < 0.6 else 1], 110)) if i == 3 else (lambda c, i=i: (c.tone + 0.2, B if i == 0 or i == 1 and c.down > 0.4 else D))); at = (at[0], at[1] + l, at[2])
    finish(s.p, "DETAIL", 0.3, "tail", 0.6, 0, False, min_w=64, glow=True); grain("spark_gland")


def soul_howl():
    """A row of blowholes: five pipes of ringed flesh that lean from the back, tallest in the middle, dark inside with a cold light at the bottom, which
    stretch up and flare as the howl comes."""
    s = Sculpt("soul_howl", limb("smooth", 106, 0)); skirt(s, 12, 13)
    f = s.bone("fill0", "socket", pivot=(0, -1, 1)); blob(s, f, (0, 0.6, 1), (10, 5, 10), mat=lambda c: (c.tone, B))
    for i, (x, z, h, w, rx, rz) in enumerate(((0, -2, 11, 4, 14, 0), (3.6, 0.4, 8, 4, 20, 24), (-3.6, 0.4, 8, 4, 20, -24), (2, 4.4, 6, 3, 36, 12), (-2, 4.4, 6, 3, 36, -12))):
        b = s.bone(f"rise{i}", "socket", pivot=(x, 0, z), rot=(rx, 0, -rz))

        def pipe(c, h=h):
            ring = fl(c.y) % 3 == 0
            return (c.tone + (1 if ring else 0) - 0.3 * c.y / h, B if c.y < h * 0.62 + hash2(c.fx, c.face == "east", 4) * 2 else D)

        def lip(c):
            edge = min(c.fx, c.fy, c.fw - 1 - c.fx, c.fh - 1 - c.fy)
            if c.n[1] > 0.5: return (0.8, D) if edge < 1 else ("lit", SOUL[4], 20) if edge < 2 and c.fw > 5 else ("lit", SOUL[1], 90)
            return (c.tone + (0.8 if c.fy else -0.4), D)
        s.box(b, (x - w / 2 - 0.5, -2.6, z - w / 2 - 0.5), (w + 1, 4 + h // 5, w + 1)); s.box(b, (x - w / 2, 0, z - w / 2), (w, h // 2 + 1, w), mat=pipe)
        q = s.bone(f"spout{i}", b, pivot=(x, h // 2, z), rot=(-12, 0, rz * 0.6)); s.box(q, (x - w / 2 + 0.5, h // 2, z - w / 2 + 0.5), (w - 1, h - h // 2 - 1, w - 1), mat=pipe)
        s.box(q, (x - w / 2, h - 1.4, z - w / 2), (w, 1, w), mat=lip); s.box(q, (x - w / 2 + 0.5, h - 2, z - w / 2 + 0.5), (w - 1, 1, w - 1), mat=lambda c: (1, A))
    finish(s.p, "DETAIL", 0.3, "nether", 0.5, 0, False, min_w=64, glow=True); grain("soul_howl")


ALL = {f.__name__: f for f in (acid_sac, stun_gland, warp_gland, beam_organ, spark_gland, soul_howl)}

if __name__ == "__main__":
    for n in sys.argv[1:] or ALL: ALL[n]()
