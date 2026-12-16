"""BIOMETEN2 (16 Dec): the redwood's own wood. Draws the bark and the cut end, and writes the blocks' models, items, loot,
tags, recipes and names (worldgen/WorldBlocks.java registers them).

Real coast redwood bark: thick, soft and stringy; long flat-topped ridges, cinnamon to rust red, split by deep dark furrows
that run up the trunk and wander, join and part again; the ridge tops weather grey-pink. The cut end: a thin bark rim, a
pale cream band of sapwood, then deep red heartwood with fine, close rings.
Run: python tools/redwood_blocks.py   (also writes tools/redwood_preview.png: the faces 8x, and a 3x3 tiled wall)
"""
import json, math, random
from pathlib import Path
from PIL import Image

RES = Path(__file__).resolve().parent.parent / 'src/main/resources'
ASSETS, DATA = RES / 'assets/lanternring', RES / 'data'
hexc = lambda h: (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)

FURROW = ['#2e130b', '#3a1810', '#341510']
SHADOW = ['#5e2a17', '#66301b']
BASE = ['#82391f', '#8c4124', '#7a351d', '#934727', '#86401f']
LIGHT = ['#a6532f', '#b05d36', '#9e4f2c']
GREY = ['#8f6f63', '#9a7a6c', '#7f5f53']   # weathered ridge tops


def bark(seed):
    r = random.Random(seed)
    # Four furrows that wander up the trunk; every path repeats after 16 rows so the bark stacks without a seam.
    furrows = [(0, 1, 0.0), (4, 1, 2.1), (9, 0, 0.0), (12, 1, 4.0)]
    def fx(base, amp, ph, y):
        return (base + round(amp * math.sin(2 * math.pi * y / 16 + ph))) % 16
    # Long vertical fibres: each column keeps its shade for a run of rows, as stringy bark does.
    fibre = [[0] * 16 for _ in range(16)]
    for x in range(16):
        y, shade = 0, r.randrange(len(BASE))
        while y < 16:
            run = r.randint(3, 7)
            for k in range(run):
                fibre[(y + k) % 16][x] = shade
            y += run
            shade = r.randrange(len(BASE))
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        cols = sorted(fx(b, a, p, y) for b, a, p in furrows)
        for x in range(16):
            if x in cols:
                c = r.choice(FURROW)
            elif (x - 1) % 16 in cols:          # just right of a furrow: the ridge's lit face (light from the left)
                c = r.choice(LIGHT)
            elif (x + 1) % 16 in cols:          # just left of a furrow: the ridge falls away into shadow
                c = r.choice(SHADOW)
            else:
                c = BASE[fibre[y][x]]
            im.putpixel((x, y), hexc(c))
    # A short split part way up a wide ridge, and a few grey weathered flecks on ridge tops.
    for y in range(5, 9):
        im.putpixel((7, y), hexc(FURROW[1] if y in (6, 7) else SHADOW[0]))
    for x, y in ((6, 2), (6, 3), (15, 11), (15, 12), (2, 13), (10, 9), (11, 9)):
        if im.getpixel((x, y))[:3] not in [hexc(f)[:3] for f in FURROW]:
            im.putpixel((x, y), hexc(r.choice(GREY)))
    return im


def end(seed):
    r = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    cx, cy = 7.3, 8.1   # the heart sits a little off centre, as it does in a real tree
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                c = r.choice(BASE + SHADOW)
            elif edge == 1 and r.random() < 0.55:
                c = r.choice(SHADOW + FURROW[:1])
            else:
                d = math.hypot(x - cx, y - cy) + 0.35 * math.sin(math.atan2(y - cy, x - cx) * 3 + 1.0)
                if d > 6.9:
                    c = r.choice(BASE[:3] + SHADOW)                   # the bark, thick in the corners
                elif d > 5.6:
                    c = r.choice(['#d8a47c', '#e0ae86', '#cf9a72'])   # sapwood
                elif d < 0.9:
                    c = '#5e2616'                                     # pith
                else:
                    ring = (d * 1.35) % 1
                    c = r.choice(['#97402a', '#8f3b26']) if ring < 0.3 else r.choice(['#b7583a', '#bf603f', '#ad5236'])
            im.putpixel((x, y), hexc(c))
    return im


