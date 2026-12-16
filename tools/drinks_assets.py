"""TOOLKIT drinks: the six drink bottles, their empties, the coin and the vending machine, all as boxes with painted faces.

Run:  python tools/drinks_assets.py            (writes every model, item file and texture)
      python tools/drinks_assets.py --preview  (also draws the six bottles side by side, as an isometric picture,
                                                 into handovers/open/shots/toolkit/bottles_six_preview.png)

Every model is cuboids only (J, 9 Dec: blocky and textured, never smooth): detail comes from small boxes and pixel
shading. Each box has a material that paints each of its faces as seen from outside, top up; the faces are packed into
one texture per model and the model's UVs point at them exactly (26.x: north u=16-x v=16-y, south u=x v=16-y,
west u=z v=16-y, east u=16-z v=16-y, up u=x v=z, down u=x v=16-z). Bottles are painted at 4 texels a unit, the machine
at 2. Glass is see-through (alpha about 0.4) with highlight streaks; the liquid inside is its own box, drawn first.
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.normpath(os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring"))
SHOTS = r"C:\Users\Josh\Downloads\New folder\handovers\open\shots\toolkit"
DIRS = ("north", "south", "east", "west", "up", "down")
NORMAL = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}


def hx(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)])


# ---- boxes and faces ------------------------------------------------------------------------------------------------

class Box:
    """A cuboid from f to t (model units), painted by mat. skip: faces never seen. rot: (axis, angle, origin)."""

    def __init__(self, name, f, t, mat, skip="", rot=None, light=0, shade=True, glass=False):
        self.name, self.f, self.t, self.mat = name, np.array(f, float), np.array(t, float), mat
        self.skip = set(skip.split())
        self.rot, self.light, self.shade = rot, light, shade
        self.glass = glass or getattr(mat, "glass", False)

    def faces(self):
        return [d for d in DIRS if d not in self.skip]


class Ctx:
    """One face's pixels: where each one is in the model (X, Y, Z), its column and row, u/v across it 0..1."""

    def __init__(self, box, d, R, rng):
        x0, y0, z0 = box.f
        x1, y1, z1 = box.t
        if d in ("north", "south"):
            w, h = (x1 - x0), (y1 - y0)
        elif d in ("east", "west"):
            w, h = (z1 - z0), (y1 - y0)
        else:
            w, h = (x1 - x0), (z1 - z0)
        self.w, self.h = max(1, int(round(w * R))), max(1, int(round(h * R)))
        i = (np.arange(self.w) + 0.5) / R
        j = (np.arange(self.h) + 0.5) / R
        I, J = np.meshgrid(i, j)
        full = lambda v: np.full(I.shape, float(v))
        if d == "north":
            X, Y, Z = x1 - I, y1 - J, full(z0)
        elif d == "south":
            X, Y, Z = x0 + I, y1 - J, full(z1)
        elif d == "west":
            X, Y, Z = full(x0), y1 - J, z0 + I
        elif d == "east":
            X, Y, Z = full(x1), y1 - J, z1 - I
        elif d == "up":
            X, Y, Z = x0 + I, full(y1), z0 + J
        else:
            X, Y, Z = x0 + I, full(y0), z1 - J
        self.X, self.Y, self.Z = X, Y, Z
        self.col, self.row = np.meshgrid(np.arange(self.w), np.arange(self.h))
        self.u = (self.col + 0.5) / self.w
        self.v = (self.row + 0.5) / self.h
        self.d, self.box, self.R, self.rng = d, box, R, rng
        self.side = d not in ("up", "down")

    def blank(self, c, a=1.0):
        out = np.zeros((self.h, self.w, 4))
        out[..., :3] = c
        out[..., 3] = a
        return out

    def rect(self, x=None, y=None, z=None):
        """Pixels whose model point lies in the given ranges."""
        m = np.ones(self.X.shape, bool)
        for arr, r in ((self.X, x), (self.Y, y), (self.Z, z)):
            if r is not None:
                m &= (arr >= r[0]) & (arr < r[1])
        return m

    def noise(self, amt):
        return 1 + self.rng.normal(0, amt, self.X.shape)


def put(out, mask, c, a=None):
    out[mask, :3] = c
    if a is not None:
        out[mask, 3] = a


def mix(out, mask, c, k, a=None):
    out[mask, :3] = out[mask, :3] * (1 - k) + np.array(c) * k
    if a is not None:
        out[mask, 3] = a


# ---- pixel font ------------------------------------------------------------------------------------------------------

FONT = {
    "A": ["010", "101", "111", "101", "101"], "B": ["110", "101", "110", "101", "110"], "C": ["011", "100", "100", "100", "011"],
    "D": ["110", "101", "101", "101", "110"], "E": ["111", "100", "110", "100", "111"], "F": ["111", "100", "110", "100", "100"],
    "G": ["011", "100", "101", "101", "011"], "H": ["101", "101", "111", "101", "101"], "I": ["111", "010", "010", "010", "111"],
    "K": ["101", "101", "110", "101", "101"], "L": ["100", "100", "100", "100", "111"], "M": ["10001", "11011", "10101", "10001", "10001"],
    "N": ["1001", "1101", "1011", "1001", "1001"], "O": ["010", "101", "101", "101", "010"], "P": ["110", "101", "110", "100", "100"],
    "R": ["110", "101", "110", "101", "101"], "S": ["011", "100", "010", "001", "110"], "T": ["111", "010", "010", "010", "010"],
    "U": ["101", "101", "101", "101", "111"], "V": ["101", "101", "101", "101", "010"], "W": ["10001", "10001", "10101", "11011", "10001"],
    "X": ["101", "101", "010", "101", "101"], "Y": ["101", "101", "010", "010", "010"], "Z": ["111", "001", "010", "100", "111"],
    "0": ["111", "101", "101", "101", "111"], "1": ["010", "110", "010", "010", "111"], "2": ["110", "001", "010", "100", "111"],
    "3": ["110", "001", "010", "001", "110"], "4": ["101", "101", "111", "001", "001"], "5": ["111", "100", "110", "001", "110"],
    "6": ["011", "100", "110", "101", "010"], "%": ["101", "001", "010", "100", "101"], "-": ["000", "000", "111", "000", "000"],
    " ": ["0", "0", "0", "0", "0"], ".": ["0", "0", "0", "0", "1"], "+": ["000", "010", "111", "010", "000"],
}


def text_width(s):
    return sum(len(FONT[c][0]) + 1 for c in s) - 1


def text(ctx, out, s, left, top, px, c, a=None):
    """Writes s on a side face in model units: left edge (as seen from outside) and top edge, px units a font pixel."""
    sx = {"north": -1, "south": 1, "east": -1, "west": 1}[ctx.d]
    horiz = ctx.X if ctx.d in ("north", "south") else ctx.Z
    at = 0
    for ch in s:
        g = FONT[ch]
        for gy, rowbits in enumerate(g):
            for gx, bit in enumerate(rowbits):
                if bit != "1":
                    continue
                a0 = left + sx * (at + gx) * px
                a1 = a0 + sx * px
                lo, hi = min(a0, a1), max(a0, a1)
                m = (horiz >= lo) & (horiz < hi) & (ctx.Y <= top - gy * px) & (ctx.Y > top - (gy + 1) * px)
                put(out, m, c, a)
        at += len(g[0]) + 1


def shape(ctx, out, rows, left, top, px, colors):
    """A little picture on a side face: rows of characters, each a key into colors (space = leave)."""
    sx = {"north": -1, "south": 1, "east": -1, "west": 1}[ctx.d]
    horiz = ctx.X if ctx.d in ("north", "south") else ctx.Z
    for gy, r in enumerate(rows):
        for gx, ch in enumerate(r):
            if ch == " " or ch not in colors:
                continue
            a0 = left + sx * gx * px
            a1 = a0 + sx * px
            lo, hi = min(a0, a1), max(a0, a1)
            m = (horiz >= lo) & (horiz < hi) & (ctx.Y <= top - gy * px) & (ctx.Y > top - (gy + 1) * px)
            put(out, m, colors[ch], 1.0)


