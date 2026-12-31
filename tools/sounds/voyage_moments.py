"""The space stage's big moments. Civilization's ring, one size up: it crosses a whole star and each world answers it.

Force is a drum, Influence held voices, Trade bells, as in moments.py. Gold is founding. White is life. The Gloam's is the
only one that runs backwards. All of it sits in D, over whatever anthem a town has.
"""
import numpy as np

from dsp import SR, band, curve, drive, hit, mix, n_of, norm, ring, wander
from grants import drum, pad, rush
from moments import D, GLASS, MAJOR, bell, crackle, finish, flame_leap, lamps_back, lamps_out, ring_force, ring_influence, ring_out, ring_trade, sweep, voices

MINOR = [(1, 1), (6 / 5, 0.5), (3 / 2, 0.7), (2, 0.5)]
DARK = [(1, 1), (16 / 15, 0.7), (3 / 2, 0.4), (2, 0.5)]
OPEN = [(1, 1), (3 / 2, 0.8), (2, 0.6), (9 / 4, 0.35), (3, 0.3)]
RISE = [(0, 0), (0.6, 1), (1, 0)]
HOLD = [(0, 0), (0.05, 1), (0.5, 0.7), (1, 0)]


def note(s, octave=4):
    return D * octave * 2 ** (s / 12)


def glass(s, sec=1.2, octave=8):
    return norm(ring([(note(s, octave) * k, g) for k, g in GLASS], sec, sec * 0.7), 1)


def noise(r, sec, lo, hi, shape):
    return norm(band(r.standard_normal(n_of(sec)), lo, hi), 1) * curve(shape, n_of(sec))


def thump(r):
    return norm(band(drum(r, 40, 1.4, 0.6), 0, 420), 1)


def touchdown(r):
    """Engines wind down, four feet find the ground, dust falls. No air here, so it is felt through the hull."""
    n = n_of(2.6)
    f = 150 * 2 ** (curve([(0, 0), (0.6, -0.4), (1, -2.4)], n))
    p = 2 * np.pi * np.cumsum(f) / SR
    engine = norm(np.sin(p) + 0.5 * np.sin(2 * p + 0.3) + 0.3 * np.sin(3.01 * p), 1) * curve([(0, 0), (0.1, 1), (0.6, 0.8), (1, 0)], n)
    return mix((engine, 0, 0.4), (noise(r, 2.6, 60, 700, [(0, 0), (0.2, 1), (0.65, 0.7), (1, 0)]), 0, 0.35), (thump(r), 1.9, 1), (thump(r), 2.05, 0.6), (noise(r, 1.8, 200, 900, [(0, 0), (0.1, 1), (1, 0)]), 2.1, 0.12))


def new_ground(r):
    """One foot down, then a wide quiet chord: home is that ball up there."""
    return mix((thump(r), 0, 0.45), (thump(r), 0.75, 0.3), (pad(5.2, D, OPEN, [(0, 0), (0.35, 1), (0.7, 0.7), (1, 0)], 1400), 0.5, 0.55), *[(glass(s, 2.2), 1.4 + 0.55 * i, 0.12) for i, s in enumerate((7, 14, 12, 19))])


def ring_gold(r):
    parts = ring_out(r, 0.9) + [(drum(r, 52, 1.8, 0.6), 0.5, 0.9), (norm(bell(note(0, 2)), 1), 0.5, 0.5)]
    return mix(*parts, (pad(3.8, D * 2, MAJOR, HOLD, 1700), 0.5, 0.45), *[(glass(s, 0.9), 1.0 + 0.16 * i, 0.13) for i, s in enumerate((0, 4, 7, 12, 16, 19, 24))])


def chirp(r):
    n = n_of(0.12)
    f = r.uniform(2600, 4200) * 2 ** (np.sin(np.linspace(0, r.uniform(3, 9), n)) * 0.25)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.hanning(n)


