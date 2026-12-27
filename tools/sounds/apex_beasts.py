"""The other seventeen apexes' voices (apexes.py has the first three, the tools and the slots).

No two share a way of making sound. Animals with a throat each have their own (a boar's grunts, a trunk, a lion's cough,
an elk's bugle, a hawk's split scream); the rest speak with what they are made of: timber and a bell, singing sand,
grinding slate, bowed stone, a furnace, a blade on a whetstone, bone flutes.
"""
import numpy as np

import strikes
from apexes import bellow, boom, breath, bubbles, finish, mud, quicken, rubble, throat, ticks
from dsp import SR, band, curve, drive, far, hit, mix, moving, n_of, norm, ring, swell, wander


# ---- ways of making sound ---------------------------------------------------------------------------------

def reed(rng, sec, pitch, tones, air_=0.15, amp=None, attack=0.05, release=0.3, shiver=0.0, rate=6.0, wide=0.12):
    """A pipe rather than a throat: a few exact overtones [(times the pitch, gain)] and air that follows them."""
    n = n_of(sec)
    f = curve(pitch, n) * (1 + 0.006 * wander(rng, n, 9)) * (1 + curve(shiver, n) * np.sin(2 * np.pi * np.cumsum(curve(rate, n)) / SR))
    phase = 2 * np.pi * np.cumsum(f) / SR
    y = sum(g * np.sin(phase * k + i) for i, (k, g) in enumerate(tones))
    if air_:
        wind = moving(rng.standard_normal(n), lambda q, at: np.exp(-(np.log2(np.maximum(q, 20) / f[min(n - 1, int(at * n))]) / wide) ** 2), 2048)
        y = norm(y, 1) + norm(wind, 1) * air_ * 2
    y = norm(y, 1) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def creak(rng, sec, rate, wood, amp=None, attack=0.02, release=0.1, loose=0.25, decay=0.05):
    """Something under strain slipping in tiny steps, rate steps a second, heard through what it is made of [(Hz, gain)]."""
    n = n_of(sec)
    f = curve(rate, n) * (1 + loose * wander(rng, n, 14))
    k = np.floor(np.cumsum(np.maximum(f, 1)) / SR).astype(int)
    at = np.flatnonzero(np.diff(k, prepend=-1) > 0)
    y = np.zeros(n)
    y[at] = rng.uniform(0.4, 1, len(at)) * np.sign(rng.uniform(-0.3, 1, len(at)))
    m = n_of(0.12)
    t = np.arange(m) / SR
    body = sum(g * np.sin(2 * np.pi * q * t) * 10 ** (-3 * t / (decay * (wood[0][0] / q) ** 0.4)) for q, g in wood)
    size = 1 << int(np.ceil(np.log2(n + m)))
    y = norm(np.fft.irfft(np.fft.rfft(y, size) * np.fft.rfft(body, size), size)[:n], 1) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def chirr(rng, sec, rate, pitch, amp=None, attack=0.01, release=0.08, dry=0.4, sharp=5.0):
    """A row of teeth drawn over an edge: short dry pulses, rate a second, each at pitch."""
    n = n_of(sec)
    u = np.cumsum(curve(rate, n) * (1 + 0.04 * wander(rng, n, 8))) / SR
    pulse = np.exp(-sharp * (u % 1)) * (1 - np.exp(-60 * (u % 1)))
    p = curve(pitch, n)
    tone = np.sin(2 * np.pi * np.cumsum(p) / SR) + 0.5 * np.sin(2 * np.pi * np.cumsum(p * 1.47) / SR)
    lo, hi = float(np.min(p)) * 0.6, float(np.max(p)) * 2.2
    y = norm((tone * (1 - dry) + norm(band(rng.standard_normal(n), lo, hi), 1) * dry * 2) * pulse, 1) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def clang(rng, base, sec=0.9, bright=1.0):
    """Heavy metal struck: tones that agree with nothing."""
    tones = [(1, 1), (1.51, 0.7), (2.34, 0.6 * bright), (3.17, 0.45 * bright), (4.43, 0.35 * bright), (6.1, 0.22 * bright), (8.7, 0.12 * bright)]
    y = ring([(base * k * rng.uniform(0.99, 1.01), g) for k, g in tones], sec, sec * 0.9)
    n = n_of(0.02)
    return mix((y, 0, 1), (band(rng.standard_normal(n), 1500, 9000) * hit(n, 0.0003, 0.018), 0, 0.5 * bright))


def bell(rng, base, sec=2.4):
    return mix((ring([(base * 0.5, 0.7), (base, 1), (base * 1.19, 0.8), (base * 1.5, 0.5), (base * 2, 0.6), (base * 2.76, 0.35), (base * 4.1, 0.15)], sec, sec), 0, 1),
               (clang(rng, base * 2.1, 0.12, 0.6), 0, 0.3))


def bowed(rng, sec, base, amp=None, attack=0.25, release=0.5, bend=1.0, tones=((1, 1), (1.48, 0.8), (2.09, 0.65), (2.93, 0.5), (4.02, 0.3), (5.6, 0.2))):
    """Stone or glass made to sing: tones that swim in and out against one another."""
    n = n_of(sec)
    b = curve(bend, n)
    y = sum(g * (0.55 + 0.45 * wander(rng, n, 5)) * (np.sin(2 * np.pi * np.cumsum(base * k * b) / SR) + 0.7 * np.sin(2 * np.pi * np.cumsum(base * k * b * (1.008 + 0.004 * i)) / SR))
            for i, (k, g) in enumerate(tones))
    y = norm(y, 1) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def grind(rng, sec, weight=1.0, amp=None, attack=0.03, release=0.15, rate=(9, 34)):
    """Slabs dragged over one another: grit and a judder that is never even."""
    n = n_of(sec)
    grains = (rng.random(n) < 0.03) * rng.standard_normal(n) * 4 + rng.standard_normal(n) * 0.5
    y = norm(band(grains, 160 / weight, 1500 / weight), 1) + norm(band(grains, 1500 / weight, 6000), 1) * 0.35
    y *= 0.35 + 0.65 * np.abs(wander(rng, n, rate[1])) * (0.6 + 0.4 * wander(rng, n, rate[0]))
    y = mix((norm(y, 1), 0, 1), (creak(rng, sec, 34, [(210 / weight, 1), (470 / weight, 0.7), (1130 / weight, 0.4)], loose=0.7), 0, 0.8))[:n]
    y = drive(y, 0.5) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def flame(rng, sec, amp=None, attack=0.05, release=0.3, low=90, high=1400):
    """Fire with a draught under it: a flutter, not a hiss, and sparks."""
    n = n_of(sec)
    y = band(rng.standard_normal(n), low, high) * (0.45 + 0.55 * np.abs(wander(rng, n, 24))) + band(rng.standard_normal(n), low * 0.6, 300) * (0.5 + 0.5 * wander(rng, n, 11)) * 1.5
    y = mix((norm(y, 1), 0, 1), (rubble(rng, sec * 0.95, int(26 * sec) + 4, 1400, 6000, None, 0.02), 0, 0.5))
    y = y[:n] if len(y) >= n else np.pad(y, (0, n - len(y)))
    y *= swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def steam(rng, sec, lo=1800, hi=5200, amp=None, attack=0.01, release=0.2):
    return breath(rng, sec, [([(0, lo), (1, hi)], 1600, 1.0), (700, 500, 0.35)], amp=amp, attack=attack, release=release)


def echoes(x, gap, count, keep=0.55, dark=1600):
    """Walls a long way off give it back, each time duller."""
    out, y = [(x, 0, 1.0)], x
    for i in range(1, count + 1):
        y = band(y, 60, dark * 0.75 ** i)
        out.append((y, gap * i * (1 + 0.07 * (i % 2)), keep ** i))
    return mix(*out)


def splash(rng, sec=0.9, size=1.0):
    n = n_of(sec)
    body = band(rng.standard_normal(n), 180 / size, 2400 / size) * hit(n, 0.006, sec * 0.8)
    spray = band(rng.standard_normal(n), 2500, 9000) * curve([(0, 0.2), (0.15, 1), (1, 0)], n) * (0.6 + 0.4 * wander(rng, n, 30))
    return mix((norm(body, 1), 0, 1), (norm(spray, 1), 0.02, 0.35), (bubbles(rng, sec, int(26 * sec), 140, 1100, [(0, 1), (1, 0.2)]), 0.08, 0.5), (boom(rng, 0.6, 110 / size, 42, 0.4), 0, 0.8))


def grunts(make, times, gains=None):
    return mix(*[(make(i), at, gains[i] if gains else 1) for i, at in enumerate(times)])


def back(x):
    return x[::-1].copy()


# ---- Redcrag Ravager: a boar the size of a house. Grunts that shove, a squeal that rips, stone tusks ---------------------

SNOUT = [(330, 180, 1.0), (760, 260, 0.95), (1500, 500, 0.6), (2700, 900, 0.3)]


def grunt(rng, sec=0.24, pitch=88, push=1.6):
    return throat(rng, sec, [(0, pitch * 1.25), (0.3, pitch), (1, pitch * 0.6)], SNOUT, rough=0.9, sub=0.4, sharp=22, breath=0.5, spread=0.06, attack=0.012, release=sec * 0.45, push=push, chest=0.3)


def squeal(rng, sec, top=620, amp=None, end=0.4):
    return throat(rng, sec, [(0, top * 0.55), (0.12, top), (0.5, top * 0.88), (0.75, top * 1.05), (1, top * end)], [(900, 500, 1.0), (1900, 700, 0.9), (3300, 1200, 0.5)],
                  rough=0.75, sub=[(0, 0.2), (0.4, 0.6), (0.6, 0.15), (1, 0.8)], sharp=24, breath=0.3, spread=0.06, amp=amp, attack=0.03, release=sec * 0.25, push=1.8, slope=-0.6)


def ravager_idle(rng, k=1.0):
    return finish(rng, mix((grunt(rng, 0.26, 70 * k, 0.8), 0, 0.8), (breath(rng, 0.7, [(500, 400, 1), (1300, 700, 0.6)], attack=0.05, release=0.5), 0.22, 0.5)), 0.17, 0.4, 0.1)


def ravager_far(rng, k=1.0):
    y = mix((grunts(lambda i: grunt(rng, 0.3, 84 * k), [0, 0.42, 0.8]), 0, 0.8), (squeal(rng, 1.7, 500 * k), 1.2, 1.1), (grunts(lambda i: grunt(rng, 0.34, 72 * k), [0, 0.5]), 3.1, 0.7))
    return finish(rng, far(rng, y, 1600, 2.2, 0.8), 0.19, 1.4, 0.3, 1500, rasp=0.03)


def ravager_roar(rng, k=1.0):
    at = [0, 0.26, 0.48, 0.66, 0.8]
    y = mix((grunts(lambda i: grunt(rng, 0.24, (76 + 9 * i) * k), at, [0.6, 0.7, 0.8, 0.9, 1]), 0, 0.9), (squeal(rng, 1.6, 640 * k), 0.95, 1.2), (bellow(rng, 1.9, [(0, 90), (0.6, 74), (1, 44)], push=1.8), 0.95, 0.9),
            (rubble(rng, 1.2, 40, 160, 2400, [(0, 1), (1, 0.1)], 0.14), 0.98, 0.5), (boom(rng, 1.0, 100, 38, 0.8), 0.96, 0.8))
    return finish(rng, y, 0.36, 1.1, 0.2)


def ravager_light(rng, k=1.0):
    return finish(rng, mix((grunt(rng, 0.2, 120 * k, 2), 0, 1), (grunt(rng, 0.22, 150 * k, 2), 0.2, 1.1), (strikes.crack(rng, 900, 0.05, 2), 0, 0.35)), 0.28, 0.4, 0.1)


def ravager_heavy(rng, k=1.0):
    """Hooves tearing at the ground faster and faster under a squeal that climbs."""
    at = quicken(0, 1.05, 0.24, 0.09)
    y = mix((grunts(lambda i: grunt(rng, 0.17, (74 + 11 * i) * k), at), 0, 1), (squeal(rng, 0.8, 560 * k, amp=[(0, 0.05), (1, 1)], end=1.25), 0.32, 0.65), (rubble(rng, 1.05, 50, 200, 2600, [(0, 0.4), (1, 1)], 0.08), 0, 0.5))
    return finish(rng, y, 0.31, 0.4, 0.1)


def ravager_hurt(rng, k=1.0):
    return finish(rng, mix((squeal(rng, 0.45, 760 * k), 0, 1), (grunt(rng, 0.3, 90 * k), 0.02, 0.8)), 0.31, 0.5, 0.14)


def ravager_death(rng, k=1.0):
    y = mix((squeal(rng, 1.8, 640 * k, end=0.2), 0, 1.1), (bellow(rng, 2.8, [(0, 84), (0.5, 52), (1, 28)], amp=[(0, 1), (0.7, 0.7), (1, 0)], push=1.5), 0.5, 0.9), (grunts(lambda i: grunt(rng, 0.4, (66 - 9 * i) * k, 0.8), [0, 0.6, 1.35], [0.8, 0.6, 0.4]), 2.0, 1),
            (boom(rng, 1.6, 95, 32, 0.9), 3.7, 1.7), (rubble(rng, 1.5, 60, 130, 2600, [(0, 1), (1, 0.05)], 0.2), 3.72, 0.7))
    return finish(rng, y, 0.33, 1.4, 0.2)


def ravager_gore(rng, k=1.0):
    """Tusks through rock, and the furrow running on."""
    y = mix((strikes.swish(rng, 0.2, 260, 1400), 0, 0.6), (boom(rng, 0.7, 130, 44, 0.9), 0.12, 1.2), (grind(rng, 0.9, 1.0, [(0, 1), (0.6, 0.7), (1, 0)]), 0.12, 0.9), (rubble(rng, 0.9, 46, 200, 3200, [(0, 1), (1, 0.1)], 0.12), 0.14, 0.7), (grunt(rng, 0.25, 110 * k), 0.08, 0.7))
    return finish(rng, y, 0.32, 0.7, 0.14)


def ravager_whirl(rng, k=1.0):
    y = mix((strikes.swish(rng, 0.42, 120, 800, 0.7, 0.8), 0, 1.0), (grunt(rng, 0.3, 100 * k), 0.05, 0.7), (boom(rng, 0.8, 120, 36, 1.0), 0.3, 1.4), (strikes.crack(rng, 380, 0.12, 8), 0.3, 0.8))
    return finish(rng, y, 0.32, 0.7, 0.14)


def ravager_kick(rng, k=1.0):
    n = n_of(0.8)
    dust = band(rng.standard_normal(n), 400, 3200) * curve([(0, 0.2), (0.15, 1), (1, 0)], n) * (0.6 + 0.4 * wander(rng, n, 18))
    return finish(rng, mix((boom(rng, 0.5, 120, 50, 0.8), 0, 1), (norm(dust, 1), 0.02, 0.9), (rubble(rng, 0.7, 40, 300, 3500, [(0, 1), (1, 0.1)], 0.07), 0.05, 0.8), (grunt(rng, 0.2, 105 * k), 0, 0.6)), 0.29, 0.5, 0.12)


# ---- Old Rime: a trunk. Brass that cracks with age, and a wheeze between ----------------------------------------------

