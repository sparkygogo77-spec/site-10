"""WILDPOWERS: the rail spike rifle, its spike, the chain harpoon, its head and chain link, the meteor core and the gravity
well grenade, as Minecraft item models made of boxes with pixel-painted faces (the same way as tools/toolkit_assets.py,
whose packing, writing and display helpers this uses).

Run:  python tools/wild/wild_assets.py
Out:  src/main/resources/assets/lanternring/items/<id>.json
      src/main/resources/assets/lanternring/models/item/<id>[_c1|_c2|_c3].json
      src/main/resources/assets/lanternring/textures/item/wild/<id>.png
      handovers/open/wildpowers/round-1/models.png (every model from two sides, for the rating round)

Axes as in toolkit_assets: +x forward (the muzzle, the spike's point), +y up, +z the right side.
The rifle has four looks for its charge (coils dark, then one, two, three coils lit), switched by how long use is held.
"""
import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, ".."))
import toolkit_assets as ta  # noqa: E402

ASSETS = ta.ASSETS
SHOTS = r"C:\Users\Josh\Downloads\New folder\handovers\open\wildpowers\round-1"
Box = ta.Box

PAL = {
    "gunmetal": (58, 62, 70), "gunmetal_dark": (36, 38, 44), "steel": (132, 136, 144), "chrome": (186, 190, 198),
    "walnut": (104, 64, 36), "walnut_dark": (78, 46, 26), "rubber": (30, 30, 33), "copper": (150, 86, 52),
    "coil_lit": (90, 220, 255), "cap": (40, 44, 52), "glow": (120, 236, 255), "glass": (70, 120, 140),
    "iron": (150, 152, 158), "iron_hot": (255, 120, 40), "hot": (255, 170, 60),
    "rope_steel": (92, 96, 104), "brass": (196, 160, 72), "red": (182, 36, 30), "barb": (170, 174, 182),
    "crust": (46, 40, 40), "crust_dark": (30, 26, 28), "lava": (255, 110, 30), "lava_hot": (255, 214, 90),
    "violet": (120, 60, 200), "violet_glow": (206, 140, 255), "shell": (52, 50, 62), "shell_dark": (34, 32, 42),
}
ta.PAL.update(PAL)


