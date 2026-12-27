#!/usr/bin/env python3
"""Draws the sheets the apexes' effects are made of (core/fx): frames side by side, every colour from a short ramp.

    python3 tools/art/make_apex_fx.py

Sheets that go round something (crown, wave, ripple, tongue, slime) meet at their left and right edges.
"""
import math, os
import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '../../src/main/resources/assets/primordia/textures/fx')
# What is thrown up, splashed or rolled along, dark to light.
STUFF = dict(
    mud=['1C1615', '2B2220', '3D302B', '54423A', '6F584B', '93796A', 'C9B4A2'],
    earth=['22160D', '362313', '4C331D', '66472A', '84603B', 'A98357', 'D9BE92'],
    clay=['3A120B', '571D10', '7A2C17', '9C3F20', 'BC5A2E', 'DB8450', 'F6C793'],
    sand=['5E4526', '80613A', 'A3814F', 'C4A268', 'DDC085', 'EFDCA9', 'FFF6D8'],
    snow=['5C7796', '7F9BB8', 'A3BCD3', 'C2D6E7', 'DCEAF5', 'F0F8FD', 'FFFFFF'],
    dust=['33343B', '4A4B54', '64666F', '80828C', '9FA1AA', 'C0C2C9', 'EDEEF2'],
    water=['0F2C52', '184675', '24679C', '3A8CBF', '62B4DA', '9FDAEE', 'F2FDFF'],
    magma=['2A0A06', '6B1407', 'A92A08', 'E2550E', 'FF8F1F', 'FFC64A', 'FFF6B4'],
    ash=['131216', '201F25', '302F37', '43424B', '5A5963', '797883', 'A5A4AE'])
MUD = STUFF['mud']
LEAVES = dict(leaf=['14290D', '234216', '36611F', '52842B', '78AB3C', 'B5D968'], red_leaf=['4A0E0A', '74180F', 'A32A17', 'CC4A20', 'E8772F', 'FBB95A'],
              straw=['5C3F0E', '876118', 'B48727', 'DAAE3C', 'F2D169', 'FFF3B8'], feather=['5C6478', '868FA3', 'AEB6C6', 'D0D6E1', 'EDF0F5', 'FFFFFF'])
WOOD = dict(root=['1F130B', '34210F', '4E3418', '6D4B26', '8E6A3A', 'BB9560'], vine=['10240F', '1B3D17', '2B5B20', '43802B', '6AAA3C', 'A6D65F'], ice=['2C5A8C', '4583B8', '6CABD8', '9BCDEB', 'CBE9F8', 'FFFFFF'])
LIGHT = dict(steel=['5E7390', '8FA6BF', 'BCCEDF', 'E3EDF5', 'FFFFFF'], gold=['7A4408', 'B8720F', 'E8A428', 'FFD35C', 'FFF7C4'], soul=['0B3F5E', '14739A', '2BB3D0', '7FE8EF', 'EAFFFF'],
             blood=['4E0A12', '86141E', 'C22C2C', 'EE6A4A', 'FFD9B0'], green=['14491C', '257A2C', '4DB03C', '9BE05C', 'F0FFC2'], fire=['5E1206', 'A82A08', 'E85A10', 'FFA42C', 'FFF2A8'])
GAS = ['24380E', '3C5C14', '5F8A1E', '86B62C', 'B4DC4A', 'DDF58A', 'FAFFDC']
FLESH = ['4A0F22', '741A30', 'A12A40', 'C8455A', 'E06C78', 'F49CA0', 'FFDDD8']
SLIME = ['5A1A2E', '8E2C44', 'C04E62', 'E88C94', 'FFD8D4']


def ramp(cols): return np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in cols], float)


def paint(tone, alpha, cols, steps=5):
    """tone 0..1 picks from the ramp; alpha is cut to a few levels, so an edge is soft but still made of pixels."""
    r = ramp(cols)
    k = np.clip((tone * len(r)).astype(int), 0, len(r) - 1)
    a = np.clip(np.ceil(np.clip(alpha, 0, 1) * steps - 0.25) / steps, 0, 1)
    return np.dstack([r[k], a * 255]).round().astype(np.uint8)


def noise(x, y, seed, wrap=None):
    """Smooth value noise 0..1; wrap is the number of cells after which x comes round again."""
    xi, yi = np.floor(x).astype(int), np.floor(y).astype(int)
    fx, fy = x - xi, y - yi
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)

    def h(a, b):
        if wrap: a = a % wrap
        n = (a * 374761393 + b * 668265263 + seed * 982451653) & 0xffffffff
        n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
        return ((n ^ (n >> 16)) & 0xffff) / 65535
    return (h(xi, yi) * (1 - fx) + h(xi + 1, yi) * fx) * (1 - fy) + (h(xi, yi + 1) * (1 - fx) + h(xi + 1, yi + 1) * fx) * fy


def grid(w, h): return np.meshgrid(np.arange(w) + .5, np.arange(h) + .5)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def save(name, frames):
    im = np.concatenate(frames, 1)
    Image.fromarray(im, 'RGBA').save(os.path.join(OUT, name + '.png'))


def dot(tone, alpha, X, Y, cx, cy, r, base=.55):
    """One round wet drop, lit from the upper left, over what is there."""
    d = np.hypot(X - cx, Y - cy) / max(r, .01)
    on = d < 1
    lit = base - .45 * d + .3 * (-(X - cx) - (Y - cy)) / max(r, .01)
    tone[on] = np.clip(lit, 0.05, .99)[on]
    alpha[on] = 1


