"""🔧 GUNBENCH: the gun bench and the shooting target: pixel textures, block and item models, blockstates, loot, recipes.
Run from the checkout: python tools/gun_bench_assets.py"""
import json, math, random
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources"
A, D = ROOT / "assets/lanternring", ROOT / "data/lanternring"


def hexes(*h):
    return [tuple(int(x[i:i + 2], 16) for i in (0, 2, 4)) + (255,) for x in h]


WOOD = hexes("4a3220", "573b26", "63452c", "6f4f34")
BEAM = hexes("2c1e15", "35251a", "3f2d20", "49352a")
STEEL = hexes("3c4348", "474f55", "525b61", "616b72", "78838a")
BOARD = hexes("52625f", "5a6b68", "637572", "1c2325")
GREEN = hexes("1d4a2b", "26603a", "2f7a49", "45a066", "55ff77")
BRASS = hexes("7a5420", "a67a2e", "d0a247", "f0cf7a")


def new(n=16):
    return Image.new("RGBA", (n, n))


def grain(name, pal, plank, up=False, seed=1):
    """Boards with their grain along x (or y): long streaks of near tones, a dark line between two boards."""
    r, im = random.Random(seed), new()
    for b in range(0, 16, plank):
        tone = r.choice([1, 2, 2])
        for k in range(plank):
            x = 0
            while x < 16:
                run, t = r.randint(3, 7), max(0, min(3, tone + r.choice([-1, 0, 0, 0, 1])))
                for i in range(x, min(16, x + run)):
                    p = (b + k, i) if up else (i, b + k)
                    im.putpixel(p, pal[0] if k == plank - 1 else pal[t])
                x += run
        if not up:
            for x in (1, 14):
                im.putpixel((x, b + plank // 2 - (plank > 4)), (24, 17, 12, 255))
    save(name, im)


def save(name, im):
    p = A / "textures/block" / (name + ".png")
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p)


def textures():
    grain("gun_bench_wood", WOOD, 4, seed=4)
    grain("gun_bench_beam", BEAM, 4, up=True, seed=7)
    r = random.Random(11)
    # The worn steel top: plates with lighter edges, scratches.
    im = new()
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), STEEL[3] if y == 0 else STEEL[0] if y == 15 else STEEL[r.choice([1, 1, 2, 2, 2])])
    for sx, sy, n in ((2, 4, 5), (8, 9, 4), (10, 3, 3), (3, 12, 4)):
        for i in range(n):
            im.putpixel((sx + i, sy + i // 2), STEEL[3 if i % 2 else 4])
    save("gun_bench_steel", im)
    # The pegboard: a hole every four pixels, each with a lit lower edge.
    im = new()
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), BOARD[r.choice([0, 1, 1, 1, 2])])
    for y in range(2, 16, 4):
        for x in range(2, 16, 4):
            im.putpixel((x, y), BOARD[3])
            im.putpixel((x, y + 1), (124, 142, 138, 255))
    save("gun_bench_board", im)
    # A drawer's front: 9 wide, 3 high, its handle in the middle; three tones, one per row of the picture.
    im = new()
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), WOOD[r.choice([1, 2, 2, 3])])
    for row in range(5):
        y = row * 3
        for x in range(9):
            im.putpixel((x, y), WOOD[3])
            im.putpixel((x, y + 2), BEAM[1])
        for x in range(3, 6):
            im.putpixel((x, y + 1), BRASS[2 if x == 4 else 1])
    save("gun_bench_drawer", im)
    for name, pal, light in (("gun_bench_green", GREEN, 3), ("gun_bench_brass", BRASS, 3)):
        im = new()
        for y in range(16):
            for x in range(16):
                im.putpixel((x, y), pal[light] if y % 8 == 0 else pal[0] if y % 8 == 7 else pal[r.choice([1, 1, 2])])
        save(name, im)
    # The target: ten rings, two to a colour, 32 pixels (a ring is a twentieth of a block).
    bands = [hexes("d8d2c0", "c6bfab"), hexes("2a2c30", "3a3d42"), hexes("2f6f9e", "255a82"), hexes("b5352c", "95271f"), hexes("e8c344", "fff0a0")]
    for lit in (False, True):
        im = new(32)
        for y in range(32):
            for x in range(32):
                far = math.hypot((x + 0.5) / 32 - 0.5, (y + 0.5) / 32 - 0.5)
                ring = 10 - int(far / 0.05)
                edge = x in (0, 31) or y in (0, 31)
                if edge:
                    c = STEEL[2 if (x + y) % 7 else 4]
                elif ring < 1:
                    c = WOOD[1 + (y // 3 + x // 9) % 3]
                else:
                    c = bands[(ring - 1) // 2][(ring - 1) % 2]
                    if r.random() < 0.07:
                        c = tuple(max(0, v - 14) for v in c[:3]) + (255,)
                if lit:
                    to = (190, 255, 200)
                    c = tuple(int(v + (t - v) * (0.2 if edge else 0.5)) for v, t in zip(c, to)) + (255,)
                im.putpixel((x, y), c)
        save("shooting_target_lit" if lit else "shooting_target", im)
    im = new()
    src = Image.open(A / "textures/block/gun_bench_wood.png")
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), STEEL[2 if (x + y) % 5 else 3] if x in (0, 15) or y in (0, 15) else src.getpixel((x, y)))
    save("shooting_target_side", im)


def put(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent="\t") + "\n", encoding="utf8", newline="\n")


