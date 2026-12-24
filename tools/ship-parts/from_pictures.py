"""Parts that no model shows, drawn in metres from pictures of the ones they answer to. How long, wide and high each is was
measured against the builder's own grid of crosses in the picture. Where all there is to see is a small icon, it says so."""
import math
from drives import SPOOL, core, slant
from iron_and_dome import PLAIN
from kit import SKINS
from metres import Draw
from stores import wheel

ENDS = ['front', 'back', 'down']
CAGE = ('9CA0A4', '7A2A28', '262C34', 'A8DCFF')
PALE = ('E8EAEA', '8C2C28', '50565E', '9ADCFF')


# ---- star drives ----------------------------------------------------------------------------------------------------------

def bank(d, x0, x1, y0, y1, z0, z1):
    """One dark block of a drive's works, its lit glass on the outer cheek."""
    d.m(x0, y0, z0, x1, y1 - 0.5, z1, 'engine').m(x0, y1 - 0.5, z0 + 0.06, x1 - 0.4, y1, z1 - 0.06, 'engine')
    d.m(x1, y1 - 1.35, z0 + 0.35, x1 + 0.06, y1 - 0.6, z1 - 0.35, 'glow', SPOOL).m(x0 + 0.3, y1, z0 + 0.3, x1 - 0.7, y1 + 0.05, z0 + 0.45, 'glow', SPOOL)
    return d


def bellows(i):  # an open cage: girders crossing over two rows of dark blocks, a great ringed disc at either end
    d = Draw(CAGE)
    d.b(-3.4, 0.1, 0.5, 3.4, 0.7, 7.5, 'engine')
    for k in range(3): bank(d, 0.35, 2.6, 0.7, 2.75, 0.95 + 2.1 * k, 2.85 + 2.1 * k)
    core(d, 1.5, 0.32, 0.9, 7.1)
    for x in (3.55,):  # its corner posts, and the plate behind each disc
        for z in (0.1, 7.45): d.m(x, 0, z, x + 0.4, 3.35, z + 0.45, 'engine').m(x + 0.4, 0.5, z + 0.12, x + 0.45, 0.9, z + 0.3, 'glow').m(x + 0.4, 2.3, z + 0.12, x + 0.45, 2.7, z + 0.3, 'glow')
    for z0, z1, out in ((0.12, 0.42, 0), (7.58, 7.88, 1)):
        d.b(-2.5, 0.2, z0, 2.5, 1.5, z1, 'engine').m(2.5, 0.2, z0, 3.5, 0.6, z1, 'hull').m(2.7, 1.2, z0, 3.5, 1.5, z1, 'hull').m(2.5, 1.5, z0, 2.8, 2.5, z1, 'engine')
        at = lambda r, a, b, mat, *how: d.b(-r * 0.92, 1.72 - r * 0.4, a, r * 0.92, 1.72 + r * 0.4, b, mat, *how).b(-r * 0.72, 1.72 - r * 0.72, a, r * 0.72, 1.72 + r * 0.72, b, mat, *how).b(-r * 0.4, 1.72 - r * 0.92, a, r * 0.4, 1.72 + r * 0.92, b, mat, *how)
        lay = (lambda a, b: (7.72 + a, 7.72 + b)) if out else (lambda a, b: (0.28 - b, 0.28 - a))
        at(1.75, *lay(0, 0.1), 'engine'); at(1.42, *lay(0.1, 0.17), 'glow', SPOOL); at(1.2, *lay(0.17, 0.22), 'hull'); at(0.62, *lay(0.22, 0.26), 'engine'); at(0.3, *lay(0.26, 0.28), 'glow', SPOOL)
        if not out:  # the after one is a plate full of holes
            for k in range(12):
                t = math.pi * k / 6; x, y = 0.9 * math.cos(t), 1.72 + 0.9 * math.sin(t); d.b(x - 0.1, y - 0.1, 0.02, x + 0.1, y + 0.1, 0.07, 'engine')
    # the roof: a six-sided frame about the middle, an arm out to each corner, and a red clamp down either flank
    for a, b in (((0.0, 3.36, 2.1), (1.7, 3.36, 2.9)), ((1.7, 3.36, 2.9), (1.7, 3.36, 5.1)), ((1.7, 3.36, 5.1), (0.0, 3.36, 5.9)), ((0.5, 3.36, 2), (3.6, 3.36, 0.35)), ((0.5, 3.36, 6), (3.6, 3.36, 7.65))):
        slant(d, a, b, 7, 0.14)
    for z in (1.75, 5.65): d.b(-0.6, 3.22, z, 0.6, 3.5, z + 0.6, 'hull')
    d.m(3.4, 3.22, 0.3, 3.7, 3.45, 2.6, 'hull').m(3.4, 3.22, 5.4, 3.7, 3.45, 7.7, 'hull')
    d.m(1.6, 3.2, 3.5, 3.9, 3.46, 4.5, 'trim').m(2.6, 3.2, 2.9, 3.9, 3.4, 5.1, 'trim').m(3.7, 2.5, 3, 4, 3.3, 5, 'engine')
    for z in (3.15, 3.75, 4.35): d.m(3.9, 2.7, z, 4.03, 3.15, z + 0.4, 'hull')
    # the flanks: steps either side of a six-sided badge
    d.m(3.6, 0.2, 2.75, 3.85, 2.4, 5.25, 'engine').m(3.85, 0.65, 3.3, 3.95, 1.95, 4.7, 'hull').m(3.95, 0.9, 3.65, 4.02, 1.7, 4.35, 'engine').m(3.85, 0.1, 3.4, 3.98, 0.5, 4.6, 'trim')
    for y in (0.35, 1.15, 1.95):
        for z0, z1 in ((0.6, 2.9), (5.1, 7.4)): d.m(3.45, y, z0, 3.95, y + 0.2, z1, 'hull').m(3.45, y + 0.2, z0 + 0.9, 3.7, y + 0.6, z1 - 0.9, 'hull')
    return d.tally(i, 3.5, 6.35)


