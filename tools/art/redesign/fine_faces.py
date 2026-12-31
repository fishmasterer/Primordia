"""A starter face for each home body (see fine.py, which writes them): the starter mouth, mouth_basic, drawn as a beak on a bird, jaws
on an ant, a flat smile on a newt. It is one part with one set of stats; core/look/HomeFace picks the drawing by the body it is on.

Each is made for its own head, in the head's own measures over 0.85 (the size a mouth has on a sculpted head), and says how it eats:
the clip "eat" moves its jaws, and its bone "head" the whole head (x up, y to the right, z a tilt; degrees).
"""
from fine import *  # noqa: F401,F403
from fine_bodies_big import plate
from fine_mouths import curve, tooth

SNOUT = ((0xE8, 0xA8, 0x98), (0xC8, 0x80, 0x78), (0x98, 0x58, 0x58), (0x5C, 0x34, 0x3A))
HORNY = ((0xA8, 0x9C, 0x88), (0x86, 0x7A, 0x6A), (0x64, 0x5A, 0x50), (0x48, 0x40, 0x3C), (0x30, 0x2A, 0x2A))


# ------------------------------------------------------------------------------------------------ hides and lips

def mouthed(base, foot=0.0, corner=-2.5, climb=0.45, band=1.5, under=A):
    """The hide of an upper jaw with its lip painted on: a dark line at the foot, a pale band over it, climbing at the corner."""
    def m(c):
        if c.tag != "lip": return base(c)
        if c.n[1] < -0.5: return ramp(DARK, 3.4)
        if c.n[1] > 0.5: return base(c)
        up = c.y - foot - (max(0, c.z - corner) * climb if abs(c.n[0]) > 0.5 else 0)
        if up < 0: return (c.tone + 0.3, under)
        if up < 0.8: return ramp(DARK, 3.4)
        if up < 0.8 + band: return (c.tone + 0.2, A)
        return base(c)
    return m


def gummy(k=0.4, ch=A): return lambda c: ramp(GUM, 1.4) if c.n[1] > 0.5 else (c.tone + k, ch)


