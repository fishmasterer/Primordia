"""An apex's move becomes yours: one piece of ten seconds for each of the two ways, timed to core/moment/GrantBeats.java.

It bows or lies still (0 s), its light goes over to you (2.6 s), and you do as it does (5.6 s). Every apex keeps the voice and the
blows it has in its fight, and has one instrument of its own under them: wet wood, clay, stone or a ship's bell. Befriended is a
major chord that opens; defeated is a drum and an open fifth, with its voice coming back from far away.
"""
import numpy as np

import apex_beasts as beasts
import apexes
from dsp import SR, air, band, curve, drive, far, hit, mix, moving, n_of, norm, ring, rms_to, swell

FLOWS, LANDS, CARD, LENGTH = 2.6, 5.6, 6.9, 10.0

# Its key note, what it strikes for a note (partial, gain), how long that rings, and how dull it is.
BODIES = {
    "mire": (73.4, [(1, 1), (3.9, 0.28), (9.2, 0.06)], 0.55, 2600),
    "ravager": (82.4, [(1, 1), (2.3, 0.45), (3.6, 0.2), (5.1, 0.08)], 0.7, 2200),
    "scree": (98.0, [(1, 1), (2.76, 0.5), (5.4, 0.25), (8.9, 0.1)], 1.1, 5200),
    "wreck": (110.0, [(0.5, 0.35), (1, 1), (1.2, 0.5), (2, 0.6), (2.74, 0.3), (4.1, 0.15)], 2.6, 4200),
}
# The blow it teaches, by (befriended, defeated): what is heard as you do it, and how far before the landing it has to start.
BLOWS = {
    "mire": ((apexes.mire_tongue, 0.05), (apexes.mire_tongue, 0.29)),
    "ravager": ((beasts.ravager_kick, 0.0), (beasts.ravager_gore, 0.12)),
    "scree": ((beasts.scree_slates, 0.0), (beasts.scree_roll, 0.1)),
    "wreck": ((beasts.wreck_anchor, 0.62), (beasts.wreck_shell, 0.33)),
}
SAYS = {"mire": (lambda r, k=1.0: apexes.croak(r, 1.1, [(0, 54 * k), (0.5, 74 * k), (1, 50 * k)], rate=[(0, 15), (1, 9)], amp=[(0, 0.4), (0.5, 1), (1, 0.5)], wet=0.6), apexes.mire_roar), "ravager": (beasts.ravager_idle, beasts.ravager_roar),
        "scree": (beasts.scree_idle, beasts.scree_roar), "wreck": (beasts.wreck_idle, beasts.wreck_roar)}
MAJOR = (1, 9 / 8, 5 / 4, 3 / 2, 5 / 3)
OPEN = (1, 9 / 8, 4 / 3, 3 / 2, 16 / 9)


def cry(r, body, k=1.0):
    """Its roar from where its mouth opens."""
    return norm(SAYS[body][1](r, k)[n_of(apexes.MOUTH_OPENS[body]):], 1)


def struck(body, f, sec=1.6):
    _, tones, rings, dull = BODIES[body]
    return band(ring([(f * k, g) for k, g in tones], sec, rings), 40, dull)


def pad(sec, base, tones, amp, warm=900):
    """Held voices, three a little apart to each note."""
    n = n_of(sec)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for i, (k, g) in enumerate(tones):
        for d in (-0.0022, 0.0004, 0.0027):
            x = 2 * np.pi * base * k * (1 + d) * t + i * 1.9 + d * 900
            out += g * (np.sin(x) + 0.35 * np.sin(2 * x) + 0.18 * np.sin(3 * x) + 0.08 * np.sin(4 * x))
    return norm(band(out, 40, warm), 1) * curve(amp, n)


def drum(r, f=58, sec=1.4, skin=0.5):
    n = n_of(sec)
    t = np.arange(n) / SR
    y = np.sin(2 * np.pi * np.cumsum(f + f * 1.2 * np.exp(-t * 24)) / SR) * hit(n, 0.002, sec)
    y += 0.5 * np.sin(2 * np.pi * np.cumsum(f * 2.3 + f * np.exp(-t * 30)) / SR) * hit(n, 0.002, sec * 0.4)
    return drive(y + band(r.standard_normal(n), 200, 2400) * hit(n, 0.001, 0.09) * skin, 0.5)


def rush(r, sec, lo, hi):
    """Air drawn in towards you, ending as the light gets there."""
    n = n_of(sec)
    y = moving(r.standard_normal(n), lambda f, u: np.exp(-((np.log2(np.maximum(f, 20)) - np.log2(lo * (hi / lo) ** u)) / 0.8) ** 2))
    return norm(y, 1) * curve([(0, 0), (0.6, 0.35), (0.97, 1), (1, 0)], n)


