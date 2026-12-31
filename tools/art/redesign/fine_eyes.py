"""More of the finer creature parts (see fine.py, which writes them): the special eyes, all of them with the small living eye of eyes_basic."""
from fine import *  # noqa: F401,F403


def start(name, skin):
    s = Sculpt(name, skin); s.p.reserve = (40, 12); return s


def end(s, name, seg, pos=0.95, angle=15):
    finish(s.p, "EYES", seg, "eyes", pos, angle, True, view="mouth", min_w=64); grain(name)
    f = os.path.join(kit.OUT, name, "glow.png"); lit = getattr(s.p, "lit", None)
    if lit:                                                                 # the iris is drawn full bright in the dark
        from PIL import Image
        g = Image.new("RGBA", (s.p.w, s.p.h), (0, 0, 0, 0)); g.paste((255, 255, 255, 255), (lit[0], lit[1], lit[0] + lit[2], lit[1] + lit[3])); g.save(f)
    elif os.path.exists(f): os.remove(f)


def eyes_slit():
    """A hunter's eye: a broad iris split by an upright slit, under a hood of hide that slants down to the nose."""
    s = start("eyes_slit", limb("scales", 21)); s.bone("eye", "socket")
    living_eye(s.p, (-2.5, -2, -1), (5, 4, 1), iris=3, pupil=1)
    s.box("socket", (-3, 2, -1.5), (6, 1, 2), rot=(0, 0, 5), pivot=(0, 2, 0))
    end(s, "eyes_slit", 0.12)


def eyes_cluster():
    """A spider's eyes: one living eye, and four dark beads in falling sizes round its outer side, all set in one low mound."""
    s = start("eyes_cluster", limb("smooth", 22)); s.bone("eye", "socket")
    living_eye(s.p, (-2.5, -2, -1.6), (4, 3, 1), iris=3)

    def bead(s, u, v, w, h, d):
        flat(lambda s, q: s.fixed(*q, PUPIL))(s, u, v, w, h, d); x, y = faces(u, v, w, h, d)["north"][:2]
        if w > 1: s.fixed(x, y, GLINT)                                  # the smallest are one pixel: a light on them would be all of them
    s.bone("beads", "socket")
    for k, (at, n) in enumerate((((0.2, 1.9, -1.4), 2), ((2.2, 0.2, -1.3), 2), ((-1.8, 2.2, -1.3), 1), ((2.3, -1.9, -1.2), 1))): s.p.box("beads", list(at), [n, n, 1], bead, uv=[33, 3 * k])
    s.box("socket", (-2.8, -2.4, -0.8), (7, 5, 2)); s.box("socket", (-2.4, 2, -0.7), (5, 2, 2))
    end(s, "eyes_cluster", 0.12, angle=5)


def eyes_turret():
    """A chameleon's eye: a short cone of pebbled skin that stands out past the side of the face, with a small bright eye at its end."""
    s = start("eyes_turret", limb("scales", 23))

    def pebbled(k): return lambda c: (c.tone + (1 if hash2(c.fx, c.fy, k, 23) < 0.25 else 0) + 0.5 * k, B)
    b = s.bone("cone", "socket", pivot=(0.5, 0, 0), rot=(4, 14, 0)); s.box(b, (-2.6, -3, -1.6), (6, 6, 3), mat=pebbled(0)); s.box(b, (-2, -2.5, -3.2), (5, 5, 2), mat=pebbled(1))
    s.bone("eye", b, pivot=(0.5, 0, -3)); living_eye(s.p, (-1.5, -1.5, -3.8), (4, 3, 1), iris=3)
    end(s, "eyes_turret", 0.2, angle=20)


def eyes_stalk():
    """Eyes on stalks: a ringed stem that tapers and bows outward, and a round knob on top with an eye in it."""
    s = start("eyes_stalk", limb("smooth", 24))

    def stem(c): return (c.tone + (1.1 if c.fy % 3 == 2 and abs(c.n[1]) < 0.5 else 0), B)
    b = s.bone("spring_stalk", "socket", pivot=(0, 0, 0)); s.box(b, (-2.5, -1.5, -2.5), (5, 3, 5), mat=stem); s.box(b, (-1.5, 1, -1.5), (3, 4, 3), mat=stem, rot=(0, 0, -8), pivot=(0, 1, 0))
    s.box(b, (-1.0, 4, -1), (2, 5, 2), mat=stem, rot=(0, 0, 4), pivot=(0, 6, 0)); s.bone("eye", b, pivot=(1.5, 8, 0), rot=(0, 16, 0))
    living_eye(s.p, (-0.5, 8.6, -3.2), (5, 4, 1))
    s.box("eye", (-1, 7.6, -2.6), (6, 6, 5)); s.box("eye", (0, 13.2, -1.8), (4, 1, 4), "mark")
    end(s, "eyes_stalk", 0.35, 0.93, 0)


