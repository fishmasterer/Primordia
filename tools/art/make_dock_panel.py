"""The Dock Panel: a post beside the landing deck with a desk of keys and, over it, a lit screen with a ship on its pad.

Run: python3 tools/art/make_dock_panel.py
"""
import json
import os
import random

from PIL import Image

ASSETS = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia")
CREAM, CREAM_LIGHT, CREAM_DARK, SEAM = 0xD9D4C6, 0xEAE6DA, 0xB4AE9E, 0x8E8878
CHAR, CHAR_LIGHT, INK = 0x3A3F49, 0x555B67, 0x1C1F26
ORANGE, ORANGE_DARK, TEAL, TEAL_DARK, GLASS = 0xD8942E, 0xA56B1E, 0x6AE8D8, 0x2C7A74, 0x0E1A20


class Tile:
    def __init__(self, base, grain, seed):
        r = random.Random(seed)
        self.img = Image.new("RGBA", (16, 16))
        for y in range(16):
            for x in range(16):
                d = r.randint(-grain, grain)
                self.img.putpixel((x, y), tuple(max(0, min(255, (base >> s & 255) + d)) for s in (16, 8, 0)) + (255,))

    def box(self, x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.img.putpixel((x, y), (c >> 16, c >> 8 & 255, c & 255, 255))
        return self

    def save(self, name):
        self.img.save(os.path.join(ASSETS, "textures", "block", name + ".png"))


def textures():
    # The screen: a ship from its side over its pad, in light.
    t = Tile(GLASS, 0, 1)
    t.box(4, 6, 11, 8, TEAL).box(12, 7, 13, 8, TEAL).box(8, 5, 10, 5, 0xE8F4F0).box(2, 3, 4, 6, ORANGE).box(3, 7, 3, 7, ORANGE)
    t.box(5, 9, 5, 10, TEAL_DARK).box(10, 9, 10, 10, TEAL_DARK).box(1, 11, 14, 11, TEAL)
    for x in (1, 5, 9, 13):
        t.box(x, 13, x + 1, 13, ORANGE if x == 1 else TEAL_DARK)
    t.box(11, 2, 14, 2, TEAL_DARK).box(13, 4, 14, 4, TEAL_DARK).save("dock_panel_screen")
    # The desk: rows of keys and one large one.
    t = Tile(CHAR, 2, 2).box(0, 0, 15, 0, CHAR_LIGHT).box(0, 15, 15, 15, INK)
    for y in (3, 6):
        for x in (2, 5, 8):
            t.box(x, y, x + 1, y + 1, CREAM_LIGHT if (x + y) % 2 else TEAL)
    t.box(11, 3, 13, 7, ORANGE).box(11, 8, 13, 8, ORANGE_DARK).box(2, 10, 13, 12, INK).box(3, 11, 7, 11, TEAL).save("dock_panel_desk")
    # Its cream shell, with an orange band.
    Tile(CREAM, 3, 3).box(0, 0, 15, 0, CREAM_LIGHT).box(0, 15, 15, 15, SEAM).box(0, 0, 0, 15, CREAM_DARK).box(15, 0, 15, 15, CREAM_DARK) \
        .box(0, 5, 15, 6, ORANGE).box(0, 7, 15, 7, ORANGE_DARK).save("dock_panel_shell")
    Tile(CHAR, 3, 4).box(0, 0, 15, 0, CHAR_LIGHT).box(0, 15, 15, 15, INK).box(2, 7, 13, 7, INK).box(2, 9, 13, 9, INK).save("dock_panel_frame")


def element(a, b, all_, turn=None, lit=False, **faces):
    out = {"from": a, "to": b, "faces": {d: {"texture": "#" + faces.get(d, all_), **({"uv": [0, 0, 16, 16]} if d in faces else {})} for d in ("north", "south", "east", "west", "up", "down")}}
    if turn:
        out["rotation"] = {"angle": turn, "axis": "x", "origin": [8, a[1], b[2]]}
    if lit:
        out["faces"]["north"]["neoforge_data"] = {"block_light": 15, "sky_light": 15, "ambient_occlusion": False}
    return out


def model():
    with open(os.path.join(ASSETS, "models", "block", "dock_panel.json"), "w") as f:
        json.dump({
            "parent": "minecraft:block/block",
            "textures": {**{k: "primordia:block/dock_panel_" + k for k in ("screen", "desk", "shell", "frame")}, "particle": "primordia:block/dock_panel_shell"},
            "elements": [
                element([2, 0, 4], [14, 1.5, 14], "frame"),
                element([4.5, 1.5, 7], [11.5, 7, 13], "shell"),
                element([6, 1.5, 13], [10, 6, 14], "frame"),
                element([1.5, 5.5, 1.5], [14.5, 7.5, 10], "shell", -22.5, up="desk"),
                element([1, 7, 9.5], [15, 16, 12.5], "shell"),
                element([1.5, 7.5, 9], [14.5, 15.5, 9.5], "frame", lit=True, north="screen"),
                element([3, 9, 12.5], [13, 14, 13.5], "frame"),
            ]}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    textures()
    model()
