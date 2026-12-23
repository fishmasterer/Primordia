"""Cockpits, bridges, rooms and hull shapes, each over as many cells as it fills. Thirty-two units a cell, z to the bow."""
from kit import ALL, Kit
import plates

BACK, DOWN = 'back', 'down'


def dress(k, i, y, xs, z):
    """What tells a later mark from the first: more of it on the roof, which starts at {@code y}."""
    a, e = xs
    if i % 3 == 1: k.b(a, y, z, e, y + 2.6, z + 3, 'dark'); k.b(a + 1, y + .6, z + 3, e - 1, y + 2, z + 3.6, 'glow')  # a bar of lamps
    if i % 3 == 2:
        for x in (a, e - 4): k.b(x, y, z - 3, x + 4, y + 2.8, z + 5, 'trim')  # a pair of pods
    if i >= 3: k.antenna((a + e) / 2, y, z - 2, 6 + 2 * i)


# ---- cockpits and bridges: the pilot sits in the middle of the heart cell, and has to have hull or glass all over them -----

def finch(i, n, c):  # a round shell with a boxed-in canopy
    k = Kit('Dome', (1, 1, 1), [BACK, DOWN], 'front')
    k.rnd(2, 2, 0, 30, 28, 11, 'hull', 6); k.rnd(1, 1, 3, 31, 29, 6, 'trim', 6)
    k.rnd(5, 3, 11, 27, 14, 28, 'plain', 5); k.rnd(10, 4, 28, 22, 11, 31, 'trim', 3); k.b(13, 5.5, 31, 19, 9.5, 32.5, 'dark'); k.b(14.5, 6.5, 32.5, 17.5, 8.5, 33, 'glow')
    k.canopy(7, 14, 11, 25, 26, 31, nx=2, nz=2)
    k.rnd(8, 28, 2, 24, 29.5, 10, 'trim', 3); k.antenna(25, 28, 4, 9); k.dome(9, 28, 5, 3)
    k.lamps(2, 30, 14, 8); k.headlights((8, 24), 8, 29); k.b(3, 6, 12, 5, 10, 24, 'dark'); k.b(27, 6, 12, 29, 10, 24, 'dark')
    dress(k, i, 29.5, (9, 23), 6)
    return k.done()


def curlew(i, n, c):  # brass over cream, and a tall round window
    k = Kit('Parlour', (1, 1, 1), [BACK, 'left', 'right', DOWN], 'front')
    k.rnd(1, 1, 0, 31, 28, 14, 'hull', 5); k.b(0, 13, 1, 32, 16, 13, 'trim'); k.rnd(3, 28, 1, 29, 30, 12, 'trim', 4)
    k.rnd(3, 1, 14, 29, 12, 29, 'hull', 4); k.b(2, 11, 14, 30, 13, 31, 'trim')
    k.canopy(5, 13, 14, 27, 27, 30.5, nx=3, nz=2, ny=2, fr='trim'); k.b(9, 3, 29, 23, 9, 31, 'trim'); k.b(12, 4.5, 31, 20, 7.5, 31.6, 'glow')
    k.antenna(6, 30, 4, 7); k.dish(23, 30, 6, 4); k.lamps(1, 31, 20, 6); k.headlights((6, 26), 6, 30)
    dress(k, i, 30, (9, 23), 7)
    return k.done()


def kestrel(i, n, c):  # armour ribs and a slit of glass under a brow
    k = Kit('Iron', (1, 1, 1), [BACK, 'up', DOWN], 'front')
    k.b(2, 2, 0, 30, 30, 21, 'plain'); k.b(0, 6, 2, 2, 26, 24, 'trim'); k.b(30, 6, 2, 32, 26, 24, 'trim')
    for z in (5, 12, 19): k.b(-.5, 8, z, 0, 24, z + 2, 'dark'); k.b(32, 8, z, 32.5, 24, z + 2, 'dark')
    k.b(4, 2, 21, 28, 14, 30, 'plain'); k.b(3, 14, 21, 29, 16, 31.5, 'dark')
    k.canopy(5, 16, 21, 27, 25, 30, nx=3); k.b(4, 25.6, 21, 28, 29, 32, 'dark'); k.b(5, 29, 21, 27, 30, 26, 'trim')
    k.b(11, 4, 30, 21, 10, 31, 'dark'); k.b(13, 5.5, 31, 15, 8.5, 31.6, 'glow'); k.b(17, 5.5, 31, 19, 8.5, 31.6, 'glow')
    k.headlights((6, 26), 8, 31); k.lamps(0, 32, 20, 20)
    k.dome(9, 30, 8, 4); k.antenna(25, 30, 5, 11); k.antenna(22, 30, 5, 7); k.b(13, 30, 12, 27, 31.5, 18, 'dark')
    dress(k, i, 30, (6, 26), 22)
    return k.done()


