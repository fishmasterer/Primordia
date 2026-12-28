"""The tribe camp's own blocks: worn ground, the stone firepit, the carved heads of the Totem pole and the sculpted things
of a camp (torches, racks, baskets, fence, gate...). Writes textures, block models and blockstates.
Run from the project's root: python3 tools/art/make_camp.py

It has to look like Minecraft (Sky, 27 Dec 2026): boxes square to the grid and whole pixels in size, few of them, with the
detail painted in textures of 16 pixels to the block. Nothing leans. Only flames and feathers are crossed sheets, as in the
game. A model may reach one block past its own on every side (-16 to 32).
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
MUD = [rgb(c) for c in ('2b2728', '353032', '403a3c', '4c4546')]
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
    paint('wood', grain(WOOD, 5, 'x', knots=2))
    r = random.Random(8)
    # the sawn end of a log: rings inside a rim of bark
    paint('log_end', lambda x, y: BARK[1 + (x + y) % 2] if max(abs(x - 7.5), abs(y - 7.5)) > 7 else WOOD[1 + (int(math.hypot(x - 7.5, y - 7.5) * 1.1) % 2) * 2])
    paint('bone', lambda x, y, n=noise(12), s=speck(BONE, 12): BONE[0] if (x * 5 + y * 3) % 23 == 0 else ramp(BONE, .35 + n(x, y) * .75))
    paint('hide', speck(HIDE, 21, 8, .22))
    paint('fur', lambda x, y, n=noise(31): ramp([rgb(c) for c in ('4a3524', '654a32', '7e6044', '94755a')], .5 * n(x, y) + .5 * ((x * 7 + (y // 3) * 5) % 9) / 9))
    paint('stone', speck(STONE, 41, 4, .3))
    paint('stone_dark', speck([mix(c, (30, 24, 20), .45) for c in STONE], 42, 4, .3))
    paint('rope', lambda x, y: ROPE[(x + y) % 4 if (x + y) % 4 < 3 else 1])
    paint('straw', grain(STRAW, 51))
    paint('wicker', lambda x, y: ROPE[(3 if (x // 2 + y // 2) % 2 else 1) - (1 if (x % 2 and (x // 2 + y // 2) % 2 == 0) or (y % 2 and (x // 2 + y // 2) % 2) else 0)])
    paint('meat', speck([rgb(c) for c in ('6b2a1f', '8a3a28', 'a14c33', 'c98a6a')], 61, 4, .35))
    paint('food', lambda x, y, r=random.Random(9), g={}: g.setdefault((x // 3, y // 3), [rgb(c) for c in ('b8322a', 'd9a441', '8aa63a', 'c86b2c', '7d3b5e')][r.randrange(5)]) if (x % 3, y % 3) != (2, 2) else rgb('5a3a22'))
    paint('paint_grey', lambda x, y, f=grain(GREY, 71): f(x, y))
    paint('pole', grain(WOOD, 5))
    paint('pole_end', lambda x, y: BARK[1 + (x + y) % 2] if max(abs(x - 7.5), abs(y - 7.5)) > 7 else WOOD[1 + (int(math.hypot(x - 7.5, y - 7.5) * 1.1) % 2) * 2])
    paint('cloth_plain', speck([rgb(c) for c in ('b4b4b4', 'c8c8c8', 'dadada', 'ececec')], 23, 4, .5))
    def palisade(name, cols, seed=33):
        f = grain([rgb(c) for c in cols], seed)
        paint(name, lambda x, y: ROPE[(x + y) % 3 + 1] if y in (5, 6, 12) else mix(f(x, y), (0, 0, 0), .35) if x % 4 == 0 else f(x, y))
    palisade('palisade', ('493320', '59412a', '694e33', '7a5d3e'))
    for land, kit in LANDS.items():
        palisade('palisade_' + land, kit[-1])
    split_logs()
    paint('flame', lambda x, y: rgb('ffe07a') if y > 12 else rgb('ffa733') if (x + y) % 3 else rgb('ffe9a8'))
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

    return r


# ---- the wood pile ------------------------------------------------------------------------------------------------------
# Every log of a full pile as it is seen from its front: where its end lies (x, y, w, h, in pixels from the lower left), how it was
# split (o round, u and n halves with the flat side up and down, q a quarter), and the z its two ends reach. The first course lies
# on two poles.
PILE = ((0, 2, 5, 5, 'o', 1, 15), (5, 2, 6, 4, 'n', 0, 15), (11, 2, 5, 5, 'q', 1, 16),
        (5, 6, 6, 4, 'u', 1, 16), (1, 7, 4, 4, 'o', 0, 15), (11, 7, 5, 5, 'o', 0, 15),
        (0, 11, 4, 4, 'q', 1, 14), (4, 10, 6, 5, 'o', 1, 15), (10, 12, 5, 3, 'n', 1, 15))
# The trees whose wood each land burns: bark, and split wood, each from dark to light.
TREES = {'oak': (('2e2013', '4e3822', '5f452b'), ('7a5a36', 'a8854f', 'c4a268')), 'spruce': (('1f150b', '33230f', '453016'), ('5a4122', '7f5f36', '9a7748')),
         'acacia': (('4a473f', '625d53', '787266'), ('8a4522', 'b35f33', 'd0804f')), 'mangrove': (('3a2a20', '544030', '6b5340'), ('5a2422', '7d3a36', '9c544c')),
         'jungle': (('3d3216', '55451f', '6b5a2c'), ('86603f', 'aa7e57', 'c79c74')), 'crimson': (('3a1626', '5a2338', '7d3048'), ('5a2c40', '7e3f58', 'a05874')),
         'warped': (('17343c', '2a5058', '35706c'), ('205650', '2f7f76', '4aa79b'))}
BURNS = {'taiga': 'spruce', 'desert': 'acacia', 'savanna': 'acacia', 'snow': 'spruce', 'swamp': 'mangrove', 'jungle': 'jungle', 'nether_wastes': 'crimson',
         'crimson_forest': 'crimson', 'warped_forest': 'warped', 'soul_sand_valley': 'warped', 'basalt_deltas': 'crimson'}


def log_end(w, h, cut, x, y):
    """0 to 2 for bark and 3 to 5 for wood, of the pixel {@code x, y} (from the lower left) of a split log's end."""
    side, foot, top = x in (0, w - 1), y == 0, y == h - 1
    corner = side and (foot or top)
    if cut == 'o':
        if side or foot or top:
            return 0 if corner else 2 if top else 1
        return 3 if abs(x - (w - 1) / 2) < 1 and abs(y - (h - 1) / 2) < 1 else 5 if y == h - 2 else 4
    if cut == 'q':  # bark on two sides, split on the other two
        return (0 if foot and x == w - 1 else 1) if foot or x == w - 1 else 3 if x + (h - 1 - y) == 3 and x and not top else 5 if top or x == 0 else 4
    flat = h - 1 if cut == 'u' else 0
    if y == flat:
        return 5 if cut == 'u' else 4
    if side or y == h - 1 - flat:
        return 0 if corner else 2 if top else 1
    return 3 if abs(x - (w - 1) / 2) < 1 and abs(y - flat) == 1 else 5


