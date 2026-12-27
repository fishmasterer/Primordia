#!/usr/bin/env python3
"""The Nest's five looks, one for each level (block models nest_1 to nest_5) and the textures only they use. A Reef
Nest (nest_reef_1 to 5: coral and shell) and a Den (nest_den_1 to 5: stone, bone and fungus) have five each too, and
the Kelp Bed and Moss Bed get their textures here.

    cd tools/art && python3 -B make_nest_looks.py            # writes the models, the textures and the blockstate
    cd tools/art && python3 -B make_nest_looks.py looks.png  # and draws all fifteen, a row for each place

Each level adds to the one before: a bare twig ring; down and a food pile; a bone and hide windbreak; a lookout perch;
a moss-lined hollow with its brood. The bowl itself is models/block/nest.json, which the item shows too.
"""
import json
import sys
from pathlib import Path

from make_blocks_items import grid, save

RES = Path(__file__).resolve().parents[2] / "src/main/resources/assets/primordia"
SIDES = ("north", "south", "east", "west", "up", "down")


def box(frm, to, tex, rot=None, faces=SIDES):
    e = {"from": list(frm), "to": list(to)}
    if rot:
        angle, axis, origin = rot
        e["rotation"] = {"angle": angle, "axis": axis, "origin": list(origin)}
    x, y, z = (b - a for a, b in zip(frm, to))
    size = {"up": (x, z), "down": (x, z), "north": (x, y), "south": (x, y), "east": (z, y), "west": (z, y)}
    e["faces"] = {f: {"texture": "#" + tex, "uv": [0, 0, min(16, max(1, size[f][0])), min(16, max(1, size[f][1]))]} for f in faces}
    return e


def hide():
    # A scraped hide laced to a frame: warm tan, darker towards the edge, with a row of stitches top and bottom.
    rows = []
    for y in range(16):
        row = ""
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            row += "l" if y in (1, 14) and x % 3 == 1 else "d" if edge == 0 else "p" if (x * 5 + y * 7) % 23 == 0 else "m" if (x * 3 + y * 11) % 17 < 3 else "h"
        rows.append(row)
    return grid(rows, {"h": "B98A5C", "m": "A87A4E", "d": "7C5636", "p": "CDA277", "l": "EBDDBE"})


def moss():
    rows = ["".join("l" if (x * 7 + y * 3) % 13 == 0 else "d" if (x * 5 + y * 11) % 9 == 0 else "f" if (x * 11 + y * 5) % 61 == 7 else "m"
                    for x in range(16)) for y in range(16)]
    return grid(rows, {"m": "5F7F42", "l": "86A857", "d": "4A6635", "f": "F0D27A"})


def food():
    rows = ["".join("w" if (x + 2 * y) % 7 == 0 else "g" if (3 * x + y) % 5 == 0 else "d" if (x + y) % 6 == 5 else "r" for x in range(16)) for y in range(16)]
    return grid(rows, {"r": "C23B3B", "d": "8E2530", "g": "6E9A3F", "w": "E9B949"})


