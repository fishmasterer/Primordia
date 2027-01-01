#!/usr/bin/env python3
"""Renders Primordia's own procedural sounds into src/main/resources/assets/primordia/sounds.

Every sound here is synthesised from noise and oscillators: no samples, recordings or vanilla files go in, so the
results are original and the mod's own (MIT, like the code). Rendering is seeded, so a rebuild gives the same files.

    python3 tools/sounds/synth.py            # render every sound (needs numpy and ffmpeg with libvorbis)
    python3 tools/sounds/synth.py --wav DIR  # also write .wav copies to DIR for listening

Then run build_sounds.py so sounds.json picks up any new file names.
"""
import multiprocessing
import pathlib
import subprocess
import sys
import tempfile
import wave

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import battle
import calls  # noqa: E402
import opening  # noqa: E402
import sleep  # noqa: E402
import places  # noqa: E402
import rooms  # noqa: E402
import strikes  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/primordia/sounds"
SR = 44100


# ---- building blocks ------------------------------------------------------------------------------------

def t(sec):
    return np.arange(int(sec * SR)) / SR


def noise(rng, sec):
    return rng.standard_normal(int(sec * SR))


def lowpass(x, hz):
    """One-pole low-pass, run twice for a softer slope. hz may be a number or an array (a sweep)."""
    a = np.exp(-2 * np.pi * np.broadcast_to(np.asarray(hz, dtype=float), x.shape) / SR)
    for _ in range(2):
        y = np.empty_like(x)
        prev = 0.0
        for i in range(len(x)):
            prev = (1 - a[i]) * x[i] + a[i] * prev
            y[i] = prev
        x = y
    return x


def highpass(x, hz):
    return x - lowpass(x, hz)


def bandpass(x, lo, hi):
    return highpass(lowpass(x, hi), lo)


def env(n, attack, decay, curve=4.0):
    """Linear attack then exponential decay, over n samples; times in seconds."""
    a = max(1, int(attack * SR))
    e = np.exp(-curve * np.arange(n) / max(1, decay * SR))
    e[:a] *= np.linspace(0, 1, a)
    return e


def sine(freq, sec, phase=0.0):
    f = np.broadcast_to(np.asarray(freq, dtype=float), (int(sec * SR),))
    return np.sin(2 * np.pi * np.cumsum(f) / SR + phase)


def pad(x, sec):
    return np.concatenate([x, np.zeros(int(sec * SR))])


def mix(*parts):
    n = max(len(p) for p in parts)
    out = np.zeros(n)
    for p in parts:
        out[:len(p)] += p
    return out


def place(x, at, total):
    out = np.zeros(int(total * SR))
    i = int(at * SR)
    k = min(len(x), len(out) - i)
    out[i:i + k] += x[:k]
    return out


def norm(x, peak=0.9):
    m = np.max(np.abs(x))
    return x if m == 0 else x * (peak / m)


def fade(x, sec=0.01):
    n = int(sec * SR)
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n)
    return x


def loop_seamless(x, overlap=0.15):
    """Crossfades the tail into the head so the clip loops without a click."""
    n = int(overlap * SR)
    head, body, tail = x[:n], x[n:-n], x[-n:]
    w = np.linspace(0, 1, n)
    return np.concatenate([tail * (1 - w) + head * w, body])


# ---- sounds ---------------------------------------------------------------------------------------------

def giant_step(rng, size=1.0):
    """A deep thump with a short dirt crunch on top; size lowers and lengthens it."""
    d = 0.9 * size
    thump = sine(np.linspace(62 / size, 30 / size, int(d * SR)), d) * env(int(d * SR), 0.004, 0.35 * size, 3)
    crunch = bandpass(noise(rng, 0.25), 300, 2500) * env(int(0.25 * SR), 0.002, 0.08, 4) * 0.5
    rumble = lowpass(noise(rng, d), 120) * env(int(d * SR), 0.01, 0.5 * size, 3) * 3
    return fade(norm(mix(thump, crunch, rumble)))


def stomp(rng):
    """A ground-shaking stomp: the giant thump with a longer, lower tail."""
    x = giant_step(rng, 1.3)
    debris = bandpass(noise(rng, 0.6), 800, 4000) * env(int(0.6 * SR), 0.05, 0.25, 4) * 0.25
    return fade(norm(mix(x, place(debris, 0.03, 0.6))))


