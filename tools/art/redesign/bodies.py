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


def back_ridge():
    """New. Ridge plates: three upright leaf-shaped plates in a row, worn as a pair of rows that lean apart."""
    p = Part("back_ridge")
    p.box("socket", [-1, -0.5, -7], [2, 1, 14], sh(BASE))
    for i, (z, h) in enumerate(((-5, 4), (0, 6), (5, 4))):
        b = p.bone(f"leaf{i}", pivot=(0, 0, z), rotation=[14, 0, 0])
        p.box(b, [-0.5, 0, z - 2], [1, h - 1, 4], sh(ACCENT, lambda f, x, y, fw, fh: grey(LIGHT, DETAIL)
              if f in ("east", "west") and x in (0, fw - 1) else None))
        p.box(b, [-0.5, h - 1, z - 1], [1, 2, 2], pale_top(DETAIL, 1))
    finish(p, "DETAIL", 0.45, "back", 0.5, 34, True)


def shoulder_spurs():
    """New. Shoulder spurs: one long hooked spur and a short one behind it, standing out from the shoulder."""
    p = Part("shoulder_spurs")
    p.box("socket", [-2, -0.5, -2], [4, 1, 6], sh(ACCENT))
    chain(p, "spur", "socket", (0, 0, 0), [(3, 3, 3, [26, 0, 0]), (4, 2, 2, [24, 0, 0]), (3, 1, 1, [22, 0, 0])], horn3)
    chain(p, "small", "socket", (0, 0, 3), [(2, 2, 2, [44, 0, 0]), (2, 1, 1, [18, 0, 0])], lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.4, "back", 0.66, 68, True)


# ------------------------------------------------------------------------------------------------ tail ends
# Bone tail_end sits on the tail's tip: -Z runs on away from the body, +Y is up.

