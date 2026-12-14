"""Deep life: blocky creatures in one small file (.vox) that VoxModel.java draws.

Two ways in, one way out:
  * from_glb(): one of J's Builder creatures (rigid parts, colours on the corners) is cut into cubes, part by part;
  * Part / Creature: a new creature written as painted cubes on joints (tools/deeplife_mobs.py).
Every outside face of every cube is kept, faces of one colour that touch become one, and three sizes of cube are stored
so a far creature costs little. Needs numpy and Pillow only.

File (little endian): "VXM1" | nodes | palette | levels | clips. The reader is VoxModel.java; keep both in step.
"""
import struct, math, re, sys
import numpy as np

DIRS = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]


def quat(axis, deg):
    a = math.radians(deg) / 2
    s = math.sin(a)
    return np.array([axis[0] * s, axis[1] * s, axis[2] * s, math.cos(a)])


def qmul(a, b):
    ax, ay, az, aw = a
    bx, by, bz, bw = b
    return np.array([aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx,
                     aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz])


def euler(x=0, y=0, z=0):
    """Turn in degrees: about Y first, then X, then Z (as a creature yaws, pitches and rolls)."""
    return qmul(qmul(quat((0, 1, 0), y), quat((1, 0, 0), x)), quat((0, 0, 1), z))


