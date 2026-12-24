"""The hull shapes of three more makers, drawn as iron_and_dome.py draws its two. A piece for a flank is drawn for the right one."""
import copy

from drives import disc, slant
from iron_and_dome import AFTER, FLANK, OVER, PLAIN
from kit import SKINS
from metres import Draw

SOFT = [(0, 0.1, 0.7, 0.7), (0.1, 0.24, 0.25, 0.25), (0.24, 0.74, 0, 0), (0.74, 0.88, 0.6, 0.6), (0.88, 1, 1.7, 1.7)]  # flat foot, bowed roof
OVAL = [(0, 0.08, 1.3, 1.3), (0.08, 0.22, 0.6, 0.6), (0.22, 0.4, 0.15, 0.15), (0.4, 0.6, 0, 0), (0.6, 0.78, 0.15, 0.15), (0.78, 0.92, 0.6, 0.6), (0.92, 1, 1.3, 1.3)]
ROOF = [(0, 0.42, 0, 0), (0.42, 0.64, 0, 0.2), (0.64, 0.82, 0, 0.7), (0.82, 0.93, 0, 1.4), (0.93, 1, 0, 2.3)]  # rounded over the outer edge
ALL_ROUND = ['back', 'front', 'left', 'right', 'up', 'down']


def parlour(size=(1, 1, 1), join=OVER): return Draw(SKINS['Parlour'], size, join)


def lantern(size=(1, 1, 1), join=OVER): return Draw(SKINS['Lantern'], size, join)


def works(size=(1, 1, 1), join=OVER): return Draw(SKINS['Works'], size, join)


# ---- Parlour ------------------------------------------------------------------------------------------------------------

def clamps(d, z, back=True):  # brass catches at the corners of an end
    for y in (0.35, 2.7): d.m(3, y, z, 3.6, y + 0.4, z + 0.3, 'trim')
    return d.m(3.55, 1.3, z, 3.95, 2.1, z + 0.35, 'engine')


def panel(d, x0, z0, x1, z1, y):  # a dark inset with a brass edge
    return d.b(x0, y - 0.1, z0, x1, y + 0.03, z1, 'engine').b(x0, y - 0.08, z0 - 0.12, x1, y + 0.07, z0, 'trim')


def cap_fore():
    d = parlour(join=AFTER + OVER).loft([(0, -4, 4, 0, 3.5), (3, -4, 4, 0.05, 3.45), (5.4, -3.7, 3.7, 0.25, 3.2), (6.9, -3.3, 3.3, 0.5, 2.85)], SOFT, 'hull')
    panel(d, -1.3, 2.4, 1.3, 4, 3.48).b(-2.6, 0.9, 6.85, 2.6, 2.3, 7, 'engine')
    return clamps(d, 0).m(3.93, 1.05, 0.5, 4.04, 1.2, 3, 'trim').b(-1.1, 1.4, 7, 1.1, 1.8, 7.08, 'glow')


def edge_cap():  # a block with its outer edge rounded, and clasps down it
    d = parlour(join=FLANK).loft([(0, -4, 3.6, 0, 3.4), (3, -4, 4, 0, 3.5), (5.2, -4, 4, 0, 3.5), (8, -4, 3.6, 0, 3.4)], [(0, 0.12, 0, 1.2), (0.12, 0.28, 0, 0.45), (0.28, 0.72, 0, 0), (0.72, 0.88, 0, 0.45), (0.88, 1, 0, 1.2)], 'hull')
    for z in (0.9, 3.7, 6.5): d.b(3.4, 0.8, z, 4.05, 2.7, z + 0.6, 'trim')
    return d.b(-1.6, 3.42, 1.4, 1.6, 3.54, 1.5, 'engine').b(-1.6, 3.42, 6.4, 1.6, 3.54, 6.5, 'engine').b(3.85, 1.6, 1.8, 4.03, 1.75, 6.2, 'engine')


def corner_cap():  # two cells long: it closes a corner, narrowing and thinning to a rounded end
    d = parlour((1, 1, 2), AFTER + FLANK)
    d.loft([(0, -4, 4, 0, 3.5), (5, -4, 3.8, 0.35, 3.5), (10, -4, 2.8, 1, 3.45), (13.6, -4, 1.4, 1.5, 3.3), (15, -4, 0.2, 1.8, 3.1)], [(0, 0.15, 0, 1.4), (0.15, 0.32, 0, 0.6), (0.32, 0.86, 0, 0), (0.86, 1, 0, 0.5)], 'hull')
    return panel(d, -2, 4.4, 1.2, 6.4, 3.5).b(3.9, 1.5, 1.2, 4.05, 2.4, 3.2, 'engine').b(-3.4, 3.42, 9, 1.4, 3.55, 9.12, 'trim').b(3.88, 2.8, 0.2, 4.03, 2.95, 4.6, 'trim').back_to_front()


