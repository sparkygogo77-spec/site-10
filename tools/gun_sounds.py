"""BULLETWOUND: every gun sound in the mod, made here from noise and sums, no recordings.

Run:  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python tools/gun_sounds.py
      (Blender brings numpy and aud, which writes ogg vorbis; nothing is drawn or played)
Out:  src/main/resources/assets/lanternring/sounds/gun/*.ogg, mono

A shot is two sounds: the crack (what the gun does, close and dry) and a tail (what the place answers). GunSounds picks
the tail by how open it is round the shooter.
"""
import os
import sys

import aud
import numpy as np

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "sounds", "gun")


def secs(s):
    return np.arange(int(s * SR)) / SR


def band(x, lo, hi, soft=0.35):
    """Keeps lo..hi Hz with soft shoulders (in octaves)."""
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


def blast(ms):
    """The pressure wave of a muzzle: straight up, down past nothing, back (a Friedlander wave)."""
    t = secs(0.05)
    k = ms / 1000
    return (1 - t / k) * np.exp(-t / k) * np.minimum(1, t / 0.00005)


def thump(s, f0, f1, tau):
    """The low punch: a tone that drops from f0 to f1 as it dies."""
    t = secs(s)
    f = f1 + (f0 - f1) * np.exp(-t / (tau * 0.45))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / tau) * np.minimum(1, t / 0.0006)


def metal(r, s, tones, tau):
    """A small hard part: a click and the part ringing."""
    t = secs(s)
    out = noise(r, s, 2500, 12000, 0.0014) * 0.7
    for i, f in enumerate(tones):
        out += np.sin(2 * np.pi * f * (1 + r.uniform(-0.02, 0.02)) * t + r.uniform(0, 6)) * np.exp(-t / (tau / (1 + 0.5 * i))) / (1.4 + i)
    return unit(out)


def fade(x, s=0.02):
    n = int(s * SR)
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


CRACKS = {
    # blast ms, crack (gain, top Hz, tau), body (gain, lo, hi, tau), thump (gain, from, to, tau), action (gain, at s), drive, length
    "pistol": dict(ms=0.42, crack=(1.0, 15000, 0.0045), body=(0.95, 280, 4200, 0.026), thump=(0.48, 210, 62, 0.040), action=(0.10, 0.034), drive=2.3, s=0.34),
    "boom": dict(ms=0.70, crack=(0.95, 12500, 0.0060), body=(1.15, 180, 3400, 0.040), thump=(0.50, 170, 44, 0.070), action=(0.09, 0.046), drive=2.9, s=0.46),
    "rifle": dict(ms=0.36, crack=(1.15, 17000, 0.0050), body=(1.05, 340, 5600, 0.030), thump=(0.46, 190, 58, 0.044), action=(0.12, 0.027), drive=2.8, s=0.36),
    "sniper": dict(ms=0.85, crack=(1.20, 16000, 0.0080), body=(1.30, 150, 3900, 0.055), thump=(0.50, 150, 38, 0.095), action=(0.0, 0.0), drive=3.4, s=0.60),
    "silenced": dict(ms=0.0, crack=(0.10, 5200, 0.0030), body=(0.85, 500, 3000, 0.020), thump=(0.42, 170, 80, 0.026), action=(0.34, 0.021), drive=1.2, s=0.26),
    "silenced_heavy": dict(ms=0.0, crack=(0.20, 6500, 0.0045), body=(1.05, 260, 2500, 0.036), thump=(0.42, 135, 46, 0.056), action=(0.06, 0.030), drive=1.5, s=0.38),
    # 🧪 GUNLAB: the magnum: a long, deep blast out of a short gap, no slide; the cylinder's click after it.
    "magnum": dict(ms=0.95, crack=(1.05, 11500, 0.0070), body=(1.30, 140, 3000, 0.060), thump=(0.62, 150, 36, 0.090), action=(0.07, 0.060), drive=3.3, s=0.62),
}
LEVEL = {"pistol": 0.92, "boom": 0.97, "rifle": 0.95, "sniper": 0.98, "silenced": 0.55, "silenced_heavy": 0.68, "magnum": 0.99}