def shape_up(ctx, out, rows, x0, z0, px, colors):
    """A little picture on an up face: column = +x, row = +z."""
    for gz, r in enumerate(rows):
        for gx, ch in enumerate(r):
            if ch == " " or ch not in colors:
                continue
            m = (ctx.X >= x0 + gx * px) & (ctx.X < x0 + (gx + 1) * px) & (ctx.Z >= z0 + gz * px) & (ctx.Z < z0 + (gz + 1) * px)
            put(out, m, colors[ch], 1.0)


# ---- materials ---------------------------------------------------------------------------------------------------------

class Mat:
    glass = False
    edge = 0.78

    def __init__(self, decal=None):
        self.decal = decal

    def paint(self, ctx):
        out = self.base(ctx)
        if self.decal:
            self.decal(ctx, out)
        return out

    def base(self, ctx):
        raise NotImplementedError


class Paint(Mat):
    """Painted or plain stuff: a colour, a little grain, lighter at the top."""

    def __init__(self, c, grain=0.035, grad=0.10, decal=None, edge=0.78):
        super().__init__(decal)
        self.c, self.grain, self.grad, self.edge = hx(c) if isinstance(c, str) else np.array(c), grain, grad, edge

    def base(self, ctx):
        out = ctx.blank(self.c)
        k = ctx.noise(self.grain)
        if ctx.side:
            k *= 1 + self.grad * (0.5 - ctx.v)
        out[..., :3] *= k[..., None]
        return out


class Metal(Mat):
    """Brushed metal: streaks along the brushing, a soft sheen band, darker toward the bottom."""

    def __init__(self, c, streak=0.10, sheen=0.22, decal=None, edge=0.72):
        super().__init__(decal)
        self.c, self.streak, self.sheen, self.edge = hx(c), streak, sheen, edge

    def base(self, ctx):
        out = ctx.blank(self.c)
        rng = ctx.rng
        if ctx.side:
            lines = rng.normal(0, self.streak, ctx.w)[None, :] * np.ones((ctx.h, 1))
            band = self.sheen * np.exp(-((ctx.u - 0.3) / 0.16) ** 2)
            k = 1 + lines + band + 0.12 * (0.5 - ctx.v)
        else:
            lines = rng.normal(0, self.streak, ctx.h)[:, None] * np.ones((1, ctx.w))
            k = 1.08 + lines + 0.6 * self.sheen * np.exp(-((ctx.u - 0.35) / 0.25) ** 2)
        out[..., :3] *= (k * ctx.noise(0.02))[..., None]
        return out


class Glass(Mat):
    """See-through glass with a bright streak a quarter across and a thin one near the far edge; rims are thicker."""
    glass = True

    def __init__(self, c, a=0.4, decal=None, s1=(0.16, 0.30), s2=(0.74, 0.80)):
        super().__init__(decal)
        self.c, self.a, self.s1, self.s2 = hx(c), a, s1, s2

    def base(self, ctx):
        out = ctx.blank(self.c, self.a)
        out[..., :3] *= ctx.noise(0.03)[..., None]
        if ctx.side:
            s1 = (ctx.u > self.s1[0]) & (ctx.u < self.s1[1])
            s2 = (ctx.u > self.s2[0]) & (ctx.u < self.s2[1])
            mix(out, s1, (1, 1, 1), 0.55, min(1, self.a + 0.4))
            mix(out, s2, (1, 1, 1), 0.35, min(1, self.a + 0.22))
            top = ctx.row == 0
            mix(out, top, (1, 1, 1), 0.3, min(1, self.a + 0.3))
        else:
            mix(out, (ctx.u > 0.2) & (ctx.u < 0.35), (1, 1, 1), 0.35, min(1, self.a + 0.2))
        return out


class Liquid(Mat):
    """A drink seen through glass: darker at the bottom, a lighter surface, small bubbles."""

    def __init__(self, c, glow=False, bubbles=0.05, decal=None):
        super().__init__(decal)
        self.c, self.glow, self.bubbles = hx(c), glow, bubbles
        self.edge = 0.9 if glow else 0.82

    def base(self, ctx):
        out = ctx.blank(self.c)
        b = ctx.box
        if ctx.side:
            f = (ctx.Y - b.f[1]) / max(0.01, b.t[1] - b.f[1])
            k = 0.62 + 0.5 * f
            if self.glow:
                k = 0.85 + 0.3 * f + 0.25 * np.exp(-((ctx.u - 0.5) / 0.22) ** 2)
            out[..., :3] *= k[..., None]
            mix(out, ctx.row == 0, (1, 1, 1), 0.35)
        else:
            out[..., :3] *= 1.15
            ring = (ctx.row == 0) | (ctx.col == 0) | (ctx.row == ctx.h - 1) | (ctx.col == ctx.w - 1)
            mix(out, ring, (1, 1, 1), 0.3)
        bub = ctx.rng.random(ctx.X.shape) < self.bubbles
        mix(out, bub, (1, 1, 1), 0.55)
        out[..., :3] = np.clip(out[..., :3], 0, 1)
        return out


class Cork(Mat):
    def __init__(self, decal=None):
        super().__init__(decal)
        self.edge = 0.8

    def base(self, ctx):
        out = ctx.blank(hx("#c89a5e"))
        out[..., :3] *= ctx.noise(0.08)[..., None]
        pores = ctx.rng.random(ctx.X.shape) < 0.12
        mix(out, pores, hx("#6e4a24"), 0.7)
        light = ctx.rng.random(ctx.X.shape) < 0.06
        mix(out, light, hx("#ecd3a2"), 0.6)
        return out


class Wax(Mat):
    """Glossy sealing wax: deep, with a hot highlight in the top corner."""

    def __init__(self, c="#a3101f", decal=None):
        super().__init__(decal)
        self.c = hx(c)
        self.edge = 0.7

    def base(self, ctx):
        out = ctx.blank(self.c)
        out[..., :3] *= (ctx.noise(0.05) * (1.1 - 0.25 * ctx.v))[..., None]
        hot = (ctx.u < 0.35) & (ctx.v < 0.35) & (ctx.rng.random(ctx.X.shape) < 0.6)
        mix(out, hot, hx("#ff8a8a"), 0.5)
        return out


class Leather(Mat):
    """Leather with a stitched seam one texel in from each edge."""

    def __init__(self, c="#5b3a22", decal=None):
        super().__init__(decal)
        self.c = hx(c)
        self.edge = 0.65

    def base(self, ctx):
        out = ctx.blank(self.c)
        out[..., :3] *= ctx.noise(0.07)[..., None]
        grain = ctx.rng.random(ctx.X.shape) < 0.1
        mix(out, grain, hx("#3a2414"), 0.6)
        if ctx.side:
            seam = ((ctx.row == 1) | (ctx.row == ctx.h - 2)) & (ctx.col % 3 != 0)
            put(out, seam, hx("#e9d4a8"))
        return out


# ---- packing and writing -----------------------------------------------------------------------------------------------

def edge_dark(img, mat):
    """1 texel darker edges for readability; on glass the rim is thicker and more solid."""
    h, w = img.shape[:2]
    m = np.zeros((h, w), bool)
    m[0, :] = m[-1, :] = m[:, 0] = m[:, -1] = True
    if getattr(mat, "glass", False):
        img[m, :3] *= 0.82
        img[m, 3] = np.maximum(img[m, 3], min(1, mat.a + 0.25))
    elif h > 1 and w > 1:
        img[m, :3] *= mat.edge


