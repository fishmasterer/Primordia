"""Reactors, energy cells and holds: each drawn by hand to the outline, size and joining sides of the series it answers to. A cell
or hold for a flank is drawn for the right one: it joins to its left, and turning or flipping it puts it anywhere else."""
import math
from drives import slant
from metres import Draw

BURN = {'do': 'pulse', 'on': 'load', 'from': 0.8, 'to': 0.5}
SIDES = ['front', 'back', 'left', 'right', 'up', 'down']
FLANK = ['left']
HIGH = (1, 2, 1)


# ---- round things --------------------------------------------------------------------------------------------------------

def wheel(d, r, y0, y1, mat, *how, x=0.0, z=4.0):
    """A round plate lying flat."""
    for w, l in ((1, 0.4), (0.92, 0.62), (0.75, 0.8), (0.42, 1)): d.b(x - r * w, y0, z - r * l, x + r * w, y1, z + r * l, mat, *how)
    return d


def octagon(d, r, y0, y1, mat, cut=0.42):
    """A flat eight-sided plate."""
    n = 4
    for k in range(n): w, l = r * (1 - cut * k / (n - 1)), r * (1 - cut * (n - 1 - k) / (n - 1)); d.b(-w, y0, 4 - l, w, y1, 4 + l, mat)
    return d


def ball(d, x, y, z, r, mat, tall=1.0, n=5, sides=(1,)):
    return d.body([(z + r * t, x, y, r * max(0.38, math.sqrt(1 - t * t)), r * tall * max(0.38, math.sqrt(1 - t * t))) for t in (-1, -0.8, -0.5, 0.5, 0.8, 1)], mat, n=n, sides=sides)


def tank(d, x, y, r, z0, z1, mat, sides=(1,), n=5):
    """A long round tank with domed ends."""
    e = r * 0.9
    return d.body([(z0, x, y, r * 0.42, r * 0.42), (z0 + e * 0.3, x, y, r * 0.78, r * 0.78), (z0 + e, x, y, r, r), (z1 - e, x, y, r, r), (z1 - e * 0.3, x, y, r * 0.78, r * 0.78), (z1, x, y, r * 0.42, r * 0.42)], mat, n=n, sides=sides)


def rays(d, r0, r1, y0, y1, w, mat, straight=True, n=5):
    """Four arms cornerwise from the middle, and four straight ones between them."""
    for k in range(n):
        c = (r0 + (r1 - r0) * (k + 0.5) / n) * 0.72; e = (r1 - r0) * 0.36 / n + w * 0.5
        for s in (-1, 1): d.m(c - e, y0, 4 + s * c - e, c + e, y1, 4 + s * c + e, mat)
    if straight: d.m(r0, y0, 4 - w / 2, r1, y1, 4 + w / 2, mat).b(-w / 2, y0, 4 - r1, w / 2, y1, 4 - r0, mat).b(-w / 2, y0, 4 + r0, w / 2, y1, 4 + r1, mat)
    return d


# ---- reactors ------------------------------------------------------------------------------------------------------------

FED = ['front', 'back', 'up', 'down', 'left', 'right']


def pulseheart(i):  # a copper bowl held between two crosses of girders
    d = Draw(('B4B8BC', 'B8703C', '3C3A40', 'FF7A5A'), join=FED)
    wheel(d, 3.1, 0.8, 1.2, 'trim'); wheel(d, 3.45, 1.2, 2.3, 'trim'); wheel(d, 3.1, 2.3, 2.7, 'trim'); wheel(d, 3.6, 1.6, 1.9, 'engine'); wheel(d, 1.25, 0.6, 2.95, 'core', BURN)
    rays(d, 0.6, 3.95, 3, 3.45, 0.7, 'hull', False); rays(d, 0.6, 3.95, 0.05, 0.5, 0.7, 'hull', False)
    d.m(1.2, 3.05, 3.6, 3.9, 3.3, 4.4, 'hull').m(1.2, 0.2, 3.6, 3.9, 0.45, 4.4, 'hull').m(3.7, 0.3, 3.7, 3.98, 3.2, 4.3, 'engine').b(-0.4, 0.3, 0.02, 0.4, 3.2, 0.3, 'engine').b(-0.4, 0.3, 7.7, 0.4, 3.2, 7.98, 'engine')
    for s in (-1, 1): d.m(2.5, 0.4, 4 + s * 2.8 - 0.25, 3, 3.1, 4 + s * 2.8 + 0.25, 'engine')
    return d.tally(i, 3.46, 3.75)


def knot(i):  # eight pale lobes knotted round a middle, in a light cage
    d = Draw(('DCDCD8', '6E8E54', '44484C', 'C8FF8A'), join=FED)
    wheel(d, 2.6, 0.5, 3, 'engine'); wheel(d, 1.1, 0.4, 3.35, 'core', BURN)
    for k in range(8):
        t = math.pi * (k + 0.5) / 4; x, z = 2.75 * math.cos(t), 4 + 2.75 * math.sin(t); up = 0.35 if k % 2 else -0.35
        d.b(x - 0.95, 0.75 + up, z - 0.7, x + 0.95, 2.75 + up, z + 0.7, 'hull').b(x - 0.7, 0.45 + up, z - 0.95, x + 0.7, 3.05 + up, z + 0.95, 'hull')
    for y in (0.05, 3.3): d.m(3.75, y, 0.1, 3.95, y + 0.18, 7.9, 'engine').b(-3.75, y, 0.1, 3.75, y + 0.18, 0.28, 'engine').b(-3.75, y, 7.72, 3.75, y + 0.18, 7.9, 'engine')
    for z in (0.1, 7.7): d.m(3.75, 0.1, z, 3.95, 3.4, z + 0.2, 'engine')
    octagon(d, 1.7, 3.2, 3.36, 'hull')
    return d.tally(i, 3.36, 2.6)


def spheromak(i):  # a dark drum with fins round it and a great ball through the middle
    d = Draw(('4A4C54', '8A78C8', '2C2E36', 'C0A8FF'), join=FED)
    wheel(d, 3.35, 0.95, 2.55, 'hull'); wheel(d, 3.1, 0.75, 2.75, 'engine')
    for k in range(16):
        t = math.pi * k / 8; x, z = 3.3 * math.cos(t), 4 + 3.3 * math.sin(t); d.b(x - 0.16, 1.1, z - 0.16, x + 0.16, 2.4, z + 0.16, 'trim' if k % 4 == 2 else 'engine')
    wheel(d, 1, 0.1, 3.4, 'hull'); wheel(d, 1.4, 0.4, 3.1, 'hull'); wheel(d, 1.62, 0.85, 2.65, 'core', BURN)
    rays(d, 1.5, 3.95, 2.72, 2.95, 0.22, 'engine'); rays(d, 1.5, 3.95, 0.55, 0.78, 0.22, 'engine')
    return d.tally(i, 3.4, 3.75)


WHITE = ('DEE0DE', '4A6AB0', '3A3E46', '9AB8FF')


