"""The engines, series by series: each drawn by hand to the outline, size and nozzles of the series it answers to. One series is
one shape, whatever the mark."""
import math
from metres import Draw

AMUN = ('E8E6DE', '86683C', '34363C', '7ACCFF')
PANOPTES = ('DEDAD2', 'A8322C', '2A2A30', 'FFA060')
RELADYNE = ('ECEAE4', '8E2622', '2E2C30', 'FFD0E8')
SLAYTON = ('F0F0EA', '8AB04A', '464C48', 'D0FF7A')
ARTEMIS = ('B4BAC0', 'E0A030', '363C44', '9ADCFF')


def amun(i):  # two bronze pods in a white frame
    d = Draw(AMUN)
    d.body([(0, 2, 1.75, 1.45, 1.4), (0.8, 2, 1.75, 1.65, 1.55), (2, 2, 1.75, 1.9, 1.7), (5, 2, 1.75, 1.9, 1.7), (5.9, 2, 1.75, 1.7, 1.55), (6.8, 2, 1.75, 1.2, 1.2)], lambda k: 'engine' if k == 0 else 'trim' if k < 3 else 'hull', n=7, sides=(1, -1))
    d.b(-1.5, 0.5, 1.2, 1.5, 2.5, 6.6, 'engine').b(-1.9, 1, 6.6, 1.9, 2.7, 7.7, 'hull').b(-1.1, 0.7, 7.7, 1.1, 2.3, 8, 'engine')  # the spine and its front plate
    d.b(-1.3, 2.9, 4.4, 1.3, 3.3, 6.8, 'hull').m(0.9, 3.2, 3, 1.4, 3.5, 4.6, 'hull').m(1.4, 3.2, 1.8, 1.9, 3.5, 3.2, 'hull').m(1.3, 3.2, 6.4, 2.2, 3.5, 7, 'hull')  # the Y over the top
    d.b(-0.5, 2.5, 1.6, 0.5, 2.9, 4.4, 'engine').b(-0.3, 2.9, 2, 0.3, 3.1, 3.6, 'hull')
    d.m(3.45, 0.7, 6.2, 3.95, 2.8, 6.8, 'hull').m(2.2, 2.8, 6.2, 3.6, 3.3, 6.8, 'hull').m(1.6, 2.4, 6.8, 3.2, 2.8, 7.4, 'hull').m(2.4, 0.2, 6.2, 3.6, 0.7, 6.8, 'hull').m(3.3, 0.1, 6.8, 3.7, 0.9, 8, 'hull')
    d.m(3.88, 1.3, 3.4, 3.96, 2.1, 4.3, 'hull').b(-0.7, 0.2, 4, 0.7, 0.6, 6.4, 'engine')
    return d.bell(2, 1.75, 1.4).bell(-2, 1.75, 1.4).tally(i, 3.3, 5.6)


def dunn(i):  # a long flat body that opens to eight nozzles in fours
    d = Draw(AMUN, (1, 1, 2))
    d.m(2.2, 0.35, 0.4, 3.9, 3.15, 9.5, 'trim').m(3.9, 0.7, 0.4, 4, 2.8, 9.5, 'trim').m(2.4, 0.1, 0.9, 3.7, 3.4, 9, 'trim')
    for k in range(5): d.m(3.3 - 0.35 * k, 0.4, 9.5 + 1.1 * k, 3.9 - 0.36 * k, 3.1, 10.6 + 1.1 * k, 'trim' if k in (0, 1) else 'hull')
    d.b(-2.4, 0.5, 1, 2.4, 2.4, 10, 'engine').b(-1.9, 0.6, 10, 1.9, 2.6, 15, 'hull').b(-1.6, 0.4, 15, 1.6, 3, 16, 'hull')
    d.m(1.6, 0.2, 13.6, 2.1, 1.2, 16, 'trim').m(1.6, 2.2, 13.6, 2.1, 3.2, 16, 'trim')
    d.b(-1.9, 2.4, 3, 1.9, 2.8, 9.2, 'hull').b(-1.5, 2.6, 10, 1.5, 3, 14.6, 'engine')
    for z in (2.2, 5.6, 9.2, 12.4): d.b(-2.3 + z * 0.06, 2.8, z, 2.3 - z * 0.06, 3.2, z + 0.4, 'hull')
    for k in range(6): d.m(0.2 + 0.32 * k, 2.8, 8.6 - 0.95 * k, 0.62 + 0.32 * k, 3.1, 9.6 - 0.95 * k, 'hull')  # the crossed braces over its back
    for k in range(4): d.m(0.3 + 0.3 * k, 3, 13.2 - 0.8 * k, 0.65 + 0.3 * k, 3.25, 14 - 0.8 * k, 'hull')
    d.m(3.95, 0.6, 5.4, 4.1, 2.9, 9.2, 'hull').m(4.05, 1.1, 2, 4.15, 2.4, 4.4, 'engine')
    for x in (1.75, 3.2):
        for y in (0.95, 2.6):
            for s in (-1, 1): d.b(s * x - 0.6, y - 0.6, 0, s * x + 0.6, y + 0.6, 0.6, 'engine').bell(s * x, y, 0.64, deep=0.6, rim='trim')
    return d.tally(i, 2.8, 6.6)


