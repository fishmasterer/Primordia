"""Creature voices for the land mouths, built the way a throat works.

A note is a stack of harmonics on a moving pitch, shaped by the mouth's resonances (formants), with breath that puffs
in time with the throat. What makes it an animal and not an organ is the misbehaviour: pitch jitter, a rasp that
shakes the loudness 30 to 90 times a second, a second pitch an octave down that breaks in when the throat is pushed
(sub), and a beaked creature singing two notes at once. Nothing is sampled.

Slots: idle, call, roar, growl, hurt, death and happy. Pitches are the mouth's centre; the game shifts them by body size.
"""
import numpy as np

from dsp import SR, air, band, curve, drive, hit, mix, moving, n_of, ring, rms_to, swell, wander

SLOTS = ("idle", "call", "roar", "growl", "hurt", "death", "happy")
VARIANTS = 3


def note(rng, sec, pitch, mouth, breath=0.1, rasp=0.0, sub=0.0, slope=1.0, amp=None, attack=0.02, release=0.1,
         vibrato=0.0, rate=6.0, jitter=0.012, push=0.0, floor=0.015):
    """One vocal sound. mouth is [(formant Hz contour, bandwidth, gain)]; slope is how fast harmonics fall away
    (0.5 bright, 2 nearly a whistle); sub and rasp may be contours, so a voice can crack part way through."""
    n = n_of(sec)
    t = np.arange(n) / SR
    f0 = curve(pitch, n) * (1 + jitter * wander(rng, n, 28) + jitter * 0.7 * wander(rng, n, 9))
    if vibrato:
        f0 = f0 * (1 + vibrato * np.sin(2 * np.pi * rate * t + rng.uniform(0, 6)))
    phase = 2 * np.pi * np.cumsum(f0) / SR
    forms = [(curve(f, n), bw, g) for f, bw, g in mouth]
    subs = curve(sub, n)

    def gain(freq):
        return floor + sum(g / np.sqrt(1 + ((freq - f) / (bw / 2)) ** 2) for f, bw, g in forms)

    def harmonics(step, offset, weight):
        y = np.zeros(n)
        k = offset
        while k * f0.min() < 13000 and k < 140:
            fr = f0 * k
            y += np.cos(phase * k + 0.35 * k) * gain(fr) * max(k, 0.7) ** -slope * (fr < 15000) * weight
            k += step
        return y

    y = harmonics(1, 1, 1.0)
    if subs.max() > 0:
        y += harmonics(1, 0.5, subs * 1.1)
    if breath:
        puff = 0.55 + 0.45 * np.cos(phase)
        noise = rng.standard_normal(n) * puff

        def frame(f, at):
            i = min(n - 1, int(at * n))
            return (floor + sum(g / np.sqrt(1 + ((f - c[i]) / bw) ** 2) for c, bw, g in forms)) * (f > 90)
        y += moving(noise, frame) * breath * 1.6
    r = curve(rasp, n)
    if r.max() > 0:
        y *= 1 + r * 0.9 * (0.6 * wander(rng, n, 95) + 0.6 * np.sin(2 * np.pi * np.cumsum(48 + 22 * wander(rng, n, 7)) / SR))
    y *= swell(n, attack, release)
    if amp is not None:
        y *= curve(amp, n)
    return drive(y, push) if push else y


def huff(rng, sec, mouth, attack=0.015, flutter=0.0, rate=22.0):
    """Breath with no voice in it: a snort, a hiss, a chuff."""
    n = n_of(sec)
    y = moving(rng.standard_normal(n), lambda f, at: sum(
        g / np.sqrt(1 + ((f - np.interp(at, [0, 1], c if isinstance(c, tuple) else (c, c))) / bw) ** 2) for c, bw, g in mouth) * (f > 120))
    if flutter:
        y *= 1 - flutter * (0.5 + 0.5 * np.sin(2 * np.pi * rate * np.arange(n) / SR))
    return y * swell(n, attack, sec * 0.6)


def row(*clips):
    """Clips one after another: (clip, gap before it, gain)."""
    out, at = [], 0.0
    for c, gap, g in clips:
        at += gap
        out.append((c / (np.max(np.abs(c)) + 1e-9), max(0, at), g))
        at += len(c) / SR
    return mix(*out)


