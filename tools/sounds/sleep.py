"""The long sleep (docs/land-opening.md): a night's crickets, the ground's hum, roots that creak, a winter heard through a
wall, something huge going by, and the first morning. The crickets, hum, wind and morning loop: they are held as long as the
scene needs them.
"""
import numpy as np

from dsp import SR, air, band, curve, drive, far, hit, mix, moving, n_of, ring, rms_to, swell, wander
from opening import chord, clock, fall

LOW = 41.2  # the ship's own note: the root light is the same light


def wrapped(sec, parts):
    """Lays short sounds, each (sound, second, gain), in a loop: what runs over the end comes in at the start."""
    n = n_of(sec)
    out = np.zeros(n)
    for x, at, g in parts:
        out[(n_of(at) + np.arange(len(x))) % n] += x * g
    return out


def looped(r, sec, make, over=1.0):
    """A stretch of noise whose end melts into its start."""
    n, m = n_of(sec), n_of(over)
    x = make(r.standard_normal(n + m))[:n + m]
    k = np.sqrt(np.linspace(0, 1, m))
    x[:m] = x[:m] * k + x[n:] * k[::-1]
    return x[:n]


def crickets(r):
    """Three of them, each with its own beat, far enough off to be calm; still water under them. 9 s loop."""
    parts = []
    for f, every, g, start in ((4150, 0.75, 1, 0.1), (4620, 0.9, 0.55, 0.4), (3820, 1.125, 0.4, 0.65)):
        for k in range(round(9 / every)):
            for p in range(3):
                n = n_of(0.034)
                chirp = np.sin(2 * np.pi * f * (1 + r.normal() * 0.002) * np.arange(n) / SR) * np.sin(np.pi * np.arange(n) / n) ** 1.5
                parts.append((chirp, start + k * every + p * 0.05, g * (0.7 + 0.15 * p)))
    x = wrapped(9, parts)
    water = looped(r, 9, lambda q: band(q, 180, 900)) * (0.7 + 0.3 * np.sin(2 * np.pi * clock(9) * 3 / 9))
    return x / np.max(np.abs(x)) + water / np.std(water) * 0.035


def hum(r):
    """The ground, hummed: the ship's low note, an octave of it, and earth moving. 10 s loop."""
    x = chord(10, [(LOW, 1), (LOW * 2, 0.7), (LOW * 3, 0.42), (LOW * 4, 0.3), (LOW * 5.04, 0.16), (LOW * 6, 0.12)], 0.45)
    soil = looped(r, 10, lambda q: band(q, 60, 260))
    return x + soil / np.std(soil) * 0.25 * np.std(x)


def creak(r, sec, f):
    """Wood that turns against wood: a string of small knocks whose pace rises and falls."""
    n = n_of(sec)
    pace = np.cumsum(curve([(0, f * 0.6), (0.4, f), (0.8, f * 0.75), (1, f * 0.4)], n)) / SR
    knocks = np.zeros(n)
    at = np.flatnonzero(np.diff(np.floor(pace)) > 0)
    knocks[at] = 1 + 0.4 * r.standard_normal(len(at))
    body = ring([(210, 1), (365, 0.7), (610, 0.5), (1040, 0.3), (1650, 0.15)], 0.12, 0.1)
    return np.convolve(knocks, body)[:n] * swell(n, 0.2, 0.4)


def roots(r):
    """Roots climbing and closing: creaks over each other, and leaves. 7.5 s."""
    parts = [(rms_to(creak(r, r.uniform(0.9, 2.2), r.uniform(22, 60)), 0.2), 0.15 + i * 0.52 + r.uniform(0, 0.3), 0.5 + 0.5 * i / 11) for i in range(11)]
    leaves = band(r.standard_normal(n_of(7.5)), 1800, 6500) * (wander(r, n_of(7.5), 5) * 0.5 + 0.5) ** 3 * swell(n_of(7.5), 2.0, 2.5)
    shut = drive(fall(1.2, 80, 40, 12, 0.9), 0.3)
    return air(r, mix(*parts, (leaves / np.max(np.abs(leaves)), 0, 0.12), (shut, 6.0, 0.7)), 0.8, 0.22, 1800)


def wind(r):
    """A winter, from inside: wind with its top taken off, rising and falling. 10 s loop."""
    x = looped(r, 10, lambda q: moving(q, lambda f, u: np.exp(-((np.log2(np.maximum(f, 20)) - np.log2(330 + 130 * np.sin(2 * np.pi * u * 2.2))) / 0.75) ** 2)), 1.5)
    t = clock(10)
    whistle = looped(r, 10, lambda q: band(q, 560, 640)) * (0.5 + 0.5 * np.sin(2 * np.pi * t * 2 / 10)) ** 3
    return x / np.std(x) * (0.72 + 0.28 * np.sin(2 * np.pi * t * 3 / 10 + 1)) + whistle / np.std(whistle) * 0.16


