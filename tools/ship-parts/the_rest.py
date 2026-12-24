"""The parts that fit in no other file, each drawn by hand in its true size: the first landing gears, the small equipment, and the
great bows and noses. Of the Parlour brace, the Lantern nose and the first Stilt and Anvil gears there was no model to measure."""
import math
from cabs_and_rooms import SOFT_TOP, cab, screen
from drives import RELADYNE, block, core, disc, ribs, slant
from iron_and_dome import PLAIN, dome, iron
from kit import ALL, SKINS, Shape
from landers import DEIMOS, FLANK, HOPE, NOVA, TAIYO, UNDER, column, foot, layers, lean, legs, rod, shank, slab, truss
from metres import Draw
from stores import BURN, wheel


# ---- landing gear: for the right flank, like the others -------------------------------------------------------------------

def stilt_1(i):  # the least of them: a small slab on the flank, two struts and a round foot
    d = Draw(DEIMOS, join=['left', 'up'])
    d.b(-4, 1.1, 2, -3.2, 3.3, 6, 'hull').b(-3.95, 0.8, 2.6, -3.3, 1.1, 5.4, 'engine').b(-4, 3.3, 2.6, -3.2, 3.5, 5.4, 'engine').b(-3.2, 2.1, 3, -2.2, 3, 5, 'hull').b(-3.2, 1.3, 2.4, -3.1, 1.8, 5.6, 'trim')
    for s in (-1, 1): slant(d, (-3, 2.9, 4 + s * 1.5), (-1.1, 1.8, 4 + s * 0.35), 5, 0.17, 'engine', both=False)
    slant(d, (-3, 1.3, 4), (-1.1, 1.3, 4.01), 1, 0.2, 'engine', both=False)
    return legs(d, foot(-1.8, 4, 1.6, 2.8, FLANK) + rod(-1.8, 4, 0.36, FLANK + 0.4, 1.3, 'hull') + [slab(-1.8, 4, 1.2, 2, -2.6, -2, 'engine')] + [b for s in (-1, 1) for b in lean((-1.8, FLANK + 0.5, 4 + s * 0.9), (-2.6, 1.2, 4 + s * 1.1), 0.16, 'engine', 12)])


def anvil_1(i):  # one tank under a short rack, on one heavy leg
    d = Draw(HOPE, join=['left', 'up'])
    d.body([(1.4, -2.2, 2, 0.9, 0.9), (2, -2.2, 2, 1.3, 1.25), (6, -2.2, 2, 1.3, 1.25), (6.6, -2.2, 2, 0.9, 0.9)], 'hull', n=7)
    d.b(-3.9, 1.2, 1.6, -2.8, 3.3, 6.4, 'hull').b(-3.9, 3, 1.4, -0.9, 3.4, 6.6, 'hull')
    for z in (2.3, 5.2): d.b(-3.98, 0.65, z, -0.8, 0.9, z + 0.5, 'engine').b(-4, 0.9, z, -3.85, 3.45, z + 0.5, 'engine').b(-3.9, 3.38, z, -0.8, 3.5, z + 0.5, 'engine').b(-0.95, 1.6, z + 0.1, -0.75, 2.9, z + 0.4, 'engine')
    d.b(-0.88, 1.9, 1.8, -0.74, 2.05, 6.2, 'trim')
    return legs(d, column(-2.2, 4))


