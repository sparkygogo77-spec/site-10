"""Writes the Deep seas world generation json (data/lanternring/worldgen, the default world preset, biome tags).

    python tools/deepseas_worldgen.py <minecraft-common.jar>

Everything starts from vanilla's own files in that jar, so land keeps vanilla's shape for a seed; only the open sea is
pushed down and given slopes, canyons, hills, seamounts and trenches. Tune the numbers here, never in the json.
"""
import json, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/resources/data'
JAR = zipfile.ZipFile(sys.argv[1])


def van(path):
    return json.loads(JAR.read('data/minecraft/worldgen/' + path + '.json'))


def out(path, data, ns='lanternring'):
    f = ROOT / ns / (path + '.json')
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(data, indent='\t') + '\n', encoding='utf-8', newline='\n')


# ---- Sea floor -----------------------------------------------------------------------------------------------------
def add(*a):
    r = a[0]
    for b in a[1:]:
        r = {'type': 'minecraft:add', 'left': r, 'right': b}
    return r


def mul(a, b):
    return {'type': 'minecraft:mul', 'left': a, 'right': b}


def spline(coord, points):
    """points: (location, blocks up or down). Sorted here: the game reads points from low to high and gives nonsense otherwise."""
    return {'type': 'minecraft:spline', 'spline': {'coordinate': coord, 'points': [
        {'location': x, 'value': v, 'derivative': 0.0} for x, v in sorted(points)]}}


def noise(name, octave, octaves, scale, amps):
    """A 2D noise; its largest waves are about 2^-octave / scale blocks wide."""
    out(f'worldgen/noise/{name}', {'base_octave': octave, 'octave_count': octaves, 'amplitude_modifiers': amps, 'base_amplitude': 1.0})
    out(f'worldgen/density_function/sea/{name}', {'type': 'minecraft:cache', 'input': {
        'type': 'minecraft:noise', 'noise': f'lanternring:{name}', 'xz_scale': scale, 'y_scale': 0.0,
        'shift_x': 'minecraft:shift_x', 'shift_z': 'minecraft:shift_z'}})
    return f'lanternring:sea/{name}'


CONT = 'minecraft:overworld/continents'
trench = noise('sea_trench', -9, 4, 0.45, [1.0, 0.5, 0.25, 0.1])
mounts = noise('sea_mounts', -8, 3, 0.7, [1.0, 0.45, 0.2])
hills = noise('sea_hills', -6, 4, 0.6, [1.0, 0.6, 0.4, 0.2])
canyon = noise('sea_canyon', -8, 3, 0.8, [1.0, 0.4, 0.2])
absolute = lambda n: {'type': 'minecraft:abs', 'input': n}

# Extra height in blocks on top of vanilla's sea (48 on the shelf, 35 in its deep ocean).
slope = spline(CONT, [(-0.25, 0), (-0.32, -7), (-0.41, -30), (-0.49, -43), (-0.60, -44), (-1.00, -46), (-1.07, 0)])
open_sea = spline(CONT, [(-0.39, 0), (-0.49, 1), (-1.00, 1), (-1.05, 0)])
on_slope = spline(CONT, [(-0.26, 0), (-0.35, 1), (-0.43, 1), (-0.51, 0)])
rolling = mul(hills, 9.0)
seamount = spline(mounts, [(0.30, 0), (0.40, 12), (0.50, 44), (0.60, 74), (0.74, 92), (0.90, 80)])
trench_cut = spline(absolute(trench), [(0.0, -42), (0.022, -38), (0.05, -14), (0.085, -3), (0.13, 0)])
canyon_cut = spline(absolute(canyon), [(0.0, -20), (0.03, -14), (0.07, -3), (0.12, 0)])
drop = add(slope, mul(open_sea, add(rolling, seamount, trench_cut)), mul(on_slope, canyon_cut))
out('worldgen/density_function/sea/floor_drop', {'type': 'minecraft:cache', 'input': drop})

