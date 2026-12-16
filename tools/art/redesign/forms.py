"""Head forms and torso forms: the parts that change what kind of animal a body is, not what it carries.

The body kit is seven plain boxes (head, neck, chest, hips, three tail pieces) for every creature. These parts sit
on those boxes and change their outline: a cowl flattens and widens a head, a dome raises it, a keel deepens a
chest, a hump or shell changes the back. With the genome's own sliders (length, girth, neck pitch, head size) they
make bodies that no longer share a silhouette.
"""
from kit import (Part, finish, sh, dark, rings, pale_top, under, pl, chain, horn, hornmid, grey, fix,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, SIDES)

# Eyes: the game keeps its existing eye parts (eyes_basic and the head-part eyes); the redesign adds none.

# ------------------------------------------------------------------------------------------------ head forms
# Socket: on the head's surface. +Y outward, -Z toward the snout.

def head_cowl():
    """New. A cowl: a flat plate over the skull that is wider than the head and runs back over the neck in two narrowing
    steps, with a raised rim. It makes a boxy head read as a broad, flat, streamlined one."""
    p = Part("head_cowl")
    p.box("socket", [-6, 0, -4], [12, 1, 6], sh(BASE, lambda f, x, y, fw, fh: grey(SHADOW, DETAIL) if f == "up" and x in (0, fw - 1) else None))
    p.box("socket", [-5, 0, 1], [10, 1, 5], sh(BASE), rotation=[8, 0, 0], pivot=[0, 0, 1])
    p.box("socket", [-3, 0, 5], [6, 1, 5], dark(BASE), rotation=[16, 0, 0], pivot=[0, 0, 5])
    for s in (-1, 1):
        p.box("socket", [s * 6 - 0.5, -3, -3], [1, 3, 4], dark(BASE))  # cheek fairing
        p.box("socket", [s * 4.5 - 0.5, 1, 1], [1, 1, 6], sh(DETAIL), rotation=[10, s * 12, 0], pivot=[s * 4.5, 1, 1])  # rim
    finish(p, "DETAIL", 0.3, "forms", 0.93, 0, False, view="head")


def head_dome():
    """New. A bone dome: three stacked steps of thick skull with a ring of knobs round the back. A butting head."""
    p = Part("head_dome")
    p.box("socket", [-4.5, 0, -4], [9, 2, 8], sh(BASE))
    p.box("socket", [-3.5, 2, -3], [7, 2, 6], sh(ACCENT))
    p.box("socket", [-2.5, 4, -2], [5, 1, 4], sh(ACCENT))
    for x, z in ((-4, 3.5), (-1.5, 4.5), (1.5, 4.5), (4, 3.5), (-5, 0.5), (5, 0.5)):
        p.box("socket", [x - 1, 0.5, z - 1], [2, 2, 2], horn())
    finish(p, "DETAIL", 0.4, "forms", 0.92, 0, False, view="head")


def head_jowls():
    """New. Jowls: a flange of bone and muscle on each side of the jaw that makes the head far wider at the bottom than
    the top, with a knob at the corner."""
    p = Part("head_jowls")
    p.box("socket", [-3, 0, -4], [6, 2, 8], under(BASE, ACCENT))
    p.box("socket", [-2, 2, -3], [4, 1, 6], sh(ACCENT))
    chain(p, "knob", "socket", (0, 2.5, 2), [(2, 2, 2, [30, 0, 0]), (2, 1, 1, [10, 0, 0])], lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.35, "forms", 0.9, 115, True, view="head")


