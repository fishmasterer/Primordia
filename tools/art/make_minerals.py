"""The planets' minerals (docs/minerals.md): every texture, model, blockstate, loot table, recipe, tag and recipe unlock of
the eight, so a change to one is a change to all.

Usage: python3 tools/art/make_minerals.py [preview.png]   (from the repository root; a preview draws them all)

Ids are those of core/galaxy/PlanetMinerals.Mineral.
"""
import json
import os
import random
import sys

from PIL import Image, ImageDraw

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources")
A, D = os.path.join(RES, "assets", "primordia"), os.path.join(RES, "data")


def rgb(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


# id: the mineral from dark to light, then the rock it sits in from dark to light
MINERALS = {
    "moonpearl": ("8A86A8 B9B6D0 E2E0F0 FFFFFF", "37363F 47464F 595863"),
    "cinderite": ("8E2A12 D9541E FF9A3C FFE59A", "231C1D 322829 443738"),
    "sunstone": ("A8631A E09A2A FFCB55 FFF3B8", "5B4630 735A3D 8D714E"),
    "tidestone": ("116A73 1FA39F 58DCC6 D3FFF0", "24363C 324950 435F66"),
    "carnelite": ("7A1F2B B5363B E8675A FFC2A4", "4B2C22 633B2D 7E4E3B"),
    "mossjade": ("22613A 3D9A53 7ED07A DCFFC0", "2F352B 414A3B 566150"),
    "rimeglass": ("4A86B8 7FBCE4 BCE6FA FFFFFF", "3B4A5C 4F6175 687D92"),
    "violite": ("51309A 8450D8 B98BFA F0DEFF", "2C2536 3C334A 504560"),
}
GEAR = {  # tier II of each piece: the two minerals it takes, so that it takes two kinds of planet
    "shield_band": ("cinderite", "rimeglass"), "jump_pack": ("moonpearl", "carnelite"), "glider": ("sunstone", "violite"),
    "striders": ("carnelite", "sunstone"), "mender": ("mossjade", "tidestone"), "pack_caller": ("violite", "mossjade"),
}
TIER_ONE = {  # what goes with six of any mineral
    "shield_band": ("minecraft:iron_ingot", "minecraft:shield"), "jump_pack": ("minecraft:iron_ingot", "minecraft:piston"), "glider": ("minecraft:leather", "minecraft:phantom_membrane"),
    "striders": ("minecraft:leather", "minecraft:sugar"), "mender": ("minecraft:gold_ingot", "minecraft:golden_apple"), "pack_caller": ("minecraft:gold_ingot", "minecraft:goat_horn"),
}


def ramps(m):
    return [[rgb(c) for c in half.split()] for half in MINERALS[m]]


def seam(m):
    """Rock with veins of crystal lying across it, edged dark."""
    gem, rock = ramps(m)
    r = random.Random("seam " + m)
    big = [[r.random() for _ in range(8)] for _ in range(8)]
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            v = big[y // 2][x // 3] * .7 + r.random() * .3
            img.putpixel((x, y), rock[0 if v < .3 else 1 if v < .72 else 2])
    crystals = [(3, 3, 4, 3), (10, 2, 3, 4), (6, 7, 5, 4), (12, 9, 3, 3), (2, 11, 4, 3), (9, 13, 4, 2)]
    for x0, y0, w, h in crystals:
        w, h = w + r.randint(0, 1), h + r.randint(0, 1)
        cells = [(x, y) for x in range(w) for y in range(h) if (x, y) not in ((0, 0), (w - 1, h - 1)) or r.random() < .3]
        for x, y in cells: img.putpixel(((x0 + x + 1) % 16, (y0 + y + 1) % 16), tuple(c * 2 // 3 for c in rock[0]))
        for x, y in cells:
            s = (x - y) + (w - h) / 2
            img.putpixel(((x0 + x) % 16, (y0 + y) % 16), gem[3 if x + y == 1 else 2 if y < h / 2 and s >= -1 else 1 if y < h - 1 else 0])
    return img


def block(m):
    """One polished stone with a bevelled edge and an eight-sided inlay."""
    gem, _ = ramps(m)
    r = random.Random("block " + m)
    img = Image.new("RGB", (16, 16))
    base, dark, light = mix(gem[1], gem[0], .35), gem[0], gem[2]
    for y in range(16):
        for x in range(16):
            c = mix(base, light, .12 * (r.random() < .25))
            if x == 0 or y == 0: c = mix(base, light, .55)
            if x == 15 or y == 15: c = mix(dark, (0, 0, 0), .25)
            edge = max(abs(x - 7.5), abs(y - 7.5), (abs(x - 7.5) + abs(y - 7.5)) * .72)
            if 4.6 < edge <= 5.6: c = mix(dark, (0, 0, 0), .1) if x + y < 15 else mix(base, light, .4)
            if edge <= 4.6: c = gem[2] if x + y < 12 else gem[1] if x + y < 19 else mix(gem[1], gem[0], .5)
            if edge <= 4.6 and x + y in (10, 11) and abs(x - y) < 5: c = gem[3]
            img.putpixel((x, y), c)
    return img


def bricks(m):
    gem, _ = ramps(m)
    r = random.Random("bricks " + m)
    img = Image.new("RGB", (16, 16))
    tone = {}
    for y in range(16):
        for x in range(16):
            row = y // 4
            bx = (x + (4 if row % 2 else 0)) % 16
            k = tone.setdefault((row, bx // 8), r.random())
            c = mix(mix(gem[1], gem[0], .5), gem[2], .3 * k)
            c = mix(c, gem[0], .18 * r.random())
            if y % 4 == 0: c = mix(c, gem[2], .35)
            if y % 4 == 3 or bx % 8 == 7: c = mix(gem[0], (0, 0, 0), .45)
            img.putpixel((x, y), c)
    return img


def lamp(m):
    gem, _ = ramps(m)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            edge = max(abs(x - 7.5), abs(y - 7.5))
            glow = min(1, ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** .5 / 8)
            c = mix(gem[3], gem[2], glow) if glow < .55 else mix(gem[2], gem[1], (glow - .55) * 1.2)
            if x in (7, 8) and edge > 3 or y in (7, 8) and edge > 3: c = mix(gem[1], gem[0], .5)
            if edge > 6: c = mix(gem[0], (0, 0, 0), .35 if x + y > 15 else .1)
            if edge > 7 and (x + y) % 15 == 0: c = gem[1]
            img.putpixel((x, y), c)
    return img


PIECE = ["................", "................", ".......oo.......", "......o13o......", ".....o1132o.....", ".....o1122o.oo..", "..oo.o1122oo13o.", ".o13oo1122o1132o",
         ".o112o1122o1122o", ".o112oo122o112o.", "..o112o122o12o..", "..o1122o1o122o..", "...o122ooo22o...", "....oo2222oo....", "......oooo......", "................"]


def piece(m):
    gem, _ = ramps(m)
    key = {"3": gem[3], "1": gem[2], "2": gem[1], "o": mix(gem[0], (0, 0, 0), .45)}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(PIECE):
        for x, c in enumerate(row):
            if c != ".": img.putpixel((x, y), key[c] + (255,))
    return img


def mix(a, b, k):
    return tuple(int(round(p + (q - p) * k)) for p, q in zip(a, b))


def write(root, path, data):
    path = os.path.join(root, *path.split("/")) + ".json"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=1)
        f.write("\n")


def drops(entry, more=()):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [entry], **dict(more)}]}


def looks(m):
    P = "primordia:block/"
    for suffix in ("seam", "block", "bricks", "lamp"):
        n = m + "_" + suffix
        write(A, "models/block/" + n, {"parent": "minecraft:block/cube_all", "textures": {"all": P + n}})
        write(A, "models/item/" + n, {"parent": P + n})
        # A seam and the block are turned about, so a wall of them doesn't show one picture over and over.
        write(A, "blockstates/" + n, {"variants": {"": [{"model": P + n, "y": y} for y in (0, 90, 180, 270)] if suffix == "seam" else {"model": P + n}}})
    b = m + "_brick_"
    faces = {k: P + m + "_bricks" for k in ("bottom", "top", "side")}
    for name, parent in ((b + "stairs", "stairs"), (b + "stairs_inner", "inner_stairs"), (b + "stairs_outer", "outer_stairs"), (b + "slab", "slab"), (b + "slab_top", "slab_top")):
        write(A, "models/block/" + name, {"parent": "minecraft:block/" + parent, "textures": faces})
    for n in ("stairs", "slab"): write(A, "models/item/" + b + n, {"parent": P + b + n})
    write(A, "blockstates/" + b + "slab", {"variants": {"type=bottom": {"model": P + b + "slab"}, "type=double": {"model": P + m + "_bricks"}, "type=top": {"model": P + b + "slab_top"}}})
    turns = {}
    for facing, deg in (("east", 0), ("south", 90), ("west", 180), ("north", 270)):
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                y = deg
                if shape.endswith("left") and half == "bottom": y += 270
                if shape.endswith("right") and half == "top": y += 90
                v = {"model": P + b + "stairs" + ("" if shape == "straight" else "_" + shape.split("_")[0])}
                if half == "top": v["x"] = 180
                if y % 360: v["y"] = y % 360
                if len(v) > 1: v["uvlock"] = True
                turns["facing=%s,half=%s,shape=%s" % (facing, half, shape)] = v
    write(A, "blockstates/" + b + "stairs", {"variants": turns})
    write(A, "models/item/" + m, {"parent": "minecraft:item/generated", "textures": {"layer0": "primordia:item/" + m}})


def rules(m):
    P = "primordia:"
    # The seam: itself with silk touch, else one to three pieces and more with fortune.
    silk = {"condition": "minecraft:match_tool", "predicate": {"predicates": {"minecraft:enchantments": [{"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}
    write(D, "primordia/loot_table/blocks/" + m + "_seam", drops({"type": "minecraft:alternatives", "children": [
        {"type": "minecraft:item", "name": P + m + "_seam", "conditions": [silk]},
        {"type": "minecraft:item", "name": P + m, "functions": [
            {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 1, "max": 2}},
            {"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"},
            {"function": "minecraft:explosion_decay"}]}]}))
    alive = (("conditions", [{"condition": "minecraft:survives_explosion"}]),)
    for n in ("block", "bricks", "brick_stairs", "lamp"): write(D, "primordia/loot_table/blocks/" + m + "_" + n, drops({"type": "minecraft:item", "name": P + m + "_" + n}, alive))
    slab = P + m + "_brick_slab"
    write(D, "primordia/loot_table/blocks/" + m + "_brick_slab", drops({"type": "minecraft:item", "name": slab, "functions": [
        {"function": "minecraft:set_count", "count": 2, "add": False, "conditions": [{"condition": "minecraft:block_state_property", "block": slab, "properties": {"type": "double"}}]},
        {"function": "minecraft:explosion_decay"}]}))
    shaped = lambda pattern, key, n, count: {"type": "minecraft:crafting_shaped", "category": "building", "group": n, "pattern": pattern, "key": key, "result": {"id": P + m + "_" + n, "count": count}}
    made = {
        "block": shaped(["SSS", "SMS", "SSS"], {"S": {"tag": "minecraft:stone_crafting_materials"}, "M": {"item": P + m}}, "block", 8),
        "bricks": shaped(["BB", "BB"], {"B": {"item": P + m + "_block"}}, "bricks", 4),
        "brick_stairs": shaped(["B  ", "BB ", "BBB"], {"B": {"item": P + m + "_bricks"}}, "brick_stairs", 4),
        "brick_slab": shaped(["BBB"], {"B": {"item": P + m + "_bricks"}}, "brick_slab", 6),
        "lamp": shaped([" M ", "MTM", " M "], {"M": {"item": P + m}, "T": {"item": "minecraft:torch"}}, "lamp", 4),
    }
    for n, source, count in (("bricks", "block", 1), ("brick_stairs", "block", 1), ("brick_slab", "block", 2), ("brick_stairs", "bricks", 1), ("brick_slab", "bricks", 2)):
        made[n + "_from_" + source + "_cut"] = {"type": "minecraft:stonecutting", "ingredient": {"item": P + m + "_" + source}, "result": {"id": P + m + "_" + n, "count": count}}
    for n, r in made.items(): write(D, "primordia/recipe/" + m + "_" + n, r)
    unlock({"items": P + m}, [m + "_" + n for n in made])


def unlock(item, recipes):
    """One unlock to a recipe, where the game's recipe book looks for the mod's (LoopGameTests.recipesUnlockInTheRecipeBook)."""
    for r in recipes:
        write(D, "primordia/advancement/recipes/misc/" + r, {"parent": "minecraft:recipes/root", "criteria": {
            "has_it": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [item]}},
            "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": "primordia:" + r}}},
            "requirements": [["has_it", "has_the_recipe"]], "rewards": {"recipes": ["primordia:" + r]}})


def gear():
    # A tier is written as text: read as JSON the number would be a byte, and no recipe would match the item's int.
    tier = lambda t: {"minecraft:custom_data": "{Tier:%d}" % t}
    for g, (a, b) in TIER_ONE.items():
        write(D, "primordia/recipe/gear_%s_1" % g, {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": ["MMM", "ACA", "MMM"],
              "key": {"M": {"tag": "primordia:minerals"}, "A": {"item": a}, "C": {"item": b}}, "result": {"id": "primordia:gear_" + g, "count": 1, "components": tier(1)}})
    for g, (a, b) in GEAR.items():
        write(D, "primordia/recipe/gear_%s_2" % g, {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": ["AAA", "DGD", "BBB"],
              "key": {"A": {"item": "primordia:" + a}, "B": {"item": "primordia:" + b}, "D": {"item": "minecraft:diamond"},
                      "G": {"type": "neoforge:components", "items": "primordia:gear_" + g, "components": tier(1), "strict": False}},
              "result": {"id": "primordia:gear_" + g, "count": 1, "components": tier(2)}})
    unlock({"items": "#primordia:minerals"}, ["gear_%s_%d" % (g, t) for g in GEAR for t in (1, 2)])


def tags():
    P = "primordia:"
    seams = [P + m + "_seam" for m in MINERALS]
    built = [P + m + "_" + n for m in MINERALS for n in ("block", "bricks", "brick_stairs", "brick_slab")]
    each = lambda n: {"values": [P + m + n for m in MINERALS]}
    write(D, "primordia/tags/item/minerals", each(""))
    write(D, "primordia/tags/block/mineral_seams", each("_seam"))
    write(D, "minecraft/tags/block/stairs", each("_brick_stairs"))
    write(D, "minecraft/tags/item/stairs", each("_brick_stairs"))
    write(D, "minecraft/tags/block/slabs", each("_brick_slab"))
    write(D, "minecraft/tags/item/slabs", each("_brick_slab"))
    for path, mine in (("minecraft/tags/block/mineable/pickaxe", seams + built), ("minecraft/tags/block/needs_stone_tool", seams)):
        with open(os.path.join(D, *path.split("/")) + ".json") as f: old = json.load(f)
        old["values"] = [v for v in old["values"] if v not in mine] + mine
        write(D, path, old)


def main():
    pics = {}
    for m in MINERALS:
        pics[m] = {"seam": seam(m), "block": block(m), "bricks": bricks(m), "lamp": lamp(m)}
        for n, img in pics[m].items(): img.save(os.path.join(A, "textures", "block", m + "_" + n + ".png"))
        pics[m]["piece"] = piece(m)
        pics[m]["piece"].save(os.path.join(A, "textures", "item", m + ".png"))
        looks(m)
        rules(m)
    gear()
    tags()
    if len(sys.argv) > 1: preview(pics, sys.argv[1])


def preview(pics, path):
    from make_small_finds import draw
    from PIL import ImageFont
    f = lambda n: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", n)
    S, left = 150, 210
    heads = ["In the rock", "Piece", "Block", "Bricks", "Lamp"]
    where = ["cratered moons", "volcano worlds", "dune seas", "archipelagos", "mesa badlands", "sinkhole karst", "broken ice", "strange highlands"]
    sheet = Image.new("RGB", (left + S * 5, 40 + S * 8), (38, 50, 52))
    d = ImageDraw.Draw(sheet)
    for i, h in enumerate(heads): d.text((left + S * i + S // 2, 22), h, font=f(16), fill=(200, 215, 210), anchor="mm")
    for j, m in enumerate(MINERALS):
        y = 40 + S * j
        d.text((20, y + S // 2 - 12), m.capitalize(), font=f(20), fill=(255, 232, 170), anchor="lm")
        d.text((20, y + S // 2 + 14), where[j], font=f(14), fill=(200, 215, 210), anchor="lm")
        for i, n in enumerate(("seam", "piece", "block", "bricks", "lamp")):
            if n == "piece": pic = pics[m][n].resize((96, 96), 0)
            else: pic = draw([("glow" if n == "lamp" else "x", (0, 0, 0), (16, 16, 16), None)], {"x": pics[m][n], "glow": pics[m][n]}, S)
            sheet.paste(pic, (left + S * i + (S - pic.width) // 2, y + (S - pic.height) // 2), pic)
    sheet.save(path)


if __name__ == "__main__":
    main()
