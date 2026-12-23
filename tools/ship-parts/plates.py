"""The hull shapes that give a ship its outline: cowls, caps, bumpers, noses, spines, wings, braces, fins and pipes. Each maker
has its own surface, and a family of shapes is drawn once and told its maker and size. Thirty-two units a cell, z to the bow.
None of them does anything but add hull and mass."""
from kit import ALL, Kit

BACK, DOWN = 'back', 'down'
FLIP = {'front': 'back', 'back': 'front', 'left': 'right', 'right': 'left'}


# ---- surfaces ------------------------------------------------------------------------------------------------------------

def slab(k, maker, x0, y0, z0, x1, y1, z1):
    """A solid block in its maker's plating, with what marks the maker on its sides and top."""
    w, h, l = x1 - x0, y1 - y0, z1 - z0
    if maker == 'Dome':
        r = min(4, w / 5, h / 4)
        k.b(x0 + r, y0, z0, x1 - r, y1, z1, 'plain'); k.b(x0, y0, z0, x0 + r, y1 - r, z1, 'plain'); k.b(x1 - r, y0, z0, x1, y1 - r, z1, 'plain')
        if l > 14: k.b(x0 + w * .3, y1, z0 + 3, x1 - w * .3, y1 + .8, z1 - 3, 'trim')
    elif maker == 'Parlour':
        k.b(x0 + .6, y0, z0, x1 - .6, y1, z1, 'plain'); k.b(x0, y0 + h * .55, z0, x1, y0 + h * .55 + min(3, h / 4), z1, 'trim')
        if l > 14: k.b(x0 + w * .15, y1, z0 + 2, x1 - w * .15, y1 + .7, z1 - 2, 'trim')
    elif maker == 'Lantern':
        k.b(x0 + .6, y0, z0, x1 - .6, y1, z1, 'plain')
        if h > 8: k.b(x0, y0 + 2, z0 + 2, x1, y0 + 4, z1 - 2, 'glow')
        if l > 14: k.b(x0 + w * .2, y1, z0 + 3, x0 + w * .2 + 2, y1 + .7, z1 - 3, 'trim'); k.b(x1 - w * .2 - 2, y1, z0 + 3, x1 - w * .2, y1 + .7, z1 - 3, 'trim')
    elif maker == 'Works':
        k.b(x0 + 1, y0, z0, x1 - 1, y1, z1, 'plain'); k.b(x0, y1 - min(4, h / 3), z0, x1, y1 - .8, z1, 'trim')
        for a in range(int(z0) + 4, int(z1) - 4, 9): k.b(x0 + 4, y1, a, x1 - 4, y1 + .8, a + 3, 'dark')
    elif maker == 'Scale':
        rows = max(1, round(l / 11))
        for i in range(rows):
            a, e = z0 + l * i / rows, z0 + l * (i + 1) / rows
            k.b(x0 + .8, y0, a, x1 - .8, y1 - 1.5, e, 'plain'); k.b(x0 + 2, y1 - 1.5, a, x1 - 2, y1 + .2, e - 3, 'trim' if i % 2 else 'plain')
            k.b(x0, y0 + h * .3, a + 1, x1, y0 + h * .7, e - 4, 'dark')
    else:
        k.b(x0 + .8, y0, z0, x1 - .8, y1, z1, 'plain'); k.b(x0, y0 + h * .25, z0 + 1.5, x1, y0 + h * .7, z1 - 1.5, 'trim')
        for a in range(int(z0) + 4, int(z1) - 4, 8): k.b(x0 + 5, y1, a, x1 - 5, y1 + .8, a + 4, 'dark')


STEPS = {'Iron': 5, 'Dome': 6, 'Parlour': 6, 'Lantern': 8, 'Works': 4, 'Scale': 4}


def slope(k, maker, box, to, keep=.2, under=False, curve=1.0):
    """A block whose top comes down toward one side in its maker's steps; {@code under} hangs it upside down."""
    x0, y0, z0, x1, y1, z1 = box
    n, h = STEPS[maker], y1 - y0
    for i in range(n):
        a, e, tall = i / n, (i + 1) / n, h * (1 - (1 - keep) * (i / (n - 1)) ** curve)
        lo, hi = (y1 - tall, y1) if under else (y0, y0 + tall)
        if to in ('front', 'back'):
            p, q = (z0 + (z1 - z0) * a, z0 + (z1 - z0) * e) if to == 'front' else (z1 - (z1 - z0) * e, z1 - (z1 - z0) * a)
            c = lambda pad, y, yy, m, s=0: k.b(x0 + pad, y, p + s, x1 - pad, yy, q - s, m)
        else:
            p, q = (x0 + (x1 - x0) * a, x0 + (x1 - x0) * e) if to == 'right' else (x1 - (x1 - x0) * e, x1 - (x1 - x0) * a)
            c = lambda pad, y, yy, m, s=0: k.b(p + s, y, z0 + pad, q - s, yy, z1 - pad, m)
        skin, edge = 1.2, (lambda m, pad, t: c(pad, lo - t if under else hi, lo if under else hi + t, m, .8))
        c(skin, lo, hi, 'plain')
        if maker == 'Dome' and i % 3 == 0: edge('trim', 5, .7)
        if maker == 'Parlour' and i % 2 == 0: c(.2, hi - 3 if not under else lo + 1, hi - 1 if not under else lo + 3, 'trim')
        if maker == 'Lantern' and tall > 6 and i % 2: c(.4, lo + 2 if not under else hi - 4, lo + 4 if not under else hi - 2, 'glow')
        if maker == 'Works': edge('dark' if i % 2 else 'trim', 6, .7)
        if maker == 'Iron' and tall > 8: c(.2, lo + 3 if not under else hi - 6, lo + 6 if not under else hi - 3, 'trim')
        if maker == 'Scale': edge('trim' if i % 2 else 'dark', 3, .9)


