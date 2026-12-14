"""🩸 BULLETWOUND: prints a .ktm's node tree, rest boxes (model space, blocks) and clips: python tools/ktm_dump.py <id> [--clips]"""
import math
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def load(path):
    b = open(path, "rb").read()
    o = [0]

    def rd(f):
        v = struct.unpack_from("<" + f, b, o[0])
        o[0] += struct.calcsize("<" + f)
        return v if len(v) > 1 else v[0]

    def nm():
        n = rd("B")
        s = b[o[0]:o[0] + n].decode("utf8")
        o[0] += n
        return s

    rd("I")
    nodes = []
    for _ in range(rd("H")):
        p = rd("h")
        rest = rd("10f")
        m = rd("H") - 1
        nodes.append(dict(p=p, rest=rest, m=m, name=nm()))
    meshes = []
    for _ in range(rd("H")):
        lo, st = rd("3f"), rd("3f")
        vc, tc = rd("i"), rd("i")
        pos = [tuple(rd("3H")[k] * st[k] + lo[k] for k in range(3)) if False else None for _ in ()]
        raw = struct.unpack_from("<%dH" % (vc * 3), b, o[0])
        o[0] += vc * 6
        pos = [(raw[i * 3] * st[0] + lo[0], raw[i * 3 + 1] * st[1] + lo[1], raw[i * 3 + 2] * st[2] + lo[2]) for i in range(vc)]
        uv = struct.unpack_from("<%df" % (vc * 2), b, o[0])
        o[0] += vc * 8 + vc * 3
        idx = struct.unpack_from("<%dH" % (tc * 3), b, o[0])
        o[0] += tc * 6
        meshes.append(dict(pos=pos, uv=uv, idx=idx))
    clips = []
    for _ in range(rd("H")):
        n, dur, ch = nm(), rd("f"), []
        for _ in range(rd("H")):
            node, pth, keys = rd("H"), rd("b"), rd("H")
            t = rd("%df" % keys)
            w = 4 if pth == 1 else 3
            v = rd("%df" % (keys * w))
            ch.append((node, pth, t, v))
        clips.append((n, dur, ch))
    return nodes, meshes, clips


def mat(r):
    x, y, z, w = r[3:7]
    sx, sy, sz = r[7:10]
    return [[(1 - 2 * (y * y + z * z)) * sx, 2 * (x * y - z * w) * sy, 2 * (x * z + y * w) * sz, r[0]],
            [2 * (x * y + z * w) * sx, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z - x * w) * sz, r[1]],
            [2 * (x * z - y * w) * sx, 2 * (y * z + x * w) * sy, (1 - 2 * (x * x + y * y)) * sz, r[2]], [0, 0, 0, 1]]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def worlds(nodes):
    w = [None] * len(nodes)

    def go(i):
        if w[i] is None:
            m = mat(nodes[i]["rest"])
            w[i] = mul(go(nodes[i]["p"]), m) if nodes[i]["p"] >= 0 else m
        return w[i]

    return [go(i) for i in range(len(nodes))]


def ap(m, p):
    return tuple(m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2] + m[i][3] for i in range(3))


if __name__ == "__main__":
    nodes, meshes, clips = load(os.path.join(HERE, "../src/main/resources/assets/lanternring/ktm", sys.argv[1] + ".ktm"))
    w = worlds(nodes)
    for i, n in enumerate(nodes):
        s = "%3d p%3d %-18s at %6.3f %6.3f %6.3f" % (i, n["p"], n["name"], w[i][0][3], w[i][1][3], w[i][2][3])
        if n["m"] >= 0:
            q = [ap(w[i], p) for p in meshes[n["m"]]["pos"]]
            s += "  box " + " ".join("%6.3f..%6.3f" % (min(v[k] for v in q), max(v[k] for v in q)) for k in range(3)) + "  tris %d" % (len(meshes[n["m"]]["idx"]) // 3)
        print(s)
    print("clips:", ", ".join("%s %.2f" % (c[0], c[1]) for c in clips))
