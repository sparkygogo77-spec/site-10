"""SPIDERNEST: the Brood Queen's nest, cube by cube: python tools/nest_mobs.py [--look out_folder]

Writes bbmodel/<name>.bbmodel and textures/entity/bb/<name>.png for client/nest (NestModels), the two items' pictures and
the Queen's spawn egg; with --look one picture of each from four sides. Same kit as tools/boneyard_mobs.py (moon_rig):
Blockbench units, +Y up, the face toward -Z, feet on y = 0, left is +X.

The Queen wears J's chosen spider: the albino orb-weaver (spiderfix "Pick: B", his 2 Dec recolour; colours from the
Builder's spiderBiome.ts EXISTING "albino"), with the red fangs he asked back (spiderdetail) and golden-orb-weaver legs:
banded segments, red knees, black hairs, red spines, tufts on the tibias. Scaled up to a queen, with a swollen egg-heavy
abdomen and a crown of red spines.
"""
import json, math, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
from moon_rig import Rig, hexes, sheet, ASSETS
from gen_mob_eggs import egg as egg_picture
from PIL import Image

PALE = hexes('#6f7c96 #8f9fbd #aebfdd #bdd0ef #dde7f8 #ecf3fe #ffffff')     # spider body.001 / orb_weaver:base / dark
CARA = hexes('#141210 #1f1c1a #2b2724 #3a3531 #423c38 #57504a #6d655d')     # spider body
RED = hexes('#2a0202 #4a0404 #610505 #9b2228 #bb1111 #d32a22 #ff3d33')      # red, fang, spine, red2
KNEE = hexes('#5a0a0a #821414 #b21f1f #d23a30')
HAIR = hexes('#0b0a09 #1a1917 #2a2722 #3a362f')
BAND = hexes('#c6cbe6 #dfe3f6 #f2f4ff #ffffff')
EYE = hexes('#3a0000 #7a0606 #bb1111 #ff3d33 #ff8a70')
GOLD = hexes('#6a5a10 #a88c18 #e0c030 #ffe559')
SILK = hexes('#7d8288 #9aa0a6 #b9bec4 #d4d8dc #e8ebee #f6f7f8 #ffffff')
EGGS = hexes('#6f6230 #8a7a3a #b8a24c #d8c46a #efe08e #fff3b8')
ACID = hexes('#123006 #1f4a0a #2f7a12 #49b81c #7cf23a #c4ff7a')
SKIN = hexes('#4a2e20 #5a3a28 #74503a #8f6a4f #a8836a')
ROBE = hexes('#2e1e12 #3e2a1a #563a24 #6e4c30')


def grain(step, every):
    return lambda f, x, y, w, h: step if (x * 7 + y * 13) % every == 0 else None


