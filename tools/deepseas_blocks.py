"""Draws the textures and writes the models, items, loot and tags of the Deep seas blocks (worldgen/WorldBlocks.java)."""
import json, math, random
from pathlib import Path
from PIL import Image

RES = Path(__file__).resolve().parent.parent / 'src/main/resources'
ASSETS, DATA = RES / 'assets/lanternring', RES / 'data'
hexc = lambda h, a=255: (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)


def save(name, im):
    im.save(ASSETS / f'textures/block/{name}.png')


def grain(name, shades, seed, clump=0.0):
    r, im = random.Random(seed), Image.new('RGBA', (16, 16))
    px = [[r.choice(shades) for _ in range(16)] for _ in range(16)]
    for y in range(16):
        for x in range(16):
            if r.random() < clump: px[y][x] = px[y][(x + 1) % 16]
            im.putpixel((x, y), hexc(px[y][x]))
    return im


sand = grain('black_sand', ['#2a2930', '#2f2e36', '#35343c', '#2c2b33', '#26252c', '#3d3c45'], 3, 0.35)
r = random.Random(8)
for _ in range(7): sand.putpixel((r.randrange(16), r.randrange(16)), hexc(r.choice(['#5a5866', '#4a6a5c', '#1c1b21'])))
save('black_sand', sand)

# Crystal: broad slanted facets with bright edges.
c, im = ['#2aa765', '#2fb36d', '#36bd76', '#2dae69', '#3fc982'], Image.new('RGBA', (16, 16))
for y in range(16):
    for x in range(16):
        band = (x * 2 + y) % 16
        shade = c[0] if band < 3 else c[3] if band < 7 else c[1] if band < 11 else c[2]
        if band in (0, 7): shade = '#52d793'
        if (x - y * 2) % 32 == 5: shade = '#7ee9b1'
        im.putpixel((x, y), hexc(shade, 205))
save('lantern_crystal', im)

rock = ['#1f1c20', '#262227', '#2d282d', '#353035', '#1a171b']
side = grain('vent', rock, 21, 0.45)
for x, y0, n in ((3, 4, 6), (4, 9, 4), (10, 2, 5), (11, 6, 6), (12, 12, 3), (7, 11, 4)):
    for i in range(n): side.putpixel((x, (y0 + i) % 16), hexc(['#ff8a2a', '#d9481c', '#8a2413'][min(i, 2)]))
save('vent_rock_side', side)
top = grain('vent', rock, 22, 0.45)
for y in range(16):
    for x in range(16):
        d = math.hypot(x - 7.5, y - 7.5) + r.random() * 1.2
        if d < 5.6: top.putpixel((x, y), hexc('#ffd27a' if d < 2 else '#ff9a38' if d < 3.6 else '#d9481c' if d < 4.8 else '#7a2012'))
save('vent_rock_top', top)


def sprite(name, paint):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    def dot(x, y, h):
        if 0 <= x < 16 and 0 <= y < 16: im.putpixel((int(x), int(y)), hexc(h))
    paint(dot, random.Random(name))
    save(name, im)


def heather(dot, r):
    for x0, lean, tall in ((2, -1, 8), (5, 0, 11), (8, 0, 13), (11, 1, 10), (13, 1, 7), (7, -1, 8), (10, 0, 9)):
        for h in range(tall):
            x, y = x0 + round(lean * h / 6), 15 - h
            if h < tall * 0.4: dot(x, y, r.choice(['#4d5b2c', '#5d6b35', '#3f4a26']))
            else:
                dot(x, y, r.choice(['#8d4a9c', '#a65bb5', '#7a3d88']))
                if r.random() < 0.6: dot(x + r.choice((-1, 1)), y, r.choice(['#c07fcf', '#b26cc2', '#93509f', '#d9a3e2']))


def bud(dot, r):
    for x0, lean, tall, wide in ((7, 0, 11, 3), (3, -1, 7, 2), (11, 1, 8, 2), (9, 0, 5, 2)):
        for h in range(tall):
            for k in range(max(1, wide - (1 if h > tall - 3 else 0) - (1 if h == tall - 1 else 0))):
                dot(x0 + k + round(lean * h / 4), 15 - h, ['#7df2b0', '#38cf7a', '#1f9e5a'][min(k, 2)])


def worms(dot, r):
    for x, tall in ((1, 8), (3, 12), (5, 9), (7, 14), (9, 10), (11, 13), (13, 8), (14, 11)):
        for h in range(tall): dot(x, 15 - h, r.choice(['#d8d2c4', '#c9c1b0', '#e6e1d6']) if h % 4 else '#a69d8a')
        for dx, dy, col in ((0, 0, '#e0302c'), (0, 1, '#ff5a48'), (-1, 0, '#b51f22'), (1, 0, '#b51f22'), (0, -1, '#8f171c')): dot(x + dx, 15 - tall - dy, col)


def polyp(dot, r):
    for x0, lean, tall in ((3, -1, 5), (8, 0, 9), (12, 1, 6), (6, 0, 4)):
        for h in range(tall): dot(x0 + round(lean * h / 4), 15 - h, r.choice(['#1d5f74', '#24758c', '#17495c']))
        tx, ty = x0 + round(lean * tall / 4), 15 - tall
        for dx, dy, col in ((0, 0, '#e8fffb'), (-1, 0, '#6ff5e4'), (1, 0, '#6ff5e4'), (0, -1, '#9dfcee'), (-1, -1, '#34cfc9'), (1, -1, '#34cfc9'),
                            (-1, 1, '#2aa9b5'), (1, 1, '#2aa9b5'), (0, -2, '#34cfc9')): dot(tx + dx, ty + dy, col)