def amun_dunn(i):  # two great tanks over each other and two lesser at their sides, in a cage of struts
    d = Draw(AMUN, (1, 2, 2))
    for y in (1.85, 5.15): d.body([(0, 0, y, 1.6, 1.55), (1, 0, y, 1.8, 1.75), (3, 0, y, 1.95, 1.8), (9.4, 0, y, 1.85, 1.75), (10.6, 0, y + (3.5 - y) * 0.1, 1.6, 1.45), (11.6, 0, y + (3.5 - y) * 0.2, 1.1, 1)], lambda k: 'hull' if k == 1 else 'trim', n=7)
    d.body([(0, 2.4, 3.5, 1.1, 1.1), (1.2, 2.4, 3.5, 1.45, 1.4), (9.6, 2.4, 3.5, 1.45, 1.4), (10.8, 2.3, 3.5, 0.9, 0.9)], 'trim', n=5, sides=(1, -1))
    d.b(-1.1, 2.4, 1, 1.1, 4.6, 12.4, 'engine')
    d.body([(11.6, 1.45, 3.5, 0.7, 0.7), (12.1, 1.45, 3.5, 1.25, 1.25), (13.5, 1.45, 3.5, 1.25, 1.25), (14, 1.45, 3.5, 0.7, 0.7)], 'hull', n=5, sides=(1, -1))  # round tanks at the head
    d.body([(12, 0, 4.7, 0.6, 0.6), (12.4, 0, 4.7, 0.95, 0.95), (13.6, 0, 4.7, 0.95, 0.95), (14, 0, 4.7, 0.6, 0.6)], 'hull', n=5)
    d.b(-0.8, 2.4, 12.4, 0.8, 4.4, 15.4, 'engine').b(-1.1, 2.2, 15.4, 1.1, 4.8, 16, 'hull')
    for x, y in ((1, 2), (1, 4.7)): d.m(x, y, 14, x + 0.25, y + 0.25, 16, 'hull')
    for k in range(6):  # struts that run back from the head to the hoop
        t = k / 6
        d.m(1.2 + 2.4 * t, 4.7 + 1.1 * t, 14 - 1.2 * k, 1.5 + 2.4 * t, 5 + 1.1 * t, 15.2 - 1.2 * k, 'hull').m(1.2 + 2.4 * t, 2 - 1.1 * t, 14 - 1.2 * k, 1.5 + 2.4 * t, 2.3 - 1.1 * t, 15.2 - 1.2 * k, 'hull')
    for k in range(4): d.m(3.5 - 0.15 * k, 5.7 - 0.55 * k, 7.6 - 0.8 * k, 3.75, 6 - 0.55 * k, 8.5 - 0.8 * k, 'hull').m(3.5 - 0.15 * k, 1 + 0.55 * k, 7.6 - 0.8 * k, 3.75, 1.3 + 0.55 * k, 8.5 - 0.8 * k, 'hull')
    d.m(1.6, 5.9, 7.8, 3.6, 6.1, 8.1, 'hull').m(1.6, 0.9, 7.8, 3.6, 1.1, 8.1, 'hull').b(-0.7, 6.9, 4, 0.7, 7.05, 6, 'hull')
    d.bell(0, 1.85, 1.55, deep=1.1).bell(0, 5.15, 1.55, deep=1.1).bell(2.4, 3.5, 1.1).bell(-2.4, 3.5, 1.1)
    return d.tally(i, 7.05, 4.6)


