"""Each apex's own health bar (client/BossBars): a thin frame in its colours, two small end pieces, and a fill with the grain of its land.

Run from the repo root: python3 tools/art/make_boss_bars.py [sheet.png]
Two dots to a GUI pixel. textures/gui/boss/<apex body>.png is 392 x 30: the empty frame (392 x 24), then the full fill (392 x 6) under it.
BossBars draws the fill as far as the health goes, six rows with the uneven edge that EDGE there gives, so both know the numbers below.
"""
import sys
from pathlib import Path
from PIL import Image

OUT = Path("src/main/resources/assets/primordia/textures/gui/boss")
LONG, PAD, TOP, HIGH = 364, 14, 8, 24
DARK = (16, 13, 12, 235)
# Where its second and third phase begin (BossPhases.APEX_SECOND and APEX_THIRD).
MARKS = (0.33, 0.66)

# rim light, rim dark, fill light, fill, fill dark, empty, bright, grain, growth on the rim
KINDS = {
    "colossus": ("E8F4FF", "7D9CC4", "BFEBFF", "4FB4F2", "2A6CC0", "16243C", "FFFFFF", "panes", "ice"),
    "mantis": ("F0D48A", "9A6B35", "FFD27A", "F08A2C", "B4431C", "2E1B12", "FFF0C0", "stalks", "chaff"),
    "mire": ("8FA85C", "3E5630", "E2F07A", "8CC63A", "4A7F2A", "1A2415", "FFD830", "bubbles", "moss"),
    "ravager": ("D8B08A", "7A4632", "FF9A70", "C8402C", "7A2018", "2A1310", "FFF4C8", "strata", "chaff"),
    "rime": ("B9BFD6", "4C5070", "C9D0FF", "7A80DC", "43469C", "171830", "8CDCFF", "aurora", "ice"),
    "bellow": ("D9CFD2", "7C7086", "FFC2CE", "D87A92", "8A4664", "261A26", "FFE6EC", "rings", "none"),
    "wreck": ("E0D0A8", "5E7468", "A6D2F2", "3F82BC", "24507E", "101F2C", "E8FFFC", "waves", "moss"),
    "dune": ("EBC98A", "7A4A34", "A8FFE6", "2FCFAA", "1A7A6C", "2A1C14", "F0FFFA", "ripples", "chaff"),
    "hart": ("A88A70", "4A3A34", "FFB45C", "D85A20", "8A2E12", "22160F", "C6FF3A", "leaves", "moss"),
    "scree": ("9CA2B8", "4A4E60", "A6ACC2", "71778F", "474C60", "1A1C24", "FF9A22", "veins", "stone"),
    "warden": ("AEB1C2", "4A4C62", "9AEFFF", "3E9DB8", "234F6E", "12141F", "E6FCFF", "lamps", "stone"),
    "stalker": ("8CC04A", "2A5A3C", "8EE28C", "2FA35E", "196040", "10211A", "FF8A12", "stripes", "leaf"),
    "keeper": ("D8C8A0", "6A5A4C", "FFF0B0", "FFC24A", "C0741E", "241C1C", "FFFBE4", "bricks", "stone"),
    "highwing": ("C6CEE4", "4C5C8C", "FFB8D0", "F0588E", "A0336A", "1A2036", "FFF0F6", "barbs", "none"),
    "elder": ("E6D9A8", "8A7440", "A2F2E2", "36A6A6", "1D626E", "0F2226", "FFC860", "scales", "none"),
    "sun": ("F2D49A", "A8683A", "FFF8BC", "FFE24A", "DDA022", "30200F", "FFFFFF", "rays", "chaff"),
    "cinder": ("8E7468", "3A3336", "FFB450", "EA5414", "84200E", "1C1414", "FFE9A0", "cracks", "stone"),
    "undertow": ("C4D2DE", "34508C", "9CFFE0", "2FB494", "1B5C76", "0D1830", "F0FFFA", "deep", "none"),
    "ribwalker": ("E4DABF", "73695A", "BCFBFF", "4FD0DC", "1E7888", "171A1C", "F4F0DC", "ribs", "chaff"),
    "gloam": ("D6CCA4", "5C6440", "E8FFB4", "B4F04A", "66942A", "1C2014", "FFFFE0", "gills", "caps"),
}