def cowl(style, long_=1):  # full height within, stepping down to a round shoulder at the edge
    d = parlour((1, 1, long_), FLANK + OVER + ([] if long_ == 1 else ['back', 'front'])); end = 8 * long_
    d.b(-4, 0, 0, 3.95, 1.9, end, 'hull').b(-4, 1.9, 0, 3.7, 2.3, end, 'hull').b(-4, 2.3, 0, 3.2, 2.6, end, 'hull').b(-3.8, 2.6, 0, 1.4, 3.1, end, 'hull').b(-3.6, 3.1, 0, 0.3, 3.5, end, 'hull')
    if long_ == 3:  # a waist amidships, with a dark duct through each shoulder
        d.loft([(9, 0, 2.4, 2.5, 3.1), (12, 0, 3.6, 2.5, 3.5), (15, 0, 2.4, 2.5, 3.1)], [(0, 0.7, 0, 0), (0.7, 1, 0, 0.5)], 'hull')
        for z in (2.4, 17.2): d.b(0.9, 2.6, z, 2.6, 3.2, z + 4.4, 'hull').b(1.2, 3.15, z + 0.6, 2.2, 3.26, z + 3.8, 'engine')
    elif style == 0:
        for z in (0.2, 6.6): d.b(1.4, 2.6, z, 2.7, 2.95, z + 1.2, 'hull')
    else: d.b(1.4, 2.6, 1.4, 2.4, 3.5, 6.6, 'hull').b(0.3, 3.1, 0.8, 1.6, 3.5, 7.2, 'hull').b(1.7, 3.44, 2.4, 2.3, 3.55, 5.6, 'engine')
    for k in range(long_): d.b(3.9, 0.9, 0.5 + 8 * k, 4.04, 1.05, 7.5 + 8 * k, 'trim').b(3.9, 1.3, 3.4 + 8 * k, 4.03, 1.7, 4.6 + 8 * k, 'glow').b(-3, 3.44, 3.95 + 8 * k, 0, 3.56, 4.05 + 8 * k, 'engine')
    return d


def engine_brace_a():  # two wedges a cell apart, tied by a flat braced frame
    d = parlour(join=['left', 'right', 'up', 'down'])
    for k, (x, y0, y1) in enumerate(((3.6, 0.1, 2.5), (3, 0.3, 2.3), (2.4, 0.45, 2.15))): d.m(x, y0, 1, x + (0.4 if k == 0 else 0.6), y1, 7, 'hull')
    d.m(2.05, 0.7, 2, 2.4, 1.9, 6.4, 'engine').b(-2.1, 1.1, 2.2, 2.1, 1.5, 2.6, 'trim').b(-2.1, 1.1, 5.8, 2.1, 1.5, 6.2, 'trim').b(-0.35, 0.95, 2.1, 0.35, 1.65, 6.3, 'engine')
    slant(d, (2.1, 1.3, 2.5), (0, 1.3, 5.8), 6, 0.14); slant(d, (0, 1.3, 2.5), (2.1, 1.3, 5.8), 6, 0.14)
    for z in (2.6, 4.8): d.m(2.6, 2.1, z, 3.8, 2.4, z + 0.8, 'engine')
    return d.m(3.9, 1.1, 0.5, 4, 1.5, 7.5, 'trim')


def engine_brace_b():  # a post between two broad plates, crossed on either side
    d = parlour(join=['left', 'right', 'up', 'down']).b(-1.5, 0, 2.2, 1.5, 0.3, 5.9, 'hull').b(-1.5, 3.2, 2.2, 1.5, 3.5, 5.9, 'hull').b(-1.1, 0.3, 2.3, 1.1, 0.6, 5.8, 'hull').b(-1.1, 2.9, 2.3, 1.1, 3.2, 5.8, 'hull').b(-0.75, 0.6, 2.4, 0.75, 2.9, 5.7, 'hull')
    slant(d, (0.8, 0.6, 2.8), (0.8, 2.9, 5.3), 6, 0.1, 'trim'); slant(d, (0.8, 2.9, 2.8), (0.8, 0.6, 5.3), 6, 0.1, 'trim')
    for y in (0.8, 1.55, 2.3): d.b(-0.5, y, 5.65, 0.5, y + 0.4, 5.85, 'engine')
    return d.b(-0.25, 0.2, 5.9, 0.25, 0.5, 6.2, 'engine').b(-0.25, 3, 5.9, 0.25, 3.3, 6.2, 'engine')


def engine_mount():  # two cells long: a block that narrows aft to a cradle of tubes
    d = parlour((1, 1, 2), ALL_ROUND)
    d.loft([(5.2, -2.6, 2.6, 1.3, 3.4), (10, -3.6, 3.6, 0.4, 3.5), (12, -4, 4, 0, 3.5), (16, -4, 4, 0, 3.5)], SOFT, 'hull')
    d.m(1.95, 2.6, 0.3, 2.55, 3.2, 5.4, 'hull').m(1.85, 2.5, 0, 2.65, 3.3, 0.5, 'engine').m(1.85, 2.5, 3.2, 2.65, 3.3, 3.6, 'trim')
    d.b(-0.3, 0.45, 0.3, 0.3, 1.05, 7.6, 'hull').b(-0.4, 0.35, 0, 0.4, 1.15, 0.5, 'engine')
    for z in (0.2, 3.3): slant(d, (0.2, 0.9, z), (2.1, 2.8, z), 5, 0.12, 'engine'); d.m(2.15, 0.9, z, 2.4, 2.7, z + 0.25, 'engine')
    slant(d, (2.3, 0.8, 0.3), (2.3, 1.5, 6), 4, 0.14, 'engine')
    return d.m(3.93, 0.9, 12.4, 4.04, 2.4, 15.6, 'engine').m(3.96, 1.55, 12.4, 4.07, 1.7, 15.6, 'trim').b(-2, 3.44, 8.6, 2, 3.56, 8.75, 'trim')


