"""The organs that hold a power, drawn in the finer art: small things that grew out of the body, built from the same tapering blocks as the body is and mostly in
its own colours. Each has an outline of its own that hints at what it does. None has a top or a front that it needs, so it looks right on a back, a flank, a
throat, a thigh or a tail (core/look/OrganSeat puts it there).

Sky turned down two sets on 31 Dec 2026: big machines that only fit on the back, and round swellings ("Looking like warts").

Bones say what moves (core/look/OrganMotion): fill0, fill1 ... swell before the blow, lid ...l and ...r open, spout ... kick back, flap ... stand open, prong ...
close on their twin. Measures are the sheet's own pixels, one and a half to a model pixel; Y is out of the skin and -Z toward the head.
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from fine import B, D, Sculpt, limb, hash2, grain, finish, DARK  # noqa: E402

# What shows through the skin, lightest first: never as bright as paint, for there is skin over it.
ACID = ((0xD6, 0xD8, 0x98), (0xAC, 0xB2, 0x62), (0x86, 0x92, 0x4C), (0x68, 0x72, 0x3E), (0x4C, 0x52, 0x32))
VOLT = ((0xB8, 0xD8, 0xE4), (0x7C, 0xB4, 0xCC), (0x54, 0x8E, 0xAC), (0x40, 0x6C, 0x8A), (0x32, 0x4E, 0x68))
WARP = ((0xE0, 0xC0, 0xE8), (0xB8, 0x80, 0xCC), (0x8C, 0x54, 0xA8), (0x64, 0x3A, 0x80), (0x42, 0x28, 0x56))
HEAT = ((0xEC, 0xDC, 0xB4), (0xDC, 0xB4, 0x80), (0xCC, 0x92, 0x62), (0xA4, 0x60, 0x48), (0x6E, 0x3A, 0x34))
SPARK = ((0xE8, 0xDE, 0xB0), (0xDA, 0xC6, 0x84), (0xC4, 0xAA, 0x68), (0xA2, 0x86, 0x54), (0x62, 0x4C, 0x32))
SOUL = ((0xB8, 0xDC, 0xDC), (0x74, 0xB4, 0xB8), (0x40, 0x84, 0x90), (0x2A, 0x56, 0x66), (0x1C, 0x36, 0x46))

def tier(name, t): return name if t == 1 else f"{name}_{t}"


def organ(name, t): return Sculpt(tier(name, t), limb("smooth", 101, 0))


def done(s, name, reach, kind, seg): finish(s.p, "DETAIL", reach, kind, seg, 0, False, min_w=64, glow=True); grain(name)


def acid_sac(t=1):
    """A pouch that sags toward the tail: narrow in front, broad and heavy behind, the hide over it worn so thin that the acid shows through."""
    s = organ("acid_sac", t)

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
    small = lambda c: ("lit", ACID[1 if hash2(c.fx, c.fy, 7) < 0.5 else 2], 20) if c.n[1] > 0.5 and 0 < c.fx < c.fw - 1 and c.fy < c.fh - 1 else (c.tone, B)
    for x, z in ((4.2, 0.4), (-4.4, 2.2))[:t - 1]:                                            # II one lesser pouch beside it, III two
        q = s.bone("fill" + ("2" if x > 0 else "3"), "socket", pivot=(x, -1, z + 1)); s.box(q, (x - 1.5, -2, z), (3, 3, 4), mat=small); s.box(q, (x - 1, -2.1, z - 1.6), (2, 2, 3), mat=small)
    done(s, tier("acid_sac", t), 0.45, "ranged", 0.62)


def stun_gland(t=1):
    """A nerve as thick as a finger that lifts the hide and forks like lightning: a knot in front, three branches that run back along the body and thin away.
    The hide over them has split along the top, and the charge shows in the crack."""
    s = organ("stun_gland", t)

    def bare(n, i):
        """Hide with a crack down the middle that jumps from side to side."""
        def m(c):
            z = c.fy + i; mid = c.fw // 2 - (c.fw > 2 and z % 6 > 2)
            if c.n[1] > 0.5 and (c.fx == mid or c.fw > 3 and z % 6 in (2, 5) and c.fx == mid + (1 if z % 6 == 5 else -1)): return ("lit", VOLT[n], 50)
            return (c.tone + (0.7 if c.n[1] < 0.5 else -0.3), B)
        return m
    f = s.bone("fill0", "socket", pivot=(0, -1, -3)); s.box(f, (-1, -2, -8), (2, 3, 4), mat=bare(1, 0)); s.box(f, (-2, -2, -5), (4, 4, 6), mat=bare(0, 1))
    for k, segs in enumerate((((3, 3, 0, 2), (3, 2, 20, 1.8), (2, 1, -30, 1.4)), ((4, 2, 50, 1.7), (4, 2, -34, 1.5), (3, 1, 30, 1.1)), ((4, 2, -54, 1.7), (3, 2, 40, 1.5), (3, 1, -28, 1.1)),
                            ((3, 2, 112, 1.3), (3, 1, 34, 0.9)), ((3, 2, -118, 1.3), (3, 1, -30, 0.9)))[:t + 2]):      # II a branch forward on one side, III on both
        b, at = s.bone(f"fill{k + 1}", "socket", pivot=(0, -1, -1)), (0, 0, -1)
        for i, (l, w, turn, up) in enumerate(segs):
            b = s.bone(f"nerve{k}{i}", b, pivot=at, rot=(0, turn, 0)); s.box(b, (at[0] - w / 2, up - 3 + 0.02 * k, at[2] - 0.5), (w, 3, l + 1), mat=bare(1 if i < 2 else 2, i + k)); at = (at[0], at[1], at[2] + l)
    done(s, tier("stun_gland", t), 0.45, "ranged", 0.62)


def warp_gland(t=1):
    """A slit in the skin like a shut eye, with light from somewhere else in it. Its two soft lids part as it fills."""
    s = organ("warp_gland", t)
    s.box("socket", (-4, -2, -4), (8, 2, 8)); s.box("socket", (-3, -2, -6), (6, 2, 12)); s.box("socket", (-1, -2, -8), (2, 2, 16), mat=lambda c: (c.tone + 0.3, B))
    f = s.bone("fill0", "socket", pivot=(0, -1, 0))

    def core(c):
        i = 0 if abs(c.x) < 0.6 and abs(c.z) < 1.6 else 1 if abs(c.z) < 2.6 else 2
        return ("lit", WARP[i], 45 - 10 * i)
    s.box(f, (-1, -0.1, -3.5), (2, 1, 7), mat=core); s.box(f, (-0.5, -0.3, -5), (1, 1, 10), mat=core)
    for x in (1, -1):
        b = s.bone("lid0" + "lr"[x > 0], "socket", pivot=(x * 3.4, 0, 0))
        for w, d, y, tip in ((3, 8, 0.7, 14), (2, 11, 0.4, 18), (2, 4, 1.05, 8)):
            lip = lambda c, x=x: (1.6, D) if c.x * x < 1.2 and c.n[1] < 0.5 else (c.tone, B)
            s.box(b, (x * 0.4 if x > 0 else -0.4 - w, y - 0.2, -d / 2), (w, 1, d), mat=lip, rot=(0, 0, -x * tip), pivot=(x * 0.2, y, 0))
        for z in ((), (-2.6, 2.6), (-4.4, -1.5, 1.5, 4.4))[t - 1]:                             # II and III: lashes of horn that lace over the slit
            s.box(b, (x * 1 - 1, 1.3, z - 0.5 + x * 0.6), (2, 1, 1), mat=lambda c, x=x: (0.8, D) if c.x * x < 1.2 else (1.8, D), rot=(0, 0, -x * 4), pivot=(x * 1, 1.3, z))
    done(s, tier("warp_gland", t), 0.3, "nether", 0.5)


def beam_organ(t=1):
    """A horn-shaped lamp that lies along the body and looks ahead: collars of hide, each wider than the one behind it, with light in the gaps between them, and a
    lens in the wide end tilted up to the open. The gaps light one after another, back to front."""
    s = organ("beam_organ", t); hot = lambda n, g: lambda c: ("lit", HEAT[n], g)

    def glass(c):
        e = min(c.fx, c.fw - 1 - c.fx, c.fy, c.fh - 1 - c.fy)
        return ("lit", HEAT[0 if e > 0 else 1], 80 if e > 0 else 50)
    collar = lambda c: (1.2, D) if c.n[2] < -0.5 else (c.tone, B)
    e = s.bone("spout0", "socket", pivot=(0, 0, 0))
    s.box(e, (-3, -2, -4), (6, 5, 4), mat=collar); s.box(e, (-4, -2, -3.4), (8, 4, 3), mat=collar)
    q = s.bone("fill3", e, pivot=(0, 0.4, -3.4)); s.box(q, (-2, -0.6, -5.4), (4, 3, 3), mat=glass, rot=(-34, 0, 0), pivot=(0, 0.6, -3.6))
    for x in (1, -1): s.box(e, (x * 2.6 - 0.5, -2, -6), (1, 4, 3), mat=collar, rot=(0, x * -8, 0), pivot=(x * 2.6, 0, -3))
    for i, (z, w, h, l) in enumerate(((7.4, 2, 1, 3.6), (4, 3, 1.7, 3.6), (0.6, 5, 2.4, 3.6))):
        f = s.bone(f"fill{i}", "socket", pivot=(0, -1, z)); s.box(f, (-w / 2 + 0.5, h - 3.3, z - 1.2), (w - 1, 3, 3), mat=hot(1, 60)); s.box(f, (-w / 2, h - 3, z + 0.7), (w, 3, 2), mat=collar)
    s.box("socket", (-0.5, -2, 10), (1, 2, 4))
    for x in ((), (1,), (1, -1))[t - 1]:                                                      # II a lesser lamp beside it, III one on each side
        b = s.bone("spout1" + "lr"[x > 0], "socket", pivot=(x * 4.6, 0, 1)); s.box(b, (x * 5 - 1.5, -2, -1), (3, 4, 4), mat=collar); s.box(b, (x * 5 - 1, -2, 2.6), (2, 3, 3), mat=collar)
        s.box(b, (x * 5 - 1, -0.6, -2.4), (2, 2, 2), mat=glass, rot=(-34, 0, 0), pivot=(x * 5, 0.6, -1))
    done(s, tier("beam_organ", t), 0.45, "ranged", 0.72)


def spark_gland(t=1):
    """A fork: two tapering prongs that sweep back out of one root of hide and curl in to each other. The spark jumps the gap between their tips."""
    s = organ("spark_gland", t)
    s.box("socket", (-2, -2, -6), (4, 3, 4)); s.box("socket", (-3, -2.1, -4), (6, 4, 4)); s.box("socket", (-2, -2.2, -1), (4, 3, 3))
    f = s.bone("fill0", "socket", pivot=(0, 0, -3)); s.box(f, (-1, 0.2, -5), (2, 2, 5), mat=lambda c: (c.tone - 0.2, B))
    for x, r in ((1, 0), (-1, 0), (1, 1), (-1, 1), (1, 2), (-1, 2))[:2 * t]:                  # II a lesser pair before the first, III another behind
        b, at = "socket", ((x * 1.6, 0.4, -2.4), (x * 1.4, 0.2, -5), (x * 1.4, 0, 0.4))[r]
        for i, (l, w, up, out) in enumerate((((5, 3, 30, 32), (4, 3, 8, -14), (4, 2, 6, -40)), ((3, 2, 62, 50), (3, 2, 4, -20), (3, 1, 2, -44)), ((3, 2, 20, 40), (3, 2, 2, -20), (3, 1, 0, -46)))[r]):
            b = s.bone(f"prong{r}{'lr'[x > 0]}_{i}", b, pivot=at, rot=(-up, x * out, 0))

            def m(c, i=i, z=at[2]):
                if i == 2: return ("lit", SPARK[0 if c.z > z + 2 else 1], 70) if c.z > z + 1 else ("fix", DARK[2])
                return (c.tone, B if i == 0 or c.z < z + 1.5 + hash2(c.fx, c.fy, 3) * 1.4 else D)
            s.box(b, (at[0] - w / 2, at[1] - w / 2, at[2] - 0.6), (w, w, l + 1), mat=m); at = (at[0], at[1], at[2] + l)
    done(s, tier("spark_gland", t), 0.3, "tail", 0.6)


def soul_howl(t=1):
    """Gills that howl: four flaps of hide lapped back along the body like a shark's, a cold dark under each. They stand open as the howl comes."""
    s = organ("soul_howl", t)
    s.box("socket", (-3, -2, -7), (6, 2, 14)); s.box("socket", (-4, -2.1, -5), (8, 2, 10))
    f = s.bone("fill0", "socket", pivot=(0, -1, 0)); s.box(f, (-1.5, -1.2, -4.5), (3, 2, 10), mat=lambda c: ("lit", SOUL[2], 40) if c.n[1] > 0.5 or c.n[2] > 0.5 else ("fix", SOUL[4]))
    for i, (w, z) in enumerate(((5, -6.4), (7, -3.4), (7, -0.4), (5, 2.6)) if t == 1 else ((5, -7.6), (7, -4.8), (9, -2), (7, 0.8), (5, 3.6)) if t == 2 else ((5, -9), (7, -6.2), (9, -3.4), (9, -0.6), (7, 2.2), (5, 5))):
        b = s.bone(f"flap{i}", "socket", pivot=(0, 0.2, z), rot=(-15, 0, 0))
        edge = lambda c, z=z: (1.4, D) if c.z > z + 3 else (c.tone - 0.2, B)
        s.box(b, (-w / 2, -0.4, z), (w, 1, 4), mat=edge); s.box(b, (-w / 2 + 1, 0.2, z + 0.2), (w - 2, 1, 3), mat=lambda c: (c.tone, B))
    done(s, tier("soul_howl", t), 0.3, "nether", 0.5)


def tiers(part):
    """The same part, drawn at all three of its tiers."""
    def draw():
        for t in (1, 2, 3): part(t)
    draw.__name__ = part.__name__
    return draw


ALL = [tiers(p) for p in (acid_sac, stun_gland, warp_gland, beam_organ, spark_gland, soul_howl)]

if __name__ == "__main__":
    for f in ALL:
        if len(sys.argv) < 2 or f.__name__ in sys.argv[1:]: f()