def bell(k, x, y, z, r, d=1, axis='z', mat='trim'):
    """A small nozzle whose mouth is {@code r} wide, pointing to the bow (d = 1), the stern (-1), or out to the right (axis x)."""
    def b(a0, a1, w, m):
        a0, a1 = min(a0, a1), max(a0, a1)
        k.b(*((x - w, y - w, a0, x + w, y + w, a1) if axis == 'z' else (a0, y - w, z - w, a1, y + w, z + w)), m)
    o = z if axis == 'z' else x
    b(o, o + 4 * d, r * .6, 'dark'); b(o + 4 * d, o + 8 * d, r, mat); b(o + 8 * d, o + 8.8 * d, r * .7, 'glow')


# ---- the families --------------------------------------------------------------------------------------------------------

def kit(maker, size, join): return Kit(maker, size, join)


def cowl(maker, to, size=(1, 1, 1), keep=.2, side=False, under=False, curve=1.0):
    """A sloped plate: for a roof, or with {@code side} for a ship's flank, where it leans on the part to its left."""
    X, Y, Z = (32 * v for v in size)
    join = ['left', FLIP.get(to, BACK)] if side else [FLIP.get(to, BACK), 'up' if under else DOWN]
    k = kit(maker, size, join)
    if side:  # its tall side is at the hull: steps along the ship, thinner toward the end it points at
        n = STEPS[maker]
        for i in range(n):
            t = i / max(1, n - 1); a, e = Z * i / n, Z * (i + 1) / n
            if to == 'back': a, e = Z - e, Z - a
            w = X * (1 - (1 - keep) * t ** curve) - 2
            k.b(0, 1.5, a, w, Y - 1.5, e, 'plain')
            if Y > 32: k.b(0, Y * .47, a, w + 1, Y * .47 + 3, e, 'trim')
            for y in (Y * .2, Y * .74): k.b(w - 2, y, a + .6, w + .9, y + 2.4, e - .6, 'trim' if i % 2 == 0 else 'dark')
        return k.done()
    slope(k, maker, (0, 0, 0, X, Y - 1, Z), to, keep, under, curve)
    return k.done()


def run(maker, size=(1, 1, 1), side=False, thick=1.0):
    """The stretch between two sloped ends."""
    X, Y, Z = (32 * v for v in size)
    k = kit(maker, size, ['left', 'front', BACK] if side else ['front', BACK, DOWN])
    if side:
        k.b(0, 1.5, 0, X * thick - 2, Y - 1.5, Z, 'plain')
        for y in (Y * .2, Y * .74): k.b(X * thick - 2, y, 1, X * thick - 1, y + 2.4, Z - 1, 'trim')
        for a in range(4, Z - 5, 9): k.b(X * thick - 2, Y * .4, a, X * thick - .8, Y * .6, a + 5, 'dark')
        if Y > 32: k.b(X * thick - 2, Y * .47, 0, X * thick - .4, Y * .47 + 3, Z, 'trim')
    else: slab(k, maker, 0, 0, 0, X, Y * thick - 1, Z)
    return k.done()


def cap(maker, to, size=(1, 1, 1), deep=.5, r=.16, lamp=True):
    """A shallow lid that closes an end or a side."""
    X, Y, Z = (32 * v for v in size)
    k = kit(maker, size, [FLIP[to]])
    n = 3
    for i in range(n):
        p = r * i
        if to in ('front', 'back'):
            d = Z * deep; a, e = d * i / n, d * (i + 1) / n
            if to == 'back': a, e = Z - e, Z - a
            k.b(1 + X * p, 1 + Y * p, a, X - 1 - X * p, Y - 1 - Y * p, e, 'plain' if i != 1 or maker in ('Dome', 'Lantern') else 'dark')
            if i == 0: k.b(.4, Y * .4, a + 1, X - .4, Y * .6, e - 1, 'trim')
            if i == n - 1 and lamp: z = e if to == 'front' else a - .8; k.b(X * .42, Y * .42, z, X * .58, Y * .58, z + .8, 'glow')
        else:
            d = X * deep; a, e = d * i / n, d * (i + 1) / n
            k.b(a, 1 + Y * p, 1 + Z * p * .7, e, Y - 1 - Y * p, Z - 1 - Z * p * .7, 'plain' if i != 1 or maker in ('Dome', 'Lantern') else 'dark')
            if i == 0: k.b(a + 1, Y * .4, .4, e - 1, Y * .6, Z - .4, 'trim')
            if i == n - 1 and lamp: k.b(e, Y * .42, Z * .3, e + .8, Y * .54, Z * .7, 'glow')
    return k.done()


