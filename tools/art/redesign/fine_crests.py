"""More of the finer creature parts (see fine.py, which writes them): the frill, crest and back sail, the tail fan and the holding paw."""
from fine import *  # noqa: F401,F403
from sculpt import arm


WEB = {"0": (1.7, B), "1": (2.3, B), "2": (1.4, D), "3": (2, D), "4": (2.7, D), "5": (3.3, D), "r": (1.2, B), "R": (0.9, D)}


def web(w, h, tall, u0=0.0, u1=1.0, gap=7, lean=0.35):
    """Skin over a few far-apart soft rays that lean back: hide at the foot, running into the second colour, a dark hem. tall(u) is the outline, 0..1, along the whole sail, of which this picture is u0 to u1."""
    rows = []
    for y in range(h):
        up, row = h - 1 - y, ""
        for x in range(w):
            u = u0 + (u1 - u0) * (x + 0.5) / w; g = x + u0 / max(1e-6, u1 - u0) * w - up * lean; f = (g % gap) / gap; t = tall(u) * h - 1
            v = up / max(1, t); ray = f < 1.0 / gap
            row += "." if up > t - 0.2 else "5" if up >= t - 1.1 else "4" if up >= t - 2.3 else ("r" if v < 0.5 else "R") if ray else "1" if v < 0.16 else "0" if v < 0.3 + 0.08 * (x % 2) else "2" if v < 0.62 else "3"
        rows.append(row)
    return rows


def ruff(w, h, items, **kw): return quills(w, h, items, tip="d", core="b", edge="e", rib="m", at=0.62)


def rays(w, h, n, spread, R, kind="web", sag=1.7):
    """An open fan from the middle of its foot: n rays at even angles out to spread degrees each side. As a web it is skin that
    sags evenly between bone struts; as feathers each ray is a broad vane with its own quill, round at the end."""
    rows, step = [], 2 * spread / (n - 1)
    for y in range(h):
        row = ""
        for x in range(w):
            dx, dy = x + 0.5 - w / 2, h - y - 0.5; r, a = math.hypot(dx, dy), math.degrees(math.atan2(dx, dy))
            k = max(0, min(n - 1, round((a + spread) / step))); off = a + spread - k * step; far = R * (1 - 0.16 * (abs(k * step - spread) / 90) ** 2)
            side = r * math.sin(math.radians(off)); ch = "."
            if kind == "web":
                edge = far - sag * math.sin(math.pi * min(1, abs(off) / step))
                if abs(side) < 0.6 and r < far + 1: ch = "t" if r > far - 1.5 else "u"
                elif abs(a) <= spread and r < edge: ch = "k" if r > edge - 1.2 else "1" if r > far * 0.66 else "2" if r > far * 0.36 else "3"
            else:
                half = min(R * math.sin(math.radians(step / 2)) * (0.35 + 0.65 * r / far), 3.4) + 0.2; tip = far - 2.6
                if r > tip: half *= math.sqrt(max(0, 1 - ((r - tip) / 2.8) ** 2))
                if abs(side) <= half and r < far + 0.2: ch = "x" if r > far - 1.4 else "k" if r > far - 4.2 else "u" if abs(side) < 0.5 else "2" if side < -half + 0.9 else "0" if r > far * 0.5 else "1"
            row += ch
        rows.append(row)
    return rows


FAN = {"0": (0.5, A), "1": (1.2, A), "2": (2.1, A), "3": (2.8, A), "k": (2.7, D), "x": (1.4, D), "t": ramp(BONE, 0.3), "u": ramp(BONE, 1.8)}


