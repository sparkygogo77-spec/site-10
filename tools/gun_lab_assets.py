"""🧪 GUNLAB: what the B lab adds to the guns, in blocks and pixels.

  python tools/gun_lab_assets.py              everything, into src/main/resources/assets/lanternring
  python tools/gun_lab_assets.py --list       only says what it would write
  python tools/gun_lab_assets.py --no-versions  skips packing the Builder versions (slow)

1. The magnum revolver (J, note 88): two versions, a six-inch blued one with walnut grips (gun_magnum) and a snub stainless
   one with rubber grips (gun_magnum_snub). Its own clips: fire (hammer falls, the cylinder turns a sixth), dry, the
   cylinder swinging out to reload and back, an inspect with a spin.
2. Five barrels that go on the end of any gun (part_barrel_*): threaded, long, ported, heavy fluted, match. Their zero is
   where they meet the gun's own barrel; they run along +x.
3. Every gun version J has rated in the Builder (creatures/gundepth: the refine rounds and the twenty silver 1911s) packed as
   gv_*.ktm with glb_to_ktm.py, its texture cut to a palette so the jar stays small. gun_looks.json lists them.
"""
import io
import json
import math
import os
import struct
import subprocess
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from gun_parts import BLACK, BRASS, OUT, PX, RED, RUBBER, SILVER, STEEL, WOOD, Build, Ktm, pack  # noqa: E402

CREATURES = os.path.join(HERE, "..", "..", "creatures")
BLUE, BLUE_HI, GLOW_GREEN, FLASH, WALNUT, STAINLESS = (30, 34, 48), (52, 58, 78), (80, 255, 120), (255, 214, 120), (104, 58, 30), (170, 174, 178)


# ---------------------------------------------------------------- many parts on one texture

class Model(Build):
    """Boxes tagged by the bone they ride on; one texture for all, a mesh per bone."""

    def __init__(s, seed):
        super().__init__(seed)
        s.tags, s.cur, s.lit = [], "root", []

    def on(s, tag):
        s.cur = tag
        return s

    def box(s, x0, x1, y0, y1, z0, z1, col, turn=0, at=(0, 0), look="plain", lit=False):
        Build.box(s, x0, x1, y0, y1, z0, z1, col, turn=turn, at=at, look=look)
        s.tags.append(s.cur)
        s.lit.append(lit)
        return s

    def pair(s, x0, x1, y0, y1, z0, z1, col, **k):
        s.box(x0, x1, y0, y1, z0, z1, col, **k)
        return s.box(x0, x1, y0, y1, -z1, -z0, col, **k)

    def meshes(s):
        """{tag: (pos, uv, nor, idx)} in model space, the colour picture and the glow picture."""
        faces, tiles = [], []
        for (box, col, turn, at, look), tag, lit in zip(s.b, s.tags, s.lit):
            lo, hi = box
            c, sn = math.cos(turn), math.sin(turn)
            for ax in range(3):
                u, v = [(2, 1), (0, 2), (0, 1)][ax]
                for sign in (-1, 1):
                    q = np.zeros((4, 3))
                    q[:, ax] = hi[ax] if sign > 0 else lo[ax]
                    q[:, u] = [lo[u], hi[u], hi[u], lo[u]]
                    q[:, v] = [hi[v], hi[v], lo[v], lo[v]]
                    n = np.zeros(3)
                    n[ax] = sign
                    tri = [(0, 1, 2), (0, 2, 3)]
                    if np.dot(np.cross(q[1] - q[0], q[2] - q[0]), n) < 0:
                        tri = [(0, 2, 1), (0, 3, 2)]
                    w, h = (max(1, int(round((hi[a] - lo[a]) / PX))) for a in (u, v))
                    tiles.append((s.face(w, h, np.array(col, float) * (1.1 if ax == 1 and sign > 0 else 0.82 if ax == 1 else 1), ax == 1, look), lit))
                    r = np.array([[c, -sn], [sn, c]])
                    q[:, :2] = (q[:, :2] - at) @ r.T + at
                    n[:2] = r @ n[:2]
                    faces.append((tag, q, np.repeat(np.round(n * 127)[None], 4, 0), tri))
        size = 64
        while True:
            spots = pack([(t.shape[1], t.shape[0]) for t, _ in tiles], size)
            if spots:
                break
            size *= 2
        im, glow, U = np.zeros((size, size, 4), np.uint8), np.zeros((size, size, 4), np.uint8), []
        for (t, lit), (x, y) in zip(tiles, spots):
            h, w = t.shape[:2]
            im[y - 1:y + h + 1, x - 1:x + w + 1, :3] = np.pad(t, ((1, 1), (1, 1), (0, 0)), "edge")
            im[y - 1:y + h + 1, x - 1:x + w + 1, 3] = 255
            if lit:
                glow[y - 1:y + h + 1, x - 1:x + w + 1, :3] = np.pad(t, ((1, 1), (1, 1), (0, 0)), "edge")
                glow[y - 1:y + h + 1, x - 1:x + w + 1, 3] = 255
            U.append(np.array([[x, y], [x + w, y], [x + w, y + h], [x, y + h]]) / size)
        out = {}
        for (tag, q, n, tri), uv in zip(faces, U):
            P, UV, N, T = out.setdefault(tag, ([], [], [], []))
            base = len(P) * 4
            T += [tuple(a + base for a in t) for t in tri]
            P.append(q), UV.append(uv), N.append(n)
        meshes = {tag: (np.concatenate(P), np.concatenate(UV), np.concatenate(N), np.array(T)) for tag, (P, UV, N, T) in out.items()}
        return meshes, png(im), png(glow) if glow[..., 3].any() else None


