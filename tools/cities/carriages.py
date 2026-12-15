"""python tools/cities/carriages.py <creatures folder>   (from the mod's root)
Five new carriages on the old one's running gear: the same bones, seats and moves, so every clip and the game's driving work,
but each a different vehicle with a job. No emblem, flag, stripe or gilding anywhere; light only where a driver needs it.
Writes the game's rigs (cuberig/city_*.json + textures) and creatures/cities/carriage_*.glb with card."""
import json, math, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "bluevillage"))
from PIL import Image
import rig, villager, carriage
from rig import glb

A = "src/main/resources/assets/lanternring/"
suit, suit_glow = [Image.open(A + "textures/entity/blue_villager%s.png" % s).convert("RGBA") for s in ("", "_glow")]
rig.EMBLEM = suit.crop((21, 100, 43, 122))
GEAR = {"root", "rear_l", "rear_r", "steer", "front_l", "front_r", "shafts"}
PLAIN = {"gold": "iron", "wood": "oak", "blue": "dark", "lamp": "steel", "line": "dark"}


def gear(name, tyre="steel", rim="oak", rim2="dark"):
    r = carriage.carriage()
    r.name = "city_" + name
    r.cubes = [c for c in r.cubes if c["bone"] in GEAR]
    for c in r.cubes:
        c["faces"] = {k: PLAIN.get(v, v) for k, v in c["faces"].items()}
        m = c["mat"]
        c["mat"] = {"wood": rim, "blue": rim2, "steel": tyre if c["bone"][:4] in ("rear", "fron") else "steel"}.get(m, PLAIN.get(m, m))
    return r


def lamp(r, bone, x, y, z, big=1.0):
    """A driving lamp on an iron arm; it swings with the old lantern moves."""
    r.bones[bone] = ("body", (x, y, z))
    B = r.box
    B(bone, (x - 0.4, y - 1.6, z - 0.4), (x + 0.4, y, z + 0.4), "iron")
    k = big
    B(bone, (x - 1.9 * k, y - 2.6, z - 1.9 * k), (x + 1.9 * k, y - 1.6, z + 1.9 * k), "black")
    B(bone, (x - 1.4 * k, y - 2.6 - 4.4 * k, z - 1.4 * k), (x + 1.4 * k, y - 2.6, z + 1.4 * k), "lamp")
    for a in (-1, 1):
        for b in (-1, 1):
            B(bone, (x + a * 1.5 * k - 0.3, y - 2.6 - 4.4 * k, z + b * 1.5 * k - 0.3), (x + a * 1.5 * k + 0.3, y - 2.6, z + b * 1.5 * k + 0.3), "black")
    B(bone, (x - 1.9 * k, y - 3.5 - 4.4 * k, z - 1.9 * k), (x + 1.9 * k, y - 2.6 - 4.4 * k, z + 1.9 * k), "black")


def box_seat(r, back="dark", seat="leather", y=30.8):
    """The driver's seat: a footboard that kicks up, a bench on iron stays."""
    B = r.box
    B("body", (-9, 20, -30), (9, 21.4, -11), "oak", faces={"d": "dark"})
    B("body", (-9, 20.6, -38), (9, 21.8, -29), "oak", rot=("x", -32, (0, 21, -29.5)))
    B("body", (-8.5, 21.4, -21.5), (8.5, y - 2, -12), back)
    B("body", (-9, y - 2, -22.5), (9, y, -11.6), seat)
    for s in (-1, 1):
        B("body", (s * 9.6 - 0.5, y - 3, -22), (s * 9.6 + 0.5, y + 5, -21), "iron")
        B("body", (s * 9.6 - 0.5, y + 4, -22), (s * 9.6 + 0.5, y + 5, -11), "iron")


def benches(r, mat="leather"):
    for z0, z1 in ((16.5, 26.5), (-8.6, 0.4)):
        r.box("body", (-11.5, 22, z0 + 1), (11.5, 25.6, z1 - 1), "dark")
        r.box("body", (-12, 25.6, z0), (12, 27.6, z1), mat)


