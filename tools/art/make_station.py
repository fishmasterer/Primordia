"""Draws the blocks an empire's space station is built of: textures, models, block states and item models.

  python3 tools/art/make_station.py [ASSETS_DIR]      (default: src/main/resources/assets/primordia)

Hull plates come in several pictures that the game deals out by place, so that a wall of them reads as one skin with a hatch or
a vent here and there. What wears the empire's own colour is painted grey and tinted (tint index 0).
"""
import json
import os
import sys

import numpy as np
from PIL import Image

A = sys.argv[1] if len(sys.argv) > 1 else 'src/main/resources/assets/primordia'
T = os.path.join(A, 'textures/block/station')
M = os.path.join(A, 'models/block/station')
S = os.path.join(A, 'blockstates')
for d in (T, M, S):
    os.makedirs(d, exist_ok=True)


def base(rgb, noise=3, seed=0):
    r = np.random.default_rng(seed)
    n = r.integers(-noise, noise + 1, (16, 16, 1))
    n = np.where(r.random((16, 16, 1)) < .6, 0, n)
    p = np.zeros((16, 16, 4), int)
    p[..., :3] = np.array(rgb) + n
    p[..., 3] = 255
    return p


def add(p, y0, y1, x0, x1, d):
    p[y0:y1, x0:x1, :3] += d


def put(p, y0, y1, x0, x1, rgb, a=255):
    p[y0:y1, x0:x1, :3] = rgb
    p[y0:y1, x0:x1, 3] = a


def save(p, name):
    Image.fromarray(np.clip(p, 0, 255).astype(np.uint8)).save(os.path.join(T, name + '.png'))


HULL, DARK, BRASS = (232, 226, 214), (76, 78, 88), (200, 150, 88)
AMBER, AMBER2 = (255, 214, 132), (255, 240, 200)

# ---- hull ------------------------------------------------------------------------------------------------------
save(base(HULL, 2, 1), 'hull_0')
p = base(HULL, 2, 2); add(p, 7, 8, 0, 16, -26); add(p, 8, 9, 0, 16, 9); save(p, 'hull_1')
p = base(HULL, 2, 3); add(p, 0, 16, 7, 8, -24); add(p, 0, 16, 8, 9, 8); save(p, 'hull_2')
p = base(HULL, 2, 4); add(p, 2, 14, 2, 14, -9); add(p, 2, 3, 2, 14, -26); add(p, 2, 14, 2, 3, -22); add(p, 13, 14, 3, 14, 12)
for q in ((4, 4), (4, 11), (11, 4), (11, 11)): add(p, q[0], q[0] + 1, q[1], q[1] + 1, -34)
save(p, 'hull_3')
p = base(HULL, 2, 5)
for y in (4, 6, 8, 10): put(p, y, y + 1, 3, 13, (92, 90, 92)); add(p, y + 1, y + 2, 3, 13, 10)
save(p, 'hull_4')
# the dark ribs: a raised spine with a lighter edge
p = base(DARK, 3, 6); add(p, 0, 16, 0, 2, -16); add(p, 0, 16, 14, 16, -20); add(p, 0, 16, 2, 3, 26); add(p, 0, 16, 7, 9, 10); add(p, 0, 1, 2, 14, -14)
save(p, 'rib')
p = base(DARK, 3, 7); add(p, 0, 1, 0, 16, 14); add(p, 15, 16, 0, 16, -14); add(p, 0, 16, 0, 1, 8); save(p, 'rib_end')
# brass trim, a band with a groove
p = base(BRASS, 1, 8); add(p, 0, 1, 0, 16, 46); add(p, 1, 2, 0, 16, 20); add(p, 14, 15, 0, 16, -26); add(p, 15, 16, 0, 16, -58)
for i in range(16): add(p, 2, 14, i, i + 1, int(12 - abs(i - 5) * 2.4))  # a soft sheen down the plate, as metal has
for y in (4, 11):
    for x in (2, 13): add(p, y, y + 1, x, x + 1, 40); add(p, y + 1, y + 2, x, x + 1, -44)