def trumpet(rng, sec, top, amp=None, end=0.7, start=0.6, rough=0.3, attack=0.03):
    return throat(rng, sec, [(0, top * start), (0.1, top), (0.45, top * 1.04), (0.75, top * 0.93), (1, top * end)], [([(0, 700), (0.25, 1300), (1, 800)], 500, 1.0), (2300, 800, 0.8), (3700, 1300, 0.4)],
                  rough=[(0, rough), (0.6, rough), (1, rough * 2.6)], sub=[(0, 0.05), (0.7, 0.15), (1, 0.7)], sharp=30, breath=0.12, spread=0.014, amp=amp, attack=attack, release=sec * 0.22, push=1.5, slope=0.3)


def rime_idle(rng, k=1.0):
    return finish(rng, mix((breath(rng, 1.1, [([(0, 300), (0.5, 700), (1, 260)], 260, 1), (1500, 500, 0.3)], attack=0.4, release=0.5), 0, 1), (creak(rng, 0.9, [(0, 26), (1, 14)], [(180, 1), (420, 0.5)]), 0.1, 0.35)), 0.15, 0.7, 0.15)


def rime_far(rng, k=1.0):
    y = mix((trumpet(rng, 1.3, 300 * k), 0, 0.9), (trumpet(rng, 2.2, 360 * k, end=0.55), 1.5, 1), (bellow(rng, 2.0, [(0, 40), (0.5, 52), (1, 34)]), 3.6, 0.6))
    return finish(rng, far(rng, y, 1500, 2.8, 0.85), 0.19, 1.8, 0.32, 1400, rasp=0.02)


def rime_roar(rng, k=1.0):
    y = mix((breath(rng, 0.7, [([(0, 300), (1, 1100)], 400, 1)], amp=[(0, 0.2), (1, 1)], attack=0.2, release=0.05), 0, 0.5), (trumpet(rng, 0.5, 330 * k, end=0.95), 0.6, 1.0), (trumpet(rng, 1.9, 460 * k), 1.12, 1.25), (trumpet(rng, 1.9, 307 * k), 1.14, 0.7),
            (bellow(rng, 2.0, [(0, 62), (1, 36)], push=1.4), 1.1, 0.8), (boom(rng, 1.1, 90, 32, 0.8), 1.12, 0.8))
    return finish(rng, y, 0.36, 1.4, 0.25, 1700)


def rime_light(rng, k=1.0):
    return finish(rng, mix((trumpet(rng, 0.4, 420 * k, start=0.8, end=1.1, attack=0.01), 0, 1), (breath(rng, 0.35, [(900, 600, 1)], attack=0.005), 0, 0.5)), 0.28, 0.4, 0.12)


def rime_heavy(rng, k=1.0):
    """A great drawn breath, ticking frost, and the trunk's note straining up."""
    y = mix((strikes.crack(rng, 520, 0.09, 3), 0, 0.7), (breath(rng, 1.1, [([(0, 260), (1, 1900)], 380, 1), ([(0, 700), (1, 3600)], 700, 0.5)], amp=[(0, 0.35), (1, 1)], attack=0.03, release=0.03), 0, 1.0),
            (throat(rng, 1.1, [(0, 90 * k), (0.6, 150 * k), (1, 270 * k)], [([(0, 400), (1, 1300)], 300, 1), (2300, 800, 0.4)], rough=0.4, sub=0.4, sharp=28, amp=[(0, 0.7), (1, 1)], attack=0.02, release=0.04, push=1.2, slope=-0.5), 0, 0.9),
            (ticks(rng, quicken(0.2, 1.05, 0.13, 0.03), lambda i: 1500 + 90 * i, 0.025), 0, 0.5))
    return finish(rng, y, 0.31, 0.5, 0.12)


def rime_hurt(rng, k=1.0):
    return finish(rng, mix((trumpet(rng, 0.5, 560 * k, start=1.1, end=0.5, rough=0.6, attack=0.01), 0, 1), (bellow(rng, 0.5, 60), 0, 0.5)), 0.31, 0.6, 0.16)


def rime_death(rng, k=1.0):
    y = mix((trumpet(rng, 1.5, 420 * k, end=0.5, rough=0.5), 0, 1.1), (trumpet(rng, 2.0, 250 * k, amp=[(0, 0.9), (1, 0.2)], end=0.35, rough=0.7), 1.5, 0.8), (bellow(rng, 3.2, [(0, 54), (0.5, 38), (1, 24)], amp=[(0, 0.8), (0.8, 0.7), (1, 0)]), 0.5, 0.7),
            (boom(rng, 2.0, 80, 27, 0.9), 3.6, 1.9), (breath(rng, 1.6, [([(0, 800), (1, 220)], 300, 1)], amp=[(0, 0.8), (1, 0)], release=1), 4.0, 0.5), (rubble(rng, 1.2, 40, 500, 5000, [(0, 1), (1, 0.05)], 0.08), 3.65, 0.4))
    return finish(rng, y, 0.33, 1.7, 0.24, 1600)


def rime_plough(rng, k=1.0):
    y = mix((boom(rng, 0.7, 110, 38, 0.9), 0, 1.1), (grind(rng, 1.5, 1.3, [(0, 0.8), (0.3, 1), (1, 0)]), 0.02, 1.0), (strikes.swish(rng, 1.3, 700, 3800, 0.4, 0.9), 0, 0.5), (trumpet(rng, 0.7, 300 * k), 0.05, 0.5))
    return finish(rng, y, 0.32, 0.8, 0.16)


def rime_blast(rng, k=1.0):
    n = n_of(1.6)
    howl = moving(rng.standard_normal(n), lambda f, at: np.exp(-(np.log2(np.maximum(f, 20) / (520 + 500 * np.sin(3.1 * at))) / 0.22) ** 2) + 0.5 * np.exp(-(np.log2(np.maximum(f, 20) / 2600) / 0.8) ** 2), 2048)
    y = mix((norm(howl, 1) * swell(n, 0.06, 0.7), 0, 1.4), (trumpet(rng, 1.1, 260 * k, rough=0.6), 0, 0.55), (ticks(rng, sorted(rng.uniform(0.1, 1.4, 26)), lambda i: rng.uniform(2200, 5200), 0.02), 0, 0.35))
    return finish(rng, y, 0.31, 0.9, 0.18, 2200)


def rime_stomp(rng, k=1.0):
    y = mix((boom(rng, 1.5, 92, 27, 1.0), 0, 2.0), (strikes.crack(rng, 300, 0.12, 8), 0.01, 0.7), (rubble(rng, 1.1, 50, 300, 4600, [(0, 1), (1, 0.05)], 0.1), 0.04, 0.5), (creak(rng, 0.9, [(0, 60), (1, 14)], [(330, 1), (880, 0.7), (1900, 0.4)]), 0.08, 0.35))
    return finish(rng, y, 0.36, 1.0, 0.18, 1600)


# ---- Nightbellow: the cave answers. Clicks that search for you, a bellow that comes back off the walls ----------------------

HOLLOW = [([(0, 230), (0.4, 420), (1, 240)], 150, 1.0), ([(0, 620), (0.4, 940), (1, 600)], 260, 0.8), (1900, 700, 0.3)]


def sonar(rng, times, f=3200):
    return ticks(rng, times, lambda i: f * rng.uniform(0.96, 1.04), 0.012)


def moan(rng, sec, pitch, push=1.3, amp=None):
    return throat(rng, sec, pitch, HOLLOW, rough=0.45, sub=[(0, 0.6), (0.3, 0.15), (1, 0.7)], sharp=20, breath=0.2, spread=0.03, amp=amp, attack=0.05, release=sec * 0.35, push=push, chest=0.45)


def bellow_idle(rng, k=1.0):
    return finish(rng, echoes(mix((sonar(rng, quicken(0, 0.5, 0.11, 0.05)), 0, 1), (moan(rng, 0.7, [(0, 50 * k), (1, 40 * k)], 0.5), 0.1, 0.5)), 0.27, 3, 0.5, 5000), 0.15, 0.9, 0.2, 2600)


def bellow_far(rng, k=1.0):
    y = echoes(moan(rng, 2.0, [(0, 60 * k), (0.2, 104 * k), (0.7, 92 * k), (1, 50 * k)]), 0.85, 4, 0.62, 1500)
    return finish(rng, far(rng, y, 1100, 3.0, 0.9), 0.19, 2.2, 0.4, 1100, rasp=0.02)


def bellow_roar(rng, k=1.0):
    y = mix((sonar(rng, quicken(0, 0.7, 0.1, 0.014)), 0, 1.1), (moan(rng, 1.7, [(0, 84 * k), (0.12, 150 * k), (0.6, 132 * k), (1, 58 * k)], 2.0), 0.75, 1.3), (moan(rng, 1.7, [(0, 60), (1, 38)], 1.6), 0.76, 0.6), (rubble(rng, 1.4, 34, 200, 2600, [(0, 0.2), (0.4, 1), (1, 0.1)], 0.12), 1.0, 0.35))
    return finish(rng, echoes(y, 0.42, 3, 0.5, 2200), 0.35, 2.0, 0.3, 1600)


def bellow_light(rng, k=1.0):
    return finish(rng, mix((sonar(rng, quicken(0, 0.3, 0.03, 0.016), 3600 * k), 0, 1.8), (moan(rng, 0.36, [(0, 130 * k), (1, 100 * k)], 1.6), 0.06, 0.9)), 0.27, 0.6, 0.18)


def bellow_heavy(rng, k=1.0):
    """Clicks that close in until they are one tone, and the bellow's own first note swelling behind them."""
    y = mix((sonar(rng, quicken(0, 1.08, 0.13, 0.009), 2900), 0, 1.6), (moan(rng, 1.1, [(0, 54 * k), (0.7, 82 * k), (1, 128 * k)], 1.2, [(0, 0.55), (1, 1)]), 0, 1))
    return finish(rng, y, 0.31, 0.6, 0.15, 1800)


def bellow_hurt(rng, k=1.0):
    return finish(rng, echoes(mix((moan(rng, 0.5, [(0, 230 * k), (0.3, 180 * k), (1, 84 * k)], 1.9), 0, 1), (sonar(rng, [0, 0.03, 0.07], 4200), 0, 0.8)), 0.3, 2, 0.4), 0.3, 0.9, 0.2)


def bellow_death(rng, k=1.0):
    y = mix((moan(rng, 1.6, [(0, 150 * k), (0.2, 170 * k), (1, 80 * k)], 1.9), 0, 1.1), (moan(rng, 2.6, [(0, 82 * k), (0.5, 56 * k), (1, 28 * k)], 1.2, [(0, 1), (1, 0.2)]), 1.4, 0.9), (boom(rng, 1.8, 85, 28, 0.9), 3.6, 1.6),
            (rubble(rng, 2.2, 50, 140, 2600, [(0, 1), (1, 0.05)], 0.2), 3.65, 0.6), (sonar(rng, quicken(3.9, 6.0, 0.12, 0.6)), 0, 0.7))
    return finish(rng, echoes(y, 0.5, 3, 0.45, 2000), 0.32, 2.2, 0.3, 1500)


def bellow_rake(rng, k=1.0):
    y = mix((strikes.swish(rng, 0.24, 400, 2400), 0, 0.8), *[(grind(rng, 0.28, 0.6), 0.08 + 0.05 * i, 0.6) for i in range(3)], (strikes.tear(rng, 0.14), 0.1, 0.8), (moan(rng, 0.4, [(0, 140 * k), (1, 90 * k)], 1.6), 0.02, 0.7))
    return finish(rng, y, 0.3, 0.8, 0.2)


def bellow_stones(rng, k=1.0):
    y = mix((boom(rng, 0.8, 140, 46, 1.0), 0, 1.3), (strikes.crack(rng, 340, 0.12, 9), 0, 0.9), (rubble(rng, 0.9, 40, 200, 3200, [(0, 1), (1, 0.05)], 0.13), 0.02, 0.8))
    return finish(rng, echoes(y, 0.33, 2, 0.35, 1500), 0.3, 1.1, 0.22, 1800)


def bellow_dark(rng, k=1.0):
    """In the dark, now and then until it comes: a breath, and two clicks aimed at you."""
    return finish(rng, mix((moan(rng, 0.45, [(0, 70 * k), (1, 96 * k)], 1.2), 0, 1), (sonar(rng, [0.02, 0.09, 0.15]), 0, 1.4)), 0.28, 0.7, 0.2)


# ---- Wreckback: a drowned ship that walks. Timbers, chain, and its bell ----------------------------------------------

HULL = [(150, 1.0), (340, 0.8), (610, 0.6), (1240, 0.35), (2300, 0.15)]


def timber(rng, sec, rate, amp=None):
    return creak(rng, sec, rate, HULL, amp, attack=0.03, release=sec * 0.25, loose=0.45, decay=0.07)


def chain(rng, sec, count, gain=1.0):
    return mix(*[(clang(rng, rng.uniform(900, 2100), 0.12, 0.8), at, gain * rng.uniform(0.3, 1)) for at in sorted(rng.uniform(0, sec, count))])


def hollow(rng, sec, pitch, amp=None, push=1.2):
    """Wind and water in the hull, forced out as a voice."""
    return throat(rng, sec, pitch, [(130, 70, 1.0), (290, 110, 0.9), (540, 170, 0.55), (1150, 350, 0.25)], rough=0.55, sub=0.3, sharp=14, breath=0.6, spread=0.045, amp=amp, attack=0.08, release=sec * 0.35, push=push, chest=0.3)


def wreck_idle(rng, k=1.0):
    return finish(rng, mix((timber(rng, 1.2, [(0, 22 * k), (0.5, 38 * k), (1, 16 * k)]), 0, 1), (ticks(rng, [0.3, 0.37, 0.8, 0.86], lambda i: 700 + 60 * i, 0.03), 0, 0.6)), 0.16, 0.7, 0.16)


def wreck_far(rng, k=1.0):
    y = mix((bell(rng, 330 * k, 2.6), 0, 1), (bell(rng, 330 * k, 3.2), 1.5, 0.9), (hollow(rng, 2.6, [(0, 46), (0.4, 66), (1, 42)]), 1.8, 0.9), (timber(rng, 1.6, [(0, 30), (1, 12)]), 2.6, 0.6))
    return finish(rng, far(rng, y, 1700, 2.6, 0.8), 0.18, 1.8, 0.3, 1500, rasp=0.02)


def wreck_roar(rng, k=1.0):
    y = mix((timber(rng, 1.0, [(0, 24), (1, 95)], [(0, 0.5), (1, 1)]), 0, 0.9), (chain(rng, 0.9, 12), 0.1, 0.45), (hollow(rng, 2.3, [(0, 60 * k), (0.15, 104 * k), (0.6, 90 * k), (1, 44 * k)], push=2.2), 0.95, 1.5),
            (bell(rng, 247 * k, 2.4), 0.96, 0.7), (strikes.crack(rng, 260, 0.14, 12), 0.95, 0.8), (timber(rng, 1.8, [(0, 85), (1, 18)]), 1.2, 0.7), (boom(rng, 1.2, 90, 32, 0.8), 0.95, 0.9))
    return finish(rng, y, 0.35, 1.3, 0.22, 1800)


def wreck_light(rng, k=1.0):
    return finish(rng, mix((ticks(rng, [0, 0.055, 0.11, 0.3], lambda i: 640 * k, 0.05), 0, 1.8), (timber(rng, 0.4, [(0, 60 * k), (1, 130 * k)]), 0, 1)), 0.28, 0.4, 0.12)


