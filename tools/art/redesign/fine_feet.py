"""More of the finer creature parts (see fine.py, which writes them): the twenty legs that ended in sticks and planks, each on a foot of
its own kind: hands, paws, hooves, a hopper's long sole, talons, pads, webs, shell claws, roots and rock.

A foot has mass where it meets the shin and thins toward its toes. No toe is thinner than two pixels before its claw. The first box on
ik_foot stands on y = 0 and its height is the ankle's.
"""
import math

from fine import *  # noqa: F401,F403
from fine_legs import scutes, DOWN

EMBER_HI, EMBER, EMBER_LO = (0xFF, 0xD0, 0x5A), (0xFF, 0x8A, 0x1E), (0xC4, 0x3C, 0x10)
BIO_HI, BIO = (0xC8, 0xFF, 0xE6), (0x5C, 0xF2, 0xB8)
SPORE_HI, SPORE = (0xF0, 0xFF, 0xA8), (0xB4, 0xF0, 0x4A)
GLINT_HI, CRYSTAL = (0xD8, 0xFB, 0xFF), (0x7F, 0xE8, 0xFF)
SHANK, SHANK_SH = (0xF2, 0xD8, 0x8A), (0xC0, 0x9A, 0x4A)


def lit(rgb, a=84): return ("lit", rgb, a)


def dyed(base, where, ch):
    """The same hide, in another of the creature's colours where where(c) says so."""
    def m(c):
        r = base(c)
        return (r[0], ch) if len(r) == 2 and r[1] == B and where(c) else r
    return m


def on_foot(c): return c.bone not in ("ik_haunch", "ik_upper", "ik_lower")


def low(c): return c.bone == "ik_lower" or on_foot(c)


def run(s, at, yaw, segs, tag="foot", joint="toe"):
    """A toe, a root or a claw: pieces one after another from at, each (across, tall, long[, turn, tip up, tag or material]) on from the
    end of the last. at is the middle of its foot end's underside; yaw turns it to the side (+ toward -x). It is a bone of its own that the
    game moves (core/look/FootMotion), of the kind joint names, and past its first piece another, the tip that curls. joint=None leaves it
    part of the foot. Returns where it ends."""
    x, y, z = at; pitch = 0; b = "ik_foot"
    if joint:
        s.toes = getattr(s, "toes", 0) + 1; b = s.bone(f"{joint}_{s.toes}", "ik_foot", (x, y, z))
    for i, g in enumerate(segs):
        w, h, l = g[:3]; yaw += g[3] if len(g) > 3 else 0; pitch = g[4] if len(g) > 4 else 0; t = g[5] if len(g) > 5 else tag
        how = dict(mat=t) if callable(t) else dict(tag=t)
        if i == 1 and joint in ("toe", "arm", "prop"): b = s.bone(f"tip_{s.toes}", b, (x, y + h / 2, z))
        s.box(b, (x - w / 2, y + 0.008 * i, z - l + 0.35 * (i > 0)), (w, h, l), rot=(pitch, yaw, 0), pivot=(x, y, z), **how)
        a, p = math.radians(yaw), math.radians(pitch); l -= 0.3
        x -= l * math.cos(p) * math.sin(a); z -= l * math.cos(p) * math.cos(a); y += l * math.sin(p)
    return x, y, z


def hip(s, w, d, back=0.0):
    """The top of a leg that keeps its own hide: where a body's markings are too bold to run down it (see haunch)."""
    s.box("ik_upper", (-w / 2, -7, -d / 2 + back), (w, 8, d)); s.box("ik_upper", (-w / 2 + 0.6, -10.4, -d / 2 + 1 + back), (w - 1, 5, d - 2))


def nailed(base, tone=0.4, colours=DARK):
    """A flat nail painted on the end of a toe."""
    def m(c):
        if c.n[2] < -0.5 and c.fy < max(1, c.fh - 1) or c.n[1] > 0.5 and c.fy == c.fh - 1: return ramp(colours, tone)
        return base(c)
    return m


def hoof(s, x, w, yaw, high=5, long=6, tag="dark"):
    """Half of a cloven hoof: a wall that slopes back from a long toe to the pastern."""
    at = dict(rot=(0, yaw, 0), pivot=(x, 0, 1)); j = 0.02 * (x > 0); b = s.bone("hoof_" + "ab"[x > 0], "ik_foot", (x, 0, 1.4))
    s.box(b, (x - w / 2, 0.01, 1.6 - long), (w, 2, long), tag, **at)
    s.box(b, (x - w / 2 + 0.03, 1.4 + j, 2.6 - long), (w, high - 1, long - 2), tag, rot=(-14, yaw, 0), pivot=(x, 1.4, 1))


# ------------------------------------------------------------------------------------------------ alien bodies' legs

