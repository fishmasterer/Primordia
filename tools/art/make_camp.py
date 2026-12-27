"""The tribe camp's own blocks: worn ground, the stone firepit, the carved heads of the Totem pole and the sculpted things
of a camp (torches, racks, baskets, fence, gate...). Writes textures, block models and blockstates.
Run from the project's root: python3 tools/art/make_camp.py

Everything is boxes of one pixel to the unit, turned by the steps Minecraft allows (22.5 degrees). A model may reach one
block past its own on every side (-16 to 32), which is how a one-block firepit has a ring of stones round it.
"""
import json
import math
import os
import random

from PIL import Image

OUT = 'src/main/resources/assets/primordia'
T = 'primordia:block/camp/'


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def ramp(cols, t):
    t = max(0, min(.9999, t)) * (len(cols) - 1)
    return mix(cols[int(t)], cols[int(t) + 1], round((t % 1) * 2) / 2)


def noise(seed, n=16, cell=4):
    """Smooth noise that repeats every n pixels, so tiles meet without a seam."""
    r = random.Random(seed)
    k = n // cell
    g = [[r.random() for _ in range(k)] for _ in range(k)]

    def at(x, y):
        fx, fy = x / cell, y / cell
        x0, y0 = int(fx) % k, int(fy) % k
        u, v = fx % 1, fy % 1
        u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
        a = g[y0][x0] * (1 - u) + g[y0][(x0 + 1) % k] * u
        b = g[(y0 + 1) % k][x0] * (1 - u) + g[(y0 + 1) % k][(x0 + 1) % k] * u
        return a * (1 - v) + b * v
    return at


def save(name, im, mcmeta=None):
    p = f'{OUT}/textures/block/camp/{name}.png'
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p)
    if mcmeta:
        with open(p + '.mcmeta', 'w') as f:
            json.dump(mcmeta, f)
            f.write('\n')


def paint(name, fn, w=16, h=16, meta=None):
    im = Image.new('RGBA', (w, h))
    for y in range(h):
        for x in range(w):
            c = fn(x, y)
            if c is not None:
                im.putpixel((x, y), tuple(c) + (255,) if len(c) == 3 else tuple(c))
    save(name, im, meta)


# ---- materials --------------------------------------------------------------------------------------------------------
BARK = [rgb(c) for c in ('2e2013', '3d2b1a', '4e3822', '5f452b')]
WOOD = [rgb(c) for c in ('7a5a36', '91703f', 'a8854f', 'bb9860')]
BONE = [rgb(c) for c in ('b3a583', 'd0c4a2', 'e6dcc0', 'f4eeda')]
HIDE = [rgb(c) for c in ('8a6240', 'a37850', 'b98d62', 'cba378')]
STONE = [rgb(c) for c in ('55534f', '6b6964', '84817a', '9b978e')]
ROPE = [rgb(c) for c in ('7d6538', 'a08449', 'c2a562', 'd8bf7f')]
STRAW = [rgb(c) for c in ('8f7426', 'b09335', 'cbb04a', 'e0c968')]
EARTH = [rgb(c) for c in ('705033', '7f5d3b', '8d6944', '9b764e', 'a5825a')]
SAND = [rgb(c) for c in ('b39c69', 'bfa974', 'c9b480', 'd2be8b')]
RED = [rgb(c) for c in ('8f4a17', '9c531c', 'a85c22', 'b3652a')]
GREY = [rgb(c) for c in ('8c8c8c', 'b0b0b0', 'd2d2d2', 'f2f2f2')]


def grain(cols, seed, along='y', knots=0):
    r = random.Random(seed)
    lines = [r.random() for _ in range(16)]
    n = noise(seed + 1, 16, 4)
    ks = [(r.randrange(2, 14), r.randrange(2, 14)) for _ in range(knots)]

    def f(x, y):
        a, b = (x, y) if along == 'y' else (y, x)
        t = lines[(a + int(n(x, b) * 2.2)) % 16] * .75 + n(x, y) * .35
        for kx, ky in ks:
            d = math.hypot(x - kx, y - ky)
            t += -.6 if d < 1 else .3 if d < 2.1 else 0
        return ramp(cols, t)
    return f


def speck(cols, seed, cell=4, rough=.45):
    n = noise(seed, 16, cell)
    r = random.Random(seed)
    g = [[r.random() for _ in range(16)] for _ in range(16)]
    return lambda x, y: ramp(cols, n(x, y) * (1 - rough) + g[y][x] * rough)


