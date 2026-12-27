"""The apexes' own voices and blows. Each is built from what the animal is, so that it can be told with eyes shut.

A throat here is a train of air puffs, not a stack of steady tones: every puff has its own strength and length, which is
what makes a big animal rattle where a small one sings. Three throats a little apart share one mouth, the mouth's
resonances sit low, as in a head a metre long, and a chest note carries the weight. Nothing is sampled.

Slots: idle, far (a call a long way off), roar (the fight starts), light and heavy (warnings: as long as the wind-ups they
stand for, 0.5 s and 1.2 s, each with a sharp start to react to and its own rise), hurt, death, then its own attacks. cry is the
roar without what leads up to it, for the middle of a fight.
"""
import numpy as np

import strikes
from dsp import SR, air, band, convolve, curve, drive, far, hit, mix, moving, n_of, norm, ring, swell, tilt, wander


# ---- throats -----------------------------------------------------------------------------------------------

def puffs(rng, f0, rough, sub, sharp):
    """The air a throat lets through at pitch f0 (one value a sample). rough shakes each puff's strength, sub weakens
    every second one (a voice breaking an octave down), sharp is how suddenly the throat shuts."""
    phase = np.cumsum(f0) / SR
    k = phase.astype(int)
    u = phase - k
    # Each puff starts a little early or late.
    late = rng.normal(0, 1, k[-1] + 2)[k] * 0.09 * rough
    u = np.clip(u + late * u * (1 - u) * 4, 0, 1)
    strength = 1 + rough * rng.normal(0, 0.55, k[-1] + 2)[k]
    strength = strength * (1 - sub * (k % 2))
    y = np.where(u < 0.6, np.sin(np.pi * u / 0.6) ** 2, 0) - 0.9 * np.exp(-((u - 0.6) * sharp) ** 2)
    return y * strength


def throat(rng, sec, pitch, mouth, rough=0.4, sub=0.0, sharp=16, breath=0.25, throats=3, spread=0.03, amp=None,
           attack=0.03, release=0.2, push=0.8, slope=-2.0, shake=0.0, rate=28.0, chest=0.0):
    """One sound from a big throat. pitch, rough, sub, breath and shake may be contours; mouth is [(Hz contour, width, gain)].
    shake with rate is a slower flutter of the whole sound: the purr in a growl, the beats of a croak."""
    n = n_of(sec)
    base = curve(pitch, n)
    rough, sub, breath = curve(rough, n), curve(sub, n), curve(breath, n)
    y = np.zeros(n)
    for i in range(throats):
        off = 1 + spread * (i - (throats - 1) / 2) + 0.012 * wander(rng, n, 5) + 0.02 * rough * wander(rng, n, 22)
        y += puffs(rng, base * off, rough, sub, sharp) * (1 if i == 0 else 0.75)
    gate = band(np.abs(y), 0, 400)
    y = y + rng.standard_normal(n) * gate * breath * 1.4
    y = tilt(y - np.mean(y), slope, 300)
    forms = [(curve(f, n), w, g) for f, w, g in mouth]

    def shape(f, at):
        i = min(n - 1, int(at * n))
        return (0.03 + sum(g / np.sqrt(1 + ((f - c[i]) / (w / 2)) ** 2) for c, w, g in forms)) * (f > 28)
    y = norm(moving(y, shape, 2048), 1)
    if chest:
        y += chest * np.sin(2 * np.pi * np.cumsum(np.maximum(base * 0.5, 34)) / SR)
    y = drive(y, push)
    s = curve(shake, n)
    if s.max() > 0:
        beat = 0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(curve(rate, n) * (1 + 0.1 * wander(rng, n, 9))) / SR)
        y *= 1 - s * beat ** 0.8
    if amp is not None:
        y *= curve(amp, n)
    return y * swell(n, attack, release)


def breath(rng, sec, mouth, amp=None, attack=0.05, release=0.2):
    n = n_of(sec)
    forms = [(curve(f, n), w, g) for f, w, g in mouth]
    y = moving(rng.standard_normal(n), lambda f, at: sum(
        g / np.sqrt(1 + ((f - c[min(n - 1, int(at * n))]) / (w / 2)) ** 2) for c, w, g in forms) * (f > 80))
    return norm(y if amp is None else y * curve(amp, n), 1) * swell(n, attack, release)


def boom(rng, sec=1.2, top=95, low=34, grit=0.5):
    """Weight hitting the ground, with a knock high enough to be heard on small speakers."""
    n = n_of(sec)
    t = np.arange(n) / SR
    f = low + (top - low) * np.exp(-t * 14)
    y = np.sin(2 * np.pi * np.cumsum(f) / SR) * hit(n, 0.003, sec)
    y += band(rng.standard_normal(n), 60, 420) * hit(n, 0.002, sec * 0.45) * grit * 2.2
    y += band(rng.standard_normal(n), 300, 2600) * hit(n, 0.001, 0.12) * grit * 0.7
    return drive(y, 0.9)