def cask(r, x, y, z, w=3.6, h=9, mat="oak"):
    B = r.box
    B("body", (x - w, y, z - w), (x + w, y + h, z + w), mat)
    B("body", (x - w - 0.5, y + 2, z - w - 0.5), (x + w + 0.5, y + h - 2, z + w + 0.5), mat)
    for k in (2, h - 2.9):
        B("body", (x - w - 0.75, y + k, z - w - 0.75), (x + w + 0.75, y + k + 0.9, z + w + 0.75), "steel")


def mail():
    """Night mail: a black body hung low between the axles, belly curved, the mail locked in a boot behind and trunks under a net."""
    r = gear("mail", rim="black", rim2="dark")
    B = r.box
    box_seat(r, "black")
    benches(r)
    # The belly: each strake is wider and longer than the one under it.
    for y, x, f, b in ((16.4, 8.5, 0, 16), (18, 10.6, -5, 21), (19.8, 12.2, -8.6, 25)):
        B("body", (-x, y, f), (x, y + 2, b), "black")
    for s in (-1, 1):
        def side(x0, x1, y0, y1, z0, z1, m="black"):
            B("body", (min(s * x0, s * x1), y0, z0), (max(s * x0, s * x1), y1, z1), m)
        for z0, z1 in ((-10, 1), (9.4, 28)):
            side(12.4, 13.6, 21.6, 27, z0, z1)
            side(13.2, 14.4, 27, 34, z0, z1)
            side(14.2, 14.9, 33.2, 34.2, z0, z1, "iron")
        for z in (-10, 0, 9.4, 18, 26.8):
            side(13.2, 14.4, 34, 47, z, z + 1.2)
        side(13.2, 14.4, 46, 50, -10, 28)
        side(14.2, 14.9, 46, 46.9, -10, 28, "iron")
        # A leather blind, half let down.
        side(13.5, 14, 40, 46, 19.2, 26.8, "leather")
        side(13.5, 14, 42, 46, -8.8, 0, "leather")
        d = "door_r" if s > 0 else "door_l"
        B(d, (min(s * 13.2, s * 14.4), 21.6, 1.3), (max(s * 13.2, s * 14.4), 34, 9.1), "black")
        B(d, (min(s * 14.4, s * 15), 29.4, 2), (max(s * 14.4, s * 15), 30.4, 4.4), "iron")
        for z in (1.3, 8.1):
            B(d, (min(s * 13.2, s * 14.4), 34, z), (max(s * 13.2, s * 14.4), 46, z + 1), "black")
        side(13.6, 17.6, 13.4, 14.2, 2, 8.4, "iron")
    B("body", (-13.4, 21.6, -10), (13.4, 50, -8.8), "black")
    B("body", (-13.4, 21.6, 27), (13.4, 50, 28.2), "black")
    B("body", (-15.2, 50, -12), (15.2, 51.4, 30), "black")
    B("body", (-12.4, 51.4, -11), (12.4, 52.6, 29), "black")
    B("body", (-8, 52.6, -10), (8, 53.4, 28), "leather")
    # The boot, with its bar across.
    B("body", (-11, 17, 28.2), (11, 32, 37), "black")
    B("body", (-11.6, 31.4, 27.8), (11.6, 32.8, 37.8), "dark")
    B("body", (-11.8, 24, 36.6), (11.8, 25.4, 37.8), "iron")
    B("body", (-1.4, 22.6, 37.2), (1.4, 26.6, 38.4), "steel")
    # On the roof: two trunks and a roll, under straps.
    for x0, x1, h, z0, z1, m in ((-10, 1, 7, 10, 20, "leather"), (2.4, 10.4, 5, 8, 19, "hide"), (-7, 9, 4, 21.4, 26, "apron")):
        B("body", (x0, 53.4, z0), (x1, 53.4 + h, z1), m)
        B("body", (x0 - 0.3, 53.4, (z0 + z1) / 2 - 0.6), (x1 + 0.3, 53.7 + h, (z0 + z1) / 2 + 0.6), "dark")
    lamp(r, "lantern_fr", 16.2, 45, -10.6, 1.1)
    lamp(r, "lantern_fl", -16.2, 45, -10.6, 1.1)
    return r


