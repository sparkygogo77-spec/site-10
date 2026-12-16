"""TOOLKIT: chainsaw, fuel can, axe and falling-tree sounds, made here from noise and sums, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/toolkit_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
      add  -- --only axe_chop  to remake one family.
Out:  src/main/resources/assets/lanternring/sounds/toolkit/*.ogg, mono 44.1 kHz

The engine is a two-stroke: one exhaust pop per turn of the crank (a pulse train at the firing rate), each pop rung
through the muffler's resonances, with rasp (noise that opens and closes with every pop), a breath of intake, metal
clatter, and a soft clip. Loops (idle, rev, cut_wood) are built whole: a whole number of firings, a wobble with a whole
number of periods, every filter circular, so the last sample runs straight into the first.
"""
import os
import sys

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "sounds", "toolkit")


# ---------------------------------------------------------------- helpers (as in gun_sounds.py)

def secs(s):
    return np.arange(int(round(s * SR))) / SR


def band(x, lo, hi, soft=0.35):
    """Keeps lo..hi Hz with soft shoulders (in octaves). Circular, so a loop stays a loop."""
    f = np.fft.rfftfreq(len(x), 1 / SR)
    f[0] = 1
    up = np.clip((np.log2(f / lo) / soft + 1) / 2, 0, 1) if lo > 0 else 1
    dn = np.clip((np.log2(hi / f) / soft + 1) / 2, 0, 1)
    return np.fft.irfft(np.fft.rfft(x) * up * dn, len(x))


def put(into, what, at, gain=1.0):
    i = int(at * SR)
    n = min(len(what), len(into) - i)
    if n > 0 and i >= 0:
        into[i:i + n] += what[:n] * gain


def put_wrap(into, what, at, gain=1.0):
    """put() that wraps round the end: for loops."""
    i = int(at * SR) % len(into)
    idx = (i + np.arange(len(what))) % len(into)
    np.add.at(into, idx, what * gain)


def unit(x):
    return x / (np.max(np.abs(x)) + 1e-9)


def noise(r, s, lo, hi, tau, rise=0.0002):
    t = secs(s)
    return unit(band(r.standard_normal(len(t)), lo, hi)) * np.exp(-t / tau) * np.minimum(1, t / rise)


def thump(s, f0, f1, tau, rise=0.0006):
    """The low punch: a tone that drops from f0 to f1 as it dies."""
    t = secs(s)
    f = f1 + (f0 - f1) * np.exp(-t / (tau * 0.45))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / tau) * np.minimum(1, t / rise)


def metal(r, s, tones, tau, click=0.7):
    """A hard part: a click and the part ringing."""
    t = secs(s)
    out = noise(r, s, 2500, 12000, 0.0014) * click
    for i, f in enumerate(tones):
        out += np.sin(2 * np.pi * f * (1 + r.uniform(-0.02, 0.02)) * t + r.uniform(0, 6)) * np.exp(-t / (tau / (1 + 0.5 * i))) / (1.4 + i)
    return unit(out)


def modes(r, s, freqs, taus, gains, rise=0.0004):
    """A struck body: a handful of damped resonances."""
    t = secs(s)
    out = np.zeros(len(t))
    for f, tau, g in zip(freqs, taus, gains):
        out += g * np.sin(2 * np.pi * f * t + r.uniform(0, 6)) * np.exp(-t / tau)
    return out * np.minimum(1, t / rise)


def crackle(r, s, count, spread, lo, hi, short=(0.0005, 0.003), wrap=False):
    """Fibres giving way: `count` tiny broadband clicks scattered over `spread` seconds."""
    x = np.zeros(int(s * SR))
    for _ in range(count):
        tau = r.uniform(*short)
        c = noise(r, tau * 8, lo, hi, tau, 0.00005)
        (put_wrap if wrap else put)(x, c, r.uniform(0, spread), r.uniform(0.2, 1.0) ** 1.6)
    return x


def chirp(s, f0, f1, tau, rise=0.002):
    t = secs(s)
    f = f0 + (f1 - f0) * np.minimum(1, t / max(s * 0.6, 1e-3))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / tau) * np.minimum(1, t / rise)


def conv(x, ir, circular=False):
    n = len(x)
    if circular:
        h = np.zeros(n)
        m = min(len(ir), n)
        h[:m] = ir[:m]
        return np.fft.irfft(np.fft.rfft(x) * np.fft.rfft(h), n)
    N = 1 << int(np.ceil(np.log2(n + len(ir))))
    return np.fft.irfft(np.fft.rfft(x, N) * np.fft.rfft(ir, N), N)[:n]


