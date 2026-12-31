"""The organs that hold a power, drawn in the finer art: small and soft, a thing under the skin more than a thing on it. The hide rises to a low mound,
thins, and shows what fills it. None has a top or a front that it needs, so it looks right on a back, a flank, a throat, a thigh or a tail.

Nothing here is a stack of boxes: a mound is a ring of skin plates that lean in to a small cap (dome), sunk well into the body all round.

Bones say what moves (core/look/OrganMotion): fill0, fill1 ... swell before the blow, rise ... stand up, lid ...l and ...r open, spout ... kick
back, feel ... bend to their twin. Measures are the sheet's own pixels, one and a half to a model pixel; Y is out of the skin and -Z toward the head.
"""
import json
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
import kit  # noqa: E402
from fine import B, D, Sculpt, limb, hash2, grain, finish, DARK  # noqa: E402

# What shows through the skin, lightest first: never as bright as paint, for there is skin over it.
ACID = ((0xD6, 0xD8, 0x98), (0xAC, 0xB2, 0x62), (0x86, 0x92, 0x4C), (0x68, 0x72, 0x3E), (0x4C, 0x52, 0x32))
VOLT = ((0xB8, 0xD8, 0xE4), (0x7C, 0xB4, 0xCC), (0x54, 0x8E, 0xAC), (0x40, 0x6C, 0x8A), (0x32, 0x4E, 0x68))
WARP = ((0xE0, 0xC0, 0xE8), (0xB8, 0x80, 0xCC), (0x8C, 0x54, 0xA8), (0x64, 0x3A, 0x80), (0x42, 0x28, 0x56))
HEAT = ((0xEC, 0xDC, 0xB4), (0xDC, 0xB4, 0x80), (0xCC, 0x92, 0x62), (0xA4, 0x60, 0x48), (0x6E, 0x3A, 0x34))
SPARK = ((0xE8, 0xDE, 0xB0), (0xDA, 0xC6, 0x84), (0xC4, 0xAA, 0x68), (0xA2, 0x86, 0x54), (0x62, 0x4C, 0x32))
SOUL = ((0xB8, 0xDC, 0xDC), (0x74, 0xB4, 0xB8), (0x40, 0x84, 0x90), (0x2A, 0x56, 0x66), (0x1C, 0x36, 0x46))


class Soft(Sculpt):
    """A model whose cubes may be a little smaller than whole pixels (primordia:size), so that plates meet edge to edge round a mound."""
    def __init__(self, name):
        super().__init__(name, limb("smooth", 101, 0)); self.name, self.true = name, {}

    def soft(self, bone, mid, size, rot=None, pivot=None, mat=None):
        px = [max(1, math.ceil(v - 0.2)) for v in size]; self.box(bone, [mid[i] - px[i] / 2 for i in range(3)], px, rot=rot, pivot=pivot, mat=mat); self.true[bone][-1] = [round(v, 3) for v in size]

    def box(self, bone, *a, **k): super().box(bone, *a, **k); self.true.setdefault(bone, []).append(None)

    def done(self, reach, kind, seg):
        finish(self.p, "DETAIL", reach, kind, seg, 0, False, min_w=64, glow=True); grain(self.name)
        path = os.path.join(kit.OUT, self.name, "geo.json"); j = json.load(open(path))
        for b in j["minecraft:geometry"][0]["bones"]:
            for c, t in zip(b.get("cubes", ()), self.true.get(b["name"], ())):
                if t: c["primordia:size"] = t
        json.dump(j, open(path, "w"))


def ring(s, bone, at, foot, rim, low, high, mat, n=8, thick=1, long=1.0, wide_at=0.5):
    """Skin plates that lean from a circle `foot` wide at height low in to one `rim` wide at height high. mat(up, across, plate, pixel): up 0..1 from foot to rim."""
    x, y, z = at; th = math.atan2(high - low, foot - rim); co, si = math.cos(th), math.sin(th)
    a, b, top = rim * co - high * si, foot * co - low * si, foot * si + low * co
    length = max(1, math.ceil(b - a)); half = math.tan(math.pi / n)
    for i in range(n):
        yaw = 360 / n * i; cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)); k = 1 + (long - 1) * abs(cy)
        wide = 2 * (foot * wide_at + rim * (1 - wide_at)) * half * (1 + (long - 1) * abs(sy) * 1.3)

        def m(c, i=i, cy=cy, sy=sy, k=k):
            up = max(0, min(1, (c.z - (z - a * k - length)) / length)); r = foot + (rim - foot) * up; c.lx, c.lz = -r * sy + (c.x - x) * cy, -r * k * cy - (c.x - x) * sy   # where on the mound
            return mat(up, c.x - x, i, c)
        s.soft(bone, (x, y + top - thick / 2 + 0.007 * i, z - a * k - length / 2), (wide, thick, b - a + 0.1), rot=(TILT * math.degrees(th), yaw, 0), pivot=(x, y, z), mat=m)