def bubble(n=8, s=40):
    X, Y = grid(s, s); out = []
    for f in range(n):
        p = f / n * 2 * math.pi
        dx, dy = X - s / 2, Y - s / 2
        a = np.arctan2(dy, dx)
        R = s * .43 * (1 + .055 * np.cos(2 * a + p) + .03 * np.cos(3 * a - p + 1))
        d = np.hypot(dx, dy) / R
        swirl = noise(X / 7 + 2 * np.cos(a + p) * d, Y / 7 + 2 * np.sin(a + p) * d, 3)
        tone = .34 + .26 * swirl + .30 * smooth(.62, .95, d)
        alpha = .26 + .22 * smooth(.45, .6, swirl) * (d < .85) + .62 * smooth(.72, .93, d)
        # The far side's light through it, low on the right; the near side's glint, high on the left.
        low = smooth(.66, .78, d) * smooth(.94, .86, d) * smooth(.55, .9, np.cos(a - .8))
        tone += .28 * low; alpha += .4 * low
        gl = (np.abs(d - .70) < .085) & (np.cos(a + 2.3 + .08 * math.sin(p)) > .86)
        spot = np.hypot(dx - R * .18 * -1, dy + R * .62) < 1.6
        edge = d > .925
        tone[edge] = .30; alpha[edge] = .95
        rim = (d > .84) & (d <= .925); tone[rim] = .72; alpha[rim] = .85
        tone[gl | spot] = .99; alpha[gl | spot] = 1
        alpha[d > 1] = 0
        out.append(paint(tone, alpha, GAS))
    save('bubble', out)


def pop(n=7, s=56):
    X, Y = grid(s, s); rng = np.random.RandomState(4); out = []
    drops = [(i * 2 * math.pi / 15 + rng.uniform(-.2, .2), rng.uniform(.6, 1.2), rng.uniform(1.3, 3)) for i in range(15)]
    for f in range(n):
        u = f / (n - 1); dx, dy = X - s / 2, Y - s / 2; a = np.arctan2(dy, dx); d = np.hypot(dx, dy); turn = (a + math.pi) / (2 * math.pi)
        tone = np.zeros((s, s)); alpha = np.zeros((s, s))
        if f < 4: # the skin tears, and what is left of it flies out in thinner and shorter arcs
            R = [15.5, 18.5, 21, 23][f] + 1.1 * np.sin(3 * a + f); w = [1.7, 1.5, 1.2, .8][f]
            torn = .5 + .5 * np.sin(a * 6 + 1.3 * np.sin(2 * a + 1))
            e = np.abs(d - R) / (w * (.55 + .6 * torn)); on = (e < 1) & (torn > [-1, .25, .5, .72][f])
            tone[on] = np.where(d < R, .92, .6)[on]; alpha[on] = 1
        if f == 0: # a last look at its inside
            on = d < 14; tone[on] = .62; alpha[on] = .2
        for ang, sp, r in drops:
            if f == 0: continue
            q = 14 + 12 * sp * (1 - (1 - u) ** 2); fall = 7 * u * u
            dot(tone, alpha, X, Y, s / 2 + math.cos(ang) * q, s / 2 + math.sin(ang) * q + fall, r * (1 - u) ** .6 + .3 * (u < .9), .75)
        out.append(paint(tone, alpha, GAS))
    save('bubble_pop', out)


def puff(name, cols, n=8, s=48, seed=5, dark=.0):
    X, Y = grid(s, s); out = []
    for f in range(n):
        u = f / (n - 1); dx, dy = X - s / 2, Y - s / 2; d = np.hypot(dx, dy) / (s / 2)
        R = .45 + .5 * (1 - (1 - u) ** 2)
        k = .6 * noise(X / 9 + u * 1.2, Y / 9 - u * 2, seed) + .4 * noise(X / 4.5 - u, Y / 4.5 - u * 2.4, seed + 1)
        body = R - d + (k - .5) * .75
        alpha = smooth(-.02, .3, body) * (1 - u) ** .8 * .85
        alpha *= smooth(u * .75 - .25, u * .75 + .05, k) # it comes apart from the inside
        alpha[d > .98] = 0
        tone = .28 + .5 * k + .25 * (-(dx + dy) / s) - dark
        out.append(paint(tone, alpha, cols, 6))
    save(name, out)


def crown(cols, name, n=9, w=128, h=56):
    """The sheet of mud thrown up all round where it lands: it rises in broad tongues, thins, and tears into drops."""
    X, Y = grid(w, h); rng = np.random.RandomState(9); out = []; x = np.arange(w) + .5
    lobes = [((i + .5) * w / 7 + rng.uniform(-3, 3), rng.uniform(.66, 1), rng.uniform(8, 11)) for i in range(7)]
    for f in range(n):
        u = f / (n - 1); up = math.sin(min(1, .16 + u * .84) * math.pi) ** .75 if u < 1 else 0
        y = h - Y; top = up * (.44 - .10 * u) * h * (1 + .10 * np.sin(x / w * 2 * math.pi * 3 + 1))
        ridge = np.zeros(w)
        for c, t, r in lobes:
            q = np.abs((x - c + w / 2) % w - w / 2) / (r * (1 - .3 * u))
            bulge = np.sqrt(np.clip(1 - q ** 2, 0, 1)) # round at its end, not a spike
            top = top + (up * t * h * .80 - top) * np.where(q < 1, bulge ** .8, 0) * (top < up * t * h * .80); ridge = np.maximum(ridge, bulge)
        top = np.convolve(np.r_[top[-3:], top, top[:3]], np.array([1, 2, 3, 4, 3, 2, 1]) / 16, 'valid')
        on = y < top[None, :]; edge = top[None, :] - y; slope = np.gradient(np.r_[top[-1:], top, top[:1]])[1:-1]
        streak = noise(X / 3.2, Y / 14 + u * 2.5, 12, 40)
        tone = .27 + .26 * streak + .15 * np.clip(slope, -1.5, 1.5)[None, :] / 1.5 + .12 * ridge[None, :] - .20 * smooth(16, 0, y)
        tone += .22 * smooth(3.4, 1.2, edge); tone[(edge < 1.3) & (slope[None, :] > -.4)] = .88
        alpha = np.where(on, 1., 0.)
        hole = noise(X / 6, Y / 8 + 9, 21, None) < .72 * max(0, u - .38) # it wears through, more and more
        hole[:, :6] &= u > .8; hole[:, -6:] &= u > .8
        alpha[hole & (edge > 2)] = 0
        if u > .5: alpha *= smooth(-4, 6, y - (u - .5) * 26 * noise(X / 7, Y * 0, 33, None))
        for i, (c, t, r) in enumerate(lobes): # and off each tongue of it come drops, up and then down again
            for j in range(4):
                v = u * 1.3 - .10 * j
                if v < .2 or v > 1.15: continue
                q = t * h * (.98 - .13 * j) * math.sin(min(1, v) * math.pi * .82) ** .8
                for sh in (-w, 0, w): dot(tone, alpha, X, Y, c + sh + (j - 1.5) * 7 * v, h - q - 3, (2.5 - .4 * j) * (1.1 - .5 * u), .6)
        out.append(paint(tone, alpha, cols))
    save('crown_' + name, out)