def friend(r, body):
    base = BODIES[body][0]
    says = SAYS[body][0]
    (blow, early), _ = BLOWS[body]
    parts = [(norm(says(r), 1), 0.35, 0.5), (pad(LANDS, base * 2, [(1, 1), (3 / 2, 0.6), (5 / 4, 0.35)], [(0, 0), (0.25, 0.35), (0.6, 0.5), (1, 1)], 1100), 0, 0.34)]
    # Two notes as it bows, then up two octaves and more as the light goes over.
    parts += [(struck(body, base * k, 2.0), at, 0.42) for k, at in ((2, 0.5), (3, 1.4))]
    climb = [base * 2 * 2 ** (i // 5) * MAJOR[i % 5] for i in range(12)]
    parts += [(struck(body, f), FLOWS + 2.9 * (i / 12) ** 0.9, 0.26 + 0.02 * i) for i, f in enumerate(climb)]
    parts += [(rush(r, LANDS - FLOWS, 500, 3200), FLOWS, 0.13)]
    # You do it.
    parts += [(norm(blow(r), 1), LANDS - early, 0.75), (drum(r, base * 0.6 if base > 90 else base * 0.8), LANDS, 0.8), (cry(r, body), LANDS + 0.25, 0.42)]
    parts += [(pad(LENGTH - LANDS, base, [(1, 1), (2, 0.9), (3, 0.6), (4, 0.45), (5, 0.4), (6, 0.2)], [(0, 0), (0.02, 1), (0.35, 0.75), (1, 0)], 1900), LANDS, 0.5)]
    parts += [(struck(body, base * k, 2.4), CARD + at, 0.5) for k, at in ((4, 0), (5, 0.17), (6, 0.34), (8, 0.55))]
    return mix(*parts)


def beaten(r, body):
    base = BODIES[body][0]
    _, (blow, early) = BLOWS[body]
    low = base if base < 90 else base / 2
    parts = [(pad(LANDS, low, [(1, 1), (2, 0.6), (3, 0.35)], [(0, 0), (0.15, 0.5), (0.6, 0.45), (1, 1)], 620), 0, 0.42), (norm(far(r, SAYS[body][0](r, 0.8), 900, 1.4, 0.6), 1), 0.3, 0.42)]
    # A heart, slow and then quick, while the last of it comes over.
    at, gap = 0.6, 1.0
    while at < LANDS - 0.25:
        parts += [(drum(r, 50, 0.5, 0.15), at, 0.5), (drum(r, 58, 0.4, 0.1), at + 0.16, 0.32)]
        at, gap = at + gap, gap * (0.92 if at < FLOWS else 0.8)
        gap = max(gap, 0.42)
    parts += [(rush(r, LANDS - FLOWS, 160, 2400), FLOWS, 0.42)]
    parts += [(struck(body, base * 2 * OPEN[i % 5] * 2 ** (i // 5)), FLOWS + 0.3 + 0.33 * i, 0.16 + 0.03 * i) for i in range(8)]
    # You do it, and it cries out with you.
    parts += [(norm(blow(r), 1), LANDS - early, 0.95), (drum(r, 46, 2.0, 0.8), LANDS, 1.1), (norm(far(r, cry(r, body, 0.86), 2200, 1.8, 0.5), 1), LANDS + 0.12, 0.62)]
    held = pad(LENGTH - LANDS, low, [(1, 1), (2, 1), (3, 0.8), (4, 0.6), (6, 0.35)], [(0, 0), (0.02, 1), (0.4, 0.7), (1, 0)], 1500)
    parts += [(drive(held, 0.5) * 0.8, LANDS, 0.52)]
    parts += [(drum(r, f, 1.2, 0.7), CARD + at, g) for f, at, g in ((62, 0, 0.6), (62, 0.24, 0.5), (48, 0.48, 0.9))]
    parts += [(struck(body, base * k, 2.4), CARD + at, 0.4) for k, at in ((2, 0), (3, 0.24), (4, 0.48))]
    return mix(*parts)


def finish(r, x):
    """Out of doors, and as wide as the land: each ear hears its own echoes."""
    n = n_of(LENGTH)
    y = np.stack([rms_to(air(r, x, 1.6, 0.22, 2600)[:n], 0.2) for _ in range(2)])
    return y * swell(n, 0.01, 1.2)


def render():
    return {f"grant/{body}_{way}": (7600 + 2 * i + k, lambda r, body=body, make=make: finish(r, make(r, body)))
            for i, body in enumerate(BODIES) for k, (way, make) in enumerate((("friend", friend), ("beaten", beaten)))}
