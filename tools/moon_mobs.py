"""The moon's creatures, cube by cube: python tools/moon_mobs.py [--look out_folder]

Writes bbmodel/<name>.bbmodel and textures/entity/bb/<name>.png for client/moon/life, their spawn eggs, and with --look one
picture of each from four sides. Bones are posed by the classes in client/moon/life (MoonMobModels).
"""
import json, math, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
from moon_rig import Rig, hexes, sheet, ASSETS

DUST = hexes('#5f5b59 #7c7773 #98928c #b2aca5 #c9c3bb #dfdad2')
BELLY = hexes('#a3978c #c0b5a9 #d9d0c5 #ece5db #f8f4ec')
INK = hexes('#0b0a0f #15131b #221f2a #332f3e')
PINK = hexes('#6f4a58 #93667a #b4879a #cfa6b4')
ROCK = hexes('#4d4c4b #676561 #827f7a #9d9993 #b7b3ab #cecac1')
BASALT = hexes('#0f1015 #191b22 #262933 #353946 #474c5c #5d6375')
IVORY = hexes('#7d7460 #a89d83 #d0c6ac #efe8d4 #fbf8ec')
GUM = hexes('#2a0a12 #47121d #6b1f2c #933342 #b8535e')
MOONSTONE = hexes('#3c6fb4 #6aa5e0 #a2d2f7 #d4efff #f6fdff')
EMBER = hexes('#e0480e #ff7a1c #ffae4a #ffe3a6')
HELIUM = hexes('#14807c #2fb9ae #74eadb #d2fff6')
STONE = hexes('#3f4048 #575861 #70717b #8a8b95 #a5a6af #c0c1c8')
INLAY = hexes('#141722 #20263a #2f3852 #425070')
GOLD = hexes('#523c17 #7a5c26 #a5803a #cda65a #ebcf8e')
WORM = hexes('#5b4a44 #7c675d #9d8778 #bda794 #d6c3af #eadcca')
PLATE = hexes('#2b2c33 #3c3e47 #50525d #676a76 #818490 #9da0ab')


def eye(face, x, y, at, size=2, side='east', white=(246, 252, 255)):
    """A big dark eye with a light in its upper front corner, on one side of a head."""
    if face != side: return None
    dx, dy = x - at[0], y - at[1]
    if 0 <= dx < size and 0 <= dy < size: return white if dx == size - 1 and dy == 0 else INK[1]
    return None


def leg(r, names, hip, segs, pal, foot, parent=None, pals=None):
    """A chain of bones down from the hip. segs: (length, angle from straight down, (width, depth)). Positive angle: forward.
    The last length is stretched or shrunk so that the foot stands on the ground."""
    drop = hip[1] - foot[1] - sum(l * math.cos(math.radians(a)) for l, a, _ in segs[:-1])
    l, a, s = segs[-1]
    segs = segs[:-1] + [(drop / math.cos(math.radians(a)), a, s)]
    y, before = hip[1], 0
    up = parent
    for i, ((l, a, (w, d)), n) in enumerate(zip(segs, names)):
        r.pair(n, (hip[0], y, hip[2]), None, (a - before, 0, 0))
        for side in 'lr': r.bones[n.format(side)]['parent'] = up if i == 0 else up.format(side)
        before, up = a, n
        h = int(math.ceil(l + min(w, d) * 0.5))
        r.mirror(n, (hip[0] - w / 2, y - l - 0.25, hip[2] - d / 2), (w, h, d), (pals or [pal] * 9)[i])
        y -= l
    n = names[-1]
    r.pair(n, (hip[0], y, hip[2]), None, (-before, 0, 0))
    for side in 'lr': r.bones[n.format(side)]['parent'] = up.format(side)
    return y   # the sole bone's height before the bends: the foot's cubes hang from here