def wave(cols, name, n=6, w=128, h=28):
    """A low wave of mud seen from in front, its lip curling: the croak's ripple as it passes."""
    X, Y = grid(w, h); out = []; x = X / w * 2 * math.pi
    for f in range(n):
        p = f / n * 2 * math.pi; y = h - Y
        top = h * (.70 + .10 * np.sin(2 * x + p) + .045 * np.sin(5 * x - p + 1))
        e = top - y; on = e > 0; streak = noise(X / 4, Y / 9 + f, 31, 32)
        tone = .24 + .22 * streak + .10 * np.cos(2 * x + p + .9) - .12 * smooth(9, 0, y)
        tone += .40 * smooth(4.2, 1.6, e) - .20 * smooth(7.5, 5.5, e) * smooth(4, 5.5, e); tone[(e < 1.5)] = .86
        alpha = np.where(on, .25 + .75 * smooth(0, 8, y), 0)
        for i in range(7):
            c = (i * w / 7 + 5 * math.sin(p + i * 2.1)) % w; q = .5 + .5 * math.sin(p + i * 1.7)
            for sh in (-w, 0, w): dot(tone, alpha, X, Y, c + sh, h * .2 - q * 3, 1.1 + 1.1 * (1 - q), .7)
        out.append(paint(tone, alpha, cols))
    save('wave_' + name, out)


def ripple(cols, name, w=96, h=24):
    """One ripple on wet mud, seen from above: across is round the ring, down is inwards. Broad and soft, its light on top."""
    X, Y = grid(w, h); x = X / w * 2 * math.pi
    y = Y - h * .36 - .8 * np.sin(2 * x) - .4 * np.sin(5 * x + 1)
    crest = np.exp(-(y / 3.2) ** 2); trough = np.exp(-((y - 5.5) / 2.6) ** 2); second = .55 * np.exp(-((y - 10.5) / 2) ** 2)
    k = noise(X / 6, Y / 3, 41, 16); shine = np.exp(-((y + .9) / 1.1) ** 2) * smooth(.3, .55, k)
    tone = .10 + .52 * crest + .30 * second + .34 * shine - .06 * trough + .08 * (k - .5)
    alpha = np.maximum.reduce([crest * 1.0, second * 1.1, trough * .7])
    save('ripple_' + name, [paint(tone, alpha, cols, 7)])


def splats(cols, name, s=40):
    X, Y = grid(s, s); out = []
    for f in range(4):
        rng = np.random.RandomState(50 + f); dx, dy = X - s / 2, Y - s / 2; a = np.arctan2(dy, dx); d = np.hypot(dx, dy)
        R = 9 + 2 * np.sin(3 * a + f) + 5.5 * noise((a + math.pi) / (2 * math.pi) * 9, np.full_like(a, f + .5), 60, 9) ** 2 * 2
        e = R - d; tone = .30 + .10 * noise(X / 4, Y / 4, 61) + .0 * e; alpha = np.where(e > 0, .95, 0.)
        lip = (e > 0) & (e < 1.8); tone[lip] = np.where((dx + dy)[lip] < 0, .72, .16)
        g = (np.hypot(dx + 3, dy + 3.5) < 2.2) | (np.hypot(dx - 1, dy + 4.5) < 1); tone[g] = .97
        for i in range(6):
            q = rng.uniform(0, 6.28); r = rng.uniform(13, 18); dot(tone, alpha, X, Y, s / 2 + math.cos(q) * r, s / 2 + math.sin(q) * r, rng.uniform(1, 2.3), .45)
        out.append(paint(tone, alpha, cols))
    save('splat_' + name, out)


def blobs(cols, name, s=14):
    X, Y = grid(s, s); out = []
    for f in range(4):
        dx, dy = X - s / 2, Y - s / 2; p = f / 4 * 2 * math.pi; a = np.arctan2(dy, dx)
        R = 4.6 * (1 + .2 * np.cos(2 * a + p) + .1 * np.cos(3 * a - p)); d = np.hypot(dx, dy) / R
        tone = .55 - .4 * d - .26 * (dx + dy) / 5; tone[(np.hypot(dx + 1.6, dy + 1.8) < 1.2)] = .99
        out.append(paint(tone, np.where(d < 1, 1., 0.), cols))
    save('blob_' + name, out)


