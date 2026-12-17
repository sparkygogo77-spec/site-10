"""🎯 GUNPLAY: J's new blocky textured models, made from boxes in code: the M16 (burst), the four special guns (lift, pup ray,
vacuum, rift cannon) and the four throwables (frag, smoke, flash, sticky). Each is packed straight into a .ktm with its pixel
texture (and glow texture) and its clips, the same layout tools/glb_to_ktm.py writes, so TexModel, GunModels and GunDraw
draw them like any of J's guns.

  python tools/gunplay_models.py            (writes ktm/<id>.ktm, textures/ktm/<id>.png and <id>_e.png)

Model space is metres, barrel along +x, up +y, as the other guns (the AN-94's trigger is at x 0.115, y 0).
Every face gets its own pixels (100 a metre, at least 2): shaded by which way it faces, a darker rim, a little grain, and a
pattern where a part asks for one (grip stipple, vents, rings, segments).
"""
import math
import os
import random
import struct
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "../src/main/resources/assets/lanternring")
PX = 100.0


# ---------------------------------------------------------------- pictures

def png(w, h, rows):
    raw = b"".join(b"\x00" + bytes(r) for r in rows)
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


def rgb(c):
    return (c >> 16) & 255, (c >> 8) & 255, c & 255


def shade(c, k):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c)


# ---------------------------------------------------------------- a model

class Box:
    def __init__(self, lo, hi, col, pat=None, glow=None, alpha=255):
        self.lo, self.hi, self.col, self.pat, self.glow, self.alpha = lo, hi, col, pat, glow, alpha


class Model:
    def __init__(self, name):
        self.name = name
        self.parts = {}  # pivot name -> (parent pivot, pivot point (absolute), [boxes])
        self.order = []
        self.clips = []

    def part(self, name, pivot, parent="g_root"):
        if name not in self.parts:
            self.parts[name] = [parent, pivot, []]
            self.order.append(name)
        return self

    def box(self, part, lo, hi, col, pat=None, glow=None, alpha=255):
        self.parts[part][2].append(Box(lo, hi, col, pat, glow, alpha))
        return self

    # absolute pivot of a part
    def at(self, name):
        return self.parts[name][1] if name in self.parts else (0, 0, 0)


FACES = [  # normal, axis of u, axis of v (sign), which corners
    ((1, 0, 0), 1.0), ((-1, 0, 0), 0.82), ((0, 1, 0), 1.12), ((0, -1, 0), 0.62), ((0, 0, 1), 0.92), ((0, 0, -1), 0.92)]


def face_quad(lo, hi, n):
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    if n == (1, 0, 0): q = [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)]; size = (z1 - z0, y1 - y0)
    elif n == (-1, 0, 0): q = [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)]; size = (z1 - z0, y1 - y0)
    elif n == (0, 1, 0): q = [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)]; size = (x1 - x0, z1 - z0)
    elif n == (0, -1, 0): q = [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)]; size = (x1 - x0, z1 - z0)
    elif n == (0, 0, 1): q = [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)]; size = (x1 - x0, y1 - y0)
    else: q = [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)]; size = (x1 - x0, y1 - y0)
    return q, size


def paint(rnd, w, h, col, pat, light, glow, alpha):
    base = rgb(col)
    out, emi = [], []
    for y in range(h):
        row, erow = [], []
        for x in range(w):
            k = light * (1 + (rnd.random() - 0.5) * 0.1)
            rim = x == 0 or y == 0 or x == w - 1 or y == h - 1
            if rim and w > 2 and h > 2: k *= 0.8
            if pat == "stipple" and (x + y) % 2 == 0: k *= 0.82
            if pat == "vent" and x % 3 == 1 and 0 < y < h - 1: k *= 0.45
            if pat == "rings" and x % 3 == 0: k *= 0.7
            if pat == "segments" and (x % 3 == 0 or y % 3 == 0): k *= 0.62
            if pat == "rivet" and x % 4 == 2 and y % 4 == 2: k *= 1.35
            if pat == "glass": k *= 1.0 + (0.25 if (x - y) % 5 == 0 else 0)
            c = shade(base, k)
            row.extend(c + (alpha,))
            if glow is not None:
                g = shade(rgb(glow), 0.85 + 0.3 * rnd.random() if not rim else 0.75)
                erow.extend(g + (255,))
            else:
                erow.extend((0, 0, 0, 0))
        out.append(row)
        emi.append(erow)
    return out, emi


