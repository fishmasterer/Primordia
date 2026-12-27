"""The cloth of a lord's cloak, in greys: core/anim/Cloak lays it in strips and the game tints it with the muted colour of the side.

The top rows lie on the back, the next hang (three hinged pieces, darker further down), the last pixel rows are the hem.

Usage: python3 tools/art/redesign/cloak_cloth.py   (from the repository root)
"""
from PIL import Image

N = 64


def noise(x, y): return ((x * 73856093) ^ (y * 19349663) ^ 0x5bd1) % 97 / 97


def grey(x, y):
    fold = [0, 5, 9, 5, 0, -8, -13, -7][x % 8]
    v = 214 + fold * 1.1
    if y >= 20:
        v -= min(3, (y - 20) // 8) * 9
    if y >= 42: v = (150 if y == 42 else 176) + fold  # the seam over the hem, and the hem
    n = noise(x, y // 2)
    return v + (6 if n > .86 else -6 if n < .14 else 0)


im = Image.new("RGBA", (N, N))
im.putdata([(int(v),) * 3 + (255,) for v in (max(0, min(255, round(grey(x, y) / 4) * 4)) for y in range(N) for x in range(N))])
im.save("src/main/resources/assets/primordia/textures/entity/cloak.png")
