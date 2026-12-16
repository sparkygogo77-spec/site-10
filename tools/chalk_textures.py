"""🎯 GUNPLAY: the chalk wall guns' pictures. For each gun's .ktm, a picture the size of its own texture where every box face is
outlined in chalk (a broken white line, thicker on big faces) and lightly hatched inside. Drawn on the gun's own boxes, flattened
against the wall (client gunplay/ChalkRenderer), it reads as a chalk sketch of that gun.

  python tools/chalk_textures.py      (writes textures/ktm/<model>_chalk.png for every gun in guns.json, the 1911 too)
"""
import json
import os
import random
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "../src/main/resources/assets/lanternring")
sys.path.insert(0, HERE)
src = open(os.path.join(HERE, "ktm_dump.py"), encoding="utf-8").read().split("def mat")[0]
g = {"__file__": os.path.join(HERE, "ktm_dump.py")}
exec(src, g)
load = g["load"]


def chalk(model):
    tex = Image.open(os.path.join(ROOT, "textures/ktm", model + ".png"))
    W, H = tex.size
    nodes, meshes, clips = load(os.path.join(ROOT, "ktm", model + ".ktm"))
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = out.load()
    rnd = random.Random(model)
    seen = set()
    for m in meshes:
        uv, idx = m["uv"], m["idx"]
        for t in range(0, len(idx), 3):
            us = [uv[idx[t + k] * 2] for k in range(3)]
            vs = [uv[idx[t + k] * 2 + 1] for k in range(3)]
            x0, x1 = int(min(us) * W + 0.5), int(max(us) * W + 0.5) - 1
            y0, y1 = int(min(vs) * H + 0.5), int(max(vs) * H + 0.5) - 1
            if x1 < x0 or y1 < y0 or (x0, y0, x1, y1) in seen:
                continue
            seen.add((x0, y0, x1, y1))
            w, h = x1 - x0 + 1, y1 - y0 + 1
            thick = 2 if min(w, h) >= 12 else 1
            for y in range(y0, y1 + 1):
                for x in range(x0, x1 + 1):
                    if not (0 <= x < W and 0 <= y < H):
                        continue
                    edge = x - x0 < thick or x1 - x < thick or y - y0 < thick or y1 - y < thick
                    if edge:
                        if rnd.random() < 0.88:
                            v = 225 + rnd.randint(0, 30)
                            px[x, y] = (v, v, v - 6, 230 + rnd.randint(0, 25))
                    elif (x + y) % 5 == 0 and rnd.random() < 0.45 and min(w, h) > 4:
                        v = 200 + rnd.randint(0, 40)
                        px[x, y] = (v, v, v - 8, 160)
    out.save(os.path.join(ROOT, "textures/ktm", model + "_chalk.png"))
    return len(seen)


def main():
    models = {"gun_m1911"}
    for gun in json.load(open(os.path.join(ROOT, "guns.json"), encoding="utf-8"))["guns"]:
        models.add(gun["model"])
    for m in sorted(models):
        print(m, chalk(m), "faces")


main()
