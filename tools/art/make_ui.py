"""Writes the Tidepool UI sprite kit: nine-slice panels, buttons, tabs, slider, bars, slots and frames, plus
9x9 stat icons and 16x16 ability and HUD icons, as GUI sprites (textures/gui/sprites/tidepool/*.png with
.mcmeta nine-slice scaling), following the interface section of the art style guide.

Usage: python3 tools/art/make_ui.py   (from the repository root)
"""
import json
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia",
                   "textures", "gui", "sprites", "tidepool")


def hexc(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


PANEL = hexc("1B2A30", 240)      # 94% opacity
RAISED = hexc("26393F")
OUTLINE = hexc("0B1316")
BEVEL_LIGHT = hexc("3E5C61")
BEVEL_DARK = hexc("13201F")
SAND = hexc("E9C46A")
SAND_DARK = hexc("B8913F")
SAND_LIGHT = hexc("F4DC9C")
DNA = hexc("5CE1CF")
CLEAR = (0, 0, 0, 0)


def save(img, name, border=None, w=None, h=None):
    os.makedirs(OUT, exist_ok=True)
    img.save(os.path.join(OUT, name + ".png"))
    if border is not None:
        meta = {"gui": {"scaling": {"type": "nine_slice", "width": w or img.width, "height": h or img.height, "border": border}}}
        with open(os.path.join(OUT, name + ".png.mcmeta"), "w") as f:
            json.dump(meta, f)
            f.write("\n")


def rounded(w, h, fill, light=None, dark=None, outline=OUTLINE, top=None):
    """A box with a 1 px outline, 2 px rounded corners and a 1 px inner bevel (light top-left, dark bottom-right)."""
    img = Image.new("RGBA", (w, h), CLEAR)
    for y in range(h):
        for x in range(w):
            # corner cut: the outermost corner pixel and its two neighbours are clear
            cx = min(x, w - 1 - x)
            cy = min(y, h - 1 - y)
            if cx + cy < 1:
                continue
            edge = cx == 0 or cy == 0 or (cx == 1 and cy == 1) and False
            if cx == 0 or cy == 0 or (cx + cy == 1):
                img.putpixel((x, y), outline)
            elif cx + cy == 2 and cx == 1 and cy == 1:
                img.putpixel((x, y), outline)  # rounds the corner by one more pixel
            else:
                img.putpixel((x, y), fill)
    if light:
        for x in range(2, w - 2):
            img.putpixel((x, 1), light)
        for y in range(2, h - 2):
            img.putpixel((1, y), light)
    if dark:
        for x in range(2, w - 2):
            img.putpixel((x, h - 2), dark)
        for y in range(2, h - 2):
            img.putpixel((w - 2, y), dark)
    if top:
        for x in range(2, w - 2):
            img.putpixel((x, 0), top)
            img.putpixel((x, 1), top)
    return img


def outlined(img, colour, ring):
    """Draws a 1 px ring (e.g. the sand hover outline) just inside the outline."""
    w, h = img.size
    for x in range(2, w - 2):
        img.putpixel((x, 1), ring)
        img.putpixel((x, h - 2), ring)
    for y in range(2, h - 2):
        img.putpixel((1, y), ring)
        img.putpixel((w - 2, y), ring)
    return img


def kit():
    save(rounded(16, 16, PANEL, BEVEL_LIGHT, BEVEL_DARK), "panel", 4)
    save(rounded(16, 16, RAISED, BEVEL_LIGHT, BEVEL_DARK), "card", 4)
    save(rounded(16, 16, RAISED, BEVEL_LIGHT, BEVEL_DARK), "button", 4)
    save(outlined(rounded(16, 16, RAISED, BEVEL_LIGHT, BEVEL_DARK), RAISED, SAND), "button_hover", 4)
    save(rounded(16, 16, hexc("1F3035"), BEVEL_DARK, BEVEL_LIGHT), "button_pressed", 4)
    save(rounded(16, 16, hexc("1E2C31"), None, None, outline=hexc("142024")), "button_disabled", 4)
    save(rounded(16, 16, SAND, SAND_LIGHT, SAND_DARK), "button_primary", 4)
    save(outlined(rounded(16, 16, SAND_LIGHT, SAND_LIGHT, SAND_DARK), SAND_LIGHT, hexc("FFF3D0")), "button_primary_hover", 4)
    save(rounded(16, 16, PANEL, BEVEL_LIGHT, None), "tab", 4)
    save(rounded(16, 16, RAISED, SAND, None), "tab_selected", 4)
    save(rounded(16, 16, PANEL, BEVEL_LIGHT, BEVEL_DARK, top=SAND), "tooltip", 4)
    # Slider: a sunken 2 px track and a raised handle.
    save(rounded(16, 6, hexc("0F1A1D"), BEVEL_DARK, BEVEL_LIGHT), "slider_track", 2)
    save(rounded(6, 12, RAISED, BEVEL_LIGHT, BEVEL_DARK), "slider_handle", 2)
    save(outlined(rounded(6, 12, RAISED, BEVEL_LIGHT, BEVEL_DARK), RAISED, SAND), "slider_handle_hover", 2)
    # Stat bar background: a sunken 5 px tall trough (the fill is drawn in the stat's colour on top).
    bar = Image.new("RGBA", (8, 5), OUTLINE)
    for y in range(1, 4):
        for x in range(1, 7):
            bar.putpixel((x, y), hexc("0F1A1D"))
    save(bar, "bar", 1)
    # Chips (ability and passive tags) and the 18x18 HUD slot.
    save(rounded(12, 12, RAISED, BEVEL_LIGHT, BEVEL_DARK), "chip", 3)
    save(rounded(18, 18, hexc("1B2A30", 220), BEVEL_DARK, BEVEL_LIGHT), "slot", 3)
    save(outlined(rounded(18, 18, hexc("1B2A30", 220), BEVEL_DARK, BEVEL_LIGHT), RAISED, SAND), "slot_ready", 3)
    # Portrait frame: a sunken window with a sand rim, for the species card and the pack roster.
    save(rounded(16, 16, hexc("0F1A1D", 200), BEVEL_DARK, BEVEL_LIGHT, outline=OUTLINE, top=None), "portrait", 4)
    # Floor disc under a portrait creature: an ellipse in two tones.
    disc = Image.new("RGBA", (32, 8), CLEAR)
    for y in range(8):
        for x in range(32):
            dx, dy = (x + 0.5 - 16) / 16, (y + 0.5 - 4) / 4
            d = dx * dx + dy * dy
            if d <= 1:
                disc.putpixel((x, y), hexc("26393F") if d > 0.55 else hexc("2E464C"))
    save(disc, "floor_disc")


# ---- icons: a fill map (c colour, h highlight, s shadow, k dark detail) gets an automatic 1 px outline.
def shade(rgb, f):
    return tuple(max(0, min(255, int(v * f))) for v in rgb[:3]) + (255,)


def icon(rows, colour, size=9, scale=1):
    base = hexc(colour)
    pal = {"c": base, "h": shade(base, 1.25), "s": shade(base, 0.72), "k": hexc("1E1B26"), "w": hexc("F1EBDD")}
    img = Image.new("RGBA", (size, size), CLEAR)
    gh, gw = len(rows) * scale, len(rows[0]) * scale
    ox, oy = (size - gw) // 2, (size - gh) // 2
    filled = set()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            for sy in range(scale):
                for sx in range(scale):
                    p = (ox + x * scale + sx, oy + y * scale + sy)
                    img.putpixel(p, pal[ch])
                    filled.add(p)
    for (x, y) in list(filled):
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + dx, y + dy)
            if 0 <= q[0] < size and 0 <= q[1] < size and q not in filled and img.getpixel(q)[3] == 0:
                img.putpixel(q, OUTLINE)
    return img


