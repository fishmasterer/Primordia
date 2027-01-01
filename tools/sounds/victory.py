"""The tune that plays in an apex's arena once it is won, until everyone is taken home (client/VictoryMusic.java).

Brass over hide drums, in D, at 144 beats a minute with three to the beat: a fanfare, a broad theme, an answer, and a last rise through
B flat and C. It comes in three lengths, cut from the same bars, because the wait is shorter after a scene than without one. Each ends
on its own last chord. Its lengths are in core/crown/VictoryTune.java.
"""
import numpy as np

from dsp import SR, band, convolve, curve, drive, hit, n_of, norm, rms_to, swell

BEAT = 60 / 144
BAR = 4 * BEAT
RING = BAR  # how long the last chord is held
T = 1 / 3

# One bar each: the tune as (note, beats), None for a rest, and its chords as (beats, bass, notes).
D, G, C, A, BM, EM, BB = (38, (62, 66, 69)), (43, (62, 67, 71)), (36, (60, 64, 67)), (45, (61, 64, 69)), (47, (62, 66, 71)), (40, (59, 64, 67)), (46, (62, 65, 70))
BARS = {
    "f1": ([(74, 1), (69, T), (74, T), (76, T), (78, 2)], [(4, D)]),
    "f2": ([(76, T), (76, T), (79, T), (81, 3)], [(1, C), (3, A)]),
    "a1": ([(78, 1 + 2 * T), (76, T), (74, 1), (69, 1)], [(4, D)]),
    "a2": ([(71, 1 + 2 * T), (74, T), (79, 2)], [(4, G)]),
    "a3": ([(79, 1), (76, 2 * T), (72, T), (76, 2)], [(4, C)]),
    "a4": ([(76, 1 + 2 * T), (78, T), (76, 1), (73, T), (74, T), (76, T)], [(4, A)]),
    "b1": ([(74, 1 + 2 * T), (73, T), (71, 1), (78, 1)], [(4, BM)]),
    "b2": ([(79, 1 + 2 * T), (78, T), (74, 2)], [(4, G)]),
    "b3": ([(76, 1), (78, 1), (79, 1), (83, 1)], [(4, EM)]),
    "b4": ([(81, 2), (79, T), (78, T), (76, T), (73, T), (74, T), (76, T)], [(4, A)]),
    "c1": ([(74, 1), (77, 1), (76, 2 * T), (79, T), (84, 1)], [(2, BB), (2, C)]),
}
START, THEME, ANSWER, AGAIN, RISE = ["f1", "f2"], ["a1", "a2", "a3", "a4"], ["b1", "b2", "b3", "b4"], ["a1", "a2"], ["c1"]
LENGTHS = {
    "victory1": START + THEME + RISE,
    "victory2": START + THEME + ANSWER[2:] + RISE,
    "victory3": START + THEME + ANSWER + AGAIN + RISE,
}


def hz(note):
    return 440 * 2 ** ((note - 69) / 12)


def brass(r, note, sec, bright=7.0, players=3):
    """A few horns on one note: each speaks a little late and out of tune, and the sound opens as they blow."""
    n = n_of(sec + 0.12)
    t = np.arange(n) / SR
    f = hz(note)
    blow = np.minimum(1, t / 0.035) * (0.72 + 0.28 * np.exp(-t * 5)) * np.clip((sec + 0.1 - t) / 0.1, 0, 1)
    shake = 0.0035 * np.clip((t - 0.3) / 0.4, 0, 1)
    out = np.zeros(n)
    for _ in range(players):
        late, off, turn = r.uniform(0, 0.012), r.uniform(-0.0025, 0.0025), r.uniform(4.8, 5.8)
        scoop = -0.018 * np.exp(-t * 45)
        phase = 2 * np.pi * np.cumsum(f * (1 + off + scoop + shake * np.sin(2 * np.pi * turn * t))) / SR + r.uniform(0, 6)
        opens = bright * (0.3 + 0.7 * np.minimum(1, np.maximum(0, t - late) / 0.07)) * blow + 0.4
        for k in range(1, min(26, int(9500 / f)) + 1):
            out += np.sin(k * phase) * np.exp(-(k - 1) / opens) * (0.75 if k == 1 else 1)
    return out * blow / players


def strings(r, note, sec):
    n = n_of(sec + 0.1)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for _ in range(4):
        x = 2 * np.pi * hz(note) * (1 + r.uniform(-0.003, 0.003)) * t + r.uniform(0, 6)
        for k in range(1, min(14, int(8000 / hz(note))) + 1):
            out += np.sin(k * x) / k ** 1.15
    return out * np.minimum(1, t / 0.02) * np.exp(-t * 2.2) * np.clip((sec + 0.1 - t) / 0.1, 0, 1)


def drum(r, f, sec, skin):
    n = n_of(sec)
    t = np.arange(n) / SR
    y = np.sin(2 * np.pi * np.cumsum(f * (1 + 0.9 * np.exp(-t * 28))) / SR) * hit(n, 0.002, sec)
    y += 0.4 * np.sin(2 * np.pi * f * 1.5 * t) * hit(n, 0.002, sec * 0.5)
    return drive(y + band(r.standard_normal(n), 250, 3500) * hit(n, 0.001, 0.11) * skin * 2.6, 0.4)


def crash(r, sec=2.6):
    n = n_of(sec)
    return norm(band(r.standard_normal(n), 2800, 12000) * hit(n, 0.004, sec) + 0.5 * band(r.standard_normal(n), 900, 5000) * hit(n, 0.002, 0.8), 1)


