"""MODMOBS2: make the spawn-egg textures, item definitions and lang lines for the Lantern Ring mobs.

Run from the repo root: python tools/gen_mob_eggs.py. Safe to rerun (rewrites the same files, adds each lang
line once). Colours come from the mob: base = its main body colour, spots = its marking.
"""
import json, os
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'lanternring')

# id: (name in the tab, base colour, spot colour)
EGGS = {
    'mammoth': ('Woolly Mammoth', (0x6b, 0x44, 0x2a), (0xe9, 0xdc, 0xb4)),
    'warden_construct': ('Hard-light Warden', (0x2e, 0xc2, 0x6a), (0x0a, 0x3c, 0x22)),
    'dragon_construct': ('Hard-light Dragon', (0x3a, 0xd6, 0x8a), (0x0d, 0x4a, 0x2e)),
    'sentry_construct': ('Hard-light Sentry', (0x22, 0xa8, 0x5a), (0xc8, 0xff, 0xdc)),
    'pig_construct': ('Hard-light Pig', (0x4a, 0xde, 0x7c), (0x14, 0x5a, 0x34)),
    'brood_spider': ('Brood Spider', (0xe8, 0xc2, 0x1a), (0x2c, 0x22, 0x00)),
    'spiderling': ('Spiderling', (0xf4, 0xdc, 0x5a), (0x40, 0x32, 0x04)),
    'rage_bull': ('Rage Bull', (0xc4, 0x1a, 0x1a), (0x2a, 0x05, 0x05)),
    'dread_runner': ('Dread Runner', (0x2a, 0x24, 0x10), (0xf0, 0xd0, 0x20)),
    'rage_warden': ('Rage Warden', (0x8a, 0x10, 0x10), (0xff, 0x6a, 0x20)),
    'rage_cat': ('Rage Cat', (0xe0, 0x4a, 0x1c), (0x3a, 0x08, 0x08)),
    'blue_ravager': ('Blue Ravager', (0x2a, 0x5f, 0xd0), (0xdf, 0xe8, 0xff)),
    # MODPOLISH: J's creatures from lanternring/beasts.json
    'trex': ('T-rex', (0x5a, 0x4a, 0x32), (0xc8, 0xa8, 0x70)),
    'theropod': ('Theropod', (0x8a, 0x6a, 0x40), (0x3a, 0x2a, 0x1a)),
    'croc': ('Giant Crocodile', (0x3e, 0x4a, 0x2a), (0xb0, 0xa0, 0x60)),
    'megalodon': ('Megalodon', (0x5a, 0x6a, 0x78), (0xe8, 0xe8, 0xe0)),
    'kraken': ('Kraken', (0x8a, 0x22, 0x2a), (0xf0, 0xb0, 0x90)),
    'bigfoot': ('Bigfoot', (0x4a, 0x32, 0x22), (0x22, 0x16, 0x10)),
    'lizardman': ('Lizard-man', (0x3a, 0x6a, 0x3a), (0xd0, 0xc0, 0x50)),
    'crab': ('Wreck Crab', (0xb0, 0x4a, 0x2a), (0x6a, 0x4a, 0x2a)),
    'cthulhu': ('Cthulhu', (0x2a, 0x4a, 0x40), (0x8a, 0xf0, 0xc0)),
}

# 16x16 egg: (left, right) pixel spans, top to bottom.
SPANS = [(6, 9), (5, 10), (4, 11), (4, 11), (3, 12), (3, 12), (2, 13), (2, 13), (2, 13), (2, 13), (3, 12), (3, 12), (4, 11), (5, 10)]
SPOTS = [(5, 4), (9, 4), (7, 6), (4, 7), (10, 7), (6, 9), (9, 10), (5, 11), (8, 12)]


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c) + (255,)


def egg(base, spot):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for i, (a, b) in enumerate(SPANS):
        y = i + 1
        for x in range(a, b + 1):
            edge = x in (a, b) or i in (0, len(SPANS) - 1)
            light = x <= a + 1 and i < 8
            px[x, y] = shade(base, 0.55 if edge else (1.18 if light else 1.0))
    for x, y in SPOTS:
        for dx, dy in ((0, 0), (1, 0), (0, 1)):
            xx, yy = x + dx, y + dy
            if not (2 <= yy <= len(SPANS) - 1):
                continue
            a, b = SPANS[yy - 1]
            if a + 1 <= xx <= b - 1:
                px[xx, yy] = shade(spot, 1.0)
    return im


def main():
    lang_path = os.path.join(ROOT, 'lang', 'en_us.json')
    with open(lang_path, encoding='utf-8', newline='') as f:
        lang = f.read()
    add = []
    os.makedirs(os.path.join(ROOT, 'models', 'item'), exist_ok=True)
    for key, (name, base, spot) in EGGS.items():
        egg(base, spot).save(os.path.join(ROOT, 'textures', 'item', key + '_spawn_egg.png'))
        with open(os.path.join(ROOT, 'models', 'item', key + '_spawn_egg.json'), 'w', encoding='utf-8', newline='\n') as f:
            json.dump({'parent': 'minecraft:item/generated', 'textures': {'layer0': 'lanternring:item/' + key + '_spawn_egg'}}, f, indent=2)
            f.write('\n')
        with open(os.path.join(ROOT, 'items', key + '_spawn_egg.json'), 'w', encoding='utf-8', newline='\n') as f:
            json.dump({'model': {'type': 'minecraft:model', 'model': 'lanternring:item/' + key + '_spawn_egg'}}, f, indent=2)
            f.write('\n')
        line = '"item.lanternring.%s_spawn_egg"' % key
        if line not in lang:
            add.append('\t%s: "%s Spawn Egg"' % (line, name))
    if add:
        nl = '\r\n' if '\r\n' in lang else '\n'
        i = lang.rindex('}')
        head = lang[:i].rstrip()
        lang = head + ',' + nl + (',' + nl).join(add) + nl + '}' + lang[i + 1:]
        with open(lang_path, 'w', encoding='utf-8', newline='') as f:
            f.write(lang)
    print('eggs', len(EGGS), 'lang lines added', len(add))


if __name__ == '__main__':
    main()
