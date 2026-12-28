"""The add-ons of a ship's rooms (AddOn.java): their models, in the colours of the Galley's dishes, and all that goes with a block. python3 tools/art/make_addons.py"""
import json, os
import make_meals as m
from make_meals import box

DATA = os.path.join(m.ASSETS, "..", "..", "data", "primordia")
# What each is made of: the rows, what the letters stand for, and what a player finds first of it.
IRON = {"item": "minecraft:iron_ingot"}
SPICES = {"tag": "primordia:spices"}
MADE = {
    "spice_rack": (["PPP", "SSS", "PPP"], {"P": {"tag": "minecraft:planks"}, "S": SPICES}, "#primordia:spices", "axe"),
    "cold_box": (["IFI", "FCF", "IFI"], {"I": {"item": "minecraft:iron_ingot"}, "F": {"item": "primordia:frostclove"}, "C": {"item": "minecraft:chest"}}, "primordia:frostclove", "pickaxe"),
    "stock_pot": (["C C", "CEC", "CCC"], {"C": {"item": "minecraft:copper_ingot"}, "E": {"item": "primordia:emberpepper"}}, "primordia:emberpepper", "pickaxe"),
    "mender": (["IDI", "RMR", "ICI"], {"I": IRON, "D": {"item": "minecraft:redstone_lamp"}, "R": {"item": "minecraft:redstone"}, "M": {"item": "primordia:moonpearl"}, "C": {"item": "minecraft:copper_block"}}, "primordia:moonpearl", "pickaxe"),
    "parts_bin": (["ICI", "IBI", "ICI"], {"I": IRON, "C": {"item": "primordia:carnelite"}, "B": {"item": "minecraft:barrel"}}, "primordia:carnelite", "pickaxe"),
    "welding_arm": (["CC ", "C E", "III"], {"C": {"item": "minecraft:copper_ingot"}, "E": {"item": "primordia:cinderite"}, "I": IRON}, "primordia:cinderite", "pickaxe"),
    "coolant_tank": (["IGI", "GRG", "IGI"], {"I": IRON, "G": {"item": "minecraft:glass"}, "R": {"item": "primordia:rimeglass"}}, "primordia:rimeglass", "pickaxe"),
    "fuse_box": (["IPI", "RCR", "IPI"], {"I": IRON, "P": {"item": "minecraft:copper_ingot"}, "R": {"item": "minecraft:redstone"}, "C": {"item": "primordia:carnelite"}}, "primordia:carnelite", "pickaxe"),
    "flywheel": (["IVI", "VPV", "IVI"], {"I": IRON, "V": {"item": "primordia:violite"}, "P": {"item": "minecraft:copper_block"}}, "primordia:violite", "pickaxe"),
    "healing_lamp": (["ISI", " G ", " I "], {"I": IRON, "S": {"item": "primordia:sunstone"}, "G": {"item": "minecraft:gold_ingot"}}, "primordia:sunstone", "pickaxe"),
    "herb_cabinet": (["PMP", "BHB", "PMP"], {"P": {"tag": "minecraft:planks"}, "M": {"item": "primordia:mossjade"}, "B": {"item": "minecraft:glass_bottle"}, "H": {"item": "minecraft:chest"}}, "primordia:mossjade", "axe"),
    "tide_cradle": (["TWT", "TCT", "III"], {"T": {"item": "primordia:tidestone"}, "W": {"tag": "minecraft:wool"}, "C": {"item": "minecraft:cauldron"}, "I": IRON}, "primordia:tidestone", "pickaxe"),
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


def feet(x0, z0, x1, z1, h, colour="STEEL_DARK"):
    return [box(x, 0, z, x + 2, h, z + 2, colour) for x in (x0, x1 - 2) for z in (z0, z1 - 2)]


def weld():
    """An arm on a round foot, bent over a glowing seam in a plate."""
    out = [box(3, 0, 7, 13, 2, 15, "STEEL_DARK"), box(4, 2, 8, 12, 3, 14, "HAZARD"), box(6, 3, 9, 10, 6, 13, "STEEL"), box(6.8, 5, 9.8, 9.2, 13.4, 12.2, "HAZARD"), box(6, 12, 9, 10, 15.4, 13, "STEEL_DARK")]
    out += [box(7, 12.6, 3, 9, 14.6, 10, "HAZARD"), box(6.4, 12, 1.6, 9.6, 15, 4.6, "STEEL_DARK"), box(7.2, 7.6, 2.2, 8.8, 12, 3.8, "STEEL"), box(7.6, 5.4, 2.6, 8.4, 7.6, 3.4, "CINDER", 15)]
    out += [box(9.4, 6, 10.6, 10.2, 13, 11.4, "RED")]
    return out + [box(2, 0, 0.6, 14, 1, 6, "STEEL"), box(3, 1, 2.6, 13, 1.3, 3.4, "CINDER", 15), box(7, 1.2, 2, 9, 2.2, 4, "GLOW_HOT", 15)]


def parts():
    """Two rows of open trays, leaning out, with nuts, plates and carnelite in them."""
    out = [box(1, 0, 10, 15, 15, 12, "STEEL"), box(1, 0, 4, 2, 15, 10, "STEEL_DARK"), box(14, 0, 4, 15, 15, 10, "STEEL_DARK"), box(1, 14.4, 4, 15, 15.4, 12, "STEEL_DARK")]
    fill = (("STONE", "CARNELITE", "BRASS"), ("BRASS", "STONE", "STEEL"), ("CARNELITE", "STEEL", "STONE"))
    for row, y in enumerate((0.6, 5.2, 9.8)):
        out.append(box(2, y, 4, 14, y + 0.6, 10, "STEEL_DARK"))
        for i, x in enumerate((2.3, 6.2, 10.1)):
            tray = "RED" if (row + i) % 2 else "TIDESTONE"
            out += [box(x, y + 0.6, 3.6, x + 3.6, y + 2.4, 4.2, tray), box(x, y + 0.6, 4.2, x + 0.4, y + 2.2, 10, tray), box(x + 3.2, y + 0.6, 4.2, x + 3.6, y + 2.2, 10, tray),
                    box(x + 0.4, y + 0.6, 4.2, x + 3.2, y + 1.7, 10, fill[row][i]), box(x + 0.8, y + 1.7, 5, x + 1.9, y + 2.7, 6.1, fill[row][i], turn=("y", 22.5)), box(x + 1.8, y + 1.7, 6.6, x + 3, y + 2.5, 7.8, fill[row][(i + 1) % 3], turn=("y", 45))]
    return out


def mender():
    """A little round machine asleep on its charging plate, one eye open."""
    out = [box(2, 0, 3, 14, 1.2, 14, "STEEL_DARK"), box(3, 1.2, 4, 13, 1.6, 13, "WATER", 12), box(5, 1.6, 12, 11, 10, 14, "STEEL")]
    out += [box(4, 3, 4, 12, 9.4, 11.6, "WHITE"), box(4.8, 2.4, 4.8, 11.2, 10.2, 10.8, "WHITE"), box(3.4, 4.4, 5.2, 12.6, 8.4, 10.4, "HAZARD"), box(5.6, 5, 3.2, 10.4, 8.6, 4.2, "SEED"), box(6.4, 5.8, 2.8, 8.6, 8, 3.4, "MOONPEARL", 15), box(9.2, 6.4, 3, 9.9, 7.1, 3.4, "RED", 12)]
    out += [box(1.8, 4.6, 5.6, 3.4, 6.2, 7.2, "STEEL"), box(2, 2.4, 4.2, 3.2, 5, 5.8, "STEEL_DARK"), box(12.6, 4.6, 5.6, 14.2, 6.2, 7.2, "STEEL"), box(12.8, 2.4, 4.2, 14, 5, 5.8, "STEEL_DARK")]
    return out + [box(7.6, 10.2, 7.4, 8.4, 13, 8.2, "STEEL"), box(7.2, 12.8, 7, 8.8, 14.2, 8.6, "MOONPEARL", 15)]


def coolant():
    """A glass column of cold light between two metal caps, with a pipe up its back."""
    out = feet(3, 3, 13, 13, 1) + [box(2.4, 1, 2.4, 13.6, 3.4, 13.6, "STEEL"), box(3.4, 12.6, 3.4, 12.6, 14.6, 12.6, "STEEL"), box(5, 14.6, 5, 11, 15.6, 11, "STEEL_DARK"), box(4.4, 3.4, 4.4, 11.6, 12.6, 11.6, "RIMEGLASS", 13)]
    out += [box(x, 3.4, z, x + 1, 12.6, z + 1, "STEEL_DARK") for x in (3.8, 11.2) for z in (3.8, 11.2)] + [box(3.7, 7.4, 3.7, 12.3, 8.4, 12.3, "STEEL")]
    out += [box(5.4, 4.4, 4.2, 6.4, 5.4, 4.5, "WHITE", 15), box(8.6, 5.6, 4.2, 9.4, 6.4, 4.5, "WHITE", 15), box(6.8, 9.4, 4.2, 8, 10.6, 4.5, "WHITE", 15), box(9.6, 11, 4.2, 10.4, 11.8, 4.5, "WHITE", 15)]
    return out + [box(7, 2, 13.4, 9, 13.6, 15, "BRASS"), box(7, 12, 11.6, 9, 14, 15, "BRASS"), box(6.4, 1.6, 1.8, 9.6, 2.9, 2.5, "RIMEGLASS", 12)]


def fuses():
    """An open box of fuses, each lit, with its door hung to one side."""
    out = [box(2, 0, 9, 14, 15, 13, "STEEL"), box(3, 1, 8.6, 13, 14, 9.2, "SEED"), box(2, 0, 8, 14, 1, 9, "STEEL_DARK"), box(2, 14, 8, 14, 15, 9, "STEEL_DARK"), box(2, 1, 8, 3, 14, 9, "STEEL_DARK"), box(13, 1, 8, 14, 14, 9, "STEEL_DARK"), box(13.2, 0.4, 2.6, 14.2, 14.6, 8, "HAZARD")]
    for row, y in enumerate((8.4, 3)):
        for i, x in enumerate((3.8, 6.2, 8.6, 11)):
            hot = "SUNSTONE" if (row, i) != (1, 2) else "CARNELITE"
            out += [box(x, y + 0.8, 7.4, x + 1.4, y + 3.4, 8.8, hot, 13), box(x - 0.1, y, 7.2, x + 1.5, y + 0.9, 8.8, "BRASS"), box(x - 0.1, y + 3.3, 7.2, x + 1.5, y + 4.2, 8.8, "BRASS")]
    return out + [box(4, 1.4, 8, 12, 2.2, 8.8, "RED"), box(12.9, 6, 4, 13.3, 9, 6.4, "RED")]


def flywheel():
    """A heavy wheel on its axle, its face to the room, with violite in its rim and a stand behind and before it."""
    out = [box(1.6, 0, 3, 14.4, 1.4, 14, "STEEL_DARK"), box(6, 1.4, 11.6, 10, 10, 13.6, "STEEL"), box(6.8, 1.4, 3.4, 9.2, 9.6, 4.8, "STEEL")]
    # Three boxes, one over the other, make its eight sides.
    out += [box(1, 5, 5.6, 15, 11.4, 11, "STEEL"), box(4.8, 1.6, 5.6, 11.2, 15, 11, "STEEL"), box(2.8, 3.2, 5.62, 13.2, 13.4, 10.98, "STEEL")]
    out += [box(3.4, 5.8, 5.2, 12.6, 10.6, 5.8, "SEED"), box(5.6, 3.8, 5.2, 10.4, 12.8, 5.8, "SEED"), box(4.4, 4.8, 5.21, 11.6, 11.8, 5.8, "SEED")]
    out += [box(7.4, 3.4, 4.9, 8.6, 13.2, 5.5, "BRASS"), box(3.1, 7.7, 4.9, 12.9, 8.9, 5.5, "BRASS"), box(6.4, 6.7, 3, 9.6, 9.9, 5.4, "BRASS"), box(7.2, 7.5, 2.6, 8.8, 9.1, 3.2, "VIOLITE", 14)]
    out += [box(6.8, 13.4, 5.1, 9.2, 14.6, 5.8, "VIOLITE", 14), box(6.8, 2, 5.1, 9.2, 3.2, 5.8, "VIOLITE", 14), box(1.4, 7.1, 5.1, 2.6, 9.5, 5.8, "VIOLITE", 14), box(13.4, 7.1, 5.1, 14.6, 9.5, 5.8, "VIOLITE", 14)]
    return out


def lamp():
    """A tall lamp whose wide head, lit with sunstone, leans over whoever is to be mended."""
    out = [box(4, 0, 6, 12, 1.4, 14, "WHITE"), box(5, 1.4, 7, 11, 2, 13, "MOSSJADE"), box(7.2, 1.4, 9.4, 8.8, 13, 11, "STEEL"), box(6.8, 12, 8.8, 9.2, 14.6, 11.4, "STEEL_DARK"), box(7.2, 12.6, 5, 8.8, 14.2, 9, "STEEL")]
    return out + [box(2.4, 12.4, 1.4, 13.6, 14.6, 8.6, "WHITE"), box(4, 14.6, 2.6, 12, 15.4, 7.4, "WHITE"), box(3.2, 11.9, 2.2, 12.8, 12.5, 7.8, "SUNSTONE", 15), box(2.9, 13, 1.1, 13.1, 13.8, 1.5, "SUNSTONE", 13), box(9, 5, 9, 11, 6, 11.4, "STEEL_DARK"), box(9.6, 6, 9.6, 10.6, 7, 10.8, "MOSSJADE", 10)]


def herbs():
    """A white cabinet with bottles and herbs on its shelves and a green cross over them."""
    out = [box(1.6, 0, 5, 14.4, 1.4, 13, "STEEL"), box(1.6, 1.4, 11.6, 14.4, 15, 13, "WHITE"), box(1.6, 1.4, 5, 2.8, 15, 11.6, "WHITE"), box(13.2, 1.4, 5, 14.4, 15, 11.6, "WHITE"), box(1.6, 14.2, 5, 14.4, 15.4, 13, "WHITE"), box(2.8, 1.4, 5.4, 13.2, 1.8, 11.6, "RICE"), box(2.8, 6, 5.4, 13.2, 6.8, 11.6, "WHITE")]
    out += [box(2.8, 11, 5, 13.2, 14.2, 6, "WHITE"), box(7.5, 11.2, 4.6, 8.5, 14, 5.2, "MOSSJADE", 13), box(6.6, 12.1, 4.62, 9.4, 13.1, 5.2, "MOSSJADE", 13)]
    for x, y, c in ((3.4, 1.8, "TEA"), (6.2, 1.8, "TIDESTONE"), (10.6, 1.8, "VIOLITE"), (3.6, 6.8, "MOSSJADE"), (8.4, 6.8, "BERRY")):
        out += [box(x, y, 6.6, x + 2, y + 2.2, 8.6, c, 6), box(x + 0.6, y + 2.2, 7.2, x + 1.4, y + 3, 8, "CRUST")]
    out += [box(x, 6.8, 6.8, x + 2, 7.8, 8.8, "CLAY") for x in (11,)] + [box(11.2, 7.8, 7, 12.8, 10.2, 8.6, "HERB", turn=("y", 22.5)), box(6, 6.8, 7, 7.8, 8, 8.8, "RICE")]
    return out + [box(8.6, 1.8, 6.8, 10, 3.6, 8.6, "HERB", turn=("y", 22.5))]


def cradle():
    """A round tub of warm sea light, with a soft rim and a mobile of shells over it."""
    out = feet(3, 3, 13, 13, 1.4) + [box(1.6, 1.4, 3.4, 14.4, 6, 12.6, "TIDESTONE"), box(3.4, 1.4, 1.6, 12.6, 6, 14.4, "TIDESTONE"), box(2.4, 1.4, 2.4, 13.6, 6, 13.6, "TIDESTONE")]
    out += [box(1.2, 5.4, 3.2, 14.8, 7, 12.8, "WHITE"), box(3.2, 5.4, 1.2, 12.8, 7.02, 14.8, "WHITE"), box(2.2, 5.4, 2.2, 13.8, 7.04, 13.8, "WHITE"), box(3, 6.4, 4, 13, 7.2, 12, "WATER", 13), box(4, 6.4, 3, 12, 7.22, 13, "WATER", 13)]
    out += [box(7.4, 6, 14, 8.6, 15, 15, "BRASS"), box(7.4, 14.2, 7, 8.6, 15.2, 15, "BRASS"), box(4, 14.4, 7.6, 12, 15, 8.4, "BRASS")]
    return out + [box(x, 15 - d, 7.95, x + 0.2, 14.4, 8.05, "RICE") for x, d in ((4.4, 3), (7.9, 4), (11.4, 2.6))] + [box(3.7, 10.6, 7.3, 5.3, 12, 8.7, "CARNELITE", 8), box(7.2, 9.6, 7.2, 8.8, 11.2, 8.8, "MOONPEARL", 12), box(10.7, 11, 7.3, 12.3, 12.4, 8.7, "SUNSTONE", 10)]


def save(path, what):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(what, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    for name, parts in dict(spice_rack=rack(), cold_box=cold(), stock_pot=pot(), welding_arm=weld(), parts_bin=parts(), mender=mender(),
                            coolant_tank=coolant(), fuse_box=fuses(), flywheel=flywheel(), healing_lamp=lamp(), herb_cabinet=herbs(), tide_cradle=cradle()).items():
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