def qmat(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def trs(t, q, s):
    m = np.eye(4)
    m[:3, :3] = qmat(q) * np.array(s)
    m[:3, 3] = t
    return m


# ---- cubes to faces ------------------------------------------------------------------------------------------------
def faces(vox):
    """vox: {(x,y,z): palette index}. Outside faces, greedily joined: rows of (dir, pal, x, y, z, w, h)."""
    if not vox: return []
    P = np.array(list(vox.keys()), dtype=np.int32)
    C = np.array(list(vox.values()), dtype=np.int32)
    lo = P.min(0) - 1
    dim = P.max(0) - lo + 2
    g = np.full(dim, -1, np.int32)
    q = P - lo
    g[q[:, 0], q[:, 1], q[:, 2]] = C
    solid = g >= 0
    # Air that can be reached from outside; holes inside a body are not worth a face.
    out = np.zeros_like(solid)
    out[0, :, :] = out[-1, :, :] = out[:, 0, :] = out[:, -1, :] = out[:, :, 0] = out[:, :, -1] = True
    free = ~solid
    while True:
        n = out.copy()
        n[1:] |= out[:-1]; n[:-1] |= out[1:]
        n[:, 1:] |= out[:, :-1]; n[:, :-1] |= out[:, 1:]
        n[:, :, 1:] |= out[:, :, :-1]; n[:, :, :-1] |= out[:, :, 1:]
        n &= free
        if (n == out).all(): break
        out = n
    rows = []
    for d, (dx, dy, dz) in enumerate(DIRS):
        show = solid & np.roll(out, (-dx, -dy, -dz), (0, 1, 2))
        ax = d // 2
        u, v = [(1, 2), (2, 0), (0, 1)][ax]   # the two axes of the face, in turning order
        for s in range(dim[ax]):
            sl = np.take(show, s, ax)
            if not sl.any(): continue
            col = np.where(sl, np.take(g, s, ax), -1)
            if u > v: col = col.T   # rows along u, columns along v
            nu, nv = col.shape
            for a in range(nu):
                b = 0
                while b < nv:
                    c = col[a, b]
                    if c < 0:
                        b += 1
                        continue
                    h = 1
                    while b + h < nv and h < 250 and col[a, b + h] == c: h += 1
                    w = 1
                    while a + w < nu and w < 250 and (col[a + w, b:b + h] == c).all(): w += 1
                    col[a:a + w, b:b + h] = -1
                    at = [0, 0, 0]
                    at[ax] = s; at[u] = a; at[v] = b
                    rows.append((d, int(c), *(int(at[k] + lo[k]) for k in range(3)), w, h))
                    b += h
    return rows


class Model:
    """Joints, painted parts and clips, ready to write."""

    def __init__(self):
        self.nodes = []       # (parent, t, q, s, mesh or -1, name)
        self.palette = []     # (r, g, b, glow)
        self.levels = [[]]    # per level, per mesh: (cell, origin, rows)
        self.clips = []       # (name, seconds, loop, fps, {(node, path): array keys x 3/4})

    def index(self, name):
        return next(i for i, n in enumerate(self.nodes) if n[5] == name)

    def colour(self, rgb, glow=0):
        c = (*(int(max(0, min(255, round(v)))) for v in rgb), glow)
        if c not in self.palette: self.palette.append(c)
        i = self.palette.index(c)
        assert i < 256, 'too many colours'
        return i

    def write(self, dst):
        o = bytearray(b'VXM1') + struct.pack('<H', len(self.nodes))
        for p, t, q, s, m, _ in self.nodes: o += struct.pack('<h10fH', p, *t, *q, *s, m + 1)
        o += struct.pack('<H', len(self.palette))
        for c in self.palette: o += struct.pack('<4B', *c)
        o += struct.pack('<BH', len(self.levels), len(self.levels[0]))
        counts = []
        for lv in self.levels:
            n = 0
            for cell, org, rows in lv:
                o += struct.pack('<4fI', cell, *org, len(rows))
                for r in rows: o += struct.pack('<BBhhhBB', *r)
                n += len(rows)
            counts.append(n)
        o += struct.pack('<H', len(self.clips))
        for name, dur, loop, fps, ch in self.clips:
            nb = name.encode()
            keys = max([len(v) for v in ch.values()] + [1])
            o += struct.pack('<B', len(nb)) + nb + struct.pack('<fBfHH', dur, 1 if loop else 0, fps, keys, len(ch))
            for (node, path), v in ch.items():
                v = np.asarray(v, float)
                o += struct.pack('<HB', node, path)
                if path == 1:
                    v = v / np.linalg.norm(v, axis=1, keepdims=True)
                    for k in range(1, len(v)):
                        if (v[k] * v[k - 1]).sum() < 0: v[k] = -v[k]
                    o += np.round(v * 32767).astype('<i2').tobytes()
                else:
                    lo, hi = v.min(0), v.max(0)
                    sc = np.maximum((hi - lo) / 65535, 1e-9)
                    o += struct.pack('<6f', *lo, *sc) + np.round((v - lo) / sc).astype('<u2').tobytes()
        with open(dst, 'wb') as f: f.write(o)
        print(f'{str(dst).replace(chr(92), "/").split("/")[-1]}: {len(o) / 1024:.0f} KB, {len(self.nodes)} joints, faces {counts}, '
              f'{len(self.palette)} colours, clips {[c[0] for c in self.clips]}')


# ---- new creatures, written as cubes ---------------------------------------------------------------------------------
class Part:
    """Cubes of one joint. Coordinates are cells from the joint: x right, y up, z to the tail (the head looks to -z)."""

    def __init__(self, name, parent=None, at=(0, 0, 0), turn=(0, 0, 0)):
        self.name, self.parent, self.at, self.turn, self.vox = name, parent, at, turn, {}

    def box(self, a, b, paint):
        for x in range(a[0], b[0]):
            for y in range(a[1], b[1]):
                for z in range(a[2], b[2]):
                    self.put(x, y, z, paint)
        return self

    def put(self, x, y, z, paint):
        c = paint(x, y, z) if callable(paint) else paint
        if c is not None: self.vox[(x, y, z)] = c

    def slab(self, z0, z1, shape, paint):
        """For each step along z: shape(z) -> (half width, bottom, top), a rounded-off box section."""
        for z in range(z0, z1):
            r = shape(z)
            if r is None: continue
            w, lo, hi = r
            mid, half = (lo + hi) / 2, max(0.5, (hi - lo) / 2)
            for x in range(-math.ceil(w), math.ceil(w)):
                for y in range(math.floor(lo), math.ceil(hi)):
                    ex, ey = abs(x + 0.5) / max(w, 0.5), abs(y + 0.5 - mid) / half
                    if ex ** 3 + ey ** 3 <= 1.0 or (w <= 1 and ey <= 1): self.put(x, y, z, paint)
        return self


class Creature(Model):
    """cell: the side of one cube in blocks."""

    def __init__(self, cell, parts, lods=(1,)):
        super().__init__()
        self.cell = cell
        names = [p.name for p in parts]
        self.nodes.append((-1, (0, 0, 0), (0, 0, 0, 1), (1, 1, 1), -1, '_top'))
        self.rest = {}
        self.levels = [[] for _ in lods]
        pal = {}
        for p in parts:
            q = euler(*p.turn)
            par = 0 if p.parent is None else names.index(p.parent) + 1
            self.rest[p.name] = (np.array(p.at, float) * cell, q)
            m = -1
            if p.vox:
                ids = {}
                for k, c in p.vox.items():
                    if c not in pal: pal[c] = self.colour(c[:3], c[3] if len(c) > 3 else 0)
                    ids[k] = pal[c]
                m = len(self.levels[0])
                for li, f in enumerate(lods):
                    if f == 1: small = ids
                    else:
                        votes = {}
                        for (x, y, z), c in ids.items(): votes.setdefault((x // f, y // f, z // f), []).append(c)
                        small = {k: max(set(v), key=v.count) for k, v in votes.items()}
                    self.levels[li].append((cell * f, (0, 0, 0), faces(small)))
            self.nodes.append((par, tuple(np.array(p.at, float) * cell), tuple(q), (1, 1, 1), m, p.name))

    def clip(self, name, seconds, loop, pose, fps=14):
        """pose(t, u) -> {part: {'r': (x, y, z) degrees, 't': (x, y, z) cells, 's': n or (x, y, z)}}, all added to the rest pose."""
        n = max(2, int(round(seconds * fps)) + 1)
        got = [pose(k * seconds / (n - 1), k / (n - 1)) for k in range(n)]
        ch = {}
        for part in sorted({p for g in got for p in g}):
            node = self.index(part)
            t0, q0 = self.rest[part]
            for key, path in (('t', 0), ('r', 1), ('s', 2)):
                if not any(key in g.get(part, {}) for g in got): continue
                rows = []
                for g in got:
                    v = g.get(part, {}).get(key)
                    if path == 0: rows.append(t0 + np.array(v or (0, 0, 0), float) * self.cell)
                    elif path == 1: rows.append(qmul(q0, euler(*(v or (0, 0, 0)))))
                    else: rows.append(np.array([1, 1, 1] if v is None else [v] * 3 if np.isscalar(v) else v, float))
                ch[(node, path)] = np.array(rows)
        self.clips.append((name, seconds, loop, (n - 1) / seconds, ch))


# ---- J's Builder creatures -------------------------------------------------------------------------------------------
def from_glb(src, keep_clips, cell, drop='', fine=(), lods=(1, 2, 4), colours=40, glow=None, grade=None, fps=9, bright=1.0):
    """cell: cube side in the model's blocks; fine: [(name pattern, cell)] for jaws and eyes; glow(r, g, b) -> 0..15."""
    sys.path.insert(0, r'C:\Users\Josh\Documents\LanternLive\creatures\_modelfix\slim')
    from slim_glb import read_glb, acc_read
    from PIL import Image
    g, b = read_glb(str(src))
    N = g['nodes']
    par = [-1] * len(N)
    for i, n in enumerate(N):
        for c in n.get('children', []): par[c] = i

    def read(k):
        a = g['accessors'][k]
        v = acc_read(g, b, k).astype(float)
        if a.get('normalized'): v = v / {5120: 127, 5121: 255, 5122: 32767, 5123: 65535}[a['componentType']]
        return v

    local = [trs(n.get('translation', (0, 0, 0)), n.get('rotation', (0, 0, 0, 1)), n.get('scale', (1, 1, 1))) for n in N]
    dropped = [bool(drop and re.search(drop, n.get('name') or '')) for n in N]
    for i in range(len(N)):
        k = i
        while k >= 0:
            if dropped[k]: dropped[i] = True
            k = par[k]
    meshes = {}   # bone -> triangles in its own space
    for i, n in enumerate(N):
        if 'mesh' not in n or dropped[i]: continue
        bone, m = (par[i], local[i]) if par[i] >= 0 and not n.get('children') else (i, np.eye(4))
        for pr in g['meshes'][n['mesh']]['primitives']:
            at = pr['attributes']
            P = acc_read(g, b, at['POSITION']).astype(float) @ m[:3, :3].T + m[:3, 3]
            ca = g['accessors'][at['COLOR_0']]
            C = acc_read(g, b, at['COLOR_0']).astype(float)[:, :3] / {5121: 255, 5123: 65535, 5126: 1}[ca['componentType']]
            T = acc_read(g, b, pr['indices']).reshape(-1, 3).astype(int) if 'indices' in pr else np.arange(len(P)).reshape(-1, 3)
            meshes.setdefault(bone, []).append((P[T], C[T].mean(1)))
    meshes = {k: (np.concatenate([a for a, _ in v]), np.concatenate([c for _, c in v])) for k, v in meshes.items()}
    need = set()
    for k in meshes:
        while k >= 0 and k not in need:
            need.add(k)
            k = par[k]
    order = []
    while len(order) < len(need):
        order += [i for i in sorted(need) if i not in order and (par[i] < 0 or par[i] in order)]
    back = {old: new for new, old in enumerate(order)}

    # One palette for the whole animal, in the game's colours (the file's are linear).
    allc = np.concatenate([c for _, c in meshes.values()])
    srgb = np.clip(allc, 0, 1) ** (1 / 2.2) * 255 * bright
    if grade: srgb = np.array(grade(srgb[:, 0], srgb[:, 1], srgb[:, 2])).T
    srgb = np.clip(srgb, 0, 255).astype(np.uint8)
    im = Image.fromarray(srgb[None], 'RGB').quantize(colours, method=Image.Quantize.MEDIANCUT, dither=0)
    pal = np.array(im.getpalette()[:colours * 3]).reshape(-1, 3)
    picked = np.array(im)[0]
    M = Model()
    M.palette = [(*map(int, p), int(glow(*map(int, p))) if glow else 0) for p in pal]
    M.levels = [[] for _ in lods]
    world = {}

    def w(i):
        if i not in world: world[i] = local[i] if par[i] < 0 else w(par[i]) @ local[i]
        return world[i]

    at = 0
    mesh_no = {}
    chosen = {}
    for k, (tri, c) in meshes.items():
        chosen[k] = picked[at:at + len(tri)]
        at += len(tri)
    for bone in order:
        n = N[bone]
        m = -1
        if bone in meshes:
            tri, _ = meshes[bone]
            size = np.linalg.norm(w(bone)[:3, 0])
            own = next((v for pat, v in fine if re.search(pat, n.get('name') or '')), cell)
            m = len(M.levels[0])
            for li, f in enumerate(lods):
                cs = max(own, cell * f) if f > 1 else own
                M.levels[li].append((cs / size, (0, 0, 0), faces(cubes(tri, chosen[bone], cs / size))))
        M.nodes.append((-1 if par[bone] < 0 else back[par[bone]], tuple(n.get('translation', (0, 0, 0))), tuple(n.get('rotation', (0, 0, 0, 1))),
                        tuple(n.get('scale', (1, 1, 1))), m, n.get('name') or ''))
    for an in g['animations']:
        hit = next((c for c in keep_clips if c[0] == an['name']), None)
        if not hit: continue
        name, loop, t0, t1 = hit[1], hit[2], hit[3] if len(hit) > 3 else 0, hit[4] if len(hit) > 4 else None
        chans = []
        dur = 0
        for c in an['channels']:
            node = c['target'].get('node')
            path = {'translation': 0, 'rotation': 1, 'scale': 2}.get(c['target']['path'])
            if node not in back or path is None or par[node] < 0: continue   # the top joint only moves the whole animal: the mob does that
            s = an['samplers'][c['sampler']]
            t, v = read(s['input']).reshape(-1), read(s['output'])
            dur = max(dur, t.max())
            chans.append((back[node], path, t, v))
        t1 = min(t1 or dur, dur)
        n = max(2, int(round((t1 - t0) * fps)) + 1)
        grid = np.linspace(t0, t1, n)
        ch = {}
        for node, path, t, v in chans:
            if path == 1:
                v = v.copy()
                for k in range(1, len(v)):
                    if (v[k] * v[k - 1]).sum() < 0: v[k] = -v[k]
            out = np.stack([np.interp(grid, t, v[:, k]) for k in range(v.shape[1])], 1)
            if np.abs(out - np.array(M.nodes[node][1 + path])).max() < 1e-4: continue
            ch[(node, path)] = out
        M.clips.append((name, float(t1 - t0), loop, (n - 1) / (t1 - t0), ch))
    got = {c[0] for c in M.clips}
    assert got == {c[1] for c in keep_clips}, f'missing clips: {set(c[1] for c in keep_clips) - got}'
    return M


def cubes(tri, colour, cell):
    """Which cubes a part's surface passes through, each with the colour most of its surface has."""
    a, e1, e2 = tri[:, 0], tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]
    nrm = np.cross(e1, e2)
    ln = np.linalg.norm(nrm, axis=1)
    ok = ln > 1e-14
    a, e1, e2, colour, nrm, ln = a[ok], e1[ok], e2[ok], colour[ok], nrm[ok], ln[ok]
    nrm = nrm / ln[:, None]
    longest = np.maximum(np.maximum(np.linalg.norm(e1, axis=1), np.linalg.norm(e2, axis=1)), np.linalg.norm(e1 - e2, axis=1))
    steps = np.clip(np.ceil(longest / (cell * 0.45)).astype(int), 1, 60)
    pts, cols, wts = [], [], []
    for s in np.unique(steps):
        m = steps == s
        for i in range(s):
            for j in range(s - i):
                u, v = (i + 1 / 3) / s, (j + 1 / 3) / s
                # a little inside the skin, so a flat side does not fill the cube beyond it
                pts.append(a[m] + e1[m] * u + e2[m] * v - nrm[m] * cell * 0.2)
                cols.append(colour[m])
                wts.append(ln[m] / (s * s))
    P, C, W = np.concatenate(pts), np.concatenate(cols).astype(np.int64), np.concatenate(wts)
    q = np.floor(P / cell).astype(np.int64)
    key = np.concatenate([q, C[:, None]], 1)
    u, inv = np.unique(key, axis=0, return_inverse=True)
    amount = np.bincount(inv.reshape(-1), W, len(u))
    out, best = {}, {}
    for (x, y, z, c), n in zip(u.tolist(), amount.tolist()):
        k = (x, y, z)
        if n > best.get(k, -1): best[k], out[k] = n, c
    return out


# ---- a look without the game ----------------------------------------------------------------------------------------
def picture(M, clip=None, t=0.0, yaw=35, pitch=15, size=420, level=0, dark=False, span=None, back=(24, 60, 96)):
    from PIL import Image, ImageDraw
    local = [[np.array(n[1], float), np.array(n[2], float), np.array(n[3], float)] for n in M.nodes]
    if clip:
        c = next(x for x in M.clips if x[0] == clip)
        for (node, path), v in c[4].items():
            k = min(len(v) - 1, int(round(t * c[3])))
            local[node][path] = np.asarray(v[k], float)
    W = []
    for i, n in enumerate(M.nodes):
        m = trs(*local[i])
        W.append(m if n[0] < 0 else W[n[0]] @ m)
    V = qmat(qmul(quat((1, 0, 0), pitch), quat((0, 1, 0), yaw)))
    quads = []
    for i, n in enumerate(M.nodes):
        if n[4] < 0: continue
        cell, _, rows = M.levels[level][n[4]]
        if not rows: continue
        R = np.array(rows, float)
        d = R[:, 0].astype(int)
        ax = d // 2
        uvs = np.array([(1, 2), (2, 0), (0, 1)])[ax]
        base = R[:, 2:5].copy()
        base[np.arange(len(R)), ax] += (d % 2 == 0)
        du = np.zeros_like(base); dv = np.zeros_like(base)
        du[np.arange(len(R)), uvs[:, 0]] = R[:, 5]
        dv[np.arange(len(R)), uvs[:, 1]] = R[:, 6]
        q = np.stack([base, base + du, base + du + dv, base + dv], 1) * cell
        m = V @ W[i][:3, :3]
        q = q @ m.T + V @ W[i][:3, 3]
        nn = np.array(DIRS, float)[d] @ m.T
        nn /= np.maximum(np.linalg.norm(nn, axis=1, keepdims=True), 1e-9)
        see = nn[:, 2] > 0.0
        for k in np.nonzero(see)[0]: quads.append((q[k, :, 2].mean(), q[k, :, :2], nn[k], M.palette[int(R[k, 1])]))
    quads.sort(key=lambda a: a[0])
    allp = np.concatenate([q[1] for q in quads])
    lo, hi = allp.min(0), allp.max(0)
    s = (size - 20) / (span or max(hi - lo))
    mid = (lo + hi) / 2
    im = Image.new('RGB', (size, size), (4, 8, 16) if dark else back)
    dr = ImageDraw.Draw(im)
    for _, p, nn, c in quads:
        sh = 1.0 if c[3] else (0.10 if dark else 0.62 + 0.38 * max(0, nn @ np.array([0.3, 0.85, 0.43])))
        dr.polygon([(size / 2 + (x - mid[0]) * s, size / 2 - (y - mid[1]) * s) for x, y in p], fill=tuple(int(v * sh) for v in c[:3]))
    return im


def sheet(pics, path, cols=4):
    from PIL import Image
    w, h = pics[0].size
    im = Image.new('RGB', (w * cols, h * math.ceil(len(pics) / cols)))
    for i, p in enumerate(pics): im.paste(p, (i % cols * w, i // cols * h))
    im.save(path)