# ------------------------------------------------------------------ the Brood Queen
def queen():
    r = Rig('brood_queen', 91)
    r.bone('body', (0, 24, 0))
    # Cephalothorax: dark carapace with the pale rim of the albino, a groove down the middle, the fovea pit.
    r.bone('thorax', (0, 24, -4), 'body')

    def carapace(f, x, y, w, h):
        if f == 'up' and x in (w // 2 - 1, w // 2) and y > 2: return -1.4
        if f == 'up' and (x in (0, w - 1) or y in (0, h - 1)): return PALE[4]
        if f == 'up' and abs(x - w / 2) + abs(y - h * 0.55) < 2: return CARA[0]
        if f == 'up' and (x + y) % 5 == 0 and abs(x - w / 2) > 3: return 1.1
        return None
    r.cube('thorax', (-9, 18, -18), (18, 10, 20), CARA, marks=carapace)
    r.cube('thorax', (-8, 28, -17), (16, 2, 16), CARA, shade=0.6, marks=carapace)
    r.cube('thorax', (-7, 16, -16), (14, 2, 16), PALE, shade=-1.5)   # the sternum, pale underneath
    # The crown: red spines raked back off the carapace, the queen's mark.
    for x, z, hgt in ((-6, -15, 4), (-3, -16, 6), (2, -16, 6), (5, -15, 4), (-1, -14, 3)):
        r.cube('thorax', (x, 30, z), (1, hgt, 2), RED, shade=0.5, rot=(-22.5, 0, 0), origin=(x, 30, z + 1))
    # Head and eyes: eight, the front pair big and glossy red, the rest a ring; all glow in the dark.
    r.bone('head', (0, 24, -18), 'thorax')
    r.cube('head', (-7, 21, -24), (14, 9, 7), CARA, shade=0.3, marks=lambda f, x, y, w, h: PALE[3] if f == 'up' and y == 0 else None)
    r.mirror('head', (1, 26, -24.5), (3, 3, 1), EYE, glow=True)       # the big front pair
    r.mirror('head', (1.5, 27, -24.6), (1, 1, 1), EYE, glow=True, shade=2)
    r.mirror('head', (4.5, 28, -23.5), (2, 2, 1), EYE, glow=True)
    r.mirror('head', (5, 24, -23.5), (2, 2, 1), EYE, glow=True)
    r.mirror('head', (2, 30, -22), (2, 1, 2), EYE, glow=True)
    r.mirror('head', (6.5, 26, -21), (1, 2, 2), GOLD, glow=True)    # the yellow side eyes of J's spider
    # Chelicerae and fangs: red, curved, serrated, a bright ridge, a venom pore. They open sideways to strike.
    r.pair('chel_{}', (3, 23, -23), 'head')
    r.mirror('chel_{}', (1, 15, -26), (5, 8, 4), RED, shade=-0.2, marks=lambda f, x, y, w, h: RED[6] if f == 'north' and x == 2 else (-1.5 if y == 0 else None))
    r.mirror('chel_{}', (1, 16, -27), (2, 6, 1), RED, shade=1.2)   # the ridge
    r.pair('fang_{}', (3, 15, -25), 'chel_{}')
    for s in 'lr': r.bones[f'fang_{s}']['parent'] = f'chel_{s}'
    r.mirror('fang_{}', (1.5, 10, -26), (2, 5, 2), RED, shade=0.6, marks=lambda f, x, y, w, h: BAND[3] if f in ('west',) and y % 2 == 1 else None)
    r.mirror('fang_{}', (0.5, 8, -26), (2, 2, 2), RED, shade=-0.8)
    r.mirror('fang_{}', (0.5, 9, -25), (1, 1, 1), ACID, glow=True)   # the pore, venom bright on it
    # Palps: short feelers either side of the fangs, a club at the tip.
    r.pair('palp_{}', (6, 21, -23), 'head')
    r.mirror('palp_{}', (5, 19, -31), (2, 2, 9), PALE, shade=0.2, marks=lambda f, x, y, w, h: KNEE[2] if x in (3, 4) and f in ('up', 'east', 'west') else None)
    r.mirror('palp_{}', (4.5, 14, -32), (3, 6, 3), PALE, shade=-0.3, marks=lambda f, x, y, w, h: HAIR[1] if (x + y) % 2 == 0 else None)

    # Abdomen: an orb-weaver's long egg of a body, swollen with brood. Pale, white bands across, red and black chevrons
    # down the back, gold spots in pairs, a dark heart line; the underside heavy and veined with eggs showing through.
    r.bone('abdomen', (0, 26, 2), 'body')

    def back(f, x, y, w, h):
        if f == 'up':
            mid = abs(x - (w - 1) / 2)
            if mid < 1 and y % 3 != 0: return CARA[1]
            ch = (y + int(mid * 0.8)) % 8
            if ch == 0 and mid < w * 0.38: return RED[3]
            if ch == 1 and mid < w * 0.38: return HAIR[0]
            if y % 8 == 4 and mid in (4.5, 5.5, 8.5, 9.5): return GOLD[3]
            if y % 6 == 3: return BAND[3]
            return 0.4 if (x * 3 + y) % 7 == 0 else None
        if f in ('east', 'west'):
            if y in (h - 2,) and x % 3 == 0: return RED[4]
            if (x + 2 * y) % 9 == 0: return GOLD[2]
            return -1.2 if y < 3 else None
        if f == 'down':
            return EGGS[4] if (x * 5 + y * 3) % 7 == 0 else (-0.6 if (x + y) % 4 == 0 else None)
        if f == 'south':
            return HAIR[0] if abs(x - (w - 1) / 2) < 2 and abs(y - h / 2) < 2 else None
        return None
    r.cube('abdomen', (-13, 16, 2), (26, 22, 34), PALE, marks=back)
    r.cube('abdomen', (-11, 38, 6), (22, 3, 26), PALE, shade=0.8, marks=back)       # the rounded top
    r.cube('abdomen', (-11, 13, 6), (22, 3, 26), PALE, shade=-1.0, marks=back)      # the heavy belly
    r.cube('abdomen', (-10, 18, 36), (20, 16, 4), PALE, shade=-0.4, marks=back)     # the round back end
    r.cube('abdomen', (-7, 20, 40), (14, 10, 2), PALE, shade=-0.7, marks=back)
    r.cube('abdomen', (-8, 41, 11), (16, 2, 16), PALE, shade=1.1, marks=back)       # the top cap, rounder still
    r.cube('abdomen', (-10, 19, -1), (20, 16, 3), PALE, shade=-0.2, marks=back)     # tapering to the waist
    r.mirror('abdomen', (13, 19, 6), (2, 16, 26), PALE, shade=-0.3, marks=back)     # swollen flanks
    r.mirror('abdomen', (8, 38, 4), (4, 4, 4), PALE, shade=0.6, marks=lambda f, x, y, w, h: RED[4] if f == 'up' else None)   # shoulder humps
    r.cube('abdomen', (-2, 18, 2), (4, 4, 2), CARA, shade=-0.5)    # the pedicel
    for z in (12, 20, 28):
        r.mirror('abdomen', (12.5, 22, z), (1, 8, 2), EGGS, shade=0.3, glow=True)   # eggs glowing through the thin sides
    r.bone('spinner', (0, 22, 38), 'abdomen')
    r.cube('spinner', (-3, 19, 39), (6, 5, 3), CARA, shade=0.4)
    r.mirror('spinner', (0.5, 19, 41), (2, 2, 2), PALE, shade=0.5)

    # Legs: four a side, each a hip (turned to point), femur, patella, tibia and tarsus, straight out along +x at rest and
    # bent by the bones' rest turns. Golden-orb-weaver detail: white bands with black hairlines, red knees, black hairs,
    # red spines in rows, the feathery tufts on the tibias of legs 1, 2 and 4, claws on the feet.
    lens = [(26, 30, 34), (24, 26, 30), (20, 22, 26), (24, 28, 32)]
    yaw = [48, 16, -16, -46]
    zs = [-14, -9, -4, 1]
    raise_ = [48, 44, 42, 46]
    bend = [-104, -100, -98, -104]
    thick = [(4, 3, 2), (4, 3, 2), (3, 3, 2), (4, 3, 2)]

    def seg(band_every, tuft=False):
        def m(f, x, y, w, h):
            if f in ('up', 'north', 'south') and x % band_every == band_every - 1: return BAND[2]
            if f in ('up', 'north', 'south') and x % band_every == 0: return HAIR[0]
            if f == 'up' and (x * 5 + y) % 4 == 0: return HAIR[1]
            if tuft and f in ('down', 'north', 'south') and x > w * 0.45: return HAIR[2]
            return None
        return m
    for i in range(4):
        x0, z = 9, zs[i]
        lf, lt, ls = lens[i]
        tf, tt, ts = thick[i]
        hip, fem, tib, tar = f'hip{i}_{{}}', f'femur{i}_{{}}', f'tibia{i}_{{}}', f'tarsus{i}_{{}}'
        r.pair(hip, (x0, 22, z), 'thorax', rot=(0, yaw[i], 0))
        r.mirror(hip, (x0 - 1, 20, z - 2), (4, 4, 4), PALE, shade=-0.2)    # the coxa
        r.pair(fem, (x0 + 2, 22, z), hip, rot=(0, 0, raise_[i]))
        for s in 'lr': r.bones[fem.format(s)]['parent'] = hip.format(s)
        a = x0 + 2
        r.mirror(fem, (a, 22 - tf / 2, z - tf / 2), (lf, tf, tf), PALE, marks=seg(6))
        for k in range(3, lf - 2, 5):   # red spines along the femur
            r.mirror(fem, (a + k, 22 + tf / 2, z - 0.5), (1, 2, 1), RED, shade=0.6)
        r.mirror(fem, (a + lf - 1, 22 - tf / 2 - 0.5, z - tf / 2 - 0.5), (3, tf + 1, tf + 1), KNEE, shade=0.4)   # the red knee
        b = a + lf
        r.pair(tib, (b, 22, z), fem, rot=(0, 0, bend[i]))
        for s in 'lr': r.bones[tib.format(s)]['parent'] = fem.format(s)
        r.mirror(tib, (b + 1, 22 - tt / 2, z - tt / 2), (lt, tt, tt), PALE, shade=0.2, marks=seg(5, tuft=i in (0, 1, 3)))
        if i in (0, 1, 3):   # the tufts, black and feathery
            for k in range(int(lt * 0.45), lt - 2, 4):
                r.mirror(tib, (b + 1 + k, 22 - tt / 2 - 2, z - 1), (2, 2, 2), HAIR, shade=0.4)
                r.mirror(tib, (b + 1 + k, 22 + tt / 2, z - 1), (2, 1, 2), HAIR, shade=0.6)
        for k in range(2, lt - 2, 6):
            r.mirror(tib, (b + 1 + k, 22 + tt / 2, z - 0.5), (1, 2, 1), RED, shade=0.3)
        r.mirror(tib, (b + lt, 22 - tt / 2, z - tt / 2), (2, tt, tt), KNEE, shade=0.1)
        c = b + 1 + lt
        r.pair(tar, (c, 22, z), tib, rot=(0, 0, -18))
        for s in 'lr': r.bones[tar.format(s)]['parent'] = tib.format(s)
        r.mirror(tar, (c, 22 - ts / 2, z - ts / 2), (ls, ts, ts), PALE, shade=0.4, marks=seg(4))
        r.mirror(tar, (c + ls, 22 - ts / 2, z - 0.5), (2, 1, 1), CARA, shade=-0.5)   # the claw
    # Each foot's last turn is set so its claw touches the floor: nothing floats.
    for i in range(4):
        tune_foot(r, i)
    return r


def tune_foot(r, i):
    """Turn tarsus i so the claw lands on y = 0 (both sides mirror)."""
    lo, hi = -90.0, 60.0
    for _ in range(40):
        mid = (lo + hi) / 2
        for s, m in (('l', 1), ('r', -1)):
            r.bones[f'tarsus{i}_{s}']['rot'] = (0, 0, m * mid)
        place = r.place({})
        mt, tt = place[f'tarsus{i}_l']
        tip = max((c for c in r.cubes if c['bone'] == f'tarsus{i}_l'), key=lambda c: c['to'][0])
        import numpy as np
        p = mt @ np.array([tip['to'][0], (tip['frm'][1] + tip['to'][1]) / 2, (tip['frm'][2] + tip['to'][2]) / 2]) + tt
        # more turn (positive) lifts the foot
        if p[1] > 0.5: hi = mid
        else: lo = mid
    return mid


# ------------------------------------------------------------------ an egg sac
def egg_sac():
    r = Rig('egg_sac', 17)
    r.bone('base', (0, 0, 0))
    for x, z in ((-7, -2), (6, -1), (-1, 6), (0, -7)):     # silk guy-lines pinning it down
        r.cube('base', (x, 0, z), (1, 6, 1), SILK, shade=0.5)
    r.cube('base', (-6, 0, -6), (12, 1, 12), SILK, shade=-0.6, marks=grain(-1.2, 5))
    r.bone('sac', (0, 2, 0), 'base')

    def sac(f, x, y, w, h):
        if (x * 3 + y * 5) % 6 == 0: return EGGS[3]       # eggs through the silk
        if (x * 3 + y * 5) % 6 == 1: return EGGS[2]
        if (x + y) % 5 == 0: return 0.9
        return None
    r.cube('sac', (-6, 2, -6), (12, 14, 12), SILK, marks=sac)
    r.cube('sac', (-5, 16, -5), (10, 2, 10), SILK, shade=0.6, marks=sac)
    r.cube('sac', (-5, 1, -5), (10, 1, 10), SILK, shade=-0.8)
    for y in (6, 11):
        r.cube('sac', (-6.5, y, -6.5), (13, 1, 13), SILK, shade=1.2)   # wrapping bands
    r.cube('sac', (-1, 18, -1), (2, 6, 2), SILK, shade=0.8)            # the stalk up to the roof thread
    r.cube('sac', (-4, 7, -6.5), (2, 2, 1), EGGS, glow=True)
    r.cube('sac', (2, 12, 5.5), (2, 2, 1), EGGS, glow=True)
    r.cube('sac', (5.5, 5, 0), (1, 2, 2), EGGS, glow=True)
    r.cube('sac', (-6.5, 13, -1), (1, 2, 2), EGGS, glow=True)
    return r


# ------------------------------------------------------------------ a cocooned villager
def cocoon():
    r = Rig('silk_cocoon', 29)
    r.bone('base', (0, 0, 0))
    r.cube('base', (-5, 0, -5), (10, 1, 10), SILK, shade=-0.8)
    r.bone('wrap', (0, 1, 0), 'base')

    def wound(f, x, y, w, h):
        if (y * 2 + x) % 7 == 0: return -1.1
        if (y * 2 - x) % 9 == 0: return 1.0
        return None
    r.cube('wrap', (-4, 1, -4), (8, 24, 8), SILK, marks=wound)
    r.cube('wrap', (-3, 25, -3), (6, 4, 6), SILK, shade=0.4, marks=wound)
    for y in (4, 10, 16, 22):
        r.cube('wrap', (-4.5, y, -4.5), (9, 1, 9), SILK, shade=0.9)
    # The face, torn free at the top: a villager's brow and big nose, eyes wide.
    r.bone('face', (0, 22, -4), 'wrap')
    r.cube('face', (-3, 19, -4.5), (6, 6, 1), SKIN, marks=lambda f, x, y, w, h: (HAIR[0] if f == 'north' and y == 2 and x in (1, 4) else
                                                                          (BAND[3] if f == 'north' and y == 2 and x in (0, 5) else None)))
    r.cube('face', (-1, 17, -6), (2, 4, 2), SKIN, shade=-0.4)      # the nose
    r.cube('face', (-3.5, 24, -5), (7, 1, 2), SILK, shade=0.6)
    r.bone('strand', (0, 29, 0), 'wrap')
    r.cube('strand', (-0.5, 29, -0.5), (1, 12, 1), SILK, shade=0.8)
    # The torn halves, hidden inside until it is cut open.
    r.pair('flap_{}', (4, 1, 0), 'base')
    r.mirror('flap_{}', (3, 1, -4), (1, 22, 8), SILK, shade=0.2, marks=wound)
    return r


# ------------------------------------------------------------------ silk round a webbed player
def web_wrap():
    r = Rig('web_wrap', 37)
    r.bone('base', (0, 0, 0))
    for i, y in enumerate((2, 8, 14, 20, 26)):
        b = f'band{i}'
        r.bone(b, (0, y, 0), 'base')
        w = 12 - abs(i - 2)
        r.cube(b, (-w / 2, y, -w / 2), (w, 3, 1), SILK, shade=0.4, marks=grain(-1.3, 4))
        r.cube(b, (-w / 2, y, w / 2 - 1), (w, 3, 1), SILK, shade=0.0, marks=grain(-1.3, 4))
        r.cube(b, (-w / 2, y, -w / 2 + 1), (1, 3, w - 2), SILK, shade=0.2, marks=grain(-1.3, 4))
        r.cube(b, (w / 2 - 1, y, -w / 2 + 1), (1, 3, w - 2), SILK, shade=0.2, marks=grain(-1.3, 4))
    for x, z in ((-5, -5), (4, 4), (4, -5), (-5, 4)):
        r.cube('base', (x, 0, z), (1, 31, 1), SILK, shade=0.9)       # the long strands from head to feet
    r.cube('base', (-4, 30, -4), (8, 2, 8), SILK, shade=0.6, marks=grain(-1.0, 3))
    return r


# ------------------------------------------------------------------ the spit: a ball of web, a ball of acid
def glob(name, pal, seed):
    r = Rig(name, seed)
    r.bone('ball', (0, 4, 0))
    r.cube('ball', (-3, 1, -3), (6, 6, 6), pal, marks=grain(1.2, 3), glow=name.endswith('acid'))
    r.cube('ball', (-2, 0, -2), (4, 8, 4), pal, shade=0.6)
    r.cube('ball', (-4, 2, -2), (8, 4, 4), pal, shade=-0.2)
    r.cube('ball', (-2, 2, -4), (4, 4, 8), pal, shade=0.3)
    r.cube('ball', (-1, 3, 4), (2, 2, 6), pal, shade=-0.6)          # the trail
    return r


ALL = [queen, egg_sac, cocoon, web_wrap, lambda: glob('nest_web', SILK, 41), lambda: glob('nest_acid', ACID, 43)]


def items():
    """The silk skein and the venom vial: 16 x 16 pixel pictures, item definitions, the queen's egg."""
    def save(name, art, pal):
        im = Image.new('RGBA', (16, 16))
        for y, row in enumerate(art):
            for x, ch in enumerate(row):
                if ch != '.': im.putpixel((x, y), (*pal[int(ch)], 255))
        im.save(ASSETS / f'textures/item/{name}.png')
        (ASSETS / f'models/item/{name}.json').write_text(json.dumps(
            {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'lanternring:item/{name}'}}, indent='\t') + '\n', encoding='utf-8', newline='\n')
        (ASSETS / f'items/{name}.json').write_text(json.dumps(
            {'model': {'type': 'minecraft:model', 'model': f'lanternring:item/{name}'}}, indent='\t') + '\n', encoding='utf-8', newline='\n')
    save('brood_silk', [
        '................',
        '.......66.......',
        '.....665566.....',
        '...6655445566...',
        '..654433344556..',
        '..54332223345...',
        '.6543221122345..',
        '.6543210012345..',
        '.6543221122345..',
        '..54332223345...',
        '..654433344556..',
        '...6655445566...',
        '.....665566..6..',
        '.......66.....6.',
        '...............6',
        '................'], SILK)
    save('queen_venom', [
        '................',
        '......2332......',
        '......1221......',
        '.......00.......',
        '.......00.......',
        '......0..0......',
        '.....0.55.0.....',
        '....0.5445.0....',
        '...0.543345.0...',
        '...0.433334.0...',
        '...0.322223.0...',
        '...0.433334.0...',
        '....0.4334.0....',
        '.....0....0.....',
        '......0000......',
        '................'], [(40, 46, 52), (110, 70, 40), (150, 100, 60), (190, 140, 90)] + ACID[2:])
    n = 'brood_queen'
    egg_picture((0xdd, 0xe7, 0xf8), (0xbb, 0x11, 0x11)).save(ASSETS / f'textures/item/{n}_spawn_egg.png')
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
    if look: sheet(pics, 4, look / 'nest-look.png')
    items()
