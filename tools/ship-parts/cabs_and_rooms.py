"""Cockpits, bridges, rooms and docking collars, drawn in metres to the outline, size and joining sides of the ones they answer to.
Some cockpits are taller or wider than the cells they fill: what bulges out goes when another part is put there."""
from drives import disc, slant
from iron_and_dome import PLAIN
from kit import ALL, SKINS
from metres import Draw
from stores import tank

ENDS = ['back', 'down']


def cab(maker, size=(1, 1, 1), join=ENDS, heart=None): return Draw(SKINS[maker], size, join, 'front', heart=heart, over=True)


def screen(d, line, deep, bars=(), rails=True, step=0.3):
    """A windscreen down a slope: line is (z, half width, top) from back to front, deep how thick the glass is; a frame down either edge and a bar across at each of bars."""
    at = lambda z: next(tuple(a[k] + (b[k] - a[k]) * (z - a[0]) / (b[0] - a[0]) for k in (1, 2)) for a, b in zip(line, line[1:]) if a[0] <= z <= b[0])
    d.loft([(z, -w, w, t - deep, t) for z, w, t in line], PLAIN, 'glass', step)
    if rails:
        for s in (-1, 1): d.loft([(z, *sorted((s * (w - 0.08), s * (w + 0.1))), t - deep, t + 0.08) for z, w, t in line], PLAIN, 'engine', step)
    for z in bars:
        w, t = at(z)
        d.b(-w, t - deep, z - 0.07, w, t + 0.08, z + 0.07, 'engine')
    return d


# ---- cockpits: one cell wide ---------------------------------------------------------------------------------------------

def finch(i):  # a tall wedge of glass between two fat round pods
    d = cab('Dome')
    d.body([(0, 2.4, 1.7, 1.6, 1.7), (4.6, 2.4, 1.65, 1.6, 1.65), (6, 2.2, 1.5, 1.45, 1.5), (6.9, 1.9, 1.3, 1.2, 1.25), (7.4, 1.7, 1.15, 0.85, 0.9)], 'hull', n=7, sides=(1, -1))
    d.b(-2.4, 0, 0, 2.4, 2.4, 6.2, 'hull').m(1.4, 0, 0, 3.7, 0.5, 5.8, 'hull')
    d.body([(0, 2.1, 3.5, 0.75, 0.7), (3, 2.1, 3.4, 0.7, 0.62), (4.3, 1.9, 3.3, 0.4, 0.4)], 'hull', n=5, sides=(1, -1)).m(2, 3.2, 4.2, 2.3, 3.5, 5, 'engine')
    d.loft([(0, -1.55, 1.55, 2, 5.4), (2.3, -1.5, 1.5, 2, 5.4)], [(0, 0.8, 0, 0), (0.8, 0.93, 0.2, 0.2), (0.93, 1, 0.5, 0.5)], 'hull')
    d.loft([(2.3, -1.6, 1.6, 1.4, 4.2), (4.6, -1.6, 1.6, 1.2, 3), (6.6, -1.45, 1.45, 0.8, 1.7), (7.4, -1.1, 1.1, 0.7, 1)], PLAIN, 'hull', 0.35)
    screen(d, [(2.3, 1.3, 5.3), (4.6, 1.5, 4.1), (6.4, 1.4, 2.75), (7.75, 0.8, 1.35)], 1.2, (2.4, 3.8, 5.2, 6.5))
    d.b(-0.05, 4.5, 2.5, 0.05, 4.62, 4.3, 'engine').b(-0.75, 0.45, 7.3, 0.75, 0.95, 7.75, 'engine').m(1.55, 0.85, 7.3, 1.95, 1.25, 7.5, 'glow')
    d.m(3.85, 1, 1, 4.02, 1.25, 4.4, 'trim').m(1.5, 4.5, 0.4, 1.62, 4.75, 2.1, 'trim')
    return d.tally(i, 5.38, 0.5).done()


def curlew_blunt(i):  # tubes along its shoulders, a broad low windscreen and two teeth under its nose
    d = cab('Parlour', (1, 1, 2), ['back', 'left', 'right', 'down'], (0, 0, 1))
    d.loft([(0, -2.7, 2.7, 0.3, 3.7), (3.4, -2.8, 2.8, 0.3, 3.8), (7.4, -3, 3, 0.2, 3.9), (10.4, -3.2, 3.2, 0.2, 3.3)], [(0, 0.8, 0, 0), (0.8, 1, 0.5, 0.5)], 'hull')
    tank(d, 3.25, 3.75, 0.72, 0, 7.4, 'hull', (1, -1)); tank(d, 0, 3.55, 1.3, 0, 8, 'hull', (1,), 7); tank(d, 3.2, 0.75, 0.68, 0, 4, 'hull', (1, -1)); disc(d, 1.75, 1.6, 0, 0.1)
    for z in (0.5, 1.5, 2.5): d.m(2.7, 1.5, z, 3.6, 3, z + 0.75, 'engine')
    d.m(2.8, 0, 3.4, 3.98, 2.9, 10, 'hull')
    for s in (-1, 1): d.loft([(10, *sorted((s * 2, s * 3.98)), 0, 2.4), (11.6, *sorted((s * 2, s * 3.5)), 0.15, 1.7), (13, *sorted((s * 1.6, s * 2.6)), 0.7, 1.4)], PLAIN, 'hull')
    d.m(3.9, 0.35, 3.8, 4.04, 1.6, 9.6, 'trim').loft([(10.4, -3, 3, 0.25, 2.2), (12.6, -2.6, 2.6, 0.7, 1.5), (13.5, -2, 2, 0.95, 1.3)], PLAIN, 'hull')
    screen(d, [(9.4, 3.1, 3.75), (11.4, 2.9, 3.3), (12.6, 2.4, 2.6), (13.5, 1.8, 1.7)], 0.9, (9.5, 11.4, 12.6)); slant(d, (3.2, 2.5, 7.8), (3.2, 3.3, 9.4), 4, 0.07, 'engine')
    for x in (-0.95, 0.95): d.b(x - 0.05, 2.4, 11.4, x + 0.05, 3.4, 12.4, 'engine')
    d.m(3, 2.55, 7.7, 3.35, 3.35, 9.4, 'glass').b(-2, 0.85, 13.3, 2, 1.1, 13.7, 'engine').m(0.45, 0.75, 13.5, 0.85, 1.05, 14.2, 'engine').m(2.1, 1.05, 13.1, 2.35, 1.3, 13.4, 'glow')
    return d.tally(i, 4.78, 1.2).done()