def parlour_retro():  # a bowed block with a deep mouth at either side of its face
    d = parlour(join=OVER + AFTER).loft([(0, -4, 4, 0, 3.4), (3.4, -4, 4, 0, 3.4), (7, -3.5, 3.5, 0.15, 3)], SOFT, 'hull')
    d.b(-1.2, 0.4, 7, 1.2, 2.7, 7.3, 'hull').m(1.4, 0.5, 6.9, 3.1, 2.6, 7.06, 'engine').m(1.3, 0.35, 7, 1.5, 2.8, 7.5, 'trim').m(3, 0.6, 7, 3.2, 2.5, 7.5, 'trim').m(1.5, 0.35, 7, 3, 0.55, 7.5, 'hull').m(1.5, 2.6, 7, 3, 2.8, 7.5, 'hull')
    return d.m(1.9, 1, 7, 2.7, 2.1, 7.14, 'engine').b(-2, 3.3, 2, 2, 3.52, 5.4, 'hull').b(-1.4, 3.45, 2.8, 1.4, 3.58, 2.9, 'trim').m(3.94, 1, 0.4, 4.04, 1.15, 3.4, 'trim')


def nose_b(wide=1):  # two cells long, flat underneath, thinning to a blunt lip with a slot of lamps
    d, w = parlour((wide, 1, 2), AFTER), 4 * wide
    d.loft([(0, -w, w, 0, 3.5), (5, -w, w, 0, 3.4), (14, -w + 0.3, w - 0.3, 0.35, 1.9), (14.9, -w + 0.8, w - 0.8, 0.5, 1.6)], SOFT, 'hull')
    d.b(-w * 0.5, 0.75, 14.85, w * 0.5, 1.15, 15, 'glow').b(-w * 0.6, 3.25, 6.9, w * 0.6, 3.4, 7.05, 'trim').m(w - 0.05, 0.9, 0.4, w + 0.04, 1.05, 5, 'trim')
    return d


def nose_c():  # two cells long: a step in its back, a lit slot under it and a dark plate above
    d = parlour((1, 1, 2), AFTER + OVER).loft([(0, -4, 4, 0, 3.5), (4, -4, 4, 0, 3.45), (7, -4, 4, 0, 2.9), (13.8, -3.7, 3.7, 0, 2), (14.8, -3.2, 3.2, 0.2, 1.6)], SOFT, 'hull')
    return panel(panel(d, -1.7, 1.6, 1.7, 3.4, 3.5), -1.8, 9.2, 1.8, 11.4, 2.56).b(-1.8, 1, 14.75, 1.8, 1.3, 14.9, 'glow').m(3.94, 0.9, 0.4, 4.04, 1.05, 6, 'trim')


def nose_d():  # two cells long: one cheek cut away to a raked, ribbed end
    d = parlour((1, 1, 2), AFTER + FLANK + ['up', 'down']).loft([(0, -4, 4, 0, 3.5), (8, -4, 4, 0.05, 3.5), (13, -4, 2.8, 0.3, 3.3), (14.9, -4, 1.6, 0.5, 3)], SOFT[:-1] + [(0.88, 1, 0.2, 1.7)], 'hull')
    for y in (0.8, 1.4, 2, 2.6): d.b(-3.6, y, 14.8, 1.2, y + 0.2, 15, 'engine')
    return d.b(3.9, 1.3, 2, 4.04, 2.3, 3.6, 'engine').b(3.9, 1.3, 5.2, 4.04, 2.3, 6, 'glow').b(3.92, 0.9, 0.3, 4.03, 1.02, 8, 'trim').b(-3, 3.44, 6.9, 1.6, 3.55, 7.05, 'trim')


def nose_e():  # the same, slimmer, with bands from end to end round its outer edge
    d = parlour((1, 1, 2), AFTER + FLANK + ['up', 'down']).loft([(0, -4, 2.3, 0, 3.5), (10.5, -4, 2.3, 0.05, 3.5), (13.4, -4, 1.6, 0.2, 3.3), (15, -4, 0.4, 0.4, 3.1)], [(0, 0.12, 0, 0.8), (0.12, 0.88, 0, 0), (0.88, 1, 0, 0.8)], 'hull')
    for y in (0.9, 2.3): d.b(2.2, y, 0, 2.42, y + 0.25, 10.5, 'trim').loft([(10.5, 0, 2.42, y, y + 0.25), (13.4, 0, 1.72, y, y + 0.25), (14.6, 0, 0.8, y, y + 0.25)], PLAIN, 'trim')
    return d.b(2.2, 1.35, 1.5, 2.38, 2.1, 9, 'engine').b(-3.4, 0.9, 14.9, -0.2, 2.6, 15.1, 'engine')


# ---- Lantern ------------------------------------------------------------------------------------------------------------

def service_plate():
    d = lantern(join=['up', 'down']).b(-1.43, 0, 2.6, 1.43, 0.16, 5.4, 'hull').b(-0.5, 0.16, 3.5, 0.5, 0.23, 4.5, 'trim')
    for a in (-1.1, 0.9): d.b(-1, 0.14, 4 + a, 1, 0.2, 4.2 + a, 'engine').b(a, 0.14, 3, a + 0.2, 0.2, 5, 'engine')
    return d.b(-0.2, 0.2, 3.8, 0.2, 0.28, 4.2, 'glow')


BOAT = [(0, 0.45, 0, 0), (0.45, 0.66, 0.1, 0.1), (0.66, 0.84, 0.45, 0.45), (0.84, 1, 1.1, 1.1)]


def boat(d, end, top=3.5):  # a flat foot, round in plan at the bow, its back curving down to it
    d.loft([(0, -4, 4, 0, top), (2.4, -3.95, 3.95, 0, top * 0.97), (4.6, -3.6, 3.6, 0, top * 0.84), (6.2, -3, 3, 0, top * 0.64), (7.2, -2.2, 2.2, 0, top * 0.44), (end, -1.3, 1.3, 0, top * 0.28)], BOAT, 'hull', 0.5)
    return d


