"""The hull shapes of two makers, each drawn by hand to the outline, size and joining sides of the part it answers to. What goes
on a flank is drawn for the right one: it joins to its left, and flipping it makes the other side's."""
from drives import disc, slant
from kit import SKINS
from metres import Draw

PLAIN = [(0, 1, 0, 0)]
EIGHT = [(0, 0.16, 1.5, 1.5), (0.16, 0.34, 0.6, 0.6), (0.34, 0.66, 0, 0), (0.66, 0.84, 0.6, 0.6), (0.84, 1, 1.5, 1.5)]  # eight-sided
AFTER, BEFORE, UNDER, OVER, FLANK = ['back'], ['front'], ['up'], ['down'], ['left']


def iron(size=(1, 1, 1), join=OVER): return Draw(SKINS['Iron'], size, join)


def dome(size=(1, 1, 1), join=OVER): return Draw(SKINS['Dome'], size, join)


# ---- Iron ---------------------------------------------------------------------------------------------------------------

def belly():  # a flat-topped plate under the bow that narrows and rises forward
    d = iron(join=AFTER + UNDER)
    d.loft([(0, -4, 4, 0.05, 3.5), (2.4, -4, 4, 0.1, 3.5), (7.3, -2.5, 2.5, 1.9, 3.5)], [(0, 0.2, 1.4, 1.4), (0.2, 0.45, 0.5, 0.5), (0.45, 1, 0, 0)], 'hull')
    d.b(-2.3, 2.1, 7.3, 2.3, 3.4, 7.55, 'engine')
    for x in (-1.5, 0, 1.5): d.b(x - 0.45, 2.3, 7.5, x + 0.45, 3.2, 7.65, 'hull')
    for z in (1, 2.4): d.m(3.95, 1.7, z, 4.04, 3.3, z + 0.1, 'engine')
    d.m(3.9, 2.4, 0.2, 4.03, 2.55, 2.2, 'trim')
    for k in range(4): d.m(3.55 - 0.36 * k, 2.55, 2.9 + 1.1 * k, 3.72 - 0.36 * k, 2.65, 3.7 + 1.1 * k, 'trim')
    return d


def bracer(d, clawed):  # a spool lying across the ship, a claw at either end
    d.b(-3.2, 1, 3.3, 3.2, 2, 4.7, 'hull').b(-3.2, 0.7, 3.6, 3.2, 2.3, 4.4, 'hull').b(-1.1, 0.95, 3.2, 1.1, 2.05, 4.8, 'trim')
    d.m(3.2, 0.6, 3, 3.6, 2.4, 5, 'engine').m(3.6, 0.9, 3.3, 3.98, 2.1, 4.7, 'hull')
    for y in (0.35, 2.4):
        for z in (2, 5.6): d.m(3.5, y - 0.1, z, 3.98, y + 0.35, z + 0.5, 'engine').m(3.4, min(y, 1.5) + 0.1, z + (0.4 if z < 4 else -0.7), 3.8, max(y, 1.3), z + (1.2 if z < 4 else 0.1), 'engine')
        d.m(3.5, y - 0.15, 3.75, 3.98, y + 0.45, 4.25, 'engine')
    for x in (-2.4, 0.9): d.b(x, 1.95, 3.7, x + 1.4, 2.4, 4.3, 'engine')
    return d


def iron_retro():  # an eight-sided block with four square mouths in its face
    d = iron(join=OVER + AFTER)
    d.loft([(0, -4, 4, 0, 3.5), (2.8, -4, 4, 0, 3.5), (5, -2.6, 2.6, 0.4, 3.1)], EIGHT, 'hull')
    d.b(-1.75, 0.25, 4.4, 1.75, 3.25, 5.1, 'hull')
    for x in (-0.82, 0.82):
        for y in (1, 2.5): d.b(x - 0.65, y - 0.6, 5.1, x + 0.65, y + 0.6, 5.16, 'engine').ring(x, y, 0.72, 0.66, 5.1, 5.35, 0.1, 'hull', cut=0.1)
    for x in (-1.6, 0, 1.6): d.b(x - 0.05, 3.48, 0.3, x + 0.05, 3.55, 3, 'engine')
    return d.m(3.98, 1.3, 0.4, 4.05, 2.2, 2.4, 'engine').b(-0.9, 3.48, 1.4, 0.3, 3.56, 1.8, 'trim')


BUMP = [(0, 0.12, 0, 0.9), (0.12, 0.5, 0, 0.25), (0.5, 0.68, 0, 0.6), (0.68, 0.85, 0, 1.4), (0.85, 1, 0, 2.3)]


def bumper(long_=1, tapers=True):  # a thick lip along a flank, sloped above
    d = iron((1, 1, long_), FLANK + AFTER + ([] if tapers else BEFORE)); end = 8 * long_
    d.loft([(0, -4, 0.2, 0.3, 3.2), (1.2 if tapers else end, -4, 0.2, 0.3, 3.2)] + ([(8, -4, -3.2, 0.3, 3.2)] if tapers else []), BUMP if not tapers else [(a, b, 0, r * 0.7) for a, b, _, r in BUMP], 'hull')
    if tapers: return d.b(-3.4, 1, 0.5, 0, 1.12, 0.62, 'engine')
    for z in (3.9, 7.95, 12): d.b(-0.2, 0.7, z, -0.02, 1.7, z + 0.1, 'engine').b(-3.9, 3.15, z, -2.1, 3.24, z + 0.1, 'engine')
    return d.b(-0.1, 1, 0.3, -0.0, 1.2, end - 0.3, 'trim')