def speckled(palette, seed):
    """Patches of two or three shades two pixels wide, lit from the top left: rock, coral and shell."""
    import random
    r = random.Random(seed)
    keys = list(palette)
    cells = [[r.choice(keys[0] * 5 + keys[1] * 2 + keys[2] * 2) for _ in range(8)] for _ in range(8)]
    rows = [[cells[y // 2][x // 2] for x in range(16)] for y in range(16)]
    for _ in range(9):
        x, y = r.randrange(15), r.randrange(15)
        rows[y][x], rows[y + 1][x + 1] = keys[2], keys[1]
    return grid(["".join(row) for row in rows], palette)


def ridged(palette):
    """Ribs running up the texture, as on a scallop."""
    m, d, l = list(palette)
    return grid(["".join(d if x % 4 == 3 or y == 15 else l if x % 4 == 0 else m for x in range(16)) for y in range(16)], palette)


def kelp():
    return grid(["".join("d" if (x + (y // 3) % 2) % 4 == 3 else "l" if (x * 3 + y * 5) % 13 == 0 else "m" for x in range(16)) for y in range(16)],
                {"m": "4B7A3A", "d": "2F5530", "l": "7FA648"})


def glowcap():
    return grid(["".join("l" if (x * 5 + y * 3) % 11 == 0 else "d" if y % 8 == 7 else "m" for x in range(16)) for y in range(16)],
                {"m": "4FC3B0", "d": "2C8A84", "l": "C8F7DC"})


def kelp_bed():
    # Long blades laid side by side, their edges dark and a few tips light.
    return grid(["".join("d" if (y + (x // 5) % 2) % 4 == 3 else "l" if (x * 3 + y * 7) % 19 == 0 else "h" if (y + (x // 5) % 2) % 4 == 0 else "m"
                         for x in range(16)) for y in range(16)], {"m": "4B7A3A", "h": "5E8F42", "d": "2F5530", "l": "9DBD5C"})


def moss_bed():
    return grid(["".join("r" if (x in (0, 15) or y in (0, 15)) and (x + y) % 3 == 0 else "l" if (x * 7 + y * 3) % 13 == 0 else "d" if (x * 5 + y * 11) % 9 == 0 else "m"
                         for x in range(16)) for y in range(16)], {"m": "5F7F42", "l": "86A857", "d": "4A6635", "r": "8A6A48"})


TEXTURES = {
    "nest_hide": hide, "nest_moss": moss, "nest_food": food,
    "nest_reef_side": lambda: speckled({"m": "C9A58C", "d": "A67F70", "l": "E6CDB0"}, 3),
    "nest_shell": lambda: ridged({"m": "F0DCC8", "d": "C79C94", "l": "FFF4E4"}),
    "nest_coral": lambda: speckled({"m": "D9577F", "d": "A83A66", "l": "F08CA6"}, 5),
    "nest_tube": lambda: speckled({"m": "E08A3C", "d": "B5622C", "l": "F5B665"}, 7),
    "nest_kelp": kelp,
    "nest_pickle": lambda: speckled({"m": "8FA045", "d": "667A34", "l": "E8F29A"}, 9),
    "nest_reef_food": lambda: speckled({"m": "7FA8B8", "d": "4F7C93", "l": "D6E8E6"}, 11),
    "nest_den_side": lambda: speckled({"m": "7A7772", "d": "5B5856", "l": "97938A"}, 13),
    "nest_den_dark": lambda: speckled({"m": "55545A", "d": "3E3D45", "l": "6D6B70"}, 15),
    "nest_den_rim": lambda: speckled({"m": "8C877E", "d": "69655F", "l": "ABA598"}, 17),
    "nest_den_food": lambda: speckled({"m": "B5562F", "d": "7E3A25", "l": "EFA24A"}, 19),
    "nest_glowcap": glowcap, "kelp_bed": kelp_bed, "moss_bed": moss_bed,
}

BOWL = json.loads((RES / "models/block/nest.json").read_text())
PARTS = {e["__comment"]: e for e in BOWL["elements"]}
EGGS = [e for c, e in PARTS.items() if "egg" in c]
LINING = PARTS["Down lining"]
RING = [e for e in BOWL["elements"] if e not in EGGS and e is not LINING]

FLOOR = [box((3, 2, 3), (13, 2.5, 13), "rim", faces=("up",))]
FLOOR[0]["faces"]["up"]["uv"] = [1, 4, 11, 14]
FOOD = [box((3.5, 3, 9.5), (6.5, 4.5, 12.5), "food"), box((4.2, 4.5, 10), (6, 5.7, 11.8), "food", (22.5, "y", (5, 5, 11))),
        box((6.6, 3, 11), (8.2, 4.2, 12.6), "food", (-22.5, "y", (7.4, 3, 11.8)))]
# Behind the north wall, leaning a little over the bowl: three bone posts with a hide laced between them.
LEAN = (22.5, "x", (8, 4, 1))
WINDBREAK = [box((0.5, 3, 0.2), (2, 15, 1.7), "bone", LEAN), box((7.3, 3, 0.2), (8.7, 16.5, 1.7), "bone", LEAN),
             box((14, 3, 0.2), (15.5, 14.5, 1.7), "bone", LEAN), box((1.5, 5, 0.7), (14.5, 13.5, 1.2), "hide", LEAN),
             box((1, 13.2, 0.4), (15, 14.2, 1.5), "side", LEAN)]
WINDBREAK[3]["faces"] = {f: {"texture": "#hide", "uv": [0, 0, 16, 16] if f in ("north", "south") else [0, 0, 1, 9]} for f in SIDES}
# A pole at the back corner with a small deck, a step half way up and a feather tied to the top.
PERCH = [box((13.2, 0, 13.2), (15.2, 24, 15.2), "side"), box((10, 21, 10), (16, 22, 16), "side"), box((10, 22, 10), (16, 23, 11), "bone"),
         box((10, 22, 11), (11, 23, 16), "bone"), box((11, 9, 13.8), (13.2, 10, 14.8), "side"), box((13.8, 15, 11), (14.8, 16, 13.2), "side"),
         box((13.9, 24, 13.9), (14.5, 28, 14.5), "bone"), box((14.1, 25, 11.9), (14.3, 27.5, 13.9), "hide")]
MOSS = [box((3, 2, 3), (13, 3.2, 13), "moss", faces=("up",)), box((1.5, 5.6, 0.4), (9, 6.6, 3.4), "moss"), box((12.6, 5.6, 5), (15.8, 6.6, 12), "moss"),
        box((0.2, 3, 6), (0.9, 6.4, 11), "moss", None), box((4, 5.6, 12.6), (8, 6.6, 15.8), "moss"), box((2.6, 3, 4), (4, 4.6, 7), "moss")]
MORE_EGGS = [box((4.5, 3.2, 5.5), (7, 6, 8), "egg", (22.5, "y", (6, 3, 7))), box((9.5, 3.2, 9), (12.2, 6.4, 11.7), "egg", (-22.5, "y", (11, 3, 10)))]
for e in MORE_EGGS:
    e["faces"] = {f: {"texture": "#egg", "uv": [4, 0, 8, 4] if f in ("up", "down") else [0, 0, 4, 4]} for f in SIDES}

LOOKS = {
    1: RING + FLOOR,
    2: RING + [LINING] + EGGS + FOOD,
    3: RING + [LINING] + EGGS + FOOD + WINDBREAK,
    4: RING + [LINING] + EGGS + FOOD + WINDBREAK + PERCH,
    5: RING + MOSS + EGGS + MORE_EGGS + FOOD + WINDBREAK + PERCH,
}

# Under the sea: the same steps in coral and shell. A bare ring; kelp and a clutch; a fan of coral behind; a branching
# coral to look out from; a big open shell and lit sea pickles.
FAN = [box((0.5, 4, 0.6), (15.5, 8, 1.4), "coral", LEAN), box((2, 8, 0.6), (14, 12, 1.4), "coral", LEAN), box((4.5, 12, 0.6), (11.5, 15, 1.4), "coral", LEAN),
       box((7.4, 3, 0.2), (8.6, 15.8, 1.8), "rim", LEAN), box((3.4, 4, 0.3), (4.4, 12.5, 1.7), "rim", LEAN), box((11.6, 4, 0.3), (12.6, 12.5, 1.7), "rim", LEAN)]
BRANCH = [box((12.8, 0, 12.8), (15.6, 14, 15.6), "tube"), box((13.4, 14, 13.4), (15.2, 25, 15.2), "tube"), box((9, 15, 13.6), (13.4, 17, 15), "tube"),
          box((9, 17, 13.6), (10.6, 23, 15), "tube"), box((13.6, 11, 8.6), (15, 12.8, 12.8), "tube"), box((13.6, 12.8, 8.6), (15, 19, 10), "tube"),
          box((13, 25, 13), (15.6, 26, 15.6), "coral"), box((8.7, 23, 13.3), (10.9, 24, 15.3), "coral"), box((13.3, 19, 8.3), (15.3, 20, 10.3), "coral")]
SHELL = [box((-0.6, 5.6, 2.4), (3.4, 6.8, 13.6), "rim"), box((-1.4, 6.8, 4), (1.2, 9.6, 12), "rim", (22.5, "z", (0, 6.8, 8))),
         box((4.2, 5.8, 13.4), (6, 9, 15.2), "pickle"), box((6.6, 5.8, 13.8), (8, 7.8, 15.2), "pickle"), box((12.8, 5.8, 3), (14.4, 8.4, 4.6), "pickle")]
# Under the ground: a ring of stones; a mossy floor; a slab wall on bone; a stalagmite with a ledge; glowcaps.
STONES = [box((0.4, 5.8, 4), (3.4, 7.6, 7.6), "side", (22.5, "y", (2, 6, 6))), box((5, 5.8, 13.2), (9, 7.2, 15.8), "side", (-22.5, "y", (7, 6, 14.5))),
          box((12.8, 5.8, 8.6), (15.6, 8, 12), "side", (22.5, "y", (14, 6, 10)))]
SLABS = [box((0.6, 3, 0), (5.6, 13, 1.6), "side", LEAN), box((5.6, 3, 0), (10.6, 15.6, 1.8), "bottom", LEAN), box((10.6, 3, 0), (15.4, 12, 1.6), "side", LEAN),
         box((5, 3, 1.6), (6.2, 14, 2.6), "bone", LEAN), box((10, 3, 1.6), (11.2, 13, 2.6), "bone", LEAN)]
SPIRE = [box((11.6, 0, 11.6), (16, 10, 16), "side"), box((12.4, 10, 12.4), (15.6, 18, 15.6), "bottom"), box((13.2, 18, 13.2), (14.8, 24, 14.8), "side"),
         box((9.4, 14, 12.8), (12.4, 15.2, 15.6), "bone"), box((12.8, 7, 9.2), (15.2, 8.2, 11.6), "bone")]
CAPS = [box((1.2, 7.4, 4.8), (2.4, 11, 6), "bone"), box((-0.2, 11, 3.4), (3.8, 13, 7.4), "glow"), box((6.4, 7, 14), (7.4, 9.4, 15), "bone"),
        box((5.2, 9.4, 12.8), (8.6, 11, 16.2), "glow"), box((14.2, 15.2, 13.8), (15, 15.3, 14.6), "glow"), box((9.8, 15.2, 13.4), (11.2, 16.6, 14.8), "glow")]

REEF_LOOKS = {
    1: RING + FLOOR,
    2: RING + [LINING] + EGGS + FOOD,
    3: RING + [LINING] + EGGS + FOOD + FAN,
    4: RING + [LINING] + EGGS + FOOD + FAN + BRANCH,
    5: RING + [LINING] + EGGS + MORE_EGGS + FOOD + FAN + BRANCH + SHELL,
}
DEN_LOOKS = {
    1: RING + FLOOR + STONES,
    2: RING + STONES + [LINING] + EGGS + FOOD,
    3: RING + STONES + [LINING] + EGGS + FOOD + SLABS,
    4: RING + STONES + [LINING] + EGGS + FOOD + SLABS + SPIRE,
    5: RING + STONES + MOSS + EGGS + MORE_EGGS + FOOD + SLABS + SPIRE + CAPS,
}
P = "primordia:block/nest_"
REEF_SKIN = {"particle": P + "reef_side", "side": P + "reef_side", "bottom": P + "reef_side", "rim": P + "shell", "lining": P + "kelp", "food": P + "reef_food",
             "coral": P + "coral", "tube": P + "tube", "pickle": P + "pickle"}
DEN_SKIN = {"particle": P + "den_side", "side": P + "den_side", "bottom": P + "den_dark", "rim": P + "den_rim", "lining": P + "moss", "food": P + "den_food", "glow": P + "glowcap"}
# Each place: the look's name in the blockstate, how its models are called, its five, and the textures it swaps in.
PLACES = [("land", "nest_%d", LOOKS, {}), ("reef", "nest_reef_%d", REEF_LOOKS, REEF_SKIN), ("den", "nest_den_%d", DEN_LOOKS, DEN_SKIN)]


def model(elements, skin={}):
    tex = dict(BOWL["textures"], bone="primordia:block/herd_nest_bone", hide="primordia:block/nest_hide", moss="primordia:block/nest_moss", food="primordia:block/nest_food")
    tex.update(skin)
    used = {f["texture"][1:] for e in elements for f in e["faces"].values()} | {"particle"}
    return {"parent": BOWL["parent"], "ambientocclusion": True, "textures": {k: v for k, v in tex.items() if k in used}, "elements": elements}


def draw(path):
    """Every place's five from the south-west and above, painter's order: for looking at, not for the game."""
    import math
    from PIL import Image
    tex = {p.stem: Image.open(p).convert("RGBA") for p in (RES / "textures/block").glob("*nest*.png")}
    out, s = Image.new("RGB", (5 * 260, 360 * len(PLACES)), (110, 150, 90)), 8.0
    for row, level, elements, skin in [(r, n, e, k) for r, (_, _, looks, k) in enumerate(PLACES) for n, e in looks.items()]:
        names, quads = model(elements, skin)["textures"], []
        for e in elements:
            f, t = e["from"], e["to"]
            corners = {"up": [(0, 1, 0), (1, 1, 0), (0, 1, 1)], "south": [(0, 1, 1), (1, 1, 1), (0, 0, 1)], "west": [(0, 1, 0), (0, 1, 1), (0, 0, 0)],
                       "north": [(1, 1, 0), (0, 1, 0), (1, 0, 0)], "east": [(1, 1, 1), (1, 1, 0), (1, 0, 1)]}
            for face, c in corners.items():
                if face not in e["faces"]:
                    continue
                pts = []
                for k in c:
                    p = [f[i] + (t[i] - f[i]) * k[i] for i in range(3)]
                    if "rotation" in e:
                        r = e["rotation"]
                        a, o = math.radians(r["angle"]), r["origin"]
                        x, y, z = (p[i] - o[i] for i in range(3))
                        if r["axis"] == "y":
                            x, z = x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a)
                        elif r["axis"] == "z":
                            x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
                        else:
                            y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
                        p = [x + o[0], y + o[1], z + o[2]]
                    pts.append(p)
                quads.append((face, e["faces"][face], pts))
        depth = {}
        img = out.load()
        for face, spec, (a, b, c) in quads:
            im = tex[names[spec["texture"][1:]].split("/")[-1]]
            u0, v0, u1, v1 = spec["uv"] if "uv" in spec else (0, 0, 16, 16)
            light = {"up": 1.0, "south": 0.8, "west": 0.62, "north": 0.55, "east": 0.5}[face]
            n = 110
            for i in range(n):
                for j in range(n):
                    g, h = (i + 0.5) / n, (j + 0.5) / n
                    x, y, z = (a[k] + (b[k] - a[k]) * g + (c[k] - a[k]) * h for k in range(3))
                    X, Z = (x - 8) * 0.9 + (z - 8) * -0.44 * -1, (z - 8) * 0.9 - (x - 8) * 0.44
                    px, py = int(260 * (level - 0.5) + X * s), int(290 + 360 * row + (Z * 0.45 - y * 0.89) * s)
                    d = Z * 0.89 + y * 0.45
                    if 0 <= px < out.width and 0 <= py < out.height and depth.get((px, py), -99) < d:
                        q = im.getpixel((min(15, int(u0 + (u1 - u0) * g)), min(15, int(v0 + (v1 - v0) * h))))
                        if q[3] > 100:
                            depth[(px, py)] = d
                            img[px, py] = tuple(int(q[k] * light) for k in range(3))
    out.save(path)


def main():
    for name, fn in TEXTURES.items():
        save(fn(), "block", name)
    variants = {}
    for look, name, looks, skin in PLACES:
        for level, elements in looks.items():
            (RES / f"models/block/{name % level}.json").write_text(json.dumps(model(elements, skin), indent=1) + "\n")
            variants[f"camp=false,level={level},look={look}"] = {"model": "primordia:block/" + name % level}
            variants[f"camp=true,level={level},look={look}"] = {"model": "primordia:block/nest_camp"}
    (RES / "blockstates/nest.json").write_text(json.dumps({"variants": variants}, indent=2) + "\n")
    if len(sys.argv) > 1:
        draw(sys.argv[1])


if __name__ == "__main__":
    main()