offset = van('density_function/overworld/offset')
raw = add(offset['input']['second'], mul('lanternring:sea/floor_drop', 1 / 128))
# Never lower than about y -50: the world's floor needs room under it.
offset['input']['second'] = {'type': 'minecraft:clamp', 'input': raw, 'min': -1.39, 'max': 10.0}
out('worldgen/density_function/overworld/offset', offset)

MOVED = ['offset', 'depth', 'sloped_cheese', 'final_density', 'preliminary_surface_level', 'chunk_surface_level']


def ours(data):
    s = json.dumps(data)
    for m in MOVED:
        s = s.replace(f'"minecraft:overworld/{m}"', f'"lanternring:overworld/{m}"')
    return json.loads(s)


for m in MOVED[1:]:
    out(f'worldgen/density_function/overworld/{m}', ours(van(f'density_function/overworld/{m}')))
settings = ours(van('noise_settings/overworld'))
settings['material_rule'] = 'lanternring:overworld'
out('worldgen/noise_settings/overworld', settings)

normal = van('world_preset/normal')
vanilla_preset = json.loads(json.dumps(normal))
gen = normal['dimensions']['minecraft:overworld']['generator']
gen['settings'] = 'lanternring:overworld'
gen['biome_source'] = {'type': 'lanternring:deep_seas'}
out('worldgen/world_preset/normal', normal, 'minecraft')
out('worldgen/world_preset/vanilla_seas', vanilla_preset)
out('tags/worldgen/world_preset/normal', {'values': ['lanternring:vanilla_seas']}, 'minecraft')


# ---- Ground --------------------------------------------------------------------------------------------------------
def block(b):
    b = b if ':' in b else 'minecraft:' + b
    return {'type': 'minecraft:block', 'result_state': b}


def seq(*r):
    return {'type': 'minecraft:sequence', 'sequence': list(r)}


def when(cond, then):
    return {'type': 'minecraft:condition', 'if_true': cond, 'then_run': then}


def patch(lo, hi, then, n='minecraft:surface'):
    return when({'type': 'minecraft:noise_threshold', 'noise': n, 'min_threshold': lo, 'max_threshold': hi}, then)


FLOOR, UNDER, DRY = 'minecraft:on_floor', 'minecraft:under_floor', 'minecraft:not_underwater'
grass = lambda wet='dirt': seq(when(DRY, block('grass_block')), block(wet))


def biome(name, top, under):
    return when({'type': 'minecraft:biome', 'biome_is': 'lanternring:' + name}, seq(when(FLOOR, top), when(UNDER, under)))


pool = when({'type': 'minecraft:y_above', 'anchor': {'absolute': 62}, 'surface_depth_multiplier': 0, 'add_stone_depth': False},
            when({'type': 'minecraft:not', 'invert': {'type': 'minecraft:y_above', 'anchor': {'absolute': 63}, 'surface_depth_multiplier': 0,
                                                      'add_stone_depth': False}},
                 patch(0.0, 1e9, block('water'), 'minecraft:surface_swamp')))
