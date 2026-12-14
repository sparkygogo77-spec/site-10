#!/usr/bin/env node
/**
 * 🧟 ZOMBIEMOD: makes the round mode's first look, our own (no other game's art): the Rotwalker as a rigged Blockbench
 * cube model with a 64×64 pixel texture (box UV, shaded per face, every face drawn), its spawn egg, and the boarded
 * window's seven block models (0 to 6 boards) with their own plank and frame textures. Mobs are blocky textured cube
 * models (J, 9 Dec); the zombie modelling round's takes replace rotwalker.bbmodel and rotwalker.png later.
 *
 *   node tools/zombies/zombies_assets.mjs        (from the mod's root; writes into src/main/resources/assets/lanternring)
 */
import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";
import crypto from "node:crypto";

const A = path.resolve("src/main/resources/assets/lanternring");

/* ---------- a tiny PNG writer ---------- */
const CRC = new Int32Array(256).map((_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c; });
const crc = (b) => { let c = -1; for (const x of b) c = CRC[(c ^ x) & 255] ^ (c >>> 8); return (c ^ -1) >>> 0; };
function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type), data]);
  const c = Buffer.alloc(4); c.writeUInt32BE(crc(td));
  return Buffer.concat([len, td, c]);
}
function png(w, h, px) {
  const raw = Buffer.alloc((w * 4 + 1) * h);
  for (let y = 0; y < h; y++) { raw[y * (w * 4 + 1)] = 0; for (let x = 0; x < w; x++) { const p = px[y * w + x] ?? [0, 0, 0, 0]; raw.set(p.length === 4 ? p : [...p, 255], y * (w * 4 + 1) + 1 + x * 4); } }
  const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(w, 0); ihdr.writeUInt32BE(h, 4); ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk("IHDR", ihdr), chunk("IDAT", zlib.deflateSync(raw)), chunk("IEND", Buffer.alloc(0))]);
}

/* ---------- seeded noise ---------- */
let seed = 1911;
const rnd = () => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return seed / 0x7fffffff; };
const hex = (h) => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)];
const shade = (c, f) => c.map((v) => Math.max(0, Math.min(255, Math.round(v * f))));
const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
/** Pixel shading: a base colour with per-pixel grain and darker blotches. */
const grain = (c, amt = 0.12) => shade(c, 1 + (rnd() * 2 - 1) * amt);

/* ---------- the Rotwalker ---------- */
const W = 64, H = 64;
const tex = new Array(W * H).fill(null);
const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < H) tex[y * W + x] = c; };

const SKIN = hex("#7f8c69"), SKIN_D = hex("#5d6b4c"), BRUISE = hex("#6b5a68"), SHIRT = hex("#4d5866"), SHIRT_D = hex("#363f4b"),
  TROUSER = hex("#3d342b"), TROUSER_D = hex("#2a241e"), GRIME = hex("#463c2f"), SOCKET = hex("#1d1f19"), EYE = hex("#c9a040"), MOUTH = hex("#2b1a1a"), TOOTH = hex("#c8c2a0"), BONE = hex("#cfc8ae");

/** Box UV faces of a cube w×h×d at (u, v): each painted by fn(face, x, y, fw, fh). Top lighter, bottom darker. */
function box(u, v, w, h, d, fn) {
  const faces = {
    top: [u + d, v, w, d, 1.12], bottom: [u + d + w, v, w, d, 0.7],
    right: [u, v + d, d, h, 0.88], front: [u + d, v + d, w, h, 1.0], left: [u + d + w, v + d, d, h, 0.88], back: [u + 2 * d + w, v + d, w, h, 0.8],
  };
  for (const [face, [fx, fy, fw, fh, light]] of Object.entries(faces))
    for (let y = 0; y < fh; y++) for (let x = 0; x < fw; x++) set(fx + x, fy + y, shade(fn(face, x, y, fw, fh), light));
}
const skin = () => (rnd() < 0.12 ? grain(SKIN_D) : rnd() < 0.04 ? grain(BRUISE) : grain(SKIN));

