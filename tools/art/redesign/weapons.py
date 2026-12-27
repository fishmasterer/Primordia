"""The 36 pieces crafted claws are made of (docs/weapon-parts.md): blades, knuckles, forearms and spurs, one folder each
(weapon_<piece>). The game puts four together (core/look/WeaponLook), so the joins never move:

- a forearm is a whole arm without its hand: ik_upper as every arm has it, ik_lower starting at the elbow, y = -5;
- a spur rides on the forearm at the elbow (ik_lower_plus);
- a knuckle is the hand bone, its wrist at y = 0, and always ends at y = -3;
- a blade starts there, on grip bones, and brings the clip that closes it.

Run: python3 tools/art/redesign/weapons.py
"""
from kit import *

METAL = {1: ((0xF1, 0xEA, 0xD6), (0xCB, 0xBE, 0xA0), (0x8F, 0x80, 0x66)), 2: ((0xE6, 0xE9, 0xEC), (0xAE, 0xB6, 0xBE), (0x6F, 0x78, 0x82)),
         3: ((0xA8, 0xF6, 0xEC), (0x45, 0xD0, 0xC8), (0x1F, 0x86, 0x8E)), 4: ((0x8B, 0x7C, 0x82), (0x54, 0x49, 0x50), (0x2E, 0x27, 0x2D))}
ROOT_Y = -3


def metal(t):
    """What a piece's tier is made of: bone, iron, diamond, netherite. It keeps its colour whatever the body's paint."""
    hi, mid, lo = METAL[t]

    def o(face, x, y, fw, fh):
        if face == "up" or (face != "down" and x == 0):
            return fix(hi)
        return fix(lo if face == "down" or y == fh - 1 or x == fw - 1 else mid)
    return sh(BASE, o)


def edged(t):
    """Horn with the material along its cutting (front) edge."""
    hi, mid, _ = METAL[t]

    def o(face, x, y, fw, fh):
        if face == "north":
            return fix(hi if y % 2 else mid)
        if face in ("east", "west"):
            return fix(mid if x == (fw - 1 if face == "east" else 0) else HORN_SH if y < fh - 1 else HORN_ROOT)
        return fix(TOOTH if face == "up" else HORN_ROOT)
    return sh(BASE, o)


# ------------------------------------------------------------------------------------------------ blades

def run(t):
    return lambda i, n: hornmid() if i == 0 else edged(t) if i < n - 1 else metal(t)


def head(p, tilt=10):
    return p.bone("grip_0_0", parent="hand", pivot=(0, ROOT_Y, 0), rotation=[tilt, 0, 0])


def hooked_rake(p, t):
    for i, x in enumerate((-2, 0, 2)):
        chain(p, f"grip_{i}_", "hand", (x, ROOT_Y, 0), [(3, 1, 2, [12, 0, -x * 6]), (4, 1, 2, [30, 0, 0]), (3, 1, 1, [38, 0, 0])],
              lambda j, n: sh(BASE) if j == 0 else hornmid() if j == 1 else metal(t), sign=-1)


def long_hook(p, t):
    chain(p, "grip_0_", "hand", (0, ROOT_Y, 0), [(4, 2, 4, [-24, 0, 0]), (4, 1, 4, [28, 0, 0]), (4, 1, 3, [28, 0, 0]), (4, 1, 2, [26, 0, 0]), (3, 1, 1, [24, 0, 0])], run(t), sign=-1)


def twin_sickle(p, t):
    for i, x in enumerate((-1.5, 1.5)):
        chain(p, f"grip_{i}_", "hand", (x, ROOT_Y, 0), [(3, 2, 3, [-16, 0, -x * 10]), (5, 1, 4, [24, 0, 0]), (5, 1, 3, [24, 0, 0]), (4, 1, 2, [24, 0, 0]), (2, 1, 1, [20, 0, 0])], run(t), sign=-1)