def shadow(s=112):
    """The shadow of something with four splayed legs, from above; its head is up."""
    X, Y = grid(s, s); dx, dy = (X - s / 2) / (s / 2), (Y - s / 2) / (s / 2); f = np.zeros((s, s))

    def oval(cx, cy, rx, ry, t=0):
        c, q = math.cos(t), math.sin(t); u, v = dx - cx, dy - cy; u, v = u * c + v * q, v * c - u * q
        return np.clip(1.25 - np.hypot(u / rx, v / ry), 0, 1) * 4
    for o in [(0, .06, .40, .50), (0, -.42, .30, .28), (0, .6, .1, .3)]: f = np.maximum(f, oval(*o))
    for m in (-1, 1):
        for o in [(m * .5, -.22, .26, .11, m * -.55), (m * .70, -.42, .16, .10, m * -.9), (m * .5, .42, .30, .13, m * .5), (m * .72, .62, .20, .10, m * .9)]: f = np.maximum(f, oval(*o))
    a = np.clip(f, 0, 1)
    save('mire_shadow', [paint(np.full((s, s), .02), .72 * a, ['0C0A0C'], 6)])


def tongue(w=48, h=48):
    """Wound round a tube: across is round it (its top in the middle), down is along it."""
    X, Y = grid(w, h); x = X / w * 2 * math.pi - math.pi
    lit = .5 + .5 * np.cos(x)
    tone = .18 + .42 * lit + .035 * np.sin(Y / h * 2 * math.pi * 4 + 1.2 * np.cos(x))
    groove = np.exp(-(x / .16) ** 2); tone -= .20 * groove
    for i in range(26): # small bumps, each with its own light
        cx, cy = (i * 17.3) % w, (i * 11.9 + 3) % h
        for sx in (-w, 0, w):
            for sy in (-h, 0, h):
                d = np.hypot(X - cx - sx, Y - cy - sy); tone[d < 1.9] += .10; tone[np.hypot(X - cx - sx - 1, Y - cy - sy - 1) < 1] -= .14
    wet = (np.abs(x + .75 + .12 * np.sin(Y / h * 2 * math.pi * 2)) < .17) & (np.sin(Y / h * 2 * math.pi * 3) > -.55)
    tone[wet] = .97
    save('tongue', [paint(np.clip(tone, 0, .99), np.ones((h, w)), FLESH)])


def slime(w=24, h=64):
    """The streak its tongue leaves in the air's place on the ground: where it will go."""
    X, Y = grid(w, h); y = Y / h * 2 * math.pi; mid = w / 2 + 1.6 * np.sin(y) + .8 * np.sin(3 * y)
    R = 5.6 + 1.7 * np.sin(2 * y + 1) + 1.1 * np.sin(5 * y); d = np.abs(X - mid) / R
    tone = .45 + .2 * noise(X / 4, Y / 5, 71) - .1 * d; alpha = np.where(d < 1, .62, 0.)
    lip = (d < 1) & (d > .74); tone[lip] = .28; alpha[lip] = .9
    g = (np.abs(X - mid + R * .35) < .9) & (np.sin(4 * y) > -.2); tone[g] = .97; alpha[g] = .95
    for i in range(5): dot(tone, alpha, X, Y, w / 2 + (9.5 if i % 2 else -9.5), (i + .5) * h / 5, 1.5, .6)
    save('slime', [paint(tone, alpha, SLIME)])


def drool(n=4, w=10, h=28):
    X, Y = grid(w, h); out = []
    for f in range(n):
        L = 9 + 5.5 * f; r = np.where(Y < L - 4, .7 + 1.3 * np.exp(-Y / 3), 0); d = np.abs(X - w / 2)
        tone = np.where(d < r, .72, 0.); alpha = np.where(d < r, .8, 0.); dot(tone, alpha, X, Y, w / 2, L - 3, 2.6, .85)
        out.append(paint(tone, alpha, SLIME))
    save('drool', out)


def slash(cols, name, w=128, h=24):
    """The way a blade went: across from its tail to its tip, down from its outer edge to its inner one."""
    X, Y = grid(w, h); u = X / w; v = Y / h
    body = np.sin(np.clip(u, 0, 1) ** 1.6 * math.pi) ** .55 # thin at its tail, broad near its tip
    lines = noise(X / 34, Y / 1.6, 81); d = v / np.maximum(body, .02)
    tone = 1.02 - .85 * d + .22 * (lines - .5) + .12 * u
    alpha = np.where(d < 1, np.clip(1.25 - d * .95, 0, 1) * (.25 + .75 * u ** .7), 0)
    alpha *= np.where((lines < .36) & (d > .3), .35, 1)
    edge = (d < .16); tone[edge] = .99; alpha[edge] = np.minimum(1, .45 + u)[edge]
    save('slash_' + name, [paint(np.clip(tone, 0, .99), alpha, cols, 6)])


def claws(cols, name, w=128, h=40):
    """Three of them, side by side."""
    X, Y = grid(w, h); tone = np.zeros((h, w)); alpha = np.zeros((h, w))
    for i in range(3):
        a, b = [(.10, .92), (0, 1), (.07, .86)][i]; u = np.clip((X / w - a) / (b - a), 0, 1); c = h * (i + .5) / 3
        wide = 5.6 * np.sin(u ** 1.5 * math.pi) ** .7; d = np.abs(Y - c - 1.2 * np.sin(u * 3)) / np.maximum(wide, .01); on = d < 1
        tone[on] = (1.05 - .8 * d)[on]; alpha[on] = np.clip(.35 + u, 0, 1)[on]
    save('claws_' + name, [paint(np.clip(tone, 0, .99), alpha, cols, 6)])