def wagon():
    """Market wagon: flared plank sides, five bent hoops and a canvas that sags between them, the back full of what it sells."""
    r = gear("wagon")
    B = r.box
    box_seat(r, "oak", "hide")
    B("body", (-12.5, 19.6, -11), (12.5, 21.8, 31), "oak", faces={"d": "dark"})
    for s in (-1, 1):
        for i in range(3):
            y = 21.6 + i * 3.6
            B("body", (s * 12.6 - 0.6, y, -11.6 - i * 0.6), (s * 12.6 + 0.6, y + 3.2, 31.6 + i * 0.6), "oak" if i != 1 else "hide", rot=("z", -s * 12, (s * 12.6, 21, 0)))
        for z in (-9, 2, 13, 24):
            B("body", (s * 13.4 - 0.7, 18, z), (s * 13.4 + 0.7, 33.4, z + 1.8), "dark", rot=("z", -s * 12, (s * 12.6, 21, 0)))
    B("body", (-12, 21.6, 30.4), (12, 27.4, 31.6), "oak")
    # Canvas in seven strips round an arch; each bay between hoops hangs a little lower than its hoops.
    n, R, cy = 7, 16.6, 37
    hoops = [-12, -1, 10, 21, 32]
    for i in range(n):
        a0, a1 = math.pi * i / n, math.pi * (i + 1) / n
        for j in range(4):
            for k, (u, v, d) in enumerate(((0, 0.3, 0.35), (0.3, 0.7, 1.15), (0.7, 1, 0.35))):
                z0, z1, q = hoops[j] + 11 * u, hoops[j] + 11 * v, R - d * (0.5 + math.sin((a0 + a1) / 2))
                am, w = (a0 + a1) / 2, 2 * R * math.sin(math.pi / n / 2) + 0.6
                x, y = q * math.cos(am), cy + q * 1.08 * math.sin(am)
                B("body", (x - w / 2, y - 0.35, z0), (x + w / 2, y + 0.35, z1), "wool" if (i * 3 + j) % 11 else "coatd", rot=("z", math.degrees(am) - 90, (x, y, 0)))
        for z in hoops:
            am, w = (a0 + a1) / 2, 2 * R * math.sin(math.pi / n / 2) + 0.9
            x, y = (R + 0.3) * math.cos(am), cy + (R + 0.3) * 1.08 * math.sin(am)
            B("body", (x - w / 2, y - 0.55, z - 0.7), (x + w / 2, y + 0.55, z + 0.7), "oak", rot=("z", math.degrees(am) - 90, (x, y, 0)))
    benches(r, "oak")
    # Goods hung on and packed in, all of it things people buy.
    cask(r, -16.8, 20, 8, 3, 8)
    B("body", (-18.6, 18.8, 4), (-12, 20, 12), "dark")
    for x, y, z, m in ((-8, 21.8, 12, "paper"), (-2, 21.8, 11, "paper"), (-5, 26, 11.6, "paper"), (6, 21.8, 12, "straw"), (8, 21.8, 5, "oak")):
        B("body", (x - 3, y, z - 3), (x + 3, y + 5, z + 3), m)
    for i, m in enumerate(("steel", "oak", "steel")):
        B("body", (15.6, 24 + (i % 2) * 2, 8 + i * 5), (17.2, 29 + (i % 2) * 2, 11.4 + i * 5), m)
        B("body", (16, 29, 9.2 + i * 5), (16.6, 33, 9.8 + i * 5), "leather")
    lamp(r, "lantern_fr", 13.4, 50, -14.4)
    lamp(r, "lantern_bl", -11, 46, 34.4)
    return r


