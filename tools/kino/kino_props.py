"""🧟 ZOMBIEFINISH: the theatre's things as blocky pixel models: the mystery box and its light, the stitched doll, the five
machines, the upgrade forge, the turret, the rack a wall gun hangs on. Every part is a cube with its own painted pixels
(32 to the block), on a small node tree with clips, written straight to the .ktm files client/zombies/TexModel.java reads,
with a colour picture and a glow picture each; the machines' badges also go to the zombies screen.

  python tools/kino/kino_props.py [--sheet out.png]

Our own shapes, names and colours; nothing is copied from another game. Units here are sixteenths of a block, front is +z,
0,0,0 is the middle of the floor.
"""
import math, os, struct, sys
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "lanternring")
DEN = 2  # pixels to a unit

# ---------------------------------------------------------------- pixels

FONT = {
    "A": "010101111101101", "B": "110101110101110", "C": "011100100100011", "D": "110101101101110", "E": "111100110100111",
    "F": "111100110100100", "G": "011100101101011", "H": "101101111101101", "I": "111010010010111", "K": "101101110101101",
    "L": "100100100100111", "M": "101111111101101", "N": "110101101101101", "O": "010101101101010", "Q": "010101101110011",
    "R": "110101110101101", "S": "011100010001110", "T": "111010010010010", "U": "101101101101111", "W": "101101111111101",
    "Y": "101101010010010", "2": "110001010100111", "3": "110001010001110", "?": "110001010000010", " ": "000000000000000",
}


def rgb(h):
    return np.array([h >> 16 & 255, h >> 8 & 255, h & 255], float)


class Paint:
    """One face: colour (h, w, 4) and glow (h, w, 4)."""

    def __init__(self, w, h, rng):
        self.w, self.h, self.rng = w, h, rng
        self.c = np.zeros((h, w, 4)); self.c[..., 3] = 255
        self.g = np.zeros((h, w, 4))

    def fill(self, col, noise=0.06):
        self.c[..., :3] = rgb(col) * (1 + (self.rng.random((self.h, self.w, 1)) - 0.5) * 2 * noise)

    def rect(self, x, y, w, h, col, glow=None, noise=0.04):
        x0, y0, x1, y1 = max(0, x), max(0, y), min(self.w, x + w), min(self.h, y + h)
        if x1 <= x0 or y1 <= y0: return
        n = 1 + (self.rng.random((y1 - y0, x1 - x0, 1)) - 0.5) * 2 * noise
        self.c[y0:y1, x0:x1, :3] = rgb(col) * n
        self.g[y0:y1, x0:x1] = 0
        if glow is not None: self.light(x0, y0, x1 - x0, y1 - y0, glow)

    def light(self, x, y, w, h, col):
        self.g[y:y + h, x:x + w, :3] = rgb(col); self.g[y:y + h, x:x + w, 3] = 255

    def bits(self, x, y, rows, col, glow=None, scale=1):
        for j, r in enumerate(rows):
            for i, ch in enumerate(r):
                if ch not in " .0": self.rect(x + i * scale, y + j * scale, scale, scale, col, glow, 0.03)

    def text(self, s, cx, y, col, glow=None, scale=1):
        w = (len(s) * 4 - 1) * scale
        x = int(round(cx - w / 2))
        for ch in s:
            f = FONT[ch]
            self.bits(x, y, [f[k:k + 3] for k in range(0, 15, 3)], col, glow, scale)
            x += 4 * scale

    def edge(self, hi=0.16, lo=0.24):
        """A lit top and left edge, a dark bottom and right one: the cube reads as a cube."""
        c = self.c[..., :3]
        if self.h > 2: c[0] *= 1 + hi; c[-1] *= 1 - lo
        if self.w > 2: c[:, 0] *= 1 + hi * 0.6; c[:, -1] *= 1 - lo * 0.7


# materials: f(p, face); face is one of + - x y z

