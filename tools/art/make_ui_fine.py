"""The thin style's sprites (client/ui/Fine): bars, face frames, pennants, the bone button, the pin and the guard curves, at two dots to a GUI pixel.

Run from the repo root: python3 tools/art/make_ui_fine.py
The design is "One thin line" (project files, art-design/screen-designs): every piece is drawn here dot by dot, then given a dark edge and a
soft shadow two dots below it.
"""
import math
import random
from pathlib import Path
from PIL import Image

OUT = Path("src/main/resources/assets/primordia/textures/gui/sprites/tidepool/fine")
LINE, GOLD = "140d0b", "ffd86b"
RAMP = {
    "us": ["152a4d", "1f4c8c", "3179cd", "5fa9ee", "b5e0ff"], "them": ["4a1218", "8c2427", "cb4034", "ef7550", "ffc9a2"],
    "bone": ["4a382c", "8d765a", "c8b18a", "ecdfbf", "fffaea"], "you": ["0f3a3a", "1a6b66", "2fa596", "64dcc6", "c9fff0"],
    "gold": ["5c3c12", "9a6a22", "d79a3a", "f3c968", "fff0b4"], "off": ["1b1411", "241b17", "2c221d", "352a24", "40342d"]}
ICON = {  # by the names of Troop.Group
    "line": ["#######", "#.....#", "#.###.#", "#.###.#", "#..#..#", ".#...#.", "..###..", "......."],
    "shock": [".#.#.#.", "..###..", ".#####.", "..###..", ".#.#.#.", "...#...", "...#...", "...#..."],
    "skirmishers": ["....###", ".....##", "....#.#", "...#...", "..#....", "##.....", ".#.....", "......."],
    "shots": ["...#...", "...#...", "..###..", ".#####.", ".#####.", ".#####.", "..###..", "......."],
    "riders": ["#..#...", "##.##..", ".##.##.", "..##.##", ".##.##.", "##.##..", "#..#...", "......."],
    "heavy_riders": [".##.##.", "#..#..#", "#.###.#", "##.#.##", "...#...", "..###..", "..###..", "...#..."],
    "running_shots": ["##.....", ".##....", "..##.##", "...#.##", "..##.##", ".##....", "##.....", "......."]}
# How long a bar's sprite is: Fine lays its flat middle end to end for a longer one.
BAR = 64


def rnd(v):
    return math.floor(v + 0.5)


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


class Fine:
    def __init__(self, w, h):
        self.w, self.h, self.im = w, h, Image.new("RGBA", (w, h), (0, 0, 0, 0))

    def dot(self, x, y, c, a=1.0):
        x, y = rnd(x), rnd(y)
        if 0 <= x < self.w and 0 <= y < self.h:
            new = rgb(c)
            if a < 1:
                was = self.im.getpixel((x, y))
                new = tuple(rnd(o + (n - o) * a) for o, n in zip(was, new))
            self.im.putpixel((x, y), new + (255,))

    def box(self, x, y, w, h, c):
        for j in range(h):
            for i in range(w):
                self.dot(x + i, y + j, c)

    def edge(self, c=LINE):
        def has(x, y):
            return 0 <= x < self.w and 0 <= y < self.h and self.im.getpixel((x, y))[3] > 200
        out = [(x, y) for y in range(self.h) for x in range(self.w) if not has(x, y) and (has(x - 1, y) or has(x + 1, y) or has(x, y - 1) or has(x, y + 1))]
        for x, y in out:
            self.dot(x, y, c)
        return self

    def save(self, name, shaded=True):
        shade = Image.new("RGBA", (self.w, self.h + 2), (0, 0, 0, 0))
        for y in range(self.h if shaded else 0):
            for x in range(self.w):
                if self.im.getpixel((x, y))[3]:
                    shade.putpixel((x, y + 2), (10, 5, 3, 82))
        shade.alpha_composite(self.im)
        OUT.mkdir(parents=True, exist_ok=True)
        shade.save(OUT / (name + ".png"))