def sandpiper_1(i):  # a braced arm out from the flank, a long fluted shroud hung from its shoulder, and one bent leg inside it
    d = Draw(NOVA, join=['left', 'up'])
    d.b(-4, 0.35, 1.2, -3.6, 3.4, 6.6, 'engine').b(-3.7, 1.9, 0.6, -2.9, 3.2, 1.8, 'hull').b(-3.7, 1.9, 6.2, -2.9, 3.2, 7.4, 'hull')
    d.b(-3.6, 0.6, 2.8, -2.2, 2.3, 5.2, 'engine').b(-3.6, 2.4, 2.4, -1.2, 3.4, 5.6, 'hull').b(-1.6, 1.4, 3, 0, 3.3, 5, 'engine').b(-3.4, 3.38, 3, -1.4, 3.5, 5, 'engine')
    for s in (-1, 1): slant(d, (-3.2, 3, 4 + s * 2.6), (-0.4, 3, 4 + s * 1), 5, 0.14, 'engine', both=False)
    d.b(-3.55, 0.2, 3.1, -2.4, 0.6, 4.9, 'trim')
    # the shroud leans out as it goes down, round-shouldered, with three flutes and a sooty hem
    hang = []
    for k in range(13):
        y, x, w, deep = 2.95 - 0.5 * k, -0.35 + 0.13 * k, (0.8, 1.5, 1.9)[min(k, 2)] + 0.05 * k, (0.7, 1.1, 1.3)[min(k, 2)]
        mat = 'engine' if k > 10 else 'hull'
        hang += [slab(x + 0.6, 4, 2 * deep - 0.5, 2 * w, y, y + 0.54, mat), slab(x + 0.6, 4, 2 * deep, 2 * w - 0.8, y, y + 0.54, mat)]
        if 1 < k < 11: hang += [slab(x + 0.6 + deep, 4 + s * w * 0.62, 0.3, 0.5, y, y + 0.54, 'hull') for s in (-1, 1)]
        if k == 1: hang += [slab(x + 0.7 + deep, 4, 0.3, 1.1, y - 0.6, y + 0.4, 'engine')]
    return legs(d, hang + shank(-2, 4))


def pin_3(i):  # two cells high: flat to the ship and round outside, two nozzles low on its curve
    d = Draw(TAIYO, (1, 2, 1), ['left', 'up'])
    d.b(-3.9, 0.5, 0, -1, 7, 8, 'hull')
    for y0, y1, x in ((0.1, 0.5, 0.6), (0.5, 1.1, 1.9), (1.1, 1.9, 2.9), (1.9, 2.8, 3.55), (2.8, 4.4, 3.95), (4.4, 5.2, 3.6), (5.2, 6, 2.9), (6, 6.6, 1.9), (6.6, 7, 0.6)): d.b(-1 if y0 > 0.4 else -3.6, y0, 0, x, y1, 8, 'hull')
    d.b(-4, 0.9, 0.2, -3.85, 6.6, 7.8, 'engine')
    for z in (-0.04, 7.94):
        for y in (1.9, 3.5, 5.1): d.b(-3.6, y, z, 2.8, y + 0.12, z + 0.1, 'engine')
        d.b(-1.5, 0.6, z, -1.35, 6.6, z + 0.1, 'engine')
    for z in (2.2, 5.8): d.b(1.2, 0.5, z - 0.75, 2.7, 1.5, z + 0.75, 'engine').b(1.5, 0.3, z - 0.55, 2.4, 0.5, z + 0.55, 'hull').b(1.65, 0.26, z - 0.4, 2.25, 0.3, z + 0.4, 'glow')
    d.b(3.9, 3.5, 0.3, 4.02, 3.65, 7.7, 'trim').b(-2.8, 6.95, 1.2, -0.6, 7.06, 6.8, 'engine')
    return legs(d, truss(-1.6, 4)).tally(i, 7.02, 3.8, -1.7)


# ---- equipment: small things on a roof ----------------------------------------------------------------------------------------

def baffle(many):  # a round-cornered drum under a broad lid; the least has one aerial on a square block, the others four
    def draw(i):
        d = Draw(('6E7A72', '3C8A62', '2C302E', 'A8F0B4'), join=['down'])
        for w, l in ((0.75, 1.05), (0.98, 0.9), (1.05, 0.7)): d.b(-w, 0.12, 4 - l, w, 0.82, 4 + l, 'hull')
        d.b(-0.85, 0, 3.15, 0.85, 0.12, 4.85, 'engine')
        for w, l in ((0.85, 1.14), (1.14, 0.85)): d.b(-w, 0.78, 4 - l, w, 0.9, 4 + l, 'trim').b(-w + 0.15, 0.9, 4 - l + 0.15, w - 0.15, 0.99, 4 + l - 0.15, 'hull')
        d.m(1.03, 0.52, 3.6, 1.07, 0.62, 4.4, 'glow', BURN).b(-0.4, 0.52, 2.93, 0.4, 0.62, 2.97, 'glow', BURN).b(-0.4, 0.52, 5.03, 0.4, 0.62, 5.07, 'glow', BURN)
        for x, z, w, h in ((0, 3.4, 0.26, 0.24), (0, 4.6, 0.26, 0.14), (0.6, 4, 0.2, 0.14), (-0.6, 4, 0.2, 0.14)) if many else ((0, 4, 0.3, 0.3),): d.b(x - w, 0.98, z - w, x + w, 0.99 + h, z + w, 'engine').b(x - 0.04, 0.99 + h, z - 0.04, x + 0.04, 1.28 + h, z + 0.04, 'trim')
        return d.tally(i, 0.99, 4.7, 0) if i != 1 else d
    return draw