# ---- the mouths ---------------------------------------------------------------------------------------------

def critter():
    """Basic mouth: a small quick mammal. Chirrups, yips, a scolding chatter and a thin squeal when hurt."""
    def m(open_=1.0):
        return [([(0, 900 * open_), (0.4, 1500 * open_), (1, 1000 * open_)], 380, 1.0), (2900, 600, 0.45), (4600, 900, 0.2)]

    def yip(r, f, d, up=1.45, rasp=0.15):
        return note(r, d, [(0, f * 0.75), (0.35, f * up), (1, f * 0.8)], m(), 0.12, rasp, 0, 0.9, attack=0.006, release=d * 0.5)
    return {
        "idle": lambda r, i: row((yip(r, 520 + 45 * i, 0.09), 0, 0.8), (yip(r, 610 + 45 * i, 0.07), 0.05, 1), *([(yip(r, 480, 0.11, 1.2), 0.07, 0.6)] if i else [])),
        "call": lambda r, i: row(*[(yip(r, (560 + 50 * i) * (1 + 0.07 * k), 0.13 + 0.03 * (k == 2), 1.6), 0.075, 0.8 + 0.1 * k) for k in range(3)],
                                 (note(r, 0.32, [(0, 760), (0.3, 1120 + 60 * i), (1, 700)], m(1.1), 0.1, 0.1, 0, 0.9, vibrato=0.03, rate=13, release=0.18), 0.05, 1)),
        "roar": lambda r, i: row(*[(note(r, 0.085, [(0, 520), (0.3, 760 - 25 * k), (1, 430)], m(1.15), 0.4, 0.9, 0.7, 0.55, attack=0.004, release=0.04, push=0.5), 0.028, 1 - 0.05 * k) for k in range(5 + i)],
                                 (note(r, 0.34, [(0, 640), (0.25, 820), (1, 380)], m(1.2), 0.4, 1, 0.8, 0.5, release=0.2, push=0.7), 0.03, 1)),
        "growl": lambda r, i: note(r, 0.75 + 0.1 * i, [(0, 150), (0.5, 172), (1, 138)], [(620, 260, 1), (1500, 400, 0.45), (2900, 700, 0.2)], 0.35, 0.8, 0.5, 0.6,
                                   [(0, 0.5), (0.4, 1), (0.7, 0.75), (1, 0.8)], 0.06, 0.25, push=0.3),
        "hurt": lambda r, i: note(r, 0.24 + 0.03 * i, [(0, 900), (0.12, 1650 + 90 * i), (1, 720)], m(1.3), 0.25, [(0, 0.2), (0.4, 0.9), (1, 0.4)], [(0, 0), (0.4, 0.5), (1, 0)], 0.7, attack=0.004, release=0.13, push=0.4),
        "death": lambda r, i: row((note(r, 0.3, [(0, 1000), (0.15, 1500), (1, 760)], m(1.2), 0.25, 0.7, 0.4, 0.7, attack=0.005, release=0.12, push=0.4), 0, 1),
                                  (note(r, 0.6 + 0.08 * i, [(0, 780), (0.4, 610), (1, 300)], m(0.8), 0.45, 0.3, 0, 1.1, [(0, 1), (0.5, 0.6), (1, 0.15)], 0.03, 0.4, vibrato=0.05, rate=9), 0.05, 0.6)),
        "happy": lambda r, i: row(*[(yip(r, (640 + 40 * i) * (1.12 ** k), 0.065, 1.35, 0.05), 0.035, 0.7 + 0.1 * k) for k in range(4)]),
    }


