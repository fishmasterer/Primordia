"""The wings, drawn in the finer art: an arm of flesh and hide that thins from the shoulder out, over skin with ribs, veins and a dark hem,
or over rows of solid feathers.

Same bones as the wings they replace (core/look/LocomotionLook folds, beats and glides them by name), so whatever wears one moves as before.
Measures are the sheet's own pixels, one and a half to a model pixel. Drawn spread: +X out to the tip, -Z the front.
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from fine import B, A, D, Sculpt, limb, ramp, hash2, grain, finish, fl, BONE, DARK  # noqa: E402
from limbs import skin, hem, away  # noqa: E402
from sculpt import grey_of  # noqa: E402

def tier(name, t): return name if t == 1 else f"{name}_{t}"


EMBER = ((255, 226, 120), (255, 150, 44), (206, 66, 22))


# ------------------------------------------------------------------------------------------------ bones

def run(s, bone, a, b, w, h, tag="skin", mat=None, start=0.0, end=1.0, y=0.0, over=0.6):
    """A length of limb on the line from joint a to joint b, (x, z), from `start` to `end` of the way."""
    L = math.dist(a, b); n = max(1, round(L * (end - start) + over))
    s.box(bone, (a[0] + L * start, y - h / 2, a[1] - w / 2), (n, h, w), tag, rot=(0, -away(a, b), 0), pivot=(a[0], 0, a[1]), mat=mat)


def taper(s, bone, a, b, steps, mat=None):
    """A limb that thins: steps of (from, to, across, tall)."""
    for i, (t0, t1, w, h) in enumerate(steps): run(s, bone, a, b, w, h, mat=mat, start=t0, end=t1, y=0.02 * i)


def finger(c):
    """A finger bone: hide with a lit upper edge, turning to bare horn at its end."""
    t = c.tone + (0.5 if c.n[1] < -0.5 else 0)
    return (max(0, t - (0.7 if c.n[1] > 0.5 and c.fy == c.fh - 1 else 0)), D)


def nail(c): return ramp(BONE, c.tone + 0.6 - 1.2 * (c.fx / max(1, c.fw)))


def claw(s, bone, at, yaw, l=4, w=2):
    """A hooked claw in two lengths, pointing `yaw` degrees out from straight ahead."""
    x, z = at; k = dict(rot=(0, -yaw, 0), pivot=(x, 0, z))
    s.box(bone, (x - w / 2, -w / 2, z - l / 2 - 1), (w, w, l // 2 + 1), mat=lambda c: ramp(BONE, c.tone + 1.2), **k)
    s.box(bone, (x - 0.5, -w / 2 - 0.5, z - l - 0.6), (1, 1, l // 2 + 1), mat=lambda c: ramp(BONE, c.tone - 0.6), **k)


# ------------------------------------------------------------------------------------------------ skin

def line(p, a, b):
    """How far p is from the line a to b, and how far along it, 0 to 1."""
    dx, dz = b[0] - a[0], b[1] - a[1]; t = max(0, min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / (dx * dx + dz * dz)))
    return math.dist(p, (a[0] + dx * t, a[1] + dz * t)), t


def nails(s, at, fingers, long=3):
    """Bare horn past the end of each strut: (bone, from joint, to joint)."""
    for b, a, c in fingers:
        L = math.dist(at[a], at[c]); run(s, b, at[a], at[c], 1, 1, mat=lambda c: ramp(BONE, c.tone - 0.4), start=(L - 1) / L, end=(L + long) / L, y=-0.3)


TIPS = [("wing_tip", "knuckle", "tip1"), ("wing_finger_2", "wrist", "tip2"), ("wing_finger_3", "wrist", "tip3")]


def web(at, ends, ribs, dip, seed=1, hem_ch=A, band=None, root=0.30, ch=A, ragged=False):
    """Paints the skin: hide-coloured where it leaves the arm, then thin and pale, darker in the hollow behind each rib and lit in front of it,
    with veins that fork toward a dark hem. band: a stripe of the third colour inside the hem, (from, to) px. ch: the skin's own colour. ragged: nicks along the edge."""
    edge = hem([at[n] for n in ends], dip)
    arm = [(at["root"], at["elbow"]), (at["elbow"], at["wrist"])]
    span = max(q[0] for q in at.values())

    def fn(x, z):
        d = edge(x, z); p = (x, z)
        if d < 0: return None
        if ragged: d -= 3.4 * max(0, hash2(fl(x * 0.8 + z * 0.3) // 2, seed, 7) - 0.62) / 0.38
        if d < 0: return None
        near, hollow = 9e9, 0
        for a, b in ribs:
            e, t = line(p, at[a], at[b]); side = (at[b][0] - at[a][0]) * (z - at[a][1]) - (at[b][1] - at[a][1]) * (x - at[a][0])
            if e < near: near, hollow = e, side
        up = min(line(p, a, b)[0] for a, b in arm); wob = (hash2(fl(x), seed) - 0.5) * 2.4 + math.sin(x * 0.7) * 0.8
        t = 2.3 - 0.9 * min(1, up / (span * 0.45))
        if near < 1.6: t += 0.5
        elif near < 5: t += 0.6 if hollow > 0 else -0.5
        # veins: thin lines that run back from the arm and lean outward, each broken here and there
        v = (x + z * 0.42 + 1.4 * math.sin(z * 0.5 + seed)) % 6.5
        if v < 1 and up > 4 and hash2(fl(x + z * 0.42) // 6, fl(z) // 4, seed) < 0.75: t += 0.9
        if d < 1.3: return (3.6, hem_ch)
        if d < 2.3: return (t + 0.9, hem_ch)
        if band and band[0] <= d + wob * 0.35 < band[1]: return (t + 0.2, D)
        if up < span * root * (0.45 + 0.2 * hash2(fl(x) // 2, seed, 2)) + wob * 0.4 - 2: return (min(4, t + 0.9), B)
        if up < span * root * 0.62 + wob * 0.6 - 2: return (t + 0.7, ch)
        return (t, ch)
    return fn


def greyed(paint):
    """The same painter, answering in greys as a plane wants them."""
    def fn(x, z):
        r = paint(x, z); return r if r is None or r[0] == "fixed" else (grey_of(r[0]), r[1])
    return fn


def fingered(s, at, paint, glow=None, rib=False):
    """The bones and skin that all wings with fingers share: at gives the joints of the spread wing by name."""
    s.bone("wing_arm"); s.bone("wing_fore", "wing_arm", (at["elbow"][0], 0, at["elbow"][1])); w = (at["wrist"][0], 0, at["wrist"][1]); s.bone("wing_hand", "wing_fore", w)
    for i in (1, 2, 3): s.bone(f"wing_finger_{i}", "wing_hand", w)
    s.bone("wing_tip", "wing_finger_1", (at["knuckle"][0], 0, at["knuckle"][1]))
    who = {"root": "socket", "flank": "socket", "elbow": "wing_arm", "wrist": "wing_fore", "knuckle": "wing_finger_1", "tip1": "wing_tip", "tip2": "wing_finger_2", "tip3": "wing_finger_3"}
    pieces = [("root", "elbow", "flank"), ("elbow", "tip3", "flank"), ("elbow", "wrist", "tip3"), ("wrist", "tip2", "tip3"), ("wrist", "knuckle", "tip2"), ("knuckle", "tip1", "tip2")]
    if rib:
        s.bone("wing_rib", "wing_arm", (at["elbow"][0], 0, at["elbow"][1])); who["tip4"] = "wing_rib"
        pieces[1:2] = [("elbow", "tip4", "flank"), ("elbow", "tip3", "tip4")]
    for i, names in enumerate(pieces): skin(s.p, f"skin_{i}", [(who[n], at[n]) for n in names], greyed(paint), glow)


def times(k, at): return {n: (x * k, z * k) for n, (x, z) in at.items()}


HAND = {"root": (0, 0), "elbow": (7, 3), "wrist": (14, -2), "knuckle": (22, -1), "tip1": (30, 4), "tip2": (25, 16), "tip3": (14, 18), "flank": (0, 12)}
RIBS = [("wrist", "knuckle"), ("knuckle", "tip1"), ("wrist", "tip2"), ("wrist", "tip3")]
ENDS = ("tip1", "tip2", "tip3", "flank")


def fingers(s, at, w, mat, over=1.0):
    """Three fingers, each thick at the knuckle and thin at its end."""
    taper(s, "wing_finger_1", at["wrist"], at["knuckle"], [(0, 0.5, w + 1, w), (0.4, 1, w, w)], mat); taper(s, "wing_tip", at["knuckle"], at["tip1"], [(0, 0.35, w, w), (0.3, 1, w - 1, w - 1)], mat)
    for i in (2, 3):
        run(s, f"wing_finger_{i}", at["wrist"], at[f"tip{i}"], w, w, mat=mat, end=0.5, y=-0.04 * i); run(s, f"wing_finger_{i}", at["wrist"], at[f"tip{i}"], w - 1, w - 1, mat=mat, start=0.45, y=-0.04 * i, over=over)


def wing_membrane(t=1):
    """A bat's wing: a fleshy arm, a clawed wrist and three long fingers, with a veined skin hung between them that takes the flank's colour at its root.
    The second tier has a spur at the elbow and a second stripe, the third a pair of thumbs, horn at its finger ends and studs along the forearm."""
    s = Sculpt(tier("wing_membrane", t), limb("fur", 21, 0)); s.p.tight = True; at = times(1.85, HAND)
    base = web(at, ENDS, RIBS, 6, 3, band=(3.6, 6)); edge = hem([at[n] for n in ENDS], 6)

    def paint(x, z):
        q = base(x, z)
        return (q[0], D) if q and q[1] == A and t > 1 and 8 <= edge(x, z) + (hash2(fl(x), 3) - 0.5) * 0.8 < (9.4 if t == 2 else 10.4) else q
    fingered(s, at, paint)
    s.box("wing_arm", (-3, -2.5, -2.5), (5, 5, 6)); taper(s, "wing_arm", at["root"], at["elbow"], [(0.05, 0.6, 4, 4), (0.5, 1, 3, 3)])
    s.box("wing_fore", (at["elbow"][0] - 2, -2, at["elbow"][1] - 2), (4, 4, 4)); run(s, "wing_fore", at["elbow"], at["wrist"], 3, 3)
    x, z = at["wrist"]; s.box("wing_hand", (x - 2, -2, z - 2), (4, 4, 4)); claw(s, "wing_hand", (x + 0.6, z - 1.6), 22, 4 + t)
    if t > 1: claw(s, "wing_fore", (at["elbow"][0] - 0.6, at["elbow"][1] - 1.4), -12, 3 + t)
    if t > 2:
        claw(s, "wing_hand", (x + 2.6, z - 0.6), 48, 5); nails(s, at, TIPS)
        for u in (0.35, 0.65): run(s, "wing_fore", at["elbow"], at["wrist"], 2, 2, mat=lambda c: ramp(BONE, c.tone + 0.4), start=u, end=u + 0.1, y=1.8)
    fingers(s, at, 2, finger); finish(s.p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=128); grain(tier("wing_membrane", t))


def wing_dragon(t=1):
    """A dragon's wing: half as large again, an arm of heavy scaled hide with spurs down its front, four struts with bare claws at their ends and a
    skin worn ragged along its hem. The second tier has plates over its forearm, the third a second spur and a crown of horns at the wrist."""
    s = Sculpt(tier("wing_dragon", t), limb("scales", 31, 0)); s.p.tight = True
    at = times(1.62, {"root": (0, 0), "elbow": (10, 5), "wrist": (21, -4), "knuckle": (32, -3), "tip1": (44, 5), "tip2": (38, 21), "tip3": (24, 27), "tip4": (11, 24), "flank": (0, 15)})
    ribs = RIBS + [("elbow", "tip4")]
    fingered(s, at, web(at, ("tip1", "tip2", "tip3", "tip4", "flank"), ribs, 9, 5, hem_ch=B, root=0.16, ch=D, ragged=True), rib=True)
    s.box("wing_arm", (-4, -3.5, -3.5), (7, 7, 8)); taper(s, "wing_arm", at["root"], at["elbow"], [(0.05, 0.6, 6, 6), (0.45, 1, 5, 5)])
    s.box("wing_fore", (at["elbow"][0] - 3, -3, at["elbow"][1] - 3), (6, 6, 6))
    taper(s, "wing_fore", at["elbow"], at["wrist"], [(0, 0.5, 5, 5), (0.4, 1, 4, 4)])
    x, z = at["wrist"]; s.box("wing_hand", (x - 2.5, -2.5, z - 2.5), (5, 5, 5)); claw(s, "wing_hand", (x + 1, z - 1), 24, 8 + t, 3)
    claw(s, "wing_fore", (at["elbow"][0] - 1, at["elbow"][1] - 2), -8, 6, 2)

    def strut(c): return (max(0, c.tone + (0.4 if c.n[1] < -0.5 else -0.2) + (0.5 if fl(c.x) % 5 == 0 else 0)), B)
    fingers(s, at, 3, strut)
    run(s, "wing_rib", at["elbow"], at["tip4"], 3, 3, mat=strut, end=0.5); run(s, "wing_rib", at["elbow"], at["tip4"], 2, 2, mat=strut, start=0.45, over=1)
    nails(s, at, TIPS + [("wing_rib", "elbow", "tip4")], 2 + t)
    plate = lambda c: ramp(BONE, c.tone + 1.2 - (0.8 if c.fx == 0 else 0))
    if t > 1:
        for i in range(3): run(s, "wing_fore", at["elbow"], at["wrist"], 6, 2, mat=plate, start=0.2 + 0.24 * i, end=0.4 + 0.24 * i, y=2.4 - 0.3 * i)
    if t > 2:
        for i, yaw in enumerate((-16, 58)): claw(s, "wing_hand", (at["wrist"][0] - 1 + 3 * i, at["wrist"][1] - 1), yaw, 6)
        for i in range(2): run(s, "wing_arm", at["root"], at["elbow"], 7, 2, mat=plate, start=0.25 + 0.32 * i, end=0.5 + 0.32 * i, y=3.2 - 0.4 * i)
    x, z = at["knuckle"]; s.box("wing_tip", (x - 2, -2, z - 2), (4, 4, 4), mat=strut)
    finish(s.p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=256); grain(tier("wing_dragon", t))


def thermal_sails(t):
    """A short broad wing over basalt ribs, its skin burnt through at the edge to a glowing hem that widens with the tier."""
    name = "thermal_sails" + ("" if t == 1 else f"_{t}"); s = Sculpt(name, limb("scales", 41, 0)); s.p.tight = True
    at = times(1.6, {**HAND, "wrist": (13, -2), "knuckle": (20, -1), "tip1": (28, 4), "tip2": (24, 16), "tip3": (13, 18)})
    base = web(at, ENDS, RIBS, 4.6, 6, root=0.34); edge = hem([at[n] for n in ENDS], 4.6); wide = 1.6 + 1.1 * t

    def ember(x, z): return edge(x, z) - 1.6 * (hash2(fl(x + z) // 2, 5) - 0.4)

    def paint(x, z):
        r = base(x, z)
        if r is None: return None
        d = ember(x, z)
        if d < wide: return ("fixed", EMBER[0 if d < wide * 0.35 else 1 if d < wide * 0.75 else 2])
        if d < wide + 1.6: return ("fixed", (58, 34, 34))
        return r
    fingered(s, at, paint, lambda x, z: 100 if 0 <= edge(x, z) and ember(x, z) < wide else 0)

    def rock(c):
        if t >= 2 and c.n[1] > 0.5 and hash2(fl(c.x), 3, t) < 0.16 * (t - 1): return ("lit", EMBER[1], 190)
        return ramp(DARK, c.tone + (0.6 if hash2(fl(c.x) // 2, fl(c.z), 4) < 0.3 else 0))
    s.box("wing_arm", (-3, -3, -3), (6, 6, 7)); taper(s, "wing_arm", at["root"], at["elbow"], [(0.05, 0.7, 5, 5), (0.5, 1, 4, 4)])
    taper(s, "wing_fore", at["elbow"], at["wrist"], [(-0.08, 0.55, 5, 4), (0.45, 1, 4, 3)], rock)
    x, z = at["wrist"]; s.box("wing_hand", (x - 2, -2, z - 2), (4, 4, 4), mat=rock)
    if t >= 2: claw(s, "wing_hand", (x + 0.6, z - 1.6), 22, 5)
    if t >= 3: claw(s, "wing_fore", (at["elbow"][0] + 3, at["elbow"][1] - 3), 10, 5)
    fingers(s, at, 2, rock, over=-wide); finish(s.p, "WING", 0.75, "nether2", 0.62, 40, True, view="top", min_w=128, glow=True); grain(name)


# ------------------------------------------------------------------------------------------------ feathers

def plume(ox, oz, whole, ch, tip, at=0.72, bars=False, seed=0):
    """A solid feather lying along Z: a pale quill, barbs that slant back from it, one vane darker than the other, and the end in another colour."""
    def m(c):
        u = (c.z - oz) / whole; mid = abs(c.lx - ox) < 0.8
        ch2 = tip if u > at + (0.05 if abs(c.lx - ox) > 1.2 else 0) else ch
        if abs(c.n[1]) < 0.5: return (3.2, ch2)
        t = 1.2 if mid and u < 0.9 else 1.9 if c.lx < ox else 2.5
        if c.n[1] < -0.5:
            t += 0.5
            if ch != A and u < 0.42 + 0.06 * (fl(c.lx - ox) % 2): return (t, A)              # the soft lining under the wing
        if not mid and (fl(c.z) + fl(abs(c.lx - ox))) % 4 == 0: t += 0.5
        if bars and u < at and fl(c.z - oz + seed) % 6 in (4, 5): t += 0.8
        return (t + (0.5 if u > 0.93 else 0), ch2)
    return m


def down(ox, oz, whole, ch):
    """A short soft feather: plain, lit at its root and dark round its end, so that a row of them reads as scallops."""
    def m(c):
        left = whole - (c.z - oz); t = 1.1 + (0.4 if c.lx > ox + 0.8 else 0) + (0.5 if c.n[1] < -0.5 else 0)
        if abs(c.n[1]) < 0.5: return (3.0, ch)
        return (t + (1.5 if left < 1 else 0.7 if left < 2 or left < 3 and abs(c.lx - ox) > 1.4 else 0), ch)
    return m


def feather(s, bone, root, back, w, L, y, ch=B, tip=D, at=0.8, bars=False, seed=0, solid=False):
    """One feather from root, (x, z), pointing `back` degrees round from straight out: a blade and a narrower rounded end."""
    x, z = root; mat = down(x, z, L, ch) if solid else plume(x, z, L, ch, tip, at, bars, seed)
    k = dict(rot=(0, 90 - back, 0), pivot=(x, 0, z))
    if solid: s.box(bone, (x - w / 2, y, z), (w, 1, L), mat=mat, **k); return
    e = 3 if w >= 5 else 2
    s.box(bone, (x - w / 2, y, z), (w, 1, L - e), mat=mat, **k); s.box(bone, (x - w / 2 + 1, y + 0.02, z + L - e - 0.01), (w - 2, 1, e), mat=mat, **k)


def feathered(name, k, quills, fans, tuft, arm, cov, reach, seed, wide=5, bars=False, thumb=0, spur=0):
    """A bird's wing. quills: (x along the hand, back, length) of the long feathers, each on a bone of its own; fans: (bone, x, z, back, length) pairs
    on the forearm; cov: how long the short feathers of each row over their roots are;
    thumb: how many small feathers stand at the wrist; spur: the length of a claw beside them."""
    s = Sculpt(name, limb("fur", seed, 0)); s.p.tight = True
    elbow, wrist, tip = (6 * k, 2.5 * k), (13 * k, -1.5 * k), (17.5 * k, -0.5 * k)
    s.bone("wing_arm"); s.bone("wing_fore", "wing_arm", (elbow[0], 0, elbow[1])); s.bone("wing_hand", "wing_fore", (wrist[0], 0, wrist[1]))
    a, f = arm; s.box("wing_arm", (-a / 2, -a / 2, -a / 2), (a, a, a + 1)); taper(s, "wing_arm", (0, 0), elbow, [(0.05, 0.65, a - 1, a - 1), (0.5, 1, a - 2, a - 2)])
    taper(s, "wing_fore", elbow, wrist, [(-0.1, 0.6, a - 2, a - 2), (0.45, 1, f, f)]); run(s, "wing_hand", wrist, tip, f, f - 1, start=-0.12)

    def row(bone, p, q, back, L, w, y, ch, start=0.0, end=1.0, gap=3.6):
        """Short feathers close side by side along a bone, laid over the roots of the long ones."""
        n = max(2, round(math.dist(p, q) * (end - start) / gap) + 1)
        for i in range(n):
            u = i / (n - 1); t = start + (end - start) * u
            feather(s, bone, (p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t), back[0] + (back[1] - back[0]) * u, w, L + round(math.sin(u * 3)) - i % 2, y - (i % 2) * 0.35, ch, ch, 1, seed=i, solid=True)
    s.bone("wing_tuft", "wing_arm", (3 * k, 0, 1.5 * k))
    for j, (dx, b, L) in enumerate(tuft): feather(s, "wing_tuft", (3 * k + dx, 1.5 * k), b, wide, L, -0.5 - 0.35 * (j % 2), bars=bars, seed=j)
    for name2, x, z, sub in fans:
        s.bone(name2, "wing_fore", (x * k, 0, z * k))
        for j, (dx, b, L) in enumerate(sub): feather(s, name2, (x * k + dx, z * k - dx * 0.5), b, wide, L, -0.5 - 0.35 * (j % 2), bars=bars, seed=j + 2)
    for i, (x, back, L) in enumerate(quills):
        n = f"wing_quill_{i + 1}"; s.bone(n, "wing_hand", (x * k, 0, -k)); feather(s, n, (x * k, -k), back, wide, L, -0.6 - 0.3 * (i % 2), bars=bars, seed=i)
    lay = arm[0] / 2 - 1.6
    row("wing_arm", (0, 0), elbow, (94, 92), cov[0], 5, lay, A, 0.2); row("wing_fore", elbow, wrist, (94, 80), cov[0], 5, lay, A, 0, 0.95); row("wing_hand", wrist, tip, (70, 24), cov[0] - 1, 4, lay - 0.3, A, 0, 0.95)
    if len(cov) > 1: row("wing_arm", (0, 0), elbow, (94, 92), cov[1], 5, lay + 1.1, B, 0.2); row("wing_fore", elbow, wrist, (94, 82), cov[1], 5, lay + 1.1, B, 0, 0.95)
    for i in range(thumb): feather(s, "wing_hand", (wrist[0] + 1 + 1.4 * i, wrist[1] - 1), 24 - 17 * i, 3, round((5 + 2 * i) * k ** 0.5), lay + 0.4 - 0.3 * i, D, A, 0.7)
    if spur: claw(s, "wing_hand", (wrist[0] - 0.5, wrist[1] - f / 2), 14, spur)
    s.check(); finish(s.p, "WING", reach, "arms", 0.62, 40, True, view="top", min_w=128); grain(name)


def wing_feather(t=1):
    """A quick bird's wing: solid flight feathers with dipped ends under a row of soft short ones. The second tier has a second row and a tuft at the
    wrist, the third barred feathers and longer ends."""
    x = (0, 1, 3)[t - 1]
    feathered(tier("wing_feather", t), 1.85, [(13.5, 78, 24 + x), (14.5, 64, 25 + x), (15.5, 49, 25 + x), (16.5, 33, 24 + x), (17, 16, 21 + x)],
              [("wing_fan_1", 7.5, 1.5, [(-2, 95, 18), (2.4, 91, 19)]), ("wing_fan_2", 11, 0, [(-1.4, 88, 20), (3, 83, 22)])],
              [(-3, 96, 15), (1.6, 93, 17)], (5, 3), [10] if t == 1 else [11, 6], 0.75, 51, wide=6, bars=t > 2, thumb=t - 1)


def wing_stub(t=1):
    """A fledgling's wing: a chubby arm in down with short round feathers. It is too small to fly and flutters. It grows a little with each tier: a second
    row of down, then bars and a tuft at the wrist."""
    x = t - 1
    feathered(tier("wing_stub", t), 0.8, [(12.5, 74, 11 + x), (14.5, 48, 11 + x), (16, 20, 9 + x)], [("wing_fan_1", 7.5, 1.5, [(0, 92, 10)]), ("wing_fan_2", 11, 0, [(0, 84, 11)])],
              [(-1, 95, 9)], (5, 3), [6] if t == 1 else [7, 4], 0.4, 23, bars=t > 2, thumb=1 if t > 2 else 0)


def wing_great(t=1):
    """An eagle's wing: broad and long, barred flight feathers with fingered ends, and two rows of short feathers over a heavy arm. The second tier has a
    tuft at the wrist, the third a talon beside it and longer ends."""
    x = (0, 1, 3)[t - 1]
    feathered(tier("wing_great", t), 2.25, [(13.3, 80, 31 + x), (14.4, 66, 33 + x), (15.5, 51, 34 + x), (16.5, 35, 33 + x), (17.2, 18, 30 + x)],
              [("wing_fan_1", 7.2, 1.8, [(-3, 95, 23), (1, 93, 24), (5, 90, 25)]), ("wing_fan_2", 11, 0, [(-2, 88, 26), (2, 85, 27), (6, 82, 29)])],
              [(-5, 96, 19), (-1, 95, 20), (3.4, 93, 21)], (7, 4), [14, 8], 0.75, 53, wide=7, bars=True, thumb=(0, 2, 3)[t - 1], spur=7 if t > 2 else 0)


# ------------------------------------------------------------------------------------------------ insect

def wing_insect(t=1):
    """A dragonfly's four wings: two long narrow blades a side, netted with dark veins, stiff along the front and marked near the tip. They lie back
    flat over the body and blur when they beat. The second tier has a dark band across each blade, the third a second one and an eye near the root."""
    s = Sculpt(tier("wing_insect", t), limb("smooth", 61, 0)); s.p.tight = True
    s.box("socket", (-2.5, -1.6, -3.5), (5, 3, 9))
    for bone, z0, L, W, yaw in (("wing_arm", -1.5, 44, 11, 8), ("wing_hind", 3.5, 37, 13, -10)):
        s.bone(bone, "socket", (0, 0, z0), rot=(0, yaw, 0))

        def wide(x, L=L, W=W, hind=bone == "wing_hind"):
            u = x / L
            if u <= 0 or u >= 1: return 0
            f = min(1, 0.28 + (u / (0.45 if hind else 0.7)) ** 0.8 * 0.75) * math.sqrt(max(0, 1 - max(0, (u - 0.72) / 0.28) ** 2.4)); return W * min(1, f)

        def blade(c, L=L, W=W, z0=z0, wide=wide):
            x, z = c.x, c.z - z0 + 1; w = wide(x)
            if z > w or x < 0: return None
            cell = 5; i = fl(x / cell); j = fl(z / 3 + (i % 2) * 0.5)
            if z > w - 1.1: return (3, B)
            if 0.80 < x / L < 0.90 and z < 3.4: return (1.6, D)                             # the mark near the tip
            if t > 1 and abs(x / L - 0.62 + 0.01 * hash2(fl(z), 5)) < 0.045: return (2.2, D)
            if t > 2:
                if abs(x / L - 0.48 + 0.01 * hash2(fl(z), 8)) < 0.03: return (2.2, D)
                e = math.dist((x, z), (L * 0.3, W * 0.5))
                if e < 3.6: return (0.4, A) if e < 1.3 else (3.6, B) if e < 2.4 else (1.4, D)
            if x < L * 0.16 + hash2(fl(z), 3) * 3: return (2.4, B)
            if fl(x) % cell == 0 and hash2(i, j, 2) < 0.9 or fl(z + (i % 2) * 1.5) % 4 == 0 and z > 1: return (3.3, A)
            return (0.3 + 0.7 * hash2(i, j, 9), A)
        s.box(bone, (0, 0, z0 - 1), (L, 0, W), mat=lambda c, blade=blade: blade(c))
        s.box(bone, (0, -1, z0 - 2), (fl(L * 0.4), 2, 2)); s.box(bone, (L * 0.35, -0.5, z0 - 1.6), (fl(L * 0.55), 1, 1), mat=lambda c: (c.tone + 1.2, B))
    finish(s.p, "WING", 0.75, "arms", 0.62, 40, True, view="top", min_w=128); grain(tier("wing_insect", t))


def tiers(part):
    """The same part, drawn at all three of its tiers."""
    def draw(): [part(t) for t in (1, 2, 3)]
    draw.__name__ = part.__name__
    return draw


ALL = [tiers(p) for p in (wing_membrane, wing_feather, wing_stub, wing_dragon, wing_great, wing_insect, thermal_sails)]

if __name__ == "__main__":
    for p in ALL:
        if p.__name__ in sys.argv[1:] or not sys.argv[1:]: p()
