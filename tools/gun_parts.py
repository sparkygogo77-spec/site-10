"""🔧 GUNBENCH: makes every gun's parts loose and packs what goes on them.

  python tools/gun_parts.py            everything, into src/main/resources/assets/lanternring
  python tools/gun_parts.py --list     only says what it would write

1. Cuts J's guns: the sights, muzzle, legs, launcher and stock that were one piece with a gun become nodes of their own
   (own_sight, own_muzzle, own_grip, own_stock), same boxes, same pixels. The guns are read from git (SRC), so it can run again.
2. Packs 🔩 ATTACH1911's 21 attachments (creatures/gun1911b/attach) as part_<id>.ktm, in the 1911's own space, laser beams left out
   (the game draws the beam to what it meets).
3. Builds what was missing, in blocks and pixels: stocks, foregrips, long magazines and drums for the other guns. Their own zero is where
   they touch the gun.
"""
import io
import math
import os
import struct
import subprocess
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..")
OUT = os.path.join(ROOT, "src/main/resources/assets/lanternring")
ATTACH = os.path.join(ROOT, "../creatures/gun1911b/attach")
SRC = "fc787d7e"
sys.path.insert(0, HERE)


# ---------------------------------------------------------------- .ktm in and out (clips are carried as they are)

class Ktm:
    def __init__(s, data=None):
        s.nodes, s.meshes, s.clips = [], [], struct.pack("<H", 0)
        if data is None:
            return
        o = 4

        def rd(f):
            nonlocal o
            v = struct.unpack_from("<" + f, data, o)
            o += struct.calcsize("<" + f)
            return v

        for _ in range(rd("H")[0]):
            p = rd("h")[0]
            rest = rd("10f")
            m, k = rd("HB")
            s.nodes.append([p, rest, m - 1, data[o:o + k].decode()])
            o += k
        for _ in range(rd("H")[0]):
            lo, st = np.array(rd("3f")), np.array(rd("3f"))
            vc, tc = rd("2I")
            pos = np.frombuffer(data, "<u2", vc * 3, o).reshape(-1, 3) * st + lo
            o += vc * 6
            uv = np.frombuffer(data, "<f4", vc * 2, o).reshape(-1, 2)
            o += vc * 8
            nor = np.frombuffer(data, "i1", vc * 3, o).reshape(-1, 3)
            o += vc * 3
            idx = np.frombuffer(data, "<u2", tc * 3, o).reshape(-1, 3)
            o += tc * 6
            s.meshes.append((pos, uv, nor, idx))
        s.clips = data[o:]

    def bytes(s):
        out = bytearray(b"KTM1") + struct.pack("<H", len(s.nodes))
        for p, rest, m, name in s.nodes:
            out += struct.pack("<h10fHB", p, *rest, m + 1, len(name.encode())) + name.encode()
        out += struct.pack("<H", len(s.meshes))
        for pos, uv, nor, idx in s.meshes:
            lo = pos.min(0)
            st = np.maximum((pos.max(0) - lo) / 65535.0, 1e-12)
            out += struct.pack("<6f2I", *lo, *st, len(pos), len(idx))
            out += np.round((pos - lo) / st).clip(0, 65535).astype("<u2").tobytes() + uv.astype("<f4").tobytes()
            out += np.asarray(nor).astype("i1").tobytes() + np.asarray(idx).astype("<u2").tobytes()
        return bytes(out + s.clips)

    def world(s, i):
        p, r, _, _ = s.nodes[i]
        x, y, z, w = r[3:7]
        m = np.eye(4)
        m[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)], [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                              [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]) * np.array(r[7:])
        m[:3, 3] = r[:3]
        return s.world(p) @ m if p >= 0 else m

    def placed(s, i):
        """A mesh node's corners in the model's own space (metres)."""
        m = s.world(i)
        return s.meshes[s.nodes[i][2]][0] @ m[:3, :3].T + m[:3, 3]