def box(x0, y0, z0, x1, y1, z1, tex, uv=None):
    def span(a, b):
        n = min(16, b - a)
        s = a % 16
        return [s, s + n] if s + n <= 16 else [16 - n, 16]

    def face(u, v):
        return {"uv": [u[0], v[0], u[1], v[1]], "texture": "#" + tex}

    v = span(-y1, -y0)
    f = {"north": face(span(-x1, -x0), v), "south": face(span(x0, x1), v), "west": face(span(z0, z1), v), "east": face(span(-z1, -z0), v),
         "up": face(span(x0, x1), span(z0, z1)), "down": face(span(x0, x1), span(-z1, -z0))}
    if uv:
        f["north"]["uv"] = uv
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": f}


# Facing north: whoever stands before it looks to +z, his left is +x.
LEFT = [
    box(13, 0, 1, 16, 12, 4, "beam"), box(13, 0, 12, 16, 12, 15, "beam"),
    box(0, 3, 2, 13, 4.5, 15, "wood"), box(0, 10, 1.5, 13, 12, 3, "beam"), box(0, 10, 13, 13, 12, 14.5, "beam"),
    box(3, 4.5, 5, 11, 9, 12, "green"), box(6, 6.5, 4.5, 8, 7.5, 5, "brass"),
    box(0, 12, 0, 16, 14, 16, "wood"), box(0, 14, 0, 16, 15, 16, "steel"),
    # the vice
    box(8.5, 15, 2, 13.5, 16, 6, "steel"), box(8.5, 16, 2.5, 10, 18.5, 5.5, "green"), box(11.5, 16, 2.5, 13, 18.5, 5.5, "green"),
    box(10, 17.5, 2.5, 10.4, 18.75, 5.5, "steel"), box(11.1, 17.5, 2.5, 11.5, 18.75, 5.5, "steel"), box(10, 16.25, 3.5, 15.75, 17, 4.5, "steel"), box(15, 15.25, 3.75, 15.5, 18.25, 4.25, "brass"),
    box(0, 15, 14, 15, 30, 15, "board"), box(15, 15, 13, 16, 31, 16, "beam"), box(0, 30, 13, 15, 31, 16, "beam"),
]
RIGHT = [
    box(0, 0, 1, 3, 12, 4, "beam"), box(0, 0, 12, 3, 12, 15, "beam"),
    box(3, 1.5, 2, 14, 12, 14, "wood"), box(14, 3, 2, 16, 4.5, 15, "wood"), box(14, 10, 1.5, 16, 12, 3, "beam"), box(14, 10, 13, 16, 12, 14.5, "beam"),
    box(4, 8.5, 1.3, 13, 11.5, 2, "drawer", [0, 0, 9, 3]), box(4, 5.25, 1.3, 13, 8.25, 2, "drawer", [0, 3, 9, 6]), box(4, 2, 1.3, 13, 5, 2, "drawer", [0, 6, 9, 9]),
    box(0, 12, 0, 16, 14, 16, "wood"), box(0, 14, 0, 16, 15, 16, "steel"),
    # a green mat, three rounds standing
    box(5, 15, 1.5, 15, 15.4, 8.5, "green"), box(1.5, 15, 3, 2.5, 17, 4, "brass"), box(3, 15, 2, 4, 17, 3, "brass"), box(3, 15, 4.5, 4, 17, 5.5, "brass"),
    box(1, 15, 14, 16, 30, 15, "board"), box(0, 15, 13, 1, 31, 16, "beam"), box(1, 30, 13, 16, 31, 16, "beam"),
]


