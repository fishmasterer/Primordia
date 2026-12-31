"""Offline preview of cities and town buildings, from their blocks and the real block models and textures.

  java ... dev.primordia.core.TownPreviewExport > blocks.txt      (or: ./gradlew townPreview)
  python3 render.py OUT_DIR blocks.txt MINECRAFT_RESOURCES_JAR MOD_ASSETS_DIR [name-filter]

Writes one PNG per '# name' section, seen from the south-east at 30 degrees. Joined shapes (fences, walls, panes) are
worked out from their neighbours. Beds, chests, banners, signs, skulls and water, which the game draws without a block model, are plain boxes.
"""
import io
import json
import math
import os
import re
import sys
import zipfile

import numpy as np
from PIL import Image

out, src, jar, mod = sys.argv[1:5]
want = sys.argv[5] if len(sys.argv) > 5 else ''
Z = zipfile.ZipFile(jar)
NAMES = set(Z.namelist())
DIRS = {'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}
SIDES = ('north', 'east', 'south', 'west')
DYES = dict(white=0xF9FFFE, orange=0xF9801D, magenta=0xC74EBD, light_blue=0x3AB3DA, yellow=0xFED83D, lime=0x80C71F, pink=0xF38BAA, gray=0x474F52,
            light_gray=0x9D9D97, cyan=0x169C9C, purple=0x8932B8, blue=0x3C44AA, brown=0x835432, green=0x5E7C16, red=0xB02E26, black=0x1D1D21)


def load(kind, rl, ext):
    ns, path = rl.split(':') if ':' in rl else ('minecraft', rl)
    if ns == 'minecraft':
        n = f'assets/minecraft/{kind}/{path}.{ext}'
        return Z.read(n) if n in NAMES else None
    f = os.path.join(mod, ns, kind, path + '.' + ext)
    return open(f, 'rb').read() if os.path.exists(f) else None


_tex, _model, _parts = {}, {}, {}


def tex(rl):
    if rl not in _tex:
        b = load('textures', rl, 'png')
        im = Image.open(io.BytesIO(b)).convert('RGBA') if b else Image.new('RGBA', (16, 16), (255, 0, 255, 255))
        _tex[rl] = np.asarray(im.crop((0, 0, im.width, im.width)))
    return _tex[rl]


def model(rl):
    """A model's textures and elements, with its parents'."""
    if rl not in _model:
        b = load('models', rl, 'json')
        m = json.loads(b) if b else {}
        t, e = ({}, None)
        if 'parent' in m and not m['parent'].startswith('builtin'):
            t, e = model(m['parent'])
        _model[rl] = ({**t, **m.get('textures', {})}, m.get('elements', e))
    return _model[rl]


def rot(p, x, y):
    px, py, pz = (c - 8 for c in p)
    for _ in range(x // 90):
        py, pz = pz, -py
    for _ in range(y // 90):
        px, pz = -pz, px
    return px + 8, py + 8, pz + 8


def matches(when, st):
    if 'OR' in when:
        return any(matches(w, st) for w in when['OR'])
    if 'AND' in when:
        return all(matches(w, st) for w in when['AND'])
    return all(st.get(k, 'none' if k in SIDES else 'false') in str(v).lower().split('|') for k, v in when.items())


def box(a, b, colour):
    return [([a, b], {f: colour for f in DIRS})]


def quads(block, st):
    """The faces of a block: four corners in sixteenths, texture array or colour, uv, tinted, facing (or None)."""
    key = (block, tuple(sorted(st.items())))
    if key in _parts:
        return _parts[key]
    res = []
    name = block.split(':')[1]
    plain = None
    if name.endswith('_bed') or name == 'straw_bed':
        plain = ((0, 3, 0), (16, 9, 16), DYES.get(name[:-4], 0xC9A95B))
    elif name.endswith('chest'):
        plain = ((1, 0, 1), (15, 14, 15), 0x9B6A2C)
    elif name.endswith('_wall_banner'):
        f = st.get('facing', 'north')
        lo, hi = {'north': ((1, -12, 14), (15, 14, 16)), 'south': ((1, -12, 0), (15, 14, 2)), 'west': ((14, -12, 1), (16, 14, 15)), 'east': ((0, -12, 1), (2, 14, 15))}[f]
        plain = (lo, hi, DYES[name[:-12]])
    elif name.endswith('_banner') and name[:-7] in DYES:
        plain = ((1, 2, 7), (15, 28, 9), DYES[name[:-7]])
    elif name.endswith('_sign'):
        plain = ((1, 5, 7), (15, 13, 9), 0xA9834F)
    elif name == 'water':
        plain = ((0, 0, 0), (16, 14, 16), 0x3F76C4)
    elif name.endswith('_skull'):
        plain = ((4, 0, 4), (12, 8, 12), 0xD8D8CE)
    if plain:
        a, b, c = plain
        for f in DIRS:
            res.append((corners(a, b, f), c, None, None, f, False))
        _parts[key] = res
        return res
    bs = load('blockstates', block, 'json')
    use = []
    if bs:
        bs = json.loads(bs)
        if 'variants' in bs:
            best = None
            for k, v in bs['variants'].items():
                conds = dict(c.split('=') for c in k.split(',') if c)
                miss = sum(st.get(a) != b for a, b in conds.items() if a in st)
                unset = sum(a not in st and b not in ('false', '0', 'none', 'bottom', 'straight', 'lower', 'north', 'y', 'floor', 'left') for a, b in conds.items())
                if best is None or (miss, unset) < best[0]:
                    best = ((miss, unset), v)
            use.append(best[1])
        else:
            if name == 'mushroom_stem' or name.endswith('mushroom_block'):
                st = {**dict.fromkeys(DIRS, 'true'), **st}
            use += [p['apply'] for p in bs['multipart'] if 'when' not in p or matches(p['when'], st)]
    for v in use:
        v = v[0] if isinstance(v, list) else v
        t, els = model(v['model'])
        rx, ry = v.get('x', 0), v.get('y', 0)
        for e in els or []:
            a, b = e['from'], e['to']
            for f, face in e['faces'].items():
                name = face['texture']
                for _ in range(8):
                    if not name.startswith('#'):
                        break
                    name = t.get(name[1:], 'missing')
                uv = face.get('uv') or default_uv(a, b, f)
                cs = corners(a, b, f)
                r = e.get('rotation')
                if r:
                    cs = [turn(c, r) for c in cs]
                cs = [rot(c, rx, ry) for c in cs]
                d = DIRS[f]
                d = rot([8 + 8 * c for c in d], rx, ry)
                d = tuple(int(round((c - 8) / 8)) for c in d)
                facing = None if r else next(k for k, w in DIRS.items() if w == d)
                cull = face.get('cullface') is not None
                turns = face.get('rotation', 0) // 90
                res.append((cs[turns:] + cs[:turns], tex(name), uv, face.get('tintindex'), facing, cull))
    _parts[key] = res
    return res


def turn(p, r):
    o, ang, ax = r['origin'], math.radians(r['angle']), 'xyz'.index(r['axis'])
    p = [p[i] - o[i] for i in range(3)]
    i, j = [(1, 2), (2, 0), (0, 1)][ax]
    s = 1 / math.cos(ang) if r.get('rescale') else 1
    p[i], p[j] = (p[i] * math.cos(ang) - p[j] * math.sin(ang)) * s, (p[i] * math.sin(ang) + p[j] * math.cos(ang)) * s
    return tuple(p[k] + o[k] for k in range(3))


def default_uv(a, b, f):
    return {'up': [a[0], a[2], b[0], b[2]], 'down': [a[0], 16 - b[2], b[0], 16 - a[2]], 'north': [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]],
            'south': [a[0], 16 - b[1], b[0], 16 - a[1]], 'west': [a[2], 16 - b[1], b[2], 16 - a[1]], 'east': [16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]]}[f]


def corners(a, b, f):
    """Top left, top right, bottom right, bottom left, as the texture lies on the face."""
    (x0, y0, z0), (x1, y1, z1) = a, b
    return {'up': [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], 'down': [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
            'north': [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)], 'south': [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
            'west': [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)], 'east': [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)]}[f]