def curlew_long(i):  # swelling flanks, and a ladder of windows down a steep nose, in a roll cage
    d = cab('Parlour', (1, 1, 2), ['back', 'left', 'right', 'down'], (0, 0, 0))
    disc(d, 1.75, 1.75, 0, 1.2)
    for y in (0.6, 3): d.body([(0, 1.5, y, 0.5, 0.45), (2, 1.75, y, 0.62, 0.55), (4, 2, y, 0.5, 0.45)], 'hull', n=4, sides=(1, -1))
    d.body([(1, 1.3, 1.8, 0.9, 1.5), (3, 1.7, 1.85, 1.25, 1.85), (6, 1.75, 1.8, 1.25, 1.75), (8.4, 1.5, 1.5, 1, 1.25), (10.4, 1.1, 1.2, 0.7, 0.8)], 'hull', n=7, sides=(1, -1))
    d.loft([(1, -1.2, 1.2, 0, 3.7), (3, -1.3, 1.3, 0, 4.1), (5.6, -1.2, 1.2, 0, 4), (8, -1.1, 1.1, 0.05, 2.4), (11.4, -1.3, 1.3, 0.35, 1.3), (12.8, -1.05, 1.05, 0.6, 1)], PLAIN, 'hull', 0.35)
    screen(d, [(5.6, 0.95, 4.1), (8.6, 0.95, 3.15), (11.4, 1.15, 2.15), (12.6, 1, 1.35)], 0.95, (5.7, 7, 8.2, 9.4, 10.6, 11.6))
    for z0, y0, z1, y1 in ((5.6, 4.35, 11.2, 2.45),): slant(d, (1.05, y0, z0), (1.15, y1, z1), 12, 0.07, 'trim')
    slant(d, (1.15, 1, 8.8), (1.15, 2.3, 10.6), 6, 0.08, 'engine'); d.m(1.02, 1.3, 10.6, 1.32, 1.95, 11.8, 'glass')
    d.b(-1.15, 0.45, 12.6, 1.15, 0.75, 13, 'engine').m(0.6, 0.8, 12.8, 0.9, 1, 13, 'glow').m(2.85, 1.7, 3.8, 3.05, 2.3, 4.6, 'trim')
    d.loft([(2.8, -1.4, 1.4, -0.35, 0.1), (4, -1.4, 1.4, -1.1, 0.1), (6.8, -1.3, 1.3, -1.1, 0.1), (8.4, -1.1, 1.1, -0.4, 0.2)], PLAIN, 'engine', 0.4)  # a guard under its belly
    for z in (4.2, 5.4, 6.6): d.m(1.3, -1.2, z, 1.6, -0.2, z + 0.15, 'trim')
    return d.tally(i, 4.14, 3.6).done()


def kestrel(i):  # broad shoulders behind, a long narrow neck rising over them, and a blunt slit-eyed nose
    d = cab('Iron', (1, 1, 2), ['back', 'up', 'down'], (0, 0, 1))
    disc(d, 1.75, 1.7, 0, 0.12, 'engine')
    d.loft([(0, -4, 4, 0.1, 3.1), (2.7, -4, 4, 0.1, 3.1), (4.4, -3.2, 3.2, 0.1, 3), (6.4, -2.3, 2.3, 0, 2.8)], [(0, 0.2, 1.1, 1.1), (0.2, 0.66, 0, 0), (0.66, 0.84, 0.7, 0.7), (0.84, 1, 1.5, 1.5)], 'hull')
    d.loft([(0, -2.1, 2.1, 2.6, 5.4), (5, -2.1, 2.1, 2.6, 5.4), (8, -1.85, 1.85, 2, 5.1), (9.2, -1.75, 1.75, 1.8, 4.95)], [(0, 0.55, 0, 0), (0.55, 0.85, 0.1, 0.1), (0.85, 1, 0.45, 0.45)], 'hull')
    d.loft([(6.4, -2, 2, -0.1, 2.6), (11.4, -1.85, 1.85, 0.35, 2.1), (13.3, -1.7, 1.7, 0.9, 1.7)], [(0, 0.35, 0.5, 0.5), (0.35, 1, 0, 0)], 'hull')
    d.loft([(0, -1.2, 1.2, -0.7, 0.2), (3.8, -1.2, 1.2, -0.7, 0.2), (6, -1.1, 1.1, -0.15, 0.2)], PLAIN, 'engine')
    screen(d, [(9.2, 1.6, 4.85), (11.4, 1.5, 4.7), (13.5, 1.35, 4)], 2.6, (9.3, 11.4)); d.b(-1.4, 1.5, 11.4, 1.4, 2, 13.5, 'hull')
    for s in (-1, 1): d.loft([(8.6, *sorted((s * 0.65, s * 1.25)), 4.8, 5.05), (11.6, *sorted((s * 0.8, s * 1.4)), 4.6, 5.05), (12.8, *sorted((s * 0.9, s * 1.35)), 4.2, 4.5)], PLAIN, 'hull', 0.3)
    d.b(-0.05, 1.9, 13.35, 0.05, 4, 13.55, 'engine').b(-1.45, 3.95, 13.1, 1.45, 4.15, 13.6, 'hull').b(-1.6, 1.35, 13.2, 1.6, 1.65, 13.65, 'trim').m(1.2, 1.1, 13.2, 1.55, 1.3, 13.4, 'glow')
    d.m(2, 3.3, 1, 2.35, 3.55, 9, 'engine').m(1.95, 2.4, 6.2, 2.15, 2.65, 11.2, 'trim').m(3.7, 0.7, 2.1, 4.03, 2.4, 2.45, 'engine').m(3.95, 1.2, 0.4, 4.05, 2, 1.8, 'trim')
    for z in (0.5, 2.9): d.m(1.5, 5.1, z, 1.75, 5.25, z + 1.6, 'engine')
    return d.tally(i, 5.38, 4).done()


def mantis(i):  # a smooth pebble, flat below, the glass flush in its brow
    d = cab('Lantern', join=['back'])
    d.loft([(0, -4, 4, 0.3, 3.5), (3, -3.95, 3.95, 0.3, 3.4), (4.6, -3.8, 3.8, 0.3, 3.2)], SOFT_TOP, 'hull', 0.2)
    d.loft([(4.6, -3.8, 3.8, 0.3, 1.9), (6.6, -3.45, 3.45, 0.3, 1.7), (8.2, -2.9, 2.9, 0.3, 1.45), (9.1, -2.2, 2.2, 0.35, 1.1), (9.5, -1.5, 1.5, 0.4, 0.8)], [(0, 1, 0, 0)], 'hull', 0.25)
    d.loft([(4.6, -3.7, 3.7, 1.9, 3.2), (6.6, -3.3, 3.3, 1.7, 2.8), (8.2, -2.6, 2.6, 1.45, 2.1), (9.1, -1.7, 1.7, 1.1, 1.45)], [(0, 0.5, 0.05, 0.05), (0.5, 0.8, 0.6, 0.6), (0.8, 1, 1.3, 1.3)], 'glass', 0.2)
    for x in (1.15,): d.loft([(4.6, x, x + 0.12, 2.6, 3.26), (6.6, x, x + 0.12, 2.3, 2.86), (8.2, x, x + 0.12, 1.6, 2.16), (9, x - 0.2, x, 1.2, 1.55)], PLAIN, 'engine', 0.2).loft([(4.6, -x - 0.12, -x, 2.6, 3.26), (6.6, -x - 0.12, -x, 2.3, 2.86), (8.2, -x - 0.12, -x, 1.6, 2.16), (9, -x, -x + 0.2, 1.2, 1.55)], PLAIN, 'engine', 0.2)
    d.loft([(0, -3.5, 3.5, 0, 0.3), (7, -3.1, 3.1, 0, 0.3), (8.8, -2.2, 2.2, 0.05, 0.35)], PLAIN, 'engine').b(-0.9, 0.35, 9.4, 0.9, 0.6, 9.58, 'glow')
    for z in (0.4, 1): d.m(2.6, 3.2, z, 3, 3.4, z + 0.35, 'engine')
    return d.m(3.93, 0.5, 0.2, 4.03, 0.7, 4.4, 'trim').m(3.93, 1.3, 0.5, 4.03, 2.1, 1.2, 'engine').tally(i, 3.5, 1.6).done()