save(p, 'trim')
p = base(BRASS, 5, 9); add(p, 0, 1, 0, 16, 30); add(p, 0, 16, 0, 1, 24); add(p, 15, 16, 0, 16, -40); add(p, 0, 16, 15, 16, -34); add(p, 4, 12, 4, 12, 10); save(p, 'trim_end')
# the band in the empire's colour: grey, tinted
p = base((236, 236, 236), 4, 10); add(p, 0, 1, 0, 16, 18); add(p, 14, 16, 0, 16, -60); add(p, 11, 12, 0, 16, -34); save(p, 'band')
# ---- light -----------------------------------------------------------------------------------------------------
def lightstrip(core, edge, name):
    p = base(DARK, 3, 11); add(p, 0, 1, 0, 16, 16); add(p, 15, 16, 0, 16, -14)
    put(p, 5, 11, 0, 16, edge); put(p, 6, 10, 0, 16, core); save(p, name)
lightstrip(AMBER2, AMBER, 'strip')
lightstrip((236, 250, 255), (150, 214, 240), 'strip_cool')
p = base(DARK, 3, 12); put(p, 2, 14, 2, 14, AMBER); put(p, 4, 12, 4, 12, AMBER2); add(p, 0, 1, 0, 16, 16); save(p, 'lamp')
p = base(DARK, 3, 12); put(p, 1, 15, 1, 15, (214, 40, 26)); put(p, 3, 13, 3, 13, (255, 74, 50)); put(p, 6, 10, 6, 10, (255, 170, 140)); add(p, 0, 1, 0, 16, 16); save(p, 'alarm')
# ---- glass -----------------------------------------------------------------------------------------------------
p = np.zeros((16, 16, 4), int); p[:] = (255, 226, 168, 26)
for i in range(4, 9): p[12 - i, i, 3] = 70; p[13 - i, i, 3] = 50
save(p, 'glass')
q = p.copy(); q[0, :] = q[15, :] = (120, 88, 60, 255); save(q, 'glass_bar')
# ---- decks -----------------------------------------------------------------------------------------------------
p = base((176, 170, 160), 3, 13); add(p, 0, 1, 0, 16, 16); add(p, 0, 16, 0, 1, 12); add(p, 15, 16, 0, 16, -26); add(p, 0, 16, 15, 16, -22); save(p, 'deck')
p = base((104, 100, 100), 3, 14); add(p, 0, 1, 0, 16, 14); add(p, 0, 16, 0, 1, 10); add(p, 15, 16, 0, 16, -22); add(p, 0, 16, 15, 16, -20)
for y in range(2, 14, 4):
    for x in range(2 + (y // 4 % 2) * 2, 14, 4): add(p, y, y + 1, x, x + 2, 18); add(p, y + 1, y + 2, x, x + 2, -14)
save(p, 'deck_dark')
p = base((104, 100, 100), 3, 15); put(p, 5, 11, 0, 16, AMBER); put(p, 6, 10, 0, 16, AMBER2); save(p, 'deck_lit')
p = np.zeros((16, 16, 4), int)
for i in range(0, 16, 4): put(p, i, i + 1, 0, 16, (96, 98, 106)); put(p, 0, 16, i, i + 1, (82, 84, 92))
save(p, 'grate')
# ---- inside walls ----------------------------------------------------------------------------------------------
WARM = (204, 184, 156)
p = base(WARM, 3, 16); add(p, 0, 16, 0, 1, -30); add(p, 0, 16, 1, 2, 12); add(p, 0, 16, 8, 9, -18); save(p, 'panel')
p = base(WARM, 3, 17); add(p, 0, 16, 0, 1, -30); add(p, 0, 16, 1, 2, 12); put(p, 4, 12, 4, 13, (74, 60, 52)); put(p, 5, 11, 5, 12, (92, 74, 62)); add(p, 4, 5, 4, 13, -14); save(p, 'panel_niche')
p = base((86, 66, 54), 4, 18); add(p, 0, 1, 0, 16, 46); add(p, 2, 3, 0, 16, -22); add(p, 14, 16, 0, 16, -26); save(p, 'skirting')
# ---- lattice, screens ------------------------------------------------------------------------------------------
p = np.zeros((16, 16, 4), int)
for i in range(16):
    for j in (i, 15 - i):
        for k in (0, 1): put(p, i, i + 1, min(15, j + k), min(15, j + k) + 1, (150, 104, 62) if k else (188, 132, 78))
put(p, 0, 2, 0, 16, (98, 98, 106)); put(p, 14, 16, 0, 16, (66, 67, 75)); put(p, 0, 16, 0, 2, (92, 92, 100)); put(p, 0, 16, 14, 16, (70, 71, 79))
save(p, 'truss')
r = np.random.default_rng(5)
for n in range(3): # prices: rows of little lit signs, some up and some down
    p = base((26, 22, 24), 1, 20 + n)
    for y in range(1, 15, 3):
        x = 1
        while x < 9:
            w = int(r.integers(1, 4)); put(p, y, y + 2, x, min(9, x + w), (222, 160, 78)); x += w + 1
        up = r.random() < .6; c = (120, 220, 130) if up else (232, 96, 72)
        w = int(r.integers(2, 5)); put(p, y, y + 2, 15 - w, 15, c)
    save(p, f'prices_{n}')
# rail: a brass bar on thin posts with glass under it
p = np.zeros((16, 16, 4), int); put(p, 4, 15, 0, 16, (190, 214, 220), 255)
p[4:15, :, 3] = 0
put(p, 2, 4, 0, 16, BRASS); add(p, 2, 3, 0, 16, 34); put(p, 9, 10, 0, 16, (150, 104, 62)); put(p, 14, 16, 0, 16, (92, 92, 100)); put(p, 4, 14, 7, 9, (92, 92, 100)); save(p, 'rail')

# field: hardly there. A thin net of pale light, a little stronger where its lines meet
p = np.zeros((16, 16, 4), int); p[...] = (170, 220, 255, 8)
for i in range(16):
    for j in (i, 15 - i): p[i, j] = (190, 232, 255, 24)
for i in (7, 8): p[i, 7:9] = (225, 246, 255, 60); p[-(i - 7), -(i - 7)] = (225, 246, 255, 60)
save(p, 'field')


# ---- models ----------------------------------------------------------------------------------------------------
def js(path, o):
    with open(path, 'w') as f:
        json.dump(o, f, indent=2)
        f.write('\n')


B = 'primordia:block/station/'


def cube(name, **t):
    js(f'{M}/{name}.json', {'parent': 'minecraft:block/cube', 'textures': {k: B + v for k, v in {**dict(particle=t['up']), **t}.items()}})


def every(name, tex):
    js(f'{M}/{name}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': B + tex}})




