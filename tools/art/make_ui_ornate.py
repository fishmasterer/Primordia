"""Ornate layer of the Tidepool UI kit: textured sea-stone panels with gilded trim and corner rivets, medallion
portraits, carved ability slots with stance glows, banner plates and gem-capped bars. Run by make_ui.py after the
base kit, so these sprites replace the plain ones of the same name and add the rest.

Every sprite stays on the 1 GUI pixel grid; texture comes from per-pixel shade noise, never from scaling.
"""
import json
import math
import os

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia",
                   "textures", "gui", "sprites", "tidepool")
CLEAR = (0, 0, 0, 0)


def hexc(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


INK = hexc("070D10")          # outermost line
STONE_HI = hexc("4A6B6E")     # bevel light
STONE_LO = hexc("0F1A1D")     # bevel dark
SLATE = hexc("1D2E34")        # base fill
GILD_HI = hexc("FFE7A3")
GILD = hexc("E9C46A")
GILD_MID = hexc("C9A04B")
GILD_LO = hexc("8C6A2A")
SEA = hexc("5CE1CF")
SEA_DEEP = hexc("1B7F73")
CORAL = hexc("E76F51")


def save(img, name, border=None):
    os.makedirs(OUT, exist_ok=True)
    img.save(os.path.join(OUT, name + ".png"))
    meta = os.path.join(OUT, name + ".png.mcmeta")
    if border is not None:
        b = border if isinstance(border, int) else {"left": border[0], "top": border[1], "right": border[2], "bottom": border[3]}
        with open(meta, "w") as f:
            json.dump({"gui": {"scaling": {"type": "nine_slice", "width": img.width, "height": img.height, "border": b}}}, f)
            f.write("\n")
    elif os.path.exists(meta):
        os.remove(meta)


def noise(x, y, seed=0):
    """Deterministic 0..1 value noise per pixel."""
    n = (x * 374761393 + y * 668265263 + seed * 982451653) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def shade(c, f, a=None):
    return (max(0, min(255, int(c[0] * f))), max(0, min(255, int(c[1] * f))), max(0, min(255, int(c[2] * f))), c[3] if a is None else a)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(4))


