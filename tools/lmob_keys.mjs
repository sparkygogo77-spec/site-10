// SEAPOLISH: makes a packed creature's clips light with no motion you can see.
//   node tools/lmob_keys.mjs in.lmob [out.lmob] [--near-from 1] [--mm 3] [--deg 0.08]
// 1. A key that the straight line (slerp for turns) between its neighbours already gives within MM millimetres
//    (a turn within DEG degrees, a size within 0.1%) goes; the first and last keys stay, so loops still close.
// 2. A channel that never leaves the part's rest pose goes (LmobModel uses the rest pose where a clip has none).
// 3. --near-from n: the n nearest detail levels go, the next one becomes the near model (lmob_lighten keeps four;
//    level 1 is within 0.07 blocks of the full model). Vertices only the dropped levels used go with them.
// Works on LMB2 files (written by tools/lmob_lighten.mjs); the layout is in LmobModel.java.
import fs from "node:fs";

const args = process.argv.slice(2);
const opt = (k, d) => { const i = args.indexOf(k); if (i < 0) return d; const v = Number(args[i + 1]); args.splice(i, 2); return v; };
const MM = opt("--mm", 3), DEG = opt("--deg", 0.08), NEAR_FROM = opt("--near-from", 0);
const LMB1 = args.includes("--lmb1") && args.splice(args.indexOf("--lmb1"), 1);
const [src, dst = src] = args;
const b = fs.readFileSync(src);
if (b.readUInt32LE(0) !== 0x32424d4c) { console.log(`${src}: not LMB2 (run tools/lmob_lighten.mjs first)`); process.exit(1); }

let p = 4;
const n = b.readUInt16LE(p); p += 2;
const nodes = [];
for (let i = 0; i < n; i++, p += 44) nodes.push({ parent: b.readInt16LE(p), rest: [...Array(10)].map((_, k) => b.readFloatLE(p + 2 + k * 4)) });
const nodesEnd = p;
const mc = b.readUInt16LE(p); p += 2;
const levels = b.readUInt8(p); p += 1;
const meshes = [];
for (let m = 0; m < mc; m++) {
  const head = b.subarray(p, p + 24); p += 24;
  const vc = b.readInt32LE(p); p += 8;
  const pos = b.subarray(p, p + vc * 6); p += vc * 6;
  const col = b.subarray(p, p + vc * 3); p += vc * 3;
  const nor = b.subarray(p, p + vc * 3); p += vc * 3;
  const lv = [];
  for (let l = 0; l < levels; l++) { const t = b.readInt32LE(p); p += 4; const ix = new Uint16Array(t * 3); for (let i = 0; i < t * 3; i++) ix[i] = b.readUInt16LE(p + i * 2); p += t * 6; lv.push(ix); }
  meshes.push({ head, vc, pos, col, nor, lv });
}

/* Blocks per unit of each node's own space (its parent chain's rest sizes): turns a millimetre into its units. */
const blocksPer = nodes.map((_, i) => { let s = 1; for (let j = nodes[i].parent; j >= 0; j = nodes[j].parent) s *= Math.max(...nodes[j].rest.slice(7).map(Math.abs)); return s; });

