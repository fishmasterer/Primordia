"""What the ship part shapes are drawn with: a Shape, a module's boxes and how it joins; Kit, which draws a big part in finer
units; and ways to make a one-cell shape fill more cells. Everything a file says is in sixteenths of a cell."""

ALL = ['back', 'front', 'left', 'right', 'up', 'down']
EDGE = 1.5  # how far a module's own boxes may stand out of its cells: more than that shows only where nothing is beside it


class Shape:
    """A module's boxes. One put on a side goes when something is joined there, so that nothing sticks into it."""

    def __init__(self, join=ALL, open_=None, skin=None, size=(1, 1, 1), heart=None):
        self.boxes, self.joints, self.on, self.join, self.open, self.skin, self.size, self.heart = [], [], {}, join, open_, skin, size, heart

    def add(self, x0, y0, z0, x1, y1, z1, mat, *how, side=None):
        if side: self.on.setdefault(side, []).append(len(self.boxes))
        self.boxes.append([round(v, 2) for v in (x0, y0, z0, x1, y1, z1)] + [mat, *how])
        return self

    def both(self, x0, y0, z0, x1, y1, z1, mat, *how, side=None):
        """The box and its mirror image; {@code side} is the right one's."""
        wide = 16 * self.size[0]
        self.add(x0, y0, z0, x1, y1, z1, mat, *how, side=side)
        return self.add(wide - x1, y0, z0, wide - x0, y1, z1, mat, *how, side={'right': 'left'}.get(side, side))

    def when(self, side, with_, boxes=(), hide=()):
        j = {'side': side, 'with': with_}
        if hide: j['hide'] = list(hide)
        if boxes: j['boxes'] = [list(b) for b in boxes]
        self.joints.append(j)
        return self

    def json(self):
        joints = self.joints + [{'side': [s], 'with': 'joined', 'hide': at} for s, at in self.on.items()]
        d = {}
        if tuple(self.size) != (1, 1, 1): d['size'] = list(self.size)
        if self.heart: d['heart'] = list(self.heart)
        d['join'] = self.join
        if self.open: d['open'] = self.open
        if self.skin: d['skin'] = dict(zip(('hull', 'trim', 'engine', 'glow'), self.skin))
        d['boxes'] = [b + fold(b) if b[7:] == ['gear'] else b for b in self.boxes]
        if joints: d['joints'] = joints
        return d


