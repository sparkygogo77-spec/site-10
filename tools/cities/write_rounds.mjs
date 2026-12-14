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
  { id: "cities-plan-1", title: "🏰 Three plans for a whole city. The game picks one for each city, and your world builds it by itself.", picture: P + "game_city_far.png",
    question: "How well does each city plan suit your world, from 1 to 10? More than 30 people live in each: they carry goods, sell, buy, light the lamps and sleep. My pick is the crossroads.",
    options: [
      { key: "A", label: "A · The crossroads", picture: P + "city_0-25.png", pictures: ["city_0-25.png","game_city_air.png","game_city_far.png","game_street_night.png"].map((p) => P + p), why: "The market stands where three roads meet, with the cathedral facing it and a canal down one side. The other pictures are from the game. My pick.", pick: true },
      { key: "B", label: "B · The river quay", picture: P + "city_1-25.png", pictures: ["city_1-25.png"].map((p) => P + p), why: "A wide canal runs through the middle, streets on both banks, the market on the quay. Here in its cold-country look: pale walls and spruce." },
      { key: "C", label: "C · The hill", picture: P + "city_2-25.png", pictures: ["city_2-25.png"].map((p) => P + p), why: "The cathedral stands on a terraced hill and broad steps come down from its door to the market." },
    ] },
  { id: "cities-market-1", title: "🏰 The market square, piece by piece: a hall and three kinds of stall.", picture: P + "game_stalls.png",
    question: "How well does each piece suit the market square, from 1 to 10? The heaps on a counter go down as things are sold and are cleared at dusk. My pick is the market hall.",
    options: [
      opt("A", "The market hall", "city_hall", ["hall-205.png","game_market.png"], "A great roof on timber legs, open all round, with a lit loft. Carts unload under it.", true),
      opt("B", "Cloth on poles", "city_stall_0", ["stall_0-205.png","game_stalls.png"], "One heavy cloth that sags to the front."),
      opt("C", "The let-down cart", "city_stall_1", ["stall_1-205.png"], "A cart with its side dropped for a counter."),
      opt("D", "The timber booth", "city_stall_2", ["stall_2-205.png"], "Half-timbered, with a shingled roof and a flap that shades the counter."),
    ] },
  { id: "cities-carriage-1", title: "🏰 Five new carriages, with no flags, emblems, stripes or gold. Each is a different vehicle with its own work.", picture: P + "game_carriages.png",
    question: "How well does each new carriage suit your roads, from 1 to 10? You called the last ones corny for their symbols and design. All five drive, stop and open their doors. My pick is the house on wheels.",
    options: [
      { ...opt("A", "The house on wheels", "carriage_cabin", ["carriage_cabin_side.png", "carriage_cabin_back.png"], "Somebody lives in it: leaning boards, a shingled roof, a crooked stovepipe and one lit window.", true), clip: "carriage_trot" },
      { ...opt("B", "Night mail", "carriage_mail", ["carriage_mail_side.png", "carriage_mail_back.png"], "A black body hung low, the mail locked in a boot behind and trunks strapped to the roof."), clip: "carriage_trot" },
      { ...opt("C", "Market wagon", "carriage_wagon", ["carriage_wagon_side.png", "carriage_wagon_back.png"], "Flared plank sides and a canvas that sags between five bent hoops, the back full of goods."), clip: "carriage_trot" },
      { ...opt("D", "Stone dray", "carriage_dray", ["carriage_dray_side.png", "carriage_dray_back.png"], "A timber bed with a hoist, hauling the blocks cities are built from."), clip: "carriage_trot" },
      { ...opt("E", "Two-deck coach", "carriage_omnibus", ["carriage_omnibus_side.png", "carriage_omnibus_back.png"], "Dry benches inside, and a stair up the back to a long bench on the roof."), clip: "carriage_trot" },
    ] },
  { id: "cities-wizard-1", title: "🏰 Three things only a great wizard does. Nothing in the game tells you he can until you see it.", picture: P + "game_whale_1.png",
    question: "How well does each wizard moment work for you, from 1 to 10? They happen by themselves in the game; these are pictures of them there. My pick is the whale.",
    options: [
      { key: "A", label: "A · The whale in the well", picture: P + "game_whale_0.png", pictures: ["game_whale_0.png","game_whale_1.png","game_whale_2.png"].map((p) => P + p), why: "Some mornings he pulls a whale of water out of the well. It swims once round over the roofs and falls as rain. My pick.", pick: true },
      { key: "B", label: "B · The broken house", picture: P + "game_broken.png", pictures: ["game_broken.png","game_mending.png","game_mended.png"].map((p) => P + p), why: "When part of the city is blown up he walks there, and the blocks get up off the ground and go back to where they were." },
      { key: "C", label: "C · The lamps at dusk", picture: P + "game_lamps_wave.png", pictures: ["game_lamps_wave.png","game_city_night.png"].map((p) => P + p), why: "He lifts a hand and light runs out along the ground, and every lamp it passes takes fire. Elsewhere a lamplighter walks round." },
    ] },
].map((r, i) => ({ lane: "cities", n: i + 1, at, multi: true, ...r }));
let miss = 0;
for (const r of rounds) for (const o of r.options) for (const p of [r.picture, ...o.pictures, o.glb, o.card]) if (p && !fs.existsSync(p)) { miss++; console.log("MISSING", p); }
if (miss) process.exit(1);
const st = fs.statSync(F), j = JSON.parse(fs.readFileSync(F, "utf8")), old = new Set((j.iterations || []).map((r) => r.id));
rounds.splice(0, rounds.length, ...rounds.filter((r) => !old.has(r.id))); // a posted round may hold his scores: never touched again
const ids = new Set(rounds.map((r) => r.id));
j.iterations = (j.iterations || []).filter((x) => !ids.has(x.id)).concat(rounds);
fs.writeFileSync(F + ".cities.tmp", JSON.stringify(j, null, 1));
if (fs.statSync(F).mtimeMs !== st.mtimeMs) { fs.unlinkSync(F + ".cities.tmp"); console.log("lanes.json moved under me: run again"); process.exit(2); }
fs.renameSync(F + ".cities.tmp", F);
console.log("posted", rounds.map((r) => `${r.id} (${r.options.length})`).join(", "));
