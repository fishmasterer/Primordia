"""Writes the Tidepool UI sprite kit: nine-slice panels, buttons, tabs, slider, bars, slots and frames, plus
9x9 stat icons and 16x16 ability and HUD icons, as GUI sprites (textures/gui/sprites/tidepool/*.png with
.mcmeta nine-slice scaling), following the interface section of the art style guide.

Usage: python3 tools/art/make_ui.py   (from the repository root)
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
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
    # The three paths (docs/glossary.md): one colour and icon per path in every stage, after Spore's green, blue and
    # red cards. Colours match core/lineage/Path.java.
    "path_peaceful": ("5FB04A", ["....hhh", "..hhcch", ".hccccs", ".cccss.", "cccs...", "cs.....", "s......"]),
    "path_middle": ("4A8FD0", [".h.h.h.", ".c.c.c.", ".ccccc.", "hcccccs", ".ccccs.", "..sss.."]),
    "path_aggressive": ("C8463C", ["hhhhhhh", ".ccccs.", ".cccs..", "..ccs..", "..cs...", "...s..."]),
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


# ---- hand-pixelled icons (override the generated ones above) --------------------------------------------------------------------------------------------------
# Each icon is a grid of characters. 'o' outline, '.' clear, digits are shades from the icon's ramp
# (1 lightest .. 4 darkest), 'w' warm white, 'k' near black detail.

def art(name, rows, ramp, extra=None, prefix=""):
    h = len(rows)
    w = len(rows[0])
    im = Image.new("RGBA", (w, h), CLEAR)
    px = im.load()
    cmap = {"o": OUTLINE, ".": CLEAR, "w": hexc("F1EBDD"), "k": hexc("0B1316")}
    for i, c in enumerate(ramp):
        cmap[str(i + 1)] = hexc(c)
    if extra:
        cmap.update({k: hexc(v) for k, v in extra.items()})
    for y, row in enumerate(rows):
        assert len(row) == w, (name, y, row)
        for x, ch in enumerate(row):
            px[x, y] = cmap[ch]
    save(im, prefix + name)
    return im


CORAL = ["F7A58F", "E76F51", "C24F35", "8E3523"]
LIME = ["D3F08F", "A7D65A", "7DAA36", "557822"]
ORANGE = ["FBD0A0", "F4A261", "D4793A", "9E5524"]
STEEL = ["D3DBE6", "9AA8BD", "6F7D93", "4B566A"]
VIOLET = ["DCCDF7", "B79CEB", "8D6FC9", "63499A"]
SKY = ["B6E6F6", "6EC5E9", "3F9BC4", "286E90"]
CYAN = ["B4F5EC", "5CE1CF", "2FB3A2", "1B7F73"]
SANDR = ["FFF0C2", "E9C46A", "C49A45", "8C6A2A"]
LEAF = ["C8EE9A", "7BD389", "4FA25E", "2F6E3E"]
BONE = ["FFFFFF", "F1EBDD", "C9BFA8", "8F8573"]
MEAT = ["F7A58F", "E5646B", "B8434A", "7E2A30"]
GREY = ["C9D2D0", "9FB3B0", "6F807E", "4A5856"]


def art9(name, rows, ramp, extra=None):
    """9x9 icons are read as Tidepool.icon(name), i.e. the sprite icon_<name>."""
    return art(name, rows, ramp, extra, prefix="icon_")


def art_icons9():
    art9("health", [
        ".oo...oo.",
        "o12o.o22o",
        "o122o223o",
        "o2222223o",
        ".o22223o.",
        "..o223o..",
        "...o3o...",
        "....o....",
        ".........",
    ], CORAL)
    art9("speed", [
        ".........",
        "oo..oo...",
        "o1o.o1o..",
        ".o2o.o2o.",
        "..o2o.o2o",
        ".o3o.o3o.",
        "o3o.o3o..",
        "oo..oo...",
        ".........",
    ], LIME)
    art9("attack", [
        "......o.o",
        ".....o1o1",
        "..o.o1o1o",
        ".o1o12o2o",
        "o1o12o2o.",
        "o2o22o3o.",
        "o2o3o3o..",
        "o3o3oo...",
        ".oooo....",
    ], ORANGE)
    art9("armour", [
        "ooooooooo",
        "o1112223o",
        "o1122223o",
        "o1222233o",
        ".o222233o",
        ".o222333o",
        "..o2333o.",
        "...o33o..",
        "....oo...",
    ], STEEL)
    art9("senses", [
        ".........",
        "..ooooo..",
        ".o11111o.",
        "o12okk21o",
        "o2okwk32o",
        "o23okk33o",
        ".o33333o.",
        "..ooooo..",
        ".........",
    ], VIOLET)
    art9("jump", [
        "....o....",
        "...o1o...",
        "..o112o..",
        ".o11223o.",
        "ooo223ooo",
        "..o223o..",
        "..o233o..",
        "..o333o..",
        "..ooooo..",
    ], SKY)
    art9("dna", [
        ".oo...oo.",
        ".o1o.o3o.",
        ".o1wwww3o",
        "..o1oo3o.",
        "...o13o..",
        "..o3oo1o.",
        ".o3wwww1o",
        ".o3o.o1o.",
        ".oo...oo.",
    ], CYAN)
    art9("complexity", [
        "...ooo...",
        ".oo111oo.",
        "o1111222o",
        "oo1122ooo",
        "o3oo2o33o",
        "o333o333o",
        "o333o334o",
        ".oo3o4oo.",
        "...ooo...",
    ], SANDR)
    art9("diet_plant", [
        ".....ooo.",
        "...oo112o",
        "..o11122o",
        ".o11222o.",
        ".o1223o..",
        "o1233o...",
        "o233o....",
        "oo3o.....",
        "o.o......",
    ], LEAF)
    art9("diet_meat", [
        "....ooo..",
        "...o122o.",
        "..o12223o",
        "..o22233o",
        ".oo2233o.",
        "o1oo33o..",
        "o11ooo...",
        ".o1o.....",
        "..o......",
    ], MEAT, {"5": "F1EBDD"})
    art9("diet_omni", [
        ".....ooo.",
        "...oo112o",
        "..o11122o",
        ".o1122oo.",
        ".o12oo2o.",
        "o12o223o.",
        "o2o2333o.",
        "ooo.ooo..",
        "o........",
    ], LEAF, {"2": "7BD389", "3": "E5646B"})
    art9("order_follow", [
        ".....ooo.",
        "....o112o",
        "....o123o",
        "....o233o",
        ".ooo.ooo.",
        "o112o....",
        "o123o....",
        "o233o....",
        ".ooo.....",
    ], SANDR)
    art9("order_stay", [
        ".........",
        ".ooo.ooo.",
        ".o1o.o1o.",
        ".o2o.o2o.",
        ".o2o.o2o.",
        ".o2o.o2o.",
        ".o3o.o3o.",
        ".ooo.ooo.",
        ".........",
    ], SANDR)
    art9("order_hunt", [
        "...ooo...",
        "..o.1.o..",
        ".o..1..o.",
        "o...o...o",
        "o11o2o22o",
        "o...o...o",
        ".o..2..o.",
        "..o.2.o..",
        "...ooo...",
    ], MEAT)
    art9("lock", [
        "..ooooo..",
        ".o1ooo1o.",
        ".o2o.o2o.",
        "ooooooooo",
        "o1112223o",
        "o112k223o",
        "o122k233o",
        "o2223333o",
        "ooooooooo",
    ], SANDR)
    art9("downed", [
        "..ooooo..",
        ".o11111o.",
        "o1kk1kk2o",
        "o1kk2kk2o",
        "o2222223o",
        ".o2k2k3o.",
        ".oo3o3oo.",
        "..ooooo..",
        ".........",
    ], BONE)
    art9("heart_social", [
        ".oo...oo.",
        "o12o.o22o",
        "o122o223o",
        "o2222223o",
        ".o22223o.",
        "..o223o..",
        "...o3o...",
        "....o....",
        ".........",
    ], LEAF)
    art9("miss", [
        ".........",
        ".oo...oo.",
        "o12o.o12o",
        ".o22o22o.",
        "..o222o..",
        ".o23o33o.",
        "o23o.o33o",
        ".oo...oo.",
        ".........",
    ], MEAT)
    art9("miss_empty", [
        ".........",
        "..ooooo..",
        ".o.....o.",
        ".o.....o.",
        ".o.....o.",
        ".o.....o.",
        ".o.....o.",
        "..ooooo..",
        ".........",
    ], GREY)

    # Town and rival-city emblems (Other towns list, held cities, offers)
    art9("banner", [
        "o........",
        "oooooooo.",
        "o122222o.",
        "o12ww22o.",
        "o122223o.",
        "o12223o..",
        "o12223o..",
        "oooooo...",
        "o........",
    ], CORAL)
    art9("crown", [
        ".........",
        "o...o...o",
        "oo.o1o.oo",
        "o1o121o1o",
        "o1222221o",
        "o12w2w23o",
        "o3333333o",
        "ooooooooo",
        ".........",
    ], SANDR)
    # The five faces of a feeling, coldest first, in the relation bands' colours (core/social/Feeling)
    for name, ramp, mouth in (
        ("furious", ["E98A7F", "C8463C", "9E322B", "6E1F1B"], ("o1k222k3o", "o2ok2ko3o", "o2222233o", "o22kkk33o", ".ok333ko.")),
        ("upset", ["F0BC83", "D98C3A", "AD6B26", "754616"], ("o1122223o", "o1k222k3o", "o2222233o", "o22kkk33o", ".ok333ko.")),
        ("calm", ["CBCFD2", "9FA4A8", "7B8084", "54585B"], ("o1122223o", "o1k222k3o", "o2222233o", "o2222233o", ".okkkkko.")),
        ("pleased", ["C6E6B0", "8CC56A", "659A47", "42692C"], ("o1122223o", "o1k222k3o", "o2222233o", "o2k222k3o", ".o2kkk3o.")),
        ("delighted", ["97D9B4", "4FB07A", "348659", "1F5A3A"], ("o1k222k3o", "o1k222k3o", "o2222233o", "o2kwwwk3o", ".o2kkk3o.")),
    ):
        art9("face_" + name, ["..ooooo..", ".o11122o.", *mouth, "..ooooo..", "........."], ramp)
    # materials: cut timber and stone
    art9("materials", [
        ".........",
        ".ooooooo.",
        "o1222223o",
        "ooooooooo",
        "o12o1223o",
        "o23o2233o",
        "ooooooooo",
        "o1223o12o",
        "ooooooooo",
    ], ORANGE)
    art9("coin", [
        "..ooooo..",
        ".o11122o.",
        "o1122223o",
        "o12ooo23o",
        "o12o.o33o",
        "o22ooo33o",
        "o2223334o",
        ".o33344o.",
        "..ooooo..",
    ], SANDR)
    art9("blade", [
        ".......oo",
        "......o1o",
        ".....o12o",
        "....o12o.",
        "oo.o12o..",
        ".oo12o...",
        "..o3o....",
        ".o3oo....",
        "o3o......",
    ], STEEL)
    art9("lantern", [
        "...ooo...",
        "..o...o..",
        ".ooooooo.",
        ".o3wwy3o.",
        ".o3wyy3o.",
        ".o3yyy3o.",
        ".ooooooo.",
        "..o343o..",
        "...ooo...",
    ], STEEL, {"y": "F2C14E"})
    # parts: a bone, the editor's unit of "something to build with"
    art9("parts", [
        ".........",
        ".........",
        ".oo...oo.",
        "o11ooo12o",
        ".o11122o.",
        "o23ooo33o",
        ".oo...oo.",
        ".........",
        ".........",
    ], BONE)


def art_icons16():
    art("ability_lunge", [
        "................",
        "..oooooooooooo..",
        ".o111111111122o.",
        ".o1ow1ow1ow22o..",
        "..oo.oo.oo.oo...",
        "................",
        "................",
        "..oo.oo.oo.oo...",
        ".o3ow3ow3ow33o..",
        ".o333333333334o.",
        "..oooooooooooo..",
        "................",
        "....ooo..ooo....",
        "...o1o....o2o...",
        "....o......o....",
        "................",
    ], ORANGE)
    art("ability_roar", [
        "................",
        "..........o.....",
        "...oooo....o.o..",
        "..o1122o...o..o.",
        ".o112222o.o.o.o.",
        ".o12kk22o.o.o.o.",
        ".o2kwkk3o.o.o.o.",
        ".o2kkkk3o.o.o.o.",
        ".o2kkk33o.o.o.o.",
        ".o223333o.o.o.o.",
        "..o2333o...o..o.",
        "...oooo....o.o..",
        "..........o.....",
        "................",
        "................",
        "................",
    ], CORAL)
    art("ability_dash", [
        "................",
        "................",
        "........oo......",
        ".......o1o......",
        "..ooo...o1o.....",
        ".........o1o....",
        ".oooooo...o12o..",
        "..........o122o.",
        ".oooooo...o233o.",
        ".........o23o...",
        "..ooo...o3o.....",
        ".......o3o......",
        "........oo......",
        "................",
        "................",
        "................",
    ], LIME)
    art("ability_spit", [
        "................",
        "................",
        "................",
        "..........oooo..",
        ".........o1112o.",
        "...oo...o11w122o",
        "..o2o..o112222o.",
        "...oo..o122223o.",
        ".......o122233o.",
        "..oo....o2333o..",
        ".o23o....oooo...",
        "..oo..oo........",
        "......o3o.......",
        ".......o........",
        "................",
        "................",
    ], LEAF)
    art("ability_beam", [
        "................",
        "................",
        "............oo..",
        "...........o1o..",
        "..oooo....o1o...",
        ".o1122o..o1o....",
        ".o12w22oo1o.....",
        ".o1ww111wo......",
        ".o122222oo......",
        ".o2222233o......",
        "..o22333o.......",
        "...oooo.........",
        "................",
        "................",
        "................",
        "................",
    ], CORAL)
    art("ability_rail", [
        "................",
        "................",
        "................",
        "..oooooooooooo..",
        ".o111111111122o.",
        "..oooooooooooo..",
        "..........oo....",
        ".ooooooooo1wo...",
        ".o2222222211wo..",
        ".ooooooooo1wo...",
        "..........oo....",
        "..oooooooooooo..",
        ".o222222222333o.",
        "..oooooooooooo..",
        "................",
        "................",
    ], STEEL)
    art("ability_stun", [
        "................",
        ".......oooo.....",
        "......o11o......",
        ".....o11o.......",
        "....o11o........",
        "...o111oooo.....",
        "..o1112222o.....",
        "..oooo222o......",
        ".....o22o.......",
        "....o22o........",
        "....o2o.........",
        "...o3o..........",
        "...oo...........",
        "................",
        "................",
        "................",
    ], SKY)
    art("ability_sparks", [
        "................",
        "..o.........o...",
        ".o1o...o...o1o..",
        "..o1o.o1o.o1o...",
        "...o2oo1oo2o....",
        "....o2o1o2o.....",
        "....oo222oo.....",
        ".....o2w2o......",
        "....oo222oo.....",
        ".....o333o......",
        ".....o333o......",
        "......ooo.......",
        "................",
        "................",
        "................",
        "................",
    ], CYAN)
    art("display_call", [
        "................",
        ".......oooooo...",
        ".......o1122o...",
        ".......oooo2o...",
        ".......o...o2o..",
        ".......o...o2o..",
        ".......o....oo..",
        ".......o........",
        "....oooo........",
        "...o1122o.......",
        "..o112223o......",
        "..o122333o......",
        "..o223334o......",
        "...o3344o.......",
        "....oooo........",
        "................",
    ], SKY)
    art("display_dance", [
        "................",
        "......ooo.......",
        ".....o112o......",
        ".....o122o......",
        "......ooo.......",
        "....oo2oo..oo...",
        "...o1o22oooo2o..",
        "..o1o.o22oo.oo..",
        "..oo..o223o.....",
        "......o2o3o.....",
        ".....o2o.o3o....",
        "....o2o...o3o...",
        "...o3o.....o3o..",
        "...oo.......oo..",
        "................",
        "................",
    ], VIOLET)
    art("display_flare", [
        "................",
        "...o...oo...o...",
        "..o1o.o11o.o1o..",
        "..o12oo12oo12o..",
        "...o12o12o12o...",
        "...o122222o2o...",
        "..oo12222222oo..",
        ".o112222222233o.",
        ".o222222233333o.",
        "..oo2222333333o.",
        "....oo233333oo..",
        "......o333oo....",
        ".......o3o......",
        "........o.......",
        "................",
        "................",
    ], ORANGE)
    art("display_glow", [
        "................",
        ".......oo.......",
        ".......o1o......",
        ".......o1o......",
        "......o112o.....",
        ".....o11122o....",
        "..ooo1111222ooo.",
        ".o111111122223o.",
        "..ooo1222223ooo.",
        ".....o12223o....",
        "......o223o.....",
        ".......o3o......",
        ".......o3o......",
        "........o.......",
        "................",
        "................",
    ], SANDR)
    art("stance_combat", [
        "................",
        ".oo..........oo.",
        ".o1o........o1o.",
        "..o1o......o1o..",
        "...o2o....o2o...",
        "....o2o..o2o....",
        ".....o2oo2o.....",
        "......o22o......",
        "......o23o......",
        ".....o3oo3o.....",
        "..oo.o3o.o3o.oo.",
        "..o3o3o...o3o3o.",
        "...o3o.....o3o..",
        "..o4oo.....oo4o.",
        "..ooo.......ooo.",
        "................",
    ], CORAL)
    art("stance_explore", [
        "................",
        ".....oo..oo.....",
        "....o12oo12o....",
        "....o12oo12o....",
        ".oo.o23oo23o.oo.",
        "o12o.oo..oo.o12o",
        "o123o......o123o",
        ".o23o.oooo.o23o.",
        "..oo.o1122o.oo..",
        "....o112223o....",
        "...o11222223o...",
        "..o1122222233o..",
        "..o1222222233o..",
        "...o22333322o...",
        "....oooooooo....",
        "................",
    ], SANDR)
    art("stance_social", [
        "................",
        "................",
        "..oooo....oooo..",
        ".o1122o..o1122o.",
        "o111222oo122223o",
        "o11222222222223o",
        "o12222222222233o",
        ".o222222222233o.",
        "..o2222222233o..",
        "...o22222233o...",
        "....o222233o....",
        ".....o2233o.....",
        "......o33o......",
        ".......oo.......",
        "................",
        "................",
    ], LEAF)
    art("ability_style", [
        "................",
        ".......oo.......",
        "......o11o......",
        "......o12o......",
        ".....o1122o.....",
        "ooooo111222ooooo",
        "o11111112222223o",
        ".o112222222233o.",
        "..o1222222233o..",
        "...o22222333o...",
        "...o2223o333o...",
        "..o223oo.o33o...",
        "..o23o....o34o..",
        ".o23o......o4o..",
        ".ooo........ooo.",
        "................",
    ], SANDR)
    art("nest_evolve", [
        "..oo........oo..",
        "..o1o......o3o..",
        "...o1o....o3o...",
        "...o11oooo33o...",
        "....o1wwww3o....",
        ".....o1oo3o.....",
        "......o13o......",
        "......o31o......",
        ".....o3oo1o.....",
        "....o3wwww1o....",
        "...o33oooo11o...",
        "...o3o....o1o...",
        "..o3o......o1o..",
        "..o2o......o2o..",
        "..oo........oo..",
        "................",
    ], CYAN)
    art("nest_call", [
        "................",
        "......oooo......",
        ".....o1112o.....",
        "....o111222o....",
        "...o1112222o....",
        "...o1122o22o....",
        "..o1122o.o23o...",
        "..o122o...o3o...",
        "..o2223o.o33o...",
        "..o2222oo333o...",
        "..o222233333o...",
        "...o2233333o....",
        "....o33333o.....",
        ".....ooooo......",
        "................",
        "................",
    ], BONE)
    art("nest_food", [
        "................",
        "...........oo...",
        "..........o1o...",
        ".....ooo.o12o...",
        "....o112oo2o....",
        "...o1122223o....",
        "..o1122222oo....",
        "..o122223o......",
        "..o22223oo.oo...",
        "...o233o..o12o..",
        "....ooo..o1223o.",
        ".........o2233o.",
        "..........o33o..",
        "...........oo...",
        "................",
        "................",
    ], MEAT)
    art("nest_home", [
        "................",
        "................",
        "................",
        "....oooooooo....",
        "...o11o11o12o...",
        "..o1o22o22o23o..",
        ".o1222222222223o",
        ".o2oo22oo23oo3o.",
        ".o22o2o22o3o33o.",
        "..o2222223333o..",
        "...oo233333oo...",
        ".....ooooooo....",
        "................",
        "................",
        "................",
        "................",
    ], SANDR)
    art("team", [
        "................",
        "....ooo...ooo...",
        "...o112o.o112o..",
        "...o123o.o123o..",
        "....ooo...ooo...",
        "...o1122oo1122o.",
        "..o112223112223o",
        "..o122233122233o",
        "..o222333222333o",
        "...ooooooooooooo",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
    ], SKY)


def extras():
    """Frames added for the HUD and screens: an inset well, a selected card, and a white slot edge tinted by stance."""
    save(rounded(16, 16, hexc("142127"), BEVEL_DARK, BEVEL_LIGHT), "well", 4)
    save(outlined(rounded(16, 16, RAISED, BEVEL_LIGHT, BEVEL_DARK), RAISED, SAND), "card_selected", 4)
    edge = Image.new("RGBA", (18, 18), CLEAR)
    for i in range(18):
        for (x, y) in ((i, 0), (i, 17), (0, i), (17, i)):
            if min(x, 17 - x) + min(y, 17 - y) >= 1:
                edge.putpixel((x, y), (255, 255, 255, 255))
    save(edge, "slot_edge", 3)


if __name__ == "__main__":
    kit()
    icons()
    extras()
    art_icons9()
    art_icons16()
    import make_ui_ornate
    make_ui_ornate.run()
    import make_ui_kits
    make_ui_kits.run()
    import make_ui_nest
    make_ui_nest.run()
    import make_ui_contexts
    make_ui_contexts.run()
    import make_ui_hide
    make_ui_hide.run()
    import make_hazards
    make_hazards.run()
    print("wrote", OUT)