def mantis(i, n, c):  # a long wedge, stepped glass down its back, a probe on its nose
    k = Kit('Lantern', (1, 1, 2), [BACK], 'front')
    k.rnd(4, 4, 0, 28, 26, 22, 'hull', 6); k.rnd(3, 3, 2, 29, 27, 5, 'trim', 6)
    k.taper(4, 4, 22, 28, 22, 62, 'plain', n=5, dx=.55, top=.7)
    k.canopy(10, 20, 20, 22, 27.5, 36, nx=1, nz=2); k.canopy(8.5, 13, 36, 23.5, 24, 50, nx=2, nz=2); k.canopy(8.8, 8.5, 50, 23.2, 19, 62.5, nx=2, nz=1)
    k.b(15, 5.5, 62, 17, 7.5, 74, 'steel'); k.b(14.5, 5, 74, 17.5, 8, 76, 'glow')
    for x in (2, 27): k.b(x, 12, 2, x + 3, 18, 30, 'trim'); k.b(x, 13, 30, x + 3, 17, 34, 'dark'); k.b(x + .5, 14, 34, x + 2.5, 16, 35, 'glow')
    k.b(15, 26, 2, 17, 36, 10, 'trim'); k.antenna(16, 26, 16, 8); k.lamps(4, 28, 15, 18); k.headlights((12, 20), 6, 62.5)
    dress(k, i, 26, (6, 26), 12)
    return k.done()


def puffin(i, n, c):  # a cab in a roll cage, lamps along its roof
    k = Kit('Works', (1, 1, 1), [BACK, 'left', 'right', 'up', DOWN], 'front')
    k.b(2, 2, 0, 30, 28, 22, 'plain'); k.b(3, 2, 22, 29, 10, 30, 'dark'); k.b(2, 3, 30, 30, 6, 32, 'trim'); k.b(6, 4, 32, 26, 5, 32.5, 'dark')
    k.canopy(5, 10, 22, 27, 26, 30.4, nx=2, ny=2)
    for x in (0, 29): k.b(x, 0, 0, x + 3, 31, 3, 'trim'); k.b(x, 0, 23, x + 3, 31, 26, 'trim'); k.b(x, 28, 3, x + 3, 31, 23, 'trim')
    k.b(3, 28, 23, 29, 30, 26, 'trim')
    for x in (7, 13, 19, 25): k.b(x - 1.5, 30, 25, x + 1.5, 32.5, 27, 'dark'); k.b(x - 1, 30.5, 27, x + 1, 32, 27.6, 'glow')
    k.antenna(6, 28, 6, 10); k.antenna(10, 28, 6, 6); k.dish(22, 28, 8, 4)
    for y in (6, 12, 18): k.b(30, y, 8, 31.5, y + 1, 16, 'dark')
    k.headlights((6, 26), 8, 31); k.lamps(2, 30, 20, 14)
    dress(k, i, 28, (8, 24), 14)
    return k.done()


def curlew_bridge(i, n, c):  # a long cream hull with a wraparound gallery upstairs
    k = Kit('Parlour', (3, 2, 2), [BACK, DOWN], 'front', (1, 1, 1))
    k.rnd(0, 2, 0, 96, 34, 34, 'hull', 8); k.rnd(-1, 1, 2, 97, 35, 6, 'trim', 8)
    k.taper(2, 2, 34, 94, 32, 63, 'plain', n=4, dx=.3, top=.3); k.b(-.4, 14, 6, 96.4, 18, 30, 'trim')
    k.rnd(14, 34, 4, 82, 60, 42, 'plain', 8); k.b(12, 60, 6, 84, 63, 40, 'trim'); k.rnd(20, 63, 8, 76, 64.5, 36, 'plain', 4)
    k.b(15, 32, 34, 81, 38, 62, 'plain'); k.b(14, 38, 38, 82, 40, 64, 'trim'); k.canopy(17, 40, 42, 79, 58, 62.5, nx=5, nz=2, fr='trim')
    for x in (13.7, 82.3): k.portholes(x, 44, 8, 38, 9)
    for x in (-.2, 96.2): k.portholes(x, 22, 8, 30, 8)
    k.canopy(34, 22, 62, 62, 28, 64, nx=4, fr='trim', t=.8)
    k.dish(30, 64.5, 14, 6); k.dome(62, 64.5, 16, 5); k.antenna(72, 63, 8, 14); k.antenna(76, 63, 8, 9); k.antenna(22, 63, 34, 7)
    k.headlights((30, 48, 66), 8, 64); k.lamps(0, 96, 24, 30)
    dress(k, i, 64.5, (36, 60), 28)
    return k.done()


