"""What the world itself sounds like: beds that play without end, and the lives heard now and then over them.

A bed is LOOP seconds of stereo made on a circle (noise shaped all at once, movements that end where they start), so it
has no seam. Nothing in a bed stands out enough to be noticed coming round again. Whatever does stand out, a far call,
a drip or a crack in the ice, is its own short clip, which the game puts somewhere round the player at its own times.
"""
import numpy as np

from calls import huff, note, row
from dsp import SR, air, band, convolve, far, hit, mix, moving, n_of, ring, rms_to, swell, tilt, wander

LOOP = 20.0
N = n_of(LOOP)


# ---- parts of a bed ------------------------------------------------------------------------------------------

def both(make):
    """Left and right from two separate runs, so the sound is all around and not in one spot."""
    return np.stack([make(), make()])


def unit(x):
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-9)


def wind(r, lo, hi, gust=0.6, speed=0.35, slope=-3):
    """Air moving: shaped noise that swells and sinks, both ears sharing the gust but not the noise."""
    g = 1 + gust * (0.7 * wander(r, N, speed, True) + 0.3 * wander(r, N, speed * 4, True))
    return both(lambda: unit(tilt(band(r.standard_normal(N), lo, hi, 1.6), slope)) * g)


def whistle(r, f, width=0.05, speed=0.3):
    """Wind finding a gap: a narrow band that comes and goes."""
    def one():
        g = np.maximum(0, wander(r, N, speed, True)) ** 1.5
        return unit(band(r.standard_normal(N), f * (1 - width), f * (1 + width), 0.12)) * g
    return both(one)


def leaves(r, speed=0.5, bright=5200):
    """Many small dry touches, thicker when the wind is up."""
    g = 0.35 + 0.65 * (0.5 + 0.5 * wander(r, N, speed, True)) ** 2

    def one():
        grains = (r.random(N) < 0.02 * g) * r.standard_normal(N)
        return unit(band(grains + 0.03 * r.standard_normal(N), 1700, bright, 1.2)) * g
    return both(one)


def scatter(r, make, count, quiet=0.2):
    """count small sounds dropped anywhere on the circle, each at its own place between the ears."""
    out = np.zeros((2, N))
    for _ in range(count):
        x = make(r)
        at, pan, g = r.integers(0, N), r.uniform(0.1, 0.9), r.uniform(quiet, 1)
        idx = (at + np.arange(len(x))) % N
        out[0, idx] += x * g * np.sqrt(1 - pan)
        out[1, idx] += x * g * np.sqrt(pan)
    return unit(out)


def crickets(r, f, pulses, rate, every, pan, wobble=0.15):
    """One singer: a short trill, a rest, the same again. Its period divides the loop."""
    count = max(1, round(LOOP / every))
    out = np.zeros(N)
    trill = np.zeros(n_of(pulses / rate + 0.05))
    for k in range(pulses):
        n = n_of(0.75 / rate)
        t = np.arange(n) / SR
        at = n_of(k / rate)
        trill[at:at + n] += np.sin(2 * np.pi * f * t) * np.sin(np.pi * np.arange(n) / n) ** 2 * (0.6 + 0.4 * k / pulses)
    first = r.uniform(0, LOOP)
    for k in range(count):
        idx = (n_of(first + k * LOOP / count + r.uniform(0, wobble)) + np.arange(len(trill))) % N
        out[idx] += trill * r.uniform(0.6, 1)
    return np.stack([out * np.sqrt(1 - pan), out * np.sqrt(pan)])


def choir(r, singers, f_lo, f_hi, pulses=(3, 6), rate=(28, 45), every=(0.7, 1.7)):
    out = np.zeros((2, N))
    for _ in range(singers):
        out += crickets(r, r.uniform(f_lo, f_hi), int(r.integers(*pulses)), r.uniform(*rate), r.uniform(*every), r.uniform(0, 1)) * r.uniform(0.25, 1)
    return unit(out)


def bubble(r, lo=400, hi=1600):
    d, f = r.uniform(0.02, 0.07), np.exp(r.uniform(np.log(lo), np.log(hi)))
    n = n_of(d)
    return np.sin(2 * np.pi * np.cumsum(np.linspace(f, f * r.uniform(1.1, 1.6), n)) / SR) * hit(n, 0.002, d)