def ticks(rng, times, freqs, sec=0.03, gains=None):
    """Dry knocks at the given times: quills, claws, splitting ice."""
    out = []
    for i, at in enumerate(times):
        n, f = n_of(sec), freqs(i)
        k = band(rng.standard_normal(n), f * 0.6, f * 2.4) * hit(n, 0.0004, sec * 0.7) * 1.4 + ring([(f, 1), (f * 1.62, 0.5)], sec, sec * 0.8) * 0.5
        out.append((k, max(0, at), (gains(i) if gains else 1) * rng.uniform(0.75, 1.1)))
    return mix(*out)


def rubble(rng, sec, count, lo, hi, amp=None, size=0.12):
    """Many knocks piling up: branches, ice or stones giving way. Bigger bits are lower and last longer."""
    out = []
    for _ in range(count):
        at, big = rng.uniform(0, sec), rng.uniform(0, 1) ** 2
        f = hi * (lo / hi) ** big
        d = size * (0.25 + big)
        n = n_of(d)
        w = 1.0 if amp is None else float(np.interp(at / sec, *zip(*amp)))
        out.append((band(rng.standard_normal(n), f * 0.5, f * 2) * hit(n, 0.001, d), at, w * (0.35 + big)))
    return mix(*out)


def bubbles(rng, sec, count, lo=90, hi=700, amp=None, rise=1.7):
    """Air coming up through mud: each a short rising note, the big ones slow and low."""
    out = []
    for _ in range(count):
        at, big = rng.uniform(0, sec), rng.uniform(0, 1)
        f, d = hi * (lo / hi) ** big, 0.03 + 0.13 * big
        n = n_of(d)
        w = 1.0 if amp is None else float(np.interp(at / sec, *zip(*amp)))
        out.append((np.sin(2 * np.pi * np.cumsum(f * np.linspace(1, rise * rng.uniform(0.85, 1.2), n) ** 1.4) / SR) * hit(n, 0.006, d * 1.3) * swell(n, 0.004, d * 0.3),
                    at, w * rng.uniform(0.3, 1) * (0.5 + 0.5 * big)))
    return mix(*out)


def quicken(start, end, first, last):
    """Times from start to end whose gaps go from first to last seconds."""
    out, t = [], start
    while t < end:
        out.append(t)
        t += first + (last - first) * (t - start) / (end - start)
    return out


def finish(rng, x, loud, room=0.8, wet=0.22, dark=1800, grit=0.6, floor=0.4, rasp=0.16):
    """Out in the open, evened out so that quiet parts still carry, and set to a loudness. Most of what makes a beast sound
    big sits under what a phone or a laptop can play, so the lowest notes are held back (floor) and the overtones a pushed
    throat gives them are brought up (grit): the ear hears the deep note from those. rasp is air torn by the same throat."""
    x = band(x, 34, None)
    deep = band(x, 0, 125, 0.6)
    body = band(x, 70, 1100)
    over = norm(band(np.tanh(norm(body, 2.6)), 260, 5200, 0.8), 1.0) * np.max(np.abs(x))
    torn = band(rng.standard_normal(len(x)), 900, 6500, 0.8) * band(np.abs(body), 0, 260)
    x = x - deep * (1 - floor) + over * grit + norm(torn, 1.0) * np.max(np.abs(x)) * rasp * 2.5
    x = air(rng, x, room, wet, dark)
    e = np.sqrt(np.convolve(x ** 2, np.ones(4410) / 4410, "same")) + 1e-4
    x = x * (np.max(e) / e) ** 0.2
    r = np.sqrt(np.mean(x[e > np.max(e) * 0.3] ** 2))
    x = x * loud / r
    x = np.tanh(x / 0.93) * 0.93
    x = x[:np.flatnonzero(np.abs(x) > 0.004)[-1] + 1]  # the echo ends where it can't be heard
    return x * swell(len(x), 0.002, 0.05)


# ---- Vinefang Stalker: dry and close. A rattle of quills, a hiss, and a scream that tears -------------------------

CAT = [(520, 260, 1.0), (1250, 380, 0.9), (2500, 700, 0.55), (4200, 1500, 0.3)]
CAT_LOW = [(240, 200, 1.0), (620, 260, 0.7), (1500, 500, 0.35)]
HISS = [(2600, 1800, 1.0), (5200, 3000, 0.8)]


def quills(rng, times, sec=0.024, gains=None):
    return ticks(rng, times, lambda i: rng.uniform(1500, 2700), sec, gains)