def cleaver(p, t):
    b, y = head(p, 6), ROOT_Y
    p.box(b, [-1.5, y - 3, -2], [3, 3, 4], hornroot(False))
    p.box(b, [-.5, y - 13, -1], [1, 11, 5], hornmid())
    p.box(b, [-.5, y - 14, -4], [1, 12, 3], metal(t))
    p.box(b, [-.5, y - 16, -3], [1, 2, 5], metal(t))


def fang_spike(p, t):
    chain(p, "grip_0_", "hand", (0, ROOT_Y, 0), [(3, 3, 3, [-4, 0, 0]), (4, 2, 2, [4, 0, 0]), (3, 1, 1, [4, 0, 0])], run(t), sign=-1)


def barbed_spike(p, t):
    chain(p, "grip_0_", "hand", (0, ROOT_Y, 0), [(4, 2, 3, [-6, 0, 0]), (5, 2, 2, [4, 0, 0]), (4, 1, 1, [4, 0, 0])], run(t), sign=-1)
    for s in (-1, 1):
        p.box("grip_0_1", [-.5, ROOT_Y - 7, -1.5 if s < 0 else .5], [1, 3, 1], metal(t), rotation=[s * 28, 0, 0], pivot=[0, ROOT_Y - 7, 0])


def lance_spine(p, t):
    chain(p, "grip_0_", "hand", (0, ROOT_Y, 0), [(4, 2, 3, [-6, 0, 0]), (6, 1, 3, [4, 0, 0]), (4, 1, 2, [4, 0, 0]), (3, 1, 1, [4, 0, 0])], run(t), sign=-1)


def twin_lance(p, t):
    for i, (x, z) in enumerate(((-1, -1.6), (1, 1.6))):
        chain(p, f"grip_{i}_", "hand", (x, ROOT_Y, z), [(4, 2, 2, [-8 if z < 0 else 4, 0, 0]), (7, 1, 2, [4, 0, 0]), (5, 1, 2, [4, 0, 0]), (3, 1, 1, [2, 0, 0])], run(t), sign=-1)


def knob(p, t):
    b, y = head(p), ROOT_Y
    p.box(b, [-1.5, y - 2, -1.5], [3, 2, 3], hornroot(False))
    p.box(b, [-2.5, y - 6, -2.5], [5, 5, 5], metal(t))
    p.box(b, [-1.5, y - 7, -1.5], [3, 1, 3], metal(t))


def ram_fist(p, t):
    b, y = head(p), ROOT_Y
    p.box(b, [-2.5, y - 4, -2.5], [5, 4, 5], hornroot(False))
    p.box(b, [-3.5, y - 6, -3], [7, 2, 6], metal(t))
    p.box(b, [-1, y - 8, -3], [2, 2, 6], metal(t))


def maul_fist(p, t):
    b, y = head(p), ROOT_Y
    p.box(b, [-3, y - 5, -3], [6, 5, 6], hornroot(False))
    p.box(b, [-3.5, y - 4, -3.5], [7, 2, 7], metal(t))
    p.box(b, [-2, y - 6, -2], [4, 1, 4], metal(t))
    for x in (-2, 1):
        for z in (-2, 1):
            p.box(b, [x, y - 7, z], [1, 2, 1], metal(t))


def crusher(p, t):
    b, y = head(p, 8), ROOT_Y
    p.box(b, [-1.5, y - 5, -1.5], [3, 5, 3], hornroot(False))
    p.box(b, [-2.5, y - 10, -4], [5, 5, 8], hornmid())
    for z in (-6, 4):
        p.box(b, [-3, y - 10.5, z], [6, 6, 2], metal(t))
    p.box(b, [-1, y - 12, -1], [2, 2, 2], metal(t))


# ------------------------------------------------------------------------------------------------ knuckles

def wrist(p, w=4, ch=ACCENT):
    p.box("hand", [-w / 2, -1, -w / 2], [w, 2, w], sh(ch))


def plain_cuff(p, t):
    wrist(p)
    p.box("hand", [-1.5, -3, -1.5], [3, 2, 3], sh(BASE))


