"""SIEGENIGHT: every siege sound, made here from noise and sums, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/siege_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
Out:  src/main/resources/assets/lanternring/sounds/siege/*.ogg, mono

horn_1/2   the war horn far out at dusk: a low brassy bellow that swells, wavers and falls, with a long hall tail
drums_1/2  the horde's war drums: a slow heavy four-beat, skins and a deep body thump
ram_1/2    the ram's head on a gate: a huge wooden crack with splinters and a low boom under it
roar_1/2   the brute's roar: growled formants over a falling rough pitch
slam_1/2   the brute's slam: a ground thump, rubble and a sub drop
snarl_1/2  a Dread Runner arriving: a hiss through teeth and a clicking rattle in the throat
won        the city held: a bright rising horn call, three notes
lost       the city fell: a long falling horn and a dull bell under it
"""
import os
import sys

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "sounds", "siege")


def secs(s):
    return np.arange(int(s * SR)) / SR


def band(x, lo, hi, soft=0.35):
    f = np.fft.rfftfreq(len(x), 1 / SR)
    f[0] = 1
    up = np.clip((np.log2(f / lo) / soft + 1) / 2, 0, 1) if lo > 0 else 1
    dn = np.clip((np.log2(hi / f) / soft + 1) / 2, 0, 1)
    return np.fft.irfft(np.fft.rfft(x) * up * dn, len(x))


def put(into, what, at, gain=1.0):
    i = max(0, int(at * SR))
    n = min(len(what), len(into) - i)
    if n > 0:
        into[i:i + n] += what[:n] * gain


def unit(x):
    return x / (np.max(np.abs(x)) + 1e-9)


def noise(r, s, lo, hi, tau, rise=0.0002):
    t = secs(s)
    return unit(band(r.standard_normal(len(t)), lo, hi)) * np.exp(-t / tau) * np.minimum(1, t / rise)


def fade(x, s=0.05):
    n = int(s * SR)
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


def hall(x, s=1.4, mix=0.35, r=None):
    """A cheap long tail: decaying noise convolved in, low-passed."""
    r = r or np.random.default_rng(7)
    t = secs(s)
    ir = r.standard_normal(len(t)) * np.exp(-t / (s / 5))
    ir = band(ir, 80, 3500)
    wet = np.fft.irfft(np.fft.rfft(np.concatenate([x, np.zeros(len(ir))])) * np.fft.rfft(np.concatenate([ir, np.zeros(len(x))])), len(x) + len(ir))
    out = np.concatenate([x, np.zeros(len(ir))]) + unit(wet) * mix * np.max(np.abs(x))
    return out


def brass(f, env, bright=6, r=None):
    """A horn: summed harmonics whose brightness follows the loudness, a little breath noise."""
    n = len(f)
    ph = 2 * np.pi * np.cumsum(f) / SR
    out = np.zeros(n)
    for h in range(1, 14):
        w = np.clip(env * bright - (h - 1) * 0.55, 0, 1) / h ** 0.7
        out += np.sin(ph * h) * w
    if r is not None:
        out += band(r.standard_normal(n), 300, 3000) * 0.04 * env
    return out * env


def horn(k):
    r = np.random.default_rng(10 + k)
    s = 4.2
    t = secs(s)
    base = [73.4, 65.4][k]
    f = base * (1 + 0.012 * np.sin(2 * np.pi * 4.6 * t) * np.clip(t - 0.8, 0, 1)) * (1 - 0.06 * np.clip((t - 2.6) / 1.4, 0, 1) ** 2)
    env = np.clip(t / 0.9, 0, 1) ** 1.6 * np.clip((s - t) / 1.2, 0, 1)
    env *= 1 + 0.08 * np.sin(2 * np.pi * 1.3 * t)
    x = brass(f, env, 5, r) + brass(f * 1.501, env * 0.35, 3) * 0.4
    return fade(unit(hall(x, 2.2, 0.5, r)) * 0.9, 0.3)


def drum_hit(r, big):
    s = 0.9
    t = secs(s)
    body = np.sin(2 * np.pi * np.cumsum(48 + 70 * np.exp(-t / 0.05)) / SR) * np.exp(-t / (0.32 if big else 0.2))
    skin = noise(r, s, 120, 1600, 0.06) * 0.35
    return unit(body + skin)


def drums(k):
    r = np.random.default_rng(20 + k)
    s = 3.4
    x = np.zeros(int(s * SR))
    beats = [(0.0, 1, 1.0), (0.42, 0, 0.6), (0.84, 1, 0.95), (1.26, 0, 0.55), (1.68, 1, 1.0), (1.89, 0, 0.5), (2.1, 1, 0.9)] if k == 0 else \
        [(0.0, 1, 1.0), (0.6, 1, 0.8), (1.2, 1, 1.0), (1.5, 0, 0.5), (1.8, 1, 0.9), (2.4, 0, 0.6)]
    for at, big, g in beats:
        put(x, drum_hit(r, big), at + r.uniform(-0.01, 0.01), g)
    return fade(unit(hall(x, 1.2, 0.3, r)) * 0.95, 0.2)


def ram(k):
    r = np.random.default_rng(30 + k)
    s = 2.2
    t = secs(s)
    x = np.zeros(len(t))
    boom = np.sin(2 * np.pi * np.cumsum(38 + 60 * np.exp(-t / 0.04)) / SR) * np.exp(-t / 0.45)
    crack = noise(r, s, 400, 7000, 0.05) * 0.9
    knock = noise(r, s, 150, 900, 0.12) * 0.7
    x += boom * 1.1 + crack + knock
    for i in range(14):
        put(x, noise(r, 0.08, 1500, 9000, 0.012) * r.uniform(0.1, 0.35), 0.05 + r.exponential(0.18))
    return fade(unit(hall(x, 1.0, 0.25, r)) * 0.95, 0.2)


