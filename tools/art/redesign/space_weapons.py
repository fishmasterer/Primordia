"""The eight Space weapon parts, in three tiers: grown weapons, half body and half machine.

Usage: python3 tools/art/redesign/space_weapons.py   (from the repository root)
Review: ./gradlew redesignPreview -Pout=build/space_weapons -Ponly=space_weapons

The colour of the light says what a part does, and never takes the body's paint: coral burns, pale steel pierces and
cuts, blue stuns. The more tiers, the more light. The rest wears the creature's own colours.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from kit import *  # noqa: E402,F401,F403
import kit  # noqa: E402
from kit import fix  # noqa: E402
from limbs import cuff  # noqa: E402
from make_head_parts import arm_bones  # noqa: E402
from nether import name, lit, mat  # noqa: E402

STEEL = ((0xD4, 0xDC, 0xE6), (0x96, 0xA2, 0xB2), (0x58, 0x62, 0x72))
EDGE = (0xF2, 0xF6, 0xFA)
CORAL, CORAL_HI = (0xF0, 0x4E, 0x34), (0xFF, 0x9A, 0x70)
VOLT, VOLT_HI = (0x2E, 0x9C, 0xF4), (0x8C, 0xDC, 0xFF)


def glow_all(rgb, a):
    return lambda face, x, y, fw, fh: lit(rgb, a)


def seam(rgb, a, every=2):
    """Lit slits round a cube's sides."""
    return lambda face, x, y, fw, fh: lit(rgb, a) if face in ("north", "south", "east", "west") and y % every == 1 and 0 < y else None


def power(t):
    return 40 + 20 * t


def beam_organ(t):
    """A ribbed barrel lying along the back, with a coral lens at the front. I: one lens. II: a coil behind it.
    III: two small side barrels."""
    p = Part(name("beam_organ", t))
    p.box("socket", [-2.5, -0.5, -4], [5, 1, 8], sh(BASE))
    b = p.bone("barrel", pivot=(0, 1, 3))
    p.box(b, [-2, 0.5, -2], [4, 4, 6], rings(ACCENT, DETAIL, 3))
    p.box(b, [-1.5, 1, -6], [3, 3, 4], mat(STEEL, seam(CORAL, power(t)) if t >= 2 else None))
    p.box(b, [-1, 1.5, -7], [2, 2, 1], sh(BASE, glow_all(CORAL_HI, power(t))))
    p.box(b, [-0.5, 4.5, -1], [1, 1, 4], sh(BASE, glow_all(CORAL, power(t))))
    if t >= 3:
        for s in (-1, 1):
            p.box(b, [s * 3 - 1, 1, -4], [2, 2, 6], mat(STEEL))
            p.box(b, [s * 3 - 0.5, 1.5, -5], [1, 1, 1], sh(BASE, glow_all(CORAL_HI, power(t))))
    p.clip("flare", 0.8, {"barrel": [(0, [0, 0, 0]), (0.12, [-10, 0, 0]), (0.8, [0, 0, 0])]}, loop=False)
    finish(p, "DETAIL", 0.45, "space_weapons", 0.55, 0, False, min_w=64, glow=True)


def rail_spine(t):
    """Two long steel rails held clear of the back, with a bone spike lying ready between them. I: short rails.
    II: a third clamp. III: longer rails, lit inside."""
    p = Part(name("rail_spine", t))
    n = 10 + 2 * t
    p.box("socket", [-2, -0.5, -4], [4, 1, 8], sh(ACCENT))
    b = p.bone("rails", pivot=(0, 1, 4))
    for s in (-1, 1):
        inner = "east" if s < 0 else "west"
        p.box(b, [s * 2 - 0.5, 2, 5 - n], [1, 2, n], mat(STEEL, (lambda face, x, y, fw, fh, i=inner: lit(VOLT_HI, 120) if face == i and y == 1 else None) if t >= 3 else None))
    p.box(b, [-0.5, 2.5, 6 - n], [1, 1, n - 3], horn())
    for i in range(2 if t == 1 else 3):
        p.box(b, [-3, 1, 2.5 - i * 4], [6, 2 if i else 4, 2], sh(DETAIL))
    p.box(b, [-1.5, 0.5, -2], [3, 1, 5], sh(BASE))
    p.clip("flare", 1.2, {"rails": [(0, [0, 0, 0]), (0.15, [-16, 0, 0]), (1.2, [0, 0, 0])]}, loop=False)
    finish(p, "DETAIL", 0.45, "space_weapons", 0.55, 0, False, min_w=64, glow=t >= 3)


