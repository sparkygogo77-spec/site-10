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
    biome('mammoth_steppe', seq(patch(-0.75, -0.5, seq(when(DRY, block('coarse_dirt')), block('gravel'))), patch(0.6, 0.8, block('gravel')),
                                patch(0.22, 0.3, seq(when(DRY, block('coarse_dirt')), block('gravel'))), patch(1.2, 9, seq(when(DRY, block('snow_block')), block('gravel'))),
                                grass('gravel')), block('dirt')),
    biome('redwood_giants', seq(patch(-9, -0.15, seq(when(DRY, block('podzol')), block('dirt'))), patch(0.35, 0.6, seq(when(DRY, block('moss_block')), block('dirt'))),
                                patch(0.0, 0.15, block('coarse_dirt')), grass()), block('dirt')),
    # D: green headlands over black beaches. Above y 66 the tops are grass and moss with basalt showing through.
    biome('basalt_coast', seq(when({'type': 'minecraft:y_above', 'anchor': {'absolute': 66}, 'surface_depth_multiplier': 0, 'add_stone_depth': False},
                                   seq(patch(-9, -0.55, block('basalt')), patch(0.3, 0.5, seq(when(DRY, block('moss_block')), block('dirt'))), grass())),
                              patch(-9, -0.5, block('basalt')), patch(0.55, 9, block('gravel')), patch(0.16, 0.34, seq(when(DRY, block('moss_block')), block('lanternring:black_sand'))), patch(-0.2, -0.12, block('tuff')),
                              block('lanternring:black_sand')),
          seq(patch(-9, -0.2, block('basalt')), block('blackstone'))),
    biome('glow_marsh', seq(pool, patch(-9, -0.35, block('mud')), patch(0.4, 0.7, seq(when(DRY, block('moss_block')), block('mud'))), grass('mud')),
          seq(patch(-9, 0, block('mud')), block('dirt'))),
    biome('baobab_savanna', seq(patch(-0.62, -0.38, seq(when(DRY, block('red_sand')), block('sand'))), patch(0.28, 0.45, block('coarse_dirt')),
                                patch(0.7, 9, block('terracotta')), grass('red_sand')),
          seq(patch(-0.62, -0.38, block('red_sandstone')), block('dirt'))),
    # BONEYARD (16 Dec): six new places.
    biome('boneyard_plains', seq(patch(-0.7, -0.45, seq(when(DRY, block('coarse_dirt')), block('gravel'))), patch(0.34, 0.37, seq(when(DRY, block('bone_block')), block('gravel'))),
                                 patch(0.62, 0.8, seq(when(DRY, block('rooted_dirt')), block('dirt'))), patch(1.1, 9, block('sand')), grass('coarse_dirt')),
          seq(patch(-0.7, -0.45, block('gravel')), block('dirt'))),
    biome('salt_flats', seq(when({'type': 'minecraft:not', 'invert': DRY}, block('sand')), patch(-9, -0.6, block('sand')), patch(-0.18, -0.12, block('diorite')),
                            patch(0.18, 0.24, block('diorite')), patch(0.55, 0.9, block('smooth_quartz')), block('calcite')),
          seq(patch(-9, -0.6, block('sandstone')), block('calcite'))),
    biome('sulfur_springs', seq(patch(-0.5, -0.3, block('tuff')), patch(0.15, 0.4, seq(when(DRY, block('sulfur')), block('tuff'))),
                                patch(0.62, 0.78, block('yellow_terracotta')), patch(0.95, 9, block('coarse_dirt')), grass('tuff')),
          seq(patch(0.15, 0.4, block('sulfur')), block('tuff'))),
    biome('ashen_barrens', seq(patch(-9, -0.55, block('basalt')), patch(-0.2, -0.05, block('gravel')), patch(0.3, 0.42, block('blackstone')),
                               patch(0.8, 9, block('coarse_dirt')), block('light_gray_concrete_powder')),
          seq(patch(-9, -0.55, block('basalt')), block('tuff'))),
    biome('petrified_forest', seq(patch(-0.75, -0.45, seq(when(DRY, block('red_sand')), block('sand'))), patch(0.3, 0.42, block('coarse_dirt')),
                                  patch(0.85, 9, block('granite')), grass()),
          seq(patch(-0.75, -0.45, block('red_sandstone')), block('dirt'))),
    biome('cenote_karst', seq(patch(-0.6, -0.42, block('calcite')), patch(0.25, 0.5, seq(when(DRY, block('moss_block')), block('dirt'))),
                              patch(0.9, 9, block('rooted_dirt')), grass()),
          seq(patch(-0.6, -0.42, block('calcite')), block('dirt'))),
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


