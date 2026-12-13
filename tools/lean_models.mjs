// JARLEAN: drops from every block and item model the faces nobody can ever see (buried in, or flat against, other
// solid boxes of the same model), and writes the file without spaces. Same look, fewer faces, smaller jar.
//   node tools/lean_models.mjs [--check]      run it after adding or regenerating a model; safe to repeat
// Only boxes with six opaque faces cover others, only boxes turned the same way are compared, and every file is then
// checked another way: rays from all round must never meet a dropped face first.
import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";

const ROOT = path.resolve(import.meta.dirname, "../src/main/resources/assets/lanternring");
const CHECK = process.argv.includes("--check");
const IN = 2e-3, SAME = 1e-4;
const SIDES = { down: [1, -1], up: [1, 1], north: [2, -1], south: [2, 1], west: [0, -1], east: [0, 1] };

/* ---- pictures: just enough PNG to ask "is this part opaque?" ---- */
const pictures = new Map();
function alpha(id) {
  if (pictures.has(id)) return pictures.get(id);
  let out = null;
  const file = id.startsWith("lanternring:") ? path.join(ROOT, "textures", id.slice(12) + ".png") : null;
  if (file && fs.existsSync(file)) out = read(fs.readFileSync(file));
  pictures.set(id, out);
  return out;
}
function read(b) {
  let p = 8, w, h, depth, type, lace, trns = null; const data = [];
  while (p < b.length) {
    const n = b.readUInt32BE(p), t = b.toString("latin1", p + 4, p + 8), d = b.subarray(p + 8, p + 8 + n);
    if (t === "IHDR") { w = d.readUInt32BE(0); h = d.readUInt32BE(4); depth = d[8]; type = d[9]; lace = d[12]; }
    else if (t === "tRNS") trns = d; else if (t === "IDAT") data.push(d);
    p += 12 + n;
  }
  if (!trns && type !== 4 && type !== 6) return { w, h, opaque: () => true };
  if (lace || (type !== 3 && depth !== 8) || (trns && type !== 3)) return null; // not worth reading: such a box covers nothing
  const ch = type === 6 ? 4 : type === 4 ? 2 : 1, row = Math.ceil((w * ch * depth) / 8), raw = zlib.inflateSync(Buffer.concat(data)), px = Buffer.alloc(row * h), bpp = Math.max(1, (ch * depth) >> 3);
  for (let y = 0; y < h; y++) {
    const f = raw[y * (row + 1)];
    for (let x = 0; x < row; x++) {
      const a = x >= bpp ? px[y * row + x - bpp] : 0, u = y ? px[(y - 1) * row + x] : 0, c = x >= bpp && y ? px[(y - 1) * row + x - bpp] : 0;
      const g = a + u - c, [pa, pb, pc] = [Math.abs(g - a), Math.abs(g - u), Math.abs(g - c)];
      px[y * row + x] = raw[y * (row + 1) + 1 + x] + [0, a, u, (a + u) >> 1, pa <= pb && pa <= pc ? a : pb <= pc ? u : c][f];
    }
  }
  const at = type === 3 ? (x, y) => { const v = (px[y * row + ((x * depth) >> 3)] >> (8 - depth - ((x * depth) & 7))) & ((1 << depth) - 1); return v < (trns?.length ?? 0) ? trns[v] : 255; } : (x, y) => px[y * row + x * ch + ch - 1];
  return { w, h, opaque: at };
}

/** Whether the part of the picture a face uses is opaque in every frame (an animated strip is square frames). */
function solidFace(face, textures) {
  let id = face.texture;
  for (let i = 0; i < 9 && id?.startsWith("#"); i++) { id = textures[id.slice(1)]; if (id && typeof id === "object") id = id.force_translucent ? null : id.sprite; }
  const pic = id && alpha(id);
  if (!pic || !face.uv) return false;
  const side = Math.min(pic.w, pic.h), frames = Math.floor(pic.h / side), [u0, v0, u1, v1] = face.uv;
  const x0 = Math.floor((Math.min(u0, u1) * pic.w) / 16 + 1e-6), x1 = Math.max(x0 + 1, Math.ceil((Math.max(u0, u1) * pic.w) / 16 - 1e-6));
  const y0 = Math.floor((Math.min(v0, v1) * side) / 16 + 1e-6), y1 = Math.max(y0 + 1, Math.ceil((Math.max(v0, v1) * side) / 16 - 1e-6));
  for (let f = 0; f < frames; f++) for (let y = y0; y < Math.min(y1, side); y++) for (let x = x0; x < Math.min(x1, pic.w); x++) if (![255, true].includes(pic.opaque(x, y + f * side))) return false;
  return true;
}

