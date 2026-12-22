"""Parts found only on other stars' planets (docs/generated-planets.md, "Creatures").

Usage: python3 tools/art/redesign/alien.py   (from the repository root)
Output: assets/primordia/parts/ for every part in ALL.

The creatures of other planets wear sculpted bodies with limbs and eyes drawn for them (alien_bodies.py, sculpt.py).
Here are the parts they share: mouths, which give a species its diet and its bite and are seen only on a body with no
sculpted head, tentacle limbs, and three kinds of eye.
Mouths stay within 3 px of the face unless reaching out is the point of them: a long muzzle is what makes a head a lizard's.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
from kit import (Part, finish, sh, dark, rings, under, chain, fix, flat, horn, pl, toes, leg_bones, shard, grey,  # noqa: E402
                 BASE, ACCENT, DETAIL, LIGHT, MID, SHADOW, DEEP, TOOTH, HORN_SH, MOUTH, MOUTH_DEEP, SIDES)
from forms import eye_part, eye_box, lids  # noqa: E402
from heads import BITE  # noqa: E402
from limbs import arm_bones  # noqa: E402
from nether import lit, h3  # noqa: E402,F401
import alien_bodies  # noqa: E402
import home_bodies  # noqa: E402

GUM, GULLET = (0x7A, 0x2E, 0x3A), (0x24, 0x0C, 0x14)
CRYSTAL_HI, CRYSTAL, CRYSTAL_LO = (0xF4, 0xFF, 0xFF), (0xA8, 0xE8, 0xF4), (0x5A, 0xA8, 0xC4)


def lips(ch=ACCENT):
    """Bare skin round a mouth: a dark line where the lips meet."""
    def o(face, x, y, fw, fh):
        if face == "north" and y == fh - 1:
            return grey(DEEP, ch)
        if face == "down":
            return fix(MOUTH)
        return None
    return sh(ch, o)


def hair(ch=BASE):
    """Hair in broad locks, a shade darker toward the ends."""
    def o(face, x, y, fw, fh):
        if face in SIDES:
            return grey((SHADOW if x % 3 == 2 else MID) if y < fh * 0.7 else SHADOW, ch)
        return grey(LIGHT, ch) if face == "up" else None
    return sh(ch, o)


def suckers(ch=BASE):
    def o(face, x, y, fw, fh):
        if face == "north" or face == "down":
            return grey(LIGHT if y % 2 else MID, ACCENT)
        return None
    return sh(ch, o)


def crystal(face, x, y, fw, fh):
    """Clean panes: one tone to a face, bright on top and deep at the foot."""
    if face == "up":
        return lit(CRYSTAL_HI, 200)
    if y == fh - 1:
        return lit(CRYSTAL_LO, 90)
    return lit({"north": CRYSTAL_HI, "west": CRYSTAL_HI}.get(face, CRYSTAL), 120)


# ================================================================================================ apes and mammals

def mouth_muzzle():
    """An ape's face: a low, wide, bare muzzle hardly standing out from the head, two broad nostrils and a long lip."""
    p = Part("mouth_muzzle")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4, 0, -2], [8, 3, 3], lips())
    p.box("socket", [-2, 3, -1.5], [4, 2, 2], sh(ACCENT))
    for x in (-1.5, 0.5):
        p.box("socket", [x, 3, -2], [1, 1, 1], flat((0x2A, 0x22, 0x24)))
    p.box("jaw", [-3.5, -2, -2], [7, 2, 3], sh(ACCENT, lambda f, x, y, w, h: fix(MOUTH) if f == "up" else None))
    p.box("jaw", [-2, -0.5, -1.7], [4, 1, 1], flat(TOOTH))
    p.clip("bite", 1.0, {"jaw": BITE})
    p.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.3, [-8, 0, 0]), (0.6, [0, 0, 0]), (0.9, [-8, 0, 0]), (1.6, [0, 0, 0])]})
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="HERBIVORE")


