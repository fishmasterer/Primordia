"""The star drives, series by series: ribbed blocks about a core, held in a frame, each drawn by hand to the outline and size of
the series it answers to. One series is one shape, whatever the mark."""
import math
from metres import Draw

SPOOL = {'do': 'glow', 'on': 'spool', 'from': 0.6, 'to': 1}
WHIRL = {'do': 'spin', 'on': 'spool', 'to': 24}
DEEP = ('EAEEF0', '4A7A9A', '3C4854', '8AF0FF')
NOVA = ('DCD6C8', '7A5AA8', '444050', 'C89AFF')
RELADYNE = ('E8E2D4', 'A0603A', '4A4240', 'FFC070')
SLAYTON = ('F0EEE8', '5AA880', '4A5852', '9AFFC8')
VIGIL = ('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0')


def core(d, y, r, z0, z1):
    """What turns and lights when the drive fills."""
    return d.b(-r, y - r, z0, r, y + r, z1, 'glow', SPOOL, WHIRL).b(-r * 0.6, y - r * 0.6, z0 - 0.25, r * 0.6, y + r * 0.6, z1 + 0.25, 'engine')


def block(d, x0, x1, y0, y1, z0, z1, cut, mat='hull'):
    """One rib on each side, with its outer corners cut in two steps."""
    return d.m(x0, y0, z0, x1 - cut, y1, z1, mat).m(x1 - cut, y0 + cut * 0.25, z0, x1 - cut * 0.5, y1 - cut * 0.25, z1, mat).m(x1 - cut * 0.5, y0 + cut * 0.6, z0, x1, y1 - cut * 0.6, z1, mat)


def ribs(d, x0, x1, y0, y1, z0, z1, n, cut, gap=0.25):
    """Rib after rib along the drive, with a darker, narrower one showing between them."""
    step = (z1 - z0 + gap) / n
    for k in range(n): block(d, x0, x1, y0, y1, z0 + k * step, z0 + (k + 1) * step - gap, cut)
    return block(d, x0 + 0.1, x1 - 0.2, y0 + 0.2, y1 - 0.2, z0 + 0.05, z1 - 0.05, cut, 'engine')


def lid(d, w, y0, y1, z0, z1, cut, mat='hull'):
    """A flat plate over one end with its corners cut."""
    return d.b(-w + cut, y0, z0, w - cut, y1, z1, mat).m(w - cut, y0 + cut * 0.3, z0, w - cut * 0.45, y1 - cut * 0.3, z1, mat).m(w - cut * 0.45, y0 + cut * 0.65, z0, w, y1 - cut * 0.65, z1, mat)


def disc(d, y, r, z0, z1, mat='hull'):
    return d.b(-r * 0.92, y - r * 0.4, z0, r * 0.92, y + r * 0.4, z1, mat).b(-r * 0.72, y - r * 0.72, z0, r * 0.72, y + r * 0.72, z1, mat).b(-r * 0.4, y - r * 0.92, z0, r * 0.4, y + r * 0.92, z1, mat)


def slant(d, a, b, n, t=0.12, mat='hull', both=True):
    """A strut from a to b, in n steps."""
    flat = a[2] == b[2]  # straight across the ship: as thick along it as it is high
    for k in range(n):
        p, q = [a[i] + (b[i] - a[i]) * k / n for i in range(3)], [a[i] + (b[i] - a[i]) * (k + 1) / n for i in range(3)]
        lo, hi = [min(p[i], q[i]) - (t if i < 2 or flat else 0) for i in range(3)], [max(p[i], q[i]) + (t if i < 2 or flat else 0) for i in range(3)]
        (d.m if both else d.b)(*lo, *hi, mat)
    return d