def feather(lit):
    """A mark of skill: a feather standing on its quill, dark when it is still to be earned."""
    f = Fine(16, 18)
    tip, vane, light, quill = ("1a6b66", "ecdfbf", "fffaea", "8d765a") if lit else ("241b17", "2c221d", "352a24", "40342d")
    for y, (a, b) in enumerate([(9, 12), (8, 13), (7, 14), (6, 14), (5, 14), (4, 14), (4, 13), (3, 13), (3, 12), (3, 11), (3, 10), (3, 8), (3, 6)]):
        for x in range(a, b):
            f.dot(x, y + 1, tip if y < 4 else light if x - a < 2 else vane)
    for i in range(14):
        f.dot(11 - i * 0.72, 3 + i, quill)
    return f.edge()


def bar(w, h, kind):
    f, r, p = Fine(w + 2, h + 2), RAMP[kind], kind != "off"
    for y in range(h):
        cut = 2 if y in (0, h - 1) else 1 if y in (1, h - 2) else 0
        for x in range(cut, w - cut):
            f.dot(x + 1, y + 1, r[3 if p else 0] if y == 0 else r[4] if y == 1 and p else r[3 if p else 1] if y < h * .55 else r[2] if y < h - 1 else r[1])
    return f.edge()


def ring(d, side):
    up = 5 if side == "them" else 0
    f, m, R, bone = Fine(d + 4, d + 4 + up), (d + 3) / 2, d / 2, RAMP["bone"]
    for y in range(d + 4):
        for x in range(d + 4):
            q = math.hypot(x - m, y - m)
            if q > R or q < R - 3.6:
                continue
            lit = -((x - m) * .5 + (y - m)) / R
            f.dot(x, y + up, bone[4 if lit > .55 else 3 if lit > -.1 else 2 if lit > -.75 else 1] if q > R - 2.3 else RAMP[side][1 if lit > 0 else 3])
    if up:
        for s in (-1, 1):
            for k, w, j in ((.50, 3, 0), (.54, 3, 1), (.58, 2, 2), (.62, 2, 3), (.63, 1, 4), (.62, 1, 5)):
                for i in range(w):
                    f.dot(m + s * (R * k + i - .5), up + m - R * .86 - j, bone[2 if i else 4])
    return f.edge()


def square(z, kind):
    """A thin frame for a face z fine pixels wide, open in the middle; an empty place's is only a faint line."""
    n, f, r, room = z * 2, Fine(z * 2 + 4, z * 2 + 4), RAMP["gold" if kind == "on" else "bone"], kind == "room"
    for i in range(2, n + 2):
        for a, b, t in ((i, 2, 4), (i, 3, 3), (i, n + 1, 1), (i, n, 2), (2, i, 3), (3, i, 2), (n + 1, i, 1), (n, i, 2)):
            if a in (2, n + 1) and b in (2, n + 1) or room and (a in (3, n) or b in (3, n)):
                continue
            f.dot(a, b, r[min(4, t + 1) if kind == "hot" else t])
    if room:
        px = f.im.load()
        for y in range(2, n + 2):
            for x in range(2, n + 2):
                px[x, y] = px[x, y][:3] + (140,) if px[x, y][3] else (20, 13, 11, 115)
        return f
    for i in range(3, n + 1):
        for a, b in ((i, 1), (i, n + 2), (1, i), (n + 2, i)):
            f.dot(a, b, LINE)
        if 5 <= i <= n - 2:
            for a, b in ((i, 4), (i, n - 1), (4, i), (n - 1, i)):
                f.dot(a, b, LINE)
    return f


def plaque(kind):
    """The bone button, its flat middle laid end to end like a bar's."""
    w, h, r = BAR, 28, RAMP["bone"]
    f = Fine(w + 2, h + 2)
    for j in range(h):
        cut = {0: 3, 1: 1, 2: 1}.get(min(j, h - 1 - j), 0)
        for i in range(cut, w - cut):
            rim = i < cut + 1 or i > w - cut - 2
            c = r[4] if j < 1 else r[2] if j == h - 3 else r[1] if j > h - 3 else (r[4] if i < w / 2 else r[2]) if rim else r[4] if j < 3 else {"hot": "fff3cf", "off": "a8977b"}.get(kind, r[3])
            f.dot(i + 1, j + 1, c)
    return f.edge("8a6a34" if kind == "hot" else LINE)


def key(kind):
    """A key of the keyboard with a letter on it, its flat middle laid end to end like a bar's."""
    w, h, r = BAR, 22, RAMP[kind]
    f = Fine(w + 2, h + 2)
    for j in range(h):
        cut = 1 if j in (0, h - 1) else 0
        for i in range(cut, w - cut):
            f.dot(i + 1, j + 1, r[1] if j > 19 else r[2] if j > 18 else r[4] if j < 1 else r[3])
    return f.edge()


