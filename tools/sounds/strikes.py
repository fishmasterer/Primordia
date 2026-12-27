"""Fight and body sounds: teeth, horn, bone, hide and wet things, built from what each is made of.

Bone and horn ring for a moment (ring); hide is a low thud that drops in pitch (thud); anything swung is noise whose
pitch rises and falls as it goes past (swish); wet things are bubbles and clicks (squelch).
"""
import numpy as np

from dsp import SR, air, band, drive, hit, mix, moving, n_of, ring, rms_to, swell, wander


def thud(rng, sec=0.3, top=150, low=45, skin=900):
    n = n_of(sec)
    t = np.arange(n) / SR
    f = low + (top - low) * np.exp(-t * 28)
    body = np.sin(2 * np.pi * np.cumsum(f) / SR) * hit(n, 0.002, sec)
    slap = band(rng.standard_normal(n), 150, skin) * hit(n, 0.001, sec * 0.35)
    return body + slap * 1.1


def crack(rng, base=900, sec=0.09, splinters=4):
    """Something hard giving way: a snap, then smaller ones close behind."""
    out = [(band(rng.standard_normal(n_of(sec)), 700, 9000) * hit(n_of(sec), 0.0004, sec * 0.5), 0, 0.9),
           (ring([(base, 1), (base * 2.3, 0.7), (base * 3.9, 0.5), (base * 6.1, 0.3)], sec, sec), 0, 0.7)]
    for _ in range(splinters):
        d = rng.uniform(0.012, 0.03)
        out.append((band(rng.standard_normal(n_of(d)), 1500, 10000) * hit(n_of(d), 0.0003, d), rng.uniform(0.012, 0.11), rng.uniform(0.15, 0.6)))
    return mix(*out)


def tooth(rng, base):
    return ring([(base, 1), (base * 1.52, 0.6), (base * 2.7, 0.45), (base * 4.2, 0.25)], 0.06, 0.045) \
        + band(rng.standard_normal(n_of(0.06)), 2000, 11000) * hit(n_of(0.06), 0.0003, 0.02) * 0.6


def swish(rng, sec=0.22, lo=500, hi=2200, peak=0.55, wide=0.55):
    n = n_of(sec)

    def g(f, at):
        c = lo * (hi / lo) ** np.exp(-((at - peak) / 0.28) ** 2)
        return np.exp(-(np.log2(np.maximum(f, 20) / c) / wide) ** 2)
    e = np.exp(-((np.linspace(0, 1, n) - peak) / 0.24) ** 2)
    return moving(rng.standard_normal(n), g, 512) * e * swell(n, 0.01, 0.03)


def squelch(rng, sec=0.18, count=9, lo=250, hi=1100):
    out = [(band(rng.standard_normal(n_of(sec)), 200, 1800) * hit(n_of(sec), 0.004, sec) * (0.6 + 0.4 * wander(rng, n_of(sec), 60)), 0, 0.5)]
    for _ in range(count):
        d, f = rng.uniform(0.012, 0.045), rng.uniform(lo, hi)
        n = n_of(d)
        out.append((np.sin(2 * np.pi * np.cumsum(np.linspace(f, f * rng.uniform(1.2, 2.2), n)) / SR) * hit(n, 0.002, d), rng.uniform(0, sec), rng.uniform(0.2, 0.7)))
    return mix(*out)


def tear(rng, sec=0.12):
    n = n_of(sec)
    grains = (rng.random(n) < 0.02) * rng.standard_normal(n) * 6
    return band(grains + rng.standard_normal(n) * 0.2, 1200, 8000) * swell(n, 0.004, sec * 0.7)


# ---- bites, one per mouth ---------------------------------------------------------------------------------

def nip(r, i):
    return mix((tooth(r, 2100 + 150 * i), 0, 0.8), (tooth(r, 2500), 0.016, 0.5), (thud(r, 0.1, 260, 110, 1500), 0.005, 0.5))