def build(boxes, R, seed=7):
    """Paints every face and packs them: returns the texture and, per box, per face, its texel rectangle."""
    rng = np.random.default_rng(seed)
    pieces = []
    for bi, b in enumerate(boxes):
        for d in b.faces():
            ctx = Ctx(b, d, R, rng)
            img = b.mat.paint(ctx)
            edge_dark(img, b.mat)
            pieces.append((bi, d, np.clip(img, 0, 1)))
    # Shelf packing, tallest first, into the smallest square power of two that fits.
    order = sorted(range(len(pieces)), key=lambda i: (-pieces[i][2].shape[0], -pieces[i][2].shape[1]))
    size = 16
    while True:
        place, x, y, shelf, ok = {}, 0, 0, 0, True
        for i in order:
            h, w = pieces[i][2].shape[:2]
            if w > size:
                ok = False
                break
            if x + w > size:
                x, y, shelf = 0, y + shelf, 0
            if y + h > size:
                ok = False
                break
            place[i] = (x, y)
            x += w
            shelf = max(shelf, h)
        if ok:
            break
        size *= 2
    tex = np.zeros((size, size, 4))
    rects = {}
    for i, (bi, d, img) in enumerate(pieces):
        x, y = place[i]
        h, w = img.shape[:2]
        tex[y:y + h, x:x + w] = img
        rects[(bi, d)] = (x, y, x + w, y + h)
    return tex, size, rects


def save_png(tex, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray((np.clip(tex, 0, 1) * 255 + 0.5).astype(np.uint8), "RGBA").save(path)


def r4(v):
    return round(float(v), 4)


def elements(boxes, size, rects, tex_key=lambda b: "#t", dy=0.0, only=None):
    els = []
    for bi, b in enumerate(boxes):
        if only is not None and bi not in only:
            continue
        faces = {}
        for d in b.faces():
            x0, y0, x1, y1 = rects[(bi, d)]
            k = 16.0 / size
            faces[d] = {"uv": [r4(x0 * k), r4(y0 * k), r4(x1 * k), r4(y1 * k)], "texture": tex_key(b)}
        e = {"name": b.name, "from": [r4(v) for v in (b.f + [0, dy, 0])], "to": [r4(v) for v in (b.t + [0, dy, 0])], "faces": faces}
        if b.rot:
            ax, ang, org = b.rot
            e["rotation"] = {"angle": ang, "axis": ax, "origin": [r4(v) for v in (np.array(org, float) + [0, dy, 0])]}
        if b.light:
            e["light_emission"] = b.light
        if not b.shade:
            e["shade"] = False
        els.append(e)
    return els


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent="\t")
        f.write("\n")


def bounds(boxes):
    lo = np.min([b.f for b in boxes], axis=0)
    hi = np.max([b.t for b in boxes], axis=0)
    return lo, hi


def item_display(boxes, kind="bottle"):
    lo, hi = bounds(boxes)
    H, W = hi[1] - lo[1], max(hi[0] - lo[0], hi[2] - lo[2])
    cy = (lo[1] + hi[1]) / 2
    if kind == "coin":
        return {
            "gui": {"rotation": [15, -25, 0], "translation": [0, 0, 0], "scale": [1.35, 1.35, 1.35]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.6, 0.6, 0.6]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.2, 1.2, 1.2]},
            "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.7, 0.7, 0.7]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.7, 0.7, 0.7]},
            "firstperson_righthand": {"rotation": [0, -25, 15], "translation": [1.13, 3.2, 1.13], "scale": [0.8, 0.8, 0.8]},
            "firstperson_lefthand": {"rotation": [0, 25, -15], "translation": [1.13, 3.2, 1.13], "scale": [0.8, 0.8, 0.8]},
        }
    g = round(min(14.5 / H, 14.5 / (W * 1.15)), 3)
    ty = round(-(cy - 8) * g, 3)
    hand = round(min(0.42, 6.0 / H), 3)
    third = round(min(0.55, 7.5 / H), 3)
    return {
        "gui": {"rotation": [15, -30, 0], "translation": [0, ty, 0], "scale": [g, g, g]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, ty * 0.8, 0], "scale": [g * 0.85, g * 0.85, g * 0.85]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
        "thirdperson_righthand": {"rotation": [75, 0, 0], "translation": [0, 1.5, 1.5], "scale": [third, third, third]},
        "thirdperson_lefthand": {"rotation": [75, 0, 0], "translation": [0, 1.5, 1.5], "scale": [third, third, third]},
        "firstperson_righthand": {"rotation": [0, -20, 4], "translation": [-0.5, 4.5, -1.5], "scale": [hand, hand, hand]},
        "firstperson_lefthand": {"rotation": [0, 20, -4], "translation": [-0.5, 4.5, -1.5], "scale": [hand, hand, hand]},
    }


def write_item(name, boxes, R=4, kind="bottle", seed=7):
    tex, size, rects = build(boxes, R, seed)
    save_png(tex, os.path.join(ASSETS, "textures", "item", name + ".png"))
    ref = "lanternring:item/" + name
    model = {
        "ambientocclusion": False,
        "textures": {"t": {"sprite": ref, "force_translucent": True}, "particle": ref},
        "elements": elements(boxes, size, rects),
        "display": item_display(boxes, kind),
    }
    write_json(os.path.join(ASSETS, "models", "item", name + ".json"), model)
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": ref}})
    lo, hi = bounds(boxes)
    print("ITEM %-18s %3d boxes  %3dx%-3d texture  %.2f x %.2f x %.2f units, base y %.2f" % (
        name, len(boxes), size, size, hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2], lo[1]))
    return tex, size, rects


# ---- the six bottles ----------------------------------------------------------------------------------------------------

ALU = "#c9ced6"


def octo(name, x0, x1, z0, z1, y0, y1, cut, mat, skip=""):
    """A blocky round: two crossed boxes, the corners cut by `cut`."""
    return [Box(name + "_a", (x0, y0, z0 + cut), (x1, y1, z1 - cut), mat, skip),
            Box(name + "_b", (x0 + cut, y0, z0), (x1 - cut, y1, z1), mat, skip)]