TILT = -1      # the way a turn about x tips the front of a plate down


def under(colours, r, edge=0.45, seed=0, lit=20):
    """Skin that thins toward the top of a mound: hide in uneven tongues, a pale stretched rim, then what is under it, lightest off to one side, with a vein
    or two of hide over the top. r is how wide the mound is."""
    def m(up, across, i, c):
        a = math.atan2(c.lx, c.lz); line = edge + 0.17 * math.sin(3 * a + seed * 1.7) + 0.1 * math.sin(5 * a - seed)
        if up < line - 0.14: return (c.tone, B)
        if up < line: return (0.9, B)
        d = math.hypot(c.lx + 0.3 * r, c.lz + 0.25 * r) / r
        if abs(math.sin(a * 1.5 + seed + 0.5 * d)) < 0.13 and d > 0.5: return ("fix", colours[4])
        t = max(0, min(3, int(round(0.4 + 3.4 * d + (hash2(int(c.lx * 1.4 + 50), int(c.lz * 1.4 + 50), seed) - 0.5) * 0.5))))
        return ("lit", colours[t], int(lit * (1 - 0.3 * t))) if t < 3 else ("fix", colours[3])
    return m


def cap(s, bone, at, r, h, mat):
    """The flat round top of a mound, and what fills it down to the hide."""
    x, y, z = at; t = h + 0.8

    def q(c):
        c.lx, c.lz = c.x - x, c.z - z
        return mat(1 if c.n[1] > 0.5 else max(0, 0.95 - c.down * 0.9), c.x - x, 9, c)
    for i in range(4 if r > 0.7 else 2): s.soft(bone, (x, y + h - t / 2 - 0.006 * i, z), (2 * r * (0.415 if r > 0.7 else 0.7), t, 2 * r), rot=(0, 45 * i if r > 0.7 else 90 * i, 0), pivot=(x, y, z), mat=q)


def blister(s, bone, at, r, h, mat):
    """A mound in three rings: a skirt of hide, a shoulder and a crown."""
    ring(s, bone, at, r * 1.42, r * 0.95, -1.5, h * 0.36, lambda up, a, i, c: mat(up * 0.4, a, i, c))
    ring(s, bone, at, r * 0.97, r * 0.68, h * 0.3, h * 0.74, lambda up, a, i, c: mat(0.35 + up * 0.35, a, i, c))
    ring(s, bone, at, r * 0.72, r * 0.3, h * 0.7, h * 0.97, lambda up, a, i, c: mat(0.7 + up * 0.25, a, i, c))
    cap(s, bone, at, r * 0.3 + 0.3, h * 0.955, mat)


def hide(up, across, i, c): return (c.tone + 0.3 * (1 - up), B)


def acid_sac():
    """A pouch that sags toward the tail: narrow in front, broad and heavy behind, the hide over it worn so thin that the acid shows through."""
    s = Soft("acid_sac")

    def skin(c):
        """Worn thin in one long uneven patch that widens toward the heavy end, crossed by two folds of hide; the acid lies deepest behind."""
        z = math.floor(c.z) + 0.5; x = math.floor(c.x) + 0.5; n = hash2(int(x + 20), int(z + 20), 5)
        half = 0.4 + 0.42 * (z + 3.5) + (n - 0.5) * 1.3
        if c.n[1] < 0.5 and (c.n[1] < -0.5 or c.y < 0.4 or abs(c.n[0]) < 0.5 and z < 4): half = -9
        inside = half - abs(x + 0.4)
        if z > 5.2 or inside < 0: return (c.tone + (-0.8 if -1 < inside else 0) + (0.6 if z < -2 and int(z + 20.5) % 2 else 0), B)
        if int(z * 1.0 + x * 0.6 + 40) % 4 == 0: return (1.0, B)
        return ("lit", ACID[1 if z > 2.4 and n < 0.7 else 2], 20) if inside > 0.7 or z > 2 else ("fix", ACID[3])
    f = s.bone("fill0", "socket", pivot=(0, -1, 1.5))
    for w, h, z, l, x in ((6, 1.9, -1, 6, 0), (8, 0.9, 0, 5, 0), (4, 2.5, 1, 4, 0), (6, 1.5, 4, 2, 0), (4, 0.7, 5, 3, 0)): s.box(f, (x - w / 2, h - 3, z), (w, 3, l), mat=skin)
    q = s.bone("fill1", "socket", pivot=(0, -1, -2.5)); s.box(q, (-2, -1.7, -4), (4, 3, 4), mat=skin); s.box(q, (-1, -2.2, -6), (2, 3, 3), mat=skin)
    s.done(0.45, "ranged", 0.62)


