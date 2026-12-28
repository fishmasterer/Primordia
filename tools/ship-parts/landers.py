"""Landing gear and bay doors, each drawn by hand to the outline and size of the part it answers to. A pod is as long and as wide
as it should be, and its legs reach as far down: a whole cell below a pod that hangs under a ship, and two below one on a ship's
flank, so that both kinds stand on the same ground. They draw up into the pod in flight."""
import math
from drives import slant
from metres import Draw

DEIMOS = ('8C929A', 'AA2C28', '33363E', '78DCFF')
STROUD = ('E8DECB', 'B8863A', '4A4540', 'FFE28A')
HOPE = ('B8BCC2', 'E0A030', '3C3F46', 'FFB04A')
NOVA = ('E6E4DC', '368CA0', '464A54', '78DCFF')
TAIYO = ('DCE0EA', '585CB0', '3E4058', 'B4C8FF')
UNDER, FLANK = -3.4, -6.8  # where a foot stands, under a pod below a ship and under one at its side
SPLIT = 2.6  # no piece of a leg is longer: it has to go into its pod


def slab(x, z, w, long_, y0, y1, mat):
    return [x - w / 2, y0, z - long_ / 2, x + w / 2, y1, z + long_ / 2, mat]


def rod(x, z, r, y0, y1, mat):
    """An upright round post."""
    return [slab(x, z, 2 * r, 1.2 * r, y0, y1, mat), slab(x, z, 1.2 * r, 2 * r, y0, y1, mat)]


def lean(a, b, r, mat, n=6, deep=None):
    """A post from one place to another, in steps; it is 2r wide and as deep, or as deep as said."""
    out, deep = [], deep or 2 * r
    for k in range(n):
        s, t = k / n, (k + 1) / n
        x, z = [a[i] + (b[i] - a[i]) * (s + t) / 2 for i in (0, 2)]
        ys = sorted((a[1] + (b[1] - a[1]) * s, a[1] + (b[1] - a[1]) * t))
        out.append(slab(x, z, 2 * r, deep, ys[0] - 0.04, ys[1] + 0.04, mat))
    return out


def foot(x, z, w, long_, y, mat='engine'):
    """A pad with a bevelled edge."""
    return [slab(x, z, w - 0.2, long_ - 0.2, y, y + 0.12, 'engine'), slab(x, z, w, long_, y + 0.12, y + 0.34, 'hull'), slab(x, z, w - 0.4, long_ - 0.4, y + 0.34, y + 0.5, mat)]


def legs(d, boxes, top=3.3, low=0.25):
    """Legs as they stand, each piece with how far it slides up to lie in its pod, between low and top."""
    pieces = []
    for x0, y0, z0, x1, y1, z1, mat in boxes:
        n = math.ceil((y1 - y0) / SPLIT)
        for k in range(n): pieces.append((x0, y0 + (y1 - y0) * k / n, z0, x1, y0 + (y1 - y0) * (k + 1) / n, z1, mat))
    ground, head = min(p[1] for p in pieces), max(p[4] for p in pieces)
    for p in pieces:
        room = top - low - (p[4] - p[1])
        to = low + room * (p[1] - ground) / max(0.1, head - ground)
        by = max(0, to - p[1])
        d.b(*p, 'gear', {'do': 'slide', 'on': 'gear', 'axis': 'y', 'to': round(by * 16 / 3.5, 2), 'span': [0.1, 0.9], 'ease': True})
    return d


def layers(d, rows, z0, z1, mat='hull', other=False):
    """A long body told by its cross-section: each row is (foot, top, left, right)."""
    for y0, y1, a, b in rows: d.b(a, y0, z0, b, y1, z1, mat)
    return d


def stilt_2(i):  # a slab on the ship's flank with three round struts out to a foot, and a hanging pod
    d = Draw(DEIMOS, join=['left', 'up'], other=False)
    d.b(-4, 0.9, 0.8, -3, 3.2, 7.2, 'hull').b(-3.95, 0.6, 1.6, -3.2, 0.9, 6.4, 'engine').b(-4, 3.2, 2, -3, 3.5, 6, 'engine')
    for z in (1.7, 2.9, 4.1, 5.3): d.b(-3, 1.1, z, -2.85, 1.7, z + 0.7, 'engine')
    d.b(-3, 2, 2.4, -1.2, 3.1, 5.6, 'hull').b(-1.2, 2.2, 2.8, -0.6, 2.9, 5.2, 'engine')
    for s in (-1, 1): slant(d, (-2.9, 3, 4 + s * 2.4), (0.5, 1.9, 4 + s * 0.5), 6, 0.2, 'engine', both=False)
    slant(d, (-2.9, 1.2, 4), (0.4, 1.2, 4.01), 1, 0.25, 'engine', both=False)
    d.s.when(['up'], 'joined', Draw(DEIMOS, other=False).b(-3, 3.1, 2.4, 1.8, 3.5, 5.6, 'engine').s.boxes)
    # the shell hangs outside, leaning out to its foot, over a braced frame that stands under the slab
    out = []
    for k in range(12):
        x, y = -0.1 + 0.2 * k, 2.3 - 0.4 * k
        out += [[x, y, 2, x + 1.7, y + 0.54, 6, 'hull'], [x + 0.15, y, 1.8, x + 1.5, y + 0.54, 6.2, 'hull' if k % 4 else 'trim']]
    f = -2.4
    out += foot(f, 4, 2.4, 4.2, UNDER) + rod(f, 4, 0.42, UNDER + 0.4, -1.2, 'hull') + [slab(f, 4, 1.9, 4, -1.5, -0.8, 'hull'), slab(f, 4, 1.5, 3, -0.8, 1.2, 'engine')]
    for s in (-1, 1): out += [slab(f - 0.1, 4 + s * 1.8, 0.8, 0.4, UNDER + 0.4, -1.2, 'hull')] + lean((f, UNDER + 0.6, 4 + s * 0.4), (f, -1.4, 4 + s * 1.6), 0.18, 'engine')
    out += [[-1.8, -1.4, 3.2, 1.2, -0.9, 4.8, 'engine']]
    return legs(d, out)


