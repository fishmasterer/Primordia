"""The one thing each room aboard has over its middle (RoomTrim.centre): pots over the galley, a hoist over the stores. make_ship_trim.py runs this.

Each hangs round the room's lamp, up to a block to every side of it and no lower than LOWEST, so that whoever walks under it has room.
"""
LOWEST = -13.5


def ring(put, x, z, r, y0, y1, colour, w=1.0):
    """A ring of eight sides, lying flat, as near as boxes come to one."""
    k = round(r * 0.45, 2)
    for a in (-1, 1):
        put(x - k, y0, z + a * r - w / 2, x + k, y1, z + a * r + w / 2, colour)
        put(x + a * r - w / 2, y0, z - k, x + a * r + w / 2, y1, z + k, colour)
        for b in (-1, 1):
            m = (r + k) / 2
            put(*sorted3(x + a * k, y0, z + b * (m - w / 2), x + a * (m + w / 2), y1, z + b * r), colour)
            put(*sorted3(x + a * (m - w / 2), y0, z + b * k, x + a * r, y1, z + b * (m + w / 2)), colour)


def sorted3(x0, y0, z0, x1, y1, z1):
    return min(x0, x1), min(y0, y1), min(z0, z1), max(x0, x1), max(y0, y1), max(z0, z1)


def ball(put, x, y, z, r, colour):
    """A round thing: a cube with a plate on each side."""
    i, o = r * 0.72, r
    put(x - i, y - i, z - i, x + i, y + i, z + i, colour)
    j = r * 0.45
    put(x - o, y - j, z - j, x + o, y + j, z + j, colour); put(x - j, y - o, z - j, x + j, y + o, z + j, colour); put(x - j, y - j, z - o, x + j, y + j, z + o, colour)


def galley(put):
    for x in (-5, 21):
        for z in (-1, 17): put(x - 0.4, -5, z - 0.4, x + 0.4, 0, z + 0.4, "METAL")
    for z in (-1, 17): put(-7, -6, z - 0.6, 23, -5, z + 0.6, "BRASS")
    for x in (-5, 21): put(x - 0.6, -6, -1, x + 0.6, -5, 17, "BRASS")
    def pan(x, z, r, long, colour):  # hung by its handle, its flat to the room
        put(x - 0.4, -6.8, z - 0.3, x + 0.4, -5.6, z + 0.3, "METAL"); put(x - 0.6, -6.8 - long, z - 0.4, x + 0.6, -6.6, z + 0.4, "INK" if colour == "CHAR_LIGHT" else "WOOD")
        y = -6.8 - long - r * 0.8
        put(x - r, y - r * 0.6, z - 0.8, x + r, y + r * 0.6, z + 0.8, colour); put(x - r * 0.6, y - r, z - 0.8, x + r * 0.6, y + r, z + 0.8, colour)
    for z in (-1, 17): pan(-3, z, 2.2, 1.6, "RUST"); pan(3, z, 1.7, 2.2, "CHAR_LIGHT"); pan(18.5, z, 2, 2, "RUST")
    for z in (-1, 17):  # a ladle and a bunch of herbs
        put(8.6, -12, z - 0.3, 9.2, -5.6, z + 0.3, "METAL"); put(7.9, -13, z - 0.8, 9.9, -11.6, z + 0.8, "METAL")
        put(12.6, -8, z - 0.5, 13.8, -5.6, z + 0.5, "SIGN"); put(11.6, -12, z - 1.4, 14.8, -8, z + 1.4, "LEAF"); put(12.4, -13, z - 0.8, 14, -12, z + 0.8, "LEAF")
    for x in (-5, 21):  # a pot at each end, and what is dried
        put(x - 0.4, -7.4, 7.6, x + 0.4, -5.6, 8.4, "METAL"); put(x - 2.4, -12.4, 5.6, x + 2.4, -8, 10.4, "BRASS"); put(x - 2.8, -8.4, 5.2, x + 2.8, -7.4, 10.8, "BRASS")
        for i in range(4): put(x - 0.7, -7.6 - i * 1.3, 12.6 + i % 2 * 0.5, x + 0.7, -6.4 - i * 1.3, 13.8 + i % 2 * 0.5, "RED")