def mouse(lit):
    """A mouse, with the button that counts in gold."""
    f, c, gold = Fine(18, 24), RAMP["bone"], RAMP["gold"]
    for j in range(22):
        for i in range(16):
            if math.hypot(max(0, abs(i - 7.5) - 2.5), 6 - j if j < 6 else j - 15 if j > 15 else 0) > 5.8:
                continue
            k = c[4 if j < 2 else 1 if j > 19 else 3]
            if j < 9 and lit == ("left" if i < 7.5 else "right"):
                k = gold[4 if j < 2 else 2]
            if j == 9 or j < 9 and i in (7, 8):
                k = c[1]
            if i in (7, 8) and 2 < j < 8:
                k = gold[3] if lit == "wheel" else c[0]
            f.dot(i + 1, j + 1, k)
    return f.edge()


def arrow():
    """The player on a small map, looking up it."""
    f = Fine(13, 13)
    for j in range(10):
        for i in range(-(j // 2), j // 2 + 1):
            if j < 8 or abs(i) > 1:
                f.dot(6 + i, 1 + j, RAMP["bone"][4 if i < 0 else 3])
    return f.edge()


# The order wheel's pictures, 11 by 11, drawn twice as fine with their steps smoothed. By the names of FieldCommand.Say, then of Plan.
SIGN = {
    "charge": [".....#.....", "....###....", "...#####...", "..###.###..", ".###...###.", ".....#.....", "....###....", "...#####...", "..###.###..", ".###...###.", "..........."],
    "horn": [".....#####.", "....##...##", "....#.....#", "....##...##", "....#######", "....######.", "#...######.", "##.######..", "########...", ".######....", "..###......"],
    "attack": ["##.......##", "###.....###", ".###...###.", "..###.###..", "...#####...", "....###....", "...#####...", "#.###.###.#", "####...####", ".###...###.", "##.#...#.##"],
    "go": ["...##......", "...#####...", "...#######.", "...#####...", "...##......", "...##......", "...##......", "...##......", ".#.##.#....", "#..##..#...", ".######...."],
    "round_right": ["...........", "..#####....", ".#######...", "###...###..", "##.....##..", "##...#.##.#", "##...######", "##....####.", "##.....##..", "##.........", "..........."],
    "hold": ["###########", "###########", "##.......##", "##.#####.##", "##.#####.##", "##.#####.##", ".##.###.##.", ".##.###.##.", "..##.#.##..", "...#####...", ".....#....."],
    "fall_back": ["....###....", "....###....", "....###....", "....###....", ".#########.", "..#######..", "...#####...", "....###....", ".....#.....", "...........", "###########"],
    "follow": ["...##.##...", "...##.##...", ".#.##.##.#.", "##.......##", "##..###..##", "...#####...", "..#######..", "..#######..", "..#######..", "...##.##...", "..........."],
    "advance": [".....#.....", "....###....", "...#####...", "..#######..", ".#########.", "....###....", "....###....", "....###....", "....###....", "....###....", "..........."],
    "reserve": [".#########.", "..#.....#..", "..#.###.#..", "...#.#.#...", "....#.#....", ".....#.....", "....#.#....", "...#.#.#...", "..#.###.#..", "..#.....#..", ".#########."],
    "shots": [".......####", "........###", ".......####", "......##..#", ".....##....", "....##.....", "...##......", "#.##.......", "###........", ".##........", "#..#......."],
    "shape": ["###.###.###", "###.###.###", "...........", "...........", ".###...###.", ".###...###.", "...........", "...........", "....###....", "....###....", "..........."],
    "own_call": ["...........", "#....#....#", "##..###..##", "##.#####.##", "###########", "###########", "###########", ".#########.", "...........", ".#########.", "..........."],
    "retreat": ["######.....", "#....#.....", "#....#..#..", "#....#..##.", "#..#######.", "#..########", "#..#######.", "#....#..##.", "#....#..#..", "#....#.....", "######....."],
    "wall_and_shoot": [".....#.....", "....###....", "...#####...", ".....#.....", ".....#.....", ".....#.....", "...........", "#####.#####", "#####.#####", "...........", "##.#####.##"],
    "all_forward": [".#...#...#.", "###.###.###", "###.###.###", ".#...#...#.", ".#...#...#.", ".#...#...#.", "...........", "###########", "###########", "...........", "..........."],
    "push_together": ["...........", "..#.....#..", "..##...##..", "..###.###..", "#####.#####", "#####.#####", "#####.#####", "..###.###..", "..##...##..", "..#.....#..", "..........."],
    "take_the_hill": [".....###...", ".....#####.", ".....###...", ".....#.....", ".....#.....", "....###....", "...#####...", "..#######..", ".#########.", "###########", "###########"],
    "hold_the_crossing": ["...........", "...........", "#.........#", "###########", "###########", "###.....###", "##.......##", "##.......##", "...........", "##.###.###.", ".###.###.##"],
    "riders_first": ["...........", "##...##....", ".##...##...", "..##...##..", "...##...##.", "....##...##", "...##...##.", "..##...##..", ".##...##...", "##...##....", "..........."],
    "wear_them_down": ["...........", ".###...###.", "#####.#####", "#####.#####", "####.######", "#####.#####", ".###.#####.", "..###.###..", "...#.###...", "....###....", ".....#....."],
    "ring": ["....###....", "..##...##..", ".#.......#.", ".#.......#.", "#....#....#", "#...###...#", "#....#....#", ".#.......#.", ".#.......#.", "..##...##..", "....###...."]}
SIGN["machines_go"] = ["......##...", "......###..", "##########.", "###########", "##########.", "......###..", "......##...", "..##...##..", ".####.####.", ".####.####.", "..##...##.."]
SIGN["machines_back"] = [row[::-1] for row in SIGN["machines_go"]]
SIGN["machines_unload"] = ["..#.....#..", ".###...###.", "..#.....#..", ".###...###.", ".#.#...#.#.", "...........", "###########", "###########", "..##...##..", ".####.####.", "..##...##.."]
SIGN["round_left"] = [row[::-1] for row in SIGN["round_right"]]


def sign(rows, dark):
    """A picture on the order wheel, or dark on the slice that is pointed at."""
    def at(x, y):
        return 0 <= y < 11 and 0 <= x < 11 and rows[y][x] == "#"
    f, bone = Fine(24, 24), RAMP["bone"]
    for y in range(11):
        for x in range(11):
            p, u, d, l, r = at(x, y), at(x, y - 1), at(x, y + 1), at(x - 1, y), at(x + 1, y)
            four = (u if l == u and l != d and u != r else p, r if u == r and u != l and r != d else p,
                    l if d == l and d != r and l != u else p, d if r == d and r != u and d != l else p)
            for k, on in enumerate(four):
                j = y * 2 + k // 2
                if on:
                    f.dot(x * 2 + k % 2 + 1, j + 1, "4a2c12" if dark else bone[4 if j < 8 else 3 if j < 15 else 2])
    return f if dark else f.edge()


# The order wheel in dots: how far out its slices reach and begin, and, by how many there are, half the width of the picture of one lit.
OUTER, INNER, HALF = 164, 76, {4: 134, 6: 100, 8: 82}


def slices(n, lit=-1):
    """The order wheel cut into n outlined slices with a disc inside; or, lit, only that slice, in a picture round its own middle."""
    size = HALF[n] * 2 if lit >= 0 else OUTER * 2 + 24
    im, step, m = Image.new("RGBA", (size, size), (0, 0, 0, 0)), 2 * math.pi / n, size / 2 - .5
    turn = lit * step
    ox, oy = (rnd(math.sin(turn) * 120), -rnd(math.cos(turn) * 120)) if lit >= 0 else (0, 0)
    gold, bone, line = RAMP["gold"], RAMP["bone"], rgb(LINE) + (255,)
    out, first = OUTER + (5 if lit >= 0 else 0), 2 if lit >= 0 else 1
    for y in range(size):
        for x in range(size):
            dx, dy = x - m + ox, y - m + oy
            q, a = math.hypot(dx, dy), math.atan2(dx, -dy) % (2 * math.pi)
            if lit < 0 and q < INNER - 5:
                im.putpixel((x, y), rgb(bone[1]) + (255,) if q > INNER - 7 else (14, 8, 6, 184))
                continue
            if q < INNER or q > out or lit >= 0 and rnd(a / step) % n != lit:
                continue
            d = min((step / 2 - abs(a - rnd(a / step) * step)) * q - 1.6, q - INNER, out - q)
            if d < 0:
                continue
            up = -(dx * .5 + dy) / q
            shine = 4 if up > .4 else 3 if up > -.4 else 2
            if lit >= 0:
                c = line if d < 1 or 3.2 <= d < 4.2 else rgb(gold[shine]) + (255,) if d < 3.2 else rgb("fff3cf" if q > out - 26 else "f3e2b0") + (255,)
            else:
                c = line if d < 1 or 2.2 <= d < 3.2 else rgb(bone[shine]) + (255,) if d < 2.2 else (28, 18, 13, 204)
            im.putpixel((x, y), c)
    assert lit < 0 or not any(im.getpixel(at)[3] for i in range(size) for at in ((0, i), (i, 0), (size - 1, i), (i, size - 1))), (n, lit)
    im.save(OUT / (f"wheel_{n}" + (f"_{lit}" if lit >= 0 else "") + ".png"))


def plans():
    """A rolled-out plan: a hide with a line of blue, a line of red and an arrow between."""
    f, bone = Fine(30, 26), RAMP["bone"]
    f.box(3, 3, 24, 19, bone[3])
    f.box(3, 20, 24, 2, bone[2])
    for x in (1, 25):
        f.box(x, 2, 4, 22, bone[3])
        f.box(x + 3, 2, 1, 22, bone[1])
        f.box(x, 2, 4, 1, bone[4])
        f.box(x, 23, 4, 1, bone[1])
    f.box(8, 5, 14, 3, RAMP["them"][2])
    f.box(8, 16, 14, 3, RAMP["us"][2])
    for j, w in enumerate((1, 2, 3)):
        f.box(15 - w, 9 + j, w * 2, 1, bone[0])
    f.box(14, 12, 2, 3, bone[0])
    return f.edge()


def pip(kind):
    f, r = Fine(8, 8), RAMP[kind]
    for j, (a, w) in enumerate(((2, 2), (1, 4), (0, 6), (0, 6), (1, 4), (2, 2))):
        for i in range(w):
            f.dot(1 + a + i, 1 + j, r[2] if kind == "off" else r[4 if j < 2 else 3 if j < 4 else 2])
    return f.edge()


def strand(kind):
    """One full turn of the DNA strand: two threads winding round each other with rungs between. Laid end to end by Fine.strand."""
    n, h, amp, mid = 60, 13, 5, 6
    r = {"on": RAMP["you"], "off": ["1b1411", "2a2420", "3a322c", "4a4038", "5a5048"], "glow": ["ffffff"] * 5}[kind]
    rung = {"on": ("2fa596", "c9a24a"), "off": ("2a2420", "2a2420"), "glow": ("ffffff", "ffffff")}[kind]
    core = Fine(n * 3, h)  # three turns, so that the edge is right where one meets the next
    for x in range(n * 3):
        turn = x / 30 * math.pi
        a, b = mid + rnd(amp * math.sin(turn)), mid - rnd(amp * math.sin(turn))
        if x % 6 == 3 and abs(math.sin(turn)) > .45:
            for y in range(min(a, b), max(a, b)):
                core.dot(x, y, rung[y >= mid])
        front, back = (a, b) if math.cos(turn) > 0 else (b, a)
        for y, c in ((back, r[2]), (back + 1, r[1]), (front, r[4]), (front + 1, r[3])):
            core.dot(x, y, c)
    f = Fine(n * 3, h + 2)
    f.im.paste(core.im, (0, 1))
    if kind != "glow":
        f.edge()
    out = Fine(n, h)
    out.im = f.im.crop((n, 0, n * 2, h + 2))
    out.w, out.h = n, h + 2
    return out


def pin():
    f = Fine(11, 17)
    for j in range(15):
        k = rnd(min(j, 14 - j) * .62)
        for i in range(-k, k + 1):
            f.dot(5 + i, 1 + j, RAMP["bone"][4 if i < 0 else 3 if i == 0 else 1])
    return f.edge()


def pennant(side, icon, state):
    r, bone, f, h, runs = RAMP[side], RAMP["bone"], Fine(19, 29), 18, state == "running"
    a, b = (("56677d", "7f92a8") if side == "us" else ("7d5a55", "a57e76")) if runs else (r[1], r[2])
    for x in range(13):
        m = abs(x - 6)
        end = [15, 12, 16, 11, 13, 17, 12, 15, 10, 14, 11, 13, 9][x] if runs else h - (6 - m) * .7 + 1 if side == "us" else h - m * .75 + 2
        y = 0
        while y < end:
            f.dot(x + 3 + (rnd(y * y * .014) if runs else 0), y + 5,
                  r[1 if x else 3] if m == 6 and not runs else a if y > end - 2 or y < 1 or x == 4 and y > 11 or x == 9 and y > 10 else b)
            y += 1
    for off, c in ((0, bone[4]),) if runs else ((1, r[0]), (0, bone[4])):
        for j, row in enumerate(ICON[icon]):
            for i, q in enumerate(row):
                if q == "#":
                    f.dot(6 + i, 7 + j + off, c, .75 if runs else 1)
    f.box(1, 3, 17, 2, bone[3])
    f.box(1, 4, 17, 1, bone[1])
    for x in (1, 16):
        f.box(x, 2, 2, 4, bone[3])
        f.box(x, 5, 2, 1, bone[1])
    return f.edge(GOLD if state == "waver" else LINE)


def curve(step, turn):
    """On the side a blow comes from, {@code turn} eighths clockwise from the left."""
    f = Fine(80, 80)
    for y in range(80):
        for x in range(80):
            dx, dy = x - 39.5, y - 39.5
            q, a = math.hypot(dx, dy), math.atan2(dy, dx) - math.pi - turn * math.pi / 4
            a = (a + math.pi) % (2 * math.pi) - math.pi
            t = 1 - abs(a) / .72
            if step and abs(abs(a) - .24) < .055:
                continue
            if t > 0 and 31 - .8 - (3.4 if step else 2.6) * math.sqrt(t) < q < 31:
                f.dot(x, y, RAMP["them"][3 if q > 29.6 else 2] if step else "ffffff" if q > 29.6 else "dfe6ea")
    return f.edge()


# A drop of water, 9 by 9 GUI pixels as Minecraft's air bubble is: a Spawnling's moisture (client/HazardHud).
DROP = ["....X....", "....X....", "...XXX...", "...XXX...", "..XXXXX..", "..XXXXX..", "..XXXXX..", "...XXX...", "........."]


def drop(full):
    """full: 2 whole, 1 its lower half, 0 dried out."""
    im = Image.new("RGBA", (9, 9))
    on = {(x, y) for y, row in enumerate(DROP) for x, c in enumerate(row) if c == "X"}
    for x, y in {(x + dx, y + dy) for x, y in on for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))} - on:
        if 0 <= x < 9 and 0 <= y < 9:
            im.putpixel((x, y), (20, 26, 40, 255))
    for x, y in on:
        wet = full == 2 or full == 1 and y > 4
        shine = (x, y) in ((3, 4), (3, 5), (3, 6), (4, 2))
        im.putpixel((x, y), (58, 74, 84, 255) if not wet else (190, 236, 255, 255) if shine else (38, 116, 184, 255) if y == 7 else (70, 170, 226, 255))
    return im


