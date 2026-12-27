"""The ship opening: a hum in the night sky, the ship's note, its beam and door, and the fall into the pool.

The ship speaks in one key: a low E (41.2 Hz) that you feel, with overtones up to a few hundred Hz so that small speakers
carry it too. The hum and the note loop: every tone and every slow movement in them fits the clip a whole number of times.
"""
import numpy as np

from dsp import SR, air, band, curve, drive, far, hit, mix, moving, n_of, ring, rms_to, swell, wander

LOW = 41.2


def clock(sec):
    return np.arange(n_of(sec)) / SR


def whole(f, sec):
    """The nearest pitch that fits a loop of sec seconds a whole number of times."""
    return round(f * sec) / sec


def chord(sec, tones, sway=0.0):
    """Loopable tones, each (pitch, gain) one breathing slowly at its own rate."""
    t = clock(sec)
    out = np.zeros(len(t))
    for i, (f, g) in enumerate(tones):
        slow = 2 * np.pi * (1 + i % 3) / sec * t + i * 1.7
        out += g * (1 + sway * np.sin(slow)) * np.sin(2 * np.pi * whole(f, sec) * t + 0.5 * np.sin(slow) + i)
    return out


def fall(sec, start, end, speed, decay):
    """A struck low body: its pitch drops from start to end as it dies away."""
    n = n_of(sec)
    t = clock(sec)
    return np.sin(2 * np.pi * np.cumsum(end + (start - end) * np.exp(-t * speed)) / SR) * hit(n, 0.004, decay)


def bubbles(r, sec, count, first, spread):
    """Rising blips, thick at first and then thinning out."""
    out = np.zeros(n_of(sec))
    for _ in range(count):
        n = n_of(r.uniform(0.04, 0.12))
        at = n_of(first + r.exponential(spread))
        if at + n >= len(out):
            continue
        q, x = r.uniform(300, 1300), np.arange(n) / SR
        out[at:at + n] += np.sin(2 * np.pi * (q * x + q * 2.8 * x * x)) * np.sin(np.pi * np.arange(n) / n) ** 0.7 * r.uniform(0.2, 1)
    return out


def hum(r):
    """Heard before anything is seen: far off, barely a note. 12 s loop."""
    x = chord(12, [(LOW * 2, 0.8), (LOW * 3, 0.5), (LOW * 4, 0.35), (LOW * 4.02, 0.3), (LOW * 6, 0.14)], 0.5)
    haze = band(r.standard_normal(len(x)), 110, 420)
    return x + haze / np.std(haze) * 0.16 * np.std(x)


def note(r):
    """The ship overhead: one deep note. 10 s loop."""
    x = chord(10, [(LOW, 1), (LOW * 1.5, 0.35), (LOW * 2, 0.6), (LOW * 3, 0.5), (LOW * 4.03, 0.38), (LOW * 5, 0.22), (LOW * 6.02, 0.12), (LOW * 8, 0.07)], 0.3)
    x *= 1 + 0.12 * np.sin(2 * np.pi * whole(3.1, 10) * clock(10))
    return np.tanh(x / np.max(np.abs(x)) * 1.8)


def beam(r):
    """The beam: a chord that gathers one voice at a time, each higher than the last. 10 s."""
    sec, t = 10.0, clock(10)
    out = np.zeros(len(t))
    for i, (f, at) in enumerate(((110, 0), (164.8, 0.8), (220, 1.8), (277.2, 3.2), (329.6, 4.8), (440, 6.2), (554.4, 7.5))):
        e = np.interp(t, [at, at + 1.6, 9.0, sec], [0, 1, 1, 0])
        out += sum(np.sin(2 * np.pi * f * (1 + d) * t + i * 1.3 + 90 * d) for d in (-0.002, 0.0015, 0.003)) / 3 * e * (0.9 - 0.08 * i)
    glitter = band(r.standard_normal(len(t)), 2500, 8000) * (0.6 + 0.4 * wander(r, len(t), 9)) * np.interp(t, [0, 1, 9, sec], [0, 0.5, 1, 0])
    opens = band(r.standard_normal(n_of(1.2)), 300, 5000) * hit(n_of(1.2), 0.01, 1.1)
    return air(r, mix(out, (glitter, 0, 0.16), (opens, 0, 0.3), (fall(1.2, 115, 55, 16, 1.2), 0, 1.0)), 1.8, 0.45, 3200)


