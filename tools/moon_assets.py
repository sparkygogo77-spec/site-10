"""Writes everything the moon needs that is not code: python tools/moon_assets.py <minecraft-common.jar>

Textures, models, items, loot, tags, recipes and names of the moon's blocks (moon/MoonBlocks.java), and the world itself:
its dimension type, its clock with days three times as long, its three biomes.
"""
import json, random, sys, zipfile
from pathlib import Path
from PIL import Image

RES = Path(__file__).resolve().parent.parent / 'src/main/resources'
ASSETS, DATA = RES / 'assets/lanternring', RES / 'data'
JAR = zipfile.ZipFile(sys.argv[1])
vanilla = lambda p: json.loads(JAR.read(f'data/minecraft/{p}.json'))
rgb = lambda h, a=255: (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)
DAY = 3   # how many earth days a moon day lasts


def out(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent='\t') + '\n', encoding='utf-8', newline='\n')


# ---------------------------------------------------------------- textures
def grain(shades, seed, clump, n=16):
    """Pixels that clump sideways and down, wrapping at the edges so no seam shows."""
    r = random.Random(seed)
    px = [[r.choice(shades) for _ in range(n)] for _ in range(n)]
    for _ in range(2):
        for y in range(n):
            for x in range(n):
                if r.random() < clump: px[y][x] = px[(y + r.choice((0, 1))) % n][(x + r.choice((0, 1, -1))) % n]
    im = Image.new('RGBA', (n, n))
    for y in range(n):
        for x in range(n): im.putpixel((x, y), rgb(px[y][x]))
    return im


def save(name, im, folder='block'):
    p = ASSETS / f'textures/{folder}/{name}.png'
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p)


def dots(im, places, h):
    for x, y in places: im.putpixel((x % 16, y % 16), rgb(h))


dust = grain(['#a9a8a6', '#b1b0ad', '#a2a19f', '#b7b6b3', '#acaba8'], 4, 0.4)
dots(dust, [(3, 4), (4, 4), (11, 10), (12, 10), (7, 14)], '#929190')
dots(dust, [(3, 5), (11, 11), (8, 14)], '#c4c3bf')
save('moon_dust', dust)
rock = grain(['#8b8a89', '#93928f', '#848382', '#999895', '#7d7c7c'], 9, 0.55)
for x0, y0, steps in ((1, 3, 'rrdrr'), (8, 9, 'rdrrd'), (11, 1, 'drdr')):
    x, y = x0, y0
    for s in steps:
        dots(rock, [(x, y)], '#686768')
        dots(rock, [(x, y + 1)], '#a5a4a0')
        x, y = (x + 1, y) if s == 'r' else (x, y + 1)
save('moon_rock', rock)
sea = grain(['#3f3f44', '#47474c', '#39393e', '#4e4e53', '#434348'], 13, 0.5)
dots(sea, [(2, 2), (9, 4), (5, 8), (13, 11), (7, 13), (14, 6), (1, 12)], '#29292d')   # gas bubbles
dots(sea, [(2, 3), (9, 5), (5, 9), (13, 12), (7, 14)], '#5c5c62')
save('moon_sea_rock', sea)

bricks = grain(['#9b9a97', '#a3a29e', '#94938f'], 5, 0.5)
for y in range(16):
    for x in range(16):
        row = y // 4
        if y % 4 == 3 or (x + (4 if row % 2 else 0)) % 8 == 7: bricks.putpixel((x, y), rgb('#6d6c6b'))
        elif y % 4 == 0: bricks.putpixel((x, y), rgb('#b5b4b0'))
save('moon_bricks', bricks)


def ore(base, name, lumps, dark, mid, light):
    im = base.copy()
    for x, y, big in lumps:
        dots(im, [(x, y), (x + 1, y), (x, y + 1), (x + 1, y + 1)] + ([(x + 2, y + 1), (x - 1, y)] if big else []), mid)
        dots(im, [(x, y)], light)
        dots(im, [(x + 1, y + 2), (x, y + 2), (x + 2, y)], dark)
    save(name, im)