def trough(i):  # an open trough: slotted walls with red rails in them, three pairs of dark blocks, and a riveted frame across the stern
    d = Draw(('30363E', 'B03A2C', '1E242C', '9AD0FF'))
    d.b(-2.7, 0.15, 0.6, 2.7, 0.7, 5.6, 'hull')
    for k in range(3): bank(d, 0.45, 2.55, 0.7, 3.0, 0.9 + 1.6 * k, 2.3 + 1.6 * k)
    core(d, 1.4, 0.36, 0.8, 5.6)
    for y0, y1 in ((0, 0.95), (2.1, 3.3)): d.m(3.35, y0, 0.3, 3.9, y1, 7.95, 'hull').m(3.9, y0 + 0.2, 0.7, 3.98, y1 - 0.2, 7.6, 'engine')
    d.m(3.35, 3.3, 0.9, 3.8, 3.5, 6.6, 'hull').m(3.35, 0.9, 7.3, 3.8, 2.2, 7.9, 'hull').m(3.4, 0.9, 0.3, 3.8, 2.2, 0.9, 'hull')
    d.m(3.6, 1.4, 0.9, 3.7, 1.52, 7.4, 'trim').m(3.3, 2.6, 5.7, 3.36, 2.7, 7.8, 'trim').m(3.3, 1.9, 5.7, 3.36, 2, 7.8, 'trim')
    for k in range(4): d.m(3.96, 0.35, 1.2 + 1.6 * k, 4.02, 0.6, 2.2 + 1.6 * k, 'glow').m(3.96, 2.4, 1 + 1.7 * k, 4.02, 2.95, 2.3 + 1.7 * k, 'hull')
    # the frame across the stern: a six-sided plate on two crossed girders, and a hoop's arms coming in over the blocks
    d.b(-3.7, 0, 0.05, 3.7, 0.4, 0.45, 'hull').b(-3.7, 3, 0.05, 3.7, 3.4, 0.45, 'hull').m(3.3, 0.3, 0.05, 3.7, 3.1, 0.45, 'hull').b(-0.95, 0.1, 0, 0.95, 3.4, 0.5, 'hull').b(-1.35, 0.8, 0, 1.35, 2.7, 0.5, 'hull')
    slant(d, (1.1, 1.75, 0.25), (3.4, 0.3, 0.25), 6, 0.16); slant(d, (1.1, 1.75, 0.25), (3.4, 3.1, 0.25), 6, 0.16)
    for x, y in ((0.0, 0.35), (0.0, 3.05), (0.95, 1.1), (0.95, 2.4), (2.4, 0.95), (2.4, 2.5), (3.45, 0.35), (3.45, 3.05)): d.m(x if x else 0, y - 0.13, 0, x + 0.15, y + 0.13, 0.04, 'glow')
    slant(d, (0.3, 3.35, 0.4), (3.4, 3.4, 1.9), 7, 0.13); d.b(-0.2, 3.3, 0.1, 0.2, 3.5, 1.4, 'hull')
    return d.tally(i, 3.5, 4.4)