def slab(d, x, w, columns, ports=()):  # one of the Panoptes boxes: a chequered intake before, cells of fire behind
    top, foot = 6.5, 0.5
    for a, b, k in ((0, 0.5, 0.92), (0.5, 7, 1), (7, 7.4, 0.95)):
        h = (top - foot) / 2 * (k if b < 7.2 else 0.95)
        d.b(x - w * k + 0.5, 3.5 - h, a, x + w * k - 0.5, 3.5 + h, b, 'hull').m2(x, w * k, 3.5 - h + 0.25, a, 0.55, 3.5 + h - 0.25, b, 'hull').m2(x, w * k, 3.5 - h + 0.7, a, 0.25, 3.5 + h - 0.7, b, 'hull', out=0.0)
    d.b(x - w + 0.35, 1, 7.4, x + w - 0.35, 6, 7.5, 'engine')
    c = max(3, round((2 * w - 0.8) / 0.52)); r, cw, ch = 9, (2 * w - 0.8) / max(3, round((2 * w - 0.8) / 0.52)), 5 / 9
    for j in range(r):
        run = [q for q in range(c) if (q + j) % 2 == 0 and not any(a <= x - w + 0.4 + (q + 0.5) * cw <= b for a, b in ports)]
        for q in run: d.b(x - w + 0.4 + q * cw, 1 + j * ch, 7.5, x - w + 0.4 + (q + 1) * cw, 1 + (j + 1) * ch, 7.75, 'hull')
    d.ring(x, 3.5, w * 0.95, 2.85, 7.4, 7.9, 0.35, 'hull', cut=0.55)
    d.ring(x, 3.5, w * 0.96, 2.9, -0.3, 0, 0.3, 'hull', cut=0.55)
    d.b(x - w + 0.5, 0.95, -0.05, x + w - 0.5, 6.05, 0.05, 'engine')
    cell = (2 * w - 0.8) / columns
    for q in range(columns):
        for y in (2.2, 4.8): d.bell(x - w + 0.4 + (q + 0.5) * cell, y, cell / 2 - 0.08, 1.15, deep=0.25, cut=0.12)


def _m2(self, x, w, y0, z0, inset, y1, z1, mat, out=0.0):  # the cut edges of a slab, both sides
    return self.b(x - w + inset - 0.3, y0, z0, x - w + 0.5, y1, z1, mat).b(x + w - 0.5, y0, z0, x + w - inset + 0.3, y1, z1, mat)


Draw.m2 = _m2


def lines(d, x):  # dark seams and red marks down one flank
    a, b = sorted((x, x + math.copysign(0.05, x)))
    for y, z0, z1 in ((5.2, 1.2, 4.2), (5.2, 5, 6.8), (4.1, 0.8, 5.6), (2.3, 1.8, 6.6), (1.4, 0.8, 4)): d.b(a, y, z0, b, y + 0.09, z1, 'engine')
    d.b(a, 5.5, 1.2, b, 6.1, 2.4, 'engine').b(a, 5.5, 5.4, b, 6.1, 6.4, 'engine').b(a, 4.4, 5.8, b, 4.9, 6.4, 'trim').b(a, 1, 1.4, b, 1.3, 2.6, 'trim')


def ares(i):
    d = Draw(PANOPTES, (1, 2, 1)); slab(d, 0, 1.8, 2); lines(d, 1.8); lines(d, -1.8)
    d.m(1.8, 2.6, 1.6, 2, 4.5, 3.2, 'hull').m(2, 3, 2, 2.1, 4.1, 2.8, 'engine').b(-0.8, 6.45, 1.4, 0.8, 6.55, 3, 'engine')
    return d.tally(i, 6.5, 4.4)