HIDE = ["2a1a10", "4a301e", "6e4b31", "8f6a45", "b08a5e", "cfae80"]


def entry(rank):
    """The scrap of stretched hide an entry's picture is pinned on, 30 fine pixels across: tied, held by bone pins, or by gilt claws."""
    z, f = 60, Fine(60, 60)
    m, r = (z - 1) / 2, random.Random(rank)
    wob = [r.uniform(-1.2, 1.2) for _ in range(80)]
    for y in range(z):
        for x in range(z):
            u, v = (x - m) / 23, (y - m) / 23
            if abs(u) > 1.2 or abs(v) > 1.2:
                continue
            # It is pulled out at its corners and hangs in between them.
            side = 1.0 - 0.17 * (1 - min(1, abs(v)) ** 2) + wob[rnd(y / 3) % 80] / 46
            head = 1.0 - 0.17 * (1 - min(1, abs(u)) ** 2) + wob[40 + rnd(x / 3) % 40] / 46
            if abs(u) > side or abs(v) > head or abs(u) + abs(v) > 1.9:
                continue
            rim = min(side - abs(u), head - abs(v)) * 23
            lit = 3.2 - 1.1 * v - 0.5 * u + r.uniform(-.45, .45) + .5 * math.sin(x * .5 + 2 * math.sin(y * .23))
            if rim < 2.2:
                lit = 3.1 - 1.7 * v - .5 * u
            elif rim < 4:
                lit -= .9
            if math.hypot(u, v) < .62:
                lit = lit * .55 + .35  # darker in the middle, so that what lies there stands out
            f.dot(x, y, HIDE[max(0, min(5, rnd(lit)))])
    f.edge()
    gold, bone = RAMP["gold"], RAMP["bone"]
    for sx in (-1, 1):
        for sy in (-1, 1):
            cx, cy = m + sx * 21, m + sy * 21
            if rank == "task":  # a thong through a hole
                for i in range(-3, 4):
                    f.dot(cx + i * sx - sx, cy + i * sy, LINE)
                    f.dot(cx + i * sx + sx, cy + i * sy, bone[2])
                    f.dot(cx + i * sx, cy + i * sy, bone[3] if i % 2 else bone[2])
                    f.dot(cx + i * sx, cy + i * sy + 1, bone[0])
            elif rank == "goal":  # a knob of bone
                for y in range(-4, 5):
                    for x in range(-4, 5):
                        d = math.hypot(x, y)
                        if d < 4.4:
                            f.dot(cx + x, cy + y, LINE if d > 3.3 else bone[max(1, min(4, rnd(3 - .45 * (x + y) / 1.4)))])
            else:  # a gilt claw that hooks in from the corner
                for i in range(15):
                    t = i / 14
                    px, py = cx + sx * (4 - 15 * t ** 1.7), cy + sy * (4.5 - 11 * t)
                    wide = 2.5 * (1 - t ** 1.6) + .3
                    for y in range(-4, 5):
                        for x in range(-4, 5):
                            d = math.hypot(x, y)
                            if d <= wide + 1 and d > wide and f.im.getpixel((max(0, min(59, rnd(px + x))), max(0, min(59, rnd(py + y)))))[:3] not in map(rgb, gold):
                                f.dot(px + x, py + y, LINE)
                            elif d <= wide:
                                f.dot(px + x, py + y, gold[max(1, min(4, rnd(2.6 - (x + y) * .5 + t)))])
    return f