const spin = (p, t, back) => {
  let [x, y, z] = p; const s = back ? -1 : 1;
  const r = (a, b, d) => { const k = (d * s * Math.PI) / 180; return [a * Math.cos(k) - b * Math.sin(k), a * Math.sin(k) + b * Math.cos(k)]; };
  const X = () => ([y, z] = r(y, z, t[0])), Y = () => ([z, x] = r(z, x, t[1])), Z = () => ([x, y] = r(x, y, t[2]));
  for (const f of back ? [Z, Y, X] : [X, Y, Z]) f();
  return [x, y, z];
};

function boxes(model) {
  return model.elements.map((e, i) => {
    const r = e.rotation, o = r?.origin ?? [0, 0, 0], t = !r ? [0, 0, 0] : r.axis ? ["x", "y", "z"].map((k) => (k === r.axis ? r.angle : 0)) : [r.x ?? 0, r.y ?? 0, r.z ?? 0];
    const s = spin(o, t, true).map((v, k) => v - o[k]);
    const full = Object.keys(SIDES).every((k) => e.faces?.[k] && solidFace(e.faces[k], model.textures ?? {}));
    return { e, i, t, o, lo: e.from.map((v, k) => v + s[k]), hi: e.to.map((v, k) => v + s[k]), full, key: r?.rescale ? `own ${i}` : t.join() };
  });
}

function covered(x0, y0, x1, y1, cs, from = 0) {
  if (x1 - x0 < SAME || y1 - y0 < SAME) return true;
  for (let i = from; i < cs.length; i++) {
    const c = cs[i], a = Math.max(x0, c[0]), b = Math.max(y0, c[1]), x = Math.min(x1, c[2]), y = Math.min(y1, c[3]);
    if (x - a < SAME || y - b < SAME) continue;
    return covered(x0, y0, a, y1, cs, i + 1) && covered(x, y0, x1, y1, cs, i + 1) && covered(a, y0, x, b, cs, i + 1) && covered(a, y, x, y1, cs, i + 1);
  }
  return false;
}

function buried(all) {
  const out = [];
  for (const b of all) for (const [side, [a, s]] of Object.entries(SIDES)) {
    if (!b.e.faces?.[side]) continue;
    const u = (a + 1) % 3, v = (a + 2) % 3, plane = s > 0 ? b.hi[a] : b.lo[a], near = s > 0 ? plane : plane - IN, far = s > 0 ? plane + IN : plane;
    const cs = all.filter((c) => c !== b && c.full && c.key === b.key && c.lo[a] <= near + SAME && c.hi[a] >= far - SAME && c.lo[u] < b.hi[u] && c.hi[u] > b.lo[u] && c.lo[v] < b.hi[v] && c.hi[v] > b.lo[v]).map((c) => [c.lo[u], c.lo[v], c.hi[u], c.hi[v]]);
    if (cs.length && covered(b.lo[u], b.lo[v], b.hi[u], b.hi[v], cs)) out.push([b.i, side]);
  }
  return out;
}

/** Rays from all round: how many meet a dropped face nearer than any face that stays. */
function wrong(all, drop, rays = 6000) {
  const gone = new Set(drop.map(([i, s]) => `${i} ${s}`)); let bad = 0, seed = 7;
  const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  const lo = [0, 1, 2].map((k) => Math.min(...all.map((b) => b.e.from[k]))), hi = [0, 1, 2].map((k) => Math.max(...all.map((b) => b.e.to[k])));
  const keys = new Map(); for (const b of all) (keys.get(b.key) ?? keys.set(b.key, []).get(b.key)).push(b);
  for (let n = 0; n < rays; n++) {
    const y = 2 * rnd() - 1, an = rnd() * 6.283185, r = Math.sqrt(1 - y * y), d = [r * Math.cos(an), y, r * Math.sin(an)].map((v) => v + 1e-9);
    const at = lo.map((v, k) => v + rnd() * (hi[k] - v)), o = at.map((v, k) => v - d[k] * 200);
    let keep = Infinity, lost = Infinity;
    for (const group of keys.values()) {
      const O = spin(o, group[0].t, true), D = spin(d, group[0].t, true);
      for (const b of group) for (const [side, [a, s]] of Object.entries(SIDES)) {
        if (!b.e.faces?.[side] || D[a] * s >= 0) continue; // only faces turned to the eye are drawn
        const t = ((s > 0 ? b.hi[a] : b.lo[a]) - O[a]) / D[a], u = (a + 1) % 3, v = (a + 2) % 3, pu = O[u] + D[u] * t, pv = O[v] + D[v] * t;
        if (pu < b.lo[u] || pu > b.hi[u] || pv < b.lo[v] || pv > b.hi[v]) continue;
        if (gone.has(`${b.i} ${side}`)) lost = Math.min(lost, t); else keep = Math.min(keep, t);
      }
    }
    if (lost < keep - 5e-3) bad++;
  }
  return bad;
}