def split_logs():
    for tree, (bark, wood) in TREES.items():
        cols = [rgb(c) for c in bark + wood]
        ends = {}
        for x0, y0, w, h, cut, _, _ in PILE:
            for x in range(w):
                for y in range(h):
                    ends[x0 + x, 15 - y0 - y] = cols[log_end(w, h, cut, x, y)]
        name = '' if tree == 'oak' else '_' + tree
        paint('pile_front' + name, lambda x, y: ends.get((x, y), cols[1]))
        paint('pile_back' + name, lambda x, y: ends.get((15 - x, y), cols[1]))
        # The sawn ends of a camp's seats (half a log, flat side up) and stumps, each with its own rim of bark.
        paint('seat_end' + name, lambda x, y: cols[1] if x in (4, 11) or y == 15 else cols[0] if y == 14 and x in (5, 10) else cols[3] if y == 8 and x in (7, 8) else cols[4 + int(max(abs(x - 7.5), y - 7.5)) % 2])
        paint('stump_end' + name, lambda x, y: cols[1 + (x + y) % 2] if max(abs(x - 7.5), abs(y - 7.5)) > 5 else cols[3] if x in (7, 8) and y in (7, 8) else cols[4 + int(max(abs(x - 7.5), abs(y - 7.5))) % 2])
        paint('pile_bark' + name, grain(cols[:3], 3))
        paint('pile_split' + name, grain(cols[3:], 5))


# ---- ground -----------------------------------------------------------------------------------------------------------
def ground():
    """Bare ground, and the same with ragged holes through which the untouched ground shows."""
    for soil, cols in (('earth', EARTH), ('sand', SAND), ('red_sand', RED), ('mud', MUD)):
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
            'sand': ('sand', 'minecraft:block/sand', 'minecraft:block/sand', False), 'red_sand': ('red_sand', 'minecraft:block/red_sand', 'minecraft:block/red_sand', False), 'mud': ('mud', 'minecraft:block/mud', 'minecraft:block/mud', False)}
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
    """Boxes square to the grid and whole pixels in size, each showing the pixels of its texture that lie where it lies,
    as the game's own fences, stairs and campfires do. Only flat sheets (flames, feathers) may be crossed."""

    def __init__(self):
        self.els, self.tex = [], {}

    def t(self, name):
        key = name.split('/')[-1]
        self.tex[key] = name if ':' in name else T + name
        return '#' + key

    def box(self, x0, y0, z0, x1, y1, z1, tex, end=None, tint=None, glow=False, only=None, along=None):
        """{@code end}: the texture of its two ends, along the axis {@code along} (its longest, if not said)."""
        a, b = (x0, y0, z0), (x1, y1, z1)
        assert all(isinstance(c, int) and -16 <= c <= 32 for c in a + b) and all(a[i] < b[i] for i in range(3)), (a, b)
        size = [b[i] - a[i] for i in range(3)]
        long = 'xyz'.index(along) if along else size.index(max(size))
        spans = {'north': (16 - x1, 16 - y1, size[0], size[1], 2), 'south': (x0, 16 - y1, size[0], size[1], 2), 'west': (z0, 16 - y1, size[2], size[1], 0),
                 'east': (16 - z1, 16 - y1, size[2], size[1], 0), 'up': (x0, z0, size[0], size[2], 1), 'down': (x0, 16 - z1, size[0], size[2], 1)}
        edge = {'north': (2, 0, a), 'south': (2, 16, b), 'west': (0, 0, a), 'east': (0, 16, b), 'up': (1, 16, b), 'down': (1, 0, a)}
        faces = {}
        for f, (u, v, w, h, ax) in spans.items():
            if only and f not in only:
                continue
            capped = end and ax == long
            face = {'texture': self.t(end if capped else tex)}
            turn = not capped and tex in GRAINED and (long == 0 and ax != 0 or long == 2 and ax == 0)  # grain runs with the box
            if turn:
                u, v, w, h = v, u, h, w
            w, h = min(16, w), min(16, h)
            u, v = min(u % 16, 16 - w), min(v % 16, 16 - h)
            face['uv'] = [u, v, u + w, v + h]
            if turn:
                face['rotation'] = 90
            i, at, c = edge[f]
            if c[i] == at:
                face['cullface'] = f
            if tint is not None:
                face['tintindex'] = tint
            if glow:
                face['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
            faces[f] = face
        self.els.append({'from': list(a), 'to': list(b), 'faces': faces, **({'shade': False} if glow else {})})
        return self

    def sheet(self, z, tex, x=0, y=0, tint=None):
        """A flat picture, a block wide and high, seen from both sides."""
        self.els.append({'from': [x, y, z], 'to': [x + 16, y + 16, z], 'faces': {f: {'texture': self.t(tex), 'uv': [0, 0, 16, 16], **({'tintindex': tint} if tint is not None else {})} for f in ('north', 'south')}})
        return self

    def picture(self, z, name, x=0, y=0):
        """A picture of {@link #art} with its painted parts."""
        for part, tint in PARTS[name]:
            self.sheet(z, name + part, x, y, tint)
        return self

    def cross(self, y, tex, tint=None, glow=False):
        """Two crossed sheets, as a sapling or a campfire's flame has."""
        for ang in (45, -45):
            face = {'texture': self.t(tex), 'uv': [0, 0, 16, 16], **({'tintindex': tint} if tint is not None else {}), **({'neoforge_data': {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}} if glow else {})}
            self.els.append({'from': [.8, y, 8], 'to': [15.2, y + 16, 8], 'shade': False, 'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': ang, 'rescale': True},
                             'faces': {'north': face, 'south': face}})
        return self

    def carved(self, name, sides='north', at=(0, 0, 0, 16, 16, 16)):
        """The painted parts of a picture laid on a box's sides."""
        for part, tint in PARTS[name]:
            self.box(*at, name + part, tint=tint, only=sides.split(), glow=part == '_e')
        return self

    def twin(self, start):
        """Everything since element {@code start} again, turned half round: a face for both sides of a pole."""
        opposite = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'up', 'down': 'down'}
        for e in self.els[start:]:
            a, b = e['from'], e['to']
            faces = {opposite[f]: {**v, **({'cullface': opposite[v['cullface']]} if 'cullface' in v else {})} for f, v in e['faces'].items()}
            self.els.append({**e, 'from': [16 - b[0], a[1], 16 - b[2]], 'to': [16 - a[0], b[1], 16 - a[2]], 'faces': faces})

    def write(self, name, particle='bark'):
        MODELS[name] = {'particle': T + particle, **self.tex}
        put_json(f'models/block/camp/{name}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': True,
                                                    'textures': {'particle': T + particle, **dict(sorted(self.tex.items()))}, 'elements': self.els})


