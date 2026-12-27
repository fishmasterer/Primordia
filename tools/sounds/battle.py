"""An army heard: horns for each side, the short calls that answer an order, many throats at once, and the noise of a melee.

Two armies are told apart by ear: ours is a warm shell horn in clean fifths, theirs a pair of bone horns a little out of
tune and lower. The crowds are the seven mouths of calls.py, each throat at a pitch and a moment of its own, and the melee is
the blows of strikes.py. Everything has several takes, and the game shifts each a little, so none is heard twice running.
"""
import numpy as np

import calls
import strikes
from dsp import SR, air, band, mix, n_of, rms_to, swell, wander

THROATS = {name: make() for name, make in calls.MOUTHS.items()}
SHELL = [(420, 260, 1.0), (980, 380, 0.7), (2100, 700, 0.3)]
BONE = [(300, 170, 1.0), (720, 240, 0.8), (1650, 420, 0.45), (2900, 700, 0.2)]


def blast(r, sec, f, end=None, mouth=None, rasp=0.05, slope=0.75, release=0.25, attack=0.05):
    """One breath into a horn: it scoops up to the note, opens as it is held, and sags at the end."""
    end = f if end is None else end
    return calls.note(r, sec, [(0, f * 0.86), (min(0.2, 0.07 / sec), f), (0.8, (f + end) / 2), (1, end * 0.985)], mouth or SHELL, 0.06, rasp, 0, slope,
                      [(0, 0.5), (0.25, 0.85), (0.7, 1), (1, 0.7)], attack, release, vibrato=0.006, rate=4.6, push=0.25)


def tune(r, notes, base, **how):
    """Notes one after another: (steps above base, seconds, gap before it)."""
    out, at = [], 0.0
    for step, sec, gap in notes:
        at += gap
        x = blast(r, sec, base * 2 ** (step / 12), **how)
        out.append((x / (np.max(np.abs(x)) + 1e-9), at, 1.0))
        at += sec * 0.93
    return mix(*out)


def field(r, x, wet=0.3):
    """Out of doors, with a hill somewhere to answer it."""
    x = air(r, x, 1.4, wet, 2200)
    return mix((x, 0, 1.0), (band(x, 120, 1100), 0.34, 0.16))


def horn_ours(r, i):
    notes = [[(0, 0.7, 0), (7, 2.1, 0)], [(0, 0.34, 0), (0, 0.34, 0.05), (7, 1.0, 0.03), (12, 1.5, 0)], [(-5, 0.6, 0), (0, 0.6, 0), (7, 1.9, 0)], [(7, 0.5, 0), (0, 0.5, 0.03), (7, 2.0, 0.03)]][i]
    x = tune(r, notes, 174.6)
    return field(r, mix((x, 0, 1.0), (tune(r, notes, 87.3 * 1.003), 0.03, 0.45)))


def horn_theirs(r, i):
    notes = [[(0, 1.2, 0), (1, 1.7, 0)], [(3, 0.5, 0), (0, 0.5, 0.05), (0, 1.9, 0.06)], [(0, 0.9, 0), (-2, 0.7, 0), (1, 1.7, 0)], [(0, 0.4, 0), (0, 0.4, 0.07), (0, 0.4, 0.07), (6, 1.7, 0.05)]][i]
    how = dict(mouth=BONE, rasp=0.45, slope=0.55, attack=0.09)
    return field(r, mix((tune(r, notes, 116.5, **how), 0, 1.0), (tune(r, notes, 116.5 * 1.045, **how), 0.09, 0.7), (tune(r, notes, 58.4, **how), 0.04, 0.5)))


def horn_broken(r, i):
    """An army is beaten: one low horn that runs out of breath."""
    f = [82.4, 73.4, 77.8][i]
    a = blast(r, 2.9, f, f * 0.79, BONE, 0.3, 0.6, 1.5, 0.2)
    b = blast(r, 2.4, f * 1.5, f * 1.06, SHELL, 0.12, 0.9, 1.3, 0.25)
    return field(r, mix((a, 0, 1.0), (b, 0.18, 0.4)), 0.45)


def call(shapes, base):
    """A captain's answer on a small horn. The shape says what was heard: up to go, level to stay, down to come back."""
    return lambda r, i: air(r, tune(r, shapes[i], base * [1, 0.94, 1.06][i], release=0.08, attack=0.015, slope=0.9), 0.6, 0.2, 3000)


