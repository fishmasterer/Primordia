"""Redesigned mouths and head details (horns, ears, crests, brows)."""
import math

from kit import (hornroot, hornmid, horn3, flat, NOSE, Part, finish, sh, dark, rings, pale_top, front_tip, under, pl, chain, chain_z, horn, horn_paint, grey, fix,
                 HI, LIGHT, MID, SHADOW, DEEP, BASE, ACCENT, DETAIL, TOOTH, HORN_SH, MOUTH, MOUTH_DEEP, SIDES)

# ------------------------------------------------------------------------------------------------ mouths
# Socket: the middle of the head's lower front edge. +Y up the face, -Z forward. Every muzzle steps down in width
# toward the nose (no single-box snouts), the jaw is its own bone hinged under the head, and teeth are real pieces.


def snout(ch=BASE, nostrils=True, lip=True):
    def o(face, x, y, fw, fh):
        if face == "north":
            if lip and y == fh - 1:
                return grey(DEEP, ch)
            if nostrils and y == 0 and x in (1, fw - 2):
                return grey(DEEP, ch)
            return grey(LIGHT if y == 0 else MID, ch)
        if face == "down":
            return fix(MOUTH)
        if lip and face in ("east", "west") and y == fh - 1:
            return grey(DEEP, ch)
        return None
    return sh(ch, o)


def jaw(ch=ACCENT):
    def o(face, x, y, fw, fh):
        if face == "up":
            return fix(MOUTH_DEEP if y < 2 else MOUTH)
        return None
    return sh(ch, o)


def teeth_row(top=True):
    """A 1 px strip of small teeth along a lip (a plane standing in YZ)."""
    return pl(lambda a, b, na, nb: ("fixed", TOOTH) if a % 2 == 0 else None)


def bridge(p, w, top=4, back=1, ch=BASE):
    """The slope from a forehead down onto a muzzle: two steps behind the muzzle, so a face has a profile and no flat
    box front. It starts inside the head, so no seam shows where a mouth meets a skull."""
    p.box("socket", [-w / 2, top, -1], [w, 2, 2 + back], sh(ch))
    p.box("socket", [-w / 2 + 1, top, -3], [w - 2, 1, 2], sh(ch))


def nostril(p, x, y, z):
    p.box("socket", [x - 0.5, y, z], [1, 1, 1], flat(NOSE))


BITE = [(0, [0, 0, 0]), (0.3, [-36, 0, 0]), (0.44, [-36, 0, 0]), (0.5, [3, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]


def mouth_basic():
    """An all-rounder's muzzle: a bridge that narrows to a nose with a dark nose pad, a slim jaw and two small canines."""
    p = Part("mouth_basic")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-3.5, 0, -4], [7, 4, 6], sh(BASE))
    bridge(p, 7)
    p.box("socket", [-2.5, 0, -7], [5, 3, 4], snout(BASE, nostrils=False))
    p.box("socket", [-1.5, 3, -6], [3, 1, 2], sh(BASE))                        # the nose's own rise
    p.box("socket", [-1, 2, -7.5], [2, 1, 1], flat(NOSE))                      # a small nose pad
    p.box("jaw", [-3, -1.5, -4], [6, 2, 5], jaw())
    p.box("jaw", [-2, -1.5, -6.5], [4, 2, 3], jaw())
    for x in (-2.5, 1.5):
        p.box("socket", [x, -1.5, -6.8], [1, 2, 1], horn())
    p.clip("bite", 1.0, {"jaw": BITE})
    finish(p, "MOUTH", 0.3, "mouths", view="mouth", diet="OMNIVORE")