def wreck_heavy(rng, k=1.0):
    """The bell once, then planks bending further than planks go."""
    y = mix((bell(rng, 392 * k, 1.1), 0, 0.8), (timber(rng, 1.1, [(0, 18), (0.6, 60), (1, 190)], [(0, 0.7), (1, 1)]), 0, 1.3), (hollow(rng, 1.1, [(0, 44), (1, 82)], [(0, 0.4), (1, 1)]), 0, 0.8), (chain(rng, 0.9, 9), 0.15, 0.35))
    return finish(rng, y, 0.31, 0.5, 0.12, 1900)


def wreck_hurt(rng, k=1.0):
    return finish(rng, mix((strikes.crack(rng, 330 * k, 0.12, 9), 0, 1.1), (hollow(rng, 0.5, [(0, 150 * k), (1, 70 * k)], push=1.9), 0, 1), (timber(rng, 0.45, [(0, 120), (1, 30)]), 0.04, 0.8)), 0.31, 0.6, 0.16)


def wreck_death(rng, k=1.0):
    n = 5
    y = mix((hollow(rng, 2.6, [(0, 118 * k), (0.2, 104 * k), (1, 34 * k)], push=1.9), 0, 1.2), (timber(rng, 3.0, [(0, 90), (0.5, 40), (1, 8)]), 0.3, 1.0), *[(strikes.crack(rng, rng.uniform(200, 420), 0.14, 9), 0.7 + 0.55 * i, 0.7) for i in range(n)],
            (boom(rng, 1.8, 90, 30, 0.9), 3.3, 1.7), (rubble(rng, 1.6, 60, 160, 2400, [(0, 1), (1, 0.05)], 0.2), 3.32, 0.8), (chain(rng, 1.2, 14), 3.35, 0.4), (bell(rng, 294 * k, 3.0), 4.3, 0.6))
    return finish(rng, y, 0.32, 1.6, 0.22, 1700)


def wreck_door(rng, k=1.0):
    y = mix((timber(rng, 0.3, [(0, 60), (1, 150)]), 0, 0.8), (boom(rng, 0.9, 130, 40, 0.9), 0.26, 1.6), (strikes.crack(rng, 280, 0.14, 8), 0.26, 1.0), (chain(rng, 0.4, 6), 0.3, 0.4))
    return finish(rng, y, 0.33, 0.8, 0.16)


def wreck_anchor(rng, k=1.0):
    y = mix((chain(rng, 0.6, 22), 0, 0.7), (strikes.swish(rng, 0.7, 120, 900, 0.65, 0.8), 0, 1.0), (clang(rng, 190 * k, 1.3), 0.62, 1.0), (boom(rng, 0.9, 120, 36, 0.9), 0.62, 1.4), (chain(rng, 0.4, 7), 0.7, 0.4))
    return finish(rng, y, 0.33, 0.8, 0.15)


def wreck_barrel(rng, k=1.0):
    y = mix(*[(mix((boom(rng, 0.45, 150, 58, 0.8), 0, 1), (ring([(230 * k, 1), (520 * k, 0.6), (980, 0.3)], 0.2, 0.16), 0, 0.7)), 0.13 * i, 1.0) for i in range(3)], (rubble(rng, 0.7, 20, 180, 900, None, 0.16), 0.2, 0.6))
    return finish(rng, y, 0.31, 0.6, 0.14)


def wreck_break(rng, k=1.0):
    return finish(rng, mix((strikes.crack(rng, 380 * k, 0.12, 14), 0, 1.2), (boom(rng, 0.4, 150, 60, 0.8), 0, 0.8), (rubble(rng, 0.6, 28, 350, 2600, [(0, 1), (1, 0.05)], 0.1), 0.02, 0.8)), 0.29, 0.5, 0.14)


def wreck_claw(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.12, 700, 2600), 0, 0.5), (ticks(rng, [0.08], lambda i: 900 * k, 0.08), 0, 2.0), (strikes.crack(rng, 760 * k, 0.09, 4), 0.08, 1), (boom(rng, 0.25, 190, 80, 0.7), 0.08, 0.7)), 0.29, 0.4, 0.12)


def wreck_shell(rng, k=1.0):
    return finish(rng, mix((grind(rng, 0.4, 1.0), 0, 0.7), (boom(rng, 0.7, 120, 44, 0.8), 0.33, 1.3), (ring([(170, 1), (410, 0.7), (760, 0.4)], 0.35, 0.3), 0.33, 0.9), (timber(rng, 0.5, [(0, 70), (1, 20)]), 0.4, 0.7)), 0.3, 0.6, 0.15)


# ---- Dunesting Tyrant: the dune hums before it moves. Singing sand, and jaws like dry wood -------------------------------

def sand(rng, sec, amp=None, attack=0.05, release=0.3, lo=1600, hi=7500):
    n = n_of(sec)
    y = norm(band((rng.random(n) < 0.25) * rng.standard_normal(n), lo, hi), 1) * (0.65 + 0.35 * wander(rng, n, 12)) * swell(n, attack, release)
    return y if amp is None else y * curve(amp, n)


def dune(rng, sec, pitch=88, amp=None, attack=0.3, release=0.6):
    """What a real dune does when it slides: every grain hums the same note."""
    y = reed(rng, sec, pitch, [(1, 1), (2, 0.85), (3, 0.6), (4, 0.4), (5, 0.25), (7, 0.12)], 0.5, amp, attack, release, wide=0.2)
    n = len(y)
    return drive(y, 0.5) * (0.75 + 0.25 * wander(rng, n, 7))


def rattle(rng, sec, rate, amp=None):
    return chirr(rng, sec, rate, 2300, amp, dry=0.8, sharp=7)


def clack(rng, k=1.0):
    return mix((ring([(780 * k, 1), (1730 * k, 0.7), (3100 * k, 0.4)], 0.09, 0.06), 0, 1), (strikes.thud(rng, 0.12, 240, 90, 1500), 0, 0.8), (strikes.crack(rng, 900 * k, 0.05, 2), 0, 0.6))


def rasp(rng, sec, pitch, amp=None, push=1.8):
    """Its voice: air through dry plates, hardly a note."""
    return throat(rng, sec, pitch, [(420, 260, 1.0), (980, 380, 0.9), (2100, 800, 0.6), (3900, 1500, 0.3)], rough=1.1, sub=0.5, sharp=24, breath=0.8, throats=2, spread=0.09, amp=amp, attack=0.02, release=sec * 0.3, push=push, shake=0.4, rate=41)


def dune_idle(rng, k=1.0):
    return finish(rng, mix((clack(rng, k), 0, 0.8), (clack(rng, 1.15 * k), 0.13, 0.6), (rattle(rng, 0.7, [(0, 30), (1, 12)]), 0.25, 0.5)), 0.15, 0.4, 0.1)


def dune_far(rng, k=1.0):
    y = mix((dune(rng, 4.2, [(0, 70 * k), (0.4, 92 * k), (0.8, 88 * k), (1, 62 * k)], [(0, 0.2), (0.5, 1), (1, 0.3)], 1.0, 1.4), 0, 1.2), (sand(rng, 3.4, [(0, 0.2), (0.6, 1), (1, 0)]), 0.4, 0.25), (rattle(rng, 1.2, [(0, 16), (1, 34)]), 3.4, 0.5))
    return finish(rng, far(rng, y, 1900, 2.0, 0.7), 0.18, 1.2, 0.22, 1700, rasp=0.02)


def dune_roar(rng, k=1.0):
    y = mix((dune(rng, 2.6, [(0, 60), (0.35, 104 * k), (1, 70)], [(0, 0.3), (0.4, 1), (1, 0.3)], 0.3, 0.8), 0, 0.9), (rattle(rng, 0.9, [(0, 14), (1, 60)], [(0, 0.4), (1, 1)]), 0, 0.9), (rasp(rng, 1.7, [(0, 110), (0.15, 175 * k), (0.6, 150 * k), (1, 70)], push=2.2), 0.9, 1.3),
            *[(clack(rng, 0.8), at, 1.0) for at in (0.88, 1.02, 2.55, 2.68)], (sand(rng, 1.8, [(0, 1), (1, 0.1)]), 0.9, 0.45), (boom(rng, 0.8, 110, 42, 0.8), 0.9, 0.8))
    return finish(rng, y, 0.35, 0.9, 0.16)


def dune_light(rng, k=1.0):
    return finish(rng, mix((clack(rng, 1.1 * k), 0, 1.2), (clack(rng, 1.3 * k), 0.1, 1.1), (rattle(rng, 0.34, 62 * k), 0.08, 0.9)), 0.27, 0.3, 0.09)


def dune_heavy(rng, k=1.0):
    """The rattle in its tail runs up until it sings, over the dune's own hum."""
    y = mix((clack(rng, 0.8 * k), 0, 1.2), (rattle(rng, 1.1, [(0, 14 * k), (0.6, 40 * k), (1, 105 * k)], [(0, 0.8), (1, 1)]), 0, 1.3), (dune(rng, 1.1, [(0, 72), (1, 138)], [(0, 0.5), (1, 1)], 0.05, 0.03), 0, 0.9))
    return finish(rng, y, 0.3, 0.3, 0.09)


def dune_hurt(rng, k=1.0):
    return finish(rng, mix((rasp(rng, 0.42, [(0, 260 * k), (1, 110 * k)]), 0, 1.1), (strikes.crack(rng, 700, 0.08, 5), 0, 0.8), (rattle(rng, 0.3, 70), 0.1, 0.5)), 0.31, 0.4, 0.12)


def dune_death(rng, k=1.0):
    y = mix((rasp(rng, 1.6, [(0, 190 * k), (0.2, 210 * k), (1, 74)], push=2.0), 0, 1.1), (rattle(rng, 3.0, [(0, 60), (0.5, 24), (1, 4)], [(0, 1), (1, 0.4)]), 0.6, 0.8), (rasp(rng, 1.8, [(0, 84), (1, 34)], [(0, 0.8), (1, 0)], 1.2), 1.7, 0.7),
            (boom(rng, 1.3, 100, 36, 0.8), 3.2, 1.5), (sand(rng, 3.0, [(0, 1), (0.4, 0.5), (1, 0)], 0.02, 1.5), 3.2, 0.9), (dune(rng, 2.8, [(0, 84), (1, 52)], [(0, 1), (1, 0)], 0.2, 1.4), 3.3, 0.6))
    return finish(rng, y, 0.32, 1.1, 0.16)


def dune_sting(rng, k=1.0):
    """The tail comes over, and the point goes in."""
    y = mix((rattle(rng, 0.2, 90), 0, 0.6), (strikes.swish(rng, 0.2, 700, 4200, 0.8), 0, 1.0), (strikes.crack(rng, 1000 * k, 0.07, 3), 0.16, 1.0), (boom(rng, 0.5, 170, 52, 0.8), 0.16, 1.2), (sand(rng, 0.6, [(0, 1), (1, 0)], 0.01), 0.17, 0.6))
    return finish(rng, y, 0.31, 0.4, 0.11)


def dune_clamp(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.1, 500, 2000), 0, 0.5), (clack(rng, 0.62 * k), 0.07, 1.7), (strikes.crack(rng, 420 * k, 0.12, 7), 0.07, 1.0), (boom(rng, 0.4, 150, 55, 0.7), 0.07, 0.9)), 0.31, 0.4, 0.11)


def dune_sand(rng, k=1.0):
    """Into the sand or out of it."""
    return finish(rng, mix((sand(rng, 1.1, [(0, 1), (0.3, 0.8), (1, 0)], 0.02, 0.6, 700, 6000), 0, 1.1), (boom(rng, 1.0, 105, 36, 0.8), 0, 1.4), (dune(rng, 0.9, [(0, 100 * k), (1, 64)], None, 0.03, 0.5), 0.02, 0.7)), 0.32, 0.6, 0.12)


def dune_swim(rng, k=1.0):
    return finish(rng, mix((sand(rng, 0.45, None, 0.12, 0.25, 500, 4000), 0, 1), (dune(rng, 0.45, 78 * k, None, 0.1, 0.25), 0, 0.8)), 0.24, 0.3, 0.1)


# ---- Rootcrown Hart: an old stag's bugle, a thin whistle over a roar, and wood -----------------------------------------

def bugle(rng, sec, top, amp=None, end=0.5):
    pitch = [(0, top * 0.35), (0.12, top * 0.6), (0.3, top), (0.7, top * 1.02), (0.85, top * 0.8), (1, top * end)]
    whistle = reed(rng, sec, pitch, [(1, 1), (2, 0.3), (3, 0.12)], 0.35, amp, 0.08, sec * 0.2, shiver=0.012, rate=7)
    under = throat(rng, sec, [(0, 70), (0.3, 118), (0.7, 112), (1, 58)], [(300, 160, 1), (720, 240, 0.9), (1500, 500, 0.4)], rough=0.6, sub=0.35, sharp=20, breath=0.3, spread=0.04, amp=amp, attack=0.06, release=sec * 0.3, push=1.7)
    return mix((whistle, 0, 0.75), (under, 0, 0.75))


def bough(rng, sec, rate, amp=None):
    """Living wood bending."""
    return creak(rng, sec, rate, [(240, 1), (530, 0.8), (1090, 0.5), (2150, 0.25)], amp, release=sec * 0.3, loose=0.6, decay=0.035)


def leaves(rng, sec, amp=None):
    n = n_of(sec)
    y = norm(band((rng.random(n) < 0.05) * rng.standard_normal(n), 2200, 9000), 1) * (0.5 + 0.5 * np.abs(wander(rng, n, 16))) * swell(n, 0.06, sec * 0.4)
    return y if amp is None else y * curve(amp, n)


def bark(rng, k=1.0, sec=0.3):
    return throat(rng, sec, [(0, 150 * k), (0.25, 210 * k), (1, 90 * k)], [(480, 220, 1), (1150, 380, 0.8), (2200, 700, 0.3)], rough=0.7, sub=0.4, sharp=22, breath=0.35, spread=0.05, attack=0.012, release=sec * 0.4, push=1.9)


def hart_idle(rng, k=1.0):
    return finish(rng, mix((bough(rng, 0.9, [(0, 16 * k), (1, 30 * k)]), 0, 0.9), (breath(rng, 0.7, [(700, 400, 1)], attack=0.1, release=0.4), 0.2, 0.6), (leaves(rng, 0.8), 0.1, 0.4)), 0.15, 0.6, 0.14)


def hart_far(rng, k=1.0):
    y = mix((bugle(rng, 2.6, 980 * k), 0, 1), (bark(rng, 0.7, 0.4), 2.9, 0.6), (bark(rng, 0.66, 0.4), 3.4, 0.5), (bark(rng, 0.6, 0.45), 3.95, 0.4))
    return finish(rng, far(rng, y, 2400, 2.6, 0.8), 0.18, 1.7, 0.3, 1900, rasp=0.02)


def hart_roar(rng, k=1.0):
    y = mix((bough(rng, 0.9, [(0, 14), (1, 80)], [(0, 0.5), (1, 1)]), 0, 0.8), (bark(rng, 0.8), 0.35, 0.7), (bark(rng, 0.95), 0.62, 0.9), (bugle(rng, 2.0, 1240 * k), 0.95, 1.4), (bellow(rng, 1.9, [(0, 84), (1, 46)], push=1.8), 0.96, 0.6), (leaves(rng, 1.8), 1.0, 0.4),
            (strikes.crack(rng, 300, 0.12, 9), 0.95, 0.6))
    return finish(rng, y, 0.34, 1.3, 0.24, 2200)


