"""More of the finer creature parts (see fine.py, which writes them): the parts of the sea. The jet fin, cilia, spark gland, ink
sac, snout barb, sucker mouth and Old One's crest, the mouths a small swimmer wears in place of the land ones: a part whose
folder ends in _sea is worn by a body that swims and has no limbs (core/look/SeaFace.java); the coat and the shell, and the jowls."""
from fine import *  # noqa: F401,F403
from fine_crests import web, WEB
from fine_mouths import curve, older

SPARK = ((0xFF, 0xFB, 0xD8), (0xFF, 0xEE, 0x8A), (0xF2, 0xC8, 0x3E), (0xC0, 0x8A, 0x22), (0x7E, 0x54, 0x18))
INK = ((0x6E, 0x64, 0x8A), (0x4A, 0x42, 0x66), (0x33, 0x2C, 0x4A), (0x23, 0x1D, 0x35), (0x17, 0x13, 0x24))
LIP = lambda c: (max(0, c.tone - 0.5), A)
THROAT = lambda c: ramp(GUM, 2.6 + (0.4 if c.down > 0.5 else 0))
NEEDLE = {"t": ramp(BONE, 0.2), "u": ramp(BONE, 1.4), "v": ramp(BONE, 2.8)}


def needles(w, h, items, down=False):
    """Thin teeth of different lengths side by side, pale at the point. items: (column, length)."""
    g = [["."] * w for _ in range(h)]
    for x, l in items:
        for r in range(l): g[r if down else h - 1 - r][x] = "v" if r == 0 else "t" if r > l * 0.5 else "u"
    return ["".join(r) for r in g]


def mouth_basic_sea():
    """The eater of everything, as a small fish has it: soft round lips low on a flat face, a little open, turned up at the corners, that gulp."""
    s = Sculpt("mouth_basic_sea", limb("smooth", 41))
    s.box("socket", (-4, 0.2, -1), (8, 4, 2), "belly"); s.box("socket", (-2.5, 0.8, -1.8), (5, 2, 2), mat=THROAT)
    s.box("socket", (-2.5, 2.4, -3), (5, 2, 4), mat=LIP)
    for x in (1, -1): s.box("socket", (x * 3 - 1, 1.2, -2.5), (2, 2, 3), mat=LIP, rot=(0, -x * 12, 0), pivot=(x * 3, 2.6, -1.5)); s.box("socket", (x * 4.2 - 0.5, 2.2, -1.7), (1, 2, 2), mat=LIP)
    j = s.bone("jaw", "socket", pivot=(0, 0.6, 1), rot=(-4, 0, 0))
    s.box(j, (-3, -0.6, -2.7), (6, 2, 3), mat=LIP); s.box(j, (-2, -1.4, -2.2), (4, 2, 3), "belly")
    s.clip("bite", 1.0, {"jaw": BITE})
    s.clip("idle", 2.4, {"jaw": [(0, [0, 0, 0]), (0.3, [-20, 0, 0]), (0.7, [0, 0, 0]), (1.1, [-20, 0, 0]), (1.5, [0, 0, 0]), (1.9, [-14, 0, 0]), (2.4, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="OMNIVORE"); grain("mouth_basic_sea")


def mouth_fangs_sea():
    """The hunter, as the deep sea has it: no snout, but an underjaw as wide as the face that juts out and turns up, with long
    needles standing over the lip."""
    s = Sculpt("mouth_fangs_sea", limb("smooth", 42))
    s.box("socket", (-5.5, 2.4, -1.4), (11, 2, 3)); s.box("socket", (-4.5, 2, -2), (9, 2, 3), mat=LIP)
    s.box("socket", (-5, -1.4, -0.8), (10, 4, 1), mat=THROAT)
    s.plane("socket", (-4.5, 0, -1.6), (9, 2, 0), needles(9, 2, [(0, 1), (2, 2), (4, 1), (6, 2), (8, 1)], True), NEEDLE)
    j = s.bone("jaw", "socket", pivot=(0, -1, 1.5), rot=(-4, 0, 0))
    s.box(j, (-5.5, -3.4, -3.6), (11, 3, 6), mat=lambda c: ramp(GUM, 1.8) if c.n[1] > 0.5 else (c.tone + 0.3, B)); s.box(j, (-4, -4.2, -2.8), (8, 2, 5), "belly")
    s.box(j, (-4.5, -2, -4.6), (9, 2, 2), mat=LIP)
    for x in (1, -1): s.box(j, (x * 5.2 - 1, -2.8, -3.2), (2, 4, 5), rot=(-10, 0, -x * 4), pivot=(x * 5.2, -2, 0))
    s.plane(j, (-4.5, -0.2, -4), (9, 4, 0), needles(9, 4, [(0, 4), (2, 2), (3, 3), (5, 3), (6, 2), (8, 4)]), NEEDLE, rot=(8, 0, 0), pivot=(0, -0.2, -4))
    for x in (1, -1): s.plane(j, (x * 4.4, -0.4, -3.6), (0, 2, 5), ["t.u..", "v.v.v"], NEEDLE)
    s.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-34, 0, 0]), (0.42, [-34, 0, 0]), (0.5, [8, 0, 0]), (0.58, [5, 0, 0]), (1, [0, 0, 0])]})
    s.clip("idle", 1.8, {"jaw": [(0, [0, 0, 0]), (0.5, [-12, 0, 0]), (1.0, [-12, 0, 0]), (1.12, [5, 0, 0]), (1.3, [0, 0, 0]), (1.8, [0, 0, 0])]})
    finish(s.p, "MOUTH", 0.4, "mouths", view="mouth", diet="CARNIVORE"); grain("mouth_fangs_sea")