def fast_ignition(i):  # an eight-sided white collar round a dome of black vanes, above and below
    d = Draw(WHITE, join=FED)
    octagon(d, 3.95, 0.95, 2.55, 'hull'); octagon(d, 3.75, 0.7, 2.8, 'hull')
    for s, y in ((1, 2.8), (-1, 0.7)):
        for r, h in ((3, 0.25), (2.4, 0.45), (1.6, 0.6)): octagon(d, r, min(y, y + s * h), max(y, y + s * h), 'engine')
        for k in range(7): x = -2.4 + 0.8 * k; w = 2.5 - abs(x) * 0.5; d.b(x - 0.09, min(y, y + s * 0.62), 4 - w, x + 0.09, max(y, y + s * 0.62), 4 + w, 'hull')
    d.b(-0.4, 0.1, 1.5, 0.4, 3.4, 6.5, 'hull').m(3.93, 1.3, 3, 4.03, 2.2, 5, 'core', BURN).b(-1, 1.3, -0.02, 1, 2.2, 0.1, 'core', BURN).b(-1, 1.3, 7.9, 1, 2.2, 8.02, 'core', BURN)
    for s in (-1, 1): d.m(2.7, 0.5, 4 + s * 2.95 - 0.3, 3.3, 3, 4 + s * 2.95 + 0.3, 'trim')
    return d.tally(i, 3.41, 3.75)


def fusor(i):  # the same grown two cells high, with grilles and windows in its walls
    d = Draw(WHITE, HIGH, FED)
    octagon(d, 3.95, 1.2, 5.8, 'hull'); octagon(d, 3.7, 0.85, 6.15, 'hull')
    for s, y in ((1, 6.15), (-1, 0.85)):
        for r, h in ((3, 0.3), (2.3, 0.55), (1.5, 0.75)): octagon(d, r, min(y, y + s * h), max(y, y + s * h), 'engine')
        for k in range(7): x = -2.4 + 0.8 * k; w = 2.5 - abs(x) * 0.5; d.b(x - 0.09, min(y, y + s * 0.78), 4 - w, x + 0.09, max(y, y + s * 0.78), 4 + w, 'hull')
    for z in (-0.02, 7.92):
        d.b(-1.6, 1.7, z, 1.6, 5.3, z + 0.1, 'engine')
        for k in range(5): d.b(-1.4 + 0.65 * k, 1.8, z - 0.03, -1.2 + 0.65 * k, 5.2, z + 0.13, 'hull')
    d.m(3.93, 2.6, 2.6, 4.03, 4.4, 5.4, 'engine').m(3.96, 2.9, 3, 4.06, 4.1, 5, 'core', BURN)
    for s in (-1, 1): d.m(2.75, 0.7, 4 + s * 2.98 - 0.3, 3.35, 6.3, 4 + s * 2.98 + 0.3, 'trim')
    return d.b(-0.4, 0.05, 1.5, 0.4, 6.95, 6.5, 'hull').tally(i, 6.95, 3.75)


def pinlock(i):  # a bottle-green drum, white pads on its lid and two rails round it
    d = Draw(('4E6A50', 'DDE2DC', '30383A', 'C0FFA8'), join=FED)
    wheel(d, 3.2, 0.2, 3.3, 'hull'); wheel(d, 3.6, 0.6, 2.9, 'hull'); wheel(d, 3.7, 1.55, 1.95, 'core', BURN)
    for y in (1, 2.25): wheel(d, 3.8, y, y + 0.22, 'engine')
    for k in range(6): t = math.pi * k / 3; x, z = 1.9 * math.cos(t), 4 + 1.9 * math.sin(t); wheel(d, 0.62, 3.28, 3.42, 'trim', x=x, z=z)
    rays(d, 2.8, 3.95, 0.25, 0.7, 0.6, 'engine', n=2); rays(d, 2.8, 3.95, 2.8, 3.25, 0.6, 'engine', n=2)
    return d.b(-0.5, 0.05, 3.5, 0.5, 3.46, 4.5, 'engine').tally(i, 3.46, 3.75)


def longcoil(i):  # a grooved block that slopes off at either side, a round port in its roof
    d = Draw(('C8CCD0', '3E8AA8', '3C4A56', '6AE8FF'), join=FED)
    for k in range(4): z0 = 2.02 * k; d.m(2.35, 0.95, z0, 4, 2.55, z0 + 1.88, 'hull').b(-2.9, 0.55, z0, 2.9, 2.95, z0 + 1.88, 'hull').b(-2.35, 0.15, z0, 2.35, 3.35, z0 + 1.88, 'hull')
    d.b(-2.2, 0.3, 0.05, 2.2, 3.2, 7.9, 'engine').m(2.3, 1.1, 0.05, 3.85, 2.4, 7.9, 'core', BURN)
    wheel(d, 1.5, 0.05, 3.42, 'engine'); wheel(d, 1.1, 3.4, 3.48, 'trim')
    for z in (2.2, 4.9): d.m(3, 0.35, z, 3.95, 0.8, z + 0.9, 'trim').m(3, 2.7, z, 3.95, 3.15, z + 0.9, 'trim')
    for x in (-1, 0.9): d.b(x, 0.2, -0.03, x + 0.1, 3.3, 0.06, 'engine').b(x, 0.2, 7.9, x + 0.1, 3.3, 8, 'engine')
    return d.tally(i, 3.48, 3.75)


def stormjar(i):  # a squat jar with a belt, held at four corners in open frames
    d = Draw(('5A5C5E', 'B8923E', '34363C', 'FFB84A'), join=FED)
    wheel(d, 2.2, 0.02, 3.45, 'hull'); wheel(d, 2.9, 0.35, 3.1, 'hull'); wheel(d, 3.45, 0.8, 2.65, 'trim'); wheel(d, 3.6, 1.35, 2.1, 'core', BURN); wheel(d, 1.15, 3.42, 3.5, 'engine')
    for y in (1.1, 2.15): wheel(d, 3.62, y, y + 0.2, 'engine')
    for z in (1.4, 5.6):
        for y in (0.35, 2.95): d.m(2.6, y, z, 3.95, y + 0.2, z + 1, 'engine')
        for e in (0, 0.8): d.m(3.75, 0.4, z + e, 3.98, 3.1, z + e + 0.2, 'engine')
    for x in (-2.2, 1.2): d.b(x, 0.6, 7.2, x + 0.2, 2.9, 7.9, 'engine').b(x + 0.8, 0.6, 7.2, x + 1, 2.9, 7.9, 'engine').b(x, 2.7, 7.7, x + 1, 2.9, 7.95, 'engine').b(x, 0.6, 7.7, x + 1, 0.8, 7.95, 'engine')
    return d.tally(i, 3.5, 3.75)


def ladder(d, zs):
    """Upright racks against either flank, a reactor's own height, and rods in to what they hold."""
    for z in zs:
        for e in (0, 1.3): d.m(3.5, 0.3, z + e, 3.98, 6.7, z + e + 0.3, 'engine')
        for k in range(6): d.m(3.6, 0.5 + 1.1 * k, z + 0.1, 3.95, 0.8 + 1.1 * k, z + 1.5, 'hull')
    return d


