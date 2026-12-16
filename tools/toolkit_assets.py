"""TOOLKIT: the chainsaw and the fuel can, as plain Minecraft item models made of boxes with pixel-painted faces.

Run:  python tools/toolkit_assets.py
Out:  src/main/resources/assets/lanternring/items/{chainsaw,fuel_can}.json
      src/main/resources/assets/lanternring/models/item/{chainsaw,chainsaw_body,chainsaw_chain,fuel_can}.json
      src/main/resources/assets/lanternring/textures/item/{chainsaw,fuel_can}.png
      handovers/open/shots/toolkit/chainsaw_model.png (a contact sheet: iso views, first person, third person, slot icons)

Every model is a list of named boxes with a material. Each face gets its own patch of one texture per item, painted as seen
from outside with the top up, at D texels per model unit, with a 1 px darker rim. The chainsaw's chain is its own elements
(all named chain_*), so the game can draw chainsaw_body and chainsaw_chain apart and slide the chain.

Chainsaw axes: +x is forward (the bar), +y up, +z the saw's right side (bar, clutch cover). The rear handle grip is at G.
"""
import json
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring")
SHOT = r"C:\Users\Josh\Downloads\New folder\handovers\open\shots\toolkit\chainsaw_model.png"
D = 2  # texels per model unit
FACES = ("north", "east", "south", "west", "up", "down")


class Box:
    def __init__(self, name, a, b, mat, rot=None):
        self.name, self.a, self.b, self.mat, self.rot = name, np.array(a, float), np.array(b, float), mat, rot


# ---------------------------------------------------------------- the chainsaw

def chainsaw():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    # Engine housing: dark crankcase below, orange shell above, the top cover with moulded ridges.
    add("crankcase", (0, 0, 4), (13, 3, 11), "black")
    add("housing", (0, 3, 4), (13, 10, 11), "orange")
    add("top_cover", (0.5, 10, 4.5), (12.5, 12, 10.5), "orange")
    for i, z in enumerate((5.5, 7.25, 9)):
        add("ridge_%d" % (i + 1), (2.5, 12, z), (10, 12.5, z + 0.5), "orange")
    add("cover_latch", (5, 10.5, 10.5), (7, 11.5, 11), "black")
    # Left side: the recoil (pull-start) cover with vent slots, its hub, the pull handle and a bit of cord.
    add("recoil_cover", (1, 1, 2.5), (9.5, 9, 4), "recoil")
    add("recoil_hub", (4, 4, 2), (6.5, 6.5, 2.5), "black")
    add("pull_handle", (2.5, 9.5, 1.5), (7.5, 10.5, 3), "rubber")
    add("pull_cord", (4.5, 9, 2), (5, 9.5, 2.5), "cord")
    # Rear: fuel tank, rear handle loop (post + rubber grip), trigger, throttle lockout, choke tab, the caps.
    add("tank", (-10, 0, 5), (0, 3, 10), "orange_dark")
    add("rear_post", (-10, 3, 6.5), (-8, 10.5, 8.5), "orange")
    add("grip", (-8, 8.5, 6.5), (-1, 10.5, 8.5), "rubber")
    add("grip_neck", (-1, 8.5, 6), (0.5, 11, 9), "orange")
    add("trigger", (-3, 7, 7), (-1.5, 8.5, 8), "black")
    add("lockout", (-6.5, 10.5, 7), (-4.5, 11, 8), "black")
    add("choke", (-1, 4.5, 6.5), (0, 5.5, 8.5), "red")
    add("fuel_cap", (-8, 0.5, 4), (-5.5, 3, 5), "red")
    add("oil_cap", (1.5, 0.5, 11), (3.5, 2.5, 12), "white")
    # Front: wrap-round front handle, chain brake guard leaning forward, exhaust grille, bucking spikes.
    add("front_handle_left", (11, 1.5, 2), (12.5, 13, 3.5), "black")
    add("front_handle_foot", (11, 0.5, 2), (12.5, 1.5, 4), "black")
    add("front_handle_top", (11, 13, 2), (12.5, 14.5, 10.5), "black")
    add("front_handle_right", (11, 11.5, 9), (12.5, 13, 10.5), "black")
    add("brake_guard", (13.5, 8, 3), (14.5, 15, 10.5), "brake", rot=(-22.5, "z", (14, 8, 7)))
    add("exhaust", (13, 3.5, 6.5), (14.5, 8, 10.5), "grille")
    add("spike_plate", (13, 0.5, 8.5), (13.5, 3.5, 10.5), "steel")
    add("spike_upper", (13.5, 2.5, 9), (14.5, 3.5, 10), "steel")
    add("spike_lower", (13.5, 0.5, 9), (14.5, 1.5, 10), "steel")
    # Right side: clutch cover over the bar root (warning sticker), two bar nuts.
    add("clutch_cover", (5, 0.5, 12), (15.5, 7.5, 13.5), "black")
    add("bar_nut_1", (11.5, 3.5, 13.5), (12.5, 4.5, 14), "steel")
    add("bar_nut_2", (13.5, 3.5, 13.5), (14.5, 4.5, 14), "steel")
    # Guide bar with a stepped nose; rivet and slot are painted on.
    add("bar", (7, 2, 11), (30, 6, 12), "chrome")
    add("bar_nose_1", (30, 2.5, 11), (31, 5.5, 12), "chrome")
    add("bar_nose_2", (31, 3, 11), (31.5, 5, 12), "chrome")
    # The chain: strands, nose links, cutters alternating left/right.
    cz = (10.75, 12.25)
    add("chain_top", (10, 6, cz[0]), (30, 6.5, cz[1]), "chain")
    add("chain_bottom", (10, 1.5, cz[0]), (30, 2, cz[1]), "chain")
    add("chain_nose_top_1", (30, 5.5, cz[0]), (31, 6, cz[1]), "chain")
    add("chain_nose_top_2", (31, 5, cz[0]), (31.5, 5.5, cz[1]), "chain")
    add("chain_nose_tip", (31.5, 3, cz[0]), (32, 5, cz[1]), "chain")
    add("chain_nose_bottom_2", (31, 2.5, cz[0]), (31.5, 3, cz[1]), "chain")
    add("chain_nose_bottom_1", (30, 2, cz[0]), (31, 2.5, cz[1]), "chain")
    for k, x in enumerate(range(16, 30, 2)):
        z = (cz[0], 11.5) if k % 2 == 0 else (11.5, cz[1])
        add("chain_tooth_top_%d" % (k + 1), (x, 6.5, z[0]), (x + 1, 7, z[1]), "tooth")
    for k, x in enumerate(range(17, 30, 2)):
        z = (cz[0], 11.5) if k % 2 == 0 else (11.5, cz[1])
        add("chain_tooth_bottom_%d" % (k + 1), (x, 1, z[0]), (x + 1, 1.5, z[1]), "tooth")
    return L