def hunch(i):  # a low box of vents, and a round-shouldered hood set back over it that looks ahead through three panes
    d = Draw(('B8BCB4', 'A8643A', '34383C', 'FFC07A'), join=['down'])
    d.b(-1.15, 0, 3.07, 1.15, 0.55, 4.93, 'hull').b(-0.95, 0.12, 4.9, 0.95, 0.44, 4.97, 'engine').b(-1.1, 0.55, 3.12, 1.1, 0.6, 4.5, 'engine')
    for y0, y1, w in ((0.6, 0.88, 1.12), (0.88, 1.02, 0.92), (1.02, 1.13, 0.66)): d.b(-w, y0, 3.07, w, y1, 4.52, 'hull')
    d.b(-0.24, 0.68, 4.5, 0.24, 0.98, 4.56, 'glow', BURN).m(0.4, 0.68, 4.5, 0.95, 0.88, 4.56, 'engine')
    for x in (0.4, 0.62, 0.84): d.m(x, 0.15, 3.03, x + 0.1, 0.42, 3.1, 'engine')
    for z in (3.45, 4.05): d.b(-0.68, 1.1, z, 0.68, 1.16, z + 0.07, 'trim')
    return d.m(1.12, 0.15, 3.7, 1.18, 0.4, 4.4, 'trim')


def grounding(i):  # a riveted dome with a ball on top, and fat cables looped over it
    d = Draw(('8A8E92', 'C07A3C', '3A3630', '9AE8FF'), join=['down'])
    wheel(d, 1.39, 0.06, 0.14, 'engine'); wheel(d, 1.22, 0, 0.42, 'hull'); wheel(d, 1.26, 0.42, 0.7, 'hull'); wheel(d, 1.28, 0.7, 0.76, 'engine'); wheel(d, 1.18, 0.76, 0.98, 'hull'); wheel(d, 1, 0.98, 1.2, 'hull'); wheel(d, 0.72, 1.2, 1.36, 'hull')
    wheel(d, 0.42, 1.34, 1.5, 'engine'); wheel(d, 0.4, 1.5, 1.74, 'glow', BURN); wheel(d, 0.28, 1.74, 1.86, 'glow', BURN)
    for k in range(8):  # the cables: up out of the shoulder, over and down
        t = math.pi * k / 4 + 0.2; c, s = math.cos(t), math.sin(t)
        for r, y in ((0.5, 1.42), (0.75, 1.46), (0.98, 1.34), (1.14, 1.14), (1.22, 0.94)): d.b(r * c - 0.12, y - 0.1, 4 + r * s - 0.12, r * c + 0.12, y + 0.12, 4 + r * s + 0.12, 'trim')
    d.m(1.2, 0.26, 3.55, 1.38, 0.42, 4.45, 'trim').b(-0.45, 0.26, 2.62, 0.45, 0.42, 2.8, 'trim').b(-0.45, 0.26, 5.2, 0.45, 0.42, 5.38, 'trim')
    return d