def build(m):
    rnd = random.Random(hash(m.name) & 0xFFFF)
    # Node list: top, g_root, then each part's pivot and its mesh node; flash and casing as the other guns have them.
    names = ["top_" + m.name, "g_root"]
    parent = [-1, 0]
    rest = [[0, 0, 0, 0, 0, 0, 1, 1, 1, 1], [0, 0, 0, 0, 0, 0, 1, 1, 1, 1]]
    meshes = []
    mesh_of = [-1, -1]
    index = {"g_root": 1}
    if m.parts.get("g_root") and m.parts["g_root"][2]:
        names.append("root_mesh"); parent.append(1); mesh_of.append(0)
        rest.append([0, 0, 0, 0, 0, 0, 1, 1, 1, 1])
        meshes.append((m.parts["g_root"][2], (0, 0, 0)))
    for name in m.order:
        par, pv, boxes = m.parts[name]
        pp = m.at(par) if par != "g_root" else (0, 0, 0)
        names.append(name); parent.append(index[par]); mesh_of.append(-1)
        rest.append([pv[0] - pp[0], pv[1] - pp[1], pv[2] - pp[2], 0, 0, 0, 1, 1, 1, 1])
        index[name] = len(names) - 1
        if boxes:
            names.append(name[2:] + "_mesh" if name.startswith("g_") else name + "_mesh")
            parent.append(index[name])
            hide = name == "g_flash"
            rest.append([0, 0, 0, 0, 0, 0, 1, 0 if hide else 1, 0 if hide else 1, 0 if hide else 1])
            mesh_of.append(len(meshes))
            meshes.append((boxes, pv))
    # Pack every face into one picture.
    rects = []
    for mi, (boxes, pv) in enumerate(meshes):
        for bi, b in enumerate(boxes):
            for fi, (n, light) in enumerate(FACES):
                q, size = face_quad(b.lo, b.hi, n)
                w, h = max(2, int(round(size[0] * PX))), max(2, int(round(size[1] * PX)))
                rects.append([mi, bi, fi, w, h, 0, 0])
    W = 256
    x = y = row = 0
    for r in sorted(rects, key=lambda r: -r[4]):
        if x + r[3] > W: x, y, row = 0, y + row, 0
        r[5], r[6] = x, y
        x += r[3]; row = max(row, r[4])
    H = 16
    while H < y + row: H *= 2
    pic = [[0, 0, 0, 0] * W for _ in range(H)]
    pic = [list(r) for r in pic]
    glo = [[0, 0, 0, 0] * W for _ in range(H)]
    any_glow = False
    where = {}
    for r in rects:
        mi, bi, fi, w, h, px, py = r
        b = meshes[mi][0][bi]
        col, emi = paint(rnd, w, h, b.col, b.pat, FACES[fi][1], b.glow, b.alpha)
        any_glow |= b.glow is not None
        for j in range(h):
            pic[py + j][px * 4:(px + w) * 4] = col[j]
            glo[py + j][px * 4:(px + w) * 4] = emi[j]
        where[(mi, bi, fi)] = (px, py, w, h)
    out = bytearray(b"KTM1")
    out += struct.pack("<H", len(names))
    for i, nm in enumerate(names):
        e = nm.encode()
        out += struct.pack("<h10fHB", parent[i], *rest[i], mesh_of[i] + 1, len(e)) + e
    out += struct.pack("<H", len(meshes))
    for mi, (boxes, pv) in enumerate(meshes):
        P, U, N, T = [], [], [], []
        for bi, b in enumerate(boxes):
            lo = tuple(b.lo[k] - pv[k] for k in range(3)); hi = tuple(b.hi[k] - pv[k] for k in range(3))
            for fi, (n, _) in enumerate(FACES):
                q, _s = face_quad(lo, hi, n)
                px, py, w, h = where[(mi, bi, fi)]
                uv = [(px, py), (px + w, py), (px + w, py + h), (px, py + h)]
                base = len(P)
                for k in range(4):
                    P.append(q[k]); U.append((uv[k][0] / W, uv[k][1] / H)); N.append(n)
                T += [(base, base + 1, base + 2), (base, base + 2, base + 3)]
        lo = [min(p[k] for p in P) for k in range(3)]
        st = [max((max(p[k] for p in P) - lo[k]) / 65535.0, 1e-12) for k in range(3)]
        out += struct.pack("<6f2I", *lo, *st, len(P), len(T))
        for p in P: out += struct.pack("<3H", *[max(0, min(65535, int(round((p[k] - lo[k]) / st[k])))) for k in range(3)])
        for u in U: out += struct.pack("<2f", *u)
        for n in N: out += struct.pack("<3b", *[v * 127 for v in n])
        for t in T: out += struct.pack("<3H", *t)
    out += struct.pack("<H", len(m.clips))
    for cname, dur, chans in m.clips:
        body = b""
        n = 0
        for node, path, keys in chans:
            if node not in index: continue
            i = index[node]
            t = [k[0] for k in keys]
            vals = []
            for k in keys:
                v = k[1]
                if path == 0:  # offsets from rest
                    v = [rest[i][0] + v[0], rest[i][1] + v[1], rest[i][2] + v[2]]
                vals += list(v)
            body += struct.pack("<HBH", i, path, len(t)) + struct.pack("<%df" % len(t), *t) + struct.pack("<%df" % len(vals), *vals)
            n += 1
        e = cname.encode()
        out += struct.pack("<B", len(e)) + e + struct.pack("<fH", dur, n) + body
    os.makedirs(os.path.join(ROOT, "ktm"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "textures/ktm"), exist_ok=True)
    open(os.path.join(ROOT, "ktm", m.name + ".ktm"), "wb").write(out)
    open(os.path.join(ROOT, "textures/ktm", m.name + ".png"), "wb").write(png(W, H, pic))
    ep = os.path.join(ROOT, "textures/ktm", m.name + "_e.png")
    if any_glow: open(ep, "wb").write(png(W, H, glo))
    elif os.path.exists(ep): os.remove(ep)
    print(f"{m.name}: {sum(len(b[0]) for b in meshes)} boxes, {len(names)} nodes, {W}x{H} px, {len(out)//1024} KB, clips {[c[0] for c in m.clips]}")


