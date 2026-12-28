"""How each maker fits out the rooms of its ships (Inside.java): the textures, models and block states of walls, decks, lamps and
windows, and what is fixed to them. make_ship_rooms.py runs this. All of it is drawn here, after the feel of five real sets of rooms.

A wall's model looks north: its room is to the north of it. What is fixed to it stands out into the room by a few pixels, which
nobody bumps into, so it takes no room from what players place.
"""
import random

STYLES = ("iron", "dome", "parlour", "lantern", "works")
# The same names as in make_ship_rooms: that makes the furniture with them.
COLOURS = {
    "iron": dict(CREAM=0xC4C6C8, CREAM_LIGHT=0xD6D8DA, CREAM_DARK=0xA4A7AC, SEAM=0x7C8086, CHAR=0x383A41, CHAR_LIGHT=0x4C4F58, CHAR_DARK=0x2A2C32, INK=0x1A1B20,
                 ORANGE=0xA8322C, ORANGE_DARK=0x74201D, WOOD=0x6A6E76, WOOD_LIGHT=0x7E828A, WOOD_DARK=0x4C5058, HIDE=0x8A302C, HIDE_LIGHT=0xA2423C, HIDE_DARK=0x64201E),
    "dome": dict(CREAM=0xE2E5E4, CREAM_LIGHT=0xF2F4F2, CREAM_DARK=0xC6CBCC, SEAM=0x98A0A4, CHAR=0x27334C, CHAR_LIGHT=0x384764, CHAR_DARK=0x1C2538, INK=0x131926,
                 ORANGE=0xDA8A3C, ORANGE_DARK=0xA4622A, WOOD=0xB4BCC2, WOOD_LIGHT=0xC8CED2, WOOD_DARK=0x8A939A, HIDE=0x62865A, HIDE_LIGHT=0x7A9E70, HIDE_DARK=0x476442),
    "parlour": dict(CREAM=0xE0E2DE, CREAM_LIGHT=0xF0F1EC, CREAM_DARK=0xC2C7C4, SEAM=0x8E9694, CHAR=0x454650, CHAR_LIGHT=0x5A5C66, CHAR_DARK=0x34353D, INK=0x212228,
                    ORANGE=0xDCAA3E, ORANGE_DARK=0xA67C28, WOOD=0x7E9092, WOOD_LIGHT=0x94A5A6, WOOD_DARK=0x5E6E70, HIDE=0xBCA47E, HIDE_LIGHT=0xD0BA94, HIDE_DARK=0x927D5C),
    "lantern": dict(CREAM=0xDEDCD4, CREAM_LIGHT=0xEEECE6, CREAM_DARK=0xC0BDB4, SEAM=0x8C8A84, CHAR=0x34353C, CHAR_LIGHT=0x4A4C54, CHAR_DARK=0x26272D, INK=0x18191D,
                    ORANGE=0xE2B22E, ORANGE_DARK=0xA8821E, WOOD=0x9C988E, WOOD_LIGHT=0xB2AEA4, WOOD_DARK=0x747067, HIDE=0xB4342E, HIDE_LIGHT=0xCC4A42, HIDE_DARK=0x82221E),
    "works": dict(CREAM=0x74726E, CREAM_LIGHT=0x8A8882, CREAM_DARK=0x5A5854, SEAM=0x3C3B3A, CHAR=0x26272C, CHAR_LIGHT=0x3A3B42, CHAR_DARK=0x1A1B1F, INK=0x101114,
                  ORANGE=0xE0882A, ORANGE_DARK=0x9C5A1A, WOOD=0x5C5046, WOOD_LIGHT=0x706256, WOOD_DARK=0x413830, HIDE=0xD8661E, HIDE_LIGHT=0xEC8038, HIDE_DARK=0x9A4614),
}
LAMPS = {"iron": 0xFFF1DC, "dome": 0xE6F6FF, "parlour": 0xFFF6E0, "lantern": 0xFBFBF4, "works": 0xFFD08A}
SCREENS = {"iron": 0x7CC8D8, "dome": 0x5CC4E8, "parlour": 0x8AD8D0, "lantern": 0x58E0D0, "works": 0x66D4F0}
LIVE = ("outside", "cargo", "journey")  # the wall screens (Inside.Detail)
HEIGHTS = ("ship_wall_low", "ship_wall", "ship_wall_high")
DECKS = ("ship_deck", "ship_deck_cockpit", "ship_deck_cabin", "ship_deck_hold", "ship_deck_engine")
TURNS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))
SIX = ("plain",) + STYLES


def hazard(t, y0, y1, a, b):
    for y in range(y0, y1 + 1):
        for x in range(16):
            t.box(x, y, x, y, a if (x + y) % 8 < 4 else b)
    return t


def walls(r, n, c):
    """The three heights of a maker's wall."""
    T, W, L, D, S, K, KL, KD, I, A, AD = r.Tile, *(c[k] for k in ("CREAM", "CREAM_LIGHT", "CREAM_DARK", "SEAM", "CHAR", "CHAR_LIGHT", "CHAR_DARK", "INK", "ORANGE", "ORANGE_DARK"))
    low, mid, high = T(W, 3, 41), T(W, 3, 42), T(W, 3, 43)
    if n == "iron":  # riveted plates with a sunken panel, a dark foot and a red line
        for t, y0, y1 in ((mid, 0, 15), (low, 0, 8), (high, 6, 15)):
            t.box(0, y0, 0, y1, S).box(15, y0, 15, y1, D).box(1, y0, 1, y1, L)
        mid.box(3, 1, 12, 14, D).box(4, 2, 12, 14, W).box(4, 14, 12, 14, L).box(12, 2, 12, 13, L)
        for x, y in ((2, 0), (13, 0), (2, 15), (13, 15)): mid.box(x, y, x, y, S)
        low.box(0, 9, 15, 9, A).box(0, 10, 15, 15, K).box(0, 10, 15, 10, KL).box(3, 12, 12, 13, KD)
        high.box(0, 0, 15, 5, K).box(0, 5, 15, 5, KD).box(0, 6, 15, 6, S)
    elif n == "dome":  # white quilting, a pillow to every eight pixels
        for t, y0 in ((mid, 0), (low, 0), (high, 4)):
            for by in range(y0 - y0 % 8, 16, 8):
                for bx in (0, 8):
                    for y in range(8):
                        for x in range(8):
                            if not y0 <= by + y < 16: continue
                            e = min(x, y, 7 - x, 7 - y)
                            t.box(bx + x, by + y, bx + x, by + y, S if e == 0 and (x == 0 or y == 0) else D if e == 0 else L if x + y < 6 else D if x + y > 10 else W)
        low.box(0, 10, 15, 15, K).box(0, 10, 15, 10, KL).box(0, 9, 15, 9, S)
        high.box(0, 0, 15, 3, L).box(0, 3, 15, 3, S)
    elif n == "parlour":  # tall smooth panels of grey green between white strips, a yellow line along the floor
        G = c["WOOD"]
        for t in (mid, low, high): t.box(0, 0, 0, 15, S).box(1, 0, 2, 15, L).box(13, 0, 15, 15, W).box(3, 0, 12, 15, G).box(3, 0, 3, 15, c["WOOD_DARK"]).box(12, 0, 12, 15, c["WOOD_LIGHT"])
        mid.box(5, 7, 10, 7, c["WOOD_DARK"]).box(5, 8, 10, 8, c["WOOD_LIGHT"])
        low.box(0, 9, 15, 15, W).box(0, 9, 15, 9, S).box(0, 11, 15, 11, A).box(0, 15, 15, 15, D)
        high.box(0, 0, 15, 4, K).box(0, 5, 15, 5, KD)
    elif n == "lantern":  # off-white between dark ribs, dark grilles above
        for t in (mid, low, high): t.box(0, 0, 2, 15, K).box(0, 0, 0, 15, KL).box(2, 0, 2, 15, KD).box(3, 0, 3, 15, D).box(15, 0, 15, 15, D)
        mid.box(3, 7, 15, 7, D).box(3, 8, 15, 8, L)
        low.box(3, 10, 15, 15, KD).box(3, 10, 15, 10, S)
        for y in (12, 14): low.box(4, y, 14, y, KL)
        high.box(0, 0, 15, 6, KD)
        for y in (1, 3, 5): high.box(3, y, 14, y, KL)
    else:  # works: dark ribbed plates, scuffed, a line of amber and black at the foot
        for t in (mid, low, high):
            t.box(0, 0, 0, 15, I).box(1, 0, 1, 15, L).box(15, 0, 15, 15, D)
            for y in range(1, 16, 4): t.box(3, y, 13, y, D).box(3, y + 1, 13, y + 1, L)
        q = random.Random(7)
        for t in (mid, low):
            for _ in range(9):
                x, y = q.randrange(3, 13), q.randrange(0, 9); t.box(x, y, x + q.randrange(2), y, 0x7A4E32)
        hazard(low.box(0, 9, 15, 15, K), 11, 13, A, I).box(0, 9, 15, 9, I)
        high.box(0, 0, 15, 5, K).box(0, 5, 15, 5, I)
    for t, name in ((low, "ship_wall_low"), (mid, "ship_wall"), (high, "ship_wall_high")): t.save(name + "_" + n)


