"""Shared tools for the voice, fight and place sounds: everything works on whole numpy arrays, so it is quick.

Filters work on the whole clip at once (FFT). For a clip made to loop that is what makes the loop seamless: noise
shaped this way already joins its own start.
"""
import numpy as np

SR = 44100


def n_of(sec):
    return int(round(sec * SR))


def curve(points, n):
    """A contour through (time 0..1, value) points, n samples long. A plain number is held."""
    if isinstance(points, (int, float)):
        return np.full(n, float(points))
    xs, ys = zip(*points)
    return np.interp(np.linspace(0, 1, n), xs, ys)


def band(x, lo=0.0, hi=None, soft=0.35):
    """Keeps lo..hi Hz with soft edges (soft is the width of an edge in octaves)."""
    f = np.fft.rfftfreq(len(x), 1 / SR)
    lf = np.log2(np.maximum(f, 1e-3))
    g = np.ones(len(f))
    if lo:
        g *= 1 / (1 + np.exp(-(lf - np.log2(lo)) / soft * 3))
    if hi:
        g *= 1 / (1 + np.exp((lf - np.log2(hi)) / soft * 3))
    return np.fft.irfft(np.fft.rfft(x) * g, len(x))


def tilt(x, db_per_octave, ref=500.0):
    f = np.maximum(np.fft.rfftfreq(len(x), 1 / SR), 20)
    return np.fft.irfft(np.fft.rfft(x) * 10 ** (db_per_octave * np.log2(f / ref) / 20), len(x))


def moving(x, gains, win=1024):
    """Filters x with a response that changes over time: gains(freqs, time 0..1) gives the response for one frame."""
    hop = win // 4
    pad = np.concatenate([np.zeros(win), x, np.zeros(win * 2)])
    w = np.hanning(win + 1)[:-1]
    f = np.fft.rfftfreq(win, 1 / SR)
    out = np.zeros(len(pad))
    for s in range(0, len(pad) - win, hop):
        at = min(1.0, max(0.0, (s + win / 2 - win) / max(1, len(x))))
        out[s:s + win] += np.fft.irfft(np.fft.rfft(pad[s:s + win] * w) * gains(f, at), win) * w
    return out[win:win + len(x)] / 1.5


def wander(rng, n, hz, loop=False):
    """Slow random movement between -1 and 1, changing about hz times a second."""
    k = max(3, int(n * hz / SR) + 2)
    v = rng.uniform(-1, 1, k)
    if loop:
        v[-1] = v[0]
    at = np.linspace(0, k - 1, n)
    i = np.minimum(at.astype(int), k - 2)
    u = at - i
    u = u * u * (3 - 2 * u)
    return v[i] * (1 - u) + v[i + 1] * u


def hit(n, attack, decay):
    """A quick rise and an exponential fall; decay is the time to fall by 60 dB."""
    t = np.arange(n) / SR
    return np.minimum(1, t / max(attack, 1e-4)) * 10 ** (-3 * t / decay)


def swell(n, attack, release, power=1.5):
    e = np.ones(n)
    a, r = min(n, max(1, n_of(attack))), min(n, max(1, n_of(release)))
    e[:a] *= np.sin(np.linspace(0, np.pi / 2, a)) ** 2
    e[-r:] *= np.linspace(1, 0, r) ** power
    return e


def norm(x, peak=0.9):
    m = np.max(np.abs(x))
    return x * (peak / m) if m > 0 else x


def mix(*parts):
    """Adds (clip, start in seconds, gain) or plain clips together."""
    parts = [p if isinstance(p, tuple) else (p, 0.0, 1.0) for p in parts]
    out = np.zeros(max(n_of(at) + len(x) for x, at, _ in parts))
    for x, at, g in parts:
        out[n_of(at):n_of(at) + len(x)] += x * g
    return out


def convolve(x, h):
    n = len(x) + len(h)
    size = 1 << int(np.ceil(np.log2(n)))
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(h, size), size)[:n]


def air(rng, x, sec=0.35, wet=0.12, dark=2500):
    """A little open-air tail: a few late echoes, darker than the sound itself."""
    n = n_of(sec)
    h = band(rng.standard_normal(n) * hit(n, 0.01, sec), 120, dark)
    h[:n_of(0.012)] = 0
    h /= np.sqrt(np.sum(h ** 2)) + 1e-9
    y = convolve(x, h) * wet
    y[:len(x)] += x
    return y


def far(rng, x, dark=1400, sec=1.6, wet=0.7):
    """The same sound a long way off: the top gone, mostly echo."""
    return air(rng, band(x, 60, dark), sec, wet, dark)


def drive(x, amount):
    """Soft overload, the rasp of a throat pushed hard."""
    x = norm(x, 1.0)
    return np.tanh(x * (1 + amount * 3)) / np.tanh(1 + amount * 3)


def ring(freqs, sec, decay, attack=0.0008, phases=None):
    """Something solid being struck: a set of (frequency, gain) tones, higher ones dying faster."""
    n = n_of(sec)
    t = np.arange(n) / SR
    base = freqs[0][0]
    out = np.zeros(n)
    for i, (f, g) in enumerate(freqs):
        out += g * np.sin(2 * np.pi * f * t + (phases[i] if phases is not None else i)) * 10 ** (-3 * t / (decay * (base / f) ** 0.6))
    return out * np.minimum(1, t / attack)


def rms_to(x, rms, peak=0.92):
    """Sets how loud a clip is on average over its louder half, without going past the peak."""
    e = np.sqrt(np.convolve(x ** 2, np.ones(2205) / 2205, "same"))
    loud = np.sqrt(np.mean(e[e >= np.median(e)] ** 2)) + 1e-9
    # A clip with sharp peaks may be turned up until they stand half over the limit; those few are then rounded off.
    x = x * min(rms / loud, 1.5 * peak / (np.max(np.abs(x)) + 1e-9))
    return peak * np.tanh(x / peak) if np.max(np.abs(x)) > peak else x
