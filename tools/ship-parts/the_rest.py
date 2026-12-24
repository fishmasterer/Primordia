"""The parts that fit in no other file, each drawn by hand in its true size: the first landing gears, the small equipment, the great
bows and noses, the wide Mantis bridges, and the first Lanternwell reactors and Bellows drives. Of the Lanternwell, the first
Bellows, the Mantis bridges, the Parlour brace, the Lantern nose and the first Stilt and Anvil gears there was no model to measure:
they are drawn after the next mark of the same maker."""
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


def sandpiper_1(i):  # a tall ribbed pod on the flank, an arm out from its shoulder and one bent leg
    d = Draw(NOVA, join=['left', 'up'])
    d.b(-4, 0.35, 2.5, -3.75, 3.4, 5.5, 'engine')
    for z0, z1 in ((2.4, 3.5), (3.7, 4.3), (4.5, 5.6)): layers(d, [(0.4, 0.9, -3.9, -2.8), (0.9, 2.7, -3.9, -2.5), (2.7, 3.2, -3.9, -2.7), (3.2, 3.5, -3.9, -3.1)], z0, z1)
    d.b(-3.8, 0.5, 2.6, -2.7, 3.3, 5.4, 'engine').b(-2.62, 0.9, 3.7, -2.42, 1.2, 4.3, 'trim')
    for k in range(4): d.b(-2.6 + 0.55 * k, 2.55 - 0.2 * k, 3.2, -1.95 + 0.55 * k, 3.4 - 0.2 * k, 4.8, 'hull' if k in (1, 2) else 'engine')
    d.b(-0.5, 1.75, 3, 0.1, 2.7, 5, 'hull').b(0.05, 1.95, 3.4, 0.2, 2.45, 4.6, 'trim')
    d.b(-2.6, 0.9, 3.84, -1.9, 1.3, 4.16, 'engine').b(-2, 1.2, 3.84, -1.3, 1.6, 4.16, 'engine')
    return legs(d, shank(-1.6, 4))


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

def baffle_2(i):  # a round-cornered drum under a broad lid, and four little aerials on it
    d = Draw(('6E7A72', '3C8A62', '2C302E', 'A8F0B4'), join=['down'])
    for w, l in ((0.75, 1.05), (0.98, 0.9), (1.05, 0.7)): d.b(-w, 0.12, 4 - l, w, 0.82, 4 + l, 'hull')
    d.b(-0.85, 0, 3.15, 0.85, 0.12, 4.85, 'engine')
    for w, l in ((0.85, 1.14), (1.14, 0.85)): d.b(-w, 0.78, 4 - l, w, 0.9, 4 + l, 'trim').b(-w + 0.15, 0.9, 4 - l + 0.15, w - 0.15, 0.99, 4 + l - 0.15, 'hull')
    d.m(1.03, 0.52, 3.6, 1.07, 0.62, 4.4, 'glow', BURN).b(-0.4, 0.52, 2.93, 0.4, 0.62, 2.97, 'glow', BURN).b(-0.4, 0.52, 5.03, 0.4, 0.62, 5.07, 'glow', BURN)
    for x, z, w, h in ((0, 3.4, 0.26, 0.24), (0, 4.6, 0.26, 0.14), (0.6, 4, 0.2, 0.14), (-0.6, 4, 0.2, 0.14)): d.b(x - w, 0.98, z - w, x + w, 0.99 + h, z + w, 'engine').b(x - 0.04, 0.99 + h, z - 0.04, x + 0.04, 1.28 + h, z + 0.04, 'trim')
    return d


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


def chaff(i, n):  # seed heads in a rack, ready to fly
    s = Shape(['down'], None, ('E6E0CC', 'B8483A', '4C463E', 'FFD88A'))
    s.add(2, 0, 2, 14, 2, 14, 'engine')
    for x in (2.6, 6.4, 10.2):
        for z in (2.6, 6.4, 10.2): s.add(x, 2, z, x + 3.2, 5.5, z + 3.2, 'hull').add(x + 0.5, 5.5, z + 0.5, x + 2.7, 6.6, z + 2.7, 'trim').add(x + 1.2, 6.6, z + 1.2, x + 2, 7.4, z + 2, 'engine')
    return s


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


# ---- the wide Mantis bridges: the cockpit's pebble, three cells across --------------------------------------------------------------