def stilt_3(i):  # a long box, narrow below, with a pair of splayed legs at either end
    d = Draw(DEIMOS, join=['up'])
    layers(d, [(1.9, 3.5, -2.35, 2.35), (1.4, 1.9, -2.25, 2.25), (1, 1.4, -1.7, 1.7)], 1.2, 6.8)
    d.b(-2.35, 1.9, 0, 2.35, 3.5, 1.2, 'hull').b(-2.35, 1.9, 6.8, 2.35, 3.5, 8, 'hull').b(-2.2, 1.6, 0.5, 2.2, 1.9, 7.5, 'hull')
    for z in (0, 7.75): d.b(-0.7, 1, z, 0.7, 1.95, z + 0.25, 'trim')
    for z in (2.7, 5.1): d.m(2.35, 1.4, z, 2.45, 3.5, z + 0.15, 'engine')
    d.m(2.35, 2.6, 1.4, 2.4, 2.7, 6.6, 'engine').m(1.55, 1.05, 2.9, 1.95, 1.4, 4.9, 'engine').b(-1, 0.8, 2.4, 1, 1, 5.6, 'engine')
    out = []
    for z in (1.1, 6.9):
        out += [slab(0, z, 0.8, 0.5, -0.75, 1.4, 'engine')] + [slab(0, z + s * 0.52, 0.8, 0.22, -0.4, 1.4, 'hull') for s in (-1, 1)]
        for s in (-1, 1):
            out += lean((s * 1.05, UNDER + 0.7, z), (s * 0.5, 0.1, z), 0.24, 'hull', 8, 0.8) + lean((s * 0.75, UNDER + 0.6, z), (s * 0.15, -0.6, z), 0.1, 'engine', 7, 0.5)
            out += lean((s * 0.95, -1.35, z), (s * 0.72, 0.25, z), 0.16, 'hull', 5, 1.55) + [slab(s * 0.98, z, 0.2, 0.7, -0.45, -0.25, 'trim'), slab(s * 1.08, z, 0.5, 0.9, UNDER + 0.3, UNDER + 0.75, 'engine')] + foot(s * 1.1, z, 0.95, 1.45, UNDER)
    return legs(d, out).tally(i, 3.5, 3.6)


def cat_paw(i):  # a cushioned slab the whole cell wide, on four pairs of round legs
    d = Draw(STROUD, join=['up'])
    layers(d, [(2.9, 3.3, -3.98, 3.98), (3.3, 3.5, -2.6, 2.6), (1.3, 2.9, -4, 4), (0.95, 1.3, -3.6, 3.6)], 0, 8)
    d.m(3.95, 1.5, 2.4, 4.12, 2.7, 5.6, 'hull').m(4, 2, 0.2, 4.06, 2.12, 7.8, 'trim').b(-2.8, 3.42, 1.3, 2.8, 3.52, 1.42, 'engine').b(-2.8, 3.42, 6.5, 2.8, 3.52, 6.62, 'engine')
    out = []
    for x in (-2.1, 2.1):
        for z in (1.8, 6.2):
            d.b(x - 0.95, 0.85, z - 1.3, x + 0.95, 0.95, z + 1.3, 'engine')
            out += foot(x, z, 1.44, 2.29, UNDER) + [slab(x, z, 0.22, 0.12, UNDER + 1.1, 1.1, 'trim')] + lean((x, UNDER + 0.5, z - 0.4), (x, UNDER + 1.2, z), 0.12, 'engine', 3) + lean((x, UNDER + 0.5, z + 0.4), (x, UNDER + 1.2, z), 0.12, 'engine', 3)
            for dx in (-0.22, 0.22):
                for dz in (-0.72, 0.72): out += rod(x + dx, z + dz, 0.17, UNDER + 0.5, 0.9, 'hull')
    return legs(d, out, 3.2)


def column(x, z, y=UNDER):
    """Hope's leg: a thick round column with a collar at its head, four ribs at its base, on a wide foot."""
    return foot(x, z, 1.48, 1.92, y) + [slab(x, z, 1.0, 1.0, y + 0.5, y + 0.75, 'hull'), slab(x, z, 0.24, 1.2, y + 0.5, y + 0.95, 'engine'), slab(x, z, 1.1, 0.24, y + 0.5, y + 0.95, 'engine')] \
        + rod(x, z, 0.4, y + 0.7, y + 3.1, 'hull') + rod(x, z, 0.52, y + 3.05, y + 3.3, 'trim') + rod(x, z, 0.72, y + 3.3, y + 3.6, 'hull') + rod(x, z, 0.4, y + 3.6, 1, 'engine')


def anvil_2(i):  # a great tank slung under a flat rack, ribbed, with a rail along it
    d = Draw(HOPE, join=['left', 'up'])
    d.body([(0, -1.7, 2.05, 1.5, 1.35), (8, -1.7, 2.05, 1.5, 1.35)], 'hull', n=7)
    d.b(-3.9, 1.2, 0, -2.4, 3.3, 8, 'hull').b(-3.9, 3, 0, 0.2, 3.4, 8, 'hull').body([(0, -0.35, 2.75, 0.75, 0.7), (8, -0.35, 2.75, 0.75, 0.7)], 'hull', n=5)
    for z in (1, 2.6, 4.9, 6.5): d.b(-3.98, 0.9, z, -0.1, 1.2, z + 0.5, 'engine').b(-4, 1.2, z, -3.85, 3.45, z + 0.5, 'engine').b(-3.9, 3.38, z, 0, 3.5, z + 0.5, 'engine').b(0.2, 2.2, z + 0.1, 0.5, 3.1, z + 0.4, 'engine')
    d.b(0.75, 2, 0.4, 0.9, 2.15, 7.6, 'trim')
    for z in (1.1, 4, 6.8): d.b(0, 1.95, z, 0.85, 2.1, z + 0.15, 'trim')
    for z in (2.2, 5.2): d.b(-0.4, 0.9, z, 0.75, 1.7, z + 1.3, 'engine').b(-0.3, 0.6, z + 0.15, 0.6, 0.9, z + 1.15, 'hull')
    return legs(d, [b for z in (1.9, 6.1) for b in column(-1.7, z)]).tally(i, 3.42, 3.9, -2)


