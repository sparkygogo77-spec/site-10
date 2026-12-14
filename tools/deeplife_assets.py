"""Deep life: block pictures and models, the deep star, spawn eggs, names, loot, structures and their spacing.

    python tools/deeplife_assets.py          (sounds: tools/deeplife_sounds.py; creatures: tools/deeplife_mobs.py)
"""
import json, math, random
from PIL import Image
import gen_mob_eggs
import deepseas_blocks as d   # rewrites the first seven blocks too; its helpers are the same
from deepseas_blocks import ASSETS, DATA, RES, grain, hexc, out, save, sprite, cross

t = 'lanternring:block/'


# ---- plants and animals that stand still --------------------------------------------------------------------------------
def fan(dot, r):
    cols = ['#b0418f', '#c9559f', '#8f2f78', '#dd78b4']
    for a in range(-64, 65, 9):
        long = 11 + r.randrange(4) - abs(a) // 16
        for k in range(long):
            x, y = 7.5 + math.sin(math.radians(a)) * k, 15 - math.cos(math.radians(a)) * k
            dot(round(x), round(y), cols[(k + abs(a)) % 3] if k < long - 1 else cols[3])
            if k > 3 and k % 3 == 0: dot(round(x) + 1, round(y), cols[2])


def anemone(dot, r):
    for x0, lean, tall in ((3, -2, 6), (5, -1, 8), (7, 0, 9), (9, 1, 8), (11, 2, 6), (4, -3, 4), (12, 3, 4), (8, 1, 6)):
        for h in range(tall): dot(x0 + round(lean * (h / 5) ** 2), 15 - h, '#d9703a' if h < tall - 2 else '#ffd9a0' if h < tall - 1 else '#b8ffe0')
    for x in range(4, 12): dot(x, 15, '#8a3524')


def whip(dot, r):
    for x0, a, p in ((4, 1.6, 0.5), (8, 2.2, 2.0), (11, 1.4, 3.6)):
        for y in range(16):
            x = x0 + a * math.sin(y * 0.55 + p)
            dot(round(x), y, '#d23b3b' if y % 3 else '#f2806a')
            if y % 4 == 1: dot(round(x) + 1, y, '#8f1f2a')


def sponge(dot, r):
    for x0, w, tall in ((2, 4, 10), (7, 5, 13), (12, 3, 7)):
        for h in range(tall):
            wide = w - (1 if h < 2 else 0)
            for k in range(wide):
                net = (k + h) % 2 == 0 or k in (0, wide - 1) or h == tall - 1
                if net: dot(x0 + k, 15 - h, '#eaf6f2' if h > tall - 3 else '#c4dedb' if (k + h) % 4 else '#9cc6c9')


def pen(dot, r):
    for x0, tall in ((4, 11), (8, 14), (12, 9)):
        for h in range(tall):
            dot(x0, 15 - h, '#5a3f8c')
            if h > 3:
                w = round(2.4 * math.sin((h - 3) / (tall - 3) * math.pi)) + 1
                for k in range(1, w + 1):
                    c = '#9a7bff' if k < w else '#d8c8ff'
                    dot(x0 - k, 15 - h - (k > 1), c); dot(x0 + k, 15 - h - (k > 1), c)


for name, paint in (('sea_fan', fan), ('anemone', anemone), ('whip_coral', whip), ('glass_sponge', sponge), ('sea_pen', pen)): sprite(name, paint)

# ---- ember rock: black crust over fire. The cracks join at the edges so a floor of it reads as one web. ----------------------
r = random.Random(5)
im = grain('ember', ['#1d1a1e', '#252126', '#2b272c', '#19161a'], 31, 0.4)
pts = [(2, 3), (9, 1), (14, 6), (5, 9), (11, 12), (1, 14), (8, 6)]
for y in range(16):
    for x in range(16):
        ds = sorted(math.hypot((x - px + 8) % 16 - 8, (y - py + 8) % 16 - 8) for px, py in pts)
        e = ds[1] - ds[0]
        if e < 1.5: im.putpixel((x, y), hexc('#ffc46a' if e < 0.45 else '#ff7a24' if e < 0.95 else '#a3300f'))
