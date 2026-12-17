// JARLEAN: makes a packed creature (.lmob) light with no change you can see.
//   node tools/lmob_lighten.mjs in.lmob [out.lmob]
// 1. Triangles no ray from outside can reach (buried in their own part) go.
// 2. Edges are collapsed while the surface and its colours move less than NEAR blocks: that is the near model.
// 3. The same collapse carries on to the far models; LmobModel picks one by distance (a step is about a pixel and a half).
// Vertices are stored in collapse order, so every level uses the first n of one list. Writes "LMB2" (see LmobModel).
import fs from "node:fs";

const [src, dst = src] = process.argv.slice(2);
/** Allowed error in blocks for each level, near first. LmobModel.LOD_FROM holds the distances. */
const ERR = process.env.LMOB_ERR ? process.env.LMOB_ERR.split(",").map(Number) : [0.006, 0.07, 0.14, 0.25]; // SEAPOLISH: LMOB_ERR=0.02,0.07,0.14,0.25 for a lighter near model

const b = fs.readFileSync(src);
if (b.readUInt32LE(0) !== 0x31424d4c) { console.log(`${src}: not an LMB1 file (already lightened?), left alone`); process.exit(0); }
let p = 4;
const nodeCount = b.readUInt16LE(p); p += 2;
const nodesFrom = p; p += nodeCount * 44;
const nodesTo = p;
const meshCount = b.readUInt16LE(p); p += 2;
const meshes = [];
for (let m = 0; m < meshCount; m++) {
  const head = b.subarray(p, p + 24);
  const lo = [0, 4, 8].map((o) => head.readFloatLE(o)), sc = [12, 16, 20].map((o) => head.readFloatLE(o));
  p += 24;
  const vc = b.readInt32LE(p), tc = b.readInt32LE(p + 4); p += 8;
  const raw = new Int16Array(vc * 3), P = new Float64Array(vc * 3);
  for (let i = 0; i < vc * 3; i++, p += 2) { raw[i] = b.readInt16LE(p); P[i] = (raw[i] + 32768) * sc[i % 3] + lo[i % 3]; }
  const C = b.subarray(p, p + vc * 3); p += vc * 3;
  const I = new Uint32Array(tc * 3);
  for (let i = 0; i < tc * 3; i++, p += 2) I[i] = b.readUInt16LE(p);
  meshes.push({ head, raw, P, C, I, vc, tc });
}
const clips = b.subarray(p);

/* How many blocks one unit of each part is: the biggest scale any clip gives its node, times everything above it.
   A part that rests at nothing and that no packed clip grows (nine of the mammoth's) is never seen, and goes. */
const biggest = Array.from({ length: nodeCount }, (_, i) => Math.max(...[30, 34, 38].map((o) => Math.abs(b.readFloatLE(nodesFrom + i * 44 + o)))));
for (let c = b.readUInt16LE(p), q = p + 2; c > 0; c--) {
  q += 1 + b.readUInt8(q) + 4;
  for (let ch = b.readUInt16LE(q), at = (q += 2); ch > 0; ch--, at = q) {
    const node = b.readUInt16LE(at), path = b.readUInt8(at + 2), keys = b.readUInt16LE(at + 3), vals = at + 5 + keys * 4, wide = path === 1 ? 4 : 3;
    if (path === 2) for (let k = 0; k < keys * 3; k++) biggest[node] = Math.max(biggest[node], Math.abs(b.readFloatLE(vals + k * 4)));
    q = vals + keys * wide * 4;
  }
}
for (let i = 0; i < nodeCount; i++) {
  const mesh = b.readUInt16LE(nodesFrom + i * 44 + 42) - 1;
  if (mesh < 0) continue;
  let scale = 1;
  for (let n = i; n >= 0; n = b.readInt16LE(nodesFrom + n * 44)) scale *= biggest[n];
  meshes[mesh].scale = Math.max(meshes[mesh].scale ?? 0, scale);
}

const sub = (P, a, c) => [P[a * 3] - P[c * 3], P[a * 3 + 1] - P[c * 3 + 1], P[a * 3 + 2] - P[c * 3 + 2]];
const cross = (u, v) => [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]];
const dot = (u, v) => u[0] * v[0] + u[1] * v[1] + u[2] * v[2];