def stun_gland(t):
    """A round gland with a blue charge swimming in it, held between two horn prongs that point forward. I: one gland.
    II: a second lobe. III: a taller gland, brighter still."""
    p = Part(name("stun_gland", t))

    def charge(face, x, y, fw, fh):
        return lit(VOLT if (x + y) % 2 else VOLT_HI, power(t)) if face != "down" and 0 < x < fw - 1 and 0 < y < fh - 1 else None

    p.box("socket", [-2.5, -0.5, -3], [5, 1, 7], sh(BASE))
    b = p.bone("gland", pivot=(0, 0, 0))
    p.box(b, [-2.5, 0.5, -2], [5, 3 + (t == 3), 4], sh(DETAIL, charge))
    if t >= 2:
        p.box(b, [-1.5, 0.5, 2], [3, 3, 3], sh(DETAIL, charge))
    for s in (-1, 1):
        chain(p, "prong" + ("l" if s < 0 else "r"), b, (s * 2, 2, -2), [(3, 1, 1, [-70, 0, 0]), (3, 1, 1, [-14, 0, s * 12])], lambda i, n: horn() if i else sh(ACCENT))
    p.box(b, [-0.5, 2, -4], [1, 1, 1], sh(BASE, glow_all(VOLT_HI, power(t))))
    p.clip("idle", 3.0, {"gland": [(0, [0, 0, 0]), (1.5, [-3, 0, 0]), (3.0, [0, 0, 0])]}, loop=True)
    p.clip("flare", 0.8, {"gland": [(0, [0, 0, 0]), (0.12, [-14, 0, 0]), (0.8, [0, 0, 0])]}, loop=False)
    finish(p, "DETAIL", 0.45, "space_weapons", 0.6, 0, False, min_w=64, glow=True)


def shock_fan(t):
    """Spines spread like a hand of cards, each with a blue bead on its tip. I: three. II: five. III: five, taller, with
    lit roots."""
    p = Part(name("shock_fan", t))
    p.box("socket", [-3, -0.5, -2], [6, 1, 4], sh(BASE))
    b = p.bone("fan", pivot=(0, 0, 0))
    p.box(b, [-2.5, 0.5, -1], [5, 2, 2], sh(DETAIL, seam(VOLT, power(t)) if t >= 3 else None))
    n = 3 if t == 1 else 5
    clips = {"fan": [(0, [0, 0, 0]), (0.15, [-24, 0, 0]), (0.9, [0, 0, 0])]}
    for i in range(n):
        k = i - (n - 1) / 2
        lean = -k * (30 if n == 3 else 22)
        chain(p, f"s{i}_", b, (k, 2, 0), [(4 + (t == 3), 1, 1, [-22, 0, lean]), (3, 1, 1, [-10, 0, 0]), (1, 2, 2, [0, 0, 0])],
              lambda j, m: sh(ACCENT) if j == 0 else horn() if j == 1 else sh(BASE, glow_all(VOLT_HI, power(t))))
        clips[f"s{i}_0"] = [(0, [0, 0, 0]), (0.15, [0, 0, -k * 6]), (0.9, [0, 0, 0])]
    p.clip("flare", 0.9, clips, loop=False)
    finish(p, "DETAIL", 0.45, "space_weapons", 0.6, 0, False, min_w=64, glow=True)


def shock_horn(t):
    """A forked horn with a blue arc between its points. I: a short fork. II: longer. III: a third point."""
    p = Part(name("shock_horn", t))
    p.box("socket", [-2, -0.5, -2], [4, 1, 4], sh(ACCENT))
    root = chain(p, "root", "socket", (0, 0, 0), [(3, 2, 2, [-20, 0, 0])], lambda i, n: rings(DETAIL, ACCENT, 2))
    for s in (-1, 1):
        chain(p, "fork" + ("l" if s < 0 else "r"), root, (s * 0.5, 2.5, 0), [(3 + (t > 1), 1, 1, [-10, 0, -s * 38]), (3, 1, 1, [-10, 0, s * 38])], lambda i, n: horn())
    if t >= 3:
        chain(p, "mid", root, (0, 2.5, 0.5), [(3, 1, 1, [14, 0, 0]), (3, 1, 1, [-20, 0, 0])], lambda i, n: horn())
    p.box(root, [-1.5, 4.5, -1], [3, 1, 1], sh(BASE, glow_all(VOLT, power(t))))
    if t >= 2:
        p.box(root, [-1.5, 6.5, -1.5], [3, 1, 1], sh(BASE, glow_all(VOLT_HI, power(t))))
    finish(p, "DETAIL", 0.45, "space_weapons", 0.2, 0, False, min_w=64, glow=True)


