"""🧪 GUNLAB: a quick picture of a .ktm at rest (or a clip's moment), flat-shaded from its own texture, for a look before the game.

  python tools/ktm_side.py <id> out.png [--clip g_reload --t 1.0] [--yaw 30 --pitch 15]
"""
import argparse
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from gun_parts import OUT, Ktm  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("id"), ap.add_argument("out")
    ap.add_argument("--yaw", type=float, default=25), ap.add_argument("--pitch", type=float, default=12)
    ap.add_argument("--size", type=int, default=900)
    a = ap.parse_args()
    k = Ktm(open(os.path.join(OUT, "ktm", a.id + ".ktm"), "rb").read())
    tex = np.array(Image.open(os.path.join(OUT, "textures/ktm", a.id + ".png")).convert("RGBA"))
    th, tw = tex.shape[:2]
    y, p = math.radians(a.yaw), math.radians(a.pitch)
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rx = np.array([[1, 0, 0], [0, math.cos(p), -math.sin(p)], [0, math.sin(p), math.cos(p)]])
    rot = rx @ ry
    tris = []
    for i, (_, rest, m, name) in enumerate(k.nodes):
        if m < 0 or "flash" in name:
            continue
        pos = k.placed(i) @ rot.T
        _, uv, nor, idx = k.meshes[m]
        n = (nor.astype(float) / 127) @ (rot @ np.eye(3)).T
        for t in idx:
            c = uv[t].mean(0)
            col = tex[min(th - 1, int(c[1] * th)), min(tw - 1, int(c[0] * tw))][:3].astype(float)
            shade = 0.55 + 0.45 * max(0, float(np.dot(n[t[0]], np.array([0.3, 0.6, 0.75]))))
            tris.append((pos[t][:, 2].mean(), pos[t][:, :2], tuple(int(v) for v in np.clip(col * shade, 0, 255))))
    allp = np.concatenate([t[1] for t in tris])
    lo, hi = allp.min(0), allp.max(0)
    s = (a.size * 0.9) / max(hi - lo)
    W, H = a.size, int((hi[1] - lo[1]) * s + a.size * 0.1)
    im = Image.new("RGB", (W, H), (34, 38, 46))
    d = ImageDraw.Draw(im)
    for _, pts, col in sorted(tris, key=lambda t: t[0]):
        q = [((x - lo[0]) * s + W * 0.05, H - ((yy - lo[1]) * s + H * 0.05 * 0 + a.size * 0.05)) for x, yy in pts]
        d.polygon(q, fill=col)
    im.save(a.out)
    print(a.out, W, H)


if __name__ == "__main__":
    main()
