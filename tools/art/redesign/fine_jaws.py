"""Mouths to find and wear on any body, grown out of the best starter faces (fine_faces.py): the same face drawn bolder, so that finding one
shows even on the body that was born with it. Each eats in the face's own way (its clip "eat")."""
from fine import *  # noqa: F401,F403
import fine_faces as faces
from fine_faces import Face, billed, keratin, pair
from fine_mouths import curve, tooth


def grown(name, face, diet, reach, more):
    def draw():
        Face.part = (name, diet, reach, more)
        try: face()
        finally: Face.part = None
    draw.__name__ = name; draw.__doc__ = (more or face).__doc__; return draw


def long_bill(s):
    """A wader's bill that bends down like a sickle, banded at the root."""
    b, z = faces.chain(s, "tip", (0, 4.3, -17.2), ((4, 2, 2, -13), (4, 2, 1, -13)), lambda i, n: billed(1.8 + i * 0.6), "bill3")
    q = s.bone("low1", "low", pivot=(0, 0.6, -15), rot=(-16, 0, 0)); s.box(q, (-0.5, -0.4, -21), (1, 1, 7), mat=billed(1.8))
    s.box("bill1", (-2, 1.2, -9.4), (4, 3.4, 1.5), "belly")


def duck(s):
    """A broad bill with a comb along its edge that strains the mud."""
    for x in (1, -1): s.plane("socket", (x * 5.2, -1.6, -14), (0, 2, 5), ["uuuuu", "u.u.u"], TEETH, rot=(6, 0, 0), pivot=(0, 2, -10))
    s.box("socket", (-1.5, 2.6, -14.6), (3, 1, 8), "mark", rot=(4, 0, 0), pivot=(0, 2, -10)); s.box("socket", (-1, 1.2, -16), (2, 2, 2), mat=keratin(1.4, False), rot=(6, 0, 0), pivot=(0, 2, -10))


def horned(s):
    """Shears of horn with a real horn on the nose, thick at the root and leaning forward."""
    curve(s, "nose", "socket", (0, 9, -7.6), [(3, 4, (128, 0, 0)), (3, 3, (18, 0, 0)), (2, 2, (16, 0, 0)), (2, 1, (12, 0, 0))])


def river(s):
    """A crocodile's spade with a ridge of scutes and fangs that stand outside the lip."""
    for i, z in enumerate((-10.4, -7.4, -4.4)): pair(s, "socket", (0.7, 3.4 + i * 0.36, z), (2, 1.6, 2), "mark", rot=(-7, 0, 0), pivot=(0, 3, -11))
    pair(s, "socket", (3.6, -2.6, -13.6), (1, 3, 1), mat=tooth); pair(s, "socket", (3.5, -2.4, -8.6), (1, 3, 1), mat=tooth); pair(s, "jaw", (3.7, -0.4, -10.4), (1, 3, 1), mat=tooth)


def stag():
    """A stag beetle's jaws: long, dark and branched like antlers, sweeping out and round with tines that stand up from them."""
    look = lambda i, n: lambda c: ramp(BONE, 0.8 + c.tone * 0.4) if i == n - 1 else (max(0, c.tone + 0.2 - (0.8 if c.n[1] > 0.5 or c.fy == 0 else 0)), D)
    s = Face("stag", faces.chitin(0.1, B)); s.box("socket", (-4.5, 0, -2), (9, 5, 4)); s.box("socket", (-3.5, 0.6, -4), (7, 3, 4), mat=faces.chitin(0, D), rot=(-8, 0, 0), pivot=(0, 3, -2)); s.box("socket", (-2, -0.8, -3.4), (4, 2, 3), "belly")
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-2.5, -1.8, -2.4), (5, 2, 4), mat=faces.gummy())
    bite, idle, eat = faces.nippers(s, (3.4, 1.6, -2.4), ((4, 4, 4, -40), (5, 3, 4, 14), (5, 3, 3, 24), (4, 2, 2, 34), (3, 1, 1, 24)), ((3, 1.4),), 22, look)
    for x in (1, -1):
        n = "mand" + "lr"[x > 0]
        for q, z, l in ((1, -9, 3), (2, -13.6, 5), (3, -18, 3)):
            px = x * 3.4; b = s.bone(f"{n}t{q}", f"{n}{q}", pivot=(px, 2.6, z), rot=(-24, 0, x * -16))
            s.box(b, (px - 1, 2.4, z - 1), (2, l - 1, 2), mat=look(0, 9)); s.box(b, (px - 0.5, 1 + l, z - 0.5), (1, 2, 1), mat=look(8, 9))
    eat.update(faces.palps(s, 1.4, -0.8, -3))
    s.done((0.6, {**eat, "head": faces.rows(0.6, (0, 0), (0.22, -4, 0, 5), (0.44, -4, 0, -5))}), bite, (0.8, idle))