def nose(maker, size=(1, 1, 1), top=.55, bot=.25, dx=.7, tip='lamp', n=6):
    """A pointed front for a room or a bridge."""
    X, Y, Z = (32 * v for v in size)
    k, end = kit(maker, size, [BACK]), Z - (4 if tip else 0)
    k.taper(1, 1, 0, X - 1, Y - 1, end, 'plain', n=n, dx=dx, top=top, bot=bot)
    k.b(-.4, Y * .4, 0, X + .4, Y * .53, end / n * 1.6, 'trim')
    mx, my = X / 2, 1 + (Y - 2) * ((bot + 1 - top) / 2 * (n - 1) / n + .5 / n)
    if tip == 'lamp': k.b(mx - 3, my - 2, end, mx + 3, my + 2, end + 3, 'trim'); k.b(mx - 1.5, my - 1, end + 3, mx + 1.5, my + 1, end + 3.6, 'glow')
    elif tip == 'spike': k.b(mx - 1.5, my - 1.5, end, mx + 1.5, my + 1.5, end + 3.5, 'steel'); k.b(mx - .8, my - .8, end + 3.5, mx + .8, my + .8, end + 6, 'glow')
    elif tip == 'glass':
        for i in range(1, n - 1):
            t = i / n; y = Y - 1 - (Y - 2) * t * top
            k.b(X * .36, y, end * i / n + .8, X * .64, y + .8, end * (i + 1) / n - .8, 'glass')
        k.b(mx - 4, my - 2, end, mx + 4, my + 2, end + 2, 'dark')
    elif tip == 'chin': k.b(X * .2, 2, 0, X * .8, Y * .3, end * .8, 'dark'); k.b(mx - X * .18, my - 2, end, mx + X * .18, my + 1, end + 1, 'glow')
    return k.done()


def retro(maker, side=False, bells=2):
    """Nozzles that point ahead, to brake with."""
    k = kit(maker, (1, 1, 1), ['left'] if side else [DOWN, BACK])
    if side:
        slab(k, maker, 0, 6, 2, 15, 26, 22); k.b(0, 4, 0, 4, 28, 24, 'dark')
        for y in ((11, 21) if bells == 2 else (16,)): bell(k, 8, y, 22, 4.4)
    else:
        slab(k, maker, 4, 3, 0, 28, 17, 21); k.b(2, 0, 0, 30, 3, 24, 'dark')
        for x in {1: (16,), 2: (10, 22), 3: (8, 16, 24)}[bells]: bell(k, x, 9.5, 21, 4.6 if bells < 3 else 3.4)
    return k.done()


def wing(maker, size, tip=.4, sweep=0.0, thick=10, fin=0, mount=True, back=False):
    """A wing that grows out of the part to its left. {@code sweep} moves its tip aft, {@code fin} stands on the tip."""
    X, Y, Z = (32 * v for v in size)
    k, n = kit(maker, size, ['left', 'up'] if mount else ['left']), 3 + size[0]
    y0, chord = 15 - thick / 2, Z - 6
    for i in range(n):
        t, a, e = i / (n - 1), X * i / n, X * (i + 1) / n - (1.5 if i == n - 1 else 0)
        long_, th = chord * (1 - (1 - tip) * t), thick * (1 - .4 * t)
        z1 = Z - 3 - sweep * (chord - long_ if long_ < chord else 0)
        z0 = z1 - long_
        if back: z0, z1 = Z - z1, Z - z0
        y = 15 - th / 2
        k.b(a, y, z0, e, y + th, z1, 'plain'); k.b(a, y + th * .3, z1, e, y + th * .7, z1 + 1.2, 'trim' if maker != 'Lantern' else 'glow')
        if i % 2 == 0 and i < n - 1: k.b(a + 1.5, y + th, z0 + 4, e - 1.5, y + th + .8, z1 - 5, 'dark' if maker != 'Dome' else 'trim')
        if i == n - 1:
            k.b(e - 2, y - 1, z0 - 1, e + 1, y + th + 1 + fin, z0 + (z1 - z0) * .75, 'trim'); k.b(e + 1, 14, z0 + 3, e + 1.4, 16.5, z0 + 6, 'glow')
    if mount: k.b(7, 15 + thick / 2 - 2, Z * .3, 21, 32, Z * .3 + min(26, Z * .5), 'dark'); k.b(5, 28, Z * .3 - 1, 23, 31, Z * .3 + min(26, Z * .5) + 1, 'trim')
    return k.done()