def fade(x, s=0.02):
    n = int(s * SR)
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


def fadein(x, s=0.004):
    n = int(s * SR)
    x = x.copy()
    x[:n] *= np.linspace(0, 1, n)
    return x


def clip(x, drive):
    return np.tanh(unit(x) * drive) / np.tanh(drive)


def hash_(s):
    h = 17
    for ch in s:
        h = h * 31 + ord(ch) & 0x7FFFFFFF
    return h


# ---------------------------------------------------------------- the two-stroke

IDLE = dict(res=[(78, 0.016, 1.0), (210, 0.009, 0.6), (520, 0.005, 0.45), (1250, 0.0025, 0.3), (2600, 0.0012, 0.2)],
            pop=0.5, rasp_band=(1500, 6000), rasp_tau=0.003, body=1.0, rasp=0.22, breath=0.28, mech=0.06, drive=1.8)
LOAD = dict(res=[(118, 0.008, 0.9), (360, 0.005, 0.6), (900, 0.0035, 0.5), (1900, 0.002, 0.35), (3200, 0.001, 0.2)],
            pop=0.7, rasp_band=(1600, 7000), rasp_tau=0.0028, body=1.0, rasp=0.38, breath=0.25, mech=0.08, drive=3.0)
REV = dict(res=[(160, 0.006, 0.7), (480, 0.004, 0.6), (1100, 0.003, 0.55), (2300, 0.002, 0.42), (3600, 0.001, 0.3)],
           pop=0.8, rasp_band=(1800, 8000), rasp_tau=0.0025, body=1.0, rasp=0.48, breath=0.2, mech=0.09, drive=2.6)


def engine_ir(r, v):
    t = secs(0.05)
    ir = np.zeros(len(t))
    for f, tau, g in v["res"]:
        ir += g * np.sin(2 * np.pi * f * (1 + r.uniform(-0.03, 0.03)) * t + r.uniform(0, 0.6)) * np.exp(-t / tau)
    ir += v["pop"] * unit(band(r.standard_normal(len(t)), 300, 9000)) * np.exp(-t / 0.0007)
    return ir * np.minimum(1, t / 0.0003)


def firings(ph):
    k = np.floor(ph + 1e-9).astype(np.int64)
    idx = np.nonzero(np.diff(k) > 0)[0] + 1
    if abs(ph[0] - round(ph[0])) < 1e-9:
        idx = np.r_[0, idx]
    return idx


def engine(r, ph, amp, gains, v, loop=False):
    """ph: crank turns so far, per sample; amp: level per sample; gains: one per firing (misfires = 0)."""
    n = len(ph)
    idx = firings(ph)
    imp = np.zeros(n)
    imp[idx] = gains[:len(idx)] * amp[idx]
    body = conv(imp, engine_ir(r, v), loop)
    env = conv(np.abs(imp), np.exp(-secs(0.015) / v["rasp_tau"]), loop)
    rasp = band(r.standard_normal(n), *v["rasp_band"]) * env
    benv = conv(np.abs(imp), np.exp(-secs(0.03) / 0.007), loop)
    breath = band(r.standard_normal(n), 250, 1400) * benv
    mech = band(r.standard_normal(n), 3500, 12000) * (0.35 * amp + 0.65 * env / (env.max() + 1e-9))
    # A dry metal tick half a turn after each pop: the piston and the bearings.
    tick = np.zeros(n)
    half = idx + 0
    if len(idx) > 1:
        half = (idx[:-1] + idx[1:]) // 2
    tick[half] = amp[half] * r.uniform(0.5, 1.0, len(half))
    mech += 0.5 * unit(conv(tick, unit(band(r.standard_normal(200), 3000, 9000)) * np.exp(-secs(200 / SR) / 0.0006), loop))
    x = unit(body) * v["body"] + unit(rasp) * v["rasp"] + unit(breath) * v["breath"] + unit(mech) * v["mech"]
    return clip(x, v["drive"])


def loop_phase(T, f0, wobbles):
    """Turns of the crank for a loop of T s: f0*T whole turns plus wobbles (cycles, periods per loop) that come back."""
    t = np.arange(int(round(T * SR))) / SR
    ph = f0 * t
    for a, m, p in wobbles:
        ph += a * (np.sin(2 * np.pi * m * t / T + p) - np.sin(p))
    return ph


def lumpy(r, n, spread, weak_p=0.0, weak=0.35, miss_p=0.0):
    g = np.exp(r.normal(0, spread, n))
    g[r.random(n) < weak_p] *= weak
    g[r.random(n) < miss_p] = 0
    return g