def growl(r, s, f0, f1, formants, rough=0.6):
    t = secs(s)
    f = f1 + (f0 - f1) * (1 - t / s) ** 1.5
    f *= 1 + 0.08 * band(r.standard_normal(len(t)), 10, 60) * rough
    ph = 2 * np.pi * np.cumsum(f) / SR
    src = np.sign(np.sin(ph)) * 0.5 + np.sin(ph) * 0.5 + band(r.standard_normal(len(t)), 100, 4000) * rough * 0.6
    am = 1 + 0.5 * np.sin(2 * np.pi * 31 * t) * rough
    out = np.zeros(len(t))
    for fc, g in formants:
        out += band(src * am, fc / 1.25, fc * 1.25, 0.2) * g
    return unit(out)


def roar(k):
    r = np.random.default_rng(40 + k)
    s = 2.4
    t = secs(s)
    env = np.clip(t / 0.25, 0, 1) * np.clip((s - t) / 0.9, 0, 1) ** 1.3
    x = growl(r, s, [110, 95][k], [70, 62][k], [(400, 1.0), (850, 0.7), (2300, 0.25)], 0.8) * env
    sub = np.sin(2 * np.pi * np.cumsum(np.full(len(t), 45.0)) / SR) * env * 0.4
    return fade(unit(hall(x + sub, 1.2, 0.3, r)) * 0.95, 0.2)


def slam(k):
    r = np.random.default_rng(50 + k)
    s = 2.0
    t = secs(s)
    thump = np.sin(2 * np.pi * np.cumsum(30 + 90 * np.exp(-t / 0.03)) / SR) * np.exp(-t / 0.5)
    hit = noise(r, s, 60, 1200, 0.09)
    x = thump * 1.3 + hit
    for i in range(30):
        put(x, noise(r, 0.12, 300, 5000, 0.02) * r.uniform(0.05, 0.3), 0.03 + r.exponential(0.25))
    return fade(unit(x) * 0.95, 0.2)


def snarl(k):
    r = np.random.default_rng(60 + k)
    s = 1.6
    t = secs(s)
    hiss = noise(r, s, 2500, 11000, 0.5, 0.15) * np.clip((s - t) / 0.6, 0, 1)
    rattle = np.zeros(len(t))
    rate = [17, 23][k]
    for i in range(int(s * rate * 0.7)):
        put(rattle, noise(r, 0.02, 600, 4000, 0.004), 0.25 + i / rate + r.uniform(-0.004, 0.004), r.uniform(0.4, 0.8))
    g = growl(r, s, 180, 150, [(700, 1.0), (1700, 0.6)], 0.9) * np.clip(t / 0.3, 0, 1) * np.clip((s - t) / 0.5, 0, 1) * 0.5
    return fade(unit(hiss * 0.8 + rattle * 0.7 + g) * 0.9, 0.1)


def call(notes, s, r):
    x = np.zeros(int(s * SR))
    for at, f0, dur, g in notes:
        t = secs(dur)
        env = np.clip(t / 0.06, 0, 1) * np.clip((dur - t) / 0.25, 0, 1)
        put(x, brass(np.full(len(t), f0) * (1 + 0.004 * np.sin(2 * np.pi * 5 * t)), env, 7, r), at, g)
    return x


def won():
    r = np.random.default_rng(70)
    x = call([(0.0, 196.0, 0.45, 0.8), (0.42, 246.9, 0.45, 0.85), (0.84, 293.7, 1.6, 1.0)], 2.8, r)
    return fade(unit(hall(x, 1.6, 0.4, r)) * 0.9, 0.3)


def lost():
    r = np.random.default_rng(80)
    s = 4.6
    t = secs(s)
    f = 98 * (1 - 0.25 * np.clip((t - 0.6) / 3.0, 0, 1))
    env = np.clip(t / 0.4, 0, 1) * np.clip((s - t) / 1.6, 0, 1)
    x = brass(f, env, 4, r)
    bell = np.zeros(len(t))
    for at in (0.0, 1.8):
        tb = secs(s - at)
        b = sum(np.sin(2 * np.pi * 110 * m * tb) * np.exp(-tb / (2.2 / (1 + i))) / (1 + i) for i, m in enumerate((1, 2.0, 2.4, 3.0, 4.2)))
        put(bell, b, at, 0.5)
    return fade(unit(hall(x + bell, 2.0, 0.45, r)) * 0.9, 0.4)


def write(name, x, kbps=80):
    path = os.path.join(OUT, name + ".ogg")
    if os.path.exists(path):
        os.remove(path)
    sound = aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR)
    sound.write(path, SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, kbps * 1000, 4096)
    size = os.path.getsize(path)
    print("SIEGE %-10s %5.2f s %6.1f KB  peak %.2f" % (name, len(x) / SR, size / 1024, np.max(np.abs(x))))
    return size


def main():
    os.makedirs(OUT, exist_ok=True)
    total = 0
    for k in range(2):
        total += write("horn_%d" % (k + 1), horn(k))
        total += write("drums_%d" % (k + 1), drums(k))
        total += write("ram_%d" % (k + 1), ram(k))
        total += write("roar_%d" % (k + 1), roar(k))
        total += write("slam_%d" % (k + 1), slam(k))
        total += write("snarl_%d" % (k + 1), snarl(k), 64)
    total += write("won", won())
    total += write("lost", lost())
    print("SIEGE all together %.0f KB" % (total / 1024))


try:
    main()
except Exception:
    import traceback
    traceback.print_exc()
    sys.exit(1)