def dray():
    """Stone dray: a flat bed of squared timber with a hoist on the back, carrying what builds cities."""
    r = gear("dray", rim="dark", rim2="oak")
    B = r.box
    box_seat(r, "oak", "dark")
    for x in (-13, -6.6, 0.2, 6.8):
        B("body", (x, 19.4, -11), (x + 6.2, 22, 34), "oak" if x in (-13, 0.2) else "hide", faces={"d": "dark"})
    for z in (-11, 33):
        B("body", (-14.6, 18.6, z), (14.6, 22.8, z + 2), "dark")
    for s in (-1, 1):
        B("body", (s * 14.2 - 0.6, 20, -10), (s * 14.2 + 0.6, 21.6, 34), "steel")
        for z in (-6, 6, 18, 30):
            B("body", (s * 14.2 - 0.9, 18, z), (s * 14.2 + 0.9, 27, z + 1.8), "steel")
    # The mast, its stays and a boom that swings over the load.
    B("body", (-2, 22, 29), (2, 66, 33), "oak")
    for y in (30, 46, 62):
        B("body", (-2.6, y, 28.4), (2.6, y + 1.8, 33.6), "steel")
    for s in (-1, 1):
        B("body", (s * 7 - 0.7, 21, 30.3), (s * 7 + 0.7, 47, 31.7), "oak", rot=("z", s * 21, (s * 7, 34, 31)))
    B("body", (-1.5, 58, -8), (1.5, 61, 34), "oak", rot=("x", 11, (0, 59, 31)))
    B("body", (-0.8, 40, 28), (0.8, 61, 29.4), "oak", rot=("x", 38, (0, 50, 29)))
    B("bell", (-0.4, 45, 1.2), (0.4, 66, 2), "steel")
    r.bones["bell"] = ("body", (0, 66, 1.6))
    B("bell", (-1.8, 43, -0.2), (1.8, 46, 3.4), "dark")
    B("bell", (-0.6, 39, 1), (0.6, 43, 2.2), "steel")
    B("bell", (-0.6, 38.4, 1), (2.4, 39.6, 2.2), "steel")
    # A winch on the mast.
    B("body", (-5, 34, 27), (5, 37.4, 29.4), "dark")
    B("body", (5, 33, 27.6), (6, 38.4, 28.8), "steel")
    B("body", (6, 37.4, 27.8), (9, 38.4, 28.6), "oak")
    # The load: dressed blocks, the top one chained, and the beam the crew sits on.
    for x0, y0, z0, x1, y1, z1, m in ((-12, 22, 3, -1, 31, 14, "stone"), (0.6, 22, 3.6, 12, 30, 13, "stone"), (-11, 22, -9.6, 11, 27.4, 1, "oak"), (-12, 22, 15, 12, 27.4, 26, "oak"), (-8, 31, 4.4, 4, 37, 12.6, "coatd")):
        B("body", (x0, y0, z0), (x1, y1, z1), m)
    for x in (-5, 1):
        B("body", (x, 22, 2.6), (x + 1, 37.5, 13.9), "steel", faces={})
    lamp(r, "lantern_fr", 12.6, 41, -11.6)
    B("body", (12, 22, -12.2), (13.2, 42, -11), "dark")
    lamp(r, "lantern_bl", -4.4, 64, 31)
    return r