surface = seq(
    biome('kelp_cathedral', seq(patch(-9, -0.35, block('stone')), patch(-0.35, -0.2, block('mossy_cobblestone')),
                                patch(0.3, 9, block('sand')), block('gravel')), seq(patch(0.3, 9, block('sandstone')), block('stone'))),
    biome('twilight_sea', seq(patch(-9, -0.4, block('tuff')), patch(-0.1, 0.05, block('clay')), patch(0.35, 9, block('stone')),
                              block('gravel')), block('tuff')),
    biome('abyssal_plain', seq(patch(-9, -0.45, block('tuff')), patch(-0.12, 0.0, block('gravel')), patch(0.25, 0.42, block('clay')),
                               block('mud')), block('mud')),
    biome('vent_trench', seq(patch(-9, -0.3, block('blackstone')), patch(-0.05, 0.12, block('tuff')), patch(0.4, 9, block('gravel')),
                             block('smooth_basalt')), block('basalt')),
    # 🐋 Deep life: the lit shallows and three bold places.
    biome('sunlit_reef', seq(patch(-9, -0.45, block('calcite')), patch(0.42, 0.6, block('gravel')), patch(-0.1, 0.0, block('coarse_dirt')), block('sand')),
          seq(patch(-9, -0.3, block('stone')), block('sandstone'))),
    biome('glowing_garden', seq(patch(-9, -0.42, block('dark_prismarine')), patch(-0.42, -0.25, block('prismarine')), patch(0.1, 0.3, block('moss_block')),
                                patch(0.5, 9, block('clay')), block('mud')), seq(patch(-9, -0.2, block('tuff')), block('mud'))),
    biome('ship_graveyard', seq(patch(-9, -0.5, block('tuff')), patch(-0.2, -0.05, block('soul_sand')), patch(0.2, 0.5, block('gravel')), patch(0.7, 9, block('coarse_dirt')),
                                block('mud')), block('mud')),
    biome('ember_floor', seq(patch(-0.045, 0.045, block('lanternring:ember_rock')), patch(-9, -0.4, block('blackstone')), patch(0.3, 0.36, block('lanternring:ember_rock')),
                             patch(0.5, 9, block('gravel')), block('smooth_basalt')), block('basalt')),
    biome('mammoth_steppe', seq(patch(-0.75, -0.5, seq(when(DRY, block('coarse_dirt')), block('gravel'))), patch(0.6, 0.8, block('gravel')),
                                grass('gravel')), block('dirt')),
    biome('redwood_giants', seq(patch(-9, -0.15, seq(when(DRY, block('podzol')), block('dirt'))), patch(0.35, 0.6, seq(when(DRY, block('moss_block')), block('dirt'))),
                                patch(0.0, 0.15, block('coarse_dirt')), grass()), block('dirt')),
    biome('basalt_coast', seq(patch(-9, -0.5, block('basalt')), patch(0.55, 9, block('gravel')), patch(0.16, 0.34, seq(when(DRY, block('moss_block')), block('lanternring:black_sand'))), patch(-0.2, -0.12, block('tuff')),
                              block('lanternring:black_sand')),
          seq(patch(-9, -0.2, block('basalt')), block('blackstone'))),
    biome('glow_marsh', seq(pool, patch(-9, -0.35, block('mud')), patch(0.4, 0.7, seq(when(DRY, block('moss_block')), block('mud'))), grass('mud')),
          seq(patch(-9, 0, block('mud')), block('dirt'))),
    biome('shard_fields', seq(patch(-0.2, -0.05, block('calcite')), patch(0.5, 0.62, block('calcite')), patch(0.62, 9, block('tuff')), grass('gravel')),
          seq(patch(0.4, 9, block('calcite')), block('dirt'))),
)
out('worldgen/material_rule/sea_and_land', surface)
rule = van('material_rule/overworld')
for step in rule['sequence']:
    if isinstance(step, dict) and step.get('then_run') == 'minecraft:overworld/surface':
        step['then_run'] = seq('lanternring:sea_and_land', 'minecraft:overworld/surface')
assert 'lanternring:sea_and_land' in json.dumps(rule)
out('worldgen/material_rule/overworld', rule)


# ---- Features ------------------------------------------------------------------------------------------------------
def landmark(kind):
    return {'type': 'lanternring:landmark', 'kind': kind}


def simple(*weighted, water=False):
    """One block, or a mix: ('id', weight)."""
    def state(b):
        b = b if ':' in b else 'minecraft:' + b
        wet = {'properties': {'waterlogged': 'true' if water else 'false'}} if b.startswith('lanternring:') else {}
        return {'id': b, **wet}
    if len(weighted) == 1:
        return {'type': 'minecraft:simple_block', 'to_place': state(weighted[0][0])}
    return {'type': 'minecraft:simple_block', 'to_place': {'type': 'minecraft:weighted', 'entries': [
        {'data': state(b), 'weight': w} for b, w in weighted]}}