def fizz_can(empty=False):
    teal, orange, white, dark = hx("#17b8ab"), hx("#ff7a1a"), hx("#f4f7f2"), hx("#0b4f4a")

    def label(ctx, out):
        if not ctx.side:
            return
        # Bands round the can: dark foot, white stripe, orange crown.
        put(out, ctx.rect(y=(1.5, 2.5)), dark)
        put(out, ctx.rect(y=(8.5, 9.0)), white)
        put(out, ctx.rect(y=(9.0, 10.5)), orange)
        put(out, ctx.rect(y=(9.75, 10.0)), hx("#c24f05"))
        bub = (ctx.rng.random(ctx.X.shape) < 0.07) & ctx.rect(y=(2.5, 8.5))
        mix(out, bub, white, 0.6)
        if ctx.d == "south":
            # FIZZ across the front, a bolt under it.
            text(ctx, out, "FIZZ", 8 - text_width("FIZZ") * 0.25 / 2, 8.25, 0.25, white)
            bolt = ["   oo", "  oo ", " oooo", "   o ", "  o  ", " o   ", "o    "]
            shape(ctx, out, [r.replace("o", "O") for r in bolt], 6.75, 7.0, 0.5, {"O": orange})
            shape(ctx, out, ["   kk", "  k  ", " k   "], 6.5, 7.25, 0.25, {"k": white})
        elif ctx.d == "north":
            # The back: small print and a barcode.
            for i, y in enumerate((7.5, 7.0, 6.5, 6.0)):
                put(out, ctx.rect(x=(6.5, 6.5 + (3.0 - i * 0.5)), y=(y, y + 0.25)), white)
            for k in range(10):
                if k % 3 != 1:
                    put(out, ctx.rect(x=(6.5 + k * 0.25, 6.75 + k * 0.25), y=(3.0, 4.75)), white if k % 2 else dark)
            put(out, ctx.rect(x=(6.25, 9.25), y=(2.75, 3.0)), white)

    body = Paint(teal, 0.04, 0.12, decal=label, edge=0.72)
    alu = Metal(ALU, 0.08, 0.25)

    def lid(ctx, out):
        if ctx.d != "up":
            return
        # The score line of the opening, the rivet, a pressed ring.
        ring = (np.abs(ctx.X - 8) + np.abs(ctx.Z - 8) > 2.6) & (np.abs(ctx.X - 8) + np.abs(ctx.Z - 8) < 2.9)
        mix(out, ring, (0.4, 0.42, 0.45), 0.5)
        hole = ctx.rect(x=(7.25, 8.75), z=(6.0, 7.25))
        if empty:
            put(out, hole, hx("#111417"))
            mix(out, ctx.rect(x=(7.25, 8.75), z=(6.0, 6.25)), (0.6, 0.6, 0.6), 0.6)
        else:
            mix(out, hole & ((ctx.col + ctx.row) % 2 == 0), (0.45, 0.47, 0.5), 0.5)
            mix(out, ctx.rect(x=(7.25, 8.75), z=(7.25, 7.5)), (0.35, 0.37, 0.4), 0.7)

    lidm = Metal("#d8dce2", 0.06, 0.2, decal=lid)

    def tabd(ctx, out):
        if ctx.d in ("up", "down"):
            put(out, ctx.rect(x=(7.75, 8.25), z=(8.25, 8.75)), hx("#2b2f35"))

    tab = Metal("#b8bec7", 0.05, 0.3, decal=tabd)
    b = []
    b += octo("foot", 5.5, 10.5, 5.5, 10.5, 1.0, 1.5, 1.0, alu, "up")
    b += octo("body", 5.0, 11.0, 5.0, 11.0, 1.5, 10.5, 1.0, body, "down up")
    b += octo("neck", 5.5, 10.5, 5.5, 10.5, 10.5, 11.25, 1.0, alu, "down up")
    b += octo("lid", 5.75, 10.25, 5.75, 10.25, 11.25, 11.75, 1.0, lidm, "down")
    # The shoulder ring the neck sits on: the body's top seen past the neck.
    b.append(Box("shoulder", (5.25, 10.25, 6.25), (10.75, 10.5, 9.75), alu, "down"))
    b.append(Box("shoulder2", (6.25, 10.25, 5.25), (9.75, 10.5, 10.75), alu, "down"))
    if empty:
        b.append(Box("tab", (7.25, 11.75, 7.5), (8.75, 12.0, 9.5), tab, rot=("x", 45, (8, 11.75, 9.25))))
    else:
        b.append(Box("tab", (7.25, 11.75, 7.5), (8.75, 12.0, 9.5), tab))
    return b


def longneck(empty=False):
    amber = Glass("#c06d12", 0.42)
    beer = Liquid("#7a3608", bubbles=0.08)
    cream, red, gold = hx("#f0e3c2"), hx("#b3261e"), hx("#d9a520")

    def lab(ctx, out):
        if ctx.d != "south":
            return
        put(out, ctx.rect(y=(2.5, 2.75)), red)
        put(out, ctx.rect(y=(6.25, 6.5)), red)
        put(out, ctx.rect(x=(6.25, 6.5)), red)
        put(out, ctx.rect(x=(9.5, 9.75)), red)
        # A hammer over a wheat ear: strength.
        ham = ["HHHHH", "HHHHH", "  w  ", "  w  ", "  w  ", "  w  "]
        shape(ctx, out, ham, 7.375, 5.75, 0.25, {"H": hx("#3a3a40"), "w": hx("#7a4a22")})
        text(ctx, out, "XX", 8 - text_width("XX") * 0.25 / 2, 3.75, 0.25, red)

    def neckd(ctx, out):
        if ctx.side:
            put(out, ctx.rect(y=(11.5, 11.75)), gold)
            mix(out, (ctx.col % 4 == 0) & ctx.rect(y=(11.0, 11.5)), gold, 0.5)

    def capd(ctx, out):
        if ctx.side:
            put(out, (ctx.col % 2 == 0) & (ctx.row == ctx.h - 1), hx("#7a5a10"))
            mix(out, ctx.col % 2 == 0, (0, 0, 0), 0.15)
        elif ctx.d == "up":
            ring = (np.abs(ctx.X - 8) < 0.75) & (np.abs(ctx.Z - 8) < 0.75)
            put(out, ring, red)
            put(out, (np.abs(ctx.X - 8) < 0.25) & (np.abs(ctx.Z - 8) < 0.25), gold)

    b = []
    if not empty:
        b += octo("beer", 6.0, 10.0, 6.0, 10.0, 1.0, 8.0, 0.5, beer)
        b.append(Box("beer_shoulder", (6.75, 8.0, 6.75), (9.25, 9.5, 9.25), beer, "down"))
        b.append(Box("beer_neck", (7.25, 9.5, 7.25), (8.75, 12.25, 8.75), beer, "down"))
    b += octo("glass", 5.5, 10.5, 5.5, 10.5, 0.5, 8.5, 0.5, amber, "up")
    b.append(Box("shoulder", (6.25, 8.5, 6.25), (9.75, 9.75, 9.75), amber, "down"))
    b.append(Box("neck", (6.75, 9.75, 6.75), (9.25, 13.0, 9.25), amber, "down"))
    b.append(Box("lip", (6.5, 13.0, 6.5), (9.5, 13.5, 9.5), Glass("#c97a20", 0.6), "down"))
    b.append(Box("label", (6.25, 2.5, 10.5), (9.75, 6.5, 10.75), Paint(cream, 0.04, 0.05, decal=lab), "north"))
    b.append(Box("back_label", (6.75, 3.0, 5.25), (9.25, 5.5, 5.5), Paint(cream, 0.04, 0.05, decal=lambda c, o: put(o, c.rect(y=(4.5, 4.75)), red)), "south"))
    b.append(Box("neck_foil", (6.5, 10.75, 6.5), (9.5, 12.0, 9.5), Paint("#a01c18", 0.05, 0.15, decal=neckd), "down up"))
    if not empty:
        b.append(Box("cap", (6.5, 13.5, 6.5), (9.5, 14.25, 9.5), Metal("#e0b23a", 0.06, 0.3, decal=capd), "down"))
    return b


def hip_flask(empty=False):
    steel = Metal("#aeb4bc", 0.10, 0.25)
    brass = hx("#c8952f")

    def plate(ctx, out):
        if ctx.d != "south":
            return
        flame = ["  r  ", " rr  ", " ryr ", "ryyyr", "ryWyr", " ryr "]
        shape(ctx, out, flame, 7.375, 5.875, 0.25, {"r": hx("#d8401a"), "y": hx("#ffb52e"), "W": hx("#fff2c0")})

    def capd(ctx, out):
        if ctx.side:
            mix(out, ctx.col % 2 == 1, (0, 0, 0), 0.25)
        elif ctx.d == "up":
            put(out, (np.abs(ctx.X - 8) < 0.5) & (np.abs(ctx.Z - 8) < 0.5), hx("#7d838b"))

    def bodyd(ctx, out):
        if ctx.d == "south":
            # An engraved line round the front.
            m = ctx.rect(x=(5.25, 10.75), y=(1.75, 9.25)) & ~ctx.rect(x=(5.5, 10.5), y=(2.0, 9.0))
            mix(out, m, (0.2, 0.22, 0.25), 0.45)

    b = [
        Box("body", (4.5, 1.5, 6.5), (11.5, 9.5, 9.5), Metal("#aeb4bc", 0.10, 0.25, decal=bodyd)),
        Box("round_tb", (5.0, 1.0, 6.75), (11.0, 10.0, 9.25), steel),
        Box("round_side", (4.25, 2.0, 6.75), (11.75, 9.0, 9.25), steel),
        Box("wrap", (4.0, 3.25, 6.25), (12.0, 6.75, 9.75), Leather()),
        Box("plate", (6.75, 3.75, 9.75), (9.25, 6.25, 10.0), Metal("#c8952f", 0.05, 0.3, decal=plate), "north"),
        Box("shoulder", (6.0, 10.0, 7.0), (10.0, 10.75, 9.0), steel, "down"),
        Box("neck", (7.0, 10.75, 7.25), (9.0, 11.5, 8.75), Metal("#8f959d", 0.06, 0.2), "down"),
        Box("hinge", (7.5, 10.5, 9.0), (8.5, 11.25, 9.5), Metal("#8f959d", 0.06, 0.2)),
    ]
    if not empty:
        b.append(Box("cap", (6.75, 11.5, 7.0), (9.25, 12.75, 9.0), Metal("#c3c9d0", 0.12, 0.3, decal=capd), "down"))
        b.append(Box("tether", (7.5, 11.25, 9.0), (8.5, 12.25, 9.25), Metal("#8f959d", 0.06, 0.2)))
    else:
        # The cap hangs open on its hinge.
        b.append(Box("cap", (6.75, 11.0, 9.25), (9.25, 12.25, 11.25), Metal("#c3c9d0", 0.12, 0.3, decal=capd), rot=("x", 22.5, (8, 11.0, 9.25))))
    return b


