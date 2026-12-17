"""SWORDARMS: sword, knife, guard, parry, stagger and skinning sounds, made here from noise and sums, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/melee_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
Out:  src/main/resources/assets/lanternring/sounds/melee/*.ogg, mono 44.1 kHz, three takes of each (seeds 1-3)

A swing is air torn by a moving edge: band noise whose pitch and loudness ride the blade's speed (fast in the middle of the
cut). A hit is the edge's bite (a short bright crack) then what it went into: flesh is a wet low thump with a smack, bone a
hard knock with a crack and splinters, metal a ring of inharmonic partials, wood a hollow knock, stone a dry chip, slime a
squelch, shell a crunch. A parry is two blades meeting: a bright clash, then a long ring with a slight beat.
"""
import os

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "sounds", "melee")


def secs(s):
    return np.arange(int(round(s * SR))) / SR


def band(x, lo, hi, soft=0.35):
    f = np.fft.rfftfreq(len(x), 1 / SR)
    f[0] = 1
    up = np.clip((np.log2(f / lo) / soft + 1) / 2, 0, 1) if lo > 0 else 1
    dn = np.clip((np.log2(hi / f) / soft + 1) / 2, 0, 1)
    return np.fft.irfft(np.fft.rfft(x) * up * dn, len(x))


def unit(x):
    return x / (np.max(np.abs(x)) + 1e-9)


def put(into, what, at, gain=1.0):
    i = int(at * SR)
    n = min(len(what), len(into) - i)
    if n > 0 and i >= 0:
        into[i:i + n] += what[:n] * gain


def noise(r, s, lo, hi, tau, rise=0.0003):
    t = secs(s)
    return unit(band(r.standard_normal(len(t)), lo, hi)) * np.exp(-t / tau) * np.minimum(1, t / rise)


def ring(r, s, f0, ratios, tau, gains=None):
    t = secs(s)
    x = np.zeros(len(t))
    for i, k in enumerate(ratios):
        g = gains[i] if gains else 1 / (1 + i)
        x += g * np.sin(2 * np.pi * f0 * k * (1 + r.uniform(-0.004, 0.004)) * t + r.uniform(0, 6.28)) * np.exp(-t / (tau / (1 + 0.35 * i)))
    return unit(x) * np.minimum(1, t / 0.0005)


def swept(r, s, lo0, hi0, lo1, hi1, shape):
    """Noise whose band moves from lo0-hi0 to lo1-hi1, in short frames, loudness by shape(t in 0-1)."""
    n = int(s * SR)
    out = np.zeros(n)
    frame = 1024
    win = np.hanning(frame * 2)
    for i in range(0, n, frame):
        k = i / n
        seg = band(r.standard_normal(frame * 2), lo0 + (lo1 - lo0) * k, hi0 + (hi1 - hi0) * k) * win
        put(out, seg * shape(k), i / SR)
    return unit(out)


def soft(x, drive=1.4):
    return np.tanh(x * drive) / np.tanh(drive)


def finish(x, peak=0.9):
    x = x - np.mean(x)
    fade = int(0.004 * SR)
    x[-fade:] *= np.linspace(1, 0, fade)
    return unit(x) * peak


# ---------------------------------------------------------------- the sounds

def swing_whoosh(r):
    s = 0.34
    x = swept(r, s, 300, 1400, 900, 5200, lambda k: np.sin(np.pi * min(1, k * 1.15)) ** 2)
    whistle = np.sin(2 * np.pi * np.cumsum(np.interp(secs(s), [0, s * 0.5, s], [600, 1500, 900])) / SR)
    x += 0.12 * whistle * np.sin(np.pi * np.clip(secs(s) / s, 0, 1)) ** 4
    return finish(x, 0.75)


def swing_heavy(r):
    s = 0.48
    x = swept(r, s, 120, 700, 400, 2600, lambda k: np.sin(np.pi * min(1, k * 1.1)) ** 1.6)
    x += 0.5 * unit(band(r.standard_normal(int(s * SR)), 60, 220)) * np.sin(np.pi * np.clip(secs(s) / s, 0, 1)) ** 2
    return finish(x, 0.85)


def bite(r):
    return noise(r, 0.05, 2500, 9000, 0.006)