def vice(i):  # a faceted jewel between ladders
    d = Draw(('A4A8AC', 'D0A040', '34383F', 'FFD060'), HIGH, FED)
    for r, y0, y1 in ((0.7, 0.1, 0.7), (1.5, 0.7, 1.5), (2.4, 1.5, 2.6), (3, 2.6, 4.4), (2.4, 4.4, 5.5), (1.5, 5.5, 6.3), (0.7, 6.3, 6.9)): octagon(d, r, y0, y1, 'hull', 0.55)
    octagon(d, 3.12, 3.35, 3.65, 'core', 0.55); d.b(-0.12, 0.4, 0.95, 0.12, 6.6, 7.05, 'trim').b(-3, 3.2, 3.9, 3, 3.8, 4.1, 'trim')
    ladder(d, (0.6, 5.7))
    for z, e in ((1.4, 2.8), (6.6, 5.2)):
        for y0, y1 in ((0.7, 2), (6.2, 5)): slant(d, (2, y1, e), (3.6, y0, z), 4, 0.15, 'trim')
    for y in (0.5, 6.2): d.b(-3.6, y, 7.6, 3.6, y + 0.25, 7.85, 'engine')
    return d.tally(i, 6.9, 3.75)


def shearwater(i):  # a ball with a round window fore and aft, between ladders on struts
    d = Draw(('5A625E', '3A9A9A', '30363A', '7AFFE8'), HIGH, FED)
    ball(d, 0, 3.5, 4, 3, 'hull'); d.ring(0, 3.5, 1.7, 1.7, 0.9, 7.1, 0.3, 'trim', cut=0.7); d.b(-1.2, 2.3, 0.85, 1.2, 4.7, 7.15, 'core', BURN)
    ladder(d, (0.5, 5.9))
    for z, e in ((1.2, 2.6), (6.6, 5.4)):
        for y0, y1 in ((0.6, 1.9), (6.4, 5.1)): slant(d, (2, y1, e), (3.6, y0, z), 4, 0.17, 'engine')
    for y in (0.45, 6.3): d.b(-3.6, y, 7.5, 3.6, y + 0.25, 7.75, 'engine')
    for x in (-1.6, -0.5, 0.6): d.b(x, 6.3, 2.6, x + 0.8, 6.6, 5.4, 'engine')
    return d.tally(i, 6.6, 3.75)


def vice_heavy(i):  # a ball shut between four winged plates
    d = Draw(('4C505A', 'B49A5A', '2C2F38', 'FFD060'), HIGH, FED)
    ball(d, 0, 3.5, 4, 3.35, 'trim'); wheel(d, 3.5, 3.1, 3.9, 'core', BURN)
    for z in (0.05, 7.35):
        for k in range(5): x = 1.2 + 0.55 * k; d.m(x, 3.9 + 0.45 * k, z, x + 0.6, 6.8, z + 0.6, 'hull').m(x, 0.2, z, x + 0.6, 3.1 - 0.45 * k, z + 0.6, 'hull')
        d.m(1.2, 6, z, 1.7, 6.95, z + 0.6, 'engine').m(1.2, 0.05, z, 1.7, 1, z + 0.6, 'engine').b(-1, 2.7, z + 0.1, 1, 4.3, z + 0.5, 'hull').b(-0.6, 3.1, z - 0.04, 0.6, 3.9, z + 0.64, 'core', BURN)
    for z in (1.4, 5.8):
        for y in (0.5, 2, 4.3, 5.8): d.m(3.2, y, z, 3.98, y + 0.7, z + 0.8, 'hull')
        d.m(3.6, 0.3, z + 0.1, 3.9, 6.7, z + 0.7, 'engine')
    return d.b(-1.3, 6.5, 2.6, 1.3, 6.9, 5.4, 'engine').tally(i, 6.9, 3.75)


# ---- energy cells --------------------------------------------------------------------------------------------------------

GOURD = ('D8A02C', '8A8E94', '4A4640', 'FFC46A')
STEEL = ('A8AEB4', 'C8A24A', '4E5660', '7CE0FF')


def stalks(d, x, places, y0=0.8, y1=2.6):  # feet that reach in to the hull at the left
    for z in places:
        for y in (y0, y1): d.b(-3.9, y - 0.1, z - 0.1, x, y + 0.1, z + 0.1, 'engine').b(-4, y - 0.25, z - 0.25, -3.8, y + 0.25, z + 0.25, 'engine')
    return d


def gourd_three(i):  # three yellow tanks in a bundle
    d = Draw(GOURD, join=FLANK)
    tank(d, -1.65, 1.75, 0.8, 1.7, 6.3, 'hull', n=4); tank(d, -2.6, 2.6, 0.75, 1.7, 6.3, 'hull', n=4); tank(d, -2.6, 0.9, 0.75, 1.7, 6.3, 'hull', n=4)
    for z in (1.9, 5.9): d.b(-3, 0.5, z, -2.1, 3, z + 0.18, 'trim').b(-2.4, 1.2, z, -1.2, 2.3, z + 0.18, 'trim')
    for z in (3, 4.8): d.b(-3.4, 0.15, z, -1.85, 3.4, z + 0.12, 'trim')
    return stalks(d, -2.6, (2, 6)).tally(i, 3.4, 3.7, -2.6)


def gourd_two(i):  # two balls side by side, on a frame at the back
    d = Draw(STEEL, join=['back'])
    ball(d, 1.8, 1.75, 2.3, 1.68, 'hull', sides=(1, -1)); d.m(0.25, 1.6, 2.15, 3.45, 1.9, 2.45, 'trim').m(1.65, 0.05, 2.15, 1.95, 3.42, 2.45, 'trim').b(-0.3, 1.5, 2, 0.3, 2, 2.6, 'engine')
    for y in (0.7, 2.7): d.b(-2.4, y, 0.05, 2.4, y + 0.15, 0.2, 'engine').m(1.2, y, 0.1, 1.35, y + 0.15, 1.4, 'engine').m(2.25, y - 0.1, 0, 2.6, y + 0.25, 0.25, 'engine')
    return d.m(2.3, 0.8, 0.05, 2.45, 2.7, 0.2, 'engine').tally(i, 3.4, 2.05, 1.8)


def gourd_line(i):  # two balls one behind the other along the flank, a gold and a silver, on a light eight-sided frame
    d = Draw(GOURD, join=FLANK)
    ball(d, -1.75, 1.75, 2.22, 1.7, 'trim'); ball(d, -1.75, 1.75, 5.78, 1.7, 'hull')
    for z, mat in ((2.22, 'engine'), (5.78, 'engine')): d.b(-0.12, 1.3, z - 0.45, 0, 2.2, z + 0.45, mat)
    for y in (0.65, 2.65): d.b(-3.98, y, 2.2, -3.8, y + 0.2, 5.8, 'engine')
    for z in (1.1, 6.7): d.b(-3.98, 1.2, z, -3.8, 2.3, z + 0.2, 'engine')
    for z0, z1 in ((1.2, 2.2), (5.8, 6.8)):
        for y0, y1 in ((1.2, 0.75), (2.3, 2.75)): slant(d, (-3.89, y0 if z0 < 4 else y1, z0), (-3.89, y1 if z0 < 4 else y0, z1), 3, 0.09, 'engine', both=False)
    for z in (2.2, 5.8):
        for y in (0.75, 2.75): d.b(-3.9, y - 0.09, z - 0.09, -2.6, y + 0.09, z + 0.09, 'engine')
    return d.b(-1.95, 1.65, 3.8, -1.55, 1.85, 4.2, 'engine').tally(i, 3.42, 5.6, -1.75)