GRAINED = ('bark', 'bark_roof', 'straw', 'pile_bark', 'pile_split')
PARTS, MODELS = {}, {}

# ---- the land's own materials ---------------------------------------------------------------------------------------------
# What each land builds with instead of what a camp on the plains does: the same lands, by the same names, as the rivals'
# camps (core/tribe/CampPlan). Its logs, planks and log ends; its stone; what the four kinds of roof are laid with (thatch,
# moss, hide, bark); what walls are made of; and four tones for the stakes of its fence.
M = 'minecraft:block/'
LANDS = {
    'taiga': (M + 'spruce_log', M + 'spruce_planks', M + 'spruce_log_top', M + 'mossy_cobblestone', ('thatch_dark', M + 'moss_block', None, M + 'dark_oak_log'), None, ('3a2712', '4b351a', '5c4322', '6f532d')),
    'desert': (M + 'cut_sandstone', M + 'acacia_planks', M + 'sandstone_top', M + 'sandstone_bottom', (M + 'mud_bricks', M + 'sandstone_top', None, M + 'packed_mud'), M + 'packed_mud', ('b39c69', 'c5b07a', 'd4c190', 'e0d0a4')),
    'savanna': (M + 'acacia_log', M + 'acacia_planks', M + 'acacia_log_top', M + 'terracotta', ('thatch', M + 'mud_bricks', None, M + 'stripped_acacia_log'), M + 'packed_mud', ('5a564e', '6b665c', '7d776b', '8f887a')),
    'snow': (M + 'spruce_log', M + 'spruce_planks', M + 'spruce_log_top', M + 'packed_ice', (M + 'snow', M + 'packed_ice', 'hide_pale', M + 'snow'), 'hide_pale', ('3a2712', '4b351a', '5c4322', '6f532d')),
    'swamp': (M + 'mangrove_log', M + 'mangrove_planks', M + 'mangrove_log_top', M + 'mossy_cobblestone', (M + 'muddy_mangrove_roots_side', M + 'moss_block', None, M + 'mud_bricks'), M + 'mangrove_planks', ('4a3426', '5a4030', '6b4c3a', '7a5a45')),
    'jungle': (M + 'jungle_log', M + 'jungle_planks', M + 'jungle_log_top', M + 'mossy_cobblestone', (M + 'bamboo_planks', M + 'moss_block', None, M + 'stripped_jungle_log'), M + 'bamboo_block', ('5f7a26', '76932f', '8ea83c', 'a8bf55')),
    'nether_wastes': (M + 'polished_basalt_side', M + 'nether_bricks', M + 'polished_basalt_top', M + 'blackstone', (M + 'brown_mushroom_block', M + 'netherrack', None, M + 'nether_bricks'), None, ('2a1417', '3a1c20', '4a262a', '5a3236')),
    'crimson_forest': (M + 'crimson_stem', M + 'crimson_planks', M + 'crimson_stem_top', M + 'blackstone', (M + 'nether_wart_block', M + 'crimson_planks', None, M + 'stripped_crimson_stem'), None, ('4b2130', '5f2c3f', '73384e', '88455e')),
    'warped_forest': (M + 'warped_stem', M + 'warped_planks', M + 'warped_stem_top', M + 'blackstone', (M + 'warped_wart_block', M + 'warped_planks', None, M + 'stripped_warped_stem'), None, ('1f4a4a', '2a5f5d', '367471', '438a85')),
    'soul_sand_valley': (M + 'bone_block_side', M + 'polished_blackstone_bricks', M + 'bone_block_top', M + 'blackstone', (M + 'soul_soil', M + 'bone_block_side', None, M + 'soul_sand'), None, ('b3a583', 'c8bc9a', 'dccfb0', 'eee4c8')),
    'basalt_deltas': (M + 'basalt_side', M + 'polished_blackstone_bricks', M + 'basalt_top', M + 'blackstone', (M + 'blackstone', M + 'smooth_basalt', None, M + 'polished_blackstone'), None, ('3a3a40', '49494f', '58585e', '6a6a70'))}


