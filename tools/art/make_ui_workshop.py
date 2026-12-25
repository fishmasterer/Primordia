"""The Vehicle Workshop's own pieces, over the "workshop" kit of make_ui_kits.py: a wheelwright's shop of the
Civilization stage. Oak boards held by iron nails for its panels, a hanging sign, a red ribbon behind a heading, and the
wall behind the vehicle with its beam, posts, banners and lamplight. Run by make_ui_kits.py.
"""
import json
import math
import os

from PIL import Image

from make_ui_ornate import CLEAR, OUT, hexc, noise, save, shade
from make_ui_themes import flat_button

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


def ribbon(w=40, h=13):
    """Red cloth from the panel's edge, a gold thread along its foot and a swallowtail at its end."""
    img = Image.new("RGBA", (w, h), CLEAR)
    edge = hexc("3E120C")
    for y in range(h):
        end = w - 1 - min(y, h - 1 - y) * 4 // (h // 2)
        for x in range(end + 1):
            c = hexc("8E2F22") if x < w - 9 else hexc("74261B")
            if y == 1:
                c = hexc("B9523C")
            elif y == h - 3 and x < w - 9:
                c = hexc("D8A23A")
            if y in (0, h - 1) or x in (0, end, w - 9):
                c = edge
            img.putpixel((x, y), c)
    return img


def tile(img, name):
    save(img, name)
    with open(os.path.join(OUT, name + ".png.mcmeta"), "w") as f:
        json.dump({"gui": {"scaling": {"type": "tile", "width": img.width, "height": img.height}}}, f)
        f.write("\n")


def flat(w, h, wide, base, upright, seed):
    img = Image.new("RGBA", (w, h))
    for y in range(h):
        for x in range(w):
            img.putpixel((x, y), board(*((x, y) if upright else (y, x)), wide, hexc(base), seed, (w, h) if upright else (h, w)))
    return img


def beam(w, h, base, upright, seed):
    """A timber between two dark lines."""
    img = flat(w, h, 64, base, upright, seed)
    for a in range(h if upright else w):
        for edge in (0, (w if upright else h) - 1):
            img.putpixel((edge, a) if upright else (a, edge), DARK)
    return img


BW, BH = 36, 72


def banner(trim):
    """A banner on its pole. Its cloth is white, for the screen to dye; what is sewn on it is a picture of its own."""
    img = Image.new("RGBA", (BW, BH), CLEAR)
    for y in range(BH):
        for x in range(BW):
            in_x, foot = 3 <= x <= 32, 58 + (12 - abs(x - 17.5) * 12 / 15)
            if not trim:
                if y < 2:
                    img.putpixel((x, y), hexc("8A6038") if y == 0 else hexc("4A2F1A"))
                elif in_x and y <= foot:
                    fold = 0.86 + 0.1 * math.sin(x * 0.7) - 0.1 * (y / BH)
                    img.putpixel((x, y), shade(hexc("FFFFFF"), fold))
                continue
            if not in_x or not 2 <= y <= foot:
                continue
            hem = x in (3, 32) or y > foot - 1.2
            roof = 24 <= y < 32 and abs(x - 17.5) <= (y - 23) * 0.9
            hall = 32 <= y < 42 and 11 <= x <= 24 and not (y >= 36 and 16 <= x <= 19)
            if hem or roof or hall:
                img.putpixel((x, y), hexc("FFFFFF") if not hem else hexc("D8D8D8"))
    return img


def light(w=80, h=45):
    """Lamplight on the wall: warm in the middle, and dark toward the edges."""
    img = Image.new("RGBA", (w, h))
    for y in range(h):
        for x in range(w):
            r = math.hypot((x + 0.5) / w - 0.5, ((y + 0.5) / h - 0.4) * 0.8) * 2
            img.putpixel((x, y), (255, 180, 90, int(34 * (1 - r / 0.45))) if r < 0.45 else (8, 4, 1, int(min(1, (r - 0.45) / 0.75) * 190)))
    return img


def chips():
    """The buttons under the tabs: dark wood, and parchment for the one that is open."""
    wood, paper, out, ring = hexc("7A5230"), hexc("E6D2A4"), hexc("2A190D"), hexc("B8862F")
    for name, face, lt, dk, edge in (("button", wood, hexc("9A6E44"), hexc("4A2F1A"), out), ("button_hover", hexc("8E6239"), hexc("B08050"), hexc("4A2F1A"), ring),
                                     ("button_primary", paper, hexc("F7E7C0"), hexc("B8A277"), ring), ("button_primary_hover", hexc("F1E3BF"), hexc("FFF6DC"), hexc("B8A277"), ring),
                                     ("button_disabled", hexc("5A4028"), hexc("5A4028"), hexc("5A4028"), out)):
        save(flat_button(24, 20, face, lt, dk, edge), "workshop_chip_" + name, 4)


def run():
    chips()
    save(boards(45, 44, 6, 11, "4A2F1A"), "workshop_panel", 6)
    save(boards(44, 23, 6, 11, "5E3D22", False, 7, False), "workshop_bar", 6)
    save(boards(44, 42, 6, 10, "5E3D22", False, 4), "workshop_sign", 6)
    save(ribbon(), "workshop_ribbon", (4, 3, 10, 4))
    tile(flat(68, 64, 17, "38230F", True, 31), "workshop_wall")
    tile(beam(64, 11, "54361D", False, 8), "workshop_beam")
    tile(beam(12, 64, "54361D", True, 12), "workshop_post")
    save(banner(False), "workshop_banner")
    save(banner(True), "workshop_banner_trim")
    save(light(), "workshop_light")


if __name__ == "__main__":
    run()