def helios(i):  # two ribbed halves with an open middle, and a long arm behind each
    d = Draw(DEEP)
    ribs(d, 0.75, 2.7, 0, 3.5, 2.8, 7.6, 3, 0.8)
    core(d, 1.75, 0.65, 3, 7.2)
    d.m(0.75, 0.1, 7.6, 2, 3.4, 7.85, 'hull').m(2, 0.7, 7.6, 2.6, 2.8, 7.85, 'hull').b(-0.75, 0.15, 7.5, 0.75, 0.6, 7.9, 'engine').b(-0.75, 2.9, 7.5, 0.75, 3.35, 7.9, 'engine')
    d.m(2.7, 1, 2.4, 3.4, 2.5, 7.8, 'engine').m(3.4, 1.15, 3.6, 4, 2.35, 7.2, 'hull').m(3.4, 1.4, 1.2, 3.8, 2.1, 3.6, 'hull')
    for y in (1.2, 2.1): d.m(3, y, 0.1, 3.35, y + 0.25, 2.8, 'hull')
    d.m(3, 1.2, 0.05, 3.35, 2.35, 0.35, 'trim')
    d.m(1.9, 3.1, 1.6, 2.1, 3.35, 2.8, 'hull').m(1.9, 0.15, 1.6, 2.1, 0.4, 2.8, 'hull').b(-2.1, 3.1, 1.5, 2.1, 3.35, 1.7, 'hull').b(-2.1, 0.15, 1.5, 2.1, 0.4, 1.7, 'hull')
    slant(d, (2.1, 3.2, 2.6), (3.2, 2.3, 0.4), 4); slant(d, (2.1, 0.3, 2.6), (3.2, 1.2, 0.4), 4)
    d.m(1.35, 3.48, 3.2, 1.75, 3.55, 7, 'trim')
    return d.tally(i, 3.45, 5.6, 1.5)


def aurora(i):  # broad and low, its wide pods ribbed fore and aft of a solid waist
    d = Draw(DEEP)
    ribs(d, 1.9, 3.7, 0.35, 3.15, 0.3, 2.9, 2, 0.7); ribs(d, 1.9, 3.7, 0.35, 3.15, 5.1, 7.7, 2, 0.7)
    d.b(-1.9, 0, 2.7, 1.9, 3.5, 5.3, 'hull').b(-1.9, 0.4, 0.15, 1.9, 3.1, 0.5, 'hull').b(-1.9, 0.4, 7.5, 1.9, 3.1, 7.85, 'hull')
    d.m(0.6, 0.3, 0.5, 1.9, 3.2, 2.7, 'engine').m(0.6, 0.3, 5.3, 1.9, 3.2, 7.5, 'engine')
    core(d, 1.75, 0.6, 0.6, 2.6); core(d, 1.75, 0.6, 5.4, 7.4)
    d.m(3.7, 0.9, 2.7, 4.3, 2.6, 5.3, 'hull').m(4.3, 1.2, 3.1, 4.6, 2.3, 4.9, 'trim').m(3.7, 1.1, 0.5, 4.4, 2.4, 2.5, 'hull').m(3.7, 1.1, 5.5, 4.4, 2.4, 7.5, 'hull')
    for z in (0.9, 1.7, 6, 6.8): d.m(4.35, 1.2, z, 4.6, 2.3, z + 0.35, 'engine')
    for y in (0.2, 3.1): d.m(1.9, y, 0.2, 2.1, y + 0.2, 7.8, 'trim').b(-1.9, y, 1.4, 1.9, y + 0.2, 1.7, 'hull').b(-1.9, y, 6.3, 1.9, y + 0.2, 6.6, 'hull')
    slant(d, (2.2, 3.15, 0.2), (4.2, 2.4, 0.2), 4, 0.1); slant(d, (2.2, 0.35, 7.7), (4.2, 1.1, 7.7), 4, 0.1)
    return d.tally(i, 3.5, 3.8)


def apollo(i):  # two cells high: a lattice of leaning squares at either end, blocks on the corners and slanting guards
    d = Draw(DEEP, (1, 2, 1))
    mid = 3.35
    core(d, mid, 1.1, 1, 7)
    for z0, z1 in ((0.1, 0.8), (7.2, 7.9)):
        lid(d, 3, mid - 2.7, mid + 2.7, z0 + 0.15, z1 - 0.15, 2, 'engine')
        for a in range(-2, 3):  # each pane stands on its corner: three boxes, wider to the middle
            for b in range(-2, 3):
                if (a + b) % 2: continue
                x, y = a * 1.15, mid + b * 1.02
                if abs(a) + abs(b) > 2: continue
                for w, h in ((0.98, 0.24), (0.68, 0.54), (0.34, 0.82)): d.b(x - w, y - h, z0, x + w, y + h, z1, 'hull')
    for z0, z1 in ((0.9, 2.5), (2.8, 4.5)): arch(d, 3.55, 3.05, 1.05, z0, z1, 'hull', mid)
    arch(d, 3.35, 2.9, 0.95, 1, 4.4, 'engine', mid)
    for s in (-1, 1):
        a, b = sorted((mid + s * 2.4, mid + s * 2.85))
        d.m(3.5, a, 0.05, 3.95, b, 7.95, 'hull')
        for k in range(5): d.m(1.6 + 0.4 * k, _span(mid, s, 1, 2.75 - 0.36 * k, 3.15 - 0.36 * k)[0], 4.5 + 0.55 * k, 2.3 + 0.4 * k, _span(mid, s, 1, 2.75 - 0.36 * k, 3.15 - 0.36 * k)[1], 5.6 + 0.55 * k, 'hull')  # the guards, slanting out to the bow
        for z in (0.05, 7.45): d.m(1.3, a, z, 3.7, b, z + 0.5, 'hull')
    d.m(3.5, mid - 0.7, 0.8, 3.85, mid + 0.7, 4.6, 'engine').m(3.8, mid - 0.2, 0.4, 3.95, mid + 0.2, 7.6, 'trim')
    return d.tally(i, 6.4, 3)