def puffin_bridge(i, n, c):  # one broad band of window under a visor
    k = Kit('Works', (3, 1, 2), [BACK, 'up', DOWN], 'front', (1, 0, 1))
    k.b(2, 2, 0, 94, 28, 34, 'plain'); k.b(4, 2, 34, 92, 12, 60, 'dark'); k.b(0, 28, 0, 96, 31, 63, 'trim'); k.b(0, 0, 0, 4, 28, 4, 'trim'); k.b(92, 0, 0, 96, 28, 4, 'trim')
    k.canopy(6, 12, 34, 90, 27.5, 62, nx=6, nz=2)
    k.b(2, 3, 60, 94, 7, 63, 'trim'); k.b(30, 2, 63, 66, 8, 65, 'dark')
    for x in (16, 32, 48, 64, 80): k.b(x - 2, 31, 58, x + 2, 34, 61, 'dark'); k.b(x - 1.5, 31.5, 61, x + 1.5, 33.5, 61.6, 'glow')
    for z in (6, 20, 34, 48): k.b(2, 31, z, 94, 32, z + 1, 'dark')
    k.dish(24, 32, 22, 7); k.dome(70, 32, 24, 6); k.antenna(84, 32, 10, 14); k.antenna(88, 32, 10, 9); k.antenna(10, 32, 12, 11)
    for y in (6, 12, 18, 24): k.b(94, y, 14, 95.5, y + 1, 24, 'dark'); k.b(.5, y, 14, 2, y + 1, 24, 'dark')
    for x in (1.8, 94.2): k.portholes(x, 14, 4, 32, 9)
    k.headlights((10, 22, 74, 86), 8, 61); k.lamps(2, 94, 20, 30)
    dress(k, i, 32, (36, 60), 28)
    return k.done()


def finch_bridge(i, n, c):  # the round shell again, three across, with a raised watch
    k = Kit('Dome', (3, 1, 2), [BACK, DOWN], 'front', (1, 0, 1))
    k.rnd(1, 2, 0, 95, 27, 32, 'hull', 7); k.rnd(0, 1, 3, 96, 28, 7, 'trim', 7); k.rnd(0, 1, 24, 96, 28, 28, 'trim', 7)
    k.taper(5, 3, 32, 91, 15, 62, 'plain', n=4, dx=.45, top=.25)
    k.canopy(22, 13, 32, 74, 25.5, 62.5, nx=4, nz=3); k.rnd(26, 27, 8, 70, 30, 30, 'trim', 5); k.canopy(34, 27, 30, 62, 31, 40, nx=3)
    for x in (7, 83): k.rnd(x, 6, 40, x + 6, 12, 50, 'trim', 2); k.b(x + 1.5, 7.5, 50, x + 4.5, 10.5, 51, 'glow')
    for x in (.8, 95.2): k.portholes(x, 13, 9, 24, 7)
    k.dome(16, 27, 14, 5); k.dish(80, 27, 14, 6); k.antenna(88, 25, 8, 13); k.antenna(8, 25, 8, 9)
    k.headlights((36, 48, 60), 7, 63); k.lamps(1, 95, 20, 28)
    dress(k, i, 30, (34, 62), 16)
    return k.done()