def bird():
    """Beak: two notes at once, as a bird's split windpipe sings; trills, a torn screech and a clattering bill."""
    beak = [(2600, 2200, 1.0), (5200, 2500, 0.35)]

    def sing(r, d, a, b=None, trill=0.0, rate=28.0, rasp=0.0, amp=None):
        y = note(r, d, a, beak, 0.03, rasp, 0, 2.1, amp, 0.012, min(0.09, d * 0.4), trill, rate, 0.004)
        if b is not None:
            y = y + 0.55 * note(r, d, b, beak, 0.02, rasp, 0, 2.2, amp, 0.02, min(0.09, d * 0.4), trill * 0.6, rate * 1.13, 0.004)
        return y

    def clatter(r, count, gap):
        return row(*[(ring([(1900 * r.uniform(0.95, 1.05), 1), (3300, 0.7), (5100, 0.4)], 0.05, 0.035), gap * r.uniform(0.8, 1.2), 0.6 + 0.4 * np.sin(np.pi * (k + 0.5) / count)) for k in range(count)])
    return {
        "idle": lambda r, i: row((sing(r, 0.07, [(0, 2300 + 180 * i), (1, 3100)]), 0, 0.7), (sing(r, 0.09, [(0, 2900), (0.5, 2500 + 150 * i), (1, 2750)], [(0, 2100), (1, 1900)]), 0.05, 1)),
        "call": lambda r, i: row((sing(r, 0.2, [(0, 1500 + 90 * i), (0.6, 2150), (1, 2050)], [(0, 1230), (1, 1600)]), 0, 0.85),
                                 (sing(r, 0.36, [(0, 2550), (1, 2250 + 80 * i)], [(0, 1750), (1, 1700)], 0.055, 26 + 3 * i), 0.045, 1),
                                 (sing(r, 0.26, [(0, 2300), (0.25, 2750), (1, 1450)], [(0, 1500), (1, 1080)]), 0.03, 0.9)),
        "roar": lambda r, i: mix(note(r, 0.62 + 0.08 * i, [(0, 900), (0.12, 1480), (0.6, 1330), (1, 820)], [(2300, 900, 1), (3900, 1200, 0.7), (6200, 1800, 0.3)], 0.6, 1, [(0, 0.2), (0.3, 1), (1, 0.6)], 0.4, attack=0.01, release=0.2, push=0.8),
                                 (note(r, 0.55, [(0, 1040), (0.15, 1650), (1, 980)], beak, 0.2, 1, 0.5, 0.6, attack=0.02, release=0.2), 0.02, 0.5)),
        "growl": lambda r, i: mix((clatter(r, 9 + 2 * i, 0.012), 0, 0.8), (huff(r, 0.6, [((3400, 2300), 900, 1), (6000, 1500, 0.4)], 0.08, 0.5, 31), 0.05, 0.5)),
        "hurt": lambda r, i: note(r, 0.2 + 0.03 * i, [(0, 1300), (0.15, 2100 + 100 * i), (1, 1050)], [(2500, 900, 1), (4300, 1300, 0.6)], 0.45, 1, 0.7, 0.45, attack=0.004, release=0.1, push=0.7),
        "death": lambda r, i: row((note(r, 0.28, [(0, 1500), (0.2, 1950), (1, 1100)], [(2400, 900, 1), (4100, 1300, 0.6)], 0.5, 1, 0.8, 0.45, attack=0.004, release=0.12, push=0.7), 0, 1),
                                  *[(sing(r, 0.13 - 0.01 * k, [(0, 1900 * 0.84 ** k), (1, 1500 * 0.84 ** k)], [(0, 1300 * 0.84 ** k), (1, 1000 * 0.84 ** k)], rasp=0.5), 0.05 + 0.025 * k, 0.6 * 0.72 ** k) for k in range(3 + i % 2)]),
        "happy": lambda r, i: row(*[(sing(r, 0.06, [(0, 1900 * 1.09 ** k), (0.5, 2700 * 1.06 ** k), (1, 2300 * 1.06 ** k)], [(0, 1500), (1, 1700)]), 0.022, 0.6 + 0.08 * k) for k in range(5 + i)]),
    }