def mouth_filter_sea():
    """The sifter, as a whale shark has it: a wide slot straight across a flat face with a comb in it, a pleated underlip, and a
    soft feeler at each corner."""
    s = Sculpt("mouth_filter_sea", limb("smooth", 43))
    s.box("socket", (-6.5, 1.6, -1), (13, 3, 2)); s.box("socket", (-6, 2, -2.6), (12, 2, 3), mat=LIP); s.box("socket", (-5.5, -1, -0.6), (11, 4, 1), mat=THROAT)
    s.plane("socket", (-5.5, -1, -1.4), (11, 3, 0), ["u.u.u.u.u.u", "t.t.t.t.t.t", "v.v.v.v.v.v"], TEETH)
    for x in (1, -1): s.box("socket", (x * 6 - 1, -0.4, -2.2), (2, 3, 3), mat=LIP, rot=(0, 0, x * 8), pivot=(x * 6, 2, 0))
    j = s.bone("jaw", "socket", pivot=(0, -1, 1), rot=(-6, 0, 0)); pleat = lambda c: (c.tone + (0.9 if c.fx % 3 == 2 else 0), A)
    s.box(j, (-5.5, -2.2, -2.7), (11, 2, 4), mat=lambda c: ramp(GUM, 2) if c.n[1] > 0.5 else LIP(c)); s.box(j, (-4.5, -3.4, -1.9), (9, 2, 3), mat=pleat)
    for x in (1, -1):
        curve(s, "feeler" + "lr"[x > 0], "socket", (x * 6.6, 1.4, -1.6), [(3, 1, (-10, 0, x * 40)), (3, 1, (-14, 0, -x * 18)), (2, 1, (-20, 0, -x * 20))], lambda i, n: lambda c: (c.tone + 0.3 * i, B if i == 0 else D))
    s.clip("idle", 2.0, {"jaw": [(0, [0, 0, 0]), (0.5, [-14, 0, 0]), (1.0, [-14, 0, 0]), (1.5, [0, 0, 0]), (2.0, [0, 0, 0])]})
    s.clip("bite", 1.0, {"jaw": BITE})
    finish(s.p, "MOUTH", 0.3, "mouths", view="mouth", diet="HERBIVORE"); grain("mouth_filter_sea")


