"""Landing gear and bay doors, each drawn by hand to the outline and size of the part it answers to. A pod is as long and as wide
as it should be; its legs are short, for a ship stands low, and draw up into it."""
from drives import disc, slant
from metres import Draw

DEIMOS = ('8C929A', 'AA2C28', '33363E', '78DCFF')
STROUD = ('E8DECB', 'B8863A', '4A4540', 'FFE28A')
HOPE = ('B8BCC2', 'E0A030', '3C3F46', 'FFB04A')
NOVA = ('E6E4DC', '368CA0', '464A54', '78DCFF')
TAIYO = ('DCE0EA', '585CB0', '3E4058', 'B4C8FF')
UP = {'do': 'slide', 'on': 'gear', 'axis': 'y', 'to': 5, 'span': [0.1, 0.9], 'ease': True}


def leg(d, x, z, w, long_, r, top, foot=0.32, mat='engine'):
    """A post and its pad, which draw up together."""
    d.b(x - r, foot, z - r, x + r, top, z + r, mat, 'gear', UP).b(x - w / 2, 0.12, z - long_ / 2, x + w / 2, foot, z + long_ / 2, 'hull', 'gear', UP)
    return d.b(x - w / 2 + 0.12, 0, z - long_ / 2 + 0.12, x + w / 2 - 0.12, 0.12, z + long_ / 2 - 0.12, 'engine', 'gear', UP).b(x - r - 0.12, foot, z - r - 0.12, x + r + 0.12, foot + 0.2, z + r + 0.12, 'trim', 'gear', UP)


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
    # the pod hangs outside, leaning
    for k in range(5): d.b(0.9 + 0.22 * k, 2.9 - 0.52 * k, 2.6, 2.5 + 0.22 * k, 3.44 - 0.52 * k, 5.4, 'hull').b(1.1 + 0.22 * k, 2.9 - 0.52 * k, 2.2, 2.3 + 0.22 * k, 3.44 - 0.52 * k, 5.8, 'hull')
    for k in (1, 3): d.b(1.9 + 0.22 * k, 3 - 0.52 * k, 2.5, 2.62 + 0.22 * k, 3.2 - 0.52 * k, 5.5, 'trim')
    d.b(2, 0.6, 3, 3.3, 0.85, 5, 'engine')
    return leg(d, -0.2, 4, 1.6, 2.4, 0.4, 2.2)


def stilt_3(i):  # a long box, narrow below, with a pair of splayed legs at either end
    d = Draw(DEIMOS, join=['up'])
    layers(d, [(1.9, 3.5, -2.35, 2.35), (1.4, 1.9, -2.25, 2.25), (1, 1.4, -1.7, 1.7)], 1.2, 6.8)
    d.b(-2.35, 1.9, 0, 2.35, 3.5, 1.2, 'hull').b(-2.35, 1.9, 6.8, 2.35, 3.5, 8, 'hull').b(-2.2, 1.6, 0.5, 2.2, 1.9, 7.5, 'hull')
    for z in (0, 7.75): d.b(-0.7, 1, z, 0.7, 1.95, z + 0.25, 'trim')
    for z in (2.7, 5.1): d.m(2.35, 1.4, z, 2.45, 3.5, z + 0.15, 'engine')
    d.m(2.35, 2.6, 1.4, 2.4, 2.7, 6.6, 'engine').m(1.55, 1.05, 2.9, 1.95, 1.4, 4.9, 'engine').b(-1, 0.8, 2.4, 1, 1, 5.6, 'engine')
    for z in (1.1, 6.9):
        d.m(1.4, 0.75, z - 0.75, 2.1, 1.7, z + 0.75, 'hull', 'gear', UP)
        leg(d, 1.75, z, 0.9, 1.5, 0.22, 1.6); leg(d, -1.75, z, 0.9, 1.5, 0.22, 1.6)
    return d.tally(i, 3.5, 3.6)


