"""The Goal Scent item (0.17.5): a little leaf-tied pouch of musk with a wisp rising, plain and matte (no glint).

Run: python3 tools/art/make_goal_scent.py  ->  src/main/resources/assets/primordia/textures/item/goal_scent.png
"""
from PIL import Image

OUT = "src/main/resources/assets/primordia/textures/item/goal_scent.png"

# . empty, o outline, b/B/d pouch light/mid/dark, g/G leaf, c cord, w/W wisp
ROWS = [
    "......w.........",
    ".....w..W.......",
    "......w..W......",
    ".....W..w.......",
    "......W.........",
    "....oGGo........",
    "...oGgGGo.oo....",
    "....occo.oGGo...",
    "...obbBBoGgo....",
    "..obbBBBBdo.....",
    ".obbBBBBBBdo....",
    ".obBBBBBBBdo....",
    ".obBBBBBBddo....",
    "..oBBBBBddo.....",
    "...ooddddo......",
    ".....oooo.......",
]
COL = {
    "o": (46, 30, 20, 255), "b": (196, 150, 98, 255), "B": (160, 112, 70, 255), "d": (112, 76, 46, 255),
    "g": (140, 186, 84, 255), "G": (86, 132, 52, 255), "c": (220, 196, 140, 255),
    "w": (214, 222, 200, 150), "W": (214, 222, 200, 90),
}

img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
for y, row in enumerate(ROWS):
    for x, ch in enumerate(row):
        if ch in COL:
            img.putpixel((x, y), COL[ch])
img.save(OUT)
img.resize((256, 256), Image.NEAREST).save("/tmp/art/goal_scent_big.png")