def mantis_bridge(i, n, c):  # a wide wedge with two feelers
    k = Kit('Lantern', (3, 1, 2), [BACK, DOWN], 'front', (1, 0, 1))
    k.rnd(0, 2, 0, 96, 27, 30, 'hull', 6); k.rnd(-1, 1, 2, 97, 28, 5, 'trim', 6)
    k.taper(0, 2, 30, 96, 26, 63, 'plain', n=5, dx=.7, top=.6)
    k.canopy(26, 16, 14, 70, 30.5, 48, nx=4, nz=3); k.canopy(36, 9, 48, 60, 23, 63, nx=2, nz=2)
    for x in (8, 86): k.b(x, 12, 4, x + 2, 18, 40, 'trim'); k.b(x - 1, 26, 4, x + 3, 36, 16, 'trim'); k.b(x, 36, 6, x + 2, 37.5, 8, 'glow')
    for x in (40, 54): k.b(x, 5, 62, x + 2, 7, 74, 'steel'); k.b(x - .5, 4.5, 74, x + 2.5, 7.5, 76, 'glow')
    k.dome(16, 27, 12, 5); k.dome(80, 27, 12, 5); k.antenna(48, 30.5, 18, 12)
    for x in (-.2, 96.2): k.portholes(x, 14, 6, 28, 7)
    k.headlights((32, 64), 7, 63); k.lamps(0, 96, 10, 26)
    return k.done()


def kestrel_bridge(i, n, c):  # a tall block of plates, and one slit of glass under a brow from wall to wall
    k = Kit('Iron', (3, 2, 2), [BACK, 'up', DOWN], 'front', (1, 1, 1))
    k.b(2, 2, 0, 94, 34, 56, 'plain'); k.taper(4, 3, 56, 92, 30, 64, 'dark', n=2, dx=.4, top=.4); k.b(8, 34, 2, 88, 60, 42, 'plain'); k.b(5, 60, 4, 91, 64, 60, 'trim')
    k.b(10, 34, 42, 86, 43, 62, 'dark'); k.canopy(12, 44, 42, 84, 55, 60.5, nx=7, nz=2); k.b(8, 55.6, 42, 88, 60, 63.5, 'dark')
    for z in (6, 18, 30, 42): k.b(-1, 6, z, 2, 30, z + 5, 'trim'); k.b(94, 6, z, 97, 30, z + 5, 'trim')
    for z in (8, 20, 32): k.b(6.4, 38, z, 8, 56, z + 5, 'trim'); k.b(88, 38, z, 89.6, 56, z + 5, 'trim')
    for x in (20, 44, 68): k.b(x, 8, 63.6, x + 8, 16, 65, 'trim'); k.b(x + 2, 10, 65, x + 6, 14, 65.6, 'glow')
    k.dome(24, 64, 20, 6); k.antenna(74, 64, 12, 13); k.antenna(78, 64, 16, 8); k.dish(56, 64, 16, 5)
    k.headlights((32, 60), 24, 65); k.lamps(-1, 97, 32, 48)
    dress(k, i, 64, (32, 62), 40)
    return k.done()


def mantis_long_bridge(i, n, c):  # the long wedge at full size: glass in three steps down its back
    k = Kit('Lantern', (3, 1, 3), [BACK, DOWN], 'front', (1, 0, 2))
    k.rnd(1, 2, 0, 95, 28, 44, 'hull', 6); k.rnd(0, 1, 3, 96, 29, 7, 'trim', 6); k.rnd(0, 1, 34, 96, 29, 38, 'trim', 6)
    k.taper(3, 2, 44, 93, 27, 95, 'plain', n=6, dx=.6, top=.55)
    k.canopy(28, 24, 22, 68, 32, 48, nx=4, nz=2); k.canopy(32, 18, 48, 64, 31, 72, nx=3, nz=2); k.canopy(35, 9, 72, 61, 25, 94, nx=3, nz=2)
    for x in (6, 87): k.b(x, 12, 6, x + 3, 19, 60, 'trim'); k.b(x + .5, 13.5, 60, x + 2.5, 17.5, 61, 'glow'); k.b(x, 28, 6, x + 3, 38, 22, 'trim')
    k.b(47, 4, 94, 49, 6, 106, 'steel'); k.b(46.5, 3.5, 106, 49.5, 6.5, 108, 'glow')
    k.dome(18, 28, 16, 5); k.dish(78, 28, 26, 5); k.antenna(48, 28, 10, 13)
    for x in (.8, 95.2): k.portholes(x, 14, 10, 32, 8)
    k.headlights((38, 58), 6, 95); k.lamps(0, 96, 10, 40)
    dress(k, i, 28, (32, 64), 12)
    return k.done()