def mouth_sucker():
    """A lamprey's mouth: a round soft cup with a thick lip, rings of small teeth going down it, and no jaw."""
    s = Sculpt("mouth_sucker", limb("smooth", 44)); cy = 1.5
    for i, (w, h, z, d) in enumerate(((6, 6, -1, 3), (9, 5, -2.6, 3), (5, 9, -2.8, 3), (7, 7, -3, 3))): s.box("socket", (-w / 2, cy - h / 2, z), (w, h, d), mat=None if i == 0 else LIP)
    rows = []
    for y in range(7):
        row = ""
        for x in range(7):
            r = math.hypot(x - 3, y - 3)
            row += "." if r > 3.7 else "l" if r > 2.9 else ("t" if (x + y) % 2 else "g") if r > 1.9 else "h" if r > 1.1 else "k"
        rows.append(row)
    s.plane("socket", (-3.5, cy - 3.5, -3.2), (7, 7, 0), rows, {"l": (1, A), "t": ramp(BONE, 0.2), "g": ramp(GUM, 1.6), "h": ramp(GUM, 2.4), "k": ramp(DARK, 4)})
    tracks = {}
    for i in range(8):                                                                     # the big teeth stand on the lip and point in
        a = math.radians(i * 45 + 22.5); x, y = math.cos(a) * 3, cy + math.sin(a) * 3
        b = s.bone(f"tooth{i}", "socket", pivot=(x, y, -3.2)); s.box(b, (x - 0.5, y - 0.5, -4), (1, 1, 1), "tooth"); q = [-50 * math.sin(a), 50 * math.cos(a), 0]
        tracks[b] = [(0, [0, 0, 0]), (0.3, [-v for v in q]), (0.5, q), (0.7, q), (1, [0, 0, 0])]
    s.clip("bite", 1.0, tracks)
    finish(s.p, "MOUTH", 0.25, "mouths", view="mouth", diet="CARNIVORE", min_w=64); grain("mouth_sucker")


def fin_jet():
    """A squid's jet: a ribbed funnel along the back with its mouth open behind it, that lets go of the water it took in, and
    three fins swept back off it."""
    s = Sculpt("fin_jet", limb("smooth", 45)); hole = lambda c: ramp(DARK, 4 if 0 < c.fx < c.fw - 1 and 0 < c.fy < c.fh - 1 else 2.6)
    rib = lambda c: (c.tone + (1.2 if c.fx % 3 == 1 and abs(c.n[0]) > 0.5 or c.fy % 3 == 1 and c.n[1] > 0.5 else 0), B)
    s.box("socket", (-2.5, -1.4, -7), (5, 4, 12)); s.box("socket", (-2, 0.8, -8.4), (4, 3, 5), rot=(16, 0, 0), pivot=(0, 1, -5))
    s.box("socket", (-3, 0.6, -4), (6, 5, 6), mat=rib); s.box("socket", (-2.5, 1.2, 1.6), (5, 4, 4), mat=rib)
    s.box("socket", (-3, 0.8, 4.8), (6, 5, 2), mat=lambda c: (c.tone, D)); s.box("socket", (-3.5, 0.3, 6.4), (7, 6, 2), mat=lambda c: hole(c) if c.n[2] > 0.5 else (max(0, c.tone - 0.4), A))
    legend = {"r": (2.4, D), "1": (1.3, A), "2": (2, A), "k": (2.8, D)}

    def swept(w, l, back, chord):
        """A delta that leans back: rows from its tip to its root, front at the left. A strong front ray, two more in the skin, a dark hem."""
        rows = []
        for y in range(w - 1, -1, -1):
            a, e = y * back, y * back + chord * (1 - 0.72 * y / (w - 1))
            rows.append("".join("." if x < a - 0.5 or x > e else "r" if x < a + 1 or y in (0,) else "k" if x > e - 1 or y == w - 1 else "r" if abs(x - y * back * 1.25 - 4.5) < 0.6 else "1" if y > w * 0.5 else "2" for x in range(l)))
        return rows
    s.plane(s.bone("fin", "socket", pivot=(0, 4, -2)), (0, 5, -4), (0, 8, 15), swept(8, 15, 1.1, 10), legend)
    side = swept(8, 14, 0.95, 9)
    for x in (1, -1):                                                                      # lying flat: rows run front to back, the creature's right at the left
        cols = [[side[r][z] for r in range(8)] for z in range(14)]
        s.plane(s.bone("fins" + "lr"[x > 0], "socket", pivot=(x * 2.6, 3, 0), rot=(0, 0, x * -14)), (2.6 if x > 0 else -10.6, 3, -3), (8, 0, 14), ["".join(q if x > 0 else q[::-1]) for q in cols], legend)
    finish(s.p, "FIN", 0.5, "tail", 0.2, 0, False, min_w=64); grain("fin_jet")