def stone(x, y, base, seed=1, alpha=None, tileable=16):
    """Sea-stone texture: mottled shade with sparse light flecks and dark pits. Periodic in tileable px."""
    xx, yy = x % tileable, y % tileable
    n = noise(xx // 2, yy // 2, seed) * 0.6 + noise(xx, yy, seed + 7) * 0.4
    f = 0.9 + n * 0.2
    c = shade(base, f, alpha)
    r = noise(xx, yy, seed + 31)
    if r > 0.965:
        c = mix(c, hexc("6E9A99", c[3]), 0.55)
    elif r < 0.025:
        c = shade(c, 0.7)
    return c


def corner_dist(x, y, w, h):
    return min(x, w - 1 - x), min(y, h - 1 - y)


def rivet(img, cx, cy):
    """A 5x5 gilded diamond rivet with a highlight, centred on (cx, cy)."""
    pts = {(0, -2): INK, (-1, -1): INK, (1, -1): INK, (-2, 0): INK, (2, 0): INK, (-1, 1): INK, (1, 1): INK, (0, 2): INK,
           (0, -1): GILD_HI, (-1, 0): GILD, (0, 0): GILD, (1, 0): GILD_MID, (0, 1): GILD_LO}
    for (dx, dy), c in pts.items():
        img.putpixel((cx + dx, cy + dy), c)


def framed_panel(w, h, fill, seed=1, trim=True, rivets=True, alpha=244):
    """Outline, stone bevel, gilded trim line, dark inner line, textured fill. Corners cut 2 px, rivets in corners."""
    img = Image.new("RGBA", (w, h), CLEAR)
    for y in range(h):
        for x in range(w):
            cx, cy = corner_dist(x, y, w, h)
            if cx + cy < 2:
                continue  # cut corner
            ring = min(cx, cy)
            if cx + cy == 2 or ring == 0:
                c = INK
            elif ring == 1:
                c = STONE_HI if (y < h / 2 and cy == 1) or (x < w / 2 and cx == 1) else STONE_LO
                if cx == 1 and cy == 1:
                    c = STONE_LO
            elif ring == 2 and trim:
                top_left = (cy == 2 and y < h / 2) or (cx == 2 and x < w / 2)
                c = GILD if top_left else GILD_LO
            elif ring == 3 and trim:
                c = INK
            else:
                c = stone(x, y, fill, seed, alpha)
                # soft inner shadow under the trim
                if ring == (4 if trim else 2):
                    c = shade(c, 0.78)
            img.putpixel((x, y), c)
    if rivets and trim:
        for (rx, ry) in ((4, 4), (w - 5, 4), (4, h - 5), (w - 5, h - 5)):
            rivet(img, rx, ry)
    return img


def glow_ring(size, colour, width=2):
    """A soft square glow around a size x size box (sprite is size+2*width), white-tinted at draw time if colour is white."""
    s = size + width * 2
    img = Image.new("RGBA", (s, s), CLEAR)
    for y in range(s):
        for x in range(s):
            dx = max(width - x, x - (s - 1 - width), 0)
            dy = max(width - y, y - (s - 1 - width), 0)
            d = math.hypot(dx, dy)
            inside = width <= x < s - width and width <= y < s - width
            if inside:
                continue
            if d <= width:
                a = int(255 * (1 - d / (width + 0.5)) ** 0.9)
                img.putpixel((x, y), colour[:3] + (a,))
    return img


def medallion(d=24, downed=False):
    """A round portrait frame: ink outline, gilded ring with a highlight arc, deep sea inner well with vignette."""
    img = Image.new("RGBA", (d, d), CLEAR)
    c0 = (d - 1) / 2
    r_out = d / 2
    for y in range(d):
        for x in range(d):
            dx, dy = x - c0, y - c0
            r = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)
            if r > r_out:
                continue
            if r > r_out - 1:
                c = INK
            elif r > r_out - 3:
                # gilded ring, lit from the top-left
                lit = -math.cos(ang + math.pi / 4)
                c = GILD_HI if lit > 0.75 else GILD if lit > -0.1 else GILD_MID if lit > -0.6 else GILD_LO
                if downed:
                    c = shade(mix(c, CORAL, 0.6), 0.9)
            elif r > r_out - 4:
                c = INK
            else:
                t = r / (r_out - 4)
                base = hexc("27434A") if not downed else hexc("4A2A2A")
                c = mix(base, hexc("0D191C"), min(1, t ** 1.6))
                c = stone(x, y, c, 5, 235)
            img.putpixel((x, y), c)
    return img


def carved_slot(size=22, edge=None):
    """A carved stone slot for a 16x16 icon: textured rim with gilded corners, inset dark well with vignette."""
    img = Image.new("RGBA", (size, size), CLEAR)
    for y in range(size):
        for x in range(size):
            cx, cy = corner_dist(x, y, size, size)
            if cx + cy < 2:
                continue
            ring = min(cx, cy)
            if cx + cy == 2 or ring == 0:
                c = INK
            elif ring == 1:
                c = STONE_HI if (cy == 1 and y < size / 2) or (cx == 1 and x < size / 2) else STONE_LO
            elif ring == 2:
                c = INK
            else:
                # well: darker toward the edges
                ddx = abs(x + 0.5 - size / 2) / (size / 2 - 3)
                ddy = abs(y + 0.5 - size / 2) / (size / 2 - 3)
                v = max(ddx, ddy)
                c = mix(hexc("1E343A", 225), hexc("0B1417", 235), min(1, v ** 2.2))
                if ring == 3 and (cy == 3 and y < size / 2 or cx == 3 and x < size / 2):
                    c = shade(c, 0.7)  # inner shadow on the top-left
            img.putpixel((x, y), c)
    # gilded corner brackets
    for (bx, by, sx, sy) in ((1, 1, 1, 1), (size - 2, 1, -1, 1), (1, size - 2, 1, -1), (size - 2, size - 2, -1, -1)):
        for i in range(3):
            img.putpixel((bx + sx * i, by), GILD if i < 2 else GILD_LO)
            img.putpixel((bx, by + sy * i), GILD if i < 2 else GILD_LO)
        img.putpixel((bx, by), GILD_HI)
    return img