def leaves(cols, name, n=8, s=14):
    """A leaf as it turns over and over; a straw or a feather is only longer."""
    X, Y = grid(s, s); out = []; long_ = name in ('straw', 'feather')
    for f in range(n):
        p = f / n * 2 * math.pi; t = .8 + .35 * math.sin(p); c, q = math.cos(t), math.sin(t)
        x, y = (X - s / 2) * c + (Y - s / 2) * q, (Y - s / 2) * c - (X - s / 2) * q
        half = 6.2; wide = (1.1 if name == 'straw' else 2.2 if long_ else 3.7) * (.28 + .72 * abs(math.cos(p)))
        u = np.clip(x / half, -1, 1); edge = wide * np.sqrt(1 - u ** 2) * (1 if name == 'straw' else 1 - .25 * u)
        on = (np.abs(x) < half) & (np.abs(y) < np.maximum(edge, .55))
        up = math.cos(p) > 0; tone = (.62 if up else .36) - .16 * np.sign(y) * (1 if up else -1) + .1 * u
        vein = np.abs(y) < .5; tone = np.where(vein, tone + .22, tone)
        out.append(paint(np.clip(tone, .02, .99), np.where(on, 1., 0.), cols))
    save('leaf_' + name, out)


def roots(cols, name, n=4, w=28, h=56):
    """Something that has come up out of the ground, bent and pointed; ice is straight and has faces."""
    X, Y = grid(w, h); out = []
    for f in range(n):
        rng = np.random.RandomState(90 + f); tone = np.zeros((h, w)); alpha = np.zeros((h, w)); y = (h - Y) / h
        parts = [(0, 1, 5.2)] + [(rng.uniform(-6, 6), rng.uniform(.4, .72), rng.uniform(2.4, 3.6)) for _ in range(3)]
        for off, tall, wide in parts[::-1]:
            u = y / tall; b = rng.uniform(-1, 1)
            mid = w / 2 + off * (1 + .5 * u) + (0 if name == 'ice' else 3.2 * np.sin(u * 3.2 + f * 2 + off) * u + 2.2 * b * u ** 2)
            if name == 'ice': mid = mid + 3 * b * u
            r = wide * np.clip(1 - u, 0, 1) ** (.9 if name == 'ice' else .7); d = (X - mid) / np.maximum(r, .01); on = (np.abs(d) < 1) & (u < 1)
            if name == 'ice': t = np.where(d < -.15, .86, np.where(d < .45, .55, .28)) + .12 * u; t = np.where(np.abs(d + .15) < .13, .99, t)
            else:
                t = .52 - .36 * d + .20 * (noise(X / 1.6, Y / 7, 95 + f) - .5) + .1 * u
                if name == 'root': t = np.where((np.sin(Y * .9 + 3 * d + off) > .93), t - .2, t)
            tone[on] = np.clip(t, .02, .99)[on]; alpha[on] = 1
        if name == 'vine': # with leaves on it
            for i in range(9):
                yy = rng.uniform(.12, .85); xx = w / 2 + rng.uniform(-7, 7) * (1 - .5 * yy); d = np.hypot((X - xx) / 3.4, (Y - h * (1 - yy)) / 2.1)
                on = d < 1; tone[on] = np.clip(.8 - .3 * d + .15 * (X - xx) / 3, .1, .99)[on]; alpha[on] = 1
        out.append(paint(tone, alpha, cols))
    save('root_' + name, out)


def crack(cols, name, w=96, h=32):
    """Broken ground, along: it goes on at its ends."""
    X, Y = grid(w, h); x = X / w * 2 * math.pi
    y = Y - h / 2 - 3.4 * np.sin(2 * x) - 2.2 * np.sin(5 * x + 1) - 1.4 * np.abs(((X / 6) % 2) - 1) * np.sign(np.sin(3 * x))
    half = 3.4 + 1.4 * np.sin(3 * x + 2) + .9 * np.sin(8 * x); d = np.abs(y) / half
    tone = .02 + .16 * d; alpha = np.where(d < 1, 1., 0.)
    lip = (d >= 1) & (d < 1.75); tone[lip] = np.where(y < 0, .80, .46)[lip]; alpha[lip] = .85
    for i in range(8):
        c = (i + .5) * w / 8; side = 1 if i % 2 else -1; L = 7 + 3 * math.sin(i * 2.7)
        for sh in (-w, 0, w):
            q = (y * side - 2) / L; on = (q > 0) & (q < 1) & (np.abs(X - c - sh - side * 4 * q * L / 8) < 1.3 * (1 - q) + .3)
            tone[on] = .05; alpha[on] = 1
    if name == 'fire': tone = np.where(d < 1, .98 - .5 * d, np.where(lip, .30, .5)); alpha = np.maximum(alpha, .55 * smooth(3.4, 1.4, d))
    save('crack_' + name, [paint(np.clip(tone, 0, .99), alpha, cols, 6)])


def spiral(cols, name, s=128):
    """What a whirl looks like from above, drawn in towards its middle."""
    X, Y = grid(s, s); dx, dy = X - s / 2, Y - s / 2; d = np.hypot(dx, dy) / (s / 2); a = np.arctan2(dy, dx)
    arm = .5 + .5 * np.sin(3 * a + 9 * np.log(d + .08)); fine = noise((a / (2 * math.pi) + 1.5 * np.log(d + .1)) * 18 % 18, d * 9, 101, 18)
    tone = .20 + .55 * arm * (.35 + .65 * d) + .22 * (fine - .5) - .25 * smooth(.35, 0, d)
    tone[arm > .955] = .94
    alpha = (.35 + .6 * arm) * smooth(1, .86, d + .08 * (fine - .5)); alpha = np.maximum(alpha, smooth(.3, .12, d))
    save('spiral_' + name, [paint(np.clip(tone, 0, .99), alpha, cols, 6)])