def fins(maker, side=False, count=5):
    """Cooling fins, on a roof or on a flank."""
    k = kit(maker, (1, 1, 1), ['left'] if side else [DOWN])
    step = 26 / count
    if side:
        k.b(0, 3, 3, 4, 29, 29, 'dark')
        for i in range(count): y = 3 + step * (i + .5); k.b(4, y - 1, 4, 16, y + 1, 28, 'trim'); k.b(5, y - .4, 28, 14, y + .4, 28.6, 'glow')
        k.b(7, 4, 14, 9, 28, 18, 'dark')
    else:
        k.b(3, 0, 3, 29, 4, 29, 'dark')
        for i in range(count): z = 3 + step * (i + .5); k.b(4, 4, z - 1, 28, 15, z + 1, 'plain' if i % 2 else 'trim'); k.b(28, 5, z - .4, 28.6, 13, z + .4, 'glow')
        k.b(14, 7, 4, 18, 9, 28, 'dark')
    return k.done()


def spine(maker, i, long_=1):
    """A ridge along a ship's back, in several makes that join end to end."""
    Z = 32 * long_
    k = kit(maker, (1, 1, long_), ['front', BACK, DOWN])
    k.b(5, 0, 0, 27, 5, Z, 'dark')
    ridge = lambda a, e, h, w=6: (k.b(16 - w, 5, a, 16 + w, h, e, 'plain'), k.b(16 - w - .8, 7, a, 16 + w + .8, 9.5, e, 'trim'))
    if i == 0: ridge(0, Z, 16); k.b(13, 16, 3, 19, 17, Z - 3, 'trim')
    elif i == 1:  # vents
        ridge(0, Z, 14)
        for a in range(3, Z - 5, 7): k.b(8.6, 10.5, a, 23.4, 13, a + 4, 'dark'); k.b(11, 14, a, 21, 15.5, a + 3.5, 'dark')
    elif i == 2:  # pipes
        ridge(0, Z, 11, 4)
        for x in (7, 21): k.rnd(x, 5, 0, x + 5, 11, Z, 'trim', 1.5)
        for a in (5, Z - 9): k.b(6, 4, a, 26, 12.5, a + 4, 'dark')
    elif i == 3: ridge(0, Z, 12); slab(k, maker, 8, 12, 7, 24, 21, Z - 7); k.b(14, 21.8, 12, 18, 22.6, Z - 12, 'glow')  # a hatch
    elif i == 4: ridge(0, Z, 9, 12); k.b(7, 9, 4, 25, 11, Z - 4, 'plain'); k.b(12, 11, 6, 20, 12, Z - 6, 'dark')  # low and wide
    else:  # an end, down to the bow or the stern
        for j in range(5):
            a, e = Z * j / 5, Z * (j + 1) / 5
            if i == 6: a, e = Z - e, Z - a
            ridge(a, e, 17 - 2.2 * j, 6.5 - .6 * j)
        k.b(14, 6, Z if i == 5 else -.8, 18, 9, Z + .8 if i == 5 else 0, 'glow')
    return k.done()


def bumper(maker, part, size=(1, 1, 1)):
    """Thick armour along a flank: a rounded end, a straight run and the other end."""
    X, Y, Z = (32 * v for v in size)
    k = kit(maker, size, ['left'] + {'fore': [BACK], 'run': ['front', BACK], 'end': ['front']}[part])
    for i in range(4):
        a, e = Z * i / 4, Z * (i + 1) / 4
        w = 20 - (0 if part == 'run' else 4.5 * max(0, i - 1))
        if part == 'end': a, e = Z - e, Z - a
        k.b(0, 5, a, w, 27, e, 'plain'); k.b(w, 9, a + .5, w + 3, 23, e - .5, 'dark' if i % 2 else 'trim'); k.b(0, 3.5, a, w * .7, 5, e, 'trim'); k.b(0, 27, a, w * .7, 28.5, e, 'trim')
    return k.done()


