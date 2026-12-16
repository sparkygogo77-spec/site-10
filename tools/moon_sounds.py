"""The moon flight's three loops: wind thinning out, the ring's hum, a calm breath in a helmet-quiet head.

blender -b --factory-startup --python tools/moon_sounds.py      (Blender's own sound writer makes the ogg files)
"""
import os
import aud, numpy as np

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src/main/resources/assets/lanternring/sounds')
RATE = 44100


def band(seconds, low, high, seed, tilt=0.0):
    """Looping noise between two pitches: made in the frequency domain, so the end meets the start."""
    n = int(seconds * RATE)
    r = np.random.default_rng(seed)
    f = np.fft.rfftfreq(n, 1 / RATE)
    shape = 1 / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4) * np.maximum(f, 20) ** tilt
    s = np.fft.irfft(shape * np.exp(2j * np.pi * r.random(len(f))), n)
    return s / np.abs(s).max()


def write(name, s, peak):
    s = (s / np.abs(s).max() * peak).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(np.ascontiguousarray(s), RATE).write(os.path.join(OUT, name + '.ogg'), RATE, aud.CHANNELS_MONO, aud.FORMAT_S16,
                                                      aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000)


t = np.arange(8 * RATE) / RATE
gust = 0.72 + 0.16 * np.sin(2 * np.pi * t * 2 / 8) + 0.12 * np.sin(2 * np.pi * t * 5 / 8 + 1.3)
write('space_wind', (band(8, 120, 620, 1, -0.5) + 0.35 * band(8, 700, 2600, 2, -0.4) * gust) * gust, 0.8)

hum = np.zeros_like(t)
for f, a, beat in ((55, 1, 0.25), (82.5, 0.55, 0.375), (110, 0.5, 0.5), (165, 0.22, 0.25), (220, 0.12, 0.625), (330.25, 0.05, 0.75)):
    hum += a * np.sin(2 * np.pi * f * t) * (0.8 + 0.2 * np.sin(2 * np.pi * beat * t + f))
write('space_hum', hum + 0.03 * band(8, 300, 900, 3), 0.6)

t = np.arange(int(5.5 * RATE)) / RATE
puff = lambda at, long, rise: np.where((t > at) & (t < at + long), np.sin(np.pi * np.clip((t - at) / long, 0, 1) ** rise) ** 1.6, 0)
breath = puff(0.2, 1.7, 0.8) * band(5.5, 500, 1900, 4, -0.3) * 0.55 + puff(2.35, 2.2, 0.55) * band(5.5, 250, 1100, 5, -0.5)
write('space_breath', breath + 0.004 * band(5.5, 100, 400, 6), 0.55)
print('moon sounds written')