def scream(rng, sec, top, amp=None, pitch=None, rough=0.42):
    pitch = pitch or [(0, top * 0.45), (0.14, top), (0.55, top * 0.92), (0.8, top * 0.7), (1, top * 0.35)]
    open_ = [([(0, 480), (0.2, 850), (0.7, 800), (1, 420)], 320, 1.0), ([(0, 1100), (0.2, 1750), (0.7, 1600), (1, 1000)], 480, 1.0),
             (3000, 900, 0.6), (4600, 1800, 0.35)]
    return throat(rng, sec, pitch, open_, rough=rough, sub=[(0, 0.1), (0.5, 0.35), (1, 0.9)], sharp=22, breath=0.22, spread=0.045,
                  amp=amp, attack=0.05, release=sec * 0.3, push=1.3, slope=-0.5)


def snarl(rng, sec, pitch=68, amp=None, push=1.2):
    return throat(rng, sec, pitch, CAT_LOW + [(2400, 900, 0.16)], rough=0.85, sub=0.4, sharp=18, breath=0.45, spread=0.05, amp=amp, attack=0.04, release=sec * 0.3,
                  push=push, shake=0.55, rate=27)


def stalker_far(rng, up=1.0):
    y = mix((scream(rng, 1.5, 390 * up, rough=0.35), 0, 1), (scream(rng, 1.9, 330 * up, rough=0.45), 1.75, 0.85),
            (quills(rng, quicken(3.5, 4.6, 0.045, 0.13), gains=lambda i: 1 - i * 0.04), 0, 0.5))
    return finish(rng, far(rng, y, 1700, 2.2, 0.8), 0.17, 1.4, 0.3, 1500, rasp=0.03)


def stalker_roar(rng, up=1.0):
    rattle = quills(rng, quicken(0, 1.0, 0.06, 0.022), gains=lambda i: 0.35 + min(1, i / 30))
    y = mix((snarl(rng, 1.15, [(0, 52), (1, 84)], amp=[(0, 0.4), (1, 1)]), 0, 0.5), (rattle, 0, 1.3),
            (breath(rng, 0.5, HISS, amp=[(0, 0.1), (1, 1)], attack=0.2, release=0.05), 0.55, 0.6),
            (scream(rng, 1.75, 430 * up), 1.0, 1.25), (snarl(rng, 1.7, [(0, 95), (0.6, 88), (1, 50)]), 1.0, 0.4),
            (quills(rng, quicken(2.3, 3.1, 0.03, 0.12), gains=lambda i: max(0.2, 1 - i * 0.03)), 0, 1.1))
    return finish(rng, y, 0.34, 1.2, 0.25)


def stalker_light(rng, up=1.0):
    y = mix((quills(rng, quicken(0, 0.3, 0.028, 0.022)), 0, 2.0), (breath(rng, 0.42, HISS, amp=[(0, 0.6), (0.3, 1), (1, 0.4)], attack=0.01, release=0.15), 0.02, 0.8),
            (snarl(rng, 0.42, [(0, 100 * up), (1, 72 * up)]), 0.02, 0.6))
    return finish(rng, y, 0.26, 0.4, 0.12)


def stalker_heavy(rng, up=1.0):
    """Quills that tick faster and faster, a growl climbing under them, then a held breath before it springs."""
    beat = quicken(0, 1.08, 0.15, 0.02)
    y = mix((quills(rng, beat, 0.03, lambda i: 0.8 + 0.4 * i / len(beat)), 0, 2.4),
            (snarl(rng, 1.12, [(0, 58 * up), (0.7, 88 * up), (1, 130 * up)], amp=[(0, 0.7), (0.15, 0.45), (1, 1)]), 0, 0.6),
            (breath(rng, 1.1, [([(0, 1500), (1, 4800)], 1500, 1.0)], amp=[(0, 0.05), (1, 1)], attack=0.1, release=0.03), 0, 0.7))
    return finish(rng, y, 0.29, 0.4, 0.1)


def stalker_hurt(rng, up=1.0):
    y = mix((scream(rng, 0.42, 520 * up, pitch=[(0, 640 * up), (0.2, 560 * up), (1, 260 * up)]), 0, 1), (snarl(rng, 0.55, [(0, 110), (1, 60)]), 0.05, 0.8))
    return finish(rng, y, 0.3, 0.5, 0.15)