def nova_1(i, skin=NOVA):  # two halves about a round hub, between two long armoured rails
    d = Draw(skin)
    ribs(d, 0.8, 2.6, 0, 3.4, 3.1, 7.4, 3, 0.75)
    d.m(0.8, 0.05, 7.4, 1.9, 3.45, 7.75, 'hull').m(1.9, 0.5, 7.4, 2.6, 3, 7.75, 'hull')
    disc(d, 1.75, 1.2, 7.1, 7.6, 'engine'); disc(d, 1.75, 0.8, 7.6, 7.85); disc(d, 1.75, 1.3, 2.9, 3.4, 'engine')
    core(d, 1.75, 0.65, 3.5, 7)
    for y0, y1 in ((0.45, 1.4), (2.05, 3)): d.m(2.75, y0, 0.6, 3.3, y1, 7.9, 'hull').m(2.75, y0 + 0.25, 0.1, 3.3, y1 - 0.25, 0.6, 'hull')
    d.m(2.6, 1.3, 2.9, 3.2, 2.2, 7.6, 'engine')
    for z in (3.4, 4.6, 5.8, 7): d.m(3.2, 1.4, z, 3.37, 2.05, z + 0.5, 'trim')
    for y in (0.05, 3.2):  # a hoop at the back, tied to the rails
        d.b(-1.9, y, 0.9, 1.9, y + 0.22, 1.15, 'hull').m(1.7, y, 1.1, 1.9, y + 0.22, 3.2, 'hull')
        slant(d, (1.9, y + 0.11, 1), (2.9, 0.6 if y < 1 else 2.8, 1), 3, 0.11)
    return d.tally(i, 3.38, 5.2, 1.5)


def nova_2(i):  # ribs between two solid lids, with struts crossing behind
    d = Draw(NOVA)
    lid(d, 3.3, 0.15, 3.35, 7.55, 7.95, 1.1); lid(d, 3.3, 0.15, 3.35, 0.05, 0.45, 1.1)
    ribs(d, 0.7, 2.8, 0.1, 3.4, 3.4, 7.4, 3, 0.8)
    core(d, 1.75, 0.6, 0.7, 7.3)
    for s in (0.25, 3.1): d.m(2, s, 0.4, 2.2, s + 0.2, 3.5, 'hull')
    slant(d, (3.2, 0.8, 0.4), (3.2, 2.6, 7.6), 7, 0.14); slant(d, (3.2, 2.6, 0.4), (3.2, 0.8, 7.6), 7, 0.14)
    d.m(3.05, 1.55, 0.4, 3.25, 1.95, 7.6, 'trim').m(2.8, 1.1, 3.4, 3.1, 2.4, 7.4, 'engine')
    for x in (0, 1.2): d.m(x, 0.35, 7.92, x + 0.08, 3.15, 8, 'engine').m(x, 0.35, 0, x + 0.08, 3.15, 0.08, 'engine')
    for y in (1.2, 2.3): d.b(-2.9, y, 7.92, 2.9, y + 0.08, 8, 'engine').b(-2.9, y, 0, 2.9, y + 0.08, 0.08, 'engine')
    return d.tally(i, 3.4, 5.2, 1.4)