def wing_beat(rng, speed=1.0):
    """Two quick air whooshes: band-passed noise with a swelling envelope and a falling centre."""
    total = 0.45 / speed
    out = np.zeros(int(total * SR))
    for k, at in enumerate((0.0, 0.2 / speed)):
        d = 0.22 / speed
        n = int(d * SR)
        x = noise(rng, d)
        centre = np.linspace(900, 350, n) * (1.15 if k == 0 else 1.0)
        x = bandpass(x, 120, centre * 2)
        shape = np.sin(np.linspace(0, np.pi, n)) ** 2
        out += place(x * shape * (1.0 if k == 0 else 0.7), at, total)
    return fade(norm(out, 0.8))


def war_drum(rng, pitch=1.0):
    """A big hide drum: a pitched membrane that bends down, plus the slap of the stick."""
    d = 0.8
    n = int(d * SR)
    f = 95 * pitch * (1 + 0.6 * np.exp(-np.arange(n) / (0.02 * SR)))
    body = sine(f, d) * env(n, 0.002, 0.28, 3)
    over = sine(f * 1.6, d) * env(n, 0.002, 0.1, 3) * 0.3
    slap = bandpass(noise(rng, 0.05), 400, 3000) * env(int(0.05 * SR), 0.001, 0.015, 3) * 0.6
    return fade(norm(mix(body, over, slap)))


def war_drum_roll(rng):
    """Three beats, the last the loudest: the siege drum."""
    total = 1.6
    hits = [(0.0, 0.6, 1.05), (0.28, 0.7, 1.0), (0.56, 1.0, 0.92)]
    return fade(norm(mix(*[place(war_drum(rng, p) * v, at, total) for at, v, p in hits])))


def wood_creak(rng, length=0.7, base=140.0):
    """A strained wooden creak: a buzzy, slowly wandering tone made of tiny friction clicks."""
    n = int(length * SR)
    wander = base * (1 + 0.25 * np.sin(np.linspace(0, rng.uniform(2, 4), n)) + 0.05 * lowpass(noise(rng, length), 6) * 10)
    phase = np.cumsum(wander) / SR
    clicks = (np.diff(np.floor(phase), prepend=0) > 0).astype(float)
    tone = lowpass(clicks, 2500) * 8
    body = bandpass(tone, 200, 1800)
    shape = np.sin(np.linspace(0, np.pi, n)) ** 0.7
    return fade(norm(body * shape, 0.7))


def cart_loop(rng):
    """A wheeled vehicle rolling: low rumble, a wheel knock each turn and a soft creak, seamless over 2 s."""
    total = 2.3
    rumble = lowpass(noise(rng, total), 180) * 6
    grit = bandpass(noise(rng, total), 600, 2400) * 0.12
    knocks = np.zeros(int(total * SR))
    for at in np.arange(0.05, total, 0.5):
        k = lowpass(noise(rng, 0.06), 900) * env(int(0.06 * SR), 0.002, 0.02, 3) * 4
        knocks += place(k, at, total)
    creak = place(wood_creak(rng, 0.6, 180) * 0.25, 0.9, total)
    return norm(loop_seamless(mix(rumble, grit, knocks, creak)), 0.7)


def rail_loop(rng):
    """A rail car under way: iron wheels singing on the rail and a double clack at each joint, seamless over 2 s."""
    total = 2.3
    rumble = lowpass(noise(rng, total), 140) * 5
    sing = bandpass(noise(rng, total), 1700, 2300) * 0.1
    clacks = np.zeros(int(total * SR))
    for at in np.arange(0.05, total - 0.2, 1.0):
        for off, v in ((0.0, 1.0), (0.13, 0.7)):
            n = int(0.09 * SR)
            k = bandpass(noise(rng, 0.09), 500, 3200) * env(n, 0.001, 0.02, 3) * 1.6 + sine(410, 0.09) * env(n, 0.001, 0.04, 3) * 0.3
            clacks += place(k * v, at + off, total)
    return norm(loop_seamless(mix(rumble, sing, clacks)), 0.7)