call_go = call([[(0, 0.14, 0), (7, 0.34, 0.02)], [(0, 0.1, 0), (4, 0.1, 0.02), (7, 0.32, 0.02)], [(0, 0.2, 0), (5, 0.12, 0.01), (12, 0.28, 0.01)]], 311)
call_hold = call([[(0, 0.13, 0), (0, 0.3, 0.06)], [(0, 0.42, 0)], [(0, 0.1, 0), (0, 0.1, 0.05), (0, 0.26, 0.05)]], 262)
call_back = call([[(7, 0.18, 0), (0, 0.36, 0.02)], [(7, 0.12, 0), (4, 0.12, 0.02), (0, 0.36, 0.02)], [(12, 0.14, 0), (5, 0.16, 0.01), (0, 0.34, 0.01)]], 247)


def throat(r, slot, low=0.75, high=1.3):
    """One soldier: any mouth, any take, at the pitch of a body of its own."""
    make = THROATS[list(THROATS)[int(r.integers(0, len(THROATS)))]][slot]
    x = make(r, int(r.integers(0, 3)))
    x = np.interp(np.arange(0, len(x) - 1, r.uniform(low, high)), np.arange(len(x)), x)
    return x / (np.max(np.abs(x)) + 1e-9)


def crowd(r, slots, count, spread, low=0.75, high=1.3):
    """Many throats, most of them near the start."""
    return mix(*[(throat(r, slots[int(r.integers(0, len(slots)))], low, high), spread * r.beta(1.2, 2.4), r.uniform(0.25, 1.0)) for _ in range(count)])


def roar(r, i):
    """A group told to charge: one voice first, then all of them."""
    lead = throat(r, "roar", 0.8, 1.0)
    x = mix((lead, 0, 1.1), (crowd(r, ["roar", "roar", "growl"], 15 + 2 * i, 0.9), 0.16, 0.75), (crowd(r, ["roar"], 6, 0.8, 0.55, 0.75), 0.25, 0.6))[:n_of(2.6 + 0.15 * i)]
    return air(r, x * swell(len(x), 0.005, 1.1), 0.9, 0.22, 3000)


def cheer(r, i):
    """The side that holds the field: calls and roars in two or three waves, over stamping feet."""
    waves = [(crowd(r, ["call", "happy", "roar", "call"], 14, 1.0, 0.85, 1.45), 0.95 * k + r.uniform(0, 0.12), 0.8 + 0.1 * k) for k in range(2 + i % 2)]
    beat = r.uniform(0.3, 0.36)
    feet = [(strikes.thud(r, 0.3, 120, 40, 500), 0.2 + beat * k + r.uniform(-0.02, 0.02), 0.5) for k in range(8)]
    return air(r, mix(*waves, *feet), 1.0, 0.25, 3000)


DIN = 9.0


def din(r, i):
    """The noise of a melee from some way off: blows, shells and voices with no one of them to be picked out. It loops."""
    n = n_of(DIN)
    out = np.zeros(n)

    def drop(x, at, g):
        idx = (int(at * n) + np.arange(len(x))) % n
        np.add.at(out, idx, x / (np.max(np.abs(x)) + 1e-9) * g)
    blows = [strikes.heavy, strikes.soft, strikes.glance, strikes.tail, strikes.brace, strikes.bone, strikes.claws, strikes.soft, strikes.parry]
    for k in range(210):  # spread evenly, or it would sink and swell the same way each time round
        drop(blows[int(r.integers(0, len(blows)))](r, int(r.integers(0, 3))), (k + r.uniform(0, 1)) / 210, r.uniform(0.2, 0.6))
    for k in range(40):
        drop(throat(r, ["growl", "hurt", "roar", "growl"][int(r.integers(0, 4))], 0.7, 1.2), (k + r.uniform(0, 1)) / 40, r.uniform(0.1, 0.3))
    ground = band(r.standard_normal(n), 40, 160) * (1 + 0.5 * wander(r, n, 1.2, True))
    return band(out + ground * 0.12, 80, 3600, 0.7)


KINDS = {  # name: (how it is made, how loud it sits, takes)
    "horn_ours": (horn_ours, 0.26, 4), "horn_theirs": (horn_theirs, 0.26, 4), "horn_broken": (horn_broken, 0.26, 3),
    "call_go": (call_go, 0.17, 3), "call_hold": (call_hold, 0.17, 3), "call_back": (call_back, 0.17, 3),
    "roar": (roar, 0.27, 4), "cheer": (cheer, 0.25, 4), "din": (din, 0.16, 3)}


def render():
    """{"battle/<name><n>": (seed, fn)} for synth.py."""
    out = {}
    for k, (name, (make, loud, takes)) in enumerate(KINDS.items()):
        for i in range(takes):
            out[f"battle/{name}{i + 1}"] = (7000 + 10 * k + i, lambda r, make=make, i=i, loud=loud: rms_to(make(r, i), loud))
    return out