def moved(parts, dx):
    out = json.loads(json.dumps(parts))
    for p in out:
        p["from"][0] += dx
        p["to"][0] += dx
    return out


def models():
    tex = {k: "lanternring:block/gun_bench_" + k for k in ("wood", "beam", "steel", "board", "drawer", "green", "brass")} | {"particle": "lanternring:block/gun_bench_wood"}
    base = {"parent": "minecraft:block/block", "textures": tex}
    put(A / "models/block/gun_bench_left.json", base | {"elements": LEFT})
    put(A / "models/block/gun_bench_right.json", base | {"elements": RIGHT})
    put(A / "models/item/gun_bench.json", base | {"elements": moved(LEFT, 8) + moved(RIGHT, -8), "display": {
        "gui": {"rotation": [25, 205, 0], "translation": [0, -2, 0], "scale": [0.44, 0.44, 0.44]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, -3, 0], "scale": [0.4, 0.4, 0.4]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
        "firstperson_righthand": {"rotation": [0, 200, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]},
        "firstperson_lefthand": {"rotation": [0, 160, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]}}})
    for lit in ("", "_lit"):
        t = {"front": "lanternring:block/shooting_target" + lit, "side": "lanternring:block/shooting_target_side", "particle": "lanternring:block/shooting_target_side"}
        faces = {s: {"uv": [0, 0, 16, 16], "texture": "#front" if s == "north" else "#side", "cullface": s} for s in ("north", "south", "east", "west", "up", "down")}
        put(A / f"models/block/shooting_target{lit}.json", {"parent": "minecraft:block/block", "textures": t, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces}]})
    put(A / "models/item/shooting_target.json", {"parent": "lanternring:block/shooting_target", "display": {"gui": {"rotation": [30, 135, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]}}})
    for i in ("gun_bench", "shooting_target"):
        put(A / f"items/{i}.json", {"model": {"type": "minecraft:model", "model": f"lanternring:item/{i}"}})
    turn = {"north": 0, "east": 90, "south": 180, "west": 270}

    def way(model, y):
        return {"model": "lanternring:block/" + model} | ({"y": y} if y else {})
    put(A / "blockstates/gun_bench.json", {"variants": {f"facing={f},main={m}": way("gun_bench_left" if m == "true" else "gun_bench_right", y) for f, y in turn.items() for m in ("true", "false")}})
    put(A / "blockstates/shooting_target.json", {"variants": {f"facing={f},lit={m}": way("shooting_target" + ("_lit" if m == "true" else ""), y) for f, y in turn.items() for m in ("true", "false")}})


def data():
    for i in ("gun_bench", "shooting_target"):
        entry = {"type": "minecraft:item", "name": "lanternring:" + i}
        if i == "gun_bench":
            entry["condition"] = {"type": "minecraft:match_block", "blocks": "lanternring:gun_bench", "state": {"main": "true"}}
        put(D / f"loot_table/blocks/{i}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [entry]}]})
    put(D / "recipe/gun_bench.json", {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["III", "PSP", "P P"],
        "key": {"I": "minecraft:iron_ingot", "P": "#minecraft:planks", "S": "minecraft:smithing_table"}, "result": {"id": "lanternring:gun_bench"}})
    put(D / "recipe/shooting_target.json", {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["PWP", "WRW", "PWP"],
        "key": {"P": "#minecraft:planks", "W": "minecraft:white_wool", "R": "minecraft:red_dye"}, "result": {"id": "lanternring:shooting_target", "count": 2}})
    put(ROOT / "data/minecraft/tags/block/mineable/axe.json", {"replace": False, "values": ["lanternring:gun_bench", "lanternring:shooting_target"]})


if __name__ == "__main__":
    textures()
    models()
    data()
    print("made")
