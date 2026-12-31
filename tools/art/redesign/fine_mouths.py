"""More of the finer creature parts (see fine.py, which writes them): seven mouths: a crusher, a beak, a filter, tusks, a spitter, mandibles and a proboscis."""
from fine import *  # noqa: F401,F403


VENOM = ((0xD9, 0xF0, 0x7A), (0xA9, 0xCF, 0x4A), (0x74, 0x9E, 0x34))


def tooth(c): return ramp(BONE, c.tone * 0.8 - 0.1 + (0.9 if c.down < 0.25 else 0))


def curve(s, name, parent, at, steps, mat=None, sign=-1):
    """A tusk or a feeler: lengths (long, wide, turn) end to end, each on a bone of its own, down (sign -1) or up."""
    b, (x, y, z) = parent, at
    for i, (l, w, rot) in enumerate(steps):
        b = s.bone(f"{name}{i}", b, pivot=(x, y, z), rot=rot)
        s.box(b, (x - w / 2, y - (l if sign < 0 else 0.4), z - w / 2), (w, l + (i > 0), w), "tooth", mat=mat(i, len(steps)) if mat else None)
        y += sign * l
    return b


def older(i, n):
    """A tusk's lengths: rough and dark at the gum, clean and pale at the tip."""
    return lambda c: ramp(BONE, min(c.tone, 1.4) * 0.7 + (1.0 - 1.9 * i / max(1, n - 1)) + (0.5 if i < 2 and c.fy % 3 == 0 else 0))


def mouth_crusher():
    """A bone breaker: a short stubborn face over an underjaw deeper and wider than itself that juts past it, blunt pegs
    standing up outside the lip, and jaw muscle that swells right back to the cheek."""
    s = Sculpt("mouth_crusher", muzzled(limb("scales", 12), corner=-3))
    s.box("socket", (-6, 0, -3), (12, 3, 6), "lip"); s.box("socket", (-5.5, 0.02, -7), (11, 2, 6), "lip"); s.box("socket", (-2.5, 1.6, -3), (5, 4, 6))   # low at the sides: the eyes look over it
    s.box("socket", (-2.5, 1.2, -7.6), (5, 3, 9), rot=(-14, 0, 0), pivot=(0, 4, -7.6)); s.box("socket", (-2, 1, -8.6), (4, 3, 2), mat=nose)
    s.box("socket", (-4.5, -0.1, -6.4), (9, 1, 7), "gum")
    j = s.bone("jaw", "socket", pivot=(0, 0, 2), rot=(-4, 0, 0))
    s.box(j, (-7.5, -5, -7), (15, 5, 9), mat=GUMMY); s.box(j, (-6.5, -4.6, -10), (13, 5, 5), mat=GUMMY)
    s.box(j, (-6, -7, -8), (12, 3, 9), "belly"); s.box(j, (-2.5, -6, -10.6), (5, 4, 4), "belly", rot=(10, 0, 0), pivot=(0, -3, -8))
    s.box(j, (-2.5, -0.4, -7), (5, 1, 8), mat=lambda c: ramp(GUM, 0.4))
    for x in (1, -1):
        s.box(j, (x * 6.8 - 1.5, -4.6, -3), (3, 7, 7), rot=(-8, 0, x * 8), pivot=(x * 6, -2, 0))
        s.box(j, (x * 5.6 - 1.5, -1, -10.3), (3, 3, 3), mat=tooth, rot=(6, 0, -x * 9), pivot=(x * 5, -1, -9))                              # corner pegs, over the lip
        s.box(j, (x * 5.6 - 1, 1.6, -9.9), (2, 2, 2), mat=tooth, rot=(6, 0, -x * 9), pivot=(x * 5, -1, -9))
        s.box(j, (x * 2 - 1, -1, -10.4), (2, 3, 2), mat=tooth, rot=(4, 0, -x * 4), pivot=(x * 2, -1, -9))
        s.box(j, (x * 5.8 - 0.5, -0.8, -6), (1, 3, 2), mat=tooth, rot=(0, 0, -x * 10), pivot=(x * 6, -1, -5))
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.32, [-28, 0, 0]), (0.44, [-28, 0, 0]), (0.5, [5, 0, 0]), (0.6, [2, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-5, 4, 0]), (0.45, [-3, -4, 0]), (0.7, [-5, 4, 0]), (0.95, [-3, -4, 0]), (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="CARNIVORE"); grain("mouth_crusher")