def hit_flesh(r):
    x = np.zeros(int(0.42 * SR))
    put(x, bite(r), 0, 0.35)
    put(x, noise(r, 0.3, 70, 380, 0.06, 0.002), 0.004, 1.0)
    put(x, noise(r, 0.12, 400, 1800, 0.025), 0.006, 0.55)
    # The wet part: slow lumpy low noise after.
    t = secs(0.36)
    wet = unit(band(r.standard_normal(len(t)), 200, 900)) * np.exp(-t / 0.09) * (0.6 + 0.4 * np.sin(2 * np.pi * 23 * t))
    put(x, wet, 0.03, 0.35)
    return finish(soft(x, 1.6), 0.95)


def hit_bone(r):
    x = np.zeros(int(0.4 * SR))
    put(x, bite(r), 0, 0.5)
    put(x, ring(r, 0.2, r.uniform(620, 780), [1, 2.3, 3.9, 5.6], 0.03), 0.002, 0.8)
    put(x, noise(r, 0.08, 1500, 6000, 0.012), 0.003, 0.7)
    for k in range(r.integers(3, 6)):
        put(x, noise(r, 0.03, 2500, 8000, 0.004), 0.02 + r.uniform(0, 0.12), 0.25 * r.uniform(0.5, 1))
    put(x, noise(r, 0.2, 90, 400, 0.04), 0.003, 0.5)
    return finish(soft(x), 0.95)


def hit_metal(r):
    x = np.zeros(int(1.0 * SR))
    put(x, bite(r), 0, 0.7)
    put(x, ring(r, 0.95, r.uniform(980, 1250), [1, 2.76, 5.4, 8.93, 13.3], 0.28, [1, 0.7, 0.45, 0.3, 0.2]), 0.001, 0.9)
    put(x, noise(r, 0.15, 800, 5000, 0.02), 0.002, 0.4)
    return finish(soft(x, 1.2), 0.9)


def hit_wood(r):
    x = np.zeros(int(0.35 * SR))
    put(x, bite(r), 0, 0.4)
    put(x, ring(r, 0.25, r.uniform(180, 240), [1, 2.6, 4.1], 0.04), 0.001, 0.9)
    put(x, noise(r, 0.12, 500, 2500, 0.02), 0.002, 0.45)
    return finish(soft(x), 0.9)


def hit_stone(r):
    x = np.zeros(int(0.35 * SR))
    put(x, bite(r), 0, 0.6)
    put(x, noise(r, 0.25, 1200, 7000, 0.025), 0.001, 0.8)
    put(x, ring(r, 0.2, r.uniform(1600, 2100), [1, 2.9, 4.7], 0.02), 0.001, 0.5)
    for k in range(4):
        put(x, noise(r, 0.02, 3000, 9000, 0.003), 0.03 + r.uniform(0, 0.15), 0.2)
    return finish(soft(x), 0.9)


def hit_slime(r):
    s = 0.45
    t = secs(s)
    x = unit(band(r.standard_normal(len(t)), 120, 700)) * np.exp(-t / 0.12) * (0.55 + 0.45 * np.sin(2 * np.pi * np.interp(t, [0, s], [30, 9]) * t))
    x += 0.5 * np.sin(2 * np.pi * np.cumsum(np.interp(t, [0, s], [260, 90])) / SR) * np.exp(-t / 0.08)
    y = np.zeros(len(t))
    put(y, bite(r), 0, 0.15)
    return finish(soft(x + y, 1.8), 0.85)


def hit_shell(r):
    x = np.zeros(int(0.4 * SR))
    put(x, bite(r), 0, 0.5)
    for k in range(r.integers(5, 9)):
        put(x, noise(r, 0.03, 1200, 6000, 0.005), r.uniform(0, 0.09), r.uniform(0.4, 1))
    put(x, noise(r, 0.2, 200, 900, 0.04), 0.004, 0.5)
    return finish(soft(x), 0.9)


def knife_out(r):
    s = 0.22
    x = swept(r, s, 1500, 4000, 3000, 9000, lambda k: np.sin(np.pi * k) ** 2)
    y = np.zeros(len(x))
    put(y, ring(r, 0.18, r.uniform(3200, 3600), [1, 2.2, 3.7], 0.05), 0.0, 0.25)
    return finish(x + y, 0.6)


def knife_stab(r):
    x = np.zeros(int(0.4 * SR))
    put(x, knife_out(r), 0, 0.35)
    put(x, noise(r, 0.06, 2000, 8000, 0.006), 0.07, 0.6)
    put(x, noise(r, 0.25, 80, 450, 0.05, 0.001), 0.072, 1.0)
    put(x, noise(r, 0.1, 500, 1800, 0.02), 0.074, 0.5)
    return finish(soft(x, 1.6), 0.95)