def mouth_grin():
    """A heavy lower jaw set under a flat face, a line of small teeth, and two tusks that stand up out of the lip."""
    p = Part("mouth_grin")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-3.5, 1, -1.5], [7, 2, 2], sh(BASE))
    p.box("socket", [-3, 0, -1.2], [6, 1, 1], flat(GULLET))
    p.box("jaw", [-4, -3, -2.5], [8, 3, 4], sh(ACCENT, lambda f, x, y, w, h: fix(MOUTH) if f == "up" else None))
    for s in (-1, 1):
        p.box("jaw", [s * 3 - 0.5, -0.5, -2.8], [1, 3, 1], horn())
    for x in (-1.5, -0.5, 0.5):
        p.box("jaw", [x, -0.4, -2.3], [1, 1, 0.5], flat(TOOTH))
    p.clip("bite", 1.0, {"jaw": BITE})
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="CARNIVORE")


# ================================================================================================ nothing like home

def mouth_ring():
    """No jaw at all: a small round lip that never shuts, with a ring of teeth pointing in."""
    p = Part("mouth_ring")
    p.box("socket", [-3, 3, -1.5], [6, 1, 2], sh(ACCENT))
    p.box("socket", [-3, -3, -1.5], [6, 1, 2], sh(ACCENT))
    for s in (-1, 1):
        p.box("socket", [s * 3.5 - 0.5, -2, -1.5], [1, 5, 2], sh(ACCENT))
    p.box("socket", [-3, -2, -0.4], [6, 5, 1], flat(GULLET))
    clips = {}
    for i, (x, y, w, h, rot) in enumerate(((-2, 2, 1, 1, 0), (0, 1.6, 1, 1.4, 0), (1.5, 2, 1, 1, 0), (-1.5, -2, 1, 1, 0), (0, -2, 1, 1.4, 0), (1.7, -2, 1, 1, 0), (-3, 0, 1, 1, 0), (2, 0, 1, 1, 0))):
        b = p.bone(f"tooth{i}", pivot=(x + 0.5, y + 0.5, -1))
        p.box(b, [x, y, -1.3], [1, 1, 1], flat(TOOTH))
        clips[b] = [(0, [0, 0, 0]), (0.3, [50, 0, 0]), (0.5, [-20, 0, 0]), (1, [0, 0, 0])]
    p.clip("bite", 1.0, clips)
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="CARNIVORE", min_w=64)


def mouth_petals():
    """A closed bud low on a blank face. When it strikes, four petals fold back, red inside and edged with teeth."""
    p = Part("mouth_petals")

    def lining(face, x, y, fw, fh):
        if face in ("north", "south"):
            return fix(TOOTH if x in (0, fw - 1) and y % 2 else GUM) if face == "north" else None
        return None
    p.box("socket", [-2, -1, -0.5], [4, 4, 1], flat(GULLET))
    for i, a in enumerate((0, 90, 180, 270)):
        b = p.bone(f"turn{i}", pivot=(0, 1, 0), rotation=[0, 0, a])
        q = p.bone(f"petal{i}", parent=b, pivot=(0, 3, 0), rotation=[-126, 0, 0])
        p.box(q, [-2, 3, -0.5], [4, 3, 1], sh(ACCENT, lining))
        p.box(q, [-1, 6, -0.5], [2, 1, 1], sh(DETAIL, lining))
    p.clip("bite", 1.0, {f"petal{i}": [(0, [0, 0, 0]), (0.3, [95, 0, 0]), (0.45, [95, 0, 0]), (0.6, [-4, 0, 0]), (1, [0, 0, 0])] for i in range(4)})
    p.clip("idle", 2.6, {f"petal{i}": [(0, [0, 0, 0]), (1.3, [16, 0, 0]), (2.6, [0, 0, 0])] for i in range(4)})
    finish(p, "MOUTH", 0.3, "alien", view="mouth", diet="CARNIVORE", min_w=64)