def survives(sapling):
    return [{'type': 'minecraft:block_predicate_filter', 'predicate': {'type': 'minecraft:would_survive', 'state': 'minecraft:' + sapling}}]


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
    'twilight_arch': (2, landmark('sea_arch'), spot(rare=3)),
    'sponge_reef': (2, landmark('sponge_reef'), spot(2)),
    'brine_pool': (2, landmark('brine_pool'), spot(rare=5)),
    'erratic': (2, landmark('erratic'), spot(rare=3, dry=True)),
    'causeway': (2, landmark('causeway'), spot(1)),
    'termite_mound': (2, landmark('termite_mound'), spot(rare=2, dry=True)),
    'kopje': (2, landmark('kopje'), spot(rare=5, dry=True)),
    'redwood_stump': (2, landmark('redwood_stump'), spot(rare=3, dry=True)),
    'black_smoker': (2, landmark('black_smoker'), spot(1)),
    'basalt_stack': (2, landmark('basalt_stack'), spot(rare=3)),
    'boulder': (2, landmark('boulder'), spot(rare=3, dry=True)),
    'whale_fall': (2, landmark('whale_fall'), spot(rare=10)),
    'abyss_rock': (2, landmark('boulder'), spot(rare=3)),
    'mammoth_bones': (2, landmark('mammoth_bones'), spot(rare=24, dry=True)),
    'fallen_redwood': (9, landmark('fallen_redwood'), spot(rare=7, dry=True)),
    'redwood': (9, landmark('redwood'), spot(2, dry=True)),
    'young_redwood': (9, landmark('young_redwood'), spot(2, dry=True)),
    # BIOMETEN2: jungle undergrowth between the giants (each giant keeps 12 blocks of room, so the floor is open but never bare).
    'redwood_bush': (9, 'minecraft:jungle_bush', spot(3, dry=True) + survives('oak_sapling')),
    'glow_cap': (9, landmark('glow_cap'), spot(4, dry=True)),
    'giant_kelp': (9, landmark('giant_kelp'), spot(7)),
    'lantern_stalk': (9, landmark('lantern_stalk'), spot(1)),
    'glass_sponge': (9, landmark('glass_sponge'), spot(2)),
    'driftwood': (9, landmark('driftwood'), spot(rare=3, dry=True)),
    'baobab': (9, landmark('baobab'), spot(rare=2, dry=True)),
    'steppe_larch': (9, 'minecraft:spruce', spot(rare=10, dry=True) + survives('spruce_sapling')),
    'sea_meadow': (9, {'type': 'minecraft:simple_block', 'to_place': {'id': 'minecraft:seagrass'}}, patches(2, 40, 7, water=True)),
    'deep_polyps': (9, simple(('lanternring:glow_polyp', 1), water=True), patches(1, 9, 4, water=True, rare=2)),
    'trench_worms': (9, simple(('lanternring:tube_worms', 3), ('lanternring:glow_polyp', 1), water=True), patches(1, 18, 4, water=True)),
    'steppe_grass': (9, simple(('short_dry_grass', 5), ('short_grass', 9), ('tall_dry_grass', 3), ('bush', 1)), patches(9, 22, 7)),
    'steppe_heather': (9, simple(('lanternring:heather', 8), ('short_grass', 1)), patches(1, 70, 6, rare=2)),
    'redwood_floor': (9, simple(('fern', 10), ('leaf_litter', 5), ('brown_mushroom', 1), ('sweet_berry_bush', 1)), patches(7, 20, 7)),
    'coast_scrub': (9, simple(('short_dry_grass', 3), ('dead_bush', 1)), patches(1, 8, 5, rare=2)),
    'marsh_glow': (9, simple(('lanternring:glow_polyp', 1), ('firefly_bush', 3), ('short_grass', 8), ('fern', 3)), patches(5, 18, 6)),
    'steppe_tussock': (9, simple(('tall_dry_grass', 6), ('tall_grass', 2), ('short_dry_grass', 3)), patches(6, 16, 6)),
    'steppe_flowers': (9, simple(('cornflower', 2), ('oxeye_daisy', 2), ('allium', 1)), patches(1, 14, 5, rare=3)),
    'steppe_frost': (9, simple(('snow', 1)), patches(1, 60, 6, rare=9)),
    'redwood_ferns': (9, simple(('large_fern', 6), ('fern', 4), ('moss_carpet', 3)), patches(9, 30, 7)),
    'redwood_azalea': (9, simple(('azalea', 2), ('flowering_azalea', 1)), patches(1, 6, 5, rare=2)),
    'twilight_grass': (9, simple(('tall_seagrass', 1), ('seagrass', 3)), patches(3, 20, 6, water=True)),
    'savanna_grass': (9, simple(('short_dry_grass', 6), ('tall_dry_grass', 5), ('short_grass', 3), ('bush', 1)), patches(8, 20, 7)),
    # BONEYARD (16 Dec)
    'bone_arch': (2, landmark('bone_arch'), spot(rare=3, dry=True)),
    'bone_litter': (2, landmark('bone_litter'), spot(2, dry=True)),
    'boneyard_bones': (2, landmark('mammoth_bones'), spot(rare=5, dry=True)),
    'salt_pillar': (2, landmark('salt_pillar'), spot(rare=2, dry=True)),
    'salt_pool': (2, landmark('salt_pool'), spot(rare=3, dry=True)),
    'sulfur_spring': (2, landmark('sulfur_spring'), spot(1, dry=True)),
    'ember_vent': (2, landmark('ember_vent'), spot(rare=2, dry=True)),
    'petrified_log': (2, landmark('petrified_log'), spot(rare=2, dry=True)),
    'cenote': (2, landmark('cenote'), spot(rare=2, dry=True)),
    'karst_tower': (2, landmark('karst_tower'), spot(rare=2, dry=True)),
    'ash_boulder': (2, landmark('boulder'), spot(rare=4, dry=True)),
    'charred_tree': (9, landmark('charred_tree'), spot(2, dry=True)),
    'petrified_trunk': (9, landmark('petrified_trunk'), spot(2, dry=True)),
    'petrified_oak': (9, 'minecraft:trees_savanna', spot(rare=6, dry=True) + survives('acacia_sapling')),
    'bone_grass': (9, simple(('short_dry_grass', 7), ('tall_dry_grass', 3), ('dead_bush', 1)), patches(7, 18, 6)),
    'salt_scrub': (9, simple(('dead_bush', 1), ('short_dry_grass', 2)), patches(1, 6, 5, rare=3)),
    'sulfur_grass': (9, simple(('short_dry_grass', 4), ('short_grass', 4), ('fern', 1)), patches(5, 14, 6)),
    'ash_scrub': (9, simple(('dead_bush', 3), ('short_dry_grass', 1)), patches(2, 6, 6)),
    'petrified_grass': (9, simple(('short_dry_grass', 6), ('short_grass', 4), ('tall_dry_grass', 2), ('bush', 1)), patches(8, 18, 7)),
    'cenote_ferns': (9, simple(('large_fern', 4), ('fern', 5), ('moss_carpet', 2), ('azalea', 1)), patches(5, 18, 6)),
}
for name, (_, feature, placement) in FEATURES.items():
    if isinstance(feature, str):   # a vanilla feature, placed our way
        out(f'worldgen/placed_feature/{name}', {'feature': feature, 'placement': placement})
        continue
    out(f'worldgen/feature/{name}', feature)
    out(f'worldgen/placed_feature/{name}', {'feature': f'lanternring:{name}', 'placement': placement})