# ---- the reactor -----------------------------------------------------------------------------------------------------------

def ribbed_ring(i):  # a fat ring in a cage of many thin ribs, on a short foot
    d = Draw(('EFEDE6', '7A7448', '3C4038', '9ADCFF'), join=['front', 'back', 'up', 'down'])
    d.b(-1.3, 0, 2.7, 1.3, 0.35, 5.3, 'engine').b(-2.4, 0, 3.5, 2.4, 0.2, 4.5, 'engine').b(-0.5, 0, 0.1, 0.5, 0.2, 7.9, 'engine'); wheel(d, 0.9, 0.35, 0.75, 'hull')
    for r, y0, y1 in ((2.6, 0.7, 1.05), (3.15, 1.05, 1.5), (3.35, 1.5, 2.3), (3.1, 2.3, 2.75), (2.5, 2.75, 3.05)): wheel(d, r, y0, y1, 'trim')
    wheel(d, 3.4, 1.8, 1.98, 'glow', {'do': 'glow', 'on': 'throttle', 'from': 0.55, 'to': 1})
    n = 22
    for k in range(n):  # each rib goes up round the outside and in over the top
        t = 2 * math.pi * (k + 0.5) / n; c, s = math.cos(t), math.sin(t)
        for r, y0, y1 in ((2.75, 0.65, 1.0), (3.3, 0.95, 1.5), (3.55, 1.45, 2.35), (3.25, 2.3, 2.8), (2.75, 2.7, 3.12), (2.3, 2.95, 3.28), (1.9, 3.0, 3.3), (1.5, 3.0, 3.3), (1.2, 3.0, 3.3)):
            x, z = r * c, 4 + r * s; w = 0.13 if r > 1.5 else 0.18; d.b(x - w, y0, z - w, x + w, y1, z + w, 'hull')
    wheel(d, 1.15, 3.0, 3.3, 'hull'); wheel(d, 0.6, 3.3, 3.5, 'engine')
    return d.tally(i, 0.22, 7.2)


# ---- engines ---------------------------------------------------------------------------------------------------------------