SOFT_TOP = [(0, 0.45, 0, 0), (0.45, 0.65, 0.12, 0.12), (0.65, 0.8, 0.4, 0.4), (0.8, 0.91, 0.85, 0.85), (0.91, 1, 1.6, 1.6)]


def puffin(i):  # long and low, with creased flanks and a chiselled bow
    d = cab('Works', (1, 1, 2), ['back', 'left', 'right', 'up', 'down'], (0, 0, 1))
    d.loft([(0, -3.7, 3.7, 0.2, 3.5), (1.5, -3.7, 3.7, 0.2, 3.5), (1.6, -4, 4, 0.2, 3.5), (8, -3.95, 3.95, 0.2, 3.5), (11.6, -3.7, 3.7, 0.3, 3.35)], [(0, 0.14, 0.9, 0.9), (0.14, 0.3, 0.2, 0.2), (0.3, 0.72, 0, 0), (0.72, 0.88, 0.5, 0.5), (0.88, 1, 1.2, 1.2)], 'hull')
    d.loft([(11.6, -3.7, 3.7, 0.3, 1.75), (14, -3.2, 3.2, 0.45, 1.6), (16, -2.3, 2.3, 0.8, 1.4)], [(0, 0.35, 0.6, 0.6), (0.35, 1, 0, 0)], 'hull', 0.35)
    screen(d, [(11.6, 2.9, 3.4), (13.6, 2.7, 3.15), (14.8, 2.4, 2.6), (15.8, 2, 1.75)], 1.5, (11.7, 13.6, 14.8)); d.b(-1, 2.95, 13.7, -0.9, 3.25, 14.7, 'engine').b(0.9, 2.95, 13.7, 1, 3.25, 14.7, 'engine')
    for y in (0.5, 1.5, 2.6): d.m(3.3, y, 0.02, 3.98, y + 0.5, 1.4, 'engine')
    for z in (2.4, 5.2, 8): d.m(2.9, 3.3, z, 3.2, 3.55, z + 1.2, 'engine')
    d.m(3.75, 1.1, 11, 3.95, 1.45, 12.2, 'glow').m(1.5, 0, 9.4, 2.7, 0.3, 12.6, 'engine').b(-0.8, 0.05, 4, 0.8, 0.25, 5.2, 'engine').m(3.94, 1.6, 2.4, 4.05, 1.85, 9.6, 'trim')
    d.b(-2.2, 1.05, 15.9, 2.2, 1.25, 16.05, 'trim').b(-1.2, 3.46, 4.2, 1.2, 3.55, 6.4, 'engine')
    return d.tally(i, 3.52, 8.4).done()


# ---- bridges -------------------------------------------------------------------------------------------------------------

def kestrel_bridge(i):  # a broad flat head on a neck one cell wide, ringed with slit windows
    d = cab('Iron', (1, 1, 2), ['back', 'up', 'down'], (0, 0, 1))
    disc(d, 1.75, 1.7, 0, 0.12, 'engine'); d.b(-4, 0.2, 0, 4, 3.3, 1.3, 'hull').m(3.5, 0.6, 0.1, 4.05, 1.4, 1, 'engine').m(3.5, 2, 0.1, 4.05, 2.8, 1, 'engine')
    d.loft([(1.2, -4.6, 4.6, 0, 3.5), (5, -6.4, 6.4, 0, 3.5), (8, -6.45, 6.45, 0, 3.2)], [(0, 0.12, 2.6, 2.6), (0.12, 0.28, 1.1, 1.1), (0.28, 0.6, 0, 0), (0.6, 0.78, 1, 1), (0.78, 0.92, 2, 2), (0.92, 1, 3, 3)], 'hull')
    d.loft([(8, -6.2, 6.2, 0, 3), (11, -5.6, 5.6, 0.1, 2.7), (13.4, -4.8, 4.8, 0.35, 2.4), (15, -3.6, 3.6, 0.7, 2.1)], [(0, 0.3, 0.9, 0.9), (0.3, 0.68, 0.08, 0.08), (0.68, 0.84, 1, 1), (0.84, 1, 2.2, 2.2)], 'hull', 0.35)
    d.b(-3.4, 1.1, 14.6, 3.4, 1.75, 15.1, 'glass')
    for s in (-1, 1): d.loft([(11, *sorted((s * 5.2, s * 5.66)), 1.05, 1.75), (13.4, *sorted((s * 4.4, s * 4.86)), 1.1, 1.75), (14.7, *sorted((s * 3.3, s * 3.95)), 1.1, 1.75)], PLAIN, 'glass', 0.3)
    for x in (0.0, 1.35, 2.7): d.m(x, 1.05, 14.9, x + 0.12, 1.8, 15.16, 'engine')
    for x, z in ((0.15, 12.2), (1.5, 12.2), (2.7, 11.6)): d.m(x, 2.2, z, x + 1, 2.72, z + 1.5, 'glass').m(x - 0.08, 2.2, z + 1.5, x + 1.08, 2.7, z + 1.62, 'engine')
    d.loft([(4.6, -4.2, 4.2, 3, 3.6), (5.4, -4.2, 4.2, 3, 3.6)], PLAIN, 'engine').m(4.6, 2.4, 5, 5.2, 2.75, 9.4, 'engine').m(6.35, 1.1, 5.4, 6.55, 1.9, 7.6, 'trim')
    return d.m(3.4, 0.75, 14.7, 3.8, 1, 15, 'glow').tally(i, 3.5, 2.6).done()


