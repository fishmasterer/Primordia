"""Writes Primordia's block and item textures: the Nest (woven bowl, down lining, a clutch egg), the Fossil block and
every item icon. Each texture is a hand-placed 16x16 pixel grid, painted to vanilla conventions and the art style
guide: light from the top-left, 3 to 5 hue-shifted shades per material, a dark outline in the material's own hue
(never black), no per-pixel noise on items, and alpha only 0 or 255.

Usage: python3 tools/art/make_blocks_items.py   (from the repository root)
"""
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets",
                    "primordia", "textures")


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


def grid(rows, palette):
    """Paints a 16x16 image from 16 strings of 16 palette keys; '.' is clear."""
    assert len(rows) == 16, len(rows)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), hexc(palette[ch]))
    return img


def save(img, kind, name):
    path = os.path.join(ROOT, kind, name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


# Shared materials -----------------------------------------------------------------------------------------------
BONE = {"o": "5E4B33", "s": "A8916A", "m": "D2C09A", "l": "EDE3C8", "h": "FBF6E6", "k": "3B2E22"}
TEAL = {"t": "1B7F73", "T": "5CE1CF", "u": "B4F5EC", "v": "124E48"}
SAND = {"g": "B8913F", "G": "E9C46A", "y": "F4DC9C", "n": "7A5A22"}


def pal(*maps, **extra):
    out = {}
    for m in maps:
        out.update(m)
    out.update(extra)
    return out


# Items ----------------------------------------------------------------------------------------------------------
def bone_whistle():
    # A hollow bone, carved with three finger holes and a whistle notch, hung on a teal cord. Held like a tool.
    return grid([
        "...........ooo..",
        "..........ohhlo.",
        "..........olkmso",
        ".........olmmso.",
        "........olmmso..",
        ".......olkmso...",
        "......olmmso....",
        ".....olkmso.....",
        "....olmmso......",
        "...olkmso.......",
        "..olmmso........",
        ".olmmso.........",
        "ollmso..........",
        "ommso...........",
        "vooo............",
        "tv..............",
    ], pal(BONE, TEAL))


def building_plans():
    # A scroll of plans: rolled ends, a teal-ink drawing of a domed hut on a nest mound with its measure line.
    return grid([
        "................",
        ".oooooooooooooo.",
        "oLLLLLLLLLLLLLLo",
        "oqRRRRRRRRRRRRqo",
        ".opPPPPPPPPPPqo.",
        ".opPPPiiiPPPPqo.",
        ".opPPiIIIiPPPqo.",
        ".opPiIPPPIiPPqo.",
        ".opPiIPiPIiPPqo.",
        ".opiiiiiiiiiPqo.",
        ".opPPPPPPPPPPqo.",
        ".opIPIPIPIPIPqo.",
        ".opppppppppppqo.",
        "oLLLLLLLLLLLLLLo",
        "oqRRRRRRRRRRRRqo",
        ".oooooooooooooo.",
    ], {"o": "6B4A2B", "L": "F7F0DA", "R": "A68A5C", "q": "CDBB8E", "p": "E2D4AE", "P": "EFE5C8",
        "i": "2E6F73", "I": "4FA9A3"})


def drift_meat():
    # Three morsels of meat drifting in water, one trailing a bubble.
    return grid([
        "...........bb...",
        "..........bBub..",
        "..........bub...",
        "...........b....",
        "....ooooo.......",
        "...ohllmmo..ooo.",
        "..ohlmmfmso.olso",
        "..olmmfmmso.omso",
        "..ommfmmsso..oo.",
        "..omfmmssso.....",
        "...ossssso......",
        "....ooooo..ooo..",
        "..........olmso.",
        "...oo.....omsso.",
        "..olso.....ooo..",
        "...oo...........",
    ], {"o": "5A1F25", "s": "9E3440", "m": "C8505A", "l": "E07C7A", "h": "F2B0A4", "f": "F0DCC8",
        "b": "6FB7C4", "B": "FFFFFF", "u": "CDEFF4"})


def drift_plant():
    # A curl of kelp frond with two loose algae pellets and a bubble.
    return grid([
        "............bb..",
        "...........bBub.",
        "...ooo.....bub..",
        "..ohlso.....b...",
        "..olmmo.........",
        "...ommso........",
        "....omso..oooo..",
        ".....omsooohlso.",
        ".....omsslmmso..",
        "....oomssmmsso..",
        "...ohlmmssooo...",
        "...olmmsso......",
        "....ommso...ooo.",
        ".....ooo...olmso",
        "...........omsso",
        "............ooo.",
    ], {"o": "1F4A2A", "s": "2F7A3E", "m": "4FA352", "l": "7CC86A", "h": "B5E58C",
        "b": "6FB7C4", "B": "FFFFFF", "u": "CDEFF4"})


def giant_bone():
    """A giant's knuckle, bound with a red cord: the end of a bone too big for the picture."""
    return grid([
        "................", ".....oo...ooo...", "....ohlo.ohhlo..", "....olllollllmo.",
        "....olllllllmso.", "....omllllllmo..", ".....omlllllmoo.", "....RRmllllllmso",
        "...RrrRmlllllmso", "..oRrrrRmmmmsoo.", ".ohlRrrrRsooo...", "ohllmRrrR.......",
        "ollmmsRRo.......", "olmmso..........", ".osso...........", "..oo............"],
        pal(BONE, R="973325", r="DB6A44"))


def genetic_sample():
    # A corked glass vial of glowing DNA fluid with a twist of helix inside.
    return grid([
        "......oooo......",
        ".....oCCcco.....",
        ".....occccco....",
        "....gggggggg....",
        ".....gGWwwg.....",
        ".....gGw..g.....",
        ".....gGuTug.....",
        ".....gTuTTg.....",
        ".....gTTuTg.....",
        ".....gTuTtg.....",
        ".....guTTtg.....",
        ".....gTuTtg.....",
        ".....gTTutg.....",
        ".....gtTttg.....",
        "......gttg......",
        ".......gg.......",
    ], pal(TEAL, {"o": "4A3320", "c": "9C7046", "C": "C49A64", "g": "2F4A52", "G": "D8F3F5",
                  "W": "FFFFFF", "w": "9CC9CF"}))


def species_card():
    # A gilt-cornered field card with a creature's silhouette on a sea-glass panel.
    return grid([
        "..oooooooooooo..",
        ".oGGkkkkkkkkGGo.",
        ".oGfffffffffFGo.",
        ".okfpppppppppko.",
        ".okfpppppppPpko.",
        ".okfpppppTTppko.",
        ".okfpTppTTuTpko.",
        ".okfppTTTTTTpko.",
        ".okfppTTTTTppko.",
        ".okfppTpppTppko.",
        ".okfpppppppppko.",
        ".okfllllllllfko.",
        ".okfffffffffFko.",
        ".oGFddFddddFGGo.",
        ".oGGkkkkkkkkGGo.",
        "..oooooooooooo..",
    ], pal(TEAL, {"o": "0B1316", "k": "26393F", "G": "E9C46A", "F": "B8913F", "f": "3E5C61",
                  "p": "1B2A30", "P": "3E5C61", "l": "5CE1CF", "d": "F1EBDD"}))


def journal():
    # A creature journal: tooled leather, an ammonite-spiral emblem, a sand clasp strap and a ribbon marker.
    return grid([
        "...ooooooooooo..",
        "..ohhlllllllllo.",
        "..olmmmmmmmmmsCo",
        "..olmmmmmmmmmsCo",
        "..olmmmTTTmmmsCo",
        "..olmmTmmmTmmsCo",
        "..olmmTmTTmTmsCo",
        "..olmmTmTmmTmsGo",
        "..olmmmTmmTmGGgo",
        "..olmmmmTTmmmsCo",
        "..olmmmmmmmmmsCo",
        "..olmmmmmmmmmsCo",
        "..olssssssssscCo",
        "..oosssssssscCo.",
        "...ooooooooooo..",
        ".....rr.........",
    ], pal({"o": "3A2618", "s": "6B4429", "m": "8C5A33", "l": "B07642", "h": "CF965A", "C": "EDE3C8",
            "c": "CDBB91", "G": "E9C46A", "g": "B8913F", "T": "5CE1CF", "r": "B33A3A"}))


# Blocks ---------------------------------------------------------------------------------------------------------
STONE = ["5E5E64", "74747A", "86868B", "9A9A9E", "AEAEB0"]


def stone_base(seed):
    """A vanilla-like stone face: soft clustered patches, not per-pixel noise. Tiles on every side."""
    rnd = random.Random(seed)
    v = [[2] * 16 for _ in range(16)]
    for _ in range(22):
        cx, cy, val = rnd.randrange(16), rnd.randrange(16), rnd.choice([1, 1, 3, 3, 3, 4, 0])
        w, h = rnd.choice([(2, 1), (3, 1), (3, 2), (2, 2), (4, 1)])
        for dy in range(h):
            for dx in range(w):
                v[(cy + dy) % 16][(cx + dx) % 16] = val
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), hexc(STONE[v[y][x]]))
    return img


