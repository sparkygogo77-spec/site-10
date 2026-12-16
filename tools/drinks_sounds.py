"""TOOLKIT drinks: every drink and vending machine sound, made here from noise and sums, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/drinks_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
Out:  src/main/resources/assets/lanternring/sounds/drinks/*.ogg, mono

Opening: a can's crack and fizz, a crown cap's pop and the cap landing, a flask's screw cap turning, a vial's glass
stopper and shimmer, a cork's squeak and pop, a canteen's cap and chain. Drinking: three gulps. The machine: coin in and
down the chute, button beep, refuse buzz, the coil motor's whirr, the drink's clunk in the bin, the flap and push out,
and an empty bottle rattling back in.
"""
import os
import sys

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "sounds", "drinks")


def secs(s):
    return np.arange(int(s * SR)) / SR


def band(x, lo, hi, soft=0.35):
    f = np.fft.rfftfreq(len(x), 1 / SR)
    f[0] = 1
    up = np.clip((np.log2(f / lo) / soft + 1) / 2, 0, 1) if lo > 0 else 1
    dn = np.clip((np.log2(hi / f) / soft + 1) / 2, 0, 1)
    return np.fft.irfft(np.fft.rfft(x) * up * dn, len(x))


def put(into, what, at, gain=1.0):
    i = int(at * SR)
    n = min(len(what), len(into) - i)
    if n > 0:
        into[i:i + n] += what[:n] * gain


def unit(x):
    return x / (np.max(np.abs(x)) + 1e-9)


def noise(r, s, lo, hi, tau, rise=0.0002):
    t = secs(s)
    return unit(band(r.standard_normal(len(t)), lo, hi)) * np.exp(-t / tau) * np.minimum(1, t / rise)


def tone(s, f0, f1, tau, rise=0.0005):
    t = secs(s)
    f = f1 + (f0 - f1) * np.exp(-t / (tau * 0.5))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / tau) * np.minimum(1, t / rise)


def ping(r, s, base, ratios, tau, click=0.5):
    """A small hard thing struck: a click and a few partials ringing."""
    t = secs(s)
    out = noise(r, s, 2500, 14000, 0.0012) * click
    for i, m in enumerate(ratios):
        out += np.sin(2 * np.pi * base * m * r.uniform(0.99, 1.01) * t + r.uniform(0, 6)) * np.exp(-t / (tau / (1 + 0.6 * i))) / (1 + i * 0.6)
    return unit(out)


def fade(x, s=0.02):
    n = int(s * SR)
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


def fizz(r, s, level=1.0, tau=0.5):
    """Bubbles breaking: hiss with crackle in it, dying away."""
    t = secs(s)
    hiss = unit(band(r.standard_normal(len(t)), 3500, 15000)) * np.exp(-t / tau) * np.minimum(1, t / 0.01)
    crackle = np.zeros(len(t))
    for _ in range(int(220 * s)):
        at = r.uniform(0, s) ** 1.6 / s ** 0.6
        put(crackle, noise(r, 0.004, 4000, 16000, 0.0006), at, r.uniform(0.2, 1) * np.exp(-at / tau))
    return unit(hiss * 0.55 + crackle * 0.9) * level


def can(take):
    r = np.random.default_rng(10 + take)
    x = np.zeros(int(1.1 * SR))
    # The tab lifts (a tick), the score breaks (a sharp crack with a ping), the gas rushes out, then it fizzes.
    put(x, noise(r, 0.01, 1500, 6000, 0.0015), 0.0, 0.25)
    put(x, noise(r, 0.03, 900, 13000, 0.004), 0.045, 1.0)
    put(x, ping(r, 0.12, 2900, (1, 1.6, 2.7), 0.02, 0.2), 0.046, 0.35)
    put(x, noise(r, 0.25, 1800, 9000, 0.05, 0.002), 0.05, 0.75)
    put(x, fizz(r, 1.0, 0.6, 0.45), 0.08, 0.55)
    return fade(unit(band(x, 120, 17000)), 0.1) * 0.85


