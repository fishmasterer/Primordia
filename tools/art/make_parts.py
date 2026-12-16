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


def cube(origin, size, uv, inflate=0.0, pivot=None, rotation=None):
    c = {"origin": origin, "size": size, "uv": uv}
    if inflate:
        c["inflate"] = inflate
    if rotation:
        c["pivot"] = pivot
        c["rotation"] = rotation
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
# Eyes the way Cobblemon and vanilla mobs draw them at this scale: small and flat on the face, no outline ring.
# The dark, glossy pupil carries the shape, one white catchlight makes it read as an eye, the iris shows as a
# rim of the accent colour, and a 1 px white corner or a lid in the body colour gives each style its character.
# Each eye is a 4x4 painted decal on a 4x4x1 cube standing 1 px proud of the head; clear pixels give the style
# its silhouette. The sheet holds 5 expression frames across (open, half, closed, happy, angry) and, down,
# 4 styles (round, almond, sleepy, beady) x 3 pupils (round, bar for grazers, slit for hunters).
# Frame f, style s, pupil r = the 10x5 block shifted by (10 f, 5 (3 s + r)). The look picks the style from the
# eye placement's shape: wide = almond, short = sleepy, narrow = beady.
EYE_W, EYE_H, EYE_D = 4, 4, 1
BLOCK_W, BLOCK_H = 2 * EYE_D + 2 * EYE_W, EYE_D + EYE_H
EYE_STYLES = ["round", "almond", "sleepy", "beady"]

# Drawn as the creature's right eye seen from the front: column 0 is the outer side, column 3 the nose side.
# P pupil, H catchlight, W white, I iris (accent), i iris shadow, L lid (body colour), K lash line, . clear.
EYE_SHAPES = {
    "round":  ["LLL.", "IPPI", "iPPi", ".ii."],   # a lidded oval, no catchlight: steady, watchful default
    "almond": ["LLL.", "WIPI", ".iPi", "...."],   # narrow and lidded, with a white outer corner: alert, a little sly
    "sleepy": ["....", "LLLL", "IPPI", ".ii."],   # heavy lid low over the pupil: calm, dozy
    "beady":  ["....", ".PP.", ".PP.", "...."],   # a small dark bead: critters and bugs
}
W, S, I, i, P, H, L, K = "W", "S", "I", "i", "P", "H", "L", "K"


def eye_pupil(rows, pupil, style):
    rows = [list(r) for r in rows]
    if style == "beady" or pupil == "round":  # a bead is all pupil
        return rows
    cells = [(y, x) for y, r in enumerate(rows) for x, c in enumerate(r) if c == "P"]
    if pupil == "bar":  # a horizontal bar: only the top row of the pupil stays dark
        top = min(y for y, _ in cells)
        for y, x in cells:
            if y != top:
                rows[y][x] = "i"
    else:  # slit: one tall dark column
        col = max(x for _, x in cells)
        for y, x in cells:
            if x != col:
                rows[y][x] = "I"
        ys = [y for y, x in cells if x == col]
        for y in (min(ys) - 1, max(ys) + 1):
            if 0 <= y < len(rows) and rows[y][col] in "IiW":
                rows[y][col] = "P"
    return rows


