"""Civilization's big moments: the ring of light that runs out when a city changes hands, and the few sounds around it.

The ring is one gesture in three voices, so a player hears which way a city was won: a drum for Force, held voices for
Influence, bells for Trade. All of it sits in D, over whatever anthem a town has.
"""
import numpy as np

from dsp import SR, air, band, curve, drive, far, hit, mix, moving, n_of, norm, ring, rms_to, swell, wander
from grants import drum, pad, rush

D = 73.42
MAJOR = [(1, 1), (5 / 4, 0.5), (3 / 2, 0.7), (2, 0.6)]
BELL = [(0.5, 0.4), (1, 1), (1.19, 0.45), (1.5, 0.3), (2, 0.5), (2.74, 0.25), (4.1, 0.12)]
GLASS = [(1, 1), (2.76, 0.3), (5.4, 0.1)]


def bell(f, sec=3.0, dull=5200):
    return band(ring([(f * k, g) for k, g in BELL], sec, sec * 0.9), 40, dull)


def voices(r, f, sec, amp, bright=1.0):
    """People holding a note on "ah": a buzz through two vowel bands, five a little apart."""
    n = n_of(sec)
    t = np.arange(n) / SR
    y = np.zeros(n)
    for i in range(5):
        p = np.cumsum(f * (1 + 0.006 * wander(r, n, 5) + r.uniform(-0.005, 0.005))) / SR + r.uniform()
        y += sum(np.sin(2 * np.pi * p * k) / k ** 1.1 for k in range(1, 14) if f * k < 6000)
    y = band(y, 80, 900) + 0.55 * band(y, 850, 1500) + 0.16 * bright * band(y, 2300, 3300)
    y += band(r.standard_normal(n), 1500, 5000) * 0.05 * np.max(np.abs(y))
    return norm(y, 1) * curve(amp, n)


def sweep(r, sec, points, wide=0.8):
    """Air going past: its pitch follows points of (time 0..1, Hz)."""
    xs, ys = zip(*points)
    y = moving(r.standard_normal(n_of(sec)), lambda f, u: np.exp(-((np.log2(np.maximum(f, 20)) - np.log2(np.interp(u, xs, ys))) / wide) ** 2))
    return norm(y, 1)


def crackle(r, sec, rate, amp):
    n = n_of(sec)
    y = (r.random(n) < rate / SR) * r.uniform(0.2, 1, n)
    y = np.convolve(y, np.exp(-np.arange(300) / 40) * r.standard_normal(300), "same")
    return norm(band(y, 900, 9000), 1) * curve(amp, n)


def flame_leap(r):
    up = sweep(r, 2.0, [(0, 180), (0.55, 1500), (0.9, 700), (1, 300)]) * curve([(0, 0), (0.12, 0.5), (0.55, 1), (0.95, 0.7), (1, 0)], n_of(2.0))
    lick = 1 + 0.35 * wander(r, n_of(2.0), 14)
    parts = [(up * lick, 0, 0.6), (crackle(r, 2.6, 60, [(0, 0.4), (0.7, 1), (1, 0)]), 0, 0.35)]
    parts += [(norm(ring([(D * 4 * 2 ** (s / 12), 1), (D * 8 * 2 ** (s / 12), 0.3)], 1.2, 0.9), 1), 0.35 + 0.22 * i, 0.16) for i, s in enumerate((0, 4, 7, 9, 12, 16))]
    parts += [(drum(r, 52, 1.4, 0.8), 1.95, 0.9), (sweep(r, 0.9, [(0, 1400), (1, 250)]) * hit(n_of(0.9), 0.004, 0.9), 1.95, 0.7), (pad(2.2, D * 2, MAJOR, [(0, 0), (0.05, 1), (0.4, 0.6), (1, 0)], 1500), 1.95, 0.45)]
    return mix(*parts)


def ring_out(r, bright):
    """The rush all three share: it draws in for half a second and then runs away from you."""
    away = sweep(r, 3.2, [(0, 320 * bright), (0.18, 1500 * bright), (1, 380 * bright)]) * curve([(0, 0.2), (0.05, 1), (0.35, 0.55), (1, 0)], n_of(3.2))
    return [(rush(r, 0.5, 200, 1800 * bright), 0, 0.35), (away, 0.5, 0.42)]


