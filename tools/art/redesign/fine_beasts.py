"""The second batch of parts that Minecraft's own mobs are known by, in the finer art. How each stands and moves is in core/look/BeastPieces.java.

A piece is drawn as it stands on the hide: +Y out of it, -Z toward the head, the origin on the skin, unless its text calls it upright: +X out to
the side, +Y up, -Z ahead.

Usage: python3 tools/art/redesign/fine_beasts.py [part ...]   (from the repository root)
"""
from fine_mobs import *  # noqa: F401,F403
from fine_mobs import fine_part  # noqa: E402

SLATE = ((0xC4, 0xBE, 0xB2), (0x98, 0x92, 0x8A), (0x70, 0x6B, 0x68), (0x4E, 0x4A, 0x4C), (0x32, 0x2F, 0x34))
WIND = ((0xF4, 0xFC, 0xFF), (0xD2, 0xEC, 0xFF), (0xA8, 0xD0, 0xF4), (0x84, 0xAE, 0xE2), (0x68, 0x8C, 0xC8))


def shulker_lid():
    """A shulker's shell: two ridged valves shut tight on something shy, which lifts the lid a crack and looks out with two lit eyes."""
    s = Sculpt("shulker_lid", limb("scales", 71)); s.bone("base"); f = s.bone("face"); l = s.bone("lid", pivot=(0, 3, 6.5))

    def valve(c):
        ring = fl(math.hypot(c.x, c.z + 2) * 0.9 - c.y * 0.6) % 3
        return (min(4, c.tone + (0.9 if ring == 0 else 0)), B)

    def lip(c): return (c.tone + (0.8 if c.fy == 0 or c.fy == c.fh - 1 else 0), A if abs(c.n[1]) < 0.5 and c.fy == (c.fh - 1 if c.y < 4 else 0) else B)
    s.box("base", (-6.5, -2, -6.5), (13, 5, 13), mat=lip); s.box("base", (-7.5, -2.5, -5), (15, 4, 10), mat=valve); s.box("base", (-5, -2.4, -7.6), (10, 4, 15), mat=valve)
    s.box(f, (-5, 0.6, -6), (10, 5, 10), mat=lambda c: ("lit", (255, 236, 160), 255) if c.n[2] < -0.5 and 1 <= abs(c.x) < 4 and c.fy in (0, 1) else ramp(DARK, 2.6 + 0.4 * c.tone))
    s.box(l, (-7, 3, -7), (14, 4, 14), mat=lip); s.box(l, (-8, 3.6, -5), (16, 3, 10), mat=valve); s.box(l, (-5, 3.7, -8), (10, 3, 16), mat=valve)
    s.box(l, (-5.5, 6.6, -5.5), (11, 3, 11), mat=valve); s.box(l, (-3.5, 9.2, -3.5), (7, 2, 7), mat=valve); s.box(l, (-1, 9, -5.4), (2, 1, 10), mat=lambda c: (c.tone + 0.8, D))
    fine_part(s, "DETAIL", 0.4, 0.62, 48, True, glow=True, min_w=64)


def ravager_horns():
    """A ravager's horns: a great boss of ridged grey horn at each side of the skull, that goes out wide, then sweeps ahead and up to a blunt pale
    point. Upright."""
    s = Sculpt("ravager_horns", limb("smooth", 72)); b, x = "socket", 0.0

    def horn(c):
        t = (c.x + 1) / 26; ridge = fl(c.x + 40) % 3 == 0
        return ramp(SLATE, c.tone * 0.8 + 1.5 - 2.4 * max(0, t - 0.35) + (0.8 if ridge and t < 0.7 else 0))
    s.box("socket", (-3, -4, -4), (5, 8, 8))
    for i, (l, w, r) in enumerate(((6, 7, (0, -10, -6)), (6, 6, (0, 24, 10)), (5, 5, (0, 30, 20)), (5, 4, (0, 26, 26)), (4, 3, (0, 14, 22)), (3, 2, (0, 8, 14)))):
        b = s.bone(f"horn{i}", b, pivot=(x, 0, 0), rot=r)
        s.box(b, (x - 0.8, -w / 2, -w / 2), (l + 1, w, w), mat=horn)
        if i < 3: s.box(b, (x + 1, -w / 2 - 0.6, -w / 2 - 0.6), (2, w + 1, w + 1), mat=horn)
        x += l - 0.3
    fine_part(s, "DETAIL", 0.8, 0.9, 72, True, view="front", min_w=64)