def groups(pos, idx):
    """The triangles of each box: they share corners."""
    key = {}
    vid = [key.setdefault(tuple(p), len(key)) for p in np.round(pos, 6)]
    up = list(range(len(key)))

    def top(a):
        while up[a] != a:
            up[a] = up[up[a]]
            a = up[a]
        return a

    for a, b, c in idx:
        up[top(vid[b])] = top(vid[a])
        up[top(vid[c])] = top(vid[a])
    out = {}
    for n, t in enumerate(idx):
        out.setdefault(top(vid[t[0]]), []).append(n)
    return out.values()


def part_of(mesh, tris):
    pos, uv, nor, idx = mesh
    use = np.unique(idx[tris])
    back = np.zeros(len(pos), int)
    back[use] = np.arange(len(use))
    return pos[use], uv[use], nor[use], back[idx[tris]]


# ---------------------------------------------------------------- 1. the guns

def mm(lo, hi):
    return [round(float(v) * 1000) for v in (*lo, *hi)]


def an94(n, x0, y0, z0, x1, y1, z1):
    if n == "barrel" and x0 >= 640:
        return "muzzle"
    if n != "root":
        return None
    if 119 <= x0 and x1 <= 201 and y0 >= 62:
        return "glass" if x0 >= 175 else "sight"
    if x0 < -20:
        return "stock"
    return "grip" if x0 >= 317 and y1 <= 3 else None


def awm(n, x0, y0, z0, x1, y1, z1):
    if n == "barrel" and x0 >= 847:
        return "muzzle"
    if n != "root":
        return None
    if y0 >= 60 or 52 <= y0 and y1 > 70:
        return "sight"
    if x0 < -92:
        return "stock"
    return "grip" if x0 >= 340 and (y0 < -30 or x0 >= 350 and x1 <= 385 and y1 < 0) else None


def deagle(n, x0, y0, z0, x1, y1, z1):
    return "sight" if y1 >= 148 and (n == "barrel" and x0 > 240 or n == "slide" and x0 < 10) or n == "slide" and y0 >= 141 and x1 <= 18 else None


def fiveseven(n, x0, y0, z0, x1, y1, z1):
    if n == "barrel" and x0 >= 202:
        return "muzzle"
    if n == "slide" and y0 >= 130 and 21 <= x0 and x1 <= 59:
        return "glass" if 49 <= x0 and x1 <= 53 and y0 >= 136 else "sight"
    return None


GUNS = {"gun_an94": an94, "gun_awm": awm, "gun_awm_long": awm, "gun_awm_kit": awm, "gun_deagle": deagle, "gun_fiveseven": fiveseven, "gun_fiveseven_kit": fiveseven, "gun_m1911": None}


def cut(gun, rule):
    data = subprocess.run(["git", "show", f"{SRC}:src/main/resources/assets/lanternring/ktm/{gun}.ktm"], cwd=ROOT, capture_output=True, check=True).stdout
    k = Ktm(data)
    if rule is None:
        return k, {}
    boxes = {}
    for i in range(len(k.nodes)):
        p, rest, m, name = k.nodes[i]
        base = name.split("_")[0]
        if m < 0 or base not in ("root", "barrel", "slide"):
            continue
        mesh, at = k.meshes[m], k.placed(i)
        sorts = {}
        for tris in groups(mesh[0], mesh[3]):
            q = at[mesh[3][tris].ravel()]
            sort = rule(base, *mm(q.min(0), q.max(0)))
            sorts.setdefault(sort, []).extend(tris)
            if sort:
                b = boxes.setdefault(sort, [q.min(0), q.max(0)])
                b[0], b[1] = np.minimum(b[0], q.min(0)), np.maximum(b[1], q.max(0))
        if list(sorts) == [None]:
            continue
        k.meshes[m] = part_of(mesh, sorts[None])
        for sort, tris in sorts.items():
            if sort is None:
                continue
            k.meshes.append(part_of(mesh, tris))
            k.nodes.append([p, rest, len(k.meshes) - 1, f"own_{sort}_{base}"])
    return k, {s: (np.round(b[0], 3).tolist(), np.round(b[1], 3).tolist()) for s, b in boxes.items()}


# ---------------------------------------------------------------- 2. J's attachments

