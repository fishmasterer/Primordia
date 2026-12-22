"""Parts found only on other stars' planets (docs/generated-planets.md, "Creatures").

Usage: python3 tools/art/redesign/alien.py   (from the repository root)
Output: assets/primordia/parts/ for every part in ALL.

Two groups. The first makes a mammal or an ape of a body: flat faces with no snout, hands, flat feet, hooves, a mane.
The second makes something no home animal is: a ring of teeth, a face that opens in petals, tentacles, crystal, gas.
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
from nether import lit, h3  # noqa: E402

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
    """Strands: every other column a shade darker, ragged at the ends."""
    def o(face, x, y, fw, fh):
        if face in SIDES:
            return grey((SHADOW if x % 2 else MID) if y < fh - 1 else (DEEP if x % 2 else SHADOW), ch)
        return grey(LIGHT if (x + y) % 2 else MID, ch) if face == "up" else None
    return sh(ch, o)


def suckers(ch=BASE):
    def o(face, x, y, fw, fh):
        if face == "north" or face == "down":
            return grey(LIGHT if y % 2 else MID, ACCENT)
        return None
    return sh(ch, o)


def crystal(face, x, y, fw, fh):
    if face == "up":
        return lit(CRYSTAL_HI, 235)
    return lit(CRYSTAL if (x + y) % 3 else CRYSTAL_HI, 170) if y < fh - 1 else lit(CRYSTAL_LO, 120)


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
    """A mouth cut straight across a flat face, from cheek to cheek, with every tooth on show and two tusks that
    stand up out of the lower lip."""
    p = Part("mouth_grin")
    p.bone("jaw", pivot=(0, 0, 1))

    def fangs(face, x, y, fw, fh):
        if face != "north":
            return None
        return fix(TOOTH if x % 3 != 2 and y < 2 else HORN_SH if x % 3 != 2 else GULLET)
    p.box("socket", [-5, 1, -1], [10, 2, 2], lips(BASE))
    p.box("socket", [-4.5, -1, -0.6], [9, 2, 1], sh(BASE, fangs))
    p.box("jaw", [-5, -4, -1.5], [10, 3, 3], sh(BASE, lambda f, x, y, w, h: fix(MOUTH) if f == "up" else None))
    for s in (-1, 1):
        chain(p, f"tusk{'l' if s < 0 else 'r'}_", "jaw", (s * 3.5, -1.5, -1.5), [(2, 2, 1, [-8, 0, -s * 6]), (3, 1, 1, [10, 0, s * 8])],
              lambda i, n: horn())
    p.clip("bite", 1.0, {"jaw": BITE})
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="CARNIVORE")


def arm_hand():
    """A long bare arm with a real hand: a flat palm, four straight fingers with nails and a thumb out to the side."""
    p = Part("arm_hand")
    w = arm_bones(p, (3, 7, 3), (2, 7, 3), BASE, BASE)
    p.box("hand", [-1.5, w - 3, -2], [2, 3, 4], sh(ACCENT))
    for i, z in enumerate((-2, -1, 0, 1)):
        ln = (2, 3, 3, 2)[i]
        chain(p, f"grip_{i}_", "hand", (-0.5, w - 2.7, z + 0.5), [(ln, 1, 1, [0, 0, 6]), (2, 1, 1, [0, 0, 12])],
              lambda j, n: sh(ACCENT), sign=-1)
    chain(p, "grip_4_", "hand", (-0.5, w - 1, -2), [(2, 1, 1, [38, 0, 0]), (1, 1, 1, [-10, 0, 0])], lambda j, n: sh(ACCENT), sign=-1)
    p.clip("grip", 1.0, {f"grip_{i}_{j}": [(0, [0, 0, 0]), (1.0, [0, 0, 55])] for i in range(4) for j in range(2)})
    finish(p, "ARM", 0.8, "alien", 0.8, 105, True)


def arm_knuckle():
    """A great ape's arm: thick with hair to the wrist, and a fist with its fingers folded under to walk on."""
    p = Part("arm_knuckle")
    w = arm_bones(p, (4, 7, 5), (5, 7, 5), BASE, BASE)
    for b, y in (("ik_upper", -5), ("ik_lower", -11)):
        p.box(b, [-2.5, y, -3], [5, 4, 6], hair())
    p.box("hand", [-2, w - 3, -2.5], [4, 3, 5], sh(ACCENT))
    for i, z in enumerate((-2.5, -0.5, 1.5)):
        p.box("hand", [-2.5, w - 4.5, z], [4, 2, 1], under(ACCENT, DETAIL))
    p.box("hand", [1, w - 3, -3.5], [1, 2, 1], sh(ACCENT))
    finish(p, "ARM", 0.8, "alien", 0.8, 105, True)