def bore_grind(rng, pitch=1.0):
    """Half a second of a bore head turning on rock: a low growl with teeth biting, and grit falling."""
    total = 0.6
    n = int(total * SR)
    tt = t(total)
    growl = lowpass(np.sign(np.sin(2 * np.pi * 62 * pitch * tt)), 420) * 0.35
    bite = bandpass(noise(rng, total), 250, 1500 * pitch) * (0.55 + 0.45 * np.sign(np.sin(2 * np.pi * 15 * pitch * tt)))
    grit = highpass(noise(rng, total), 2500) * 0.08
    return fade(norm((growl + bite + grit) * np.sin(np.linspace(0, np.pi, n)) ** 0.4, 0.75), 0.03)


def rock_fall(rng, pitch=1.0):
    """Cut rock coming down: a thump, then stones knocking as they settle."""
    total = 1.0
    x = place(lowpass(noise(rng, 0.35), 260 * pitch) * env(int(0.35 * SR), 0.004, 0.12, 3) * 6, 0, total)
    for at in np.sort(rng.uniform(0.05, 0.8, 9)):
        k = bandpass(noise(rng, 0.07), 300 * pitch, 1800 * pitch) * env(int(0.07 * SR), 0.001, 0.02, 3)
        x = x + place(k * 1.5 * (1 - at), at, total)
    return fade(norm(x, 0.8), 0.03)


def spice_cave(rng, root=73.4):
    """The spice cave breathing: a warm low swell with a few glassy glints over it."""
    total = 4.5
    n = int(total * SR)
    shape = np.sin(np.linspace(0, np.pi, n)) ** 1.5
    x = (sine(root, total) * 0.5 + sine(root * 1.5, total) * 0.25 + lowpass(noise(rng, total), 220) * 1.5) * shape
    for at in np.sort(rng.uniform(0.8, 3.2, 4)):
        f = root * rng.choice([8, 9, 12, 16])
        x = x + place(sine(f, 1.0) * env(int(1.0 * SR), 0.01, 0.3, 3) * 0.12, at, total)
    return fade(norm(x, 0.6), 0.05)


def hull_loop(rng):
    """A boat under way: water rushing past the hull with slow swells and a creak, seamless over 3 s."""
    total = 3.3
    x = noise(rng, total)
    swell = 0.6 + 0.4 * np.sin(np.linspace(0, 2 * np.pi * 2, len(x)))
    water = bandpass(x, 200, 1400) * swell
    slap = np.zeros(len(x))
    for at in (0.4, 1.5, 2.4):
        s = bandpass(noise(rng, 0.2), 300, 1200) * env(int(0.2 * SR), 0.02, 0.08, 3) * 2
        slap += place(s, at, total)
    creak = place(wood_creak(rng, 0.8, 110) * 0.2, 1.1, total)
    return norm(loop_seamless(mix(water, slap, creak)), 0.7)


def part_place(rng, pitch=1.0):
    """A soft fleshy pop: a quick upward-bent tone and a breath of noise."""
    d = 0.14
    n = int(d * SR)
    tone = sine(np.linspace(260 * pitch, 520 * pitch, n), d) * env(n, 0.003, 0.04, 3)
    puff = bandpass(noise(rng, d), 500, 3000) * env(n, 0.001, 0.02, 3) * 0.25
    return fade(norm(mix(tone, puff), 0.7))


def part_remove(rng, pitch=1.0):
    """A pop sucked back in: the place sound's tone bent downward."""
    d = 0.16
    n = int(d * SR)
    tone = sine(np.linspace(520 * pitch, 200 * pitch, n), d) * env(n, 0.01, 0.05, 3)
    puff = bandpass(noise(rng, d), 300, 1500) * env(n, 0.005, 0.03, 3) * 0.2
    return fade(norm(mix(tone, puff), 0.7))


def tick(rng):
    """A tiny tick for sliders, scaling and undo."""
    d = 0.04
    n = int(d * SR)
    x = sine(1800, d) * env(n, 0.0005, 0.006, 3) + bandpass(noise(rng, d), 2000, 8000) * env(n, 0.0005, 0.003, 3) * 0.3
    return fade(norm(x, 0.5))