def floors(r, n, c):
    """The ceiling, the five decks and what is now and then let into them, the lamp."""
    T, W, L, D, S, K, KL, KD, I, A, AD = r.Tile, *(c[k] for k in ("CREAM", "CREAM_LIGHT", "CREAM_DARK", "SEAM", "CHAR", "CHAR_LIGHT", "CHAR_DARK", "INK", "ORANGE", "ORANGE_DARK"))
    t = T(W if n == "dome" else K, 3, 44)
    if n == "dome":
        t.box(0, 0, 15, 0, S).box(0, 0, 0, 15, S).box(3, 3, 12, 12, D).box(4, 4, 12, 12, W)
    else:
        t.box(0, 0, 15, 0, I).box(0, 1, 15, 1, KL).box(0, 0, 0, 15, KD)
        for y in (4, 7, 10, 13): t.box(2, y, 13, y, KD if n != "parlour" else KL)
    t.save("ship_ceiling_" + n)
    light = n in ("parlour", "lantern")  # whose floors are white
    base, line, lit = (W, S, L) if light else (K, I, KL)

    def plate(seed, bolts=True):
        t = T(base, 2 if light else 3, seed).box(0, 0, 15, 0, line).box(0, 0, 0, 15, line).box(1, 1, 15, 1, lit)
        if bolts:
            for x, y in ((3, 3), (13, 3), (3, 13), (13, 13)): t.box(x, y, x, y, line)
        return t

    def tread(seed):
        t = T(K, 2, seed).box(0, 0, 15, 0, I).box(0, 0, 0, 15, I)
        for y in range(2, 16, 3):
            for x in range(1 + y % 2 * 2, 15, 4): t.box(x, y, x + 1, y, KL)
        return t

    def grille(t):
        for x0 in (2, 9):
            for y0 in (2, 9): t.box(x0, y0, x0 + 5, y0 + 5, I).box(x0 + 1, y0 + 1, x0 + 4, y0 + 4, KD)
        return t

    plain = {"iron": tread, "dome": plate, "parlour": plate, "lantern": plate, "works": plate}[n]
    plain(45).save("ship_deck_" + n)
    if n in ("iron", "works"): t = tread(46)
    else: t = T(K if n != "lantern" else 0x8E929A, 2, 46).box(0, 0, 15, 0, KD).box(0, 0, 0, 15, KD).box(0, 15, 15, 15, KL if n != "lantern" else 0xA2A6AE)
    t.save("ship_deck_cockpit_" + n)
    plain(47).save("ship_deck_cabin_" + n)
    (tread(48) if n != "parlour" else plate(48)).save("ship_deck_hold_" + n)
    grille(plate(49, False)).save("ship_deck_engine_" + n)
    t = plate(50, False)  # the odd plate among the rest
    if n == "iron": t.box(3, 3, 12, 12, I).box(4, 4, 11, 11, KL).box(6, 7, 9, 8, KD)
    elif n == "dome": t.box(2, 2, 13, 13, KL).box(3, 3, 12, 12, K).box(7, 6, 8, 9, L)
    elif n == "parlour": t.box(2, 2, 13, 2, A).box(2, 13, 13, 13, A).box(2, 3, 2, 12, A).box(13, 3, 13, 12, A).box(6, 6, 9, 9, D)
    elif n == "lantern": grille(t)
    else: hazard(t, 5, 10, A, I).box(0, 4, 15, 4, I).box(0, 11, 15, 11, I)
    t.save("ship_deck_odd_" + n)
    glow = LAMPS[n]
    t = T(K if n != "dome" else D, 2, 51)
    if n == "iron":
        for x, y in ((2, 2), (9, 2), (2, 9), (9, 9)): t.box(x, y, x + 4, y + 4, I).box(x + 1, y + 1, x + 3, y + 3, glow)
    elif n == "dome": t.box(1, 1, 14, 14, S).box(2, 2, 13, 13, glow)
    elif n == "parlour": t.box(1, 5, 14, 10, I).box(2, 6, 13, 9, glow)
    elif n == "lantern":
        for y in (1, 6, 11): t.box(1, y, 14, y + 3, I).box(2, y + 1, 13, y + 2, glow)
    else: t.box(3, 1, 12, 14, I).box(4, 2, 11, 13, glow).box(4, 5, 11, 5, AD).box(4, 10, 11, 10, AD)
    t.save("ship_lamp_" + n)


def gauges(r, n, c):
    """Two round dials over a row of switches: what a bank of instruments shows where no screen has anything to tell."""
    g, I = SCREENS[n], c["INK"]
    t = r.Tile(c["CHAR_DARK"], 2, 52)
    q = random.Random(n)
    for x0 in (1, 9):
        t.box(x0 + 1, 1, x0 + 4, 6, c["CREAM_LIGHT"]).box(x0, 2, x0 + 5, 5, c["CREAM_LIGHT"]).box(x0 + 2, 2, x0 + 3, 2, c["SEAM"]).box(x0 + 1, 4, x0 + 1, 4, c["SEAM"]).box(x0 + 4, 4, x0 + 4, 4, c["ORANGE"])
        dx = q.choice((-1, 0, 1))
        t.box(x0 + 2, 4, x0 + 3, 4, I).box(x0 + 2 + dx, 3, x0 + 2 + dx, 3, I)
    for i, x in enumerate((1, 4, 7, 10, 13)): t.box(x, 9, x + 1, 12, I).box(x, 9 if q.random() < 0.6 else 11, x + 1, 10 if q.random() < 0.6 else 12, c["CREAM_DARK"])
    for i, x in enumerate((2, 6, 10, 13)): t.box(x, 14, x, 14, (g, c["ORANGE"], g, c["CREAM_DARK"])[i])
    t.save("ship_screen_" + n)