def mantis_bridge(i, long_):
    d, e = cab('Lantern', (3, 1, long_), ['back', 'down'], (1, 0, long_ - 1)), 8 * long_
    soft = [(0, 0.45, 0, 0), (0.45, 0.65, 0.3, 0.3), (0.65, 0.8, 0.9, 0.9), (0.8, 0.91, 1.7, 1.7), (0.91, 1, 3, 3)]
    d.loft([(0, -12, 12, 0.3, 3.5), (e - 9, -11.9, 11.9, 0.3, 3.5), (e - 6, -11, 11, 0.3, 3.3)], soft, 'hull', 0.3)
    d.loft([(e - 6, -11, 11, 0.3, 1.8), (e - 3, -9.2, 9.2, 0.3, 1.6), (e - 1, -7.2, 7.2, 0.35, 1.3), (e, -5.6, 5.6, 0.45, 1)], PLAIN, 'hull', 0.35)
    screen(d, [(e - 6, 9.6, 3.25), (e - 3.4, 7.8, 2.75), (e - 1.4, 6.2, 1.95), (e - 0.5, 5.2, 1.5)], 1.3, (e - 5.9, e - 3.4))
    for x in (1.9, 5): slant(d, (x, 3.25, e - 5.8), (x * 0.72, 1.7, e - 1), 8, 0.07, 'engine')
    d.loft([(0, -10.5, 10.5, 0, 0.3), (e - 5, -9.6, 9.6, 0, 0.3), (e - 1, -6, 6, 0.05, 0.35)], PLAIN, 'engine', 0.6).b(-4.6, 0.5, e - 0.1, 4.6, 0.72, e + 0.12, 'glow')
    d.m(11.93, 0.5, 0.3, 12.04, 0.7, e - 9, 'trim')
    for z in range(1, e - 9, 3): d.m(11.93, 1.3, z, 12.03, 2.1, z + 1.6, 'glass')
    for x in (3.2, 6.8): d.m(x, 3.42, 0.6, x + 1.6, 3.54, e - 10, 'engine')
    d.m(8.6, 3.2, 0.5, 9.2, 3.45, 2.2, 'engine')
    return d.tally(i, 3.5, 1.6).done()


def tokamak(i):  # a ring of plasma in a glass gallery, held in ten coils, about a bright column
    d = Draw(('EFEDE6', 'D8A43C', '4A505A', '9ADCFF'), join=['front', 'back', 'up', 'down'])
    wheel(d, 3.5, 0.95, 2.55, 'glass'); wheel(d, 3.2, 0.6, 0.95, 'hull'); wheel(d, 3.2, 2.55, 2.9, 'hull'); wheel(d, 1.05, 0.3, 3.3, 'core', BURN); wheel(d, 3.62, 1.6, 1.9, 'trim')
    for k in range(10):
        t = math.pi * (k + 0.5) / 5; c, s = math.cos(t), math.sin(t)
        for r in (1.5, 2.1, 2.7): x, z = r * c, 4 + r * s; d.b(x - 0.32, 2.85, z - 0.32, x + 0.32, 3.2, z + 0.32, 'trim').b(x - 0.32, 0.3, z - 0.32, x + 0.32, 0.65, z + 0.32, 'trim')
        x, z = 3.4 * c, 4 + 3.4 * s; d.b(x - 0.34, 0.55, z - 0.34, x + 0.34, 2.95, z + 0.34, 'trim')
    for y in (0, 3.3): d.m(1.2, y, 3.6, 3.9, y + 0.2, 4.4, 'hull').b(-0.4, y, 0.1, 0.4, y + 0.2, 3, 'hull').b(-0.4, y, 5, 0.4, y + 0.2, 7.9, 'hull').m(3.2, y, 0.15, 3.85, y + 0.2, 0.8, 'hull').m(3.2, y, 7.2, 3.85, y + 0.2, 7.85, 'hull')
    for z in (0.2, 7.5): d.m(3.3, 0.1, z, 3.65, 3.4, z + 0.3, 'engine').b(-3.3, 3.32, z + 0.05, 3.3, 3.46, z + 0.25, 'engine').b(-3.3, 0.04, z + 0.05, 3.3, 0.18, z + 0.25, 'engine')
    d.b(-0.5, 0.9, 0.02, 0.5, 2.6, 0.6, 'engine').b(-0.5, 0.9, 7.4, 0.5, 2.6, 7.98, 'engine')
    return d.tally(i, 3.5, 5.6)