def leg_flatfoot():
    """A walker's leg: a full thigh, a calf that swells behind and narrows to the ankle, and a long flat foot with a
    heel and five toes."""
    p = Part("leg_flatfoot")
    k = leg_bones(p, (4, 7, 5), (3, 7, 3))
    p.box("ik_upper", [-2.6, -4, -2.8], [5, 4, 6], sh(BASE))
    p.box("ik_lower", [-1.6, k - 4, 0.2], [3, 4, 2], sh(BASE))
    p.box("ik_foot", [-2, 0, -4], [4, 2, 6], under(BASE, ACCENT))
    p.box("ik_foot", [-2, 0, -5.5], [2, 1, 2], sh(ACCENT))
    for x in (0, 1):
        p.box("ik_foot", [x, 0, -5], [1, 1, 1], sh(ACCENT))
    finish(p, "LEG", 0.9, "alien", view="side")


def leg_hoof():
    """A goat's leg: a shaggy thigh, a thin shank with a fringe over the fetlock, and a cloven hoof."""
    p = Part("leg_hoof")
    k = leg_bones(p, (4, 6, 5), (2, 8, 2), lo_paint=sh(BASE))
    p.box("ik_upper", [-3, -5, -3], [6, 5, 7], hair())
    p.box("ik_lower", [-1.5, k - 2, -1.5], [3, 2, 3], hair())
    p.box("ik_foot", [-2, 2, -2], [4, 2, 4], hair(ACCENT))
    for x in (-2, 0.5):
        p.box("ik_foot", [x, 0, -2.5], [1, 2, 4], flat((0x3A, 0x32, 0x2E)))
    finish(p, "LEG", 0.95, "alien", view="side")


def head_mane():
    """Long hair from the brow over the crown and down both cheeks, thickest at the back: it bounces as the head turns."""
    p = Part("head_mane")
    p.box("socket", [-5, -0.5, -3], [10, 2, 7], hair(DETAIL))
    p.box("socket", [-3, 1, -4], [6, 1, 5], hair(DETAIL))
    for s in (-1, 1):
        b = p.bone(f"whip{0 if s < 0 else 1}l", pivot=(s * 5, 0, 1), rotation=[0, 0, s * 8])
        p.box(b, [s * 5.5 - 1, -8, -1.5], [2, 9, 5], hair(DETAIL))
    b = p.bone("whip2b", pivot=(0, 0, 4), rotation=[10, 0, 0])
    p.box(b, [-4.5, -7, 3.5], [9, 8, 2], hair(DETAIL))
    finish(p, "DETAIL", 0.2, "alien", 0.92, 0, False, view="mouth", min_w=64)


def ears_side():
    """Round ears that stand straight out from the sides of the head, pale and hollow inside."""
    p = Part("ears_side")
    p.box("socket", [-0.5, 0, -2], [1, 4, 4], sh(BASE, lambda f, x, y, w, h: grey(LIGHT, ACCENT) if f in ("west", "east") and 0 < x < w - 1 and 0 < y < h - 1 else None))
    p.box("socket", [-0.5, 4, -1], [1, 1, 2], sh(BASE))
    finish(p, "DETAIL", 0.15, "alien", 0.9, 88, True, view="mouth")


