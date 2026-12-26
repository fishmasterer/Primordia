"""The Nest's skin and pictures ("night hollow", Nest system design v4): a night-blue panel in a woven straw rim, eggshell
cards, dark wells, slate rows, role medals, the Nest at dusk, and a small picture of each kind of country.

Writes nest_* sprites into textures/gui/sprites/tidepool/. Run by make_ui.py, or on its own.
The approved mock-ups are primordia/art-design/nest-storage/v4-*.png in the project files.
"""
import math
import os
import random

from PIL import Image, ImageDraw

from make_ui_ornate import OUT, save

NIGHT, NIGHT2, WELL, WELLHI = 0x13222B, 0x1B303A, 0x0C171D, 0x24404B
SHELL, SHELL2, SHELLEDGE = 0xF4EBD6, 0xE9DCC0, 0xBFA982
STRAW, STRAWD, EMBER, EMBERD = 0xF2C14E, 0xB8862B, 0xE8743B, 0xA8461F
BERRY = 0xE0566E
STRANDS = [0xE6C06E, 0x9C7132, 0xD2A452, 0x7A5527]
ROLES = {"guard": 0x5B7C99, "hauler": 0xB07A3C, "gatherer": 0xC9A227, "hunter": 0xB5473C, "builder": 0x7D8A91,
         "scout": 0x7E6BC9, "healer": 0x4FA36A}
# The jobs only a tribe or a town has: their medals stand beside the Nest's on the town's Jobs and People pages.
TOWN_ROLES = {"miner": 0x6B6F78, "trader": 0x3F9A8C, "crier": 0xC76B98, "fisher": 0x4A8FC0, "earthworks": 0x8A6238}


def C(h, a=255):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, a)


def new(w, h):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def rr(im, x, y, w, h, fill, edge=None):
    """A rounded rectangle with two-pixel corners, and an optional one-pixel edge."""
    d = ImageDraw.Draw(im)

    def body(x, y, w, h, col):
        d.rectangle((x + 2, y, x + w - 3, y + h - 1), fill=col)
        d.rectangle((x, y + 2, x + w - 1, y + h - 3), fill=col)
        for p in ((x + 1, y + 1), (x + w - 2, y + 1), (x + 1, y + h - 2), (x + w - 2, y + h - 2)):
            d.point(p, fill=col)

    if edge is not None:
        body(x, y, w, h, C(edge))
        x, y, w, h = x + 1, y + 1, w - 2, h - 2
    body(x, y, w, h, C(fill))


def bar(im, x0, y0, x1, y1, col):
    ImageDraw.Draw(im).rectangle((x0, y0, x1 - 1, y1 - 1), fill=C(col))


# ---- frames ----------------------------------------------------------------------------------------------------

def panel(w=64, h=64):
    im = new(w, h)
    rr(im, 0, 0, w, h, 0x8A6238, 0x2A1A0C)
    rr(im, 1, 1, w - 2, h - 2, 0xB98A45, 0x8A6238)
    rnd, d = random.Random(3), ImageDraw.Draw(im)
    for i in range(2, w - 3, 2):
        for yy in (2, h - 4):
            o = rnd.randint(0, 1)
            d.line((i, yy + o, i, yy + 1), fill=C(rnd.choice(STRANDS)))
    for j in range(2, h - 3, 2):
        for xx in (2, w - 4):
            o = rnd.randint(0, 1)
            d.line((xx + o, j, xx + 1, j), fill=C(rnd.choice(STRANDS)))
    rr(im, 4, 4, w - 8, h - 8, NIGHT, 0x070D10)
    return im


def card(selected=False, w=48, h=48):
    im = new(w, h)
    rr(im, 0, 0, w, h, SHELL, STRAW if selected else SHELLEDGE)
    if selected:
        rr(im, 1, 1, w - 2, h - 2, SHELL, STRAWD)
    bar(im, 2, h - 3, w - 2, h - 2, SHELL2)
    return im


def well(alert=False, w=24, h=24):
    im = new(w, h)
    rr(im, 0, 0, w, h, WELL, BERRY if alert else 0x091216)
    if not alert:
        bar(im, 2, h - 2, w - 2, h - 1, WELLHI)
    return im