def glow(cols, name, n=2, s=32):
    """A soft light, and a small hard one with rays."""
    X, Y = grid(s, s); dx, dy = X - s / 2, Y - s / 2; d = np.hypot(dx, dy) / (s / 2)
    soft = paint(np.clip(1.05 - d, 0, .99), smooth(1, .05, d) ** 1.2 * .9, cols, 9)
    ray = np.maximum(np.clip(1 - np.abs(dx) / 1.6, 0, 1) * smooth(15, 2, np.abs(dy)), np.clip(1 - np.abs(dy) / 1.6, 0, 1) * smooth(15, 2, np.abs(dx)))
    v = np.maximum(ray, smooth(6, 2.5, np.hypot(dx, dy)))
    save('glow_' + name, [soft, paint(np.clip(.35 + .7 * v, 0, .99), v, cols, 6)])


def flakes(n=4, s=9):
    out = []; X, Y = grid(s, s); dx, dy = np.abs(X - s / 2), np.abs(Y - s / 2)
    for f in range(n):
        on = [np.maximum(dx, dy) < 1.4, (np.minimum(dx, dy) < .6) & (np.maximum(dx, dy) < 3.1), (dx + dy < 2.2) | ((np.abs(dx - dy) < .6) & (dx < 3.2)),
              (np.minimum(dx, dy) < .6) | ((np.abs(dx - dy) < .6) & (dx < 3.2))][f]
        out.append(paint(np.where(dx + dy < 2, .99, .8), np.where(on, 1., 0.), STUFF['snow']))
    save('flake', out)


def eyes(w=36, h=14):
    """Two slit eyes in the dark, and shut."""
    X, Y = grid(w, h); out = []
    for f in range(2):
        tone = np.zeros((h, w)); alpha = np.zeros((h, w))
        for m in (-1, 1):
            x = (X - w / 2) * m - 9.5; y = Y - h / 2 - .28 * x * -1; d = np.hypot(x / 6.5, y / (4.4 if f == 0 else 1))
            halo = np.hypot(x / 9, y / 7); on = halo < 1; alpha[on] = np.maximum(alpha[on], .3); tone[on] = np.maximum(tone[on], .3)
            on = d < 1; tone[on] = (.95 - .45 * d)[on]; alpha[on] = 1
            if f == 0: on = (np.abs(x) < 1.1) & (d < .85); tone[on] = 0
        out.append(paint(tone, alpha, ['140A02'] + LIGHT['gold']))
    save('eyes', out)


def flame(cols, name, n=8, w=28, h=44):
    """A tongue of fire, from its foot up: it licks from side to side, narrows, and lets go of its tip."""
    X, Y = grid(w, h); out = []
    for f in range(n):
        p = f / n; y = (h - Y) / h; q = 2 * math.pi
        k = noise(X / 5, Y / 7 + p * 8, 111, None) * .5 + noise(X / 3, Y / 4 + p * 16, 112, None) * .5
        mid = w / 2 + (2.0 * np.sin(q * (y * 1.1 - p)) + 1.4 * np.sin(q * (y * 2.3 - 2 * p) + 1)) * y * 1.6
        tall = .84 + .10 * math.sin(q * p)
        half = 9.6 * np.clip(1 - (y / tall) ** 1.5, 0, 1) ** .8 * (.72 + .5 * np.sin(np.clip(y * 2.6 + .5, 0, math.pi)))
        d = np.abs(X - mid) / np.maximum(half, .01) + (k - .5) * (.35 + .8 * y)
        on = (d < 1) & (y < tall)
        tone = 1.06 - .74 * np.clip(d, 0, 1) - .42 * y + .10 * (k - .5); alpha = np.where(on, np.where(d > .8, .7, 1), 0.)
        for i in range(3): # sparks it lets go of
            u = (p + i / 3) % 1; dot(tone, alpha, X, Y, w / 2 + 6 * math.sin(i * 2.4 + u * 3), h * (.42 - .40 * u), 1.7 * (1 - u) + .3, .75)
        out.append(paint(np.clip(tone, .02, .99), alpha, cols, 6))
    save('flame_' + name, out)


def ember(cols, name='ember', n=4, s=24):
    """A rock out of a vent: a dark crust with the heat showing through its cracks, turning over."""
    X, Y = grid(s, s); out = []
    for f in range(n):
        p = f / n * 2 * math.pi; dx, dy = X - s / 2, Y - s / 2; a = np.arctan2(dy, dx); d = np.hypot(dx, dy)
        R = 8.6 + 1.1 * np.cos(3 * a + p) + .8 * np.cos(5 * a - p + 1); u, v = dx * math.cos(p) - dy * math.sin(p), dx * math.sin(p) + dy * math.cos(p)
        k = np.abs(noise(u / 4.2 + 9, v / 4.2 + 9, 121) - .5) * 2; hot = smooth(.20, .05, k); on = d < R
        tone = np.where(hot > .3, .62 + .37 * hot, .20 - .012 * (dx + dy)); rim = on & (d > R - 1.6); tone[rim] = np.maximum(tone[rim], .52)
        halo = smooth(s / 2, R.mean(), d) * .5; alpha = np.where(on, 1., halo); tone = np.where(on, tone, .5)
        out.append(paint(np.clip(tone, .02, .99), alpha, cols, 6))
    save(name, out)


