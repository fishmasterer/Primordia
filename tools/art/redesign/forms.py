"""Eyes, head forms and torso forms: the parts that change what kind of animal a body is, not what it carries.

The body kit is seven plain boxes (head, neck, chest, hips, three tail pieces) for every creature. These parts sit
on those boxes and change their outline: a cowl flattens and widens a head, a dome raises it, a keel deepens a
chest, a hump or shell changes the back. With the genome's own sliders (length, girth, neck pitch, head size) they
make bodies that no longer share a silhouette.
"""
from kit import (Part, finish, sh, dark, rings, pale_top, under, pl, chain, horn, hornmid, grey, fix,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, SIDES)
from make_parts import faces, SCLERA, PUPIL

FRAMES = ["open", "half", "closed", "happy", "angry"]

# ------------------------------------------------------------------------------------------------ eyes
# Drawn as the creature's right eye seen from the front: column 0 is the outer side, the last column the nose side.
# P pupil, H catchlight, W white, I iris (accent, may glow), i iris shadow, L lid, D dark skin, S skin shadow,
# K lash line, . clear. Each eye box holds the five expression frames side by side.


def paint_rows(s, x0, y0, rows, glow):
    for y, row in enumerate(rows):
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
                if glow:
                    s.glow.putpixel((px, py), (255, 255, 255, 70))
            elif c == "B":      # a bead of warm light, whatever the creature's colours
                s.fixed(px, py, (0xFF, 0xE9, 0xA8))
                s.glow.putpixel((px, py), (255, 233, 168, 200))
            elif c == "A":      # an amber iris, whatever the creature's colours: a warm eye reads on any hide
                s.fixed(px, py, (0xF2, 0xB6, 0x32))
            elif c == "a":
                s.fixed(px, py, (0xB8, 0x74, 0x1E))
            elif c == "i":
                s.grey(px, py, MID, DETAIL)
            elif c == "L":
                s.grey(px, py, MID, BASE)
            elif c == "D":
                s.grey(px, py, DEEP, BASE)
            elif c == "S":
                s.grey(px, py, SHADOW, BASE)
            elif c == "K":
                s.grey(px, py, DEEP, DETAIL)


def eye_box(p, origin, frames, stride, v, glow=False, side_faces=False):
    """One eye box under the eye bone, its five frames painted from frames[name] (rows of the codes above)."""
    h, w = len(frames["open"]), len(frames["open"][0])
    size = [1, h, w] if side_faces else [w, h, 1]

    def paint(s, u, vv, ww, hh, d):
        for f, name in enumerate(FRAMES):
            fc = faces(u + f * stride, vv, ww, hh, d)
            for face in (("east", "west") if side_faces else ("north",)):
                rows = frames.get(name, frames["open"])
                if face == "east":
                    rows = [r[::-1] for r in rows]
                paint_rows(s, fc[face][0], fc[face][1], rows, glow)
    p.box("eye", origin, size, paint, uv=[0, v])


def lids(open_rows, closed_row, lid="L"):
    """The five frames from an open eye: half lowers the lid one row, closed and happy leave a lash line, angry
    slants the lid down toward the nose."""
    h, w = len(open_rows), len(open_rows[0])
    half = [lid * w if y == 0 or (y == 1 and h > 2) else r for y, r in enumerate(open_rows)]
    shut = ["." * w if y != closed_row else "K" * w for y in range(h)]
    happy = ["." * w if y not in (closed_row - 1, closed_row) else
             ("." + "K" * (w - 2) + "." if y == closed_row - 1 else "K" + "." * (w - 2) + "K") for y in range(h)]
    angry = [lid * w if y == 0 else (r[:w - 2] + lid * 2 if y == 1 else r) for y, r in enumerate(open_rows)]
    return {"open": open_rows, "half": half, "closed": shut, "happy": happy, "angry": angry}


def eye_part(name, stride):
    p = Part(name)
    p.bone("eye")
    p.extra["primordia:frames"] = [stride, 64]      # one pupil row: the frames never shift down
    return p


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


ALL = [head_dome, head_jowls, head_casque,
       torso_keel, torso_ruff]
