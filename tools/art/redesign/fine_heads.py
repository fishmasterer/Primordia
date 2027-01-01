"""Head pieces that change a head at a glance, and what Minecraft's own animals and monsters teach: the cowl, casque, jowls,
gill slits and ram horns redrawn, and goat horns, warden horns, a warden's chest and axolotl gills.

Unlike the other details these are drawn standing as the creature stands, wherever on the head they are put (core/look/HeadPieces.java):
+X is out to the side, +Y up, -Z toward the snout, and the origin is on the skin of the skull. The game mirrors the one on the left, so a
piece may curl outward. They are drawn for a skull nine wide, and grow and shrink with it.

Usage: python3 tools/art/redesign/fine_heads.py   (from the repository root)
"""
from fine import *  # noqa: F401,F403


def growth_rings(first, lit=0.0):
    """Horn with raised rings: a dark groove, then a light ridge, every three pixels, paler toward the point. first: how far along the horn this length starts."""
    def m(c):
        along = first + (c.size[1] - c.fy - 1 if abs(c.n[1]) < 0.5 else 0); u = int(math.floor(along)) % 3
        return ramp(BONE, c.tone * 0.5 + max(-0.4, 2.0 - along * 0.085) + (1.2 if u == 0 else -0.4 if u == 1 else 0) - lit)
    return m


def horn(s, segs, knob=False):
    """A horn that bends from bone to bone. segs: (length, across, deep, turn); knob puts a ridge on the front of each length."""
    s.box("socket", (-3, -2, -3), (6, 3, 6)); b, at = "socket", 0.0
    for i, (l, w, d, r) in enumerate(segs):
        b = s.bone(f"horn{i}", b, pivot=(0, at, 0), rot=r)
        s.box(b, (-w / 2, at - 1, -d / 2), (w, l + 1, d), mat=growth_rings(at))
        if knob and i < len(segs) - 2: s.box(b, (-w / 2 - 0.3 + 0.5 * (w % 2 == 0), at + l * 0.3, -d / 2 - 0.8), (w + (w % 2 == 0) * 0 or w, 2, 2), mat=growth_rings(at, 0.9))
        at += l


def horns_ram():
    """Ram horns: thick at the root, up and back behind the eye, down past the cheek and forward again in one full curl beside the jaw,
    each length a little further out than the last."""
    s = Sculpt("horns_ram", limb("fur", 31))
    horn(s, [(3, 5, 5, (0, 0, -58)), (4, 5, 5, (26, 0, 42)), (5, 5, 5, (46, 0, -4)), (5, 5, 5, (46, 0, -5)), (5, 4, 5, (46, 0, -6)), (4, 4, 4, (42, 0, -7)), (4, 3, 3, (40, 0, -8)), (4, 2, 2, (36, 0, -9)), (3, 1, 1, (30, 0, -10))])
    finish(s.p, "DETAIL", 0.5, "head", 0.87, 80, True, view="head", roll=-80); grain("horns_ram")


def horns_goat():
    """Goat horns: tall and knobbed, up from the brow, back over the neck, and round at the ends in a small curl."""
    s = Sculpt("horns_goat", limb("fur", 32))
    horn(s, [(4, 4, 5, (-10, 0, -14)), (5, 4, 5, (22, 0, -5)), (5, 3, 4, (26, 0, -4)), (4, 3, 4, (30, 0, -4)), (4, 2, 3, (34, 0, -6)), (4, 2, 2, (44, 0, -8)), (3, 1, 2, (48, 0, -8)), (2, 1, 1, (48, 0, -8))], knob=True)
    finish(s.p, "DETAIL", 0.5, "head", 0.9, 32, True, view="head"); grain("horns_goat")


