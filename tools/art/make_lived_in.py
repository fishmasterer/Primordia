"""Small signs of life aboard a ship (LivedIn.java): models/block/lived_*.json, in the colours of the Galley's dishes. python3 tools/art/make_lived_in.py"""
import os
from make_addons import save
from make_meals import ASSETS, box


def disc(r, y0, y1, colour, light=0):
    """An eight-sided slab about the middle of the block."""
    p, q = r * 0.42, r * 0.76
    return [box(8 - r, y0, 8 - p, 8 + r, y1, 8 + p, colour, light), box(8 - p, y0, 8 - r, 8 + p, y1, 8 + r, colour, light),
            box(8 - q, y0 + 0.01, 8 - q, 8 + q, y1 - 0.01, 8 + q, colour, light)]


def pot():
    return (disc(4.6, 0, 0.6, "STEEL_DARK") + disc(5, 0.6, 6.4, "CLAY_LIGHT") + disc(5.4, 6.2, 7, "CLAY") + disc(4.4, 6.6, 7.1, "BROTH", 6)
            + [box(0.8, 4.4, 6.8, 3, 5.4, 9.2, "SEED"), box(13, 4.4, 6.8, 15.2, 5.4, 9.2, "SEED"), box(10, 6.4, 8.6, 11, 13, 9.6, "WOOD", turn=("z", -22.5)),
               box(5, 7, 6, 6.6, 7.6, 7.6, "FISH", turn=("y", 22.5)), box(7.4, 7, 9.4, 8.6, 7.5, 10.6, "HERB"), box(6.6, 7, 5.4, 8, 7.5, 6.6, "POTATO")])


def plate():
    return (disc(5, 0, 0.6, "WHITE") + disc(5.6, 0.5, 0.9, "WHITE") + disc(3.6, 0.6, 0.95, "STONE")
            + [box(5, 0.9, 6, 9, 2.6, 10, "CRUST"), box(5.3, 2.6, 6.3, 8.7, 3, 9.7, "GLOW", 6), box(9.2, 0.9, 6.4, 9.9, 1.4, 7.1, "CRUST_DARK"),
               box(9.8, 0.9, 8.6, 10.5, 1.3, 9.3, "CRUST"), box(3.4, 0.95, 3.4, 4, 1.3, 12, "STEEL", turn=("y", 22.5))])


def mug():
    return [box(5.4, 0, 5.4, 10.6, 6, 10.6, "TIDESTONE"), box(5, 0.6, 6, 11, 5.4, 10, "TIDESTONE"), box(6, 0.6, 5, 10, 5.4, 11, "TIDESTONE"), box(6.2, 5.6, 6.2, 9.8, 6.05, 9.8, "TEA", 7),
            box(10.6, 3.8, 7.4, 13, 4.8, 8.6, "TIDESTONE"), box(12, 1.6, 7.4, 13, 4.8, 8.6, "TIDESTONE"), box(10.6, 1.2, 7.4, 13, 2.2, 8.6, "TIDESTONE")]


def rug():
    return (disc(15, 0, 1.6, "RED") + disc(13.2, 1.2, 2.2, "CARNELITE") + disc(10.6, 1.4, 1.9, "MELON")
            + [box(-2, 1.95, z, 18, 2.24, z + 1, "POTATO") for z in (3.5, 11.5)] + [box(x, 1.95, -2, x + 1, 2.25, 18, "POTATO") for x in (3.5, 11.5)])


def book():
    return ([box(4, 0, 5, 12, 0.5, 11, "WOOD_DARK"), box(4.4, 0.5, 5.3, 7.8, 1.4, 10.7, "RICE"), box(8.2, 0.5, 5.3, 11.6, 1.4, 10.7, "RICE"), box(7.8, 0.4, 5, 8.2, 1.2, 11, "RED")]
            + [box(x, 1.4, z, x + 2.3, 1.46, z + 0.4, "STONE") for x in (4.9, 8.8) for z in (6.2, 7.4, 8.6)])


if __name__ == "__main__":
    for name, parts in dict(pot=pot(), plate=plate(), mug=mug(), rug=rug(), book=book()).items():
        for part in parts:
            for face in part["faces"].values(): face.pop("tintindex", None)
        save(os.path.join(ASSETS, "models", "block", f"lived_{name}.json"),
             {"parent": "minecraft:block/block", "textures": {"kit": "primordia:block/meal_kit", "particle": "primordia:block/meal_kit"}, "elements": parts})