def curlew_bridge(i):  # three cells wide and two high: a cut gem, eight-sided behind and drawn to a flat edge
    d = cab('Parlour', (3, 2, 2), ENDS, (1, 1, 0))
    gem = [(0, 0.14, 3, 3), (0.14, 0.3, 1.9, 1.9), (0.3, 0.43, 0.8, 0.8), (0.43, 0.57, 0, 0), (0.57, 0.7, 0.8, 0.8), (0.7, 0.86, 1.9, 1.9), (0.86, 1, 3, 3)]
    d.loft([(0, -12, 12, 0, 7), (5.3, -11.2, 11.2, 0.45, 6.6)], gem, 'hull', 0.35)
    d.loft([(5.3, -11, 11, 0.45, 5.2), (9.5, -7.4, 7.4, 1.6, 4.2), (13.1, -4.2, 4.2, 2.6, 3.4)], [(0, 0.2, 2, 2), (0.2, 0.4, 0.8, 0.8), (0.4, 0.8, 0, 0), (0.8, 1, 0.7, 0.7)], 'hull', 0.5)
    screen(d, [(5.3, 6.6, 6.55), (9.5, 5, 5.3), (13, 3.4, 4.05)], 1.5, (5.4, 8, 10.6))
    for x in (1.4,): slant(d, (x, 6.45, 5.5), (x * 0.7, 4.2, 12.6), 14, 0.08, 'engine')
    for s in (-1, 1): d.loft([(5.3, *sorted((s * 6.9, s * 8.6)), 4.8, 6), (9.5, *sorted((s * 5.2, s * 6.4)), 4, 4.9), (12, *sorted((s * 3.9, s * 4.8)), 3.3, 3.9)], PLAIN, 'glass', 0.45)
    d.b(-4.1, 2.8, 12.8, 4.1, 3.5, 13.65, 'engine').b(-3.4, 3.05, 13.5, 3.4, 3.25, 13.72, 'glow').m(3.7, 2.7, 12.6, 4.5, 3.7, 13.4, 'trim')
    for y in (0.7, 5.6): d.m(9.8, y, 0.6, 10.7, y + 0.7, 1.7, 'trim')
    d.m(11.5, 3.2, 0.6, 12.05, 3.8, 4.8, 'trim').b(-5, 6.95, 0.8, 5, 7.08, 1, 'trim').b(-5, 6.9, 4, 5, 7.02, 4.2, 'trim')
    return d.tally(i, 7, 2.2).done()


def rails(d, x, y0, y1, z0, z1, n):  # a rail along a roof that falls a little to the bow
    for s in (-1, 1): d.loft([(z0, *sorted((s * (x - 0.12), s * (x + 0.12))), y0 - 0.2, y0 + 0.18), (z1, *sorted((s * (x - 0.12), s * (x + 0.12))), y1 - 0.2, y1 + 0.18)], PLAIN, 'engine', 0.2)
    for k in range(n): z = z0 + (z1 - z0) * (k + 0.5) / n; d.m(x - 0.25, y0 - 0.1, z, x + 0.25, y0 + 0.2, z + 0.3, 'trim')
    return d


def puffin_bridge(i):  # a deep hull under a visor; the last ones twice as wide, with a jutting middle
    if i < 2:  # one cell wide, its visor standing out on either side
        d, w = cab('Works', (1, 1, 2), ['back', 'up', 'down'], (0, 0, 1)), 5
        d.b(-3.8, 0, 0.4, 3.8, 2.8, 6.3, 'hull').loft([(6.2, -4.7, 4.7, 0, 2.8), (11, -4.7, 4.7, 0, 2.8), (13.4, -3.9, 3.9, 0.1, 2.8)], [(0, 0.12, 0.6, 0.6), (0.12, 1, 0, 0)], 'hull')
        d.loft([(0, -4.4, 4.4, 2.8, 4.9), (2.2, -4.75, 4.75, 2.8, 4.9), (10.4, -4.75, 4.75, 2.8, 4.7), (13, -4.3, 4.3, 2.8, 4.5)], [(0, 0.75, 0, 0), (0.75, 1, 0.6, 0.6)], 'hull')
        for k in range(6): d.b(-3.7 + 0.12 * k, 0.35 + 0.4 * k, 13.3, 3.7 - 0.12 * k, 0.75 + 0.4 * k, 13.6 + 0.24 * k, 'hull' if k < 3 else 'glass')
        d.b(-4, 2.75, 13, 4, 3, 15, 'engine').b(-3.9, 3, 12.9, 3.9, 4.1, 14.8, 'glass').b(-4.1, 4.1, 12.9, 4.1, 4.5, 15.1, 'hull').m(3.75, 2.9, 14.4, 4.1, 4.2, 15, 'hull').m(1.7, 2.9, 14.6, 1.9, 4.2, 15, 'engine')
        for s in (0, 1): slant(d, (4.6 - 0.12 * s, 3.1, 9 + 1.9 * s), (4.6 - 0.1 * s, 4.2, 9.9 + 1.9 * s), 4, 0.12, 'glow')
        for z in (0.9, 2.6, 4.3): d.m(3.78, 0.3, z, 3.95, 2.6, z + 0.2, 'engine')
        d.b(-2, 0, 13.3, 2, 0.3, 14.2, 'trim').m(4.3, 3, 0, 4.9, 3.6, 2, 'engine'); rails(d, 2.3, 4.95, 4.55, 0, 14.8, 4)
        return d.tally(i, 4.92, 3).done()
    d = cab('Works', (2, 1, 2), ['back', 'up', 'down'], (0, 0, 1))
    d.b(-6.8, 0, 0.4, 6.8, 2.6, 5.7, 'hull').loft([(5.6, -7.6, 7.6, 0, 2.6), (12.4, -7.4, 7.4, 0, 2.6)], [(0, 0.12, 0.6, 0.6), (0.12, 1, 0, 0)], 'hull')
    d.loft([(0, -7.2, 7.2, 2.6, 4.6), (2.2, -8, 8, 2.6, 4.6), (9, -8, 8, 2.6, 4.45), (13.6, -7.6, 7.6, 2.6, 4)], [(0, 0.75, 0, 0), (0.75, 1, 0.6, 0.6)], 'hull', 0.35)
    for k in range(4): d.m(4.6, 0.3 + 0.55 * k, 12.4, 7.2, 0.85 + 0.55 * k, 12.6 + 0.3 * k, 'hull' if k != 2 else 'glass')
    d.loft([(12.4, -5.2, 5.2, 0.1, 2.6), (14.4, -4.3, 4.3, 0.1, 2.6)], PLAIN, 'hull')
    for k in range(5): d.b(-4.2, 0.4 + 0.44 * k, 14.3, 4.2, 0.84 + 0.44 * k, 15.1 + 0.2 * k, 'hull' if k < 1 else 'glass')
    d.loft([(13.5, -5.6, 5.6, 2.6, 4), (16, -4.1, 4.1, 2.6, 3.8)], [(0, 0.15, 0, 0), (0.75, 1, 0, 0)], 'hull').loft([(13.5, -5.4, 5.4, 2.8, 3.65), (15.9, -4, 4, 2.8, 3.65)], PLAIN, 'glass')
    for x in (0.0, 2): d.m(x, 0.5, 15.2, x + 0.14, 2.7, 16, 'engine').m(x, 2.7, 15.8, x + 0.14, 3.7, 16, 'engine')
    for s in (0, 1): slant(d, (7.95, 2.9, 8 + 1.8 * s), (7.9, 3.9, 8.9 + 1.8 * s), 4, 0.12, 'glow')
    d.b(-4, 0, 14.4, 4, 0.35, 15.7, 'trim').m(7.2, 2.8, 0, 7.9, 3.4, 2.2, 'engine').m(6.78, 0.3, 1, 6.95, 2.4, 1.2, 'engine').m(6.78, 0.3, 4.4, 6.95, 2.4, 4.6, 'engine')
    for x in (2.6,): d.m(x - 1, 4.5, 3.4, x + 0.6, 4.72, 5.6, 'engine')
    rails(d, 5.4, 4.6, 4.05, 0, 13.6, 4)
    return d.tally(i, 4.6, 8, 0).done()