def attachments():
    """(id, ktm, colour png, glow png or None) for each of the 21, every mesh brought into one node in the gun's space."""
    import tempfile
    for kind in ("sight", "light", "laser", "silencer", "comp", "mag", "grip"):
        for n in (1, 2, 3):
            with tempfile.TemporaryDirectory() as tmp:
                subprocess.run([sys.executable, os.path.join(HERE, "glb_to_ktm.py"), os.path.join(ATTACH, f"attach_{kind}{n}.glb"), "x", "--clips", "none", "--root", tmp],
                               check=True, stdout=subprocess.DEVNULL, stdin=subprocess.DEVNULL)
                k = Ktm(open(f"{tmp}/ktm/x.ktm", "rb").read())
                png = open(f"{tmp}/textures/ktm/x.png", "rb").read()
                e = f"{tmp}/textures/ktm/x_e.png"
                glow = open(e, "rb").read() if os.path.exists(e) else None
            P, U, N, T, base = [], [], [], [], 0
            for i, (_, _, m, name) in enumerate(k.nodes):
                if m < 0 or name.startswith("beam"):
                    continue
                _, uv, nor, idx = k.meshes[m]
                pos = k.placed(i)
                if kind == "sight" and n == 3:
                    # On the other guns the scope sits on its own rail: without the bracket round the 1911's slide.
                    low = [t for g in groups(pos, idx) if pos[idx[g].ravel()][:, 1].min() < 0.1405 for t in g]
                    P.append(None)
                    extra = part_of((pos, uv, nor, idx), [t for t in range(len(idx)) if t not in set(low)])
                    yield "sight3_rail", one(*extra), png, glow
                    P.pop()
                P.append(pos), U.append(uv), N.append(nor), T.append(idx.astype(int) + base)
                base += len(pos)
            yield f"{kind}{n}", one(np.concatenate(P), np.concatenate(U), np.concatenate(N), np.concatenate(T)), png, glow


def one(pos, uv, nor, idx):
    k = Ktm()
    k.nodes = [[-1, (0, 0, 0, 0, 0, 0, 1, 1, 1, 1), 0, "part"]]
    k.meshes = [(pos, uv, nor, idx)]
    return k


def shrink(png):
    """A picture with nothing lit in it is not shipped."""
    a = np.array(Image.open(io.BytesIO(png)).convert("RGBA"))
    return bool((a[..., :3].max(-1).astype(int) * (a[..., 3] > 0) > 8).any())


def glow_alpha(png):
    """Glow pictures are laid over the model: what is dark must be clear (as tools/kino/glow_alpha.py)."""
    a = np.array(Image.open(io.BytesIO(png)).convert("RGBA"))
    a[..., 3] = np.where(a[..., :3].max(-1) > 8, 255, 0)
    a[a[..., 3] == 0] = 0
    b = io.BytesIO()
    Image.fromarray(a).save(b, "PNG", optimize=True)
    return b.getvalue()


# ---------------------------------------------------------------- 3. what was missing

PX = 0.0018  # one pixel on the guns
BLACK, STEEL, RUBBER, OLIVE, WOOD, BRASS, RED, SILVER = (38, 40, 45), (88, 92, 100), (26, 26, 29), (104, 114, 66), (124, 72, 40), (190, 148, 66), (178, 34, 30), (176, 180, 188)


