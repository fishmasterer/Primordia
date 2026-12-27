#!/usr/bin/env python3
"""Draws the sheets the apexes' effects are made of (core/fx): frames side by side, every colour from a short ramp.

    python3 tools/art/make_apex_fx.py

Sheets that go round something (crown, wave, ripple, tongue, slime) meet at their left and right edges.
"""
import math, os
import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '../../src/main/resources/assets/primordia/textures/fx')
MUD = ['1C1615', '2B2220', '3D302B', '54423A', '6F584B', '93796A', 'C9B4A2']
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


def crown(n=9, w=128, h=56):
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
        out.append(paint(tone, alpha, MUD))
    save('mud_crown', out)


def wave(n=6, w=128, h=28):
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
        out.append(paint(tone, alpha, MUD))
    save('mud_wave', out)


def ripple(w=96, h=24):
    """One ripple on wet mud, seen from above: across is round the ring, down is inwards. Broad and soft, its light on top."""
    X, Y = grid(w, h); x = X / w * 2 * math.pi
    y = Y - h * .36 - .8 * np.sin(2 * x) - .4 * np.sin(5 * x + 1)
    crest = np.exp(-(y / 3.2) ** 2); trough = np.exp(-((y - 5.5) / 2.6) ** 2); second = .55 * np.exp(-((y - 10.5) / 2) ** 2)
    k = noise(X / 6, Y / 3, 41, 16); shine = np.exp(-((y + .9) / 1.1) ** 2) * smooth(.3, .55, k)
    tone = .10 + .52 * crest + .30 * second + .34 * shine - .06 * trough + .08 * (k - .5)
    alpha = np.maximum.reduce([crest * 1.0, second * 1.1, trough * .7])
    save('mud_ripple', [paint(tone, alpha, MUD, 7)])


def splats(s=40):
    X, Y = grid(s, s); out = []
    for f in range(4):
        rng = np.random.RandomState(50 + f); dx, dy = X - s / 2, Y - s / 2; a = np.arctan2(dy, dx); d = np.hypot(dx, dy)
        R = 9 + 2 * np.sin(3 * a + f) + 5.5 * noise((a + math.pi) / (2 * math.pi) * 9, np.full_like(a, f + .5), 60, 9) ** 2 * 2
        e = R - d; tone = .30 + .10 * noise(X / 4, Y / 4, 61) + .0 * e; alpha = np.where(e > 0, .95, 0.)
        lip = (e > 0) & (e < 1.8); tone[lip] = np.where((dx + dy)[lip] < 0, .72, .16)
        g = (np.hypot(dx + 3, dy + 3.5) < 2.2) | (np.hypot(dx - 1, dy + 4.5) < 1); tone[g] = .97
        for i in range(6):
            q = rng.uniform(0, 6.28); r = rng.uniform(13, 18); dot(tone, alpha, X, Y, s / 2 + math.cos(q) * r, s / 2 + math.sin(q) * r, rng.uniform(1, 2.3), .45)
        out.append(paint(tone, alpha, MUD))
    save('mud_splat', out)


def blobs(s=14):
    X, Y = grid(s, s); out = []
    for f in range(4):
        dx, dy = X - s / 2, Y - s / 2; p = f / 4 * 2 * math.pi; a = np.arctan2(dy, dx)
        R = 4.6 * (1 + .2 * np.cos(2 * a + p) + .1 * np.cos(3 * a - p)); d = np.hypot(dx, dy) / R
        tone = .55 - .4 * d - .26 * (dx + dy) / 5; tone[(np.hypot(dx + 1.6, dy + 1.8) < 1.2)] = .99
        out.append(paint(tone, np.where(d < 1, 1., 0.), MUD))
    save('mud_blob', out)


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


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    bubble(); pop(); puff('gas', GAS); puff('mud_mist', MUD, seed=15, dark=.05); crown(); wave(); ripple(); splats(); blobs(); shadow(); tongue(); slime(); drool()