def stalker_death(rng, up=1.0):
    slow = quicken(1.5, 4.2, 0.035, 0.42)
    y = mix((scream(rng, 1.9, 470 * up, pitch=[(0, 380), (0.08, 520), (0.35, 430), (0.7, 220), (1, 90)], rough=[(0, 0.35), (1, 0.9)]), 0, 1.2),
            (snarl(rng, 2.6, [(0, 90), (0.5, 60), (1, 30)], amp=[(0, 1), (0.6, 0.7), (1, 0)]), 0.5, 0.9),
            (breath(rng, 1.6, [([(0, 1800), (1, 500)], 900, 1)], amp=[(0, 0.6), (1, 0)], attack=0.2, release=0.8), 2.5, 0.4),
            (quills(rng, slow, 0.035, lambda i: 1 - 0.5 * i / len(slow)), 0, 1.2), (boom(rng, 0.8, 80, 40), 2.35, 0.7),
            (rubble(rng, 0.6, 26, 400, 3500, [(0, 1), (1, 0)]), 2.35, 0.35))
    return finish(rng, y, 0.3, 1.2, 0.2)


def stalker_drop(rng, up=1.0):
    """Down through the branches and onto you."""
    y = mix((rubble(rng, 0.55, 46, 500, 4200, [(0, 0.3), (1, 1.2)], 0.09), 0, 0.7), (strikes.swish(rng, 0.5, 300, 1500, 0.75), 0.05, 0.6), (boom(rng, 0.9, 110, 42, 0.8), 0.52, 1.5),
            (snarl(rng, 0.5, [(0, 130), (1, 70)]), 0.5, 0.8), (rubble(rng, 0.5, 24, 400, 3000, [(0, 1), (1, 0)]), 0.55, 0.4))
    return finish(rng, y, 0.32, 0.7, 0.15)


def stalker_snare(rng, up=1.0):
    """A tail drawn back like rope, and its crack."""
    n = n_of(0.03)
    snap = band(rng.standard_normal(n), 900, 12000) * hit(n, 0.0002, 0.025)
    creak = quicken(0.0, 0.3, 0.018, 0.007)
    y = mix((ticks(rng, creak, lambda i: 420 + 26 * i, 0.02), 0, 0.35), (strikes.swish(rng, 0.24, 700, 4200, 0.8), 0.24, 0.9), (snap, 0.43, 2.4), (snap[::-1] * 0.4, 0.4, 1),
            (boom(rng, 0.35, 150, 60, 0.6), 0.44, 0.9), (rubble(rng, 0.35, 16, 700, 3500, [(0, 1), (1, 0)]), 0.46, 0.35))
    return finish(rng, y, 0.27, 0.6, 0.18)


def stalker_rake(rng, up=1.0):
    """One slash: four claws a hair apart."""
    y = mix((strikes.swish(rng, 0.2, 900, 3600, 0.5), 0, 0.8), *[(strikes.tear(rng, 0.1), 0.08 + 0.016 * i, 0.8) for i in range(4)],
            (ring([(2300 * up, 1), (3650 * up, 0.6), (5900 * up, 0.4)], 0.2, 0.16), 0.09, 0.22), (snarl(rng, 0.24, [(0, 150), (1, 100)]), 0.03, 0.6))
    return finish(rng, y, 0.29, 0.3, 0.1)


# ---- Frostmane Colossus: the biggest chest there is. A horn you feel, ice that splits ----------------------------------

TRUNK = [(170, 110, 1.0), (390, 170, 0.8), (820, 300, 0.42), (1500, 600, 0.16)]
CHEST = [(120, 100, 1.0), (300, 160, 0.8), (680, 280, 0.4), (1300, 600, 0.12)]


def horn(rng, sec, pitch, rough=0.12, amp=None, attack=0.18):
    """Its call: a note like a great brass horn that opens as it swells."""
    open_ = [([(0, 150), (0.3, 260), (1, 170)], 130, 1.0), ([(0, 330), (0.3, 640), (1, 380)], 240, 0.9), ([(0, 800), (0.35, 1500), (1, 800)], 600, 0.45), (2600, 1200, 0.12)]
    return throat(rng, sec, pitch, open_, rough=rough, sub=[(0, 0.5), (0.25, 0.1), (0.7, 0.2), (1, 0.8)], sharp=26, breath=0.04, spread=0.007, amp=amp,
                  attack=attack, release=sec * 0.35, push=1.1, slope=-1.0, chest=0.35)


def bellow(rng, sec, pitch=44, amp=None, shake=0.35, push=1.0):
    return throat(rng, sec, pitch, CHEST, rough=0.6, sub=0.35, sharp=16, breath=0.35, spread=0.05, amp=amp, attack=0.07, release=sec * 0.35, push=push,
                  shake=shake, rate=17, chest=0.45)


def ice(rng, size=1.0, sec=0.5):
    """Thick ice splitting: a crack that sings and drops in pitch, as it does across a frozen lake."""
    n = n_of(sec)
    t = np.arange(n) / SR
    f = (260 + 2600 * np.exp(-t * 26)) / size
    zing = np.sin(2 * np.pi * np.cumsum(f) / SR) * hit(n, 0.001, sec * 0.7)
    return mix((zing, 0, 0.55), (strikes.crack(rng, 620 / size, 0.1, 5), 0, 1.0), (boom(rng, 0.35, 130 / size, 55, 0.4), 0, 0.4))


