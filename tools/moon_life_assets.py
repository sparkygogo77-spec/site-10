"""Everything of the moon's life that is not code: python tools/moon_life_assets.py <minecraft-common.jar> <minecraft-client.jar>

Run after tools/moon_assets.py (it adds to the biomes that writes). Textures, models, names, loot, recipes and tags of
moon/life/MoonGear.java, the spawn eggs, the suit as worn, what is in the chests, what lives where. Creatures: moon_mobs.py.
"""
import json, math, random, sys, zipfile
from pathlib import Path
from PIL import Image
sys.path.insert(0, str(Path(__file__).resolve().parent))
from moon_rig import hexes
from gen_mob_eggs import egg as egg_picture

RES = Path(__file__).resolve().parent.parent / 'src/main/resources'
ASSETS, DATA, OURS = RES / 'assets/lanternring', RES / 'data', RES / 'data/lanternring'
JARS = [zipfile.ZipFile(a) for a in sys.argv[1:3]]
t = 'lanternring:block/'


def vanilla(path):
    for j in JARS:
        try: return json.loads(j.read(path))
        except KeyError: pass
    raise SystemExit('not in the game: ' + path)


def out(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent='\t') + '\n', encoding='utf-8', newline='\n')


def save(name, im, folder='block'):
    p = ASSETS / f'textures/{folder}/{name}.png'
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p, optimize=True)


def grain(pal, seed, clump=0.5, low=0.25, high=0.85, n=16):
    """Pixels that take after their neighbours, wrapping at the edges."""
    r = random.Random(seed)
    top = len(pal) - 1
    g = [[r.uniform(low, high) * top for _ in range(n)] for _ in range(n)]
    for _ in range(2):
        for y in range(n):
            for x in range(n):
                if r.random() < clump: g[y][x] = g[(y + r.choice((0, 1))) % n][(x + r.choice((0, 1, -1))) % n]
    im = Image.new('RGBA', (n, n))
    for y in range(n):
        for x in range(n): im.putpixel((x, y), (*pal[round(g[y][x])], 255))
    return im


def dots(im, pal, spots):
    """Small lumps with a light side and a dark one."""
    for x, y, s in spots:
        for dx in range(s):
            for dy in range(s):
                if s > 2 and (dx, dy) in ((0, 0), (s - 1, s - 1)): continue
                k = len(pal) - 1 - round((dx + dy) / max(1, 2 * s - 2) * (len(pal) - 1))
                im.putpixel(((x + dx) % 16, (y + dy) % 16), (*pal[k], 255))
    return im


ROCK = hexes('#57565a #69686b #7b7a7c #8d8b8b #9c9a98')
STAR = hexes('#1c1a22 #2a2732 #3a3644 #4e4959 #6a6476')
HOT = hexes('#7a3410 #c05a18 #f08c2e #ffc869')
STEEL = hexes('#4a5266 #67718a #8a95ad #b0bacd #d5dcea #f2f6ff')
STONE = hexes('#3c6fb4 #5f97d8 #8cc0f0 #b9e0ff #e6f7ff')
TILE = hexes('#8b8a8f #9a999d #a9a8ab #b7b6b8 #c6c5c6')
DARK = hexes('#2b2d36 #373a45 #444855 #535866 #646a79')
GOLD = hexes('#5d431a #8a6729 #b98f43 #ddb668 #f5dc9c')
LIGHT = hexes('#1fae6a #3fd68b #7df0b4 #c8ffe0')


def rim(im, light, dark, inset=0):
    for i in range(inset, 16 - inset):
        for x, y, c in ((i, inset, light), (inset, i, light), (i, 15 - inset, dark), (15 - inset, i, dark)): im.putpixel((x, y), (*c, 255))
    return im


# ---------------------------------------------------------------- blocks
LUMPS = [(2, 2, 3), (9, 1, 2), (12, 6, 3), (5, 8, 3), (1, 12, 2), (9, 12, 3), (14, 13, 2)]
save('moonstone_ore', dots(grain(ROCK, 41), STONE, LUMPS))
save('star_metal_ore', dots(grain(STAR, 42), HOT, [(3, 3, 2), (10, 2, 3), (6, 8, 2), (12, 9, 2), (2, 12, 3), (9, 13, 2)]))
im = grain(STONE, 43, 0.7, 0.2, 0.9)
for i in range(16):   # cleavage lines
    for a, b in ((5, 1), (12, -1), (19, 1)):
        y = (a + i * b) % 16
        im.putpixel((i, y), (*STONE[4 if i % 5 else 3], 255))
save('moonstone_block', rim(im, STONE[4], STONE[0]))
save('star_metal_block', rim(rim(grain(STEEL, 44, 0.8, 0.45, 0.75), STEEL[5], STEEL[1]), STEEL[2], STEEL[4], 3))
im = rim(grain(TILE, 45, 0.6, 0.4, 0.8), TILE[4], TILE[0])
for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)): im.putpixel((x, y), (*TILE[0], 255))
save('moon_tiles', im)
im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for i in range(16):
    for x, y in ((i, 0), (0, i), (i, 15), (15, i)): im.putpixel((x, y), (*STEEL[4 if i % 3 else 3], 255))
for x, y in ((3, 5), (4, 4), (5, 3), (4, 5), (5, 4), (11, 12), (12, 11)): im.putpixel((x, y), (235, 246, 255, 190))
save('moon_glass', im)
im = rim(grain(STONE, 46, 0.6, 0.75, 1), STEEL[4], STEEL[1])
for i in range(1, 15):
    for a in (7, 8): im.putpixel((i, a), (*STEEL[3], 255)), im.putpixel((a, i), (*STEEL[2], 255))