def brace(maker, form):
    """A frame that holds two parts a cell apart: in every direction it joins."""
    k = kit(maker, (1, 1, 2) if form == 'struts' else (1, 1, 1), {'post': ['left', 'right', 'up', DOWN], 'arch': ['left', 'right', 'up', DOWN], 'struts': ['front', BACK, 'left', 'right'], 'cross': ALL, 'mount': ['front', BACK, 'left', 'right', 'up', DOWN]}[form])
    if form == 'post':
        k.b(0, 11, 10, 32, 21, 22, 'plain'); k.b(11, 0, 10, 21, 32, 22, 'plain'); k.b(8, 8, 7, 24, 24, 25, 'dark'); k.b(12, 12, 25, 20, 20, 26, 'glow')
        for x in (0, 28): k.b(x, 8, 7, x + 4, 24, 25, 'trim')
        for y in (0, 28): k.b(8, y, 7, 24, y + 4, 25, 'trim')
    elif form == 'arch':
        for x in (0, 26): k.b(x, 0, 6, x + 6, 32, 26, 'plain'); k.b(x - .2 if x == 0 else x + 1, 6, 9, x + 5 if x == 0 else x + 6.2, 26, 23, 'trim')
        for y in (0, 26): k.b(6, y, 6, 26, y + 6, 26, 'plain')
        for x in (6, 22): k.b(x, 6, 10, x + 4, 10, 22, 'dark'); k.b(x, 22, 10, x + 4, 26, 22, 'dark')
        k.b(12, 12, 8, 20, 20, 24, 'dark'); k.b(14.5, 6, 13, 17.5, 12, 19, 'steel'); k.b(14.5, 20, 13, 17.5, 26, 19, 'steel'); k.b(13.5, 13.5, 24, 18.5, 18.5, 24.8, 'glow')
    elif form == 'struts':
        for z in (0, 58): k.b(2, 4, z, 30, 28, z + 6, 'plain'); k.b(0, 13, z + 1, 32, 19, z + 5, 'trim')
        for x in (4, 24):
            for y in (6, 22): k.b(x, y, 6, x + 4, y + 4, 58, 'dark')
        k.b(3, 5, 28, 29, 27, 36, 'plain'); k.b(0, 12, 29, 32, 20, 35, 'trim'); k.b(13, 13, 6, 19, 19, 28, 'glow'); k.b(13, 13, 36, 19, 19, 58, 'glow')
    elif form == 'cross':
        for x in (0, 27):
            for y in (0, 27): k.b(x, y, 0, x + 5, y + 5, 32, 'plain')
        for z in (0, 28):
            for a in (0, 27): k.b(5, a, z, 27, a + 5, z + 4, 'trim'); k.b(a, 5, z, a + 5, 27, z + 4, 'trim')
        for j in range(4): k.b(5 + 5.5 * j, 5 + 5.5 * j, 13, 10.5 + 5.5 * j, 10.5 + 5.5 * j, 19, 'dark'); k.b(21.5 - 5.5 * j, 5 + 5.5 * j, 13.2, 27 - 5.5 * j, 10.5 + 5.5 * j, 18.8, 'dark')
    else:
        k.b(3, 3, 0, 29, 29, 32, 'plain'); k.b(0, 11, 4, 32, 21, 28, 'trim'); k.b(11, 0, 4, 21, 32, 28, 'trim')
        for x in (3, 25):
            for y in (3, 25): k.b(x - .6 if x == 3 else x, y - .6 if y == 3 else y, 12, x + 4 if x == 3 else x + 4.6, y + 4 if y == 3 else y + 4.6, 20, 'dark')
    return k.done()


def riser(maker, form):
    """A block between two decks that no one walks in."""
    k = kit(maker, (1, 1, 1), ['up', DOWN])
    for y in (0, 27): k.b(1, y, 1, 31, y + 5, 31, 'trim')
    if form:
        for x in (4, 20):
            for z in (4, 20): k.b(x, 5, z, x + 8, 27, z + 8, 'plain')
        k.b(13, 5, 13, 19, 27, 19, 'glow')
    else:
        k.b(5, 5, 5, 27, 27, 27, 'plain')
        for y in (9, 15, 21): k.b(4, y, 8, 28, y + 2.5, 24, 'dark')
    return k.done()


def pipes(maker, form):
    k = kit(maker, (1, 1, 1), [BACK, DOWN] if form == 0 else ['front', BACK, DOWN])
    k.b(2, 0, 0, 30, 2, 32, 'dark')
    if form == 0:  # they come down from the roof at the front
        for x in (4, 13, 22): k.rnd(x, 2, 0, x + 6, 9, 22, 'trim' if x != 13 else 'plain', 1.5); k.b(x - .5, 2, 22, x + 6.5, 10, 28, 'dark')
        k.b(2.5, 1, 6, 29.5, 10, 9, 'dark')
    else:  # a tank with a pipe each side
        k.rnd(9, 3, 4, 23, 16, 28, 'plain', 3); k.b(8.5, 6, 12, 23.5, 13, 20, 'trim')
        for x in (3, 25): k.b(x, 2, 0, x + 4, 7, 32, 'trim'); k.b(x if x < 9 else 22, 3.5, 14, x + 7 if x < 9 else 28, 6, 18, 'dark')
        k.b(14, 16, 14, 18, 18, 18, 'glow')
    return k.done()