def cage(d, w, top):
    """The frame of a tall drive: a slab of girders over it and under it, crossing in a hub, and closed round its edge."""
    for y0, y1 in ((0, 0.5), (top - 0.5, top)):
        for z in (0.05, 7.4): d.b(-w + 1, y0, z, w - 1, y1, z + 0.55, 'hull')
        for z in (0.4, 6.9): d.m(w - 1.2, y0, z, w - 0.4, y1, z + 0.7, 'hull')
        d.m(w - 0.6, y0, 1, w, y1, 7, 'hull').b(-0.9, y0, 3.2, 0.9, y1, 4.8, 'hull').b(-0.3, y0 + 0.05, 0.4, 0.3, y1 - 0.05, 7.6, 'trim')
        for k in range(4): d.m(0.7 + 0.55 * k, y0, 2.8 - 0.65 * k, 1.6 + 0.55 * k, y1, 3.7 - 0.65 * k, 'hull').m(0.7 + 0.55 * k, y0, 4.3 + 0.65 * k, 1.6 + 0.55 * k, y1, 5.2 + 0.65 * k, 'hull')
    return d


def arch(d, w, h, thick, z0, z1, mat, mid=3.5):
    """An eight-sided ring round the middle of a tall drive: half as wide as w, half as high as h."""
    d.m(w - thick, mid - h * 0.42, z0, w, mid + h * 0.42, z1, mat)
    for s in (-1, 1):
        for a, b, c, e in ((0.0, 0.5, 0.68, 1.0), (0.4, 0.74, 0.55, 0.86), (0.6, 0.9, 0.38, 0.7)): d.m(w * a, _span(mid, s, h, c, e)[0], z0, w * b, _span(mid, s, h, c, e)[1], z1, mat)
    return d


def _span(mid, s, h, a, b):
    return sorted((mid + s * h * a, mid + s * h * b))


def nova_3(i):  # two cells high: an eight-sided ring of blocks about a square column, between two girdered slabs
    d = Draw(NOVA, (1, 2, 1)); cage(d, 3.85, 7)
    for k in range(3): arch(d, 3.6, 2.95, 1, 0.8 + 1.35 * k, 1.95 + 1.35 * k, 'hull')
    arch(d, 3.4, 2.8, 0.9, 0.9, 4.6, 'engine')
    d.b(-1.45, 1.9, 0.2, 1.45, 5.1, 0.9, 'hull').b(-1.45, 1.9, 7, 1.45, 5.1, 7.8, 'hull').m(1.15, 2, 0.9, 1.4, 5, 7, 'engine'); core(d, 3.5, 1, 1, 6.9)
    d.m(3.6, 3.15, 0.1, 3.95, 3.85, 7.9, 'trim').m(1.4, 3.2, 7.2, 3.7, 3.8, 7.6, 'hull').m(1.4, 3.2, 0.3, 3.7, 3.8, 0.7, 'hull')
    for s in (-1, 1): slant(d, (3.7, 3.5, 7.6), (3, 3.5 + 3.1 * s, 7.6), 6, 0.24); slant(d, (3.7, 3.5, 0.3), (3, 3.5 + 3.1 * s, 0.3), 6, 0.24)
    for z in (7.78, 0.12): d.b(-1.2, 3.46, z, 1.2, 3.54, z + 0.08, 'engine').b(-0.04, 2.1, z, 0.04, 4.9, z + 0.08, 'engine')
    return d.tally(i, 7, 4.9)


def beta(i):  # round hub, two thick halves, a girdered lid and a clamp out on either flank
    d = Draw(RELADYNE)
    block(d, 1, 3.1, 0.1, 3.3, 2.6, 7.8, 0.7); block(d, 1, 3.1, 0.1, 3.3, 5.1 - 0.05, 5.15, 0.7, 'engine')
    ribs(d, 1.1, 2.9, 0.2, 3.2, 2.7, 7.6, 2, 0.7)
    disc(d, 1.75, 1.15, 7.4, 7.95); disc(d, 1.75, 1.15, 0.3, 0.8); core(d, 1.75, 0.7, 1, 7.2)
    for y0, y1 in ((0, 0.25), (3.25, 3.5)):
        d.b(-2.6, y0, 0.05, 2.6, y1, 0.4, 'hull').b(-2.6, y0, 7.5, 2.6, y1, 7.9, 'hull').m(2.3, y0, 0.2, 2.7, y1, 7.8, 'hull').b(-1.1, y0, 3.2, 1.1, y1, 4.8, 'hull').b(-0.6, y0, 4.8, 0.6, y1, 7.6, 'hull')
        for k in range(4): d.m(0.7 + 0.45 * k, y0, 3 - 0.75 * k, 1.3 + 0.45 * k, y1, 3.9 - 0.75 * k, 'hull')
    d.m(3.1, 1.3, 0.9, 3.5, 2.2, 7.4, 'engine').m(3.5, 0.3, 6.6, 3.8, 3.2, 7.4, 'hull').m(3.5, 0.3, 0.3, 3.8, 3.2, 1.1, 'hull').m(3.5, 1.45, 1.1, 3.95, 2.05, 6.6, 'trim')
    for z in (2.9, 4, 5.1): d.m(3.1, 0.9, z, 3.6, 2.6, z + 0.4, 'engine')
    return d.tally(i, 3.5, 4)