def iron_cowl():  # full height behind, down to a low blunt lip, a raised wedge along its middle
    d = iron(join=['back', 'left', 'right', 'down'])
    d.loft([(0, -4, 4, 0, 3.5), (1, -4, 4, 0, 3.5), (6.2, -3.1, 3.1, 0, 1.9), (8, -2.7, 2.7, 0, 1.4)], [(0, 0.45, 0, 0), (0.45, 0.72, 0.45, 0.45), (0.72, 1, 1.3, 1.3)], 'hull')
    d.loft([(1, -1.6, 1.6, 2.6, 3.6), (5, -1.1, 1.1, 1.5, 2.7)], PLAIN, 'hull').b(-1, 1.6, 5, 1, 2.1, 5.8, 'engine')
    d.b(-0.8, 2.75, 3.6, 0.8, 2.95, 4.2, 'engine').b(-2.4, 0.25, 7.95, 2.4, 1.1, 8.08, 'engine').b(-2.5, 0.5, 8, -1.7, 0.8, 8.12, 'glow').b(1.7, 0.5, 8, 2.5, 0.8, 8.12, 'glow')
    d.b(-0.5, 0.3, 8, 0.5, 0.9, 8.15, 'hull')
    for z in (0.9, 2.2): d.m(3.9 - 0.16 * z, 0.3, z, 4.06 - 0.16 * z, 1.5, z + 0.12, 'engine')
    # a bracket out to the wall for a gun or a ward beside it, where its shoulder slopes away
    d.s.when(['left'], 'joined', iron().b(-4, 0.5, 2.4, -2.4, 2, 5.6, 'engine').s.boxes).when(['right'], 'joined', iron().b(2.4, 0.5, 2.4, 4, 2, 5.6, 'engine').s.boxes)
    return d.b(-1.4, 3.45, 0.2, -0.4, 3.58, 0.9, 'trim')


def iron_slab():  # an eight-sided block with a clamp over either edge
    d = iron(join=['back', 'front', 'left', 'right', 'up', 'down']).loft([(0, -4, 4, 0, 3.5), (8, -4, 4, 0, 3.5)], EIGHT, 'hull')
    for z in (2.7, 4.7): d.m(3.5, 0.5, z, 4.06, 3, z + 0.7, 'hull').m(2.4, 2.75, z, 3.6, 3.3, z + 0.7, 'hull')
    for x in (-1.7, -0.6, 0.6, 1.7): d.b(x - 0.05, 3.45, 0, x + 0.05, 3.55, 8, 'engine')
    for z in (-0.05, 7.95): d.b(-0.75, 0.1, z, -0.65, 3.4, z + 0.1, 'engine').b(0.65, 0.1, z, 0.75, 3.4, z + 0.1, 'engine').b(-0.5, 0.5, z, 0.5, 0.9, z + 0.1, 'trim')
    return d.b(-2.45, 3.3, 3.6, 2.45, 3.58, 4.4, 'trim')


def iron_fins():  # a black grille along a back
    d = iron().b(-1.25, 0, 0.1, 1.25, 1.55, 7.9, 'engine')
    for k in range(13): d.m(1.2, 0.05, 0.15 + 0.6 * k, 1.44, 1.5, 0.45 + 0.6 * k, 'hull')
    for k in range(7): d.b(-1.3, 1.5, 0.2 + 1.18 * k, 1.3, 1.7, 0.45 + 1.18 * k, 'hull')
    for k in range(4): d.b(-0.45, 1.55, 0.7 + 2 * k, 0.45, 1.75, 1.5 + 2 * k, 'trim')
    return d.b(-1.3, 0.1, 7.88, 1.3, 1.6, 8, 'hull').b(-1.3, 0.1, 0, 1.3, 1.6, 0.12, 'hull')


def skid():  # a blade that hangs below and narrows to the bow
    d = iron(join=UNDER).loft([(0, -2, 2, 1.6, 3.5), (1.6, -2, 2, 1.6, 3.5), (5, -1, 1, 1.4, 3.5), (8, -0.85, 0.85, 1.2, 3.4)], PLAIN, 'hull')
    d.loft([(0.6, -0.8, 0.8, 0.9, 1.7), (2, -0.8, 0.8, 0.3, 1.7), (8, -0.8, 0.8, 0.05, 1.7)], PLAIN, 'hull').b(-0.7, 0.2, 7.95, 0.7, 3.2, 8.1, 'engine')
    d.b(-0.6, 3.48, 2.6, 0.6, 3.56, 3.8, 'engine').m(1.96, 2.4, 0.2, 2.04, 2.5, 1.6, 'trim')
    for z in (3, 5.4): d.m(0.78, 0.3, z, 0.86, 1.5, z + 0.1, 'engine')
    return d