def png(a):
    b = io.BytesIO()
    Image.fromarray(a).save(b, "PNG", optimize=True)
    return b.getvalue()


# ---------------------------------------------------------------- clips

def quat_x(deg):
    a = math.radians(deg) / 2
    return (math.sin(a), 0.0, 0.0, math.cos(a))


def quat_z(deg):
    a = math.radians(deg) / 2
    return (0.0, 0.0, math.sin(a), math.cos(a))


def clips_bytes(clips, index):
    """clips: [(name, seconds, {bone: {"t": [(time, (x,y,z))], "r": [(time, quat)], "s": [...]}})]."""
    out = bytearray(struct.pack("<H", len(clips)))
    for name, secs, bones in clips:
        chans = []
        for bone, paths in bones.items():
            for key, path in (("t", 0), ("r", 1), ("s", 2)):
                if key in paths:
                    chans.append((index[bone], path, paths[key]))
        out += struct.pack("<B", len(name)) + name.encode() + struct.pack("<fH", secs, len(chans))
        for node, path, keys in chans:
            out += struct.pack("<HBH", node, path, len(keys))
            out += struct.pack("<%df" % len(keys), *[t for t, _ in keys])
            for _, v in keys:
                out += struct.pack("<%df" % len(v), *v)
    return bytes(out)


# ---------------------------------------------------------------- 1. the magnum

# Pivots in metres, model space (barrel along +x, up +y), the same frame as J's other pistols (grip near x 0.03).
PIVOTS = {"root": (0.03, 0.06, 0), "barrel": (0.07, 0.122, 0), "mag": (0.047, 0.112, 0), "hammer": (-0.004, 0.118, 0),
          "trigger": (0.052, 0.09, 0), "flash": (0.0, 0.122, 0), "casing": (0.047, 0.112, 0), "magrel": (0.004, 0.104, 0)}


