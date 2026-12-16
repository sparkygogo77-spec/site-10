"""MODMOBS: pack a Builder creature .glb into a small .lmob file the mod loads (no installs, numpy only).

  python tools/glb_to_lmob.py in.glb out.lmob --keep 0.25 --clips mammoth_idle,mammoth_walk,...

The creature .glb files are rigid parts on a node tree (no skin, no images, colours on the vertices), so:
  * each mesh node is cut to ~KEEP of its triangles by vertex clustering (cell size found by bisection), colours averaged;
  * positions become int16 inside the part's own box, colours 3 bytes, indices uint16;
  * only the named clips are kept (translation / rotation / scale channels, LINEAR).
File layout is in LmobModel.java (client side loader).
"""
import sys, struct, argparse
import numpy as np
sys.path.insert(0, r"C:\Users\Josh\Documents\LanternLive\creatures\_modelfix\slim")
from slim_glb import read_glb, acc_read


def prim_arrays(g, b, prim):
    at = prim["attributes"]
    P = acc_read(g, b, at["POSITION"]).astype(np.float64)
    idx = acc_read(g, b, prim["indices"]).reshape(-1, 3).astype(np.int64) if "indices" in prim else np.arange(len(P)).reshape(-1, 3)
    if "COLOR_0" in at:
        a = g["accessors"][at["COLOR_0"]]
        C = acc_read(g, b, at["COLOR_0"]).astype(np.float64)
        if a["componentType"] == 5121: C /= 255.0
        elif a["componentType"] == 5123: C /= 65535.0
        C = C[:, :3]
    else:
        m = g["materials"][prim["material"]] if "material" in prim else {}
        pbr = m.get("pbrMetallicRoughness", {})
        bc = pbr.get("baseColorFactor", [0.5, 0.5, 0.5, 1])[:3]
        C = np.tile(np.array(bc), (len(P), 1))
        # MODPOLISH: a textured part takes its colours from its own picture (each corner's pixel), not one flat grey.
        if "TEXCOORD_0" in at and "baseColorTexture" in pbr:
            img = texture_image(g, b, g["textures"][pbr["baseColorTexture"]["index"]]["source"])
            uv = acc_read(g, b, at["TEXCOORD_0"]).astype(np.float64)
            px = np.clip((uv[:, 0] % 1.0) * img.shape[1], 0, img.shape[1] - 1).astype(int)
            py = np.clip((uv[:, 1] % 1.0) * img.shape[0], 0, img.shape[0] - 1).astype(int)
            C = img[py, px, :3] / 255.0 * np.array(bc)
    return P, C, idx


_IMAGES = {}


def texture_image(g, b, idx):
    if idx not in _IMAGES:
        import io
        from PIL import Image
        v = g["bufferViews"][g["images"][idx]["bufferView"]]
        data = b[v.get("byteOffset", 0): v.get("byteOffset", 0) + v["byteLength"]]
        _IMAGES[idx] = np.array(Image.open(io.BytesIO(data)).convert("RGBA"))
    return _IMAGES[idx]


def under_root(nodes, parent):
    """MODPOLISH: the creature alone. A Builder glb carries props for its clips (boats it sinks, prey, boulders, splashes,
    blood) beside a node named *_root; when there is one, only meshes under it are kept."""
    roots = [i for i, n in enumerate(nodes) if (n.get("name") or "").endswith("_root")]
    if not roots:
        return None
    keep = set()
    for i in range(len(nodes)):
        j = i
        while j >= 0:
            if j in roots:
                keep.add(i)
                break
            j = parent[j]
    return keep


def cluster(P, C, T, cell):
    q = np.floor((P - P.min(0)) / cell).astype(np.int64)
    _, inv = np.unique(q, axis=0, return_inverse=True)
    inv = inv.reshape(-1)
    n = inv.max() + 1
    cnt = np.bincount(inv, minlength=n).astype(np.float64)
    P2 = np.stack([np.bincount(inv, P[:, k], n) / cnt for k in range(3)], 1)
    C2 = np.stack([np.bincount(inv, C[:, k], n) / cnt for k in range(3)], 1)
    T2 = inv[T]
    ok = (T2[:, 0] != T2[:, 1]) & (T2[:, 1] != T2[:, 2]) & (T2[:, 0] != T2[:, 2])
    T2 = T2[ok]
    if len(T2):
        s = np.sort(T2, axis=1)
        _, u = np.unique(s, axis=0, return_index=True)
        T2 = T2[np.sort(u)]
    return P2, C2, T2


def weld(P, C, T):
    # merge vertices at the same spot (flat-shaded files repeat them)
    q = np.round(P * 1e5).astype(np.int64)
    _, first, inv = np.unique(q, axis=0, return_index=True, return_inverse=True)
    inv = inv.reshape(-1)
    n = len(first)
    cnt = np.bincount(inv, minlength=n).astype(np.float64)
    C2 = np.stack([np.bincount(inv, C[:, k], n) / cnt for k in range(3)], 1)
    return P[first], C2, inv[T]


def decimate(P, C, T, keep):
    P, C, T = weld(P, C, T)
    target = max(int(len(T) * keep), 1)
    if len(T) <= 120 or len(T) <= target:
        return P, C, T
    ext = (P.max(0) - P.min(0)).max()
    lo, hi = ext / 2000.0, ext
    best = cluster(P, C, T, lo)
    for _ in range(14):
        mid = (lo + hi) / 2
        r = cluster(P, C, T, mid)
        if len(r[2]) > target: lo = mid
        else: hi = mid; best = r
    return best