def cat_paw(i):  # a cushioned slab the whole cell wide, on four pairs of round legs
    d = Draw(STROUD, join=['up'])
    layers(d, [(2.9, 3.3, -3.98, 3.98), (3.3, 3.5, -2.6, 2.6), (1.3, 2.9, -4, 4), (0.95, 1.3, -3.6, 3.6)], 0, 8)
    d.m(3.95, 1.5, 2.4, 4.12, 2.7, 5.6, 'hull').m(4, 2, 0.2, 4.06, 2.12, 7.8, 'trim').b(-2.8, 3.42, 1.3, 2.8, 3.52, 1.42, 'engine').b(-2.8, 3.42, 6.5, 2.8, 3.52, 6.62, 'engine')
    for x in (-2.1, 2.1):
        for z in (1.8, 6.2):
            d.b(x - 0.95, 0.85, z - 1.3, x + 0.95, 0.95, z + 1.3, 'engine')
            for dz in (-0.7, 0.7): d.b(x - 0.45, 0.5, z + dz - 0.25, x + 0.45, 1.2, z + dz + 0.25, 'engine', 'gear', UP)
            leg(d, x, z, 1.44, 2.29, 0.12, 1.2, 0.35)
    return d


def anvil_2(i):  # a great tank slung under a flat rack, ribbed, with a rail along it
    d = Draw(HOPE, join=['left', 'up'])
    d.body([(0, -1.7, 2.05, 1.5, 1.35), (8, -1.7, 2.05, 1.5, 1.35)], 'hull', n=7)
    d.b(-3.9, 1.2, 0, -2.4, 3.3, 8, 'hull').b(-3.9, 3, 0, 0.2, 3.4, 8, 'hull').body([(0, -0.35, 2.75, 0.75, 0.7), (8, -0.35, 2.75, 0.75, 0.7)], 'hull', n=5)
    for z in (1, 2.6, 4.9, 6.5): d.b(-3.98, 0.9, z, -0.1, 1.2, z + 0.5, 'engine').b(-4, 1.2, z, -3.85, 3.45, z + 0.5, 'engine').b(-3.9, 3.38, z, 0, 3.5, z + 0.5, 'engine').b(0.2, 2.2, z + 0.1, 0.5, 3.1, z + 0.4, 'engine')
    d.b(0.75, 2, 0.4, 0.9, 2.15, 7.6, 'trim')
    for z in (1.1, 4, 6.8): d.b(0, 1.95, z, 0.85, 2.1, z + 0.15, 'trim')
    for z in (2.2, 5.2): d.b(-0.4, 0.9, z, 0.75, 1.7, z + 1.3, 'engine').b(-0.3, 0.6, z + 0.15, 0.6, 0.9, z + 1.15, 'hull')
    leg(d, -1.7, 1.9, 1.46, 1.9, 0.38, 1); leg(d, -1.7, 6.1, 1.46, 1.9, 0.38, 1)
    return d.tally(i, 3.42, 3.9, -2)


def anvil_3(i):  # a flat deck, broad to the bow, on engines, with one long bent leg behind
    d = Draw(HOPE, (1, 1, 2), ['up'])
    d.b(-3.3, 2.95, 8.2, 3.3, 3.4, 15.2, 'hull').b(-2.6, 2.95, 15.2, 2.6, 3.4, 16, 'hull').b(-2.5, 2.95, 7.4, 2.5, 3.4, 8.2, 'hull').b(-1.5, 2.95, 4.2, 1.5, 3.4, 7.4, 'hull').b(-1.2, 2.95, 4, 1.2, 3.35, 4.3, 'trim')
    d.b(-2.8, 3.4, 9, 2.8, 3.5, 14.8, 'hull').b(-3.1, 2.5, 8.6, 3.1, 2.95, 15.6, 'engine').b(-1.2, 2.6, 4.6, 1.2, 2.95, 8.6, 'engine')
    for z in (5, 6.4, 7.8): d.b(-0.45, 3.4, z, 0.45, 3.5, z + 0.8, 'trim')
    for x in (-2.4, 2.4):
        for z in (10, 13.6):
            d.b(x - 0.7, 1.7, z - 0.7, x + 0.7, 2.5, z + 0.7, 'hull').b(x - 0.55, 1.2, z - 0.55, x + 0.55, 1.7, z + 0.55, 'engine').b(x - 0.75, 0.8, z - 0.75, x + 0.75, 1.2, z + 0.75, 'engine').b(x - 0.45, 0.76, z - 0.45, x + 0.45, 0.8, z + 0.45, 'glow')
    d.b(-1.6, 1.9, 9.4, 1.6, 2.5, 14.4, 'engine')
    for k in range(5): d.m(0.35, 2.3 - 0.42 * k, 7.6 - 0.75 * k, 0.95, 2.95 - 0.42 * k, 8.8 - 0.75 * k, 'hull' if k % 2 else 'engine', 'gear', UP)
    d.b(-0.35, 1, 5.6, 0.35, 1.35, 8.4, 'engine', 'gear', UP)
    for x in (-1.55, 1.55): leg(d, x, 4.7, 2, 3.2, 0.3, 1)
    return leg(d, 0, 12, 2, 2, 0.4, 2)