def fangs(r, i):
    return mix((swish(r, 0.12, 700, 2600), 0, 0.35), (tooth(r, 1350 + 90 * i), 0.085, 1), (tooth(r, 1720), 0.098, 0.8), (tooth(r, 1080), 0.108, 0.6),
               (thud(r, 0.18, 170, 65, 1200), 0.09, 0.8), (squelch(r, 0.12, 6), 0.11, 0.35))


def crusher(r, i):
    return mix((thud(r, 0.35, 120, 38, 700), 0, 1.1), *[(crack(r, 420 + 90 * k + 30 * i, 0.1, 5), 0.01 + 0.045 * k + r.uniform(0, 0.02), 0.9 - 0.15 * k) for k in range(4)], (squelch(r, 0.2, 7, 160, 600), 0.1, 0.3))


def beak(r, i):
    return mix((ring([(1150 + 70 * i, 1), (2650, 0.8), (4300, 0.4)], 0.07, 0.05), 0, 1), (ring([(1300, 1), (2900, 0.8)], 0.06, 0.04), 0.055, 0.7), (thud(r, 0.08, 300, 140, 2000), 0, 0.4))


def gore(r, i):
    return mix((swish(r, 0.2, 260, 1000), 0, 0.5), (thud(r, 0.32, 150, 42, 800), 0.13, 1.1), (ring([(330 + 20 * i, 1), (760, 0.6), (1500, 0.35)], 0.12, 0.09), 0.13, 0.55), (tear(r, 0.14), 0.15, 0.4))


def chomp(r, i):
    return mix((thud(r, 0.16, 210, 85, 900), 0, 1), (ring([(620 + 40 * i, 1), (1400, 0.4)], 0.06, 0.05), 0, 0.5), (tear(r, 0.1), 0.02, 0.35), (thud(r, 0.12, 190, 90, 700), 0.12, 0.5))


def slurp(r, i):
    n = n_of(0.2)
    pull = moving(r.standard_normal(n), lambda f, at: np.exp(-(np.log2(np.maximum(f, 20) / (350 + 1500 * at)) / 0.4) ** 2), 512) * np.linspace(0.1, 1, n)
    return mix((pull, 0, 0.8), (squelch(r, 0.16, 10, 350, 1300), 0.15, 0.8), (thud(r, 0.1, 260, 100, 700), 0.19, 0.6))


# ---- blows -------------------------------------------------------------------------------------------------

def claws(r, i):
    return mix(*[(swish(r, 0.15, 900 + 150 * k, 4200 + 300 * i, 0.6), 0.028 * k, 0.8) for k in range(3)], (tear(r, 0.13), 0.11, 0.55))


def swing(r, i):
    """Air only: a limb swung, a dash or a sidestep, before anything is hit."""
    return swish(r, 0.3, 260 + 30 * i, 1500 + 120 * i, 0.55)


def heavy(r, i):
    return mix((swish(r, 0.16, 250, 900), 0, 0.4), (drive(thud(r, 0.42, 170, 36, 1100), 0.5), 0.1, 1.2), (crack(r, 300 + 40 * i, 0.08, 2), 0.1, 0.3))


def soft(r, i):
    return mix((thud(r, 0.2, 190 + 12 * i, 75, 900), 0, 1))


def glance(r, i):
    """A blow sliding off a shell: hard, hollow and short, never metal."""
    b = 720 + 60 * i
    return mix((ring([(b, 1), (b * 1.83, 0.7), (b * 2.94, 0.5), (b * 4.6, 0.3)], 0.2, 0.13), 0, 1), (tear(r, 0.12), 0.012, 0.35), (thud(r, 0.12, 260, 130, 1500), 0, 0.45))


def tail(r, i):
    return mix((swish(r, 0.26, 140, 620, 0.7), 0, 0.7), (drive(thud(r, 0.55, 140, 30, 600), 0.6), 0.19, 1.3), (band(r.standard_normal(n_of(0.4)), 300, 3500) * hit(n_of(0.4), 0.02, 0.4), 0.2, 0.16))


def bone(r, i):
    return mix((crack(r, 620 + 60 * i, 0.12, 9), 0, 1), (crack(r, 480, 0.1, 5), 0.07, 0.6), (thud(r, 0.16, 160, 60, 600), 0, 0.5))