def state(name, v):
    js(f'{S}/station_{name}.json', {'variants': v} if isinstance(v, dict) and 'multipart' not in v else v)


for i in range(5): every(f'hull_{i}', f'hull_{i}')
state('hull', {'': [{'model': f'{B}hull_{i}', 'weight': w} for i, w in enumerate((22, 4, 4, 2, 1))]})
AX = {'axis=y': {}, 'axis=z': {'x': 90}, 'axis=x': {'x': 90, 'y': 90}}
for n in ('rib',):
    js(f'{M}/{n}.json', {'parent': 'minecraft:block/cube_column', 'textures': {'side': B + n, 'end': B + n + '_end'}})
    state(n, {k: {'model': B + n, **v} for k, v in AX.items()})
js(f'{M}/trim.json', {'parent': 'minecraft:block/cube_column', 'textures': {'side': B + 'trim', 'end': B + 'trim_end'}}); state('trim', {'': {'model': B + 'trim'}})
face = lambda d: {'texture': '#side' if d not in ('up', 'down') else '#end', 'cullface': d, 'tintindex': 0}
js(f'{M}/band.json', {'parent': 'minecraft:block/block', 'textures': {'side': B + 'band', 'end': B + 'band', 'particle': B + 'band'},
                      'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {d: face(d) for d in ('down', 'up', 'north', 'south', 'west', 'east')}}]})
state('band', {'': {'model': B + 'band'}})
for n in ('strip', 'strip_cool'):
    js(f'{M}/{n}.json', {'parent': 'minecraft:block/cube_column', 'textures': {'side': B + n, 'end': B + 'rib_end'}})
    js(f'{M}/{n}_up.json', {'parent': 'minecraft:block/block', 'textures': {'s': B + n, 'end': B + 'rib_end', 'particle': B + n}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {
        **{d: {'texture': '#s', 'rotation': 90, 'cullface': d} for d in ('north', 'south', 'west', 'east')}, **{d: {'texture': '#end', 'cullface': d} for d in ('up', 'down')}}}]})
    state(n, {'upright=false': {'model': B + n}, 'upright=true': {'model': B + n + '_up'}})