def surf(r, waves=3):
    """Waves on a beach: a rush that climbs, breaks and drags back."""
    t = np.linspace(0, waves, N, endpoint=False)
    out = []
    for ear in (0.0, 0.05):
        p = (t + ear) % 1
        e = np.where(p < 0.35, (p / 0.35) ** 2.5, np.exp(-(p - 0.35) * 4.5))
        e = np.fft.irfft(np.fft.rfft(e) * np.exp(-(np.arange(N // 2 + 1) / 60) ** 2), N)
        low = unit(tilt(band(r.standard_normal(N), 60, 900), -3))
        high = unit(band(r.standard_normal(N), 1500, 8000))
        out.append(low * (0.35 + 0.8 * e) + high * e ** 1.6 * 0.75)
    return np.stack(out)


def hollow(r, f, width=0.08, speed=0.15):
    """A cave's own note: the air in it barely moving."""
    return both(lambda: unit(band(r.standard_normal(N), f * (1 - width), f * (1 + width), 0.1)) * (0.7 + 0.3 * wander(r, N, speed, True)))


def wet(x, r, sec, amount, dark):
    """Puts a whole bed in a big space, wrapping the echo round so the loop still joins."""
    h = band(r.standard_normal(n_of(sec)) * hit(n_of(sec), 0.02, sec), 100, dark)
    h /= np.sqrt(np.sum(h ** 2))
    out = []
    for ch in x:
        y = convolve(ch, h)
        tail = y[N:2 * N]
        y = y[:N].copy()
        y[:len(tail)] += tail
        out.append(ch + y * amount)
    return np.stack(out)


# ---- the beds -------------------------------------------------------------------------------------------------

# Each part is levelled before it is added, so the numbers below are how loud the parts are beside each other. Ears are
# far keener at an insect's pitch than at the wind's, so the high parts look small here and are not.

def meadow_day(r):
    """Open grass at noon: a light wind, dry stems, high insects and something heavy-winged going by."""
    buzz = scatter(r, lambda q: note(q, 1.3, [(0, 175), (0.5, 215), (1, 160)], [(500, 500, 1), (1900, 900, 0.3)], 0.02, 0.2, 0, 1.0, [(0, 0), (0.5, 1), (1, 0)]), 4)
    return wind(r, 140, 900, 0.7) * 0.5 + leaves(r, 0.4, 7000) * 0.22 + choir(r, 6, 4300, 6300, (8, 18), (50, 75), (2.2, 5)) * 0.10 + buzz * 0.14


def meadow_night(r):
    return wind(r, 120, 500, 0.5) * 0.36 + choir(r, 14, 2900, 4400) * 0.26 + choir(r, 4, 2100, 2500, (2, 3), (14, 20), (1.5, 2.9)) * 0.20


def forest_day(r):
    creak = scatter(r, lambda q: far(q, note(q, 0.6, [(0, 130), (0.5, 170), (1, 120)], [(500, 200, 1), (1300, 300, 0.5)], 0.05, 1, 0.5, 0.5, jitter=0.06), 1200, 0.8, 0.5), 3)
    return wind(r, 150, 1100, 0.8, 0.3) * 0.42 + leaves(r, 0.45) * 0.40 + creak * 0.12 + choir(r, 3, 5000, 6300, (10, 20), (55, 80), (3, 6)) * 0.05


def forest_night(r):
    return wind(r, 120, 600, 0.6, 0.25) * 0.42 + leaves(r, 0.3, 4000) * 0.12 + choir(r, 8, 2500, 3700, (3, 5), (22, 34), (1.2, 2.8)) * 0.20 + choir(r, 3, 1300, 1700, (2, 4), (9, 13), (3, 6)) * 0.18


def jungle(r):
    rasp = choir(r, 9, 5000, 7200, (40, 80), (70, 110), (3, 6)) * 0.14
    drip = scatter(r, lambda q: bubble(q, 700, 2200), 60) * 0.18
    frogs = scatter(r, lambda q: row(*[(note(q, 0.07, [(0, 620), (1, 840)], [(900, 300, 1)], 0.03, 0.2, 0, 1.4, release=0.04), 0.05, 1) for _ in range(int(q.integers(2, 5)))]), 14) * 0.20
    return wind(r, 140, 700, 0.3) * 0.30 + leaves(r, 0.3, 6500) * 0.20 + choir(r, 12, 3300, 5000, (4, 9), (35, 60), (1, 2.4)) * 0.17 + rasp + drip + frogs


def swamp(r):
    glup = scatter(r, lambda q: bubble(q, 130, 480), 60) * 0.34
    croak = scatter(r, lambda q: far(q, note(q, 0.34, [(0, 92), (1, 74)], [(420, 180, 1), (980, 260, 0.6)], 0.05, 0.7, 0.4, 0.4, attack=0.03), 1500, 0.7, 0.5), 11) * 0.32
    return wind(r, 100, 420, 0.4) * 0.30 + glup + croak + choir(r, 8, 3000, 4300, (12, 26), (30, 44), (2, 4.5)) * 0.18


def desert(r):
    return wind(r, 160, 1500, 0.95, 0.22, -4) * 0.5 + leaves(r, 0.35, 9500) * 0.24 + whistle(r, 640, 0.06, 0.25) * 0.14 + whistle(r, 930, 0.05, 0.2) * 0.07


def snow(r):
    return wind(r, 200, 2600, 0.85, 0.25, -3) * 0.42 + whistle(r, 870, 0.05, 0.3) * 0.16 + whistle(r, 1240, 0.04, 0.25) * 0.09 + wind(r, 60, 180, 0.6, 0.2) * 0.2


def heights(r):
    return wind(r, 100, 1300, 0.9, 0.4, -4) * 0.6 + whistle(r, 520, 0.05, 0.4) * 0.14 + leaves(r, 0.4, 6000) * 0.08


def coast(r):
    return surf(r) * 0.42 + wind(r, 140, 900, 0.5) * 0.2 + scatter(r, lambda q: bubble(q, 500, 2400), 90) * 0.07


def cave(r):
    drip = scatter(r, lambda q: bubble(q, 900, 2600), 9)
    return unit(wet(drip, r, 3.0, 0.9, 3500)) * 0.22 + hollow(r, 118) * 0.30 + hollow(r, 183, 0.06) * 0.16 + wind(r, 130, 420, 0.5, 0.15) * 0.20


def deep_cave(r):
    groan = scatter(r, lambda q: far(q, note(q, 3.0, [(0, 72), (0.5, 88), (1, 66)], [(230, 110, 1), (520, 150, 0.5)], 0.1, 0.1, 0.4, 1.0, attack=0.9, release=1.2), 900, 2.0, 0.8), 3)
    return hollow(r, 78) * 0.34 + hollow(r, 124, 0.05) * 0.20 + wind(r, 80, 320, 0.6, 0.12) * 0.28 + unit(wet(groan, r, 3.0, 0.6, 1100)) * 0.28


def undersea(r):
    clouds = scatter(r, lambda q: row(*[(bubble(q, 300, 1200), q.uniform(0, 0.05), 1) for _ in range(int(q.integers(3, 9)))]), 12)
    snaps = scatter(r, lambda q: band(hit(n_of(0.02), 0.0003, 0.008) * q.standard_normal(n_of(0.02)), 2000, 7000), 130)
    return wind(r, 70, 380, 0.5, 0.2, -4) * 0.5 + clouds * 0.22 + hollow(r, 150, 0.12, 0.2) * 0.2 + snaps * 0.035


def town(r):
    """A crowd of nobody in particular: low talk in creature voices, tools and doors far off."""
    def talk(q):
        f = q.uniform(130, 340)
        return row(*[(note(q, q.uniform(0.07, 0.2), [(0, f * q.uniform(0.85, 1.1)), (0.5, f * q.uniform(1, 1.35)), (1, f * 0.9)], [(q.uniform(400, 850), 250, 1), (q.uniform(1100, 2100), 350, 0.4)], 0.12, 0.2, 0, 0.9, attack=0.015, release=0.05), q.uniform(0.02, 0.09), q.uniform(0.6, 1)) for _ in range(int(q.integers(3, 8)))])
    mallet = scatter(r, lambda q: row(*[(ring([(q.uniform(480, 560), 1), (1230, 0.5), (2300, 0.25)], 0.12, 0.09), 0.26, 1) for _ in range(int(q.integers(2, 5)))]), 5)
    return unit(wet(scatter(r, talk, 56) + mallet * 0.35, r, 0.9, 0.5, 2600)) * 0.42 + wind(r, 130, 700, 0.4) * 0.2


def thin(r):
    """A world with hardly any air: a hiss, a low note and nothing alive."""
    return wind(r, 900, 4200, 0.8, 0.2, -2) * 0.16 + hollow(r, 88, 0.1, 0.1) * 0.34 + hollow(r, 132, 0.04, 0.1) * 0.14 + whistle(r, 1900, 0.03, 0.2) * 0.07


def ember(r):
    """Fire under the ground: a rumble, spitting stones, slow heavy bubbles."""
    pops = scatter(r, lambda q: band(q.standard_normal(n_of(0.05)), 400, 6000) * hit(n_of(0.05), 0.0005, 0.04), 70, 0.05)
    return wind(r, 45, 220, 0.5, 0.3, -2) * 0.5 + scatter(r, lambda q: bubble(q, 80, 260), 70) * 0.34 + pops * 0.12 + wind(r, 250, 1400, 0.6, 0.3) * 0.16


def spores(r):
    """A fungus world: soft puffs, glassy ticks and a slow breath in and out."""
    breathe = 0.5 - 0.5 * np.cos(2 * np.pi * np.arange(N) / N * 4)
    puff = scatter(r, lambda q: band(q.standard_normal(n_of(0.35)), 250, 1400, 1.0) * swell(n_of(0.35), 0.03, 0.3), 22)
    tick = scatter(r, lambda q: ring([(q.uniform(1500, 3400), 1), (q.uniform(4000, 6000), 0.3)], 0.25, 0.2), 40, 0.05)
    return wind(r, 140, 700, 0.2) * 0.42 * (0.3 + 0.7 * breathe) + puff * 0.2 + unit(wet(tick, r, 1.6, 0.8, 5000)) * 0.13 + hollow(r, 110, 0.05) * 0.16


BEDS = {  # name: (how it is made, how loud it sits)
    "meadow_day": (meadow_day, 0.050), "meadow_night": (meadow_night, 0.050), "forest_day": (forest_day, 0.055), "forest_night": (forest_night, 0.050),
    "jungle": (jungle, 0.060), "swamp": (swamp, 0.060), "desert": (desert, 0.060), "snow": (snow, 0.060), "heights": (heights, 0.065), "coast": (coast, 0.065),
    "cave": (cave, 0.050), "deep_cave": (deep_cave, 0.060), "undersea": (undersea, 0.065), "town": (town, 0.055),
    "thin": (thin, 0.050), "ember": (ember, 0.070), "spores": (spores, 0.050)}


# ---- lives and happenings heard now and then ---------------------------------------------------------------------

def day_piper(r, i):
    """Two falling notes and a question, from some way off."""
    m = [(1900, 1500, 1)]
    a = [1180, 1320, 1050][i]
    return far(r, row((note(r, 0.32, [(0, a * 1.1), (1, a)], m, 0.03, 0, 0, 2.2, release=0.12), 0, 1), (note(r, 0.3, [(0, a * 0.86), (1, a * 0.8)], m, 0.03, 0, 0, 2.2, release=0.12), 0.09, 0.9),
                      (note(r, 0.5, [(0, a * 0.8), (0.4, a * 0.92), (1, a * 1.3)], m, 0.03, 0, 0, 2.2, release=0.25), 0.14, 0.8)), 3600, 1.3, 0.45)


def day_chatter(r, i):
    m = [(2700, 2000, 1)]
    return far(r, row(*[(note(r, 0.05 + 0.01 * (k % 3), [(0, 2100 + 220 * (k % 3) + 90 * i), (1, 2700 - 130 * (k % 4))], m, 0.03, 0.2, 0, 1.9, release=0.025), 0.03 + 0.05 * (k % 4 == 3), 0.5 + 0.5 * np.sin(k + i) ** 2) for k in range(9 + 2 * i)]), 5000, 0.9, 0.35)


def night_hoot(r, i):
    """Low, round and patient, with a hiccup at the end."""
    f = [262, 236, 290][i]
    m = [(f * 1.1, 160, 1), (f * 2.6, 200, 0.15)]
    return far(r, row((note(r, 0.55, [(0, f * 0.92), (0.3, f * 1.06), (1, f)], m, 0.05, 0, 0, 1.8, attack=0.07, release=0.25), 0, 1), (note(r, 0.16, [(0, f * 1.1), (1, f * 1.2)], m, 0.05, 0, 0, 1.8, attack=0.03), 0.28, 0.7),
                      (note(r, 0.8, [(0, f * 1.12), (0.4, f), (1, f * 0.86)], m, 0.05, 0, 0, 1.8, attack=0.07, release=0.4, vibrato=0.02), 0.04, 1)), 1500, 2.0, 0.55)


def night_cry(r, i):
    """Something large calling its own kind, several valleys away."""
    f = [150, 172, 132][i]
    return far(r, note(r, 2.4, [(0, f), (0.25, f * 1.9), (0.6, f * 1.75), (0.66, f * 2.35), (1, f * 1.3)], [([(0, 450), (0.4, 900), (1, 550)], 220, 1), (1400, 350, 0.3)], 0.1, 0.15, [(0, 0.4), (0.2, 0), (1, 0.3)], 1.1, [(0, 0.3), (0.4, 1), (1, 0.3)], 0.25, 0.8, 0.015, 5), 1100, 2.6, 0.9)


def jungle_whoop(r, i):
    m = [(1100, 500, 1), (2500, 700, 0.3)]
    return far(r, row(*[(note(r, 0.17 - 0.006 * k, [(0, 330 + 34 * k), (0.6, (620 + 60 * k) * (1 + 0.05 * i)), (1, 480 + 40 * k)], m, 0.08, 0.15, 0, 1.0, release=0.07), 0.12 - 0.011 * k, 0.5 + 0.07 * k) for k in range(7 + i)]), 2600, 1.5, 0.5)


def swamp_boom(r, i):
    return far(r, row(*[(note(r, 0.42, [(0, 118 - 8 * i), (0.2, 96), (1, 70)], [(190, 90, 1), (520, 160, 0.3)], 0.06, 0.2, 0.3, 1.0, attack=0.02, release=0.25), 0.22, 1 - 0.12 * k) for k in range(2 + i)]), 900, 1.4, 0.5)


def desert_skitter(r, i):
    return air(r, row(*[(band(r.standard_normal(n_of(0.022)), 1800, 8000) * hit(n_of(0.022), 0.001, 0.02), r.uniform(0.02, 0.05) + 0.16 * (k % 7 == 6), r.uniform(0.3, 1)) for k in range(16 + 5 * i)]), 0.5, 0.2, 4000)


def ice_crack(r, i):
    """A frozen lake settling: a snap, then the sound running away under the ice, high notes first."""
    n = n_of(1.3)
    t = np.arange(n) / SR
    run = np.sin(2 * np.pi * np.cumsum([2600, 2100, 3100][i] * (t + 0.012) ** -0.5 * 0.13 + 90) / SR) * hit(n, 0.001, 1.1)
    return far(r, mix((run, 0, 1), (band(r.standard_normal(n_of(0.05)), 600, 8000) * hit(n_of(0.05), 0.0004, 0.04), 0, 0.8), (run[:n_of(0.7)] * swell(n_of(0.7), 0.001, 0.4), 0.23 + 0.1 * i, 0.35)), 4500, 2.2, 0.6)


def gust(r, i):
    n = n_of(3.6)
    e = np.sin(np.linspace(0, np.pi, n)) ** 1.6 * (1 + 0.25 * wander(r, n, 3))
    return moving(r.standard_normal(n), lambda f, at: np.exp(-(np.log2(np.maximum(f, 20) / (260 + (420 + 120 * i) * np.sin(np.pi * at))) / 0.8) ** 2), 2048) * e


def cave_drip(r, i):
    drop = mix((bubble(r, 1100 + 250 * i, 1300 + 250 * i), 0, 1), (bubble(r, 1900, 2400), 0.05, 0.35))
    return far(r, drop, 4200, 2.6, 0.55)


def cave_fall(r, i):
    """Small stones letting go somewhere in the dark."""
    return far(r, mix(*[(ring([(r.uniform(700, 1900), 1), (r.uniform(2200, 4200), 0.5)], 0.05, 0.035), 1.1 * (1 - (1 - k / 11) ** 1.7) + r.uniform(0, 0.05), r.uniform(0.3, 1) * (1 - 0.06 * k)) for k in range(11)]), 2600, 2.4, 0.6)


def cave_groan(r, i):
    f = [58, 49, 66][i]
    return far(r, note(r, 3.2, [(0, f), (0.4, f * 1.25), (0.7, f * 1.1), (1, f * 0.8)], [(210, 90, 1), (480, 130, 0.35)], 0.15, 0.2, 0.5, 0.9, [(0, 0.2), (0.4, 1), (1, 0.2)], 0.8, 1.2), 700, 3.0, 1.0)


def sea_moan(r, i):
    f = [140, 118, 165][i]
    return far(r, row((note(r, 1.5, [(0, f), (0.5, f * 1.7), (1, f * 1.55)], [(f * 1.6, 160, 1), (f * 3.4, 200, 0.2)], 0.03, 0, 0, 1.6, attack=0.4, release=0.5, vibrato=0.015), 0, 0.8),
                      (note(r, 1.9, [(0, f * 2.1), (0.3, f * 1.9), (1, f * 0.95)], [(f * 1.7, 180, 1), (f * 3.4, 200, 0.2)], 0.03, 0.05, 0, 1.6, attack=0.3, release=0.9, vibrato=0.02), 0.0, 1)), 1000, 3.0, 0.9)


def sea_clicks(r, i):
    gap, out, at = 0.13, [], 0.0
    for k in range(18 + 4 * i):
        out.append((ring([(2100 + 200 * i, 1), (4300, 0.5)], 0.02, 0.012), at, 0.4 + 0.6 * k / 22))
        at += gap
        gap *= 0.88
    return far(r, mix(*out), 5000, 1.2, 0.35)


def ember_burst(r, i):
    return far(r, mix((note(r, 0.9, [(0, 70), (1, 38)], [(160, 120, 1), (400, 200, 0.4)], 0.9, 0.6, 0.6, 0.6, attack=0.02, release=0.6), 0, 1), *[(bubble(r, 70, 200), r.uniform(0, 0.9), 0.5) for _ in range(8)]), 1200, 1.8, 0.5)


def spore_bell(r, i):
    b = [523, 622, 466][i]
    return far(r, mix(*[(ring([(b * m, 1), (b * m * 2.41, 0.3)], 1.6, 1.5, 0.03), 0.22 * k, 0.8 - 0.15 * k) for k, m in enumerate((1, 1.19, 1.5))]), 3500, 2.4, 0.6)


LIVES = {  # name: (how it is made, loudness)
    "day_piper": (day_piper, 0.10), "day_chatter": (day_chatter, 0.08), "night_hoot": (night_hoot, 0.11), "night_cry": (night_cry, 0.12), "jungle_whoop": (jungle_whoop, 0.11),
    "swamp_boom": (swamp_boom, 0.14), "desert_skitter": (desert_skitter, 0.07), "ice_crack": (ice_crack, 0.11), "gust": (gust, 0.13), "cave_drip": (cave_drip, 0.08),
    "cave_fall": (cave_fall, 0.09), "cave_groan": (cave_groan, 0.14), "sea_moan": (sea_moan, 0.13), "sea_clicks": (sea_clicks, 0.07), "ember_burst": (ember_burst, 0.16), "spore_bell": (spore_bell, 0.09)}
VARIANTS = 3


def bed(r, make, loud):
    x = make(r)
    x = np.stack([band(c, 28, 13000) for c in x])
    x *= loud / np.sqrt(np.mean(x ** 2))
    return np.tanh(x * 1.1) / 1.1


def render():
    out = {}
    for k, (name, (make, loud)) in enumerate(BEDS.items()):
        out[f"ambient/bed/{name}"] = (6000 + k, lambda r, make=make, loud=loud: bed(r, make, loud))
    for k, (name, (make, loud)) in enumerate(LIVES.items()):
        for i in range(VARIANTS):
            out[f"ambient/life/{name}{i + 1}"] = (6100 + 10 * k + i, lambda r, make=make, i=i, loud=loud: rms_to(band(make(r, i), 28, 13000), loud))
    return out
