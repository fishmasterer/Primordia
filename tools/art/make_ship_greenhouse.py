"""The Greenhouse's beds, the lamp over each, and what hangs over its middle and stands in its corners. make_ship_rooms.py runs this.

A bed is wider than a block: three of them stand along a wall four blocks long (GrowBeds.java), so the middle one is half a block
along from the block that holds it. Its wood, soil and leaves are the game's own pictures, whole pixels to the block.
"""
GAME = "minecraft:block/"
SIDES = ("north", "south", "east", "west", "up", "down")


def solid(x0, y0, z0, x1, y1, z1, texture, lit=None, sides=SIDES):
    """A box no larger than a block, with as much of the picture on each face as the face is large."""
    w, h, d = x1 - x0, y1 - y0, z1 - z0
    out = {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": {}}
    for s in sides:
        a, b = {"up": (w, d), "down": (w, d), "north": (w, h), "south": (w, h)}.get(s, (d, h))
        out["faces"][s] = {"texture": texture, "uv": [0, 0, round(a, 2), round(b, 2)]}
        if lit: out["faces"][s]["neoforge_data"] = {"block_light": lit}
    return out


def wide(x0, y0, z0, x1, y1, z1, texture, **more):
    """The same, for one wider than a block: in two halves."""
    m = (x0 + x1) / 2
    return [solid(x0, y0, z0, m, y1, z1, texture, **more), solid(m, y0, z0, x1, y1, z1, texture, **more)]


def bed(by):
    """A bed, its back to the wall at the north, so far to the right. Its soil is where BedPlants.java stands the plants."""
    a, b = by - 1.9, by + 17.9
    return wide(a + 0.6, 0, 0.6, b - 0.6, 1.3, 13.6, "#foot") + wide(a, 1.3, 0, b, 8, 14.2, "#plank") + wide(a + 1.4, 8, 1.4, b - 1.4, 9.9, 13, "#soil", sides=("up",)) + [
        solid(a - 0.5, 8, 0, a + 1.5, 10.6, 14.7, "#rim"), solid(b - 1.5, 8, 0, b + 0.5, 10.6, 14.7, "#rim")] + wide(a + 1.5, 8, 0, b - 1.5, 10.6, 1.5, "#rim") + wide(a + 1.5, 8, 12.9, b - 1.5, 10.6, 14.7, "#rim") + [
        solid(by + 4.2, 4.5, 14.2, by + 11.8, 6.4, 14.5, "#plate", lit=12)]


def cross(x, z, half, y0, y1, texture):
    """Two pictures that cross, as a flower's do. Lit, for they hang where the light of the block they are drawn with is none."""
    out = []
    for flat in (True, False):
        a, b = ([x - half, y0, z], [x + half, y1, z]) if flat else ([x, y0, z - half], [x, y1, z + half])
        faces = ("north", "south") if flat else ("east", "west")
        out.append({"from": [round(v, 2) for v in a], "to": [round(v, 2) for v in b], "shade": False, "rotation": {"origin": [x, y0, z], "axis": "y", "angle": 45},
                    "faces": {s: {"texture": texture, "uv": [0, 0, 16, 16], "neoforge_data": {"block_light": 13}} for s in faces}})
    return out


def blossom(top, k):
    """The game's spore blossom, so large and hung at a height."""
    at = lambda x, y, z: [round(8 + (x - 8) * k, 2), round(top + (y - 16) * k, 2), round(8 + (z - 8) * k, 2)]
    lit = {"neoforge_data": {"block_light": 14}}
    out = [{"from": at(1, 15.9, 1), "to": at(15, 15.9, 15), "shade": False, "faces": {s: {"uv": [1, 1, 15, 15], "texture": "#base", **lit} for s in ("up", "down")}}]
    for a, b, origin, axis, angle, up, down in (((8, 15.7, 0), (24, 15.7, 16), (8, 16, 0), "z", -22.5, ([0, 0, 16, 16], 90), ([0, 16, 16, 0], 270)), ((-8, 15.7, 0), (8, 15.7, 16), (8, 16, 0), "z", 22.5, ([0, 0, 16, 16], 270), ([0, 16, 16, 0], 90)),
                                                ((0, 15.7, 8), (16, 15.7, 24), (0, 16, 8), "x", 22.5, ([16, 16, 0, 0], 0), ([16, 0, 0, 16], 0)), ((0, 15.7, -8), (16, 15.7, 8), (0, 16, 8), "x", -22.5, ([0, 0, 16, 16], 0), ([0, 16, 16, 0], 0))):
        out.append({"from": at(*a), "to": at(*b), "rotation": {"origin": at(*origin), "axis": axis, "angle": angle}, "shade": False,
                    "faces": {s: {"uv": uv, "texture": "#flower", **({"rotation": turn} if turn else {}), **lit} for s, (uv, turn) in (("up", up), ("down", down))}})
    return out


def make(r):
    def model(name, elements, occlusion=False, **textures):
        r.write("models/block", name, {"parent": "minecraft:block/block", "ambientocclusion": occlusion, "textures": textures, "elements": elements})

    wood = dict(foot=GAME + "polished_blackstone", plank=GAME + "dark_oak_planks", rim=GAME + "stripped_birch_log", soil=GAME + "rooted_dirt", plate=GAME + "verdant_froglight_side", particle=GAME + "dark_oak_planks")
    model("ship_planter", bed(0), True, **wood)
    model("ship_planter_shifted", bed(8), True, **wood)
    model("ship_planter_covered", [], particle=wood["particle"])  # the bed beside it stands here too
    r.write("blockstates", "ship_planter", {"variants": {f"facing={d},half={half}": {"model": r.tex("ship_planter" + end), **({"y": y} if y else {})}
                                                         for half, end in (("whole", ""), ("shifted", "_shifted"), ("covered", "_covered")) for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})

    kit = dict(kit=r.tex("ship_trim_kit"), particle=r.tex("ship_trim_kit"))
    from make_ship_trim import box
    for name, by in (("grow_lamp", 0), ("grow_lamp_shifted", 8)):
        # On two thin rods from the ceiling, over the middle of the bed. What shines is pale, not in the room's green.
        glow = [box(by + x0, -13, 4.6, by + x1, -12.3, 10, "PALE", True) for x0, x1 in ((0.4, 8), (8, 15.6))]
        for e in glow:
            e["shade"] = False
            for f in e["faces"].values(): f["neoforge_data"] = {"block_light": 15}
        model("ship_trim_" + name, [box(by + x - 0.2, -11, 7, by + x + 0.2, 0, 7.4, "INK", True) for x in (1.6, 14.4)]
              + [box(by + x0, -12.3, 4, by + x1, -11, 10.6, "CHAR_LIGHT", True) for x0, x1 in ((-0.2, 8), (8, 16.2))] + glow, **kit)

    # Over the middle: a spore blossom with glow berries hanging round it from a mat of moss.
    vines = []
    for x, z, n in ((-4, -5, 1), (20, -4.4, 2), (-5, 19.6, 2), (21, 20.6, 1), (7, -8.6, 1), (9.4, 24, 1), (-9, 7.4, 1), (25, 9, 1)):
        for i in range(n): vines += cross(x, z, 4.4, -1 - 7.4 * (i + 1), -1 - 7.4 * i, "#tip" if i == n - 1 else "#vine")
    moss = [solid(x, -1, z, x + 14, 0, z + 14, "#moss", lit=10) for x, z in ((-13, -12), (15, -11), (-12, 14), (14, 14))]
    model("ship_trim_centre_greenhouse", moss + vines + blossom(-1.4, 0.95), moss=GAME + "moss_block", vine=GAME + "cave_vines_plant_lit", tip=GAME + "cave_vines_lit",
          flower=GAME + "spore_blossom", base=GAME + "spore_blossom_base", particle=GAME + "moss_block")

    # In a corner: an azalea in a pot, on the deck.
    pot = [solid(5, 16, 5, 11, 22, 6, "#pot"), solid(5, 16, 10, 11, 22, 11, "#pot"), solid(5, 16, 6, 6, 22, 10, "#pot"), solid(10, 16, 6, 11, 22, 10, "#pot"), solid(6, 16, 6, 10, 20, 10, "#dirt", sides=("up",))]
    for e in pot:
        for s, f in e["faces"].items(): f["uv"] = [5, 10, 11, 16] if s in ("north", "south", "east", "west") else [5, 5, 11, 11]
    bush = [{"from": [4, 24, 4], "to": [12, 32, 12], "faces": {**{s: {"texture": "#side", "uv": [4, 5, 12, 13]} for s in ("north", "south", "east", "west")}, **{s: {"texture": "#top", "uv": [4, 4, 12, 12]} for s in ("up", "down")}}}]
    stem = cross(8, 8, 5.4, 20, 32, "#plant")
    for e in stem:
        for f in e["faces"].values(): f["uv"] = [0, 4, 16, 16]; del f["neoforge_data"]
    model("ship_trim_azalea", pot + bush + stem, pot=GAME + "flower_pot", dirt=GAME + "dirt", side=GAME + "potted_azalea_bush_side", top=GAME + "potted_azalea_bush_top", plant=GAME + "potted_azalea_bush_plant", particle=GAME + "flower_pot")