# ================================================================================================ nothing like home

def mouth_ring():
    """No jaw at all: a round lip that never shuts, two rings of teeth pointing in, and a lit throat."""
    p = Part("mouth_ring")
    for i in range(8):
        a = i * 45
        b = p.bone(f"lip{i}", pivot=(0, 2, 0), rotation=[0, 0, a])
        p.box(b, [-2, 5, -2], [4, 2, 3], sh(ACCENT if i % 2 else BASE))
        t = p.bone(f"tooth{i}", parent=b, pivot=(0, 5.5, -1.5), rotation=[-14, 0, 0])
        p.box(t, [-0.5, 3, -2], [1, 3, 1], horn())
    p.box("socket", [-3.5, -1.5, -0.5], [7, 7, 1], sh(ACCENT, lambda f, x, y, w, h: (lit((0xFF, 0x8A, 0x5A), 200) if abs(x - 3) + abs(y - 3) < 3 else fix(GULLET)) if f == "north" else None))
    p.clip("bite", 1.0, {f"tooth{i}": [(0, [0, 0, 0]), (0.3, [50, 0, 0]), (0.5, [-20, 0, 0]), (1, [0, 0, 0])] for i in range(8)})
    p.clip("idle", 2.4, {f"tooth{i}": [(0, [0, 0, 0]), (0.6 + 0.1 * i, [22, 0, 0]), (2.4, [0, 0, 0])] for i in range(8)})
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="CARNIVORE", min_w=64, glow=True)


def mouth_petals():
    """A bud on the front of the face. When it strikes, four petals fold back and every one is lined with teeth."""
    p = Part("mouth_petals")

    def lining(face, x, y, fw, fh):
        if face == "south":
            return fix(TOOTH if (x + y) % 2 == 0 and x in (0, fw - 1) else GUM)
        return None
    p.box("socket", [-2.5, -0.5, -1], [5, 5, 2], sh(ACCENT, lambda f, x, y, w, h: fix(GULLET) if f == "north" else None))
    for i, a in enumerate((45, 135, 225, 315)):
        b = p.bone(f"turn{i}", pivot=(0, 2, 0), rotation=[0, 0, a])
        q = p.bone(f"petal{i}", parent=b, pivot=(0, 5, -0.5), rotation=[72, 0, 0])
        p.box(q, [-2.5, 5, -1], [5, 4, 1], sh(BASE, lining))
        p.box(q, [-1.5, 9, -1], [3, 2, 1], sh(DETAIL, lining))
    p.clip("bite", 1.0, {f"petal{i}": [(0, [0, 0, 0]), (0.3, [-95, 0, 0]), (0.45, [-95, 0, 0]), (0.6, [6, 0, 0]), (1, [0, 0, 0])] for i in range(4)})
    p.clip("idle", 2.6, {f"petal{i}": [(0, [0, 0, 0]), (1.3, [-24, 0, 0]), (2.6, [0, 0, 0])] for i in range(4)})
    finish(p, "MOUTH", 0.3, "alien", view="mouth", diet="CARNIVORE", min_w=64)


def mouth_tendrils():
    """A beard of six tentacles hung from under the nose, hiding whatever is behind them. They reach out together."""
    p = Part("mouth_tendrils")
    p.box("socket", [-4.5, 0, -1.5], [9, 3, 2], sh(BASE))
    p.box("socket", [-2, -2.5, -0.8], [4, 3, 1], flat(GULLET))
    bite, idle = {}, {}
    for i, x in enumerate((-4, -2.4, -0.8, 0.8, 2.4, 4)):
        long = (3, 4, 5, 5, 4, 3)[i]
        chain(p, f"feel{i}_", "socket", (x, 1, -1), [(long, 2, 2, [-6, 0, x * 2.5]), (3, 1, 1, [-10, 0, 0]), (2, 1, 1, [-26, 0, 0])],
              lambda j, n: suckers(BASE if j == 0 else ACCENT), sign=-1)
        bite[f"feel{i}_0"] = [(0, [0, 0, 0]), (0.35, [-80, 0, 0]), (0.5, [-80, 0, 0]), (0.7, [10, 0, 0]), (1, [0, 0, 0])]
        idle[f"feel{i}_1"] = [(0, [0, 0, 0]), (0.5 + 0.12 * i, [-26, 0, 8]), (1.4 + 0.1 * i, [14, 0, -8]), (2.6, [0, 0, 0])]
    p.clip("bite", 1.0, bite)
    p.clip("idle", 2.6, idle)
    finish(p, "MOUTH", 0.3, "alien", view="mouth", diet="CARNIVORE", min_w=64)