NOZZLES = ((-6.4, 3.3, 1.35), (-2.4, 3.1, 1.3), (0.9, 2.85, 0.8), (2.6, 2.7, 0.5))
def wedge(i):  # a thick wing of an engine: two cells high where it joins, and drawn down to a rounded edge twelve metres out
    d = Draw(PALE, (2, 2, 1))
    top, foot = lambda x: 6.7 - (x + 8) * 0.27, lambda x: 0.15 + (x + 8) * 0.135  # it leans in from above more than from below
    n = 24
    for k in range(n):
        x0, x1 = -8 + 11.6 * k / n, -8 + 11.6 * (k + 1) / n; m = (x0 + x1) / 2; a, b = round(foot(m), 2), round(top(m), 2)
        d.b(x0, a, 0.5, x1, b, 7.6, 'engine').b(x0, a, 7.6, x1, b - 0.35, 7.9, 'engine').b(x0, b - 0.35, 0.1, x1, b, 0.5, 'engine').b(x0, a, 0.1, x1, a + 0.35, 0.5, 'engine')
        if m > -6.9: d.b(x0, b, 1.5 if m > -4.4 or m < -5.6 else 2.2, x1, b + 0.1, 7.7, 'hull').b(x0, a - 0.08, 0.9, x1, a, 7.7, 'hull')  # the pale plate over it, short of its root and its after edge
    d.b(3.6, foot(3.6) + 0.2, 0.3, 4.1, top(3.6) - 0.2, 7.7, 'hull').b(4.1, foot(3.6) + 0.55, 0.5, 4.35, top(3.6) - 0.5, 7.5, 'hull')
    y = top(-2.9); d.b(-3.3, y - 0.1, 0.9, -2.5, y + 0.3, 7.9, 'hull').b(-3.15, y + 0.3, 0.9, -2.65, y + 0.45, 7.9, 'hull').b(-3.1, y - 0.05, 0.6, -2.7, y + 0.3, 0.9, 'engine')  # a pipe along its back
    for z, w in ((2.2, 0.42), (3.4, 0.26), (4.3, 0.26)): d.b(0.7 - w, top(0.7) + 0.02, z, 0.7 + w, top(0.7) + 0.2, z + 2 * w, 'engine')
    for x, y, w in NOZZLES: d.bell(x + 0.1, y, w, z=0.12, deep=0.95, rim='hull' if w > 1 else 'engine')
    for x, y in ((-7.4, 5.6), (-7.4, 0.9), (-4.4, 4.7), (-4.4, 1.5), (-0.5, 4.0), (-0.5, 1.8)): d.b(x - 0.22, y - 0.22, -0.15, x + 0.22, y + 0.22, 0.4, 'hull')
    for y in (2.6, 3.3): d.b(-4.9, y, 0.02, -3.8, y + 0.12, 0.3, 'glow')
    d.b(-8.02, 1, 2, -7.9, 6, 6, 'engine')
    return d.tally(i, top(-6) + 0.08, 5.6, -5.9)


def flat_box(i):  # seen only as a small icon: a square dark box, a pale lid in two slabs with a groove between them, and a row of nozzles in a pale frame
    d = Draw(PALE)
    d.b(-3.7, 0.35, 0.4, 3.7, 3, 7.8, 'engine').b(-3.3, 0.5, 7.8, 3.3, 2.8, 7.95, 'engine')
    d.b(-3.5, 3, 0.5, 0.9, 3.35, 7.7, 'hull').b(1.25, 2.95, 0.5, 3.75, 3.25, 7.7, 'hull').b(-2.9, 3.35, 4.6, -0.6, 3.45, 6.2, 'engine').b(-2.4, 3.35, 2, -1.2, 3.42, 3.6, 'engine')
    d.b(3.7, 2.6, 0.6, 3.95, 3.15, 7.6, 'hull').b(-3.95, 2.3, 0.2, -3.7, 3.3, 7.6, 'engine').m(3.7, 0.6, 1, 3.85, 2.2, 7, 'engine')
    for y0, y1 in ((0.1, 0.45), (2.7, 3.05)): d.b(-3.9, y0, 0.05, 3.9, y1, 0.45, 'hull')
    d.m(3.5, 0, 0.05, 3.95, 3.3, 0.5, 'hull').m(1.05, 0.4, 0.1, 1.3, 2.8, 0.45, 'hull')
    for x in (-2.35, 0, 2.35): d.bell(x, 1.58, 0.98, z=0.12, deep=0.8, rim='hull')
    return d.tally(i, 3.36, 6.7, -1.3)


# ---- bridges -----------------------------------------------------------------------------------------------------------------

