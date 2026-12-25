"""The blossoms over a planet's flowering leaves (PlanetLeaves): pale, so they go with leaves of any colour.

python3 tools/art/make_planet_leaves.py
"""
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/primordia/textures/block/planet_leaves_flowers.png"
PETAL, SHADE, HEART = (244, 226, 240, 255), (214, 178, 208, 255), (248, 206, 92, 255)
# The middle of each blossom, and whether it is a whole one or a bud.
BLOSSOMS = [(3, 3, True), (10, 2, False), (13, 7, True), (6, 8, True), (1, 11, False), (11, 13, True), (5, 14, False)]


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x, y, whole in BLOSSOMS:
        for dx, dy in ((-1, 0), (0, -1), (1, 0), (0, 1)) if whole else ((0, 1),):
            img.putpixel(((x + dx) % 16, (y + dy) % 16), PETAL if dx + dy < 0 else SHADE)
        img.putpixel((x, y), HEART if whole else PETAL)
    img.save(OUT)


main()
