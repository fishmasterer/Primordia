"""A city changes hands (docs/city-moments.md): the ring of light that runs out over it, in the tone of the way it was won.

One rush of air for all three, as they are one sign, over a low drum for force, a choir for influence and a bell for trade.
"""
import numpy as np

import grants
from dsp import air, band, curve, mix, n_of, norm, ring, rms_to, swell

LENGTH = 3.6


def run(r):
    """The front going away over streets and roofs: it opens at once and thins out."""
    n = n_of(2.8)
    x = grants.moving(r.standard_normal(n), lambda f, u: np.exp(-((np.log2(np.maximum(f, 20)) - np.log2(260 * (2600 / 260) ** u ** 0.6)) / 0.9) ** 2))
    return norm(x, 1) * curve([(0, 0), (0.04, 0.8), (0.18, 1), (0.6, 0.45), (1, 0)], n)


def done(r, parts, wet=0.25):
    x = mix((run(r), 0, 0.4), *parts)[:n_of(LENGTH)]
    y = air(r, x, 1.4, wet, 3000)[:n_of(LENGTH)]
    return rms_to(y * swell(len(y), 0.003, 0.9), 0.17)


def force(r):
    return done(r, [(grants.drum(r, 44, 2.2, 0.8), 0, 1.0), (grants.drum(r, 52, 1.2, 0.5), 0.42, 0.5), (grants.drum(r, 44, 2.0, 0.5), 0.84, 0.6),
                    (grants.pad(3.2, 55, [(1, 1), (1.5, 0.6), (2, 0.4)], [(0, 0), (0.05, 1), (0.5, 0.6), (1, 0)], 420), 0, 0.4)])


def voice(r, f, sec):
    """One singer on an open vowel."""
    n = n_of(sec)
    t = np.arange(n) / grants.SR
    x = 2 * np.pi * np.cumsum(f * (1 + 0.006 * np.sin(2 * np.pi * r.uniform(4.6, 5.8) * t + r.uniform(0, 6)))) / grants.SR
    y = sum(np.sin(k * x) / k ** 1.1 for k in range(1, 12))
    return norm(band(y, 520, 980) + 0.5 * band(y, 1000, 1500) + 0.35 * band(y, 60, 420), 1) * swell(n, r.uniform(0.12, 0.3), 1.3)


def influence(r):
    chord = [220, 277.2, 329.6, 440, 554.4, 659.3]
    return done(r, [(voice(r, f * r.uniform(0.996, 1.004), 3.2), 0.05 + 0.09 * i + r.uniform(0, 0.05), 0.26) for i, f in enumerate(chord) for _ in range(2)], 0.35)


def trade(r):
    tones = [(0.5, 0.4), (1, 1), (1.2, 0.45), (1.5, 0.3), (2, 0.6), (2.74, 0.3), (4.1, 0.14)]
    bell = lambda f, g: ring([(f * k, a) for k, a in tones], 3.2, 2.2) * g
    return done(r, [(bell(392, 1), 0, 0.6), (bell(587.3, 1), 0.3, 0.4), (bell(784, 1), 0.6, 0.3)])


def seal(r):
    """A stamp pressed into wax on a table: wood under it, the wax giving, and a small ring of the metal."""
    n = n_of(0.5)
    soft = norm(band(r.standard_normal(n), 300, 1500), 1) * curve([(0, 0), (0.05, 1), (0.3, 0.3), (1, 0)], n)
    return rms_to(air(r, mix((grants.drum(r, 92, 0.5, 0.9), 0.02, 1.0), (soft, 0.03, 0.35), (ring([(1870, 1), (2930, 0.5), (4480, 0.25)], 0.7, 0.22), 0.05, 0.16)), 0.4, 0.14, 3200), 0.16)


def render():
    return {"city/seal": (7710, seal)} | {f"city/ring_{way}": (7700 + i, make) for i, (way, make) in enumerate((("force", force), ("influence", influence), ("trade", trade)))}
