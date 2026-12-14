"""Deep life: makes every sound of the deep from nothing (no recordings) and saves it as .ogg.

    "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" -b --python tools/deeplife_sounds.py

Run in Blender because its audio module writes .ogg; the sounds themselves are plain numpy.
"""
import math, wave, tempfile
from pathlib import Path
import numpy as np
import aud

OUT = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/lanternring/sounds/sea'
SR = 44100
rng = np.random.default_rng(7)
tau = 2 * math.pi


def T(s): return np.arange(int(SR * s)) / SR


def low(x, hz, n=2):
    """Lets only the low part through (done on the spectrum, so no clicks)."""
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(np.fft.rfft(x) / (1 + (f / hz) ** (2 * n)), len(x))


def band(x, a, b):
    return low(x, b) - low(x, a)


def noise(s): return rng.standard_normal(int(SR * s))


def glide(f):
    """A tone whose pitch follows the list f."""
    return np.sin(tau * np.cumsum(f) / SR)


def env(t, a, d): return np.minimum(1, t / a) * np.exp(-np.maximum(0, t - a) / d)


def hall(x, s=1.6, wet=0.45):
    n = int(SR * s)
    ir = rng.standard_normal(n) * np.exp(-np.arange(n) / SR / (s / 5))
    ir = low(ir, 1800)
    m = len(x) + n
    y = np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(ir / np.sqrt((ir ** 2).sum()), m), m)
    return np.concatenate([x, np.zeros(n)]) * (1 - wet) + y * wet


def save(name, x, peak=0.8, loop=False):
    x = x / np.abs(x).max() * peak
    if not loop:
        k = int(SR * 0.02)
        x[:k] *= np.linspace(0, 1, k); x[-k * 4:] *= np.linspace(1, 0, k * 4)
    tmp = Path(tempfile.gettempdir()) / 'dl_sound.wav'
    with wave.open(str(tmp), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype('<i2').tobytes())
    OUT.mkdir(parents=True, exist_ok=True)
    aud.Sound.file(str(tmp)).write(str(OUT / f'{name}.ogg'), aud.RATE_44100, aud.CHANNELS_MONO, aud.FORMAT_S16, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000)
    print('sound', name, round(len(x) / SR, 1), 's')


# The weight of the water: two beating lows and a breath of rumble, ending where it starts.
t = T(12)
save('pressure', sum(np.sin(tau * f * t) * a for f, a in ((36, 1), (37, 0.8), (54, 0.4), (55.5, 0.3), (81, 0.12))) * (0.75 + 0.25 * np.sin(tau * t / 6)) + low(np.tile(noise(6), 2), 90) * 6, 0.7, loop=True)
t = T(3.2)
save('drop', hall(glide(np.interp(t, [0, 1.6, 3.2], [92, 40, 33])) * env(t, 0.25, 0.9) + low(noise(3.2), 140) * 3 * env(t, 0.4, 0.7)))
for k, shape in enumerate(([70, 120, 96, 150, 84], [110, 88, 92, 60, 52])):
    t = T(4.5)
    f = np.interp(t, np.linspace(0, 4.5, 5), shape) * (1 + 0.012 * np.sin(tau * 5 * t))
    save(f'far_call{k + 1}', low(hall((glide(f) + 0.4 * glide(f * 2) + 0.15 * glide(f * 3)) * np.sin(math.pi * t / 4.5) ** 1.2, 3.2, 0.8), 420), 0.6)
t = T(5)
w = sum(band(noise(5), 900 + 500 * i, 1500 + 600 * i) * np.clip(np.sin(tau * t * (1.7 + i * 0.6) + i * 2) + np.sin(tau * t * 3.1 * (i + 1)), 0, 1) for i in range(3))
save('whisper', hall(w * np.sin(math.pi * t / 5), 2.2, 0.6), 0.5)
for k in range(2):
    t = T(2.6)
    f = 130 + 60 * k + 70 * np.sin(t * (2.2 + k)) + 25 * np.sign(np.sin(tau * (11 + 4 * k) * t + 3 * np.sin(t * 3)))
    save(f'creak{k + 1}', hall(band(np.sign(glide(f)) * (0.4 + 0.6 * np.abs(np.sin(tau * 0.9 * t))) + noise(2.6) * 0.1, 160, 1100) * np.sin(math.pi * t / 2.6), 1.4, 0.4))
    t = T(0.45)
    save(f'snap{k + 1}', (band(noise(0.45), 500, 3000 - k * 800) * env(t, 0.002, 0.03) * 3 + np.sin(tau * (95 - 20 * k) * t) * env(t, 0.004, 0.1) + low(noise(0.45), 400) * 4 * env(t, 0.01, 0.06)))