def slate(state="", w=24, h=24):
    im = new(w, h)
    face, edge = {"": (0x1F3540, 0x2E4C58), "selected": (0x2B4753, STRAW), "dim": (0x162830, 0x0F1C22)}[state]
    rr(im, 0, 0, w, h, face, edge)
    return im


def button(face, edge, top=None, foot=None, w=24, h=20):
    im = new(w, h)
    rr(im, 0, 0, w, h, face, edge)
    if top is not None:
        bar(im, 2, 1, w - 2, 2, top)
    if foot is not None:
        bar(im, 2, h - 3, w - 2, h - 1, foot)
    return im


def plate(w=48, h=19):
    im = new(w, h)
    rr(im, 0, 0, w, h, STRAW, 0x2A1A0C)
    rr(im, 1, 1, w - 2, h - 2, STRAW, 0xFBE08E)
    bar(im, 2, h - 4, w - 2, h - 2, 0xD7A236)
    return im


def tab(selected=False, w=24, h=15):
    im = new(w, h)
    if selected:
        rr(im, 0, 0, w, h, SHELL, STRAW)
        bar(im, 2, h - 2, w - 2, h - 1, STRAW)
    else:
        rr(im, 0, 0, w, h, NIGHT2, 0x2E4C58)
    return im


# ---- medals and small pictures -----------------------------------------------------------------------------------

def medal(role, dim=False, icon=None):
    """A role's 9x9 mark on a 15 px disc of the role's colour."""
    im = new(15, 15)
    d = ImageDraw.Draw(im)
    d.ellipse((0, 0, 14, 14), fill=C(0x0A1318))
    d.ellipse((1, 1, 13, 13), fill=C(0x33444B if dim else {**ROLES, **TOWN_ROLES}.get(role, 0xD9762E)))
    if not dim:
        d.arc((2, 2, 12, 12), 200, 300, fill=(255, 255, 255, 90))
    if role in MARKS:
        icon = bitmap(*MARKS[role])
    else:
        icon = Image.open(os.path.join(OUT, (icon or "icon_role_" + role) + ".png")).convert("RGBA")
    if dim:
        icon = icon.convert("LA").convert("RGBA")
        icon.putalpha(icon.getchannel("A").point(lambda v: int(v * 0.45)))
    im.alpha_composite(icon, (3, 3))
    return im


BED = (["............", "............", ".kkkk.......", "kyYYyk......", "kYyyYkkkkkk.", "kyyyyyYyyYyk", "kYyyYyyyYyyk",
        "kkkkkkkkkkkk", "kbbbbbbbbbbk", ".k........k.", "............", "............"],
       {"k": 0x3B2616, "y": 0xE2B93B, "Y": 0xF4D878, "b": 0x8A6238})


# 9x9 marks of the jobs that have no icon of their own: a fish, and a spade.
MARKS = {
    "fisher": ([".........", "...kkk...", ".kkwwwk.k", "kwwwwwwkw", "wkwwwwwww", "kwwwwwwkw", ".kkwwwk.k", "...kkk...", "........."],
               {"k": 0x2A2216, "w": 0xF3E6C6}),
    "earthworks": (["......kkk", "......kbk", ".....kbkk", "..kkkbk..", ".kwwbk...", "kwwwwk...", "kwwwwk...", "kwwwk....", ".kkk....."],
                   {"k": 0x2A2216, "w": 0xD8DEE2, "b": 0xC89A5A}),
}


def bitmap(rows, pal):
    im = new(len(rows[0]), len(rows))
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch in pal:
                im.putpixel((x, y), C(pal[ch]))
    return im


# ---- the Nest at dusk --------------------------------------------------------------------------------------------

SCENE_W, SCENE_H = 198, 126


def ridge(i):
    return 58 - int(9 * math.sin(i / 23.0) + 5 * math.sin(i / 9.0 + 1))


def clipped(im):
    mask = new(im.width, im.height)
    rr(mask, 1, 1, im.width - 2, im.height - 2, 0xFFFFFF)
    out = new(im.width, im.height)
    out.paste(im, (0, 0), mask.getchannel("A"))
    return out