def arm_edge(t):
    """A long straight steel blade grown from the wrist, its edge toward the palm. II: a lit spine. III: a second,
    shorter blade."""
    p = Part(name("arm_edge", t))
    w = arm_bones(p, (4, 5, 4), (3, 6, 3), BASE, ACCENT)
    cuff(p, w, DETAIL)
    p.box("hand", [-1.5, w - 2, -2], [3, 2, 4], mat(STEEL))

    def blade(face, x, y, fw, fh):
        if face == "north" or (face == "east" and x >= fw - 1) or (face == "west" and x == 0):
            return fix(EDGE)
        return lit(CORAL, power(t)) if t >= 2 and face == "south" else None

    chain(p, "grip_0_", "hand", (0, w - 1.5, 0), [(7, 1, 3, [-14, 0, 0]), (6, 1, 2, [6, 0, 0]), (3 + (t > 1), 1, 1, [8, 0, 0])],
          lambda i, n: mat(STEEL, blade), sign=-1)
    if t >= 3:
        chain(p, "grip_1_", "hand", (0, w - 1, 2), [(5, 1, 2, [10, 0, 0]), (3, 1, 1, [-8, 0, 0])], lambda i, n: mat(STEEL, blade), sign=-1)
    p.clip("grip", 1.0, {"grip_0_0": [(0, [0, 0, 0]), (1.0, [34, 0, 0])]})
    finish(p, "ARM", 0.8, "space_weapons", 0.8, 105, True, view="side", glow=t >= 2)


def arm_breaker(t):
    """A fist swollen into a hammer head, steel-faced toward the palm. II: a spike behind. III: coral seams."""
    p = Part(name("arm_breaker", t))
    w = arm_bones(p, (4, 5, 4), (4, 5, 4), BASE, BASE)
    cuff(p, w, ACCENT)
    b = p.bone("grip_0_0", parent="hand", pivot=(0, w, 0))
    p.box(b, [-3, w - 5, -2.5], [6, 5, 5], sh(ACCENT, seam(CORAL, power(t)) if t >= 3 else None))
    p.box(b, [-2.5, w - 4.5, -4.5], [5, 4, 2], mat(STEEL))
    for x in (-2, 1):
        p.box(b, [x, w - 3, -5.5], [1, 1, 1], horn())
    if t >= 2:
        p.box(b, [-1, w - 3.5, 2.5], [2, 2, 2], mat(STEEL))
        p.box(b, [-0.5, w - 3, 4.5], [1, 1, 2], horn())
    p.clip("grip", 1.0, {"grip_0_0": [(0, [0, 0, 0]), (1.0, [30, 0, 0])]})
    finish(p, "ARM", 0.55, "space_weapons", 0.8, 105, True, view="side", glow=t >= 3)


def arm_shock(t):
    """A jabbing hand: two horn prongs with a blue charge held between them. II: a lit coil on the wrist. III: a third
    prong."""
    p = Part(name("arm_shock", t))
    w = arm_bones(p, (4, 5, 4), (3, 6, 3), BASE, BASE)
    cuff(p, w)
    p.box("hand", [-2, w - 3, -1.5], [4, 3, 3], sh(DETAIL, seam(VOLT, power(t)) if t >= 2 else None))
    for i, x in enumerate((-1.5, 1.5) if t < 3 else (-1.5, 1.5, 0)):
        chain(p, f"grip_{i}_", "hand", (x, w - 3, 1 if i == 2 else -0.5), [(3, 1, 1, [0, 0, 0]), (3, 1, 1, [10, 0, x * 8])],
              lambda j, n: sh(ACCENT) if j == 0 else horn(), sign=-1)
    p.box("hand", [-1, w - 6, -1], [2, 2, 1], sh(BASE, glow_all(VOLT_HI, power(t))))
    p.clip("grip", 1.0, {"grip_0_0": [(0, [0, 0, 0]), (1.0, [14, 0, 0])], "grip_1_0": [(0, [0, 0, 0]), (1.0, [14, 0, 0])]})
    finish(p, "ARM", 0.6, "space_weapons", 0.8, 105, True, view="side", glow=True)


if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in (beam_organ, rail_spine, stun_gland, shock_fan, shock_horn, arm_edge, arm_breaker, arm_shock):
        for tier in (1, 2, 3):
            fn(tier)
    kit.write_manifest()
    from make_redesign import snap_to_grid
    snap_to_grid()
    print(len(kit.MANIFEST), "parts written")