def glow_vial(empty=False):
    brass = Metal("#c08a2e", 0.08, 0.35)
    dark_brass = Metal("#8e6420", 0.08, 0.25)
    glass = Glass("#d8f4ff", 0.3)
    glow = Liquid("#4dffc3", glow=True, bubbles=0.1)
    b = []
    if not empty:
        b.append(Box("glow", (7.25, 2.25, 7.25), (8.75, 10.5, 8.75), glow, light=15, shade=False))
    b += [
        Box("vial", (6.75, 1.75, 6.75), (9.25, 11.5, 9.25), glass, "down up"),
        Box("vial_foot", (7.0, 1.25, 7.0), (9.0, 1.75, 9.0), glass, "up"),
        Box("neck", (7.25, 11.5, 7.25), (8.75, 12.25, 8.75), glass, "down"),
        Box("base", (6.0, 0.5, 6.0), (10.0, 1.25, 10.0), brass),
    ]
    for x in (6.25, 9.25):
        for z in (6.25, 9.25):
            b.append(Box("rod", (x, 1.25, z), (x + 0.5, 12.0, z + 0.5), brass, "down up"))
    for y in (5.75,):
        b.append(Box("band_s", (6.75, y, 9.25), (9.25, y + 0.5, 9.75), dark_brass, "north"))
        b.append(Box("band_n", (6.75, y, 6.25), (9.25, y + 0.5, 6.75), dark_brass, "south"))
        b.append(Box("band_w", (6.25, y, 6.75), (6.75, y + 0.5, 9.25), dark_brass, "east"))
        b.append(Box("band_e", (9.25, y, 6.75), (9.75, y + 0.5, 9.25), dark_brass, "west"))

    def collar(ctx, out):
        if ctx.d == "up":
            put(out, ctx.rect(x=(7.25, 8.75), z=(7.25, 8.75)), hx("#2a1c08") if empty else hx("#6a4a14"))

    b.append(Box("collar", (6.25, 12.0, 6.25), (9.75, 12.5, 9.75), Metal("#c08a2e", 0.08, 0.35, decal=collar)))
    if not empty:
        b += [
            Box("stopper", (7.0, 12.5, 7.0), (9.0, 13.25, 9.0), brass, "down"),
            Box("finial", (7.5, 13.25, 7.5), (8.5, 13.75, 8.5), dark_brass, "down"),
            Box("loop_w", (7.25, 13.75, 7.75), (7.5, 14.75, 8.25), brass, "down"),
            Box("loop_e", (8.5, 13.75, 7.75), (8.75, 14.75, 8.25), brass, "down"),
            Box("loop_top", (7.25, 14.75, 7.75), (8.75, 15.0, 8.25), brass),
        ]
    return b


def bulb_flask(empty=False):
    glass = Glass("#ffe6ec", 0.32)
    red = Liquid("#cf1f3a", bubbles=0.06)
    wax = Wax()

    def medal(ctx, out):
        if ctx.d == "south":
            heart = [" h h ", "hhhhh", "hhhhh", " hhh ", "  h  "]
            shape(ctx, out, heart, 7.375, 4.625, 0.25, {"h": hx("#ffd0d6")})

    b = []
    if not empty:
        b += octo("red", 4.75, 11.25, 4.75, 11.25, 1.25, 5.5, 1.0, red)
        b.append(Box("red_foot", (5.75, 0.75, 5.75), (10.25, 1.25, 10.25), red, "up"))
    b += octo("bulb", 4.5, 11.5, 4.5, 11.5, 1.0, 7.0, 1.0, glass, "down up")
    b += [
        Box("bulb_foot", (5.5, 0.5, 5.5), (10.5, 1.0, 10.5), glass, "up"),
        Box("bulb_top", (5.5, 7.0, 5.5), (10.5, 8.0, 10.5), glass, "down"),
        Box("shoulder", (6.5, 8.0, 6.5), (9.5, 8.5, 9.5), glass, "down"),
        Box("neck", (7.0, 8.5, 7.0), (9.0, 11.5, 9.0), glass, "down"),
        Box("twine", (6.75, 9.5, 6.75), (9.25, 10.0, 9.25), Paint("#b08a52", 0.12, 0.0, decal=lambda c, o: mix(o, (c.col + c.row) % 2 == 0, (0.35, 0.25, 0.12), 0.5)), "down up"),
        Box("twine_tail", (8.5, 8.75, 9.25), (8.75, 9.75, 9.5), Paint("#b08a52", 0.12, 0.0)),
        Box("medal", (7.0, 3.0, 11.5), (9.0, 5.0, 11.75), Wax(decal=medal), "north"),
    ]
    if not empty:
        b += [
            Box("cork", (6.75, 11.25, 6.75), (9.25, 12.5, 9.25), Cork(), "down"),
            Box("wax", (6.5, 12.25, 6.5), (9.5, 13.0, 9.5), wax, "down"),
            Box("drip_s1", (7.25, 11.0, 9.25), (7.75, 12.25, 9.5), wax, "north up"),
            Box("drip_s2", (8.5, 11.5, 9.25), (8.75, 12.25, 9.5), wax, "north up"),
            Box("drip_w", (6.5, 10.75, 7.5), (6.75, 12.25, 8.0), wax, "east up"),
            Box("drip_e", (9.25, 11.25, 8.25), (9.5, 12.25, 8.75), wax, "west up"),
        ]
    return b