def mouth_tendrils():
    """Four soft tentacles that hang from the lower face in place of a mouth, and reach out together."""
    p = Part("mouth_tendrils")
    p.box("socket", [-3.5, 1, -1], [7, 2, 2], sh(BASE))
    bite, idle = {}, {}
    for i, x in enumerate((-2.7, -0.9, 0.9, 2.7)):
        long = (3, 4, 4, 3)[i]
        chain(p, f"feel{i}_", "socket", (x, 1.5, -0.5), [(long, 1.5, 1.5, [-4, 0, x * 2]), (3, 1.5, 1.5, [-6, 0, 0]), (2, 1, 1, [-22, 0, 0])],
              lambda j, n: sh(BASE if j == 0 else ACCENT), sign=-1)
        bite[f"feel{i}_0"] = [(0, [0, 0, 0]), (0.35, [-80, 0, 0]), (0.5, [-80, 0, 0]), (0.7, [10, 0, 0]), (1, [0, 0, 0])]
        idle[f"feel{i}_1"] = [(0, [0, 0, 0]), (0.5 + 0.12 * i, [-26, 0, 8]), (1.4 + 0.1 * i, [14, 0, -8]), (2.6, [0, 0, 0])]
    p.clip("bite", 1.0, bite)
    p.clip("idle", 2.6, idle)
    finish(p, "MOUTH", 0.3, "alien", view="mouth", diet="CARNIVORE", min_w=64)


def mouth_small():
    """Hardly a mouth: a small soft muzzle low on a flat face, with two dots of nostrils and one thin line."""
    p = Part("mouth_small")
    p.bone("jaw", pivot=(0, 0, 0.5))
    p.box("socket", [-2.5, 0.5, -1.5], [5, 2, 2], sh(ACCENT, lambda f, x, y, w, h: fix((0x2A, 0x22, 0x24)) if f == "north" and y == 0 and x in (1, 3) else None))
    p.box("jaw", [-2, -0.5, -1.2], [4, 1, 2], sh(ACCENT, lambda f, x, y, w, h: fix(MOUTH) if f == "up" else grey(DEEP, ACCENT) if f == "north" else None))
    p.clip("bite", 1.0, {"jaw": BITE})
    finish(p, "MOUTH", 0.15, "alien", view="mouth", diet="HERBIVORE")


def mouth_siphon():
    """A soft tube that hangs from the face, bends forward and curls at the end."""
    p = Part("mouth_siphon")
    p.box("socket", [-2.5, 0, -1.5], [5, 4, 2], sh(BASE))
    chain(p, "tube", "socket", (0, 2, -1), [(4, 3, 3, [-22, 0, 0]), (3, 2, 2, [-24, 0, 0]), (3, 2, 2, [-30, 0, 0])],
                lambda i, n: sh(BASE), sign=-1)
    p.clip("idle", 3.0, {"tube1": [(0, [0, 0, 0]), (1.0, [-24, 0, 10]), (2.0, [8, 0, -10]), (3.0, [0, 0, 0])]})
    p.clip("bite", 1.0, {"tube0": [(0, [0, 0, 0]), (0.4, [-40, 0, 0]), (1, [0, 0, 0])]})
    finish(p, "MOUTH", 0.4, "alien", view="mouth", diet="HERBIVORE")


def arm_tentacle():
    """An arm with no bones in it: it thins all the way to a curled tip, with suckers down the inside."""
    p = Part("arm_tentacle")
    w = arm_bones(p, (3, 7, 3), (3, 7, 3), BASE, BASE)
    p.box("ik_upper", [-1, -6, -2], [2, 5, 1], sh(ACCENT))
    chain(p, "grip_0_", "hand", (0, w, 0), [(3, 2, 2, [0, 0, 0]), (3, 2, 2, [-24, 0, 0]), (3, 1, 1, [-34, 0, 0]), (2, 1, 1, [-40, 0, 0])],
          lambda j, n: suckers() if j < 3 else sh(DETAIL), sign=-1)
    p.clip("grip", 1.0, {f"grip_0_{j}": [(0, [0, 0, 0]), (1.0, [-34, 0, 0])] for j in range(1, 4)})
    finish(p, "ARM", 0.9, "alien", 0.8, 105, True)