def jets(maker):
    k = kit(maker, (1, 1, 1), ['left'])
    slab(k, maker, 0, 5, 4, 12, 27, 28); k.b(0, 3, 2, 3, 29, 30, 'dark')
    for y in (11, 21):
        for z in (10, 22): bell(k, 12, y, z, 3.6, axis='x')
    return k.done()


def tail(maker):
    k = kit(maker, (1, 2, 2), [DOWN, 'front'])
    k.b(7, 0, 0, 25, 8, 64, 'plain'); k.b(6, 3, 4, 26, 5.5, 60, 'trim')
    for j in range(6): k.b(13, 8 + 8.5 * j, 2 + 1.5 * j, 19, 16.5 + 8.5 * j, 54 - 7 * j, 'plain'); k.b(13.8, 8 + 8.5 * j, 54 - 7 * j, 18.2, 16.5 + 8.5 * j, 55.5 - 7 * j, 'trim')
    k.b(12.2, 40, 11, 19.8, 52, 20, 'trim'); k.b(12, 59, 9, 20, 62, 21, 'dark'); k.b(14.5, 62, 13, 17.5, 63.5, 16, 'glow')
    return k.done()


def skid(maker):
    k = kit(maker, (1, 1, 2), ['up'])
    k.b(9, 28, 0, 23, 32, 64, 'dark')
    for z in (12, 42): k.b(12, 12, z, 20, 28, z + 10, 'plain'); k.b(11, 18, z + 2, 21, 22, z + 8, 'trim')
    k.b(10, 6, 4, 22, 12, 58, 'plain'); k.b(11, 8, 58, 21, 15, 62, 'plain'); k.b(9.4, 8, 10, 22.6, 10, 52, 'trim')
    return k.done()


def hull(maker, size):
    X, Y, Z = (32 * v for v in size)
    k = kit(maker, size, ALL)
    slab(k, maker, 0, 1, 0, X, Y - 1, Z)
    return k.done()


def service(maker):
    k = kit(maker, (1, 1, 1), ['up', DOWN])
    k.b(1, 0, 1, 31, 4, 31, 'plain'); k.b(3, 4, 3, 29, 6, 29, 'dark'); k.b(5, 6, 5, 27, 26, 27, 'plain'); k.b(1, 27, 1, 31, 32, 31, 'trim')
    for z in (8, 15, 22): k.b(4.4, 10, z, 27.6, 22, z + 3, 'glow')
    return k.done()


def feelers(maker):
    k = kit(maker, (1, 1, 1), [BACK])
    k.b(3, 6, 0, 29, 22, 10, 'plain'); k.b(2, 11, 1, 30, 16, 8, 'trim')
    for x, l in ((7, 28), (13, 31), (19, 31), (25, 24)): k.b(x - 1, 12, 10, x + 1, 14, l, 'steel'); k.b(x - 1.6, 11.4, l, x + 1.6, 14.6, l + 2, 'glow')
    k.dish(16, 22, 5, 6)
    return k.done()


def mast(maker):
    k = kit(maker, (1, 1, 1), [DOWN])
    k.b(8, 0, 8, 24, 3, 24, 'plain'); k.b(10, 3, 10, 22, 6, 22, 'trim')
    k.b(15, 6, 15, 17, 28, 17, 'steel'); k.b(9, 20, 15.4, 23, 21.5, 16.6, 'steel'); k.b(11, 25, 15.4, 21, 26.5, 16.6, 'steel'); k.b(14, 28, 14, 18, 31, 18, 'glow')
    k.antenna(11, 5, 20, 12); k.dish(20, 5, 12, 4)
    return k.done()


