"""BLUEVILLAGE: box rigs with pixel textures and keyed clips, written once for the game and the Builder.

A Rig is bones (parent, pivot), boxes (a material per box, painted to pixels on every face) and clips.
 - game:    assets/lanternring/cuberig/<name>.json + textures/entity/cuberig/<name>.png and <name>_glow.png (CubeRig.java)
 - Builder: <name>.glb (same boxes, same clips, baked at 20 fps) and <name>.bbmodel
Space: Blockbench pixels (16 to a block), y up, the model faces -z, its right hand is +x.
Clip angles are in the sense Minecraft's own model parts use (an arm at x = -90 points ahead), see quat().
"""
import base64, io, json, math, struct
from PIL import Image

D = 2  # painted pixels per model pixel


def h(*a):
    n = 2166136261
    for v in a:
        n = ((n ^ (int(v * 7) & 0xFFFF)) * 16777619) & 0xFFFFFFFF
        n ^= n >> 13
    return (n % 1000) / 1000


def mix(a, b, f):
    return tuple(int(a[i] + (b[i] - a[i]) * f) for i in range(3))


def mul(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


GLOW = (110, 200, 255)
CORE = (215, 244, 255)
BASE = {
    "suit": (17, 36, 92), "suitd": (10, 20, 54), "wood": (24, 46, 108), "oak": (150, 108, 62), "dark": (70, 46, 28),
    "iron": (164, 176, 194), "steel": (94, 106, 128), "gold": (226, 176, 62), "blue": (38, 92, 200), "white": (226, 234, 244),
    "cush": (44, 104, 214), "straw": (216, 180, 88), "leather": (122, 74, 40), "hide": (164, 106, 60), "wool": (232, 230, 222), "paper": (232, 220, 184),
    "apron": (74, 82, 104), "red": (170, 52, 48), "green": (74, 130, 62), "black": (26, 28, 36), "skin": (189, 139, 114),
    "coat": (222, 224, 226), "coatd": (184, 190, 198), "mane": (72, 78, 94), "hoof": (44, 42, 46), "muzzle": (92, 92, 104), "pink": (206, 150, 140),
    "glass": (92, 170, 235), "stone": (134, 138, 146), "eye": (20, 22, 30),
}
EMBLEM = None


def paint(mat, w, hh, face, seed):
    """One face as two pixel grids: colour and glow. face: n s e w u d."""
    col, glo = [], []
    b = BASE.get(mat.split(":")[0], (200, 0, 200))
    shade = {"u": 1.12, "d": 0.62, "n": 1.0, "s": 0.92, "e": 0.86, "w": 0.86}[face]
    if EMBLEM is not None and mat == "emblem":
        e = EMBLEM.resize((w, hh), Image.NEAREST).convert("RGBA")
        g = Image.new("RGBA", (w, hh), (0, 0, 0, 0))
        for y in range(hh):
            for x in range(w):
                p = e.getpixel((x, y))
                if p[2] > 180 and p[1] > 120:
                    g.putpixel((x, y), p)
        return e, g
    img = Image.new("RGBA", (w, hh))
    glow = Image.new("RGBA", (w, hh), (0, 0, 0, 0))
    for y in range(hh):
        for x in range(w):
            n = h(x, y, seed)
            n2 = h(x // 2, y // 2, seed + 9)
            f = shade * (0.93 + 0.14 * n2)
            c = b
            # light falls from above: a brighter top row, a darker foot and edges
            if face not in "ud":
                f *= 1.07 - 0.2 * (y / max(1, hh - 1))
            edge = min(x, y, w - 1 - x, hh - 1 - y)
            if edge == 0 and w > 3 and hh > 3:
                f *= 0.8 if (x == w - 1 or y == hh - 1) else 1.1
            g = None
            if mat in ("wood", "oak", "dark"):
                long_x = w >= hh
                u, v = (x, y) if long_x else (y, x)
                plank = v // 6
                if v % 6 == 5:
                    f *= 0.66
                elif h(u // 5, v, seed + plank) > 0.72:
                    f *= 0.86
                if (u + plank * 11) % 26 == 0:
                    f *= 0.72
            elif mat in ("iron", "steel", "gold"):
                f *= 1.0 + 0.22 * math.sin((x + y) * 0.7 + seed)
                if h(x, y, seed + 4) > 0.95:
                    f *= 1.25
            elif mat in ("wool",):
                f *= 0.86 + 0.24 * h(x // 2, (y + x // 3) // 2, seed)
            elif mat in ("straw",):
                f *= 0.8 + 0.3 * ((x + (y // 2) * 3) % 4 > 0)
            elif mat in ("cush",):
                if x % 8 == 4 and y % 8 == 4:
                    c = BASE["gold"]
                elif (x + y) % 8 == 0 or (x - y) % 8 == 0:
                    f *= 0.78
            elif mat in ("blue", "white", "suit", "suitd", "apron"):
                f *= 0.95 + 0.08 * ((x ^ y) & 1)
            elif mat in ("leather", "hide"):
                if edge == 1 and (x + y) % 3 == 0 and w > 7 and hh > 5:
                    c = mix(b, (236, 206, 150), 0.6)
            elif mat == "paper":
                if y % 4 == 2 and edge > 1 and h(x // 3, y, seed) > 0.3:
                    c = (120, 110, 104)
            elif mat in ("coat", "coatd"):
                d = h((x + 1) // 3, (y + 1) // 3, seed + 3)
                if d > 0.8:
                    f *= 0.84
                elif d < 0.15:
                    f *= 1.07
            elif mat == "mane":
                f *= 0.78 + 0.4 * ((x + h(x, 0, seed) * 2) % 3 > 1)
            elif mat == "stone":
                f *= 0.85 + 0.25 * n
            elif mat == "glow":
                c = mix(GLOW, CORE, max(0, min(1, edge / max(1, min(w, hh) / 2))))
                f, g = 1, c
            elif mat == "lamp":
                cx, cy = abs(x - (w - 1) / 2) / max(1, w / 2), abs(y - (hh - 1) / 2) / max(1, hh / 2)
                c = mix(CORE, (46, 132, 255), min(1, (cx * cx + cy * cy) * 0.9))
                f, g = 1, c
            elif mat == "panel":
                # navy lacquer with a circuit line running round the middle of the panel
                c = BASE["wood"]
                ring = 3
                if edge == ring and w > 14 and hh > 10 and not (x in range(w // 2 - 2, w // 2 + 2)):
                    g = mix(GLOW, CORE, 0.45)
                elif edge in (ring - 1, ring + 1) and w > 14 and hh > 10:
                    c = mix(c, (40, 110, 220), 0.45)
                elif edge > ring + 1 and (x + y // 2) % 13 == 0:
                    f *= 0.86
            elif mat == "line":
                c = BASE["suit"]
                mid = (hh // 2 if w >= hh else w // 2)
                v = y if w >= hh else x
                if abs(v - mid) < 1 and (x + y) % 9 != 0:
                    g = mix(GLOW, CORE, 0.5)
            c = mul(c, f) if g is None else g
            img.putpixel((x, y), c + (255,))
            if g is not None:
                glow.putpixel((x, y), g + (255,))
    return img, glow


class Rig:
    def __init__(self, name, scale=1.0):
        self.name, self.scale = name, scale
        self.bones, self.order, self.cubes, self.clips = {}, [], [], {}

    def bone(self, name, parent=None, pivot=(0, 0, 0)):
        self.bones[name] = (parent, tuple(pivot))
        self.order.append(name)

    def box(self, bone, a, b, mat, rot=None, faces=None, group="", grow=0):
        """rot = (axis, degrees, pivot) in Blockbench's sense. faces = {'n': material} overrides."""
        lo = [min(a[i], b[i]) - grow for i in range(3)]
        hi = [max(a[i], b[i]) + grow for i in range(3)]
        self.cubes.append(dict(bone=bone, lo=lo, hi=hi, mat=mat, rot=rot, faces=faces or {}, group=group))

    def mirror(self, bone, a, b, mat, **k):
        self.box(bone, a, b, mat, **k)
        m = dict(k)
        if m.get("rot"):
            ax, d, p = m["rot"]
            m["rot"] = (ax, d if ax == "x" else -d, (-p[0], p[1], p[2]))
        bone2 = bone
        for x, y in (("right", "left"), ("_r", "_l")):
            if x in bone and bone.replace(x, y) in self.bones:
                bone2 = bone.replace(x, y)
        self.box(bone2, (-a[0], a[1], a[2]), (-b[0], b[1], b[2]), mat, **m)

    def clip(self, name, length, keys, loop=True, **meta):
        """keys: [(t, {bone: (rx, ry, rz[, dx, dy, dz])})]; a bone left out of a key keeps its pose between the keys that name it."""
        tracks = {}
        for t, pose in keys:
            for b, v in pose.items():
                assert b in self.bones, (self.name, name, b)
                v = tuple(v) + (0,) * (6 - len(v))
                tracks.setdefault(b, []).append((round(t, 4),) + tuple(round(x, 3) for x in v))
        self.clips[name] = dict(len=length, loop=loop, tracks=tracks, **meta)

    # ---- texture ---------------------------------------------------------------------------------
    def bake(self):
        faces = []
        for i, c in enumerate(self.cubes):
            s = [c["hi"][k] - c["lo"][k] for k in range(3)]
            dims = {"n": (s[0], s[1]), "s": (s[0], s[1]), "e": (s[2], s[1]), "w": (s[2], s[1]), "u": (s[0], s[2]), "d": (s[0], s[2])}
            c["uv"] = {}
            for f, (w, hh) in dims.items():
                mat = c["faces"].get(f, c["mat"])
                dens = 4 if mat == "emblem" else D
                w, hh = max(1, round(w * dens)), max(1, round(hh * dens))
                # like boxes share a face: 5 looks per material and size, so planks vary but the sheet stays small
                key = (mat, w, hh, f, i % 5)
                faces.append((key, c, f))
        uniq = sorted({k for k, _, _ in faces}, key=lambda k: (-k[2], -k[1], k))
        area = sum((k[1] + 1) * (k[2] + 1) for k in uniq)
        W = 128
        while W * W < area * 1.15:
            W *= 2
        while True:
            x = y = row = 0
            pos, ok = {}, True
            for k in uniq:
                if x + k[1] > W:
                    x, y, row = 0, y + row + 1, 0
                if y + k[2] > W:
                    ok = False
                    break
                pos[k] = (x, y)
                x += k[1] + 1
                row = max(row, k[2])
            if ok:
                break
            W *= 2
        self.tex, self.glow = Image.new("RGBA", (W, W), (0, 0, 0, 0)), Image.new("RGBA", (W, W), (0, 0, 0, 0))
        lit = {}
        for n, k in enumerate(uniq):
            a, g = paint(k[0], k[1], k[2], k[3], n * 17 + 3)
            self.tex.paste(a, pos[k])
            self.glow.paste(g, pos[k])
            lit[k] = g.getbbox() is not None
        for k, c, f in faces:
            px, py = pos[k]
            c["uv"][f] = (px, py, px + k[1], py + k[2])
            if lit[k]:
                c["lit"] = True
        self.size = W

    def corners(self, c):
        """Six faces: (normal, four corners in order u0v0 u1v0 u1v1 u0v1), already turned by the box's own rotation."""
        (x0, y0, z0), (x1, y1, z1) = c["lo"], c["hi"]
        q = {
            "n": ((0, 0, -1), [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)]),
            "s": ((0, 0, 1), [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)]),
            "e": ((1, 0, 0), [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)]),
            "w": ((-1, 0, 0), [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)]),
            "u": ((0, 1, 0), [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)]),
            "d": ((0, -1, 0), [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)]),
        }
        if c["rot"]:
            ax, deg, p = c["rot"]
            r = axis_quat(ax, deg)
            q = {f: (qrot(r, n), [tuple(qrot(r, [v[i] - p[i] for i in range(3)])[i] + p[i] for i in range(3)) for v in vs]) for f, (n, vs) in q.items()}
        return q

    # ---- the game ----------------------------------------------------------------------------------
    def game_json(self):
        out = dict(size=self.size, scale=self.scale, bones=[dict(n=b, p=self.bones[b][0], at=self.bones[b][1]) for b in self.order], quads=[], clips={})
        for c in self.cubes:
            for f, (n, vs) in self.corners(c).items():
                u0, v0, u1, v1 = c["uv"][f]
                q = [self.order.index(c["bone"]), c["group"], 1 if c.get("lit") else 0] + [round(x, 3) for x in n]
                for (x, y, z), (u, v) in zip(vs, ((u0, v0), (u1, v0), (u1, v1), (u0, v1))):
                    q += [round(x, 3), round(y, 3), round(z, 3), u, v]
                out["quads"].append(q)
        for n, c in self.clips.items():
            out["clips"][n] = dict(len=c["len"], loop=c["loop"], prop=bool(c.get("prop")), tracks=c["tracks"])
        return out

    def bbmodel(self):
        ids = {b: "b-" + self.name + "-" + b for b in self.order}
        els, per = [], {b: [] for b in self.order}
        for i, c in enumerate(self.cubes):
            e = dict(name=c["mat"] + (":" + c["group"] if c["group"] else ""), uuid="c-%d" % i, type="cube", box_uv=False,
                     **{"from": c["lo"], "to": c["hi"], "origin": list(c["rot"][2]) if c["rot"] else [0, 0, 0]},
                     faces={k: dict(uv=list(c["uv"][f]), texture=0) for k, f in (("north", "n"), ("south", "s"), ("east", "e"), ("west", "w"), ("up", "u"), ("down", "d"))})
            if c["rot"]:
                e["rotation"] = [c["rot"][1] if a == c["rot"][0] else 0 for a in "xyz"]
            els.append(e)
            per[c["bone"]].append("c-%d" % i)
        nodes = {b: dict(name=b, uuid=ids[b], origin=list(self.bones[b][1]), children=list(per[b])) for b in self.order}
        top = []
        for b in self.order:
            p = self.bones[b][0]
            (nodes[p]["children"] if p else top).append(nodes[b])
        return dict(meta=dict(format_version="4.10", model_format="free", box_uv=False), name=self.name, resolution=dict(width=self.size, height=self.size),
                    elements=els, outliner=top, textures=[dict(name=self.name + ".png", id="0", uuid="t-0", source="data:image/png;base64," + base64.b64encode(png(self.tex)).decode())])


def png(img):
    b = io.BytesIO()
    img.save(b, "PNG")
    return b.getvalue()


# ---- maths -----------------------------------------------------------------------------------------
def axis_quat(ax, deg):
    s, c = math.sin(math.radians(deg) / 2), math.cos(math.radians(deg) / 2)
    return (s if ax == "x" else 0, s if ax == "y" else 0, s if ax == "z" else 0, c)


def qmul(a, b):
    ax, ay, az, aw = a
    bx, by, bz, bw = b
    return (aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx, aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz)


def qrot(q, v):
    x, y, z, _ = qmul(qmul(q, (v[0], v[1], v[2], 0)), (-q[0], -q[1], -q[2], q[3]))
    return (x, y, z)


def quat(rx, ry, rz):
    """Minecraft's part angles (z, then y, then x, in its turned-over space) as a turn in ours."""
    return qmul(qmul(axis_quat("z", rz), axis_quat("y", -ry)), axis_quat("x", -rx))


def sample(track, t, length, loop):
    if len(track) == 1:
        return track[0][1:]
    if t <= track[0][0]:
        return track[0][1:]
    if t >= track[-1][0]:
        return track[-1][1:]
    for a, b in zip(track, track[1:]):
        if a[0] <= t <= b[0]:
            f = (t - a[0]) / max(1e-6, b[0] - a[0])
            f = f * f * (3 - 2 * f)
            return tuple(a[i] + (b[i] - a[i]) * f for i in range(1, 7))


# ---- glb --------------------------------------------------------------------------------------------
def glb(path, parts, clips, fps=20):
    """parts: [dict(rig, prefix, at=(x,y,z) px, groups=set, skip=set bones, extra=[(Image, glow or None, quads)])]
    clips: {name: [(part index, clip name, options)]}; options: dy (the glb's own drop), speed, prop."""
    buf = bytearray()
    views, accs, nodes, meshes, mats, texs, imgs = [], [], [], [], [], [], []

    def view(data, target=None):
        while len(buf) % 4:
            buf.append(0)
        v = dict(buffer=0, byteOffset=len(buf), byteLength=len(data))
        if target:
            v["target"] = target
        buf.extend(data)
        views.append(v)
        return len(views) - 1

    def acc(rows, kind, comp=5126, target=None, mm=False):
        n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[kind]
        flat = [x for r in rows for x in (r if n > 1 else (r,))]
        data = struct.pack("<%d%s" % (len(flat), "f" if comp == 5126 else "I"), *flat)
        a = dict(bufferView=view(data, target), componentType=comp, count=len(rows), type=kind)
        if mm:
            cols = list(zip(*rows)) if n > 1 else [rows]
            a["min"], a["max"] = [min(c) for c in cols], [max(c) for c in cols]
        accs.append(a)
        return len(accs) - 1

    def material(tex, glow, name):
        for im in (tex, glow):
            if im is not None:
                imgs.append(dict(bufferView=view(png(im)), mimeType="image/png", name=name))
                texs.append(dict(sampler=0, source=len(imgs) - 1))
        m = dict(name=name, alphaMode="MASK", alphaCutoff=0.5, pbrMetallicRoughness=dict(baseColorTexture=dict(index=len(texs) - (2 if glow is not None else 1)), metallicFactor=0, roughnessFactor=0.9))
        if glow is not None:
            m["emissiveTexture"] = dict(index=len(texs) - 1)
            m["emissiveFactor"] = [1, 1, 1]
        mats.append(m)
        return len(mats) - 1

    # the model faces -z; glTF's front is +z, so the top node turns it round
    nodes.append(dict(name="model", rotation=[0, 1, 0, 0], children=[]))
    index, matcache = {}, {}
    for pi, part in enumerate(parts):
        rig, pre = part["rig"], part.get("prefix", "")
        k = rig.scale / 16
        at = part.get("at", (0, 0, 0))
        nodes.append(dict(name=pre + "root", translation=[at[0] / 16, at[1] / 16, at[2] / 16], rotation=list(axis_quat("y", part.get("turn", 0))), children=[]))
        nodes[0]["children"].append(len(nodes) - 1)
        base = len(nodes) - 1
        for b in rig.order:
            parent, pv = rig.bones[b]
            pp = rig.bones[parent][1] if parent else (0, 0, 0)
            nodes.append(dict(name=pre + b, translation=[(pv[i] - pp[i]) * k for i in range(3)]))
            index[(pi, b)] = len(nodes) - 1
            p = index[(pi, parent)] if parent else base
            nodes[p].setdefault("children", []).append(len(nodes) - 1)
        groups = part.get("groups")
        for b in rig.order:
            prims = []
            sets = []
            mine = [c for c in rig.cubes if c["bone"] == b and (not c["group"] or groups is None or c["group"] in groups)]
            if mine:
                if rig.name not in matcache:
                    matcache[rig.name] = material(rig.tex, rig.glow, rig.name)
                qs = []
                for c in mine:
                    for f, (n, vs) in rig.corners(c).items():
                        u0, v0, u1, v1 = [x / rig.size for x in c["uv"][f]]
                        qs.append((n, vs, ((u0, v0), (u1, v0), (u1, v1), (u0, v1))))
                sets.append((matcache[rig.name], qs))
            for tex, glow, name, quads in part.get("extra", []):
                qs = [q[1:] for q in quads if q[0] == b]
                if qs:
                    if name not in matcache:
                        matcache[name] = material(tex, glow, name)
                    sets.append((matcache[name], qs))
            for m, qs in sets:
                pv = rig.bones[b][1]
                P, N, U, I = [], [], [], []
                for n, vs, uv in qs:
                    s = len(P)
                    P += [tuple((v[i] - pv[i]) * k for i in range(3)) for v in vs]
                    N += [n] * 4
                    U += list(uv)
                    I += [s, s + 3, s + 2, s, s + 2, s + 1]
                prims.append(dict(attributes=dict(POSITION=acc(P, "VEC3", target=34962, mm=True), NORMAL=acc(N, "VEC3", target=34962), TEXCOORD_0=acc(U, "VEC2", target=34962)),
                                  indices=acc(I, "SCALAR", 5125, 34963), material=m))
            if prims:
                meshes.append(dict(name=part.get("prefix", "") + b, primitives=prims))
                nodes[index[(pi, b)]]["mesh"] = len(meshes) - 1
    anims = []
    for name, uses in clips.items():
        length = max(parts[pi]["rig"].clips[c]["len"] / o.get("speed", 1) for pi, c, o in uses)
        frames = max(2, round(length * fps) + 1)
        times = [i * length / (frames - 1) for i in range(frames)]
        tin = acc(times, "SCALAR", mm=True)
        chans, samps = [], []

        def chan(node, path, rows, kind):
            samps.append(dict(input=tin, output=acc(rows, kind), interpolation="LINEAR"))
            chans.append(dict(sampler=len(samps) - 1, target=dict(node=node, path=path)))

        for pi, cn, o in uses:
            rig = parts[pi]["rig"]
            c = rig.clips[cn]
            k = rig.scale / 16
            for b in rig.order:
                track = c["tracks"].get(b)
                node = index[(pi, b)]
                rest = nodes[node]["translation"]
                rr, tt = [], []
                for t in times:
                    u = t * o.get("speed", 1)
                    u = min(u, c["len"]) if not c["loop"] else (u % c["len"] if u < c["len"] * round(u / c["len"]) - 1e-4 or u > c["len"] * round(u / c["len"]) + 1e-4 or t == 0 else c["len"])
                    v = sample(track, u, c["len"], c["loop"]) if track else (0,) * 6
                    q = quat(*v[:3])
                    if rr and sum(q[i] * rr[-1][i] for i in range(4)) < 0:
                        q = tuple(-x for x in q)
                    rr.append(q)
                    dy = o.get("dy", 0) if not rig.bones[b][0] else 0
                    tt.append((rest[0] + v[3] * k, rest[1] + (v[4] + dy) * k, rest[2] + v[5] * k))
                chan(node, "rotation", rr, "VEC4")
                if any(max(abs(a[i] - tt[0][i]) for i in range(3)) > 1e-5 for a in tt) or max(abs(tt[0][i] - rest[i]) for i in range(3)) > 1e-5 or not rig.bones[b][0]:
                    chan(node, "translation", tt, "VEC3")
                if b == "prop":
                    s = 1.0 if c.get("prop") else 0.0001
                    chan(node, "scale", [(s, s, s)] * len(times), "VEC3")
        anims.append(dict(name=name, channels=chans, samplers=samps))
    doc = dict(asset=dict(version="2.0", generator="bluevillage/rig.py"), scene=0, scenes=[dict(nodes=[0])], nodes=[{a: b for a, b in n.items() if b != []} for n in nodes],
               meshes=meshes, materials=mats, textures=texs, images=imgs, samplers=[dict(magFilter=9728, minFilter=9728, wrapS=33071, wrapT=33071)],
               accessors=accs, bufferViews=views, buffers=[dict(byteLength=0)], animations=anims)
    while len(buf) % 4:
        buf.append(0)
    doc["buffers"][0]["byteLength"] = len(buf)
    j = json.dumps(doc, separators=(",", ":")).encode()
    j += b" " * (-len(j) % 4)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 12 + 8 + len(j) + 8 + len(buf)) + struct.pack("<II", len(j), 0x4E4F534A) + j + struct.pack("<II", len(buf), 0x004E4942) + buf)