# ---------------------------------------------------------------- moves

def q(axis, deg):
    a = math.radians(deg) / 2
    s = math.sin(a)
    return [axis[0] * s, axis[1] * s, axis[2] * s, math.cos(a)]


Z, X = (0, 0, 1), (1, 0, 0)
I = [0, 0, 0, 1]


def gun_clips(m, kick=6, bolt=0.05, long_reload=2.4, mag_drop=0.16, inspect_roll=55, spin=None):
    """The clips every gun has (GunAnim.CLIPS plus g_burst): kick and bolt on a shot, the magazine out and in, a look-over."""
    o = [0, 0, 0]
    fire = [
        ("g_root", 0, [(0, o), (0.033, [-0.012, 0.004, 0]), (0.1, [-0.006, 0.002, 0]), (0.25, o)]),
        ("g_root", 1, [(0, I), (0.033, q(Z, kick)), (0.12, q(Z, kick * 0.35)), (0.3, I)]),
        ("g_slide", 0, [(0, o), (0.033, [-bolt, 0, 0]), (0.08, [-bolt, 0, 0]), (0.14, o)]),
        ("g_trigger", 1, [(0, I), (0.02, q(Z, -18)), (0.2, I)]),
        ("g_casing", 0, [(0, o), (0.04, [0.0, 0.01, 0.01]), (0.2, [-0.02, 0.09, 0.14]), (0.4, [-0.05, -0.05, 0.3])]),
        ("g_casing", 1, [(0, I), (0.2, q((0.3, 0.6, 0.7), 260)), (0.4, q((0.3, 0.6, 0.7), 520))]),
        ("g_casing", 2, [(0, [1, 1, 1]), (0.38, [1, 1, 1]), (0.4, [0.01, 0.01, 0.01])]),
    ]
    if spin:
        fire.append((spin, 1, [(0, I), (0.12, q(X, 120)), (0.3, q(X, 240)), (0.53, q(X, 359))]))
    last = [c for c in fire if c[0] != "g_slide"] + [("g_slide", 0, [(0, o), (0.033, [-bolt, 0, 0]), (0.53, [-bolt, 0, 0])])]
    hide_case = ("g_casing", 2, [(0, [0.01] * 3), (0.07, [0.01] * 3)])
    idle = [("g_root", 1, [(0, I), (1.0, q(Z, 0.4)), (2.0, I)]), ("g_casing", 2, [(0, [0.01] * 3), (2.0, [0.01] * 3)])]
    if spin:
        idle.append((spin, 1, [(0, I), (0.66, q(X, 120)), (1.33, q(X, 240)), (2.0, q(X, 359))]))
    r = long_reload
    mag = ("g_mag", 0, [(0, o), (0.25 * r, o), (0.33 * r, [0, -mag_drop, 0]), (0.36 * r, [0, -0.6, 0]), (0.55 * r, [0, -0.6, 0]), (0.62 * r, [0, -mag_drop, 0]), (0.75 * r, [0, 0.004, 0]), (0.8 * r, o)])
    tilt = ("g_root", 1, [(0, I), (0.15 * r, q((1, 0, 0.3), 22)), (0.8 * r, q((1, 0, 0.3), 22)), (r, I)])
    reload = [mag, tilt, hide_case]
    re = r * 1.25
    reload_e = [("g_mag", 0, [(k[0] * 1.0, k[1]) for k in mag[2]]), ("g_root", 1, [(0, I), (0.15 * re, q((1, 0, 0.3), 22)), (0.8 * re, q((1, 0, 0.3), 22)), (re, I)]),
                ("g_slide", 0, [(0, [-bolt, 0, 0]), (0.82 * re, [-bolt, 0, 0]), (0.85 * re, [-bolt * 1.3, 0, 0]), (0.88 * re, o), (re, o)]), hide_case]
    dry = [("g_trigger", 1, [(0, I), (0.05, q(Z, -18)), (0.33, I)]), ("g_root", 1, [(0, I), (0.08, q(Z, 1.5)), (0.33, I)]), hide_case]
    look = [("g_root", 1, [(0, I), (0.5, q(X, inspect_roll)), (1.5, q(X, inspect_roll)), (2.1, q((0.2, 1, 0), 40)), (2.7, q((0.2, 1, 0), 40)), (3.2, I)]), hide_case]
    m.clips = [("g_idle", 2.0, idle), ("g_fire", 0.533, fire), ("g_burst", 0.533, fire), ("g_fire_last", 0.533, last), ("g_empty", 0.067, [("g_slide", 0, [(0, [-bolt, 0, 0]), (0.067, [-bolt, 0, 0])]), hide_case]),
               ("g_dry", 0.333, dry), ("g_reload", r, reload), ("g_reload_empty", re, reload_e), ("g_inspect", 3.2, look)]


