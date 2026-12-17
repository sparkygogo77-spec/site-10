"""SWORDARMS: the combat knife (a blocky model of small cubes with a pixel-shaded texture), the swing trail texture, and the
sound list for sounds.json.

Run:  python tools/melee_assets.py
Out:  textures/item/combat_knife.png, models/item/combat_knife.json, items/combat_knife.json,
      textures/entity/melee_trail.png, and the melee lines of sounds.json (kept in order, others untouched).
"""
import json
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring")

# ---------------------------------------------------------------- the knife's texture: 16 x 16, regions by part
# Each region is (u, v, w, h) in pixels; faces of a part all read its region (a long face stretches its shading along).
STEEL = [(206, 212, 220), (184, 191, 201), (160, 168, 179), (138, 146, 158)]
EDGE = [(236, 240, 246), (222, 228, 236)]
DARK = [(78, 82, 90), (62, 66, 73), (48, 51, 57)]
GRIP = [(52, 40, 32), (40, 31, 25), (30, 23, 19)]
WRAP = [(92, 76, 58), (74, 61, 47)]


def knife_texture():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    # Blade (0,0)-(4,12): steel, a fuller line down the middle, the edge column bright.
    for y in range(12):
        for x in range(4):
            c = STEEL[min(3, (x + y // 4) % 4)]
            if x == 2:
                c = STEEL[3]
            if x == 0:
                c = EDGE[y % 2]
            px[x, y] = c + (255,)
    # Tip (4,0)-(6,3).
    for y in range(3):
        for x in range(4, 6):
            px[x, y] = (EDGE[0] if x == 4 else STEEL[1]) + (255,)
    # Guard (6,0)-(10,2): dark steel, a lit top row.
    for y in range(2):
        for x in range(6, 10):
            px[x, y] = (DARK[0] if y == 0 else DARK[1 + x % 2]) + (255,)
    # Grip (10,0)-(14,8): dark with lighter cord wraps every other row.
    for y in range(8):
        for x in range(10, 14):
            px[x, y] = (WRAP[x % 2] if y % 2 == 0 else GRIP[(x + y) % 3]) + (255,)
    # Pommel (6,3)-(9,6).
    for y in range(3, 6):
        for x in range(6, 9):
            px[x, y] = DARK[(x + y) % 3] + (255,)
    return im


def face(u, v, w, h):
    return [u, v, u + w, v + h]


def part(name, frm, to, region, skip=()):
    u, v, w, h = region
    faces = {}
    for f in ("north", "south", "east", "west", "up", "down"):
        if f in skip:
            continue
        faces[f] = {"uv": face(u, v, w, h), "texture": "#t"}
    return {"name": name, "from": frm, "to": to, "faces": faces}


def knife_model():
    blade, tip, guard, grip, pommel = (0, 0, 4, 12), (4, 0, 2, 3), (6, 0, 4, 2), (10, 0, 4, 8), (6, 3, 3, 3)
    el = [
        # The blade, long and narrow, edge on one side; a spine a touch thicker.
        part("blade", [7.25, 6.5, 7.6], [8.75, 14.0, 8.4], blade),
        part("spine", [8.5, 6.5, 7.5], [9.0, 13.0, 8.5], blade),
        part("tip", [7.25, 14.0, 7.65], [8.4, 15.2, 8.35], tip),
        part("tip_point", [7.25, 15.2, 7.7], [7.85, 15.9, 8.3], tip),
        # The guard across, the grip with its wraps, the pommel.
        part("guard", [6.2, 5.8, 7.2], [9.8, 6.5, 8.8], guard),
        part("grip", [7.35, 2.0, 7.35], [8.65, 5.8, 8.65], grip),
        part("wrap_low", [7.25, 2.6, 7.25], [8.75, 3.0, 8.75], grip),
        part("wrap_high", [7.25, 4.6, 7.25], [8.75, 5.0, 8.75], grip),
        part("pommel", [7.1, 1.1, 7.1], [8.9, 2.0, 8.9], pommel),
    ]
    disp = lambda r, t, s: {"rotation": r, "translation": t, "scale": [s, s, s]}
    return {
        "ambientocclusion": False,
        "textures": {"t": "lanternring:item/combat_knife", "particle": "lanternring:item/combat_knife"},
        "elements": el,
        "display": {
            "gui": disp([0, 0, -45], [0, 0, 0], 1.0),
            "ground": disp([0, 0, 0], [0, 2, 0], 0.5),
            "fixed": disp([0, 0, -45], [0, 0, 0], 1.0),
            "thirdperson_righthand": disp([-90, 0, 0], [0, 1.5, 1.0], 0.85),
            "thirdperson_lefthand": disp([-90, 0, 0], [0, 1.5, 1.0], 0.85),
            "firstperson_righthand": disp([-20, -10, 0], [1.13, 3.2, 1.13], 0.68),
            "firstperson_lefthand": disp([-20, 10, 0], [1.13, 3.2, 1.13], 0.68),
        },
    }


def trail_texture():
    """A blocky band: the outer edge (u 1) bright, steps of light toward the inner edge, a little along v so it reads as cut."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = x / 15
            step = int(k * 5) / 5
            a = int(255 * (0.35 + 0.65 * step ** 1.6))
            b = 255 if x >= 14 else int(200 + 55 * step)
            if (y // 4 + x // 4) % 2 == 0 and x < 13:
                b -= 18
            px[x, y] = (b, b, 255, a)
    return im


SOUNDS = ["swing_whoosh", "swing_heavy", "hit_flesh", "hit_bone", "hit_metal", "hit_wood", "hit_stone", "hit_slime", "hit_shell",
          "knife_out", "knife_stab", "knife_backstab", "guard_up", "guard_block", "parry", "stagger", "skin_cut"]


def sounds_json():
    path = os.path.join(RES, "sounds.json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for s in SOUNDS:
        data["melee." + s] = {"sounds": ["lanternring:melee/%s_%d" % (s, i) for i in (1, 2, 3)], "subtitle": "subtitles.lanternring.melee." + s}
    text = json.dumps(data, indent=2, ensure_ascii=False) + "\n"
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def main():
    os.makedirs(os.path.join(RES, "textures", "item"), exist_ok=True)
    knife_texture().save(os.path.join(RES, "textures", "item", "combat_knife.png"))
    trail_texture().save(os.path.join(RES, "textures", "entity", "melee_trail.png"))
    with open(os.path.join(RES, "models", "item", "combat_knife.json"), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(knife_model(), indent="\t") + "\n")
    with open(os.path.join(RES, "items", "combat_knife.json"), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps({"model": {"type": "minecraft:model", "model": "lanternring:item/combat_knife"}}, indent="\t") + "\n")
    sounds_json()
    print("melee assets written")


main()