def hand(cols, n=3, w=40, h=56):
    """A hand of soul fire out of the ground: spread, closing, shut."""
    X, Y = grid(w, h); out = []
    for f in range(n):
        shut = f / (n - 1); field = np.full((h, w), 9.); y0 = h

        def limb(x0, y0, x1, y1, r0, r1):
            vx, vy = x1 - x0, y1 - y0; t = np.clip(((X - x0) * vx + (Y - y0) * vy) / (vx * vx + vy * vy + 1e-6), 0, 1)
            return np.hypot(X - x0 - vx * t, Y - y0 - vy * t) / (r0 + (r1 - r0) * t)
        parts = [limb(w / 2, h + 3, w / 2, 36, 5.2, 4.0), limb(w / 2 - 2.5, 33, w / 2 + 2.5, 33, 5.6, 5.4)]
        for i in range(5):
            side = (i - 2) / 2; ang = side * (.80 - .55 * shut) + (0 if i else -.35 * (1 - shut)); L = [9, 13, 14.5, 13, 9][i] * (1 - .25 * shut)
            bx, by = w / 2 + side * 6.4, 30 + abs(side) * 2.5; mx, my = bx + math.sin(ang) * L * .6, by - math.cos(ang) * L * .6
            bend = ang - side * (.5 + 1.9 * shut); ex, ey = mx + math.sin(bend) * L * .75, my - math.cos(bend) * L * (.75 - .5 * shut)
            parts += [limb(bx, by, mx, my, 2.4, 2.0), limb(mx, my, ex, ey, 2.0, .7)]
        d = np.minimum.reduce(parts); k = noise(X / 4, Y / 6 + f * 3, 131)
        on = d < 1; tone = .98 - .62 * d + .2 * (k - .5); alpha = np.where(on, .95, .55 * smooth(1.9, 1, d + .5 * (k - .5))); tone = np.where(on, tone, .34)
        alpha *= smooth(h + 1, h - 9, Y)
        out.append(paint(np.clip(tone, .05, .99), alpha, cols, 6))
    save('hand', out)


def beam(cols, name, w=64, h=24):
    """Light, along: it goes on at its ends."""
    X, Y = grid(w, h); d = np.abs(Y - h / 2) / (h / 2); x = X / w * 2 * math.pi
    k = .5 + .25 * np.sin(2 * x + 9 * d) + .25 * np.sin(3 * x - 5 * d + 1)
    alpha = np.maximum(smooth(.24, .10, d), .55 * smooth(1, .1, d) * (.65 + .5 * k)); tone = np.clip(1.04 - .75 * d, .2, .99)
    save('beam_' + name, [paint(tone, alpha, cols, 8)])


def ray(cols, w=96, h=24):
    """One ray of the sun, from where it leaves it on the left: it narrows to nothing and breaks up into motes."""
    X, Y = grid(w, h); u = X / w; half = (h / 2 - 1) * np.sqrt(np.clip(1 - u, 0, 1)) * (.38 + .62 * smooth(0, .25, u))
    d = np.abs(Y - h / 2 + .6 * np.sin(X * .21)) / np.maximum(half, .3)
    seed = np.abs(np.sin(np.floor(X / 2) * 12.9898 + np.floor(Y / 2) * 78.233) * 43758.5453) % 1
    alpha = np.maximum(smooth(.42, .2, d), .6 * smooth(1, .15, d)) * (1 - u) ** .55 * smooth(0, .08, u)
    alpha = np.where(seed < (u - .55) * 1.7, 0, alpha); tone = np.clip(1.05 - .6 * d - .35 * u, .2, .99)
    save('ray', [paint(tone, alpha, cols, 8)])


def caps(n=2, s=24):
    """A spore cap on the ground: closed, and ripe."""
    X, Y = grid(s, s); out = []; cols = ['0A2A2C', '10484A', '17746E', '27A890', '62DDB4', 'B0FAD6', 'F2FFF4']
    for f in range(n):
        tone = np.zeros((s, s)); alpha = np.zeros((s, s)); r = 8 + 1.8 * f
        stem = (np.abs(X - s / 2) < 2.4 + .6 * np.sin(Y)) & (Y > 13); tone[stem] = np.where(X < s / 2, .62, .42)[stem]; alpha[stem] = 1
        d = np.hypot((X - s / 2) / r, (Y - 14) / (r * .95)); on = (d < 1) & (Y < 15.2); tone[on] = (.40 + .16 * f - .3 * (X - s / 2) / s - .02 * (Y - 5))[on]; alpha[on] = 1
        for cx, cy, q in [(-3.6, 10, 1.7), (1.4, 7.6, 1.5), (4.6, 11, 1.4), (-.6, 12, 1.1)]:
            g = np.hypot(X - s / 2 - cx, Y - cy) < q + .4 * f; g &= on; tone[g] = .82 + .16 * f
        lip = on & (Y > 13.6); tone[lip] = .18 + .7 * f
        out.append(paint(np.clip(tone, .02, .99), alpha, cols))
    save('cap', out)


