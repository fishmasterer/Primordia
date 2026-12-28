"""The five dishes of a ship's Galley (Meal.java), as models: models/block/meal_*.json and the one texture they share. python3 tools/art/make_meals.py

A dish stands in the middle of its block, on the ground, about twelve pixels wide. The game turns it and makes it as small as it is to be.
"""
import json, os, random
from PIL import Image

ASSETS = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia")
KIT = dict(WOOD=0x8A5A34, WOOD_DARK=0x5E3B22, BROTH=0xC26A2C, MEAT=0x7E3F28, POTATO=0xE3BE6A, HERB=0x5E8A35, STONE=0x9AA3AC, ICE=0xBFE3EE,
           MELON=0xE24A44, MELON_PALE=0xF2948A, RIND=0x4F8F35, SEED=0x2A1A16, CLAY=0xB5593A, CLAY_LIGHT=0xD17A52, TEA=0xE89A24, BERRY=0xB32035,
           KELP=0x33502E, KELP_LIGHT=0x4C7040, RICE=0xF0ECDC, FISH=0xF08F62, CRUST=0xD59A4C, CRUST_DARK=0xA96F2E, GLOW=0xFFB53C, GLOW_HOT=0xFFE08A,
           BOARD=0xB98A54,
           # And the add-ons' own (make_addons.py), after the dishes' so that those keep their places.
           STEEL=0x6F7883, STEEL_DARK=0x3E444D, WHITE=0xE6EAEC, BRASS=0xC99A3F, RED=0xC23A2E, CINDER=0xFF6A2A, CARNELITE=0xD9583B, MOONPEARL=0xE9E4F5, RIMEGLASS=0x8FDCF5,
           VIOLITE=0x9A5BE0, SUNSTONE=0xFFC94A, MOSSJADE=0x4FAE6E, TIDESTONE=0x2FA8A8, WATER=0x6FE0D2, HAZARD=0xE8B92E)
NAMES = tuple(KIT)
CELL = 8  # each colour has eight by eight pixels, a little uneven, so that a face shows one of its own pixels for each of its size