def hunter():
    """Fangs: a howl that breaks upward half way, a wet snarl, a rumble with teeth in it, and a chuff when pleased."""
    def m(o):
        return [(o, 260, 1.0), (1500, 420, 0.5), (2700, 600, 0.25)]
    return {
        "idle": lambda r, i: row((huff(r, 0.16, [((700, 1100), 400, 1), (2300, 700, 0.3)]), 0, 0.6),
                                 (note(r, 0.3 + 0.04 * i, [(0, 330 + 25 * i), (0.5, 420), (1, 290)], m([(0, 520), (1, 780)]), 0.3, 0.25, 0, 1.0, release=0.16), 0.03, 0.8)),
        "call": lambda r, i: mix((note(r, 1.75 + 0.2 * i, [(0, 210), (0.18, 330), (0.42, 350 + 10 * i), (0.47, 505 + 25 * i), (0.78, 490), (1, 300)],
                                       [([(0, 380), (0.45, 620), (0.7, 880), (1, 480)], 230, 1), ([(0, 1000), (0.5, 1350), (1, 1050)], 330, 0.4), (2700, 600, 0.14)],
                                       0.13, [(0, 0.3), (0.2, 0.05), (0.44, 0.5), (0.5, 0.05), (1, 0.3)], [(0, 0.3), (0.15, 0), (0.43, 0.4), (0.5, 0), (1, 0.2)], 1.05,
                                       [(0, 0.35), (0.25, 0.8), (0.5, 1), (0.8, 0.85), (1, 0.4)], 0.18, 0.5, 0.014, 5.2), 0, 1)),
        "roar": lambda r, i: mix((note(r, 1.05 + 0.12 * i, [(0, 105), (0.16, 172 + 8 * i), (0.55, 150), (1, 92)], [([(0, 480), (0.25, 900), (1, 560)], 330, 1), ([(0, 1300), (0.25, 1750), (1, 1300)], 500, 0.65), (3000, 900, 0.35)],
                                       0.65, 1, [(0, 0.5), (0.3, 1), (1, 0.8)], 0.35, [(0, 0.6), (0.18, 1), (0.6, 0.85), (1, 0.5)], 0.03, 0.4, push=0.9), 0, 1),
                                 (huff(r, 0.7, [((1900, 2600), 700, 1), (4300, 1500, 0.5)], 0.05, 0.6, 38), 0.1, 0.10)),
        "growl": lambda r, i: note(r, 1.1 + 0.15 * i, [(0, 62), (0.5, 74), (1, 58)], [(420, 220, 1), (1050, 320, 0.5), (2400, 700, 0.25)], 0.5, 0.85, 0.8, 0.35,
                                   [(0, 0.4), (0.25, 1), (0.5, 0.65), (0.75, 1), (1, 0.7)], 0.1, 0.35, push=0.6),
        "hurt": lambda r, i: note(r, 0.26 + 0.04 * i, [(0, 430), (0.14, 860 + 50 * i), (0.5, 640), (1, 330)], [([(0, 800), (0.2, 1300), (1, 700)], 380, 1), (2500, 700, 0.5)], 0.25, [(0, 0.3), (0.3, 1), (1, 0.4)], [(0, 0), (0.3, 0.7), (1, 0.3)], 0.65, attack=0.005, release=0.13, push=0.5),
        "death": lambda r, i: mix((note(r, 1.2 + 0.12 * i, [(0, 380), (0.08, 660), (0.3, 520), (0.33, 330), (0.7, 220), (1, 105)], [([(0, 900), (0.1, 1200), (0.5, 650), (1, 400)], 300, 1), (1500, 450, 0.4), (2800, 800, 0.2)],
                                        0.4, [(0, 0.8), (0.3, 1), (0.5, 0.4), (1, 0.9)], [(0, 0.3), (0.3, 1), (0.5, 0.2), (1, 1)], 0.7, [(0, 1), (0.3, 0.9), (0.6, 0.5), (1, 0.15)], 0.006, 0.5, push=0.4), 0, 1),
                                  (huff(r, 0.5, [((800, 450), 350, 1)], 0.12), 0.95, 0.12)),
        "happy": lambda r, i: row(*[(huff(r, 0.3, [((500, 820), 260, 1), (1700, 600, 0.35)], 0.05, 0.9, 21 + i) , 0.05, g) for g in (0.8, 1)]),
    }