for n in ('lamp', 'alarm'): every(n, n); state(n, {'': {'model': B + n}})
js(f'{M}/glass.json', {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent', 'textures': {'all': B + 'glass'}}); state('glass', {'': {'model': B + 'glass'}})
for n in ('deck', 'deck_dark'): every(n, n); state(n, {'': {'model': B + n}})
cube('deck_lit', up='deck_lit', down='deck_dark', north='deck_dark', south='deck_dark', east='deck_dark', west='deck_dark')
state('deck_lit', {'axis=x': {'model': B + 'deck_lit'}, 'axis=z': {'model': B + 'deck_lit', 'y': 90}})
every('panel', 'panel'); every('panel_niche', 'panel_niche')
state('panel', {'': [{'model': B + 'panel', 'weight': 9}, {'model': B + 'panel_niche', 'weight': 1}]})
js(f'{M}/skirting.json', {'parent': 'minecraft:block/cube_column', 'textures': {'side': B + 'skirting', 'end': B + 'skirting'}}); state('skirting', {'': {'model': B + 'skirting'}})
for n in ('truss', 'grate'):
    js(f'{M}/{n}.json', {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:cutout', 'textures': {'all': B + n}}); state(n, {'': {'model': B + n}})
for i in range(3): every(f'prices_{i}', f'prices_{i}')
state('prices', {'': [{'model': f'{B}prices_{i}'} for i in range(3)]})
# a rail is a pane one block high, in thin flat parts
side = {'from': [7, 0, 0], 'to': [9, 16, 8], 'faces': {'west': {'texture': '#r', 'uv': [0, 0, 8, 16]}, 'east': {'texture': '#r', 'uv': [8, 0, 16, 16]}, 'up': {'texture': '#t', 'uv': [7, 0, 9, 8]}}}
js(f'{M}/rail_side.json', {'render_type': 'minecraft:cutout', 'ambientocclusion': False, 'textures': {'r': B + 'rail', 't': B + 'trim_end', 'particle': B + 'trim'}, 'elements': [
    {'from': [7, 12, 0], 'to': [9, 14, 8], 'faces': {d: {'texture': '#t', 'uv': [0, 0, 8, 2]} for d in ('west', 'east', 'up', 'down')}},
    {'from': [7.5, 6, 0], 'to': [8.5, 7, 8], 'faces': {d: {'texture': '#t', 'uv': [0, 12, 8, 13]} for d in ('west', 'east', 'up', 'down')}}]})
js(f'{M}/rail_post.json', {'textures': {'t': B + 'rib_end', 'c': B + 'trim_end', 'particle': B + 'trim'}, 'elements': [
    {'from': [7, 0, 7], 'to': [9, 12, 9], 'faces': {d: {'texture': '#t', 'uv': [4, 2, 6, 14]} for d in ('north', 'south', 'west', 'east')}},
    {'from': [6.5, 12, 6.5], 'to': [9.5, 14.5, 9.5], 'faces': {d: {'texture': '#c', 'uv': [2, 2, 5, 5]} for d in ('north', 'south', 'west', 'east', 'up', 'down')}}]})
js(f'{S}/station_railing.json', {'multipart': [{'when': {'OR': [{a: 'true', b: 'true'} for a in ('north', 'south') for b in ('east', 'west')] + [{'north': 'false', 'south': 'false', 'east': 'false'}, {'north': 'false', 'south': 'false', 'west': 'false'},
                                                                     {'north': 'false', 'east': 'false', 'west': 'false'}, {'south': 'false', 'east': 'false', 'west': 'false'}]}, 'apply': {'model': B + 'rail_post'}}] + [{'when': {d: 'true'}, 'apply': {'model': B + 'rail_side', **({'y': y} if y else {})}} for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))]})
# the field is drawn on the side its air is on, seen from both sides
js(f'{M}/field.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent', 'ambientocclusion': False, 'textures': {'f': B + 'field', 'particle': B + 'field'}, 'elements': [
    {'from': [0, 0, 0], 'to': [16, 16, 0], 'shade': False, 'faces': {d: {'texture': '#f', 'uv': [0, 0, 16, 16]} for d in ('north', 'south')}}]})
js(f'{S}/station_field.json', {'multipart': [{'when': {d: 'true', 'seen': 'true'}, 'apply': {'model': B + 'field', **t}} for d, t in (('north', {}), ('east', {'y': 90}), ('south', {'y': 180}), ('west', {'y': 270}))]})
print('station blocks drawn')