save('ember_rock', im)

# ---- drowned stone: big wet slabs, green-black, with something carved that is hard to look at ------------------------------------
stone = ['#25403d', '#2b4a46', '#31534d', '#1f3735', '#2a4643']
im = grain('drowned', stone, 41, 0.55)
for k in range(16):
    im.putpixel((k, 15), hexc('#152826')); im.putpixel((15, k), hexc('#172b29'))
    im.putpixel((k, 0), hexc('#3d655d')); im.putpixel((0, k), hexc('#375c55'))
for x, y, n in ((4, 5, 4), (10, 9, 3), (7, 12, 5)):
    for i in range(n): im.putpixel((x + i, y + (i > 1)), hexc('#1a302e'))
save('drowned_stone', im)
rune = im.copy()
for x, y in [(7, 2), (8, 2), (5, 3), (10, 3), (4, 5), (11, 5), (4, 6), (7, 5), (8, 5), (7, 6), (8, 6), (11, 6), (5, 8), (10, 8), (6, 9), (9, 9), (6, 10), (9, 10), (5, 11), (10, 11), (5, 12), (8, 12), (10, 12), (7, 13), (3, 12), (12, 12)]:
    rune.putpixel((x, y), hexc('#7dffd0'))
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if rune.getpixel((x + dx, y + dy))[1] < 110: rune.putpixel((x + dx, y + dy), hexc('#2f8f7c'))
save('drowned_rune', rune)

star = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for y in range(16):
    for x in range(16):
        dx, dy = abs(x - 7.5), abs(y - 7.5)
        v = dx ** 0.62 + dy ** 0.62
        if v < 3.55: star.putpixel((x, y), hexc('#f2fff9' if v < 1.9 else '#9dffe0' if v < 2.6 else '#2fd6b0' if v < 3.15 else '#12705f'))
star.save(ASSETS / 'textures/item/deep_star.png')
star.save(ASSETS / 'textures/block/deep_star.png')

cube = lambda tex, glow=0: {'parent': 'minecraft:block/block', 'textures': {'all': t + tex, 'particle': t + tex}, 'elements': [{
    'from': [0, 0, 0], 'to': [16, 16, 16], 'light_emission': glow, 'faces': {f: {'texture': '#all', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}]}


def altar(star_on):
    def box(a, b, tex, glow=0, turn=None):
        e = {'from': a, 'to': b, 'light_emission': glow, 'faces': {f: {'texture': tex} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}
        if turn: e['rotation'] = turn
        return e
    els = [box([0, 0, 0], [16, 4, 16], '#stone'), box([3, 4, 3], [13, 10, 13], '#rune', 5), box([1, 10, 1], [15, 13, 15], '#stone')]
    els += [box([x, 13, z], [x + 2, 17, z + 2], '#stone') for x in (1, 13) for z in (1, 13)]
    if star_on:
        flat = lambda axis: {'from': [2, 14, 8] if axis == 'z' else [8, 14, 2], 'to': [14, 26, 8] if axis == 'z' else [8, 26, 14], 'shade': False, 'light_emission': 15,
                             'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 22.5}, 'faces': {f: {'uv': [0, 0, 16, 16], 'texture': '#star'} for f in (('north', 'south') if axis == 'z' else ('east', 'west'))}}
        els += [flat('z'), flat('x')]
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': {'stone': t + 'drowned_stone', 'rune': t + 'drowned_rune', 'star': t + 'deep_star', 'particle': t + 'drowned_stone'}, 'elements': els}


NAMES = {'sea_fan': 'Sea Fan', 'anemone': 'Glow-tip Anemone', 'whip_coral': 'Whip Coral', 'glass_sponge': 'Glass Sponge', 'sea_pen': 'Sea Pen',
         'ember_rock': 'Ember Rock', 'drowned_stone': 'Drowned Stone', 'drowned_rune': 'Drowned Rune', 'sleeper_altar': "Sleeper's Altar"}
FLAT = {'sea_fan': 0, 'anemone': 6, 'whip_coral': 0, 'glass_sponge': 5, 'sea_pen': 12}
for n in NAMES:
    if n == 'sleeper_altar':
        out(ASSETS / f'models/block/{n}.json', altar(False)); out(ASSETS / f'models/block/{n}_star.json', altar(True))
        out(ASSETS / f'blockstates/{n}.json', {'variants': {'star=false': {'model': t + n}, 'star=true': {'model': t + n + '_star'}}})
    else:
        out(ASSETS / f'models/block/{n}.json', cross(n, FLAT[n]) if n in FLAT else cube(n, {'ember_rock': 9, 'drowned_rune': 8}.get(n, 0)))
        turns = (0, 90, 180, 270) if n in ('ember_rock',) else (0,)
        out(ASSETS / f'blockstates/{n}.json', {'variants': {'': [{'model': t + n, **({'y': y} if y else {})} for y in turns] if len(turns) > 1 else {'model': t + n}}})
        out(DATA / f'lanternring/loot_table/blocks/{n}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
            'entries': [{'type': 'minecraft:item', 'name': f'lanternring:{n}'}]}]})
    if n in FLAT: out(ASSETS / f'models/item/{n}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': t + n}})
    out(ASSETS / f'items/{n}.json', {'model': {'type': 'minecraft:model', 'model': f'lanternring:{"item" if n in FLAT else "block"}/{n}'}})