def finch_bridge(i):  # a boxy wheelhouse on a narrower keel, its great windows leaning out over the bow
    d = cab('Dome'); d.b(-2.6, 0, 0, 2.6, 0.65, 6.6, 'engine').m(2.55, 0.1, 0.8, 2.75, 0.5, 5.6, 'trim')
    d.loft([(0, -4, 4, 0.65, 3.5), (3, -4, 4, 0.65, 3.5), (3.6, -3.7, 3.7, 0.65, 3.5)], [(0, 0.85, 0, 0), (0.85, 1, 0.25, 0.25)], 'hull')
    d.loft([(3.6, -3.6, 3.6, 0.65, 1.1), (7.9, -2.6, 2.6, 0.65, 1.1)], PLAIN, 'hull').loft([(3.6, -3.7, 3.7, 2.95, 3.5), (9.5, -2.75, 2.75, 2.95, 3.5)], [(0, 0.6, 0, 0), (0.6, 1, 0.2, 0.2)], 'hull')
    for k in range(4): y = 1.1 + 0.47 * k; d.loft([(3.6, -3.45, 3.45, y, y + 0.47), (8 + 0.3 * k, -2.5, 2.5, y, y + 0.47)], PLAIN, 'glass', 0.3)
    for k in range(4):
        y = 1.1 + 0.47 * k
        for x in (0.75, 2.35): d.m(x, y, 7.95 + 0.3 * k, x + 0.14, y + 0.47, 8.1 + 0.3 * k, 'engine')
    for z, w in ((5, 3.2), (6.4, 2.9)): d.m(w - 0.05, 1.05, z, w + 0.1, 3, z + 0.18, 'hull')
    d.loft([(3.1, -4.02, 4.02, 0.6, 0.8), (8.1, -2.75, 2.75, 0.6, 0.8)], PLAIN, 'trim').m(3.96, 1.2, 0.3, 4.06, 2.7, 1.3, 'engine').m(3.96, 1.3, 1.9, 4.06, 2.6, 2.8, 'glass')
    d.m(1.35, 3.45, 0.2, 1.6, 3.62, 6, 'engine').m(1.7, 3.45, 1.5, 2.6, 3.6, 2.4, 'engine').m(1.1, 3.6, 5.4, 1.2, 3.8, 7.8, 'trim').m(2.1, 0.75, 7.9, 2.45, 1, 8.1, 'glow')
    for z in (4.9, 5.8, 6.7): d.b(-0.9, 3.44, z, 0.9, 3.56, z + 0.65, 'glass')
    return d.tally(i, 3.5, 3.6).done()


def heron_bridge(i):  # a long faceted boat, four cells from stern to bow: a flat roof, a cut bow all of glass, and a pod on an arm either side
    d = Draw(('EAEAE4', '8C2C28', '30343C', '78DCFF'), (3, 2, 4), ENDS, 'front', heart=(1, 1, 3), over=True)
    sides = [(0, 0.12, 0.9, 0.9), (0.12, 0.3, 0.25, 0.25), (0.3, 0.82, 0, 0), (0.82, 0.92, 0.35, 0.35), (0.92, 1, 0.9, 0.9)]
    d.loft([(0, -4.4, 4.4, 1.6, 6.9), (1.5, -4.6, 4.6, 0.9, 6.95), (8, -4.8, 4.8, 0.5, 6.95), (13, -6.4, 6.4, 0.3, 6.95), (20, -6.4, 6.4, 0.3, 6.95)], sides, 'hull', 0.5)
    d.loft([(20, -6.4, 6.4, 0.3, 4.3), (26, -5.7, 5.7, 1, 4.3), (32, -4, 4, 3, 4.2)], [(0, 0.35, 0.6, 0.6), (0.35, 1, 0, 0)], 'hull', 0.45)
    # the roof runs on between its red cheeks to the windscreen; under them the flanks are all window
    d.loft([(20, -4.2, 4.2, 5.6, 6.95), (25.4, -3.4, 3.4, 5.6, 6.9)], PLAIN, 'hull', 0.35).loft([(20, -6.3, 6.3, 4.3, 5.7), (26, -5.6, 5.6, 4.3, 5.7), (31.7, -4, 4, 4.2, 5.4)], PLAIN, 'glass', 0.4)
    for s in (-1, 1):
        d.loft([(17, *sorted((s * 4.6, s * 6.2)), 6.5, 7), (20, *sorted((s * 4.2, s * 6.35)), 5.7, 6.95), (25, *sorted((s * 3.4, s * 5.75)), 5.7, 6.8), (29, *sorted((s * 3.6, s * 4.85)), 5.4, 6.1), (32, *sorted((s * 3.4, s * 4.05)), 5.3, 5.6)], PLAIN, 'trim', 0.4)
        for z, w in ((22, 6.2), (24.5, 5.85), (27, 5.4), (29.5, 4.7)): d.b(*sorted((s * (w - 0.35), s * (w + 0.02)))[:1], 4.3, z, sorted((s * (w - 0.35), s * (w + 0.02)))[1], 5.75, z + 0.18, 'hull')
    screen(d, [(25.4, 3.4, 6.95), (28.6, 3.5, 6.35), (32, 3.5, 5.5)], 1, (25.5, 27.7, 29.9), step=0.25)
    for x in (-1.2, 1.2): slant(d, (x, 6.98, 25.5), (x * 1.3, 5.55, 31.9), 9, 0.08, 'hull', both=False)
    d.b(-4, 4.2, 31.7, 4, 5.45, 32, 'glass').b(-4.1, 4.05, 31.7, 4.1, 4.25, 32.06, 'hull').b(-4.1, 5.4, 31.6, 4.1, 5.56, 32.06, 'hull')
    for x in (-2.7, -0.9, 0.9, 2.7): d.b(x - 0.07, 4.2, 31.75, x + 0.07, 5.45, 32.05, 'hull')
    # the roof: red bands aft, two grilles at the stern, a hatch and plates
    for s in (-1, 1): d.b(*[sorted((s * 1.9, s * 4))[0], 6.9, 3.4], sorted((s * 1.9, s * 4))[1], 7.06, 11.5, 'trim').b(sorted((s * 2.6, s * 4))[0], 6.9, 0.6, sorted((s * 2.6, s * 4))[1], 7.04, 2.6, 'engine')
    d.b(-1.3, 6.9, 4.4, 1.3, 7.03, 9.6, 'engine').b(-0.9, 7, 7.4, 0.9, 7.08, 9.2, 'hull').b(-1.1, 6.9, 17.2, 1.1, 7.04, 19.4, 'engine').b(-0.6, 7, 17.7, 0.6, 7.08, 18.9, 'hull').m(2.2, 6.9, 12.6, 4.6, 7.03, 15, 'hull').b(-2.2, 6.9, 13.8, 1.6, 7, 14, 'engine')
    # a pod either side on an arm, and a thin lamp housing over it
    d.m(4.6, 3.6, 4.6, 9, 5, 8.4, 'hull').m(4.7, 4.9, 1.2, 6, 6, 6.6, 'hull')
    d.body([(2.6, 9.6, 3.2, 1.3, 1.6), (3.4, 9.6, 3.2, 1.75, 2.1), (8.6, 9.6, 3.2, 1.75, 2.1), (9.6, 9.6, 3.2, 1.3, 1.6)], 'hull', n=6, sides=(1, -1)).m(8.7, 2.3, 9.5, 10.5, 4.1, 9.75, 'engine').m(8.7, 2.3, 2.5, 10.5, 4.1, 2.7, 'engine').m(11.2, 2.4, 4, 11.4, 4, 8, 'engine')
    d.b(-3.4, 2.4, -0.08, 3.4, 5.6, 0.1, 'engine').m(6.36, 3, 13.6, 6.46, 3.3, 19.6, 'engine').m(3.2, 3.3, 31.2, 3.7, 3.7, 31.6, 'glow')
    return d.tally(i, 6.95, 11.9).done()