def colossus_far(rng, down=1.0):
    y = mix((horn(rng, 2.6, [(0, 58 * down), (0.18, 87 * down), (0.75, 85 * down), (1, 62 * down)]), 0, 1), (horn(rng, 3.0, [(0, 52 * down), (0.15, 66 * down), (0.7, 64 * down), (1, 44 * down)]), 2.7, 0.95))
    return finish(rng, far(rng, y, 1100, 2.6, 0.8), 0.2, 1.8, 0.3, 1100, rasp=0.02)


def colossus_roar(rng, down=1.0):
    y = mix((bellow(rng, 0.8, [(0, 36), (1, 52)], amp=[(0, 0.3), (1, 1)]), 0, 0.7), (horn(rng, 2.7, [(0, 66 * down), (0.12, 116 * down), (0.55, 110 * down), (0.8, 84 * down), (1, 48 * down)], rough=0.16, attack=0.1), 0.65, 1.5),
            (bellow(rng, 2.6, [(0, 58), (0.5, 50), (1, 34)], push=1.4), 0.7, 0.5), (ice(rng, 1.1), 0.68, 0.7), (ice(rng, 1.5), 1.7, 0.55), (ice(rng, 0.9), 2.25, 0.45), (boom(rng, 1.6, 80, 30), 0.66, 0.8))
    return finish(rng, y, 0.38, 1.6, 0.28, 1400)


def colossus_light(rng, down=1.0):
    y = mix((bellow(rng, 0.45, [(0, 78 * down), (1, 54 * down)], shake=0.2, push=1.3), 0, 1), (breath(rng, 0.4, [([(0, 900), (1, 400)], 500, 1)], amp=[(0, 1), (1, 0.2)], attack=0.01), 0, 0.5), (strikes.crack(rng, 700, 0.08, 2), 0, 0.35))
    return finish(rng, y, 0.29, 0.5, 0.12)


def colossus_heavy(rng, down=1.0):
    """One hard crack, then ice groaning up under strain and a chest filling, cut short as it lets go."""
    n = n_of(1.12)
    strain = throat(rng, 1.12, [(0, 62 * down), (0.6, 96 * down), (1, 165 * down)], [([(0, 300), (1, 620)], 160, 1.0), ([(0, 760), (1, 1500)], 300, 0.7), (2600, 900, 0.15)],
                    rough=[(0, 1.1), (1, 0.5)], sub=0.3, sharp=30, breath=0.1, throats=2, amp=[(0, 0.4), (1, 1)], release=0.04, push=0.8)
    y = mix((ice(rng, 1.2, 0.4), 0, 0.9), (strain, 0, 0.75), (bellow(rng, 1.12, [(0, 34), (1, 58)], amp=[(0, 0.5), (1, 1)]), 0, 0.8),
            (ticks(rng, quicken(0.25, 1.08, 0.12, 0.03), lambda i: 900 + 60 * i, 0.03), 0, 0.35), (band(rng.standard_normal(n), 60, 260) * np.linspace(0, 1, n) ** 2, 0, 0.5))
    return finish(rng, y, 0.32, 0.5, 0.12, 1500)


def colossus_hurt(rng, down=1.0):
    y = mix((horn(rng, 0.7, [(0, 150 * down), (0.25, 122 * down), (1, 62 * down)], rough=0.25, attack=0.02), 0, 1.2), (bellow(rng, 0.7, [(0, 70), (1, 40)]), 0, 0.4), (ice(rng, 0.8, 0.3), 0.01, 0.8))
    return finish(rng, y, 0.32, 0.7, 0.16, 1500)


def colossus_death(rng, down=1.0):
    y = mix((horn(rng, 3.4, [(0, 90 * down), (0.08, 124 * down), (0.35, 92 * down), (0.7, 52 * down), (1, 30 * down)], rough=[(0, 0.12), (1, 0.6)], attack=0.06), 0, 1.4),
            (bellow(rng, 3.4, [(0, 56), (0.5, 40), (1, 24)], amp=[(0, 1), (0.7, 0.8), (1, 0.1)]), 0.1, 0.5), *[(ice(rng, rng.uniform(0.9, 1.8)), at, 0.4) for at in (0.3, 1.2, 1.9, 2.5, 2.9)],
            (boom(rng, 2.2, 85, 27, 0.9), 3.05, 2.0), (rubble(rng, 1.8, 70, 120, 2600, [(0, 1), (0.3, 0.6), (1, 0.05)], 0.2), 3.08, 0.7),
            (breath(rng, 1.4, [([(0, 700), (1, 250)], 400, 1)], amp=[(0, 0.7), (1, 0)], release=0.8), 3.7, 0.3))
    return finish(rng, y, 0.34, 1.8, 0.25, 1300)


