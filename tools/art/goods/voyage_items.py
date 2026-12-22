"""Voyage-stage item sprites that used to be flat: the Outpost Kit.

    python3 tools/art/goods/voyage_items.py src/main/resources/assets/primordia/textures/item
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from pixelkit import Icon, Mat, hexc  # noqa: E402

STEEL = Mat('1e2830', '4a5a66', '7d8a91', 'aab6bd', 'd8e2e8')
BAND = Mat('0e3e3a', '1b7f73', '36b3a4', '5ce1cf', flat=True)
POLE = Mat('2a1e10', '5a4a30', '8a7650', 'b0a070')
FLAG = Mat('4a3420', 'b8913f', 'e9c46a', 'f4dc9c', flat=True)


def put(im, pts, colour):
    c = hexc(colour)
    for p in pts:
        im.putpixel(p, c)


def outpost_kit():
    """A steel crate with a teal strap and a gold marker flag ready to plant."""
    i = Icon()
    i.rect(2, 7, 12, 14, STEEL)
    i.rect(2, 9, 12, 10, BAND)
    i.rect(6, 7, 8, 14, BAND)
    i.line(11, 1, 11, 6, POLE)
    i.rows(12, 1, ["fff", "ff.", "f.."], {'f': FLAG})
    im = i.image()
    put(im, [(3, 12), (11, 12), (3, 8), (11, 8)], 'd8e2e8')   # rivets
    put(im, [(7, 9)], 'f4dc9c')                                  # the buckle
    return im


ALL = {f.__name__: f for f in (outpost_kit,)}

if __name__ == '__main__':
    for name, f in ALL.items():
        f().save(os.path.join(sys.argv[1], name + '.png'))