out(ASSETS / 'models/item/deep_star.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'lanternring:item/deep_star'}})
out(ASSETS / 'items/deep_star.json', {'model': {'type': 'minecraft:model', 'model': 'lanternring:item/deep_star'}})

tag = DATA / 'minecraft/tags/block/mineable/pickaxe.json'
pick = json.loads(tag.read_text())
pick['values'] += [x for x in ('lanternring:ember_rock', 'lanternring:drowned_stone', 'lanternring:drowned_rune') if x not in pick['values']]
tag.write_text(json.dumps(pick), encoding='utf-8')

# ---- eggs -----------------------------------------------------------------------------------------------------------------
c = lambda h: hexc(h)[:3]
EGGS = {'manta': ('Manta Ray', c('#26304a'), c('#d6dee6')), 'hatchetfish': ('Hatchetfish', c('#a8b6c6'), c('#60d6ff')), 'lions_mane': ("Lion's Mane Jellyfish", c('#a8412f'), c('#f0d2b0')),
        'glow_mosasaur': ('Glowing Mosasaur', c('#142434'), c('#40f6d6')), 'megalodon': ('Megalodon', c('#55708e'), c('#8fd0ff')), 'angler': ('Anglerfish', c('#3a2b2b'), c('#96ffd6')),
        'gulper': ('Gulper Eel', c('#1c1b28'), c('#ff82dc')), 'isopod': ('Giant Isopod', c('#9a8a9c'), c('#5c5068')), 'vent_crab': ('Vent Crab', c('#d8cfc4'), c('#e0452c')),
        'reef_crab': ('Reef Crab', c('#93503c'), c('#7f8f52')), 'wreck_crab': ('Wreck Crab', c('#7a6548'), c('#3f6a34')), 'kraken': ('Kraken', c('#a0342a'), c('#e8d8c8'))}
lang = {f'block.lanternring.{k}': v for k, v in NAMES.items()}
lang |= {'item.lanternring.deep_star': 'Deep Star', 'biome.lanternring.sunlit_reef': 'Sunlit Reef', 'biome.lanternring.glowing_garden': 'Glowing Garden',
         'biome.lanternring.ship_graveyard': 'Ship Graveyard', 'biome.lanternring.ember_floor': 'Ember Floor'}
for k, (title, base, spot) in EGGS.items():
    gen_mob_eggs.egg(base, spot).save(ASSETS / f'textures/item/{k}_spawn_egg.png')
    out(ASSETS / f'models/item/{k}_spawn_egg.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'lanternring:item/{k}_spawn_egg'}})
    out(ASSETS / f'items/{k}_spawn_egg.json', {'model': {'type': 'minecraft:model', 'model': f'lanternring:item/{k}_spawn_egg'}})
    lang |= {f'entity.lanternring.{k}': title, f'item.lanternring.{k}_spawn_egg': title + ' Spawn Egg'}

# ---- sounds list -------------------------------------------------------------------------------------------------------------
SOUNDS = {'pressure': (1, None), 'drop': (1, None), 'far_call': (2, 'Something calls, far off'), 'whisper': (1, 'Whispers'), 'creak': (2, 'Timbers creak'), 'snap': (2, 'Jaws snap'),
          'slam': (1, 'The sea floor jumps'), 'sting': (1, 'Jellyfish stings'), 'megalodon': (2, 'Megalodon rumbles'), 'kraken': (2, 'Kraken groans'), 'mosasaur': (2, 'Mosasaur sings'),
          'angler': (2, 'Anglerfish clicks'), 'gulper': (2, 'Gulper eel gulps'), 'jelly': (2, 'Jellyfish chimes'), 'crab': (2, 'Claws click'), 'vent': (1, 'Vent roars'), 'stir': (1, 'Something turns over')}
f = ASSETS / 'sounds.json'
s = json.loads(f.read_text(encoding='utf-8'))
for k, (n, sub) in SOUNDS.items():
    far = {'attenuation_distance': 64} if k in ('megalodon', 'kraken', 'mosasaur', 'slam', 'stir', 'far_call') else {}
    s['sea.' + k] = {'sounds': [{'name': f'lanternring:sea/{k}{i + 1 if n > 1 else ""}', **far} for i in range(n)], **({'subtitle': f'subtitles.lanternring.sea.{k}'} if sub else {})}
    if sub: lang[f'subtitles.lanternring.sea.{k}'] = sub
f.write_text(json.dumps(s, indent=2) + '\n', encoding='utf-8', newline='\n')

lf = ASSETS / 'lang/en_us.json'
raw = lf.read_text(encoding='utf-8')
new = {k: v for k, v in lang.items() if k not in json.loads(raw)}
if new:
    lf.write_text(raw.rstrip()[:-1].rstrip() + ',\n' + ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v)}' for k, v in new.items()) + '\n}\n', encoding='utf-8', newline='\n')
    json.loads(lf.read_text(encoding='utf-8'))


