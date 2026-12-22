"""Shared helpers for the part redesign: an output folder outside the mod's resources, a manifest for the review
renderer (src/test/java/dev/primordia/core/RedesignPreview.java), paints, tapered chains, legs and toes.

Design rules every redesigned part follows:
- No part is a single box. Horns, spikes and claws taper in at least two steps (3 px, 2 px, 1 px) and curve.
- Limbs have a thick end and a thin end, a visible joint, and separate clawed toes or fingers.
- Pale horn (off-white) is kept for the tips that should catch the eye: claws, teeth, horn points.
- Parts placed as a mirrored pair are symmetrical left to right in their own frame (the rig turns the second copy
  about the spine rather than flipping it), so pairs curve back and outward only.
"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import make_head_parts as H  # noqa: E402
from make_head_parts import Part, shade, horn, grey, fix, HORN_SH  # noqa: E402,F401
from make_parts import HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, MOUTH, MOUTH_DEEP  # noqa: E402,F401
from make_locomotion import plane  # noqa: E402

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "..")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "primordia", "parts")
MANIFEST_FILE = os.path.join(ROOT, "build", "redesign", "manifest.tsv")
H.ROOT = OUT
MANIFEST = []
SIDES = ("north", "south", "east", "west")


def finish(p, slot, reach, category, seg=0.5, angle=0, mirror=False, view="body", diet="NONE", min_w=32, glow=False, roll=0):
    """Writes the part and lists it for the review sheets (where it sits on the plain body, and the camera)."""
    p.build(min_w, glow=glow)
    MANIFEST.append("\t".join(str(v) for v in (p.name, slot, reach, diet, category, seg, angle, 1 if mirror else 0, view, len(p.cubes), roll)))


def write_manifest():
    os.makedirs(os.path.dirname(MANIFEST_FILE), exist_ok=True)
    with open(MANIFEST_FILE, "w") as f:
        f.write("\n".join(MANIFEST) + "\n")


# ------------------------------------------------------------------------------------------------ paints

def sh(ch=BASE, ov=None, top=True):
    return shade(ch, top_edge=top, override=ov)


def dark(ch=BASE):
    """One step darker all round: for undersides, inner pieces and anything that should sit back."""
    def o(face, x, y, fw, fh):
        if face == "up":
            return grey(MID, ch)
        if face == "down":
            return grey(DEEP, ch)
        return grey(SHADOW if y < fh - 1 or fh < 2 else DEEP, ch)
    return sh(ch, o)


def rings(ch, ch2, period=3, phase=0):
    """Bands of a second colour round the sides (bone rings, scale rows, wrappings)."""
    def o(face, x, y, fw, fh):
        if face in SIDES and (y + phase) % period == 0:
            return grey(MID if y == 0 else SHADOW, ch2)
        return None
    return sh(ch, o)


def pale_top(ch, n=1):
    """A coloured spike whose top n rows are pale horn."""
    def o(face, x, y, fw, fh):
        if face == "up" or (face in SIDES and y < n):
            return fix(TOOTH)
        return None
    return sh(ch, o)


def front_tip(ch, n=1, tip=TOOTH):
    """A piece lying along -Z (toes, tail spikes) whose front n pixels are a pale claw."""
    def o(face, x, y, fw, fh):
        if face == "north" or (face == "up" and y >= fh - n) or (face == "down" and y < n) \
                or (face == "east" and x >= fw - n) or (face == "west" and x < n):
            return fix(tip if face != "down" else HORN_SH)
        return None
    return sh(ch, o)


def under(ch, ch2):
    """Countershading: the lower half of the sides and the underside take a second colour."""
    def o(face, x, y, fw, fh):
        if face == "down":
            return grey(SHADOW, ch2)
        if face in SIDES and y >= (fh + 1) // 2:
            return grey(MID if y < fh - 1 else SHADOW, ch2)
        return None
    return sh(ch, o)


HORN_DARK, HORN_ROOT, NOSE = (0x6B, 0x5E, 0x4C), (0x8F, 0x80, 0x66), (0x2A, 0x26, 0x2B)


def hornroot(ringed=True):
    """The thick end of a horn: darker horn with growth rings. Horn keeps its own colours whatever the body's paint,
    so a creature's weapons always read as bone against its hide."""
    def o(face, x, y, fw, fh):
        if face == "up":
            return fix(HORN_ROOT)
        if face == "down":
            return fix(HORN_DARK)
        return fix(HORN_DARK if (ringed and y % 2 == 1) or y == fh - 1 else HORN_ROOT)
    return sh(BASE, o)