def anvil_3(i):  # a flat deck, broad to the bow, on engines, with one long bent leg behind
    d = Draw(HOPE, (1, 1, 2), ['up'])
    d.b(-3.3, 2.95, 8.2, 3.3, 3.4, 15.2, 'hull').b(-2.6, 2.95, 15.2, 2.6, 3.4, 16, 'hull').b(-2.5, 2.95, 7.4, 2.5, 3.4, 8.2, 'hull').b(-1.5, 2.95, 4.2, 1.5, 3.4, 7.4, 'hull').b(-1.2, 2.95, 4, 1.2, 3.35, 4.3, 'trim')
    d.b(-2.8, 3.4, 9, 2.8, 3.5, 14.8, 'hull').b(-3.1, 2.5, 8.6, 3.1, 2.95, 15.6, 'engine').b(-1.2, 2.6, 4.6, 1.2, 2.95, 8.6, 'engine')
    for z in (5, 6.4, 7.8): d.b(-0.45, 3.4, z, 0.45, 3.5, z + 0.8, 'trim')
    for x in (-2.4, 2.4):
        for z in (10, 13.6):
            d.b(x - 0.7, 1.7, z - 0.7, x + 0.7, 2.5, z + 0.7, 'hull').b(x - 0.55, 1.2, z - 0.55, x + 0.55, 1.7, z + 0.55, 'engine').b(x - 0.75, 0.8, z - 0.75, x + 0.75, 1.2, z + 0.75, 'engine').b(x - 0.45, 0.76, z - 0.45, x + 0.45, 0.8, z + 0.45, 'glow')
    d.b(-1.6, 1.9, 9.4, 1.6, 2.5, 14.4, 'engine')
    out = []
    for x in (-1, 1):
        out += lean((x, UNDER + 0.6, 3.6), (x * 0.8, 2.6, 7.6), 0.32, 'hull', 14, 0.7) + lean((x, UNDER + 0.7, 2.7), (x * 0.8, 2.4, 5.4), 0.16, 'engine', 14, 0.4) + [slab(x, 5.2, 0.8, 1, -1, -0.4, 'trim')]
        out += foot(x * 1.55, 3.2, 2, 3.4, UNDER) + [slab(x * 1.3, 3.2, 1, 1.5, UNDER + 0.5, UNDER + 0.95, 'hull')]
    return legs(d, out, 2.9)


def walker(i):  # a great barrel-shouldered leg on a hub at the ship's flank: three funnels on its top, a greave down either side
    d = Draw(HOPE, join=['left'])
    d.body([(2.2, -3.7, 1.75, 0.3, 1.6), (2.21, -3.7, 1.75, 0.3, 1.6), (5.8, -3.7, 1.75, 0.3, 1.6)], 'hull', n=5)
    for r, a, b, mat in ((1.85, -3.5, -2.2, 'engine'), (1.6, -2.2, -1.4, 'hull'), (2.02, -1.4, -0.9, 'engine')):
        d.b(a, 1.72 - r * 0.45, 4 - r, b, 1.72 + r * 0.45, 4 + r, mat).b(a, 1.72 - r * 0.8, 4 - r * 0.8, b, 1.72 + r * 0.8, 4 + r * 0.8, mat).b(a, 1.72 - r, 4 - r * 0.45, b, 1.72 + r, 4 + r * 0.45, mat)
    # the arch: it goes up from the hub and over, and is as long as the cell; in flight it draws up a little with its feet
    arch = []
    for y0, y1, long_ in ((2.95, 3.4, 4.6), (2.4, 2.95, 6.2), (1.8, 2.4, 7.2), (0.9, 1.8, 7.9)):
        arch.append([-0.9, y0, 4 - long_ / 2, 2.2, y1, 4 + long_ / 2, 'hull'])
        arch.append([-0.6, y0, 4 - long_ / 2 - 0.12, 1.9, y1 - 0.1, 4 + long_ / 2 + 0.12, 'hull'])
    for b in arch: d.b(*b)
    for z in (2.9, 5.1): d.b(0, 3.4, z - 0.6, 1.2, 3.78, z + 0.6, 'engine').b(0.15, 3.78, z - 0.45, 1.05, 3.82, z + 0.45, 'trim')
    d.b(1.1, 3.3, 3.5, 2, 3.7, 4.5, 'engine').b(2.2, 1, 2.4, 2.35, 2.4, 5.6, 'engine').b(2.3, 1.3, 2.9, 2.45, 2.1, 5.1, 'trim')
    out = []
    for s in (-1, 1):  # the greaves, in steps, with a brass band round each
        for k in range(9): out.append(slab(0.75 + 0.07 * k, 4 + s * (2.95 + 0.02 * k), 2.7 - 0.06 * k, 1.9 - 0.05 * k, 0.9 - 0.56 * (k + 1), 0.94 - 0.56 * k, 'trim' if k == 3 else 'hull'))
        out += [slab(1, 4 + s * 1.7, 1.3, 1, -2.9, -0.6, 'engine')]
    for x, s in ((0.1, 0), (1.7, -1), (1.7, 1)):
        z = 4 + s * 0.95
        out += foot(x, z, 1.5, 1.7, FLANK) + rod(x, z, 0.3, FLANK + 0.5, FLANK + 2.2, 'engine') + rod(x, z, 0.42, FLANK + 2, -1.6, 'hull') + [slab(x, z, 0.6, 0.6, -1.6, 0.6, 'engine')]
    return legs(d, out)