def squid_arms():
    """A squid's arms: six long arms in a ring round one root, thick where they start, rowed with pale suckers on the inner side, that curl at the tips."""
    s = Sculpt("squid_arms", limb("smooth", 73)); s.box("socket", (-4, -2, -4), (8, 4, 8)); s.box("socket", (-3, 1.4, -3), (6, 2, 6))

    def arm(c):
        if c.n[0] < -0.5: return (0.2, A) if c.fy % 3 == 1 and (c.fw < 3 or c.fx == 1) else (min(4, c.tone + 1.6), A)
        return (c.tone + (0.6 if fl(c.y) % 5 == 0 else 0), B)
    for i in range(6):
        r = s.bone(f"ring{i}", "socket", rot=(0, 60 * i + 30, 0)); b, y = r, 0.0
        for j, (l, w) in enumerate(((5, 4), (5, 3), (4, 3), (4, 2), (4, 1))):
            b = s.bone(f"arm{i}_{j}", b, pivot=(3, y, 0), rot=(0, 0, (-34, 14, 16, -34, -46)[j]))
            s.box(b, (3 - w / 2, y - 0.4, -w / 2), (w, l + 0.8, w), mat=arm); y += l
    fine_part(s, "DETAIL", 0.9, 0.95, 180, False, min_w=64)