def gamma(i):  # two cells high: a ring of blocks with a free disc in its middle, in a cage of struts
    d = Draw(RELADYNE, (1, 2, 1)); cage(d, 3.95, 7)
    for z0, z1 in ((2.7, 4.2), (4.5, 6), (6.3, 7.4)): arch(d, 3.5, 3, 1.15, z0, z1, 'hull')
    arch(d, 3.3, 2.9, 1.05, 2.8, 7.3, 'engine')
    disc(d, 3.5, 1.45, 7.2, 7.85); disc(d, 3.5, 1.45, 0.3, 0.9); core(d, 3.5, 1, 1.1, 7)
    for z in (7.4, 0.35): d.b(-0.25, 0.3, z, 0.25, 2.2, z + 0.4, 'trim').b(-0.25, 4.8, z, 0.25, 6.7, z + 0.4, 'trim')
    for s in (-1, 1): slant(d, (3.75, 3.5, 4.4), (3.75, 3.5 + 3 * s, 7.5), 5, 0.24); slant(d, (3.75, 3.5, 3.8), (3.75, 3.5 + 3 * s, 0.5), 5, 0.24)
    for z in (0.05, 7.4): d.m(3.4, 0.3, z, 3.95, 2.7, z + 0.55, 'hull').m(3.4, 4.3, z, 3.95, 6.7, z + 0.55, 'hull')
    d.m(3.5, 2.8, 3.2, 3.98, 4.2, 5, 'trim')
    return d.tally(i, 7, 4.9)


def hoops(d, zs, w, top, cut):
    """Thin hoops round a drive, their corners cut, tied together by four long rods."""
    for z in zs:
        d.b(-w + cut, 0, z, w - cut, 0.18, z + 0.2, 'trim').b(-w + cut, top - 0.18, z, w - cut, top, z + 0.2, 'trim').m(w - 0.18, cut * 0.9, z, w, top - cut * 0.9, z + 0.2, 'trim')
        for y0, y1 in ((0.1, cut * 0.9), (top - 0.1, top - cut * 0.9)): slant(d, (w - cut, y0, z), (w - 0.1, y1, z + 0.2), 3, 0.08, 'trim')
    return d.m(w - cut - 0.1, 0, zs[0], w - cut + 0.1, 0.18, zs[-1], 'trim').m(w - cut - 0.1, top - 0.18, zs[0], w - cut + 0.1, top, zs[-1], 'trim')


def sgd_1(i):  # three pairs of ribs between two eight-sided lids, in hoops
    d = Draw(SLAYTON)
    lid(d, 3.35, 0.15, 3.35, 7.5, 7.9, 1.2); lid(d, 3.35, 0.15, 3.35, 0.1, 0.5, 1.2)
    for z0, z1 in ((0.9, 2.2), (3.1, 4.9), (5.8, 7.1)): block(d, 0.7, 3.1, 0.1, 3.4, z0, z1, 0.9)
    block(d, 0.8, 2.8, 0.35, 3.15, 0.6, 7.4, 0.8, 'engine'); core(d, 1.75, 0.6, 0.7, 7.3)
    d.ring(0, 1.75, 0.95, 0.95, 7.9, 7.98, 0.12, 'engine', cut=0.4)
    for s in (-1, 1): d.m(1.7, 1.75 + s * 0.55 - 0.06, 7.9, 2.6, 1.75 + s * 0.55 + 0.06, 7.97, 'engine')
    for y in (1.1, 1.75, 2.4): d.m(3.1, y - 0.12, 0.9, 3.4, y + 0.12, 7.1, 'engine')
    return hoops(d, (0.4, 2.55, 5.25, 7.4), 3.98, 3.5, 1).tally(i, 3.42, 3.8, 1.6)