def shank(x, z, y=FLANK):
    """Nova's leg for a flank: a shank that leans in under the ship behind a broad shield, and two struts down to its ankle."""
    out = foot(x, z, 2, 2.4, y) + [slab(x - 0.1, z, 1.3, 1.5, y + 0.5, y + 0.9, 'hull')] + lean((x + 0.1, y + 0.8, z), (x - 1, y + 4.6, z), 0.3, 'engine', 9, 0.9)
    out += lean((x - 0.65, y + 2.2, z), (x - 1.55, y + 5.3, z), 0.24, 'hull', 8, 2.65) + lean((x - 0.55, y + 0.6, z), (x - 0.45, y + 2.2, z), 0.12, 'trim', 4, 0.9)
    for s in (-1, 1): out += lean((x + 0.3, y + 1.4, z + s * 0.7), (x + 1.1, y + 5.8, z + s * 1.15), 0.17, 'hull', 10) + [slab(x + 1.1, z + s * 1.15, 0.5, 0.45, y + 5.6, y + 6.1, 'engine')]
    return out + [slab(x - 0.2, z, 2.2, 1.6, y + 5.7, 1.2, 'engine')]


def sandpiper_2(i):  # a round-shouldered pod on the ship's flank, two nozzles under it
    d = Draw(NOVA, join=['left', 'up'])
    layers(d, [(1.4, 2.9, -3.9, 0.4), (2.9, 3.3, -3.9, -0.6), (3.3, 3.5, -3.9, -2)], 0.5, 7.5)
    layers(d, [(1.7, 2.5, 0.4, 1.4), (1.05, 1.4, -3.6, -0.6)], 1, 7)
    d.b(-3.9, 1.7, 0, 0, 2.8, 8, 'hull').b(1.4, 1.9, 1.8, 1.6, 2.3, 6.2, 'hull').b(-4, 1.2, 0.2, -3.85, 3.3, 7.8, 'engine')
    for z in (1.5, 5.3): d.b(-3, 3.45, z, -1.2, 3.55, z + 1.2, 'hull').b(-2.9, 3.3, z - 0.15, -0.8, 3.4, z + 1.35, 'engine')
    d.b(0.35, 1.95, 2.6, 1.68, 2.05, 5.4, 'trim')
    for z in (2, 6): d.b(-1, 0.75, z - 0.75, 0.6, 1.4, z + 0.75, 'hull').b(-0.85, 0.5, z - 0.6, 0.45, 0.75, z + 0.6, 'engine').b(-0.6, 0.46, z - 0.4, 0.2, 0.5, z + 0.4, 'glow')
    d.b(-2.9, 1, 3.2, -1.7, 1.2, 4.8, 'engine')
    return legs(d, shank(-1.8, 4)).tally(i, 3.3, 3.9, -2.4)


def keel(d, w, foot, z0, z1):  # Nova's hull with a flat top and slanted flanks
    return layers(d, [(2.7, 3.5, -w, w), (2.2, 2.7, -w * 0.97, w * 0.97), (1.7, 2.2, -w * 0.82, w * 0.82), (1.25, 1.7, -w * 0.66, w * 0.66), (foot, 1.25, -w * 0.52, w * 0.52)], z0, z1)


def ladder(x, z, y=UNDER):
    """Nova's leg for a belly: four round posts through a broad collar with a ladder between them, on a long bevelled foot."""
    out = foot(x, z, 1.68, 3.2, y) + [slab(x, z, 1.1, 2.2, y + 0.5, y + 0.8, 'hull')]
    for dx in (-0.3, 0.3):
        for dz in (-0.85, 0.85): out += rod(x + dx, z + dz, 0.22, y + 0.7, y + 2.2, 'hull') + [slab(x + dx, z + dz, 0.5, 0.5, y + 2, y + 2.7, 'engine')]
    for k in range(6): out.append(slab(x, z, 0.5, 0.7, y + 0.95 + 0.28 * k, y + 1.07 + 0.28 * k, 'trim'))
    return out + [slab(x, z, 0.3, 0.6, y + 0.8, y + 2.7, 'engine'), slab(x, z, 1.68, 2.4, y + 2.65, y + 3.1, 'hull'), slab(x, z, 1.2, 3.2, y + 2.65, y + 3.1, 'hull'), slab(x, z, 1, 2.5, y + 3.1, 1.1, 'engine')]


def sandpiper_3(i):  # a long keel, girdered at both ends
    d = Draw(NOVA, join=['up', 'left']); keel(d, 2.25, 0.85, 1.1, 6.9)
    keel(d, 2.02, 1, 0.1, 7.9)
    for z in (0.35, 7.45): d.m(1.95, 2.9, z, 2.2, 3.2, z + 0.2, 'engine').m(1.75, 2, z, 2.1, 2.2, z + 0.2, 'engine').b(-1.5, 1.6, z, 1.5, 1.75, z + 0.2, 'engine')
    for z in (0.02, 7.86): d.b(-1.7, 2.5, z, 1.7, 2.65, z + 0.12, 'engine').b(-0.1, 1.1, z, 0.1, 3.4, z + 0.12, 'engine').m(0.9, 1.3, z, 1.05, 3.2, z + 0.12, 'engine')
    for z in (2.4, 5): d.m(1.86, 1.75, z, 2.08, 2.15, z + 0.6, 'engine')
    d.m(2.22, 2.85, 1.5, 2.3, 2.95, 6.5, 'trim').b(-0.9, 0.7, 2.2, 0.9, 0.85, 5.8, 'engine')
    return legs(d, ladder(0, 4), 3.3).tally(i, 3.5, 3.6)


