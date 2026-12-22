"""The seven star-trade spices (core/voyage/Spice.java) and the creature egg, as 16x16 item sprites.

Each spice has its own silhouette, coloured after its Spice.colour, so they read apart in the hotbar:
moonsalt crystals in a dish, brinepearl in an open clam, emberpepper a chili with a glowing tip, frostclove a frosted
bud, glowmace a nutmeg in its glowing lace, skyanise a star pod, dustroot a gnarled root.

    python3 tools/art/goods/spices.py src/main/resources/assets/primordia/textures/item
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from pixelkit import Icon, Mat, hexc  # noqa: E402

# ramps: outline (dark of its own hue), shadow, mid, light, highlight
RED = Mat('4a0e12', '9a2a1c', 'cf4a26', 'f0703a', 'ffb070')
LEAF = Mat('1e3a14', '3e6e2a', '5e9a3a', '86c25a')
EMBER = Mat('7a3410', 'e8743b', 'f2c14e', 'ffe08a', flat=True)
FROST = Mat('1c2e48', '4f74a8', '7fa6d8', 'b5d4f4', 'eef8ff')
CLOVE = Mat('2a1e2e', '5a4256', '7a5e72', '9a7e8e')
SALT = Mat('3a2e52', '8a90b8', 'c9d2e0', 'eceff8', 'ffffff')
DISH = Mat('2a170c', '5a3a20', '8a5a34', 'b07a4a')
SHELL = Mat('123a52', '2f7fae', '4fa8d8', '8fd4f4', 'd8f4ff')
PEARL = Mat('5a5a6e', 'c8c8d8', 'eeeef6', 'ffffff')
NUT = Mat('2a170c', '5a3a20', '7a5030', 'a0703e')
LACE = Mat('1e3a10', '5ea82a', '8fe04a', 'c8ff90', flat=True)
STAR = Mat('4a3a14', 'b8a060', 'e0d090', 'f0e6b0', 'fffbe6')
POD = Mat('3a2410', '8a5a2a', 'b07a3c', 'd8a85e')
ROOT = Mat('3a2410', '7a5a34', 'b08a5a', 'd2b080', 'efd8b0')
EGG = Mat('6e6a64', 'c0bab0', 'e2dcd2', 'f6f2ea', 'ffffff')


def put(im, pts, colour):
    c = hexc(colour)
    for p in pts:
        im.putpixel(p, c)


def emberpepper():
    i = Icon()
    i.rows(0, 0, [
        "................",
        "..........ss....",
        ".........ss.s...",
        "........sssss...",
        "......rrrrrr....",
        ".....rrrrrrr....",
        "....rrrrrrrr....",
        "....rrrrrrr.....",
        "....rrrrrr......",
        "....rrrrr.......",
        "....rrrr........",
        ".....rrr........",
        "......rre.......",
        ".......ee.......",
    ], {'r': RED, 's': LEAF, 'e': EMBER})
    im = i.image()
    put(im, [(6, 5), (5, 6), (5, 7), (5, 8)], 'ffb070')
    put(im, [(9, 14)], 'f2c14e')
    put(im, [(10, 13)], 'ffe08a')
    return im


def frostclove():
    i = Icon()
    i.line(3, 13, 8, 8, CLOVE, 2)
    i.ellipse(10.5, 5.5, 3.3, 3.3, FROST)
    i.rect(7, 7, 8, 8, CLOVE)
    im = i.image()
    put(im, [(10, 3), (10, 4), (10, 6), (10, 7), (8, 5), (9, 5), (11, 5), (12, 5)], '4f74a8')  # the four petals
    put(im, [(9, 3), (8, 4), (12, 8), (14, 2), (13, 1), (15, 3), (5, 10)], 'eef8ff')        # frost glints
    put(im, [(4, 9)], 'b5d4f4')
    return im


def moonsalt():
    i = Icon()
    i.rect(2, 12, 13, 13, DISH)
    i.rect(3, 14, 12, 14, DISH)
    i.poly([(4, 12.5), (4, 7), (5.5, 5), (7, 7), (7, 12.5)], SALT)
    i.poly([(7, 12.5), (7.5, 4), (9.5, 1.5), (11, 4), (10.5, 12.5)], SALT)
    i.poly([(10.5, 12.5), (10.5, 9), (12, 7.5), (13, 9), (13, 12.5)], SALT)
    im = i.image()
    put(im, [(8, 4), (8, 5), (8, 6), (5, 7), (5, 8), (11, 9), (13, 3)], 'ffffff')
    put(im, [(12, 4)], 'eceff8')
    return im


def brinepearl():
    i = Icon()
    # lower shell: a fan with ribs; upper shell: open lid behind
    i.poly([(2, 5), (7.5, 1.5), (13, 5), (12, 7), (3, 7)], SHELL)
    i.poly([(1.5, 9), (14.5, 9), (13, 12.5), (10, 14.5), (6, 14.5), (3, 12.5)], SHELL)
    i.ellipse(8, 8.5, 2.6, 2.6, PEARL)
    im = i.image()
    put(im, [(5, 11), (5, 12), (8, 12), (8, 13), (11, 11), (11, 12), (5, 4), (8, 3), (10, 4)], '2f7fae')  # ribs
    put(im, [(7, 7), (7, 8)], 'ffffff')
    return im


def glowmace():
    i = Icon()
    i.ellipse(8, 8.5, 5.2, 5.8, NUT)
    im = i.image()
    # the lace (mace) over the nut, glowing
    lace = [(5, 4), (6, 5), (7, 6), (8, 7), (9, 6), (10, 5), (11, 4),
            (4, 7), (5, 8), (6, 9), (7, 10), (8, 11), (9, 10), (10, 9), (11, 8), (12, 7),
            (8, 8), (8, 9), (5, 12), (6, 11), (10, 11), (11, 12), (8, 3), (8, 4), (8, 5)]
    put(im, lace, '8fe04a')
    put(im, [(8, 7), (5, 8), (11, 8), (8, 11)], 'c8ff90')
    put(im, [(2, 3), (14, 4), (13, 14), (1, 11)], 'c8ff90')  # spores of light
    return im


def skyanise():
    i = Icon()
    c = 7.5
    pts = []
    for k in range(16):
        a = math.pi * 2 * k / 16 - math.pi / 2
        r = (7 if k % 4 == 0 else 5.6) if k % 2 == 0 else 2.9
        pts.append((c + .5 + r * math.cos(a), c + .5 + r * math.sin(a)))
    i.poly(pts, STAR)
    i.ellipse(8, 8, 1.2, 1.2, POD)
    im = i.image()
    for k in range(8):  # one sky-blue seed in each pod
        a = math.pi * 2 * k / 8 - math.pi / 2
        im.putpixel((int(round(c + 4.2 * math.cos(a))), int(round(c + 4.2 * math.sin(a)))), hexc('4fa8d8'))
    return im


def dustroot():
    i = Icon()
    i.line(11, 2, 8, 7, ROOT, 2)
    i.ellipse(7.5, 8.5, 2.6, 2.2, ROOT)
    i.line(6, 10, 3, 14, ROOT, 2)
    i.line(8, 10, 9, 14, ROOT)
    i.line(5, 8, 2, 8, ROOT)
    i.line(10, 9, 13, 11, ROOT)
    im = i.image()
    put(im, [(7, 8), (6, 8), (10, 4)], 'efd8b0')
    put(im, [(13, 5), (14, 7), (12, 14), (1, 5)], 'd2b080')  # dust
    return im


def creature_egg():
    """Greyscale shell: tinted with the hatchling's body colour (PrimordiaClient.itemColours)."""
    i = Icon()
    i.poly([(8, 1.5), (10.5, 3), (12.5, 7), (13, 10.5), (11.5, 13.5), (8, 15), (4.5, 13.5), (3, 10.5), (3.5, 7), (5.5, 3)], EGG)
    im = i.image()
    put(im, [(6, 4), (5, 6), (5, 7)], 'ffffff')
    return im


def creature_egg_spots():
    """Spot overlay, tinted with the hatchling's accent colour: white pixels, inside the shell only."""
    from PIL import Image
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    put(im, [(9, 5), (10, 5), (11, 8), (7, 9), (8, 9), (7, 10), (10, 12), (11, 12), (6, 13), (12, 10), (5, 11), (9, 7)], 'ffffff')
    put(im, [(10, 6), (8, 10)], 'd8d8d8')
    return im


ALL = {f.__name__: f for f in (moonsalt, brinepearl, emberpepper, frostclove, glowmace, skyanise, dustroot,
                               creature_egg, creature_egg_spots)}

if __name__ == '__main__':
    out = sys.argv[1]
    for name, f in ALL.items():
        f().save(os.path.join(out, name + '.png'))