# ---- what is fixed to walls and ceilings ---------------------------------------------------------------------------------

SWATCH = ("CREAM", "CREAM_LIGHT", "CREAM_DARK", "SEAM", "CHAR", "CHAR_LIGHT", "CHAR_DARK", "INK", "ORANGE", "ORANGE_DARK", "HIDE", "HIDE_DARK", "WOOD", "WOOD_LIGHT", "METAL", "LAMP")


def swatches(r, n, c):
    t = r.Tile(0, 0, 1)
    for i, k in enumerate(SWATCH):
        v = {"METAL": 0xA8ADB4, "LAMP": LAMPS[n]}.get(k) or c[k]
        q = random.Random(i)
        for y in range(4):
            for x in range(4):
                d = 0 if k == "LAMP" else q.randint(-4, 4)
                t.box(i % 4 * 4 + x, i // 4 * 4 + y, i % 4 * 4 + x, i // 4 * 4 + y, sum(max(0, min(255, (v >> s & 255) + d)) << s for s in (16, 8, 0)))
    t.save("ship_kit_" + n)


def box(x0, y0, z0, x1, y1, z1, colour, shade=True):
    """A box of one of the maker's colours, or with its gauges or its picture on its face."""
    i = SWATCH.index("INK" if colour in ("SCREEN", "PICTURE") else colour)
    uv = [i % 4 * 4 + 0.2, i // 4 * 4 + 0.2, i % 4 * 4 + 3.8, i // 4 * 4 + 3.8]
    faces = {f: {"texture": "#kit", "uv": uv} for f in ("north", "south", "east", "west", "up", "down")}
    if colour in ("SCREEN", "PICTURE"): faces["north"] = {"texture": "#" + colour.lower(), "uv": [0, 0, 16, 16]}
    if z1 >= 0 and z0 < 0: del faces["south"]  # against the wall
    e = {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}
    if colour in ("SCREEN", "LAMP"): e["neoforge_data"] = {"block_light": 13, "sky_light": 13}
    if colour == "LAMP" or not shade: e["shade"] = False
    return e


def live(n, h):
    """The frame of a wall screen, which goes on over the block beside it. What it shows is drawn in the game (PanelRenderer.java)."""
    k = {"iron": "CREAM_DARK", "dome": "CREAM", "parlour": "CHAR", "lantern": "CREAM", "works": "CHAR_DARK"}.get(n, "CHAR")
    return [box(0, -1.2, -1, 16, 17.2, 0, k), box(0, -1.8, -1.6, 16, -0.6, 0, "ORANGE" if n in ("iron", "works") else "CHAR_LIGHT"), box(0, 16.6, -1.6, 16, 17.8, 0, "CHAR_LIGHT")]


def shelf(n, h):
    """A shelf with a rail and a few of the crew's things on it: books, a mug, a box."""
    k = {"iron": "METAL", "dome": "CREAM", "parlour": "WOOD_LIGHT", "lantern": "CREAM_DARK"}.get(n, "WOOD")
    out = [box(0.5, 2, -4, 15.5, 3, 0, k), box(0.5, 4.6, -4, 15.5, 5.1, -3.6, "CHAR_LIGHT"), box(0.5, 3, -4, 1, 5.1, -3.5, "CHAR_LIGHT"), box(15, 3, -4, 15.5, 5.1, -3.5, "CHAR_LIGHT"), box(1, 14, -0.8, 15, 14.6, 0, k)]
    x = 1.6
    for w, y, c in ((1.2, 6.5, "ORANGE"), (1, 7, "HIDE"), (1.4, 6, "CREAM_LIGHT"), (0.9, 7.2, "WOOD"), (1.2, 6.3, "CHAR_LIGHT")):
        out.append(box(round(x, 2), 3, -3.2, round(x + w, 2), 3 + y, -0.4, c)); x += w + 0.1
    return out + [box(8.6, 3, -3, 10.8, 5.8, -0.9, "CREAM_LIGHT"), box(10.8, 3.8, -2.2, 11.4, 5.2, -1.7, "CREAM_LIGHT"), box(12, 3, -3, 14.6, 6.4, -0.6, "WOOD"), box(12, 5, -3.2, 14.6, 5.5, -3, "ORANGE")]


def burst(n, h):
    """A panel a hit blew open: a scorched hole with its cover bent off, torn cables and a red light behind."""
    return [box(1.5, 1.5, -0.6, 14.5, 14.5, 0, "INK"), box(3, 3, -0.9, 13, 13, -0.6, "CHAR_DARK"), box(5.5, 6, -1.1, 10.5, 10, -0.9, "ORANGE_DARK", False), box(6.8, 7.2, -1.3, 9.2, 8.8, -1.1, "LAMP"),
            box(0.5, 2, -3.4, 2.5, 13, 0, "CHAR_LIGHT"), box(13.5, 5, -4.4, 15.5, 14.5, 0, "CHAR_LIGHT"), box(3, 13.5, -2.6, 12, 15.5, 0, "CHAR_LIGHT"), box(4, 0.5, -1.8, 9, 2.4, 0, "CHAR_LIGHT"),
            box(4, 1.5, -2.6, 4.8, 9, -1.8, "ORANGE"), box(7.2, 3.5, -3, 8, 8, -2.2, "METAL"), box(10.4, 2.2, -2.4, 11.2, 11, -1.6, "ORANGE"), box(10.4, 1.4, -4, 11.2, 2.2, -1.6, "ORANGE")]


def picture(n, h):
    """A framed view of a world over the sea, a different sky for each maker."""
    k = {"iron": "METAL", "dome": "WOOD_LIGHT", "parlour": "WOOD_LIGHT", "lantern": "CHAR", "works": "WOOD"}.get(n, "WOOD")
    return [box(1.5, 2.5, -1, 14.5, 13.5, 0, k), box(2.5, 3.5, -1.2, 13.5, 12.5, -1, "PICTURE")]


def pictures(r, n, c):
    sky = {"iron": (0xD88A5A, 0xF0C080), "dome": (0x3A6EA8, 0x8CC4E4), "parlour": (0x5A4A8A, 0xD898B0), "lantern": (0x163048, 0x3C8C98), "works": (0x7A2E22, 0xE8A040)}[n]
    mix = lambda a, b, k: sum(int((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s for s in (16, 8, 0))
    t = r.Tile(sky[0], 0, 53)
    for y in range(10): t.box(0, y, 15, y, mix(sky[0], sky[1], y / 9))
    t.box(10, 1, 12, 5, 0xF4E8D0).box(9, 2, 13, 4, 0xF4E8D0).box(12, 2, 13, 4, 0xC8B498)  # its moon
    q, top = random.Random(n + "hills"), 8
    for x in range(16):
        top = max(5, min(9, top + q.choice((-1, 0, 0, 1))))
        t.box(x, top, x, 10, mix(sky[0], 0x101820, 0.6))
    for y in range(11, 16): t.box(0, y, 15, y, mix(sky[1], 0x103040, 0.35 + (y - 11) * 0.1))
    for i in range(6): t.box(q.randrange(1, 12), 11 + i % 5, q.randrange(12, 15), 11 + i % 5, mix(sky[1], 0xFFFFFF, 0.25)) if i % 2 else None
    t.save("ship_picture_" + n)


def locker(n, h):
    if n == "iron": return [box(1, 1, -2.5, 15, 15, 0, "CREAM_LIGHT"), box(2, 2, -2.8, 14, 14, -2.5, "CREAM"), box(3, 7, -3.2, 5, 10, -2.8, "INK"), box(10, 11, -3.1, 13, 13, -2.8, "ORANGE"), box(7, 3, -3, 13, 4, -2.8, "SEAM"), box(7, 5, -3, 13, 6, -2.8, "SEAM")]
    if n == "dome":  # many small ones
        out, k = [], 0
        for y in (0.5, 5.7, 10.9):
            for x in (0.5, 8.25):
                out += [box(x, y, -2, x + 7.25, y + 4.7, 0, ("CREAM_LIGHT", "ORANGE", "CREAM", "CREAM_LIGHT", "CHAR_LIGHT", "CREAM")[k]), box(x + 2.6, y + 3.4, -2.4, x + 4.6, y + 4, -2, "SEAM")]; k += 1
        return out
    if n == "parlour": return [box(0.5, 0, -2, 15.5, 16, 0, "CREAM"), box(1.5, 1, -2.3, 7.7, 15, -2, "CREAM_LIGHT"), box(8.3, 1, -2.3, 14.5, 15, -2, "CREAM_LIGHT"), box(6.4, 6, -2.8, 7.2, 10, -2.3, "ORANGE"), box(8.8, 6, -2.8, 9.6, 10, -2.3, "ORANGE")]
    if n == "lantern": return [box(1, 0, -1.5, 15, 16, 0, "CREAM_LIGHT"), box(2, 1, -1.8, 14, 15, -1.5, "CREAM"), box(3, 4, -2.6, 4.5, 11, -1.8, "INK"), box(7, 3, -2, 13, 4.2, -1.8, "LAMP"), box(12, 12, -2, 13, 13, -1.8, "HIDE")]
    return [box(1, 1, -2.5, 15, 14, 0, "WOOD"), box(0.5, 1, -2.9, 3, 14, 0, "CHAR"), box(13, 1, -2.9, 15.5, 14, 0, "CHAR"), box(6, 6, -3, 10, 9, -2.5, "ORANGE"), box(4, 11, -2.8, 12, 12, -2.5, "CHAR_LIGHT")]


def run(n, a, deep=1.0):
    """What runs along the top of a wall: a list of (low, high, out from the wall, colour), drawn the whole length of the block, and what it has every block."""
    if n == "iron": return [(9, 11, 2, "METAL"), (11.5, 13, 3, "CHAR_LIGHT"), (13.3, 15.8, 2.4, "METAL")], [(8.5, 16, 3.2, "CHAR_DARK", 7, 9)]
    if n == "dome": return [(9, 15, 1.2, "CREAM"), (9, 9.8, 3, "CREAM_LIGHT"), (14.6, 15.4, 3, "CREAM_LIGHT")], [(9, 15.4, 3, "CREAM_LIGHT", x, x + 0.6) for x in (1, 4, 7, 10, 13)]
    if n == "parlour": return [(10, 12.6, 2.6, "WOOD_LIGHT"), (13.2, 14.6, 1.6, "ORANGE")], [(9.6, 13, 3, "CHAR", 6, 9), (9.7, 12.9, 2.8, "CREAM", 0, 1)]
    if n == "lantern": return [(9.5, 14.5, 2.4, "METAL")], [(9, 15, 2.9, "CREAM_DARK", x, x + 0.8) for x in (0, 2, 4, 6, 8, 10, 12, 14)]
    return [(9, 11, 3, "CHAR_DARK"), (11, 11.8, 2, "LAMP"), (12, 15.5, 2.4, "CHAR")], [(8.5, 16, 3.3, "CHAR_LIGHT", 0, 2)]


def pipes(n, h):
    if h == "ship_wall_high":
        along, marks = run(n, 0)
        return [box(0, y0, -d, 16, y1, 0, k) for y0, y1, d, k in along] + [box(x0, y0, -d, x1, y1, 0, k) for y0, y1, d, k, x0, x1 in marks]
    a, b, c_ = {"iron": ("METAL", "CHAR_LIGHT", "ORANGE"), "dome": ("CREAM", "WOOD", "CHAR_LIGHT"), "parlour": ("WOOD_LIGHT", "ORANGE", "CREAM"), "lantern": ("METAL", "CREAM", "CHAR"), "works": ("CHAR", "WOOD", "ORANGE")}[n]
    return [box(2, 0, -2.4, 5, 16, 0, a), box(6.5, 0, -1.6, 8.5, 16, 0, b), box(10, 0, -2.8, 14, 16, 0, a), box(1.6, 6, -2.8, 5.4, 7.4, 0, c_), box(9.6, 9, -3.2, 14.4, 10.6, 0, c_)]


def rim(n, h, left):
    """Half the rim of a hatch, on the block beside it. Round ones step in at the corners; the others are square and flat."""
    k, seal = {"iron": ("CHAR", "ORANGE_DARK"), "dome": ("CREAM_DARK", "CHAR"), "parlour": ("CREAM", "ORANGE"), "lantern": ("CREAM", "CHAR"), "works": ("CHAR_LIGHT", "ORANGE_DARK")}[n]
    out = [box(12.5, 0, -1, 16, 16, 0, k), box(12.5, 0, 16, 16, 16, 17, k), box(16, 0, 0, 16.5, 16, 4, k), box(16, 0, 12, 16.5, 16, 16, k), box(16, 0, 4, 16.3, 16, 5.5, seal),
           box(16, 0, 10.5, 16.3, 16, 12, seal), box(16, 0, 5.5, 16.2, 16, 10.5, "CHAR_DARK" if n != "dome" else "CREAM")]
    if h == "ship_wall": out += [box(16.2, 3, 7, 16.7, 13, 9, "SEAM")]
    if n in ("dome", "lantern", "works"):
        if h == "ship_wall_high": out += [box(16, 16 - y, 2, 16 + w, 16 - y + 1.5, 14, k) for y, w in ((1.5, 9), (3, 6), (4.5, 4.4), (6, 3.2), (7.5, 2.4), (9, 1.6))] + [box(12.5, 14, -1.5, 16, 16, 0, k)]
        if h == "ship_wall_low": out += [box(16, y, 2, 16 + w, y + 1.2, 14, k) for y, w in ((0, 4), (1.2, 2.8), (2.4, 1.8))]
    elif h == "ship_wall_high": out += [box(16, 14.5, 1, 24, 16, 15, k), box(16, 12.5, 3, 18.5, 14.5, 13, k)]
    if n == "iron": out.append(box(12.9, 0, -1.2, 13.7, 16, -1, "ORANGE"))
    if n in ("works", "lantern") and h == "ship_wall_low": out.append(box(13, 1, -1.2, 15.5, 12, -1, "ORANGE"))
    if n == "iron" and h == "ship_wall": out.append(box(14, 5, -1.4, 15.6, 9, -1, "CREAM"))
    if n in ("parlour", "lantern") and h == "ship_wall": out.append(box(13.6, 2, -1.3, 14.6, 14, -1, "LAMP"))
    if left: return out
    for e in out:  # its mirror image
        e["from"][0], e["to"][0] = 16 - e["to"][0], 16 - e["from"][0]
        f = e["faces"]
        f["east"], f["west"] = f["west"], f["east"]
    return out


def under(n, detail):
    """What hangs from a ceiling, along the room: the same as runs along its walls, or a rail with a light in it."""
    if detail == "pipes":
        along, marks = run(n, 0)
        lay = lambda y0, y1, d, k, z0, z1: box(y0 - 4, -d, z0, y1 - 4, 0, z1, k)
        return [lay(*a, 0, 16) for a in along] + [lay(*m) for m in marks]
    if n == "dome": return [box(6, -1, 0, 10, 0, 16, "CREAM_DARK"), box(7, -1.3, 1, 9, -1, 15, "LAMP")]
    if n == "parlour": return [box(5, -2, 0, 7, 0, 16, "CHAR_LIGHT"), box(9, -2, 0, 11, 0, 16, "CHAR_LIGHT"), box(4, -2.4, 7, 12, 0, 8.5, "CHAR")]
    if n == "works": return [box(5, -3, 0, 11, 0, 3, "CHAR_DARK"), box(6, -1.5, 3, 10, 0, 16, "CHAR"), box(7.4, -1.8, 5, 8.6, -1.5, 14, "LAMP")]
    if n == "lantern": return [box(3, -1.4, 6, 13, 0, 10, "CREAM"), box(4, -1.7, 7, 12, -1.4, 9, "LAMP")]
    return [box(4, -2, 0, 5.5, 0, 16, "METAL"), box(6.5, -2.6, 0, 10, 0, 16, "CHAR_LIGHT"), box(6, -3, 6, 10.5, 0, 8, "SEAM")]


# ---- windows ---------------------------------------------------------------------------------------------------------------

def frame(n, pane):
    """The frame of a window at one of its blocks. In a model that looks north, column 0 is its low x."""
    col, row = pane % 3, pane // 3
    out = []
    side = lambda y0, y1, w, k="CHAR", z0=0, z1=6: out.append(box(0, y0, z0, w, y1, z1, k) if col == 0 else box(16 - w, y0, z0, 16, y1, z1, k)) if col != 1 else None
    if n == "iron":  # slim, with a red line and a brace in each upper corner
        side(0, 16, 2); side(0, 16, 0.8, "ORANGE", -0.4, 0)
        if row == 0: out.append(box(0, 0, 0, 16, 3, 7, "CHAR"))
        if row == 2:
            out.append(box(0, 13.5, 0, 16, 16, 6, "CHAR"))
            for i in range(6): side(13.5 - 1.8 * (i + 1), 13.5 - 1.8 * i, 12 - 2 * i, "CHAR", 1, 5)
    elif n == "dome":  # deep and round
        side(0, 16, 3, "CHAR_DARK", 0, 8)
        if row != 1:
            y = lambda a, b: (a, b) if row == 0 else (16 - b, 16 - a)
            out.append(box(0, *y(0, 3)[:1], 0, 16, y(0, 3)[1], 8, "CHAR_DARK"))
            for i, w in enumerate((11, 8, 6.4, 5.2, 4.2, 3.6)): side(*y(3 + i * 1.5, 4.5 + i * 1.5), w, "CHAR_DARK", 1, 8)
        side(0, 16, 1.4, "CREAM_DARK", -0.8, 0)
    elif n == "parlour":  # a lattice: every pane has its own frame
        out += [box(0, 0, 0, 1.4, 16, 5, "CHAR"), box(14.6, 0, 0, 16, 16, 5, "CHAR"), box(0, 0, 0, 16, 1.4, 5, "CHAR"), box(0, 14.6, 0, 16, 16, 5, "CHAR")]
        for i in range(3): out += [box(1.4, 14.6 - (i + 1), 1, 4.4 - i, 14.6 - i, 4, "CHAR"), box(11.6 + i, 14.6 - (i + 1), 1, 14.6, 14.6 - i, 4, "CHAR")]
    elif n == "lantern":  # smooth and pale, under a deep brow with a line of light
        side(0, 16, 3, "CREAM", 0, 8)
        if row == 0:
            out.append(box(0, 0, 0, 16, 3, 8, "CREAM"))
            for i, w in enumerate((6, 4.6, 3.8)): side(3 + i, 4 + i, w, "CREAM", 0, 8)
        if row == 2:
            out += [box(0, 9, 0, 16, 16, 8, "CREAM"), box(2, 10.5, -0.4, 14, 11.5, 0, "LAMP")]
            for i, w in enumerate((9, 6.6, 5, 4)): side(8 - i, 9 - i, w, "CREAM", 0, 8)
    else:  # works: an amber post that leans in as it goes up
        for i in range(8):
            at = (row * 16 + i * 2) / 48 * 7
            side(i * 2, i * 2 + 2, round(at + 3, 1), "CHAR", 1, 6)
            if col == 0: out.append(box(round(at + 2, 1), i * 2, -0.5, round(at + 3.6, 1), i * 2 + 2, 1, "ORANGE"))
            if col == 2: out.append(box(round(12.4 - at, 1), i * 2, -0.5, round(14 - at, 1), i * 2 + 2, 1, "ORANGE"))
        if row == 0: out.append(box(0, 0, 0, 16, 2.5, 6, "CHAR"))
        if row == 2: out.append(box(0, 13, 0, 16, 16, 6, "CHAR_DARK"))
    return out


# ---- what stands in single parts (Fit.java) -------------------------------------------------------------------------------

def thing(x0, y0, z0, x1, y1, z1, colour, lit=()):
    """A box of furniture, which has its back to the north: with the screen on the sides named, for a screen."""
    e = box(x0, y0, z0, x1, y1, z1, colour)
    faces = e["faces"]
    if colour == "SCREEN":
        plain = {"texture": "#kit", "uv": [SWATCH.index("INK") % 4 * 4 + 0.2, SWATCH.index("INK") // 4 * 4 + 0.2, SWATCH.index("INK") % 4 * 4 + 3.8, SWATCH.index("INK") // 4 * 4 + 3.8]}
        for d in faces: faces[d] = {"texture": "#screen", "uv": [0, 0, 16, 16]} if d in (lit or ("south",)) else plain
    return e


def fittings(n):
    """What there is besides panels and seats, as this maker has it: a list of boxes to each name."""
    T = thing
    pale, dark = ("CREAM", "CHAR") if n != "works" else ("CHAR_LIGHT", "CHAR_DARK")
    out = {"ship_step": [T(0, 6, 0, 16, 8, 16, "CHAR"), T(0, 14, 0, 16, 16, 8, "CHAR"), T(0, 0, 0, 1.5, 14, 8, "CHAR_LIGHT"), T(14.5, 0, 0, 16, 14, 8, "CHAR_LIGHT"), T(0, 0, 8, 1.5, 6, 16, "CHAR_LIGHT"),
                         T(14.5, 0, 8, 16, 6, 16, "CHAR_LIGHT"), T(1.5, 7, 15, 14.5, 8.1, 16, "ORANGE"), T(1.5, 15, 7, 14.5, 16.1, 8, "ORANGE")]}
    # Railings: a tube over a low one, square and pale, or dark with a loop.
    bar = {"iron": "METAL", "dome": "CHAR_LIGHT", "parlour": "CHAR", "lantern": "CREAM", "works": "METAL"}.get(n, "CREAM_DARK")
    out["ship_rail"] = [T(0, 13, 0.5, 16, 14.5, 2, bar), T(0, 7, 0.8, 16, 8, 1.7, bar), T(1, 0, 0.5, 2.5, 13, 2, bar), T(13.5, 0, 0.5, 15, 13, 2, bar), T(0, 0, 0, 16, 1, 2.5, "ORANGE" if n in ("dome", "works") else "CHAR")]
    if n == "iron":
        out["ship_pillar"] = [T(4, 0, 4, 12, 16, 12, "CREAM"), T(5, 0, 12, 11, 16, 12.6, "CREAM_LIGHT")] + [T(3, y, 3, 13, y + 3, 13, "CREAM_DARK") for y in (0.5, 4.5, 8.5, 12.5)]
        out["ship_screens"] = [T(0.5, 1, 0, 15.5, 15, 1.5, "CREAM_DARK"), T(1.5, 5, 1.5, 9, 14, 2.4, "SCREEN"), T(10, 5, 1.5, 14.5, 14, 2, "SEAM"), T(10.5, 11, 2, 12, 13, 2.8, "ORANGE"), T(12.5, 11, 2, 14, 13, 2.8, "CREAM_LIGHT"),
                               T(10.5, 6, 2, 14, 9, 2.6, "SCREEN"), T(1, 2, 1.5, 15, 4, 3.5, "CHAR")]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 9, "CREAM"), T(1.5, 1, 9, 14.5, 15, 10.5, "CREAM_LIGHT"), T(3, 9, 10.5, 13, 13.5, 11, "CREAM_DARK"), T(3, 6.5, 10.5, 6, 7.7, 11.6, "INK"), T(8, 2.5, 10.5, 13, 5.5, 11, "SEAM"), T(12, 6.5, 10.5, 13, 7.7, 11, "ORANGE"), T(0, 0, 9, 1.5, 16, 11, "METAL")]
        out["ship_counter"] = [T(0, 0, 1, 16, 11, 12, "CREAM"), T(0, 11, 0, 16, 13, 13.5, "CREAM_DARK"), T(1, 2, 12, 7.5, 10, 12.6, "CREAM_LIGHT"), T(8.5, 2, 12, 15, 10, 12.6, "CREAM_LIGHT"), T(5, 8, 12.6, 7, 9, 13.2, "ORANGE"), T(13, 8, 12.6, 14.5, 9, 13.2, "INK")]
        out["ship_overhead"] = [T(1, 8, 4, 15, 16, 12, "CREAM_DARK"), T(0, 14, 2, 16, 15.5, 3.5, "METAL"), T(2, 9, 12, 14, 15, 13, "ORANGE"), T(3, 10.5, 13, 5, 13, 13.5, "INK"), T(0, 6.5, 6, 16, 8, 7.5, "METAL")]
    elif n == "dome":
        out["ship_pillar"] = [T(5.5, 0, 5.5, 10.5, 16, 10.5, "CHAR"), T(4.5, 0, 4.5, 11.5, 2, 11.5, "CREAM")] + [T(5, y, 5, 11, y + 1.6, 11, "CREAM_LIGHT") for y in (4, 8, 12)]
        out["ship_screens"] = [T(1, 1, 0, 15, 15, 1.4, "CREAM"), T(2, 8, 1.4, 9.5, 14, 2, "SCREEN"), T(2, 2, 1.4, 9.5, 7, 2, "SCREEN"), T(10.5, 9, 1.4, 14, 14, 2, "CHAR")] + [T(10.5, y, 1.4, 14, y + 1.2, 2.4, k) for y, k in ((2, "ORANGE"), (4, "CREAM_LIGHT"), (6, "HIDE"))]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 9, "CREAM")] + [T(x, y, 9, x + 7, y + 4.6, 10, k) for x, y, k in ((0.6, 0.6, "CREAM_LIGHT"), (8.4, 0.6, "CHAR_LIGHT"), (0.6, 5.7, "ORANGE"), (8.4, 5.7, "CREAM_LIGHT"), (0.6, 10.8, "CREAM_LIGHT"), (8.4, 10.8, "CREAM_LIGHT"))] \
            + [T(x, y, 10, x + 2, y + 0.8, 10.6, "SEAM") for x in (3, 10.8) for y in (3.6, 8.7, 13.8)]
        out["ship_counter"] = [T(0, 0, 0, 16, 9, 11, "CREAM"), T(0, 9, 0, 16, 12, 12.5, "CREAM_LIGHT"), T(0, 12, 0, 16, 13, 10, "CREAM_LIGHT"), T(2, 2, 11, 14, 7.5, 11.6, "CREAM_DARK"), T(6, 5.5, 11.6, 10, 6.4, 12.2, "CHAR"), T(12, 10, 12.5, 14, 11, 12.9, "ORANGE")]
        out["ship_overhead"] = [T(7, 13, 7, 9, 16, 9, "CREAM_LIGHT"), T(1, 5, 6, 15, 13.5, 8, "CREAM"), T(2, 6, 8, 14, 12.5, 8.6, "SCREEN"), T(0, 7, 6.5, 1, 12, 7.5, "CREAM_LIGHT"), T(15, 7, 6.5, 16, 12, 7.5, "CREAM_LIGHT")]
    elif n == "parlour":
        out["ship_pillar"] = [T(5, 0, 4, 11, 16, 12, "CREAM"), T(4.5, 0, 6, 5, 16, 10, "CHAR"), T(11, 0, 6, 11.5, 16, 10, "CHAR"), T(7, 0, 12, 9, 16, 12.4, "LAMP")]
        out["ship_screens"] = [T(0, 1, 0, 16, 15, 1.4, "CHAR"), T(0.8, 6, 1.4, 10, 14, 2, "SCREEN"), T(10.8, 6, 1.4, 15.2, 14, 1.8, "CREAM_DARK"), T(0.5, 2, 1.4, 15.5, 5, 3.4, "CREAM")] + [T(x, y, 1.8, x + 1.2, y + 1.2, 2.3, k) for x, y, k in ((11.4, 12, "HIDE"), (13.4, 12, "ORANGE"), (11.4, 9.5, "ORANGE"), (13.4, 9.5, "CREAM_LIGHT"), (11.4, 7, "CREAM_LIGHT"), (13.4, 7, "HIDE"))]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 10, "CREAM"), T(1, 1, 10, 15, 15, 10.6, "CREAM_LIGHT"), T(2.5, 2.5, 10.6, 13.5, 13.5, 11, "WOOD"), T(13.9, 6, 10.6, 14.6, 10, 11.6, "ORANGE")]
        out["ship_counter"] = [T(0, 0, 0, 16, 10.5, 11, "CREAM"), T(0, 10.5, 0, 16, 12.5, 14, "CREAM_LIGHT"), T(1, 1, 11, 15, 5, 11.6, "WOOD_LIGHT"), T(1, 5.8, 11, 15, 9.8, 11.6, "WOOD_LIGHT"), T(6, 3.8, 11.6, 10, 4.5, 12.2, "ORANGE"), T(6, 8.6, 11.6, 10, 9.3, 12.2, "ORANGE")]
        out["ship_overhead"] = [T(0, 13, 4, 16, 16, 9, "CHAR"), T(0.5, 5.5, 6, 15.5, 13, 8, "CHAR_LIGHT"), T(1, 6.2, 8, 9.5, 12.4, 8.6, "SCREEN"), T(10, 6.2, 8, 15, 12.4, 8.4, "CREAM_DARK"), T(11, 9, 8.4, 14, 11.4, 8.8, "LAMP")]
    elif n == "lantern":
        out["ship_pillar"] = [T(4, 0, 4, 12, 16, 12, "CREAM"), T(3.4, 0, 6, 12.6, 16, 10, "CREAM_LIGHT"), T(7.2, 0, 12, 8.8, 16, 12.4, "LAMP")]
        out["ship_screens"] = [T(2, 0.5, 0, 14, 15.5, 1.8, "CREAM_LIGHT"), T(3, 8.6, 1.8, 13, 14.6, 2.4, "SCREEN"), T(3, 3, 1.8, 13, 7.8, 2.4, "SCREEN"), T(3, 1.2, 1.8, 8, 2.2, 2.4, "LAMP"), T(11, 1.2, 1.8, 13, 2.2, 2.4, "HIDE")]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 9, "CREAM"), T(0.8, 0.8, 9, 15.2, 15.2, 10, "CREAM_LIGHT"), T(2.5, 4, 10, 4, 12, 10.9, "CHAR"), T(8, 3, 10, 13, 4.2, 10.3, "LAMP"), T(12, 12.5, 10, 13.5, 14, 10.3, "HIDE")]
        out["ship_counter"] = [T(0, 0, 0, 16, 8, 10, "CREAM"), T(0, 8, 0, 16, 12, 13, "CREAM_LIGHT"), T(2, 2, 10, 14, 6.5, 10.5, "CHAR_LIGHT"), T(1, 12, 1, 15, 12.6, 5, "CREAM_DARK"), T(0, 8.6, 13, 16, 9.2, 13.3, "HIDE")]
        out["ship_overhead"] = [T(0, 9, 3, 16, 16, 9, "CREAM"), T(1, 10, 9, 10, 15, 9.6, "SCREEN"), T(11, 11, 9, 15, 14, 9.4, "INK"), T(11.6, 12.2, 9.4, 14.4, 12.9, 9.7, "ORANGE"), T(2, 8.6, 4, 14, 9, 8, "LAMP")]
    elif n == "works":
        out["ship_pillar"] = [T(1, 0, 3, 15, 16, 13, "HIDE_DARK"), T(3, 0, 1, 13, 16, 15, "HIDE_DARK"), T(0.6, 13, 2.6, 15.4, 14.5, 13.4, "ORANGE"), T(2.6, 13, 0.6, 13.4, 14.5, 15.4, "ORANGE"), T(5, 3, 15, 11, 11, 15.6, "HIDE"), T(6, 5, 15.6, 7, 9, 16, "INK")]
        out["ship_screens"] = [T(x, y, 0, x + 7.4, y + 6.6, 3, "HIDE_DARK") for x, y in ((0.3, 1), (8.3, 1), (0.3, 8.6), (8.3, 8.6))] + [T(x + 0.8, y + 0.8, 3, x + 6.6, y + 5.8, 3.6, "SCREEN") for x, y in ((0.3, 1), (8.3, 1), (0.3, 8.6), (8.3, 8.6))]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 9, "CHAR"), T(1, 1, 9, 15, 15, 10, "WOOD"), T(1, 1, 10, 3, 15, 10.8, "CHAR_DARK"), T(13, 1, 10, 15, 15, 10.8, "CHAR_DARK"), T(6, 7, 10, 10, 9.5, 11, "ORANGE"), T(4, 12, 10, 12, 13, 10.5, "CHAR_LIGHT")]
        out["ship_counter"] = [T(0, 0, 0, 16, 10, 11, "CHAR"), T(0, 10, 0, 16, 12.5, 13, "WOOD_LIGHT"), T(0, 11, 13, 16, 12, 13.4, "ORANGE"), T(1, 1, 11, 7.4, 9, 11.8, "WOOD"), T(8.6, 1, 11, 15, 9, 11.8, "WOOD"), T(3, 6.5, 11.8, 5.5, 7.5, 12.5, "ORANGE"), T(10.7, 6.5, 11.8, 13.2, 7.5, 12.5, "ORANGE")]
        out["ship_overhead"] = [T(2, 12, 6, 4, 16, 8, "CHAR"), T(12, 12, 6, 14, 16, 8, "CHAR"), T(0.5, 5, 6, 15.5, 12, 8, "HIDE_DARK"), T(1.2, 5.7, 8, 7.6, 11.3, 8.6, "SCREEN"), T(8.4, 5.7, 8, 14.8, 11.3, 8.6, "SCREEN")]
    else:
        out["ship_pillar"] = [T(4, 0, 4, 12, 16, 12, "CREAM"), T(3.5, 0, 3.5, 12.5, 1.5, 12.5, "CHAR")]
        out["ship_screens"] = [T(1, 1, 0, 15, 15, 1.5, "CREAM"), T(2, 3, 1.5, 14, 14, 2.1, "SCREEN")]
        out["ship_cabinet"] = [T(0, 0, 0, 16, 16, 9, "CREAM"), T(1, 1, 9, 7.6, 15, 9.8, "CREAM_LIGHT"), T(8.4, 1, 9, 15, 15, 9.8, "CREAM_LIGHT"), T(6, 6, 9.8, 7, 10, 10.6, "ORANGE"), T(9, 6, 9.8, 10, 10, 10.6, "ORANGE")]
        out["ship_counter"] = [T(0, 0, 0, 16, 11, 11, "CREAM"), T(0, 11, 0, 16, 13, 13, "WOOD"), T(1, 2, 11, 15, 9.5, 11.6, "CREAM_LIGHT"), T(6, 7, 11.6, 10, 8, 12.3, "ORANGE")]
        out["ship_overhead"] = [T(7, 12, 7, 9, 16, 9, "CHAR"), T(1, 5, 6, 15, 12.5, 8, "CREAM"), T(2, 6, 8, 14, 11.5, 8.6, "SCREEN")]
    out["ship_table"] = [T(1.5, 0, 1.5, 14.5, 11, 14.5, pale), T(1, 3, 1, 15, 8, 15, dark), T(0, 11, 0, 16, 13, 16, "CHAR"), T(0.8, 13, 0.8, 15.2, 13.6, 15.2, "LAMP")]
    out["ship_couch"] = [T(0, 0, 0, 16, 5, 11, pale), T(0, 5, 0, 16, 7, 12.5, "HIDE"), T(0, 7, 0, 16, 14, 2.5, "HIDE_DARK"), T(7.7, 6, 2.5, 8.3, 7.3, 12.6, "INK"), T(2, 1.5, 11, 14, 4, 11.5, dark)]
    return out