def breeze_coil():
    """One length of a breeze's wind: a curl of pale air, bright along the edge it leads with and frayed behind. The game lays them end to end in ribbons
    that wind round the body."""
    s = Sculpt("breeze_coil", limb("smooth", 74)); b = s.bone("gust")

    def air(c):
        fray = hash2(fl(c.x + 30) // 2, 4, 1) * 2
        if abs(c.n[1]) > 0.5 and c.z + 2.5 > 4 - fray: return None
        return ("lit", WIND[int(max(0, min(4, (c.z + 2.5) * 0.8 + 1.2 * hash2(fl(c.x + 30), fl(c.z + 30), 2))))], 150)
    s.box(b, (-4.5, -0.5, -2.5), (9, 1, 5), mat=air); s.box(b, (-4, 0.4, -3), (8, 1, 2), mat=lambda c: ("lit", WIND[0 if hash2(fl(c.x + 30), 5) < 0.7 else 1], 190))
    fine_part(s, "DETAIL", 0.6, 0.55, 0, False, glow=True)


def puffer_spines():
    """A pufferfish's side: a soft bag under the hide with its spines laid back along it. Frightened, it blows up round and they all stand on end."""
    s = Sculpt("puffer_spines", limb("smooth", 75)); g = s.bone("bag")

    def bag(c): return (max(0, c.tone + (0.7 if hash2(fl(c.x + 30) // 2, fl(c.z + 30) // 2, 7) < 0.18 else 0)), D if hash2(fl(c.x + 30) // 3, fl(c.z + 30) // 3, 9) > 0.86 else B)
    for w, h, d in ((11, 3, 13), (13, 2.4, 9), (8, 3.6, 10), (7, 2.6, 15)): s.box(g, (-w / 2, -1 + 0.02 * w, -d / 2), (w, round(h + 1), d), mat=bag)

    def spine(c): return ramp(BONE, c.tone * 0.5 + (1.9 if c.fy == 0 else 0))
    for i, (x, z, y, tx, tz) in enumerate(((0, 0, 3, 0, 0), (3.4, -3, 2.6, -18, -22), (-3.4, -3, 2.6, -18, 22), (3.4, 3.2, 2.6, 18, -22), (-3.4, 3.2, 2.6, 18, 22), (0, -5.6, 2, -36, 0), (0, 5.8, 2, 34, 0),
                                              (5.8, 0, 1.4, 0, -46), (-5.8, 0, 1.4, 0, 46), (0.2, -2.9, 3, -14, 0), (0.2, 3, 3, 14, 0))):
        b = s.bone(f"spine{i}", g, pivot=(x, y, z), rot=(tx, 0, tz)); s.box(b, (x - 1, y - 0.6, z - 1), (2, 3, 2), mat=spine); s.box(b, (x - 0.5, y + 2, z - 0.5), (1, 4, 1), mat=spine)
    fine_part(s, "DETAIL", 0.5, 0.5, 74, True, min_w=64)


def woolly_fleece():
    """One lock of a sheep's fleece: a deep soft curl, dark in its folds. The game packs them close over the back and flanks."""
    s = Sculpt("woolly_fleece", limb("fur", 76)); b = s.bone("lock")

    def curl(c):
        a, q = (c.x, c.z) if abs(c.n[1]) > 0.5 else (c.x + c.z, c.y * 1.3)
        r = math.hypot(a % 5 - 2.5, q % 5 - 2.5)
        return (max(0, c.tone * 0.6 + (1.3 if 1.3 <= r < 2.1 else 0) + (0.9 if abs(c.n[1]) < 0.5 and c.fy == 0 else 0)), A)
    s.box(b, (-5, -2, -5), (10, 5, 10), mat=curl); s.box(b, (-3.5, 2.4, -3.8), (7, 2, 8), mat=curl)
    fine_part(s, "DETAIL", 0.4, 0.5, 0, False)


def strider_bristles():
    """A strider's bristles: long stiff hairs that fan out from the side of the head, thick at the root and drooping at the end. Upright."""
    s = Sculpt("strider_bristles", limb("fur", 77)); s.box("socket", (-2, -3, -3), (3, 7, 6))

    def hair(c): return (c.tone * 0.8 + (1.0 if fl(c.x) % 4 == 0 else 0), D)
    for i, (up, back, l) in enumerate(((64, -6, 11), (44, 10, 14), (24, -8, 15), (6, 12, 15), (-12, -4, 13), (-30, 10, 10))):
        y, z = 2.6 - i, (-1.4, 1.4)[i % 2]
        b = s.bone(f"hair{i}", "socket", pivot=(0, y, z), rot=(0, -back, up)); s.box(b, (-0.5, y - 1, z - 1), (round(l * 0.45), 2, 2), mat=hair); s.box(b, (l * 0.4, y - 0.5, z - 0.5), (round(l * 0.4), 1, 1), mat=hair)
        t = s.bone(f"end{i}", b, pivot=(l * 0.76, y, z), rot=(0, 0, -34)); s.box(t, (l * 0.74, y - 0.48, z - 0.48), (round(l * 0.42), 1, 1), mat=hair)
    fine_part(s, "DETAIL", 0.7, 0.9, 66, True, view="front", min_w=64)


def hoglin_mane():
    """One tuft of a hoglin's mane: stiff bristles in a clump that lean back, dark at the root and pale at the ends. The game stands a row of them down the spine."""
    s = Sculpt("hoglin_mane", limb("fur", 78)); b = s.bone("tuft", rot=(24, 0, 0))

    def bristle(c): return (c.tone * 0.6 + (0.9 if (fl(c.x) + fl(c.z)) % 2 == 0 else 0), A if c.fy < 2 + 2 * hash2(fl(c.x + 9), fl(c.z + 9), 3) else D)
    s.box(b, (-2.5, -2, -3.5), (5, 5, 7), mat=lambda c: (c.tone, D))
    for x, z, h, w, rx, rz in ((0, -1.6, 10, 3, -8, 0), (0, 1.6, 12, 3, 8, 0), (-1.5, 0, 8, 2, 2, 22), (1.5, 0.2, 8, 2, -2, -22)):
        s.box(b, (x - w / 2, 0, z - 1.5), (w, h, 3), mat=bristle, rot=(rx, 0, rz), pivot=(x, 0, z)); s.box(b, (x - 0.5, h - 1, z - 1), (1, 3, 2), mat=bristle, rot=(rx, 0, rz), pivot=(x, 0, z))
    fine_part(s, "DETAIL", 0.4, 0.6, 0, False)


ALL = [shulker_lid, ravager_horns, squid_arms, breeze_coil, puffer_spines, woolly_fleece, strider_bristles, hoglin_mane]

if __name__ == "__main__":
    want = set(sys.argv[1:])
    for f in ALL:
        if not want or f.__name__ in want: f()