save('moon_lamp', im)
im = grain(DARK, 47, 0.6, 0.3, 0.75)
for x in range(16):
    for y in range(16):   # chevrons toward the middle of the pad, worn
        d = abs(x - 7.5) + abs(y - 7.5)
        if 9 <= d < 10.5: im.putpixel((x, y), (*LIGHT[1 if (x * 7 + y * 3) % 5 else 0], 255))
save('landing_pad', rim(im, DARK[4], DARK[0]))
save('pad_light', rim(grain(LIGHT, 48, 0.5, 0.6, 1), STEEL[4], STEEL[1]))
for h in range(1, 5):
    im = rim(rim(grain(DARK, 49, 0.6, 0.3, 0.7), STEEL[4], STEEL[1]), DARK[1], DARK[4], 2)
    for k in range(h):   # one arrow for each step of height
        y0 = 12 - k * 3 + (h - 4) // 2
        for i in range(4): im.putpixel((7 - i, y0 - 3 + i), (*LIGHT[3 - i // 2], 255)), im.putpixel((8 + i, y0 - 3 + i), (*LIGHT[3 - i // 2], 255))
    save(f'launch_pad_{h}', im)
save('launch_pad_side', rim(grain(DARK, 50, 0.6, 0.3, 0.7), STEEL[4], DARK[0]))
im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for i in range(16):
    for w in range(2):
        for x, y in ((i, w), (w, i), (i, 15 - w), (15 - w, i)): im.putpixel((x, y), (*STEEL[4 - w - (i % 4 == 0)], 255))
    for w in (0, 1):
        if i + w < 16: im.putpixel((i + w, i), (*STEEL[3 - w], 255)), im.putpixel((15 - i - w if i + w < 16 else 0, i), (*STEEL[2 - w], 255))
save('star_girder', im)
im = Image.new('RGBA', (16, 16))
for x in range(16):
    for y in range(16):
        hexa = (x + (y // 4 % 2) * 4) % 8 == 0 or y % 4 == 0 and (x + (y // 4 % 2) * 4) % 8 < 5
        im.putpixel((x, y), (*(LIGHT[3] if hexa else LIGHT[1]), 150 if hexa else 78))
save('light_door', im)
im = Image.new('RGBA', (16, 16))
for x in range(16):
    for y in range(16):
        v = 232 + round(14 * math.sin(x * 0.8)) - (28 if y in (3, 12) else 0)
        im.putpixel((x, y), (v, v, v, 255))
for x, y in ((7, 5), (8, 5), (6, 6), (9, 6), (6, 9), (9, 9), (7, 10), (8, 10), (5, 7), (5, 8), (10, 7), (10, 8)): im.putpixel((x, y), (255, 255, 255, 255))
save('crew_flag_cloth', im)

NAMES = {'moonstone_ore': 'Moonstone Ore', 'star_metal_ore': 'Fallen Star', 'moonstone_block': 'Block of Moonstone', 'star_metal_block': 'Block of Star Metal', 'moon_tiles': 'Moon Tiles',
         'moon_glass': 'Moon Glass', 'moon_lamp': 'Moonstone Lamp', 'moon_brick_stairs': 'Moon Brick Stairs', 'moon_brick_slab': 'Moon Brick Slab', 'moon_brick_wall': 'Moon Brick Wall',
         'moon_tile_slab': 'Moon Tile Slab', 'landing_pad': 'Landing Pad', 'pad_light': 'Pad Light', 'launch_pad': 'Launch Pad', 'star_girder': 'Star Girder', 'light_door': 'Light Door',
         'crew_flag': 'Crew Flag'}
CUBES = ['moonstone_ore', 'star_metal_ore', 'moonstone_block', 'star_metal_block', 'moon_tiles', 'landing_pad', 'moon_lamp']
GLOW = {'moonstone_ore': 3, 'star_metal_ore': 4, 'moonstone_block': 9, 'moon_lamp': 15, 'landing_pad': 3}
face = lambda tex, uv=(0, 0, 16, 16), **k: {'texture': tex, 'uv': list(uv), **k}
SIDES = ('north', 'south', 'east', 'west', 'up', 'down')


def cube(all_, glow=0, **faces):
    return {'parent': 'minecraft:block/block', 'textures': {'all': all_, 'particle': all_, **faces}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], **({'light_emission': glow} if glow else {}),
            'faces': {f: {'texture': '#' + (f if f in faces else 'all'), 'cullface': f} for f in SIDES}}]}


def state(name, data): out(ASSETS / f'blockstates/{name}.json', data)
def model(name, data): out(ASSETS / f'models/{name}.json', data)
def item(name, where): out(ASSETS / f'items/{name}.json', {'model': {'type': 'minecraft:model', 'model': where}})


for n in CUBES:
    model('block/' + n, cube(t + n, GLOW.get(n, 0)))
    state(n, {'variants': {'': {'model': t + n}}})
    item(n, t + n)
glass = vanilla('assets/minecraft/models/block/glass.json')
model('block/moon_glass', {**glass, 'textures': {k: t + 'moon_glass' for k in glass['textures']}})
state('moon_glass', {'variants': {'': {'model': t + 'moon_glass'}}})
item('moon_glass', t + 'moon_glass')


def like(kind, ours, texture):
    """A vanilla block's state file and models, with our texture."""
    s = json.dumps(vanilla(f'assets/minecraft/blockstates/{kind}.json'))
    used = {p.split('"')[0] for p in s.split('minecraft:block/')[1:]}
    for m in sorted(used, key=len, reverse=True):
        if m == 'stone_bricks' or m == kind.replace('_slab', 's'):
            s = s.replace(f'"minecraft:block/{m}"', f'"{t}{texture}"')
            continue
        d = vanilla(f'assets/minecraft/models/block/{m}.json')
        new = m.replace(kind, ours)
        d['textures'] = {k: t + texture for k in d['textures']}
        model('block/' + new, d)
        s = s.replace(f'"minecraft:block/{m}"', f'"{t}{new}"')
    state(ours, json.loads(s))


like('stone_brick_stairs', 'moon_brick_stairs', 'moon_bricks')
like('stone_brick_slab', 'moon_brick_slab', 'moon_bricks')
like('stone_brick_slab', 'moon_tile_slab', 'moon_tiles')
like('stone_brick_wall', 'moon_brick_wall', 'moon_bricks')
model('block/moon_brick_wall_inventory', {'parent': 'minecraft:block/wall_inventory', 'textures': {'wall': t + 'moon_bricks'}})
for n in ('moon_brick_stairs', 'moon_brick_slab', 'moon_tile_slab'): item(n, t + n)
item('moon_brick_wall', t + 'moon_brick_wall_inventory')

box = lambda a, b, tex, glow=0, uv=None: {'from': a, 'to': b, **({'light_emission': glow} if glow else {}), 'faces': {f: {'texture': tex, **({'uv': list(uv)} if uv else {})} for f in SIDES}}
model('block/pad_light', {'parent': 'minecraft:block/block', 'textures': {'lamp': t + 'pad_light', 'metal': t + 'star_metal_block', 'particle': t + 'star_metal_block'},
                          'elements': [box([5, 0, 5], [11, 1.5, 11], '#metal'), box([6, 1.5, 6], [10, 4.5, 10], '#lamp', 13), box([5.5, 4.5, 5.5], [10.5, 5.5, 10.5], '#metal')]})
state('pad_light', {'variants': {'': {'model': t + 'pad_light'}}})
item('pad_light', t + 'pad_light')
for h in range(1, 5): model(f'block/launch_pad_{h}', cube(t + 'launch_pad_side', 0, up=t + f'launch_pad_{h}'))
state('launch_pad', {'variants': {f'height={h}': {'model': t + f'launch_pad_{h}'} for h in range(1, 5)}})
item('launch_pad', t + 'launch_pad_2')
bars = [box([a, 0, b], [a + 2, 16, b + 2], '#all') for a in (2, 12) for b in (2, 12)]
sides = [{'from': a, 'to': b, 'faces': {f: {'texture': '#all', 'uv': [0, 0, 16, 16]} for f in fs}} for a, b, fs in (
    ([2, 0, 3], [14, 16, 3], ('north', 'south')), ([2, 0, 13], [14, 16, 13], ('north', 'south')), ([3, 0, 2], [3, 16, 14], ('east', 'west')), ([13, 0, 2], [13, 16, 14], ('east', 'west')))]
model('block/star_girder', {'parent': 'minecraft:block/block', 'textures': {'all': t + 'star_girder', 'particle': t + 'star_metal_block'}, 'elements': bars + sides})
state('star_girder', {'variants': {'': {'model': t + 'star_girder'}}})
item('star_girder', t + 'star_girder')
model('block/light_door', {'parent': 'minecraft:block/block', 'textures': {'all': {'sprite': t + 'light_door', 'force_translucent': True}, 'particle': t + 'light_door'},
                           'elements': [{'from': [0, 0, 7], 'to': [16, 16, 9], 'light_emission': 12, 'faces': {'north': face('#all'), 'south': face('#all'), 'east': face('#all', (0, 0, 2, 16), cullface='east'),
                                         'west': face('#all', (0, 0, 2, 16), cullface='west'), 'up': face('#all', (0, 0, 16, 2), cullface='up'), 'down': face('#all', (0, 0, 16, 2), cullface='down')}}]})
state('light_door', {'variants': {'axis=z': {'model': t + 'light_door'}, 'axis=x': {'model': t + 'light_door', 'y': 90}}})
item('light_door', t + 'light_door')

COLORS = {'white': '#e9ecec', 'orange': '#f07613', 'magenta': '#bd44b3', 'light_blue': '#3aafd9', 'yellow': '#f8c627', 'lime': '#70b919', 'pink': '#ed8dac', 'gray': '#3e4447', 'light_gray': '#8e8e86',
          'cyan': '#158991', 'purple': '#792aac', 'blue': '#35399d', 'brown': '#724728', 'green': '#546d1b', 'red': '#a12722', 'black': '#141519'}
cloth = Image.open(ASSETS / 'textures/block/crew_flag_cloth.png')
wave = [8.2, 7.6, 8.0, 8.5]
P = t + 'moon_flag_pole'
for c, h in COLORS.items():
    rgb = hexes(h)[0]
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            v = cloth.getpixel((x, y))[0] / 255
            mark = v == 1
            im.putpixel((x, y), (*(tuple(min(255, int(k * 0.35 + 165)) for k in rgb) if mark else tuple(int(k * v) for k in rgb)), 255))
    save(f'crew_flag_{c}', im)
    b2 = lambda a, b, tex, uv: {'from': a, 'to': b, 'faces': {f: face(tex, uv) for f in SIDES}}
    model(f'block/crew_flag_{c}', {'textures': {'pole': P, 'cloth': t + f'crew_flag_{c}', 'particle': t + f'crew_flag_{c}'}, 'elements': [
        b2([7.5, 0, 7.5], [8.5, 27, 8.5], '#pole', (0, 0, 1, 16)), b2([7, 26.5, 7], [9, 28, 9], '#pole', (2, 2, 4, 4)), b2([8.5, 25.4, 7.8], [20, 26, 8.4], '#pole', (0, 5, 13, 6)),
        b2([5.5, 0, 5.5], [10.5, 1, 10.5], '#pole', (3, 3, 8, 8))] + [{'from': [8.5 + i * 2.9, 17, wave[i]], 'to': [8.5 + (i + 1) * 2.9, 25.4, wave[i] + 0.5], 'light_emission': 3, 'faces': {
            'north': face('#cloth', [16 - i * 4, 2, 12 - i * 4, 14]), 'south': face('#cloth', [i * 4, 2, i * 4 + 4, 14]), 'east': face('#cloth', [15, 2, 16, 14]), 'west': face('#cloth', [0, 2, 1, 14]),
            'up': face('#cloth', [0, 0, 4, 1]), 'down': face('#cloth', [0, 15, 4, 16])}} for i in range(4)],
        'display': {'gui': {'translation': [-2.5, -4, 0], 'scale': [0.52, 0.52, 0.52]}, 'ground': {'translation': [0, 2, 0], 'scale': [0.4, 0.4, 0.4]},
                    'firstperson_righthand': {'rotation': [0, 90, 0], 'scale': [0.5, 0.5, 0.5]}, 'thirdperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 4, 1], 'scale': [0.6, 0.6, 0.6]}}})
state('crew_flag', {'variants': {f'color={c}': {'model': t + f'crew_flag_{c}'} for c in COLORS}})
item('crew_flag', t + 'crew_flag_lime')
(ASSETS / 'textures/block/crew_flag_cloth.png').unlink()

# ---------------------------------------------------------------- items: drawn from letters, lit from the upper left, with a dark edge
ART = {
    'moonstone': (STONE, None, '''
......##....
.....####...
....#####...
....######..
...##a####..
..###a####..
..##aa###...
.###a####...
.##aa###....
..#####.....
...###......'''),
    'raw_star_metal': (STAR, HOT, '''
....###.....
..###a###...
.##aa#####..
.#####a###..
###a###aa##.
####a#####a.
.##aa#####..
.####aa###..
..##a####...
....###.....'''),
    'star_metal_ingot': (STEEL, None, '''
.......####.
....#######.
.##########.
###########.
###########.
########....
####........'''),
    'borer_heart': (hexes('#47121d #6b1f2c #933342 #b8535e #d98389'), hexes('#14807c #2fb9ae #74eadb #d2fff6'), '''
..##...##...
.####.####..
####a#####..
###aa##a###.
##aa##aa###.
.##a##a###..
.####a####..
..##aa###...
...#a###....
....##......'''),
    'star_drive': (STEEL, HOT, '''
.....##.....
....####....
...##aa##...
..##a##a##..
###a#aa#a###
###a#aa#a###
..##a##a##..
...##aa##...
....####....
..##.##.##..
..#..##..#..'''),
    'helium_cell': (STEEL, hexes('#14807c #2fb9ae #74eadb #d2fff6'), '''
...######...
....####....
..########..
..#aaaaaa#..
..#aaaaaa#..
..#aaaaaa#..
..#aaaaaa#..
..#aaaaaa#..
..########..
...######...'''),
    'moonstone_heart': (GOLD, STONE, '''
.....##.....
...##aa##...
..#aaaaaa#..
.#aaaaaaaa#.
.#aaaaaaaa#.
#aaaaaaaaaa#
.#aaaaaaaa#.
..#aaaaaa#..
...#aaaa#...
....#aa#....
.....##.....'''),
    'star_chart': (hexes('#141a33 #1e2748 #2a3660 #3a4a7e'), hexes('#8cc0f0 #b9e0ff #e6f7ff #ffffff'), '''
.##########.
############
##a####a####
####a#######
######a##a##
#a####a#####
####a#######
##a#####a###
######a#####
############
.##########.'''),
    'moon_suit_helmet': (STEEL, GOLD, '''
...######...
..########..
.##########.
.##aaaaaa##.
.#aaaaaaaa#.
.#aaaaaaaa#.
.##aaaaaa##.
.##########.
..########..'''),
    'moon_suit_chestplate': (STEEL, STONE, '''
.###....###.
####....####
############
###.#aa#.###
###.#aa#.###
##..####..##
....####....
....#aa#....
....####....
....####....'''),
    'moon_suit_leggings': (STEEL, STONE, '''
..########..
..##aaaa##..
..########..
..####.###..
..###..###..
..#a#..#a#..
..###..###..
..###..###..
..###..###..'''),
    'moon_suit_boots': (STEEL, GOLD, '''
..###..###..
..###..###..
..#a#..#a#..
..###..###..
.####..####.
.####..####.
.aaaa..aaaa.'''),
    'star_metal_pickaxe': (STEEL, HOT, '''
...######...
..###aa####.
.......####.
......d.###.
.....d...##.
....d....##.
...d.....##.
..d......#..
.d..........
d...........'''),
}
for name, (pal, acc, art) in ART.items():
    rows = art.strip('\n').split('\n')
    w = max(map(len, rows))
    ox, oy = (16 - w) // 2, (16 - len(rows)) // 2
    at = {(x + ox, y + oy): ch for y, r in enumerate(rows) for x, ch in enumerate(r) if ch != '.'}
    r = random.Random(name)
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for (x, y), ch in at.items():
        p = {'#': pal, 'a': acc or pal, 'd': hexes('#3b2a1c #5a4029 #7a5838')}[ch]
        k = 0.62 - (x - ox + y - oy) / (w + len(rows)) * 0.5 + r.uniform(-0.1, 0.1) + (0.3 if ch == 'a' and not acc else 0)
        if (x - 1, y) not in at or (x, y - 1) not in at: k += 0.22
        if (x + 1, y) not in at or (x, y + 1) not in at: k -= 0.34
        im.putpixel((x, y), (*p[max(0, min(len(p) - 1, round(k * (len(p) - 1))))], 255))
    save(name, im, 'item')
    model('item/' + name, {'parent': 'minecraft:item/' + ('handheld' if 'pickaxe' in name else 'generated'), 'textures': {'layer0': 'lanternring:item/' + name}})
    item(name, 'lanternring:item/' + name)
NAMES |= {'moonstone': 'Moonstone', 'raw_star_metal': 'Raw Star Metal', 'star_metal_ingot': 'Star Metal Ingot', 'borer_heart': 'Borer Heart', 'star_drive': 'Star Drive',
          'helium_cell': 'Helium Cell', 'moonstone_heart': 'Moonstone Heart', 'star_chart': 'Star Chart', 'moon_suit_helmet': 'Moon Suit Helmet', 'moon_suit_chestplate': 'Moon Suit Chestplate',
          'moon_suit_leggings': 'Moon Suit Leggings', 'moon_suit_boots': 'Moon Suit Boots', 'star_metal_pickaxe': 'Star Metal Pickaxe'}

# ---------------------------------------------------------------- the suit as worn
def worn(legs):
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    r = random.Random(7)

    def part(u, v, w, h, d, paint, rows=None):
        for f, (x0, y0, fw, fh) in {'up': (u + d, v, w, d), 'down': (u + d + w, v, w, d), 'side': (u, v + d, d, h), 'front': (u + d, v + d, w, h), 'side2': (u + d + w, v + d, d, h),
                                    'back': (u + 2 * d + w, v + d, w, h)}.items():
            for x in range(fw):
                for y in range(fh):
                    if rows and f not in ('up', 'down') and not rows[0] <= y < rows[1] or rows and (f == 'up' and rows[0] > 0 or f == 'down' and rows[1] < h): continue
                    k = 0.66 - 0.28 * y / fh * (f not in ('up', 'down')) + r.uniform(-0.07, 0.07) + (0.12 if f == 'up' else -0.25 if f == 'down' else 0) - (0.12 if x in (0, fw - 1) else 0)
                    c = paint(f, x, y, fw, fh) or STEEL[max(0, min(5, round(k * 5)))]
                    im.putpixel((x0 + x, y0 + y), (*c, 255))
    if legs:
        part(16, 16, 8, 12, 4, lambda f, x, y, w, h: GOLD[2] if y == 9 else DARK[2], (7, 12))
        part(0, 16, 4, 12, 4, lambda f, x, y, w, h: DARK[2 + (x % 2)] if y in (5, 6) else STONE[2] if f == 'side' and x == 2 and y < 9 else None, (0, 9))
        return im
    visor = lambda f, x, y, w, h: (GOLD[4 if x + y < 5 else 3 if x + y < 8 else 2] if 1 <= x <= 6 and 2 <= y <= 5 else DARK[2] if x in (0, 7) or y in (1, 6) else None) if f == 'front' else \
        (DARK[2] if f in ('side', 'side2') and 3 <= x <= 5 and 3 <= y <= 5 else STONE[3] if f == 'up' and x in (3, 4) else None)
    part(0, 0, 8, 8, 8, visor)
    part(16, 16, 8, 12, 4, lambda f, x, y, w, h: (STONE[3] if 3 <= x <= 4 and 3 <= y <= 4 else DARK[2] if 2 <= x <= 5 and 2 <= y <= 5 else GOLD[2] if y == 10 else None) if f == 'front' else
         (DARK[1 + (x % 2)] if 1 <= x <= 6 and 1 <= y <= 8 else HOT[2] if y == 9 and x in (2, 5) else None) if f == 'back' else None)
    part(40, 16, 4, 12, 4, lambda f, x, y, w, h: DARK[2 + (x % 2)] if y in (5, 6) else LIGHT[1] if y == 1 and f in ('side', 'side2') else GOLD[2] if y == 10 else None)
    part(0, 16, 4, 12, 4, lambda f, x, y, w, h: GOLD[1 + (x % 2)] if y == 11 or f == 'down' else DARK[2] if y == 7 else None, (7, 12))
    return im


iron = vanilla('assets/minecraft/equipment/iron.json')
keep = {k: [{'texture': 'lanternring:moon_suit'}] for k in iron['layers'] if k.startswith('humanoid')}
out(ASSETS / 'equipment/moon_suit.json', {'layers': keep})
for k in keep:
    im = worn('leggings' in k)
    ref = None
    for j in JARS:
        try:
            import io
            ref = Image.open(io.BytesIO(j.read(f'assets/minecraft/textures/entity/equipment/{k}/iron.png')))
        except KeyError: pass
    if ref is not None and ref.size != im.size:   # a layer laid out its own way (babies): our metal in the shape of it
        a = ref.convert('RGBA')
        im = Image.new('RGBA', a.size, (0, 0, 0, 0))
        for x in range(a.width):
            for y in range(a.height):
                p = a.getpixel((x, y))
                if p[3]: im.putpixel((x, y), (*STEEL[min(5, (sum(p[:3]) // 3) * 6 // 256)], 255))
    p = ASSETS / f'textures/entity/equipment/{k}/moon_suit.png'
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p)

# ---------------------------------------------------------------- eggs and names
EGGS = {'dust_hopper': ('Dust Hopper', (0xc2, 0xbb, 0xb2), (0x93, 0x66, 0x7a)), 'shellback': ('Shellback', (0x82, 0x7f, 0x7a), (0x8c, 0xc0, 0xf0)),
        'rille_stalker': ('Rille Stalker', (0x26, 0x29, 0x33), (0xff, 0x7a, 0x1c)), 'moon_sentinel': ('Moon Sentinel', (0x8a, 0x8b, 0x95), (0xcd, 0xa6, 0x5a)),
        'tube_borer': ('Tube Borer', (0x7c, 0x67, 0x5d), (0x2f, 0xb9, 0xae))}
for n, (name, base, spot) in EGGS.items():
    save(n + '_spawn_egg', egg_picture(base, spot), 'item')
    model(f'item/{n}_spawn_egg', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'lanternring:item/{n}_spawn_egg'}})
    item(n + '_spawn_egg', f'lanternring:item/{n}_spawn_egg')
f = ASSETS / 'lang/en_us.json'
raw = f.read_text(encoding='utf-8')
BLOCKS = [n for n in NAMES if (ASSETS / f'blockstates/{n}.json').exists()]
words = {('block' if n in BLOCKS else 'item') + '.lanternring.' + n: v for n, v in NAMES.items()}
words |= {f'entity.lanternring.{n}': v[0] for n, v in EGGS.items()} | {f'item.lanternring.{n}_spawn_egg': v[0] + ' Spawn Egg' for n, v in EGGS.items()}
words['entity.lanternring.borer_segment'] = 'Tube Borer'
new = {k: v for k, v in words.items() if k not in json.loads(raw)}
if new:
    f.write_text(raw.rstrip()[:-1].rstrip() + ',\n' + ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v)}' for k, v in new.items()) + '\n}\n', encoding='utf-8', newline='\n')
    json.loads(f.read_text(encoding='utf-8'))

# ---------------------------------------------------------------- what blocks drop
own = lambda n: {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'}, 'entries': [{'type': 'minecraft:item', 'name': f'lanternring:{n}'}]}]}
for n in BLOCKS:
    if n not in ('moonstone_ore', 'star_metal_ore') and not n.endswith('_slab'): out(OURS / f'loot_table/blocks/{n}.json', own(n))


def loot_like(block, ours, swap):
    s = json.dumps(vanilla(f'data/minecraft/loot_table/blocks/{block}.json'))
    for a, b in swap: s = s.replace(a, b)
    out(OURS / f'loot_table/blocks/{ours}.json', json.loads(s))


loot_like('diamond_ore', 'moonstone_ore', [('minecraft:diamond_ore', 'lanternring:moonstone_ore'), ('"minecraft:diamond"', '"lanternring:moonstone"'), ('minecraft:blocks/', 'lanternring:blocks/')])
loot_like('iron_ore', 'star_metal_ore', [('minecraft:iron_ore', 'lanternring:star_metal_ore'), ('"minecraft:raw_iron"', '"lanternring:raw_star_metal"'), ('minecraft:blocks/', 'lanternring:blocks/')])
for n in ('moon_brick_slab', 'moon_tile_slab'): loot_like('stone_brick_slab', n, [('minecraft:stone_brick_slab', 'lanternring:' + n), ('minecraft:blocks/', 'lanternring:blocks/')])

# ---------------------------------------------------------------- what creatures drop
many = lambda a, b: {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': a, 'max': b}}
loot = {'type': 'minecraft:enchanted_count_increase', 'enchantment': 'minecraft:looting', 'count': {'type': 'minecraft:uniform', 'min': 0, 'max': 1}}
drop = lambda n, a, b: {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': n if ':' in n else 'lanternring:' + n, 'modifier': [many(a, b)] + ([loot] if b > 1 else [])}]}
for n, pools in {'dust_hopper': [drop('minecraft:rabbit_hide', 0, 1), drop('moon_dust', 0, 2)], 'shellback': [drop('moonstone', 1, 3), drop('moon_rock', 1, 3)],
                 'rille_stalker': [drop('minecraft:leather', 0, 2), drop('moon_rock', 0, 2), drop('moonstone', 0, 1)],
                 'moon_sentinel': [drop('star_metal_ingot', 2, 4), drop('moonstone', 3, 6), drop('minecraft:gold_ingot', 2, 5)],
                 'tube_borer': [drop('borer_heart', 1, 1), drop('helium_crystal', 5, 9), drop('star_metal_ingot', 3, 5)]}.items():
    out(OURS / f'loot_table/entities/{n}.json', {'type': 'minecraft:entity', 'pools': pools})

# ---------------------------------------------------------------- what is in the chests
def chest(name, sure, maybe, rolls):
    e = lambda n, a, b, w=1: {'type': 'minecraft:item', 'name': n if ':' in n else 'lanternring:' + n, 'weight': w, **({'modifier': [many(a, b)]} if b > 1 else {})}
    pools = [{'rolls': 1, 'entries': [e(*s)]} for s in sure] + [{'rolls': {'type': 'minecraft:uniform', 'min': rolls[0], 'max': rolls[1]}, 'entries': [e(*m) for m in maybe]}]
    out(OURS / f'loot_table/chests/{name}.json', {'type': 'minecraft:chest', 'pools': pools})


food = [('minecraft:bread', 2, 5, 6), ('minecraft:dried_kelp', 4, 9, 4), ('minecraft:golden_carrot', 2, 5, 3)]
chest('moon_start', [('star_chart', 1, 1), ('minecraft:bread', 8, 8), ('minecraft:torch', 16, 16), ('minecraft:iron_pickaxe', 1, 1), ('moon_flag', 2, 2), ('moon_glass', 12, 12)], food + [('helium_crystal', 1, 2, 3)], (1, 2))
chest('moon_lander', [('moon_suit_boots', 1, 1), ('star_metal_ingot', 2, 4)], food + [('minecraft:compass', 1, 1, 2), ('minecraft:clock', 1, 1, 2), ('helium_crystal', 2, 4, 5), ('minecraft:iron_ingot', 3, 8, 6),
      ('minecraft:gold_ingot', 2, 6, 4), ('star_chart', 1, 1, 2), ('minecraft:writable_book', 1, 1, 2)], (4, 7))
chest('moon_probe', [('minecraft:redstone', 4, 10)], [('raw_star_metal', 1, 3, 4), ('minecraft:copper_ingot', 4, 10, 6), ('minecraft:iron_ingot', 2, 6, 6), ('helium_crystal', 1, 3, 5), ('moonstone', 1, 3, 4),
      ('minecraft:ender_pearl', 1, 2, 2), ('star_girder', 4, 8, 4)], (3, 5))
chest('moon_nest', [('helium_crystal', 3, 6)], food + [('moonstone', 2, 5, 5), ('star_metal_ingot', 1, 2, 3), ('minecraft:diamond', 1, 3, 3), ('minecraft:iron_ingot', 3, 8, 5), ('moon_suit_leggings', 1, 1, 1),
      ('minecraft:golden_apple', 1, 1, 2)], (4, 6))
chest('moon_ruin', [('moonstone', 2, 5)], [('star_metal_ingot', 1, 2, 4), ('minecraft:gold_ingot', 3, 8, 6), ('minecraft:emerald', 2, 6, 4), ('moon_lamp', 2, 4, 4), ('helium_crystal', 1, 3, 4),
      ('minecraft:enchanted_golden_apple', 1, 1, 1), ('minecraft:experience_bottle', 3, 8, 4)], (3, 5))
chest('moon_vault', [('helium_cell', 1, 1), ('star_metal_ingot', 4, 7)], [('minecraft:diamond', 2, 5, 4), ('moonstone', 4, 8, 5), ('minecraft:gold_ingot', 5, 12, 5), ('minecraft:enchanted_golden_apple', 1, 1, 1),
      ('minecraft:experience_bottle', 5, 12, 4)], (4, 6))
chest('moon_heart', [('moonstone_heart', 1, 1), ('star_metal_block', 1, 1)], [('moonstone_block', 2, 4, 4), ('minecraft:netherite_scrap', 1, 2, 2), ('minecraft:diamond', 2, 4, 3)], (2, 3))

# ---------------------------------------------------------------- recipes
def shaped(name, rows, key, n=1, cat='misc'):
    out(OURS / f'recipe/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': cat, 'pattern': rows, 'key': {k: v if ':' in v else 'lanternring:' + v for k, v in key.items()},
                                        'result': {'id': 'lanternring:' + name, 'count': n}})


def melt(name, what, into, xp, kinds=('smelting',)):
    for k in kinds:
        out(OURS / f'recipe/{name}_{k}.json', {'type': f'minecraft:{k}', 'category': 'misc' if k == 'smelting' else 'misc', 'ingredient': f'lanternring:{what}', 'result': {'id': into}, 'experience': xp,
                                               'cookingtime': 200 if k == 'smelting' else 100})


M, S = 'moonstone', 'star_metal_ingot'
melt('star_metal_ingot', 'raw_star_metal', 'lanternring:star_metal_ingot', 1.2, ('smelting', 'blasting'))
melt('moon_glass', 'moon_dust', 'lanternring:moon_glass', 0.1)
shaped('moonstone_block', ['###', '###', '###'], {'#': M}, cat='building')
shaped('star_metal_block', ['###', '###', '###'], {'#': S}, cat='building')
for block, it in (('moonstone_block', M), ('star_metal_block', S)):
    out(OURS / f'recipe/{it}_from_block.json', {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': [f'lanternring:{block}'], 'result': {'id': f'lanternring:{it}', 'count': 9}})
shaped('moon_tiles', ['##', '##'], {'#': 'moon_bricks'}, 4, 'building')
shaped('moon_lamp', [' g ', 'gmg', ' g '], {'g': 'moon_glass', 'm': M}, 2, 'building')
shaped('moon_brick_stairs', ['#  ', '## ', '###'], {'#': 'moon_bricks'}, 4, 'building')
shaped('moon_brick_slab', ['###'], {'#': 'moon_bricks'}, 6, 'building')
shaped('moon_tile_slab', ['###'], {'#': 'moon_tiles'}, 6, 'building')
shaped('moon_brick_wall', ['###', '###'], {'#': 'moon_bricks'}, 6, 'building')
shaped('landing_pad', ['iri', 'rmr', 'iri'], {'i': 'minecraft:iron_ingot', 'r': 'moon_rock', 'm': M}, 8, 'building')
shaped('pad_light', ['g', 'm', 'i'], {'g': 'moon_glass', 'm': M, 'i': 'minecraft:iron_ingot'}, 4, 'building')
shaped('launch_pad', ['sms', 'ihi', 'iii'], {'s': S, 'm': M, 'h': 'helium_crystal', 'i': 'minecraft:iron_ingot'}, 2, 'redstone')
shaped('star_girder', ['i i', ' i ', 'i i'], {'i': 'minecraft:iron_ingot'}, 12, 'building')
shaped('light_door', ['gg', 'mh', 'gg'], {'g': 'moon_glass', 'm': M, 'h': 'helium_crystal'}, 4, 'building')
shaped('crew_flag', ['/#', '/#', '/ '], {'/': 'minecraft:iron_ingot', '#': '#minecraft:wool'}, 2)
shaped('star_chart', [' m ', 'mpm', ' m '], {'m': M, 'p': 'minecraft:map'})
shaped('helium_cell', ['shs', 'hmh', 'shs'], {'s': S, 'h': 'helium_crystal', 'm': 'moonstone_block'})
shaped('moonstone_heart', ['gmg', 'mbm', 'gmg'], {'g': 'minecraft:gold_ingot', 'm': 'moonstone_block', 'b': 'star_metal_block'})
shaped('star_drive', ['shs', 'hbh', 'shs'], {'s': 'star_metal_block', 'h': 'helium_crystal', 'b': 'borer_heart'})
for n, rows in (('helmet', ['sss', 'gmg']), ('chestplate', ['s s', 'smh', 'sss']), ('leggings', ['sms', 's s', 's s']), ('boots', ['s s', 'm m'])):
    shaped('moon_suit_' + n, rows, {k: v for k, v in {'s': S, 'm': M, 'g': 'moon_glass', 'h': 'helium_crystal'}.items() if any(k in r for r in rows)}, cat='equipment')
shaped('star_metal_pickaxe', ['sss', ' / ', ' / '], {'s': S, '/': 'minecraft:stick'}, cat='equipment')

# ---------------------------------------------------------------- tags
def tag(where, values):
    f = DATA / where
    d = json.loads(f.read_text(encoding='utf-8')) if f.exists() else {'values': []}
    d['values'] += [v for v in values if v not in d['values']]
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(d), encoding='utf-8', newline='\n')


B, I = 'minecraft/tags/block/', 'minecraft/tags/item/'
o = lambda *n: ['lanternring:' + x for x in n]
solid = [n for n in BLOCKS if n not in ('crew_flag', 'pad_light')]
tag(B + 'mineable/pickaxe.json', o(*[n for n in BLOCKS if n not in ('crew_flag',)]))
tag(B + 'needs_iron_tool.json', o('moonstone_ore', 'star_metal_ore', 'star_metal_block'))
tag(B + 'blocks_motion_in_heightmap.json', o(*solid))
tag(B + 'stairs.json', o('moon_brick_stairs'))
tag(B + 'slabs.json', o('moon_brick_slab', 'moon_tile_slab'))
tag(B + 'walls.json', o('moon_brick_wall'))
tag(B + 'climbable.json', o('star_girder'))
tag(I + 'pickaxes.json', o('star_metal_pickaxe'))
for slot, n in (('head', 'helmet'), ('chest', 'chestplate'), ('leg', 'leggings'), ('foot', 'boots')): tag(I + f'{slot}_armor.json', o('moon_suit_' + n))
tag('lanternring/tags/item/repairs_moon_suit.json', o(S))

# ---------------------------------------------------------------- who lives where: ours first, a few of the earth's
mob = lambda k, a, b, w: {'type': k, 'count': a if a == b else {'type': 'minecraft:uniform', 'min_inclusive': a, 'max_inclusive': b}, 'weight': w}
mc = lambda k, a, b, w: mob('minecraft:' + k, a, b, w)
us = lambda k, a, b, w: mob('lanternring:' + k, a, b, w)
for n, beasts, herds in (('moon_highlands', [us('rille_stalker', 1, 2, 90), mc('zombie', 2, 3, 45), mc('skeleton', 1, 2, 45), mc('creeper', 1, 1, 25), mc('enderman', 1, 2, 20)], [us('dust_hopper', 3, 5, 60), us('shellback', 1, 3, 22)]),
                         ('moon_sea', [us('rille_stalker', 1, 3, 130), mc('zombie', 2, 3, 35), mc('skeleton', 1, 2, 35), mc('enderman', 1, 2, 30)], [us('dust_hopper', 2, 4, 30), us('shellback', 2, 4, 45)]),
                         ('moon_tubes', [mc('zombie', 2, 3, 50), mc('skeleton', 1, 3, 50), mc('spider', 1, 3, 60), mc('creeper', 1, 1, 30), us('rille_stalker', 1, 1, 30), mc('slime', 1, 2, 20)], [])):
    f = OURS / f'worldgen/biome/{n}.json'
    d = json.loads(f.read_text(encoding='utf-8'))
    d['attributes']['minecraft:gameplay/natural_mob_spawns']['argument']['spawns_by_category'] = {'monster': beasts, **({'creature': herds} if herds else {})}
    out(f, d)
print(len(BLOCKS), 'blocks,', len(ART), 'items,', len(new), 'new names')