# ---- loot --------------------------------------------------------------------------------------------------------------------
def item(i, w=1, lo=1, hi=None):
    e = {'type': 'minecraft:item', 'name': i if ':' in i else 'minecraft:' + i, 'weight': w}
    if (hi or lo) > 1: e['modifier'] = {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': lo, 'max': hi or lo}}
    return e


def table(path, kind, *pools):
    out(DATA / f'lanternring/loot_table/{path}.json', {'type': 'minecraft:' + kind, 'pools': [{'rolls': rolls if isinstance(rolls, int) else {'type': 'minecraft:uniform', 'min': rolls[0], 'max': rolls[1]}, 'entries': e} for rolls, e in pools]})


empty = lambda w: {'type': 'minecraft:empty', 'weight': w}
table('chests/sunken_ship', 'chest', ((4, 7), [item('gold_ingot', 12, 1, 5), item('iron_ingot', 14, 2, 6), item('emerald', 8, 1, 4), item('lapis_lazuli', 8, 2, 8), item('compass', 4), item('spyglass', 3), item('gold_nugget', 10, 4, 12), item('map', 4), item('paper', 8, 2, 8)]),
      (1, [item('diamond', 5, 1, 3), item('golden_apple', 3), item('trident', 1), item('nautilus_shell', 6, 1, 2), empty(6)]))
table('chests/drowned_ruins', 'chest', ((4, 6), [item('prismarine_shard', 12, 3, 9), item('prismarine_crystals', 12, 3, 9), item('gold_ingot', 8, 1, 4), item('nautilus_shell', 7, 1, 3), item('sponge', 4, 1, 3), item('emerald', 7, 1, 5)]),
      (1, [item('heart_of_the_sea', 3), item('diamond', 4, 1, 3), item('golden_apple', 3), empty(4)]))
table('chests/sea_grotto', 'chest', ((5, 8), [item('lanternring:lantern_crystal', 10, 2, 6), item('amethyst_shard', 8, 3, 9), item('emerald', 8, 2, 6), item('diamond', 5, 1, 3), item('glow_berries', 8, 3, 8), item('bread', 8, 2, 5), item('torch', 8, 4, 12)]),
      (1, [item('heart_of_the_sea', 2), item('enchanted_golden_apple', 1), item('golden_apple', 4), empty(3)]))
table('chests/drowned_gate', 'chest', ((5, 8), [item('diamond', 10, 2, 6), item('netherite_scrap', 5, 1, 3), item('gold_block', 6, 1, 4), item('echo_shard', 6, 1, 4), item('heart_of_the_sea', 5), item('experience_bottle', 8, 6, 16), item('enchanted_golden_apple', 2)]),
      (1, [item('netherite_ingot', 2), item('trident', 2), item('conduit', 3)]))
for k, e in {'angler': [item('glow_ink_sac', 1, 1, 3)], 'gulper': [item('ink_sac', 1, 1, 2)], 'hatchetfish': [item('cod', 3), item('prismarine_crystals', 1)], 'manta': [item('cod', 1, 1, 3)],
             'lions_mane': [item('slime_ball', 1, 1, 4)], 'glow_mosasaur': [item('glow_ink_sac', 1, 4, 9)], 'megalodon': [item('prismarine_shard', 1, 6, 14)], 'isopod': [item('bone_meal', 1, 1, 2)],
             'vent_crab': [item('magma_cream', 1), empty(2)], 'reef_crab': [item('cod', 1, 2, 4)], 'wreck_crab': [item('gold_ingot', 1, 3, 9)], 'kraken': [item('ink_sac', 1, 8, 20)]}.items():
    pools = [(1, e)]
    if k in ('megalodon', 'glow_mosasaur', 'wreck_crab', 'kraken'): pools.append((1, [item('nautilus_shell', 2, 1, 3), item('diamond', 1, 1, 3)]))
    if k == 'kraken': pools.append((1, [item('heart_of_the_sea')]))
    table('entities/' + k, 'entity', *pools)

# ---- the finds ----------------------------------------------------------------------------------------------------------------
L = lambda *n: ['lanternring:' + x for x in n]
FINDS = {'sunken_ship': (L('ship_graveyard', 'twilight_sea', 'abyssal_plain'), 20, 8, 71130131), 'drowned_ruins': (L('twilight_sea', 'glowing_garden'), 18, 7, 71130132),
         'sea_grotto': (L('twilight_sea', 'glowing_garden', 'abyssal_plain', 'ship_graveyard'), 16, 6, 71130133), 'drowned_gate': (L('vent_trench', 'ember_floor'), 12, 5, 71130134)}
for k, (biomes, spacing, apart, salt) in FINDS.items():
    out(DATA / f'lanternring/worldgen/structure/{k}.json', {'type': 'lanternring:sea', 'kind': k, 'biomes': biomes, 'spawn_overrides': {}, 'step': 'underground_structures' if k == 'sea_grotto' else 'surface_structures'})
    out(DATA / f'lanternring/worldgen/structure_set/{k}.json', {'placement': {'type': 'minecraft:random_spread', 'salt': salt, 'separation': apart, 'spacing': spacing}, 'structures': [{'structure': 'lanternring:' + k, 'weight': 1}]})
print('assets written')
