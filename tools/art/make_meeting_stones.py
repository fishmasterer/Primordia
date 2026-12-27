"""The Meeting Stone and the three things its tribes sell (docs/low-tribes.md): textures, models, blockstates.

Usage: python3 tools/art/make_meeting_stones.py [preview.png]   (from the repository root; a preview draws them all)
"""
import json
import os
import random
import sys

from PIL import Image

A = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia")


def rgb(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


STONE = [rgb(c) for c in ("4A4F55", "5E646B", "727980", "8A9198")]
CUT, LIT = rgb("2C4F55"), rgb("7FE8DC")

# One of the land and one of the sea hold hands under a wave: carved (#), and alight (o).
FACE = """
................
..oo..oooo..oo..
.o..oo....oo..o.
................
...##......##...
...##......##...
..####....####..
..############..
..##.######.##..
...##......##...
...##......##...
..#..#....#..#..
..#..#....####..
................
..oooooooooooo..
................
"""
TOP = """
................
.oooooooooooooo.
.o............o.
.o..########..o.
.o.#........#.o.
.o.#..oooo..#.o.
.o.#.o....o.#.o.
.o.#.o.oo.o.#.o.
.o.#.o.oo.o.#.o.
.o.#.o....o.#.o.
.o.#..oooo..#.o.
.o.#........#.o.
.o..########..o.
.o............o.
.oooooooooooooo.
................
"""

ITEMS = {
    # A swimmer's bladder blown up, tied off with a cord.
    "air_sac": ({"a": "5B7FA6", "b": "86AED0", "c": "B4D6EA", "d": "EAF8FF", "r": "8A5A34", "k": "35506E"}, """
................
.......rr.......
......rkkr......
.......kk.......
.....kkaakk.....
....kabbbbak....
...kabccccbak...
...kbcddccbak...
..kabcddcccbak..
..kabcccccbbak..
..kabbccccbbak..
...kabbccbbak...
...kaabbbbaak...
....kkaaaakk....
......kkkk......
................
"""),
    # A roll of wet kelp with a loose end.
    "kelp_wrap": ({"k": "1F3A22", "a": "34592F", "b": "4F7A3A", "c": "72A04A", "d": "A5CC6A", "w": "9FD8E8"}, """
................
................
....kkkkkkkk....
...kbccccccbk...
..kbkkkkkkbcbk..
..kckbccbkkbck..
..kckckkckkbck..
..kckcbkckkbck..
..kckkkbckkbckk.
..kbcccbkkbccbk.
...kkkkkkbccdbk.
..w..kbbccddbk..
.....kaabbbk.w..
......kkkkk.....
...w......w.....
................
"""),
    # A jar with a glowing mushroom in it.
    "glow_jar": ({"k": "4A5A5E", "g": "9FB8B8", "h": "E8FBF6", "r": "7A5230", "s": "A87848", "a": "2E9E7E", "b": "5CE0A8", "c": "C8FFD8", "m": "D9CDB0", "t": "24433C"}, """
................
.....rrrrrr.....
.....rssssr.....
.....kggggk.....
....kgttttgk....
...kgttttttgk...
...khtabbatgk...
...khabccbagk...
...khbccbbbgk...
...kgaabbaagk...
...kgttmmttgk...
...kgttmmttgk...
...kgtabbatgk...
....kggggggk....
.....kkkkkk.....
................
"""),
}


def rows(s):
    out = s.strip("\n").split("\n")
    assert len(out) == 16 and all(len(r) == 16 for r in out), [len(r) for r in out]
    return out


def stone(name, art):
    r = random.Random(name)
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows(art)):
        for x, c in enumerate(row):
            edge = 0 if x == 15 or y == 15 else 3 if x == 0 or y == 0 else r.choice((1, 1, 2, 2, 2))
            img.putpixel((x, y), CUT if c == "#" else LIT if c == "o" else STONE[edge])
    return img


def item(colours, art):
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows(art)):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), rgb(colours[c]))
    return img


def flat(*bands):
    """A block texture of bands of (colour, rows)."""
    img, y = Image.new("RGBA", (16, 16)), 0
    for colour, n in bands:
        for _ in range(n):
            for x in range(16):
                img.putpixel((x, y), rgb(colour[(x * 7 + y * 3) % len(colour)]))
            y += 1
    return img


def write(path, data):
    path = os.path.join(A, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if isinstance(data, Image.Image):
        data.save(path)
    else:
        with open(path, "w") as f:
            f.write(json.dumps(data, indent=2) + "\n")


def cuboid(a, b, tex, shade=True):
    return {"from": a, "to": b, "shade": shade, "faces": {d: {"texture": tex} for d in ("north", "south", "east", "west", "up", "down")}}


def main():
    pics = {"block/meeting_stone_side": stone("side", FACE), "block/meeting_stone_top": stone("top", TOP)}
    for name, (colours, art) in ITEMS.items():
        pics["item/" + name] = item(colours, art)
    glass = Image.new("RGBA", (16, 16))
    for i in range(16):
        for x, y in ((5, i), (10, i), (i, 7), (i, 15)):
            glass.putpixel((x, y), rgb("9FB8B8"))
    for y in range(9, 13):
        glass.putpixel((6, y), rgb("E8FBF6"))
    pics["block/glow_jar_glass"] = glass
    pics["block/glow_jar_lid"] = flat((("7A5230", "8E6238", "A87848"), 16))
    pics["block/glow_jar_glow"] = flat((("5CE0A8", "7CEFBB", "C8FFD8"), 16))
    pics["block/glow_jar_stem"] = flat((("D9CDB0", "C9BB9A"), 16))
    pics["mob_effect/kelp_wrap"] = item(*ITEMS["kelp_wrap"]).resize((18, 18), Image.NEAREST)
    for path, img in pics.items():
        write("textures/" + path + ".png", img)
    write("models/block/meeting_stone.json", {"parent": "minecraft:block/cube_column", "textures": {"side": "primordia:block/meeting_stone_side", "end": "primordia:block/meeting_stone_top"}})
    write("models/block/glow_jar.json", {
        "parent": "minecraft:block/block", "render_type": "minecraft:cutout", "ambientocclusion": False,
        "textures": {"particle": "primordia:block/glow_jar_glow", "glass": "primordia:block/glow_jar_glass", "lid": "primordia:block/glow_jar_lid",
                     "glow": "primordia:block/glow_jar_glow", "stem": "primordia:block/glow_jar_stem"},
        "elements": [cuboid([5, 0, 5], [11, 8, 11], "#glass"), cuboid([6, 8, 6], [10, 9, 10], "#lid"),
                     cuboid([7, 0.5, 7], [9, 4, 9], "#stem"), cuboid([6, 4, 6], [10, 6, 10], "#glow", False)]})
    for name in ("meeting_stone", "glow_jar"):
        write(f"blockstates/{name}.json", {"variants": {"": {"model": f"primordia:block/{name}"}}})
    for name in ITEMS:
        write(f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"primordia:item/{name}"}})
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (len(pics) * 170, 170), rgb("8B8B8B"))
        for i, img in enumerate(pics.values()):
            big = img.resize((160, 160), Image.NEAREST)
            sheet.paste(big, (i * 170 + 5, 5), big)
        sheet.save(sys.argv[1])


main()
