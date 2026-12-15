"""Writes the hand-built Tidepool part models: Bedrock geometry plus grey texture, colour mask and glow.

Usage: python3 tools/art/make_parts.py   (from the repository root)

Each part is a short list of cubes in pixels, then a paint pass that follows the art style guide:
five grey levels only (240 highlight, 190 light, 140 mid, 95 shadow, 55 deep), light from above,
tops light, bottoms shadow, three bands on tall sides, no noise. Fixed colours (eye whites, pupils,
teeth, mouth interior) are painted in and masked black. Everything else is masked red (base),
green (accent) or blue (detail), and the game turns grey into a hue-shifted ramp of the player's colour.

Conventions (shared with dev.primordia.core.look.GeoModel):
- Model faces north (-Z), up is +Y, +X is outward for side parts (the rig mirrors them).
- Cube origin is the min corner, sizes are whole pixels, every cube uses box UV:
  up (u+d, v), down (u+d+w, v), east (u, v+d), north (u+d, v+d), west (u+d+w, v+d), south (u+2d+w, v+d).
- Inside a face, row 0 is the top. North: column 0 at +X. South: column 0 at -X. East: column 0 at the back.
  West: column 0 at the front. Up: column 0 at +X, last row at the front. Down: column 0 at +X, row 0 at the front.
"""
import json
import os
from PIL import Image

HI, LIGHT, MID, SHADOW, DEEP = 240, 190, 140, 95, 55
BASE, ACCENT, DETAIL, FIXED = (255, 0, 0), (0, 255, 0), (0, 0, 255), (0, 0, 0)
SCLERA, PUPIL = (0xF2, 0xEE, 0xE3), (0x1E, 0x1B, 0x26)
TOOTH = (0xED, 0xE3, 0xC8)
MOUTH, MOUTH_DEEP = (0x8E, 0x3B, 0x4A), (0x5A, 0x21, 0x33)

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "primordia", "parts")


class Sheet:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.tex = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        self.mask = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        self.glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))

    def grey(self, x, y, g, channel=BASE):
        self.tex.putpixel((x, y), (g, g, g, 255))
        self.mask.putpixel((x, y), channel + (255,))

    def fixed(self, x, y, rgb):
        self.tex.putpixel((x, y), rgb + (255,))
        self.mask.putpixel((x, y), FIXED + (255,))

    def clear(self, x, y):
        self.tex.putpixel((x, y), (0, 0, 0, 0))
        self.mask.putpixel((x, y), (0, 0, 0, 0))

    def save(self, folder, glow=False):
        os.makedirs(folder, exist_ok=True)
        self.tex.save(os.path.join(folder, "texture.png"))
        self.mask.save(os.path.join(folder, "mask.png"))
        if glow:
            self.glow.save(os.path.join(folder, "glow.png"))


def faces(u, v, w, h, d):
    """Box UV rectangles: name -> (x0, y0, width, height)."""
    return {
        "up": (u + d, v, w, d), "down": (u + d + w, v, w, d),
        "east": (u, v + d, d, h), "north": (u + d, v + d, w, h),
        "west": (u + d + w, v + d, d, h), "south": (u + 2 * d + w, v + d, w, h),
    }


def side_band(row, rows):
    """Three bands down a side face: light top row, mid body, shadow bottom row (short faces get fewer)."""
    if rows <= 1:
        return MID
    if row == 0:
        return LIGHT
    if row == rows - 1 and rows >= 3:
        return SHADOW
    return MID


def paint_cube(sheet, u, v, w, h, d, channel=BASE, top_edge=True, override=None):
    """Default shading for one cube; override(face, x, y, fw, fh) may return a callable(sheet, px, py) or None."""
    for name, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
        for y in range(fh):
            for x in range(fw):
                px, py = x0 + x, y0 + y
                if override:
                    o = override(name, x, y, fw, fh)
                    if o is not None:
                        o(sheet, px, py)
                        continue
                if name == "up":
                    # The north edge of a top face carries the 1 px highlight line.
                    g = HI if (top_edge and y == fh - 1 and fh > 1) else LIGHT
                elif name == "down":
                    g = SHADOW
                else:
                    g = side_band(y, fh)
                sheet.grey(px, py, g, channel)