def landed(land):
    """The textures of the plains' models and what stands for each in this land."""
    log, planks, end, stone, roofs, wall, _ = LANDS[land]
    own = lambda t: t if ':' in t else T + t
    out = {T + 'bark': log, T + 'wood': planks, T + 'log_end': end, 'minecraft:block/cobblestone': stone, T + 'palisade': T + 'palisade_' + land}
    for name, tex in zip(('thatch', 'moss', 'hide_roof', 'bark_roof'), roofs):
        out[T + name] = own(tex) if tex else T + name
    if wall:
        out[T + 'wall'] = own(wall)
    for part in ('front', 'back', 'bark', 'split'):
        out[f'{T}pile_{part}'] = f'{T}pile_{part}_{BURNS[land]}'
    for part in ('seat_end', 'stump_end'):  # where its logs are not of wood, their ends are the block's own
        out[T + part] = f'{T}{part}_{BURNS[land]}' if BURNS[land] in log else end
    return out


def states(path, variants):
    """A block state file. Where a land's materials change a model, each land has its own: the same boxes, other textures."""
    out = {}
    for key, v in variants.items():
        name = v['model'].removeprefix(T)
        if not set(MODELS.get(name, {}).values()) & set(landed('taiga')):
            out[key] = v
            continue
        for land in ('plains', *LANDS):
            out[(key + ',' if key else '') + 'land=' + land] = {**v, 'model': T + own_model(name, land)}
    put_json(f'blockstates/{path}.json', {'variants': out})


def own_model(name, land):
    change = {} if land == 'plains' else {k: landed(land)[t] for k, t in MODELS[name].items() if landed(land).get(t, t) != t}
    if not change:
        return name
    put_json(f'models/block/camp/{land}/{name}.json', {'parent': T + name, 'textures': change})
    return f'{land}/{name}'
INK = {'k': rgb('2a1d12'), 'K': rgb('4a3521'), 'w': rgb('efe6cc'), 'W': rgb('c9bb95'), 'r': rgb('9c3a2a'), 'R': rgb('c4553a'), 'g': rgb('55752f'), 'G': rgb('86a84a'), 's': rgb('6b6964'), 'S': rgb('a3a099'),
       'f': rgb('5c7f8c'), 'F': rgb('9cbcc0'), 'h': rgb('8a6240'), 'H': rgb('b98d62'), 'y': rgb('a08449'), 'Y': rgb('d8bf7f'), 'o': rgb('d2521a'), 'O': rgb('ffa733'), 'm': rgb('7a5a36'), 'M': rgb('a8854f')}
PAINT = {'a': ('_a', 0, 225), 'A': ('_a', 0, 175), 'b': ('_b', 1, 225), 'B': ('_b', 1, 175), 'e': ('_e', 1, 255)}


def art(name, rows, half=True):
    """A picture of 16 by 16 pixels from its rows. {@code half}: the rows are its left half. a A b B are the tribe's two
    colours, e a lit eye; a dot or a space shows what lies under it."""
    rows = [r + r[::-1] if half else r for r in rows]
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (name, [len(r) for r in rows])
    r = random.Random(name)
    layers = {'': Image.new('RGBA', (16, 16))}
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in ' .':
                continue
            if c in PAINT:
                part, _, v = PAINT[c]
                v = min(255, v + r.randrange(-9, 10)) if c != 'e' else 255
                layers.setdefault(part, Image.new('RGBA', (16, 16))).putpixel((x, y), (v, v, v, 255))
            else:
                d = r.randrange(-6, 7)
                layers[''].putpixel((x, y), tuple(max(0, min(255, k + d)) for k in INK[c]) + (255,))
    tints = {p: t for p, t, _ in PAINT.values()}
    PARTS[name] = [(p, tints.get(p)) for p in layers]
    for p, im in layers.items():
        save(name + p, im)