SAW_GRIP = np.array([-4.5, 9.5, 7.5])


# ---------------------------------------------------------------- the fuel can

def fuel_can():
    L = []
    add = lambda *a, **k: L.append(Box(*a, **k))
    add("body", (2, 0.5, 5), (14, 15, 11), "can")
    add("foot", (2.5, 0, 5.5), (13.5, 0.5, 10.5), "can_dark")
    add("seam", (1.5, 0.5, 7.75), (14.5, 15.5, 8.25), "can_seam")
    add("handle_post_1", (4.5, 15, 7.25), (5.5, 17, 8.75), "can")
    add("handle_post_2", (7.5, 15, 7.25), (8.5, 17, 8.75), "can")
    add("handle_post_3", (10.5, 15, 7.25), (11.5, 17, 8.75), "can")
    add("handle_bar", (4.5, 17, 7.25), (11.5, 18, 8.75), "can")
    add("spout_base", (12, 15, 6.5), (14, 15.5, 9.5), "can_dark")
    add("spout_cap", (12.25, 15.5, 7), (13.75, 17, 9), "black")
    add("cap_lever", (11, 16.5, 7.5), (12.25, 17, 8.5), "steel")
    add("vent_plug", (2.75, 15, 7.5), (3.75, 15.5, 8.5), "black")
    return L


CAN_GRIP = np.array([8, 17.5, 8])

# ---------------------------------------------------------------- painting

PAL = {
    "orange": (232, 110, 24), "orange_dark": (206, 92, 20), "black": (46, 46, 50), "rubber": (30, 30, 33),
    "recoil": (62, 62, 67), "cord": (222, 212, 170), "red": (198, 32, 30), "white": (234, 234, 226),
    "brake": (40, 40, 44), "grille": (78, 78, 82), "steel": (132, 136, 144), "chrome": (182, 188, 196),
    "chain": (62, 64, 70), "tooth": (150, 154, 162), "can": (178, 28, 24), "can_dark": (138, 20, 18),
    "can_seam": (160, 24, 20),
}

STICKER = ["KKKKKKKKKK",
           "KYYYYYYYYK",
           "KYYYKKYYYK",
           "KYYKYYKYYK",
           "KYYKYYKYYK",
           "KYKKKKKKYK",
           "KYKKYYKKYK",
           "KYYYYYYYYK",
           "KYKKKKKKYK",
           "KKKKKKKKKK"]