def spot(count=None, rare=None, height='OCEAN_FLOOR', dry=False):
    p = []
    if count: p.append({'type': 'minecraft:count', 'count': count})
    if rare: p.append({'type': 'minecraft:rarity_filter', 'chance': rare})
    p.append({'type': 'minecraft:in_square'})
    if dry: p.append({'type': 'minecraft:surface_water_depth_filter', 'max_water_depth': 0})
    p += [{'type': 'minecraft:heightmap', 'heightmap': height}, {'type': 'minecraft:biome'}]
    return p


def patches(clumps, tries, spread, water=False, rare=None):
    """Clumps of small things, each clump of {tries} around its middle."""
    tri = lambda n: {'type': 'minecraft:trapezoid', 'min': -n, 'max': n, 'plateau': 0}
    return spot(clumps, rare) + [{'type': 'minecraft:count', 'count': tries},
                                 {'type': 'minecraft:offset', 'x': tri(spread), 'y': tri(0), 'z': tri(spread)},
                                 {'type': 'minecraft:heightmap', 'heightmap': 'OCEAN_FLOOR'},
                                 {'type': 'minecraft:block_predicate_filter', 'predicate': {'type': 'minecraft:matching_blocks',
                                                                                            'blocks': 'minecraft:water'} if water else
                                  {'type': 'minecraft:matching_block_tag', 'tag': 'minecraft:air'}}]


