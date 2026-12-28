"""Draws the apex lair maps, one picture for each land: assets/primordia/textures/map/lair/<land>.png (docs/lair-maps.md),
and their icons, textures/item/lair_map/<land>.png.

Every map is a painted hide. The hide, its stitches, what is tied to it and its paints go with the land. A carved totem
hints at what waits there: it must never show what the apex looks like, so it is a made thing with one trait at the most.

Usage, from the repository root:
    python3 tools/art/make_lair_maps.py [land ...]
    ./gradlew lairMapPreview     # all twelve as the game puts them together, to build/lair-maps/

Each picture is 384x180 (core/arena/LairMapArt reads it):
    0,0    160x160  the hide. A pixel of alpha 254 is its rim, where no land is painted
    160,0  160x160  what lies over the land: what is tied to the hide, the totem and the skull at the lair
    0,160  14x10 each  the little drawings, in the order of SIGNS, 27 to a row
    320,0  5 across, a row for each kind of ground: three tones, then a shore's line and a wave for water. Alpha is the strength
"""
import math
import os
import sys

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/assets/primordia/textures/map/lair")
ICONS = os.path.join(OUT, "../../item/lair_map")
S = 160
Y, X = np.mgrid[0:S, 0:S]
U, V = X - 79.5, Y - 79.5


def hx(s): return np.array([int(s[i:i + 2], 16) for i in (0, 2, 4)], float)
def mix(a, b, k): return np.asarray(a, float) * (1 - k) + np.asarray(b, float) * k


def noise(f, seed=0, x=X, y=Y):
    x, y = x * f + seed * 17.3, y * f + seed * 9.1
    xi, yi = np.floor(x).astype(int), np.floor(y).astype(int)
    fx, fy = x - xi, y - yi
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)

    def h(a, b):
        n = (a * 374761393 + b * 668265263 + seed * 982451653) & 0xffffffff
        n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
        return ((n ^ (n >> 16)) & 0xffff) / 65535
    return (h(xi, yi) * (1 - fx) + h(xi + 1, yi) * fx) * (1 - fy) + (h(xi, yi + 1) * (1 - fx) + h(xi + 1, yi + 1) * fx) * fy


def fbm(f, s=0): return (noise(f, s) * 4 + noise(f * 2, s + 1) * 2 + noise(f * 4, s + 2)) / 7


