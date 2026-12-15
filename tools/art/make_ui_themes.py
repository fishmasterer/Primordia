"""Per-menu skins for the Tidepool UI kit, so each menu fits its context instead of sharing one frame:

  specimen  the status screen: a naturalist's specimen card (cream paper, sepia ink rules, corner leaves)
  nest      the Nest: woven twig border, soft down lining, speckled eggshell cards
  journal   the journal: tooled leather cover with cream stitching, ruled paper pages
  pool      the editor: a rock pool (wet basalt rim, barnacles, deep water with caustic light)
  camp      the team screen: tanned hide with a painted zigzag band and laced edges

Each skin writes <skin>_panel, _card, _card_selected, _plate, _button, _button_hover, _button_primary,
_button_disabled, _tab and _tab_selected into textures/gui/sprites/tidepool/. Palettes for the text that goes on
them live in Tidepool.Theme. Run by make_ui.py.
"""
import math

from PIL import Image

from make_ui_ornate import save, noise, hexc, shade, mix, corner_dist, CLEAR

INK = hexc("1A120B")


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


# ---- specimen card -------------------------------------------------------------------------------------------
PAPER = hexc("EFE3C6")
PAPER_DK = hexc("DCCBA3")
SEPIA = hexc("3B2A1A")
RUST = hexc("A4472E")
LEAF = hexc("6E8B4A")