def keratin(k=0.0, edge=True):
    """Horn of a bill: grown in long streaks, worn pale at its cutting edge."""
    def m(c):
        if c.n[1] < -0.5: return ramp(GUM, 2)
        if edge and abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(HORNY, 0.2)
        return ramp(HORNY, c.tone * 0.8 + k + (0.7 if hash2(c.fx // 3 if abs(c.n[1]) < 0.5 else c.fx, c.fy if abs(c.n[1]) < 0.5 else c.fy // 3, 91) < 0.25 else 0))
    return m


def billed(k=0.0, ch=D):
    """A bird's bill, in the creature's own colour, darker toward the tip."""
    def m(c):
        if c.n[1] < -0.5: return ramp(GUM, 1.6)
        if abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(BONE, 1 + k)
        return (c.tone + k + (0.5 if hash2(c.fx // 3, c.fy, 92) < 0.18 else 0), ch)
    return m


def pit(c): return ramp(DARK, 3.6)
def wet(c): return ramp(DARK, 0.6 if c.n[1] > 0.5 and 0 < c.fx < c.fw - 1 and c.fy == c.fh - 1 else 2.2 if c.n[1] > 0.5 else 4 if c.n[2] < -0.5 and c.fy >= 1 and c.fx in (0, c.fw - 1) else 2.8)


def pink(c): return ramp(SNOUT, 0.4 if c.n[1] > 0.5 else 3.4 if c.n[2] < -0.5 and c.fy == c.fh - 1 and c.fx in (0, c.fw - 1) else 1.6)


def pad(dots=True):
    """A whisker pad: pale, dotted where the whiskers root, with the lip under it."""
    def m(c):
        if c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(DARK, 3.2)
        if dots and abs(c.n[1]) < 0.5 and c.fy in (1, 2) and (c.fx + c.fy) % 2 == 0 and 0 < c.fx < c.fw - 1: return (c.tone + 1.4, A)
        return (max(0, c.tone - 0.7), A)
    return m


# ------------------------------------------------------------------------------------------------ how they eat

def rows(length, *at):
    """One bone's track from (time, x), (time, x, y) or (time, x, y, z); it ends as it began."""
    k = [(a[0], (list(a[1:]) + [0, 0])[:3]) for a in at]
    return k + ([(length, k[0][1])] if k[-1][0] < length else [])


PECK = 0.9, {"head": rows(0.9, (0, 12), (0.10, -28), (0.2, 14), (0.32, 12), (0.42, -28), (0.52, 16), (0.7, 26), (0.8, 14)), "jaw": rows(0.9, (0, 0), (0.06, -22), (0.11, 0), (0.32, 0), (0.38, -22), (0.43, 0), (0.6, -16), (0.7, 0))}
TEAR = 1.4, {"head": rows(1.4, (0, 0), (0.2, -8), (0.35, 6, 16, 10), (0.5, 4, -16, -10), (0.65, 6, 16, 10), (0.8, 20), (1.1, 8), (1.25, 0)), "jaw": rows(1.4, (0, -24), (0.2, -30), (0.28, 0), (0.8, 0), (0.9, -18), (1.0, 0), (1.1, -18), (1.2, 0))}
GRIND = 1.2, {"head": rows(1.2, (0, 0), (0.3, 2, 0, 3), (0.9, 2, 0, -3)), "jaw": rows(1.2, (0, 0), (0.15, -10, 6), (0.3, 0, 5), (0.45, -2, -4), (0.6, 0), (0.75, -10, -6), (0.9, 0, -5), (1.05, -2, 4))}
NIBBLE = 1.1, {"head": rows(1.1, (0, 0), (0.5, 0), (0.6, 9), (0.95, 9)), "jaw": rows(1.1, (0, 0), *[(0.06 + i * 0.12 + j * 0.06, (-13, 0)[j]) for i in range(8) for j in (0, 1)])}
GULP = 1.6, {"head": rows(1.6, (0, 6), (0.12, -16), (0.24, 8), (0.5, 34), (0.62, 26), (0.74, 36), (1.1, 6)), "jaw": rows(1.6, (0, 0), (0.08, -38), (0.18, 0), (0.5, -12), (0.62, 0), (0.7, -8), (0.8, 0))}
MUNCH = 1.0, {"head": rows(1.0, (0, 0), (0.5, -5)), "jaw": rows(1.0, (0, 0), (0.2, -18), (0.42, 2), (0.55, 0), (0.75, -14), (0.92, 2))}


class Face(Sculpt):
    part = None  # fine_jaws.py: (name, diet, reach, more), when a face is drawn as a mouth of its own

    def __init__(self, body, material):
        super().__init__(Face.part[0] if Face.part else "mouth_basic_home_" + body, material); self.n = 0
        if not Face.part: self.p.bone("own_face", parent="socket")

    def box(self, bone, at, size, *a, **k):
        self.n += 1; e = self.n * 0.011; super().box(bone, tuple(v + e for v in at), size, *a, **k)  # no two faces in one plane

    def jaw(self, at=(0, 0, 2), rot=None): return self.bone("jaw", "socket", pivot=at, rot=rot)

    def done(self, eat, bite=None, idle=None):
        _, diet, reach, more = Face.part or ("", "OMNIVORE", 0.3, None)
        if more: more(self)
        self.clip("bite", 1.0, bite or {"jaw": BITE}); self.clip("eat", eat[0], eat[1], True)
        if idle: self.clip("idle", *idle)
        self.check(); finish(self.p, "MOUTH", reach, "faces", view="mouth", diet=diet); grain(self.p.name)


def pair(s, bone, at, size, tag="skin", mat=None, rot=None, pivot=None):
    """A piece and its mirror image: at is the right one's low corner."""
    for q in (1, -1):
        s.box(bone, (at[0] if q > 0 else -at[0] - size[0], at[1], at[2]), size, tag, mat=mat, rot=rot and (rot[0], q * rot[1], q * rot[2]), pivot=pivot and (q * pivot[0], pivot[1], pivot[2]))


def chain(s, name, at, steps, mat, parent="socket"):
    """A bill in lengths (long, wide, tall, turn) along its ridge, each on a bone of its own."""
    b, (x, y, z) = parent, at
    for i, (l, w, h, rx) in enumerate(steps):
        b = s.bone(f"{name}{i}", b, pivot=(x, y, z), rot=(rx, 0, 0)); s.box(b, (x - w / 2, y - h, z - l), (w, h, l + 1), mat=mat(i, len(steps))); z -= l
    return b, z


# ------------------------------------------------------------------------------------------------ hunters and swimmers

def stalker():
    """A monitor's slim wedge: long, low and shut, small teeth lying over the lip, slit nostrils."""
    s = Face("stalker", mouthed(limb("scales", 3), corner=-1, climb=0.4))
    s.box("socket", (-4.5, 0, -4), (9, 5, 7), "lip"); s.box("socket", (-3.5, 0.02, -9.4), (7, 4, 7), "lip"); s.box("socket", (-2.5, 0.04, -14), (5, 3, 6), "lip")
    s.box("socket", (-2, 1.6, -13.6), (4, 3, 15), rot=(-9, 0, 0), pivot=(0, 3.4, -13.6)); s.box("socket", (-1, 4.1, -11), (2, 1, 11), "mark", rot=(-9, 0, 0), pivot=(0, 3.4, -13.6))
    pair(s, "socket", (1.7, 1.8, -13.2), (1, 1, 2), mat=pit)
    for x in (1, -1): s.plane("socket", (x * 3.1, -1.4, -13.4), (0, 2, 10), ["t.t.t.t.t.", "u...u...u."], TEETH, rot=(0, -x * 8, 0), pivot=(x * 3.1, 0, -9))
    j = s.jaw(); s.box(j, (-3.5, -2.4, -7), (7, 2, 10), mat=gummy()); s.box(j, (-2, -2.2, -13), (4, 2, 7), mat=gummy()); s.box(j, (-2.5, -3.2, -6), (5, 1, 8), "belly")
    s.done(TEAR)


def crawler():
    """A sailback's deep skull: a tall narrow snout, a notch in the lip, and the long teeth that stand in it."""
    s = Face("crawler", mouthed(limb("scales", 5), corner=0, climb=0.5)); front = mouthed(limb("scales", 5), foot=1.0, corner=9)
    s.box("socket", (-4, 0, -4), (8, 7, 7), "lip"); s.box("socket", (-3.5, 0.02, -9), (7, 7, 6), "lip"); s.box("socket", (-3, 1, -13), (6, 5, 5), "lip", mat=front)
    s.box("socket", (-2, 4, -12.6), (4, 3, 13), rot=(-12, 0, 0), pivot=(0, 6, -12.6)); pair(s, "socket", (2.3, 4, -12.4), (1, 1, 2), mat=pit)
    pair(s, "socket", (2.7, -2.4, -8.6), (1, 3, 2), mat=tooth); pair(s, "socket", (1.6, -0.8, -12.6), (1, 2, 1), mat=tooth); pair(s, "socket", (2.9, -1, -5.4), (1, 2, 1), mat=tooth)
    j = s.jaw(); s.box(j, (-3, -3, -9), (6, 3, 12), mat=gummy()); s.box(j, (-2.5, -2.4, -12.6), (5, 3, 5), mat=gummy(), rot=(6, 0, 0), pivot=(0, -2, -8)); s.box(j, (-2, -4, -7), (4, 2, 8), "belly")
    pair(s, j, (1.2, 0, -12.8), (1, 2, 1), mat=tooth)
    s.done(TEAR)


def newt():
    """A newt's flat smile: as wide as the head, thin as a hand, the corners turned up, two pin nostrils and no nose."""
    s = Face("newt", mouthed(limb("smooth", 5), corner=-4, climb=0.42, band=0.9))
    s.box("socket", (-7, 0, -3), (14, 4, 6), "lip"); s.box("socket", (-6.5, 0.02, -5.6), (13, 3, 4), "lip"); s.box("socket", (-5, 0.04, -7.8), (10, 3, 4), "lip")
    s.box("socket", (-5, 1.2, -7), (10, 3, 9), rot=(-9, 0, 0), pivot=(0, 3, -7)); pair(s, "socket", (1.8, 2.3, -7.9), (1, 1, 1), mat=pit)
    j = s.jaw(); s.box(j, (-6, -1.8, -4.6), (12, 2, 8), mat=gummy(0.2)); s.box(j, (-4.5, -1.78, -7.2), (9, 2, 5), mat=gummy(0.2)); s.box(j, (-4, -2.8, -4), (8, 2, 7), "belly")
    s.done(GULP)


def swimmer():
    """A river hunter's spade: long, flat and wider again at the tip, nostrils in knobs on top, teeth that lock outside the lip."""
    s = Face("swimmer", mouthed(limb("smooth", 53), corner=-1, climb=0.35, band=0.9))
    s.box("socket", (-5, 0, -4), (10, 4, 7), "lip"); s.box("socket", (-4, 0.02, -11), (8, 3, 8), "lip"); s.box("socket", (-4.5, 0.04, -14.4), (9, 3, 4), "lip"); s.box("socket", (-3.5, 0.06, -15.4), (7, 2, 2), "lip")
    s.box("socket", (-2.5, 1.4, -11), (5, 3, 12), rot=(-7, 0, 0), pivot=(0, 3, -11)); pair(s, "socket", (0.8, 2.6, -14), (2, 1, 2)); pair(s, "socket", (1.3, 3.1, -13.6), (1, 1, 1), mat=pit)
    for x in (1, -1): s.plane("socket", (x * 4.25, -1.5, -14), (0, 2, 12), ["t..t.t.t.t.t", "u..u...u...."], TEETH)
    j = s.jaw(); s.box(j, (-4.5, -2, -5), (9, 2, 8), mat=gummy()); s.box(j, (-3.5, -1.98, -14), (7, 2, 10), mat=gummy()); s.box(j, (-3, -3, -5), (6, 2, 7), "belly")
    pair(s, j, (3.4, -0.6, -12.2), (1, 3, 1), mat=tooth)
    s.done((1.4, {"head": rows(1.4, (0, 0), (0.15, -6), (0.3, 4, 26, 6), (0.45, 4, -10), (0.7, 24), (0.95, 18), (1.2, 0)), "jaw": rows(1.4, (0, -26), (0.2, -30), (0.28, 0), (0.6, -20), (0.7, 0), (0.85, -16), (0.95, 0), (1.2, -10))}))


def hopper():
    """A devil frog: nothing but mouth, thick pale lips from side to side, two pegs standing up out of the lower one, a sagging throat."""
    lip = lambda c: ramp(DARK, 3) if c.n[1] < -0.5 or c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else (max(0, c.tone - 0.4), A)
    s = Face("hopper", limb("smooth", 61))
    s.box("socket", (-8.5, 0.6, -2), (17, 4, 5)); s.box("socket", (-7.5, 0.62, -4.8), (15, 4, 5)); s.box("socket", (-5.5, 0.64, -7), (11, 3, 4)); s.box("socket", (-5, 1.6, -6.4), (10, 4, 8), rot=(-14, 0, 0), pivot=(0, 3.4, -6.4))
    s.box("socket", (-9, 0, -1.6), (18, 2, 4), mat=lip); s.box("socket", (-8, -0.02, -5.2), (16, 2, 5), mat=lip); s.box("socket", (-6, -0.04, -7.5), (12, 2, 4), mat=lip)
    pair(s, "socket", (1.6, 3.1, -7.2), (1, 1, 1), mat=pit)
    j = s.jaw(); s.box(j, (-8.5, -3, -2), (17, 3, 5), mat=gummy(0)); s.box(j, (-7.5, -3.02, -5.4), (15, 3, 5), mat=gummy(0)); s.box(j, (-5.5, -2.6, -7.8), (11, 2, 4), mat=gummy(0))
    s.box(j, (-6, -4.6, -4.6), (12, 2, 7), "belly"); s.box(j, (-4.5, -5.6, -3), (9, 2, 5), "belly"); pair(s, j, (2.4, -1, -8.2), (2, 3, 1), mat=tooth)
    s.done(GULP, idle=(1.4, {"jaw": rows(1.4, (0, 0), (0.3, -4), (0.6, 0), (0.9, -4), (1.2, 0))}))


# ------------------------------------------------------------------------------------------------ birds and beaks

def runner():
    """A terror bird's axe: a bill as deep as the face, arched, slab-sided and hooked over a short shovel of a lower one."""
    s = Face("runner", limb("fur", 52)); s.box("socket", (-4, -0.6, -2.6), (8, 8, 5)); s.box("socket", (-3.5, 4.4, -4), (7, 3, 4), "belly", rot=(-8, 0, 0), pivot=(0, 7, -3))
    b, z = chain(s, "bill", (0, 7.4, -2.4), ((5, 6, 8, -5), (5, 5, 8, -10), (4, 4, 7, -17), (3, 3, 6, -26)), lambda i, n: billed(i * 0.35))
    s.box("bill3", (-1, 0, z - 0.6), (2, 4, 2), mat=lambda c: ramp(HORNY, 3.4), rot=(-20, 0, 0), pivot=(0, 3, z + 1)); pair(s, "bill0", (2.55, 4.4, -6.6), (1, 1, 3), mat=pit); s.box("bill0", (-1.5, 7, -7), (3, 1, 6), "mark")
    s.box("bill1", (-1, 7.02, -12), (2, 1, 6), mat=billed(0.9))
    j = s.jaw(rot=(-3, 0, 0)); low = lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 0.9, D); s.box(j, (-3, -3, -7), (6, 3, 9), mat=low); s.box(j, (-2, -2.6, -12), (4, 2, 6), mat=low); s.box(j, (-2.5, -3.8, -4), (5, 1, 6), "belly")
    s.done(PECK, idle=(0.6, {"jaw": rows(0.6, (0, 0), (0.08, -14), (0.14, 0), (0.24, -14), (0.3, 0))}))


def moa():
    """A plume strider's long bill: slim, straight at the root and bent gently down to a blunt tip, bare skin round its base."""
    s = Face("moa", limb("smooth", 55)); s.box("socket", (-3.5, 0, -2.4), (7, 5, 4)); s.box("socket", (-2.5, 0.6, -3.8), (5, 4, 3), "belly")
    b, z = chain(s, "bill", (0, 4.4, -3), ((5, 4, 4, -6), (5, 3, 3, -5), (5, 3, 2, -7), (3, 2, 2, -10)), lambda i, n: billed(i * 0.4)); pair(s, "bill0", (1.6, 2.6, -6.6), (1, 1, 3), mat=pit)
    j = s.jaw(at=(0, 0.6, 1)); low = lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 0.9, D)
    s.box(j, (-2, -0.8, -7), (4, 2, 8), mat=low); q = s.bone("low", j, pivot=(0, 1, -7), rot=(-7, 0, 0)); s.box(q, (-1, -0.4, -15.6), (2, 1, 9), mat=low); s.box(j, (-2.5, -1.6, -2.6), (5, 2, 4), "belly")
    s.done(PECK, idle=(0.6, {"jaw": rows(0.6, (0, 0), (0.08, -12), (0.14, 0), (0.24, -12), (0.3, 0))}))


def grazer():
    """A duck bill: a narrow face that flares into a broad flat bill of horn, with a big soft nostril behind it."""
    s = Face("grazer", limb("scales", 41)); s.box("socket", (-4, -0.4, -4), (8, 7, 6)); s.box("socket", (-3, 0, -9), (6, 5, 6)); s.box("socket", (-2, 2.6, -11), (4, 3, 11), rot=(-15, 0, 0), pivot=(0, 4, -11))
    s.box("socket", (-4.5, 0, -12), (9, 3, 5), mat=keratin(-0.4, False)); s.box("socket", (-5.5, -0.5, -14.4), (11, 3, 5), mat=keratin(-0.2), rot=(6, 0, 0), pivot=(0, 2, -10)); s.box("socket", (-4.5, -0.4, -15.4), (9, 2, 3), mat=keratin(0.1), rot=(6, 0, 0), pivot=(0, 2, -10))
    pair(s, "socket", (2.3, 3, -9.6), (1, 1, 3), mat=pit)
    j = s.jaw(); s.box(j, (-3, -2.4, -9), (6, 2, 11), mat=gummy()); s.box(j, (-4.5, -2.8, -13.8), (9, 2, 6), mat=keratin(0.4, False)); s.box(j, (-2.5, -3.4, -5), (5, 2, 7), "belly"); pair(s, j, (2.6, -2.8, -2.4), (2, 5, 5), "belly")
    s.done(GRIND)


def brute():
    """A horned face's shears: heavy cheeks that close to a deep narrow beak of horn, hooked over an upturned lower one, and a stub of a
    horn on the nose."""
    s = Face("brute", limb("scales", 45)); s.box("socket", (-4.5, -0.6, -4), (9, 4, 7)); s.box("socket", (-3.5, 2, -5), (7, 5, 8)); s.box("socket", (-4, 0, -8), (8, 7, 4)); s.box("socket", (-3, 4.6, -9), (6, 3, 8), rot=(-8, 0, 0), pivot=(0, 7, -9)); pair(s, "socket", (3.2, 3.6, -7.6), (1, 1, 3), mat=pit)
    b, z = chain(s, "beak", (0, 6.6, -7.6), ((4, 5, 7, -8), (3, 4, 6, -14), (3, 2, 5, -20)), lambda i, n: keratin(-0.5 + i * 0.5)); s.box("socket", (-1.5, 6, -9), (3, 4, 3), mat=lambda c: ramp(BONE, c.tone + 0.6), rot=(-10, 0, 0), pivot=(0, 7, -8)); s.box("socket", (-1, 9.4, -8.6), (2, 2, 2), mat=lambda c: ramp(BONE, c.tone - 0.6), rot=(-10, 0, 0), pivot=(0, 7, -8))
    j = s.jaw(); s.box(j, (-4, -4, -7), (8, 4, 9), mat=gummy(0.5)); s.box(j, (-2, -3.4, -12), (4, 3, 6), mat=keratin(0, False), rot=(10, 0, 0), pivot=(0, -2, -7)); pair(s, j, (3.6, -4.4, -4), (2, 5, 6), rot=(0, 0, 6), pivot=(4, -2, 0))
    s.done((1.1, {"head": rows(1.1, (0, 0), (0.25, -6), (0.4, 10, 0, 7), (0.6, 8, 0, 4), (0.8, 0)), "jaw": rows(1.1, (0, -26), (0.2, -26), (0.27, 0), (0.55, -12), (0.65, 0), (0.78, -12), (0.88, 0))}))


def tank():
    """An armoured grazer's shovel: short, square and as broad as the skull, plated on top, a blunt rim of horn for a lip."""
    s = Face("tank", limb("scales", 43)); s.box("socket", (-4, 0, -4), (8, 6, 7)); s.box("socket", (-5.5, 0.4, -7), (11, 5, 4)); s.box("socket", (-6, -1, -7.8), (12, 2, 6), mat=keratin(-0.3)); s.box("socket", (-4.5, -1, -8.7), (9, 2, 3), mat=keratin(0))
    for i, (z, w) in enumerate(((-7.4, 8), (-4.4, 8), (-1.4, 7))): s.box("socket", (-w / 2, 4.6 + i * 0.7, z), (w, 2, 4), mat=plate(0.1 * i), rot=(-10, 0, 0), pivot=(0, 5 + i * 0.7, z))
    pair(s, "socket", (2, 2.6, -7.5), (2, 1, 1), mat=pit)
    j = s.jaw(); s.box(j, (-5, -3.4, -6.4), (10, 3, 9), mat=gummy()); s.box(j, (-4, -3, -8), (8, 2, 4), mat=keratin(1, False)); s.box(j, (-4, -4.4, -4.4), (8, 2, 6), "belly")
    s.done(MUNCH)


# ------------------------------------------------------------------------------------------------ soft muzzles

def longneck():
    """A thunder lizard: nostrils in a swelling high on the face, then a short round box of a mouth with a comb of peg teeth."""
    s = Face("longneck", mouthed(limb("scales", 44), corner=-3)); s.box("socket", (-3.5, 0, -4), (7, 5, 6), "lip"); s.box("socket", (-4, 0.02, -9), (8, 4, 6), "lip"); s.box("socket", (-3, 0.04, -10.4), (6, 3, 3), "lip")
    s.box("socket", (-2.5, 3.6, -7.4), (5, 3, 7), rot=(-14, 0, 0), pivot=(0, 5, -7)); s.box("socket", (-2, 6, -5.6), (4, 1, 4), "mark", rot=(-14, 0, 0), pivot=(0, 5, -7)); pair(s, "socket", (1.7, 4.6, -6.6), (1, 1, 2), mat=pit, rot=(-14, 0, 0), pivot=(0, 5, -7))
    s.plane("socket", (-3, -0.8, -10.2), (6, 1, 0), ["tutuut"], TEETH)
    for x in (1, -1): s.plane("socket", (x * 3.7, -0.8, -8.8), (0, 1, 5), ["tutut"], TEETH)
    j = s.jaw(); s.box(j, (-3, -2.4, -9.4), (6, 2, 12), mat=gummy()); s.box(j, (-3.5, -2.8, -5), (7, 2, 7), mat=gummy()); s.box(j, (-2, -3.6, -5), (4, 2, 6), "belly")
    s.done((1.6, {"head": rows(1.6, (0, 0), (0.25, -8), (0.4, -6), (0.7, 14), (1.2, 10)), "jaw": rows(1.6, (0, -20), (0.25, -24), (0.4, 0), (0.75, 0), (0.9, -12, 4), (1.0, 0), (1.12, -12, -4), (1.22, 0), (1.35, -10))}))


def tallneck():
    """A tall browser: a long face that tapers to a soft pale muzzle, its upper lip hanging over the lower, and a dark tongue that comes
    out to strip a branch."""
    f = limb("fur", 4)

    def soft(c):
        if c.n[2] < -0.5 and c.fy == 1 and c.fx in (0, 1, c.fw - 2, c.fw - 1): return ramp(DARK, 3.6)
        if c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(DARK, 3)
        return (max(0.3, c.tone - 0.5), A)
    s = Face("tallneck", f); q = s.bone("bridge", "socket", pivot=(0, 5, 0), rot=(-8, 0, 0)); s.box(q, (-3.5, -0.6, -4), (7, 7, 6)); s.box(q, (-2.5, 0.2, -11), (5, 5, 8)); s.box(q, (-1.5, 4.6, -10.6), (3, 1, 11), "mark")
    s.box(q, (-3, -0.2, -14.4), (6, 5, 5), mat=soft); s.box(q, (-2, -1.4, -14.8), (4, 3, 3), mat=lambda c: (max(0.3, c.tone - 0.3), A) if c.fy < c.fh - 1 or abs(c.n[1]) > 0.5 else ramp(DARK, 3))
    j = s.bone("jaw", q, pivot=(0, 0, 1)); s.box(j, (-2, -2, -12.6), (4, 2, 14), mat=gummy()); s.box(j, (-1.5, -2.8, -13), (3, 2, 4), "belly")
    t = s.bone("tongue", q, pivot=(0, 0.8, -13.6)); s.box(t, (-1, 0.3, -13.6), (2, 1, 5), mat=lambda c: ramp(((0x7A, 0x5C, 0x80), (0x5A, 0x40, 0x64), (0x3C, 0x2A, 0x48)), c.tone))
    s.done((1.5, {"head": rows(1.5, (0, 0), (0.4, 0), (0.6, 12, 8), (0.9, 6)), "tongue": rows(1.5, (0, 0), (0.12, -150), (0.35, -196, 14), (0.5, -150), (0.62, 0)), "jaw": rows(1.5, (0, -4), (0.12, -14), (0.5, -14), (0.62, 0), (0.75, -9, 5), (0.87, 0), (1.0, -9, -5), (1.12, 0), (1.25, -9, 5), (1.37, 0))}))


def strider():
    """A fleet browser: a fine dry face, a dark blaze down it, a white muzzle and a small black nose drawn in a point between the nostrils."""
    f = limb("fur", 54)

    def tip(c):
        if c.n[2] < -0.5:
            if c.fy < 2 or c.fy == 2 and 0 < c.fx < c.fw - 1: return ramp(DARK, 4 if c.fy == 1 and c.fx in (0, c.fw - 1) else 2.2)
            if c.fy == 3 and c.fx in ((c.fw - 1) // 2, c.fw // 2): return ramp(DARK, 3)
        if c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(DARK, 3.2)
        return (max(0.2, c.tone - 0.6), A)
    s = Face("strider", f); s.box("socket", (-3, -0.4, -4), (6, 6, 6)); s.box("socket", (-2.5, 0, -8.6), (5, 5, 6)); s.box("socket", (-2, 0.02, -12), (4, 4, 5), mat=tip)
    s.box("socket", (-1.5, 3, -11), (3, 2, 12), "mark", rot=(-9, 0, 0), pivot=(0, 4, -11)); pair(s, "socket", (2.1, 0.9, -8), (1, 2, 6), mat=lambda c: (c.tone, A))
    j = s.jaw(); s.box(j, (-2, -1.8, -10.6), (4, 2, 12), mat=gummy()); s.box(j, (-2.5, -2.4, -3), (5, 2, 5), "belly")
    s.done(NIBBLE)


def woolly():
    """A woolly grazer: a broad cow's muzzle, all wet nose and heavy lip, bearded below and shaggy at the cheeks."""
    def leather(c):
        if c.n[2] < -0.5 and c.fy in (1, 2) and c.fx in ((0, 1, c.fw - 2, c.fw - 1) if c.fy == 1 else (1, c.fw - 2)): return ramp(DARK, 4)
        return ramp(DARK, 1.2 if c.n[1] > 0.5 or c.fy == 0 else 2.2)
    s = Face("woolly", limb("fur", 46)); s.box("socket", (-4, -0.6, -4), (8, 7, 6)); s.box("socket", (-4, 0, -8), (8, 6, 5)); s.box("socket", (-3, 4, -8.6), (6, 3, 9), rot=(-10, 0, 0), pivot=(0, 6, -8))
    s.box("socket", (-4.5, -0.8, -9.8), (9, 4, 5), mat=lambda c: ramp(DARK, 3) if c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1 else (max(0.2, c.tone - 0.5), A)); s.box("socket", (-3.5, 2, -10.6), (7, 4, 4), mat=leather)
    j = s.jaw(); s.box(j, (-3.5, -3, -8.8), (7, 3, 11), mat=gummy())
    beard = [(1.5, 7.5, -84, 7, 3, 14), (4, 7.5, -76, 8, 3, 16), (6.5, 7.5, -66, 7, 3, 12), (8.4, 7.5, -58, 5, 3, 8)]
    s.plane(j, (0, -10.6, -8.4), (0, 8, 10), quills(10, 8, beard, tip="e", core="b", at=0.7), FR); s.plane(j, (-3.5, -9, -5), (7, 7, 0), locks(7, 7, 461), FRILL)
    for x in (1, -1): s.plane("socket", (x * 4.3, -6.6, -4.6), (0, 8, 6), locks(6, 8, 462 + x), FRILL, rot=(0, 0, x * 8), pivot=(x * 4.3, 1.4, 0))
    s.done(GRIND)


def bounder():
    """A bounder: a hare's face, short and soft, split lip, a pink nose, and two long front teeth."""
    s = Face("bounder", limb("fur", 65)); s.box("socket", (-3.5, 0, -4), (7, 6, 6)); s.box("socket", (-2.5, 1.4, -7), (5, 4, 5)); s.box("socket", (-2, 3.4, -7), (4, 2, 7), rot=(-12, 0, 0), pivot=(0, 5, -7))
    pair(s, "socket", (0.1, -0.4, -8), (3, 3, 5), mat=pad()); s.box("socket", (-1.5, 2.3, -8.3), (3, 2, 2), mat=pink); s.box("socket", (-1, -1.9, -7.6), (2, 3, 1), mat=lambda c: ramp(BONE, 0.2 if c.fx == 0 else 1))
    j = s.jaw(); s.box(j, (-2, -2, -6.4), (4, 2, 8), mat=gummy()); s.box(j, (-3, -2.2, -3), (6, 2, 5), "belly")
    s.done(NIBBLE, idle=(1.2, {"jaw": rows(1.2, *[(i * 0.1, -5 if i % 2 else 0) for i in range(11)])}))


def critter():
    """A little burrower: a fine pointed snout, white underneath, with a button of a nose."""
    s = Face("critter", mouthed(limb("fur", 6), corner=-2, climb=0.5, band=1.2)); s.box("socket", (-3.5, 0, -2.6), (7, 4, 5), "lip"); s.box("socket", (-2.5, 0.02, -5.4), (5, 3, 5), "lip"); s.box("socket", (-1.5, 0.04, -8.4), (3, 2, 4), "lip")
    s.box("socket", (-1, 1.2, -8), (2, 2, 10), rot=(-13, 0, 0), pivot=(0, 2.4, -8)); s.box("socket", (-1, 1.3, -9.3), (2, 2, 2), mat=wet)
    j = s.jaw(); s.box(j, (-2.5, -1.4, -4.6), (5, 1, 7), mat=gummy(0.1)); s.box(j, (-1, -1.38, -7.6), (2, 1, 4), mat=gummy(0.1))
    s.done((1.0, {"head": rows(1.0, (0, 0), (0.12, -8, 6), (0.24, 0, 4), (0.36, -8, -6), (0.5, 0), (0.62, 16), (0.9, 14)), "jaw": rows(1.0, (0, -10), (0.12, 0), (0.24, -14), (0.36, 0), *[(0.5 + i * 0.07, -14 if i % 2 else 0) for i in range(7)])}))


def sabrecat():
    """A great cat: short and square, two fat whisker pads under a pink nose, a strong chin, and a pair of sabres past it."""
    s = Face("sabrecat", limb("fur", 62)); s.box("socket", (-4.5, 0, -3), (9, 6, 5)); s.box("socket", (-3, 2, -6), (6, 4, 6)); s.box("socket", (-2, 4, -6.6), (4, 3, 8), rot=(-9, 0, 0), pivot=(0, 5.6, -6))
    pair(s, "socket", (0.1, -0.4, -7), (4, 4, 5), mat=pad()); s.box("socket", (-1.5, 3.3, -7.4), (3, 2, 2), mat=pink); s.box("socket", (-0.5, 1.2, -7.2), (1, 2, 1), mat=pit)
    for x in (1, -1): curve(s, "fang" + "lr"[x > 0], "socket", (x * 2.7, 0, -6), [(3, 2, (8, 0, -x * 3)), (3, 2, (-8, 0, 0)), (2, 1, (-10, 0, 0))])
    j = s.jaw(); s.box(j, (-3.5, -2.6, -4), (7, 3, 6), mat=gummy()); s.box(j, (-1.5, -3, -6.6), (3, 3, 5), mat=gummy(0))
    s.done(TEAR)


def otter():
    """A river runner: a blunt round muzzle, wider than it is long, a flat black nose right across it and a small chin."""
    s = Face("otter", limb("fur", 66)); s.box("socket", (-4, 0, -2.6), (8, 5, 5)); s.box("socket", (-3.5, 2.4, -4.6), (7, 3, 5)); s.box("socket", (-2.5, 4, -4.6), (5, 2, 6), rot=(-14, 0, 0), pivot=(0, 5, -4))
    pair(s, "socket", (0.1, -0.6, -5.8), (5, 4, 5), mat=pad()); s.box("socket", (-2.5, 2.8, -6.5), (5, 2, 3), mat=wet); s.box("socket", (-0.5, 1, -6), (1, 2, 1), mat=pit)
    j = s.jaw(); s.box(j, (-3, -2.2, -5), (6, 2, 7), mat=gummy(0))
    s.done((1.0, {"head": rows(1.0, (0, 24), (0.25, 28, 0, 10), (0.5, 24), (0.75, 28, 0, -10)), "jaw": rows(1.0, *[(i / 8, -20 if i % 2 else 0) for i in range(8)])}))


def glypto():
    """A shell walker: a long soft tube of a snout, banded with little plates on top, to a pink wet end, with a tongue that flicks out."""
    f = limb("fur", 8); band = lambda c: (c.tone + (1.2 if c.fy % 3 == 2 else 0), D) if c.n[1] > 0.5 else (c.tone + 0.4, D)
    s = Face("glypto", f); s.box("socket", (-3.5, 0, -3), (7, 6, 5)); b = s.bone("tube0", "socket", pivot=(0, 4, -2), rot=(-9, 0, 0)); s.box(b, (-2.5, 0.4, -8), (5, 5, 7)); s.box(b, (-1.5, 5, -7.6), (3, 1, 7), mat=band)
    b = s.bone("tube1", b, pivot=(0, 4, -8), rot=(3, 0, 0)); s.box(b, (-2, 0.9, -13), (4, 4, 6)); s.box(b, (-1, 4.4, -12.6), (2, 1, 6), mat=band); s.box(b, (-1.5, 1.1, -16), (3, 3, 4), "belly"); s.box(b, (-1.5, 1.9, -16.8), (3, 2, 2), mat=pink)
    j = s.bone("jaw", "tube0", pivot=(0, 0.4, 0)); s.box(j, (-1.5, -0.7, -8), (3, 1, 9), mat=gummy(0.1)); s.box(j, (-1, -0.4, -14.4), (2, 1, 7), mat=gummy(0.1))
    t = s.bone("tongue", b, pivot=(0, 1.6, -15)); s.box(t, (-0.5, 1.4, -15), (1, 1, 7), mat=lambda c: ramp(GUM, c.tone * 0.3))
    s.done((0.8, {"head": rows(0.8, (0, 0), (0.2, -4, 5), (0.4, 0), (0.6, -4, -5)), "tongue": rows(0.8, (0, 0), (0.06, -165), (0.16, -200), (0.22, 0), (0.4, 0), (0.46, -165), (0.56, -200), (0.62, 0)), "jaw": rows(0.8, (0, -2), (0.1, -8), (0.24, 0), (0.4, -2), (0.5, -8), (0.64, 0))}))


# ------------------------------------------------------------------------------------------------ faces that look ahead

def lipmask(c):
    if c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1: return ramp(DARK, 3.4)
    return (c.tone + 0.8, D)


def ape():
    """A knuckle walker: a bare mound of a muzzle with a long upper lip, broad flat nostrils over it and a heavy jaw."""
    s = Face("ape", lambda c: (c.tone + 0.8, D)); s.box("socket", (-5, -0.6, -2), (10, 4, 4)); s.box("socket", (-4, -0.4, -4), (8, 4, 4), mat=lipmask); s.box("socket", (-3, -0.42, -4.7), (6, 3, 3), mat=lipmask)
    pair(s, "socket", (0.2, 2, -4.9), (3, 2, 3), mat=lambda c: ramp(DARK, 4) if c.n[2] < -0.5 and c.fy == 1 and c.fx == 1 else (c.tone + 0.4, D), rot=(0, 0, -8), pivot=(1.5, 3, -3)); s.box("socket", (-1, 3, -3.8), (2, 2, 3))
    j = s.jaw(); s.box(j, (-4.5, -3.4, -2.4), (9, 3, 5)); s.box(j, (-3.5, -3, -4), (7, 3, 4), mat=lambda c: ramp(GUM, 1.4) if c.n[1] > 0.5 else (c.tone + (0.4 if c.fy == 0 else 1), D)); s.box(j, (-3, -4.2, -2.6), (6, 2, 4))
    s.done(GRIND)


def walker():
    """An upright walker: a small straight nose, a thin mouth and a firm chin with a tuft of beard."""
    s = Face("walker", lambda c: (c.tone + 0.8, D)); s.box("socket", (-3.5, -0.4, -1.4), (7, 3, 3), mat=lipmask); s.box("socket", (-2.5, -0.42, -2), (5, 2, 2), mat=lipmask)
    s.box("socket", (-1, 2.4, -2.4), (2, 3, 3), rot=(-10, 0, 0), pivot=(0, 5, 0)); s.box("socket", (-1.5, 1.7, -2.9), (3, 2, 3), mat=lambda c: ramp(DARK, 3.6) if c.n[1] < -0.5 and c.fx in (0, c.fw - 1) else (c.tone + 0.5, D))
    j = s.jaw(); s.box(j, (-3, -2.8, -1.6), (6, 3, 4), mat=lambda c: ramp(GUM, 1.4) if c.n[1] > 0.5 else (c.tone + (0.2 if c.fy == 0 else 1), D)); s.box(j, (-1.5, -3.2, -2), (3, 2, 3), mat=lambda c: (c.tone + 0.6, B)); s.plane(j, (-2.5, -7, -1.9), (5, 5, 0), locks(5, 5, 640), FRILL); s.plane(j, (0, -7, -2), (0, 5, 4), locks(4, 5, 641), FRILL)
    s.done(MUNCH)


# ------------------------------------------------------------------------------------------------ insects

def chitin(k=0.0, ch=B): return lambda c: (max(0, c.tone + k - (0.7 if c.n[1] > 0.5 or c.fy == 0 else 0) + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0)), ch)


def sickle(i, n): return lambda c: (c.tone + 0.5, D) if i == 0 else ramp(BONE, (0, 3.2, 2.0, 0.4)[min(3, i + 3 - (n - 1) if i else 0)] + c.tone * 0.35 + (0.8 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0))


def nippers(s, root, steps, teeth=(), wide=26, look=sickle):
    """A pair of side jaws: steps of (long, wide, tall, turn), with teeth inside at (step, how far along). Gives their bite, snap and chew."""
    clips = {}
    for x in (1, -1):
        n = "mand" + "lr"[x > 0]; px, y, z = x * root[0], root[1], root[2]; b = s.bone(n, "socket", pivot=(px, y, z))
        for i, (l, w, h, ry) in enumerate(steps):
            b = s.bone(f"{n}{i}", b, pivot=(px, y, z), rot=(0, x * ry, 0)); s.box(b, (px - w / 2, y - h / 2, z - l), (w, h, l + 1), mat=look(i, len(steps)))
            for q, at in teeth:
                if q == i: s.box(b, (px - x * (w / 2 + 0.5) - 0.5, y - 0.5, z - at), (1, 1, 1), mat=lambda c: ramp(BONE, 0.8))
            z -= l
        clips[n] = x
    move = lambda *k: {n: [(t, [0, -x * a, 0]) for t, a in k] for n, x in clips.items()}
    return move((0, 0), (0.3, wide), (0.44, wide), (0.5, -9), (0.6, 0), (1, 0)), move((0, 0), (0.15, wide * 0.4), (0.3, 0), (0.45, wide * 0.4), (0.6, 0), (0.8, 0)), move((0, 0), (0.12, wide * 0.8), (0.22, -8), (0.34, wide * 0.5), (0.44, -8), (0.6, 0))


def palps(s, x, y, z, l=3):
    """Two short jointed feelers that hand the food in."""
    for q in (1, -1):
        f = s.bone("palp" + "lr"[q > 0], "socket", pivot=(q * x, y, z), rot=(-34, 0, q * 12)); s.box(f, (q * x - 0.5, y - l, z - 0.5), (1, l, 1), "belly")
        f = s.bone("palq" + "lr"[q > 0], f, pivot=(q * x, y - l, z), rot=(48, 0, 0)); s.box(f, (q * x - 0.5, y - 2 * l + 0.4, z - 0.5), (1, l, 1), "mark")
    return {"palp" + e: [(0, [0, 0, 0]), (0.15 if e == "l" else 0.4, [26, 0, 0]), (0.3 if e == "l" else 0.55, [0, 0, 0]), (0.6, [0, 0, 0])] for e in "lr"}


def beetle():
    """A horn beetle: a small shield of a face, two short stout hooks that curl up in front of it, and feelers under them."""
    s = Face("beetle", chitin()); s.box("socket", (-3.5, 0, -2), (7, 4, 4)); s.box("socket", (-2.5, 0.4, -3.4), (5, 3, 3), mat=chitin(0, D), rot=(-8, 0, 0), pivot=(0, 3, -2)); s.box("socket", (-1.5, -0.8, -3), (3, 2, 3), "belly")
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-2.5, -1.6, -2.4), (5, 2, 4), mat=gummy()); bite, idle, eat = nippers(s, (2.6, 0.8, -2), ((3, 3, 3, -34), (4, 3, 3, 22), (4, 2, 2, 36), (3, 1, 1, 30)), ((1, 3),), 24); eat.update(palps(s, 1.4, -0.6, -2.8, 2))
    s.done((0.6, {**eat, "head": rows(0.6, (0, 0), (0.3, -4))}), bite, (0.8, idle))


def ant():
    """A soldier ant: a smooth face plate and two broad saw-edged blades that cross at the tips."""
    s = Face("ant", chitin(0.1, D)); s.box("socket", (-4.5, 0, -2), (9, 5, 4)); s.box("socket", (-3, 0.6, -3.4), (6, 3, 3), mat=chitin(0, B), rot=(-8, 0, 0), pivot=(0, 3, -2)); s.box("socket", (-2, -0.8, -3.2), (4, 2, 3), "belly")
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-2.5, -1.8, -2.4), (5, 2, 4), mat=gummy()); bite, idle, eat = nippers(s, (3.4, 0.8, -1.8), ((4, 4, 4, -36), (5, 4, 3, 22), (5, 3, 2, 30), (4, 1, 1, 26)), ((1, 1.6), (1, 3.6), (2, 1.6), (2, 3.4)), 30); eat.update(palps(s, 1.4, -0.8, -3))
    s.done((0.6, {**eat, "head": rows(0.6, (0, 0), (0.22, -4, 0, 5), (0.44, -4, 0, -5))}), bite, (0.8, idle))