t = T(2.4)
save('slam', hall(glide(np.interp(t, [0, 0.25, 2.4], [105, 44, 30])) * env(t, 0.005, 0.5) * 1.5 + low(noise(2.4), 260) * 7 * env(t, 0.004, 0.22), 1.8, 0.35))
t = T(0.7)
save('sting', band(noise(0.7), 2500, 7000) * env(t, 0.003, 0.12) * (np.sin(tau * 42 * t) > 0) + np.sin(tau * 1250 * t) * env(t, 0.004, 0.05) * 0.6)
for k in range(2):
    t = T(3.4)
    f = np.interp(t, [0, 0.8, 2.2, 3.4], [[46, 62, 50, 38], [40, 44, 66, 42]][k]) * (1 + 0.05 * np.sin(tau * 23 * t))
    save(f'megalodon{k + 1}', hall((np.tanh(3 * glide(f)) + low(noise(3.4), 160) * 5 * (0.5 + 0.5 * np.sin(tau * 19 * t))) * np.sin(math.pi * np.minimum(1, t / 3.4)) ** 0.8, 2, 0.45))
    t = T(3.8)
    f = np.interp(t, [0, 1.1, 2.4, 3.8], [[58, 96, 74, 42], [84, 60, 110, 50]][k])
    save(f'kraken{k + 1}', hall(band(np.tanh(2 * glide(f)) * (0.6 + 0.4 * np.sin(tau * 13 * t)) + 0.5 * glide(f * 1.49) + noise(3.8) * 0.35 * np.abs(np.sin(tau * 2.4 * t)), 35, 700) * np.sin(math.pi * t / 3.8), 2.2, 0.5))
    t = T(5.2)
    f = np.interp(t, np.linspace(0, 5.2, 6), [[170, 260, 220, 330, 250, 180], [240, 190, 300, 280, 360, 210]][k]) * (1 + 0.015 * np.sin(tau * 5.5 * t))
    save(f'mosasaur{k + 1}', hall((glide(f) + 0.5 * glide(f * 1.5) + 0.2 * glide(f * 0.5)) * np.sin(math.pi * t / 5.2) ** 1.3 * (0.7 + 0.3 * np.sin(tau * 1.3 * t)), 3, 0.65), 0.7)
    x = np.zeros(int(SR * 1.5))
    for i in range(7 + k * 3):
        at, c = int(SR * (0.06 + i * (0.13 - 0.04 * k) * (1 - i * 0.03))), T(0.05)
        x[at:at + len(c)] += (np.sin(tau * (620 - 30 * i) * c) + rng.standard_normal(len(c)) * 0.5) * np.exp(-c / 0.009)
    save(f'angler{k + 1}', hall(x, 0.9, 0.3))
    t = T(1.3)
    save(f'gulper{k + 1}', hall(glide(np.interp(t, [0, 0.25, 0.5, 1.3], [[210, 90, 160, 55], [150, 240, 80, 60]][k])) * env(t, 0.06, 0.35) + band(noise(1.3), 200, 900) * 2 * env(t, 0.1, 0.18), 1.2, 0.35))
    t = T(3)
    save(f'jelly{k + 1}', hall(sum(np.sin(tau * f * t + i) * env(np.maximum(0, t - i * 0.22), 0.02, 0.6) * (t > i * 0.22) for i, f in enumerate([[523, 784, 659, 1047], [440, 660, 880, 587]][k])), 2.6, 0.6), 0.55)
    x = np.zeros(int(SR * 0.9))
    for i in range(4 + 3 * k):
        at, c = int(SR * (0.03 + i * 0.11 + rng.random() * 0.04)), T(0.06)
        x[at:at + len(c)] += band(rng.standard_normal(len(c)), 900, 3800) * np.exp(-c / 0.008) * (0.5 + rng.random())
    save(f'crab{k + 1}', hall(x, 0.5, 0.2))
t = T(6)
save('vent', low(noise(6), 380) * (1 + 0.3 * np.sin(tau * t / 2)) + band(noise(6), 500, 1400) * 0.25, 0.6)
t = T(7)
f = np.interp(t, [0, 2, 4, 5.5, 7], [28, 41, 33, 52, 27])
save('stir', hall((np.tanh(2.5 * glide(f)) + 0.5 * glide(f * 2.01) + low(noise(7), 120) * 7 * np.abs(np.sin(tau * 0.6 * t))) * np.sin(math.pi * t / 7) ** 0.7, 3, 0.5), 0.9)