def step(r):
    """One foot of something huge, in snow. 2 s."""
    crunch = band(r.standard_normal(n_of(0.7)), 300, 2400) * hit(n_of(0.7), 0.03, 0.5) * (0.5 + 0.5 * wander(r, n_of(0.7), 40))
    return far(r, mix((drive(fall(1.7, 74, 33, 9, 1.4), 0.5), 0, 1), (crunch / np.max(np.abs(crunch)), 0.02, 0.3)), 900, 0.9, 0.35)


def crack(r):
    """The shell gives a little: a split, and bits that fall."""
    split = band(r.standard_normal(n_of(0.12)), 500, 6500) * hit(n_of(0.12), 0.0006, 0.07)
    parts = [(split / np.max(np.abs(split)), 0, 0.8), (ring([(170, 1), (390, 0.7), (820, 0.4), (1500, 0.2)], 0.4, 0.22), 0, 0.8), (fall(0.5, 120, 60, 25, 0.35), 0, 0.7)]
    for _ in range(9):
        parts.append((ring([(r.uniform(500, 1400), 1), (r.uniform(1500, 3000), 0.4)], 0.08, 0.05), 0.08 + r.exponential(0.16), r.uniform(0.05, 0.2)))
    return air(r, mix(*parts), 0.4, 0.15, 3000)


def opens(r):
    """It breaks: the last crack, then the leaves of the shell come down round you."""
    parts = [(crack(r), 0, 1), (drive(fall(1.3, 105, 42, 13, 1.0), 0.4), 0.02, 0.8)]
    for i in range(7):
        thud = mix((fall(0.6, 90 + 12 * i, 46, 18, 0.45), 0, 1), (rms_to(creak(r, 0.5, 45), 0.1), 0, 0.5))
        parts.append((thud, 0.75 + i * 0.11 + r.uniform(0, 0.08), 0.5))
    return air(r, mix(*parts), 1.0, 0.2, 2600)


def dawn(r):
    """The first birds: a few voices, each with its own little phrase, near and far. 11 s loop."""
    parts = []
    for f, g, wet, times in ((3300, 1, 0.1, (0.6, 3.7, 7.4)), (2500, 0.7, 0.3, (2.2, 5.6, 9.2)), (4100, 0.45, 0.5, (1.4, 4.6, 6.5, 10.1)), (1900, 0.5, 0.6, (3.0, 8.4))):
        notes = [(r.uniform(0.75, 1.3), r.uniform(0.07, 0.19), r.uniform(-0.25, 0.3)) for _ in range(int(r.integers(4, 8)))]
        phrase, at = [], 0
        for up, sec, bend in notes:
            n = n_of(sec)
            u = np.linspace(0, 1, n)
            q = 2 * np.pi * np.cumsum(f * up * (1 + bend * u + 0.02 * np.sin(2 * np.pi * 28 * u * sec))) / SR
            phrase.append(((np.sin(q) + 0.15 * np.sin(2 * q)) * np.sin(np.pi * u) ** 0.8, at, 1))
            at += sec + r.uniform(0.02, 0.07)
        x = air(r, mix(*phrase), 1.4, wet, 4500)
        parts += [(x, when, g * r.uniform(0.8, 1)) for when in times]
    x = wrapped(11, parts)
    breeze = looped(r, 11, lambda q: band(q, 250, 1400))
    return x / np.max(np.abs(x)) + breeze / np.std(breeze) * 0.02


SOUNDS = {"crickets": (crickets, 0.06), "hum": (hum, 0.2), "roots": (roots, 0.14), "wind": (wind, 0.16), "step": (step, 0.24), "crack": (crack, 0.16),
          "open": (opens, 0.2), "dawn": (dawn, 0.1)}
LOOPS = ("crickets", "hum", "wind", "dawn")


def finish(r, name, make, loud):
    x = rms_to(make(r), loud)
    if name in LOOPS:
        around = np.abs(x) + np.abs(np.roll(x, 60)) + np.abs(np.roll(x, -60))
        return np.roll(x, -int(np.argmin(around)))  # start near silence, as opening.finish does
    x = x[:np.flatnonzero(np.abs(x) > 0.001)[-1] + 1]
    return x * swell(len(x), 0.001, 0.03)


def render():
    return {f"sleep/{name}": (6500 + k, lambda r, name=name, make=make, loud=loud: finish(r, name, make, loud))
            for k, (name, (make, loud)) in enumerate(SOUNDS.items())}
