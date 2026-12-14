// 🏰 CITIES: posts its rounds into handovers/lanes.json.   node <this file>   (from the Pleo folder; safe to run again)
import fs from "node:fs";
const F = "handovers/lanes.json", P = "handovers/open/cities/", LL = "C:/Users/Josh/Documents/LanternLive/creatures/cities/", at = new Date().toISOString();
const opt = (key, label, m, pics, why, pick) => ({ key, label: `${key} · ${label}`, picture: P + pics[0], pictures: pics.map((p) => P + p), why: why + (pick ? " My pick." : ""), model: m, glb: `${LL}${m}.glb`, card: `${LL}${m}.card.json`, view: "model", ...(pick ? { pick: true } : {}) });
const rounds = [
  { id: "cities-cathedral-1", title: "🏰 Four wizard cathedrals, each the only one of its kind.", picture: `${P}cathedral_0-215.png`,
    question: "How well does each wizard cathedral suit your world, from 1 to 10? They are rare, and each city's is built differently. A 10 is final; my pick is the broken spire.",
    options: [
      opt("A", "The broken spire", "city_cathedral_0", ["cathedral_0-215.png", "cathedral_0-180-cut.png"], "One tall tower whose top snapped off and never fell: it hangs over the stump with stones drifting in the gap. Blue glass. Inside, a heart of light hangs over the floor.", true),
      opt("B", "The tree through the roof", "city_cathedral_1", ["cathedral_1-150.png"], "A tree with lights in its leaves grew up from the altar and out of the roof. One tower is finished, the other still has its scaffolding."),
      opt("C", "The rings", "city_cathedral_2", ["cathedral_2-215.png"], "Three great tilted rings, old copper and crystal, hang round one of two spires. Violet glass."),
      opt("D", "The river that climbs", "city_cathedral_3", ["cathedral_3-200.png"], "Two streams of light run up the front, meet at the peak, follow the roof and fall off the back."),
    ] },
  { id: "cities-smithies-1", title: "🏰 Three smithies with three different shapes. Nothing on them says how good the smith is.", picture: `${P}smithy_1-205.png`,
    question: "How well does each smithy suit your cities, from 1 to 10? Any smith, poor or great, may work in any of them, so you only learn from what he makes. My pick is the sunk forge.",
    options: [
      opt("A", "The lean-to", "city_smithy_0", ["smithy_0-205.png"], "A rough stack, one fire, half a plank roof with holes in it, and scrap lying about."),
      opt("B", "The yard forge", "city_smithy_1", ["smithy_1-205.png"], "Two fires round one great chimney in an open hall, a crane with a lump of iron on its chain, a water trough, and slats in the roof that let the heat out."),
      opt("C", "The sunk forge", "city_smithy_2", ["smithy_2-205.png", "smithy_2-180-cut.png"], "Black and quiet from the street, with fire showing through slots high up. Inside, steps go down to a ring of lava round one anvil. The second picture is cut open.", true),
    ] },
].map((r, i) => ({ lane: "cities", n: i + 1, at, multi: true, ...r }));
let miss = 0;
for (const r of rounds) for (const o of r.options) for (const p of [r.picture, ...o.pictures, o.glb, o.card]) if (!fs.existsSync(p)) { miss++; console.log("MISSING", p); }
if (miss) process.exit(1);
const ids = new Set(rounds.map((r) => r.id)), st = fs.statSync(F), j = JSON.parse(fs.readFileSync(F, "utf8"));
j.iterations = (j.iterations || []).filter((x) => !ids.has(x.id)).concat(rounds);
fs.writeFileSync(F + ".cities.tmp", JSON.stringify(j, null, 1));
if (fs.statSync(F).mtimeMs !== st.mtimeMs) { fs.unlinkSync(F + ".cities.tmp"); console.log("lanes.json moved under me: run again"); process.exit(2); }
fs.renameSync(F + ".cities.tmp", F);
console.log("posted", rounds.map((r) => `${r.id} (${r.options.length})`).join(", "));