for n, f in (('heather', heather), ('crystal_bud', bud), ('tube_worms', worms), ('glow_polyp', polyp)): sprite(n, f)


def out(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent='\t') + '\n', encoding='utf-8', newline='\n')


NAMES = {'black_sand': 'Black Sand', 'lantern_crystal': 'Lantern Crystal', 'vent_rock': 'Vent Rock', 'heather': 'Heather',
         'crystal_bud': 'Crystal Bud', 'tube_worms': 'Tube Worms', 'glow_polyp': 'Glow Polyp'}
t = 'lanternring:block/'
cube = lambda tex, glow, up=None: {'parent': 'minecraft:block/block', 'textures': {**tex}, 'elements': [{
    'from': [0, 0, 0], 'to': [16, 16, 16], 'light_emission': glow,
    'faces': {f: {'texture': '#end' if f == 'up' and up else '#all', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}]}
glass = {'sprite': t + 'lantern_crystal', 'force_translucent': True}


def cross(name, glow):
    face = {'uv': [0, 0, 16, 16], 'texture': '#cross'}
    el = lambda a, b, faces, deg: {'from': a, 'to': b, 'shade': False, 'light_emission': glow,
                                   'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 45, 'rescale': True}, 'faces': {k: face for k in faces}}
    return {'ambientocclusion': False, 'textures': {'cross': t + name, 'particle': t + name},
            'elements': [el([0.8, 0, 8], [15.2, 16, 8], ('north', 'south'), 45), el([8, 0, 0.8], [8, 16, 15.2], ('west', 'east'), 45)]}


MODELS = {'black_sand': {'parent': 'minecraft:block/cube_all', 'textures': {'all': t + 'black_sand'}},
          'lantern_crystal': cube({'all': glass, 'particle': t + 'lantern_crystal'}, 7),
          'vent_rock': cube({'all': t + 'vent_rock_side', 'end': t + 'vent_rock_top', 'particle': t + 'vent_rock_side'}, 6, True),
          'heather': cross('heather', 0), 'crystal_bud': cross('crystal_bud', 8), 'tube_worms': cross('tube_worms', 3), 'glow_polyp': cross('glow_polyp', 12)}
lang_file = ASSETS / 'lang/en_us.json'
lang = json.loads(lang_file.read_text(encoding='utf-8'))
add = {}
for n, title in NAMES.items():
    flat = n in ('heather', 'crystal_bud', 'tube_worms', 'glow_polyp')
    out(ASSETS / f'models/block/{n}.json', MODELS[n])
    if n == 'black_sand':   # four turns, so the beach shows no tile
        out(ASSETS / f'blockstates/{n}.json', {'variants': {'': [{'model': t + n, **({'y': y} if y else {})} for y in (0, 90, 180, 270)]}})
    else:
        out(ASSETS / f'blockstates/{n}.json', {'variants': {'': {'model': t + n}}})
    if flat: out(ASSETS / f'models/item/{n}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': t + n}})
    out(ASSETS / f'items/{n}.json', {'model': {'type': 'minecraft:model', 'model': f'lanternring:{"item" if flat else "block"}/{n}'}})
    out(DATA / f'lanternring/loot_table/blocks/{n}.json', {'type': 'minecraft:block', 'pools': [{
        'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
        'entries': [{'type': 'minecraft:item', 'name': f'lanternring:{n}'}]}]})
    add[f'block.lanternring.{n}'] = title
for b, title in {'kelp_cathedral': 'Kelp Cathedral', 'twilight_sea': 'Twilight Sea', 'abyssal_plain': 'Abyssal Plain', 'vent_trench': 'Vent Trench',
                 'mammoth_steppe': 'Mammoth Steppe', 'redwood_giants': 'Redwood Giants', 'basalt_coast': 'Basalt Coast', 'glow_marsh': 'Glow Marsh',
                 'shard_fields': 'Shard Fields'}.items(): add[f'biome.lanternring.{b}'] = title
add['generator.lanternring.vanilla_seas'] = 'Vanilla seas (no Lantern Ring land)'
raw = lang_file.read_text(encoding='utf-8')
new = {k: v for k, v in add.items() if k not in lang}
if new:
    body = raw.rstrip()[:-1].rstrip()
    lang_file.write_text(body + ',\n' + ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v)}' for k, v in new.items()) + '\n}\n', encoding='utf-8', newline='\n')
    json.loads(lang_file.read_text(encoding='utf-8'))
tags = DATA / 'minecraft/tags/block'
pick = json.loads((tags / 'mineable/pickaxe.json').read_text())
pick['values'] += [x for x in ('lanternring:lantern_crystal', 'lanternring:vent_rock') if x not in pick['values']]
(tags / 'mineable/pickaxe.json').write_text(json.dumps(pick), encoding='utf-8')
out(tags / 'mineable/shovel.json', {'values': ['lanternring:black_sand']})
out(tags / 'sand.json', {'values': ['lanternring:black_sand']})