// Head 8×8×8 at (0,0): sunken eye sockets with a dim amber point, a torn mouth line, patchy scalp.
box(0, 0, 8, 8, 8, (f, x, y) => {
  if (f === "top") return rnd() < 0.35 ? grain(GRIME) : skin();
  if (f === "front") {
    if (y >= 2 && y <= 3 && (x === 1 || x === 2 || x === 5 || x === 6)) return (x === 2 || x === 5) && y === 3 ? EYE : SOCKET;
    if (y === 4 && x === 4) return SKIN_D; // the nose gone
    if (y === 6 && x >= 1 && x <= 6) return x % 2 ? TOOTH : MOUTH;
    if (y === 7 && x >= 2 && x <= 5) return MOUTH;
    return y < 1 && rnd() < 0.5 ? grain(GRIME) : skin();
  }
  return y < 2 && rnd() < 0.4 ? grain(GRIME) : skin();
});
// Jaw 6×2×4 at (32,0), hanging open.
box(32, 0, 6, 2, 4, (f, x, y) => (f === "front" && y === 0 ? (x % 2 ? TOOTH : MOUTH) : f === "top" ? MOUTH : skin()));
// Body 8×12×4 at (16,16): a torn shirt over skin, ribs showing through the tears.
box(16, 16, 8, 12, 4, (f, x, y, fw, fh) => {
  const tear = (f === "front" && ((y > 5 && y < 9 && x > 1 && x < 6) || (y > 9 && x < 3))) || (f === "back" && y > 8 && x > 4);
  if (tear) return f === "front" && y > 5 && y < 9 && y % 2 === 0 ? BONE : skin();
  if (y >= fh - 1 && rnd() < 0.5) return grain(SHIRT_D);
  return rnd() < 0.15 ? grain(SHIRT_D) : rnd() < 0.05 ? grain(GRIME) : grain(SHIRT);
});
// Legs 4×12×4 at (0,16) and (0,32): ragged trousers to the shin, bare grimy feet.
for (const [u, v] of [[0, 16], [0, 32]]) box(u, v, 4, 12, 4, (f, x, y, fw, fh) => {
  if (f === "bottom") return grain(GRIME);
  if (f === "top") return grain(TROUSER_D);
  if (y >= fh - 2) return rnd() < 0.5 ? grain(GRIME) : skin();
  if (y >= fh - 4) return rnd() < 0.5 ? grain(TROUSER_D) : skin();
  return rnd() < 0.18 ? grain(TROUSER_D) : grain(TROUSER);
});
// Arms 3×14×3 at (40,16) and (52,16): long and thin, a torn sleeve at the shoulder, dark hands.
for (const [u, v] of [[40, 16], [52, 16]]) box(u, v, 3, 14, 3, (f, x, y, fw, fh) => {
  if (f === "top" || y < 3) return rnd() < 0.3 ? grain(SHIRT_D) : grain(SHIRT);
  if (y >= fh - 3) return rnd() < 0.4 ? grain(GRIME) : grain(SKIN_D);
  return skin();
});
// A torn shirt flap 8×4×1 at (16,32).
box(16, 32, 8, 4, 1, (f, x, y) => (y === 3 && x % 3 === 0 ? [0, 0, 0, 0] : rnd() < 0.2 ? grain(SHIRT_D) : grain(SHIRT)));

/* The rig: Blockbench coordinates, feet at y = 0, the face toward -z (box UV "front"). */
const els = [];
const cube = (name, from, to, uv, inflate = 0) => { const uuid = crypto.randomUUID(); els.push({ name, type: "cube", uuid, from, to, uv_offset: uv, inflate, box_uv: true, origin: [0, 0, 0], rotation: [0, 0, 0], faces: {} }); return uuid; };
const group = (name, origin, children) => ({ name, origin, rotation: [0, 0, 0], uuid: crypto.randomUUID(), export: true, isOpen: true, children });
const outliner = [
  group("body", [0, 12, 0], [
    cube("torso", [-4, 12, -2], [4, 24, 2], [16, 16]),
    cube("flap", [-4, 9, -2.6], [4, 13, -1.6], [16, 32]),
    group("head", [0, 24, 0], [cube("skull", [-4, 24, -4], [4, 32, 4], [0, 0]), group("jaw", [0, 24.5, -2], [cube("jaw", [-3, 22.5, -4.4], [3, 24.5, -0.4], [32, 0])])]),
    group("arm_right", [-5, 22.5, 0], [cube("arm_r", [-7, 9, -1.5], [-4, 23, 1.5], [40, 16])]),
    group("arm_left", [5, 22.5, 0], [cube("arm_l", [4, 9, -1.5], [7, 23, 1.5], [52, 16])]),
  ]),
  group("leg_right", [-2, 12, 0], [cube("leg_r", [-4, 0, -2], [0, 12, 2], [0, 16])]),
  group("leg_left", [2, 12, 0], [cube("leg_l", [0, 0, -2], [4, 12, 2], [0, 32])]),
];
const bb = { meta: { format_version: "4.5", model_format: "modded_entity", box_uv: true }, name: "rotwalker", resolution: { width: W, height: H }, elements: els, outliner,
  textures: [{ name: "rotwalker.png", path: "../../textures/entity/bb/rotwalker.png", id: "0" }],
  _about: "🧟 ZOMBIEMOD's first Rotwalker (tools/zombies/zombies_assets.mjs); the zombie modelling round replaces it. Groups are the bones RotwalkerModel animates: body, head, jaw, arm_right, arm_left, leg_right, leg_left." };

fs.mkdirSync(path.join(A, "bbmodel"), { recursive: true });
fs.writeFileSync(path.join(A, "bbmodel/rotwalker.bbmodel"), JSON.stringify(bb, null, 1));
fs.mkdirSync(path.join(A, "textures/entity/bb"), { recursive: true });
fs.writeFileSync(path.join(A, "textures/entity/bb/rotwalker.png"), png(W, H, tex));