def magnum(snub):
    steel, hi_steel, grip, grip_look = (STAINLESS, SILVER, RUBBER, "grid") if snub else (BLUE, BLUE_HI, WALNUT, "wood")
    length = 64 if snub else 152  # barrel ahead of the frame, mm: a 2.5 inch and a 6 inch
    end = 72 + length
    m = Model(11 if snub else 12)
    # Frame: the window round the cylinder, the top strap, the front of the frame and the grip frame.
    m.on("root")
    m.box(-6, 30, 84, 136, -11, 11, steel, look="worn")                     # back of the frame, behind the cylinder
    m.box(68, 76, 86, 136, -11, 11, steel)                                  # frame front, where the barrel screws in
    m.box(-6, 76, 130, 140, -9, 9, steel)                                   # top strap
    m.box(4, 14, 140, 145, -4, 4, steel).box(4, 14, 140, 146, -1, 1, (14, 14, 16))  # rear sight, its notch
    m.box(-6, 72, 80, 88, -10, 10, steel)                                   # under the cylinder
    m.box(28, 74, 60, 66, -5, 5, steel).box(70, 76, 60, 84, -5, 5, steel)   # trigger guard: floor and front
    m.box(24, 30, 60, 84, -6, 6, steel)                                     # guard's back
    m.pair(-4, 20, 96, 124, 11, 12.5, hi_steel, look="worn")               # side plates, a little proud
    m.pair(40, 58, 120, 128, 11, 12, hi_steel)                             # the maker's mark, a shine
    # Grip: the frame's tang and the panels, swept back.
    m.box(-14, 16, 10, 86, -9, 9, steel, turn=-14, at=(0, 86))
    m.box(-18, 20, -8, 80, -14, 14, grip, turn=-14, at=(0, 86), look=grip_look)
    m.box(-20, 22, -14, -6, -15, 15, steel, turn=-14, at=(0, 86))           # butt cap
    m.pair(-6, 6, 30, 42, 14, 15.2, BRASS, turn=-14, at=(0, 86))           # grip screw medallions
    if snub:
        for k in range(5):
            m.box(-19, 21, 4 + k * 15, 9 + k * 15, -14.6, 14.6, (18, 18, 20), turn=-14, at=(0, 86))  # finger ribs
    # Barrel: round-ish in steps, a full lug under it, a vent rib on top with dark slots, the front sight with a green dot.
    m.on("barrel")
    m.box(72, end, 112, 132, -8, 8, steel, look="worn").box(72, end, 114, 130, -10, 10, steel)
    m.box(72, end, 96, 112, -8, 8, steel)                                   # lug (ejector rod housing)
    m.box(72, end, 132, 137, -5, 5, steel)                                  # vent rib
    for k in range(int(length / 14)):
        m.box(80 + k * 14, 86 + k * 14, 136.6, 137.4, -3.6, 3.6, (12, 12, 14))
    m.box(end - 12, end - 2, 137, 147, -2, 2, steel).box(end - 9, end - 5, 142, 146, -2.4, 2.4, GLOW_GREEN, lit=True)
    m.box(end - 1, end + 0.6, 117, 127, -5, 5, (10, 10, 12))                # the bore, dark
    m.pair(90, end - 20, 120, 124, 10, 10.6, hi_steel)                      # a polished flat along each side
    # Rear sight dots
    m.on("root")
    m.pair(5, 8, 141, 144, 4, 4.4, GLOW_GREEN, lit=True)
    # Cylinder: six chambers' worth, stepped round, flutes cut in, the ratchet star at the back.
    m.on("mag")
    m.box(30, 68, 96, 128, -17, 17, steel, look="worn").box(30, 68, 92, 132, -13, 13, steel).box(32, 66, 90, 134, -8, 8, hi_steel)
    for z in (-17.4, 17.4):
        for y in (102, 116):
            m.box(36, 62, y, y + 6, min(z, z + 0.4 * np.sign(z)), max(z, z + 0.4 * np.sign(z)), (16, 16, 20))  # flutes
    m.box(28, 30, 102, 122, -7, 7, hi_steel)                                # ratchet
    for y, z in ((112, 10), (112, -10), (103, 5), (103, -5), (121, 5), (121, -5)):
        m.box(67.6, 68.6, y - 3, y + 3, z - 3, z + 3, BRASS)              # the rounds' rims at the front, seen through the gap
    m.on("magrel")
    m.box(-2, 10, 100, 108, -13.6, -11, hi_steel, look="ribs")              # cylinder release
    m.on("hammer")
    m.box(-10, 2, 112, 140, -3, 3, steel).box(-18, -6, 136, 146, -3.5, 3.5, steel, look="ribs")  # body and spur
    m.on("trigger")
    m.box(46, 54, 68, 90, -3, 3, hi_steel, look="ribs")
    m.on("casing")
    m.box(40, 52, 108, 116, -2, 2, BRASS)
    m.on("flash")
    m.box(0, 34, -7, 7, -7, 7, FLASH, lit=True).box(4, 22, -14, 14, -3, 3, FLASH, lit=True).box(4, 22, -3, 3, -14, 14, FLASH, lit=True)
    meshes, colour, glow = m.meshes()
    pv = dict(PIVOTS)
    pv["flash"] = ((end + 2) / 1000, 0.122, 0)
    # The flash is made round its own zero: move its boxes to the muzzle.
    p, uv, nor, idx = meshes["flash"]
    meshes["flash"] = (p + np.array([(end + 2) / 1000, 0.122, 0]), uv, nor, idx)

    k = Ktm()
    order = ["root", "barrel", "mag", "hammer", "trigger", "flash", "casing", "magrel"]
    k.nodes.append([-1, (0, 0, 0, 0, 0, 0, 1, 1, 1, 1), -1, "rn_magnum"])
    index = {}
    for bone in order:
        parent = 0 if bone == "root" else index["root"]
        at = np.array(pv[bone]) - (np.zeros(3) if bone == "root" else np.array(pv["root"]))
        small = 1e-4 if bone == "flash" else 1
        index[bone] = len(k.nodes)
        k.nodes.append([parent, (*at, 0, 0, 0, 1, small, small, small), -1, "g_" + bone])
        if bone in meshes:
            k.meshes.append(meshes[bone])
            k.nodes.append([index[bone], (*(-np.array(pv[bone])), 0, 0, 0, 1, 1, 1, 1), len(k.meshes) - 1, bone + "_mesh"])
    # The slide's bone: sights ride it on a pistol; a revolver's never moves.
    index["slide"] = len(k.nodes)
    k.nodes.append([index["root"], (*(np.array((0.04, 0.13, 0)) - np.array(pv["root"])), 0, 0, 0, 1, 1, 1, 1), -1, "g_slide"])
    k.clips = clips_bytes(magnum_clips(pv), {"g_" + b: i for b, i in index.items()} | {b: i for b, i in index.items()})
    return k, colour, glow