def cube(origin, size, uv, inflate=0.0):
    c = {"origin": origin, "size": size, "uv": uv}
    if inflate:
        c["inflate"] = inflate
    return c


def geo(name, tw, th, bones):
    return {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {"identifier": "geometry.primordia." + name, "texture_width": tw, "texture_height": th,
                            "visible_bounds_width": 2, "visible_bounds_height": 2, "visible_bounds_offset": [0, 0, 0]},
            "bones": bones,
        }],
    }


def write_geo(folder, data):
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, "geo.json"), "w") as f:
        json.dump(data, f, indent=1)
        f.write("\n")


# ---------------------------------------------------------------- eyes_basic
# One 4x5x2 eye cube, 1 px proud of the head. Its box UV block is 12x7 px; the sheet holds 5 expression
# frames across (open, half, closed, happy, angry) and 3 pupil rows down (round, bar for grazers, slit for
# hunters). Frame f, row r = the block shifted by (12 f, 7 r). Only the lid line and pupil move.
EYE_W, EYE_H, EYE_D = 4, 5, 2
BLOCK_W, BLOCK_H = 2 * EYE_D + 2 * EYE_W, EYE_D + EYE_H

W, S, I, i, P, H, L, K = "W", "S", "I", "i", "P", "H", "L", "K"  # sclera, skin, iris light, iris dark, pupil, catchlight, lid, lash
# Front faces are drawn as seen from the front of the creature's right eye; column 0 is the outer side.
PUPILS = {
    "round": ["LLLL", "WHIW", "IPPI", "IPPI", "WiiW"],
    "bar":   ["LLLL", "WHIW", "IIII", "PPPP", "WiiW"],
    "slit":  ["LLLL", "WHPW", "IIPI", "IIPI", "WiPW"],
}


def eye_frame(base, frame):
    rows = [list(r) for r in base]
    if frame == "half":
        rows[1] = list("LLLL")
    elif frame == "closed":
        rows = [list("SSSS"), list("SSSS"), list("SSSS"), list("KKKK"), list("SSSS")]
    elif frame == "happy":
        rows = [list("SSSS"), list("SSSS"), list("SKKS"), list("KSSK"), list("SSSS")]
    elif frame == "angry":
        # Lid slants down toward the nose (column 3 is the inner side).
        rows[1][2] = "L"
        rows[1][3] = "L"
        rows[2][3] = "L"
    return rows


def paint_eye_face(sheet, x0, y0, rows):
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            px, py = x0 + x, y0 + y
            if c == "W":
                sheet.fixed(px, py, SCLERA)
            elif c == "P":
                sheet.fixed(px, py, PUPIL)
            elif c == "H":
                sheet.fixed(px, py, (HI, HI, HI))
            elif c == "I":
                sheet.grey(px, py, LIGHT, DETAIL)
            elif c == "i":
                sheet.grey(px, py, SHADOW, DETAIL)
            elif c == "L":
                sheet.grey(px, py, SHADOW, BASE)
            elif c == "K":
                sheet.grey(px, py, DEEP, BASE)
            else:  # skin (closed lid)
                sheet.grey(px, py, MID, BASE)


def eyes_basic():
    sheet = Sheet(64, 32)
    for r, pupil in enumerate(["round", "bar", "slit"]):
        for f, frame in enumerate(["open", "half", "closed", "happy", "angry"]):
            u, v = f * BLOCK_W, r * BLOCK_H
            paint_cube(sheet, u, v, EYE_W, EYE_H, EYE_D, BASE)
            x0, y0, _, _ = faces(u, v, EYE_W, EYE_H, EYE_D)["north"]
            paint_eye_face(sheet, x0, y0, eye_frame(PUPILS[pupil], frame))
    folder = os.path.join(ROOT, "eyes_basic")
    sheet.save(folder)
    write_geo(folder, geo("eyes_basic", 64, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "eye", "parent": "socket", "pivot": [0, 0, 0],
         "cubes": [cube([-2, -2.5, -1], [EYE_W, EYE_H, EYE_D], [0, 0])]},
    ]))