/** The shading the game always gave the full model: kept, so light falls the same on every level. */
function normals({ P, I, vc, tc }) {
  const n = new Float64Array(vc * 3);
  for (let t = 0; t < tc; t++) {
    const [a, c, d] = [I[t * 3], I[t * 3 + 1], I[t * 3 + 2]];
    const f = cross(sub(P, c, a), sub(P, d, a));
    for (const v of [a, c, d]) for (let k = 0; k < 3; k++) n[v * 3 + k] += f[k];
  }
  for (let v = 0; v < vc; v++) {
    const l = Math.hypot(n[v * 3], n[v * 3 + 1], n[v * 3 + 2]);
    if (l > 1e-12) for (let k = 0; k < 3; k++) n[v * 3 + k] /= l; else n[v * 3 + 1] = 1;
  }
  return n;
}

/* The turn of 0.1234 keeps every ray off the axes (a ray with a 0 in it never leaves its grid row). */
const DIRS = Array.from({ length: 160 }, (_, i) => { const y = 1 - (2 * i + 1) / 160, r = Math.sqrt(1 - y * y), a = i * 2.399963 + 0.1234; return [r * Math.cos(a), y, r * Math.sin(a)]; });

/** Which triangles a ray can reach from outside, on a grid over the part. */
function seen({ P, I, tc }) {
  const lo = [1e9, 1e9, 1e9], hi = [-1e9, -1e9, -1e9];
  for (let i = 0; i < P.length; i++) { lo[i % 3] = Math.min(lo[i % 3], P[i]); hi[i % 3] = Math.max(hi[i % 3], P[i]); }
  const ext = hi.map((v, k) => v - lo[k] + 1e-6), cell = Math.max(Math.cbrt((ext[0] * ext[1] * ext[2]) / Math.max(tc, 1)) * 1.5, Math.max(...ext) / 64);
  const N = ext.map((v) => Math.floor(v / cell) + 1), grid = new Map();
  const key = (x, y, z) => (x * N[1] + y) * N[2] + z;
  for (let t = 0; t < tc; t++) {
    const r = [0, 1, 2].map((k) => { const v = [0, 1, 2].map((c) => P[I[t * 3 + c] * 3 + k]); return [Math.floor((Math.min(...v) - lo[k]) / cell), Math.floor((Math.max(...v) - lo[k]) / cell)]; });
    for (let x = r[0][0]; x <= r[0][1]; x++) for (let y = r[1][0]; y <= r[1][1]; y++) for (let z = r[2][0]; z <= r[2][1]; z++) { const g = key(x, y, z); (grid.get(g) ?? grid.set(g, []).get(g)).push(t); }
  }
  const hit = (o, d, t) => {
    const a = I[t * 3], e1 = sub(P, I[t * 3 + 1], a), e2 = sub(P, I[t * 3 + 2], a), q = cross(d, e2), det = dot(e1, q);
    if (Math.abs(det) < 1e-14) return false;
    const s = [o[0] - P[a * 3], o[1] - P[a * 3 + 1], o[2] - P[a * 3 + 2]], u = dot(s, q) / det;
    if (u < 0 || u > 1) return false;
    const r = cross(s, e1), v = dot(d, r) / det;
    return v >= 0 && u + v <= 1 && dot(e2, r) / det > 1e-6;
  };
  const escapes = (o, d, self) => {
    const c = o.map((v, k) => Math.floor((v - lo[k]) / cell));
    const step = d.map(Math.sign), td = d.map((v) => Math.abs(cell / v)), tm = d.map((v, k) => (v > 0 ? (c[k] + 1) * cell + lo[k] - o[k] : c[k] * cell + lo[k] - o[k]) / v);
    while (c[0] >= 0 && c[1] >= 0 && c[2] >= 0 && c[0] < N[0] && c[1] < N[1] && c[2] < N[2]) {
      for (const t of grid.get(key(...c)) ?? []) if (t !== self && hit(o, d, t)) return false;
      const k = tm[0] < tm[1] ? (tm[0] < tm[2] ? 0 : 2) : tm[1] < tm[2] ? 1 : 2;
      c[k] += step[k]; tm[k] += td[k];
    }
    return true;
  };
  const W = [[1 / 3, 1 / 3, 1 / 3], [0.9, 0.05, 0.05], [0.05, 0.9, 0.05], [0.05, 0.05, 0.9], [0.48, 0.48, 0.04], [0.04, 0.48, 0.48], [0.48, 0.04, 0.48]];
  const keep = new Uint8Array(tc);
  for (let t = 0; t < tc; t++) {
    search: for (const w of W) {
      const o = [0, 1, 2].map((k) => w[0] * P[I[t * 3] * 3 + k] + w[1] * P[I[t * 3 + 1] * 3 + k] + w[2] * P[I[t * 3 + 2] * 3 + k]);
      for (const d of DIRS) if (escapes(o, d, t)) { keep[t] = 1; break search; }
    }
  }
  return keep;
}