def skitter():
    """A shield crawler: no jaws to speak of, but a shovel of a plate over a fringe of little legs that rake food in under it."""
    s = Face("skitter", chitin()); s.box("socket", (-5.5, 1, -2), (11, 3, 4)); s.box("socket", (-4.5, 1.6, -4), (9, 2, 4), rot=(-10, 0, 0), pivot=(0, 3, -2)); s.box("socket", (-3, 0, -2.8), (6, 2, 4), "mark"); s.box("socket", (-3, 2.9, -3.8), (6, 1, 4), "mark", rot=(-10, 0, 0), pivot=(0, 3, -2))
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-2, -1.4, -2), (4, 2, 4), mat=gummy()); eat = {}
    for i, (x, l) in enumerate(((4.4, 4), (2.9, 4), (1.3, 3))):
        for q in (1, -1):
            n = f"rake{i}{'lr'[q > 0]}"; f = s.bone(n, "socket", pivot=(q * x, 0.8, -1.8 - i * 0.6), rot=(42, 0, q * (26 - i * 8))); s.box(f, (q * x - 0.5, 0.8 - l, -2.3 - i * 0.6), (1, l, 1), mat=chitin(0.4, D))
            g = s.bone(n + "b", f, pivot=(q * x, 0.8 - l, -1.8 - i * 0.6), rot=(-64, 0, -q * 10)); s.box(g, (q * x - 0.5, 1.2 - 2 * l, -2.3 - i * 0.6), (1, l, 1), mat=lambda c: ramp(BONE, 1 + c.down))
            k = (i + (q > 0) * 1.5) % 3 / 3 * 0.5; eat[n] = [(0, [0, 0, 0]), (k + 0.02, [0, 0, 0]), (k + 0.12, [24, 0, 0]), (k + 0.24, [-26, 0, 0]), (0.8, [0, 0, 0])]
    s.done((0.8, {**eat, "head": rows(0.8, (0, 0), (0.4, -3))}), {n: [(0, [0, 0, 0]), (0.3, [34, 0, 0]), (0.44, [34, 0, 0]), (0.52, [-24, 0, 0]), (1, [0, 0, 0])] for n in eat}, (0.8, {n: [(t, [a[0] * 0.3, 0, 0]) for t, a in v] for n, v in eat.items()}))


ALL = [stalker, crawler, newt, swimmer, hopper, runner, moa, grazer, brute, tank, longneck, tallneck, strider, woolly, bounder, critter, sabrecat, otter, glypto, ape, walker, beetle, ant, skitter]
for _f in ALL: _f.__name__ = "mouth_basic_home_" + _f.__name__