def pore(s, bone, at, r, h, colours, n=6, glow=30):
    """A hole with a soft raised lip, dark inside."""
    x, y, z = at
    ring(s, bone, at, r * 1.5, r * 1.05, -1.4, h * 0.4, hide, n)
    ring(s, bone, at, r * 1.12, r * 0.6, h * 0.3, h, lambda up, a, i, c: (1.2 if up > 0.5 else c.tone, D if up > 0.62 else B), n, wide_at=0.25)
    w = max(1, round(r * 1.2)); s.box(bone, (x - w / 2, y - 1, z - w / 2), (w, 1, w), mat=lambda c: ("lit", colours[3], glow) if w > 2 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else ("fix", DARK[4]))


def nerve(s, bone, p, q, wide, mat):
    """A thread lying on the skin from p to q, half sunk in it."""
    dx, dy, dz = (q[i] - p[i] for i in range(3)); flat = math.hypot(dx, dz); mid = [(p[i] + q[i]) / 2 for i in range(3)]
    s.soft(bone, mid, (wide, 0.7, math.hypot(flat, dy) + wide * 0.6), rot=(TILT * math.degrees(math.atan2(-dy, flat)), math.degrees(math.atan2(-dx, -dz)), 0), pivot=mid, mat=mat)


def stun_gland():
    """Two low broad swellings, as an electric ray has under its skin, with nerves that shine through and branch out over each."""
    s = Soft("stun_gland")
    skin = lambda up, a, i, c: (c.tone - 0.4 * up, B)
    for i, (x, z, r, h, turn) in enumerate(((0, -1.1, 2.9, 1.8, 10), (0.6, 3, 1.9, 1.3, 40))):
        f = s.bone(f"fill{i}", "socket", pivot=(x, -1, z)); at = (x, 0, z)
        ring(s, f, at, r * 1.35, r * 0.88, -1.5, h * 0.5, skin); ring(s, f, at, r * 0.92, r * 0.5, h * 0.42, h * 0.93, skin); cap(s, f, at, r * 0.52, h, lambda up, a, j, c: (0.9, B))
        on = lambda d, a: (x + r * d * math.sin(math.radians(a)), h * min(1, 1.16 - 0.72 * d ** 1.5) - 0.1, z + r * d * math.cos(math.radians(a)))
        for k in range(5 if i == 0 else 4):
            a = turn + k * (72 if i == 0 else 90) + 44 * (hash2(k, i, 4) - 0.5); bend = 34 * (hash2(k, i, 8) - 0.5); end = 0.72 + 0.26 * hash2(k, i, 9); lit = lambda n, glow: lambda c: ("lit", VOLT[n], glow)
            nerve(s, f, on(0.05, a), on(0.5, a + bend), 0.46, lit(1, 34)); nerve(s, f, on(0.5, a + bend), on(end, a - bend * 0.6), 0.36, lit(2, 24))
            if i == 0 and k % 2 == 0: nerve(s, f, on(0.5, a + bend), on(0.9, a + bend + 24), 0.3, lit(2, 18))
    s.done(0.45, "ranged", 0.62)


def warp_gland():
    """A slit in the skin like a shut eye, with light from somewhere else in it. Its two soft lids part as it fills."""
    s = Soft("warp_gland")
    ring(s, "socket", (0, 0, 0), 3.7, 2.6, -1.8, 1, hide, 8, long=1.4)
    f = s.bone("fill0", "socket", pivot=(0, -1, 0))

    def core(c):
        i = 0 if abs(c.x) < 0.6 and abs(c.z) < 1.6 else 1 if abs(c.z) < 2.6 else 2
        return ("lit", WARP[i], 45 - 10 * i)
    s.box(f, (-1, -0.1, -2.5), (2, 1, 5), mat=core); s.box(f, (-0.5, -0.3, -3), (1, 1, 6), mat=core)
    for x in (1, -1):
        b = s.bone("lid0" + "lr"[x > 0], "socket", pivot=(x * 2.9, 0.2, 0))
        for w, d, y, tip in ((3, 5, 0.75, 14), (2, 7, 0.45, 18), (2, 3, 1.05, 8)):
            lip = lambda c, x=x: (1.6, D) if c.x * x < 1.2 and c.n[1] < 0.5 else (c.tone, B)
            s.box(b, (x * 0.4 if x > 0 else -0.4 - w, y - 0.2, -d / 2), (w, 1, d), mat=lip, rot=(0, 0, -x * tip), pivot=(x * 0.2, y, 0))
    s.done(0.3, "nether", 0.5)


