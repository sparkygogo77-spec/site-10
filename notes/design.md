# Lantern Ring: design choices and philosophy since 2026-10-20

One place for the mod's design direction. J's words are quoted as he typed them, with dates. Collected 2026-11-28 from
the review notes, the ratings, the retired chat notes and the `lantern-ring-design` skill on
`claude/lantern-redesign-pass2` (last design commit 2026-11-10, pass 953).

The running log of J's in-chat decisions stays in `docs/blender/review/DECISIONS.md`, and site ratings stay in
`RATINGS.md`. Part 2 below holds only what those two files don't already carry. Part 1 is the philosophy that came out
of this period; the quotes behind it are mostly in DECISIONS.md already.

## Part 1: philosophy (what the period taught)

**Creatures and bosses**
- **Mob-sized and animated, not giant statues.** "proper animations on a much smaller mob than these models": a 5-block
  polar bear, an enderman about 7 blocks, sharks from 6 to 22 blocks.
- **"The animations are too simple" means chain and travel.** Combos of 3-4 moves over about 5 seconds, attacks that
  move (charge, lunge, pounce, drive-by), the head tracking the player, weight shifts and thuds. A single move from a
  standing spot is no longer enough.
- **Bosses move while they attack:** "more extending or movement attacks from the spider to make it not just
  stationary".
- **Attacks build up and finish.** The target moves, the predator sinks lower as it closes, latches on, and the kill
  depends on the prey (v2.0122/v2.0123).
- **One perfected move beats many rough ones:** "perfect that for me and give others of equal depth and logic".
- **Real anatomy, not blobs.** Model what the camera sees at a finer grid than the body: the bear's paw at 1/16 block
  (black pads, white back), each claw its own mesh on its own joint, teeth at 1/32. No red block mouths ("red jello"):
  a dark throat, pink gums, black lips, big ivory teeth.
- **Physics stays honest.** Falls are fast with smooth landings; floaty, flying pounces only suit a Fear-ring construct
  spider. Legs slink out ahead to grab the next surface. A spider can't hit you when its eyes can't see you.
- **Research the real animal first** (spider gait 4-2-3-1, about 70% of feet down, a small bob and roll), and size
  spaces to the creature (a 36-block spider needs 30-wide tunnels).

**Places and worldgen**
- **Grow out of vanilla generation, with no tell above:** "perfect utilization of existing generations"; entrances are
  "as common as a certain rivine is mountain is" and random, never a sign that marks a Warren.
- **Common enough to meet.** "Easier to find" (on PR #364): you should run into an entrance in a normal mine.
- **A first build of a place is the whole walk, not a stub:** "Is that all that it adds?" led to the full lair behind
  the entrance.
- **Natural before modern.** The modern shaft was "too modern this looks ridiculous"; ravine shafts should look more
  natural and be bigger.
- **Show the place itself,** at eye height and real-looking: no calm/danger picture pairs, no cutaway islands.
- **Webs only on walls and only in danger,** never across a walkway; the boss's eyes are the brightest thing in the dark.

**Constructs (from pass 951 on)**
- **Constructs form from random points that connect,** not bottom-up builds, at real-world scale where there is one
  (the Titanic at 1 block = 1 metre).
- **His textures are originals.** Use them untouched or draw something new; never "polished" copies.
- **Mix and match in the file.** Anything with options gets sliders in Scene > Custom Properties, so he can "mix match
  compare contrast" and pick each portion; each kept portion gets 3 variations next round.
- **Files and cameras carry the pass number and the option's name.**

**How J reviews**
- He rates big passes on the site and small rounds in chat. A site rating wins over a chat ★ pick.
- Stills go in the chat right above a rating question, not only on a page ("I dont see where this is").

## Part 2: J's words not yet in DECISIONS.md

### 2026-10-20: Dread Warren round 8, site ratings (pass v2.0115)
- W1a8a textured mine: **KEEP**. W1a9a dungeon cracked into ours: **KEEP**. W1a9b dripstone cave: **KEEP**.
- W1a8b textured ravine: **IMPROVE**, "more natural looking, bigger shafts spawns will have to occur".
- W1a8c modern shaft: **IMPROVE**, "too modern this looks ridiculous". So the modern themed shaft (which would need new
  blocks) is not wanted as drawn; the natural one is what got built.

### 2026-10-20: Warren mineshaft entrance and lair, in the game (PRs #364, #365)
- On the first build, which ended in an empty first cave: "Is that all that it adds?", then "new iterations and lair
  cave built and textured and designed more within". The lair was built behind every entrance; new Blender takes of
  the lair's inside are still unassigned.
- On PR #364: "Easier to find". The entrance numbers became: a Warren in 70% of 512-block regions, entrances up to
  150 blocks from the site, on 60% of mineshaft dead ends (at most 3 per mine), never in the deep dark. In jar
  2.1.1954+26.3.

### 2026-10-20: polar bear swipe (forwarded from the spider chat)
- "I need to see the black parts of the paw and it needs to be up and tilted far out ward from downward about over 200
  degrees and swiping and brining it back over downward". With two marked-up pictures: the paw raised high with its
  black pads and claws turned to the viewer, the wrist rolled outward past 200 degrees, then swept over and down onto
  the player. This reworks v2.0122 BA1, and is still to do.

### 2026-10-20: creatures round 3 chat
- "Retire, new chat": the creatures chat retired after v2.0123. Next for a new creatures chat: 3 iterations of BK1
  (the bear grabs you, lifts its head back to normal height with you in its jaws, keeps moving at varying speeds with a
  head bob, and crushes with its jaws), 3 new seal kills (BK2), a finer muzzle (BP2), then Lantern endermen combos.
- Unrated: SK10 thresher tail slap (v2.0117), v2.0119 BC1-3 beyond the shared note, v2.0122 BA1/BA3/BP1.

### 2026-11-09: Titanic construct, the full ask (pass 951)
- "a titanic construct to replace our current one, as big as it can be, it should have random generation patterns
  instead of bottom up, it should start from random points and circles all over and connect that way, always random
  or maybe just a few repeating random patterns, give me sizes and how accurate we can make it". DECISIONS.md has the
  size and forming lines; still open: which forming pattern (F1 seeds, F2 circles, F3 web, F4 mix), and whether it is
  always random or a few repeating patterns.

### 2026-11-09: missile kit, the full ask (pass 953)
- "I want a missile set built that will rain in from above and some explosion animations modeled for me", and "so i
  can mix match compare contrast and decide which pieces look how and which to refine and build another 3 variations
  of given my choices". Pass 953: 5 noses, 4 bodies, 5 fin sets, 4 engines, 4 trails and 5 explosions, a 14-missile
  barrage, one slider per portion. Waiting on his picks.

## Part 3: open design questions (waiting on J)

| Area | Question |
|---|---|
| Titanic (951/952) | Forming pattern; always random or repeating; which detail take (D2 and D3 both in play); hull plating HP1-HP3 |
| Missiles (953) | Which option of each portion to keep |
| Warren lair | New Blender iterations of the inside (no chat assigned yet) |
| Creatures | BK1/BK2/BP2 iterations, the 200-degree swipe, Lantern endermen combos |
| Spiders | v2.0124 drops and leaps (L1a-c, J1-J4, M3b) unrated; spider and lair game build still "Not yet" |
| Rings, lanterns | v2.0104 worn rings and v2.0105 fresh lanterns unrated |