def lantern_cowl():
    d = boat(lantern(join=AFTER + OVER), 7.8)
    d.b(-1.2, 0.25, 7.3, 1.2, 0.8, 7.9, 'engine')
    for x in (-0.8, -0.2, 0.4): d.b(x, 0.4, 7.88, x + 0.4, 0.65, 7.97, 'glow')
    return d.m(3.9, 0.35, 0.2, 4.05, 0.5, 2.4, 'trim').m(1.4, 3.42, 0, 2, 3.56, 0.5, 'engine').b(-1, 3.38, 0.6, 1, 3.53, 1.6, 'trim')


def lantern_retro():  # the same bow with a long scoop in either cheek; under a cockpit it lies the other way up, its flat side against it
    d = boat(lantern(join=['down', 'back', 'up']), 7.9, 3.5)
    for k in range(5): d.m(3.4 - 0.32 * k, 1.1 - 0.06 * k, 3.6 + 0.8 * k, 3.98 - 0.3 * k, 2 - 0.17 * k, 4.5 + 0.8 * k, 'engine')
    d.m(2.2, 0.75, 7, 2.75, 1.35, 7.25, 'glow').m(3.9, 2.35, 0.3, 4.03, 2.5, 3.2, 'trim').b(-1, 3.38, 0.6, 1, 3.53, 1.6, 'trim')
    own, over = list(range(len(d.s.boxes))), copy.deepcopy(d.s.boxes)
    for b in over: b[1], b[4] = round(16 - b[4], 2), round(16 - b[1], 2)
    d.s.when(['up'], 'joined', over, own)
    return d


def side_retro():  # two cells high on a flank: a round shell that closes in forward to one deep mouth, two spheres within
    d = lantern((1, 2, 1), FLANK)
    d.loft([(0, -4, 2.7, 0, 7), (3, -4, 2.8, 0.1, 6.9), (5.4, -4, 1.9, 0.8, 6), (8, -4, 0.2, 1.6, 4.9)], [(0, 0.08, 0, 2.6), (0.08, 0.2, 0, 1.3), (0.2, 0.36, 0, 0.4), (0.36, 0.64, 0, 0), (0.64, 0.8, 0, 0.4), (0.8, 0.92, 0, 1.3), (0.92, 1, 0, 2.6)], 'hull', 0.5)
    d.b(-3.2, 2.2, 7.95, -0.5, 4.3, 8.08, 'engine').b(-2.7, 2.7, 8.05, -1.1, 3.8, 8.16, 'glow').b(-3.4, 2, 7.95, -3.2, 4.5, 8.2, 'trim').b(-0.5, 2, 7.95, -0.3, 4.5, 8.2, 'trim')
    for y in (1.6, 4): d.b(-3, y, -0.08, -0.6, y + 1.4, 0.05, 'engine').b(-2.4, y + 0.3, -0.12, -1.2, y + 1.1, 0.02, 'trim')
    for z in (1.6, 4.4): d.b(-2, 6.6 if z < 3 else 6.1, z, 0.4, 7 if z < 3 else 6.5, z + 0.5, 'engine')
    return d.b(2.6, 3, 1, 2.85, 4, 3, 'trim')


def tail_cap():  # two cells high: the same shell for a stern, ribs down its open inner side
    d = lantern((1, 2, 1), BEFORE_FLANK)
    d.loft([(0.2, -4, 0.3, 1.5, 5.3), (2.6, -4, 1.9, 0.7, 6.2), (5, -4, 2.7, 0.1, 6.9), (8, -4, 2.8, 0, 7)], [(0, 0.08, 0, 2.6), (0.08, 0.2, 0, 1.3), (0.2, 0.36, 0, 0.4), (0.36, 0.64, 0, 0), (0.64, 0.8, 0, 0.4), (0.8, 0.92, 0, 1.3), (0.92, 1, 0, 2.6)], 'hull', 0.5)
    d.b(-3.4, 2.2, 0.05, -0.4, 4.7, 0.25, 'engine').b(-3, 2.6, -0.02, -0.8, 4.3, 0.1, 'trim')
    for z in (2.6, 5.4): d.b(-2, 6.2 if z < 3 else 6.75, z, 0.2, 6.6 if z < 3 else 7, z + 0.5, 'engine')
    return d.b(2.6, 3, 5, 2.87, 4, 7, 'glow')


BEFORE_FLANK = ['front', 'left']


def rounded_edge(join, ribs, dents=0):  # a block with a rounded outer edge over a flat foot
    d = lantern(join=join).b(-4, 0, 0, 3.95, 1.2, 8, 'hull').b(-4, 1.2, 0, 3.75, 2, 8, 'hull').b(-4, 2, 0, 3.2, 2.7, 8, 'hull').b(-4, 2.7, 0, 2.4, 3.15, 8, 'hull').b(-4, 3.15, 0, 1.3, 3.5, 8, 'hull')
    for z in ribs: d.b(-4, 3.44, z, 1.2, 3.55, z + 0.12, 'engine').b(3.9, 0.1, z, 4.02, 1.1, z + 0.12, 'engine')
    for k in range(dents): d.b(-2.6 + 1.6 * k, 3.4, 2.6, -1.6 + 1.6 * k, 3.56, 5.4, 'trim')
    return d.b(3.9, 0.5, 0.3, 4.05, 0.66, 7.7, 'trim')


def end_cap():
    d = rounded_edge(['back', 'left'], (1.6, 4.6))
    d.b(-3.6, 0.4, 7.9, 3.2, 2.4, 8.05, 'engine')
    for y in (0.7, 1.4, 2.05): d.b(-3.4, y, 8, 3, y + 0.25, 8.12, 'hull')
    return d.b(-0.5, 1.1, 8.04, 0.5, 1.35, 8.15, 'glow').b(3.6, 1.4, 5.6, 3.9, 1.9, 6.6, 'engine')