def thicken_part(P, f, bins=40):
    """Grow a long curved part sideways: cut it into slices along its main axis, scale each slice about its own centre."""
    c = P - P.mean(0)
    w, v = np.linalg.eigh(np.cov(c.T))
    t = c @ v[:, 2]
    edges = np.linspace(t.min(), t.max() + 1e-9, bins + 1)
    which = np.clip(np.digitize(t, edges) - 1, 0, bins - 1)
    out = P.copy()
    for k in range(bins):
        m = which == k
        if m.any():
            ctr = P[m].mean(0)
            out[m] = ctr + (P[m] - ctr) * f
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src"); ap.add_argument("dst")
    ap.add_argument("--keep", type=float, default=0.25)
    ap.add_argument("--clips", default="")
    # MODMOBS2: parts whose node name contains a key keep their own share (tusks and trunk are thin: clustering eats them).
    ap.add_argument("--part-keep", default="", help="e.g. tusk=1.0,trunk=0.8,ear=0.6")
    ap.add_argument("--thicken", default="", help="e.g. tusk=1.6: grow the cross-section of matching parts about their own centre line")
    ap.add_argument("--all-parts", action="store_true", help="keep the clip props too (boats, prey, boulders)")
    a = ap.parse_args()
    g, b = read_glb(a.src)
    nodes = g["nodes"]
    thicken = [(kv.split("=")[0], float(kv.split("=")[1])) for kv in a.thicken.split(",") if kv]
    part_keep = [(kv.split("=")[0], float(kv.split("=")[1])) for kv in a.part_keep.split(",") if kv]
    parent = [-1] * len(nodes)
    for i, n in enumerate(nodes):
        for c in n.get("children", []): parent[c] = i
    meshes = []; mesh_of = {}
    tris_before = tris_after = 0
    only = None if a.all_parts else under_root(nodes, parent)
    for i, n in enumerate(nodes):
        if "mesh" not in n: continue
        if only is not None and i not in only: continue
        Ps, Cs, Ts = [], [], []; off = 0
        for pr in g["meshes"][n["mesh"]]["primitives"]:
            P, C, T = prim_arrays(g, b, pr)
            Ps.append(P); Cs.append(C); Ts.append(T + off); off += len(P)
        P, C, T = np.concatenate(Ps), np.concatenate(Cs), np.concatenate(Ts)
        tris_before += len(T)
        keep = next((k for key, k in part_keep if key in (n.get("name") or "").lower()), a.keep)
        P, C, T = decimate(P, C, T, keep)
        f = next((k for key, k in thicken if key in (n.get("name") or "").lower()), 1.0)
        if f != 1.0: P = thicken_part(P, f)
        tris_after += len(T)
        mesh_of[i] = len(meshes); meshes.append((P, C, T))
    keep_clips = set(x for x in a.clips.split(",") if x)
    out = bytearray(b"LMB1")
    out += struct.pack("<H", len(nodes))
    for i, n in enumerate(nodes):
        t = n.get("translation", [0, 0, 0]); r = n.get("rotation", [0, 0, 0, 1]); s = n.get("scale", [1, 1, 1])
        out += struct.pack("<h3f4f3fH", parent[i], *t, *r, *s, mesh_of.get(i, -1) + 1)
    out += struct.pack("<H", len(meshes))
    for P, C, T in meshes:
        lo = P.min(0); sc = np.maximum((P.max(0) - lo) / 65535.0, 1e-9)
        q = np.round((P - lo) / sc - 32768).astype(np.int16)
        out += struct.pack("<3f3fII", *lo, *sc, len(P), len(T))
        out += q.tobytes() + np.clip(np.round(C * 255), 0, 255).astype(np.uint8).tobytes()
        out += T.astype(np.uint16).tobytes()
    clips = [an for an in g["animations"] if an["name"] in keep_clips] if keep_clips else g["animations"]
    out += struct.pack("<H", len(clips))
    PATH = {"translation": 0, "rotation": 1, "scale": 2}
    info = []
    for an in clips:
        chans = []; dur = 0.0
        for ch in an["channels"]:
            tg = ch["target"]
            if tg["path"] not in PATH: continue
            smp = an["samplers"][ch["sampler"]]
            tm = acc_read(g, b, smp["input"]).reshape(-1).astype(np.float32)
            vl = acc_read(g, b, smp["output"]).astype(np.float32)
            if smp.get("interpolation", "LINEAR") == "CUBICSPLINE": vl = vl[1::3]
            dur = max(dur, float(tm.max()))
            chans.append((tg["node"], PATH[tg["path"]], tm, vl))
        nm = an["name"].encode()
        out += struct.pack("<B", len(nm)) + nm + struct.pack("<fH", dur, len(chans))
        for node, path, tm, vl in chans:
            out += struct.pack("<HBH", node, path, len(tm)) + tm.tobytes() + vl.astype(np.float32).tobytes()
        info.append((an["name"], round(dur, 2), len(chans)))
    open(a.dst, "wb").write(out)
    print(f"{a.dst}: {len(out)/1024:.0f} KB, nodes {len(nodes)}, meshes {len(meshes)}, tris {tris_before} -> {tris_after}")
    for x in info: print("  clip", x)


main()