def bell(note, sec=1.6):
    t = np.arange(n_of(sec)) / SR
    return sum(g * np.sin(2 * np.pi * hz(note) * k * t) * hit(len(t), 0.001, sec / k ** 0.7) for k, g in ((1, 1), (2.76, 0.35), (5.4, 0.12)))


class Stage:
    """Where each player sits, from -1 on the left to 1 on the right."""

    def __init__(self, sec):
        self.y = np.zeros((2, n_of(sec) + n_of(4)))

    def put(self, x, at, gain, side=0.0):
        i = n_of(at)
        x = x[:self.y.shape[1] - i]
        a = (side + 1) * np.pi / 4
        self.y[0, i:i + len(x)] += x * gain * np.cos(a) * 1.414
        self.y[1, i:i + len(x)] += x * gain * np.sin(a) * 1.414


def tune(r, bars):
    end = len(bars) * BAR
    s = Stage(end + RING)
    for b, name in enumerate(bars):
        melody, chords = BARS[name]
        at0, part, again = b * BAR, name[0], b > 6 and name[0] == "a"
        at = at0
        for note, beats in melody:
            sec = beats * BEAT
            s.put(brass(r, note, sec * 0.93, 8), at, 0.3, 0.2)
            s.put(brass(r, note - 12, sec * 0.95, 5), at, 0.26, -0.3)
            if part in "bc" or again: s.put(strings(r, note + (12 if again else 0), sec), at, 0.12, -0.5)
            if part in "fc" or again: s.put(bell(note + 12), at, 0.07, 0.5)
            at += sec
        at = at0
        for beats, (bass, notes) in chords:
            sec = beats * BEAT
            # Low brass holds it, the strings run through it three to the beat, and the bass gallops.
            for i, note in enumerate(notes): s.put(brass(r, note - 12, sec * 0.96, 3.2, 2), at, 0.085, (-0.5, 0.1, 0.55)[i])
            for i in range(round(beats * 3)):
                s.put(strings(r, (notes + (notes[0] + 12,))[(0, 1, 2, 3, 2, 1)[i % 6]], BEAT * T), at + i * BEAT * T, 0.075 if i % 3 else 0.11, -0.65)
            for i in range(round(beats)):
                for o, sec2, g in ((0, 2 * T, 1), (2 * T, T, 0.7)): s.put(brass(r, bass, sec2 * BEAT * 0.85, 3.6, 2), at + (i + o) * BEAT, 0.2 * g, 0.25)
            at += sec
        for i in range(4):
            beat = at0 + i * BEAT
            s.put(drum(r, 52 if i % 2 == 0 else 66, 0.9, 0.7), beat, 0.62 if i % 2 == 0 else 0.42, 0)
            s.put(drum(r, 110, 0.3, 1.0), beat + 2 * T * BEAT, 0.2, 0.4)
            if part != "f": s.put(drum(r, 130, 0.22, 1.2), beat + T * BEAT, 0.1, -0.4)
        if name in ("f2", "a4", "b4", "c1"):  # a roll into what comes next
            for i in range(6): s.put(drum(r, 88, 0.35, 1.0), at0 + 3 * BEAT + i * BEAT / 6, 0.14 + 0.06 * i, 0.3 * (-1) ** i)
        if name in ("f1", "a1", "b1"): s.put(crash(r), at0, 0.34, 0.3)
    # The theme stands back a little after the fanfare, and the answer more, so that there is somewhere to rise to.
    loud = [(0, 1)] + [(((b + 0.5) * BAR) / (end + RING), {"f": 1, "a": 1 if b > 6 else 0.85, "b": 0.72, "c": 0.9}[name[0]]) for b, name in enumerate(bars)] + [(end / (end + RING), 1), (1, 1)]
    s.y[:, :n_of(end + RING)] *= curve(loud, n_of(end + RING))
    # Home.
    for note, g, side in ((86, 0.2, 0.2), (81, 0.26, 0.3), (78, 0.26, -0.1), (74, 0.28, -0.3), (69, 0.2, -0.5), (62, 0.2, 0.4), (50, 0.2, 0), (38, 0.26, 0.2)):
        s.put(brass(r, note, RING * 0.8, 7 if note > 60 else 4), end, g, side)
    for i, note in enumerate((86, 90, 93, 98)): s.put(bell(note), end + i * 0.06, 0.07, 0.5)
    s.put(crash(r, 3), end, 0.45, 0.3)
    for at, f, g in ((0, 48, 0.95), (T, 66, 0.4), (2 * T, 66, 0.5), (1, 48, 0.9)): s.put(drum(r, f, 1.5, 0.8), end + at * BEAT, g)
    return finish(r, s.y, end + RING)


def finish(r, y, sec):
    """In a wide place under open sky."""
    n, m = n_of(sec), n_of(1.7)
    out = []
    for ch in y:
        h = band(r.standard_normal(m) * hit(m, 0.015, 1.7), 180, 4200)
        h[:n_of(0.018)] = 0
        h /= np.sqrt(np.sum(h ** 2))
        out.append((ch[:n] + convolve(ch, h)[:n] * 0.26))
    both = np.concatenate(out)
    return np.stack(np.split(rms_to(both, 0.16, 0.9), 2)) * swell(n, 0.003, RING * 0.55)


def render():
    return {f"music/{name}": (7800 + i, lambda r, bars=bars: tune(r, bars)) for i, (name, bars) in enumerate(LENGTHS.items())}
