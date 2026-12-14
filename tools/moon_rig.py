"""A small kit for blocky creatures: bones and cubes in, a Blockbench model, its pixel texture and a preview out.

Used by tools/moon_mobs.py. Coordinates are Blockbench's: +Y up, one unit is one pixel (16 to a block), the face points
north (-Z), feet on y = 0. Every cube is whole units, so every face gets its own whole pixels (box UV).
The game loads the result with client/BbRig: each bone is a ModelPart of the same name, cubes named "glow..." are drawn
again full-bright.
"""
import base64, io, json, math, random, uuid
from pathlib import Path
import numpy as np
from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/lanternring'
FACES = ('up', 'down', 'east', 'north', 'west', 'south')
LIGHT = {'up': 0.9, 'down': -1.5, 'north': 0.15, 'south': -0.35, 'east': -0.05, 'west': -0.05}


def hexes(s):
    """"#102030 #405060" -> a palette from dark to light."""
    return [tuple(int(h[i:i + 2], 16) for i in (1, 3, 5)) for h in s.split()]


class Rig:
    def __init__(self, name, seed=1):
        self.name, self.seed = name, seed
        self.bones, self.cubes = {}, []

    def bone(self, name, pivot, parent=None, rot=(0, 0, 0)):
        self.bones[name] = dict(name=name, pivot=tuple(pivot), parent=parent, rot=tuple(rot))
        return name

    def cube(self, bone, at, size, pal, name=None, rot=None, origin=None, inflate=0, rough=1.0, shade=0, marks=None, glow=False):
        """A box from its low corner. pal: palette dark to light. rough: how far the grain strays. marks(face, x, y, w, h)
        returns a colour, a step up or down the palette, or None."""
        assert all(float(s).is_integer() and s > 0 for s in size), (self.name, bone, size)
        n = name or f'{bone}_{len(self.cubes)}'
        if glow: n = 'glow_' + n
        self.cubes.append(dict(name=n, bone=bone, frm=[float(a) for a in at], to=[a + s for a, s in zip(at, size)], size=tuple(int(s) for s in size),
                               pal=pal, rot=rot, origin=origin, inflate=inflate, rough=rough, shade=shade, marks=marks, glow=glow))

    def mirror(self, bone, at, size, pal, **kw):
        """The same cube on both sides: bone name with {} for l and r; left is +X."""
        for side, s in (('l', 1), ('r', -1)):
            a = list(at)
            if s < 0: a[0] = -at[0] - size[0]
            k = dict(kw)
            if k.get('rot'): k['rot'] = (k['rot'][0], s * k['rot'][1], s * k['rot'][2])
            if k.get('origin'): k['origin'] = (s * k['origin'][0], *k['origin'][1:])
            if s < 0 and k.get('marks'):
                f = k['marks']
                k['marks'] = lambda face, x, y, w, h, f=f: f({'east': 'west', 'west': 'east'}.get(face, face), w - 1 - x, y, w, h)
            self.cube(bone.format(side), a, size, pal, **k)

    def pair(self, name, pivot, parent=None, rot=(0, 0, 0)):
        for side, s in (('l', 1), ('r', -1)):
            self.bone(name.format(side), (s * pivot[0], pivot[1], pivot[2]), parent.format(side) if parent else None, (rot[0], s * rot[1], s * rot[2]))

    # ---- texture ----

    def pack(self):
        todo = sorted(range(len(self.cubes)), key=lambda i: -(self.cubes[i]['size'][1] + self.cubes[i]['size'][2]))
        for side in (32, 64, 128, 256, 512):
            x = y = row = 0
            ok = True
            for i in todo:
                w, h, d = self.cubes[i]['size']
                fw, fh = 2 * (w + d), h + d
                if x + fw > side: x, y, row = 0, y + row, 0
                if fw > side or y + fh > side:
                    ok = False
                    break
                self.cubes[i]['uv'] = (x, y)
                x += fw
                row = max(row, fh)
            if ok:
                self.side = side
                return
        raise SystemExit(self.name + ': too many faces')

    @staticmethod
    def rect(c, face):
        (u, v), (w, h, d) = c['uv'], c['size']
        return {'up': (u + d, v, w, d), 'down': (u + d + w, v, w, d), 'east': (u, v + d, d, h), 'north': (u + d, v + d, w, h),
                'west': (u + d + w, v + d, d, h), 'south': (u + 2 * d + w, v + d, w, h)}[face]

    def paint(self):
        self.pack()
        im = Image.new('RGBA', (self.side, self.side))
        px = im.load()
        for n, c in enumerate(self.cubes):
            pal, top = c['pal'], len(c['pal']) - 1
            for fi, face in enumerate(FACES):
                x0, y0, w, h = self.rect(c, face)
                r = random.Random(self.seed * 7919 + n * 131 + fi)
                g = [[r.gauss(0, 0.55) for _ in range(w)] for _ in range(h)]
                # Clump the grain a little: pixels take after their neighbours.
                for y in range(h):
                    for x in range(w):
                        if x and r.random() < 0.38: g[y][x] = g[y][x - 1]
                        elif y and r.random() < 0.3: g[y][x] = g[y - 1][x]
                for y in range(h):
                    for x in range(w):
                        s = top * 0.52 + LIGHT[face] * top / 5 + c['shade'] + g[y][x] * c['rough'] * top / 5
                        if face not in ('up', 'down') and h > 2:
                            s += (0.45 if y == 0 else 0) - (0.75 * max(0, (y + 1) / h - 0.6) / 0.4)
                            if w > 3 and x in (0, w - 1): s -= 0.28
                        if c['glow']: s = top * (0.45 + 0.5 * r.random())
                        m = c['marks'](face, x, y, w, h) if c['marks'] else None
                        if isinstance(m, tuple):
                            col = m
                        else:
                            col = pal[max(0, min(top, int(round(s + (m or 0)))))]
                        px[x0 + x, y0 + y] = (*col[:3], 255)
        return im

    # ---- Blockbench ----

    def save(self):
        im = self.paint()
        self.tex = np.asarray(im).astype(np.float32)
        p = ASSETS / f'textures/entity/bb/{self.name}.png'
        p.parent.mkdir(parents=True, exist_ok=True)
        im.save(p, optimize=True)
        ident = lambda s: str(uuid.uuid5(uuid.NAMESPACE_URL, f'lanternring/{self.name}/{s}'))
        els = []
        for i, c in enumerate(self.cubes):
            c['id'] = ident(f'cube{i}')
            e = {'name': c['name'], 'box_uv': True, 'from': c['frm'], 'to': c['to'], 'autouv': 0, 'color': i % 8, 'inflate': c['inflate'],
                 'origin': c['origin'] or [(a + b) / 2 for a, b in zip(c['frm'], c['to'])], 'uv_offset': list(c['uv']),
                 'faces': {f: {'uv': self.uv(c, f), 'texture': 0} for f in FACES}, 'type': 'cube', 'uuid': c['id']}
            if c['rot']: e['rotation'] = list(c['rot'])
            els.append(e)

        def outline(b):
            return {'name': b['name'], 'origin': list(b['pivot']), 'rotation': list(b['rot']), 'uuid': ident('bone' + b['name']), 'export': True, 'isOpen': True,
                    'children': [c['id'] for c in self.cubes if c['bone'] == b['name']] + [outline(k) for k in self.bones.values() if k['parent'] == b['name']]}

        model = {'meta': {'format_version': '4.10', 'model_format': 'modded_entity', 'box_uv': True}, 'name': self.name, 'model_identifier': self.name,
                 'modded_entity_version': 'Fabric 1.17+', 'modded_entity_flip_y': True, 'resolution': {'width': self.side, 'height': self.side},
                 'elements': els, 'outliner': [outline(b) for b in self.bones.values() if b['parent'] is None],
                 'textures': [{'name': f'{self.name}.png', 'folder': 'entity/bb', 'namespace': 'lanternring', 'id': '0', 'width': self.side, 'height': self.side,
                               'uv_width': self.side, 'uv_height': self.side, 'render_mode': 'default', 'visible': True, 'internal': True, 'saved': True,
                               'uuid': ident('texture'), 'relative_path': f'../textures/entity/bb/{self.name}.png'}]}
        (ASSETS / f'bbmodel/{self.name}.bbmodel').write_text(json.dumps(model, separators=(',', ':')) + '\n', encoding='utf-8', newline='\n')
        print(f'{self.name}: {len(self.cubes)} cubes, {len(self.bones)} bones, {self.side} texture')

    def uv(self, c, f):
        x, y, w, h = self.rect(c, f)
        return [x + w, y + h, x, y] if f in ('up',) else [x + w, y, x, y + h] if f == 'down' else [x, y, x + w, y + h]

    # ---- a quick look, without the game ----

    @staticmethod
    def turn(r):
        x, y, z = (math.radians(a) for a in r)
        rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
        ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
        rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
        return rz @ ry @ rx

    def place(self, pose):
        """Each bone's matrix and shift. pose: {bone: (rx, ry, rz) or (rx, ry, rz, x, y, z)} on top of the rest pose, degrees."""
        out = {}

        def of(name):
            if name in out: return out[name]
            b = self.bones[name]
            p = list(pose.get(name, ())) + [0] * 6
            m = self.turn([b['rot'][i] + p[i] for i in range(3)])
            piv = np.array(b['pivot'], float)
            if b['parent']:
                pm, pt = of(b['parent'])
            else:
                pm, pt = np.eye(3), np.zeros(3)
            at = pm @ (piv + np.array(p[3:6], float)) + pt
            out[name] = (pm @ m, at - pm @ m @ piv)
            return out[name]

        for n in self.bones: of(n)
        return out

    def look(self, size=360, yaw=35, pitch=14, pose={}, span=None, back=(58, 60, 66)):
        place = self.place(pose)
        pts, cols = [], []
        ext = [c["frm"][i] for c in self.cubes for i in (1, 2)] + [c["to"][i] for c in self.cubes for i in (1, 2)]
        k = max(5, int(size / (max(ext) - min(ext)) * 1.5) + 1)
        for c in self.cubes:
            m, t = place[c['bone']]
            lo, hi = np.array(c['frm']) - c['inflate'], np.array(c['to']) + c['inflate']
            for f in FACES:
                x0, y0, w, h = self.rect(c, f)
                a, b = np.meshgrid((np.arange(w * k) + 0.5) / (w * k), (np.arange(h * k) + 0.5) / (h * k))
                a, b = a.ravel(), b.ravel()
                tx = self.tex[y0 + np.minimum((b * h).astype(int), h - 1), x0 + np.minimum((a * w).astype(int), w - 1), :3]
                X0, Y0, Z0 = lo
                X1, Y1, Z1 = hi
                o = np.ones_like(a)
                P = {'north': (X1 - a * (X1 - X0), Y1 - b * (Y1 - Y0), Z0 * o), 'south': (X0 + a * (X1 - X0), Y1 - b * (Y1 - Y0), Z1 * o),
                     'east': (X1 * o, Y1 - b * (Y1 - Y0), Z1 - a * (Z1 - Z0)), 'west': (X0 * o, Y1 - b * (Y1 - Y0), Z0 + a * (Z1 - Z0)),
                     'up': (X1 - a * (X1 - X0), Y1 * o, Z1 - b * (Z1 - Z0)), 'down': (X1 - a * (X1 - X0), Y0 * o, Z1 - b * (Z1 - Z0))}[f]
                P = np.stack(P, 1)
                nrm = np.array({'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}[f], float)
                if c['rot']:
                    cm = self.turn(c['rot'])
                    o2 = np.array(c['origin'] or (lo + hi) / 2, float)
                    P = (P - o2) @ cm.T + o2
                    nrm = cm @ nrm
                P = P @ m.T + t
                nrm = m @ nrm
                lit = 1.0 if c['glow'] else 0.62 + 0.28 * max(0, nrm @ np.array([0.25, 0.9, -0.35])) + 0.14 * max(0, nrm @ np.array([-0.6, 0.2, -0.75]))
                pts.append(P)
                cols.append(tx * lit)
        P, C = np.concatenate(pts), np.concatenate(cols)
        y, p = math.radians(yaw), math.radians(pitch)
        right = np.array([-math.cos(y), 0, -math.sin(y)])
        view = np.array([math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p)]) * np.array([-1, 1, 1])
        right = np.cross(view, [0, 1, 0])
        right /= np.linalg.norm(right)
        up = np.cross(right, view)
        sx, sy, sz = P @ right, P @ up, P @ view
        if span is None: span = max(np.ptp(sx), np.ptp(sy)) * 1.08
        cx, cy = (sx.max() + sx.min()) / 2, (sy.max() + sy.min()) / 2
        ix = ((sx - cx) / span * size + size / 2).astype(int)
        iy = (size / 2 - (sy - cy) / span * size).astype(int)
        keep = (ix >= 0) & (ix < size) & (iy >= 0) & (iy < size)
        ix, iy, sz, C = ix[keep], iy[keep], sz[keep], C[keep]
        order = np.argsort(-sz)
        img = np.full((size, size, 3), back, float)
        img[iy[order], ix[order]] = C[order]
        return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def sheet(pics, cols, path):
    w, h = pics[0].size
    s = Image.new('RGB', (w * cols, h * ((len(pics) + cols - 1) // cols)))
    for i, p in enumerate(pics): s.paste(p, (i % cols * w, i // cols * h))
    s.save(path)