def magnum_clips(pv):
    def rest(b):
        return tuple(np.array(pv[b]) - np.array(pv["root"]))

    mag, hammer, trigger, flash = rest("mag"), rest("hammer"), rest("trigger"), rest("flash")
    cocked, down = quat_z(32), quat_z(0)
    sixth = lambda k: quat_x(-60 * k)  # noqa: E731
    off, on = (1e-4,) * 3, (1, 1, 1)
    out_at = (mag[0], mag[1] - 0.012, mag[2] - 0.034)  # swung out to the left on its crane
    swing = quat_x(-12)

    def fire(name, secs):
        return (name, secs, {
            "hammer": {"r": [(0, down), (0.03, cocked), (0.06, down), (secs, down)]},
            "trigger": {"t": [(0, trigger), (0.04, (trigger[0] - 0.006, trigger[1], 0)), (0.16, trigger), (secs, trigger)]},
            "mag": {"r": [(0, sixth(0)), (0.05, sixth(1)), (secs, sixth(1))]},
            "flash": {"s": [(0, off), (0.06, off), (0.07, (1.25, 1.25, 1.25)), (0.11, (0.6, 0.6, 0.6)), (0.14, off), (secs, off)]},
        })

    def reload(name, secs, spin):
        a, b = 0.22 * secs / 2.07, secs - 0.35
        return (name, secs, {
            "magrel": {"t": [(0, rest("magrel")), (0.08, (rest("magrel")[0] + 0.004, rest("magrel")[1], 0)), (0.3, rest("magrel")), (secs, rest("magrel"))]},
            "mag": {"t": [(0, mag), (a, out_at), (b, out_at), (b + 0.16, mag), (secs, mag)],
                    "r": [(0, sixth(0)), (a, swing), (b - 0.5, swing), *[(b - 0.5 + spin * k / 4, quat_x(-12 - 90 * k)) for k in range(1, 5)], (b - 0.02, quat_x(-12)), (b + 0.16, sixth(0)), (secs, sixth(0))]},
            "casing": {"t": [(0, rest("casing")), (a, rest("casing")), (a + 0.25, (rest("casing")[0] - 0.05, rest("casing")[1] + 0.02, -0.06)), (secs, rest("casing"))],
                       "s": [(0, on), (a + 0.24, on), (a + 0.25, off), (b, off), (b + 0.01, on), (secs, on)]},
            "hammer": {"r": [(0, down), (secs, down)]},
        })

    idle = ("g_idle", 2.0, {"hammer": {"r": [(0, down), (2.0, down)]}, "flash": {"s": [(0, off), (2.0, off)]}})
    dry = ("g_dry", 0.33, {"hammer": {"r": [(0, down), (0.06, cocked), (0.12, down), (0.33, down)]},
                           "trigger": {"t": [(0, trigger), (0.05, (trigger[0] - 0.006, trigger[1], 0)), (0.2, trigger), (0.33, trigger)]},
                           "mag": {"r": [(0, sixth(0)), (0.07, sixth(1)), (0.33, sixth(1))]}})
    empty = ("g_empty", 0.07, {"hammer": {"r": [(0, down), (0.07, down)]}})
    inspect = ("g_inspect", 3.2, {
        "mag": {"t": [(0, mag), (0.4, out_at), (2.4, out_at), (2.6, mag), (3.2, mag)],
                "r": [(0, sixth(0)), (0.4, swing), (1.0, swing), *[(1.0 + 0.7 * k / 4, quat_x(-12 - 90 * k)) for k in range(1, 5)], (2.4, quat_x(-12)), (2.6, sixth(0)), (3.2, sixth(0))]},
        "hammer": {"r": [(0, down), (2.8, down), (2.95, cocked), (3.1, down), (3.2, down)]},
    })
    return [idle, fire("g_fire", 0.45), fire("g_fire_last", 0.45), empty, dry, reload("g_reload", 2.07, 0.3), reload("g_reload_empty", 2.67, 0.35), inspect]


