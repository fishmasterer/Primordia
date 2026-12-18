"""The order wheel's 16x16 icons (client/WhistleOrdersScreen): one per order that had no glyph of its own.

Run from the repo root: python3 tools/art/make_wheel_icons.py
Each shape is drawn flat and then given a one-pixel dark outline so it reads on the medallion.
"""
from pathlib import Path
from PIL import Image, ImageDraw

OUT = Path("src/main/resources/assets/primordia/textures/gui/sprites/tidepool")
GILT, LIGHT, TEAL, RED, STEEL, PALE, INK = (
    (233, 196, 106, 255), (255, 231, 163, 255), (92, 225, 207, 255), (231, 111, 81, 255),
    (154, 168, 189, 255), (241, 235, 221, 255), (7, 13, 16, 255))


def outlined(draw):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    draw(ImageDraw.Draw(im), im)
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px, op = im.load(), out.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3]:
                op[x, y] = px[x, y]
            elif any(0 <= x + dx < 16 and 0 <= y + dy < 16 and px[x + dx, y + dy][3]
                     for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                op[x, y] = INK
    return out


def chevrons(colour):
    def draw(d, im):
        for top in (3, 8):
            d.line([(3, top + 4), (7, top), (8, top), (12, top + 4)], fill=colour)
            d.line([(3, top + 5), (7, top + 1), (8, top + 1), (12, top + 5)], fill=colour)
    return draw


def bars(colour):
    def draw(d, im):
        d.rectangle([4, 3, 6, 12], fill=colour)
        d.rectangle([9, 3, 11, 12], fill=colour)
    return draw


def target(d, im):
    d.ellipse([2, 2, 13, 13], outline=RED)
    d.ellipse([6, 6, 9, 9], fill=RED)
    for a, b in (((7, 1), (8, 3)), ((7, 12), (8, 14)), ((1, 7), (3, 8)), ((12, 7), (14, 8))):
        d.rectangle([a, b], fill=PALE)


def call_back(d, im):
    # A turn-around arrow: out along the bottom, round, and back with a head on the left.
    d.arc([5, 3, 13, 11], start=270, end=90, fill=TEAL, width=2)
    d.rectangle([3, 3, 9, 4], fill=TEAL)
    d.rectangle([6, 10, 9, 11], fill=TEAL)
    d.polygon([(1, 3), (4, 0), (4, 7)], fill=TEAL)


def moon(d, im):
    d.ellipse([2, 2, 12, 12], fill=GILT)
    d.ellipse([5, 0, 14, 9], fill=(0, 0, 0, 0))
    im.putpixel((12, 11), LIGHT)
    im.putpixel((13, 4), LIGHT)
    im.putpixel((10, 6), LIGHT)


def move(d, im):
    # A map pin over its spot.
    d.ellipse([4, 1, 11, 8], fill=STEEL)
    d.polygon([(5, 7), (10, 7), (8, 12), (7, 12)], fill=STEEL)
    d.rectangle([7, 4, 8, 5], fill=INK)
    d.rectangle([4, 14, 11, 14], fill=GILT)


def shield(d, im):
    d.polygon([(3, 2), (12, 2), (12, 8), (8, 13), (7, 13), (3, 8)], fill=STEEL)
    d.rectangle([7, 3, 8, 11], fill=PALE)
    d.rectangle([4, 5, 11, 6], fill=PALE)


def tower(d, im):
    d.rectangle([5, 6, 10, 14], fill=STEEL)
    d.rectangle([3, 3, 12, 5], fill=STEEL)
    for x in (3, 7, 11):
        d.rectangle([x, 1, x + 1, 2], fill=STEEL)
    d.rectangle([7, 10, 8, 14], fill=INK)
    d.rectangle([7, 7, 8, 8], fill=GILT)


ICONS = {
    "follow": chevrons(TEAL), "stay": bars(TEAL), "hunt": target, "call_back": call_back, "work_late": moon,
    "move": move, "guard_follow": chevrons(STEEL), "hold": shield, "posts": tower,
}

if __name__ == "__main__":
    for name, draw in ICONS.items():
        outlined(draw).save(OUT / f"wheel_{name}.png")