def sandpiper_2(i):  # a round-shouldered pod on the ship's flank, two nozzles under it
    d = Draw(NOVA, join=['left', 'up'])
    layers(d, [(1.4, 2.9, -3.9, 0.4), (2.9, 3.3, -3.9, -0.6), (3.3, 3.5, -3.9, -2)], 0.5, 7.5)
    layers(d, [(1.7, 2.5, 0.4, 1.4), (1.05, 1.4, -3.6, -0.6)], 1, 7)
    d.b(-3.9, 1.7, 0, 0, 2.8, 8, 'hull').b(1.4, 1.9, 1.8, 1.6, 2.3, 6.2, 'hull').b(-4, 1.2, 0.2, -3.85, 3.3, 7.8, 'engine')
    for z in (1.5, 5.3): d.b(-3, 3.45, z, -1.2, 3.55, z + 1.2, 'hull').b(-2.9, 3.3, z - 0.15, -0.8, 3.4, z + 1.35, 'engine')
    d.b(0.35, 1.95, 2.6, 1.68, 2.05, 5.4, 'trim')
    for z in (2, 6): d.b(-1, 0.75, z - 0.75, 0.6, 1.4, z + 0.75, 'hull').b(-0.85, 0.5, z - 0.6, 0.45, 0.75, z + 0.6, 'engine').b(-0.6, 0.46, z - 0.4, 0.2, 0.5, z + 0.4, 'glow')
    d.b(-2.9, 1, 3.2, -1.7, 1.2, 4.8, 'engine')
    slant(d, (-2.4, 1.8, 4), (-2.1, 0.5, 4.01), 1, 0.2, 'engine', both=False)
    return leg(d, -2.3, 4, 1.9, 2.2, 0.35, 1.4).tally(i, 3.3, 3.9, -2.4)


def keel(d, w, foot, z0, z1):  # Nova's hull with a flat top and slanted flanks
    return layers(d, [(2.7, 3.5, -w, w), (2.2, 2.7, -w * 0.97, w * 0.97), (1.7, 2.2, -w * 0.82, w * 0.82), (1.25, 1.7, -w * 0.66, w * 0.66), (foot, 1.25, -w * 0.52, w * 0.52)], z0, z1)


def sandpiper_3(i):  # a long keel, girdered at both ends
    d = Draw(NOVA, join=['up', 'left']); keel(d, 2.25, 0.85, 1.1, 6.9)
    keel(d, 2.02, 1, 0.1, 7.9)
    for z in (0.35, 7.45): d.m(1.95, 2.9, z, 2.2, 3.2, z + 0.2, 'engine').m(1.75, 2, z, 2.1, 2.2, z + 0.2, 'engine').b(-1.5, 1.6, z, 1.5, 1.75, z + 0.2, 'engine')
    for z in (0.02, 7.86): d.b(-1.7, 2.5, z, 1.7, 2.65, z + 0.12, 'engine').b(-0.1, 1.1, z, 0.1, 3.4, z + 0.12, 'engine').m(0.9, 1.3, z, 1.05, 3.2, z + 0.12, 'engine')
    for z in (2.4, 5): d.m(1.86, 1.75, z, 2.08, 2.15, z + 0.6, 'engine')
    d.m(2.22, 2.85, 1.5, 2.3, 2.95, 6.5, 'trim').b(-0.9, 0.7, 2.2, 0.9, 0.85, 5.8, 'engine')
    for z in (2.6, 5.4): leg(d, 0, z, 1.66, 2.3, 0.4, 1.2)
    return d.tally(i, 3.5, 3.6)