def feelers():  # a block with two great oval barrels at the bow, open-mouthed, and a rack of vanes between them
    d = lantern(join=AFTER).loft([(0, -4, 4, 0, 3.5), (3.4, -4, 4, 0, 3.5), (6, -2.4, 2.4, 0, 3.5), (8, -1, 1, 0.1, 3.4)], [(0, 0.12, 0.5, 0.5), (0.12, 0.88, 0, 0), (0.88, 1, 0.5, 0.5)], 'hull')
    d.body([(3.4, 2.6, 1.75, 1.35, 1.6), (5.4, 2.5, 1.75, 1.3, 1.3), (8, 2.4, 1.75, 1.45, 1.2)], 'hull', n=3, sides=(1, -1))
    for x in (2.4,): d.m(x - 1.05, 0.95, 7.95, x + 1.05, 2.55, 8.08, 'engine').m(x - 0.7, 1.35, 8.05, x + 0.7, 2.15, 8.16, 'glow')
    for y in (0.6, 1.3, 2, 2.7): d.b(-0.8, y, 7.9, 0.8, y + 0.2, 8.25, 'engine')
    return d.m(3.9, 1.65, 0.3, 4.04, 1.85, 3.3, 'trim').b(-1.6, 3.44, 1, 1.6, 3.55, 1.15, 'engine')


def side_cap(lamp):  # a shallow bow of plate the length of a flank
    d = lantern(join=FLANK)
    for f0, f1, w in ((0, 0.06, 0.3), (0.06, 0.15, 0.6), (0.15, 0.3, 0.85), (0.3, 0.7, 1.05), (0.7, 0.85, 0.85), (0.85, 0.94, 0.6), (0.94, 1, 0.3)): d.b(-4, 3.5 * f0, 0, -4 + w, 3.5 * f1, 8, 'hull')
    for z in (2.6, 5.3) if not lamp else (1.3, 6.6): d.b(-3.1, 1.1, z, -2.92, 2.4, z + 0.1, 'engine')
    if lamp: d.b(-3, 1.25, 3.5, -2.84, 2.25, 4.5, 'engine').b(-2.95, 1.5, 3.75, -2.78, 2, 4.25, 'glow')
    return d.b(-3.02, 1.66, 0.2, -2.92, 1.84, 3 if lamp else 7.8, 'trim').b(-3.02, 1.66, 5, -2.92, 1.84, 7.8, 'trim')


def slope():  # three cells wide and two long: one clean wedge with three slots by its foot
    d = lantern((3, 1, 2), AFTER + OVER)
    d.loft([(0, -12, 12, 0, 3.5), (0.6, -12, 12, 0, 3.5), (15.5, -12, 12, 0, 0.1)], [(0, 0.8, 0, 0), (0.8, 1, 0.5, 0.5)], 'hull', 0.25)
    for x in (-6.6, 0, 6.6): d.b(x - 2, 0.62, 12.2, x + 2, 0.9, 13, 'engine').b(x - 1.8, 0.72, 12.9, x + 1.8, 0.82, 13.1, 'glow')
    for x in (-3.4, 3.2): d.b(x, 3.42, 0.1, x + 0.2, 3.56, 0.9, 'trim')
    return d


def lantern_spine(top):  # two flat walls with square windows, crossed bars between
    d = lantern(join=['front', 'back', 'down'])
    for y0, y1, x0, x1 in ((0, 0.4, 2, 2.5), (0.4, 0.95, 1.75, 2.75), (2.5, 3.1, 1.75, 2.75), (3.1, 3.5, 2, 2.5)): d.m(x0, y0, 0, x1, y1, 8, 'hull')
    for z0, z1 in ((0, 1.2), (2.9, 5.1), (6.8, 8)): d.m(1.75, 0.95, z0, 2.75, 2.5, z1, 'hull')
    for z in (0.1, 3.9, 7.7):
        d.b(-1.75, 0.35, z, 1.75, 0.7, z + 0.2, 'engine').b(-1.75, 2.8, z, 1.75, 3.15, z + 0.2, 'engine')
        slant(d, (0, 0.6, z + 0.1), (1.6, 1.75, z + 0.1), 4, 0.1, 'engine'); slant(d, (0, 2.9, z + 0.1), (1.6, 1.75, z + 0.1), 4, 0.1, 'engine')
    slant(d, (1.7, 3, 0.4), (0, 3, 3.9), 5, 0.12, 'engine'); slant(d, (0, 3, 4.1), (1.7, 3, 7.6), 5, 0.12, 'engine')
    if top: d.b(-1.75, 2.95, 1.8, 1.75, 3.3, 6.2, 'hull').b(-1.2, 3.28, 2.4, 1.2, 3.38, 5.6, 'trim')
    return d.m(2.7, 1.6, 3.2, 2.82, 1.8, 4.8, 'glow')


# ---- Works --------------------------------------------------------------------------------------------------------------

def works_bumper():  # two tall pads at the bow, each on four rams
    d = works(join=AFTER)
    d.m(1.6, 0.1, 3.1, 3.3, 3.1, 4.3, 'trim').m(1.5, 0.45, 3.2, 3.45, 2.75, 4.2, 'trim').m(1.8, 0.5, 4.3, 3.1, 2.7, 4.5, 'hull').m(1.65, 0.2, 2.5, 3.3, 3, 3.1, 'engine')
    for y in (0.35, 1.05, 1.8, 2.5):
        for x in (1.8, 2.6): d.m(x, y, 0.3, x + 0.35, y + 0.35, 2.5, 'hull').m(x - 0.06, y - 0.06, 0.8, x + 0.41, y + 0.41, 1.4, 'engine')
    d.m(1.5, 0.5, 0, 3.5, 2.7, 0.35, 'engine').b(-1.6, 1.3, 0.05, 1.6, 1.65, 0.35, 'hull')
    slant(d, (1.5, 1.6, 0.2), (0, 2.9, 0.2), 5, 0.13, 'hull')
    return d