def keel():  # a flat block over a narrower blade
    d = iron(join=UNDER).b(-2, 1.65, 0, 2, 3.5, 8, 'hull').b(-1.6, 1.3, 0.8, 1.6, 1.65, 8, 'hull').b(-0.8, 0.05, 1.8, 0.8, 1.3, 7.9, 'hull').b(-0.8, 0.6, 1.2, 0.8, 1.3, 1.8, 'hull')
    for y in (0.5, 0.95): d.b(-0.7, y, 7.9, 0.7, y + 0.1, 7.98, 'engine')
    for z in (2.6, 5.3): d.m(1.96, 1.7, z, 2.04, 3.45, z + 0.1, 'engine').b(-1.95, 3.45, z, 1.95, 3.54, z + 0.1, 'engine')
    return d.b(-1, 3.46, 5.8, 0.4, 3.56, 6.2, 'trim').b(-0.07, 1.7, 7.95, 0.07, 3.45, 8.05, 'engine')


def rail(d, w=1.45):  # the flanges a spine is bolted down with
    d.m(w, 0, 0, w + 0.2, 0.12, 8, 'engine')
    for z in (1.6, 6): d.m(w, 0.05, z, w + 0.2, 0.4, z + 0.3, 'engine')
    return d


def ends(d, w, y, z0=True, z1=True):  # the panel lines on a spine's ends
    for on, z in ((z0, -0.05), (z1, 7.95)):
        if not on: continue
        d.m(w * 0.45, 0.1, z, w * 0.45 + 0.08, y - 0.1, z + 0.1, 'engine')
        for k in range(1, int(y / 0.9) + 1): d.b(-w + 0.05, 0.85 * k, z, w - 0.05, 0.85 * k + 0.08, z + 0.1, 'engine')
    return d


def spine(i):
    d, w = rail(iron(join=['front', 'back', 'down'] + ([] if i else ['up']))), 1.42
    if i == 0:  # a ramp up, a collar, and a dip behind
        d.loft([(0, -w, w, 0, 1.55), (1.6, -w, w, 0, 1.5), (2.6, -w, w, 0, 1.1), (3.6, -w, w, 0, 1.7), (4.5, -w, w, 0, 1.7)], PLAIN, 'hull', 0.2).loft([(4.5, -w + 0.1, w - 0.1, 0, 1.6), (7.7, -w + 0.1, w - 0.1, 0, 0.35)], PLAIN, 'hull', 0.2)
        return ends(d.b(-w, 0, 4.4, w, 1.76, 4.8, 'engine').m(w - 0.15, 0.2, 5, w, 0.6, 7.4, 'trim'), w, 1.5, z1=False)
    if i in (1, 6):  # a plain run, low or tall
        y = 1.7 if i == 1 else 3.45
        d.b(-w, 0, 0, w, y - 0.1, 8, 'hull').b(-w + 0.25, y - 0.1, 0, w - 0.25, y + 0.03, 8, 'hull')
        for z in ((2.6, 5.4) if i == 1 else (1.2, 6)): d.m(w - 0.03, 0.4, z, w + 0.05, y - 0.2, z + 0.1, 'engine')
        for y1 in ([] if i == 1 else [1.1, 2.5]): d.m(w - 0.03, y1, 0.4, w + 0.05, y1 + 0.1, 7.6, 'engine')
        return ends(d.b(-0.5, y, 3, 0.5, y + 0.08, 4.2, 'trim'), w, y)
    if i == 2:  # a low run with a ribbed collar amidships, narrow behind it
        d.b(-w, 0, 5, w, 1.6, 8, 'hull').b(-w + 0.2, 0, 0, w - 0.2, 1, 5, 'hull').b(-0.8, 1, 0, 0.8, 1.5, 3, 'hull').loft([(2.6, -1.9, 1.9, 0, 1.5), (3.4, -1.9, 1.9, 0, 1.8), (5, -1.9, 1.9, 0, 1.8), (5.6, -1.6, 1.6, 0, 1.6)], [(0, 0.7, 0, 0), (0.7, 1, 0.35, 0.35)], 'hull')
        for k in range(4): d.b(-1.45, 1.72, 3.2 + 0.55 * k, 1.45, 1.86, 3.45 + 0.55 * k, 'engine')
        return ends(d.m(1.85, 0.4, 3.4, 1.95, 1.1, 4.6, 'engine'), w, 1.5, z0=False)
    if i == 3:  # climbs from low at the bow to tall at the stern
        d.loft([(0, -w, w, 0, 2.85), (1.6, -w, w, 0, 2.85), (6.4, -w, w, 0, 1.6), (8, -w, w, 0, 1.45)], PLAIN, 'hull', 0.2)
        for z in (1.4, 5.2): d.m(w - 0.03, 0.5, z, w + 0.05, 1.4, z + 0.1, 'engine')
        return ends(d.m(w - 0.03, 0.9, 1, w + 0.05, 1, 6.6, 'engine').b(-0.5, 2.8, 0.4, 0.5, 2.93, 1.3, 'trim'), w, 1.45, z0=False)
    if i == 4:  # tall, with a steep lit step down at the bow and a notch behind
        d.b(-w, 0, 1.6, w, 3.4, 5, 'hull').b(-w, 0, 0, w, 1.7, 1.6, 'hull').loft([(5, -w, w, 0, 3.1), (6.9, -w, w, 0, 1.7), (8, -w, w, 0, 1.6)], PLAIN, 'hull', 0.25).loft([(5.1, -1, 1, 2.5, 3.16), (6.7, -1, 1, 1.3, 1.95)], PLAIN, 'glow', 0.25)
        d.b(-w - 0.05, 2.7, 4.7, w + 0.05, 3.5, 5.1, 'hull').m(w - 0.2, 1.7, 0.2, w, 2.4, 1.6, 'hull')
        return ends(d.b(-0.9, 3.4, 2, 0.9, 3.52, 4, 'engine').m(w - 0.03, 1.9, 1.8, w + 0.05, 2, 4.8, 'engine'), w, 1.6)
    d.b(-w, 0.1, 0, w, 3, 8, 'hull').b(-w, 3, 1, w, 3.3, 7, 'hull').b(-w + 0.05, 0, 2.2, w - 0.05, 3.5, 5.6, 'hull')  # a buckle round it
    d.m(w, 0.1, 3.3, w + 0.17, 3.3, 4.1, 'hull').m(w - 0.02, 0.6, 5.2, w + 0.05, 2.4, 5.3, 'engine').b(-0.6, 3.48, 3, 0.6, 3.55, 4.8, 'trim')
    return ends(d, w, 3)