for gone in ('shard_grass', 'crystal_cluster'):   # Shard Fields went (J: 3/10); the crystal blocks stay
    for kind in ('feature', 'placed_feature'):
        (ROOT / 'lanternring' / f'worldgen/{kind}/{gone}.json').unlink(missing_ok=True)
(ROOT / 'lanternring' / 'worldgen/biome/shard_fields.json').unlink(missing_ok=True)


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


times = lambda x: {'argument': x, 'modifier': 'multiply'}
snow = lambda kind, p: {'argument': [{'particle': {'type': 'minecraft:' + kind}, 'probability': p}], 'modifier': 'append'}
SEA_PLANTS = ('trees_water', 'flower_default', 'patch_grass_badlands', 'brown_mushroom_normal', 'red_mushroom_normal', 'patch_pumpkin',
              'patch_sugar_cane', 'patch_firefly_bush_near_water', 'seagrass_deep', 'kelp_cold', 'disk_sand', 'disk_clay', 'disk_gravel')

make('kelp_cathedral', 'deep_ocean', features=['abyss_rock', 'giant_kelp', 'sea_meadow', 'sea_spire'],
     effects={'water_color': '#2f7f8c'},
     attributes={'visual/water_fog_color': '#0d4a4a', 'visual/water_fog_end_distance': times(0.8)},
     spawns={'water_ambient': [('cod', 16, 6, 10), ('salmon', 8, 3, 5)], 'water_creature': [('dolphin', 3, 2, 4), ('squid', 3, 1, 3), ('nautilus', 5, 1, 1)]})