def detail_frill():
    """A frill: an upright fan behind the head that cups forward a little at each side, on a collar of hide. It leans back at
    rest and stands up to threaten."""
    s = Sculpt("detail_frill", limb("fur", 91, 0)); s.box("socket", (-5, -1.6, -1.6), (10, 3, 4)); s.box("socket", (-3.5, 0.4, -1.2), (7, 2, 3))
    f = s.bone("flare", "socket", pivot=(0, 0, 0), rot=(30, 0, 0)); W, H = 36, 18
    rows = rays(W, H, 7, 80, 16.5)
    for x, cut in ((1, slice(0, W // 2)), (-1, slice(W // 2, W))):
        s.plane(f, (-W / 2 if x < 0 else 0, 0, 0.4), (W // 2, H, 0), [r[cut] for r in rows], FAN, rot=(0, x * 16, 0), pivot=(0, 0, 0.4))
    s.plane(f, (-7, 0, -0.5), (14, 6, 0), quills(14, 6, [(7 + i * 0.5, 0, 90 - i * 15, 6, 3, 0) for i in (-4, 4, -2, 2, 0)], tip="s", core="b", edge="s", rib="m"), FR)
    s.p.clip("flare", 1.0, {"flare": [(0, [0, 0, 0]), (0.12, [-46, 0, 0]), (0.18, [-40, 0, 0]), (0.7, [-40, 0, 0]), (1.0, [0, 0, 0])]})
    finish(s.p, "DETAIL", 0.6, "head", 0.84, 0, False, view="head", min_w=64); grain("detail_frill")


def tail_fins():
    """A tail fan: the tail runs on and thins, and ends in seven long feathers, each apart from the next at its end and the middle
    ones longest, with short soft ones over their roots."""
    s = Sculpt("tail_fins", limb("fur", 95, 0)); s.bone("tail_end"); b, z = "tail_end", 2.5
    for i, (l, w, h, rx) in enumerate(((6, 5, 5, -12), (6, 4, 4, -14), (5, 3, 3, -14))):
        b = s.bone(f"ext{i}", b, pivot=(0, 0, z), rot=(rx, 0, 0)); s.box(b, (-w / 2, -h / 2, z - l), (w, h, l + 1)); z -= l
    z += 4; f = s.bone("fin", b, pivot=(0, 0, z), rot=(-6, 0, 0))

    def feathers(w, h, n, spread, R, wd):
        g = [["."] * w for _ in range(h)]
        for i in sorted(range(n), key=lambda i: -abs(i - (n - 1) / 2)):
            a = math.radians(-spread + 2 * spread * i / (n - 1)); L = R * (1 - 0.3 * abs(a) / math.radians(spread)); odd = i % 2
            for y in range(h):
                for x in range(w):
                    dx, dy = x + 0.5 - w / 2, h - y - 0.5; r, o = dx * math.sin(a) + dy * math.cos(a), dx * math.cos(a) - dy * math.sin(a); t = r / L
                    half = wd / 2 * min(1, 0.35 + t * 1.1) * (1 if t < 0.8 else math.sqrt(max(0, 1 - ((t - 0.8) / 0.21) ** 2)))
                    if t < 0 or abs(o) > half: continue
                    g[y][x] = "u" if abs(o) < 0.5 and t < 0.9 else ("x" if t > 0.93 else "k") if t > (0.74 if odd else 0.82) else "2" if o * (1 if a < 0 else -1) > half - 0.9 else "0" if t > 0.45 else "1"
        return ["".join(r) for r in g]
    down = {"0": (1, B), "1": (1.8, B), "2": (2.7, B), "k": (2.4, B), "x": (1.6, B), "u": (1.4, B)}
    for W, R, n, sp, wd, y, legend in ((32, 23, 7, 44, 4.4, 0, FAN), (16, 11, 5, 36, 3.6, 0.8, down)):
        rows = feathers(W, R, n, sp, R, wd)
        for x, cut in ((1, slice(0, W // 2)), (-1, slice(W // 2, W))):
            s.plane(f, (-W / 2 if x < 0 else 0, y, z - R), (W // 2, 0, R), [r[cut] for r in rows], legend, rot=(0, 0, x * -10), pivot=(0, y, z))
    finish(s.p, "DETAIL", 0.6, "tail", 0, 0, False, view="rear", min_w=64); grain("tail_fins")


def detail_crest():
    """A crest: one swept comb of plumes down the middle of the skull, short on the brow, tallest over the nape, with a shorter
    row leaning out on each side."""
    s = Sculpt("detail_crest", limb("fur", 92, 0)); s.box("socket", (-1.5, -1.2, -5.5), (3, 2, 12)); s.box("socket", (-1, 0.2, -4.5), (2, 1, 10))
    sheet(s, "socket", 0, 0, -6, 26, 14, [(1 + i * 2.7, 0, 58 - i * 7, 6 + 5 * math.sin(min(1, i / 3) * math.pi / 2), 3, -14) for i in range(5)], tip="d", core="b", edge="e", rib="m", at=0.5)
    for x in (1, -1): sheet(s, "socket", x * 0.9, 0, -5, 22, 10, [(1 + i * 2.9, 0, 46 - i * 6, 5 + 3 * math.sin(min(1, i / 2) * math.pi / 2), 2.8, -14) for i in range(4)], lean=-x * 28, tip="e", at=0.7)
    finish(s.p, "DETAIL", 0.5, "head", 0.92, 0, False, view="head"); grain("detail_crest")


def detail_sail():
    """A sail: a low half moon of skin that leans back, on a thick ridge of hide."""
    s = Sculpt("detail_sail", limb("scales", 93, 0)); s.box("socket", (-1.5, -1.6, -13), (3, 2, 26)); s.box("socket", (-1, 0, -11), (2, 2, 21)); b = s.bone("sail", "socket", pivot=(0, 0, 0))
    s.plane(b, (0, 0.4, -13.5), (0, 15, 28), web(28, 15, moon), WEB); s.box(b, (-0.5, 1, -8), (1, 3, 15))
    s.p.clip("flare", 1.0, {"sail": [(0, [0, 0, 0]), (0.1, [0, 0, 6]), (0.2, [0, 0, -6]), (0.3, [0, 0, 4]), (0.4, [0, 0, 0]), (1.0, [0, 0, 0])]})
    s.p.clip("idle", 3.0, {"sail": [(0, [0, 0, 0]), (1.5, [0, 0, 4]), (3.0, [0, 0, 0])]})
    finish(s.p, "DETAIL", 0.5, "back", 0.5, 0, False); grain("detail_sail")


def moon(u): return 0.95 * max(0.0, math.sin(math.pi * u ** 0.88)) ** 0.42


 
def arm_grasper():
    """A bear's paw: a forearm that swells to the wrist, one solid round paw, three short thick toes side by side and a long
    pale claw on each, hooked toward the palm."""
    def nail(c): return ramp(CLAW, 0.2 + 1.2 * c.down)
    s = arm("arm_grasper", limb("fur", 94, 0.3), (5, 6, 5), (4, 6, 4)); w = s.wrist
    s.box("ik_upper_plus", (-3, -4, -3), (6, 5, 6)); s.box("ik_lower_plus", (-2.5, w + 0.6, -2.5), (5, 4, 5))
    s.box("hand", (-3, w - 3, -2.4), (6, 4, 5), "foot")
    for i, x in enumerate((-2.7, 0, 2.7)):
        a = f"grip_{i}_0"; low = w - 5.6 - 0.7 * (i == 1)
        s.bone(a, "hand", (x, w - 2.4, 0), (12, 0, -x * 5)); s.box(a, (x - 1 + 0.02 * i, low, -1.5), (2, 4, 3), "foot")
        s.box(a, (x - 0.5, low - 1.6, -0.9), (1, 2, 1), mat=nail); s.box(a, (x - 0.49, low - 3, -0.8), (1, 2, 1), mat=nail, rot=(28, 0, 0), pivot=(x, low - 1.4, -0.4))
    s.p.clip("grip", 1.0, {f"grip_{i}_0": [(0, [0, 0, 0]), (1.0, [50, 0, 0])] for i in range(3)})
    s.check(); finish(s.p, "ARM", 0.75, "arms", 0.8, 105, True); grain("arm_grasper")


ALL = [tail_fins, arm_grasper, detail_frill, detail_crest, detail_sail]
