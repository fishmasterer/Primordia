"""The add-ons of a ship's rooms (AddOn.java): their models, in the colours of the Galley's dishes, and all that goes with a block. python3 tools/art/make_addons.py"""
import json, os
import make_meals as m
from make_meals import box

DATA = os.path.join(m.ASSETS, "..", "..", "data", "primordia")
# What each is made of: the rows, what the letters stand for, and what a player finds first of it.
SPICES = {"tag": "primordia:spices"}
MADE = {
    "spice_rack": (["PPP", "SSS", "PPP"], {"P": {"tag": "minecraft:planks"}, "S": SPICES}, "#primordia:spices", "axe"),
    "cold_box": (["IFI", "FCF", "IFI"], {"I": {"item": "minecraft:iron_ingot"}, "F": {"item": "primordia:frostclove"}, "C": {"item": "minecraft:chest"}}, "primordia:frostclove", "pickaxe"),
    "stock_pot": (["C C", "CEC", "CCC"], {"C": {"item": "minecraft:copper_ingot"}, "E": {"item": "primordia:emberpepper"}}, "primordia:emberpepper", "pickaxe"),
}


def rack():
    """A frame with three boards, and jars on them. Its front is to the north, as every block's here is."""
    out = [box(1, 0, 4, 2.4, 15, 12, "WOOD_DARK"), box(13.6, 0, 4, 15, 15, 12, "WOOD_DARK"), box(2.4, 0.6, 11, 13.6, 14.4, 12, "WOOD")]
    out += [box(2.4, y, 4.4, 13.6, y + 1, 11, "BOARD") for y in (0.4, 5.2, 10)]
    out += [box(2.4, y + 1.9, 4.2, 13.6, y + 2.6, 4.8, "WOOD_DARK") for y in (0.4, 5.2, 10)]
    fills = ("BERRY", "GLOW", "HERB", "FISH", "ICE", "MELON_PALE", "TEA", "KELP_LIGHT", "RICE")
    for row, y in enumerate((1.4, 6.2, 11)):
        for i, x in enumerate((3, 6.6, 10.2)):
            tall = 3 - 0.4 * ((row + i) % 2)
            out += [box(x, y, 6, x + 2.8, y + tall - 0.7, 8.8, fills[row * 3 + i]), box(x + 0.3, y + tall - 0.7, 6.3, x + 2.5, y + tall, 8.5, "CRUST")]
    return out


def cold():
    out = [box(1, 1, 2, 15, 11, 14, "STONE"), box(1.6, 0, 2.6, 4, 1, 5, "SEED"), box(12, 0, 2.6, 14.4, 1, 5, "SEED"), box(1.6, 0, 11, 4, 1, 13.4, "SEED"), box(12, 0, 11, 14.4, 1, 13.4, "SEED"),
           box(0.8, 11, 1.8, 15.2, 14, 14.2, "RICE"), box(3, 3, 1.6, 13, 9, 2.2, "STONE"), box(6.6, 10, 1.2, 9.4, 12.4, 2, "SEED")]
    # Frost that hangs from the lid, and a flake on the door.
    out += [box(x, 11 - d, 1.7, x + 1.2, 11.2, 2.2, "RICE") for x, d in ((1.6, 1.6), (3.8, 0.9), (11, 1.2), (13, 2))]
    return out + [box(7.7, 3.6, 1.3, 8.3, 8.4, 1.7, "ICE", 9), box(5.6, 5.7, 1.3, 10.4, 6.3, 1.7, "ICE", 9), box(7.7, 3.8, 1.35, 8.3, 8.2, 1.7, "ICE", 9, ("z", 45)), box(7.7, 3.8, 1.35, 8.3, 8.2, 1.7, "ICE", 9, ("z", -45)), box(4.4, 14, 4.4, 11.6, 14.5, 11.6, "ICE")]


def pot():
    out = [box(4, 0, 4, 12, 1, 12, "CLAY"), box(3, 1, 3, 13, 9, 13, "CLAY_LIGHT"), box(2.4, 1.6, 4.4, 13.6, 8.4, 11.6, "CLAY_LIGHT"), box(4.4, 1.6, 2.4, 11.6, 8.4, 13.6, "CLAY_LIGHT"),
           box(2.6, 8.6, 2.6, 13.4, 9.6, 13.4, "CLAY"), box(3.6, 9.4, 3.6, 12.4, 9.8, 12.4, "BROTH", 5)]
    out += [box(x, 6, 6.4, x + 1.2, 7.2, 9.6, "SEED") for x in (0.8, 14)]
    out += [box(1.4, 6, 6.4, 2.6, 7, 7.2, "SEED"), box(1.4, 6, 8.8, 2.6, 7, 9.6, "SEED"), box(13.4, 6, 6.4, 14.6, 7, 7.2, "SEED"), box(13.4, 6, 8.8, 14.6, 7, 9.6, "SEED")]
    # A ladle in it, a carrot and some green.
    return out + [box(9.6, 9, 9, 10.6, 15.6, 10, "STONE", turn=("z", -22.5)), box(5, 9.6, 5, 7, 10.6, 7, "FISH", turn=("y", 22.5)), box(8, 9.6, 5.4, 9.2, 10.2, 6.6, "HERB"), box(5.4, 9.6, 9, 6.6, 10.2, 10.2, "HERB")]


def save(path, what):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(what, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    for name, parts in dict(spice_rack=rack(), cold_box=cold(), stock_pot=pot()).items():
        for e in parts:
            for f in e["faces"].values(): f.pop("tintindex", None)
        rows, key, first, tool = MADE[name]
        block = "primordia:block/" + name
        save(os.path.join(m.ASSETS, "models/block", name + ".json"), {"parent": "minecraft:block/block", "textures": {"kit": "primordia:block/meal_kit", "particle": "primordia:block/meal_kit"}, "elements": parts})
        save(os.path.join(m.ASSETS, "models/item", name + ".json"), {"parent": block})
        save(os.path.join(m.ASSETS, "blockstates", name + ".json"), {"variants": {"facing=" + d: {"model": block, **({"y": y} if y else {})} for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
        save(os.path.join(DATA, "loot_table/blocks", name + ".json"), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "primordia:" + name}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        save(os.path.join(DATA, "recipe", name + ".json"), {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": rows, "key": key, "result": {"id": "primordia:" + name, "count": 1}})
        save(os.path.join(DATA, "advancement/recipes/misc", name + ".json"), {"parent": "minecraft:recipes/root", "criteria": {
            "has_it": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": first}]}},
            "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": "primordia:" + name}}},
            "requirements": [["has_it", "has_the_recipe"]], "rewards": {"recipes": ["primordia:" + name]}})
        tag = os.path.join(DATA, "..", "minecraft/tags/block/mineable", tool + ".json")
        t = json.load(open(tag))
        if "primordia:" + name not in t["values"]:
            t["values"].append("primordia:" + name)
            save(tag, t)
    save(os.path.join(DATA, "tags/item/spices.json"), {"values": ["primordia:" + s for s in ("moonsalt", "brinepearl", "emberpepper", "frostclove", "glowmace", "skyanise", "dustroot")]})