def wrapped_cuff(p, t):
    p.box("hand", [-2, -1, -2], [4, 2, 4], rings(ACCENT, DETAIL, 2))
    p.box("hand", [-2, -3, -2], [4, 2, 4], rings(BASE, ACCENT, 2))
    p.box("hand", [1.5, -2.5, .5], [1, 3, 1], metal(t), rotation=[0, 0, -12], pivot=[2, -1, 1])


def horn_ring(p, t):
    p.box("hand", [-1.5, -3, -1.5], [3, 4, 3], sh(BASE))
    p.box("hand", [-3, -2, -3], [6, 1, 6], metal(t))
    for s in (-1, 1):
        p.box("hand", [2.5 if s > 0 else -4.5, -2, -.5], [2, 1, 1], metal(t), rotation=[0, 0, s * 20], pivot=[s * 2.5, -1.5, 0])


def ridge_cuff(p, t):
    wrist(p)
    p.box("hand", [-2.5, -3, -1.5], [5, 2, 3], under(BASE, ACCENT))
    for x in (-2, 0, 2):
        p.box("hand", [x - .5, -2, 1], [1, 1, 2], metal(t))


def cross_spurs(p, t):
    wrist(p)
    p.box("hand", [-1.5, -3, -1.5], [3, 2, 3], hornroot())
    for s in (-1, 1):
        p.box("hand", [1.5 if s > 0 else -4.5, -2.5, -.5], [3, 1, 1], metal(t), rotation=[0, 0, s * -18], pivot=[s * 1.5, -2, 0])


def plate_fist(p, t):
    wrist(p, 5)
    p.box("hand", [-3, -3, -3], [6, 2, 6], hornroot())
    p.box("hand", [-2.5, -3.5, 2.5], [5, 4, 1], metal(t))


def basket_guard(p, t):
    p.box("hand", [-1.5, -3, -1.5], [3, 4, 3], sh(BASE))
    p.box("hand", [-3, 0, -3], [6, 1, 6], metal(t))
    for s in (-1, 1):
        p.box("hand", [2.5 if s > 0 else -3.5, -5, -.5], [1, 5, 1], metal(t))
        p.box("hand", [-.5, -5, 2.5 if s > 0 else -3.5], [1, 5, 1], metal(t))


def thorn_crown(p, t):
    wrist(p, 5)
    p.box("hand", [-2.5, -3, -2.5], [5, 2, 5], metal(t))
    for x, z, rx, rz in ((3, 0, 0, 32), (-3, 0, 0, -32), (0, 3, -32, 0), (0, -3, 32, 0)):
        p.box("hand", [x - .5, -2.5, z - .5], [1, 4, 1], metal(t), rotation=[rx, 0, rz], pivot=[x * .8, -2, z * .8])


# ------------------------------------------------------------------------------------------------ bones

def arm(p, size, paint):
    """The upper arm every body has, and a forearm of this many pixels across, down and through."""
    p.bone("ik_upper")
    p.bone("ik_lower", parent="ik_upper", pivot=(0, -5, 0))
    p.box("ik_upper", [-2, -5, -2], [4, 5, 4], sh(BASE, top=False))
    w, h, d = size
    p.box("ik_lower", [-w / 2, -5 - h, -d / 2], [w, h, d], paint)


def on_arm(p, origin, size, paint, rotation=None, pivot=None):
    if not any(b["name"] == "ik_lower_plus" for b in p.bones):
        p.bone("ik_lower_plus", parent="ik_lower", pivot=(0, -5, 0))
    p.box("ik_lower_plus", origin, size, paint, rotation=rotation, pivot=pivot)


def short_bone(p, t): arm(p, (3, 5, 3), under(BASE, ACCENT))


def forearm(p, t): arm(p, (3, 6, 3), sh(BASE))


def slim_bone(p, t):
    arm(p, (2, 7, 2), sh(BASE))
    on_arm(p, [-1.5, -9, -1.5], [3, 1, 3], metal(t))


def stout_bone(p, t):
    arm(p, (4, 6, 4), rings(BASE, ACCENT, 3, 1))
    on_arm(p, [-2.5, -9, -2.5], [5, 1, 5], metal(t))