def hart_light(rng, k=1.0):
    return finish(rng, mix((bark(rng, 1.25 * k, 0.32), 0, 1.2), (strikes.crack(rng, 620, 0.07, 4), 0.02, 0.6), (reed(rng, 0.34, [(0, 900 * k), (1, 1500 * k)], [(1, 1), (2, 0.3)], 0.4, None, 0.02, 0.1), 0.02, 0.35)), 0.28, 0.4, 0.12)


def hart_heavy(rng, k=1.0):
    """Roots straining, and the whistle climbing out of hearing."""
    y = mix((strikes.crack(rng, 420, 0.1, 7), 0, 0.9), (bough(rng, 1.1, [(0, 18), (0.6, 55), (1, 150)], [(0, 0.8), (1, 1)]), 0, 1.2), (reed(rng, 1.1, [(0, 420 * k), (0.6, 900 * k), (1, 1900 * k)], [(1, 1), (2, 0.35), (3, 0.15)], 0.4, [(0, 0.35), (1, 1)], 0.03, 0.04, 0.01), 0, 0.8),
            (bellow(rng, 1.1, [(0, 50), (1, 92)], amp=[(0, 0.5), (1, 1)]), 0, 0.6))
    return finish(rng, y, 0.3, 0.5, 0.12, 2200)


def hart_hurt(rng, k=1.0):
    return finish(rng, mix((bark(rng, 1.6 * k, 0.42), 0, 1.1), (reed(rng, 0.4, [(0, 1900 * k), (1, 700 * k)], [(1, 1), (2, 0.3)], 0.4, None, 0.01, 0.2), 0, 0.5), (strikes.crack(rng, 520, 0.09, 6), 0, 0.7)), 0.3, 0.5, 0.14)


def hart_death(rng, k=1.0):
    y = mix((bugle(rng, 2.3, 1150 * k, end=0.2), 0, 1.2), (bough(rng, 2.6, [(0, 60), (0.6, 28), (1, 7)]), 1.2, 1.0), *[(strikes.crack(rng, 260 + 40 * i, 0.14, 10), 2.2 + 0.4 * i, 0.7) for i in range(3)], (boom(rng, 1.6, 90, 32, 0.9), 3.6, 1.6),
            (rubble(rng, 1.3, 50, 260, 3500, [(0, 1), (1, 0.05)], 0.12), 3.62, 0.7), (leaves(rng, 2.4, [(0, 1), (1, 0)]), 3.7, 0.7), (reed(rng, 1.6, [(0, 520), (1, 300)], [(1, 1), (2, 0.2)], 0.8, [(0, 0.6), (1, 0)], 0.3, 0.9), 4.1, 0.3))
    return finish(rng, y, 0.32, 1.6, 0.22, 2000)


def hart_toss(rng, k=1.0):
    y = mix((strikes.swish(rng, 0.34, 200, 1500, 0.7, 0.7), 0, 1), (strikes.crack(rng, 380, 0.12, 8), 0.2, 1), (boom(rng, 0.6, 140, 46, 0.9), 0.2, 1.1), (leaves(rng, 0.7), 0.22, 0.6), (bark(rng, k, 0.3), 0.05, 0.8))
    return finish(rng, y, 0.31, 0.6, 0.14)


def hart_roots(rng, k=1.0):
    """A row of roots breaking out of the ground."""
    return finish(rng, mix((boom(rng, 0.6, 125, 44, 0.9), 0, 1.0), (bough(rng, 0.6, [(0, 190 * k), (1, 40 * k)]), 0, 1.0), *[(strikes.crack(rng, rng.uniform(320, 620), 0.1, 6), 0.03 + 0.06 * i, 0.7) for i in range(5)], (rubble(rng, 0.6, 26, 200, 2200, [(0, 1), (1, 0.1)], 0.1), 0.04, 0.6)), 0.3, 0.6, 0.14)


def hart_leaves(rng, k=1.0):
    return finish(rng, mix((leaves(rng, 0.7), 0, 1.0), (strikes.swish(rng, 0.45, 900, 4600, 0.5), 0, 0.8), *[(strikes.tear(rng, 0.09), 0.05 + 0.06 * i, 0.5) for i in range(5)]), 0.25, 0.5, 0.14)


# ---- Screeback: slate on slate. No clean note anywhere in it --------------------------------------------------------

def huff(rng, sec, pitch, amp=None, push=1.6):
    """A blunt throat behind stone plates."""
    return throat(rng, sec, pitch, [(210, 110, 1.0), (470, 170, 0.9), (880, 300, 0.45), (2600, 900, 0.18)], rough=1.0, sub=0.55, sharp=14, breath=0.7, throats=2, spread=0.08, amp=amp, attack=0.03, release=sec * 0.4, push=push, chest=0.35)


def slab(rng, base=260, sec=0.3):
    return mix((ring([(base, 1), (base * 1.71, 0.8), (base * 2.83, 0.6), (base * 4.4, 0.35)], sec, sec * 0.55), 0, 1), (strikes.crack(rng, base * 2, 0.08, 4), 0, 0.8), (boom(rng, 0.4, 150, 55, 0.7), 0, 0.7))


def scree_idle(rng, k=1.0):
    return finish(rng, mix((grind(rng, 0.8, 1.0 / k, None, 0.15, 0.4), 0, 0.8), (huff(rng, 0.5, 58 * k, push=0.6), 0.5, 0.6)), 0.16, 0.5, 0.12)


def scree_far(rng, k=1.0):
    y = mix((slab(rng, 200 * k), 0, 0.8), (grind(rng, 1.6, 1.3, [(0, 0.3), (0.5, 1), (1, 0.2)], 0.3, 0.6), 0.2, 0.9), (huff(rng, 1.5, [(0, 52 * k), (0.4, 74 * k), (1, 40 * k)]), 1.5, 1.1), (rubble(rng, 2.2, 34, 160, 2200, [(0, 1), (1, 0.1)], 0.15), 2.6, 0.6))
    return finish(rng, far(rng, y, 1500, 2.4, 0.8), 0.19, 1.6, 0.3, 1400, rasp=0.02)


def scree_roar(rng, k=1.0):
    y = mix(*[(slab(rng, (170 + 34 * i) * k), 0.13 * i, 0.55 + 0.09 * i) for i in range(6)], (huff(rng, 2.0, [(0, 74 * k), (0.15, 112 * k), (0.6, 96 * k), (1, 44 * k)], push=2.3), 0.85, 1.5), (grind(rng, 2.0, 1.2, [(0, 1), (1, 0.2)]), 0.85, 0.7), (rubble(rng, 1.8, 60, 150, 3000, [(0, 1), (1, 0.05)], 0.15), 0.9, 0.55), (boom(rng, 1.2, 95, 34, 0.9), 0.85, 1.0))
    return finish(rng, y, 0.35, 1.2, 0.2, 1900)


def scree_light(rng, k=1.0):
    return finish(rng, mix((slab(rng, 420 * k, 0.16), 0, 1.1), (slab(rng, 520 * k, 0.16), 0.12, 1.1), (huff(rng, 0.32, 104 * k, push=2), 0.12, 0.9)), 0.28, 0.4, 0.11)


def scree_heavy(rng, k=1.0):
    """Plates locking down one after another, faster and higher, over a long grind."""
    at = quicken(0, 1.05, 0.2, 0.045)
    y = mix(*[(slab(rng, (230 + 32 * i) * k, 0.14), t, 0.8) for i, t in enumerate(at)], (grind(rng, 1.1, 1.0, [(0, 0.5), (1, 1)], 0.02, 0.04), 0, 0.9), (huff(rng, 1.1, [(0, 46), (1, 92)], [(0, 0.4), (1, 1)]), 0, 0.7))
    return finish(rng, y, 0.31, 0.4, 0.1)


def scree_hurt(rng, k=1.0):
    return finish(rng, mix((strikes.crack(rng, 460 * k, 0.12, 10), 0, 1.2), (huff(rng, 0.5, [(0, 170 * k), (1, 70 * k)], push=2), 0, 1), (rubble(rng, 0.5, 18, 400, 3500, None, 0.07), 0.05, 0.5)), 0.31, 0.5, 0.13)


def scree_death(rng, k=1.0):
    y = mix((huff(rng, 2.2, [(0, 130 * k), (0.2, 110 * k), (1, 36 * k)], push=2.0), 0, 1.2), (grind(rng, 2.8, 1.4, [(0, 1), (1, 0.2)]), 0.6, 0.8), *[(slab(rng, 420 - 45 * i, 0.3), 1.2 + 0.3 * i, 0.7) for i in range(6)], (boom(rng, 2.0, 85, 28, 1.0), 3.3, 1.9),
            (rubble(rng, 3.0, 120, 110, 3000, [(0, 1), (0.4, 0.5), (1, 0.03)], 0.22), 3.32, 1.0))
    return finish(rng, y, 0.33, 1.5, 0.2, 1700)


def scree_roll(rng, k=1.0):
    n = n_of(1.0)
    turn = 0.45 + 0.55 * np.sin(2 * np.pi * np.cumsum(np.linspace(5, 9, n)) / SR) ** 2
    y = mix((band(rng.standard_normal(n), 45, 420) * turn * swell(n, 0.08, 0.3), 0, 2.0), (grind(rng, 1.0, 1.3) * turn, 0, 0.8), (rubble(rng, 0.9, 40, 180, 2400, None, 0.1), 0, 0.5))
    return finish(rng, y, 0.31, 0.6, 0.14, 1700)


def scree_slates(rng, k=1.0):
    y = mix(*[(slab(rng, rng.uniform(420, 760) * k, 0.2), 0.045 * i, 0.7) for i in range(6)], (strikes.swish(rng, 0.45, 700, 3600, 0.4), 0.05, 0.9), (huff(rng, 0.3, 110, push=1.8), 0, 0.6))
    return finish(rng, y, 0.3, 0.6, 0.13)


def scree_slam(rng, k=1.0):
    y = mix((boom(rng, 1.3, 105, 32, 1.0), 0, 1.7), (slab(rng, 190 * k, 0.4), 0, 0.9), (rubble(rng, 1.3, 70, 130, 3000, [(0, 1), (1, 0.05)], 0.17), 0.02, 0.9), (grind(rng, 0.8, 1.2, [(0, 1), (1, 0)]), 0.03, 0.7))
    return finish(rng, y, 0.34, 0.9, 0.16, 1700)


# ---- Stillwarden: there is no air on Hush. Nothing breathes; stone sings, close to your bones ----------------------------

def pulse(rng, base=58, sec=0.7):
    """Felt through the ground."""
    n = n_of(sec)
    return drive(np.sin(2 * np.pi * np.cumsum(base * (1 + 0.5 * np.exp(-np.arange(n) / SR * 18))) / SR), 0.9) * hit(n, 0.012, sec * 1.3)


def warden_idle(rng, k=1.0):
    return finish(rng, mix((bowed(rng, 1.6, 185 * k, None, 0.6, 0.8), 0, 1), (pulse(rng, 60, 0.4), 0.2, 0.4)), 0.14, 1.2, 0.25, 3000, rasp=0)


def warden_far(rng, k=1.0):
    y = mix((pulse(rng), 0, 1), (pulse(rng), 0.45, 0.8), (bowed(rng, 4.2, 147 * k, [(0, 0.2), (0.6, 1), (1, 0.3)], 1.2, 1.6, [(0, 1), (0.6, 1.06), (1, 0.94)]), 0.6, 1.1), (pulse(rng), 4.3, 0.9), (pulse(rng), 4.75, 0.7))
    return finish(rng, far(rng, y, 2200, 3.0, 0.7), 0.17, 2.0, 0.3, 2200, rasp=0)


def warden_roar(rng, k=1.0):
    """A chord of stone that swells and slips, broken by three blows."""
    y = mix((back(bowed(rng, 1.0, 208 * k, None, 0.05, 0.9)), 0, 0.8), (bowed(rng, 2.4, 208 * k, [(0, 1), (1, 0.4)], 0.01, 1.2, [(0, 1.12), (0.3, 1.0), (1, 0.84)]), 1.0, 1.3), (bowed(rng, 2.4, 139 * k, None, 0.01, 1.2, [(0, 1), (1, 0.8)]), 1.0, 0.9),
            *[(pulse(rng, 54, 0.9), 1.0 + 0.55 * i, 1.4 - 0.25 * i) for i in range(3)], (strikes.crack(rng, 540, 0.12, 6), 1.0, 0.7), (creak(rng, 2.0, [(0, 90), (1, 20)], [(480, 1), (1290, 0.7), (2700, 0.4)]), 1.05, 0.45))
    return finish(rng, y, 0.33, 2.0, 0.28, 3000, rasp=0.02)


def warden_light(rng, k=1.0):
    return finish(rng, mix((clang(rng, 520 * k, 0.4, 0.5), 0, 0.9), (bowed(rng, 0.42, 620 * k, None, 0.01, 0.15, [(0, 1), (1, 1.2)]), 0, 0.9), (pulse(rng, 80, 0.25), 0, 0.7)), 0.25, 0.6, 0.16, 3500, rasp=0)


def warden_heavy(rng, k=1.0):
    """Two notes a hair apart, drawing up and beating quicker until they hurt."""
    y = mix((pulse(rng, 60, 0.4), 0, 1.0), (bowed(rng, 1.12, 165 * k, [(0, 0.6), (1, 1)], 0.02, 0.04, [(0, 1), (0.6, 1.5), (1, 2.6)]), 0, 1.0), (bowed(rng, 1.12, 172 * k, [(0, 0.3), (1, 1)], 0.02, 0.04, [(0, 1), (0.6, 1.53), (1, 2.75)]), 0, 0.9),
            (ticks(rng, quicken(0.3, 1.08, 0.16, 0.03), lambda i: 1900 + 60 * i, 0.02), 0, 0.5))
    return finish(rng, y, 0.28, 0.6, 0.14, 3500, rasp=0)


def warden_hurt(rng, k=1.0):
    return finish(rng, mix((strikes.crack(rng, 880 * k, 0.12, 9), 0, 1.0), (clang(rng, 410 * k, 0.6, 0.6), 0, 0.8), (bowed(rng, 0.6, 480 * k, None, 0.01, 0.4, [(0, 1.4), (1, 0.8)]), 0, 0.8)), 0.28, 0.9, 0.2, 3500, rasp=0)


def warden_death(rng, k=1.0):
    y = mix((bowed(rng, 3.6, 262 * k, [(0, 1), (0.8, 0.7), (1, 0)], 0.02, 1.0, [(0, 1.2), (0.3, 1), (1, 0.4)]), 0, 1.1), (bowed(rng, 3.6, 175 * k, [(0, 1), (1, 0)], 0.02, 1.0, [(0, 1), (1, 0.42)]), 0.05, 0.8), *[(strikes.crack(rng, 760 - 90 * i, 0.14, 8), 0.7 + 0.55 * i, 0.7) for i in range(5)],
            (boom(rng, 1.8, 80, 27, 0.9), 3.5, 1.7), (rubble(rng, 1.8, 70, 300, 5200, [(0, 1), (1, 0.03)], 0.1), 3.52, 0.8), *[(pulse(rng, 50, 0.7), 4.3 + 0.75 * i, 0.8 - 0.25 * i) for i in range(3)])
    return finish(rng, y, 0.31, 2.2, 0.28, 2800, rasp=0.02)


def warden_stilt(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.14, 500, 2800, 0.8), 0, 0.5), (boom(rng, 0.5, 160, 50, 0.7), 0.08, 1.2), (clang(rng, 330 * k, 0.6, 0.5), 0.08, 0.9), (strikes.crack(rng, 760, 0.08, 4), 0.08, 0.7)), 0.3, 0.8, 0.18, 3000, rasp=0.03)