def materials():
    paint('bark', grain(BARK, 3))
    paint('wood', grain(WOOD, 5, knots=2))
    r = random.Random(8)
    # the sawn end of a log: rings inside a rim of bark
    paint('log_end', lambda x, y: BARK[1 + (x + y) % 2] if max(abs(x - 7.5), abs(y - 7.5)) > 7 else WOOD[1 + (int(math.hypot(x - 7.5, y - 7.5) * 1.1) % 2) * 2])
    paint('bone', lambda x, y, n=noise(12), s=speck(BONE, 12): BONE[0] if (x * 5 + y * 3) % 23 == 0 else ramp(BONE, .35 + n(x, y) * .75))
    paint('hide', speck(HIDE, 21, 8, .22))
    paint('hide_grey', speck(GREY, 22, 8, .22))
    paint('fur', lambda x, y, n=noise(31): ramp([rgb(c) for c in ('4a3524', '654a32', '7e6044', '94755a')], .5 * n(x, y) + .5 * ((x * 7 + (y // 3) * 5) % 9) / 9))
    paint('stone', speck(STONE, 41, 4, .3))
    paint('stone_dark', speck([mix(c, (30, 24, 20), .45) for c in STONE], 42, 4, .3))
    paint('rope', lambda x, y: ROPE[(x + y) % 4 if (x + y) % 4 < 3 else 1])
    paint('straw', grain(STRAW, 51))
    paint('wicker', lambda x, y: ROPE[(3 if (x // 2 + y // 2) % 2 else 1) - (1 if (x % 2 and (x // 2 + y // 2) % 2 == 0) or (y % 2 and (x // 2 + y // 2) % 2) else 0)])
    paint('fish', lambda x, y: rgb('5c7f8c') if y % 8 < 2 else rgb('8fb0b5') if (x + y) % 3 else rgb('b9d0cf'))
    paint('meat', speck([rgb(c) for c in ('6b2a1f', '8a3a28', 'a14c33', 'c98a6a')], 61, 4, .35))
    paint('food', lambda x, y, r=random.Random(9), g={}: g.setdefault((x // 3, y // 3), [rgb(c) for c in ('b8322a', 'd9a441', '8aa63a', 'c86b2c', '7d3b5e')][r.randrange(5)]) if (x % 3, y % 3) != (2, 2) else rgb('5a3a22'))
    paint('paint_grey', lambda x, y, f=grain(GREY, 71): f(x, y))
    paint('leaves', speck([rgb(c) for c in ('3f5a26', '55752f', '6d8f3a', '8aab4c')], 81, 4, .6))
    ash = [rgb(c) for c in ('2b2624', '3d3734', '57504b', '736b64')]
    paint('ash', speck(ash, 91, 4, .4))

    # embers, breathing: eight frames
    n1, n2 = noise(95, 16, 4), noise(96, 16, 8)
    hot = [rgb(c) for c in ('2b2624', '3a2320', '7a2412', 'd2521a', 'ffa733', 'ffe07a')]
    im = Image.new('RGBA', (16, 128))
    for f in range(8):
        for y in range(16):
            for x in range(16):
                t = n1(x, y) * .9 + .22 * math.sin(2 * math.pi * (f / 8 + n2(x, y) * 2)) - .02
                im.putpixel((x, y + 16 * f), ramp(hot, t) + (255,))
    save('embers', im, {'animation': {'frametime': 5, 'interpolate': True}})

    # cloth that ripples: a wave of light runs down it and its fringe swings
    def cloth(name, emblem):
        im = Image.new('RGBA', (16, 16 * 8))
        for f in range(8):
            for y in range(16):
                sway = math.sin(2 * math.pi * (f / 8 - y / 13)) * (y / 15)
                for x in range(16):
                    xx = x - (1 if sway > .55 else -1 if sway < -.55 else 0)
                    if xx < 1 or xx > 14 or y > 12 and (xx % 3 == 0 or y > 13 + (xx * 5) % 3):
                        continue
                    v = 196 + int(38 * math.sin(2 * math.pi * (f / 8 - y / 10 + x / 40))) + ((x * 3 + y * 5) % 7 - 3) * 2
                    if y == 0 or xx in (1, 14):
                        v -= 34
                    a = emblem(xx, y)
                    if a is False:
                        im.putpixel((x, y + 16 * f), (min(255, v),) * 3 + (255,))
                    elif a is None:
                        c = mix(BONE[2], (0, 0, 0), (234 - v) / 420)
                        im.putpixel((x, y + 16 * f), tuple(max(0, k) for k in c) + (255,))
        save(name, im, {'animation': {'frametime': 4}})
    eye = {(x, y) for x in range(16) for y in range(16) if 2.2 < math.hypot((x - 7.5) * .8, y - 6) < 3.7 or math.hypot(x - 7.5, y - 6) < 1.2 or y == 11 and x % 3}
    cloth('cloth', lambda x, y: None if (x, y) in eye else False)
    return r


# ---- ground -----------------------------------------------------------------------------------------------------------
def ground():
    """Bare ground, and the same with ragged holes through which the untouched ground shows."""
    for soil, cols in (('earth', EARTH), ('sand', SAND), ('red_sand', RED)):
        for v in range(3):
            n, fine = noise(100 + v, 16, 8), noise(110 + v, 16, 4)
            r = random.Random(120 + v)
            g = [[r.random() for _ in range(16)] for _ in range(16)]
            pebbles = {(r.randrange(16), r.randrange(16)) for _ in range(3 if soil == 'earth' else 1)}

            def bare(x, y):
                if (x, y) in pebbles:
                    return mix(STONE[2], cols[2], .35)
                if ((x - 1) % 16, (y - 1) % 16) in pebbles:
                    return mix(cols[0], (0, 0, 0), .12)
                return ramp(cols, .2 + n(x, y) * .3 + fine(x, y) * .3 + g[y][x] * .2)
            paint(f'{soil}_3_{v}', bare)
            holes, bits = noise(130 + v, 16, 4), noise(140 + v, 16, 8)
            for wear, cut in ((1, .66), (2, .40)):
                def patch(x, y):
                    t = holes(x, y) * .62 + bits(x, y) * .28 + g[y][x] * .1
                    if t < cut:
                        return None
                    c = bare(x, y)
                    return mix(c, (40, 34, 20), .16) if t < cut + .05 else c
                paint(f'{soil}_{wear}_{v}', patch)
    base = {'grass': ('earth', 'minecraft:block/grass_block_top', 'minecraft:block/dirt', True), 'podzol': ('earth', 'minecraft:block/podzol_top', 'minecraft:block/dirt', False),
            'sand': ('sand', 'minecraft:block/sand', 'minecraft:block/sand', False), 'red_sand': ('red_sand', 'minecraft:block/red_sand', 'minecraft:block/red_sand', False)}
    variants = {}
    for soil, (cover, top, side, tint) in base.items():
        for wear in (1, 2, 3):
            choices = []
            for v in range(3):
                name = f'trodden_{soil}_{wear}_{v}'
                tex = {'particle': side, 'side': side, 'cover': f'{T}{cover}_{wear}_{v}', 'top': top}
                sides = {f: {'texture': '#side', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'down')}
                els = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': dict(sides)}]
                if wear == 3:
                    els[0]['faces']['up'] = {'texture': '#cover', 'cullface': 'up'}
                else:
                    els[0]['faces']['up'] = {'texture': '#top', 'cullface': 'up', **({'tintindex': 0} if tint else {})}
                    els.append({'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {'up': {'texture': '#cover', 'cullface': 'up'}}})
                    if tint:
                        tex['fringe'] = 'minecraft:block/grass_block_side_overlay'
                        els.append({'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: {'texture': '#fringe', 'tintindex': 0, 'cullface': f} for f in ('north', 'south', 'east', 'west')}})
                put_json(f'models/block/camp/{name}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout_mipped', 'textures': tex, 'elements': els})
                choices += [{'model': T + name, **({'y': y} if y else {})} for y in (0, 90, 180, 270)]
            variants[f'soil={soil},wear={wear}'] = choices
    put_json('blockstates/trodden_ground.json', {'variants': variants})


def put_json(path, obj):
    p = f'{OUT}/{path}'
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w') as f:
        json.dump(obj, f, indent=1)
        f.write('\n')


# ---- models -----------------------------------------------------------------------------------------------------------
class Model:
    def __init__(self):
        self.els, self.tex, self.k = [], {}, 0

    def t(self, name):
        key = name.split('/')[-1]
        self.tex[key] = name if ':' in name else T + name
        return '#' + key

    def box(self, x0, y0, z0, x1, y1, z1, tex, rot=None, tint=None, glow=False, end=None, only=None, uv=None):
        """A box of one material; {@code rot} is (axis, degrees[, origin]), {@code end} the texture of its short ends."""
        self.k += 1
        a, b = [min(x0, x1), min(y0, y1), min(z0, z1)], [max(x0, x1), max(y0, y1), max(z0, z1)]
        w, h, d = (b[i] - a[i] for i in range(3))
        long = max(range(3), key=lambda i: b[i] - a[i])
        faces = {}
        for f, (fw, fh, ax) in {'north': (w, h, 2), 'south': (w, h, 2), 'east': (d, h, 0), 'west': (d, h, 0), 'up': (w, d, 1), 'down': (w, d, 1)}.items():
            if only and f not in only or fw <= 0 or fh <= 0:
                continue
            fw, fh = min(16, fw), min(16, fh)
            u, v = (self.k * 5) % (17 - math.ceil(fw)), (self.k * 3) % (17 - math.ceil(fh))
            face = {'texture': self.t(end if end and ax == long else tex), 'uv': uv or ([0, 0, 16, 16] if end and ax == long else [u, v, round(u + fw, 2), round(v + fh, 2)])}
            # Wood's grain runs with the box: turn it where the box lies along the face.
            if not uv and tex in ('bark', 'wood', 'straw') and (long == 0 and f in ('north', 'south', 'up', 'down') or long == 2 and f in ('east', 'west')):
                u, v = (self.k * 3) % (17 - math.ceil(fh)), (self.k * 5) % (17 - math.ceil(fw))
                face['uv'], face['rotation'] = [u, v, round(u + fh, 2), round(v + fw, 2)], 90
            if tint is not None:
                face['tintindex'] = tint
            if glow:
                face['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
            faces[f] = face
        e = {'from': [round(c, 3) for c in a], 'to': [round(c, 3) for c in b], 'faces': faces}
        if rot and rot[1]:
            o = rot[2] if len(rot) > 2 else [(a[i] + b[i]) / 2 for i in range(3)]
            e['rotation'] = {'origin': [round(c, 3) for c in o], 'axis': rot[0], 'angle': rot[1]}
        if glow:
            e['shade'] = False
        assert all(-16 <= c <= 32 for c in a + b), (a, b)
        self.els.append(e)
        return self

    def flame(self, cx, y, cz, w, h):
        """Two crossed sheets of the game's own campfire flame."""
        for ang in (45, -45):
            self.box(cx - w / 2, y, cz, cx + w / 2, y + h, cz, 'minecraft:block/campfire_fire', ('y', ang, [cx, y, cz]), glow=True, only=('north', 'south'), uv=[0, 0, 16, 16])

    def twin(self, start):
        """Everything since element {@code start} again, turned half round: a face for both sides of a pole."""
        opposite = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'up', 'down': 'down'}
        for e in self.els[start:]:
            a, b = e['from'], e['to']
            n = {**e, 'from': [16 - b[0], a[1], 16 - b[2]], 'to': [16 - a[0], b[1], 16 - a[2]], 'faces': {opposite[f]: v for f, v in e['faces'].items()}}
            if 'rotation' in e:
                r = e['rotation']
                n['rotation'] = {**r, 'origin': [16 - r['origin'][0], r['origin'][1], 16 - r['origin'][2]], 'angle': r['angle'] if r['axis'] == 'y' else -r['angle']}
            self.els.append(n)

    def mirrored(self):
        """The same model with left and right swapped."""
        m = Model()
        m.tex = self.tex
        swap = {'east': 'west', 'west': 'east'}
        for e in self.els:
            a, b = e['from'], e['to']
            n = {**e, 'from': [16 - b[0], a[1], a[2]], 'to': [16 - a[0], b[1], b[2]], 'faces': {swap.get(f, f): v for f, v in e['faces'].items()}}
            if 'rotation' in e:
                r = e['rotation']
                n['rotation'] = {**r, 'origin': [16 - r['origin'][0], *r['origin'][1:]], 'angle': r['angle'] if r['axis'] == 'x' else -r['angle']}
            m.els.append(n)
        return m

    def write(self, name, particle='bark'):
        put_json(f'models/block/camp/{name}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': True,
                                                    'textures': {'particle': T + particle, **dict(sorted(self.tex.items()))}, 'elements': self.els})


def firepit(high):
    m, r = Model(), random.Random(7)
    # a bed of ash with the stones of the ring set round it
    m.box(-5, 0, -2, 21, .6, 18, 'ash', only=('up',)).box(-2, 0, -5, 18, .7, 21, 'ash', only=('up',))
    m.box(1, 0, 1, 15, 1.2, 15, 'embers', glow=True, only=('up',)).box(1, 0, 1, 15, 1.2, 15, 'ash', ('y', 45), only=('north', 'south', 'east', 'west'))
    n = 13
    for i in range(n):
        a = 2 * math.pi * i / n
        cx, cz = 8 + 17.6 * math.cos(a), 8 + 17.6 * math.sin(a)
        w, h, d = 5.4 + r.random() * 2.6, 3.4 + r.random() * 2.8, 4.6 + r.random() * 1.6
        deg = 90 - math.degrees(a)
        deg = (deg + 45) % 90 - 45
        turned = abs(((90 - math.degrees(a)) % 180) - 90) < 45  # the long side along the ring
        if turned:
            w, d = d, w
        m.box(cx - w / 2, 0, cz - d / 2, cx + w / 2, h, cz + d / 2, 'stone' if r.random() < .7 else 'stone_dark', ('y', round(deg / 22.5) * 22.5))
    # logs leaning together over the embers
    for ax, ang, lo, hi in (('z', 45, (-1, 7, 'x'), None), ('z', -45, (13, 5.6, 'x'), None), ('x', -45, (7, -1, 'z'), None), ('x', 45, (5.6, 13, 'z'), None)):
        x, z, _ = lo
        o = [8, 7, 8]
        m.box(6.6 if ax == 'z' else x, -4, z if ax == 'z' else 6.6, 9.4 if ax == 'z' else x + 2.6, 10, (z if ax == 'z' else 6.6) + 2.7, 'bark', (ax, ang, o), end='log_end')
    m.box(-1, .6, 11.4, 13, 3.2, 14, 'bark', ('y', 22.5), end='log_end').box(2, .6, 1.6, 16, 3.2, 4.2, 'bark', ('y', 22.5), end='log_end')
    if high:
        m.flame(8, 1, 8, 27, 29)
        m.flame(2.5, 1, 11, 14, 16)
        m.flame(13, 1, 4, 13, 18)
    else:
        m.flame(8, 1, 8, 13, 11)
    return m


def torch(hooded, bright):
    m = Model()
    m.box(6.8, 0, 6.8, 9.2, 19, 9.2, 'bark').box(6.4, 0, 6.4, 9.6, 2, 9.6, 'stone_dark', ('y', 45))
    m.box(6.2, 9, 6.2, 9.8, 11, 9.8, 'rope')
    for s in (-1, 1):  # a cage of ribs round the head
        m.box(8 + s * 2.6 - .5, 17, 7.5, 8 + s * 2.6 + .5, 24, 8.5, 'bone', ('z', -s * 22.5, [8 + s * 2.6, 17, 8]))
        m.box(7.5, 17, 8 + s * 2.6 - .5, 8.5, 24, 8 + s * 2.6 + .5, 'bone', ('x', s * 22.5, [8, 17, 8 + s * 2.6]))
    m.box(5.6, 17, 5.6, 10.4, 21, 10.4, 'straw').box(5.4, 18, 5.4, 10.6, 19.2, 10.6, 'rope')
    m.box(6, 21, 6, 10, 21.6, 10, 'embers', glow=True)
    m.flame(8, 20, 8, 12 if bright else 9, 12 if bright else 6 if hooded else 9)
    if hooded:  # a hide held over it on two sticks
        m.box(2.6, 12, 7.5, 3.4, 29, 8.5, 'wood').box(12.6, 12, 7.5, 13.4, 29, 8.5, 'wood').box(2.6, 12, 7.6, 13.4, 13, 8.4, 'wood')
        m.box(1, 28, 1.6, 15, 28.8, 9.4, 'hide', ('x', -22.5, [8, 29, 8])).box(1, 28, 6.6, 15, 28.8, 14.4, 'hide', ('x', 22.5, [8, 29, 8]))
    return m


def seat(v):
    m = Model()
    if v == 0:  # half a log on two stones, a fur over it
        m.box(-6, 2.6, 4.6, 22, 7.2, 11.4, 'bark', end='log_end').box(-6, 7.2, 5, 22, 7.9, 11, 'wood')
        m.box(-3, 0, 5, 1.6, 2.8, 11, 'stone', ('y', 22.5)).box(14.4, 0, 5, 19, 2.8, 11, 'stone_dark', ('y', -22.5))
        m.box(1, 7.6, 4.2, 10, 8.5, 11.8, 'fur').box(1.6, 4, 3.9, 9.4, 8.2, 4.5, 'fur')
    else:
        m.box(-5, 1.4, 5, 20, 7, 11, 'bark', ('y', 0), end='log_end').box(-5, 7, 5.4, 20, 7.7, 10.6, 'wood')
        m.box(-1, 0, 4, 3, 3, 12, 'bark', end='log_end').box(12, 0, 4, 16, 3, 12, 'bark', end='log_end')
        m.box(16.5, 7.6, 7, 19, 10, 9.6, 'wicker')
    return m


def frame(m, w0, w1, top, z=8):
    """Two forked poles, a bar across and lashings."""
    for x in (w0, w1):
        m.box(x - 1, 0, z - 1, x + 1, top + 2.4, z + 1, 'bark')
        m.box(x - 1.5, top - 1.6, z - 1.5, x + 1.5, top + .8, z + 1.5, 'rope')
        m.box(x - .8, 0, z + 1, x + .8, top - 3, z + 2.4, 'bark', ('x', 22.5, [x, top - 3, z + 1]))
    m.box(w0 - 3, top - .8, z - .8, w1 + 3, top + .8, z + .8, 'wood')


def hide_rack():
    m = Model()
    frame(m, -5, 21, 25)
    m.box(-4, 4, 7.4, 20, 5.4, 8.6, 'wood')
    # the hide, in three pieces so its edge is ragged, laced to the frame
    m.box(-1, 8, 7.6, 17, 22, 8.4, 'hide').box(1, 6.4, 7.6, 6, 8, 8.4, 'hide').box(10, 6.8, 7.6, 15, 8, 8.4, 'hide').box(2, 22, 7.6, 14, 23.4, 8.4, 'hide')
    m.box(2, 10, 7.4, 14, 20, 7.6, 'hide_grey', tint=0, only=('north',)).box(2, 10, 8.4, 14, 20, 8.6, 'hide_grey', tint=0, only=('south',))
    m.box(5, 13, 7.2, 11, 17, 7.4, 'hide_grey', tint=1, only=('north',)).box(5, 13, 8.6, 11, 17, 8.8, 'hide_grey', tint=1, only=('south',))
    for y in (10, 15, 20):
        m.box(-4.4, y, 7.8, -1, y + .6, 8.2, 'rope').box(17, y, 7.8, 20.4, y + .6, 8.2, 'rope')
    for x in (3, 8, 12.4):
        m.box(x, 23.4, 7.8, x + .6, 24.4, 8.2, 'rope').box(x, 5.2, 7.8, x + .6, 7, 8.2, 'rope')
    return m


def food_rack():
    m = Model()
    frame(m, -5, 21, 24)
    m.box(-7, 14.4, 7.4, 23, 15.6, 8.6, 'wood')
    for i, x in enumerate((-2.5, 1.5, 5.5, 9.5, 13.5, 17)):
        if i % 2 == 0:  # a split fish, tail up
            m.box(x + .9, 22, 7.8, x + 1.3, 23.4, 8.2, 'rope').box(x, 20.6, 7.7, x + 2.2, 22, 8.3, 'fish').box(x - .4, 16.4, 7.4, x + 2.6, 20.6, 8.6, 'fish')
        else:
            m.box(x, 17 - i % 3, 7.3, x + 2.4, 23, 8.7, 'meat')
    for i, x in enumerate((-1.5, 3.5, 8, 12.5, 16.5)):
        if i % 2:
            m.box(x + .8, 13, 7.8, x + 1.2, 14.4, 8.2, 'rope').box(x, 11.8, 7.7, x + 2, 13, 8.3, 'fish').box(x - .4, 7.4, 7.4, x + 2.4, 11.8, 8.6, 'fish')
        else:
            m.box(x, 6.4 + i % 3, 7.3, x + 2.4, 14.4, 8.7, 'meat')
    return m


def basket(fill):
    m = Model()

    def one(cx, cz, w, h, f, ang):
        o = [cx, 0, cz]
        m.box(cx - w + .8, 0, cz - w + .8, cx + w - .8, h * .5, cz + w - .8, 'wicker', ('y', ang, o))
        m.box(cx - w, h * .3, cz - w, cx + w, h, cz + w, 'wicker', ('y', ang, o), only=('north', 'south', 'east', 'west', 'down'))
        m.box(cx - w - .5, h - 1.2, cz - w - .5, cx + w + .5, h, cz + w + .5, 'rope', ('y', ang, o), only=('north', 'south', 'east', 'west', 'down'))
        m.box(cx - w, 0, cz - w, cx + w, h * .42 if not f else h - .7 + f * .5, cz + w, 'food' if f else 'bark', ('y', ang, o), only=('up',))
        if f >= 2:
            m.box(cx - w + 1.4, h - .8, cz - w + 1.4, cx + w - 1.4, h + 1.7, cz + w - 1.4, 'food', ('y', ang + 22.5 if ang < 45 else 0, o))
        if f >= 3:
            m.box(cx - 1.4, h, cz - 1.4, cx + 1.4, h + 3.4, cz + 1.4, 'food', ('y', ang, o))
    one(4.5, 5.5, 4, 8, fill, 22.5)
    one(12.6, 9.6, 3.2, 6, max(0, fill - 1), -22.5)
    one(5.6, 13.4, 2.6, 4.4, max(0, fill - 1), 0)
    return m


def wood_pile():
    m, r = Model(), random.Random(4)
    for row, n in enumerate((5, 4, 3)):
        for i in range(n):
            z = 1 + (5 - n) * 1.55 + i * 3.1
            o = r.random() * 2.4
            m.box(-4 + o, row * 2.8, z, 17 + o, row * 2.8 + 2.9, z + 2.9, 'bark', end='log_end')
    m.box(18, 0, -1, 24, 5, 5, 'bark', ('y', 22.5), end='log_end').box(18.2, 5, -.8, 23.8, 5.2, 4.8, 'log_end', ('y', 22.5), only=('up',), uv=[0, 0, 16, 16])
    # an axe left in the chopping block
    m.box(20.4, 4, 1, 21.6, 7, 4, 'stone', ('z', 22.5)).box(20.6, 6, 2, 21.4, 15, 2.9, 'wood', ('z', -45, [21, 6, 2.4]))
    return m


def bone_pile():
    m, r = Model(), random.Random(11)
    for i in range(11):
        x, z, l = r.uniform(-2, 11), r.uniform(-1, 14), r.uniform(6, 11)
        y = max(0, 4.4 - math.hypot(x + l / 2 - 8, z - 8) * .5)
        ang = r.choice((-45, -22.5, 0, 22.5, 45))
        o = [x + l / 2, y, z]
        m.box(x, y, z, x + l, y + 1.3, z + 1.3, 'bone', ('y', ang, o)).box(x - .8, y - .1, z - .5, x + .8, y + 1.6, z + 1.8, 'bone', ('y', ang, o)).box(x + l - .8, y - .1, z - .5, x + l + .8, y + 1.6, z + 1.8, 'bone', ('y', ang, o))
    # a horned skull on top
    m.box(5, 4.4, 5, 10.6, 9, 10.4, 'bone', ('y', 22.5)).box(6, 4, 1.6, 9.6, 6.8, 5.4, 'bone', ('y', 22.5, [7.8, 4, 7.7]))
    for x in (5.3, 8.8):
        m.box(x, 6.2, 4.7, x + 1.5, 7.8, 5.1, 'bark', ('y', 22.5, [7.8, 4, 7.7]))
    m.box(10.4, 7.6, 6.8, 15.4, 9.2, 8.4, 'bone', ('z', 22.5, [10.4, 7.6, 7.6])).box(.2, 7.6, 6.8, 5.2, 9.2, 8.4, 'bone', ('z', -22.5, [5.2, 7.6, 7.6]))
    # ribs stuck in the ground beside it
    for i, z in enumerate((1, 6, 11)):
        m.box(17, 0, z, 18.4, 9 - i, z + 1.4, 'bone', ('z', 22.5, [17.7, 0, z])).box(13.9, 8.2 - i, z, 15.1, 13 - i, z + 1.2, 'bone', ('z', 45, [14.5, 8.4 - i, z]))
    return m


def stakes(v):
    """A length of fence, its danger side north: stakes leaning out, lashed to a rail; every other one has a skull or ribs."""
    m, r = Model(), random.Random(30 + v)
    for i in range(4):
        x, h, t = i * 4 + 1 + r.random(), 12 + r.random() * 7, 2.3 + r.random() * .5
        o = [x + 1, 0, 9]
        lean = 22.5 if (i + v) % 3 else 0
        m.box(x, 0, 8 - t / 2, x + t, h, 8 + t / 2, 'bark', ('x', -lean, o)).box(x + .5, h, 8 - t / 2 + .5, x + t - .5, h + 2, 8 + t / 2 - .5, 'wood', ('x', -lean, o))
        m.box(x + .9, h + 2, 7.6, x + t - .9, h + 3.4, 8.4, 'wood', ('x', -lean, o))
    m.box(-1, 5, 8.6, 17, 6.6, 10, 'wood', ('z', (0, 0, 0, 0)[v]))
    for x in (2, 9.4):
        m.box(x, 4.4, 8, x + 2, 7.2, 10.6, 'rope')
    if v == 1:
        m.box(5.4, 12, 1.4, 10.6, 16.6, 6.4, 'bone').box(6.2, 11, -1.4, 9.8, 13.4, 1.6, 'bone')
        for x in (5.9, 8.7):
            m.box(x, 13.4, 1.1, x + 1.4, 15, 1.5, 'bark')
        m.box(10.6, 14.6, 3, 14, 16, 4.4, 'bone', ('z', 22.5, [10.6, 14.6, 3.7])).box(2, 14.6, 3, 5.4, 16, 4.4, 'bone', ('z', -22.5, [5.4, 14.6, 3.7]))
    if v == 2:
        for x in (4, 8, 12):
            m.box(x, 0, 10, x + 1.3, 11, 11.3, 'bone', ('x', 22.5, [x, 0, 10])).box(x, 9.8, 13.4, x + 1.1, 15, 14.5, 'bone', ('x', -22.5, [x, 10, 14]))
    if v == 3:
        m.box(2, 7, 7.7, 2.4, 11, 8, 'rope').box(12, 2.6, 10.2, 14, 4.4, 10.8, 'hide_grey', tint=0).box(12.2, 4.4, 10.4, 12.7, 6, 10.7, 'rope')
        m.box(5, .8, 10.2, 7.4, 4.6, 10.8, 'hide_grey', tint=1).box(6, 4.4, 10.4, 6.5, 6, 10.7, 'rope')
    return m


def slant(v):
    """The same fence across a corner, its danger side north-east, so the ring has no steps in it."""
    m, r = Model(), random.Random(50 + v)
    for i in range(5):
        c, h, t = i * 3.4 + .4 + r.random() * .8, 12 + r.random() * 7, 2.3 + r.random() * .5
        lean = ((i + v) % 3) and 22.5
        rot = ('x', -lean, [c, 0, c + 1]) if i % 2 else ('z', -lean, [c - 1, 0, c])
        for g, y0, y1, tex in ((0, 0, h, 'bark'), (.5, h, h + 2, 'wood'), (.9, h + 2, h + 3.4, 'wood')):
            m.box(c - t / 2 + g, y0, c - t / 2 + g, c + t / 2 - g, y1, c + t / 2 - g, tex, rot)
    at = [7, 5.8, 9]
    m.box(-4.6, 5, 8.3, 18.6, 6.6, 9.7, 'wood', ('y', -45, at))
    for x in (0, 11):
        m.box(x, 4.4, 7.8, x + 2, 7.2, 10.2, 'rope', ('y', -45, at))
    if v:
        o = [8, 12, 8]
        m.box(5.4, 12, 1.4, 10.6, 16.6, 6.4, 'bone', ('y', -45, o)).box(6.2, 11, -1.4, 9.8, 13.4, 1.6, 'bone', ('y', -45, o))
        for x in (5.9, 8.7):
            m.box(x, 13.4, 1.1, x + 1.4, 15, 1.5, 'bark', ('y', -45, o))
        m.box(10.6, 14.6, 3, 14, 16, 4.4, 'bone', ('y', -45, o)).box(2, 14.6, 3, 5.4, 16, 4.4, 'bone', ('y', -45, o))
    return m


def gate():
    """The right half of the gate, seen from outside (from north): a post, a great tusk bent over the way, a banner, bones."""
    m = Model()
    m.box(-1.6, 0, 4.4, 5.6, 5, 11.6, 'stone', ('y', 22.5)).box(-3, 0, 2, 2, 3, 6, 'stone_dark', ('y', -22.5)).box(3, 0, 9.4, 7.6, 3.4, 13, 'stone', ('y', 45))
    m.box(0, 0, 6, 4, 32, 10, 'bark', end='log_end')
    for y in (9, 19, 27):
        m.box(-.5, y, 5.5, 4.5, y + 2, 10.5, 'rope')
    # the tusk: four lengths, each leaning further in
    m.box(3.6, 12, 6.4, 6.8, 21, 9.6, 'bone').box(4.4, 20, 6.6, 7.4, 28, 9.4, 'bone', ('z', -22.5, [5.6, 20.6, 8]))
    m.box(7.6, 26.6, 6.9, 10, 32, 9.1, 'bone', ('z', -45, [8.6, 27, 8])).box(12, 29.6, 7.2, 18.5, 31.4, 8.8, 'bone').box(18, 30.4, 7.5, 21.6, 31.6, 8.5, 'bone')
    # a skull on the post's shoulder, and what hangs from the tusk
    m.box(-2, 29, 3, 3.6, 32, 7, 'bone')
    for x, l in ((13, 5), (16, 7), (19.4, 4)):
        m.box(x, 30 - l, 7.8, x + .5, 30, 8.2, 'rope').box(x - .5, 28 - l, 7.5, x + 1, 30.4 - l, 8.5, 'bone')
    # the banner, off an arm on the outer side
    m.box(-13, 26, 7.4, 1, 27.4, 8.6, 'wood')
    m.box(-12.4, 10, 7.9, -.4, 26.2, 8.1, 'cloth', tint=0, only=('north', 'south'), uv=[0, 0, 16, 16])
    return m


def drum():
    m = Model()
    m.box(1.6, 1, 1.6, 14.4, 12, 14.4, 'wood').box(1.6, 1, 1.6, 14.4, 12, 14.4, 'wood', ('y', 45))
    for a in (0, 45):
        m.box(.9, 9.8, .9, 15.1, 12.4, 15.1, 'hide_grey', ('y', a), tint=0).box(1.1, 1.2, 1.1, 14.9, 2.6, 14.9, 'rope', ('y', a)).box(1.5, 12.4, 1.5, 14.5, 12.9, 14.5, 'hide', ('y', a))
    for i in range(4):  # laces in a zigzag
        for s, (ax, rot) in enumerate((('x', 22.5), ('x', -22.5))):
            m.box(3 + i * 3, 2.6, 1.2, 3.5 + i * 3, 10, 1.6, 'rope', ('z', rot)).box(3 + i * 3, 2.6, 14.4, 3.5 + i * 3, 10, 14.8, 'rope', ('z', rot))
            m.box(1.2, 2.6, 3 + i * 3, 1.6, 10, 3.5 + i * 3, 'rope', ('x', rot)).box(14.4, 2.6, 3 + i * 3, 14.8, 10, 3.5 + i * 3, 'rope', ('x', rot))
    for x, z in ((1, 1), (13, 1), (1, 13), (13, 13)):
        m.box(x, 0, z, x + 2, 3, z + 2, 'bark')
    m.box(5, 13, 6, 13, 13.9, 6.9, 'bone', ('y', 22.5)).box(4, 13, 9, 12, 13.9, 9.9, 'bone', ('y', -22.5)).box(11.8, 12.8, 5.6, 14, 14.4, 7.2, 'fur', ('y', 22.5, [9, 13, 6.4]))
    return m


def spear_stand():
    m = Model()
    frame(m, 0, 16, 14)
    for i, (x, ang) in enumerate(((2, -22.5), (5.6, 0), (9, 0), (12.6, 22.5))):
        o = [x + .6, 12, 6]
        m.box(x, 0, 5.6, x + 1.1, 25 - i % 2, 6.7, 'wood', ('x', 0, o))
        m.box(x - .5, 24.6 - i % 2, 5.7, x + 1.6, 28 - i % 2, 6.6, 'stone').box(x + .1, 28 - i % 2, 5.8, x + 1, 30.4 - i % 2, 6.5, 'stone').box(x - .2, 23 - i % 2, 5.4, x + 1.3, 24.8 - i % 2, 6.9, 'rope')
        m.box(x + 1.1, 19, 6, x + 1.4, 23, 6.6, 'hide_grey', ('z', 22.5), tint=i % 2)
    # a round shield against the frame
    for a in (0, 45):
        m.box(3.4, 1, 3, 12.6, 10.2, 4, 'hide_grey', ('z', a), tint=0)
    m.box(6, 3.6, 2.4, 10, 7.6, 3, 'bone', ('z', 45))
    return m


def dummy():
    """A straw figure to train on: a beast's shape on a post, much stabbed."""
    m = Model()
    m.box(7, 0, 7, 9, 26, 9, 'bark').box(4, 0, 7.2, 12, 1.6, 8.8, 'bark').box(7.2, 0, 4, 8.8, 1.6, 12, 'bark')
    m.box(-3, 16.4, 7.2, 19, 18, 8.8, 'wood', ('z', 22.5, [8, 17, 8]))
    m.box(4, 8, 4.6, 12, 19, 11.4, 'straw').box(3.6, 11, 4.2, 12.4, 12.4, 11.8, 'rope').box(3.6, 16, 4.2, 12.4, 17.4, 11.8, 'rope')
    m.box(5, 19, 4, 11, 25, 10.6, 'straw').box(4.6, 19, 3.6, 11.4, 20, 11, 'rope')
    m.box(6, 21.6, 3.7, 7.4, 23, 4, 'bark').box(8.8, 21.6, 3.7, 10.2, 23, 4, 'bark')
    m.box(10.6, 24, 6.4, 15.4, 25.4, 7.8, 'bone', ('z', 45, [10.6, 24, 7])).box(.6, 24, 6.4, 5.4, 25.4, 7.8, 'bone', ('z', -45, [5.4, 24, 7]))
    m.box(4.6, 8.4, 4.2, 11.4, 15.4, 4.5, 'hide_grey', tint=1, only=('north',))
    m.box(9, 13, -7, 9.9, 13.9, 6, 'wood', ('x', 22.5, [9.4, 13.4, 5])).box(8.8, 13, -8, 10.1, 13.9, -5, 'leaves', ('x', 22.5, [9.4, 13.4, 5]))
    return m


def stump():
    m = Model()
    for a in (0, 45):
        m.box(3, 0, 3, 13, 6.4, 13, 'bark', ('y', a)).box(3.2, 6.4, 3.2, 12.8, 6.5, 12.8, 'log_end', ('y', a), only=('up',), uv=[0, 0, 16, 16])
    m.box(-1.4, 0, 6, 4, 2.6, 9, 'bark', ('z', 22.5, [4, 0, 8])).box(12, 0, 4, 17, 2.4, 7, 'bark', ('z', -22.5, [12, 0, 6])).box(7, 0, 12, 10, 2.4, 17, 'bark', ('x', 22.5, [8, 0, 12]))
    m.box(4, 6.4, 8, 5.4, 9, 12, 'wood', ('x', 22.5)).box(-2, 0, 13, 3, .6, 15, 'wood', ('y', 22.5)).box(13, 0, 12, 17, .6, 14, 'wood', ('y', -45)).box(2, 0, -2, 6, .6, 0, 'wood', ('y', -22.5))
    return m


# ---- the heads of the pole ----------------------------------------------------------------------------------------------
def eyes(m, z, x, y, s=2.4, up=0):
    """A pair of lit eyes, sunk in dark sockets."""
    for c in (8 - x, 8 + x):
        m.box(c - s / 2 - .7, y - .7, z - .3, c + s / 2 + .7, y + s + .7, z + .4, 'bark')
        m.box(c - s / 2, y, z - .7, c + s / 2, y + s, z, 'glow', tint=1, glow=True)


def head(n):
    """One rival's carved head, a block high, its face on two sides: paint (tint 0) in that rival's colour."""
    m = Model()
    m.box(2.2, 0, 2.2, 13.8, 16, 13.8, 'primordia:block/totem_side')
    m.box(1.4, 0, 1.4, 14.6, 1.6, 14.6, 'rope')
    s = len(m.els)
    P = 'paint_grey'
    if n == 0:  # the bird: a hooked beak and spread wings
        eyes(m, 1.6, 3.4, 9, 2.6)
        m.box(2, 12, .6, 14, 14.6, 3, P, tint=0).box(3, 14.4, 1.4, 13, 15.6, 3, P, tint=0)
        m.box(6, 6, -3.4, 10, 10.4, 2.4, 'bone').box(6.4, 4, -4.6, 9.6, 8.6, -2.4, 'bone', ('x', 22.5)).box(7, 2.4, -4.4, 9, 5, -3, 'bone')
        m.box(3, 2.4, 1.6, 13, 5, 2.4, P, tint=0)
        for i in range(4):  # feathers, each lower one shorter
            y, l = 11.6 - i * 2.7, 11 - i * 2.3
            m.box(13.4, y, 6.6 - i * .2, 13.4 + l, y + 2.5, 8.4 - i * .2, P if i % 2 == 0 else 'wood', ('z', 22.5, [13.6, y, 7.6]), tint=0 if i % 2 == 0 else None)
    elif n == 1:  # the boar: a snout, tusks and bristles
        eyes(m, 1.6, 3.6, 10, 2)
        m.box(2, 12.6, .4, 14, 15, 3, 'wood', ('x', 0)).box(4.4, 3, -3.2, 11.6, 9, 2.4, P, tint=0).box(5, 4, -4, 11, 8, -3, 'wood')
        for x in (6, 8.8):
            m.box(x, 5.4, -4.2, x + 1.2, 7, -3.9, 'bark')
        for x, a in ((2.6, 22.5), (11.6, -22.5)):
            m.box(x, 2.6, -2.6, x + 1.8, 8.6, -.8, 'bone', ('z', a, [x + .9, 3, -1.7]))
        m.box(13, 11, 5, 17.4, 15.6, 9, P, ('z', -22.5), tint=0)
        for x in (4, 6.6, 9.2):
            m.box(x, 14, 1, x + 1.6, 16, 3, 'fur')
        m.box(1.8, 2, 1.6, 4.4, 9.6, 2.4, P, tint=0).box(11.6, 2, 1.6, 14.2, 9.6, 2.4, P, tint=0)
    elif n == 2:  # the ram: curled horns
        eyes(m, 1.6, 3.2, 8.6, 2.2)
        m.box(5.4, 2.4, -1.8, 10.6, 11.6, 2.4, P, tint=0).box(6, 1.8, -2.6, 10, 4.6, -.6, 'wood').box(3, 11.6, .6, 13, 14.4, 3, 'fur')
        m.box(12, 11, 4.6, 19.4, 14.6, 8.4, 'bone', ('z', 0)).box(17.4, 5, 4.4, 20.8, 14, 8.2, 'bone').box(14.6, 4, 3.6, 19.6, 7, 7, 'bone').box(14, 5, 2.4, 16.4, 9.4, 5, 'bone')
        m.box(2, 3, 1.6, 4.6, 6, 2.4, P, tint=0).box(11.4, 3, 1.6, 14, 6, 2.4, P, tint=0)
    elif n == 3:  # the frog: great eyes above, a wide mouth with its tongue out
        for c in (4.2, 11.8):
            m.box(c - 2.8, 9.4, -.4, c + 2.8, 15.4, 3.4, P, tint=0).box(c - 1.7, 10.6, -.9, c + 1.7, 14, -.3, 'glow', tint=1, glow=True).box(c - .6, 10.8, -1.2, c + .6, 13.8, -.8, 'bark')
        m.box(1, 6.6, .4, 15, 8.4, 3, P, tint=0).box(1, 2, .4, 15, 3.8, 3, P, tint=0).box(2, 3.8, 1.4, 14, 6.6, 2.4, 'bark')
        for i in range(6):
            m.box(2.4 + i * 2, 5.2, .9, 3.6 + i * 2, 6.8, 1.7, 'bone')
        m.box(6, 3, -2, 10, 4, 2, 'meat').box(6, .6, -2.8, 10, 3.6, -1.8, 'meat')
        m.box(13.4, 2, 5, 16, 9, 11, P, tint=0)
    else:  # the sun beast, the last and greatest: a crown of rays and a ring of teeth
        eyes(m, 1.4, 3.6, 9, 3)
        m.box(6.8, 6, -.6, 9.2, 13.6, 2.4, P, tint=0).box(2, 13, .4, 14, 15, 3, P, tint=0)
        m.box(2.6, 1.8, 1, 13.4, 6.4, 2.4, 'bark')
        for i in range(5):
            m.box(3.2 + i * 2, 4.4, .2, 4.6 + i * 2, 6.6, 1.4, 'bone')
            if i % 4:
                m.box(3.2 + i * 2, 1.6, .2, 4.6 + i * 2, 3.4, 1.4, 'bone')
        for y, a in ((12, 45), (8, 22.5), (4, 0)):
            m.box(13.4, y, 6.8, 21.4, y + 2, 9.2, 'bone' if a == 22.5 else P, ('z', a, [13.6, y + 1, 8]), tint=None if a == 22.5 else 0)
        m.box(2, 14, 5, 5, 16, 11, 'bone')
    m.twin(s)
    return m


def crest(y=0):
    """What stands on top of the pole: a fan of long feathers in the tribe's colours, over a bound cap."""
    m = Model()
    m.box(3.4, y, 3.4, 12.6, y + 1.6, 12.6, 'rope').box(4.6, y + 1.4, 4.6, 11.4, y + 3, 11.4, 'bone')
    for i, (x, ang, h) in enumerate(((2.6, 45, 11), (4.6, 22.5, 12), (6.9, 0, 13), (9.2, -22.5, 12), (11.2, -45, 11))):
        o = [8, y + 1, 8]
        m.box(6.8, y + 2, 7.6, 9.2, y + 2 + h, 8.4, 'hide_grey', ('z', ang, o), tint=3 if i % 2 == 0 else 4)
        m.box(7.6, y + 1, 7.4, 8.4, y + 2.6 + h, 8.6, 'bone', ('z', ang, o))
    return m


def raid_torch():
    """The torch raiders carry at night, held like a spear."""
    im = Image.new('RGBA', (16, 16))
    for i in range(1, 10):
        im.putpixel((i, 16 - i), (74, 50, 33, 255))
        im.putpixel((i + 1, 16 - i), (118, 82, 51, 255))
    for x, y in ((9, 7), (10, 7), (8, 8), (10, 6), (9, 6), (11, 6)):
        im.putpixel((x, y), (196, 164, 116, 255) if (x + y) % 2 else (150, 118, 78, 255))
    flame = ['...r..', '..rO.r', '.rOYO.', 'rOYWYr', 'rYWWYr', '.OYYO.']
    tones = {'r': (214, 74, 28), 'O': (244, 134, 36), 'Y': (255, 205, 84), 'W': (255, 246, 200)}
    for y, row in enumerate(flame):
        for x, c in enumerate(row):
            if c != '.':
                im.putpixel((10 + x, y), tones[c] + (255,))
    im.save(f'{OUT}/textures/item/raid_torch.png')
    put_json('models/item/raid_torch.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': 'primordia:item/raid_torch'}})


def main():
    materials()
    paint('glow', lambda x, y: (255, 255, 255))
    ground()
    names = {}
    for high in (False, True):
        firepit(high).write('firepit_high' if high else 'firepit_low', 'stone')
    out = firepit(False)
    out.els = [e for e in out.els if e['faces'] and not any(f['texture'] in ('#campfire_fire', '#embers') for f in e['faces'].values())]
    out.write('firepit_out', 'stone')
    put_json('blockstates/firepit.json', {'multipart': [
        {'when': {'lit': 'false'}, 'apply': {'model': T + 'firepit_out'}},
        {'when': {'lit': 'true', 'high': 'false'}, 'apply': {'model': T + 'firepit_low'}},
        {'when': {'lit': 'true', 'high': 'true'}, 'apply': {'model': T + 'firepit_high'}}]})
    facing = {'north': 0, 'east': 90, 'south': 180, 'west': 270}

    def turned(model, y):
        return {'model': T + model, **({'y': y} if y else {})}
    for h in (0, 1):
        for b in (0, 1):
            torch(h, b).write(f'torch{"_hooded" if h else ""}{"_bright" if b else ""}')
    put_json('blockstates/camp_torch.json', {'variants': {f'bright={str(bool(b)).lower()},hooded={str(bool(h)).lower()}': turned(f'torch{"_hooded" if h else ""}{"_bright" if b else ""}', 0) for b in (0, 1) for h in (0, 1)}})
    seat(0).write('log_seat_0')
    seat(1).write('log_seat_1')
    for v in range(4):
        stakes(v).write(f'stake_fence_{v}')
    for v in range(2):
        slant(v).write(f'stake_fence_{4 + v}')
    for block, n in (('log_seat', 2), ('stake_fence', 6)):
        put_json(f'blockstates/{block}.json', {'variants': {f'facing={f},look={v}': turned(f'{block}_{v}', y) for f, y in facing.items() for v in range(n)}})
    for f in range(4):
        basket(f).write(f'food_basket_{f}', 'wicker')
    put_json('blockstates/food_basket.json', {'variants': {f'facing={d},fill={f}': turned(f'food_basket_{f}', y) for d, y in facing.items() for f in range(4)}})
    g = gate()
    g.write('camp_gate_right')
    g.mirrored().write('camp_gate_left')
    put_json('blockstates/camp_gate.json', {'variants': {f'facing={d},left={str(l).lower()}': turned('camp_gate_' + ('left' if l else 'right'), y) for d, y in facing.items() for l in (True, False)}})
    for name, fn, part in (('hide_rack', hide_rack, 'hide'), ('food_rack', food_rack, 'wood'), ('wood_pile', wood_pile, 'bark'), ('bone_pile', bone_pile, 'bone'),
                           ('camp_drum', drum, 'wood'), ('spear_stand', spear_stand, 'wood'), ('training_dummy', dummy, 'straw'), ('camp_stump', stump, 'bark')):
        fn().write(name, part)
        put_json(f'blockstates/{name}.json', {'variants': {f'facing={d}': turned(name, y) for d, y in facing.items()}})
    parts = []
    # One head for each kind of rival (core/tribe/RivalKind), in their order.
    for i, (kind, n) in enumerate((('hungry', 3), ('proud', 2), ('musical', 0), ('frightened', 4), ('warlike', 1))):
        head(n).write(f'totem_head_{kind}')
        parts.append({'when': {'carving': str(i)}, 'apply': {'model': T + f'totem_head_{kind}'}})
    crest(16).write('totem_crest')
    parts.append({'when': {'top': 'true'}, 'apply': {'model': T + 'totem_crest'}})
    put_json('blockstates/totem_head.json', {'multipart': parts})
    raid_torch()


if __name__ == '__main__':
    main()