def brute():
    """Crusher: slow and enormous. Pulses you could count, a bellow that opens like a door, a grunt, a collapsing groan."""
    chest = [(240, 150, 1.0), (560, 220, 0.6), (1150, 380, 0.3), (2300, 800, 0.12)]

    def opening(lo, hi):
        return [([(0, lo), (0.35, hi), (1, lo * 1.15)], 190, 1.0), ([(0, 750), (0.35, 1150), (1, 800)], 320, 0.5), (2300, 700, 0.18)]
    return {
        "idle": lambda r, i: row((note(r, 0.24, [(0, 74), (1, 56)], chest, 0.4, 0.5, 0.6, 0.5, release=0.14), 0, 1), (huff(r, 0.42 + 0.05 * i, [((430, 280), 220, 1), (1500, 600, 0.2)], 0.09), 0.04, 0.55)),
        "call": lambda r, i: mix((note(r, 1.7 + 0.15 * i, [(0, 47), (0.2, 66), (0.55, 78 + 4 * i), (0.85, 64), (1, 45)], opening(270, 560), 0.22, 0.35, [(0, 0.9), (0.35, 0.3), (0.7, 0.4), (1, 0.9)], 0.42,
                                       [(0, 0.4), (0.3, 0.9), (0.55, 1), (1, 0.4)], 0.12, 0.5, push=0.4), 0, 1),
                                 (note(r, 1.5, [(0, 94), (0.5, 156 + 8 * i), (1, 92)], opening(300, 640), 0.05, 0.1, 0, 1.0, [(0, 0), (0.4, 0.9), (1, 0.1)], 0.3, 0.6), 0.1, 0.35)),
        "roar": lambda r, i: mix((note(r, 1.75 + 0.15 * i, [(0, 52), (0.14, 88 + 4 * i), (0.5, 80), (1, 41)], opening(330, 760), 0.7, 1, 1, 0.22, [(0, 0.5), (0.16, 1), (0.6, 0.9), (1, 0.35)], 0.05, 0.6, push=1.0), 0, 1),
                                 (note(r, 1.3, [(0, 180), (0.2, 270), (1, 130)], [(900, 500, 1), (1900, 700, 0.6)], 0.5, 1, 0.8, 0.5, [(0, 0.3), (0.25, 1), (1, 0.1)], 0.08, 0.6), 0.08, 0.22),
                                 (band(r.standard_normal(n_of(1.5)), 25, 110) * hit(n_of(1.5), 0.15, 1.6), 0.05, 0.35)),
        "growl": lambda r, i: note(r, 1.4 + 0.15 * i, [(0, 29), (0.5, 35), (1, 27)], chest, 0.35, 0.5, 0.7, 0.25, [(0, 0.4), (0.3, 1), (0.6, 0.7), (1, 0.75)], 0.12, 0.45, jitter=0.05, push=0.6),
        "hurt": lambda r, i: note(r, 0.42 + 0.05 * i, [(0, 100), (0.15, 165 + 8 * i), (1, 72)], opening(420, 820), 0.55, 0.9, 0.9, 0.35, attack=0.008, release=0.22, push=0.8),
        "death": lambda r, i: mix((note(r, 2.1 + 0.15 * i, [(0, 120), (0.08, 148), (0.35, 92), (0.7, 60), (1, 30)], [([(0, 600), (0.1, 800), (0.5, 420), (1, 230)], 200, 1), (1050, 350, 0.45), (2200, 800, 0.15)],
                                        0.5, [(0, 0.9), (0.4, 0.5), (1, 0.9)], [(0, 0.7), (0.3, 0.4), (1, 1)], 0.35, [(0, 1), (0.3, 0.8), (0.7, 0.45), (1, 0.12)], 0.02, 0.8, push=0.5), 0, 1),
                                  (huff(r, 0.9, [((480, 220), 200, 1)], 0.2), 1.5, 0.14)),
        "happy": lambda r, i: row((note(r, 0.5, [(0, 58), (0.5, 72), (1, 64)], chest, 0.15, 0.1, 0.3, 0.7, attack=0.1, release=0.25), 0, 0.8), (note(r, 0.6, [(0, 66), (0.5, 92 + 4 * i), (1, 82)], chest, 0.15, 0.1, 0.2, 0.7, attack=0.1, release=0.3), 0.04, 1)),
    }