def hercules(i):
    d = Draw(PANOPTES, (1, 2, 1)); slab(d, 2.2, 1.65, 2); slab(d, -2.2, 1.65, 2); lines(d, 3.85); lines(d, -3.85)
    d.b(-0.6, 2, 0.8, 0.6, 4.9, 5.6, 'engine').b(-0.6, 4.9, 1.4, 0.6, 5.2, 4.8, 'hull').m(3.85, 2.6, 1.6, 4.02, 4.4, 3.2, 'hull')
    d.b(1.4, 6.45, 1.4, 3, 6.55, 3, 'engine').b(-3, 6.45, 1.4, -1.4, 6.55, 3, 'engine')
    return d.tally(i, 6.5, 4.4, 2.2)


def poseidon(i):
    d = Draw(PANOPTES, (1, 2, 1)); slab(d, 0, 3.7, 4, ports=((-0.75, 0.75),)); lines(d, 3.7); lines(d, -3.7)
    d.b(-0.75, 1, 7.5, 0.75, 6, 7.9, 'hull').b(-0.3, 4.6, 7.9, 0.3, 4.9, 7.95, 'trim').b(-0.06, 1.4, 7.9, 0.06, 4.3, 7.95, 'engine')
    d.m(3.7, 2.3, 1.2, 4, 4.6, 4.8, 'hull').m(4, 2.8, 1.8, 4.1, 4.1, 3.4, 'engine').m(1.2, 6.45, 1.4, 2.8, 6.55, 3, 'engine')
    return d.tally(i, 6.5, 4.4)


def white_dwarf_1(i):  # one smooth pod on four short legs
    d = Draw(RELADYNE)
    d.body([(0, 0, 1.75, 1.3, 1.25), (0.7, 0, 1.75, 1.4, 1.35), (1.7, 0, 1.78, 1.55, 1.5), (2.3, 0, 1.85, 1.65, 1.6), (4.6, 0, 1.85, 1.65, 1.6), (6.2, 0, 1.75, 1.55, 1.5), (7.2, 0, 1.75, 1.25, 1.2), (7.7, 0, 1.75, 0.95, 0.9)], lambda k: 'engine' if k < 1 else 'trim' if k == 1 else 'hull', n=7)
    for k in range(4): d.m(1.3 - 0.1 * k, 1 + 0.45 * k, 0, 1.42 - 0.1 * k, 1.15 + 0.45 * k, 1.6, 'engine')
    d.b(-0.75, 1, 7.7, 0.75, 2.5, 7.8, 'engine').b(-0.65, 1.1, 7.8, 0.65, 2.4, 7.95, 'hull').b(-1, 3.2, 2.4, 1, 3.47, 4.4, 'hull')
    for z in (4.6, 6.1): d.ring(0, 1.8, 1.62, 1.57, z, z + 0.08, 0.2, 'engine')
    for z in (1.9, 3.1, 4.3, 5.6): d.m(0.8, 0, z, 1.1, 0.5, z + 0.35, 'engine')
    d.m(1.6, 2, 2.6, 1.7, 2.4, 3, 'engine')
    return d.bell(0, 1.75, 1.35, deep=0.8).tally(i, 3.45, 3.2)


def white_dwarf_2(i):  # a round tank over a second pod, leaning in, with three nozzles down its back
    d = Draw(RELADYNE, (1, 2, 1), other=True)
    d.body([(0, 0.7, 5.5, 1.1, 1), (1, 0.7, 5.5, 1.35, 1.25), (4.6, 0.7, 5.5, 1.4, 1.3), (6, 0.7, 5.5, 1.35, 1.25), (7.2, 0.7, 5.5, 0.95, 0.9), (7.8, 0.7, 5.5, 0.5, 0.5)], lambda k: 'engine' if k == 0 else 'trim' if k == 2 else 'hull', n=7)
    d.body([(0, -0.6, 1.6, 1.2, 1.15), (1, -0.6, 1.6, 1.5, 1.45), (5.4, -0.6, 1.6, 1.5, 1.45), (6.8, -0.6, 1.6, 1.15, 1.1), (7.4, -0.6, 1.6, 1.1, 1.05)], lambda k: 'engine' if k == 0 else 'hull', n=7)
    d.b(-0.85, 0.85, 7.4, -0.35, 2.35, 7.5, 'engine').b(-1.2, 1, 7.4, 0, 2.2, 7.6, 'engine').b(-1, 1.2, 7.6, -0.2, 2, 7.75, 'hull')
    for k in range(4): d.b(-1.6 + 0.35 * k, 2.6 + 0.55 * k, 0.6, 1 + 0.35 * k, 3.15 + 0.55 * k, 6.2 - 0.5 * k, 'hull')  # the neck between them
    d.b(-1.9, 2, 1.4, -1.4, 3.2, 5.4, 'hull').b(-2.3, 2.3, 2, -1.9, 3, 4.6, 'engine').b(1.2, 2.2, 1.2, 1.9, 3.4, 4.6, 'engine').b(1.6, 2.6, 1.6, 2.7, 2.9, 2, 'hull').b(1.6, 2.6, 3.6, 2.7, 2.9, 4, 'hull').b(2.6, 1.8, 1.4, 2.8, 3.4, 4.2, 'engine')
    d.b(0.4, 4.1, 5, 1, 4.4, 6.8, 'engine').b(1.2, 2.9, 6, 1.5, 4.4, 6.4, 'engine')
    for x, y in ((0.75, 5.5), (0.1, 3.5), (-0.6, 1.55)): d.bell(x, y, 0.95, deep=1)
    return d.tally(i, 6.8, 2, 0.7)