EGG = [(0, 0.2, 0.5, 0.5), (0.2, 0.5, 0, 0), (0.5, 0.66, 0.25, 0.25), (0.66, 0.8, 0.75, 0.75), (0.8, 0.91, 1.35, 1.35), (0.91, 1, 2.1, 2.1)]
def pebble_bridge(i):  # one cell across: a long egg with two windows in its crown, one low on either cheek, and a dark band round its brow
    d = Draw(SKINS['Lantern'], (1, 1, 1), ['back', 'down'], 'front', heart=(0, 0, 0), over=True)
    line = [(0, 4, 4), (3.5, 4.1, 4), (5.6, 3.95, 3.7)]
    d.loft([(z, -w, w, 0.15, t) for z, w, t in line], EGG, 'hull', 0.2)
    d.loft([(5.6, -3.95, 3.95, 0.15, 1.7), (7.8, -3.6, 3.6, 0.15, 1.5), (9.4, -3, 3, 0.2, 1.25), (10.4, -2.35, 2.35, 0.3, 1.05), (10.9, -1.7, 1.7, 0.4, 0.9)], [(0, 0.3, 0.4, 0.4), (0.3, 1, 0, 0)], 'hull', 0.25)
    d.loft([(5.6, -3.9, 3.9, 1.7, 3.7), (7.8, -3.45, 3.45, 1.5, 3.05), (9.4, -2.7, 2.7, 1.25, 2.15), (10.4, -1.9, 1.9, 1.05, 1.4)], [(0, 0.4, 0, 0), (0.4, 0.7, 0.45, 0.45), (0.7, 0.88, 1, 1), (0.88, 1, 1.6, 1.6)], 'glass', 0.2)
    d.loft([(5.45, -2.1, 2.1, 3.5, 3.78), (6, -2, 2, 3.4, 3.65)], PLAIN, 'hull')
    slant(d, (1.25, 3.7, 5.9), (1.5, 2.75, 8.3), 6, 0.07); slant(d, (3.55, 1.75, 6.9), (2.45, 2.95, 6.9), 5, 0.08)
    d.m(0.35, 3.95, 3.1, 2, 4.06, 5, 'glass').m(2, 3.72, 3.2, 2.5, 3.86, 4.9, 'glass').m(0.2, 3.9, 2.95, 2.55, 3.98, 5.15, 'engine')
    d.m(4.02, 1.15, 4.3, 4.14, 2.5, 5.4, 'glass').m(3.98, 0.95, 4.15, 4.1, 2.7, 5.55, 'engine').m(3.55, 2.9, 1.8, 3.85, 3.25, 2.5, 'engine')
    for x in (0.0, 1.1, 2.2): d.m(x, 3.98, 0, x + 0.7, 4.12, 1.1, 'engine' if x == 1.1 else 'hull')
    d.b(-1.2, 3.98, 1.4, 1.2, 4.06, 2.7, 'hull').m(4.05, 0.7, 0.3, 4.12, 0.85, 3.8, 'trim').m(2.05, 0.62, 10.2, 2.45, 0.85, 10.6, 'glow').b(-1.3, 0.45, 10.8, 1.3, 0.75, 11, 'engine')
    d.loft([(0, -3.4, 3.4, 0, 0.2), (8, -3, 3, 0, 0.2), (10, -2, 2, 0.1, 0.3)], PLAIN, 'engine')
    return d.tally(i, 4.06, 2).done()