def omnibus():
    """Two decks: the rich inside out of the rain, everybody else up the curling stair and along the roof."""
    r = gear("omnibus", rim="dark", rim2="black")
    B = r.box
    box_seat(r, "dark", "leather")
    benches(r, "hide")
    B("body", (-13.6, 19.6, -11), (13.6, 21.8, 36), "dark")
    for s in (-1, 1):
        def side(x0, x1, y0, y1, z0, z1, m):
            B("body", (min(s * x0, s * x1), y0, z0), (max(s * x0, s * x1), y1, z1), m)
        side(13, 14.2, 21.8, 31.4, -11, 1, "apron")
        side(13, 14.2, 21.8, 31.4, 9.4, 28, "apron")
        side(13.8, 14.8, 30.8, 32, -11, 1, "oak")
        side(13.8, 14.8, 30.8, 32, 9.4, 28, "oak")
        for z in (-11, 0, 9.4, 15.6, 21.8, 27):
            side(13, 14.2, 31.4, 46, z, z + 1.1, "oak")
        for z0, z1 in ((-9.9, 0), (10.5, 15.6), (16.7, 21.8), (22.9, 27)):
            side(13.4, 13.7, 39, 46, z0, z1, "glass")
        side(13, 14.6, 45.6, 48, -11.6, 28.6, "apron")
        d = "door_r" if s > 0 else "door_l"
        B(d, (min(s * 13, s * 14.2), 21.8, 1.2), (max(s * 13, s * 14.2), 32, 9.2), "apron")
        B(d, (min(s * 14.2, s * 14.9), 28.6, 2), (max(s * 14.2, s * 14.9), 29.6, 4.6), "steel")
        # The upper rail: boards at the foot, iron over.
        side(13.6, 14.6, 49.4, 54.4, -11, 28, "apron")
        side(13.8, 14.4, 58.4, 59.4, -11, 28, "steel")
        for z in (-11, -1, 9, 19, 27):
            side(13.8, 14.4, 54.4, 58.4, z, z + 0.8, "steel")
    B("body", (-13, 21.8, -11), (13, 48, -9.8), "apron")
    B("body", (-13, 21.8, 27), (2, 48, 28.2), "apron")
    B("body", (-15.4, 48, -13), (15.4, 49.6, 30), "dark")
    # Upper deck: one long back-to-back bench.
    B("body", (-5.4, 49.6, -8), (5.4, 53.6, 20), "dark")
    B("body", (-6.6, 53.6, -8.6), (6.6, 55, 20.6), "oak")
    B("body", (-0.8, 55, -8.6), (0.8, 62, 20.6), "oak")
    B("body", (-14, 49.4, -11.6), (14, 55.4, -10.6), "apron")
    B("body", (-14, 58.4, -11.4), (14, 59.4, -10.8), "steel")
    # The stair climbs across the back from the step to a gap in the upper rail, on two iron strings with a rail of its own.
    B("body", (-13.6, 14, 28), (13.6, 15.6, 38), "dark")
    for z in (29.4, 36.2):
        B("body", (-21, 31.4, z), (21, 32.8, z + 0.9), "steel", rot=("z", 53, (0, 32, 0)))
    for i in range(9):
        x, y = -11.6 + i * 2.75, 18.4 + i * 3.7
        B("body", (x - 1.9, y, 29.2), (x + 1.9, y + 1, 37.2), "oak")
    for i in range(0, 9, 2):
        x, y = -11.6 + i * 2.75, 19.4 + i * 3.7
        B("body", (x - 0.35, y, 36.5), (x + 0.35, y + 9, 37.2), "steel")
    B("body", (-19, 41, 36.4), (19, 42, 37.3), "steel", rot=("z", 53, (0, 41.4, 0)))
    for x, h in ((-10.6, 5), (-4, 7)):
        B("body", (x - 2.6, 49.6, 22), (x + 2.6, 49.6 + h, 27), "leather")
    lamp(r, "lantern_fr", 16, 47, -13)
    lamp(r, "lantern_fl", -16, 47, -13)
    lamp(r, "lantern_bl", -9, 47, 31.4)
    return r


