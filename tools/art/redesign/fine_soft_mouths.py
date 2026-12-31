"""More of the finer creature parts (see fine.py, which writes them): the seven mouths that came with other planets' creatures and the
sniffer: a nibbler with cheek pouches, an ape's muzzle, a trunk, a ring of feelers, a grin, a flower and a snuffling snout.

Each has an "eat" clip of its own beside its bite and its idle. It loops while the creature eats. Its bone "head" is not a bone of the
part: it turns the whole head, on top of the dip that every eater makes (core/look/HomeFace)."""
from fine import *  # noqa: F401,F403
from fine_mouths import tooth, older, curve

UP = lambda c: abs(c.n[1]) < 0.5
WET = lambda t=1.6: (lambda c: ramp(GUM, t + (0.7 if c.fx in (0, c.fw - 1) else 0)))
HOLE = lambda c: ramp(DARK, 4)


def done(s, reach, diet):
    s.check(); finish(s.p, "MOUTH", reach, "mouths", view="mouth", diet=diet, min_w=64); grain(s.p.name)


def loop(s, length, bones):
    if "head" in bones: bones = {**bones, "head": [(t, [-v[0], v[1], v[2]]) for t, v in bones["head"]]}                             # here down is plus, in the clip it is minus
    s.clip("eat", length, bones, loop=True)


def beat(times, a, b=(0, 0, 0)):
    """Keys that go from b to a and back at each of the times: (start, top, end)."""
    out = [(0, list(b))]
    for t0, t1, t2 in times: out += [(t0, list(b)), (t1, list(a)), (t2, list(b))]
    seen = {}
    for t, v in out: seen[round(t, 3)] = v
    return sorted(seen.items())


def mouth_small():
    """A nibbler: a button of a nose over two round whisker pads and a split lip, two front teeth, a small chin, and cheek pouches
    that fill as it eats."""
    fluff = limb("fur", 21)

    def pad(c):
        if UP(c) and c.fy >= c.fh - 1: return ramp(DARK, 3)
        if abs(c.n[0]) > 0.5 and c.fy == 2 and c.fx % 2: return ramp(DARK, 2.4)                                    # the roots of the whiskers
        return (max(0, c.tone - 0.7 + fur(c, 4) * 0.5), A)
    s = Sculpt("mouth_small", fluff)
    s.box("socket", (-4, 0, -2.6), (8, 5, 5)); s.box("socket", (-2, 1.6, -5.4), (4, 3, 6), rot=(-14, 0, 0), pivot=(0, 4, -5))
    n = s.bone("nose", "socket", pivot=(0, 3, -5)); s.box(n, (-1.5, 2.6, -6.6), (3, 2, 2), mat=lambda c: ramp(GUM, 0.2 + c.tone * 0.35) if not (c.n[2] < -0.5 and c.fy >= 1 and c.fx in (0, c.fw - 1)) else ramp(DARK, 3.6))
    s.box("socket", (-0.5, 0.2, -6), (1, 3, 1), mat=lambda c: ramp(DARK, 3))
    for x in (1, -1):
        w = s.bone("pad" + "lr"[x > 0], "socket", pivot=(x * 1.6, 1.4, -4))
        s.box(w, (x * 1.75 - 1.5, -0.2, -5.8), (3, 3, 4), mat=pad, rot=(0, -x * 12, -x * 4), pivot=(x * 1.6, 1, -4))
        for a, y in ((16, 1.9), (-4, 1.3), (-22, 0.7)): s.plane(w, (min(x * 3, x * 9), y, -4.4), (6, 1, 0), ["vvuuuu" if x > 0 else "uuuuvv"], TEETH, rot=(0, -x * 26, x * a), pivot=(x * 3, y, -4.4))
        c = s.bone("pouch" + "lr"[x > 0], "socket", pivot=(x * 2, 1, 1))
        s.box(c, (x * 3.5 - 1.5, -1.6, -3), (3, 4, 5), "belly", rot=(0, 0, x * 8), pivot=(x * 3, 1, 0)); s.box(c, (x * 4.2 - 1, -1, -2.2), (2, 3, 3), "belly", rot=(0, 0, x * 8), pivot=(x * 3, 1, 0))
        s.box("socket", (x * 0.6 - 0.5, -1.6, -5.4), (1, 2, 1), mat=lambda c: ramp(BONE, 0.2 + 0.8 * (c.fy == c.fh - 1)))
    j = s.bone("jaw", "socket", pivot=(0, 0, 1)); s.box(j, (-2, -2, -4.4), (4, 2, 6), mat=lambda c: ramp(GUM, 1.6) if c.n[1] > 0.5 else (c.tone, A)); s.box(j, (-1.5, -2.6, -3.4), (3, 1, 4), "belly")
    s.clip("bite", 1.0, {"jaw": BITE})
    twitch = {"nose": [(0, [0, 0, 0]), (0.08, [12, 0, 0]), (0.16, [-4, 0, 0]), (0.24, [12, 0, 0]), (0.32, [0, 0, 0]), (0.9, [0, 0, 0])]}
    s.clip("idle", 0.9, twitch)
    q = 0.14; bites = [(i * q, (i + 0.5) * q, (i + 1) * q) for i in range(6)]
    loop(s, 1.4, {"jaw": beat(bites, (-20, 0, 0), (-3, 0, 0)) + [(1.4, [-3, 0, 0])], "nose": beat(bites[::2], (10, 0, 0)) + [(1.4, [0, 0, 0])],
                  "pouchl": [(0, [0, 0, 0]), (0.84, [0, 16, -10]), (1.15, [0, 22, -14]), (1.4, [0, 0, 0])], "pouchr": [(0, [0, 0, 0]), (0.84, [0, -16, 10]), (1.15, [0, -22, 14]), (1.4, [0, 0, 0])],
                  "head": [(0, [-14, 0, 0]), (0.84, [-10, 0, 0]), (1.05, [2, 0, 0]), (1.4, [-14, 0, 0])]})
    done(s, 0.25, "HERBIVORE")