def white_dwarf_3(i):  # a broad pillow with three nozzles in one mouth
    d = Draw(RELADYNE)
    d.body([(0, 0, 1.75, 3.2, 1.45), (0.9, 0, 1.75, 3.4, 1.5), (2, 0, 1.75, 3.65, 1.65), (5.6, 0, 1.75, 3.6, 1.65), (6.8, 0, 1.75, 3.2, 1.45), (7.5, 0, 1.75, 2.5, 1.1), (7.9, 0, 1.75, 1.8, 0.8)], lambda k: 'trim' if k == 0 else 'engine' if k > 4 else 'hull', n=7, p=3)
    for x in (-1.7, 1.55): d.b(x, 3.3, 1.4, x + 0.15, 3.5, 6.2, 'engine')
    for z in (2, 4, 6): d.b(-2.6, 3.32, z, 2.6, 3.47, z + 0.14, 'engine')
    for k in range(3): d.m(0.5 + 0.55 * k, 3.4, 0.4 + 0.3 * k, 0.62 + 0.55 * k, 3.75, 2.2 + 0.3 * k, 'hull')  # small fins
    d.m(3.5, 0.9, 1.6, 3.95, 1.4, 4.8, 'hull').m(3.4, 1.4, 1, 3.8, 2.6, 1.3, 'engine').m(1.8, 1, 7.5, 2.1, 2.5, 7.95, 'engine')
    d.ring(0, 1.75, 3.2, 1.45, -1.2, 0, 0.3, 'hull', cut=0.9)
    for x in (-1.9, 0, 1.9): d.bell(x, 1.75, 0.88, deep=0.9)
    return d.tally(i, 3.4, 5)


def shell(d, rings, n, mat, front, flat):
    """A tall body told by its height: rings are (z0, z1, scale), front gives (left, right) for a height from 0 to 1, and it shrinks towards flat."""
    fx, fy = flat
    for j in range(n):
        out = []
        for z0, z1, k in rings:
            y0, y1 = 7 * j / n, 7 * (j + 1) / n
            a, b = front((j + 0.5) / n)
            r = [round(fx + (a - fx) * k, 2), round(fy + (y0 - fy) * k, 2), z0, round(fx + (b - fx) * k, 2), round(fy + (y1 - fy) * k, 2), z1]
            d.b(*r, mat(z0) if callable(mat) else mat)