def spine_bridge(i):  # two cells high: a narrow glazed spine that falls steeply to the bow between two fat tapering pods
    d = Draw(('8E9296', 'B4622E', '2E333A', 'FFF0C8'), (1, 2, 1), ['back', 'down'], 'front', heart=(0, 0, 0), over=True)
    for z0, z1, w in ((0, 0.4, 1.55), (0.4, 3.4, 1.8), (3.4, 5, 1.7)): d.body([(z0, 2.75, 1.75, w, w), (z1, 2.75, 1.75, w, w)], 'hull', n=7, sides=(1, -1))
    d.body([(5, 2.7, 1.72, 1.7, 1.7), (6.4, 2.5, 1.5, 1.25, 1.25), (7.6, 2.3, 1.3, 0.85, 0.85), (8.1, 2.2, 1.2, 0.6, 0.6)], 'hull', n=6, sides=(1, -1))
    d.body([(8.1, 2.2, 1.2, 0.48, 0.48), (8.25, 2.2, 1.2, 0.4, 0.4)], 'glow', n=4, sides=(1, -1))
    d.body([(3.0, 2.75, 1.75, 1.84, 1.84), (3.5, 2.75, 1.75, 1.84, 1.84)], 'trim', n=7, sides=(1, -1)).body([(5, 2.7, 1.72, 1.76, 1.76), (5.2, 2.7, 1.72, 1.74, 1.74)], 'engine', n=7, sides=(1, -1))
    for y in (1.2, 1.9): d.m(4.5, y, 1.1, 4.62, y + 0.4, 2.6, 'engine')
    # the shoulders lean in to the spine, which steps down pane by pane
    d.loft([(0, -3.2, 3.2, 2.6, 5), (3.4, -2.9, 2.9, 2.6, 4.7), (4.6, -2.3, 2.3, 2.4, 3.6)], [(0, 0.35, 0, 0), (0.35, 0.7, 0.45, 0.45), (0.7, 1, 0.95, 0.95)], 'hull', 0.3)
    d.loft([(0, -1.75, 1.75, 0.2, 6.7), (1.5, -1.7, 1.7, 0.2, 6.6), (2.1, -1.65, 1.65, 0.2, 6.2)], [(0, 0.86, 0, 0), (0.86, 1, 0.4, 0.4)], 'hull', 0.3)
    d.loft([(2.1, -1.6, 1.6, 0.2, 5.4), (4.2, -1.55, 1.55, 0.2, 4.3), (5.6, -1.45, 1.45, 0.25, 3.3), (7.4, -1.2, 1.2, 0.5, 1.6), (8.3, -0.95, 0.95, 0.7, 1.1)], PLAIN, 'engine', 0.3)
    d.loft([(2.1, -1.4, 1.4, 5.3, 6.15), (4.0, -1.35, 1.35, 4.3, 5.1)], PLAIN, 'glass', 0.25).loft([(4.0, -1.5, 1.5, 4.2, 5.1), (5.5, -1.4, 1.4, 3.3, 4.25)], PLAIN, 'hull', 0.25).loft([(5.5, -1.25, 1.25, 3.2, 4.2), (6.8, -1.15, 1.15, 2.1, 3.1), (8.1, -0.85, 0.85, 1, 1.75)], PLAIN, 'glass', 0.25)
    for a, b in (((1.45, 6.1, 2.2), (1.4, 5.15, 4.0)), ((1.3, 4.2, 5.5), (0.9, 1.75, 8.1))): slant(d, a, b, 9, 0.09)
    slant(d, (0.0, 6.12, 2.2), (0.0, 5.12, 4.0), 7, 0.06, both=False); d.b(-1.25, 2.95, 6.75, 1.25, 3.15, 6.95, 'hull').b(-1, 0.75, 8.1, 1, 1.1, 8.4, 'hull')
    for x in (0.45, 0.95): d.m(x, 4.75, 4.6, x + 0.25, 4.95, 5.0, 'engine')
    d.m(1.6, 4.4, 1.2, 1.78, 5.6, 1.8, 'engine').m(2.55, 3.55, 3.5, 2.85, 3.75, 3.85, 'glow')
    for x in (0.15, 0.7): d.m(x, 6.62, 0, x + 0.35, 6.85, 0.9, 'engine')
    d.b(-1.6, 0, 0.2, 1.6, 0.25, 7, 'engine')
    return d.tally(i, 6.62, 1).done()


# ---- the newest plates ------------------------------------------------------------------------------------------------------

def shoulders(d, z0, z1, y=0.0, w=3.7):  # a rolled grey shoulder along either edge of the roof
    return d.body([(z0, w - 0.55, 3.0 + y, 0.62, 0.55), (z1, w - 0.55, 3.0 + y, 0.62, 0.55)], 'engine', n=4, sides=(1, -1))


