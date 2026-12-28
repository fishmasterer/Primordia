"""Writes what the rooms inside ships are made of: the textures, models and block states of their walls, decks, glass,
dashboards and seats. Every wall and deck texture meets itself without a seam, so that a room reads as panels and not as
single blocks.

How each maker fits its rooms out is in make_ship_insides.py, which this runs: it makes the furniture once more in each maker's colours.

Usage: python3 tools/art/make_ship_rooms.py   (from the repository root)
"""
import json
import os
import random
import sys

from PIL import Image

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia")

CREAM, CREAM_LIGHT, CREAM_DARK, SEAM = 0xD9D4C6, 0xE6E1D4, 0xC4BEAE, 0x9C978A
CHAR, CHAR_LIGHT, CHAR_DARK, INK = 0x3A3F4A, 0x4B515E, 0x2C3039, 0x1C1F26
ORANGE, ORANGE_DARK, GLOW, TEAL = 0xD8942E, 0xA56B1E, 0xFFF2C8, 0x6AE8D8
WOOD, WOOD_LIGHT, WOOD_DARK = 0x8A5F3C, 0x9C6E48, 0x6E4A2E
HIDE, HIDE_LIGHT, HIDE_DARK = 0x7A4A32, 0x925C40, 0x5C3624


STYLE = ""  # "_iron" and so on while a maker's own are made
SHELL = ("ship_wall", "ship_deck", "ship_ceiling", "ship_window", "ship_lamp", "ship_locker", "ship_crate")  # nobody's but the plain ones


def own(name):
    """A texture or a model by its name in the style being made: the shell's come from make_ship_insides.py."""
    return name + ("" if name.startswith(SHELL) and name != "ship_deck_cockpit" else STYLE)


def rgba(c, a=255):
    return (c >> 16 & 255, c >> 8 & 255, c & 255, a)


class Tile:
    def __init__(self, base, grain=3, seed=1):
        r = random.Random(seed)
        self.img = Image.new("RGBA", (16, 16))
        for y in range(16):
            for x in range(16):
                d = r.randint(-grain, grain)
                self.img.putpixel((x, y), tuple(max(0, min(255, v + d)) for v in rgba(base)[:3]) + (255,))

    def box(self, x0, y0, x1, y1, c, a=255):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.img.putpixel((x, y), rgba(c, a))
        return self

    def save(self, name):
        if not STYLE or own(name) != name:
            self.img.save(os.path.join(ASSETS, "textures", "block", own(name) + ".png"))


def clear():
    t = Tile(0)
    t.img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    return t