def paint(rng):
    """A wet brush stroke: a short noise swish that brightens."""
    d = 0.3
    n = int(d * SR)
    x = bandpass(noise(rng, d), 400, np.linspace(1500, 5000, n))
    shape = np.sin(np.linspace(0, np.pi, n)) ** 1.5
    return fade(norm(x * shape, 0.6))


def mandible_chitter(rng, clicks=6, rate=26.0, pitch=1.0):
    """Insect jaws: a burst of sharp, pitched clicks that speed up slightly."""
    total = clicks / rate + 0.1
    out = np.zeros(int(total * SR))
    at = 0.0
    for i in range(clicks):
        d = 0.025
        n = int(d * SR)
        f = rng.uniform(2200, 3200) * pitch
        c = sine(f, d) * env(n, 0.0003, 0.004, 3) + bandpass(noise(rng, d), 1500, 7000) * env(n, 0.0003, 0.003, 3) * 0.6
        out += place(c * rng.uniform(0.6, 1.0), at, total)
        at += 1 / rate * rng.uniform(0.75, 1.1) * (1 - 0.03 * i)
    return fade(norm(out, 0.8))


def mandible_threat(rng):
    """A rattling threat: fast clicks over a dry hiss."""
    total = 0.9
    clicks = place(mandible_chitter(rng, 18, 30, 0.8), 0.0, total)
    hiss = bandpass(noise(rng, total), 2500, 9000) * np.sin(np.linspace(0, np.pi, int(total * SR))) * 0.25
    return fade(norm(mix(clicks, hiss), 0.85))


def proboscis_call(rng, pitch=1.0, length=0.7, rise=True):
    """A reedy, whistling drone through a long tube, with a slow wobble."""
    n = int(length * SR)
    f0 = 520 * pitch
    glide = np.linspace(0.85, 1.1, n) if rise else np.linspace(1.1, 0.8, n)
    f = f0 * glide * (1 + 0.02 * np.sin(np.linspace(0, 2 * np.pi * 6 * length, n)))
    reed = sum(sine(f * h, length) / h ** 1.3 for h in (1, 2, 3, 4))
    breath = bandpass(noise(rng, length), 1500, 6000) * 0.08
    shape = env(n, 0.06, length * 0.9, 1.5) * np.sin(np.linspace(0, np.pi, n)) ** 0.3
    return fade(norm((lowpass(reed, 3000) + breath) * shape, 0.4))



# ---- the list -------------------------------------------------------------------------------------------

# ---- the ship in flight (parts-and-flight.md 5b): layers the game mixes by throttle, speed and boost ----------------

def engine_idle(rng):
    """The idle hum: a low chord with a slow beat, seamless over 4 s."""
    total = 4.0
    tt = t(total)
    beat = 0.8 + 0.2 * np.sin(2 * np.pi * 0.5 * tt)
    tone = (np.sin(2 * np.pi * 55 * tt) * 0.5 + np.sin(2 * np.pi * 110 * tt) * 0.25 + np.sin(2 * np.pi * 165 * tt) * 0.1
            + np.sin(2 * np.pi * 220.5 * tt) * 0.05) * beat
    air = lowpass(noise(rng, total + 0.3), 300)[:len(tt)] * 1.5
    return norm(loop_seamless(np.concatenate([tone + air, (tone + air)[:int(0.3 * SR)]]), 0.3), 0.6)


def engine_thrust(rng):
    """The thrust layer: a rushing burn over a growl; the game raises its pitch with the throttle. Seamless over 3 s."""
    total = 3.3
    burn = bandpass(noise(rng, total), 120, 1500) * 1.4
    tt = t(total)
    growl = np.sign(np.sin(2 * np.pi * 82.5 * tt)) * 0.12 * (0.7 + 0.3 * np.sin(2 * np.pi * 7 * tt))
    growl = lowpass(growl, 500)
    return norm(loop_seamless(mix(burn, growl)), 0.7)


def engine_boost(rng):
    """The boost roar: a wide, hard burn with crackle. Seamless over 2 s."""
    total = 2.3
    roar = bandpass(noise(rng, total), 60, 3000) * 1.2
    crackle = np.zeros(int(total * SR))
    for at in rng.uniform(0, total - 0.05, 40):
        c = highpass(noise(rng, 0.02), 1500) * env(int(0.02 * SR), 0.001, 0.008, 3) * rng.uniform(0.3, 0.9)
        crackle += place(c, at, total)
    return norm(loop_seamless(mix(roar, crackle)), 0.75)