def ring_force(r):
    parts = ring_out(r, 0.6) + [(drum(r, 44, 2.2, 0.9), 0.5, 1.2)]
    parts += [(drum(r, f, 1.0, 0.7), at, g) for f, at, g in ((58, 1.3, 0.55), (58, 1.55, 0.45), (48, 1.8, 0.8), (58, 2.6, 0.35), (48, 2.85, 0.5))]
    return mix(*parts, (drive(pad(3.4, D, [(1, 1), (3 / 2, 0.8), (2, 0.7), (3, 0.4)], [(0, 0), (0.03, 1), (0.4, 0.6), (1, 0)], 1100), 0.45), 0.5, 0.4))


def ring_influence(r):
    amp = [(0, 0), (0.12, 1), (0.5, 0.75), (1, 0)]
    parts = ring_out(r, 1.0) + [(voices(r, D * k, 3.5, amp), 0.42 + 0.06 * i, g) for i, (k, g) in enumerate(((2, 0.45), (3, 0.4), (4, 0.4), (5, 0.32), (6, 0.18)))]
    return mix(*parts, (drum(r, 60, 1.2, 0.2), 0.5, 0.4), *[(norm(ring([(D * 16 * 2 ** (s / 12) * k, g) for k, g in GLASS], 1.0, 0.7), 1), 0.9 + 0.17 * i, 0.07) for i, s in enumerate((0, 4, 7, 12, 7, 12, 16))])


def ring_trade(r):
    parts = ring_out(r, 1.3) + [(norm(bell(D * 4), 1), 0.5, 0.75), (norm(bell(D * 6), 1), 0.86, 0.45), (norm(bell(D * 8), 1), 1.22, 0.5), (norm(bell(D * 10), 1), 1.76, 0.28)]
    parts += [(norm(ring([(f * k, g) for k, g in ((1, 1), (1.62, 0.6), (2.41, 0.5))], 0.3, 0.16), 1), 1.0 + 2.0 * r.random() ** 0.8, 0.05 + 0.06 * r.random()) for f in r.uniform(3200, 5200, 18)]
    return mix(*parts, (pad(3.4, D * 2, MAJOR, [(0, 0), (0.05, 1), (0.5, 0.5), (1, 0)], 1200), 0.5, 0.3))


def seal(r):
    """Paper, then a stamp pressed into wax and lifted."""
    paper = band(r.standard_normal(n_of(0.45)), 1800, 8000) * np.abs(wander(r, n_of(0.45), 26)) * curve([(0, 0), (0.3, 1), (1, 0)], n_of(0.45))
    wax = band(r.standard_normal(n_of(0.35)), 250, 1300) * curve([(0, 0), (0.2, 1), (1, 0)], n_of(0.35))
    return mix((norm(paper, 1), 0, 0.22), (norm(ring([(118, 1), (263, 0.6), (540, 0.25)], 0.5, 0.22), 1), 0.55, 1), (band(r.standard_normal(n_of(0.06)), 300, 3000) * hit(n_of(0.06), 0.001, 0.05), 0.55, 0.3),
               (norm(wax, 1), 0.6, 0.2), (norm(ring([(690, 1), (1480, 0.3)], 0.2, 0.08), 1), 1.05, 0.22))


def anthem_breaks(r):
    """A tune's last chord lets go: it sags, a string snaps, and one low bell is left."""
    n = n_of(1.5)
    k = 2 ** (curve([(0, 0), (0.35, 0), (1, -5)], n) / 12)
    chord = sum(g * sum(np.sin(2 * np.pi * np.cumsum(D * 4 * f * m * k) / SR + m) / m ** 1.4 for m in range(1, 7)) for f, g in MAJOR)
    snap = band(ring([(D * 9, 1), (D * 9 * 2.02, 0.6), (D * 9 * 3.1, 0.4)], 0.5, 0.3), 200, 5000)
    return mix((norm(band(chord, 100, 2600), 1) * curve([(0, 0), (0.04, 1), (0.4, 0.8), (1, 0)], n), 0, 0.6), (norm(snap, 1), 1.0, 0.45), (norm(bell(D * 1.5, 4.0, 2200), 1), 1.7, 0.9), (norm(bell(D * 1.5, 4.0, 1600), 1), 1.7, 0.2))