ore(rock, 'meteor_iron_ore', [(3, 2, 1), (10, 4, 0), (5, 8, 1), (12, 10, 1), (2, 12, 0), (8, 13, 0)], '#4c4038', '#b08d74', '#e4c6ab')
ore(rock, 'helium_crystal_ore', [(4, 3, 1), (11, 2, 0), (7, 8, 1), (13, 9, 0), (2, 10, 0), (9, 13, 1)], '#3a5a73', '#7fd6f2', '#e9fdff')
ice = grain(['#bfd4e2', '#cbdde8', '#b4cbdb', '#d6e5ee'], 17, 0.6)
dots(ice, [(3, 2), (4, 3), (5, 4), (11, 8), (12, 9), (6, 12), (7, 11)], '#eef7fb')
dots(ice, [(9, 3), (2, 9), (13, 13), (8, 7)], '#8ea6b6')
save('moon_ice', ice)

track = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for ox, oy in ((3, 1), (9, 8)):   # two ridged boot soles
    for y in range(7):
        for x in range(4):
            if (x in (0, 3)) and y in (0, 6): continue
            track.putpixel((ox + x, oy + y), rgb('#77767a' if y % 2 else '#8e8d90', 235))
        track.putpixel((ox + 4, oy + y), rgb('#c9c8c4', 190))
save('moon_track', track)

pole = grain(['#c9ccd2', '#b4b8c0', '#d9dce1'], 2, 0.6)
save('moon_flag_pole', pole)
cloth = grain(['#1fa35c', '#1c9654', '#23ad63'], 6, 0.7)
for y in range(16):
    for x in range(16):   # a pale moon with a bite out of it
        if (x - 8) ** 2 + (y - 8) ** 2 <= 22 and (x - 10.5) ** 2 + (y - 6.5) ** 2 > 14: cloth.putpixel((x, y), rgb('#e9f5ea'))
        elif x % 5 == 4: cloth.putpixel((x, y), rgb('#178449'))
save('moon_flag_cloth', cloth)

gem = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for y, (a, b) in enumerate([(8, 8), (7, 9), (6, 10), (6, 10), (5, 11), (5, 11), (5, 10), (4, 10), (4, 10), (4, 9), (5, 9), (5, 8), (6, 7)], 1):
    for x in range(a, b + 1):
        gem.putpixel((x, y), rgb('#33637f' if x in (a, b) else '#f2feff' if x == a + 1 and y < 9 else '#8fe2f7' if (x + y) % 5 else '#5bb9d8'))
save('helium_crystal', gem, 'item')

# ---------------------------------------------------------------- models, items, loot
t = 'lanternring:block/'
cubes = {'moon_dust': 'Moon Dust', 'moon_rock': 'Moon Rock', 'moon_sea_rock': 'Moon Sea Rock', 'moon_bricks': 'Moon Bricks',
         'meteor_iron_ore': 'Meteor Iron Ore', 'helium_crystal_ore': 'Helium Crystal Ore', 'moon_ice': 'Moon Ice'}
names = {f'block.lanternring.{k}': v for k, v in cubes.items()}
names |= {'block.lanternring.moon_flag': 'Moon Flag', 'block.lanternring.moon_track': 'Footprints', 'item.lanternring.helium_crystal': 'Helium Crystal',
          'biome.lanternring.moon_highlands': 'Moon Highlands', 'biome.lanternring.moon_sea': 'Moon Sea', 'biome.lanternring.moon_tubes': 'Lava Tubes',
          'subtitles.lanternring.space_hum': 'Ring hums', 'subtitles.lanternring.space_breath': 'Breathing', 'subtitles.lanternring.space_wind': 'Wind thins out'}