def cilia():
    """A band of fine hairs along the back that beat in the water: three rows, each hair bent back, pale at its end."""
    s = Sculpt("cilia", limb("smooth", 46)); s.box("socket", (-2, -1, -9), (4, 2, 18)); s.box("socket", (-1, 0.4, -10), (2, 1, 20), "belly")
    for i, (x, lean, h) in enumerate(((0, 0, 8), (1.6, -38, 7), (-1.6, 38, 7))):
        b = s.bone(f"spring_{i}", "socket", pivot=(x, 0.6, 0), rot=(0, 0, lean))
        g = [["."] * 22 for _ in range(h)]
        for k in range(7):
            n = h - (k in (0, 6)) - k % 2
            for r in range(n): g[h - 1 - r][min(21, 1 + k * 3 + r * r // 16)] = "b" if r < 2 else "a" if r < n - 1 else "w"
        s.plane(b, (x, 0.6, -10), (0, h, 22), ["".join(q) for q in g], {"b": (2, B), "a": (1.4, A), "w": (0.2, A)})
    finish(s.p, "DETAIL", 0.25, "tail", 0.5, 0, False, min_w=64); grain("cilia")


def spark_gland():
    """An electric organ: a bright bulb banded with muscle in a cup of hide, between two prongs that the spark jumps across."""
    s = Sculpt("spark_gland", limb("smooth", 47))
    lit = lambda c: (1.6 + 0.6 * c.down, B) if c.fy % 3 == 2 and abs(c.n[1]) < 0.5 else ("lit", SPARK[min(4, int(0.6 + c.down * 2 + (c.fx in (0, c.fw - 1))))], 200)
    s.box("socket", (-3.5, -1.4, -3.5), (7, 3, 7)); s.box("socket", (-3, 1, -3), (6, 6, 6), mat=lit); s.box("socket", (-2, 6.4, -2), (4, 2, 4), mat=lambda c: ("lit", SPARK[0 if c.n[1] > 0.5 else 1], 230))
    for x in (1, -1):
        s.box("socket", (x * 3.6 - 1, -0.6, -1.5), (2, 5, 3), rot=(0, 0, -x * 8), pivot=(x * 3.6, 0, 0)); b, y = "socket", 4
        for i, (l, w, r) in enumerate(((4, 2, -16), (3, 1, 26), (2, 1, 24))):
            b = s.bone(f"prong{i}{'lr'[x > 0]}", b, pivot=(x * 4, y, 0), rot=(0, 0, x * r)); s.box(b, (x * 4 - w / 2, y - 0.3, -w / 2), (w, l + (i != 1), w), mat=(lambda c: ("lit", SPARK[1], 230)) if i == 2 else (lambda c: (c.tone, D))); y += l
    finish(s.p, "DETAIL", 0.3, "tail", 0.6, 0, False, min_w=64, glow=True); grain("spark_gland")


def ink_sac():
    """A sac of ink: a fat dark drop with veins over it, held in a cuff of hide, with a short spout behind."""
    s = Sculpt("ink_sac", limb("smooth", 48))

    def sac(c):
        a, b = side_ab(c); v = hash2((a + b) // 3, (a - b) // 5, 48)
        if c.n[1] > 0.5 and c.fx in (1, 2) and c.fy in (1, 2) and c.tag == "top": return ramp(INK, 0)                   # wet
        return (1.8, D) if v < 0.16 else ramp(INK, c.tone * 0.9 + 0.2 + c.down * 0.5)
    s.box("socket", (-3, -1.4, -4), (6, 3, 8))
    s.box("socket", (-4, 0.6, -4.4), (8, 5, 9), mat=sac); s.box("socket", (-4.6, 1.4, -3), (9, 3, 6), mat=sac); s.box("socket", (-3, 5, -3), (6, 2, 6), "top", mat=sac); s.box("socket", (-3, 1.4, 4), (6, 3, 2), mat=sac)
    b = s.bone("spout", "socket", pivot=(0, 3, 5), rot=(20, 0, 0)); s.box(b, (-1.5, 1.6, 5), (3, 3, 2), mat=sac); s.box(b, (-1, 2, 6.6), (2, 2, 3), mat=lambda c: ramp(DARK, 4) if c.n[2] > 0.5 else (c.tone, D))
    for x in (1, -1): s.box("socket", (x * 3.4 - 1, -0.4, -5), (2, 4, 3), rot=(-14, 0, x * 6), pivot=(x * 3, 0, -4))
    finish(s.p, "DETAIL", 0.35, "tail", 0.45, 0, False, min_w=64); grain("ink_sac")


def snout_barb():
    """A bony lance on the snout that points ahead, dark at its root and pale at its point, with hooks that lean back."""
    s = Sculpt("snout_barb", limb("smooth", 49)); s.box("socket", (-2.5, -1.4, -2.5), (5, 3, 6))
    b, y = "socket", 0.4
    for i, (l, w, r) in enumerate(((4, 3, -58), (5, 2, -12), (4, 2, -4), (4, 1, 4))):
        b = s.bone(f"barb{i}", b, pivot=(0, y, 0), rot=(r, 0, 0)); s.box(b, (-w / 2, y - 0.3, -w / 2), (w, l + (i != 1), w), mat=older(i, 4))
        if i in (1, 2):
            for x in (1, -1): s.box(b, (x * w / 2 - 0.5, y + 1, -0.5), (1, 2, 1), mat=older(2, 4), rot=(0, 0, x * 35), pivot=(x * w / 2, y + 3, 0))
        y += l
    finish(s.p, "DETAIL", 0.3, "head", 0.98, 0, False, view="mouth", min_w=64); grain("snout_barb")


def old_ones_crest():
    """The Old One's own crest: a tall torn sail on long rays, and at the end of the three longest a light, as the deep has them."""
    s = Sculpt("old_ones_crest", limb("smooth", 50)); s.box("socket", (-1.5, -1.2, -11), (3, 3, 22)); s.box("socket", (-1, -4, -8), (2, 4, 16)); s.box("socket", (-1, 1, -9), (2, 1, 18), "belly")
    tall = lambda u: (0.45 + 0.4 * math.sin(math.pi * min(1, u * 1.15 + 0.08))) * (0.82 if int(u * 24) % 5 == 3 else 1)
    b = s.bone("sail", "socket", pivot=(0, 1, 0)); s.plane(b, (0, 1, -11), (0, 17, 24), web(24, 17, tall, gap=6), WEB)
    for i, (z, l, r) in enumerate(((-9, 11, 4), (-3, 15, 14), (4, 13, 26))):
        q = s.bone(f"ray{i}", b, pivot=(0, 1, z), rot=(r, 0, 0)); s.box(q, (-0.5, 0.6, z - 0.5), (1, l, 1), mat=lambda c: (2.6 - 1.6 * (1 - c.down), D))
        s.box(q, (-1, l + 0.4, z - 1), (2, 2, 2), mat=lambda c: ("glow", 0.2 + 0.8 * c.down, A, 230)); s.box(q, (-0.5, l + 2, z - 0.5), (1, 1, 1), mat=lambda c: ("glow", 0, A, 230))
    finish(s.p, "DETAIL", 0.3, "head", 0.7, 0, False, min_w=64, glow=True); grain("old_ones_crest")


def body_fur():
    """A coat: thick fur over the back in overlapping rows, locks hanging down both flanks and a line of hackles on the spine."""
    s = Sculpt("body_fur", limb("fur", 51))
    s.box("socket", (-6, -1.6, -11), (12, 3, 22)); s.box("socket", (-4, 0.4, -10), (8, 2, 20))
    for i, z in enumerate((-9, -3, 3)):                                                    # each row lies over the one behind it
        b = s.bone(f"row{i}", "socket", pivot=(0, 1, z), rot=(-7, 0, 0)); s.box(b, (-6.5 + i * 0.4, -0.2, z), (13 - i, 2, 7))
        s.plane(b, (-6.5 + i * 0.4, -2.2, z + 7.05), (13 - i, 4, 0), locks(13 - i, 4, 52 + i), FRILL)
    for x in (1, -1):
        for k, (dx, h) in enumerate(((6.2, 8), (6.9, 5))): mane(s, "socket", (x * dx, 1 + k * 0.6, -11), 22, h, 56 + k + x, True, rot=(0, 0, x * (12 + k * 14)), pivot=(x * dx, 1, 0))
    sheet(s, "socket", 0, 1.6, -11, 24, 7, [(0.5 + i * 3.1, 0, 52, 6 - (i % 2) * 1.5, 2.6, -24) for i in range(7)], tip="s", at=0.5)
    s.clip("brace", 1.0, {f"row{i}": [(0, [0, 0, 0]), (0.2, [-9, 0, 0]), (0.8, [-9, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(s.p, "BODY", 0.2, "back", 0.5, 0, False, min_w=64); grain("body_fur")


def body_shell():
    """A tortoise's shell: a dome of big plates with dark seams between them and growth rings in each, and a pale rim that flares."""
    s = Sculpt("body_shell", limb("smooth", 53))

    def scute(c):
        if abs(c.n[1]) < 0.5: return (c.tone + (1.2 if (c.z if abs(c.n[0]) > 0.5 else c.x) % 6 < 1 else 0), A) if c.fy < c.fh - 1 else (3.2, A)
        if c.n[1] < 0: return (3, D)
        u, v = min(c.x % 6, 6 - c.x % 6), min(c.z % 6, 6 - c.z % 6); d = min(u, v)
        return (2.6, A) if d < 1 else (1.4, A) if d < 2 else (0.5, A)
    rim = lambda c: ramp(BONE, c.tone * 0.9 + (0.9 if (c.z if abs(c.n[0]) > 0.5 or abs(c.n[1]) > 0.5 and c.fw < 4 else c.x) % 4 < 1 else 0))
    s.box("socket", (-7, -2, -11), (14, 3, 22)); s.box("socket", (-7.5, 0.6, -10.5), (15, 2, 21), mat=scute)
    s.box("socket", (-6.5, 2.4, -9), (13, 2, 18), mat=scute); s.box("socket", (-5, 4.2, -7), (10, 2, 14), mat=scute); s.box("socket", (-3, 5.8, -4), (6, 1, 9), mat=scute)
    for x in (1, -1): s.box("socket", (x * 8 - 1.5, -0.6, -10), (3, 2, 20), mat=rim, rot=(0, 0, -x * 24), pivot=(x * 7.5, 0.6, 0))
    for z in (1, -1): s.box("socket", (-6, -0.4, z * 11 - 1), (12, 2, 2), mat=rim, rot=(z * 20, 0, 0), pivot=(0, 0.6, z * 10.5))
    finish(s.p, "BODY", 0.2, "back", 0.5, 0, False, min_w=64); grain("body_shell")


def head_jowls():
    """Jowls: a heavy cheek that lies along the jaw in the creature's own hide, fullest at its corner, with a fold under it and a low
    knob of bone. It is worn on each side, so it stands out little."""
    s = Sculpt("head_jowls", limb("smooth", 54))
    s.box("socket", (-3, -2, -4), (6, 2, 8)); s.box("socket", (-2.5, -0.6, -1.4), (5, 1, 5))
    s.box("socket", (-2, -1.6, -6), (4, 1, 3), rot=(-10, 0, 0), pivot=(0, 0, -4)); s.box("socket", (-3.4, -2.2, 0), (2, 2, 4), "belly")
    b = s.bone("knob0", "socket", pivot=(0, 0, 1.6), rot=(34, 0, 0)); s.box(b, (-1, -0.4, 0.6), (2, 2, 2), mat=older(0, 2)); s.box(b, (-0.5, 1.2, 1.1), (1, 1, 1), mat=older(1, 2))
    finish(s.p, "DETAIL", 0.35, "forms", 0.9, 115, True, view="head"); grain("head_jowls")


ALL = [mouth_basic_sea, mouth_fangs_sea, mouth_filter_sea, mouth_sucker, fin_jet, cilia, spark_gland, ink_sac, snout_barb, old_ones_crest, body_fur, body_shell, head_jowls]
