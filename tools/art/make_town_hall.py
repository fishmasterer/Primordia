"""Writes the Town Hall's art: its block textures and two block models (unfounded, founded) and its item model.

Rules as make_tribe.py: 16x16 hand-built pixel grids, light from the top-left, hue-shifted ramps, a dark outline in
the material's own hue, alpha only 0 or 255. The hall is a small timber-framed building on a stone plinth: plaster
walls between dark beams, an arched oak door, a teal slate roof stepped to a ridge, and a bell cupola on top. The
founded hall adds two hanging banners and lit windows.

Usage: python3 tools/art/make_town_hall.py   (from the repository root)
"""
import json
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "primordia")


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


def grid(rows, palette):
    assert len(rows) == 16, len(rows)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), hexc(palette[ch]))
    return img


def save_png(img, *path):
    p = os.path.join(ASSETS, *path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def save_json(obj, *path):
    p = os.path.join(ASSETS, *path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


# Palettes ---------------------------------------------------------------------------------------------------------
STONE = {"k": "2E2C33", "d": "4F4C55", "s": "6E6A72", "m": "8A858C", "l": "A7A1A3", "h": "C2BBB6"}
BEAM = {"K": "24160C", "D": "3A2414", "S": "4E321C", "M": "644228"}
PLASTER = {"p": "D9C9A8", "P": "E8DCC0", "q": "BFAE8C"}
GLASS = {"g": "1C2A33", "G": "2E4652", "y": "F2C25A", "Y": "FFE59A", "o": "B5782A"}
OAK = {"a": "4A2E18", "b": "6E4A2A", "c": "8E6236", "i": "3A3A40", "I": "6A6A72"}
SLATE = {"t": "124E48", "T": "1B6F66", "u": "2A8A7E", "U": "4FB3A3", "v": "0B3430"}
GOLD = {"1": "6B4A12", "2": "A8781E", "3": "D9A632", "4": "F2D06A", "5": "FFF0B0"}
CLOTH = {"r": "5E1A1E", "R": "8E2A2E", "e": "B23A3A", "E": "D25A50", "w": "E9C46A"}


def pal(*maps):
    out = {}
    for m in maps:
        out.update(m)
    return out


# Textures -----------------------------------------------------------------------------------------------------------
def stone():
    # Two courses of bricks per 8 rows, staggered, mortar in the dark tone, a lit top edge on each brick.
    rows = []
    for y in range(16):
        course = y // 4
        off = 0 if course % 2 == 0 else 4
        row = ""
        for x in range(16):
            if y % 4 == 3:
                ch = "d"
            elif (x + off) % 8 == 7:
                ch = "d"
            elif y % 4 == 0:
                ch = "l" if (x + off) % 8 < 5 else "m"
            elif (x * 3 + y * 5 + course) % 13 == 0:
                ch = "s"
            elif (x + off) % 8 == 0:
                ch = "l"
            else:
                ch = "m"
            row += ch
        rows.append(row)
    rows[0] = rows[0][:6] + "hh" + rows[0][8:]
    return grid(rows, STONE)


def wall(kind, lit):
    """One wall: rows 8-15 are the 8 px the model shows (u 1-15). kind 'front' has the door, 'side' one window."""
    rows = ["P" * 16 for _ in range(8)]  # unused top half: plain plaster for the particle
    body = []
    for y in range(8):
        row = ""
        for x in range(16):
            if x in (1, 14) or y == 0:
                ch = "D"  # corner posts and the top beam
            elif y == 7:
                ch = "K"  # sill beam
            elif y == 1:
                ch = "q"  # shadow under the top beam
            else:
                ch = "P" if x in (2, 3) else ("p" if (x * 3 + y) % 7 else "q")
            row += ch
        body.append(list(row))

    def brace(x0, x1, rising):
        # A diagonal timber across a plaster panel, one pixel per row.
        for y in range(1, 7):
            x = x0 + (y - 1) * (x1 - x0) // 5 if rising else x1 - (y - 1) * (x1 - x0) // 5
            body[7 - y if rising else y][x] = "S"

    if kind == "front":
        # Arched oak door, 4 wide, rows 2-6, under a beam lintel, with iron hinges and a ring.
        for x in range(5, 11):
            body[1][x] = "D"
        for y in range(2, 7):
            for x in range(6, 10):
                if y == 2 and x in (6, 9):
                    body[y][x] = "D"
                    continue
                body[y][x] = "a" if x in (6, 9) else ("c" if x == 7 else "b")
        for y in range(1, 7):
            body[y][5] = body[y][10] = "D"  # door posts
        body[3][6] = body[3][9] = "i"
        body[5][6] = body[5][9] = "i"
        body[4][8] = "I"
        body[7][6] = body[7][7] = body[7][8] = body[7][9] = "S"  # threshold
    else:
        # One window, 4 wide, with a lintel, a sill and a mullion cross; braces in the side panels.
        for x in range(5, 11):
            body[1][x] = "D"
            body[5][x] = "S"
        for y in range(2, 5):
            body[y][5] = body[y][10] = "D"
            for x in range(6, 10):
                if y == 3 or x in (7, 8) and False:
                    body[y][x] = "M"
                elif x == 7 or x == 8:
                    body[y][x] = ("Y" if y == 2 else "y") if lit else ("G" if y == 2 else "g")
                else:
                    body[y][x] = ("y" if y == 2 else "o") if lit else ("G" if y == 2 else "g")
        for x in (7,):
            for y in range(2, 5):
                pass
        brace(2, 4, True)
        brace(11, 13, False)
    rows += ["".join(r) for r in body]
    return grid(rows, pal(BEAM, PLASTER, GLASS, OAK))


def roof():
    # Overlapping slate rows, staggered, each with a lit lower lip and a dark seam.
    rows = []
    for y in range(16):
        row = ""
        band = y // 4
        off = 2 if band % 2 else 0
        for x in range(16):
            if y % 4 == 3:
                ch = "t"
            elif (x + off) % 4 == 3:
                ch = "T"
            elif y % 4 == 2:
                ch = "U" if (x + off) % 4 == 0 else "u"
            else:
                ch = "u" if (x * 7 + y) % 9 else "U"
            row += ch
        rows.append(row)
    return grid(rows, SLATE)


def roof_edge():
    # The gable ends and the ridge cap: a dark slate edge with a teal lip.
    rows = []
    for y in range(16):
        rows.append("".join("v" if y % 2 else ("t" if x % 3 else "T") for x in range(16)))
    return grid(rows, SLATE)


def beam():
    rows = []
    for y in range(16):
        rows.append("".join("K" if x in (0, 15) else ("M" if x in (1,) else ("D" if (x + y // 3) % 5 else "S")) for x in range(16)))
    return grid(rows, BEAM)


def bell():
    # A cast bell seen from the side: dark mouth at the bottom, lit shoulder on the left.
    rows = [
        "......1111......",
        ".....133321.....",
        "....13443321....",
        "....14443321....",
        "...1344433221...",
        "...1344433221...",
        "...1344433221...",
        "..134444332221..",
        "..134444332221..",
        ".13444443332221.",
        ".13555543332221.",
        "1222222222222221",
        "1111111111111111",
        "......1221......",
        ".......11.......",
        "................",
    ]
    return grid(rows, GOLD)


def banner():
    # Crimson cloth with a gold chevron and a gold border, swallowtail at the bottom; hung from a dark rod.
    rows = []
    for y in range(16):
        row = ""
        for x in range(16):
            if y == 0:
                ch = "r" if 3 <= x <= 12 else "."
            elif x < 4 or x > 11:
                ch = "."
            elif y >= 13 and 6 <= x <= 9 and (y - 13) >= min(x - 6, 9 - x) - 0:
                ch = "."  # swallowtail notch
            elif x in (4, 11):
                ch = "w" if y % 3 else "R"
            elif abs(x - 7.5) + 1 == (y - 3) or abs(x - 7.5) + 2 == (y - 3):
                ch = "w"  # chevron
            elif x == 5:
                ch = "E"
            elif x == 10:
                ch = "r"
            else:
                ch = "e" if (x + y) % 4 else "R"
            row += ch
        rows.append(row)
    return grid(rows, CLOTH)


# Model ----------------------------------------------------------------------------------------------------------------
def face(tex, uv=None, cull=None):
    f = {"texture": tex}
    if uv:
        f["uv"] = uv
    if cull:
        f["cullface"] = cull
    return f


def box(fr, to, faces, name=None, shade=True):
    e = {"from": fr, "to": to, "faces": faces}
    if name:
        e["__comment"] = name
    if not shade:
        e["shade"] = False
    return e


def all_sides(tex, uv, up=None, down=None):
    f = {s: face(tex, uv) for s in ("north", "south", "east", "west")}
    if up:
        f["up"] = up
    if down:
        f["down"] = down
    return f


def model(founded):
    w = "#wall_lit" if founded else "#wall"
    front = "#front_lit" if founded else "#front"
    tex = {
        "particle": "primordia:block/town_hall_stone",
        "stone": "primordia:block/town_hall_stone",
        "front": "primordia:block/town_hall_front",
        "front_lit": "primordia:block/town_hall_front_lit",
        "wall": "primordia:block/town_hall_wall",
        "wall_lit": "primordia:block/town_hall_wall_lit",
        "roof": "primordia:block/town_hall_roof",
        "roof_edge": "primordia:block/town_hall_roof_edge",
        "beam": "primordia:block/town_hall_beam",
        "bell": "primordia:block/town_hall_bell",
        "banner": "primordia:block/town_hall_banner",
    }
    els = [
        box([0, 0, 0], [16, 3, 16], {**all_sides("#stone", [0, 13, 16, 16]), "up": face("#stone", [0, 0, 16, 16]),
                                     "down": face("#stone", [0, 0, 16, 16], cull="down")}, "Stone plinth"),
        box([1, 3, 1], [15, 11, 15], {"north": face(front, [1, 8, 15, 16]), "south": face(w, [1, 8, 15, 16]),
                                      "east": face(w, [1, 8, 15, 16]), "west": face(w, [1, 8, 15, 16])},
            "Timber-framed walls"),
    ]
    # The roof: four slate steps up to a ridge running east-west, overhanging the walls by a pixel at the eaves.
    for i in range(4):
        z0, z1 = 0 + 2 * i, 16 - 2 * i
        y0, y1 = 11 + 1.5 * i, 12.5 + 1.5 * i
        els.append(box([0, y0, z0], [16, y1, z1], {
            "north": face("#roof", [0, 13, 16, 15]), "south": face("#roof", [0, 13, 16, 15]),
            "east": face("#roof_edge", [z0, 0, z1, 2]), "west": face("#roof_edge", [z0, 0, z1, 2]),
            "up": face("#roof", [0, z0, 16, z0 + 2]), "down": face("#roof_edge", [0, 0, 16, 2])}, "Roof step %d" % (i + 1)))
    els.append(box([-0.5, 17, 7], [16.5, 18, 9], all_sides("#roof_edge", [0, 0, 16, 1], up=face("#roof_edge", [0, 0, 16, 2])),
                   "Ridge cap"))
    # The bell cupola: four posts, the bell, a slate cap and a gold finial.
    for x, z in ((5.5, 5.5), (9.5, 5.5), (5.5, 9.5), (9.5, 9.5)):
        els.append(box([x, 18, z], [x + 1, 22, z + 1], all_sides("#beam", [7, 0, 8, 4]), "Cupola post"))
    els.append(box([6.5, 18.5, 6.5], [9.5, 21.5, 9.5], all_sides("#bell", [1, 1, 15, 15], up=face("#bell", [5, 0, 11, 2])), "Bell"))
    els.append(box([5, 22, 5], [11, 23, 11], all_sides("#roof_edge", [0, 0, 6, 1], up=face("#roof", [0, 0, 6, 6]),
                                                       down=face("#roof_edge", [0, 0, 6, 6])), "Cupola cap"))
    els.append(box([6.5, 23, 6.5], [9.5, 24, 9.5], all_sides("#roof", [0, 0, 3, 1], up=face("#roof", [0, 0, 3, 3])), "Cupola cap top"))
    els.append(box([7.5, 24, 7.5], [8.5, 26, 8.5], all_sides("#bell", [5, 6, 6, 8], up=face("#bell", [5, 5, 6, 6])), "Finial"))
    if founded:
        # Two banners hung from rods on the front wall, either side of the door.
        for x0 in (2, 11):
            els.append(box([x0, 4.5, 0.4], [x0 + 3, 10.5, 0.5], {"north": face("#banner", [4, 0, 12, 16]),
                                                                  "south": face("#banner", [4, 0, 12, 16])}, "Banner", shade=False))
            els.append(box([x0 - 0.3, 10.3, 0.2], [x0 + 3.3, 10.8, 0.7], all_sides("#beam", [0, 0, 4, 1]), "Banner rod"))
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": els,
            "display": {
                "gui": {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.5, 0.5, 0.5]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, -1, 0], "scale": [0.45, 0.45, 0.45]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.36, 0.36, 0.36]},
                "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.36, 0.36, 0.36]}}}


def main():
    textures = {
        "town_hall_stone": stone(), "town_hall_front": wall("front", False), "town_hall_front_lit": wall("front", True),
        "town_hall_wall": wall("side", False), "town_hall_wall_lit": wall("side", True), "town_hall_roof": roof(),
        "town_hall_roof_edge": roof_edge(), "town_hall_beam": beam(), "town_hall_bell": bell(),
        "town_hall_banner": banner(),
    }
    for name, img in textures.items():
        save_png(img, "textures", "block", name + ".png")
    save_json(model(False), "models", "block", "town_hall.json")
    save_json(model(True), "models", "block", "town_hall_founded.json")
    save_json({"parent": "primordia:block/town_hall_founded"}, "models", "item", "town_hall.json")


if __name__ == "__main__":
    main()
