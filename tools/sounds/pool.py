"""What a Spawnling hears: its pulse, the deep note of something huge, the surface breaking, the first breath, and the
Tide Pool's music in six layers.

The layers are loops of the same length in the palette's D major pentatonic. They start together and never stop, so each
only has to sound right over the ones below it: a hatchling hears the first, a full-grown Spawnling all six. Every tone
in them fits a whole number of waves into the loop, and every note that rings past the end is wrapped to the start, so
they loop without a seam. Rendered by synth.py with the rest; no samples go in.
"""
import numpy as np

from palette import SCALE, shell
from synth import SR, bandpass, env, fade, lowpass, mix, noise, norm, place, sine

LOOP = 32.0  # seconds: eight bars of four
N = int(LOOP * SR)
T = np.arange(N) / SR
D2 = 73.42


def whole(freq):
    """The nearest frequency that fits whole waves into the loop."""
    return round(freq * LOOP) / LOOP


def tone(freq, phase=0.0):
    return np.sin(2 * np.pi * whole(freq) * T + phase)


def breathe(times, phase=0.0, low=0.3):
    """A slow swell, this many times in the loop."""
    return low + (1 - low) * (0.5 - 0.5 * np.cos(2 * np.pi * times * T / LOOP + phase))


def ring(notes):
    """(seconds in, sound) pairs laid round the loop, their tails wrapped to its start."""
    out = np.zeros(N)
    for at, x in notes:
        np.add.at(out, (int(at * SR) + np.arange(len(x))) % N, x)
    return out


def soft(freq, sec, attack=0.05):
    """A round low note: the fundamental and a little of its octave."""
    n = int(sec * SR)
    return (sine(freq, sec) + 0.2 * sine(freq * 2, sec)) * env(n, attack, sec, 5.0)


# ---- the music ------------------------------------------------------------------------------------------

def deep(rng):
    """Layer 1: the pool itself, a low open fifth that breathes."""
    return ((tone(D2) + 0.5 * tone(D2 * 1.004, 1.0)) * breathe(4) + 0.55 * tone(D2 * 1.5) * breathe(4, np.pi)
            + 0.35 * tone(D2 * 2) * breathe(2, 0.8))


def drops(rng):
    """Layer 2: slow round notes, two to a bar, like something turning over on the bottom."""
    low = [SCALE[0] / 2, SCALE[3] / 2, SCALE[1] / 2, SCALE[3] / 2, SCALE[0] / 2, SCALE[4] / 2, SCALE[2] / 2, SCALE[3] / 2]
    return ring([(4 * i, soft(f, 3.0)) for i, f in enumerate(low)] + [(4 * i + 2.5, 0.5 * soft(f * 1.5, 2.0)) for i, f in enumerate(low)])


def chords(rng):
    """Layer 3: a warm chord under it, changing every two bars."""
    out = np.zeros(N)
    for i, chord in enumerate([(0, 2, 3), (1, 3, 4), (2, 3, 5), (0, 3, 4)]):
        centre = LOOP * (i + 0.5) / 4
        away = np.abs((T - centre + LOOP / 2) % LOOP - LOOP / 2)
        shape = np.clip(1 - away / (LOOP / 4), 0, 1)  # each crosses into the next
        shape = shape * shape * (3 - 2 * shape)
        for k in chord:
            out += shape * (tone(SCALE[k], k) + 0.4 * tone(SCALE[k] * 1.003, k + 1))
    return out


def current(rng):
    """Layer 4: a quiet run of shells, a note a beat, that comes and goes."""
    steps = [0, 3, 5, 3, 1, 3, 6, 3, 2, 5, 7, 5, 0, 3, 5, 4]
    notes = [(i, 0.6 * shell(SCALE[steps[i % 16]], 1.6, 0.5)) for i in range(32)]
    return ring(notes) * breathe(2, np.pi / 2, 0.45)


def tune(rng):
    """Layer 5: the tune, two phrases with room between them."""
    line = [(0, 5), (1.5, 6), (2, 7), (4, 5), (6, 3), (8, 4), (9.5, 5), (10, 7), (12, 6), (16, 5), (17.5, 7), (18, 8), (20, 7), (22, 5), (24, 6), (25.5, 5), (26, 4), (28, 5)]
    return ring([(at, shell(SCALE[k], 2.6, 0.7)) for at, k in line])