def fossil():
    # A spiral shell fossil set in stone, with a loose vertebra in the corner. Bone ramp, shadowed toward the
    # bottom-right where the rock overhangs it.
    base = stone_base(7)
    over = grid([
        "................",
        "...........oo...",
        "..........ommo..",
        "...........oo...",
        "....oooooo......",
        "...ollllmmo.....",
        "..olmoooomso....",
        "..olohlmsomso...",
        ".olmolosomomso..",
        ".olmolmoomomso..",
        ".olmoommsoomso..",
        "..olmoooooomso..",
        "..ommmssssmso...",
        "...ossssssso....",
        "....oooooo......",
        "................",
    ], {"o": "4E4234", "s": "A8916A", "m": "CDBB91", "l": "E6DABB", "h": "FBF6E6"})
    base.alpha_composite(over)
    return base


TWIG = {"d": "3E2A1A", "D": "5A3E26", "w": "7A5634", "W": "9E7444", "s": "B08F48", "S": "D9B866",
        "c": "E8DCC0", "C": "F6EEDC", "e": "C9B994", "m": "6E8F4A"}


def nest_side():
    # Woven twigs, like a basket: courses two pixels tall (lit top row, shaded bottom row) with a dark seam under
    # each, bound every eight pixels by a vertical straw stitch. Each course's stitches sit four pixels along from
    # the last, so the walls read as a weave at any height. Tiles in both directions.
    rows = []
    for course in range(16 // 3 + 1):
        shift = (course * 4) % 8
        top, mid, seam = [], [], []
        for x in range(16):
            stitch = (x - shift) % 8 == 0
            knot = (x - shift) % 8 == 4 and course % 2 == 0
            top.append("S" if stitch else "W" if not knot else "w")
            mid.append("s" if stitch else "w")
            seam.append("s" if stitch else "D" if (x + course) % 5 else "d")
        rows += ["".join(top), "".join(mid), "".join(seam)]
    return grid(rows[:16], TWIG)


def nest_rim():
    # Top of the bowl wall, as an atlas: rows 0-2 hold the strip for the north and south walls (twigs running
    # east-west), columns 13-15 the strip for the east and west walls (running north-south). Lit on the inner
    # (bowl-side) edge's top, darkest on the outer edge, with straw ends every few pixels.
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    lane = ["W", "w", "D"]
    for x in range(16):
        for y in range(3):
            ch = lane[y]
            if y == 0 and x % 5 == 2:
                ch = "S"
            if y == 1 and x % 7 == 4:
                ch = "W"
            img.putpixel((x, y), hexc(TWIG[ch]))
    for y in range(3, 16):
        for x in range(13, 16):
            ch = lane[15 - x]
            if x == 15 and y % 5 == 1:
                ch = "S"
            if x == 14 and y % 7 == 3:
                ch = "W"
            img.putpixel((x, y), hexc(TWIG[ch]))
    for y in range(3, 16):
        for x in range(13):
            img.putpixel((x, y), hexc(TWIG["w"]))
    return img


def nest_lining():
    # Soft down pressed into the bowl floor: one cream tone with a few lighter feathers and two sprigs of moss.
    return grid([
        "cccccccccccccccc",
        "cccccccccccccccc",
        "cccccccccccccccc",
        "cccccCCccccccccc",
        "cccccCCCcccccccc",
        "cccccccccccccccc",
        "cccmccccccecccCc",
        "ccmmccccccccccCC",
        "cccccccccccccccc",
        "ccccccccCCcccccc",
        "cccccccccCCccccc",
        "cecccccccccccmcc",
        "ccccccCccccccmmc",
        "cccccccccccccccc",
        "cccccccccccccccc",
        "cccccccccccccccc",
    ], TWIG)


def nest_bottom():
    # Packed mud and twig ends under the nest.
    return grid([
        "dDdDDddDdddDDdDd",
        "DddmmDdddDdmmddD",
        "ddDmDDdDDddmDdDd",
        "DdddddDwwDdddddD",
        "ddmmDdddDDdmmDdd",
        "dDmDDdmdddDmDDdD",
        "DddddDmmDdddddDd",
        "ddDwwdddddDwwddd",
        "DdddDDdmmdddDDdD",
        "dmmdddDmDDdmmddd",
        "dmDDddddddDmDDdD",
        "DddddwwDdddddwwd",
        "ddDDdddddDDdddDd",
        "DdmmdDDdmmdDDddD",
        "dDmDDddDmDDddDdd",
        "ddddDdddddDdddDd",
    ], {"d": "3A281A", "D": "4E3622", "m": "2E2016", "w": "6E4E2E"})


def nest_egg():
    # Egg atlas, mapped by explicit UVs in the model: the 4x4 side face at (0,0), lit at the top and shaded at the
    # bottom with one muted speckle; the 4x4 top at (4,0); the tip's 2x1 side at (8,0) and 2x2 top at (8,1).
    img = grid([
        "yyyyyyTyyy......",
        "yTyyyyyyyy......",
        "GGGGyTyyyy......",
        "ggGgyyyy........",
    ] + ["." * 16] * 12, {"y": "F6EBCF", "G": "E6D3A6", "g": "C4AE7E", "T": "4FA79B"})
    return img


def shell_meat():
    # A pale, plump morsel in the lower half of its shell.
    return grid([
        "................",
        "................",
        "................",
        "................",
        "......oooo......",
        "....oowhhwoo....",
        "...owhhwwwmmo...",
        "..owhwwwwmmmdo..",
        ".kowwwmwwwmddok.",
        ".kskowmmmmdoksk.",
        ".ksrskooookssrk.",
        "..krsrssrssrsk..",
        "...krsrsrsrsk...",
        "....kkrsrskk....",
        "......kkkk......",
        "................",
    ], {"o": "8A4A3C", "w": "F0BFA6", "h": "FFE6D6", "m": "DC9A82", "d": "B9705C", "k": "6B4A44", "s": "F0DCC8", "r": "C79C94"})


def grubs():
    # Three fat pale grubs, curled over one another.
    return grid([
        "................",
        "................",
        "......kkkk......",
        ".....kwhhwk.....",
        "....kwhwmwwk....",
        "....kwmkkmwk....",
        "....kbk..kwmk...",
        ".kkkkkkkkkkmk...",
        "kwhhwk.kwhhwkk..",
        "whwmwwkwhwmwwwk.",
        "wmkkmwkwmkkkmwk.",
        "bk..kwmkbk..kwmk",
        "k....kmk.k..kmk.",
        "......k......k..",
        "................",
        "................",
    ], {"k": "6E4A32", "w": "EBD9B0", "h": "FFF4D6", "m": "CFAF7C", "b": "A8582E"})


def grub():
    # The skin of one, for the block: pale rings.
    return grid(["wwmwwwmwwwmwwwmw", "whmwhwmwhwmwhwmw", "wwmwwwmwwwmwwwmw", "mwmmwmmmwmmmwmmm"] * 4, {"w": "EBD9B0", "h": "FFF4D6", "m": "CFAF7C"})


def main():
    items = {
        "shell_meat": shell_meat, "grubs": grubs,
        "bone_whistle": bone_whistle, "giant_bone": giant_bone, "building_plans": building_plans, "drift_meat": drift_meat,
        "drift_plant": drift_plant, "genetic_sample": genetic_sample,
        "species_card": species_card, "journal": journal,
    }
    for name, fn in items.items():
        save(fn(), "item", name)
    blocks = {
        "grub": grub, "fossil": fossil, "nest_side": nest_side, "nest_rim": nest_rim, "nest_lining": nest_lining,
        "nest_bottom": nest_bottom, "nest_egg": nest_egg,
    }
    for name, fn in blocks.items():
        save(fn(), "block", name)


if __name__ == "__main__":
    main()