def iron_tail():  # two cells high: a great rudder with a small fin out on either side of its foot
    d = iron((1, 2, 1), OVER + BEFORE)
    d.loft([(-0.0, -1.4, 1.4, 2.2, 5.2), (2.4, -1.4, 1.4, 1.1, 5.5), (5, -1.4, 1.4, 0.2, 6), (8, -1.4, 1.4, 0, 4.7)], [(0, 0.9, 0, 0), (0.9, 1, 0.3, 0.3)], 'hull')
    d.m(1.4, 0.7, 5.8, 3.2, 1.9, 8, 'hull').m(2.7, 0.4, 6.2, 3.2, 2.6, 8, 'hull').m(1.4, 0.4, 7.6, 2.8, 2.2, 8, 'hull')
    for y, z0, z1 in ((4.2, 0.4, 7.6), (2.9, 0.6, 7.6), (1.7, 2.6, 5.6)): d.m(1.38, y, z0, 1.46, y + 0.1, z1, 'engine')
    return d.m(1.38, 4.6, 1.2, 1.48, 5, 2.2, 'engine').b(-0.8, 5.8, 3.4, 0.8, 6, 4.8, 'trim').b(-1.2, 2.6, -0.06, 1.2, 4.8, 0.05, 'engine')


def wing(outline, long_=1, mount=True, notch=False, gap=0.0):
    """A thick plate on the right flank: outline gives (z, how far out it goes)."""
    d = iron((1, 1, long_), FLANK + (UNDER + OVER if mount else []))
    root = -4
    d.loft([(z, root, root + w, 0.65, 2.15) for z, w in outline], [(0, 0.2, 0, 0.35), (0.2, 0.8, 0, 0), (0.8, 1, 0, 0.35)], 'hull', 0.35)
    for z in ((3.4, 11) if long_ == 2 else (3.4,)): d.b(root, 0.05, z, root + 0.55, 2.5, z + 1.2, 'engine')
    for z, w in outline[:-1]: d.b(root + 0.4, 2.13, z + 0.6, root + max(0.7, w - 0.7), 2.21, z + 0.72, 'engine')
    if mount: d.b(root + 1.1, 2.1, 3.2, root + 1.7, 2.5, 5, 'engine').b(root + 1.15, 2.4, 3.3, root + 1.65, 2.75, 3.8, 'hull').b(root + 1.15, 2.4, 4.4, root + 1.65, 2.75, 4.9, 'hull')
    if notch:
        d.b(root + 1.8, 0.9, 2, root + 3.1, 1.9, 6, 'engine')
        for k in range(9): d.b(root + 1.8, 0.75, 2.1 + 0.43 * k, root + 3.3, 2.05, 2.28 + 0.43 * k, 'trim')
    return d


def edge(d, w, z0, z1):  # pale panels and a lamp on a wing's outer edge
    return d.b(w - 4.03, 0.95, z0, w - 3.93, 1.85, z1, 'trim').b(w - 4.02, 1.15, (z0 + z1) / 2 - 0.25, w - 3.9, 1.65, (z0 + z1) / 2 + 0.25, 'engine').b(w - 4, 1.25, z1 + 0.2, w - 3.9, 1.55, z1 + 0.4, 'glow')


LONG = [(0, 4), (4, 4), (12, 1.6), (16, 0.7)]
SHORT = [(0, 4), (3.5, 4), (8, 1.9)]


# ---- Dome ---------------------------------------------------------------------------------------------------------------