def colossus_avalanche(rng, down=1.0):
    n = n_of(2.2)
    roll = band(rng.standard_normal(n), 45, 380) * curve([(0, 1), (0.25, 0.9), (1, 0)], n) * (0.7 + 0.3 * wander(rng, n, 14))
    spray = band(rng.standard_normal(n), 900, 6000) * curve([(0, 0.2), (0.2, 1), (1, 0)], n) * (0.7 + 0.3 * wander(rng, n, 20))
    y = mix((boom(rng, 1.4, 95, 30, 0.9), 0, 1.7), (boom(rng, 1.4, 88, 30, 0.9), 0.07, 1.2), (roll, 0.03, 2.2), (spray, 0.05, 0.16), (rubble(rng, 1.8, 60, 110, 1500, [(0, 1), (1, 0.05)], 0.22), 0.05, 0.6), (ice(rng, 1.4), 0.03, 0.5))
    return finish(rng, y, 0.35, 1.0, 0.18, 1400)


def colossus_boulder(rng, down=1.0):
    """Ice torn out of the ground, thrown, and breaking."""
    y = mix((ice(rng, 1.3, 0.45), 0, 0.8), (rubble(rng, 0.4, 24, 200, 2500, [(0, 1), (1, 0.2)]), 0.02, 0.5), (strikes.swish(rng, 0.7, 120, 700, 0.5, 0.8), 0.3, 1.1), (bellow(rng, 0.5, [(0, 80), (1, 55)]), 0.32, 0.6),
            (boom(rng, 1.1, 120, 36, 0.9), 1.0, 1.7), (ice(rng, 0.7), 1.0, 0.8), (rubble(rng, 0.9, 50, 300, 5200, [(0, 1.2), (1, 0)], 0.1), 1.01, 0.6))
    return finish(rng, y, 0.32, 0.9, 0.16, 1700)


def colossus_hug(rng, down=1.0):
    y = mix((boom(rng, 0.5, 120, 45, 0.7), 0, 1.3), (bellow(rng, 0.9, [(0, 50), (0.7, 74), (1, 60)], push=1.4), 0.04, 0.8), *[(strikes.crack(rng, 480 - 60 * i, 0.09, 4), 0.28 + 0.17 * i, 0.6) for i in range(3)])
    return finish(rng, y, 0.32, 0.5, 0.12, 1500)


# ---- Miremother: wet all through. A croak that beats like a drum, bubbles coming up under it -----------------------------

GULLET = [([(0, 190), (0.5, 330), (1, 210)], 130, 1.0), ([(0, 480), (0.5, 760), (1, 500)], 200, 0.8), (1350, 380, 0.3), (2600, 900, 0.1)]


def croak(rng, sec, pitch=74, rate=19, amp=None, mouth=GULLET, push=1.2, wet=1.0, shake=0.95):
    """Slow separate beats of a deep note, each opening a wet mouth: too slow to be a growl, too heavy to be a frog."""
    y = throat(rng, sec, pitch, mouth, rough=0.2, sub=0.25, sharp=18, breath=0.1, spread=0.02, amp=amp, attack=0.03, release=sec * 0.18, push=push, shake=shake, rate=rate, chest=0.5)
    return mix((y, 0, 1), (bubbles(rng, sec, int(16 * sec * wet), 130, 900), 0, 0.22 * wet)) if wet else y


def gulp(rng, down=1.0):
    n = n_of(0.22)
    f = np.interp(np.linspace(0, 1, n), [0, 0.35, 1], [260 * down, 95 * down, 330 * down])
    return drive(np.sin(2 * np.pi * np.cumsum(f) / SR) * swell(n, 0.01, 0.12), 0.7) + strikes.squelch(rng, 0.22, 12, 200, 900)[:n] * 0.5


def mud(rng, sec=0.8, size=1.0):
    """A great weight into mud: the slap, the suck, and drops coming back down."""
    n = n_of(sec)
    slap = band(rng.standard_normal(n), 140, 1500) * hit(n, 0.002, 0.28)
    return mix((slap, 0, 1.3), (boom(rng, sec, 105 / size, 36, 0.5), 0, 1.2), (strikes.squelch(rng, 0.4, 22, 120, 700), 0.05, 0.8), (bubbles(rng, sec, 22, 110, 1200, [(0, 1), (1, 0.1)]), 0.12, 0.45),
               (rubble(rng, sec, 24, 500, 2600, [(0, 0.2), (0.4, 1), (1, 0.1)], 0.05), 0.1, 0.25))