const clipsAt = p;
const cc = b.readUInt16LE(p); p += 2;
const clips = [];
let keysBefore = 0, keysAfter = 0, chBefore = 0, chAfter = 0;
for (let c = 0; c < cc; c++) {
  const nl = b.readUInt8(p++); const name = b.subarray(p, p + nl); p += nl;
  const dur = b.readFloatLE(p); p += 4;
  const chs = b.readUInt16LE(p); p += 2;
  const out = [];
  for (let k = 0; k < chs; k++) {
    const node = b.readUInt16LE(p), path = b.readUInt8(p + 2), keys = b.readUInt16LE(p + 3); p += 5;
    const w = path === 1 ? 4 : 3;
    const t = [...Array(keys)].map((_, i) => b.readFloatLE(p + i * 4)); p += keys * 4;
    let v = [...Array(keys)].map((_, i) => [...Array(w)].map((_, j) => b.readFloatLE(p + (i * w + j) * 4))); p += keys * w * 4;
    // Packed turns can be whole numbers (a glb's normalised shorts, read raw): LmobModel normalises them, so do it here.
    if (path === 1) v = v.map(unit);
    chBefore++; keysBefore += keys;
    const tol = path === 0 ? (MM / 1000) / Math.max(blocksPer[node], 1e-12) : path === 1 ? (DEG * Math.PI) / 180 : 0.001;
    const err = (a, e) => path === 1 ? angle(a, e) : path === 0 ? dist(a, e) : rel(a, e);
    const rest = path === 0 ? nodes[node].rest.slice(0, 3) : path === 1 ? unit(nodes[node].rest.slice(3, 7)) : nodes[node].rest.slice(7);
    if (nodes[node].parent >= 0 && v.every((x) => err(x, rest) <= tol)) continue; // never leaves rest (the root keeps root motion)
    const keep = thin(t, v, path, err, tol);
    keysAfter += keep.length; chAfter++;
    out.push({ node, path, t: keep.map((i) => t[i]), v: keep.map((i) => v[i]) });
  }
  clips.push({ name, dur, out });
}

function unit(q) { const l = Math.hypot(...q) || 1; return q.map((x) => x / l); }
function dist(a, e) { return Math.hypot(a[0] - e[0], a[1] - e[1], a[2] - e[2]); }
function rel(a, e) { return Math.max(...a.map((x, i) => Math.abs(x - e[i]) / Math.max(Math.abs(e[i]), 1e-6))); }
function angle(a, e) { const d = Math.min(1, Math.abs(a[0] * e[0] + a[1] * e[1] + a[2] * e[2] + a[3] * e[3])); return 2 * Math.acos(d); }
function slerp(a, e, f) {
  let d = a[0] * e[0] + a[1] * e[1] + a[2] * e[2] + a[3] * e[3]; let s = 1;
  if (d < 0) { d = -d; s = -1; }
  if (d > 0.9995) { const r = a.map((x, i) => x + (s * e[i] - x) * f); const l = Math.hypot(...r); return r.map((x) => x / l); }
  const th = Math.acos(d), sn = Math.sin(th), wa = Math.sin((1 - f) * th) / sn, wb = (Math.sin(f * th) / sn) * s;
  return a.map((x, i) => x * wa + e[i] * wb);
}
/* Douglas-Peucker on time: keep the key that the line between kept keys misses most, until every key is within tol. */
function thin(t, v, path, err, tol) {
  const n = t.length; if (n <= 2) return [...Array(n).keys()];
  const keep = new Uint8Array(n); keep[0] = keep[n - 1] = 1;
  const stack = [[0, n - 1]];
  while (stack.length) {
    const [a, z] = stack.pop(); let worst = -1, at = -1;
    for (let i = a + 1; i < z; i++) {
      const f = (t[i] - t[a]) / Math.max(t[z] - t[a], 1e-9);
      const guess = path === 1 ? slerp(v[a], v[z], f) : v[a].map((x, k) => x + (v[z][k] - x) * f);
      const e = err(v[i], guess); if (e > worst) { worst = e; at = i; }
    }
    if (worst > tol) { keep[at] = 1; stack.push([a, at], [at, z]); }
  }
  return [...keep.keys()].filter((i) => keep[i]);
}

/* --lmb1: the near level alone with its clips untouched, as tools/lmob_lighten.mjs takes it (to level again). */
if (LMB1) {
  const parts = [b.subarray(0, nodesEnd)];
  parts[0] = Buffer.from(parts[0]); parts[0].writeUInt32LE(0x31424d4c, 0);
  const mh = Buffer.alloc(2); mh.writeUInt16LE(mc, 0); parts.push(mh);
  for (const m of meshes) {
    const ix = m.lv[0]; let used = 0; for (const x of ix) used = Math.max(used, x + 1);
    const cnt = Buffer.alloc(8); cnt.writeInt32LE(used, 0); cnt.writeInt32LE(ix.length / 3, 4);
    const ib = Buffer.alloc(ix.length * 2); ix.forEach((x, i) => ib.writeUInt16LE(x, i * 2));
    parts.push(Buffer.from(m.head), cnt, m.pos.subarray(0, used * 6), m.col.subarray(0, used * 3), ib);
  }
  parts.push(b.subarray(clipsAt));
  fs.writeFileSync(dst, Buffer.concat(parts));
  console.log(`${dst}: LMB1, ${meshes.reduce((a, m) => a + m.lv[0].length / 3, 0)} triangles`);
  process.exit(0);
}