def pictures():
    # The faces of the pole, one for each kind of rival: their left halves.
    art('face_bird', ['aaaaaaaa', 'aAAAAAAa', 'a.....Aa', '........', '.kkkk...', '.keek...', '.keek...', '.kkkk..k', '......kk', '......kk', '.......k', 'A.......', 'aA......', 'aaA.....', 'Aaaa....', 'kAAAAaaa'])
    art('face_boar', ['KkKkKkKk', 'aaKaaKaa', 'aaaaaaaa', 'AAAAAaaa', '.....AAa', '.kkkk...', '.keek...', '.kkkk...', '.....aaa', '.....aaa', '.w...akk', '.w...akk', '.ww..aaa', '..ww.AAA', '...kkkkk', 'AAAAAAAA'])
    art('face_ram', ['WwWwWwWw', 'wWwwWwwW', '.WW.WW.W', '.....aaa', '.....aaa', '.kkkkaaa', '.keekaaa', '.kkkkaaa', '.....aaa', 'AA...aaa', 'aA...Aaa', 'aA....ka', 'aA....AA', 'AA...kkk', '........', 'AAAAAAAA'])
    art('face_frog', ['.aaaaa..', 'aakkkaa.', 'akeeeka.', 'akekeka.', 'akeeekaa', 'aakkkaaa', 'aaaaaaaa', 'aaaaaaaa', 'aAAAAAAA', 'kkkkkkkk', 'kwkwkwkw', 'kkkkkkrr', 'aakkkkRR', 'aaaaaaRR', 'AAAAAArr', 'AAAAAAAA'])
    art('face_sun', ['a..a..aa', 'aa.aa.aa', 'Aaaaaaaa', '.AAAAAAa', '.kkkkk.a', '.keeek.a', '.keeek.a', '.kkkkk.a', '......Aa', 'kkkkkkkk', 'kwkwkwkw', 'krrrrrrr', 'krrrrrrr', 'kwkwkwkw', 'kkkkkkkk', 'AAAAAAAA'])
    art('head_side', ['aaaaaaaa', 'AAAAAAAA', '........', '........', '...aa...', '..aAAa..', '..aAAa..', '...aa...', '........', '........', '...aa...', '..aAAa..', '..aAAa..', '...aa...', '........', 'AAAAAAAA'])
    art('wing', ['aaaaaaaaaaaaaaaa', 'aAaAaAaAaAaAaAaA', 'aaaaaaaaaaaaaaaa', 'AAAAAAAAAAAAAAAA'] + ['bbbbbbbbbbbbbbbb', 'bBbBbBbBbBbBbBbB', 'BBBBBBBBBBBBBBBB', 'aaaaaaaaaaaaaaaa'] * 3, half=False)
    art('skull', ['WwwwwwWW', 'wwwwwwww', 'wwwwwwww', 'wwwwwwww', 'wkkkkwww', 'wkkkkwww', 'wkkkkwwk', 'wwwwwwwk', 'wwwwwwww', 'Wwwwwwww', 'WWwwwwww', 'WWwkwkwk', 'WWwwkwkw', 'WWWWWWWW', 'WWWWWWWW', 'WWWWWWWW'])
    for n, rows in (('feathers', ['       b', 'b      b', 'bb  a  b', 'bBb aa b', ' bBbaA B', ' bBbaAaB', '  bBaAaB', '  bBbAaB', '   bBAaB', '   bBbaB', '    bBab', '     bBb', '      Bw', '      Ww', '     yyy', '     YYY']),):
        art(n, rows)
    art('hide_stretched', ['mMmMmMmM', 'y  y  y ', 'yhhyhhyh', ' hHHHHHH', 'yHHHHHHH', ' hHHaaaa', ' HHaaAAA', 'yHHaAbbb', ' HHaAbbb', ' HHaaAAA', 'yHHHaaaa', ' hHHHHHH', ' hhHHHHH', 'yhhyhhyh', 'y  y  y ', 'mMmMmMmM'])
    art('food_hung', ['mMmMmMmMmMmMmMmM', '  y   y   y   y ', '  y   y   y   y ', ' fFf  y  fFf  y ', ' fFf rRr fFf rRr', ' fFf rRr fFf rRr', ' fFf rRr fFf rRr', ' fFf rRr fFf rRr', ' fkf rRr fkf rRr', '  f  rRr  f  rRr', ' fFf  r  fFf  r ', '      w       w ', '      w       w ', '                ', '                ', '                '], half=False)
    art('herbs_hung', ['mMmMmMmMmMmMmMmM', '  y   y   y   y ', ' gyg  y  gyg  y ', ' gGg gyg gGg gyg', 'gGgGggGg GgGg Gg', ' GgG gGgGg GgGgG', 'gGgG  GgG gGg Gg', ' gGg gGgG  Gg gG', '  g   gGg   gGg ', ' R    gG   R  g ', '                ', '                ', '                ', '                ', '                ', '                '], half=False)
    art('bones_hung', ['mMmMmMmMmMmMmMmM', '  y   y   y   y ', ' wwW  y  wwW  y ', '  w  www  w  www', '  w   w   w   w ', '  w   w   w   w ', ' wwW www wwW www', '  y   y   y   y ', '  a   b   a   b ', ' aA  bB  aA  bB ', ' aA  bB  aA  bB ', ' aA  bB  aA  bB ', '  A   B   A   B ', '                ', '                ', '                '], half=False)
    art('skins_hung', ['mMmMmMmMmMmMmMmM', ' y  y  y    y   ', ' hHHHh yy  yyy  ', ' hHHHh Yy  YYy  ', ' HHHHH yYYyYYYy ', ' HaaaH  yy  yy  ', ' HaaaH          ', ' HHHHH          ', ' hHHHh          ', '  h h           '] + ['                '] * 6, half=False)
    art('spears', [' S   S   S   S  ', 'SSs SSs SSs SSs ', 'SSs SSs SSs SSs ', ' y   y   y   y  ', ' ya  yb  ya  yb ', ' ma  mb  ma  mb ', ' mA  mB  mA  mB '] + [' M   M   M   M  ', ' m   m   m   m  '] * 4 + [' m   m   m   m  '], half=False)
    art('flutes', ['  y             ', '  Y  y          ', '  Y  Y  y       ', '  Y  Y  Y  y    ', '  Y  Y  Y  Y  y ', '  k  Y  k  Y  Y ', '  Y  k  Y  k  Y ', ' aaaaaaaaaaaaaaa', ' AbAbAbAbAbAbAbA', '  Y  k  Y  k  Y ', '  k  Y  k  Y  k ', '  Y  Y  Y  Y  Y ', '  y  y  y  y  y ', '                ', '                ', '                '], half=False)
    art('horn', ['                ', '           wwww ', '         wwwwwwk', '        Wwwwwwkk', '        Wwwwwwkk', '       WwwwwwWk ', '      aawwwwW   ', '     WaAwwwW    ', '    WwaAwwW     ', ' wwwwwaaWW      ', 'WwwwwwWW        ', 'WWWWWW          '] + ['                '] * 4, half=False)
    art('clubs', ['                ', '   kKk    kKk   ', '  wKKKw  wKKKw  ', '  kKKKk  kKKKk  ', '  wKKKw  wKKKw  ', '  kKKKk  kKKKk  ', '   kKk    kKk   ', '    m      m    ', '   aaa    aaa   ', '    M      M    ', '    m      m    ', '    M      M    ', '    m      m    ', '   yyy    yyy   ', '    m      m    ', '                '], half=False)
    art('axes', ['                ', '   m sS   m sS  ', '   MsSSw  MsSSw ', '  yyySSw yyySSw ', '   MsSSw  MsSSw ', '   m sSw  m sSw ', '   M  s   M  s  ', '   m      m     ', '  aaa    bbb    ', '   M      M     ', '   m      m     ', '   M      M     ', '   m      m     ', '  yyy    yyy    ', '   m      m     ', '                '], half=False)