def life_front(r):
    """Dead air, then wind, then water, then the first birds."""
    wind = sweep(r, 6.5, [(0, 200), (0.4, 900), (1, 500)]) * curve([(0, 0), (0.35, 1), (0.8, 0.6), (1, 0)], n_of(6.5)) * (1 + 0.3 * wander(r, n_of(6.5), 3))
    birds = [(chirp(r), 3.2 + 3.0 * r.random(), r.uniform(0.05, 0.13)) for _ in range(26)]
    return mix((wind, 0, 0.45), (pad(6.2, D, OPEN, [(0, 0), (0.45, 1), (0.8, 0.7), (1, 0)], 2200), 0.3, 0.5), (voices(r, D * 4, 4.0, RISE, 0.5), 1.8, 0.25), (voices(r, D * 6, 3.6, RISE, 0.5), 2.2, 0.2), *birds, *[(glass(s, 1.6), 1.6 + 0.4 * i, 0.09) for i, s in enumerate((0, 7, 12, 16, 19))])


def star(maker, answer):
    """The city's ring, then each world it reaches says the same word back, further off and higher."""
    def f(r):
        return mix((norm(maker(r), 1), 0, 0.8), (norm(ring([(D / 2, 1), (D, 0.5)], 6.0, 4.0), 1), 0.5, 0.35), *[(norm(answer(r, k), 1), at, g) for k, at, g in ((4, 2.2, 0.42), (5, 3.1, 0.34), (6, 4.1, 0.28))])
    return f


star_force = star(ring_force, lambda r, k: mix((drum(r, 50 + 4 * k, 1.2, 0.6), 0, 0.8), (drive(pad(1.8, D * k / 2, [(1, 1), (3 / 2, 0.7), (2, 0.5)], HOLD, 1000), 0.3), 0, 0.5)))
star_influence = star(ring_influence, lambda r, k: voices(r, D * k, 1.9, HOLD, 0.7))
star_trade = star(ring_trade, lambda r, k: mix((bell(D * k * 2), 0, 1), (bell(D * k * 3), 0.18, 0.5)))


def meet_salute(r):
    horn = lambda k, sec: drive(pad(sec, D * k, [(1, 1), (2, 0.8), (3, 0.6), (4, 0.4)], HOLD, 1300), 0.4)
    return mix((drum(r, 48, 1.2, 0.8), 0, 1), (drum(r, 48, 1.2, 0.8), 0.45, 1), (horn(1, 1.4), 0.9, 0.5), (horn(1.5, 2.2), 1.7, 0.6), (drum(r, 42, 1.8, 0.8), 1.7, 1))


def meet_shields(r):
    hum = norm(ring([(D * 2, 1), (D * 2 * 1.06, 0.8), (D * 3.02, 0.5)], 3.6, 3.0), 1) * curve([(0, 0), (0.3, 1), (1, 0)], n_of(3.6))
    return mix((hum, 0.2, 0.5), *[(rush(r, 0.7, 300, 3000), 0.5 * i, 0.25) for i in range(3)], *[(glass(s, 1.6), 0.65 + 0.5 * i, 0.3) for i, s in enumerate((13, 12, 7))])


def meet_song(r):
    """Stands in for the town's own anthem, given back by their voices."""
    tune = ((0, 0), (0.55, 4), (1.1, 7), (1.65, 12), (2.5, 9), (3.05, 7))
    return mix(*[(voices(r, note(s), 1.3 if at < 3 else 2.4, HOLD, 0.7), at, 0.5) for at, s in tune], *[(voices(r, note(s - 12), 1.3 if at < 3 else 2.4, HOLD, 0.6), at + 0.03, 0.35) for at, s in tune], *[(glass(s, 1.2), at + 0.02, 0.1) for at, s in tune])