def moon_canteen(empty=False):
    ti = "#d9dde3"
    blue, gold, navy = hx("#2f5fb3"), hx("#f2c14e"), hx("#1d2f5c")

    def front(ctx, out):
        if ctx.side:
            put(out, ctx.rect(y=(5.75, 6.25)), blue)
            put(out, ctx.rect(y=(6.25, 6.5)), navy)
        if ctx.d == "south":
            moon = ["  mmm ", " mm   ", "mm    ", "mm    ", "mm    ", " mm   ", "  mmm "]
            shape(ctx, out, moon, 6.25, 10.75, 0.25, {"m": gold})
            put(out, ctx.rect(x=(8.75, 9.0), y=(10.0, 10.25)), gold)
            put(out, ctx.rect(x=(9.5, 9.75), y=(9.0, 9.25)), gold)
            put(out, ctx.rect(x=(8.5, 8.75), y=(8.5, 8.75)), (1, 1, 1))
            text(ctx, out, "LUNA", 8 - text_width("LUNA") * 0.25 / 2, 4.75, 0.25, navy)
            for x, y in ((4.75, 10.75), (11.0, 10.75), (4.75, 2.0), (11.0, 2.0)):
                put(out, ctx.rect(x=(x, x + 0.25), y=(y, y + 0.25)), hx("#8a9099"))
        if ctx.d in ("east", "west", "up", "down"):
            # The seam where the two halves were pressed together.
            put(out, (np.abs(ctx.Z - 8) < 0.25), hx("#9aa1ab"))

    body = Metal(ti, 0.06, 0.25, decal=front)
    strap = Paint("#e07a1f", 0.05, 0.1, decal=lambda c, o: mix(o, (c.row % 2 == 0) & c.side, (0.55, 0.25, 0.05), 0.35), edge=0.65)
    steel = Metal("#8d939c", 0.08, 0.2)
    b = [
        Box("c1", (4.5, 1.5, 6.25), (11.5, 11.5, 9.75), body),
        Box("c2", (3.5, 2.5, 6.5), (12.5, 10.5, 9.5), body),
        Box("c3", (3.0, 3.5, 6.75), (13.0, 9.5, 9.25), body),
        Box("c4", (5.5, 1.0, 6.5), (10.5, 12.0, 9.5), body),
        Box("neck", (7.0, 12.0, 7.0), (9.0, 12.75, 9.0), steel, "down"),
        Box("lug_w", (2.5, 8.5, 7.5), (3.0, 10.0, 8.5), steel),
        Box("lug_e", (13.0, 8.5, 7.5), (13.5, 10.0, 8.5), steel),
        Box("strap_w", (2.5, 9.5, 7.5), (3.25, 14.5, 8.5), strap, "down", rot=("z", -22.5, (2.875, 9.5, 8))),
        Box("strap_e", (12.75, 9.5, 7.5), (13.5, 14.5, 8.5), strap, "down", rot=("z", 22.5, (13.125, 9.5, 8))),
        Box("strap_top", (4.25, 13.75, 7.5), (11.75, 14.5, 8.5), strap),
        Box("link1", (9.25, 12.25, 7.75), (9.75, 12.75, 8.25), steel),
        Box("link2", (9.75, 11.75, 7.75), (10.25, 12.25, 8.25), steel),
    ]
    if not empty:
        def capd(ctx, out):
            if ctx.side:
                mix(out, ctx.col % 2 == 0, (0, 0, 0), 0.3)
        b.append(Box("cap", (6.75, 12.75, 6.75), (9.25, 13.75, 9.25), Metal("#4a4f58", 0.1, 0.2, decal=capd), "down"))
        b.append(Box("link0", (9.25, 12.75, 7.75), (9.75, 13.25, 8.25), steel))
    return b


BOTTLES = [
    ("fizz_can", fizz_can, "Fizz Can", "Speed II 1:30"),
    ("longneck", longneck, "Longneck", "Strength 1:30"),
    ("hip_flask", hip_flask, "Hip Flask", "Fire Res + Resist 1:00"),
    ("glow_vial", glow_vial, "Glow Vial", "Night Vision 3:00"),
    ("bulb_flask", bulb_flask, "Bulb Flask", "Regeneration II 0:20"),
    ("moon_canteen", moon_canteen, "Moon Canteen", "Jump II + Slow Fall 1:00"),
]


def coin():
    gold = Metal("#e8b830", 0.06, 0.35, edge=0.62)

    def face(ctx, out):
        if ctx.d in ("north", "south"):
            r = np.maximum(np.abs(ctx.X - 8), np.abs(ctx.Y - 8)) + 0.5 * np.minimum(np.abs(ctx.X - 8), np.abs(ctx.Y - 8))
            mix(out, (r > 2.3) & (r < 2.6), (0.45, 0.3, 0.02), 0.55)
            bottle = [" b ", " b ", "bbb", "bbb", "bbb"]
            shape(ctx, out, bottle, 7.6 if ctx.d == "south" else 8.4, 9.0, 0.25 * 1.07, {"b": hx("#fff0b0")})
        else:
            mix(out, ctx.col % 2 == 0, (0.4, 0.28, 0.0), 0.35)

    m = Metal("#e8b830", 0.06, 0.35, decal=face, edge=0.62)
    return [
        Box("disc", (5.0, 5.0, 7.5), (11.0, 11.0, 8.5), m),
        Box("disc_w", (4.5, 6.0, 7.5), (11.5, 10.0, 8.5), m),
        Box("disc_h", (6.0, 4.5, 7.5), (10.0, 11.5, 8.5), m),
        Box("pip_s", (7.75, 6.75, 8.5), (8.25, 7.25, 8.75), gold, "north"),
        Box("pip_n", (7.75, 6.75, 7.25), (8.25, 7.25, 7.5), gold, "south"),
    ]


# ---- the vending machine --------------------------------------------------------------------------------------------

NAVY, NAVY_D, CHROME = "#1d2a3d", "#121a27", "#b9c2cc"
SLOT_COLORS = ["#17b8ab", "#c97a20", "#aeb4bc", "#4dffc3", "#cf1f3a", "#e07a1f"]


