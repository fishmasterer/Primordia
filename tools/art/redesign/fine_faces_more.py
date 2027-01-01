"""The starter faces of the eight bodies new in 0.50.0 (see fine_faces.py, whose ways these follow, and fine_bodies_more.py)."""
from fine import *  # noqa: F401,F403
from fine_faces import Face, mouthed, gummy, billed, pit, wet, pair, chain, rows, chitin, nippers, palps, PECK, TEAR, GULP, NIBBLE, HORNY
from fine_mouths import tooth


def stinger():
    """A scorpion: under the front of the shield, two short thick nippers that work against each other like shears."""
    s = Face("stinger", chitin(0.1, D)); s.box("socket", (-5, 0.4, -1.6), (10, 3, 3)); s.box("socket", (-3, -0.8, -2.4), (6, 2, 3), "belly")
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-2.5, -1.8, -2), (5, 2, 3), mat=gummy()); bite, idle, eat = nippers(s, (2, 0.6, -1.6), ((2, 3, 3, -20), (3, 3, 3, 16), (2, 2, 2, 30)), ((1, 1.4),), 18); eat.update(palps(s, 3.6, -0.4, -2, 2))
    s.done((0.6, {**eat, "head": rows(0.6, (0, 0), (0.3, -3))}), bite, (0.8, idle))


def brushtail():
    """A brushtail: a short blunt muzzle with full whisker pads, a wet nose and two long front teeth."""
    s = Face("brushtail", mouthed(limb("fur", 71), corner=-2, climb=0.5, band=1.2)); s.box("socket", (-4, 0, -2.6), (8, 5, 5), "lip"); s.box("socket", (-3, 0.02, -5.4), (6, 4, 4), "lip")
    pair(s, "socket", (0.4, -0.2, -6.2), (3, 3, 3), "belly", rot=(0, 0, 6), pivot=(2, 1, -5)); s.box("socket", (-1.5, 1.6, -6), (3, 3, 8), rot=(-12, 0, 0), pivot=(0, 3, -6)); s.box("socket", (-1, 2.4, -6.9), (2, 2, 2), mat=wet)
    pair(s, "socket", (0.1, -2, -6), (1, 2, 1), mat=tooth)
    j = s.jaw(); s.box(j, (-2.5, -1.4, -4.6), (5, 1, 7), mat=gummy(0.1)); s.box(j, (-2, -2.4, -4), (4, 1, 5), "belly")
    s.done(NIBBLE)


def coiltail():
    """A coiltail: a short deep snout like the bow of a boat, a hard straight lip, and a pale bag of a throat."""
    s = Face("coiltail", mouthed(limb("scales", 72), corner=-1, climb=0.3, band=1.0)); s.box("socket", (-3, 0, -3), (6, 5, 6), "lip"); s.box("socket", (-2.5, 0.02, -6), (5, 4, 4), "lip"); s.box("socket", (-1.5, 0.04, -7.6), (3, 3, 2), "lip")
    s.box("socket", (-1.5, 3, -7), (3, 2, 8), rot=(-16, 0, 0), pivot=(0, 4, -7)); pair(s, "socket", (1.6, 2.4, -6.6), (1, 1, 1), mat=pit)
    j = s.jaw(); s.box(j, (-2.5, -2, -6.6), (5, 2, 9), mat=gummy(0.2)); s.box(j, (-2, -4.4, -4), (4, 3, 6), "belly", rot=(-8, 0, 0), pivot=(0, -2, 0))
    s.done(GULP)


def mantis():
    """A mantis: a small shield at the point of the chin, and under it short toothed jaws and busy feelers."""
    s = Face("mantis", chitin()); s.box("socket", (-2, 0, -1.6), (4, 3, 3)); s.box("socket", (-1.5, -0.6, -2.4), (3, 2, 2), mat=chitin(0, D))
    j = s.jaw(at=(0, 0, 1)); s.box(j, (-1.5, -1.6, -1.8), (3, 2, 3), mat=gummy()); bite, idle, eat = nippers(s, (1.6, 0.2, -1.4), ((2, 2, 2, -26), (3, 2, 2, 20), (2, 1, 1, 32)), ((1, 1), (1, 2.4)), 22); eat.update(palps(s, 1, -0.8, -2, 3))
    s.done((0.6, {**eat, "head": rows(0.6, (0, 0), (0.2, -4, 0, 6), (0.4, -4, 0, -6))}), bite, (0.8, idle))


