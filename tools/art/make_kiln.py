"""Kiln ending art: the Starseed item and the Kiln Fire block.

Run from the repo root: python3 tools/art/make_kiln.py
"""
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia", "textures")
T = (0, 0, 0, 0)
WHITE, CORE, GOLD, AMBER, EMBER, DEEP = (0xFF, 0xFF, 0xF2), (0xFF, 0xF0, 0xB0), (0xFF, 0xD2, 0x5A), (0xFF, 0xA2, 0x2E), (0xE0, 0x5A, 0x1A), (0x7A, 0x24, 0x10)
SHELL_HI, SHELL, SHELL_LO = (0x5A, 0x7C, 0xB8), (0x2E, 0x4A, 0x86), (0x16, 0x26, 0x52)


def starseed():
    """A dark blue seed, split down the middle, with a star's light showing through and four short rays."""
    img = Image.new("RGBA", (16, 16), T)
    cx, cy = 7.5, 8.0
    for y in range(16):
        for x in range(16):
            dx, dy = (x - cx) / 4.6, (y - cy) / 5.6
            d = (dx * dx + dy * dy) ** 0.5
            if d > 1:
                continue
            c = SHELL_HI if dx + dy < -0.5 else SHELL_LO if dx + dy > 0.55 or d > 0.86 else SHELL
            crack = abs(x - cx + (0.5 if y % 4 < 2 else -0.5)) < 1.0 and 3 < y < 13
            if crack:
                c = WHITE if 6 <= y <= 9 else CORE if 5 <= y <= 10 else GOLD
            img.putpixel((x, y), c + (255,))
    for x, y in ((7, 0), (8, 0), (7, 1), (0, 8), (1, 8), (14, 8), (15, 8), (2, 2), (13, 2), (12, 14), (3, 14)):
        img.putpixel((x, y), (GOLD if (x + y) % 2 else CORE) + (255,))
    img.save(os.path.join(ROOT, "item", "starseed.png"))


def kiln_fire():
    """A block of held fire: a white core, gold and amber round it, and a thin dark cage at the edges."""
    img = Image.new("RGBA", (16, 16), T)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            flick = (x * 5 + y * 11) % 7 == 0
            if d > 7:
                c = DEEP if (x + y) % 5 else EMBER
            elif r < 2.6:
                c = WHITE
            elif r < 4.2:
                c = CORE if not flick else WHITE
            elif r < 6.0:
                c = GOLD if not flick else CORE
            elif r < 7.6:
                c = AMBER if not flick else GOLD
            else:
                c = EMBER
            img.putpixel((x, y), c + (255,))
    img.save(os.path.join(ROOT, "block", "kiln_fire.png"))


if __name__ == "__main__":
    starseed()
    kiln_fire()
    print("starseed, kiln_fire written")