def head_cowl():
    """A cowl: a cobra's hood that stands out behind the cheeks, tallest beside the crown and rounded off at its edge, pale and ribbed inside
    with a rim of the mark colour, and with an eye spot on the back. It half folds at rest and spreads to threaten."""
    base = limb("scales", 33); steps = ((3, -12, 16), (3, -12, 16), (3, -11, 14), (2, -9, 10))

    def skin(k):
        def m(c):
            out = c.fw - 1 - c.fx if c.x < 0 else c.fx                                        # pixels in from the outer edge, seen from the front
            if abs(c.n[2]) < 0.5: return (c.tone * 0.8 + 0.4, D)                              # the rim
            if c.n[2] < -0.5:                                                                 # inside
                low, tall = steps[k][1:]; nxt = steps[k + 1] if k < 3 else (0, 0, 0); y = low + tall - 1 - c.fy
                edge = c.fy == 0 or c.fy == c.fh - 1 or k == 3 and out == 0 or k < 3 and out == 0 and not nxt[1] <= y < nxt[1] + nxt[2]
                if edge: return (c.tone, D)
                rib = (y + 40 + out // 2 + k) % 4 == 0
                return (c.tone - 0.4 + (1.1 if rib else 0) + 0.35 * (3 - k), A)
            r = math.hypot((k - 1.5) * 3 + (c.fx - 1) * (1 if c.x > 0 else -1), c.fy - 6.5 + (0 if k < 2 else 1))
            if r < 3.6 and k in (1, 2): return (0.6, A) if 1.7 < r < 2.8 else (3.2 if r <= 1.7 else 1.4, D)
            return base(c)
        return m
    s = Sculpt("head_cowl", base)
    s.box("socket", (-4, -2, -1), (8, 3, 6)); s.box("socket", (-3, 0.3, -3), (6, 1, 7), rot=(8, 0, 0), pivot=(0, 0, 0))
    s.box("socket", (-4, -10, 3.4), (8, 13, 2), mat=lambda c: (c.tone, A) if c.n[2] < -0.5 else base(c))
    for x, q in ((1, "r"), (-1, "l")):
        b, at, hinge = "socket", 3.4, 4.2
        for k, ((w, low, tall), turn) in enumerate(zip(steps, (-26, 4, 8, 12))):
            b = s.bone(f"hood{k}{q}", b, pivot=(x * at, 0, hinge), rot=(0, x * turn, 0))
            s.box(b, (at if x > 0 else -at - w, low, hinge - 0.5), (w, tall, 1), mat=skin(k)); at += w - 0.1
    s.box("socket", (-1, 0.8, 0), (2, 2, 6), "mark", rot=(12, 0, 0), pivot=(0, 1, 1))
    finish(s.p, "DETAIL", 0.3, "forms", 0.93, 0, False, view="head", min_w=64); grain("head_cowl")


def head_casque():
    """A casque: a cassowary's helmet, a tall rounded blade of horn that starts between the eyes and runs back over the nape, in the mark
    colour with growth lines, and worn pale along its edge."""
    def keratin(c):
        edge = c.n[1] > 0.5 or c.tag == "edge"
        if edge and c.tag != "foot": return ramp(BONE, c.tone * 0.7 + 0.6)
        line = abs(c.n[0]) > 0.5 and int(math.hypot(c.z - 5, c.y + 3)) % 4 == 0
        return (c.tone * 0.9 + (0.8 if line else -0.2 - 0.03 * c.y), D)
    s = Sculpt("head_casque", limb("smooth", 34))
    s.box("socket", (-4, -2, -4), (8, 3, 11))
    b = s.bone("casque", "socket", pivot=(0, 0, 0), rot=(10, 0, 0))
    s.box(b, (-3, 0, -5), (6, 2, 12), "foot", mat=keratin)
    for y, h, z, d, w in ((1.6, 3, -5.4, 14, 4), (4.4, 3, -4.4, 14, 3.0), (7.2, 2, -2.8, 12, 3), (9, 2, -0.6, 9, 2)):
        w = int(w); s.box(b, (-w / 2, y, z), (w, h, d), mat=keratin)
        s.box(b, (-w / 2 + 0.04, y - 0.3, z - 0.8), (w, h, 1), "edge", mat=keratin)
    s.box(b, (-2, -1.6, -7), (4, 3, 3), "foot", mat=keratin, rot=(20, 0, 0), pivot=(0, 0, -6))
    finish(s.p, "DETAIL", 0.5, "forms", 0.93, 0, False, view="head"); grain("head_casque")


RED = ((0xF2, 0x8A, 0x78), (0xD2, 0x4C, 0x48), (0xA0, 0x2C, 0x36), (0x6C, 0x18, 0x28), (0x3C, 0x0C, 0x1A))
MOUTH_IN = ((0xD8, 0x86, 0x84), (0xB0, 0x58, 0x5E), (0x80, 0x36, 0x42), (0x56, 0x20, 0x2E), (0x34, 0x12, 0x1C))


def lit(c, a=235): return ("glow", max(0, c.tone - 1.6), D, a)


def head_jowls():
    """Jowls: a mastiff's. Loose skin hangs from the cheek in four overlapping folds, longest beside the mouth, so that the edge falls in
    scallops well below the jaw. Pale and heavy at the bottom, with a dark crease where each fold lies over the next."""
    coat = limb("smooth", 35); s = Sculpt("head_jowls", coat)

    def fold(low):
        def m(c):
            if c.n[2] > 0.5: return (3.6, A if c.y < low + 4 else B)
            if c.y < low + 3.4 + 1.2 * hash2(int(c.z), 5): return (c.tone * 0.8 + (0.9 if c.y < low + 1 else 0), A)
            return coat(c)
        return m
    s.box("socket", (-5, -2, -8), (5, 5, 13))
    for k, (z, top, long, out) in enumerate(((5, 0, 6, -1.2), (1.6, 1, 9, -0.5), (-2.4, 1, 11, 0.1), (-6.8, 0, 9, -0.7))):
        low = top - long; b = s.bone(f"lobe{k}", "socket", pivot=(out - 1, top, z), rot=(0, 0, -7)); m = fold(low)
        s.box(b, (out - 3.4, low + 4, z - 3), (4, long - 4, 5), mat=m)
        s.box(b, (out - 3.6, low + 1, z - 3.5), (5, 4, 6), mat=m)
        s.box(b, (out - 3.2, low, z - 2.5), (4, 2, 4), mat=m)
    finish(s.p, "DETAIL", 0.35, "forms", 0.9, 115, True, view="head"); grain("head_jowls")


def gill_slits():
    """Gill slits: a shark's. Four long bowed bars of hide down the side of the head, each hinged at its front edge and lying over the
    next like a louvre; in the slits between them it is red and raw, and more of it shows as they lift."""
    coat = limb("scales", 36); s = Sculpt("gill_slits", coat)

    def raw(c): return ramp(RED, 1.4 + 0.8 * (c.fy % 2) + 0.4 * c.n[0])

    s.box("socket", (-2.6, -4, -2), (3, 8, 8))
    for k, (h, z, x) in enumerate(((13, -3.2, 0), (13, 0, -0.2), (11, 3.1, -0.7), (8, 6, -1.4))):      # they close in with the neck behind the head
        b = s.bone(f"flap{k}", "socket", pivot=(x + 0.4, 0, z), rot=(0, 20, 0)); m = h - 6
        def mat(c, z=z): return (min(4, c.tone * 0.5 + 0.1), A) if c.n[2] > 0.5 or c.z > z + 2 else coat(c)   # a pale lip along the back edge
        if k < 3: s.box("socket", (x - 2.1, -m / 2 - 0.5, z + 1.4), (3, m + 1, 3), mat=raw)           # no red behind the last one: nothing would cover it
        s.box(b, (x + 0.2, -m / 2, z), (1, m, 3), mat=mat)
        for q in (1, -1):
            y = q * m / 2; turn = dict(rot=(-q * 26, 0, -q * 14), pivot=(x + 0.7, y, z + 1.5))
            s.box(b, (x + 0.16, y - (1 if q > 0 else 3), z), (1, 4, 3), mat=mat, **turn)
    finish(s.p, "DETAIL", 0.15, "elements", 0.88, 92, True, view="side"); grain("gill_slits")


def warden_horns():
    """Warden horns: broad dark blades that stand out from the sides of the head and fork upward, lit along the inside and at every point."""
    def blade(c):
        if c.n[1] > 0.5: return lit(c)
        if abs(c.n[2]) > 0.5 and c.fy <= 1: return lit(c, 200)
        return (min(4, c.tone + 1.8 + 0.5 * (hash2(c.fx // 2, c.fy // 2, 4) < 0.3)), B)

    def vein(c):
        if abs(c.n[2]) > 0.5 and c.fx == c.fw // 2 and c.fy % 4 != 3: return lit(c, 215)
        return (min(4, c.tone + 1.8 + 0.5 * (hash2(c.fx // 2, c.fy // 2, 4) < 0.3)), B)
    s = Sculpt("warden_horns", limb("scales", 37))
    s.box("socket", (-2, -3, -2.5), (4, 6, 5))
    a = s.bone("ear0", "socket", pivot=(0, 0, 0), rot=(8, 0, -66))
    s.box(a, (-2.5, 0, -1.5), (5, 6, 3), mat=vein)
    s.box(a, (-3, 5, -1), (6, 4, 2), mat=vein)
    for x, l, r, w in ((3, 4, -46, 2), (3, 3, -70, 2)): s.box(a, (x - 1, (6 if l == 4 else 2.4), -0.96), (w, l + 1, 2), mat=blade, rot=(0, 0, r), pivot=(x - 1, 6 if l == 4 else 2.4, 0))
    b = s.bone("ear1", a, pivot=(-1, 8, 0), rot=(0, 0, 34))
    s.box(b, (-4, 7, -1.02), (7, 5, 2), mat=vein)
    for x, y, l, r in ((-3.4, 11, 7, 6), (-0.6, 11, 5, -8), (2.4, 10.4, 5, -26), (3, 7.6, 3, -52)):
        s.box(b, (x - 1, y, -0.98 + 0.01 * y / 11), (2, l, 2), mat=blade, rot=(0, 0, r), pivot=(x, y, 0))
    finish(s.p, "DETAIL", 0.5, "head", 0.89, 62, True, view="head", glow=True); grain("warden_horns")


def warden_chest():
    """A warden's heart: skin drawn back in a ragged oval from ribs that curve in from both sides, and a lit heart that beats behind them. On the front of a chest it also lights the gaps between the ribs down each flank."""
    hide_ = limb("scales", 38)

    def hollow(c): return ramp(DARK, 4) if c.n[2] < -0.5 else hide_(c)

    def lip(c): return (min(4, c.tone + 1.2 + 0.5 * (hash2(c.fx, c.fy, 9) < 0.4)), B)
    rib = lambda c: ramp(BONE, c.tone * 0.8 + 0.3); glow = lambda c: lit(c, 255 if c.n[2] < -0.5 else 220)
    s = Sculpt("warden_chest", hide_); s.bone("front"); s.bone("heart"); s.bone("flank")
    s.box("front", (-3, -5.4, -0.6), (6, 11, 3), mat=hollow); s.box("front", (-4.6, -3.8, -0.56), (9, 7, 3), mat=hollow)
    for i, (x, y, l, a) in enumerate(((0, 5.6, 6, 0), (3.9, 4.2, 5, -42), (5.2, 0, 7, -90), (3.9, -4.4, 5, -138), (0, -5.6, 6, 180))):  # the drawn-back edge of the hide
        for q in ((1, -1) if x else (1,)): s.box("front", (q * x - l / 2, y - 0.5, -1.3 + 0.02 * i), (l, 1, 3), mat=lip, rot=(0, 0, q * a), pivot=(q * x, y, 0))
    for x in (1, -1):
        for i, (y, l) in enumerate(((2.9, 3), (0.2, 4), (-2.6, 3))):                 # ribs: out from the edge, then round and in
            s.box("front", (x * 4.6 - (l if x > 0 else 0), y, -2), (l, 1, 1), mat=rib, rot=(0, x * 24, x * 12), pivot=(x * 4.6, y, -1.6))
    s.box("heart", (-2, -2.4, -1.5), (4, 4, 2), mat=glow); s.box("heart", (-2.7, -0.8, -1.3), (5, 3, 2), mat=glow); s.box("heart", (-1, -3.4, -1.2), (2, 2, 2), mat=glow)
    for i, (z, h, y, a) in enumerate(((-6.6, 11, -1, 14), (-2.4, 12, -0.4, 10), (1.8, 10, 0.4, 6), (5.8, 7, 1, 2))):
        turn = dict(rot=(a, 0, 0), pivot=(0, y, z))
        s.box("flank", (-1.5, y - h / 2, z - 1), (2, h, 2), mat=glow, **turn)
        s.box("flank", (-1.4, y - h / 2 - 1, z + 1), (2, h + 2, 2), mat=lip, **turn)
    s.box("flank", (-1.45, -7, -9.4), (2, 11, 2), mat=lip, rot=(16, 0, 0), pivot=(0, -1, -8.6))
    finish(s.p, "DETAIL", 0.3, "head", 0.8, 180, False, view="head", glow=True); grain("warden_chest")


def axolotl_gills():
    """Axolotl gills: three soft stalks fan out from behind each cheek, each with a deep fringe above and below that pales to its ends."""
    F = {"r": (2.2, D), "d": (1.4, D), "p": (0.6, D), "w": (0.2, D), "k": (3.2, D)}

    def fringe(n, deep, seed):
        """Along the stalk (n long, root at the left), hanging deep: strands two apart with gaps between them."""
        rows = []
        for y in range(deep):
            row = ""
            for x in range(n):
                long = deep * (0.55 + 0.45 * math.sin(math.pi * (0.15 + 0.8 * x / n))) - (x % 2) * 1.6 - hash2(x, seed) * 0.9
                row += "." if y >= long or (x % 2 and y > deep * 0.45) else "w" if y > long - 1.3 else "p" if y > long - 2.6 else "r" if y == 0 else "d"
            rows.append(row)
        return rows
    s = Sculpt("axolotl_gills", limb("smooth", 39))
    s.box("socket", (-2, -5, -1.6), (3, 9, 4)); stalk = lambda c: (c.tone + 0.4, D)
    for k, (y, up, n) in enumerate(((3, 44, 1.0), (-0.5, 6, 1.1), (-4, -30, 0.9))):
        b, x = "socket", 0.0
        for j, (l, w) in enumerate(((5, 3), (5, 2), (4, 1))):
            b = s.bone(f"gill{k}_{j}", b, pivot=(x, y, 0.5), rot=(0, -26 if j == 0 else -8, up if j == 0 else (8 if up >= 0 else -4)))
            s.box(b, (x - 0.6, y - w / 2, 0.5 - w / 2), (l + 1, w, w), mat=stalk if j else limb("smooth", 39))
            if j < 3:
                deep = (5, 5, 4)[j]
                rows = fringe(l, deep, k * 7 + j)
                s.plane(b, (x, y - deep, 0.5), (l, deep, 0), rows, F); s.plane(b, (x, y, 0.5), (l, deep, 0), rows[::-1], F)
            x += l
    finish(s.p, "DETAIL", 0.4, "head", 0.86, 84, True, view="head"); grain("axolotl_gills")


ALL = [horns_ram, horns_goat, head_cowl, head_casque, head_jowls, gill_slits, warden_horns, warden_chest, axolotl_gills]

if __name__ == "__main__":
    want = set(sys.argv[1:])
    for f in ALL:
        if not want or f.__name__ in want: f()