def tub(d, long_, top=2.05):  # a shallow yellow tray with a truss along either wall
    d.b(-3.9, 0, 0, 3.9, top, long_, 'hull').m(3.9, 0, 0, 4, 0.15, long_, 'trim').m(3.9, top - 0.75, 0, 4, top - 0.62, long_, 'trim')
    z = 0.2
    while z < long_ - 0.3: d.m(3.88, 0.15, z, 4, top - 0.7, z + 0.2, 'engine'); z += 1.95
    return d


def works_cap(aft=False):
    d = works(join=AFTER + OVER)
    d.b(-3.9, 0, 0, 3.9, 1.95, 4, 'hull').loft([(4, -3.95, 3.95, 0, 1.95), (5.2, -3.95, 3.95, 0, 1.7), (6.1, -3.95, 3.95, 0, 1.25), (6.6, -3.95, 3.95, 0, 0.7)], PLAIN, 'hull', 0.25)
    d.m(3.88, 0, 0, 4, 0.15, 6.6, 'trim').m(3.88, 1.25, 0, 4, 1.38, 4.6, 'trim').m(3.6, 1.95, 0, 4, 2.2, 1.6, 'trim')
    for z in (0.3, 1.8, 3.3): d.m(3.88, 0.15, z, 4, 1.25, z + 0.18, 'engine')
    for x in (-2.7, -0.7, 0.55, 2.55): d.loft([(0, x, x + 0.16, 1.9, 2.02), (4, x, x + 0.16, 1.9, 2.02), (5.2, x, x + 0.16, 1.5, 1.8), (6.1, x, x + 0.16, 1, 1.35), (6.68, x, x + 0.16, 0.1, 0.8)], PLAIN, 'engine', 0.25)
    return d.b(-0.55, 1.95, 2.2, 0.55, 2.2, 3.3, 'trim').b(-0.3, 2.1, 2.5, 0.3, 2.25, 3, 'engine').b(-1.4, 0.3, 6.6, 1.4, 0.5, 6.7, 'glow')


def cap_mid(box):
    d = tub(works(join=['front', 'back', 'down']), 8, 1.95)
    d.m(3.5, 1.95, 0, 4, 2.16, 8, 'trim')
    for z in (0.6, 4.2): slant(d, (3.3, 2, z), (0, 2, z + 3), 8, 0.09, 'engine')
    for z in (0, 7.8): d.b(-3.5, 1.9, z, 3.5, 2.12, z + 0.2, 'trim')
    for x in (-2.8, 1.2): d.b(x, 0.5, -0.04, x + 1.6, 1.2, 0.06, 'engine').b(x, 0.5, 7.94, x + 1.6, 1.2, 8.04, 'engine')
    if box: d.b(-2, 2.1, 0.3, 2, 3.35, 7.7, 'trim').b(-1.8, 3.35, 0.5, 1.8, 3.5, 7.5, 'trim').m(1.96, 2.2, 2.6, 2.06, 3.2, 2.75, 'engine').m(1.96, 2.2, 5.2, 2.06, 3.2, 5.35, 'engine').b(-0.9, 2.5, 7.68, 0.9, 3, 7.78, 'engine')
    return d


def marker():  # two cells high: four posts on splayed feet, ringed three times, lit at the head
    d = works((1, 2, 1), OVER)
    for z in (3.35, 4.45): d.m(0.4, 1.3, z, 0.6, 5, z + 0.2, 'trim')
    for s in (-1, 1): slant(d, (0.5, 1.4, 4 + 0.55 * s), (1, 0.2, 4 + 1 * s), 5, 0.1, 'trim'); d.m(0.8, 0, 3.8 + 1 * s, 1.2, 0.18, 4.2 + 1 * s, 'engine')
    for y0, y1 in ((1.3, 1.75), (2.25, 2.5), (4.1, 4.4), (4.85, 5)): d.b(-0.5, y0, 3.42, 0.5, y1, 3.5, 'hull').b(-0.5, y0, 4.5, 0.5, y1, 4.58, 'hull').m(0.42, y0, 3.5, 0.5, y1, 4.5, 'hull')
    return d.b(-0.3, 4.4, 3.7, 0.3, 4.85, 4.3, 'glow').b(-0.25, 2.5, 3.75, 0.25, 2.8, 4.25, 'engine')


def works_nose(round_):  # a drum lying across the bow, with a ladder of bars and a step on its face
    d, w = works(join=AFTER), 3.8 if round_ else 4
    e = 1 if round_ else 0
    for z0, z1, y0, y1, r in ((0, 0.6, 0.02, 2.78, 0), (0.6, 1, 0.12, 2.68, 0.15), (1, 1.4, 0.35, 2.45, 0.45), (1.4, 1.75, 0.7, 2.1, 0.9)):
        d.b(-w + e * (0.9 + r), y0, z0, w - e * (0.9 + r), y1, z1, 'hull')
        if round_ and y1 - y0 > 2: d.b(-w + r, y0 + 0.7, z0, w - r, y1 - 0.7, z1, 'hull')
    for x in (-2.6, -0.9, 0.75, 2.45): d.b(x, 0.1, 0.55, x + 0.15, 2.72, 0.7, 'engine').b(x, 0.6, 1.05, x + 0.15, 2.3, 1.5, 'engine')
    for y in (0.75, 1.85): d.b(-w + 0.2, y, 1.7, w - 0.2, y + 0.16, 1.95, 'trim')
    return d.b(-1.4, 0.9, 1.75, 1.4, 1.75, 2.1, 'engine').b(-1.1, 1.15, 2.06, 1.1, 1.45, 2.16, 'glow').m(w * 0.62, 1, 1.6, w * 0.62 + 0.4, 1.6, 2.05, 'trim')


