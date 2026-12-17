"""Creature voices for the land mouths, synthesised with a source-filter model.

A voice is a buzzing source (a pulse train at the creature's pitch, with a little jitter, plus breath noise) shaped
by formant resonators, the way a throat and mouth shape a real animal's call. Each mouth gets its own source, pitch
range, formants and gestures, so a beak whistles and trills, fangs howl and snarl, a crusher bellows. Nothing is
sampled. Used by synth.py; the files land in sounds/voice/<mouth>/<slot><n>.ogg.

Slots are the utterances that carry a creature's character: idle, call, roar and growl. Hurt, death, bite and eat
stay on vanilla sounds for now.
"""
import numpy as np

SR = 44100
SLOTS = ("idle", "call", "roar", "growl")


# ---- source and filters ---------------------------------------------------------------------------------

def curve(points, n):
    """A contour through (time 0..1, value) points, n samples long."""
    xs, ys = zip(*points)
    return np.interp(np.linspace(0, 1, n), xs, ys)


def source(rng, f0, rough=0.0, breath=0.05, sub=0.0, tone=0.5):
    """A glottal buzz at the f0 contour. rough adds jitter and shimmer; sub adds a subharmonic (growl, bellow);
    tone 0 is a pure whistle, 1 a bright buzz."""
    n = len(f0)
    f = f0 * (1 + rough * 0.06 * _smooth_noise(rng, n, 40))
    phase = np.cumsum(f) / SR
    frac = phase % 1.0
    # A Rosenberg-like pulse: open quickly, close faster, rest. Mixed with a sine for the whistle end.
    pulse = np.where(frac < 0.6, np.sin(np.pi * frac / 0.6) ** 2, 0.0)
    pulse = np.diff(pulse, prepend=0) * 20
    buzz = tone * pulse + (1 - tone) * np.sin(2 * np.pi * phase)
    if sub:
        buzz += sub * np.sin(np.pi * phase) * np.abs(pulse) * 3
    shimmer = 1 + rough * 0.5 * _smooth_noise(rng, n, 25)
    return buzz * shimmer + breath * rng.standard_normal(n)


def _smooth_noise(rng, n, hz):
    k = max(2, int(n * hz / SR) + 2)
    return np.interp(np.linspace(0, k - 1, n), np.arange(k), rng.uniform(-1, 1, k))


def resonate(x, freq, bw):
    """A two-pole resonator whose centre can move (freq an array); unity gain at the peak, roughly."""
    n = len(x)
    freq = np.broadcast_to(np.asarray(freq, dtype=float), (n,))
    r = np.exp(-np.pi * bw / SR)
    c1 = 2 * r * np.cos(2 * np.pi * freq / SR)
    c2 = -r * r
    g = (1 - r) * 2
    y = np.zeros(n)
    y1 = y2 = 0.0
    for i in range(n):
        v = g * x[i] + c1[i] * y1 + c2 * y2
        y[i] = v
        y2, y1 = y1, v
    return y


def throat(x, formants):
    """formants: list of (freq or contour, bandwidth, gain)."""
    return sum(resonate(x, f, bw) * gain for f, bw, gain in formants)


def shape(n, attack=0.03, release=0.15, body=1.0):
    e = np.ones(n) * body
    a, r = max(1, int(attack * SR)), max(1, int(release * SR))
    e[:a] *= np.linspace(0, 1, a)
    e[-r:] *= np.linspace(1, 0, r) ** 1.5
    return e


def lowpass(x, hz):
    a = np.exp(-2 * np.pi * hz / SR)
    y = np.empty_like(x)
    p = 0.0
    for i in range(len(x)):
        p = (1 - a) * x[i] + a * p
        y[i] = p
    return y


def norm(x, peak=0.8):
    x = x - np.mean(x)
    m = np.max(np.abs(x))
    return x if m == 0 else x * (peak / m)


def concat(*parts, gap=0.04):
    out = []
    for p in parts:
        out += [p, np.zeros(int(gap * SR))]
    return np.concatenate(out)


def n_of(sec):
    return int(sec * SR)


# ---- one gesture: a single vocal sound ------------------------------------------------------------------

def gesture(rng, sec, f0_pts, formant_pts, rough=0.0, breath=0.05, sub=0.0, tone=0.5, attack=0.03, release=0.15,
            vibrato=0.0, amp_pts=None):
    n = n_of(sec)
    f0 = curve(f0_pts, n)
    if vibrato:
        f0 = f0 * (1 + vibrato * np.sin(2 * np.pi * 5.5 * np.arange(n) / SR))
    x = source(rng, f0, rough, breath, sub, tone)
    forms = [(curve(pts, n), bw, gain) for pts, bw, gain in formant_pts]
    y = throat(x, forms)
    env = shape(n, attack, release)
    if amp_pts:
        env = env * curve(amp_pts, n)
    return y * env