for n in cubes:
    model = {'parent': 'minecraft:block/cube_all', 'textures': {'all': t + n}}
    if n == 'helium_crystal_ore':
        model = {'parent': 'minecraft:block/block', 'textures': {'all': t + n, 'particle': t + n}, 'elements': [{
            'from': [0, 0, 0], 'to': [16, 16, 16], 'light_emission': 5,
            'faces': {f: {'texture': '#all', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}]}
    out(ASSETS / f'models/block/{n}.json', model)
    turns = [{'model': t + n, **({'y': y} if y else {})} for y in (0, 90, 180, 270)]
    out(ASSETS / f'blockstates/{n}.json', {'variants': {'': turns if n in ('moon_dust', 'moon_rock', 'moon_sea_rock') else {'model': t + n}}})
    out(ASSETS / f'items/{n}.json', {'model': {'type': 'minecraft:model', 'model': t + n}})

face = lambda tex, uv: {'texture': tex, 'uv': uv}
box = lambda a, b, tex, uv=(0, 0, 16, 16), glow=0: {'from': a, 'to': b, 'light_emission': glow,
                                                     'faces': {f: face(tex, list(uv)) for f in ('north', 'south', 'east', 'west', 'up', 'down')}}
# The cloth hangs in four stiff waves from a rod along its top: there is no wind up there.
wave = [8.2, 7.6, 8.0, 8.5]
out(ASSETS / 'models/block/moon_flag.json', {'textures': {'pole': t + 'moon_flag_pole', 'cloth': t + 'moon_flag_cloth', 'particle': t + 'moon_flag_cloth'},
    'elements': [box([7.5, 0, 7.5], [8.5, 31, 8.5], '#pole', (0, 0, 1, 16)), box([7, 30.5, 7], [9, 32, 9], '#pole', (2, 2, 4, 4)),
                 box([8.5, 29.4, 7.8], [22, 30, 8.4], '#pole', (0, 5, 13, 6)), box([5.5, 0, 5.5], [10.5, 1, 10.5], '#pole', (3, 3, 8, 8))]
                + [{'from': [8.5 + i * 3.4, 20.5, wave[i]], 'to': [8.5 + (i + 1) * 3.4, 29.4, wave[i] + 0.5], 'light_emission': 4, 'faces': {
                    'north': face('#cloth', [16 - i * 4, 3, 12 - i * 4, 13]), 'south': face('#cloth', [i * 4, 3, i * 4 + 4, 13]),
                    'east': face('#cloth', [15, 3, 16, 13]), 'west': face('#cloth', [0, 3, 1, 13]), 'up': face('#cloth', [0, 0, 4, 1]),
                    'down': face('#cloth', [0, 15, 4, 16])}} for i in range(4)],
    'display': {'gui': {'rotation': [0, 0, 0], 'translation': [-2.5, -4.5, 0], 'scale': [0.48, 0.48, 0.48]},
                'ground': {'translation': [0, 2, 0], 'scale': [0.4, 0.4, 0.4]},
                'firstperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
                'thirdperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 4, 1], 'scale': [0.6, 0.6, 0.6]}}})
out(ASSETS / 'models/block/moon_track.json', {'ambientocclusion': False, 'textures': {'all': t + 'moon_track', 'particle': t + 'moon_dust'},
    'elements': [{'from': [0, 0.2, 0], 'to': [16, 0.2, 16], 'faces': {'up': face('#all', [0, 0, 16, 16])}}]})
for n in ('moon_flag', 'moon_track'):
    out(ASSETS / f'blockstates/{n}.json', {'variants': {'': [{'model': t + n, **({'y': y} if y else {})} for y in ((0, 90, 180, 270) if n == 'moon_track' else (0,))]}})
out(ASSETS / 'items/moon_flag.json', {'model': {'type': 'minecraft:model', 'model': t + 'moon_flag'}})
for n, tex in (('moon_track', t + 'moon_track'), ('helium_crystal', 'lanternring:item/helium_crystal')):
    out(ASSETS / f'models/item/{n}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': tex}})
    out(ASSETS / f'items/{n}.json', {'model': {'type': 'minecraft:model', 'model': f'lanternring:item/{n}'}})

for n in list(cubes) + ['moon_flag']:
    out(DATA / f'lanternring/loot_table/blocks/{n}.json', {'type': 'minecraft:block', 'pools': [{
        'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
        'entries': [{'type': 'minecraft:item', 'name': f'lanternring:{n}'}]}]})


def like(block, ours, swap):
    """A vanilla ore's own loot (silk touch, fortune), with our names in it."""
    s = json.dumps(vanilla(f'loot_table/blocks/{block}'))
    for a, b in swap: s = s.replace(a, b)
    out(DATA / f'lanternring/loot_table/blocks/{ours}.json', json.loads(s))


like('iron_ore', 'meteor_iron_ore', [('minecraft:iron_ore', 'lanternring:meteor_iron_ore'), ('minecraft:blocks/', 'lanternring:blocks/')])
like('diamond_ore', 'helium_crystal_ore', [('minecraft:diamond_ore', 'lanternring:helium_crystal_ore'), ('"minecraft:diamond"', '"lanternring:helium_crystal"'),
                                           ('minecraft:blocks/', 'lanternring:blocks/')])

tags = DATA / 'minecraft/tags/block'


def tag(path, values):
    f = tags / f'{path}.json'
    d = json.loads(f.read_text(encoding='utf-8')) if f.exists() else {'values': []}
    d['values'] += [v for v in (f'lanternring:{x}' for x in values) if v not in d['values']]
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(d), encoding='utf-8', newline='\n')


tag('mineable/pickaxe', ['moon_rock', 'moon_sea_rock', 'moon_bricks', 'meteor_iron_ore', 'helium_crystal_ore', 'moon_ice'])
tag('mineable/shovel', ['moon_dust', 'moon_track'])
tag('blocks_motion_in_heightmap', list(cubes))   # or the game's own height map looks straight through the moon
tag('needs_stone_tool', ['meteor_iron_ore'])
tag('needs_iron_tool', ['helium_crystal_ore'])

rec = DATA / 'lanternring/recipe'
out(rec / 'moon_bricks.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['##', '##'],
                               'key': {'#': 'lanternring:moon_rock'}, 'result': {'id': 'lanternring:moon_bricks', 'count': 4}})
out(rec / 'moon_flag.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['/##', '/##', '/  '],
                             'key': {'#': '#minecraft:wool', '/': 'minecraft:iron_ingot'}, 'result': {'id': 'lanternring:moon_flag', 'count': 2}})