def crack(name, take):
    c = CRACKS[name]
    r = np.random.default_rng(abs(hash_(name)) + take * 977)
    v = lambda a: 1 + r.uniform(-a, a)
    x = np.zeros(int(c["s"] * SR))
    if c["ms"]:
        put(x, unit(band(np.pad(blast(c["ms"] * v(0.1)), (0, 2000)), 30, 17000)), 0.0006, 1.1)
    g, top, tau = c["crack"]
    put(x, noise(r, 0.06, 1400, top, tau * v(0.12)), 0.0005, g)
    g, lo, hi, tau = c["body"]
    # A suppressed gun breathes out: its body swells in over a few ms instead of slapping.
    put(x, noise(r, c["s"] - 0.01, lo, hi * v(0.08), tau * v(0.1), 0.0004 if c["ms"] else 0.0028), 0.0008, g)
    g, f0, f1, tau = c["thump"]
    put(x, thump(c["s"] - 0.01, f0 * v(0.05), f1 * v(0.05), tau * v(0.06)), 0.0005, g)
    # The ground and the shooter throw it straight back, a hair later.
    dry = x.copy()
    for at, gain in ((0.0042, 0.30), (0.0095, 0.20), (0.0171, 0.13)):
        put(x, band(dry, 60, 5200), at * v(0.12), gain)
    x = np.tanh(x * c["drive"]) / np.tanh(c["drive"])
    g, at = c["action"]
    if g:
        put(x, metal(r, 0.05, (2350, 3900, 5600), 0.0075), at * v(0.08), g)
        put(x, metal(r, 0.05, (1750, 3100, 4700), 0.0090), at * 1.9 * v(0.06), g * 0.8)
    return fade(unit(band(x, 28, 18000))) * LEVEL[name]


def hash_(s):
    h = 17
    for ch in s:
        h = h * 31 + ord(ch) & 0x7FFFFFFF
    return h


BANDS = ((40, 110), (110, 240), (240, 520), (520, 1100), (1100, 2300), (2300, 4800), (4800, 9500))


def answer(r, s, t60, gains, slaps, slap_hi, build=0.0):
    """What a place gives back: noise that dies band by band, over a few early slaps."""
    t = secs(s)
    out = np.zeros(len(t))
    for (lo, hi), rt, g in zip(BANDS, t60, gains):
        out += unit(band(r.standard_normal(len(t)), lo, hi, 0.5)) * np.exp(-6.9 * t / rt) * g
    if build:
        out *= 1 - 0.85 * np.exp(-t / build)
    for at, gain in slaps:
        # Each slap comes back a little more smeared and duller than the last.
        wide = 0.003 + at * 0.045
        hi = slap_hi / (1 + at * 3.2)
        hit = band(r.standard_normal(int((wide * 9 + 0.02) * SR)), 90, hi, 0.6)
        n = np.arange(len(hit)) / SR
        put(out, unit(hit) * np.exp(-n / wide) * np.minimum(1, n / (wide * 0.25)), at * r.uniform(0.96, 1.04), gain)
    return out


def tail_outdoors(take):
    r = np.random.default_rng(510 + take)
    x = answer(r, 2.9, (3.2, 2.9, 2.3, 1.6, 1.0, 0.55, 0.3), (0.50, 0.62, 0.55, 0.36, 0.17, 0.06, 0.02),
               ((0.085, 0.55), (0.19, 0.50), (0.33, 0.44), (0.52, 0.34), (0.79, 0.25), (1.13, 0.15)), 3800, 0.05)
    # It rolls: far hills answer in slow waves.
    t = secs(2.9)
    roll = 1 + 0.42 * np.sin(2 * np.pi * (2.1 + 0.6 * take) * t + r.uniform(0, 6)) * np.minimum(1, t / 0.3) + 0.22 * np.sin(2 * np.pi * 5.3 * t + 1)
    return fade(unit(x * roll), 0.5) * 0.8