CHECK = np.tile(np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]) / 16, (S // 4, S // 4))


def ramp(v, cols, d=.7):
    """0..1 into flat tones, with a little checkering where two meet"""
    n = len(cols)
    return np.array([hx(c) for c in cols])[np.clip(np.floor(np.clip(v, 0, .99) * n + (CHECK - .5) * d), 0, n - 1).astype(int)]


def near(m, r=1):
    for _ in range(r):
        p = np.pad(m, 1)
        m = p[1:-1, 1:-1] | p[:-2, 1:-1] | p[2:, 1:-1] | p[1:-1, :-2] | p[1:-1, 2:]
    return m


def depth(m, n=14):
    d, k = np.zeros(m.shape, int), m.copy()
    for _ in range(n):
        p = np.pad(k, 1)
        k = p[1:-1, 1:-1] & p[:-2, 1:-1] & p[2:, 1:-1] & p[1:-1, :-2] & p[1:-1, 2:]
        d += k
    return d


# ---- the hide ---------------------------------------------------------------------------------------------------------

def sheet(seed, rag=2.2, lobes=False, power=7, size=71):
    d = (np.abs(U) ** power + np.abs(V) ** power) ** (1 / power) + (fbm(.09, seed) - .5) * rag * 3
    m = d < size
    if lobes:  # a hide's four legs
        for sx in (-1, 1):
            for sy in (-1, 1):
                p, q = (U * sx + V * sy) / 1.414, np.abs(U * sx - V * sy) / 1.414
                m |= (p > 70) & (p < 101 + (fbm(.1, seed + 3) - .5) * 8) & (q < 11 - (p - 84) * .18 + (fbm(.12, seed + 5) - .5) * 5)
    return m


# ---- what is laid over a sheet: every one of these draws on `o`, which has its own alpha ----------------------------------

class Over:
    def __init__(self): self.a = np.zeros((S, S, 4))
    def px(self, x, y, c, al=255):
        x, y = round(x), round(y)
        if 0 <= x < S and 0 <= y < S: self.a[y, x] = (*np.asarray(c, float)[:3], al)

    def blob(self, x, y, n, inside, col):
        for j in range(-n, n + 1):
            for i in range(-n, n + 1):
                k = inside(i, j)
                if k: self.px(x + i, y + j, col(i, j, k))

    def leaf(self, x, y, a, n, c1, c2, ink, wide=.42, rib='E6F2A0'):
        ca, sa = math.cos(a), math.sin(a)
        for j in range(-n, n + 1):
            for i in range(-n, n + 1):
                u, v = i * ca + j * sa, -i * sa + j * ca
                if not 0 <= u <= n: continue
                w = n * wide * math.sin(min(1, u / n) * math.pi) ** .8
                if abs(v) <= w + .9: self.px(x + i, y + j, ink if abs(v) > w - .1 else c1 if v < -.4 else c2 if v > .4 else mix(c1, hx(rib), .35))

    def shard(self, x, y, a, n, w, tones, back=2):
        """A crystal, a splinter or a spine: outline, lit side, middle and shade"""
        ca, sa = math.cos(a), math.sin(a)
        k, l, b, d = (hx(t) for t in tones)
        for j in range(-n - 2, n + 3):
            for i in range(-n - 2, n + 3):
                u, v = i * ca + j * sa, -i * sa + j * ca
                if not -back <= u <= n: continue
                ww = w * (1 if u < n * .6 else max(0, (n - u) / (n * .4)))
                if abs(v) <= ww + .8: self.px(x + i, y + j, k if abs(v) > ww - .2 else l if v < -ww * .35 else b if v < ww * .3 else d)

    def rope(self, pts, tones, w=1, twist=4):
        k, a, b = (hx(t) for t in tones)
        for x, y in pts:
            for j in range(-w - 1, w + 2):
                for i in range(-w - 1, w + 2):
                    if math.hypot(i, j) > w + .6: self.px(x + i, y + j, k)
        for n, (x, y) in enumerate(pts):
            for j in range(-w, w + 1):
                for i in range(-w, w + 1):
                    if math.hypot(i, j) <= w + .5: self.px(x + i, y + j, a if (round(x) + round(y) + (i - j)) % twist < twist / 2 else b)


# ---- what is tied to the hides -------------------------------------------------------------------------------------------

CORNERS = ((14, 145), (145, 145), (145, 14))  # the totem has the fourth


def leaves(o, ink):
    r = np.random.default_rng(4)
    for x, y in CORNERS:
        out = math.atan2(y - 80, x - 80)
        for da, n in ((-1.5, 10), (1.5, 10), (-.8, 12), (.8, 12), (0, 13)):
            g = [('86A84A', '4E7434'), ('A3BC5A', '66883C'), ('6C9444', '3E622E')][r.integers(3)]
            o.leaf(x - 5 * math.cos(out), y - 5 * math.sin(out), out + da + r.uniform(-.15, .15), n, hx(g[0]), hx(g[1]), ink, .42, 'DDE0A0')


def crystals(tones):
    def tie(o, ink):
        for x, y in CORNERS:
            a = math.atan2(80 - y, 80 - x) + math.pi
            for da, n, w in ((-.9, 11, 2.2), (.9, 11, 2.2), (-.45, 15, 2.6), (.4, 14, 2.6), (0, 18, 3)): o.shard(x - 6 * math.cos(a), y - 6 * math.sin(a), a + da, n, w, tones)
    return tie


def beads(tones, n=4):
    """Clay or stone beads on a thong from each corner of the foot, and along it"""
    def tie(o, ink):
        k, l, b = (hx(t) for t in tones)
        for x0 in (30, 48, 66, 94, 112, 130):
            for q in range(n if x0 in (30, 130, 66, 94) else n - 1):
                y = 149 + q * 4 - 2
                o.blob(x0, y, 2, lambda i, j: 0 if abs(i) + abs(j) > 3 else 2 if abs(i) == 2 or abs(j) == 2 else 1, lambda i, j, s, q=q: k if s == 2 else (l if i + j < 1 else b) if q % 2 == 0 else mix(b, k, .35))
    return tie


def feathers(cols):
    def tie(o, ink):
        for x, y in CORNERS:
            out = math.atan2(y - 80, x - 80)
            for i, da in enumerate((-.7, .7, 0)):
                a, b = cols[i % len(cols)]
                o.leaf(x - 6 * math.cos(out), y - 6 * math.sin(out), out + da, 16, hx(a), hx(b), ink, .22, 'F6ECD0')
    return tie


def wheat(o, ink):
    for x, y in CORNERS:
        a0 = math.atan2(y - 80, x - 80)
        for da in (-.6, .6, 0):
            a = a0 + da
            cx, cy, n = x - 9 * math.cos(a0), y - 9 * math.sin(a0), 15
            for t in range(n): o.px(cx + math.cos(a) * t, cy + math.sin(a) * t, hx('8A6A28'))
            for t in range(5, n, 3):
                for s in (-1, 1): o.leaf(cx + math.cos(a) * t, cy + math.sin(a) * t, a + s * .6, 5, hx('F0CC68'), hx('B98A34'), ink, .4, 'FFF6D0')
            o.leaf(cx + math.cos(a) * n, cy + math.sin(a) * n, a, 6, hx('F0CC68'), hx('B98A34'), ink, .4, 'FFF6D0')
        o.rope([(x - 6 * math.cos(a0) + math.cos(a0 + 1.57) * q, y - 6 * math.sin(a0) + math.sin(a0 + 1.57) * q) for q in np.arange(-4, 4.1, .5)], ('4A1E14', 'C2553A', '8E3226'))


def shells(cols):
    def tie(o, ink):
        for n, (x, y, R) in enumerate(((14, 145, 6), (145, 145, 6), (145, 14, 6), (40, 151, 4), (60, 152, 3), (100, 152, 3), (120, 151, 4))):
            a = math.atan2(y - 80, x - 80)
            c1, c2 = cols[n % len(cols)]
            o.blob(x, y, R + 1, lambda i, j: 0 if math.hypot(i, j) > R + .4 or i * math.cos(a) + j * math.sin(a) < -R * .4 else 2 if math.hypot(i, j) > R - .7 else 1,
                   lambda i, j, k: ink if k == 2 else hx(c1) if int((math.atan2(j, i) - a + 7) * 4) % 2 else hx(c2))
    return tie


def moss(o, ink):
    r = np.random.default_rng(8)
    for x in range(20, 142, 4):
        for t in range(int(r.integers(3, 11))): o.px(x + (t // 3) % 2, 147 + t, [hx('5C7A3C'), hx('3B5530')][t % 2])
    for x, y in CORNERS:
        for dx, dy, R in ((-5, 3, 5), (5, -2, 6), (1, 6, 4)):
            o.blob(x + dx, y + dy, R, lambda i, j: 0 if math.hypot(i, j * 1.35) > R or (i > 0 and abs(j) < 1 and i > 1) else 2 if math.hypot(i, j * 1.35) > R - 1.1 else 1,
                   lambda i, j, k: ink if k == 2 else hx('8CA052') if i + j < 1 else hx('5C7A3C'))


# ---- the land on them -------------------------------------------------------------------------------------------------

# In the order of LairMapArt.Ground: three tones each.
GROUND = dict(WATER=('2F7F9C', '4297AE', '66B4C2'), REEF=('3A9CA8', '52B4B4', '7CCDC2'), BEACH=('E6D29A', 'EDDCAA', 'DFC88C'), PLAINS=('A8C264', 'B7CE74', '9CB858'),
              FOREST=('86A854', '94B460', '7A9C4C'), JUNGLE=('7DB04C', '8CBC58', '70A244'), TAIGA=('7C9C72', '8AA97E', '6F9068'), SAVANNA=('C9B45C', 'D4C06A', 'BDA850'),
              DESERT=('EBD08E', 'F1DA9E', 'E2C480'), BADLANDS=('DB8A4C', 'E39A5A', 'CF7A40'), SWAMP=('7E8A4A', '8C9856', '707C40'), SNOW=('E4EDF2', 'F2F7F9', 'D6E3EB'),
              SNOW_WOOD=('CBDDE4', 'DAE8EC', 'BDD2DB'), ICE=('A9DCF0', 'C3EAF6', '8FCBE8'), HILLS=('A8AE98', 'B5BAA5', '9AA18B'), PEAKS=('CBD6E2', 'DDE6EE', 'B9C8D8'),
              BLOSSOM=('E6B4C4', 'EEC4D0', 'DBA2B4'), MUSHROOM=('A890A0', 'B69EAE', '9A8292'))
# In the order of LairMapArt.Sign. # is the land's ink, a to d light to dark, t a trunk, w white, and r y p a berry's red, yellow and pink.
SIGNS = [
    ('JUNGLE_TREE', '7FC043 3F8F35 1F5E31', ["..#####..", ".#aaabb#.", "#aabbbbc#", "#bb#bcbc#", ".##cc###.", "..#t#....", "...t#....", "...tt#..."]),
    ('PALM', '8FCB4A 4B9A34 1F5E31', ["...##.##.", "..#aa#ab#", ".#abb#bc#", "#ab##b##.", ".#.#t#...", "...#t....", "...t#...."]),
    ('OAK', '9CC24E 5F9438 35602C', ["..###..", ".#aab#.", "#aabbc#", "#abbcc#", ".#ccc#.", "..#t#..", "...t..."]),
    ('BIRCH', 'C6D66A 94B048 5F7E34', ["..##..", ".#ab#.", "#aabc#", "#abbc#", "#abcc#", ".#bc#.", "..w#..", "..w..."]),
    ('RED_TREE', 'F2B04A DB7A30 A34A22', ["..###..", ".#aab#.", "#aabbc#", "#abbcc#", ".#ccc#.", "..#t#..", "...t..."]),
    ('SPRUCE', '6FA274 3F7552 234F40', ["...#...", "..#a#..", "..#b#..", ".#abc#.", ".#bbc#.", "#abbcc#", "##bcc##", "...t..."]),
    ('SNOW_SPRUCE', '7FA59B 4C7C7A 2B5560', ["...#...", "..#w#..", "..#b#..", ".#wwc#.", ".#bbc#.", "#wwbcc#", "##bcc##", "...t..."]),
    ('ACACIA', 'B4C25A 84983A 566A2A', [".########.", "#aaaabbbc#", ".##bcc###.", "...#t#....", "....t#....", "....t....."]),
    ('BLOSSOM_TREE', 'FFD8E4 F2A0BC C46A8E', ["..###..", ".#aab#.", "#aabbc#", "#abbcc#", ".#ccc#.", "..#t#..", "...t..."]),
    ('MANGROVE', '8CA04C 5A7838 34502A', ["..####..", ".#abbb#.", "#abbbcc#", "#bc#cbc#", ".#.tt.#.", "..t##t..", ".t#..#t."]),
    ('CACTUS', '7FAE4A 5E8A3A 3F6A30', ["..#..", "#.a.#", "#a#c#", ".aac.", "..a..", "..c.."]),
    ('BUTTE', 'E88A45 C2552B 7E3322', ["..#######...", ".#aaaaabc#..", ".#bbbbbcc#..", ".#aaaaacc##.", "#bbbbbbccc#.", "#aaaaaaaccc#", "#bbbbbbbcccc"]),
    ('SPIRE', 'E88A45 C2552B 7E3322', ["..##..", ".#ac#.", ".#bc#.", ".#ac#.", "#bbcc#", "#aacc#", "#bbbcc"]),
    ('DUNE', 'F8E6B0 E6C684 C09A58', ["....####...", "..##aaab##.", ".#aaaabbcc#"]),
    ('TUFT', '000000 000000 000000', ["#.#.#", ".###."]),
    ('GRASS', 'E6D27A B8A048 8A7434', ["a.a.a", "ab.ba", ".bbc."]),
    ('FLOWERS', 'FFFFFF F2C84A E0604A', ["b..c.", "..b..", "c...b"]),
    ('WHEAT', 'FFE080 DDAA3C 9A6A20', [".a.a.a.", "#a#a#a#", ".b.b.b.", ".c.c.c."]),
    ('REEDS', 'B08A4C 7A5A30 4A5A2C', [".b..b.", ".b#.b#", ".c.bc.", "#c#c#c", ".#c#c."]),
    ('PEAK', 'C2D0DE 8FA5BF 607A9C', [".....#.....", "....#w#....", "...#wwc#...", "...#wbcc#..", "..#wabcc#..", ".#aaabccc#.", "#aabbbcccc#"]),
    ('CRAG', 'B4BCC0 8C959C 626C78', ["...#...", "..#a#..", ".#abc#.", ".#abc#.", "#aabcc#"]),
    ('SNOW_CRAG', 'B9C9DA 8FA5BF 607A9C', ["...#...", "..#w#..", ".#wbc#.", ".#abc#.", "#aabcc#"]),
    ('RIDGE', 'B4BCC0 8C959C 626C78', ["....#.....#...", "...#a#...#a#..", "..#aac#.#abc#.", ".#aabcc#abbcc#", "#aaabccc#bbccc"]),
    ('ICE_SPIKE', 'F2FCFF 9FDCF5 5AA5D6', ["..#..", ".#a#.", ".#a#.", "#abc#", "#abc#", "#abc#"]),
    ('MUSHROOM', 'E86A5A B83A3A 7A2430', ["..###..", ".#aab#.", "#awbbc#", "##www##", "..#w#..", "..#w#.."]),
    ('CORAL', 'FF9A84 E8604E A83440', ["#.#.#..", "a#a.a#.", ".aa#b.#", "..ab#b.", "..bbb..", "...c..."]),
    ('KELP', '7FD08A 3F9E68 1F6E54', ["..a..", ".b...", "..a.b", "..ba.", ".b.b.", "..b.."]),
    ('TUBES', 'FFE08A EEA83C B0702A', [".##...", "#aa#..", ".bc##.", ".bcaa#", ".bcbc.", ".bcbc."]),
]
assert all(len(s[2]) <= 10 and all(len(r) <= 14 for r in s[2]) for s in SIGNS)

# The totems: the left half of each head with its middle column last, then how its pole is cut and how wide it is.
# # the ink, a light, b middle, c shade, r the land's second paint, k a hollow.
TOTEMS = dict(
    JUNGLE=(["...........#a", "......#...#ab", ".....#r#.#abb", "...#.#rr#abbb", "..#r##rr#abbb", "..#rr#r#abbbb", "...#rr#abbbbb", "....##aabbbbb", "...#aabbbbbbb", "...#abkkkbbbb", "...#abbkkkbbc", "...#abbbbbbbc", "...#cbbbbbbcc", "....#cbbbbbbb", "....#kkkkkkkk", "....#kakkkkkk", "....#cabccccc", ".....#a######", ".....#a#....."], 'leaf', 6),
    SNOWY=([".........####", ".......##aaaa", "......#aabbbb", ".....#abbbbbb", ".....#abccccc", "....#abbkkkbb", "...#aabbkkkbb", "..#aabbbbbbbc", "..#abbbbbbbcc", "..#abbcbbbbbb", "..#abcwwckkkk", "..#ab#ww#cccc", "...#c#ww#bbbb", "....##w#bbbbb", "......#.#cccc"], 'wide', 9),
    BADLANDS=([".#...........", "#w#..........", "#ww#.........", "#sww#........", ".#sww#...####", ".#ssww###aaaa", "..#sswwaabbbb", "...##saabbbbb", ".....#abbbbbb", ".....#abkkbbb", ".....#abbkkbc", ".....#abbbbbc", ".....#cbbbbbb", "......#cbbkbb", "......#cbbbbb", ".......#ccccc"], 'zig', 7),
    DESERT=(["...###.......", "..#arr#......", ".#ar##r#.....", ".#ar#.#r#....", ".#arr#.#.....", "..#arr#######", "...#rr#aabbbb", ".....#aabbbbb", "....#aabbbbbb", "....#abkbkbbb", "....#abbbbbbb", "....#abbkbkbc", "....#cbbbbbbc", ".....#cbbbbbb", ".....#kwkkwkk", "......#cccccc"], 'glyph', 7),
    FOREST=(["#.#..........", "a#a#.#.......", "#a#a#a#......", ".#aab#.......", "..#abb#......", "...#abb#.####", "....#abb#aaaa", ".....##aabbbb", "......#abbbbb", "......#abbbbb", "......#akkbbb", "......#akkbbb", "......#abbbbc", ".......#bbbbc", ".......#cbbkb", "........#cbbb", ".........#ccc"], 'root', 6),
    SWAMP=([".....###.....", "....#aaa#....", "...#akkab#...", "...#abbbb####", "..#aabbbbbbbb", ".#aabbbbbbbbb", ".#abbbbbbbbbb", "#abbbbbbbbbbb", "#akkkkkkkkkkk", "#akwkkwkkwkkw", "#akkkkkkkkkkk", "#cbbbbbbbbbbb", ".#cbbbbbbbbbb", "..#cccccccccc"], 'drip', 9),
    PLAINS=(["....r...r...r", "....#r..#r..r", ".....#r#.#r#r", "......#aa#aaa", ".....#aaaaaab", "....#aaabbbbb", "....#aabkkbbb", "....#aabkkbbb", "....#abbbbbbb", ".....#abbbbbc", ".....#cbbkkkk", "......#cbbbbb", ".......#rrrrr"], 'straw', 6),
    SAVANNA=(["r.....r.....r", ".r#...#r...#r", ".#r#...r#..#r", "..#rr##rr###r", "...#rrrrrrrrr", "r...#rraaaaaa", "#rrr#raabbbbb", ".##rrrabbbbbb", "...#rrabkkbbb", "r###rrabbkkbc", "#rrrrrabbbbbc", ".####rrcbbbbb", "...#rrrcbkkkk", "..#rr#rrcbbbb", ".#r#..#rrcccc", ".#...#r###rrr"], 'sun', 6),
    COAST=(["....r....r...", "..r.#r#.r#...", "..#r#r#r#...r", "...#rrr#...#r", "....#rr#####r", ".....#raaaaaa", "....#aabbbbbb", "...#aabbbbbbb", "...#abbbbbbbb", "...#abk#kbbbb", "...#abbkbbbbb", "...#abk#kbbbc", "...#cbbbbbbcc", "....#cbbbbbbb", "....#kkkkkkkk", ".....#ccccccc"], 'rope', 7),
    HILLS=(["............#", "........#..#a", ".......#a##ab", "....#..#ab#ab", "...#a#.#ab#ab", "...#ab##abbab", "...#abb#abbbb", "....#aaaabbbb", "....#aabbbbbb", "...#aabbbbbbb", "...#acccccccc", "...#abkkkkbbb", "...#abbbbbbbc", "...#cbbbbbbbc", "...#cbbbbbbbb", "....#ckkkkkkk", "....#cccccccc"], 'block', 8),
    REEF=(["............#", "..........##r", "....#....#rrr", "...#r#..#rrrr", "...#rr##rrrrr", "....#rraaaaaa", "....#raabbbbb", ".....#abbbbbb", "..##.#abkkkbb", ".#rr##abkwkbb", "#rrrr#abkkkbb", ".#rrr#abbbbbb", "..#rr#cbbbbbb", "...##.#cbbkkk", ".......#cbbbb", "........#r#cc", ".......#r#..#"], 'wave', 6),
    CAVES=(["#a#..........", "#aa#.........", "#aba#........", "#abra#.......", ".#abra#......", ".#abrra#.####", "..#abrra#aaaa", "..#cabrraabbb", "...#cabaabbbb", "....##aabbbbb", ".....#abbbbbb", ".....#abccccc", ".....#abbbbbb", ".....#ckkkkkk", ".....#ckwkkwk", "......#kkkkkk", ".......#ccccc"], 'crystal', 7),
)

CUTS = dict(
    leaf=lambda x, y: (x + y) % 6 == 0 or (y - x) % 12 == 5, wide=lambda x, y: y % 7 == 3 or (y % 7 == 5 and x % 3 == 0), zig=lambda x, y: (y + abs((x % 6) - 3)) % 6 == 0,
    glyph=lambda x, y: y % 6 == 0 or (y % 6 in (2, 4) and x % 4 == 1) or (y % 6 == 3 and x % 4 != 3), root=lambda x, y: (x + (y // 4) % 2) % 4 == 0,
    drip=lambda x, y: x % 3 == 0 and y % 11 < 4 + (x * 7) % 6, straw=lambda x, y: x % 2 == 0 and y % 8 != 0, sun=lambda x, y: math.hypot(x, y - 9) % 4 < 1,
    rope=lambda x, y: (x + y) % 3 == 0 and y % 10 < 5, block=lambda x, y: y % 6 == 0 or (x + (y // 6 % 2) * 4) % 8 == 0, wave=lambda x, y: (y + round(math.sin(x * 1.05) * 1.5)) % 5 == 0,
    crystal=lambda x, y: (abs(x) + y) % 7 == 0)


def totem(o, land, x0, y0, tones, second, ink):
    """A pole with a head cut on it, standing on a mound: painted flat, lit from the left"""
    head, cut, w = TOTEMS[land]
    a, b, c = (hx(t) for t in tones)
    second = hx(second)
    pal = {'#': ink, 'a': a, 'b': b, 'c': c, 'r': second, 'k': mix(c, ink, .75), 'w': hx('F3E6C6'), 's': hx('C2AE86')}
    cx, h, tall = x0 + 12, len(head), 44
    for y in range(h - 1, tall):  # the pole, with a collar and two bands
        j = y - h + 1
        band = j in (0, 1) or j in (10, 11)
        ww = w - 1 + (1 if band else 0) + (1 if y > tall - 4 else 0)
        for i in range(-ww, ww + 1):
            t = a if i < -ww * .4 else b if i < ww * .45 else c
            if band: t = second if j % 10 == 0 or i % 3 else mix(second, ink, .4)
            elif CUTS[cut](i, j): t = mix(t, ink, .5)
            o.px(cx + i, y0 + y, ink if abs(i) == ww or j in (2, 9, 12) else t)
    for i in range(-12, 13):  # its mound
        top = tall - 1 + int((i / 6) ** 2 * .6)
        for y in range(top, tall + 3): o.px(cx + i, y0 + y, ink if y == top or y == tall + 2 else mix(c, ink, .25) if (i + y) % 4 else b)
    for y, row in enumerate(head):
        assert len(row) == 13, (land, row)
        for i, ch in enumerate(row + row[-2::-1]):
            if ch == '.': continue
            if i > 12 and ch == 'a': ch = 'b'  # the far side is in shade
            elif i > 12 and ch == 'b' and i > 17: ch = 'c'
            o.px(x0 + i, y0 + y, pal[ch])


# For each land: the hide's five tones, rim to middle; the stitches and their way; what is tied to it; its ink, its first paint and its second;
# the totem's three tones; and how strongly its ground is painted.
LANDS = dict(
    JUNGLE=(('5E5A30', '85803F', 'A89E58', 'BDB26C', 'CBC07E'), ('4E7434', 'cross'), leaves, '2A2A18', '5F8A3A', 'B5492C', ('B98C54', '8E6438', '5E3E24'), .5),
    SNOWY=(('8497A6', 'A9BAC5', 'C9D4DA', 'DBE2E4', 'E8EBE8'), ('4F7F9C', 'long'), crystals(('2C4F78', 'F2FCFF', 'A9DCF0', '6AA8D0')), '283440', '6E90A4', '3F7CA8', ('EFE6D0', 'CFC2A4', '988A6E'), .5),
    BADLANDS=(('7A3A22', 'A2552E', 'C27A46', 'D29459', 'DDA76C'), ('4A1A12', 'zig'), beads(('4A1A12', 'EBC48D', 'B65A2E')), '3A1810', 'A8472A', 'F0D9A4', ('CC6E3C', 'A24A28', '6C2C1A'), .5),
    DESERT=(('9A7038', 'BD9452', 'D6B274', 'E3C68C', 'EBD39E'), ('B0782C', 'long'), beads(('5A3A18', 'F2C04A', '3F9A98'), 3), '46301A', 'C99646', '2F8C8C', ('EBD09A', 'CDA768', '947040'), .45),
    FOREST=(('4E3320', '74502F', '976C42', 'B08455', 'C09765'), ('E0B070', 'cross'), feathers((('E09A3C', 'A8502A'), ('C4602A', '8A3420'), ('B8A048', '6E7A34'))), '2A180E', '7A7A34', 'D0702E', ('A87C4C', '7C5632', '503420'), .5),
    SWAMP=(('3C3A24', '5C5A34', '7C7846', '928C54', 'A29A62'), ('2C3A20', 'zig'), moss, '1E2014', '66753A', 'B8405A', ('9A9A5C', '6C7040', '454A2C'), .5),
    PLAINS=(('94702E', 'BC9444', 'D8B460', 'E6C878', 'EED68E'), ('A23C28', 'cross'), wheat, '46300F', 'C09A3C', 'B4452C', ('F0D27C', 'CFA548', '94702E'), .45),
    SAVANNA=(('2C160E', '63321A', 'A8662E', 'CD9148', 'DBA65C'), ('2A140C', 'long'), feathers((('F2A03C', 'C2501E'), ('E8C060', 'B87A2C'), ('5A2A18', '2E140C'))), '2E150B', 'B87830', 'E2601E', ('94603A', '683E24', '3E2214'), .45),
    COAST=(('6E7E7E', '96A09A', 'B8BAAA', 'CCCAB6', 'D8D4C0'), ('8C6A40', 'rope'), shells((('F6DCC4', 'D89880'), ('FFF2DC', 'C8B090'))), '22303A', '6F8F88', 'D8604E', ('C6BCA4', '9A8F7A', '686256'), .5),
    HILLS=(('4A515A', '6E757C', '91969A', 'A6AAAB', 'B4B7B6'), ('2C333D', 'zig'), crystals(('232A34', 'C2CCD4', '8492A2', '56647A')), '20262F', '727E72', 'D09A34', ('A9B2BA', '7A8590', '505A66'), .5),
    REEF=(('2C5A70', '4C8494', '78A8AE', '94BEBE', 'A8CCC8'), ('E4C468', 'rope'), shells((('FFE6B0', 'E8A85C'), ('F4C8D0', 'C880A0'))), '14304A', '3F8C94', 'E8B048', ('E6DCC0', 'BCAE8C', '84785E'), .6),
    CAVES=(('2A2436', '463E58', '675D7C', '7F7494', '9086A4'), ('B884F0', 'cross'), crystals(('2A1450', 'F0D8FF', 'B884F0', '7A48C0')), '17121F', '5F5476', 'A468E0', ('9A8FAE', '6A6080', '423A56'), .5),
)
SKULL = [".#.........#.", "#w#.......#w#", "#ww#.....#ww#", "#sww#####wws#", ".#wwwwwwwww#.", "..#wwwwwww#..", "..#k#www#k#..", "..#kk#w#kk#..", "..#wwwkwws#..",
         "..##wwwws##..", ".#w#w#w#w#w#.", ".#w#s#s#s#w#.", "..#w#####w#..", "...#.....#..."]


def stitched(img, d, m, thread, way):
    """The thread round the hide, a stitch every few pixels along its edge"""
    col, dark = hx(thread), mix(hx(thread), (20, 14, 10), .5)
    if way == 'rope':
        rope = m & (d > 2) & (d < 6)
        img[rope] = np.where(((X + Y) % 5 < 3)[..., None], col, mix(col, (30, 20, 16), .45))[rope]
        return
    if way == 'long':
        img[(d == 4) & m & ((np.arctan2(V, U) * 80).astype(int) % 9 < 6)] = col
        return
    edge = sorted(np.argwhere(m & (d == 4)).tolist(), key=lambda p: math.atan2(p[0] - 79.5, p[1] - 79.5))
    last, n = (-99, -99), 0
    for y, x in edge:
        if math.hypot(y - last[0], x - last[1]) < (8 if way == 'cross' else 5): continue
        last, n = (y, x), n + 1
        for t in (-2, -1, 0, 1, 2):
            for s in ((-1, 1) if way == 'cross' else (1 if n % 2 else -1,)):
                if 0 <= y + t < S - 1 and 0 <= x + t * s < S and m[y + t, x + t * s]:
                    img[y + t, x + t * s] = col
                    if m[y + t + 1, x + t * s] and way != 'cross': img[y + t + 1, x + t * s] = dark


def drawing(rows, pal):
    out = np.zeros((10, 14, 4))
    w, h = max(map(len, rows)), len(rows)
    for j, row in enumerate(rows):
        for i, c in enumerate(row):
            if c in pal: out[10 - h + j, (14 - w) // 2 + i] = (*pal[c], 255)
    return out


def make(land):
    tones, (thread, way), tie, ink, first, second, wood, strength = LANDS[land]
    ink, first, paper = hx(ink), hx(first), hx(tones[3])
    seed = 3 + 10 * list(LANDS).index(land)
    m = sheet(seed, 2.4, True)
    d = depth(m)
    img = ramp(np.clip(d / 14, 0, 1) * .62 + fbm(.05, seed + 5) * .42, tones, .8)
    spots = (noise(.9, 4) > .93) & m
    img[spots] = mix(img[spots], hx(tones[1]), .6)
    if land == 'FOREST': img[(noise(.22, 3) > .84) & (d > 6)] = hx('D8B98A')  # a fawn's
    if land == 'SAVANNA': img[(d < 5) & (noise(.8, 7) > .85)] = hx('E8702A')  # still glowing
    stitched(img, d, m, thread, way)
    img[m & near(~m)] = ink
    base = np.dstack([img, np.where(m, np.where(d > 7, 255, 254), 0)])
    o = Over()
    tie(o, ink)
    totem(o, land, 13, 10, wood, second, ink)

    # the lair: a horned skull in a ring of red paint
    red, bone = hx('B8301C'), hx('F6EBCF')
    for j in range(-13, 14):
        for i in range(-14, 15):
            q = math.hypot(i, j) + (noise(.5, 6)[80 + j, 80 + i] - .5) * 1.2
            if 10 <= q <= 12.6: o.px(80 + i, 80 + j, red if q < 12 or (i + j) % 2 else mix(red, ink, .4))
            elif q < 10: o.px(80 + i, 80 + j, mix(paper, bone, .4))
    for j, row in enumerate(SKULL):
        for i, c in enumerate(row):
            if c != '.': o.px(74 + i, 73 + j, {'#': ink, 'k': mix(ink, red, .25), 'w': bone, 's': mix(bone, ink, .28)}[c])

    out = np.zeros((180, 384, 4))
    out[:S, :S], out[:S, S:2 * S] = base, o.a
    for n, (_, cols, rows) in enumerate(SIGNS):  # few paints: each drawing leans to the land's own
        a, b, c = (mix(mix(hx(k), first, .42), paper, .12) for k in cols.split())
        x, y = n % 27 * 14, 160 + n // 27 * 10
        out[y:y + 10, x:x + 14] = drawing(rows, {'#': ink, 'a': a, 'b': b, 'c': c, 't': mix(hx('6B4A2A'), ink, .4), 'w': mix(hx('FFFFFF'), paper, .25)})
    sea = [mix(mix(hx(t), paper, .16), ink, .06) for t in ('3F7F94', '5292A0', '6DA6AC')]
    for n, (g, cols) in enumerate(GROUND.items()):
        wet = g in ('WATER', 'REEF')
        for i, t in enumerate(cols):
            out[n, 320 + i] = (*(mix(sea[i], hx(t), .45) if g == 'REEF' else sea[i] if wet else mix(hx(t), first, .3)), 255 * (.85 if wet else strength))
        out[n, 323], out[n, 324] = (*ink, 255), (*mix(sea[2], hx('FFFFFF'), .45), 255)
    Image.fromarray(out.round().clip(0, 255).astype(np.uint8)).save(os.path.join(OUT, land.lower() + ".png"), optimize=True)


HIDE = ["..............o.", ".o............oo", ".oo.oooooooo.oao", "..oaaaaaaaaaaao.", "..oabbbbbbbbbbo.", "..oabbccccbbbo..", "..oabcrrrrcbbo..", "..oabrcwwcrbbo..",
        "...obrwwwwrbbo..", "...obrkwwkrbao..", "...obcrwwrcbbao.", "..oabbcrrcbbbao.", "..oaabbbbbbbaao.", ".oaoaaaaaaaaoao.", ".oo.oooooooo.oo.", ".o............o."]


def icon(land):
    """The same hide, small, for the inventory: its colours, its ties and the red ring"""
    tones, (thread, _), _, ink, _, second, _, _ = LANDS[land]
    pal = dict(o=hx(ink), a=hx(tones[1]), b=hx(tones[3]), c=hx(tones[2]), r=hx('B8301C'), w=hx('F6EBCF'), k=hx(ink))
    out = np.zeros((16, 16, 4))
    for y, row in enumerate(HIDE):
        for x, c in enumerate(row):
            if c != '.': out[y, x] = (*pal[c], 255)
    for x, y in ((14, 2), (2, 13), (13, 13)): out[y, x, :3] = hx(second)
    for x in (4, 7, 10): out[3, x, :3] = out[13, x + 1, :3] = hx(thread)
    Image.fromarray(out.round().astype(np.uint8)).save(os.path.join(ICONS, land.lower() + ".png"), optimize=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    os.makedirs(ICONS, exist_ok=True)
    for land in [a.upper() for a in sys.argv[1:]] or LANDS:
        make(land)
        icon(land)