function heap() {
  const h = [];
  return {
    push(x) { let i = h.push(x) - 1; while (i) { const q = (i - 1) >> 1; if (h[q][0] <= h[i][0]) break; [h[q], h[i]] = [h[i], h[q]]; i = q; } },
    pop() { const top = h[0], last = h.pop(); if (h.length) { h[0] = last; for (let i = 0; ;) { let c = 2 * i + 1; if (c >= h.length) break; if (c + 1 < h.length && h[c + 1][0] < h[c][0]) c++; if (h[i][0] <= h[c][0]) break; [h[c], h[i]] = [h[i], h[c]]; i = c; } } return top; },
    get size() { return h.length; },
  };
}

/** Thin parts (tusks, a trunk) show a change sooner: up to 2.5 times stricter below half a block thick. */
function care({ P, scale }, tris) {
  let area = 0, volume = 0;
  for (const [a, c, d] of tris) { const f = cross(sub(P, c, a), sub(P, d, a)); area += Math.hypot(...f) / 2; volume += dot(f, [P[a * 3], P[a * 3 + 1], P[a * 3 + 2]]) / 6; }
  return Math.min(2.5, Math.max(1, 0.5 / Math.max((4 * Math.abs(volume) * scale) / (area || 1), 1e-3)));
}

/** Collapses edges onto one of their own ends, cheapest first; a snapshot of the triangles at every allowed error. */
function levels({ P, C, vc, scale: size }, tris) {
  const scale = size * care({ P, scale: size }, tris);
  const tri = tris.map((t) => [...t]), alive = new Uint8Array(tri.length).fill(1), of = Array.from({ length: vc }, () => new Set());
  tri.forEach((t, i) => t.forEach((v) => of[v].add(i)));
  const Q = Array.from({ length: vc }, () => new Float64Array(11)); // 10 of the quadric, then its area
  const add = (v, n, d, w) => { const q = Q[v], [x, y, z] = n; [x * x, x * y, x * z, x * d, y * y, y * z, y * d, z * z, z * d, d * d].forEach((e, i) => (q[i] += e * w)); q[10] += w; };
  const at = (v) => [P[v * 3], P[v * 3 + 1], P[v * 3 + 2]];
  const face = (t) => { const n = cross(sub(P, t[1], t[0]), sub(P, t[2], t[0])), l = Math.hypot(...n); return [n.map((v) => v / (l || 1)), l / 2]; };
  const edge = new Map();
  for (const t of tri) {
    const [n, a] = face(t), d = -dot(n, at(t[0]));
    for (const v of t) add(v, n, d, a);
    for (let k = 0; k < 3; k++) { const u = t[k], v = t[(k + 1) % 3], e = u < v ? `${u},${v}` : `${v},${u}`; (edge.get(e) ?? edge.set(e, []).get(e)).push(n); }
  }
  for (const [e, ns] of edge) if (ns.length === 1) { // an open rim holds its line
    const [u, v] = e.split(",").map(Number), s = sub(P, v, u), n = cross(s, ns[0]), l = Math.hypot(...n) || 1, m = n.map((x) => x / l), w = dot(s, s);
    for (const x of [u, v]) add(x, m, -dot(m, at(u)), w);
  }
  const tone = (v, k) => (C[v * 3 + k] / 255) ** (1 / 2.4);
  const cost = (u, v) => {
    const [x, y, z] = at(v), q = Q[u], r = Q[v], s = (i) => q[i] + r[i];
    const e = s(0) * x * x + 2 * s(1) * x * y + 2 * s(2) * x * z + 2 * s(3) * x + s(4) * y * y + 2 * s(5) * y * z + 2 * s(6) * y + s(7) * z * z + 2 * s(8) * z + s(9);
    const far = Math.hypot(...sub(P, u, v)), dc = Math.hypot(tone(u, 0) - tone(v, 0), tone(u, 1) - tone(v, 1), tone(u, 2) - tone(v, 2));
    return Math.sqrt(Math.max(e, 0) / Math.max(s(10), 1e-12)) * 1.7 * scale + dc * far * scale * 0.5;
  };
  const stamp = new Uint32Array(vc), gone = new Uint8Array(vc), H = heap(), order = [], out = [];
  const offer = (u) => { for (const i of of[u]) for (const v of tri[i]) if (v !== u) { H.push([cost(u, v), u, v, stamp[u], stamp[v]]); H.push([cost(v, u), v, u, stamp[v], stamp[u]]); } };
  for (const e of edge.keys()) { const [u, v] = e.split(",").map(Number); H.push([cost(u, v), u, v, 0, 0]); H.push([cost(v, u), v, u, 0, 0]); }
  const snap = () => tri.filter((_, i) => alive[i]).map((t) => [...t]);
  while (H.size && out.length < ERR.length) {
    const [c, u, v, su, sv] = H.pop();
    if (gone[u] || gone[v] || stamp[u] !== su || stamp[v] !== sv) continue;
    while (out.length < ERR.length && c > ERR[out.length]) out.push(snap());
    if (out.length === ERR.length) break;
    let ok = true;
    for (const i of of[u]) { const t = tri[i]; if (t.includes(v)) continue; const [n] = face(t), [m, a] = face(t.map((x) => (x === u ? v : x))); if (a < 1e-9 || dot(n, m) < 0.3) { ok = false; break; } }
    if (!ok) continue;
    for (const i of [...of[u]]) { const t = tri[i]; if (t.includes(v)) { alive[i] = 0; for (const x of t) of[x].delete(i); } else { t[t.indexOf(u)] = v; of[v].add(i); } }
    of[u].clear(); gone[u] = 1; order.push(u);
    for (let k = 0; k < 11; k++) Q[v][k] += Q[u][k];
    stamp[v]++; offer(v);
  }
  while (out.length < ERR.length) out.push(snap());
  return { out, order };
}