def window():  # a round eye with four bolts about it
    d = dome(join=OVER + FLANK)
    face = dome()  # in a flank it is square: a framed pane with its corners cut
    for z, y in ((1.5, 1.05), (1.33, 1.2), (1.1, 1.33)): face.b(-4, 1.75 - y, 4 - z, -3.55, 1.75 + y, 4 + z, 'hull').b(-3.55, 1.75 - y + 0.12, 4 - z + 0.12, -3.3, 1.75 + y - 0.12, 4 + z - 0.12, 'engine')
    face.b(-3.3, 0.85, 2.95, -3.19, 2.65, 5.05, 'glass').b(-3.25, 1.7, 2.8, -3.14, 1.8, 5.2, 'engine').b(-3.25, 0.7, 3.95, -3.14, 2.8, 4.05, 'engine')
    for r, y0, y1, m in ((1.56, 0, 0.35, 'engine'), (1.45, 0.3, 0.7, 'glass'), (1.15, 0.7, 1, 'glass'), (0.7, 1, 1.25, 'glass')):
        for a, b in ((1, 0.42), (0.74, 0.74), (0.42, 1)): d.b(-r * a, y0, 4 - r * b, r * a, y1, 4 + r * b, m)
    for x in (-2.35, 2.35):
        for z in (3.1, 4.9): d.b(x - 0.25, 0, z - 0.25, x + 0.25, 0.3, z + 0.25, 'engine')
    d.b(-0.06, 0.65, 2.7, 0.06, 1.3, 5.3, 'engine').b(-1.3, 0.65, 3.94, 1.3, 1.28, 4.06, 'engine')
    d.s.when(FLANK, 'joined', face.s.boxes, list(range(len(d.s.boxes))), OVER)
    return d


def six_way():  # an open basket: six long tubes with bright couplings, held by hoops that bulge at the sides
    d = dome(join=['left', 'right', 'up', 'down'])
    for y in (0.35, 2.75): d.m(1.1, y, 0.3, 1.6, y + 0.4, 7.7, 'hull').m(1, y - 0.06, 2.4, 1.7, y + 0.46, 2.9, 'trim').m(1, y - 0.06, 5.1, 1.7, y + 0.46, 5.6, 'trim')
    d.m(3, 1.5, 1, 3.5, 2, 7, 'engine').m(2.94, 1.44, 3.7, 3.56, 2.06, 4.3, 'trim').b(-0.3, 1.45, 0.6, 0.3, 2.05, 7.4, 'engine')
    for z in (0.1, 3, 4.8, 7.7):
        d.b(-2, 0, z, 2, 0.2, z + 0.2, 'engine').b(-2, 3.3, z, 2, 3.5, z + 0.2, 'engine').m(3.75, 1.2, z, 3.98, 2.3, z + 0.2, 'engine')
        slant(d, (2.05, 0.15, z + 0.1), (3.8, 1.2, z + 0.1), 4, 0.11, 'engine'); slant(d, (2.05, 3.35, z + 0.1), (3.8, 2.3, z + 0.1), 4, 0.11, 'engine')
    for y in (0.1, 3.4): slant(d, (1.9, y, 0.3), (-1.9, y, 3), 6, 0.08, 'engine'); slant(d, (1.9, y, 5), (-1.9, y, 7.7), 6, 0.08, 'engine')
    return d


def dome_retro():  # a fat white body with one great mouth and a bronze shoulder
    d = dome(join=OVER + AFTER)
    d.loft([(0, -3.5, 3.5, 0.2, 3.3), (3, -3.5, 3.5, 0.2, 3.4), (5, -2.8, 3.2, 0.3, 3.3), (6, -1.8, 2.4, 0.4, 3.2)], [(0, 0.15, 0.6, 0.6), (0.15, 0.85, 0, 0), (0.85, 1, 0.7, 0.7)], 'hull')
    d.b(1.9, 0.5, 2.6, 3.55, 2.6, 5.4, 'trim').b(2.4, 0.8, 5.4, 3.4, 2.2, 6, 'trim').b(-3.2, 1, 4.6, -1.8, 2.8, 5.8, 'engine')
    disc(d, 1.75, 1.7, 5.6, 7.2, 'hull'); d.ring(0, 1.75, 1.6, 1.6, 7.2, 8, 0.3, 'engine', cut=0.6); disc(d, 1.75, 1.2, 7.2, 7.3, 'engine')
    for k in range(3): d.b(-3.3 + 0.7 * k, 3.3, 0.8, -3 + 0.7 * k, 3.5, 3.6, 'engine')
    return d.b(1.2, 3.3, 0.6, 1.9, 3.62, 3.2, 'hull')


def low_cowl():  # three long swellings that run down to a low lip
    d = dome(join=AFTER + OVER)
    d.loft([(0, -3.3, 3.3, 0, 1.8), (4, -3, 3, 0, 1.5), (7.7, -2.2, 2.2, 0, 0.8)], PLAIN, 'hull')
    for x, w, z1, y in ((-2.2, 1.05, 7.6, 2.8), (2.2, 1.05, 7.6, 2.8), (0, 0.9, 6, 3.2)):
        d.loft([(0, x - w, x + w, 1, y - 0.2), (1.2, x - w, x + w, 1, y), (4.4, x * 0.92 - w * 0.95, x * 0.92 + w * 0.95, 0.7, y * 0.78), (z1, x * 0.78 - w * 0.75, x * 0.78 + w * 0.75, 0.4, 0.95)], [(0, 0.7, 0, 0), (0.7, 1, 0.3, 0.3)], 'hull', 0.35)
    d.b(-0.45, 1.6, 4.9, 0.45, 2.2, 5.7, 'engine').b(-0.7, 0.3, 7.6, 0.7, 0.8, 7.9, 'engine').m(1.05, 1.2, 0.3, 1.18, 2.5, 3.2, 'engine')
    return d.m(3.25, 0.4, 1.4, 3.4, 1.1, 2.4, 'trim').b(-1, 0.4, -0.05, 1, 2.6, 0.05, 'engine')