def stores(put):
    put(-16, -3, 6.6, 32, -2, 9.4, "CHAR"); put(-16, -5, 7.5, 32, -3, 8.5, "CHAR_LIGHT"); put(-16, -6, 6.6, 32, -5, 9.4, "AMBER_FLAT")
    for x in (-14, 28): put(x, -2, 6, x + 2, 0, 10, "METAL")
    put(16, -9, 5.6, 23, -4.4, 6.4, "RUST"); put(16, -9, 9.6, 23, -4.4, 10.4, "RUST"); put(17, -9.4, 6, 22, -6.4, 10, "AMBER_FLAT")
    for i in range(3): put(19 - (i % 2) * 0.4, -10.6 - i * 0.6 + 0.6, 7.6, 20 + (i % 2) * 0.4, -10 - i * 0.6 + 0.6, 8.4, "METAL")
    put(19.1, -12.4, 7.5, 19.9, -11, 8.5, "METAL"); put(17.6, -13.3, 7.5, 19.9, -12.4, 8.5, "METAL"); put(17.6, -12.4, 7.5, 18.4, -11.4, 8.5, "METAL")
    # A crate in its sling at the other end.
    put(-9, -12.5, 3.5, 0, -7.5, 12.5, "WOOD")
    for x in (-7.6, -2.2): put(x, -12.8, 3.2, x + 0.9, -7.2, 12.8, "SIGN"); put(x, -7.2, 7.6, x + 0.9, -5.6, 8.4, "SIGN")


def engine(put):
    ring(put, 8, 8, 14, -4, -1, "CHAR_LIGHT", 3); ring(put, 8, 8, 14, -5, -4, "AMBER", 1.4)
    for a in (-1, 1):
        put(*sorted3(8 + a * 14 - 1.5, -2.6, 7, 8 + a * 5, -1, 9), "RUST"); put(*sorted3(7, -2.6, 8 + a * 14 - 1.5, 9, -1, 8 + a * 5), "RUST")
    # The heart: what shines, in a cage.
    put(5.5, -10.5, 5.5, 10.5, -3, 10.5, "LAMP")
    put(3.6, -4, 3.6, 12.4, -1, 12.4, "METAL"); put(3.6, -12, 3.6, 12.4, -10.5, 12.4, "METAL"); put(5.5, -13.2, 5.5, 10.5, -12, 10.5, "BRASS")
    for x in (3.8, 11): 
        for z in (3.8, 11): put(x, -10.5, z, x + 1.2, -4, z + 1.2, "CHAR")
    ring(put, 8, 8, 5.6, -8, -6.6, "BRASS", 1.2)


def sick_bay(put):
    put(6.5, -4, 6.5, 9.5, 0, 9.5, "PALE"); put(7, -5, -4, 9, -3.6, 20, "PALE"); put(-4, -5, 7, 20, -3.6, 9, "PALE")
    ring(put, 8, 8, 12, -7, -4, "PALE", 3.6); ring(put, 8, 8, 12, -7.5, -7, "LAMP", 2); ring(put, 8, 8, 14.2, -6, -5, "TEAL", 0.8)
    put(6, -8, 6, 10, -5, 10, "METAL"); put(6.8, -8.6, 6.8, 9.2, -8, 9.2, "SEA")


def bunks(put):
    # Paper lanterns, each on a cord of its own length.
    for x, z, y, w, c in ((-3, 3, -4, 4, "PAPER"), (14, -4, -3, 3.2, "PAPER_RED"), (20, 12, -5, 3.8, "PAPER"), (4, 18, -3, 3.2, "PAPER_RED")):
        put(x - 0.2, y, z - 0.2, x + 0.2, 0, z + 0.2, "INK"); put(x - w * 0.5, y - 0.6, z - w * 0.5, x + w * 0.5, y, z + w * 0.5, "WOOD")
        h = w * 1.7
        put(x - w * 0.8, y - 0.6 - h, z - w * 0.8, x + w * 0.8, y - 0.6, z + w * 0.8, c); put(x - w, y - 0.6 - h * 0.8, z - w * 0.6, x + w, y - 0.6 - h * 0.2, z + w * 0.6, c); put(x - w * 0.6, y - 0.6 - h * 0.8, z - w, x + w * 0.6, y - 0.6 - h * 0.2, z + w, c)
        for k in (0.3, 0.55, 0.8): put(x - w * 1.04, y - 0.8 - h * k, z - w * 0.62, x + w * 1.04, y - 0.5 - h * k, z + w * 0.62, "RUST"); put(x - w * 0.62, y - 0.8 - h * k, z - w * 1.04, x + w * 0.62, y - 0.5 - h * k, z + w * 1.04, "RUST")
        put(x - w * 0.5, y - 1.2 - h, z - w * 0.5, x + w * 0.5, y - 0.6 - h, z + w * 0.5, "WOOD")