def leg_tentacle():
    """Three soft strands in place of a leg, one thick and two thin, that spread and curl where they meet the ground."""
    p = Part("leg_tentacle")
    k = leg_bones(p, (4, 7, 4), (3, 7, 3), up_paint=sh(BASE), lo_paint=suckers())
    p.box("ik_lower", [-2, k - 2, -2], [4, 2, 4], sh(BASE))
    p.box("ik_foot", [-1.5, 0, -1.5], [3, 1, 3], sh(ACCENT))
    for i, a in enumerate((0, 72, 144, 216, 288)):
        p.box("ik_foot", [-0.5, 0, -5], [1, 1, 4], suckers(), rotation=[0, a, 0], pivot=[0, 0, 0])
        r = math.radians(a)
        p.box("ik_foot", [-0.5 - math.sin(r) * 5, 0, -0.5 - math.cos(r) * 5], [1, 2, 1], sh(DETAIL))
    finish(p, "LEG", 0.85, "alien", view="side")


def eyes_almond():
    """Tall and dark, all pupil, with one small glint: it gives nothing away."""
    p = eye_part("eyes_almond", 8)
    p.reserve = (40, 5)
    eye_box(p, [-1, -1.5, -1], lids(["PP", "HP", "PP"], 1, lid="L"), 8, 0)
    finish(p, "EYES", 0.12, "alien", 0.95, 50, True, view="mouth", min_w=64)


def eyes_dot():
    """Amber, deep-set under a dark lid, with a round pupil and one glint: an ape's or a deer's."""
    p = eye_part("eyes_dot", 8)
    p.reserve = (40, 5)
    eye_box(p, [-1.5, -1.5, -1], lids(["DDD", "AHP", "aPP"], 2, lid="D"), 8, 0)
    finish(p, "EYES", 0.12, "alien", 0.95, 50, True, view="mouth", min_w=64)


def eyes_beads():
    """Three small warm lights in a cluster on each side of the face."""
    p = eye_part("eyes_beads", 8)
    p.reserve = (40, 12)
    big = {"open": ["BB", "BB"], "half": ["LL", "BB"], "closed": ["..", "KK"], "happy": ["KK", ".."], "angry": ["LB", "BB"]}
    small = {"open": ["B"], "half": ["B"], "closed": ["K"], "happy": ["K"], "angry": ["B"]}
    eye_box(p, [-1, -2, -1], big, 8, 0, glow=True)
    eye_box(p, [1, 0.5, -1], small, 8, 4, glow=True)
    eye_box(p, [-0.5, 1.5, -1], small, 8, 6, glow=True)
    finish(p, "EYES", 0.12, "alien", 0.95, 30, True, view="mouth", min_w=64, glow=True)


def fin_flipper():
    """A flipper for a body with no legs: a short root and a blade of skin on three rays, lit at its tip."""
    p = Part("fin_flipper")
    p.bone("fin")

    def blade(a, b, na, nb):
        edge = 2 + a * 0.5 - (1 if a % 3 == 2 else 0)
        if b >= edge + 2 or a + b < 1 or a > 8 - (b // 2):
            return None
        return (LIGHT, DETAIL) if a % 3 == 0 and b > 0 else (MID if b else SHADOW, DETAIL)
    p.box("fin", [-1, 0, -1], [2, 2, 2], sh(BASE))
    p.box("fin", [0, 1, -1], [0, 9, 7], pl(lambda a, b, na, nb: blade(b, a, nb, na)), rotation=[35, 0, 0], pivot=[0, 1, 0])
    finish(p, "FIN", 0.3, "alien", 0.6, 100, True)


ALL = [fin_flipper, mouth_muzzle, mouth_grin, mouth_ring, mouth_petals, mouth_tendrils, mouth_small, mouth_siphon, arm_tentacle, leg_tentacle,
       eyes_almond, eyes_dot, eyes_beads] + alien_bodies.KITS + alien_bodies.LIMBS + home_bodies.KITS

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
