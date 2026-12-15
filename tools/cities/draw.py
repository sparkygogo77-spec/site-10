"""Draws a dumped design with the game's own block models and textures. No game, no Blender: a depth-buffered numpy picture.
python draw.py <client jar> <mod resources> <dump.txt> <out.png> [yaw] [pitch] [width] [cut z]     (textures stay on this PC)"""
import sys, json, zipfile, io, math, os
import numpy as np
from PIL import Image, ImageFilter

jar, res, dump, out = sys.argv[1:5]
yaw, pitch, W = (float(sys.argv[i]) if len(sys.argv) > i else d for i, d in ((5, 205), (6, 24), (7, 1100)))
cut = int(sys.argv[8]) if len(sys.argv) > 8 else None
W = int(W)
Z = zipfile.ZipFile(jar)
names = set(Z.namelist())


def raw(kind, rid, ext):
    ns, p = rid.split(":") if ":" in rid else ("minecraft", rid)
    f = "assets/%s/%s/%s%s" % (ns, kind, p, ext)
    if os.path.exists(os.path.join(res, f)):
        return open(os.path.join(res, f), "rb").read()
    return Z.read(f) if f in names else None


models, states, tex = {}, {}, {}


def model(rid):
    if rid in models:
        return models[rid]
    d = raw("models", rid, ".json")
    m = json.loads(d) if d else {}
    t, el = {}, None
    if m.get("parent") and not m["parent"].startswith("builtin"):
        t, el = model(m["parent"])
    t = {**t, **m.get("textures", {})}
    models[rid] = (t, m.get("elements", el))
    return models[rid]


def texture(rid):
    if rid not in tex:
        d = raw("textures", rid, ".png")
        if d is None:
            tex[rid] = np.full((16, 16, 4), (255, 0, 255, 255), np.uint8)
        else:
            im = Image.open(io.BytesIO(d)).convert("RGBA")
            tex[rid] = np.asarray(im.crop((0, 0, im.width, min(im.width, im.height))).resize((16, 16), 0))
    return tex[rid]


def rot(p, axis, deg, o):
    a = math.radians(deg)
    c, s = round(math.cos(a), 6), round(math.sin(a), 6)
    x, y, z = p[0] - o[0], p[1] - o[1], p[2] - o[2]
    if axis == "x":
        y, z = y * c - z * s, y * s + z * c
    elif axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + o[0], y + o[1], z + o[2])


FACE = {"north": ((1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)), "south": ((0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)), "west": ((0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)),
        "east": ((1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)), "up": ((0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)), "down": ((0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0))}
GLOWS = ("lamp", "lantern", "lava", "magma", "campfire", "sea_lantern", "fire", "crystal", "torch")