# Each design: how to draw a mark of it, and what to say about it. Marks of one line are the makes there are of it.
of = lambda *makes: (lambda i, n: makes[min(i, len(makes) - 1)]())
one = lambda f, *a, **o: (lambda: f(*a, **o))
I, D, P, L, W, S = 'Iron', 'Dome', 'Parlour', 'Lantern', 'Works', 'Scale'
PLATES = {
    'Iron belly': (of(one(cowl, I, 'front', (1, 1, 2), under=True)), 'Armour that hangs under the bow and climbs forward.'),
    'Iron belly end': (of(one(cowl, I, 'back', (1, 1, 2), under=True)), 'Armour that hangs under the stern and climbs aft.'),
    'Iron bow top': (of(one(cowl, I, 'front', (2, 1, 2), keep=.3)), 'The upper half of a broad armoured bow.'),
    'Iron bow foot': (of(one(cowl, I, 'front', (2, 1, 2), keep=.3, under=True)), 'The lower half of a broad armoured bow.'),
    'Iron brace': (of(one(brace, I, 'post')), 'A heavy joint that holds parts a cell apart, on four sides.'),
    'Iron retro': (of(one(retro, I)), 'Two nozzles that point ahead. For looks: it doesn\'t brake the ship.'),
    'Iron bumper': (of(one(bumper, I, 'fore')), 'The front end of a thick bumper along a flank.'),
    'Iron bumper run': (of(one(bumper, I, 'run')), 'A straight length of bumper.'),
    'Iron bumper end': (of(one(bumper, I, 'end')), 'The back end of a bumper.'),
    'Iron slab': (of(one(hull, I, (1, 1, 2))), 'A solid block of hull, two cells long.'),
    'Iron fins': (of(one(fins, I, count=6)), 'Six cooling fins across the roof.'),
    'Iron skid': (of(one(skid, I)), 'A long runner under the hull. It looks like gear and carries nothing.'),
    'Iron spine': (of(*(one(spine, I, i, 2 if i in (0, 4) else 1) for i in range(7))), 'A ridge for a ship\'s back. Seven makes that join end to end.'),
    'Iron tail': (of(one(tail, I)), 'A tall fin for the stern.'),
    'Iron wing 1 end': (of(one(wing, I, (2, 1, 2), tip=.5, sweep=0, mount=False, fin=8)), 'The back half of an armoured wing.'),
    'Iron wing 4 end': (of(one(wing, I, (2, 1, 2), tip=.3, sweep=0, thick=8, mount=False)), 'The back half of a slim wing.'),
    'Iron wing 5 end': (of(one(wing, I, (3, 1, 2), tip=.35, sweep=0, thick=11, mount=False, fin=12)), 'The back half of a wide wing.'),
    'Dome brace': (of(one(brace, D, 'post')), 'A clean white joint that holds parts a cell apart.'),
    'Dome retro': (of(one(retro, D, bells=3)), 'Three small nozzles that point ahead. For looks: it doesn\'t brake the ship.'),
    'Dome low cowl': (of(one(cowl, D, 'front', keep=.25)), 'A smooth slope from a roof down to the front.'),
    'Dome low side cowl': (of(one(cowl, D, 'front', side=True, keep=.35)), 'A flank plate, one cell high, that narrows to the front.'),
    'Dome low side run': (of(one(run, D, side=True)), 'A straight flank plate, one cell high.'),
    'Dome low side end': (of(one(cowl, D, 'back', side=True, keep=.35)), 'A flank plate, one cell high, that narrows aft.'),
    'Dome high side cowl': (of(one(cowl, D, 'front', (1, 2, 1), side=True, keep=.35)), 'A flank plate, two cells high, that narrows to the front.'),
    'Dome high side run': (of(one(run, D, (1, 2, 1), side=True)), 'A straight flank plate, two cells high.'),
    'Dome high side end': (of(one(cowl, D, 'back', (1, 2, 1), side=True, keep=.35)), 'A flank plate, two cells high, that narrows aft.'),
    'Dome high cowl': (of(one(cowl, D, 'front', (1, 2, 1), keep=.15)), 'A tall slope, two cells from top to foot.'),
    'Dome high run': (of(one(run, D, (1, 2, 1))), 'A tall block between two tall slopes.'),
    'Dome high end': (of(one(cowl, D, 'back', (1, 2, 1), keep=.15)), 'A tall slope that comes down aft.'),
    'Dome struts': (of(one(brace, D, 'struts')), 'An open frame two cells long, to hang engines from.'),
    'Dome side fins': (of(one(fins, D, side=True)), 'Cooling fins for a flank. Flip them for the other side.'),
    'Dome fins': (of(one(fins, D, count=4)), 'Four broad cooling fins across the roof.'),
    'Dome jets': (of(one(jets, D)), 'Four small nozzles on a flank. For looks: they don\'t turn the ship.'),
    'Dome wing': (of(one(wing, D, (2, 1, 2), tip=.55, sweep=.8, thick=9)), 'A smooth white wing with a mount on its back.'),
    'Dome great nose': (of(one(nose, D, (3, 3, 2), top=.45, bot=.35, n=7, tip='glass')), 'A nose three cells wide and high, for the front of a great room.'),
    'Parlour retro': (of(one(retro, P)), 'Two brass nozzles that point ahead. For looks: it doesn\'t brake the ship.'),
    'Parlour cap fore': (of(one(cowl, P, 'front', keep=.45, curve=1.6)), 'A rounded cap for the front of a roof.'),
    'Parlour cap aft': (of(one(cowl, P, 'back', keep=.45, curve=1.6)), 'A rounded cap for the back of a roof.'),
    'Parlour side cap': (of(one(cap, P, 'right')), 'A lid with a lamp that closes a flank.'),
    'Parlour tail cap': (of(one(cap, P, 'back', deep=.6)), 'A lid that closes the stern.'),
    'Parlour cowl': (of(one(cowl, P, 'right', keep=.2), one(cowl, P, 'right', (1, 1, 2), keep=.4, curve=1.6), one(cowl, P, 'right', (1, 3, 1), keep=.12)), 'A slope from the roof down a flank: short, long, or three cells high.'),
    'Parlour engine brace': (of(one(brace, P, 'arch'), one(brace, P, 'post')), 'A brass frame that holds an engine off the hull.'),
    'Parlour engine mount': (of(one(brace, P, 'mount')), 'A solid block to bolt engines to, on any side.'),
    'Lantern service plate': (of(one(service, L)), 'A lit plinth to stand equipment on.'),
    'Lantern retro': (of(one(retro, L, bells=3)), 'Three nozzles that point ahead. For looks: it doesn\'t brake the ship.'),
    'Lantern side retro': (of(one(retro, L, side=True)), 'Nozzles on a flank that point ahead. For looks: it doesn\'t brake the ship.'),
    'Lantern cowl': (of(one(cowl, L, 'front', keep=.3, curve=1.8)), 'A smooth lit slope toward the bow.'),
    'Lantern cowl end': (of(one(cowl, L, 'back', keep=.3, curve=1.8)), 'A smooth lit slope toward the stern.'),
    'Lantern end cap': (of(one(cap, L, 'front', deep=.45)), 'A lid with a lamp that closes the front.'),
    'Lantern feelers': (of(one(feelers, L)), 'Four long feelers and a dish for the bow. They sense nothing.'),
    'Lantern mid cap': (of(one(run, L, thick=.6), one(run, L, thick=.95)), 'A flat lit cap for the middle of a roof, low or high.'),
    'Lantern nose': (of(one(nose, L, (1, 1, 2), top=.6, bot=.2, dx=.75, tip='spike', n=8)), 'A long slim nose with a lit tip.'),
    'Lantern tail cap': (of(one(cap, L, 'back', deep=.55)), 'A lid that closes the stern.'),
    'Lantern side cap': (of(one(cap, L, 'right', deep=.35), one(cap, L, 'right', (1, 1, 2), deep=.5)), 'A lid that closes a flank, one cell long or two.'),
    'Lantern spine': (of(one(spine, L, 4, 1), one(spine, L, 3, 2)), 'A lit ridge for a ship\'s back.'),
    'Works bumper': (of(one(bumper, W, 'run')), 'A length of scuffed yellow bumper for a flank.'),
    'Works cap fore': (of(one(cowl, W, 'front', keep=.35)), 'A blunt slope for the front of a roof.'),
    'Works cap mid': (of(one(run, W, thick=.9)), 'A slatted cap for the middle of a roof.'),
    'Works cap aft': (of(one(cowl, W, 'back', keep=.35)), 'A blunt slope for the back of a roof.'),
    'Works cap': (of(one(run, W, thick=.55)), 'A low slatted cap for the middle of a roof.'),
    'Works nose': (of(one(nose, W, top=.4, bot=.1, dx=.3, tip='chin', n=4), one(nose, W, (2, 1, 1), top=.45, bot=.1, dx=.35, tip='chin', n=4)), 'A blunt working nose, one cell wide or two.'),
    'Works pipes fore': (of(one(pipes, W, 0)), 'Where the pipes come down at the front of a roof.'),
    'Works fins': (of(one(fins, W, count=5)), 'Cooling fins across the roof.'),
    'Works riser': (of(one(riser, W, 0), one(riser, W, 1)), 'A solid step between two decks. No one walks in it.'),
    'Works cross brace': (of(one(brace, W, 'cross')), 'A crossed cage a cell wide that joins on every side.'),
    'Works spine': (of(one(spine, W, 2, 3)), 'Three cells of pipes and ridge for a ship\'s back.'),
    'Scale mast': (of(one(mast, S)), 'Aerials and a dish on one foot.'),
    'Scale armour': (of(one(hull, S, (1, 1, 1)), one(hull, S, (1, 1, 2))), 'A block in lapped plates, one cell long or two.'),
    'Scale cowl': (of(one(cowl, S, 'front', keep=.2), one(cowl, S, 'back', keep=.2)), 'A slope in lapped plates, to the bow or the stern.'),
}
# The makes that hulls.py's own lines have beside their first.
MORE = {
    'Iron wing': [one(wing, I, (2, 1, 2), tip=.45, sweep=1, thick=12, mount=False), one(wing, I, (1, 1, 2), tip=.6, sweep=.5, thick=8, mount=False), one(wing, I, (2, 1, 3), tip=.35, sweep=1, thick=8), one(wing, I, (3, 1, 3), tip=.35, sweep=.9, thick=12, fin=14)],
    'Parlour nose': [one(nose, P, (2, 1, 1), top=.5, bot=.2, dx=.45), one(nose, P, (1, 1, 2), top=.65, bot=.3, dx=.8, tip='spike', n=8), one(nose, P, (2, 1, 2), top=.6, bot=.2, dx=.6, tip='glass', n=7), one(nose, P, (1, 2, 1), top=.45, bot=.3, dx=.6)],
    'Works pipes': [one(pipes, W, 1)],
}