# E leads (6/10): a reef you can swim through, lit by pickles, arches on every skyline, marine snow falling, fish everywhere.
make('twilight_sea', 'deep_ocean', SEA_PLANTS, ['sea_spire', 'twilight_arch', 'sponge_reef', 'deep_polyps', 'twilight_grass'],
     effects={'water_color': '#2a56b0'},
     attributes={'visual/water_fog_color': '#0b3a86', 'visual/water_fog_end_distance': times(1.15), 'visual/ambient_light_color': '#1a3050',
                 'visual/ambient_particles': snow('white_ash', 0.009)},
     spawns={'underground_water_creature': [('glow_squid', 24, 3, 6)], 'water_ambient': [('cod', 10, 5, 9)],
             'water_creature': [('squid', 12, 2, 4), ('nautilus', 6, 1, 2), ('dolphin', 2, 2, 3)]})
# F: still soft and dark, but now there are glass sponges, brine lakes, lantern stalks everywhere and whales every few hundred blocks.
make('abyssal_plain', 'deep_ocean', SEA_PLANTS, ['brine_pool', 'whale_fall', 'abyss_rock', 'lantern_stalk', 'glass_sponge', 'deep_polyps'],
     effects={'water_color': '#1c3a86'},
     attributes={'visual/water_fog_color': '#06183a', 'visual/water_fog_end_distance': times(2.0), 'visual/ambient_light_color': '#13233c',
                 'visual/ambient_particles': snow('white_ash', 0.02)},
     spawns={'underground_water_creature': [('glow_squid', 36, 3, 6)], 'water_creature': [('nautilus', 8, 1, 2)]})
make('vent_trench', 'deep_ocean', SEA_PLANTS, ['black_smoker', 'trench_worms'],
     effects={'water_color': '#18285c'},
     attributes={'visual/water_fog_color': '#140e16', 'visual/water_fog_end_distance': times(2.2), 'visual/ambient_light_color': '#1d1418',
                 'visual/ambient_particles': snow('ash', 0.02)},
     spawns={'underground_water_creature': [('glow_squid', 18, 2, 4)], 'water_creature': [('nautilus', 5, 1, 1)]})