def mire_far(rng, down=1.0):
    y = mix(*[(croak(rng, d, [(0, 60 * down), (0.6, 82 * down), (1, 56 * down)], rate=r, amp=[(0, 0.4), (0.5, 1), (1, 0.6)], wet=0.6), at, g) for at, d, r, g in ((0, 1.0, 15, 0.7), (1.25, 1.1, 14, 0.85), (2.6, 2.0, [(0, 16), (1, 8)], 1))],
            (bubbles(rng, 1.6, 16, 90, 420), 3.6, 0.3))
    return finish(rng, far(rng, y, 1100, 2.0, 0.65), 0.2, 1.4, 0.25, 1200, rasp=0.02)


def mire_roar(rng, down=1.0):
    wide = [([(0, 200), (0.4, 480), (1, 230)], 200, 1.0), ([(0, 520), (0.4, 1050), (1, 560)], 320, 0.9), (1900, 700, 0.4), (3200, 1200, 0.15)]
    y = mix((gulp(rng), 0, 0.8), (croak(rng, 0.9, [(0, 52), (1, 74)], rate=[(0, 9), (1, 24)], amp=[(0, 0.5), (1, 1)]), 0.2, 0.8),
            (croak(rng, 2.3, [(0, 80 * down), (0.2, 128 * down), (0.6, 110 * down), (1, 50 * down)], rate=[(0, 21), (0.6, 17), (1, 7)], mouth=wide, push=1.7, shake=[(0, 0.8), (1, 1)]), 1.0, 1.2),
            (bubbles(rng, 2.6, 70, 90, 900, [(0, 0.5), (0.4, 1), (1, 0.4)]), 0.9, 0.5), (mud(rng, 1.0), 1.0, 0.5))
    return finish(rng, y, 0.36, 1.2, 0.2, 1500)


def mire_light(rng, down=1.0):
    y = mix((gulp(rng, down), 0, 1), (croak(rng, 0.36, [(0, 110 * down), (1, 72 * down)], rate=30, shake=0.8), 0.12, 1))
    return finish(rng, y, 0.29, 0.35, 0.1, 1600)


def mire_heavy(rng, down=1.0):
    """A slap of wet lips, then its throat pouch filling: beats that run together as the note climbs."""
    fill = [([(0, 170), (1, 420)], 120, 1.0), ([(0, 420), (1, 1150)], 200, 0.9), (2400, 800, 0.12)]
    y = mix((strikes.squelch(rng, 0.16, 12, 200, 900), 0, 1.0), (gulp(rng, 0.8), 0, 0.7), (croak(rng, 1.06, [(0, 56 * down), (0.7, 88 * down), (1, 140 * down)], rate=[(0, 7), (1, 24)], amp=[(0, 0.75), (1, 1)], mouth=fill, wet=0.5), 0.06, 1),
            (bubbles(rng, 1.0, 40, 180, 1100, [(0, 0.2), (1, 1.2)], 2.3), 0.1, 0.45))
    return finish(rng, y, 0.31, 0.4, 0.1, 1600)


def mire_hurt(rng, down=1.0):
    y = mix((croak(rng, 0.55, [(0, 210 * down), (0.25, 165 * down), (1, 70 * down)], rate=38, shake=0.7, push=1.6), 0, 1), (strikes.squelch(rng, 0.3, 18, 200, 1200), 0, 0.7))
    return finish(rng, y, 0.31, 0.5, 0.12, 1700)


def mire_death(rng, down=1.0):
    y = mix((croak(rng, 1.3, [(0, 120), (0.2, 165), (1, 80)], rate=[(0, 34), (1, 20)], push=1.7, shake=0.6), 0, 1.1), (croak(rng, 2.7, [(0, 84), (0.5, 58), (1, 30)], rate=[(0, 18), (0.5, 9), (1, 3.5)], amp=[(0, 1), (0.7, 0.8), (1, 0.3)]), 1.25, 1),
            (mud(rng, 1.4, 1.3), 3.3, 1.2), (bubbles(rng, 2.2, 34, 70, 420, [(0, 1), (1, 0.15)]), 3.6, 0.6), (gulp(rng, 0.55), 5.2, 0.5))
    return finish(rng, y, 0.32, 1.2, 0.18, 1400)


def mire_tongue(rng, down=1.0):
    n = n_of(0.3)
    stretch = np.sin(2 * np.pi * np.cumsum(np.linspace(140, 620, n) * (1 + 0.05 * wander(rng, n, 60))) / SR) * swell(n, 0.01, 0.08)
    y = mix((strikes.squelch(rng, 0.14, 12, 250, 1200), 0, 0.9), (strikes.swish(rng, 0.26, 400, 2200, 0.7), 0.05, 0.9), (drive(stretch, 0.8), 0.05, 0.25), (strikes.thud(rng, 0.25, 170, 60, 1600), 0.29, 1.3), (strikes.squelch(rng, 0.3, 20, 160, 900), 0.29, 1.0),
            (croak(rng, 0.45, [(0, 70), (1, 96)], rate=24), 0.42, 0.6))
    return finish(rng, y, 0.29, 0.4, 0.1, 1700)