def mouth_grazer():
    """A plant eater's muzzle: broad and blunt, a soft wide lip, flared nostrils, a row of flat front teeth and a chin tuft."""
    p = Part("mouth_grazer")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4, 0, -4], [8, 4, 6], sh(BASE))
    bridge(p, 8)
    p.box("socket", [-4, 0, -7], [8, 4, 3], snout(BASE, nostrils=False, lip=False))
    p.box("socket", [-4.5, -0.5, -8], [9, 2, 2], sh(ACCENT))                # the soft wide lip
    for x in (-2.5, 2.5):
        nostril(p, x, 2.5, -7.4)
    p.box("jaw", [-3.5, -2, -5.5], [7, 2, 6], jaw())
    p.box("jaw", [-2.5, -0.8, -6], [5, 1, 1], flat_teeth())
    p.box("jaw", [0, -6, -4.5], [0, 4, 3], pl(lambda a, b, na, nb: None if (a + b) % 2 and b < 2 or (b == 0 and a != 1)
                                              else (MID if b > 1 else LIGHT, DETAIL)))  # chin tuft
    p.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-6, 5, 0]), (0.45, [-4, -5, 0]), (0.7, [-6, 5, 0]), (0.95, [-4, -5, 0]),
                                 (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})
    finish(p, "MOUTH", 0.3, "mouths", view="mouth", diet="HERBIVORE")


def flat_teeth():
    def o(face, x, y, fw, fh):
        return fix(TOOTH if x % 2 == 0 or face != "north" else HORN_SH)
    return sh(BASE, o)