# A leads (6/10): knee-high tussocks, frost and flowers at your feet; erratics, lone larches and herds at eye height;
# snow drifting on the wind and a pale cold sky on the horizon.
make('mammoth_steppe', 'plains', ('patch_tall_grass_2', 'trees_plains', 'patch_grass_plain', 'patch_bush', 'patch_pumpkin', 'flower_plains'),
     ['erratic', 'boulder', 'mammoth_bones', 'steppe_larch', 'steppe_grass', 'steppe_tussock', 'steppe_heather', 'steppe_flowers', 'steppe_frost'],
     effects={'grass_color': '#b8a85a', 'foliage_color': '#8f9a4e', 'dry_foliage_color': '#b08a4a', 'water_color': '#4a7fae'},
     attributes={'visual/sky_color': '#a8c8ee', 'visual/fog_color': '#dfe6ec', 'visual/ambient_particles': snow('snowflake', 0.0012),
                 'gameplay/creature_world_gen_spawn_probability': 0.16},
     spawns={'creature': [('lanternring:mammoth', 10, 2, 4), ('horse', 6, 3, 6), ('sheep', 6, 3, 5), ('rabbit', 6, 2, 4), ('wolf', 3, 3, 5),
                          ('fox', 3, 1, 2), ('goat', 3, 2, 3)]},
     temperature=0.25, downfall=0.3)
# B: same giants, but spaced round clearings, stumps and fallen trunks, ferns to the knee, azaleas, spores drifting in the light.
make('redwood_giants', 'old_growth_pine_taiga', ('trees_old_growth_pine_taiga', 'patch_dead_bush'),
     ['redwood_stump', 'boulder', 'fallen_redwood', 'redwood', 'young_redwood', 'redwood_bush', 'redwood_floor', 'redwood_ferns', 'redwood_azalea'],
     effects={'grass_color': '#5f9a45', 'foliage_color': '#4f8a3c', 'water_color': '#3f7f9a'},
     attributes={'visual/sky_color': '#b4cfe0', 'visual/fog_color': '#cfdcd2', 'visual/ambient_particles': snow('spore_blossom_air', 0.003),
                 'gameplay/creature_world_gen_spawn_probability': 0.12},
     spawns={'creature': [('fox', 8, 2, 4), ('wolf', 6, 3, 5), ('rabbit', 6, 2, 3), ('chicken', 3, 2, 3), ('frog', 2, 1, 2)]},
     temperature=0.85, downfall=0.9)   # BIOMETEN2: warm enough that no snow sits on crowns 200 blocks up
# D: the columns now step down from the grass into the surf as a causeway; arches offshore, driftwood and pickles in the shallows.
make('basalt_coast', 'beach', ('flower_default', 'patch_grass_badlands', 'patch_pumpkin', 'disk_sand', 'disk_clay'),
     ['causeway', 'basalt_stack', 'sea_arch', 'driftwood', 'coast_scrub', 'sea_meadow'],
     effects={'grass_color': '#6f9a4a', 'water_color': '#1f9fac'},
     attributes={'visual/sky_color': '#8fb4d8', 'visual/fog_color': '#c9d3da', 'visual/ambient_particles': snow('falling_water', 0.0015),
                 'gameplay/creature_world_gen_spawn_probability': 0.1},
     spawns={'creature': [('goat', 6, 2, 3), ('rabbit', 4, 2, 3), ('frog', 3, 1, 2)], 'water_creature': [('dolphin', 2, 2, 3), ('squid', 3, 1, 3)],
             'water_ambient': [('cod', 8, 3, 6)]},
     temperature=0.8)
make('glow_marsh', 'swamp', ('trees_swamp',), ['glow_cap', 'marsh_glow'],
     effects={'grass_color': '#3f7a5c', 'foliage_color': '#3c7d60', 'water_color': '#2c8f84'},
     attributes={'visual/sky_color': '#7fa6b8', 'visual/fog_color': '#9cc2b6', 'visual/water_fog_color': '#0c3a36',
                 'visual/ambient_particles': snow('warped_spore', 0.004)},
     spawns={'creature': [('frog', 10, 2, 5)]})
# I's replacement (Shard Fields went, 3/10): red earth and gold grass, bottle-trunked baobabs over acacias, termite towers, granite kopjes.
make('baobab_savanna', 'savanna', ('patch_tall_grass',), ['termite_mound', 'kopje', 'baobab', 'savanna_grass'],
     effects={'grass_color': '#bfb04a', 'foliage_color': '#8fa03c', 'dry_foliage_color': '#c09040', 'water_color': '#3f9e8e'},
     attributes={'visual/sky_color': '#9cc4ee', 'visual/fog_color': '#ead8b8', 'visual/ambient_particles': snow('white_ash', 0.0008),
                 'gameplay/creature_world_gen_spawn_probability': 0.16},
     spawns={'creature': [('horse', 6, 3, 6), ('camel', 3, 1, 2), ('armadillo', 6, 1, 3), ('llama', 4, 3, 5), ('rabbit', 3, 2, 3)]},
     temperature=2.0, downfall=0.0)

