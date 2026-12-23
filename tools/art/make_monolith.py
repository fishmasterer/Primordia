"""Monolith art (Spore parity E2): a dark slab three blocks tall with a thin line of light up its face, and its item.

Run from the repo root: python3 tools/art/make_monolith.py
"""
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia", "textures")
BLACK, DARK, SHEEN, RIM = (0x12, 0x12, 0x1A), (0x1A, 0x1B, 0x26), (0x2A, 0x2D, 0x3E), (0x3C, 0x42, 0x5A)
GLOW, GLOW_HI = (0x7A, 0xB8, 0xFF), (0xE0, 0xF2, 0xFF)


def slab(x, y):
    """The stone at one pixel: near black, with a sheen that falls across it."""
    return RIM if x in (1, 14) else SHEEN if (x + y) % 16 in (5, 6) else DARK if (x * 5 + y * 3) % 7 == 0 else BLACK


def face(name, light):
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), (GLOW_HI if x == 7 else GLOW) + (255,) if x in (7, 8) and light(y) else slab(x, y) + (255,))
    img.save(os.path.join(ROOT, "block", name + ".png"))


def item():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(0, 16):
        for x in range(5, 11):
            c = RIM if x in (5, 10) or y in (0, 15) else GLOW_HI if x == 7 and 3 <= y <= 12 else GLOW if x == 8 and 3 <= y <= 12 else DARK if (x + y) % 5 == 0 else BLACK
            img.putpixel((x, y), c + (255,))
    img.save(os.path.join(ROOT, "item", "monolith.png"))


if __name__ == "__main__":
    face("monolith_foot", lambda y: y < 10)
    face("monolith_side", lambda y: True)
    face("monolith_head", lambda y: y > 4)
    face("monolith_top", lambda y: False)
    item()