# The left end of each, 20 x 14; the right one is its mirror. The bar begins at the 13th column and its frame is rows 4 to 13.
# l light rim, d dark rim, h bright, m fill, k black
ENDS = {
    "colossus": [  # a fan of ice shards
        "....l...............", "....ll....l.........", ".....ld...ll........", "l....lld..lld.......", ".ll...lld.lld..l....", "..lld..lldlld.ll....",
        "...llld.ldlld.lld...", "....lllddlldd.lld...", "......lldlldd.ldd...", "lllll..dddlddlddd...", "..lllllddddddddd....", "....dddddddddd......",
        "......dddddd........", ".......ddd.........."],
    "mantis": [  # a scythe swept back
        "......lllllll.......", "...lllllllllllll....", "..llll....dllllll...", ".lll.........dllld..", "ll.............lldd.", "l..............hhdd.",
        "...............hhdd.", "..............ddddd.", ".............dddd...", "..........dddddd....", "..........llddd.....", "...........ldd......",
        "....................", "...................."],
    "mire": [  # a lidded eye and curling barbels
        "....................", ".........dllld......", ".......ddlllllddd...", "..dd..ddlddddddlld..", ".d..d.dlhhhhhhhdld..", ".d....ddhhkkhhhdld..",
        ".d....ddhhkkhhhdld..", "..d...ddhhkkhhddld..", "..dd..dldhhhhddlld..", "...ddddlldddddlld...", ".....ddddlllldddd...", "...dd...dddddddd....",
        "..d.....d..d........", "..dd...d....dd......"],
    "ravager": [  # a heavy horn, hooked forward
        "..hh................", ".hhl................", ".hll................", ".hlld...............", ".lllld....dddd......", "..lllldddlllldd.....",
        "..dlllllllllldd.....", "...dlllllllldddd....", "....ddllllldddd.....", "......ddddddddd.....", ".........dddddd.....", "..........dddd......",
        "....................", "...................."],
    "rime": [  # a tusk that curls all the way round
        "...llll.............", "..ll..ll............", ".ll....l............", ".l..........ddd.....", ".l.........dllld....", ".ll.......dlhhld....",
        ".lll....ddllhhld....", "..llllllllllllld....", "...lllllllllldd.....", ".....ddddddddd......", "..........ddddd.....", "...........ddd......",
        "....................", "...................."],
    "bellow": [  # a great ear, listening
        ".ll.................", ".lmll...............", ".lmmmll.............", "..lmmmmll...........", "..lmmmmmmlldd.......", "...lmmmmmmmlldd.....",
        "...dlmmmmmmmlld.....", "....dllmmmmllld.....", ".....ddllllllddd....", ".......ddddddddd....", "..........ddddd.....", "............dd......",
        "....................", "...................."],
    "wreck": [  # a pincer, open
        "...llllll...........", ".llllllllld.........", ".lll....llld........", "ll.......lldd.......", "l.........lldddd....", "..........lllldd....",
        ".ll......dlllldd....", ".lll....dlllllddd...", "..lllllllllllddd....", "...dllllllldddd.....", ".....dddddddddd.....", "..........dddd......",
        "....................", "...................."],
    "dune": [  # a tail curled over, with its sting
        ".....lllll..........", "...lldddlll.........", "..lld....dll........", "..lld.....dll.......", "..hhd......dlld.....", ".hhh.......dllld....",
        ".hh.......dlldld....", ".h........dllldd....", ".........dlldldd....", ".........dlllddd....", "..........dddddd....", "...........dddd.....",
        "....................", "...................."],
    "hart": [  # an antler with a lit tip
        "h...h....h..........", "l...l....l..........", "ll..ll...ll.........", ".ll..ll...ll..h.....", "..ll..ll..ll..l.....", "...lllllllllllld....",
        ".....dllllllllld....", "h......ddddlllldd...", "lll......dlllldd....", "..lllllllllllddd....", "....ddddddddddd.....", "..........ddddd.....",
        "...........dd.......", "...................."],
    "scree": [  # a slab with a claw of stone
        "....................", "......llllll........", "....llllllllddd.....", "...lllddllllldd.....", "..lllldhdlllllddd...", ".llllldhhdlldllddd..",
        ".lllldd.hhddhdlldd..", ".lldd....hhhddlldd..", ".ldd....ddhhlllddd..", "......dddddlllddd...", ".....ddddddddddd....", "......dddddddd......",
        "....................", "...................."],
    "warden": [  # a lantern on its hook
        "...dddddddddd.......", "..dl........ld......", "..d.........dld.....", "..d..........dld....", ".ddd..........dld...", "dlllld........lld...",
        "dhhhhd.......llldd..", "dhhmhd......dlllld..", "dhmmhd......dlllld..", "dhhhhd......ddlldd..", "dlllld.......dddd...", ".dddd........ddd....",
        "..dd................", "...................."],
    "stalker": [  # two fangs out of a leafy frill
        "........ll..........", "....ll..lll.l.......", ".....lll.llllld.....", "..ll..llldllldd.....", "...llllllddlldd.....", "....dllllldhhldd....",
        "..hhhdddllldhldd....", ".hhhhhhddllllddd....", "hh..hhhhhddllddd....", "....hhhhdlllldd.....", "..hhhh..ddllddd.....", ".hh.......dddd......",
        "....................", "...................."],
    "keeper": [  # a kiln's mouth
        "......dllld.........", ".....dlllllddd......", "....dlldddllldd.....", "...dlldhhhdllldd....", "...dldhhhhhdlldd....", "...dldhmhmhdlldd....",
        "...dldhmmmhdlldd....", "...dldmmhmmdlldd....", "...dldmmhmmdlldd....", "...dldddddddlldd....", "..dlllllllllllddd...", "..ddddddddddddddd...",
        "....................", "...................."],
    "highwing": [  # a raised wing
        "ll..................", ".llll...............", "..lllll.............", "l..lllllll..........", "lll.dllllllldd......", ".llllddlllllllld....",
        "..lllllddllllmmd....", "l...llllldddmmdd....", ".lll..lllllldddd....", "..lllll.dllllddd....", "....lllllldddd......", ".......ddddd........",
        "....................", "...................."],
    "elder": [  # a crowned tail fin
        ".l..................", ".ll...h....h........", "..lll.l.h..l........", "..mmll.llllll.......", "...mmmlldddllld.....", "...lmmmmldhhdlld....",
        "....lmmmldhhdlld....", "...lmmmmldhhdlld....", "...mmmlldddllld.....", "..mmll.llllldd......", "..lll...dddd........", ".ll.................",
        ".l..................", "...................."],
    "sun": [  # half a sun with its rays
        ".......h............", "..h....hh...........", "...hh..hh..dd.......", "....hh..dlllldd.....", "......dllhhhlldd....", "hhh..dllhhhhhlldd...",
        "..hh.dlhhhhhhhldd...", "..hh.dlhhhhhhhldd...", "hhh..dllhhhhhlldd...", "......dllhhhlldd....", "....hh..dlllldd.....", "...hh..hh..dd.......",
        "..h....hh...........", ".......h............"],
    "cinder": [  # a vent that smokes and spits
        "...h................", "......h..h..........", ".h...hh.............", "....hmmh..h.........", "...dhmmmhdd.........", "..dlmmhmmlldd.......",
        "..dllmmmllllld......", ".dlllmhmlldllldd....", ".dldllmlllllldddd...", "dlllldmdlldlllddd...", "dddddddddddddddd....", "....ddddddddddd.....",
        "....................", "...................."],
    "undertow": [  # long jaws, and a light before them
        ".hh.................", "hhhh.ddddddd........", "hhhhd......dlld.....", ".hh....lllllllldd...", "....llllllllkhlldd..", "...lllddddllkklldd..",
        "...lh.h.h.hddllldd..", "...........dmdlldd..", "...h.h.h.h.ddllldd..", "...lldllldlllllddd..", "....lllllllllllddd..", "......dddddddddd....",
        "....................", "...................."],
    "ribwalker": [  # three ribs off a spine
        "...lll....l.........", ".lll....lll...l.....", "lll...lll...lll.....", "ll...lll...lll......", "l....ll...lll.......", ".....lldddlllllldd..",
        ".....lllllllhhlldd..", ".....llllllhhlllld..", ".....lldddllllldd...", "l....ll...lll.......", "ll...lll...lll......", "lll...lll...lll.....",
        ".lll....lll...l.....", "...lll....l........."],
    "gloam": [  # a snare with teeth, and a lure
        "..hh................", ".hhhh..llllll.......", "..hh.lldddddlld.....", "...d.ld.l.l.dlldd...", "...dll.l.l.l.dlldd..", "....dl.......dlldd..",
        ".....l.mmmmm.dlldd..", "....dl.......dlldd..", "....ll.l.l.l.dlldd..", ".....ld.l.l.dlldd...", ".....lldddddlldd....", ".......llllldd......",
        "....................", "...................."],
}


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def grain(kind, x, r):
    """What stands out of the fill at a dot, or None: h bright, l light, k dark. x runs along the bar, r is 0 to 5 down it."""
    if kind == "panes":  # leaning panes of ice
        t = (x + r + 14) % 46
        return "h" if t < 2 else "l" if t < 9 and r < 5 else "k" if t == 24 else None
    if kind == "stalks":
        t = (x - r * 2) % 26
        return "k" if t == 0 and r else "l" if 9 <= t <= 12 and r == 2 or t in (10, 11) and r == 1 else None
    if kind == "bubbles":
        for bx, br in ((23, 3), (57, 2), (98, 4), (131, 2), (171, 3), (214, 4), (262, 2), (301, 3), (338, 2)):
            if abs(x - bx) + abs(r - br) == 1 or x == bx + 6 and r == 5 - br // 2:
                return "l"
    if kind == "strata":  # bands of badlands rock, broken here and there
        return "l" if r == 2 and x % 34 < 21 else "k" if r == 3 and (x + 12) % 34 < 24 else None
    if kind == "aurora":  # curtains of light
        t = x % 38
        return "h" if t in (5, 12) and r < 3 else "l" if 5 <= t <= 12 and r < 4 - (t % 3) else "k" if t == 25 and r > 1 else None
    if kind == "rings":  # a call, going out in rings
        t = x % 44
        d = abs(r - 2.5)
        return "l" if t in (8 - (d > 1), 14 - (d > 1) - (d > 2), 20 - 2 * (d > 1) - (d > 2)) else None
    if kind == "waves":
        t = x % 24
        at = 3 - (t in range(6, 16)) - (t in range(9, 13))
        return "h" if r == at and 6 <= t < 14 else "l" if r == at else None
    if kind == "ripples":
        t = (x + (r > 2) * 15) % 30
        return "l" if r in (1, 4) and t < 9 or r in (2, 5) and 9 <= t < 17 else None
    if kind == "leaves":  # some rust, one in four still lit
        t, n = x % 28, x // 28
        r2 = r - n % 2
        leaf = (t, r2) in ((10, 1), (9, 2), (10, 2), (11, 2), (12, 2), (10, 3), (11, 3), (13, 1))
        return ("h" if n % 4 == 1 else "l") if leaf else "k" if (t, r2) == (8, 3) else None
    if kind == "veins":  # amber in slate
        t = x % 52
        at = 1 + (t > 6) + (t > 13) + (t > 16) - (t > 22)
        return "h" if r == at and t < 28 else "k" if t in (36, 37 + (r > 2)) and r else None
    if kind == "lamps":
        t, n = x % 40, x // 40
        d = abs(t - 20) + abs(r - 2 - n % 2)
        return "h" if d == 0 else "l" if d == 1 else "k" if t == 0 and r else None
    if kind == "stripes":  # a stalker's flank
        t = (x + r) % 30
        return "h" if t < 3 - (r in (0, 5)) and r < 5 else "k" if t in (3, 15, 16) and r else None
    if kind == "bricks":
        return "k" if r == 3 or (x + (r > 3) * 11) % 22 == 0 and r else None
    if kind == "barbs":  # feathers laid over each other
        t = (x + abs(r - 2)) % 20
        return "h" if t == 0 else "l" if r == 2 and t < 12 else "k" if t == 19 and r else None
    if kind == "scales":
        t = (x + (r > 2) * 6) % 12
        return "h" if x % 60 == 30 and r in (1, 2) else "l" if r % 3 == 2 and 3 <= t <= 8 else "l" if r % 3 == 1 and t in (2, 9) else None
    if kind == "rays":
        return "h" if (x - r * 3) % 42 < 5 else "k" if (x + r * 3) % 42 == 30 and r else None
    if kind == "cracks":  # a crust with fire under it
        t = x % 36
        plate = 5 + (r % 3) <= t < 25 - (r * 2) % 5
        return "k" if plate and 0 < r < 5 else "h" if t == 31 and r in (2, 3) else "l" if t in (30, 32) and r in (2, 3) else None
    if kind == "deep":  # lights a long way down
        n = x // 26
        t = x % 26
        return "l" if t in (12, 13) and r == 1 + n * 2 % 4 else "k" if (x + r * 4) % 52 < 9 and r > 1 else None
    if kind == "ribs":
        t = x % 26
        return "h" if t == 10 + (r in (0, 5)) else "k" if t == 11 + (r in (0, 5)) else None
    if kind == "gills":
        t = x % 48
        return "k" if t < 22 and t % 4 == 0 and r > 1 else "h" if (t, r) in ((32, 2), (38, 4), (43, 1)) else None
    return None


