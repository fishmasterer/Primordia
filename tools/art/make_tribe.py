"""Writes the Tribe stage's art: the Totem's textures and block models (uncarved, carved, marks 1-4, raid), its item
icon, the role tools and member trappings (item textures and models), the hut blueprints (Den, Larder, Watch Post)
and the tribe UI sprites (role icons, food icon, order glyphs).

Rules as make_blocks_items.py: 16x16 hand-placed grids, light from the top-left, hue-shifted ramps, a dark outline
in the material's own hue, alpha only 0 or 255. Parts that take the tribe's colours are painted in greys and use
tintindex 0 (paint) or 1 (eye glow, drawn full-bright), so one texture serves every tribe.

Usage: python3 tools/art/make_tribe.py   (from the repository root)
"""
import json
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "primordia")


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


def grid(rows, palette, w=16):
    assert len(rows) == len(rows), rows
    img = Image.new("RGBA", (w, len(rows)), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == w, (y, row, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), hexc(palette[ch]))
    return img


def save_png(img, *path):
    p = os.path.join(ASSETS, *path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def save_json(obj, root, *path):
    p = os.path.join(root, *path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


# Palettes ---------------------------------------------------------------------------------------------------------
# Stripped wood, hue-shifted: shadows toward red-brown, lights toward yellow.
WOOD = {"k": "4A2E18", "d": "6E4A2A", "s": "9A7046", "m": "B88C5A", "l": "CFA673", "h": "E2BE8A"}
DARK = {"K": "2A1A0E", "D": "3E2716", "S": "54361F", "M": "6A4628", "L": "80583A"}
BARK = {"a": "3A2716", "b": "4C3420", "c": "5E4028", "e": "74522F"}
BONE = {"o": "5E4B33", "x": "A8916A", "w": "D2C09A", "W": "EDE3C8", "H": "FBF6E6"}
OCHRE = {"q": "8A4A1A", "Q": "C9772E", "r": "E6A050"}
MOUTH = {"p": "5A2133", "P": "8E3B4A"}
# Greys for tinted layers: 255 light, 200 mid, 150 shade, 110 deep (multiplied by the tribe colour).
GREY = {"1": "FFFFFF", "2": "D6D6D6", "3": "A8A8A8", "4": "7C7C7C"}
TEAL = {"t": "1B7F73", "T": "5CE1CF", "v": "124E48"}


def pal(*maps):
    out = {}
    for m in maps:
        out.update(m)
    return out


# Totem textures -----------------------------------------------------------------------------------------------------
def totem_side():
    # The stripped post: long vertical grain, a lit left edge and a shaded right edge on the 12 px the model uses
    # (u 2-14), a few grain knots. Tiles vertically so both halves line up.
    rows = []
    for y in range(16):
        row = ""
        for x in range(16):
            if x in (2,):
                ch = "l"
            elif x == 13:
                ch = "s"
            elif (x * 7 + (y // 4) * 3) % 11 == 0:
                ch = "s"
            elif (x * 5 + y // 6) % 9 == 0:
                ch = "l"
            else:
                ch = "m"
            if (x, y) in ((6, 4), (6, 5), (10, 11), (10, 12)):
                ch = "d"
            if (x, y) in ((7, 4), (11, 11)):
                ch = "l"
            row += ch
        rows.append(row)
    return grid(rows, WOOD)


def totem_top():
    # End grain: rings round a dark pith, lit toward the top-left.
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            ring = int(d) % 3
            ch = "d" if d < 1.2 else ("l" if ring == 0 else "m" if ring == 1 else "s")
            if d > 5.6:
                ch = "d"
            img.putpixel((x, y), hexc(WOOD[ch]))
    return img


def totem_foot():
    # The dark plinth: heavy timber, darker at the base.
    rows = []
    for y in range(16):
        row = ""
        for x in range(16):
            ch = "M" if (x + y // 3) % 5 else "S"
            if y >= 14:
                ch = "D"
            if y == 0:
                ch = "L"
            if (x * 3 + y) % 13 == 0:
                ch = "S"
            row += ch
        rows.append(row)
    return grid(rows, DARK)


def totem_bark():
    # Rough bark for the uncarved crown and the knot: deep furrows, no smooth faces.
    rows = []
    for y in range(16):
        row = ""
        for x in range(16):
            f = (x + (y // 3) % 2 * 2) % 4
            ch = "a" if f == 0 else "b" if f == 1 else "c" if f == 2 else ("e" if y % 5 == 1 else "c")
            row += ch
        rows.append(row)
    return grid(rows, BARK)


def totem_band():
    # Woven cord, painted in the tribe colour (tinted greys): two-pixel twists leaning right, a dark seam above and
    # below. The model shows rows 7-10.
    rows = ["." * 16] * 7
    rows += ["4" * 16]
    rows += ["".join("1" if (x % 4) in (0, 1) else "3" for x in range(16))]
    rows += ["".join("2" if ((x + 2) % 4) in (0, 1) else "4" for x in range(16))]
    rows += ["4" * 16]
    rows += ["." * 16] * 5
    return grid(rows, GREY)


def totem_marks(n):
    # Up to four ochre notch-rings carved into the post, one per milestone, from the bottom (rows 10-13 shown).
    rows = ["." * 16 for _ in range(16)]
    for i in range(n):
        y = 13 - i
        rows[y] = "".join(("Q" if (x + i) % 2 == 0 else "q") if 2 <= x < 14 else "." for x in range(16))
    return grid(rows, OCHRE)


# Carved face, 12x14 on the post (u 2-14, v 2-16): brow groove, deep eye sockets, a ridge nose, a wide mouth with
# bone teeth. Wood tones only; the paint and the eyes are separate tinted layers.
FACE = [
    "................",
    "................",
    "..mmmmmmmmmmmm..",
    "..lllllllllllll.",
    "..kkkkkkkkkkkk..",
    "..sdddsllsddds..",
    "..dkkkdlldkkkd..",
    "..dkkkdlsdkkkd..",
    "..sdddsmsdddsm..",
    "..mmmmlmsmmmmm..",
    "..mmmlmmmsmmmm..",
    "..dkkkkkkkkkkd..",
    "..kpWpWpWpWpWk..",
    "..kpPPPPPPPPpk..",
    "..sWpWpWpWpWps..",
    "..dssssssssssd..",
]


def totem_face():
    rows = [r[:15] + ("." if r[15] == "." else r[15]) for r in FACE]
    rows[3] = "..llllllllllll.."
    return grid(rows, pal(WOOD, BONE, MOUTH))


def totem_paint():
    # Paint round the eyes and two chin stripes, in greys for the tint. Transparent elsewhere.
    rows = ["." * 16 for _ in range(16)]
    rows[5] = "..1222....2221.."
    rows[8] = "..2333....3332.."
    rows[9] = "..3........3...."
    rows[10] = "..3..........3.."
    rows[15] = "...2..2..2..2..."
    for y in (6, 7):
        rows[y] = "..1........1...."[:16]
        rows[y] = "..1........1...."
    rows[6] = "..1.........1..."
    rows[7] = "..2.........2..."
    return grid(rows, GREY)


def totem_eyes(raid=False):
    # The glowing eyes: two 3x2 lights in the sockets with a lit upper-left pixel. Drawn full-bright.
    p = {"1": "FFB070", "2": "FF7A3A"} if raid else {"1": "FFFFFF", "2": "C8C8C8"}
    rows = ["." * 16 for _ in range(16)]
    rows[6] = "...12.....12...."
    rows[7] = "...22.....22...."
    return grid(rows, p)


def totem_feathers(painted):
    # A fan of three feathers seen side-on, quills meeting at the bottom centre. The plain fan is bone and ochre;
    # the painted one is greys for the tribe tint. Rows 4-15 are used (12 px tall planes).
    if painted:
        p = pal(GREY, {"o": "5A5A5A"})
        rows = [
            "................",
            "................",
            "................",
            "................",
            "..o1o......o1o..",
            ".o121o....o121o.",
            ".o232o....o232o.",
            ".o232o....o232o.",
            "..o32o....o23o..",
            "..o33o....o33o..",
            "...o3o....o3o...",
            "...o4o....o4o...",
            "....o4o..o4o....",
            ".....o4oo4o.....",
            "......o44o......",
            ".......oo.......",
        ]
    else:
        p = pal(BONE, OCHRE)
        rows = [
            "................",
            "................",
            "................",
            ".......oo.......",
            "......oHWo......",
            "......oWwo......",
            "......oQQo......",
            "......oWwo......",
            "......oWwo......",
            "......oqqo......",
            "......oWwo......",
            "......oWxo......",
            ".......ox.......",
            ".......ox.......",
            ".......ox.......",
            ".......oo.......",
        ]
    return grid(rows, p)


def totem_tusk():
    # Bone, lit top-left, for the tusk elements (small faces sample the top-left of this).
    rows = []
    for y in range(16):
        rows.append("".join("H" if x + y < 3 else "W" if x + y < 8 else "w" if x + y < 16 else "x" for x in range(16)))
    return grid(rows, BONE)


# Totem block models -------------------------------------------------------------------------------------------------
def face(tex, uv=None, tint=None, cull=None, bright=False):
    f = {"texture": tex}
    if uv:
        f["uv"] = uv
    if tint is not None:
        f["tintindex"] = tint
    if cull:
        f["cullface"] = cull
    if bright:
        f["neoforge_data"] = {"block_light": 15, "sky_light": 15, "ambient_occlusion": False}
    return f


def box(fr, to, sides=None, up=None, down=None, name=None, shade=True, rotation=None):
    faces = {}
    if sides:
        for s in ("north", "south", "east", "west"):
            faces[s] = dict(sides)
    if up:
        faces["up"] = up
    if down:
        faces["down"] = down
    e = {"from": fr, "to": to, "faces": faces}
    if name:
        e["__comment"] = name
    if not shade:
        e["shade"] = False
    if rotation:
        e["rotation"] = rotation
    return e


def plane(fr, to, axis_faces, tex, uv, tint=None, rotation=None, name=None):
    faces = {s: face(tex, uv, tint) for s in axis_faces}
    e = {"from": fr, "to": to, "faces": faces, "shade": False}
    if rotation:
        e["rotation"] = rotation
    if name:
        e["__comment"] = name
    return e


TEX = {
    "particle": "primordia:block/totem_side",
    "post": "primordia:block/totem_side",
    "post_top": "primordia:block/totem_top",
    "foot": "primordia:block/totem_foot",
    "bark": "primordia:block/totem_bark",
    "band": "primordia:block/totem_band",
    "tusk": "primordia:block/totem_tusk",
}


def lower_model(carved, marks):
    tex = dict(TEX)
    els = [
        box([1, 0, 1], [15, 2, 15], face("#foot", [1, 14, 15, 16]), up=face("#foot", [1, 1, 15, 15]),
            down=face("#foot", [1, 1, 15, 15], cull="down"), name="Plinth"),
        box([2, 0, 2], [14, 16, 14], face("#post", [2, 0, 14, 16]), name="Post"),
        box([1.8, 6, 1.8], [14.2, 9, 14.2], face("#band", [2, 7, 14, 10], tint=0), name="Woven band (tribe paint)"),
    ]
    if marks:
        tex["marks"] = "primordia:block/totem_marks_%d" % marks
        els.append(box([1.9, 2, 1.9], [14.1, 6, 14.1], face("#marks", [2, 10, 14, 14]), name="Milestone rings"))
    if carved:
        # Tusks on east and west, curving up past the top of the lower half.
        for x0, x1, xo0, xo1 in ((0.5, 2, -0.5, 1), (14, 15.5, 15, 16.5)):
            els.append(box([x0, 11, 7], [x1, 13, 9], face("#tusk", [0, 0, 2, 2]), up=face("#tusk", [0, 0, 2, 2]),
                           down=face("#tusk", [2, 2, 4, 4]), name="Tusk root"))
            els.append(box([xo0, 13, 7.5], [xo1, 16, 8.5], face("#tusk", [0, 0, 1, 3]), up=face("#tusk", [0, 0, 1, 1]),
                           name="Tusk tip"))
    else:
        els.append(box([6, 10, 1.5], [9, 12, 2], face("#bark", [0, 0, 3, 2]), name="Knot"))
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": els}


def upper_model(carved, raid=False):
    tex = dict(TEX)
    if not carved:
        els = [
            box([2, 0, 2], [14, 13, 14], face("#post", [2, 3, 14, 16]), name="Post"),
            box([1.5, 13, 1.5], [14.5, 15, 14.5], face("#bark", [0, 0, 13, 2]), up=face("#bark", [1, 1, 14, 14]),
                name="Bark crown, still uncut"),
            box([7, 7, 1.5], [9, 9, 2], face("#bark", [0, 0, 2, 2]), name="Knot"),
        ]
        return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": els}
    tex.update({
        "face": "primordia:block/totem_face",
        "paint": "primordia:block/totem_paint",
        "eyes": "primordia:block/totem_eyes_raid" if raid else "primordia:block/totem_eyes",
        "feathers": "primordia:block/totem_feathers",
        "feathers_painted": "primordia:block/totem_feathers_painted",
    })
    els = [
        box([2, 0, 2], [14, 14, 14], face("#face", [2, 2, 14, 16]), name="Carved post, a face on every side"),
        box([1.9, 0, 1.9], [14.1, 14, 14.1], face("#paint", [2, 2, 14, 16], tint=0), name="Face paint (tribe colour)"),
        box([1.85, 0, 1.85], [14.15, 14, 14.15],
            face("#eyes", [2, 2, 14, 16], tint=None if raid else 1, bright=True), shade=False,
            name="Eyes, full-bright: the tribe's glow colour, orange in a raid"),
        box([1, 10.5, 1], [15, 12, 15], face("#foot", [1, 4, 15, 5.5]), up=face("#foot", [1, 1, 15, 15]),
            down=face("#foot", [1, 1, 15, 15]), name="Brow ledge"),
        box([2, 14, 2], [14, 15, 14], face("#post", [2, 0, 14, 1]), up=face("#post_top", [2, 2, 14, 14]), name="Cap"),
        plane([2, 13, 8], [14, 25, 8], ("north", "south"), "#feathers", [2, 4, 14, 16], name="Feather crest"),
        plane([8, 13, 2], [8, 25, 14], ("east", "west"), "#feathers", [2, 4, 14, 16]),
        plane([2, 13, 8], [14, 24, 8], ("north", "south"), "#feathers_painted", [2, 4, 14, 15], tint=0,
              rotation={"origin": [8, 13, 8], "axis": "y", "angle": 45}, name="Painted feathers"),
        plane([8, 13, 2], [8, 24, 14], ("east", "west"), "#feathers_painted", [2, 4, 14, 15], tint=0,
              rotation={"origin": [8, 13, 8], "axis": "y", "angle": 45}),
    ]
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": els}


# Items --------------------------------------------------------------------------------------------------------------
def totem_item():
    # The Totem as an icon: the carved post with its glowing eyes, teal band, tusks and the feather crest.
    return grid([
        "......oHo.......",
        ".....oHWQo......",
        "......oWo.......",
        "...kkkkkkkkk....",
        "...kllmmmmsk....",
        "...kTTmmmTTk....",
        "...kTHmmmHTk....",
        "...kmmlmsmmk....",
        "..oWkpWpWpkWo...",
        "...kmmmmmmsk....",
        "...ktTtTtTtk....",
        "...kmmmmmmsk....",
        "...kqQqQqQqk....",
        "...klmmmmmsk....",
        "..KDDDDDDDDDK...",
        "..KKKKKKKKKKK...",
    ], pal(WOOD, DARK, BONE, OCHRE, MOUTH, TEAL))


def tribe_basket():
    # A woven gatherer's basket with a handle, holding berries and a wheat ear.
    return grid([
        "................",
        ".....oooooo.....",
        "....o......o....",
        "...o..rRg...o...",
        "...o.rRRgg..o...",
        "..oooRRoogooo...",
        "..oyYyYyYyYyo...",
        "..oYnYnYnYnYo...",
        "..oyYyYyYyYyo...",
        "..onYnYnYnYno...",
        "...oyYyYyYyo....",
        "...onYnYnYno....",
        "....oyYyYyo.....",
        "....oooooo......",
        "................",
        "................",
    ], {"o": "4A2E14", "y": "E2B866", "Y": "B8893A", "n": "7A5422", "r": "C2283A", "R": "8A1A2A", "g": "D9AE3A"})


def tribe_mallet():
    # A builder's stone mallet: a lashed stone head on a wooden haft. Held like a tool.
    return grid([
        "........oooo....",
        ".......ohhsso...",
        "......ohhsssSo..",
        ".....ohssssSSo..",
        "....ohsssSSSo...",
        "....oosSSSSo....",
        "...oyooSSSo.....",
        "..olyo.ooo......",
        ".olmo...........",
        "olmo............",
        "lmo.............",
        "mo..............",
        "o...............",
        "................",
        "................",
        "................",
    ], {"o": "33302C", "h": "C8C8C0", "s": "9A9A94", "S": "6E6E6A", "y": "C9772E",
        "l": "B88C5A", "m": "8A6440"})


def tribe_spear():
    # A hunter's spear: a knapped bone point lashed to a long shaft with an ochre binding.
    return grid([
        "............ooo.",
        "...........oHWo.",
        "..........oHWxo.",
        ".........oWWxo..",
        "........ooxxo...",
        ".......oQqoo....",
        "......olQo......",
        ".....olmo.......",
        "....olmo........",
        "...olmo.........",
        "..olmo..........",
        ".olmo...........",
        "olmo............",
        "omo.............",
        "oo..............",
        "................",
    ], pal(BONE, OCHRE, {"l": "B88C5A", "m": "8A6440"}))


def tribe_shield():
    # A guard's round hide shield on a wicker frame, a bone boss in the middle.
    return grid([
        "................",
        ".....oooooo.....",
        "...ooAAAAaaoo...",
        "..oAhhhhhhhaao..",
        "..oAhhhhhhhhao..",
        ".oAhhhhHHhhhhao.",
        ".oAhhhHWWHhhhao.",
        ".oAhhhHWWHhhhao.",
        ".oAhhhhHHhhhhao.",
        ".oAhhhhhhhhhhao.",
        "..oahhhhhhhhao..",
        "..oaahhhhhhaao..",
        "...ooaaaaaaoo...",
        ".....oooooo.....",
        "................",
        "................",
    ], {"o": "3E2716", "A": "A87A48", "a": "7A5530", "h": "C99A6A", "H": "A87A48", "W": "EDE3C8"})


def tribe_beads():
    # Atlas for the companion collar: bone bead (0,0)-(2,2), teal bead (2,0)-(4,2), cord (4,0)-(6,1).
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for (x, y), c in {(0, 0): "FBF6E6", (1, 0): "EDE3C8", (0, 1): "EDE3C8", (1, 1): "A8916A",
                      (2, 0): "B4F5EC", (3, 0): "5CE1CF", (2, 1): "5CE1CF", (3, 1): "1B7F73",
                      (4, 0): "5E4028", (5, 0): "4C3420"}.items():
        img.putpixel((x, y), hexc(c))
    return img


def collar_model():
    # A ring of alternating bone and teal beads, 10 px across; the renderer places it at the neck socket.
    els = []
    pts = [(3, 3), (6, 2), (9, 2), (12, 3), (13, 6), (13, 9), (12, 12), (9, 13), (6, 13), (3, 12), (2, 9), (2, 6)]
    for i, (x, z) in enumerate(pts):
        uv = [0, 0, 2, 2] if i % 2 == 0 else [2, 0, 4, 2]
        els.append(box([x, 0, z], [x + 2, 2, z + 2], face("#beads", uv), up=face("#beads", uv), down=face("#beads", uv)))
    return {"parent": "minecraft:item/generated", "textures": {"beads": "primordia:item/tribe_beads",
                                                               "particle": "primordia:item/tribe_beads"},
            "elements": els,
            "display": {"head": {"translation": [0, 0, 0], "scale": [1, 1, 1]},
                        "gui": {"rotation": [30, 45, 0], "scale": [0.8, 0.8, 0.8]}}}


def mantle_model():
    # The chief's feather mantle: seven feathers in a half ring behind the neck, painted and plain in turn.
    els = []
    for i, ang in enumerate((-67.5, -45, -22.5, 0, 22.5, 45, 67.5)):
        tex = "#feathers_painted" if i % 2 else "#feathers"
        e = plane([4, 0, 12], [12, 10, 12], ("north", "south"), tex, [4, 5, 12, 15], tint=0 if i % 2 else None,
                  rotation={"origin": [8, 0, 8], "axis": "y", "angle": ang} if ang in (-45, -22.5, 0, 22.5, 45) else None)
        if ang in (-67.5, 67.5):
            e["rotation"] = {"origin": [8, 0, 8], "axis": "y", "angle": 45 if ang > 0 else -45}
            e["from"], e["to"] = ([2, 0, 10], [10, 9, 10]) if ang < 0 else ([6, 0, 10], [14, 9, 10])
        els.append(e)
    return {"parent": "minecraft:item/generated",
            "textures": {"feathers": "primordia:block/totem_feathers",
                         "feathers_painted": "primordia:block/totem_feathers_painted",
                         "particle": "primordia:block/totem_feathers"},
            "elements": els,
            "display": {"gui": {"rotation": [20, 200, 0], "scale": [0.9, 0.9, 0.9]}}}


def pad(rows):
    rows = [r.ljust(16, ".")[:16] for r in rows]
    return rows + ["." * 16] * (16 - len(rows))


def tribe_pack():
    # A trader's pack: a hide bundle tied with cord, slung from a carrying pole.
    return grid(pad([
        "oo..............",
        "obo.............",
        ".obo............",
        "..obooooooo.....",
        "...obyYyYyYoo...",
        "...oyYyYyYyYyo..",
        "...oYyCcYyYyYo..",
        "...oyYcCyYyYyo..",
        "...oYyYyYyYyYo..",
        "...oyYyYyYyYyo..",
        "....oYyYyYyYo...",
        ".....ooooooo....",
    ]), {"o": "3E2716", "b": "8A6440", "y": "C99A6A", "Y": "A87A48", "c": "5CE1CF", "C": "1B7F73"})


def tribe_fishing_spear():
    # A three-pronged bone fishing spear on a long shaft, with a teal cord.
    return grid(pad([
        "..........o.o.o.",
        "..........WoWoWo",
        "..........WoWoW.",
        "...........WWW..",
        "..........oWxo..",
        ".........otTo...",
        "........olmo....",
        ".......olmo.....",
        "......olmo......",
        ".....olmo.......",
        "....olmo........",
        "...olmo.........",
        "..olmo..........",
        ".olmo...........",
        "olmo............",
        "oo..............",
    ]), pal(BONE, TEAL, {"l": "B88C5A", "m": "8A6440"}))


def tribe_healer_staff():
    # A healer's staff: a crooked branch topped with a bundle of herbs and a glowing seed.
    return grid(pad([
        "..........ooo...",
        ".........ogGgo..",
        "........ogTGGgo.",
        "........oGgGgGo.",
        ".........ogGgo..",
        "........oyoo....",
        ".......oyYo.....",
        "......olmo......",
        ".....olmo.......",
        ".....olo........",
        "....olmo........",
        "...olmo.........",
        "..olmo..........",
        ".olmo...........",
        "olmo............",
        "oo..............",
    ]), {"o": "2E2416", "g": "3C8C50", "G": "7BD389", "T": "B4F5EC", "y": "E9C46A", "Y": "B08030",
         "l": "B88C5A", "m": "8A6440"})


def gift_bundle():
    # A gift for a rival tribe: food wrapped in a broad leaf, tied with a teal cord and a feather.
    return grid(pad([
        "................",
        "......oo..oHo...",
        ".....oTTooWHo...",
        "....oTttTooWo...",
        "...ooooTooooo...",
        "..oGgGgGgGgGgo..",
        ".oGgGgrRgGgGgGo.",
        ".oGGgGgRrgGgGgo.",
        ".ogGgGgGgGgGgGo.",
        ".oGgGgGgGgGgGgo.",
        "..ogGgGgGgGgGo..",
        "...oggggggggo...",
        "....oooooooo....",
    ]), {"o": "1E3418", "G": "7BB85A", "g": "4E8A3A", "T": "5CE1CF", "t": "1B7F73", "r": "C2283A", "R": "8A1A2A",
         "W": "EDE3C8", "H": "FBF6E6"})


def berry_cake():
    # Tribe food: a pressed cake of berries and seeds, the plant-eater's ration.
    return grid(pad([
        "................",
        "................",
        "................",
        "....oooooooo....",
        "...oyYrYyYrYo...",
        "..oyrRyYyrRyYo..",
        "..oYyYyRyYyYyo..",
        "..onYyYyYyrYno..",
        "..onnnnnnnnnno..",
        "..onNnNnNnNnno..",
        "...oooooooooo...",
    ]), {"o": "3E2214", "y": "D9B070", "Y": "B88A4A", "r": "C2283A", "R": "7A1A2A", "n": "8A5A2E", "N": "6A4222"})


def smoked_meat():
    # Tribe food: strips of smoked meat on a bone skewer, the meat-eater's ration.
    return grid(pad([
        "................",
        "...........oo...",
        "..........oWHo..",
        ".........oWWo...",
        "....ooooWWo.....",
        "...oRrRrWoo.....",
        "..oRrRrWrRo.....",
        "..orRrWRrRo.....",
        "..oRrWrRrRo.....",
        "...oWRrRro......",
        "..oWWoooo.......",
        ".oWWo...........",
        ".ooo............",
    ]), pal(BONE, {"o": "3A1A12", "R": "8E3B2A", "r": "B85A3A"}))


# Rival tribes: their own totem art (a pale bone-painted post with a scowl) and the route and trial glyphs.
RIVAL = {"o": "2A1A10", "k": "4A2E18", "w": "D9CCB0", "W": "EDE3C8", "x": "A8916A", "r": "B8452E", "R": "7A2A1E",
         "p": "5A2133", "e": "FFD07A"}


def rival_totem():
    return grid([
        "kwwwwwwwwwwwwwwk",
        "kWWWWWWWWWWWWWxk",
        "kwrrrrwwwwrrrrxk",
        "kwwrrrrwwrrrrwxk",
        "kwoeeowwwwoeeoxk",
        "kwooowwxxwwooowk",
        "kwwwwwwxxwwwwwxk",
        "kwwwwwxwwxwwwwxk",
        "koooooooooooooxk",
        "kopWpWpWpWpWpoxk",
        "kopppppppppppoxk",
        "koWpWpWpWpWpWoxk",
        "kwoooooooooooowk",
        "kwrRrRrRrRrRrRxk",
        "kwwwwwwwwwwwwwxk",
        "kxxxxxxxxxxxxxxk",
    ], RIVAL)


def rival_totem_top():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            c = RIVAL["k"] if x in (0, 15) or y in (0, 15) else RIVAL["r"] if 2.5 < d < 4 else RIVAL["w"] if int(d) % 2 else RIVAL["x"]
            img.putpixel((x, y), hexc(c))
    return img


def rival_totem_item():
    return grid(pad([
        "................",
        "....kkkkkkkk....",
        "....kwwwwwwk....",
        "....krrwwrrk....",
        "....keowwoek....",
        "....kwwxxwwk....",
        "....kopWpWok....",
        "....kpppppok....",
        "....kWpWpWok....",
        "....kwwwwwwk....",
        "....krRrRrRk....",
        "....kwwwwwwk....",
        "....kwwwwwwk....",
        "...kkkkkkkkkk...",
        "...kkkkkkkkkk...",
    ]), RIVAL)


GLYPH_EXTRA = {"e": "FFD07A", "h": "F08A80", "H": "E5646B", "n": "C2283A", "r": "B8452E", "p": "5A2133", "R": "8E3B2A"}

TRIBE_GLYPHS = {
    "rival_friendly": pad([  # an open hand, palm out
        ".....oo.oo......", "....ogwogwo.....", "..oo.ow.ow.oo...", ".ogwoow.ow.ogwo.", ".owwoowwowwowwo.",
        ".owwwwwwwwwwwwo.", "..owwwwwwwwwwWo.", "oo.owwwwwwwwWo..", "owwowwwwwwwWo...", ".owwwwwwwwWWo...",
        "..owwwwwwWWo....", "...owwwWWWo.....", "....ooooooo....."]),
    "rival_wary": pad([  # a narrowed eye
        "................", "................", "................", "....oooooooo....", "..ooyyyyyyyyoo..",
        ".oyyyyoooyyyyyo.", "oyyyyoSSSoyyyyyo", ".oyyyyoooyyyyyo.", "..ooyyyyyyyyoo..", "....oooooooo....",
        "................", "....o..o..o.....", ]),
    "rival_hostile": pad([  # crossed spears
        "ww............ww", "wWo..........oWw", ".oWo........oWo.", "..obo......obo..", "...obo....obo...",
        "....obo..obo....", ".....oboobo.....", "......obbo......", "......obbo......", ".....oboobo.....",
        "....obo..obo....", "...obo....obo...", "..obo......obo..", ".obo........obo.", "obo..........obo",
        "oo............oo"]),
    "route_raid": pad([  # a burning torch
        "......o.o.......", ".....onho.o.....", "....onhhHnho....", "....nhyyhHno....", "....nhyeyhno....",
        ".....nhyyhn.....", "......oHHo......", "......obbo......", "......obBo......", "......obBo......",
        "......obBo......", "......obBo......", "......obBo......", "......oBBo......", "......oooo......"]),
    "route_trade": pad([  # two arrows passing a bundle
        "..........oo....", "..........oyo...", ".ooooooooooyyo..", ".oyyyyyyyyyyyyo.", ".ooooooooooyyo..",
        "..........oyo...", "....oooooooo....", "...obbbbbbbbo...", "...obBbbbbBbo...", "...obbbbbbbbo...",
        "....oooooooo....", "...oo...........", "..ogo...........", ".oggooooooooooo.", "oggggggggggggggo",
        ".oggooooooooooo.", "..ogo...........", "...oo..........."][:16]),
    "route_trials": pad([  # a claw mark under a feather: earned respect
        ".......oo.......", "......oWWo......", ".....oWwWWo.....", ".....oWwyWo.....", ".....oWwWWo.....",
        "......oWWo......", ".......oo.......", "..o....o....o...", ".oyo..oyo..oyo..", ".oyo..oyo..oyo..",
        "..oyo..oyo..oyo.", "..oyo..oyo..oyo.", "...oyo..oyo..oyo", "...oo...oo...oo."]),
    "trial_food": pad([  # a berry and a drumstick
        "................", "...oo...........", "..oGgo.....ooo..", ".oooGoo...owWo..", "ornnnnno..oWo...",
        "ornhnnno.oRro...", "onnnnnno.oRrRo..", ".onnnno.oRrRro..", "..oooo..oRrRro..", "........oRrRo...",
        ".........oooo..."]),
    "trial_alpha": pad([  # a big horned skull: the alpha threatening the camp
        "oo............oo", "owo..........owo", ".owo........owo.", "..owoooooooowo..", "...owwwwwwwwo...",
        "..owwwwwwwwwwo..", "..owooowwooowo..", "..owoeowwoeowo..", "..owooowwooowo..", "..owwwwooowwwo...",
        "...owwwwwwwwo...", "....owowowowo...", ".....ooooooo...."]),
    "trial_bluff": pad([  # standing firm: a shield against a charge
        "..........oo....", "...oooo..oHHo...", "..obbbbo.oHHo...", ".obwwwbBo.oo....", ".obwWWwBo.oo....",
        ".obwWWwBo.oo....", ".obbwwbBo.oo....", "..obbbBo........", "...obBo....oo...", "....oo....oHHo..",
        "...........oo..."]),
    "rival_won": pad([  # the rival's totem with a green tick
        "....oooooo......", "....owwwwo......", "....oroorо......".replace("о", "o"), "....owwwwo......",
        "....opWpWo......", "....owwwwo......", "....orrrro...oo.", "....owwwwo..ogo.", "....owwwwo.ogo..",
        "...oooooooogo...", "...o.oggoogo....", "......ogggo.....", ".......ogo......", "........o......."]),
}


# UI sprites (9x9 icons, 16x16 glyphs) -------------------------------------------------------------------------------
UI = {"o": "0B1316", "w": "EDE3C8", "W": "B8A784", "b": "B08452", "B": "7A5430", "y": "E9C46A", "Y": "B08030",
      "s": "A0A0A0", "S": "646468", "r": "D76248", "R": "963828", "u": "70AAE8", "U": "3C6EB4", "g": "7BD389",
      "G": "3C8C50", "c": "5CE1CF", "C": "288C82"}

ICONS = {
    "role_gatherer": ["..ooooo..", ".o.....o.", "ooooooooo", "oyYyYyYyo", "oYyYyYyYo", "oyYyYyYyo",
                      ".oYyYyYo.", "..ooooo..", "........."],
    "role_builder": [".ooooo...", "osssSSo..", "osssSSo..", ".ooboo...", "...obo...", "...obo...", "...oBo...",
                     "...oBo...", "...ooo..."],
    "role_hunter": ["......oo.", ".....owwo", "....owWo.", "...obBo..", "..obBo...", ".obBo....", "obBo.....",
                    "oBo......", ".o......."],
    "role_guard": [".ooooooo.", "obbbbbBBo", "obwwwwbBo", "obwWWwbBo", "obbwwbbBo", ".obbbbBo.", "..obbBo..",
                   "...oBo...", "....o...."],
    "role_trader": ["oo.......", "obo..ooo.", ".obooyYyo", "..obyYyYo", "...oyYyYo", "...oYyYyo", "....oooo.",
                    ".........", "........."],
    "role_idle": [".........", "..ooooo..", ".oWWWWWo.", ".oWwwwWo.", ".oWwwwWo.", ".oWWWWWo.", "..ooooo..",
                  ".........", "........."],
    "food": ["...oo....", "..oGgo...", ".oooGoo..", "orrrrrRo.", "orwrrrRo.", "orrrrrRo.", "oRrrrRRo.",
             ".oRRRRo..", "..oooo..."],
}

GLYPHS = {
    "order_work": [
        "................", "..oooooo........", ".osssssSo.......", ".osssssSo.......", "..oooobo........",
        ".....obo..oo....", ".....obo.oyyo...", ".....obo.oyYo...", ".....obo..oo....", ".....obo..oo....",
        ".....oBo.oGGo...", ".....oBo.oGgo...", ".....oBo..oo....", ".....ooo........", "................",
        "................"],
    "order_rally": [
        ".......oo.......", "......owwo......", ".....owwwWo.....", "....owwwwWWo....", "...ooooWWoooo...",
        "......oWWo......", "......oWWo......", "..oo..oWWo..oo..", ".owwo.oWWo.owwo.", "owwWWooWWoowwWWo",
        ".oWWo.oWWo.oWWo.", "..oo..oWWo..oo..", "......oWWo......", "......oooo......", "................",
        "................"],
    "order_defend": [
        ".oooooooooooooo.", "obbbbbbbbbbbbBBo", "obbbwwwwwwwwbBBo", "obbwwWWWWWWwwbBo", "obbwWWccccWWwbBo",
        "obbwWccCCccWwbBo", "obbwWcCCCCcWwbBo", ".obbwWccccWwbBo.", ".obbwWWWWWWwbBo.", "..obbwwwwwwbBo..",
        "..obbbbbbbbbBo..", "...obbbbbbBBo...", "....obbbbBBo....", ".....obbBBo.....", "......oBBo......",
        ".......oo......."],
}


# Hut blueprints (data/primordia/blueprints) -------------------------------------------------------------------------
# Rows go front (north, the doorway) to back; layers bottom to top. Spruce logs and oak planks by default; builders
# take any log or plank of the same tag.
BLUEPRINTS = {
    "den": {
        "name": "Den",
        "palette": {"L": "minecraft:spruce_log[axis=y]", "P": "minecraft:oak_planks",
                    "S": "minecraft:oak_slab[type=bottom]", "H": "minecraft:hay_block[axis=y]", ".": "minecraft:air"},
        "layers": [
            ["LP.PL", "P...P", "P...P", "P...P", "LPPPL"],
            ["LP.PL", "P...P", "P....", "P...P", "LPPPL"],
            ["LPPPL", "P...P", "P...P", "P...P", "LPPPL"],
            ["SSSSS", "SHHHS", "SHHHS", "SHHHS", "SSSSS"],
        ],
    },
    "larder": {
        "name": "Larder",
        "palette": {"L": "minecraft:spruce_log[axis=y]", "P": "minecraft:oak_planks", "C": "minecraft:cobblestone",
                    "B": "minecraft:barrel[facing=up]", "H": "minecraft:hay_block[axis=y]",
                    "S": "minecraft:oak_slab[type=bottom]", ".": "minecraft:air"},
        "layers": [
            ["C...C", "C.H.C", "CB..C", "CBBBC", "CCCCC"],
            ["L...L", "P...P", "P...P", "P...P", "LPPPL"],
            ["L...L", ".....", ".....", ".....", "LPPPL"],
            ["SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS"],
        ],
    },
    "watch_post": {
        "name": "Watch Post",
        "palette": {"L": "minecraft:spruce_log[axis=y]", "P": "minecraft:oak_planks",
                    "A": "minecraft:ladder[facing=north]", "F": "minecraft:oak_fence[north=true,south=true]",
                    "E": "minecraft:oak_fence[east=true,west=true]", "S": "minecraft:oak_slab[type=bottom]",
                    "T": "minecraft:torch", ".": "minecraft:air"},
        "layers": [
            ["LAL", ".P.", "L.L"],
            ["LAL", ".P.", "L.L"],
            ["LAL", ".P.", "L.L"],
            ["LAL", ".P.", "L.L"],
            ["L.L", "PPP", "LPL"],
            ["L.L", "F.F", "LEL"],
            ["T.T", "SSS", "SSS"],
        ],
    },
}


def main():
    blocks = {
        "totem_side": totem_side(), "totem_top": totem_top(), "totem_foot": totem_foot(), "totem_bark": totem_bark(),
        "totem_band": totem_band(), "totem_face": totem_face(), "totem_paint": totem_paint(),
        "totem_eyes": totem_eyes(), "totem_eyes_raid": totem_eyes(True), "totem_feathers": totem_feathers(False),
        "totem_feathers_painted": totem_feathers(True), "totem_tusk": totem_tusk(),
    }
    for n in range(1, 5):
        blocks["totem_marks_%d" % n] = totem_marks(n)
    for name, img in blocks.items():
        save_png(img, "textures", "block", name + ".png")

    models = {
        "totem_lower": lower_model(False, 0),
        "totem_lower_carved": lower_model(True, 0),
        "totem_upper": upper_model(False),
        "totem_upper_carved": upper_model(True),
        "totem_upper_carved_raid": upper_model(True, raid=True),
    }
    for n in range(1, 5):
        models["totem_lower_carved_marks_%d" % n] = lower_model(True, n)
    for name, m in models.items():
        save_json(m, ASSETS, "models", "block", name + ".json")

    items = {"totem": totem_item(), "tribe_basket": tribe_basket(), "tribe_mallet": tribe_mallet(),
             "tribe_spear": tribe_spear(), "tribe_shield": tribe_shield(), "tribe_pack": tribe_pack(),
             "tribe_fishing_spear": tribe_fishing_spear(), "tribe_healer_staff": tribe_healer_staff(),
             "gift_bundle": gift_bundle(), "berry_cake": berry_cake(), "smoked_meat": smoked_meat(),
             "rival_totem": rival_totem_item(), "tribe_beads": tribe_beads()}
    for name, img in items.items():
        save_png(img, "textures", "item", name + ".png")
    save_json({"parent": "minecraft:item/generated", "textures": {"layer0": "primordia:item/totem"}},
              ASSETS, "models", "item", "totem.json")
    for name in ("tribe_basket", "tribe_shield", "tribe_pack", "gift_bundle", "berry_cake", "smoked_meat",
                 "rival_totem"):
        save_json({"parent": "minecraft:item/generated", "textures": {"layer0": "primordia:item/" + name}},
                  ASSETS, "models", "item", name + ".json")
    for name in ("tribe_mallet", "tribe_spear", "tribe_fishing_spear", "tribe_healer_staff"):
        save_json({"parent": "minecraft:item/handheld", "textures": {"layer0": "primordia:item/" + name}},
                  ASSETS, "models", "item", name + ".json")
    save_json(collar_model(), ASSETS, "models", "item", "tribe_collar.json")
    save_json(mantle_model(), ASSETS, "models", "item", "chief_mantle.json")

    for name, rows in ICONS.items():
        save_png(grid(rows, UI, 9), "textures", "gui", "sprites", "tidepool", "icon_" + name + ".png")
    for name, rows in GLYPHS.items():
        save_png(grid(rows, UI), "textures", "gui", "sprites", "tidepool", name + ".png")

    save_png(rival_totem(), "textures", "block", "rival_totem.png")
    save_png(rival_totem_top(), "textures", "block", "rival_totem_top.png")
    for name, rows in TRIBE_GLYPHS.items():
        save_png(grid(rows, dict(UI, **GLYPH_EXTRA)), "textures", "gui", "sprites", "tribe", name + ".png")

    for name, bp in BLUEPRINTS.items():
        save_json(bp, RES, "data", "primordia", "blueprints", name + ".json")


if __name__ == "__main__":
    main()
