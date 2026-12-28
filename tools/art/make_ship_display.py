"""The Ship Display by the bay door: a wall in its room's own dress with a dark screen in a frame on the side of the room.

What the screen shows is drawn by PanelRenderer; its texture is only dark glass. Run: python3 tools/art/make_ship_display.py
"""
import json
import os

from PIL import Image

ASSETS = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia")
STYLES = ("plain", "iron", "dome", "parlour", "lantern", "works")


def texture():
    img = Image.new("RGBA", (16, 16), (0x11, 0x16, 0x1C, 255))
    for i in range(16):
        for at, c in (((i, 0), 0x6E737D), ((0, i), 0x5A5F69), ((i, 15), 0x33373F), ((15, i), 0x33373F)):
            img.putpixel(at, (c >> 16, c >> 8 & 255, c & 255, 255))
    img.save(os.path.join(ASSETS, "textures", "block", "ship_display.png"))


def write(kind, name, what):
    with open(os.path.join(ASSETS, kind, name + ".json"), "w") as f:
        json.dump(what, f, indent=2)
        f.write("\n")


def models():
    variants = {}
    for s in STYLES:
        name = "ship_display" + ("" if s == "plain" else "_" + s)
        wall = "primordia:block/ship_wall" + ("" if s == "plain" else "_" + s)
        sides = {d: {"texture": "#frame", "uv": [0, 0, 16, 1]} for d in ("east", "west", "up", "down")}
        write("models/block", name, {
            "parent": "minecraft:block/block",
            "textures": {"wall": wall, "frame": "primordia:block/ship_display", "particle": wall},
            "elements": [
                {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {d: {"texture": "#wall", "cullface": d} for d in ("north", "south", "east", "west", "up", "down")}},
                {"from": [0.5, 0.5, -1], "to": [15.5, 15.5, 0], "faces": {"north": {"texture": "#frame", "uv": [0, 0, 16, 16]}, **sides}},
            ]})
        for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            variants[f"facing={d},style={s}"] = {"model": "primordia:block/" + name, **({"y": y} if y else {})}
    write("blockstates", "ship_display", {"variants": variants})


if __name__ == "__main__":
    texture()
    models()