def pipe_rack(kind):
    d = works(join=['front', 'back', 'down'] if kind else AFTER + OVER); end = 8 if kind else 5.5
    ends = (0, 7.85) if kind else (0,)
    for z in ends: d.b(-1.5, 0.1, z, 1.5, 2.1, z + 0.15, 'hull').b(-2, 2.1, z, 2, 2.6, z + 0.15, 'hull').b(-2.5, 2.6, z, 2.5, 2.95, z + 0.15, 'hull').b(-1.2, 2.95, z, 1.2, 3.2, z + 0.15, 'hull')
    d.b(-1.5, 0, 0, 1.5, 0.15, end, 'hull').b(-0.4, 2.75, 0, 0.4, 3.45, end if kind else 3, 'hull')
    for z in (2.4, 5.4) if kind else (1.5,): d.b(-0.46, 2.7, z, 0.46, 3.5, z + 0.25, 'engine')
    long_ = end if kind else 3.2
    d.m(2.25, 2.65, 0, 2.55, 2.95, long_, 'trim').m(2.2, 0.6, 0, 2.5, 0.9, end, 'trim').m(1.4, 1.9, 0, 1.6, 2.1, end - 0.4, 'engine').m(1.4, 0.8, 0, 1.6, 1, end - 0.4, 'engine')
    for z in (0.1, 2.6, 5.2, 7.7) if kind else (0.1, 2.6): slant(d, (1.5, 0.15, z + 0.1), (2.3, 0.7, z + 0.1), 3, 0.09, 'engine')
    for z in (0.3, 2.9, 5.5) if kind else (0.3,): slant(d, (1.5, 1, z), (1.5, 2, z + 2.2), 5, 0.08, 'engine')
    pipes = {0: [(-0.9, 0.5, 4.4), (0.4, 0.5, 3.6), (-0.3, 1.4, 4.8)], 1: [(-0.9, 0.45, 8), (0.4, 0.45, 8), (-0.25, 1, 8), (-0.25, 1.6, 8)], 2: [(-0.9, 0.45, 8), (0.4, 0.45, 3.4), (0.4, 1.3, 8), (-0.9, 1.3, 4.6)]}[kind]
    for x, y, z in pipes: d.b(x, y, 0.15, x + 0.5, y + 0.5, z - (0.15 if z == 8 else 0), 'hull').b(x - 0.05, y - 0.05, z * 0.45, x + 0.55, y + 0.55, z * 0.45 + 0.25, 'trim')
    if kind == 2: d.b(0.4, 0.45, 3.4, 0.9, 1.8, 3.9, 'hull').b(-0.9, 0.45, 4.6, -0.4, 1.8, 5.1, 'hull').b(0.9, 1.3, 3.6, 1.7, 1.75, 4.1, 'trim')
    if not kind:
        d.b(-0.9, 0.15, 4.4, -0.4, 1, 4.9, 'hull').b(0.4, 0.15, 3.6, 0.9, 1, 4.1, 'hull').b(-0.3, 0.15, 4.8, 0.2, 1.9, 5.3, 'hull')
        slant(d, (2.4, 2.8, 3.1), (0.3, 0.8, 5.4), 7, 0.14, 'trim')
    return d


def works_fins():  # two cells high: a gabled stack of five fins over a girdled base
    d = works((1, 2, 1), OVER)
    d.b(-2, 0, 0, 2, 0.9, 8, 'hull').b(-3.2, 0.7, 0.2, 3.2, 1.9, 7.8, 'hull').b(-2.3, 1.9, 0.3, 2.3, 3.3, 7.7, 'engine').b(-1.2, 3.3, 0.3, 1.2, 4.7, 7.7, 'engine')
    for k in range(5):
        z = 0.7 + 1.45 * k
        for y0, y1, x in ((1.9, 2.6, 3), (2.6, 3.3, 2.6), (3.3, 4, 2.1), (4, 4.6, 1.7), (4.6, 5.2, 1.4)): d.m(x - 0.9, y0, z, x, y1, z + 0.75, 'hull')
        d.m(3.15, 0.9, z, 3.25, 1.7, z + 0.75, 'engine').m(1.35, 5, z + 0.1, 1.6, 5.35, z + 0.65, 'trim')
    return d.b(-1, 4.7, 0.2, 1, 4.95, 7.8, 'trim').b(-1.4, 1, -0.05, 1.4, 1.7, 0.05, 'engine').b(-1.4, 1, 7.75, 1.4, 1.7, 7.87, 'glow')


def riser(small):  # a crate in bands
    d, w, l = works(join=['up', 'down']), 1.1 if small else 2.1, 2.2 if small else 7.3
    z0, z1 = 4 - l / 2, 4 + l / 2
    d.b(-w, 0.05, z0, w, 3.45, z1, 'hull')
    for y in (0, 0.75, 2.55, 3.38) if small else (0, 0.7, 1.65, 2.65, 3.38): d.b(-w - 0.1, y, z0 - 0.1, w + 0.1, y + 0.12, z1 + 0.1, 'engine')
    for z in (3.4, 4.4) if small else (1.5, 3.9, 6.3): d.m(w - 0.02, 0.1, z, w + 0.08, 3.4, z + 0.15, 'trim')
    if not small:
        for x in (-1.3, 0.8): d.b(x, 0.3, z1, x + 0.5, 1.2, z1 + 0.09, 'trim').b(x, 2.2, z1, x + 0.5, 3.1, z1 + 0.09, 'trim').b(x, 0.3, z0 - 0.09, x + 0.5, 1.2, z0, 'trim').b(x, 2.2, z0 - 0.09, x + 0.5, 3.1, z0, 'trim')
    return d