def gape():
    """All mouth: a broad flat frog's gape with thick pale lips, a picket of small teeth behind them and a sagging throat. Lower than the
    Hopper's own, so that it leaves the eyes of any head clear."""
    lip = lambda c: ramp(DARK, 3) if c.n[1] < -0.5 or c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else (max(0, c.tone - 0.4), A)
    s = Face("gape", limb("smooth", 71))
    s.box("socket", (-5, 0.4, -4), (10, 4, 7)); s.box("socket", (-6.5, 0.42, -9), (13, 3, 6)); s.box("socket", (-5, 0.44, -11.4), (10, 3, 4)); s.box("socket", (-3.5, 2, -9.4), (7, 2, 9), "mark", rot=(-8, 0, 0), pivot=(0, 3, -9.4))
    s.box("socket", (-7, -0.4, -9.2), (14, 2, 7), mat=lip); s.box("socket", (-5.5, -0.42, -12), (11, 2, 4), mat=lip); pair(s, "socket", (1.6, 3, -11.2), (1, 1, 1), mat=faces.pit)
    s.plane("socket", (-5, -2, -11.6), (10, 2, 0), ["ttuttuuttu", "u..u..u..u"], TEETH)
    for x in (1, -1): s.plane("socket", (x * 6.6, -2, -9), (0, 2, 7), ["tuttutt", "..u..u."], TEETH)
    j = s.jaw(); s.box(j, (-6.5, -3.4, -9.4), (13, 3, 8), mat=faces.gummy(0)); s.box(j, (-5, -3.38, -12.2), (10, 3, 4), mat=faces.gummy(0)); s.box(j, (-4.5, -3, -3), (9, 3, 5), "belly")
    s.box(j, (-5, -5, -8.6), (10, 2, 9), "belly"); s.box(j, (-3.5, -6, -7), (7, 2, 6), "belly"); pair(s, j, (2.6, -1.4, -12.6), (2, 3, 1), mat=tooth)
    s.done(faces.GULP, idle=(1.4, {"jaw": faces.rows(1.4, (0, 0), (0.3, -4), (0.6, 0), (0.9, -4), (1.2, 0))}))


def tube(s):
    """An ant-eater's tube in rings of plate, with a tongue as long again."""
    ring = lambda c: (c.tone + 0.3, D)
    for b, w, h, y, z in (("tube0", 6, 6, 0.1, -4.4), ("tube0", 6, 6, 0.1, -7.6), ("tube1", 5, 5, 0.5, -11)): s.box(b, (-w / 2, y, z), (w, h, 1.5), mat=ring)
    s.box("tongue", (-0.5, 1.42, -17), (1, 1, 3), mat=lambda c: ramp(GUM, c.tone * 0.3))


ALL = [grown(*a) for a in (
    ("mouth_long_bill", faces.moa, "OMNIVORE", 0.5, long_bill),
    ("mouth_duck_bill", faces.grazer, "HERBIVORE", 0.3, duck), ("mouth_horn_beak", faces.brute, "HERBIVORE", 0.3, horned),
    ("mouth_river_jaws", faces.swimmer, "CARNIVORE", 0.45, river), ("mouth_stag_jaws", stag, "CARNIVORE", 0.4, None),
    ("mouth_gape", gape, "CARNIVORE", 0.35, None), ("mouth_tube", faces.glypto, "OMNIVORE", 0.4, tube))]