def warden_step(rng, k=1.0):
    return finish(rng, mix((boom(rng, 1.4, 85, 28, 0.8), 0, 1.7), (bowed(rng, 1.0, 156 * k, None, 0.005, 0.8, [(0, 1.1), (1, 0.8)]), 0, 0.8), (rubble(rng, 0.9, 40, 400, 5000, [(0, 1), (1, 0.05)], 0.06), 0.03, 0.5)), 0.33, 1.0, 0.18, 2200, rasp=0.03)


def warden_lantern(rng, k=1.0):
    return finish(rng, mix((bowed(rng, 1.2, 440 * k, [(0, 0.4), (0.3, 1), (1, 0.3)], 0.15, 0.6), 0, 1), (pulse(rng, 70, 0.4), 0, 0.8), (pulse(rng, 70, 0.4), 0.4, 0.7)), 0.25, 1.4, 0.25, 4000, rasp=0)


# ---- The Keeper: a furnace that walks. A bellows for breath, iron for a voice -------------------------------------------

def iron(rng, sec, pitch, amp=None, push=1.8):
    """A plate dragged until it groans."""
    y = throat(rng, sec, pitch, [(310, 60, 1.0), (467, 70, 0.9), (725, 90, 0.8), (1183, 120, 0.6), (1870, 160, 0.45), (2960, 260, 0.3)], rough=0.35, sub=0.2, sharp=30, breath=0.12, spread=0.02, amp=amp, attack=0.05, release=sec * 0.3, push=push, slope=0.2)
    return y


def keeper_idle(rng, k=1.0):
    return finish(rng, mix((flame(rng, 1.1, [(0, 0.2), (0.5, 1), (1, 0.1)], 0.4, 0.5), 0, 1), (clang(rng, 620 * k, 0.3, 0.4), 0.55, 0.25)), 0.15, 0.6, 0.12)


def keeper_far(rng, k=1.0):
    y = mix(*[(clang(rng, 262 * k, 1.6, 0.8), at, g) for at, g in ((0, 0.9), (0.62, 0.7), (1.24, 1))], (iron(rng, 2.2, [(0, 48), (0.4, 72 * k), (1, 44)]), 1.7, 1.0), (flame(rng, 2.0, [(0, 0.3), (0.5, 1), (1, 0)], 0.5, 1), 1.8, 0.5))
    return finish(rng, far(rng, y, 1900, 2.4, 0.75), 0.18, 1.6, 0.28, 1700, rasp=0.02)


def keeper_roar(rng, k=1.0):
    y = mix((flame(rng, 0.8, [(0, 0.2), (1, 1)], 0.3, 0.05), 0, 0.7), (clang(rng, 196 * k, 2.2), 0.8, 1.0), (clang(rng, 277 * k, 1.8), 0.82, 0.6), (iron(rng, 2.0, [(0, 70), (0.12, 118 * k), (0.6, 104 * k), (1, 48)], push=2.4), 0.8, 1.4), (flame(rng, 2.0, [(0, 1), (1, 0.1)], 0.02, 0.8), 0.8, 1.2), (boom(rng, 1.2, 95, 34, 0.9), 0.8, 1.0))
    return finish(rng, y, 0.35, 1.3, 0.2, 2200)


def keeper_light(rng, k=1.0):
    return finish(rng, mix((clang(rng, 560 * k, 0.4), 0, 1.0), (clang(rng, 700 * k, 0.35), 0.14, 1.0), (flame(rng, 0.4, None, 0.01, 0.2), 0, 0.7)), 0.27, 0.4, 0.11)


def keeper_heavy(rng, k=1.0):
    """The bellows opened: fire drawn up to a howl, and iron ringing faster."""
    at = quicken(0, 1.05, 0.26, 0.07)
    y = mix(*[(clang(rng, (300 + 28 * i) * k, 0.3, 0.8), t, 0.7) for i, t in enumerate(at)], (flame(rng, 1.12, [(0, 0.4), (1, 1)], 0.02, 0.04, 120, 2200), 0, 1.1), (iron(rng, 1.12, [(0, 46), (0.6, 70), (1, 125)], [(0, 0.5), (1, 1)]), 0, 0.9))
    return finish(rng, y, 0.31, 0.4, 0.1)


def keeper_hurt(rng, k=1.0):
    return finish(rng, mix((clang(rng, 360 * k, 0.6), 0, 1.1), (iron(rng, 0.45, [(0, 190 * k), (1, 84 * k)], push=2), 0, 1.0), (steam(rng, 0.3), 0.04, 0.4)), 0.3, 0.6, 0.14)


def keeper_death(rng, k=1.0):
    y = mix((iron(rng, 3.0, [(0, 130 * k), (0.2, 112 * k), (1, 30 * k)], push=2.0), 0, 1.2), (flame(rng, 3.4, [(0, 1), (0.6, 0.5), (1, 0)], 0.05, 1.4), 0, 0.8), *[(clang(rng, 330 - 38 * i, 0.9), 0.8 + 0.45 * i, 0.6) for i in range(5)], (boom(rng, 1.8, 85, 28, 1.0), 3.4, 1.7),
            *[(clang(rng, rng.uniform(180, 620), 0.8), 3.4 + 0.11 * i, 0.5) for i in range(7)], (steam(rng, 2.4, 3200, 1200, [(0, 1), (1, 0)], 0.02, 1.5), 3.6, 0.6))
    return finish(rng, y, 0.32, 1.6, 0.2, 2000)


def keeper_hammer(rng, k=1.0):
    return finish(rng, mix((clang(rng, 240 * k, 1.0), 0, 1.2), (boom(rng, 0.7, 140, 42, 0.9), 0, 1.3), (rubble(rng, 0.4, 16, 2500, 7000, [(0, 1), (1, 0.1)], 0.03), 0.02, 0.6)), 0.32, 0.6, 0.13)


def keeper_forge(rng, k=1.0):
    y = mix((clang(rng, 200 * k, 0.8), 0, 0.8), (boom(rng, 0.7, 125, 40, 0.9), 0, 1.1), (flame(rng, 1.4, [(0, 1), (0.6, 0.7), (1, 0)], 0.01, 0.6, 80, 1800), 0.02, 1.3), (rubble(rng, 1.1, 40, 300, 3200, [(0, 1), (1, 0.1)], 0.09), 0.05, 0.6))
    return finish(rng, y, 0.32, 0.7, 0.14)


def keeper_quench(rng, k=1.0):
    return finish(rng, mix((splash(rng, 0.6, 1.1), 0, 0.7), (steam(rng, 1.7, 4200, 1300, [(0, 1), (0.4, 0.6), (1, 0)], 0.01, 0.9), 0.03, 1.3), (clang(rng, 300 * k, 0.8, 0.5), 0, 0.5), (bubbles(rng, 1.0, 40, 200, 1400, [(0, 1), (1, 0.1)]), 0.05, 0.6)), 0.29, 0.8, 0.14, 3500)


# ---- Highwing: two throats at once, as a hawk has. A scream with an edge, and air under great wings -----------------------

def screech(rng, sec, top, amp=None, end=0.5, attack=0.02):
    n = n_of(sec)
    pitch = [(0, top * 0.8), (0.08, top), (0.4, top * 0.93), (1, top * end)]
    one = throat(rng, sec, pitch, [(1700, 900, 1.0), (3300, 1200, 0.9), (5200, 1800, 0.4), (700, 300, 0.4)], rough=0.55, sub=[(0, 0), (0.5, 0.35), (1, 0.7)], sharp=26, breath=0.35, throats=1, amp=amp, attack=attack, release=sec * 0.3, push=1.7, slope=0.4)
    two = throat(rng, sec, [(t, f * 1.27) for t, f in pitch], [(1900, 900, 1.0), (3700, 1300, 0.8)], rough=0.7, sharp=26, breath=0.3, throats=1, amp=amp, attack=attack, release=sec * 0.3, push=1.7, slope=0.4)
    return mix((one, 0, 1), (two, 0.006, 0.6), (norm(band(one ** 2 - np.mean(one ** 2), 80, 500), 1) * swell(n, 0.02, 0.1), 0, 0.35))


def wing(rng, sec=0.5, size=1.0):
    n = n_of(sec)
    y = band(rng.standard_normal(n), 60 / size, 700 / size) * curve([(0, 0), (0.35, 1), (0.6, 0.5), (1, 0)], n)
    return mix((norm(y, 1), 0, 1.2), (strikes.swish(rng, sec, 200 / size, 1100 / size, 0.4, 0.7), 0, 0.8))


def highwing_idle(rng, k=1.0):
    return finish(rng, mix((ticks(rng, [0, 0.07, 0.15, 0.34], lambda i: 1700 * k, 0.03), 0, 1), (screech(rng, 0.3, 620 * k, [(0, 0.4), (1, 0.2)]), 0.4, 0.35), (wing(rng, 0.4), 0.2, 0.4)), 0.14, 0.6, 0.14, 3000)


def highwing_far(rng, k=1.0):
    y = mix((screech(rng, 1.4, 1250 * k), 0, 1), (screech(rng, 1.9, 1400 * k, end=0.4), 1.7, 1))
    return finish(rng, far(rng, y, 3000, 3.0, 0.85), 0.16, 2.0, 0.35, 2400, rasp=0.02)


def highwing_roar(rng, k=1.0):
    y = mix((wing(rng, 0.55, 1.3), 0, 1.0), (wing(rng, 0.5, 1.3), 0.45, 1.2), (screech(rng, 0.35, 1100 * k), 0.5, 0.7), (screech(rng, 1.8, 1500 * k), 0.95, 1.3), (bellow(rng, 1.7, [(0, 120), (1, 66)], push=2.0), 0.95, 0.55), (wing(rng, 0.7, 1.6), 0.95, 1.2), (wing(rng, 0.6, 1.5), 1.6, 0.9))
    return finish(rng, y, 0.32, 1.6, 0.26, 2800)


def highwing_light(rng, k=1.0):
    return finish(rng, mix((screech(rng, 0.3, 1700 * k, end=1.15, attack=0.006), 0, 1), (wing(rng, 0.35), 0, 0.8)), 0.25, 0.4, 0.12, 3000)


def highwing_heavy(rng, k=1.0):
    """Wings beating quicker, wind rising round them, and a keen that climbs."""
    at = quicken(0, 1.0, 0.3, 0.1)
    n = n_of(1.12)
    wind = moving(rng.standard_normal(n), lambda f, a: np.exp(-(np.log2(np.maximum(f, 20) / (420 * 5 ** a)) / 0.3) ** 2), 2048)
    y = mix(*[(wing(rng, 0.26, 1.2), t, 0.9) for t in at], (norm(wind, 1) * np.linspace(0.3, 1, n), 0, 0.9), (screech(rng, 1.1, 900 * k, [(0, 0.35), (1, 1)], end=2.0), 0, 0.7))
    return finish(rng, y, 0.29, 0.4, 0.12, 3000)


def highwing_hurt(rng, k=1.0):
    return finish(rng, mix((screech(rng, 0.42, 1900 * k, end=0.45, attack=0.005), 0, 1.1), (wing(rng, 0.4), 0.03, 0.9)), 0.28, 0.6, 0.16, 3000)


def highwing_death(rng, k=1.0):
    y = mix((screech(rng, 1.9, 1500 * k, end=0.25), 0, 1.1), *[(wing(rng, 0.35 + 0.05 * i, 1.2), 1.0 + 0.36 * i, 1.0 - 0.1 * i) for i in range(5)], (strikes.swish(rng, 1.0, 2200, 300, 0.5, 0.6), 2.4, 0.7), (boom(rng, 1.3, 105, 36, 0.8), 3.3, 1.5), (leaves(rng, 1.8, [(0, 1), (1, 0)]), 3.35, 0.5), (screech(rng, 0.8, 600 * k, [(0, 0.5), (1, 0)], end=0.5), 3.9, 0.35))
    return finish(rng, y, 0.3, 1.6, 0.24, 2600)


def highwing_gale(rng, k=1.0):
    n = n_of(1.0)
    blow = band(rng.standard_normal(n), 90, 1600) * curve([(0, 0.1), (0.2, 1), (1, 0)], n) * (0.7 + 0.3 * wander(rng, n, 15))
    return finish(rng, mix((wing(rng, 0.6, 1.8), 0, 1.4), (norm(blow, 1), 0.08, 1.1), (boom(rng, 0.6, 90, 40, 0.3), 0.12, 0.8)), 0.32, 0.8, 0.16, 2200)


def highwing_feathers(rng, k=1.0):
    y = mix((wing(rng, 0.35), 0, 0.7), *[(strikes.swish(rng, 0.2, 1500, 5800, 0.6), 0.03 * i, 0.5) for i in range(5)], *[(ring([(2600 * k * u, 1), (4100 * u, 0.5)], 0.09, 0.07), 0.2 + 0.035 * i, 0.35) for i, u in enumerate(rng.uniform(0.85, 1.2, 6))])
    return finish(rng, y, 0.27, 0.5, 0.14, 3500)


def highwing_dive(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.8, 500, 3400, 0.8, 0.6), 0, 1.2), (screech(rng, 0.8, 1300 * k, [(0, 0.4), (1, 1)], end=1.3), 0, 0.9)), 0.28, 0.7, 0.16, 3000)


# ---- Goldenreap: blades. A whetstone, a dry chirr in the wheat, then nothing at all ---------------------------------------

def whet(rng, sec=0.45, pitch=1900, up=True):
    """A long blade drawn over stone: it hisses, then rings."""
    n = n_of(sec)
    f = np.linspace(0.75, 1.25, n) if up else np.linspace(1.25, 0.8, n)
    scrape = moving(rng.standard_normal(n), lambda q, at: np.exp(-(np.log2(np.maximum(q, 20) / (pitch * 1.9 * f[min(n - 1, int(at * n))])) / 0.5) ** 2)) * (0.6 + 0.4 * np.abs(wander(rng, n, 90)))
    tone = sum(g * np.sin(2 * np.pi * np.cumsum(pitch * m * (0.97 + 0.03 * f)) / SR) for m, g in ((1, 1), (1.503, 0.6), (2.27, 0.45), (3.4, 0.2)))
    return mix((norm(scrape, 1) * swell(n, 0.03, 0.06), 0, 0.9), (norm(tone, 1) * np.linspace(0.05, 1, n) ** 1.5 * swell(n, 0.05, 0.02), 0, 0.35), (ring([(pitch, 1), (pitch * 1.503, 0.6), (pitch * 2.27, 0.45)], 0.7, 0.6), sec - 0.02, 0.35))


def mantis_voice(rng, sec, amp=None, rate=46, pitch=1150):
    """A chirr low enough to come from something taller than you, with a hum in its chest."""
    n = n_of(sec)
    hum = throat(rng, sec, [(0, 96), (0.4, 128), (1, 82)], [(520, 160, 1.0), (1180, 260, 0.9), (2500, 600, 0.5)], rough=0.3, sub=0.2, sharp=30, breath=0.2, throats=2, spread=0.05, attack=0.03, release=sec * 0.25, push=1.4, slope=0, shake=0.85, rate=rate)
    y = mix((chirr(rng, sec, rate, pitch, None, 0.03, sec * 0.25, 0.5), 0, 0.9), (hum, 0, 0.8))[:n]
    return y if amp is None else y * curve(amp, len(y))