def sandpiper_4(i):  # the same a whole cell wide, with two fins down either flank
    d = Draw(NOVA, join=['up', 'left']); keel(d, 3.9, 0.9, 1.2, 6.8); keel(d, 3.5, 1, 0.05, 7.95)
    for z in (0, 7.85): d.b(-3.2, 2.75, z, 3.2, 2.9, z + 0.15, 'engine').m(0.8, 1.2, z, 0.95, 3.3, z + 0.15, 'engine').m(2, 1.7, z, 2.15, 3.3, z + 0.15, 'engine').b(-1.9, 1.7, z, 1.9, 1.85, z + 0.15, 'engine')
    for z in (1.4, 4.7): d.m(3.7, 0.9, z, 4, 2.9, z + 1.9, 'hull').m(3.5, 1.2, z + 0.3, 4.05, 1.4, z + 1.6, 'trim')
    d.m(1.6, 3.48, 0.6, 3.2, 3.54, 1.6, 'engine').m(1.6, 3.48, 6.4, 3.2, 3.54, 7.4, 'engine').m(1.5, 0.75, 2.3, 2, 0.9, 5.7, 'engine')
    return legs(d, ladder(-1.6, 4) + ladder(1.6, 4)).tally(i, 3.5, 3.7)


def pins(x, z, y=FLANK):
    """Taiyo's leg for a flank: a thick telescope and four thin ones round it, on a square ribbed foot."""
    out = foot(x, z, 1.26, 1.26, y) + rod(x, z, 0.26, y + 0.5, y + 2, 'engine') + rod(x, z, 0.36, y + 1.6, 1.2, 'hull') + [slab(x, z, 0.9, 0.9, y + 1.55, y + 1.68, 'trim')]
    for dx in (-0.5, 0.5):
        for dz in (-0.5, 0.5): out += rod(x + dx, z + dz, 0.11, y + 0.5, y + 1.6, 'engine') + rod(x + dx, z + dz, 0.15, y + 1.4, 1.2, 'hull')
    return out


def truss(x, z, y=UNDER):
    """Taiyo's leg for a belly: a telescope between two square posts, braced to both, on a long foot."""
    out = foot(x, z, 2.07, 4.8, y) + rod(x, z, 0.32, y + 0.5, y + 1.6, 'engine') + rod(x, z, 0.45, y + 1.1, 1.1, 'hull')
    for s in (-1, 1):
        out += [slab(x + dx, z + s * 1.75, 0.35, 0.5, y + 0.4, 1.1, 'hull') for dx in (-0.65, 0.65)] + [slab(x, z + s * 1.95, 1.6, 0.4, y + 1.7, 1.1, 'hull')]
        out += lean((x, y + 0.6, z + s * 1.5), (x, y + 2.6, z + s * 0.5), 0.2, 'engine', 7)
    return out


def pin_1(i):  # a tapered pod for one flank: flat to the ship, round on top, a ball nozzle at its side; they go in a row
    d = Draw(TAIYO, join=['left', 'up', 'front', 'back'])
    layers(d, [(0.9, 1.4, -3.9, 0.2), (1.4, 1.9, -3.9, 0.55), (1.9, 2.4, -3.9, 0.3), (2.4, 2.9, -3.7, -0.1), (2.9, 3.3, -3.4, -0.7), (3.3, 3.5, -2.9, -1.4)], 0, 8)
    d.b(-4, 1.2, 0.1, -3.85, 2.6, 7.9, 'engine').b(-2.6, 3.45, 3.6, -1.7, 3.6, 4.4, 'trim').b(0.3, 1.45, 0.5, 0.62, 1.6, 7.5, 'trim')
    d.b(0.1, 2, 3.2, 0.5, 2.8, 5, 'hull').b(0.15, 0.6, 3.4, 0.75, 1.3, 4.6, 'engine').b(0.25, 0.4, 3.6, 0.65, 0.6, 4.4, 'glow')
    for z in (1.3, 6.5): d.b(-3.6, 2.88, z, -0.6, 2.95, z + 0.12, 'engine')
    # The first of a row runs out to a round nose with a dark port in its cheek, and the last to a pair of nozzles.
    nose = Draw(TAIYO).loft([(8, -3.9, 0.5, 0.9, 3.45), (9.4, -3.9, 0.1, 1, 3.25), (10.5, -3.9, -0.9, 1.2, 2.8), (11, -3.8, -1.7, 1.45, 2.4)], [(0, 0.2, 0, 0.5), (0.2, 0.6, 0, 0), (0.6, 0.8, 0.1, 0.5), (0.8, 1, 0.5, 1.2)], 'hull', 0.3)
    nose.b(-0.6, 1.5, 9, 0.3, 2.2, 10, 'engine').b(-3.6, 1.6, 10.9, -2.2, 2.1, 11.08, 'glow')
    tail = Draw(TAIYO)
    for x in (-2.9, -0.7): tail.ring(x, 2.1, 1, 1, 8, 9.6, 0.25, 'hull').ring(x, 2.1, 0.85, 0.85, 9.6, 10.6, 0.2, 'engine').b(x - 0.7, 1.4, 8, x + 0.7, 2.8, 8.3, 'glow')
    tail.b(-3.6, 3, 8, 0, 3.3, 9.2, 'hull')
    d.s.when(['front'], 'open', nose.s.boxes).when(['back'], 'open', tail.back_to_front().s.boxes)
    d.s.when(['up'], 'joined', Draw(TAIYO).b(-1.8, 2.6, 2.6, 1.8, 3.5, 5.4, 'engine').b(-1.4, 2, 3, 1.4, 2.6, 5, 'hull').s.boxes)
    return legs(d, pins(-2, 2, UNDER) + pins(-2, 6, UNDER)).tally(i, 3.5, 2.2, -2.1)


