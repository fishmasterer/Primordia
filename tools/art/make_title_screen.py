"""Primordia's title screen art: the Star Core logo, the panning "long climb" scene (tide pool, creatures, tribe,
city, stars), the emblem used as the mod icon, and the title skin's button sprites.

Usage: python3 tools/art/make_title_screen.py   (from the repository root)

Everything is drawn at one texel per logical pixel; the game scales it by whole screen pixels.
"""
import json, math, os, random, sys
import numpy as np
from PIL import Image, ImageDraw

H = lambda s: tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)
BROWN, CREAM, TAN = H('#2a1a0e'), H('#f4ead0'), H('#c9a36a')
TEAL, TEAL_L, TEAL_D, TEAL_DD = H('#38b0a0'), H('#7ef0e0'), H('#1f7a70'), H('#123f3c')
GOLD, GOLD_D, RED, RED_D = H('#e0b030'), H('#a87818'), H('#b03a3a'), H('#6e1f24')
GREEN, GREEN_L, GREEN_D = H('#5a9a3a'), H('#8cc85a'), H('#35662a')
WOOD, WOOD_L, WOOD_D = H('#8a5a30'), H('#c08a50'), H('#5a3a1e')
STONE, STONE_L, STONE_D = H('#8a8890'), H('#b8b6bc'), H('#55535c')
NAVY, NIGHT = H('#161a2e'), H('#0c0e1c')

