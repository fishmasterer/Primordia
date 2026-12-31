"""Draws the blocks the capital cities are built of: textures, models, block states, item models, loot and names.

  python3 tools/art/make_capitals.py [RESOURCES_DIR]      (default: src/main/resources)

Every city has the same fourteen pieces in materials of its own (SETS below); a cloth and a banner in any dye are shared. A
sloped roof goes down in four courses of tiles, so a run of them reads as one slope.
"""
import json
import os
import sys

import numpy as np
from PIL import Image

R = sys.argv[1] if len(sys.argv) > 1 else 'src/main/resources'
A = os.path.join(R, 'assets/primordia')
D = os.path.join(R, 'data')
B = 'primordia:block/capital/'


def js(path, o):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(o, f, indent=1)
        f.write('\n')


def base(rgb, noise=2, seed=0):
    r = np.random.default_rng(seed)
    n = np.where(r.random((16, 16, 1)) < .55, 0, r.integers(-noise, noise + 1, (16, 16, 1)))
    p = np.zeros((16, 16, 4), int)
    p[..., :3] = np.array(rgb) + n
    p[..., 3] = 255
    return p


def add(p, y0, y1, x0, x1, d):
    p[y0:y1, x0:x1, :3] += np.array(d)


def put(p, y0, y1, x0, x1, rgb, a=255):
    p[y0:y1, x0:x1, :3] = rgb
    p[y0:y1, x0:x1, 3] = a


def save(p, name):
    f = os.path.join(A, 'textures/block/capital', name + '.png')
    os.makedirs(os.path.dirname(f), exist_ok=True)
    Image.fromarray(np.clip(p, 0, 255).astype(np.uint8)).save(f)


