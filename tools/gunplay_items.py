"""🎯 GUNPLAY: the item and block files of the throwables and the wall chalk, and the chalk stick's 16 px picture.

  python tools/gunplay_items.py
"""
import json
import os
import random

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../src/main/resources/assets/lanternring")


def w(path, data):
    p = os.path.join(OUT, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent="\t")
        f.write("\n")


NADES = {"frag_grenade": "nade_frag", "smoke_grenade": "nade_smoke", "flash_grenade": "nade_flash", "sticky_bomb": "nade_sticky"}
for item, model in NADES.items():
    w(f"items/{item}.json", {"model": {"type": "minecraft:special", "base": f"lanternring:item/{item}", "model": {"type": "lanternring:ktm", "model": model, "size": 4.5}}})
    w(f"models/item/{item}.json", {
        "gui_light": "front",
        "textures": {"particle": "minecraft:block/gray_concrete"},
        "display": {
            "gui": {"rotation": [25, -40, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 1, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1.5, 2, 1], "scale": [0.55, 0.55, 0.55]},
            "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [1.5, 2, 1], "scale": [0.55, 0.55, 0.55]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1.5], "scale": [0.4, 0.4, 0.4]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1.5], "scale": [0.4, 0.4, 0.4]},
        },
    })

# The wall chalk: a block drawn by its block entity (no faces of its own), an item that is a stick of chalk.
w("blockstates/wall_chalk.json", {"variants": {f"facing={f}": {"model": "lanternring:block/wall_chalk"} for f in ("north", "south", "east", "west")}})
w("models/block/wall_chalk.json", {"textures": {"particle": "minecraft:block/calcite"}})
w("items/wall_chalk.json", {"model": {"type": "minecraft:model", "model": "lanternring:item/wall_chalk"}})
w("models/item/wall_chalk.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "lanternring:item/wall_chalk"}})

rnd = random.Random(7)
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
px = im.load()
# A short fat stick of chalk lying corner to corner, worn at one end, its dust beside it.
for i in range(3, 13):
    for d in (-1, 0, 1):
        x, y = i + d, 15 - i
        if 0 <= x < 16 and 0 <= y < 16:
            v = 236 - (18 if d == 1 else 0) - (10 if i > 10 else 0) + rnd.randint(-6, 6)
            px[x, y] = (v, v, v - 8, 255)
for x, y in ((12, 3), (13, 2), (13, 4), (11, 2)):
    px[x, y] = (200, 200, 192, 255)
for x, y in ((4, 14), (6, 15), (2, 13), (3, 15)):
    px[x, y] = (226, 226, 218, 140)
os.makedirs(os.path.join(OUT, "textures/item"), exist_ok=True)
im.save(os.path.join(OUT, "textures/item/wall_chalk.png"))
print("written")