def head_casque():
    """New. A casque: a smooth, narrow crest that starts between the eyes and sweeps back far past the head in four
    steps, like a helmet's comb. It makes a short head read as a long, swept-back one."""
    p = Part("head_casque")
    p.box("socket", [-2, 0, -4], [4, 2, 6], sh(BASE))
    p.bone("c1", pivot=(0, 1, 1), rotation=[14, 0, 0])
    p.box("c1", [-1.5, 1, 0], [3, 3, 6], sh(BASE, lambda f, x, y, fw, fh: grey(LIGHT, DETAIL) if f == "up" and x == fw // 2 else None))
    p.bone("c2", parent="c1", pivot=(0, 3, 5), rotation=[10, 0, 0])
    p.box("c2", [-1, 2, 5], [2, 3, 6], sh(BASE, lambda f, x, y, fw, fh: grey(LIGHT, DETAIL) if f == "up" and x == fw // 2 else None))
    p.bone("c3", parent="c2", pivot=(0, 4, 10), rotation=[8, 0, 0])
    p.box("c3", [-0.5, 3, 10], [1, 2, 5], sh(DETAIL))
    finish(p, "DETAIL", 0.5, "forms", 0.93, 0, False, view="head")


# ------------------------------------------------------------------------------------------------ torso forms
# Socket: on the body's surface (angle 0 is the back, 180 the belly). +Y outward, -Z toward the head.

def torso_keel():
    """New. A deep chest: a keel under the ribs that is deepest behind the forelegs and rises in steps to a tucked
    waist. A runner's or flyer's build."""
    p = Part("torso_keel")
    p.box("socket", [-3.5, 0, -6], [7, 3, 8], under(ACCENT, ACCENT))
    p.box("socket", [-2.5, 3, -5], [5, 2, 5], dark(ACCENT))
    p.box("socket", [-3, 0, 2], [6, 2, 5], sh(ACCENT))
    p.box("socket", [-2, 0, 7], [4, 1, 4], dark(ACCENT))
    p.box("socket", [-1, 4.5, -4], [2, 1, 3], dark(DETAIL))                    # breastbone
    finish(p, "BODY", 0.3, "forms", 0.62, 180, False, view="side")


def torso_hump():
    """New. A shoulder hump: three stacked steps of muscle over the forelegs, leaning forward. A charger's build."""
    p = Part("torso_hump")
    p.bone("hump", pivot=(0, 0, 0), rotation=[-10, 0, 0])
    p.box("hump", [-4.5, 0, -6], [9, 2, 11], sh(BASE))
    p.box("hump", [-3.5, 2, -5], [7, 2, 8], sh(BASE))
    p.box("hump", [-2.5, 4, -4], [5, 2, 5], sh(BASE))
    p.box("hump", [-1, 6, -3.5], [2, 1, 4], sh(DETAIL))
    finish(p, "BODY", 0.4, "forms", 0.64, 0, False, view="side")


def torso_shell():
    """New. A shell: a domed carapace over the whole back in three steps, with a rim of pale-tipped scutes down each
    side."""
    p = Part("torso_shell")

    def scutes(face, x, y, fw, fh):
        if face == "up" and (x % 4 == 0 or y % 4 == 0):
            return grey(SHADOW, DETAIL)
        return None
    p.box("socket", [-7, 0, -9], [14, 2, 18], sh(ACCENT, scutes))
    p.box("socket", [-5.5, 2, -7], [11, 2, 14], sh(ACCENT, scutes))
    p.box("socket", [-3.5, 4, -5], [7, 1, 10], sh(ACCENT, scutes))
    for s in (-1, 1):
        for z in (-7, -2.5, 2, 6.5):
            p.box("socket", [s * 7.5 - 1, -1, z - 1.5], [2, 2, 3], pale_top(DETAIL, 1), rotation=[0, 0, -s * 50], pivot=[s * 7, 0.5, z])
    finish(p, "BODY", 0.4, "forms", 0.48, 0, False, view="body", min_w=64)


def torso_segments():
    """New. Segments: three hard rings round the hindbody, each a top plate and two side plates that overlap the ring
    behind. An insect's or crustacean's build."""
    p = Part("torso_segments")
    for i, z in enumerate((-6, -1.5, 3)):
        b = p.bone(f"ring{i}", pivot=(0, 0, z), rotation=[-7, 0, 0])
        w = 11 - i
        p.box(b, [-w / 2, 0, z], [w, 1, 5], sh(BASE, lambda f, x, y, fw, fh: grey(LIGHT, DETAIL) if f == "up" and y == 0 else None))
        for s in (-1, 1):
            p.box(b, [s * w / 2 - 0.5, -6, z], [1, 7, 5], rings(BASE, ACCENT, 3, 1), rotation=[0, 0, s * 6], pivot=[s * w / 2, 1, z])
    finish(p, "BODY", 0.3, "forms", 0.3, 0, False, view="body", min_w=64)


def torso_ruff():
    """New. A ruff: a collar of long fur round the base of the neck, in two layers, longest under the throat."""
    p = Part("torso_ruff")

    def fur(a, b, na, nb):
        if b == 0 and a % 2 == 0:
            return None
        if b == 1 and a % 4 == 1:
            return None
        return (LIGHT if b >= nb - 2 else MID if (a + b) % 3 else SHADOW, ACCENT)
    for i, (rz, ln) in enumerate(((0, 5), (55, 5), (-55, 5), (110, 6), (-110, 6), (180, 7))):
        b = p.bone(f"tuft{i}", pivot=(0, -4, 0), rotation=[0, 0, rz])
        p.box(b, [-4, 0, 0], [8, ln, 0], pl(fur), rotation=[62, 0, 0], pivot=[0, 0.5, 0])
        p.box(b, [-3, 0, 2], [6, ln - 1, 0], pl(fur), rotation=[70, 0, 0], pivot=[0, 0.5, 2])
    finish(p, "BODY", 0.3, "forms", 0.74, 0, False, view="body", min_w=64)


def torso_belly():
    """New. A belly: a slung paunch under the middle of the body in two steps. A grazer's or a glutton's build."""
    p = Part("torso_belly")
    p.box("socket", [-4.5, 0, -6], [9, 2, 12], under(ACCENT, ACCENT))
    p.box("socket", [-3.5, 2, -4], [7, 2, 8], dark(ACCENT))
    finish(p, "BODY", 0.3, "forms", 0.45, 180, False, view="side")


ALL = [head_cowl, head_dome, head_jowls, head_casque,
       torso_keel, torso_hump, torso_shell, torso_segments, torso_ruff, torso_belly]