# ------------------------------------------------------------------ the dust hopper: ears, big feet, long tail
def hopper():
    r = Rig('dust_hopper', 3)
    r.bone('body', (0, 8, 3))
    back = lambda f, x, y, w, h: -0.9 if f == 'up' and abs(x - w / 2 + 0.5) < 1.1 else BELLY[2] if f == 'down' else (1.1 if f in ('east', 'west') and y > h - 3 else None)
    r.cube('body', (-4, 5, 1), (8, 7, 7), DUST, marks=back)
    r.cube('body', (-3, 6, 7), (6, 5, 2), DUST, marks=lambda f, x, y, w, h: BELLY[3] if f == 'south' and y > 1 else None)
    r.bone('chest', (0, 9, 1), 'body')
    r.cube('chest', (-3, 6, -4), (6, 6, 6), DUST, marks=lambda f, x, y, w, h: (BELLY[3] if y > 1 else None) if f == 'north' else BELLY[2] if f == 'down' else (-0.9 if f == 'up' and 2 <= x <= 3 else None))
    r.bone('head', (0, 11, -3), 'chest')

    def face(f, x, y, w, h):
        e = eye(f, x, y, (2, 1), 2) or (eye(f, w - 1 - x, y, (2, 1), 2, 'west'))
        if e: return e
        if f in ('east', 'west') and y >= 4: return BELLY[3]
        if f == 'north' and y >= 3: return BELLY[3]
        return None
    r.cube('head', (-3, 9, -9), (6, 6, 6), DUST, marks=face)
    r.cube('head', (-2, 9, -11), (4, 3, 2), DUST, shade=0.6, marks=lambda f, x, y, w, h: PINK[1] if f == 'north' and y == 0 and x in (1, 2) else BELLY[3] if y > 0 and f != 'up' else None)
    r.cube('head', (-1, 8, -10), (2, 1, 1), IVORY)
    for s, n in ((1, 'l'), (-1, 'r')):   # whiskers
        r.cube('head', (2 if s > 0 else -5, 10, -10), (3, 1, 1), INK, name=f'whisk{n}', rot=(0, s * 20, 0), origin=(s * 2, 10, -10), inflate=-0.4)
    r.pair('ear_{}', (2, 14, -5), 'head', (-12, 0, -14))
    inner = lambda f, x, y, w, h: PINK[1 + (y > h / 2)] if f == 'north' and x == 1 and 1 <= y else None
    r.mirror('ear_{}', (0.5, 14, -5.5), (3, 8, 1), DUST, marks=inner)
    r.pair('eartip_{}', (2, 22, -5), 'ear_{}', (-10, 0, 0))
    for s in 'lr': r.bones[f'ear_{s}']['parent'] = 'head'
    r.mirror('eartip_{}', (1, 21.6, -5.5), (2, 5, 1), DUST, shade=-1.2, marks=lambda f, x, y, w, h: INK[2] if y < 2 else None)
    r.pair('arm_{}', (2, 8, -3), None)
    for s in 'lr': r.bones[f'arm_{s}']['parent'] = 'chest'
    r.mirror('arm_{}', (1.5, 4, -4), (1, 4, 2), DUST)
    r.mirror('arm_{}', (1.5, 3, -5), (1, 1, 2), BELLY)
    # Haunch, shin back, long foot forward.
    r.pair('thigh_{}', (4, 9, 4), None)
    for s in 'lr': r.bones[f'thigh_{s}']['parent'] = 'body'
    r.mirror('thigh_{}', (3, 3, 1), (3, 7, 7), DUST, shade=0.2)
    r.pair('shin_{}', (4.5, 4, 2), 'thigh_{}')
    r.mirror('shin_{}', (3.5, 2, 2), (2, 2, 8), DUST, shade=-0.6)
    r.pair('foot_{}', (4.5, 2.5, 9), 'shin_{}')
    r.mirror('foot_{}', (3.5, 0, 8), (2, 3, 2), DUST, shade=-0.4)
    r.mirror('foot_{}', (3, 0, -2), (3, 1, 11), BELLY, marks=lambda f, x, y, w, h: DUST[2] if f == 'up' and y > 2 else INK[2] if f == 'north' and x != 1 else None)
    r.bone('tail1', (0, 8, 8), 'body', (-28, 0, 0))
    r.cube('tail1', (-0.5, 7.5, 8), (1, 1, 9), DUST, shade=-0.5)
    r.bone('tail2', (0, 8, 17), 'tail1', (14, 0, 0))
    r.cube('tail2', (-0.5, 7.5, 17), (1, 1, 8), DUST, shade=-0.8)
    r.bone('tuft', (0, 8, 24), 'tail2', (8, 0, 0))
    r.cube('tuft', (-1.5, 6.5, 24), (3, 3, 4), INK, shade=1)
    r.cube('tuft', (-1, 7, 28), (2, 2, 2), BELLY, shade=1)
    return r