def F(*pts):
    """A formant contour: one value held, values spread evenly over the sound, or explicit (t, hz) points."""
    if len(pts) == 1:
        return [(0, pts[0]), (1, pts[0])]
    if all(isinstance(p, (int, float)) for p in pts):
        return [(k / (len(pts) - 1), p) for k, p in enumerate(pts)]
    return list(pts)


# ---- the mouths -----------------------------------------------------------------------------------------
# Each returns a dict slot -> function(rng, i) for variant i. Pitches here are the mouth's centre; the game
# shifts them further by body size.

def critter():
    """Basic mouth: a small mammal. Yips, chirrups, a sharp bark-chatter and a rough purring growl."""
    def yip(rng, f, d):
        return gesture(rng, d, [(0, f * 0.8), (0.3, f * 1.2), (1, f * 0.9)],
                       [(F(900, 1400), 150, 1.0), (F(2200), 250, 0.5), (F(3500), 400, 0.2)],
                       rough=0.2, breath=0.04, tone=0.7, attack=0.008, release=0.06)
    return {
        "idle": lambda r, i: norm(concat(yip(r, 520 + 40 * i, 0.09), yip(r, 470 + 40 * i, 0.07), gap=0.05), 0.6),
        "call": lambda r, i: norm(concat(*[yip(r, 650 + 60 * i + 30 * k, 0.12) for k in range(2 + i % 2)], gap=0.07)),
        "roar": lambda r, i: norm(concat(*[gesture(r, 0.14, [(0, 420), (0.4, 520), (1, 380)],
                                                    [(F(800, 1100), 200, 1.0), (F(1900), 300, 0.6), (F(3200), 500, 0.3)],
                                                    rough=0.8, breath=0.2, tone=0.9, attack=0.005, release=0.05)
                                           for _ in range(3 + i)], gap=0.03)),
        "growl": lambda r, i: norm(gesture(r, 0.7 + 0.1 * i, [(0, 150), (1, 135)],
                                           [(F(500), 150, 1.0), (F(1300), 250, 0.4)],
                                           rough=1.0, breath=0.15, sub=0.4, tone=0.9, attack=0.05, release=0.2,
                                           amp_pts=[(0, 0.7), (0.5, 1), (1, 0.8)]), 0.7),
    }


def bird():
    """Beak: whistles, quick trills and a ragged screech."""
    def whistle(rng, pts, d, trill=0.0):
        n = n_of(d)
        f0 = curve(pts, n)
        if trill:
            f0 = f0 * (1 + trill * np.sign(np.sin(2 * np.pi * 22 * np.arange(n) / SR)))
        x = source(rng, f0, 0.05, 0.01, 0, tone=0.1)
        return lowpass(x, 6000) * shape(n, 0.01, 0.05)
    return {
        "idle": lambda r, i: norm(concat(whistle(r, [(0, 2400 + 200 * i), (1, 2900 + 200 * i)], 0.06),
                                         whistle(r, [(0, 2700), (1, 2500)], 0.05), gap=0.03), 0.55),
        "call": lambda r, i: norm(concat(whistle(r, [(0, 1700 + 100 * i), (0.5, 2300), (1, 2100)], 0.18),
                                         whistle(r, [(0, 2600), (1, 2400)], 0.22, trill=0.06),
                                         whistle(r, [(0, 2000 + 150 * i), (1, 1500)], 0.12), gap=0.05)),
        "roar": lambda r, i: norm(gesture(r, 0.45 + 0.08 * i, [(0, 1300), (0.2, 1700), (1, 1100)],
                                          [(F(2200, 2600), 500, 1.0), (F(3800), 700, 0.6)],
                                          rough=1.2, breath=0.35, tone=0.9, attack=0.01, release=0.12)),
        "growl": lambda r, i: norm(lowpass(r.standard_normal(n_of(0.4 + 0.1 * i)), 5000)
                                   * shape(n_of(0.4 + 0.1 * i), 0.03, 0.2)
                                   * (0.6 + 0.4 * np.sin(np.linspace(0, 18 * np.pi, n_of(0.4 + 0.1 * i)))), 0.5),
    }