def machine():
    """Facing north (front at z 0), x 0..16, y 0..32: the two halves are split at y 16 when written."""
    navy, dark, chrome = hx(NAVY), hx(NAVY_D), hx(CHROME)
    cyan, white = hx("#5ff2ff"), hx("#eafcff")

    def side_art(ctx, out):
        if ctx.d not in ("east", "west"):
            return
        if not (ctx.d == "west" and ctx.box.f[0] == 0 or ctx.d == "east" and ctx.box.t[0] == 16):
            out[..., :3] = hx("#16263a") * ctx.noise(0.04)[..., None]
            return
        # Diagonal stripes in the drinks' colours, and a giant can outline.
        diag = ctx.Z * 0.9 + ctx.Y
        for i, c in enumerate(("#17b8ab", "#ff7a1a", "#5ff2ff")):
            put(out, (diag > 22 + i * 1.5) & (diag < 23 + i * 1.5) & ctx.rect(y=(2, 30)), hx(c))
        can = ctx.rect(z=(4.5, 11.5), y=(6, 20)) & ~ctx.rect(z=(5, 11), y=(6.5, 19.5))
        put(out, can, hx("#2c3f5c"))
        put(out, ctx.rect(z=(5.5, 10.5), y=(16, 17)), hx("#2c3f5c"))
        vent = ctx.rect(y=(1.5, 4.5), z=(3, 13)) & (ctx.row % 2 == 0)
        put(out, vent, hx("#0b111a"))
        for z in (1.5, 14.5):
            for y in (2, 15.5, 29.5):
                put(out, ctx.rect(z=(z, z + 0.5), y=(y, y + 0.5)), chrome)

    def panel(ctx, out):
        if ctx.d != "north":
            return
        # Kick vent, coin pictogram, labels by the buttons.
        put(out, ctx.rect(x=(1.5, 4.5), y=(1.5, 4)) & (ctx.row % 2 == 0), hx("#0b111a"))
        put(out, ctx.rect(x=(1.5, 4.5), y=(10, 10.5)), hx("#e8b830"))
        put(out, ctx.rect(x=(2.5, 3.5), y=(14, 14.5)), cyan)
        put(out, ctx.rect(x=(1.5, 4.5), y=(27, 27.5)), hx("#2c3f5c"))
        # A small picture of a can and an arrow down to the tray.
        put(out, ctx.rect(x=(2.5, 3.5), y=(5, 6.5)), hx("#17b8ab"))
        put(out, ctx.rect(x=(2.75, 3.25), y=(4.5, 5)), white)

    def lcd(ctx, out):
        if ctx.d == "north":
            put(out, ctx.rect(x=(2, 4), y=(24, 26)), hx("#0c2a18"))
            put(out, ctx.rect(x=(2, 4), y=(25.5, 26)), hx("#143d24"))

    def bezel(ctx, out):
        if ctx.d == "north":
            put(out, ctx.rect(x=(1.5, 4.5), y=(15, 22.5)), hx("#0e151f"))
            # Number ticks beside each button place.
            for i, (x, y) in enumerate(((4.25, 21.0), (1.5, 21.0), (4.25, 18.75), (1.5, 18.75), (4.25, 16.5), (1.5, 16.5))):
                put(out, ctx.rect(x=(x, x + 0.5), y=(y, y + 0.5)), hx(SLOT_COLORS[i]))

    def slot(ctx, out):
        if ctx.d == "north":
            put(out, ctx.rect(x=(2.5, 3.5), y=(12, 13)), hx("#06090d"))
            put(out, ctx.rect(x=(3.5, 4), y=(11.5, 12)), hx("#e8b830"))
            put(out, ctx.rect(x=(2, 2.5), y=(11.5, 12)), hx("#2fd07a"))

    def sign(ctx, out):
        if ctx.d == "north":
            put(out, ctx.rect(y=(28.5, 31.5)), hx("#0d2c4a"))
            put(out, ctx.rect(y=(31.0, 31.5)), hx("#1b5a8a"))
            text(ctx, out, "DRINKS", 8 + text_width("DRINKS") * 0.5 / 2, 31.0, 0.5, cyan)
        elif ctx.d in ("east", "west"):
            put(out, ctx.rect(y=(29.5, 30.5)), cyan)

    def back_lit(ctx, out):
        if ctx.d == "north":
            g = 0.75 + 0.35 * ((ctx.Y - 7) / 21)
            out[..., :3] = hx("#2b4f7a") * g[..., None]
            put(out, ctx.col % 4 == 0, hx("#20405f"))

    def lip(ctx, out):
        if ctx.d == "north":
            for x0 in (6, 11):
                put(out, ctx.rect(x=(x0, x0 + 3)), hx("#e9eef2"))
                put(out, ctx.rect(x=(x0 + 0.5, x0 + 1)), hx("#e8b830"))

    def tray_d(ctx, out):
        put(out, ctx.rng.random(ctx.X.shape) < 0.15, hx("#050709"))

    def plinth_d(ctx, out):
        if ctx.side:
            mix(out, ctx.col % 2 == 0, (0, 0, 0), 0.25)

    body = Paint(NAVY, 0.03, 0.08, decal=side_art, edge=0.7)
    trim = Metal(CHROME, 0.06, 0.25)
    inner = Paint("#16263a", 0.04, 0.0)
    b = [
        Box("plinth", (0.5, 0, 1), (15.5, 1, 15.5), Paint("#0b0f14", 0.05, 0.0, decal=plinth_d), "down"),
        Box("side_r", (0, 1, 0.5), (1, 31.5, 16), body),
        Box("side_l", (15, 1, 0.5), (16, 31.5, 16), body),
        Box("back", (1, 1, 15), (15, 31.5, 16), body, "north"),
        Box("top", (0, 31.5, 0.5), (16, 32, 16), Paint(NAVY_D, 0.03, 0.0, edge=0.6)),
        Box("sign", (0.5, 28.5, 0), (15.5, 31.5, 1), Paint("#0d2c4a", 0.02, 0.0, decal=sign), "south", light=15),
        Box("header", (1, 28, 0.5), (15, 28.5, 1.5), trim, "south"),
        Box("panel", (1, 1, 0.5), (5, 28, 1.5), Paint(NAVY, 0.03, 0.06, decal=panel), "south"),
        Box("lcd", (1.5, 23.5, 0), (4.5, 26.5, 0.5), Paint("#2a3444", 0.03, 0.0, decal=lcd), "south"),
        Box("buttons", (1.5, 15, 0.25), (4.5, 22.5, 0.5), Paint("#2a3444", 0.03, 0.0, decal=bezel), "south"),
        Box("coin_slot", (2, 11, 0), (4, 13.5, 0.5), Metal(CHROME, 0.05, 0.3, decal=slot), "south"),
        Box("coin_return", (2, 8, 0.25), (4, 9.5, 0.5), Paint("#06090d", 0.05, 0.0), "south"),
        Box("divider", (4.5, 7, 1.5), (5, 28, 11), inner, "west"),
        Box("chamber_back", (5, 7, 10.5), (15, 28, 11), Paint("#2b4f7a", 0.03, 0.0, decal=back_lit), "south", light=6),
        Box("chamber_top", (5, 27.5, 1.5), (15, 28, 11), inner, "up"),
        Box("lamp", (6, 27, 2), (14, 27.5, 3), Paint("#e8fbff", 0.02, 0.0), "up", light=15, shade=False),
        Box("shelf_0", (5, 6.5, 4), (15, 7, 10.5), inner),
        Box("shelf_1", (5, 13.5, 4), (15, 14, 10.5), inner),
        Box("shelf_2", (5, 20.5, 4), (15, 21, 10.5), inner),
        Box("lip_0", (5, 6, 3.5), (15, 7, 4), Paint("#3a4a60", 0.03, 0.0, decal=lip), "south"),
        Box("lip_1", (5, 13, 3.5), (15, 14, 4), Paint("#3a4a60", 0.03, 0.0, decal=lip), "south"),
        Box("lip_2", (5, 20, 3.5), (15, 21, 4), Paint("#3a4a60", 0.03, 0.0, decal=lip), "south"),
        Box("bezel_l", (14.5, 7, 0.5), (15, 28, 1), trim, "south"),
        Box("bezel_r", (5, 7, 0.5), (5.5, 28, 1), trim, "south"),
        Box("sill", (5, 6, 0.5), (15, 7, 1.5), trim, "south"),
        Box("low_bottom", (5, 1, 0.5), (15, 2, 1.5), Paint(NAVY, 0.03, 0.0), "south"),
        Box("low_top", (5, 5.5, 0.5), (15, 6, 1.5), Paint(NAVY, 0.03, 0.0), "south"),
        Box("low_l", (14, 2, 0.5), (15, 5.5, 1.5), Paint(NAVY, 0.03, 0.0), "south"),
        Box("low_r", (5, 2, 0.5), (6, 5.5, 1.5), Paint(NAVY, 0.03, 0.0), "south"),
        Box("tray_floor", (6, 2, 1.5), (14, 2.5, 4.5), Paint("#0b0f14", 0.05, 0.0, decal=tray_d), "down"),
        Box("tray_back", (6, 2.5, 4), (14, 6.5, 4.5), Paint("#101820", 0.05, 0.0), "south"),
        Box("glass", (5, 7, 1), (15, 28, 1.5), Glass("#cfefff", 0.1, s1=(0.08, 0.13), s2=(0.84, 0.86)), "south east west up down"),
    ]
    return b


