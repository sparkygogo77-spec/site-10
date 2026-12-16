// GUNLAB: writes gun_looks.json (camos, every version of each gun) and reticles.json (shared with the Builder).
const fs = require("fs");
const root = process.argv[2];
const A = root + "/src/main/resources/assets/lanternring/";
const packed = JSON.parse(fs.readFileSync(root + "/tools/gun_versions_packed.json", "utf8"));
const base = { pistol_1911: "gun_m1911", deagle: "gun_deagle", five_seven: "gun_fiveseven", five_seven_kit: "gun_fiveseven_kit", an94: "gun_an94", awm: "gun_awm", awm_long: "gun_awm_long", awm_kit: "gun_awm_kit", magnum: "gun_magnum" };
const versions = {};
for (const [gun, model] of Object.entries(base)) versions[gun] = { earliest: 0, list: [{ model, name: "As it shipped in the game", when: "" }] };
const when = (from) => (from.includes("gundepth_") ? "11 Dec, 🔫 GUNDEPTH" : "14 Dec, 🛠 GUNREFINE");
for (const v of packed) versions[v.gun].list.push({ model: v.model, name: v.name, when: when(v.from), from: v.from });
versions.magnum.list.push({ model: "gun_magnum_snub", name: "Snub stainless, rubber grips", when: "16 Dec, 🧪 GUNLAB" });
versions.magnum.list[0].name = "Six-inch blued, walnut grips";
versions.magnum.list[0].when = "16 Dec, 🧪 GUNLAB";
// The silver 1911s were made before the refine rounds: oldest first after the one in the game.
versions.pistol_1911.list.sort((a, b) => (a.when === "" ? -1 : b.when === "" ? 1 : a.when.localeCompare(b.when)));

const camos = [
	{ id: "", name: "As it came", kind: "none" },
	{ id: "woodland", name: "Woodland blocks", kind: "blocks", colors: ["#3b4a2a", "#5d6b3a", "#2a2420", "#7a6a48"], cell: 10 },
	{ id: "desert", name: "Desert blocks", kind: "blocks", colors: ["#b59a6a", "#8f7650", "#d2bf92", "#6d5a3e"], cell: 12 },
	{ id: "digital", name: "Digital", kind: "pixels", colors: ["#4b5563", "#6b7280", "#374151", "#9ca3af"], cell: 3 },
	{ id: "arctic", name: "Arctic digital", kind: "pixels", colors: ["#e5e7eb", "#cbd5e1", "#94a3b8", "#f8fafc"], cell: 3 },
	{ id: "tiger", name: "Tiger stripes", kind: "stripes", colors: ["#2f3a22", "#151812", "#56613a"], cell: 7 },
	{ id: "fde", name: "Flat dark earth", kind: "solid", colors: ["#9b8462"] },
	{ id: "od", name: "Olive drab", kind: "solid", colors: ["#5a6142"] },
	{ id: "cobalt", name: "Cobalt", kind: "solid", colors: ["#2b4f8f"] },
	{ id: "crimson", name: "Crimson", kind: "solid", colors: ["#7f1d1d"] },
	{ id: "gold", name: "Gold", kind: "metal", colors: ["#d4a83a", "#8a6a1c"] },
	{ id: "chrome", name: "Chrome", kind: "metal", colors: ["#e6e9ee", "#7d8590"] },
	{ id: "lantern", name: "Lantern green", kind: "veins", colors: ["#0b1a10", "#2bff6a"], cell: 9 },
	{ id: "dragon", name: "Dragon scale", kind: "scales", colors: ["#3a0d0d", "#a11d1d", "#120707"], cell: 6 },
	{ id: "carbon", name: "Carbon weave", kind: "weave", colors: ["#1a1b1e", "#2c2e33"], cell: 2 },
];
const looks = {
	about: "🧪 GUNLAB: what the B lab can change on a gun's look. camos: painted on at runtime over the gun's dark metal and plastic (wood, brass, glass and lit parts keep their colour); kind blocks, pixels, stripes, solid, metal, veins, scales or weave, cell its size in texture pixels. versions: every model a gun can be drawn as, oldest first; set earliest to hide the ones before it. Barrels are parts (gun_parts.json slot barrel).",
	camos,
	versions,
};
fs.writeFileSync(A + "gun_looks.json", JSON.stringify(looks, null, 1) + "\n");