COCKPITS = {'Heron bridge': heron_bridge, 'Finch cockpit': finch, 'Curlew cockpit': lambda i: curlew_blunt(i) if i < 2 else curlew_long(i), 'Kestrel cockpit': kestrel, 'Mantis cockpit': mantis, 'Puffin cockpit': puffin,
            'Kestrel bridge': kestrel_bridge, 'Curlew bridge': curlew_bridge, 'Puffin bridge': puffin_bridge, 'Finch bridge': finch_bridge}


# ---- rooms: whole cells, joined on every side; each maker's walls repeat with every cell ------------------------------------

def cells(n): return [8 * k + 4 for k in range(n)]


def across(n): return [8 * k + 4 - 4 * n for k in range(n)]


def hatches(d, wide, long_, mat='engine', y=3.42, half=0.65):
    for x in across(wide):
        for z in cells(long_): d.b(x - half, y, z - half, x + half, 3.53, z + half, mat)
    return d


def iron_room(d, w, wide, long_):  # eight-sided, clamped at its ends, with braces along its flanks
    end = 8 * long_
    d.loft([(0, -w + 0.7, w - 0.7, 0.1, 3.4), (1, -w + 0.2, w - 0.2, 0, 3.5), (end - 1, -w + 0.2, w - 0.2, 0, 3.5), (end, -w + 0.7, w - 0.7, 0.1, 3.4)], [(0, 0.12, 1.4, 1.4), (0.12, 0.25, 0.6, 0.6), (0.25, 0.75, 0, 0), (0.75, 0.88, 0.6, 0.6), (0.88, 1, 1.4, 1.4)], 'hull')
    for z in (0, end - 0.6): d.m(w - 0.9, 0.9, z, w, 2.6, z + 0.6, 'hull').m(w - 0.25, 1.4, z + 0.05, w + 0.03, 2.1, z + 0.55, 'engine')
    for z in cells(long_): d.m(w - 0.3, 0.75, z - 0.7, w - 0.08, 2.75, z + 0.7, 'engine').m(w - 0.2, 1.3, z - 0.35, w - 0.05, 2.3, z + 0.35, 'glow')
    for z in range(8, end, 8): slant(d, (w - 0.18, 0.9, z - 2.6), (w - 0.18, 2.6, z + 2.6), 8, 0.08, 'engine'); slant(d, (w - 0.18, 2.6, z - 2.6), (w - 0.18, 0.9, z + 2.6), 8, 0.08, 'engine')
    for x in across(wide):
        for s in (-1.35, 1.35): d.b(x + s - 0.06, 3.4, 0.4, x + s + 0.06, 3.54, end - 0.4, 'engine')
        for z in (-0.02, end - 0.04): d.b(x - 1.1, 0.5, z, x + 1.1, 3, z + 0.06, 'engine')
        d.b(x - 0.5, 3.4, 1, x + 0.5, 3.56, 1.5, 'trim')


def works_room(d, w, wide, long_):  # a flat tube with a lip round either end, and a framed door in every cell of its flanks
    end = 8 * long_; tube = [(0, 0.08, 1.2, 1.2), (0.08, 0.22, 0.5, 0.5), (0.22, 0.4, 0.1, 0.1), (0.4, 0.6, 0, 0), (0.6, 0.78, 0.1, 0.1), (0.78, 0.92, 0.5, 0.5), (0.92, 1, 1.2, 1.2)]
    d.loft([(0, -w + 0.45, w - 0.45, 0.15, 3.35), (0.5, -w + 0.2, w - 0.2, 0, 3.5), (end - 0.5, -w + 0.2, w - 0.2, 0, 3.5), (end, -w + 0.45, w - 0.45, 0.15, 3.35)], tube, 'hull')
    for z in cells(long_):
        d.m(w - 0.25, 0.35, z - 1, w + 0.02, 0.6, z + 1, 'engine').m(w - 0.25, 2.9, z - 1, w + 0.02, 3.15, z + 1, 'engine').m(w - 0.25, 0.6, z - 1, w + 0.02, 2.9, z - 0.7, 'engine').m(w - 0.25, 0.6, z + 0.7, w + 0.02, 2.9, z + 1, 'engine').m(w - 0.3, 0.6, z - 0.7, w - 0.1, 2.9, z + 0.7, 'glass')
        for s in (-2.9, 1.7): d.m(w - 0.22, 1.1, z + s, w - 0.1, 1.25, z + s + 1.2, 'trim').m(w - 0.22, 2.25, z + s, w - 0.1, 2.4, z + s + 1.2, 'engine')
    for z in (1, end - 1.25): d.m(w - 0.3, 0.7, z, w - 0.02, 2.8, z + 0.25, 'trim')
    for x in across(wide):
        for z in (-0.02, end - 0.04): d.b(x - 1, 0.4, z, x + 1, 2.8, z + 0.06, 'engine').b(x - 0.7, 2.8, z, x + 0.7, 3.1, z + 0.06, 'engine')
    hatches(d, wide, long_)


def dome_room(d, w, wide, long_):  # soft pods with a tube along each edge, and a squared door bulging from every cell
    end = 8 * long_
    d.loft([(0, -w + 1.3, w - 1.3, 0.3, 3.2), (0.8, -w + 0.7, w - 0.7, 0.1, 3.4), (end - 0.8, -w + 0.7, w - 0.7, 0.1, 3.4), (end, -w + 1.3, w - 1.3, 0.3, 3.2)], [(0, 0.12, 0.7, 0.7), (0.12, 0.88, 0, 0), (0.88, 1, 0.7, 0.7)], 'hull')
    for z in cells(long_):
        d.m(w - 0.9, 0.35, z - 3.2, w - 0.35, 3.1, z - 1.4, 'hull').m(w - 0.9, 0.35, z + 1.4, w - 0.35, 3.1, z + 3.2, 'hull').m(w - 0.9, 0.2, z - 1.3, w, 3.3, z + 1.3, 'hull').m(w - 0.12, 0.6, z - 0.9, w + 0.03, 2.9, z + 0.9, 'engine')
        for s in (-2.6, 2): d.m(w - 0.4, 1.4, z + s, w - 0.28, 2.1, z + s + 0.6, 'glow')
    for y in (0.55, 2.95):
        d.m(w - 1.5, y - 0.4, 0, w - 0.7, y + 0.4, end, 'hull').m(w - 1.35, y - 0.5, 0.2, w - 0.85, y + 0.5, end - 0.2, 'hull')
        for z in (0.5, end - 0.8): d.m(w - 1.6, y - 0.46, z, w - 0.62, y + 0.46, z + 0.3, 'trim')
    for x in across(wide): disc(d, 1.75, 1.65, 0, 0.05, 'engine') if wide == 1 else d.b(x - 1.4, 0.4, 0, x + 1.4, 3.1, 0.05, 'engine')
    for x in across(wide): d.b(x - 1.4, 0.7, end - 0.05, x + 1.4, 2.8, end, 'engine')
    hatches(d, wide, long_)