def quads(state):
    """[(4 corners, 4 uvs, texture, glow)] of one state, in block units."""
    if state in states:
        return states[state]
    name, _, p = state.partition("[")
    props = dict(x.split("=") for x in p.rstrip("]").split(",")) if p else {}
    short = name.split(":")[1]
    use = []
    if short in ("water", "lava"):
        use = None
    else:
        d = raw("blockstates", name, ".json")
        j = json.loads(d) if d else {}
        if "variants" in j:
            best = None
            for k, v in j["variants"].items():
                want = dict(x.split("=") for x in k.split(",")) if k else {}
                miss = sum(1 for a, b in want.items() if a in props and props[a] != b)
                unset = sum(1 for a, b in want.items() if a not in props and b not in ("false", "straight", "0", "none", "y", "bottom", "floor", "1"))
                if miss == 0 and (best is None or unset < best[0]):
                    best = (unset, v)
            if best:
                use = [best[1][0] if isinstance(best[1], list) else best[1]]
        for part in j.get("multipart", []):
            def ok(w):
                if "OR" in w: return any(ok(x) for x in w["OR"])
                if "AND" in w: return all(ok(x) for x in w["AND"])
                return all((props.get(a, "false") in str(b).split("|")) for a, b in w.items())
            if "when" not in part or ok(part["when"]):
                ap = part["apply"]
                use.append(ap[0] if isinstance(ap, list) else ap)
    q = []
    glow = any(g in short for g in GLOWS)
    if use is None:
        t = "minecraft:block/%s_still" % short
        for f, c in FACE.items():
            q.append(([(x, y * 0.88, z) for x, y, z in c], ((0, 0), (1, 0), (1, 1), (0, 1)), t, short == "lava"))
    if short.endswith("_bed"):
        col = "minecraft:block/%s_wool" % short[:-4]
        for f, c in FACE.items():
            q.append(([(x, y * 0.56, z) for x, y, z in c], ((0, 0), (1, 0), (1, 1), (0, 1)), col, False))
    for u in use or []:
        t, els = model(u["model"])
        for e in els or []:
            a, b = e["from"], e["to"]
            for f, fd in e["faces"].items():
                c = [tuple((b if v else a)[i] / 16 for i, v in enumerate(k)) for k in FACE[f]]
                if "rotation" in e and "axis" in e["rotation"]:
                    r = e["rotation"]
                    c = [rot(k, r["axis"], r["angle"], [o / 16 for o in r["origin"]]) for k in c]
                uv = fd.get("uv") or {"north": (16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]), "south": (a[0], 16 - b[1], b[0], 16 - a[1]), "west": (a[2], 16 - b[1], b[2], 16 - a[1]),
                                      "east": (16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]), "up": (a[0], a[2], b[0], b[2]), "down": (a[0], 16 - b[2], b[0], 16 - a[2])}[f]
                u0, v0, u1, v1 = [x / 16 for x in uv]
                uvs = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
                n = int(fd.get("rotation", 0)) // 90
                uvs = uvs[-n:] + uvs[:-n] if n else uvs
                for ax in ("x", "y"):
                    if u.get(ax):
                        c = [rot(k, ax, -u[ax], (0.5, 0.5, 0.5)) for k in c]
                tx = fd["texture"]
                for _ in range(8):
                    if isinstance(tx, dict): tx = tx.get("sprite", "")
                    if not tx.startswith("#"): break
                    tx = t.get(tx[1:], "missing")
                q.append((c, uvs, tx, glow))
    states[state] = q
    return q


cells = {}
for l in open(dump, encoding="utf-8"):
    x, y, z, s = l.rstrip("\n").split(" ", 3)
    if s.endswith("air") or "minecraft:light[" in s or cut is not None and int(z) < cut:
        continue
    cells[int(x), int(y), int(z)] = s
full = lambda s: s is not None and len(quads(s)) == 6 and "glass" not in s and "crystal" not in s and "leaves" not in s and "water" not in s and "_bed" not in s and all(v in (0, 1) for c, *_ in quads(s) for k in c for v in k)
isfull = {s: full(s) for s in set(cells.values())}
P, U, T, G, N = [], [], [], [], []
tid = {}
miss = set()
for (x, y, z), s in cells.items():
    if y < -5: continue
    qs = quads(s)
    if not qs: miss.add(s.split("[")[0])
    nb = [isfull.get(cells.get((x + a, y + b, z + c)), False) for a, b, c in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))]
    if all(nb): continue
    for c, uv, t, g in qs:
        for i, (ax, v) in enumerate(((0, 1), (0, 0), (1, 1), (1, 0), (2, 1), (2, 0))):
            if nb[i] and all(abs(k[ax] - v) < 1e-4 for k in c): break
        else:
            P.append([(k[0] + x, k[1] + y, k[2] + z) for k in c]); U.append(uv); T.append(tid.setdefault(t, len(tid))); G.append(g)
P, U, T, G = np.array(P, np.float32), np.array(U, np.float32), np.array(T), np.array(G)
atlas = np.stack([texture(t) for t in tid]).astype(np.float32) / 255
for i, t in enumerate(tid):
    if "leaves" in t or "grass" in t: atlas[i, ..., :3] *= (0.45, 0.65, 0.35)
    if "water" in t: atlas[i, ..., :3] *= (0.25, 0.45, 0.9)