def cistern_four(i):  # four copper balls in a round cage of thin struts
    d = Draw(('A0603A', '5C6870', '3C424C', '7CE0FF'), join=SIDES)
    for z in (2.1, 5.9): ball(d, 1.9, 1.75, z, 1.55, 'hull', sides=(1, -1))
    n, r = 8, 3.86
    at = [(r * math.cos(math.pi * (2 * k + 1) / n), 4 + r * math.sin(math.pi * (2 * k + 1) / n)) for k in range(n)]
    for k in range(n):  # an eight-sided rail above and one below, and a post at every corner of them
        (x0, z0), (x1, z1) = at[k], at[(k + 1) % n]
        for y in (0.75, 2.75):
            if abs(x0 - x1) < 0.1 or abs(z0 - z1) < 0.1: d.b(min(x0, x1) - 0.09, y - 0.09, min(z0, z1) - 0.09, max(x0, x1) + 0.09, y + 0.09, max(z0, z1) + 0.09, 'engine')
            else: slant(d, (x0, y, z0), (x1, y, z1), 6, 0.1, 'engine', both=False)
        d.b(x0 - 0.1, 0.65, z0 - 0.1, x0 + 0.1, 2.85, z0 + 0.1, 'trim')
        for y0, y1 in ((2.75, 3.38), (0.75, 0.12)): slant(d, (x0, y0, z0), (x0 * 0.35, y1, 4 + (z0 - 4) * 0.35), 6, 0.09, 'trim', both=False)
    for y in (0.02, 3.3): d.b(-1.4, y, 3.88, 1.4, y + 0.18, 4.12, 'engine').b(-0.12, y, 2.6, 0.12, y + 0.18, 5.4, 'engine')
    return d.m(3.9, 1.2, 3, 3.99, 2.3, 5, 'trim').b(-1, 1.2, 0.01, 1, 2.3, 0.1, 'trim').b(-1, 1.2, 7.9, 1, 2.3, 7.99, 'trim').tally(i, 3.47, 3.75)


def cistern_great(i):  # one great yellow tank two cells high and two long, a pale girder along either flank
    d = Draw(('D8AC30', 'C6C8CE', '4A4E56', '7CE0FF'), (1, 2, 2), ['left', 'right'])
    tank(d, 0, 3.5, 3.45, 0.4, 15.6, 'hull', n=9)
    d.m(3, 2.1, 1.2, 3.98, 4.9, 14.8, 'trim').m(2.6, 2.4, 0.9, 3.8, 4.6, 15.1, 'trim')
    for z in (3, 5.2, 10.4, 12.6):
        d.m(2.7, 4.9, z, 3.5, 5.5, z + 0.5, 'engine').m(2.7, 1.5, z, 3.5, 2.1, z + 0.5, 'engine')
        d.b(-1.6, 6.86, z, 1.6, 7, z + 0.4, 'engine').m(1.5, 6.4, z, 2.6, 6.7, z + 0.4, 'engine')
    for z in (4, 11): d.b(-1.1, 6.84, z, 1.1, 6.96, z + 1, 'engine')
    return d.tally(i, 6.94, 7.7)


def cistern(i):  # two cells high: a copper ball between two broken rings, caged
    d = Draw(('A0603A', '5C6870', '3C424C', '7CE0FF'), HIGH, SIDES)
    ball(d, 0, 3.5, 4, 3.35, 'hull')
    for z in (0.02, 7.5):
        for y0, y1, x0, x1 in ((0.3, 1.7, 0, 2.2), (5.3, 6.7, 0, 2.2), (1, 2.6, 1.7, 3.2), (4.4, 6, 1.7, 3.2), (2.2, 3, 2.3, 3.8), (4, 4.8, 2.3, 3.8)): d.m(x0, y0, z, x1, y1, z + 0.45, 'trim')
        d.b(-0.3, 1.7, z + 0.1, 0.3, 5.3, z + 0.35, 'engine').b(-0.6, 3, z + 0.05, 0.6, 4, z + 0.4, 'glow')
    for y in (1.1, 2.4, 4.4, 5.7): d.m(3.78, y, 0.1, 3.96, y + 0.18, 7.9, 'engine')
    for z in (0.1, 2.6, 5.2, 7.7): d.m(3.78, 1.1, z, 3.96, 2.5, z + 0.18, 'engine').m(3.78, 4.4, z, 3.96, 5.8, z + 0.18, 'engine')
    for z in (2.6, 5.2): d.b(-1.6, 6.72, z, 1.6, 6.95, z + 0.2, 'engine').b(-1.6, 0.05, z, 1.6, 0.28, z + 0.2, 'engine')
    return d.tally(i, 6.95, 4)


FLASK = ('565A62', 'B9A6E0', '34363E', 'CFA8FF')


def flask(two, long_=7.7):  # a dark tank with a chequered waist, or a pair of them; the first two are shorter
    def draw(i):
        d = Draw(FLASK, join=FLANK)
        for x in (-2.35, 0.45) if two else (-2.35,):
            tank(d, x, 1.75, 1.33, 4 - long_ / 2, 4 + long_ / 2, 'hull')
            for z in (2.4, 3.9, 5.4) if long_ > 7 else (2.9, 3.9, 4.85): d.b(x - 1.37, 1.3, z, x + 1.37, 2.2, z + 0.25, 'trim').b(x - 1, 0.6, z, x + 1, 2.9, z + 0.25, 'trim').b(x - 0.5, 0.36, z, x + 0.5, 3.14, z + 0.25, 'trim')
            for k in range(3): d.b(x - 0.5 + 0.5 * (k % 2), 3.05, 2.8 + 0.4 * k, x + 0.5 * (k % 2), 3.12, 3.2 + 0.4 * k, 'engine')
        if two: d.b(-1.1, 1.3, 2.6, -0.8, 2.2, 2.9, 'engine').b(-1.1, 1.3, 5.1, -0.8, 2.2, 5.4, 'engine')
        return stalks(d, -3, (1.8, 3.2, 4.8, 6.2) if long_ > 7 else (3, 5), 0.9, 2.6).tally(i, 3.12, 4.5, -2.35)
    return draw


SKIN = ('C4C8CC', '8C5A3C', '5C5450', '8AF0C8')


def waterskin_pair(i):  # two long silver tanks yoked by a crossed frame
    d = Draw(SKIN, join=SIDES)
    tank(d, 2, 1.75, 1.65, 0.02, 7.98, 'hull', sides=(1, -1))
    for z in (2.2, 5.5): d.b(-2.4, 3.15, z, 2.4, 3.42, z + 0.3, 'engine').b(-2.4, 0.08, z, 2.4, 0.3, z + 0.3, 'engine').m(1, 0.25, z + 0.02, 3, 3.3, z + 0.28, 'trim').m(0.35, 1, z + 0.02, 3.7, 2.5, z + 0.28, 'trim')
    slant(d, (0, 3.25, 2.4), (1.9, 3.25, 5.5), 6, 0.12, 'engine'); slant(d, (1.9, 3.25, 2.4), (0, 3.25, 5.5), 6, 0.12, 'engine')
    return d.m(3.6, 1.5, 3.4, 3.95, 2, 4.6, 'engine').tally(i, 3.42, 2.1)