def braced_bone(p, t):
    arm(p, (3, 7, 3), under(BASE, ACCENT))
    for x in (-2.5, 1.5):
        on_arm(p, [x, -11, -.5], [1, 5, 1], metal(t))


def long_bone(p, t):
    arm(p, (3, 9, 3), under(BASE, ACCENT))
    for y in (-8, -11):
        on_arm(p, [-2, y, -2], [4, 1, 4], metal(t))


def hollow_bone(p, t):
    arm(p, (2, 8, 2), hornmid())
    for x in (-1.5, .5):
        for z in (-1.5, .5):
            on_arm(p, [x, -12, z], [1, 6, 1], metal(t))


def great_bone(p, t):
    arm(p, (4, 9, 4), rings(BASE, ACCENT, 3, 1))
    on_arm(p, [-2.5, -13, -2.5], [5, 2, 5], metal(t))
    on_arm(p, [-1, -12, 2], [2, 5, 1], metal(t))


# ------------------------------------------------------------------------------------------------ spurs

def behind(p, origin, size, paint, lean=-25):
    p.box("ik_lower_plus", origin, size, paint, rotation=[lean, 0, 0], pivot=[0, -5.5, 1])


def stub_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 2], hornmid())


def thorn_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 3], hornmid())
    behind(p, [-.5, -6, 3.5], [1, 1, 3], metal(t))


def disc_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 2], hornmid(), -15)
    behind(p, [-2, -7.5, 2.5], [4, 4, 1], metal(t), -15)


def hook_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 3], hornmid())
    behind(p, [-.5, -6, 3.5], [1, 1, 3], metal(t))
    behind(p, [-.5, -8, 5.5], [1, 3, 1], metal(t))


def weight_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 3], hornmid(), -20)
    behind(p, [-1.5, -7, 3.5], [3, 3, 3], metal(t), -20)


def twin_spur(p, t):
    behind(p, [-1.5, -6.5, 1], [3, 2, 2], hornmid(), -20)
    for x in (-2, 1):
        behind(p, [x, -6, 2.5], [1, 1, 4], metal(t), -20)


def anvil_spur(p, t):
    behind(p, [-1, -6.5, 1], [2, 2, 2], hornmid(), -15)
    behind(p, [-2, -7.5, 2.5], [4, 4, 3], metal(t), -15)
    behind(p, [-1, -6.5, 5.5], [2, 2, 1], metal(t), -15)


BLADES = [(hooked_rake, 1), (long_hook, 2), (twin_sickle, 3), (cleaver, 4), (fang_spike, 1), (barbed_spike, 2), (lance_spine, 3), (twin_lance, 4),
          (knob, 1), (ram_fist, 2), (maul_fist, 3), (crusher, 4)]
KNUCKLES = [(plain_cuff, 1), (wrapped_cuff, 1), (horn_ring, 2), (ridge_cuff, 2), (cross_spurs, 3), (plate_fist, 3), (basket_guard, 4), (thorn_crown, 4)]
BONES = [(short_bone, 1), (forearm, 1), (slim_bone, 2), (stout_bone, 2), (braced_bone, 3), (long_bone, 3), (hollow_bone, 4), (great_bone, 4)]
SPURS = [(stub_spur, 1), (thorn_spur, 2), (disc_spur, 2), (hook_spur, 3), (weight_spur, 3), (twin_spur, 4), (anvil_spur, 4)]  # no_spur has nothing to draw


def main():
    for pieces, before in ((BLADES, lambda p: p.bone("hand")), (KNUCKLES, lambda p: p.bone("hand")), (BONES, lambda p: None),
                           (SPURS, lambda p: p.bone("ik_lower_plus", parent="ik_lower", pivot=(0, -5, 0)))):
        for draw, tier in pieces:
            p = Part("weapon_" + draw.__name__)
            before(p)
            draw(p, tier)
            if pieces is BLADES:
                roots = [b["name"] for b in p.bones if b["name"].startswith("grip_") and b["name"].endswith("_0")]
                p.clip("grip", 1.0, {b: [(0, [0, 0, 0]), (1.0, [45, 0, 0])] for b in roots})
            p.build(16)


if __name__ == "__main__":
    main()
