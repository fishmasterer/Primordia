"""Arms learnt from Minecraft's mobs, in the manner of fine_arms.py."""
import sys

from fine_arms import *  # noqa: F401,F403
from fine_arms import finger, moves, done  # noqa: E402

IRON = ((0xF6, 0xF1, 0xE9), (0xE0, 0xD9, 0xCE), (0xC2, 0xBA, 0xAE), (0x9A, 0x92, 0x88), (0x6C, 0x66, 0x60))
LEAF = ((0x8C, 0xB8, 0x4A), (0x5E, 0x92, 0x34), (0x3E, 0x6C, 0x28), (0x2A, 0x4C, 0x20))
POPPY = ((0xD8, 0x44, 0x38), (0xB4, 0x2A, 0x26), (0x86, 0x1A, 0x1E))
ENDER = ((0x56, 0x4C, 0x68), (0x38, 0x31, 0x47), (0x25, 0x20, 0x30), (0x18, 0x15, 0x20), (0x0E, 0x0C, 0x13))
VIOLET, VIOLET_HI = (0xC8, 0x4C, 0xF4), (0xF4, 0xC4, 0xFF)


def ender_arms():
    """An enderman's arms: they grow out of the creature's own hide and turn black, with a violet slit on the back of each open hand. What the
    creature holds hangs in the air before the palm, by the bone "float" on it (Grasp.java), while violet sparks drift round the hand."""
    def black(k=0.0):
        def m(c):
            t = c.tone * 0.8 + 0.7 + k + (0.7 if hash2(fl(c.x + 30) // 2, fl(c.y) // 2, fl(c.z + 30) // 2, 91) < 0.22 else 0)
            return ramp(ENDER, t - (0.8 if abs(c.n[1]) < 0.5 and c.fx == 0 and c.fw > 2 else 0))
        return m
    hide = limb("smooth", 91, 0.2); ink = black()

    def fade(c):                                                                                                          # the hide deepens down the upper arm and ends in black, on a ragged edge
        u = c.down + 0.16 * hash2(c.fx // 2, c.face in ("east", "west"), 17)
        if u > 0.7: return ink(c)
        h = hide(c)
        return (min(4, h[0] + 1.8), h[1]) if u > 0.35 and len(h) == 2 else h
    eye = lambda c: ("lit", VIOLET_HI if c.fx in (1, 2) else VIOLET, 255)
    s = arm("ender_arms", lambda c: fade(c) if c.tag != "shin" else ink(c), (5, 9, 5), (4, 10, 4)); w = s.wrist
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6), mat=hide)
    s.box("hand", (-3, w - 3, -2), (6, 4, 4), mat=black(0.2)); s.box("hand", (-2, w - 1.6, 1.3), (4, 1, 1), mat=eye)
    for n, x in enumerate((-2, 2)): finger(s, f"grip_{n}", (x, w - 2.6, 0.4), [(5, 2, 2, (-6, 0, x * 7), black(-0.1)), (4, 2, 2, (22, 0, 0), black(-0.4))])
    s.bone("float", "hand", (0, w - 3.5, -2))
    wide = {f"grip_{n}_0": [-22, 0, (n * 2 - 1) * 14] for n in (0, 1)}; hold = {f"grip_{n}_{j}": [34, 0, 0] for n in (0, 1) for j in (0, 1)}
    idle = {}
    for i, (r, h, a, k) in enumerate(((5, 3, 20, 1), (6, -2, 150, -1), (5, -7, 265, 1))):
        q = s.bone(f"mote_{i}", "hand", (0, w, 0), (0, a, 0)); s.box(q, (r, w + h, -0.5), (1, 1, 1), mat=lambda c: ("lit", VIOLET_HI if c.n[1] > 0.5 else VIOLET, 255))
        idle[q] = [(0, [0, 0, 0]), (1.5, [14 * k, 90 * k, 0]), (3, [0, 180 * k, 10]), (4.5, [-14 * k, 270 * k, 0]), (6, [0, 360 * k, 0])]
    moves(s, wide, hold, [(0.3, -1), (0.46, -1), (0.56, 1), (0.76, 1)], idle, 6.0, lag={})
    done(s, 0.6, True)


def golem_fists():
    """An iron golem's arms: pale iron, cracked with age, that start as wide as the creature's own shoulder and end in a fist like an anvil. A vine
    has grown round the forearm, and it wears a poppy at the wrist."""
    def iron(k=0.0, seed=0):
        def m(c):
            x, y, z = fl(c.x + 40), fl(c.y + 80), fl(c.z + 40); side = abs(c.n[1]) < 0.5
            t = c.tone * 0.75 + 0.5 + k + 0.8 * (hash2(x // 3, y // 2, z // 3, 92 + seed) - 0.5)
            if side: t += -0.9 if c.fy == c.fh - 1 and c.n[1] > -0.5 else 0
            u = c.fx; crack = 2 + (u * 2 // 3) + int(2 * hash2(c.face == "east", seed, 93))
            if side and c.fh > 4 and c.fw > 4 and u > c.fw * 0.45 and c.fy == crack % c.fh: t = 3.6                       # an old crack
            return ramp(IRON, t)
        return m

    def vined(k, seed, turn):
        base = iron(k, seed)

        def m(c):
            if abs(c.n[1]) < 0.5:
                h = (c.y / 11.0 - math.atan2(c.x, c.z) / (2 * math.pi) * 1.0 + turn) % 1.0
                if h < 0.2: return ramp(LEAF, 1 + 1.6 * hash2(fl(c.x), fl(c.y), fl(c.z), 94))
                if h < 0.25: return ramp(IRON, 3.4)
            return base(c)
        return m
    hide = limb("smooth", 92, 0)
    s = arm("golem_fists", lambda c: hide(c) if c.tag != "shin" and c.down < 0.3 + 0.18 * hash2(c.fx // 2, c.face == "east", 7) else iron(0.2)(c), (6, 8, 6), (7, 9, 7)); w, e = s.wrist, s.elbow
    s.box("ik_upper_plus", (-3.5, -4, -3.5), (7, 5, 7), mat=hide)
    s.box("ik_lower_plus", (-3.5, e - 1.6, -3.5), (7, 3, 7), mat=iron(0.4, 1))
    s.box("ik_lower_plus", (-4, w - 0.4, -4), (8, 8, 8), mat=vined(0, 2, 0.1))
    f = s.bone("grip_0_0", "hand", (0, w, 0))
    s.box(f, (-5, w - 6.4, -4), (10, 7, 9), mat=iron(-0.3, 3)); s.box(f, (-4, w - 5.4, 4.3), (8, 5, 1), mat=iron(-0.6, 4))
    for i, x in enumerate((-3.75, -1.25, 1.25, 3.75)):                                                                    # four square fingers, half shut
        a = s.bone(f"grip_{i + 1}_0", f, (x, w - 6, 2.4), (6, 0, 0)); s.box(a, (x - 1.25 + 0.14, w - 10.6 + 0.3 * (i in (1, 2)), -0.9 + 0.02 * i), (2, 5, 4), mat=iron(-0.1 + 0.3 * (i % 2), 5 + i))
        b = s.bone(f"grip_{i + 1}_1", a, (x, w - 9.6, -0.4), (0, 0, 0)); s.box(b, (x - 1.25 + 0.16, w - 10.5 + 0.3 * (i in (1, 2)), -4.4), (2, 3, 4), mat=iron(0.4 + 0.3 * (i % 2), 9 + i))
    q = s.bone("grip_9_0", f, (-5, w - 2, -2), (20, 0, -14)); s.box(q, (-6.4, w - 6.6, -3.6), (3, 6, 3), mat=iron(0.1, 14))
    # Leaves off the vine, and the poppy.
    leaf = {"l": ("fix", LEAF[0]), "g": ("fix", LEAF[1]), "d": ("fix", LEAF[2])}
    rows = ["gld.", "glgd", ".gld", "..g."]                                                                                # riding along, a forearm takes boxes only, no bones
    for x, y, z, r in ((4.1, w + 6.4, 1.5, (0, 0, 42)), (-4.1, w + 4.6, -1, (0, 0, -42)), (4.1, w + 3.6, -2, (0, 0, 42))): s.plane("ik_lower_plus", (x, y - 4, z - 2), (0, 4, 4), rows, leaf, rot=r, pivot=(x, y, z))
    s.plane("ik_lower_plus", (-3.6, w + 3.4, -4.1), (4, 4, 0), rows, leaf, rot=(42, 0, 0), pivot=(-1.6, w + 7.4, -4.1))
    t = dict(rot=(-20, 0, 0), pivot=(1.6, w + 3.4, -4))                                                                    # the poppy, on the back of the wrist, where it shows
    s.box("ik_lower_plus", (1.1, w + 2.9, -5.6), (1, 1, 2), mat=lambda c: ramp(LEAF, 1.6), **t)
    petal = lambda k: lambda c: ramp(POPPY, k + 0.9 * ((c.fx + c.fy) % 2))
    for x, y, tone in ((-1.9, 1.9, 1.2), (2.1, 1.9, 1.6), (0.1, 3.9, 1.0), (0.1, -0.1, 2.0)): s.box("ik_lower_plus", (x, w + y, -6.5 - 0.3 * (x == 0.1)), (3, 3, 1), mat=petal(tone), rot=(-20, 0, 0), pivot=(1.6, w + 3.4, -4))
    s.box("ik_lower_plus", (0.6, w + 2.4, -7.3), (2, 2, 1), mat=lambda c: ("fix", (0x2A, 0x22, 0x1E)), **t)
    loose = {f"grip_{i}_0": [-30, 0, (i - 2.5) * 5] for i in range(1, 5)} | {f"grip_{i}_1": [-52, 0, 0] for i in range(1, 5)} | {"grip_0_0": [-22, 0, 0], "grip_9_0": [-14, 0, -22]}
    tight = {f"grip_{i}_0": [8, 0, 0] for i in range(1, 5)} | {f"grip_{i}_1": [8, 0, 0] for i in range(1, 5)} | {"grip_0_0": [24, 0, 0], "grip_9_0": [16, 0, 24]}
    idle = {f"grip_{i}_{j}": [(0, [0, 0, 0]), (1.6, [0, 0, 0]), (2.3, [-14 - 12 * j, 0, 0]), (3.4, [-14 - 12 * j, 0, 0]), (3.8, [6, 0, 0]), (4.3, [0, 0, 0]), (5.5, [0, 0, 0])] for i in range(1, 5) for j in range(2)}
    moves(s, loose, tight, [(0.34, -1), (0.48, -1), (0.57, 1.1), (0.66, 0.6), (0.76, 0.9)], idle, 5.5)
    done(s, 0.6)


ALL = [ender_arms, golem_fists]

if __name__ == "__main__":
    want = set(sys.argv[1:])
    for f in ALL:
        if not want or f.__name__ in want: f()
