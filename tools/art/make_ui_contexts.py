"""Context skins for the Tidepool UI kit, so the HUD and the later-stage menus stop sharing one look.

HUD plates, one per stage (drawn by Hud and TidePoolHud through Theme.hud):
  pool_hud   tide pool: deep water with caustic light inside a wet basalt rim
  (hud_panel, the sea-stone plate, stays the creature stage's)
  camp_hud   tribe: smoked hide with a cream lacing stitch
  town_hud   civilization: dark timber planks with iron corner brackets and brass nails
  alert_hud  combat: an ember rim laid over whichever plate is showing

Menu skins (same parts as make_ui_themes.py: _panel, _card, _card_selected, _plate, _button..., _tab...):
  totem  the Totem: carved pole wood with a painted triangle band and eye bosses in the corners
  hall   the Town Hall: dressed sandstone courses, brass trim and a navy civic plate
  draft  the vehicle workshop: blueprint paper with a white drafting rule and registration marks
  atlas  the Atlas: vellum with faint contour lines and a map scale-bar border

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


# ---- totem ---------------------------------------------------------------------------------------------------
T_WOOD = hexc("5A3A22")
T_RED = hexc("B23A2A")
T_TEAL = hexc("2F8C83")
T_OCHRE = hexc("D9A441")
T_INK = hexc("1A0E08")


def pole(x, y, base=T_WOOD, seed=111):
    """Wood with vertical grain."""
    xx, yy = x % 16, y % 16
    g = noise(xx, yy // 5, seed) * 0.65 + noise(xx, yy, seed + 1) * 0.35
    return shade(base, 0.86 + g * 0.26)


def totem_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if cx < 8 and cy < 8:  # an eye boss in each corner
            if d == 0 and cx + cy > 2:
                return T_INK
            if cx + cy <= 2:
                return None if cx + cy < 2 else T_INK
            dist = math.hypot(cx - 3.5, cy - 3.5)
            if dist < 1.3:
                return T_INK
            if dist < 2.4:
                return hexc("F3E2C2")
            if dist < 3.6:
                return T_OCHRE
            if dist < 4.4:
                return T_INK
            return pole(x, y, hexc("3E2614"))
        if d == 0:
            return T_INK
        if d in (1, 2):
            return shade(pole(x, y), 1.25 if edge_lit(x, y, w, h, cx, cy) else 0.7)
        if 3 <= d <= 5:
            a = along(x, y, cx, cy, d)
            if abs((a % 8) - 3.5) <= (d - 2) * 1.2:
                return T_RED if (a // 8) % 2 == 0 else T_TEAL
            return T_OCHRE
        if d == 6:
            return T_INK
        if d == 7:
            return shade(pole(x, y), 0.8)
        return None
    return build(w, h, 2, border, pole)


def totem_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return T_OCHRE if selected else T_INK
        if d == 1:
            if selected:
                return mix(T_OCHRE, T_WOOD, 0.4)
            return shade(pole(x, y, hexc("7A5233"), 115), 1.2 if edge_lit(x, y, w, h, cx, cy) else 0.75)
        return None
    return build(w, h, 2, border, lambda x, y: pole(x, y, hexc("7A5233"), 117))


# ---- town hall -----------------------------------------------------------------------------------------------
H_STONE = hexc("D8C8A4")
H_MORTAR = hexc("A8936C")
H_BRASS = hexc("D9A441")
H_NAVY = hexc("2D4A7A")
H_INK = hexc("2A2216")


def ashlar(x, y, base=H_STONE, seed=121):
    """Dressed stone in courses of 8 rows, joints every 16 columns, staggered by course."""
    xx, yy = x % 16, y % 16
    course = yy // 8
    if yy % 8 == 7:
        return H_MORTAR
    if (xx + course * 8) % 16 == 15:
        return H_MORTAR
    n = noise(xx, yy, seed) * 0.5 + noise(xx // 3, yy // 2, seed + 1) * 0.5
    c = shade(base, 0.94 + n * 0.09)
    if yy % 8 == 0:
        c = shade(c, 1.05)
    return c


def hall_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if cx < 8 and cy < 8 and cx >= 2 and cy >= 2:  # brass rosette
            dist = math.hypot(cx - 4.5, cy - 4.5)
            if dist < 1.0:
                return hexc("FFE7A3")
            if dist < 2.2:
                return H_BRASS
            if dist < 3.0:
                return hexc("8C6A2A")
        if d == 0 or cx + cy <= 2:
            return H_INK
        if d == 1:
            return hexc("F0CF7A") if edge_lit(x, y, w, h, cx, cy) else hexc("9C7430")
        if d == 2:
            return H_BRASS
        if d == 3:
            return hexc("5A4A30")
        if 4 <= d <= 6:
            a = along(x, y, cx, cy, d)
            c = ashlar(x, y, hexc("C4B28A"), 125)
            if d == 5 and a % 4 < 2:
                return shade(c, 1.12)  # dentils
            if d == 6:
                return shade(c, 0.82)
            return c
        if d == 7:
            return hexc("9C8A66")
        return None
    return build(w, h, 2, border, ashlar)


def hall_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return H_BRASS if selected else hexc("6A5A3E")
        if d == 1:
            if selected:
                return hexc("F0CF7A")
            return hexc("FFF8E6") if edge_lit(x, y, w, h, cx, cy) else hexc("C9B791")
        return None
    return build(w, h, 2, border, lambda x, y: shade(hexc("EADFC4"), 0.97 + noise(x % 8, y % 8, 127) * 0.05))


# ---- workshop blueprint --------------------------------------------------------------------------------------
D_BLUE = hexc("1F4E86")
D_LINE = hexc("DCEBFA")
D_AMBER = hexc("F2C14E")


def blueprint(x, y):
    xx, yy = x % 16, y % 16
    if xx == 0 or yy == 0:
        return hexc("4A7EB8")
    if xx % 4 == 0 or yy % 4 == 0:
        return hexc("2A5C96")
    return shade(D_BLUE, 0.97 + noise(xx, yy, 131) * 0.05)


def draft_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if cx < 8 and cy < 8 and cx >= 2 and cy >= 2:  # registration mark
            if (cx == 4 or cy == 4) and 2 <= cx <= 6 and 2 <= cy <= 6:
                return D_LINE
            if ring(cx, cy, 1.6, 2.3, 4):
                return D_LINE
        if d == 0 or cx + cy <= 1:
            return hexc("0E2A4C")
        if d == 1:
            return hexc("3E72AC")
        if d == 4:
            return D_LINE
        if d == 6:
            a = along(x, y, cx, cy, d)
            return hexc("8FB4DC") if a % 3 != 2 else blueprint(x, y)
        return blueprint(x, y) if d < 8 else None
    return build(w, h, 1, border, blueprint)


def draft_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0:
            a = along(x, y, cx, cy, d)
            if selected:
                return D_AMBER
            return D_LINE if a % 3 != 2 else hexc("2C64A2")
        return None
    return build(w, h, 0, border, lambda x, y: shade(hexc("2C64A2"), 0.97 + noise(x % 8, y % 8, 133) * 0.05))


# ---- atlas ---------------------------------------------------------------------------------------------------
A_VELLUM = hexc("E4D2A8")
A_INK = hexc("3A2A18")
A_SEA = hexc("2F6E8A")


def vellum(x, y, base=A_VELLUM, seed=141):
    xx, yy = x % 16, y % 16
    v = (yy + 2.2 * math.sin(xx / 16 * 2 * math.pi) + 1.2 * math.sin(xx / 8 * 2 * math.pi + 1)) % 8
    c = shade(base, 0.95 + noise(xx, yy, seed) * 0.07)
    if v < 0.9:
        c = mix(c, hexc("A8916A"), 0.35)  # a contour line
    return c


def atlas_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if cx < 8 and cy < 8 and cx >= 1 and cy >= 1:  # a small compass star
            ccx, ccy = cx - 4, cy - 4
            if (ccx == 0 and abs(ccy) <= 3) or (ccy == 0 and abs(ccx) <= 3):
                return A_SEA if abs(ccx) + abs(ccy) >= 2 else A_INK
            if abs(ccx) == 1 and abs(ccy) == 1:
                return A_INK
            if d >= 1:
                return vellum(x, y)
        if d == 0 or cx + cy <= 2:
            return A_INK
        if d == 1:
            return vellum(x, y)
        if d in (2, 4):
            return A_INK
        if d == 3:
            a = along(x, y, cx, cy, d)
            return A_INK if (a // 4) % 2 == 0 else hexc("F3E6C6")  # scale bar
        if d == 5:
            return vellum(x, y)
        if d == 6:
            return hexc("A8916A")
        return None
    return build(w, h, 2, border, vellum)


def atlas_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return A_SEA if selected else hexc("7A6448")
        if d == 1 and selected:
            return hexc("8FC3D6")
        return None
    return build(w, h, 2, border, lambda x, y: vellum(x, y, hexc("EFE2C2"), 143))


PANELS = {"totem": totem_panel, "hall": hall_panel, "draft": draft_panel, "atlas": atlas_panel}
CARDS = {"totem": totem_card, "hall": hall_card, "draft": draft_card, "atlas": atlas_card}
SKINS = {
    # face, light edge, dark edge, outline, hover outline, primary face, primary light, primary dark, disabled face
    "totem": (hexc("6B4528"), hexc("8E6440"), hexc("3E2614"), T_INK, T_OCHRE, T_RED, hexc("D0584A"), hexc("6A1E16"), hexc("4A3424")),
    "hall": (hexc("EADFC4"), hexc("FFF8E6"), hexc("B8A47E"), H_INK, H_BRASS, H_NAVY, hexc("4E6EA6"), hexc("172A4A"), hexc("CFC2A2")),
    "draft": (hexc("2C64A2"), hexc("5C8EC8"), hexc("173E6C"), D_LINE, D_AMBER, hexc("EAF3FC"), hexc("FFFFFF"), hexc("9CC0E4"), hexc("244E80")),
    "atlas": (hexc("EFE2C2"), hexc("FFF6E0"), hexc("C9B488"), A_INK, A_SEA, A_SEA, hexc("5A9AB4"), hexc("17405A"), hexc("D8C8A2")),
}


def run(out=OUT):
    save(out, pool_hud(), "pool_hud", 4)
    save(out, camp_hud(), "camp_hud", 4)
    save(out, town_hud(), "town_hud", 4)
    save(out, alert_hud(), "alert_hud", 4)
    for skin in SKINS:
        save(out, PANELS[skin](), skin + "_panel", 8)
        save(out, CARDS[skin](), skin + "_card", 4)
        save(out, CARDS[skin](selected=True), skin + "_card_selected", 4)
        face, lt, dk, outline, hover, pface, plt, pdk, dis = SKINS[skin]
        save(out, flat_button(24, 20, face, lt, dk, outline), skin + "_button", 4)
        save(out, flat_button(24, 20, face, lt, dk, hover, ring=hover), skin + "_button_hover", 4)
        save(out, flat_button(24, 20, pface, plt, pdk, outline), skin + "_button_primary", 4)
        save(out, flat_button(24, 20, mix(pface, hexc("FFFFFF"), 0.2), plt, pdk, hover, ring=plt), skin + "_button_primary_hover", 4)
        save(out, flat_button(24, 20, dis, dis, dis, mix(outline, dis, 0.5)), skin + "_button_disabled", 4)
        save(out, flat_button(24, 16, dis, lt, dis, outline), skin + "_tab", 4)
        save(out, flat_button(24, 16, face, lt, face, outline), skin + "_tab_selected", 4)
        save(out, flat_button(48, 20, pface, plt, pdk, outline), skin + "_plate", (8, 5, 8, 5))


if __name__ == "__main__":
    run(sys.argv[1] if len(sys.argv) > 1 else OUT)
    print("context skins written")