f = ASSETS / 'lang/en_us.json'
raw = f.read_text(encoding='utf-8')
new = {k: v for k, v in names.items() if k not in json.loads(raw)}
if new:
    f.write_text(raw.rstrip()[:-1].rstrip() + ',\n' + ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v)}' for k, v in new.items()) + '\n}\n', encoding='utf-8', newline='\n')
    json.loads(f.read_text(encoding='utf-8'))

# ---------------------------------------------------------------- the world
ours = DATA / 'lanternring'
out(ours / 'world_clock/moon.json', {})
day = vanilla('timeline/day')
keep = {'gameplay/sky_light_level', 'visual/moon_angle', 'visual/sky_light_color', 'visual/sky_light_factor', 'visual/star_angle', 'visual/sun_angle'}
day['clock'] = 'lanternring:moon'
day['period_ticks'] *= DAY
marks = {}
for k, v in day['time_markers'].items():
    if k.endswith('siege'): continue
    marks[k] = {'ticks': (v['ticks'] if isinstance(v, dict) else v) * DAY}
day['time_markers'] = marks
day['tracks'] = {k: v for k, v in day['tracks'].items() if k.split(':')[1] in keep}
for k, v in day['tracks'].items():
    for frame in v['keyframes']: frame['ticks'] *= DAY
    if k.endswith('sky_light_color'):   # no blue night: the earth's pale light instead
        for frame in v['keyframes']:
            if frame['value'] != '#ffffff': frame['value'] = '#a9b6d8'
out(ours / 'timeline/moon_day.json', day)
out(ours / 'tags/timeline/on_moon.json', {'values': ['#minecraft:universal', 'lanternring:moon_day']})

kind = vanilla('dimension_type/overworld')
a = kind['attributes']
for k in ('minecraft:audio/background_music', 'minecraft:gameplay/nether_portal_spawns_piglin'): a.pop(k, None)
a |= {'minecraft:visual/sky_color': '#000000', 'minecraft:visual/fog_color': '#8c8b89', 'minecraft:visual/cloud_color': '#00000000',
      'minecraft:visual/ambient_light_color': '#141416'}
kind |= {'default_clock': 'lanternring:moon', 'timelines': '#lanternring:on_moon', 'min_y': -64, 'height': 320, 'logical_height': 320, 'attributes': a}
out(ours / 'dimension_type/moon.json', kind)
out(ours / 'dimension/moon.json', {'type': 'lanternring:moon', 'generator': {'type': 'lanternring:moon', 'biome_source': {'type': 'lanternring:moon'}}})

mob = lambda k, n, w: {'type': f'minecraft:{k}', 'count': n, 'weight': w}
ground = [mob('zombie', 3, 80), mob('skeleton', 3, 70), mob('creeper', 2, 60), mob('spider', 3, 60), mob('enderman', 2, 40)]
under = [mob('zombie', 3, 60), mob('skeleton', 3, 60), mob('creeper', 2, 60), mob('spider', 4, 90), mob('cave_spider', 2, 40), mob('slime', 2, 30), mob('enderman', 1, 10)]
for n, mobs in (('moon_highlands', ground), ('moon_sea', ground), ('moon_tubes', under)):
    out(ours / f'worldgen/biome/{n}.json', {
        'attributes': {'minecraft:gameplay/natural_mob_spawns': {'argument': {'spawn_costs': {}, 'spawns_by_category': {'monster': mobs}}, 'modifier': 'overlay'}},
        'carvers': [], 'downfall': 0.0, 'effects': {'water_color': '#5f7f9c'}, 'features': [], 'has_precipitation': False, 'temperature': 0.5})
print('moon assets written')