def outrigger_1(i):  # a square plate on the flank and a blunt wedge on it; an arm reaches out to what is hung on it
    d = Draw(('7A8894', '4A78A8', '2E343C', '9AD8FF'), join=ALL)
    d.b(-4, 0.15, 2.25, -3.75, 3.35, 5.75, 'hull').b(-4, 0, 2.4, -3.75, 3.5, 5.6, 'hull')
    for k in range(5): d.b(-3.75 + 0.25 * k, 0.15 + 0.2 * k, 2.85, -3.5 + 0.25 * k, 3.35 - 0.2 * k, 5.15, 'hull')
    for z in (2.72, 5.15): d.b(-3.75, 0.5, z, -3.2, 3, z + 0.13, 'engine').b(-3.2, 0.95, z, -2.6, 2.55, z + 0.13, 'engine')
    for y in (1.1, 1.7, 2.3): d.b(-2.52, y, 3, -2.42, y + 0.1, 5, 'trim')
    a = d._at
    d.s.when(['right'], 'joined', [a(-2.5, 1.25, 3.5, 3.6, 2.25, 4.5) + ['engine'], a(3.55, 0.8, 3, 4, 2.7, 5) + ['hull']])
    for side, y0, y1, p0, p1 in (('up', 2.4, 3.3, 3.2, 3.5), ('down', 0.2, 1.1, 0, 0.3)): d.s.when([side], 'joined', [a(-3.3, 1.4, 3.5, 0.5, 2.1, 4.5) + ['engine'], a(-0.5, min(1.4, y0), 3.5, 0.5, max(2.1, y1), 4.5) + ['engine'], a(-1, p0, 3, 1, p1, 5) + ['hull']])
    for side, z0, z1, p0, p1 in (('front', 4.5, 7.7, 7.6, 8), ('back', 0.3, 3.5, 0, 0.4)): d.s.when([side], 'joined', [a(-3.3, 1.4, 3.5, 0.5, 2.1, 4.5) + ['engine'], a(-0.5, 1.3, z0, 0.5, 2.2, z1) + ['engine'], a(-1, 0.8, p0, 1, 2.7, p1) + ['hull']])
    return d


def outrigger_2(i):  # two long braced rails on a cross spine, a round plate at the bow end of it, and a place for a gun on every side
    d = Draw(NOVA, (1, 1, 2), ALL)
    for z0, z1, y0, y1 in ((0.9, 9.6, 1, 2.55), (9.6, 11.6, 1.1, 2.4), (11.6, 13.4, 1.25, 2.2), (13.4, 15.1, 1.4, 2.05)):
        d.m(2.75, y1 - 0.22, z0, 3, y1, z1, 'hull').m(2.75, y0, z0, 3, y0 + 0.22, z1, 'hull')
    d.m(2.45, 1.45, 0.9, 2.85, 2.05, 14.6, 'engine').m(2.7, 0.3, 1.2, 2.95, 3.2, 2, 'hull').m(2.6, 1, 0.88, 3, 2.55, 1.1, 'hull')
    for k in range(6): z = 1.4 + 1.4 * k; slant_z(d, 2.88, 1.15 if k % 2 else 2.4, z, 2.4 if k % 2 else 1.15, z + 1.4)
    for z in (3.4, 5.6, 9): d.m(2.4, 1.2, z, 3.05, 2.3, z + 0.7, 'trim')
    d.b(-2.6, 1.45, 5.65, 2.6, 2.05, 6.25, 'hull').b(-0.4, 1.4, 5.5, 0.4, 2.1, 14, 'engine')
    for w, h in ((0.65, 1.55), (1.15, 1.25), (1.55, 0.7)): d.b(-w, 1.75 - h, 14, w, 1.75 + h, 14.35, 'hull').b(-w * 0.55, 1.75 - h * 0.55, 14.3, w * 0.55, 1.75 + h * 0.55, 14.5, 'trim')
    a = d._at  # an arm to whatever is joined on
    for x0, x1, side in ((3, 4, 'right'), (-4, -3, 'left')): d.s.when([side], 'joined', [a(x0, 1.2, 5.4, x1, 2.3, 6.5) + ['engine']])
    for side, y0, y1 in (('up', 2, 3.5), ('down', 0, 1.5)): d.s.when([side], 'joined', [a(-0.55, y0, 5.4, 0.55, y1, 6.5) + ['engine']])
    d.s.when(['front'], 'joined', [a(-0.6, 1.2, 14.4, 0.6, 2.3, 16) + ['engine']]).when(['back'], 'joined', [a(-0.35, 1.4, 0, 0.35, 2.1, 5.6) + ['engine']])
    return d.tally(i, 2.1, 5.7)