def out(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent='\t') + '\n', encoding='utf-8', newline='\n')


def main():
    side, top = bark(1611), end(1612)
    tex = ASSETS / 'textures/block'
    side.save(tex / 'redwood_log.png')
    top.save(tex / 'redwood_log_top.png')

    # Preview: both faces 8x, and the bark tiled 3x3 at 4x to show it stacks without a seam.
    pv = Image.new('RGBA', (16 * 8 * 2 + 16 * 3 * 4 + 32, 16 * 3 * 4), (20, 20, 20, 255))
    pv.paste(side.resize((128, 128), Image.NEAREST), (0, 0))
    pv.paste(top.resize((128, 128), Image.NEAREST), (136, 0))
    wall = Image.new('RGBA', (48, 48))
    for i in range(3):
        for j in range(3):
            wall.paste(side, (i * 16, j * 16))
    pv.paste(wall.resize((192, 192), Image.NEAREST), (272, 0))
    pv.save(Path(__file__).with_name('redwood_preview.png'))

    t = 'lanternring:block/'
    out(ASSETS / 'models/block/redwood_log.json', {'parent': 'minecraft:block/cube_column', 'textures': {'end': t + 'redwood_log_top', 'side': t + 'redwood_log'}})
    out(ASSETS / 'models/block/redwood_log_horizontal.json',
        {'parent': 'minecraft:block/cube_column_horizontal', 'textures': {'end': t + 'redwood_log_top', 'side': t + 'redwood_log'}})
    out(ASSETS / 'models/block/redwood_wood.json', {'parent': 'minecraft:block/cube_column', 'textures': {'end': t + 'redwood_log', 'side': t + 'redwood_log'}})
    for n, horiz in (('redwood_log', t + 'redwood_log_horizontal'), ('redwood_wood', t + 'redwood_wood')):
        out(ASSETS / f'blockstates/{n}.json', {'variants': {
            'axis=x': {'model': horiz, 'x': 90, 'y': 90}, 'axis=y': {'model': t + n}, 'axis=z': {'model': horiz, 'x': 90}}})
        out(ASSETS / f'items/{n}.json', {'model': {'type': 'minecraft:model', 'model': t + n}})
        out(DATA / f'lanternring/loot_table/blocks/{n}.json', {'type': 'minecraft:block', 'pools': [{
            'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
            'entries': [{'type': 'minecraft:item', 'name': f'lanternring:{n}'}]}]})
        out(DATA / f'lanternring/recipe/{n}_to_planks.json', {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'group': 'planks',
                                                              'ingredients': [f'lanternring:{n}'], 'result': {'id': 'minecraft:mangrove_planks', 'count': 4}})
    # The horizontal model of the wood block is the same cube turned, so it has no file of its own.
    ids = ['lanternring:redwood_log', 'lanternring:redwood_wood']
    for tag in ('block/logs', 'block/logs_that_burn', 'block/overworld_natural_logs', 'block/mineable/axe', 'item/logs', 'item/logs_that_burn'):
        f = DATA / f'minecraft/tags/{tag}.json'
        have = json.loads(f.read_text()) if f.exists() else {'values': []}
        have['values'] += [i for i in ids if i not in have['values']]
        out(f, have)

    lang_file = ASSETS / 'lang/en_us.json'
    raw = lang_file.read_text(encoding='utf-8')
    lang = json.loads(raw)
    new = {k: v for k, v in {'block.lanternring.redwood_log': 'Redwood Log', 'block.lanternring.redwood_wood': 'Redwood Bark'}.items() if k not in lang}
    if new:
        body = raw.rstrip()[:-1].rstrip()
        lang_file.write_text(body + ',\n' + ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v)}' for k, v in new.items()) + '\n}\n', encoding='utf-8', newline='\n')
        json.loads(lang_file.read_text(encoding='utf-8'))


if __name__ == '__main__':
    main()