def paper(x, y, base=PAPER, seed=3):
    n = noise(x % 16, y % 16, seed) * 0.5 + noise((x % 16) // 2, (y % 16) // 3, seed + 1) * 0.5
    c = shade(base, 0.96 + n * 0.07)
    if noise(x % 16, y % 16, seed + 9) > 0.975:
        c = shade(c, 0.9)  # a fibre
    return c


def specimen_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy == 1:
            return SEPIA
        if d in (1, 2):
            return shade(PAPER_DK, 0.97 if edge_lit(x, y, w, h, cx, cy) else 0.9)
        if d == 3:
            return SEPIA  # outer rule
        if d == 4:
            return paper(x, y)
        if d == 5:
            return mix(SEPIA, PAPER, 0.55)  # fine inner rule
        return None
    img = build(w, h, 1, border, lambda x, y: paper(x, y))
    # corner leaves: a tiny sprig in each corner between the rules
    sprig = {(0, 0): LEAF, (1, 0): LEAF, (0, 1): LEAF, (1, 1): shade(LEAF, 0.8), (2, 2): SEPIA}
    for (ox, oy, sx, sy) in ((4, 4, 1, 1), (w - 5, 4, -1, 1), (4, h - 5, 1, -1), (w - 5, h - 5, -1, -1)):
        for (dx, dy), c in sprig.items():
            img.putpixel((ox + sx * dx, oy + sy * dy), c)
    return img


def specimen_card(w=24, h=24, selected=False):
    line = RUST if selected else mix(SEPIA, PAPER, 0.45)

    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy == 1:
            return line
        if selected and d == 1:
            return mix(RUST, PAPER, 0.55)
        return None
    return build(w, h, 1, border, lambda x, y: paper(x, y, hexc("F6EDD6"), 5))


# ---- nest ----------------------------------------------------------------------------------------------------
TWIG_LT = hexc("A57C4E")
TWIG = hexc("7C5A36")
TWIG_DK = hexc("4E351F")
DOWN = hexc("3A2B1E")
EGG = hexc("ECE1C9")
STRAW = hexc("E2B85A")


def weave(x, y, d):
    """Interlaced strands: diagonal bands that alternate over and under every 4 px."""
    band = ((x + y) // 3) % 2
    over = ((x - y) // 4) % 2
    if band == over:
        c = TWIG_LT if (x + y) % 3 == 0 else TWIG
    else:
        c = TWIG_DK if (x + y) % 3 != 1 else TWIG
    if noise(x, y, 21) > 0.9:
        c = shade(c, 1.15)
    return c


def down(x, y):
    n = noise(x % 16, y % 16, 23)
    c = shade(DOWN, 0.95 + n * 0.08)
    if noise(x % 16, y % 16, 29) > 0.985:
        c = shade(DOWN, 1.25)  # a soft feather fleck
    return c


def nest_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 3:
            return hexc("24180E")
        if d <= 5:
            return weave(x, y, d)
        if d == 6:
            return hexc("24180E")
        if d == 7:
            return shade(down(x, y), 0.75)
        return None
    img = build(w, h, 2, border, down)
    # twig ends poking out of the weave at the corners
    for (x, y) in ((1, 6), (2, 6), (6, 1), (6, 2), (w - 2, h - 7), (w - 3, h - 7), (w - 7, h - 2), (w - 7, h - 3)):
        img.putpixel((x, y), TWIG_LT)
    return img


def egg(x, y, base=EGG, seed=31):
    return base  # flat: text sits on these cards, so no texture at all


def nest_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 3:
            return STRAW if selected else hexc("24180E")
        if d == 1:
            return STRAW if selected else (hexc("FFF7E6") if edge_lit(x, y, w, h, cx, cy) else hexc("C9B593"))
        return None
    return build(w, h, 2, border, egg)


# ---- journal -------------------------------------------------------------------------------------------------
LEATHER = hexc("5A3A22")
LEATHER_DK = hexc("3A2414")
STITCH = hexc("E8D7B0")
PAGE = hexc("F2E8D0")
RULE = hexc("DCCDA9")
MARGIN = hexc("C98C7C")


def leather(x, y):
    n = noise(x % 16, y % 16, 41) * 0.6 + noise((x % 16) // 2, (y % 16) // 2, 43) * 0.4
    return shade(LEATHER, 0.85 + n * 0.3)


def page(x, y):
    c = paper(x, y, PAGE, 47)
    if y % 8 == 7:
        c = mix(c, RULE, 0.7)  # faint ruled line
    return c


def journal_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return LEATHER_DK
        if d == 1:
            return shade(leather(x, y), 1.2 if edge_lit(x, y, w, h, cx, cy) else 0.8)
        if d == 3:
            along = x if cy == d else y
            return STITCH if along % 4 < 2 else leather(x, y)  # dashed stitching
        if d in (2, 4, 5):
            return leather(x, y)
        if d == 6:
            return LEATHER_DK
        if d == 7:
            return shade(PAGE, 0.82)  # page edge in shadow
        return None
    return build(w, h, 2, border, page)


def journal_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0:
            return MARGIN if selected else RULE
        return None
    return build(w, h, 1, border, lambda x, y: paper(x, y, hexc("F7EFDC") if not selected else hexc("F9E9D6"), 49))


# ---- pool (editor) -------------------------------------------------------------------------------------------
BASALT = hexc("2A3436")
BASALT_LT = hexc("4C5B5C")
WATER = hexc("0E3A44")
CAUSTIC = hexc("2A6E74")
FOAM = hexc("CFE8E2")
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


def pool_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 3:
            return hexc("0A1112")
        if d <= 4:
            c = basalt(x, y)
            return shade(c, 1.15) if edge_lit(x, y, w, h, cx, cy) and d == 1 else c
        if d == 5:
            return FOAM if (x + y) % 5 else mix(FOAM, CAUSTIC, 0.5)  # waterline
        if d == 6:
            return mix(CAUSTIC, WATER, 0.3)
        return None
    return build(w, h, 3, border, caustic)


def pool_card(w=24, h=24, selected=False):
    """A glassy shelf in the water: a light top edge and a darker body."""
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return FOAM if selected else hexc("07262C")
        if d == 1 and edge_lit(x, y, w, h, cx, cy):
            return hexc("5FA9A6")
        return None
    return build(w, h, 2, border, lambda x, y: shade(hexc("13505A"), 0.95 + noise(x % 12, y % 12, 71) * 0.08))


# ---- camp (team) ---------------------------------------------------------------------------------------------
HIDE = hexc("B98A5A")
HIDE_DK = hexc("8C6238")
PAINT_RED = hexc("7A2E1E")
OCHRE = hexc("D9A441")
LACE = hexc("3A2414")


def hide(x, y, base=HIDE, seed=81):
    n = noise(x % 16, y % 16, seed) * 0.5 + noise((x % 16) // 4, (y % 16) // 3, seed + 2) * 0.5
    return shade(base, 0.9 + n * 0.18)


def camp_panel(w=32, h=32):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return LACE
        if d == 1:
            along = x if cy == d else y
            return LACE if along % 4 == 0 else hide(x, y, HIDE_DK)  # lacing holes
        if d in (2, 6):
            return hide(x, y, HIDE_DK)
        if 3 <= d <= 5:
            # painted zigzag band
            along = x if cy == d else y
            k = (along + (d - 3) * 2) % 6
            return PAINT_RED if k in (0, 1) else OCHRE if k == 3 else hide(x, y, HIDE_DK)
        if d == 7:
            return shade(hide(x, y), 0.85)
        return None
    return build(w, h, 2, border, hide)


def camp_card(w=24, h=24, selected=False):
    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return OCHRE if selected else LACE
        if d == 1:
            return hide(x, y, hexc("A97A4C"), 85) if not selected else mix(OCHRE, HIDE, 0.4)
        return None
    return build(w, h, 2, border, lambda x, y: hide(x, y, hexc("C99A68"), 87))


# ---- shared shapes: plate, buttons and tabs coloured per skin ------------------------------------------------
SKINS = {
    # face, light edge, dark edge, outline, hover outline, primary face, primary light, primary dark, disabled face
    "specimen": (hexc("F6EDD6"), hexc("FFFFFF"), PAPER_DK, SEPIA, RUST, RUST, hexc("C8694E"), hexc("6E2C1C"), hexc("E2D6BB")),
    "nest": (EGG, hexc("FFF7E6"), hexc("C9B593"), hexc("24180E"), STRAW, STRAW, hexc("F3D58A"), TWIG, hexc("6B5640")),
    "journal": (hexc("F7EFDC"), hexc("FFFFFF"), RULE, LEATHER_DK, MARGIN, LEATHER, hexc("7A5233"), LEATHER_DK, hexc("E4D8BC")),
    "pool": (hexc("13505A"), hexc("5FA9A6"), hexc("07262C"), hexc("0A1112"), FOAM, hexc("2FB3A2"), hexc("8FE6D9"), hexc("1B7F73"), hexc("1A3438")),
    "camp": (hexc("C99A68"), hexc("E2BB86"), HIDE_DK, LACE, OCHRE, PAINT_RED, hexc("A24A33"), hexc("4E1A10"), hexc("9C7A56")),
}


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


def run():
    panels = {"specimen": specimen_panel, "nest": nest_panel, "journal": journal_panel, "pool": pool_panel, "camp": camp_panel}
    cards = {"specimen": specimen_card, "nest": nest_card, "journal": journal_card, "pool": pool_card, "camp": camp_card}
    for skin in SKINS:
        save(panels[skin](), skin + "_panel", 8)
        save(cards[skin](), skin + "_card", 4)
        save(cards[skin](selected=True), skin + "_card_selected", 4)
        face, lt, dk, outline, hover, pface, plt, pdk, dis = SKINS[skin]
        save(flat_button(24, 20, face, lt, dk, outline), skin + "_button", 4)
        save(flat_button(24, 20, face, lt, dk, hover, ring=hover), skin + "_button_hover", 4)
        save(flat_button(24, 20, pface, plt, pdk, outline), skin + "_button_primary", 4)
        save(flat_button(24, 20, mix(pface, hexc("FFFFFF"), 0.2), plt, pdk, hover, ring=plt), skin + "_button_primary_hover", 4)
        save(flat_button(24, 20, dis, dis, dis, mix(outline, dis, 0.5)), skin + "_button_disabled", 4)
        save(flat_button(24, 16, dis, lt, dis, outline), skin + "_tab", 4)
        save(flat_button(24, 16, face, lt, face, outline, ring=None), skin + "_tab_selected", 4)
        # A title plate: the card shape, a little taller, with the hover colour as a double rule.
        save(flat_button(48, 20, pface, plt, pdk, outline), skin + "_plate", (8, 5, 8, 5))


if __name__ == "__main__":
    run()
    print("themes written")
