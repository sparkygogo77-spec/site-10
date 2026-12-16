"""MODPOLISH: pack a Builder creature .glb made of textured boxes into the game's CubeRig format.

  python tools/glb_to_cuberig.py in.glb NAME [--clips a,b,c] [--fps 12] [--scale 1.0]

Writes src/main/resources/assets/lanternring/cuberig/NAME.json and
src/main/resources/assets/lanternring/textures/entity/cuberig/NAME.png (and NAME_glow.png when the glb has an
emissive texture). The creature glbs are rigid parts on a node tree (no skin): every node becomes a CubeRig bone at its
rest pivot, every triangle a quad (its last corner twice), and every clip is sampled at --fps and written as the bone's
turn and shift relative to its parent in CubeRig's chain, so the game plays the very motion the Builder plays.
Keys a straight line between their neighbours already gives (to 0.4 degree / 0.05 px) are dropped.
The Builder glbs face -z, as CubeRig does; the lowest box of the rest pose is put on y 0.
"""
import sys, json, struct, argparse, base64, io, os, math
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring")
COMP = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NCOMP = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def read_glb(path):
    b = open(path, "rb").read()
    n = struct.unpack_from("<I", b, 12)[0]
    g = json.loads(b[20:20 + n])
    off = 20 + n
    bin_len = struct.unpack_from("<I", b, off)[0]
    return g, b[off + 8: off + 8 + bin_len]


def acc(g, b, i):
    a = g["accessors"][i]
    v = g["bufferViews"][a["bufferView"]]
    nc = NCOMP[a["type"]]
    dt = np.dtype(COMP[a["componentType"]])
    start = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    stride = v.get("byteStride", 0)
    cnt = a["count"]
    if stride and stride != dt.itemsize * nc:
        raw = np.frombuffer(b, np.uint8, stride * (cnt - 1) + dt.itemsize * nc, start)
        out = np.stack([np.frombuffer(raw[k * stride: k * stride + dt.itemsize * nc].tobytes(), dt) for k in range(cnt)])
    else:
        out = np.frombuffer(b, dt, cnt * nc, start).reshape(cnt, nc)
    out = out.astype(np.float64)
    if a.get("normalized"):
        out /= float(np.iinfo(dt).max)
    return out