def full(b):
    qs = quads(*b)
    n = b[0]
    if any(s in n for s in ('glass', 'leaves', 'slab', 'stairs', '_fence', 'hut_rail')):
        return False
    whole = lambda cs: sum(max(c[i] for c in cs) - min(c[i] for c in cs) >= 16 for i in range(3)) == 2
    return len({q[4] for q in qs if q[5] and whole(q[0])}) == 6 and all(q[4] for q in qs)


def joined(world, p, name, st):
    n = name.split(':')[1]
    fence, wall, pane = n.endswith('_fence') or n == 'hut_rail', n.endswith('_wall'), n.endswith('_pane') or n == 'iron_bars'
    if not (fence or wall or pane):
        return st
    st = dict(st)
    for s in SIDES:
        d = DIRS[s]
        o = world.get((p[0] + d[0], p[1], p[2] + d[2]))
        yes = o is not None and (full(o) or fence and ('_fence' in o[0] or o[0].endswith('hut_rail')) or (wall or pane) and (o[0].endswith('_wall') or o[0].endswith('_pane') or o[0].endswith('_bars')))
        st[s] = ('low' if yes else 'none') if wall else str(yes).lower()
    if wall:
        st['up'] = 'true'
    return st


SHADE = {'up': 1.0, 'down': .5, 'north': .8, 'south': .8, 'east': .62, 'west': .62, None: .9}
GRASS = np.array([0x8E, 0xB9, 0x5C]) / 255
GLOW = np.array([0xFF, 0xE9, 0xA8]) / 255