def ring_dark(r):
    """Civilization's ring played backwards: it runs in, takes the lamps, and stops on a held breath."""
    back = norm(ring_out_wave(r), 1)[::-1]
    return mix((back, 0, 0.6), (pad(5.4, D / 2 * 2, DARK, [(0, 0), (0.55, 1), (0.9, 0.7), (1, 0)], 700), 0, 0.6), (norm(lamps_out(r), 1), 1.6, 0.5), (drum(r, 34, 2.4, 0.4), 3.55, 1.1))


def ring_out_wave(r):
    return mix(*ring_out(r, 0.5))


def raider_pull(r):
    n = n_of(4.0)
    wob = 1 + 0.5 * np.sin(2 * np.pi * 5.5 * np.arange(n) / SR)
    drone = norm(drive(pad(4.0, D, DARK, [(0, 0), (0.08, 1), (0.9, 0.9), (1, 0)], 900), 0.6), 1) * wob
    shots = [(norm(band(ring([(1500 - 60 * i, 1), (2300, 0.4)], 0.16, 0.07), 300, 5000), 1), 0.5 + 0.38 * i, 0.22) for i in range(8)]
    return mix((drone, 0, 0.5), (noise(r, 4.0, 300, 2000, [(0, 0), (0.1, 1), (1, 0.4)]), 0, 0.12), *shots)


def raider_falls(r):
    fall = sweep(r, 2.0, [(0, 1600), (1, 140)], 0.5) * curve([(0, 0), (0.1, 0.6), (0.95, 1), (1, 0)], n_of(2.0))
    return mix((fall, 0, 0.45), (drum(r, 36, 2.6, 1.0), 1.95, 1.4), (crackle(r, 2.4, 50, [(0, 1), (1, 0)]), 2.0, 0.3), (noise(r, 2.6, 40, 500, [(0, 1), (1, 0)]), 1.95, 0.5), (norm(lamps_back(r), 1), 3.0, 0.6))


def crossing_fleet(r):
    """Each friend's engine joins yours on its own note, until it is a chord."""
    def engine(k, sec):
        n = n_of(sec)
        return norm(pad(sec, D * k, [(1, 1), (2, 0.6), (3, 0.3)], [(0, 0), (0.25, 1), (0.85, 0.9), (1, 0)], 900), 1) * (1 + 0.2 * wander(r, n, 8))
    return mix(*[(engine(k, 6 - at), at, 0.4) for k, at in ((1, 0), (1.5, 0.9), (2, 1.7), (2.5, 2.5))], *[(rush(r, 0.8, 200, 2200), at, 0.3) for at in (0.7, 1.5, 2.3)], *[(drum(r, 46, 1.0, 0.6), at, 0.6) for at in (3.2, 3.6, 4.0, 4.4)])


def crossing_alone(r):
    """One engine turned low, a heart, and something large going past on each side."""
    beat = [(norm(band(drum(r, 40, 0.5, 0.1), 0, 200), 1), at + d, g) for at in np.arange(0.4, 6, 1.15) for d, g in ((0, 0.5), (0.24, 0.32))]
    past = [(noise(r, 2.4, 60, 420, [(0, 0), (0.5, 1), (1, 0)]), at, 0.4) for at in (0.8, 3.1)]
    return mix(*beat, *past, (pad(6.4, D, [(1, 1), (1.01, 0.5)], [(0, 0), (0.2, 1), (0.9, 0.9), (1, 0)], 260), 0, 0.4), (glass(1, 2.4), 2.0, 0.08), (glass(0, 2.4), 4.3, 0.08))


def kiln_pillars(r):
    """Eight fires, one after another, up the scale."""
    parts = [(pad(5.2, D, OPEN, [(0, 0), (0.9, 1), (1, 0)], 900), 0, 0.4)]
    for i, s in enumerate((0, 2, 4, 7, 9, 12, 14, 16)):
        puff = noise(r, 0.9, 200, 1800, [(0, 0), (0.05, 1), (1, 0)])
        parts += [(puff, 0.5 * i, 0.3 + 0.03 * i), (drum(r, 50, 0.7, 0.4), 0.5 * i, 0.35), (norm(bell(note(s), 2.4, 3000), 1), 0.5 * i, 0.3)]
    return mix(*parts, (crackle(r, 5.0, 40, [(0, 0), (1, 1)]), 0, 0.15))