def pin_2(i):  # a whole cell, round below, with three nozzles under either edge
    d = Draw(TAIYO, join=['up'])
    layers(d, [(2.3, 3.4, -3.95, 3.95), (1.7, 2.3, -3.85, 3.85), (1.2, 1.7, -3.5, 3.5), (0.9, 1.2, -2.8, 2.8), (3.4, 3.5, -3.4, 3.4)], 0, 8)
    for x in (-2.6, -0.9, 0.9, 2.6): d.b(x - 0.06, 3.48, 0.3, x + 0.06, 3.56, 7.7, 'engine')
    for y in (2.9, 3.2): d.m(3.93, y, 0.2, 4.02, y + 0.1, 7.8, 'trim')
    for z in (-0.04, 7.94): d.b(-3.6, 2.2, z, 3.6, 2.3, z + 0.1, 'engine').m(1.4, 1.2, z, 1.5, 3.3, z + 0.1, 'engine')
    for z in (1.6, 4, 6.4): d.m(2.7, 0.8, z - 0.65, 3.65, 1.5, z + 0.65, 'engine').m(2.85, 0.6, z - 0.45, 3.5, 0.8, z + 0.45, 'hull').m(2.95, 0.56, z - 0.3, 3.4, 0.6, z + 0.3, 'glow')
    return legs(d, truss(0, 4)).tally(i, 3.5, 3.6)


# ---- bay doors ---------------------------------------------------------------------------------------------------------
# A way in goes down off its open side: the bow, as the parts they answer to have it, but for the one that opens on a flank.

LEAF = 3.0  # a ramp is three leaves, one under the other: they run out as far as the ground is down


def ramp(d, wide, high, z, stripes=True):
    """The door in the bow and the ramp that swings down from it. z is where the bow is. How far its leaves run out and how steep it
    lies go by the ship (ShipMesh.ramps)."""
    d.b(-wide / 2, 0.4, z - 0.1, wide / 2, high, z, 'engine')
    for k in range(3):
        how = lambda k=k: [{'do': 'slide', 'on': 'ramp', 'axis': 'z', 'from': LEAF * 2 * k, 'to': 0, 'span': [0, 0.45], 'ease': True}] * (k > 0) + [
            {'do': 'swing', 'on': 'ramp', 'axis': 'x', 'at': [8, 1.6, z * 2], 'from': 40, 'to': -90, 'span': [0.35, 1], 'ease': True}]
        y = 0.1 - 0.1 * k  # each leaf lies under the one before it
        out = [[d._at(-wide / 2 + 0.1, y, z, wide / 2 - 0.1, y + 0.1, z + LEAF + 0.1), 'engine']]
        if stripes: out += [[d._at(-wide / 2 + 0.1, y + 0.1, z + 0.1, -wide / 2 + 0.4, y + 0.16, z + LEAF), 'trim'], [d._at(wide / 2 - 0.4, y + 0.1, z + 0.1, wide / 2 - 0.1, y + 0.16, z + LEAF), 'trim']]
        if stripes and k == 2: out += [[d._at(-wide / 2 + 0.4, y + 0.1, z + LEAF - 0.3, wide / 2 - 0.4, y + 0.16, z + LEAF), 'glow']]
        for box, mat in out: d.s.boxes.append(box + [mat, 'ramp', *how()])
    d.s.open = 'front'
    return d


def drawbridge(i):  # the long white boat with a sharp bow
    d = Draw(NOVA, (1, 1, 2), ['up'])
    d.b(-2.75, 3.1, 0.6, 2.75, 3.5, 13.2, 'hull').b(-2.4, 3.1, 13.2, 2.4, 3.5, 14.6, 'hull').b(-2, 3.15, 14.6, 2, 3.5, 15.9, 'hull')
    d.b(-2.7, 1, 2, 2.7, 3.1, 11, 'hull').b(-2.3, 0.1, 2.2, 2.3, 1, 10.6, 'hull').b(-2.6, 0.6, 2, 2.6, 1, 10.8, 'hull')
    for k in range(5): d.b(-2.65 + 0.12 * k, 1.1 + 0.42 * k, 11 + 0.9 * k, 2.65 - 0.12 * k, 3.1, 11.9 + 0.9 * k, 'hull')
    d.m(2.2, 0.5, 0, 2.75, 1.1, 2.4, 'engine').m(2.2, 2.3, 0, 2.75, 2.9, 2.4, 'engine').b(-2.2, 0.6, 0.4, 2.2, 3.1, 2, 'engine')
    for z in (3.4, 5.2, 7): d.m(2.7, 1.8, z, 2.78, 2.5, z + 0.9, 'engine')
    for k in range(4): d.m(2.7, 2.7 - 0.45 * k, 9.2 + 0.5 * k, 2.8, 3.1 - 0.45 * k, 9.8 + 0.5 * k, 'trim')
    d.b(-0.9, 3.48, 5.4, 0.9, 3.56, 7.2, 'engine').m(2.74, 3, 1, 2.82, 3.1, 13, 'engine')
    return ramp(d, 3.6, 2.9, 15.9)


def long_tongue(i):  # a dark coffer that narrows to the bow
    d = Draw(DEIMOS, (1, 1, 2), ['up', 'left', 'right'])
    layers(d, [(0.9, 2.9, -4, 4), (0.4, 0.9, -3.5, 3.5), (0.05, 0.4, -2.6, 2.6), (2.9, 3.3, -3.5, 3.5), (3.3, 3.5, -2.8, 2.8)], 0.5, 8.4)
    for k in range(5):
        w, up, z = 4 - 0.34 * (k + 1), 0.28 * (k + 1), 8.4 + 1.5 * k
        d.b(-w, 0.5 + up, z, w, 2.95 - 0.1 * k, z + 1.5, 'hull').b(-w + 0.7, 2.95 - 0.1 * k, z, w - 0.7, 3.5 - 0.08 * k, z + 1.5, 'hull').b(-w + 0.6, 0.15 + up, z, w - 0.6, 0.5 + up, z + 1.5, 'engine')
    d.b(-3, 0.8, 0.2, 3, 2.8, 0.5, 'engine')
    for z in (2, 3.6, 5.2, 6.8): d.m(3.97, 0.9, z, 4.05, 2.9, z + 0.1, 'engine')
    for z in (2.6, 7.8): d.b(-2.7, 3.48, z, 2.7, 3.54, z + 0.1, 'engine')
    d.m(3.98, 1.7, 0.9, 4.06, 1.9, 7.9, 'trim')
    return ramp(d, 3.8, 2.9, 15.9)