def render(cells, path, paints=None):
    """paints: the two colours of a tribe's camp, for the blocks that wear them."""
    world = {}
    for x, y, z, b in cells:
        m = re.match(r'([^\[]+)(?:\[(.*)\])?', b)
        world[(x, y, z)] = (m[1], dict(kv.split('=') for kv in m[2].split(',')) if m[2] else {})
    xs = [p[0] for p in world]
    zs = [p[2] for p in world]
    big = max(max(xs) - min(xs), max(zs) - min(zs)) > 24
    pad = 1 if big else 2
    for x in range(min(xs) - pad, max(xs) + pad + 1):
        for z in range(min(zs) - pad, max(zs) + pad + 1):
            world.setdefault((x, -1, z), ('minecraft:grass_block', {'snowy': 'false'}))
    # A door or tall plant names its lower half; the top stands over it. A bed's head lies the way it faces.
    for p, (n, st) in list(world.items()):
        if n.endswith('_door') and st.get('half', 'lower') == 'lower':
            world.setdefault((p[0], p[1] + 1, p[2]), (n, {**st, 'half': 'upper'}))
        if n.endswith('_bed') and st.get('part', 'foot') == 'foot':
            d = DIRS[st.get('facing', 'north')]
            world.setdefault((p[0] + d[0], p[1], p[2] + d[2]), (n, {**st, 'part': 'head'}))
    world = {p: (n, joined(world, p, n, st)) for p, (n, st) in world.items()}
    S = int(os.environ.get('SCALE', 9 if big else 26))
    solid = {p for p, b in world.items() if full(b)}
    # From the north-east corner, looking down: fronts of unturned blueprints face north.
    c, s = math.cos(math.pi / 6), 0.5
    pts, faces = [], []
    see = {'up', 'north', 'east', None}
    for p, b in world.items():
        for cs, t, uv, tint, f, cull in quads(*b):
            if f not in see:
                continue
            if f and cull and (p[0] + DIRS[f][0], p[1] + DIRS[f][1], p[2] + DIRS[f][2]) in solid:
                continue
            w = np.array(cs, float) / 16 + p
            sx = (-w[:, 0] - w[:, 2]) * c * S
            sy = ((w[:, 0] - w[:, 2]) * s - w[:, 1]) * S
            # Nearer is a larger x, a smaller z and a larger y.
            depth = w[:, 0] - w[:, 2] + w[:, 1]
            sx = (-w[:, 0] - w[:, 2]) * c * S
            shade = None if tint is None else GRASS
            if tint is not None and paints and b[0].startswith('primordia:') and 'trodden' not in b[0]:
                shade = GLOW if tint == 1 and 'totem' in b[0] else paints[1 if tint in (1, 4) else 0]
            faces.append((np.stack([sx, sy, depth], 1), t, uv, shade, f))
    allp = np.concatenate([f[0] for f in faces])
    lo = allp.min(0) - 4
    W, H = (np.ceil(allp.max(0) - lo) + 6).astype(int)[:2]
    img = np.empty((H, W, 3))
    img[:] = np.linspace(.62, .80, H)[:, None, None] * np.array([.95, 1.05, 1.2])
    zb = np.full((H, W), -1e9)
    for q, t, uv, tint, f in faces:
        q = q - [lo[0], lo[1], 0]
        o, u, v = q[0], q[1] - q[0], q[3] - q[0]
        det = u[0] * v[1] - u[1] * v[0]
        if abs(det) < 1e-6:
            continue
        x0, y0 = np.floor(q[:, :2].min(0)).astype(int)
        x1, y1 = np.ceil(q[:, :2].max(0)).astype(int) + 1
        gx, gy = np.meshgrid(np.arange(x0, x1) + .5 - o[0], np.arange(y0, y1) + .5 - o[1])
        a = (gx * v[1] - gy * v[0]) / det
        b = (gy * u[0] - gx * u[1]) / det
        inside = (a >= -1e-3) & (a <= 1.001) & (b >= -1e-3) & (b <= 1.001)
        d = o[2] + a * u[2] + b * v[2]
        zz = zb[y0:y1, x0:x1]
        inside &= d > zz - 1e-4  # of two faces in one place the later is painted over the first
        if not inside.any():
            continue
        if uv is None:
            col = np.broadcast_to(np.array([t >> 16 & 255, t >> 8 & 255, t & 255]) / 255, (*a.shape, 3))
        else:
            n = t.shape[0]
            tx = np.clip(((uv[0] + a * (uv[2] - uv[0])) / 16 * n).astype(int), 0, n - 1)
            ty = np.clip(((uv[1] + b * (uv[3] - uv[1])) / 16 * n).astype(int), 0, n - 1)
            px = t[ty, tx]
            inside &= px[..., 3] > 100
            col = px[..., :3] / 255
        if tint is not None:
            col = col * tint
        img[y0:y1, x0:x1][inside] = (col * SHADE[f])[inside]
        zz[inside] = d[inside]
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(path)


os.makedirs(out, exist_ok=True)
sections, paints, cur = {}, {}, None
for line in open(src):
    if line.startswith('# '):
        name = line[2:].strip()
        cur = sections.setdefault(name, [])
    elif line.startswith('! '):  # the section's two tribe colours
        paints[name] = [np.array(list(bytes.fromhex(c.zfill(6)))) / 255 for c in line[2:].split()]
    elif cur is not None and line[0] in '-0123456789':
        x, y, z, b = line.strip().split(' ', 3)
        cur.append((int(x), int(y), int(z), b))
for n, cells in sections.items():
    if want in n and cells:
        render(cells, os.path.join(out, n + '.png'), paints.get(n))
        print(n, len(cells))