# ---- all of it ------------------------------------------------------------------------------------------------------------

def make(r):
    keep = {k: getattr(r, k) for k in COLOURS["iron"]}
    for n in STYLES:  # the furniture, in each maker's colours
        for k, v in COLOURS[n].items(): setattr(r, k, v)
        r.STYLE = "_" + n
        r.textures(); r.models()
    r.STYLE = ""
    for k, v in keep.items(): setattr(r, k, v)
    tex = r.tex

    turned = lambda model, y: {"model": tex(model), **({"y": y} if y else {})}

    def fixed(name, n, elements):
        r.write("models/block", name, {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"kit": tex("ship_kit_" + n), "screen": tex("ship_screen_" + n), **({"picture": tex("ship_picture_" + n)} if "_picture_" in name else {}), "particle": tex("ship_kit_" + n)}, "elements": elements})

    for n in STYLES:
        c = COLOURS[n]
        walls(r, n, c); floors(r, n, c); gauges(r, n, c); pictures(r, n, c); swatches(r, n, c)
        for h in HEIGHTS:
            for d, of in (("live", live), ("shelf", shelf), ("picture", picture), ("burst", burst), ("locker", locker), ("pipes", pipes)):
                if d not in ("live", "shelf", "picture", "burst") or h == "ship_wall": fixed(f"{h}_{d}_{n}", n, of(n, h))
            for left in (True, False): fixed(f"{h}_rim_{'left' if left else 'right'}_{n}", n, rim(n, h, left))
        for d in ("pipes", "locker"): fixed(f"ship_ceiling_{d}_{n}", n, under(n, d))
        for p in range(9): fixed(f"ship_window_{p}_{n}", n, frame(n, p))
    c = {k: getattr(r, k) for k in keep}  # nobody's, for a plain ship's
    LAMPS["plain"], SCREENS["plain"] = 0xF4F6EE, 0x6AE8D8
    gauges(r, "plain", c); swatches(r, "plain", c); fixed("ship_wall_live_plain", "plain", live("plain", "ship_wall")); fixed("ship_wall_burst_plain", "plain", burst("plain", "ship_wall"))
    made = {n: fittings(n) for n in SIX}
    for name in made["plain"]:
        for n in SIX: fixed(name + "_" + n, n, made[n][name])
        r.write("blockstates", name, {"variants": {f"facing={d},style={n}": turned(f"{name}_{n}", y) for n in SIX for d, y in TURNS}})
    of = lambda name, n: tex(name if n == "plain" else name + "_" + n)
    whole = lambda faces: [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: {"texture": t, "cullface": f} for f, t in faces.items()}}]
    side = lambda name, faces, textures, **more: r.write("models/block", name, {"parent": "minecraft:block/block", **more, "textures": {**textures, "particle": next(iter(textures.values()))}, "elements": whole(faces)})
    for h in HEIGHTS:
        parts = []
        for n in SIX:
            side(f"{h}_near_{n}", {"north": "#side", "east": "#side", "west": "#side", "up": "#top", "down": "#top"}, {"side": of(h, n), "top": of("ship_ceiling", n)})
            side(f"{h}_far_{n}", {"south": "#side"}, {"side": of(h, n)})
            for d, y in TURNS:
                parts.append({"when": {"facing": d, "style": n}, "apply": turned(f"{h}_near_{n}", y)})
                parts.append({"when": {"facing": d, "other": n}, "apply": turned(f"{h}_far_{n}", y)})
                if h == "ship_wall":  # screens, shelves and pictures are only ever at eye height
                    parts += [{"when": {"facing": d, "style": n, "detail": what}, "apply": turned(f"{h}_live_{n}", y)} for what in LIVE] + [{"when": {"facing": d, "style": n, "detail": "burst"}, "apply": turned(f"{h}_burst_{n}", y)}]
                    if n != "plain": parts += [{"when": {"facing": d, "style": n, "detail": what}, "apply": turned(f"{h}_{what}_{n}", y)} for what in ("shelf", "picture")]
                if n != "plain":
                    for what in ("locker", "pipes", "rim_left", "rim_right"):
                        parts.append({"when": {"facing": d, "style": n, "detail": what}, "apply": turned(f"{h}_{what}_{n}", y)})
        r.write("blockstates", h, {"multipart": parts})
    for n in SIX:
        side("ship_ceiling_" + n, {"down": "#all"}, {"all": of("ship_ceiling", n)})
        side("ship_deck_edge_" + n, {f: "#all" for f in ("north", "south", "east", "west")}, {"all": of("ship_ceiling", n)})
        for k in DECKS: side(f"{k}_top_{n}", {"up": "#all"}, {"all": of(k, n)})
        if n != "plain": side("ship_deck_odd_" + n, {"up": "#all"}, {"all": of("ship_deck_odd", n)})
        # Under the ceiling: the game draws it over the middle of the room, half a block off its own (RoomDress).
        lit = whole({"down": "#ceiling"}) + [{"from": [0, -0.5, 0], "to": [16, 0, 16], "faces": {f: {"texture": "#all"} for f in ("down", "north", "south", "east", "west")},
                                              "shade": False, "neoforge_data": {"block_light": 13, "sky_light": 13}}]
        if n == "plain": continue  # make_ship_trim.py hangs a framed one
        r.write("models/block", "ship_lamp_" + n, {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"all": of("ship_lamp", n), "ceiling": of("ship_ceiling", n), "particle": of("ship_lamp", n)}, "elements": lit})
    for k in DECKS + ("ship_lamp",):
        parts, top = [], "ship_deck" if k == "ship_lamp" else k
        for n in SIX:
            tops = {"model": tex(f"{top}_top_{n}")}
            if n != "plain" and k not in ("ship_lamp", "ship_deck_cockpit"):  # now and then a plate that isn't like the rest
                tops = [{**tops, "weight": 7}, {"model": tex("ship_deck_odd_" + n), "weight": 3 if n in ("lantern", "works") else 1}]
            parts += [{"when": {"style": n}, "apply": tops}, {"when": {"other": n}, "apply": {"model": tex(("ship_lamp_" if k == "ship_lamp" else "ship_ceiling_") + n)}},
                      {"when": {"other": n}, "apply": {"model": tex("ship_deck_edge_" + n)}}]
            if n != "plain" and k != "ship_lamp": parts += [{"when": {"other": n, "detail": d}, "apply": {"model": tex(f"ship_ceiling_{d}_{n}")}} for d in ("pipes", "locker")]
        r.write("blockstates", k, {"multipart": parts})
    r.write("blockstates", "ship_window", {"multipart": [{"apply": {"model": tex("ship_window")}}] + [
        {"when": {"facing": d, "style": n, "pane": str(p)}, "apply": turned(f"ship_window_{p}_{n}", y)} for n in STYLES for p in range(9) for d, y in TURNS]})


if __name__ == "__main__":
    print("Run make_ship_rooms.py")