def waterskin_sleeve(i):  # one tank under an open sleeve against the flank
    d = Draw(SKIN, join=FLANK)
    tank(d, -2.35, 1.6, 1.12, 0.3, 7.7, 'trim', n=4)
    for x0, y0, x1, y1 in ((-4, 0.15, -3.8, 3.35), (-4, 3.2, -2.9, 3.4), (-3, 3, -2, 3.2), (-2.1, 2.6, -1.4, 3), (-1.5, 2.1, -0.95, 2.6), (-1.05, 1.5, -0.7, 2.1), (-0.8, 0.75, -0.5, 1.5)): d.b(x0, y0, 0, x1, y1, 8, 'hull')
    for z in (0, 3.9, 7.8): d.b(-3.9, 0.15, z, -2, 0.35, z + 0.2, 'engine').b(-2.1, 0.35, z, -0.6, 0.6, z + 0.2, 'engine')
    for z in (1.2, 5.2): d.b(-2.9, 3.18, z, -2.1, 3.26, z + 1.4, 'engine')
    return d.tally(i, 3.4, 3.7, -3.4)


def waterskin_hood(i):  # two cells high: four tanks under one round hood
    d = Draw(SKIN, HIGH, FLANK)
    for y in (2.1, 4.9): tank(d, -2.3, y, 1.25, 0.1, 7.9, 'trim', n=4)
    for x0, y0, x1, y1 in ((-4, 0.3, -2.4, 0.6), (-2.6, 0.5, -1.4, 0.9), (-1.6, 0.8, -0.8, 1.5), (-1, 1.4, -0.4, 2.4), (-0.6, 2.3, -0.1, 3.3), (-0.4, 3.2, 0, 3.8), (-0.6, 3.7, -0.1, 4.7), (-1, 4.6, -0.4, 5.6), (-1.6, 5.5, -0.8, 6.2), (-2.6, 6.1, -1.4, 6.5), (-4, 6.4, -2.4, 6.7)): d.b(x0, y0, 0.6, x1, y1, 7.4, 'hull')
    d.b(-4, 0.6, 1.4, -3.75, 6.4, 6.6, 'hull')
    for z in (0.55, 7.25): d.b(-0.45, 2.5, z, 0.05, 4.5, z + 0.2, 'engine').b(-3.6, 6.4, z, -2.4, 6.75, z + 0.2, 'engine')
    return d.b(-0.05, 3.3, 2.5, 0.05, 3.7, 5.5, 'glow').tally(i, 6.7, 3.7, -3.2)


def great_gourd(i):  # two white drums standing end to end along the flank, strapped to a rail
    d = Draw(('DCDCDA', '9A4A34', '5A5452', 'FF9A5A'), join=FLANK)
    for z in (2, 6):
        wheel(d, 1.55, 0.05, 3.45, 'hull', x=-1.8, z=z); wheel(d, 1.75, 0.35, 3.1, 'hull', x=-1.8, z=z)
        for y in (0.7, 2.5): wheel(d, 1.82, y, y + 0.18, 'trim', x=-1.8, z=z)
        d.b(-0.1, 1.5, z - 0.5, 0.05, 2, z + 0.5, 'glow')
    d.b(-4, 0.9, 0.6, -3.7, 1.3, 7.4, 'engine').b(-4, 2.2, 0.6, -3.7, 2.6, 7.4, 'engine')
    for z in (0.6, 3.6, 4.2, 7.2): d.b(-4, 1, z, -3.4, 2.5, z + 0.2, 'engine')
    return d.tally(i, 3.45, 1.7, -1.8)


# ---- holds ---------------------------------------------------------------------------------------------------------------

LEAD = '6A7078'  # the trim and shutters of a hold no scanner sees into


def shut(skin, vault): return (skin[0], LEAD, '2E343A', '9CB0FF') if vault else skin


PANNIER = ('8A8468', 'B08A4C', '4A4638', 'FFD88A')


def seal(d, x, y, z):  # what marks a vault: a lead plate with an eye in it
    return d.b(x - 0.6, y - 0.03, z - 0.6, x + 0.6, y + 0.06, z + 0.6, 'trim').b(x - 0.2, y + 0.05, z - 0.2, x + 0.2, y + 0.1, z + 0.2, 'glow')


def pannier_small(vault):  # a strapped bag in three lobes
    def draw(i):
        d = Draw(shut(PANNIER, vault), join=FLANK + ['up'])
        d.loft([(1.8, -3.7, -1.4, 0.1, 2.3), (2.9, -3.7, -1, 0.05, 2.5), (5.1, -3.7, -1, 0.05, 2.5), (6.2, -3.7, -1.4, 0.1, 2.3)], [(0, 0.2, 0, 1.3), (0.2, 0.45, 0, 0.8), (0.45, 0.7, 0, 0.3), (0.7, 1, 0, 0)], 'hull', 0.6)
        for z in (3, 4.9): d.b(-3.75, 0.03, z, -0.95, 2.56, z + 0.12, 'engine')
        for z in (2.4, 4, 5.6): d.b(-4, 0.5, z - 0.2, -3.65, 0.9, z + 0.2, 'engine').b(-4, 1.7, z - 0.2, -3.65, 2.1, z + 0.2, 'engine')
        d.b(-2.6, 2.5, 3.4, -1.8, 2.62, 4.6, 'trim')
        for z in (2.2, 5.6): d.b(-2.9, 2.3, z, -2.6, 3.5, z + 0.3, 'engine')
        return (seal(d, -2.4, 2.6, 2.3) if vault else d).tally(i, 2.5, 5.3, -2.4)
    return draw


def pannier_long(vault):  # a long ribbed case held off the flank on struts
    def draw(i):
        d = Draw(shut(PANNIER, vault), join=FLANK)
        d.loft([(0.8, -3.1, -1.9, 0.5, 2.9), (1.8, -3.1, -1.6, 0.45, 3), (6.2, -3.1, -1.6, 0.45, 3), (7.2, -3.1, -1.9, 0.5, 2.9)], [(0, 0.12, 0.2, 0.5), (0.12, 0.88, 0, 0), (0.88, 1, 0.2, 0.5)], 'hull', 0.5)
        for z in (1.8, 3.1, 4.8, 6.1): d.b(-3.15, 0.4, z, -1.55, 3.06, z + 0.14, 'engine')
        for z in (2.3, 5.6):
            for y in (0.7, 2.6): d.b(-3.9, y, z - 0.1, -3, y + 0.2, z + 0.1, 'engine').b(-4, y - 0.12, z - 0.25, -3.85, y + 0.32, z + 0.25, 'engine')
            slant(d, (-3.9, 0.9, z), (-3.1, 1.7, z), 3, 0.08, 'engine', both=False)
        d.b(-1.62, 1.3, 3.4, -1.5, 2, 4.6, 'trim')
        return (seal(d, -2.4, 3.02, 5.45) if vault else d).tally(i, 3, 3.7, -2.4)
    return draw