def common(m, trigger=(0.115, 0.0), flash_x=0.8, flash_y=0.04, case=(0.17, 0.06)):
    m.part("g_trigger", (trigger[0], trigger[1] + 0.0, 0)).box("g_trigger", (trigger[0] - 0.004, trigger[1] - 0.03, -0.004), (trigger[0] + 0.004, trigger[1], 0.004), 0x1E1F21)
    m.part("g_flash", (flash_x, flash_y, 0)).box("g_flash", (flash_x - 0.006, flash_y - 0.006, -0.006), (flash_x + 0.006, flash_y + 0.006, 0.006), 0xFFD27A, glow=0xFFD27A)
    m.part("g_casing", (case[0], case[1], 0)).box("g_casing", (case[0] - 0.012, case[1] - 0.004, -0.004), (case[0] + 0.012, case[1] + 0.004, 0.004), 0xC99A3A)


# ---------------------------------------------------------------- the guns

BLACK, POLY, STEEL, DARK = 0x232427, 0x2D2E31, 0x3B3D40, 0x18191B


M16_EYE = 0.114  # 🔭 GUNREFINE4: the line of sight, the peep's hole and the post's tip (gun_parts.json irons.m16 must match)


def m16_irons(m, r):
    """🔭 GUNREFINE4 (J, 17 Dec: "give me this iron sight ... THE IRON SIGHT ON THE RIGHT for the m16"): the real M16A2 sights.
    The carry handle with the rear sight at its back: a flip plate with a hole you look through (a frame of four boxes round an
    empty middle, so the post shows through it), the other aperture folded flat behind it, the protective ears either side,
    the elevation drum under it and the windage knob on the right. Up front the A-frame on the barrel with its post between two
    ears. The hole's middle and the post's tip are both at M16_EYE, so aiming puts the post in the middle of the peep."""
    e, h = M16_EYE, 0.0062   # eye line, half the hole: the large aperture, made big enough to read at the game's eye distance (5 px at real size)
    m.box(r, (0.0, 0.075, -0.012), (0.20, 0.079, 0.012), BLACK)                # top of the upper
    # carry handle: rear sight housing, front leg, the bar between (below the eye line, with its slot)
    m.box(r, (0.012, 0.079, -0.0145), (0.064, 0.098, 0.0145), BLACK, "rivet")
    m.box(r, (0.064, 0.098, -0.008), (0.19, 0.106, 0.008), BLACK)
    m.box(r, (0.075, 0.1, -0.0085), (0.17, 0.103, 0.0085), DARK)                # the slot on its top
    m.box(r, (0.165, 0.079, -0.009), (0.20, 0.098, 0.009), BLACK)
    m.box(r, (0.19, 0.079, -0.007), (0.205, 0.092, 0.007), BLACK)
    m.box(r, (0.1, 0.079, 0.006), (0.13, 0.098, 0.008), DARK)                  # the handle's window (seen from the side)
    m.box(r, (0.1, 0.079, -0.008), (0.13, 0.098, -0.006), DARK)
    # elevation drum (knurled, past both sides) and the windage knob on the right
    m.box(r, (0.024, 0.093, -0.018), (0.054, 0.1, 0.018), STEEL, "rings")
    m.box(r, (0.031, 0.104, 0.0145), (0.047, 0.12, 0.022), STEEL, "rings")
    m.box(r, (0.036, 0.109, 0.022), (0.042, 0.115, 0.025), DARK)
    # the ears either side of the aperture, standing over it
    for s in (1, -1):
        m.box(r, (0.02, 0.1, min(s * 0.0105, s * 0.0145)), (0.058, 0.133, max(s * 0.0105, s * 0.0145)), BLACK)
    # the flip aperture: a plate with a hole through it; the other aperture lies folded behind
    a0, a1 = 0.035, 0.04
    m.box(r, (a0, 0.1, -0.0105), (a1, e - h, 0.0105), STEEL)
    m.box(r, (a0, e + h, -0.0105), (a1, 0.129, 0.0105), STEEL)
    m.box(r, (a0, e - h, -0.0105), (a1, e + h, -h), STEEL)
    m.box(r, (a0, e - h, h), (a1, e + h, 0.0105), STEEL)
    m.box(r, (0.022, 0.1, -0.009), (0.035, 0.103, 0.009), STEEL)
    # front sight: the ring on the barrel, the A-frame narrowing up, the ears and the post with its tip on the eye line
    m.box(r, (0.584, 0.024, -0.012), (0.616, 0.058, 0.012), BLACK)
    m.box(r, (0.586, 0.058, -0.009), (0.614, 0.074, 0.009), BLACK)
    m.box(r, (0.589, 0.074, -0.0075), (0.611, 0.088, 0.0075), BLACK)
    m.box(r, (0.592, 0.088, -0.006), (0.608, 0.098, 0.006), BLACK)
    for s in (1, -1):
        m.box(r, (0.593, 0.098, min(s * 0.0045, s * 0.0075)), (0.607, e + 0.01, max(s * 0.0045, s * 0.0075)), BLACK)
    m.box(r, (0.598, 0.098, -0.0018), (0.602, e, 0.0018), STEEL)
    m.box(r, (0.59, 0.012, -0.004), (0.606, 0.024, 0.004), BLACK)               # bayonet lug