def firepit(high, lit=True):
    """The game's campfire, with a kerb of cobbles on its four sides and more logs."""
    m, cob, log = Model(), 'minecraft:block/cobblestone', 'minecraft:block/campfire_log'
    m.box(0, 0, -4, 16, 4, 0, cob).box(0, 0, 16, 16, 4, 20, cob).box(-4, 0, 0, 0, 4, 16, cob).box(16, 0, 0, 20, 4, 16, cob)
    m.box(0, 0, 0, 16, 1, 16, 'embers' if lit else 'ash', only=('up',), glow=lit)
    for x in (1, 11):
        m.box(x, 0, 0, x + 4, 4, 16, 'bark', end='log_end')
    for z in (1, 11):
        m.box(0, 3, z, 16, 7, z + 4, 'bark', end='log_end')
    if high:
        for x in (4, 9):
            m.box(x, 7, 2, x + 3, 10, 14, 'bark', end='log_end')
    if lit:
        m.cross(1, 'minecraft:block/campfire_fire', glow=True)
        if high:
            m.cross(9, 'minecraft:block/campfire_fire', glow=True)
    return m


def torch(hooded, bright):
    """A post with a bowl of fire on it, bound with rope. A hooded one has a board over it on two sticks."""
    m = Model()
    m.box(6, 0, 6, 10, 12, 10, 'bark').box(5, 9, 5, 11, 11, 11, 'rope').box(4, 12, 4, 12, 15, 12, 'stone_dark').box(5, 15, 5, 11, 16, 11, 'embers', glow=True)
    if bright:
        m.cross(12, 'minecraft:block/campfire_fire', glow=True)
    else:
        m.box(6, 16, 6, 10, 20, 10, 'flame', glow=True)
    if hooded:
        m.box(2, 12, 7, 4, 26, 9, 'wood').box(12, 12, 7, 14, 26, 9, 'wood').box(1, 26, 1, 15, 28, 15, 'hide')
    return m


def seat(v):
    """Half a log to sit on; a fur over every other one."""
    m = Model()
    m.box(0, 0, 4, 16, 8, 12, 'bark', end='seat_end').box(0, 7, 4, 16, 8, 12, 'wood', only=('up',))
    m.els[0]['faces'].pop('up')
    if v == 0:
        m.box(3, 5, 3, 13, 9, 13, 'fur')
    return m


def frame(m, top):
    """Two posts and a bar."""
    m.box(0, 0, 7, 2, top, 9, 'bark').box(14, 0, 7, 16, top, 9, 'bark')
    return m


def hide_rack():
    m = frame(Model(), 22)
    return m.box(0, 20, 7, 16, 22, 9, 'wood', only=('up', 'down', 'north', 'south')).picture(8, 'hide_stretched', y=4)


def food_rack():
    m = frame(Model(), 22)
    return m.box(0, 20, 7, 16, 22, 9, 'wood', only=('up', 'down', 'north', 'south')).picture(8, 'food_hung', y=5)


def basket(fill):
    """A wide basket, as a composter is a box: the food in it stands higher the more there is."""
    m = Model()
    m.box(2, 0, 2, 14, 10, 14, 'wicker').box(1, 8, 1, 15, 10, 3, 'rope').box(1, 8, 13, 15, 10, 15, 'rope').box(1, 8, 3, 3, 10, 13, 'rope').box(13, 8, 3, 15, 10, 13, 'rope')
    m.els[0]['faces'].pop('up')
    y = (1, 5, 8, 11)[fill]
    if fill < 3:  # a box is only drawn from outside, so each wall has an inner side, down to what is in the basket
        for x0, z0, x1, z1, inner in ((2, 3, 3, 13, 'east'), (13, 3, 14, 13, 'west'), (3, 2, 13, 3, 'south'), (3, 13, 13, 14, 'north')):
            m.box(x0, y, z0, x1, 10, z1, 'wicker', only=(inner,))
    m.box(3, y - 1, 3, 13, y, 13, 'food' if fill else 'wicker', only=('up',) if fill < 3 else None)
    if fill == 3:
        m.box(5, 11, 5, 11, 13, 11, 'food')
    return m


def wood_pile(fill):
    """Split logs stacked on two poles, their ends to the front and back: one left, then a course, two, and three."""
    m = Model()
    for z in (3, 11):
        m.box(0, 0, z, 16, 2, z + 2, 'pile_bark')
    for x, y, w, h, cut, z0, z1 in (PILE[1:2], PILE[:4], PILE[:6], PILE)[fill]:
        a = 16 - x - w  # the front looks north, so its left is the east
        m.box(a, y, z0, a + w, y + h, z1, 'pile_bark', only=('east', 'west', 'down') if cut in 'uq' else ('east', 'west', 'up', 'down'))
        if cut in 'uq':
            m.box(a, y, z0, a + w, y + h, z1, 'pile_split', only=('up',))
        m.box(a, y, z0, a + w, y + h, z1, 'pile_front', only=('north',)).box(a, y, z0, a + w, y + h, z1, 'pile_back', only=('south',))
    return m