def broad_step(i):  # a square block whose bow leans back over its hatch, a box on either flank
    d = Draw(TAIYO, join=['up'])
    layers(d, [(0.5, 3.4, -2.6, 2.6), (0.1, 0.5, -2.4, 2.4), (3.4, 3.5, -2.3, 2.3)], 0.3, 5.8)
    d.m(2.6, 0.7, 0.8, 3.95, 3.2, 5.6, 'hull').m(3.93, 1.9, 1.2, 4.02, 2.05, 5.2, 'trim').b(-2.4, 0.6, 0, 2.4, 3.2, 0.3, 'engine')
    for k in range(5): d.b(-2.6, 0.5 + 0.03 * k, 5.8 + 0.44 * k, 2.6, 3.4 - 0.52 * k, 6.24 + 0.44 * k, 'hull').b(-1.8, 3.4 - 0.52 * k, 5.8 + 0.44 * k, 1.8, 3.46 - 0.52 * k, 6.24 + 0.44 * k, 'glow' if k in (1, 2) else 'engine')
    for x in (-1.6, 0, 1.6): d.b(x - 0.08, 3.48, 0.6, x + 0.08, 3.56, 5.6, 'engine')
    for z in (2.2, 3.8): d.m(2.7, 3.18, z, 3.8, 3.25, z + 0.1, 'engine')
    return ramp(d, 4, 1.2, 8)


def foreman(i):  # a yard box in a girder frame, open cage at the bow
    d = Draw(HOPE, (1, 1, 2), ['up'])
    layers(d, [(0.7, 3.2, -3.4, 3.4), (0.3, 0.7, -3, 3), (0.02, 0.3, -2.5, 2.5), (3.2, 3.5, -2.9, 2.9)], 1.4, 14.2)
    d.b(-2.7, 0.6, 0.9, 2.7, 3, 1.4, 'engine').m(2.9, 3.2, 1.6, 4, 3.5, 4.6, 'hull').m(2.9, 3.2, 7.4, 4, 3.5, 10.2, 'hull').m(2.9, 3.2, 12.4, 4, 3.5, 14.2, 'hull')
    for z in (2, 5, 8, 11): slant(d, (3.65, 0.8, z), (3.65, 3, z + 1.5), 4, 0.12, 'trim'); slant(d, (3.65, 3, z + 1.5), (3.65, 0.8, z + 3), 4, 0.12, 'trim')
    d.m(3.4, 0.6, 1.6, 3.8, 0.85, 14.2, 'engine').m(3.4, 2.95, 1.6, 3.8, 3.2, 14.2, 'engine')
    for k in range(5): d.m(2.8, 3 - 0.52 * k, 15 - 0.2 * k, 3.1, 3.5 - 0.52 * k, 15.3 - 0.2 * k, 'trim')
    d.b(-3.1, 3.2, 14.9, 3.1, 3.4, 15.2, 'trim').m(2.7, 3.2, 14.2, 3, 3.4, 15, 'trim').m(2.7, 0.8, 14.2, 3, 1, 14.6, 'trim')
    d.b(-1, 3.48, 5, 1, 3.55, 7, 'engine')
    return ramp(d, 4, 2.8, 14.2)


def velvet(i):  # a cushioned slab, cut away under one flank, that opens on the other
    d = Draw(STROUD, join=['up'])
    layers(d, [(3.1, 3.5, -3.6, 3), (1.7, 3.1, -4, 3.75), (1.2, 1.7, -3.7, 3.75), (0.8, 1.2, -2.8, 3.75), (0.05, 0.8, -2.3, 3.6)], 0, 8)
    d.b(-4.12, 1.9, 2.5, -3.9, 2.9, 5.5, 'hull').b(-4.05, 2.3, 0.2, -3.95, 2.42, 7.8, 'trim').b(-3.2, 3.48, 1.4, 2.8, 3.55, 1.52, 'engine').b(-3.2, 3.48, 6.4, 2.8, 3.55, 6.52, 'engine')
    d.b(3.75, 0.4, 2, 4, 2.9, 6, 'engine').b(3.75, 2.9, 1.8, 4.12, 3.1, 6.2, 'trim').b(3.75, 0.8, 1.5, 4.05, 2.7, 1.7, 'glow').b(3.75, 0.8, 6.3, 4.05, 2.7, 6.5, 'glow')
    for k in range(3):
        how = lambda k=k: [{'do': 'slide', 'on': 'ramp', 'axis': 'x', 'from': LEAF * 2 * k, 'to': 0, 'span': [0, 0.45], 'ease': True}] * (k > 0) + [
            {'do': 'swing', 'on': 'ramp', 'axis': 'z', 'at': [16, 1.6, 8], 'from': -40, 'to': 90, 'span': [0.35, 1], 'ease': True, 'sided': True}]
        y = 0.1 - 0.1 * k
        d.s.boxes += [d._at(4, y, 2.1, 4.1 + LEAF, y + 0.1, 5.9) + ['engine', 'ramp', *how()], d._at(4.1, y + 0.1, 2.8, 4 + LEAF, y + 0.16, 5.2) + ['trim', 'ramp', *how()]]
    d.s.open = 'right'
    return d


# ---- the frame of a bay door -------------------------------------------------------------------------------------------
# Anyone walks in by a bay door upright, so each has a doorway 2 blocks wide and 2.6 high in a frame that stands out from its
# hinge and up past its cell: in sixteenths of a cell that is 8 wide and 20.8 high, for a cell is 4 blocks wide and 2 high.