class Build:
    """Boxes in metres, barrel along +x, up +y: each face gets its own pixels."""

    def __init__(s, seed):
        s.b, s.r = [], np.random.default_rng(seed)

    def box(s, x0, x1, y0, y1, z0, z1, col, turn=0, at=(0, 0), look="plain"):
        s.b.append((np.array([[x0, y0, z0], [x1, y1, z1]]) / 1000, col, math.radians(turn), np.array(at) / 1000, look))
        return s

    def pair(s, x0, x1, y0, y1, z0, z1, col, **k):
        s.box(x0, x1, y0, y1, z0, z1, col, **k)
        return s.box(x0, x1, y0, y1, -z1, -z0, col, **k)

    def face(s, w, h, col, up, look):
        """One face's pixels: a light top edge, a dark lower one, a grain by what it is made of."""
        t = np.ones((h, w, 3)) * col
        t *= (1 + s.r.normal(0, 0.035, (h, w, 1)))
        if look == "wood":
            t *= 1 + 0.16 * np.sin(np.arange(h)[:, None, None] * 1.9 + s.r.normal(0, 0.5, (1, w, 1)).cumsum(1) * 0.5)
        if look == "ribs":
            t[:, ::2] *= 0.72
        if look == "grid":
            t[::2, ::2] *= 1.3
            t[1::2, 1::2] *= 0.75
        if look == "worn":
            t[s.r.random((h, w)) < 0.03] *= 1.45
        if h > 2 and w > 2 and not up:
            t[0] *= 1.28
            t[-1] *= 0.72
            t[:, 0] *= 1.08
            t[:, -1] *= 0.9
        if up and w > 2 and h > 2:
            t[0] *= 1.12
            t[-1] *= 1.12
        return np.clip(t, 0, 255)

    def done(s):
        P, N, T, tiles = [], [], [], []
        # each face: its normal's axis and sign, then the two axes its pixels run along
        for box, col, turn, at, look in s.b:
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
                    tiles.append(s.face(w, h, np.array(col, float) * (1.1 if ax == 1 and sign > 0 else 0.82 if ax == 1 else 1), ax == 1, look))
                    r = np.array([[c, -sn], [sn, c]])
                    q[:, :2] = (q[:, :2] - at) @ r.T + at
                    n[:2] = r @ n[:2]
                    T += [tuple(a + len(P) * 4 for a in t) for t in tri]
                    P.append(q)
                    N.append(np.repeat(np.round(n * 127)[None], 4, 0))
        size = 64
        while True:
            spots = pack([(t.shape[1], t.shape[0]) for t in tiles], size)
            if spots:
                break
            size *= 2
        im, U = np.zeros((size, size, 4), np.uint8), []
        for t, (x, y) in zip(tiles, spots):
            h, w = t.shape[:2]
            im[y - 1:y + h + 1, x - 1:x + w + 1, :3] = np.pad(t, ((1, 1), (1, 1), (0, 0)), "edge")
            im[y - 1:y + h + 1, x - 1:x + w + 1, 3] = 255
            U.append(np.array([[x, y], [x + w, y], [x + w, y + h], [x, y + h]]) / size)
        b = io.BytesIO()
        Image.fromarray(im).save(b, "PNG", optimize=True)
        return one(np.concatenate(P), np.concatenate(U), np.concatenate(N), np.array(T)), b.getvalue(), None


def pack(sizes, size):
    """Shelves, tallest first, a pixel of the face's own edge round each."""
    out, x, y, row = [None] * len(sizes), 0, 0, 0
    for i in sorted(range(len(sizes)), key=lambda i: -sizes[i][1]):
        w, h = sizes[i][0] + 2, sizes[i][1] + 2
        if x + w > size:
            x, y, row = 0, y + row, 0
        if w > size or y + h > size:
            return None
        out[i] = (x + 1, y + 1)
        x, row = x + w, max(row, h)
    return out