def m16():
    m = Model("gun_m16")
    m.parts["g_root"] = ["", (0, 0, 0), []]
    r = "g_root"
    # stock, buffer tube, receiver, flat top rail, handguard, barrel, front sight, flash hider, grip, guard
    m.box(r, (-0.30, -0.035, -0.02), (-0.04, 0.055, 0.02), POLY, "stipple")
    m.box(r, (-0.30, -0.06, -0.022), (-0.26, 0.06, 0.022), POLY)
    m.box(r, (-0.04, 0.02, -0.014), (0.0, 0.05, 0.014), BLACK)
    m.box(r, (0.0, -0.005, -0.022), (0.30, 0.075, 0.022), BLACK, "rivet")
    m16_irons(m, r)
    m.box(r, (0.30, 0.0, -0.027), (0.578, 0.075, 0.027), POLY, "vent")
    m.box(r, (0.29, -0.005, -0.03), (0.31, 0.08, 0.03), STEEL)
    m.box(r, (0.576, 0.01, -0.02), (0.584, 0.066, 0.02), STEEL)  # handguard cap
    m.box(r, (0.584, 0.032, -0.009), (0.80, 0.05, 0.009), STEEL)
    m.box(r, (0.08, -0.10, -0.016), (0.125, -0.005, 0.016), POLY, "stipple")
    m.box(r, (0.095, -0.045, -0.008), (0.17, -0.038, 0.008), BLACK)
    m.box(r, (0.235, -0.03, -0.023), (0.25, 0.0, 0.023), STEEL)  # mag well lip
    m.part("g_barrel", (0.62, 0.04, 0)).box("g_barrel", (0.765, 0.03, -0.012), (0.82, 0.052, 0.012), DARK, "vent")
    m.part("g_slide", (0.06, 0.06, 0)).box("g_slide", (-0.02, 0.06, -0.025), (0.06, 0.07, 0.025), STEEL)
    m.box("g_slide", (0.12, 0.03, 0.022), (0.2, 0.06, 0.026), DARK)  # ejection port cover
    m.part("g_mag", (0.215, -0.01, 0))
    m.box("g_mag", (0.185, -0.11, -0.014), (0.245, 0.0, 0.014), STEEL, "segments")
    m.box("g_mag", (0.195, -0.17, -0.014), (0.26, -0.11, 0.014), STEEL, "segments")
    m.box("g_mag", (0.192, -0.18, -0.016), (0.262, -0.168, 0.016), DARK)
    m.part("g_magrel", (0.165, 0.0, 0)).box("g_magrel", (0.16, -0.02, 0.022), (0.17, 0.0, 0.027), DARK)
    m.part("g_hammer", (0.118, 0.03, 0)).box("g_hammer", (0.11, 0.025, 0.022), (0.126, 0.045, 0.026), STEEL)  # selector
    common(m, flash_x=0.83, flash_y=0.041, case=(0.16, 0.05))
    gun_clips(m, kick=3, bolt=0.07, long_reload=2.5)
    return m