# ---- BONEYARD (16 Dec): six new places, each with its own ground, sky, sound and one thing you remember it by.
amb = lambda additions=None, chance=0.005, loop=None, mood='minecraft:ambient.cave': {k: v for k, v in {
    'loop': loop, 'additions': {'sound': additions, 'tick_chance': chance} if additions else None,
    'mood': {'block_search_extent': 8, 'offset': 2.0, 'sound': mood, 'tick_delay': 6000}}.items() if v}
music = lambda m: {'default': {'max_delay': 24000, 'min_delay': 12000, 'sound': 'minecraft:music.' + m}}
# Giant-skeleton plains: bleached grass, bone in the turf, the big dead on every skyline, and the pickers working them.
make('boneyard_plains', 'savanna', ('trees_savanna', 'patch_tall_grass', 'flower_warm', 'patch_grass_savanna', 'patch_pumpkin'),
     ['bone_arch', 'bone_litter', 'boneyard_bones', 'bone_grass'],
     effects={'grass_color': '#c8bb86', 'foliage_color': '#a89a66', 'dry_foliage_color': '#b9a27a', 'water_color': '#5f8f8a'},
     attributes={'visual/sky_color': '#c9c2a4', 'visual/fog_color': '#e4dcc0', 'visual/ambient_particles': snow('white_ash', 0.0025),
                 'audio/ambient_sounds': amb('minecraft:ambient.soul_sand_valley.additions', 0.0035, mood='minecraft:ambient.soul_sand_valley.mood'),
                 'audio/background_music': music('overworld.desert'), 'gameplay/creature_world_gen_spawn_probability': 0.05},
     spawns={'creature': [('rabbit', 6, 2, 3), ('horse', 2, 2, 4)],
             'monster': [('lanternring:bone_picker', 70, 2, 4), ('husk', 50, 2, 4), ('skeleton', 80, 2, 4), ('zombie', 40, 2, 4), ('spider', 50, 1, 2)]},
     temperature=1.4, downfall=0.0)
# Salt flats: white crust to the horizon, wind-cut pillars, brine pans that hold the sky.
make('salt_flats', 'desert', ('patch_dry_grass_desert', 'patch_dead_bush_2', 'patch_sugar_cane_desert', 'patch_cactus_desert', 'flower_default', 'patch_grass_badlands', 'patch_pumpkin'),
     ['salt_pillar', 'salt_pool', 'salt_scrub'],
     effects={'grass_color': '#c8c48a', 'water_color': '#7fd6e0'},
     attributes={'visual/sky_color': '#a9d2ff', 'visual/fog_color': '#f6f6f2', 'visual/ambient_particles': snow('white_ash', 0.0008),
                 'audio/ambient_sounds': amb('minecraft:block.dry_grass.ambient', 0.008), 'audio/background_music': music('overworld.desert')},
     spawns={'creature': [('rabbit', 4, 2, 3), ('camel', 2, 1, 2)]},
     temperature=2.0, downfall=0.0)
# Sulfur springs: yellow crusts, steaming terraces, and geysers that throw you in the air.
make('sulfur_springs', 'savanna_plateau', ('patch_tall_grass', 'flower_warm', 'patch_grass_savanna', 'patch_pumpkin'),
     ['sulfur_spring', 'sulfur_grass'],
     effects={'grass_color': '#a8a450', 'foliage_color': '#8f9440', 'water_color': '#56c6a8'},
     attributes={'visual/sky_color': '#b9c78e', 'visual/fog_color': '#ddd59a', 'visual/water_fog_color': '#2a7a5a',
                 'visual/ambient_particles': snow('white_smoke', 0.0012),
                 'audio/ambient_sounds': amb('minecraft:block.lava.ambient', 0.006), 'audio/background_music': music('overworld.sulfur_caves')},
     spawns={'monster': [('sulfur_cube', 60, 1, 3), ('zombie', 60, 2, 4), ('skeleton', 60, 2, 4), ('creeper', 50, 1, 1)], 'creature': [('goat', 3, 1, 2)]},
     temperature=1.6, downfall=0.3)