def growth(kind, i, put):
    """What sits on the rim at the i-th place: dots at (across, down) from it, -1 being one dot over the frame."""
    n = (i * 7 + 3) % 5
    if kind == "ice" and n < 3:
        for k in range(3 - n):
            put(k, 0, "l")
        put(1, 9, "d")
    if kind == "chaff" and n in (0, 2):
        for k in range(3):
            put(k, 1, "d")
    if kind == "moss":
        for k in range(2 + n):
            put(k, 0 if n > 2 else 1, "l" if n % 2 else "d")
        if n in (1, 4):
            put(1, 9, "d")
            put(2, 9, "d")
    if kind == "stone" and n in (1, 3):
        for k in range(4):
            put(k, 1, "d")
        put(4, 8, "l")
    if kind == "leaf" and n in (0, 3):
        for k in range(3):
            put(k, 0, "l")
        put(3, 1, "d")
        put(0, 9, "d")
    if kind == "caps" and n in (0, 3):  # small mushrooms
        for k in range(3):
            put(k, 0, "l")
        put(1, 1, "d")


def make(name):
    light, dark, hi, mid, low, empty, bright, pattern, grows = KINDS[name]
    col = {"l": rgb(light), "d": rgb(dark), "h": rgb(bright), "m": rgb(mid), "k": (20, 16, 14, 255)}
    back = Image.new("RGBA", (LONG + 2 * PAD, HIGH), (0, 0, 0, 0))
    p = back.load()
    for x in range(PAD, PAD + LONG):
        p[x, TOP + 1] = col["l"]
        p[x, TOP + 8] = col["d"]
        for r in range(6):
            p[x, TOP + 2 + r] = rgb(empty) if r else tuple(int(v * .6) for v in rgb(empty)[:3]) + (255,)
    for i, x in enumerate(range(PAD + 34, PAD + LONG - 30, 11)):
        def put(dx, dy, c, x=x):
            p[x + dx, TOP + dy] = col[c]
        growth(grows, i, put)
    marks = [PAD + 4 + int((LONG - 8) * m) for m in MARKS]
    for x in marks:
        for y in range(TOP + 1, TOP + 9):
            p[x - 1, y] = p[x + 1, y] = col["d"]
            p[x, y] = col["l"]
        for k in (-2, 2):
            p[x + k, TOP + 1] = col["l"]
            p[x + k, TOP + 8] = col["d"]
        p[x, TOP] = col["l"]
        p[x, TOP + 9] = col["d"]
    ends = set()
    assert len(ENDS[name]) == 14, name
    for y, row in enumerate(ENDS[name]):
        assert len(row) == 20, (name, y, len(row))
        for i, k in enumerate(row):
            if k != ".":
                for x in (PAD - 12 + i, PAD + LONG + 11 - i):
                    p[x, TOP - 3 + y] = col[k]
                    ends.add((x, TOP - 3 + y))
    out = back.copy()
    q = out.load()
    for y in range(HIGH):
        for x in range(back.width):
            if not p[x, y][3] and any(0 <= x + i < back.width and 0 <= y + j < HIGH and p[x + i, y + j][3] for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                q[x, y] = DARK
    sheet = Image.new("RGBA", (back.width, HIGH + 6), (0, 0, 0, 0))
    sheet.paste(out, (0, 0))
    s = sheet.load()
    shade = {"h": rgb(bright), "l": rgb(hi), "k": rgb(low)}
    for x in range(PAD + 1, PAD + LONG - 1):
        for r in range(6):  # nothing of it where an end or a mark stands, so that it can be drawn over the frame
            if (x, TOP + 2 + r) in ends or any(abs(x - m) <= 1 for m in marks):
                continue
            g = grain(pattern, x - PAD, r)
            s[x, HIGH + r] = shade[g] if g else rgb(hi) if r == 0 else rgb(mid) if r < 4 else rgb(low)
    return sheet


def full(sheet, share, bright):
    """The bar as the game draws it at a share of health: for looking at."""
    im = sheet.crop((0, 0, sheet.width, HIGH))
    edge = PAD + 4 + round((LONG - 8) * share)
    fill = sheet.crop((0, HIGH, edge, HIGH + 6))
    im.alpha_composite(fill, (0, TOP + 2))
    return im


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name in KINDS:
        make(name).save(OUT / f"{name}.png")
    if len(sys.argv) > 1:
        look = Image.new("RGBA", (2 * 400, 10 * 26 + 4), (58, 68, 78, 255))
        for i, name in enumerate(KINDS):
            look.alpha_composite(full(make(name), .8, None), (4 + i % 2 * 400, i // 2 * 26 + 2))
        look.resize((look.width * 2, look.height * 2), 0).save(sys.argv[1])