# name: (step, feature, placement). Order here is the order everywhere (the game needs one order for all biomes).
FEATURES = {
    'sea_spire': (2, landmark('sea_spire'), spot(1)),
    'sea_arch': (2, landmark('sea_arch'), spot(rare=7)),
    'black_smoker': (2, landmark('black_smoker'), spot(rare=2)),
    'basalt_stack': (2, landmark('basalt_stack'), spot(rare=3)),
    'boulder': (2, landmark('boulder'), spot(rare=3, dry=True)),
    'crystal_cluster': (2, landmark('crystal_cluster'), spot(rare=2, dry=True)),
    'whale_fall': (2, landmark('whale_fall'), spot(rare=28)),
    'abyss_rock': (2, landmark('boulder'), spot(rare=3)),
    'mammoth_bones': (2, landmark('mammoth_bones'), spot(rare=60, dry=True)),
    'fallen_redwood': (9, landmark('fallen_redwood'), spot(rare=7, dry=True)),
    'redwood': (9, landmark('redwood'), spot(2, dry=True)),
    'young_redwood': (9, landmark('young_redwood'), spot(1, dry=True)),
    'glow_cap': (9, landmark('glow_cap'), spot(4, dry=True)),
    'giant_kelp': (9, landmark('giant_kelp'), spot(7)),
    'sea_bones': (2, landmark('sea_bones'), spot(rare=34)),
    'hulk': (2, landmark('hulk'), spot(rare=3)),
    'hulk_far': (2, landmark('hulk'), spot(rare=40)),
    'whale_fall_near': (2, landmark('whale_fall'), spot(rare=12)),
    'black_smoker_far': (2, landmark('black_smoker'), spot(rare=6)),
    'ember_spire': (2, landmark('ember_spire'), spot(rare=2)),
    'riser_vent': (2, landmark('riser_vent'), spot(rare=14)),
    'coral_head': (9, landmark('coral_head'), spot(3)),
    'glow_coral': (9, landmark('glow_coral'), spot(2)),
    'reef_garden': (9, simple(('lanternring:sea_fan', 5), ('lanternring:anemone', 2), ('seagrass', 9), water=True), patches(4, 22, 6, water=True)),
    'reef_kelp': (9, {'type': 'minecraft:kelp'}, spot(rare=2)),
    'whip_corals': (9, simple(('lanternring:whip_coral', 4), ('lanternring:glass_sponge', 2), ('lanternring:sea_fan', 1), water=True), patches(1, 16, 5, water=True, rare=2)),
    'sea_pens': (9, simple(('lanternring:sea_pen', 1), water=True), patches(1, 10, 5, water=True, rare=3)),
    'sponge_field': (9, simple(('lanternring:glass_sponge', 3), ('lanternring:sea_pen', 1), water=True), patches(1, 14, 6, water=True, rare=4)),
    'garden_floor': (9, simple(('lanternring:glow_polyp', 4), ('lanternring:sea_pen', 3), ('lanternring:anemone', 2), ('lanternring:whip_coral', 1), ('seagrass', 3), water=True), patches(5, 18, 7, water=True)),
    'lantern_stalk': (9, landmark('lantern_stalk'), spot(rare=2)),
    'sea_meadow': (9, {'type': 'minecraft:simple_block', 'to_place': {'id': 'minecraft:seagrass'}}, patches(2, 40, 7, water=True)),
    'deep_polyps': (9, simple(('lanternring:glow_polyp', 1), water=True), patches(1, 9, 4, water=True, rare=2)),
    'trench_worms': (9, simple(('lanternring:tube_worms', 3), ('lanternring:glow_polyp', 1), water=True), patches(1, 18, 4, water=True)),
    'steppe_grass': (9, simple(('short_dry_grass', 5), ('short_grass', 9), ('tall_dry_grass', 3), ('bush', 1)), patches(9, 22, 7)),
    'steppe_heather': (9, simple(('lanternring:heather', 8), ('short_grass', 1)), patches(1, 70, 6, rare=2)),
    'redwood_floor': (9, simple(('fern', 10), ('leaf_litter', 5), ('brown_mushroom', 1), ('sweet_berry_bush', 1)), patches(7, 20, 7)),
    'coast_scrub': (9, simple(('short_dry_grass', 3), ('dead_bush', 1)), patches(1, 8, 5, rare=2)),
    'marsh_glow': (9, simple(('lanternring:glow_polyp', 1), ('firefly_bush', 3), ('short_grass', 8), ('fern', 3)), patches(5, 18, 6)),
    'shard_grass': (9, simple(('short_grass', 10), ('lanternring:crystal_bud', 2), ('tall_dry_grass', 1)), patches(5, 18, 7)),
}
for name, (_, feature, placement) in FEATURES.items():
    out(f'worldgen/feature/{name}', feature)
    out(f'worldgen/placed_feature/{name}', {'feature': f'lanternring:{name}', 'placement': placement})


# ---- Biomes --------------------------------------------------------------------------------------------------------
def make(name, base, drop=(), features=(), effects=None, attributes=None, spawns=None, **climate):
    b = van('biome/' + base)
    b['features'] = [[f for f in step if f.split(':')[1] not in drop] for step in b['features']]
    while len(b['features']) < 11: b['features'].append([])
    for f, (step, _, _) in FEATURES.items():
        if f in features: b['features'][step].append('lanternring:' + f)
    assert set(features) <= set(FEATURES)
    b['effects'] = {**b.get('effects', {}), **(effects or {})}
    for k, v in (attributes or {}).items(): b['attributes']['minecraft:' + k] = v
    by = b['attributes']['minecraft:gameplay/natural_mob_spawns']['argument']['spawns_by_category']
    for category, mobs in (spawns or {}).items():
        by[category] = [{'type': t if ':' in t else 'minecraft:' + t, 'weight': w, 'count': {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi}}
                        for t, w, lo, hi in mobs]
    b.update(climate)
    out('worldgen/biome/' + name, b)


# Who lives at each depth: (kind, weight, least, most). The rules of each one (how deep, how much room, how far apart) are in SeaMobs.spawns.
DROWNED = ('drowned', 5, 1, 1)
TWILIGHT_LIFE = {
    'water_ambient': [('lanternring:hatchetfish', 20, 6, 12)], 'underground_water_creature': [('glow_squid', 12, 2, 4), ('lanternring:isopod', 5, 1, 2)],
    'water_creature': [('lanternring:lions_mane', 9, 1, 2), ('lanternring:glow_mosasaur', 2, 1, 1), ('squid', 5, 2, 4), ('nautilus', 2, 1, 1)],
    'monster': [('lanternring:megalodon', 12, 1, 1), ('lanternring:angler', 3, 1, 1), DROWNED]}