def paint(box, f):
    """Toolkit's painting for its own materials; these materials get their own rules here."""
    if box.mat not in PAL or box.mat in ("steel", "chrome", "rubber"):
        return ta_paint(box, f)
    w, h = ta.face_size(box, f)
    cu, cv = np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)
    X, Y, Z = ta.face_map(box, f, cu, cv)
    r = np.random.default_rng(ta.seed(box.name + f))
    m = box.mat
    img = np.ones((h, w, 3)) * np.array(PAL[m], float)
    jit = {"coil_lit": 0.02, "glow": 0.02, "lava_hot": 0.03, "violet_glow": 0.03, "hot": 0.03}.get(m, 0.05)
    img *= (1 + r.uniform(-jit, jit, (h, w)))[..., None]
    row, col = np.mgrid[0:h, 0:w]
    side = f not in ("up", "down")
    ix, iy, iz = (np.floor(V * ta.D + 1e-6).astype(int) for V in (X, Y, Z))

    def put(mask, c, k=1.0):
        img[mask] = img[mask] * (1 - k) + np.array(c, float) * k

    if m in ("walnut", "walnut_dark"):
        # Grain running along the stock.
        put((iy + (ix // 5)) % 3 == 0, np.array(PAL[m]) * 0.8)
    if m in ("copper", "coil_lit"):
        # Wound wire: a dark line between turns.
        put(ix % 2 == 1, np.array(PAL[m]) * (0.62 if m == "copper" else 0.8))
    if m in ("gunmetal", "gunmetal_dark", "cap") and side and h >= 3:
        img[0] *= 1.12
    if m == "glow":
        put((col + row) % 4 == 0, (230, 252, 255))
    if m == "iron_hot":
        # White-hot at the point, cooling to dull red toward the tail.
        k = np.clip((X - 4) / 12, 0, 1)
        img[:] = (np.array((130, 40, 30))[None, None] * (1 - k[..., None]) + np.array((255, 224, 140))[None, None] * k[..., None])
    if m == "hot":
        put((row + col) % 2 == 0, (255, 230, 150))
    if m == "barb" and side:
        img[-1] *= 0.75
    if m == "rope_steel":
        put((ix + iy + iz) % 2 == 0, (140, 144, 152))
    if m in ("crust", "crust_dark"):
        # Basalt crust, pitted, with glowing cracks through it.
        put(r.random((h, w)) < 0.18, np.array(PAL[m]) * 0.7)
        crack = (np.abs(np.sin(X * 1.9 + Y * 1.3) + np.cos(Z * 1.7 - Y * 0.9)) < 0.18)
        put(crack, PAL["lava"])
        put(crack & (r.random((h, w)) < 0.35), PAL["lava_hot"])
    if m in ("lava", "lava_hot"):
        put(r.random((h, w)) < 0.3, PAL["lava_hot"] if m == "lava" else (255, 250, 200))
    if m in ("shell", "shell_dark"):
        # Machined plates with a seam and rivets.
        put((ix % 4 == 0) | (iy % 4 == 0), np.array(PAL[m]) * 0.72)
        put((ix % 4 == 2) & (iy % 4 == 2), (150, 150, 164))
    if m == "violet_glow":
        put(col % 2 == 0, (236, 200, 255))
    if w >= 3 and h >= 3 and m not in ("glow", "coil_lit", "lava", "lava_hot", "hot", "violet_glow", "iron_hot"):
        k = 0.74
        img[0, :] *= k
        img[-1, :] *= k
        img[1:-1, 0] *= k
        img[1:-1, -1] *= k
    return np.clip(img, 0, 255).astype(np.uint8)


ta_paint = ta.paint
ta.paint = paint


# ---------------------------------------------------------------- the models

def rail_rifle(lit):
    """lit: how many coils glow (0-3)."""
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    # Stock and grip.
    add("butt", (-14, 2, 6.5), (-12, 9, 9.5), "rubber")
    add("stock", (-12, 3, 6.75), (-3, 8.5, 9.25), "walnut")
    add("stock_comb", (-11, 8.5, 7), (-4, 9.5, 9), "walnut_dark")
    add("grip", (-4, -2, 7), (-1.5, 4, 9), "walnut_dark")
    add("trigger_guard", (-2, -1.5, 7.5), (2, -1, 8.5), "gunmetal_dark")
    add("trigger", (-0.5, -0.5, 7.75), (0.25, 1.5, 8.25), "steel")
    # Receiver and capacitor pack.
    add("receiver", (-3, 3, 6.5), (6, 8.5, 9.5), "gunmetal")
    add("capacitor", (0, 0, 6.75), (10, 3, 9.25), "cap")
    add("cap_glow_l", (1, 1, 6.5), (9, 2, 6.75), "glow" if lit >= 3 else "glass")
    add("cap_glow_r", (1, 1, 9.25), (9, 2, 9.5), "glow" if lit >= 3 else "glass")
    add("cell_1", (2, 3, 6.25), (4, 4.5, 6.5), "brass")
    add("cell_2", (5, 3, 6.25), (7, 4.5, 6.5), "brass")
    # The two rails the spike rides, with the spike seen between them.
    add("rail_top", (6, 6.5, 7), (30, 7.5, 9), "chrome")
    add("rail_bottom", (6, 3.5, 7), (30, 4.5, 9), "chrome")
    add("spike_loaded", (8, 5.25, 7.75), (27, 5.75, 8.25), "iron")
    add("bore_left", (6, 4.5, 6.75), (30, 6.5, 7), "gunmetal_dark")
    add("bore_right", (6, 4.5, 9), (30, 6.5, 9.25), "gunmetal_dark")
    # Three coils round the rails, lit one by one as it charges.
    for i, x in enumerate((10, 16, 22)):
        mat = "coil_lit" if lit > i else "copper"
        add("coil_%d_top" % (i + 1), (x, 7.5, 6.25), (x + 3, 8.5, 9.75), mat)
        add("coil_%d_bottom" % (i + 1), (x, 2.5, 6.25), (x + 3, 3.5, 9.75), mat)
        add("coil_%d_left" % (i + 1), (x, 3.5, 6), (x + 3, 7.5, 6.75), mat)
        add("coil_%d_right" % (i + 1), (x, 3.5, 9.25), (x + 3, 7.5, 10), mat)
    add("muzzle_brace", (29, 3, 6.5), (31, 8, 9.5), "gunmetal")
    # Scope on a rail.
    add("scope_mount", (0, 8.5, 7.5), (4, 9.5, 8.5), "gunmetal_dark")
    add("scope", (-1, 9.5, 7), (6, 11.5, 9), "gunmetal_dark")
    add("scope_lens", (6, 9.75, 7.25), (6.5, 11.25, 8.75), "glow" if lit >= 1 else "glass")
    return L


RIFLE_GRIP = np.array([-2.75, 1.5, 8])


def rail_spike(hot=False):
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    m = "iron_hot" if hot else "iron"
    add("shaft", (0, 7.25, 7.25), (13, 8.75, 8.75), m)
    add("tip_1", (13, 7.5, 7.5), (14.5, 8.5, 8.5), m)
    add("tip_2", (14.5, 7.75, 7.75), (16, 8.25, 8.25), m)
    add("fin_top", (0, 8.75, 7.75), (3.5, 10, 8.25), "steel")
    add("fin_bottom", (0, 6, 7.75), (3.5, 7.25, 8.25), "steel")
    add("fin_left", (0, 7.75, 6), (3.5, 8.25, 7.25), "steel")
    add("fin_right", (0, 7.75, 8.75), (3.5, 8.25, 10), "steel")
    return L


def hot_rim():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    # A glowing square ring round the hole, flat against the wall (the y-z plane).
    add("rim_top", (7.9, 9.5, 6), (8.1, 10.5, 10), "hot")
    add("rim_bottom", (7.9, 5.5, 6), (8.1, 6.5, 10), "hot")
    add("rim_left", (7.9, 6.5, 5.5), (8.1, 9.5, 6.5), "hot")
    add("rim_right", (7.9, 6.5, 9.5), (8.1, 9.5, 10.5), "hot")
    add("ember_1", (7.85, 10.5, 7), (8.05, 11, 8), "lava")
    add("ember_2", (7.85, 5, 8.5), (8.05, 5.5, 9.5), "lava")
    return L


def chain_harpoon():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    add("stock", (-12, 3, 6.75), (-2, 7.5, 9.25), "walnut")
    add("butt", (-13, 2.5, 6.5), (-12, 8, 9.5), "rubber")
    add("grip", (-4, -2.5, 7), (-1.5, 3.5, 9), "walnut_dark")
    add("trigger_guard", (-2, -2, 7.5), (1.5, -1.5, 8.5), "gunmetal_dark")
    add("trigger", (-0.5, -1, 7.75), (0.25, 1, 8.25), "steel")
    add("body", (-2, 3, 6.5), (8, 8, 9.5), "gunmetal")
    add("tube", (8, 4.5, 7), (24, 7, 9), "gunmetal_dark")
    add("tube_band_1", (12, 4.25, 6.75), (13, 7.25, 9.25), "brass")
    add("tube_band_2", (20, 4.25, 6.75), (21, 7.25, 9.25), "brass")
    # The reel on the right side with chain wound round it, and its crank.
    add("reel_drum", (0, 2, 9.5), (6, 8, 12), "rope_steel")
    add("reel_flange_front", (6, 1.5, 9.5), (6.5, 8.5, 12.5), "gunmetal_dark")
    add("reel_flange_back", (-0.5, 1.5, 9.5), (0, 8.5, 12.5), "gunmetal_dark")
    add("crank_arm", (2.5, 4.5, 12.5), (3.5, 9, 13), "steel")
    add("crank_knob", (2.25, 9, 12.75), (3.75, 10.5, 14.25), "red")
    add("chain_feed", (6.5, 6.5, 9), (9, 7.5, 10.5), "rope_steel")
    # The barbed head loaded in the muzzle.
    add("head_shaft", (24, 5.25, 7.5), (28, 6.25, 8.5), "steel")
    add("head_point", (28, 5.5, 7.75), (31, 6, 8.25), "barb")
    add("barb_top", (25, 6.25, 7.75), (28, 7.25, 8.25), "barb", rot=(22.5, "z", (28, 6.25, 8)))
    add("barb_bottom", (25, 4.25, 7.75), (28, 5.25, 8.25), "barb", rot=(-22.5, "z", (28, 5.25, 8)))
    add("sight", (6, 8, 7.75), (7, 9, 8.25), "steel")
    return L


HARPOON_GRIP = np.array([-2.75, 1, 8])


def harpoon_head():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    add("eye_top", (0, 8.75, 7.5), (2, 9.25, 8.5), "steel")
    add("eye_bottom", (0, 6.75, 7.5), (2, 7.25, 8.5), "steel")
    add("eye_back", (0, 7.25, 7.5), (0.5, 8.75, 8.5), "steel")
    add("shaft", (2, 7.5, 7.5), (11, 8.5, 8.5), "steel")
    add("head", (11, 7.25, 7.25), (14, 8.75, 8.75), "barb")
    add("point", (14, 7.6, 7.6), (16, 8.4, 8.4), "barb")
    add("barb_top", (9, 8.5, 7.75), (13, 9.5, 8.25), "barb", rot=(22.5, "z", (13, 8.5, 8)))
    add("barb_bottom", (9, 6.5, 7.75), (13, 7.5, 8.25), "barb", rot=(-22.5, "z", (13, 7.5, 8)))
    add("barb_left", (9, 7.75, 6.5), (13, 8.25, 7.5), "barb", rot=(22.5, "y", (13, 8, 7.5)))
    add("barb_right", (9, 7.75, 8.5), (13, 8.25, 9.5), "barb", rot=(-22.5, "y", (13, 8, 8.5)))
    return L


def chain_link():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    # An oval link along x, 5 px long, in the x-y plane.
    add("side_top", (5.5, 9, 7.5), (10.5, 10, 8.5), "rope_steel")
    add("side_bottom", (5.5, 6, 7.5), (10.5, 7, 8.5), "rope_steel")
    add("end_front", (10.5, 7, 7.5), (11.5, 9, 8.5), "rope_steel")
    add("end_back", (4.5, 7, 7.5), (5.5, 9, 8.5), "rope_steel")
    return L


def meteor_core():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    add("core", (4.5, 4.5, 4.5), (11.5, 11.5, 11.5), "lava")
    add("crust_top", (4, 10.5, 5), (11, 12.5, 11), "crust")
    add("crust_bottom", (5, 3.5, 4.5), (12, 5.5, 11.5), "crust_dark")
    add("crust_left", (4, 5, 3.5), (11.5, 11, 5.5), "crust")
    add("crust_right", (4.5, 4.5, 10.5), (11, 10.5, 12.5), "crust_dark")
    add("crust_front", (10.5, 5, 5), (12.5, 11, 10.5), "crust")
    add("crust_back", (3.5, 5.5, 5.5), (5.5, 10.5, 11), "crust_dark")
    add("lump_1", (8, 12, 6), (10, 13, 8), "crust_dark")
    add("lump_2", (6, 2.5, 8), (8, 3.5, 10), "crust")
    add("lump_3", (12, 7, 7), (13, 9, 9), "crust_dark")
    add("vent_1", (7, 12.5, 8.5), (8, 13, 9.5), "lava_hot")
    add("vent_2", (12.5, 6, 9), (13, 7, 10), "lava_hot")
    return L


def gravity_grenade():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    add("body", (5, 5, 5), (11, 11, 11), "shell")
    add("cap_top", (5.5, 11, 5.5), (10.5, 11.5, 10.5), "shell_dark")
    add("cap_bottom", (5.5, 4.5, 5.5), (10.5, 5, 10.5), "shell_dark")
    add("cap_left", (5.5, 5.5, 4.5), (10.5, 10.5, 5), "shell_dark")
    add("cap_right", (5.5, 5.5, 11), (10.5, 10.5, 11.5), "shell_dark")
    add("cap_front", (11, 5.5, 5.5), (11.5, 10.5, 10.5), "shell_dark")
    add("cap_back", (4.5, 5.5, 5.5), (5, 10.5, 10.5), "shell_dark")
    add("band", (4.75, 7.5, 4.75), (11.25, 8.5, 11.25), "violet_glow")
    add("fuse", (7.25, 11.5, 7.25), (8.75, 13, 8.75), "steel")
    add("spoon", (8.75, 9, 7.5), (9.5, 13, 8.5), "steel")
    add("ring", (6, 12.5, 7.75), (7.25, 13.5, 8.25), "brass")
    add("core_window", (7, 7, 11.5), (9, 9, 11.75), "violet")
    return L


# ---------------------------------------------------------------- displays

disp, left, P1, P3, Rx, Ry, Rz = ta.disp, ta.left, ta.P1, ta.P3, ta.Rx, ta.Ry, ta.Rz
IDENT = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}


def long_gun_display(grip, c, scale):
    gui = Rz(30) @ Rx(18) @ Ry(-14)
    return {
        "thirdperson_righthand": disp(Rx(-8) @ P3, scale * 0.9, grip, (0, -2.6, 1.8)),
        "thirdperson_lefthand": left(disp(Rx(-8) @ P3, scale * 0.9, grip, (0, -2.6, 1.8))),
        "firstperson_righthand": disp(Ry(-2) @ Rx(2) @ P1, scale, grip, (3.2, 0.2, -3.2)),
        "firstperson_lefthand": left(disp(Ry(2) @ Rx(2) @ P1, scale, grip, (-3.2, 0.2, -3.2))),
        "gui": disp(gui, 0.42, c, (0, 0, 0)),
        "ground": disp(np.eye(3), 0.3, c, (0, 2, 0)),
        "fixed": disp(Ry(180) @ Rz(30), 0.45, c, (0, 0, 0)),
        "head": disp(Ry(-90), 0.6, c, (0, 14, 0)),
    }


def small_display(c, fixed_ident=True, gui_scale=0.9, hand_scale=0.45):
    return {
        "thirdperson_righthand": disp(Rx(-20) @ Ry(30), hand_scale, c, (0, 1.0, 1.0)),
        "thirdperson_lefthand": left(disp(Rx(-20) @ Ry(30), hand_scale, c, (0, 1.0, 1.0))),
        "firstperson_righthand": disp(Ry(-25) @ Rx(10), hand_scale * 1.2, c, (1.5, 3.0, -1.0)),
        "firstperson_lefthand": left(disp(Ry(25) @ Rx(10), hand_scale * 1.2, c, (-1.5, 3.0, -1.0))),
        "gui": disp(Rx(25) @ Ry(-40), gui_scale, c, (0, 0, 0)),
        "ground": disp(np.eye(3), 0.4, c, (0, 2, 0)),
        "fixed": IDENT if fixed_ident else disp(np.eye(3), 1, c, (0, 0, 0)),
        "head": disp(np.eye(3), 0.6, c, (0, 14, 0)),
    }


def part_display(gui_rot=None):
    d = {"fixed": IDENT, "gui": disp(gui_rot if gui_rot is not None else Rz(45) @ Rx(20), 0.95, np.array([8, 8, 8]), (0, 0, 0)),
         "ground": disp(np.eye(3), 0.5, np.array([8, 8, 8]), (0, 2, 0))}
    for k in ("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand"):
        d[k] = disp(Rz(45), 0.5, np.array([8, 8, 8]), (0, 2, 0)) if "right" in k else left(disp(Rz(45), 0.5, np.array([8, 8, 8]), (0, 2, 0)))
    return d


# ---------------------------------------------------------------- writing

def write(id_, boxes, display, model=None):
    model = model or id_
    tex, uv = ta.build(boxes)
    tdir = os.path.join(ASSETS, "textures", "item", "wild")
    os.makedirs(tdir, exist_ok=True)
    Image.fromarray(tex, "RGBA").save(os.path.join(tdir, model + ".png"))
    els = [ta.element_json(b, i, uv) for i, b in enumerate(boxes)]
    ta.write_model(os.path.join(ASSETS, "models", "item", model + ".json"), "lanternring:item/wild/" + model, els, display)
    return boxes, tex, uv


def write_plain_item(id_):
    ta.write_item(id_)


def write_rifle_item():
    p = os.path.join(ASSETS, "items", "rail_rifle.json")
    stage = lambda m: {"type": "minecraft:model", "model": "lanternring:item/" + m}
    d = {"model": {"type": "minecraft:condition", "property": "minecraft:using_item",
                   "on_false": stage("rail_rifle"),
                   "on_true": {"type": "minecraft:range_dispatch", "property": "minecraft:use_duration", "scale": 0.05,
                               "entries": [{"threshold": 0.33, "model": stage("rail_rifle_c2")},
                                           {"threshold": 0.66, "model": stage("rail_rifle_c3")},
                                           {"threshold": 1.0, "model": stage("rail_rifle_c4")}],
                               "fallback": stage("rail_rifle_c1")}}}
    with open(p, "w", newline="\n") as fh:
        fh.write(json.dumps(d, indent="\t") + "\n")


def sheet(models):
    """Every model from two sides on one picture, for the rating round."""
    tiles = []
    for name, (boxes, tex, uv) in models:
        lo = np.min([b.a for b in boxes], 0)
        hi = np.max([b.b for b in boxes], 0)
        c = (lo + hi) / 2
        size = float(np.max(hi - lo))
        row = []
        for eye in ((1.0, 0.7, 1.3), (-1.1, 0.5, -0.9)):
            view = ta.look(eye)
            qs = ta.quads(boxes, tex, uv, lambda P, c=c: P - c)
            im = ta.render([qs], (300, 220), view, 230 / max(size, 6))
            row.append(im)
        tile = Image.new("RGB", (600, 250), (28, 30, 36))
        tile.paste(row[0], (0, 30))
        tile.paste(row[1], (300, 30))
        ImageDraw.Draw(tile).text((8, 8), name, fill=(230, 230, 230))
        tiles.append(tile)
    cols = 2
    rows = (len(tiles) + cols - 1) // cols
    out = Image.new("RGB", (600 * cols, 250 * rows), (20, 20, 24))
    for i, t in enumerate(tiles):
        out.paste(t, ((i % cols) * 600, (i // cols) * 250))
    os.makedirs(SHOTS, exist_ok=True)
    out.save(os.path.join(SHOTS, "models.png"))


def main():
    shown = []
    c_rifle = np.array([8, 4.5, 8])
    for lit in range(4):
        name = "rail_rifle" if lit == 0 else "rail_rifle_c%d" % (lit + 1)
        m = write("rail_rifle", rail_rifle(lit), long_gun_display(RIFLE_GRIP, c_rifle, 0.55), model=name)
        if lit in (0, 3):
            shown.append(("rail rifle" + (" (charged)" if lit else ""), m))
    # The first charge look (c1) is the dark one while use has only just begun.
    write("rail_rifle", rail_rifle(0), long_gun_display(RIFLE_GRIP, c_rifle, 0.55), model="rail_rifle_c1")
    write_rifle_item()
    shown.append(("rail spike", write("rail_spike", rail_spike(), part_display())))
    shown.append(("rail spike, hot", write("rail_spike_hot", rail_spike(True), part_display())))
    write("hot_rim", hot_rim(), part_display())
    shown.append(("chain harpoon", write("chain_harpoon", chain_harpoon(), long_gun_display(HARPOON_GRIP, np.array([6, 4, 9]), 0.6))))
    shown.append(("harpoon head", write("harpoon_head", harpoon_head(), part_display())))
    write("chain_link", chain_link(), part_display())
    shown.append(("meteor core", write("meteor_core", meteor_core(), small_display(np.array([8, 8, 8]), fixed_ident=True, hand_scale=0.5))))
    shown.append(("gravity well grenade", write("gravity_grenade", gravity_grenade(), small_display(np.array([8, 8, 8]), fixed_ident=True, hand_scale=0.45))))
    for id_ in ("rail_spike", "rail_spike_hot", "hot_rim", "chain_harpoon", "harpoon_head", "chain_link", "meteor_core", "gravity_grenade"):
        write_plain_item(id_)
    sheet(shown)
    print("wild assets written;", len(shown), "models on the sheet")


if __name__ == "__main__":
    main()