def stocks():
    # Zero is the back of the gun where it is fixed; it runs back along -x. The first 60 mm stay low, clear of a pistol's slide.
    w = Build(1)  # folding wire: two thin rods, a hinge, a bent butt
    w.box(-14, 2, -12, 10, -9, 9, STEEL, look="worn").box(-18, -8, -15, 13, -5, 5, BLACK).pair(-12, -4, -6, 4, 9, 12, BRASS)
    w.pair(-196, -14, 2, 8, 6, 11, BLACK, look="worn").pair(-190, -70, -34, -28, 6, 11, BLACK, turn=0).pair(-74, -14, -30, -24, 6, 11, BLACK, turn=29, at=(-74, -28))
    w.box(-204, -194, -58, 14, -12, 12, STEEL, look="worn").box(-210, -203, -62, 18, -14, 14, RUBBER, look="ribs")
    w.box(-120, -112, -30, 4, -5, 5, STEEL).box(-150, -100, 8, 13, -8, 8, RUBBER, look="grid")
    yield "stock_wire", w.done()
    s = Build(2)  # skeleton: a tube with a sliding open butt
    s.box(-12, 2, -14, 12, -11, 11, BLACK).box(-120, -8, -8, 8, -8, 8, STEEL, look="worn").box(-118, -14, -10, -8, -3, 3, BLACK, look="ribs")
    for k in range(5):
        s.box(-104 + k * 18, -98 + k * 18, -11.5, -9.5, -4, 4, RUBBER)
    s.box(-200, -86, -13, 13, -13, 13, BLACK).box(-192, -98, 13, 19, -9, 9, BLACK, look="grid")
    s.box(-206, -190, -78, 18, -13, 13, BLACK).box(-214, -205, -82, 22, -15, 15, RUBBER, look="ribs")
    s.box(-196, -110, -44, -34, -9, 9, BLACK, turn=0).box(-124, -104, -40, -10, -9, 9, BLACK).box(-198, -188, -70, -36, -10, 10, STEEL)
    s.pair(-112, -104, -32, -24, 9, 11.5, BRASS).box(-100, -92, -20, -12, -6, 6, RED)
    yield "stock_light", s.done()
    h = Build(3)  # heavy: wood, a raised cheek rest, a thick rubber pad
    h.box(-16, 2, -16, 12, -13, 13, STEEL, look="worn").box(-72, -12, -16, 8, -12, 12, WOOD, look="wood")
    h.box(-236, -70, -34, 10, -15, 15, WOOD, look="wood").box(-236, -104, -62, -32, -14, 14, WOOD, look="wood").box(-236, -160, -84, -60, -13, 13, WOOD, look="wood")
    h.box(-186, -86, 10, 24, -12, 12, RUBBER, look="grid").pair(-176, -168, 4, 16, 14, 17, BRASS).pair(-104, -96, 4, 16, 14, 17, BRASS)
    h.box(-246, -235, -90, 16, -17, 17, STEEL).box(-260, -245, -92, 18, -18, 18, RUBBER, look="ribs")
    h.pair(-150, -132, -26, -8, 14, 16, BRASS).box(-130, -114, -70, -62, -4, 4, STEEL)
    yield "stock_heavy", h.done()


def foregrips():
    # Zero is the middle of where it meets the underside.
    v = Build(4)  # upright
    v.box(-22, 22, -10, 0, -13, 13, BLACK).pair(-14, -6, -8, -2, 13, 16, STEEL).pair(6, 14, -8, -2, 13, 16, STEEL)
    v.box(-14, 14, -30, -10, -13, 13, BLACK).box(-12, 12, -80, -28, -11, 11, RUBBER, look="ribs").box(-15, 15, -90, -80, -14, 14, BLACK).box(-4, 4, -93, -89, -4, 4, BRASS)
    for k in range(4):
        v.pair(-13, 13, -40 - k * 11, -35 - k * 11, 10, 12.5, BLACK)
    yield "fore_upright", v.done()
    a = Build(5)  # angled
    a.box(-46, 46, -9, 0, -13, 13, BLACK).pair(-38, -30, -7, -1, 13, 16, STEEL).pair(30, 38, -7, -1, 13, 16, STEEL)
    a.box(-46, 30, -24, -10, -11, 11, OLIVE, turn=24, at=(30, -10), look="grid").box(-40, -24, -40, -8, -11, 11, OLIVE).box(22, 40, -20, -8, -12, 12, OLIVE)
    a.box(-44, -22, -44, -38, -12, 12, RUBBER)
    yield "fore_angled", a.done()
    b = Build(6)  # two legs, down and spread
    b.box(-18, 18, -12, 0, -14, 14, BLACK).box(-8, 8, -24, -10, -18, 18, STEEL, look="worn").pair(-5, 5, -22, -12, 18, 22, BRASS)
    for k in range(12):
        b.pair(-6 if k < 7 else -4, 6 if k < 7 else 4, -34 - k * 11, -22 - k * 11, 12 + k * 4.2, 22 + k * 4.2, BLACK if k < 7 else STEEL, look="worn")
    b.pair(-11, 11, -166, -154, 56, 74, RUBBER, look="ribs")
    yield "fore_legs", b.done()