def mire_flop(rng, down=1.0):
    y = mix((strikes.swish(rng, 0.55, 110, 520, 0.8, 0.8), 0, 0.9), (mud(rng, 1.3, 1.2), 0.5, 1.6), (croak(rng, 0.6, [(0, 92), (1, 50)], rate=20), 0.54, 0.6))
    return finish(rng, y, 0.34, 0.8, 0.15, 1500)


def mire_croak(rng, down=1.0):
    """The ground croak: one beat of three, a pressure you hear before you feel it."""
    y = mix((croak(rng, 0.62, [(0, 58 * down), (0.3, 92 * down), (1, 44 * down)], rate=[(0, 26), (1, 13)], push=1.8, shake=0.7), 0, 1.2), (boom(rng, 0.8, 120, 32, 0.5), 0.02, 1.2), (bubbles(rng, 0.6, 26, 90, 600), 0.08, 0.45))
    return finish(rng, y, 0.36, 0.8, 0.18, 1400)


KINDS = {
    "stalker": {"far": stalker_far, "roar": stalker_roar, "light": stalker_light, "heavy": stalker_heavy, "hurt": stalker_hurt, "death": stalker_death,
                "drop": stalker_drop, "snare": stalker_snare, "rake": stalker_rake},
    "colossus": {"far": colossus_far, "roar": colossus_roar, "light": colossus_light, "heavy": colossus_heavy, "hurt": colossus_hurt, "death": colossus_death,
                 "avalanche": colossus_avalanche, "boulder": colossus_boulder, "hug": colossus_hug},
    "mire": {"far": mire_far, "roar": mire_roar, "light": mire_light, "heavy": mire_heavy, "hurt": mire_hurt, "death": mire_death,
             "tongue": mire_tongue, "flop": mire_flop, "croak": mire_croak},
}
COPIES = {"hurt": 3, "death": 1}  # how many of each: a death is heard once a fight, the rest twice over

# Seconds into a sound at which its blow lands, where the game shows what leads up to it by itself: it starts there.
FROM = {("stalker", "drop"): 0.5, ("stalker", "snare"): 0.38, ("mire", "flop"): 0.48, ("mire", "tongue"): 0.2, ("ravager", "whirl"): 0.2, ("wreck", "door"): 0.22,
        ("wreck", "shell"): 0.24, ("hart", "toss"): 0.1, ("ribwalker", "reap"): 0.08, ("dune", "sting"): 0.08, ("gloam", "hood"): 0.08}
# The colossus tears its boulder out, throws it, and it breaks where it lands: two sounds of one.
FROM_TO = {("colossus", "hurl"): ("boulder", 0.26, 0.98), ("colossus", "boulder"): ("boulder", 0.99, None)}
# Seconds into each opening roar at which it opens its mouth. In the middle of a fight it roars from there.
MOUTH_OPENS = {"stalker": 1.0, "colossus": 0.65, "mire": 1.0, "ravager": 0.94, "rime": 1.1, "bellow": 0.74, "wreck": 0.94, "dune": 0.87, "hart": 0.94, "scree": 0.84, "warden": 0.99,
               "keeper": 0.79, "highwing": 0.94, "mantis": 0.94, "elder": 0.84, "sun": 0.49, "cinder": 0.79, "undertow": 0.89, "ribwalker": 0.89, "gloam": 1.14}
CRY = 2.4  # seconds


def part(make, start, end):
    def cut(rng, k):
        x = make(rng, k)[n_of(start):None if end is None else n_of(end)]
        return x * swell(len(x), 0.004, 0.05 if end is None else 0.3)
    return cut


def kinds():
    """Every apex body, and what each of its sounds is made by."""
    import apex_beasts as beasts  # it is made with the tools above
    out = {**{body: {"idle": beasts.IDLES[body], **slots} for body, slots in KINDS.items()}, **beasts.KINDS}
    for body, slots in out.items():
        out[body] = {slot: part(make, FROM[body, slot], None) if (body, slot) in FROM else make for slot, make in slots.items()}
        out[body]["cry"] = part(slots["roar"], MOUTH_OPENS[body], MOUTH_OPENS[body] + CRY)
        for (b, slot), (whole, start, end) in FROM_TO.items():
            if b == body: out[body][slot] = part(slots[whole], start, end)
    return out


def render():
    out, seed = {}, 5000
    for body, slots in kinds().items():
        for slot, make in slots.items():
            for i in range(COPIES.get(slot, 2)):
                out[f"apex/{body}/{slot}{i + 1}"] = (seed + i, lambda r, make=make, i=i: make(r, 1.0 + (0, -0.05, 0.06)[i]))
            seed += 10
    return out