def cabin():
    """Somebody lives in this one: a narrow crooked house on wheels, shingled, its stovepipe warm and one window lit."""
    r = gear("cabin", rim="dark", rim2="oak")
    B = r.box
    box_seat(r, "dark", "hide")
    benches(r, "hide")
    B("body", (-13, 19.6, -10), (13, 22, 33), "dark")
    # Clapboards that lean out as they rise.
    for s in (-1, 1):
        for i in range(7):
            y, x = 22 + i * 3.6, 12.2 + i * 0.42
            for z0, z1 in ((-10, 1), (9.4, 33)):
                if 2 <= i <= 4 and z0 > 0:
                    B("body", (min(s * x, s * (x + 1.2)), y, z0), (max(s * x, s * (x + 1.2)), y + 3.9, 14), "dark")
                    B("body", (min(s * x, s * (x + 1.2)), y, 24), (max(s * x, s * (x + 1.2)), y + 3.9, z1), "dark")
                else:
                    B("body", (min(s * x, s * (x + 1.2)), y, z0), (max(s * x, s * (x + 1.2)), y + 3.9, z1), "dark" if (i + (z0 > 0)) % 4 else "oak")
            d = "door_r" if s > 0 else "door_l"
            B(d, (min(s * x, s * (x + 1)), y, 1.3), (max(s * x, s * (x + 1)), y + 3.7, 9.1), "oak")
        # The lit window: one pane of light, crossed by iron.
        x = 13.4
        B("body", (min(s * x, s * (x + 0.6)), 29.2, 14), (max(s * x, s * (x + 0.6)), 40, 24), "lamp" if s > 0 else "glass")
        for a, b, c, d2 in ((33.8, 34.8, 14, 24), (29.2, 40, 18.5, 19.5)):
            B("body", (min(s * x, s * (x + 1.5)), a, c), (max(s * x, s * (x + 1.5)), b, d2), "dark")
        B("body", (min(s * 13, s * 17.6), 27.6, 13), (max(s * 13, s * 17.6), 28.8, 25), "oak")
        for z, m in ((15, "green"), (19, "red"), (22.6, "green")):
            B("body", (min(s * 14.8, s * 16.8), 28.8, z - 1), (max(s * 14.8, s * 16.8), 31.4, z + 1), m)
    B("body", (-14.4, 22, -10), (14.4, 47, -8.8), "dark")
    B("body", (-14.4, 22, 32), (14.4, 47, 33.2), "dark")
    # Shingles, five courses a side, the ridge off the middle so the whole roof leans.
    for s, n, w in ((-1, 6, 3.9), (1, 5, 3.6)):
        for i in range(n):
            x, y = s * (17.6 - i * w) + 1.2, 45.6 + i * 3.3
            B("body", (min(x, x - s * (w + 1.6)), y, -13 + (i % 2) * 0.7), (max(x, x - s * (w + 1.6)), y + 1.6, 36 - (i % 2) * 0.7), "black" if i % 3 else "apron", rot=("z", -s * 24, (x, y, 0)))
    B("body", (-3.6, 62.4, -13.6), (1.4, 64.6, 36.6), "dark")
    for z in (-9.8, 32.2):
        for i in range(4):
            B("body", (-13 + i * 3.1, 46 + i * 4, z), (13 - i * 3.7, 50.2 + i * 4, z + 0.8), "oak" if i % 2 else "dark")
    # The stovepipe, in three crooked lengths.
    for a, b, x, t in ((54, 66, 6.4, 0), (65, 73, 7.2, -12), (72, 79, 8.6, 8)):
        B("body", (x - 1.6, a, 17.4), (x + 1.6, b, 20.6), "steel", rot=("z", t, (x, a, 19)))
    B("body", (5.6, 79, 16.4), (11.4, 80.4, 21.6), "black")
    # Under the eaves: pans, a coil of rope, a bundle of something drying.
    for x, z, m, h in ((-18.2, 12, "steel", 5), (-18.4, 17, "dark", 7), (-18.2, 22, "straw", 6)):
        B("body", (x - 0.3, 44 - h / 2, z - 0.3), (x + 0.3, 46, z + 0.3), "leather")
        B("body", (x - 1, 44 - h, z - 2), (x + 1, 44 - h / 2, z + 2), m)
    lamp(r, "lantern_fr", 11.4, 45, -14.6)
    return r