def mouth_muzzle():
    """An ape's muzzle: a broad bare lip that bulges under two wide nostrils, a stripe of colour down the nose with ribbed cheeks beside
    it, and a loose lower lip that does the work."""
    s = Sculpt("mouth_muzzle", limb("fur", 22))

    def lip(c):
        if c.n[1] < -0.5: return ramp(DARK, 3.4)
        crease = UP(c) and c.fy == 1 and c.fx % 5 < 3
        return (max(0, c.tone - 0.5 + 0.9 * crease + smooth(c, 3) * 0.6), A)
    ribs = lambda c: (c.tone + (0.9 if (k := (c.fy if UP(c) else c.fx) % 2) else -0.6), B if k else D)                               # ridges of colour

    def nostrils(c):
        if c.n[2] < -0.5 and c.fy >= c.fh - 2 and c.fx not in (c.fw // 2, (c.fw - 1) // 2): return ramp(DARK, 4)
        return (c.tone - 0.3, D)
    s.box("socket", (-4.5, 0, -2.4), (9, 5, 5)); s.box("socket", (-5, 0.02, -4.6), (10, 3, 6), mat=lip); s.box("socket", (-4, 0.04, -6.6), (8, 3, 4), mat=lip); s.box("socket", (-2.5, 0.5, -7.2), (5, 2, 3), mat=lambda c: (c.tone - 0.6, A))
    s.box("socket", (-1.5, 2.6, -5.6), (3, 3, 7), "mark", rot=(-14, 0, 0), pivot=(0, 5, -4)); s.box("socket", (-3, 2.2, -7.4), (6, 2, 4), mat=nostrils, rot=(-10, 0, 0), pivot=(0, 3, -6))
    for x in (1, -1):
        s.box("socket", (x * 2.6 - 1.5, 1.4, -5.6), (3, 2, 6), mat=ribs, rot=(-12, 0, -x * 18), pivot=(x * 2.6, 3, -4))
        s.box("socket", (x * 4.4 - 1, -2.4, -2), (2, 5, 5), rot=(0, 0, x * 6), pivot=(x * 4, 0, 0))
    j = s.bone("jaw", "socket", pivot=(0, 0, 2)); s.box(j, (-4, -3, -4), (8, 3, 7), mat=GUMMY); s.box(j, (-3, -4, -3), (6, 2, 5), "belly")
    l = s.bone("lip", j, pivot=(0, -1, -4)); s.box(l, (-3.5, -2.6, -6.4), (7, 2, 3), mat=GUMMY); s.box(l, (-2.5, -1.4, -6.8), (5, 1, 2), mat=lambda c: (c.tone - 0.4, A))
    s.box(j, (-2.5, -0.6, -4.4), (5, 1, 1), mat=lambda c: ramp(BONE, 0.6 + 1.6 * (c.fx % 2)))
    s.clip("bite", 1.0, {"jaw": BITE})
    s.clip("idle", 1.6, {"lip": [(0, [0, 0, 0]), (0.3, [-22, 0, 0]), (0.6, [8, 0, 0]), (0.9, [-22, 0, 0]), (1.6, [0, 0, 0])]})
    loop(s, 1.8, {"jaw": [(0, [-4, 0, 0]), (0.25, [-20, 0, 0]), (0.45, [0, 0, 0])] + [(0.45 + 0.225 * i, [(-9, 1)[i % 2], (7, 0, -7, 0)[i % 4], 0]) for i in range(1, 6)] + [(1.8, [-4, 0, 0])],
                  "lip": [(0, [-10, 0, 0]), (0.2, [-34, 0, 0]), (0.45, [14, 0, 0]), (0.9, [-6, 0, 0]), (1.3, [10, 0, 0]), (1.8, [-10, 0, 0])],
                  "head": [(0, [0, 0, 0]), (0.25, [-2, 0, 0]), (0.6, [-26, 0, 6]), (1.05, [-28, 0, -6]), (1.5, [-24, 0, 5]), (1.8, [0, 0, 0])]})
    done(s, 0.3, "HERBIVORE")


def mouth_siphon():
    """A trunk: it grows out of the brow, ringed like an elephant's, thins as it falls and turns up into two soft fingers, over a small
    tucked mouth."""
    s = Sculpt("mouth_siphon", limb("smooth", 23))

    def ringed(k):
        def m(c):
            r = c.fy if UP(c) else c.fx
            if c.n[2] > 0.5: return (c.tone - 0.4 + 0.8 * (r % 2), A)
            return (max(0, c.tone + (1.2 if r % 3 == 2 else -0.2) - 0.1 * k), B)
        return m
    s.box("socket", (-4, 0, -2.6), (8, 5, 5)); s.box("socket", (-3, 0.6, -4.8), (6, 5, 4), rot=(-12, 0, 0), pivot=(0, 5, -3))
    b, y, tr = "socket", 4.6, []
    for i, (l, w, rx) in enumerate(((5, 5, 24), (4, 4, -14), (4, 3, -10), (3, 3, 14), (3, 2, 26), (3, 2, 30))):
        b = s.bone(f"trunk{i}", b, pivot=(0, y, -5), rot=(rx, 0, 0)); tr.append(b)
        s.box(b, (-w / 2, y - l, -5 - w / 2), (w, l + 1, w), mat=ringed(i)); y -= l
    s.box(b, (-1.5, y - 0.8, -6.5), (3, 1, 3), mat=lambda c: ramp(GUM, 2.4) if c.n[1] < -0.5 else (c.tone, D))
    for z, r in ((-6.3, 14), (-4.7, -10)): s.box(b, (-0.5, y - 2.4, z), (1, 2, 1), "mark", rot=(r, 0, 0), pivot=(0, y - 0.6, z))
    j = s.bone("jaw", "socket", pivot=(0, 0, 1)); s.box(j, (-2.5, -2, -4), (5, 2, 6), mat=GUMMY); s.box(j, (-1.5, -2.8, -4.4), (3, 2, 4), "belly")
    for x in (1, -1): s.box("socket", (x * 3.4 - 1, -1.8, -2), (2, 4, 4), "belly", rot=(0, 0, x * 8), pivot=(x * 3, 0, 0))
    T = lambda *k: [(t, [a, 0, 0]) for t, a in k]
    s.clip("idle", 3.0, {"trunk1": [(0, [0, 0, 0]), (1.0, [6, 0, 10]), (2.0, [-4, 0, -10]), (3.0, [0, 0, 0])], "trunk4": T((0, 0), (1.0, 24), (2.0, -16), (3.0, 0))})
    s.clip("bite", 1.0, {"trunk0": T((0, 0), (0.4, 40), (1, 0)), "trunk2": T((0, 0), (0.4, 26), (1, 0))})
    loop(s, 2.4, {"trunk0": T((0, 6), (0.5, 14), (0.8, 10), (1.3, 4), (1.9, 4), (2.4, 6)), "trunk1": T((0, 4), (0.5, 12), (0.8, 12), (1.3, -26), (1.9, -26), (2.4, 4)),
                  "trunk2": T((0, 4), (0.5, 8), (0.8, 6), (1.3, -48), (1.9, -48), (2.4, 4)), "trunk3": T((0, 0), (0.5, -8), (0.8, 6), (1.3, -58), (1.9, -58), (2.4, 0)),
                  "trunk4": T((0, 0), (0.5, -30), (0.8, 26), (1.3, -64), (1.9, -58), (2.4, 0)), "trunk5": T((0, 0), (0.5, -34), (0.8, 34), (1.3, -40), (1.6, -60), (1.9, -30), (2.4, 0)),
                  "jaw": T((0, 0), (1.0, 0), (1.3, -26), (1.55, -26), (1.7, 0), (1.85, -10), (2.0, 0), (2.15, -10), (2.3, 0), (2.4, 0)),
                  "head": T((0, -20), (0.6, -16), (1.3, -40), (1.9, -40), (2.4, -20))})
    done(s, 0.45, "HERBIVORE")


def mouth_tendrils():
    """A ring of feelers: a soft hood drawn down round a small black beak, four short arms before it, and at each side one long arm that
    ends in a paddle with suckers."""
    s = Sculpt("mouth_tendrils", limb("smooth", 24))

    def arm(i, n):
        def m(c):
            if c.n[2] > 0.5: return (c.tone - 1.2, A) if c.fy % 2 == 0 else (c.tone + 0.3, D)                                       # suckers, on the side that faces the beak
            return (c.tone + (0.5 if c.fy % 3 == 0 else 0), B if i < n - 1 else D)
        return m
    s.box("socket", (-4.5, 0.4, -2.6), (9, 5, 5)); s.box("socket", (-3.5, 1, -4.8), (7, 4, 4), rot=(-14, 0, 0), pivot=(0, 5, -3))
    s.box("socket", (-4, -0.4, -4), (8, 2, 5), "mark"); s.box("socket", (-2.5, -1, -3), (5, 2, 4), mat=WET(2))
    j = s.bone("jaw", "socket", pivot=(0, -0.6, 0)); horny = lambda c: ramp(DARK, 1 + c.tone * 0.9)
    s.box("socket", (-1.5, -2.4, -2.8), (3, 2, 3), mat=horny); s.box("socket", (-0.5, -3.6, -3.2), (1, 3, 1), mat=horny, rot=(12, 0, 0), pivot=(0, -1, -3)); s.box(j, (-1, -2.8, -1), (2, 2, 2), mat=horny)
    bite, idle, eat = {}, {}, {}
    def feel(name, at, steps, mat): curve(s, name, "socket", at, steps, mat)
    for i, (x, z, rz) in enumerate(((-3, -3.4, -20), (-1.1, -4.6, -6), (1.1, -4.6, 6), (3, -3.4, 20))):
        inner = i in (1, 2); n = f"feel{i}_"; feel(n, (x, 0.6, z), [(3, 2, (30 if inner else 12, 0, rz)), (3, 2, (-26, 0, -rz * .4)), (2, 1, (-10 if inner else 10, 0, rz * .5)), (3, 1, (46, 0, rz))], arm)
        bite[n + "0"] = [(0, [0, 0, 0]), (0.35, [70, 0, 0]), (0.5, [70, 0, 0]), (0.7, [-10, 0, 0]), (1, [0, 0, 0])]
        idle[n + "1"] = [(0, [0, 0, 0]), (0.5 + 0.12 * i, [18, 0, 8]), (1.4 + 0.1 * i, [-12, 0, -8]), (2.6, [0, 0, 0])]
        t = (0, 0.5, 0.25, 0.75)[i] * 0.8
        wave = lambda a, b: [(0, None)] and sorted({round((t + d) % 1.6, 3): [v, 0, 0] for d, v in ((0, a), (0.3, a), (0.6, b), (0.95, b), (1.2, 0))}.items())
        def closed(ks):
            (t0, v0), (t1, v1) = ks[0], ks[-1]; g = t0 + 1.6 - t1; k = (1.6 - t1) / g if g else 0
            edge = [a + (b - a) * k for a, b in zip(v1, v0)]; return ([(0, edge)] if t0 > 0 else []) + ks + [(1.6, edge if t0 > 0 else v0)]
        eat[n + "0"] = closed(wave(38, -6)); eat[n + "1"] = closed(wave(10, -48)); eat[n + "2"] = closed(wave(-6, -52)); eat[n + "3"] = closed(wave(-20, -40))
    paddle = lambda c: ((c.tone - 1, A) if (c.fx + c.fy) % 2 else (c.tone + 0.4, D)) if c.n[2] > 0.5 else (c.tone - 0.2, D)
    for x in (1, -1):
        n = "long" + "lr"[x > 0]; feel(n, (x * 4.2, 1.6, -2.4), [(4, 2, (22, 0, x * 26)), (4, 1, (-4, 0, -x * 16)), (4, 1, (-6, 0, -x * 12))], arm)
        b = s.bone(n + "3", n + "2", pivot=(x * 4.2, -10.4, -2.4), rot=(26, 0, -x * 6)); s.box(b, (x * 4.2 - 1, -14, -2.9), (2, 4, 1), mat=paddle); s.box(b, (x * 4.2 - 1.5, -13.4, -2.94), (3, 2, 1), mat=paddle)
        bite[n + "0"] = [(0, [0, 0, 0]), (0.35, [80, 0, 0]), (0.5, [80, 0, 0]), (0.7, [-10, 0, 0]), (1, [0, 0, 0])]
        idle[n + "1"] = [(0, [0, 0, 0]), (0.8, [16, 0, x * 8]), (1.7, [-10, 0, -x * 8]), (2.6, [0, 0, 0])]
        P = lambda *k: [(t, [a, 0, x * z]) for t, a, z in k]
        up = 0 if x > 0 else 0.8                                                                                                   # one reaches while the other brings
        ph = lambda ks: closed(sorted({round((t + up) % 1.6, 3): v for t, v in ks}.items()))
        eat[n + "0"] = ph(P((0, 48, 6), (0.35, 40, 0), (0.75, 6, -20), (1.2, 10, -8))); eat[n + "1"] = ph(P((0, 14, 0), (0.35, 6, 0), (0.75, -50, -10), (1.2, -20, 0)))
        eat[n + "2"] = ph(P((0, 6, 0), (0.35, -10, 0), (0.75, -78, 0), (1.2, -30, 0))); eat[n + "3"] = ph(P((0, 14, 0), (0.35, -40, 0), (0.75, -60, 0), (1.2, 0, 0)))
    eat["jaw"] = [(round(0.1 * i, 2), [-16 if i % 4 == 2 else 0, 0, 0]) for i in range(17)]; eat["head"] = [(0, [-14, 0, 4]), (0.8, [-14, 0, -4]), (1.6, [-14, 0, 4])]
    s.clip("bite", 1.0, bite); s.clip("idle", 2.6, idle); loop(s, 1.6, eat)
    done(s, 0.4, "CARNIVORE")


def mouth_grin():
    """A grin: a wide shovel of an underjaw whose lip curls up at both corners, one row of uneven teeth locked into another all the way
    round it, and two short tusks."""
    s = Sculpt("mouth_grin", limb("scales", 25))

    def upper(c):
        if c.n[1] < -0.5: return ramp(GUM, 2.4)
        if UP(c) and c.fy == c.fh - 1: return ramp(GUM, 1)
        return s.material(c)

    def under(c):
        if c.n[1] > 0.5: return ramp(GUM, 1.6)
        if UP(c) and c.fy == 0: return ramp(GUM, 0.8)
        return (c.tone + scales(c, 5) * 0.8 + 0.2, A)
    s.box("socket", (-5, 0.8, -3), (10, 2, 6), mat=upper); s.box("socket", (-4.5, 0.82, -5.4), (9, 2, 5), mat=upper); s.box("socket", (-3, 1.4, -3), (6, 4, 6))
    s.box("socket", (-2.5, 2.2, -5.8), (5, 2, 7), rot=(-12, 0, 0), pivot=(0, 4, -4)); s.box("socket", (-4, -2.4, -4), (8, 4, 6), mat=lambda c: ramp(GUM, 3.4))
    for x in (1, -1): s.box("socket", (x * 1.4 - 0.5, 3, -6), (1, 1, 1), mat=HOLE, rot=(-12, 0, 0), pivot=(0, 4, -4))
    top = lambda w: ["".join("tuu"[(i * 5) % 3] if i % 3 != 2 else "v" for i in range(w)), "".join("ttu"[(i * 7) % 3] if i % 3 != 2 else "." for i in range(w)), "".join("u" if i % 3 == (i // 3) % 2 else "." for i in range(w))]
    low = lambda w: ["".join("u" if i % 3 == 1 + (i // 3) % 2 - 1 else "." for i in range(w)), "".join("t" if i % 3 != 1 else "." for i in range(w)), "".join("uvv"[i % 3] for i in range(w))]
    s.plane("socket", (-4, -1.4, -5.2), (8, 3, 0), top(8), TEETH)
    for x in (1, -1): s.plane("socket", (x * 4.3, -1.4, -5.2), (0, 3, 6), top(6), TEETH)
    j = s.bone("jaw", "socket", pivot=(0, -0.4, 2)); s.box(j, (-5.5, -4.2, -5.6), (11, 3, 8), mat=under); s.box(j, (-4.5, -4, -7), (9, 3, 3), mat=under); s.box(j, (-4, -5.6, -5), (8, 2, 6), "belly")
    s.plane(j, (-4, -1.4, -6.4), (8, 3, 0), low(8), TEETH)
    for x in (1, -1):
        s.plane(j, (x * 4.9, -1.4, -5.4), (0, 3, 6), low(6), TEETH)
        s.box(j, (x * 5 - 1, -3.6, -2.6), (2, 5, 5), mat=under, rot=(-16, 0, x * 6), pivot=(x * 5, -1, 0))                                # the corner, curling up the cheek
        curve(s, "tusk" + "lr"[x > 0], j, (x * 5.4, -2.6, -5.6), [(3, 2, (4, 0, -x * 34)), (2, 1, (0, 0, x * 40))], lambda i, n: lambda c: ramp(BONE, c.tone * 0.5 + 0.8 * (1 - i)), sign=1)
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-34, 0, 0]), (0.44, [-34, 0, 0]), (0.5, [4, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 1.4, {"jaw": [(0, [0, 0, 0]), (0.25, [-10, 0, 0]), (0.32, [2, 0, 0]), (0.6, [0, 5, 0]), (0.85, [0, -5, 0]), (1.1, [0, 0, 0]), (1.4, [0, 0, 0])]})
    loop(s, 2.0, {"jaw": [(0, [-30, 0, 0]), (0.14, [2, 0, 0]), (0.36, [-26, 0, 0]), (0.48, [2, 0, 0]), (0.7, [-26, 0, 0]), (0.82, [2, 0, 0]), (1.1, [-40, 0, 0]), (1.4, [-40, 0, 0]), (1.52, [2, 0, 0]), (1.75, [0, 0, 0]), (2.0, [-30, 0, 0])],
                  "head": [(0, [0, 0, 0]), (0.14, [14, 0, 8]), (0.36, [2, 0, 4]), (0.48, [14, 0, -8]), (0.7, [2, 0, 0]), (0.82, [14, 0, 0]), (1.1, [-58, 0, 0]), (1.52, [-62, 0, 0]), (1.7, [-40, 0, 0]), (2.0, [0, 0, 0])]})
    done(s, 0.3, "CARNIVORE")


def mouth_petals():
    """A flower: five thick petals folded shut into a pointed bud on a soft neck. They fold back in two joints, red inside, veined, and
    rimmed with small teeth, round a throat."""
    s = Sculpt("mouth_petals", limb("smooth", 26))

    def petal(k):
        def m(c):
            if c.n[2] < -0.5:                                                                                                       # the inside
                edge = c.fx in (0, c.fw - 1)
                return ramp(BONE, 0.6) if edge and c.fy % 2 == k % 2 else ramp(GUM, 1.7 if c.fx == c.fw // 2 else 0.6 + (0.6 if hash2(c.fx, c.fy, k, 5) < 0.3 else 0))
            if c.n[2] > 0.5: return (c.tone - 0.7 + (1.1 if c.fx in (0, c.fw - 1) else 0) + (0.7 if c.fx == c.fw // 2 else 0), D if k or c.fx in (0, c.fw - 1) else B)
            return (c.tone, D)
        return m
    s.box("socket", (-4, -0.4, -2.4), (8, 6, 5)); s.box("socket", (-3, 0, -4.4), (6, 5, 4)); s.box("socket", (-2.5, 0.5, -5), (5, 4, 2), mat=lambda c: ramp(GUM, 3.6) if c.n[2] < -0.5 else (c.tone, A))
    clips = {"bite": {}, "idle": {}, "eat": {}}
    for i in range(5):
        a = i * 72; t = s.bone(f"turn{i}", "socket", pivot=(0, 2.5, -4), rot=(0, 0, a))
        b = s.bone(f"petal{i}", t, pivot=(0, 4.5, -4.4), rot=(-94, 0, 0)); s.box(b, (-2, 4.3, -4.9 + 0.01 * i), (4, 5, 1), mat=petal(0)); s.box(b, (-1, 4.6, -4.2), (2, 4, 1))
        q = s.bone(f"point{i}", b, pivot=(0, 9, -4.4), rot=(-38, 0, 0)); s.box(q, (-1.5, 8.8, -4.86 + 0.01 * i), (3, 3, 1), mat=petal(1)); s.box(q, (-0.5, 11.4, -4.9), (1, 1, 1), "tooth")
        clips["bite"][b] = [(0, [0, 0, 0]), (0.3, [108, 0, 0]), (0.45, [108, 0, 0]), (0.6, [-4, 0, 0]), (1, [0, 0, 0])]; clips["bite"][q] = [(0, [0, 0, 0]), (0.3, [50, 0, 0]), (0.45, [50, 0, 0]), (0.55, [-10, 0, 0]), (1, [0, 0, 0])]
        d = 0.06 * i; clips["idle"][b] = [(0, [0, 0, 0]), (1.0 + d, [18, 0, 0]), (1.6 + d, [12, 0, 0]), (2.6, [0, 0, 0])]; clips["idle"][q] = [(0, [0, 0, 0]), (1.1 + d, [26, 0, 0]), (2.6, [0, 0, 0])]
        g = 0.03 * i                                                                                                               # opens, closes over the food, and gulps three times
        clips["eat"][b] = [(0, [0, 0, 0]), (0.35, [106, 0, 0]), (0.6, [100, 0, 0]), (0.8, [0, 0, 0]), (1.0 + g, [20, 0, 0]), (1.2, [0, 0, 0]), (1.4 + g, [18, 0, 0]), (1.6, [0, 0, 0]), (1.8 + g, [14, 0, 0]), (2.0, [0, 0, 0]), (2.2, [0, 0, 0])]
        clips["eat"][q] = [(0, [0, 0, 0]), (0.35, [56, 0, 0]), (0.6, [40, 0, 0]), (0.75, [-6, 0, 0]), (1.1 + g, [-4, 0, 0]), (2.2, [0, 0, 0])]
    s.clip("bite", 1.0, clips["bite"]); s.clip("idle", 2.6, clips["idle"])
    loop(s, 2.2, {**clips["eat"], "head": [(0, [-24, 0, 0]), (0.35, [-10, 0, 0]), (0.65, [-2, 0, 0]), (0.8, [-2, 0, 0]), (1.1, [-30, 0, 0]), (1.6, [-36, 0, 0]), (2.2, [-24, 0, 0])]})
    done(s, 0.35, "CARNIVORE")


def mouth_snuffler():
    """A sniffer's snout: a long, wide, soft nose that hangs over a small mouth, two great round nostrils at its end with a tuft of
    moss-like hair between, and folds of loose skin at the cheek."""
    s = Sculpt("mouth_snuffler", limb("fur", 27))

    def soft(c):
        if c.n[1] < -0.5: return (c.tone - 0.4, A)
        return (max(0, c.tone - 0.5 + (0.9 if UP(c) and c.fy % 3 == 2 and hash2(c.fx // 3, c.fy, 7) < 0.7 else 0)), A)

    def end(c):
        if c.n[2] < -0.5: return (c.tone - 0.6 + 0.9 * (c.fy == c.fh - 1), D)
        return (max(0, c.tone - 0.4 + 0.5 * (c.fy % 3 == 2)), A)

    def nostril(c): return ramp(DARK, 4) if c.n[2] < -0.5 and 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else (max(0, c.tone - 0.8), D)
    s.box("socket", (-4.5, 0, -2.6), (9, 5, 5)); s.box("socket", (-4, 0.4, -5), (8, 4, 5), mat=soft)
    n = s.bone("nose", "socket", pivot=(0, 3, -4), rot=(-16, 0, 0)); s.box(n, (-4.5, -0.4, -9), (9, 4, 6), mat=soft); s.box(n, (-3.5, 2.8, -9.4), (7, 1, 10), "skin")
    e = s.bone("tip", n, pivot=(0, 3, -8.4), rot=(-18, 0, 0)); s.box(e, (-5.5, -1.4, -11.6), (11, 4, 4), mat=end); s.box(e, (-4, -2.6, -11.2), (8, 6, 3), mat=end); s.box(e, (-1.5, -2, -12.6), (3, 4, 2), mat=end)
    for x in (1, -1):
        h = s.bone("nostril" + "lr"[x > 0], e, pivot=(x * 2.6, 1, -11.5)); s.box(h, (x * 3.4 - 2, -1, -12.8), (4, 4, 2), mat=nostril, rot=(0, -x * 10, -x * 6), pivot=(x * 3, 1, -12))
        s.box("socket", (x * 4.4 - 1, -2.4, -3), (2, 5, 5), "belly", rot=(0, 0, x * 8), pivot=(x * 4, 0, 0))
        s.plane(n, (x * 4.6, -2, -8.6), (0, 3, 6), ["wwwwww", "wgwwgw", ".w..g."], FR)
    s.plane(n, (0, 3.6, -9), (0, 3, 9), quills(9, 3, [(i * 3, 0, 50, 3, 1.4, -20) for i in range(3)], tip="e", at=0.5), FR)
    j = s.bone("jaw", "socket", pivot=(0, 0, 1)); s.box(j, (-3, -2.4, -6.4), (6, 2, 9), mat=GUMMY); s.box(j, (-2, -3.2, -5), (4, 1, 6), "belly")
    s.clip("bite", 1.0, {"jaw": BITE, "nose": [(0, [0, 0, 0]), (0.3, [18, 0, 0]), (0.5, [-4, 0, 0]), (1, [0, 0, 0])]})
    sniff = lambda n, q, a: [(round(i * q / 2, 3), [0, 0 if i % 2 == 0 else a, 0]) for i in range(2 * n + 1)]
    s.clip("idle", 1.2, {"nose": [(0, [0, 0, 0]), (0.2, [10, 0, 0]), (0.4, [2, 0, 0]), (0.6, [10, 0, 0]), (0.8, [2, 0, 0]), (1.2, [0, 0, 0])], "nostrill": sniff(4, 0.25, 14) + [(1.2, [0, 0, 0])], "nostrilr": sniff(4, 0.25, -14) + [(1.2, [0, 0, 0])]})
    # sweeps the ground both ways with its nose, sniffing, pushes under something, then lifts its head and chews
    loop(s, 3.2, {"nose": [(0, [0, 0, 0]), (0.3, [-8, 0, 0]), (0.6, [0, 0, 0]), (0.9, [-8, 0, 0]), (1.2, [0, 0, 0]), (1.4, [-10, 0, 0]), (1.65, [24, 0, 0]), (2.0, [12, 0, 0]), (3.2, [0, 0, 0])],
                  "tip": [(0, [0, 0, 0]), (1.3, [-6, 0, 0]), (1.65, [22, 0, 0]), (2.1, [4, 0, 0]), (3.2, [0, 0, 0])], "nostrill": sniff(5, 0.26, 16) + [(3.2, [0, 0, 0])], "nostrilr": sniff(5, 0.26, -16) + [(3.2, [0, 0, 0])],
                  "jaw": [(0, [0, 0, 0]), (1.4, [0, 0, 0]), (1.65, [-26, 0, 0]), (1.85, [0, 0, 0]), (2.05, [-14, 5, 0]), (2.25, [0, 0, 0]), (2.45, [-14, -5, 0]), (2.65, [0, 0, 0]), (2.85, [-12, 5, 0]), (3.05, [0, 0, 0]), (3.2, [0, 0, 0])],
                  "head": [(0, [-10, 0, 0]), (0.35, [-8, 26, 0]), (1.05, [-8, -26, 0]), (1.4, [-4, 0, 0]), (1.7, [-12, 0, 0]), (2.1, [-34, 0, 0]), (2.8, [-34, 0, 0]), (3.2, [-10, 0, 0])]})
    done(s, 0.4, "HERBIVORE")


ALL = [mouth_small, mouth_muzzle, mouth_siphon, mouth_tendrils, mouth_grin, mouth_petals, mouth_snuffler]