MIDNIGHT_LIFE = {
    'water_ambient': [('lanternring:hatchetfish', 14, 4, 9)], 'underground_water_creature': [('lanternring:isopod', 14, 1, 4), ('glow_squid', 6, 1, 3)],
    'water_creature': [('lanternring:lions_mane', 2, 1, 1), ('nautilus', 2, 1, 1)],
    'monster': [('lanternring:angler', 14, 1, 2), ('lanternring:gulper', 10, 1, 1), ('lanternring:wreck_crab', 2, 1, 1), DROWNED]}
TRENCH_LIFE = {
    'water_ambient': [('lanternring:hatchetfish', 4, 3, 6)], 'underground_water_creature': [('lanternring:vent_crab', 18, 2, 5), ('lanternring:isopod', 6, 1, 2)],
    'water_creature': [('nautilus', 2, 1, 1)],
    'monster': [('lanternring:angler', 12, 1, 2), ('lanternring:gulper', 12, 1, 2), ('lanternring:kraken', 4, 1, 1)]}

times = lambda x: {'argument': x, 'modifier': 'multiply'}
snow = lambda kind, p: {'argument': [{'particle': {'type': 'minecraft:' + kind}, 'probability': p}], 'modifier': 'append'}
SEA_PLANTS = ('trees_water', 'flower_default', 'patch_grass_badlands', 'brown_mushroom_normal', 'red_mushroom_normal', 'patch_pumpkin',
              'patch_sugar_cane', 'patch_firefly_bush_near_water', 'seagrass_deep', 'kelp_cold', 'disk_sand', 'disk_clay', 'disk_gravel')

make('kelp_cathedral', 'deep_ocean', features=['giant_kelp', 'sea_meadow', 'sea_spire', 'coral_head'],
     effects={'water_color': '#2f7f8c'},
     attributes={'visual/water_fog_color': '#0d4a4a', 'visual/water_fog_end_distance': times(0.8)},
     spawns={'water_ambient': [('cod', 12, 4, 8), ('salmon', 8, 3, 5)], 'water_creature': [('dolphin', 2, 1, 2), ('squid', 2, 1, 3), ('nautilus', 3, 1, 1), ('lanternring:manta', 5, 1, 2), ('lanternring:reef_crab', 4, 1, 1)]})
make('twilight_sea', 'deep_ocean', SEA_PLANTS, ['sea_spire', 'sea_arch', 'deep_polyps', 'whip_corals', 'sea_pens', 'hulk_far', 'riser_vent'],
     effects={'water_color': '#2a56b0'},
     attributes={'visual/water_fog_color': '#0a3070', 'visual/water_fog_end_distance': times(1.0), 'visual/ambient_light_color': '#12233a',
                 'visual/ambient_particles': snow('white_ash', 0.004)},
     spawns={**TWILIGHT_LIFE})
make('abyssal_plain', 'deep_ocean', SEA_PLANTS, ['whale_fall', 'lantern_stalk', 'deep_polyps', 'abyss_rock', 'sea_bones', 'sponge_field', 'sea_pens', 'hulk_far', 'riser_vent'],
     effects={'water_color': '#1c3a86'},
     attributes={'visual/water_fog_color': '#041226', 'visual/water_fog_end_distance': times(2.4), 'visual/ambient_light_color': '#0d1a2c',
                 'visual/ambient_particles': snow('white_ash', 0.012)},
     spawns={**MIDNIGHT_LIFE})
