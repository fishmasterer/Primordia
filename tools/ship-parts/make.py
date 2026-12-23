#!/usr/bin/env python3
"""Writes the ship modules that come in lines of marks: data/primordia/ship_modules/<id>.json for each row of parts.csv
in phase 1 whose group has shapes below, and the list of them (resources/primordia/ship_lines.txt).

    python3 tools/ship-parts/make.py            write the files
    python3 tools/ship-parts/make.py sheet.png  also draw every mark, to look at (needs Pillow)

parts.csv has each part's numbers. This file has how each line looks, what it says and what it costs. Coordinates are
sixteenths of a cell: x to the right, y up, z to the nose. A row's phase says when it is built: move it to 1 to add that mark.
"""
import csv, json, os, re, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources')
OUT, LIST = os.path.join(ROOT, 'data/primordia/ship_modules'), os.path.join(ROOT, 'primordia/ship_lines.txt')
ALL = ['back', 'front', 'left', 'right', 'up', 'down']


class Shape:
    """A module's boxes. One put on a side goes when something is joined there, so that nothing sticks into it."""

    def __init__(self, join=ALL, open_=None, skin=None):
        self.boxes, self.joints, self.on, self.join, self.open, self.skin = [], [], {}, join, open_, skin

    def add(self, x0, y0, z0, x1, y1, z1, mat, *how, side=None):
        if side: self.on.setdefault(side, []).append(len(self.boxes))
        self.boxes.append([round(v, 2) for v in (x0, y0, z0, x1, y1, z1)] + [mat, *how])
        return self

    def both(self, x0, y0, z0, x1, y1, z1, mat, *how, side=None):
        """The box and its mirror image; {@code side} is the right one's."""
        self.add(x0, y0, z0, x1, y1, z1, mat, *how, side=side)
        return self.add(16 - x1, y0, z0, 16 - x0, y1, z1, mat, *how, side={'right': 'left'}.get(side, side))

    def when(self, side, with_, boxes=(), hide=()):
        j = {'side': side, 'with': with_}
        if hide: j['hide'] = list(hide)
        if boxes: j['boxes'] = [list(b) for b in boxes]
        self.joints.append(j)
        return self

    def json(self):
        joints = self.joints + [{'side': [s], 'with': 'joined', 'hide': at} for s, at in self.on.items()]
        d = {'join': self.join}
        if self.open: d['open'] = self.open
        if self.skin: d['skin'] = dict(zip(('hull', 'trim', 'engine', 'glow'), self.skin))
        d['boxes'] = self.boxes
        if joints: d['joints'] = joints
        return d


def level(axis):
    """A glow that shows how full the ship's energy is."""
    return {'do': 'stretch', 'on': 'energy', 'axis': axis, 'from': 0.04, 'to': 1}


# ---- energy cells ------------------------------------------------------------------------------------------------

def gourd(i, n):
    s, r = Shape(skin=('E8DCC0', 'C98A4B', '7A5636', 'FFC46A')), 3.4 + 0.75 * i
    s.add(8 - r, 1.5, 2, 8 + r, 1.5 + 1.7 * r, 8.5, 'engine').add(8 - 0.7 * r, 2, 8.5, 8 + 0.7 * r, 1.5 + 1.25 * r, 14, 'engine')
    s.add(8 - r - 0.4, 1.2, 4.5, 8 + r + 0.4, 1.9 + 1.7 * r, 6, 'trim').add(7, 2.5, 14, 9, 4.5, 15.5, 'trim', side='front')
    s.add(6.8, 1.5 + 1.7 * r, 2.5, 9.2, 2 + 1.7 * r, 8, 'glow', level('z'), side='up')
    return s.add(4, 0, 4, 12, 1.5, 12, 'trim')