# ---------------------------------------------------------------- 2. barrels

def barrels():
    t = Build(21)  # threaded: a short stub with rings to screw a can on
    t.box(0, 16, -5.5, 5.5, -5.5, 5.5, STEEL)
    for k in range(5):
        t.box(2 + k * 3, 3.6 + k * 3, -6.6, 6.6, -6.6, 6.6, SILVER)
    t.box(15.6, 16.4, -2.4, 2.4, -2.4, 2.4, (10, 10, 12))
    yield "barrel_threaded", t.done()
    lg = Build(22)  # long: sixty millimetres more barrel, a crown at the end
    lg.box(0, 60, -6.5, 6.5, -6.5, 6.5, BLACK, look="worn").box(0, 60, -7.5, 7.5, -4.5, 4.5, BLACK)
    lg.box(56, 61, -7.6, 7.6, -7.6, 7.6, STEEL).box(60.6, 61.4, -2.4, 2.4, -2.4, 2.4, (10, 10, 12))
    yield "barrel_long", lg.done()
    p = Build(23)  # ported: three slots on top let the gas out up and keep the muzzle down
    p.box(0, 34, -8, 8, -8, 8, BLACK, look="worn")
    for k in range(3):
        p.box(8 + k * 8, 13 + k * 8, 7.6, 8.4, -4, 4, (12, 10, 10))
        p.pair(8 + k * 8, 13 + k * 8, -2, 4, 7.6, 8.4, (12, 10, 10))
    p.box(33.6, 34.4, -2.4, 2.4, -2.4, 2.4, (10, 10, 12))
    yield "barrel_ported", p.done()
    h = Build(24)  # heavy fluted: square and thick, grooves along it for the weight
    h.box(0, 46, -9, 9, -9, 9, STEEL, look="worn")
    for y in (-5, 0, 5):
        h.pair(3, 43, y - 1.2, y + 1.2, 9, 9.5, (40, 42, 48))
    h.box(3, 43, 9, 9.5, -1.2, 1.2, (40, 42, 48))
    h.box(45.6, 46.4, -2.6, 2.6, -2.6, 2.6, (10, 10, 12))
    yield "barrel_heavy", h.done()
    mt = Build(25)  # match: long and slim, its own front sight with a bright dot
    mt.box(0, 82, -5.5, 5.5, -5.5, 5.5, SILVER, look="worn").box(70, 80, 5.5, 13, -1.6, 1.6, BLACK).box(73, 77, 10, 12.5, -2, 2, RED)
    mt.box(81.6, 82.4, -2.2, 2.2, -2.2, 2.2, (10, 10, 12))
    yield "barrel_match", mt.done()


