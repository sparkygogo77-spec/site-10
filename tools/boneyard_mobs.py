"""BONEYARD: the creatures of the giant skeletons, cube by cube: python tools/boneyard_mobs.py [--look out_folder]

Writes bbmodel/<name>.bbmodel and textures/entity/bb/<name>.png for client/boneyard (BoneMobModels), plus their spawn eggs,
and with --look one picture of each from four sides. Same kit as tools/moon_mobs.py (moon_rig): Blockbench units, +Y up,
the face toward -Z, feet on y = 0, left is +X.
"""
import json, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
from moon_rig import Rig, hexes, sheet, ASSETS
from gen_mob_eggs import egg as egg_picture

BONE = hexes('#6e6450 #948a70 #b9af93 #d8cfb4 #ece6d0 #f8f4e6')
OLD = hexes('#3e372a #5a5140 #7a6e56 #9a8d70 #b6a988 #cdc2a2')
FUR = hexes('#120e0b #1e1813 #2c231c #3b3026 #4c3e31 #5f4e3d')
SKIN = hexes('#4a2e30 #6a4446 #8a5c5c #a87872 #c4968c')
GUM = hexes('#2a0a12 #47121d #6b1f2c #933342 #b8535e')
INK = hexes('#070609 #100e13 #1a171f #26222c')
CHITIN = hexes('#2f2c27 #47433b #615c51 #7d776a #999283 #b4ad9c')
HIDE = hexes('#120f0c #1d1914 #29241c #373026 #463d30 #574c3c')
EMBER = hexes('#7a2306 #b8420c #e86a16 #ff9a3a')
RED = hexes('#6e0d0d #a51a14 #d9361e #ff6a3c')


def mirror_marks(f):
    return f