SHOULDER = [(0, 0.24, 0, 0), (0.24, 0.46, 0, 0.2), (0.46, 0.65, 0, 0.6), (0.65, 0.82, 0, 1.15), (0.82, 0.94, 0, 1.85), (0.94, 1, 0, 2.6)]


def short_side(open_end):  # a quarter of a barrel along a flank, rounded off at the bow
    d = dome(join=FLANK + AFTER + ([] if open_end else BEFORE))
    if open_end: d.loft([(0, -4, -0.45, 0.1, 3.25), (3.6, -4, -0.5, 0.12, 3.25), (5.8, -4, -1.1, 0.3, 2.9), (7.2, -4, -2, 0.6, 2.3), (8, -4, -2.9, 0.9, 1.8)], SHOULDER, 'hull', 0.4)
    else: d.loft([(0, -4, -0.45, 0.1, 3.25), (8, -4, -0.45, 0.1, 3.25)], SHOULDER, 'hull')
    for z in ((0.8, 2.4, 4) if open_end else (0.8, 2.6, 4.4, 6.2)): d.b(-4, 3.2, z, -3.7, 3.45, z + 0.9, 'hull').b(-3.7, 3.2, z + 0.2, -3.2, 3.32, z + 0.6, 'engine')
    for z in ((1.6,) if open_end else (2.6, 5.3)): d.b(-0.6, 0.8, z, -0.4, 1.7, z + 0.08, 'engine')
    return d.b(-0.52, 1.18, 0.3, -0.42, 1.3, 3.4 if open_end else 7.7, 'trim')


def long_top(part):  # two cells long at either end: a tapering back with a flat crest
    rows = [(0, 0.22, 0.1, 0.1), (0.22, 0.45, 0, 0), (0.45, 0.62, 0.3, 0.3), (0.62, 0.82, 0.75, 0.75), (0.82, 1, 1.4, 1.4)]
    if part == 'run': return dome(join=['front', 'back', 'down']).loft([(0, -3.15, 3.15, 0, 3.4), (8, -3.15, 3.15, 0, 3.4)], rows, 'hull').m(0.6, 3.38, 0.2, 0.75, 3.5, 7.8, 'engine').m(2.98, 1.05, 0, 3.2, 1.2, 8, 'trim').m(3.1, 0.7, 1.6, 3.2, 0.9, 2, 'engine').m(3.1, 0.7, 5.6, 3.2, 0.9, 6, 'engine')
    d = dome((1, 1, 2), AFTER + OVER)
    d.loft([(0, -3.15, 3.15, 0, 3.4), (3, -3.05, 3.05, 0, 3.3), (8, -2.5, 2.5, 0, 2.4), (12.5, -1.8, 1.8, 0, 1.4), (14.5, -1, 1, 0, 0.8)], [(a, b, l * 0.8, r * 0.8) for a, b, l, r in rows], 'hull', 0.4)
    d.b(-1, 3.2, 1, 1, 3.5, 3.6, 'engine').b(-0.7, 2.7, 4.6, 0.7, 3.05, 6.6, 'engine').m(1.5, 2.2, 3.4, 2.2, 2.8, 5, 'trim').b(-0.4, 1.7, 9.4, 0.4, 2, 10.8, 'engine')
    return d.m(2.9, 1, 0.4, 3.16, 1.15, 3, 'trim')


def long_side(part):
    rows = [(0, 0.2, 0, 0.8), (0.2, 0.42, 0, 0.2), (0.42, 0.55, 0, 0.45), (0.55, 0.8, 0, 0), (0.8, 1, 0, 0.6)]
    if part == 'run':
        d = dome(join=FLANK + ['front', 'back']).loft([(0, -4, 2.7, 0.2, 3.25), (8, -4, 2.7, 0.2, 3.25)], rows, 'hull')
        for z in (0.4, 6.4): d.b(-4, 3.2, z, -2.6, 3.45, z + 1.2, 'hull').b(-3.7, 3.42, z + 0.3, -2.9, 3.52, z + 0.9, 'engine')
        return d.b(2.2, 1.53, 0, 2.5, 1.78, 8, 'trim').b(-2.2, 3.22, 3.4, 1.4, 3.3, 3.5, 'engine')
    d = dome((1, 1, 2), FLANK + AFTER)
    d.loft([(0, -4, 2.7, 0.2, 3.25), (3, -4, 2.6, 0.2, 3.25), (8, -4, 0.9, 0.3, 3.2), (12.4, -4, -1.4, 0.5, 2.8), (14.6, -4, -2.9, 0.8, 2.3)], rows, 'hull', 0.45)
    d.loft([(12.2, -4, -1.25, 0.6, 2.75), (14.8, -4, -2.7, 0.8, 2.35)], [(0.2, 0.8, 0, 0)], 'trim', 0.45)
    for z in (1, 5.4): d.b(-4, 3.2, z, -2.8, 3.45, z + 1.2, 'hull')
    return d.b(0.6, 1.7, 5.6, 1.9, 2.4, 6.4, 'engine').b(-1.6, 3.2, 2, 1, 3.3, 2.1, 'engine')