def mouth_fangs():
    """A hunter's snout: long, in three narrowing steps, with tooth rows down both lips, two curved sabre fangs and two
    lower fangs that cross them."""
    p = Part("mouth_fangs")
    p.bone("jaw", pivot=(0, 0, 1))

    def stripe(face, x, y, fw, fh):
        if face == "up" and x == fw // 2:
            return grey(SHADOW, DETAIL)
        if face in ("east", "west") and y == fh - 1:
            return grey(DEEP)
        if face == "down":
            return fix(MOUTH)
        return None
    p.box("socket", [-3.5, 0, -4], [7, 4, 6], sh(BASE, stripe))
    bridge(p, 7)
    p.box("socket", [-2.5, 0, -8], [5, 3, 5], sh(BASE, stripe))
    p.box("socket", [-1.5, 3, -7], [3, 1, 3], sh(BASE))                        # the muzzle's ridge
    p.box("socket", [-2, 0, -11], [4, 3, 4], snout(BASE, nostrils=False))
    p.box("socket", [-1, 2.5, -11.5], [2, 1, 1], flat(NOSE))
    p.box("jaw", [-3, -2, -4], [6, 2, 5], jaw())
    p.box("jaw", [-2, -1.5, -10], [4, 1, 7], jaw())
    for s in (-1, 1):
        p.box("socket", [s * 2.6, -1, -8], [0, 1, 5], teeth_row())
        chain(p, f"fang{s}_", "socket", (s * 2, 0.5, -8.5), [(3, 1, 2, [-10, 0, 0]), (2, 1, 1, [22, 0, 0])],
              lambda j, n: horn(), sign=-1)
        p.box("jaw", [s * 1.5 - 0.5, -0.5, -10], [1, 2, 1], horn())
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-42, 0, 0]), (0.42, [-42, 0, 0]), (0.5, [3, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 0.9, {"jaw": [(0, [0, 0, 0]), (0.2, [-26, 0, 0]), (0.27, [2, 0, 0]), (0.34, [0, 0, 0]), (0.5, [-12, 0, 0]), (0.56, [1, 0, 0]), (0.62, [0, 0, 0]), (0.9, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.4, "mouths", view="mouth", diet="CARNIVORE")


def mouth_crusher():
    """A bone breaker: a short face over a deep underjaw that juts past it, jaw muscles bulging at the hinge, four blunt
    teeth standing outside the lip and a chin boss."""
    p = Part("mouth_crusher")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-4.5, 0, -3], [9, 4, 5], snout(BASE, nostrils=False))
    bridge(p, 9)
    p.box("socket", [-2, 3, -4], [4, 2, 3], sh(BASE))                          # nose ridge
    for x in (-1.5, 1.5):
        nostril(p, x, 2, -3.4)
    p.box("jaw", [-5, -4, -5], [10, 4, 6], jaw())
    p.box("jaw", [-3, -5, -4.5], [6, 1, 3], dark(DETAIL))                      # chin boss
    for s in (-1, 1):
        p.box("jaw", [s * 5.5 - 1, -3.5, -1.5], [2, 3, 3], sh(ACCENT))         # jaw muscle
        p.box("jaw", [s * 3.5 - 1, 0, -5], [2, 3, 1], horn())                  # corner tusk
        p.box("jaw", [s * 1.2 - 0.5, 0, -5], [1, 2, 1], horn())
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.32, [-30, 0, 0]), (0.44, [-30, 0, 0]), (0.5, [4, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 1.6, {"jaw": [(0, [0, 0, 0]), (0.2, [-6, 5, 0]), (0.45, [-4, -5, 0]), (0.7, [-6, 5, 0]), (0.95, [-4, -5, 0]), (1.2, [-3, 3, 0]), (1.4, [0, 0, 0]), (1.6, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.3, "mouths", view="mouth", diet="CARNIVORE")


def mouth_beak():
    """A hooked beak: a soft cere against the face, a ridged upper bill in two steps, a pale hook turned down past the
    lower bill."""
    p = Part("mouth_beak")
    p.bone("jaw", pivot=(0, 0, 1))

    def ridge(face, x, y, fw, fh):
        if face == "up" and x in (fw // 2, (fw - 1) // 2):
            return grey(HI, DETAIL)
        if face in ("east", "west") and y == fh - 1:
            return grey(DEEP, DETAIL)
        if face == "down":
            return fix(MOUTH)
        return None
    p.box("socket", [-3.5, 0, -2], [7, 5, 3], sh(BASE))                        # cere
    p.box("socket", [-2.5, 0.5, -6], [5, 4, 5], sh(DETAIL, ridge), rotation=[-8, 0, 0], pivot=[0, 4, 0])
    p.box("socket", [-1.5, 0, -9], [3, 3, 4], sh(DETAIL, ridge), rotation=[-24, 0, 0], pivot=[0, 3, -5])
    p.box("socket", [-0.5, -2.5, -9.6], [1, 3, 2], horn(), rotation=[-30, 0, 0], pivot=[0, 0, -8])   # hook
    p.box("jaw", [-2, -2, -5], [4, 2, 6], sh(DETAIL, lambda f, x, y, fw, fh: fix(MOUTH) if f == "up" else None))
    p.box("jaw", [-1, -1.5, -7], [2, 1, 3], horn())
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-32, 0, 0]), (0.45, [-32, 0, 0]), (0.52, [2, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 0.6, {"jaw": [(0, [0, 0, 0]), (0.08, [-14, 0, 0]), (0.14, [0, 0, 0]), (0.24, [-14, 0, 0]), (0.3, [0, 0, 0]), (0.6, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.35, "mouths", view="mouth", diet="HERBIVORE")


def mouth_filter():
    """A sifter: a broad shovel lip, a deep bucket jaw with a pleated throat, a comb of bristles in the gap and two
    feelers hanging from the lip's corners."""
    p = Part("mouth_filter")
    p.bone("jaw", pivot=(0, 0, 1), rotation=[-7, 0, 0])
    p.box("socket", [-5, 0, -4], [10, 3, 5], snout(BASE, nostrils=False))
    p.box("socket", [-3.5, 0.5, -6], [7, 2, 3], snout(BASE))
    p.box("jaw", [-4.5, -4, -4], [9, 3, 5], jaw())
    p.box("jaw", [-3.5, -6, -2.5], [7, 2, 4], rings(ACCENT, DETAIL, 2))        # throat pouch
    p.box("socket", [-4, -2, -4.2], [8, 2, 0], pl(lambda a, b, na, nb: ("fixed", TOOTH if b else HORN_SH) if a % 2 == 0 else None))
    for s in (-1, 1):
        chain(p, f"feeler{s}_", "socket", (s * 5, 0.5, -3), [(3, 1, 1, [-15, 0, s * 18]), (3, 1, 1, [30, 0, 0])],
              lambda j, n: sh(DETAIL), sign=-1)
    p.clip("idle", 2.0, {"jaw": [(0, [0, 0, 0]), (0.5, [-14, 0, 0]), (1.0, [-14, 0, 0]), (1.5, [0, 0, 0]), (2.0, [0, 0, 0])]})
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.35, [-26, 0, 0]), (0.5, [-26, 0, 0]), (0.62, [2, 0, 0]), (0.75, [0, 0, 0]), (1.0, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.3, "mouths", view="mouth", diet="HERBIVORE")


def mouth_tusks():
    """A rooter: a flat disc nose, a strong jaw, and two long tusks that leave the jaw, curve out and sweep up past the
    eyes, over two small upper tusks."""
    p = Part("mouth_tusks")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-3.5, 0, -4], [7, 4, 6], sh(BASE))
    bridge(p, 7)
    p.box("socket", [-3, 0, -6.5], [6, 3, 3], snout(BASE, nostrils=False))
    p.box("socket", [-2.5, 0.5, -7.5], [5, 3, 1], snout(DETAIL, lip=False))    # disc nose
    p.box("jaw", [-4, -2, -5], [8, 2, 6], jaw())
    for s in (-1, 1):
        chain(p, f"tusk{s}_", "jaw", (s * 3.5, -1, -3.5),
              [(3, 2, 2, [-35, 0, -s * 38]), (3, 2, 2, [-10, 0, s * 22]), (3, 1, 1, [16, 0, s * 20]), (2, 1, 1, [18, 0, s * 12])],
              lambda j, n: hornmid() if j == 0 else horn())
        p.box("socket", [s * 2.5 - 0.5, -1.5, -6], [1, 2, 1], horn())
    p.clip("bite", 1.0, {"jaw": [(0, [0, 0, 0]), (0.3, [-24, 0, 0]), (0.44, [-24, 0, 0]), (0.5, [3, 0, 0]), (0.58, [0, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 1.2, {"jaw": [(0, [0, 0, 0]), (0.2, [-8, 0, 0]), (0.4, [4, 0, 0]), (0.6, [-8, 0, 0]), (0.8, [4, 0, 0]), (1.0, [0, 0, 0]), (1.2, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.4, "mouths", view="mouth", diet="OMNIVORE")


def mouth_spitter():
    """A spitter: a ringed barrel snout ending in a four-lipped nozzle, over a small jaw and a swollen venom sac."""
    p = Part("mouth_spitter")
    p.bone("jaw", pivot=(0, 0, 1))
    p.bone("spout", pivot=(0, 1.5, -3))
    p.bone("sac", parent="jaw", pivot=(0, -2, 0))
    p.box("socket", [-3.5, 0, -4], [7, 4, 5], snout(BASE, nostrils=False))
    p.box("spout", [-1.5, 0.5, -9], [3, 3, 6], sh(DETAIL, lambda f, x, y, fw, fh: grey(SHADOW, ACCENT)
          if f in ("east", "west", "up") and (x if f != "up" else y) % 2 == 0 else None))
    p.box("spout", [-2, 3, -10.5], [4, 1, 2], sh(DETAIL), rotation=[18, 0, 0], pivot=[0, 3.5, -9])
    p.box("spout", [-2, -0.5, -10.5], [4, 1, 2], sh(DETAIL), rotation=[-18, 0, 0], pivot=[0, 0, -9])
    for s in (-1, 1):
        p.box("spout", [s * 2 - 0.5, 0.5, -10.5], [1, 3, 2], sh(DETAIL), rotation=[0, s * 18, 0], pivot=[s * 2, 2, -9])
    p.box("jaw", [-3, -2, -3], [6, 2, 4], jaw())
    p.box("sac", [-2.5, -5, -2.5], [5, 3, 4], sh(ACCENT, lambda f, x, y, fw, fh: grey(HI, DETAIL) if (x * 3 + y * 5) % 7 == 0 else None))
    p.clip("bite", 1.0, {"spout": [(0, [0, 0, 0]), (0.25, [8, 0, 0]), (0.4, [-14, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])],
                         "sac": [(0, [0, 0, 0]), (0.25, [-12, 0, 0]), (0.4, [10, 0, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]})
    p.clip("idle", 2.0, {"sac": [(0, [0, 0, 0]), (0.6, [-8, 0, 0]), (1.0, [-8, 0, 0]), (1.6, [0, 0, 0]), (2.0, [0, 0, 0])]})  # kept from the old part
    finish(p, "MOUTH", 0.35, "mouths", view="mouth", diet="OMNIVORE")


def mouth_mandibles():
    """New. Insect jaws: a face plate, two hooked mandibles that close sideways like shears, and a pair of feelers."""
    p = Part("mouth_mandibles")
    p.bone("jaw", pivot=(0, 0, 1))
    p.box("socket", [-3.5, 0, -3], [7, 3, 4], sh(BASE))
    p.box("socket", [-2.5, 0, -4.5], [5, 2, 2], sh(DETAIL))
    p.box("jaw", [-2.5, -1.5, -3], [5, 1, 4], jaw())
    clips = {}
    for s in (-1, 1):
        root = p.bone(f"mand{s}", pivot=(s * 3, 0, -2))
        chain_z(p, f"mand{s}_", root, (s * 3, 0, -2), [(4, 2, 2, [0, -s * 28, 0]), (4, 1, 2, [0, s * 50, 0]), (3, 1, 1, [0, s * 42, 0])],
                lambda j, n: hornroot() if j == 0 else horn())
        chain(p, f"palp{s}_", "socket", (s * 1.5, 0, -3.5), [(2, 1, 1, [-40, 0, 0]), (2, 1, 1, [30, 0, 0])], lambda j, n: sh(ACCENT), sign=-1)
        clips[f"mand{s}"] = [(0, [0, 0, 0]), (0.3, [0, -s * 30, 0]), (0.44, [0, -s * 30, 0]), (0.5, [0, s * 10, 0]), (0.6, [0, 0, 0]), (1, [0, 0, 0])]
    p.clip("bite", 1.0, clips)
    p.clip("idle", 0.8, {k: [(0, [0, 0, 0]), (0.15, [0, v[1][1][1] * 0.4, 0]), (0.3, [0, 0, 0]), (0.45, [0, v[1][1][1] * 0.4, 0]),
                             (0.6, [0, 0, 0]), (0.8, [0, 0, 0])] for k, v in clips.items()})
    finish(p, "MOUTH", 0.35, "mouths", view="mouth", diet="CARNIVORE")


ROLL = -80

# ------------------------------------------------------------------------------------------------ head details
# Socket: on the head's surface. +Y outward, -Z toward the snout. Bones named ear flick and lie back with mood.

def detail_horns():
    """Swept horns: a ringed root and three narrowing steps that curve back over the neck."""
    p = Part("detail_horns")
    p.box("socket", [-2, -0.5, -2], [4, 1, 4], sh(BASE))
    chain(p, "horn", "socket", (0, 0, 0), [(4, 3, 3, [30, 0, 0]), (5, 2, 2, [22, 0, 0]), (4, 2, 2, [20, 0, 0]), (4, 1, 1, [18, 0, 0])], horn3)
    finish(p, "DETAIL", 0.5, "head", 0.9, 38, True, view="head")


def horns_ram():
    """New. Ram horns: a thick ridged horn that rises behind the eye, curls back, down and forward in five steps, and ends
    in a point beside the jaw. Worn on the side of the head with the placement rolled upright (roll -80)."""
    p = Part("horns_ram")
    p.box("socket", [-2, -1, -2], [4, 2, 4], sh(BASE))
    chain(p, "horn", "socket", (0, 0, 0), [(5, 4, 4, [42, 0, 0]), (6, 3, 3, [48, 0, 0]), (6, 3, 3, [50, 0, 0]),
                                           (5, 2, 2, [52, 0, 0]), (4, 1, 1, [46, 0, 0])], horn3, overlap=1)
    finish(p, "DETAIL", 0.5, "head", 0.87, 80, True, view="head", roll=ROLL)


def detail_antlers():
    """New. Antlers: a beam in three steps with a brow tine low at the front and two more tines higher up."""
    p = Part("detail_antlers")
    p.box("socket", [-1.5, -0.5, -1.5], [3, 1, 3], hornroot())
    p.bone("beam0", pivot=(0, 0, 0), rotation=[18, 0, 0])
    p.bone("beam1", parent="beam0", pivot=(0, 4, 0), rotation=[22, 0, 0])
    p.bone("beam2", parent="beam1", pivot=(0, 8, 0), rotation=[-30, 0, 0])
    p.box("beam0", [-1, 0, -1], [2, 5, 2], hornroot())
    p.box("beam1", [-1, 4, -1], [2, 5, 2], hornroot())
    p.box("beam2", [-0.5, 8, -0.5], [1, 5, 1], horn())
    p.box("beam0", [-0.5, 1.5, -0.5], [1, 4, 1], horn(), rotation=[-62, 0, 0], pivot=[0, 2, 0])     # brow tine
    p.box("beam1", [-0.5, 5, -0.5], [1, 4, 1], horn(), rotation=[-58, 0, 0], pivot=[0, 5.5, 0])
    p.box("beam1", [-0.5, 8, -0.5], [1, 3, 1], horn(), rotation=[40, 0, 0], pivot=[0, 8, 0])
    finish(p, "DETAIL", 0.6, "head", 0.9, 36, True, view="head")


def horn_single():
    """New. A brow horn: one heavy blade on the forehead, in four steps, leaning forward and hooking back at the tip."""
    p = Part("horn_single")
    p.box("socket", [-2.5, -0.5, -2.5], [5, 1, 5], sh(BASE))
    chain(p, "horn", "socket", (0, 0, -0.5), [(4, 3, 4, [-24, 0, 0]), (4, 2, 3, [12, 0, 0]), (4, 1, 2, [16, 0, 0]), (3, 1, 1, [18, 0, 0])], horn3)
    finish(p, "DETAIL", 0.5, "head", 0.98, 0, False, view="head")


def inner(ch=ACCENT):
    return pl(lambda a, b, na, nb: None if (b == nb - 1 and a in (0, na - 1)) else (SHADOW if b < nb - 2 else MID, ch))


def ears_pointed():
    """Pointed ears: four narrowing steps to a dark tip, hollow at the front."""
    p = Part("ears_pointed")
    p.bone("ear", pivot=(0, 0, 0), rotation=[16, 0, 0])
    p.box("ear", [-2, -0.5, -1], [4, 3, 2], sh(BASE))
    p.box("ear", [-1.5, 2.5, -1], [3, 3, 2], sh(BASE))
    p.box("ear", [-1, 5.5, -0.5], [2, 2, 1], sh(BASE))
    p.box("ear", [-0.5, 7.5, -0.5], [1, 2, 1], sh(DETAIL))
    p.box("ear", [-1, 0, -1.1], [2, 6, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 42, True, view="head")


def ears_round():
    """Round ears: a wide dish on a short stalk, hollow at the front."""
    p = Part("ears_round")
    p.bone("ear", pivot=(0, 0, 0), rotation=[10, 0, 0])
    p.box("ear", [-1.5, -0.5, -1], [3, 2, 2], sh(BASE))
    p.box("ear", [-3, 1.5, -1], [6, 4, 2], sh(BASE))
    p.box("ear", [-2, 5.5, -1], [4, 1, 2], sh(BASE))
    p.box("ear", [-2, 2, -1.1], [4, 3, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 48, True, view="head")


def ears_long():
    """Long ears: a slim stalk and a long blade laid back along the neck, tapering to a dark tip."""
    p = Part("ears_long")
    p.bone("ear", pivot=(0, 0, 0), rotation=[52, 0, 0])
    p.box("ear", [-1, -0.5, -1], [2, 2, 2], sh(BASE))
    p.box("ear", [-1.5, 1.5, -0.5], [3, 6, 1], sh(BASE))
    p.box("ear", [-1, 7.5, -0.5], [2, 3, 1], sh(BASE))
    p.box("ear", [-0.5, 10.5, -0.5], [1, 2, 1], sh(DETAIL))
    p.box("ear", [-1, 2, -0.6], [2, 6, 0], inner())
    finish(p, "DETAIL", 0.4, "head", 0.88, 40, True, view="head")


def ear_plates():
    """New. Sensing plates: a long flat plate swept back from the crown, a shorter one behind it and a small nub in
    front. As a pair they frame the head like a crown and move like ears."""
    p = Part("ear_plates")
    p.bone("ear", pivot=(0, 0, 0), rotation=[56, 0, 0])

    def plate(j, n):
        def o(face, x, y, fw, fh):
            if face == "north":
                return grey(SHADOW if x in (0, fw - 1) else MID, DETAIL)       # the underside of the plate
            return None
        return sh(BASE, o) if j < n - 1 else sh(DETAIL)
    chain(p, "plate", "ear", (0, 0, 0), [(5, 3, 1, [0, 0, 0]), (4, 2, 1, [8, 0, 0]), (3, 1, 1, [8, 0, 0])], plate)
    p.bone("back", pivot=(0, 0, 2.5), rotation=[78, 0, 0])
    chain(p, "small", "back", (0, 0, 2.5), [(4, 2, 1, [0, 0, 0]), (3, 1, 1, [6, 0, 0])], plate)
    p.box("socket", [-1, 0, -3.5], [2, 2, 2], sh(BASE), rotation=[30, 0, 0], pivot=[0, 0, -2.5])
    finish(p, "DETAIL", 0.5, "head", 0.87, 44, True, view="head")


def antennae():
    """New. Feelers: a thin three-step whip that arcs forward over the face and ends in a dark bulb."""
    p = Part("antennae")
    p.bone("ear", pivot=(0, 0, 0))
    chain(p, "whip", "ear", (0, 0, 0), [(5, 1, 1, [-12, 0, 0]), (5, 1, 1, [-28, 0, 0]), (4, 1, 1, [-34, 0, 0])], lambda j, n: sh(ACCENT))
    p.box("whip2", [-1, 13, -1], [2, 2, 2], sh(DETAIL))
    finish(p, "DETAIL", 0.5, "head", 0.93, 30, True, view="head")


def detail_frill():
    """A neck frill: five pale-tipped ribs fanned from a collar with a scalloped membrane between them. It lies back at
    rest and stands up to threaten."""
    p = Part("detail_frill")
    p.bone("flare", pivot=(0, 0, 0), rotation=[38, 0, 0])
    ribs = [(-66, 9), (-33, 12), (0, 13), (33, 12), (66, 9)]

    def web(a, b, na, nb):
        x, y = a - na / 2 + 0.5, b + 0.5
        r, th = math.hypot(x, y), math.degrees(math.atan2(x, y))
        if abs(th) > 68:
            return None
        lo = max((k for k in ribs if k[0] <= th), key=lambda k: k[0], default=ribs[0])
        hi = min((k for k in ribs if k[0] >= th), key=lambda k: k[0], default=ribs[-1])
        t = 0 if hi[0] == lo[0] else (th - lo[0]) / (hi[0] - lo[0])
        edge = lo[1] + (hi[1] - lo[1]) * t - 2.0 * math.sin(math.pi * t)
        if r > edge:
            return None
        if 6 < r < 8.2 and 0.32 < t < 0.68:
            return (LIGHT if r < 7 else SHADOW, DETAIL)                          # eye-spots between the ribs
        return (LIGHT if r > edge - 1.2 else MID if r > 2.5 else SHADOW, ACCENT)
    p.box("socket", [-5, -0.5, -1], [10, 2, 2], sh(BASE))
    p.box("flare", [-13, 0, 0], [26, 14, 0], pl(web))
    for ang, ln in ribs:
        chain(p, f"rib{ang}_", "flare", (0, 0, 0), [(ln - 2, 1, 1, [0, 0, -ang]), (3, 1, 1, [0, 0, 0])],
              lambda j, n: hornmid() if j == 0 else horn())
    p.clip("flare", 1.0, {"flare": [(0, [0, 0, 0]), (0.12, [-46, 0, 0]), (0.18, [-40, 0, 0]), (0.7, [-40, 0, 0]), (1.0, [0, 0, 0])]})
    finish(p, "DETAIL", 0.6, "head", 0.84, 0, False, view="head", min_w=64)


def detail_crest():
    """New. A crest: four swept blades down the middle of the head, tallest second from the front, each a base and a tip."""
    p = Part("detail_crest")
    p.box("socket", [-1, -0.5, -5], [2, 1, 10], sh(DETAIL))
    for i, (z, h) in enumerate(((-4, 4), (-1.5, 6), (1, 5), (3.5, 3))):
        chain(p, f"blade{i}_", "socket", (0, 0, z), [(h - 1, 1, 3, [28, 0, 0]), (3, 1, 2, [22, 0, 0])],
              lambda j, n: sh(ACCENT) if j == 0 else pale_top(DETAIL, 1))
    finish(p, "DETAIL", 0.5, "head", 0.92, 0, False, view="head")


def brow_ridges():
    """New. Brow ridges: one piece across the forehead with a hard shelf over each eye, slanting down toward the nose, and
    a short horn at each outer end. It hoods the eyes, which turns a round, open face into a stare."""
    p = Part("brow_ridges")
    p.box("socket", [-1.5, -0.5, -4], [3, 1, 3], sh(BASE))
    for s in (-1, 1):
        p.box("socket", [s * 3 - 2.5, -1.2, -4.4], [5, 2, 3], sh(BASE, lambda f, x, y, fw, fh: grey(DEEP) if f in ("north", "down") else None),
              rotation=[0, 0, s * 15], pivot=[s * 3, 0, -3])
        chain(p, f"nub{s}_", "socket", (s * 5, 0.2, -2), [(2, 2, 2, [50, 0, -s * 24]), (3, 1, 1, [18, 0, 0])], lambda j, n: hornmid() if j == 0 else horn())
    finish(p, "DETAIL", 0.3, "head", 0.97, 0, False, view="head")


def cheek_spines():
    """New. Cheek spines: three spines fanned back from the hinge of the jaw, longest in the middle."""
    p = Part("cheek_spines")
    p.box("socket", [-1, -0.5, -2.5], [2, 1, 6], sh(BASE))
    for i, (z, ln, rot) in enumerate(((-1.5, 3, 38), (0.5, 4, 54), (2.5, 3, 70))):
        chain(p, f"spine{i}_", "socket", (0, 0, z), [(ln, 1, 2, [rot, 0, 0]), (3, 1, 1, [8, 0, 0])],
              lambda j, n: sh(ACCENT) if j == 0 else horn())
    finish(p, "DETAIL", 0.4, "head", 0.88, 100, True, view="head")


def chin_barbels():
    """New. Barbels: three soft feelers hanging under the chin, the middle one longest."""
    p = Part("chin_barbels")
    for i, (x, ln) in enumerate(((-2, 3), (0, 4), (2, 3))):
        chain(p, f"barbel{i}_", "socket", (x, 0, 0), [(ln, 1, 1, [14, 0, -x * 9]), (3, 1, 1, [22, 0, 0])],
              lambda j, n: sh(ACCENT) if j == 0 else sh(DETAIL))
    finish(p, "DETAIL", 0.4, "head", 0.9, 180, False, view="head")


ALL = [mouth_basic, mouth_grazer, mouth_fangs, mouth_crusher, mouth_beak, mouth_filter, mouth_tusks, mouth_spitter, mouth_mandibles,
       detail_horns, horns_ram, detail_antlers, horn_single, ears_pointed, ears_round, ears_long, ear_plates, antennae,
       detail_frill, detail_crest, brow_ridges, cheek_spines, chin_barbels]