def tusker():
    """Tusks: everything through the nose. Wet snorts, a brassy blare with a rip at the front, squeals when hurt."""
    nose = [(520, 200, 1.0), (1250, 260, 0.75), (2600, 500, 0.35)]

    def horn(a, b):
        return [([(0, a), (0.2, b), (0.8, b * 0.95), (1, a)], 420, 1.0), (2300, 600, 0.75), (3700, 900, 0.4)]

    def snort(r, d, g=1.0):
        return huff(r, d, [((900, 520), 260, 1), (1900, 500, 0.5), (4200, 1500, 0.15)], 0.008, 0.75, 34 + 6 * g)
    return {
        "idle": lambda r, i: row((snort(r, 0.13), 0, 0.8), (note(r, 0.2 + 0.03 * i, [(0, 98), (0.4, 116), (1, 84)], nose, 0.4, 0.7, 0.4, 0.45, release=0.1, push=0.2), 0.03, 1)),
        "call": lambda r, i: row((note(r, 0.95 + 0.1 * i, [(0, 170), (0.09, 330), (0.2, 415 + 20 * i), (0.75, 395), (1, 250)], horn(800, 1350), 0.18, [(0, 1), (0.15, 0.7), (0.3, 0.15), (0.8, 0.2), (1, 0.8)],
                                       [(0, 0.8), (0.2, 0.2), (0.8, 0), (1, 0.4)], 0.32, attack=0.02, release=0.22, vibrato=0.012, push=0.4), 0, 1), (snort(r, 0.2), 0.03, 0.4)),
        "roar": lambda r, i: mix((note(r, 1.15 + 0.1 * i, [(0, 190), (0.1, 480 + 20 * i), (0.55, 440), (1, 210)], horn(900, 1500), 0.4, 1, [(0, 0.9), (0.4, 0.6), (1, 1)], 0.2, attack=0.015, release=0.3, push=0.9), 0, 1),
                                 (note(r, 0.9, [(0, 95), (0.2, 130), (1, 85)], nose, 0.4, 1, 0.9, 0.3, attack=0.03, release=0.4, push=0.6), 0.05, 0.4)),
        "growl": lambda r, i: row(*[(snort(r, 0.12 + 0.02 * k), 0.06, 0.7 + 0.1 * k) for k in range(2)], (note(r, 0.55 + 0.08 * i, [(0, 66), (1, 58)], nose, 0.45, 0.8, 0.7, 0.35, attack=0.04, release=0.25, push=0.4), 0.05, 1)),
        "hurt": lambda r, i: note(r, 0.36 + 0.04 * i, [(0, 420), (0.15, 960 + 60 * i), (0.6, 780), (1, 460)], [(1400, 500, 1), (2900, 800, 0.7)], 0.35, 1, [(0, 0.2), (0.4, 0.8), (1, 0.6)], 0.4, attack=0.006, release=0.14, push=0.7),
        "death": lambda r, i: row((note(r, 0.5, [(0, 500), (0.1, 900), (1, 380)], [(1300, 500, 1), (2700, 800, 0.6)], 0.4, 1, 0.7, 0.4, attack=0.006, release=0.1, push=0.7), 0, 1),
                                  (note(r, 0.8 + 0.1 * i, [(0, 250), (0.4, 150), (1, 62)], nose, 0.45, 0.8, 0.8, 0.45, [(0, 1), (1, 0.2)], 0.02, 0.45, push=0.3), 0.0, 0.8), (snort(r, 0.35), 0.02, 0.3)),
        "happy": lambda r, i: row(*[(note(r, 0.12, [(0, 110 + 8 * i), (0.5, 170 + 14 * k), (1, 130)], nose, 0.3, 0.4, 0.2, 0.55, release=0.06), 0.05, 0.8 + 0.1 * k) for k in range(3)]),
    }