def leg_walker():
    """A strider on an ostrich's foot: a tall ankle, one great padded toe with a hoof of a nail, a smaller one outside it, and a spur."""
    band = lambda c: low(c) or c.bone == "ik_upper" and c.tag == "skin" and fl(c.y) % 6 in (1, 2) and c.n[2] > 0.5
    s = leg("leg_walker", dyed(limb("scales", 41, 1, joined=True), band, D), (6, 13, 7), (4, 13, 4)); n = s.knee
    hip(s, 7, 9); s.box("ik_lower", (-2.5, n - 3, -2.6), (5, 5, 5)); s.box("ik_lower", (-1.5, n - 8, 0.7), (3, 7, 2), "shin")
    s.box("ik_foot", (-2.5, 0, -2.4), (5, 6, 5), "foot"); s.box("ik_foot", (-3, 0.04, -4), (6, 3, 6), "foot")
    run(s, (-1.2, 0.05, -3), 5, [(3, 3, 4), (3, 2, 3), (2, 2, 2, 0, 0, "horn")])
    run(s, (1.7, 0.06, -2.6), -20, [(3, 3, 3), (2, 2, 3), (1, 1, 2, 0, 0, "horn")])
    run(s, (0, 1.4, 2), 180, [(2, 2, 2), (1, 1, 2, 0, -20, "horn")], joint="prop")
    leg_done(s, 1.15); grain("leg_walker")


def leg_ape():
    """An ape's hind leg on a foot like a hand: a broad leathery sole under shaggy hair, three thick toes with flat nails, and a big toe
    that stands away to grip."""
    s = leg("leg_ape", limb("fur", 42, 0.6, joined=True), (7, 9, 9), (6, 8, 7)); n = s.knee
    haunch(s, 9, 10); s.box("ik_lower", (-3.4, n - 5, -3.9), (7, 6, 8)); sole = nailed(special)
    s.box("ik_foot", (-3.5, 0, -3), (7, 5, 7), "foot"); s.box("ik_foot", (-3.8, 0.04, -5.4), (8, 3, 10), "dark"); s.box("ik_foot", (-3, 2.6, -4.6), (6, 2, 4), "foot", rot=(14, 0, 0), pivot=(0, 3, -1))
    for x, a, l in ((-1.6, 5, 3), (1, -3, 3), (3.1, -11, 2)): run(s, (x, 0.06 + x * 0.01, -5), a, [(2, 3, l), (2, 2, 2, 0, 0, sole)], "dark")
    run(s, (-2.6, 0.12, -0.6), 48, [(3, 3, 5), (3, 2, 2, -14, 0, sole)], "dark")
    leg_done(s, 0.8); grain("leg_ape")


def leg_monkey():
    """A climber's leg on a long grasping foot: a furred heel, a dark palm, three round-ended toes and a thumb."""
    s = leg("leg_monkey", limb("fur", 43, 0.6, joined=True), (5, 8, 6), (3, 8, 3)); n = s.knee
    haunch(s, 6, 8); s.box("ik_lower", (-2, n - 3, -2.3), (4, 5, 4))
    s.box("ik_foot", (-2, 0, -1.6), (4, 4, 4), "foot"); s.box("ik_foot", (-2.5, 0.04, -5), (5, 2, 8), "dark"); s.box("ik_foot", (-2, 1.5, -4), (4, 2, 4), "foot", rot=(16, 0, 0), pivot=(0, 1.6, -1)); sole = nailed(special)
    for x, a, l in ((-1.1, 7, 3), (0.9, -4, 3), (2.2, -17, 2)): run(s, (x, 0.05 + 0.01 * x, -4.4), a, [(2, 2, l), (2, 2, 2, 0, 0, sole)], "dark")
    run(s, (-1.7, 0.1, -0.8), 52, [(2, 2, 4), (2, 2, 2, -16, 0, sole)], "dark")
    leg_done(s, 0.7); grain("leg_monkey")


def leg_centaur():
    """A stag's leg: a clean knee, a cannon bone in a dark stocking, feathers at the fetlock, a narrow cloven hoof and two dew claws."""
    s = leg("leg_centaur", dyed(limb("fur", 44, 0.8, joined=True), low, D), (5, 10, 6), (3, 12, 3)); n = s.knee
    haunch(s, 6, 8); s.box("ik_lower", (-2, n - 2.6, -2.2), (4, 4, 4))
    s.box("ik_foot", (-2, 0, -1.8), (4, 7, 4), "foot"); s.box("ik_foot", (-1.5, 3.4, 0.6), (3, 4, 3), "foot", rot=(-22, 0, 0), pivot=(0, 7, 2)); s.box("ik_foot", (-1, 2.4, 2), (2, 3, 2), "foot", rot=(-30, 0, 0), pivot=(0, 5, 2))
    for x in (1, -1):
        hoof(s, x * 1.3, 2, -x * 7); s.box("ik_foot", (x * 1.5 - 0.5, 2.2, 1.8), (1, 2, 2), "dark", rot=(-20, 0, 0), pivot=(x * 1.5, 4, 2))
    leg_done(s, 1.0); grain("leg_centaur")


