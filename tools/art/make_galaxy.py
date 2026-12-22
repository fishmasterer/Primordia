"""Galaxy map art: the soft round glow that its stars, clouds of dust and engine trails are drawn from.

Run from the repo root: python3 tools/art/make_galaxy.py
"""
import os

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "primordia", "textures", "gui", "galaxy")
SIZE = 64


def glow():
    """White fading to black, never clear: the map adds it to what is behind, so black adds nothing."""
    img = Image.new("RGB", (SIZE, SIZE))
    mid = (SIZE - 1) / 2
    for y in range(SIZE):
        for x in range(SIZE):
            d = min(1.0, ((x - mid) ** 2 + (y - mid) ** 2) ** 0.5 / (mid - 1))
            v = round(255 * (1 - d * d) ** 3)
            img.putpixel((x, y), (v, v, v))
    os.makedirs(OUT, exist_ok=True)
    img.save(os.path.join(OUT, "glow.png"))
    with open(os.path.join(OUT, "glow.png.mcmeta"), "w") as f:  # smoothed when it is drawn larger
        f.write('{\n  "texture": {\n    "blur": true,\n    "clamp": true\n  }\n}\n')


glow()