def casing(_=0):  # one cell of casing: a flat lid between two rolled shoulders
    d = Draw(PALE)
    d.b(-3.9, 0, 0.05, 3.9, 2.8, 7.95, 'hull').b(-3.5, 2.8, 0.05, 3.5, 3.1, 7.95, 'hull').b(-2.55, 3.1, 0.05, 2.55, 3.42, 7.95, 'hull')
    for z0, z1, m in ((0.05, 0.9, 'engine'), (0.9, 7.1, 'hull'), (7.1, 7.95, 'engine')): d.body([(z0, 3.1, 3.0, 0.72, 0.5), (z1, 3.1, 3.0, 0.72, 0.5)], m, n=4, sides=(1, -1))
    d.m(1.4, 3.42, 2.2, 1.7, 3.5, 5.8, 'engine').b(-0.4, 3.42, 3.6, 0.4, 3.48, 4.4, 'engine')
    for z in (0.9, 3.4, 5.9): slant(d, (3.92, 0.8, z), (3.92, 2.1, z + 1.1), 4, 0.05, 'engine')
    for x in (0.9, 2.6):
        for y in (0.7, 2): d.m(x, y, 7.94, x + 0.18, y + 0.18, 8, 'engine').m(x, y, 0, x + 0.18, y + 0.18, 0.06, 'engine')
    return d


def ramp(_=0):  # nearly two cells long: a long nose falling between two rails to a pipe at its tip, its works bare in the trough
    d = Draw(PALE, (1, 1, 2), ['back', 'down'])
    d.loft([(0, -3.9, 3.9, 0, 2.6), (3, -3.8, 3.8, 0, 2.4), (13.4, -2, 2, 0.1, 1)], PLAIN, 'hull', 0.35)
    for s in (-1, 1):
        d.loft([(0, *sorted((s * 2.3, s * 3.8)), 2.4, 3.4), (3, *sorted((s * 2.2, s * 3.6)), 2.2, 3.25), (11.4, *sorted((s * 0.7, s * 2.2)), 1.1, 1.9), (13.4, *sorted((s * 0.6, s * 1.9)), 0.8, 1.35)], [(0, 0.6, 0, 0), (0.6, 1, 0.25, 0.25)], 'hull', 0.3)
        d.loft([(5.5, *sorted((s * 3.3, s * 3.55)), 0.7, 1.5), (13, *sorted((s * 1.95, s * 2.2)), 0.35, 0.9)], PLAIN, 'trim', 0.25)
    d.loft([(0.6, -2.3, 2.3, 2, 2.75), (3, -2.2, 2.2, 1.9, 2.55), (10.6, -0.8, 0.8, 1, 1.45)], PLAIN, 'engine', 0.3).b(-2.4, 2.4, 0, 2.4, 3.4, 0.7, 'hull')
    for z, w, y in ((1.4, 1.5, 2.72), (3.4, 1.3, 2.5), (5.4, 1, 2.1), (7.2, 0.7, 1.85)): d.b(-w, y - 0.4, z, w, y + 0.12, z + 1.2, 'hull').m(w * 0.3, y + 0.1, z + 0.2, w * 0.7, y + 0.2, z + 1, 'engine')
    d.body([(10.6, 0, 1.55, 0.62, 0.55), (14.2, 0, 1.2, 0.62, 0.55)], 'engine', n=5).body([(14.2, 0, 1.2, 0.45, 0.4), (14.25, 0, 1.2, 0.45, 0.4)], 'glow', n=4).m(1.3, 1.45, 11, 1.7, 1.8, 11.8, 'engine')
    return d


def apron(_=0):  # a thin plate in four strips, out from the ship's back and down over its side
    d = Draw(PALE, (1, 2, 1), ['left', 'up'])
    for k in range(4):
        z0, z1 = 0.05 + 2 * k, 1.95 + 2 * k
        line = [(-4, 6.7), (-1.6, 6.45), (0.2, 5.6), (1.6, 4.3), (2.4, 3)]
        for (x0, y0), (x1, y1) in zip(line, line[1:]):
            n = max(2, math.ceil((y0 - y1) / 0.3))
            for j in range(n): a, b = x0 + (x1 - x0) * j / n, y0 + (y1 - y0) * (j + 0.5) / n; d.b(a, b - 0.32, z0, a + (x1 - x0) / n + 0.12, b + 0.05, z1, 'hull')
        d.b(2.3, 1.2, z0, 2.6, 3.1, z1, 'hull')
        for j in range(5): d.b(2.2 - 0.22 * j, 1.2 - 0.24 * (j + 1), z0, 2.5 - 0.22 * j, 1.25 - 0.24 * j, z1, 'hull')
        d.b(-3.2, 6.6, z0 + 0.5, -2.4, 6.76, z1 - 0.5, 'engine').b(0.35, 5.35, z0 + 0.6, 0.65, 5.66, z1 - 0.6, 'engine').b(2.55, 1.9, z0 + 0.5, 2.66, 2.6, z1 - 0.5, 'engine')
    for z in (1.95, 3.95, 5.95): d.b(-3.9, 6.1, z, -1.2, 6.5, z + 0.1, 'engine').b(2.2, 1.2, z, 2.5, 3.2, z + 0.1, 'engine')
    return d