G = {
 'P': ["XXXXXX.", "XX...XX", "XX...XX", "XX...XX", "XXXXXX.", "XX.....", "XX.....", "XX.....", "XX....."],
 'R': ["XXXXXX.", "XX...XX", "XX...XX", "XX...XX", "XXXXXX.", "XX.XX..", "XX..XX.", "XX...XX", "XX...XX"],
 'I': ["XXXXXX", "..XX..", "..XX..", "..XX..", "..XX..", "..XX..", "..XX..", "..XX..", "XXXXXX"],
 'M': ["XX.....XX", "XXX...XXX", "XXXX.XXXX", "XX.XXX.XX", "XX..X..XX", "XX.....XX", "XX.....XX", "XX.....XX", "XX.....XX"],
 'O': [".XXXXX.", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", ".XXXXX."],
 'D': ["XXXXX..", "XX..XX.", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX..XX.", "XXXXX.."],
 'A': ["..XXX..", ".XX.XX.", "XX...XX", "XX...XX", "XXXXXXX", "XX...XX", "XX...XX", "XX...XX", "XX...XX"],
}
WORD = "PRIMORDIA"


def layout(x0=8, gap=2, ogap=0):
    xs, x = [], x0
    for i, ch in enumerate(WORD):
        if i == 4:
            x += ogap
        xs.append(x)
        x += len(G[ch][0]) + gap + (ogap if i == 4 else 0)
    return xs, x - gap + x0


def disc(a, cx, cy, steps):
    r = int(steps[-1][0]) + 1
    for yy in range(-r, r + 1):
        for xx in range(-r, r + 1):
            d = math.hypot(xx, yy)
            for lim, c in steps:
                if d <= lim:
                    put(a, cx + xx, cy + yy, c)
                    break


def put(a, x, y, c):
    if 0 <= y < a.shape[0] and 0 <= x < a.shape[1]:
        a[y, x] = c


def letter(a, ch, x, y, hi, mid, lo, skip=False):
    if skip:
        return
    g = G[ch]
    for r, row in enumerate(g):
        for c, v in enumerate(row):
            if v == 'X':
                col = hi if r < 2 else (lo if r >= 7 else mid)
                put(a, x + c, y + r, col)


def outline(a, col=BROWN, shadow=True):
    f = a[:, :, 3] > 0
    d = f.copy()
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            d |= np.roll(np.roll(f, dy, 0), dx, 1)
    if shadow:
        d |= np.roll(d, 1, 0)
    a[d & ~f] = col
    return a


def plus(a, x, y, c):
    for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        put(a, x + dx, y + dy, c)


ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources")
TEX = os.path.join(ROOT, "assets", "primordia", "textures", "gui")


def save(a, path, scale=1):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im = Image.fromarray(a.astype(np.uint8), 'RGBA')
    im.resize((im.width * scale, im.height * scale), Image.NEAREST).save(path)
    return im


def blank(w, h):
    return np.zeros((h, w, 4), np.uint8)


# ---------- Logo A: Star Core ----------
def logo_a():
    xs, w = layout(ogap=3)
    a = blank(w, 30)
    y = 11
    ox, oy = xs[4] + 3, y + 4
    for i, ch in enumerate(WORD):
        letter(a, ch, xs[i], y, CREAM, CREAM, TAN, skip=(i == 4))
    disc(a, ox, oy, [(1.6, CREAM), (3.0, TEAL_L), (4.3, TEAL), (5.6, TEAL_DD)])
    put(a, ox - 2, oy - 2, CREAM)
    # small moon on its orbit
    rect(a, ox + 7, oy - 7, ox + 9, oy - 5, GOLD); put(a, ox + 7, oy - 7, CREAM)
    outline(a)
    # orbit ring: front half only, light on the dark outline
    for t in range(0, 181, 2):
        ex = ox + round(8 * math.cos(math.radians(t)))
        ey = oy + 1 + round(3 * math.sin(math.radians(t)))
        put(a, ex, ey, TEAL_L if abs(ex - ox) > 5 else CREAM)
    plus(a, xs[1] + 3, 5, TEAL_L); plus(a, xs[7] + 2, 4, GOLD); put(a, xs[7] + 2, 4, CREAM)
    for px, py in ((xs[0] + 1, 7), (xs[2] + 4, 3), (xs[6] + 1, 7), (xs[8] + 5, 6), (xs[3] + 2, 6)):
        put(a, px, py, CREAM)
    return a


# ---------- scenes (320x180) ----------
W, HH = 400, 180   # wider than 16:9 so the scene can pan
rnd = random.Random(7)


def lerp(c1, c2, t):
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (255,)


def bands(cols, n, t):
    """banded gradient through a colour list"""
    t = min(max(t, 0), 0.9999)
    q = math.floor(t * n) / (n - 1) if n > 1 else 0
    q = min(q, 1) * (len(cols) - 1)
    i = min(int(q), len(cols) - 2)
    return lerp(cols[i], cols[i + 1], q - i)


def rect(a, x0, y0, x1, y1, c):
    a[max(y0, 0):max(y1, 0), max(x0, 0):max(x1, 0)] = c


def stars(a, n, x0, x1, y1, fade=None):
    for _ in range(n):
        x, y = rnd.randrange(x0, x1), rnd.randrange(0, y1)
        if fade and rnd.random() > fade(x, y):
            continue
        a[y, x] = rnd.choice([CREAM, CREAM, TEAL_L, GOLD])
        if rnd.random() < 0.06:
            plus(a, x, y, CREAM)


def creature(a, x, y, s=1, body=H('#6b5a3a'), belly=GOLD, flip=False):
    """blocky two-legged creature, feet at (x, y); s = pixel size"""
    def r(x0, y0, x1, y1, c):
        if flip:
            x0, x1 = -x1, -x0
        rect(a, x + x0 * s, y + y0 * s, x + x1 * s, y + y1 * s, c)
    dark = lerp(body, BROWN, 0.5)
    r(-4, -6, -2, 0, GOLD_D); r(2, -6, 4, 0, belly); r(-5, -1, -2, 0, BROWN); r(2, -1, 6, 0, BROWN)
    r(-6, -15, 6, -5, body); r(-6, -8, 6, -5, belly); r(-6, -15, -4, -5, dark)
    r(6, -11, 9, -9, body)  # tail
    r(-9, -17, 1, -10, body); r(-9, -12, 1, -10, belly)  # head
    r(-8, -16, -6, -14, CREAM); r(-8, -15, -7, -14, BROWN); r(-3, -16, -1, -14, CREAM); r(-3, -15, -2, -14, BROWN)
    r(-7, -19, -6, -17, CREAM); r(-2, -19, -1, -17, CREAM)  # horns


def hut(a, x, y):
    rect(a, x - 7, y - 7, x + 7, y, WOOD_L); rect(a, x - 2, y - 5, x + 2, y, BROWN)
    for i in range(6):
        rect(a, x - 9 + i, y - 8 - i, x + 9 - i, y - 7 - i, CREAM if i % 2 == 0 else TAN)
    rect(a, x - 1, y - 16, x + 1, y - 13, RED)


def totem(a, x, y):
    rect(a, x - 3, y - 20, x + 3, y, WOOD); rect(a, x - 3, y - 20, x - 2, y, WOOD_D)
    for yy in (y - 14, y - 7):
        rect(a, x - 3, yy, x + 3, yy + 1, WOOD_D)
    rect(a, x - 6, y - 18, x + 6, y - 17, RED)
    for yy in (y - 18, y - 11, y - 5):
        rect(a, x - 2, yy + 1, x - 1, yy + 2, TEAL_L); rect(a, x + 1, yy + 1, x + 2, yy + 2, TEAL_L)
        rect(a, x - 1, yy + 3, x + 1, yy + 4, CREAM)


def tower(a, x, y, h, w=8):
    rect(a, x - w, y - h, x + w, y, STONE)
    rect(a, x - w, y - h, x - w + 2, y, STONE_D)
    for yy in range(y - h + 3, y, 5):
        for xx in range(x - w + 3, x + w - 1, 4):
            rect(a, xx, yy, xx + 2, yy + 1, STONE_L)
    for xx in range(x - w - 1, x + w + 1, 4):
        rect(a, xx, y - h - 2, xx + 2, y - h, STONE_L)
    rect(a, x - w - 1, y - h, x + w + 1, y - h + 2, GOLD)
    rect(a, x - 1, y - 6, x + 2, y, BROWN)


def rocket(a, x, y):
    rect(a, x - 3, y - 18, x + 3, y, CREAM); rect(a, x - 3, y - 18, x - 2, y, TAN)
    rect(a, x - 2, y - 21, x + 2, y - 18, RED); rect(a, x - 1, y - 23, x + 1, y - 21, RED)
    rect(a, x - 1, y - 14, x + 1, y - 11, TEAL_L)
    rect(a, x - 5, y - 5, x - 3, y, RED_D); rect(a, x + 3, y - 5, x + 5, y, RED_D)
    for i, c in enumerate((GOLD, GOLD, H('#f08030'), H('#f08030'), RED)):
        rect(a, x - 2 + i // 2, y + i * 2, x + 2 - i // 2, y + i * 2 + 2, c)


def planet(a, cx, cy, r, seed=3, ring=False):
    rr = random.Random(seed)
    blobs = [(rr.uniform(-r, r), rr.uniform(-r, r), rr.uniform(r * .15, r * .4)) for _ in range(14)]
    for yy in range(-r, r + 1):
        for xx in range(-r, r + 1):
            d = math.hypot(xx, yy)
            if d > r:
                continue
            land = any(math.hypot(xx - bx, yy - by) < br for bx, by, br in blobs)
            c = (GREEN if land else TEAL)
            lit = (-xx - yy) / (r * 1.4)
            if lit > 0.45:
                c = GREEN_L if land else TEAL_L
            elif lit < -0.35:
                c = GREEN_D if land else TEAL_D
            if lit < -0.75:
                c = TEAL_DD
            if d > r - 1.2:
                c = lerp(c, CREAM, 0.35) if lit > 0 else c
            put(a, cx + xx, cy + yy, c)


def scene_stages():
    """The long climb, left to right: tide pool at dawn, creatures, a tribe, a city at dusk, a rocket into the night."""
    a = blank(W, HH)
    F = W / 320  # the mockup was 320 wide; spread its layout over the wider canvas

    def X(v):
        return round(v * F)

    dawn = [H('#2a2f5a'), H('#6a5a8a'), H('#e89a7a'), H('#f8d8a0')]
    night = [NIGHT, NAVY, H('#232a4a'), H('#34406a')]

    def dusk(x):
        k = min(max((x / F - 110) / 150, 0), 1)
        return math.floor(k * 10) / 10

    for y in range(HH):
        for x in range(W):
            a[y, x] = lerp(bands(dawn, 9, y / 120), bands(night, 9, y / 120), dusk(x))
    stars(a, 520, 0, W, 110, fade=lambda x, y: max(0.04, (x / F - 90) / 200))
    planet(a, X(290), 34, 15, seed=5)
    put(a, X(290) - 22, 12, CREAM); put(a, X(290) - 21, 12, CREAM)
    # a small moon trailing the planet
    for yy in range(-3, 4):
        for xx in range(-3, 4):
            if math.hypot(xx, yy) <= 3:
                put(a, X(256) + xx, 22 + yy, STONE_L if xx + yy < 1 else STONE_D)
    # sun rising over the pool
    for yy in range(-13, 14):
        for xx in range(-13, 14):
            d = math.hypot(xx, yy)
            if d <= 13:
                put(a, X(46) + xx, 96 + yy, CREAM if d < 8 else H('#fbe7a8') if d < 11 else H('#f6c880'))
    # far hills
    for x in range(W):
        h = 104 + int(7 * math.sin(x / 23) + 4 * math.sin(x / 9 + 1))
        k = min(max((x / F - 110) / 150, 0), 1)
        rect(a, x, h, x + 1, 150, lerp(H('#5a7a6a'), H('#1c2440'), k))
    # birds over the hills
    for bx, by in ((X(92), 74), (X(100), 70), (X(108), 77)):
        put(a, bx - 1, by - 1, BROWN); put(a, bx, by, BROWN); put(a, bx + 1, by, BROWN); put(a, bx + 2, by - 1, BROWN)

    def gy(x):
        u = x / F
        return 150 - int(min(max(u - 70, 0), 220) * 0.09) - int(3 * math.sin(x / 17))
    for x in range(W):
        g = gy(x)
        u = x / F
        k = min(max((u - 110) / 150, 0), 1)
        if u < 78:
            rect(a, x, g, x + 1, HH, TEAL_D); rect(a, x, g, x + 1, g + 2, TEAL_L if (x // 3) % 2 else TEAL)
            rect(a, x, g + 12, x + 1, HH, TEAL_DD)
        elif u < 96:
            rect(a, x, g, x + 1, HH, H('#d8c088')); rect(a, x, g + 8, x + 1, HH, H('#a88a58'))
        elif u < 215:
            rect(a, x, g, x + 1, HH, lerp(WOOD, WOOD_D, k)); rect(a, x, g, x + 1, g + 4, lerp(GREEN_L, GREEN_D, k))
            rect(a, x, g + 4, x + 1, g + 6, lerp(GREEN, GREEN_D, k))
            if x % 9 == 4:
                rect(a, x, g - 2, x + 1, g, lerp(GREEN_L, GREEN_D, k))  # grass tufts
        else:
            rect(a, x, g, x + 1, HH, STONE_D); rect(a, x, g, x + 1, g + 3, STONE if (x // 4) % 2 else STONE_L)
    # tide pool life: cells with a nucleus, and bubbles
    for cx, cy, r in ((26, 164, 4), (60, 170, 3), (80, 160, 2), (44, 158, 2)):
        for yy in range(-r, r + 1):
            for xx in range(-r, r + 1):
                if math.hypot(xx, yy) <= r + .3:
                    put(a, cx + xx, cy + yy, TEAL_L)
        put(a, cx, cy, CREAM); put(a, cx + 1, cy, BROWN)
    for bx, by in ((36, 158), (14, 170), (70, 166), (50, 174), (88, 172), (76, 150)):
        put(a, bx, by, CREAM)
    # a sand crawler leaving the water
    cx = X(88); cy = gy(cx)
    rect(a, cx - 3, cy - 3, cx + 3, cy, TEAL); rect(a, cx - 3, cy - 1, cx + 3, cy, TEAL_D)
    put(a, cx - 2, cy - 4, CREAM); put(a, cx + 1, cy - 4, CREAM)
    creature(a, X(118), gy(X(118)), 1)
    creature(a, X(136), gy(X(136)), 1, body=H('#4a7a6a'), belly=H('#e8d8a0'), flip=True)
    totem(a, X(168), gy(X(168))); hut(a, X(186), gy(X(186))); hut(a, X(203), gy(X(203)) + 1)
    fx = X(176)
    rect(a, fx - 1, gy(fx) - 2, fx + 2, gy(fx), WOOD_D); rect(a, fx, gy(fx) - 5, fx + 1, gy(fx) - 2, GOLD); put(a, fx, gy(fx) - 6, RED)
    tower(a, X(232), gy(X(232)), 30); tower(a, X(250), gy(X(250)), 44, 6); tower(a, X(266), gy(X(266)), 24, 7)
    t2 = X(250)
    rect(a, t2, gy(t2) - 54, t2 + 1, gy(t2) - 46, WOOD_D); rect(a, t2 + 1, gy(t2) - 54, t2 + 6, gy(t2) - 50, RED)
    # launch tower and a rocket leaving
    lx = X(300)
    rect(a, lx, gy(lx) - 26, lx + 2, gy(lx), STONE_L); rect(a, lx - 4, gy(lx) - 2, lx + 12, gy(lx), STONE_L)
    rocket(a, lx + 7, 92)
    for i in range(8):
        put(a, lx + 7 + rnd.choice((-1, 0, 1)), 104 + i * 4, CREAM)
    return a


def emblem():
    """square mark for the mods list: star core in an orbit of five stage dots"""
    a = blank(32, 32)
    for yy in range(-7, 8):
        for xx in range(-7, 8):
            d = math.hypot(xx, yy)
            c = CREAM if d <= 2.2 else TEAL_L if d <= 3.8 else TEAL if d <= 5.2 else TEAL_DD if d <= 6.6 else None
            if c:
                put(a, 16 + xx, 16 + yy, c)
    for i, c in enumerate((TEAL_L, GREEN_L, WOOD_L, STONE_L, GOLD)):
        t = math.radians(-90 + i * 72)
        px, py = 16 + round(12 * math.cos(t)), 16 + round(12 * math.sin(t))
        rect(a, px - 1, py - 1, px + 2, py + 2, c)
    return outline(a, shadow=False)


def title_buttons():
    """The title skin: cream cards with a dark brown rim, gold for the one primary button."""
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from make_ui_ornate import save as save_sprite, hexc, mix
    from make_ui_themes import flat_button
    face, lt, dk, rim = hexc("F4EAD0"), hexc("FFF8E6"), hexc("C9A36A"), hexc("2A1A0E")
    gold, gold_l, gold_d = hexc("E0B030"), hexc("F4D46A"), hexc("A87818")
    hover = hexc("E0B030")
    dis = hexc("CFC3A6")
    save_sprite(flat_button(24, 20, face, lt, dk, rim), "title_button", 4)
    save_sprite(flat_button(24, 20, face, lt, dk, rim, ring=hover), "title_button_hover", 4)
    save_sprite(flat_button(24, 20, gold, gold_l, gold_d, rim), "title_button_primary", 4)
    save_sprite(flat_button(24, 20, mix(gold, hexc("FFFFFF"), 0.2), gold_l, gold_d, rim, ring=hexc("FFF3C4")),
                "title_button_primary_hover", 4)
    save_sprite(flat_button(24, 20, dis, dis, dis, mix(rim, dis, 0.5)), "title_button_disabled", 4)


if __name__ == "__main__":
    save(logo_a(), os.path.join(TEX, "title", "logo.png"))
    save(scene_stages(), os.path.join(TEX, "title", "scene.png"))
    save(emblem(), os.path.join(ROOT, "primordia_logo.png"), 8)  # the mods list icon
    title_buttons()
    print("title screen art written")