def mantis_idle(rng, k=1.0):
    return finish(rng, mix((ticks(rng, [0, 0.09, 0.5, 0.57, 0.64], lambda i: 1300 * k, 0.022), 0, 1), (mantis_voice(rng, 0.4, rate=26, pitch=900 * k), 0.15, 0.5)), 0.14, 0.3, 0.08, 3500)


def mantis_far(rng, k=1.0):
    y = mix((whet(rng, 0.9, 1250 * k), 0, 0.8), (whet(rng, 0.9, 1400 * k), 1.35, 0.9), (mantis_voice(rng, 2.2, [(0, 0.3), (0.6, 1), (1, 0.2)], [(0, 18), (1, 40)], 950 * k), 2.6, 1.1))
    return finish(rng, far(rng, y, 3200, 2.2, 0.7), 0.16, 1.4, 0.24, 2600, rasp=0.02)


def mantis_roar(rng, k=1.0):
    y = mix((whet(rng, 0.45, 1300 * k), 0, 0.8), (whet(rng, 0.45, 1550 * k), 0.42, 0.9), (mantis_voice(rng, 2.0, [(0, 1), (0.6, 0.9), (1, 0.2)], [(0, 74), (1, 30)], 1350 * k), 0.95, 1.4), (rasp(rng, 1.6, [(0, 190), (0.15, 260 * k), (1, 110)], push=2), 0.95, 0.7), (leaves(rng, 1.8), 0.95, 0.5), (boom(rng, 0.8, 110, 44, 0.6), 0.95, 0.6))
    return finish(rng, y, 0.32, 1.0, 0.18, 3000)


def mantis_light(rng, k=1.0):
    return finish(rng, mix((whet(rng, 0.22, 2300 * k), 0, 1.2), (ticks(rng, [0, 0.05], lambda i: 1500, 0.03), 0, 1.0), (mantis_voice(rng, 0.3, rate=80), 0.04, 0.6)), 0.25, 0.3, 0.09, 3500)


def mantis_heavy(rng, k=1.0):
    """Blade over blade, quicker, and the chirr tightening to a single line."""
    at = quicken(0, 0.95, 0.27, 0.12)
    y = mix(*[(whet(rng, 0.2, (1250 + 170 * i) * k), t, 0.8) for i, t in enumerate(at)], (mantis_voice(rng, 1.12, [(0, 0.5), (1, 1)], [(0, 22), (1, 130)], [(0, 900 * k), (1, 1900 * k)]), 0, 1.1))
    return finish(rng, y[:n_of(1.16)], 0.28, 0.3, 0.08, 3500)


def mantis_hurt(rng, k=1.0):
    return finish(rng, mix((mantis_voice(rng, 0.4, rate=95, pitch=1900 * k), 0, 1.1), (strikes.crack(rng, 1100, 0.07, 5), 0, 0.9), (rasp(rng, 0.35, [(0, 330 * k), (1, 170)]), 0, 0.6)), 0.29, 0.4, 0.12, 3500)


def mantis_death(rng, k=1.0):
    y = mix((rasp(rng, 1.3, [(0, 300 * k), (0.2, 270), (1, 110)], push=2), 0, 0.9), (mantis_voice(rng, 3.0, [(0, 1), (0.5, 0.7), (1, 0.1)], [(0, 80), (0.5, 26), (1, 4)], [(0, 1500), (1, 700)]), 0.2, 1.2), (whet(rng, 0.7, 1500, False), 2.4, 0.7), (clang(rng, 700, 0.8, 0.8), 3.1, 0.5),
            (boom(rng, 1.0, 105, 40, 0.7), 3.2, 1.3), (leaves(rng, 1.8, [(0, 1), (1, 0)]), 3.2, 0.8), (ticks(rng, quicken(3.7, 5.2, 0.12, 0.5), lambda i: 1000, 0.03), 0, 0.7))
    return finish(rng, y, 0.3, 1.1, 0.16, 3000)


def mantis_scythe(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.16, 1200, 5200, 0.6), 0, 1.1), (ring([(1750 * k, 1), (2630 * k, 0.6), (3980 * k, 0.45)], 0.5, 0.42), 0.09, 0.4), (strikes.tear(rng, 0.12), 0.08, 0.8), (boom(rng, 0.25, 170, 80, 0.5), 0.09, 0.5)), 0.28, 0.4, 0.12, 4000)


def mantis_mow(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.42, 400, 3200, 0.55, 0.7), 0, 1.3), *[(strikes.tear(rng, 0.07), 0.1 + 0.03 * i, 0.6) for i in range(7)], (ring([(1180 * k, 1), (1770 * k, 0.6), (2690, 0.4)], 0.5, 0.42), 0.2, 0.35), (leaves(rng, 0.6), 0.12, 0.6), (boom(rng, 0.4, 130, 55, 0.5), 0.2, 0.7)), 0.3, 0.5, 0.12, 3500)


def mantis_leap(rng, k=1.0):
    return finish(rng, mix((leaves(rng, 0.6), 0, 0.8), (chirr(rng, 0.55, [(0, 40), (1, 75)], 480 * k, None, 0.02, 0.25, 0.7, 3), 0, 1.2), (strikes.swish(rng, 0.4, 300, 1500), 0, 0.8)), 0.26, 0.4, 0.1, 3000)


# ---- Tidecrown Elder: older than speech. Long gliding songs under the water, and no hurry ---------------------------------

def song(rng, sec, pitch, amp=None, attack=0.2, push=0.7):
    y = reed(rng, sec, pitch, [(1, 1), (2, 0.7), (3, 0.5), (4, 0.22), (5.02, 0.16), (6.9, 0.08)], 0.12, None, attack, sec * 0.35, shiver=[(0, 0), (0.5, 0.01), (1, 0.02)], rate=5)
    low = reed(rng, sec, [(t, f * 0.5) for t, f in pitch] if not isinstance(pitch, (int, float)) else pitch * 0.5, [(1, 1), (2, 0.6), (3, 0.4)], 0.1, None, attack, sec * 0.35)
    y = drive(mix((y, 0, 1), (low, 0, 0.6)), push)
    return y if amp is None else y * curve(amp, len(y))


def wet(rng, y, dark=2600):
    """Heard under water."""
    return echoes(band(y, 50, dark), 0.09, 4, 0.5, 2400)


def knocks(rng, times, k=1.0):
    return mix(*[(ring([(310 * k, 1), (640 * k, 0.6), (1450 * k, 0.4)], 0.07, 0.05), t, 1) for t in times])


def elder_idle(rng, k=1.0):
    return finish(rng, wet(rng, mix((song(rng, 1.4, [(0, 170 * k), (0.6, 225 * k), (1, 200 * k)]), 0, 0.8), (bubbles(rng, 1.0, 14, 200, 900), 0.3, 0.4))), 0.14, 1.4, 0.25, 2200, rasp=0)


def elder_far(rng, k=1.0):
    y = mix((song(rng, 2.2, [(0, 130 * k), (0.5, 260 * k), (1, 245 * k)]), 0, 1), (song(rng, 2.6, [(0, 290 * k), (0.3, 275 * k), (1, 110 * k)]), 2.4, 1), (knocks(rng, quicken(5.0, 5.9, 0.2, 0.08)), 0, 0.6))
    return finish(rng, far(rng, wet(rng, y), 1900, 3.2, 0.85), 0.18, 2.2, 0.35, 1700, rasp=0)


def elder_roar(rng, k=1.0):
    y = mix((knocks(rng, quicken(0, 0.85, 0.16, 0.03), 0.9), 0, 1.0), (song(rng, 2.3, [(0, 150 * k), (0.15, 330 * k), (0.55, 300 * k), (1, 95 * k)], attack=0.05, push=1.5), 0.85, 1.4), (song(rng, 2.3, [(0, 100), (0.15, 233 * k), (0.55, 212 * k), (1, 70)], attack=0.05, push=1.3), 0.88, 0.8),
            (hollow(rng, 2.2, [(0, 70), (0.3, 58), (1, 36)], push=1.8), 0.85, 0.9), (splash(rng, 1.3, 1.6), 0.85, 0.5), (boom(rng, 1.4, 85, 30, 0.5), 0.85, 1.0))
    return finish(rng, wet(rng, y, 3600), 0.33, 2.0, 0.26, 2200, rasp=0.05)


def elder_light(rng, k=1.0):
    return finish(rng, mix((knocks(rng, [0, 0.07, 0.14], 1.3 * k), 0, 1.5), (song(rng, 0.38, [(0, 300 * k), (1, 430 * k)], attack=0.01, push=1.3), 0.02, 0.9)), 0.27, 0.6, 0.18, 2600, rasp=0.03)


def elder_heavy(rng, k=1.0):
    """Knocks running together under a song that will not stop rising."""
    y = mix((knocks(rng, quicken(0, 1.06, 0.17, 0.022)), 0, 1.1), (song(rng, 1.12, [(0, 120 * k), (0.6, 210 * k), (1, 440 * k)], [(0, 0.6), (1, 1)], 0.03, 1.2), 0, 1.0), (bubbles(rng, 1.0, 40, 150, 900, [(0, 0.2), (1, 1)]), 0.05, 0.5), (hollow(rng, 1.12, [(0, 40), (1, 66)], [(0, 0.4), (1, 1)]), 0, 0.6))
    return finish(rng, y, 0.3, 0.6, 0.15, 2600, rasp=0.03)


def elder_hurt(rng, k=1.0):
    return finish(rng, wet(rng, mix((song(rng, 0.6, [(0, 520 * k), (0.3, 430 * k), (1, 190 * k)], attack=0.01, push=1.6), 0, 1.1), (knocks(rng, [0, 0.04]), 0, 0.8), (bubbles(rng, 0.5, 20, 200, 1200), 0.05, 0.5)), 4000), 0.3, 1.0, 0.2, 2600, rasp=0.05)


def elder_death(rng, k=1.0):
    y = mix((song(rng, 2.4, [(0, 330 * k), (0.2, 350 * k), (1, 120 * k)], attack=0.03, push=1.4), 0, 1.1), (song(rng, 3.6, [(0, 190 * k), (0.4, 130 * k), (1, 48 * k)], [(0, 1), (1, 0.1)], 0.3), 2.2, 1.0), (hollow(rng, 3.4, [(0, 60), (1, 28)], [(0, 0.8), (1, 0)]), 1.4, 0.7), (boom(rng, 2.0, 70, 26, 0.5), 4.2, 1.3), (bubbles(rng, 3.4, 70, 80, 700, [(0, 1), (1, 0.05)]), 3.6, 0.8), (knocks(rng, quicken(4.6, 6.2, 0.25, 0.6)), 0, 0.5))
    return finish(rng, wet(rng, y, 3000), 0.31, 2.4, 0.3, 1800, rasp=0.02)


def elder_surge(rng, k=1.0):
    return finish(rng, mix((splash(rng, 1.4, 1.5), 0.08, 1.4), (strikes.swish(rng, 0.7, 120, 900, 0.4, 0.9), 0, 0.9), (song(rng, 0.8, [(0, 180 * k), (1, 100 * k)], attack=0.03), 0, 0.5)), 0.32, 0.9, 0.16, 2600)


def elder_snap(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.12, 300, 1600), 0, 0.6), (knocks(rng, [0.08], 0.7 * k), 0, 1.6), (boom(rng, 0.5, 170, 50, 0.8), 0.08, 1.3), (strikes.squelch(rng, 0.3, 14, 180, 900), 0.09, 0.8)), 0.31, 0.6, 0.15, 2400)


def elder_bubbles(rng, k=1.0):
    return finish(rng, mix((bubbles(rng, 1.0, 60, 110 * k, 1000, [(0, 1), (1, 0.2)], 2.0), 0, 1.2), (splash(rng, 0.7), 0, 0.5)), 0.27, 0.6, 0.15, 2600, rasp=0.03)


# ---- Sunmane Sovereign: the lion. Roars that come in a row, each from the bottom of the chest -----------------------------

MAW = [([(0, 260), (0.3, 620), (0.7, 540), (1, 280)], 240, 1.0), ([(0, 800), (0.3, 1150), (1, 780)], 360, 0.75), (2300, 800, 0.35)]


def lion(rng, sec, top=165, push=2.0, amp=None, end=0.42):
    return throat(rng, sec, [(0, top * 0.6), (0.2, top), (0.55, top * 0.9), (1, top * end)], MAW, rough=[(0, 0.7), (0.3, 1.0), (1, 0.8)], sub=[(0, 0.6), (0.3, 0.3), (1, 0.75)], sharp=20, breath=0.4, spread=0.055, amp=amp, attack=0.06, release=sec * 0.4, push=push, shake=0.3, rate=33, chest=0.4)


def sun_idle(rng, k=1.0):
    return finish(rng, throat(rng, 1.2, [(0, 46 * k), (0.5, 54 * k), (1, 40 * k)], [(220, 150, 1), (560, 220, 0.5)], rough=0.6, sub=0.4, breath=0.4, attack=0.3, release=0.5, push=0.8, shake=0.8, rate=24), 0.15, 0.5, 0.12)


def sun_far(rng, k=1.0):
    y = mix((lion(rng, 1.6, 130 * k), 0, 1), *[(lion(rng, 0.7 - 0.05 * i, (124 - 7 * i) * k), 1.75 + 0.78 * i, 0.85 - 0.13 * i) for i in range(4)])
    return finish(rng, far(rng, y, 1300, 2.4, 0.8), 0.2, 1.6, 0.3, 1300, rasp=0.02)


def sun_roar(rng, k=1.0):
    y = mix((lion(rng, 0.55, 120 * k, amp=[(0, 0.4), (1, 1)], end=0.9), 0, 0.8), (lion(rng, 2.0, 195 * k, 2.8), 0.5, 1.5), (lion(rng, 1.9, 98 * k, 2.0), 0.52, 0.8), (lion(rng, 0.6, 140 * k), 2.6, 0.8), (boom(rng, 1.0, 95, 36, 0.6), 0.52, 0.7))
    return finish(rng, y, 0.38, 1.3, 0.22, 1700)


def sun_light(rng, k=1.0):
    return finish(rng, mix((lion(rng, 0.36, 215 * k, 2.6, end=0.7), 0, 1.1), (breath(rng, 0.3, [(1900, 1200, 1)], attack=0.005), 0, 0.5)), 0.29, 0.4, 0.1)


def sun_heavy(rng, k=1.0):
    """A growl that opens into the start of a roar, and stops there."""
    y = mix((lion(rng, 0.22, 170 * k, 2.4), 0, 0.9), (throat(rng, 1.12, [(0, 52 * k), (0.6, 84 * k), (1, 175 * k)], [([(0, 220), (1, 680)], 200, 1), ([(0, 620), (1, 1300)], 320, 0.8), (2400, 800, 0.3)], rough=0.9, sub=0.45, sharp=20, breath=0.4, spread=0.05,
                                                             amp=[(0, 0.7), (0.3, 0.6), (1, 1)], attack=0.03, release=0.04, push=2.0, shake=[(0, 0.85), (1, 0.2)], rate=[(0, 20), (1, 38)], chest=0.4), 0, 1.2))
    return finish(rng, y, 0.32, 0.4, 0.1, 1700)


def sun_hurt(rng, k=1.0):
    return finish(rng, mix((lion(rng, 0.5, 270 * k, 2.4), 0, 1.1), (breath(rng, 0.3, [(1700, 1000, 1)], attack=0.01), 0.02, 0.4)), 0.32, 0.6, 0.14)