def kiln_column(r):
    roar = noise(r, 5.0, 60, 1400, [(0, 0), (0.06, 1), (0.6, 0.5), (1, 0)])
    return mix((norm(flame_leap(r), 1), 0, 0.4), (drum(r, 32, 3.0, 0.9), 1.95, 1.5), (roar, 1.95, 0.5), (pad(5.6, D, [(1, 1), (3 / 2, 0.8), (2, 0.8), (5 / 2, 0.5), (3, 0.5), (4, 0.3)], HOLD, 2600), 1.95, 0.8), *[(voices(r, D * k, 5.0, HOLD), 2.0, 0.3) for k in (2, 3, 4, 5)])


def galaxy_light(r):
    """The same ring, over everything. Stars it reaches ring one by one and it never quite ends."""
    parts = ring_out(r, 0.7) + [(pad(7.5, D, OPEN, [(0, 0), (0.1, 1), (0.6, 0.7), (1, 0)], 2400), 0.5, 0.7)]
    scale = (0, 4, 7, 12, 14, 16, 19, 24)
    return mix(*parts, *[(glass(scale[int(r.integers(8))], 1.8), 1 + 5.5 * r.random() ** 0.9, r.uniform(0.04, 0.12)) for _ in range(34)], (voices(r, D * 3, 5.0, RISE), 1.6, 0.25))


def fifth_world(r):
    return mix((norm(life_front(r), 1), 0, 0.6), *[(voices(r, D * k, 4.4, HOLD), 3.4, 0.32) for k in (2, 3, 4, 5, 6)], (drum(r, 40, 2.4, 0.7), 3.4, 1.0), (norm(bell(note(0)), 1), 3.4, 0.4), (norm(bell(note(7)), 1), 4.0, 0.3), (norm(bell(note(12)), 1), 4.6, 0.35), (pad(4.6, D, MAJOR, HOLD, 2400), 3.4, 0.6))


def hq_partnership(r):
    """Two rows of bells, theirs and yours, take turns, then ring together. Coins, and a warm chord that stays open for business."""
    theirs, ours = (12, 16, 19), (7, 12, 16)
    parts = [(norm(bell(note(s, 2), 2.4), 1), 0.2 + 0.28 * i, 0.4) for i, s in enumerate(theirs)] + [(norm(bell(note(s, 4), 2.4), 1), 1.15 + 0.28 * i, 0.35) for i, s in enumerate(ours)]
    parts += [(norm(bell(note(s, 2), 3.6), 1), 2.3, 0.3) for s in (0, 7, 12, 16, 19)]
    parts += [(norm(ring([(f * k, g) for k, g in ((1, 1), (1.62, 0.6), (2.41, 0.5))], 0.3, 0.16), 1), 2.3 + 1.5 * r.random(), 0.06) for f in r.uniform(3200, 5200, 14)]
    return mix(*parts, (pad(4.0, D * 2, MAJOR, HOLD, 1500), 2.3, 0.45), (drum(r, 58, 1.2, 0.3), 2.3, 0.5))


def hq_conquest(r):
    """Three blows on a great door, the last engines going away, one horn over an empty hall. No cheer in it."""
    away = sweep(r, 3.4, [(0, 500), (0.3, 420), (1, 120)], 0.6) * curve([(0, 0), (0.15, 1), (1, 0)], n_of(3.4))
    horn = drive(pad(3.6, D, [(1, 1), (3 / 2, 0.8), (2, 0.9), (3, 0.5), (4, 0.3)], HOLD, 1200), 0.4)
    return mix(*[(drum(r, 38, 2.0, 0.9), at, g) for at, g in ((0.1, 0.8), (0.75, 0.9), (1.6, 1.4))], (away, 1.0, 0.35), (horn, 1.65, 0.55), (pad(3.8, D / 2 * 2, [(1, 1), (3 / 2, 0.6)], HOLD, 300), 1.65, 0.5), (norm(bell(D * 1.5, 4.0, 1600), 1), 3.6, 0.35))