def chain_noise(r, n, fc, loop=True):
    """The chain running round the bar: drive-link whine at fc, hiss and rattle."""
    t = np.arange(n) / SR
    tone = sum(np.sin(2 * np.pi * fc * h * t + r.uniform(0, 6)) / h for h in (1, 2, 3))
    hiss = band(r.standard_normal(n), fc * 0.8, fc * 2.6)
    rattle = band(r.standard_normal(n), 5000, 13000)
    return unit(tone) * 0.25 + unit(hiss) * 0.6 + unit(rattle) * 0.25


# ---------------------------------------------------------------- the chainsaw

def chainsaw_idle():
    r = np.random.default_rng(101)
    T, f0 = 2.0, 48.0
    ph = loop_phase(T, f0, [(0.6, 2, 0.4), (0.25, 5, 1.7)])
    n = len(ph)
    g = lumpy(r, int(f0 * T) + 2, 0.22, weak_p=0.12)
    x = engine(r, ph, np.ones(n), g, IDLE, loop=True)
    # The clutch drum and the loose chain shiver on the idle.
    x += 0.05 * unit(band(r.standard_normal(n), 2500, 9000)) * (1 + 0.5 * np.sin(2 * np.pi * 48 * np.arange(n) / SR))
    return unit(band(x, 30, 16000)) * 0.78


def chainsaw_rev():
    r = np.random.default_rng(202)
    T, f0 = 2.0, 160.0
    ph = loop_phase(T, f0, [(0.8, 3, 0.2), (0.3, 7, 2.0)])
    n = len(ph)
    g = lumpy(r, int(f0 * T) + 2, 0.08)
    x = engine(r, ph, np.ones(n), g, REV, loop=True)
    x = x + 0.22 * chain_noise(r, n, 2080.0)
    x = clip(x, 1.6)
    return unit(band(x, 35, 17000)) * 0.85


def chainsaw_cut_wood():
    r = np.random.default_rng(303)
    T, f0 = 1.5, 124.0
    ph = loop_phase(T, f0, [(3.0, 2, 0.0), (0.9, 5, 1.1)])
    n = len(ph)
    t = np.arange(n) / SR
    rate = np.gradient(ph) * SR
    load = np.clip((130 - rate) / 30, 0, 1)  # the slower it turns, the harder it's working
    g = lumpy(r, int(f0 * T) + 2, 0.12)
    x = engine(r, ph, 0.85 + 0.3 * load, g, LOAD, loop=True)
    x = x + 0.14 * chain_noise(r, n, 1612.0)
    # Chips: a dense spray of tiny cracks, thicker when the engine bogs.
    chips = crackle(r, T, 1100, T, 1200, 9000, (0.0003, 0.002), wrap=True)
    chips *= 0.55 + 0.45 * np.sin(2 * np.pi * 2 * t / T) ** 2
    grind = band(r.standard_normal(n), 160, 800) * (0.6 + 0.4 * np.cos(2 * np.pi * f0 * t))
    x = x + 0.35 * unit(chips) + 0.18 * unit(grind)
    return unit(band(clip(x, 1.4), 35, 17000)) * 0.85


def chainsaw_cut_flesh(k):
    r = np.random.default_rng(404 + k * 17)
    s = 0.8
    t = secs(s)
    n = len(t)
    f = 150 - 38 * np.exp(-((t - 0.32 - 0.05 * k) / 0.16) ** 2) + 6 * np.sin(2 * np.pi * 9 * t)
    ph = np.cumsum(f) / SR
    g = lumpy(r, int(ph[-1]) + 4, 0.14)
    x = engine(r, ph, np.ones(n), g, LOAD) * 0.7
    x += 0.12 * chain_noise(r, n, 1800.0)
    # Wet: thick low noise that gurgles, bubbles popping, and the odd bone tick.
    wet = band(r.standard_normal(n), 140, 1300)
    gurgle = np.abs(band(r.standard_normal(n), 6, 40))
    wet *= unit(gurgle) ** 0.6
    for _ in range(18 + 4 * k):
        put(wet, chirp(0.05, r.uniform(180, 320), r.uniform(450, 900), r.uniform(0.01, 0.025)) * 6, r.uniform(0.02, 0.7), r.uniform(0.3, 1.0))
    bone = crackle(r, s, 10 + 4 * k, 0.6, 900, 4500, (0.0008, 0.003))
    x = x + 0.55 * unit(wet) + 0.22 * unit(bone)
    x = band(clip(x, 1.8), 40, 15000)
    x *= np.minimum(1, t / 0.015) * np.where(t > s - 0.12, np.clip((s - t) / 0.12, 0, 1), 1)
    return unit(x) * 0.88


