// Writes the 15 zombies scenario tests (handovers/open/zombiemod/words.md) into the mod's livetests folder.
import fs from "node:fs";
import path from "node:path";
const out = process.argv[2];
const floor = (x1, z1, x0 = 0, z0 = 0) => ({ from: [x0, 40, z0], to: [x1, 40, z1], block: "minecraft:stone" });
const cam = (at, look) => ({ at, look });
const T = {};
const lane = "zombiemod";

T.zm_round1 = { title: "Zombies: solo round 1 sends 6, 2 s apart, never more than 24 up", ticks: 260,
  scene: [floor(23, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawner", target: [22.5, 41, 3.5] }, { at: 1, do: "round_start", round: 1, players: 1, seed: 1 }],
  checks: [
    { at: "end", what: "round_is", value: 1, why: "still round 1" },
    { at: "end", what: "zombies_total", value: 6, why: "round 1 solo sends 6" },
    { at: "end", what: "spawned_is", value: 6, why: "all 6 came in" },
    { at: "end", what: "alive_at_most", value: 24, why: "never more than 24 up at once" },
    { at: "end", what: "spawn_gap_at_least", value: 1.95, why: "2 s between spawns (one tick either way)" }],
  camera: cam([-4, 47, -4], [12, 41, 4]) };

T.zm_next_round = { title: "Zombies: kill every zombie, a 10 s pause, then round 2 with 8", ticks: 460,
  scene: [floor(23, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawner", target: [22.5, 41, 3.5] }, { at: 1, do: "round_start", round: 1, players: 1, seed: 2 },
    { at: 245, do: "kill_all" }],
  checks: [
    { at: 244, what: "spawned_is", value: 6, why: "all 6 of round 1 are in" },
    { at: 435, what: "round_is", value: 1, why: "the pause still runs 9.5 s after the last kill" },
    { at: 455, what: "round_is", value: 2, why: "round 2 has started after 10 s" },
    { at: 455, what: "zombies_total", value: 8, why: "round 2 sends 8" }],
  camera: cam([-4, 47, -4], [12, 41, 4]) };

T.zm_speed_mix_r1 = { title: "Zombies: round 1 is all walkers, each its own speed", ticks: 80,
  scene: [floor(23, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "roll", round: 1, n: 200, seed: 11 },
    { at: 1, do: "spawn_zombie", mob: "a", target: [21.5, 41, 2.5], tier: "walk", speed: 1.6 },
    { at: 1, do: "spawn_zombie", mob: "b", target: [21.5, 41, 4.5], round: 1 }],
  checks: [
    { at: "end", what: "tier_share", tier: "walk", min: 1, max: 1, why: "every round 1 zombie walks" },
    { at: "end", what: "speeds_in_band", why: "every speed inside its tier's band" },
    { at: "end", what: "speeds_differ", value: 20, why: "no two of the first 20 share a speed" },
    { at: 75, what: "speed_between", mob: "a", min: 1.5, max: 1.7, why: "a walker set to 1.6 walks 1.6 blocks a second" },
    { at: 75, what: "speed_between", mob: "b", min: 0.85, max: 1.84, why: "a rolled round 1 zombie walks or shambles" }],
  camera: cam([-4, 46, -3], [12, 41, 4]) };

T.zm_speed_mix_r15 = { title: "Zombies: round 15 is about a third runners, two thirds sprinters", ticks: 70,
  scene: [floor(23, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "roll", round: 15, n: 200, seed: 15 },
    { at: 1, do: "spawn_zombie", mob: "s", target: [22.5, 41, 3.5], tier: "sprint", speed: 5.0 }],
  checks: [
    { at: "end", what: "tier_share", tier: "run", min: 0.25, max: 0.37, why: "runners 25 to 37 %" },
    { at: "end", what: "tier_share", tier: "sprint", min: 0.63, max: 0.75, why: "sprinters 63 to 75 %" },
    { at: "end", what: "tier_share", tier: "walk", min: 0, max: 0, why: "no walkers left by round 15" },
    { at: "end", what: "speeds_in_band", why: "every speed inside its tier's band" },
    { at: 50, what: "speed_between", mob: "s", min: 4.7, max: 5.3, why: "a sprinter set to 5 runs 5 blocks a second" }],
  camera: cam([-4, 46, -3], [12, 41, 4]) };

T.zm_sprinter_first = { title: "Zombies: from 20 blocks out a sprinter gets to you more than twice as soon as a walker", ticks: 280,
  scene: [floor(23, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "walker", target: [21.5, 41, 2.5], tier: "walk", speed: 1.84 },
    { at: 1, do: "spawn_zombie", mob: "sprinter", target: [21.5, 41, 4.5], tier: "sprint", speed: 4.25 }],
  checks: [
    { at: "end", what: "arrives_sooner", mob: "sprinter", other: "walker", value: 2, why: "the slowest sprinter beats the fastest walker by over 2×" }],
  camera: cam([-4, 46, -3], [12, 41, 4]) };

T.zm_falloff = { title: "Zombies: the 1911 hits for 40 close, about 33 at 20 blocks, 25 far; head ×2", ticks: 32,
  scene: [floor(43, 8)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [
    { at: 1, do: "spawn_zombie", mob: "near", target: [11.5, 41, 1.5], round: 20, tier: "walk", speed: 1.6, idle: 1 },
    { at: 1, do: "spawn_zombie", mob: "mid", target: [21.5, 41, 3.5], round: 20, tier: "walk", speed: 1.6, idle: 1 },
    { at: 1, do: "spawn_zombie", mob: "far", target: [41.5, 41, 5.5], round: 20, tier: "walk", speed: 1.6, idle: 1 },
    { at: 1, do: "spawn_zombie", mob: "head", target: [41.5, 41, 7.5], round: 20, tier: "walk", speed: 1.6, idle: 1 },
    { at: 25, do: "fire_at", mob: "near", part: "body" }, { at: 26, do: "fire_at", mob: "mid", part: "body" },
    { at: 27, do: "fire_at", mob: "far", part: "body" }, { at: 28, do: "fire_at", mob: "head", part: "head" }],
  checks: [
    { at: 25, what: "damage_was", mob: "near", value: 40, why: "full 40 inside 12 blocks" },
    { at: 26, what: "damage_was", mob: "mid", value: 33.3, tol: 0.3, why: "about 33 at 20 blocks" },
    { at: 27, what: "damage_was", mob: "far", value: 25, why: "25 from 30 blocks on" },
    { at: 28, what: "damage_was", mob: "head", value: 50, why: "a head shot far out is 25 × 2" }],
  camera: cam([-3, 45, -4], [20, 41, 4]) };

T.zm_shots_r5 = { title: "Zombies: a round 5 zombie 40 blocks out takes 22 body shots", ticks: 50,
  scene: [floor(43, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "z", target: [41.5, 41, 3.5], round: 5, tier: "walk", speed: 1.6, idle: 1 },
    { from: 25, to: 45, do: "fire_at", mob: "z", part: "body" }, { at: 47, do: "fire_at", mob: "z", part: "body" }],
  checks: [
    { at: 45, what: "damage_was", mob: "z", value: 25, why: "25 a shot that far out" },
    { at: 46, what: "mob_dead", mob: "z", not: 1, why: "alive after 21 shots" },
    { at: 48, what: "mob_dead", mob: "z", why: "dead on the 22nd" }],
  camera: cam([-3, 45, -4], [20, 41, 4]) };

T.zm_heard = { title: "Zombies: a shot turns a zombie 40 blocks out, not one 60 out", ticks: 40,
  scene: [floor(63, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, pitch: -30, mode: "creative", hold: "lanternring:pistol_1911" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "near", target: [41.5, 41, 2.5], tier: "walk", speed: 1.6, idle: 1, yaw: -90 },
    { at: 1, do: "spawn_zombie", mob: "far", target: [61.5, 41, 4.5], tier: "walk", speed: 1.6, idle: 1, yaw: -90 },
    { at: 25, do: "fire", n: 1 }],
  checks: [
    { at: 24, what: "faced_toward", mob: "near", not: 1, why: "faces away before the shot" },
    { at: 35, what: "faced_toward", mob: "near", why: "the one at 40 turns to the shot within 10 ticks" },
    { at: 35, what: "faced_toward", mob: "far", not: 1, why: "the one at 60 never heard it" }],
  camera: cam([-3, 46, -6], [30, 41, 4]) };

T.zm_barricade = { title: "Zombies: a zombie tears 6 boards off one at a time and climbs in; a board put back gives 10", ticks: 300,
  scene: [floor(15, 7), { from: [6, 41, 0], to: [6, 43, 7], block: "minecraft:stone_bricks" },
    { from: [6, 41, 3], to: [6, 41, 3], block: "lanternring:zm_window" }, { from: [6, 42, 3], to: [6, 42, 3], block: "minecraft:air" }],
  standin: { at: [2.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "z", target: [10.5, 41, 3.5], tier: "walk", speed: 1.6 },
    { at: 110, do: "repair", target: [6, 41, 3] }],
  checks: [
    { at: 40, what: "boards_left", target: [6, 41, 3], min: 6, max: 6, why: "all 6 boards before it gets there" },
    { at: 110, what: "points_is", value: 510, why: "+10 for the board put back" },
    { at: "end", what: "tear_gaps_at_least", target: [6, 41, 3], value: 1.15, why: "boards come off one at a time, 1.2 s apart" },
    { at: "end", what: "boards_left", target: [6, 41, 3], min: 0, max: 0, why: "every board torn off" },
    { at: "end", what: "climbed_in", mob: "z", target: [6, 41, 3], why: "it climbed in after the last board" }],
  camera: cam([0, 46, -3], [7, 41, 4]) };

T.zm_points = { title: "Zombies: +10 a hit, +50 a body kill, +100 a head kill; a buy without enough is refused", ticks: 40,
  scene: [floor(11, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "a", target: [6.5, 41, 2.5], round: 1, tier: "walk", speed: 1.6, idle: 1 },
    { at: 1, do: "spawn_zombie", mob: "b", target: [6.5, 41, 5.5], round: 1, tier: "walk", speed: 1.6, idle: 1 },
    { at: 25, do: "fire_at", mob: "a", part: "body" }, { at: 26, do: "fire_at", mob: "a", part: "body", n: 3 },
    { at: 28, do: "fire_at", mob: "b", part: "head", n: 2 }, { at: 30, do: "buy", cost: 2000 }],
  checks: [
    { at: 1, what: "points_is", value: 500, why: "500 to start" },
    { at: 25, what: "points_is", value: 510, why: "+10 for a hit" },
    { at: 26, what: "points_is", value: 580, why: "two more hits, then +50 for the body kill" },
    { at: 26, what: "mob_dead", mob: "a", why: "four body shots kill a round 1 zombie" },
    { at: 28, what: "points_is", value: 690, why: "+10 for a head hit, then +100 for the head kill" },
    { at: 30, what: "points_is", value: 690, why: "a 2000 buy with 690 is refused and takes nothing" }],
  camera: cam([-3, 45, -3], [6, 41, 4]) };

T.zm_down = { title: "Zombies: one swipe heals back after 3 s; two swipes put you down", ticks: 170,
  scene: [floor(9, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "survival" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "a", target: [2.9, 41, 3.5], tier: "walk", speed: 1.6 },
    { at: 25, do: "kill", mob: "a" },
    { at: 112, do: "spawn_zombie", mob: "b", target: [2.9, 41, 3.5], tier: "walk", speed: 1.6 }],
  checks: [
    { at: 26, what: "player_hp", min: 50, max: 50, why: "one swipe takes 50" },
    { at: 26, what: "player_down", not: 1, why: "one swipe does not put you down" },
    { at: 80, what: "player_hp", min: 50, max: 99.9, why: "no full health back before 3 s unhit" },
    { at: 110, what: "player_hp", min: 100, max: 100, why: "full health back after 3 s unhit" },
    { at: "end", what: "player_down", why: "two swipes in a row put you down" }],
  camera: cam([-3, 45, -3], [3, 41, 4]) };

T.zm_reload_empty = { title: "Zombies: 8 shots lock the slide; a reload plays its clips in order and leaves 8 / 24", ticks: 90,
  scene: [floor(7, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, pitch: -20, mode: "creative", hold: "lanternring:pistol_1911" },
  steps: [{ from: 5, to: 40, do: "fire", n: 8 }, { at: 45, do: "reload" }],
  checks: [
    { at: 41, what: "ammo", mag: 0, reserve: 32, why: "8 shots empty the magazine" },
    { at: 41, what: "slide_locked", why: "the slide locks back on the 8th" },
    { at: "end", what: "ammo", mag: 8, reserve: 24, why: "a reload leaves 8 in and 24 spare" },
    { at: "end", what: "clip_order", clips: ["mag_release", "mag_out", "mag_in", "slide_release"], why: "release, out, in, slide forward" },
    { at: "end", what: "slide_locked", not: 1, why: "the slide went forward" }],
  camera: cam([-2, 44, 0], [2, 42, 4]) };

T.zm_legs_off = { title: "Zombies: shoot both legs off and it crawls at crawl speed, still swiping", ticks: 130,
  scene: [floor(9, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "survival" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "z", target: [5.5, 41, 3.5], round: 1, tier: "walk", speed: 1.6, idle: 1 },
    { at: 25, do: "fire_at", mob: "z", part: "leg_l" }, { at: 26, do: "fire_at", mob: "z", part: "leg_r" }],
  checks: [
    { at: 26, what: "tier_is", mob: "z", tier: "crawl", why: "both legs gone: it crawls" },
    { at: 26, what: "mob_dead", mob: "z", not: 1, why: "still alive on 70 health" },
    { at: 60, what: "speed_between", mob: "z", min: 0.5, max: 0.7, why: "at the crawl speed (0.6 ± 15 %)" },
    { at: "end", what: "player_hp", min: 0, max: 50, why: "it still swipes" }],
  camera: cam([-3, 45, -3], [4, 41, 4]) };

T.zm_crowd = { title: "Zombies: 24 zombies down a 3-wide corridor never float or overlap", ticks: 200,
  scene: [floor(27, 4), { from: [0, 41, 0], to: [27, 42, 0], block: "minecraft:stone_bricks" }, { from: [0, 41, 4], to: [27, 42, 4], block: "minecraft:stone_bricks" }],
  standin: { at: [1.5, 41, 2.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "spawn_zombie", mob: "z", n: 24, cols: 3, target: [10.5, 41, 1.5], tier: "run", speed: 3.2 }],
  checks: [
    { at: "end", what: "never_float", value: 0.05, why: "none hangs in the air" },
    { at: "end", what: "never_inside", value: 0.1, why: "none inside a block or another zombie" },
    { at: "end", what: "alive_at_most", value: 24, why: "all 24 in" }],
  camera: cam([-3, 47, 2], [14, 41, 2]) };

T.zm_drops = { title: "Zombies: passing the points bar 6 times gives 4 power-ups that round, not more", ticks: 30,
  scene: [floor(11, 7)], standin: { at: [1.5, 41, 3.5], yaw: -90, mode: "creative" },
  steps: [{ at: 1, do: "round_start", round: 20, players: 1, seed: 3 },
    { at: 1, do: "spawn_zombie", mob: "z", n: 24, cols: 6, target: [5.5, 41, 1.5], tier: "walk", speed: 1.6, idle: 1 },
    { at: 25, do: "kill_all", points: 1000 }],
  checks: [
    { at: 26, what: "drops_is", value: 4, why: "4 power-ups that round, the most there can be" }],
  camera: cam([-3, 45, -3], [6, 41, 4]) };

fs.mkdirSync(out, { recursive: true });
for (const [name, t] of Object.entries(T)) {
  fs.writeFileSync(path.join(out, name + ".json"), JSON.stringify({ title: t.title, lane, ...t, title: t.title }, null, 1) + "\n");
}
console.log(Object.keys(T).length, "tests written to", out);