def cap(take):
    r = np.random.default_rng(20 + take)
    x = np.zeros(int(0.75 * SR))
    # The opener bites (scrape), the cap goes with a "pssht", and lands ringing on something hard.
    put(x, noise(r, 0.05, 800, 5000, 0.02, 0.01), 0.0, 0.3)
    put(x, noise(r, 0.015, 600, 9000, 0.003), 0.06, 1.0)
    put(x, noise(r, 0.22, 2500, 12000, 0.05, 0.003), 0.062, 0.6)
    land = 0.3 + r.uniform(-0.02, 0.02)
    for k, (dt, g) in enumerate(((0.0, 0.7), (0.07, 0.35), (0.11, 0.18), (0.13, 0.08))):
        put(x, ping(r, 0.2, 4200 + take * 150, (1, 1.47, 2.09, 2.83), 0.03, 0.6), land + dt, g)
    return fade(unit(band(x, 150, 17000)), 0.05) * 0.8


def screw(take):
    r = np.random.default_rng(30 + take)
    x = np.zeros(int(0.7 * SR))
    # Thread clicks as it turns, quicker as it frees, then the cap lifts with a soft knock and a breath out.
    at, gap = 0.0, 0.07
    for k in range(8):
        put(x, ping(r, 0.04, 2400, (1, 2.3), 0.006, 0.9), at, 0.5 + 0.06 * k)
        put(x, noise(r, 0.05, 400, 3000, 0.02, 0.005), at, 0.12)
        at += gap
        gap *= 0.86
    put(x, ping(r, 0.15, 1300, (1, 1.8, 2.9), 0.03, 0.4), at + 0.04, 0.6)
    put(x, noise(r, 0.2, 700, 4000, 0.06, 0.01), at + 0.05, 0.25)
    return fade(unit(band(x, 150, 16000)), 0.05) * 0.75


def vial(take):
    r = np.random.default_rng(40 + take)
    x = np.zeros(int(1.1 * SR))
    # Glass on glass as the stopper lifts, then a shimmer: high soft tones climbing.
    put(x, noise(r, 0.06, 2000, 9000, 0.015, 0.004), 0.0, 0.25)
    put(x, ping(r, 0.4, 3150, (1, 2.76, 5.4), 0.09, 0.3), 0.05, 0.8)
    t = secs(0.9)
    sh = np.zeros(len(t))
    for i, f in enumerate((1568, 1976, 2349, 2637, 3136)):
        env = np.exp(-((t - 0.08 - i * 0.08) / 0.12) ** 2)
        sh += np.sin(2 * np.pi * f * t + i) * env * (1 + 0.3 * np.sin(2 * np.pi * 9 * t))
    put(x, unit(sh), 0.12, 0.45)
    return fade(unit(x), 0.15) * 0.7


def cork(take):
    r = np.random.default_rng(50 + take)
    x = np.zeros(int(0.6 * SR))
    # The cork squeaks as it twists, then the pop: a hollow tone that drops, and a little air.
    t = secs(0.18)
    squeak = np.sin(2 * np.pi * np.cumsum(900 + 250 * np.sin(2 * np.pi * 23 * t) + r.normal(0, 40, len(t))) / SR) * (0.4 + 0.6 * (r.random(len(t)) > 0.5))
    put(x, band(squeak * np.minimum(1, t / 0.03), 500, 4000) * 0.3, 0.0)
    put(x, tone(0.14, 620 + take * 30, 260, 0.035, 0.0003), 0.2, 1.0)
    put(x, noise(r, 0.08, 300, 3000, 0.012), 0.2, 0.5)
    put(x, noise(r, 0.25, 1500, 7000, 0.06, 0.004), 0.205, 0.18)
    return fade(unit(band(x, 80, 15000)), 0.06) * 0.85