def pannier_wide(i):  # a broad case on the flank, ribbed, that narrows on its way out
    d = Draw(PANNIER, join=FLANK)
    for k in range(6):  # six slices from the hull out, each a little lower and a little shorter
        x, t = -3.3 + 0.61 * k, max(0, k - 2) / 3
        d.b(x, 0.45 + 0.42 * t, 0.78 + 0.5 * t, x + 0.61, 3.03 - 0.42 * t, 7.22 - 0.5 * t, 'hull')
    d.b(-3.2, 0.36, 1.1, -1.6, 3.12, 6.9, 'hull')
    for z in (1.8, 3.1, 4.8, 6.1): d.b(-3.25, 0.32, z, -1.5, 3.16, z + 0.14, 'engine').b(-1.5, 0.55, z, -0.75, 2.95, z + 0.14, 'engine').b(-0.8, 0.8, z, 0.4, 2.68, z + 0.14, 'engine')
    for z in (2.3, 5.6):
        for y in (0.7, 2.6): d.b(-3.9, y, z - 0.1, -3.2, y + 0.2, z + 0.1, 'engine').b(-4, y - 0.12, z - 0.25, -3.85, y + 0.32, z + 0.25, 'engine')
        slant(d, (-3.9, 0.9, z), (-3.3, 1.5, z), 2, 0.08, 'engine', both=False)
    return d.b(0.33, 1.3, 3.4, 0.42, 2.1, 4.6, 'trim').tally(i, 3.12, 3.75, -2.5)


BARROW = ('BCC0C0', 'C8923A', '3C3F46', 'FFD88A')


def barrow(long_, vault=False):  # a deep plated crate, its lower corners cut, bands all round
    def draw(i):
        d = Draw(shut(BARROW, vault), join=SIDES); z0, z1 = (8 - long_) / 2, (8 + long_) / 2
        if long_ < 7: d.loft([(z0, -3.15, 3.15, 0.05, 3.45), (4.4, -3.15, 3.15, 0.05, 3.45), (z1, -3.15, 3.15, 1.7, 3.45)], [(0, 0.17, 0.9, 0.9), (0.17, 0.34, 0.4, 0.4), (0.34, 1, 0, 0)], 'hull', 0.4)
        else: d.b(-2.2, 0.05, z0, 2.2, 0.5, z1, 'hull').b(-2.7, 0.5, z0, 2.7, 1.1, z1, 'hull').b(-3.15, 1.1, z0, 3.15, 3.45, z1, 'hull')
        n = int(long_ / 1.3)
        for k in range(n + 1): z = z0 + 0.1 + (long_ - 0.35) * k / n; d.m(3.12, 1.9 if long_ < 7 else 1.15, z, 3.22, 3.4, z + 0.15, 'engine').b(-3.1, 3.42, z, 3.1, 3.5, z + 0.15, 'engine')
        for y in (2, 2.9): d.m(3.12, y, z0 + 0.1, 3.2, y + 0.12, z1 - 0.1, 'trim')
        for z in (z0 - 0.06, z1 - 0.04): d.m(1.6, 1.8, z, 1.75, 3.3, z + 0.1, 'engine').b(-2.9, 2.5, z, 2.9, 2.62, z + 0.1, 'engine')
        return (seal(d, 0, 3.5, 5.7) if vault else d).tally(i, 3.5, 3.7)
    return draw


def barrow_shoulder(i):  # a whole cell of plates, one shoulder cut to a long slope
    d = Draw(BARROW, join=SIDES)
    d.b(-3.7, 0, 0.02, 4, 0.4, 7.98, 'hull').b(-3.98, 0.4, 0.02, 4, 2, 7.98, 'hull')
    for k in range(5): d.b(-3.98, 2 + 0.29 * k, 0.02, 4 - 0.56 * (k + 1), 2.29 + 0.29 * k, 7.98, 'hull')
    for z in (0.3, 3.8, 7.3):
        d.b(-3.9, 3.42, z, 1.15, 3.5, z + 0.25, 'engine').b(3.95, 0.4, z, 4.03, 2, z + 0.25, 'engine').b(-4.03, 0.4, z, -3.95, 3.4, z + 0.25, 'engine')
        for k in range(5): d.b(3.1 - 0.56 * k, 2.2 + 0.29 * k, z, 3.62 - 0.56 * k, 2.34 + 0.29 * k, z + 0.25, 'engine')
    for z in (-0.03, 7.94):
        d.b(-3.4, 0.5, z, 3.5, 0.62, z + 0.09, 'engine').b(-0.5, 1.5, z, 0.5, 1.7, z + 0.09, 'trim')
        for s in (-1, 1): slant(d, (s * 0.6, 1.6, z + 0.045), (s * 3 if s < 0 else 2.3, 2.7, z + 0.045), 6, 0.06, 'engine', both=False); slant(d, (s * 0.6, 1.6, z + 0.045), (s * 3.2, 0.7, z + 0.045), 6, 0.06, 'engine', both=False)
    return d.b(3.96, 0.9, 1.4, 4.04, 1.4, 2.9, 'trim').b(3.96, 0.9, 5, 4.04, 1.4, 6.5, 'trim').b(-2.6, 3.42, 1.6, -0.4, 3.48, 3, 'engine').tally(i, 3.5, 5.4, -1.5)


CREEL = ('DCD6CE', '5A9A88', '3A4A48', '9CFFD8')


def creel(wide, along, vault=False, skin=CREEL):  # crates two high and so many across, between two crossed frames
    def draw(i):
        d = Draw(shut(skin, vault), join=SIDES if wide > 1 else FLANK)
        w, long_ = 2.1, 1.95 * along; x0 = -w * wide / 2 if wide > 1 else -3.6; z0 = 4 - long_ / 2
        for a in range(wide):
            for y in (0.1, 1.8):
                for b in range(along): d.b(x0 + w * a + 0.06, y, z0 + 1.95 * b + 0.06, x0 + w * (a + 1) - 0.06, y + 1.6, z0 + 1.95 * (b + 1) - 0.06, 'hull')
        d.b(x0 + 0.2, 1.65, z0 + 0.2, x0 + w * wide - 0.2, 1.85, z0 + long_ - 0.2, 'engine')
        for b in range(1, along): d.b(x0 + 0.2, 0.3, z0 + 1.95 * b - 0.08, x0 + w * wide - 0.2, 3.2, z0 + 1.95 * b + 0.08, 'engine')
        for x in (x0 - 0.2, x0 + w * wide - 0.02):
            for y in (0.2, 3.1): d.b(x, y, z0 + 0.1, x + 0.22, y + 0.25, z0 + long_ - 0.1, 'trim')
            for z in (z0 + 0.1, z0 + long_ - 0.35): d.b(x, 0.2, z, x + 0.22, 3.35, z + 0.25, 'trim')
            for k in range(5): t = k / 5; d.b(x, 0.4 + 2.6 * t, z0 + 0.3 + (long_ - 0.8) * t, x + 0.2, 0.4 + 2.6 * (t + 0.2), z0 + 0.5 + (long_ - 0.8) * (t + 0.2), 'trim').b(x, 0.4 + 2.6 * t, z0 + long_ - 0.5 - (long_ - 0.8) * (t + 0.2), x + 0.2, 0.4 + 2.6 * (t + 0.2), z0 + long_ - 0.3 - (long_ - 0.8) * t, 'trim')
        if wide == 1: d.b(-4, 1.2, z0 + 0.4, x0 - 0.1, 2.3, z0 + long_ - 0.4, 'engine')
        return (seal(d, x0 + w / 2, 3.42, 5) if vault else d).tally(i, 3.4, 2.7 if along > 2 else 3.7, x0 + w * wide / 2 if wide == 1 else x0 + w / 2)
    return draw