# Ashen barrens: grey ash ground, burned trees standing black, the earth split with embers and smoke.
make('ashen_barrens', 'desert', ('patch_dry_grass_desert', 'patch_dead_bush_2', 'patch_sugar_cane_desert', 'patch_cactus_desert', 'flower_default', 'patch_grass_badlands', 'patch_pumpkin'),
     ['ember_vent', 'ash_boulder', 'charred_tree', 'ash_scrub'],
     effects={'grass_color': '#8a8a7a', 'foliage_color': '#6f6a5f', 'water_color': '#5a6a6f'},
     attributes={'visual/sky_color': '#948c84', 'visual/fog_color': '#a39a90', 'visual/ambient_particles': snow('ash', 0.03),
                 'audio/ambient_sounds': amb('minecraft:ambient.basalt_deltas.additions', 0.006, 'minecraft:ambient.basalt_deltas.loop', 'minecraft:ambient.basalt_deltas.mood'),
                 'audio/background_music': music('overworld.desert')},
     spawns={'creature': [], 'monster': [('husk', 80, 2, 4), ('skeleton', 80, 2, 4), ('spider', 60, 1, 2), ('creeper', 50, 1, 1)]},
     temperature=2.0, downfall=0.0)
# Petrified forest: a wood that turned to stone, trunks still standing in rings of colour, lengths of it lying in red sand.
make('petrified_forest', 'plains', ('trees_plains', 'flower_plains', 'patch_tall_grass_2', 'patch_grass_plain', 'patch_bush', 'patch_pumpkin'),
     ['petrified_log', 'boulder', 'petrified_trunk', 'petrified_oak', 'petrified_grass'],
     effects={'grass_color': '#a9a25c', 'foliage_color': '#8f9a4e', 'dry_foliage_color': '#b08a4a'},
     attributes={'visual/sky_color': '#9fc2ea', 'visual/fog_color': '#e6d4b6', 'audio/ambient_sounds': amb('minecraft:block.dry_grass.ambient', 0.004),
                 'audio/background_music': music('overworld.badlands'), 'gameplay/creature_world_gen_spawn_probability': 0.08},
     spawns={'creature': [('horse', 4, 2, 4), ('armadillo', 5, 1, 2), ('rabbit', 5, 2, 3)]},
     temperature=1.2, downfall=0.2)
# Cenote karst: jungle over pale stone; round shafts drop to turquoise water, towers stand out of the canopy.
make('cenote_karst', 'jungle', (), ['cenote', 'karst_tower', 'cenote_ferns'],
     effects={'grass_color': '#4fae5a', 'foliage_color': '#3fa04e', 'water_color': '#18c8c0'},
     attributes={'visual/sky_color': '#8cc8f4', 'visual/fog_color': '#d0eadb', 'visual/water_fog_color': '#0f7a78', 'visual/water_fog_end_distance': times(1.6),
                 'visual/ambient_particles': snow('firefly', 0.0015),
                 'audio/ambient_sounds': amb('minecraft:block.pointed_dripstone.drip_water', 0.02), 'audio/background_music': music('overworld.jungle')},
     spawns={'creature': [('parrot', 6, 1, 2), ('ocelot', 2, 1, 1), ('frog', 4, 1, 3), ('chicken', 3, 2, 3)],
             'water_ambient': [('tropical_fish', 20, 4, 8)], 'underground_water_creature': [('glow_squid', 6, 1, 3)]},
     temperature=0.95, downfall=0.9)

# The giant skeletons: anywhere warm and open, and thick on the boneyard plains.
over = [{'type': 'lanternring:bone_picker', 'weight': 40, 'count': {'type': 'minecraft:uniform', 'min_inclusive': 2, 'max_inclusive': 3}},
        {'type': 'lanternring:ossuary_lurker', 'weight': 25, 'count': {'type': 'minecraft:uniform', 'min_inclusive': 1, 'max_inclusive': 2}},
        {'type': 'minecraft:skeleton', 'weight': 15, 'count': 2}]
