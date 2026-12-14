"""Deep life: packs every sea creature into assets/lanternring/vox/<name>.vox.

    python tools/deeplife_mobs.py [--only manta,angler] [--look <folder>]

J's own Builder creatures (megalodon, kraken, reef crab, wreck crab, lion's mane jellyfish) are cut into cubes from
their .glb files; the rest are written here as painted cubes on joints. --look draws each one with its clips.
"""
import argparse, math
from pathlib import Path
from vox_mob import Creature, Part, from_glb, picture, sheet

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'src/main/resources/assets/lanternring/vox'
MINE = Path(r'C:\Users\Josh\Documents\LanternLive\creatures')
sin, cos, pi = math.sin, math.cos, math.pi
TAU = 2 * pi


def rnd(x, y, z, salt=0):
    n = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (salt * 2654435761)
    n = (n ^ (n >> 13)) * 1274126177 & 0xffffffff
    return ((n ^ (n >> 16)) & 0xffff) / 65535


def pick(v, *cols):
    return cols[min(len(cols) - 1, max(0, int(v * len(cols))))]


def mix(a, b, f, steps=6):
    f = round(max(0, min(1, f)) * steps) / steps
    return tuple(round(p + (q - p) * f) for p, q in zip(a, b))


def lit(rgb, g=14):
    return (*rgb, g)


# ---- J's creatures ---------------------------------------------------------------------------------------------------
def megalodon():
    cyan = lambda r, g, b: 10 if b > 150 and g > 130 and r < g - 35 else 0
    return from_glb(MINE / 'shark/megalodon_a100.glb',
                    [('mega_swim', 'swim', True), ('mega_swim_fast', 'fast', True), ('mega_bite_lunge', 'lunge', False, 3.2, 6.4),
                     ('mega_bite_shake', 'shake', False), ('mega_circle_inspect', 'circle', True, 0, 8), ('mega_bump_test', 'bump', False),
                     ('mega_hurt', 'hurt', False), ('mega_death_belly_up', 'death', False), ('mega_tail_slap', 'slap', False)],
                    cell=0.2, drop='blood|chunk|crab|prey|splash|bubble', fine=[('jaw', 0.11), ('eye', 0.08), ('head', 0.15)], glow=cyan, colours=36)


def kraken():
    eye = lambda r, g, b: 11 if r > 170 and g > 120 and b < 110 else 0
    return from_glb(MINE / 'kraken/kraken_a101.glb',
                    [('kraken_idle', 'idle', True), ('kraken_crawl', 'crawl', True), ('kraken_swim_jet', 'swim', True), ('kraken_grab', 'grab', False),
                     ('kraken_slam_arms', 'slam', False), ('kraken_display_spread', 'threat', False), ('kraken_startle_ink', 'ink', False),
                     ('kraken_hurt', 'hurt', False), ('kraken_death', 'death', False), ('kraken_rest_sleep', 'sleep', True)],
                    cell=0.36, drop='chunk|prey|fish|boat|ship|raft|camo|hatch|juven|bubble|ink|splash|sand', fine=[('eye', 0.18), ('beak', 0.18)],
                    glow=eye, colours=40, fps=7)


def reef_crab():
    return from_glb(MINE / 'spidercrab/takes_r5/crab5_reef.glb',
                    [('crab_idle', 'idle', True), ('crab_walk', 'walk', True), ('crab_threat', 'threat', False), ('crab_dormant', 'sleep', True),
                     ('crab_crush_stone_wall', 'crush', False, 0, 3.6), ('crab_hurt', 'hurt', False), ('crab_death', 'death', False), ('crab_look', 'look', False)],
                    cell=0.30, drop='chunk|fish|shark|boat|wall|post|bubble|sand', fine=[('eye', 0.14)], colours=48, fps=8)


def wreck_crab():
    return from_glb(MINE / 'spidercrab/takes_r6/crab6_wreck.glb',
                    [('crab_idle', 'idle', True), ('crab_walk', 'walk', True), ('crab_threat', 'threat', False), ('crab_dormant', 'sleep', True),
                     ('crab_fight_inside', 'fight', False, 0.4, 4.6), ('crab_snuggle_in', 'settle', False)],
                    cell=0.46, drop='chunk|fish|shark|post|bubble|sand', fine=[('eye', 0.14)], colours=48, fps=8)


def lions_mane():
    # It lives where daylight ends, so its own light is in the skin: the bell's pale ribs and the tentacle tips.
    glow = lambda r, g, b: 9 if r > 150 and g > 95 else 0
    return from_glb(MINE / 'spidercrab/takes_r5/crab5_jelly.glb',
                    [('crab_idle', 'idle', True), ('crab_walk', 'swim', True), ('crab_threat', 'threat', False), ('crab_dormant', 'sleep', True)],
                    cell=0.42, drop='chunk|fish|bubble|sand', glow=glow, colours=36, fps=7)