def slant_z(d, x, y0, z0, y1, z1, n=5):
    """A brace up or down along either rail."""
    for k in range(n): t = (k + 0.5) / n; y, z = y0 + (y1 - y0) * t, z0 + (z1 - z0) * (k / n); d.m(x - 0.06, y - 0.14, z, x + 0.06, y + 0.14, z + (z1 - z0) / n, 'hull')


def seed_reactor(i, n):  # one bright seed held in a small husk
    s = Shape(['front', 'back', 'up', 'down'], None, ('EDE6D2', '7E9A4E', '4A4A3C', 'E6FF7A'))
    s.add(2, 0, 2, 14, 2, 14, 'engine').add(6, 5, 4.5, 10, 10, 11.5, 'core').add(5, 2, 5, 11, 5, 11, 'hull')
    s.both(10.4, 2, 3.5, 12, 11, 12.5, 'hull').both(12, 3, 5, 13, 9, 11, 'trim')
    for z in (1.5, 13): s.add(4, 2, z, 12, 9, z + 1.5, 'trim')
    return s.add(4, 11, 3.5, 12, 12.4, 12.5, 'hull').add(6, 12.4, 6, 10, 16, 10, 'engine')


# ---- hull shapes ----------------------------------------------------------------------------------------------------------------

def bow_foot():  # seven cells of great flat-topped bow, whose keel rises a little all the way and then at once
    d = iron((3, 3, 7), ['back', 'up'])
    line = [(0, 0), (47, 4.4), (51, 6.4), (54, 9.2)]
    d.loft([(z, -11.4, 11.4, y, 10.5) for z, y in line], PLAIN, 'hull', 0.6)
    for a, b in ((0, 0.7), (9.9, 10.5)):  # a rail along the keel's edge, and one along the deck's
        d.loft([(z, 11.3, 12, *((y, y + 0.7) if a < 1 else (max(a, y), b))) for z, y in line], PLAIN, 'hull', 0.6).loft([(z, -12, -11.3, *((y, y + 0.7) if a < 1 else (max(a, y), b))) for z, y in line], PLAIN, 'hull', 0.6)
    for z in (0, 11, 22, 33, 44): y = 4.4 * z / 47; d.m(11.3, y + 0.3, z, 12, 10.2, z + 0.9, 'hull')
    for z, n in ((1.5, 9), (12.5, 9), (23.5, 9), (34.5, 9)): y = 4.4 * (z + n) / 47 + 1.4; d.m(11.35, y, z, 11.6, y + 0.35, z + n - 0.5, 'engine').m(11.35, 8.6, z, 11.55, 9, z + n - 0.5, 'trim')
    for z in (6, 18, 30, 42): y = 4.4 * z / 47; d.b(-10.6, y + 0.02, z, 10.6, y + 0.25, z + 0.4, 'engine')
    return d.b(-10.8, 9.2, 53.6, 10.8, 10.3, 54.2, 'engine').m(4, 9.5, 54, 7, 9.9, 54.3, 'glow')


def turned_over(d):
    """The same part with its foot up."""
    high = 16 * d.s.size[1]
    for b in d.s.boxes: b[1], b[4] = round(high - b[4], 2), round(high - b[1], 2)
    d.s.join = [{'up': 'down', 'down': 'up'}.get(j, j) for j in d.s.join]
    return d


def great_nose():  # the round end of a great room, three cells wide and high
    d = dome((3, 3, 2), ['back'])
    d.body([(0, 0, 5.25, 12, 5.25), (5, 0, 5.25, 11.9, 5.2), (8.5, 0, 5.25, 11.2, 4.9), (11, 0, 5.25, 10, 4.3), (13, 0, 5.25, 8.2, 3.5), (14.4, 0, 5.25, 6, 2.5), (15.2, 0, 5.25, 4, 1.7)], 'hull', n=11, p=2.6)
    d.b(-2.2, 4, 15.1, 2.2, 6.5, 15.5, 'engine').b(-1.6, 4.4, 15.4, 1.6, 6.1, 15.8, 'trim')
    d.m(11.9, 5, 0.5, 12.06, 5.5, 5, 'trim')
    for z in (1, 4.4): d.b(-7, 10.4, z, 7, 10.56, z + 0.25, 'engine').b(-7, -0.02, z, 7, 0.1, z + 0.25, 'engine')
    for x in (3, 6.2): d.m(x, 6.4, 12.4 - 0.25 * x, x + 1.8, 7.4, 13.9 - 0.28 * x, 'glass')
    return d