def mouth_comb():
    """A lattice of pale bars across the lower face, with something bright moving behind it. It strains food from the air."""
    p = Part("mouth_comb")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4.5, 2, -1.5], [9, 2, 2], sh(ACCENT))
    p.box("socket", [-4, -3, -0.5], [8, 5, 1], sh(BASE, lambda f, x, y, w, h: lit((0x8A, 0xF0, 0xC0) if h3(x, y) % 3 else (0x3A, 0x9A, 0x7A), 170) if f == "north" else None))
    for i in range(5):
        p.box("socket", [-4 + i * 1.75, -3, -1.3], [1, 5, 1], horn())
    p.box("jaw", [-4.5, -4.5, -1.5], [9, 2, 2], sh(ACCENT))
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.4, [-22, 0, 0]), (1, [0, 0, 0])]})
    finish(p, "MOUTH", 0.2, "alien", view="mouth", diet="HERBIVORE", glow=True)


def mouth_siphon():
    """A soft tube that hangs from the face, bends forward and flares at the end like a trumpet flower."""
    p = Part("mouth_siphon")
    p.box("socket", [-2.5, 0, -1.5], [5, 4, 2], sh(BASE))
    end = chain(p, "tube", "socket", (0, 2, -1), [(4, 3, 3, [-22, 0, 0]), (3, 2, 2, [-24, 0, 0]), (3, 2, 2, [-30, 0, 0])],
                lambda i, n: rings(BASE, ACCENT, 2), sign=-1)
    p.box(end, [-2.5, 2 - 10, -3.5], [5, 1, 5], sh(DETAIL, lambda f, x, y, w, h: fix(GULLET) if f == "down" and 0 < x < 4 and 0 < y < 4 else None))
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


def leg_shard():
    """A leg of living crystal: a faceted thigh, a clear blade of a shin and no foot, only the point it stands on."""
    p = Part("leg_shard")
    k = leg_bones(p, (3, 7, 3), (2, 7, 2), up_paint=sh(BASE), lo_paint=sh(BASE, crystal))
    p.box("ik_upper", [-2, -3, -2], [4, 3, 4], sh(BASE))
    p.box("ik_lower", [-1.5, k - 3, -1.5], [3, 3, 3], sh(BASE, crystal))
    shard(p, "spur", "ik_lower", (0, k, 1), sh(BASE, crystal), length=5, w=2, lean=(24, 0, 0))
    p.box("ik_foot", [-0.5, 0, -0.5], [1, 3, 1], sh(BASE, crystal))
    finish(p, "LEG", 1.0, "alien", view="side", glow=True)


def eyes_almond():
    """Large, dark and slanted, all pupil, with one small glint: it gives nothing away."""
    p = eye_part("eyes_almond", 12)
    p.reserve = (60, 6)
    eye_box(p, [-2, -2, -1], lids(["PPP.", "PHPP", "PPPP", ".PPP"], 2, lid="D"), 12, 0)
    finish(p, "EYES", 0.12, "alien", 0.95, 20, True, view="mouth", min_w=64)


