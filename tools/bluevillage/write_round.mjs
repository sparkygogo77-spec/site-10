// 🔵 BLUEVILLAGE: posts its rounds into handovers/lanes.json.   node <this file>   (from the Pleo folder)
import fs from "node:fs";
const F = "handovers/lanes.json", R = "handovers/open/bluevillage/", LL = "C:/Users/Josh/Documents/LanternLive/creatures/", now = new Date().toISOString();
const K = "ABCDEFGHIJKLMNOPQRSTUVWXYZ", cap = (s) => s[0].toUpperCase() + s.slice(1);
const file = (dir, m) => ({ model: m, glb: `${LL}${dir}/${m}.glb`, card: `${LL}${dir}/${m}.card.json`, view: "model" });
const jobs = {
  farmer: ["a straw hat, a seed bag, a hoe", "work_till"], fisherman: ["a bucket hat with a fly, a creel, his rod on his back", "work_cast"], shepherd: ["a bobble cap, a fleece round the shoulders, shears", "work_shear"],
  fletcher: ["a pointed cap and feather, a quiver of blue arrows", "work_whittle"], librarian: ["glasses, a scholar's cap, a satchel of books", "work_read"], cartographer: ["an eyepiece, a map tube, a compass", "work_map"],
  cleric: ["a deep hood edged in light, a white stole, a hanging lamp", "work_pray"], armorer: ["goggles, steel shoulders, a leather apron", "work_hammer"], weaponsmith: ["an eye patch, a red headscarf, a great hammer", "work_hammer"],
  toolsmith: ["a flat cap with a lamp, a tool belt", "work_hammer"], butcher: ["a paper hat, a stained apron, a cleaver", "work_chop"], leatherworker: ["a wide leather hat, rolled hides on the back", "work_whittle"],
  mason: ["a hard hat, a dust scarf, stone blocks on the back", "work_hammer"], coachman: ["a three-cornered hat, a long coat with gold cuffs", "drive"],
};
const rounds = [
  { id: "bluevillage-1", title: "🔵 Your Blue Lantern villagers have jobs you can see: 13 trades and the coachman, all in the game.", question: "Which ones are right? Pick as many as you like; the rest get a new design.", picture: `${R}jobs_front.png`,
    options: Object.entries(jobs).map(([j, [why, clip]], i) => ({ key: K[i], label: `${K[i]} · ${cap(j)}`, clip, picture: `${R}job_${j}.png`, pictures: [`${R}job_${j}.png`, `${R}job_${j}_back.png`], why: `${cap(why)}.`, ...file("bluevillager", `bluevillager_${j}`) })) },
  { id: "bluevillage-1-anim", linked: "bluevillage-1", title: "🔵 The villagers' moves, judged apart from their clothes. Every job has them all.", question: "Which moves feel right? The rest get reworked.", picture: `${R}people.png`,
    options: [["idle_ring", "Admires its ring", "farmer"], ["walk", "Walk", "farmer"], ["run", "Run", "farmer"], ["talk", "Talk", "farmer"], ["trade", "Trade", "librarian"], ["wave", "Wave", "coachman"], ["cheer", "Cheer", "armorer"], ["work_hammer", "Hammering", "weaponsmith"],
      ["work_till", "Hoeing", "farmer"], ["work_read", "Reading", "librarian"], ["work_cast", "Fishing", "fisherman"], ["swim", "Swim", "farmer"], ["fall", "Fall", "farmer"], ["hurt", "Hurt", "farmer"], ["death", "Death", "farmer"], ["sleep", "Sleep", "farmer"]]
      .map(([clip, name, j], i) => ({ key: K[i], label: `${K[i]} · ${name}`, clip, picture: `${R}move_${clip}.png`, pictures: [`${R}move_${clip}.png`], why: `Shown on the ${j}.`, ...file("bluevillager", `bluevillager_${j}`) })) },
  { id: "bluevillage-carriage-1", title: "🔵 The Hope Carriage: a grey horse pulls it, a coachman drives it along roads from village to village, and you can ride or drive.", question: "Which of its moves feel right? The rest get reworked.", picture: `${R}carriage_road_side.png`,
    options: [["carriage_trot", "On the road", "carriage_road_side", "The wheels turn by the ground, the lamps and flag swing."], ["carriage_start", "Setting off", "carriage_stand", "The horse leans in, the body rocks back on its springs."], ["carriage_stop", "Pulling up", "carriage_road_hill", "The coachman hauls on the reins, the body dips ahead."],
      ["carriage_board", "Climbing in", "carriage_board", "The door opens and the carriage sinks on that side."], ["carriage_bell", "The bell", "carriage_stand", "Rung at every stop; jump rings it when you drive."]]
      .map(([clip, name, pic, why], i) => ({ key: K[i], label: `${K[i]} · ${name}`, clip, picture: `${R}${pic}.png`, pictures: [`${R}${pic}.png`], why, ...file("carriage", "hope_carriage") }))
      .concat([["trot", "The horse's trot"], ["canter", "The horse's canter"], ["graze", "The horse grazing"]].map(([clip, name], i) => ({ key: K[5 + i], label: `${K[5 + i]} · ${name}`, clip, picture: `${R}horse_${clip}.png`, pictures: [`${R}horse_${clip}.png`], why: "The lowest hoof is always on the ground.", ...file("carriage", "carriage_horse") }))) },
].map((r, i) => ({ lane: "bluevillage", n: i + 1, at: now, multi: true, ...r }));
let miss = 0;
for (const r of rounds) for (const o of r.options) {
  for (const p of [r.picture, ...o.pictures, o.glb, o.card]) if (!fs.existsSync(p)) { miss++; console.log("MISSING", p); }
  if (fs.existsSync(o.card) && !JSON.parse(fs.readFileSync(o.card, "utf8")).clips.some((c) => c.name === o.clip)) { miss++; console.log("NO CLIP", o.model, o.clip); }
}
if (miss) process.exit(1);
const j = JSON.parse(fs.readFileSync(F, "utf8")), ids = new Set(rounds.map((r) => r.id)); // read last, written straight after: other chats write this file too
j.iterations = (j.iterations || []).filter((x) => !ids.has(x.id)).concat(rounds);
fs.writeFileSync(F + ".bluevillage.tmp", JSON.stringify(j, null, 1));
fs.renameSync(F + ".bluevillage.tmp", F);
console.log("posted", rounds.map((r) => `${r.id} (${r.options.length})`).join(", "));