def lift():
    """Antigravity: a white body, three cyan coils round the barrel, a balloon tank on top that glows."""
    m = Model("gun_lift")
    m.parts["g_root"] = ["", (0, 0, 0), []]
    r = "g_root"
    W, TEAL, GLOW, LILAC = 0xD8DCE0, 0x2A7F86, 0x6FF2FF, 0xB79CFF
    m.box(r, (0.0, 0.0, -0.025), (0.2, 0.07, 0.025), W, "rivet")
    m.box(r, (0.02, 0.07, -0.018), (0.18, 0.08, 0.018), TEAL)
    m.box(r, (0.06, -0.11, -0.02), (0.12, 0.0, 0.02), TEAL, "stipple")
    m.box(r, (0.085, -0.045, -0.008), (0.15, -0.038, 0.008), TEAL)
    m.box(r, (0.2, 0.025, -0.012), (0.36, 0.05, 0.012), 0x9AA3AA)
    m.part("g_coils", (0.28, 0.0375, 0))
    for i, x in enumerate((0.23, 0.28, 0.33)):
        s = 0.03 + i * 0.006
        m.box("g_coils", (x - 0.008, 0.0375 - s, -s), (x + 0.008, 0.0375 + s, s), 0x30595E, "rings", glow=GLOW)
    m.part("g_slide", (0.1, 0.1, 0))
    m.box("g_slide", (0.06, 0.08, -0.016), (0.14, 0.1, 0.016), 0x9AA3AA)
    m.box("g_slide", (0.07, 0.1, -0.03), (0.13, 0.16, 0.03), LILAC, "glass", glow=LILAC, alpha=230)
    m.box("g_slide", (0.08, 0.16, -0.02), (0.12, 0.175, 0.02), LILAC, glow=LILAC)
    m.box("g_slide", (0.097, 0.175, -0.003), (0.103, 0.2, 0.003), 0xEEEEEE)  # string
    m.part("g_mag", (0.09, -0.01, 0)).box("g_mag", (0.065, -0.1, -0.022), (0.115, -0.01, 0.022), 0x30595E, glow=GLOW)
    common(m, flash_x=0.37, flash_y=0.0375, case=(0.15, 0.05))
    gun_clips(m, kick=4, bolt=0.0, long_reload=1.8, spin="g_coils")
    return m


def puppy():
    """Shrink ray: an orange body, a stepped pink dish that glows, a little paw on the side."""
    m = Model("gun_pupray")
    m.parts["g_root"] = ["", (0, 0, 0), []]
    r = "g_root"
    OR, CREAM, PINK = 0xE07A2E, 0xF3E2C4, 0xFF5FC8
    m.box(r, (0.0, 0.0, -0.026), (0.21, 0.075, 0.026), OR, "rivet")
    m.box(r, (0.02, 0.075, -0.012), (0.17, 0.09, 0.012), CREAM)
    m.box(r, (0.06, -0.11, -0.021), (0.12, 0.0, 0.021), CREAM, "stipple")
    m.box(r, (0.085, -0.045, -0.008), (0.15, -0.038, 0.008), OR)
    m.box(r, (0.21, 0.02, -0.014), (0.27, 0.055, 0.014), 0x8E8A84)
    m.box(r, (0.1, 0.03, 0.026), (0.13, 0.06, 0.03), PINK, glow=PINK)  # paw pad
    for dy, dx in ((0.012, -0.006), (0.012, 0.006)):
        m.box(r, (0.115 + dx - 0.004, 0.06 + dy - 0.004, 0.026), (0.115 + dx + 0.004, 0.06 + dy + 0.004, 0.03), PINK, glow=PINK)
    m.part("g_dish", (0.3, 0.0375, 0))
    for i, (x, s) in enumerate(((0.27, 0.025), (0.285, 0.035), (0.3, 0.045), (0.312, 0.052))):
        m.box("g_dish", (x, 0.0375 - s, -s), (x + 0.012, 0.0375 + s, s), 0x6B6866 if i % 2 else 0x8E8A84, "rings", glow=PINK if i == 3 else None)
    m.box("g_dish", (0.324, 0.0275, -0.01), (0.34, 0.0475, 0.01), PINK, glow=PINK)
    m.part("g_slide", (0.1, 0.09, 0)).box("g_slide", (0.03, 0.09, -0.008), (0.06, 0.12, 0.008), PINK, glow=PINK)
    m.part("g_mag", (0.09, -0.01, 0)).box("g_mag", (0.068, -0.095, -0.02), (0.112, -0.01, 0.02), PINK, "segments", glow=0x9B2C78)
    common(m, flash_x=0.345, flash_y=0.0375, case=(0.15, 0.05))
    gun_clips(m, kick=3, bolt=0.0, long_reload=1.6, spin="g_dish")
    return m


