"""Sculpted bodies ("kits"): whole hand-built torsos, necks, heads and tails for the creatures of other planets, drawn
in place of the seven plain boxes of the body kit (src/main/java/dev/primordia/core/look/BodyKit.java).

What the best creature mods do, and this follows:
- A silhouette first: one or two features pushed far (a crest, a hump, a hood), read at a glance from any side.
- Few cubes on the limbs and trunk, many on the head: brow, cheeks, muzzle, jaw, ears each a piece, some turned a
  few degrees so no outline is a plain box.
- Planes with clear pixels for what is thin: fur tufts, fins, frills, whiskers, membranes.
- Skin painted as one surface: lit from above, the front lighter than the back, a pale belly, a darker back, marks
  that run on from one cube to the next, and no noise. Colours come from three ramps and a few fixed ones.

A kit is drawn in groups, one for each box it replaces: tail3, tail2, tail1, hips, chest, neck, head. A group is
drawn about the middle of its box. Its pieces are given the way the creature stands: x to its right, y up, z toward
its back (-z is its front), in pixels from that middle. A group of an upright body is laid along the spine by this
module, so an upright chest is still drawn standing.

Painting is done in the creature's own space, not per cube: a material is a function of where a pixel is on the body
and which way it faces, so a belly line or a stripe crosses cube edges as on a painted model.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import Part, finish, BASE, ACCENT, DETAIL, TOOTH, HORN_SH  # noqa: E402,F401
from make_parts import faces  # noqa: E402

GREYS = (240, 190, 140, 95, 55)
GROUPS = ("tail3", "tail2", "tail1", "hips", "chest", "neck", "head")

# Fixed colours shared by every kit.
BONE = ((0xF3, 0xEA, 0xD0), (0xDD, 0xCF, 0xAC), (0xB8, 0xA7, 0x84), (0x8F, 0x80, 0x66), (0x6B, 0x5E, 0x4C))
GUM = ((0xB8, 0x55, 0x60), (0x8E, 0x3B, 0x4A), (0x5A, 0x21, 0x33), (0x2E, 0x10, 0x1C))
DARK = ((0x7A, 0x70, 0x7C), (0x5E, 0x56, 0x62), (0x46, 0x3F, 0x4A), (0x30, 0x2B, 0x35), (0x22, 0x1E, 0x26))


def grey_of(tone):
    """The grey for a tone 0 (highlight) .. 4 (deep), in half steps: the look turns it into one of nine colours."""
    t = max(0.0, min(4.0, round(tone * 2) / 2.0))
    i = int(math.floor(t))
    if i >= 4:
        return GREYS[4]
    return int(round(GREYS[i] + (GREYS[i + 1] - GREYS[i]) * (t - i)))


def hash2(*v):
    """A steady pseudo-random number 0..1 for whole numbers: marks land in the same place every run."""
    h = 0x9E3779B9
    for a in v:
        h = (h ^ (int(a) & 0xFFFFFFFF)) * 0x85EBCA6B & 0xFFFFFFFF
        h ^= h >> 13
        h = h * 0xC2B2AE35 & 0xFFFFFFFF
        h ^= h >> 16
    return h / 4294967296.0


class Px:
    """One pixel being painted: where it is on the body (x, y, z in pixels, y up, -z the front), which way it faces
    (n), how lit it is by default (tone), the piece it is on (tag, bone, group) and how far down that piece it is
    (down, 0 at its top to 1 at its bottom) and in from each edge of its face (fx, fy, fw, fh)."""
    __slots__ = ("x", "y", "z", "n", "tone", "tag", "bone", "group", "down", "fx", "fy", "fw", "fh", "face", "lx", "ly", "lz", "size")


def default_tone(n, down, tall):
    """Light from above and a little from the front. Sides go from a lit top row to a shaded foot."""
    nx, ny, nz = n
    if ny > 0.5:
        return 1.0
    if ny < -0.5:
        return 3.0
    t = 1.75 if nz < -0.5 else 2.5 if nz > 0.5 else 2.0
    if tall >= 3:
        if down * tall < 1:
            t -= 0.5
        elif down * tall > tall - 1:
            t += 0.5
    return t


def out(res, sheet, px, py):
    """Puts a material's answer on the sheet: None clear, (tone, channel), ("fix", rgb), ("lit", rgb, alpha) or
    ("glow", tone, channel, alpha)."""
    if res is None:
        sheet.clear(px, py)
    elif res[0] == "fix":
        sheet.fixed(px, py, tuple(res[1]))
    elif res[0] == "lit":
        sheet.fixed(px, py, tuple(res[1]))
        sheet.glow.putpixel((px, py), (255, 255, 255, res[2]))
    elif res[0] == "glow":
        sheet.grey(px, py, grey_of(res[1]), res[2])
        sheet.glow.putpixel((px, py), (255, 255, 255, res[3]))
    else:
        sheet.grey(px, py, grey_of(res[0]), res[1])


def ramp(colours, tone):
    """A fixed colour ramp (lightest first) read at a tone 0..4."""
    i = int(round(max(0.0, min(4.0, tone)) / 4.0 * (len(colours) - 1)))
    return ("fix", colours[i])


class Sculpt:
    """A model painted in the creature's own space. Sub-classed by Kit (bodies) and used plain for limbs."""

    def __init__(self, name, material):
        self.p = Part(name)
        self.material = material
        self.spaces = {"socket": ("level", (0, 0, 0))}  # bone -> (how it lies, where its middle is on the body)
        self.solid = []

    def check(self):
        """Warns of two cubes of one bone with faces in the same plane: they flicker where they overlap."""
        for i, (g1, b1, lo1, hi1) in enumerate(self.solid):
            for g2, b2, lo2, hi2 in self.solid[i + 1:]:
                if b1 != b2:
                    continue
                for ax in range(3):
                    o1, o2 = [(ax + 1) % 3, (ax + 2) % 3]
                    if min(hi1[o1], hi2[o1]) - max(lo1[o1], lo2[o1]) <= 0 or min(hi1[o2], hi2[o2]) - max(lo1[o2], lo2[o2]) <= 0:
                        continue
                    if b1 in ("ik_upper", "ik_lower") and (i == 0 or ax == 1):
                        continue   # the stretched bone itself, and tops that are inside the body
                    low = abs(lo1[ax] - lo2[ax]) < 1e-6 and not (b1 == "ik_foot" and ax == 1)
                    if low or abs(hi1[ax] - hi2[ax]) < 1e-6:
                        print(f"  {self.p.name}: faces in one plane on {b1}: {lo1}-{hi1} and {lo2}-{hi2}")

    def space(self, bone):
        return self.spaces[bone]

    def bone(self, name, parent="socket", pivot=(0, 0, 0), rot=None):
        lie, origin = self.spaces[parent]
        self.spaces[name] = (lie, origin)
        self.p.bone(name, parent=parent, pivot=self.pt(lie, pivot), rotation=self.turn(lie, rot))
        return name

    @staticmethod
    def pt(lie, v):
        """A point given standing, in the model's own axes: an upright group is laid along -Z (toward the head)."""
        x, y, z = v
        return [x, z, -y] if lie == "upright" else [x, y, z]

    @staticmethod
    def turn(lie, rot):
        if not rot:
            return None
        rx, ry, rz = rot
        return [rx, rz, -ry] if lie == "upright" else [rx, ry, rz]

    def box(self, bone, at, size, tag="skin", rot=None, pivot=None, mat=None):
        """A cube: at is its low corner (least x, y and z) standing, size is (across, tall, long)."""
        lie, origin = self.spaces[bone]
        x, y, z = at
        w, h, d = size
        if lie == "upright":
            o, s = [x, z, -(y + h)], [w, d, h]
        else:
            o, s = [x, y, z], [w, h, d]
        material = mat or self.material
        if not rot and w and h and d:
            self.solid.append((self.group_of(bone), bone, tuple(o), tuple(o[i] + s[i] for i in range(3))))

        def paint(sheet, u, v, mw, mh, md, o=o, s=s):
            x0, y0, z0 = o
            x1, y1, z1 = x0 + s[0], y0 + s[1], z0 + s[2]
            for face, (fx0, fy0, fw, fh) in faces(u, v, mw, mh, md).items():
                for fy in range(fh):
                    for fx in range(fw):
                        if face == "north":
                            m, n = (x1 - fx - .5, y1 - fy - .5, z0), (0, 0, -1)
                        elif face == "south":
                            m, n = (x0 + fx + .5, y1 - fy - .5, z1), (0, 0, 1)
                        elif face == "east":
                            m, n = (x1, y1 - fy - .5, z1 - fx - .5), (1, 0, 0)
                        elif face == "west":
                            m, n = (x0, y1 - fy - .5, z0 + fx + .5), (-1, 0, 0)
                        elif face == "up":
                            m, n = (x1 - fx - .5, y1, z1 - fy - .5), (0, 1, 0)
                        else:
                            m, n = (x1 - fx - .5, y0, z0 + fy + .5), (0, -1, 0)
                        if lie == "upright":  # back to standing
                            m, n = (m[0], -m[2], m[1]), (n[0], -n[2], n[1])
                        c = Px()
                        c.lx, c.ly, c.lz = m
                        c.x, c.y, c.z = m[0] + origin[0], m[1] + origin[1], m[2] + origin[2]
                        c.n, c.tag, c.bone, c.group = n, tag, bone, self.group_of(bone)
                        c.down = (y + h - m[1]) / h if h else 0
                        c.tone = default_tone(n, c.down, h)
                        c.fx, c.fy, c.fw, c.fh, c.face, c.size = fx, fy, fw, fh, face, (w, h, d)
                        out(material(c), sheet, fx0 + fx, fy0 + fy)
        self.p.box(bone, o, s, paint, rotation=self.turn(lie, rot), pivot=self.pt(lie, pivot) if pivot else None)

    def group_of(self, bone):
        return bone

    def plane(self, bone, at, size, rows, legend, rot=None, pivot=None, flip=False):
        """A flat piece with clear pixels, drawn from rows of letters (top row first). size has one zero: the thin
        way. A plane across the body (zero long) or one lying flat (zero tall) is drawn with the creature's right
        at the left of each row (and, lying flat, its front at the top); one standing along the body (zero across)
        with its front at the left. legend maps
        a letter to a material answer; a space or a dot is clear. flip turns the rows end for end."""
        lie, origin = self.spaces[bone]
        x, y, z = at
        w, h, d = size
        if flip:
            rows = [r[::-1] for r in rows]
        if lie == "upright":
            o, s = [x, z, -(y + h)], [w, d, h]
        else:
            o, s = [x, y, z], [w, h, d]

        def at_rc(r, c):
            if r < 0 or r >= len(rows) or c < 0 or c >= len(rows[r]):
                return None
            return legend.get(rows[r][c])

        def paint(sheet, u, v, mw, mh, md):
            f = faces(u, v, mw, mh, md)
            # (face, how a face pixel maps to (row, column) of the drawing), for the model's own thin axis.
            if mw == 0:      # the model's x is thin
                if lie == "upright":   # stands along the body: model z is -standing y, model y is standing z (the back)
                    todo = [("east", lambda cx, cy: (md - 1 - cx, mh - 1 - cy)), ("west", lambda cx, cy: (cx, mh - 1 - cy))]
                else:
                    todo = [("east", lambda cx, cy: (cy, md - 1 - cx)), ("west", lambda cx, cy: (cy, cx))]
            elif mh == 0:    # the model's y is thin: lies flat, or on an upright body stands across it
                todo = [("up", lambda cx, cy: (md - 1 - cy, cx)), ("down", lambda cx, cy: (cy, cx))]
            else:            # the model's z is thin: stands across, or on an upright body lies flat
                if lie == "upright":
                    todo = [("north", lambda cx, cy: (mh - 1 - cy, cx)), ("south", lambda cx, cy: (mh - 1 - cy, mw - 1 - cx))]
                else:
                    todo = [("north", lambda cx, cy: (cy, cx)), ("south", lambda cx, cy: (cy, mw - 1 - cx))]
            for face, to in todo:
                fx0, fy0, fw, fh = f[face]
                for cy in range(fh):
                    for cx in range(fw):
                        r, c = to(cx, cy)
                        out(at_rc(r, c), sheet, fx0 + cx, fy0 + cy)
        self.p.box(bone, o, s, paint, rotation=self.turn(lie, rot), pivot=self.pt(lie, pivot) if pivot else None)

    def clip(self, name, length, tracks, loop=False):
        """Clip rotations are in the model's own axes: for a bone of an upright group, give them through turn()."""
        self.p.clip(name, length, tracks, loop)