def grazer():
    """Grazer: a soft low that opens into a wavering bray, a chesty bellow, and a long tired breath."""
    def m(a, b):
        return [([(0, a), (0.35, b), (1, a * 1.3)], 240, 1.0), ([(0, 950), (0.35, 1380), (1, 1100)], 330, 0.5), (2700, 700, 0.16)]
    return {
        "idle": lambda r, i: note(r, 0.55 + 0.07 * i, [(0, 118), (0.5, 140 + 8 * i), (1, 112)], m(290, 460), 0.18, 0.15, 0.1, 0.85, attack=0.08, release=0.25),
        "call": lambda r, i: note(r, 1.25 + 0.12 * i, [(0, 128), (0.25, 196 + 10 * i), (0.7, 184), (1, 122)], m(330, 800), 0.14, [(0, 0.3), (0.3, 0.1), (0.7, 0.25), (1, 0.4)], [(0, 0.4), (0.2, 0), (0.8, 0.05), (1, 0.5)], 0.7,
                                  [(0, 0.5), (0.3, 1), (0.75, 0.85), (1, 0.4)], 0.09, 0.4, [0.035, 0.05, 0.028][i], [8.5, 7.5, 9.5][i], push=0.15),
        "roar": lambda r, i: mix((note(r, 1.35 + 0.1 * i, [(0, 92), (0.2, 168 + 8 * i), (0.6, 150), (1, 80)], m(420, 860), 0.45, 0.8, [(0, 0.8), (0.3, 0.4), (1, 0.9)], 0.4, attack=0.05, release=0.45, push=0.7), 0, 1)),
        "growl": lambda r, i: row((huff(r, 0.32 + 0.04 * i, [((620, 380), 240, 1), (1700, 500, 0.4)], 0.02, 0.55, 26), 0, 1), (note(r, 0.4, [(0, 82), (1, 70)], m(300, 380), 0.35, 0.6, 0.5, 0.6, release=0.2), 0.02, 0.6)),
        "hurt": lambda r, i: note(r, 0.38 + 0.04 * i, [(0, 210), (0.15, 390 + 20 * i), (1, 190)], m(700, 1050), 0.3, [(0, 0.3), (0.3, 0.9), (1, 0.5)], [(0, 0), (0.3, 0.6), (1, 0.5)], 0.5, attack=0.007, release=0.18, vibrato=0.04, rate=11, push=0.4),
        "death": lambda r, i: note(r, 1.5 + 0.12 * i, [(0, 260), (0.07, 340), (0.35, 210), (1, 70)], [([(0, 850), (0.3, 650), (1, 300)], 230, 1), (1250, 380, 0.45), (2600, 800, 0.15)], 0.4, [(0, 0.7), (0.4, 0.3), (1, 0.8)], [(0, 0.5), (0.4, 0.1), (1, 1)], 0.55,
                                   [(0, 1), (0.35, 0.8), (0.7, 0.45), (1, 0.12)], 0.01, 0.6, 0.03, 7, push=0.25),
        "happy": lambda r, i: row((note(r, 0.3, [(0, 140), (0.6, 196 + 10 * i), (1, 180)], m(300, 520), 0.15, 0.1, 0, 0.9, attack=0.05, release=0.13), 0, 0.8), (note(r, 0.42, [(0, 172), (0.5, 236 + 10 * i), (1, 205)], m(320, 620), 0.15, 0.1, 0, 0.9, attack=0.05, release=0.2), 0.02, 1)),
    }