def tail_fins():
    """New. Twin tail fins: the tail runs on in three thinning steps; a small pair of fins sits at its root and a large
    swept pair near its tip, each on a real leading spar. They steer a glider and fan out as a display."""
    p = Part("tail_fins")
    p.bone("tail_end")
    end, z = chain_z(p, "ext", "tail_end", (0, 0, 0), [(6, 3, 3, [3, 0, 0]), (6, 2, 2, [4, 0, 0]), (6, 1, 1, [4, 0, 0])],
                     lambda j, n: sh(BASE) if j < n - 1 else sh(DETAIL))

    def leaf(n_a, n_b, flip):
        def fn(a, b, na, nb):
            if flip:
                a = na - 1 - a
            lead = nb - 1 - a * 0.55                                            # swept leading edge (nearest the body)
            trail = (a / (na - 1)) ** 1.6 * (nb - 4) + (1 if a % 3 == 1 else 0)  # curved, notched trailing edge
            if b > lead or b < trail:
                return None
            if b > lead - 1.1:
                return (LIGHT, DETAIL)
            if a % 3 == 0 and b > trail + 1:
                return (MID, DETAIL)                                            # rays
            return (MID if b > trail + 1 else SHADOW, ACCENT)
        return fn
    p.bone("fin", parent="ext1", pivot=(0, 0, -11))
    for s in (-1, 1):
        p.box("fin", [0 if s > 0 else -13, 0, -23], [13, 0, 12], pl(leaf(13, 12, s < 0)), rotation=[0, 0, s * 10], pivot=[0, 0, -11])
        p.box("fin", [0 if s > 0 else -13, -0.5, -11.5], [13, 1, 1], sh(DETAIL), rotation=[0, s * 29, s * 10], pivot=[0, 0, -11])
        p.box("ext0", [0.5 if s > 0 else -7.5, 0, -8], [7, 0, 7], pl(leaf(7, 7, s < 0)), rotation=[0, 0, s * 14], pivot=[0, 0, -3])
    finish(p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear", min_w=64)


def tail_blade():
    """New. A tail blade: the tail thins, then widens into a curved blade that hooks upward, with two barbs at its root."""
    p = Part("tail_blade")
    p.bone("tail_end")

    def edge(j, n):
        def o(face, x, y, fw, fh):
            if face in ("east", "west") and (y == fh - 1 or y == 0):
                return fix(TOOTH if y == fh - 1 else HORN_SH)
            if face in ("down", "north"):
                return fix(TOOTH)
            return None
        return sh(DETAIL, o) if j >= 2 else sh(BASE)
    end, z = chain_z(p, "ext", "tail_end", (0, 0, 0), [(5, 3, 3, [4, 0, 0]), (5, 2, 2, [6, 0, 0]), (5, 1, 5, [16, 0, 0]),
                                                      (5, 1, 4, [24, 0, 0]), (4, 1, 2, [26, 0, 0]), (3, 1, 1, [24, 0, 0])], edge)
    for s in (-1, 1):
        chain(p, f"barb{s}_", "ext1", (0, 0, -8), [(2, 2, 2, [-30, 0, -s * 70]), (3, 1, 1, [0, 0, 0])], lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear")


def detail_tail_club():
    """A tail mace: a ringed neck, a heavy head and seven two-step spikes (top, sides, diagonals and one off the end)."""
    p = Part("detail_tail_club")
    p.bone("tail_end")
    p.box("tail_end", [-1.5, -1.5, -4], [3, 3, 4], rings(BASE, ACCENT, 2))
    p.box("tail_end", [-3.5, -3, -11], [7, 6, 7], sh(BASE, lambda f, x, y, fw, fh: grey(MID if f != "down" else SHADOW, ACCENT)
          if (f in ("east", "west") and x in (1, fw - 2)) or (f in ("up", "down") and y in (1, fh - 2)) else None))
    for i, (rz, ln) in enumerate(((0, 3), (-90, 3), (90, 3), (-45, 2), (45, 2), (180, 2))):
        r = 3.0 if rz in (0, 180) else 3.5 if abs(rz) == 90 else 3.4
        bx, by = r * math.sin(math.radians(-rz)), r * math.cos(math.radians(rz))
        chain(p, f"spike{i}_", "tail_end", (bx, by, -7.5), [(2, 2, 2, [-12, 0, rz]), (ln, 1, 1, [-10, 0, 0])],
              lambda j, n: hornmid() if j == 0 else horn())
    p.box("tail_end", [-1, -1, -13], [2, 2, 2], hornmid())
    p.box("tail_end", [-0.5, -0.5, -15.5], [1, 1, 3], horn())
    finish(p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear", min_w=64)


def fin_tail():
    """A tail fluke: a crescent tail fin with a long upper lobe, each lobe on a real spar, with a notched membrane."""
    p = Part("fin_tail")
    p.bone("tail_end")
    p.box("tail_end", [-1.5, -1.5, -3], [3, 3, 3], sh(BASE))
    p.box("tail_end", [-1, -1, -5], [2, 2, 3], sh(BASE))
    p.bone("fin", parent="tail_end", pivot=(0, 0, -4))
    lobes = [((11, 9), (1, 19)), ((11, 9), (3, 1))]                             # root -> tip in plane pixels (a, b)

    def fluke(a, b, na, nb):
        best = None
        for (ra, rb), (ta, tb) in lobes:
            dx, dy = ta - ra, tb - rb
            t = max(0, min(1, ((a - ra) * dx + (b - rb) * dy) / (dx * dx + dy * dy)))
            d = math.hypot(a - ra - t * dx, b - rb - t * dy)
            behind = (a - ra - t * dx) < 0                                      # the far (trailing) side
            if d < (3.6 * (1 - t) + 0.7 if behind else 0.8):
                v = (LIGHT, DETAIL) if d < 0.8 else (MID if d < 2.4 * (1 - t) + 0.5 else SHADOW, ACCENT)
                best = v if best is None or v[1] == DETAIL else best
        return best
    p.box("fin", [0, -9, -16], [0, 20, 12], pl(fluke))
    for (ra, rb), (ta, tb) in lobes:
        ln = math.hypot(ta - ra, tb - rb)
        ang = math.degrees(math.atan2(tb - rb, ra - ta))                        # up from straight back
        p.box("fin", [-0.5, -0.5, -4 - int(ln)], [1, 1, int(ln)], sh(DETAIL), rotation=[ang, 0, 0], pivot=[0, 0, -4])
    finish(p, "FIN", 0.5, "tail", 0, 0, False, view="rear", min_w=64)


ALL = [spikes_back, detail_quills, body_plates, back_ridge, shoulder_spurs, tail_fins, tail_blade, detail_tail_club, fin_tail]