def wood(base=0x5A3B22, n=4, along="x"):
    def f(p, face):
        p.fill(base, 0.07)
        rows = along == "x"
        size = p.h if rows else p.w
        step = max(3, size // max(1, round(size / (n * DEN))))
        for k in range(0, size, step):
            tone = 1 + (p.rng.random() - 0.5) * 0.22
            if rows:
                p.c[k:k + step, :, :3] *= tone; p.c[min(size - 1, k + step - 1), :, :3] *= 0.55
                for _ in range(max(1, p.w // 10)):
                    x, ln = p.rng.integers(0, p.w), p.rng.integers(3, 9); y = min(size - 1, k + p.rng.integers(0, max(1, step - 1)))
                    p.c[y, x:x + ln, :3] *= 0.8
            else:
                p.c[:, k:k + step, :3] *= tone; p.c[:, min(size - 1, k + step - 1), :3] *= 0.55
                for _ in range(max(1, p.h // 10)):
                    y, ln = p.rng.integers(0, p.h), p.rng.integers(3, 9); x = min(size - 1, k + p.rng.integers(0, max(1, step - 1)))
                    p.c[y:y + ln, x, :3] *= 0.8
        p.edge()
    return f


def metal(base=0x8A7448, rivets=True, wear=0.1):
    def f(p, face):
        p.fill(base, 0.05)
        g = np.linspace(1.12, 0.86, p.h)[:, None, None]
        p.c[..., :3] *= g
        m = p.rng.random((p.h, p.w)) < wear * 0.5
        p.c[m, :3] *= 0.72
        p.edge(0.3, 0.3)
        if rivets and p.w >= 8 and p.h >= 8:
            for x in (2, p.w - 3):
                for y in (2, p.h - 3): p.c[y, x, :3] *= 1.5; p.c[min(p.h - 1, y + 1), x, :3] *= 0.6
    return f


def paintwork(base, trim=None, wear=0.05):
    """Enamel over steel: chipped at the edges."""
    def f(p, face):
        p.fill(base, 0.035)
        p.c[..., :3] *= np.linspace(1.1, 0.82, p.h)[:, None, None]
        edge = np.zeros((p.h, p.w), bool); edge[:2] = edge[-2:] = True; edge[:, :2] = edge[:, -2:] = True
        chip = (p.rng.random((p.h, p.w)) < (0.05 + edge * 0.22) * wear / 0.05)
        p.c[chip, :3] = rgb(0x4A443E) * (0.8 + p.rng.random((chip.sum(), 1)) * 0.5)
        for _ in range(max(1, p.w // 12)):  # rust runs down
            x, y, ln = p.rng.integers(0, p.w), p.rng.integers(0, p.h), p.rng.integers(2, 8)
            p.c[y:y + ln, x, :3] = p.c[y:y + ln, x, :3] * 0.6 + rgb(0x7A3C1A) * 0.35
        if trim is not None and p.h > 6:
            p.rect(0, 0, p.w, 1, trim); p.rect(0, p.h - 1, p.w, 1, trim)
        p.edge()
    return f


def lamp(col, core=None):
    def f(p, face):
        p.fill(col, 0.04); p.light(0, 0, p.w, p.h, col)
        if p.w > 2 and p.h > 2: p.rect(1, 1, p.w - 2, p.h - 2, core or col, core or col)
    return f


def flat(col, noise=0.06):
    def f(p, face):
        p.fill(col, noise); p.edge(0.1, 0.2)
    return f


def cloth(col, seam=None):
    def f(p, face):
        p.fill(col, 0.1)
        p.c[::2, ::2, :3] *= 0.9
        if seam:
            for y in range(1, p.h - 1, 3): p.rect(p.w // 2, y, 1, 1, seam)
        p.edge()
    return f


# ---------------------------------------------------------------- models

class Model:
    def __init__(self, name):
        self.name, self.nodes, self.clips = name, [], {}
        self.rng = np.random.default_rng(abs(hash_(name)) % (1 << 32))

    def node(self, name, parent=None, at=(0, 0, 0), rot=(0, 0, 0)):
        """A part that can turn: ``at`` in the parent's space, ``rot`` degrees about x, y, z."""
        self.nodes.append(dict(name=name, parent=-1 if parent is None else self.index(parent), at=at, rot=quat(*rot), cubes=[]))
        return name

    def index(self, name):
        return next(i for i, n in enumerate(self.nodes) if n["name"] == name)

    def cube(self, node, lo, hi, mat, **faces):
        """A box from lo to hi in the node's space; ``faces`` paints over one face: north, south, east, west, up, down."""
        self.nodes[self.index(node)]["cubes"].append((lo, hi, mat, faces))

    def clip(self, name, seconds, **chans):
        """Channels ``node__turn`` / ``node__move`` / ``node__size``: {seconds: (x, y, z)}."""
        self.clips[name] = (seconds, chans)

    # ---- writing

    FACES = {
        "south": lambda a, b: ((a[0], b[1], b[2]), (b[0], b[1], b[2]), (b[0], a[1], b[2]), (a[0], a[1], b[2]), (0, 0, 1), 0, 1),
        "north": lambda a, b: ((b[0], b[1], a[2]), (a[0], b[1], a[2]), (a[0], a[1], a[2]), (b[0], a[1], a[2]), (0, 0, -1), 0, 1),
        "east": lambda a, b: ((b[0], b[1], b[2]), (b[0], b[1], a[2]), (b[0], a[1], a[2]), (b[0], a[1], b[2]), (1, 0, 0), 2, 1),
        "west": lambda a, b: ((a[0], b[1], a[2]), (a[0], b[1], b[2]), (a[0], a[1], b[2]), (a[0], a[1], a[2]), (-1, 0, 0), 2, 1),
        "up": lambda a, b: ((a[0], b[1], a[2]), (b[0], b[1], a[2]), (b[0], b[1], b[2]), (a[0], b[1], b[2]), (0, 1, 0), 0, 2),
        "down": lambda a, b: ((a[0], a[1], b[2]), (b[0], a[1], b[2]), (b[0], a[1], a[2]), (a[0], a[1], a[2]), (0, -1, 0), 0, 2),
    }

    def bake(self):
        quads = []  # node, corners, normal, paint
        for ni, n in enumerate(self.nodes):
            for lo, hi, mat, over in n["cubes"]:
                lo, hi = np.array(lo, float), np.array(hi, float)
                for fn, f in self.FACES.items():
                    tl, tr, br, bl, nor, ua, va = f(lo, hi)
                    w, h = max(1, round((hi[ua] - lo[ua]) * DEN)), max(1, round((hi[va] - lo[va]) * DEN))
                    p = Paint(w, h, self.rng)
                    mat(p, fn)
                    if fn in over:
                        over[fn](p)
                    quads.append([ni, (tl, bl, br, tr), nor, p])
        # shelf packing, tallest first
        order = sorted(range(len(quads)), key=lambda q: (-quads[q][3].h, -quads[q][3].w))
        size = 64
        while True:
            x = y = row = 0; spots = {}
            for q in order:
                p = quads[q][3]
                if x + p.w > size: x, y, row = 0, y + row, 0
                if p.w > size or y + p.h > size: break
                spots[q] = (x, y); x += p.w; row = max(row, p.h)
            if len(spots) == len(quads): break
            size *= 2
        col, glo = np.zeros((size, size, 4)), np.zeros((size, size, 4))
        for q, (x, y) in spots.items():
            p = quads[q][3]
            col[y:y + p.h, x:x + p.w] = p.c; glo[y:y + p.h, x:x + p.w] = p.g
        self.col, self.glo = col.clip(0, 255).astype(np.uint8), glo.clip(0, 255).astype(np.uint8)
        self.quads = [(ni, cs, nor, spots[q], quads[q][3].w, quads[q][3].h) for q, (ni, cs, nor, p) in enumerate(quads)]
        self.size = size

    def write(self):
        self.bake()
        out = bytearray(b"KTM1") + struct.pack("<H", len(self.nodes))
        has = [i for i in range(len(self.nodes)) if self.nodes[i]["cubes"]]
        for i, n in enumerate(self.nodes):
            nm = n["name"].encode()
            out += struct.pack("<h10fHB", n["parent"], *[v / 16 for v in n["at"]], *n["rot"], 1, 1, 1, has.index(i) + 1 if i in has else 0, len(nm)) + nm
        out += struct.pack("<H", len(has))
        for i in has:
            P, U, N, T = [], [], [], []
            for ni, cs, nor, (x, y), w, h in self.quads:
                if ni != i: continue
                b = len(P)
                P += [[v / 16 for v in c] for c in cs]
                # a hair inside each region, so no neighbour's pixel bleeds in
                e = 0.02; s = self.size
                U += [[(x + e) / s, (y + e) / s], [(x + e) / s, (y + h - e) / s], [(x + w - e) / s, (y + h - e) / s], [(x + w - e) / s, (y + e) / s]]
                N += [nor] * 4
                T += [[b, b + 1, b + 2], [b, b + 2, b + 3]]
            P, U, N, T = np.array(P), np.array(U), np.array(N, float), np.array(T)
            lo = P.min(0); st = np.maximum((P.max(0) - lo) / 65535.0, 1e-12)
            out += struct.pack("<6f2I", *lo, *st, len(P), len(T))
            out += np.round((P - lo) / st).clip(0, 65535).astype("<u2").tobytes() + U.astype("<f4").tobytes()
            out += np.round(N * 127).astype(np.int8).tobytes() + T.astype("<u2").tobytes()
        out += struct.pack("<H", len(self.clips))
        for name, (sec, chans) in self.clips.items():
            nm = name.encode(); body = b""
            for key, keys in chans.items():
                node, what = key.rsplit("__", 1); ni = self.index(node); n = self.nodes[ni]
                ts = sorted(keys)
                path = {"move": 0, "turn": 1, "size": 2}[what]
                if what == "move": vs = [[(n["at"][k] + keys[t][k]) / 16 for k in range(3)] for t in ts]
                elif what == "turn": vs = [qmul(n["rot"], quat(*keys[t])) for t in ts]
                else: vs = [list(keys[t]) for t in ts]
                body += struct.pack("<HBH", ni, path, len(ts)) + np.array(ts, "<f4").tobytes() + np.array(vs, "<f4").tobytes()
            out += struct.pack("<B", len(nm)) + nm + struct.pack("<fH", sec, len(chans)) + body
        os.makedirs(f"{ROOT}/ktm", exist_ok=True); os.makedirs(f"{ROOT}/textures/ktm", exist_ok=True)
        open(f"{ROOT}/ktm/{self.name}.ktm", "wb").write(out)
        Image.fromarray(self.col).save(f"{ROOT}/textures/ktm/{self.name}.png", optimize=True)
        if self.glo[..., 3].any(): Image.fromarray(self.glo).save(f"{ROOT}/textures/ktm/{self.name}_e.png", optimize=True)
        print(f"{self.name}: {len(self.quads) // 6} cubes, {len(out) / 1024:.1f} KB, texture {self.size}")

    # ---- a look at it without the game

    def picture(self, size=360, yaw=-32, pitch=18, span=40, cy=16):
        W = []
        for n in self.nodes:
            M = np.eye(4); M[:3, :3] = mat3(n["rot"]); M[:3, 3] = n["at"]
            W.append(W[n["parent"]] @ M if n["parent"] >= 0 else M)
        ya, pa = math.radians(yaw), math.radians(pitch)
        Ry = np.array([[math.cos(ya), 0, math.sin(ya)], [0, 1, 0], [-math.sin(ya), 0, math.cos(ya)]])
        Rx = np.array([[1, 0, 0], [0, math.cos(pa), -math.sin(pa)], [0, math.sin(pa), math.cos(pa)]])
        V = Rx @ Ry
        img = np.full((size, size, 3), 46.0); zb = np.full((size, size), -1e9)
        L = np.array([0.35, 0.75, 0.55]); L /= np.linalg.norm(L)
        for ni, cs, nor, (tx, ty), w, h in self.quads:
            M = W[ni]; q = [(M @ np.array([*c, 1]))[:3] for c in cs]
            nn = V @ (M[:3, :3] @ np.array(nor, float))
            if nn[2] <= 0: continue
            s = [V @ (c - np.array([0, cy, 0])) for c in q]
            o, du, dv = s[0], s[3] - s[0], s[1] - s[0]  # tl, along the top, down the side
            k = size / span
            A = np.array([[du[0] * k, dv[0] * k], [-du[1] * k, -dv[1] * k]])
            if abs(np.linalg.det(A)) < 1e-9: continue
            I = np.linalg.inv(A); ox, oy = size / 2 + o[0] * k, size / 2 - o[1] * k
            xs = [size / 2 + c[0] * k for c in s]; ys = [size / 2 - c[1] * k for c in s]
            x0, x1, y0, y1 = max(0, int(min(xs))), min(size - 1, int(max(xs)) + 1), max(0, int(min(ys))), min(size - 1, int(max(ys)) + 1)
            if x1 < x0 or y1 < y0: continue
            X, Y = np.meshgrid(np.arange(x0, x1 + 1), np.arange(y0, y1 + 1))
            u = I[0, 0] * (X + .5 - ox) + I[0, 1] * (Y + .5 - oy); v = I[1, 0] * (X + .5 - ox) + I[1, 1] * (Y + .5 - oy)
            z = o[2] + du[2] * u + dv[2] * v
            ok = (u >= 0) & (u < 1) & (v >= 0) & (v < 1) & (z > zb[y0:y1 + 1, x0:x1 + 1])
            px, py = (tx + u * w).astype(int).clip(0, self.size - 1), (ty + v * h).astype(int).clip(0, self.size - 1)
            lit = 0.45 + 0.55 * max(0, float(nn @ (V @ L)))
            c = self.col[py, px, :3] * lit; g = self.glo[py, px]
            c = np.where(g[..., 3:] > 0, np.maximum(c, g[..., :3]), c)
            img[y0:y1 + 1, x0:x1 + 1][ok] = c[ok]; zb[y0:y1 + 1, x0:x1 + 1][ok] = z[ok]
        return Image.fromarray(img.clip(0, 255).astype(np.uint8))


def hash_(s):
    h = 2166136261
    for ch in s.encode(): h = (h ^ ch) * 16777619 & 0xffffffff
    return h


def quat(x, y, z):
    def ax(a, v):
        a = math.radians(a) / 2; return (v[0] * math.sin(a), v[1] * math.sin(a), v[2] * math.sin(a), math.cos(a))
    return qmul(qmul(ax(z, (0, 0, 1)), ax(y, (0, 1, 0))), ax(x, (1, 0, 0)))


def qmul(a, b):
    ax, ay, az, aw = a; bx, by, bz, bw = b
    return (aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx, aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz)


def mat3(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)], [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)], [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


# ---------------------------------------------------------------- the things

WALNUT, BRASS, IRON, TEAL, TEAL_HI = 0x4A2E1B, 0xA8843C, 0x3C3F45, 0x35D6C8, 0xB8FFF2
QMARK = ["0111110", "1100011", "1100011", "0000011", "0000110", "0001100", "0011000", "0011000", "0000000", "0011000", "0011000"]


def box():
    m = Model("kino_box")
    m.node("base"); B = lambda *a, **k: m.cube("base", *a, **k)
    w = wood(WALNUT, 3.4)

    def marks(*xs, y=5):
        def f(p):
            for x in xs: p.bits(int(x), y, QMARK, TEAL, TEAL)
        return f
    # four walls round a lit floor, so it is a box with an inside
    B((-14, 1, 6), (14, 10, 8), w, south=marks(8, 41, y=4))
    B((-14, 1, -4), (14, 10, -2), w)
    B((-14, 1, -2), (-12, 10, 6), w, west=marks(5, y=4)); B((12, 1, -2), (14, 10, 6), w, east=marks(5, y=4))
    B((-12, 1, -2), (12, 3, 6), lamp(0x1E8E88, TEAL))
    B((-15, 0, -5), (15, 1, 9), wood(0x33200F, 3))
    br = metal(BRASS)
    for x in (-15, 13):
        for z in (-4.6, 6.6): B((x, 0.5, z), (x + 2, 10.2, z + 2), br)
    for x in (-5.5, 4.5): B((x, 0.6, 7.6), (x + 1, 10.1, 8.6), metal(IRON, False)); B((x, 0.6, -4.6), (x + 1, 10.1, -3.6), metal(IRON, False))
    B((-14.5, 9, 7.5), (14.5, 10.1, 8.5), br); B((-14.5, 9, -4.5), (14.5, 10.1, -3.5), br)
    B((-14.5, 9, -4), (-13.5, 10.1, 8), br); B((13.5, 9, -4), (14.5, 10.1, 8), br)
    B((-2, 6.5, 8.2), (2, 9.6, 9.2), br, south=lambda p: p.rect(3, 2, 2, 3, 0x1A120A))
    for x in (-17, 15): B((x, 5, 0.5), (x + 2, 6.4, 3.5), metal(IRON, False))
    m.node("lid", at=(0, 10, -4)); L = lambda *a, **k: m.cube("lid", *a, **k)
    L((-14, 0, 0), (14, 3, 12), w, south=marks(24, y=-3), up=marks(8, 41, y=6), down=lambda p: (p.fill(0x2A1A0E), p.text("LUCKY", p.w // 2, 8, TEAL, TEAL, 2)))
    L((-12, 3, 1.5), (12, 4.2, 10.5), w, up=lambda p: (p.bits(20, 4, QMARK, TEAL, TEAL)))
    for x in (-15, 13): L((x, -0.2, -0.4), (x + 2, 3.5, 12.6), br)
    for x in (-5.5, 4.5): L((x, 0.4, -0.5), (x + 1, 4.6, 12.6), metal(IRON, False))
    L((-2, -2.2, 12), (2, 1.6, 13), br)
    m.clip("open", 0.5, lid__turn={0: (0, 0, 0), 0.22: (-96, 0, 0), 0.34: (-78, 0, 0), 0.5: (-84, 0, 0)}, base__size={0: (1, 1, 1), 0.06: (1.04, 0.92, 1.04), 0.2: (0.98, 1.05, 0.98), 0.36: (1, 1, 1)})
    m.clip("shut", 0.6, lid__turn={0: (-84, 0, 0), 0.08: (-90, 0, 0), 0.34: (0, 0, 0), 0.42: (-9, 0, 0), 0.52: (0, 0, 0)}, base__size={0.3: (1, 1, 1), 0.38: (1.05, 0.9, 1.05), 0.6: (1, 1, 1)})
    sh = {t * 0.05: (0, 0, 2.2 * (-1) ** t * min(1, t / 10)) for t in range(0, 21)}
    m.clip("shake", 1.0, base__turn=sh, lid__turn={t * 0.05: (-14 * (t % 2) * min(1, t / 10), 0, 2.2 * (-1) ** t * min(1, t / 10)) for t in range(0, 21)})
    return m


def doll():
    """The stitched zombie doll that means the box is leaving."""
    m = Model("kino_doll")
    skin, shirt = cloth(0x7C9A6A, 0x3A2A22), cloth(0x8C2F2A, 0xD8C08A)
    m.node("root"); m.node("body", "root", (0, 3.4, 0))
    m.cube("body", (-2.6, 0, -1.6), (2.6, 4.6, 1.6), shirt, south=lambda p: (p.rect(4, 1, 2, 8, 0xD8C08A), p.rect(2, 3, 6, 1, 0x3A2A22)))
    m.node("head", "body", (0, 4.6, 0))

    def face(p):
        p.rect(2, 4, 4, 4, 0x1A1A1A); p.rect(3, 5, 2, 2, 0xFF5038, 0xFF5038)
        p.rect(10, 5, 3, 3, 0xE8D8A0); p.rect(11, 6, 1, 1, 0x1A1A1A)
        p.rect(3, 10, 10, 2, 0x2A0F0C)
        for x in range(3, 13, 2): p.rect(x, 10, 1, 1, 0xE8E0C0); p.rect(x + 1, 11, 1, 1, 0xE8E0C0)
        for k in range(4): p.rect(8 + k, k, 1, 1, 0x3A2A22)
    m.cube("head", (-4, 0, -3), (4, 6.6, 3), skin, south=face)
    m.cube("head", (-4.8, 4.4, -1), (-3.6, 6.6, 1), skin); m.cube("head", (3.6, 4.8, -1), (4.8, 7, 1), skin)
    m.cube("head", (-4.2, 6, -3.2), (4.2, 7, 3.2), cloth(0x2E2A26)); m.cube("head", (-1, 7, -1), (0.4, 8.4, 0.4), cloth(0x2E2A26))
    for s, n in ((-1, "r"), (1, "l")):
        m.node("arm_" + n, "body", (s * 2.6, 4.2, 0), (0, 0, s * 22))
        x = (-1.8, 0) if s < 0 else (0, 1.8)
        m.cube("arm_" + n, (x[0], -4.2, -0.9), (x[1], 0.2, 0.9), shirt); m.cube("arm_" + n, (x[0], -5.4, -0.9), (x[1], -4.2, 0.9), skin)
        m.node("leg_" + n, "root", (s * 1.4, 3.4, 0)); m.cube("leg_" + n, (-1.1, -3.4, -1.1), (1.1, 0, 1.1), cloth(0x34405A, 0x9AA8C8))
    laugh = {k * 0.09: (-14 if k % 2 else 6, 0, 0) for k in range(12)}
    m.clip("laugh", 0.99, head__turn=laugh, body__move={k * 0.09: (0, 0.5 * (k % 2), 0) for k in range(12)},
           arm_r__turn={0: (0, 0, 0), 0.25: (0, 0, -100), 0.5: (0, 0, -70), 0.75: (0, 0, -105), 0.99: (0, 0, 0)}, arm_l__turn={0: (0, 0, 0), 0.25: (0, 0, 70), 0.5: (0, 0, 105), 0.75: (0, 0, 70), 0.99: (0, 0, 0)})
    return m


ICONS = {
    "second_wind": ["...111...", "..11111..", ".1111111.", "111111111", "...111...", "...111...", ".........", "...111...", "...111..."],
    "thick_hide": ["111111111", "1.......1", "1..111..1", "1..111..1", "1.......1", ".1.....1.", ".1.....1.", "..1...1..", "...111..."],
    "quick_hands": ["1...1....", "11..11...", ".11..11..", "..11..11.", "...11..11", "..11..11.", ".11..11..", "11..11...", "1...1...."],
    "twin_shot": [".1.....1.", "111...111", "111...111", "111...111", "111...111", ".........", "111...111", "111...111", "111...111"],
    "third_arm": ["1...1...1", "1...1...1", "11..1..11", ".11.1.11.", "..11111..", "...111...", "...111...", "...111...", "..11111.."],
}
PERKS = {  # body, trim, light, lines of the sign
    "second_wind": (0x2C5A78, 0xC9D6DC, 0x6FE4FF, ("SECOND", "WIND")),
    "thick_hide": (0x7A2420, 0xC9A55A, 0xFF7A4A, ("THICK", "HIDE")),
    "quick_hands": (0x2F6A3A, 0xD8D2B0, 0x8CFF7A, ("QUICK", "HANDS")),
    "twin_shot": (0xA8741E, 0x5A3A1A, 0xFFD45A, ("TWIN", "SHOT")),
    "third_arm": (0x55356E, 0xB89A5A, 0xD58CFF, ("THIRD", "ARM")),
}


def perk(pid):
    body, trim, light, words = PERKS[pid]
    m = Model("kino_perk_" + pid); m.node("body")
    C = lambda *a, **k: m.cube("body", *a, **k)
    enamel, tr = paintwork(body, trim), metal(trim)
    dark = int(sum(int(v * 0.55) << s for v, s in zip(rgb(body), (16, 8, 0))))

    def front(p):
        p.rect(4, 4, p.w - 8, 18, 0x120E0C); p.rect(5, 5, p.w - 10, 16, 0x1E1814)  # the window, bottles in it
        for k in range(4):
            x = 6 + k * 4
            if x + 3 > p.w - 5: break
            p.rect(x + 1, 8, 1, 3, 0xE8E0C0); p.rect(x, 11, 3, 8, light, light); p.rect(x, 14, 3, 2, 0xF4EEDC)
        p.rect(4, 26, 8, 10, dark); p.rect(5, 27, 6, 5, 0x18120E); p.rect(6, 28, 4, 1, light, light)  # the tray
        p.rect(p.w - 10, 26, 6, 10, trim); p.rect(p.w - 8, 28, 2, 4, 0x18120E); p.rect(p.w - 8, 33, 2, 2, 0xD04030, 0xD04030)

    def side(p):
        p.rect(4, 4, p.w - 8, p.h - 8, dark)
        p.bits(p.w // 2 - 9, p.h // 2 - 9, ICONS[pid], trim, None, 2)

    def back(p):
        for y in range(6, p.h - 6, 3): p.rect(5, y, p.w - 10, 1, 0x14100E)
    C((-7.5, 1.5, -6.5), (7.5, 24, 6), enamel, south=front, east=side, west=side, north=back)
    C((-8, 0, -7), (8, 1.5, 6.6), metal(IRON)); C((-8, 23.4, -7), (8, 24.8, 7), tr)
    for x in (-8, 7): C((x, 1.5, 5.4), (x + 1, 23.4, 6.6), tr)

    def sign(p):
        p.rect(1, 1, p.w - 2, p.h - 2, 0x17110E)
        for k, w in enumerate(words): p.text(w, p.w // 2, 3 + k * 7, light, light)
    C((-7.8, 24.8, 1), (7.8, 33, 7.4), enamel, south=sign)
    C((-7.8, 24.8, -6), (7.8, 30, 1), enamel)
    for k in range(6): C((-7.2 + k * 2.6, 33, 5.6), (-6 + k * 2.6, 34.2, 6.8), lamp(light, 0xFFFFFF))
    # each its own crown, and it moves when the power is on
    if pid == "second_wind":  # a fan
        C((-1, 30, -4), (1, 36, -2), tr); m.node("crown", "body", (0, 37, -2))
        m.cube("crown", (-1.5, -1.5, -1), (1.5, 1.5, 1.4), metal(trim))
        for k in range(4):
            m.node(f"blade{k}", "crown", (0, 0, 0), (0, 0, 90 * k)); m.cube(f"blade{k}", (-1.4, 1.2, -0.3), (1.8, 6, 0.4), paintwork(0xD6E6EA, light))
        m.clip("on", 1.2, crown__turn={0: (0, 0, 0), 0.3: (0, 0, -90), 0.6: (0, 0, -180), 0.9: (0, 0, -270), 1.2: (0, 0, -360)})
    elif pid == "thick_hide":  # a shield with horns that beats like a chest
        m.node("crown", "body", (0, 33, 2))
        m.cube("crown", (-4.5, 0, -1), (4.5, 8, 1), metal(0x8A3A2C), south=lambda p: (p.rect(2, 2, p.w - 4, p.h - 4, dark), p.bits(5, 4, ICONS[pid], light, light)))
        for s in (-1, 1):
            m.cube("crown", (min(s * 4.5, s * 8), 5, -0.8), (max(s * 4.5, s * 8), 7, 0.8), flat(0xE4D8B4)); m.cube("crown", (min(s * 6.4, s * 8), 7, -0.8), (max(s * 6.4, s * 8), 10, 0.8), flat(0xF2E8CC))
        m.clip("on", 1.1, crown__size={0: (1, 1, 1), 0.12: (1.12, 1.12, 1.12), 0.26: (1, 1, 1), 0.38: (1.07, 1.07, 1.07), 0.55: (1, 1, 1), 1.1: (1, 1, 1)})
    elif pid == "quick_hands":  # a clock running fast
        m.node("crown", "body", (0, 37, 2))
        m.cube("crown", (-4.5, -4, -1), (4.5, 4, 1), tr, south=lambda p: (p.rect(2, 2, p.w - 4, p.h - 4, 0xF0EBD2, None), [p.rect(x, y, 1, 1, 0x2A221A) for x, y in ((p.w // 2, 3), (p.w // 2, p.h - 4), (3, p.h // 2), (p.w - 4, p.h // 2))]))
        for s in (-1, 1): m.cube("crown", (s * 3 - 1, 4, -1), (s * 3 + 1, 6, 1), metal(trim))
        m.node("hand_a", "crown", (0, 0, 1.2)); m.cube("hand_a", (-0.4, -0.4, 0), (0.4, 3.2, 0.4), lamp(light)); m.node("hand_b", "crown", (0, 0, 1.6)); m.cube("hand_b", (-0.4, -0.4, 0), (0.4, 2.2, 0.4), flat(0x1C1612))
        m.clip("on", 2.0, hand_a__turn={k * 0.125: (0, 0, -90 * k) for k in range(17)}, hand_b__turn={k * 0.5: (0, 0, -90 * k) for k in range(5)})
    elif pid == "twin_shot":  # two big rounds that kick in turn
        for k, s in enumerate((-1, 1)):
            n = m.node(f"round{k}", "body", (s * 3.4, 33, 0))
            m.cube(n, (-2, 0, -2), (2, 5, 2), metal(0xD8A848)); m.cube(n, (-1.6, 5, -1.6), (1.6, 7, 1.6), metal(0xA85A34, False)); m.cube(n, (-0.9, 7, -0.9), (0.9, 8.4, 0.9), metal(0xA85A34, False)); m.cube(n, (-2.2, 0, -2.2), (2.2, 0.8, 2.2), lamp(light))
        m.clip("on", 1.4, round0__move={0: (0, 0, 0), 0.06: (0, 2.4, 0), 0.3: (0, 0, 0), 1.4: (0, 0, 0)}, round1__move={0: (0, 0, 0), 0.16: (0, 0, 0), 0.22: (0, 2.4, 0), 0.46: (0, 0, 0), 1.4: (0, 0, 0)})
    else:  # a jointed arm that waves a bottle
        m.node("crown", "body", (4, 30, -3)); m.cube("crown", (-1.6, -0.5, -1.6), (1.6, 1.6, 1.6), tr); m.cube("crown", (-0.9, 1, -0.9), (0.9, 7, 0.9), metal(0x8C8F96))
        m.node("elbow", "crown", (0, 7, 0), (0, 0, 70)); m.cube("elbow", (-1.3, -1.3, -1.3), (1.3, 1.3, 1.3), tr); m.cube("elbow", (-0.8, 1, -0.8), (0.8, 6, 0.8), metal(0x8C8F96))
        m.node("hand", "elbow", (0, 6, 0), (0, 0, -60)); m.cube("hand", (-1.6, 0, -1.2), (1.6, 1, 1.2), tr)
        for x in (-1.6, 0.9): m.cube("hand", (x, 1, -0.5), (x + 0.7, 3, 0.5), metal(0x8C8F96, False))
        m.cube("hand", (-0.8, 0.8, -0.8), (0.8, 3.6, 0.8), lamp(light)); m.cube("hand", (-0.4, 3.6, -0.4), (0.4, 5, 0.4), flat(0xE8E0C0))
        m.clip("on", 2.4, crown__turn={0: (0, 0, 0), 0.6: (0, 24, 6), 1.2: (0, 0, 0), 1.8: (0, -24, -6), 2.4: (0, 0, 0)}, elbow__turn={0: (0, 0, 0), 0.4: (0, 0, -24), 0.8: (0, 0, 10), 1.2: (0, 0, -24), 1.6: (0, 0, 10), 2.4: (0, 0, 0)})
    return m


def forge():
    """The upgrade machine: a press on an anvil table between two cogs, with a lit core."""
    m = Model("kino_forge"); m.node("body"); C = lambda *a, **k: m.cube("body", *a, **k)
    steel, cop, hot = metal(0x4C5058), metal(0xB06A3C), 0xFF9A3C
    C((-13, 0, -7), (13, 2, 7), steel); C((-10, 2, -6), (10, 9, 6), metal(0x565B64), south=lambda p: (p.rect(10, 3, p.w - 20, 8, 0x1A1412), p.text("FORGE", p.w // 2, 4, hot, hot)))
    C((-11, 9, -6.6), (11, 11.4, 6.6), cop); C((-5, 11.4, -3), (5, 13, 4), metal(0x2E3138), up=lambda p: p.rect(3, 3, p.w - 6, p.h - 6, 0x6A2A10, hot))
    for x in (-11, 8): C((x, 11.4, -6), (x + 3, 33, -2), steel); C((x + 0.5, 14, -2.2), (x + 2.5, 30, -1.4), lamp(hot, 0xFFE0A0))
    C((-12, 33, -6.6), (12, 38, 0), metal(0x565B64), south=lambda p: [p.rect(x, 3, 3, 3, hot, hot) for x in range(5, p.w - 5, 7)])
    C((-8, 11.4, -6), (8, 33, -5), metal(0x3A3D44), south=lambda p: (p.rect(8, 8, p.w - 16, 22, 0x2A1208), p.bits(p.w // 2 - 9, 10, ["....1....", "...111...", "..11111..", ".111.111.", "111...111", "..11111..", ".111.111.", "111...111", "1.......1"], hot, hot, 2)))
    C((-6, 38, -5), (-3, 43, -2), cop); C((3, 38, -5), (5, 41, -3), cop)
    m.node("press", "body", (0, 26, 0)); m.cube("press", (-1.5, 3, -2), (1.5, 9, 1), metal(0xB8BCC4)); m.cube("press", (-4.5, 0, -3), (4.5, 3, 3), metal(0x2E3138), down=lambda p: p.rect(3, 3, p.w - 6, p.h - 6, hot, hot))
    for s, n, r in ((-1, "cog_a", 6), (1, "cog_b", 6)):
        m.node(n, "body", (s * 13.6, 20, -4))
        m.cube(n, (-1, -3.6, -3.6), (1, 3.6, 3.6), cop)
        for k in range(8):
            t = f"{n}_{k}"; m.node(t, n, (0, 0, 0), (45 * k, 0, 0)); m.cube(t, (-0.9, 3, -1), (0.9, r, 1), cop)
        m.cube(n, (-1.5, -1.2, -1.2), (1.5, 1.2, 1.2), metal(0xD8C08A))
    spin = lambda s: {k * 0.5: (90 * k * s, 0, 0) for k in range(5)}
    m.clip("on", 2.0, cog_a__turn=spin(1), cog_b__turn=spin(-1), press__move={0: (0, 0, 0), 1.3: (0, 0, 0), 1.42: (0, -12.4, 0), 1.56: (0, -11.4, 0), 1.62: (0, -12.4, 0), 2.0: (0, 0, 0)})
    return m


def turret():
    m = Model("kino_turret"); gm, br = metal(0x3E443C), metal(0xB08A3E)
    m.node("stand"); S = lambda *a, **k: m.cube("stand", *a, **k)
    S((-2, 1, -2), (2, 10, 2), gm); S((-3, 9, -3), (3, 11, 3), br)
    for k in range(3):
        n = m.node(f"leg{k}", "stand", (0, 6, 0), (0, 120 * k, 0)); q = m.node(f"foot{k}", n, (0, 0, 0), (-38, 0, 0)); m.cube(q, (-0.9, -8.5, -0.9), (0.9, 0, 0.9), gm)
    b = Model("kino_turret_gun"); b.node("root"); b.node("gun", "root", (0, 0, 0)); G = lambda *a, **k: b.cube("gun", *a, **k)
    G((-3, 0, -5), (3, 5, 4), gm, up=lambda p: p.rect(3, 4, p.w - 6, 2, 0xFFB84A, 0xFFB84A)); G((-3.6, 1, -3), (-3, 4, 2), br); G((3, 0.6, -4), (6, 5.4, 1.6), metal(0x556048)); G((-2, 5, -3), (2, 6.4, 1), br)
    G((-1, 1.4, -8), (1, 3.2, -5), metal(0x5A4630)); G((-2.8, 0.6, -9), (-1.6, 4, -8), metal(0x5A4630)); G((1.6, 0.6, -9), (2.8, 4, -8), metal(0x5A4630))
    G((-0.4, 6.4, 0), (0.4, 7.6, 0.8), lamp(0xFF4A30))
    b.node("barrels", "gun", (0, 2.6, 4))
    for k in range(4):
        t = b.node(f"bar{k}", "barrels", (0, 0, 0), (0, 0, 90 * k)); b.cube(t, (-0.6, 0.9, 0), (0.6, 2.1, 12), metal(0x2C3034, False))
    for z in (4, 10.4): b.cube("barrels", (-2, -2, z), (2, 2, z + 1), br)
    b.clip("fire", 0.2, barrels__turn={0: (0, 0, 0), 0.1: (0, 0, 180), 0.2: (0, 0, 360)}, gun__move={0: (0, 0, 0), 0.04: (0, 0, -1.2), 0.1: (0, 0, 0), 0.14: (0, 0, -1.0), 0.2: (0, 0, 0)})
    return m, b


def rack():
    """The board a wall gun hangs on, chalk marks and two pegs. Front +z; the board's back is at z 0."""
    m = Model("kino_rack"); m.node("body"); C = lambda *a, **k: m.cube("body", *a, **k)

    def chalk(p):
        p.rect(3, 3, p.w - 6, 1, 0xCFC8B0); p.rect(3, p.h - 4, p.w - 6, 1, 0xCFC8B0); p.rect(3, 3, 1, p.h - 6, 0xCFC8B0); p.rect(p.w - 4, 3, 1, p.h - 6, 0xCFC8B0)
        m_ = p.rng.random((p.h, p.w)) < 0.16; p.c[m_, :3] *= 0.8
    C((-12, -5.5, 0), (12, 5.5, 1), wood(0x3A2A1C, 3.4), south=chalk)
    for x in (-12.4, 11.4): C((x, -6, 0), (x + 1, 6, 1.5), metal(0x7A6A48, False))
    for x in (-6, 5): C((x, -2.6, 1), (x + 1, -1.6, 3.4), metal(0x7A6A48, False))
    for x in (-11, 10): C((x, 4, 1), (x + 1, 5, 1.8), lamp(0xFFD98A))
    return m


def icons():
    """The machines' badges for the screen: 16 by 16, our colours."""
    os.makedirs(f"{ROOT}/textures/gui/kino", exist_ok=True)
    for pid, (body, trim, light, _) in PERKS.items():
        a = np.zeros((16, 16, 4), np.uint8)
        for y in range(16):
            for x in range(16):
                c = min(x, 15 - x) + min(y, 15 - y)
                if c < 2: continue
                edge = c == 2 or x in (0, 15) or y in (0, 15)
                a[y, x] = [*(rgb(trim) if edge else rgb(body) * (1.15 - y * 0.03)).clip(0, 255).astype(int), 255]
        for j, r in enumerate(ICONS[pid]):
            for i, ch in enumerate(r):
                if ch == "1": a[j + 3, i + 3] = [*rgb(light).astype(int), 255]
        Image.fromarray(a).save(f"{ROOT}/textures/gui/kino/{pid}.png")


def beam():
    """The light out of the open box: bright at the foot, gone at the top, in steps of a pixel."""
    a = np.zeros((32, 16, 4)); rng = np.random.default_rng(5)
    for y in range(32):
        for x in range(16):
            k = (y + 1) / 32; e = 1 - abs(x - 7.5) / 8
            v = k ** 1.6 * min(1, e * 1.6) * (0.8 + 0.2 * rng.random())
            a[y, x] = [70 + 150 * v, 225 + 30 * v, 215 + 30 * v, 190 * v]
    Image.fromarray(a.clip(0, 255).astype(np.uint8)).save(f"{ROOT}/textures/ktm/kino_beam.png")


if __name__ == "__main__":
    os.makedirs(f"{ROOT}/textures/ktm", exist_ok=True)
    ms = [box(), doll(), *[perk(p) for p in PERKS], forge(), *turret(), rack()]
    for m in ms: m.write()
    icons(); beam()
    if "--sheet" in sys.argv:
        S = 250; n = len(ms); im = Image.new("RGB", (S * 6, S * 2))
        for k, m in enumerate(ms):
            span, cy = {"kino_box": (40, 7), "kino_doll": (20, 9), "kino_rack": (30, 0), "kino_turret": (24, 6), "kino_turret_gun": (28, 3)}.get(m.name, (54, 21))
            im.paste(m.picture(S, span=span, cy=cy), (k % 6 * S, k // 6 * S))
        im.save(sys.argv[sys.argv.index("--sheet") + 1])