def pull(r, s, coughs, with_retract=True):
    """The recoil yank: cord zip, the pawls ratcheting, the piston coming over compression, maybe a cough."""
    t = secs(s)
    x = np.zeros(len(t))
    L = r.uniform(0.27, 0.33)
    # Cord zipping out of the housing: band noise in a bell, a coarse rope texture.
    bell = np.sin(np.pi * np.clip(t / L, 0, 1)) ** 1.5
    rope = 1 + 0.5 * np.sin(2 * np.pi * np.cumsum(70 + 160 * np.clip(t / L, 0, 1)) / SR)
    x += 0.45 * unit(band(r.standard_normal(len(t)), 900, 5000)) * bell * rope
    # Pawls: clicks closing up then easing off.
    at = 0.015
    while at < L:
        step = 0.022 - 0.012 * np.sin(np.pi * at / L)
        put(x, metal(r, 0.02, (3100, 4700, 6900), 0.003, 0.9), at, 0.32 * r.uniform(0.7, 1.0))
        at += step * r.uniform(0.9, 1.1)
    # Compression thumps as the crank comes round, quickening.
    for i, c in enumerate(np.cumsum([0.06, 0.085, 0.065, 0.055, 0.05])):
        if c < L + 0.02:
            put(x, thump(0.12, 130, 55, 0.03), c * r.uniform(0.95, 1.05), 0.9 - 0.08 * i)
            put(x, noise(r, 0.05, 200, 1200, 0.012), c, 0.25)
    ir = engine_ir(r, IDLE)
    for c in coughs:
        pop = conv(np.r_[1.0, np.zeros(int(0.08 * SR))], ir)
        put(x, unit(pop) * 1.2, c)
        put(x, noise(r, 0.12, 1200, 6000, 0.02), c, 0.3)
    if with_retract:
        tr = secs(0.2)
        put(x, unit(band(r.standard_normal(len(tr)), 1800, 6500)) * np.exp(-tr / 0.06) * np.minimum(1, tr / 0.01), L + 0.03, 0.22)
        put(x, metal(r, 0.04, (2600, 4100), 0.006), L + 0.2, 0.25)
    return x, L


def chainsaw_pull(k):
    r = np.random.default_rng(505 + k * 31)
    coughs = [(), (0.33,), (0.3, 0.38)][k]
    x, _ = pull(r, 0.62, coughs)
    return fade(unit(band(clip(x, 1.4), 40, 16000)) * 0.85, 0.04)


def chainsaw_start():
    r = np.random.default_rng(606)
    s = 1.3
    t = secs(s)
    n = len(t)
    x, L = pull(r, s, (), with_retract=False)
    c0 = L - 0.02  # catches at the end of the pull
    # Firing rate: a stuttering catch, a flare up, then it settles to idle.
    f = np.where(t < c0, 0.0, 0.0)
    a = t - c0
    f = np.where(t >= c0, 28 + 92 * np.clip(a / 0.22, 0, 1) ** 1.3, 0)
    f = np.where(a > 0.22, 48 + 72 * np.exp(-(a - 0.22) / 0.2), f)
    f = f + np.where(t >= c0, 3 * np.sin(2 * np.pi * 3.2 * t), 0)
    ph = np.cumsum(f) / SR
    nf = int(ph[-1]) + 4
    g = lumpy(r, nf, 0.2, weak_p=0.1)
    g[:6] *= np.array([1.4, 0, 1.0, 0, 0.8, 1.0])  # first coughs, two misses
    amp = np.clip(a / 0.04, 0, 1) * (t >= c0)
    w = np.clip((f - 55) / 50, 0, 1)
    e_idle = engine(r, ph, amp, g, IDLE)
    e_load = engine(np.random.default_rng(607), ph, amp, g, LOAD)
    eng = e_idle * (1 - w) + e_load * w
    eng *= 0.85 + 0.35 * w
    x = 0.8 * unit(x) * (t < c0 + 0.1) + eng
    return fade(unit(band(x, 30, 16000)) * 0.85, 0.03)