def textures():
    # Walls: a dark skirting with a line of light, a padded panel, and a dark cornice.
    Tile(CREAM).box(0, 0, 0, 15, SEAM).box(1, 0, 1, 15, CREAM_LIGHT).box(15, 0, 15, 15, CREAM_DARK).box(4, 4, 11, 4, CREAM_DARK).box(4, 11, 11, 11, CREAM_LIGHT).save("ship_wall")
    Tile(CREAM, seed=2).box(0, 0, 0, 8, SEAM).box(1, 0, 1, 8, CREAM_LIGHT).box(15, 0, 15, 8, CREAM_DARK).box(0, 8, 15, 8, ORANGE).box(0, 9, 15, 9, ORANGE_DARK) \
        .box(0, 10, 15, 15, CHAR).box(0, 10, 15, 10, CHAR_LIGHT).box(0, 15, 15, 15, INK).save("ship_wall_low")
    t = Tile(CREAM, seed=3).box(0, 0, 0, 15, SEAM).box(1, 0, 1, 15, CREAM_LIGHT).box(15, 0, 15, 15, CREAM_DARK).box(0, 0, 15, 4, CHAR).box(0, 0, 15, 0, INK).box(0, 5, 15, 5, SEAM)
    for x in (3, 6, 9, 12):
        t.box(x, 2, x + 1, 3, INK)
    t.save("ship_wall_high")
    # The ceiling: dark, ribbed, so that the lamps and the windows are what is bright.
    t = Tile(CHAR, seed=4).box(0, 0, 15, 0, INK).box(0, 1, 15, 1, CHAR_LIGHT)
    for y in (5, 9, 13):
        t.box(2, y, 13, y, CHAR_DARK)
    t.box(0, 0, 0, 15, CHAR_DARK).save("ship_ceiling")
    # Decks, one for each kind of room.
    t = Tile(CHAR_LIGHT, seed=5).box(0, 0, 15, 0, CHAR_DARK).box(0, 0, 0, 15, CHAR_DARK)
    for y in range(3, 15, 4):
        for x in range(3, 15, 4):
            t.box(x, y, x + 1, y, 0x5E6573)
    t.save("ship_deck")
    t = Tile(CHAR_DARK, 2, 6)
    for y in range(0, 16, 4):
        t.box(0, y, 15, y, INK)
    t.box(0, 0, 0, 15, INK).save("ship_deck_cockpit")
    t = Tile(WOOD, 4, 7)
    for y in range(0, 16, 4):
        t.box(0, y, 15, y, WOOD_DARK).box(0, y + 1, 15, y + 1, WOOD_LIGHT)
        t.box((y * 5 + 3) % 16, y, (y * 5 + 3) % 16, y + 3, WOOD_DARK)
    t.save("ship_deck_cabin")
    t = Tile(0x7C8088, 3, 8)
    for i in range(16):
        for j in range(16):
            if (i + j) % 8 == 0 and i % 4 != 0:
                t.box(i, j, i, j, 0x989CA4)
            elif (i - j) % 8 == 4 and i % 4 != 0:
                t.box(i, j, i, j, 0x686C74)
    t.box(0, 0, 15, 0, 0x5A5E66).box(0, 0, 0, 15, 0x5A5E66).save("ship_deck_hold")
    t = Tile(INK, 2, 9)
    for i in range(0, 16, 4):
        t.box(i, 0, i, 15, 0x5A606C).box(0, i, 15, i, 0x5A606C)
    t.box(0, 0, 15, 0, ORANGE_DARK).save("ship_deck_engine")
    # Glass: nearly nothing, but for a seam.
    t = clear().box(0, 0, 0, 15, 0xBFE4EE, 34).box(0, 15, 15, 15, 0xBFE4EE, 34)
    t.save("ship_window")
    t = Tile(CHAR_DARK, 2, 10).box(1, 1, 14, 14, CREAM_DARK).box(2, 2, 13, 13, 0xF4F6EE).box(2, 7, 13, 8, 0xE4E8DC)
    t.save("ship_lamp")
    # The dashboard: its body, its top with keys, its dark screen and the grips.
    Tile(CREAM_DARK, 3, 11).box(0, 0, 15, 1, ORANGE).box(0, 2, 15, 2, ORANGE_DARK).box(0, 3, 0, 15, SEAM).box(0, 12, 15, 15, CHAR).save("ship_dash_side")
    t = Tile(CHAR, 2, 12)
    keys = [ORANGE, TEAL, CREAM, CREAM, 0xC4483A, CREAM]
    for i in range(6):
        t.box(1 + i * 2 + i // 3 * 2, 10, 1 + i * 2 + i // 3 * 2, 10, keys[i]).box(1 + i * 2 + i // 3 * 2, 12, 1 + i * 2 + i // 3 * 2, 12, keys[(i * 5 + 2) % 6])
    t.save("ship_dash_top")
    Tile(INK, 1, 13).box(0, 0, 15, 0, CHAR_LIGHT).box(0, 15, 15, 15, CHAR_LIGHT).box(0, 0, 0, 15, CHAR_LIGHT).box(15, 0, 15, 15, CHAR_LIGHT).save("ship_dash_screen")
    t = Tile(HIDE, 4, 14).box(0, 0, 15, 0, HIDE_LIGHT).box(0, 15, 15, 15, HIDE_DARK)
    for y in (5, 10):
        t.box(0, y, 15, y, HIDE_DARK).box(0, y + 1, 15, y + 1, HIDE_LIGHT)
    t.save("ship_seat")
    # The rooms' pieces (RoomKind): the Ship's Nest, a bunk, the Galley's larder and stove, the Fitter's bench.
    t = Tile(CHAR, 2, 15).box(0, 0, 15, 0, ORANGE).box(0, 15, 15, 15, ORANGE_DARK).box(0, 0, 0, 15, ORANGE_DARK).box(15, 0, 15, 15, ORANGE_DARK)
    t.box(3, 3, 12, 9, INK).box(4, 4, 11, 8, 0x1F4A48)
    for x, y in ((5, 6), (7, 5), (9, 6), (10, 7), (6, 7)):
        t.box(x, y, x, y, TEAL)
    t.box(3, 11, 12, 12, CREAM_DARK).save("ship_nest")
    t = Tile(HIDE_LIGHT, 3, 16).box(0, 0, 15, 1, CREAM_LIGHT).box(0, 2, 15, 2, CREAM_DARK)
    for y in (6, 11):
        t.box(0, y, 15, y, HIDE)
    t.save("ship_bunk")
    Tile(CHAR_LIGHT, 2, 17).box(0, 0, 15, 0, CHAR_DARK).box(0, 15, 15, 15, CHAR_DARK).box(0, 0, 0, 15, CHAR_DARK).box(15, 0, 15, 15, CHAR_DARK).save("ship_bunk_frame")
    t = Tile(WOOD, 4, 18).box(0, 0, 15, 0, WOOD_DARK).box(0, 15, 15, 15, WOOD_DARK).box(7, 1, 8, 14, WOOD_DARK).box(0, 0, 0, 15, WOOD_DARK).box(15, 0, 15, 15, WOOD_DARK)
    t.box(5, 7, 5, 8, CREAM).box(10, 7, 10, 8, CREAM).box(1, 4, 6, 4, WOOD_LIGHT).box(9, 4, 14, 4, WOOD_LIGHT).save("ship_larder")
    t = Tile(CHAR, 2, 19).box(0, 0, 15, 1, CREAM_DARK).box(2, 5, 13, 13, INK).box(3, 6, 12, 12, CHAR_DARK).box(4, 11, 11, 11, ORANGE).box(5, 10, 10, 10, ORANGE_DARK)
    t.save("ship_stove")
    t = Tile(CHAR, 2, 20)
    for c in ((3, 3), (11, 3), (3, 11), (11, 11)):
        t.box(c[0], c[1], c[0] + 2, c[1] + 2, INK).box(c[0] + 1, c[1] + 1, c[0] + 1, c[1] + 1, ORANGE)
    t.save("ship_stove_top")
    t = Tile(WOOD_LIGHT, 3, 21).box(0, 0, 15, 0, WOOD_DARK).box(0, 15, 15, 15, WOOD_DARK)
    for x in (2, 6, 10):
        t.box(x, 4, x + 2, 4, WOOD_DARK)
    t.box(4, 9, 11, 10, 0x8F949C).box(12, 8, 13, 11, CHAR).save("ship_bench_top")
    t = Tile(CREAM_DARK, 3, 22).box(0, 0, 15, 1, WOOD_DARK).box(0, 2, 15, 2, SEAM)
    for x in (2, 5, 8, 11):
        t.box(x, 5, x, 10, CHAR).box(x - 1, 4, x + 1, 4, 0x8F949C)
    t.save("ship_bench")
    # The Gunner's desk: a sight over a dark screen with a ring on it, two grips below.
    t = Tile(CHAR, 2, 24).box(0, 0, 15, 0, ORANGE).box(0, 15, 15, 15, ORANGE_DARK).box(0, 0, 0, 15, ORANGE_DARK).box(15, 0, 15, 15, ORANGE_DARK)
    t.box(3, 2, 12, 9, INK).box(5, 4, 10, 7, 0x3A1414).box(7, 3, 8, 8, 0xC4483A).box(4, 5, 11, 6, 0xC4483A)
    t.box(3, 11, 5, 13, CHAR_DARK).box(10, 11, 12, 13, CHAR_DARK).save("ship_gun_desk")
    # The working rooms' consoles, each in the colours of its trade.
    RED, RED_DARK, GREEN = 0xC4483A, 0x8E2E25, 0x5FD38A
    t = Tile(0xEDEDE6, 2, 25).box(0, 0, 15, 1, RED).box(0, 2, 15, 2, RED_DARK).box(0, 12, 15, 15, CREAM_DARK).box(0, 12, 15, 12, SEAM)
    t.box(6, 4, 9, 10, RED).box(4, 6, 11, 8, RED).save("ship_medic_side")  # a red cross on white
    t = Tile(0xEDEDE6, 2, 26).box(0, 0, 15, 0, SEAM).box(6, 3, 9, 12, RED).box(3, 6, 12, 9, RED).save("ship_medic_top")
    t = Tile(CHAR_DARK, 2, 27).box(0, 0, 15, 1, ORANGE).box(0, 2, 15, 2, ORANGE_DARK).box(0, 13, 15, 15, INK)
    for x in range(0, 16, 4):
        t.box(x, 13, x + 1, 15, ORANGE)  # hazard stripes along the foot
    t.box(2, 5, 4, 9, INK).box(6, 5, 9, 9, INK).box(11, 5, 13, 9, INK).box(3, 7, 3, 7, ORANGE).box(7, 6, 8, 6, TEAL).box(12, 8, 12, 8, 0xC4483A).save("ship_engine_board_side")
    t = Tile(CHAR, 2, 28)
    for x in (2, 6, 10):
        t.box(x, 3, x + 3, 6, INK).box(x + 1, 4, x + 2, 4, ORANGE)
    t.box(1, 10, 14, 12, INK).box(2, 11, 9, 11, ORANGE).save("ship_engine_board_top")
    t = Tile(0x2E5A5A, 2, 29).box(0, 0, 15, 1, TEAL).box(0, 2, 15, 2, 0x3E8C84).box(0, 12, 15, 15, CHAR)
    for x, y in ((3, 5), (7, 4), (11, 6), (5, 8), (9, 9)):
        t.box(x, y, x + 1, y + 1, GREEN)  # cultures glowing behind glass
    t.save("ship_study_bench_side")
    t = Tile(0x244848, 2, 30).box(0, 0, 15, 0, TEAL)
    for x in (2, 6, 10):
        t.box(x, 4, x + 3, 11, 0x9FD8D0, 200).box(x + 1, 8, x + 2, 10, GREEN)
    t.save("ship_study_bench_top")
    t = Tile(WOOD, 3, 31).box(0, 0, 15, 1, WOOD_DARK).box(0, 14, 15, 15, WOOD_DARK).box(0, 2, 15, 2, 0xC9A35A)
    for x in (3, 12):
        t.box(x, 3, x, 13, WOOD_LIGHT)
    t.save("ship_chart_table_side")
    t = Tile(0x15233A, 2, 32).box(0, 0, 15, 0, 0xC9A35A).box(0, 15, 15, 15, 0xC9A35A).box(0, 0, 0, 15, 0xC9A35A).box(15, 0, 15, 15, 0xC9A35A)
    for x, y in ((3, 4), (10, 3), (6, 9), (12, 11), (4, 12), (8, 6)):
        t.box(x, y, x, y, GLOW)
    t.save("ship_chart_table_top")
    # The Locker: a player's own shelf aboard, two tall doors with vents and a handle each.
    t = Tile(0x8F949C, 3, 23).box(0, 0, 15, 0, CHAR_LIGHT).box(0, 15, 15, 15, CHAR_DARK).box(0, 0, 0, 15, CHAR_DARK).box(15, 0, 15, 15, CHAR_DARK).box(7, 1, 8, 14, CHAR)
    for y in (2, 4):
        t.box(2, y, 5, y, CHAR).box(10, y, 13, y, CHAR)
    t.box(5, 8, 5, 10, ORANGE).box(10, 8, 10, 10, ORANGE).save("ship_locker")
    # The Furniture Crate: planks in a metal frame, with a strap over it.
    t = Tile(0x9A7446, 4, 29).box(0, 0, 15, 1, CHAR).box(0, 14, 15, 15, CHAR).box(0, 0, 1, 15, CHAR).box(14, 0, 15, 15, CHAR)
    for y in (5, 9):
        t.box(2, y, 13, y, 0x6E5130)
    t.box(7, 2, 8, 13, ORANGE).box(6, 7, 9, 9, CHAR_LIGHT).save("ship_crate")


def write(kind, name, what):
    if STYLE and (kind != "models/block" or own(name) == name or name.startswith("ship_deck")):
        return
    with open(os.path.join(ASSETS, kind, own(name) + ".json"), "w") as f:
        json.dump(what, f, indent=2)
        f.write("\n")


def tex(n):
    return "primordia:block/" + own(n)


def element(a, b, t, turn=None, uv=None):
    e = {"from": a, "to": b, "faces": {s: {"texture": t.get(s, t["all"]) if isinstance(t, dict) else t} for s in ("north", "south", "east", "west", "up", "down")}}
    if uv:
        for f in e["faces"].values():
            f["uv"] = uv
    if turn:
        e["rotation"] = turn
    return e


def facing(name):
    styles = [("", "")] if name == "ship_locker" else [(",style=" + i, "" if i == "plain" else "_" + i) for i in ("plain", "iron", "dome", "parlour", "lantern", "works")]
    write("blockstates", name, {"variants": {"facing=" + d + of: ({"model": tex(name) + end, "y": y} if y else {"model": tex(name) + end})
                                             for of, end in styles for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})


# What each maker's seats have besides: a pedestal and arms, a tall ladder of a back, side consoles, a cage of tubes.
SEATS = {
    "_iron": [element([3, 0, 14.5], [13, 9, 16], "#frame"), element([1, 7, 9], [2.5, 8, 14], "#frame"), element([13.5, 7, 9], [15, 8, 14], "#frame"), element([4.5, 14, 13], [11.5, 18, 14.5], "#pad")],
    "_dome": [element([3.5, 11, 12.5], [12.5, 20, 14.5], "#pad"), element([5, 20, 12.75], [11, 22, 14.25], "#pad"), element([2.5, 6, 14.5], [4, 20, 15.5], "#frame"), element([12, 6, 14.5], [13.5, 20, 15.5], "#frame")],
    "_parlour": [element([4, 11, 13], [12, 19, 14.5], "#pad"), element([3, 5, 14.5], [4.25, 23, 15.75], "#frame"), element([11.75, 5, 14.5], [13, 23, 15.75], "#frame")]
                + [element([4.25, y, 14.75], [11.75, y + 0.8, 15.5], "#frame") for y in (12, 15, 18, 21)],
    "_lantern": [element([3.5, 11, 12.5], [12.5, 19, 14.5], "#pad"), element([2.5, 5, 14.5], [13.5, 18, 15.75], "#frame"), element([0, 7, 3], [2, 8.5, 9], "#frame"), element([14, 7, 3], [16, 8.5, 9], "#frame")],
    "_works": [element([3.5, 11, 12.5], [12.5, 18, 14.5], "#pad"), element([1.5, 2, 14.75], [3, 21, 15.75], "#frame"), element([13, 2, 14.75], [14.5, 21, 15.75], "#frame"), element([1.5, 20, 14.75], [14.5, 21.25, 15.75], "#frame"),
               element([1.5, 14, 9], [2.75, 15.25, 15], "#frame"), element([13.25, 14, 9], [14.5, 15.25, 15], "#frame")],
}


def models():
    for n in ("ship_wall", "ship_wall_low", "ship_wall_high"):
        write("models/block", n, {"parent": "minecraft:block/cube_bottom_top", "textures": {"side": tex(n), "top": tex("ship_ceiling"), "bottom": tex("ship_ceiling")}})
    for n in ("ship_deck", "ship_deck_cockpit", "ship_deck_cabin", "ship_deck_hold", "ship_deck_engine"):
        write("models/block", n, {"parent": "minecraft:block/cube_bottom_top", "textures": {"side": tex("ship_ceiling"), "top": tex(n), "bottom": tex("ship_ceiling")}})
    lamp = element([0, 0, 0], [16, 16, 16], {"all": "#side", "up": "#top", "down": "#lamp"})
    lamp["shade"] = False  # it is what shines
    write("models/block", "ship_lamp", {"parent": "minecraft:block/block", "ambientocclusion": False, "elements": [lamp],
                                        "textures": {"side": tex("ship_ceiling"), "top": tex("ship_deck"), "lamp": tex("ship_lamp"), "particle": tex("ship_lamp")}})
    write("models/block", "ship_window", {"parent": "minecraft:block/cube_all", "render_type": "minecraft:translucent", "textures": {"all": tex("ship_window")}})
    # The glass is to the north, whoever sits there looks that way. PanelRenderer draws on the screen, where it is here.
    body = {"all": "#side", "up": "#top", "down": "#top"}
    screen = {"angle": -22.5, "axis": "x", "origin": [8, 11, 6]}
    base = [element([0, 0, 0], [16, 8, 9], body), element([0, 8, 0], [16, 11, 13], body), element([0.5, 11, 5], [15.5, 20, 6], "#screen", screen, [0, 0, 16, 16])]
    textures_ = {"side": tex("ship_dash_side"), "top": tex("ship_dash_top"), "screen": tex("ship_dash_screen"), "dark": tex("ship_deck_cockpit"), "particle": tex("ship_dash_side")}
    yoke = [element([7.25, 11, 10], [8.75, 13.5, 11.5], "#dark"), element([4, 12.5, 10], [12, 13.5, 11.5], "#dark"), element([3.5, 12.5, 10], [5, 15, 11.5], "#dark"), element([11, 12.5, 10], [12.5, 15, 11.5], "#dark")]
    levers = [element([x, 11, 10], [x + 1, 13.5, 11], "#dark") for x in (11, 13)]
    grips = [element([x, 11, 10], [x + 1.5, 14, 11.5], "#dark") for x in (4.5, 10)]
    tray = [element([3, 11, 9.5], [13, 12, 12.5], "#dark"), element([7.5, 12, 10.5], [8.5, 13.5, 11.5], "#dark")]  # the medic's: a tray and a lamp stem
    throttles = [element([x, 11, 10], [x + 1, 14.5, 11], "#dark") for x in (3, 5, 7, 9, 11, 13)]  # the engine board's: a row of throttles
    glass = [element([3, 11, 10], [5, 13, 12], "#dark"), element([7, 11, 10], [9, 14, 12], "#dark"), element([11, 11, 10], [13, 12.5, 12], "#dark")]  # the study bench's: jars
    mug = [element([0.8, 11, 9.5], [2.8, 13.4, 11.5], "#mug"), element([2.8, 11.6, 10.2], [3.5, 12.8, 10.8], "#mug")]  # somebody's, beside the levers
    for n, more in (("ship_helm", yoke), ("ship_dash", levers + mug), ("ship_console", levers), ("ship_gun_desk", grips)):
        write("models/block", n, {"parent": "minecraft:block/block", "textures": dict(textures_, mug="primordia:block/ship_trim_plaid") if n == "ship_dash" else textures_, "elements": base + more})
        facing(n)
    # The working rooms' consoles: the cockpit's shape and screen, each in its own colours, with what its trade keeps on it.
    for n, more in (("ship_medic", tray), ("ship_engine_board", throttles), ("ship_study_bench", glass)):
        own = dict(textures_, side=tex(n + "_side"), top=tex(n + "_top"), particle=tex(n + "_side"))
        write("models/block", n, {"parent": "minecraft:block/block", "textures": own, "elements": base + more})
        facing(n)
    # The chart table: flat, waist high, its chart lying on the top where PanelRenderer draws the stars.
    legs = {"all": "#side"}
    write("models/block", "ship_chart_table", {"parent": "minecraft:block/block", "textures": {"side": tex("ship_chart_table_side"), "top": tex("ship_chart_table_top"), "dark": tex("ship_deck_cockpit"), "particle": tex("ship_chart_table_side")}, "elements": [
        element([1, 0, 1], [3, 12, 3], legs), element([13, 0, 1], [15, 12, 3], legs), element([1, 0, 13], [3, 12, 15], legs), element([13, 0, 13], [15, 12, 15], legs),
        element([0, 12, 0], [16, 14, 16], {"all": "#side", "up": "#top"}), element([0, 14, 0], [16, 15, 1], "#side"), element([0, 14, 15], [16, 15, 16], "#side")]})
    facing("ship_chart_table")
    # A cradle that any body can lie or stand in: low, open before and at the sides.
    pad, frame = "#pad", "#frame"
    write("models/block", "ship_seat", {"parent": "minecraft:block/block", "textures": {"pad": tex("ship_seat"), "frame": tex("ship_deck_cockpit"), "particle": tex("ship_seat")}, "elements": [
        element([4, 0, 4], [12, 2, 12], frame), element([1, 2, 1], [15, 5, 14], pad), element([3, 5, 12.5], [13, 11, 15], pad), element([5, 11, 12.75], [11, 14, 14.75], pad),
        element([0, 4, 3], [2, 7, 13], frame), element([14, 4, 3], [16, 7, 13], frame)] + SEATS.get(STYLE, [])})
    facing("ship_seat")
    # The rooms' pieces, each with its back to the wall at the north.
    write("models/block", "ship_nest", {"parent": "minecraft:block/block", "textures": {"face": tex("ship_nest"), "side": tex("ship_dash_side"), "particle": tex("ship_nest")}, "elements": [
        element([1, 0, 2], [15, 3, 14], "#side"), element([2, 3, 2], [14, 14, 4], {"all": "#side", "south": "#face"})]})
    write("models/block", "ship_bunk", {"parent": "minecraft:block/block", "textures": {"pad": tex("ship_bunk"), "frame": tex("ship_bunk_frame"), "particle": tex("ship_bunk"), "blanket": "primordia:block/ship_trim_plaid"}, "elements": [
        element([0, 0, 0], [16, 5, 16], "#frame"), element([1, 5, 1], [15, 8, 15], "#pad"), element([0, 5, 0], [16, 9, 1.5], "#frame"),
        element([0.7, 5.4, 6.5], [15.3, 8.6, 15.4], "#blanket")]})
    write("models/block", "ship_larder", {"parent": "minecraft:block/block", "textures": {"door": tex("ship_larder"), "side": tex("ship_deck_cabin"), "particle": tex("ship_larder")}, "elements": [
        element([1, 0, 1], [15, 16, 15], {"all": "#side", "south": "#door"})]})
    write("models/block", "ship_stove", {"parent": "minecraft:block/block", "textures": {"face": tex("ship_stove"), "top": tex("ship_stove_top"), "side": tex("ship_dash_side"), "particle": tex("ship_stove")}, "elements": [
        element([1, 0, 1], [15, 14, 15], {"all": "#side", "south": "#face", "up": "#top"})]})
    write("models/block", "ship_bench", {"parent": "minecraft:block/block", "textures": {"top": tex("ship_bench_top"), "face": tex("ship_bench"), "leg": tex("ship_bunk_frame"), "particle": tex("ship_bench_top")}, "elements": [
        element([0, 12, 1], [16, 14, 15], {"all": "#leg", "up": "#top"}), element([1, 0, 2], [3, 12, 14], "#leg"), element([13, 0, 2], [15, 12, 14], "#leg"),
        element([0, 14, 1], [16, 24, 2], {"all": "#leg", "south": "#face"})]})
    for n in ("ship_nest", "ship_bunk", "ship_larder", "ship_stove", "ship_bench"):
        facing(n)
    write("models/block", "ship_locker", {"parent": "minecraft:block/block", "textures": {"door": tex("ship_locker"), "side": tex("ship_dash_side"), "particle": tex("ship_locker")}, "elements": [
        element([2, 0, 3], [14, 16, 15], {"all": "#side", "south": "#door"})]})
    facing("ship_locker")
    write("models/item", "ship_locker", {"parent": tex("ship_locker")})


if __name__ == "__main__":
    textures()
    models()
    import make_ship_insides
    make_ship_insides.make(sys.modules[__name__])
    import make_ship_trim
    make_ship_trim.make(sys.modules[__name__])
    import make_ship_greenhouse
    make_ship_greenhouse.make(sys.modules[__name__])
