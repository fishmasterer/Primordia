"""The small finds underfoot on planets (docs/small-finds.md): textures, models and the blockstate of primordia:small_find,
and the icons of the compass strip.

Each kind is a handful of boxes, open (something in it) and shut (nothing left for you). Materials are 16x16 textures
the boxes cut their faces from.

Usage: python3 tools/art/make_small_finds.py [preview.png]   (from the repository root; a preview draws them all)
"""
import json
import math
import os
import random
import sys

from PIL import Image, ImageDraw

A = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia")


def rgb(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


# name: (dark, mid, light, highlight), and how it is grained
MATS = {
    "stalk": (("2A4A3E", "3C6A55", "56886A", "79A982"), "up"),
    "glow": (("1FA7A0", "46DCC6", "8FF7DF", "E4FFF4"), "blob"),
    "spent": (("2A3A3C", "3A4E50", "4D6464", "62797A"), "blob"),
    "petal": (("8C2F6B", "C24C8E", "EE84B4", "FFC4DB"), "up"),
    "gold": (("B8741E", "EFB23C", "FFDE72", "FFF6C2"), "blob"),
    "shell": (("3A3732", "524E46", "6B665B", "857F71"), "rock"),
    "crystal": (("6A3FB8", "9A6BEB", "C6A2FF", "F1E4FF"), "facet"),
    "bone": (("A79C7E", "CFC5A4", "E9E1C6", "FBF7E6"), "grain"),
    "slate": (("33424A", "485B64", "617681", "7F95A0"), "rock"),
    "rune": (("1C6E86", "36B4CE", "7FE8F5", "DCFDFF"), "blob"),
    "straw": (("6E5528", "957638", "BC9A50", "DBBE76"), "grain"),
    "egg": (("9C8F78", "D3C7AB", "EFE6CF", "FFFBEC"), "speck"),
    "iron": (("231F26", "3A343E", "584E5B", "80727F"), "rock"),
    "ember": (("A5341A", "E8622A", "FF9C48", "FFE0A0"), "blob"),
    "hide": (("4C2E1C", "6D4529", "8E5F3A", "AD7F52"), "grain"),
    "cloth": (("2B5561", "3D7583", "5A98A4", "86BEC6"), "weave"),
    "cap": (("9A5A2E", "CC8444", "EBB06A", "FFDDA4"), "blob"),
    "frill": (("B9A98E", "DBCDB2", "F2E8D3", "FFFDF4"), "up"),
    "husk": (("4F5A22", "6F7D31", "93A148", "B9C56E"), "up"),
    "soil": (("3B2A1D", "543C29", "6F5138", "8C6A4B"), "rock"),
}


def texture(name):
    ramp, grain = MATS[name]
    ramp = [rgb(c) for c in ramp]
    r = random.Random(name)
    cells = [[r.random() for _ in range(17)] for _ in range(17)]
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            if grain == "up": v = cells[0][x] * .7 + cells[y // 5][x] * .3
            elif grain == "grain": v = cells[y][0] * .6 + cells[y][x // 4] * .4
            elif grain == "facet": v = ((x * 2 + y) % 11) / 11 * .7 + cells[y // 3][x // 3] * .3
            elif grain == "weave": v = .3 + .35 * ((x // 2 + y // 2) % 2) + .3 * cells[y][x]
            elif grain == "speck": v = .1 if cells[y][x] > .9 else .55 + .3 * cells[y // 4][x // 4]
            elif grain == "rock": v = cells[y // 2][x // 3] * .65 + cells[y][x] * .35
            else: v = cells[y // 3][x // 3] * .7 + cells[y][x] * .3
            img.putpixel((x, y), ramp[0 if v < .22 else 1 if v < .6 else 2 if v < .88 else 3])
    return img


def box(m, x0, y0, z0, x1, y1, z1, turn=None):
    """turn: (axis, degrees, x, y, z)"""
    return m, (x0, y0, z0), (x1, y1, z1), turn


def shards(m, r, n, tall):
    out = []
    for i in range(n):
        a = i / n * math.tau + r.random()
        x, z, h = 8 + math.cos(a) * 2.2, 8 + math.sin(a) * 2.2, tall * (.6 + .4 * r.random())
        out.append(box(m, x - 1, 4, z - 1, x + 1, 4 + h, z + 1, ("x" if i % 2 else "z", r.choice((-22.5, 22.5)), 8, 4, 8)))
    return out


def kinds():
    r = random.Random(5)
    stalk = [box("stalk", 7, 0, 7, 9, 7, 9), box("stalk", 4, 0, 7.5, 7, 2, 8.5), box("stalk", 9, 0, 7.5, 12, 3, 8.5), box("stalk", 7.5, 0, 4, 8.5, 2, 7)]
    out = {
        "pod": (stalk + [box("glow", 5, 7, 5, 11, 13, 11), box("glow", 6, 13, 6, 10, 14, 10), box("stalk", 4.5, 6, 4.5, 11.5, 7.5, 11.5)],
                stalk + [box("spent", 6, 6, 6, 10, 9, 10), box("stalk", 5.5, 5.5, 5.5, 10.5, 6.5, 10.5)]),
        "bloom": (stalk + [box("gold", 6.5, 8, 6.5, 9.5, 11, 9.5)] + [box("petal", *b, t) for b, t in (
                    ((9, 8, 5.5, 14, 9, 10.5), ("z", 22.5, 9, 8, 8)), ((2, 8, 5.5, 7, 9, 10.5), ("z", -22.5, 7, 8, 8)),
                    ((5.5, 8, 9, 10.5, 9, 14), ("x", -22.5, 8, 8, 9)), ((5.5, 8, 2, 10.5, 9, 7), ("x", 22.5, 8, 8, 7)))],
                  stalk + [box("petal", 6, 7, 6, 10, 12, 10), box("petal", 6.8, 12, 6.8, 9.2, 14, 9.2), box("stalk", 5.6, 6.5, 5.6, 10.4, 8.5, 10.4)]),
        "geode": ([box("shell", 3, 0, 3, 13, 4, 13), box("shell", 3, 4, 3, 5, 7, 13), box("shell", 11, 4, 4, 13, 6, 13), box("shell", 5, 4, 11, 11, 8, 13), box("crystal", 5, 3.5, 5, 11, 4.5, 11)] + shards("crystal", r, 5, 5),
                  [box("shell", 3, 0, 3, 13, 3, 13), box("shell", 3, 3, 3, 5, 5, 13), box("shell", 5, 3, 11, 11, 6, 13), box("shell", 11, 3, 6, 13, 4, 13)]),
        "bones": ([box("bone", 9, 0, 3, 13, 4, 8), box("bone", 9.5, 0, 8, 12.5, 1.5, 10)] + [box("bone", 2.5 + i * 2, 0, 9 + i % 2, 3.5 + i * 2, 5 - i, 10 + i % 2, ("x", -22.5, 8, 0, 9)) for i in range(3)] + [box("bone", 2, 0, 11, 9, 1.5, 12.5), box("bone", 3, 0, 5, 7, 1, 6)],
                  [box("bone", 2, 0, 11, 9, 1, 12), box("bone", 3, 0, 5, 7, 1, 6)]),
        "marker": ([box("slate", 5, 0, 5, 11, 2, 11), box("slate", 6, 2, 6, 10, 12, 10), box("slate", 5.5, 12, 5.5, 10.5, 14, 10.5), box("rune", 5.8, 8, 7, 10.2, 10, 9), box("rune", 7, 4, 5.8, 9, 7, 10.2)],
                   [box("slate", 5, 0, 5, 11, 2, 11), box("slate", 6, 2, 6, 10, 12, 10), box("slate", 5.5, 12, 5.5, 10.5, 14, 10.5)]),
        "clutch": ([box("straw", 2, 0, 3, 14, 2, 13), box("straw", 3, 0, 2, 13, 2, 14), box("egg", 4, 2, 5, 7, 6, 8), box("egg", 8, 2, 4, 11, 5.5, 7), box("egg", 7, 2, 8.5, 10, 6, 11.5)],
                   [box("straw", 2, 0, 3, 14, 2, 13), box("straw", 3, 0, 2, 13, 2, 14), box("egg", 8, 2, 4, 11, 5, 7)]),
        "star_stone": ([box("soil", 2, 0, 2, 14, 1, 14), box("iron", 4, 0, 4, 12, 7, 12), box("iron", 5, 7, 5, 10, 9, 11), box("ember", 3.8, 2, 6, 12.2, 3, 9), box("ember", 6, 4, 3.8, 8, 6, 12.2)],
                       [box("soil", 2, 0, 2, 14, 1, 14), box("iron", 4, 0, 4, 9, 3, 10), box("iron", 9, 0, 8, 12, 2, 12)]),
        "pack": ([box("hide", 4, 0, 5, 12, 7, 11), box("hide", 5, 7, 5.5, 11, 8, 10.5), box("cloth", 3, 7.5, 6, 13, 10, 9), box("hide", 5, 1, 3.5, 11, 5, 5), box("gold", 7.3, 3.5, 3.2, 8.7, 5, 3.6)],
                 [box("hide", 4, 0, 5, 12, 2, 11), box("cloth", 5, 2, 6, 10, 3, 9)]),
        "puff": ([box("frill", 6.5, 0, 6.5, 9.5, 3, 9.5), box("cap", 3, 3, 3, 13, 7, 13), box("cap", 4, 7, 4, 12, 9, 12), box("frill", 6.5, 8.8, 6.5, 9.5, 9.6, 9.5), box("frill", 4, 6.8, 9.5, 6, 7.6, 11.5)],
                 [box("frill", 6.5, 0, 6.5, 9.5, 2, 9.5), box("cap", 3, 2, 3, 13, 4, 13), box("cap", 5, 4, 5, 11, 5, 11)]),
        "chime": ([box("slate", 5, 0, 5, 11, 1.5, 11), box("rune", 7, 1, 7, 9, 13, 9), box("rune", 4.5, 1, 6, 6, 8, 7.5, ("z", 22.5, 6, 1, 7)), box("rune", 10, 1, 8.5, 11.5, 10, 10, ("z", -22.5, 10, 1, 9)), box("rune", 7, 1, 10.5, 8.5, 6, 12, ("x", 22.5, 8, 1, 11))],
                  [box("slate", 5, 0, 5, 11, 1.5, 11), box("spent", 7, 1, 7, 9, 13, 9), box("spent", 4.5, 1, 6, 6, 8, 7.5, ("z", 22.5, 6, 1, 7)), box("spent", 10, 1, 8.5, 11.5, 10, 10, ("z", -22.5, 10, 1, 9)), box("spent", 7, 1, 10.5, 8.5, 6, 12, ("x", 22.5, 8, 1, 11))]),
        "husk": ([box("husk", 4, 0, 6, 12, 5, 10), box("husk", 5, 5, 6.5, 11, 7, 9.5), box("gold", 6, 4.6, 5.6, 10, 5.6, 10.4), box("husk", 12, 1, 7, 14, 3, 9), box("stalk", 2, 1, 7.5, 4, 2, 8.5)],
                 [box("husk", 4, 0, 5, 12, 1.5, 7), box("husk", 4, 0, 9, 12, 1.5, 11), box("stalk", 2, 0, 7.5, 5, 1, 8.5)]),
        "tile": ([box("slate", 3, 0, 4, 13, 2, 12), box("rune", 5, 1.8, 5.5, 11, 2.2, 6.5), box("rune", 5, 1.8, 7.5, 9, 2.2, 8.5), box("rune", 5, 1.8, 9.5, 10, 2.2, 10.5)],
                 [box("slate", 3, 0, 4, 13, 2, 12), box("shell", 5, 1.8, 5.5, 11, 2.2, 6.5), box("shell", 5, 1.8, 7.5, 9, 2.2, 8.5), box("shell", 5, 1.8, 9.5, 10, 2.2, 10.5)]),
        "mound": ([box("soil", 2, 0, 2, 14, 2, 14), box("soil", 4, 2, 4, 12, 4, 12), box("soil", 6, 4, 6, 10, 5, 10), box("straw", 9, 3, 8, 10, 9, 9, ("z", -22.5, 9, 3, 8))],
                  [box("soil", 2, 0, 2, 14, 1, 14), box("soil", 2, 1, 2, 5, 3, 14), box("soil", 5, 1, 11, 14, 2, 14)]),
    }
    return out


def model(boxes):
    used = sorted({b[0] for b in boxes})
    els = []
    for m, a, b, turn in boxes:
        def uv(u0, v0, u1, v1):
            return [max(0, min(16, round(c, 2))) for c in (u0, v0, u1, v1)]
        faces = {
            "north": uv(16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]), "south": uv(a[0], 16 - b[1], b[0], 16 - a[1]),
            "west": uv(a[2], 16 - b[1], b[2], 16 - a[1]), "east": uv(16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]),
            "up": uv(a[0], a[2], b[0], b[2]), "down": uv(a[0], 16 - b[2], b[0], 16 - a[2]),
        }
        el = {"from": [round(c, 2) for c in a], "to": [round(c, 2) for c in b], "faces": {k: {"uv": v, "texture": "#" + m} for k, v in faces.items()}}
        if a[1] == 0: el["faces"]["down"]["cullface"] = "down"
        if turn: el["rotation"] = {"axis": turn[0], "angle": turn[1], "origin": list(turn[2:])}
        if m in ("glow", "rune", "gold", "ember", "crystal"): el["shade"] = False
        els.append(el)
    tex = {m: "primordia:block/small/" + m for m in used}
    tex["particle"] = tex[boxes[0][0]]
    return {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": tex, "elements": els}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=1)
        f.write("\n")


def icons():
    from make_ui import art9
    dark = ["D9E6E6", "A7BBBB", "7B9292", "566B6B"]
    art9("compass_unknown", ["..ooooo..", ".o11112o.", "o112212o.", ".oo.o12o.", "...o12o..", "...o2o...", "....o....", "...o2o...", "....o...."], ["FFF6C8", "FFD667", "D99A2B", "9A6518"])
    art9("compass_pod", ["...ooo...", "..o112o..", ".o11222o.", ".o12223o.", ".o22233o.", "..o233o..", "...ogo...", "..ogog...", "....o...."], ["E4FFF4", "8FF7DF", "46DCC6", "1FA7A0"], {"g": "56886A"})
    art9("compass_find", ["ooooooooo", "o1111112o", ".ooooooo.", ".o2o2o2o.", ".o2o2o2o.", ".o2o2o2o.", ".ooooooo.", "o2222223o", "ooooooooo"], ["F7EBC8", "E3CD96", "B79A5E", "7F683B"])
    art9("compass_camp", ["....o....", "...o1o...", "...o1o...", "..o112o..", "..o1k2o..", ".o11k22o.", ".o1kkk2o.", "o11kkk22o", "ooooooooo"], ["F0B27A", "CC7F48", "965530", "633619"], {"k": "2C1A12"})
    art9("compass_beacon", ["....o....", "...owo...", "..owwwo..", "...owo...", "...o2o...", "...o2o...", "..o223o..", ".o22233o.", ".ooooooo."], dark, {"w": "BFF4FF"})
    art9("compass_ship", ["....o....", "...o1o...", "...o1o...", "..o1k2o..", "..o1k2o..", ".o11222o.", "o112o223o", "o2oofoo3o", "oo..f..oo"], ["F4FBFF", "B7D3E2", "7FA3B8", "4F7288"], {"k": "2D8FC4", "f": "FF9C48"})
    art9("compass_goal", ["....o....", "...o1o...", "..o112o..", ".o11112o.", "o111w112o", ".o12222o.", "..o223o..", "...o3o...", "....o...."], ["D9FFB0", "9BE85C", "58AD33", "2F6B1F"], {"w": "FFFFFF"})
    art9("compass_school", [".........", ".oo..o...", "o11oo1...", "o1121o...", ".oo.o1oo.", "...o11o1o", "...o1121o", "....oo.oo", "........."], ["E4FBFF", "9ED8E8", "5FA3BC", "35708A"])
    art9("compass_big", [".........", "..oooo..o", ".o1111oo1", "o1k1111o1", "o1111111o", "o2222223o", ".o2233oo2", "..oooo..o", "........."], ["C9DCE4", "8DA9B6", "5F7C8B", "3D5563"], {"k": "FFD667"})
    art9("compass_wreck", ["..oooo...", ".o1112o..", "o1oo1oo..", "o1oo1o..o", "o1111oo2o", "o2oo2oo2o", "o2oo2oo3o", ".o22233o.", "..ooooo.."], ["E9B67C", "C5834A", "8E552C", "5E361B"])
    art9("compass_nest", [".........", "...ooo...", "..o111o..", ".oo112oo.", "o4o122o4o", "o34o2o43o", ".o34443o.", "..o333o..", "...ooo..."], ["FFF6DC", "E9D3A2", "A8713F", "D39A5C"])
    art9("compass_home", ["....o....", "...o1o...", "..o112o..", ".o11122o.", "o1111222o", "oo3333loo", ".o3kk3lo.", ".o3kk3lo.", ".ooooooo."], ["FF9C7A", "D5603F", "F1E3C2"], {"k": "4A2C1A", "l": "CDB98E"})
    art9("compass_mate", [".........", "..ooooo..", ".o11112o.", "o1k11k12o", "o1111122o", "o1122223o", ".o22233o.", "..ooooo..", "........."], ["CFFFF3", "7FE3D4", "48AFA2", "2A766E"], {"k": "12302E"})


# ---- the preview: every kind, open and shut, drawn at a slant from the models themselves ----------------------------

def draw(boxes, texs, size):
    s, img = size / 26, Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px, depth = img.load(), {}
    for m, a, b, turn in boxes:
        t = texs[m].load()

        def place(p):
            x, y, z = p
            if turn:
                ax, deg, ox, oy, oz = turn
                c, n = math.cos(math.radians(deg)), math.sin(math.radians(deg))
                x, y, z = x - ox, y - oy, z - oz
                if ax == "x": y, z = y * c - z * n, y * n + z * c
                else: x, y = x * c - y * n, x * n + y * c
                x, y, z = x + ox, y + oy, z + oz
            x, z = x - 8, z - 8
            u, w = (x - z) * .7071, (x + z) * .7071
            return size / 2 + u * s, size * .72 + w * .5 * s - y * .866 * s, w * .866 + y * .5
        for axis, at, light in ((1, b[1], 1.0), (0, b[0], .62), (2, b[2], .8)):
            i, j = [k for k in range(3) if k != axis]
            n = int(max(b[i] - a[i], b[j] - a[j]) * s * 1.5) + 2
            for p in range(n):
                for q in range(n):
                    v = [0, 0, 0]
                    v[axis], v[i], v[j] = at, a[i] + (b[i] - a[i]) * p / (n - 1), a[j] + (b[j] - a[j]) * q / (n - 1)
                    X, Y, D = place(v)
                    X, Y = int(X), int(Y)
                    if not (0 <= X < size and 0 <= Y < size) or depth.get((X, Y), -99) >= D: continue
                    depth[(X, Y)] = D
                    tu, tv = (v[0], v[2]) if axis == 1 else (v[2] if axis == 0 else v[0], 16 - v[1])
                    c = t[min(15, int(max(0, tu))), min(15, int(max(0, tv)))]
                    k = 1 if m in ("glow", "rune", "gold", "ember", "crystal") else light
                    px[X, Y] = tuple(int(e * k) for e in c) + (255,)
    return img


def main():
    texs = {m: texture(m) for m in MATS}
    out = os.path.join(A, "textures", "block", "small")
    os.makedirs(out, exist_ok=True)
    for m, img in texs.items(): img.save(os.path.join(out, m + ".png"))
    variants = {}
    all_kinds = kinds()
    for k, pair in all_kinds.items():
        for state, boxes in zip(("true", "false"), pair):
            name = "small_find_" + k + ("" if state == "true" else "_spent")
            write(os.path.join(A, "models", "block", name + ".json"), model(boxes))
            variants["kind=" + k + ",open=" + state] = [{"model": "primordia:block/" + name, "y": y} for y in (0, 90, 180, 270)]
    write(os.path.join(A, "blockstates", "small_find.json"), {"variants": variants})
    icons()
    if len(sys.argv) > 1:
        S = 200
        sheet = Image.new("RGB", (S * 7, (S + 26) * 4), (38, 50, 52))
        d = ImageDraw.Draw(sheet)
        for i, (k, pair) in enumerate(all_kinds.items()):
            for row, boxes in enumerate(pair):
                pic = draw(boxes, texs, S)
                x, y = i % 7 * S, (i // 7 * 2 + row) * (S + 26)
                sheet.paste(pic, (x, y), pic)
                d.text((x + S // 2, y + S + 8), k.replace("_", " ") + (" (taken)" if row and k != "bloom" else " (shut)" if row else ""), fill=(230, 244, 239), anchor="mm")
        sheet.save(sys.argv[1])


if __name__ == "__main__":
    main()