let files = 0, before = 0, after = 0, kb = 0, small = 0;
const walk = (d) => fs.readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(d, e.name)) : e.name.endsWith(".json") ? [path.join(d, e.name)] : []));
for (const f of walk(path.join(ROOT, "models"))) {
  const text = fs.readFileSync(f, "utf8"), model = JSON.parse(text);
  if (!model.elements || model.elements.length < 2) continue;
  const all = boxes(model), drop = buried(all), count = all.reduce((n, b) => n + Object.keys(b.e.faces ?? {}).length, 0);
  before += count; after += count - drop.length; kb += text.length;
  if (drop.length) {
    const bad = wrong(all, drop);
    console.log(`${path.basename(f)}: ${count} -> ${count - drop.length} faces, ${bad} of 6000 rays wrong`);
    if (bad) { console.log("  left alone"); after += drop.length; small += text.length; continue; }
    files++;
    for (const [i, side] of drop) delete model.elements[i].faces[side];
    model.elements = model.elements.filter((e) => Object.keys(e.faces ?? {}).length);
  }
  const lean = JSON.stringify(model, (k, v) => (typeof v === "number" ? +v.toFixed(5) : v)) + "\n";
  small += lean.length;
  if (!CHECK && lean.length < text.length) fs.writeFileSync(f, lean);
}
console.log(`${files} models lighter: ${before} -> ${after} faces, ${kb >> 10} -> ${small >> 10} KB`);

/* For the game's own loader (HiddenFaces): which boxes of every Blockbench model are opaque all round (box UV). */
const covers = {};
for (const f of fs.readdirSync(path.join(ROOT, "bbmodel")).filter((f) => f.endsWith(".bbmodel")).sort()) {
  const name = f.slice(0, -8), j = JSON.parse(fs.readFileSync(path.join(ROOT, "bbmodel", f), "utf8")), pic = alpha(`lanternring:entity/bb/${name}`);
  if (!pic || !j.elements) continue;
  const kx = pic.w / j.resolution.width, ky = pic.h / j.resolution.height;
  const clear = (u0, v0, u1, v1) => {
    const x0 = Math.floor(u0 * kx), y0 = Math.floor(v0 * ky), x1 = Math.max(x0 + 1, Math.ceil(u1 * kx)), y1 = Math.max(y0 + 1, Math.ceil(v1 * ky));
    if (x0 < 0 || y0 < 0 || x1 > pic.w || y1 > pic.h) return false;
    for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) if (pic.opaque(x, y) !== 255 && pic.opaque(x, y) !== true) return false;
    return true;
  };
  const row = j.elements.map((e) => {
    if (!e.from) return "0";
    const [u, v] = (e.uv_offset ?? [0, 0]).map(Math.trunc), [dx, dy, dz] = e.to.map((x, k) => x - e.from[k]);
    return clear(u + dz, v, u + dz + dx * 2, v + dz) && clear(u, v + dz, u + dz * 2 + dx * 2, v + dz + dy) ? "1" : "0";
  }).join("");
  if (row.includes("1")) covers[name] = row;
}
const list = path.join(ROOT, "bbmodel", "covers.json"), text = JSON.stringify(covers, null, "\t") + "\n";
const stale = !fs.existsSync(list) || fs.readFileSync(list, "utf8").replace(/\r/g, "") !== text;
if (!CHECK) fs.writeFileSync(list, text);
console.log(`covers.json: ${Object.keys(covers).length} models${CHECK && stale ? ", out of date: run this tool without --check" : ""}`);
if (CHECK && (after < before || stale)) process.exit(1);