def face_size(box, f):
    dx, dy, dz = (box.b - box.a) * D
    w, h = {"up": (dx, dz), "down": (dx, dz), "north": (dx, dy), "south": (dx, dy), "west": (dz, dy), "east": (dz, dy)}[f]
    return max(1, int(round(w))), max(1, int(round(h)))


def face_map(box, f, cu, cv):
    """World point for face-local (cu, cv) in 0..1 (u right, v down, seen from outside, top up)."""
    (x1, y1, z1), (x2, y2, z2) = box.a, box.b
    dx, dy, dz = box.b - box.a
    one = np.ones_like(cu)
    if f == "up":
        return x1 + cu * dx, y2 * one, z1 + cv * dz
    if f == "down":
        return x1 + cu * dx, y1 * one, z2 - cv * dz
    if f == "north":
        return x2 - cu * dx, y2 - cv * dy, z1 * one
    if f == "south":
        return x1 + cu * dx, y2 - cv * dy, z2 * one
    if f == "west":
        return x1 * one, y2 - cv * dy, z1 + cu * dz
    return x2 * one, y2 - cv * dy, z2 - cu * dz


def seed(s):
    h = 17
    for ch in s:
        h = (h * 31 + ord(ch)) & 0x7FFFFFFF
    return h


def paint(box, f):
    w, h = face_size(box, f)
    cu, cv = np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)
    X, Y, Z = face_map(box, f, cu, cv)
    r = np.random.default_rng(seed(box.name + f))
    m = box.mat
    img = np.ones((h, w, 3)) * np.array(PAL[m], float)
    jit = {"chrome": 0.025, "steel": 0.04, "chain": 0.0, "tooth": 0.0}.get(m, 0.045)
    img *= (1 + r.uniform(-jit, jit, (h, w)))[..., None]
    row, col = np.mgrid[0:h, 0:w]
    side = f not in ("up", "down")
    ix, iy, iz = np.floor(X * D + 1e-6).astype(int), np.floor(Y * D + 1e-6).astype(int), np.floor(Z * D + 1e-6).astype(int)

    def put(mask, c, k=1.0):
        img[mask] = img[mask] * (1 - k) + np.array(c, float) * k

    if m in ("orange", "orange_dark", "can", "can_dark", "can_seam", "black", "brake", "recoil", "red", "white"):
        if side and h >= 3:
            img[0] *= 1.08  # light catches the top row of a moulded face
    if m in ("orange", "orange_dark"):
        if box.name.startswith("ridge"):
            if f == "up":
                img *= 1.12
        if box.name == "top_cover" and f == "up":
            vents = (X > 1.5) & (X < 4.5) & (iz % 2 == 0) & (Z > 5.5) & (Z < 9.5)
            put(vents, (40, 24, 12))
        if box.name == "housing" and side:
            put(iy == 13, (170, 74, 16))  # moulding seam between shell halves
            if f == "north":
                put((X > 9.6) & (X < 10.6) & (Y > 4.5) & (Y < 8.5) & (iy % 2 == 0), (150, 64, 14))  # cooling louvres
        if box.name == "tank" and f == "north":
            win = (X > -4.5) & (X < -1) & (Y > 1) & (Y < 2)
            put(win, (150, 108, 50))
            put(win & (Y < 1.5), (110, 70, 26))  # fuel line seen through the window
        if box.name == "tank" and f == "down":
            img *= 0.85
    if m == "rubber":
        dots = (row % 2 == 0) & ((col + row // 2) % 2 == 0)
        put(dots, (66, 66, 70))
    if m == "recoil" and f == "north":
        hub = (np.abs(X - 5.25) < 2.0) & (np.abs(Y - 5.25) < 2.0)
        slots = (iy % 2 == 0) & (ix % 4 != 3) & (X > 1.5) & (X < 9) & (Y > 1.5) & (Y < 8.5) & ~hub
        put(slots, (16, 16, 18))
        put((iy % 2 == 1) & slots[np.clip(row - 1, 0, h - 1), col], (84, 84, 90))  # lip under each slot
    if m == "black" and box.name == "recoil_hub" and f == "north":
        put((np.abs(X - 5.25) < 0.6) & (np.abs(Y - 5.25) < 0.6), (110, 112, 118))
    if m == "black" and box.name == "clutch_cover" and f == "south":
        c = np.floor((X - 5.5) * D).astype(int)
        rr = np.floor((7 - Y) * D).astype(int)
        ins = (c >= 0) & (c < 10) & (rr >= 0) & (rr < 10)
        for i, j in zip(*np.nonzero(ins)):
            ch = STICKER[rr[i, j]][c[i, j]]
            img[i, j] = (238, 196, 28) if ch == "Y" else (22, 22, 22)
        put((X > 13) & (X < 15) & (Y > 5.5) & (Y < 6.5) & (ix % 2 == 0), (24, 24, 26))  # chain tension slot marks
    if m == "brake":
        if side:
            put(iy % 3 == 0, (60, 60, 66))  # moulded ribs
    if m in ("red", "white"):
        if side:
            put(col % 2 == 1, np.array(PAL[m]) * 0.72)  # grip ridges round the cap
        else:
            put((np.abs(cu - 0.5) < 0.3) & (np.abs(cv - 0.5) < 0.3), np.array(PAL[m]) * 1.1)
    if m == "grille":
        if f == "east":
            put(col % 2 == 0, (18, 18, 20))
            put(col % 2 == 1, (156, 158, 164))
            put((row == 0) | (row == h - 1), (110, 112, 118))
        elif side:
            put(row % 3 == 1, (30, 30, 32))
    if m == "steel":
        if f in ("south", "east", "north") and w >= 2 and h >= 2 and box.name.startswith("bar_nut"):
            put((row > 0) & (col > 0), (96, 98, 104))
        img[0] = np.minimum(img[0] * 1.25, 255)
    if m == "chrome":
        if side:
            img *= (1.1 - 0.16 * cv)[..., None]
            if box.name == "bar" and f in ("north", "south"):
                put((row == 1) | (row == h - 2), (150, 156, 164))  # rails where the chain rides
                slot = (X > 16.5) & (X < 20.5) & (Y > 3.5) & (Y < 4.5)
                put(slot, (26, 26, 30))
                put((X > 16.5) & (X < 20.5) & (iy == 6), (232, 236, 240))
                for rx in (27.5, 25.0):
                    ring = (np.abs(X - rx) < 1.0) & (np.abs(Y - 4) < 1.0)
                    core = (np.abs(X - rx) < 0.5) & (np.abs(Y - 4) < 0.5)
                    put(ring, (92, 96, 104))
                    put(core, (236, 238, 242))
        else:
            put(np.abs(Z - 11.5) < 0.26, (70, 72, 78))  # the groove the drive links run in
    if m == "chain":
        along = iy if box.name == "chain_nose_tip" else ix
        bright = along % 2 == 0
        img[:] = (54, 56, 62)
        put(bright, (170, 172, 180))
        if side:
            put(bright & ((row == 0) | (row == h - 1)), (120, 122, 130))
    if m == "tooth":
        if f == "up":
            img[:] = (222, 224, 230)
        elif side:
            img[-1] = (90, 92, 98)
            if f in ("east", "west"):
                img[:] = img * 0.8
    if m == "cord":
        img[row % 2 == 1] *= 0.85
    if m in ("can", "can_dark") and box.name == "body" and f in ("north", "south"):
        emboss(img, h, w)
    if m == "can" and box.name == "body" and f == "up":
        put((row == h // 2) & (col > 2) & (col < w - 3), (150, 22, 20))
    if m == "can_seam":
        if f == "up":
            img *= 1.15
    # 1 px darker rim on every face big enough to have one.
    if w >= 3 and h >= 3 and m not in ("chain",):
        k = 0.74 if m not in ("chrome", "tooth") else 0.82
        img[0, :] *= k
        img[-1, :] *= k
        img[1:-1, 0] *= k
        img[1:-1, -1] *= k
    return np.clip(img, 0, 255).astype(np.uint8)


def emboss(img, h, w):
    """A recessed panel with a raised X, lit from the upper left."""
    r0, r1, c0, c1 = 3, h - 4, 3, w - 4
    row, col = np.mgrid[0:h, 0:w]
    inside = (row >= r0) & (row <= r1) & (col >= c0) & (col <= c1)
    a = (row - r0) / (r1 - r0)
    b = (col - c0) / (c1 - c0)
    t = 1.6 / max(r1 - r0, 1) * 1.5
    x = inside & ((np.abs(a - b) < t) | (np.abs(a + b - 1) < t))
    lit = np.array((214, 52, 44), float)
    dark = np.array((112, 14, 12), float)
    # Recessed panel: shadow on its top and left inner edge, light on the bottom and right.
    img[r0, c0:c1 + 1] = dark
    img[r0:r1 + 1, c0] = dark
    img[r1, c0:c1 + 1] = lit
    img[r0:r1 + 1, c1] = lit
    up = np.roll(x, 1, 0)
    left = np.roll(x, 1, 1)
    down = np.roll(x, -1, 0)
    right = np.roll(x, -1, 1)
    hi = x & (~up | ~left)
    lo = x & (~down | ~right) & ~hi
    img[x] = img[x] * 1.06
    img[hi] = lit
    img[lo] = dark


# ---------------------------------------------------------------- packing and writing

def build(boxes):
    patches = []
    for bi, bx in enumerate(boxes):
        for f in FACES:
            patches.append((bi, f, paint(bx, f)))
    order = sorted(range(len(patches)), key=lambda i: (-patches[i][2].shape[0], -patches[i][2].shape[1]))
    T = 64
    while True:
        place, x, y, shelf, ok = {}, 0, 0, 0, True
        for i in order:
            hh, ww = patches[i][2].shape[:2]
            if x + ww > T:
                x, y, shelf = 0, y + shelf, 0
            if y + hh > T or ww > T:
                ok = False
                break
            place[i] = (x, y)
            x += ww
            shelf = max(shelf, hh)
        if ok:
            break
        T *= 2
    tex = np.zeros((T, T, 4), np.uint8)
    uv = {}
    for i, (bi, f, img) in enumerate(patches):
        x, y = place[i]
        hh, ww = img.shape[:2]
        tex[y:y + hh, x:x + ww, :3] = img
        tex[y:y + hh, x:x + ww, 3] = 255
        s = 16.0 / T
        uv[(bi, f)] = [x * s, y * s, (x + ww) * s, (y + hh) * s]
    return tex, uv


def fmt(v):
    v = round(float(v), 4)
    return int(v) if v == int(v) else v


def element_json(bx, bi, uv):
    e = {"name": bx.name, "from": [fmt(v) for v in bx.a], "to": [fmt(v) for v in bx.b]}
    if bx.rot:
        e["rotation"] = {"angle": bx.rot[0], "axis": bx.rot[1], "origin": [fmt(v) for v in bx.rot[2]]}
    e["faces"] = {f: {"uv": [fmt(v) for v in uv[(bi, f)]], "texture": "#t"} for f in FACES}
    return e


def write_model(path, tex_id, elements, display):
    head = {"ambientocclusion": False, "textures": {"t": tex_id, "particle": tex_id}}
    lines = ["{"]
    for k, v in head.items():
        lines.append('\t"%s": %s,' % (k, json.dumps(v)))
    lines.append('\t"elements": [')
    lines.append(",\n".join("\t\t" + json.dumps(e, separators=(",", ":")) for e in elements))
    lines.append("\t],")
    lines.append('\t"display": {')
    lines.append(",\n".join('\t\t"%s": %s' % (k, json.dumps(v)) for k, v in display.items()))
    lines.append("\t}")
    lines.append("}")
    with open(path, "w", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")


def write_item(id_):
    p = os.path.join(ASSETS, "items", id_ + ".json")
    with open(p, "w", newline="\n") as fh:
        fh.write('{\n\t"model": {\n\t\t"type": "minecraft:model",\n\t\t"model": "lanternring:item/%s"\n\t}\n}\n' % id_)


# ---------------------------------------------------------------- display transforms

def Rx(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


def Ry(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])


def Rz(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def euler_xyz(M):
    """Minecraft display rotation [x, y, z] (rotationXYZ: M = Rx Ry Rz) for a rotation matrix."""
    b = math.asin(max(-1, min(1, M[0, 2])))
    if abs(M[0, 2]) > 0.9999:  # gimbal: put it all in z
        a, c = 0.0, math.atan2(M[1, 0], M[1, 1])
    else:
        a = math.atan2(-M[1, 2], M[2, 2])
        c = math.atan2(-M[0, 1], M[0, 0])
    return [round(math.degrees(v), 2) for v in (a, b, c)]


def disp(M, s, anchor, target):
    """A display entry that turns the model by M, scales it by s and puts model point `anchor` at `target` (px)."""
    t = np.array(target, float) - s * M @ (np.array(anchor, float) - 8)
    t = np.clip(t, -80, 80)
    rot = euler_xyz(M)
    M2 = Rx(rot[0]) @ Ry(rot[1]) @ Rz(rot[2])
    assert np.allclose(M2, M, atol=1e-3), (M, M2)
    return {"rotation": rot, "translation": [round(float(v), 3) for v in t], "scale": [s, s, s]}


def left(d):
    """Minecraft renders a *_lefthand entry with its y/z turns and x shift negated; write it so that the effective
    transform is `d` (d is what the left hand should really get)."""
    r, t = d["rotation"], d["translation"]
    return {"rotation": [r[0], -r[1] + 0.0, -r[2] + 0.0], "translation": [-t[0] + 0.0, t[1], t[2]], "scale": d["scale"]}


# Model axes to the hand frames.
# Third person (after the arm's own turn): item +x = outward (player's right), +y = forward, +z = up.
P3 = np.array([[0, 0, 1], [1, 0, 0], [0, 1, 0]], float)   # model x->fwd(y), y->up(z), z->out(x)
# First person (camera space): +x right, +y up, +z back toward the eye.  Model x -> -z.
P1 = Ry(90)
# GUI looks down -z at the model's +z side.


def saw_display():
    c = np.array([11, 7.25, 8])  # middle of the saw's bounding box
    gui = Rz(32) @ Rx(22) @ Ry(-12)
    return {
        "thirdperson_righthand": disp(Rx(-24) @ P3, 0.45, SAW_GRIP, (0, -3.0, 1.6)),
        "thirdperson_lefthand": left(disp(Rx(-24) @ P3, 0.45, SAW_GRIP, (0, -3.0, 1.6))),
        "firstperson_righthand": disp(Ry(46) @ Rx(8) @ Rz(5) @ P1, 0.5, SAW_GRIP, (2.0, 1.5, -4.0)),
        "firstperson_lefthand": left(disp(Ry(-46) @ Rx(8) @ Rz(-5) @ P1, 0.5, SAW_GRIP, (-2.0, 1.5, -4.0))),
        "gui": disp(gui, 0.43, c, (0, 0, 0)),
        "ground": disp(np.eye(3), 0.28, c, (0, 2, 0)),
        "fixed": disp(Ry(180) @ Rz(32), 0.42, c, (0, 0, 0)),
        "head": disp(Ry(-90), 0.6, c, (0, 14, 0)),
    }


def can_display():
    c = np.array([8, 9, 8])
    return {
        "thirdperson_righthand": disp(P3, 0.5, CAN_GRIP, (0, -2.0, 1.2)),
        "thirdperson_lefthand": left(disp(P3, 0.5, CAN_GRIP, (0, -2.0, 1.2))),
        "firstperson_righthand": disp(Ry(-30) @ Rx(6), 0.5, CAN_GRIP, (-1.0, 7.0, -3.0)),
        "firstperson_lefthand": left(disp(Ry(30) @ Rx(6), 0.5, CAN_GRIP, (1.0, 7.0, -3.0))),
        "gui": disp(Ry(-30) @ Rx(0), 0.82, c, (0, 0, 0)),
        "ground": disp(np.eye(3), 0.4, c, (0, 2, 0)),
        "fixed": disp(Ry(180), 0.75, c, (0, 0, 0)),
        "head": disp(np.eye(3), 0.7, c, (0, 14, 0)),
    }


# ---------------------------------------------------------------- preview renderer (texel quads, painter's sort)

def rot_about(p, rot):
    if not rot:
        return p
    ang, ax, org = rot
    R = {"x": Rx, "y": Ry, "z": Rz}[ax](ang)
    o = np.array(org, float)
    return (p - o) @ R.T + o


def quads(boxes, tex, uv, xf):
    """Every texel of every face as (corners after xf, colour, normal)."""
    T = tex.shape[0]
    out = []
    for bi, bx in enumerate(boxes):
        for f in FACES:
            u0, v0, u1, v1 = [int(round(q * T / 16)) for q in uv[(bi, f)]]
            img = tex[v0:v1, u0:u1, :3]
            h, w = img.shape[:2]
            gu = np.linspace(0, 1, w + 1)
            gv = np.linspace(0, 1, h + 1)
            CU, CV = np.meshgrid(gu, gv)
            X, Y, Z = face_map(bx, f, CU, CV)
            P = np.stack([X, Y, Z], -1)
            P = rot_about(P.reshape(-1, 3), bx.rot).reshape(h + 1, w + 1, 3)
            P = xf(P.reshape(-1, 3)).reshape(h + 1, w + 1, 3)
            n = np.cross(P[0, 1] - P[0, 0], P[1, 0] - P[0, 0])
            n = -n / (np.linalg.norm(n) + 1e-9)  # u right, v down seen from outside -> outward is -(du x dv)
            for i in range(h):
                for j in range(w):
                    out.append((np.array([P[i, j], P[i, j + 1], P[i + 1, j + 1], P[i + 1, j]]), img[i, j], n))
    return out


def render(items, size, view, scale_px, center=(0, 0), persp=None, bg=(36, 38, 44)):
    """items: list of (quads). view: 3x3 world->camera rows (right, up, back). persp: focal (px) or None."""
    W, H = size
    S = 2
    im = Image.new("RGB", (W * S, H * S), bg)
    dr = ImageDraw.Draw(im)
    Lw = np.array([0.35, 1.0, 0.55]); Lw /= np.linalg.norm(Lw)
    polys = []
    for qs in items:
        for P, col, n in qs:
            C = P @ view.T
            nc = view @ n
            if persp:
                if np.any(C[:, 2] > -0.5):
                    continue
                ctr = C.mean(0)
                if nc @ (-ctr) <= 0:
                    continue
                sx = persp * C[:, 0] / -C[:, 2]
                sy = persp * C[:, 1] / -C[:, 2]
                depth = -np.linalg.norm(ctr)
            else:
                if nc[2] <= 1e-6:
                    continue
                sx = (C[:, 0] - center[0]) * scale_px
                sy = (C[:, 1] - center[1]) * scale_px
                depth = C[:, 2].mean()
            lit = 0.55 + 0.45 * max(0.0, float(n @ Lw)) if n is not None else 1
            c = tuple(int(min(255, v * lit)) for v in col)
            pts = [(W * S / 2 + x * S, H * S / 2 - y * S) for x, y in zip(sx, sy)]
            polys.append((depth, pts, c))
    polys.sort(key=lambda t: t[0])
    for _, pts, c in polys:
        dr.polygon(pts, fill=c, outline=c)
    return im.resize((W, H), Image.LANCZOS)


def look(e):
    e = np.array(e, float); e /= np.linalg.norm(e)
    r = np.cross(np.array([0, 1.0, 0]), e); r /= np.linalg.norm(r)
    u = np.cross(e, r)
    return np.stack([r, u, e])


def box_quads(a, b, col):
    bx = Box("stand", a, b, "black")
    out = []
    for f in FACES:
        X, Y, Z = face_map(bx, f, np.array([[0, 1], [0, 1]], float), np.array([[0, 0], [1, 1]], float))
        P = np.stack([X, Y, Z], -1)
        n = np.cross(P[0, 1] - P[0, 0], P[1, 0] - P[0, 0]); n = -n / np.linalg.norm(n)
        out.append((np.array([P[0, 0], P[0, 1], P[1, 1], P[1, 0]]), np.array(col), n))
    return out


def display_xf(d):
    M = Rx(d["rotation"][0]) @ Ry(d["rotation"][1]) @ Rz(d["rotation"][2])
    t = np.array(d["translation"]); s = d["scale"][0]
    return lambda P: (P - 8) @ (s * M).T + t


def sheet(saw, can):
    sb, stex, suv, sdisp = saw
    cb, ctex, cuv, cdisp = can
    ident = lambda P: P - np.array([11, 7.25, 8])
    q_saw = quads(sb, stex, suv, ident)
    panels = []
    panels.append(("chainsaw, front left", render([q_saw], (640, 340), look((1, 0.75, -1.15)), 13)))
    panels.append(("chainsaw, back right", render([q_saw], (640, 340), look((-1, 0.6, 1.1)), 13)))
    q_can = quads(cb, ctex, cuv, lambda P: P - np.array([8, 9, 8]))
    panels.append(("fuel can", render([q_can], (330, 340), look((0.7, 0.5, 1)), 15)))
    # First person: camera space px; the right hand's item origin sits at (0.56, -0.52, -0.72) blocks.
    base = np.array([0.56, -0.52, -0.72]) * 16
    fp = []
    for qs, dd in ((sb, sdisp), (cb, cdisp)):
        xf = display_xf(dd["firstperson_righthand"])
        fp.append(lambda P, xf=xf: xf(P) + base)
    foc = 300 / math.tan(math.radians(35))  # 70 degree vertical fov on a 600 px tall frame
    panels.append(("first person, chainsaw", render([quads(sb, stex, suv, fp[0])], (480, 270), np.eye(3), 1, persp=foc * 270 / 600, bg=(120, 160, 205))))
    panels.append(("first person, fuel can", render([quads(cb, ctex, cuv, fp[1])], (480, 270), np.eye(3), 1, persp=foc * 270 / 600, bg=(120, 160, 205))))
    # Third person: a stand-in player (px, x = right, y = up, z = back), right arm in the holding pose.
    def player():
        g = (150, 150, 156)
        q = box_quads((-4, 12, -2), (4, 24, 2), (110, 120, 170))
        q += box_quads((-4, 24, -4), (4, 32, 4), (200, 160, 130))
        q += box_quads((-4, 0, -2), (0, 12, 2), (60, 60, 110)) + box_quads((0, 0, -2), (4, 12, 2), (60, 60, 110))
        q += box_quads((-8, 12, -2), (-4, 24, 2), g)
        arm = box_quads((-1, -10, -2), (3, 2, 2), g)  # right arm in its own frame: R out, U up, F fwd(-z)
        return q, arm
    q_body, arm = player()
    piv = np.array([5.0, 22.0, 0.0])
    phi = math.radians(18)

    def arm_to_world(P):  # P in (R, F, U) about the shoulder pivot
        R_, F_, U_ = P[:, 0], P[:, 1], P[:, 2]
        F2 = F_ * math.cos(phi) - U_ * math.sin(phi)
        U2 = F_ * math.sin(phi) + U_ * math.cos(phi)
        return np.stack([R_ + piv[0], U2 + piv[1], -F2 + piv[2]], -1)

    def arm_box(P):  # arm boxes were made as (R, U, -F)
        return arm_to_world(np.stack([P[:, 0], -P[:, 2], P[:, 1]], -1))
    arm_q = [(arm_box(P), c, None) for P, c, n in arm]
    arm_q = [(P, c, (lambda P: -np.cross(P[1] - P[0], P[3] - P[0]) / np.linalg.norm(np.cross(P[1] - P[0], P[3] - P[0])))(P)) for P, c, n in arm_q]
    B = np.array([1.0, 2.0, -10.0])
    tps = []
    for qs, tex, uvv, dd in ((sb, stex, suv, sdisp), (cb, ctex, cuv, cdisp)):
        xf = display_xf(dd["thirdperson_righthand"])
        tps.append(quads(qs, tex, uvv, lambda P, xf=xf: arm_to_world(xf(P) + B)))
    v3 = look((1.0, 0.35, -0.9))
    for k, name in enumerate(("third person, chainsaw", "third person, fuel can")):
        im = render([q_body, arm_q, tps[k]], (330, 340), v3, 8.5, center=tuple((v3 @ np.array([3.0, 15.0, -4.0]))[:2]), bg=(120, 160, 205))
        panels.append((name, im))
    for name, (qs, tex, uvv, dd) in (("slot", (sb, stex, suv, sdisp)), ("slot", (cb, ctex, cuv, cdisp))):
        xf = display_xf(dd["gui"])
        im = render([quads(qs, tex, uvv, xf)], (128, 128), np.eye(3), 8, bg=(139, 139, 139))
        panels.append(("slot icon", im))
    # Lay out: row 1 two saw iso views + can; row 2 first person x2; row 3 third person x2 + slot icons.
    Wd = 1640
    canvas = Image.new("RGB", (Wd, 340 + 270 + 340 + 60), (24, 24, 28))
    d = ImageDraw.Draw(canvas)
    try:
        font = ImageFont.truetype("arial.ttf", 15)
    except OSError:
        font = ImageFont.load_default()
    spots = [(0, 0), (650, 0), (1300, 0), (0, 360), (490, 360), (980, 640), (1320, 640), (990, 360), (1130, 360)]
    for (name, im), (x, y) in zip(panels, spots):
        canvas.paste(im, (x, y + 20))
        d.text((x + 6, y + 2), name, fill=(230, 230, 230), font=font)
    texs = Image.fromarray(stex).convert("RGB").resize((stex.shape[1] * 2, stex.shape[0] * 2), Image.NEAREST)
    canvas.paste(texs.crop((0, 0, min(texs.width, 960), min(texs.height, 330))), (0, 650))
    d.text((6, 632), "chainsaw texture (x2)", fill=(230, 230, 230), font=font)
    os.makedirs(os.path.dirname(SHOT), exist_ok=True)
    canvas.save(SHOT)


def main():
    out = {}
    for id_, boxes, dispf in (("chainsaw", chainsaw(), saw_display), ("fuel_can", fuel_can(), can_display)):
        for bx in boxes:
            assert np.all(bx.a >= -16) and np.all(bx.b <= 32) and np.all(bx.b > bx.a), bx.name
            assert np.allclose((bx.b - bx.a) * D * 2, np.round((bx.b - bx.a) * D * 2)), bx.name
        tex, uv = build(boxes)
        Image.fromarray(tex, "RGBA").save(os.path.join(ASSETS, "textures", "item", id_ + ".png"))
        display = dispf()
        tid = "lanternring:item/" + id_
        els = [element_json(bx, bi, uv) for bi, bx in enumerate(boxes)]
        write_model(os.path.join(ASSETS, "models", "item", id_ + ".json"), tid, els, display)
        write_item(id_)
        if id_ == "chainsaw":
            write_model(os.path.join(ASSETS, "models", "item", "chainsaw_chain.json"), tid,
                        [e for e in els if e["name"].startswith("chain_")], display)
            write_model(os.path.join(ASSETS, "models", "item", "chainsaw_body.json"), tid,
                        [e for e in els if not e["name"].startswith("chain_")], display)
        lo = np.min([b.a for b in boxes], 0); hi = np.max([b.b for b in boxes], 0)
        print("%-9s %3d boxes  texture %dx%d  extent %s .. %s" % (id_, len(boxes), tex.shape[1], tex.shape[0], lo, hi))
        out[id_] = (boxes, tex, uv, display)
    sheet(out["chainsaw"], out["fuel_can"])
    print("sheet", SHOT)


if __name__ == "__main__":
    main()
