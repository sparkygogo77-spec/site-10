"""🩸 BULLETWOUND: writes the item files of the guns (items/<id>.json and models/item/<id>.json): J's model drawn by
client wound/GunItemRenderer, turned and sized for a slot, a hand, the ground and a frame by how long the gun is.
Run: python tools/gun_items.py"""
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../src/main/resources/assets/lanternring")
GUNS = {"pistol_1911": "gun_m1911"}
for g in json.load(open(os.path.join(OUT, "guns.json"), encoding="utf-8"))["guns"]:
    GUNS[g["id"]] = g["model"]


def r(v):
    return [round(x, 2) for x in v]


for gun, model in GUNS.items():
    text = subprocess.run([sys.executable, os.path.join(HERE, "ktm_dump.py"), model], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
    lo, hi, trigger = [9, 9], [-9, -9], (0.07, 0.08)
    for line in text.splitlines():
        if "g_trigger" in line:
            a = re.findall(r"-?\d+\.\d+", line.split("at", 1)[1])
            trigger = float(a[0]), float(a[1])
        if "box" not in line or "flash" in line or "casing" in line:
            continue
        b = [float(x) for x in re.findall(r"-?\d+\.\d+", line.split("box", 1)[1])]
        lo, hi = [min(lo[0], b[0]), min(lo[1], b[2])], [max(hi[0], b[1]), max(hi[1], b[3])]
    grip = trigger[0] - 0.045, trigger[1] - 0.03
    mid, wide = ((lo[0] + hi[0]) / 2 - grip[0], (lo[1] + hi[1]) / 2 - grip[1]), hi[0] - lo[0]
    rifle = wide > 0.5

    def side(size):
        return {"rotation": [0, 90, 0], "translation": r([mid[0] * size * 16, -mid[1] * size * 16, 0]), "scale": r([size] * 3)}

    hand = 1.1 if rifle else 1.7
    first = 1.15 if rifle else 2
    display = {
        "gui": side(1.0 / wide), "fixed": side(0.9 / wide),
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [1.0 if rifle else 1.8] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, -0.4, -0.3] if rifle else [0, 0.1, -0.8], "scale": [hand] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [first] * 3},
    }
    os.makedirs(os.path.join(OUT, "models/item"), exist_ok=True)
    with open(os.path.join(OUT, "models/item", gun + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"gui_light": "front", "textures": {"particle": "lanternring:item/pistol_1911"}, "display": display}, f, indent="\t")
        f.write("\n")
    with open(os.path.join(OUT, "items", gun + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"model": {"type": "minecraft:special", "base": "lanternring:item/" + gun, "model": {"type": "lanternring:gun", "gun": gun}}}, f, indent="\t")
        f.write("\n")
    print(gun, "length %.3f" % wide, "rifle" if rifle else "pistol", display["gui"])