class Kit(Sculpt):
    """A sculpted body. group() opens one of the seven groups; at is where its middle stands on the body in pixels
    (y from the ground, z toward the back), so marks painted by height or along the body line up between groups."""

    def __init__(self, name, material):
        super().__init__("kit_" + name, material)
        self.groups = {}

    def group(self, name, at=(0, 0, 0), upright=False):
        assert name in GROUPS, name
        self.spaces[name] = ("upright" if upright else "level", at)
        self.p.bone(name)
        self.groups[name] = name
        return name

    def bone(self, name, parent, pivot=(0, 0, 0), rot=None):
        b = super().bone(name, parent, pivot, rot)
        self.groups[name] = self.groups[parent]
        return b

    def group_of(self, bone):
        return self.groups.get(bone, bone)

    def eye(self, at, rot=None, name="at_eye"):
        """Where the right eye goes on the head (its mirror image is drawn too, unless x is 0), and which way it
        faces: an eye part's front is -z."""
        self.p.bone(name, parent="head", pivot=list(at), rotation=list(rot) if rot else None)

    def finish(self, glow=False):
        self.check()
        finish(self.p, "BODY", 0.3, "alien", 0.5, 0, False, min_w=64, glow=glow)


# ------------------------------------------------------------------------------------------------ materials