def deep_hum(rng):
    """The hull in the Deep, where there is no wind: a dark drone, seamless over 4 s."""
    total = 4.3
    tt = t(total)
    drone = np.sin(2 * np.pi * 41.25 * tt) * 0.5 + np.sin(2 * np.pi * 61.875 * tt) * 0.2
    drone *= 0.85 + 0.15 * np.sin(2 * np.pi * 0.25 * tt)
    rumble = lowpass(noise(rng, total), 90) * 3
    return norm(loop_seamless(mix(drone, rumble)), 0.6)


def spool(rng):
    """A star drive charging: a bright whine with a fast shimmer; the game raises it as the charge climbs. Seamless over 2 s."""
    total = 2.2
    tt = t(total)
    whine = (np.sin(2 * np.pi * 330 * tt) * 0.4 + np.sin(2 * np.pi * 495 * tt) * 0.2 + np.sin(2 * np.pi * 662 * tt) * 0.1)
    whine *= 0.75 + 0.25 * np.sin(2 * np.pi * 12 * tt)
    hiss = bandpass(noise(rng, total), 2000, 6000) * 0.08
    return norm(loop_seamless(mix(whine, hiss)), 0.6)


def jump(rng):
    """The jump itself: a falling boom with a rushing tail."""
    total = 1.6
    n = int(total * SR)
    boom = sine(np.linspace(110, 30, n), total) * env(n, 0.005, 0.5, 3)
    rush = bandpass(noise(rng, total), 200, 3000) * env(n, 0.02, 0.9, 3) * 0.6
    return norm(fade(mix(boom, rush), 0.05), 0.85)


def gear(rng):
    """Landing gear moving: a short servo whirr and a clunk."""
    total = 0.7
    n = int(0.45 * SR)
    whirr = sine(np.linspace(260, 420, n), 0.45) * 0.25 * env(n, 0.03, 0.4, 1.5)
    clunk = lowpass(noise(rng, 0.12), 700) * env(int(0.12 * SR), 0.002, 0.04, 3) * 5
    return norm(fade(mix(whirr, place(clunk, 0.45, total)), 0.02), 0.7)


def shot_beam(rng):
    """Beam organ: a bright chirp falling fast, with a snap at its front."""
    total, n = 0.32, int(0.32 * SR)
    f = 420 + 1900 * np.exp(-t(total) * 22)
    chirp = (sine(f, total) + 0.35 * sine(f * 2.01, total)) * env(n, 0.001, 0.2, 4)
    snap = highpass(noise(rng, total), 2500) * env(n, 0.001, 0.03, 4) * 0.5
    return norm(fade(mix(chirp, snap), 0.03), 0.8)


def shot_rail(rng):
    """Rail spine: a crack, a deep thump under it, and a ringing tail."""
    total, n = 0.9, int(0.9 * SR)
    crack = highpass(noise(rng, total), 1200) * env(n, 0.0005, 0.05, 4)
    thump = sine(40 + 130 * np.exp(-t(total) * 25), total) * env(n, 0.002, 0.35, 4) * 1.4
    ring = (sine(1240, total) + 0.6 * sine(1871, total)) * env(n, 0.002, 0.6, 5) * 0.14
    return norm(fade(mix(crack, thump, ring), 0.05), 0.9)


def shot_stun(rng):
    """Stun gland: a soft electric whump that wobbles out."""
    total, n = 0.5, int(0.5 * SR)
    tt = t(total)
    body = sine(150 + 330 * np.exp(-tt * 12) + 30 * np.sin(2 * np.pi * 38 * tt), total) * env(n, 0.004, 0.35, 4)
    fizz = bandpass(noise(rng, total), 1500, 5000) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 55 * tt))) * env(n, 0.002, 0.2, 4) * 0.5
    return norm(fade(mix(body, fizz), 0.04), 0.8)


def shot_sparks(rng):
    """Shock fan: three crackles, one on another's heels."""
    total = 0.4
    out = np.zeros(int(total * SR))
    for i in range(3):
        n = int(0.12 * SR)
        pop = highpass(noise(rng, 0.12), 1800) * env(n, 0.0005, 0.05, 4) + sine(900 + 350 * i, 0.12) * env(n, 0.001, 0.06, 4) * 0.4
        out += place(pop, 0.035 * i, total)
    return norm(fade(out, 0.03), 0.75)