def cross_brace():  # a tube across the ship with an opening at either end and through its middle, girdled twice
    d = works(join=ALL_ROUND)
    d.b(-4, 0.5, 2.6, 4, 2.9, 5.4, 'hull').b(-3.4, 0.25, 2.8, 3.4, 3.1, 5.2, 'hull').b(-1.7, 0.15, 2.4, 1.7, 3.25, 5.6, 'hull')
    d.m(3.93, 0.75, 3.2, 4.02, 2.65, 4.8, 'engine').m(3.94, 0.55, 3, 4.04, 0.75, 5, 'trim').m(3.94, 2.65, 3, 4.04, 2.85, 5, 'trim')
    d.m(0.9, 0, 2.1, 1.3, 3.5, 5.9, 'trim')
    for z0, z1 in ((1.5, 2.6), (5.4, 6.5)): d.m(1.6, 0.8, z0, 3.4, 2.3, z1, 'hull'); slant(d, (1.7, 0.9, z0 if z0 < 3 else z1), (3.3, 2.2, z0 if z0 < 3 else z1), 5, 0.07, 'engine')
    return d.m(1.8, 3.05, 3.2, 3, 3.25, 4.8, 'engine')


def works_spine():  # a drum from end to end in three clawed collars, caged on either side
    d = works(join=['front', 'back', 'down'])
    disc(d, 1.75, 1.25, 0, 8, 'hull')
    for z in (0.3, 3.6, 7.1):
        d.m(1, 0.1, z, 2.1, 0.7, z + 0.6, 'engine').m(1, 2.8, z, 2.1, 3.4, z + 0.6, 'engine').m(1.2, 0.7, z, 2, 2.8, z + 0.6, 'trim')
    for y in (0.7, 2.6): d.m(3.6, y, 1.2, 3.85, y + 0.2, 6.8, 'hull')
    for z in (1.2, 3.9, 6.6): d.m(3.6, 0.7, z, 3.85, 2.8, z + 0.2, 'hull'); slant(d, (2, 0.4, z + 0.1), (3.7, 0.8, z + 0.1), 4, 0.09, 'engine'); slant(d, (2, 3.1, z + 0.1), (3.7, 2.7, z + 0.1), 4, 0.09, 'engine')
    slant(d, (3.7, 0.8, 1.4), (3.7, 2.7, 3.9), 5, 0.08, 'engine'); slant(d, (3.7, 2.7, 4.1), (3.7, 0.8, 6.6), 5, 0.08, 'engine')
    return d.m(2, 1.1, 2.2, 2.9, 2.4, 5.8, 'hull').b(-0.35, 0, 0, 0.35, 0.5, 8, 'engine').b(-0.35, 3, 0, 0.35, 3.5, 8, 'engine').b(-0.7, 1.1, 7.95, 0.7, 2.4, 8.06, 'engine')


SHAPES = {
    'Parlour cap fore': cap_fore, 'Parlour cap aft': lambda: cap_fore().back_to_front(), 'Parlour side cap': edge_cap, 'Parlour tail cap': corner_cap,
    'Parlour cowl 1': lambda: cowl(0), 'Parlour cowl 2': lambda: cowl(1), 'Parlour cowl 3': lambda: cowl(1, 3), 'Parlour engine brace 1': engine_brace_a, 'Parlour engine brace 2': engine_brace_b,
    'Parlour engine mount': engine_mount, 'Parlour retro': parlour_retro, 'Parlour nose 1': nose_b, 'Parlour nose 2': lambda: nose_b(2), 'Parlour nose 3': nose_c, 'Parlour nose 4': nose_d, 'Parlour nose 5': nose_e,
    'Lantern service plate': service_plate, 'Lantern retro': lantern_retro, 'Lantern side retro': side_retro, 'Lantern cowl': lantern_cowl, 'Lantern cowl end': lambda: lantern_cowl().back_to_front(),
    'Lantern end cap': end_cap, 'Lantern feelers': feelers, 'Lantern mid cap 1': lambda: rounded_edge(['front', 'back', 'down', 'left'], (1.6, 3.9, 6.2)), 'Lantern mid cap 2': lambda: rounded_edge(['front', 'back', 'down', 'left'], (0.8, 7), 2),
    'Lantern tail cap': tail_cap, 'Lantern side cap 1': lambda: side_cap(False), 'Lantern side cap 2': lambda: side_cap(True), 'Lantern slope': slope, 'Lantern spine 1': lambda: lantern_spine(False), 'Lantern spine 2': lambda: lantern_spine(True),
    'Works bumper': works_bumper, 'Works cap fore': works_cap, 'Works cap aft': lambda: works_cap().back_to_front(), 'Works cap mid': lambda: cap_mid(False), 'Works cap 2': lambda: cap_mid(True), 'Works lamp mast': marker,
    'Works nose 1': lambda: works_nose(False), 'Works nose 2': lambda: works_nose(True), 'Works pipes fore': lambda: pipe_rack(0), 'Works pipes 1': lambda: pipe_rack(1), 'Works pipes 2': lambda: pipe_rack(2),
    'Works fins': works_fins, 'Works riser 1': lambda: riser(False), 'Works riser 2': lambda: riser(True), 'Works cross brace': cross_brace, 'Works spine': works_spine,
}