def qmat(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def trs(t, r, s):
    m = np.eye(4)
    m[:3, :3] = qmat(r) * np.array(s)[None, :]
    m[:3, 3] = t
    return m


def slerp(a, b, f):
    a, b = np.array(a), np.array(b)
    d = np.dot(a, b)
    if d < 0:
        b, d = -b, -d
    if d > 0.9995:
        r = a + (b - a) * f
        return r / np.linalg.norm(r)
    th = math.acos(d)
    return (math.sin((1 - f) * th) * a + math.sin(f * th) * b) / math.sin(th)


def sample(times, vals, t, path, interp):
    if t <= times[0]:
        return vals[0]
    if t >= times[-1]:
        return vals[-1]
    k = int(np.searchsorted(times, t) - 1)
    f = (t - times[k]) / max(1e-9, times[k + 1] - times[k])
    if interp == "STEP":
        return vals[k]
    if path == "rotation":
        return slerp(vals[k], vals[k + 1], f)
    return vals[k] + (vals[k + 1] - vals[k]) * f


def euler(R):
    """CubeRig's six numbers turn as rotZ(c) rotY(-b) rotX(-a): R = Rz(g) Ry(be) Rx(al) with a=-al, b=-be, c=g."""
    be = -math.asin(max(-1.0, min(1.0, R[2, 0])))
    al = math.atan2(R[2, 1], R[2, 2])
    g = math.atan2(R[1, 0], R[0, 0])
    return -math.degrees(al), -math.degrees(be), math.degrees(g)


def _anc(parent, node, maybe):
    """Whether {@code maybe} is {@code node} or one of its ancestors."""
    while node >= 0:
        if node == maybe:
            return True
        node = parent[node]
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src")
    ap.add_argument("name")
    ap.add_argument("--clips", default="")
    ap.add_argument("--fps", type=float, default=12)
    ap.add_argument("--scale", type=float, default=1.0)
    ap.add_argument("--rename", default="", help="old=new,... clip names")
    ap.add_argument("--all-parts", action="store_true")
    a = ap.parse_args()
    g, b = read_glb(a.src)
    nodes = g["nodes"]
    parent = [-1] * len(nodes)
    for i, n in enumerate(nodes):
        for c in n.get("children", []):
            parent[c] = i
    order = []

    def visit(i):
        order.append(i)
        for c in nodes[i].get("children", []):
            visit(c)

    for i in range(len(nodes)):
        if parent[i] < 0:
            visit(i)

    def rest_local(i):
        n = nodes[i]
        if "matrix" in n:
            return np.array(n["matrix"]).reshape(4, 4).T
        return trs(n.get("translation", [0, 0, 0]), n.get("rotation", [0, 0, 0, 1]), n.get("scale", [1, 1, 1]))

    F = np.eye(4)  # the Builder glbs already face -z, as CubeRig does
    U = 16.0  # pixels to a block

    def worlds(local):
        W = [None] * len(nodes)
        for i in order:
            W[i] = local[i] if parent[i] < 0 else W[parent[i]] @ local[i]
        return W

    L0 = [rest_local(i) for i in range(len(nodes))]
    W0 = worlds(L0)
    at = [F @ W0[i] @ np.array([0, 0, 0, 1.0]) for i in range(len(nodes))]
    at = [np.array(p[:3]) * U for p in at]

    # ---- texture: the base colour images, stacked if there are several ----
    imgs = g.get("images", [])
    from PIL import Image

    def image(idx):
        im = g["images"][idx]
        if "bufferView" in im:
            v = g["bufferViews"][im["bufferView"]]
            data = b[v.get("byteOffset", 0): v.get("byteOffset", 0) + v["byteLength"]]
        else:
            data = base64.b64decode(im["uri"].split(",", 1)[1])
        return Image.open(io.BytesIO(data)).convert("RGBA")

    def tex_of(mat, key):
        if mat is None:
            return None
        m = g["materials"][mat]
        t = m.get("pbrMetallicRoughness", {}).get("baseColorTexture") if key == "base" else m.get("emissiveTexture")
        return None if t is None else g["textures"][t["index"]]["source"]

    used = []
    for m in g.get("meshes", []):
        for p in m["primitives"]:
            s = tex_of(p.get("material"), "base")
            if s is not None and s not in used:
                used.append(s)
    if not used:
        sys.exit("no base colour texture: use glb_to_lmob.py for vertex-colour models")
    sheets = [image(s) for s in used]
    W = max(s.width for s in sheets)
    H = sum(s.height for s in sheets)
    tex = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    vy = {}
    y = 0
    for s, im in zip(used, sheets):
        tex.paste(im, (0, y))
        vy[s] = (y / H, im.height / H, im.width / W)
        y += im.height
    any_glow = False
    for m in g.get("materials", []):
        pass

    quads = []
    bone_index = {i: k for k, i in enumerate(order)}
    names, seen = [], {}
    for i in order:
        n = nodes[i].get("name", "n%d" % i).replace("|", "_")
        if n in seen:
            seen[n] += 1
            n = "%s_%d" % (n, seen[n])
        else:
            seen[n] = 0
        names.append(n)
    glow_done = set()
    # The creature alone: props for its clips (stars, deep ones, boats, prey) sit beside a node named *_root.
    roots = [k for k, nd in enumerate(nodes) if (nd.get("name") or "").endswith("_root")]
    only = None
    if roots and not a.all_parts:
        only = set()
        for k in range(len(nodes)):
            j = k
            while j >= 0:
                if j in roots:
                    only.add(k)
                    break
                j = parent[j]
    for i in order:
        n = nodes[i]
        if "mesh" not in n or (only is not None and i not in only):
            continue
        M = F @ W0[i]
        for p in g["meshes"][n["mesh"]]["primitives"]:
            if p.get("mode", 4) != 4:
                continue
            P = acc(g, b, p["attributes"]["POSITION"])
            if "TEXCOORD_0" not in p["attributes"]:
                continue
            T = acc(g, b, p["attributes"]["TEXCOORD_0"])
            idx = acc(g, b, p["indices"]).astype(np.int64).reshape(-1, 3) if "indices" in p else np.arange(len(P)).reshape(-1, 3)
            s = tex_of(p.get("material"), "base")
            if s is None:
                continue
            oy, hy, wx = vy[s]
            e = tex_of(p.get("material"), "emit")
            lit = 0
            if e is not None:
                lit = 1
                if (s, e) not in glow_done:
                    gi = image(e).convert("RGB").resize(sheets[used.index(s)].size)
                    # Emissive maps are opaque with black where nothing glows: black must be see-through, or the
                    # glow pass paints the whole body black (crab, lizard-man, Cthulhu, 15 Dec).
                    gi = gi.convert("RGBA")
                    gi.putalpha(gi.convert("L").point(lambda v: 0 if v < 12 else min(255, v * 2)))
                    glow.paste(gi, (0, int(round(oy * H))))
                    glow_done.add((s, e))
                    any_glow = True
            Pw = (M @ np.c_[P, np.ones(len(P))].T).T[:, :3] * U
            uv = np.c_[T[:, 0] * wx, oy + T[:, 1] * hy]
            for tri in idx:
                v = Pw[tri]
                nrm = np.cross(v[1] - v[0], v[2] - v[0])
                ln = np.linalg.norm(nrm)
                if ln < 1e-9:
                    continue
                nrm /= ln
                # CubeRig draws corners 3,2,1,0: give them backwards so the game sees them in the glb's order
                cs = [tri[2], tri[2], tri[1], tri[0]]
                q = [bone_index[i], "", lit] + [round(float(x), 4) for x in nrm]
                for c in cs:
                    k = int(c)
                    q += [round(float(x), 3) for x in Pw[k]] + [round(float(uv[k, 0]), 6), round(float(uv[k, 1]), 6)]
                quads.append(q)

    # ---- clips ----
    want = [c for c in a.clips.split(",") if c]
    rename = dict(x.split("=") for x in a.rename.split(",") if x)
    clips = {}
    W0inv = [np.linalg.inv(m) for m in W0]
    for an in g.get("animations", []):
        cname = an.get("name", "clip%d" % len(clips))
        if want and cname not in want:
            continue
        ch = {}
        length = 0
        for c in an["channels"]:
            s = an["samplers"][c["sampler"]]
            tm = acc(g, b, s["input"])[:, 0]
            vl = acc(g, b, s["output"])
            path = c["target"].get("path")
            if path not in ("translation", "rotation", "scale"):
                continue
            ch[(c["target"]["node"], path)] = (tm, vl, s.get("interpolation", "LINEAR"))
            length = max(length, float(tm[-1]))
        if length <= 0:
            continue
        steps = max(2, int(round(length * a.fps)) + 1)
        tracks = {}
        frames = []
        for st in range(steps):
            t = length * st / (steps - 1)
            loc = []
            for i in range(len(nodes)):
                n = nodes[i]
                if "matrix" in n:
                    loc.append(L0[i])
                    continue
                tt = n.get("translation", [0, 0, 0])
                rr = n.get("rotation", [0, 0, 0, 1])
                ss = n.get("scale", [1, 1, 1])
                if (i, "translation") in ch:
                    tt = sample(*ch[(i, "translation")][:2], t, "translation", ch[(i, "translation")][2])
                if (i, "rotation") in ch:
                    rr = sample(*ch[(i, "rotation")][:2], t, "rotation", ch[(i, "rotation")][2])
                    rr = rr / np.linalg.norm(rr)
                if (i, "scale") in ch:
                    ss = sample(*ch[(i, "scale")][:2], t, "scale", ch[(i, "scale")][2])
                loc.append(trs(tt, rr, ss))
            Wt = worlds(loc)
            Rm, Om = {}, {}
            key = {}
            for i in order:
                D = F @ Wt[i] @ W0inv[i] @ F
                R = D[:3, :3]
                # take scale out (a squash in a clip only bends the turn a little)
                u, _, vt = np.linalg.svd(R)
                R = u @ vt
                o = (D @ np.r_[at[i] / U, 1.0])[:3] * U
                Rm[i], Om[i] = R, o
                pp = parent[i]
                Rp = Rm[pp] if pp >= 0 else np.eye(3)
                op = Om[pp] if pp >= 0 else np.zeros(3)
                ap_ = at[pp] if pp >= 0 else np.zeros(3)
                lr = Rp.T @ R
                lt = Rp.T @ (o - op) - (at[i] - ap_)
                key[i] = list(euler(lr)) + list(lt)
            frames.append((t, key))
        for i in order:
            if only is not None and i not in only and not any(_anc(parent, r, i) for r in roots):
                continue
            seq = np.array([[f[0]] + f[1][i] for f in frames])
            for c in (1, 2, 3):
                seq[:, c] = np.degrees(np.unwrap(np.radians(seq[:, c])))
            if np.all(np.abs(seq[:, 1:4]) < 0.05) and np.all(np.abs(seq[:, 4:7]) < 0.01):
                continue
            keep = [0]
            for k in range(1, len(seq) - 1):
                a0 = seq[keep[-1]]
                a1 = seq[k + 1]
                f = (seq[k, 0] - a0[0]) / max(1e-9, a1[0] - a0[0])
                lin = a0 + (a1 - a0) * f
                if np.any(np.abs(lin[1:4] - seq[k, 1:4]) > 0.4) or np.any(np.abs(lin[4:7] - seq[k, 4:7]) > 0.05):
                    keep.append(k)
            keep.append(len(seq) - 1)
            tracks[names[bone_index[i]]] = [[round(float(x), 3) for x in seq[k]] for k in keep]
        out_name = rename.get(cname, cname)
        loop = not any(w in out_name for w in ("death", "die", "hurt", "bite", "roar", "attack", "swipe", "strike", "lunge", "stomp", "slam", "throw", "rise", "dive", "breach", "scream"))
        clips[out_name] = dict(len=round(length, 4), loop=loop, prop=False, tracks=tracks)

    # Feet on the ground: the lowest box of the rest pose stands at y 0, so the mob never floats or sinks.
    if quads:
        drop = min(min(q[7], q[12], q[17], q[22]) for q in quads)
        for q in quads:
            for c in range(4):
                q[7 + c * 5] = round(q[7 + c * 5] - drop, 3)
        at = [np.array([p[0], p[1] - drop, p[2]]) for p in at]
    bones = []
    for i in order:
        pp = parent[i]
        bones.append(dict(n=names[bone_index[i]], p=None if pp < 0 else names[bone_index[pp]], at=[round(float(x), 3) for x in at[i]]))
    out = dict(size=1, scale=a.scale, bones=bones, quads=quads, clips=clips)
    os.makedirs(os.path.join(ASSETS, "cuberig"), exist_ok=True)
    os.makedirs(os.path.join(ASSETS, "textures", "entity", "cuberig"), exist_ok=True)
    jp = os.path.join(ASSETS, "cuberig", a.name + ".json")
    with open(jp, "w") as f:
        json.dump(out, f, separators=(",", ":"))
    tex.save(os.path.join(ASSETS, "textures", "entity", "cuberig", a.name + ".png"))
    glow.save(os.path.join(ASSETS, "textures", "entity", "cuberig", a.name + "_glow.png"))
    lo = np.min([q[6:9] for q in quads], axis=0) if quads else [0, 0, 0]
    hi = np.max([q[6:9] for q in quads], axis=0) if quads else [0, 0, 0]
    print("%s: %d bones, %d quads, %d clips, %d KB json, tex %dx%d, glow=%s, box px lo=%s hi=%s" % (
        a.name, len(bones), len(quads), len(clips), os.path.getsize(jp) >> 10, W, H, any_glow,
        np.round(lo, 1).tolist(), np.round(hi, 1).tolist()))


if __name__ == "__main__":
    main()