def knife_backstab(r):
    x = np.zeros(int(0.65 * SR))
    put(x, knife_stab(r), 0, 1)
    # Pushed in deep and turned: a second, lower, longer push and a wet drag.
    put(x, noise(r, 0.35, 60, 300, 0.09, 0.004), 0.14, 0.9)
    t = secs(0.3)
    put(x, unit(band(r.standard_normal(len(t)), 250, 1100)) * np.exp(-t / 0.1) * (0.5 + 0.5 * np.sin(2 * np.pi * 17 * t)), 0.16, 0.45)
    return finish(soft(x, 1.7), 0.97)


def guard_up(r):
    s = 0.3
    x = swept(r, s, 600, 2500, 1500, 6000, lambda k: np.sin(np.pi * k) ** 2) * 0.5
    y = np.zeros(len(x))
    put(y, ring(r, 0.25, r.uniform(2300, 2600), [1, 2.4, 4.1], 0.06), 0.18, 0.35)
    put(y, noise(r, 0.1, 150, 600, 0.03), 0.17, 0.3)
    return finish(x + y, 0.6)


def guard_block(r):
    x = np.zeros(int(0.7 * SR))
    put(x, noise(r, 0.06, 1500, 8000, 0.008), 0, 0.8)
    put(x, ring(r, 0.65, r.uniform(700, 850), [1, 2.4, 4.3, 6.9], 0.16), 0.001, 0.8)
    put(x, noise(r, 0.25, 70, 350, 0.05), 0.001, 0.7)
    return finish(soft(x, 1.4), 0.92)


def parry(r):
    x = np.zeros(int(1.4 * SR))
    put(x, noise(r, 0.05, 2500, 11000, 0.005), 0, 1.0)
    f0 = r.uniform(1350, 1550)
    put(x, ring(r, 1.35, f0, [1, 2.71, 5.2, 8.6], 0.5, [1, 0.6, 0.4, 0.25]), 0.0005, 1.0)
    put(x, ring(r, 1.35, f0 * 1.006, [1, 2.74], 0.45, [0.7, 0.4]), 0.0005, 0.7)
    put(x, ring(r, 0.8, f0 * 0.62, [1, 2.2, 3.9], 0.25), 0.0008, 0.5)
    t = secs(0.12)
    put(x, unit(band(r.standard_normal(len(t)), 3000, 9000)) * np.exp(-t / 0.03) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 70 * t))), 0.004, 0.4)
    return finish(soft(x, 1.2), 0.95)


def stagger(r):
    s = 0.6
    t = secs(s)
    x = unit(band(r.standard_normal(len(t)), 90, 500)) * np.exp(-t / 0.15)
    x += 0.6 * swept(r, s, 200, 900, 100, 500, lambda k: np.exp(-3 * k))
    y = np.zeros(len(t))
    for k in range(3):
        put(y, noise(r, 0.08, 120, 600, 0.02), 0.08 + 0.12 * k + r.uniform(0, 0.03), 0.6 - 0.15 * k)
    return finish(soft(x + y, 1.5), 0.85)


def skin_cut(r):
    s = 0.5
    t = secs(s)
    # The blade drawn along under the hide: a tearing rasp, lumpy, then a wet peel.
    rasp = unit(band(r.standard_normal(len(t)), 900, 4500)) * (0.6 + 0.4 * np.abs(np.sin(2 * np.pi * np.interp(t, [0, s], [38, 22]) * t)))
    shape = np.sin(np.pi * np.clip(t / (s * 0.8), 0, 1)) ** 1.5
    x = rasp * shape
    put(x, noise(r, 0.25, 150, 700, 0.06), s * 0.55, 0.6)
    return finish(soft(x, 1.5), 0.75)


SOUNDS = [swing_whoosh, swing_heavy, hit_flesh, hit_bone, hit_metal, hit_wood, hit_stone, hit_slime, hit_shell, knife_out,
          knife_stab, knife_backstab, guard_up, guard_block, parry, stagger, skin_cut]


def write(name, x, kbps=96):
    path = os.path.join(OUT, name + ".ogg")
    if os.path.exists(path):
        os.remove(path)
    sound = aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR)
    sound.write(path, SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, kbps * 1000, 4096)
    print("MELEE %-20s %5.2f s %6.1f KB peak %.2f" % (name, len(x) / SR, os.path.getsize(path) / 1024, np.max(np.abs(x))))


def main():
    os.makedirs(OUT, exist_ok=True)
    for fn in SOUNDS:
        for seed in (1, 2, 3):
            write("%s_%d" % (fn.__name__, seed), fn(np.random.default_rng(seed * 7919 + len(fn.__name__))))


main()