def chainsaw_stop():
    r = np.random.default_rng(707)
    s = 1.2
    t = secs(s)
    end = 0.85
    f = np.where(t < end, 50 * np.clip(1 - t / end, 0, 1) ** 0.6 + 2, 0)
    ph = np.cumsum(f) / SR
    nf = int(ph[-1]) + 4
    g = lumpy(r, nf, 0.25, weak_p=0.2)
    g *= np.linspace(1, 0.25, nf)
    g[-4:] *= np.array([0.0, 0.8, 0.0, 0.5])
    amp = np.clip(1 - t / (end + 0.05), 0, 1) ** 0.5
    x = engine(r, ph, amp, g, IDLE)
    # The crank rocks back against compression and stops; the clutch drum gives a last rattle.
    put(x, thump(0.25, 95, 40, 0.05), end + 0.02, 0.55)
    put(x, metal(r, 0.12, (1900, 3100, 4700), 0.02, 0.5), end + 0.05, 0.12)
    put(x, crackle(r, 0.2, 8, 0.12, 2500, 8000), end + 0.03, 0.15)
    return fade(unit(band(x, 30, 16000)) * 0.82, 0.08)


def chainsaw_sputter():
    r = np.random.default_rng(808)
    s = 1.5
    t = secs(s)
    die = 1.18
    f = 95 - 40 * np.clip(t / die, 0, 1) + 14 * np.sin(2 * np.pi * 2.3 * t) * (t < die)
    f = np.where(t < die, f, np.maximum(0, 55 * (1 - (t - die) / 0.25)))
    ph = np.cumsum(f) / SR
    nf = int(ph[-1]) + 4
    p = np.clip(np.linspace(0.05, 0.85, nf), 0, 1)
    g = lumpy(r, nf, 0.3)
    g[r.random(nf) < p] = 0  # running lean: more and more turns don't fire
    tf = t[firings(ph)]
    for at in (0.45, 0.74, 0.98, 1.12):  # coughs: the last rich gulps
        i = np.searchsorted(tf, at)
        if i < nf:
            g[i] = 2.2
    g[np.searchsorted(tf, die):] = 0
    amp = np.ones(len(t))
    x = engine(r, ph, amp, g, LOAD)
    put(x, thump(0.25, 90, 40, 0.06), die + 0.18, 0.4)
    coast = unit(band(r.standard_normal(len(t)), 1500, 7000)) * np.clip(1 - np.abs(t - die - 0.05) / 0.2, 0, 1)
    x = x + 0.06 * coast
    return fade(unit(band(x, 30, 16000)) * 0.85, 0.06)


def fuel_pour():
    r = np.random.default_rng(909)
    s = 1.2
    t = secs(s)
    n = len(t)
    env = np.minimum(1, t / 0.08) * np.clip((s - t) / 0.18, 0, 1)
    flutter = 0.65 + 0.35 * unit(band(r.standard_normal(n), 3, 25))
    stream = unit(band(r.standard_normal(n), 400, 2800)) * flutter * env
    x = 0.35 * stream
    at = 0.08
    while at < s - 0.2:
        g = r.uniform(0.6, 1.0)
        put(x, chirp(0.09, r.uniform(150, 200), r.uniform(420, 560), 0.035, 0.004), at, 0.9 * g)
        put(x, thump(0.08, 160, 110, 0.02, 0.003), at, 0.45 * g)
        put(x, noise(r, 0.05, 300, 1500, 0.015, 0.003), at + 0.01, 0.2 * g)
        at += r.uniform(0.12, 0.19)
    slosh = unit(band(r.standard_normal(n), 70, 300)) * (0.5 + 0.5 * np.sin(2 * np.pi * 2.6 * t)) * env
    x += 0.15 * slosh
    for _ in range(3):
        put(x, chirp(0.04, 900, 1500, 0.01), r.uniform(s - 0.16, s - 0.05), 0.15)
    return fade(unit(band(x, 50, 14000)) * 0.8, 0.03)


# ---------------------------------------------------------------- the axe

def whoosh(r, s, humps, low=1.0):
    """A heavy thing cutting air: bands that swell as it passes, a flutter off the blade."""
    t = secs(s)
    n = len(t)
    x = np.zeros(n)
    for c, w, g in humps:
        for (lo, hi), k, d in (((110, 420), 1.0 * low, 0.010), ((330, 1100), 0.75, 0.0), ((900, 3200), 0.3, -0.006)):
            e = np.exp(-((t - c - d) / (w * (1.0 if lo < 300 else 0.8))) ** 2)
            x += g * k * unit(band(r.standard_normal(n), lo, hi)) * e
    flutter = 1 + 0.35 * np.sin(2 * np.pi * r.uniform(24, 34) * t + r.uniform(0, 6))
    return x * flutter


