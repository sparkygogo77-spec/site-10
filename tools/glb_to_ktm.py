"""KINO: pack a textured Builder .glb (J's guns and zombies: rigid parts on a node tree, one texture, clips) into a small
.ktm file the mod loads (client/zombies/TexModel.java), plus its colour texture and, when it has one, its glow texture.

  python tools/glb_to_ktm.py in.glb name [--clips a,b] [--root src/main/resources/assets/lanternring]

Nothing is redrawn or simplified: the same boxes, the same pixels, the same keys. Positions are 16 bit inside each part's own
box, normals 8 bit. Layout (little endian): 'KTM1'; u16 nodes {i16 parent, 10 f32 rest, u16 mesh+1, u8 n + name};
u16 meshes {3 f32 low, 3 f32 step, u32 verts, u32 tris, u16*3 pos, f32*2 uv, i8*3 normal, u16*3 index};
u16 clips {u8 n + name, f32 seconds, u16 channels {u16 node, u8 path, u16 keys, f32 times, f32 values}}.
"""
import sys, struct, argparse, os
import numpy as np
sys.path.insert(0, r"C:\Users\Josh\Documents\LanternLive\creatures\_modelfix\slim")
from slim_glb import read_glb, acc_read

NORM = {5120: 127.0, 5121: 255.0, 5122: 32767.0, 5123: 65535.0}


def read(g, b, i):
    a = g["accessors"][i]
    v = acc_read(g, b, i).astype(np.float64)
    return np.maximum(v / NORM[a["componentType"]], -1) if a.get("normalized") else v


def image(g, b, tex):
    im = g["images"][g["textures"][tex["index"]]["source"]]
    v = g["bufferViews"][im["bufferView"]]
    o = v.get("byteOffset", 0)
    return b[o:o + v["byteLength"]]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src"); ap.add_argument("name")
    ap.add_argument("--clips", default="")
    ap.add_argument("--root", default="src/main/resources/assets/lanternring")
    a = ap.parse_args()
    g, b = read_glb(a.src)
    nodes = g["nodes"]
    parent = [-1] * len(nodes)
    for i, n in enumerate(nodes):
        for c in n.get("children", []): parent[c] = i
    out = bytearray(b"KTM1")
    out += struct.pack("<H", len(nodes))
    for i, n in enumerate(nodes):
        assert "matrix" not in n, "matrix node"
        nm = n.get("name", "").encode()[:255]
        out += struct.pack("<h10fHB", parent[i], *n.get("translation", [0, 0, 0]), *n.get("rotation", [0, 0, 0, 1]), *n.get("scale", [1, 1, 1]), n.get("mesh", -1) + 1, len(nm)) + nm
    out += struct.pack("<H", len(g["meshes"]))
    tris = 0
    for m in g["meshes"]:
        P, U, N, T = [], [], [], []
        base = 0
        for p in m["primitives"]:
            at = p["attributes"]
            pos = read(g, b, at["POSITION"]); P.append(pos)
            U.append(read(g, b, at["TEXCOORD_0"])); N.append(read(g, b, at["NORMAL"]))
            idx = acc_read(g, b, p["indices"]).reshape(-1, 3).astype(np.int64) if "indices" in p else np.arange(len(pos)).reshape(-1, 3)
            T.append(idx + base); base += len(pos)
        P, U, N, T = np.concatenate(P), np.concatenate(U), np.concatenate(N), np.concatenate(T)
        assert len(P) < 65536, "too many vertices in one part"
        lo = P.min(0); st = np.maximum((P.max(0) - lo) / 65535.0, 1e-12)
        out += struct.pack("<6f2I", *lo, *st, len(P), len(T))
        out += np.round((P - lo) / st).clip(0, 65535).astype("<u2").tobytes()
        out += U.astype("<f4").tobytes()
        N = N / np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
        out += np.round(N * 127).astype(np.int8).tobytes()
        out += T.astype("<u2").tobytes()
        tris += len(T)
    want = [c for c in a.clips.split(",") if c]
    clips = [c for c in g.get("animations", []) if not want or c["name"] in want]
    out += struct.pack("<H", len(clips))
    for c in clips:
        chans = []
        dur = 0.0
        for ch in c["channels"]:
            path = {"translation": 0, "rotation": 1, "scale": 2}.get(ch["target"]["path"])
            s = c["samplers"][ch["sampler"]]
            t = read(g, b, s["input"]).reshape(-1); v = read(g, b, s["output"])
            if path is None: continue
            if s.get("interpolation") == "CUBICSPLINE": v = v.reshape(len(t), 3, -1)[:, 1]
            step = s.get("interpolation") == "STEP"
            if step and len(t) > 1:  # a step key is held, then jumps: double the keys
                t2 = np.repeat(t, 2)[1:]; t2[0::2] = t; t2[1::2] = t[1:] - 1e-4; v = np.repeat(v, 2, axis=0)[:-1]; t = t2
            dur = max(dur, float(t[-1]))
            chans.append(struct.pack("<HBH", ch["target"]["node"], path, len(t)) + t.astype("<f4").tobytes() + v.astype("<f4").tobytes())
        nm = c["name"].encode()
        out += struct.pack("<B", len(nm)) + nm + struct.pack("<fH", dur, len(chans)) + b"".join(chans)
    os.makedirs(f"{a.root}/ktm", exist_ok=True); os.makedirs(f"{a.root}/textures/ktm", exist_ok=True)
    open(f"{a.root}/ktm/{a.name}.ktm", "wb").write(out)
    mat = g["materials"][0]
    png = image(g, b, mat["pbrMetallicRoughness"]["baseColorTexture"])
    open(f"{a.root}/textures/ktm/{a.name}.png", "wb").write(png)
    glow = 0
    if "emissiveTexture" in mat:
        e = image(g, b, mat["emissiveTexture"]); glow = len(e)
        open(f"{a.root}/textures/ktm/{a.name}_e.png", "wb").write(e)
    W = [np.eye(4)] * len(nodes)
    def world(i):
        n = nodes[i]; x, y, z, w = n.get("rotation", [0, 0, 0, 1]); M = np.eye(4)
        M[:3, :3] = np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]]) * np.array(n.get("scale", [1, 1, 1]))
        M[:3, 3] = n.get("translation", [0, 0, 0])
        return world(parent[i]) @ M if parent[i] >= 0 else M
    lo, hi = np.full(3, 9e9), np.full(3, -9e9)
    for i, n in enumerate(nodes):
        if "mesh" in n and not n["name"].startswith(("flash", "casing")):
            for p in g["meshes"][n["mesh"]]["primitives"]:
                q = read(g, b, p["attributes"]["POSITION"]); q = (world(i) @ np.c_[q, np.ones(len(q))].T).T[:, :3]
                lo, hi = np.minimum(lo, q.min(0)), np.maximum(hi, q.max(0))
    print(f"{a.name}: {tris} triangles, {len(out)//1024} KB, texture {len(png)//1024} KB, glow {glow//1024} KB, box {np.round(lo,3)} .. {np.round(hi,3)}, clips {[c['name'] for c in clips]}")
    for i, n in enumerate(nodes):
        if n.get("name") in ("g_flash", "g_casing", "g_mag", "g_root"): print("   ", n["name"], "rest", n.get("translation"), n.get("scale"))


main()
