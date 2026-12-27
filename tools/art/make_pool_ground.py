"""The seabed at a Spawnling's size (client/PoolGarden): four tiles of fine sand, then one of grain for whatever grows.
Each is 64 by 64 pixels to a block, in light greys that the game tints. Run from the project's root:
python3 tools/art/make_pool_ground.py"""
import numpy as np
from PIL import Image

N = 64
tiles = []
for v in range(4):
    y, x = np.mgrid[0:N, 0:N]
    r = np.random.default_rng(v)
    turn = 2 * np.pi / N
    ripple = np.sin((y + 3 * np.sin(x * turn + v) + 2 * np.sin(2 * x * turn)) * 6 * turn)
    a = .90 + .075 * np.round(ripple * 1.5) / 1.5 + r.uniform(-.045, .045, (N, N))
    c = a[..., None] * np.ones(3) * 255
    for _ in range(34):  # chips of shell and grit
        i, j = r.integers(0, N - 2, 2)
        c[i, j:j + r.integers(1, 3)] = [(174, 150, 138), (255, 252, 246), (236, 198, 200), (174, 176, 194), (218, 238, 250)][r.integers(5)]
    tiles.append(c)
r = np.random.default_rng(1)
tiles.append((np.round(r.uniform(.80, 1, (N, N)) * 7) / 7 * 255)[..., None] * np.ones(3))
Image.fromarray(np.concatenate(tiles, 1).clip(0, 255).astype('uint8'), 'RGB').convert('RGBA').save('src/main/resources/assets/primordia/textures/misc/pool_ground.png')
