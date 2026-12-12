"""Draws the map DeepSeasTest writes: python tools/deepseas_map.py <deepseas_map.tsv> <out.png>. Prints each biome's share."""
import sys
from collections import Counter
from PIL import Image

lines = open(sys.argv[1], encoding='utf-8').read().split('\n')
n, step, half = map(int, lines[0].split('\t'))
rows = [l.split('\t') for l in lines[1:] if l]
COLORS = {'kelp_cathedral': '#2f9c6a', 'twilight_sea': '#2b5fae', 'abyssal_plain': '#1a2f6b', 'vent_trench': '#7a1f1f', 'mammoth_steppe': '#d9b44a',
          'redwood_giants': '#8c3f22', 'basalt_coast': '#2a2a30', 'glow_marsh': '#1fd0b0', 'shard_fields': '#5cff8a'}
rgb = lambda h: tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
im = Image.new('RGB', (n * 2 + 4, n))
for i, (f, top, deep) in enumerate(rows):
    f, x, z = int(f), i % n, i // n
    if f < 62:
        u = max(0, (f + 50) / 112)
        h = (int(10 + 60 * u), int(20 + 150 * u), int(60 + 170 * u))
    else:
        u = min(1, (f - 62) / 90)
        h = (int(90 + 150 * u), int(140 + 100 * u), int(70 + 170 * u))
    b = rgb(COLORS[deep]) if deep in COLORS else tuple(int(c * 0.35 + 110) for c in h)
    im.putpixel((x, z), h)
    im.putpixel((n + 4 + x, z), b)
im.resize((im.width * 2, im.height * 2), 0).save(sys.argv[2])
floors = [int(r[0]) for r in rows]
sea = [f for f in floors if f < 60]
print('sea', round(len(sea) / len(floors), 2), 'lowest', min(floors), 'under 0:', round(sum(f < 0 for f in sea) / len(sea), 2),
      'under -30:', round(sum(f < -30 for f in sea) / len(sea), 3))
print({k: round(100 * v / len(rows), 1) for k, v in Counter(r[2] for r in rows).most_common(45)})
