"""What dresses a ship's rooms by what each is for (Zone.java, RoomTrim.java): the panels of plain walls, the trough of pipes and
the thin light along their tops, posts, beams over windows and doorways with their words, and the lamps of plain ships.
make_ship_rooms.py runs this.

A part looks north: its room is to the north of it, and it stands out from the wall by a few pixels at most, high up and low
down only, so that what players hang on a wall at eye height is still seen. As one looks at it, left is high x. What shines has
tint 1: the game colours it as the room's own light (RoomDress.java).
"""
import random

import make_ship_centres
from make_ship_insides import box as _box

CHAR, CREAM = 0x343944, 0xD6CEBE
KIT = dict(CHAR=CHAR, CHAR_LIGHT=0x3E4350, INK=0x1A1C22, METAL=0x787E88, RUST=0xA84A2E, BRASS=0xC48C3E, TEAL=0x2E686C, LAMP=0xFFFFFF,
           KEY=0x5A5E68, AMBER=0xFAA847, SEA=0x73DBD6, PALE=0xEBE6D1, SIGN=0xDCC89C, CREAM=CREAM, RED=0x96302A, WOOD=0x7A5232)
NAMES = tuple(KIT)
# What each look (Zone.Look) has: the panel at eye height, what is below it, and the three pipes along the top.
LOOKS = dict(hall=("cream", "char", ("METAL", "TEAL", "METAL")), quarters=("tan", "wood", ("METAL", "RUST", "METAL")), bunks=("teal", "wood", ("METAL", "METAL", "TEAL")),
             galley=("cream", "doors", ("BRASS", "METAL", "BRASS")), engine=("char", "hazard", ("RUST", "BRASS", "RUST")), stores=("blue", "blue", ("METAL", "METAL", "TEAL")),
             bridge=("dark", "char", ("METAL", "TEAL", "METAL")), clean=("white", "sea", ("PALE", "TEAL", "PALE")), leaf=("white", "sea", ("PALE", "TEAL", "PALE")))
PADS = dict(cream=0xD6CEBE, tan=0xB0845C, teal=0x2E686C, char=0x434957, blue=0x5A6779, dark=0x495467, white=0xE4E8E4)
SIGNS = dict(dock="DOCK", bay="BAY", stores="STORES", pens="PENS", bridge="BRIDGE", charts="CHARTS", guns="GUNS", engine="ENGINE", workshop="WORKSHOP",
             quarters="QUARTERS", bunks="BUNKS", galley="GALLEY", sick_bay="SICK BAY", lab="LAB", greenhouse="GREENHOUSE")
LETTERS = {  # five high, a stencil's
    "A": "010 101 111 101 101", "B": "110 101 110 101 110", "C": "011 100 100 100 011", "D": "110 101 101 101 110", "E": "111 100 110 100 111", "G": "011 100 101 101 011",
    "H": "101 101 111 101 101", "I": "1 1 1 1 1", "K": "101 101 110 101 101", "L": "100 100 100 100 111", "N": "1001 1101 1011 1001 1001", "O": "111 101 101 101 111",
    "P": "111 101 111 100 100", "Q": "111 101 101 111 001", "R": "110 101 110 101 101", "S": "111 100 111 001 111", "T": "111 010 010 010 010", "U": "101 101 101 101 111",
    "W": "101 101 101 111 101", "Y": "101 101 010 010 010", " ": "0 0 0 0 0"}


def shade(c, k):
    return sum(max(0, min(255, int((c >> s & 255) * k))) << s for s in (16, 8, 0))