def nova(i):  # a flat face to one side, a fat curve to the other
    d = Draw(RELADYNE, (1, 2, 1), other=True)
    front = lambda t: (-3.95 + 1.9 * abs(2 * t - 1) ** 3.2, 3.9 - 0.8 * abs(2 * t - 1) ** 4)
    rings = [(0, 1.1, 0.74), (1.1, 2.3, 0.83), (2.3, 3.6, 0.91), (3.6, 5.2, 0.97), (5.2, 7, 1)]
    shell(d, rings, 9, 'hull', front, (2.2, 3.5))
    shell(d, [(7, 7.6, 0.93)], 9, 'hull', front, (0.6, 3.5))
    for y in (1.2, 2.5, 4.2, 5.5): d.b(3.6, y, 6.6, 4.05, y + 0.4, 7.8, 'hull').b(-3.7, y, 7, -3.3, y + 0.4, 7.8, 'engine')
    d.b(-1.2, 0.9, 7.6, -1.05, 6.1, 7.7, 'engine').b(-3, 3.4, 7.6, 3, 3.55, 7.7, 'engine').b(0.8, 1.6, 7.6, 2.6, 1.72, 7.7, 'engine').b(-0.6, 4.5, 7.6, 0.4, 5, 7.7, 'trim').b(1.4, 2.4, 7.6, 1.9, 2.9, 7.7, 'trim')
    d.b(-1.6, 6.75, 7, -0.6, 7, 7.9, 'engine').b(1, 6.75, 7, 2, 7, 7.9, 'engine').b(-1, 0, 7, 2, 0.2, 7.8, 'engine')
    for y in (2.2, 3, 3.8): d.b(-4.02, y, 5.8, -3.85, y + 0.4, 6.3, 'engine')
    for y in (1, 2.6, 4.2, 5.8): d.b(3.75, y, 1.2 + 0.5 * (y > 2), 4.05, y + 0.3, 6.4, 'hull')
    d.b(0.4, 6.7, 3, 1.4, 6.95, 4.4, 'engine').b(3.2, 2.8, -0.4, 4, 4.2, 1.4, 'hull').b(-2.2, 0.9, 0, 3.4, 6.1, 0.1, 'engine')
    for y in (1.75, 5.25): d.ring(2.5, y, 0.6, 0.6, -0.25, 0, 0.14, 'hull')
    for x, y in ((-1.35, 3.5), (0.35, 4.7), (0.35, 2.3)): d.bell(x, y, 0.85, deep=0.6)
    return d.tally(i, 6.9, 5.8)


def supernova(i):  # a great drum on a square foot, six nozzles in a ring
    d = Draw(('B8B4A0', '6A6C5E', '34363A', 'FFD0E8'), (1, 2, 1))
    d.body([(0, 0, 3.55, 3.1, 3), (1.4, 0, 3.55, 3.4, 3.2), (3, 0, 3.55, 3.7, 3.4), (5, 0, 3.55, 3.85, 3.5), (6.8, 0, 3.55, 3.85, 3.5), (7.4, 0, 3.55, 3.5, 3.2)], lambda k: 'trim' if k == 3 else 'hull', n=11)
    d.m(2, 0.2, 2.6, 3.7, 2.6, 7.4, 'hull').m(3.3, 0.3, 1.2, 3.95, 1.8, 7.4, 'hull').m(3.6, 1.8, 4.4, 3.98, 2.9, 7.4, 'hull')
    for z in (2, 3.1, 4.2, 5.3, 6.4): d.m(3.95, 0.45, z, 4.05, 1.7, z + 0.15, 'engine')
    for y in (0.7, 1.4): d.m(3.95, y, 1.8, 4.05, y + 0.12, 6.8, 'engine')
    # its face: two windows and an arch under a pale brow
    d.m(1.2, 3.4, 7.4, 2.9, 5.2, 7.55, 'engine').m(0.9, 4.2, 7.4, 2.2, 5.9, 7.56, 'engine').b(-1.1, 5.4, 7.4, 1.1, 6.4, 7.6, 'hull').b(-0.8, 2.6, 7.4, 0.8, 5.4, 7.6, 'hull')
    for k in range(5): d.m(0.5 * k, 2.3 - 0.4 * k, 7.55, 0.5 * k + 0.7, 2.7 - 0.4 * k, 7.75, 'hull')
    d.b(-1.6, 0.4, 7.4, 1.6, 1.5, 7.5, 'trim').b(-0.9, 1.5, 7.4, 0.9, 2, 7.5, 'trim').m(0.7, 6.8, 6.9, 1.3, 7.2, 7.9, 'hull')
    for x in (0, 1.7): d.m(x, 6.8 - 0.45 * (x > 0), 1.2, x + 0.12, 7.03 - 0.42 * (x > 0), 5, 'engine')
    for x, y in ((3.55, 4.6), (3, 5.6)): d.m(x, y, 2.6, x + 0.25, y + 0.12, 6.6, 'engine')
    d.ring(0, 3.55, 3.05, 2.95, -0.7, 0, 0.35, 'hull', cut=1.3).b(-2.5, 1.2, 0, 2.5, 5.9, 0.08, 'engine')
    for k in range(6): d.bell(1.75 * math.cos(math.pi * k / 3), 3.55 + 1.7 * math.sin(math.pi * k / 3), 0.68, deep=0.55, rim='hull')
    return d.tally(i, 7.05, 5.6)