def leg_browser():
    """A tall browser's leg: a knob of a knee, a pale stocking, a swollen fetlock and a hoof as round and broad as a plate, split in two."""
    s = leg("leg_browser", dyed(limb("smooth", 45, 0.2, joined=True), lambda c: c.bone == "ik_lower" and c.tag == "shin" and c.down > 0.4 or on_foot(c) and c.tag == "foot", A), (5, 13, 6), (3, 14, 3)); n = s.knee
    haunch(s, 7, 9); s.box("ik_lower", (-2.5, n - 3, -2.6), (5, 5, 5))
    s.box("ik_foot", (-2, 0, -1.8), (4, 8, 4), "foot"); s.box("ik_foot", (-2.5, 4.4, -2.3), (5, 3, 5), "mark")
    for x in (1, -1):
        hoof(s, x * 1.75, 3, -x * 5, 5, 7, "horn"); s.box("ik_foot", (x * 1.45 - 1, 2.6, 1.72), (2, 2, 2), "horn")
    leg_done(s, 1.15); grain("leg_browser")


def leg_hopper():
    """A spring: a great haunch, a thin shank, and a kangaroo's foot: a long padded sole, one great toe with a nail to push off from, and a
    small toe on each side."""
    s = leg("leg_hopper", dyed(limb("fur", 46, 0.5, joined=True), lambda c: on_foot(c), A), (6, 10, 10), (3, 12, 3)); n = s.knee
    haunch(s, 7, 12, 0.6); s.box("ik_lower", (-2, n - 3, -2.6), (4, 5, 5)); s.box("ik_lower", (-1, n - 9, 0.8), (2, 8, 2), "shin")
    s.box("ik_foot", (-2, 0, -1.6), (4, 4, 5), "foot"); s.box("ik_foot", (-2.5, 0.04, -6.6), (5, 2, 9), "foot"); s.box("ik_foot", (-1.98, 1.6, -5.8), (4, 2, 6), "foot", rot=(9, 0, 0), pivot=(0, 2, 0))
    run(s, (0.1, 0.05, -6), 0, [(3, 3, 3), (3, 2, 3), (2, 2, 2, 0, 0, "claw"), (1, 1, 1, 0, 0, "claw")])
    for x, a in ((-2, 12), (2.2, -12)): run(s, (x, 0.08 + 0.01 * x, -5), a, [(2, 2, 3), (1, 1, 2, 0, 0, "claw")])
    leg_done(s, 1.0); grain("leg_hopper")