def pens(put):
    # A rack of hay, with green in it.
    for z in (0, 16):
        for x in (-4, 20): put(x - 0.4, -4, z - 0.4, x + 0.4, 0, z + 0.4, "METAL")
        put(-7, -5, z - 0.8, 23, -4, z + 0.8, "WOOD")
    for x in range(-6, 24, 4): put(x - 0.5, -5, 0, x + 0.5, -4.2, 16, "WOOD") if not -1 < x < 17 else None
    for x in range(-6, 24, 4):
        for a in (-1, 1): put(*sorted3(x - 0.4, -10, 8 + a * 5.4, x + 0.4, -4, 8 + a * 6.6), "WOOD")
    put(-6.5, -10.6, 2.8, 22.5, -9.8, 13.2, "WOOD"); put(-6, -9.8, 3.2, 22, -6.4, 12.8, "SIGN")
    for i, x in enumerate(range(-6, 22, 3)): put(x, -12 + i * 7 % 3 * 0.7, 2 + i * 5 % 4, x + 1.4, -6 + i % 2 * 0.8, 4 + i * 5 % 4 * 2.2, "SIGN" if i % 3 else "LEAF")


def hall(put):
    # A trough of plants round the lamp, that trail over its edge.
    for a in (-1, 1):
        put(-6, -6, 8 + a * 11 - 2.5, 22, -2.6, 8 + a * 11 + 2.5, "WOOD"); put(-6.4, -3, 8 + a * 11 - 2.9, 22.4, -2.2, 8 + a * 11 + 2.9, "BRASS")
        for x in (-4, 20): put(x - 0.3, -2.4, 8 + a * 11 - 0.3, x + 0.3, 0, 8 + a * 11 + 0.3, "METAL")
        for i, x in enumerate(range(-6, 22, 3)):
            down = (5, 8, 4, 7, 10, 5, 9, 6, 8, 4)[(i + (a > 0) * 3) % 10]
            for b in (-1, 1):
                z = 8 + a * 11 + b * 3
                put(x + 0.2, -2.4 - down * (1 if b == a else 0.7), z - 0.7, x + 2, -1.6, z + 0.7, "LEAF")
            put(x, -2.4, 8 + a * 11 - 2.4, x + 2.8, -0.8 - i % 2 * 0.6, 8 + a * 11 + 2.4, "LEAF")


def charts(put):
    # The worlds round their sun, on rings of brass.
    put(7.4, -4, 7.4, 8.6, 0, 8.6, "BRASS"); ball(put, 8, -7, 8, 3.4, "LAMP")
    for r in (7.5, 11.5, 15): ring(put, 8, 8, r, -7.3, -6.7, "BRASS", 0.7)
    for a in (-1, 1): put(*sorted3(8 + a * 3, -7.2, 7.7, 8 + a * 15, -6.8, 8.3), "BRASS")
    for x, z, r, c in ((2.7, 2.7, 1.3, "RUST"), (16.6, 15.9, 2, "SEA"), (-6, 11, 2, "SIGN"), (18.4, -2.6, 1.6, "TEAL"), (-2.4, 18.4, 1.5, "RED")): ball(put, x, -7, z, r, c)


def lab(put):
    # The bones of something that swam, on wires.
    for x in (-10, 24): put(x - 0.2, -5, 7.8, x + 0.2, 0, 8.2, "METAL")
    for i in range(12):
        x = -9 + i * 2.6; put(x, -6.6 + (i in (0, 11)) * 0.5, 7.2, x + 1.9, -5, 8.8, "PALE")
        if 2 <= i <= 9:
            w = (3, 5, 6.4, 7, 6.8, 6, 5, 3.6)[i - 2]
            for a in (-1, 1): put(*sorted3(x + 0.5, -6, 8 + a * 0.8, x + 1.3, -5.2, 8 + a * w), "PALE"); put(*sorted3(x + 0.5, -6 - w * 0.8, 8 + a * (w - 0.8), x + 1.3, -5.2, 8 + a * w), "PALE")
    put(22, -8.6, 4.6, 28, -4.4, 11.4, "PALE"); put(28, -8.2, 5.8, 31.6, -5.8, 10.2, "PALE"); put(23, -10, 5.4, 31, -9, 10.6, "PALE")
    for z in (4.4, 10.4): put(24, -7, z, 26, -5.4, z + 1.2, "INK")
    for i in range(3):
        for a in (-1, 1): put(*sorted3(-15 + i * 1.8, -5.6 + a * (3.4 - i), 7.6, -13 + i * 1.8, -5.6 + a * (1.6 - i * 0.6), 8.4), "PALE")


