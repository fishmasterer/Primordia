"""The tools a tribe's people hold, as sculpted models: assets/primordia/models/item/tribe_<tool>.json and one shared sheet of
wood, stone, bone, hide and cord. In a slot each keeps the flat picture of tools/art/make_tribe.py; everywhere else (in a hand
or a jaw, on a rack, on the ground) it is the model.

A tool stands on its butt along Y with its working end up and forward to -X, in a block of 16.

Usage: python3 tools/art/make_tribe_tools.py   (from the repository root)
"""
import json
import os

from PIL import Image

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia")
RAMPS = {  # light to dark
    "wood": ("B98C5C", "9A6F44", "7A5432", "5A3C24"), "dark": ("7E5A3C", "61422C", "4A3122", "35231A"),
    "stone": ("C2C6C0", "9EA39F", "7A807E", "585E5F"), "flint": ("8F98A0", "69727C", "4C545F", "343A45"),
    "bone": ("FAF3DF", "E8DDBF", "CDBE98", "A08F70"), "hide": ("B5834F", "95653A", "774C2B", "583620"),
    "cord": ("F0D488", "DDB65E", "BC9040", "8F682C"), "leaf": ("B4CF63", "8DB04A", "678D3A", "476A31"),
    "red": ("DB6A44", "BE4A30", "973325", "6C2320"), "teal": ("7FDCCB", "3BA39A", "28797A", "1B555C")}
ORDER = list(RAMPS)


def h(*v):
    x = 2166136261
    for a in v: x = (x ^ (a & 0xFFFF)) * 16777619 & 0xFFFFFFFF; x ^= x >> 13
    return x / 4294967296