def canteen(take):
    r = np.random.default_rng(60 + take)
    x = np.zeros(int(0.9 * SR))
    # Two hard twists of a metal cap, a short hiss (it was sealed for space), and the cap's chain jingling.
    for k, at in enumerate((0.0, 0.12)):
        put(x, noise(r, 0.07, 1000, 6000, 0.03, 0.006), at, 0.35)
        put(x, ping(r, 0.06, 1800, (1, 2.1), 0.012, 0.7), at + 0.06, 0.5)
    put(x, noise(r, 0.35, 3000, 12000, 0.09, 0.003), 0.22, 0.45)
    for k in range(6):
        put(x, ping(r, 0.08, r.uniform(3500, 5200), (1, 1.5), 0.015, 0.7), 0.3 + k * 0.05 + r.uniform(0, 0.02), r.uniform(0.2, 0.45) * (1 - k * 0.12))
    return fade(unit(band(x, 150, 16000)), 0.08) * 0.8


def gulp(take):
    r = np.random.default_rng(70 + take)
    x = np.zeros(int(0.3 * SR))
    # A swallow: a low wet knock with a rising throat tone, and a small bubble after.
    put(x, tone(0.12, 140, 260 + take * 20, 0.05, 0.004) * 0.8, 0.0)
    put(x, noise(r, 0.12, 200, 1400, 0.03, 0.006), 0.0, 0.5)
    t = secs(0.05)
    f = r.uniform(500, 800)
    put(x, np.sin(2 * np.pi * (f * t + f * 4 * t * t)) * np.exp(-t / 0.012), 0.13, 0.35)
    return fade(unit(band(x, 70, 3000)), 0.05) * 0.7


def coin_in(take):
    r = np.random.default_rng(80 + take)
    x = np.zeros(int(0.85 * SR))
    # The coin clicks into the slot, rolls down the chute (rattles getting quicker) and drops in the box.
    put(x, ping(r, 0.15, 5200, (1, 1.39, 2.2), 0.03, 0.9), 0.0, 0.8)
    at, gap = 0.08, 0.06
    for k in range(9):
        put(x, ping(r, 0.05, r.uniform(3800, 4600), (1, 1.5), 0.008, 0.8), at, 0.25 + 0.03 * k)
        at += gap
        gap *= 0.82
    put(x, ping(r, 0.3, 2600, (1, 1.62, 2.4, 3.3), 0.06, 0.8), at + 0.06, 0.75)
    put(x, ping(r, 0.2, 2750, (1, 1.62, 2.4), 0.04, 0.6), at + 0.12, 0.3)
    return fade(unit(band(x, 300, 17000)), 0.05) * 0.75


def square(s, f, duty=0.5):
    t = secs(s)
    return np.where((t * f) % 1 < duty, 1.0, -1.0)


def beep(take):
    x = np.zeros(int(0.16 * SR))
    f = (1320, 1480, 1175)[take]
    b = band(square(0.11, f, 0.4), 200, 6000) * np.minimum(1, secs(0.11) / 0.003)
    put(x, b, 0.0)
    return fade(unit(x), 0.04) * 0.5


def refuse():
    x = np.zeros(int(0.42 * SR))
    for at in (0.0, 0.2):
        b = band(square(0.15, 220, 0.3) + 0.5 * square(0.15, 331, 0.5), 100, 3000) * np.minimum(1, secs(0.15) / 0.004)
        put(x, fade(b, 0.02), at)
    return fade(unit(x), 0.03) * 0.5


def whirr():
    r = np.random.default_rng(90)
    s = 1.3
    t = secs(s)
    # The coil motor: a hum that spins up and down, its gear teeth ticking, the coil's wire scraping.
    speed = np.clip(t / 0.15, 0, 1) * np.clip((s - t) / 0.2, 0, 1)
    f = 60 + 55 * speed
    ph = 2 * np.pi * np.cumsum(f) / SR
    hum = sum(np.sin(ph * k) / k for k in range(1, 9)) * speed
    gear = np.sin(ph * 14) * (0.5 + 0.5 * np.sin(ph * 0.5)) * speed
    scrape = band(r.standard_normal(len(t)), 1200, 5000) * speed * (0.6 + 0.4 * np.sin(2 * np.pi * 1.3 * t))
    x = unit(hum) * 0.7 + unit(gear) * 0.25 + unit(scrape) * 0.15
    return fade(unit(band(x, 50, 9000)), 0.1) * 0.7