def cistern(i, n):
    s, top = Shape(skin=('DDE2E4', '5C8A9A', '4E5A62', '7CE0FF')), 10 + i
    s.add(1.5, 1.5, 1.5, 14.5, top, 14.5, 'engine')
    for k in range(2 + i // 2): s.add(1, 3 + k * (top - 4) / (2 + i // 2), 1, 15, 4 + k * (top - 4) / (2 + i // 2), 15, 'trim')
    s.both(12.5, 0, 1, 15, 1.5, 15, 'trim')
    s.both(14.5, 3.5, 7, 15.4, top - 1.5, 9, 'glow', level('y'), side='right')
    return s.add(5.5, top, 5.5, 10.5, top + 0.9, 10.5, 'hull', side='up')


def flask(i, n):
    s = Shape(skin=('F2F2EE', 'B9A6E0', '5B5478', 'CFA8FF'))
    for k in range(i + 1):
        w = 13.0 / (i + 1); x = 1.5 + k * w
        s.add(x + 0.3, 1.5, 3, x + w - 0.3, 6.5 + i, 13, 'glass').add(x + w / 2 - 0.9, 2, 4, x + w / 2 + 0.9, 5.8 + i, 12, 'glow', level('y'))
        s.add(x + 0.2, 6.5 + i, 5.5, x + w - 0.2, 7.6 + i, 10.5, 'trim')
    return s.add(1, 0, 2, 15, 1.5, 14, 'engine')


def waterskin(i, n):
    s, top = Shape(skin=('D8B58A', '8C5A3C', '6B4A3A', '8AF0C8')), 6 + 1.6 * i
    s.add(2, 1, 2, 14, top, 14, 'engine').add(3.5, top, 3.5, 12.5, top + 1, 12.5, 'engine')
    s.both(14, 2, 3.5, 15, top - 1.2, 12.5, 'engine', side='right')
    for z in (4, 10.5): s.add(1.6, 0.8, z, 14.4, top + 1.3, z + 1.5, 'trim')
    s.add(6.5, 2.2, 14, 9.5, top - 1, 14.8, 'glow', level('y'), side='front')
    return s.add(4, 0, 4, 12, 1, 12, 'trim')


def great_gourd(i, n):
    s, r = Shape(skin=('E4C9A0', 'A8482E', '5E3A2C', 'FF9A5A')), 4.6 + 0.8 * i
    s.add(8 - r, 1.5, 1.5, 8 + r, 2 + 1.75 * r, 14.5, 'engine').add(8 - r - 0.8, 3, 3.5, 8 + r + 0.8, 0.6 + 1.75 * r, 12.5, 'engine')
    s.add(8 - r + 1, 2 + 1.75 * r, 3.5, 8 + r - 1, 2.8 + 1.75 * r, 12.5, 'hull')
    for z in (3.8, 7.5, 11.2): s.add(6.5, 2.8 + 1.75 * r, z - 0.6, 9.5, 3.2 + 1.75 * r, z + 0.6, 'glow', level('x'), side='up')
    s.add(6, 3.5, 14.5, 10, 7.5, 15.3, 'trim', side='front').add(6, 3.5, 0.7, 10, 7.5, 1.5, 'trim', side='back')
    return s.add(2.5, 0, 3, 13.5, 1.5, 13, 'trim')


# ---- holds ---------------------------------------------------------------------------------------------------------

def shell(skin, top=14.0, wide=15.5, roof='trim'):
    """A room's walls, and what closes them against the rooms beside it."""
    s, x = Shape(skin=skin), 16 - wide
    s.add(x, 1, 0, wide, top, 16, 'hull').add(2, top, 1.5, 14, top + 1, 14.5, roof)
    ridge = lambda z0, z1: [[2, top, z0, 14, top + 0.75, z1, 'hull'], [6.5, top + 0.75, z0, 9.5, top + 1.1, z1, 'trim']]
    s.when(ALL, 'joined', ridge(1.5, 14.5), [1]).when(['front'], 'room', ridge(14.5, 16)).when(['back'], 'room', ridge(0, 1.5))
    s.when(['front'], 'open', [[1.5, 1.75, 16, 14.5, top - 1.25, 16.75, 'hull'], [3, 6, 16.75, 13, 8.5, 17.4, 'trim']])
    return s.when(['back'], 'open', [[3, 3, -0.5, 13, top - 3, 0, 'engine']])


def pannier(i, n):  # slung bags, one more for each mark
    s = shell(('D9C7A0', '7E8C5A', '6A5A44', 'FFE08A'))
    for k in range(i + 1):
        w = 13.0 / (i + 1); z = 1.5 + k * w
        s.both(15.5, 3, z + 0.3, 16.6, 10.5, z + w - 0.3, 'engine', side='right').both(15.5, 8.5, z + w / 2 - 0.6, 17, 11.5, z + w / 2 + 0.6, 'trim', side='right')
    return s


def barrow(i, n):  # an open frame round a crate
    s = shell(('CFCFC6', 'D08A3A', '55585E', 'FFD65A'), wide=15)
    for z in [1 + k * 12.6 / (i + 1) for k in range(i + 2)]: s.both(15, 1, z, 16, 14.2, z + 1.4, 'trim', side='right')
    return s.both(15, 1.5, 1, 15.8, 3, 15, 'engine', side='right')


def creel(i, n):  # wicker: ribs along its sides
    s = shell(('E0D2AE', '9A7A4A', '7A6242', 'BFF08A'))
    for k in range(2 + i): s.both(15.5, 2.5 + k * 9.5 / (2 + i), 1, 16.3, 3.6 + k * 9.5 / (2 + i), 15, 'engine' if k % 2 else 'trim', side='right')
    return s


def coffer(i, n):  # a strongbox with lit seams
    s, k = shell(('C9D2DA', '3E6A8C', '39424E', '8AD8FF')), min(i, 6)
    s.both(15.5, 2, 2, 16.4, 13, 14, 'trim', side='right').both(16.4, 6.8, 3, 16.7, 7.8, 5 + 1.2 * k, 'glow', side='right')
    return s.both(16.4, 3, 6 - 0.3 * k, 17, 5 + 0.25 * k, 10 + 0.3 * k, 'engine', side='right').both(16.4, 9.5, 11.5, 17, 12, 13, 'engine', side='right')


def granary(i, n):  # fat round bins
    s = shell(('E6DAC2', 'B5532E', '66564A', 'FFC46A'), top=14.4)
    for k in range(2 + i // 2):
        w = 14.0 / (2 + i // 2); z = 1 + k * w
        s.both(15.5, 2, z + 0.5, 17, 12.5 + 0.3 * i, z + w - 0.5, 'hull', side='right').both(15.5, 4.5 + i, z + 0.2, 17.3, 5.7 + i, z + w - 0.2, 'trim', side='right')
    return s


def pantry(i, n):  # shelves of round lids
    s, across = shell(('F0EDE4', '4FA08A', '4C5A58', 'A0FFE0')), 2 + (i + 1) // 3
    for r in range(1 + min(2, (i + 1) // 2)):
        for k in range(across):
            w = 13.0 / across; z = 1.5 + k * w; y = 2.2 + r * 3.7
            s.both(15.5, y, z + 0.5, 16.3, y + 3, z + w - 0.5, 'trim' if (r + k) % 2 else 'engine', side='right')
    return s


# ---- landing gear --------------------------------------------------------------------------------------------------

def stilt(i, n):
    s, r = Shape(['up'], skin=('E8E8E2', '6FA0B8', '464A54', '78DCFF')), 1 + 0.5 * i
    s.add(8 - r, 6.5, 8 - r, 8 + r, 16, 8 + r, 'engine', 'gear').add(8 - 2.2 * r, 5.5, 8 - 2.2 * r, 8 + 2.2 * r, 6.5, 8 + 2.2 * r, 'trim', 'gear')
    return s.add(8 - 2 * r - 1, 14, 8 - 2 * r - 1, 9 + 2 * r, 16, 9 + 2 * r, 'trim')


def cat_paw(i, n):
    s = Shape(['up'], skin=('F0E6D8', 'D07A90', '5A4650', 'FFB0D0'))
    s.add(6, 8, 5, 10, 16, 9, 'engine', 'gear').add(4, 6, 4, 12, 8.5, 11, 'engine', 'gear')
    for x in (4, 6.9, 9.8): s.add(x, 5.6, 11, x + 2.2, 7.6, 13.5, 'trim', 'gear')
    return s.add(4.5, 13.5, 3.5, 11.5, 16, 10.5, 'hull')


def anvil_gear(i, n):
    s, w = Shape(['up'], skin=('B8BCC2', 'C8923A', '3C3F46', 'FFB04A')), 4 + 1.1 * i
    s.add(8 - w / 2, 8, 8 - w / 2, 8 + w / 2, 16, 8 + w / 2, 'engine', 'gear').add(8 - w, 5.5, 8 - w, 8 + w, 8, 8 + w, 'engine', 'gear')
    s.add(8 - w + 0.6, 8, 8 - w + 0.6, 8 + w - 0.6, 8.8, 8 + w - 0.6, 'trim', 'gear')
    return s.add(8 - w * 0.8, 13, 8 - w * 0.8, 8 + w * 0.8, 16, 8 + w * 0.8, 'hull')


def sandpiper(i, n):
    s, out = Shape(['up'], skin=('ECE8DA', '8A9A6A', '6A6A5A', 'E0FF9A')), 2.6 + 0.9 * i
    for sx in (-1, 1):
        x = 8 + sx * out
        s.add(x - 0.7, 6, 7.2, x + 0.7, 15, 8.8, 'engine', 'gear').add(x - 1.2, 5.2, 5 - 0.4 * i, x + 1.2, 6, 11 + 0.4 * i, 'trim', 'gear')
    if i > 1: s.add(8 - out, 10, 7.4, 8 + out, 11, 8.6, 'trim', 'gear')
    return s.add(8 - out - 1.2, 14, 5, 8 + out + 1.2, 16, 11, 'hull')


def pin(i, n):
    s, legs = Shape(['up'], skin=('F2F2F0', '9A8AD0', '50506A', 'C8B0FF')), [(8, 8)] if i == 0 else [(4.5, 8), (11.5, 8)] if i == 1 else [(4, 4), (12, 4), (4, 12), (12, 12)]
    for x, z in legs: s.add(x - 0.8, 7, z - 0.8, x + 0.8, 15, z + 0.8, 'engine', 'gear').add(x - 1.6, 5.4, z - 1.6, x + 1.6, 7, z + 1.6, 'trim', 'gear').add(x - 1, 9.5, z - 1, x + 1, 10.1, z + 1, 'glow', 'gear')
    return s.add(3 if i else 5, 14, 3 if i > 1 else 5, 13 if i else 11, 16, 13 if i > 1 else 11, 'trim')


# ---- bay doors and collars: the way out is on the right ------------------------------------------------------------

SIDES = ['back', 'front', 'left', 'up', 'down']


def door(skin, z0, z1, high, ramp, extra):
    s = shell(skin)
    s.join, s.open = SIDES, 'right'
    s.add(15.5, 2, z0, 16, high, z1, 'engine').add(16, 0.5, z0 + 0.5, 16.4 + ramp, 1.6, z1 - 0.5, 'engine', 'ramp')
    extra(s)
    return s


def drawbridge(i, n):
    return door(('D8CFC0', '7A5638', '4A4038', 'FFC87A'), 3, 13, 12.5, 0.8, lambda s: [s.add(15.5, 12.5, 2, 16.6, 13.6, 14, 'trim'), s.add(16, 9, 3.2, 16.4, 12.4, 3.8, 'trim'), s.add(16, 9, 12.2, 16.4, 12.4, 12.8, 'trim')])


def long_tongue(i, n):
    return door(('F0EAEA', 'D05A6A', '5A3A44', 'FF9AB0'), 5, 11, 11, 1.0, lambda s: [s.add(16, 1.7, 7.2, 17.3, 2, 8.8, 'glow'), s.add(15.5, 11, 4, 16.3, 12, 12, 'trim')])


def broad_step(i, n):
    return door(('E4E4DC', '5A8A5A', '4A544A', 'B0FFA0'), 1.5, 14.5, 12, 1.0, lambda s: [s.add(16, 0.2, 2.5, 17.4, 0.9, 13.5, 'trim'), s.add(15.5, 12, 1, 16.8, 12.8, 15, 'hull')])


def foreman(i, n):
    return door(('C4C8CC', 'E0A030', '3E4248', 'FFD040'), 2.5, 13.5, 12.5, 0.9, lambda s: [s.add(15.5, 1, 0.8, 16.8, 13.6, 2.4, 'trim'), s.add(15.5, 1, 13.6, 16.8, 13.6, 15.2, 'trim'), s.add(15.5, 12.6, 6, 16.6, 13.8, 10, 'glow')])


def velvet(i, n):
    return door(('EFE6D6', '7A2E3E', '4E3038', 'FFD6A0'), 4, 12, 12, 1.0, lambda s: [s.add(16, 1.61, 5.5, 17.35, 1.9, 10.5, 'trim'), s.add(15.5, 3, 2.6, 16.2, 11, 3.4, 'glow'), s.add(15.5, 3, 12.6, 16.2, 11, 13.4, 'glow')])


def collar(skin, r, depth, reach, sides):
    s, out = shell(skin, wide=14), {'do': 'slide', 'on': 'collar', 'axis': 'x', 'to': reach}
    s.join, s.open = SIDES, 'right'
    s.boxes[0][0] = 0.5
    s.boxes[1][3] = 12.5
    s.add(14, 7.5 - r - 0.5, 8 - r - 0.5, 15.5, 7.5 + r + 0.5, 8 + r + 0.5, 'engine')
    s.add(15.5, 7.5 - r, 8 - r, 15.5 + depth, 7.5 - r + 1.5, 8 + r, 'trim', out).add(15.5, 6 + r, 8 - r, 15.5 + depth, 7.5 + r, 8 + r, 'trim', out)
    s.add(15.5, 9 - r, 8 - r, 15.5 + depth, 6 + r, 9.5 - r, 'trim', out).add(15.5, 9 - r, 6.5 + r, 15.5 + depth, 6 + r, 8 + r, 'trim', out)
    s.add(15.5, 9 - r, 9.5 - r, 15.75, 6 + r, 6.5 + r, 'glow', {'do': 'glow', 'on': 'collar', 'from': 0.5, 'to': 1})
    for z in ([0.6, 13.9] if sides else []): s.add(14, 3, z, 15.3, 12, z + 1.5, 'trim')
    return s


SHAPES = {
    'Gourd cell': gourd, 'Cistern cell': cistern, 'Flask cell': flask, 'Waterskin cell': waterskin, 'Great gourd cell': great_gourd,
    'Pannier hold': pannier, 'Barrow hold': barrow, 'Creel hold': creel, 'Coffer hold': coffer, 'Granary hold': granary, 'Pantry hold': pantry,
    'Stilt gear': stilt, 'Cat paw gear': cat_paw, 'Anvil gear': anvil_gear, 'Sandpiper gear': sandpiper, 'Pin gear': pin,
    'Drawbridge bay door': drawbridge, 'Long tongue bay door': long_tongue, 'Broad step bay door': broad_step, 'Foreman bay door': foreman, 'Velvet bay door': velvet,
    'Handclasp collar': lambda i, n: collar(('E8E8E2', '5AA0A0', '464A54', '78FFE0'), 5.5, 1.8, 2, False),
    'Handclasp slim collar': lambda i, n: collar(('F0F0EC', '8AB0C0', '5A606A', 'A0E8FF'), 4, 1.4, 1.5, False),
    'Crossing collar': lambda i, n: collar(('E2DCD0', 'B07A3A', '54483C', 'FFC870'), 5.8, 1.6, 2, True),
    'Reach collar': lambda i, n: collar(('E8E4F0', '7A6AC0', '4A4660', 'C0A8FF'), 4.6, 2, 3.5, False),
    'Anvil collar': lambda i, n: collar(('B8BCC2', 'C8923A', '3C3F46', 'FFB04A'), 6, 2, 1.5, True),
}

SAYS = {
    'Gourd cell': 'A ripe, round cell. Plain work, and light for what it holds.',
    'Cistern cell': 'A banded tank in a thick wall: it holds the most and adds hull, and it is heavy.',
    'Flask cell': 'Glass flasks, the lightest cells there are for their energy. They want power and break easily.',
    'Waterskin cell': 'A soft, strapped cell. Cheap and light, with next to no hull.',
    'Great gourd cell': 'A pressed double gourd: light and tough together, for some power.',
    'Pannier hold': 'Bags slung on a strong frame. Heavier than most, with more hull.',
    'Barrow hold': 'A crate in an open frame: the lightest way to carry a load, and the thinnest wall.',
    'Creel hold': 'A ribbed hold, a little of everything.',
    'Coffer hold': 'A strongbox that packs itself. Light for its room, and it wants power.',
    'Granary hold': 'Great round bins for long hauls, with a wall to match.',
    'Pantry hold': 'Shelves behind round lids. Sturdy, and well laid out in its later marks.',
    'Stilt gear': 'One plain leg and a round foot.',
    'Cat paw gear': 'A soft paw that carries more than its size says.',
    'Anvil gear': 'A block of a leg: hull as much as gear.',
    'Sandpiper gear': 'Two thin legs on long feet.',
    'Pin gear': 'Needle legs, light and lit, with no hull to speak of.',
    'Drawbridge bay door': 'A door on chains. The plain way in.',
    'Long tongue bay door': 'A narrow door with a lit ramp, the lightest there is.',
    'Broad step bay door': 'A door nearly as wide as its room.',
    'Foreman bay door': 'A yard door in a striped steel frame, with the most hull.',
    'Velvet bay door': 'A lit door with a carpet, for guests.',
    'Handclasp collar': 'Joins two ships so their crews can cross.',
    'Handclasp slim collar': 'A light collar, only just wide enough to cross by.',
    'Crossing collar': 'A framed collar that also shields its door.',
    'Reach collar': 'A collar that reaches out further to meet the other ship.',
    'Anvil collar': 'A collar built like a wall.',
}


def cost(kind, line, m):
    """Items for a mark: more for what it gives, and the line's own extra."""
    iron, copper, amethyst = 'minecraft:iron_ingot', 'minecraft:copper_ingot', 'minecraft:amethyst_shard'
    if kind == 'cell':
        e = m['energy']
        c = {copper: 2 * e + max(0, e - 2) * 2}
        c.update({'Flask': {'minecraft:glass': 2 * e, amethyst: 1}, 'Waterskin': {'minecraft:leather': e}, 'Cistern': {iron: 2 * e}, 'Great gourd': {iron: e, amethyst: 1}}.get(line, {}))
        return c
    if kind == 'hold':
        rows = m['cargo'] // 9
        c = {iron: 1 + 2 * (rows - 1) + m['hull'] // 4}
        if rows > 1: c['minecraft:chest'] = rows - 1
        c.update({'Coffer': {'minecraft:redstone': 2 * rows}, 'Creel': {'minecraft:stick': 4 * rows}, 'Pannier': {'minecraft:leather': rows}}.get(line, {}))
        return c
    if kind == 'gear': return {iron: max(1, round(m['carry'] / 55)) + (m['hull'] // 4)}
    if kind == 'bay_door': return {iron: 1 + m['hull'] // 5, 'minecraft:copper_ingot': 1} if line != 'Velvet' else {iron: 3, 'minecraft:red_wool': 2, 'minecraft:glowstone_dust': 2}
    if kind == 'collar': return {iron: 3 + m['hull'] // 2, copper: 4}
    raise KeyError(kind)


GROUPS = {'Energy cells': 'cell', 'Holds': 'hold', 'Landing gear': 'gear', 'Bay doors': 'bay_door', 'Docking collars': 'collar'}
GIVES = ['thrust', 'turn', 'seats', 'cargo', 'pens', 'hull', 'energy', 'make', 'ring', 'belt', 'carry', 'shield']


def parts():
    """Every mark there are shapes for, a line's together and in order: (id, file)."""
    rows = [r for r in csv.DictReader(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'parts.csv')))]
    lines = {}
    for r in rows:
        design = re.sub(r' \d+$', '', r['name'])
        if r['group'] in GROUPS and design in SHAPES: lines.setdefault(design, []).append(r)
    out = []
    for design, marks in lines.items():
        built = sum(r['phase'] == '1' for r in marks)
        for i, r in enumerate(marks):
            if r['phase'] != '1': continue
            kind, m = GROUPS[r['group']], {k: int(v) for k, v in (f.split('=') for f in r['numbers'].split(';'))}
            id_ = (r['name'] if len(marks) > 1 else design).lower().replace(' ', '_')  # for good: ships are saved with it
            name = r['name'] if built > 1 else design
            d = {'kind': kind, 'name': name, 'description': SAYS[design], 'class': r['class'], 'mass': m['mass']}
            if len(marks) > 1: d['line'] = design.lower().replace(' ', '_')
            if m.get('power'): d['power'] = m['power']
            d['gives'] = {k: m[k] for k in GIVES if m.get(k)}
            d['cost'] = cost(kind, r['line'], m)
            if int(r['rank']) > 1: d['unlock'] = 'rank' + r['rank']
            if kind == 'collar': d['limit'] = 1
            d.update(SHAPES[design](i, len(marks)).json())
            out.append((id_, d))
    return out


def write():
    old = [l.strip() for l in open(LIST)] if os.path.exists(LIST) else []
    all_ = parts()
    for id_ in old:
        if id_ and not id_.startswith('#') and id_ not in dict(all_): os.remove(os.path.join(OUT, id_ + '.json'))
    for id_, d in all_:
        lines = ',\n'.join(f'  {json.dumps(k)}: ' + ('[\n' + ',\n'.join('    ' + json.dumps(b) for b in v) + '\n  ]' if k in ('boxes', 'joints') else json.dumps(v)) for k, v in d.items())
        with open(os.path.join(OUT, id_ + '.json'), 'w') as f: f.write('{\n' + lines + '\n}\n')
    with open(LIST, 'w') as f: f.write('# Written by tools/ship-parts/make.py: every mark of every line, in the order the Shipyard lists them.\n' + '\n'.join(i for i, _ in all_) + '\n')
    return all_


def sheet(all_, path, across=8, size=170):
    """Every mark from its front right, on its own."""
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (across * size, -(-len(all_) // across) * (size + 16)), (30, 40, 48)); g = ImageDraw.Draw(im)
    plain = {'hull': 'E8E8E2', 'trim': 'D6D6D6', 'engine': '464A54', 'glow': '78DCFF', 'glass': '96D6F0', 'core': 'FFD65A', 'flame': '78DCFF'}
    for n, (id_, d) in enumerate(all_):
        ox, oy, k = n % across * size + size / 2, n // across * (size + 16) + size * 0.62, size / 34
        at = lambda x, y, z: (ox + ((x - 8) * 0.86 - (z - 8) * 0.86) * k, oy + ((x - 8) * 0.42 + (z - 8) * 0.42 - (y - 6)) * k)
        tint, faces = {**plain, **d.get('skin', {})}, []
        for b in d['boxes']:
            x0, y0, z0, x1, y1, z1 = b[:6]; c = tint[b[6]]; c = [int(c[i:i + 2], 16) for i in (0, 2, 4)]
            faces += [([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], c, 1.0), ([(x1, y0, z0), (x1, y1, z0), (x1, y1, z1), (x1, y0, z1)], c, 0.8), ([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], c, 0.62)]
        # Small tiles sorted by depth: long boxes cross each other, so whole faces can't be sorted.
        tiles = []
        for p, c, s in faces:
            u, v = 5, 5
            for a in range(u):
                for e in range(v):
                    q = lambda s_, t: tuple(p[0][j] + (p[1][j] - p[0][j]) * s_ + (p[3][j] - p[0][j]) * t for j in range(3))
                    t = [q(a / u, e / v), q((a + 1) / u, e / v), q((a + 1) / u, (e + 1) / v), q(a / u, (e + 1) / v)]
                    tiles.append((sum(x + y * 0.95 + z for x, y, z in t) / 4, [at(*w) for w in t], tuple(int(w * s) for w in c)))
        for _, p, c in sorted(tiles, key=lambda t: t[0]): g.polygon(p, fill=c)
        g.text((n % across * size + 4, (n // across + 1) * (size + 16) - 14), d['name'], fill=(230, 230, 220))
    im.save(path)


if __name__ == '__main__':
    done = write()
    print(len(done), 'modules')
    if len(sys.argv) > 1: sheet(done, sys.argv[1])