def struts():  # two feet and a thick strut at the bow, and seven arms that reach back to hold an engine
    d = dome(join=['front', 'back', 'left', 'right'])
    d.b(-0.8, 0.1, 6.6, 0.8, 0.4, 7.7, 'hull').b(-0.55, 0.4, 6.8, 0.55, 1.1, 7.6, 'hull').m(0.8, 0.1, 5, 2.2, 0.35, 7.3, 'hull').m(1, 0.35, 5, 1.9, 0.75, 6.4, 'hull').m(1.1, 0.75, 5, 1.8, 1, 5.6, 'hull')
    slant(d, (0, 0.9, 7), (0, 2.7, 2.2), 6, 0.36, 'engine', both=False); slant(d, (0, 2.7, 2.2), (0, 3.1, 0.5), 3, 0.24, 'hull', both=False)
    d.b(-0.5, 1.2, 5.3, 0.5, 2.1, 5.7, 'trim').b(-0.52, 1.8, 3.5, 0.52, 2.7, 3.9, 'hull').b(-0.32, 2.8, 0.2, 0.32, 3.45, 0.55, 'engine')
    for a, b in (((0.5, 2.1, 3.7), (2.2, 2.7, 0.5)), ((1.3, 0.8, 5.1), (1.25, 1.7, 0.5)), ((1.7, 0.5, 5.1), (2.2, 0.7, 0.5))):
        slant(d, a, b, 6, 0.13, 'hull'); d.m(b[0] - 0.22, b[1] - 0.2, 0.2, b[0] + 0.22, b[1] + 0.22, 0.55, 'engine').m(b[0] - 0.18, b[1] - 0.17, 0.9, b[0] + 0.18, b[1] + 0.17, 1.2, 'trim')
    return d


def top_fins():  # two flat wings of panels, hinged along a bright middle
    d = dome().b(-0.35, 0, 0, 0.35, 0.4, 8, 'hull')
    for k in range(4): d.m(0.4, 0.15, 0.1 + 2 * k, 2.06, 0.32, 1.9 + 2 * k, 'engine').m(0.5, 0.05, 0.3 + 2 * k, 1.5, 0.15, 0.6 + 2 * k, 'hull').m(0.35, 0.3, 0.7 + 2 * k, 0.7, 0.62, 1.2 + 2 * k, 'trim')
    return d.m(0.36, 0.28, 0, 0.46, 0.45, 8, 'trim')


def fins(wide, side):  # blades that curve down over an edge, a guard on the end
    d = dome(join=FLANK if side else OVER)
    x0, x1 = (-4, 0.35) if side else (-4, 4)
    n = 7 if side else 13; long_, top = (6.6, 2.7) if side else (7.5, 2.88)
    z = (8 - long_) / 2
    d.loft([(z, x0, x1, 0.5, top - 0.25), (z + long_ * 0.55, x0, x1, 0.6, top - 0.25), (z + long_, x0, x1, 0.2, 1)], PLAIN, 'engine', 0.4)
    for k in range(n):
        x = x0 + 0.1 + (x1 - x0 - 0.45) * k / (n - 1)
        d.loft([(z, x, x + 0.2, 0.4, top), (z + long_ * 0.5, x, x + 0.2, 0.4, top), (z + long_ * 0.8, x, x + 0.2, 0.2, top * 0.68), (z + long_, x, x + 0.2, 0, top * 0.36)], PLAIN, 'hull' if side and k % 2 == 0 else 'engine', 0.45)
    d.b(x0, top - 0.12, z + long_ * 0.5, x1, top + 0.04, z + long_ * 0.5 + 0.2, 'trim')
    e = x1 - 0.1
    d.b(e, 0.2, z + 1, e + 0.25, 0.45, z + long_ * 0.62, 'hull').b(e, 1.3, z + 1, e + 0.25, 1.55, z + long_ * 0.62, 'hull').b(e, 0.2, z + 0.8, e + 0.25, 1.55, z + 1.1, 'hull').b(e, 0.2, z + long_ * 0.6, e + 0.25, 1.55, z + long_ * 0.66, 'hull')
    return d


def jets():  # a rounded pad on a flank with a row of small mouths
    d = dome(join=FLANK)
    d.b(-4, 0.55, 2.8, -3.6, 2.95, 5.2, 'hull').b(-3.6, 0.7, 2.95, -3.3, 2.8, 5.05, 'engine').b(-3.35, 1, 4.1, -3.05, 2.5, 4.95, 'hull').b(-3.2, 1.25, 4.3, -2.98, 2.25, 4.75, 'trim')
    for z in (3, 3.45, 3.85): d.b(-3.35, 0.75, z, -3.1, 2.75, z + 0.12, 'hull')
    for y in (1.1, 1.7, 2.3): d.b(-3.32, y - 0.13, 3.2, -3.22, y + 0.13, 3.42, 'glow')
    return d