const parts = [b.subarray(nodesFrom, nodesTo)];
const head = Buffer.alloc(6); head.writeUInt32LE(0x32424d4c, 0); head.writeUInt16LE(nodeCount, 4);
const mh = Buffer.alloc(3); mh.writeUInt16LE(meshCount, 0); mh.writeUInt8(ERR.length, 2);
parts.unshift(head); parts.push(mh);
const total = ERR.map(() => 0); let before = 0, buried = 0;
for (const m of meshes) {
  const nor = normals(m), keep = seen(m), tris = [];
  for (let t = 0; t < m.tc; t++) if (keep[t]) tris.push([m.I[t * 3], m.I[t * 3 + 1], m.I[t * 3 + 2]]); else buried++;
  before += m.tc;
  const { out, order } = levels(m, tris);
  /* The vertices each level needs, the farthest level's first. */
  const place = new Map();
  for (let l = out.length - 1; l >= 0; l--) for (const t of out[l]) for (const v of t) if (!place.has(v)) place.set(v, place.size);
  const list = [...place.keys()], vb = Buffer.alloc(32 + list.length * 12);
  m.head.copy(vb, 0); vb.writeInt32LE(list.length, 24); vb.writeInt32LE(0, 28);
  let o = 32;
  for (const v of list) for (let k = 0; k < 3; k++, o += 2) vb.writeInt16LE(m.raw[v * 3 + k], o);
  for (const v of list) for (let k = 0; k < 3; k++, o++) vb.writeUInt8(m.C[v * 3 + k], o);
  for (const v of list) for (let k = 0; k < 3; k++, o++) vb.writeInt8(Math.round(nor[v * 3 + k] * 127), o);
  parts.push(vb);
  out.forEach((ts, l) => {
    total[l] += ts.length;
    const ib = Buffer.alloc(4 + ts.length * 6); ib.writeInt32LE(ts.length, 0);
    ts.flat().forEach((v, i) => ib.writeUInt16LE(place.get(v), 4 + i * 2));
    parts.push(ib);
  });
}
parts.push(clips);
const done = Buffer.concat(parts);
fs.writeFileSync(dst, done);
console.log(`${dst}: ${before} triangles (${buried} buried) -> ${total.join(" / ")}; ${b.length >> 10} -> ${done.length >> 10} KB`);