COFFER = ('90764A', 'D8B45A', '4A4030', 'FFD88A')


def coffer_side(vault):  # a long bronze chest on the flank, its keel sloping up and out
    def draw(i):
        d = Draw(shut(COFFER, vault), join=FLANK)
        for y0, y1, x in ((0.2, 0.6, -2.6), (0.6, 1, -1.5), (1, 1.4, -0.5), (1.4, 2.6, -0.02), (2.6, 3, -0.15), (3, 3.27, -0.6)): d.b(-4, y0, 0.02, x, y1, 7.98, 'hull')
        for z in (0.2, 3.9, 7.6): d.b(-0.3, 1.35, z, 0.05, 2.95, z + 0.2, 'trim').b(-3.8, 3.2, z, -0.6, 3.34, z + 0.2, 'trim')
        for z in (1, 4.7): d.b(-0.05, 1.6, z, 0.03, 2.5, z + 2.3, 'engine')
        return (seal(d, -2.2, 3.28, 5.6) if vault else d).tally(i, 3.27, 1.7, -2.2)
    return draw


def coffer_wide(i):  # the same a whole cell wide, its keel in the middle
    d = Draw(COFFER, join=SIDES)
    for y0, y1, x in ((0.02, 0.35, 1.4), (0.35, 0.8, 3), (0.8, 2.8, 4), (2.8, 3.2, 3.85), (3.2, 3.48, 3.4)): d.b(-x, y0, 0.02, x, y1, 7.98, 'hull')
    for z in (0.2, 3.9, 7.6): d.m(3.7, 0.8, z, 4.05, 3.1, z + 0.2, 'trim').b(-3.4, 3.42, z, 3.4, 3.54, z + 0.2, 'trim')
    for z in (0.9, 4.6): d.m(3.95, 1.2, z, 4.03, 2.5, z + 2.5, 'engine')
    return d.b(-0.1, 3.42, 0.2, 0.1, 3.54, 7.8, 'trim').m(1.6, 1.2, -0.04, 1.75, 2.8, 0.06, 'engine').m(1.6, 1.2, 7.94, 1.75, 2.8, 8.04, 'engine').tally(i, 3.48, 1.7, 1.6)


GRAIN = ('8AB4AA', '3E5A58', '34444A', 'FFD88A')


def crossed(d, x, z0, z1):  # a frame with a cross in it, flat on a right flank
    for y in (0.75, 2.55): d.b(x, y, z0, x + 0.13, y + 0.2, z1, 'trim')
    for z in (z0, z1 - 0.2): d.b(x, 0.75, z, x + 0.13, 2.75, z + 0.2, 'trim')
    slant(d, (x + 0.06, 0.9, z0 + 0.2), (x + 0.06, 2.6, z1 - 0.2), 6, 0.08, 'trim', both=False); slant(d, (x + 0.06, 2.6, z0 + 0.2), (x + 0.06, 0.9, z1 - 0.2), 6, 0.08, 'trim', both=False)


def granary_pair(i):  # two padded crates end to end on the flank, a crossed frame over the seam
    d = Draw(GRAIN, join=FLANK)
    for z0 in (0.08, 4.1): d.b(-4, 0.35, z0, -0.13, 3.15, z0 + 3.82, 'hull').b(-3.85, 0.08, z0 + 0.2, -0.3, 3.42, z0 + 3.62, 'hull')
    d.b(-3.8, 0.4, 3.85, -0.4, 3.1, 4.15, 'engine')
    crossed(d, -0.14, 1.7, 3.85); crossed(d, -0.14, 4.15, 6.3)
    for z in (1.9, 5.7): d.b(-2.6, 3.4, z - 0.35, -1.5, 3.47, z + 0.35, 'engine')
    return d.tally(i, 3.42, 2.9, -2)


def granary_vault(i):  # a quarter of a barrel: flat behind and below, round outside, in ribbed plates
    d = Draw(('C4C8CA', '6E7A80', '4A5258', 'FFD88A'), join=['front', 'back', 'left', 'down', 'up'])
    n = 7
    for k in range(n):
        y = 3.5 * k / n; x = -0.6 + 4.6 * math.sqrt(max(0, 1 - ((y + 0.25) / 3.5) ** 2)); d.b(-4, y, 0.02, x, y + 3.5 / n, 7.98, 'hull')
        for z in (0.25, 2.65, 5.05, 7.45): d.b(x - 0.5, y, z, x + 0.07, y + 3.5 / n + (0.03 if k == n - 1 else 0), z + 0.22, 'trim')
    d.b(-3.9, 3.46, 3.9, 0.3, 3.53, 4.1, 'engine')
    for z in (-0.03, 7.94):
        slant(d, (-3.3, 0.5, z + 0.045), (0.6, 2.8, z + 0.045), 7, 0.13, 'trim', both=False); slant(d, (-3.3, 2.8, z + 0.045), (0.6, 0.5, z + 0.045), 7, 0.13, 'trim', both=False)
    return d.tally(i, 3.52, 1.6, -2)


def granary_cut(i):  # a whole cell of panels, its outer upper edge cut off at a slope
    d = Draw(('A9ADAB', '6E7A78', '464C50', 'FFD88A'), join=SIDES)
    d.b(-4, 0.02, 0.02, 4, 1.3, 7.98, 'hull')
    for k in range(5): d.b(-4, 1.3 + 0.435 * k, 0.02, 4 - 0.38 * (k + 1), 1.735 + 0.435 * k, 7.98, 'hull')
    for z in (0.7, 4.5):
        for x in (-3.4, -0.6): d.b(x, 3.45, z, x + 2.3, 3.52, z + 2.8, 'trim')
        d.b(3.95, 0.3, z, 4.03, 1.1, z + 2.8, 'engine').b(3.96, 0.45, z + 0.3, 4.05, 0.95, z + 1.1, 'trim')
    for z in (-0.03, 7.94): d.b(-3.4, 1.9, z, -0.6, 2.9, z + 0.09, 'trim').b(0.2, 0.5, z, 2.8, 1.5, z + 0.09, 'trim').b(-3.4, 0.5, z, -1.2, 1.3, z + 0.09, 'engine')
    for z in (0.05, 3.9, 7.75):
        for k in range(5): d.b(3.45 - 0.38 * k, 1.35 + 0.435 * k, z, 3.72 - 0.38 * k, 1.75 + 0.435 * k, z + 0.2, 'engine')
    return d.tally(i, 3.54, 3.8, -2)