def magazines():
    # Zero is the middle of the bottom of the gun's own magazine, as thick as a rifle's (26 mm); it hangs down.
    q = Build(7)  # a pull loop: quicker out, quicker in
    q.box(-30, 30, -8, 2, -14, 14, BLACK).box(-26, 26, -12, -7, -10, 10, RUBBER, look="ribs").pair(-18, -12, -34, -10, 5, 9, RED).pair(12, 18, -34, -10, 5, 9, RED).box(-18, 18, -40, -32, -9, 9, RED, look="grid")
    yield "mag_loop", q.done()
    e = Build(8)  # longer: more of the same, with windows for the rounds
    e.box(-31, 31, -6, 6, -15, 15, BLACK).box(-27, 27, -86, -4, -12.5, 12.5, BLACK, look="worn").box(-30, 30, -98, -86, -14.5, 14.5, RUBBER, look="ribs")
    for k in range(5):
        e.pair(-20, 20, -20 - k * 14, -12 - k * 14, 12, 13.4, STEEL)
        e.pair(-4, 10, -18 - k * 14, -14 - k * 14, 13, 14.2, BRASS)
    yield "mag_long", e.done()
    d = Build(9)  # a drum, eight-sided, its spring cap on both faces
    d.box(-30, 30, -8, 4, -15, 15, BLACK).box(-22, 22, -26, -6, -13, 13, BLACK)
    for k in range(4):
        d.box(-52, 52, -93.5, -50.5, -20 - (k % 2) * 0.4, 20 + (k % 2) * 0.4, BLACK, turn=45 * k, at=(0, -72), look="worn")
    for k in range(4):
        d.box(-27, 27, -83, -61, -22.4 - (k % 2) * 0.3, 22.4 + (k % 2) * 0.3, STEEL, turn=45 * k, at=(0, -72))
    d.box(-8, 8, -80, -64, -24.5, 24.5, BRASS).box(-3, 24, -74.5, -69.5, -25.5, 25.5, RED, turn=30, at=(0, -72))
    yield "mag_drum", d.done()


def rail_scope(k, png):
    """The big scope of J's favourite sniper, as a part for the assault rifle: its boxes as they are."""
    P, U, N, T, base = [], [], [], [], 0
    for i, (_, _, m, name) in enumerate(k.nodes):
        if not name.startswith("own_sight"):
            continue
        _, uv, nor, idx = k.meshes[m]
        pos = k.placed(i)
        P.append(pos), U.append(uv), N.append(nor), T.append(idx.astype(int) + base)
        base += len(pos)
    return one(np.concatenate(P), np.concatenate(U), np.concatenate(N), np.concatenate(T)), png


def main():
    dry = "--list" in sys.argv

    def put(path, data):
        if not dry:
            with open(os.path.join(OUT, path), "wb") as f:
                f.write(data)
        return len(data)

    for gun, rule in GUNS.items():
        k, own = cut(gun, rule)
        print(gun, put(f"ktm/{gun}.ktm", k.bytes()) // 1024, "KB", own)
        if gun == "gun_awm":
            scope, png = rail_scope(k, open(os.path.join(OUT, "textures/ktm/gun_awm.png"), "rb").read())
            box = scope.meshes[0][0]
            print("part_scope_big", np.round(box.min(0), 3), np.round(box.max(0), 3))
            put("ktm/part_scope_big.ktm", scope.bytes()), put("textures/ktm/part_scope_big.png", png)
    for id, k, png, glow in attachments():
        box = k.meshes[0][0]
        lit = glow is not None and shrink(glow)
        n = put(f"ktm/part_{id}.ktm", k.bytes()) + put(f"textures/ktm/part_{id}.png", png) + (put(f"textures/ktm/part_{id}_e.png", glow_alpha(glow)) if lit else 0)
        print("part_" + id, n // 1024, "KB", np.round(box.min(0), 3), np.round(box.max(0), 3), "glows" if lit else "")
    for make in (stocks, foregrips, magazines):
        for id, (k, png, _) in make():
            box = k.meshes[0][0]
            print("part_" + id, (put(f"ktm/part_{id}.ktm", k.bytes()) + put(f"textures/ktm/part_{id}.png", png)) // 1024, "KB", len(k.meshes[0][3]), "triangles", np.round(box.min(0), 3), np.round(box.max(0), 3))


if __name__ == "__main__":
    main()
