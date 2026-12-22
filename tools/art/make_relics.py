"""Relic art (Spore parity C2): the relic item, a worn stone tablet with a glowing glyph.

Run from the repo root: python3 tools/art/make_relics.py
"""
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia", "textures")
T = (0, 0, 0, 0)
STONE_HI, STONE, STONE_LO, EDGE = (0xB8, 0xA8, 0x8E), (0x8E, 0x7E, 0x66), (0x62, 0x55, 0x44), (0x3A, 0x30, 0x26)
GLOW, GLOW_HI = (0x5A, 0xE0, 0xD0), (0xC8, 0xFF, 0xF4)


def relic():
    """A rounded tablet, lit from the top left, chipped at one corner, with a ring-and-line glyph in teal light."""
    img = Image.new("RGBA", (16, 16), T)
    x0, y0, x1, y1 = 3, 1, 12, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            corner = (x in (x0, x1)) and (y in (y0, y1))
            chip = x >= x1 - 1 and y <= y0 + 1
            if corner or chip:
                continue
            edge = x in (x0, x1) or y in (y0, y1)
            c = EDGE if edge else STONE_HI if x + y < x0 + y0 + 5 else STONE_LO if x + y > x1 + y1 - 4 else STONE
            if not edge and (x * 7 + y * 3) % 11 == 0:
                c = STONE_LO
            img.putpixel((x, y), c + (255,))
    for x, y in ((7, 4), (8, 4), (6, 5), (9, 5), (6, 6), (9, 6), (7, 7), (8, 7), (7, 8), (8, 8), (7, 9), (8, 9), (6, 11), (7, 11), (8, 11), (9, 11)):
        img.putpixel((x, y), (GLOW_HI if y in (4, 11) else GLOW) + (255,))
    img.save(os.path.join(ROOT, "item", "relic.png"))


if __name__ == "__main__":
    relic()