KINDS = dict(mail=(mail, "Night mail", "A black body hung low between the axles, the mail locked in a boot behind, trunks strapped to the roof."),
             wagon=(wagon, "Market wagon", "Flared planks, five bent hoops and a canvas that sags between them. The back is full of what it sells."),
             dray=(dray, "Stone dray", "A flat timber bed with a working hoist, hauling the blocks that cities are built from."),
             omnibus=(omnibus, "Two-deck coach", "Dry benches inside, and a curling iron stair up to a long bench on the roof."),
             cabin=(cabin, "The house on wheels", "Somebody lives in it: leaning clapboards, a shingled roof, a crooked stovepipe and one lit window."))

if __name__ == "__main__":
    out = sys.argv[1] + "/cities"
    V, H = villager.outfits(), carriage.horse()
    for c in H.cubes:
        # A working horse: no gilding and no lamp on its collar.
        c["mat"] = {"gold": "iron", "lamp": "steel", "blue": "apron", "line": "leather"}.get(c["mat"], c["mat"])
        c["faces"] = {k: {"gold": "iron", "blue": "apron", "line": "leather"}.get(v, v) for k, v in c["faces"].items()}
    H.name = "city_horse"
    V.bake()
    H.bake()
    extra = [(suit, suit_glow, "blue_villager", villager.suit_boxes())]
    hz, seat, O = -(carriage.FRONT + carriage.HITCH), 0.6 * 16, {}
    for key, (make, title, why) in KINDS.items():
        C = make()
        for c in C.cubes:
            # Forged iron is dark and plain; a bright grey one turns to zigzags on thin bars. Only edges that rub stay bright.
            t = min(c["hi"][i] - c["lo"][i] for i in range(3))
            if c["mat"] in ("steel", "iron"):
                c["mat"] = "black" if c["mat"] == "steel" or key in ("mail", "omnibus") or t < 1.3 else "apron"
        C.bake()
        with open(A + "cuberig/%s.json" % C.name, "w", encoding="utf-8", newline="\n") as f:
            json.dump(C.game_json(), f, separators=(",", ":"))
        C.tex.save(A + "textures/entity/cuberig/%s.png" % C.name, optimize=True)
        C.glow.save(A + "textures/entity/cuberig/%s_glow.png" % C.name, optimize=True)
        parts = [dict(rig=C, prefix="c_"), dict(rig=H, prefix="h_", at=(0, 0, hz)), dict(rig=V, prefix="d_", groups={"coachman"}, extra=extra, at=(0, 31.4 - seat, -17))]
        pairs = dict(idle=("stand", 1.25, "drive", 1), start=("pull", 1, "drive_start", 1), walk=("walk", 1.2, "drive", 1), trot=("trot", 1.05, "drive", 1), stop=("halt", 1, "drive_stop", 1), board=("stand", 1, "drive", 1))
        clips = {"carriage_" + k: [(0, "carriage_" + k, O), (1, h, dict(speed=s)), (2, d, dict(speed=s2))] for k, (h, s, d, s2) in pairs.items()}
        name = "carriage_" + key
        glb("%s/%s.glb" % (out, name), parts, clips)
        with open("%s/%s.card.json" % (out, name), "w", encoding="utf-8", newline="\n") as f:
            json.dump(dict(model=name, glb=name + ".glb", view="model", fps=20, units="blocks (1 block = 1 m), seconds", lane="CITIES", title=title, why=why, kind="boxes", box_count=len(C.cubes), rights="original model and original pixel art",
                           source="mc-cities/tools/cities/carriages.py", in_game="the same boxes and the same clips (CubeRig)", clips=[dict(name=c, loop=c.split("_")[1] in ("idle", "walk", "trot"), seconds=round(C.clips[c]["len"], 2)) for c in clips]), f, indent=1)
        print(name, len(C.cubes), "boxes")
    H_json = H.game_json()
    with open(A + "cuberig/city_horse.json", "w", encoding="utf-8", newline="\n") as f:
        json.dump(H_json, f, separators=(",", ":"))
    H.tex.save(A + "textures/entity/cuberig/city_horse.png", optimize=True)
    H.glow.save(A + "textures/entity/cuberig/city_horse_glow.png", optimize=True)
