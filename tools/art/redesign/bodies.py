"""Redesigned back and body details, and tail ends."""
import math

from kit import (hornroot, hornmid, horn3, Part, finish, sh, dark, rings, pale_top, front_tip, under, pl, chain, chain_z, horn, grey, fix,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, SIDES)

# ------------------------------------------------------------------------------------------------ back and body
# Socket: on the body's surface. +Y outward, -Z toward the head.


def spikes_back():
    """A row of five back spikes on a raised ridge, tallest in the middle, each a thick root and a pale swept tip."""
    p = Part("spikes_back")
    p.box("socket", [-1, -0.5, -8], [2, 1, 16], sh(BASE))
    for i, (z, h) in enumerate(((-6, 4), (-3, 6), (0, 7), (3, 6), (6, 4))):
        chain(p, f"spike{i}_", "socket", (0, 0, z), [(h // 2 + 1, 2, 2, [24, 0, 0]), (h - h // 2, 1, 1, [20, 0, 0])],
              lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.45, "back", 0.5, 0, False)


def detail_quills():
    """A mane of quills: nine thin banded quills in three rows, laid back at rest, fanning out sideways, bristling upright
    to threaten."""
    p = Part("detail_quills")
    p.box("socket", [-2.5, -0.5, -6], [5, 1, 12], sh(BASE))
    clips = {}
    i = 0
    for z, ln in ((-4.5, 10), (-1, 9), (2.5, 8)):
        for x in (-1.5, 0, 1.5):
            b = p.bone(f"q{i}", pivot=(x, 0, z), rotation=[56 + abs(x) * 4, 0, -x * 16])
            p.box(b, [x - 0.5, 0, z - 0.5], [1, ln - (2 if x else 0), 1],
                  sh(ACCENT, lambda f, xx, y, fw, fh: fix(TOOTH) if f == "up" or y < 2 else grey(SHADOW, DETAIL) if (y // 2) % 2 else None))
            clips[f"q{i}"] = [(0, [0, 0, 0]), (0.12, [-46, 0, 0]), (0.18, [-40, 0, 0]), (0.7, [-40, 0, 0]), (1.0, [0, 0, 0])]
            i += 1
    p.clip("flare", 1.0, clips)
    finish(p, "DETAIL", 0.45, "back", 0.6, 0, False)


def body_plates():
    """Armour: three overlapping scutes along the back, each a top plate with skirts down both flanks, its rear edge
    lifted over the next, and a keel spike on top."""
    p = Part("body_plates")
    for i, z in enumerate((-7, -2, 3)):
        b = p.bone(f"plate{i}", pivot=(0, 0, z), rotation=[-9, 0, 0])
        p.box(b, [-5.5, 0, z], [11, 1, 6], sh(ACCENT, lambda f, x, y, fw, fh: grey(SHADOW, DETAIL) if f == "up" and y == 0 else None))
        for s in (-1, 1):
            p.box(b, [s * 5.5 - 0.5, -3, z + 0.5], [1, 4, 5], dark(ACCENT), rotation=[0, 0, s * 14], pivot=[s * 5.5, 1, z])
        p.box(b, [-1, 1, z + 2], [2, 1, 3], sh(DETAIL))
        p.box(b, [-0.5, 1.5, z + 3.5], [1, 2, 1], horn(), rotation=[30, 0, 0], pivot=[0, 2, z + 4])
    p.clip("brace", 1.0, {f"plate{i}": [(0, [0, 0, 0]), (0.2, [-10, 0, 0]), (0.8, [-10, 0, 0]), (1, [0, 0, 0])] for i in range(3)})
    finish(p, "BODY", 0.3, "back", 0.5, 0, False, min_w=64)


def shoulder_spurs():
    """New. Shoulder spurs: one long hooked spur and a short one behind it, standing out from the shoulder."""
    p = Part("shoulder_spurs")
    p.box("socket", [-2, -0.5, -2], [4, 1, 6], sh(ACCENT))
    chain(p, "spur", "socket", (0, 0, 0), [(3, 3, 3, [26, 0, 0]), (4, 2, 2, [24, 0, 0]), (3, 1, 1, [22, 0, 0])], horn3)
    chain(p, "small", "socket", (0, 0, 3), [(2, 2, 2, [44, 0, 0]), (2, 1, 1, [18, 0, 0])], lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.4, "back", 0.66, 68, True)


# ------------------------------------------------------------------------------------------------ tail ends
# Bone tail_end sits on the tail's tip: -Z runs on away from the body, +Y is up.

ALL = [spikes_back, detail_quills, body_plates, shoulder_spurs]