def eye_frame(rows, frame):
    rows = [list(r) for r in rows]
    filled = [y for y, r in enumerate(rows) if any(c != "." for c in r)]
    if frame == "half":
        for y in filled[:max(1, len(filled) // 2)]:
            rows[y] = ["L" if c != "." else "." for c in rows[y]]
    elif frame == "closed":
        mid = filled[len(filled) // 2]
        rows = [["K" if (y == mid and c != ".") else "." for c in r] for y, r in enumerate(rows)]
    elif frame == "happy":
        mid = filled[len(filled) // 2]
        xs = [x for x, c in enumerate(rows[mid]) if c != "."] or [1, 3]
        out = [["."] * len(r) for r in rows]
        for x in range(xs[0], xs[-1] + 1):
            edge = x in (xs[0], xs[-1])
            out[mid if edge else mid - 1][x] = "K"
        rows = out
    elif frame == "angry":
        # The lid slants down toward the nose (column 3 is the inner side).
        rows[filled[0]] = ["L" if c != "." else "." for c in rows[filled[0]]]
        for x in (2, 3):
            if rows[filled[1]][x] != ".":
                rows[filled[1]][x] = "L"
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
            elif c == "K":  # lash line in the creature's darkest colour
                sheet.grey(px, py, DEEP, DETAIL)
            elif c == "I":  # irises take the bright accent colour, so every species has its own eye colour
                sheet.grey(px, py, LIGHT, ACCENT)
            elif c == "i":
                sheet.grey(px, py, MID, ACCENT)
            elif c == "L":
                sheet.grey(px, py, MID, BASE)


def eyes_basic():
    sheet = Sheet(64, BLOCK_H * 3 * len(EYE_STYLES))
    for s, style in enumerate(EYE_STYLES):
        for r, pupil in enumerate(["round", "bar", "slit"]):
            base = eye_pupil(EYE_SHAPES[style], pupil, style)
            for f, frame in enumerate(["open", "half", "closed", "happy", "angry"]):
                u, v = f * BLOCK_W, (s * 3 + r) * BLOCK_H
                x0, y0, _, _ = faces(u, v, EYE_W, EYE_H, EYE_D)["north"]
                paint_eye_face(sheet, x0, y0, eye_frame(base, frame))
    folder = os.path.join(ROOT, "eyes_basic")
    sheet.save(folder)
    data = geo("eyes_basic", 64, sheet.h, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "eye", "parent": "socket", "pivot": [0, 0, 0],
         "cubes": [cube([-2, -2, -1], [EYE_W, EYE_H, EYE_D], [0, 0])]},
    ])
    data["minecraft:geometry"][0]["description"]["primordia:frames"] = [BLOCK_W, BLOCK_H]
    write_geo(folder, data)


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
        if face == "up" and 1 <= x <= 3 and 1 <= y <= 3:
            return lambda s, px, py: s.grey(px, py, SHADOW)  # where the shin meets the foot
        return None

    def thigh(face, x, y, fw, fh):
        # A rim highlight down the thigh's leading edge (the light's side), one strand of fur on each side.
        if face == "north" and x == fw - 1 and 1 <= y < fh - 1:
            return lambda s, px, py: s.grey(px, py, LIGHT)
        if face in ("east", "west") and (x, y) in ((1, 1), (2, 2)):
            return lambda s, px, py: s.grey(px, py, LIGHT)
        return None

    def shin(face, x, y, fw, fh):
        # Ambient occlusion where the thigh overhangs the shin.
        if face in ("north", "south", "east", "west") and y == 0:
            return lambda s, px, py: s.grey(px, py, DEEP)
        return None

    paint_cube(sheet, 0, 0, 4, 6, 4, BASE, top_edge=False, override=thigh)
    paint_cube(sheet, 0, 11, 3, 6, 3, BASE, top_edge=False, override=shin)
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

# ---------------------------------------------------------------- mouth_grazer
# A grazer's muzzle: flat, wide and soft. A 9x3 snout with a split upper lip and big nostrils for sniffing,
# a 10x2 flat jaw, and a flat plate of front teeth for cropping grass instead of pointed teeth.
def mouth_grazer():
    sheet = Sheet(32, 32)
    sw, sh, sd = 9, 3, 5
    jw, jh, jd = 10, 2, 4

    def snout(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                if x in (3, 4, 5):
                    return lambda s, px, py: s.fixed(px, py, TOOTH)   # flat incisor plate
                return lambda s, px, py: s.grey(px, py, SHADOW, ACCENT)  # soft lip line
            if x == 4 and y == fh - 2:
                return lambda s, px, py: s.grey(px, py, SHADOW, ACCENT)  # the split lip
            return lambda s, px, py: s.grey(px, py, LIGHT if y == 0 else MID, ACCENT)
        if face == "up":
            if y >= fh - 2 and x in (1, 2, 6, 7):
                return lambda s, px, py: s.grey(px, py, DEEP, BASE)  # wide nostrils
            if y == fh - 1:
                return lambda s, px, py: s.grey(px, py, HI, BASE)
            return None
        if face == "down":
            return lambda s, px, py: s.fixed(px, py, MOUTH_DEEP if y >= fh - 2 else MOUTH)
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            if y < 2:
                return lambda s, px, py: s.fixed(px, py, MOUTH_DEEP)
            if y == fh - 1 and 3 <= x <= 6:
                return lambda s, px, py: s.fixed(px, py, TOOTH)
            return lambda s, px, py: s.fixed(px, py, MOUTH)
        if face == "north":
            return lambda s, px, py: s.grey(px, py, MID if y == 0 else SHADOW, ACCENT)
        return None

    paint_cube(sheet, 0, 0, sw, sh, sd, BASE, override=snout)  # body-coloured muzzle, pale soft lips
    paint_cube(sheet, 0, 10, jw, jh, jd, ACCENT, override=jaw)
    folder = os.path.join(ROOT, "mouth_grazer")
    sheet.save(folder)
    write_geo(folder, geo("mouth_grazer", 32, 32, [
        {"name": "socket", "pivot": [0, 0, 0]},
        {"name": "snout", "parent": "socket", "pivot": [0, 0, 0],
         "cubes": [cube([-4.5, 0, -4], [sw, sh, sd], [0, 0])]},
        {"name": "jaw", "parent": "socket", "pivot": [0, 0, 1],
         "cubes": [cube([-5, -2, -3], [jw, jh, jd], [0, 10])]},
    ]))


# ---------------------------------------------------------------- spikes_back
# Three spikes standing on the back (+Y is the body's outward normal, -Z is forward), stepping down in
# size from the shoulders to the tail. Each is a 4x2x4 root, a 3 px shaft and a 2 px tip, the shaft and tip
# turned 22.5 degrees back about the same pivot (one rotated element per slant, no staircases). Shafts are
# base at the root and detail higher up; tips are fixed horn colour, and the front tip glows faintly. The
# shafts are in handle_length: a bigger part adds whole pixels to them rather than scaling.
SPIKES = [(-5, 5), (0, 4), (5, 3)]  # (z, shaft height)


def spikes_back():
    sheet = Sheet(64, 32)
    for i, (z, hgt) in enumerate(SPIKES):
        paint_cube(sheet, 0, i * 6, 4, 2, 4, BASE)

        def shaft(face, x, y, fw, fh):
            if face == "up":
                return lambda s, px, py: s.grey(px, py, LIGHT, DETAIL)
            if face == "down":
                return lambda s, px, py: s.grey(px, py, SHADOW, BASE)
            if y < fh // 2:
                return lambda s, px, py: s.grey(px, py, LIGHT if y == 0 else MID, DETAIL)
            return lambda s, px, py: s.grey(px, py, MID if y < fh - 1 else SHADOW, BASE)

        def tip(face, x, y, fw, fh):
            if face == "up" or y == 0:
                return lambda s, px, py: s.fixed(px, py, TOOTH)
            return lambda s, px, py: s.fixed(px, py, (0xB8, 0xA7, 0x84))

        paint_cube(sheet, 18, i * 9, 3, hgt, 3, BASE, override=shaft)
        paint_cube(sheet, 34, i * 5, 2, 2, 2, BASE, override=tip)
    # The front tip glows: full on its top, a faint ring on its upper side row.
    x0, y0, w, d = faces(34, 0, 2, 2, 2)["up"]
    for yy in range(d):
        for xx in range(w):
            sheet.glow.putpixel((x0 + xx, y0 + yy), (255, 255, 255, 255))
    for name in ("north", "south", "east", "west"):
        fx, fy, fw, fh = faces(34, 0, 2, 2, 2)[name]
        for xx in range(fw):
            sheet.glow.putpixel((fx + xx, fy), (255, 255, 255, 70))
    folder = os.path.join(ROOT, "spikes_back")
    sheet.save(folder, glow=True)
    roots = [cube([-2, -1, z - 2], [4, 2, 4], [0, i * 6]) for i, (z, hgt) in enumerate(SPIKES)]
    shafts = []
    for i, (z, hgt) in enumerate(SPIKES):
        shafts.append(cube([-1.5, 0, z - 1.5], [3, hgt, 3], [18, i * 9], pivot=[0, 0, z], rotation=[22.5, 0, 0]))
        shafts.append(cube([-1, hgt, z - 1], [2, 2, 2], [34, i * 5], pivot=[0, 0, z], rotation=[22.5, 0, 0]))
    write_geo(folder, geo("spikes_back", 64, 32, [
        {"name": "socket", "pivot": [0, 0, 0], "cubes": roots},
        {"name": "handle_length", "parent": "socket", "pivot": [0, 0, 0], "cubes": shafts},
    ]))


if __name__ == "__main__":
    eyes_basic()
    mouth_basic()
    leg_stout()
    mouth_grazer()
    spikes_back()
    print("wrote", ROOT)