def nose_cone():  # the round end of a room
    d = dome((1, 1, 1), ['back'])
    d.body([(0, 0, 1.75, 4, 1.75), (2.4, 0, 1.75, 3.95, 1.72), (4.2, 0, 1.75, 3.6, 1.6), (5.6, 0, 1.75, 3, 1.35), (6.6, 0, 1.75, 2.2, 1.05), (7.2, 0, 1.75, 1.5, 0.75)], 'hull', n=7, p=2.8)
    d.b(-0.9, 1.2, 7.1, 0.9, 2.3, 7.4, 'engine').b(-0.55, 1.4, 7.35, 0.55, 2.1, 7.6, 'trim').m(3.93, 1.6, 0.3, 4.04, 1.85, 2.3, 'trim')
    for z in (0.5, 2.2): d.b(-2, 3.44, z, 2, 3.54, z + 0.14, 'engine')
    return d


def parlour_brace():  # a hub with a padded arm to either side, and one up and one down
    d = Draw(SKINS['Parlour'], join=['left', 'right', 'up', 'down'])
    d.body([(2, 0, 1.75, 1.3, 0.9), (2.6, 0, 1.75, 1.7, 1.2), (5.4, 0, 1.75, 1.7, 1.2), (6, 0, 1.75, 1.3, 0.9)], 'hull', n=5)
    d.m(1.5, 1.2, 3.3, 3.6, 2.3, 4.7, 'engine').m(3.5, 0.5, 2.4, 3.98, 3, 5.6, 'hull').m(2.2, 1.05, 3.1, 2.7, 2.45, 4.9, 'trim')
    for y0, y1, p0, p1 in ((0.2, 0.7, 0, 0.3), (2.8, 3.3, 3.2, 3.5)): d.b(-0.9, y0, 3.2, 0.9, y1, 4.8, 'engine').b(-1.7, p0, 2.4, 1.7, p1, 5.6, 'hull')
    return d.b(-0.7, 1.3, 5.95, 0.7, 2.2, 6.1, 'trim').b(-0.7, 1.3, 1.9, 0.7, 2.2, 2.05, 'trim')


def lantern_nose():  # a smooth pebble: the cockpit's outline, all of it hull
    d = Draw(SKINS['Lantern'], join=['back'])
    d.loft([(0, -4, 4, 0.1, 3.5), (2.6, -3.95, 3.95, 0.1, 3.4), (4.8, -3.6, 3.6, 0.15, 3), (6.4, -3, 3, 0.25, 2.4), (7.4, -2.2, 2.2, 0.45, 1.7), (7.9, -1.5, 1.5, 0.6, 1.3)], SOFT_TOP, 'hull', 0.2)
    return d.m(3.93, 0.9, 0.2, 4.03, 1.1, 2.4, 'trim').b(-0.9, 0.7, 7.8, 0.9, 0.95, 8, 'glow').b(-2, 3.42, 0.6, 2, 3.52, 0.74, 'engine')


SHAPES = {'Iron bow foot': bow_foot, 'Iron bow top': lambda: turned_over(bow_foot()), 'Dome great nose': great_nose, 'Dome nose cone': nose_cone, 'Parlour brace': parlour_brace, 'Lantern nose': lantern_nose}


SERIES = {'Stilt gear 1': stilt_1, 'Anvil gear 1': anvil_1, 'Sandpiper gear 1': sandpiper_1, 'Pin gear 3': pin_3, 'Baffle 1': baffle(False), 'Baffle 2': baffle(True), 'Baffle 3': baffle(True), 'Hunch': hunch, 'Grounding mesh': grounding, 'Outrigger mount 1': outrigger_1, 'Outrigger mount 2': outrigger_2}


def part(name, design, class_, k):
    if name in SHAPES: return SHAPES[name]().s
    if name in SERIES: return SERIES[name](int(name.split()[-1]) - 1 if name[-1].isdigit() else 0).s
    if design == 'Seed reactor': return seed_reactor(0, 1)
    return None