def heron_bridge(i, n, c):  # a fortress: ribbed armour, a tower over it, a mast on top
    k = Kit('Iron', (3, 2, 3), [BACK, DOWN], 'front', (1, 1, 2))
    k.b(2, 2, 0, 94, 32, 74, 'plain'); k.taper(2, 2, 74, 94, 32, 96, 'plain', n=3, dx=.3, top=.25)
    k.b(-1.5, 8, 6, 2, 26, 70, 'trim'); k.b(94, 8, 6, 97.5, 26, 70, 'trim')
    for z in (12, 26, 40, 54): k.b(-2.2, 10, z, -1.5, 24, z + 3, 'dark'); k.b(97.5, 10, z, 98.2, 24, z + 3, 'dark')
    k.b(14, 32, 26, 82, 60, 72, 'plain'); k.b(14, 32, 72, 82, 43, 95, 'dark'); k.b(12, 60, 24, 84, 63, 90, 'trim')
    k.canopy(18, 44, 72, 78, 56, 93.5, nx=6, nz=2); k.b(16, 56.6, 72, 80, 60, 96, 'dark')
    for x in (13.7, 82.3): k.portholes(x, 46, 30, 70, 8)
    for x in (1.7, 94.3): k.portholes(x, 27.5, 10, 66, 9)
    k.b(40, 63, 32, 56, 67, 52, 'trim'); k.b(47, 67, 36, 49, 80, 38, 'steel'); k.b(36, 78, 36.5, 60, 80, 37.5, 'steel'); k.b(40, 80, 36.5, 56, 81, 37.5, 'bronze')
    k.dish(24, 63, 62, 7); k.dome(70, 63, 62, 6); k.dome(26, 63, 38, 4); k.antenna(76, 63, 36, 16); k.antenna(72, 63, 32, 10); k.antenna(20, 63, 70, 8)
    k.b(20, 32, 6, 44, 35, 20, 'dark'); k.b(52, 32, 6, 76, 35, 20, 'dark')
    k.headlights((24, 40, 56, 72), 10, 97); k.lamps(-1.5, 97.5, 20, 60); k.b(42, 4, 96, 54, 8, 98, 'dark'); k.b(45, 5, 98, 51, 7, 98.6, 'glow')
    return k.done()


# ---- rooms -------------------------------------------------------------------------------------------------------------

def room(maker, wide, long_):
    def draw(i, n):
        k, x, z = Kit(maker, (wide, 1, long_), ALL), 32 * wide, 32 * long_
        if maker == 'Dome':
            k.rnd(1, 1, 0, x - 1, 31, z, 'hull', 6)
            for a in range(6, z - 10, 20): k.b(0, 13, a, 1, 21, a + 10, 'glass'); k.b(x - 1, 13, a, x, 21, a + 10, 'glass'); k.b(-.4, 11, a - 1, .6, 13, a + 11, 'trim'); k.b(x - .6, 11, a - 1, x + .4, 13, a + 11, 'trim')
            k.b(8, 31, 4, x - 8, 32, z - 4, 'trim')
        elif maker == 'Works':
            k.b(1, 2, 0, x - 1, 30, z, 'plain'); k.b(0, 24, 0, 1, 27, z, 'trim'); k.b(x - 1, 24, 0, x, 27, z, 'trim')
            for a in range(4, z - 8, 14): k.b(-.5, 4, a, 1, 8, a + 10, 'dark'); k.b(x - 1, 4, a, x + .5, 8, a + 10, 'dark'); k.b(0, 13, a + 2, 1, 19, a + 8, 'glass'); k.b(x - 1, 13, a + 2, x, 19, a + 8, 'glass')
            for a in range(4, z - 4, 12): k.b(3, 30, a, x - 3, 32, a + 4, 'dark')
        elif maker == 'Parlour':
            k.rnd(1, 1, 0, x - 1, 31, z, 'hull', 4)
            for y in (5, 25): k.b(0, y, 1, 1, y + 2, z - 1, 'trim'); k.b(x - 1, y, 1, x, y + 2, z - 1, 'trim')
            for a in range(5, z - 8, 14): k.b(0, 11, a, 1, 21, a + 8, 'glass'); k.b(x - 1, 11, a, x, 21, a + 8, 'glass')
            k.b(6, 31, 5, x - 6, 32, z - 5, 'trim')
        elif maker == 'Iron':
            k.b(1, 1, 0, x - 1, 31, z, 'plain'); k.b(0, 8, 3, 1, 24, z - 3, 'trim'); k.b(x - 1, 8, 3, x, 24, z - 3, 'trim')
            for a in range(6, z - 6, 9): k.b(-.8, 10, a, 0, 22, a + 3, 'dark'); k.b(x, 10, a, x + .8, 22, a + 3, 'dark')
            k.b(5, 31, 5, x - 5, 32, z - 5, 'dark')
        else:
            k.b(2, 1, 0, x - 2, 30, z, 'hull'); k.b(1, 3, 2, 2, 7, z - 2, 'trim'); k.b(x - 2, 3, 2, x - 1, 7, z - 2, 'trim')
            for a in range(4, z - 6, 12): k.b(1, 10, a, 2, 26, a + 7, 'glow'); k.b(x - 2, 10, a, x - 1, 26, a + 7, 'glow'); k.b(6, 30, a, x - 6, 31.5, a + 7, 'trim')
        return k.done()
    return draw