def bar_frame():
    """A 7 px tall trough with gilded gem end caps (nine-slice: 4 px ends, 3 px top and bottom)."""
    w, h = 16, 7
    img = Image.new("RGBA", (w, h), CLEAR)
    for y in range(h):
        for x in range(w):
            if y == 0 or y == h - 1 or x == 0 or x == w - 1:
                if not ((x in (0, w - 1)) and (y in (0, h - 1))):
                    img.putpixel((x, y), INK)
            else:
                c = mix(hexc("06100F"), hexc("13252A"), y / (h - 1))
                img.putpixel((x, y), c)
    # end caps: gilded 2 px with a gem pixel
    for x in (1, 2, w - 3, w - 2):
        for y in range(1, h - 1):
            img.putpixel((x, y), GILD_HI if y == 1 else GILD if y < 4 else GILD_LO)
    for x in (3, w - 4):
        for y in range(1, h - 1):
            img.putpixel((x, y), INK)
    return img


def banner(w=64, h=26):
    """A plate for titles and the rapport bar: a stone plate with gilded trim and swallow-tail scroll ends."""
    img = Image.new("RGBA", (w, h), CLEAR)
    tail = 10
    plate = framed_panel(w - tail * 2, h, SLATE, seed=9, rivets=False)
    # scroll ends: darker sand ribbons folded behind the plate
    for side in (0, 1):
        for y in range(4, h - 4):
            for i in range(tail + 3):
                x = i if side == 0 else w - 1 - i
                notch = abs(y - h / 2) < (tail - i) * 0.7 and i < tail - 2
                if notch:
                    continue
                edge = y in (4, h - 5) or i == 0 and False
                c = mix(GILD_MID, GILD_LO, (y - 4) / (h - 9))
                if edge:
                    c = INK
                img.putpixel((x, y), c)
        # outline of the tail
        for y in range(4, h - 4):
            for i in range(tail + 3):
                x = i if side == 0 else w - 1 - i
                p = img.getpixel((x, y))
                if p[3] == 0:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    q = (x + dx, y + dy)
                    if 0 <= q[0] < w and 0 <= q[1] < h and img.getpixel(q)[3] == 0 and (y + dy < 4 or y + dy > h - 5 or True):
                        img.putpixel((x, y), INK)
                        break
    img.alpha_composite(plate, (tail, 0))
    return img


def gem(size=7, colour=SEA):
    """A small cut gem (used as the DNA bullet and level pip)."""
    img = Image.new("RGBA", (size, size), CLEAR)
    c0 = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            d = abs(x - c0) + abs(y - c0)
            if d > c0 + 0.1:
                continue
            if d > c0 - 0.9:
                c = INK
            else:
                lit = (c0 - x) + (c0 - y)
                c = shade(colour, 1.35) if lit > 1 else colour if lit > -1 else shade(colour, 0.6)
            img.putpixel((x, y), c)
    return img


def badge(d=24):
    """The level badge: like a medallion, with a sea-glass well that the DNA progress ring wraps."""
    img = Image.new("RGBA", (d, d), CLEAR)
    c0 = (d - 1) / 2
    for y in range(d):
        for x in range(d):
            r = math.hypot(x - c0, y - c0)
            if r > d / 2:
                continue
            ang = math.atan2(y - c0, x - c0)
            if r > d / 2 - 1:
                c = INK
            elif r > d / 2 - 4:
                c = hexc("0B1719")  # track for the progress ring, drawn in code
            elif r > d / 2 - 5:
                c = INK
            elif r > d / 2 - 6:
                lit = -math.cos(ang + math.pi / 4)
                c = GILD_HI if lit > 0.6 else GILD if lit > -0.3 else GILD_LO
            else:
                c = mix(hexc("2A4C52"), hexc("12262A"), min(1, (y / d) * 1.2))
            img.putpixel((x, y), c)
    return img


def scrim_vignette():
    """Screen-wide dim with darker edges, stretched behind framed screens (64x64, stretched not tiled)."""
    s = 64
    img = Image.new("RGBA", (s, s), CLEAR)
    for y in range(s):
        for x in range(s):
            dx = (x + 0.5 - s / 2) / (s / 2)
            dy = (y + 0.5 - s / 2) / (s / 2)
            v = min(1, math.hypot(dx * 0.9, dy) / 1.25)
            img.putpixel((x, y), (6, 13, 16, int(110 + 110 * v ** 2)))
    return img


