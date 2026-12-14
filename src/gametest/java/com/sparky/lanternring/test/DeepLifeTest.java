package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.sea.DeepWater;
import com.sparky.lanternring.sea.DiveLight;
import com.sparky.lanternring.sea.SeaCreature;
import com.sparky.lanternring.sea.SeaKind;
import com.sparky.lanternring.sea.SeaMobs;
import com.sparky.lanternring.sea.SleeperAltar;
import com.sparky.lanternring.worldgen.WorldBlocks;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🐋 Deep life in the real game: dives to each depth of a new world and counts who turned up by themselves, photographs each
 * animal and each find, then lets the animals at a real player and checks what they do. -Ddeeplife.part=life,kinds,finds,acts picks parts.
 */
public class DeepLifeTest implements FabricClientGameTest {
	private static final String[] ZONES = {"sunlit_reef", "kelp_cathedral", "twilight_sea", "glowing_garden", "abyssal_plain", "ship_graveyard", "vent_trench", "ember_floor"};
	private static final int[] AT_Y = {50, 50, 24, 20, -6, -6, -38, -38};

	private TestSingleplayerContext world;
	private ClientGameTestContext ctx;
	private final List<String> log = new ArrayList<>(), bad = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		String parts = "";
		try {   // which parts to run: one line in build/run/clientGameTest/deeplife.txt, everything when it is not there
			Path f = FabricLoader.getInstance().getGameDir().resolve("deeplife.txt");
			if (Files.exists(f)) parts = Files.readString(f).trim();
		} catch (java.io.IOException e) {
			throw new RuntimeException(e);
		}
		String run = parts.isEmpty() ? "life,kinds,finds,acts" : parts;
		try (TestSingleplayerContext w = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world = w;
			for (String c : new String[] {"gamerule advance_time false", "gamerule advance_weather false", "weather clear", "time set 5000", "difficulty normal", "gamemode creative @a"}) cmd(c);
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(10);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			if (run.contains("life")) life();
			if (run.contains("kinds")) kinds(run);
			if (run.contains("finds")) finds();
			if (run.contains("acts")) acts();
			if (run.contains("ground")) ground();
		}
		try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(FabricLoader.getInstance().getGameDir().resolve("deeplife.log")))) {
			log.forEach(out::println);
			bad.forEach(b -> out.println("BAD " + b));
		} catch (java.io.IOException e) {
			throw new RuntimeException(e);
		}
		if (!bad.isEmpty()) throw new AssertionError("deep life: " + bad);
	}

	private void cmd(String c) {
		world.getServer().runCommand(c);
	}

	private <T> T server(Function<ServerLevel, T> f) {
		return world.getServer().computeOnServer(s -> f.apply(s.overworld()));
	}

	private static ServerPlayer player(ServerLevel level) {
		return level.players().getFirst();
	}

	private void check(boolean ok, String what) {
		log.add((ok ? "ok  " : "NO  ") + what);
		if (!ok) bad.add(what);
	}

	/** Puts the diver somewhere, hanging still, and waits for the land. */
	private void dive(Vec3 at, float yaw, float pitch, int wait) {
		server(l -> {
			ServerPlayer p = player(l);
			p.getAbilities().flying = p.getAbilities().mayfly;
			p.onUpdateAbilities();
			return 0;
		});
		cmd(String.format(java.util.Locale.ROOT, "tp @p %.2f %.2f %.2f %.1f %.1f", at.x, at.y, at.z, yaw, pitch));
		ctx.waitTicks(10);
		world.getConnection().waitForChunksRender(false, 2400);
		ctx.waitTicks(wait);
	}

	private Vec3 zone(String name, int y) {
		return server(l -> {
			var found = l.findClosestBiome3d(b -> b.is(LanternRing.id(name)), new BlockPos(0, y, 0), 6400, 32, 16);
			if (found == null) return null;
			BlockPos best = found.getFirst();
			int most = -1;
			var gen = l.getChunkSource().getGenerator();
			var at = gen.getBiomeSource().createUncachedResolver(l.getChunkSource().randomState());
			for (int a = -5; a <= 5; a++) {   // further in, where it is that place on every side
				for (int b = -5; b <= 5; b++) {
					int x = found.getFirst().getX() + a * 24, z = found.getFirst().getZ() + b * 24, n = 0;
					for (int c = -2; c <= 2; c++) for (int d = -2; d <= 2; d++) if (at.getNoiseBiome(x + c * 16 >> 2, y >> 2, z + d * 16 >> 2).is(LanternRing.id(name))) n++;
					if (n > most) {
						most = n;
						best = new BlockPos(x, y, z);
					}
				}
			}
			l.getChunk(best);
			int floor = l.getHeight(Heightmap.Types.OCEAN_FLOOR, best.getX(), best.getZ());
			return new Vec3(best.getX() + 0.5, Math.max(y, floor + 5), best.getZ() + 0.5);
		});
	}

	// ---- 1. who lives where ------------------------------------------------------------------------------------------------

	private void life() {
		for (int i = 0; i < ZONES.length; i++) {
			String z = ZONES[i];
			Vec3 at = zone(z, AT_Y[i]);
			check(at != null, "there is " + z + " in this world");
			if (at == null) continue;
			dive(at, 30, 12, 20);
			cmd("tick sprint 1200");
			ctx.waitTicks(140);
			Map<SeaKind, Integer> seen = new EnumMap<>(SeaKind.class);
			int[] others = {0};
			Vec3 near = server(l -> {
				ServerPlayer p = player(l);
				SeaCreature best = null;
				for (var e : l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(p.blockPosition()).inflate(90, 60, 90))) {
					if (e instanceof SeaCreature c) {
						seen.merge(c.kind, 1, Integer::sum);
						if (c.distanceTo(p) < 60 && (best == null || c.kind.width * c.kind.height / (4 + c.distanceTo(p)) > best.kind.width * best.kind.height / (4 + best.distanceTo(p)))) best = c;
					} else if (e.isInWater()) others[0]++;
				}
				return best == null ? null : best.getBoundingBox().getCenter().add(0, best.getId() * 1e-7, 0);
			});
			log.add("life " + z + " at " + (int) at.x + " " + (int) at.y + " " + (int) at.z + ": " + seen + " and " + others[0] + " vanilla");
			check(seen.size() >= 2, z + " has at least two of our animals by itself " + seen);
			ctx.takeScreenshot("life_" + (i + 1) + "_" + z);
			if (near != null) {
				look(near, 11, "life_" + (i + 1) + "_" + z + "_near", 6);
			}
		}
	}

	/** Stands the camera off from a point, with open water between, and takes the picture. */
	private void look(Vec3 at, double away, String name, int wait) {
		Vec3 eye = server(l -> {
			Vec3 best = at.add(0, 2, away);
			int most = -1;
			for (int i = 0; i < 24; i++) {
				double a = i * 0.2618 * 3, up = i % 3 * 0.18 + 0.05;
				Vec3 e = at.add(Math.cos(a) * away * Math.cos(up), Math.sin(up) * away, Math.sin(a) * away * Math.cos(up));
				int clear = 0;
				for (double t = 0; t <= 1; t += 0.06) if (l.getBlockState(BlockPos.containing(at.lerp(e, t))).getCollisionShape(l, BlockPos.ZERO).isEmpty()) clear++;
				if (clear > most) {
					most = clear;
					best = e;
				}
			}
			return best;
		});
		Vec3 d = at.subtract(eye);
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
		dive(eye.subtract(0, 1.62, 0), yaw, pitch, wait);
		ctx.takeScreenshot(name);
	}

	// ---- 2. each animal, close -------------------------------------------------------------------------------------------------

	private void kinds(String run) {
		cmd("gamerule spawn_mobs false");
		for (SeaKind k : SeaKind.values()) {
			if (run.contains("only=") && !run.contains("only=" + k.id)) continue;
			String z = switch (k) {
				case MANTA, REEF_CRAB -> "sunlit_reef";
				case HATCHETFISH, LIONS_MANE, MEGALODON -> "twilight_sea";
				case GLOW_MOSASAUR -> "glowing_garden";
				case ANGLER, GULPER, ISOPOD -> "abyssal_plain";
				case WRECK_CRAB -> "ship_graveyard";
				case VENT_CRAB -> "vent_trench";
				case KRAKEN -> "ember_floor";
			};
			Vec3 at = zone(z, k.crawls ? -60 : z.equals("sunlit_reef") ? 46 : z.equals("abyssal_plain") ? -8 : 22);
			if (k.crawls) at = at.subtract(0, 4, 0);
			Vec3 spot = at;
			dive(at.add(0, 8, 0), 0, 30, 5);
			cmd("kill @e[type=!player]");
			server(l -> {
				for (int i = 0; i < (k == SeaKind.HATCHETFISH ? 9 : k == SeaKind.VENT_CRAB || k == SeaKind.ISOPOD ? 3 : 1); i++) {
					SeaCreature c = SeaMobs.type(k).create(l, EntitySpawnReason.COMMAND);
					c.snapTo(spot.x + i * 0.9 % 4, spot.y + 1 + i % 3 * 0.4, spot.z + i * 0.7 % 3, 40, 0);
					l.addFreshEntity(c);
				}
				return 0;
			});
			ctx.waitTicks(60);
			Vec3 c = server(l -> l.getEntitiesOfClass(SeaCreature.class, new AABB(BlockPos.containing(spot)).inflate(60), e -> e.kind == k).stream().findFirst().map(e -> e.getBoundingBox().getCenter()).orElse(null));
			check(c != null, k.id + " is there and alive after three seconds");
			if (c == null) continue;
			cmd("item replace entity @p weapon.offhand with minecraft:sea_lantern");
			double off = Math.max(2.6, Math.max(k.reach * 1.9, Math.max(k.width, k.height)) * 1.35);
			cmd("tick freeze");
			look(c, off, "kind_" + k.id, 30);
			cmd("item replace entity @p weapon.offhand with minecraft:air");
			ctx.waitTicks(40);
			ctx.takeScreenshot("kind_" + k.id + "_dark");
			cmd("tick unfreeze");
		}
		cmd("gamerule spawn_mobs true");
	}

	// ---- 3. the finds -----------------------------------------------------------------------------------------------------------

	private BlockPos find(String name) {
		return server(l -> {
			var reg = l.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			var found = l.getChunkSource().getGenerator().findNearestMapStructure(l, HolderSet.direct(reg.getOrThrow(ResourceKey.create(Registries.STRUCTURE, LanternRing.id(name)))), new BlockPos(0, 0, 0), 60, false);
			if (found == null) return null;
			BlockPos p = found.getFirst();
			for (var start : l.structureManager().startsForStructure(p.getX() >> 4, p.getZ() >> 4, s -> s instanceof com.sparky.lanternring.worldgen.SeaStructure)) {
				var b = start.getBoundingBox();
				if (b.isInside(b.getCenter()) && Math.abs(b.getCenter().getX() - p.getX()) < 40) return new BlockPos(b.getCenter().getX(), b.minY(), b.getCenter().getZ());
			}
			return p;
		});
	}

	private void finds() {
		cmd("gamerule spawn_mobs false");
		cmd("item replace entity @p weapon.offhand with minecraft:sea_lantern");
		String[] names = {"sunken_ship", "drowned_ruins", "sea_grotto", "drowned_gate"};
		int[] down = {12, 10, 34, 12}, off = {24, 22, 0, 25};
		for (int i = 0; i < names.length; i++) {
			BlockPos at = find(names[i]);
			check(at != null, names[i] + " can be found within 1000 blocks");
			if (at == null) continue;
			Vec3 mid = new Vec3(at.getX() + 0.5, at.getY() + down[i], at.getZ() + 0.5);
			log.add("find " + names[i] + " at " + mid);
			if (i != 2) {
				look(mid.add(0, 5, 0), off[i], "find_" + names[i], 120);
				look(mid.add(0, 4, 0), off[i] * 0.45, "find_" + names[i] + "_close", 60);
				cmd("effect give @p minecraft:night_vision 20 0 true");
				look(mid.add(0, 5, 0), off[i], "find_" + names[i] + "_lit", 60);
				cmd("effect clear @p");
			} else {
				int lake = server(l -> {   // the cave's air: the first dry block under the sea floor
					for (int y = (int) mid.y - 8; y > mid.y - 34; y--) if (l.getBlockState(new BlockPos(at.getX() + 4, y, at.getZ() + 4)).isAir()) return y;
					return 999;
				});
				check(lake != 999, "the grotto has air to breathe under the sea floor");
				if (lake != 999) for (int a = 0; a < 3; a++) {
					dive(mid.with(net.minecraft.core.Direction.Axis.Y, lake - 3.2).add(Math.cos(a * 2.1) * 6, 0, Math.sin(a * 2.1) * 6), a * 120 + 90, 5, 60);
					ctx.takeScreenshot("find_sea_grotto_" + a);
				}
			}
			int chests = server(l -> {
				int n = 0;
				for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(mid.add(-30, -34, -30)), BlockPos.containing(mid.add(30, 30, 30)))) if (l.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity) n++;
				return n;
			});
			check(chests > 0, names[i] + " holds " + chests + " chests");
			if (names[i].equals("drowned_gate")) altar(mid);
		}
		cmd("gamerule spawn_mobs true");
		cmd("item replace entity @p weapon.offhand with minecraft:air");
	}

	/** Take the star, then lay it back: the first gives the star, the second calls the sleeper. */
	private void altar(Vec3 mid) {
		AtomicBoolean called = new AtomicBoolean();
		SleeperAltar.CALLED.register((level, pos, by) -> {
			called.set(true);
			return false;
		});
		BlockPos altar = server(l -> {
			for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(mid.add(-8, -4, -8)), BlockPos.containing(mid.add(8, 12, 8)))) if (l.getBlockState(p).is(WorldBlocks.SLEEPER_ALTAR)) return p.immutable();
			return null;
		});
		check(altar != null, "the gate has its altar, with the star on it");
		if (altar == null) return;
		look(Vec3.atCenterOf(altar).add(0, 0.6, 0), 4.5, "find_altar", 60);
		server(l -> {
			ServerPlayer p = player(l);
			BlockState s = l.getBlockState(altar);
			p.getInventory().clearContent();
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(altar), net.minecraft.core.Direction.UP, altar, false);
			s.useWithoutItem(l, p, hit);
			boolean has = p.getInventory().contains(i -> i.is(SeaMobs.DEEP_STAR));
			check(has && !l.getBlockState(altar).getValue(SleeperAltar.STAR), "taking the star empties the altar");
			check(DiveLight.level(p) >= 12 && DeepWater.proof(p), "the star lights the way and holds off the weight of the water");
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SeaMobs.DEEP_STAR));
			l.getBlockState(altar).useItemOn(p.getMainHandItem(), l, p, InteractionHand.MAIN_HAND, hit);
			check(called.get() && l.getBlockState(altar).getValue(SleeperAltar.STAR), "laying the star back calls the sleeper");
			return 0;
		});
		ctx.waitTicks(30);
		ctx.takeScreenshot("find_altar_stir");
		ctx.waitTicks(200);
	}

	// ---- 4. what they do to a diver --------------------------------------------------------------------------------------------------

	private SeaCreature put(ServerLevel l, SeaKind k, Vec3 at, float yaw) {
		SeaCreature c = SeaMobs.type(k).create(l, EntitySpawnReason.COMMAND);
		c.snapTo(at.x, at.y, at.z, yaw, 0);
		l.addFreshEntity(c);
		return c;
	}

	private void diver(Vec3 at, ItemStack hand) {
		cmd("kill @e[type=!player]");
		cmd("gamemode survival @a");
		server(l -> {
			ServerPlayer p = player(l);
			p.getInventory().clearContent();
			p.setItemInHand(InteractionHand.MAIN_HAND, hand);
			p.setHealth(20);
			p.setAirSupply(300);
			p.removeAllEffects();
			return 0;
		});
		cmd(String.format(java.util.Locale.ROOT, "tp @p %.2f %.2f %.2f 0 0", at.x, at.y, at.z));
		cmd("effect give @p minecraft:water_breathing 60 0 true");
		ctx.waitTicks(3);
	}

	private void acts() {
		cmd("gamerule spawn_mobs false");
		cmd("gamerule natural_health_regeneration false");
		cmd("gamemode creative @a");
		Vec3 mid = zone("abyssal_plain", -6);
		dive(mid, 0, 10, 10);

		diver(mid, new ItemStack(Items.SEA_LANTERN));   // light brings the angler, and it bites
		SeaCreature angler = server(l -> put(l, SeaKind.ANGLER, mid.add(0, 1, 14), 180));
		int t = until(300, l -> player(l).getHealth() < 20);
		check(t >= 0, "an angler comes to your light and bites (after " + t + " ticks)");
		server(l -> {
			angler.discard();
			return 0;
		});

		diver(mid, new ItemStack(Items.SEA_LANTERN));   // the same light turns a gulper round
		SeaCreature eel = server(l -> put(l, SeaKind.GULPER, mid.add(0, 1, 13), 180));
		float[] low = {20};
		until(200, l -> {
			low[0] = Math.min(low[0], player(l).getHealth());
			return false;
		});
		check(low[0] == 20, "a gulper stays off a bright light");
		diver(mid, ItemStack.EMPTY);
		server(l -> {
			eel.discard();
			return put(l, SeaKind.GULPER, mid.add(0, 1, 10), 180);
		});
		t = until(300, l -> player(l).getHealth() < 20);
		check(t >= 0, "without a light the gulper takes you (after " + t + " ticks)");

		diver(mid, ItemStack.EMPTY);   // an isopod curls up and shrugs it off
		SeaCreature bug = server(l -> put(l, SeaKind.ISOPOD, mid.add(2, -2, 2), 0));
		ctx.waitTicks(20);
		server(l -> {
			bug.hurtServer(l, l.damageSources().playerAttack(player(l)), 4);
			return 0;
		});
		ctx.waitTicks(15);
		server(l -> {
			float before = bug.getHealth();
			bug.hurtServer(l, l.damageSources().playerAttack(player(l)), 6);
			check(bug.act() == SeaKind.Act.CURL && before - bug.getHealth() < 2, "a curled isopod takes almost no harm (" + (before - bug.getHealth()) + ")");
			return 0;
		});

		cmd("gamemode creative @a");
		Vec3 deep = zone("twilight_sea", 14);
		dive(deep, 0, 10, 10);
		diver(deep, ItemStack.EMPTY);   // a jellyfish stings what touches it
		server(l -> put(l, SeaKind.LIONS_MANE, deep.add(0, -3, 0), 0));
		t = until(60, l -> player(l).getHealth() < 20);
		check(t >= 0, "the lion's mane stings (after " + t + " ticks)");
		diver(deep, ItemStack.EMPTY);   // the megalodon circles first, then comes
		SeaCreature meg = server(l -> put(l, SeaKind.MEGALODON, deep.add(0, 0, 24), 90));
		ctx.waitTicks(60);
		float early = server(l -> player(l).getHealth());
		double[] lo = {99}, hi = {0};
		t = until(900, l -> {
			double d = meg.distanceTo(player(l));
			lo[0] = Math.min(lo[0], d);
			hi[0] = Math.max(hi[0], d);
			return player(l).getHealth() < 20;
		});
		check(early == 20 && t >= 0, "the megalodon circles, then bites (after " + t + " ticks, came as near as " + (int) lo[0] + ")");
		ctx.takeScreenshot("act_megalodon");

		cmd("gamemode creative @a");
		Vec3 wrecks = zone("ship_graveyard", -60).subtract(0, 4, 0);
		dive(wrecks.add(0, 6, 0), 0, 20, 10);
		diver(wrecks.add(0, 2, 26), ItemStack.EMPTY);   // a wreck that is not a wreck
		SeaCreature crab = server(l -> put(l, SeaKind.WRECK_CRAB, wrecks.add(0, 1, 0), 0));
		ctx.waitTicks(80);
		check(server(l -> crab.gait()) == SeaCreature.SLEEP, "the wreck crab lies still like a wreck");
		server(l -> {
			player(l).teleportTo(crab.getX(), crab.getY() + 1.5, crab.getZ() + 9);
			return 0;
		});
		t = until(500, l -> player(l).getHealth() < 20);
		check(t >= 0, "come close and the wreck gets up and strikes (after " + t + " ticks)");
		ctx.takeScreenshot("act_wreck_crab");

		cmd("gamemode creative @a");
		Vec3 fire = zone("ember_floor", -60).subtract(0, 4, 0);
		dive(fire.add(0, 8, 0), 0, 30, 10);
		diver(fire.add(0, 3, 12), ItemStack.EMPTY);
		SeaCreature kraken = server(l -> put(l, SeaKind.KRAKEN, fire.add(0, 1, 0), 0));
		t = until(900, l -> player(l).getHealth() < 20);
		check(t >= 0, "the kraken's arms reach you (after " + t + " ticks)");
		ctx.takeScreenshot("act_kraken");
		server(l -> {
			kraken.hurtServer(l, l.damageSources().playerAttack(player(l)), 400);
			return 0;
		});
		Vec3 was = server(l -> kraken.position());
		ctx.waitTicks(110);
		double fled = server(l -> kraken.position().distanceTo(was));
		check(fled > 8, "badly hurt, it inks and jets away (" + (int) fled + " blocks)");

		// Breath: the same ten seconds cost more air in the trench than in the shallows.
		int[] spent = new int[2];
		for (int i = 0; i < 2; i++) {
			cmd("gamemode creative @a");
			Vec3 at = i == 0 ? zone("sunlit_reef", 48) : fire.add(0, 4, 0);
			dive(at, 0, 0, 10);
			diver(at, ItemStack.EMPTY);
			cmd("effect clear @p");
			int from = server(l -> player(l).getAirSupply());
			ctx.waitTicks(80);
			spent[i] = from - server(l -> player(l).getAirSupply());
		}
		check(spent[1] > spent[0] * 1.6, "four seconds cost " + spent[0] + " air in the shallows and " + spent[1] + " in the trench");
		cmd("gamemode creative @a");
		cmd("gamerule spawn_mobs true");
	}

	/** Waits up to {@code ticks}, keeping the diver where they are; the tick it came true, or -1. */
	private int until(int ticks, Function<ServerLevel, Boolean> done) {
		Vec3 hold = server(l -> player(l).position());
		for (int i = 0; i < ticks; i += 2) {
			boolean now = server(l -> {
				ServerPlayer p = player(l);
				if (done.apply(l)) return true;
				if (p.position().distanceTo(hold) > 2 && p.getHealth() >= 20) p.teleportTo(hold.x, hold.y, hold.z);
				return false;
			});
			if (now) return i;
			ctx.waitTicks(2);
		}
		return -1;
	}

	private record Stand(Vec3 at, float yaw) {
	}

	// ---- 5. every biome from the ground ------------------------------------------------------------------------------------------------

	private void ground() {
		cmd("gamerule spawn_mobs false");
		cmd("gamemode spectator @a");
		for (String b : new String[] {"mammoth_steppe", "redwood_giants", "basalt_coast", "glow_marsh", "shard_fields", "kelp_cathedral", "twilight_sea", "abyssal_plain", "vent_trench", "sunlit_reef", "glowing_garden", "ship_graveyard", "ember_floor"}) {
			boolean sea = List.of(ZONES).contains(b);
			Vec3 at = zone(b, sea ? -60 : 70);
			if (sea && at == null) at = zone(b, 50);
			if (at == null) {
				check(false, "no " + b);
				continue;
			}
			for (int i = 0; i < 2; i++) {
				Vec3 from = at;
				int k = i;
				Stand eye = server(l -> {   // the most open of a few headings, at eye height
					Stand best = new Stand(from, 0);
					double most = -1;
					for (int j = 0; j < 25; j++) {
						int x = (int) from.x + (j % 5 - 2) * 9 + k * 22, z = (int) from.z + (j / 5 - 2) * 9;
						double y = l.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + (sea ? 2.2 : 0.1);
						for (int yaw = 0; yaw < 360; yaw += 45) {
							Vec3 d = Vec3.directionFromRotation(0, yaw);
							double far = 0;
							while (far < 36 && l.getBlockState(BlockPos.containing(x + 0.5 + d.x * far, y + 1.62, z + 0.5 + d.z * far)).getCollisionShape(l, BlockPos.ZERO).isEmpty()) far++;
							boolean wet = l.getFluidState(BlockPos.containing(x, y + 1.6, z)).is(FluidTags.WATER);
							if (wet == sea && far + (j * 7 + yaw) % 11 * 0.4 > most) {
								most = far + (j * 7 + yaw) % 11 * 0.4;
								best = new Stand(new Vec3(x + 0.5, y, z + 0.5), yaw);
							}
						}
					}
					return best;
				});
				dive(eye.at, eye.yaw, sea ? 8 : 2, sea ? 130 : 40);
				ctx.takeScreenshot("ground_" + b + "_" + (i + 1));
			}
		}
	}
}
