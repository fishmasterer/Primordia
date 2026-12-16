"""Usage: java -cp <test+main classes> dev.primordia.core.SeaLifeExport 3 > sea.csv
   python3 tools/preview_sea_scenes.py sea.csv src/main/resources/assets/primordia/textures/misc/sea_flora.png outdir
"""
import sys, math
sys.path.insert(0, __import__('os').path.dirname(__file__))
import numpy as np
from PIL import Image
from preview_sea import *

bodies = load_bodies(sys.argv[1])
atlas = np.asarray(Image.open(sys.argv[2]).convert('RGBA')).astype(float) / 255
out = sys.argv[3]

def plankton(sc, center, n, seed):
    rng = np.random.default_rng(seed)
    cols = [0xBFEFC0, 0x9FE3D6, 0xE8E6A0, 0xD0F0E8, 0xF2B8C8, 0xA8D8F0]
    for i in range(n):
        p = np.asarray(center) + rng.uniform([-3, -1.2, -1], [3, 1.6, 5])
        if p[1] < 0.02: continue
        sc.parts.append((p, rng.uniform(0.006, 0.014), rgbf(cols[rng.integers(len(cols))]), 0.85, False))
    for i in range(n // 3):  # vanilla underwater motes
        p = np.asarray(center) + rng.uniform([-3, -1, -1], [3, 1.5, 5])
        sc.parts.append((p, 0.005, np.array([0.8, 0.9, 0.95]), 0.6, False))

def morsels(sc, pts, meat=False):
    for p in pts:
        sc.parts.append((p, 0.035, rgbf(0xB04A3A if meat else 0x7CC24A), 1.0, False))

def spot(sc, c, meat, seed):
    rng = np.random.default_rng(seed)
    col = np.array([1.0, 0.35, 0.3]) if meat else np.array([0.78, 1.0, 0.55])
    for i in range(60):
        p = np.asarray(c) + rng.normal(0, [0.9, 0.5, 0.9])
        sc.parts.append((p, rng.uniform(0.05, 0.12), col * 0.5, 0.9, True))
    for i in range(25):
        sc.parts.append((np.asarray(c) + rng.normal(0, [0.4, 0.3, 0.4]), 0.06, np.array([1.0, 0.6, 0.5]) if meat else np.array([0.5, 1.0, 0.9]), 0.7, True))
    morsels(sc, [np.asarray(c) + rng.normal(0, [0.7, 0.4, 0.7]) for _ in range(8)], meat)

def bubbles(sc, vents, seed):
    rng = np.random.default_rng(seed)
    for v in vents:
        for k in range(10):
            sc.parts.append((np.array([v[0] + rng.normal(0, 0.03), v[1] + 0.1 + k * 0.22 + rng.uniform(0, 0.1), v[2] + rng.normal(0, 0.03)]),
                             0.03, np.array([0.85, 0.95, 1.0]), 0.8, False))

def scene(after, step):
    sc = Scene()
    blocks, vents = terrain(sc, 3, flora=after, rich=after)
    sh = [0.18, 0.24, 0.30, 0.36, 0.43, 0.5][step]
    me = (0.4, 0.28 if step == 1 else 0.33, 3.0)
    if step == 1:
        put_body(sc, bodies['grazer0'], (1.4, 0.6, 5.2), -2.2)
        put_body(sc, bodies['hunter0'], (-1.4, 1.3, 8.5), 2.6)
        morsels(sc, [(-4.6, 1.4, 9.2), (3.9, 2.1, 11.6), (-1.2, 0.6, 7.5)])
        if after:
            for i, (dx, dy, dz) in enumerate([(0, 0, 0), (0.35, 0.15, 0.25), (-0.3, 0.1, 0.3), (0.1, 0.3, 0.55)]):
                put_body(sc, bodies['grazer%d' % (i % 3)], (2.6 + dx, 1.2 + dy, 8.5 + dz), -2.0 + i * 0.1)
            put_body(sc, bodies['stingbell0'], (-0.5, 0.75, 4.6), 0.3)
            spot(sc, (-3.2, 1.6, 13.5), False, 4)
            plankton(sc, (0.4, 0.5, 2.6), 500, 7)
            bubbles(sc, vents, 8)
        cam, look = (0.4, 0.32, 2.4), (0.8, 0.45, 7.0)
    else:
        put_body(sc, bodies['hunter1'], (-1.8, 1.0, 7.0), 2.0)
        morsels(sc, [(-4.6, 1.4, 9.2), (3.9, 2.1, 11.6)])
        if after:
            put_body(sc, bodies['gulper0'], (1.9, 0.85, 5.6), -2.6)
            put_body(sc, bodies['lurkjaw0'], (-0.2, 0.0, 4.0), 2.7)
            put_body(sc, bodies['shellmite0'], (0.9, 0.0, 3.6), 1.9)
            put_body(sc, bodies['stingbell1'], (-2.6, 1.7, 9.5), 0.0)
            put_body(sc, bodies['grazer1'], (-1.2, 1.6, 6.0), 2.8)
            put_body(sc, bodies['grazer2'], (-1.0, 1.75, 6.3), 2.7)
            spot(sc, (-3.0, 0.7, 11.0), True, 5)
            plankton(sc, (0.4, 0.6, 2.6), 500, 9)
            bubbles(sc, vents, 10)
        cam, look = (0.4, 0.42, 2.4), (0.8, 0.7, 7.0)
    return render(sc, cam, look, atlas=atlas)

shots = [
    (False, 1, "Before: what a step 1 Spawnling sees", "Bare sand, kelp, one Glimmerfry, one Needlemaw and a few drifting bits. Every direction looks the same."),
    (True, 1, "After: the same spot at step 1", "Seabed flora and a vent, plankton specks, a Glimmerfry school, a Stingbell (new at step 1), and a glowing bloom to swim to."),
    (False, 4, "Before: what a step 4 Spawnling sees", "At step 4 nothing hunts you any more: Needlemaws and fish leave you alone."),
    (True, 4, "After: the same spot at step 4", "The Gulper (step 4) looms, a Lurkjaw (step 3) waits on the bottom, a Shellmite (step 2) creeps by, and a carcass glows red."),
]
imgs = []
for i, (after, step, t, s) in enumerate(shots):
    im = label(render_ := scene(after, step), t, s, "offline mock render")
    im.save('%s/%d-%s-step%d.png' % (out, i + 1, 'after' if after else 'before', step))
    imgs.append(im)
w, h = imgs[0].size
sheet = Image.new('RGB', (w * 2, h * 2))
for i, im in enumerate(imgs): sheet.paste(im, ((i % 2) * w, (i // 2) * h))
sheet.save(out + '/sea-life-before-after.png')
print('done')