def sgd_2(i):  # a great dished disc at the end, and ribs that fill its back two thirds
    d = Draw(SLAYTON)
    disc(d, 1.75, 1.7, 7.35, 7.9); disc(d, 1.75, 1.2, 7.9, 7.96, 'engine'); disc(d, 1.75, 0.6, 7.96, 8)
    lid(d, 3, 0.5, 3, 7, 7.4, 1, 'engine'); disc(d, 1.75, 1.5, 0.1, 0.6)
    ribs(d, 0.7, 2.9, 0.1, 3.4, 3, 7, 3, 0.9); core(d, 1.75, 0.6, 0.8, 6.9)
    d.m(2.9, 0.9, 1, 3.4, 2.6, 7.2, 'engine')
    for y in (1.2, 1.9): d.m(3.4, y, 0.8, 3.6, y + 0.35, 7.4, 'hull')
    for y in (0.6, 2.7): d.m(1.6, y, 0.3, 1.8, y + 0.2, 3.1, 'hull')
    return hoops(d, (0.05, 2.7, 4.4, 7.6), 3.98, 3.5, 1).tally(i, 3.42, 5.6, 1.6)


def sgd_3(i):  # two cells high: a thick eight-sided ring about a disc, with grab rails all round
    d = Draw(SLAYTON, (1, 2, 1))
    for z0, z1, m in ((7.3, 7.9, 'hull'), (5.4, 7.2, 'hull'), (3.3, 5.1, 'hull'), (3.2, 7.4, 'engine')):
        w = 3.45 if m == 'hull' else 3.25
        d.m(w - 1.05, 2.1, z0, w, 4.9, z1, m).m(1.9, 1.2, z0, w - 0.4, 2.3, z1, m).m(1.9, 4.7, z0, w - 0.4, 5.8, z1, m).b(-2.2, 0.3 if m == 'hull' else 0.5, z0, 2.2, 1.35, z1, m).b(-2.2, 5.65, z0, 2.2, 6.7 if m == 'hull' else 6.5, z1, m)
    disc(d, 3.5, 1.45, 7, 7.6); core(d, 3.5, 1, 3.4, 6.9); disc(d, 3.5, 1.45, 2.9, 3.3)
    for k in range(12):
        t = math.pi * k / 6 + math.pi / 12; x, y = 1.85 * math.cos(t), 3.5 + 1.75 * math.sin(t)
        d.b(x - 0.1, y - 0.1, 7.1, x + 0.1, y + 0.1, 7.5, 'trim')
    lid(d, 3.4, 0.4, 6.6, 0.05, 0.45, 1.3, 'hull')
    for y in (0.35, 6.4): d.m(1.7, y, 0.3, 2, y + 0.3, 3.3, 'hull')
    d.m(3.1, 2, 0.4, 3.4, 2.4, 3.3, 'hull').m(3.1, 4.6, 0.4, 3.4, 5, 3.3, 'hull')
    for y in (1.6, 4.6):  # the rails
        d.m(3.75, y, 1.2, 3.98, y + 0.8, 1.45, 'trim').m(3.75, y, 6.4, 3.98, y + 0.8, 6.65, 'trim').m(3.75, y + 0.6, 1.4, 3.98, y + 0.85, 6.5, 'trim').m(3.4, y + 0.1, 6.45, 3.8, y + 0.4, 6.6, 'trim')
    for y in (0.02, 6.78): d.m(1, y, 2.6, 1.25, y + 0.2, 6.8, 'trim').b(-1.25, y, 2.6, 1.25, y + 0.2, 2.85, 'trim').b(-1.25, y, 6.6, 1.25, y + 0.2, 6.85, 'trim')
    return d.tally(i, 6.7, 4)


ENDS = ['front', 'back', 'down']
SERIES = {
    ('Slipstone drive', 'A'): (helios, ENDS), ('Slipstone drive', 'B'): (aurora, ENDS), ('Slipstone drive', 'C'): (apollo, ENDS),
    ('Farstep drive', 'A'): (nova_1, ENDS), ('Farstep drive', 'B'): (nova_2, ENDS), ('Farstep drive', 'C'): (nova_3, ENDS),
    ('Bellows drive', 'B'): (beta, ENDS), ('Bellows drive', 'C'): (gamma, ENDS), ('Vigil drive', 'A'): (lambda i: nova_1(i, VIGIL), ENDS),
    ('Thimble drive', 'A'): (sgd_1, ENDS + ['up']), ('Thimble drive', 'B'): (sgd_2, ENDS + ['up']), ('Thimble drive', 'C'): (sgd_3, ENDS + ['up']),
}


def drive(design, class_, k):
    """The k-th mark, from nought, of its line and class."""
    draw, join = SERIES[design, class_]
    s = draw(k).s
    s.join = list(join)
    return s
