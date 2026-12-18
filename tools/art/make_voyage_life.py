"""Voyage step 3 art: the Survey Lens item and the Waymark block's textures.

Run from the repo root: python3 tools/art/make_voyage_life.py
"""
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia", "textures")
T = (0, 0, 0, 0)
COPPER_HI, COPPER, COPPER_LO = (0xE8, 0x9A, 0x6A), (0xC0, 0x6C, 0x42), (0x7E, 0x3E, 0x26)
GLASS_HI, GLASS, GLASS_LO = (0xD8, 0xFB, 0xFF), (0x7F, 0xE8, 0xFF), (0x2E, 0x9C, 0xC8)
AMETHYST = (0xB3, 0x8E, 0xF3)
STONE_HI, STONE, STONE_LO, STONE_DEEP = (0x6E, 0x70, 0x7C), (0x4E, 0x50, 0x5C), (0x36, 0x38, 0x44), (0x22, 0x24, 0x2E)


def lens():
    img = Image.new("RGBA", (16, 16), T)
    px = img.putpixel
    # A round lens top right, a copper ring, an amethyst stud and a handle down to the bottom left.
    cx, cy = 9.5, 6.5
    for y in range(16):
        for x in range(16):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if d <= 3.4:
                px((x, y), GLASS_HI + (255,) if x + y < 14 else GLASS + (255,) if x + y < 18 else GLASS_LO + (255,))
            elif d <= 4.8:
                px((x, y), (COPPER_HI if y < cy - 1 else COPPER if y < cy + 3 else COPPER_LO) + (255,))
    px((8, 5), (255, 255, 255, 255))
    px((13, 2), AMETHYST + (255,))
    px((14, 2), AMETHYST + (255,))
    px((13, 3), (0x7A, 0x5B, 0xC8, 255))
    for i in range(5):
        x, y = 5 - i, 10 + i
        px((x, y), COPPER + (255,))
        px((x + 1, y), COPPER_HI + (255,))
        px((x, y + 1), COPPER_LO + (255,))
    img.save(os.path.join(ROOT, "item", "survey_lens.png"))


def waymark():
    side = Image.new("RGBA", (16, 16), STONE + (255,))
    for y in range(16):
        for x in range(16):
            c = STONE_HI if x == 3 else STONE_LO if x == 12 or (x * 7 + y * 13) % 11 == 0 else STONE
            if y in (0, 15):
                c = STONE_DEEP
            side.putpixel((x, y), c + (255,))
    # The mark: a ring over a rising line, in lantern blue.
    rune = [(7, 3), (8, 3), (6, 4), (9, 4), (6, 5), (9, 5), (7, 6), (8, 6), (7, 8), (8, 8), (7, 9), (8, 9), (7, 10), (8, 10),
            (6, 11), (9, 11), (5, 12), (10, 12)]
    for x, y in rune:
        side.putpixel((x, y), (GLASS_HI if y < 7 else GLASS) + (255,))
    side.save(os.path.join(ROOT, "block", "waymark_side.png"))
    top = Image.new("RGBA", (16, 16), STONE_LO + (255,))
    for y in range(3, 13):
        for x in range(3, 13):
            edge = x in (3, 12) or y in (3, 12)
            ring = abs(((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5 - 3) < 0.6
            top.putpixel((x, y), (STONE_DEEP if edge else GLASS_HI if ring else STONE_HI) + (255,))
    top.putpixel((7, 7), GLASS + (255,)); top.putpixel((8, 8), GLASS + (255,)); top.putpixel((7, 8), GLASS_HI + (255,)); top.putpixel((8, 7), GLASS_HI + (255,))
    top.save(os.path.join(ROOT, "block", "waymark_top.png"))


if __name__ == "__main__":
    lens()
    waymark()
    print("survey_lens, waymark_side, waymark_top written")