def dome_wing():  # an open frame against the flank, a spar out from it, and three blades forked backward
    d = dome((1, 1, 1), FLANK + UNDER)
    for y in (0.35, 2.95): d.b(-4, y, 3.6, -3.82, y + 0.2, 6.2, 'engine')
    for z in (3.4, 5.6): d.b(-4, 0.5, z, -3.82, 3, z + 0.18, 'engine')
    d.b(-4, 1, 6.9, -3.82, 2.5, 7.1, 'engine').b(-4, 2.4, 6.2, -3.82, 2.75, 7, 'engine').b(-4, 0.75, 6.2, -3.82, 1.1, 7, 'engine').b(-4, 1.65, 3.5, -3.82, 1.85, 7, 'engine')
    d.b(-3.9, 1.35, 3.6, 2.46, 2.15, 4.7, 'hull').b(-3.9, 1.5, 4.7, 2.3, 2, 5, 'hull').loft([(1.9, -1.8, 1.9, 1.5, 2), (3.6, -3.8, 1.9, 1.5, 2)], PLAIN, 'hull', 0.35).loft([(5, -3.8, 0.6, 1.6, 1.9), (6.2, -3.8, -2.6, 1.6, 1.9)], PLAIN, 'hull', 0.6)
    d.b(-0.45, 1.05, 3.4, 0.3, 2.45, 4.9, 'hull').b(-2.8, 2, 2.3, -0.6, 2.1, 3.3, 'trim').b(0.5, 2, 2.3, 1.8, 2.1, 3.3, 'trim')
    for x in (-2.4, -0.25, 1.95):
        for k in range(6):
            up, z = 0.3 + 0.17 * k, 3.6 - 0.52 * k
            d.b(x, 1.75 + up * 0.55 - 0.1, z - 0.55, x + 0.34, 1.75 + up + 0.32, z, 'hull').b(x, 1.75 - up - 0.32, z - 0.55, x + 0.34, 1.75 - up * 0.55 + 0.1, z, 'hull')
    return d.b(2.4, 1.5, 3.8, 2.5, 2, 4.4, 'trim')


SHAPES = {
    'Iron belly': belly, 'Iron belly end': lambda: belly().back_to_front(), 'Iron brace': lambda: bracer(iron(join=['left', 'right', 'up', 'down']), True), 'Iron retro': iron_retro,
    'Iron bumper': bumper, 'Iron bumper run': lambda: bumper(2, False), 'Iron bumper end': lambda: bumper().back_to_front(), 'Iron cowl': iron_cowl, 'Iron slab': iron_slab,
    'Iron fins': iron_fins, 'Iron skid': skid, 'Iron keel': keel, **{f'Iron spine {i + 1}': (lambda i=i: spine(i)) for i in range(7)}, 'Iron tail': iron_tail,
    'Iron wing 1': lambda: wing(LONG, 2), 'Iron wing 1 end': lambda: wing(LONG, 2, False).back_to_front(), 'Iron wing 2': lambda: edge(wing([(0, 4), (8, 4)], mount=False), 4, 2, 5.6),
    'Iron wing 3': lambda: wing([(0, 4), (2, 4), (2.01, 2), (6, 2), (6.01, 4), (8, 4)], mount=False, notch=True), 'Iron wing 4': lambda: edge(wing(SHORT), 4, 0.4, 3),
    'Iron wing 4 end': lambda: edge(wing(SHORT, mount=False), 4, 0.4, 3).back_to_front(),
    'Iron wing 5': lambda: edge(wing([(0, 1.7), (2.6, 1.7), (2.61, 2.6), (3.8, 2.6), (3.81, 3), (8, 3)]), 3, 4.2, 7.2),
    'Iron wing 5 end': lambda: edge(wing([(0, 1.7), (2.6, 1.7), (2.61, 2.6), (3.8, 2.6), (3.81, 3), (8, 3)], mount=False), 3, 4.2, 7.2).back_to_front(),
    'Dome window': window, 'Dome brace': six_way, 'Dome retro': dome_retro, 'Dome low cowl': low_cowl, 'Dome low side cowl': lambda: short_side(True), 'Dome low side run': lambda: short_side(False),
    'Dome low side end': lambda: short_side(True).back_to_front(), 'Dome high cowl': lambda: long_top('fore'), 'Dome high run': lambda: long_top('run'), 'Dome high end': lambda: long_top('fore').back_to_front(),
    'Dome high side cowl': lambda: long_side('fore'), 'Dome high side run': lambda: long_side('run'), 'Dome high side end': lambda: long_side('fore').back_to_front(),
    'Dome struts': struts, 'Dome side fins': lambda: fins(4.36, True), 'Dome top fins': top_fins, 'Dome fins': lambda: fins(8, False), 'Dome jets': jets, 'Dome wing': dome_wing,
}