make('vent_trench', 'deep_ocean', SEA_PLANTS, ['black_smoker', 'trench_worms', 'riser_vent', 'sea_pens'],
     effects={'water_color': '#18285c'},
     attributes={'visual/water_fog_color': '#140e16', 'visual/water_fog_end_distance': times(2.2), 'visual/ambient_light_color': '#1d1418',
                 'visual/ambient_particles': snow('ash', 0.02)},
     spawns={**TRENCH_LIFE})

# 🐋 Deep life ------------------------------------------------------------------------------------------------------------
make('sunlit_reef', 'lukewarm_ocean', SEA_PLANTS + ('kelp_warm', 'seagrass_normal', 'seagrass_warm', 'warm_ocean_vegetation'), ['coral_head', 'reef_garden', 'reef_kelp'],
     effects={'water_color': '#35b5d6'},
     attributes={'visual/water_fog_color': '#127a96', 'visual/water_fog_end_distance': times(1.35)},
     spawns={'water_ambient': [('tropical_fish', 25, 6, 8), ('cod', 6, 3, 6), ('pufferfish', 3, 1, 2)],
             'water_creature': [('dolphin', 3, 1, 2), ('squid', 2, 1, 2), ('lanternring:manta', 7, 1, 2), ('lanternring:reef_crab', 5, 1, 1), ('nautilus', 2, 1, 1)]})
make('glowing_garden', 'deep_ocean', SEA_PLANTS, ['glow_coral', 'garden_floor', 'sea_arch', 'riser_vent'],
     effects={'water_color': '#2a6fb0'},
     attributes={'visual/water_fog_color': '#0a4a6a', 'visual/water_fog_end_distance': times(1.3), 'visual/ambient_light_color': '#16364a',
                 'visual/ambient_particles': snow('warped_spore', 0.006)},
     spawns={**TWILIGHT_LIFE, 'water_creature': [('lanternring:lions_mane', 6, 1, 2), ('lanternring:glow_mosasaur', 6, 1, 1), ('lanternring:reef_crab', 4, 1, 1), ('squid', 2, 1, 3)]})
make('ship_graveyard', 'deep_ocean', SEA_PLANTS, ['hulk', 'whale_fall_near', 'sea_bones', 'sponge_field', 'deep_polyps', 'riser_vent'],
     effects={'water_color': '#1f4a6e'},
     attributes={'visual/water_fog_color': '#07202c', 'visual/water_fog_end_distance': times(2.2), 'visual/ambient_light_color': '#10222a',
                 'visual/ambient_particles': snow('white_ash', 0.014)},
     spawns={**MIDNIGHT_LIFE, 'monster': MIDNIGHT_LIFE['monster'] + [('lanternring:wreck_crab', 10, 1, 1)]})
make('ember_floor', 'deep_ocean', SEA_PLANTS, ['ember_spire', 'black_smoker_far', 'trench_worms', 'riser_vent'],
     effects={'water_color': '#3a2238'},
     attributes={'visual/water_fog_color': '#1c0d0a', 'visual/water_fog_end_distance': times(2.6), 'visual/ambient_light_color': '#2a1612',
                 'visual/ambient_particles': snow('ash', 0.03)},
     spawns={**TRENCH_LIFE, 'monster': [('lanternring:kraken', 12, 1, 1), ('lanternring:angler', 8, 1, 2), ('lanternring:gulper', 6, 1, 1)]})

make('mammoth_steppe', 'plains', ('patch_tall_grass_2', 'trees_plains', 'patch_grass_plain', 'patch_bush', 'patch_pumpkin'),
     ['boulder', 'mammoth_bones', 'steppe_grass', 'steppe_heather'],
     effects={'grass_color': '#b3a65c', 'foliage_color': '#8f9a4e', 'dry_foliage_color': '#b08a4a', 'water_color': '#4a7fae'},
     attributes={'visual/sky_color': '#9dbfe8', 'visual/fog_color': '#d6dfe6'},
     spawns={'creature': [('lanternring:mammoth', 8, 2, 4), ('horse', 5, 2, 5), ('sheep', 8, 2, 4), ('rabbit', 5, 2, 3), ('wolf', 3, 2, 4)]},
     temperature=0.25, downfall=0.3)