def parlour_room(d, w, wide, long_):  # a slim oval, its ends caught by brass clasps
    end = 8 * long_; oval = [(0, 0.08, 1.8, 1.8), (0.08, 0.2, 0.9, 0.9), (0.2, 0.36, 0.3, 0.3), (0.36, 0.64, 0, 0), (0.64, 0.8, 0.3, 0.3), (0.8, 0.92, 0.9, 0.9), (0.92, 1, 1.8, 1.8)]
    d.loft([(0, -w + 0.3, w - 0.3, 0.05, 3.45), (0.7, -w + 0.05, w - 0.05, 0, 3.5), (end - 0.7, -w + 0.05, w - 0.05, 0, 3.5), (end, -w + 0.3, w - 0.3, 0.05, 3.45)], oval, 'hull')
    for z in (0, end - 0.9):
        for y in (0.55, 2.55): d.m(w - 0.75, y, z, w, y + 0.4, z + 0.9, 'trim')
        d.m(w - 0.4, 1.35, z + 0.1, w + 0.02, 2.15, z + 0.8, 'engine')
    for z in cells(long_): d.m(w - 0.12, 1.2, z - 2.2, w + 0.03, 2.3, z + 2.2, 'glass').m(w - 0.12, 1.08, z - 2.3, w + 0.05, 1.2, z + 2.3, 'trim').m(w - 0.12, 2.3, z - 2.3, w + 0.05, 2.42, z + 2.3, 'trim')
    for x in across(wide):
        for z in cells(long_): d.b(x - 1.1, 3.44, z - 0.9, x + 1.1, 3.53, z - 0.8, 'trim').b(x - 1.1, 3.44, z + 0.8, x + 1.1, 3.53, z + 0.9, 'trim').b(x - 0.5, 3.42, z - 0.5, x + 0.5, 3.52, z + 0.5, 'engine')
        for z in (-0.02, end - 0.04): d.b(x - 1.1, 0.5, z, x + 1.1, 3, z + 0.06, 'engine')


def lantern_room(d, w, wide, long_):  # flat-topped, with grooves along the roof and lit panes let into straight walls
    end = 8 * long_
    d.loft([(0, -w + 0.25, w - 0.25, 0, 3.5), (0.5, -w + 0.05, w - 0.05, 0, 3.5), (end - 0.5, -w + 0.05, w - 0.05, 0, 3.5), (end, -w + 0.25, w - 0.25, 0, 3.5)], [(0, 0.1, 0.35, 0.35), (0.1, 0.9, 0, 0), (0.9, 1, 0.35, 0.35)], 'hull')
    for z in cells(long_):
        d.m(w - 0.1, 0.5, z - 1.7, w + 0.04, 2.95, z + 1.7, 'trim').m(w - 0.1, 0.8, z - 1.3, w + 0.06, 2.65, z + 1.3, 'glow').m(w - 0.1, 0.5, z - 0.1, w + 0.08, 2.95, z + 0.1, 'engine')
        for s in (-3.4, 2.4): d.m(w - 0.5, 3.2, z + s, w - 0.02, 3.52, z + s + 1, 'engine')
    for x in across(wide):
        for s in (-2.2, -0.75, 0.75, 2.2): d.b(x + s - 0.05, 3.42, 0.5, x + s + 0.05, 3.53, end - 0.5, 'engine')
        for z in (0, end - 0.05): d.b(x - 1.6, 0.6, z, x + 1.6, 2.9, z + 0.05, 'engine')


MAKERS = {'Iron': iron_room, 'Works': works_room, 'Dome': dome_room, 'Parlour': parlour_room, 'Lantern': lantern_room}


def room(maker, wide, long_):
    d = Draw(SKINS[maker], (wide, 1, long_), ALL)
    MAKERS[maker](d, 4.0 * wide, wide, long_)
    return d.s


# ---- collars -------------------------------------------------------------------------------------------------------------

LIT = {'do': 'glow', 'on': 'collar', 'from': 0.5, 'to': 1}


def out(axis, by): return {'do': 'slide', 'on': 'collar', 'axis': axis, 'to': by}


def crown(d, half, y0, y1, wall, move):  # the ring that rises to meet the other ship
    d.m(half - wall, y0, 4 - half, half, y1, 4 + half, 'trim', move)
    for z in (4 - half, 4 + half - wall): d.b(-half + wall, y0, z, half - wall, y1, z + wall, 'trim', move)
    return d.b(-half + wall, y0, 4 - half + wall, half - wall, y0 + 0.1, 4 + half - wall, 'glow', LIT)


def handclasp():  # a round-shouldered white room with a square well in its roof
    d = Draw(('E8E8E2', '5AA0A0', '464A54', '78FFE0'), (1, 1, 1), ['down', 'left', 'right', 'front', 'back'], 'up')
    d.loft([(0, -2.6, 2.6, 0.3, 3), (1, -3.4, 3.4, 0, 3), (7, -3.4, 3.4, 0, 3), (8, -2.6, 2.6, 0.3, 3)], [(0, 0.12, 0.6, 0.6), (0.12, 0.88, 0, 0), (0.88, 1, 0.6, 0.6)], 'hull')
    d.m(3.2, 0.35, 2.7, 4, 2.9, 5.3, 'hull').m(3.9, 0.7, 3.1, 4.03, 2.6, 4.9, 'engine').b(-1.5, 0.4, 0, 1.5, 2.9, 0.05, 'engine').b(-1.5, 0.4, 7.95, 1.5, 2.9, 8, 'engine')
    for z in (1, 7): d.m(2.3, 0.2, z - 0.45, 3.3, 2.9, z + 0.45, 'hull').m(2.3, 1.2, z - 0.5, 3.36, 1.5, z + 0.5, 'trim')
    d.b(-2.3, 2.9, 1.7, 2.3, 3.2, 2.3, 'hull').b(-2.3, 2.9, 5.7, 2.3, 3.2, 6.3, 'hull').m(1.7, 2.9, 2.3, 2.3, 3.2, 5.7, 'hull')
    return crown(d, 1.7, 2.95, 3.45, 0.35, out('y', 2)).s