def light(rng):
    """Layer 6: the light above, high notes over an open octave."""
    high = ring([(at, 0.5 * shell(SCALE[k] * 2, 2.2, 0.4)) for at, k in [(0.5, 7), (3, 5), (6.5, 8), (11, 7), (14.5, 5), (16.5, 8), (19, 7), (23, 9), (27, 8), (30.5, 7)]])
    return high + 0.16 * (tone(SCALE[5]) + 0.7 * tone(SCALE[8]) + 0.5 * tone(SCALE[10], 0.5)) * breathe(4, np.pi)


# ---- the senses -----------------------------------------------------------------------------------------

def pulse(rng):
    """One heartbeat, felt more than heard: two soft thuds."""
    def thud(top, sec):
        n = int(sec * SR)
        return sine(np.linspace(top, top * 0.55, n), sec) * env(n, 0.006, sec * 0.7, 5.0)
    return fade(mix(place(thud(82, 0.22), 0, 0.5), 0.7 * place(thud(70, 0.26), 0.17, 0.5)), 0.03)


def giant(rng, root):
    """Something huge: a very low note that swells, bends down and dies away, with the water it moves."""
    sec = 3.4
    n = int(sec * SR)
    shape = np.sin(np.linspace(0, np.pi, n) ** 0.8 / np.pi ** 0.8 * np.pi) ** 2
    bend = np.linspace(root * 1.06, root * 0.94, n)
    # The octaves above carry it on small speakers.
    body = sine(bend, sec) + 0.6 * sine(bend * 2, sec) + 0.3 * sine(bend * 3.01, sec) + 0.12 * sine(bend * 4.98, sec)
    wash = lowpass(noise(rng, sec), 260) * 1.2
    return fade((body + wash) * shape, 0.1)


def surface(rng):
    """The head breaks the surface: dull water opens into bright air, and drops fall."""
    sec = 1.5
    n = int(sec * SR)
    opening = lowpass(noise(rng, sec), 250 * (5200 / 250) ** np.clip(np.linspace(0, 2.4, n), 0, 1))
    x = opening * env(n, 0.05, 1.3, 4.0) * 1.6
    for i in range(7):
        at, f = 0.35 + 0.13 * i + 0.06 * rng.random(), 900 + 900 * rng.random()
        d = 0.07
        x = mix(x, 0.12 * place(sine(np.linspace(f, f * 1.5, int(d * SR)), d) * env(int(d * SR), 0.003, d, 4.0), at, sec))
    return fade(x, 0.15)


def breath(rng):
    """The first breath: a small gasp in, a held moment, and a slow breath out."""
    def air(sec, lo, hi, shape):
        x = bandpass(noise(rng, sec), lo, hi)
        return x * shape(np.linspace(0, 1, len(x)))
    gasp = air(0.55, 700, 3800, lambda u: u ** 1.6 * np.clip((1 - u) * 12, 0, 1))
    out = air(1.1, 350, 1700, lambda u: np.clip(u * 8, 0, 1) * (1 - u) ** 1.8)
    return fade(mix(place(gasp, 0, 2.0), 0.7 * place(out, 0.85, 2.0)), 0.05)


def render():
    """(file path under sounds/, seed, function) for every file."""
    S = {}
    for i, (fn, peak) in enumerate([(deep, 0.42), (drops, 0.34), (chords, 0.2), (current, 0.22), (tune, 0.32), (light, 0.18)]):
        S[f"pool/music{i + 1}"] = (400 + i, lambda r, fn=fn, peak=peak: norm(fn(r), peak))
    S["pool/pulse"] = (410, lambda r: norm(pulse(r), 0.9))
    S["pool/giant1"] = (411, lambda r: norm(giant(r, 55.0), 0.85))
    S["pool/giant2"] = (412, lambda r: norm(giant(r, 49.0), 0.85))
    S["pool/surface"] = (413, lambda r: norm(surface(r), 0.6))
    S["pool/breath"] = (414, lambda r: norm(breath(r), 0.45))
    return S
