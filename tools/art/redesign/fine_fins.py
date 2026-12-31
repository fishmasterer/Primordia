"""Fins and tail ends, drawn in the finer art and built solid: every ray, lobe and plume is a slab with an edge you can see, not a picture on a
plane. Each is made of several bones, so that a wave can run through it (core/look/FinMotion moves them by name):

- fin_r0, fin_r1 ...: the rays of a fan, front to back. They ripple one after another, and lie down or stand up together.
- fin_1, fin_2 ...: lengths of a lobe from its root out, each bending a little after the one before it.

Measures are the sheet's own pixels, one and a half to a model pixel.
"""
import math
import os
import sys

sys.path[:0] = [os.path.dirname(os.path.abspath(__file__)), os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")]
from fine import B, A, D, Sculpt, limb, ramp, hash2, grain, finish, fl, BONE  # noqa: E402
from fine_wings import feather  # noqa: E402


def blade(root=0.3, body=A, hem=D, ribs=0, dark=0.0):
    """The skin of a fin on a slab whose far end is up: hide at its foot, thin and lighter further out, and a hem of another colour."""
    def m(c):
        u = 1 - c.down; H = c.size[1]; left = c.down * H
        t = 2.0 - 0.7 * u + dark + (0.5 if hash2(fl(c.z), fl(c.y) // 3, 5) < 0.16 else 0)
        if c.n[1] > 0.5: return (0.8, hem)
        if abs(c.n[0]) < 0.5: t += 0.9
        if left < 1.6: return (1.2 if left < 1 else 2.2, hem)
        if u < root + (hash2(fl(c.z), 3) - 0.5) * 0.16: return (t + 0.4, B)
        if ribs and fl(c.z) % ribs == 0: t += 0.7
        return (t, body)
    return m


def spine_ray(c):
    """A ray: hide-coloured at the root, bare bone at its point."""
    if c.down < 0.3: return ramp(BONE, c.tone - 0.2 + c.down * 2)
    return (max(0, c.tone - 0.2), D)


def fin_dorsal():
    """A sailfish's back fin: seven stout rays with bone points, highest in front of the middle, and a solid skin that dips between them."""
    s = Sculpt("fin_dorsal", limb("smooth", 71, 0)); s.bone("fin")
    s.box("socket", (-2.5, -1.6, -11), (5, 3, 22)); s.box("socket", (-1.5, 0.8, -10), (3, 1, 20))
    H = [10, 15, 18, 17, 14, 11]
    for i, h in enumerate(H):
        z = -10 + i * 3.7; b = s.bone(f"fin_r{i}", "fin", pivot=(0, 0, z + 1), rot=(2 + i * 4, 0, 0)); after = H[i + 1] if i + 1 < len(H) else 5
        s.box(b, (-1, 0, z), (2, h - 4, 1), mat=lambda c: (c.tone + 0.2, D)); s.box(b, (-0.5, h - 5, z), (1, 6, 1), mat=spine_ray)
        s.box(b, (-0.49, 0, z + 0.9), (1, h - 4, 2), mat=blade())
        if i + 1 < len(H): s.box(b, (-0.51, 0, z + 2.8), (1, max(3, round((h + after) / 2 - 5)), 3), mat=blade())
    finish(s.p, "FIN", 0.6, "tail", 0.5, 0, False, min_w=64); grain("fin_dorsal")


def fin_side():
    """A side fin like a flying fish's: a fleshy root and six solid rays that open like a hand of cards and close again as it rows."""
    s = Sculpt("fin_side", limb("smooth", 72, 0)); s.bone("fin")
    s.box("fin", (-2, -1.5, -3), (4, 4, 6)); s.box("fin", (-1.5, 1.6, -2.4), (3, 2, 5))
    for i, (h, w, turn) in enumerate(((15, 3, 14), (16, 3, 29), (15, 3, 44), (13, 3, 59), (11, 3, 74), (8, 3, 90))):
        b = s.bone(f"fin_r{i}", "fin", pivot=(0, 2, -1), rot=(turn, 0, 0)); x = -0.5 + (0.3 if i % 2 else 0)
        s.box(b, (x, 1.6, -1 - w / 2), (1, h, w), mat=blade(0.24, dark=0.4 * (i % 2)))
        if i == 0: s.box(b, (-1, 1.2, -3.4), (2, h - 3, 2), mat=lambda c: (c.tone, B if c.down > 0.35 else D))
    finish(s.p, "FIN", 0.45, "tail", 0.6, 95, True); grain("fin_side")


def fin_flipper():
    """A sea turtle's flipper: one thick paddle, swept back and thinning to a round end, bent a little further at each length."""
    s = Sculpt("fin_flipper", limb("scales", 73, 0)); b = s.bone("fin", rot=(16, 0, 0)); y = 0.0

    def hide(c):
        t = c.tone + (0.6 if (fl(c.z) + 2 * (fl(c.y) // 3)) % 4 == 0 or fl(c.y) % 3 == 0 else 0) - 0.3
        return (t + (0.7 if abs(c.n[1]) < 0.5 and c.fx in (0, c.fw - 1) else 0), D if c.y > 3 + hash2(fl(c.z), 4) * 3 else B)
    for i, (l, w, t, turn) in enumerate(((5, 6, 3, 14), (6, 7, 2, 12), (5, 6, 2, 14), (4, 4, 1, 12))):
        if i: b = s.bone(f"fin_{i}", b, pivot=(0, y, 0), rot=(turn, 0, 0))
        s.box(b, (-t / 2 + 0.01 * i, y - 0.8, -w * 0.45), (t, l + 1, w), mat=hide); s.box(b, (-t / 2 - 0.4, y - 0.4, -w * 0.45 - 1), (max(1, t), l, 2), mat=lambda c: (c.tone + 0.2, B)) if i < 3 else None
        y += l
    s.box("socket", (-2.5, -1.6, -3), (5, 3, 7)); finish(s.p, "FIN", 0.4, "alien", 0.6, 100, True); grain("fin_flipper")


def lobe(s, name, parent, at, up, steps, mat):
    """Half of a tail fluke, running up (or down) and back from `at`, (y, z), in lengths that each lean further back: (length, chord, lean)."""
    y, z = at; b = parent
    for i, (l, w, lean) in enumerate(steps):
        b = s.bone(f"{name}_{i + 1}", b, pivot=(0, y, z), rot=(lean if up < 0 else -lean, 0, 0)); t = 2 if i < 2 else 1
        s.box(b, (-t / 2 + 0.01 * i, y - (0.6 if up > 0 else l), z - w), (t, l + 1, w), mat=mat(i, up, w))
        s.box(b, (-t / 2 - 0.5, y - (0.4 if up > 0 else l - 0.4), z - 1), (t + 1, l, 2), mat=lambda c, i=i: (c.tone + 0.1, B if i == 0 else D))
        y += up * l


def fin_tail():
    """A shark's tail: the body runs out thin into a crescent of two solid lobes, the upper one longer, stiff in front and notched behind."""
    s = Sculpt("fin_tail", limb("smooth", 74, 0)); s.bone("tail_end")
    s.box("tail_end", (-2.5, -2.5, -4), (5, 5, 6)); s.box("tail_end", (-1.5, -2, -9), (3, 4, 6)); f = s.bone("fin", "tail_end", pivot=(0, 0, -6))

    def mat(i, up, w):
        def m(c):
            back = (c.fx if c.face == "west" else c.fw - 1 - c.fx) if abs(c.n[0]) > 0.5 else 9   # px in from the trailing edge
            t = 1.4 + 0.2 * i
            if abs(c.n[0]) < 0.5: return (2.8, D if c.n[2] < -0.5 or i == 3 else A)
            if back < 1: return (1.4, D)
            if i == 0 and back > w * 0.5: return (t + 0.4, B)
            return (t + (0.7 if fl(c.y * 0.8 + c.z * 0.4) % 3 == 0 else 0), A)
        return m
    s.box(f, (-1, -3, -11), (2, 6, 5), mat=lambda c: (c.tone + 0.2, B))
    lobe(s, "fin_up", f, (1.5, -7), 1, [(6, 12, 40), (6, 9, 6), (6, 6, 6), (5, 3, 6)], mat); lobe(s, "fin_low", f, (-1.5, -7), -1, [(5, 11, 42), (5, 7, 6), (4, 4, 6)], mat)
    finish(s.p, "FIN", 0.6, "tail", 0, 0, False, view="rear", min_w=64); grain("fin_tail")


def tail_run(s, steps):
    """The tail itself carried on past the body: lengths of (long, across, tall, turn). Gives the last bone and where it ends."""
    b, z = "tail_end", 2.5
    for i, (l, w, h, rx) in enumerate(steps):
        b = s.bone(f"ext{i}", b, pivot=(0, 0, z), rot=(rx, 0, 0)); s.box(b, (-w / 2, -h / 2, z - l), (w, h, l + 1)); z -= l
    return b, z


def tail_fins():
    """A tail fan: the tail runs on and thins, and ends in seven solid feathers that spread and close, with short soft ones over their roots."""
    s = Sculpt("tail_fins", limb("fur", 95, 0)); s.bone("tail_end"); b, z = tail_run(s, ((6, 5, 5, -12), (6, 4, 4, -14), (5, 3, 3, -14)))
    z += 3; f = s.bone("fin", b, pivot=(0, 0, z), rot=(-6, 0, 0))
    for i in range(7):
        k = i - 3; n = s.bone(f"fin_r{i}", f, pivot=(0, 0, z)); feather(s, n, (k * 0.5, z), -90 - k * 13, 5, 24 - abs(k) * 2, -0.4 - 0.35 * (abs(k) % 2) - 0.12 * abs(k), ch=A, tip=D, at=0.76)
    for i in range(5):
        k = i - 2; feather(s, f, (k * 0.8, z), -90 - k * 15, 4, 11 - abs(k), 0.6 - 0.3 * (abs(k) % 2), ch=B, tip=B, at=1, solid=True)
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear", min_w=64); grain("tail_fins")


def tail_blade():
    """The tail runs on thick, thins evenly, and ends in a hooked blade of bone, thick along its back and ground to an edge."""
    s = Sculpt("tail_blade", limb("scales", 6, 0)); s.bone("tail_end"); b, z = tail_run(s, ((6, 5, 5, -4), (6, 4, 4, 3), (5, 3, 3, 8), (5, 3, 3, 10)))
    s.box(b, (-2, -2.5, z - 1), (4, 5, 4), "mark")

    def steel(c): return ramp(BONE, c.tone + 1.3 - (0.8 if fl(c.z) % 5 == 0 else 0))
    for i, (l, h, rx) in enumerate(((5, 5, 6), (5, 6, 12), (5, 5, 14), (4, 4, 16), (4, 2, 16))):
        b = s.bone(f"blade{i}", b, pivot=(0, 0, z), rot=(rx, 0, 0)); w = 2 if i < 3 else 1
        s.box(b, (-w / 2, -1, z - l), (w, 2, l + 1), mat=steel)                                                                 # the back
        if h > 2: s.box(b, (-0.5, -h + 0.5, z - l - 0.2), (1, h - 1, l + 1), mat=lambda c: ramp(BONE, -0.4 if c.down * c.size[1] > c.size[1] - 1.2 else c.tone - 0.3))
        z -= l
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear"); grain("tail_blade")


def detail_tail_club():
    """An armoured dinosaur's club: the tail stiffens between bony splints and ends in a heavy knob of fused plates, two great ones at the sides."""
    s = Sculpt("detail_tail_club", limb("scales", 81, 0)); s.bone("tail_end"); s.box("tail_end", (-2.5, -2.5, -4), (5, 5, 6)); s.box("tail_end", (-2, -2, -9), (4, 4, 6))

    def plate(c): return ramp(BONE, c.tone + 1.5 - (0.7 if (fl(c.x) + fl(c.z)) % 4 == 0 else 0) - (0.9 if c.n[1] > 0.5 and c.fx in (0, c.fw - 1) else 0))
    for x in (1, -1): s.box("tail_end", (x * 2.2 - 0.5, -1, -9), (1, 2, 8), "mark")
    s.box("tail_end", (-4, -3, -17), (8, 6, 9)); s.box("tail_end", (-3, -3.8, -16), (6, 8, 7))
    for x in (1, -1):
        s.box("tail_end", (x * 5 - 2.5, -2.4, -17.6), (5, 5, 8), mat=plate, rot=(0, x * 12, 0), pivot=(x * 4, 0, -13)); s.box("tail_end", (x * 7.6 - 1, -1.4, -16), (2, 3, 5), mat=plate, rot=(0, x * 12, 0), pivot=(x * 4, 0, -13))
        s.box("tail_end", (x * 2 - 1.5, 3, -14.6), (3, 2, 3), mat=plate, rot=(0, 0, x * -10), pivot=(x * 2, 3, -13))
    s.box("tail_end", (-2.5, -2, -20), (5, 4, 4), mat=plate); s.box("tail_end", (-1.5, 3.4, -11.6), (3, 2, 3), mat=plate)
    s.box("tail_end", (-1, -1, -21.4), (2, 2, 2), mat=lambda c: ramp(BONE, c.tone - 0.4))
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear", min_w=64); grain("detail_tail_club")


def detail_tail_spikes():
    """A stegosaur's tail: two pairs of long curved spikes that swell out of the hide, ringed at the root and pale at the point."""
    s = Sculpt("detail_tail_spikes", limb("scales", 82, 0)); s.bone("tail_end"); s.box("tail_end", (-2.5, -2.5, -5), (5, 5, 7)); s.box("tail_end", (-2, -2, -11), (4, 4, 7)); s.box("tail_end", (-1, -1, -14), (2, 2, 4))
    for j, (z, k) in enumerate(((-3, 1.0), (-8.5, 0.85))):
        for x in (1, -1):
            b, at = "tail_end", (x * 1.6, 1.2, z); s.box(b, (x * 1.8 - 1.5, 0.4, z - 2), (3, 3, 4), "mark", rot=(0, 0, -x * 40), pivot=at)
            for i, (l, w, rz, rx) in enumerate(((5, 3, 48, -14), (5, 2, -10, -8), (5, 1, -12, -8))):
                l = round(l * k); b = s.bone(f"spike{j}{i}{'lr'[x > 0]}", b, pivot=at, rot=(rx, 0, -x * rz))
                s.box(b, (at[0] - w / 2, at[1] - 0.4, at[2] - w / 2), (w, l + 1, w), mat=lambda c, i=i: ramp(BONE, c.tone + (1.6 - 0.8 * (fl(c.y) % 2) if i == 0 else 0.4 if i == 1 else -0.6))); at = (at[0], at[1] + l, at[2])
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear"); grain("detail_tail_spikes")


ALL = {f.__name__: f for f in (fin_dorsal, fin_side, fin_flipper, fin_tail, tail_fins, tail_blade, detail_tail_club, detail_tail_spikes)}

if __name__ == "__main__":
    for n in sys.argv[1:] or ALL: ALL[n]()
