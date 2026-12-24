"""Turns a finished drawing into Minecraft: every part is rebuilt from whole cubes on one grid, so a slope is a flight of stairs, a
curve is a stack of them, and nothing is thinner than a few pixels. A cell is 64 pixels wide and long and 32 high, sixteen to a
block. What stands still is built from cubes of FAT pixels, what moves and what is carried from smaller ones."""
import numpy as np

PX = (4, 2, 4)  # pixels in a sixteenth of a cell, across, up and along
FAT, FINE = 4, 2
# Small things show: a cube is lit, glazed or trimmed when less than half of it is.
SAY = {'glow': 3.0, 'core': 3.0, 'glass': 3.2, 'trim': 1.5, 'engine': 1.15, 'hull': 1.0}
FULL = 0.45  # how much of a cube there must be something in for it to be there


def _hows(b): return repr(b[7:])


def _way(b):
    """How a box moves, but not how it shines: what goes the same way is one piece."""
    return repr([h for h in b[7:] if isinstance(h, str) or h['do'] not in ('glow', 'flicker')])


def _moves(b): return _way(b) != '[]'


class Grid:
    """The room a part takes up and a margin round it, in cubes of g pixels."""

    def __init__(self, boxes, size, g):
        self.g = g
        lo = [min([0] + [b[k] for b in boxes]) * PX[k] for k in range(3)]
        hi = [max([16 * size[k]] + [b[k + 3] for b in boxes]) * PX[k] for k in range(3)]
        self.lo = [int(np.floor(v / g) - 1) * g for v in lo]
        self.n = [int(np.ceil(h / g) + 1) - l // g for l, h in zip(self.lo, hi)]
        self.even = 2 * self.lo[0] + self.n[0] * g == 16 * size[0] * PX[0]  # its middle is the part's

    def cubes(self, boxes):
        """Which cube is of what: 0 for none, else one more than the place of its material and how it acts in kinds."""
        g, kinds = self.g, []
        parts = np.zeros([v * g for v in self.n], np.int16)
        for b in boxes:
            k = (b[6], _hows(b))
            if k not in kinds: kinds.append(k)
            at = [(int(np.floor(b[i] * PX[i] + 0.5)) - self.lo[i], int(np.floor(b[i + 3] * PX[i] + 0.5)) - self.lo[i]) for i in range(3)]
            parts[tuple(slice(a, max(z, a)) for a, z in at)] = kinds.index(k) + 1
        shape = [v for n in self.n for v in (n, g)]
        whole = parts.reshape(shape)
        share = np.stack([(whole == i + 1).sum(axis=(1, 3, 5)) for i in range(len(kinds))]).astype(float) / g ** 3
        there = share.sum(axis=0) >= FULL
        said = np.array([SAY.get(k[0], 1) for k in kinds]).reshape(-1, 1, 1, 1)
        out = np.where(there, np.argmax(share * said, axis=0) + 1, 0)
        panes = next((i + 1 for i, k in enumerate(kinds) if k[0] == 'glass'), -1)
        # What is too thin to fill half a cube, and stands clear of the rest, is one cube thick.
        for b in boxes:
            if b[6] == 'flame': continue
            at, thin = [], False
            for i in range(3):
                a, z = [(b[i + d] * PX[i] - self.lo[i]) / g for d in (0, 3)]
                p, q = int(np.floor(a + 0.5)), int(np.floor(z + 0.5))
                thin |= z - a < 0.5
                if q <= p: p = int(np.floor((a + z) / 2)); q = p + 1; thin = True
                at.append(slice(max(p, 0), q))
            if not thin: continue
            spot, mine = out[tuple(at)], kinds.index((b[6], _hows(b))) + 1
            on = self._on(out, at)
            if on is None:
                if spot.size and (spot == 0).mean() > 0.6: spot[spot == 0] = mine
            elif b[6] != 'hull' and self._shows(b): on[(on > 0) & ((on != panes) | (b[6] == 'glow'))] = mine  # a lamp, a window or a stripe: the hull's own cubes take its colour
        return self._tidy(out, kinds), kinds

    def _tidy(self, out, kinds):
        """The same without the stray bumps and pits a grid leaves, and alike on both sides where the drawing is but for a little."""
        plain = [0] + [i + 1 for i, k in enumerate(kinds) if k[0] in ('hull', 'trim', 'engine') and k[1] == '[]']
        soft = lambda: np.isin(out, plain)
        if len(plain) > 1:
            for _ in range(2):
                near = _beside(out > 0)
                # A bump sits alone on something thick: the end of a rod doesn't.
                lone = (out > 0) & soft() & (near.sum(axis=0) <= 1) & (_beside(near.sum(axis=0) * (out > 0) >= 4).any(axis=0))
                out[lone] = 0
                near = _beside(out)
                pit = (out == 0) & ((near > 0).sum(axis=0) >= 4)
                for x, y, z in np.argwhere(pit):
                    of = [v for v in near[:, x, y, z] if v in plain[1:]]
                    if of: out[x, y, z] = max(set(of), key=of.count)
        other = out[::-1]
        if self.even and (out > 0).any() and ((out > 0) != (other > 0)).sum() <= 0.05 * (out > 0).sum() and (out != other).sum() <= 0.1 * (out > 0).sum():
            half = out.shape[0] // 2
            out[-half:] = out[:half][::-1]
        return out

    def _shows(self, b):
        """Whether a plate is large enough to colour the cubes it lies on: a lamp or a window always is, a stripe if half a cube wide."""
        size = sorted((b[i + 3] - b[i]) * PX[i] / self.g for i in range(3))
        return size[1] >= (0.3 if b[6] in ('glow', 'glass', 'core') else 0.45) and size[2] >= 0.9

    @staticmethod
    def _on(out, at):
        """The solid cubes that a thin plate lies on or in, or None if it stands clear."""
        if out[tuple(at)].size and (out[tuple(at)] > 0).mean() > 0.6: return out[tuple(at)]
        k = int(np.argmin([s.stop - s.start for s in at]))
        for by in (-1, 1):
            near = list(at)
            near[k] = slice(max(0, at[k].start + by), max(0, at[k].stop + by))
            spot = out[tuple(near)]
            if spot.size and (spot > 0).mean() > 0.6: return spot
        return None

    def boxes(self, cubes, kinds, hows):
        """The fewest long boxes that fill the same cubes, back in sixteenths."""
        out, left = [], cubes.copy()
        while True:
            at = np.argwhere(left > 0)
            if not len(at): return out
            x, y, z = at[np.lexsort((at[:, 0], at[:, 2], at[:, 1]))[0]]
            k, best = left[x, y, z], None
            for order in ((0, 2, 1), (2, 0, 1), (1, 0, 2), (1, 2, 0)):
                end = [x + 1, y + 1, z + 1]
                for a in order:
                    while end[a] < left.shape[a]:
                        s = [slice(x, end[0]), slice(y, end[1]), slice(z, end[2])]
                        s[a] = slice(end[a], end[a] + 1)
                        if (left[tuple(s)] != k).any(): break
                        end[a] += 1
                many = (end[0] - x) * (end[1] - y) * (end[2] - z)
                if best is None or many > best[0]: best = (many, end)
            e = best[1]
            left[x:e[0], y:e[1], z:e[2]] = 0
            lo, hi = [[_neat((v * self.g + self.lo[i]) / PX[i]) for i, v in enumerate(c)] for c in ((x, y, z), e)]
            mat, how = kinds[k - 1]
            out.append([*lo, *hi, mat, *hows[(mat, how)]])


def _beside(what):
    """The six neighbours of every cube, one after another."""
    wide = np.pad(what, 1)
    at = slice(1, -1)
    return np.stack([wide[2:, at, at], wide[:-2, at, at], wide[at, 2:, at], wide[at, :-2, at], wide[at, at, 2:], wide[at, at, :-2]])


def _neat(v): return int(v) if v == int(v) else round(float(v), 2)


def build(boxes, size, fine, but=()):
    """These boxes as cubes, clear of the boxes in but. What moves is built piece by piece, so that it still swings as it did."""
    still, groups, out = [], {}, []
    for b in boxes:
        if b[6] == 'flame': out.append(b)
        elif _moves(b): groups.setdefault(_way(b), []).append(b)
        else: still.append(b)
    hull = list(but) + [b for b in still if b[6] != 'flame']
    for i, (some, g) in enumerate([(still, FINE if fine else FAT)] + [(v, FINE) for v in groups.values()]):
        if not some: continue
        # A leg slides out of its pod, so all of it is there; a barrel only jumps back, and what of it is in the gun's body is left out.
        clear = list(but) if some is still else hull if 'gun' in some[0] else []
        grid = Grid(some + clear, size, g)
        # A leaning strut is many short pieces that each fold their own way: they reach a little into each other, or it falls apart.
        joined = [[b[0], b[1] - 0.6, b[2], b[3], b[4] + 0.6, *b[5:]] for b in some] if 'gear' in some[0] else some
        cubes, kinds = grid.cubes(joined)
        if clear: cubes[grid.cubes(clear)[0] > 0] = 0
        # Pieces that slide past each other lie a hair apart, or where they meet they would flicker.
        made = [[_neat(v + (-0.01 if k % 3 == 1 else 0.01) * i) for k, v in enumerate(b[:6])] + b[6:] for b in grid.boxes(cubes, kinds, {(b[6], _hows(b)): b[7:] for b in some})]
        # Nothing stands further out of the part's cells than this piece was drawn.
        ends = [(min([0] + [b[k] for b in some]), max([16 * size[k]] + [b[k + 3] for b in some])) for k in range(3)]
        for b in made:
            for k, (lo, hi) in enumerate(ends): b[k], b[k + 3] = _neat(max(b[k], lo)), _neat(min(b[k + 3], hi))
        out += [b for b in made if all(b[k + 3] - b[k] > 0.02 for k in range(3))]
    return out


def rebuild(d, fine=False):
    """A module's file with every box in it built of cubes: its own, those that go when something is beside it, and what comes then."""
    size, joints = d.get('size', [1, 1, 1]), d.get('joints', [])
    goes = [frozenset(j for j, o in enumerate(joints) if i in o.get('hide', ())) for i in range(len(d['boxes']))]
    always = [b for b, g in zip(d['boxes'], goes) if not g]
    solid = [b for b in always if b[6] != 'flame' and not _moves(b)]
    new, at = build(always, size, fine), {}
    for g in dict.fromkeys(g for g in goes if g):
        some = build([b for b, h in zip(d['boxes'], goes) if h == g], size, fine, solid)
        for j in g: at.setdefault(j, []).extend(range(len(new), len(new) + len(some)))
        new += some
    for j, o in enumerate(joints):
        if 'hide' in o:
            o['hide'] = at.get(j, [])
            if not o['hide']: del o['hide']
        if 'boxes' in o: o['boxes'] = build(o['boxes'], size, fine, [b for b, g in zip(d['boxes'], goes) if j not in g and b in solid])
    d['boxes'] = new
    if joints:
        d['joints'] = [o for o in joints if o.get('hide') or o.get('boxes')]
        if not d['joints']: del d['joints']
    return d