def bevel(p, y0, y1, x0, x1, up=14, down=-22):
    add(p, y0, y0 + 1, x0, x1, up)
    add(p, y0 + 1, y1, x0, x0 + 1, up // 2)
    add(p, y1 - 1, y1, x0, x1, down)
    add(p, y0, y1 - 1, x1 - 1, x1, down // 2)


# ---- a city's materials ----------------------------------------------------------------------------------------------------
# stone: its plain face; joint: how much darker the joints are; trim, roof (dark, light), inlay, lamp (core, edge), glass
SETS = {
    'sanctuary': dict(name='Sanctuary', stone=(235, 231, 224), joint=(-34, -30, -22), trim=(222, 184, 104), roof=((70, 116, 160), (128, 182, 216)),
                      inlay=(122, 166, 198), dark=(160, 170, 184), lamp=((238, 253, 255), (150, 224, 240)), glass=(140, 190, 236), tool='pickaxe'),
}


def star(p, cy, cx, rgb):
    """A small star of eight points, the Sanctuary's mark."""
    for i in range(-3, 4):
        put(p, cy + i, cy + i + 1, cx, cx + 1, rgb)
        put(p, cy, cy + 1, cx + i, cx + i + 1, rgb)
    for i in (-1, 1):
        for j in (-1, 1):
            put(p, cy + i, cy + i + 1, cx + j, cx + j + 1, rgb)


def textures(k, s):
    n = k + '/'
    st, j, tr, seed = s['stone'], np.array(s['joint']), np.array(s['trim']), sum(map(ord, k))
    smooth = base(st, 2, seed)
    save(smooth, n + 'smooth')
    # Wall: four pictures the game deals out by place. Courses run through at the same heights in all, so a wall is one piece of masonry.
    for v in range(4):
        p = base(st, 3, seed + 1 + v)
        cuts = ((5, 13), (2, 9), (8, 15), (4, 11))[v]
        for row, (y0, y1) in enumerate(((0, 8), (8, 16))):
            x = cuts[row]
            tone = np.random.default_rng(seed + v * 7 + row).integers(-5, 4, 2)
            add(p, y0, y1, 0, x, tone[0])
            add(p, y0, y1, x, 16, tone[1])
            add(p, y1 - 1, y1, 0, 16, j)
            add(p, y0, y1 - 1, x, x + 1, j * 3 // 4)
            add(p, y0, y0 + 1, 0, 16, 7)
        save(p, n + f'wall_{v}')
    # Carved band: an arcade between two mouldings, with a line of metal over it.
    p = base(st, 2, seed + 9)
    put(p, 1, 2, 0, 16, tr); add(p, 1, 2, 0, 16, 20); put(p, 2, 3, 0, 16, tr); add(p, 2, 3, 0, 16, -34)
    add(p, 0, 1, 0, 16, 8); add(p, 14, 15, 0, 16, 10); add(p, 15, 16, 0, 16, j)
    for x in (0, 8):
        for y in range(4, 13):
            for i in range(8):
                r = np.hypot(i - 3.5, y - 7.5)
                if (y >= 8 and 1 <= i <= 6) or (y < 8 and r <= 3.2):
                    add(p, y, y + 1, x + i, x + i + 1, j if i in (1,) or (y < 8 and r > 2.3) else j // 2)
        put(p, 8, 11, x + 3, x + 5, s['inlay'])
    save(p, n + 'band')
    # Column: flutes that catch the light on one side.
    p = base(st, 1, seed + 10)
    for x in range(16):
        add(p, 0, 16, x, x + 1, (-26, 6, 12, -4)[x % 4])
    add(p, 0, 16, 0, 1, -8); add(p, 0, 16, 15, 16, -16)
    save(p, n + 'column')
    p = base(st, 2, seed + 11); bevel(p, 0, 16, 0, 16); bevel(p, 3, 13, 3, 13, -14, 12); save(p, n + 'column_end')
    # Trim: metal in relief, a beaded line between two rolls, not a flat sheet of gold.
    p = base(tr, 2, seed + 12)
    for y, d in enumerate((44, 26, 4, -34, -46, -8, 0, 6, 6, 0, -8, -46, 30, 14, -10, -48)):
        add(p, y, y + 1, 0, 16, d)
    for x in range(1, 16, 4):
        add(p, 6, 10, x, x + 2, 26); add(p, 9, 10, x, x + 2, -40); add(p, 6, 7, x, x + 1, 22); add(p, 6, 10, x + 2, x + 3, -30)
    save(p, n + 'trim')
    p = base(tr, 2, seed + 13); bevel(p, 0, 16, 0, 16, 36, -44); bevel(p, 3, 13, 3, 13, -28, 26); star(p, 8, 8, tr + 44); save(p, n + 'trim_top')
    # Roof: four courses of round-ended tiles, each course half a tile along.
    lo, hi = np.array(s['roof'][0]), np.array(s['roof'][1])
    for v in range(2):
        r = np.random.default_rng(seed + 20 + v)
        p = base(lo, 0, 0)
        for row in range(4):
            for i in range(-1, 4):
                x0, t = i * 4 + (row % 2) * 2, r.random() * .45 + .3
                for dy in range(4):
                    for dx in range(4):
                        x = x0 + dx
                        if not 0 <= x < 16:
                            continue
                        edge = dy == 3 and dx in (0, 3)
                        c = lo + (hi - lo) * min(1, t + (.3 if dy == 2 and dx in (1, 2) else 0) + (.12 if dx == 1 else 0) - (.25 if dy == 0 else 0))
                        p[row * 4 + dy, x, :3] = lo * .8 if edge or dx == 3 and dy > 0 else c
        save(p, n + f'roof_{v}')
    p = base(lo * .8 + hi * .2, 3, seed + 22); add(p, 0, 16, 0, 1, -14); save(p, n + 'roof_under')
    # Floor: a flag with its corners cut off, so that four together lay a diamond; and one that is a star in a ring.
    for v in range(2):
        p = base(st, 2, seed + 30 + v); add(p, 0, 16, 0, 16, -4 - v * 5)
        for y in range(16):
            for x in range(16):
                c = min(x, 15 - x) + min(y, 15 - y)
                if c < 4: put(p, y, y + 1, x, x + 1, s['inlay']); add(p, y, y + 1, x, x + 1, 8 * v - 4)
                elif c == 4: add(p, y, y + 1, x, x + 1, j)
        for q in ((0, 1, 4, 12), (15, 16, 4, 12), (4, 12, 0, 1), (4, 12, 15, 16)): add(p, *q, j * 2 // 3)
        save(p, n + f'floor_{v}')
    p = base(s['inlay'], 3, seed + 33); bevel(p, 0, 16, 0, 16, 18, -26)
    for y in range(16):
        for x in range(16):
            d = np.hypot(x - 7.5, y - 7.5)
            if 5.6 < d < 6.8: put(p, y, y + 1, x, x + 1, tr)
            elif d < 5.6 and (abs(x - 7.5) < 1 or abs(y - 7.5) < 1 or abs(abs(x - 7.5) - abs(y - 7.5)) < .6 and d < 4): put(p, y, y + 1, x, x + 1, st)
    save(p, n + 'floor_inlay')
    # Paving, for wide open ground: plain stone, and the same with a joint through it. The city lays the joints eight apart.
    plain = base(np.array(s['dark']), 2, seed + 50)
    for v, (ax, az) in enumerate(((0, 0), (1, 0), (0, 1), (1, 1))):
        p = plain.copy()
        if ax: add(p, 7, 8, 0, 16, 12); add(p, 8, 10, 0, 16, -34)
        if az: add(p, 0, 16, 7, 8, 12); add(p, 0, 16, 8, 10, -34)
        if ax and az: put(p, 5, 12, 5, 12, s['inlay']); bevel(p, 5, 12, 5, 12, 22, -30)
        save(p, n + f'paving_{v}')
    # Coping: a moulding on each of a slope's four courses.
    p = base(st, 1, seed + 54)
    for y in range(16): add(p, y, y + 1, 0, 16, (12, 0, -8, j)[y % 4])
    save(p, n + 'coping')
    # Lamp: light behind a cage of metal.
    core, rim = (np.array(c) for c in s['lamp'])
    p = base(core, 2, seed + 40)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            if d > 5: put(p, y, y + 1, x, x + 1, rim)
            if d > 6.4: put(p, y, y + 1, x, x + 1, np.array(s['inlay']) + (24 if y < 8 else -24))
    for q in ((2, 14, 7, 9), (7, 9, 2, 14)): put(p, *q, rim * 3 // 4 + core // 4)
    for q in ((0, 3, 0, 3), (0, 3, 13, 16), (13, 16, 0, 3), (13, 16, 13, 16)): put(p, *q, tr); bevel(p, *q, 26, -34)
    save(p, n + 'lamp')
    # Window: a leaded light, a tall pointed pane and quarries round it.
    p = np.zeros((16, 16, 4), int)
    g = np.array(s['glass'])
    r = np.random.default_rng(seed + 41)
    for y in range(16):
        for x in range(16):
            lead = (x + y) % 8 == 0 or (x - y) % 8 == 0
            t = r.integers(-6, 7) + (26 if ((x + y) // 8 + (x - y) // 8) % 2 else 0)
            put(p, y, y + 1, x, x + 1, (74, 88, 112) if lead else g + t, 255 if lead else 150)
    save(p, n + 'window')
    # Steps: a worn tread, and a nose of metal along the edge.
    p = smooth.copy(); add(p, 0, 1, 0, 16, 14); add(p, 1, 2, 0, 16, j); add(p, 15, 16, 0, 16, j); put(p, 8, 9, 0, 16, tr); add(p, 9, 10, 0, 16, j)
    save(p, n + 'steps')
    p = base(tr, 3, seed + 42)
    for x in range(16): add(p, 0, 16, x, x + 1, int(26 - abs(x % 8 - 2) * 9))
    save(p, n + 'finial')


# ---- shapes ------------------------------------------------------------------------------------------------------------------
def el(a, b, faces, cull=()):
    return {'from': list(a), 'to': list(b), 'faces': {f: {'texture': t, **({'cullface': f} if f in cull else {})} for f, t in faces.items()}}


def slab(x0, y0, z0, x1, y1, z1, side='#side', top='#side', under='#under'):
    f = {}
    cull = []
    for d, at, to in (('north', z0, 0), ('south', z1, 16), ('west', x0, 0), ('east', x1, 16)):
        f[d] = side
        if at == to: cull.append(d)
    f['up'] = top
    if y1 == 16: cull.append('up')
    if y0 == 0:
        f['down'] = under
        cull.append('down')
    return el((x0, y0, z0), (x1, y1, z1), f, cull)


# The high side is north; a corner's is north and east.
SHAPES = {
    'straight': [slab(0, 4 * k, 0, 16, 4 * k + 4, 16 - 4 * k) for k in range(4)],
    'outer': [slab(4 * k, 4 * k, 0, 16, 4 * k + 4, 16 - 4 * k) for k in range(4)],
    'inner': [slab(0, 0, 0, 16, 4, 16)] + [q for k in range(1, 4) for q in (slab(0, 4 * k, 0, 16, 4 * k + 4, 16 - 4 * k), slab(4 * k, 4 * k, 16 - 4 * k, 16, 4 * k + 4, 16))],
    'ridge': [slab(0, 4 * k, 2 * k, 16, 4 * k + 4, 16 - 2 * k) for k in range(4)],
    'peak': [slab(2 * k, 4 * k, 2 * k, 16 - 2 * k, 4 * k + 4, 16 - 2 * k) for k in range(4)],
}
FINIAL = [slab(3, 0, 3, 13, 2, 13), slab(5, 2, 5, 11, 4, 11), slab(6.5, 4, 6.5, 9.5, 6, 9.5), slab(5, 6, 5, 11, 11, 11), slab(6.5, 11, 6.5, 9.5, 13, 9.5), slab(7.25, 13, 7.25, 8.75, 16, 8.75)]
TURN = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


def model(path, parent=None, tex=None, elements=None, **more):
    o = {}
    if parent: o['parent'] = parent
    o.update(more)
    if tex: o['textures'] = {k: v if v.startswith('#') or ':' in v else B + v for k, v in tex.items()}
    if elements: o['elements'] = elements
    js(f'{A}/models/block/capital/{path}.json', o)


def state(name, variants):
    js(f'{A}/blockstates/{name}.json', {'variants': variants})


def item(name, of):
    js(f'{A}/models/item/{name}.json', {'parent': B + of})


def loot(name):
    js(f'{D}/primordia/loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'primordia:{name}'}],
                                                                                          'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})


for sh, e in SHAPES.items():
    model(f'shape_{sh}', 'minecraft:block/block', {'particle': '#side'}, e)
model('shape_finial', 'minecraft:block/block', {'particle': '#side', 'under': '#side'}, FINIAL)


def city(k, s):
    textures(k, s)
    n, names = k + '/', {}

    def one(piece, title, first, variants):
        state(f'{k}_{piece}', variants)
        item(f'{k}_{piece}', n + first)
        loot(f'{k}_{piece}')
        names[f'{k}_{piece}'] = f"{s['name']} {title}"

    def cube(path, tex):
        model(n + path, 'minecraft:block/cube_all', {'all': n + tex})
        return {'model': B + n + path}

    one('smooth', 'Stone', 'smooth', {'': cube('smooth', 'smooth')})
    one('wall', 'Masonry', 'wall_0', {'': [cube(f'wall_{v}', f'wall_{v}') for v in range(4)]})
    model(n + 'band', 'minecraft:block/cube_column', {'side': n + 'band', 'end': n + 'smooth'})
    one('band', 'Carved Band', 'band', {'': {'model': B + n + 'band'}})
    model(n + 'column', 'minecraft:block/cube_column', {'side': n + 'column', 'end': n + 'column_end'})
    one('column', 'Column', 'column', {f'axis={a}': {'model': B + n + 'column', **t} for a, t in (('y', {}), ('z', {'x': 90}), ('x', {'x': 90, 'y': 90}))})
    model(n + 'trim', 'minecraft:block/cube_column', {'side': n + 'trim', 'end': n + 'trim_top'})
    one('trim', 'Trim', 'trim', {'': {'model': B + n + 'trim'}})
    one('roof', 'Roof Tiles', 'roof_0', {'': [cube(f'roof_{v}', f'roof_{v}') for v in range(2)]})
    for piece, title, tex, under in (('roof_slope', 'Roof Slope', 'roof_0', 'roof_under'), ('slope', 'Coping', 'coping', 'smooth')):
        v = {}
        for sh in SHAPES:
            model(f'{n}{piece}_{sh}', f'{B}shape_{sh}', {'side': n + tex, 'under': n + under})
            for f, y in TURN.items():
                v[f'facing={f},shape={sh}'] = {'model': f'{B}{n}{piece}_{sh}', **({'y': y} if y else {})}
        one(piece, title, piece + '_straight', v)
    for part, parent in (('', 'stairs'), ('_inner', 'inner_stairs'), ('_outer', 'outer_stairs')):
        model(n + 'steps' + part, 'minecraft:block/' + parent, {'bottom': n + 'smooth', 'top': n + 'smooth', 'side': n + 'steps'})
    v = {}
    for f, y in (('east', 0), ('south', 90), ('west', 180), ('north', 270)):
        for half in ('bottom', 'top'):
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                left = sh.endswith('left')
                t = (y + (270 if left and half == 'bottom' else 90 if not left and half == 'top' and sh != 'straight' else 0)) % 360
                m = {'model': B + n + 'steps' + ('' if sh == 'straight' else '_' + sh.split('_')[0])}
                if half == 'top': m['x'] = 180
                if t: m['y'] = t
                if t or half == 'top': m['uvlock'] = True
                v[f'facing={f},half={half},shape={sh}'] = m
    one('steps', 'Steps', 'steps', v)
    cube('floor_inlay', 'floor_inlay')
    one('floor', 'Floor', 'floor_0', {'inlay=false': [cube(f'floor_{v}', f'floor_{v}') for v in range(2)], 'inlay=true': {'model': B + n + 'floor_inlay'}})
    one('paving', 'Paving', 'paving_0', {f'along_x={x},along_z={z}': cube(f'paving_{v}', f'paving_{v}') for v, (x, z) in enumerate((('false', 'false'), ('true', 'false'), ('false', 'true'), ('true', 'true')))})
    one('lamp', 'Lamp', 'lamp', {'': cube('lamp', 'lamp')})
    model(n + 'window', 'minecraft:block/cube_all', {'all': n + 'window'}, render_type='minecraft:translucent')
    one('window', 'Window', 'window', {'': {'model': B + n + 'window'}})
    model(n + 'finial', B + 'shape_finial', {'side': n + 'finial'})
    one('finial', 'Finial', 'finial', {'': {'model': B + n + 'finial'}})
    return names


def shared():
    """Cloth and banners: painted grey, in the dye their state names (tint index 0)."""
    p = base((232, 232, 232), 3, 60)
    for y in range(16):
        for x in range(16):
            if (x + y) % 4 == 0: add(p, y, y + 1, x, x + 1, -12)
            if (x - y) % 4 == 0: add(p, y, y + 1, x, x + 1, 7)
    save(p, 'cloth')
    p = base((236, 236, 236), 2, 61)
    for x in range(16): add(p, 0, 16, x, x + 1, int(14 * np.sin(x * np.pi / 4 + .6)) - 6)
    save(p, 'banner')
    q = p.copy()
    add(q, 8, 9, 0, 16, 16); add(q, 9, 10, 0, 16, -40)
    for y in range(10, 16):
        for x in range(16): put(q, y, y + 1, x, x + 1, q[y, x, :3] - 14, 255 if x % 2 == 0 and y < 15 - (x // 2 % 2) else 0)
    save(q, 'banner_end')
    face = {'texture': '#cloth', 'tintindex': 0}

    def panel(y0):
        return {'from': [0, y0, 7], 'to': [16, 16, 9], 'faces': {f: dict(face) for f in ('north', 'south', 'east', 'west')}}
    js(f'{A}/models/block/capital/cloth.json', {'parent': 'minecraft:block/block', 'textures': {'cloth': B + 'cloth', 'particle': B + 'cloth'},
        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: {**face, 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}]})
    for part, tex in (('middle', 'banner'), ('end', 'banner_end')):
        js(f'{A}/models/block/capital/banner_{part}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'textures': {'cloth': B + tex, 'particle': B + 'banner'}, 'elements': [panel(0)]})
    js(f'{A}/models/block/capital/banner_rod.json', {'parent': 'minecraft:block/block', 'textures': {'cloth': B + 'banner', 'rod': B + 'sanctuary/finial', 'particle': B + 'banner'},
        'elements': [{'from': [0, 0, 7], 'to': [16, 3, 9], 'faces': {f: dict(face) for f in ('north', 'south', 'east', 'west')}},
                     {'from': [0, 3, 6], 'to': [16, 7, 10], 'faces': {f: {'texture': '#rod'} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}]})
    state('capital_cloth', {'': {'model': B + 'cloth'}})
    state('capital_banner', {f'axis={a},part={p}': {'model': f'{B}banner_{p}', **({'y': 90} if a == 'z' else {})} for a in 'xz' for p in ('rod', 'middle', 'end')})


def merge(path, change):
    with open(path) as f:
        o = json.load(f)
    change(o)
    with open(path, 'w') as f:
        json.dump(o, f, indent=2, ensure_ascii=False)
        f.write('\n')


if __name__ == '__main__':
    shared()
    names, pick = {}, []
    for k, s in SETS.items():
        got = city(k, s)
        names.update(got)
        pick += [f'primordia:{i}' for i in got]
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'capital_names.json'), 'w') as f:
        json.dump(names, f, indent=1)
    print(len(names), 'blocks')