DOOR_WIDE, DOOR_HIGH, FRAME_OUT, LINTEL = 8, 20.8, 2, 2


def _both(boxes):
    return boxes + [[-b[3], b[1], b[2], -b[0], b[4], b[5], b[6]] for b in boxes if b[0] + b[3] != 0]


def _frame(style, sill):
    """A frame's boxes about the middle of its doorway: across, up as the file has it, and out from the hinge.
    A plate closes its back from the sill up, so that nobody on the roof behind it sees through under it."""
    t, half, out = sill + DOOR_HIGH, DOOR_WIDE / 2, FRAME_OUT
    top = t + LINTEL
    base = lambda jamb, lintel, wide=1.5: _both([[-half - wide, 0, 0, -half, t, out, jamb]]) + [[-half - wide, t, 0, half + wide, top, out, lintel], [-half, sill, 0, half, t, 0.4, 'engine']]
    if style == 'Velvet':  # a cream arch with stepped corners, brass over it, a lamp on either jamb
        return base('hull', 'trim') + _both([[-half, t - 2, 1.5, -half + 1, t, out, 'trim'], [-half, t - 1, 1.5, -half + 2, t, out, 'trim'], [-half - 1, 8, out, -half - 0.5, 14, out + 0.3, 'glow']])
    if style == 'Broad step':  # a pale portal with a band across its brow and a strip of light under it
        return base('hull', 'hull') + [[-half - 1.5, t + 0.5, out, half + 1.5, t + 1.5, out + 0.3, 'trim'], [-half, t - 0.5, 1.5, half, t, out, 'glow']]
    if style == 'Drawbridge':  # a gatehouse: two towers taller than the lintel between them
        return _both([[-half - 2.5, 0, 0, -half, top + 2, out, 'hull'], [-half - 2.5, top + 2, 0, -half, top + 2.6, out, 'trim']]) + [
            [-half, t, 0, half, top, out, 'hull'], [-half, t, out, half, t + 0.6, out + 0.3, 'trim'], [-half, sill, 0, half, t, 0.4, 'engine']]
    if style == 'Foreman':  # a works gate: dark ribs with warning blocks up them and a lamp on the lintel
        return base('engine', 'engine') + _both([[-half - 1.5, y, out, -half, y + 2.5, out + 0.3, 'trim'] for y in (2, 8, 14, 20)]) + [[-1, t + 0.5, out, 1, t + 1.5, out + 0.4, 'glow']]
    if style == 'Long tongue':  # a slim iron collar with a stripe and a slit of light at the top
        return base('engine', 'hull', 1) + [[-half - 1, t + 0.5, out, half + 1, t + 0.9, out + 0.2, 'trim'], [-2, t + 1.2, out, 2, t + 1.6, out + 0.2, 'glow']]
    return base('hull', 'trim')  # the plain door


def doorway(d):
    """Where a module's file has its door: whether it opens to the front (else to the right), the middle of it across, its sill, and its hinge."""
    for b in d['boxes']:
        for h in b[7:]:
            if isinstance(h, dict) and h.get('do') == 'swing' and h.get('on') == 'ramp':
                front = h['axis'] == 'x'
                return front, h['at'][0 if front else 2], h['at'][1], h['at'][2 if front else 0]
    raise ValueError('a bay door has a ramp')


def frame(d, style):
    """Gives a finished bay door its doorway: nothing of it stands where someone walks in, and its frame stands before it while the
    way out is clear, as it must be."""
    front, mid, sill, hinge = doorway(d)
    put = lambda b: [round(v, 2) for v in ((b[0] + mid, b[1], b[2] + hinge, b[3] + mid, b[4], b[5] + hinge) if front else (b[2] + hinge, b[1], b[0] + mid, b[5] + hinge, b[4], b[3] + mid))] + [b[6]]
    lo, hi = put([-DOOR_WIDE / 2, sill, 0.2, DOOR_WIDE / 2, sill + DOOR_HIGH, 99, ''])[:3], put([-DOOR_WIDE / 2, sill, 0.2, DOOR_WIDE / 2, sill + DOOR_HIGH, 99, ''])[3:6]
    kept = []
    for b in d['boxes']:
        if any(isinstance(h, str) for h in b[7:]) or any(b[k + 3] <= lo[k] or b[k] >= hi[k] for k in range(3)):
            kept.append(b)
            continue
        rest = list(b[:6])
        for k in range(3):  # what of it is beside the doorway stays
            if rest[k] < lo[k]: kept.append(rest[:k + 3] + [lo[k]] + rest[k + 4:] + b[6:]); rest[k] = lo[k]
            if rest[k + 3] > hi[k]: kept.append(rest[:k] + [hi[k]] + rest[k + 1:] + b[6:]); rest[k + 3] = hi[k]
    assert not any('hide' in j for j in d.get('joints', [])), 'its boxes are counted'
    d['boxes'] = kept
    d['joints'] = [j for j in d.get('joints', [])] + [{'side': ['front' if front else 'right'], 'with': 'open', 'boxes': [put(b) for b in _frame(style, sill)]}]
    return d


SERIES = {
    'Stilt gear 2': stilt_2, 'Stilt gear 3': stilt_3, 'Cat paw gear 1': cat_paw, 'Anvil gear 2': anvil_2, 'Anvil gear 3': anvil_3, 'Anvil walker gear': walker, 'Sandpiper gear 2': sandpiper_2,
    'Sandpiper gear 3': sandpiper_3, 'Sandpiper gear 4': sandpiper_4, 'Pin gear 1': pin_1, 'Pin gear 2': pin_2,
    'Drawbridge bay door': drawbridge, 'Long tongue bay door': long_tongue, 'Broad step bay door': broad_step, 'Foreman bay door': foreman, 'Velvet bay door': velvet,
}


def lander(name):
    n = name.split()[-1]
    return SERIES[name](int(n) - 1 if n.isdigit() else 0).s
