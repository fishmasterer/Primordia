"""Shared shapes for the Tidepool UI generators: the cut-corner sprite builder, the flat bevelled button, and the
rock, water and hide textures the stage HUD plates use. The menu skins themselves are the stage kits in
make_ui_kits.py.
"""
import math

from PIL import Image

from make_ui_ornate import noise, hexc, shade, mix, corner_dist, CLEAR


def build(w, h, cut, border, fill):
    """A sprite from a ring function border(x, y, depth) -> colour or None (fall through to fill) and fill(x, y)."""
    img = Image.new("RGBA", (w, h), CLEAR)
    for y in range(h):
        for x in range(w):
            cx, cy = corner_dist(x, y, w, h)
            if cx + cy < cut:
                continue
            d = min(cx, cy)
            c = border(x, y, d, cx, cy, w, h)
            if c is None:
                c = fill(x, y)
            if c is not None:
                img.putpixel((x, y), c)
    return img


def edge_lit(x, y, w, h, cx, cy):
    """True on the top and left sides (light comes from the top-left)."""
    return (cy == min(cx, cy) and y < h / 2) or (cx == min(cx, cy) and x < w / 2)


# ---- textures the stage HUD plates use (make_ui_contexts.py) ---------------------------------------------
# pool -------------------------------------------------------------------------------------------
BASALT = hexc("2A3436")
WATER = hexc("0E3A44")
CAUSTIC = hexc("2A6E74")
BARNACLE = hexc("D8D2BE")


def caustic(x, y):
    """Deep water with a tiling net of light ripples (period 16)."""
    xx, yy = x % 16, y % 16
    v = math.sin((xx + math.sin(yy / 16 * 2 * math.pi) * 2.5) / 16 * 2 * math.pi * 2) \
        + math.sin((yy + math.sin(xx / 16 * 2 * math.pi) * 2.5) / 16 * 2 * math.pi * 2)
    c = shade(WATER, 0.95 + noise(xx, yy, 61) * 0.1)
    if v > 1.55:
        c = mix(c, CAUSTIC, 0.85)
    elif v > 1.2:
        c = mix(c, CAUSTIC, 0.4)
    return c


def basalt(x, y):
    n = noise(x % 16, y % 16, 63) * 0.5 + noise((x % 16) // 3, (y % 16) // 2, 65) * 0.5
    c = shade(BASALT, 0.8 + n * 0.45)
    r = noise(x % 16, y % 16, 67)
    if r > 0.93:
        c = BARNACLE
    elif r > 0.9:
        c = shade(BARNACLE, 0.7)
    return c


# ---- camp (team) ---------------------------------------------------------------------------------------------
HIDE = hexc("B98A5A")


def hide(x, y, base=HIDE, seed=81):
    n = noise(x % 16, y % 16, seed) * 0.5 + noise((x % 16) // 4, (y % 16) // 3, seed + 2) * 0.5
    return shade(base, 0.9 + n * 0.18)


# ---- shared shapes: plate, buttons and tabs coloured per skin ------------------------------------------------


def flat_button(w, h, face, lt, dk, outline, ring=None, tex=None):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return outline
        if d == 1:
            if ring:
                return ring
            return lt if edge_lit(x, y, w, h, cx, cy) else dk
        return None
    return build(w, h, 2, border, lambda x, y: tex(x, y) if tex else shade(face, 0.97 + noise(x % 8, y % 8, 91) * 0.06))
