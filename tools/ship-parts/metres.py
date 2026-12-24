"""Big parts drawn by hand in metres, so that they come out in true proportion: a cell is 8 m wide and long and 3.5 m high. x is
0 in the middle of the part, y is 0 at its foot, and z is 0 at its back and grows towards the bow."""
import math
from kit import Shape, ALL

WIDE, HIGH = 8.0, 3.5
THROTTLE = {'do': 'glow', 'on': 'throttle', 'from': 0.55, 'to': 1}


class Draw:
    def __init__(self, skin, size=(1, 1, 1), join=ALL, open_=None, other=False, heart=None, over=False):
        self.s, self.tail, self.jets = Shape(join, open_, skin, size, heart), [], []
        self.over = {} if over else None  # what bulges out of its cells anywhere but behind, by the side
        self.other = other  # drawn for the other flank: what is said of its right is done on its left

    def _at(self, x0, y0, z0, x1, y1, z1):
        mid = 8 * self.s.size[0]
        if self.other: x0, x1 = -x1, -x0
        return [round(v, 2) for v in (x0 * 2 + mid, y0 * 16 / HIGH, z0 * 2, x1 * 2 + mid, y1 * 16 / HIGH, z1 * 2)]

    def b(self, x0, y0, z0, x1, y1, z1, mat, *how):
        """A box. What is behind the part's cells is drawn only while nothing is there."""
        for a, b in ((min(z0, 0), min(z1, 0)), (max(z0, 0), max(z1, 0))):
            if b - a <= 1e-6: continue
            box = self._at(x0, y0, a, x1, y1, b)
            if self.over is not None: box = self._inside(box, [mat, *how])
            if box: (self.tail if b <= 0 else self.s.boxes).append(box + [mat, *how])
        return self

    def _inside(self, c, what):
        """What of a box is in the part's cells. The rest of it is drawn only while nothing is on that side."""
        for side, axis, end in (('front', 2, 16 * self.s.size[2]), ('up', 1, 16 * self.s.size[1]), ('down', 1, 0), ('right', 0, 16 * self.s.size[0]), ('left', 0, 0)):
            low = end == 0
            if not (c[axis] < -0.6 if low else c[axis + 3] > end + 0.6): continue
            far = list(c)
            if low: far[axis + 3] = min(c[axis + 3], 0); c[axis] = 0
            else: far[axis] = max(c[axis], end); c[axis + 3] = end
            self.over.setdefault(side, []).append(far + what)
            if c[axis + 3] - c[axis] <= 0.01: return None
        return c

    def done(self):
        for side, boxes in (self.over or {}).items(): self.s.when([side], 'open', boxes)
        return self.s

    def m(self, x0, y0, z0, x1, y1, z1, mat, *how):
        """The box and its mirror image."""
        return self.b(x0, y0, z0, x1, y1, z1, mat, *how).b(-x1, y0, z0, -x0, y1, z1, mat, *how)

    def body(self, rings, mat, n=5, p=2.0, sides=(1,)):
        """A smooth body: rings are (z, x, y, half width, half height) from back to front, each a slab as wide as the mean of its two
        ends; p is how square it is (2 is round). mat may go by the slab's number; sides mirrors it."""
        rows, slabs = {}, list(zip(rings, rings[1:]))
        for i, (a, b) in enumerate(slabs):
            x, y, w, h = [(a[k] + b[k]) / 2 for k in range(1, 5)]
            for j in range(n):
                t0, t1 = -1 + 2 * j / n, -1 + 2 * (j + 1) / n
                half = w * (1 - abs((t0 + t1) / 2) ** p) ** (1 / p)
                rows.setdefault(j, []).append([round(x - half, 2), round(y + t0 * h, 2), a[0], round(x + half, 2), round(y + t1 * h, 2), b[0], mat(i) if callable(mat) else mat])
        for row in rows.values():
            out = []
            for r in row:
                if out and out[-1][5] == r[2] and out[-1][6] == r[6] and all(abs(out[-1][k] - r[k]) < 0.06 for k in (0, 1, 3, 4)): out[-1][5] = r[5]
                else: out.append(list(r))
            for r in out:
                for s in sides: self.b(*(r if s > 0 else [-r[3], r[1], r[2], -r[0], r[4], r[5], r[6]]))
        return self

    def loft(self, stations, rows, mat, step=0.45):
        """A body that changes along its length: stations are (z, left, right, foot, top) from back to front, and rows its
        cross-section, (from, to, in on the left, in on the right), from 0 at its foot to 1 at its top."""
        for a, b in zip(stations, stations[1:]):
            if b[0] - a[0] < 0.05: continue  # a step, not a slope
            n = max(1, math.ceil(max(abs(a[k] - b[k]) for k in range(1, 5)) / step))
            for i in range(n):
                t = (i + 0.5) / n
                x0, x1, y0, y1 = [a[k] + (b[k] - a[k]) * t for k in range(1, 5)]
                z0, z1 = a[0] + (b[0] - a[0]) * i / n, a[0] + (b[0] - a[0]) * (i + 1) / n
                for f0, f1, l, r in rows:
                    if x1 - r - x0 - l > 0.1: self.b(round(x0 + l, 2), round(y0 + (y1 - y0) * f0, 2), z0, round(x1 - r, 2), round(y0 + (y1 - y0) * f1, 2), z1, mat)
        return self

    def back_to_front(self):
        """The same part the other way round: its bow to the stern."""
        long_ = 16 * self.s.size[2]
        for b in self.s.boxes: b[2], b[5] = round(long_ - b[5], 2), round(long_ - b[2], 2)
        self.s.join = [{'back': 'front', 'front': 'back'}.get(j, j) for j in self.s.join]
        return self

    def ring(self, x, y, w, h, z0, z1, wall, mat, cut=None):
        """A hollow ring with its corners cut: w and h are its half width and half height."""
        c = min(w, h) * 0.42 if cut is None else cut
        self.b(x - w + c, y + h - wall, z0, x + w - c, y + h, z1, mat).b(x - w + c, y - h, z0, x + w - c, y - h + wall, z1, mat)
        self.b(x - w, y - h + c, z0, x - w + wall, y + h - c, z1, mat).b(x + w - wall, y - h + c, z0, x + w, y + h - c, z1, mat)
        if c > 0.2:
            for sx in (-1, 1):
                for sy in (-1, 1):
                    a, b = sorted((x + sx * (w - 0.3 * c), x + sx * (w - c - wall * 0.2))), sorted((y + sy * (h - 0.3 * c), y + sy * (h - c - wall * 0.2)))
                    self.b(a[0], b[0], z0, a[1], b[1], z1, mat)
        return self

    def bell(self, x, y, w, h=None, z=0.0, deep=0.9, rim='engine', cut=None):
        """A nozzle from z back: a lit throat, two widening rings and a lip, and its flame. Lies wholly behind the part when z is 0."""
        h = h or w
        wall = min(0.28, 0.24 * min(w, h))
        self.jets.append((x, y, w, h, z - deep))
        self.b(x - w * 0.72, y - h * 0.72, z - 0.06, x + w * 0.72, y + h * 0.72, z + 0.1, 'glow', THROTTLE)
        self.ring(x, y, w * 0.86, h * 0.86, z - deep * 0.5, z, wall, 'engine', cut)
        return self.ring(x, y, w, h, z - deep, z - deep * 0.5, wall, rim, cut)

    def tally(self, i, y, z, x=0.0):
        """The mark's number, in short strokes with a wider gap after five: marks of a series are otherwise alike, as they should be."""
        k = i + 1
        for j in range(k):
            dx = (j + j // 5 - (k + (k - 1) // 5 - 1) / 2) * 0.22
            self.b(x + dx - 0.06, y - 0.02, z, x + dx + 0.06, y + 0.05, z + 0.5, 'trim')
        return self

    def engine(self, join=None):
        """The finished engine: its flames, and a vane in every nozzle that turns with the helm."""
        s = self.s
        if join: s.join = list(join)
        s.open = 'back'
        for x, y, w, h, z in self.jets:
            r = min(1.5, (w + h) / 2)
            a = self._at(x - 0.08, y - h * 0.8, z + 0.1, x + 0.08, y + h * 0.8, z + 0.6)
            self.tail.append(a + ['engine', {'do': 'swing', 'on': 'turn', 'axis': 'y', 'at': [round((a[0] + a[3]) / 2, 2), round((a[1] + a[4]) / 2, 2), a[5]], 'to': 28}])
            for q, on, long_, lo, hi in ((0.62, 'throttle', 2.4 * r + 1, 0.35, 0.5), (0.34, 'throttle', 1.4 * r + 0.5, 0.66, 0.95), (0.5, 'boost', 4.6 * r + 2, 0.42, 0.6)):
                self.tail.append(self._at(x - w * q, y - h * q, z - long_, x + w * q, y + h * q, min(z + 0.5, 0)) + ['flame', {'do': 'stretch', 'on': on, 'axis': '-z', 'to': 1},
                                 {'do': 'glow', 'on': on, 'from': lo, 'to': hi}, {'do': 'flicker', 'on': on, 'to': 0.3}])
        return s.when(['back'], 'open', self.tail)