def hunter():
    """Fangs: a rising, gliding howl, a snarling roar and a low rumble. Not a wolf: the vowel turns 'oo' to 'ah'."""
    return {
        "idle": lambda r, i: norm(gesture(r, 0.35, [(0, 520 + 30 * i), (0.6, 600), (1, 430)],
                                          [(F((0, 600), (1, 900)), 120, 1.0), (F(1700), 200, 0.4)],
                                          rough=0.15, breath=0.12, tone=0.4, attack=0.04, release=0.15), 0.5),
        "call": lambda r, i: norm(gesture(r, 1.4 + 0.2 * i, [(0, 280), (0.25, 430 + 20 * i), (0.7, 470), (1, 330)],
                                          [(F((0, 420), (0.4, 750), (1, 600)), 110, 1.0),
                                           (F((0, 1000), (0.4, 1300), (1, 1100)), 180, 0.5),
                                           (F(2600), 300, 0.15)],
                                          rough=0.2, breath=0.06, tone=0.45, attack=0.2, release=0.4, vibrato=0.012)),
        "roar": lambda r, i: norm(gesture(r, 0.8 + 0.1 * i, [(0, 160), (0.2, 220), (1, 140)],
                                          [(F((0, 500), (0.3, 750), (1, 550)), 200, 1.0), (F(1300), 300, 0.6),
                                           (F(2500), 500, 0.3)],
                                          rough=1.0, breath=0.3, sub=0.5, tone=0.95, attack=0.04, release=0.25)),
        "growl": lambda r, i: norm(gesture(r, 0.9 + 0.1 * i, [(0, 85), (1, 78)],
                                           [(F(380), 140, 1.0), (F(950), 220, 0.4)],
                                           rough=1.0, breath=0.12, sub=0.6, tone=0.9, attack=0.08, release=0.25,
                                           amp_pts=[(0, 0.6), (0.3, 1), (0.6, 0.8), (1, 1)]), 0.7),
    }


def brute():
    """Crusher: huge and slow. A bellow, a chest-deep roar, a grinding rumble and a grunt."""
    return {
        "idle": lambda r, i: norm(gesture(r, 0.3 + 0.05 * i, [(0, 85), (1, 70)],
                                          [(F(350), 120, 1.0), (F(800), 200, 0.4)],
                                          rough=0.5, breath=0.15, sub=0.3, tone=0.8, attack=0.02, release=0.12), 0.6),
        "call": lambda r, i: norm(gesture(r, 1.1 + 0.15 * i, [(0, 70), (0.3, 95 + 5 * i), (1, 75)],
                                          [(F((0, 330), (0.4, 520), (1, 400)), 110, 1.0), (F(900), 180, 0.5),
                                           (F(2000), 300, 0.15)],
                                          rough=0.4, breath=0.1, sub=0.4, tone=0.8, attack=0.1, release=0.35)),
        "roar": lambda r, i: norm(gesture(r, 1.3 + 0.15 * i, [(0, 75), (0.25, 110), (1, 65)],
                                          [(F((0, 400), (0.3, 650), (1, 450)), 180, 1.0), (F(1100), 260, 0.6),
                                           (F(2200), 400, 0.3)],
                                          rough=1.2, breath=0.35, sub=0.8, tone=0.95, attack=0.06, release=0.4)),
        "growl": lambda r, i: norm(gesture(r, 1.0 + 0.1 * i, [(0, 50), (1, 45)],
                                           [(F(260), 100, 1.0), (F(650), 160, 0.4)],
                                           rough=1.2, breath=0.1, sub=0.8, tone=0.95, attack=0.1, release=0.3,
                                           amp_pts=[(0, 0.5), (0.4, 1), (0.7, 0.7), (1, 0.9)]), 0.75),
    }


def tusker():
    """Tusks: snorts and grunts through the nose, and a brassy trumpet for its call and roar."""
    def snort(rng, d):
        n = n_of(d)
        x = rng.standard_normal(n)
        y = resonate(x, 700, 250) + 0.5 * resonate(x, 1800, 400)
        return y * shape(n, 0.005, d * 0.7)
    def trumpet(rng, d, pts, rough):
        return gesture(rng, d, pts, [(F((0, 900), (0.3, 1300), (1, 1100)), 220, 1.0), (F(2400), 300, 0.8),
                                     (F(3600), 500, 0.4)],
                       rough=rough, breath=0.12, tone=1.0, attack=0.03, release=0.15)
    return {
        "idle": lambda r, i: norm(concat(snort(r, 0.08), gesture(r, 0.18, [(0, 110), (1, 95)],
                                                                 [(F(450), 150, 1.0), (F(1100), 250, 0.4)],
                                                                 rough=0.6, breath=0.2, tone=0.9, release=0.08),
                                         gap=0.02), 0.6),
        "call": lambda r, i: norm(trumpet(r, 0.7 + 0.1 * i, [(0, 300), (0.15, 420 + 20 * i), (0.8, 400), (1, 330)], 0.3)),
        "roar": lambda r, i: norm(trumpet(r, 0.9 + 0.1 * i, [(0, 280), (0.1, 460), (0.6, 430), (1, 300)], 0.9)),
        "growl": lambda r, i: norm(concat(*[snort(r, 0.09 + 0.02 * k) for k in range(3 + i % 2)], gap=0.08), 0.7),
    }