def shot_charge(rng, sec, lo, hi, buzz):
    """A part gathering its charge: a tone that climbs until it is ready, as long as the wind-up."""
    n = int(sec * SR)
    f = np.linspace(lo, hi, n)
    tone = sine(f, sec) + 0.4 * sine(f * 1.5, sec)
    tone *= 1 - buzz * (0.5 + 0.5 * np.sin(2 * np.pi * 45 * t(sec)))
    return norm(fade(tone * np.linspace(0.1, 1, n) ** 1.5, 0.02), 0.5)


def shot_overheat(rng):
    """A part run too hot: a falling groan under a long hiss of steam."""
    total, n = 0.9, int(0.9 * SR)
    hiss = highpass(noise(rng, total), 3000) * env(n, 0.03, 0.8, 3) * 0.5
    groan = sine(np.linspace(260, 90, n), total) * env(n, 0.02, 0.5, 4) * 0.5
    return norm(fade(mix(hiss, groan), 0.05), 0.7)


def shot_mark(rng, notes):
    """What your shot did: a dry tick for a hit, two falling notes for a knockout."""
    total = 0.08 + 0.11 * len(notes)
    out = np.zeros(int(total * SR))
    for i, f in enumerate(notes):
        n = int(0.15 * SR)
        out += place(sine(f, 0.15) * env(n, 0.001, 0.07, 4), 0.1 * i, total)
    return norm(fade(out, 0.02), 0.6)


def render():
    """(file path under sounds/, seed, function) for every file."""
    S = {}
    for i in range(3):
        S[f"giant/step{i + 1}"] = (100 + i, lambda r, i=i: giant_step(r, 1.0 + 0.12 * i))
    for i in range(2):
        S[f"combat/stomp{i + 1}"] = (110 + i, stomp)
    for i in range(3):
        S[f"move/wing{i + 1}"] = (120 + i, lambda r, i=i: wing_beat(r, 0.9 + 0.1 * i))
    for i in range(3):
        S[f"siege/war_drum{i + 1}"] = (130 + i, war_drum_roll)
    for i in range(3):
        S[f"vehicle/creak{i + 1}"] = (140 + i, lambda r, i=i: wood_creak(r, 0.6 + 0.15 * i, 120 + 25 * i))
    S["vehicle/cart_loop"] = (150, cart_loop)
    S["vehicle/hull_loop"] = (151, hull_loop)
    S["vehicle/rail_loop"] = (152, rail_loop)
    for i in range(3):
        S[f"vehicle/bore{i + 1}"] = (270 + i, lambda r, i=i: bore_grind(r, 0.92 + 0.08 * i))
    for i in range(2):
        S[f"vehicle/bore_fall{i + 1}"] = (275 + i, lambda r, i=i: rock_fall(r, 0.9 + 0.2 * i))
    for i in range(2):
        S[f"cave/spice{i + 1}"] = (280 + i, lambda r, i=i: spice_cave(r, 73.4 if i == 0 else 65.4))
    for i in range(3):
        S[f"editor/place{i + 1}"] = (160 + i, lambda r, i=i: part_place(r, 0.9 + 0.1 * i))
    for i in range(2):
        S[f"editor/remove{i + 1}"] = (170 + i, lambda r, i=i: part_remove(r, 0.95 + 0.1 * i))
    S["editor/tick"] = (180, tick)
    for i in range(2):
        S[f"editor/paint{i + 1}"] = (185 + i, paint)
    for i in range(3):
        S[f"voice/mandibles/chitter{i + 1}"] = (200 + i, lambda r, i=i: mandible_chitter(r, 5 + i, 24 + 3 * i))
    for i in range(2):
        S[f"voice/mandibles/threat{i + 1}"] = (210 + i, mandible_threat)
    for i in range(3):
        S[f"voice/proboscis/call{i + 1}"] = (220 + i, lambda r, i=i: proboscis_call(r, 0.9 + 0.1 * i, 0.6 + 0.1 * i, True))
    for i in range(2):
        S[f"voice/proboscis/drone{i + 1}"] = (230 + i, lambda r, i=i: proboscis_call(r, 0.6 + 0.08 * i, 1.1, False))
    S["ship/engine_idle"] = (240, engine_idle)
    S["ship/engine_thrust"] = (241, engine_thrust)
    S["ship/engine_boost"] = (242, engine_boost)
    S["ship/deep_hum"] = (243, deep_hum)
    S["ship/spool"] = (244, spool)
    S["ship/jump"] = (245, jump)
    S["ship/gear"] = (246, gear)
    S["shot/beam"] = (250, shot_beam)
    S["shot/rail"] = (251, shot_rail)
    S["shot/stun"] = (252, shot_stun)
    S["shot/sparks"] = (253, shot_sparks)
    # As long as each part's wind-up (MoveRules.Weight: 8, 24, 16 and 16 ticks).
    S["shot/charge_beam"] = (254, lambda r: shot_charge(r, 0.4, 500, 1400, 0.1))
    S["shot/charge_rail"] = (255, lambda r: shot_charge(r, 1.2, 90, 720, 0.4))
    S["shot/charge_stun"] = (256, lambda r: shot_charge(r, 0.8, 160, 520, 0.8))
    S["shot/charge_sparks"] = (257, lambda r: shot_charge(r, 0.8, 300, 900, 0.9))
    S["shot/overheat"] = (260, shot_overheat)
    S["shot/mark_hit"] = (258, lambda r: shot_mark(r, (1900,)))
    S["shot/mark_out"] = (259, lambda r: shot_mark(r, (880, 587)))
    S.update(calls.render())
    S.update(strikes.render())
    S.update(battle.render())
    S.update(places.render())
    S.update(rooms.render())
    S.update(opening.render())
    S.update(sleep.render())
    import palette  # the interface, reward and stage-change family (cohesion step 10)
    S.update(palette.render())
    import pool  # what a Spawnling hears, and the pool's music in six layers
    S.update(pool.render())
    import apexes  # each apex's own voice and blows
    S.update(apexes.render())
    import grants  # an apex's move becomes yours
    S.update(grants.render())
    import victory  # the tune after an apex is won
    S.update(victory.render())
    import moments  # Civilization's big moments
    S.update(moments.render())
    import voyage_moments  # the space stage's
    S.update(voyage_moments.render())
    return S


