"""What the rooms of a ship sound like: one small quiet sound now and then from what stands in each (core/voyage/ship/RoomNoise.java).

They are one channel each, so the game can place them, and dry and close, as things in a small room are.
"""
import numpy as np

from dsp import SR, air, band, hit, mix, n_of, ring, rms_to, swell, wander
from places import bubble


def room(r, x, dark=3200):
    """Close walls: a short, dark tail."""
    return air(r, x, 0.22, 0.18, dark)


def hiss(r, sec, lo, hi, attack=0.1):
    n = n_of(sec)
    return band(r.standard_normal(n), lo, hi) * swell(n, attack, sec * 0.7)


def pipes(r, i):
    """Hot metal settling, and a breath of steam."""
    ticks = [(ring([(f, 1), (f * 2.7, 0.4)], 0.12, 0.07), 0.16 * k + r.uniform(0, 0.09), r.uniform(0.3, 1)) for k, f in enumerate(r.uniform(620, 1150, 4 + i))]
    return room(r, mix(*ticks, (hiss(r, 0.9, 900, 3600), 0.35 + 0.1 * i, 0.5)))


def blips(r, i):
    """The dash saying that all is well: two or three soft round notes."""
    notes = [(587, 880), (659, 988, 880), (880, 587)][i]
    return room(r, mix(*[(ring([(f, 1), (f * 2, 0.12)], 0.35, 0.28, 0.012), 0.17 * k, 0.9 - 0.2 * k) for k, f in enumerate(notes)]), 2600)


def chart(r, i):
    """Stars turning over the table: a slow sweep of glassy notes."""
    base = [440, 523, 392][i]
    return room(r, mix(*[(ring([(base * m, 1), (base * m * 3.01, 0.08)], 1.1, 0.9, 0.08), 0.19 * k, 0.75) for k, m in enumerate((1, 1.5, 2, 2.25))]), 4200)


def servo(r, i):
    """The guns' desk trying its bearings: a small motor, then a click."""
    n = n_of(0.55 + 0.1 * i)
    f = np.interp(np.linspace(0, 1, n), (0, 0.2, 0.8, 1), (90, 210 + 20 * i, 225 + 20 * i, 110))
    p = 2 * np.pi * np.cumsum(f) / SR
    motor = (np.sin(p) + 0.4 * np.sin(2 * p) + 0.25 * np.sin(5 * p)) * swell(n, 0.06, 0.12)
    return room(r, band(mix((motor, 0, 1), (ring([(1300, 1), (2900, 0.5)], 0.06, 0.03), n / SR, 1.2)), 80, 3000))


def simmer(r, i):
    """A pot kept warm."""
    return room(r, mix(*[(bubble(r, 180, 620), r.uniform(0, 1.5), r.uniform(0.3, 1)) for _ in range(12 + 3 * i)], (hiss(r, 1.6, 500, 2200, 0.5), 0, 0.12)))


def pulse(r, i):
    """The medic's station counting a heartbeat, low and soft."""
    beat = mix((ring([(330, 1)], 0.3, 0.2, 0.015), 0, 1), (ring([(262, 1)], 0.3, 0.22, 0.015), 0.19, 0.7))
    return room(r, mix(*[(beat, 0.95 * k, 1) for k in range(2 + i % 2)]), 2200)


def glass(r, i):
    """Something bubbling in a flask, and the flask against its stand."""
    f = [1480, 1660, 1320][i]
    return room(r, mix(*[(bubble(r, 700, 1900), r.uniform(0, 1.1), r.uniform(0.2, 0.8)) for _ in range(9)], (ring([(f, 1), (f * 2.76, 0.4)], 0.5, 0.35, 0.002), 0.5 + 0.2 * i, 0.35)), 4200)


def leaves(r, i):
    """Water dripping from leaf to leaf, and the leaves giving way."""
    n = n_of(1.4)
    rustle = band((r.random(n) < 0.012) * r.standard_normal(n), 1500, 5200) * (0.5 + 0.5 * wander(r, n, 5)) * swell(n, 0.4, 0.8)
    return room(r, mix((rustle, 0, 1.6), *[(bubble(r, 800, 1700), 0.25 + 0.4 * k + r.uniform(0, 0.15), 0.8 - 0.15 * k) for k in range(3)]), 4200)


def boards(r, i):
    """A bunk or a floor board giving a little."""
    n = n_of(0.5 + 0.12 * i)
    rate = np.interp(np.linspace(0, 1, n), (0, 0.5, 1), (38, 70 + 10 * i, 44))
    grip = np.diff(np.floor(np.cumsum(rate) / SR), prepend=0)
    x = band(grip * r.uniform(0.6, 1, n), 180, 1700)
    return room(r, x * swell(n, 0.08, 0.25), 1800)


def hull(r, i):
    """The hull itself, taking up the strain somewhere behind the wall."""
    f = [84, 71, 97][i]
    groan = ring([(f, 1), (f * 1.52, 0.6), (f * 2.41, 0.35), (f * 3.3, 0.2)], 1.8, 1.5, 0.25)
    return air(r, mix((groan, 0, 1), (ring([(f * 6, 1), (f * 9.1, 0.5)], 0.2, 0.1), 0.3, 0.15)), 0.9, 0.4, 900)


NOISES = {  # name: (how it is made, loudness)
    "pipes": (pipes, 0.07), "blips": (blips, 0.05), "chart": (chart, 0.05), "servo": (servo, 0.05), "simmer": (simmer, 0.07), "pulse": (pulse, 0.05),
    "glass": (glass, 0.05), "leaves": (leaves, 0.05), "boards": (boards, 0.06), "hull": (hull, 0.1)}
VARIANTS = 3


def render():
    return {f"room/{name}{i + 1}": (9000 + 10 * k + i, lambda r, make=make, i=i, loud=loud: rms_to(band(make(r, i), 40, 11000), loud))
            for k, (name, (make, loud)) in enumerate(NOISES.items()) for i in range(VARIANTS)}