/* ---------- the spawn egg (16×16): a mottled grey-green egg with dark spots ---------- */
{
  const e = new Array(256).fill(null);
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
    const dx = (x - 7.5) / 5.2, dy = (y - 8.5) / 6.8 + (y < 8 ? 0.0 : 0);
    if (dx * dx + dy * dy > 1) continue;
    const edge = dx * dx + dy * dy > 0.72;
    let c = rnd() < 0.2 ? SKIN_D : SKIN;
    if (((x * 7 + y * 3) % 11 === 0 || (x * 5 + y * 9) % 13 === 0) && !edge) c = SOCKET;
    e[y * 16 + x] = shade(edge ? shade(c, 0.6) : c, 1 + (rnd() - 0.5) * 0.15 - (dx + dy) * 0.08);
  }
  fs.writeFileSync(path.join(A, "textures/item/rotwalker_spawn_egg.png"), png(16, 16, e));
  fs.writeFileSync(path.join(A, "models/item/rotwalker_spawn_egg.json"), JSON.stringify({ parent: "minecraft:item/generated", textures: { layer0: "lanternring:item/rotwalker_spawn_egg" } }, null, 2) + "\n");
  fs.writeFileSync(path.join(A, "items/rotwalker_spawn_egg.json"), JSON.stringify({ model: { type: "minecraft:model", model: "lanternring:item/rotwalker_spawn_egg" } }, null, 2) + "\n");
}

/* ---------- the boarded window ---------- */
{
  const PLANK = hex("#7a5a38"), PLANK_D = hex("#5a4128"), NAIL = hex("#8d8f93"), FRAME = hex("#4b3a2a"), FRAME_D = hex("#33271c");
  const board = new Array(256).fill(null), frame = new Array(256).fill(null);
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
    let c = (y + Math.floor(x / 5)) % 4 === 0 ? PLANK_D : PLANK; // the grain runs along
    if ((x === 1 || x === 14) && (y === 7 || y === 8)) c = NAIL;
    board[y * 16 + x] = grain(c, 0.1);
    frame[y * 16 + x] = grain(x === 0 || x === 15 || y === 0 || y === 15 ? FRAME_D : FRAME, 0.1);
  }
  fs.writeFileSync(path.join(A, "textures/block/zm_window_board.png"), png(16, 16, board));
  fs.writeFileSync(path.join(A, "textures/block/zm_window_frame.png"), png(16, 16, frame));
  const faces = (t, uv) => Object.fromEntries(["north", "south", "east", "west", "up", "down"].map((f) => [f, { texture: t, uv: uv ?? [0, 0, 16, 16] }]));
  // KINO: a frame round a hole two blocks high (posts, a sill, a lintel), then up to six boards nailed across it.
  const frameEls = [
    { from: [-1, 0, 5], to: [1, 32, 11], faces: faces("#frame") }, { from: [15, 0, 5], to: [17, 32, 11], faces: faces("#frame") },
    { from: [1, 0, 6], to: [15, 1, 10], faces: faces("#frame") }, { from: [1, 30, 5], to: [15, 32, 11], faces: faces("#frame") },
  ];
  // Each board its own length and height, nailed on unevenly (no two alike).
  const ends = [[-2, 17], [-1, 18.5], [-3, 16.5], [-1.5, 18], [-2.5, 17.5], [-0.5, 18.5]];
  const boardEl = (i) => ({ from: [ends[i][0], 3 + i * 4.5, 4], to: [ends[i][1], 6.1 + i * 4.5 + (i % 2) * 0.5, 5], faces: faces("#board", [0, 4, 16, 7]),
    rotation: { origin: [8, 4.5 + i * 4.5, 4.5], axis: "z", angle: [4, -6, 8, -3, 5, -9][i] } });
  for (let n = 0; n <= 6; n++) {
    const el = [...frameEls];
    for (let i = 0; i < n; i++) { const b = boardEl(i); el.push(b); const back = structuredClone(b); back.from[2] = 11; back.to[2] = 12; back.rotation.angle = -b.rotation.angle / 2; back.rotation.origin[2] = 11.5; el.push(back); }
    fs.writeFileSync(path.join(A, `models/block/zm_window_${n}.json`), JSON.stringify({ parent: "minecraft:block/block", ambientocclusion: false,
      textures: { particle: "lanternring:block/zm_window_board", board: "lanternring:block/zm_window_board", frame: "lanternring:block/zm_window_frame" }, elements: el }, null, 1) + "\n");
  }
  fs.writeFileSync(path.join(A, "blockstates/zm_window.json"), JSON.stringify({ variants: Object.fromEntries(Array.from({ length: 7 }, (_, n) => [[`axis=x,boards=${n}`, { model: `lanternring:block/zm_window_${n}` }], [`axis=z,boards=${n}`, { model: `lanternring:block/zm_window_${n}`, y: 90 }]]).flat()) }, null, 1) + "\n");
  fs.writeFileSync(path.join(A, "items/zm_window.json"), JSON.stringify({ model: { type: "minecraft:model", model: "lanternring:block/zm_window_6" } }, null, 2) + "\n");
}
console.log("zombies assets written under", A);
