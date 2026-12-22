"""HUD plates for the Tidepool UI kit, one per stage.

HUD plates, one per stage (drawn by Hud and TidePoolHud through Theme.hud):
  pool_hud   tide pool: deep water with caustic light inside a wet basalt rim
  (hud_panel, the sea-stone plate, stays the creature stage's)
  camp_hud   tribe: smoked hide with a cream lacing stitch
  town_hud   civilization: dark timber planks with iron corner brackets and brass nails
  alert_hud  combat: an ember rim laid over whichever plate is showing

Menu skins are one per stage and live in make_ui_kits.py.

Usage: python make_ui_contexts.py [out_dir]   (default: the mod's tidepool sprite folder)
"""
import json
import math
import os
import sys

from PIL import Image

from make_ui_ornate import OUT, noise, hexc, shade, mix
from make_ui_themes import build, edge_lit, flat_button, caustic, basalt, hide


def save(out, img, name, border):
    os.makedirs(out, exist_ok=True)
    img.save(os.path.join(out, name + ".png"))
    b = border if isinstance(border, int) else {"left": border[0], "top": border[1], "right": border[2], "bottom": border[3]}
    with open(os.path.join(out, name + ".png.mcmeta"), "w") as f:
        json.dump({"gui": {"scaling": {"type": "nine_slice", "width": img.width, "height": img.height, "border": b}}}, f)
        f.write("\n")


def along(x, y, cx, cy, d):
    """Position along the nearest edge, so patterns run round the frame."""
    return x if cy == d else y


def ring(cx, cy, r0, r1, c=3.5):
    dist = math.hypot(cx - c, cy - c)
    return r0 <= dist <= r1


# ---- HUD plates (24 x 24, border 4) --------------------------------------------------------------------------

def pool_hud():
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return hexc("06181C")
        if d == 1:
            c = basalt(x, y)
            return shade(c, 1.2) if edge_lit(x, y, w, h, cx, cy) else shade(c, 0.8)
        if d == 2:
            return hexc("8FE6D9", 200) if edge_lit(x, y, w, h, cx, cy) else hexc("0B3A40", 225)
        return None
    # The caustic net, calmed so text over it stays readable.
    return build(24, 24, 2, border, lambda x, y: (*mix(caustic(x, y), hexc("0B3A40"), 0.55)[:3], 220))


def camp_hud():
    smoke = hexc("4A3322")
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return hexc("1E120A")
        if d == 1:
            a = along(x, y, cx, cy, d)
            if a % 4 < 2 and max(cx, cy) > 2:
                return hexc("E8D3A6") if a % 4 == 0 else hexc("A88C64")  # the lacing stitch
            return hexc("8A6440") if edge_lit(x, y, w, h, cx, cy) else hexc("3A2616")
        return None
    return build(24, 24, 2, border, lambda x, y: (*hide(x, y, smoke, 93)[:3], 232))


def plank(x, y):
    """Dark oak boards: a seam every 6 rows, grain streaks along x (period 16)."""
    xx, yy = x % 16, y % 12
    if yy % 6 == 5:
        return hexc("1A120B")
    g = noise(xx // 4, yy, 101) * 0.6 + noise(xx, yy, 103) * 0.4
    c = shade(hexc("4A3322"), 0.85 + g * 0.3)
    if yy % 6 == 0:
        c = shade(c, 1.15)
    return c


def town_hud():
    iron, iron_lt, brass = hexc("3E444A"), hexc("7C858C"), hexc("D9A441")
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 1:
            return hexc("0E0A06")
        if cx <= 3 and cy <= 3:  # iron bracket with a brass nail
            if cx == 2 and cy == 2:
                return brass
            return iron_lt if (cx == 1 or cy == 1) and edge_lit(x, y, w, h, cx, cy) else iron
        if d == 1:
            return shade(plank(x, y), 1.3) if edge_lit(x, y, w, h, cx, cy) else hexc("1A120B")
        return None
    return build(24, 24, 1, border, lambda x, y: (*plank(x, y)[:3], 240))


def alert_hud():
    """Transparent middle; an ember rim that sits over a plate's outer two pixels."""
    def border(x, y, d, cx, cy, w, h):
        if d == 0:
            return hexc("5A1410") if cx + cy > 2 else None
        if d == 1:
            return hexc("FF8A5C") if (cx <= 3 and cy <= 3) else hexc("E5503A")
        if d == 2 and cx <= 4 and cy <= 4:
            return hexc("E5503A", 170)
        return (0, 0, 0, 0)
    return build(24, 24, 2, border, lambda x, y: (0, 0, 0, 0))


def run(out=OUT):
    save(out, pool_hud(), "pool_hud", 4)
    save(out, camp_hud(), "camp_hud", 4)
    save(out, town_hud(), "town_hud", 4)
    save(out, alert_hud(), "alert_hud", 4)


if __name__ == "__main__":
    run(sys.argv[1] if len(sys.argv) > 1 else OUT)
    print("context skins written")