def texture():
    q, img = random.Random(5), Image.new("RGBA", (64, 64), (0, 0, 0, 255))
    for i, c in enumerate(KIT.values()):
        for y in range(CELL):
            for x in range(CELL):
                k = q.choice((0.9, 0.97, 1, 1, 1.05, 1.1))
                img.putpixel((i % 8 * CELL + x, i // 8 * CELL + y), tuple(min(255, int((c >> s & 255) * k)) for s in (16, 8, 0)) + (255,))
    img.save(os.path.join(ASSETS, "textures", "block", "meal_kit.png"))


def box(x0, y0, z0, x1, y1, z1, colour, light=0, turn=None):
    i = NAMES.index(colour)
    w, h, d = (max(1, min(CELL, round(b - a))) for a, b in ((x0, x1), (y0, y1), (z0, z1)))
    e = {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": {}}
    for side, (a, b) in dict(north=(w, h), south=(w, h), east=(d, h), west=(d, h), up=(w, d), down=(w, d)).items():
        u, v = i % 8 * 2, i // 8 * 2  # sixteen to the texture's side, so a pixel is a quarter
        e["faces"][side] = {"texture": "#kit", "uv": [u, v, u + a / 4, v + b / 4], "tintindex": 0}
        if light: e["faces"][side]["neoforge_data"] = {"block_light": light}
    if turn: e["rotation"] = {"origin": [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2], "axis": turn[0], "angle": turn[1]}
    return e


def bowl(outer, inner, fill, light=0):
    """An eight-sided bowl, and what is in it up to just under its rim."""
    return [box(5, 0, 5, 11, 1, 11, inner), box(3, 1, 3, 13, 2.5, 13, outer), box(2, 2.5, 4, 14, 6, 12, outer), box(4, 2.5, 2, 12, 6, 14, outer), box(3, 2.5, 3, 13, 6, 13, outer),
            box(3, 5, 4.5, 13, 6.1, 11.5, fill, light), box(4.5, 5, 3, 11.5, 6.12, 13, fill, light), box(4, 5, 4, 12, 6.14, 12, fill, light)]


def dishes():
    stew = bowl("WOOD", "WOOD_DARK", "BROTH") + [
        box(4.6, 5.6, 5, 7.6, 8, 7.6, "MEAT", turn=("y", 22.5)), box(8.6, 5.6, 7.6, 11.4, 7.6, 10.2, "MEAT", turn=("y", -22.5)), box(8.4, 5.6, 4, 10.6, 7.6, 6.4, "POTATO", turn=("y", 45)),
        box(5, 5.6, 8.8, 7.4, 7.4, 11.2, "POTATO", turn=("y", 22.5)), box(7.4, 6, 6.8, 8.4, 6.6, 7.8, "HERB"), box(10.6, 6, 6.6, 11.6, 6.5, 7.4, "HERB"), box(7.6, 6, 11, 8.6, 6.5, 12, "HERB")]
    ice = [box(5, 0, 5, 11, 0.8, 11, "STONE"), box(7, 0.8, 7, 9, 2.4, 9, "STONE")] + [
        box(2.6, 2.4, 4, 13.4, 5, 12, "ICE"), box(4, 2.4, 2.6, 12, 5, 13.4, "ICE"), box(3.4, 5, 4.6, 8.2, 8.6, 9.4, "MELON", turn=("y", 22.5)), box(7.8, 5, 6.4, 12.4, 8.4, 11, "MELON_PALE", turn=("y", -22.5)),
        box(5.8, 5, 7.6, 10.4, 11.4, 12, "MELON", turn=("y", 45)), box(6.6, 5, 3, 7.8, 13, 8.6, "MELON", turn=("x", -22.5)), box(6.4, 11.6, 4.4, 8, 13.6, 10, "RIND", turn=("x", -22.5))] + [
        box(x, y, z, x + 0.7, y + 0.9, z + 0.5, "SEED") for x, y, z in ((4.6, 6.4, 4.2), (6.4, 7.2, 4.4), (9, 6.4, 6), (10.8, 7, 6.6), (7.6, 9.4, 6.8), (9.2, 8.6, 7.2))]
    tea = [box(2, 0, 3.5, 14, 0.8, 12.5, "CLAY"), box(3.5, 0, 2, 12.5, 0.8, 14, "CLAY"), box(4.6, 0.8, 4.6, 11.4, 9, 11.4, "CLAY_LIGHT"), box(4.2, 7.6, 4.2, 11.8, 9.2, 11.8, "CLAY"), box(5.2, 8.6, 5.2, 10.8, 9.3, 10.8, "TEA", 9),
           box(4.5, 3.4, 4.5, 11.5, 4.6, 11.5, "CRUST"), box(11.4, 3, 7.2, 13.6, 4.2, 8.8, "CLAY_LIGHT"), box(12.6, 4.2, 7.2, 13.8, 7, 8.8, "CLAY_LIGHT"), box(11.4, 7, 7.2, 13.6, 8.2, 8.8, "CLAY_LIGHT"),
           box(3, 0.8, 3, 4.6, 2.4, 4.6, "BERRY"), box(5, 0.8, 2.4, 6.4, 2.2, 3.8, "BERRY"), box(3.4, 2.3, 3.4, 4, 2.9, 4, "HERB"), box(7, 9.2, 6.4, 8.2, 9.9, 7.6, "BERRY")]
    rolls = [box(1, 0, 4, 15, 1.2, 12, "BOARD"), box(2, 0, 4.4, 3.4, 0.6, 11.6, "WOOD_DARK")]
    for i, x in enumerate((1.8, 6.1, 10.4)):
        y, z = 1.2, 5 + i % 2 * 0.8
        rolls += [box(x, y + 0.6, z, x + 3.8, y + 4.4, z + 5, "KELP"), box(x + 0.6, y, z, x + 3.2, y + 5, z + 5, "KELP_LIGHT"), box(x + 0.5, y + 0.8, z - 0.3, x + 3.3, y + 4.2, z + 5.3, "RICE"), box(x + 1.2, y + 1.6, z - 0.5, x + 2.6, y + 3.4, z + 5.5, "FISH")]
    pie = [box(2.4, 0, 4, 13.6, 1, 12, "STONE"), box(4, 0, 2.4, 12, 1, 13.6, "STONE"), box(1.6, 1, 4, 14.4, 4, 12, "CRUST"), box(4, 1, 1.6, 12, 4, 14.4, "CRUST"), box(2.6, 1, 2.6, 13.4, 4, 13.4, "CRUST"),
           box(3, 3.4, 4.4, 13, 4.3, 11.6, "GLOW", 15), box(4.4, 3.4, 3, 11.6, 4.32, 13, "GLOW", 15)]
    pie += [box(x, 4.2, 2.6, x + 1.2, 5, 13.4, "CRUST_DARK") for x in (4.6, 7.4, 10.2)] + [box(2.6, 4.2, z, 13.4, 5.06, z + 1.2, "CRUST") for z in (4.6, 7.4, 10.2)]
    pie += [box(x, 4.2, z, x + 1.3, 5.5, z + 1.3, "GLOW_HOT", 15) for x, z in ((6, 6), (8.8, 8.8), (8.8, 6), (6, 8.8))]
    return dict(stew=stew, ice=ice, tea=tea, rolls=rolls, pie=pie)


if __name__ == "__main__":
    texture()
    for name, parts in dishes().items():
        with open(os.path.join(ASSETS, "models", "block", f"meal_{name}.json"), "w") as f:
            json.dump({"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"kit": "primordia:block/meal_kit", "particle": "primordia:block/meal_kit"}, "elements": parts}, f, indent=2)
            f.write("\n")