// Reticles: drawn the same way in the game (Reticle.java) and the Builder. Units are reticle pixels at size 1, y down, (0,0) the
// middle. dot r; ring r (segments: dashes, 0 whole); line from-to (gap: true moves it out from the middle by the gap); box x y w h.
const L = (x1, y1, x2, y2, gap = true) => ({ type: "line", from: [x1, y1], to: [x2, y2], gap });
const cross = [L(-9, 0, -3, 0), L(3, 0, 9, 0), L(0, -9, 0, -3), L(0, 3, 0, 9)];
const reticles = {
	about: "🧪 GUNLAB: reticle designs, shared by the game and the Builder (SANDGUN reads this file). Units: reticle pixels at size 1, y down, (0,0) the middle. Elements: dot {r}; ring {r, segments (0 whole)}; line {from, to, gap (true: pushed out from the middle by the gap setting and by the gun's spread when dynamic)}; box {x, y, w, h}. Settings each player can change: design, colour, opacity, size, thickness, gap, glow, outline, dynamic, hide down the sights, on without a gun.",
	defaults: { design: "ticks", color: "#ffffff", opacity: 0.9, size: 1, thickness: 1, gap: 2, glow: 0, outline: true, dynamic: true, hide_aiming: true, without_gun: false },
	designs: [
		{ id: "ticks", name: "Spread ticks", elements: cross },
		{ id: "dot", name: "Dot", elements: [{ type: "dot", r: 1 }] },
		{ id: "cross_dot", name: "Cross and dot", elements: [...cross, { type: "dot", r: 0.5 }] },
		{ id: "plus", name: "Small plus", elements: [L(-4, 0, 4, 0, false), L(0, -4, 0, 4, false)] },
		{ id: "t", name: "T", elements: [L(-9, 0, -3, 0), L(3, 0, 9, 0), L(0, 3, 0, 9)] },
		{ id: "x", name: "X", elements: [L(-7, -7, -2, -2), L(2, -2, 7, -7), L(-7, 7, -2, 2), L(2, 2, 7, 7)] },
		{ id: "ring", name: "Ring", elements: [{ type: "ring", r: 6, segments: 0 }] },
		{ id: "ring_dot", name: "Ring and dot", elements: [{ type: "ring", r: 6, segments: 0 }, { type: "dot", r: 0.5 }] },
		{ id: "dashed", name: "Dashed ring", elements: [{ type: "ring", r: 8, segments: 8 }, { type: "dot", r: 0.5 }] },
		{ id: "chevron", name: "Chevron", elements: [L(-5, 4, 0, -1, false), L(0, -1, 5, 4, false)] },
		{ id: "chevron_dot", name: "Chevron and dot", elements: [L(-5, 5, 0, 0, false), L(0, 0, 5, 5, false), { type: "dot", r: 0.5 }] },
		{ id: "mil_dot", name: "Mil-dot", elements: [L(-14, 0, 14, 0, false), L(0, -14, 0, 14, false), ...[-12, -8, -4, 4, 8, 12].flatMap((d) => [{ type: "dot", r: 0.8, at: [d, 0] }, { type: "dot", r: 0.8, at: [0, d] }])] },
		{ id: "holo", name: "Holo", elements: [{ type: "ring", r: 11, segments: 0 }, { type: "dot", r: 1 }, L(-11, 0, -8, 0, false), L(8, 0, 11, 0, false), L(0, -11, 0, -8, false), L(0, 8, 0, 11, false)] },
		{ id: "brackets", name: "Brackets", elements: [L(-8, -5, -8, 5), L(-8, -5, -5, -5), L(-8, 5, -5, 5), L(8, -5, 8, 5), L(8, -5, 5, -5), L(8, 5, 5, 5)] },
		{ id: "diamond", name: "Diamond", elements: [L(0, -6, 6, 0, false), L(6, 0, 0, 6, false), L(0, 6, -6, 0, false), L(-6, 0, 0, -6, false)] },
		{ id: "triangle", name: "Triangle", elements: [L(0, -5, 5, 4, false), L(5, 4, -5, 4, false), L(-5, 4, 0, -5, false)] },
		{ id: "lantern", name: "Lantern", elements: [{ type: "ring", r: 7, segments: 0 }, { type: "box", x: -4, y: -1, w: 8, h: 2 }, { type: "box", x: -4, y: -4, w: 8, h: 1 }, { type: "box", x: -4, y: 3, w: 8, h: 1 }] },
		{ id: "circle_cross", name: "Circle cross", elements: [{ type: "ring", r: 9, segments: 0 }, L(-12, 0, -4, 0), L(4, 0, 12, 0), L(0, -12, 0, -4), L(0, 4, 0, 12)] },
	],
	colors: ["#ffffff", "#2bff6a", "#ff3a22", "#22d3ee", "#facc15", "#f472b6", "#a78bfa", "#000000"],
};
fs.writeFileSync(A + "reticles.json", JSON.stringify(reticles, null, 1) + "\n");
console.log(Object.entries(versions).map(([g, v]) => g + ":" + v.list.length).join(" "), reticles.designs.length, "reticles", camos.length, "camos");