def axe_whoosh(k):
    r = np.random.default_rng(1000 + k * 13)
    s = 0.35
    c = 0.17 + r.uniform(-0.02, 0.02)
    x = whoosh(r, s, [(c, 0.055 + 0.008 * k, 1.0)], low=1.1 + 0.15 * k)
    return fade(fadein(unit(band(x, 60, 9000)) * 0.75), 0.03)


def axe_spin():
    r = np.random.default_rng(1100)
    x = whoosh(r, 0.25, [(0.07, 0.03, 1.0), (0.175, 0.032, 0.6)], low=0.8)
    return fade(fadein(unit(band(x, 80, 10000)) * 0.7), 0.02)


def wood_hit(r, s, deep=1.0, crack=1.0, ring=0.15):
    x = np.zeros(int(s * SR))
    v = lambda a: 1 + r.uniform(-a, a)
    put(x, noise(r, 0.02, 1000, 12000, 0.0025, 0.00005), 0, 0.6)
    put(x, thump(s, 190 * v(0.08) * deep ** -0.3, 82 * v(0.08), 0.05 * v(0.1)), 0.0006, 1.0)
    put(x, thump(s, 340 * v(0.08), 180 * v(0.08), 0.03), 0.0006, 0.4)
    put(x, modes(r, s, np.array([420, 690, 1080, 1550]) * v(0.1), (0.05, 0.035, 0.022, 0.015), (0.5, 0.4, 0.3, 0.2)), 0.001, 0.6)
    put(x, crackle(r, 0.12, int(8 + 8 * crack), 0.06 * crack + 0.01, 1500, 8000), 0.003, 0.6 * crack)
    if ring:
        put(x, metal(r, 0.12, np.array([2900, 4300, 6100]) * v(0.05), 0.012, 0.2), 0.0006, ring)
    return x


def axe_chop(k):
    r = np.random.default_rng(1200 + k * 7)
    x = wood_hit(r, 0.4, deep=1.0 + 0.1 * k, crack=[1.0, 1.4, 0.8, 1.2][k])
    return fade(unit(band(clip(x, 1.6), 40, 16000)) * 0.9, 0.04)


def axe_bite(k):
    r = np.random.default_rng(1300 + k * 11)
    s = 0.4
    t = secs(s)
    x = np.zeros(len(t))
    put(x, noise(r, 0.012, 600, 9000, 0.003, 0.0001), 0, 0.5)  # the slap
    put(x, thump(s, 150 * r.uniform(0.9, 1.1), 62, 0.06), 0.001, 1.0)
    sq = unit(band(r.standard_normal(len(t)), 200, 1400)) * np.exp(-t / 0.07) * np.minimum(1, t / 0.004)
    sq *= 0.6 + 0.4 * unit(np.abs(band(r.standard_normal(len(t)), 10, 60)))
    x += 0.55 * sq
    for _ in range(3 + k):
        put(x, chirp(0.05, r.uniform(250, 350), r.uniform(600, 950), 0.02) * 0.6, r.uniform(0.01, 0.16), r.uniform(0.4, 0.9))
    put(x, crackle(r, 0.1, 4 + 3 * k, 0.03, 1200, 5000, (0.0008, 0.003)), 0.004, 0.4)
    return fade(unit(band(clip(x, 1.7), 40, 14000)) * 0.88, 0.05)


def axe_pull(k):
    r = np.random.default_rng(1400 + k * 19)
    s = 0.4
    t = secs(s)
    rel = 0.29 + 0.03 * k
    # Stick-slip: the blade grabs and lets go in the wood fibres, faster and faster, rung through wood squeaks.
    rate = 170 + 260 * np.clip(t / rel, 0, 1) ** 1.4 + 30 * np.sin(2 * np.pi * 7 * t)
    ph = np.cumsum(rate * (1 + 0.15 * band(r.standard_normal(len(t)), 5, 60) / 0.05)) / SR
    imp = np.zeros(len(t))
    idx = firings(ph)
    imp[idx] = r.uniform(0.4, 1.0, len(idx))
    imp *= (t < rel) * np.clip(t / 0.08, 0, 1)
    ir = modes(r, 0.03, np.array([880, 1340, 2100, 3050]) * r.uniform(0.9, 1.1), (0.006, 0.004, 0.003, 0.002), (1, 0.7, 0.45, 0.3))
    x = conv(imp, ir)
    x += 0.15 * unit(band(r.standard_normal(len(t)), 600, 3000)) * np.clip(t / rel, 0, 1) * (t < rel)
    put(x, thump(0.1, 300, 140, 0.02), rel, 0.8)
    put(x, noise(r, 0.03, 1500, 9000, 0.004), rel, 0.5)
    put(x, metal(r, 0.1, (1650, 2750, 4400), 0.04, 0.2), rel + 0.003, 0.3)
    return fade(unit(band(clip(x, 1.4), 80, 14000)) * 0.8, 0.03)