def door(r):
    """The door slides shut and seals. The seal lands 1.15 s in."""
    n = n_of(1.3)
    slide = band(r.standard_normal(n), 70, 520) * np.sin(np.pi * np.linspace(0, 1, n)) ** 1.2
    lands = mix((drive(fall(1.6, 95, 44, 14, 1.3), 0.4), 0, 1), (ring([(131, 1), (212, 0.6), (347, 0.4), (561, 0.2)], 1.2, 0.8), 0, 0.3),
                (band(r.standard_normal(n_of(0.3)), 200, 1800) * hit(n_of(0.3), 0.001, 0.2), 0, 0.6))
    hiss = band(r.standard_normal(n_of(0.7)), 1500, 7000) * swell(n_of(0.7), 0.03, 0.6)
    return air(r, mix((slide / np.max(np.abs(slide)), 0, 0.55), (lands, 1.15, 1), (hiss, 1.3, 0.07)), 1.6, 0.4, 1800)


def heartbeat(r):
    """One beat, both halves. Short, so it can be played fast and high."""
    def half(f):
        return mix(fall(0.3, f * 2.1, f, 32, 0.34), (fall(0.2, f * 4.4, f * 2.8, 40, 0.2), 0, 0.8))
    return mix((half(48), 0, 1), (half(57), 0.17, 0.7))


def launch(r):
    """Thrown out: a blow, and the air rushing after it."""
    n = n_of(1.1)
    rush = moving(r.standard_normal(n), lambda f, u: np.exp(-((np.log2(np.maximum(f, 20)) - np.log2(1700 * 0.25 ** u + 120)) / 0.9) ** 2)) * hit(n, 0.02, 1.0)
    return air(r, mix((drive(fall(1.5, 120, 46, 12, 1.2), 0.6), 0, 1.1), (rush / np.max(np.abs(rush)), 0.02, 0.6)), 0.8, 0.2, 2000)


def splash(r):
    """Into the water: the slap, then the world closes over and bubbles rise past."""
    n = n_of(4.5)
    slap = band(r.standard_normal(n_of(1.2)), 150, 7000) * hit(n_of(1.2), 0.002, 0.8)
    under = band(r.standard_normal(n), 40, 340) * curve([(0, 0), (0.1, 1), (0.45, 0.35), (1, 0)], n)
    b = bubbles(r, 4.5, 110, 0.15, 0.9)
    return mix((slap / np.max(np.abs(slap)), 0, 0.9), (fall(1.4, 90, 42, 12, 1.1), 0, 0.9), (under / np.max(np.abs(under)), 0, 0.5), (b / np.max(np.abs(b)), 0, 0.35))


def last(r):
    """The ship's note one more time, from under water, already leaving. 5 s."""
    t = clock(5)
    x = sum(g * np.sin(2 * np.pi * LOW * k * t * (1 - 0.004 * t) + i) for i, (k, g) in enumerate(((1, 1), (1.5, 0.35), (2, 0.6), (3, 0.35), (4, 0.2), (5, 0.08))))
    return far(r, x * np.sin(np.pi * t / 5) ** 1.5, 420, 2.0, 0.5)


def shudder(r):
    """The ship shakes: a rattle that slows, over a groan in the hull. 2.6 s."""
    t = clock(2.6)
    n = len(t)
    rattle = band(r.standard_normal(n), 35, 260) * (1 + 0.9 * np.sin(2 * np.pi * np.cumsum(curve([(0, 9), (1, 4.5)], n)) / SR)) * hit(n, 0.05, 2.6)
    groan = np.tanh(2 * np.sin(2 * np.pi * np.cumsum(88 + 34 * np.exp(-t * 2) + 9 * np.sin(8 * t)) / SR)) * hit(n, 0.12, 2.4)
    x = mix((rattle / np.max(np.abs(rattle)), 0, 0.9), (fall(1.8, 70, 36, 10, 1.6), 0, 0.8), (band(groan, 60, 900), 0, 0.22))
    return x * swell(len(x), 0.005, 0.5)


SOUNDS = {"hum": (hum, 0.12), "note": (note, 0.24), "beam": (beam, 0.2), "door": (door, 0.24), "heartbeat": (heartbeat, 0.26), "launch": (launch, 0.27),
          "splash": (splash, 0.22), "far": (last, 0.16), "shudder": (shudder, 0.25)}
LOOPS = ("hum", "note")


def finish(r, name, make, loud):
    x = rms_to(make(r), loud)
    if name in LOOPS:
        # Start where the wave is flattest near silence: the file format smears a hard edge, which would tick on every turn.
        around = np.abs(x) + np.abs(np.roll(x, 60)) + np.abs(np.roll(x, -60))
        return np.roll(x, -int(np.argmin(around)))
    x = x[:np.flatnonzero(np.abs(x) > 0.001)[-1] + 1]
    return x * swell(len(x), 0.001, 0.03)


def render():
    return {f"opening/{name}": (6400 + k, lambda r, name=name, make=make, loud=loud: finish(r, name, make, loud))
            for k, (name, (make, loud)) in enumerate(SOUNDS.items())}