def scene():
    """The dusk scene in two layers: everything behind the creatures, and the front of the twig rim over their feet."""
    w, h = SCENE_W, SCENE_H
    back, rnd = new(w, h), random.Random(11)
    d = ImageDraw.Draw(back)
    for j in range(h):
        t = j / h
        d.line((0, j, w, j), fill=(int(14 + 30 * t), int(26 + 40 * t), int(40 + 34 * t), 255))
    stars = new(w, h)
    for _ in range(34):
        stars.putpixel((rnd.randint(3, w - 4), rnd.randint(3, 44)), (244, 235, 214, rnd.choice([110, 170, 255])))
    back.alpha_composite(stars)
    d.ellipse((w - 30, 8, w - 18, 20), fill=(248, 240, 214, 255))
    d.ellipse((w - 27, 7, w - 16, 18), fill=(19, 34, 50, 255))
    d.polygon([(1, 62)] + [(1 + i, ridge(i)) for i in range(0, w - 1, 3)] + [(w - 2, 62), (w - 2, h), (1, h)], fill=(24, 52, 56, 255))
    for tx in (14, 26, w - 44, w - 58, 40):
        th, by = rnd.randint(9, 15), ridge(tx) + 2
        d.polygon([(tx, by - th), (tx - 4, by + 2), (tx + 4, by + 2)], fill=(16, 40, 44, 255))
    d.ellipse((-20, 60, w + 20, h + 40), fill=(38, 68, 50, 255))
    for _ in range(70):
        d.point((rnd.randint(3, w - 4), rnd.randint(72, h - 4)), fill=rnd.choice([(58, 94, 62, 255), (30, 56, 42, 255), (84, 122, 70, 255)]))
    cx, x0, y0, x1, y1 = w // 2, 14, 66, w - 15, h - 6
    for k in range(9):
        glow = new(w, h)
        ImageDraw.Draw(glow).ellipse((x0 - 18 + k * 5, y0 - 14 + k * 3, x1 + 18 - k * 5, y1 + 8 - k * 2), fill=(242, 160, 70, 7 + k * 2))
        back.alpha_composite(glow)
    d = ImageDraw.Draw(back)
    d.ellipse((x0, y0, x1, y1), fill=(60, 40, 22, 255))
    d.ellipse((x0 + 1, y0 + 1, x1 - 1, y1 - 2), fill=(122, 86, 46, 255))
    d.ellipse((x0 + 9, y0 + 5, x1 - 9, y1 - 9), fill=(44, 28, 16, 255))
    d.ellipse((x0 + 16, y0 + 9, x1 - 16, y1 - 13), fill=(70, 48, 28, 255))

    def twigs(im, n, side):
        dd = ImageDraw.Draw(im)
        for _ in range(n):
            a = rnd.uniform(0.05, math.pi - 0.05) * side
            rx, ry, depth = (x1 - x0) / 2, (y1 - y0) / 2, rnd.uniform(0.5, 7.5 if side > 0 else 4)
            px, py = int(cx + math.cos(a) * (rx - min(depth, 5))), int((y0 + y1) / 2 + math.sin(a) * (ry - depth))
            ln, sl = rnd.randint(2, 6), rnd.choice([-1, 0, 0, 1])
            col = rnd.choice([(156, 113, 50), (210, 164, 82), (90, 60, 30), (230, 192, 110), (122, 85, 39)])
            dd.line((px - ln, py - sl, px + ln, py + sl), fill=col + (255,))

    twigs(back, 120, -1)
    for _ in range(40):
        a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(0, 0.7)
        d.point((int(cx + math.cos(a) * r * (x1 - x0) / 2), int((y0 + y1) / 2 - 3 + math.sin(a) * r * (y1 - y0) / 2)),
                fill=rnd.choice([(120, 90, 56, 255), (244, 235, 214, 255), (226, 185, 59, 255)]))
    d.ellipse((cx - 34, 92, cx + 34, 102), fill=(30, 18, 10, 255))
    front = new(w, h)
    twigs(front, 200, 1)
    framed = new(w, h)
    rr(framed, 0, 0, w, h, 0x0E1A24, 0x070D10)
    framed.alpha_composite(clipped(back))
    return framed, clipped(front)


# ---- the country a Nest stands in ---------------------------------------------------------------------------------