def write_ogg(x, path, wav_dir=None, quality=3):
    """x is one channel, or two rows for a stereo bed (the game can't place a stereo sound in the world)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    pcm = (np.clip(np.atleast_2d(x).T, -1, 1) * 32767).astype("<i2").tobytes()
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(np.atleast_2d(x).shape[0])
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", str(quality),
                        "-map_metadata", "-1", "-fflags", "+bitexact", str(path)], check=True)
        if wav_dir:
            out = pathlib.Path(wav_dir) / (str(path.relative_to(OUT)).replace("/", "_")[:-4] + ".wav")
            out.parent.mkdir(parents=True, exist_ok=True)
            pathlib.Path(tmp.name).replace(out)
        else:
            pathlib.Path(tmp.name).unlink()


def one(job):
    name, wav_dir = job
    seed, fn = render()[name]
    p = OUT / (name + ".ogg")
    if name.startswith("opening/") and p.stem in opening.LOOPS: quality = 8  # low steady loops tick at the join in a rougher file
    elif name.startswith("sleep/") and p.stem in sleep.LOOPS: quality = 5
    elif name.startswith("apex/"): quality = 0  # 448 of them: within about 1 dB of quality 3 on average, and a quarter smaller
    else: quality = 3
    write_ogg(fn(np.random.default_rng(seed)), p, wav_dir, quality)
    return p.stat().st_size


def main():
    wav_dir = sys.argv[sys.argv.index("--wav") + 1] if "--wav" in sys.argv else None
    only = sys.argv[sys.argv.index("--only") + 1] if "--only" in sys.argv else ""
    names = [n for n in render() if n.startswith(only)]
    with multiprocessing.Pool() as pool:
        total = sum(pool.imap_unordered(one, [(n, wav_dir) for n in names], chunksize=4))
    print(f"{len(names)} sounds, {total / 1024:.0f} KB")


if __name__ == "__main__":
    main()