def divider(w=32):
    """A gilded rule with a centre gem (nine-slice: 12 px ends hold the gem... tiled middle line)."""
    img = Image.new("RGBA", (w, 5), CLEAR)
    for x in range(w):
        img.putpixel((x, 1), GILD_LO)
        img.putpixel((x, 2), GILD)
        img.putpixel((x, 3), INK)
    return img


def rim(img, inner=8.0):
    """The medallion with its well cut out, drawn over a portrait so the creature shows through a round window."""
    out = img.copy()
    c0 = (img.width - 1) / 2
    for y in range(img.height):
        for x in range(img.width):
            if math.hypot(x - c0, y - c0) <= inner:
                out.putpixel((x, y), CLEAR)
    return out


def button(face, hi, lo, line):
    """A 20 px tall button: ink outline, bevel, a thin trim line and a stone face (nine-slice, 5 px borders)."""
    w, h = 24, 20
    img = Image.new("RGBA", (w, h), CLEAR)
    for y in range(h):
        for x in range(w):
            cx, cy = corner_dist(x, y, w, h)
            if cx + cy < 2:
                continue
            ring = min(cx, cy)
            if cx + cy == 2 or ring == 0:
                c = INK
            elif ring == 1:
                c = hi if (cy == 1 and y < h / 2) or (cx == 1 and x < w / 2) else lo
            elif ring == 2 and line:
                c = line
            else:
                c = stone(x, y, face, 11, 255)
                if y >= h - 4:
                    c = shade(c, 0.85)
            img.putpixel((x, y), c)
    return img


BUTTONS = {
    "button": (hexc("2A4249"), STONE_HI, STONE_LO, None),
    "button_hover": (hexc("33515A"), GILD_HI, GILD_LO, GILD),
    "button_pressed": (hexc("1A2C31"), STONE_LO, STONE_HI, None),
    "button_disabled": (hexc("1B282C"), hexc("22333A"), hexc("142024"), None),
    "button_primary": (GILD, GILD_HI, GILD_LO, None),
    "button_primary_hover": (hexc("F3D58A"), hexc("FFF6DC"), GILD_LO, GILD_HI),
}


def run():
    save(framed_panel(32, 32, SLATE, seed=1), "panel", 8)
    save(framed_panel(32, 32, hexc("2A4249"), seed=2, rivets=False, alpha=255), "card", 5)
    sel = framed_panel(32, 32, hexc("2F4A51"), seed=2, rivets=False, alpha=255)
    for y in range(32):
        for x in range(32):
            cx, cy = corner_dist(x, y, 32, 32)
            if min(cx, cy) == 0 and cx + cy >= 2:
                sel.putpixel((x, y), GILD_HI)
    save(sel, "card_selected", 5)
    save(framed_panel(24, 24, hexc("1A2D33"), seed=3, trim=False, rivets=False, alpha=230), "hud_panel", 3)
    tip = framed_panel(32, 32, hexc("16262B"), seed=4, rivets=False, alpha=248)
    save(tip, "tooltip", 5)
    save(medallion(24), "medallion")
    save(medallion(24, downed=True), "medallion_downed")
    save(rim(medallion(24)), "medallion_rim")
    save(rim(medallion(24, downed=True)), "medallion_rim_downed")
    for name, (face, hi, lo, line) in BUTTONS.items():
        save(button(face, hi, lo, line), name, 5)
    save(carved_slot(22), "slot")
    save(glow_ring(22, (255, 255, 255, 255), 3), "slot_glow")
    save(bar_frame(), "gauge", (4, 3, 4, 3))
    save(banner(), "banner", (16, 8, 16, 8))
    save(gem(7, SEA), "gem_dna")
    save(gem(7, GILD), "gem_sand")
    save(gem(7, CORAL), "gem_coral")
    save(badge(24), "badge")
    save(scrim_vignette(), "scrim")
    save(divider(), "divider", (0, 0, 0, 0))


if __name__ == "__main__":
    run()
    print("wrote", OUT)
