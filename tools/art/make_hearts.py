"""The colours Primordia gives Minecraft's hearts, hunger and armour (docs/hearts.md), and the claw marks over a heart just lost.

Run from the repo root: python3 tools/art/make_hearts.py
The icons themselves stay Minecraft's: assets/minecraft/atlases/gui.json has the game recolour its own, from the first palette to the second.
"""
from pathlib import Path
from PIL import Image

TEXTURES = Path("src/main/resources/assets/primordia/textures/gui")
COLOURS = {
    "ff1313": "ef5a3c", "bb1313": "a8321f", "ffc8c8": "ffd9b0", "600707": "5a1a10",  # a heart: coral, and a hardcore one's eyes
    "ffa1a1": "fffaea", "dea1a1": "d8cba6", "ffe3e3": "fffaea", "b78f8f": "8d765a",  # one just lost: bone
    "e6e7f2": "fffaea", "b8b9c4": "d8cba6", "696a70": "8d765a",  # armour: bone
    "282828": "2c221d", "3d3d3d": "2c221d"}  # what is empty
CLAWS = ((6, 1), (5, 2), (4, 3), (3, 4), (2, 5), (7, 3), (6, 4), (5, 5), (4, 6))


def rgba(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def run():
    (TEXTURES / "hearts").mkdir(parents=True, exist_ok=True)
    for name, colours in (("minecraft", COLOURS.keys()), ("primordia", COLOURS.values())):
        im = Image.new("RGBA", (len(COLOURS), 1))
        im.putdata([rgba(c) for c in colours])
        im.save(TEXTURES / "hearts" / f"{name}.png")
    (TEXTURES / "sprites/hud").mkdir(parents=True, exist_ok=True)
    for name, wide in (("claws", 9), ("claws_half", 5)):
        im = Image.new("RGBA", (9, 9))
        for x, y in CLAWS:
            if x < wide:
                im.putpixel((x, y), rgba("2c221d"))
        im.save(TEXTURES / "sprites/hud" / f"{name}.png")


if __name__ == "__main__":
    run()