def workshop(put):
    # A rail with the tools that are always wanted.
    for z in (-2, 18):
        put(-10, -4.6, z - 0.5, 26, -3.6, z + 0.5, "METAL")
        for x in (-8, 24): put(x - 0.4, -4, z - 0.4, x + 0.4, 0, z + 0.4, "METAL")
        put(-7, -11, z - 0.5, -6, -4, z + 0.5, "WOOD"); put(-9, -13, z - 1, -4, -11, z + 1, "METAL")  # a hammer
        put(-0.7, -11, z - 0.4, 0.7, -4.6, z + 0.4, "RED"); put(-1.8, -13, z - 0.5, -0.6, -10.6, z + 0.5, "METAL"); put(0.6, -13, z - 0.5, 1.8, -10.6, z + 0.5, "METAL")  # a spanner
        put(5, -7, z - 0.5, 9, -4, z + 0.5, "WOOD"); put(5.6, -13, z - 0.2, 8.4, -7, z + 0.2, "METAL")  # a saw
        for i, c in enumerate(("AMBER_FLAT", "TEAL")): put(13 + i * 0.8, -8 - i * 3, z - 1.6 + i * 0.3, 17 - i * 0.8, -4 - i * 4, z + 1.6 - i * 0.3, c)
        put(14.6, -13.4, z - 0.3, 15.4, -11, z + 0.3, "METAL")  # a drill
        put(20, -10, z - 1, 23, -4, z + 1, "RUST"); put(20.4, -12, z - 0.7, 22.6, -10, z + 0.7, "INK")


def dock(put):
    # The bell that is rung for whoever comes aboard.
    put(-6, -3, 7, 22, -1, 9, "WOOD"); put(7, -5, 7, 9, -3, 9, "METAL")
    put(5, -7, 5, 11, -4.6, 11, "BRASS"); put(4, -10.4, 4, 12, -7, 12, "BRASS"); put(2.6, -12, 2.6, 13.4, -10.4, 13.4, "BRASS"); put(7, -13.4, 7, 9, -12, 9, "INK")


def guns(put):
    # Shells in their cradle.
    for x in (-6, 20):
        for z in (-2, 18): put(x - 0.5, -4, z - 0.5, x + 0.5, 0, z + 0.5, "METAL")
        put(x - 1, -11, -3, x + 1, -10, 19, "CHAR_LIGHT"); put(x - 1, -10, -3, x + 1, -3, -2, "CHAR_LIGHT"); put(x - 1, -10, 18, x + 1, -3, 19, "CHAR_LIGHT")
    for i, z in enumerate((-0.2, 5.2, 10.6, 16)):
        put(-9, -10, z - 2, 18, -6, z + 2, "BRASS"); put(18, -9.6, z - 1.6, 22, -6.4, z + 1.6, "RED"); put(22, -9, z - 1, 24.5, -7, z + 1, "RED"); put(-10, -10.3, z - 2.3, -9, -5.7, z + 2.3, "BRASS")


CENTRES = dict(galley=galley, stores=stores, bay=stores, engine=engine, sick_bay=sick_bay, bunks=bunks, pens=pens, hall=hall, charts=charts, lab=lab, workshop=workshop, dock=dock, guns=guns)
SHINE = dict(PAPER="LAMP", PAPER_RED="AMBER")


def make(part, box):
    for name, draw in CENTRES.items():
        out = []

        def put(x0, y0, z0, x1, y1, z1, colour):
            assert min(x0, z0) >= -16 and max(x1, z1) <= 32 and y0 >= LOWEST and y1 <= 0, (name, colour, x0, y0, z0, x1, y1, z1)
            e = box(*(round(v, 2) for v in (x0, y0, z0, x1, y1, z1)), "WOOD" if colour == "LEAF" else SHINE.get(colour, colour.removesuffix("_FLAT")), True)
            if z0 < 0 <= z1: e["faces"]["south"] = dict(e["faces"]["north"])
            if colour.endswith("_FLAT"):
                e.pop("neoforge_data", None); e.pop("shade", None)
            for f in e["faces"].values():
                if colour == "LEAF": f.update(texture="#leaf", uv=[0, 0, 8, 8])
                if colour != "LEAF" and "neoforge_data" in f: f["neoforge_data"] = {"block_light": 11}
            out.append(e)

        draw(put)
        part("centre_" + name, out, **({"leaf": "ship_trim_leaf"} if any("#leaf" == f["texture"] for e in out for f in e["faces"].values()) else {}))