# ---------------------------------------------------------------- mouth_basic
# An omnivore muzzle: a 7x3 snout in the body colour and an 8x2 accent jaw (the chin carries the belly's
# countershading) hinged at its back top edge, 1 px wider so it doesn't read as a box seam. Closed, the snout's bottom row is a dark lip line with three off-white teeth;
# open, the jaw shows the mouth interior. Snout and jaw sit 1 px inside the head so no faces overlap.
def mouth_basic():
    sheet = Sheet(32, 32)
    sw, sh, sd = 7, 3, 5
    jw, jh, jd = 8, 2, 5

    def snout(face, x, y, fw, fh):
        if face == "north" and y == fh - 1:
            if x in (1, 3, 5):
                return lambda s, px, py: s.fixed(px, py, TOOTH)
            return lambda s, px, py: s.grey(px, py, DEEP, BASE)
        if face == "up" and y == fh - 2 and x in (1, 5):
            return lambda s, px, py: s.grey(px, py, DEEP, BASE)  # nostrils
        if face == "down":
            return lambda s, px, py: s.fixed(px, py, MOUTH_DEEP if y >= fh - 2 else MOUTH)  # row 0 is the front
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            # Mouth interior, darker at the back, with two small lower teeth at the front.
            if y < 2:
                return lambda s, px, py: s.fixed(px, py, MOUTH_DEEP)
            if y == fh - 1 and x in (2, 5):
                return lambda s, px, py: s.fixed(px, py, TOOTH)
            return lambda s, px, py: s.fixed(px, py, MOUTH)
        if face == "north":
            return lambda s, px, py: s.grey(px, py, MID if y == 0 else SHADOW, ACCENT)
        return None

    paint_cube(sheet, 0, 0, sw, sh, sd, BASE, override=snout)
    paint_cube(sheet, 0, 10, jw, jh, jd, ACCENT, override=jaw)
    folder = os.path.join(ROOT, "mouth_basic")
    sheet.save(folder)
    write_geo(folder, geo("mouth_basic", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "snout", "parent": "socket", "pivot": [0, 0, 0],
         "cubes": [cube([-3.5, 0, -4], [sw, sh, sd], [0, 0])]},
        {"name": "jaw", "parent": "socket", "pivot": [0, 0, 1],
         "cubes": [cube([-4, -2, -4], [jw, jh, jd], [0, 10])]},
    ]))


# ---------------------------------------------------------------- leg_stout
# Three IK bones. Each bone's cube hangs down (-Y) from its joint: the rig stretches its height to the
# solved bone length and keeps its width and depth in pixels. Upper 4 px, lower 3 px (upper is thicker),
# foot 5x2x6, 2 px wider than the shin, with a lighter toe ridge along its front edge and three toe nubs.
def leg_stout():
    sheet = Sheet(32, 32)

    def foot(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                return lambda s, px, py: s.grey(px, py, SHADOW if x in (1, 3) else MID)
            return lambda s, px, py: s.grey(px, py, LIGHT)
        if face == "up" and y == fh - 1:
            return lambda s, px, py: s.grey(px, py, HI)  # the toe ridge
        return None

    paint_cube(sheet, 0, 0, 4, 6, 4, BASE, top_edge=False)
    paint_cube(sheet, 0, 11, 3, 6, 3, BASE, top_edge=False)
    paint_cube(sheet, 0, 21, 5, 2, 6, BASE, override=foot)
    folder = os.path.join(ROOT, "leg_stout")
    sheet.save(folder)
    write_geo(folder, geo("leg_stout", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "ik_upper", "parent": "socket", "pivot": [0, 0, 0],
         "cubes": [cube([-2, -6, -2], [4, 6, 4], [0, 0])]},
        {"name": "ik_lower", "parent": "ik_upper", "pivot": [0, -6, 0],
         "cubes": [cube([-1.5, -12, -1.5], [3, 6, 3], [0, 11])]},
        {"name": "ik_foot", "parent": "ik_lower", "pivot": [0, -12, 0],
         "cubes": [cube([-2.5, -14, -4], [5, 2, 6], [0, 21])]},
    ]))


if __name__ == "__main__":
    eyes_basic()
    mouth_basic()
    leg_stout()
    print("wrote", ROOT)