def sheet():
    im = Image.new("RGBA", (64, 64))
    for i, name in enumerate(ORDER):
        r = [tuple(int(c[k:k + 2], 16) for k in (0, 2, 4)) + (255,) for c in RAMPS[name]]
        for y in range(16):
            for x in range(16):
                n = h(x, y // 4, i) if name in ("wood", "dark") else h(x // 2, y // 2, i)   # grain runs along, chips lie about
                t = 2 if n < .22 else 0 if n > .86 else 1
                if name == "cord": t = (x + y) % 3
                if name == "hide" and y % 3 == 0: t += 1
                im.putpixel((i % 4 * 16 + x, i // 4 * 16 + y), r[min(3, t)])
    im.save(os.path.join(ASSETS, "textures", "item", "tribe_tools.png"))


def pale(name):
    """The flat picture of a giant weapon: the plain one's, all of bone."""
    im = Image.open(os.path.join(ASSETS, "textures", "item", name.replace("giant_", "tribe_") + ".png")).convert("RGBA")
    ramp = [tuple(int(c[k:k + 2], 16) for k in (0, 2, 4)) for c in RAMPS["bone"][::-1]]
    seen = sorted({sum(p[:3]) for p in im.getdata() if p[3]})
    im.putdata([(*ramp[min(3, seen.index(sum(p[:3])) * 4 // len(seen))], 255) if p[3] else (0, 0, 0, 0) for p in im.getdata()])
    im.save(os.path.join(ASSETS, "textures", "item", name + ".png"))


def el(at, size, m, rot=None):
    """rot: (axis, degrees, origin)"""
    i = ORDER.index(m); u0, v0 = i % 4 * 4, i // 4 * 4
    x, y, z = at; w, t, d = size
    k = int(h(int(x * 7), int(y * 7), int(z * 7)) * 5)

    def face(a, b):
        a, b = min(a, 11) / 4, min(b, 11) / 4
        o = k / 4
        return {"uv": [u0 + min(o, 4 - a), v0 + min(o, 4 - b), u0 + min(o, 4 - a) + a, v0 + min(o, 4 - b) + b], "texture": "#all"}
    e = {"from": [round(v, 3) for v in at], "to": [round(x + w, 3), round(y + t, 3), round(z + d, 3)],
         "faces": {"north": face(w, t), "south": face(w, t), "east": face(d, t), "west": face(d, t), "up": face(w, d), "down": face(w, d)}}
    if rot: e["rotation"] = {"axis": rot[0], "angle": rot[1], "origin": list(rot[2])}
    return e


def shaft(y0, y1, m="wood", w=1.4):
    """A shaft that bows a little: three lengths, none quite in line."""
    n = (y1 - y0) / 3
    return [el((8 - w / 2 + dx, y0 + i * n, 8 - w / 2 + dz), (w, n + .02, w), m) for i, (dx, dz) in enumerate(((0, 0), (.15, .1), (-.05, 0)))]


def wrap(y, n=2.2, m="cord", w=2): return el((8 - w / 2, y, 8 - w / 2), (w, n, w), m)


def tassel(y, m):
    return [el((8.8, y - 3, 7.4), (.5, 3.2, 1.2), m, ("z", 22.5, (8.8, y, 8))), el((8.8, y - 4, 8.2), (.5, 4, .9), "bone", ("z", 22.5, (8.8, y, 8)))]


def point(y, m, w=3):
    """A knapped point: broad above the binding, then narrowing in steps."""
    return [el((8 - w / 2, y, 7.5), (w, 2, 1), m), el((8 - w / 2 + .5, y + 2, 7.55), (w - 1, 2, .9), m), el((8 - .5, y + 4, 7.6), (1, 2, .8), m),
            el((8 - w / 2 - .6, y - .6, 7.6), (1, 1.6, .8), m), el((8 + w / 2 - .4, y - .6, 7.6), (1, 1.6, .8), m)]


TOOLS = {
    "mallet": shaft(-1, 14) + [wrap(0, 3, "hide"), el((3, 11.5, 5.7), (10, 4.6, 4.6), "stone"), el((2.2, 12, 6.2), (1.2, 3.6, 3.6), "flint"), el((12.6, 12, 6.2), (1.2, 3.6, 3.6), "flint"),
        el((6.6, 11.1, 5.3), (.9, 5.4, 5.4), "cord"), el((8.5, 11.1, 5.3), (.9, 5.4, 5.4), "cord"), el((7.4, 15.5, 7.4), (1.2, 1.4, 1.2), "wood")],
    "spear": shaft(-8, 17) + [wrap(3, 3.4, "hide"), wrap(16, 2.4)] + point(18.2, "bone") + tassel(16, "teal"),
    "war_spear": shaft(-8, 17, "dark", 1.6) + [wrap(3, 3.4, "red"), wrap(15.6, 2.8, "cord", 2.3)] + point(18.2, "flint", 4) + tassel(16, "red")
        + [el((5.2, 14, 7.6), (.8, 3, .8), "bone", ("z", 45, (5.6, 14, 8))), el((10, 14, 7.6), (.8, 3, .8), "bone", ("z", -45, (10.4, 14, 8)))],
    "club": shaft(-2, 7, "dark") + [wrap(-1, 4, "hide"), el((6.6, 6, 6.6), (2.8, 3.5, 2.8), "dark"), el((5.6, 9, 5.6), (4.8, 4.5, 4.8), "wood"), el((5, 13, 5), (6, 4.6, 6), "wood"), el((5.8, 17.4, 5.8), (4.4, 1.2, 4.4), "dark"),
        wrap(12.2, 1.2, "cord", 6.4)] + [el(a, s, "bone") for a, s in (((3.2, 14.6, 7.4), (2, 1.2, 1.2)), ((10.8, 14.6, 7.4), (2, 1.2, 1.2)), ((7.4, 14.6, 3.2), (1.2, 1.2, 2)), ((7.4, 14.6, 10.8), (1.2, 1.2, 2)),
        ((4, 10.6, 7.4), (1.8, 1, 1)), ((10.2, 10.6, 7.4), (1.8, 1, 1)), ((7.5, 18.5, 7.5), (1, 1.7, 1)))],
    "axe": shaft(-2, 15) + [wrap(-1, 3.6, "hide"), wrap(10.4, 4.4, "cord", 2.3), el((3.4, 10, 7.2), (4.2, 4.6, 1.6), "stone"), el((1.6, 9.2, 7.4), (2, 6.2, 1.2), "stone"), el((.4, 8.4, 7.6), (1.4, 7.8, .8), "flint"), el((9, 11, 7.1), (2.2, 2.8, 1.8), "stone")] + tassel(10.4, "teal"),
    "healer_staff": shaft(-6, 15, "wood") + [wrap(3, 3, "leaf"), el((5.2, 14.4, 7.4), (1.2, 5, 1.2), "wood", ("z", 22.5, (5.8, 14.4, 8))), el((9.6, 14.4, 7.4), (1.2, 5, 1.2), "wood", ("z", -22.5, (10.2, 14.4, 8))), el((5.4, 14, 7.3), (5.2, 1.4, 1.4), "wood"),
        el((6.7, 16, 6.7), (2.6, 2.6, 2.6), "teal"), el((3.4, 13, 6.9), (2.2, 3, 2.2), "leaf"), el((10.6, 12.4, 7), (2, 3.4, 2), "leaf"), el((4, 11, 7.6), (.8, 2.2, .8), "cord")],
    "fishing_spear": shaft(-8, 15) + [wrap(3, 3, "hide"), wrap(14, 2.4, "cord", 2.4)] + [el((x, 16, 7.6), (.8, 6 - abs(x - 7.6) * .4, .8), "bone") for x in (5.4, 7.6, 9.8)] + [el((5.4, 15.6, 7.4), (5.2, 1, 1.2), "bone")]
        + [el((x, 20, 7.7), (1.2, .7, .6), "bone") for x in (5.8, 8, 9)],
    "chief_staff": shaft(-8, 15, "dark", 1.7) + [wrap(3, 3.4, "red", 2.4), wrap(12, 3, "teal", 2.4), el((5.4, 15, 5.8), (5.2, 4.4, 4.4), "bone"), el((6, 19.2, 6.4), (4, 1.4, 3.4), "bone"), el((6, 13.6, 5.2), (4, 2, 2.6), "bone"),
        el((5.9, 16.6, 5.6), (1.4, 1.4, .4), "dark"), el((8.7, 16.6, 5.6), (1.4, 1.4, .4), "dark"), el((3.4, 17, 7.2), (2.2, 1.4, 1.4), "bone"), el((10.4, 17, 7.2), (2.2, 1.4, 1.4), "bone"), el((2.6, 17.6, 7.3), (1.1, 3.4, 1.1), "bone"), el((12.3, 17.6, 7.3), (1.1, 3.4, 1.1), "bone"),
        el((7.7, 20.4, 7.8), (.7, 5, 1.8), "red"), el((6, 20, 8), (.6, 4, 1.6), "teal", ("z", 22.5, (6, 20, 8))), el((9.4, 20, 8), (.6, 4, 1.6), "teal", ("z", -22.5, (9.4, 20, 8)))],
}


# The same three with a giant's bone for a head: only a tribe's champion carries one (docs/giant-bone.md).
B = "bone"
GIANT = {
 # a leg bone, its joint for a head
 "club": shaft(-2,10,B,1.9)+[wrap(-1,4.4,"hide",2.5),wrap(8.2,1.6,"cord",3.2),wrap(9.8,1.2,"red",3.4),
   el((6,10.6,6),(4,3,4),B),el((2.6,13,5),(5.6,5.6,6),B),el((8,13,5),(5.4,5.2,6),B),el((3.4,18.2,5.8),(3.8,1.3,4.4),B),el((9,17.9,5.8),(3.6,1.2,4.4),B),
   el((2,14.2,6),(.8,3,4),B),el((13.2,14.2,6),(.8,2.8,4),B),el((7.5,14,4.9),(.9,3.6,.3),"dark"),el((7.5,14,10.85),(.9,3.6,.3),"dark"),el((6.8,-3.4,6.8),(2.4,1.6,2.4),B)],
 # a shoulder blade on a leg bone, teeth set in its edge
 "axe": shaft(-2,16,B,1.8)+[wrap(-1,3.6,"hide",2.4),wrap(9.6,5,"cord",2.8),el((6.8,-3.2,6.8),(2.4,1.4,2.4),B),el((6.2,15.6,6.6),(3.6,2,2.8),B),
   el((3.6,9.4,7),(3.6,5.6,2),B),el((.6,7.6,7.2),(3.2,9.2,1.6),B),el((-1.6,6.2,7.4),(2.4,12,1.2),B),el((1,11.8,6.9),(5.4,1.2,2.2),B)]
   +[el((-3,y,7.55),(1.6,1.7,.9),"flint") for y in (6.8,9.2,11.6,14,16.2)]+[el((9.4,10.8,7),(2.6,2.6,2),B)]+tassel(9.6,"red"),
 # a long rib with a giant's tusk for a point
 "war_spear": shaft(-8,17,B,1.7)+[wrap(3,3.4,"red",2.3),wrap(14.6,4,"cord",2.8),
   el((5.9,18,6.7),(4.2,3.2,2.6),B),el((6.5,21,6.9),(3.4,2.8,2.2),B),el((7.4,23.6,7.1),(2.7,2.6,1.8),B),el((8.5,26,7.3),(2,2.4,1.4),B),el((9.7,28.2,7.5),(1.3,2,1),B),
   el((3.8,16.6,7.4),(1.3,4,1.2),B,("z",22.5,(4.4,16.6,8))),el((10.9,16.6,7.4),(1.3,4,1.2),B,("z",-22.5,(11.5,16.6,8)))]+tassel(14.6,"red")+tassel(12.6,"teal"),
}


def main():
    sheet()
    for name, els in [("tribe_" + k, v) for k, v in TOOLS.items()] + [("giant_" + k, v) for k, v in GIANT.items()]:
        if name.startswith("giant_"): pale(name)
        flat = f"primordia:item/{name}"
        d = os.path.join(ASSETS, "models", "item")
        solid = {"gui_light": "side", "textures": {"all": "primordia:item/tribe_tools", "particle": "primordia:item/tribe_tools"}, "elements": els}
        held = {"thirdperson_righthand": {"rotation": [0, -90, 10], "translation": [0, 3, 0.5], "scale": [0.95, 0.95, 0.95]}, "thirdperson_lefthand": {"rotation": [0, 90, -10], "translation": [0, 3, 0.5], "scale": [0.95, 0.95, 0.95]},
                "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.1, 2.4, 1.1], "scale": [0.6, 0.6, 0.6]}, "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.1, 2.4, 1.1], "scale": [0.6, 0.6, 0.6]},
                "ground": {"translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 45], "scale": [0.75, 0.75, 0.75]}, "head": {"translation": [0, 8, 0]}}
        out = {"loader": "neoforge:separate_transforms", "gui_light": "front", "textures": {"particle": "primordia:item/tribe_tools"}, "base": {**solid, "display": held},
               "perspectives": {"gui": {"parent": "minecraft:item/generated", "textures": {"layer0": flat}}}, "display": held}
        json.dump(out, open(os.path.join(d, f"{name}.json"), "w"), indent=1)


if __name__ == "__main__":
    main()