def slim():  # a slab little more than a metre thick, cut away under both ends
    d = Draw(('F0F0EC', '8AB0C0', '5A606A', 'A0E8FF'), (1, 1, 1), ['down'], 'up')
    d.loft([(0, -1.5, 1.5, 0.7, 1.05), (1.7, -2.2, 2.2, 0, 1.05), (6.3, -2.2, 2.2, 0, 1.05), (8, -1.5, 1.5, 0.7, 1.05)], PLAIN, 'hull', 0.25)
    d.m(2.15, 0.35, 2, 2.27, 0.6, 6, 'engine').b(-1.3, 1, 0.5, 1.3, 1.1, 0.65, 'engine').b(-1.3, 1, 7.35, 1.3, 1.1, 7.5, 'engine')
    slant(d, (1.9, 1.06, 1.6), (1.2, 1.06, 2.6), 4, 0.06, 'engine'); slant(d, (1.2, 1.06, 5.4), (1.9, 1.06, 6.4), 4, 0.06, 'engine')
    return crown(d, 1.45, 1.05, 1.3, 0.25, out('y', 1.5)).s


def ring_out(d, x0, x1, y, r, wall, move):  # the same on the right flank
    d.b(x0, y - r, 4 - r, x1, y - r + wall, 4 + r, 'trim', move).b(x0, y + r - wall, 4 - r, x1, y + r, 4 + r, 'trim', move)
    for z in (4 - r, 4 + r - wall): d.b(x0, y - r + wall, z, x1, y + r - wall, z + wall, 'trim', move)
    return d.b(x0, y - r + wall, 4 - r + wall, x0 + 0.08, y + r - wall, 4 + r - wall, 'glow', LIT)


def crossing():  # a slim oval room, square on the side it opens, with the ring let into it
    d = Draw(('E2DCD0', 'B07A3A', '54483C', 'FFC870'), (1, 1, 1), ['down', 'left'], 'right')
    d.loft([(0, -3.8, 3.3, 0.05, 3.45), (0.6, -4, 3.4, 0, 3.5), (7.4, -4, 3.4, 0, 3.5), (8, -3.8, 3.3, 0.05, 3.45)], [(0, 0.1, 1.2, 0.1), (0.1, 0.25, 0.4, 0), (0.25, 0.75, 0, 0), (0.75, 0.9, 0.4, 0), (0.9, 1, 1.2, 0.1)], 'hull')
    d.b(3.3, 0.1, 0.1, 3.85, 3.4, 1.9, 'hull').b(3.3, 0.1, 6.1, 3.85, 3.4, 7.9, 'hull')
    for z in (0.7, 6.8):
        d.b(3.8, 1.1, z, 3.95, 2.4, z + 0.5, 'engine')
        for y in (0.4, 2.7): d.b(3.75, y, z - 0.2, 3.97, y + 0.35, z + 0.7, 'trim')
    d.b(-1.6, 3.44, 2, 0.8, 3.53, 2.1, 'engine').b(-1.6, 3.44, 5.9, 0.8, 3.53, 6, 'engine')
    return ring_out(d, 3.4, 3.8, 1.75, 1.6, 0.3, out('x', 2)).s


def crossing_hatch():  # the same ring on a roof: a low eight-sided skirt with a bolt block on each side
    d = Draw(('E2DCD0', 'B07A3A', '54483C', 'FFC870'), (1, 1, 1), ['down'], 'up')
    for y0, y1, r in ((0, 0.25, 2.65), (0.25, 0.5, 2.45), (0.5, 0.75, 2.25), (0.75, 1, 2.05)): d.m(0, y0, 4 - r, r * 0.6, y1, 4 + r, 'hull').m(0, y0, 4 - r * 0.6, r, y1, 4 + r * 0.6, 'hull').m(0, y0, 4 - r * 0.82, r * 0.82, y1, 4 + r * 0.82, 'hull')
    for z in (4 - 2.4, 4 + 1.8): d.b(-0.5, 0.2, z, 0.5, 0.9, z + 0.6, 'engine')
    d.m(1.8, 0.2, 3.5, 2.4, 0.9, 4.5, 'engine')
    return crown(d, 1.5, 0.98, 1.35, 0.3, out('y', 1.5)).s


def reach():  # a low rim round the way out, flat against the flank it is fixed to
    d = Draw(('E8E4F0', '7A6AC0', '4A4660', 'C0A8FF'), (1, 1, 1), ['left'], 'right')
    d.b(-4, 0.3, 1.7, -3.6, 3.2, 6.3, 'hull').b(-4, 0, 2.3, -3.6, 3.5, 5.7, 'hull')
    for z in (1.7, 6): d.b(-3.6, 0.7, z, -3, 2.8, z + 0.3, 'hull')
    for y in (0.05, 3.2): d.b(-3.6, y, 2.5, -3.2, y + 0.25, 5.5, 'hull')
    d.b(-3.65, 1.1, 1.5, -3.05, 2.4, 2, 'engine').b(-3.65, 0.35, 2, -3.3, 0.7, 2.4, 'engine').b(-3.65, 2.8, 5.6, -3.3, 3.15, 6, 'engine')
    return ring_out(d, -3.6, -3.15, 1.75, 1.35, 0.25, out('x', 3.5)).s


def anvil():  # a steel drum on its side between two square shoulders
    d = Draw(('B8BCC2', 'C8923A', '3C3F46', 'FFB04A'), (1, 1, 1), ['back', 'left'], 'right')
    for r_, a, b in ((1.74, -4, -2.6), (1.55, -2.6, -2.2), (1.74, -2.2, 0.2), (1.5, 0.2, 0.5), (1.65, 0.5, 1.1)):
        d.b(a, 1.75 - r_ * 0.4, 4 - r_ * 1.05, b, 1.75 + r_ * 0.4, 4 + r_ * 1.05, 'hull').b(a, 1.75 - r_ * 0.75, 4 - r_ * 0.8, b, 1.75 + r_ * 0.75, 4 + r_ * 0.8, 'hull').b(a, 1.75 - r_, 4 - r_ * 0.45, b, 1.75 + r_, 4 + r_ * 0.45, 'hull')
    for s in (-1, 1): a, b = sorted((4 + s * 1.5, 4 + s * 3.1)); d.b(-4, 1.05, a, 0.3, 2.35, b, 'hull').b(-3.8, 0.8, min(a, b) + 0.3, 0, 2.6, max(a, b) - 0.3, 'hull')
    d.b(-3.4, 1.4, 0.86, 0, 1.6, 0.95, 'engine').b(-3.4, 1.4, 7.05, 0, 1.6, 7.14, 'engine').b(-2, 3.4, 3.4, -0.4, 3.52, 4.6, 'engine').b(-4, 0.8, 0, -2.4, 2.7, 2.4, 'engine')
    return ring_out(d, 1.05, 1.45, 1.75, 1.3, 0.3, out('x', 1.5)).s


COLLARS = {'Handclasp collar': handclasp, 'Handclasp slim collar': slim, 'Crossing collar': crossing, 'Crossing hatch': crossing_hatch, 'Reach collar': reach, 'Anvil collar': anvil}


def cab_or_room(name, design, k):
    if design in COCKPITS: return COCKPITS[design](k)
    if name in COLLARS: return COLLARS[name]()
    return None
