"""Writes the models, blockstates and textures of what grows on a reef (docs/habitats.md, "Reefs"): four anemones and two
tube sponges. The tips of an anemone are drawn at full light, so it glows wherever it is dark.

Usage: python3 tools/art/make_reef_life.py   (from the repository root)
"""
import json
import os

from make_blocks_items import grid, save

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia")

# Dark, body, light; then a tentacle from its root to its tip, five shades.
ANEMONES = {
    "teal_anemone": "0E3B3C 175A58 23807A 1F8A84 2FB3A6 4FD6C4 8FF2E0 DAFFF6",
    "rose_anemone": "4A1530 74223F 9C3654 B8406A DB5F86 F285A4 FFB3C6 FFE9EE",
    "amber_anemone": "4E1F10 7C3517 A8501E C4641F E58A30 F7AE4C FFD27E FFF3D2",
    "violet_anemone": "2A1A50 43297A 5F3CA0 7648BE 9666DC B58CF2 D6B8FF F5EBFF",
}
SPONGES = {"gold_tube_sponge": "3A2408 7A5516 A87C22 C99C34 E3BE55 F4DB86", "violet_tube_sponge": "2C1638 5B3370 7D4A94 9C66B2 BB88CC DDB4E6"}


def write(kind, name, o):
    path = os.path.join(ASSETS, kind, name + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(json.dumps(o, indent=1) + "\n")


def anemone_skin(c):
    # Left ten columns: the column of the body, folded. Right six: a tentacle, tip at the top.
    body = ["bbmbbbmbbb", "bmlbmbmlbm", "bmlbmbmlbm", "bmlbmbmbbm", "bmbbmbmbbm", "dmbbmdmbbm", "dbbdbdbbdb", "ddbddddbdd"]
    arm = ["555555", "555455", "444444", "434443", "333333", "323332", "222222", "212221", "111111", "111111"]
    rows = [(body[y % 8] if y < 8 else "dbdddbdbdd" if y % 2 else "ddbddddbdd") + arm[min(y, 9)] for y in range(16)]
    return grid(rows, dict(zip("dbm12345", c)) | {"l": c[2]})


def sponge_skin(c):
    rows = ["4544454445444544", "3434334343433434"] + ["2322323223223232", "3233132332313323", "2321223123322132", "3323233213233233",
            "2132232231223223", "3233323323321332", "2322132232232322", "1323231323123231", "2232223221322232", "2312322312232213",
            "1221223122122122", "2112212212211221"] + ["0100001000010000", "0000100001000001"]
    return grid(rows, dict(zip("012345", c)))


def box(a, b, faces, turn=None, glow=False):
    e = {"from": a, "to": b, "faces": {k: {"texture": "#skin", "uv": v} for k, v in faces.items()}}
    if turn:
        e["rotation"] = turn
    if glow:
        e["shade"] = False
        e["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    return e


SIDES = ("north", "south", "east", "west")


def anemone():
    out = [box([5, 0, 5], [11, 5, 11], {**{s: [0, 0, 6, 5] for s in SIDES}, "up": [0, 0, 6, 6]}),
           box([4, 0, 4], [12, 1, 12], {**{s: [0, 7, 8, 8] for s in SIDES}, "up": [0, 8, 8, 16]})]

    def arm(x, z, tall, turn):
        root = 4
        cut = root + tall - 2
        out.append(box([x, root, z], [x + 1, cut, z + 1], {s: [11, 2, 12, 2 + min(8, cut - root)] for s in SIDES}, turn))
        out.append(box([x, cut, z], [x + 1, cut + 2, z + 1], {**{s: [11, 0, 12, 2] for s in SIDES}, "up": [11, 0, 12, 1]}, turn, True))

    for i, at in enumerate((4.7, 6.6, 8.5, 10.3)):
        tall = (8, 9, 10, 8)[i]
        for axis, way in (("x", -1), ("x", 1), ("z", 1), ("z", -1)):
            low = 5 if way == (-1 if axis == "x" else 1) else 10
            turn = {"origin": [8, 4, low + .5] if axis == "x" else [low + .5, 4, 8], "axis": axis, "angle": 22.5 * way}
            arm(at if axis == "x" else low, low if axis == "x" else at, tall if way > 0 else 18 - tall, turn)
    for x, z, tall in ((6, 6, 7), (9, 6.5, 8), (6.5, 9, 8), (9.2, 9.2, 6)):
        arm(x, z, tall, None)
    return out


def sponge():
    out = []
    for x, z, wide, tall in ((3, 3, 5, 13), (8.5, 5, 4, 9), (4.5, 8.8, 4, 6)):
        t, x2, z2 = 1, x + wide, z + wide
        skin = {s: [0, 0, wide, tall] for s in SIDES}
        # Four walls round a hollow, and the dark floor of it.
        for a, b in (([x, 0, z], [x2, tall, z + t]), ([x, 0, z2 - t], [x2, tall, z2]), ([x, 0, z + t], [x + t, tall, z2 - t]), ([x2 - t, 0, z + t], [x2, tall, z2 - t])):
            f = dict(skin)
            f["up"] = [0, 0, max(b[0] - a[0], b[2] - a[2]), 1]
            out.append(box(a, b, f))
        out.append(box([x + t, 0, z + t], [x2 - t, tall - 2, z2 - t], {"up": [0, 14, 2, 16]}))
    return out


def main():
    for names, skin, shape in ((ANEMONES, anemone_skin, anemone), (SPONGES, sponge_skin, sponge)):
        for name, shades in names.items():
            save(skin(shades.split()), "block", name)
            tex = "primordia:block/" + name
            write("models/block", name, {"parent": "minecraft:block/block", "textures": {"particle": tex, "skin": tex}, "elements": shape()})
            write("models/item", name, {"parent": "primordia:block/" + name})
            write("blockstates", name, {"variants": {"": [{"model": "primordia:block/" + name, **({"y": y} if y else {})} for y in (0, 90, 180, 270)]}})


if __name__ == "__main__":
    main()