# ------------------------------------------------------------------------------------------------ eyes that are mostly iris

NIGHT, NIGHT2 = (0x2A, 0x24, 0x38), (0x3C, 0x34, 0x50)


def iris_of(rows, ch=IRIS):
    """An iris drawn pixel by pixel: digits are tones 0 (light) to 4 (deep), w and s the white and its shade."""
    def paint(s, u, v, w, h, d):
        for x0, y0, fw, fh in faces(u, v, w, h, d).values():
            for y in range(fh):
                for x in range(fw):
                    c = rows[min(y, len(rows) - 1)][min(x, len(rows[0]) - 1)]; at = (x0 + x, y0 + y)
                    if c == "w": s.fixed(*at, WHITE)
                    elif c == "s": s.fixed(*at, SHADE)
                    elif c == "n": s.fixed(*at, NIGHT)
                    elif c == "m": s.fixed(*at, NIGHT2)
                    elif c == "g": s.fixed(*at, GLINT)
                    else: s.grey(*at, (240, 190, 140, 95, 55)[int(c)], ch)
    return paint


def big_eye(s, at, size, iris, pupil, white=None, glint=((0, 0),), lash=(), bare=False, ch=IRIS, hues=True, lit=None, more=()):
    """A living eye with an iris of its own drawing. pupil: cubes (x, y, w, h) about its middle. glint: which pixel of which of them
    is lit: (cube, pixel from the left). lash: cubes (x, y, w, h, d) on the edge of the upper lid. more: places of further eyes like it."""
    p = s.p; w, h, d = size; row = h + d

    def side(s, u, v, w, h, d):
        for name, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
            for y in range(fh):
                for x in range(fw):
                    if name != "north": s.grey(x0 + x, y0 + y, 95, B)
                    elif white: iris_of(white, ch)(s, u, v, w, h, d) if x == y == 0 else None
                    else: s.fixed(x0 + x, y0 + y, SHADE if y == 0 else WHITE)

    def solid(at, wide, high):                                              # a block of one colour: these cubes may be parts of a pixel big
        for y in range(math.ceil(high)):
            for x in range(math.ceil(wide)): p_sheet[0].fixed(at[0] + x, at[1] + y, PUPIL)
    p_sheet = [None]

    def dark(k, w, h):
        def paint(s, u, v, *_):
            p_sheet[0] = s; solid((u, v), 2 * w + 2, h + 1)
            for c, px in glint:
                if c == k: s.fixed(u + 1 + px % int(w), v + 1 + px // int(w), GLINT)
        return paint

    def hair(w, h, d):
        def paint(s, u, v, *_): p_sheet[0] = s; solid((u, v), 2 * w + 2 * d, h + d)
        return paint
    p.box("eye", list(at), list(size), side, uv=[0, 0])
    for a in more: p.box("eye", list(a), list(size), side, uv=[0, 0])
    z = at[2] - 0.2; u = 0
    if hues: p.bone("hues", "eye")
    if bare: p.bone("bare", "eye")
    iw, ih = len(iris[0]), len(iris)
    p.bone("iris", "eye"); p.box("iris", [-iw / 2, -ih / 2, z], [iw, ih, 1], iris_of(iris, ch), uv=[u, row]); u += 2 * iw + 2; tall = ih + 1
    if lit: p.lit = (1, row + 1, iw, ih)
    p.bone("pupil", "eye")
    for k, (x, y, pw, ph) in enumerate(pupil): p.box("pupil", [x, y, z], [pw, ph, 1], dark(k, pw, ph), uv=[u, row]); u += math.ceil(2 * pw + 2); tall = max(tall, math.ceil(ph) + 1)
    for name, g in (("lid", 150), ("lid_line", 72), ("lid_low", 160)):
        p.bone(name, "eye"); p.box(name, [-0.5, -0.5, z], [1, 1, 1], flat(lambda s, q, g=g: s.grey(*q, g, B)), uv=[u, row]); u += 4
    if lash:
        p.bone("lash", "eye")
        for x, y, lw, lh, ld in lash: p.box("lash", [x, y, -ld / 2], [lw, lh, ld], hair(lw, lh, ld), uv=[u, row]); u += math.ceil(2 * lw + 2 * ld); tall = max(tall, math.ceil(lh + ld))
    assert u <= 64, (p.name, u)
    assert row + tall <= 12, (p.name, row + tall)


def begin(name, skin="smooth", seed=0):
    s = Sculpt(name, limb(skin, seed)); s.p.reserve = (64, 12); s.bone("eye", "socket"); return s


def eyes_almond():
    """Tall, dark and glossy from edge to edge, slanting up and out, with two lights in it: it gives nothing away."""
    s = Sculpt("eyes_almond", limb("smooth", 0)); s.p.reserve = (64, 12); s.bone("eye", "socket", pivot=(0, 0, 0), rot=(0, 0, 6))
    big_eye(s, (-2.5, -1.5, -1), (5, 3, 1), ["nnnnn", "n333n", "32223"], [(-1.7, -1.5, 3.4, 4)], glint=((0, 0), (0, 1), (0, 8)))
    end(s, "eyes_almond", 0.12, angle=50)


def eyes_dot():
    """A button: round, black and shiny, with a thin ring of colour. A small bird's or a mouse's."""
    s = begin("eyes_dot")
    big_eye(s, (-1.5, -1.5, -1), (3, 3, 1), ["333", "323", "222"], [(-1.5, -1.5, 3, 3)])
    end(s, "eyes_dot", 0.12, angle=50)


def eyes_orb():
    """A round lamp of an eye: rings of colour from a dark rim to a bright middle, and a round pupil."""
    s = begin("eyes_orb")
    big_eye(s, (-2.5, -2, -1), (5, 4, 1), ["44444", "42224", "41g14", "43134"], [(-1, -1, 2, 2)], glint=((0, 1),))
    s.box("socket", (-3, 2, -1.3), (6, 1, 2)); s.box("socket", (-3, -3, -0.8), (6, 1, 1))
    end(s, "eyes_orb", 0.12, angle=50)


def eyes_beads():
    """Three small eyes in a bent row on each side, that all look the same way."""
    s = begin("eyes_beads")
    big_eye(s, (-2.6, -2, -1.2), (2, 2, 1), ["33", "11"], [(-0.7, -0.8, 1.5, 1.8)], more=((0, -0.6, -1.2), (1.4, 2, -1.1)))
    s.box("socket", (-3, -2.6, -0.7), (6, 4, 1)); s.box("socket", (0, 1.2, -0.6), (4, 3, 1))
    end(s, "eyes_beads", 0.12, angle=30)


def eyes_lantern():
    """A lit eye: warm all over, brightest low down, with a narrow slit."""
    s = begin("eyes_lantern")
    big_eye(s, (-2, -2, -1), (4, 4, 1), ["322g", "2112", "1111", "1001"], [(-0.6, -2, 1.2, 4)], glint=(), lit=True)
    s.box("socket", (-2.5, 2, -1.4), (5, 1, 2))
    end(s, "eyes_lantern", 0.12, angle=50)


def eyes_lidded():
    """A crocodile's: gold, with an upright slit, in thick folds of hide above and below."""
    s = begin("eyes_lidded", "scales", 25)
    big_eye(s, (-2.5, -1.5, -1), (5, 3, 1), ["333g3", "22122", "11211"], [(-0.7, -1.5, 1.4, 4)], glint=())
    s.box("socket", (-3.5, 1.2, -2), (7, 2, 2), rot=(-8, 0, 4), pivot=(0, 1.2, 0)); s.box("socket", (-3, -2.7, -1.5), (6, 1, 1)); s.box("socket", (-1.5, 3, -1.4), (4, 1, 1), "mark")
    end(s, "eyes_lidded", 0.14, angle=22)


def eyes_glow():
    """A pale fire in a black eye, under a hard brow: only the iris shows in the dark."""
    s = begin("eyes_glow", "scales", 26)
    big_eye(s, (-2.5, -2, -1), (5, 4, 1), ["111", "111", "000"], [(-0.5, -0.5, 1, 1)], ["nnnnn", "nnnnn", "nnnnn", "mmmmm"], glint=(), lit=True)
    s.box("socket", (-3.4, 1.6, -2), (7, 2, 2), rot=(0, 0, 10), pivot=(0, 1.6, 0))
    end(s, "eyes_glow", 0.12, angle=30)


def eyes_compound():
    """An insect's: a dome of facets, over which a dark spot wanders after what it looks at."""
    s = begin("eyes_compound")
    big_eye(s, (-2.5, -2, -2), (5, 4, 1), ["2"], [(-0.7, -0.7, 1.5, 1.6)], ["02020", "20202", "03131", "31313"], glint=(), bare=True, ch=D, hues=False)
    s.p.box("socket", [-3, -2.5, -1.2], [6, 5, 2], flat(lambda s, q: s.grey(*q, (170, 95)[(q[0] + q[1]) % 2], D)))
    end(s, "eyes_compound", 0.15, angle=40)


def eyes_goat():
    """A goat's: gold from edge to edge, with a level bar for a pupil that sees all round."""
    s = begin("eyes_goat")
    big_eye(s, (-2.5, -1.5, -1), (5, 3, 1), ["333g3", "21112", "11111"], [(-2, -0.7, 4.4, 1.5)], glint=())
    end(s, "eyes_goat", 0.12, angle=30)


def eyes_doe():
    """A deer's: large, dark and soft, two lights in it, and long lashes that sweep back."""
    s = begin("eyes_doe")
    big_eye(s, (-2.5, -2, -1), (5, 4, 1), ["4333s", "3222w", "2111w", "2101w"], [(-1.8, -2, 3.7, 4)], glint=((0, 0), (0, 1), (0, 8)), hues=False,
            lash=((-2.6, -0.1, 5, 0.5, 1.2), (1.9, 0, 1, 1.2, 1), (2.7, 0.3, 1, 1.2, 1)))
    end(s, "eyes_doe", 0.12, angle=30)


def eyes_owl():
    """An owl's: a wide bright ring round a large black middle, set in a pale disc of feathers."""
    s = begin("eyes_owl", "fur", 27)
    big_eye(s, (-2.5, -2.5, -1.4), (5, 5, 1), ["33333", "31113", "31g13", "31113", "32223"], [(-1.3, -1.3, 2.7, 2.7)], glint=((0, 0),))
    s.box("socket", (-3.5, -3.5, -0.8), (7, 7, 1), "belly"); s.box("socket", (-1.5, 3, -1.6), (6, 1, 2), "mark", rot=(0, 0, 14), pivot=(-1.5, 3, 0))
    end(s, "eyes_owl", 0.14, angle=20)


def eyes_gecko():
    """A gecko's: huge and marbled, with a thin wavy slit, and no lid to speak of."""
    s = begin("eyes_gecko", "scales", 28)
    big_eye(s, (-2.5, -2.5, -1.6), (5, 5, 1), ["3323g", "32213", "21122", "31122", "32133"], [(-0.7, 1, 1, 1.8), (0, -0.8, 1, 1.8), (-0.7, -2.6, 1, 1.8)], glint=())
    s.box("socket", (-3, -3, -1), (6, 6, 1))
    end(s, "eyes_gecko", 0.12, angle=30)


def eyes_frog():
    """A frog's: gold with a level pupil, in a round bulge that stands up out of the head."""
    s = begin("eyes_frog", "smooth", 29)
    big_eye(s, (-2, -0.5, -3), (4, 3, 1), ["333g", "2112", "1111"], [(-1.6, -0.6, 3.4, 1.5)], glint=())
    s.box("socket", (-3, -1.6, -2.4), (6, 5, 4)); s.box("socket", (-2, 3.4, -1.9), (4, 1, 3), "mark")
    end(s, "eyes_frog", 0.2, angle=5)


def eyes_hawk():
    """A hawk's: a pale stare with a pinpoint pupil, under a brow that never softens."""
    s = begin("eyes_hawk", "smooth", 30)
    big_eye(s, (-2, -1.5, -1), (4, 3, 1), ["322g", "2112", "1001"], [(-0.7, -0.7, 1.5, 1.6)], glint=())
    s.box("socket", (-3.2, 1.1, -2.2), (6, 1, 2), "mark", rot=(0, 0, 16), pivot=(0, 1.1, 0))
    end(s, "eyes_hawk", 0.14, angle=15)


def eyes_cuttle():
    """A cuttlefish's: a wide pale eye with a pupil like a wave."""
    s = begin("eyes_cuttle", "smooth", 31)
    big_eye(s, (-3, -1.5, -1), (6, 3, 1), ["2222g2", "111111", "110011"], [(-2.5, 0, 1.1, 1.6), (-1.5, -1.1, 1.1, 1.6), (-0.5, 0, 1.1, 1.6), (0.5, -1.1, 1.1, 1.6), (1.5, 0, 1.1, 1.6)], glint=())
    s.box("socket", (-3.5, 1.5, -1.4), (7, 1, 2))
    end(s, "eyes_cuttle", 0.12, angle=30)


def eyes_masked():
    """A small living eye in a dark patch that runs down the cheek, with a pale spot for a brow. A badger's or a panda's."""
    s = begin("eyes_masked", "fur", 32)
    big_eye(s, (-2, -1.5, -1.2), (4, 3, 1), ["33", "22", "11"], [(-1, -1.5, 2, 3)], hues=False)
    s.box("socket", (-3, -2.5, -0.6), (6, 5, 1), "mark"); s.box("socket", (-2.4, -4, -0.5), (4, 2, 1), "mark"); s.box("socket", (0, 2.2, -0.8), (3, 1, 1), "belly")
    end(s, "eyes_masked", 0.12, angle=20)


ALL = [eyes_slit, eyes_cluster, eyes_turret, eyes_stalk, eyes_almond, eyes_dot, eyes_orb, eyes_beads, eyes_lantern, eyes_lidded, eyes_glow, eyes_compound,
       eyes_goat, eyes_doe, eyes_owl, eyes_gecko, eyes_frog, eyes_hawk, eyes_cuttle, eyes_masked]