def skull(m, x, y, z):
    """A skull half a block wide, its face north."""
    return m.box(x, y, z, x + 8, y + 8, z + 8, 'bone').els.append({'from': [x, y, z], 'to': [x + 8, y + 8, z + 8], 'faces': {'north': {'texture': m.t('skull'), 'uv': [0, 0, 16, 16]}}})


def bone_pile():
    m = Model()
    m.box(0, 0, 9, 16, 4, 13, 'bone').box(2, 0, 2, 6, 4, 16, 'bone').box(9, 4, 5, 13, 8, 16, 'bone')
    skull(m, 5, 0, 1)
    return m


STAKES = (2, 0, 3, 1)


def stake(m, x, z, w, d, h):
    m.box(x, 0, z, x + w, 14 + h, z + d, 'palisade', end='log_end', along='y')
    if h > 1 and w == d == 4:
        m.box(x + 1, 14 + h, z + 1, x + 3, 16 + h, z + 3, 'wood')


def stakes(v):
    """A length of palisade: four upright stakes side by side, bound with rope. Some carry a skull or a painted hide."""
    m = Model()
    for i in range(4):
        stake(m, i * 4, 6, 4, 4, 0 if v == 1 else STAKES[(i + v) % 4])
    if v == 1:
        skull(m, 4, 14, 4)
    if v == 3:
        m.box(3, 3, 5, 13, 12, 6, 'cloth_plain', tint=0).box(6, 6, 4, 10, 9, 5, 'cloth_plain', tint=1)
    return m


def corner(v):
    """The palisade's corner, its outer sides north and east."""
    m = Model()
    stake(m, 0, 6, 2, 4, 1)
    stake(m, 2, 6, 4, 4, 2)
    stake(m, 6, 6, 4, 4, 0 if v else 6)
    stake(m, 6, 10, 4, 4, 2)
    stake(m, 6, 14, 4, 2, 1)
    if v:
        skull(m, 4, 14, 4)
    return m


def gate(left):
    """Half of the gate, seen from outside (from north): a thick post on a stone foot with a skull and a banner."""
    m = Model()
    X = (lambda a, b: (16 - b, 16 - a)) if left else (lambda a, b: (a, b))

    def b(x0, y0, z0, x1, y1, z1, *a, **k):
        x0, x1 = X(x0, x1)
        m.box(x0, y0, z0, x1, y1, z1, *a, **k)
    b(1, 0, 3, 11, 4, 13, 'minecraft:block/cobblestone')
    b(2, 4, 4, 10, 32, 12, 'bark', end='log_end')
    b(1, 22, 3, 11, 24, 13, 'rope')
    x0, _ = X(2, 10)
    skull(m, x0, 24, -4)
    b(2, 7, 3, 10, 21, 4, 'cloth_plain', tint=0)
    b(4, 11, 2, 8, 17, 3, 'cloth_plain', tint=1)
    return m


def drum():
    m = Model()
    m.box(2, 0, 2, 14, 12, 14, 'wood').box(1, 9, 1, 15, 12, 15, 'cloth_plain', tint=0).box(1, 12, 1, 15, 13, 15, 'hide').box(1, 1, 1, 15, 3, 15, 'rope')
    m.box(3, 13, 6, 11, 14, 7, 'wood', along='x').box(5, 13, 9, 13, 14, 10, 'wood', along='x')
    return m


def spear_stand():
    m = Model()
    m.box(0, 0, 6, 2, 12, 10, 'bark').box(14, 0, 6, 16, 12, 10, 'bark').box(0, 9, 9, 16, 11, 11, 'wood')
    return m.picture(8, 'spears', y=5)


def dummy():
    """A straw figure to train on: a post, a bar for its arms, a body and a head."""
    m = Model()
    m.box(3, 0, 3, 13, 1, 13, 'minecraft:block/smooth_stone').box(7, 1, 7, 9, 10, 9, 'bark').box(0, 17, 7, 16, 19, 9, 'wood')
    m.box(4, 8, 5, 12, 20, 11, 'straw').box(4, 12, 4, 12, 16, 5, 'cloth_plain', tint=1).box(4, 20, 4, 12, 28, 12, 'straw')
    m.box(5, 23, 3, 7, 25, 4, 'bark').box(9, 23, 3, 11, 25, 4, 'bark')
    return m


def stump():
    m = Model()
    return m.box(2, 0, 2, 14, 7, 14, 'bark', end='stump_end', along='y')


# ---- the heads of the pole ----------------------------------------------------------------------------------------------
def head(n):
    """One rival's carved head: a whole block with a face cut in two of its sides, painted in that rival's colour, and one or
    two plain blocks on it (a beak, a snout, horns)."""
    face = 'face_' + ('bird', 'boar', 'ram', 'frog', 'sun')[n]
    m = Model()
    m.box(0, 0, 0, 16, 16, 16, 'pole', end='pole_end', along='y').carved('head_side', 'east west')
    s = len(m.els)
    m.carved(face)
    if n == 0:
        m.box(6, 5, -4, 10, 9, 0, 'bone').box(6, 3, -4, 10, 5, -2, 'bone')
        m.box(16, 4, 7, 26, 14, 9, 'pole')
        for part, tint in PARTS['wing']:
            m.box(16, 4, 7, 26, 14, 9, 'wing' + part, tint=tint)
    elif n == 1:
        m.box(5, 3, -3, 11, 8, 0, 'paint_grey', tint=0).box(6, 5, -4, 7, 7, -3, 'bark').box(9, 5, -4, 10, 7, -3, 'bark')
        m.box(2, 3, -3, 4, 8, -1, 'bone').box(12, 3, -3, 14, 8, -1, 'bone')
    elif n == 2:
        m.box(16, 8, 5, 20, 14, 11, 'bone').box(16, 4, 1, 20, 8, 7, 'bone').box(5, 2, -2, 11, 13, 0, 'paint_grey', tint=0)
    elif n == 3:
        m.box(6, 2, -3, 10, 4, 0, 'meat')
        m.box(0, 11, -2, 7, 16, 0, 'paint_grey', tint=0, only=('up', 'down', 'east', 'west')).box(9, 11, -2, 16, 16, 0, 'paint_grey', tint=0, only=('up', 'down', 'east', 'west'))
        for part, tint in PARTS[face]:
            for x in (0, 9):
                m.box(x, 11, -2, x + 7, 16, -1, face + part, tint=tint, only=('north',), glow=part == '_e')
    else:
        m.box(16, 1, 7, 22, 4, 9, 'paint_grey', tint=0).box(16, 6, 7, 25, 9, 9, 'bone').box(16, 11, 7, 22, 14, 9, 'paint_grey', tint=0)
    m.twin(s)
    return m