# How a leg folds up, in steps, and a ramp swings on its foot: as the plain gear's and the plain door's.
def fold(b):
    middle = int((b[2] + b[5]) / 2 // 16) * 16 + 8  # of the cell this leg is in
    return [{'do': 'swing', 'on': 'gear', 'axis': 'x', 'at': [8, 15, middle], 'to': 90, 'span': [0.15, 0.75], 'ease': True},
            {'do': 'slide', 'on': 'gear', 'axis': 'y', 'to': 4, 'span': [0.6, 0.85], 'ease': True}]


# ---- one-cell shapes over more cells ---------------------------------------------------------------------------------

def _mapped(b, mx, mz):
    out = [round(v, 2) for v in (mx(b[0]), b[1], mz(b[2]), mx(b[3]), b[4], mz(b[5]))] + [b[6]]
    for h in b[7:]:
        if isinstance(h, dict) and 'at' in h: h = {**h, 'at': [round(mx(h['at'][0]), 2), h['at'][1], round(mz(h['at'][2]), 2)]}
        out.append(h)
    return out


def _between(cells):
    """Ends stay as they are, and only what lies between them is drawn out."""
    more = 16 * (cells - 1)
    return lambda v: v if v <= 5 else v + more if v >= 11 else v + more * (v - 5) / 6


def grow(s, size, repeat=False):
    """A one-cell shape over more cells: drawn out in the middle, or, for one made of the same thing again and again, that many times along."""
    wide, high, long_ = size
    s.size = size
    if (wide, long_) == (1, 1): return s
    mx, same = _between(wide), lambda v: v
    n, mz = len(s.boxes), _between(long_)
    s.joints = [{**j, **({'boxes': [_mapped(b, mx, mz) for b in j['boxes']]} if 'boxes' in j else {})} for j in s.joints]
    if not repeat:
        s.boxes = [_mapped(b, mx, mz) for b in s.boxes]
        return s
    s.boxes = [_mapped(b, mx, lambda v, k=k: v + 16 * k) for k in range(long_) for b in s.boxes]
    s.on = {side: [i + n * k for k in ([0] if side == 'back' else [long_ - 1] if side == 'front' else range(long_)) for i in at] for side, at in s.on.items()}
    for j in s.joints:
        if 'hide' in j: j['hide'] = [i + n * k for k in range(long_) for i in j['hide']]
    return s


# ---- big parts drawn as they are -------------------------------------------------------------------------------------
# Thirty-two units a cell, z to the bow, as in the mock-up the shapes were agreed on.

MATS = {'plain': 'hull', 'crate': 'hull', 'eng': 'engine', 'dark': 'engine', 'steel': 'engine', 'bronze': 'trim', 'white': 'glow', 'red': 'glow', 'green': 'glow', 'warp': 'glow', 'hot': 'glow'}
SKINS = {  # the makers of the rooms and hull shapes
    'Dome': ('EAEAE4', '368CA0', '464A54', '78DCFF'), 'Iron': ('70747E', 'AA2C28', '2E303A', 'FFC46A'), 'Parlour': ('E2D6BE', 'C4963C', '46403A', 'FFE28A'),
    'Lantern': ('CED4E2', '585CB0', '3E4058', 'B4C8FF'), 'Works': ('969AA0', 'E2A028', '32343C', 'FFE27A'), 'Scale': ('5C7468', 'B48A44', '2A3230', '9AF0C8'),
}


class Kit:
    def __init__(self, maker, size, join, open_=None, heart=None):
        self.s = Shape(join, open_, SKINS[maker], size, heart)
        self.over = {}  # what stands far out of a side, by the side

    def b(self, x0, y0, z0, x1, y1, z1, mat, *how):
        """A box. What stands far out over the top or the bow shows only while nothing is there."""
        c, mat = [v / 2 for v in (x0, y0, z0, x1, y1, z1)], MATS.get(mat, mat)
        for side, axis in (('up', 1), ('front', 2)):
            end = 16 * self.s.size[axis] + EDGE
            if c[axis + 3] <= end: continue
            far = list(c)
            if c[axis] < end: far[axis], c[axis + 3] = end, end
            else: c = None
            self.over.setdefault(side, []).append([round(v, 2) for v in far] + [mat, *how])
            if c is None: return
        out = c[4] > 16 * self.s.size[1] + 0.05 and 'up' in self.s.join and 'up' or c[1] < -0.05 and 'down' in self.s.join and 'down' or None
        self.s.add(*c, mat, *how, side=out)

    def rnd(self, x0, y0, z0, x1, y1, z1, mat, r=4, *how):
        """A box with its long edges cut off, or a flat one with its corners cut off."""
        if y1 - y0 <= 2 * r + 1 and z1 - z0 > 2 * r:
            self.b(x0 + r, y0, z0, x1 - r, y1, z1, mat, *how)
            self.b(x0, y0, z0 + r, x0 + r, y1, z1 - r, mat, *how)
            self.b(x1 - r, y0, z0 + r, x1, y1, z1 - r, mat, *how)
            return
        self.b(x0 + r, y0, z0, x1 - r, y1, z1, mat, *how)
        self.b(x0, y0 + r, z0, x0 + r, y1 - r, z1, mat, *how)
        self.b(x1 - r, y0 + r, z0, x1, y1 - r, z1, mat, *how)

    def taper(self, x0, y0, z0, x1, y1, z1, mat, n=4, dx=.7, top=.6, bot=0.0):
        dz = (z1 - z0) / n
        for i in range(n):
            t = i / n
            self.b(x0 + (x1 - x0) * t * dx / 2, y0 + (y1 - y0) * t * bot, z0 + i * dz, x1 - (x1 - x0) * t * dx / 2, y1 - (y1 - y0) * t * top, z0 + (i + 1) * dz, mat)

    def canopy(self, x0, y0, z0, x1, y1, z1, nx=2, nz=1, ny=1, fr='dark', t=1.0):
        """Glass with a frame on every edge and bars across the front, the top and both sides."""
        e = .4
        self.b(x0, y0, z0, x1, y1, z1, 'glass')
        for x in (x0 - e, x1 - t + e):  # corner posts and side rails
            self.b(x, y0, z1 - t + e, x + t, y1 + e, z1 + e, fr); self.b(x, y1 - t + e, z0, x + t, y1 + e, z1 - t + e, fr); self.b(x, y0 - e, z0, x + t, y0 + t - e, z1 - t + e, fr)
        for y in (y0 - e, y1 - t + e): self.b(x0 - e + t, y, z1 - t + e, x1 + e - t, y + t, z1 + e, fr)  # sill and brow
        for i in range(1, nx):
            x = x0 + (x1 - x0) * i / nx - t / 2
            self.b(x, y0 + t - e, z1 - t + e, x + t, y1 - t + e, z1 + e, fr); self.b(x, y1 - t + e, z0, x + t, y1 + e, z1 - t + e, fr)
        for i in range(1, nz):
            z = z0 + (z1 - z0) * i / nz - t / 2
            self.b(x0 - e, y1 - t + 2 * e, z, x1 + e, y1 + 1.5 * e, z + t, fr); self.b(x0 - 1.2 * e, y0, z, x0 - e + t, y1, z + t, fr); self.b(x1 - t + e, y0, z, x1 + 1.2 * e, y1, z + t, fr)
        for i in range(1, ny):
            y = y0 + (y1 - y0) * i / ny - t / 2
            self.b(x0 - e, y, z1 - t + 2 * e, x1 + e, y + t, z1 + 1.5 * e, fr)

    def antenna(self, x, y, z, h):
        self.b(x - 1.5, y, z - 1.5, x + 1.5, y + 2, z + 1.5, 'dark'); self.b(x - .5, y + 2, z - .5, x + .5, y + h, z + .5, 'steel'); self.b(x - 1, y + h, z - 1, x + 1, y + h + 1.5, z + 1, 'glow')

    def dome(self, x, y, z, r):
        self.b(x - r, y, z - r, x + r, y + 1.5, z + r, 'dark'); self.b(x - r * .8, y + 1.5, z - r * .8, x + r * .8, y + r * .7, z + r * .8, 'hull'); self.b(x - r * .45, y + r * .7, z - r * .45, x + r * .45, y + r * 1.1, z + r * .45, 'hull')

    def dish(self, x, y, z, r):
        self.b(x - 1, y, z - 1, x + 1, y + 4, z + 1, 'dark'); self.b(x - r, y + 4, z - 1.5, x + r, y + 4 + r * .9, z - .5, 'hull'); self.b(x - r * .6, y + 4 + r * .9, z - 1.5, x + r * .6, y + 4 + r * 1.3, z - .5, 'hull')
        self.b(x - .5, y + 4 + r * .4, z - .5, x + .5, y + 5 + r * .4, z + 3, 'bronze')

    def lamps(self, x0, x1, y, z):
        """Running lights, one a side."""
        self.b(x0 - 1, y, z, x0, y + 2, z + 2, 'glow'); self.b(x1, y, z, x1 + 1, y + 2, z + 2, 'glow')

    def headlights(self, xs, y, z):
        for x in xs: self.b(x - 1.5, y - 1.5, z - 1, x + 1.5, y + 1.5, z, 'dark'); self.b(x - 1, y - 1, z, x + 1, y + 1, z + .6, 'glow')

    def portholes(self, x, y, z0, z1, step=10):
        z = z0
        while z + 4 <= z1:
            self.b(x - .3, y, z, x + .3, y + 4, z + 4, 'glow')
            z += step

    def done(self):
        for side, boxes in self.over.items(): self.s.when([side], 'open', boxes)
        return self.s