ICONS9 = {
    "health": ("E76F51", [".cc.cc.", "chcccc", "chccccc", "ccccccs", ".ccccs.", "..ccs..", "...s..."]),
    "speed": ("A7D65A", ["hh.hh..", ".cc.cc.", "..cc.cc", ".cc.cc.", "ss.ss.."]),
    "attack": ("F4A261", ["h...h.h", "c..c.c.", ".cc.c.c", ".c.c.c.", "s.s.s..", "......."]),
    "armour": ("9AA8BD", ["hhhhhhc", "hcccccs", "hcccccs", "ccccccs", ".cccss.", "..css..", "...s..."]),
    "senses": ("B79CEB", ["..hhh..", ".ccccc.", "cckwkcc", ".ccccc.", "..sss.."]),
    "jump": ("6EC5E9", ["...h...", "..hcc..", ".ccccs.", "...c...", "...c...", "...s..."]),
    "dna": ("5CE1CF", ["h...h", ".c.c.", "..c..", ".s.s.", "s...s", ".c.c.", "..h.."]),
    "complexity": ("9FB3B0", ["hhhhh", ".....", "ccccc", ".....", "sssss"]),
    "parts": ("E9C46A", [".hh.", "hccc", "cccs", ".ss."]),
    "level": ("E9C46A", ["...h...", "..hcc..", "hhcccss", ".ccccs.", ".cs.cs.", "s.....s"]),
}

ICONS16 = {
    "ability_lunge": ("F4A261", ["hhhhhhh", ".c.c.c.", ".......", ".s.s.s.", "sssssss"]),
    "ability_roar": ("E76F51", ["c..h..c", ".c.h.c.", "..chc..", "hhhchhh", "..csc..", ".s.s.s.", "s..s..s"]),
    "ability_dash": ("A7D65A", ["hh.....", ".cc....", "..cccc.", ".cc....", "ss....."]),
    "ability_style": ("E9C46A", ["...h...", "..hcc..", "hhcccss", ".ccccs.", ".cs.cs.", "s.....s"]),
    "stance_social": ("FF77CC", [".cc.cc.", "chcccc", "chccccc", "ccccccs", ".ccccs.", "..ccs..", "...s..."]),
    "rapport": ("FF77CC", [".h.h.", "hcccc", "ccccs", ".ccs.", "..s.."]),
    "pack": ("E9C46A", ["hh...hh", "cc...cc", ".......", "..hhh..", ".ccccc.", "ccccccc", "sssssss"]),
}


def icons():
    for name, (col, rows) in ICONS9.items():
        rows = [r.ljust(max(len(x) for x in rows), ".") for r in rows]
        save(icon(rows, col, 9), "icon_" + name)
    for name, (col, rows) in ICONS16.items():
        rows = [r.ljust(max(len(x) for x in rows), ".") for r in rows]
        save(icon(rows, col, 16, 2), name)


if __name__ == "__main__":
    kit()
    icons()
    print("wrote", OUT)