def run():
    for rank in ("task", "goal", "challenge"):
        entry(rank).save("entry_" + rank)
    for kind in ("us", "them", "you", "gold", "off"):
        for h in (3, 4, 6, 9):
            bar(BAR, h, kind).save(f"bar{h}_{kind}")
    for side in ("us", "them"):
        ring(34, side).save(f"ring_{side}")
        for icon in ICON:
            for state in ("", "waver", "running"):
                pennant(side, icon, state).save(f"pennant_{side}_{icon}" + ("_" + state if state else ""))
    for kind in ("", "hot", "on", "room"):
        square(21, kind).save("square" + ("_" + kind if kind else ""))
    for kind in ("", "hot", "off"):
        plaque(kind).save("plaque" + ("_" + kind if kind else ""))
    for kind in ("gold", "you", "off"):
        pip(kind).save("pip_" + kind)
    key("bone").save("key")
    key("gold").save("key_on")
    for lit in ("left", "right", "wheel"):
        mouse(lit).save("mouse_" + lit)
    arrow().save("arrow")
    for name, rows in SIGN.items():
        sign(rows, False).save("sign_" + name)
        sign(rows, True).save("sign_" + name + "_on", False)
    for n in HALF:
        for lit in range(-1, n):
            slices(n, lit)
    plans().save("plans")
    pin().save("pin")
    for kind in ("on", "off", "glow"):
        s = strand(kind).im
        s.save(OUT / f"strand_{kind}.png")
        assert s.size == (60, 15), s.size
    for full, end in ((2, ""), (1, "_going"), (0, "_spent")):
        drop(full).save(OUT.parent / f"icon_moisture{end}.png")
    feather(True).save("feather")
    feather(False).save("feather_off")
    for turn in range(8):
        curve(False, turn).save(f"guard_{turn}")
        curve(True, turn).save(f"step_{turn}")


if __name__ == "__main__":
    run()
    print("wrote", OUT)