def granary(i):  # four padded crates in a block, a crossed frame over every seam
    d = Draw(GRAIN, join=SIDES)
    for x0 in (-3.95, 0.12):
        for z0 in (0.05, 4.12): d.b(x0, 0.35, z0, x0 + 3.83, 3.15, z0 + 3.83, 'hull').b(x0 + 0.2, 0.1, z0 + 0.2, x0 + 3.63, 3.4, z0 + 3.63, 'hull')
    d.b(-0.12, 0.4, 0.3, 0.12, 3.1, 7.7, 'engine').m(0.12, 0.4, 3.88, 3.7, 3.1, 4.12, 'engine')
    for y in (0.7, 2.65): d.m(3.9, y, 2, 4.03, y + 0.2, 6, 'trim').b(-2, y, -0.03, 2, y + 0.2, 0.1, 'trim').b(-2, y, 7.9, 2, y + 0.2, 8.03, 'trim')
    for e in (2, 5.8): d.m(3.9, 0.7, e, 4.03, 2.8, e + 0.2, 'trim').b(e - 4, 0.7, -0.03, e - 3.8, 2.8, 0.1, 'trim').b(e - 4, 0.7, 7.9, e - 3.8, 2.8, 8.03, 'trim')
    for k in range(4):
        t = 0.45 * k
        for a in (2.2, 4.15): d.m(3.9, 0.9 + t, a + 0.4 * k, 4.02, 1.4 + t, a + 0.45 + 0.4 * k, 'trim').b(a - 4 + 0.4 * k, 0.9 + t, 7.9, a - 3.55 + 0.4 * k, 1.4 + t, 8.02, 'trim')
    wheel(d, 0.9, 3.36, 3.5, 'trim'); rays(d, 0.8, 2.6, 3.36, 3.48, 0.25, 'trim', False)
    return d.tally(i, 3.4, 1.7, 2)


def pantry(paint):  # a painted freight box pushed into a frame that grips it at one side
    def draw(i):
        d = Draw((paint, 'C08A3C', '4A4C50', '8AE0FF'), join=SIDES)
        d.b(-2.9, 0.15, 0.1, 3.75, 3.25, 7.9, 'hull').b(-2.7, 0.08, 0.3, 3.55, 3.33, 7.7, 'hull')
        for k in range(6): d.b(3.7, 0.4, 0.6 + 1.25 * k, 3.82, 3, 1.2 + 1.25 * k, 'hull')
        for k in range(4): d.b(-0.6 + 1.1 * k, 0.4, -0.02, 0 + 1.1 * k, 3, 0.12, 'hull').b(-0.6 + 1.1 * k, 0.4, 7.88, 0 + 1.1 * k, 3, 8.02, 'hull')
        for z in (0.02, 2.2, 4.8, 7.4): d.b(-3.98, 0, z, -3.5, 3.5, z + 0.58, 'engine')
        for y in (0, 3.3):
            for z in (0.02, 2.2, 4.8, 7.4): d.b(-3.98, y, z, -0.6, y + 0.2, z + 0.4, 'engine')
            slant(d, (-3.4, y + 0.1, 0.5), (-1, y + 0.1, 3.8), 6, 0.09, 'trim', both=False); slant(d, (-1, y + 0.1, 4.2), (-3.4, y + 0.1, 7.5), 6, 0.09, 'trim', both=False)
        for z in (0.0, 7.6): d.b(-3.98, 0.02, z, -1.2, 0.35, z + 0.4, 'trim').b(-3.98, 3.15, z, -1.2, 3.48, z + 0.4, 'trim')
        return d.b(3.76, 2, 3.7, 3.88, 2.8, 4.3, 'trim').tally(i, 3.33, 5.7, 1.6)
    return draw


# By line, or line and class, or the mark itself where marks of one line differ.
SERIES = {
    ('Pulseheart reactor', 'A'): pulseheart, ('Knot reactor', 'A'): knot, ('Brightseed reactor', 'A'): spheromak, ('Brightseed reactor', 'B'): fast_ignition, ('Brightseed reactor', 'C'): fusor,
    ('Pinlock reactor', 'B'): pinlock, ('Longcoil reactor', 'B'): longcoil, ('Stormjar reactor', 'B'): stormjar, ('Vice reactor', 'C'): vice, ('Shearwater reactor', 'C'): shearwater, ('Vice Heavy reactor', 'C'): vice_heavy,
    'Gourd cell 1': gourd_three, 'Gourd cell 2': gourd_three, 'Gourd cell 4': gourd_two, 'Cistern cell 3': cistern, 'Cistern cell 5': cistern, 'Flask cell 3': flask(False), 'Flask cell 4': flask(True),
    'Waterskin cell 1': waterskin_pair, 'Waterskin cell 3': waterskin_sleeve, 'Waterskin cell 5': waterskin_hood, 'Great gourd cell 2': great_gourd, 'Great gourd cell 3': great_gourd,
    'Pannier hold 1': pannier_small(False), 'Pannier vault 1': pannier_small(True), 'Pannier vault 2': pannier_long(True), 'Barrow hold 2': barrow(7.96), 'Barrow vault 1': barrow(6.5, True),
    'Creel hold 3': creel(2, 4), 'Creel vault 1': creel(1, 2, True), 'Creel vault 2': creel(1, 4, True), 'Coffer hold 5': coffer_wide, 'Coffer vault 1': coffer_side(True), 'Coffer vault 2': coffer_side(True),
    'Granary hold 4': granary, 'Pantry hold 2': pantry('8A7C64'), 'Pantry hold 3': pantry('2E7496'), 'Pantry hold 4': pantry('3F8A74'), 'Pantry hold 5': pantry('9A2A2E'),
    'Gourd cell 3': gourd_line, 'Cistern cell 1': cistern_four, 'Cistern cell 2': cistern, 'Cistern cell 4': cistern_great, 'Flask cell 1': flask(False, 5.17), 'Flask cell 2': flask(True, 5.17),
    'Waterskin cell 2': waterskin_pair, 'Waterskin cell 4': waterskin_hood, 'Great gourd cell 1': great_gourd,
    'Pannier hold 2': pannier_long(False), 'Pannier hold 3': pannier_wide, 'Pannier hold 4': pannier_wide, 'Barrow hold 1': barrow(6.5), 'Barrow hold 3': barrow_shoulder, 'Barrow hold 4': barrow_shoulder,
    'Creel hold 1': creel(1, 2, skin=(GRAIN[0], *CREEL[1:])), 'Creel hold 2': creel(1, 4), 'Creel hold 4': creel(3, 4), 'Coffer hold 1': coffer_side(False), 'Coffer hold 4': coffer_wide,
    'Granary hold 1': granary_pair, 'Granary hold 2': granary_vault, 'Granary hold 3': granary_cut,
}


def store(name, design, class_, k):
    """The k-th mark, from nought, of its line and class; None if it isn't drawn here."""
    draw = SERIES.get(name) or SERIES.get((design, class_))
    return draw and draw(k).s
