"""MODMOBS2: colour report of a creature .glb and of a packed .lmob (what the game draws), by area-weighted mean.

  python tools/lmob_colour.py in.glb [packed.lmob ...]

Prints the mean colour as the game draws it (sRGB, 0-255) and its luminance. Exit 1 if luminance of the
first .lmob is below --min (default 70): a dark-grey mammoth is the failure this guards.
"""
import sys, struct, argparse
import numpy as np
sys.path.insert(0, r"C:\Users\Josh\Documents\LanternLive\creatures\_modelfix\slim")
from slim_glb import read_glb, acc_read


def enc(lin, gamma):
    return np.clip(np.power(np.clip(lin, 0, 1), 1 / gamma), 0, 1) * 255


def lum(c):
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def glb_mean(path):
    g, b = read_glb(path)
    acc = np.zeros(3); area = 0.0
    for n in g["nodes"]:
        if "mesh" not in n: continue
        for pr in g["meshes"][n["mesh"]]["primitives"]:
            at = pr["attributes"]
            P = acc_read(g, b, at["POSITION"]).astype(np.float64)
            T = acc_read(g, b, pr["indices"]).reshape(-1, 3).astype(np.int64)
            a = g["accessors"][at["COLOR_0"]]
            C = acc_read(g, b, at["COLOR_0"]).astype(np.float64)[:, :3]
            if a["componentType"] == 5121: C /= 255.0
            elif a["componentType"] == 5123: C /= 65535.0
            A = np.linalg.norm(np.cross(P[T[:, 1]] - P[T[:, 0]], P[T[:, 2]] - P[T[:, 0]]), axis=1) / 2
            tc = C[T].mean(1)
            acc += (tc * A[:, None]).sum(0); area += A.sum()
    return acc / area


def lmob_mean(path):
    d = open(path, "rb").read()
    assert d[:4] == b"LMB1"
    o = 4
    (nn,) = struct.unpack_from("<H", d, o); o += 2
    o += nn * struct.calcsize("<h3f4f3fH")
    (nm,) = struct.unpack_from("<H", d, o); o += 2
    acc = np.zeros(3); area = 0.0
    for _ in range(nm):
        lo = struct.unpack_from("<3f", d, o); sc = struct.unpack_from("<3f", d, o + 12)
        nv, nt = struct.unpack_from("<II", d, o + 24); o += 32
        q = np.frombuffer(d, np.int16, nv * 3, o).reshape(-1, 3).astype(np.float64); o += nv * 6
        C = np.frombuffer(d, np.uint8, nv * 3, o).reshape(-1, 3) / 255.0; o += nv * 3
        T = np.frombuffer(d, np.uint16, nt * 3, o).reshape(-1, 3).astype(np.int64); o += nt * 6
        P = (q + 32768) * np.array(sc) + np.array(lo)
        A = np.linalg.norm(np.cross(P[T[:, 1]] - P[T[:, 0]], P[T[:, 2]] - P[T[:, 0]]), axis=1) / 2
        acc += (C[T].mean(1) * A[:, None]).sum(0); area += A.sum()
    return acc / area


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("glb"); ap.add_argument("lmob", nargs="*"); ap.add_argument("--min", type=float, default=70)
    a = ap.parse_args()
    m = glb_mean(a.glb)
    print("glb  linear mean", np.round(m, 3), " drawn (sRGB) ", np.round(enc(m, 2.2)), " lum %.0f" % lum(enc(m, 2.2)))
    bad = False
    for f in a.lmob:
        m2 = lmob_mean(f)
        e = enc(m2, 2.2)
        print(f.split("\\")[-1].split("/")[-1], "linear mean", np.round(m2, 3), "drawn", np.round(e), "lum %.0f" % lum(e))
        bad = bad or lum(e) < a.min
    sys.exit(1 if bad else 0)