def mast(_=0):  # seen only as a small icon: a long pale case on its side, a dark neck and a mesh of two leaves at its end
    d = Draw(PALE, join=['down'])
    d.b(-0.9, 0, 0.8, 0.9, 0.3, 3.4, 'engine').b(-0.35, 0.3, 1.4, 0.35, 0.9, 2.8, 'engine')
    d.b(-0.6, 0.8, 0.2, 0.6, 1.7, 4, 'hull').b(-0.45, 1.7, 0.4, 0.45, 1.9, 3.8, 'hull').b(-0.4, 1, 4, 0.4, 1.6, 5.2, 'engine').b(-0.2, 1.15, 5.2, 0.2, 1.45, 6.2, 'engine')
    for x in (-0.55, 0.25): d.b(x, 0.5, 6.1, x + 0.3, 2.3, 6.35, 'hull')
    for k in range(5): d.b(-0.75, 0.55 + 0.38 * k, 6.2, 0.75, 0.62 + 0.38 * k, 6.3, 'hull')
    return d


def chaff(_=0):  # seen only as a small icon: a stout dark box open at one end, a pale lip under it and two brass hoops inside
    d = Draw(('DCDCD6', 'C49A4A', '2A2E34', 'FFD88A'), join=['down'])
    d.b(-1.6, 0, 2.2, 1.6, 0.3, 5.8, 'engine').b(-1.8, 0.3, 2.2, 1.8, 0.7, 6.1, 'hull').m(1.4, 0.7, 2.2, 1.8, 2.3, 5.7, 'engine').b(-1.5, 2.1, 2.2, 1.5, 2.6, 5.4, 'engine').b(-1.4, 0.7, 2.2, 1.4, 2.1, 3.2, 'engine')
    for z in (4, 4.9): d.ring(0, 1.4, 1.15, 0.7, z, z + 0.25, 0.18, 'trim')
    d.b(-0.8, 1, 3.2, 0.8, 1.8, 5, 'engine').m(0.2, 1.2, 5, 0.6, 1.6, 5.1, 'glow').m(1.5, 0.45, 5.8, 1.85, 1.1, 6.25, 'hull').m(1.8, 1.2, 3, 1.88, 1.9, 5, 'hull')
    return d


def part(name, design, class_, k):
    """The part, or nothing if it is drawn elsewhere."""
    if (design, class_) == ('Bellows drive', 'A'): d = bellows(k)
    elif design == 'Vigil drive': d = trough(k)
    elif design == 'Lanternwell reactor': d = ribbed_ring(k)
    elif design == 'Harrier engine': return flat_box(k).engine(['front', 'left', 'right'])
    elif name in ('Marlin engine 16', 'Marlin engine 17', 'Marlin engine 18'): return wedge(int(name.split()[-1]) - 16).engine(['left'])
    elif design == 'Mantis bridge': return pebble_bridge(k)
    elif design == 'Mantis command bridge': return spine_bridge(k)
    elif name in PLATES: d = PLATES[name]()
    else: return None
    if design in ('Bellows drive', 'Vigil drive'): d.s.join = list(ENDS)
    return d.s


PLATES = {'Scale armour 1': casing, 'Scale armour 2': apron, 'Scale cowl 1': ramp, 'Scale cowl 2': lambda: ramp().back_to_front(), 'Scale mast': mast, 'Chaff pods': chaff}