def hornmid():
    def o(face, x, y, fw, fh):
        return fix(HORN_SH if face != "down" and not (face in SIDES and y == fh - 1) else HORN_ROOT)
    return sh(BASE, o)


def horn3(i, n):
    """Chain paint: dark ringed root, mid horn, pale tip."""
    return hornroot() if i == 0 and n > 2 else horn() if i == n - 1 else hornmid()


def flat(rgb):
    return lambda s, u, v, w, h, d: H.paint_cube(s, u, v, w, h, d, BASE, override=lambda *a: fix(rgb))


def pl(fn, glow=None):
    """A zero-thickness plane painted by fn(a, b, na, nb) (see make_locomotion.plane)."""
    return lambda s, u, v, w, h, d: plane(s, u, v, [w, h, d], fn, glow)


# ------------------------------------------------------------------------------------------------ shapes

def chain(p, name, parent, base, segs, paint, sign=1, overlap=0.5):
    """A tapering, curving run of boxes: straight along +Y (or -Y) at rest, each on its own bone turned at its joint.

    segs: (length, width, depth, [rx, ry, rz]); paint(i, n) gives each segment's paint. Returns the last bone."""
    x, y, z = base
    n = len(segs)
    for i, (ln, w, d, rot) in enumerate(segs):
        b = p.bone(f"{name}{i}", parent=parent, pivot=(x, y, z), rotation=rot)
        p.box(b, [x - w / 2, y if sign > 0 else y - ln, z - d / 2], [w, ln, d], paint(i, n))
        parent = b
        y += sign * (ln - overlap)
    return parent


def chain_z(p, name, parent, base, segs, paint, overlap=0.5):
    """As chain, but running along -Z (tails): segs are (length, width, height, rot)."""
    x, y, z = base
    n = len(segs)
    for i, (ln, w, h, rot) in enumerate(segs):
        b = p.bone(f"{name}{i}", parent=parent, pivot=(x, y, z), rotation=rot)
        p.box(b, [x - w / 2, y - h / 2, z - ln], [w, h, ln], paint(i, n))
        parent = b
        z -= ln - overlap
    return parent, z


def horn_paint(ch=DETAIL, pale_from=1):
    """Chain paint for horns: coloured at the root, pale horn from segment pale_from on."""
    return lambda i, n: horn() if i >= pale_from else sh(ch)


def leg_bones(p, up, lo, up_paint=None, lo_paint=None):
    """The three IK bones with their main boxes (thigh, shin). Returns the knee's y: riders on the shin measure from it."""
    p.bone("ik_upper")
    p.bone("ik_lower", parent="ik_upper", pivot=(0, -up[1], 0))
    p.bone("ik_foot", parent="ik_lower", pivot=(0, -up[1] - lo[1], 0))
    p.box("ik_upper", [-up[0] / 2, -up[1], -up[2] / 2], list(up), up_paint or sh(BASE, top=False))
    p.box("ik_lower", [-lo[0] / 2, -up[1] - lo[1], -lo[2] / 2], list(lo), lo_paint or dark(BASE))
    return -up[1]


def toes(p, xs, length=3, z0=-1, y=0, splay=14, w=1, h=1, claw=1, ch=BASE):
    """Separate clawed toes on the foot bone, fanned out from the middle. The foot's ground is y = 0."""
    mid = sum(xs) / len(xs)
    for x in xs:
        yaw = -splay * (x - mid) / max(0.5, max(abs(v - mid) for v in xs)) if len(xs) > 1 else 0
        p.box("ik_foot", [x - w / 2, y, z0 - length], [w, h, length], front_tip(ch, claw),
              rotation=[0, yaw, 0] if abs(yaw) > 0.1 else None, pivot=[x, y, z0])


def gable(p, bone, z, depth, half, thick, pitch, paint, crest=2.0, inset=0.0):
    """Two slabs leaning on each other along the spine like a roof, so a back cover follows a round body instead of
    lying on it as one flat board. crest is the height of the ridge line; inset leaves a gap between the two."""
    for s in (-1, 1):
        x = inset if s > 0 else -half - inset
        p.box(bone, [x, crest - thick, z], [half, thick, depth], paint, rotation=[0, 0, -s * pitch], pivot=[0, crest, z])


def shard(p, name, parent, base, paint, length=4, w=2, lean=(0, 0, 0)):
    """A standing spike in two steps, w px at the root and w - 1 at the point."""
    chain(p, name, parent, base, [(length - length // 2, w, w, list(lean)), (length // 2 + 1, max(1, w - 1), max(1, w - 1), [lean[0] * 0.5, 0, 0])],
          lambda i, n: paint)