def vacuum():
    """Vacuum: a wide square intake that steps down to a body, a glass canister on top, a hose to the back."""
    m = Model("gun_vacuum")
    m.parts["g_root"] = ["", (0, 0, 0), []]
    r = "g_root"
    YEL, GREY, GLASS, GREEN = 0xD9B62B, 0x4A4D52, 0x9FE8C8, 0x46FF8A
    m.box(r, (-0.18, -0.02, -0.03), (0.0, 0.06, 0.03), GREY, "stipple")
    m.box(r, (0.0, -0.01, -0.035), (0.34, 0.08, 0.035), YEL, "rivet")
    m.box(r, (0.08, -0.11, -0.02), (0.13, -0.01, 0.02), GREY, "stipple")
    m.box(r, (0.095, -0.05, -0.008), (0.17, -0.043, 0.008), GREY)
    m.box(r, (0.22, -0.09, -0.02), (0.27, -0.01, 0.02), GREY, "stipple")  # front handle
    m.part("g_intake", (0.4, 0.035, 0))
    for i, (x, s) in enumerate(((0.34, 0.05), (0.37, 0.065), (0.4, 0.08), (0.43, 0.092))):
        m.box("g_intake", (x, 0.035 - s, -s), (x + 0.03, 0.035 + s, s), YEL if i % 2 == 0 else 0x3A3C40, "vent" if i == 3 else None)
    m.box("g_intake", (0.455, 0.035 - 0.07, -0.07), (0.462, 0.035 + 0.07, 0.07), 0x101012, "segments", glow=0x1E7A44)
    m.part("g_slide", (0.17, 0.1, 0))
    m.box("g_slide", (0.06, 0.08, -0.04), (0.3, 0.15, 0.04), GLASS, "glass", alpha=200)
    m.box("g_slide", (0.07, 0.085, -0.032), (0.29, 0.1, 0.032), GREEN, "segments", glow=GREEN)
    m.box("g_slide", (0.05, 0.15, -0.042), (0.31, 0.16, 0.042), GREY)
    m.box(r, (-0.1, 0.06, -0.01), (0.06, 0.08, 0.01), 0x2B2C2F, "rings")  # hose
    m.part("g_mag", (0.1, -0.01, 0)).box("g_mag", (0.08, -0.06, 0.035), (0.13, 0.0, 0.05), GREEN, glow=GREEN)
    common(m, flash_x=0.47, flash_y=0.035, case=(0.15, 0.06))
    gun_clips(m, kick=2, bolt=0.0, long_reload=2.0, spin="g_intake")
    return m


def rift():
    """Rift cannon: a heavy black body, violet seams, a cage at the front with a dark core held in it."""
    m = Model("gun_rift")
    m.parts["g_root"] = ["", (0, 0, 0), []]
    r = "g_root"
    BK, VI, CORE = 0x17161C, 0xA54BFF, 0x2A0A40
    m.box(r, (-0.12, -0.02, -0.032), (0.3, 0.09, 0.032), BK, "rivet")
    m.box(r, (-0.12, 0.03, 0.032), (0.3, 0.04, 0.034), VI, glow=VI)
    m.box(r, (-0.12, 0.03, -0.034), (0.3, 0.04, -0.032), VI, glow=VI)
    m.box(r, (0.07, -0.12, -0.022), (0.13, -0.02, 0.022), 0x26242C, "stipple")
    m.box(r, (0.09, -0.06, -0.008), (0.16, -0.052, 0.008), BK)
    m.box(r, (0.0, 0.09, -0.015), (0.22, 0.105, 0.015), 0x26242C, "rings")
    for z in (-0.045, 0.045):
        for y in (-0.03, 0.1):
            m.box(r, (0.3, y - 0.006, z - 0.006), (0.46, y + 0.006, z + 0.006), 0x3A3542)
    m.part("g_core", (0.38, 0.035, 0))
    m.box("g_core", (0.35, 0.005, -0.03), (0.41, 0.065, 0.03), CORE, "segments", glow=VI)
    m.box("g_core", (0.365, 0.02, -0.015), (0.395, 0.05, 0.015), 0x05000A, glow=0xE7C6FF)
    m.part("g_slide", (0.1, 0.1, 0)).box("g_slide", (-0.05, 0.105, -0.01), (0.02, 0.12, 0.01), VI, glow=VI)
    m.part("g_mag", (0.15, -0.01, 0)).box("g_mag", (0.15, -0.09, -0.025), (0.22, -0.02, 0.025), 0x3A3542, "segments", glow=0x6B2AA8)
    common(m, flash_x=0.47, flash_y=0.035, case=(0.15, 0.06))
    gun_clips(m, kick=9, bolt=0.0, long_reload=2.6, spin="g_core")
    return m