make('redwood_giants', 'old_growth_pine_taiga', ('trees_old_growth_pine_taiga', 'patch_dead_bush'),
     ['fallen_redwood', 'redwood', 'young_redwood', 'redwood_floor', 'boulder'],
     effects={'grass_color': '#5f8f45', 'foliage_color': '#4f7f3c', 'water_color': '#3f7f9a'},
     attributes={'visual/sky_color': '#a9c6dc', 'visual/fog_color': '#c3d2d0'}, temperature=0.5, downfall=0.9)
make('basalt_coast', 'beach', ('flower_default', 'patch_grass_badlands', 'patch_pumpkin', 'disk_sand', 'disk_clay'),
     ['basalt_stack', 'coast_scrub'],
     effects={'grass_color': '#7f9a4a', 'water_color': '#1f8f9c'},
     attributes={'visual/sky_color': '#8fb4d8', 'visual/fog_color': '#c9d3da'}, temperature=0.8)
make('glow_marsh', 'swamp', ('trees_swamp',), ['glow_cap', 'marsh_glow'],
     effects={'grass_color': '#3f7a5c', 'foliage_color': '#3c7d60', 'water_color': '#2c8f84'},
     attributes={'visual/sky_color': '#7fa6b8', 'visual/fog_color': '#9cc2b6', 'visual/water_fog_color': '#0c3a36',
                 'visual/ambient_particles': snow('warped_spore', 0.004)})
make('shard_fields', 'savanna', ('trees_savanna', 'patch_tall_grass', 'patch_grass_savanna'), ['crystal_cluster', 'shard_grass'],
     effects={'grass_color': '#6fae6a', 'foliage_color': '#5f9f5c', 'water_color': '#3fae8e'},
     attributes={'visual/sky_color': '#8fc7c0', 'visual/fog_color': '#cfe6da'})

# ---- Tags: which vanilla things belong in ours -----------------------------------------------------------------------
L = lambda *n: ['lanternring:' + x for x in n]
SEA = L('kelp_cathedral', 'twilight_sea', 'abyssal_plain', 'vent_trench', 'sunlit_reef', 'glowing_garden', 'ship_graveyard', 'ember_floor')
LAND = L('mammoth_steppe', 'redwood_giants', 'basalt_coast', 'glow_marsh', 'shard_fields')
TAGS = {
    'is_overworld': SEA + LAND, 'is_ocean': SEA, 'is_taiga': L('redwood_giants'), 'is_forest': L('redwood_giants'), 'is_beach': L('basalt_coast'),
    'is_savanna': L('shard_fields'), 'spawns_cold_variant_farm_animals': L('mammoth_steppe'), 'allows_surface_slime_spawns': L('glow_marsh'),
    'has_structure/mineshaft': L('mammoth_steppe', 'glow_marsh', 'shard_fields'), 'has_structure/village_taiga': L('mammoth_steppe'),
    'has_structure/village_plains': L('shard_fields'), 'has_structure/pillager_outpost': L('mammoth_steppe'),
    'has_structure/swamp_hut': L('glow_marsh'), 'has_structure/trail_ruins': L('redwood_giants'), 'has_structure/trial_chambers': LAND,
    'has_structure/ruined_portal_standard': L('mammoth_steppe', 'shard_fields'), 'has_structure/ruined_portal_swamp': L('glow_marsh'),
    'has_structure/ocean_ruin_cold': L('kelp_cathedral', 'twilight_sea'), 'has_structure/ocean_ruin_warm': L('sunlit_reef'),
}
for tag, values in TAGS.items():
    assert f'data/minecraft/tags/worldgen/biome/{tag}.json' in JAR.namelist(), tag
    out('tags/worldgen/biome/' + tag, {'values': values}, 'minecraft')
print('written')