def box(x0, y0, z0, x1, y1, z1, colour, hung=False):
    """
    A box in one of the trim's own colours. Those of lamps and lit switches shine; a lamp takes the room's colour. A face has the
    light of the block it looks to, which for all but the front is more wall, and black: so those have a little of their own, and
    with hung, for what hangs from a ceiling, the front too.
    """
    blink = colour[-2:] in ("_a", "_b", "_c")
    lit = blink or colour in ("LAMP", "AMBER", "SEA")
    e = _box(x0, y0, z0, x1, y1, z1, "LAMP" if lit else "CHAR")
    i = 0 if blink else NAMES.index(colour)
    for side, f in e["faces"].items():
        if not lit and (hung or side != "north"): f["neoforge_data"] = {"block_light": 11 if side == "north" else 9}
        f["uv"] = [i % 4 * 4 + 0.2, i // 4 * 4 + 0.2, i % 4 * 4 + 3.8, i // 4 * 4 + 3.8]
        if colour == "LAMP": f["tintindex"] = 1
        if blink: f.update(texture="#blink" + colour[-2:], uv=[0, 0, 7, 16] if colour.startswith("AMBER") else [9, 0, 16, 16])
    return e


def panels(r):
    """Three blocks of wall for each look. What is painted on them is flat: only the foot and the top stand out."""
    T = r.Tile
    for n, (mid, low, _) in LOOKS.items():
        c, gap = PADS[mid], CREAM if n not in ("engine", "stores", "bridge") else 0x8E9092
        t = T(c, 4, 61)  # the upper part of a pad runs on into the block above
        t.box(0, 0, 0, 13, shade(c, 1.1)).box(15, 0, 15, 13, shade(c, 0.66)).box(0, 13, 15, 13, shade(c, 0.6)).box(0, 14, 15, 15, gap).box(0, 14, 15, 14, shade(gap, 0.8))
        if n in ("stores",):
            for y in (3, 5, 7): t.box(4, y, 11, y, shade(c, 0.62))
        elif n not in ("clean", "leaf"):
            for x in (4, 11):
                for y in (2, 10): t.box(x, y, x, y, shade(c, 0.6))
        t.save(f"ship_trim_mid_{n}")
        if n == "bridge":
            t.box(2, 3, 13, 11, KIT["INK"]).box(2, 11, 13, 11, KIT["CHAR_LIGHT"])
            for y in (4, 6, 8):
                for x in range(3, 13, 2): t.box(x, y, x, y, KIT["KEY"])
            t.save("ship_trim_mid_bridge_switches")
        t = T(CHAR, 3, 62).box(0, 0, 15, 0, KIT["INK"])
        for y in range(12, 16):
            for x in range(16): t.box(x, y, x, y, shade(c, 1.12 if y == 12 or x == 0 else 0.68 if x == 15 else 1 + random.Random(x // 2 + y // 2 * 9).uniform(-0.03, 0.03)))
        t.box(0, 11, 15, 11, KIT["INK"]).save(f"ship_trim_high_{n}")
        t = T(gap, 4, 63).box(0, 0, 15, 0, gap)
        if low == "wood":
            for x in range(16): t.box(x, 2, x, 15, shade(KIT["WOOD"], 0.55 if x % 4 == 3 else 1.12 if x % 4 == 0 else (0.95, 1.03)[x // 4 % 2]))
        elif low == "hazard":
            t.box(0, 2, 15, 15, PADS["char"]).box(0, 2, 15, 2, KIT["INK"])
            for y in range(3, 7):
                for x in range(16): t.box(x, y, x, y, 0xCEA02C if (x + y) % 8 < 4 else 0x26262A)
            t.box(0, 7, 15, 7, KIT["INK"])
        else:
            k = dict(char=PADS["char"], doors=0x96603E, blue=PADS["blue"], sea=0x5E8C8A)[low]
            t.box(0, 2, 15, 15, k).box(0, 2, 15, 2, shade(k, 1.2)).box(0, 3, 0, 15, shade(k, 1.1)).box(15, 2, 15, 15, shade(k, 0.6))
            if low in ("doors", "blue"): t.box(3, 6, 12, 6, shade(k, 0.66)).box(3, 8, 12, 8, shade(k, 0.66)).box(3, 10, 12, 10, shade(k, 0.66))
        t.box(0, 1, 15, 1, shade(gap, 0.75)).save(f"ship_trim_low_{n}")


def signs(r):
    """The words over the doorways, four pixels to each of a block's, half to each of the two blocks a doorway is wide."""
    from PIL import Image
    for n, word in SIGNS.items():
        rows = [LETTERS[c].split() for c in word]
        wide = sum(len(g[0]) + 1 for g in rows) - 1
        pic, x = Image.new("RGBA", (128, 32), (0, 0, 0, 0)), 64 - wide * 3 // 2
        for g in rows:
            for y, row in enumerate(g):
                for i, on in enumerate(row):
                    if on == "1": pic.paste(r.rgba(shade(KIT["SIGN"], 0.92 if (i + y) % 3 else 1)), (x + i * 3, 8 + y * 3, x + i * 3 + 3, 11 + y * 3))
            x += (len(g[0]) + 1) * 3
        for i, side in enumerate(("left", "right")): pic.crop((i * 64, 0, i * 64 + 64, 32)).save(r.os.path.join(r.ASSETS, "textures", "block", f"ship_trim_sign_{n}_{side}.png"))


def make(r):
    kit = r.Tile(0, 0, 1)
    for i, (k, v) in enumerate(KIT.items()):
        q = random.Random(i)
        for y in range(4):
            for x in range(4): kit.box(i % 4 * 4 + x, i // 4 * 4 + y, i % 4 * 4 + x, i // 4 * 4 + y, v if k in ("LAMP", "AMBER", "SEA") else shade(v, 1 + q.uniform(-0.05, 0.05)))
    kit.save("ship_trim_kit")
    panels(r); signs(r)

    def part(name, elements, **textures):
        r.write("models/block", "ship_trim_" + name, {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"kit": r.tex("ship_trim_kit"), **{k: r.tex(v) for k, v in textures.items()}, "particle": r.tex("ship_trim_kit")}, "elements": elements})

    # Switches that go on and off, each kind in its own time: amber on the left of the picture, sea green on the right.
    blinks = {"blink_" + k: "ship_trim_blink_" + k for k in "abc"}
    from PIL import Image
    for k, times in (("a", (37, 9, 11, 9)), ("b", (70, 22)), ("c", (15, 45, 15, 90))):
        pic = Image.new("RGBA", (16, 32))
        for y, how in ((0, 1), (16, 0.38)):
            for x, c in ((0, KIT["AMBER"]), (8, KIT["SEA"])): pic.paste(r.rgba(shade(c, how)), (x, y, x + 8, y + 16))
        at = r.os.path.join(r.ASSETS, "textures", "block", f"ship_trim_blink_{k}.png")
        pic.save(at)
        with open(at + ".mcmeta", "w") as f:
            r.json.dump({"animation": {"frames": [{"index": i % 2, "time": t} for i, t in enumerate(times)]}}, f, indent=2); f.write("\n")

    face = lambda: [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#face", "cullface": "north"}}}]
    for n, (_, _, run) in LOOKS.items():
        for h in ("low", "mid", "high"): part(f"panel_{h}_{n}", face(), face=f"ship_trim_{h}_{n}")
        # Above eye height: a ledge, and on it three pipes held by brackets.
        part("tray_" + n, [box(0, 6, -3, 16, 8, 0, "CHAR")] + [box(0, 9 + i * 2, -1.9, 16, 10.4 + i * 2, -0.4, k) for i, k in enumerate(run)] + [box(9, 8, -2.4, 11, 15, 0, "CHAR")])
    lit = {(3, 4): "AMBER", (7, 4): "SEA_a", (11, 6): "AMBER_b", (5, 8): "SEA", (9, 8): "AMBER_c"}  # which of the switches are on, as they are painted
    part("panel_mid_bridge_switches", face() + [box(15 - x, 15 - y, -0.1, 16 - x, 16 - y, 0, k) for (x, y), k in lit.items()], face="ship_trim_mid_bridge_switches", **blinks)
    part("strip", [box(0, 5.2, -1.6, 16, 6, -0.4, "LAMP")])
    part("foot", [box(0, 0, -1.6, 16, 1.2, 0, "CHAR")])
    part("kerb", [box(0, 0, -2.2, 16, 3, 0, "CHAR"), box(6, 1.1, -2.5, 10, 2.1, -2.2, "AMBER")])
    part("post_left", [box(14.5, 0, -3, 19, 16, 0, "CHAR")])
    part("post_right", [box(0, 0, -3, 1.5, 16, 0, "CHAR")])
    part("beam", [box(0, 12, -3, 16, 16, 0, "CHAR"), box(0, 11.4, -2, 16, 12, -1, "LAMP")])
    q, keys = random.Random(3), []
    for i in range(6):
        for y in (11.4, 13.6):
            p = q.random()
            keys.append(box(1 + i * 2.6, y, -6.5, 2.2 + i * 2.6, y + 1.2, -6, ("AMBER", "AMBER_a", "AMBER_b")[i % 3] if p < 0.14 else ("SEA", "SEA_c", "SEA")[i % 3] if p < 0.26 else "KEY"))
    part("beam_switches", [box(0, 10, -6, 16, 16, 0, "CHAR"), box(0, 9.4, -4, 16, 10, -3, "LAMP")] + keys, **blinks)
    part("rail", [box(0, 1, -2.4, 16, 2.2, -1.2, "METAL"), box(1, 0.6, -2.8, 3, 2.6, 0, "BRASS"), box(13, 0.6, -2.8, 15, 2.6, 0, "BRASS")])
    # What somebody put up, none of it a pixel deep: a picture of the crew (ship_trim_photo.png, from their own bodies), notes, a jacket on its hook.
    part("photo", [box(1.5, 3.2, -0.5, 14.5, 12.8, 0, "BRASS"), {"from": [2, 0.7, -0.6], "to": [14, 15.3, -0.6], "faces": {"north": {"texture": "#face", "uv": [0, 0, 16, 16]}}}], face="ship_trim_photo")
    part("notes", [box(8, 5, -0.4, 13, 11.5, 0, "PALE"), box(3, 7.5, -0.5, 7, 12.5, 0, "SIGN"), box(3.5, 3, -0.6, 6.5, 6.6, 0, "WOOD"), box(10, 10.6, -0.7, 11, 11.4, -0.4, "RED"), box(4.6, 11.6, -0.7, 5.4, 12.2, -0.5, "TEAL"),
                   box(9, 8.4, -0.45, 12, 8.8, -0.4, "KEY"), box(9, 7, -0.45, 11.4, 7.4, -0.4, "KEY")])
    part("jacket", [box(3.5, 13, -0.9, 12.5, 14, 0, "BRASS"), box(4.6, 2.5, -0.8, 11.4, 13, 0, "RUST"), box(3.2, 4, -0.7, 4.6, 12.4, 0, "RED"), box(11.4, 4, -0.7, 12.8, 12.4, 0, "RED"), box(7.7, 2.5, -0.9, 8.3, 12, -0.8, "SIGN")])
    t = r.Tile(0, 0, 1)
    for y in range(16):
        for x in range(16): t.box(x, y, x, y, (0x96342C, 0xC45438, 0xE2B068)[(x % 8 < 2) + (y % 8 < 2)])
    t.save("ship_trim_plaid")
    # The shelf of finds (FindShelf.java): a wall cut open, with two boards and a light over each. The globes on them are drawn by the game.
    BACK = 7.5
    part("niche", [box(0, 0, 0, 1, 16, BACK, "CHAR"), box(15, 0, 0, 16, 16, BACK, "CHAR"), box(1, 0, 0, 15, 1, BACK, "CHAR"), box(1, 15.5, 0, 15, 16, BACK, "CHAR"), box(1, 7.6, 0.4, 15, 8.2, BACK, "BRASS"),
                   box(0, 0, BACK, 16, 16, 8, "WOOD", True), box(1, 15, 1, 15, 15.5, 1.8, "LAMP"), box(1, 7.1, 1, 15, 7.6, 1.8, "LAMP")])
    for i, (x, y) in enumerate(((11.4, 8.2), (4.6, 8.2), (11.4, 1), (4.6, 1))): part(f"niche_stand_{i}", [box(x - 1.2, y, 2.8, x + 1.2, y + 0.9, 5.2, "BRASS")])
    # Trophies (Trophies.java): a pennant, whose cloth the game dyes, and a board with brass plates, each with a stud in its ship's colour.
    def dyed(*a):
        e = box(*a, "CREAM")
        for f in e["faces"].values(): f["tintindex"] = 2
        return e
    part("pennant", [box(2, 14, -1.8, 14, 15, -0.8, "BRASS"), box(1.4, 13.8, -2, 2.2, 15.2, -0.6, "BRASS"), box(13.8, 13.8, -2, 14.6, 15.2, -0.6, "BRASS"),
                     dyed(3, 6, -1.5, 13, 14.2, -0.9), dyed(4, 4.4, -1.4, 12, 6, -0.9), dyed(5.4, 2.8, -1.3, 10.6, 4.4, -0.8), dyed(7, 1.2, -1.2, 9, 2.8, -0.7),
                     box(3, 12.2, -1.6, 13, 13, -0.9, "PALE"), box(7.3, 6.4, -1.7, 8.7, 11.6, -0.9, "PALE"), box(6.4, 7.3, -1.7, 9.6, 10.7, -0.9, "PALE"), box(5.4, 8.3, -1.7, 10.6, 9.7, -0.9, "PALE")])
    part("plates", [box(2, 1.4, -0.6, 14, 14.6, 0, "WOOD")])
    for i in range(4):
        y = 11.7 - i * 3.2
        part(f"plate_{i}", [box(3, y, -1.1, 13, y + 2.2, -0.5, "BRASS"), dyed(11.2, y + 0.6, -1.5, 12.2, y + 1.6, -1), box(4, y + 1.2, -1.15, 10, y + 1.6, -1.05, "INK"), box(5.6, y + 0.5, -1.15, 10, y + 0.8, -1.05, "INK")])
    # A locker two blocks high, a frame and a door with slits, a latch and a name plate. It opens the ship's hold (Interiors.WallBlock).
    for kind, door, edge in (("wood", "WOOD", "BRASS"), ("steel", "METAL", "KEY"), ("pale", "CREAM", "METAL")):
        part(f"locker_low_{kind}", [box(1, 0, -0.6, 15, 16, 0, "INK"), box(1, 0, -1.6, 15, 1.4, 0, "CHAR"), box(1.8, 2, -1.2, 14.2, 16, -0.5, door), box(12.6, 3.6, -1.5, 14.6, 5.4, -0.9, edge)]
             + [box(5, y, -1.25, 11, y + 0.7, -1.1, "INK") for y in (4, 5.8, 7.6)])
        part(f"locker_mid_{kind}", [box(1, 0, -0.6, 15, 13.6, 0, "INK"), box(1, 13, -1.6, 15, 14.2, 0, "CHAR"), box(1.8, 0, -1.2, 14.2, 12.4, -0.5, door), box(12.6, 9, -1.5, 14.6, 10.8, -0.9, edge),
                                    box(2.8, 0.4, -1.9, 3.8, 3.4, -1.1, edge), box(6, 9.4, -1.3, 10, 11, -1.1, "PALE")] + [box(5, y, -1.25, 11, y + 0.7, -1.1, "INK") for y in (4, 5.8)])
    # On a deck: a rug thinner than a carpet, and a plant in a pot.
    part("rug", [{"from": [0, 16, 0], "to": [16, 16.6, 16], "faces": {k: {"texture": "#face", "uv": [0, 0, 16, 16] if k == "up" else [0, 0, 16, 1]} for k in ("up", "north", "south", "east", "west")}}], face="ship_trim_plaid")
    r.Tile(0x4C7A32, 14, 71).save("ship_trim_leaf")
    leaf = lambda *a: {"from": list(a[:3]), "to": list(a[3:]), "faces": {k: {"texture": "#face", "uv": [0, 0, 8, 8]} for k in ("up", "down", "north", "south", "east", "west")}}
    part("plant", [box(4.5, 16, 4.5, 11.5, 21, 11.5, "RUST"), box(4, 20, 4, 12, 22, 12, "RUST"), box(5, 21.8, 5, 11, 22.1, 11, "WOOD"), box(7.5, 22, 7.5, 8.5, 26, 8.5, "WOOD"),
                   leaf(4.5, 25, 5, 11.5, 30, 11), leaf(6, 29, 6, 10.5, 32, 10), leaf(3, 23.5, 7, 6, 27, 10.5), leaf(9.5, 24, 3.5, 12.5, 28, 7.5)], face="ship_trim_leaf")
    # It hangs from the ceiling over a doorway: this is the half of it that is seen from the north.
    part("lintel", [box(0, -6, -2, 16, 0, 8, "CHAR", True), box(0, -6.6, -1.2, 16, -6, -0.2, "LAMP")])
    for n in SIGNS:
        for side in ("left", "right"): part(f"sign_{n}_{side}", [{"from": [0, -7, -2.05], "to": [16, 1, -2.05], "shade": False, "neoforge_data": {"block_light": 14}, "faces": {"north": {"texture": "#face", "uv": [0, 0, 16, 16]}}}], face=f"ship_trim_sign_{n}_{side}")
    make_ship_centres.make(part, box)
    r.write("models/block", "ship_lamp_plain", {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"all": r.tex("ship_ceiling"), "kit": r.tex("ship_trim_kit"), "particle": r.tex("ship_ceiling")}, "elements": [
        {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"down": {"texture": "#all", "cullface": "down"}}}, box(3, -0.6, 3, 13, 0, 13, "LAMP")]
        + [box(*a, "METAL") for a in ((2, -1, 2, 14, 0, 3), (2, -1, 13, 14, 0, 14), (2, -1, 3, 3, 0, 13), (13, -1, 3, 14, 0, 13))]})