# ---------------------------------------------------------------- throwables (centred on 0, about 0.1 m)

def nade(name, body):
    m = Model(name)
    m.parts["g_root"] = ["", (0, 0, 0), []]
    body(m, "g_root")
    m.clips = [("g_idle", 1.0, [])]
    return m


def frag(m, r):
    OL, DK = 0x4B5A2A, 0x323D1A
    m.box(r, (-0.04, -0.05, -0.04), (0.04, 0.04, 0.04), OL, "segments")
    m.box(r, (-0.045, -0.035, -0.03), (0.045, 0.025, 0.03), OL, "segments")
    m.box(r, (-0.03, -0.035, -0.045), (0.03, 0.025, 0.045), OL, "segments")
    m.box(r, (-0.018, 0.04, -0.018), (0.018, 0.06, 0.018), 0x6E6E6A)
    m.box(r, (0.018, -0.02, -0.008), (0.03, 0.058, 0.008), 0x8A8A84)  # spoon
    m.box(r, (-0.03, 0.05, -0.003), (-0.018, 0.075, 0.003), 0xB8B8B0)  # pin ring
    m.box(r, (-0.04, 0.06, -0.003), (-0.03, 0.075, 0.003), 0xB8B8B0)


def smoke(m, r):
    m.box(r, (-0.032, -0.06, -0.032), (0.032, 0.05, 0.032), 0x7C8086, "rivet")
    m.box(r, (-0.034, 0.0, -0.034), (0.034, 0.02, 0.034), 0x4FB06A)
    m.box(r, (-0.016, 0.05, -0.016), (0.016, 0.068, 0.016), 0x5E6064)
    m.box(r, (0.016, -0.02, -0.008), (0.028, 0.064, 0.008), 0x8A8A84)


def flash(m, r):
    m.box(r, (-0.03, -0.06, -0.03), (0.03, 0.05, 0.03), 0x2B2C2E, "vent")
    m.box(r, (-0.032, -0.064, -0.032), (0.032, -0.05, 0.032), 0x48494C)
    m.box(r, (-0.032, 0.036, -0.032), (0.032, 0.05, 0.032), 0x48494C)
    m.box(r, (-0.016, 0.05, -0.016), (0.016, 0.066, 0.016), 0x6E6E6A)
    m.box(r, (0.016, -0.02, -0.008), (0.028, 0.062, 0.008), 0x8A8A84)
    m.box(r, (-0.031, -0.01, -0.031), (0.031, 0.0, 0.031), 0xE8E2A0, glow=0x7E7A40)


def sticky(m, r):
    m.box(r, (-0.04, -0.03, -0.04), (0.04, 0.03, 0.04), 0x2F6F6A, "stipple")
    m.box(r, (-0.03, -0.04, -0.03), (0.03, 0.04, 0.03), 0x2F6F6A, "stipple")
    m.box(r, (-0.012, 0.04, -0.012), (0.012, 0.052, 0.012), 0x1C1C1E)
    m.box(r, (-0.006, 0.052, -0.006), (0.006, 0.062, 0.006), 0xFF3030, glow=0xFF3030)
    for x, z in ((-0.045, 0.0), (0.045, 0.01), (0.0, -0.045), (0.01, 0.045)):
        m.box(r, (x - 0.008, -0.045, z - 0.008), (x + 0.008, -0.02, z + 0.008), 0x7FE04A, "glass", glow=0x2E6A18)


def main():
    for m in (m16(), lift(), puppy(), vacuum(), rift(), nade("nade_frag", frag), nade("nade_smoke", smoke), nade("nade_flash", flash), nade("nade_sticky", sticky)):
        build(m)


main()