def land(kind, w=52, h=36):
    im, rnd = new(w, h), random.Random(sum(map(ord, kind)))
    d = ImageDraw.Draw(im)
    sky = {"plains": (124, 178, 196), "forest": (96, 150, 150), "peaks": (150, 170, 196), "desert": (232, 196, 140), "snow": (176, 196, 214),
           "swamp": (112, 132, 110), "jungle": (98, 164, 140), "savanna": (222, 178, 112), "sea": (130, 190, 216), "badlands": (232, 160, 104),
           "nether": (70, 16, 18), "end": (22, 14, 34), "caves": (30, 32, 42)}[kind]
    for j in range(h):
        t = j / h
        d.line((0, j, w, j), fill=(min(255, int(sky[0] + 40 * t)), min(255, int(sky[1] + 30 * t)), min(255, int(sky[2] + 10 * t)), 255))

    def ground(y, col):
        d.rectangle((0, y, w, h), fill=col + (255,))

    def flecks(n, y, *cols):
        for _ in range(n):
            d.point((rnd.randint(3, w - 4), rnd.randint(y, h - 4)), fill=rnd.choice(cols) + (255,))

    def trees(step, lo, hi, trunk, *leaves):
        for tx in range(4, w - 3, step):
            th = rnd.randint(lo, hi)
            d.rectangle((tx, 20, tx + 1, 26), fill=trunk + (255,))
            d.ellipse((tx - 4, 24 - th, tx + 5, 21), fill=rnd.choice(leaves) + (255,))

    def peak(a, top, b, base, col, cap):
        d.polygon([(a, base), (top[0], top[1]), (b, base)], fill=col + (255,))
        d.polygon([(top[0], top[1]), (top[0] - 4, top[1] + 6), (top[0] + 4, top[1] + 6)], fill=cap + (255,))

    if kind == "plains":
        ground(22, (122, 170, 86)); d.ellipse((1, 17, 38, 36), fill=(138, 186, 96, 255)); ground(28, (108, 156, 78)); flecks(8, 24, (244, 216, 120))
    elif kind == "forest":
        ground(24, (52, 96, 60)); trees(7, 13, 19, (240, 236, 224), (70, 130, 70), (88, 150, 78), (56, 110, 64))
    elif kind == "jungle":
        ground(24, (44, 104, 48)); trees(5, 16, 22, (92, 66, 40), (46, 128, 52), (64, 150, 60), (38, 106, 50))
    elif kind == "swamp":
        ground(24, (58, 78, 58)); trees(11, 12, 16, (70, 52, 38), (74, 98, 56), (88, 108, 62)); d.ellipse((8, 27, 40, 34), fill=(70, 94, 92, 255))
    elif kind == "savanna":
        ground(24, (190, 164, 84))
        for tx in (10, 38):
            d.rectangle((tx, 14, tx + 1, 25), fill=(110, 80, 56, 255)); d.ellipse((tx - 8, 10, tx + 9, 16), fill=(120, 136, 62, 255))
        flecks(10, 26, (214, 190, 110), (160, 134, 66))
    elif kind == "desert":
        ground(24, (222, 190, 124)); d.ellipse((14, 17, 62, 40), fill=(234, 204, 140, 255)); ground(30, (210, 176, 110))
        d.rectangle((9, 14, 11, 27), fill=(86, 128, 70, 255)); d.rectangle((6, 18, 8, 19), fill=(86, 128, 70, 255)); d.rectangle((12, 16, 14, 17), fill=(86, 128, 70, 255))
    elif kind == "badlands":
        ground(26, (184, 98, 56))
        for x, t, b in ((4, 10, 20), (24, 14, 46)):
            for j in range(t, 28):
                d.line((x, j, b, j), fill=((206, 122, 72, 255), (232, 182, 128, 255), (160, 80, 52, 255))[(j // 3) % 3])
    elif kind == "snow":
        ground(24, (232, 240, 246)); d.ellipse((20, 18, 60, 40), fill=(244, 249, 252, 255))
        for tx in (8, 16, 44):
            d.polygon([(tx, 10), (tx - 5, 25), (tx + 5, 25)], fill=(58, 92, 84, 255)); d.polygon([(tx, 10), (tx - 2, 15), (tx + 2, 15)], fill=(244, 249, 252, 255))
    elif kind == "peaks":
        peak(1, (16, 8), 30, 30, (120, 126, 136), (240, 244, 248)); peak(20, (38, 5), 60, 30, (146, 152, 162), (240, 244, 248)); ground(29, (98, 104, 112))
    elif kind == "sea":
        ground(18, (64, 128, 168)); flecks(10, 20, (150, 204, 224), (92, 156, 190)); d.ellipse((-6, 26, 58, 46), fill=(228, 208, 152, 255))
    elif kind == "nether":
        ground(25, (96, 32, 32)); d.rectangle((0, 28, 14, h), fill=(236, 120, 40, 255))
        for x in (6, 20, 33, 45):
            d.polygon([(x - 4, 0), (x + 4, 0), (x, rnd.randint(6, 13))], fill=(60, 18, 20, 255))
        flecks(8, 27, (140, 52, 44))
    elif kind == "end":
        flecks(12, 2, (120, 90, 160), (80, 60, 110)); d.ellipse((4, 24, 48, 44), fill=(220, 222, 160, 255))
        d.rectangle((38, 8, 40, 26), fill=(40, 26, 56, 255))
    elif kind == "caves":
        ground(26, (74, 78, 86))
        for x in (8, 22, 40):
            d.polygon([(x - 4, 0), (x + 4, 0), (x, rnd.randint(8, 15))], fill=(66, 70, 78, 255))
        flecks(10, 6, (110, 220, 210), (90, 94, 104))
    framed = new(w, h)
    rr(framed, 0, 0, w, h, 0x0E1A24, 0x070D10)
    framed.alpha_composite(clipped(im))
    framed.alpha_composite(Image.open(os.path.join(OUT, "nest_home.png")).convert("RGBA"), (w // 2 - 8, h - 19))
    return framed


LANDS = ("plains", "forest", "peaks", "desert", "snow", "swamp", "jungle", "savanna", "sea", "badlands", "nether", "end", "caves")


def run():
    save(panel(), "nest_panel", 6)
    save(card(), "nest_card", 5)
    save(card(True), "nest_card_selected", 5)
    save(well(), "nest_well", 3)
    save(well(True), "nest_well_alert", 3)
    save(slate(), "nest_slate", 3)
    save(slate("selected"), "nest_slate_selected", 3)
    save(slate("dim"), "nest_slate_dim", 3)
    save(plate(), "nest_plate", 5)
    save(tab(), "nest_tab", 3)
    save(tab(True), "nest_tab_selected", 3)
    save(button(0xFBF5E6, SHELLEDGE, None, SHELL2), "nest_button", 4)
    save(button(0xFFFFFF, STRAW, None, SHELL2), "nest_button_hover", 4)
    save(button(STRAW, STRAWD, 0xFBE08E, 0xD7A236), "nest_button_primary", 4)
    save(button(0xFAD26C, 0xFFF2C0, 0xFFF2C0, 0xD7A236), "nest_button_primary_hover", 4)
    save(button(0xD9CCB0, SHELLEDGE), "nest_button_disabled", 4)
    # Two more button faces: ember for Evolve, night for the quiet ones on the dark panel.
    save(button(EMBER, EMBERD, 0xF59A62, 0xC25A28), "nest_ember_button_primary", 4)
    save(button(0xF08850, 0xFBE08E, 0xFBB888, 0xC25A28), "nest_ember_button_primary_hover", 4)
    save(button(0x5A4438, 0x3A2A22), "nest_ember_button_disabled", 4)
    save(button(WELLHI, 0x3B5A66, 0x2E4F5C), "nest_night_button", 4)
    save(button(0x2E4F5C, STRAW, 0x3B5A66), "nest_night_button_hover", 4)
    save(button(0x162830, 0x24404B), "nest_night_button_disabled", 4)
    for role in [*ROLES, *TOWN_ROLES]:
        save(medal(role), "nest_medal_" + role)
        save(medal(role, True), "nest_medal_" + role + "_dim")
    save(medal("might", icon="icon_attack"), "nest_medal_might")
    save(bitmap(*BED), "nest_bed")
    back, front = scene()
    save(back, "nest_scene")
    save(front, "nest_scene_front")
    for kind in LANDS:
        save(land(kind), "nest_land_" + kind)


if __name__ == "__main__":
    run()
    print("nest skin written")