def write_machine():
    boxes = machine()
    ref = "lanternring:block/vending_machine"
    key = lambda b: "#g" if b.glass else "#t"
    tx = {"t": ref, "g": {"sprite": ref, "force_translucent": True}, "particle": ref}
    # Split at y 16: each box goes to the half it is in (boxes across the line are cut in two).
    lower, upper = [], []
    for b in boxes:
        if b.t[1] <= 16:
            lower.append(b)
        elif b.f[1] >= 16:
            upper.append(b)
        else:
            lo = Box(b.name + "_lo", b.f, (b.t[0], 16, b.t[2]), b.mat, " ".join(b.skip | {"up"}), b.rot, b.light, b.shade, b.glass)
            hi = Box(b.name + "_hi", (b.f[0], 16, b.f[2]), b.t, b.mat, " ".join(b.skip | {"down"}), b.rot, b.light, b.shade, b.glass)
            lower.append(lo)
            upper.append(hi)
    # Paint the halves in the full machine's coordinates so the art runs on across the line.
    tex, size, rects = build(lower + upper, 2, seed=11)
    save_png(tex, os.path.join(ASSETS, "textures", "block", "vending_machine.png"))
    made_machine = (lower + upper, (tex, size, rects))
    n = len(lower)
    for name, part, dy, idx in (("vending_machine_lower", lower, 0, range(0, n)), ("vending_machine_upper", upper, -16, range(n, n + len(upper)))):
        els = elements(lower + upper, size, rects, key, dy, set(idx))
        # Glass last so the shelves and coils show through it.
        els.sort(key=lambda e: 1 if e["faces"] and list(e["faces"].values())[0]["texture"] == "#g" else 0)
        write_json(os.path.join(ASSETS, "models", "block", name + ".json"), {"ambientocclusion": False, "textures": tx, "elements": els})
    # The item: the whole machine, small.
    els = elements(lower + upper, size, rects, key)
    els.sort(key=lambda e: 1 if list(e["faces"].values())[0]["texture"] == "#g" else 0)
    disp = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -4.2, 0], "scale": [0.42, 0.42, 0.42]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.2, 0.2, 0.2]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, -4, 0], "scale": [0.45, 0.45, 0.45]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.25, 0.25, 0.25]},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.25, 0.25, 0.25]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, -2, 0], "scale": [0.28, 0.28, 0.28]},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, -2, 0], "scale": [0.28, 0.28, 0.28]},
    }
    write_json(os.path.join(ASSETS, "models", "item", "vending_machine.json"), {"ambientocclusion": False, "textures": tx, "elements": els, "display": disp})
    write_json(os.path.join(ASSETS, "items", "vending_machine.json"), {"model": {"type": "minecraft:model", "model": "lanternring:item/vending_machine"}})
    bs = {"variants": {}}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for half in ("lower", "upper"):
            v = {"model": "lanternring:block/vending_machine_" + half}
            if y:
                v["y"] = y
            bs["variants"]["facing=%s,half=%s" % (facing, half)] = v
    write_json(os.path.join(ASSETS, "blockstates", "vending_machine.json"), bs)
    # The moving parts the renderer draws (coils, buttons, flap, digits) are tinted per vertex: one soft white.
    parts = np.ones((16, 16, 4))
    parts[..., :3] = 0.92 + np.random.default_rng(3).normal(0, 0.03, (16, 16))[..., None]
    parts[0, :, :3] = parts[-1, :, :3] = parts[:, 0, :3] = parts[:, -1, :3] = 0.8
    save_png(parts, os.path.join(ASSETS, "textures", "block", "vending_parts.png"))
    print("BLOCK vending_machine %d boxes (%d lower, %d upper)  %dx%d texture" % (len(boxes), len(lower), len(upper), size, size))
    return made_machine


# ---- preview: an isometric drawing of the same boxes -------------------------------------------------------------------

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}


def corners(b, d):
    x0, y0, z0 = b.f
    x1, y1, z1 = b.t
    # Corner order matches the painted image: top-left, top-right, bottom-right, bottom-left as seen from outside.
    return {
        "north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
        "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
        "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }[d]


def rotate(p, rot):
    if not rot:
        return np.array(p, float)
    ax, ang, org = rot
    a = math.radians(ang)
    c, s = math.cos(a), math.sin(a)
    v = np.array(p, float) - org
    if ax == "x":
        v = np.array([v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c])
    elif ax == "y":
        v = np.array([v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c])
    else:
        v = np.array([v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]])
    return v + org


def render(boxes, tex_rects, R, yaw=-30, pitch=18, scale=34, size=(420, 560)):
    """Draws the model as the game would in a frame, back to front, texel by texel."""
    tex, tsize, rects = tex_rects
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def view(p):
        x, y, z = p[0] - 8, p[1] - 8, p[2] - 8
        x, z = x * cy + z * sy, -x * sy + z * cy
        y, z = y * cp - z * sp, y * sp + z * cp
        return x, y, z

    quads = []
    for bi, b in enumerate(boxes):
        for d in b.faces():
            n = rotate(np.array(NORMAL[d], float) + 8, (b.rot[0], b.rot[1], (8, 8, 8)) if b.rot else None) - 8
            if view(n + 8)[2] - view((8, 8, 8))[2] <= 0:
                continue
            c = [rotate(p, b.rot) for p in corners(b, d)]
            x0, y0, x1, y1 = rects[(bi, d)]
            w, h = x1 - x0, y1 - y0
            for j in range(h):
                for i in range(w):
                    px = tex[y0 + j, x0 + i]
                    if px[3] < 0.02:
                        continue
                    pts = []
                    for (a, bb) in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                        u, v = a / w, bb / h
                        top = c[0] + (c[1] - c[0]) * u
                        bot = c[3] + (c[2] - c[3]) * u
                        pts.append(view(top + (bot - top) * v))
                    depth = sum(p[2] for p in pts) / 4
                    k = 1.0 if (b.light or not b.shade) else SHADE[d]
                    quads.append((depth, [(size[0] / 2 + p[0] * scale, size[1] * 0.55 - p[1] * scale) for p in pts], px, k))
    quads.sort(key=lambda q: q[0])
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    for depth, pts, px, k in quads:
        layer = Image.new("RGBA", size, (0, 0, 0, 0))
        col = tuple(int(min(1, px[i] * k) * 255) for i in range(3)) + (int(px[3] * 255),)
        if px[3] >= 0.99:
            ImageDraw.Draw(img).polygon(pts, fill=col)
        else:
            ImageDraw.Draw(layer).polygon(pts, fill=col)
            img = Image.alpha_composite(img, layer)
    return img


def preview(made):
    W, H = 420, 600
    sheet = Image.new("RGBA", (W * 6, H + 40), (58, 66, 78, 255))
    d = ImageDraw.Draw(sheet)
    for y in range(H + 40):
        k = y / (H + 40)
        d.line([(0, y), (W * 6, y)], fill=(int(70 - 30 * k), int(82 - 34 * k), int(98 - 38 * k), 255))
    try:
        font = ImageFont.truetype("arialbd.ttf", 26)
        small = ImageFont.truetype("arial.ttf", 20)
    except OSError:
        font = small = ImageFont.load_default()
    for k, (name, fn, title, drink) in enumerate(BOTTLES):
        boxes = fn()
        img = render(boxes, made[name], 4, scale=30, size=(W, H - 60))
        sheet.alpha_composite(img, (k * W, 40))
        d.text((k * W + 20, 14), "%d  %s" % (k + 1, title), font=font, fill=(255, 255, 255, 255))
        d.text((k * W + 20, H - 6), drink, font=small, fill=(200, 230, 255, 255))
    os.makedirs(SHOTS, exist_ok=True)
    out = os.path.join(SHOTS, "bottles_six_preview.png")
    sheet.convert("RGB").save(out)
    print("PREVIEW", out)
    boxes, made_machine = made["machine"]
    m = Image.new("RGBA", (900, 900), (58, 66, 78, 255))
    for k, yaw in enumerate((205, 140)):
        img = render([Box(b.name, b.f - [0, 8, 0], b.t - [0, 8, 0], b.mat, " ".join(b.skip), b.rot, b.light, b.shade, b.glass) for b in boxes], made_machine, 2, yaw=yaw, pitch=12, scale=13, size=(450, 900))
        m.alpha_composite(img, (k * 450, 0))
    out = os.path.join(SHOTS, "vending_preview.png")
    m.convert("RGB").save(out)
    print("PREVIEW", out)


def main():
    made = {}
    for name, fn, title, drink in BOTTLES:
        made[name] = write_item(name, fn(), seed=sum(map(ord, name)))
        write_item("empty_" + name, fn(empty=True), seed=sum(map(ord, name)))
    write_item("coin", coin(), kind="coin")
    made["machine"] = write_machine()
    if "--preview" in sys.argv:
        preview(made)


if __name__ == "__main__":
    main()
