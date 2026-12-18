"""Writes the Town Chest's art: its textures, block model and item model.

Playtest, Dec 2026 ("town chest needs a redesign, I meant the exterior"): it was a plain cube that read as a vanilla
chest. Now it is a small town strongbox in the Town Hall's materials: a stone plinth, an oak box between dark corner
posts with a brass band, a teal slate lid stepped like the Hall's roof, a brass lock on the front and a brass coin
slot on top. Rules as make_town_hall.py: 16x16 grids, light from the top-left, alpha only 0 or 255.

Usage: python3 tools/art/make_town_chest.py   (from the repository root)
"""
import json
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "primordia")

OAK, OAK_LIGHT, OAK_DARK, POST, POST_DARK = "#a8713a", "#c08a4a", "#7c4f27", "#4a2e1a", "#2e1c10"
TEAL, TEAL_LIGHT, TEAL_DARK, TEAL_LINE = "#2f8f7f", "#4db6a2", "#1f6e63", "#15483f"
BRASS, BRASS_LIGHT, BRASS_DARK, HOLE = "#d9a63a", "#f4d46a", "#8c6420", "#1a1208"


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


def canvas(fill):
    return Image.new("RGBA", (16, 16), hexc(fill))


def rect(img, x0, y0, x1, y1, colour):
    for y in range(y0, y1):
        for x in range(x0, x1):
            img.putpixel((x, y), hexc(colour))


def save(img, name):
    p = os.path.join(ASSETS, "textures", "block", name + ".png")
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def side():
    """The box's walls, in block-face coordinates: the body is rows 6 to 13, the lid's rim rows 3 to 5."""
    img = canvas(OAK)
    for y in (6, 10):                       # two planks, each lit along its top edge
        rect(img, 0, y, 16, y + 1, OAK_LIGHT)
        rect(img, 0, y + 3, 16, y + 4, OAK_DARK)
    for x in (5, 11):                       # plank ends and nail heads
        rect(img, x, 6, x + 1, 14, OAK_DARK)
    rect(img, 0, 9, 16, 11, BRASS)          # the brass band
    rect(img, 0, 9, 16, 10, BRASS_LIGHT)
    rect(img, 0, 11, 16, 12, BRASS_DARK)
    for x in (3, 8, 13):
        rect(img, x, 10, x + 1, 11, BRASS_DARK)   # rivets
    for x0 in (1, 13):                      # dark corner posts
        rect(img, x0, 6, x0 + 2, 14, POST)
        rect(img, x0 + 1, 6, x0 + 2, 14, POST_DARK)
    rect(img, 0, 0, 16, 6, TEAL)            # the lid's faces: slate courses
    rect(img, 0, 0, 16, 1, TEAL_LIGHT)
    rect(img, 0, 2, 16, 3, TEAL_LINE)
    rect(img, 0, 3, 16, 4, TEAL_LIGHT)
    rect(img, 0, 5, 16, 6, TEAL_LINE)
    for x in range(0, 16, 4):
        rect(img, x + 1, 1, x + 2, 2, TEAL_DARK)
        rect(img, x + 3, 4, x + 4, 5, TEAL_DARK)
    return img


def top():
    """The lid from above: slate courses round a raised panel, the coin slot's brass plate in the middle."""
    img = canvas(TEAL)
    for y in range(0, 16, 4):
        rect(img, 0, y, 16, y + 1, TEAL_LIGHT)
        rect(img, 0, y + 3, 16, y + 4, TEAL_LINE)
        for x in range(0, 16, 4):
            rect(img, x + (2 if y % 8 else 0), y + 1, x + (2 if y % 8 else 0) + 1, y + 3, TEAL_DARK)
    rect(img, 0, 0, 16, 1, TEAL_LIGHT)
    rect(img, 0, 0, 1, 16, TEAL_LIGHT)
    rect(img, 0, 15, 16, 16, TEAL_LINE)
    rect(img, 15, 0, 16, 16, TEAL_LINE)
    rect(img, 6, 6, 10, 10, BRASS)
    rect(img, 6, 6, 10, 7, BRASS_LIGHT)
    rect(img, 6, 6, 7, 10, BRASS_LIGHT)
    rect(img, 6, 9, 10, 10, BRASS_DARK)
    rect(img, 9, 6, 10, 10, BRASS_DARK)
    rect(img, 7, 8, 9, 9, HOLE)             # the slot
    return img


def brass():
    """The lock plate: a brass face with a keyhole."""
    img = canvas(BRASS)
    rect(img, 0, 0, 16, 2, BRASS_LIGHT)
    rect(img, 0, 0, 2, 16, BRASS_LIGHT)
    rect(img, 0, 14, 16, 16, BRASS_DARK)
    rect(img, 14, 0, 16, 16, BRASS_DARK)
    rect(img, 6, 4, 10, 8, HOLE)
    rect(img, 7, 8, 9, 13, HOLE)
    return img


def face(tex, uv):
    return {"texture": tex, "uv": uv}


def box(frm, to, faces):
    return {"from": frm, "to": to, "faces": faces}


def model():
    stone = "#stone"
    plinth = box([0, 0, 0], [16, 2, 16], {
        **{d: face(stone, [0, 14, 16, 16]) for d in ("north", "south", "east", "west")},
        "up": face(stone, [0, 0, 16, 16]), "down": face(stone, [0, 0, 16, 16])})
    body = box([1, 2, 1], [15, 10, 15], {d: face("#side", [1, 6, 15, 14]) for d in ("north", "south", "east", "west")})
    rim = box([0, 10, 0], [16, 13, 16], {
        **{d: face("#side", [0, 3, 16, 6]) for d in ("north", "south", "east", "west")},
        "up": face("#top", [0, 0, 16, 16]), "down": face("#side", [0, 0, 16, 16])})
    cap = box([2, 13, 2], [14, 15, 14], {
        **{d: face("#side", [2, 0, 14, 2]) for d in ("north", "south", "east", "west")},
        "up": face("#top", [2, 2, 14, 14])})
    slot = box([6, 15, 6], [10, 16, 10], {
        **{d: face("#top", [6, 9, 10, 10]) for d in ("north", "south", "east", "west")},
        "up": face("#top", [6, 6, 10, 10])})
    lock = box([6, 5, 0], [10, 10, 1], {
        "north": face("#brass", [0, 0, 16, 16]),
        **{d: face("#brass", [14, 0, 16, 16]) for d in ("east", "west")},
        "down": face("#brass", [0, 14, 16, 16])})
    return {
        "parent": "minecraft:block/block",
        "textures": {
            "particle": "primordia:block/town_chest_side",
            "side": "primordia:block/town_chest_side",
            "top": "primordia:block/town_chest_top",
            "brass": "primordia:block/town_chest_brass",
            "stone": "primordia:block/town_hall_stone",
        },
        "elements": [plinth, body, rim, cap, slot, lock],
    }


def main():
    save(side(), "town_chest_side")
    save(top(), "town_chest_top")
    save(brass(), "town_chest_brass")
    for old in ("town_chest_front",):  # town_chest_bottom stays: the Vehicle Workshop uses it
        p = os.path.join(ASSETS, "textures", "block", old + ".png")
        if os.path.exists(p):
            os.remove(p)
    with open(os.path.join(ASSETS, "models", "block", "town_chest.json"), "w") as f:
        json.dump(model(), f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
