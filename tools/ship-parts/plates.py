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


def hull(maker, size):
    X, Y, Z = (32 * v for v in size)
    k = kit(maker, size, ALL)
    slab(k, maker, 0, 1, 0, X, Y - 1, Z)
    return k.done()


def mast(maker):
    k = kit(maker, (1, 1, 1), [DOWN])
    k.b(8, 0, 8, 24, 3, 24, 'plain'); k.b(10, 3, 10, 22, 6, 22, 'trim')
    k.b(15, 6, 15, 17, 28, 17, 'steel'); k.b(9, 20, 15.4, 23, 21.5, 16.6, 'steel'); k.b(11, 25, 15.4, 21, 26.5, 16.6, 'steel'); k.b(14, 28, 14, 18, 31, 18, 'glow')
    k.antenna(11, 5, 20, 12); k.dish(20, 5, 12, 4)
    return k.done()


# Each design: how to draw a mark of it (None: it is drawn in its true size, in iron_and_dome.py and parlour_lantern_works.py), and what to say about it. Marks of one line are the makes there are of it.
of = lambda *makes: (lambda i, n: makes[min(i, len(makes) - 1)]())
one = lambda f, *a, **o: (lambda: f(*a, **o))
I, D, P, L, W, S = 'Iron', 'Dome', 'Parlour', 'Lantern', 'Works', 'Scale'
PLATES = {
    'Iron belly': (None, 'Armour that hangs under the bow and rises forward.'),
    'Iron belly end': (None, 'Armour that hangs under the stern and rises aft.'),
    'Iron bow top': (of(one(cowl, I, 'front', (2, 1, 2), keep=.3)), 'The upper half of a broad armoured bow.'),
    'Iron bow foot': (of(one(cowl, I, 'front', (2, 1, 2), keep=.3, under=True)), 'The lower half of a broad armoured bow.'),
    'Iron brace': (None, 'A clawed bar across the ship that holds parts apart, on four sides.'),
    'Iron retro': (None, "Four square nozzles that point ahead. For looks: it doesn't brake the ship."),
    'Iron bumper': (None, 'The front end of a thick bumper along a flank.'),
    'Iron bumper run': (None, 'A straight length of bumper, two cells long.'),
    'Iron bumper end': (None, 'The back end of a bumper.'),
    'Iron slab': (None, 'A solid eight-sided block of hull with a clamp over either edge.'),
    'Iron fins': (None, 'A long black grille for a back.'),
    'Iron skid': (None, 'A blade under the hull that narrows to the bow. It looks like gear and carries nothing.'),
    'Iron spine': (None, 'A ridge for a ship\'s back. Seven makes that join end to end.'),
    'Iron tail': (None, 'A tall rudder, two cells high, with a small fin on either side.'),
    'Iron wing 1 end': (None, 'The back half of a long armoured wing.'),
    'Iron wing 4 end': (None, 'The back half of a short wing.'),
    'Iron wing 5 end': (None, 'The back half of a stepped wing.'),
    'Dome brace': (None, 'An open basket of tubes that holds parts a cell apart.'),
    'Dome retro': (None, "One great nozzle that points ahead. For looks: it doesn't brake the ship."),
    'Dome low cowl': (None, 'Three long swellings that run down from a roof to the bow.'),
    'Dome low side cowl': (None, 'A rounded flank plate that closes in at the bow.'),
    'Dome low side run': (None, 'A straight rounded flank plate.'),
    'Dome low side end': (None, 'A rounded flank plate that closes in at the stern.'),
    'Dome high side cowl': (None, 'A broad flank piece, two cells long, that narrows to the bow.'),
    'Dome high side run': (None, 'A straight broad flank piece.'),
    'Dome high side end': (None, 'A broad flank piece, two cells long, that narrows to the stern.'),
    'Dome high cowl': (None, 'A long slope from a roof down to the bow, two cells long.'),
    'Dome high run': (None, 'A straight crested roof piece, to go between two long slopes.'),
    'Dome high end': (None, 'A long slope from a roof down to the stern, two cells long.'),
    'Dome struts': (None, 'Two feet and seven arms that reach back to hold an engine.'),
    'Dome side fins': (None, 'Cooling fins for a flank. Flip them for the other side.'),
    'Dome fins': (None, 'Black cooling blades from side to side of a roof, curved down at the bow.'),
    'Dome jets': (None, "Three small nozzles on a flank. For looks: they don't turn the ship."),
    'Dome wing': (None, 'A spar on an open frame, with three forked blades swept back. It has a mount below.'),
    'Dome great nose': (of(one(nose, D, (3, 3, 2), top=.45, bot=.35, n=7, tip='glass')), 'A nose three cells wide and high, for the front of a great room.'),
    'Parlour retro': (None, "A deep mouth at either side of its face, to point ahead. For looks: it doesn't brake the ship."),
    'Parlour cap fore': (None, 'A bowed cap that rounds off the bow.'),
    'Parlour cap aft': (None, 'A bowed cap that rounds off the stern.'),
    'Parlour side cap': (None, 'A block that rounds off a flank.'),
    'Parlour tail cap': (None, 'Two cells long, to close a corner of the stern.'),
    'Parlour cowl': (None, 'A round shoulder from the roof down to a flank: low, high, or three cells long.'),
    'Parlour engine brace': (None, 'A brass-tied frame, or a crossed post, that holds an engine off the hull.'),
    'Parlour engine mount': (None, 'Two cells long: a block that narrows to a cradle of tubes for an engine.'),
    'Lantern service plate': (None, 'A flat plate to stand equipment on.'),
    'Lantern retro': (None, "A rounded bow with a long scoop in either cheek. For looks: it doesn't brake the ship."),
    'Lantern side retro': (None, "A round shell two cells high for a flank, with one deep mouth ahead. For looks: it doesn't brake the ship."),
    'Lantern cowl': (None, 'A rounded bow, its back curving down to a lit lip.'),
    'Lantern cowl end': (None, 'A rounded stern, its back curving down to a lit lip.'),
    'Lantern end cap': (None, 'A block with a rounded shoulder that closes the bow at one side.'),
    'Lantern feelers': (None, 'Two great open barrels at the bow, with a rack of vanes between. They sense nothing.'),
    'Lantern mid cap': (None, 'A roof piece with a rounded shoulder, plain or panelled.'),
    'Lantern nose': (of(one(nose, L, (1, 1, 2), top=.6, bot=.2, dx=.75, tip='spike', n=8)), 'A long slim nose with a lit tip.'),
    'Lantern tail cap': (None, 'A round shell, two cells high, that closes the stern at one side.'),
    'Lantern side cap': (None, 'A shallow bow of plate for a flank, plain or with a lamp.'),
    'Lantern spine': (None, 'Two walls with square windows and crossed bars between, open or decked over.'),
    'Works bumper': (None, 'Two tall yellow pads for the bow, each on eight rams.'),
    'Works cap fore': (None, 'A low cap that rounds off the front of a roof.'),
    'Works cap mid': (None, 'A shallow tray for the middle of a roof.'),
    'Works cap aft': (None, 'A low cap that rounds off the back of a roof.'),
    'Works cap': (None, 'A shallow tray with a long yellow locker on it.'),
    'Works nose': (None, 'A drum lying across the bow, cut square or rounded at its ends.'),
    'Works pipes fore': (None, 'Where the pipes come down at the front of a rack.'),
    'Works fins': (None, 'A gabled stack of five fins, two cells high.'),
    'Works riser': (None, 'A banded crate between two decks, long or small. No one walks in it.'),
    'Works cross brace': (None, 'A girdled tube a cell wide that joins on every side.'),
    'Works spine': (None, "A caged drum in three collars, for a ship's back."),
    'Scale mast': (of(one(mast, S)), 'Aerials and a dish on one foot.'),
    'Scale armour': (of(one(hull, S, (1, 1, 1)), one(hull, S, (1, 1, 2))), 'A block in lapped plates, one cell long or two.'),
    'Scale cowl': (of(one(cowl, S, 'front', keep=.2), one(cowl, S, 'back', keep=.2)), 'A slope in lapped plates, to the bow or the stern.'),
}