def tail_room(take):
    r = np.random.default_rng(620 + take)
    slaps = tuple((0.004 + 0.0047 * i + r.uniform(0, 0.002), 0.75 * 0.84 ** i) for i in range(11))
    x = answer(r, 0.62, (0.42, 0.44, 0.46, 0.46, 0.42, 0.34, 0.26), (0.30, 0.45, 0.62, 0.70, 0.62, 0.45, 0.26), slaps, 9000)
    return fade(unit(x), 0.1) * 0.8


def tail_hall(take):
    r = np.random.default_rng(730 + take)
    slaps = ((0.022, 0.7), (0.041, 0.55), (0.067, 0.5), (0.098, 0.4), (0.15, 0.3))
    x = answer(r, 2.5, (2.6, 2.7, 2.4, 1.9, 1.3, 0.8, 0.4), (0.45, 0.66, 0.66, 0.44, 0.24, 0.10, 0.03), slaps, 4200, 0.018)
    return fade(unit(x), 0.4) * 0.8


def case(take):
    """Brass on a hard floor: a few hops, each quicker and quieter, then a roll."""
    r = np.random.default_rng(840 + take)
    x = np.zeros(int(0.62 * SR))
    at, gap, g = 0.002, r.uniform(0.11, 0.15), 1.0
    base = r.uniform(3300, 3900)
    while at < 0.55 and g > 0.05:
        t = secs(0.14)
        hit = noise(r, 0.14, 4000, 15000, 0.0011) * 0.5
        for i, m in enumerate((1.0, 1.58, 2.31, 3.07)):
            hit += np.sin(2 * np.pi * base * m * r.uniform(0.985, 1.015) * t + r.uniform(0, 6)) * np.exp(-t / (0.034 / (1 + 0.55 * i))) * (0.8, 0.65, 0.5, 0.3)[i] * r.uniform(0.6, 1)
        put(x, hit, at, g)
        at += gap
        gap *= r.uniform(0.56, 0.7)
        g *= r.uniform(0.5, 0.66)
        if gap < 0.012:
            break
    return fade(unit(x), 0.05) * 0.7


def water():
    """A shot heard through water: the thump and a dull push, no crack."""
    r = np.random.default_rng(950)
    x = np.zeros(int(0.7 * SR))
    put(x, thump(0.68, 120, 40, 0.12), 0, 1)
    put(x, noise(r, 0.68, 60, 420, 0.10, 0.004), 0, 0.7)
    for i in range(16):
        # The bubbles after it.
        t = secs(0.03)
        f = r.uniform(380, 900)
        put(x, np.sin(2 * np.pi * (f * t + f * 3 * t * t)) * np.exp(-t / 0.007), 0.06 + r.uniform(0, 0.5), r.uniform(0.03, 0.09))
    return fade(unit(band(x, 28, 1100)), 0.15) * 0.85


def write(name, x, kbps):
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
    print("GUN %-22s %5.2f s %6.1f KB  peak %.2f rms %.3f  middle of its tone %5.0f Hz  read back %d x %d peak %.2f" % (
        name, len(x) / SR, size / 1024, np.max(np.abs(x)), rms, float(np.sum(f * p) / np.sum(p)), back.shape[0], back.shape[1], float(np.max(np.abs(back)))))
    return size


def main():
    os.makedirs(OUT, exist_ok=True)
    total = 0
    # --only magnum (after Blender's own "--"): just those cracks, the rest of the files left as they are.
    only = sys.argv[sys.argv.index("--only") + 1] if "--only" in sys.argv else None
    for name in CRACKS:
        if only and name != only:
            continue
        for k in range(3):
            total += write("%s_%d" % (name, k + 1), crack(name, k), 96)
    if only:
        return
    for k in range(2):
        total += write("tail_outdoors_%d" % (k + 1), tail_outdoors(k), 56)
        total += write("tail_room_%d" % (k + 1), tail_room(k), 80)
        total += write("tail_hall_%d" % (k + 1), tail_hall(k), 56)
    for k in range(3):
        total += write("case_%d" % (k + 1), case(k), 80)
    total += write("water_1", water(), 56)
    print("GUN all together %.0f KB" % (total / 1024))


try:
    main()
except Exception:
    import traceback
    traceback.print_exc()
    sys.exit(1)