/* Write it back: LMB3, the clips packed in shorts. */
const parts = [Buffer.from(b.subarray(0, nodesEnd))];
parts[0].writeUInt32LE(0x33424d4c, 0);
const keepLv = levels - NEAR_FROM;
const mh = Buffer.alloc(3); mh.writeUInt16LE(mc, 0); mh.writeUInt8(keepLv, 2); parts.push(mh);
const tris = Array(keepLv).fill(0); let vBefore = 0, vAfter = 0;
for (const m of meshes) {
  const lv = m.lv.slice(NEAR_FROM);
  let used = 0; for (const ix of lv) for (const x of ix) used = Math.max(used, x + 1);
  if (NEAR_FROM === 0) used = m.vc;
  vBefore += m.vc; vAfter += used;
  const head = Buffer.from(m.head); const cnt = Buffer.alloc(8); cnt.writeInt32LE(used, 0);
  parts.push(head, cnt, m.pos.subarray(0, used * 6), m.col.subarray(0, used * 3), m.nor.subarray(0, used * 3));
  lv.forEach((ix, l) => { tris[l] += ix.length / 3; const ib = Buffer.alloc(4 + ix.length * 2); ib.writeInt32LE(ix.length / 3, 0); ix.forEach((x, i) => ib.writeUInt16LE(x, 4 + i * 2)); parts.push(ib); });
}
const ch = Buffer.alloc(2); ch.writeUInt16LE(clips.length, 0); parts.push(ch);
for (const c of clips) {
  const h = Buffer.alloc(1 + c.name.length + 6); h.writeUInt8(c.name.length, 0); c.name.copy(h, 1);
  h.writeFloatLE(c.dur, 1 + c.name.length); h.writeUInt16LE(c.out.length, 5 + c.name.length); parts.push(h);
  for (const o of c.out) {
    // node, path, keys; last time (f32), times as shares of it (u16); turns as int16 x4, or low + span (f32 x6) and u16 x3
    const k = o.t.length, last = Math.max(o.t[k - 1], 1e-6), rot = o.path === 1;
    const cb = Buffer.alloc(5 + 4 + k * 2 + (rot ? k * 8 : 24 + k * 6));
    cb.writeUInt16LE(o.node, 0); cb.writeUInt8(o.path, 2); cb.writeUInt16LE(k, 3); cb.writeFloatLE(last, 5);
    let q = 9;
    for (const x of o.t) { cb.writeUInt16LE(Math.round(Math.min(1, Math.max(0, x / last)) * 65535), q); q += 2; }
    if (rot) {
      for (const x of o.v) for (const y of x) { cb.writeInt16LE(Math.round(Math.max(-1, Math.min(1, y)) * 32767), q); q += 2; }
    } else {
      const lo = [0, 1, 2].map((j) => Math.min(...o.v.map((x) => x[j]))), span = [0, 1, 2].map((j) => Math.max(...o.v.map((x) => x[j])) - lo[j]);
      for (const x of [...lo, ...span]) { cb.writeFloatLE(x, q); q += 4; }
      for (const x of o.v) for (let j = 0; j < 3; j++) { cb.writeUInt16LE(span[j] > 0 ? Math.round(((x[j] - lo[j]) / span[j]) * 65535) : 0, q); q += 2; }
    }
    parts.push(cb);
  }
}
const done = Buffer.concat(parts);
fs.writeFileSync(dst, done);
console.log(`${dst}: keys ${keysBefore} -> ${keysAfter}, channels ${chBefore} -> ${chAfter}; vertices ${vBefore} -> ${vAfter}; triangles near ${tris[0]} (levels ${tris.join(" / ")}); ${b.length >> 10} -> ${done.length >> 10} KB`);