def mammoth(n=4, w=88, h=64):
    """A ghost of the herd, running to the right: all light at its edges and hardly there inside."""
    X, Y = grid(w, h); out = []; cols = ['3E6E9E', '6C9CC6', '9CC4E2', 'C8E2F4', 'EAF6FF', 'FFFFFF']
    for f in range(n):
        p = f / n * 2 * math.pi; bob = 1.5 * math.sin(p); ds = []

        def oval(cx, cy, rx, ry, t=0):
            c, q = math.cos(t), math.sin(t); u, v = X - cx, Y - cy - bob; u, v = u * c + v * q, v * c - u * q; ds.append(np.hypot(u / rx, v / ry))

        def limb(x0, y0, x1, y1, r0, r1, b=1):
            vx, vy = x1 - x0, y1 - y0; Yb = Y - bob * b; t = np.clip(((X - x0) * vx + (Yb - y0) * vy) / (vx * vx + vy * vy + 1e-6), 0, 1); ds.append(np.hypot(X - x0 - vx * t, Yb - y0 - vy * t) / (r0 + (r1 - r0) * t))
        oval(34, 27, 23, 14, .10); oval(48, 21, 13, 13); oval(63, 22, 10.5, 11); oval(62, 12, 7, 6)
        for i, x in enumerate((19, 27, 45, 52)):
            q = p + [0, math.pi, math.pi * 1.2, .2][i]; kx = x + 5 * math.sin(q); limb(x, 34, kx, 46, 5.4, 4.2); limb(kx, 46, x + 9 * math.sin(q - .5), 58 - 4 * max(0, math.cos(q)), 4.2, 4.0, 0)
        limb(70, 26, 74, 38, 4.0, 3.0); limb(74, 38, 71 + 2 * math.sin(p), 48, 3.0, 2.0)
        limb(11, 24, 6, 34 + 2 * math.sin(p), 1.6, 1.0)
        d = np.minimum.reduce(ds); hair = noise(X / 2.2, Y / 8, 141); fringe = d + .16 * (hair - .5) * (Y > 26)
        on = fringe < 1; edge = on & (fringe > .80); tone = .34 + .30 * hair - .10 * (Y - 30) / 30; alpha = np.where(on, .50 + .22 * hair, .30 * smooth(1.35, 1, fringe))
        tone[edge] = .78; alpha[edge] = .92
        ds.clear(); limb(68, 31, 77, 41, 2.3, 2.0); limb(77, 41, 85, 38, 2.0, 1.4); limb(85, 38, 86, 32, 1.4, .8); t = np.minimum.reduce(ds) < 1; tone[t] = .99; alpha[t] = 1
        ear = np.hypot((X - 57) / 4, (Y - 23 - bob) / 6) < 1; tone[ear] = .5; alpha[ear] = .85
        e = np.hypot(X - 67, Y - 19 - bob) < 1.6; tone[e] = .99; alpha[e] = 1
        out.append(paint(np.clip(tone, .02, .99), alpha, cols, 8))
    save('mammoth', out)
    # And from in front.
    w, h = 56, 64; X, Y = grid(w, h); out = []
    for f in range(n):
        p = f / n * 2 * math.pi; bob = 1.5 * math.sin(p); cx = w / 2; ds = [np.hypot((X - cx) / 17, (Y - 30 - bob) / 17), np.hypot((X - cx) / 11.5, (Y - 20 - bob) / 13), np.hypot((X - cx) / 7, (Y - 9 - bob) / 6)]
        for m in (-1, 1):
            up = 5 * max(0, m * math.sin(p)); ds += [np.hypot((X - cx - m * 10) / 5.2, np.maximum(0, np.abs(Y - 48 + up / 2) - 8) / 5.2), np.hypot((X - cx - m * 13) / 5, (Y - 21 - bob) / 7.5)]
        ds.append(np.hypot((X - cx - 1.5 * np.sin(Y / 6 + p)) / 3.4, np.maximum(0, np.abs(Y - 36 - bob) - 10) / 3.4))
        d = np.minimum.reduce(ds); hair = noise(X / 2.2, Y / 8, 142); on = d < 1; edge = on & (d > .80); tone = .34 + .3 * hair - .1 * (Y - 30) / 30; alpha = np.where(on, .50 + .22 * hair, .3 * smooth(1.35, 1, d)); tone[edge] = .74; alpha[edge] = .9
        for m in (-1, 1):
            a = np.arctan2(Y - 34 - bob, (X - cx) * m - 6); r = np.hypot((X - cx) * m - 6, Y - 34 - bob); t = (np.abs(r - 9) < 1.9) & (a > -.7) & (a < 2.4); tone[t] = .99; alpha[t] = 1
            e = np.hypot(X - cx - m * 6, Y - 19 - bob) < 1.6; tone[e] = .99; alpha[e] = 1
        out.append(paint(np.clip(tone, .02, .99), alpha, cols, 8))
    save('mammoth_front', out)


def plume(w=64, h=20):
    """A flight feather thrown like a knife, its point to the right."""
    X, Y = grid(w, h); u = X / w; y = Y - h / 2 - 1.6 * np.sin(u * 2.6); half = 7.2 * np.sin(np.clip(u * 1.02 + .02, 0, 1) ** .75 * math.pi) ** .6 * (1 - .15 * u)
    half = np.where(u < .16, .9, half); d = np.abs(y) / np.maximum(half, .01); on = d < 1
    barb = ((X - np.abs(y) * 1.5) % 5) < .9; split = barb & (d > .55) & (noise(X / 6, Y / 9, 151) > .55)
    tone = .72 - .18 * np.sign(y) - .12 * d + .14 * u; tone = np.where(barb, tone - .14, tone); tone = np.where((u > .72) & (d > .1), tone - .34, tone); tone[np.abs(y) < .8] = .97
    # Highwing's own: dark blue, and pink towards the end it is thrown from.
    al = np.where(on & ~split, 1., 0.); tone = np.clip(tone, .02, .99)
    blue = paint(tone, al, ['0C1024', '161D3E', '24305C', '37497F', '5C74AE', 'B9CBEE']); pink = paint(tone, al, ['5A1236', '8E1F55', 'C93A78', 'F0609A', 'FF9CC2', 'FFE3EF'])
    save('plume', [np.where(((u < .42 + .05 * np.sin(y * 2)) & on)[..., None], pink, blue)])


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    bubble(); pop(); puff('gas', GAS); shadow(); tongue(); slime(); drool(); flakes(); eyes()
    for name, cols in STUFF.items():
        crown(cols, name); wave(cols, name); ripple(cols, name); splats(cols, name); blobs(cols, name); puff('mist_' + name, cols, seed=15, dark=.05)
    for name in ('earth', 'clay', 'sand', 'dust'): crack(STUFF[name], name)
    crack(LIGHT['fire'], 'fire')
    for name in ('fire', 'soul'): flame(LIGHT[name], name)
    ember(STUFF['magma']); hand(LIGHT['soul']); caps(); mammoth(); plume(); ray(LIGHT['gold'])
    for name in ('gold', 'soul', 'green'): beam(LIGHT[name], name)
    for name in ('sand', 'dust', 'water'): spiral(STUFF[name], name)
    for name, cols in LEAVES.items(): leaves(cols, name)
    for name, cols in WOOD.items(): roots(cols, name)
    for name, cols in LIGHT.items(): slash(cols, name); claws(cols, name); glow(cols, name)
