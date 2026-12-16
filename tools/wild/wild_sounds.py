"""WILDPOWERS: every sound of the rail spike rifle, the chain harpoon, the meteor drop and the gravity well, made here from
sums and noise, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/wild/wild_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
Out:  src/main/resources/assets/lanternring/sounds/wild/*.ogg, mono 44.1 kHz
"""
import os

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "lanternring", "sounds", "wild")
R = np.random.default_rng(1216)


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


def noise(s, lo, hi):
    return unit(band(R.standard_normal(len(secs(s))), lo, hi))


def env(t, a, d):
    return np.minimum(1, t / max(a, 1e-4)) * np.exp(-np.maximum(0, t - a) / d)


def sweep(t, f0, f1):
    f = f0 * (f1 / f0) ** (t / t[-1])
    return np.sin(2 * np.pi * np.cumsum(f) / SR)


def clip(x, k=1.5):
    return np.tanh(x * k) / np.tanh(k)


def fade(x, s=0.02):
    n = min(len(x), int(s * SR))
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n)
    return x


def mix(*parts):
    n = max(len(p) for p in parts)
    out = np.zeros(n)
    for p in parts:
        out[:len(p)] += p
    return out


def place(x, at, total):
    out = np.zeros(int(total * SR))
    i = int(at * SR)
    n = min(len(x), len(out) - i)
    out[i:i + n] = x[:n]
    return out


# ---------------------------------------------------------------- rail spike rifle

def rail_charge():
    t = secs(1.0)
    whine = sweep(t, 180, 2400) * (0.3 + 0.7 * t)
    buzz = np.sign(sweep(t, 60, 120)) * 0.25 * t
    crackle = noise(1.0, 2000, 9000) * (R.random(len(t)) < 0.02 + 0.05 * t) * 0.8
    return fade(unit(mix(whine, buzz, crackle)) * 0.8)


def rail_ready():
    t = secs(0.35)
    return fade(unit(np.sin(2 * np.pi * 2600 * t) + 0.5 * np.sin(2 * np.pi * 3900 * t)) * env(t, 0.003, 0.09) * 0.7)


def rail_fire():
    t = secs(1.6)
    crack = noise(1.6, 300, 14000) * env(t, 0.0005, 0.025)
    snap = sweep(t, 4000, 300) * env(t, 0.0005, 0.05)
    thump = np.sin(2 * np.pi * 52 * t) * env(t, 0.002, 0.18)
    zing = sweep(t, 3200, 900) * env(t, 0.01, 0.35) * 0.35
    tail = noise(1.6, 80, 1200) * env(t, 0.01, 0.5) * 0.4
    return fade(unit(clip(mix(crack * 1.2, snap, thump * 1.3, zing, tail), 2.0)) * 0.95)


def rail_fizzle():
    t = secs(0.5)
    return fade(unit(sweep(t, 1400, 160) * env(t, 0.005, 0.15) + noise(0.5, 2000, 8000) * env(t, 0.001, 0.08) * 0.5) * 0.6)


def rail_hit_flesh():
    t = secs(0.45)
    thud = np.sin(2 * np.pi * 90 * t) * env(t, 0.001, 0.07)
    wet = noise(0.45, 200, 2500) * env(t, 0.002, 0.12)
    return fade(unit(clip(mix(thud * 1.2, wet), 1.6)) * 0.9)


def rail_hit_block():
    t = secs(0.9)
    clang = sum(np.sin(2 * np.pi * f * t) * a for f, a in ((820, 1), (1370, 0.6), (2210, 0.4), (3170, 0.25))) * env(t, 0.0005, 0.22)
    chips = noise(0.9, 1500, 9000) * env(t, 0.0005, 0.06)
    return fade(unit(mix(clang, chips * 1.2)) * 0.9)


def rail_sizzle():
    t = secs(1.0)
    hiss = noise(1.0, 3000, 12000) * (0.6 + 0.4 * np.sin(2 * np.pi * 3 * t))
    pops = noise(1.0, 500, 4000) * (R.random(len(t)) < 0.002)
    return fade(unit(mix(hiss * 0.5, pops)) * 0.5, 0.2)


# ---------------------------------------------------------------- chain harpoon

def harpoon_fire():
    t = secs(0.9)
    pneu = noise(0.9, 400, 6000) * env(t, 0.001, 0.05)
    thunk = np.sin(2 * np.pi * 110 * t) * env(t, 0.001, 0.08)
    rattle = noise(0.9, 2500, 9000) * (np.sin(2 * np.pi * 38 * t) > 0.6) * env(t, 0.02, 0.4) * 0.6
    return fade(unit(mix(pneu, thunk * 1.2, rattle)) * 0.9)


def harpoon_hook():
    t = secs(0.5)
    stab = noise(0.5, 150, 3000) * env(t, 0.001, 0.06)
    tug = np.sin(2 * np.pi * 75 * t) * env(t, 0.003, 0.1)
    clink = sum(np.sin(2 * np.pi * f * t) for f in (2400, 3550)) * env(t, 0.06, 0.08) * 0.25
    return fade(unit(mix(stab, tug, clink)) * 0.9)


def harpoon_clang():
    t = secs(0.7)
    ring = sum(np.sin(2 * np.pi * f * t) * a for f, a in ((1180, 1), (1940, 0.5), (2870, 0.3))) * env(t, 0.0005, 0.18)
    return fade(unit(mix(ring, noise(0.7, 2000, 8000) * env(t, 0.0005, 0.03))) * 0.85)