def clunk(take):
    r = np.random.default_rng(100 + take)
    x = np.zeros(int(0.55 * SR))
    # The drink hits the metal bin: a low thump, the bin's ring, a little roll.
    put(x, tone(0.25, 180, 70, 0.06, 0.0008), 0.0, 0.9)
    put(x, noise(r, 0.1, 150, 2500, 0.02, 0.0005), 0.0, 0.6)
    put(x, ping(r, 0.4, 620 + take * 40, (1, 2.3, 3.9), 0.08, 0.3), 0.002, 0.35)
    put(x, noise(r, 0.15, 400, 2000, 0.05, 0.01), 0.12, 0.12)
    return fade(unit(band(x, 40, 9000)), 0.08) * 0.9


def thud():
    r = np.random.default_rng(110)
    x = np.zeros(int(0.45 * SR))
    # The flap swings up (plastic clack), the drink is pushed out, the flap falls back.
    put(x, noise(r, 0.05, 800, 6000, 0.008), 0.0, 0.7)
    put(x, tone(0.12, 300, 160, 0.03, 0.001), 0.0, 0.5)
    put(x, noise(r, 0.12, 500, 3000, 0.04, 0.02), 0.05, 0.25)
    put(x, noise(r, 0.05, 900, 7000, 0.006), 0.27, 0.55)
    put(x, tone(0.1, 360, 200, 0.02, 0.001), 0.27, 0.35)
    return fade(unit(band(x, 80, 12000)), 0.05) * 0.75


def deposit():
    r = np.random.default_rng(120)
    x = np.zeros(int(0.8 * SR))
    # An empty goes in the return hatch: hollow knocks down a chute and a soft landing.
    at, gap = 0.0, 0.11
    for k in range(5):
        put(x, ping(r, 0.12, r.uniform(900, 1300), (1, 2.4, 3.1), 0.025, 0.5), at, 0.7 - 0.1 * k)
        at += gap
        gap *= 0.8
    put(x, tone(0.2, 160, 80, 0.05, 0.001), at + 0.05, 0.6)
    return fade(unit(band(x, 60, 12000)), 0.06) * 0.75


def write(name, x, kbps=80):
    path = os.path.join(OUT, name + ".ogg")
    if os.path.exists(path):
        os.remove(path)
    sound = aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR)
    sound.write(path, SR, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, kbps * 1000, 4096)
    back = aud.Sound(path).data()
    size = os.path.getsize(path)
    print("DRINK %-16s %5.2f s %6.1f KB  peak %.2f  read back %d samples peak %.2f" % (name, len(x) / SR, size / 1024, np.max(np.abs(x)), back.shape[0], float(np.max(np.abs(back)))))
    return size


def main():
    os.makedirs(OUT, exist_ok=True)
    total = 0
    for k in range(2):
        total += write("open_can_%d" % (k + 1), can(k))
        total += write("open_cap_%d" % (k + 1), cap(k))
        total += write("open_screw_%d" % (k + 1), screw(k))
        total += write("open_vial_%d" % (k + 1), vial(k))
        total += write("open_cork_%d" % (k + 1), cork(k))
        total += write("open_canteen_%d" % (k + 1), canteen(k))
        total += write("clunk_%d" % (k + 1), clunk(k))
        total += write("coin_%d" % (k + 1), coin_in(k))
    for k in range(3):
        total += write("gulp_%d" % (k + 1), gulp(k), 64)
        total += write("beep_%d" % (k + 1), beep(k), 64)
    total += write("refuse", refuse(), 64)
    total += write("whirr", whirr())
    total += write("thud", thud())
    total += write("deposit", deposit())
    print("DRINK all together %.0f KB" % (total / 1024))


try:
    main()
except Exception:
    import traceback
    traceback.print_exc()
    sys.exit(1)