def axe_stick():
    r = np.random.default_rng(1500)
    s = 0.6
    t = secs(s)
    x = wood_hit(r, s, deep=1.2, crack=0.8, ring=0.0)
    twang = modes(r, s, (172, 455, 980, 1620), (0.33, 0.21, 0.11, 0.06), (1.0, 0.6, 0.35, 0.2), 0.003)
    twang *= 1 + 0.65 * np.sin(2 * np.pi * 14 * t + 1.0)  # the handle quivering
    put(x, twang, 0.004, 0.45)
    return fade(unit(band(clip(x, 1.5), 40, 15000)) * 0.9, 0.06)


def axe_clank():
    r = np.random.default_rng(1600)
    s = 0.4
    x = np.zeros(int(s * SR))
    for at, g, sh in ((0.0, 1.0, 1.0), (0.155, 0.45, 1.06), (0.255, 0.2, 1.1)):
        put(x, metal(r, s - at, np.array([1850, 2930, 4410, 6350]) * sh, 0.09, 0.9), at, g)
        put(x, noise(r, 0.04, 2000, 9000, 0.008), at, 0.5 * g)  # stone grit
        put(x, thump(0.1, 230, 120, 0.02), at, 0.4 * g)
    return fade(unit(band(clip(x, 1.3), 60, 16000)) * 0.85, 0.04)


# ---------------------------------------------------------------- the tree

def tree_creak():
    r = np.random.default_rng(1700)
    s = 1.6
    t = secs(s)
    n = len(t)
    split = 1.24
    # The trunk groans: slow stick-slip, its rate wandering up as the hinge wood fails.
    rate = 28 + 70 * np.clip(t / split, 0, 1) ** 1.5 + 18 * unit(band(r.standard_normal(n), 1, 6))
    ph = np.cumsum(np.maximum(rate, 8)) / SR
    imp = np.zeros(n)
    idx = firings(ph)
    imp[idx] = r.uniform(0.3, 1.0, len(idx))
    ir = modes(r, 0.08, (112, 190, 330, 520, 870), (0.03, 0.025, 0.018, 0.012, 0.008), (1, 0.8, 0.6, 0.4, 0.25))
    groan = conv(imp, ir) * np.clip(t / 0.5, 0, 1) * np.where(t < split, 1, np.exp(-(t - split) / 0.1))
    x = 0.7 * unit(groan)
    # Fibres popping: few, then many.
    for _ in range(70):
        at = split * (1 - r.random() ** 2.2)
        put(x, crackle(r, 0.02, 3, 0.01, 900, 6000), at, 0.25 * r.uniform(0.3, 1.0))
    put(x, crackle(r, 0.2, 40, 0.13, 900, 8000, (0.0006, 0.004)), split, 0.9)
    put(x, thump(0.4, 150, 60, 0.08), split + 0.01, 0.8)
    put(x, modes(r, 0.4, (240, 410, 690), (0.1, 0.07, 0.05), (1, 0.6, 0.4)), split + 0.01, 0.5)
    return fade(unit(band(clip(x, 1.4), 40, 14000)) * 0.88, 0.08)


def tree_crash():
    r = np.random.default_rng(1800)
    s = 2.2
    t = secs(s)
    n = len(t)
    hit = 0.45
    x = np.zeros(n)
    # The crown sweeping down through the air.
    rush = np.clip(t / hit, 0, 1) ** 2 * (t < hit + 0.05)
    x += 0.35 * unit(band(r.standard_normal(n), 1500, 8000)) * rush
    x += 0.3 * unit(band(r.standard_normal(n), 200, 900)) * rush
    # The trunk hits: a deep boom, the ground answering.
    put(x, thump(1.2, 70, 32, 0.25, 0.002), hit, 1.0)
    put(x, thump(0.5, 140, 60, 0.08), hit, 0.5)
    put(x, noise(r, 1.0, 30, 400, 0.3, 0.002), hit, 0.8)
    put(x, thump(0.6, 85, 40, 0.1), hit + 0.32, 0.35)  # one bounce
    put(x, thump(0.4, 90, 45, 0.07), hit + 0.56, 0.15)
    # Branches snapping.
    for _ in range(16):
        at = hit - 0.04 + r.random() ** 1.6 * 0.9
        put(x, crackle(r, 0.03, int(r.integers(3, 9)), 0.015, 1200, 8000), at, r.uniform(0.25, 0.8))
        put(x, modes(r, 0.08, np.array([600, 950, 1400]) * r.uniform(0.8, 1.3), (0.02, 0.015, 0.01), (1, 0.6, 0.4)), at, r.uniform(0.1, 0.3))
    # Leaves thrashing and settling.
    grains = np.abs(band(r.standard_normal(n), 20, 120)) ** 1.5
    leaves = unit(band(r.standard_normal(n), 2000, 9000)) * unit(grains)
    leaves *= np.where(t < hit, 0, np.exp(-(t - hit) / 0.55)) * np.minimum(1, np.maximum(t - hit, 0) / 0.02)
    x += 0.55 * leaves
    return fade(unit(band(clip(x, 1.6), 25, 15000)) * 0.92, 0.15)