def plate(d, wide, y0, y1, z0, z1):  # the pipes and round lid on the front of a Slayton engine
    d.b(-wide, y0, z0, wide, y1, z0 + 0.3, 'engine')
    y, r = (y0 + y1) / 2, 1.15
    d.b(-r, y - r * 0.55, z0 + 0.3, r, y + r * 0.55, z1, 'hull').b(-r * 0.6, y - r, z0 + 0.3, r * 0.6, y + r, z1, 'hull')
    for s in (-0.9, 0.55): d.m(1.4, y + s, z0 + 0.3, 2.5, y + s + 0.35, z1 - 0.1, 'hull')
    d.m(2.3, y - 0.9, z0 + 0.3, 2.7, y + 0.9, z1 - 0.2, 'hull').m(2.9, y - 0.35, z0 + 0.3, 3.4, y + 0.35, z1, 'hull').m(2.9, y0, z0 + 0.3, 3.3, y0 + 0.4, z1, 'hull').m(2.9, y1 - 0.4, z0 + 0.3, 3.3, y1, z1, 'hull')


def lying(d, x, y, w, h, bars, deep):  # a wide mouth with bars across it
    d.ring(x, y, w * 0.85, h * 0.85, 0, 0.6, 0.25, 'engine').bell(x, y, w, h, deep=deep, rim='hull')
    for k in range(bars): d.b(x + (k - (bars - 1) / 2) * 0.6 - 0.09, y - h * 0.8, -deep * 0.8, x + (k - (bars - 1) / 2) * 0.6 + 0.09, y + h * 0.8, -0.05, 'engine')


def slayton_a(i):  # a flat white box, one mouth bigger than the other
    d = Draw(SLAYTON)
    d.b(-3.5, 0.05, 0.6, 3.5, 3.45, 7.4, 'hull').m(3.5, 0.45, 0.6, 3.95, 3.05, 7.4, 'hull').b(-3.6, 0.4, 0, 3.8, 3.1, 0.6, 'engine')
    d.m(3.2, 0.3, 7.2, 4, 3.2, 7.7, 'hull')
    plate(d, 3.3, 0.4, 3.1, 7.4, 8)
    for y in (0.8, 1.7, 2.6): d.b(-3.9, y, 0, -1.7, y + 0.12, 0.7, 'hull')
    d.b(-3.4, 3.42, 5.6, 3.4, 3.5, 5.7, 'engine').b(-3.4, 3.42, 2, 3.4, 3.5, 2.1, 'engine').m(3.95, 1.2, 1.2, 4, 1.3, 6.8, 'engine').m(3.95, 2.1, 3, 4, 2.5, 4.6, 'trim')
    lying(d, 2, 1.7, 1.6, 0.95, 2, 0.7); lying(d, -1.35, 1.7, 1, 0.75, 1, 0.5)
    return d.tally(i, 3.45, 3.6)


def slayton_b(i):  # the same between two long lids, with two equal mouths
    d = Draw(SLAYTON)
    d.b(-3.9, 0.7, 0.3, 3.9, 2.8, 7.4, 'hull')
    for lo in (True, False):
        for w, k in ((3.95, 0.45), (3.2, 0.2), (2, 0.02)):
            y0, y1 = (k, 0.75) if lo else (2.75, 3.5 - k)
            d.b(-w, y0, -0.9, w, y1, 7.5, 'hull')
        for z in (0.6, 3, 5.4): d.b(-3.2, 0 if lo else 3.45, z, 3.2, 0.05 if lo else 3.52, z + 0.1, 'engine')
    plate(d, 3.4, 0.4, 3.1, 7.4, 8)
    d.b(-3.7, 0.8, 0, 3.7, 2.7, 0.3, 'engine').m(3.9, 1.5, 1.4, 3.98, 2, 4.4, 'trim').m(1.4, 3.48, -0.6, 1.5, 3.54, 2, 'engine')
    lying(d, 1.95, 1.75, 1.7, 0.95, 2, 0.7); lying(d, -1.95, 1.75, 1.7, 0.95, 2, 0.7)
    return d.tally(i, 3.5, 4)