# ---------------------------------------------------------------- 3. versions from the Builder

VERSIONS = [
    # (gun id in the mod, Builder file, mod model id, words)
    *[("deagle", f"gundepth/gr_deagle_2_{c}.glb", f"gv_deagle_r2{c.lower()}", f"Refine round 2, take {c}") for c in "ABCDEF"],
    *[("five_seven", f"gundepth/gr_five_2_{c}.glb", f"gv_five_r2{c.lower()}", f"Refine round 2, take {c}") for c in "ABCDEF"],
    *[("pistol_1911", f"gundepth/gr_g1911_2_{c}.glb", f"gv_1911_r2{c.lower()}", f"Refine round 2, take {c}") for c in "ABCDEF"],
    *[("pistol_1911", f"gundepth/gundepth_{c}.glb", f"gv_1911_d{c.lower()}", f"Silver 1911, depth take {c}") for c in "ABCDEFGHIJKLMNOPQRST"],
]


def palette(path):
    """The colour picture as a palette (these have under 256 colours, so nothing changes; the clear gaps between faces are
    never sampled and go opaque). Glow pictures keep their clear parts, so they are left alone."""
    if path.endswith("_e.png"):
        return None
    a = np.array(Image.open(path).convert("RGBA"))
    q = Image.fromarray(a[..., :3]).quantize(256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    if np.abs(np.array(q.convert("RGB")).astype(int) - a[..., :3])[a[..., 3] > 0].max() > 0:
        return None
    b = io.BytesIO()
    q.save(b, "PNG", optimize=True)
    return b.getvalue() if len(b.getvalue()) < os.path.getsize(path) else None


def pack_versions(dry):
    done = []
    for gun, src, mid, words in VERSIONS:
        full = os.path.join(CREATURES, src)
        if not os.path.exists(full):
            print("missing", src)
            continue
        if not dry:
            r = subprocess.run([sys.executable, os.path.join(HERE, "glb_to_ktm.py"), full, mid, "--root", OUT], capture_output=True, text=True)
            if r.returncode:
                print("could not pack", src, r.stderr[-400:])
                continue
            for pic in (f"textures/ktm/{mid}.png", f"textures/ktm/{mid}_e.png"):
                p = os.path.join(OUT, pic)
                if os.path.exists(p):
                    small = palette(p)
                    if small:
                        open(p, "wb").write(small)
        size = sum(os.path.getsize(os.path.join(OUT, f)) for f in (f"ktm/{mid}.ktm", f"textures/ktm/{mid}.png", f"textures/ktm/{mid}_e.png") if os.path.exists(os.path.join(OUT, f)))
        print(mid, size // 1024, "KB")
        done.append({"gun": gun, "model": mid, "name": words, "from": src})
    return done


def main():
    dry = "--list" in sys.argv

    def put(path, data):
        if not dry:
            with open(os.path.join(OUT, path), "wb") as f:
                f.write(data)
        return len(data)

    for mid, snub in (("gun_magnum", False), ("gun_magnum_snub", True)):
        k, colour, glow = magnum(snub)
        n = put(f"ktm/{mid}.ktm", k.bytes()) + put(f"textures/ktm/{mid}.png", colour) + (put(f"textures/ktm/{mid}_e.png", glow) if glow else 0)
        allp = np.concatenate([m[0] for m in k.meshes])
        print(mid, n // 1024, "KB", len(k.nodes), "nodes", np.round(allp.min(0), 3), np.round(allp.max(0), 3))
    for id, (k, colour, _) in barrels():
        box = k.meshes[0][0]
        print("part_" + id, (put(f"ktm/part_{id}.ktm", k.bytes()) + put(f"textures/ktm/part_{id}.png", colour)) // 1024, "KB", np.round(box.min(0), 3), np.round(box.max(0), 3))
    if "--no-versions" not in sys.argv:
        done = pack_versions(dry)
        if not dry:
            with open(os.path.join(HERE, "gun_versions_packed.json"), "w", encoding="utf-8", newline="\n") as f:
                json.dump(done, f, indent=1)


if __name__ == "__main__":
    main()