# ---- hull shapes ---------------------------------------------------------------------------------------------------------

def cowl(i, n):
    k = Kit('Iron', (1, 1, 1), [BACK, 'left', 'right', DOWN])
    k.taper(1, 0, 0, 31, 30, 32, 'plain', n=5, dx=.25, top=.8); k.b(0, 2, 0, 32, 10, 6, 'trim'); k.b(8, 28, 1, 24, 31, 5, 'dark'); k.b(12, 4, 32, 20, 6, 32.8, 'glow')
    return k.done()


def keel(i, n):
    k = Kit('Iron', (1, 1, 2), ['up'])
    k.b(12, 16, 4, 20, 28, 60, 'plain'); k.b(13, 8, 10, 19, 16, 54, 'plain'); k.b(14, 2, 18, 18, 8, 48, 'trim'); k.b(9, 28, 0, 23, 32, 64, 'dark')
    for z in (12, 26, 40): k.b(11, 19, z, 12, 25, z + 8, 'dark'); k.b(20, 19, z, 21, 25, z + 8, 'dark')
    k.b(14.5, 4, 48, 17.5, 6, 49, 'glow')
    return k.done()


def iron_wing(i, n):
    k = Kit('Iron', (2, 1, 2), ['left', 'up'])
    k.b(0, 9, 4, 28, 21, 60, 'plain'); k.b(28, 10, 4, 48, 20, 52, 'plain'); k.b(48, 11, 4, 62, 19, 42, 'plain')
    k.b(58, 5, 2, 63, 28, 30, 'trim'); k.b(0, 21, 10, 24, 22.5, 54, 'trim'); k.b(6, 22.5, 18, 20, 32, 46, 'dark')
    for z in (12, 24, 36): k.b(29, 20, z, 46, 21, z + 6, 'dark')
    k.b(59.5, 15, 30, 61.5, 18, 32, 'glow'); k.b(4, 7, 14, 24, 9, 50, 'dark')
    return k.done()


def dome_window(i, n):
    k = Kit('Dome', (1, 1, 1), [DOWN])
    k.rnd(3, 0, 3, 29, 5, 29, 'plain', 5); k.rnd(6, 5, 6, 26, 9, 26, 'glass', 4); k.rnd(10, 9, 10, 22, 12, 22, 'glass', 3)
    k.b(15, 12, 10, 17, 12.8, 22, 'trim'); k.b(10, 12, 15, 22, 12.7, 17, 'trim')
    k.b(15, 5, 5.4, 17, 9.4, 10, 'trim'); k.b(15, 5, 22, 17, 9.4, 26.6, 'trim'); k.b(5.4, 5, 15, 10, 9.4, 17, 'trim'); k.b(22, 5, 15, 26.6, 9.4, 17, 'trim')
    return k.done()


def top_fins(i, n):
    k = Kit('Dome', (1, 1, 1), [DOWN])
    k.b(3, 0, 3, 29, 4, 29, 'dark')
    for x in (5, 10.5, 16, 21.5, 27): k.b(x - 1, 4, 4, x + 1, 16, 28, 'trim'); k.b(x - .4, 5, 28, x + .4, 14, 28.6, 'glow')
    k.b(4, 7, 14, 28, 9, 18, 'dark')
    return k.done()