def leg_prowler():
    """A great cat's leg: a deep haunch, a lean shank, and a broad round paw of four knuckled toes with hooked claws and a dew claw."""
    s = leg("leg_prowler", dyed(limb("fur", 47, 0.6, joined=True), lambda c: low(c) or c.tag == "skin" and abs(c.n[1]) < 0.5 and fl(c.y + c.z * 0.5) % 7 in (0, 1) and c.n[0] > 0.5 and c.z > -1 + hash2(fl(c.y + c.z * 0.5) // 7, 47) * 3, D), (5, 10, 8), (3, 12, 3)); n = s.knee
    hip(s, 6, 9); s.box("ik_lower", (-2, n - 3, -1.4), (4, 5, 4))
    s.box("ik_foot", (-2.5, 0, -2.2), (5, 5, 5), "foot"); s.box("ik_foot", (-3.5, 0.04, -4), (7, 3, 6), "foot"); s.box("ik_foot", (-3, 2, -3.6), (6, 2, 4), "foot", rot=(12, 0, 0), pivot=(0, 2.4, -1))
    for x, a, z in ((-2.7, 9, -3), (-0.92, 3, -3.9), (0.92, -3, -3.86), (2.7, -9, -2.96)):
        run(s, (x, 0.05 + 0.004 * a, z), a, [(2, 3, 2), (2, 2, 2), (1, 1, 2, 0, -4, "horn")])
    run(s, (-2.6, 2.4, -0.6), 14, [(1, 2, 2), (1, 1, 2, 0, -25, "horn")], joint="spur")
    leg_done(s, 1.0); grain("leg_prowler")


def leg_raptor():
    """A hunter's leg: a feathered thigh, a bare scaled shank, three thick spread toes with pads and long claws, and a sickle carried off
    the ground on the inner one."""
    bare = scutes(0.2)
    s = leg("leg_raptor", dyed(limb("scales", 48, 0.7, joined=True), low, A), (6, 12, 9), (3, 13, 3)); n = s.knee
    haunch(s, 7, 10, 0.4, muscle=False); s.box("ik_upper", (-2.6, -10, -4), (5, 5, 8))
    s.plane("ik_upper", (0, -13, 2.6), (0, 11, 7), quills(7, 11, [(0, 10, -30, 6, 2.6, -34), (0, 7.4, -44, 6, 2.6, -26), (0, 5, -58, 5, 2.6, -20)], tip="d", at=0.5), FR)
    s.box("ik_lower", (-2, n - 3, -2.2), (4, 5, 4)); s.box("ik_lower", (-1.52, n - 12, -2.04), (3, 10, 1), mat=bare)
    s.box("ik_foot", (-2, 0, -2), (4, 6, 4), mat=bare); s.box("ik_foot", (-2.5, 0.04, -3.4), (5, 3, 5), "foot")
    for x, a, l in ((-1.6, 24, 3), (0, 0, 4), (1.6, -24, 3)): run(s, (x, 0.05 + 0.002 * a, -2.4), a, [(3, 3, l), (2, 2, 3), (2, 2, 2, 0, 0, "horn"), (1, 1, 2, 0, 0, "horn")])
    run(s, (0, 0.6, 1.6), 180, [(2, 2, 2), (1, 1, 2, 0, -8, "horn")], joint="prop")
    run(s, (-2.1, 2.2, -2), 16, [(2, 2, 3, 0, 22), (2, 2, 2, 0, 34, "claw"), (1, 2, 2, 0, -20, "claw"), (1, 1, 1, 0, -50, "claw")], joint="spur")
    leg_done(s, 1.15); grain("leg_raptor")


def leg_pillar():
    """A column: as thick at the ankle as at the hip, a plate over the knee, and a round elephant's foot that spreads under the weight,
    with five broad nails."""
    s = leg("leg_pillar", limb("scales", 49, 0.5, joined=True), (9, 10, 9), (7, 9, 7)); n = s.knee
    haunch(s, 10, 11); s.box("ik_lower", (-4, n - 3, -4.6), (8, 5, 3), "mark"); s.box("ik_lower", (-3, n - 4.6, -4.2), (6, 3, 2), "mark")
    s.box("ik_foot", (-4, 0, -4), (8, 5, 8), "foot"); s.box("ik_foot", (-5, 0.03, -3.5), (10, 3, 7), "foot"); s.box("ik_foot", (-3.5, 0.05, -5), (7, 3, 10), "foot")
    s.box("ik_foot", (-4.02, 0.07, -4.02), (8, 3, 8), "foot", rot=(0, 45, 0), pivot=(0, 0, 0))
    for x, z, a, w in ((0, -4.6, 0, 3), (-2.7, -4.3, 14, 2), (2.7, -4.3, -14, 2), (-4.4, -2.7, 52, 2), (4.4, -2.7, -52, 2)): run(s, (x, 0.09 + 0.01 * (x > 0), z), a, [(w, 2, 1, 0, 0, "horn")], joint=None)
    leg_done(s, 0.9); grain("leg_pillar")


def leg_tentacle():
    """A soft trunk of a leg that parts into five thick arms where it meets the ground, pale and suckered beneath, each curled up at its tip."""
    def cup(base):
        def m(c):
            r = base(c)
            if on_foot(c) and (c.n[1] < -0.5 or abs(c.n[1]) < 0.5 and c.fy == c.fh - 1): return (1 + 1.4 * (c.fx % 2), A)
            if c.bone == "ik_lower" and c.tag == "shin" and c.n[2] < -0.5 and c.fx in (1, c.fw - 2): return (1 + 1.4 * (c.fy % 2), A)
            return r
        return m
    s = leg("leg_tentacle", cup(limb("smooth", 50, 0.3, joined=True)), (6, 10, 6), (5, 10, 5)); n = s.knee
    haunch(s, 8, 8); s.box("ik_lower", (-3, n - 3, -3), (6, 6, 6))
    s.box("ik_foot", (-3, 0, -3), (6, 4, 6), "foot"); s.box("ik_foot", (-3.4, 0.03, -3.4), (7, 3, 7), "foot", rot=(0, 45, 0), pivot=(0, 0, 0))
    for i, (a, t) in enumerate(((4, 14), (74, -20), (146, 18), (-140, -18), (-68, 20))):
        r = math.radians(a); run(s, (-math.sin(r) * 2, 0.05 + 0.015 * i, -math.cos(r) * 2), a, [(3, 3, 4), (2, 2, 3, t, 0), (2, 2, 2, t, 28), (1, 1, 2, t, 62, "mark")], joint="arm")
    leg_done(s, 0.85); grain("leg_tentacle")


def leg_crawler():
    """A crab's leg: a ridged thigh, a crystal standing on the knee, an armoured shin, and a foot of two shell prongs that close like
    pincers, with a prop behind."""
    def shard(c): return lit(CRYSTAL if c.down > 0.5 else GLINT_HI)
    s = leg("leg_crawler", dyed(limb("smooth", 51, 0.6, joined=True), lambda c: on_foot(c), D), (4, 12, 5), (3, 14, 3)); n = s.knee
    s.box("ik_upper", (-2.5, -7, -3.2), (5, 7, 6)); s.box("ik_lower", (-2.5, n - 3, -2.5), (5, 5, 5)); s.box("ik_lower", (-2, n - 8, -2), (4, 5, 4))
    s.box("ik_lower", (-1, n + 1, -1), (2, 4, 2), mat=shard, rot=(-14, 0, 0), pivot=(0, n + 1, 0))
    s.box("ik_foot", (-2, 0, -2), (4, 5, 4), "foot"); s.box("ik_foot", (-2.5, 1, -2.6), (5, 3, 5), "foot")
    for x, a in ((-1.4, 20), (1.4, -20)): run(s, (x, 0.05 + 0.02 * (x > 0), -1.6), a, [(3, 3, 3), (2, 2, 3, -a * 1.1), (1, 1, 2, -a * 0.6, 0, "horn")])
    run(s, (0, 0.04, 1.4), 180, [(2, 2, 2), (1, 1, 2, 0, 0, "horn")], joint="prop")
    leg_done(s, 1.1, glow=True); grain("leg_crawler")


def leg_stilt():
    """A stilt: a short thigh, a ball of a knee, a shin like a cane, and a tripod of hooked claws under a bristling cuff."""
    s = leg("leg_stilt", dyed(limb("smooth", 52, 0.5, joined=True), low, D), (3, 10, 3), (2, 16, 2)); n = s.knee
    s.box("ik_upper", (-2, -5, -2), (4, 5, 4)); s.box("ik_lower", (-2, n - 2.4, -2), (4, 5, 4))
    s.box("ik_foot", (-1, 0, -1), (2, 5, 2), "foot"); s.box("ik_foot", (-1.5, 1, -1.5), (3, 3, 3), "foot")
    for a, l in ((0, 3), (125, 2), (-125, 2)): run(s, (0, 0.05 + a * 0.0002, 0), a, [(2, 2, l + 1), (1, 1, 3, 0, 0, "horn")], joint="prop" if a else "toe")
    leg_done(s, 1.15); grain("leg_stilt")


def leg_peg():
    """One of many: a short jointed leg in a shell, on a blunt hoof of horn split in two."""
    s = leg("leg_peg", dyed(limb("smooth", 53, 0.5, joined=True), low, D), (3, 6, 3), (2, 8, 2)); n = s.knee
    s.box("ik_upper", (-2.5, -4, -2.5), (5, 4, 5)); s.box("ik_lower", (-1.5, n - 2, -1.5), (3, 4, 3))
    s.box("ik_foot", (-1, 0, -1), (2, 4, 2), "foot"); s.box("ik_foot", (-1.5, 1, -1.5), (3, 2, 3), "foot")
    for x, a in ((-0.8, 18), (0.8, -18)): run(s, (x, 0.04 + 0.01 * (x > 0), 0.4), a, [(2, 2, 2, 0, 0, "horn"), (1, 1, 2, 0, 0, "horn")])
    run(s, (0, 0.03, 0.8), 180, [(1, 1, 2, 0, 0, "horn")], joint="prop")
    leg_done(s, 0.6); grain("leg_peg")


# ------------------------------------------------------------------------------------------------ planets' own legs

def abyssal_paddles():
    """Selke's: a short thick limb on a diver's foot: four strong rays spread from the ankle with a solid web between them, scalloped at its
    edge and lit at each toe's round end."""
    def web(c): return (1.6 + 0.8 * (c.fy % 3 == 2) + (0.8 if c.n[1] < 0.5 else 0), B)

    def bead(c): return lit(BIO_HI if c.n[1] > 0.5 and (c.fx + c.fy) % 2 else BIO, 100) if c.n[1] > 0.5 or c.n[2] < -0.5 else (1.5, A)
    s = leg("abyssal_paddles", limb("smooth", 61, 0.6, joined=True), (6, 8, 6), (5, 8, 5)); n = s.knee
    haunch(s, 7, 8); s.box("ik_lower", (-3, n - 3, -3), (6, 5, 6)); s.box("ik_lower", (-1.5, n - 7, -2.8), (3, 5, 1), "belly")
    s.box("ik_foot", (-3, 0, -2.6), (6, 4, 6), "foot"); s.box("ik_foot", (-3.4, 0.03, -3.6), (7, 2, 6), "foot")
    for i, a in enumerate((28, 0, -28)): run(s, (-math.sin(math.radians(a)) * 1.5, 0.08 + 0.02 * i, -1.6), a, [(3, 1, 4, 0, 0, web), (5, 1, 3, 0, 0, web), (6, 1, 2, 0, 0, web)], joint="web")
    for i, (a, l) in enumerate(((44, 5), (14, 6), (-14, 6), (-44, 5))):
        run(s, (-math.sin(math.radians(a)) * 2.2, 0.03 + 0.01 * i, -1.6 - math.cos(math.radians(a))), a, [(2, 2, l), (2, 2, 3, 0, 0, "belly"), (2, 2, 1, 0, 0, bead)])
    leg_done(s, 0.7, glow=True); grain("abyssal_paddles")


def aerial_talons():
    """Loft's: a down thigh over a bare golden shank, and an eagle's foot: three thick scaled toes and one behind, each with a long dark
    talon that hooks into the edge it lands on."""
    def gold(c): return ("fix", SHANK if c.n[1] > 0.5 or c.fy % 3 != 2 and c.n[1] > -0.5 else SHANK_SH)
    down = limb("fur", 62, 0.4, joined=True)
    s = leg("aerial_talons", lambda c: gold(c) if c.tag == "shin" else down(c), (6, 9, 6), (3, 13, 3)); n = s.knee
    haunch(s, 7, 9, muscle=False); s.box("ik_upper", (-3.5, -8.4, -3.5), (7, 6, 7))
    for x in (1, -1): s.plane("ik_upper", (x * 3.6, -11, -4), (0, 4, 8), ["wwwwwwww", "wgwwgwwg", "g.wg.wg.", "..g..g.."], DOWN)
    for z in (3.6, -3.6): s.plane("ik_upper", (-4, -11, z), (8, 4, 0), ["wwwwwwww", "wgwwgwwg", "g.wg.wg.", "..g..g.."], DOWN)
    s.box("ik_lower", (-2, n - 2, -2), (4, 3, 4), mat=gold)
    s.box("ik_foot", (-2, 0, -2), (4, 5, 4), mat=gold); s.box("ik_foot", (-2.5, 0.04, -2.6), (5, 3, 5), mat=gold)
    for a, l in ((30, 3), (0, 4), (-30, 3), (180, 2)):
        r = math.radians(a); run(s, (-math.sin(r) * 1.4, 0.05 + 0.0006 * a, -math.cos(r) * 1.6), a, [(2, 3, l, 0, 0, gold), (2, 2, 2, 0, 0, gold), (2, 2, 2, 0, 8, "claw"), (1, 1, 2, 0, -12, "claw")], joint="prop" if a == 180 else "toe")
    leg_done(s, 1.0); grain("aerial_talons")


def lithic_stilts():
    """Hush's: a long leg of jointed stone for a light world: a slate cap on the knee, one lit seam down the shin, and four toes of
    split rock, each standing on a long point of crystal."""
    def rock(k=0): return lambda c: (c.tone + 0.5 + k + (0.8 if hash2(c.fx // 2, c.fy, 63) < 0.2 else 0), B)

    def seam(c): return lit(CRYSTAL if c.fy % 5 else GLINT_HI) if c.n[2] < -0.5 and c.fy % 6 != 5 else (2.4, B)

    def shard(c): return lit(GLINT_HI if c.n[1] > 0.5 and c.fx % 3 else CRYSTAL, 90)
    s = leg("lithic_stilts", limb("smooth", 63, 0.6, joined=True), (5, 12, 5), (3, 13, 3)); n = s.knee
    haunch(s, 6, 8); s.box("ik_lower", (-2.5, n - 3, -2.8), (5, 5, 5), "belly"); s.box("ik_lower", (-0.5, n - 11, -1.7), (1, 8, 1), mat=seam)
    s.box("ik_foot", (-2, 0, -2), (4, 6, 4), mat=rock()); s.box("ik_foot", (-2.5, 1.5, -2.5), (5, 4, 5), mat=rock(0.5), rot=(0, 45, 0), pivot=(0, 0, 0))
    for i, (a, l) in enumerate(((42, 4), (0, 5), (-42, 4))):   # knuckles of slate, and a long crystal that stands on its point
        r = math.radians(a); run(s, (-math.sin(r) * 1.6, 2.5 + 0.02 * i, -math.cos(r) * 1.6), a, [(3, 3, l, 0, -10, rock(0.3)), (2, 2, 4, 0, -23, shard)])
    run(s, (0, 2.2, 1.8), 180, [(3, 3, 3, 0, -8, rock()), (2, 2, 3, 0, -30, shard)], joint="prop")
    leg_done(s, 0.95, glow=True); grain("lithic_stilts")


def crust(seed, some=0.1, ch=B, foot=0.0):
    """Cooled rock with fire in its cracks: some is how many of its sides' pixels are lit, foot how many more are in the lowest row."""
    def m(c):
        h = hash2(c.fx + c.fy // 2, c.fy, seed, fl(c.x))
        if abs(c.n[1]) < 0.5 and c.fh > 1 and h < some + (foot if c.fy == c.fh - 1 else 0): return lit(EMBER_HI if h < some * 0.25 else EMBER)
        return (c.tone + 0.9 + (0.6 if hash2(c.fx // 2, c.fy // 2, seed) < 0.3 else 0), ch)
    return m


def ember(c): return lit(EMBER_HI if (c.fx + c.fy) % 3 == 0 else EMBER, 90)


def magma_treads(t):
    """The Nether's: a stout leg in a boot of crust that cools into a round foot of three blunt toes, with fire showing in the clefts
    between them. II adds a shin guard and two outrigger toes; III a vent at the knee and a spur at the heel, and the cracks climb the shin."""
    name = "magma_treads" + ("" if t == 1 else f"_{t}")
    s = leg(name, limb("smooth", 64, 0.8, joined=True), (6, 9, 6), (5, 9, 5)); n = s.knee
    haunch(s, 8, 9); s.box("ik_lower", (-3, n - 8, -3), (6, 7, 6), mat=crust(64, 0.02 if t < 3 else 0.09))
    s.box("ik_foot", (-4, 0, -3.6), (8, 6, 8), mat=crust(65, 0.03)); s.box("ik_foot", (-4.6, 0.03, -3), (9, 4, 7), mat=crust(66, 0.02, foot=0.3)); s.box("ik_foot", (-3.6, 0.4, -4.4), (7, 2, 2), mat=ember)
    for x, a in ((-3, 11), (0, 0), (3, -11)): run(s, (x, 0.05 + 0.002 * a, -3), a, [(3, 4, 2, 0, 0, crust(67, 0.02)), (3, 3, 2, 0, 0, crust(68, 0.02)), (2, 2, 1, 0, 0, crust(69, 0.02, foot=0.6))])
    if t >= 2:
        s.box("ik_lower", (-2.48, n - 6, -4.2), (5, 7, 2), mat=crust(69, 0.07, A))
        for x in (1, -1): run(s, (x * 4, 0.07 + 0.01 * x, -0.6), -x * 58, [(3, 3, 3, 0, 0, crust(70, 0.05)), (2, 2, 2, 0, 0, crust(71, 0.05))], joint="prop")
    if t >= 3:
        s.box("ik_lower", (-1.5, n - 0.6, -5.4), (3, 3, 3), mat=lambda c: ember(c) if c.n[2] < -0.5 else crust(72, 0)(c), rot=(24, 0, 0), pivot=(0, n, -3))
        run(s, (0, 1.4, 3.6), 180, [(3, 3, 2, 0, 12, crust(73, 0.03)), (2, 2, 2, 0, 20, "horn"), (1, 1, 2, 0, 30, "horn")], joint="prop")
    leg_done(s, 0.85, glow=True); grain(name)


def scoria_striders():
    """Scald's: a stocky basalt leg on a lava walker's foot, three thick
    clinker toes spread wide and hooked, and one behind: a rust guard on the shin, and heat
    still showing where they join."""
    s = leg("scoria_striders", limb("scales", 74, 0.8, joined=True), (6, 9, 6), (5, 9, 5)); n = s.knee
    haunch(s, 8, 9); s.box("ik_lower", (-3, n - 3, -3.4), (6, 5, 6), mat=crust(75, 0.03)); s.box("ik_lower", (-2.48, n - 6.4, -3.9), (5, 6, 2), mat=crust(76, 0.04, A))
    s.box("ik_foot", (-3, 0, -2.6), (6, 5, 6), mat=crust(77, 0.03)); s.box("ik_foot", (-4, 0.03, -3.6), (8, 3, 8), mat=crust(78, 0.02, foot=0.35)); s.box("ik_foot", (-3.5, 0.5, -4.4), (7, 1, 2), mat=ember)
    for x, a, l in ((-2.8, 34, 4), (0, 0, 5), (2.8, -34, 4)): run(s, (x, 0.05 + 0.001 * a, -2.8), a, [(4, 3, l, 0, 0, crust(80, 0.03, A)), (3, 3, 3, 0, 0, crust(81, 0.03, A)), (2, 2, 2, 0, 0, "claw")])
    run(s, (0, 0.06, 3.8), 180, [(4, 3, 2, 0, 0, crust(80, 0.03, A)), (2, 2, 2, 0, 0, "claw")], joint="prop")
    leg_done(s, 0.85, glow=True); grain("scoria_striders")


def mammoth_pillars():
    """Brumal's: a column in a shaggy trouser of wool that hangs over a wide round foot with four ivory nails, for standing on snow."""
    s = leg("mammoth_pillars", dyed(limb("fur", 82, 0.2, joined=True), low, A), (8, 9, 8), (7, 9, 7)); n = s.knee
    def pad(c): return (c.tone + 1.4 + 0.4 * (c.fy % 2), A)
    haunch(s, 9, 10); s.box("ik_lower", (-4, n - 6, -4), (8, 7, 8))
    s.box("ik_foot", (-4, 0, -4), (8, 7, 8), "foot"); s.box("ik_foot", (-4.5, 0.03, -5.6), (9, 3, 10), mat=pad); s.box("ik_foot", (-5.5, 0.05, -3.9), (11, 3, 7), mat=pad)
    for i, (a, w, z, h) in enumerate(((0, 4, -4.6, 3), (38, 4, -5, 5), (-38, 4, -5, 4), (72, 4, -5, 4), (-72, 4, -5, 5), (108, 4, -5, 5), (-108, 4, -5, 4), (145, 4, -5, 4), (-145, 4, -5, 5), (180, 4, -4.6, 4))):   # locks of wool all round, each its own length
        s.box("ik_foot", (-w / 2, 6.6 - h, z), (w, h, 2), "foot", rot=(0, a, 0), pivot=(0, 7, 0))
    for x, a in ((-3.6, 15), (-1.25, 4), (1.25, -4), (3.6, -15)): run(s, (x, 0.08 + 0.002 * a, -4.8 + 0.12 * abs(a) / 2), a, [(2, 2, 2, 0, 0, "horn")], joint=None)
    leg_done(s, 0.9); grain("mammoth_pillars")


def mycel_creepers():
    """Verdance's: a stem of a leg under a small lit cap at the knee, that swells at the ankle and parts into five gnarled roots, each its own
    length and bend, with light in the tips."""
    def bark(k=0): return lambda c: (c.tone + k + (0.9 if hash2(c.fx, c.fy // 3, 86) < 0.3 else 0), A)

    def tip(c): return lit(SPORE_HI if c.n[1] > 0.5 else SPORE, 100)

    def cap(c): return lit(SPORE, 70) if c.n[1] < -0.5 and c.fx % 3 == 0 else (c.tone - 0.2 + (0.9 if c.fy == c.fh - 1 and abs(c.n[1]) < 0.5 else 0), B)
    s = leg("mycel_creepers", dyed(limb("smooth", 87, 0.5, joined=True), low, A), (5, 10, 5), (3, 12, 3)); n = s.knee
    haunch(s, 6, 7); s.box("ik_lower", (-2, n - 2.4, -2), (4, 4, 4), mat=bark(0.3))
    for y, w, l, a in ((n - 2.6, 4, 3, -10), (n - 5.4, 3, 2, 12)): s.box("ik_lower", (1.2, y, -w / 2), (l, 1, w), mat=cap, rot=(0, a, 8), pivot=(1.2, y, 0)); s.box("ik_lower", (1.2, y + 0.8, -w / 2 + 0.6), (l - 1, 1, w - 1), mat=cap, rot=(0, a, 8), pivot=(1.2, y, 0))
    s.box("ik_lower", (-1.6, n - 7, -1.7), (1, 5, 1), mat=bark(0.6)); s.box("ik_lower", (0.7, n - 10, -1.6), (1, 6, 1), mat=bark(0.6))
    s.box("ik_foot", (-2, 0, -2), (4, 6, 4), mat=bark()); s.box("ik_foot", (-2.6, 0.03, -2.6), (5, 3, 5), mat=bark(0.3), rot=(0, 40, 0), pivot=(0, 0, 0))
    for i, (a, t, l) in enumerate(((62, -24, 3), (22, 20, 4), (-14, -16, 4), (-54, 22, 3), (170, 20, 2))):
        r = math.radians(a); run(s, (-math.sin(r) * 1.6, 0.05 + 0.02 * i, -math.cos(r) * 1.6), a, [(3, 3, l, 0, 0, bark()), (2, 2, 3, t, 0, bark(0.3)), (2, 1, 2, -t * 1.5, 0, bark(0.5)), (1, 1, 1, 0, 0, tip)], joint="prop" if abs(a) > 90 else "toe")
    leg_done(s, 0.9, glow=True); grain("mycel_creepers")


def all_treads():
    for t in (1, 2, 3): magma_treads(t)


all_treads.__name__ = "magma_treads"
ALL = [leg_walker, leg_ape, leg_monkey, leg_centaur, leg_browser, leg_hopper, leg_prowler, leg_raptor, leg_pillar, leg_tentacle, leg_crawler, leg_stilt, leg_peg,
       abyssal_paddles, aerial_talons, lithic_stilts, all_treads, scoria_striders, mammoth_pillars, mycel_creepers]