def drifter():
    """Filter mouth: hollow, wet and slow. Bubbling hoots, a song that slides, a moan from somewhere deep."""
    def hollow(f):
        return [(f, 200, 1.0), (f * 2.4, 350, 0.25)]

    def bubbles(r, sec, count, lo, hi):
        out = []
        for _ in range(count):
            f, d = r.uniform(lo, hi), r.uniform(0.03, 0.08)
            n = n_of(d)
            out.append((np.sin(2 * np.pi * np.cumsum(np.linspace(f, f * 1.7, n)) / SR) * hit(n, 0.003, d), r.uniform(0, sec - d), r.uniform(0.3, 1)))
        return mix(*out)
    return {
        "idle": lambda r, i: mix((note(r, 0.42, [(0, 330 + 30 * i), (0.5, 470), (1, 380)], hollow(520), 0.05, 0, 0, 1.5, attack=0.05, release=0.18, vibrato=0.05, rate=11), 0, 1), (bubbles(r, 0.5, 5 + i, 500, 1300), 0.05, 0.3)),
        "call": lambda r, i: mix((note(r, 0.75, [(0, 310), (0.3, 520 + 30 * i), (0.7, 500), (1, 640)], hollow(620), 0.05, 0, 0, 1.4, attack=0.08, release=0.2, vibrato=0.02), 0, 1),
                                 (note(r, 0.95, [(0, 640), (0.2, 700 + 30 * i), (0.6, 430), (1, 350)], hollow(640), 0.05, 0, 0, 1.4, attack=0.08, release=0.45, vibrato=0.03), 0.66, 1), (bubbles(r, 1.5, 7, 500, 1500), 0.1, 0.16)),
        "roar": lambda r, i: mix((note(r, 2.0 + 0.15 * i, [(0, 74), (0.35, 152 + 8 * i), (0.6, 140), (1, 62)], [([(0, 260), (0.4, 560), (1, 300)], 170, 1), (980, 260, 0.35)], 0.12, 0.3, [(0, 0.8), (0.4, 0.15), (1, 0.8)], 0.7, attack=0.18, release=0.7, push=0.35), 0, 1),
                                 (note(r, 1.7, [(0, 222), (0.4, 455), (1, 190)], hollow(560), 0.05, 0, 0, 1.6, [(0, 0), (0.4, 1), (1, 0)], 0.3, 0.7), 0.15, 0.25)),
        "growl": lambda r, i: mix((note(r, 0.8 + 0.1 * i, [(0, 58), (1, 48)], [(300, 130, 1), (720, 220, 0.4)], 0.2, 0.3, 0.6, 0.6, attack=0.05, release=0.3), 0, 1), (bubbles(r, 0.8, 16, 220, 700), 0, 0.5)),
        "hurt": lambda r, i: mix((note(r, 0.3 + 0.03 * i, [(0, 520), (0.2, 900 + 50 * i), (1, 400)], hollow(850), 0.2, 0.6, 0.3, 0.9, attack=0.006, release=0.15, push=0.3), 0, 1), (bubbles(r, 0.25, 6, 700, 1800), 0.05, 0.4)),
        "death": lambda r, i: mix((note(r, 1.5 + 0.1 * i, [(0, 560), (0.1, 760), (0.4, 420), (1, 110)], [([(0, 800), (0.4, 520), (1, 260)], 200, 1), (1500, 400, 0.2)], 0.15, 0.3, [(0, 0), (1, 0.7)], 1.0, [(0, 1), (0.4, 0.7), (1, 0.12)], 0.01, 0.6, 0.03, 6), 0, 1), (bubbles(r, 1.3, 16, 260, 1100), 0.35, 0.35)),
        "happy": lambda r, i: mix(row(*[(note(r, 0.16, [(0, 480 * 1.15 ** k), (1, 690 * 1.12 ** k)], hollow(700), 0.03, 0, 0, 1.5, attack=0.03, release=0.07), 0.02, 0.8) for k in range(3 + i % 2)]), (bubbles(r, 0.5, 7, 800, 2000), 0, 0.25)),
    }


MOUTHS = {"critter": critter, "bird": bird, "hunter": hunter, "brute": brute, "tusker": tusker, "grazer": grazer, "drifter": drifter}
LOUDNESS = {"idle": 0.10, "call": 0.19, "roar": 0.25, "growl": 0.15, "hurt": 0.2, "death": 0.19, "happy": 0.13}


def render():
    """{"voice/<mouth>/<slot><n>": (seed, fn)} for synth.py."""
    out = {}
    for m, (name, make) in enumerate(MOUTHS.items()):
        slots = make()
        for s, slot in enumerate(SLOTS):
            for i in range(VARIANTS):
                def one(r, f=slots[slot], i=i, slot=slot):
                    return rms_to(air(r, band(f(r, i), 25, 15000), 0.3, 0.1), LOUDNESS[slot])
                out[f"voice/{name}/{slot}{i + 1}"] = (2000 + m * 100 + s * 10 + i, one)
    return out