def nose_cone(i, n):
    k = Kit('Dome', (1, 1, 1), [BACK])
    k.rnd(1, 1, 0, 31, 31, 8, 'hull', 6); k.rnd(4, 4, 8, 28, 28, 15, 'plain', 6); k.rnd(8, 8, 15, 24, 24, 21, 'plain', 5); k.rnd(11, 11, 21, 21, 21, 26, 'trim', 3); k.b(14, 14, 26, 18, 18, 31, 'dark')
    k.rnd(.4, .4, 2, 31.6, 31.6, 4, 'trim', 6)
    return k.done()


def brace(i, n):
    k = Kit('Parlour', (1, 1, 1), ['left', 'right', 'up', DOWN])
    k.b(0, 10, 9, 32, 22, 23, 'trim'); k.b(9, 0, 7, 23, 32, 25, 'plain'); k.b(7, 6, 5, 25, 26, 27, 'plain')
    k.b(10, 9, 27, 22, 23, 28, 'glass'); k.b(10, 9, 4, 22, 23, 5, 'glass')
    for y in (3, 27): k.b(8, y, 6, 24, y + 2, 26, 'trim')
    return k.done()


def parlour_nose(i, n):
    k = Kit('Parlour', (1, 1, 1), [BACK])
    k.taper(1, 1, 0, 31, 31, 28, 'plain', n=6, dx=.7, top=.55, bot=.25); k.b(-.4, 13, 0, 32.4, 17, 9, 'trim'); k.b(13, 11, 28, 19, 15, 31, 'trim'); k.b(14.5, 12, 31, 17.5, 14, 31.6, 'glow')
    return k.done()


def slope(i, n):
    k = Kit('Lantern', (1, 1, 1), [BACK, DOWN])
    k.taper(1, 0, 0, 31, 31, 32, 'plain', n=8, dx=.08, top=1); k.b(4, 31, 0, 6, 32, 3, 'trim'); k.b(26, 31, 0, 28, 32, 3, 'trim')
    k.b(.4, 1, 1, 1, 4, 28, 'glow'); k.b(31, 1, 1, 31.6, 4, 28, 'glow')
    return k.done()


def lamp_mast(i, n):
    k = Kit('Works', (1, 1, 1), [DOWN])
    k.b(9, 0, 9, 23, 4, 23, 'dark'); k.b(12, 4, 12, 20, 6, 20, 'trim'); k.b(14.5, 6, 14.5, 17.5, 25, 17.5, 'plain'); k.b(13, 25, 13, 19, 30, 19, 'glow'); k.b(12, 30, 12, 20, 31.5, 20, 'trim')
    k.b(8, 18, 15, 14.5, 19.5, 17, 'dark'); k.b(17.5, 18, 15, 24, 19.5, 17, 'dark')
    return k.done()


def pipes(i, n):
    k = Kit('Works', (1, 1, 1), ['front', BACK, DOWN])
    k.b(2, 0, 0, 30, 2, 32, 'dark')
    for x in (4, 13, 22): k.rnd(x, 2, 0, x + 6, 9, 32, 'trim' if x != 13 else 'plain', 1.5)
    for z in (5, 23): k.b(2.5, 1, z, 29.5, 10, z + 3, 'dark')
    k.b(14, 9, 13, 18, 14, 17, 'plain'); k.b(12.5, 14, 14, 19.5, 15, 16, 'trim')
    return k.done()


COCKPITS = {'Finch cockpit': finch, 'Curlew cockpit': curlew, 'Kestrel cockpit': kestrel, 'Mantis cockpit': mantis, 'Puffin cockpit': puffin, 'Curlew bridge': curlew_bridge,
            'Puffin bridge': puffin_bridge, 'Finch bridge': finch_bridge, 'Mantis command bridge': mantis_bridge, 'Kestrel bridge': kestrel_bridge, 'Mantis bridge': mantis_long_bridge, 'Heron bridge': heron_bridge}
# Each room's plain one, which it does the work of, and its mass beside it; then its cells.
ROOMS = {'Iron quarters': ('quarters', 3, 1, 1), 'Dome quarters': ('quarters', 0, 1, 1), 'Parlour quarters': ('quarters', -1, 1, 1), 'Works galley': ('galley', 2, 2, 3), 'Parlour galley': ('galley', -1, 2, 3),
         'Works workshop': ('workshop', 2, 1, 2), 'Dome bunk room': ('bunk_room', 0, 1, 2), 'Lantern bunk room': ('bunk_room', -3, 1, 2)}