def crash(r, i):
    """A charge landing: weight, bones and ground together."""
    return mix((drive(thud(r, 0.6, 130, 28, 900), 0.8), 0, 1.4), (heavy(r, i), 0.0, 0.4), (crack(r, 260, 0.12, 6), 0.02, 0.5), (band(r.standard_normal(n_of(0.6)), 200, 2600) * hit(n_of(0.6), 0.03, 0.6), 0.05, 0.22))


def parry(r, i):
    """Horn caught on horn: a bright double knock that hangs in the air, so it reads as 'you did it'."""
    b = 1040 + 40 * i
    knock = ring([(b, 1), (b * 1.5, 0.6), (b * 2.76, 0.5), (b * 5.4, 0.2)], 0.5, 0.42)
    return mix((knock, 0, 0.8), (ring([(b * 1.335, 1), (b * 2.0, 0.6), (b * 3.7, 0.3)], 0.6, 0.55), 0.035, 0.8), (crack(r, 1500, 0.05, 1), 0, 0.5), (thud(r, 0.12, 240, 110, 1500), 0, 0.4))


def brace(r, i):
    return mix((thud(r, 0.26, 130, 52, 650), 0, 1.1), (ring([(240 + 15 * i, 1), (515, 0.6), (980, 0.3)], 0.14, 0.12), 0, 0.6))


def broken(r, i):
    return mix((brace(r, i), 0, 0.8), (crack(r, 380, 0.12, 12), 0.015, 1), (crack(r, 700, 0.1, 8), 0.09, 0.6), (swish(r, 0.3, 900, 250, 0.2), 0.05, 0.25))


def spit(r, i):
    n = n_of(0.13)
    return mix((band(r.standard_normal(n), 500, 3500) * swell(n, 0.004, 0.09), 0, 0.6), (squelch(r, 0.1, 6, 400, 1500), 0, 0.7), (thud(r, 0.07, 420, 180, 1200), 0, 0.5), (swish(r, 0.2, 800, 1900, 0.3), 0.05, 0.4))


def splat(r, i):
    n = n_of(0.5)
    fizz = band((r.random(n) < 0.012) * r.standard_normal(n) * 5, 2500, 12000) * hit(n, 0.02, 0.7)
    return mix((thud(r, 0.12, 330, 120, 1600), 0, 0.7), (squelch(r, 0.24, 16, 250, 1300), 0, 0.9), (fizz, 0.06, 0.45))


def leap(r, i):
    return mix((thud(r, 0.14, 150, 70, 800), 0, 0.6), (swish(r, 0.42, 240, 850 + 70 * i, 0.35, 0.7), 0.02, 0.9))


KINDS = {  # file: (how it is made, loudness)
    "bite/nip": (nip, 0.17), "bite/fangs": (fangs, 0.2), "bite/crusher": (crusher, 0.23), "bite/beak": (beak, 0.17), "bite/gore": (gore, 0.22),
    "bite/chomp": (chomp, 0.18), "bite/slurp": (slurp, 0.16), "combat/claws": (claws, 0.17), "combat/swing": (swing, 0.15), "combat/heavy": (heavy, 0.25), "combat/soft": (soft, 0.17),
    "combat/glance": (glance, 0.17), "combat/tail": (tail, 0.25), "combat/bone": (bone, 0.2), "combat/crash": (crash, 0.27), "combat/parry": (parry, 0.2),
    "combat/brace": (brace, 0.2), "combat/brace_break": (broken, 0.22), "combat/spit": (spit, 0.15), "combat/splat": (splat, 0.16), "move/leap": (leap, 0.15)}
VARIANTS = 3


def render():
    out = {}
    for k, (name, (make, loud)) in enumerate(KINDS.items()):
        for i in range(VARIANTS):
            out[f"{name}{i + 1}"] = (4000 + 10 * k + i, lambda r, make=make, i=i, loud=loud: rms_to(air(r, band(make(r, i), 28, 14000), 0.22, 0.08), loud))
    return out