def crest():
    """What stands on top of the pole: long feathers in the tribe's colours, crossed as a plant is."""
    m = Model()
    m.box(4, 16, 4, 12, 18, 12, 'rope')
    for part, tint in PARTS['feathers']:
        m.cross(16, 'feathers' + part, tint=None if tint is None else 3 + tint)
    for e in m.els[1:]:
        e['rotation']['origin'] = [8, 24, 8]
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
    pictures()
    ground()
    names = {}
    for high in (False, True):
        firepit(high).write('firepit_high' if high else 'firepit_low', 'stone')
    firepit(False, False).write('firepit_out', 'stone')
    states('firepit', {f'high={str(h).lower()},lit={str(l).lower()}': {'model': T + ('firepit_out' if not l else 'firepit_high' if h else 'firepit_low')} for h in (True, False) for l in (True, False)})
    facing = {'north': 0, 'east': 90, 'south': 180, 'west': 270}

    def turned(model, y):
        return {'model': T + model, **({'y': y} if y else {})}
    for h in (0, 1):
        for b in (0, 1):
            torch(h, b).write(f'torch{"_hooded" if h else ""}{"_bright" if b else ""}')
    states(f'camp_torch', {f'bright={str(bool(b)).lower()},hooded={str(bool(h)).lower()}': turned(f'torch{"_hooded" if h else ""}{"_bright" if b else ""}', 0) for b in (0, 1) for h in (0, 1)})
    seat(0).write('log_seat_0')
    seat(1).write('log_seat_1')
    for v in range(4):
        stakes(v).write(f'stake_fence_{v}')
    for v in range(2):
        corner(v).write(f'stake_fence_{4 + v}')
    for block, n in (('log_seat', 2), ('stake_fence', 6)):
        states(f'{block}', {f'facing={f},look={v}': turned(f'{block}_{v}', y) for f, y in facing.items() for v in range(n)})
    for f in range(4):
        basket(f).write(f'food_basket_{f}', 'wicker')
    states(f'food_basket', {f'facing={d},fill={f}': turned(f'food_basket_{f}', y) for d, y in facing.items() for f in range(4)})
    for f in range(4):
        wood_pile(f).write(f'wood_pile_{f}', 'pile_bark')
    states('wood_pile', {f'facing={d},fill={f}': turned(f'wood_pile_{f}', y) for d, y in facing.items() for f in range(4)})
    gate(False).write('camp_gate_right')
    gate(True).write('camp_gate_left')
    states(f'camp_gate', {f'facing={d},left={str(l).lower()}': turned('camp_gate_' + ('left' if l else 'right'), y) for d, y in facing.items() for l in (True, False)})
    for name, fn, part in (('hide_rack', hide_rack, 'hide'), ('food_rack', food_rack, 'wood'), ('bone_pile', bone_pile, 'bone'),
                           ('camp_drum', drum, 'wood'), ('spear_stand', spear_stand, 'wood'), ('training_dummy', dummy, 'straw'), ('camp_stump', stump, 'bark')):
        fn().write(name, part)
        states(f'{name}', {f'facing={d}': turned(name, y) for d, y in facing.items()})
    parts = []
    # One head for each kind of rival (core/tribe/RivalKind), in their order.
    for i, (kind, n) in enumerate((('hungry', 3), ('proud', 2), ('musical', 0), ('frightened', 4), ('warlike', 1))):
        head(n).write(f'totem_head_{kind}')
        parts.append({'when': {'carving': str(i)}, 'apply': {'model': T + f'totem_head_{kind}'}})
    crest().write('totem_crest')
    parts.append({'when': {'top': 'true'}, 'apply': {'model': T + 'totem_crest'}})
    put_json('blockstates/totem_head.json', {'multipart': parts})
    # A rival's own Totem (neoforge/tribe/RivalTotemBlock): a painted post under its kind's head and crest. 0 is the look before there were heads.
    Model().box(0, 0, 0, 16, 16, 16, 'pole', end='pole_end', along='y').carved('head_side').write('rival_totem_pole')
    heads = [{'when': {'carving': '0', 'half': h}, 'apply': {'model': f'primordia:block/rival_totem_{h}'}} for h in ('lower', 'upper')]
    for axis, y in (('z', {}), ('x', {'y': 90})):
        heads.append({'when': {'carving': '1|2|3|4|5', 'half': 'lower', 'axis': axis}, 'apply': {'model': T + 'rival_totem_pole', **y}})
        heads += [{'when': {**p['when'], 'carving': str(int(p['when']['carving']) + 1), 'half': 'upper', 'axis': axis}, 'apply': {**p['apply'], **y}} for p in parts[:5]]
    heads.append({'when': {'carving': '1|2|3|4|5', 'half': 'upper'}, 'apply': {'model': T + 'totem_crest'}})
    put_json('blockstates/rival_totem.json', {'multipart': heads})
    raid_torch()


if __name__ == '__main__':
    main()