def eyes_beads():
    """Five small lights in a slanting line up each side of the face."""
    p = eye_part("eyes_beads", 8)
    p.reserve = (40, 12)
    bead = {"open": ["II", "II"], "half": ["LL", "II"], "closed": ["..", "KK"], "happy": ["KK", ".."], "angry": ["LI", "II"]}
    for k, (x, y) in enumerate(((-2.5, -2), (-0.5, -0.5), (1.5, 1.5))):
        eye_box(p, [x, y, -1], bead, 8, 4 * k, glow=True)
    finish(p, "EYES", 0.12, "alien", 0.95, 30, True, view="mouth", min_w=64, glow=True)


def back_crystals():
    """A row of crystals grown out through the back, tallest over the shoulders and lit from inside."""
    p = Part("back_crystals")
    for i, (x, z, ln, w, lx, lz) in enumerate(((0, -6, 9, 3, 8, 0), (-2.5, -3, 6, 2, 10, 26), (2.5, -2, 7, 2, 14, -22), (0, 1, 7, 3, 22, 4), (-2, 4, 4, 2, 28, 18), (1.5, 6, 4, 2, 34, -12))):
        p.box("socket", [x - w / 2 - 0.5, -1, z - w / 2 - 0.5], [w + 1, 1, w + 1], dark(BASE))
        shard(p, f"gem{i}_", "socket", (x, -1, z), sh(BASE, crystal), length=ln, w=w, lean=(lx, 0, lz))
    finish(p, "BODY", 0.5, "alien", 0.5, 0, False, min_w=64, glow=True)


def back_sacs():
    """Four thin-skinned bladders of light gas along the back that swell and sink as it breathes."""
    p = Part("back_sacs")

    def skin(face, x, y, fw, fh):
        return lit((0xFF, 0xD8, 0x8A), 130) if h3(x, y, fw) % 7 == 0 else None
    for i, (x, z, w) in enumerate(((-3, -5, 6), (3, -3, 5), (-2.5, 2, 5), (2.5, 4, 4))):
        b = p.bone(f"sac{i}", pivot=(x, 0, z), rotation=[4, 0, -x * 6])
        p.box(b, [x - 1, -1, z - 1], [2, 2, 2], sh(BASE))
        p.box(b, [x - w / 2, 1, z - w / 2], [w, w, w], sh(ACCENT, skin))
        p.box(b, [x - w / 2 + 1, 1 + w, z - w / 2 + 1], [w - 2, 1, w - 2], sh(ACCENT, skin))
    p.clip("idle", 3.2, {f"sac{i}": [(0, [0, 0, 0]), (0.8 + 0.3 * i, [6, 0, 7]), (2.0 + 0.2 * i, [-5, 0, -7]), (3.2, [0, 0, 0])] for i in range(4)}, loop=True)
    finish(p, "BODY", 0.5, "alien", 0.5, 0, False, min_w=64, glow=True)


def back_fronds():
    """Broad leaves rooted down the spine, each with a pale rib: it feeds on light when there is nothing else."""
    p = Part("back_fronds")

    def leaf(face, x, y, fw, fh):
        if face in ("up", "down", "north", "south") and x == fw // 2:
            return grey(LIGHT, ACCENT)
        return None
    for i, z in enumerate((-6, -2, 2, 6)):
        for s in (-1, 1):
            chain(p, f"leaf{i}{'l' if s < 0 else 'r'}", "socket", (s * 1.5, 0, z), [(4, 3, 1, [14, 0, -s * 34]), (4, 4, 1, [10, 0, -s * 24]), (3, 2, 1, [8, 0, -s * 30])],
                  lambda j, n: sh(DETAIL if j == 2 else BASE, leaf))
    finish(p, "BODY", 0.4, "alien", 0.5, 0, False, min_w=64)


ALL = [mouth_muzzle, mouth_grin, arm_hand, arm_knuckle, leg_flatfoot, leg_hoof, head_mane, ears_side,
       mouth_ring, mouth_petals, mouth_tendrils, mouth_comb, mouth_siphon, arm_tentacle, leg_tentacle, leg_shard,
       eyes_almond, eyes_beads, back_crystals, back_sacs, back_fronds]

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in ALL:
        fn()
    kit.write_manifest()
    print(len(kit.MANIFEST), "parts written")