def horn_mat(c, dark_root=0.0):
    """Bone, horn, claws and teeth keep their own colours whatever the hide, so weapons read against it."""
    return ramp(BONE, c.tone + dark_root)


def fur_stroke(c, period=3, chance=0.45, salt=0):
    """Fur as a few short downward strokes a half tone darker, never a speckle: -0.5, 0 or +0.5 to add to a tone."""
    if abs(c.n[1]) > 0.5:
        col, row = math.floor(c.x), math.floor(c.z)
        h = hash2(col // 2, row // 3, salt)
        return 0.5 if h < chance * 0.5 and row % 3 != 0 else 0
    col = math.floor(c.x if abs(c.n[2]) > 0.5 else c.z)
    row = math.floor(c.y) + int(hash2(col, salt, 3) * 5)     # each column of hair starts at its own height
    h = hash2(col, row // 5, salt)
    if h < chance and row % 5 in (1, 2):
        return 0.5
    return 0


def scale_rows(c, period=3):
    """Rows of scales or plates: a dark line every few pixels along the body, stepped half a scale on alternate rows."""
    if abs(c.n[1]) > 0.5:
        a, b = math.floor(c.z), math.floor(c.x)
    elif abs(c.n[0]) > 0.5:
        a, b = math.floor(c.z), math.floor(c.y)
    else:
        a, b = math.floor(c.y), math.floor(c.x)
    return 0.5 if (a + (period // 2 if (b // period) % 2 else 0)) % period == 0 else 0


def band(v, lo, hi):
    return lo <= v < hi


def material(belly=None, marks=None, tex=None):
    """The usual hide. A piece's tag says what it is made of: skin (the hide: belly(c) and marks(c) say where the
    pale and the marked parts are), belly and mark (always pale or marked), horn, claw, tooth, gum (inside a
    mouth), dark (a nose, lips, pads) and glow (lit in the creature's own colour). tex(c, channel) adds to the tone."""
    def m(c):
        tag = c.tag
        if tag in ("horn", "claw", "tooth"):
            return ramp(BONE, c.tone + (0.6 if tag == "horn" and c.down > 0.6 else 0) - (0.5 if tag == "tooth" else 0))
        if tag == "gum":
            return ramp(GUM, c.tone - 0.5)
        if tag == "dark":
            return ramp(DARK, c.tone - 0.5)
        if tag == "glow":
            return ("glow", max(0.0, c.tone - 1.5), DETAIL, 210)
        ch = BASE
        if tag == "belly" or (tag == "skin" and belly and belly(c)):
            ch = ACCENT
        if tag == "mark" or (tag == "skin" and marks and marks(c)):
            ch = DETAIL
        t = c.tone + (tex(c, ch) if tex else 0) + (grain(c) if ch == BASE else 0)
        return (t, ch)
    return m


def grain(c):
    """The hide is never one flat colour: patches two or three pixels across sit half a tone darker or lighter, the
    way a hand-painted texture clusters its tones. It is steady in the creature's own space, so it runs across seams."""
    x, y, z = math.floor(c.x), math.floor(c.y), math.floor(c.z)
    if abs(c.n[1]) > 0.5:
        a, b, k = x, z, 1
    elif abs(c.n[0]) > 0.5:
        a, b, k = z, y, 2
    else:
        a, b, k = x, y, 3
    row = b // 2
    h = hash2((a + (row * 5) % 3) // 3, row, k, 77)
    return 0.5 if h < 0.14 else 0


def over(base, fn):
    """A material with some pixels of its own: fn(c) answers for those and gives None for the rest."""
    def m(c):
        r = fn(c)
        return base(c) if r is None else r
    return m


def mirror(sc, bone, at, size, tag="skin", rot=None, pivot=None, mat=None):
    """A piece and its mirror image on the other side of the body."""
    sc.box(bone, at, size, tag, rot, pivot, mat)
    x, y, z = at
    sc.box(bone, (-x - size[0], y, z), size, tag, [rot[0], -rot[1], -rot[2]] if rot else None,
           (-pivot[0], pivot[1], pivot[2]) if pivot else None, mat)


# ------------------------------------------------------------------------------------------------ limbs

def leg(name, m, up, lo):
    """A leg in the making: the thigh and shin boxes that stretch to the solved leg, (across, tall, long). More boxes
    on ik_upper and ik_lower ride along at their own size; ik_foot stands on y = 0, and its first box sets how high
    the ankle is. x is outward, y up from the hip at 0, -z the front."""
    s = Sculpt(name, m)
    s.bone("ik_upper")
    s.bone("ik_lower", "ik_upper", (0, -up[1], 0))
    s.bone("ik_foot", "ik_lower", (0, -up[1] - lo[1], 0))
    s.box("ik_upper", (-up[0] / 2, -up[1], -up[2] / 2), up)
    s.box("ik_lower", (-lo[0] / 2, -up[1] - lo[1], -lo[2] / 2), lo, "shin")
    s.knee = -up[1]
    return s


def leg_done(s, reach, glow=False):
    s.check()
    finish(s.p, "LEG", reach, "alien", view="side", glow=glow)


def arm(name, m, up, lo):
    """An arm in the making: upper and lower arm boxes that stretch between shoulder, elbow and wrist. Boxes on
    ik_upper_plus and ik_lower_plus ride along; the hand hangs below the wrist (s.wrist), its palm toward -z, and
    bones named grip_* close with the grip clip."""
    s = Sculpt(name, m)
    s.bone("ik_upper")
    s.bone("ik_lower", "ik_upper", (0, -up[1], 0))
    s.bone("hand", "ik_lower", (0, -up[1] - lo[1], 0))
    s.bone("ik_upper_plus", "ik_upper")
    s.bone("ik_lower_plus", "ik_lower")
    s.box("ik_upper", (-up[0] / 2, -up[1], -up[2] / 2), up)
    s.box("ik_lower", (-lo[0] / 2, -up[1] - lo[1], -lo[2] / 2), lo, "shin")
    s.elbow, s.wrist = -up[1], -up[1] - lo[1]
    return s


def arm_done(s, reach, glow=False):
    s.check()
    finish(s.p, "ARM", reach, "alien", 0.8, 105, True, glow=glow)


def limb_material(lower=None, tex=None):
    """A hide for limbs: lower(c) says where the far end takes the mark colour (a sock, a glove); the tag shin
    is the lower bone, which sits a little darker under the one above."""
    def marks(c):
        return lower(c) if lower else False
    base = material(None, marks, tex)

    def m(c):
        if c.tag == "shin":
            c.tag = "skin"
            r = base(c)
            return (r[0] + (0.5 if c.down * c.size[1] < 1 else 0), r[1]) if len(r) == 2 else r
        return base(c)
    return m
