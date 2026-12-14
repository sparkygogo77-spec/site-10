// WOUNDSALL: packs what BodyTableMaker saw (build/run/clientGameTest/bodies.json) into src/main/resources/lanternring/bodies.json:
// clothes, hair and mushrooms left out, and bodies that are another one's model at another size made from it.
//   node tools/bodies.mjs [from.json]
import { readFileSync, writeFileSync } from "node:fs";
const from = process.argv[2] ?? "build/run/clientGameTest/bodies.json";
const j = JSON.parse(readFileSync(from, "utf8"));
const WORN = /(^|\/)(hat\d*|hat_rim|.*sleeve|.*pants|jacket|.*mushroom.*|mane|lanternring_.*|inner_mouth|inside_cube|base_plate)(#\d+)?$/;
// id: [whose model, how many times its size, its own height, its own width]
const SAME = { "lanternring:dragon_construct": ["minecraft:ender_dragon", 0.15, 1.2, 2.4], "lanternring:sentry_construct": ["minecraft:guardian", 1, 0.85, 0.85] };
const r = (v) => Math.round(v * 1000) / 1000;
for (const [id, [of, k, h, w]] of Object.entries(SAME)) j[id] = { h, w, parts: j[of].parts.map((p) => ({ n: p.n, b: p.b.map((v) => v * k), at: p.at.map((v, i) => (i < 3 ? v * k : v)) })) };
const out = {};
let n = 0;
for (const id of Object.keys(j).sort()) {
  const parts = j[id].parts.filter((p) => !WORN.test(p.n));
  if (!parts.length) throw new Error(`${id} has no parts left`);
  for (const p of parts) if ([...p.b, ...p.at].some((v) => !Number.isFinite(v))) throw new Error(`${id} ${p.n} is not a number`);
  out[id] = { h: j[id].h, w: j[id].w, parts: parts.map((p) => ({ n: p.n, b: p.b.map(r), at: p.at.map((v, i) => (i < 3 ? r(v) : v)) })) };
  n += parts.length;
}
writeFileSync("src/main/resources/lanternring/bodies.json", "{\n" + Object.entries(out).map(([k, v]) => `${JSON.stringify(k)}:${JSON.stringify(v)}`).join(",\n") + "\n}\n");
console.log(`${Object.keys(out).length} bodies, ${n} parts`);