def sandpiper_4(i):  # the same a whole cell wide, with two fins down either flank
    d = Draw(NOVA, join=['up', 'left']); keel(d, 3.9, 0.9, 1.2, 6.8); keel(d, 3.5, 1, 0.05, 7.95)
    for z in (0, 7.85): d.b(-3.2, 2.75, z, 3.2, 2.9, z + 0.15, 'engine').m(0.8, 1.2, z, 0.95, 3.3, z + 0.15, 'engine').m(2, 1.7, z, 2.15, 3.3, z + 0.15, 'engine').b(-1.9, 1.7, z, 1.9, 1.85, z + 0.15, 'engine')
    for z in (1.4, 4.7): d.m(3.7, 0.9, z, 4, 2.9, z + 1.9, 'hull').m(3.5, 1.2, z + 0.3, 4.05, 1.4, z + 1.6, 'trim')
    d.m(1.6, 3.48, 0.6, 3.2, 3.54, 1.6, 'engine').m(1.6, 3.48, 6.4, 3.2, 3.54, 7.4, 'engine').m(1.5, 0.75, 2.3, 2, 0.9, 5.7, 'engine')
    for x in (-1.6, 1.6): leg(d, x, 2.6, 1.66, 2.3, 0.4, 1.3); leg(d, x, 5.6, 1.66, 2.3, 0.4, 1.3)
    return d.tally(i, 3.5, 3.7)


def pin_1(i):  # a tapered pod for one flank: flat to the ship, round on top, a ball nozzle at its side
    d = Draw(TAIYO, join=['left', 'up'])
    layers(d, [(0.9, 1.4, -3.9, 0.2), (1.4, 1.9, -3.9, 0.55), (1.9, 2.4, -3.9, 0.3), (2.4, 2.9, -3.7, -0.1), (2.9, 3.3, -3.4, -0.7), (3.3, 3.5, -2.9, -1.4)], 0, 8)
    d.b(-4, 1.2, 0.1, -3.85, 2.6, 7.9, 'engine').b(-2.6, 3.45, 3.6, -1.7, 3.6, 4.4, 'trim').b(0.3, 1.45, 0.5, 0.62, 1.6, 7.5, 'trim')
    d.b(0.1, 2, 3.2, 0.5, 2.8, 5, 'hull').b(0.15, 0.6, 3.4, 0.75, 1.3, 4.6, 'engine').b(0.25, 0.4, 3.6, 0.65, 0.6, 4.4, 'glow')
    for z in (1.3, 6.5): d.b(-3.6, 2.88, z, -0.6, 2.95, z + 0.12, 'engine')
    leg(d, -2, 2, 1.5, 1.5, 0.3, 1); leg(d, -2, 6, 1.5, 1.5, 0.3, 1)
    return d.tally(i, 3.5, 2.2, -2.1)


def pin_2(i):  # a whole cell, round below, with three nozzles under either edge
    d = Draw(TAIYO, join=['up'])
    layers(d, [(2.3, 3.4, -3.95, 3.95), (1.7, 2.3, -3.85, 3.85), (1.2, 1.7, -3.5, 3.5), (0.9, 1.2, -2.8, 2.8), (3.4, 3.5, -3.4, 3.4)], 0, 8)
    for x in (-2.6, -0.9, 0.9, 2.6): d.b(x - 0.06, 3.48, 0.3, x + 0.06, 3.56, 7.7, 'engine')
    for y in (2.9, 3.2): d.m(3.93, y, 0.2, 4.02, y + 0.1, 7.8, 'trim')
    for z in (-0.04, 7.94): d.b(-3.6, 2.2, z, 3.6, 2.3, z + 0.1, 'engine').m(1.4, 1.2, z, 1.5, 3.3, z + 0.1, 'engine')
    for z in (1.6, 4, 6.4): d.m(2.7, 0.8, z - 0.65, 3.65, 1.5, z + 0.65, 'engine').m(2.85, 0.6, z - 0.45, 3.5, 0.8, z + 0.45, 'hull').m(2.95, 0.56, z - 0.3, 3.4, 0.6, z + 0.3, 'glow')
    leg(d, 0, 2.6, 2.07, 2.4, 0.4, 1); leg(d, 0, 5.4, 2.07, 2.4, 0.4, 1)
    d.m(0.75, 0.4, 2, 1, 1, 6, 'engine', 'gear', UP)
    return d.tally(i, 3.5, 3.6)


