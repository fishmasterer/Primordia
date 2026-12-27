"""The Field Workshop's faces: the Vehicle Workshop's in pale wood, under a striped canvas. Run from the repository's root."""
from PIL import Image

BLOCKS = "src/main/resources/assets/primordia/textures/block/"
CANVAS = [(222, 210, 178), (96, 132, 104)]


def pale(p):
    r, g, b, a = p
    if a == 0 or not (r > g > b):  # iron and shadows stay
        return p
    return min(255, int(r * 1.08 + 14)), min(255, int(g * 1.12 + 14)), min(255, int(b * 1.12 + 10)), a


def shade(c, by):
    return tuple(max(0, min(255, int(v * by))) for v in c) + (255,)


for face in ("front", "side", "top"):
    im = Image.open(BLOCKS + f"vehicle_workshop_{face}.png").convert("RGBA")
    im.putdata([pale(p) for p in im.getdata()])
    px = im.load()
    for x in range(16):
        c = CANVAS[(x // 2) % 2]
        if face == "top":  # folded back along two edges
            for y in (0, 1, 14, 15):
                px[x, y] = shade(c, 1.0 if y in (0, 15) else 0.86)
        else:  # hangs over the edge, scalloped
            for y in range(4 if x % 2 else 3):
                px[x, y] = shade(c, (1.05, 1.0, 0.9, 0.78)[y])
    im.save(BLOCKS + f"field_workshop_{face}.png")