def grazer():
    """Grazer: gentle lows and bleats with a wavering vowel, a deep bellow, a breathy huff."""
    return {
        "idle": lambda r, i: norm(gesture(r, 0.4 + 0.05 * i, [(0, 140), (1, 125)],
                                          [(F((0, 300), (1, 600)), 120, 1.0), (F(1000), 200, 0.3)],
                                          rough=0.2, breath=0.08, tone=0.6, attack=0.06, release=0.15), 0.55),
        "call": lambda r, i: norm(gesture(r, 0.9 + 0.1 * i, [(0, 170 + 10 * i), (0.3, 200), (1, 160)],
                                          [(F((0, 350), (0.3, 750), (1, 650)), 130, 1.0), (F((0, 900), (0.3, 1250), (1, 1150)), 200, 0.5)],
                                          rough=0.25, breath=0.06, tone=0.6, attack=0.08, release=0.3, vibrato=0.05)),
        "roar": lambda r, i: norm(gesture(r, 1.0 + 0.1 * i, [(0, 110), (0.3, 150), (1, 100)],
                                          [(F((0, 400), (0.3, 700), (1, 500)), 170, 1.0), (F(1150), 250, 0.5)],
                                          rough=0.8, breath=0.2, sub=0.3, tone=0.85, attack=0.06, release=0.3)),
        "growl": lambda r, i: norm(lowpass(lowpass(r.standard_normal(n_of(0.35)), 900), 900) * 4 * shape(n_of(0.35), 0.01, 0.25)
                                   + 0.3 * gesture(r, 0.35, [(0, 90), (1, 80)], [(F(400), 150, 1.0)], rough=0.8,
                                                   breath=0.1, tone=0.9), 0.6),
    }


def drifter():
    """Filter mouth: soft warbles and burbles, a long whale-like moan for its roar."""
    def warble(rng, d, f, depth, rate):
        n = n_of(d)
        f0 = f * (1 + depth * np.sin(2 * np.pi * rate * np.arange(n) / SR))
        x = source(rng, f0, 0.05, 0.02, 0, tone=0.2)
        return resonate(x, f * 1.5, 400) * shape(n, 0.05, 0.12)
    return {
        "idle": lambda r, i: norm(warble(r, 0.3, 650 + 50 * i, 0.12, 9), 0.5),
        "call": lambda r, i: norm(concat(warble(r, 0.35, 520 + 40 * i, 0.15, 7), warble(r, 0.45, 700 + 40 * i, 0.1, 5), gap=0.06)),
        "roar": lambda r, i: norm(gesture(r, 1.6 + 0.2 * i, [(0, 110), (0.4, 180 + 10 * i), (1, 90)],
                                          [(F((0, 350), (0.5, 600), (1, 400)), 90, 1.0), (F(1100), 160, 0.3)],
                                          rough=0.1, breath=0.05, tone=0.3, attack=0.3, release=0.5, vibrato=0.02)),
        "growl": lambda r, i: norm(resonate(lowpass(r.standard_normal(n_of(0.6)), 600), 300 + 40 * i, 120) * shape(n_of(0.6), 0.03, 0.2)
                                   * (0.4 + 0.6 * (np.sin(np.linspace(0, (14 + 2 * i) * np.pi, n_of(0.6))) > 0.3)), 0.55),
    }


MOUTHS = {"critter": critter, "bird": bird, "hunter": hunter, "brute": brute, "tusker": tusker, "grazer": grazer,
          "drifter": drifter}
VARIANTS = 3


# Loudness by slot, as RMS: idles sit under calls, roars are the loudest. Peaks are capped at 0.9.
LOUDNESS = {"idle": 0.11, "call": 0.18, "roar": 0.2, "growl": 0.15}


def level(x, slot):
    x = x * (LOUDNESS[slot] / max(1e-9, np.sqrt(np.mean(x ** 2))))
    peak = np.max(np.abs(x))
    return x * (0.9 / peak) if peak > 0.9 else x


def render():
    """{"voice/<mouth>/<slot><n>": (seed, fn)} for synth.py."""
    out = {}
    for m, (name, make) in enumerate(MOUTHS.items()):
        slots = make()
        for s, slot in enumerate(SLOTS):
            for i in range(VARIANTS):
                seed = 1000 + m * 100 + s * 10 + i
                out[f"voice/{name}/{slot}{i + 1}"] = (seed, lambda r, f=slots[slot], i=i, s=slot: level(f(r, i), s))
    return out