# Hull and mass.
HULLS = {'Iron cowl': (cowl, 5, 9), 'Iron keel': (keel, 5, 10), 'Iron wing': (iron_wing, 5, 10), 'Dome window': (dome_window, 2, 3), 'Dome top fins': (top_fins, 2, 3), 'Dome nose cone': (nose_cone, 4, 6),
         'Parlour brace': (brace, 4, 7), 'Parlour nose': (parlour_nose, 4, 6), 'Lantern slope': (slope, 3, 5), 'Works lamp mast': (lamp_mast, 2, 3), 'Works pipes': (pipes, 3, 5)}
SAYS = {
    'Finch cockpit': 'A small round shell with a framed canopy. Light, and yours from the start.',
    'Curlew cockpit': 'Cream and brass round one tall window.',
    'Kestrel cockpit': 'Ribbed armour and a slit of glass under a heavy brow.',
    'Mantis cockpit': 'A long wedge, two cells from tail to nose, with glass stepping down its back.',
    'Puffin cockpit': 'A working cab in a roll cage, with room for three.',
    'Curlew bridge': 'Two decks of cream and brass. The helm stands upstairs behind a wraparound window.',
    'Puffin bridge': 'One wide band of window under a visor, and five seats.',
    'Finch bridge': 'The round shell, three across, with glass from wall to wall.',
    'Mantis command bridge': 'A broad wedge with two feelers, light for a bridge of its class.',
    'Kestrel bridge': 'Two decks of plate with one long slit of glass. The helm is upstairs, under the brow.',
    'Mantis bridge': 'The long wedge at full size, three cells each way, with glass in steps down to the nose.',
    'Heron bridge': 'A fortress: ribbed walls, a tower over them and a mast on top. The helm is at the head of the tower.',
    'Iron quarters': 'The ship\'s home behind armour: the Ship\'s Nest and two bunks.', 'Dome quarters': 'The ship\'s home in a round white shell: the Ship\'s Nest and two bunks.',
    'Parlour quarters': 'The ship\'s home in wood and brass: the Ship\'s Nest and two bunks.', 'Works galley': 'A mess hall two cells wide and three long, with a larder and a stove. Food eaten aboard fills 20% more.',
    'Parlour galley': 'A dining room two cells wide and three long, with a larder and a stove. Food eaten aboard fills 20% more.', 'Works workshop': 'A long room with the Fitter\'s bench: a crafting grid aboard, and near it the hull mends slowly from iron in the hold, out of a fight and never past 60%.',
    'Dome bunk room': 'A long round room with two bunks for crew. A ship may have two.', 'Lantern bunk room': 'A slim, lit room with two bunks for crew. A ship may have two.',
    'Iron cowl': 'A sloped plate for the edge of a roof or the front of a wall.', 'Iron keel': 'A deep blade under the hull.', 'Iron wing': 'A thick armoured wing with a mount on its back. Flip it for the other side.',
    'Dome window': 'A round skylight. Turn a room\'s roof into a view.', 'Dome top fins': 'Cooling fins for the top of the ship.', 'Dome nose cone': 'A round nose for the front of a room.', 'Parlour brace': 'A strut that holds two parts a cell apart.',
    'Parlour nose': 'A pointed nose banded in brass.', 'Lantern slope': 'A smooth slope from a roof down to a deck.', 'Works lamp mast': 'A lamp on a post, to be seen by.', 'Works pipes': 'Pipework that runs along a roof.',
}

# The rest of the hull shapes, and the other makes of the ones above. Their hull and mass go by how many cells they fill.
def _makes(first, more): return lambda i, n: more[i - 1]() if i else first(i, n)


for line, more in plates.MORE.items(): HULLS[line] = (_makes(HULLS[line][0], more), *HULLS[line][1:])
HULLS.update({name: (draw, None, None) for name, (draw, _) in plates.PLATES.items()})
SAYS.update({name: says for name, (_, says) in plates.PLATES.items()})


def weight(design, i, size):
    """Hull and mass of a mark: two and three for one cell, and never more than five and ten."""
    _, hull, mass = HULLS[design]
    if hull is not None and i == 0: return {'hull': hull, 'mass': mass}
    cells = size[0] * size[1] * size[2]
    return {'hull': min(5, 1 + cells), 'mass': min(10, 1 + 2 * cells)}