def slayton_c(i):  # two cells high, its corners cut, with three tall slots of fire
    d = Draw(SLAYTON, (1, 2, 1))
    for z0, z1, w in ((0, 5.2, 0.0), (5.2, 6.4, 0.3), (6.4, 7.3, 0.6)):
        d.b(-2.3, 0.05, z0, 2.3, 6.95, z1, 'hull').m(2.3, 0.7 - 0.2 * w, z0, 3.2 - w, 6.3 + 0.2 * w, z1, 'hull').m(3.2 - w, 1.5, z0, 3.98 - w, 5.5, z1, 'hull')
    d.b(-2.7, 0.5, 7.3, 2.7, 6.5, 7.45, 'engine')
    for y in (1.9, 5.1): d.b(-1.2, y - 0.7, 7.45, 1.2, y + 0.7, 7.9, 'hull').b(-0.7, y - 1.15, 7.45, 0.7, y + 1.15, 7.9, 'hull')
    for y in (0.7, 3.2, 5.7): d.m(1.7, y, 7.45, 2.5, y + 0.6, 7.95, 'hull')
    d.m(1.5, 1.3, 7.45, 1.8, 5.7, 7.8, 'engine')
    for k in range(4): d.m(0.7 + 0.4 * k, 6.93, 1.8, 0.85 + 0.4 * k, 7.12, 6.6, 'engine').m(0.7 + 0.4 * k, -0.1, 1.8, 0.85 + 0.4 * k, 0.07, 6.6, 'engine')
    for y in (2.2, 3.4, 4.6): d.m(3.95, y, 0.4, 4.02, y + 0.1, 4.8, 'engine')
    d.m(3.95, 3.8, 1.4, 4.03, 4.3, 3, 'trim')
    d.ring(0, 3.5, 3.7, 3.4, -1, 0, 0.2, 'hull', cut=1.5).b(-3, 0.9, 0, 3, 6.1, 0.08, 'engine')
    for x in (-1.7, 0, 1.7): d.bell(x, 3.5, 0.62, 2.7 if x == 0 else 2.55, deep=1.1, cut=0.4)
    for y in (2, 3.5, 5): d.m(2.3, y, -0.9, 3.5, y + 0.1, 0, 'engine')
    return d.tally(i, 6.95, 3.2)


FLANKS, STACK = ['front', 'left', 'right'], ['front', 'up', 'down']
SERIES = {  # by line and class: up to which mark, its shape, and the sides it joins on
    ('Skimmer engine', 'A'): [(99, amun, STACK)], ('Skimmer engine', 'B'): [(99, dunn, STACK)], ('Skimmer engine', 'C'): [(99, amun_dunn, STACK)],
    ('Marlin engine', 'A'): [(99, ares, FLANKS)], ('Marlin engine', 'B'): [(99, hercules, FLANKS)], ('Marlin engine', 'C'): [(99, poseidon, FLANKS)],
    ('Pearl engine', 'A'): [(3, white_dwarf_1, ['front', 'left', 'down']), (7, white_dwarf_2, ['front', 'left']), (99, white_dwarf_3, ['front', 'left'])],
    ('Pearl engine', 'B'): [(99, nova, ['front', 'left'])], ('Pearl engine', 'C'): [(99, supernova, ['front', 'left', 'down'])],
    ('Dayfly engine', 'A'): [(99, slayton_a, FLANKS)], ('Dayfly engine', 'B'): [(99, slayton_b, FLANKS)], ('Dayfly engine', 'C'): [(99, slayton_c, FLANKS)],
}


def engine(design, class_, k):
    """The k-th mark, from nought, of its line and class."""
    first = 0
    for end, draw, join in SERIES[design, class_]:
        if k < end: return draw(k - first).engine(join)
        first = end
