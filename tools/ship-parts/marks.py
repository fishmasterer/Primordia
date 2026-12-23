"""How the marks of a power or flight line differ to look at. make.py draws what a line is in a class; this adds what a mark has
over the one before it: DRESS[line](shape, k, m, c), for the k-th of the m marks its line has in class c, counted from 0.
Drawn in one cell, before a big mark is drawn out over more of them.
"""

BURN = {'do': 'pulse', 'on': 'load', 'from': 0.8, 'to': 0.5}
SPOOL = {'do': 'glow', 'on': 'spool', 'from': 0.6, 'to': 1}
LIT = {'do': 'glow', 'on': 'shield', 'from': 0.45, 'to': 1}
THROTTLE = {'do': 'glow', 'on': 'throttle', 'from': 0.4, 'to': 1}


def stage(k, m, of=3):
    """Which third of its class a mark is in: 0, 1 or 2; and which it is of that third."""
    a = k * of // m
    return a, k - next(j for j in range(m) if j * of // m == a)


def along(n, lo, hi):
    """The middles of n things set out evenly from lo to hi."""
    return [lo + (hi - lo) * (j + 0.5) / n for j in range(n)]


# ---- reactors ------------------------------------------------------------------------------------------------------

def pulseheart(s, k, m, c):  # one more hoop round the cage for each mark
    for y in along(k, 2.5, 12.5):
        s.both(13.2, y - 0.5, 3.3, 14.4, y + 0.5, 12.7, 'trim').add(3.8, y - 0.5, 13.1, 12.2, y + 0.5, 14.3, 'trim')
    if k > 2: s.add(6.2, 15.8, 6.2, 9.8, 16.3, 9.8, 'glow', BURN, side='up')


def knot(s, k, m, c):  # lit beads where the bars cross
    for x, y, z in [(2.2, 10, 7.2), (12.2, 10, 7.2), (7.2, 10.5, 2), (7.2, 10.5, 12.4), (2.4, 2.4, 11), (12, 2.4, 3.4)][:k + 1]: s.add(x, y, z, x + 1.7, y + 1.7, z + 1.7, 'glow', BURN)
    for z in along(k, 2.2, 13.8): s.add(6.1, 0.8, z - 0.6, 9.9, 4.9, z + 0.6, 'trim')
    if k > 1: s.add(1.2, 13, 9.6, 14.8, 14.4, 11 + 0.8 * (k - 2), 'trim')
    if k > 2: s.add(4, 14.5, 7, 12, 15.4, 9, 'trim', side='up')


def lanternwell(s, k, m, c):  # rings down the well
    for y in along(k, 2.4, 12.6): s.add(3, y - 0.35, 3, 13, y + 0.35, 13, 'trim')
    if k > 3: s.add(5, 15, 5, 11, 15.9, 11, 'glow', BURN, side='up')


def brightseed(s, k, m, c):  # the husk opens in more petals
    for z in along(k + 2 if m > 2 else k + 1, 2, 14): s.both(15.2, 5 - k, z - 1, 16, 11 + k, z + 1, 'trim', side='right')
    if k: s.add(6, 15, 3, 10, 15.9, 13, 'glow', BURN, side='up')
    if k > 1: s.both(10.6, 15, 4, 12.2, 15.9, 12, 'trim', side='up')


def pinlock(s, k, m, c):  # more pins, in rows
    for z in along(k + 1, 3, 13): s.add(7, 13.5, z - 0.8, 9, 15.9, z + 0.8, 'trim', side='up').both(13.5, 11.6, z - 0.7, 15.4, 13, z + 0.7, 'hull', side='right')
    if k > 1: s.both(13.5, 2.6, 2.5, 15, 4, 13.5, 'hull', side='right')


def longcoil(s, k, m, c):  # pipes along the coil
    for y in along(k + 1, 3.6, 12.4): s.both(13, y - 0.7, 1, 14.5, y + 0.7, 15, 'hull' if k < 2 else 'glow', side='right')
    if k > 1: s.add(6.8, 14, 3, 9.2, 15.4, 13, 'trim', side='up')


def stormjar(s, k, m, c):  # rods on the lid, a belt for each second mark
    for x, z in [(7.4, 7.4), (3.4, 3.4), (11.4, 11.4), (11.4, 3.4), (3.4, 11.4)][1:k + 1]: s.add(x, 14, z, x + 1.2, 16, z + 1.2, 'glow' if k > 3 else 'trim', side='up')
    for z in along(k, 4, 12): s.both(14.8, 2.6, z - 0.6, 15.7, 11.4, z + 0.6, 'trim', side='right').add(z - 0.6, 2.6, 14.8, z + 0.6, 11.4, 15.7, 'trim', side='front')
    if k > 2: s.add(1.1, 11, 1.1, 14.9, 11.9, 14.9, 'trim')


def vice(s, k, m, c):  # a screw more on each jaw
    for z in along(k + 1, 1.5, 14.5): s.add(z - 0.9, 15, 6.8, z + 0.9, 15.9, 9.2, 'trim', side='up').both(15, 11.4, z - 0.6, 15.7, 13.6, z + 0.6, 'hull', side='right')
    if k > 2: s.both(15, 1.8, 2, 15.7, 3.6, 14, 'trim', side='right')


def shearwater(s, k, m, c):  # a taller back fin and lit lines under the gills
    s.add(7.2, 15.8, 6 - k, 8.8, 15.9 + 0.35 * k, 10 + k, 'hull', side='up')
    for j in range(k): s.both(14, 3.3 + 8.9 * (j % 2), 2 + 6 * (j // 2), 14.6, 3.9 + 8.9 * (j % 2), 13.6, 'glow', BURN, side='right')


def vice_heavy(s, k, m, c):  # plate on plate
    for j in range(k + 1): s.both(15, 6 + 0 * j, along(k + 1, 3, 13)[j] - 0.9, 16, 10, along(k + 1, 3, 13)[j] + 0.9, 'hull', side='right')
    if k > 1: s.both(12.4, 15, 4.5, 14.4, 16.2, 11.5, 'trim', side='up')


# ---- engines: the last third of a class has more nozzles -----------------------------------------------------------------

def skimmer(s, k, m, c):  # two flat nozzles, then three, then a pod on top
    a, b = stage(k, m)
    top = 11.5 + c
    if a == 1: s.jets = [(3.6, 7.2, 2.3), (8, 7.2, 2.3), (12.4, 7.2, 2.3)]
    if a == 2:
        s.jets = [(3.6, 6.2, 2.3), (8, 6.2, 2.3), (12.4, 6.2, 2.3), (8, 12.2, 2)]
        s.add(5.6, 10, 1, 10.4, 14.6, 12, 'engine')
    for x in along(b + 1, 1.5, 14.5): s.add(x - 0.5, top, 4, x + 0.5, top + 0.8 + 0.3 * a, 6, 'glow', THROTTLE, side='up')
    if a: s.both(13, 3.6, 2, 15.6, 4.8, 10, 'trim', side='right')


def marlin(s, k, m, c):  # one bell, then small ones beside it: two, then four
    a, b = stage(k, m)
    r = 1.7
    if a:
        at = [(2.6, 2.6), (13.4, 2.6)] + ([(2.6, 13.4), (13.4, 13.4)] if a > 1 else [])
        s.jets = s.jets + [(x, y, r) for x, y in at]
        for x, y in at: s.add(x - r - 0.3, y - r - 0.3, 1, x + r + 0.3, y + r + 0.3, 9, 'hull').add(x - r + 0.3, y - r + 0.3, 9, x + r - 0.3, y + r - 0.3, 11, 'trim')
    w = 5.4 + 0.9 * c
    for z in along(b + 1, 5.4, 9.8): s.add(8 - w, 8 - w, z - 0.5, 8 + w, 8 + w, z + 0.5, 'trim')
    if b > 1: s.add(5, 8 + w, 11, 6.4, 15.4, 13, 'hull', side='up').add(9.6, 8 + w, 11, 11, 15.4, 13, 'hull', side='up')


def dayfly(s, k, m, c):  # spars, then one more nozzle in the middle
    a, b = stage(k, m)
    if a:
        for y in ([8] if c < 1 else [3.8, 12.2]): s.add(4.5, y - 0.8, 7.5, 11.5, y + 0.8, 9.5, 'trim')
    if a > 1:
        r = 1.9 if c < 1 else 2.2
        at = [(8, 13), (8, 3)] if c < 1 else [(8, 8)]
        s.jets = s.jets + [(x, y, r) for x, y in at]
        for x, y in at: s.add(x - r, y - r, 1, x + r, y + r, 7, 'engine')
    for z in along(b + 1, 12, 16): s.add(5.4, 4.9, z - 0.5, 10.6, 11.1, z + 0.5, 'trim')
    s.both(12.4, 7.2, 3, 15.6, 8.8, 5 + 1.6 * a, 'hull', side='right')
    for x, y in ([(3.6, 8), (12.4, 8)] if c < 1 else [(3.4, 3.8), (12.6, 3.8), (3.4, 12.2), (12.6, 12.2)]):
        for z in along(b, 3, 10): s.add(x - 2.9, y - 2.9, z - 0.6, x + 2.9, y + 2.9, z + 0.6, 'trim')


def pearl(s, k, m, c):  # one shell, a ringed one, then two side by side
    a, b = stage(k, m)
    wide = 13.5 + 0.6 * c
    if a == 1: s.add(15.7 - wide, 15.7 - wide, 5, wide + 0.3, wide + 0.3, 6.4, 'trim')
    if a == 2:
        s.jets = [(4.4, 8, 3.1), (11.6, 8, 3.1)]
        s.boxes[2] = [0.9, 4.4, 1, 15.1, 11.6, 4, 'trim']
        s.add(7.5, 15.7 - wide, 4.6, 8.5, wide + 0.3, 13.4, 'engine')
    for z in along(b, 7, 13.6): s.add(15.6 - wide, 15.6 - wide, z - 0.6, wide + 0.4, wide + 0.4, z + 0.6, 'trim')
    if b > 1: s.both(wide + 0.2, 6.6, 4.6, 15.8, 9.4, 13.6, 'glow' if a else 'hull', side='right')
    if b > 2: s.both(wide + 0.1, 3, 5, 15.6, 4.6, 13.4, 'trim', side='right')


def harrier(s, k, m, c):  # claws that reach further back
    for j in range(k): s.both(13.4, 3 + 5.5 * j, 0.6, 15.4, 5 + 5.5 * j, 3, 'trim', side='right')
    for z in along(k + 1, 5, 11): s.add(6.6, 15, z - 0.8, 9.4, 15.9, z + 0.8, 'glow', THROTTLE, side='up')


# ---- star drives -----------------------------------------------------------------------------------------------------------

def slipstone(s, k, m, c):  # more hoops to the cradle, and rails between them
    for z in along(k, 5.4, 10.6): s.both(13.2, 3, z - 0.5, 14.3, 13, z + 0.5, 'engine').add(1.7, 13.2, z - 0.5, 14.3, 14.3, z + 0.5, 'engine')
    if k > 1: s.both(14.5, 7.2, 2, 15.3, 8.8, 14, 'glow', SPOOL, side='right')
    if k > 2: s.add(6.5, 14.5, 3, 9.5, 15.6, 13, 'hull', side='up')


def farstep(s, k, m, c):  # rails up the stair
    s.both(13.6 - 0.8 * (k == 0), 13, 12 - 3.6 * k, 14.8, 14.8, 15, 'trim')
    for z in along(k, 3, 11): s.add(7, 11.4, z - 0.6, 9, 14.6, z + 0.6, 'engine').add(6.6, 14.6, z - 0.9, 9.4, 15.6, z + 0.9, 'glow', SPOOL, side='up')
    if k > 1: s.both(13, 2, 5, 14.6, 3.4, 13, 'hull')


def bellows(s, k, m, c):  # one more strap over the folds
    for x in along(k + 1, 1.8, 14.2):
        if 5.4 < x < 10.6: s.add(x - 0.6, 1.2, 1.6, x + 0.6, 2.1, 14.4, 'trim')
        else: s.add(x - 0.6, 1.2, 1.6, x + 0.6, 14.8, 14.4, 'trim')
    for z in along(k, 4, 12): s.both(14, 6.6, z - 0.7, 15.2, 9.4, z + 0.7, 'hull', side='right')


def thimble(s, k, m, c):  # a taller cap, ring on ring
    r, y = 3 + 0.7 * c, 11.5 + c
    for j in range(k): s.add(8 - r + 1.3 + 0.35 * j, y + 0.9 * j, 8 - r + 1.3 + 0.35 * j, 6.7 + r - 0.35 * j, y + 0.9 * (j + 1), 6.7 + r - 0.35 * j, 'glow' if j % 2 == 0 else 'engine', *([SPOOL] if j % 2 == 0 else []))
    for sx in range(min(k, 2)): s.add(8 - r - 2.3 if sx else 8 + r + 0.3, 2.5, 6.8, 8 - r - 0.3 if sx else 10.3 + r, 7.8, 9.2, 'engine')


# ---- ward shields: they stand open to the sky, so a stronger mark is bigger and higher ---------------------------------------

def swell(s, k, m, lo=0.78):
    f = lo + (1 - lo) * (k / (m - 1) if m > 1 else 1)
    for b in s.boxes:
        for a, mid in ((0, 8), (1, 0), (2, 8)):
            for e in (a, a + 3): b[e] = round(mid + (b[e] - mid) * f, 2)
    return s


def palisade(s, k, m, c):  # the stakes get lit points, one after another
    h = 7 + 1.6 * c
    for x, z in [(2, 2), (12, 12), (12, 2), (2, 12), (7, 2), (7, 12)][:k + (c > 0)]: s.add(x + 0.4, h + (0 if (x + z) % 2 else 1.4), z + 0.4, x + 1.6, h + (1.2 if (x + z) % 2 else 2.8), z + 1.6, 'glow', LIT)
    if k > 2: s.add(1.7, h - 2.6, 1.7, 14.3, h - 1.8, 2, 'engine').add(1.7, h - 2.6, 14, 14.3, h - 1.8, 14.3, 'engine').both(14, h - 2.6, 2, 14.3, h - 1.8, 14, 'engine')
    swell(s, k, m)


def tortoise(s, k, m, c):  # a scute more on its back
    y = 5 + c
    for x, z in [(2, 7), (12.6, 7), (7, 2), (7, 12.6), (2, 2), (12.6, 12.6)][:k + 1]: s.add(x, y, z, x + 1.4 + (0.6 if x == 7 else 0), y + 1.3, z + 1.4 + (0.6 if z == 7 else 0), 'trim')
    if k > 2: s.add(6.6, 9 + 2 * c, 6.6, 9.4, 10 + 2 * c, 9.4, 'glow', LIT)
    swell(s, k, m)


def glance(s, k, m, c):  # small mirrors round the foot, then a second pane over the first
    for x, z in [(2, 7), (12, 7), (7, 2), (7, 12)][:k]: s.add(x + 0.6, 0, z + 0.6, x + 1.4, 3 + 0.3 * k, z + 1.4, 'engine').add(x, 3 + 0.3 * k, z, x + 2, 4 + 0.3 * k, z + 2, 'glow', LIT)
    if k > 3:
        top = 6 + c + 1.8 * (1 + c)
        s.add(7.4, top, 7.4, 8.6, top + 2, 8.6, 'engine').add(4.4, top + 2, 6.4, 11.6, top + 2.9, 9.6, 'hull', {'do': 'spin', 'on': 'shield', 'axis': 'y', 'to': 5})
    swell(s, k, m)


def moonshell(s, k, m, c):  # little pearls beside the great one
    for x, z in [(1.2, 12.4), (12.4, 12.4), (1.2, 1), (12.4, 1)][:k + 1]: s.add(x, 1.6, z, x + 2.4, 4, z + 2.4, 'glow', LIT)
    swell(s, k, m)


DRESS = {
    'Pulseheart reactor': pulseheart, 'Knot reactor': knot, 'Lanternwell reactor': lanternwell, 'Brightseed reactor': brightseed, 'Pinlock reactor': pinlock,
    'Longcoil reactor': longcoil, 'Stormjar reactor': stormjar, 'Vice reactor': vice, 'Shearwater reactor': shearwater, 'Vice Heavy reactor': vice_heavy,
    'Skimmer engine': skimmer, 'Marlin engine': marlin, 'Dayfly engine': dayfly, 'Pearl engine': pearl, 'Harrier engine': harrier,
    'Slipstone drive': slipstone, 'Farstep drive': farstep, 'Bellows drive': bellows, 'Thimble drive': thimble,
    'Palisade ward shield': palisade, 'Tortoise ward shield': tortoise, 'Glance ward shield': glance, 'Moonshell ward shield': moonshell,
}