def hq_union(r):
    """Two choirs, one low and one high, a step apart, that come together on one chord."""
    low = [(voices(r, note(s, 2), 1.3, HOLD, 0.7), at, 0.45) for at, s in ((0.0, 0), (0.9, 5))]
    high = [(voices(r, note(s, 4), 1.3, HOLD, 0.9), at, 0.4) for at, s in ((0.45, 9), (1.35, 11))]
    both = [(voices(r, D * k, 4.0, HOLD, 0.9), 2.2, g) for k, g in ((2, 0.4), (3, 0.36), (4, 0.4), (5, 0.34), (6, 0.26), (8, 0.16))]
    return mix(*low, *high, *both, (drum(r, 50, 1.8, 0.3), 2.2, 0.6), (pad(4.2, D, MAJOR, HOLD, 2000), 2.2, 0.4), *[(glass(s, 1.6), 2.4 + 0.2 * i, 0.09) for i, s in enumerate((0, 7, 12, 16, 19, 24))])


# name: (maker, how loud, echo)
ALL = {"touchdown": (touchdown, 0.18, 0.3), "new_ground": (new_ground, 0.14, 1.8), "ring_gold": (ring_gold, 0.2, 1.8), "life_front": (life_front, 0.17, 1.6),
       "star_force": (star_force, 0.22, 2.4), "star_influence": (star_influence, 0.2, 2.4), "star_trade": (star_trade, 0.18, 2.2),
       "meet_salute": (meet_salute, 0.2, 1.8), "meet_shields": (meet_shields, 0.15, 1.8), "meet_song": (meet_song, 0.18, 2.2),
       "ring_dark": (ring_dark, 0.19, 1.6), "raider_pull": (raider_pull, 0.17, 0.8), "raider_falls": (raider_falls, 0.21, 1.4),
       "crossing_fleet": (crossing_fleet, 0.19, 1.4), "crossing_alone": (crossing_alone, 0.13, 1.8),
       "kiln_pillars": (kiln_pillars, 0.19, 1.8), "kiln_column": (kiln_column, 0.24, 2.4), "galaxy_light": (galaxy_light, 0.18, 2.6), "fifth_world": (fifth_world, 0.2, 2.4)}
# An empire won at its headquarters: each comes after its star's own ring.
HQ = {"hq_partnership": (hq_partnership, 0.18, 1.8), "hq_conquest": (hq_conquest, 0.21, 2.4), "hq_union": (hq_union, 0.2, 2.4)}


def render():
    return {f"voyage/{k}": (at + i, lambda r, f=f, loud=loud, echo=echo: finish(r, f(r), loud, echo)) for at, some in ((8800, ALL), (8850, HQ)) for i, (k, (f, loud, echo)) in enumerate(some.items())}


if __name__ == "__main__":
    import sys
    import wave
    only = sys.argv[2:]
    for name, (seed, make) in render().items():
        k = name.split("/")[1]
        if only and k not in only:
            continue
        y = make(np.random.default_rng(seed))
        assert np.all(np.isfinite(y)), k
        with wave.open(f"{sys.argv[1]}/{k}.wav", "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(y, -1, 1) * 32767).astype("<i2").tobytes())
        s = np.abs(np.fft.rfft(y)); f = np.fft.rfftfreq(len(y), 1 / SR)
        print(f"{k:16} {len(y) / SR:.2f}s peak {np.max(np.abs(y)):.2f} rms {np.sqrt(np.mean(y ** 2)):.3f} centre {np.sum(s * f) / np.sum(s):.0f}Hz")