def chain_reel():
    t = secs(0.25)
    clicks = np.zeros(len(t))
    for k in range(5):
        i = int((0.02 + k * 0.045) * SR)
        c = noise(0.03, 2500, 9000) * env(secs(0.03), 0.0003, 0.006)
        clicks[i:i + len(c)] += c[:len(clicks) - i]
    gear = np.sin(2 * np.pi * 240 * t) * 0.15
    return fade(unit(mix(clicks, gear)) * 0.7)


def chain_snap():
    t = secs(0.6)
    return fade(unit(noise(0.6, 1500, 10000) * env(t, 0.0005, 0.05) + sweep(t, 2600, 700) * env(t, 0.001, 0.1) * 0.5) * 0.8)


def chain_whoosh():
    t = secs(0.6)
    w = noise(0.6, 300, 3000) * np.sin(np.pi * t / t[-1]) ** 2
    jingle = noise(0.6, 3000, 9000) * (np.sin(2 * np.pi * 22 * t) > 0.7) * np.sin(np.pi * t / t[-1]) * 0.4
    return fade(unit(mix(w, jingle)) * 0.75)


def flail_hit():
    t = secs(0.6)
    body = np.sin(2 * np.pi * 70 * t) * env(t, 0.001, 0.12)
    smack = noise(0.6, 200, 5000) * env(t, 0.0005, 0.05)
    chain = noise(0.6, 3000, 9000) * env(t, 0.01, 0.12) * 0.4
    return fade(unit(clip(mix(body * 1.4, smack, chain), 1.8)) * 0.95)


# ---------------------------------------------------------------- meteor drop

def meteor_dive():
    t = secs(2.5)
    roar = noise(2.5, 60, 2500) * np.minimum(1, t / 0.6)
    whistle = sweep(t, 600, 1800) * 0.2 * np.minimum(1, t / 1.0)
    crackle = noise(2.5, 1500, 7000) * (R.random(len(t)) < 0.03) * 0.6
    return fade(unit(mix(roar, whistle, crackle)) * 0.85, 0.3)


def meteor_impact():
    t = secs(3.0)
    boom = np.sin(2 * np.pi * 38 * t + 6 * np.exp(-t * 8)) * env(t, 0.002, 0.6)
    blast = noise(3.0, 40, 6000) * env(t, 0.0005, 0.12)
    debris = noise(3.0, 800, 6000) * env(t, 0.05, 0.9) * (R.random(len(t)) < 0.05) * 1.5
    rubble = noise(3.0, 60, 900) * env(t, 0.02, 1.1) * 0.6
    return fade(unit(clip(mix(boom * 1.6, blast * 1.4, debris, rubble), 2.4)) * 0.97, 0.3)


def meteor_rumble():
    t = secs(3.5)
    rum = noise(3.5, 25, 180) * env(t, 0.2, 1.4)
    return fade(unit(rum) * 0.8, 0.5)


# ---------------------------------------------------------------- gravity well

def well_arm():
    t = secs(1.0)
    rise = sweep(t, 90, 900) * env(t, 0.05, 0.5)
    chime = sum(np.sin(2 * np.pi * f * t) for f in (660, 990, 1320)) * env(t, 0.01, 0.4) * 0.3
    return fade(unit(mix(rise, chime)) * 0.85)


def well_hum():
    t = secs(1.0)
    hum = np.sin(2 * np.pi * 55 * t) + 0.6 * np.sin(2 * np.pi * 110.7 * t) + 0.3 * np.sin(2 * np.pi * 221 * t)
    wob = 0.7 + 0.3 * np.sin(2 * np.pi * 4 * t)
    suck = noise(1.0, 200, 2000) * 0.3 * (1 - t)
    return fade(unit(mix(hum * wob, suck)) * 0.8, 0.1)


def well_burst():
    t = secs(2.0)
    inhale = sweep(t, 200, 60) * env(t, 0.01, 0.05) * 0.5
    bang = noise(2.0, 50, 8000) * env(t, 0.0005, 0.15)
    sub = np.sin(2 * np.pi * 45 * t) * env(t, 0.002, 0.5)
    shimmer = sweep(t, 3000, 800) * env(t, 0.01, 0.6) * 0.3
    return fade(unit(clip(mix(inhale, bang * 1.3, sub * 1.4, shimmer), 2.0)) * 0.97, 0.2)


SOUNDS = [rail_charge, rail_ready, rail_fire, rail_fizzle, rail_hit_flesh, rail_hit_block, rail_sizzle, harpoon_fire, harpoon_hook,
          harpoon_clang, chain_reel, chain_snap, chain_whoosh, flail_hit, meteor_dive, meteor_impact, meteor_rumble, well_arm, well_hum,
          well_burst]


def main():
    os.makedirs(OUT, exist_ok=True)
    total = 0
    for fn in SOUNDS:
        x = fn()
        path = os.path.join(OUT, fn.__name__ + ".ogg")
        if os.path.exists(path):
            os.remove(path)
        aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR).write(path, SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG,
                                                                         aud.CODEC_VORBIS, 96000, 4096)
        total += os.path.getsize(path)
        print("WILD %-16s %4.2f s %6.1f KB" % (fn.__name__, len(x) / SR, os.path.getsize(path) / 1024))
    print("WILD total %.1f KB" % (total / 1024))


main()
