#!/usr/bin/env python3
"""The pictures of the long sleep (docs/land-opening.md): the shell from inside. A round of warm light, the roots woven over
it, the light that runs in some of them, and the wall with no hole, a small one and one wide enough for a face. Writes
textures/moment/sleep_*.png."""
import math, os
import numpy as np
from PIL import Image
from make_opening import noise, save, OUT

W, H = 384, 216
# The middle of the holes, and half their height, in dots.
HOLES = {1: 24, 2: 58}
CX, CY = 194, 104

y, x = np.mgrid[0:H, 0:W]


def cloud(x, y, f, s):
    """Three sizes of noise in one."""
    return (noise(x * f, y * f, s) * 4 + noise(x * f * 2.1, y * f * 2.1, s + 1) * 2 + noise(x * f * 4.3, y * f * 4.3, s + 2)) / 7


def light():
    r = np.hypot((x - 196) * .8, y - 92)
    g = np.exp(-(r / 96) ** 2)
    n = cloud(x + 300, y + 300, .045, 3)
    return np.stack([26 + 222 * g, 12 + 128 * g, 12 + 52 * g], -1) / 255 * (.76 + .38 * n)[..., None], g


def roots():
    out = np.ones((H, W, 3))
    for s, f, t, k in ((8, .016, .024, .50), (21, .026, .019, .58), (33, .05, .015, .72)):
        v = np.abs(cloud(x + 900, (y + 500) * 1.5, f, s) - .5)
        out = np.where((v < t)[..., None], out * [k, k * .82, k * .8], out)
        out = np.where(((v >= t) & (v < t * 1.35))[..., None], out * .88, out)  # the shade beside a root
    return out


def seams():
    k = np.zeros((H, W))
    for s in (51, 64):
        k = np.maximum(k, np.exp(-((cloud(x + 200, (y + 100) * 1.4, .014, s) - .5) / .0052) ** 2))
    return k


def steps(rgb):
    return np.round(rgb * 51) / 51


def rim(size):
    """How far each dot is outside the hole's ragged edge."""
    dx, dy = (x - CX) * .72, y - CY
    a = np.arctan2(dy, dx)
    jag = lambda s, f: np.abs((a * f / math.pi + s) % 2 - 1) - .5
    return np.hypot(dx, dy) - size * (1 + .29 * jag(.3, 5) + .2 * jag(.8, 11) + .12 * jag(.1, 4))


def cracks(size, d):
    """Lit cracks that run out from the hole and turn as they go."""
    rng = np.random.default_rng(7)
    out = np.zeros((H, W))
    for k in range(9 if size < 40 else 13):
        a = k / (9 if size < 40 else 13) * 6.283 + rng.normal() * .2
        px, py = CX + size * .9 * math.cos(a) / .72, CY + size * .9 * math.sin(a)
        n = int(rng.integers(30, 95))
        for s in range(n):
            px, py = px + math.cos(a), py + math.sin(a)
            if s % 7 == 0: a += rng.normal() * .55
            if 0 <= int(px) < W and 0 <= int(py) < H: out[int(py), int(px)] = 1 - .7 * s / n
    return out * (d > 0)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    lit, g = light()
    woven = roots()
    save('sleep_light', steps(lit))
    save('sleep_roots', woven)
    s = seams()
    save('sleep_seams', np.ones((H, W, 3)) * [1, .81, .47], s * (.35 + .65 * g) * .8)
    wall = lit * woven
    save('sleep_wall_0', steps(wall))
    for k, size in HOLES.items():
        d = rim(size)
        # Daylight leaks in round the edge, and the wall farther off goes darker beside it.
        c = wall * .62 + np.array([190, 104, 44]) / 255 * .8 * np.exp(-np.clip(d, 0, None) / (12 + size * .4))[..., None]
        for lo, hi, col in ((0, 2.2, (255, 240, 204)), (2.2, 5.2, (150, 96, 58)), (5.2, 7.2, (96, 54, 38))):
            c = np.where(((d > lo) & (d <= hi))[..., None], np.array(col) / 255, c)
        save(f'sleep_wall_{k}', steps(c), (d > 0).astype(float))
        save(f'sleep_cracks_{k}', np.ones((H, W, 3)) * [1, .91, .67], cracks(size, d))
