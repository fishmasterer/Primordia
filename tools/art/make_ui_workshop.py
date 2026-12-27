"""The Vehicle Workshop's panel, over the "workshop" kit of make_ui_kits.py: oak boards held by iron nails, behind the paint card
of its editor. Run by make_ui_kits.py.
"""
from PIL import Image

from make_ui_ornate import CLEAR, hexc, noise, save, shade

DARK = hexc("150C06")


def board(across, along, wide, base, seed, over):
    """A colour of boards {wide} px across. {over} is what the pattern repeats after, so that tiles show no seam."""
    u, v = across % over[0], along % over[1]
    k = 0.92 + noise(u // wide, 1, seed) * 0.16 + (noise(u, v // 8, seed + 1) - 0.5) * 0.07
    if u % wide == 0:
        k *= 0.68
    elif u % wide == 1:
        k *= 1.08
    return shade(base, k)


def nail(img, x, y):
    for dx in range(2):
        for dy in range(2):
            img.putpixel((x + dx, y + dy), hexc("1B1A1C"))
    img.putpixel((x, y), hexc("9AA0A6"))


def boards(w, h, border, wide, base, upright=True, seed=5, nails=True):
    """A panel of boards with a lit edge, dark below and right, and a nail in each corner."""
    img = Image.new("RGBA", (w, h), CLEAR)
    base, over = hexc(base), ((w if upright else h) - 2 * border, 32)
    for y in range(h):
        for x in range(w):
            c = board(*((x - border, y - border) if upright else (y - border, x - border)), wide, base, seed, over)
            if x in (0, w - 1) or y in (0, h - 1):
                c = DARK
            elif y == 1:
                c = hexc("A47646")
            elif x == 1:
                c = hexc("8A6038")
            elif y == h - 2 or x == w - 2:
                c = hexc("2A190D")
            img.putpixel((x, y), c)
    if nails:
        for x in (3, w - 5):
            for y in (3, h - 5):
                nail(img, x, y)
    return img


def run():
    save(boards(45, 44, 6, 11, "4A2F1A"), "workshop_panel", 6)


if __name__ == "__main__":
    run()
