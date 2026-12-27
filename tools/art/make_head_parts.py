"""Head and weapon parts in the Tidepool style: mouths, eyes, horns, frill, quills, armour plates and arms.

Usage: python3 tools/art/make_head_parts.py   (from the repository root)

Uses the conventions and paint helpers of make_parts.py (five greys, box UV, red/green/blue/black masks).
Each part is a few bones of cubes with a paint function per cube; UVs are packed automatically and the
sheet is the smallest power of two that holds them. Parts with clips also write anim.json (Bedrock
animation format; rotations in degrees about the model axes, +X tips a bone's front up, so a jaw opens
with a negative X). Clips: bite (mouths, played over an attack swing), idle (mouths, on a timer),
flare (frills, quills: on attack and now and then), brace (plates: on attack), grip (arms: 0 open, 1 shut).
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from make_parts import (HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, SCLERA, PUPIL, TOOTH, MOUTH,  # noqa: E402
                        MOUTH_DEEP, ROOT, Sheet, faces, side_band, paint_cube, cube, geo, write_geo)

HORN_SH = (0xB8, 0xA7, 0x84)


# ------------------------------------------------------------------------------------------------ framework

class Part:
    """Bones of cubes; cubes without a fixed uv are packed onto the sheet."""

    def __init__(self, name):
        self.name = name
        self.bones = [{"name": "socket", "pivot": [0, 0, 0]}]
        self.cubes = []  # (bone, origin, size, paint, rotation, pivot, uv)
        self.clips = {}
        self.extra = {}
        self.tight = False  # a sheet no taller than it must be, for parts that would leave half of the next size up empty
        self.reserve = (0, 0)  # (w, h) kept clear at the top left for hand-placed blocks such as eye frames

    def bone(self, name, parent="socket", pivot=(0, 0, 0), rotation=None):
        b = {"name": name, "parent": parent, "pivot": list(pivot)}
        if rotation:
            b["rotation"] = list(rotation)
        self.bones.append(b)
        return name

    def box(self, bone, origin, size, paint, rotation=None, pivot=None, uv=None):
        self.cubes.append([bone, list(origin), list(size), paint, rotation, pivot, uv])

    def clip(self, name, length, bones, loop=False):
        self.clips[name] = (length, loop, bones)

    def build(self, min_w=16, glow=False):
        # Pack: tallest blocks first on shelves, 1 px apart is not needed for box UV.
        fixed = [c for c in self.cubes if c[6] is not None]
        free = sorted([c for c in self.cubes if c[6] is None], key=lambda c: -(c[2][2] + c[2][1]))
        width = min_w
        for c in self.cubes:
            bw = int(2 * c[2][2] + 2 * c[2][0])
            while bw > width:
                width *= 2
        top = self.reserve[1]
        while self.reserve[0] > width:
            width *= 2
        for c in fixed:
            top = max(top, c[6][1] + int(c[2][2] + c[2][1]))
        while True:
            x, y, shelf, ok = 0, top, 0, True
            for c in free:
                bw, bh = int(2 * c[2][2] + 2 * c[2][0]), int(c[2][2] + c[2][1])
                if x + bw > width:
                    x, y, shelf = 0, y + shelf, 0
                c[6] = [x, y]
                x += bw
                shelf = max(shelf, bh)
            height = y + shelf
            if height <= width * 2 or width >= 256:
                break
            width *= 2
        h = 16
        while h < height:
            h *= 2
        self.w, self.h = width, max(h, 16)
        if self.tight:
            self.h = -(-height // 8) * 8
        sheet = Sheet(self.w, self.h)
        for c in self.cubes:
            bone, origin, size, paint, rot, piv, uv = c
            paint(sheet, uv[0], uv[1], int(size[0]), int(size[1]), int(size[2]))
        folder = os.path.join(ROOT, self.name)
        sheet.save(folder, glow=glow)
        bones = []
        for b in self.bones:
            cs = [cube(c[1], c[2], c[6], pivot=c[5], rotation=c[4]) for c in self.cubes if c[0] == b["name"]]
            if cs:
                b = dict(b, cubes=cs)
            bones.append(b)
        data = geo(self.name, self.w, self.h, bones)
        data["minecraft:geometry"][0]["description"].update(self.extra)
        write_geo(folder, data)
        if self.clips:
            anims = {}
            for name, (length, loop, tracks) in self.clips.items():
                a = {"animation_length": length, "bones": {}}
                if loop:
                    a["loop"] = True
                for bone, keys in tracks.items():
                    a["bones"][bone] = {"rotation": {f"{t:.2f}": list(v) for t, v in keys}}
                anims[f"animation.primordia.{self.name}.{name}"] = a
            with open(os.path.join(folder, "anim.json"), "w") as f:
                json.dump({"format_version": "1.8.0", "animations": anims}, f, indent=1)
                f.write("\n")
        return sheet


def shade(channel=BASE, top_edge=True, override=None):
    """The default light-from-above cube paint, on one channel, with an optional per-pixel override."""
    return lambda s, u, v, w, h, d: paint_cube(s, u, v, w, h, d, channel, top_edge=top_edge, override=override)


def fixed_horn(face, x, y, fw, fh):
    """Off-white horn, teeth and claws: light on top and the upper side rows, shadow lower down."""
    if face == "up" or (face != "down" and y < max(1, fh // 2)):
        return lambda s, px, py: s.fixed(px, py, TOOTH)
    return lambda s, px, py: s.fixed(px, py, HORN_SH)


def horn():
    return shade(BASE, override=fixed_horn)


def grey(g, ch=BASE):
    return lambda s, px, py: s.grey(px, py, g, ch)


def fix(rgb):
    return lambda s, px, py: s.fixed(px, py, rgb)


def deg(v):
    return [v, 0, 0]


# ------------------------------------------------------------------------------------------------ mouths
# Socket: the head's lower front edge. +Y up into the head, -Z forward. Snouts sit 1 px inside the head; the jaw
# bone hangs below the chin line, hinged at its back top edge.

def mouth_fangs():
    """A hunter: a long, narrow snout over a longer, wider jaw, and two fangs hanging in front of the jaw tip.
    A dark muzzle stripe runs down the snout. Idle: a double jaw snap; bite: wide wind-up, hard snap."""
    p = Part("mouth_fangs")
    p.bone("jaw", pivot=(0, 0, 1))
    sw, sh, sd = 7, 3, 7

    def snout(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                return grey(DEEP)  # lip line
            if y == 0 and x in (2, 4):
                return grey(DEEP)  # nostrils seen from the front
            return grey(LIGHT if y == 0 else MID)
        if face == "up":
            if x == fw // 2 and y < fh - 1:
                return grey(SHADOW, DETAIL)  # muzzle stripe
            if y == fh - 1:
                return grey(HI)
            if y == fh - 2 and x in (1, 5):
                return grey(DEEP)
        if face in ("east", "west") and y == fh - 1:
            return grey(DEEP)  # the long lip line down each side
        if face == "down":
            return fix(MOUTH_DEEP if y >= fh - 3 else MOUTH)
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            if y < 2:
                return fix(MOUTH_DEEP)
            if x in (0, fw - 1) and y % 2 == 0 and y >= 2:
                return fix(TOOTH)  # a row of small side teeth
            return fix(MOUTH)
        if face == "north":
            return grey(MID if y == 0 else SHADOW, ACCENT)
        if face in ("east", "west"):
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    p.box("socket", [-3.5, 0, -6], [sw, sh, sd], shade(BASE, override=snout))
    p.box("jaw", [-4.5, -2, -5], [9, 2, 6], shade(ACCENT, override=jaw))
    # Fangs: 1x3 off-white, at the snout tip, overlapping the jaw's front when shut.
    for fx in (-2.5, 1.5):
        p.box("socket", [fx, -2.5, -6], [1, 3, 1], horn())
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.3, deg(-40)), (0.42, deg(-40)), (0.5, deg(3)), (0.58, deg(0)), (1, deg(0))]})
    p.clip("idle", 0.9, {"jaw": [(0, deg(0)), (0.2, deg(-26)), (0.27, deg(2)), (0.34, deg(0)), (0.5, deg(-12)),
                                 (0.56, deg(1)), (0.62, deg(0)), (0.9, deg(0))]})
    return p.build(32)


def mouth_crusher():
    """A crusher: a short snout over a deep, heavy underjaw that juts 2 px past it, with three blunt 2x2 teeth
    standing in front of the lip (an underbite that reads from 16 blocks). Idle: a side-to-side grind; bite: a
    slow heavy open and a slam."""
    p = Part("mouth_crusher")
    p.bone("jaw", pivot=(0, 0, 1))

    def snout(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                return grey(DEEP)
            return grey(LIGHT if y == 0 else MID)
        if face == "up" and y == fh - 2 and x in (2, 5):
            return grey(DEEP)
        if face == "down":
            return fix(MOUTH_DEEP if y >= fh - 2 else MOUTH)
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            if y < 3:
                return fix(MOUTH_DEEP)
            return fix(MOUTH)
        if face == "north":
            if y == 0:
                return grey(LIGHT, ACCENT)
            if y == 1 and 2 <= x < fw - 2:
                return grey(HI, DETAIL)  # the chin ridge
            return grey(MID if y < fh - 1 else SHADOW, ACCENT)
        if face in ("east", "west"):
            if y == 1:
                return grey(LIGHT, DETAIL)  # the ridge runs back along each side
            if x in (2, 3) and y == fh - 2:
                return grey(DEEP, ACCENT)  # the jaw muscle's crease
            return grey(MID if y < fh - 1 else SHADOW, ACCENT)
        if face == "down":
            return grey(SHADOW if y > 0 else MID, ACCENT)
        return None

    p.box("socket", [-4, 0, -3], [8, 3, 4], shade(BASE, override=snout))
    p.box("jaw", [-5, -4, -5], [10, 4, 6], shade(ACCENT, override=jaw))
    for tx in (-3.5, -1, 1.5):
        p.box("jaw", [tx, 0, -5], [2, 2, 1], horn())
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.32, deg(-30)), (0.44, deg(-30)), (0.5, deg(4)), (0.6, deg(0)), (1, deg(0))]})
    p.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-6, 5, 0]), (0.45, [-4, -5, 0]), (0.7, [-6, 5, 0]),
                                 (0.95, [-4, -5, 0]), (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})
    return p.build(32)


def mouth_beak():
    """A beak: two rotated wedges. The upper mandible droops 12 degrees and ends in a hooked off-white tip turned
    down a further 40; the lower mandible is 2 px narrower and tilts up to meet it. The mandibles take the detail
    colour with a highlight down the ridge, so beaks are colourable but always contrast. Idle: a quick double clack."""
    p = Part("mouth_beak")
    p.bone("jaw", pivot=(0, 0, 1))

    def upper(face, x, y, fw, fh):
        if face == "up":
            if x == fw // 2 or x == fw // 2 - 1:
                return grey(HI, DETAIL) if y >= 1 else grey(LIGHT, DETAIL)  # the ridge
            if y == 0:
                return grey(MID, BASE)  # the soft cere where it meets the face
            return grey(LIGHT, DETAIL)
        if face in ("east", "west"):
            back = x == 0 if face == "east" else x == fw - 1
            if back:
                return grey(MID if y < fh - 1 else SHADOW, BASE)
            if y == fh - 1:
                return grey(DEEP, DETAIL)  # the cutting edge
            if y == 1 and (x == fw // 2 if face == "east" else x == fw // 2):
                return grey(DEEP, BASE)  # nostril
            return grey(LIGHT if y == 0 else MID, DETAIL)
        if face == "north":
            return grey(LIGHT if y == 0 else MID if y < fh - 1 else SHADOW, DETAIL)
        if face == "down":
            return fix(MOUTH)
        return None

    def lower(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 2 else MOUTH)
        if face == "north" or (face in ("east", "west") and ((face == "east" and x >= fw - 1) or (face == "west" and x == 0))):
            return fix(TOOTH) if y == 0 else fix(HORN_SH)
        return grey(MID if y == 0 else SHADOW, DETAIL) if face != "down" else grey(SHADOW, DETAIL)

    p.box("socket", [-3, 0, -5], [6, 3, 6], shade(DETAIL, override=upper), rotation=[-12, 0, 0], pivot=[0, 3, 1])
    p.box("socket", [-1.5, -1.5, -7], [3, 3, 2], horn(), rotation=[-40, 0, 0], pivot=[0, 1.5, -5])
    p.box("jaw", [-2, -2, -5], [4, 2, 6], shade(DETAIL, override=lower), rotation=[8, 0, 0], pivot=[0, 0, 1])
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.3, deg(-32)), (0.45, deg(-32)), (0.52, deg(2)), (0.6, deg(0)), (1, deg(0))]})
    p.clip("idle", 0.6, {"jaw": [(0, deg(0)), (0.08, deg(-14)), (0.14, deg(0)), (0.24, deg(-14)), (0.3, deg(0)), (0.6, deg(0))]})
    return p.build(32)


def mouth_filter():
    """A filter feeder: a broad shovel lip, a wide bucket jaw with a pleated throat pouch, and an off-white
    comb (baleen) plane that shows through the slot. The jaw rests a little open. Idle: a slow gulp."""
    p = Part("mouth_filter")
    p.bone("jaw", pivot=(0, 0, 1), rotation=[-6, 0, 0])

    def lip(face, x, y, fw, fh):
        if face == "north":
            return grey(LIGHT if y == 0 else SHADOW, BASE)
        if face == "up":
            if y == fh - 1:
                return grey(HI, BASE)
            if y == 0 and x in (3, fw - 4):
                return grey(DEEP)
        if face == "down":
            return fix(MOUTH_DEEP)
        return None

    def bucket(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 3 else MOUTH)
        if face == "north":
            return grey(LIGHT if y == 0 else MID if y < fh - 1 else SHADOW, ACCENT)
        if face in ("east", "west"):
            return grey(LIGHT if y == 0 else MID if y < fh - 1 else SHADOW, ACCENT)
        return None

    def pouch(face, x, y, fw, fh):
        # Pleats: shadow lines running back along the throat on every other column.
        if face == "down":
            return grey(SHADOW if x % 2 == 0 else MID, ACCENT)
        if face == "north":
            return grey(SHADOW if x % 2 == 0 else MID, ACCENT)
        if face in ("east", "west"):
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    def comb(s, u, v, w, h, d):
        # A 0-thick plane: north face at (u, v), south at (u + w, v). Teeth every other column, gaps clear.
        for face_x in (u, u + w):
            for y in range(h):
                for x in range(w):
                    if x % 2 == 0:
                        s.fixed(face_x + x, v + y, TOOTH if y == 0 else HORN_SH)

    p.box("socket", [-5.5, 0, -4], [11, 2, 5], shade(BASE, override=lip))
    p.box("jaw", [-6, -3, -5], [12, 3, 6], shade(ACCENT, override=bucket))
    p.box("jaw", [-4, -5, -3], [8, 2, 4], shade(ACCENT, override=pouch))
    p.box("socket", [-5, -2, -3.5], [10, 2, 0], comb)
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.35, deg(-26)), (0.5, deg(-26)), (0.62, deg(2)), (0.75, deg(0)), (1, deg(0))]})
    p.clip("idle", 2.4, {"jaw": [(0, deg(0)), (0.8, deg(-22)), (1.2, deg(-22)), (2.2, deg(0)), (2.4, deg(0))]})
    return p.build(32)


def mouth_tusks():
    """Tusks: a blunt snout over a jaw 2 px wider, with a tusk at each corner of the jaw that rises outward and
    curves back (two rotated off-white cubes each). Tusks ride the jaw. Idle: a rooting nod of the jaw."""
    p = Part("mouth_tusks")
    p.bone("jaw", pivot=(0, 0, 1))

    def snout(face, x, y, fw, fh):
        if face == "north":
            if y == fh - 1:
                return grey(DEEP)
            if y == 1 and x in (2, 4):
                return grey(DEEP)  # nostrils on the blunt nose
            return grey(LIGHT if y == 0 else MID, ACCENT if 1 <= x <= fw - 2 and y < fh - 1 else BASE)
        if face == "down":
            return fix(MOUTH_DEEP if y >= fh - 2 else MOUTH)
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            if y < 2:
                return fix(MOUTH_DEEP)
            if y == fh - 1 and x in (3, 5):
                return fix(TOOTH)
            return fix(MOUTH)
        if face == "north":
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    p.box("socket", [-3.5, 0, -4], [7, 3, 5], shade(BASE, override=snout))
    p.box("jaw", [-4.5, -2, -4], [9, 2, 5], shade(ACCENT, override=jaw))
    for side in (-1, 1):
        x0 = 3 if side > 0 else -5
        cx = x0 + 1
        # Root: leans outward 18 degrees. Tip: curls back 40 more.
        p.box("jaw", [x0, -1, -4], [2, 3, 2], horn(), rotation=[0, 0, -12 * side], pivot=[cx, -1, -3])
        p.box("jaw", [cx - 1, 1.5, -4], [2, 2, 2], horn(), rotation=[50, 0, -22 * side], pivot=[cx, 1.5, -3])
    p.clip("bite", 1.0, {"jaw": [(0, deg(0)), (0.3, deg(-24)), (0.42, deg(-24)), (0.5, deg(8)), (0.62, deg(0)), (1, deg(0))]})
    p.clip("idle", 1.2, {"jaw": [(0, deg(0)), (0.2, deg(-8)), (0.4, deg(4)), (0.6, deg(-8)), (0.8, deg(4)), (1.0, deg(0)), (1.2, deg(0))]})
    return p.build(32)


# ------------------------------------------------------------------------------------------------ eyes
# Socket: the eye's spot on the head's front face (stalks: on top of the head). +X is the eye's outer side.
# Five expression frames across (open, half, closed, happy, angry); only the lid line and pupil change.
FRAMES = ["open", "half", "closed", "happy", "angry"]


def eyes_compound():
    """A compound eye: a 5x5 bulging cluster of 2x2 facets split by dark seams, with a 3x3 centre facet standing
    1 px further out, one catchlight per facet. No sclera, no pupil: lids close over the facets."""
    p = Part("eyes_compound")
    p.bone("eye")
    stride_u, stride_v = 14, 11
    p.extra["primordia:frames"] = [stride_u, stride_v]
    p.reserve = (5 * stride_u, stride_v)

    def facets(frame, n, size):
        # Returns rows of characters for the front face. F facet light, f facet dark, H catchlight, S seam,
        # L lid (shadow), K lash line, B skin.
        if size == 5:
            rows = [list("HFSHF"), list("FfSFf"), list("SSSSS"), list("HFSHF"), list("FfSFf")]
        else:
            rows = [list("HFF"), list("FFf"), list("Fff")]
        if frame == "half":
            rows[0] = list("L" * size)
        elif frame == "closed":
            rows = [list("B" * size) for _ in range(size)]
            rows[size // 2 + (1 if size == 5 else 0)] = list("K" * size)
        elif frame == "happy":
            rows = [list("B" * size) for _ in range(size)]
            if size == 5:
                rows[2] = list("BKKKB")
                rows[3] = list("KBBBK")
            else:
                rows[1] = list("KKK")
        elif frame == "angry":
            rows[0][-1] = "L"
            rows[0][-2] = "L"
            if size == 5:
                rows[1][-1] = "L"
        return rows

    def paint_face(s, x0, y0, rows):
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                px, py = x0 + x, y0 + y
                if c == "F":
                    s.grey(px, py, LIGHT, DETAIL)
                elif c == "f":
                    s.grey(px, py, SHADOW, DETAIL)
                elif c == "H":
                    s.fixed(px, py, (HI, HI, HI))
                elif c == "S":
                    s.grey(px, py, DEEP, DETAIL)
                elif c == "L":
                    s.grey(px, py, SHADOW, BASE)
                elif c == "K":
                    s.grey(px, py, DEEP, BASE)
                else:
                    s.grey(px, py, MID, BASE)

    def cluster(size, depth):
        def paint(s, u, v, w, h, d):
            for f, frame in enumerate(FRAMES):
                uu = u + f * stride_u
                paint_cube(s, uu, v, w, h, d, ACCENT)
                x0, y0, _, _ = faces(uu, v, w, h, d)["north"]
                paint_face(s, x0, y0, facets(frame, f, size))
        return paint

    p.box("eye", [-2.5, -2.5, -1], [5, 5, 2], cluster(5, 2), uv=[0, 0])
    p.box("eye", [-1.5, -1.5, -2], [3, 3, 1], cluster(3, 1), uv=[0, 7])
    return p.build(128)


def eyes_glow():
    """A glowing eye: no sclera, a dark socket ring and a 2x2 iris on the glow layer, deep-set under a heavy brow
    that slants down toward the nose, so it reads as a night hunter even in the dark."""
    p = Part("eyes_glow")
    p.bone("eye")
    stride = 12
    p.extra["primordia:frames"] = [stride, 6]
    p.reserve = (5 * stride, 6)

    def rows_for(frame):
        rows = [list("DDDD"), list("DHID"), list("DDID"), list("DDDD")]
        if frame == "half":
            rows[0] = list("LLLL")
            rows[1] = list("LLLL")
        elif frame == "closed":
            rows = [list("SSSS"), list("SSSS"), list("KKKK"), list("SSSS")]
        elif frame == "happy":
            rows = [list("SSSS"), list("SKKS"), list("KSSK"), list("SSSS")]
        elif frame == "angry":
            rows[0] = list("LLLL")
            rows[1][3] = "L"
        return rows

    def eye(s, u, v, w, h, d):
        for f, frame in enumerate(FRAMES):
            uu = u + f * stride
            paint_cube(s, uu, v, w, h, d, BASE)
            x0, y0, _, _ = faces(uu, v, w, h, d)["north"]
            for y, row in enumerate(rows_for(frame)):
                for x, c in enumerate(row):
                    px, py = x0 + x, y0 + y
                    if c == "D":
                        s.fixed(px, py, PUPIL)
                    elif c == "I":
                        s.grey(px, py, LIGHT, DETAIL)
                        s.glow.putpixel((px, py), (255, 255, 255, 255))
                    elif c == "H":
                        s.fixed(px, py, (HI, HI, HI))
                    elif c == "L":
                        s.grey(px, py, SHADOW, BASE)
                    elif c == "K":
                        s.grey(px, py, DEEP, BASE)
                    else:
                        s.grey(px, py, MID, BASE)

    def brow(face, x, y, fw, fh):
        if face == "north":
            return grey(LIGHT if y == 0 else SHADOW, BASE)
        if face == "down":
            return grey(DEEP, BASE)
        if face == "up" and y == fh - 1:
            return grey(HI, DETAIL)
        return None

    p.box("eye", [-2, -2, -1], [4, 4, 2], eye, uv=[0, 0])
    # The brow overhangs the eye by 1 px and slants: its inner (-X) end is lower.
    p.box("socket", [-3, 1.5, -2], [6, 3, 3], shade(BASE, override=brow), rotation=[0, 0, 14], pivot=[0, 2, 0])
    return p.build(64, glow=True)


def eyes_stalk():
    """Stalk eyes: a tapered stalk (3x3 root, 2 px shaft with a detail ring) carrying a 4x4x4 ball eye. The stalk
    is a spring bone: it leans back when running, drifts when still and trails head turns."""
    p = Part("eyes_stalk")
    p.bone("spring_stalk", pivot=(0, 0, 0))
    p.bone("eye", parent="spring_stalk", pivot=(0, 5, 0))
    stride_u, stride_v = 16, 8
    p.extra["primordia:frames"] = [stride_u, stride_v]
    p.reserve = (5 * stride_u, 3 * stride_v)
    pupils = {
        "round": ["LLLL", "WHIW", "IPPI", "WiiW"],
        "bar": ["LLLL", "WHIW", "PPPP", "WiiW"],
        "slit": ["LLLL", "WHPW", "IIPI", "WiPW"],
    }

    def frame_rows(base, frame):
        rows = [list(r) for r in base]
        if frame == "half":
            rows[1] = list("LLLL")
        elif frame == "closed":
            rows = [list("SSSS"), list("SSSS"), list("KKKK"), list("SSSS")]
        elif frame == "happy":
            rows = [list("SSSS"), list("SKKS"), list("KSSK"), list("SSSS")]
        elif frame == "angry":
            rows[1][2] = "L"
            rows[1][3] = "L"
        return rows

    def ball(s, u, v, w, h, d):
        for r, pupil in enumerate(["round", "bar", "slit"]):
            for f, frame in enumerate(FRAMES):
                uu, vv = u + f * stride_u, v + r * stride_v
                paint_cube(s, uu, vv, w, h, d, ACCENT)
                x0, y0, _, _ = faces(uu, vv, w, h, d)["north"]
                for y, row in enumerate(frame_rows(pupils[pupil], frame)):
                    for x, c in enumerate(row):
                        px, py = x0 + x, y0 + y
                        if c == "W":
                            s.fixed(px, py, SCLERA)
                        elif c == "P":
                            s.fixed(px, py, PUPIL)
                        elif c == "H":
                            s.fixed(px, py, (HI, HI, HI))
                        elif c == "I":
                            s.grey(px, py, LIGHT, DETAIL)
                        elif c == "i":
                            s.grey(px, py, SHADOW, DETAIL)
                        elif c == "L":
                            s.grey(px, py, SHADOW, ACCENT)
                        elif c == "K":
                            s.grey(px, py, DEEP, ACCENT)
                        else:
                            s.grey(px, py, MID, ACCENT)

    def shaft(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west") and y in (1, 2):
            return grey(LIGHT if y == 1 else MID, DETAIL)  # the ring
        return None

    p.box("eye", [-2, 5, -2], [4, 4, 4], ball, uv=[0, 0])
    p.box("spring_stalk", [-1.5, -1, -1.5], [3, 3, 3], shade(ACCENT, top_edge=False))
    p.box("spring_stalk", [-1, 2, -1], [2, 3, 2], shade(ACCENT, top_edge=False, override=shaft))
    return p.build(128)


# ------------------------------------------------------------------------------------------------ details
# Socket: the body or head surface. +Y is outward, -Z toward the head.

def detail_horns():
    """One horn per placement (mirror for a pair): a 4x4 root with a detail-colour ring, a 3x3 shaft leaning back
    20 degrees and a 2x2 off-white tip bending back another 35 (two rotated elements, one bend)."""
    p = Part("detail_horns")
    p.bone("horn", pivot=(0, 1, 0), rotation=[20, 0, 0])
    p.bone("horn_tip", parent="horn", pivot=(0, 5, 0), rotation=[35, 0, 0])

    def root(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west"):
            return grey(LIGHT if y == 0 else MID, DETAIL)
        if face == "up":
            return grey(LIGHT, DETAIL)
        return None

    def shaft(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west"):
            if y == 1:
                return grey(SHADOW, ACCENT)  # a growth ring
            return grey(LIGHT if y == 0 else MID, ACCENT)
        if face == "up":
            return grey(LIGHT, ACCENT)
        return None

    p.box("socket", [-2, -1, -2], [4, 2, 4], shade(DETAIL, override=root))
    p.box("horn", [-1.5, 1, -1.5], [3, 4, 3], shade(ACCENT, override=shaft))
    p.box("horn_tip", [-1, 5, -1], [2, 4, 2], horn())
    return p.build(32)


# ------------------------------------------------------------------------------------------------ ears
# Starter head shapes, so every species can have its own silhouette. One ear per placement (mirror for a pair),
# on the head's surface: +Y out of the head, -Z toward the face. The front (north) face carries the inner ear in
# the accent colour.

def inner_ear(rim=1):
    def paint(face, x, y, fw, fh):
        if face == "north" and rim <= x < fw - rim and y >= rim:
            return grey(LIGHT if y == rim else MID, ACCENT)
        return None
    return paint


def ears_pointed():
    """A cat or fox ear: a 4-wide base tapering to a 1 px tip, leaning back a little."""
    p = Part("ears_pointed")
    p.bone("ear", pivot=(0, 0, 0), rotation=[12, 0, 0])
    p.box("ear", [-2, -1, -1], [4, 3, 2], shade(BASE, override=inner_ear()))
    p.box("ear", [-1.5, 2, -1], [3, 2, 2], shade(BASE, override=inner_ear()))
    p.box("ear", [-1, 4, -0.5], [2, 1, 1], shade(BASE))
    p.box("ear", [-0.5, 5, -0.5], [1, 1, 1], shade(DETAIL))
    return p.build(32)


def ears_round():
    """A bear or mouse ear: a flat, round disc standing up from the head."""
    p = Part("ears_round")
    p.bone("ear", pivot=(0, 0, 0), rotation=[5, 0, 0])
    p.box("ear", [-2.5, -1, -0.5], [5, 4, 1], shade(BASE, override=inner_ear()))
    p.box("ear", [-1.5, 3, -0.5], [3, 1, 1], shade(BASE))
    return p.build(32)


def ears_long():
    """A rabbit or deer ear: long and flat, laid back along the head, with a darker tip."""
    p = Part("ears_long")
    p.bone("ear", pivot=(0, 0, 0), rotation=[50, 0, 0])
    p.box("ear", [-1.5, -1, -1], [3, 2, 2], shade(BASE))
    p.box("ear", [-1.5, 1, -0.5], [3, 6, 1], shade(BASE, override=inner_ear()))
    p.box("ear", [-1, 7, -0.5], [2, 1, 1], shade(DETAIL))
    return p.build(32)


def detail_frill():
    """A display frill: three fan planes (a big centre fan and two side fans) on a thick collar, scalloped along
    the top edge, accent membrane with detail ribs and a ring of detail eye-spots whose centres glow. At rest it
    lies back along the neck; flare stands it up and spreads the side fans."""
    p = Part("detail_frill")
    p.bone("flare_c", pivot=(0, 0, 1), rotation=[60, 0, 0])
    p.bone("flare_l", pivot=(-4, 0, 1), rotation=[60, 0, 0])
    p.bone("flare_r", pivot=(4, 0, 1), rotation=[60, 0, 0])

    def fan(w, h, spots):
        def paint(s, u, v, ww, hh, d):
            cx = (w - 1) / 2.0
            for face_x in (u, u + w):
                for y in range(h):
                    for x in range(w):
                        # Scalloped top: every third column dips 1 px; corners round off.
                        top = 1 if x % 3 == 1 else 0
                        if y < top:
                            continue
                        if (x in (0, w - 1)) and y < 2:
                            continue
                        rib = abs(x - cx) < 0.6 or (x % 3 == 1 and y >= 2)
                        g = LIGHT if y <= 1 else MID if y < h - 2 else SHADOW
                        if rib:
                            s.grey(face_x + x, v + y, g if g != MID else LIGHT, DETAIL)
                        else:
                            s.grey(face_x + x, v + y, g, ACCENT)
                for (sx, sy) in spots:
                    for dx in (0, 1):
                        for dy in (0, 1):
                            s.grey(face_x + sx + dx, v + sy + dy, SHADOW, DETAIL)
                    s.grey(face_x + sx, v + sy, HI, DETAIL)
                    s.glow.putpixel((face_x + sx + 1, v + sy + 1), (255, 255, 255, 255))
        return paint

    def collar(face, x, y, fw, fh):
        if face == "up":
            return grey(LIGHT, ACCENT)
        return grey(MID if y == 0 else SHADOW, ACCENT)

    p.box("socket", [-5, -1, 0], [10, 2, 2], shade(ACCENT, override=collar))
    p.box("flare_c", [-7, 0, 1], [14, 11, 0], fan(14, 11, [(3, 4), (9, 4)]))
    p.box("flare_l", [-13, 0, 1], [9, 9, 0], fan(9, 9, [(3, 3)]), rotation=[0, 0, 40], pivot=[-4, 0, 1])
    p.box("flare_r", [4, 0, 1], [9, 9, 0], fan(9, 9, [(3, 3)]), rotation=[0, 0, -40], pivot=[4, 0, 1])
    up = [(0, deg(0)), (0.15, deg(-70)), (0.2, deg(-64)), (0.65, deg(-64)), (1.0, deg(0))]
    spread_l = [(0, [0, 0, 0]), (0.15, [-70, 0, 18]), (0.2, [-64, 0, 15]), (0.65, [-64, 0, 15]), (1.0, [0, 0, 0])]
    spread_r = [(t, [v[0], 0, -v[2]]) for t, v in spread_l]
    p.clip("flare", 1.0, {"flare_c": up, "flare_l": spread_l, "flare_r": spread_r})
    return p.build(32, glow=True)


def detail_quills():
    """Quills: five crossed-plane quills on a thick root pad, stepping down from 9 px at the front to 5 px at the
    back, banded accent and detail with off-white tips and tapered by clear pixels. They lie back at rest and
    bristle upright on flare."""
    p = Part("detail_quills")
    heights = [9, 8, 7, 6, 5]
    zs = [-5, -2.5, 0, 2.5, 5]

    def quill(h):
        def paint(s, u, v, w, hh, d):
            # w or d is 0: a plane 3 wide. Both faces of it: north/south (w=3) or east/west (d=3).
            planes = []
            if w:
                planes = [(u, v), (u + w, v)]
                width = w
            else:
                planes = [(u, v), (u + d, v)]
                width = d
            for (x0, y0) in planes:
                for y in range(h):
                    for x in range(width):
                        # Taper: the top 3 rows are 1 px wide, the rest 3.
                        if y < 3 and x != width // 2:
                            continue
                        if y < 2:
                            s.fixed(x0 + x, y0 + y, TOOTH if y == 0 else HORN_SH)
                        elif (y // 2) % 2 == 0:
                            s.grey(x0 + x, y0 + y, LIGHT if x == 0 else MID, DETAIL)
                        else:
                            s.grey(x0 + x, y0 + y, MID if x == 0 else SHADOW, ACCENT)
        return paint

    for i, (h, z) in enumerate(zip(heights, zs)):
        b = p.bone(f"q{i}", pivot=(0, 0, z), rotation=[55, 0, 0])
        p.box(b, [-1.5, 0, z], [3, h, 0], quill(h))
        p.box(b, [0, 0, z - 1.5], [0, h, 3], quill(h))
    p.box("socket", [-2.5, -1, -6.5], [5, 2, 13], shade(BASE))
    p.clip("flare", 1.0, {f"q{i}": [(0, deg(0)), (0.12, deg(-48)), (0.18, deg(-42)), (0.7, deg(-42)), (1.0, deg(0))]
                          for i in range(5)})
    # The root's box UV block is wider than the quills: pack it on a 64 wide sheet.
    return p.build(64)


def body_plates():
    """Armour plates: four overlapping scutes lying on the back like shingles, stepping down from the shoulders,
    accent shell with a darker rim and a raised detail keel on each. They brace (lift) when the creature attacks."""
    p = Part("body_plates")
    plates = [(12, 6, -8), (11, 6, -3), (10, 5, 2), (8, 4, 6)]  # (width, length, z of the front edge)

    def plate(face, x, y, fw, fh):
        if face == "up":
            edge = x in (0, fw - 1) or y in (0, fh - 1)
            if edge:
                return grey(MID, ACCENT)
            if y == fh - 2:
                return grey(HI, ACCENT)
            return grey(LIGHT, ACCENT)
        if face in ("north", "south", "east", "west"):
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    def keel(face, x, y, fw, fh):
        if face == "up":
            return grey(HI if y == fh - 1 else LIGHT, DETAIL)
        return grey(MID, DETAIL)

    for i, (w, d, z) in enumerate(plates):
        b = p.bone(f"plate{i}", pivot=(0, 0, z + d), rotation=[-8, 0, 0])
        p.box(b, [-w / 2, -1, z], [w, 3, d], shade(ACCENT, override=plate))
        p.box(b, [-1, 2, z + 1], [2, 2, d - 2], shade(DETAIL, override=keel))
    p.clip("brace", 1.0, {f"plate{i}": [(0, deg(0)), (0.2, deg(-14)), (0.6, deg(-14)), (1.0, deg(0))] for i in range(4)})
    return p.build(32)


# ------------------------------------------------------------------------------------------------ arms
# Arms hang from the shoulder (-Y). ik_upper and ik_lower are stretched to the swung arm; the hand bone's pivot is
# the wrist; its -Z (front) is the palm side, and grip_* fingers curl toward it (+X) as the grip closes.

def arm_bones(p, upper=(4, 5, 4), lower=(3, 5, 3), upper_ch=BASE, lower_ch=BASE):
    p.bone("ik_upper")
    p.bone("ik_lower", parent="ik_upper", pivot=(0, -upper[1], 0))
    p.bone("hand", parent="ik_lower", pivot=(0, -upper[1] - lower[1], 0))

    def elbow(face, x, y, fw, fh):
        if face in ("north", "south", "east", "west") and y == 0:
            return grey(SHADOW, lower_ch)  # occlusion under the upper arm
        return None

    p.box("ik_upper", [-upper[0] / 2, -upper[1], -upper[2] / 2], list(upper), shade(upper_ch, top_edge=False))
    p.box("ik_lower", [-lower[0] / 2, -upper[1] - lower[1], -lower[2] / 2], list(lower), shade(lower_ch, top_edge=False, override=elbow))
    return -upper[1] - lower[1]


def arm_claw():
    """A digging arm: a broad 7x2x4 paw with three big hooked off-white claws (2 px, the style's minimum) that curl
    toward the palm as the grip closes."""
    p = Part("arm_claw")
    w = arm_bones(p, (4, 5, 4), (3, 5, 3), BASE, BASE)

    def paw(face, x, y, fw, fh):
        if face == "north":
            return grey(MID if y == 0 else SHADOW, ACCENT)  # the palm pad
        if face == "down":
            return grey(SHADOW, ACCENT)
        return None

    p.box("hand", [-3.5, w - 2, -2], [7, 2, 4], shade(BASE, override=paw))
    for i, x in enumerate((-3.5, -1, 1.5)):
        b = p.bone(f"grip_{i}", parent="hand", pivot=(x + 1, w - 2, -1))
        p.box(b, [x, w - 6, -2], [2, 4, 2], horn())
    p.clip("grip", 1.0, {f"grip_{i}": [(0, deg(15)), (1.0, deg(80))] for i in range(3)})
    return p.build(32)


def arm_pincer():
    """A pincer: the forearm ends in a 6x5x5 claw head (twice the forearm's thickness) with a fixed lower finger
    and a hinged upper finger, both with off-white serrated inner edges. Open as the arm reaches, snapping shut
    on the strike."""
    p = Part("arm_pincer")
    w = arm_bones(p, (4, 5, 4), (3, 5, 3), ACCENT, ACCENT)

    def shell(face, x, y, fw, fh):
        if face in ("east", "west") and y == fh // 2:
            return grey(LIGHT, DETAIL)  # a band across the claw
        return None

    def finger(face, x, y, fw, fh):
        if face == "north" and y >= 1:
            return fix(TOOTH) if y % 2 == 1 else fix(HORN_SH)  # serrations on the inner edge
        if y >= fh - 1 and face != "up":
            return fix(TOOTH)  # the tip
        return None

    def finger_b(face, x, y, fw, fh):
        if face == "south" and y >= 1:
            return fix(TOOTH) if y % 2 == 1 else fix(HORN_SH)
        if y >= fh - 1 and face != "up":
            return fix(TOOTH)
        return None

    p.box("hand", [-3, w - 5, -2.5], [6, 5, 5], shade(ACCENT, override=shell))
    p.box("hand", [-1.5, w - 10, -2.5], [3, 5, 2], shade(DETAIL, override=finger))
    b = p.bone("grip_0", parent="hand", pivot=(0, w - 5, 2))
    p.box(b, [-1.5, w - 10, 0.5], [3, 5, 2], shade(DETAIL, override=finger_b))
    p.clip("grip", 1.0, {"grip_0": [(0, deg(-40)), (1.0, deg(4))]})
    return p.build(32)


def arm_grasper():
    """A hand: a 7x3x3 palm with three stubby 2x2 fingers and off-white nails. The fingers curl in the idle
    sway and close to a fist on the strike."""
    p = Part("arm_grasper")
    w = arm_bones(p, (4, 5, 4), (3, 5, 3), BASE, BASE)

    def palm(face, x, y, fw, fh):
        if face == "north":
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    def fingertip(face, x, y, fw, fh):
        if face == "north" and y == fh - 1:
            return fix(TOOTH)  # nail
        if face == "north":
            return grey(MID, ACCENT)
        return None

    p.box("hand", [-3.5, w - 3, -1.5], [7, 3, 3], shade(BASE, override=palm))
    for i, x in enumerate((-3.5, -1, 1.5)):
        b = p.bone(f"grip_{i}", parent="hand", pivot=(x + 1, w - 3, -0.5))
        p.box(b, [x, w - 6, -1.5], [2, 3, 2], shade(BASE, override=fingertip))
    p.clip("grip", 1.0, {f"grip_{i}": [(0, deg(5 + 5 * i)), (1.0, deg(85))] for i in range(3)})
    return p.build(32)


def mouth_spitter():
    """A spitter: a short, round snout ending in a pursed tube of a spout with a dark bore, over a small jaw and a
    swollen, spotted spit sac under the throat. Bite: the sac squeezes up as the spout kicks; idle: a slow swallow."""
    p = Part("mouth_spitter")
    p.bone("jaw", pivot=(0, 0, 1))
    p.bone("spout", pivot=(0, 1.5, -5))
    p.bone("sac", parent="jaw", pivot=(0, -2, 0))

    def snout(face, x, y, fw, fh):
        if face == "up":
            if y == fh - 1:
                return grey(HI)
            if y == 1 and x in (1, fw - 2):
                return grey(DEEP)  # nostrils
        if face == "north":
            return grey(LIGHT if y == 0 else MID)
        if face == "down":
            return fix(MOUTH)
        return None

    def spout(face, x, y, fw, fh):
        if face == "north":
            if 0 < x < fw - 1 and 0 < y < fh - 1:
                return fix(MOUTH_DEEP)  # the bore
            return grey(HI if y == 0 else LIGHT, DETAIL)  # the pursed rim
        if face in ("up", "east", "west"):
            return grey(LIGHT if (x + y) % 3 else MID, DETAIL)  # ringed lips
        if face == "down":
            return grey(SHADOW, DETAIL)
        return None

    def jaw(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 2 else MOUTH)
        if face in ("north", "east", "west"):
            return grey(MID if y == 0 else SHADOW, ACCENT)
        return None

    def sac(face, x, y, fw, fh):
        # A swollen throat sac with pale spots.
        if (x * 3 + y * 5) % 7 == 0:
            return grey(HI, DETAIL)
        if face == "down":
            return grey(SHADOW, ACCENT)
        return grey(MID if y == 0 else SHADOW, ACCENT)

    p.box("socket", [-3.5, 0, -5], [7, 3, 6], shade(BASE, override=snout))
    p.box("spout", [-1.5, 0, -8], [3, 3, 3], shade(DETAIL, override=spout))
    p.box("jaw", [-3, -2, -4], [6, 2, 5], shade(ACCENT, override=jaw))
    p.box("sac", [-2.5, -5, -3], [5, 3, 4], shade(ACCENT, override=sac))
    p.clip("bite", 1.0, {"spout": [(0, deg(0)), (0.25, deg(8)), (0.4, deg(-14)), (0.6, deg(0)), (1, deg(0))],
                         "sac": [(0, deg(0)), (0.25, deg(-12)), (0.4, deg(10)), (0.6, deg(0)), (1, deg(0))],
                         "jaw": [(0, deg(0)), (0.3, deg(-8)), (0.5, deg(0)), (1, deg(0))]})
    p.clip("idle", 2.0, {"sac": [(0, deg(0)), (0.6, deg(-8)), (1.0, deg(-8)), (1.6, deg(0)), (2.0, deg(0))]})
    return p.build(32)


ALL = [mouth_fangs, mouth_crusher, mouth_beak, mouth_filter, mouth_tusks, mouth_spitter, eyes_compound, eyes_glow, eyes_stalk,
       detail_horns, ears_pointed, ears_round, ears_long, detail_frill, detail_quills, body_plates, arm_claw, arm_pincer, arm_grasper]

if __name__ == "__main__":
    only = set(sys.argv[1:])
    for fn in ALL:
        if not only or fn.__name__ in only:
            fn()
    print("wrote", ROOT)