def mouth_beak():
    """A hooked beak: a soft cere with slit nostrils, a bill that arches over from the brow in one falling curve, its edge
    worn pale, and a hook that closes past a small scoop of a lower bill."""
    s = Sculpt("mouth_beak", limb("smooth", 13))

    def bill(k):
        def m(c):
            if c.n[1] < -0.5: return ramp(GUM, 1.6)
            if abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(BONE, 1 + k)                                                       # the cutting edge
            if c.n[1] > 0.5 and c.fx in (c.fw // 2, (c.fw - 1) // 2): return (max(0, c.tone - 0.6), D)
            return (c.tone + 0.3 + k * 0.9 + (0.5 if hash2(c.fx // 3, c.fy, 13) < 0.18 else 0), D)
        return m
    s.box("socket", (-4.5, 0, -3), (9, 7, 5)); s.box("socket", (-3.5, 3, -5), (7, 4, 4), "belly", rot=(-14, 0, 0), pivot=(0, 6, -3))                 # the cere
    for x in (1, -1): s.box("socket", (x * 3.1 - 0.5, 3.8, -4.8), (1, 1, 2), mat=lambda c: ramp(DARK, 3.6), rot=(-14, 0, 0), pivot=(0, 6, -3))
    b, z = "socket", -2.5
    for i, (l, w, h, rx) in enumerate(((5, 7, 6, -8), (4, 5, 5, -16), (3, 3, 4, -22), (3, 2, 3, -26))):
        b = s.bone(f"bill{i}", b, pivot=(0, 5.6 - i * 0.3, z), rot=(rx, 0, 0)); s.box(b, (-w / 2, 5.6 - i * 0.3 - h, z - l), (w, h, l + 1), mat=bill(i / 3)); z -= l
    s.box(b, (-0.5, 0.2, z - 0.4), (1, 3, 2), mat=lambda c: ramp(BONE, 3.4), rot=(-24, 0, 0), pivot=(0, 3, z + 1))                                       # the hook
    j = s.bone("jaw", "socket", pivot=(0, 0, 1), rot=(-6, 0, 0))
    s.box(j, (-3, -2.6, -6), (6, 3, 8), mat=lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 0.8, D))
    s.box(j, (-2, -2.2, -9.6), (4, 2, 4), mat=lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 1.4, D)); s.box(j, (-2.5, -3.4, -3), (5, 2, 5), "belly")
    s.box(j, (-1, -0.2, -7.6), (2, 1, 8), mat=lambda c: ramp(GUM, 0.2))
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-32, 0, 0]), (0.45, [-32, 0, 0]), (0.52, [6, 0, 0]), (0.6, [4, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 0.6, {"jaw": [(0, [0, 0, 0]), (0.08, [-14, 0, 0]), (0.14, [0, 0, 0]), (0.24, [-14, 0, 0]), (0.3, [0, 0, 0]), (0.6, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.35, "mouths", view="mouth", diet="HERBIVORE"); grain("mouth_beak")


def mouth_filter():
    """A sifter: a wide flat bill of a lip, a comb of baleen hanging from it, a pleated pouch of a jaw below and two long
    feelers trailing from the corners."""
    base = muzzled(limb("smooth", 14), corner=-2)
    s = Sculpt("mouth_filter", base)

    def pleats(c):
        if c.n[1] > 0.5: return ramp(GUM, 2)
        k = c.fx if abs(c.n[0]) < 0.5 else c.fy
        return (c.tone + (1.1 if k % 3 == 2 else 0), A)
    s.box("socket", (-5.5, 0.04, -3), (11, 5, 6), "lip"); s.box("socket", (-5.8, 0, -7), (12, 4, 5), "lip"); s.box("socket", (-5, 0.02, -10), (10, 3, 4), "lip")
    s.box("socket", (-3.5, 2.8, -8), (7, 2, 9), rot=(-13, 0, 0), pivot=(0, 4, -8))
    for x in (1, -1): s.box("socket", (x * 1.6 - 0.5, 3.4, -7.6), (1, 1, 2), mat=lambda c: ramp(DARK, 3.6), rot=(-13, 0, 0), pivot=(0, 4, -8))
    comb = lambda w, n: ["".join("uvt"[(i * 7) % 3] if i % 2 == 0 or r == 0 else "." for i in range(w)) if r < 2 else "".join("v" if i % 4 == 0 or i % 4 == 2 and r < n - 1 else "." for i in range(w)) for r in range(n)]
    s.plane("socket", (-4.5, -2.4, -9.4), (9, 4, 0), comb(9, 4), TEETH)
    for x in (1, -1): s.plane("socket", (x * 5.2, -2.4, -9), (0, 4, 10), comb(10, 4), TEETH, rot=(0, x * 3, 0), pivot=(x * 5, 0, -4))
    j = s.bone("jaw", "socket", pivot=(0, 0, 2), rot=(-15, 0, 0))
    s.box(j, (-5, -2.4, -8.4), (10, 2, 12), mat=pleats); s.box(j, (-4.5, -5.2, -7), (9, 3, 11), mat=pleats); s.box(j, (-3.5, -7, -4.4), (7, 3, 8), mat=pleats)
    for x in (1, -1): s.box("socket", (x * 4.8 - 1, -3, -2), (2, 5, 5), "lip")                                               # the cheek, over the hinge of the jaw
    for x in (1, -1):
        curve(s, "feeler" + ("r" if x > 0 else "l"), "socket", (x * 5.6, 2, -7), [(4, 2, (-24, 0, x * 34)), (4, 1, (-20, 0, -x * 14)), (4, 1, (-26, 0, -x * 14))],
              lambda i, n: lambda c: (c.tone + 0.5 * i, B if i == 0 else D))
    s.clip("idle", 2.0, {"jaw": [(0, [0, 0, 0]), (0.5, [-12, 0, 0]), (1.0, [-12, 0, 0]), (1.5, [0, 0, 0]), (2.0, [0, 0, 0])]})
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.35, [-24, 0, 0]), (0.5, [-24, 0, 0]), (0.62, [8, 0, 0]), (0.75, [4, 0, 0]), (1.0, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="HERBIVORE"); grain("mouth_filter")


def mouth_tusks():
    """A rooter: a long wedge of a snout that ends in a wet disc, bristles down its ridge, and two tusks a side that leave the
    lip, bow outward and sweep up past the eye."""
    s = Sculpt("mouth_tusks", lipped(limb("fur", 15)))

    def disc(c):
        if c.n[2] < -0.5: return ramp(DARK, 4) if c.fy in (1, 2) and c.fx in (1, c.fw - 2) else (0.6 + 0.8 * (c.fy == c.fh - 1), D)
        return (c.tone, D)
    s.box("socket", (-5, 0, -3), (10, 7, 6)); s.box("socket", (-3.5, 0, -8), (7, 5, 7), "lip"); s.box("socket", (-2.5, 0.4, -11.4), (5, 4, 5), "lip")
    s.box("socket", (-2, 3.4, -11.4), (4, 3, 13), rot=(-13, 0, 0), pivot=(0, 4.6, -11.4)); s.box("socket", (-3, 0.2, -12.8), (6, 5, 2), mat=disc, rot=(8, 0, 0), pivot=(0, 2, -12))
    s.plane("socket", (0, 5.6, -8), (0, 5, 11), quills(11, 5, [(i * 2, 0, 58, 5, 2.4, -20) for i in range(5)], tip="e", at=0.5), FR, rot=(-13, 0, 0), pivot=(0, 4.6, -11.4))
    for x in (1, -1): curve(s, "upper" + "lr"[x > 0], "socket", (x * 2.8, 1.6, -9), [(2, 2, (-30, 0, x * 58)), (3, 1, (-14, 0, x * 62)), (2, 1, (0, 0, x * 26))], older)
    j = s.bone("jaw", "socket", pivot=(0, 0, 2))
    s.box(j, (-3.5, -3, -8), (7, 3, 10), mat=GUMMY); s.box(j, (-2, -2.6, -10.4), (4, 2, 4), mat=GUMMY); s.box(j, (-3, -4.2, -5), (6, 2, 6), "belly")
    for x in (1, -1):
        s.box(j, (x * 4 - 1.5, -3.4, -4), (3, 6, 6), rot=(0, 0, x * 7), pivot=(x * 4, -2, 0))
        curve(s, "tusk" + "lr"[x > 0], j, (x * 3, -1.6, -7.6), [(4, 3, (-34, 0, -x * 78)), (4, 3, (0, 0, x * 30)), (4, 2, (8, 0, x * 34)), (4, 1, (8, 0, x * 24))], older, sign=1)
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-24, 0, 0]), (0.44, [-24, 0, 0]), (0.5, [3, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 1.2, {"jaw": [(0, [0, 0, 0]), (0.2, [-8, 0, 0]), (0.4, [2, 0, 0]), (0.6, [-8, 0, 0]), (0.8, [2, 0, 0]), (1.0, [0, 0, 0]), (1.2, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.4, "mouths", view="mouth", diet="OMNIVORE"); grain("mouth_tusks")


def mouth_spitter():
    """A spitter: a face drawn out into a ringed hose with a flared wet lip, over a small jaw and a sac of venom that shows
    through its stretched skin."""
    s = Sculpt("mouth_spitter", lipped(limb("smooth", 16)))

    def hose(c): return (c.tone + (1.1 if (c.fx if abs(c.n[0]) > 0.5 else c.fy) % 3 == 0 else 0), B)

    def flare(c): return ramp(DARK, 4) if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else (c.tone + (0 if c.n[2] < 0 else 0.6), D)

    def sac(c):
        if c.n[1] < -0.5: return ramp(VENOM, 1.4)
        if c.fy >= c.fh - 2 + (c.fx % 3 == 0) and abs(c.n[1]) < 0.5: return ramp(VENOM, 0.8 + 0.7 * (c.fy == c.fh - 1))                    # it pools at the bottom
        return (c.tone + (0.9 if (c.fx + c.fy // 2) % 4 == 0 else 0), A)
    s.box("socket", (-5, 0, -3), (10, 6, 6)); s.box("socket", (-3.5, 0, -6), (7, 5, 5))
    p = s.bone("spout", "socket", pivot=(0, 2.4, -4)); b, z = p, -4
    for i, (l, w, rx) in enumerate(((5, 5, -10), (4, 4, 4), (4, 3, 12))):
        b = s.bone(f"hose{i}", b, pivot=(0, 2.4, z), rot=(rx, 0, 0)); s.box(b, (-w / 2, 2.4 - w / 2, z - l), (w, w, l + 1), mat=hose); z -= l
    s.box(b, (-2.5, -0.1, z - 1.4), (5, 5, 2), mat=flare); s.box(b, (-1.5, -0.9, z - 1), (3, 7, 1), "mark")
    j = s.bone("jaw", "socket", pivot=(0, 0, 2)); s.box(j, (-3.5, -2, -5), (7, 2, 7), mat=GUMMY)
    q = s.bone("sac", j, pivot=(0, -1.6, 0)); s.box(q, (-4, -5.6, -4.4), (8, 5, 6), mat=sac); s.box(q, (-3, -6.6, -3.4), (6, 7, 6), mat=sac)
    for x in (1, -1): s.box(q, (x * 3.6 - 1, -4.6, -3), (2, 4, 4), mat=sac)
    s.clip("bite", 1.0, {"spout": [(0, [0, 0, 0]), (0.25, [8, 0, 0]), (0.4, [-14, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])],
                         "sac": [(0, [0, 0, 0]), (0.25, [-12, 0, 0]), (0.4, [10, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 2.0, {"sac": [(0, [0, 0, 0]), (0.6, [-8, 0, 0]), (1.0, [-8, 0, 0]), (1.6, [0, 0, 0]), (2.0, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.35, "mouths", view="mouth", diet="OMNIVORE"); grain("mouth_spitter")


def mouth_mandibles():
    """Insect jaws: a polished face plate, a pair of sickles as long as the face that meet at their tips, toothed inside, and
    jointed feelers between them."""
    s = Sculpt("mouth_mandibles", limb("smooth", 17))

    def plate(c): return (max(0, c.tone - 0.6 if c.n[1] > 0.5 or c.fy == 0 else c.tone + 0.8 * (c.fy == c.fh - 1)), B)

    def horny(i): return lambda c: ramp(BONE, 2.9 - i * 0.95 + c.tone * 0.35 + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0)) if i else (c.tone + 0.6, D)
    s.box("socket", (-4.5, 0, -3), (9, 6, 5), mat=plate); s.box("socket", (-3.5, 1, -5), (7, 4, 3), mat=plate, rot=(-10, 0, 0), pivot=(0, 5, -4))
    s.box("socket", (-2.5, -0.6, -5.4), (5, 2, 3), "mark")
    j = s.bone("jaw", "socket", pivot=(0, 0, 1)); s.box(j, (-3, -2, -4), (6, 2, 5), mat=lambda c: ramp(GUM, 1.4) if c.n[1] > 0.5 or c.n[2] < -0.5 else (c.tone + 0.4, A))
    clips = {}
    for x in (1, -1):
        n = "mand" + "lr"[x > 0]; b = s.bone(n, "socket", pivot=(x * 3.6, 0.6, -3)); z = -3
        s.box(b, (x * 3.8 - 1.5, -1, -4.6), (3, 4, 4), "mark")
        for i, (l, w, h, ry) in enumerate(((6, 4, 4, -40), (6, 3, 3, 24), (5, 2, 3, 36), (4, 1, 2, 32))):
            b = s.bone(f"{n}{i}", b, pivot=(x * 3.6, 0.6, z), rot=(0, x * ry, 0)); s.box(b, (x * 3.6 - w / 2, 0.6 - h / 2, z - l), (w, h, l + 1), mat=horny(i)); z -= l
            if i in (1, 2): s.box(b, (x * (3.6 - w / 2 - 0.5) - 0.5, 0.1, z + 1), (1, 1, 2), mat=lambda c: ramp(BONE, 1))                                    # teeth on the inside
        f = s.bone("palp" + "lr"[x > 0], "socket", pivot=(x * 1.4, -0.4, -4.6), rot=(-26, 0, x * 10)); s.box(f, (x * 1.4 - 0.5, -3.4, -5.1), (1, 3, 1), "belly")
        f = s.bone("palq" + "lr"[x > 0], f, pivot=(x * 1.4, -3.4, -4.6), rot=(38, 0, 0)); s.box(f, (x * 1.4 - 0.5, -6, -5.1), (1, 3, 1), "belly")
        clips[n] = [(0, [0, 0, 0]), (0.3, [0, -x * 26, 0]), (0.44, [0, -x * 26, 0]), (0.5, [0, x * 9, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]
    s.clip("bite", 1.0, clips)
    s.clip("idle", 0.8, {k: [(0, [0, 0, 0]), (0.15, [0, v[1][1][1] * 0.4, 0]), (0.3, [0, 0, 0]), (0.45, [0, v[1][1][1] * 0.4, 0]), (0.6, [0, 0, 0]), (0.8, [0, 0, 0])] for k, v in clips.items()})
    finish(s.p, "MOUTH", 0.35, "mouths", view="mouth", diet="CARNIVORE"); grain("mouth_mandibles")


def mouth_proboscis():
    """A nectar sipper: a soft muzzle that runs out into a long tube, ringed and tapering, drooping to a split wet tip, with two
    short palps at its root."""
    s = Sculpt("mouth_proboscis", limb("smooth", 18))

    def tube(k): return lambda c: ramp(DARK, 3) if c.n[2] < -0.5 and k == 3 else (c.tone + 0.3 * k + (1.1 if (c.fx if abs(c.n[0]) > 0.5 else c.fy) % 3 == 0 else 0), D if (c.fx if abs(c.n[0]) > 0.5 else c.fy) % 3 == 0 else A)
    s.box("socket", (-4.5, 0, -3), (9, 6, 5)); s.box("socket", (-3.5, 0.4, -5.6), (7, 5, 4)); s.box("socket", (-2.5, 1, -7), (5, 4, 3), "belly")
    b = s.bone("jaw", "socket", pivot=(0, 2.6, -6), rot=(10, 0, 0)); z = -6
    for i, (l, w, rx) in enumerate(((4, 3, 0), (4, 3, 6), (4, 2, 10), (4, 1, 12))):
        if i: b = s.bone(f"tube{i}", b, pivot=(0, 2.6, z), rot=(-rx, 0, 0))
        s.box(b, (-w / 2, 2.6 - w / 2, z - l), (w, w, l + 1), mat=tube(i)); z -= l
    for x in (1, -1): s.box("socket", (x * 2.4 - 0.5, -2.4, -6.4), (1, 4, 1), "belly", rot=(-18, 0, x * 12), pivot=(x * 2.4, 1.6, -6)); s.box("socket", (x * 2.4 - 1, -3.4, -6.9), (2, 2, 2), "mark", rot=(-18, 0, x * 12), pivot=(x * 2.4, 1.6, -6))
    s.clip("idle", 2.4, {"jaw": [(0, [0, 0, 0]), (0.5, [8, 0, 0]), (0.9, [-6, 0, 0]), (1.3, [4, 0, 0]), (1.7, [0, 0, 0]), (2.4, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.35, "mouths", view="mouth", diet="HERBIVORE"); grain("mouth_proboscis")


ALL = [mouth_proboscis, mouth_crusher, mouth_beak, mouth_filter, mouth_tusks, mouth_spitter, mouth_mandibles]