def sun_death(rng, k=1.0):
    y = mix((lion(rng, 1.8, 185 * k, 2.4, end=0.35), 0, 1.2), *[(lion(rng, 0.8, (110 - 18 * i) * k, 1.4 - 0.3 * i), 1.9 + 0.85 * i, 0.85 - 0.2 * i) for i in range(3)], (boom(rng, 1.5, 90, 32, 0.8), 4.4, 1.6), (breath(rng, 1.8, [([(0, 800), (1, 260)], 350, 1)], amp=[(0, 0.8), (1, 0)], release=1), 4.7, 0.5), (flame(rng, 1.8, [(0, 0.6), (1, 0)], 0.1, 1), 4.4, 0.3))
    return finish(rng, y, 0.33, 1.6, 0.2, 1600)


def sun_swat(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.22, 240, 1500, 0.6, 0.7), 0, 1), (boom(rng, 0.45, 150, 50, 0.7), 0.12, 1.1), (strikes.tear(rng, 0.13), 0.11, 0.7), (lion(rng, 0.3, 190 * k, 2.2), 0.02, 0.8)), 0.31, 0.4, 0.11)


def sun_pounce(rng, k=1.0):
    return finish(rng, mix((lion(rng, 0.6, 170 * k, 2.4), 0, 1.1), (boom(rng, 0.9, 115, 38, 0.8), 0.04, 1.4), (rubble(rng, 0.6, 26, 250, 2400, [(0, 1), (1, 0.1)], 0.1), 0.05, 0.6)), 0.33, 0.7, 0.14)


def sun_fire(rng, k=1.0):
    return finish(rng, mix((flame(rng, 1.2, [(0, 1), (0.4, 0.8), (1, 0)], 0.02, 0.6), 0, 1.3), (strikes.swish(rng, 0.5, 200, 1600, 0.4, 0.8), 0, 0.9), (lion(rng, 0.45, 130 * k, 1.4), 0, 0.5)), 0.3, 0.5, 0.11)


# ---- Cinderback: pressure. A vent that whistles, lava turning over, and stone that spits -------------------------------------

def vent(rng, sec, pitch, amp=None, attack=0.03):
    """Steam through a crack: a howl with a hiss round it."""
    y = mix((reed(rng, sec, pitch, [(1, 1), (2.01, 0.5), (3.03, 0.25)], 0.9, None, attack, sec * 0.25, 0.015, 11, 0.16), 0, 0.8), (steam(rng, sec, 1500, 4200, None, attack, sec * 0.25), 0, 0.6))
    return y if amp is None else y * curve(amp, len(y))


def lava(rng, sec, amp=None, count=9):
    return mix((bubbles(rng, sec, int(count * sec) + 2, 48, 210, amp, 1.9), 0, 1.0), (flame(rng, sec, amp, 0.05, sec * 0.3, 60, 700), 0, 0.5))


def gurge(rng, sec, pitch, amp=None, push=2.0):
    """Its throat is half full of melted rock."""
    return throat(rng, sec, pitch, [(180, 110, 1.0), (400, 160, 0.9), (760, 260, 0.6), (1900, 700, 0.25)], rough=0.9, sub=0.5, sharp=17, breath=0.45, spread=0.06, amp=amp, attack=0.05, release=sec * 0.35, push=push, shake=0.7, rate=[(0, 11), (1, 15)], chest=0.4)


def cinder_idle(rng, k=1.0):
    return finish(rng, mix((lava(rng, 1.0), 0, 1), (steam(rng, 0.5, 2500, 1500, None, 0.08, 0.3), 0.6, 0.35)), 0.15, 0.5, 0.12)


def cinder_far(rng, k=1.0):
    y = mix((vent(rng, 1.8, [(0, 260 * k), (0.3, 420 * k), (1, 230 * k)]), 0, 0.8), (gurge(rng, 2.0, [(0, 44), (0.4, 62 * k), (1, 38)]), 1.4, 1.1), (boom(rng, 1.6, 80, 32, 0.6), 3.3, 1.0), (rubble(rng, 1.4, 24, 180, 1800, [(0, 1), (1, 0.1)], 0.15), 3.4, 0.5))
    return finish(rng, far(rng, y, 1700, 2.4, 0.8), 0.19, 1.6, 0.28, 1500, rasp=0.02)


def cinder_roar(rng, k=1.0):
    y = mix((lava(rng, 0.8, [(0, 0.4), (1, 1)], 20), 0, 0.9), (vent(rng, 0.8, [(0, 240), (1, 620 * k)], [(0, 0.2), (1, 1)]), 0, 0.5), (gurge(rng, 2.2, [(0, 66), (0.15, 102 * k), (0.6, 88 * k), (1, 40)], push=2.6), 0.8, 1.5), (vent(rng, 1.9, [(0, 740 * k), (0.4, 610 * k), (1, 300 * k)]), 0.8, 0.8),
            (boom(rng, 1.3, 100, 32, 1.0), 0.8, 1.2), (rubble(rng, 1.8, 60, 260, 5000, [(0, 1), (1, 0.1)], 0.08), 0.85, 0.6))
    return finish(rng, y, 0.35, 1.2, 0.2, 2200)


def cinder_light(rng, k=1.0):
    return finish(rng, mix((steam(rng, 0.36, 2200, 4800, None, 0.004, 0.15), 0, 1.0), (vent(rng, 0.36, [(0, 520 * k), (1, 800 * k)], None, 0.01), 0, 0.8), (gurge(rng, 0.36, 92 * k), 0, 0.8), (strikes.crack(rng, 500, 0.07, 3), 0, 0.6)), 0.28, 0.4, 0.1, 3000)


def cinder_heavy(rng, k=1.0):
    """A kettle the size of a house coming to the boil."""
    y = mix((strikes.crack(rng, 340, 0.1, 6), 0, 1.0), (vent(rng, 1.12, [(0, 230 * k), (0.6, 480 * k), (1, 1050 * k)], [(0, 0.5), (1, 1)], 0.03), 0, 1.0), (bubbles(rng, 1.05, 60, 60, 420, [(0, 0.4), (1, 1.2)], 2.2), 0, 1.0), (gurge(rng, 1.12, [(0, 42), (1, 84)], [(0, 0.6), (1, 1)]), 0, 0.8))
    return finish(rng, y, 0.31, 0.4, 0.1, 2600)


def cinder_hurt(rng, k=1.0):
    return finish(rng, mix((strikes.crack(rng, 420 * k, 0.12, 9), 0, 1.1), (gurge(rng, 0.5, [(0, 160 * k), (1, 64 * k)]), 0, 1.0), (steam(rng, 0.45, 4200, 2000, None, 0.005, 0.25), 0.02, 0.7)), 0.31, 0.5, 0.13, 2600)


def cinder_death(rng, k=1.0):
    y = mix((gurge(rng, 2.4, [(0, 120 * k), (0.2, 100 * k), (1, 32)], push=2.3), 0, 1.2), (vent(rng, 2.6, [(0, 760 * k), (0.4, 520), (1, 170)], [(0, 1), (1, 0.2)]), 0.2, 0.7), (lava(rng, 2.6, [(0, 1), (1, 0.4)], 12), 1.4, 0.8), (boom(rng, 1.9, 85, 28, 1.0), 3.3, 1.8), (rubble(rng, 1.8, 60, 140, 3600, [(0, 1), (1, 0.05)], 0.17), 3.32, 0.8),
            (steam(rng, 2.6, 2800, 900, [(0, 1), (1, 0)], 0.05, 1.8), 3.5, 0.8), (ticks(rng, quicken(4.2, 6.2, 0.1, 0.5), lambda i: 1800 - 60 * i, 0.02), 0, 0.6))
    return finish(rng, y, 0.32, 1.6, 0.2, 2200)


def cinder_spit(rng, k=1.0):
    """A rock thrown up out of its back."""
    return finish(rng, mix((boom(rng, 0.45, 150, 52, 0.8), 0, 1.3), (steam(rng, 0.5, 1800, 4200, [(0, 1), (1, 0)], 0.003, 0.3), 0, 0.8), (strikes.swish(rng, 0.45, 300, 1700, 0.5), 0.05, 0.7), (bubbles(rng, 0.3, 8, 70, 260), 0, 0.8)), 0.29, 0.5, 0.12, 2400)


def cinder_rock(rng, k=1.0):
    return finish(rng, mix((boom(rng, 0.7, 140, 42, 1.0), 0, 1.3), (strikes.crack(rng, 320 * k, 0.12, 9), 0, 1.0), (flame(rng, 0.8, [(0, 1), (1, 0)], 0.01, 0.4), 0.01, 0.9), (rubble(rng, 0.6, 26, 300, 3500, [(0, 1), (1, 0.05)], 0.1), 0.02, 0.7)), 0.31, 0.6, 0.13)


def cinder_burst(rng, k=1.0):
    return finish(rng, mix((boom(rng, 1.3, 110, 32, 1.0), 0, 1.7), (flame(rng, 1.3, [(0, 1), (0.4, 0.6), (1, 0)], 0.01, 0.7, 70, 1900), 0, 1.3), (vent(rng, 0.7, [(0, 700 * k), (1, 260 * k)]), 0, 0.5), (rubble(rng, 1.0, 40, 300, 4500, [(0, 1), (1, 0.05)], 0.09), 0.04, 0.6)), 0.34, 0.8, 0.15, 2200)


# ---- Undertow: what a deep place sounds like when something in it opens its mouth ---------------------------------------------

def abyss(rng, sec, pitch, amp=None, push=1.8, rate=13):
    """A crocodile's bellow, too low to be a voice: water jumps off its back in time with it."""
    y = throat(rng, sec, pitch, [(105, 60, 1.0), (240, 100, 0.9), (520, 160, 0.6), (1050, 300, 0.25)], rough=0.4, sub=0.5, sharp=26, breath=0.15, spread=0.03, amp=amp, attack=0.1, release=sec * 0.35, push=push, shake=0.55, rate=rate, chest=0.5)
    return mix((y, 0, 1), (sand(rng, sec, None, 0.1, sec * 0.35, 900, 4200) * np.clip(np.interp(np.arange(n_of(sec)), np.arange(len(y)), norm(np.convolve(np.abs(y), np.ones(800) / 800, "same"), 1)), 0, 1), 0, 0.35))


def pull(rng, sec, top=1400):
    """Water drawn away before the wave."""
    n = n_of(sec)
    y = moving(rng.standard_normal(n), lambda f, at: np.exp(-(np.log2(np.maximum(f, 20) / (150 + top * at ** 2)) / 0.5) ** 2), 2048)
    return norm(y, 1) * np.linspace(0.05, 1, n) ** 1.3 * swell(n, 0.05, 0.02)


def groan(rng, sec, top, amp=None):
    """Far below, a wail that slides down between two notes that do not fit."""
    a = reed(rng, sec, [(0, top), (0.25, top * 1.05), (1, top * 0.5)], [(1, 1), (2, 0.5), (3, 0.35), (5, 0.12)], 0.2, amp, 0.12, sec * 0.4, 0.012, 4)
    b = reed(rng, sec, [(0, top * 1.41), (0.25, top * 1.44), (1, top * 0.75)], [(1, 1), (2, 0.4), (3, 0.2)], 0.2, amp, 0.2, sec * 0.4, 0.015, 5)
    return drive(mix((a, 0, 1), (b, 0, 0.7)), 0.7)


def undertow_idle(rng, k=1.0):
    return finish(rng, mix((abyss(rng, 1.1, 36 * k, push=0.8), 0, 1), (bubbles(rng, 0.9, 10, 90, 500), 0.2, 0.4)), 0.15, 1.2, 0.2, 1600, rasp=0.05)


def undertow_far(rng, k=1.0):
    y = mix((groan(rng, 3.0, 230 * k), 0, 1), (abyss(rng, 2.4, [(0, 34), (0.4, 46 * k), (1, 30)]), 2.3, 1.0))
    return finish(rng, far(rng, y, 1300, 3.4, 0.9), 0.19, 2.4, 0.4, 1200, rasp=0.01)


def undertow_roar(rng, k=1.0):
    y = mix((pull(rng, 0.9), 0, 0.9), (abyss(rng, 2.4, [(0, 58), (0.15, 82 * k), (0.6, 70 * k), (1, 34)], push=2.6, rate=16), 0.9, 1.6), (groan(rng, 2.2, 410 * k), 0.92, 0.8), (splash(rng, 1.5, 1.7), 0.9, 0.8), (boom(rng, 1.6, 85, 28, 0.6), 0.9, 1.1))
    return finish(rng, y, 0.35, 1.8, 0.26, 1800)


def undertow_light(rng, k=1.0):
    return finish(rng, mix((strikes.thud(rng, 0.2, 260, 90, 1800), 0, 1.4), (groan(rng, 0.4, 520 * k), 0, 0.8), (abyss(rng, 0.4, 96 * k, push=2.2, rate=30), 0.02, 0.9), (bubbles(rng, 0.3, 14, 250, 1200), 0.05, 0.4)), 0.28, 0.6, 0.15, 2200)


def undertow_heavy(rng, k=1.0):
    """The sea going out: suction, and the deep pulse under it running faster."""
    y = mix((strikes.thud(rng, 0.3, 190, 60, 1400), 0, 1.3), (pull(rng, 1.12, 2200) * 1.0, 0, 1.0), (abyss(rng, 1.12, [(0, 40), (0.6, 58 * k), (1, 98 * k)], [(0, 0.7), (1, 1)], 2.0, [(0, 7), (1, 26)]), 0, 1.2), (reed(rng, 1.12, [(0, 190 * k), (1, 470 * k)], [(1, 1), (1.41, 0.8), (3, 0.2)], 0.2, [(0, 0.2), (1, 1)], 0.05, 0.04), 0, 0.5))
    return finish(rng, y, 0.31, 0.5, 0.12, 2000)


def undertow_hurt(rng, k=1.0):
    return finish(rng, mix((groan(rng, 0.55, 640 * k), 0, 1.0), (abyss(rng, 0.5, [(0, 130 * k), (1, 58)], push=2.4, rate=26), 0, 1.0), (splash(rng, 0.5), 0.02, 0.4)), 0.31, 0.9, 0.2, 2200)


def undertow_death(rng, k=1.0):
    y = mix((groan(rng, 2.6, 450 * k), 0, 1.0), (abyss(rng, 3.4, [(0, 78 * k), (0.4, 52), (1, 24)], [(0, 1), (0.7, 0.8), (1, 0.1)], 2.2, [(0, 18), (1, 4)]), 0.1, 1.3), (splash(rng, 1.8, 1.8), 3.5, 1.4), (boom(rng, 2.0, 75, 26, 0.6), 3.5, 1.5), (groan(rng, 2.4, 170 * k, [(0, 0.7), (1, 0)]), 4.0, 0.6), (bubbles(rng, 2.8, 50, 70, 480, [(0, 1), (1, 0.05)]), 3.9, 0.8))
    return finish(rng, y, 0.32, 2.4, 0.28, 1600)


def undertow_wave(rng, k=1.0):
    n = n_of(1.6)
    roll = band(rng.standard_normal(n), 50, 600) * curve([(0, 0.4), (0.2, 1), (1, 0)], n)
    return finish(rng, mix((splash(rng, 1.5, 1.8), 0, 1.3), (norm(roll, 1), 0, 1.2), (abyss(rng, 0.6, 70 * k, push=2), 0, 0.7), (boom(rng, 1.1, 95, 32, 0.6), 0, 1.0)), 0.33, 0.9, 0.16, 2400)