# ------------------------------------------------------------------ the shellback: a walking crater with moonstone on it
def shellback():
    r = Rig('shellback', 5)
    r.bone('body', (0, 8, 0))
    r.cube('body', (-8, 5, -10), (16, 4, 20), BASALT, shade=0.8)
    r.bone('shell', (0, 8, 0), 'body')

    def crater(cx, cz, rad):
        def at(x, y):
            d = math.hypot(x + 0.5 - cx, (y + 0.5 - cz))
            if d < rad * 0.62: return -1.9
            if d < rad: return -0.9
            if d < rad + 1.1: return 1.4
            return None
        return at
    big, small, third = crater(5, 4.5, 2.4), crater(14, 15, 2.6), crater(4, 17, 1.8)
    r.cube('shell', (-11, 7, -13), (22, 4, 26), ROCK, marks=lambda f, x, y, w, h: (-1.6 if y == h - 1 or (x % 5 == 4 and y > 0) else None) if f not in ('up', 'down') else -2 if f == 'down' else None)
    r.cube('shell', (-9, 11, -11), (18, 4, 22), ROCK, shade=0.15, marks=lambda f, x, y, w, h: (small(x, y) or third(x, y)) if f == 'up' else (-1.3 if x % 6 == 5 else None) if f != 'down' else None)
    r.cube('shell', (-6, 15, -8), (12, 3, 16), ROCK, shade=0.35, marks=lambda f, x, y, w, h: (big(x, y) or crater(8.5, 11.5, 2)(x, y)) if f == 'up' else None)
    r.cube('shell', (-5, 11, -14), (10, 2, 3), ROCK, shade=0.3)
    for z, s in ((-9, 5), (-2, 5), (5, 5)): r.mirror('shell', (11, 8, z), (1, 2, s), ROCK, shade=-0.3)
    r.cube('shell', (-7, 8, 13), (14, 2, 1), ROCK, shade=-0.3)
    # Moonstone grows out of the craters: three clumps, each its own bone, so each can be broken off.
    for i, (x, y, z, parts) in enumerate((
            (-2, 17, -4, ((3, 8, 3, 0, 0, 10, -12), (2, 5, 2, 3, 1, -16, -24), (2, 4, 2, -2, 2, 22, 18))),
            (5, 14, 5, ((3, 7, 3, 0, 0, -14, -22), (2, 4, 2, -2, 2, 16, 8), (1, 4, 1, 2, -2, 20, -30))),
            (-5, 14, 6, ((2, 6, 2, 0, 0, 16, 18), (2, 4, 2, 2, 2, 24, -6), (1, 3, 1, -2, 0, -10, 30))))):
        r.bone(f'crystal{i}', (x, y, z), 'shell')
        for j, (w, h, d, ox, oz, rx, rz) in enumerate(parts):
            r.cube(f'crystal{i}', (x + ox - w / 2, y - 1, z + oz - d / 2), (w, h, d), MOONSTONE, glow=True, rot=(rx, 0, rz), origin=(x + ox, y - 1, z + oz),
                   marks=lambda f, px, py, w, h: (MOONSTONE[4] if f == 'up' else MOONSTONE[3] if px == 0 and py < h * 0.6 else MOONSTONE[min(3, max(0, 3 - py * 4 // h))]))
    skin = lambda f, x, y, w, h: -1.1 if (x * 7 + y * 5) % 11 == 0 else None
    r.bone('neck', (0, 9, -10), 'body')
    r.cube('neck', (-3, 6, -16), (6, 5, 7), BASALT, shade=1.1, marks=lambda f, x, y, w, h: -1.2 if f in ('up', 'east', 'west') and (y if f == 'up' else x) % 2 == 0 else None)
    r.bone('head', (0, 9, -15), 'neck')

    def face(f, x, y, w, h):
        e = eye(f, x, y, (4, 1), 2) or eye(f, w - 1 - x, y, (4, 1), 2, 'west')
        return e or skin(f, x, y, w, h)
    r.cube('head', (-4, 7, -22), (8, 5, 8), BASALT, shade=1.4, marks=face)
    r.cube('head', (-3, 7, -25), (6, 4, 3), ROCK, shade=-0.2, marks=lambda f, x, y, w, h: INK[1] if f == 'north' and y == 1 and x in (1, 4) else None)
    r.cube('head', (-2, 6, -25), (4, 1, 1), ROCK, shade=0.6)
    r.mirror('head', (2, 12, -21), (2, 1, 5), ROCK)
    r.cube('head', (-1, 12, -19), (2, 1, 4), ROCK, shade=-0.4)
    r.bone('jaw', (0, 7, -16), 'head')
    r.cube('jaw', (-3, 5, -23), (6, 2, 8), BASALT, shade=0.8, marks=lambda f, x, y, w, h: GUM[3] if f == 'up' else None)
    for part, z in (('front', -8), ('back', 8)):
        n = part + '_{}'
        r.pair(n, (8, 8, z), None)
        for s in 'lr': r.bones[f'{part}_{s}']['parent'] = 'body'
        r.mirror(n, (5, 0, z - 3), (6, 9, 6), BASALT, shade=1.0, marks=lambda f, x, y, w, h: -1.3 if f not in ('up', 'down') and y % 3 == 2 else None)
        for x in (5, 7, 9): r.mirror(n, (x, 0, z - 4), (2, 2, 1), ROCK, shade=0.4)
    r.bone('tail', (0, 8, 10), 'body', (18, 0, 0))
    r.cube('tail', (-2, 6, 10), (4, 4, 7), BASALT, shade=1.0)
    r.bone('tail2', (0, 8, 16), 'tail', (10, 0, 0))
    r.cube('tail2', (-1, 7, 16), (2, 2, 5), ROCK, shade=-0.4)
    return r


# ------------------------------------------------------------------ the rille stalker: a boulder until it stands up
def stalker():
    r = Rig('rille_stalker', 11)
    ribs = lambda f, x, y, w, h: -1.3 if f in ('east', 'west') and x % 3 == 1 and 2 < y < h - 1 else None
    r.bone('body', (0, 20, 2))
    r.cube('body', (-3, 16, -3), (6, 6, 10), BASALT, marks=ribs)
    r.bone('chest', (0, 20, -2), 'body')
    r.cube('chest', (-5, 13, -12), (10, 10, 11), BASALT, shade=0.2, marks=ribs)
    r.cube('chest', (-3, 12, -11), (6, 1, 8), BASALT, shade=-0.5)
    r.bone('hips', (0, 20, 6), 'body')
    r.cube('hips', (-4, 15, 5), (8, 8, 9), BASALT, shade=0.2)
    # The back is moon rock: three slabs that lie shut when it plays dead and lift like hackles.
    crack = lambda f, x, y, w, h: -1.8 if f == 'up' and (x * 3 + y * 5) % 13 == 0 else (-1.2 if f not in ('up', 'down') and y == h - 1 else None)
    for n, parent, at, size in (('plate1', 'chest', (-6, 22, -13), (12, 3, 9)), ('plate2', 'body', (-5, 22, -5), (10, 3, 9)), ('plate3', 'hips', (-5, 22, 3), (10, 3, 9))):
        r.bone(n, (0, 23, at[2] + size[2]), parent)
        r.cube(n, at, size, ROCK, marks=crack)
        r.cube(n, (at[0] + 2, 25, at[2] + 2), (size[0] - 4, 1, size[2] - 3), ROCK, shade=0.5, marks=crack)
        r.mirror(n, (size[0] / 2 - 1, 20, at[2] + 1), (2, 3, size[2] - 3), ROCK, shade=-0.6)
    r.bone('neck', (0, 20, -11), 'chest', (14, 0, 0))
    r.cube('neck', (-3, 16, -17), (6, 7, 8), BASALT, shade=0.1)
    r.cube('neck', (-2, 23, -16), (4, 1, 6), ROCK, shade=-0.3)
    r.bone('head', (0, 20, -16), 'neck', (-10, 0, 0))
    r.cube('head', (-4, 17, -23), (8, 6, 8), BASALT, shade=0.5)
    r.cube('head', (-3, 17, -29), (6, 4, 6), BASALT, shade=0.6, marks=lambda f, x, y, w, h: INK[0] if f == 'north' and y == 1 and x in (1, 4) else GUM[2] if y == h - 1 and f != 'up' else None)
    r.cube('head', (-4, 23, -23), (8, 1, 7), ROCK, marks=crack)
    r.cube('head', (-2, 21, -28), (4, 1, 5), ROCK, shade=-0.2)
    r.mirror('head', (3, 22, -25), (2, 1, 5), ROCK, shade=0.4, rot=(8, 0, -14))   # brows
    r.mirror('head', (1.6, 21, -23.7), (2, 1, 1), EMBER, glow=True)
    r.mirror('head', (3.4, 20, -22.6), (1, 1, 2), EMBER, glow=True)
    r.mirror('head', (3, 24, -18), (2, 5, 2), ROCK, shade=-0.5, rot=(-38, 0, -16))   # horns swept back
    for x, z, h in ((2, -29, 3), (2, -27, 1), (2, -25, 2), (0.6, -29, 1)):
        r.mirror('head', (x, 17 - h, z), (1, h, 1), IVORY, shade=0.5)
    r.bone('jaw', (0, 18, -17), 'head')
    r.cube('jaw', (-3, 15, -28), (6, 2, 12), BASALT, shade=0.3, marks=lambda f, x, y, w, h: GUM[2 + (y % 3 == 0)] if f == 'up' else None)
    r.cube('jaw', (-1, 17, -26), (2, 1, 9), GUM, shade=1.4)
    for z, h in ((-28, 2), (-26, 1), (-24, 2), (-22, 1)): r.mirror('jaw', (1.8, 17, z), (1, h, 1), IVORY, shade=0.5)
    y = leg(r, ['fore_{}', 'arm_{}', 'paw_{}'], (5, 21, -8), [(9, -24, (3, 5)), (8, 16, (2, 3))], BASALT, (0, 2.6, 0), 'chest')
    paw(r, 'paw_{}', 5, y, -8)
    y = leg(r, ['thigh_{}', 'shin_{}', 'hock_{}', 'foot_{}'], (4.5, 21, 10), [(8, 20, (4, 7)), (8, -46, (3, 4)), (5, 10, (2, 3))], BASALT, (0, 2.4, 0), 'hips')
    paw(r, 'foot_{}', 4.5, y, 10)
    r.mirror('fore_{}', (5.5, 13, -11), (2, 7, 5), ROCK, shade=-0.7)
    r.bone('tail1', (0, 20, 13), 'hips', (18, 0, 0))
    r.cube('tail1', (-2, 18, 13), (4, 4, 9), BASALT)
    r.bone('tail2', (0, 20, 21), 'tail1', (-8, 0, 0))
    r.cube('tail2', (-1.5, 18.5, 21), (3, 3, 9), BASALT)
    r.bone('tail3', (0, 20, 29), 'tail2', (-14, 0, 0))
    r.cube('tail3', (-1, 19, 29), (2, 2, 8), BASALT, shade=-0.3)
    r.cube('tail3', (-2, 18, 35), (4, 4, 5), ROCK)
    r.mirror('tail3', (1.5, 19.5, 36), (3, 1, 2), ROCK, shade=0.5, rot=(0, 24, 0))
    return r


def paw(r, n, x, y, z):
    """Pads, three toes and their claws, hung from the ankle at height y (before the leg's bends)."""
    b = y - 2.6
    r.mirror(n, (x - 2, b, z - 4), (4, 3, 6), BASALT, shade=0.5)
    for dx in (-2, -0.5, 1):
        r.mirror(n, (x + dx, b, z - 6), (1, 2, 2), BASALT, shade=0.8)
        r.mirror(n, (x + dx, b, z - 8), (1, 1, 2), IVORY, shade=0.4)
    r.mirror(n, (x - 0.5, b, z + 2), (1, 1, 2), IVORY, shade=-0.4)


# ------------------------------------------------------------------ the moon sentinel: the ruins' own statue
def sentinel():
    r = Rig('moon_sentinel', 17)
    seams = lambda f, x, y, w, h: -1.7 if (y % 6 == 5 and h > 6) or (f in ('north', 'south') and w > 9 and x == (4 if (y // 6) % 2 else w - 5) and h > 6) else None
    worn = lambda f, x, y, w, h: seams(f, x, y, w, h) or (1.1 if (x * 5 + y * 3) % 17 == 0 else None)
    rune = lambda f, x, y, w, h: INLAY[2] if f in ('north', 'south') and (y in (1, h - 2) or x in (1, w - 2)) else None
    r.bone('pelvis', (0, 22, 0))
    r.cube('pelvis', (-7, 19, -5), (14, 6, 10), STONE, marks=worn)
    r.cube('pelvis', (-8, 23, -6), (16, 2, 12), GOLD)
    r.cube('pelvis', (-4, 11, -6), (8, 12, 1), INLAY, marks=lambda f, x, y, w, h: GOLD[3] if f == 'north' and (y == h - 1 or abs(x - 3.5) > 3 or (abs(x - 3.5) < 1 and 3 < y < 8)) else None)
    r.cube('pelvis', (-4, 12, 5), (8, 11, 1), INLAY)
    r.bone('torso', (0, 25, 0), 'pelvis')
    r.cube('torso', (-6, 20, -4), (12, 10, 8), STONE, shade=-0.7, marks=seams)
    r.cube('torso', (-12, 30, -7), (24, 14, 14), STONE, marks=worn)
    r.cube('torso', (-9, 44, -5), (18, 2, 10), STONE, shade=0.5, marks=worn)
    r.cube('torso', (-5, 31, -8), (10, 10, 1), GOLD, marks=lambda f, x, y, w, h: INK[0] if f == 'north' and 1 < x < 8 and 1 < y < 8 else None)
    r.bone('core', (0, 36, -8), 'torso')
    r.cube('core', (-2, 34, -8.6), (4, 4, 1), MOONSTONE, glow=True)
    r.mirror('torso', (6.5, 32, -7.3), (1, 9, 1), MOONSTONE, glow=True, marks=lambda f, x, y, w, h: MOONSTONE[1 + (y % 3 == 0)])
    r.cube('torso', (-3, 28, 7), (6, 17, 2), STONE, shade=-0.4, marks=seams)
    r.mirror('torso', (5, 33, 7), (4, 9, 1), INLAY, marks=lambda f, x, y, w, h: GOLD[2] if f == 'south' and x in (0, 3) else None)
    r.bone('head', (0, 45, -2), 'torso')
    r.cube('head', (-5, 45, -8), (10, 10, 10), STONE, shade=0.2, marks=lambda f, x, y, w, h: INK[0] if f == 'north' and y in (4, 5) and 0 < x < w - 1 else worn(f, x, y, w, h) if f != 'north' else (-1.4 if y > 6 and x % 2 == 0 else None))
    r.mirror('head', (1, 49.6, -8.3), (3, 1, 1), MOONSTONE, glow=True, marks=lambda f, x, y, w, h: MOONSTONE[3])
    r.cube('head', (-5, 51, -9), (10, 2, 2), GOLD)
    r.cube('head', (-1, 55, -8), (2, 4, 9), GOLD, shade=-0.3)
    r.cube('head', (-1, 55, 1), (2, 2, 3), GOLD, shade=-0.8)
    r.mirror('head', (5, 46, -6), (1, 7, 6), GOLD, marks=lambda f, x, y, w, h: INLAY[2] if f == 'east' and 0 < x < w - 1 and 0 < y < h - 1 else None)
    for side, s in (('l', 1), ('r', -1)):
        n = 'arm_' + side
        x = lambda a, w: a if s > 0 else -a - w
        r.bone(n, (s * 15, 40, 0), 'torso')
        r.cube(n, (x(12, 10), 35, -6), (10, 10, 12), STONE, shade=0.3, marks=worn)
        r.cube(n, (x(13, 8), 45, -4), (8, 1, 8), GOLD)
        r.cube(n, (x(14, 7), 25, -4), (7, 11, 8), STONE, shade=-0.5, marks=seams)
        f = 'fore_' + side
        r.bone(f, (s * 17.5, 26, 0), n)
        if s > 0:   # a fist
            r.cube(f, (13, 13, -5), (9, 14, 10), STONE, shade=0.2, marks=worn)
            r.cube(f, (12.5, 14, -5.5), (10, 2, 11), GOLD)
            r.bone('hand_l', (17.5, 13, 0), f)
            r.cube('hand_l', (14, 6, -5), (8, 7, 9), STONE, shade=-0.2, marks=lambda f, x, y, w, h: -2 if f in ('north', 'east') and y > 2 and x % 2 == 1 else None)
            r.cube('hand_l', (12, 8, -5), (2, 5, 4), STONE, shade=-0.2)
        else:       # the arm is the hammer
            r.cube(f, (-21, 16, -4), (7, 11, 8), STONE, shade=0.1, marks=worn)
            r.bone('hammer', (-17.5, 16, 0), f)
            r.cube('hammer', (-25, 4, -10), (15, 12, 20), STONE, marks=worn)
            r.cube('hammer', (-26, 5, -7), (17, 10, 3), GOLD)
            r.cube('hammer', (-26, 5, 4), (17, 10, 3), GOLD)
            r.cube('hammer', (-25.4, 8, -3), (16, 4, 6), MOONSTONE, glow=True, marks=lambda f, x, y, w, h: MOONSTONE[1 + ((x + y) % 3 == 0)])
    r.pair('leg_{}', (5.5, 21, 0), None)
    for s in 'lr': r.bones[f'leg_{s}']['parent'] = 'pelvis'
    r.mirror('leg_{}', (2, 11, -4), (7, 11, 8), STONE, shade=-0.5, marks=seams)
    r.pair('shin_{}', (5.5, 11, 0), 'leg_{}')
    r.mirror('shin_{}', (1, 2, -5), (9, 10, 10), STONE, shade=0.2, marks=worn)
    r.mirror('shin_{}', (2, 9, -6), (7, 4, 1), GOLD)
    r.mirror('shin_{}', (0.5, 0, -8), (10, 3, 13), STONE, shade=0.1, marks=seams)
    return r


# ------------------------------------------------------------------ the tube borer: a head, many rings, a tail
def ring_marks(f, x, y, w, h):
    if f in ('north', 'south'): return -2.2
    along = y if f in ('up', 'down') else x
    return -1.5 if along % 7 == 6 else 0.7 if along % 7 == 0 else None


def borer_head():
    r = Rig('borer_head', 23)
    r.bone('skull', (0, 20, 0))
    throat = lambda f, x, y, w, h: ring_marks(f, x, y, w, h)
    r.cube('skull', (-14, 4, -8), (28, 32, 24), WORM, marks=throat)
    r.cube('skull', (-19, 9, -7), (38, 22, 22), WORM, marks=throat)

    def maw(f, x, y, w, h):
        if f != 'north': return GUM[2]
        d = max(abs(x - w / 2 + 0.5), abs(y - h / 2 + 0.5))
        return INK[0] if d < 5 else GUM[0] if d < 7 else GUM[1 + int(d) % 2] if d < 10 else GUM[3]
    r.cube('skull', (-13, 7, -11), (26, 26, 3), GUM, marks=maw)
    # A ring of back teeth deep in the throat.
    for i in range(10):
        a = i * math.pi / 5 + 0.3
        r.cube('skull', (math.cos(a) * 8.5 - 1, 20 + math.sin(a) * 8.5 - 1, -14), (2, 2, 4), IVORY, inflate=-0.1)
    shell = lambda f, x, y, w, h: -2 if f == 'up' and (x + (y // 4) * 3) % 9 == 0 else (1.2 if f == 'up' and y < 2 else None)
    r.cube('skull', (-16, 35, -10), (32, 4, 22), PLATE, marks=shell)
    r.cube('skull', (-11, 39, -8), (22, 2, 18), PLATE, shade=0.5, marks=shell)
    r.cube('skull', (-3, 41, -6), (6, 3, 14), PLATE, shade=0.9)
    r.mirror('skull', (18, 13, -9), (3, 22, 20), PLATE, marks=lambda f, x, y, w, h: -1.8 if f == 'east' and (y + x // 5) % 8 == 0 else None)
    r.mirror('skull', (20.4, 16, -4), (2, 5, 5), HELIUM, glow=True)
    r.mirror('skull', (20.4, 24, 2), (2, 4, 4), HELIUM, glow=True)
    r.mirror('skull', (10, 2, -5), (6, 3, 16), PLATE, shade=-0.8)
    inner = lambda side: lambda f, x, y, w, h: (GUM[3 - ((x + y) % 4 == 0)] if f == side else None)
    ridges = lambda side, w0: lambda f, x, y, w, h: GUM[3 - ((x + y) % 4 == 0)] if f == side else (-1.5 if (y if f in ('up', 'down') else x) % 5 == 4 else None)
    # Four petals shut into a drill; each has a hooked tip and teeth down both edges.
    r.bone('petal_u', (0, 35, -9), 'skull')
    r.cube('petal_u', (-10, 30, -25), (20, 6, 16), PLATE, marks=ridges('down', 0))
    r.cube('petal_u', (-7, 28, -35), (14, 6, 10), PLATE, shade=0.3, marks=ridges('down', 0))
    r.cube('petal_u', (-3, 25, -42), (6, 6, 7), IVORY, shade=-0.6)
    r.cube('petal_u', (-1, 22, -43), (2, 5, 3), IVORY, shade=0.3)
    r.bone('petal_d', (0, 5, -9), 'skull')
    r.cube('petal_d', (-10, 4, -25), (20, 6, 16), PLATE, shade=-0.6, marks=ridges('up', 0))
    r.cube('petal_d', (-7, 6, -35), (14, 6, 10), PLATE, shade=-0.4, marks=ridges('up', 0))
    r.cube('petal_d', (-3, 9, -42), (6, 6, 7), IVORY, shade=-0.9)
    r.cube('petal_d', (-1, 13, -43), (2, 5, 3), IVORY, shade=0.3)
    for side, s in (('l', 1), ('r', -1)):
        n = 'petal_' + side
        x = lambda a, w: a if s > 0 else -a - w
        face = 'west' if s > 0 else 'east'
        r.bone(n, (s * 15, 20, -9), 'skull')
        r.cube(n, (x(11, 6), 10, -25), (6, 20, 16), PLATE, marks=ridges(face, 0))
        r.cube(n, (x(9, 6), 13, -35), (6, 14, 10), PLATE, shade=0.2, marks=ridges(face, 0))
        r.cube(n, (x(6, 6), 17, -42), (6, 6, 7), IVORY, shade=-0.6)
        r.cube(n, (x(3, 5), 19, -43), (5, 2, 3), IVORY, shade=0.3)
        for z, l in ((-13, 4), (-18, 5), (-23, 4), (-29, 4), (-33, 3)):
            e = 2 if z < -25 else 0
            for y in (12 + e * 1.5, 26 - e * 1.5): r.cube(n, (x(11 - l + (0 if z > -25 else -2), l), y, z), (l, 2, 2), IVORY, shade=0.4)
    for z, l in ((-13, 4), (-18, 5), (-23, 4), (-29, 4), (-33, 3)):
        e = 0 if z > -25 else 2
        for xx in (-7 + e, 5 - e):
            r.cube('petal_u', (xx, (30 if z > -25 else 28) - l, z), (2, l, 2), IVORY, shade=0.4)
            r.cube('petal_d', (xx, 10 if z > -25 else 12, z), (2, l, 2), IVORY, shade=0.4)
    # Feelers: it hears with these.
    for i, (x, y) in enumerate(((13, 33), (18, 10))):
        for side, s in (('l', 1), ('r', -1)):
            n = f'feeler{i}_{side}'
            r.bone(n, (s * x, y, -8), 'skull', (0, -s * 38, s * (14 if i == 0 else -14)))
            r.cube(n, (s * x - 1, y - 1, -20), (2, 2, 12), WORM, shade=0.4)
            r.bone(n + '2', (s * x, y, -20), n, (0, s * 26, 0))
            r.cube(n + '2', (s * x - 0.5, y - 0.5, -32), (1, 1, 12), WORM, shade=1)
            r.cube(n + '2', (s * x - 1, y - 1, -34), (2, 2, 2), HELIUM, glow=True)
    return r


def borer_segment():
    r = Rig('borer_segment', 29)
    r.bone('ring', (0, 20, 0))
    r.cube('ring', (-14, 4, -13), (28, 32, 26), WORM, marks=ring_marks)
    r.cube('ring', (-19, 9, -12), (38, 22, 24), WORM, marks=ring_marks)
    r.bone('plate', (0, 36, 12), 'ring')
    shell = lambda f, x, y, w, h: -2 if f == 'up' and (x * 2 + (y // 5) * 7) % 13 == 0 else (1.3 if f == 'up' and y > h - 3 else -1.4 if f == 'up' and y < 3 else None)
    r.cube('plate', (-16, 34, -12), (32, 4, 24), PLATE, marks=shell)
    r.cube('plate', (-11, 38, -9), (22, 2, 18), PLATE, shade=0.4, marks=shell)
    r.cube('plate', (-2, 40, -4), (4, 4, 8), PLATE, shade=0.9, rot=(-18, 0, 0))
    r.mirror('plate', (18, 18, -11), (3, 18, 22), PLATE, shade=-0.1, marks=lambda f, x, y, w, h: -1.8 if f == 'east' and (y + x // 5) % 8 == 0 else None)
    r.mirror('ring', (19, 12, -4), (2, 5, 7), HELIUM, glow=True)
    r.pair('foot_{}', (11, 7, 0), None)
    for s in 'lr': r.bones[f'foot_{s}']['parent'] = 'ring'
    r.mirror('foot_{}', (8, 1, -4), (7, 7, 8), WORM, shade=-0.8)
    r.mirror('foot_{}', (14, 0, -3), (4, 3, 2), IVORY, shade=-0.5)
    r.mirror('foot_{}', (14, 0, 1), (4, 3, 2), IVORY, shade=-0.5)
    return r


def borer_tail():
    r = Rig('borer_tail', 31)
    r.bone('ring', (0, 20, 0))
    r.cube('ring', (-12, 7, -13), (24, 27, 14), WORM, marks=ring_marks)
    r.cube('ring', (-15, 11, -12), (30, 19, 12), WORM, marks=ring_marks)
    r.cube('ring', (-13, 32, -12), (26, 4, 16), PLATE)
    r.mirror('ring', (15, 13, -8), (1, 5, 5), HELIUM, glow=True)
    r.bone('tail1', (0, 20, 0), 'ring')
    r.cube('tail1', (-9, 10, 0), (18, 20, 12), WORM, shade=-0.2, marks=ring_marks)
    r.cube('tail1', (-8, 28, 0), (16, 4, 14), PLATE)
    r.bone('tail2', (0, 20, 12), 'tail1')
    r.cube('tail2', (-6, 13, 11), (12, 14, 11), WORM, shade=-0.4, marks=ring_marks)
    r.cube('tail2', (-5, 25, 12), (10, 4, 12), PLATE)
    r.bone('sting', (0, 20, 21), 'tail2')
    r.cube('sting', (-3, 16, 21), (6, 7, 9), PLATE, shade=0.4)
    r.cube('sting', (-2, 18, 30), (4, 4, 7), IVORY, shade=-0.4)
    r.cube('sting', (-1, 19, 37), (2, 2, 6), IVORY, shade=0.4)
    r.mirror('sting', (3, 18, 22), (5, 2, 4), IVORY, rot=(0, 30, 0), origin=(3, 19, 22))
    return r


ALL = [hopper, shellback, stalker, sentinel, borer_head, borer_segment, borer_tail]

if __name__ == '__main__':
    look = Path(sys.argv[sys.argv.index('--look') + 1]) if '--look' in sys.argv else None
    only = sys.argv[sys.argv.index('--only') + 1].split(',') if '--only' in sys.argv else None
    for f in ALL:
        if only and f.__name__ not in only: continue
        rig = f()
        rig.save()
        if look:
            look.mkdir(parents=True, exist_ok=True)
            sheet([rig.look(yaw=y, pitch=p) for y, p in ((35, 14), (90, 4), (0, 6), (205, 28))], 4, look / f'{rig.name}.png')
