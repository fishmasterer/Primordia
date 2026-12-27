"""More of the finer creature parts (see fine.py, which writes them): the special eyes, all of them with the small living eye of eyes_basic."""
from fine import *  # noqa: F401,F403


def start(name, skin):
    s = Sculpt(name, skin); s.p.reserve = (40, 12); return s


def end(s, name, seg, pos=0.95, angle=15):
    finish(s.p, "EYES", seg, "eyes", pos, angle, True, view="mouth", min_w=64); grain(name)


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


ALL = [eyes_slit, eyes_cluster, eyes_turret, eyes_stalk]