def alpha(i):  # the next one's round hub and halves, with less about it: one clamp a flank and no lid of girders
    d = Draw(RELADYNE, join=['front', 'back', 'down'])
    block(d, 0.9, 2.7, 0.3, 3.2, 3, 7.2, 0.7); ribs(d, 1, 2.5, 0.35, 3.1, 3, 7, 2, 0.7); block(d, 0.9, 2.6, 0.45, 3, 1, 2.6, 0.7, 'engine')
    disc(d, 1.75, 1.15, 7, 7.6); disc(d, 1.75, 0.7, 7.6, 7.95, 'engine'); disc(d, 1.75, 1.15, 0.3, 0.9); core(d, 1.75, 0.7, 1, 7)
    for y in (0, 3.25): d.b(-0.5, y, 0.4, 0.5, y + 0.25, 7.4, 'hull').b(-2.2, y, 4.6, 2.2, y + 0.25, 5.6, 'hull').b(-1.8, y, 0.5, 1.8, y + 0.25, 1, 'hull')
    d.m(2.6, 1.3, 1, 3.1, 2.2, 6.9, 'engine').m(3.1, 0.7, 4.2, 3.5, 2.8, 6, 'hull').m(3.1, 1.45, 1.2, 3.5, 2.05, 4.2, 'trim')
    return d.tally(i, 3.5, 5)


def harrier(i):  # a low armoured back over three nozzles, two below and one above, between two long claws
    d = Draw(('B4BAC0', 'E0A030', '363C44', '9ADCFF'), (1, 1, 2))
    d.loft([(5, -3, 3, 0.4, 3.3), (13, -3, 3, 0.4, 3.3), (15.9, -2.4, 2.4, 0.7, 2.9)], [(0, 0.3, 0.3, 0.3), (0.3, 0.7, 0, 0), (0.7, 1, 0.9, 0.9)], 'hull').b(-2.7, 0.6, 3.6, 2.7, 3, 5, 'engine')
    d.loft([(3.4, -1.3, 1.3, 2.4, 3.5), (12, -1.3, 1.3, 2.4, 3.5), (14.6, -0.8, 0.8, 2.4, 3)], [(0, 0.7, 0, 0), (0.7, 1, 0.3, 0.3)], 'trim')
    for s in (-1, 1): d.loft([(0, *sorted((s * 3.2, s * 3.5)), 1.3, 2.1), (3, *sorted((s * 3.1, s * 3.9)), 0.8, 2.5), (11, *sorted((s * 2.9, s * 3.98)), 0.6, 2.7), (14, *sorted((s * 2.9, s * 3.4)), 1, 2.2)], [(0, 1, 0, 0)], 'trim', 0.35)
    for z in (6.4, 8.6, 10.8): d.m(1.5, 3, z, 2.2, 3.36, z + 1.2, 'engine').m(3.9, 1.2, z, 4, 2, z + 1.4, 'engine')
    for z in (6, 9, 12): d.b(-3.02, 0.36, z, 3.02, 0.6, z + 0.3, 'engine')
    for x, y, w in ((-1.55, 1.05, 0.95), (1.55, 1.05, 0.95), (0, 2.5, 0.95)): d.b(x - 0.65, y - 0.65, 2, x + 0.65, y + 0.65, 3.8, 'engine').bell(x, y, w, z=2, deep=2, rim='trim')
    d.b(-2.3, 1.3, 15.88, 2.3, 2, 16, 'engine').tally(i, 3.5, 6)
    d.engine(['front', 'left', 'right'])
    return d


SERIES = {'Stilt gear 1': stilt_1, 'Anvil gear 1': anvil_1, 'Sandpiper gear 1': sandpiper_1, 'Pin gear 3': pin_3, 'Baffle 2': baffle_2, 'Grounding mesh': grounding, 'Outrigger mount 1': outrigger_1}


def part(name, design, class_, k):
    if name in SHAPES: return SHAPES[name]().s
    if name in SERIES: return SERIES[name](int(name.split()[-1]) - 1 if name[-1].isdigit() else 0).s
    if design == 'Lanternwell reactor': return tokamak(k).s
    if (design, class_) == ('Bellows drive', 'A'): return alpha(k).s
    if design == 'Harrier engine': return harrier(k).s
    if design == 'Chaff pods': return chaff(0, 1)
    if design == 'Seed reactor': return seed_reactor(0, 1)
    if design == 'Mantis bridge': return mantis_bridge(k, 3)
    if design == 'Mantis command bridge': return mantis_bridge(k, 2)
    return None
