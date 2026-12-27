#!/usr/bin/env python3
"""The pictures of the ship opening (docs/opening.md): the ship's door, the walls inside the ship and the
broken stone round your view. Writes textures/moment/*.png. The ship itself is one of the game's own, and from outside the
stone it drops is made of the game's blocks (core/moment/FallenStone.java)."""
import math, os
import numpy as np
from PIL import Image, ImageFilter

OUT = os.path.join(os.path.dirname(__file__), '../../src/main/resources/assets/primordia/textures/moment')


def h2(a, b, s=0):
    n = (np.asarray(a).astype(np.int64) * 374761393 + np.asarray(b).astype(np.int64) * 668265263 + s * 982451653) & 0xffffffff
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    return ((n ^ (n >> 16)) & 0xffff) / 65535.


def noise(x, y, s=0):
    """Smooth, 0 to 1."""
    xi, yi = np.floor(x).astype(int), np.floor(y).astype(int)
    fx, fy = x - xi, y - yi
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    return (h2(xi, yi, s) * (1 - fx) + h2(xi + 1, yi, s) * fx) * (1 - fy) + (h2(xi, yi + 1, s) * (1 - fx) + h2(xi + 1, yi + 1, s) * fx) * fy


def save(name, rgb, a=None):
    rgb = np.asarray(rgb)
    if rgb.ndim == 2: rgb = np.stack([rgb] * 3, -1)
    a = np.ones(rgb.shape[:2]) if a is None else a
    Image.fromarray((np.dstack([rgb, a]).clip(0, 1) * 255).astype(np.uint8), 'RGBA').save(f'{OUT}/{name}.png')


def core(w=48):
    y, x = np.mgrid[0:w, 0:w] - w / 2 + .5
    r, a = np.hypot(x, y) / (w / 2), np.arctan2(y, x)
    k = np.clip(1.15 - r * .55, 0, 1) * (1 - .22 * ((np.floor(r * 7) % 2) == 1)) * (1 - .12 * (np.sin(a * 9) > .6))
    save('ship_door', np.round(k * 9) / 9)


def womb(name, reach):
    """One rib to the next, from above you (top) to below (bottom), as it looks when the walls seem {reach} off."""
    w, h = 96, 384
    y, x = np.mgrid[0:h, 0:w]
    gx, gy = (x + .5) / w, (y + .5) / h
    s = np.sin(gy * np.pi)
    ds = np.minimum(gx, 1 - gx) * np.maximum(s, .05)
    wd = .055 / (.55 + reach * .055)
    seam = np.clip((wd * 1.6 - ds) / (wd * 1.1), 0, 1)
    fx, fy = max(2, round(3 + reach)), 10 + reach * 2.5
    n = noise(gx * fx, gy * (9 + reach * 3), 3)
    vein = np.clip(1 - np.abs(noise(gx * fx, gy * fy, 7) - .5) / .055, 0, 1) * .35
    plate = (gy * (7 + reach * .9)) % 1 > .93
    near = 1 / (1 + reach * .022)
    c = np.array([.016, .070, .078]) * ((.6 + 1.1 * n) * (1 - .5 * plate))[..., None]
    c = c + np.array([.26, .95, .78]) * ((seam * .62 + vein * .5) * near)[..., None]
    save(name, np.round(c * 40) / 40)


def shell():
    """The stone round your view in the fall: a jagged hole, dark rock and lit cracks. The cracks are a picture of their own, so they can pulse."""
    w, h = 320, 180
    y, x = np.mgrid[0:h, 0:w]
    px, py = (x + .5 - w / 2) / h, (y + .5 - h / 2) / h
    a, r = np.arctan2(py, px), np.hypot(px * .82, py)
    jag = .055 * np.abs((a * 1.75) % 1 - .5) * 2 + .035 * np.abs((a * 3.9 + .3) % 1 - .5) * 2 + .02 * h2(np.floor(a * 20) + 99, 2)
    d = r - (.36 + .10 + jag)
    out = d > 0
    n, n2 = noise(px * 26 + 99, py * 26 + 99), noise(px * 70 + 199, py * 70 + 199)
    rock = np.array([.085, .083, .098]) * (.55 + .6 * n + .35 * n2)[..., None] + np.array([1, .82, .58]) * (.22 * np.exp(-np.clip(d, 0, 9) * 26))[..., None]
    save('fallen_stone_view', np.where(out[..., None], rock, 0), np.where(out, 1, np.clip(.45 * (1 + d / .045), 0, .45)))
    gl = np.zeros((h, w))
    rng = np.random.default_rng(8)
    for k in range(17):  # cracks run outward from the hole and fork
        t = k / 17 * 6.283 + rng.normal() * .12
        todo = [(math.cos(t) * .45 / .82, math.sin(t) * .45, t, 1.0, 150)]
        while todo:
            cx, cy, t2, b, left = todo.pop()
            for s in range(left):
                cx, cy = cx + math.cos(t2) / h, cy + math.sin(t2) / h
                if s % 6 == 0: t2 += rng.normal() * .42
                i, j = int(cy * h + h / 2), int(cx * h + w / 2)
                if not (0 <= i < h and 0 <= j < w): break
                gl[i, j] = max(gl[i, j], b * (1 - s / 190))
                if rng.random() < .012 and b > .5: todo.append((cx, cy, t2 + rng.choice([-.9, .9]), b * .7, 50))
    gl *= out
    glow = np.maximum(gl, np.asarray(Image.fromarray((gl * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(3)), float) / 255 * .9 * out)
    save('fallen_stone_cracks', np.ones((h, w)), glow)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    core()
    for i, reach in enumerate((1, 8, 30)): womb(f'womb_{i}', reach)
    shell()