def tree_thud():
    r = np.random.default_rng(1900)
    s = 0.5
    x = np.zeros(int(s * SR))
    put(x, thump(s, 95, 45, 0.09, 0.002), 0, 1.0)
    put(x, thump(0.3, 220, 110, 0.03), 0, 0.4)
    put(x, noise(r, s, 40, 500, 0.08, 0.002), 0, 0.6)
    put(x, modes(r, 0.3, (380, 640, 990), (0.05, 0.035, 0.02), (1, 0.6, 0.3)), 0.001, 0.35)
    put(x, crackle(r, 0.08, 6, 0.04, 1500, 7000), 0.002, 0.3)
    return fade(unit(band(clip(x, 1.5), 30, 12000)) * 0.9, 0.05)


# ---------------------------------------------------------------- writing

def write(name, x, kbps, loop=False):
    path = os.path.join(OUT, name + ".ogg")
    if os.path.exists(path):
        os.remove(path)
    sound = aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR)
    sound.write(path, SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, kbps * 1000, 4096)
    back = aud.Sound(path).data()
    size = os.path.getsize(path)
    rms = float(np.sqrt(np.mean(x ** 2)))
    f = np.fft.rfftfreq(len(x), 1 / SR)
    p = np.abs(np.fft.rfft(x)) ** 2
    seam = (" seam step %.3f, larger than %.0f%% of its own steps" % (abs(x[-1] - x[0]), 100 * float(np.mean(np.abs(np.diff(x)) < abs(x[-1] - x[0]))))) if loop else ""
    print("TOOLKIT %-22s %5.2f s %6.1f KB  peak %.2f rms %.3f  middle %5.0f Hz  read back %d x %d%s" % (
        name, len(x) / SR, size / 1024, np.max(np.abs(x)), rms, float(np.sum(f * p) / np.sum(p)), back.shape[0], back.shape[1], seam))
    return size


SOUNDS = [
    ("chainsaw_pull", 3, chainsaw_pull, False), ("chainsaw_start", 0, chainsaw_start, False),
    ("chainsaw_idle", 0, chainsaw_idle, True), ("chainsaw_rev", 0, chainsaw_rev, True),
    ("chainsaw_cut_wood", 0, chainsaw_cut_wood, True), ("chainsaw_cut_flesh", 2, chainsaw_cut_flesh, False),
    ("chainsaw_stop", 0, chainsaw_stop, False), ("chainsaw_sputter", 0, chainsaw_sputter, False),
    ("fuel_pour", 0, fuel_pour, False),
    ("axe_whoosh", 3, axe_whoosh, False), ("axe_chop", 4, axe_chop, False), ("axe_bite", 3, axe_bite, False),
    ("axe_pull", 2, axe_pull, False), ("axe_spin", 0, axe_spin, False), ("axe_stick", 0, axe_stick, False),
    ("axe_clank", 0, axe_clank, False),
    ("tree_creak", 0, tree_creak, False), ("tree_crash", 0, tree_crash, False), ("tree_thud", 0, tree_thud, False),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    only = sys.argv[sys.argv.index("--only") + 1] if "--only" in sys.argv else None
    total = 0
    for name, variants, fn, loop in SOUNDS:
        if only and name != only:
            continue
        kbps = 112 if loop else 96
        if variants:
            for k in range(variants):
                total += write("%s_%d" % (name, k + 1), fn(k), kbps)
        else:
            total += write(name, fn(), kbps, loop)
    print("TOOLKIT total %.1f KB" % (total / 1024))


main()