# ---- bay doors ---------------------------------------------------------------------------------------------------------
# A way in goes down off its open side: the bow, as the parts they answer to have it, but for the one that opens on a flank.

def ramp(d, wide, high, z, stripes=True):
    """The door in the bow and the ramp that swings down from it. z is where the bow is."""
    d.b(-wide / 2, 0.4, z - 0.1, wide / 2, high, z, 'engine')
    hinge = lambda: {'do': 'swing', 'on': 'ramp', 'axis': 'x', 'at': [8, 1.6, z * 2], 'from': 40, 'to': -90, 'span': [0.05, 1], 'ease': True}
    out = [[d._at(-wide / 2 + 0.1, 0.1, z, wide / 2 - 0.1, 0.35, z + 5.9), 'engine']]
    if stripes: out += [[d._at(-wide / 2 + 0.1, 0.35, z + 0.4, -wide / 2 + 0.4, 0.42, z + 5.8), 'trim'], [d._at(wide / 2 - 0.4, 0.35, z + 0.4, wide / 2 - 0.1, 0.42, z + 5.8), 'trim'], [d._at(-wide / 2 + 0.4, 0.35, z + 5.5, wide / 2 - 0.4, 0.42, z + 5.8), 'glow']]
    for box, mat in out: d.s.boxes.append(box + [mat, 'ramp', hinge()])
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
    d = Draw(DEIMOS, (1, 1, 2), ['up'])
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
    return ramp(d, 4.4, 2.8, 14.2)


def velvet(i):  # a cushioned slab, cut away under one flank, that opens on the other
    d = Draw(STROUD, join=['up'])
    layers(d, [(3.1, 3.5, -3.6, 3), (1.7, 3.1, -4, 3.75), (1.2, 1.7, -3.7, 3.75), (0.8, 1.2, -2.8, 3.75), (0.05, 0.8, -2.3, 3.6)], 0, 8)
    d.b(-4.12, 1.9, 2.5, -3.9, 2.9, 5.5, 'hull').b(-4.05, 2.3, 0.2, -3.95, 2.42, 7.8, 'trim').b(-3.2, 3.48, 1.4, 2.8, 3.55, 1.52, 'engine').b(-3.2, 3.48, 6.4, 2.8, 3.55, 6.52, 'engine')
    d.b(3.75, 0.4, 2, 4, 2.9, 6, 'engine').b(3.75, 2.9, 1.8, 4.12, 3.1, 6.2, 'trim').b(3.75, 0.8, 1.5, 4.05, 2.7, 1.7, 'glow').b(3.75, 0.8, 6.3, 4.05, 2.7, 6.5, 'glow')
    hinge = lambda: {'do': 'swing', 'on': 'ramp', 'axis': 'z', 'at': [16, 1.6, 8], 'from': -40, 'to': 90, 'span': [0.05, 1], 'ease': True, 'sided': True}
    d.s.boxes += [d._at(4, 0.1, 2.1, 9.9, 0.35, 5.9) + ['engine', 'ramp', hinge()], d._at(4.3, 0.35, 2.8, 9.9, 0.42, 5.2) + ['trim', 'ramp', hinge()]]
    d.s.open = 'right'
    return d


SERIES = {
    'Stilt gear 2': stilt_2, 'Stilt gear 3': stilt_3, 'Cat paw gear 1': cat_paw, 'Anvil gear 2': anvil_2, 'Anvil gear 3': anvil_3, 'Sandpiper gear 2': sandpiper_2,
    'Sandpiper gear 3': sandpiper_3, 'Sandpiper gear 4': sandpiper_4, 'Pin gear 1': pin_1, 'Pin gear 2': pin_2,
    'Drawbridge bay door': drawbridge, 'Long tongue bay door': long_tongue, 'Broad step bay door': broad_step, 'Foreman bay door': foreman, 'Velvet bay door': velvet,
}


def lander(name):
    n = name.split()[-1]
    return SERIES[name](int(n) - 1 if n.isdigit() else 0).s