def frillneck():
    """A frillneck: a long narrow wedge of a snout, a lip line that runs back past the eye, and a row of small even teeth."""
    s = Face("frillneck", mouthed(limb("scales", 74), corner=1, climb=0.4)); s.box("socket", (-4, 0, -4), (8, 5, 7), "lip"); s.box("socket", (-3, 0.02, -9), (6, 4, 6), "lip"); s.box("socket", (-2, 0.04, -12), (4, 3, 4), "lip")
    s.box("socket", (-1.5, 2.6, -11.6), (3, 2, 12), rot=(-10, 0, 0), pivot=(0, 4, -11.6)); pair(s, "socket", (1.4, 2.4, -11.4), (1, 1, 2), mat=pit)
    for x in (1, -1): s.plane("socket", (x * 3.25, -1.2, -11), (0, 2, 9), ["t.t.t.t.t", "..u...u.."], TEETH)
    j = s.jaw(); s.box(j, (-3, -2.4, -9), (6, 2, 12), mat=gummy()); s.box(j, (-2, -2.38, -12), (4, 2, 4), mat=gummy()); s.box(j, (-2, -3.4, -7), (4, 2, 8), "belly")
    s.done(TEAR)


def crane():
    """A crane: a bill like a dagger, straight, longer than the head and sharp at the tip."""
    s = Face("crane", limb("smooth", 75)); s.box("socket", (-2.5, 0, -2), (5, 4, 3)); s.box("socket", (-2, 0.6, -3), (4, 3, 2), "belly")
    b, z = chain(s, "bill", (0, 3.6, -2.4), ((2, 3, 3, -3), (2, 3, 3, -2), (2, 2, 2, -2), (1, 1, 2, -2)), lambda i, n: billed(i * 0.35)); pair(s, "bill0", (1.1, 2, -5.6), (1, 1, 3), mat=pit)
    j = s.jaw(at=(0, 0.6, 1)); low = lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 0.9, D)
    s.box(j, (-1.5, -0.8, -4), (3, 1, 5), mat=low); s.box(j, (-1, -0.78, -7), (2, 1, 3), mat=low); s.box(j, (-2, -1.6, -2.4), (4, 2, 3), "belly")
    s.done(PECK, idle=(0.6, {"jaw": rows(0.6, (0, 0), (0.08, -10), (0.14, 0), (0.24, -10), (0.3, 0))}))


def owl():
    """An owl: a small hooked beak all but lost in the feathers between the discs of its face."""
    s = Face("owl", limb("fur", 76)); s.box("socket", (-2.5, 0.4, -1.6), (5, 4, 3), "belly")
    b, z = chain(s, "bill", (0, 4.6, -1.4), ((2, 3, 3, -30), (2, 3, 3, -34), (2, 2, 2, -30)), lambda i, n: billed(0.3 + i * 0.5)); s.box("bill2", (-0.5, 1.2, z - 0.6), (1, 2, 1), mat=lambda c: ramp(HORNY, 3.4))
    for q in (1, -1): s.plane("socket", (q * 2.2 - 2, -0.6, -1.7), (4, 5, 0), ["bmbm", "bmbe", "mbe.", "be..", "e..."] if q < 0 else ["mbmb", "ebmb", ".ebm", "..eb", "...e"], FR)
    j = s.jaw(rot=(-3, 0, 0)); low = lambda c: ramp(GUM, 1) if c.n[1] > 0.5 else (c.tone + 0.9, D); s.box(j, (-1.5, -1.6, -3), (3, 2, 4), mat=low); s.box(j, (-2, -2.4, -1.6), (4, 1, 3), "belly")
    s.done(GULP, idle=(0.6, {"jaw": rows(0.6, (0, 0), (0.08, -12), (0.14, 0))}))


def gillhead():
    """A gillhead's smile: the whole front of a head as wide as a spade, the corners turned up, and nothing else on the face."""
    s = Face("gillhead", mouthed(limb("smooth", 77), corner=-5, climb=0.5, band=1.2))
    s.box("socket", (-7.5, 0, -2), (15, 4, 5), "lip"); s.box("socket", (-6.5, 0.02, -3.6), (13, 3, 3), "lip"); s.box("socket", (-5, 0.04, -5), (10, 3, 3), "lip")
    s.box("socket", (-5, 1.4, -4.4), (10, 3, 6), rot=(-8, 0, 0), pivot=(0, 3, -4.4)); pair(s, "socket", (2.4, 2.4, -5.1), (1, 1, 1), mat=pit)
    j = s.jaw(); s.box(j, (-6.5, -1.8, -3.4), (13, 2, 6), mat=gummy(0.2)); s.box(j, (-5, -1.78, -4.8), (10, 2, 3), mat=gummy(0.2)); s.box(j, (-4.5, -2.8, -3), (9, 2, 5), "belly")
    s.done(GULP, idle=(1.6, {"jaw": rows(1.6, (0, 0), (0.4, -5), (0.8, 0))}))


ALL = [stinger, brushtail, coiltail, mantis, frillneck, crane, owl, gillhead]
for _f in ALL: _f.__name__ = "mouth_basic_home_" + _f.__name__