# ------------------------------------------------------------------ the bone picker: a hyena's hunch, a vulture's neck
def picker():
    r = Rig('bone_picker', 21)
    mange = lambda f, x, y, w, h: (-1.6 if (x * 5 + y * 3) % 11 == 0 else 1.0 if (x * 7 + y) % 13 == 0 else None) if f not in ('down',) else None
    spots = lambda f, x, y, w, h: INK[1] if f in ('east', 'west', 'up') and (x * 3 + y * 7) % 9 == 0 else mange(f, x, y, w, h)
    r.bone('body', (0, 13, 0))
    # Shoulders high, back sloping down to small hips: the hunch.
    r.bone('chest', (0, 14, -3), 'body')
    r.cube('chest', (-4, 9, -9), (8, 10, 9), FUR, marks=spots)
    r.cube('chest', (-3, 8, -8), (6, 1, 7), FUR, shade=-0.6)
    r.bone('hips', (0, 13, 2), 'body')
    r.cube('hips', (-3, 8, 0), (6, 7, 8), FUR, shade=-0.3, marks=spots)
    # The ruff: pale ragged feathers round where the bare neck begins.
    rag = lambda f, x, y, w, h: -1.7 if f in ('north', 'east', 'west', 'south') and y == h - 1 and x % 2 == 0 else None
    r.cube('chest', (-5, 15, -11), (10, 5, 5), BONE, shade=-0.6, marks=rag)
    r.cube('chest', (-4, 13, -11), (8, 2, 3), BONE, shade=-1.0, marks=rag)
    # Bare neck: up and forward, with a kink, so the head can drop to the bone.
    r.bone('neck', (0, 17, -9), 'chest')
    r.cube('neck', (-1.5, 16, -14), (3, 3, 6), SKIN, marks=lambda f, x, y, w, h: -1.2 if f == 'down' or (x + y) % 4 == 0 and f != 'up' else None)
    r.bone('neck2', (0, 18, -13), 'neck')
    r.cube('neck2', (-1.5, 17, -15), (3, 6, 3), SKIN, shade=0.3, marks=lambda f, x, y, w, h: -1.0 if (x * 2 + y) % 5 == 0 else None)
    r.bone('head', (0, 22, -14), 'neck2')

    def skull(f, x, y, w, h):
        if f in ('east', 'west') and y == 1 and x == 1: return INK[0]
        if f == 'up' and (x + y) % 3 == 0: return -0.8
        return None
    r.cube('head', (-2.5, 20, -18), (5, 4, 6), SKIN, shade=0.6, marks=skull)
    r.cube('head', (-3, 24, -17), (6, 1, 4), SKIN, shade=-0.4)   # the brow ridge
    r.mirror('head', (2.2, 21.5, -17.6), (1, 1, 1), RED, glow=True)
    # Beak: pale, long, hooked at the end.
    r.cube('head', (-1.5, 21, -23), (3, 2, 5), BONE, shade=0.4, marks=lambda f, x, y, w, h: -1.3 if f in ('east', 'west') and y == h - 1 else None)
    r.cube('head', (-1, 19, -24), (2, 3, 1), BONE, shade=-0.4)
    r.cube('head', (-1, 22, -20), (2, 1, 2), SKIN, shade=-0.8)   # nostril cere
    r.bone('jaw', (0, 20.5, -18), 'head')
    r.cube('jaw', (-1, 19.5, -22.5), (2, 1, 5), BONE, shade=-0.2, marks=lambda f, x, y, w, h: GUM[2] if f == 'up' else None)
    # Wings that never fly: ragged, folded on the shoulders, flung open to hop or scare.
    r.pair('wing_{}', (4, 18, -7), 'chest')
    feather = lambda f, x, y, w, h: -1.5 if y == 0 and x % 2 == 1 and f in ('east', 'west') else (0.8 if y == h - 1 and f in ('east', 'west') else None)
    r.mirror('wing_{}', (4, 12, -8), (1, 7, 10), FUR, shade=0.4, marks=feather)
    r.pair('wingtip_{}', (4.5, 12.5, 2), 'wing_{}')
    for s in 'lr': r.bones[f'wingtip_{s}']['parent'] = f'wing_{s}'
    r.mirror('wingtip_{}', (4, 11, 2), (1, 5, 6), FUR, shade=0.1, marks=feather)
    for z in (3, 5, 7):
        r.mirror('wingtip_{}', (4, 10 - (z - 3) // 2, z), (1, 2, 1), FUR, shade=-0.5)
    # Legs: long fore, crooked hind, each with a long-clawed foot.
    for n, hip, at, parent, l1, l2 in (('fore', (3, 12, -5), -5, 'chest', 6, 6), ('hind', (2.5, 12, 5), 5, 'hips', 5, 4)):
        r.pair(n + '_{}', hip, parent)
        r.mirror(n + '_{}', (hip[0] - 1.5, hip[1] - l1 - 0.5, at - 1.5), (3, l1 + 1, 3), FUR, shade=-0.2, marks=spots)
        r.pair(n + 'shin_{}', (hip[0], hip[1] - l1, at), n + '_{}')
        r.mirror(n + 'shin_{}', (hip[0] - 1, 2, at - 1), (2, hip[1] - l1 - 2, 2), CHITIN, shade=-0.5, marks=lambda f, x, y, w, h: -0.8 if y % 2 == 0 else None)
        r.pair(n + 'foot_{}', (hip[0], 2, at), n + 'shin_{}')
        r.mirror(n + 'foot_{}', (hip[0] - 1.5, 0, at - 3), (3, 2, 4), CHITIN, shade=-0.2)
        for dx in (-1.5, 0.5):
            r.mirror(n + 'foot_{}', (hip[0] + dx, 0, at - 5), (1, 1, 2), BONE, shade=0.6)
    r.bone('tail', (0, 13, 8), 'hips')
    r.cube('tail', (-1, 11, 8), (2, 2, 4), FUR, shade=-0.4)
    r.cube('tail', (-1.5, 9, 11), (3, 3, 3), FUR, shade=-0.9, marks=lambda f, x, y, w, h: INK[1] if y == h - 1 else None)
    return r


# ------------------------------------------------------------------ the ossuary lurker: lying still it is a heap of ribs
def lurker():
    r = Rig('ossuary_lurker', 33)
    plate = lambda f, x, y, w, h: (-1.6 if f == 'up' and x % 3 == 2 else 0.6 if f == 'up' and y == 0 else None) if f == 'up' else (-1.3 if y == h - 1 else None)
    belly = lambda f, x, y, w, h: -0.9 if f == 'down' else None
    segs = [('head', None, (0, 6, -12)), ('seg0', None, (0, 6, -8)), ('seg1', 'seg0', (0, 6, -2)), ('seg2', 'seg1', (0, 6, 4)), ('seg3', 'seg2', (0, 6, 10))]
    r.bone('seg0', (0, 6, -8))
    r.cube('seg0', (-5, 3, -8), (10, 5, 6), CHITIN, marks=belly)
    for name, parent, piv in segs[2:]:
        r.bone(name, piv, parent)
        w = {'seg1': 11, 'seg2': 10, 'seg3': 8}[name]
        r.cube(name, (-w / 2, 3, piv[2]), (w, 5, 6), CHITIN, shade=-0.2 * int(name[-1]), marks=belly)
    # The bone back: every segment carries a pair of rib arcs and a spine plate. Still, it reads as a heap of old ribs.
    for name, piv in [('seg0', (0, 6, -8))] + [(n, p) for n, _, p in segs[2:]]:
        z, w = piv[2], {'seg0': 10, 'seg1': 11, 'seg2': 10, 'seg3': 8}[name]
        r.cube(name, (-1.5, 8, z), (3, 2, 6), BONE, marks=plate)   # the spine
        for side in (1, -1):
            x0 = 1.5 if side > 0 else -1.5 - (w / 2 - 1.5)
            r.cube(name, (x0, 7.5 if side > 0 else 7.5, z + 1), (int(w / 2 - 1.5), 1, 2), OLD if name in ('seg1', 'seg3') else BONE, shade=0.5)
            r.cube(name, (side * (w / 2) - (1 if side > 0 else 0), 5, z + 1), (1, 3, 2), BONE, shade=-0.2)   # the rib curving down
            r.cube(name, (x0, 7.5, z + 4), (int(w / 2 - 2.5) or 1, 1, 1), BONE, shade=-0.3)
    r.cube('seg3', (-2, 4, 16), (4, 3, 4), CHITIN, shade=-0.8)
    r.cube('seg3', (-1, 6, 16), (2, 2, 5), BONE, shade=-0.4)   # tail spine like a vertebra
    r.cube('seg3', (-1.5, 5, 20), (3, 3, 2), BONE, shade=0.2)
    # Head: low and wide, a skull-cap, pale eyes in a row, mandibles that cross.
    r.bone('head', (0, 6, -8), 'seg0')

    def face(f, x, y, w, h):
        if f == 'north' and y == 1 and x in (1, 2, w - 3, w - 2): return INK[0]
        if f == 'north' and y == h - 1: return -1.2
        return None
    r.cube('head', (-4, 3, -14), (8, 4, 6), CHITIN, shade=0.3, marks=face)
    r.cube('head', (-4.5, 7, -14), (9, 1, 6), BONE, shade=0.6, marks=lambda f, x, y, w, h: -1.4 if f == 'up' and (x + y * 2) % 5 == 0 else None)
    for x in (-3, -1.5, 0.5, 2):
        r.cube('head', (x, 5.5, -14.2), (1, 1, 1), BONE, glow=True)
    r.pair('mandible_{}', (2.5, 4, -13), 'head')
    r.mirror('mandible_{}', (1.5, 3, -18), (2, 2, 5), BONE, shade=0.2, marks=lambda f, x, y, w, h: -1.2 if y == 0 else None)
    r.mirror('mandible_{}', (0.5, 3, -19), (2, 1, 2), BONE, shade=0.7)
    # Legs: a pair on each segment, knees high like a harvestman's, feet tipped with bone.
    for i, (name, z, out) in enumerate((('seg0', -5, 5), ('seg1', 1, 5.5), ('seg2', 7, 5), ('seg3', 13, 4))):
        n = f'leg{i}_{{}}'
        r.pair(n, (out, 6, z), None)
        for s in 'lr': r.bones[n.format(s)]['parent'] = name
        r.mirror(n, (out, 6, z - 1), (5, 2, 2), CHITIN, shade=0.1)
        k = f'shin{i}_{{}}'
        r.pair(k, (out + 5, 7, z), n)
        r.mirror(k, (out + 4, 0, z - 0.5), (2, 8, 1), CHITIN, shade=-0.3, marks=lambda f, x, y, w, h: BONE[3] if y >= h - 2 else None)
        r.mirror(k, (out + 4.5, 0, z - 1.5), (1, 1, 2), BONE, shade=0.4)
    return r


# ------------------------------------------------------------------ the marrow hoarder: armoured in bone, curled on gold
def hoarder():
    r = Rig('marrow_hoarder', 47)
    hide = lambda f, x, y, w, h: (-1.2 if (x * 3 + y * 5) % 17 == 0 else 0.7 if (x * 11 + y * 3) % 23 == 0 else None) if f != 'down' else -0.6
    plate = lambda f, x, y, w, h: (-1.5 if f == 'up' and (x % 5 == 0 or y % 4 == 3) else None) if f == 'up' else (-1.6 if y == h - 1 else 0.6 if y == 0 else None)
    r.bone('body', (0, 24, 2))
    r.cube('body', (-11, 15, -6), (22, 15, 20), HIDE, marks=hide)
    r.cube('body', (-9, 13, -4), (18, 2, 16), HIDE, shade=-0.6)
    r.bone('chest', (0, 25, -6), 'body')
    r.cube('chest', (-12, 15, -20), (24, 17, 15), HIDE, shade=0.2, marks=hide)
    r.cube('chest', (-8, 13, -19), (16, 2, 12), HIDE, shade=-0.5)
    # Bone armour down the back: overlapping plates, each with a pair of spikes.
    for n, (z, w, part) in enumerate(((-20, 26, 'chest'), (-12, 25, 'chest'), (-5, 24, 'body'), (3, 23, 'body'), (10, 20, 'body'))):
        r.cube(part, (-w / 2, 31 if part == 'chest' else 29, z), (w, 3, 8), BONE if n % 2 == 0 else OLD, shade=0.3, marks=plate)
        r.mirror(part, (w / 2 - 6, 34 if part == 'chest' else 32, z + 3), (2, 4 - n % 2, 2), BONE, shade=0.6)
        r.mirror(part, (w / 2 - 0.5, 23 if part == 'chest' else 21, z + 1), (2, 8, 6), OLD, shade=-0.2, marks=plate)   # side plates
    # Neck and the long skull.
    r.bone('neck', (0, 26, -19), 'chest')
    r.cube('neck', (-7, 19, -28), (14, 12, 10), HIDE, shade=0.1, marks=hide)
    r.cube('neck', (-6, 31, -28), (12, 2, 9), BONE, shade=0.2, marks=plate)
    r.bone('head', (0, 26, -27), 'neck')

    def skull(f, x, y, w, h):
        if f == 'up' and (x * 2 + y) % 7 == 0: return -1.3
        if f in ('east', 'west') and y == h - 1: return -1.0
        return None
    r.cube('head', (-7, 20, -44), (14, 11, 17), BONE, marks=skull)
    r.cube('head', (-5, 19, -56), (10, 8, 12), BONE, shade=-0.2, marks=lambda f, x, y, w, h: INK[1] if f == 'north' and y == 1 and x in (2, 3, w - 4, w - 3) else skull(f, x, y, w, h))
    r.cube('head', (-8, 28, -40), (16, 3, 9), OLD, shade=0.4, marks=plate)   # the crest
    r.mirror('head', (5, 30, -32), (3, 3, 10), BONE, shade=0.5, rot=(22, 0, -10), origin=(6, 31, -32))   # horns swept back
    r.mirror('head', (5.5, 33, -24), (2, 2, 6), BONE, shade=0.2, rot=(32, 0, -10), origin=(6, 31, -32))
    # Eyes: deep black sockets with an ember ring, the brightest thing in a dark lair once they open.
    r.mirror('head', (5.5, 23, -41), (2, 3, 4), INK, shade=-2)
    r.mirror('head', (6.0, 26, -41), (1, 1, 3), EMBER, glow=True)
    r.mirror('head', (6.0, 22, -40), (1, 1, 2), EMBER, glow=True)
    r.mirror('head', (6.2, 24, -40.5), (1, 1, 1), RED, glow=True)
    for x, z in ((3.5, -55), (3.5, -52), (3.5, -49), (3.5, -46), (1.5, -56), (4.5, -43)):
        r.mirror('head', (x, 17, z), (1, 2, 1), BONE, shade=1.0)
    r.bone('jaw', (0, 21, -30), 'head')
    r.cube('jaw', (-6, 15, -54), (12, 5, 24), BONE, shade=-0.3, marks=lambda f, x, y, w, h: GUM[2 + (x % 3 == 0)] if f == 'up' else skull(f, x, y, w, h))
    r.cube('jaw', (-3, 19, -50), (6, 1, 16), GUM, shade=1.0)
    for z in (-53, -50, -47, -44, -41, -38):
        r.mirror('jaw', (4, 20, z), (1, 2 + (z % 2 == 0), 1), BONE, shade=1.0)
    # Legs: four thick columns, short and splayed, each foot with three bone claws.
    for n, (x, z, parent) in (('front_{}', (10, -13, 'chest')), ('back_{}', (9, 9, 'body'))):
        r.pair(n, (x, 18, z), parent)
        r.mirror(n, (x - 3, 6, z - 3.5), (7, 14, 7), HIDE, shade=-0.1, marks=hide)
        r.mirror(n, (x - 3.5, 15, z - 4), (8, 5, 8), OLD, shade=0.1, marks=plate)   # knee plate
        f = n.replace('_{}', 'foot_{}')
        r.pair(f, (x, 5, z), n)
        r.mirror(f, (x - 3.5, 0, z - 5), (8, 6, 8), HIDE, shade=-0.4)
        for dx in (-3, 0, 3):
            r.mirror(f, (x + dx - 0.5, 0, z - 7), (1, 2, 2), BONE, shade=0.7)
    # The third pair: long arms under the chin, folded like a mantis, for the swipe and the slam.
    r.pair('arm_{}', (8, 24, -18), 'chest')
    r.mirror('arm_{}', (7, 14, -20.5), (5, 11, 5), HIDE, shade=0.2, marks=hide)
    r.mirror('arm_{}', (6.5, 20, -21), (6, 5, 6), BONE, shade=0.2, marks=plate)
    r.pair('forearm_{}', (9.5, 14, -18), 'arm_{}')
    r.mirror('forearm_{}', (7.5, 12, -32), (4, 4, 14), HIDE, shade=-0.1, marks=hide)
    r.mirror('forearm_{}', (7, 15, -31), (5, 1, 10), BONE, shade=0.3)
    for dx, dy in ((-1, 0), (1, 1), (3, 0)):
        r.mirror('forearm_{}', (7.5 + dx, 10 + dy, -37), (1, 3, 5), BONE, shade=0.8, marks=lambda f, x, y, w, h: -1 if y == 0 else None)
    # Tail: three bone-ringed links, a club of plates at the end.
    for i, (z, w, h) in enumerate(((14, 12, 10), (24, 9, 8), (33, 6, 6))):
        n = f'tail{i + 1}'
        r.bone(n, (0, 24 - i * 2, z), 'body' if i == 0 else f'tail{i}')
        r.cube(n, (-w / 2, 24 - i * 2 - h / 2 - 1, z), (w, h, 10), HIDE, shade=-0.1 * i, marks=hide)
        r.cube(n, (-w / 2 - 0.5, 24 - i * 2 + h / 2 - 1, z + 2), (w + 1, 2, 5), BONE, shade=0.2, marks=plate)
    r.cube('tail3', (-5, 18, 42), (10, 7, 6), BONE, shade=0.1, marks=plate)
    r.mirror('tail3', (4, 20, 43), (3, 2, 3), BONE, shade=0.6)
    return r


ALL = [picker, lurker, hoarder]
EGGS = {'bone_picker': ('Bone Picker', (0x2c, 0x23, 0x1c), (0xd8, 0xcf, 0xb4)),
        'ossuary_lurker': ('Ossuary Lurker', (0xd8, 0xcf, 0xb4), (0x47, 0x43, 0x3b)),
        'marrow_hoarder': ('Marrow Hoarder', (0x29, 0x24, 0x1c), (0xe8, 0x6a, 0x16))}


def eggs():
    for n, (_, base, spot) in EGGS.items():
        p = ASSETS / f'textures/item/{n}_spawn_egg.png'
        egg_picture(base, spot).save(p)
        (ASSETS / f'models/item/{n}_spawn_egg.json').write_text(json.dumps(
            {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'lanternring:item/{n}_spawn_egg'}}, indent='\t') + '\n', encoding='utf-8', newline='\n')
        (ASSETS / f'items/{n}_spawn_egg.json').write_text(json.dumps(
            {'model': {'type': 'minecraft:model', 'model': f'lanternring:item/{n}_spawn_egg'}}, indent='\t') + '\n', encoding='utf-8', newline='\n')


if __name__ == '__main__':
    look = Path(sys.argv[sys.argv.index('--look') + 1]) if '--look' in sys.argv else None
    pics = []
    for f in ALL:
        rig = f()
        rig.save()
        if look:
            look.mkdir(parents=True, exist_ok=True)
            row = [rig.look(yaw=y, pitch=p) for y, p in ((35, 14), (90, 4), (0, 6), (205, 28))]
            sheet(row, 4, look / f'{rig.name}.png')
            pics += row
    if look: sheet(pics, 4, look / 'mobs-look.png')
    eggs()