for name, tag, spacing, separation, salt in (('giant_skeleton', 'giant_skeleton', 36, 14, 20261216), ('boneyard_skeleton', 'boneyard_skeleton', 13, 9, 20261217)):
    out('worldgen/structure/' + name, {'type': 'lanternring:giant_skeleton', 'biomes': '#lanternring:has_structure/' + tag, 'step': 'surface_structures',
                                       'terrain_adaptation': 'none', 'spawn_overrides': {'monster': {'bounding_box': 'piece', 'spawns': over}}})
    out('worldgen/structure_set/' + name, {'placement': {'type': 'minecraft:random_spread', 'salt': salt, 'separation': separation, 'spacing': spacing},
                                            'structures': [{'structure': 'lanternring:' + name, 'weight': 1}]})
out('tags/worldgen/biome/has_structure/giant_skeleton', {'values': ['lanternring:ashen_barrens', 'lanternring:salt_flats', 'lanternring:mammoth_steppe',
                                                                     'lanternring:petrified_forest', 'minecraft:desert', 'minecraft:badlands', 'minecraft:savanna',
                                                                     'minecraft:snowy_plains']})
out('tags/worldgen/biome/has_structure/boneyard_skeleton', {'values': ['lanternring:boneyard_plains']})

# ---- Tags: which vanilla things belong in ours -----------------------------------------------------------------------
L = lambda *n: ['lanternring:' + x for x in n]
SEA = L('kelp_cathedral', 'twilight_sea', 'abyssal_plain', 'vent_trench')
LAND = L('mammoth_steppe', 'redwood_giants', 'basalt_coast', 'glow_marsh', 'baobab_savanna')
NEW = L('boneyard_plains', 'salt_flats', 'sulfur_springs', 'ashen_barrens', 'petrified_forest', 'cenote_karst')
TAGS = {
    'is_overworld': SEA + LAND + NEW, 'is_ocean': SEA, 'is_jungle': L('cenote_karst'), 'is_badlands': L('sulfur_springs'), 'is_taiga': L('redwood_giants'), 'is_forest': L('redwood_giants'), 'is_beach': L('basalt_coast'),
    'is_savanna': L('baobab_savanna'), 'spawns_cold_variant_farm_animals': L('mammoth_steppe'), 'allows_surface_slime_spawns': L('glow_marsh'),
    'has_structure/mineshaft': L('mammoth_steppe', 'glow_marsh', 'baobab_savanna', 'boneyard_plains', 'salt_flats', 'ashen_barrens', 'petrified_forest', 'cenote_karst'),
    'has_structure/mineshaft_mesa': L('sulfur_springs'), 'has_structure/jungle_temple': L('cenote_karst'), 'has_structure/desert_pyramid': L('ashen_barrens'),
    'has_structure/ruined_portal_desert': L('ashen_barrens', 'salt_flats', 'boneyard_plains'), 'has_structure/village_desert': L('salt_flats'),
    'has_structure/village_savanna': L('petrified_forest'), 'has_structure/village_taiga': L('mammoth_steppe'),
    'has_structure/village_plains': L('baobab_savanna'), 'has_structure/pillager_outpost': L('mammoth_steppe'),
    'has_structure/swamp_hut': L('glow_marsh'), 'has_structure/trail_ruins': L('redwood_giants'), 'has_structure/trial_chambers': LAND + NEW,
    'has_structure/ruined_portal_standard': L('mammoth_steppe', 'baobab_savanna'), 'has_structure/ruined_portal_swamp': L('glow_marsh'),
    'has_structure/ocean_ruin_cold': L('kelp_cathedral', 'twilight_sea'),
}
for tag, values in TAGS.items():
    assert f'data/minecraft/tags/worldgen/biome/{tag}.json' in JAR.namelist(), tag
    out('tags/worldgen/biome/' + tag, {'values': values}, 'minecraft')
print('written')