# ---- New ones --------------------------------------------------------------------------------------------------------
def manta():
    """Oceanic manta: flat diamond, horns rolled by the mouth, white belly with its own blots. 5.6 blocks across."""
    back, back2, edge, white, blot = (28, 34, 52), (38, 47, 70), (62, 76, 104), (214, 222, 230), (70, 78, 96)

    def paint(x, y, z, s=0):
        if y < 0: return blot if rnd(x // 2, 5, z // 2, 1) > 0.86 else white
        mark = abs(abs(x) - 7 - (z + 10) * 0.35) < 2.2 and -12 < z < 0   # the pale shoulder bars every manta has
        return edge if mark else back2 if rnd(x // 2, y, z // 2) > 0.6 else back

    body = Part('body').slab(-15, 18, lambda z: (max(2.2, 8 * (1 - ((z + 1) / 19) ** 2) ** 0.5), -2 + abs(z) * 0.05, 3 - abs(z + 2) * 0.12), paint)
    for s in (-1, 1): body.box((7 if s > 0 else -8, 0, -12), (8 if s > 0 else -7, 2, -10), lit((190, 214, 255), 0))
    body.box((-4, -1, -16), (4, 1, -14), (14, 16, 26))
    parts = [body]
    for s, n in ((-1, 'R'), (1, 'L')):
        def wing(k0, k1, lead, trail, name, parent, at):
            p = Part(name, parent, at)
            for k in range(k0, k1):
                u = k / 34
                for z in range(math.floor(lead(u)), math.ceil(trail(u))):
                    th = 2 if u < 0.35 else 1
                    for y in range(-1 if th > 1 else 0, 1):
                        x = (k - k0) if s > 0 else -(k - k0) - 1
                        c = edge if z <= lead(u) + 1 and y == 0 else paint(k, y if th > 1 else 0, z)
                        p.vox[(x, y, z)] = c
                    if th == 1 and rnd(k, 3, z) > 0.2: p.vox[((k - k0) if s > 0 else -(k - k0) - 1, -1, z)] = white
            return p

        lead = lambda u: -11 + 20 * u ** 1.25
        trail = lambda u: 14 - 3 * u - 3.5 * sin(pi * min(1, u * 1.1)) + 1.5 * u
        parts += [wing(0, 12, lead, trail, 'w1' + n, 'body', (7 * s, 0.5, 0)), wing(12, 23, lead, trail, 'w2' + n, 'w1' + n, (12 * s, 0, 0)),
                  wing(23, 34, lead, trail, 'w3' + n, 'w2' + n, (11 * s, 0, 0))]
        horn = Part('horn' + n, 'body', (5 * s, 0, -14))
        for z in range(-8, 1): horn.box((-1, -2 + (z < -5), z), (1, 1, z + 1), back if z > -6 else edge)
        parts.append(horn)
    parts.append(Part('t1', 'body', (0, 1, 17)).box((-1, -1, 0), (1, 1, 12), back).box((0, 1, 1), (1, 3, 4), back2))
    parts.append(Part('t2', 't1', (0, 0, 12)).box((-1, -1, 0), (0, 0, 14), back))
    c = Creature(1 / 14, parts, lods=(1, 2))

    def flap(deg, lag=0.9, tail=6, pitch=4, up=1.6):
        def pose(t, u):
            a = u * TAU
            out = {'body': {'t': (0, up * sin(a - 0.6), 0), 'r': (pitch * cos(a), 0, 0)}, 't1': {'r': (tail * sin(a - 1), 0, 0)}, 't2': {'r': (tail * sin(a - 2), 0, 0)}}
            for s, n in ((-1, 'R'), (1, 'L')):
                for i, f in ((1, 0.62), (2, 1.0), (3, 1.05)): out[f'w{i}{n}'] = {'r': (0, 0, s * deg * f * sin(a - (i - 1) * lag))}
                out['horn' + n] = {'r': (3 * sin(a), 4 * s * sin(a), 0)}
            return out
        return pose

    c.clip('swim', 3.4, True, flap(19))
    c.clip('glide', 5.0, True, flap(5, 0.5, 3, 1, 0.8))
    c.clip('fast', 1.5, True, flap(30, 1.0, 9, 7, 2.4))
    c.clip('hurt', 0.6, False, lambda t, u: {'body': {'r': (14 * sin(pi * u), 0, 22 * sin(TAU * u) * (1 - u))}, 'w1L': {'r': (0, 0, 35 * sin(pi * u))}, 'w1R': {'r': (0, 0, -35 * sin(pi * u))}})
    c.clip('death', 2.4, False, lambda t, u: {'body': {'r': (0, 0, 178 * min(1, u * 1.2) ** 1.5), 't': (0, -2 * u, 0)}, **{f'w{i}{n}': {'r': (0, 0, s * -16 * u)} for i in (1, 2, 3) for s, n in ((-1, 'R'), (1, 'L'))}})
    return c


def hatchetfish():
    """Marine hatchetfish: a silver coin of a fish, tube eyes looking up, rows of blue lamps along the belly. 0.8 blocks."""
    silver, dark, sheen = (168, 182, 198), (44, 54, 74), (222, 232, 240)
    lamp = lit((96, 214, 255), 14)

    def paint(x, y, z):
        if y >= 3: return dark
        if abs(x + 0.5) > 1 and y < -3 and z % 2 == 0: return lamp
        return sheen if rnd(x, y, z) > 0.72 else silver if y < 2 else (112, 126, 148)

    body = Part('body').slab(-7, 5, lambda z: (1.6 if -6 < z < 3 else 1, -6.5 * max(0.18, 1 - ((z + 2) / 6.5) ** 2) ** 0.5, 5 - abs(z + 2) * 0.28), paint)
    for x in (-2, 1): body.box((x, 2, -6), (x + 1, 5, -3), (18, 20, 30)).box((x, 4, -5), (x + 1, 5, -4), lit((150, 240, 210), 10))
    body.box((-1, -1, -8), (1, 1, -7), (30, 36, 50))
    tail = Part('tail', 'body', (0, 0, 5)).box((-1, -1, 0), (1, 2, 4), silver).box((0, -4, 4), (1, 5, 6), (120, 140, 168)).box((0, -1, 4), (1, 2, 6), None)
    tail.vox.update({(0, 0, 4): lamp, (0, 0, 2): silver})
    fin = Part('fin', 'body', (0, 5, -1)).box((0, 0, 0), (1, 3, 4), (120, 140, 168))
    c = Creature(1 / 18, [body, tail, fin], lods=(1, 2))
    wag = lambda d: lambda t, u: {'tail': {'r': (0, d * sin(u * TAU), 0)}, 'body': {'r': (0, -d * 0.22 * sin(u * TAU + 0.6), 0)}}
    c.clip('swim', 0.7, True, wag(26))
    c.clip('fast', 0.3, True, wag(38))
    c.clip('hurt', 0.4, False, lambda t, u: {'body': {'r': (0, 0, 60 * sin(pi * u))}})
    c.clip('death', 1.6, False, lambda t, u: {'body': {'r': (0, 0, 175 * min(1, u * 1.4))}})
    return c


def angler():
    """Humpback anglerfish, grown to 3 blocks: a ball of dark skin, a trap of glass teeth, a lamp on a rod."""
    skin, skin2, belly, gum = (46, 34, 34), (64, 47, 43), (84, 62, 54), (96, 34, 38)
    tooth = (214, 222, 206)
    glow, glow2 = lit((150, 255, 214), 15), lit((236, 255, 246), 15)

    def paint(x, y, z):
        n = rnd(x // 2, y // 2, z // 2)
        if y < -7: return belly if n > 0.4 else skin2
        return pick(n, skin, skin, skin2, (36, 27, 29))

    def head(z):
        u = (z + 13) / 31
        if z < -3: return 10.5 - max(0, -8 - z) * 0.5, -1.5 + (z + 13) * -0.1, 8.5 - max(0, -6 - z) * 0.8   # over the mouth
        return 11.5 * max(0.05, 1 - ((z + 1) / 19) ** 2) ** 0.5, -10 * max(0.1, 1 - ((z + 1) / 19) ** 2) ** 0.5, 10.5 * max(0.12, 1 - ((z + 2) / 20) ** 2) ** 0.5

    body = Part('body').slab(-13, 18, head, paint)
    for x in range(-9, 9, 2):   # upper teeth, long in front
        ln = 5 if abs(x + 0.5) < 5 and (x // 2) % 2 else 3
        z = -13 + max(0, abs(x + 0.5) - 5) * 0.9
        for k in range(ln): body.put(x, -2 - k, int(z), tooth if k < ln - 1 else (180, 226, 214))
    body.box((-8, -2, -11), (8, -1, -3), gum)
    for s in (-1, 1):
        x = 10 if s > 0 else -11
        body.box((min(x, x), 3, -8), (x + 1, 6, -5), (12, 12, 16)).box((x, 4, -7), (x + 1, 5, -6), lit((120, 230, 255), 12))
    for k in range(26):   # warts
        a, z = rnd(k, 1, 1) * TAU, int(rnd(k, 2, 2) * 24) - 6
        r = head(z)
        body.put(int(cos(a) * r[0]), int((r[1] + r[2]) / 2 + sin(a) * (r[2] - r[1]) / 2), z, skin2)
    jaw = Part('jaw', 'body', (0, -3, -3))
    jaw.slab(-12, 3, lambda z: (11 - max(0, -6 - z) * 0.7, -7 + max(0, -4 - z) * 0.25, -2 - max(0, z) * 0.5), paint)
    jaw.box((-8, -2, -9), (8, -1, 0), gum)
    for x in range(-9, 9, 2):
        ln = 6 if (x // 2) % 2 == 0 and abs(x + 0.5) < 6 else 3
        z = -12 + max(0, abs(x + 0.5) - 5) * 0.9
        for k in range(ln): jaw.put(x, -2 + k, int(z), tooth if k < ln - 1 else (180, 226, 214))
    rod = [Part('rod1', 'body', (0, 9, -5), (-20, 0, 0)).box((-1, 0, -1), (1, 9, 1), skin2), Part('rod2', 'rod1', (0, 9, 0), (-48, 0, 0)).box((-1, 0, -1), (0, 9, 0), skin2),
           Part('rod3', 'rod2', (0, 9, 0), (-52, 0, 0)).box((-1, 0, -1), (0, 7, 0), skin2),
           Part('bulb', 'rod3', (0, 7, 0)).slab(-2, 2, lambda z: (2, 0, 5), lambda x, y, z: glow2 if y in (2, 3) else glow)]
    rod[3].box((-1, 5, -1), (0, 8, 0), lit((90, 220, 190), 12)).box((1, 4, 0), (2, 7, 1), lit((90, 220, 190), 12))
    tail = Part('tail', 'body', (0, 0, 16)).slab(0, 8, lambda z: (3.5 - z * 0.25, -4 + z * 0.3, 4 - z * 0.3), paint)
    fan = Part('fan', 'tail', (0, 0, 7))
    for z in range(0, 9):
        for y in range(-4 - z // 2, 5 + z // 2): fan.put(0, y, z, skin2 if (y - z // 3) % 3 else (110, 84, 72))
    fins = []
    for s, n in ((-1, 'R'), (1, 'L')):
        f = Part('fin' + n, 'body', (10.5 * s, -3, 5))
        for z in range(0, 8):
            for y in range(-3, 3 + z // 3): f.put(0, y, z, skin2 if y % 2 else (110, 84, 72))
        fins.append(f)
    dorsal = Part('dorsal', 'body', (0, 9, 6))
    for z in range(0, 9):
        for y in range(0, 5 - abs(z - 4) // 2): dorsal.put(0, y, z, skin2 if z % 2 else (110, 84, 72))
    c = Creature(1 / 13, [body, jaw, *rod, tail, fan, *fins, dorsal], lods=(1, 2))

    def base(u, wag, open_=0, lure=1.0):
        a = u * TAU
        return {'body': {'t': (0, 1.2 * sin(a), 0), 'r': (2 * sin(a), wag * -0.2 * sin(a), 0)}, 'jaw': {'r': (open_, 0, 0)}, 'tail': {'r': (0, wag * sin(a), 0)},
                'fan': {'r': (0, wag * 1.3 * sin(a - 0.9), 0)}, 'finL': {'r': (0, 22 + 16 * sin(a * 2), 0)}, 'finR': {'r': (0, -22 - 16 * sin(a * 2), 0)},
                'rod1': {'r': (6 * lure * sin(a), 0, 8 * lure * sin(a * 2))}, 'rod2': {'r': (9 * lure * sin(a - 0.7), 0, 8 * lure * sin(a * 2 - 0.6))},
                'rod3': {'r': (10 * lure * sin(a - 1.3), 0, 10 * lure * sin(a * 2 - 1.2))}, 'dorsal': {'r': (0, 5 * sin(a), 0)}}

    c.clip('idle', 4.0, True, lambda t, u: base(u, 8, 8 + 5 * sin(u * TAU)))
    c.clip('swim', 1.4, True, lambda t, u: base(u, 22, 6))
    c.clip('fast', 0.6, True, lambda t, u: base(u, 34, 30, 0.4))

    def snap(t, u):
        p = base(0, 0)
        o = 46 * min(1, u / 0.35) if u < 0.5 else 46 * max(0, 1 - (u - 0.5) / 0.08)
        p['jaw']['r'] = (o, 0, 0)
        p['body'] = {'r': (-18 * sin(min(1, u / 0.5) * pi / 2) if u < 0.5 else 10 * (1 - u), 0, 0), 't': (0, 0, 5 * min(1, u / 0.3) if u < 0.4 else -9 * max(0, 1 - (u - 0.5) * 2))}
        p['rod1']['r'] = (-30 * sin(pi * u), 0, 0)
        p['tail']['r'] = (0, 30 * sin(u * TAU * 2), 0)
        return p
    c.clip('bite', 0.9, False, snap, fps=20)
    c.clip('hurt', 0.5, False, lambda t, u: {'body': {'r': (-16 * sin(pi * u), 14 * sin(TAU * u), 0)}, 'jaw': {'r': (26 * sin(pi * u), 0, 0)}})
    c.clip('death', 2.2, False, lambda t, u: {'body': {'r': (0, 0, 165 * min(1, u * 1.3) ** 1.4)}, 'jaw': {'r': (34 * u, 0, 0)}, 'rod1': {'r': (-50 * u, 0, 0)}, 'bulb': {'s': 1 - 0.6 * u}})
    return c


def gulper():
    """Gulper (pelican) eel, 8 blocks: all mouth, then a whip of a tail with a pink lamp at its end."""
    skin, skin2, throat, line = (20, 19, 28), (32, 30, 44), (72, 40, 62), lit((214, 120, 220), 9)

    def paint(x, y, z):
        return skin2 if rnd(x, y // 2, z // 2) > 0.66 else skin

    head = Part('head').slab(-18, 4, lambda z: (5.2 * min(1, (z + 20) / 12), 0, 2.5 + 2.2 * min(1, (z + 19) / 14)), paint)
    for x in (-3, 2): head.box((x, 2, -17), (x + 1, 4, -15), (10, 10, 12)).box((x, 3, -17), (x + 1, 4, -16), lit((240, 220, 255), 11))
    for x in range(-4, 4): head.put(x, -1, -13 + abs(x), (200, 206, 196))
    head.box((-4, 0, -14), (4, 1, 2), throat)
    jaw = Part('jaw', 'head', (0, 0, 3))
    jaw.slab(-20, 1, lambda z: (5.6 * min(1, (z + 22) / 12), -2 - 3.5 * sin(pi * min(1, (z + 21) / 24)), 0), lambda x, y, z: throat if y > -2 and abs(x + 0.5) < 4 else paint(x, y, z))
    for x in range(-4, 4, 2): jaw.put(x, 0, -18 + abs(x), (200, 206, 196))
    pouch = Part('pouch', 'jaw', (0, -2, -8)).slab(-9, 10, lambda z: (4.6 * (1 - (z / 11) ** 2) ** 0.5, -4.5 * (1 - (z / 11) ** 2) ** 0.5, 0.5), lambda x, y, z: pick(rnd(x, y, z, 3), (44, 32, 52), (58, 40, 64), (50, 36, 58)))
    parts = [head, jaw, pouch]
    n = 11
    for k in range(n):
        u = k / n
        w, h = 4.4 * (1 - u) ** 1.15 + 0.55, 5.2 * (1 - u) ** 1.1 + 0.6
        seg = Part(f's{k}', 'head' if k == 0 else f's{k - 1}', (0, 1 if k == 0 else 0, 4 if k == 0 else 9))
        seg.slab(0, 10, lambda z, w=w, h=h: (w - z * 0.04, -h * 0.5, h * 0.5 + 0.5), lambda x, y, z, w=w: line if abs(x + 0.5) >= w - 1.1 and y == 0 and z % 3 == 0 and w > 1 else paint(x, y, z))
        if k < 8: seg.box((0, int(h * 0.5) + 1, 0), (1, int(h * 0.5) + 3, 10), lambda x, y, z: skin2 if z % 3 else (60, 54, 78))
        parts.append(seg)
    parts.append(Part('lamp', f's{n - 1}', (0, 0, 10)).slab(0, 5, lambda z: (1.3, -1.2, 1.4), lit((255, 130, 220), 15)).box((0, 0, 5), (1, 1, 8), lit((255, 190, 240), 14)))
    c = Creature(1 / 13, parts, lods=(1, 2))

    def wave(amp, waves=1.1, jaw=8, puff=1.0):
        def pose(t, u):
            a = u * TAU
            out = {'head': {'r': (0, amp * 0.35 * sin(a + 0.8), 0)}, 'jaw': {'r': (jaw + 3 * sin(a), 0, 0)}, 'pouch': {'s': puff}}
            for k in range(n): out[f's{k}'] = {'r': (amp * 0.15 * sin(a * 1 - k * 0.5), amp * (0.5 + 0.8 * k / n) * sin(a - k * waves * 0.6), 0)}
            return out
        return pose

    c.clip('swim', 2.6, True, wave(13))
    c.clip('idle', 4.5, True, wave(6, 0.8, 14))
    c.clip('fast', 1.0, True, wave(19, 1.2, 4))

    def gulp(t, u):
        o = 62 * min(1, u / 0.3) if u < 0.45 else 62 * max(0, 1 - (u - 0.45) / 0.12)
        puff = 1 + 1.5 * (min(1, u / 0.42) if u < 0.5 else max(0, 1 - (u - 0.5) / 0.5) ** 0.7)
        p = wave(9)(0, u * 2)
        p['jaw'] = {'r': (o, 0, 0)}
        p['pouch'] = {'s': puff}
        p['head'] = {'r': (-26 * sin(pi * min(1, u * 1.6)), 0, 0)}
        return p
    c.clip('bite', 1.5, False, gulp, fps=16)
    c.clip('hurt', 0.5, False, lambda t, u: {f's{k}': {'r': (0, 24 * sin(pi * u) * (1 if k % 2 else -1), 0)} for k in range(n)})
    c.clip('death', 2.6, False, lambda t, u: {'head': {'r': (0, 0, 170 * min(1, u * 1.3))}, 'jaw': {'r': (40 * u, 0, 0)}, **{f's{k}': {'r': (-9 * u, 7 * u, 0)} for k in range(n)}})
    return c


def isopod():
    """Giant isopod: seven armour plates over fourteen legs, curls into a ball when hit. 1.7 blocks."""
    plate, plate2, seam, leg = (148, 134, 150), (172, 158, 170), (96, 84, 106), (188, 170, 160)

    def paint(x, y, z):
        return seam if z % 4 == 0 else plate2 if rnd(x // 2, y, z) > 0.66 else plate

    def shell(w, z0, z1, h):
        return lambda z: (w, 0, h)

    mid = Part('mid', at=(0, 5, 0)).slab(-6, 6, shell(7.5, -6, 6, 5), paint).box((-6, -1, -6), (6, 0, 6), leg)
    front = Part('front', 'mid', (0, 0, -6)).slab(-8, 0, lambda z: (7.2 + z * 0.22, 0, 5 + z * 0.15), paint).box((-5, -1, -7), (5, 0, 0), leg)
    head = Part('head', 'front', (0, 0, -8)).slab(-5, 0, lambda z: (5 + z * 0.3, 0, 4 + z * 0.3), paint)
    for s in (-1, 1): head.box((3 if s > 0 else -5, 1, -5), (5 if s > 0 else -3, 3, -3), (20, 22, 30)).box((4 if s > 0 else -5, 2, -5), (5 if s > 0 else -4, 3, -4), lit((200, 240, 255), 7))
    back = Part('back', 'mid', (0, 0, 6)).slab(0, 8, lambda z: (7.2 - z * 0.25, 0, 5 - z * 0.2), paint).box((-5, -1, 0), (5, 0, 7), leg)
    tail = Part('tail', 'back', (0, 0, 8)).slab(0, 7, lambda z: (5 - z * 0.35, 0, 3.4 - z * 0.3), paint)
    for x in (-5, -3, -1, 1, 3): tail.box((x, 0, 6), (x + 1, 1, 9), plate2)
    parts = [mid, front, head, back, tail]
    for s, n in ((-1, 'R'), (1, 'L')):
        a = Part('ant' + n, 'head', (2.5 * s, 2, -5), (0, 26 * -s, 0))
        for z in range(-11, 0): a.put(0, -(z + 11) // -6, z, leg if z % 2 else seam)
        parts.append(a)
        for k in range(7):
            on, z = [('front', -6), ('front', -2), ('mid', -5), ('mid', -1), ('mid', 3), ('back', 1), ('back', 5)][k]
            parts.append(Part(f'leg{k}{n}', on, (6 * s, 0, z), (0, (k - 3) * -9 * s, 0)).box((0 if s > 0 else -4, -2, 0), (4 if s > 0 else 0, -1, 1), leg)
                         .box((3 if s > 0 else -4, -5, 0), (4 if s > 0 else -3, -1, 1), seam))
    c = Creature(1 / 15, parts, lods=(1, 2))

    def walk(deg, lift):
        def pose(t, u):
            a = u * TAU
            out = {'mid': {'r': (0, 1.5 * sin(a), 1.2 * sin(a))}, 'head': {'r': (2 * sin(a), 0, 0)}, 'antL': {'r': (6 * sin(a), 9 * sin(a * 2), 0)}, 'antR': {'r': (6 * cos(a), 9 * cos(a * 2), 0)}}
            for k in range(7):
                for s, n in ((-1, 'R'), (1, 'L')):
                    ph = a - k * 0.9 + (pi if s > 0 else 0)
                    out[f'leg{k}{n}'] = {'r': (0, s * deg * sin(ph), s * lift * max(0, cos(ph)))}
            return out
        return pose
    c.clip('walk', 1.3, True, walk(17, 16))
    c.clip('idle', 3.0, True, walk(2, 2))

    def curl(k):
        return {'front': {'r': (-62 * k, 0, 0)}, 'head': {'r': (-44 * k, 0, 0)}, 'back': {'r': (62 * k, 0, 0)}, 'tail': {'r': (52 * k, 0, 0)}, 'mid': {'t': (0, 1.5 * k, 0)},
                **{f'leg{i}{n}': {'s': 1 - 0.7 * k} for i in range(7) for n in 'LR'}}
    c.clip('curl', 4.0, False, lambda t, u: curl(min(1, u * 6) if u < 0.8 else (1 - u) / 0.2), fps=12)
    c.clip('hurt', 0.4, False, lambda t, u: curl(0.5 * sin(pi * u)))
    c.clip('death', 1.8, False, lambda t, u: {**curl(0.45 * u), 'mid': {'r': (0, 0, 180 * min(1, u * 1.5)), 't': (0, 2 * u, 0)}})
    return c


def glow_mosasaur():
    """J, Dec: "i do like the mosasaurus give me a giant version of the bioluminescent one". 24 blocks, river-lit in teal."""
    top, top2, belly, rim = (18, 32, 46), (26, 46, 62), (70, 96, 108), (40, 70, 84)
    vein, vein2, eye = lit((64, 246, 214), 13), lit((34, 178, 190), 9), lit((255, 206, 92), 14)

    def skin(W, H, z0, length, salt):
        """Glowing branches run down each flank like rivers; spots on the back, plain belly."""
        def paint(x, y, z):
            u = (z + z0) / 10
            side = abs(x + 0.5) / max(1, W)
            river = H * (0.15 + 0.34 * sin(u * 1.3) + 0.18 * sin(u * 3.1 + 1))
            if side > 0.45 and abs(y - river) < 0.75: return vein
            if side > 0.45 and abs(y - river - (2.5 + 2 * sin(u * 2.2))) < 0.6 and rnd(0, y, z // 2, salt) > 0.35: return vein2
            if y > H * 0.55 and rnd(x // 2, 1, z // 2, salt) > 0.9: return vein2
            if y < -H * 0.45: return belly if rnd(x // 2, y, z // 2) > 0.3 else rim
            return top2 if rnd(x // 2, y // 2, z // 2, salt) > 0.62 else top
        return paint

    parts = []
    sizes = [(7.5, 8.5, 18), (9.5, 10, 18), (9, 9.5, 18)]
    prof = lambda a, b, n: (lambda z: a + (b - a) * z / n)
    chest = Part('chest').slab(-10, 10, lambda z: (8.6 + 1.2 * sin((z + 10) / 20 * pi), -8.5 - 1.5 * sin((z + 10) / 20 * pi), 8.5 + sin((z + 10) / 20 * pi)), skin(9.5, 9.5, 20, 20, 1))
    neck = Part('neck', 'chest', (0, 0, -10)).slab(-10, 0, lambda z: (8.6 + z * 0.16, -8.4 - z * 0.2, 8.4 + z * 0.1), skin(8, 8, 10, 10, 2))
    head = Part('head', 'neck', (0, 0.5, -10)).slab(-30, 0, lambda z: (2.4 + 4.8 * ((z + 30) / 30) ** 0.8, -1, 2 + 5.2 * ((z + 30) / 30) ** 0.75), skin(6, 6, 0, 30, 3))
    jaw = Part('jaw', 'head', (0, -1, -2)).slab(-27, 0, lambda z: (2.2 + 4.3 * ((z + 27) / 27) ** 0.8, -2.2 - 2.8 * ((z + 27) / 27) ** 0.8, 0), lambda x, y, z: (128, 60, 74) if y == -1 and abs(x + 0.5) < 3 else belly if y < -2 else top2)
    for k in range(13):
        z = -29 + k * 2
        w = 2.4 + 4.8 * ((z + 30) / 30) ** 0.8
        for s in (-1, 1):
            x = int(s * (w - 0.6)) - (s < 0)
            for y in range(1 + (k % 3 != 1)): head.put(x, -2 - y, z, (226, 232, 220))
            if k < 12:
                wj = 2.2 + 4.3 * ((z + 29) / 27) ** 0.8
                for y in range(1 + (k % 3 == 1)): jaw.put(int(s * (wj - 0.6)) - (s < 0), y, z + 3, (226, 232, 220))
    for s in (-1, 1):
        x = 5 if s > 0 else -7
        head.box((x, 3, -12), (x + 2, 6, -8), (12, 16, 20)).box((x, 4, -11), (x + 2, 5, -9), eye)
    parts = [chest, neck, head, jaw]
    last = 'chest'
    widths = [(9.0, 9.2), (8.0, 8.4), (6.4, 7.2), (4.8, 6.2), (3.4, 5.0), (2.2, 4.0), (1.4, 3.2)]
    for k, (w, h) in enumerate(widths):
        nw, nh = widths[k + 1] if k + 1 < len(widths) else (0.9, 2.2)
        ln = 15
        p = Part(f'b{k}', last, (0, 0, 10 if k == 0 else 14)).slab(0, ln, lambda z, w=w, h=h, nw=nw, nh=nh: (w + (nw - w) * z / 14, -(h + (nh - h) * z / 14), h + (nh - h) * z / 14), skin(w, h, 40 + k * 14, ln, 5 + k))
        p.box((0, int(h * 0.9), 0), (1, int(h * 0.9) + 3, ln), lambda x, y, z: vein2 if z % 5 == 0 else rim)
        parts.append(p)
        last = f'b{k}'
    fluke = Part('fluke', last, (0, 0, 13))
    for z in range(0, 20):   # the tail's lower lobe carries the bone, the upper one is soft: longer below
        for y in range(-22, 16):
            lead, trail = (0.75 * -y if y < 0 else 0.95 * y), 9 + (0.5 * -y if y < 0 else 0.62 * y)
            if lead <= z <= trail: fluke.put(0, y, z, vein if z >= trail - 1 else vein2 if (y + z) % 6 == 0 else top2)
    parts.append(fluke)
    for nm, on, at, size, rake in (('fl', 'chest', (7, -5, -4), 18, 0.55), ('hl', 'b1', (6, -5, 4), 13, 0.7)):
        for s, n in ((-1, 'R'), (1, 'L')):
            f = Part(nm + n, on, (at[0] * s, at[1], at[2]), (0, 0, -24 * s))
            for k in range(size):
                u = k / size
                for z in range(int(k * rake), int(k * rake + 9 * (1 - u ** 2.2) + 2)):
                    for y in range(-1 if u < 0.5 else 0, 1): f.put(k if s > 0 else -k - 1, y, z, vein2 if z == int(k * rake) or (k % 5 == 0 and y == 0) else top2)
            parts.append(f)
    c = Creature(1 / 7, parts, lods=(1, 2, 4))
    n = len(widths)

    def wave(amp, jaw=2):
        def pose(t, u):
            a = u * TAU
            out = {'chest': {'r': (0, amp * 0.22 * sin(a + 0.7), 3 * sin(a)), 't': (0, 1.4 * sin(a * 1 + 1), 0)}, 'neck': {'r': (0, amp * 0.3 * sin(a + 1.5), 0)},
                   'head': {'r': (0, amp * 0.3 * sin(a + 2.0), 0)}, 'jaw': {'r': (jaw + 1.5 * sin(a), 0, 0)}, 'fluke': {'r': (0, amp * 1.5 * sin(a - n * 0.62), 0)}}
            for k in range(n): out[f'b{k}'] = {'r': (0, amp * (0.4 + 0.14 * k) * sin(a - k * 0.62), 0)}
            for s, m in ((-1, 'R'), (1, 'L')):
                out['fl' + m] = {'r': (12 * sin(a + 0.5), 0, s * 9 * sin(a))}
                out['hl' + m] = {'r': (9 * sin(a - 0.6), 0, s * 7 * sin(a - 1))}
            return out
        return pose

    c.clip('swim', 4.2, True, wave(13), fps=9)
    c.clip('fast', 1.9, True, wave(19, 5), fps=11)

    def bite(t, u):
        p = wave(11)(0, u)
        o = 34 * min(1, u / 0.35) if u < 0.5 else 34 * max(0, 1 - (u - 0.5) / 0.1)
        p['jaw'] = {'r': (o, 0, 0)}
        p['head'] = {'r': (-14 * sin(pi * min(1, u * 1.8)), 18 * sin(TAU * max(0, u - 0.6) * 2.5) * (1 - u), 0)}
        return p
    c.clip('bite', 1.7, False, bite, fps=14)
    c.clip('hurt', 0.7, False, lambda t, u: {'chest': {'r': (0, 10 * sin(TAU * u), 14 * sin(pi * u))}, 'neck': {'r': (-12 * sin(pi * u), 0, 0)}, 'jaw': {'r': (24 * sin(pi * u), 0, 0)}})
    c.clip('death', 5.0, False, lambda t, u: {'chest': {'r': (0, 0, 172 * min(1, u * 1.2) ** 1.6), 't': (0, -10 * u, 0)}, 'jaw': {'r': (28 * u, 0, 0)}, **{f'b{k}': {'r': (-4 * u, 5 * u, 0)} for k in range(n)}})
    return c


ALL = dict(manta=manta, hatchetfish=hatchetfish, angler=angler, gulper=gulper, isopod=isopod, glow_mosasaur=glow_mosasaur,
           megalodon=megalodon, kraken=kraken, reef_crab=reef_crab, wreck_crab=wreck_crab, lions_mane=lions_mane)

if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--only', default='')
    ap.add_argument('--look', default='')
    a = ap.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    for name, build in ALL.items():
        if a.only and name not in a.only.split(','): continue
        m = build()
        m.write(OUT / f'{name}.vox')
        if a.look:
            pics = [picture(m, m.clips[0][0], 0.2, 35, 14), picture(m, m.clips[0][0], 0.2, 90, 4), picture(m, m.clips[0][0], 0.2, 0, 70), picture(m, m.clips[0][0], 0.2, 160, 10, dark=True)]
            for c in m.clips[1:9]: pics.append(picture(m, c[0], c[1] * 0.4, 50, 10, level=min(1, len(m.levels) - 1) if c[0] == 'hurt' else 0))
            Path(a.look).mkdir(parents=True, exist_ok=True)
            sheet(pics, Path(a.look) / f'{name}.png')