print(os.path.basename(out), len(P), "faces", "no model:" if miss else "", *miss)
if os.environ.get("GLB"):
    # The same faces as one .glb the Builder can turn: every tile in a cell of its own, light-giving blocks in a second material.
    n = math.ceil(math.sqrt(len(tid))); C = 32
    sheet = np.zeros((n * C, n * C, 4), np.float32)
    for i in range(len(tid)):
        t = np.pad(atlas[i], ((8, 8), (8, 8), (0, 0)), mode="edge")
        sheet[i // n * C:(i // n + 1) * C, i % n * C:(i % n + 1) * C] = t
    buf = io.BytesIO(); Image.fromarray((np.clip(sheet, 0, 1) * 255).astype(np.uint8)).save(buf, "PNG", optimize=True)
    off = np.stack([T % n, T // n], 1)[:, None]
    uv = (off * C + 8 + np.clip(U, 0.004, 0.996) * 16) / (n * C)
    mid = np.array([(P[..., 0].min() + P[..., 0].max()) / 2, 0, (P[..., 2].min() + P[..., 2].max()) / 2], np.float32)
    nn = np.cross(P[:, 1] - P[:, 0], P[:, 3] - P[:, 0]); nn = -nn / (np.linalg.norm(nn, axis=1, keepdims=True) + 1e-9)
    blob, views, acc, prims = b"", [], [], []
    def add(arr, typ, comp, target):
        global blob
        arr = np.ascontiguousarray(arr); views.append(dict(buffer=0, byteOffset=len(blob), byteLength=arr.nbytes, target=target))
        flat = arr.reshape(len(arr), -1)
        acc.append(dict(bufferView=len(views) - 1, componentType=comp, count=len(arr), type=typ, min=[float(v) for v in flat.min(0)], max=[float(v) for v in flat.max(0)]))
        blob += arr.tobytes() + b"\0" * (-arr.nbytes % 4)
        return len(acc) - 1
    for m, pick in enumerate((~G, G)):
        if not pick.any(): continue
        k = int(pick.sum()); ix = (np.arange(k)[:, None] * 4 + np.array([0, 3, 2, 0, 2, 1])).ravel().astype(np.uint32)
        prims.append(dict(attributes=dict(POSITION=add((P[pick] - mid).reshape(-1, 3).astype(np.float32), "VEC3", 5126, 34962), NORMAL=add(np.repeat(nn[pick], 4, 0).astype(np.float32), "VEC3", 5126, 34962),
                          TEXCOORD_0=add(uv[pick].reshape(-1, 2).astype(np.float32), "VEC2", 5126, 34962)), indices=add(ix, "SCALAR", 5125, 34963), material=m))
    views.append(dict(buffer=0, byteOffset=len(blob), byteLength=len(buf.getvalue()))); blob += buf.getvalue(); blob += b"\0" * (-len(blob) % 4)
    base = dict(pbrMetallicRoughness=dict(baseColorTexture=dict(index=0), metallicFactor=0, roughnessFactor=1), alphaMode="MASK", alphaCutoff=0.35, doubleSided=True)
    js = json.dumps(dict(asset=dict(version="2.0", generator="mc-cities/tools/cities/draw.py"), scene=0, scenes=[dict(nodes=[0])], nodes=[dict(mesh=0, name="building")], meshes=[dict(primitives=prims)],
        materials=[dict(base, name="blocks"), dict(base, name="light", emissiveTexture=dict(index=0), emissiveFactor=[1, 1, 1])], textures=[dict(source=0, sampler=0)], samplers=[dict(magFilter=9728, minFilter=9728)],
        images=[dict(bufferView=len(views) - 1, mimeType="image/png")], accessors=acc, bufferViews=views, buffers=[dict(byteLength=len(blob))])).encode()
    js += b" " * (-len(js) % 4)
    with open(os.environ["GLB"], "wb") as f:
        f.write(b"glTF" + np.array([2, 28 + len(js) + len(blob), len(js)], "<u4").tobytes() + b"JSON" + js + np.array([len(blob)], "<u4").tobytes() + b"BIN\0" + blob)
    size = P.max((0, 1)) - P.min((0, 1))
    json.dump(dict(model=os.path.basename(os.environ["GLB"])[:-4], view="model", units="blocks (1 block = 1 m)", lane="CITIES", kind="building", faces=len(P), size=dict(width_blocks=float(size[0]), height_blocks=float(size[1]), depth_blocks=float(size[2])),
                   source="mc-cities/tools/cities (the same plan the game will build)", clips=[]), open(os.environ["GLB"][:-4] + ".card.json", "w"), indent=1)
ya, pa = math.radians(yaw), math.radians(pitch)
R = np.array([[math.cos(ya), 0, math.sin(ya)], [math.sin(ya) * math.sin(pa), math.cos(pa), -math.cos(ya) * math.sin(pa)], [-math.sin(ya) * math.cos(pa), math.sin(pa), math.cos(ya) * math.cos(pa)]], np.float32)
nrm = np.cross(P[:, 1] - P[:, 0], P[:, 3] - P[:, 0])
nrm = -nrm / (np.linalg.norm(nrm, axis=1, keepdims=True) + 1e-9)
V = P @ R.T
lo, hi = V[..., :2].min((0, 1)), V[..., :2].max((0, 1))
sc = (W - 40) / (hi[0] - lo[0]) if (hi[0] - lo[0]) * 1.2 > (hi[1] - lo[1]) else (W * 1.2 - 40) / (hi[1] - lo[1])
H = int((hi[1] - lo[1]) * sc) + 40
W = int((hi[0] - lo[0]) * sc) + 40
col = np.zeros((H * W, 3), np.float32); col[:] = (0.46, 0.55, 0.66)
zb = np.full(H * W, -1e9, np.float32); em = np.zeros((H * W, 3), np.float32)
sun = np.array([-0.45, 0.75, -0.5]); sun /= np.linalg.norm(sun)
shade = 0.42 + 0.62 * np.clip(np.abs(nrm @ sun) * ((nrm @ sun) > 0), 0, 1)
shade = np.where(np.abs(nrm[:, 1]) < 0.1, shade, shade + 0.06)
step = max(2, int(sc * 1.45) + 1)
g = (np.arange(step) + 0.5) / step
a, b = [k.ravel() for k in np.meshgrid(g, g)]
for i in range(0, len(P), 4000):
    v, u = V[i:i + 4000], U[i:i + 4000]
    p = v[:, 0, None] + (v[:, 1, None] - v[:, 0, None]) * a[None, :, None] + (v[:, 3, None] - v[:, 0, None]) * b[None, :, None]
    q = u[:, 0, None] + (u[:, 1, None] - u[:, 0, None]) * a[None, :, None] + (u[:, 3, None] - u[:, 0, None]) * b[None, :, None]
    c = atlas[T[i:i + 4000]][np.arange(len(v))[:, None], np.clip((q[..., 1] * 16).astype(int), 0, 15), np.clip((q[..., 0] * 16).astype(int), 0, 15)]
    px = ((p[..., 0] - lo[0]) * sc + 20).astype(int); py = (H - 20 - (p[..., 1] - lo[1]) * sc).astype(int)
    keep = (c[..., 3] > 0.35) & (px >= 0) & (px < W) & (py >= 0) & (py < H)
    idx = (py * W + px)[keep]; d = p[..., 2][keep]
    gl = np.broadcast_to(G[i:i + 4000, None], keep.shape)[keep]
    c3 = c[..., :3][keep] * np.where(gl, 1.15, np.broadcast_to(shade[i:i + 4000, None], keep.shape)[keep])[:, None]
    o = np.argsort(d); idx, d, c3, gl = idx[o], d[o], c3[o], gl[o]
    w = d >= zb[idx]
    col[idx[w]] = c3[w]; em[idx[w]] = c3[w] * gl[w][:, None]; zb[idx[w]] = d[w]
z = zb.reshape(H, W); far = z < -1e8
ao = np.zeros((H, W), np.float32)
zz = np.where(far, -1e3, z)
for r in (2, 5, 11):
    for dx, dy in ((r, 0), (-r, 0), (0, r), (0, -r)):
        df = np.roll(zz, (dy, dx), (0, 1)) - zz
        ao += np.clip(df, 0, 1.2) * (df < 6)
c = col.reshape(H, W, 3) * (1 - np.clip(ao * 0.045, 0, 0.5) * ~far)[..., None]
e = Image.fromarray((np.clip(em.reshape(H, W, 3), 0, 1) * 255).astype(np.uint8))
for r in (4, 14):
    c += np.asarray(e.filter(ImageFilter.GaussianBlur(r))).astype(np.float32) / 255 * 0.26
Image.fromarray((np.clip(c, 0, 1) ** 0.85 * 255).astype(np.uint8)).save(out)
