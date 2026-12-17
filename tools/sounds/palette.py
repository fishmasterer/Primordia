"""Primordia's sound palette (cohesion design, step 10): the interface, reward and stage-change sounds as one family.

Every sound here is built from the same voice, a soft "shell" pluck (a few slightly detuned sine partials with a quick
bright attack that mellows), tuned to the same D major pentatonic scale. So a button click, a reward and a new stage
sound like they come from one game: the click is one quiet note, a reward a short rising run, a stage change the full
run over a low drum and a swell. Rendered by synth.py with the rest; no samples go in.
"""
import numpy as np

from synth import SR, env, lowpass, mix, noise, norm, fade, place, sine, t  # noqa: F401

# D major pentatonic, from D4 up: D E F# A B, then the next octave.
D4 = 293.66
SCALE = [D4 * 2 ** (s / 12) for s in (0, 2, 4, 7, 9, 12, 14, 16, 19, 21, 24)]


def shell(freq, sec=0.9, bright=1.0):
    """The family's voice: a plucked shell. The fundamental rings; the upper partials die fast."""
    n = int(sec * SR)
    x = (sine(freq, sec) * env(n, 0.003, sec, 5.0)
         + 0.45 * bright * sine(freq * 2.003, sec) * env(n, 0.002, sec * 0.45, 6.0)
         + 0.22 * bright * sine(freq * 3.98, sec) * env(n, 0.001, sec * 0.2, 7.0)
         + 0.10 * bright * sine(freq * 6.1, sec) * env(n, 0.001, sec * 0.08, 8.0))
    return x


def run(notes, gap, sec=1.0, tail=0.6, bright=1.0, rise=0.0):
    """Notes (scale steps) one after another, each a little louder if rise > 0."""
    total = gap * (len(notes) - 1) + sec + tail
    parts = [place(shell(SCALE[n], sec, bright) * (1 + rise * i), gap * i, total) for i, n in enumerate(notes)]
    return mix(*parts)


def low_drum(rng, sec=0.8, pitch=1.0):
    """A soft low hide drum under the bigger moments: a sine that bends down, plus a muffled thump."""
    n = int(sec * SR)
    body = sine(np.linspace(110 * pitch, 55 * pitch, n), sec) * env(n, 0.002, sec * 0.6, 5.0)
    thump = noise(rng, 0.05)
    thump = np.convolve(thump, np.ones(40) / 40, mode="same") * env(len(thump), 0.001, 0.05, 6.0)
    return mix(body, 0.6 * thump)


def swell(rng, sec=1.6, root=D4 / 2):
    """A soft chord that swells in and fades: root, fifth and octave, gently beating."""
    n = int(sec * SR)
    shape = np.sin(np.linspace(0, np.pi, n)) ** 2
    chord = sine(root, sec) + 0.6 * sine(root * 1.5 * 1.002, sec) + 0.5 * sine(root * 2 * 0.998, sec)
    return chord * shape


# ---- the sounds -----------------------------------------------------------------------------------------

def click(rng, step=5):
    """A button: one short, quiet high note."""
    return fade(shell(SCALE[step], 0.18, 0.7) * 0.5, 0.02)


def page(rng, pitch=1.0):
    """A journal page: a breath of paper (filtered noise sweeping up) with a faint low note at its end."""
    sec = 0.32
    n = int(sec * SR)
    paper = noise(rng, sec)
    paper = np.convolve(paper, np.ones(6) / 6, mode="same") - np.convolve(paper, np.ones(60) / 60, mode="same")
    paper *= np.sin(np.linspace(0, np.pi, n)) ** 1.5
    note = place(shell(SCALE[0] * pitch, 0.3, 0.4) * 0.12, 0.16, sec + 0.3)
    return fade(mix(paper * 0.35, note), 0.03)


def hint(rng):
    """An instinct or hint: two soft high notes, a fifth apart."""
    return fade(run([7, 10], 0.09, 0.7, 0.2, 0.8), 0.05)


def reward(rng):
    """A reward: a quick rising run of three."""
    return fade(run([0, 2, 3], 0.08, 0.9, 0.3, 1.0, 0.1), 0.05)


def goal(rng):
    """A goal done: the reward's run and a landing note an octave up."""
    return fade(run([0, 2, 3, 5], 0.085, 1.0, 0.4, 1.0, 0.1), 0.05)


def milestone(rng):
    """A milestone: the run of five over a soft drum."""
    melody = run([0, 2, 3, 4, 5], 0.09, 1.1, 0.5, 1.0, 0.08)
    return fade(mix(melody, 0.5 * low_drum(rng, 0.7)), 0.05)


def stage(rng):
    """A new stage: the swell, the drum twice, and the full run up two octaves."""
    total = 3.2
    melody = place(run([0, 2, 3, 4, 5, 7, 8, 10], 0.11, 1.2, 0.5, 1.0, 0.05), 0.35, total)
    drums = mix(place(low_drum(rng, 0.8), 0.0, total), place(0.8 * low_drum(rng, 0.8, 1.05), 0.35, total))
    return fade(mix(0.6 * place(swell(rng, 2.4), 0.2, total), 0.7 * drums, melody), 0.2)


def emerge(rng):
    """Crawling ashore: a splash of water, then the stage run, starting low."""
    total = 2.6
    water = noise(rng, 0.9)
    water = np.convolve(water, np.ones(12) / 12, mode="same") * env(len(water), 0.02, 0.9, 4.0)
    melody = place(run([0, 2, 3, 4, 5, 7], 0.1, 1.1, 0.4, 1.0, 0.06), 0.4, total)
    return fade(mix(place(water * 0.5, 0.0, total), melody, 0.4 * place(swell(rng, 1.8), 0.4, total)), 0.2)


def totem(rng):
    """A Totem lights: a deep drum and a whoosh of flame under a low run."""
    total = 2.4
    fire = noise(rng, 1.2)
    fire = np.convolve(fire, np.ones(30) / 30, mode="same") * np.sin(np.linspace(0, np.pi, len(fire)))
    melody = place(run([0, 3, 5, 8], 0.14, 1.1, 0.4, 0.8, 0.05), 0.3, total)
    drums = mix(place(low_drum(rng, 1.0, 0.8), 0.0, total), place(low_drum(rng, 1.0, 0.8), 0.3, total))
    return fade(mix(0.8 * drums, place(fire * 0.4, 0.1, total), 0.8 * melody), 0.2)


def render():
    """(file path under sounds/, seed, function) for every palette file."""
    S = {}
    for i in range(3):
        S[f"ui/click{i + 1}"] = (300 + i, lambda r, i=i: norm(click(r, 5 + i), 0.5))
    for i in range(3):
        S[f"ui/page{i + 1}"] = (310 + i, lambda r, i=i: norm(page(r, 0.95 + 0.05 * i), 0.6))
    S["ui/hint"] = (320, lambda r: norm(hint(r), 0.6))
    S["reward/chime"] = (330, lambda r: norm(reward(r), 0.75))
    S["reward/goal"] = (331, lambda r: norm(goal(r), 0.8))
    S["reward/milestone"] = (332, lambda r: norm(milestone(r), 0.85))
    S["stage/advance"] = (340, lambda r: norm(stage(r), 0.9))
    S["stage/emerge"] = (341, lambda r: norm(emerge(r), 0.9))
    S["stage/totem"] = (342, lambda r: norm(totem(r), 0.9))
    return S
