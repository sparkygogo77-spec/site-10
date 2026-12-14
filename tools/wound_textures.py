"""🩸 BULLETWOUND: draws textures/entity/wounds.png, 4 x 8 tiles of 16 x 16 pixels (client wound/WoundTex names them).
Run: python tools/wound_textures.py   (needs Pillow)"""
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/assets/lanternring/textures/entity/wounds.png")
img = Image.new("RGBA", (64, 128), (0, 0, 0, 0))
px = img.load()


def noise(t, palette, seed, clump=2):
    """A filled tile: pixels of a few close colours in small clumps."""
    r = random.Random(seed)
    base = [[r.choice(palette) for _ in range(16 // clump + 1)] for _ in range(16 // clump + 1)]
    for y in range(16):
        for x in range(16):
            c = base[y // clump][x // clump] if r.random() < 0.62 else r.choice(palette)
            j = r.randint(-5, 5)
            px[t % 4 * 16 + x, t // 4 * 16 + y] = tuple(max(0, min(255, v + j)) for v in c) + (255,)


def hole(t, rings, seed, rays=0, ray=None, squeeze=1.0):
    """A hole on clear ground: rings [(radius, colour, alpha)] from the middle out, ragged, with cracks running from it."""
    r = random.Random(seed)
    rough = [r.uniform(-0.9, 0.9) for _ in range(16)]
    import math
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, (y - 7.5) * squeeze
            d = math.hypot(dx, dy) + rough[int((math.atan2(dy, dx) / math.pi + 1) * 7.99)]
            for rad, col, a in rings:
                if d <= rad:
                    j = r.randint(-7, 7)
                    px[t % 4 * 16 + x, t // 4 * 16 + y] = tuple(max(0, min(255, v + j)) for v in col) + (a,)
                    break
    for i in range(rays):
        a = i / rays * 2 * math.pi + r.uniform(-0.35, 0.35)
        x, y, n = 7.5 + math.cos(a) * 2, 7.5 + math.sin(a) * 2, r.randint(4, 7)
        for _ in range(n):
            xi, yi = int(round(x)), int(round(y))
            if 0 <= xi < 16 and 0 <= yi < 16 and px[t % 4 * 16 + xi, t // 4 * 16 + yi][3] == 0:
                px[t % 4 * 16 + xi, t // 4 * 16 + yi] = ray
            a += r.uniform(-0.45, 0.45)
            x, y = x + math.cos(a), y + math.sin(a)


# Raw insides: a zombie's are old and dry, brown and grey-green, no red.
noise(0, [(74, 60, 44), (62, 50, 38), (86, 72, 50), (70, 66, 46), (54, 42, 34)], 1)
noise(1, [(122, 22, 20), (100, 14, 16), (140, 34, 28), (84, 12, 14)], 2)
noise(2, [(206, 196, 164), (190, 178, 146), (216, 208, 180), (174, 160, 128)], 3)
noise(3, [(178, 136, 130), (160, 116, 114), (194, 154, 142), (140, 98, 100), (152, 130, 114)], 4, 3)
# Holes in a body: dry and dark; wet and red; a chip in something hard.
hole(4, [(2.6, (14, 11, 10), 255), (3.7, (36, 28, 22), 255), (5.0, (66, 56, 42), 255), (6.1, (92, 84, 62), 210)], 5, 5, (48, 38, 30, 255))
hole(5, [(2.3, (28, 2, 4), 255), (3.6, (84, 8, 10), 255), (5.2, (132, 16, 16), 255), (6.6, (150, 24, 22), 190)], 6, 7, (118, 12, 14, 235))
hole(6, [(2.4, (20, 20, 22), 255), (3.8, (74, 72, 70), 255), (5.2, (150, 146, 138), 220)], 7, 6, (60, 58, 56, 255))
hole(7, [(4.2, (110, 10, 12), 245), (5.8, (126, 14, 14), 235), (6.6, (138, 20, 18), 190)], 8, 9, (118, 12, 12, 230))
# Holes in blocks: wood splinters pale round a dark bore; stone chips light with cracks; glass a star; dirt a soft crater;
# metal a bright dent with a scorched lip; cloth a small scorched tear.
hole(8, [(2.0, (20, 13, 8), 255), (2.9, (58, 38, 20), 255), (4.3, (206, 168, 108), 255)], 9, 7, (222, 188, 128, 255), 0.75)
hole(9, [(2.1, (24, 24, 26), 255), (3.4, (78, 78, 80), 255), (5.2, (176, 176, 174), 235)], 10, 7, (70, 70, 72, 220))
hole(10, [(1.6, (10, 16, 20), 235), (2.8, (232, 246, 250), 230)], 11, 11, (238, 250, 255, 215))
hole(11, [(2.6, (28, 19, 12), 255), (4.4, (62, 43, 28), 245), (5.8, (94, 68, 46), 180)], 12)
hole(12, [(1.8, (16, 16, 18), 255), (2.9, (52, 48, 46), 255), (4.2, (226, 224, 216), 255), (5.2, (120, 112, 104), 200)], 13, 4, (200, 198, 190, 160))
hole(13, [(1.9, (18, 14, 12), 255), (3.2, (62, 48, 38), 235), (4.2, (96, 80, 66), 140)], 14, 5, (70, 56, 44, 200))
noise(14, [(198, 150, 62), (182, 132, 48), (222, 178, 92), (160, 112, 40)], 15)
noise(15, [(250, 250, 250)], 16)
# WOUNDSALL: the same blood in grey, to be inked blue, green or violet for what does not bleed red; then what other bodies take:
# a dent in a hide that held, a star in hard light, a slow pit in jelly, a crack in a shell, a hole in bone, chips of shell.
for a, b in ((1, 16), (5, 17), (7, 18)):
    for y in range(16):
        for x in range(16):
            r, g, bl, al = px[a % 4 * 16 + x, a // 4 * 16 + y]
            v = min(255, int(40 + r * 1.35))
            px[b % 4 * 16 + x, b // 4 * 16 + y] = (v, v, v, al)
hole(19, [(1.5, (70, 60, 52), 255), (2.8, (104, 92, 80), 235), (4.2, (64, 54, 46), 150)], 21, 5, (58, 48, 42, 170))
hole(20, [(1.8, (255, 255, 255), 255), (3.0, (30, 34, 40), 235), (4.0, (235, 245, 250), 220)], 22, 9, (250, 255, 255, 235))
hole(21, [(2.6, (40, 60, 34), 235), (4.6, (86, 120, 70), 200), (6.4, (150, 190, 120), 130)], 23)
hole(22, [(2.0, (16, 14, 12), 255), (3.2, (60, 54, 46), 255), (4.0, (168, 156, 132), 200)], 24, 8, (24, 20, 18, 255))
hole(23, [(2.2, (26, 22, 18), 255), (3.3, (96, 86, 70), 255), (4.8, (224, 216, 190), 235)], 25, 6, (70, 60, 48, 255))
noise(24, [(58, 48, 40), (74, 62, 50), (44, 36, 32), (96, 82, 64)], 26)
noise(25, [(206, 226, 236), (236, 248, 252), (178, 206, 222)], 27)
# MODMERGE: what else is inside (lung, heart, gut, teeth and eyes), and the torn hole where a strong round leaves: dry, wet.
noise(26, [(168, 104, 100), (150, 88, 88), (184, 122, 112), (132, 78, 80)], 28, 2)
noise(27, [(112, 30, 34), (92, 22, 28), (130, 44, 42), (78, 18, 24)], 29, 3)
noise(28, [(176, 134, 96), (158, 112, 84), (190, 152, 108), (140, 96, 76)], 30, 3)
noise(29, [(238, 232, 210), (228, 220, 194), (246, 242, 226)], 31, 4)
hole(30, [(3.4, (18, 13, 11), 255), (4.8, (52, 42, 32), 255), (6.2, (84, 72, 52), 255), (7.2, (104, 94, 70), 220)], 32, 10, (58, 46, 34, 255))
hole(31, [(3.4, (34, 4, 6), 255), (4.8, (92, 10, 12), 255), (6.2, (134, 18, 18), 255), (7.2, (156, 30, 26), 215)], 33, 11, (112, 12, 14, 240))
os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT)
print("wrote", os.path.normpath(OUT))
