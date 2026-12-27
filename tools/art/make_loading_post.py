"""The loading post's head: a crate with an arrow, up where it fills holds and down where it empties them. Run from the repository's root."""
from PIL import Image

BLOCKS = "src/main/resources/assets/primordia/textures/block/"
WOOD, DARK, EDGE, LIGHT = (166, 126, 78), (142, 104, 62), (92, 64, 38), (190, 150, 98)
UP = ["......xx......", ".....xxxx.....", "....xxxxxx....", "......xx......", "......xx......"]


def crate(rows):
    im = Image.new("RGBA", (16, 16), EDGE + (255,))
    for y in range(3, 16):
        for x in range(3, 13):
            im.putpixel((x, y), (DARK if y in rows else LIGHT if y == 3 else WOOD) + (255,))
    return im


def side(name, arrow, colour):
    im = crate(())
    for x in range(2, 14):
        for y in (2, 8):
            im.putpixel((x, y), EDGE + (255,))
    for y, row in enumerate(arrow):
        for x, c in enumerate(row):
            if c == "x":
                im.putpixel((x + 1, y + 3), tuple(v if y else min(255, v + 24) for v in colour) + (255,))
    im.save(BLOCKS + name + ".png")


side("loading_post_fills", UP, (52, 188, 172))
side("loading_post_empties", UP[::-1], (232, 142, 58))
top = crate((6, 10))
for i in (2, 13):
    for j in range(2, 14):
        top.putpixel((i, j), EDGE + (255,))
        top.putpixel((j, i), EDGE + (255,))
top.save(BLOCKS + "loading_post_top.png")