def call_influence(r):
    amp = [(0, 0), (0.35, 0.6), (0.7, 1), (1, 0)]
    return mix(*[(voices(r, D * k, 2.6 - at, amp), at, 0.4) for k, at in ((2, 0), (3, 0.25), (4, 0.5), (6, 0.75))], (rush(r, 1.6, 300, 4000), 0.1, 0.25))


def call_trade(r):
    return mix(*[(norm(bell(D * k, 2.6), 1), at, g) for k, at, g in ((4, 0, 0.6), (6, 0.18, 0.55), (8, 0.36, 0.7))], (rush(r, 1.5, 500, 5000), 0.1, 0.22))


def lamp(f, on):
    tick = ring([(2300, 1), (3900, 0.5)], 0.08, 0.04)
    tone = norm(ring([(f * k, g) for k, g in GLASS], 0.9, 0.7), 1)
    return mix((norm(tick, 1), 0, 0.3), (tone if on else band(tone, 0, 500), 0.02, 0.5 if on else 0.25))


def lamps_out(r):
    parts = [(lamp(D * 8 * 2 ** (s / 12), False), 0.42 * i, 0.9) for i, s in enumerate((12, 7, 3, 0))]
    puff = lambda: norm(band(r.standard_normal(n_of(0.3)), 200, 1400), 1) * hit(n_of(0.3), 0.02, 0.28)
    return mix(*parts, *[(puff(), 0.42 * i + 0.03, 0.4) for i in range(4)], (pad(2.4, D, [(1, 1), (6 / 5, 0.5)], [(0, 0), (0.6, 1), (1, 0)], 400), 0, 0.3))


def lamps_back(r):
    parts = [(lamp(D * 8 * 2 ** (s / 12), True), 0.3 * i, 0.9) for i, s in enumerate((0, 4, 7, 12))]
    return mix(*parts, (pad(2.6, D * 2, MAJOR, [(0, 0), (0.5, 1), (1, 0)], 1200), 0, 0.35))


# name: (maker, how loud, echo)
ALL = {"flame_leap": (flame_leap, 0.2, 1.2), "ring_force": (ring_force, 0.22, 1.8), "ring_influence": (ring_influence, 0.2, 1.8), "ring_trade": (ring_trade, 0.18, 1.6), "seal": (seal, 0.16, 0.4),
       "anthem_breaks": (anthem_breaks, 0.18, 1.6), "call_influence": (call_influence, 0.19, 1.6), "call_trade": (call_trade, 0.17, 1.4), "lamps_out": (lamps_out, 0.14, 0.8), "lamps_back": (lamps_back, 0.14, 1.0)}


def finish(r, x, loud, echo):
    y = rms_to(air(r, x, echo, 0.2, 2600), loud)
    return y * swell(len(y), 0.004, 0.5)


def render():
    return {f"civ/{k}": (7700 + i, lambda r, f=f, loud=loud, echo=echo: finish(r, f(r), loud, echo)) for i, (k, (f, loud, echo)) in enumerate(ALL.items())}


if __name__ == "__main__":
    import sys
    import wave
    for name, (seed, make) in render().items():
        y = make(np.random.default_rng(seed))
        with wave.open(f"{sys.argv[1]}/{name.split('/')[1]}.wav", "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(y, -1, 1) * 32767).astype("<i2").tobytes())
        s = np.abs(np.fft.rfft(y)); f = np.fft.rfftfreq(len(y), 1 / SR)
        print(f"{name:20} {len(y) / SR:.2f}s peak {np.max(np.abs(y)):.2f} rms {np.sqrt(np.mean(y ** 2)):.3f} centre {np.sum(s * f) / np.sum(s):.0f}Hz")