def beam_organ():
    """The lamp of a deep-sea fish: a clear bead of jelly in a soft socket of skin, with three small ones behind it that light first, one after another."""
    s = Soft("beam_organ"); z = -1.2

    def lens(up, a, i, c):
        d = math.hypot(c.lx + 0.7, c.lz + 0.6); k = 1 if d < 1.5 else 2
        return ("lit", HEAT[k], 56 - 14 * k)
    e = s.bone("spout0", "socket", pivot=(0, 0, z), rot=(-10, 0, 0))
    ring(s, e, (0, 0, z), 3.7, 2.4, -1.8, 1.2, lambda up, a, i, c: (1.3 if up > 0.7 else c.tone, D if up > 0.86 else B), 8, wide_at=0.2)
    q = s.bone("fill3", e, pivot=(0, -0.4, z)); ring(s, q, (0, 0, z), 2.4, 1.7, 0.3, 1.4, lens); ring(s, q, (0, 0, z), 1.8, 0.7, 1.35, 1.95, lens); cap(s, q, (0, 0, z), 1.05, 1.9, lens)
    for i, (x, zz, r) in enumerate(((0.2, 4.6, 0.7), (-1.6, 3.6, 0.85), (1.4, 3, 1))):
        f = s.bone(f"fill{i}", "socket", pivot=(x, -0.6, zz)); ring(s, f, (x, 0, zz), r * 1.6, r * 0.7, -0.8, 0.9, under(HEAT, r, 0.5, seed=i), 6); cap(s, f, (x, 0, zz), r * 0.75, 1.1, lens)
    s.done(0.45, "ranged", 0.72)


def spark_gland():
    """A fork: two tapering prongs that sweep back out of one root of hide and curl in to each other. The spark jumps the gap between their tips."""
    s = Soft("spark_gland")
    s.box("socket", (-2, -2, -6), (4, 3, 4)); s.box("socket", (-3, -2.1, -4), (6, 4, 4)); s.box("socket", (-2, -2.2, -1), (4, 3, 3))
    f = s.bone("fill0", "socket", pivot=(0, 0, -3)); s.box(f, (-1, 0.2, -5), (2, 2, 5), mat=lambda c: (c.tone - 0.2, B))
    for x in (1, -1):
        b, at = "socket", (x * 1.6, 0.4, -2.4)
        for i, (l, w, up, out) in enumerate(((5, 3, 12, 26), (4, 2, 8, -14), (4, 1, 10, -34))):
            b = s.bone(f"prong0{'lr'[x > 0]}_{i}", b, pivot=at, rot=(-up, x * out, 0))

            def m(c, i=i, z=at[2]):
                if i == 2: return ("lit", SPARK[0 if c.z > z + 3 else 1], 60) if c.z > z + 2 else (c.tone, D)
                return (c.tone, B if i == 0 or c.z < z + 1.5 + hash2(c.fx, c.fy, 3) * 1.4 else D)
            s.box(b, (at[0] - w / 2, at[1] - w / 2, at[2] - 0.6), (w, w, l + 1), mat=m); at = (at[0], at[1], at[2] + l)
    s.done(0.3, "tail", 0.6)


def soul_howl():
    """Gills that howl: four flaps of hide lapped back along the body like a shark's, a cold dark under each. They stand open as the howl comes."""
    s = Soft("soul_howl")
    s.box("socket", (-3, -2, -7), (6, 2, 14)); s.box("socket", (-4, -2.1, -5), (8, 2, 10))
    f = s.bone("fill0", "socket", pivot=(0, -1, 0)); s.box(f, (-1.5, -1.2, -4.5), (3, 2, 10), mat=lambda c: ("lit", SOUL[2], 40) if c.n[1] > 0.5 or c.n[2] > 0.5 else ("fix", SOUL[4]))
    for i, (w, z) in enumerate(((5, -6.4), (7, -3.4), (7, -0.4), (5, 2.6))):
        b = s.bone(f"flap{i}", "socket", pivot=(0, 0.2, z), rot=(-15, 0, 0))
        edge = lambda c, z=z: (1.4, D) if c.z > z + 3 else (c.tone - 0.2, B)
        s.box(b, (-w / 2, -0.4, z), (w, 1, 4), mat=edge); s.box(b, (-w / 2 + 1, 0.2, z + 0.2), (w - 2, 1, 3), mat=lambda c: (c.tone, B))
    s.done(0.3, "nether", 0.5)


ALL = {f.__name__: f for f in (acid_sac, stun_gland, warp_gland, beam_organ, spark_gland, soul_howl)}

if __name__ == "__main__":
    for n in sys.argv[1:] or ALL: ALL[n]()