def undertow_snap(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.12, 250, 1500), 0, 0.5), (strikes.thud(rng, 0.35, 230, 52, 2200), 0.08, 1.8), (strikes.crack(rng, 420 * k, 0.1, 4), 0.08, 0.8), (splash(rng, 0.7), 0.1, 0.7)), 0.32, 0.6, 0.15, 2200)


# ---- Ashen Ribwalker: the dead of the valley, through its bones -------------------------------------------------------------

def souls(rng, sec, base, amp=None, count=4, fall=0.75, shiver=0.03):
    """Many voices that were people once: thin, breathy, none of them on the same note."""
    out = []
    for i in range(count):
        p = base * (1, 1.19, 1.41, 1.06, 0.75)[i % 5] * rng.uniform(0.98, 1.02)
        out.append((reed(rng, sec * rng.uniform(0.85, 1), [(0, p * 0.8), (0.25, p), (0.6, p * 0.95), (1, p * fall)], [(1, 1), (2, 0.55), (3, 0.3), (4, 0.12)], 0.9, None, sec * 0.18, sec * 0.35, shiver, rng.uniform(4, 6.5), 0.14), 0.03 * i, 0.8))
    y = mix(*out)[:n_of(sec)]
    return y if amp is None else y * curve(amp, len(y))


def bones(rng, times, k=1.0, gains=None):
    return mix(*[(ring([(f, 1), (f * 2.32, 0.6), (f * 4.25, 0.3)], 0.09, 0.06), t, (gains(i) if gains else 1)) for i, t in enumerate(times) for f in [rng.uniform(640, 1250) * k]])


def howl(rng, sec, top, amp=None, push=1.6, end=0.45):
    return throat(rng, sec, [(0, top * 0.5), (0.2, top), (0.6, top * 0.95), (1, top * end)], [(380, 130, 1.0), (820, 220, 0.9), (2700, 700, 0.35)], rough=0.4, sub=0.35, sharp=18, breath=0.9, spread=0.06, amp=amp, attack=0.06, release=sec * 0.35, push=push)


def ribwalker_idle(rng, k=1.0):
    return finish(rng, mix((bones(rng, [0, 0.08, 0.21, 0.6], k), 0, 0.9), (souls(rng, 1.2, 240 * k, None, 2), 0.1, 0.5)), 0.14, 1.2, 0.24, 2600, rasp=0.03)


def ribwalker_far(rng, k=1.0):
    y = mix((souls(rng, 3.2, 290 * k), 0, 1), (howl(rng, 2.6, 175 * k), 2.4, 0.9), (bones(rng, quicken(4.6, 5.6, 0.07, 0.2)), 0, 0.5))
    return finish(rng, far(rng, y, 2100, 3.4, 0.9), 0.17, 2.4, 0.4, 1800, rasp=0.02)


def ribwalker_roar(rng, k=1.0):
    y = mix((bones(rng, quicken(0, 0.9, 0.13, 0.025), 0.9), 0, 1.0), (back(souls(rng, 0.9, 380 * k, None, 3)), 0, 0.6), (howl(rng, 2.1, 270 * k, push=2.3), 0.9, 1.3), (souls(rng, 2.3, 430 * k, None, 5, 0.6), 0.9, 1.1), (bellow(rng, 2.0, [(0, 76), (1, 38)], push=1.6), 0.92, 0.6), (flame(rng, 1.8, [(0, 1), (1, 0)], 0.05, 1.0, 150, 1200), 0.92, 0.4))
    return finish(rng, y, 0.33, 2.0, 0.3, 2400)


def ribwalker_light(rng, k=1.0):
    return finish(rng, mix((bones(rng, quicken(0, 0.24, 0.05, 0.03), 1.2 * k), 0, 1.6), (howl(rng, 0.36, 330 * k, end=0.9), 0.02, 0.9)), 0.27, 0.7, 0.18, 2800)


def ribwalker_heavy(rng, k=1.0):
    """The voices drawing in, all at once, and its ribs closing one by one."""
    at = quicken(0, 1.05, 0.17, 0.04)
    y = mix((bones(rng, at, 1.0, lambda i: 0.8 + 0.04 * i), 0, 1.3), (back(souls(rng, 1.12, 420 * k, None, 5, 0.5)), 0, 1.3), (howl(rng, 1.12, 150 * k, [(0, 0.5), (1, 1)], end=1.6), 0, 0.8))
    return finish(rng, y, 0.3, 0.6, 0.15, 2600)


def ribwalker_hurt(rng, k=1.0):
    return finish(rng, mix((howl(rng, 0.5, 430 * k, push=2), 0, 1.0), (strikes.crack(rng, 720, 0.1, 8), 0, 1.0), (souls(rng, 0.6, 560 * k, None, 3), 0, 0.5)), 0.3, 1.0, 0.2, 2800)


def ribwalker_death(rng, k=1.0):
    y = mix((howl(rng, 2.0, 300 * k, push=2, end=0.25), 0, 1.1), (souls(rng, 3.0, 400 * k, [(0, 0.6), (0.5, 1), (1, 0)], 5, 0.5), 0.8, 1.0), *[(bones(rng, sorted(rng.uniform(0, 1.3, 26)), 0.85), 2.9, 0.9)], (boom(rng, 1.3, 95, 34, 0.7), 2.95, 1.3), (rubble(rng, 1.4, 36, 400, 3200, [(0, 1), (1, 0.05)], 0.09), 2.95, 0.6),
            (souls(rng, 3.0, 520 * k, [(0, 0.8), (1, 0)], 5, 1.35), 3.9, 0.7))
    return finish(rng, y, 0.31, 2.6, 0.32, 2400)


def ribwalker_reap(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.34, 260, 2000, 0.6, 0.6), 0, 1.1), (souls(rng, 0.5, 340 * k, None, 3), 0, 0.6), (strikes.tear(rng, 0.12), 0.18, 0.7), (bones(rng, [0.18, 0.22, 0.27]), 0, 0.9), (boom(rng, 0.4, 130, 52, 0.6), 0.19, 0.8)), 0.3, 0.8, 0.18, 2600)


def ribwalker_grasp(rng, k=1.0):
    return finish(rng, mix((boom(rng, 0.7, 130, 42, 0.8), 0, 1.1), (howl(rng, 0.5, 210 * k), 0, 0.8), (bones(rng, [0, 0.05, 0.1, 0.14, 0.17]), 0, 1.2), (flame(rng, 0.6, [(0, 1), (1, 0)], 0.01, 0.3, 150, 1300), 0, 0.7)), 0.3, 0.8, 0.18, 2400)


def ribwalker_shroud(rng, k=1.0):
    return finish(rng, mix((souls(rng, 1.8, 250 * k, None, 5, 0.6), 0, 1.0), (strikes.swish(rng, 1.0, 140, 900, 0.4, 0.9), 0, 0.9)), 0.27, 1.6, 0.28, 2200)


# ---- Gloamjaw: something sweet in the dark, and then the mouth behind it --------------------------------------------------------

def chimes(rng, times, notes, sec=0.9, gain=1.0):
    return mix(*[(ring([(f, 1), (f * 2.0, 0.25), (f * 2.98, 0.3), (f * 5.2, 0.1)], sec, sec * 0.9, 0.004), t, gain) for t, f in zip(times, notes)])


LURE = (622, 740, 932, 698, 587)


def gape(rng, sec, pitch, amp=None, push=2.0, attack=0.04):
    """A mouth much too wide, wet to the back."""
    return throat(rng, sec, pitch, [([(0, 240), (0.4, 700), (1, 300)], 260, 1.0), ([(0, 640), (0.4, 1000), (1, 640)], 240, 0.95), (3000, 1300, 0.35)], rough=0.85, sub=0.6, sharp=15, breath=0.7, spread=0.08, amp=amp, attack=attack, release=sec * 0.3, push=push, shake=0.5, rate=22)


def inhale(rng, sec, pitch=95, amp=None):
    """The same mouth breathing in: backwards, so it stops where a voice would start."""
    return back(gape(rng, sec, [(0, pitch * 1.3), (1, pitch * 0.6)], amp, 1.6, 0.012))


def puff(rng, sec=0.6, size=1.0):
    n = n_of(sec)
    return mix((norm(band(rng.standard_normal(n), 300 / size, 2600 / size) * curve([(0, 0), (0.06, 1), (1, 0)], n), 1), 0, 1), (strikes.thud(rng, 0.2, 220 / size, 80, 900), 0, 0.9), (rubble(rng, sec, 14, 2200, 5500, [(0, 1), (1, 0.1)], 0.015), 0.03, 0.4))


def gloam_idle(rng, k=1.0):
    return finish(rng, mix((chimes(rng, [0, 0.35], [622 * k, 587 * k]), 0, 0.6), (inhale(rng, 0.7, 50 * k), 0.5, 0.35)), 0.13, 1.2, 0.24, 3000, rasp=0.02)


def gloam_far(rng, k=1.0):
    y = mix((chimes(rng, [0, 0.5, 1.0, 1.75, 2.4], [f * k for f in LURE], 1.8), 0, 1.0), (inhale(rng, 1.6, 74 * k), 3.0, 0.8))
    return finish(rng, far(rng, y, 2600, 3.0, 0.8), 0.17, 2.0, 0.32, 2400, rasp=0.02)


def gloam_roar(rng, k=1.0):
    y = mix((chimes(rng, [0, 0.22, 0.44], [f * k for f in LURE], 0.9), 0, 0.7), (inhale(rng, 0.75, 110 * k), 0.4, 0.8), (gape(rng, 2.0, [(0, 84), (0.12, 142 * k), (0.6, 118 * k), (1, 46)], push=2.8), 1.15, 1.5), (chimes(rng, [1.15] * 3, [659 * k, 698 * k, 987 * k], 1.8), 0, 0.5), (strikes.squelch(rng, 0.5, 30, 150, 900), 1.15, 0.9), (boom(rng, 1.0, 95, 36, 0.6), 1.15, 0.8))
    return finish(rng, y, 0.33, 1.5, 0.24, 2400)


def gloam_light(rng, k=1.0):
    return finish(rng, mix((chimes(rng, [0, 0.0], [988 * k, 1047 * k], 0.4), 0, 0.9), (inhale(rng, 0.38, 130 * k), 0, 1.2), (strikes.squelch(rng, 0.12, 8, 300, 1400), 0, 0.7)), 0.27, 0.6, 0.16, 3000)


def gloam_heavy(rng, k=1.0):
    """The chime going sour as it runs up, and a long breath in behind it."""
    at = quicken(0, 1.02, 0.2, 0.05)
    y = mix((chimes(rng, at, [523 * k * 2 ** (i * 1.35 / 12) for i in range(len(at))], 0.35), 0, 0.8), (inhale(rng, 1.12, 88 * k), 0, 1.5), (bubbles(rng, 1.0, 26, 140, 700, [(0, 0.3), (1, 1)]), 0.05, 0.4))
    return finish(rng, y, 0.3, 0.5, 0.13, 2800)


def gloam_hurt(rng, k=1.0):
    return finish(rng, mix((gape(rng, 0.45, [(0, 240 * k), (1, 100 * k)], push=2.3, attack=0.008), 0, 1.1), (chimes(rng, [0, 0], [831 * k, 880 * k], 0.5), 0, 0.5), (puff(rng, 0.4), 0, 0.5)), 0.3, 0.8, 0.18, 2800)


def gloam_death(rng, k=1.0):
    y = mix((gape(rng, 2.0, [(0, 170 * k), (0.2, 150 * k), (1, 50)], push=2.2), 0, 1.2), (gape(rng, 1.8, [(0, 70), (1, 30)], [(0, 0.9), (1, 0)], 1.2), 1.9, 0.8), (boom(rng, 1.4, 90, 34, 0.6), 3.2, 1.3), (puff(rng, 1.6, 1.4), 3.2, 1.2), (strikes.squelch(rng, 0.7, 40, 120, 800), 3.2, 0.8),
            (chimes(rng, [3.6, 4.15, 4.8, 5.7], [622 * k, 587 * k, 523 * k, 440 * k], 1.8), 0, 0.6))
    return finish(rng, y, 0.3, 2.0, 0.26, 2600)


def gloam_lure(rng, k=1.0):
    return finish(rng, mix((chimes(rng, [0, 0.12], [740 * k, 932 * k], 0.8), 0, 1.0), (inhale(rng, 0.5, 70 * k), 0, 0.5)), 0.23, 1.2, 0.24, 3500, rasp=0.02)


def gloam_spores(rng, k=1.0):
    return finish(rng, mix((puff(rng, 0.7, 1.1), 0, 1.3), (chimes(rng, [0.02], [1175 * k], 0.4), 0, 0.25)), 0.27, 0.6, 0.15, 3000)


def gloam_hood(rng, k=1.0):
    return finish(rng, mix((strikes.swish(rng, 0.3, 200, 1300, 0.6, 0.7), 0, 0.9), (strikes.thud(rng, 0.4, 210, 52, 1500), 0.17, 1.4), (strikes.squelch(rng, 0.35, 26, 160, 1000), 0.17, 1.2), (gape(rng, 0.45, [(0, 150 * k), (1, 80)], push=2.2), 0.05, 0.9)), 0.32, 0.6, 0.14)


# ---- idle for the first three -----------------------------------------------------------------------------------------------

def stalker_idle(rng, k=1.0):
    return finish(rng, mix((ticks(rng, quicken(0, 0.6, 0.05, 0.14), lambda i: rng.uniform(1500, 2400), 0.024), 0, 0.9), (throat(rng, 0.9, 40 * k, [(240, 200, 1), (620, 260, 0.6)], rough=0.6, sub=0.4, breath=0.4, attack=0.2, release=0.4, shake=0.8, rate=21), 0.2, 0.7)), 0.14, 0.5, 0.12)


def colossus_idle(rng, k=1.0):
    return finish(rng, mix((bellow(rng, 1.4, [(0, 32 * k), (0.5, 38 * k), (1, 30 * k)], push=0.5), 0, 1), (ticks(rng, [0.3, 0.38, 0.9], lambda i: 1100, 0.03), 0, 0.4)), 0.16, 0.9, 0.16, 1400)


def mire_idle(rng, k=1.0):
    from apexes import croak
    return finish(rng, mix((croak(rng, 0.7, [(0, 52 * k), (1, 44 * k)], rate=12, push=0.7), 0, 1), (bubbles(rng, 0.8, 10, 120, 500), 0.4, 0.4)), 0.15, 0.6, 0.12, 1500)


VOICE = ("idle", "far", "roar", "light", "heavy", "hurt", "death")
BLOWS = {"ravager": ("gore", "whirl", "kick"), "rime": ("plough", "blast", "stomp"), "bellow": ("rake", "stones", "dark"), "wreck": ("door", "anchor", "barrel", "break", "claw", "shell"),
         "dune": ("sting", "clamp", "sand", "swim"), "hart": ("toss", "roots", "leaves"), "scree": ("roll", "slates", "slam"), "warden": ("stilt", "step", "lantern"), "keeper": ("hammer", "forge", "quench"),
         "highwing": ("gale", "feathers", "dive"), "mantis": ("scythe", "mow", "leap"), "elder": ("surge", "snap", "bubbles"), "sun": ("swat", "pounce", "fire"), "cinder": ("spit", "rock", "burst"),
         "undertow": ("wave", "snap"), "ribwalker": ("reap", "grasp", "shroud"), "gloam": ("lure", "spores", "hood")}
KINDS = {body: {slot: globals()[f"{body}_{slot}"] for slot in VOICE + blows} for body, blows in BLOWS.items()}
IDLES = {"stalker": stalker_idle, "colossus": colossus_idle, "mire": mire_idle}
