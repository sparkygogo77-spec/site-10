package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonTerrain;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.DustHopper;
import com.sparky.lanternring.moon.life.MoonDwellers;
import com.sparky.lanternring.moon.life.MoonGear;
import com.sparky.lanternring.moon.life.MoonMobs;
import com.sparky.lanternring.moon.life.MoonPlaces;
import com.sparky.lanternring.moon.life.MoonPlaces.Kind;
import com.sparky.lanternring.moon.life.MoonPlaces.Place;
import com.sparky.lanternring.moon.life.MoonSentinel;
import com.sparky.lanternring.moon.life.RilleStalker;
import com.sparky.lanternring.moon.life.Shellback;
import com.sparky.lanternring.moon.life.TubeBorer;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Every creature in every state it has, one picture each; then each of them doing what it does by itself. */
public class MoonCreaturesTest implements FabricClientGameTest {
	private static final int X = 0, Z = 30;

	private static void yes(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static <T extends Mob> T put(ServerLevel moon, EntityType<T> type, double x, double z, float yaw, boolean still) {
		T m = type.create(moon, EntitySpawnReason.COMMAND);
		BlockPos at = MoonTrips.ground(moon, (int) Math.floor(x), (int) Math.floor(z));
		m.snapTo(x, at.getY(), z, yaw, 0);
		m.yBodyRot = m.yBodyRotO = m.yHeadRot = m.yHeadRotO = yaw;
		m.setNoAi(still);
		m.setPersistenceRequired();
		moon.addFreshEntity(m);
		return m;
	}

	private <T extends Mob> void gallery(ClientGameTestContext ctx, TestSingleplayerContext world, EntityType<T> type, Class<T> kind, String name, double back, double up, BiConsumer<T, Integer> set,
			String[] states, int[] wait) {
		for (int i = 0; i < states.length; i++) {
			int state = i;
			world.getServer().runOnServer(server -> {
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				for (T m : moon.getEntitiesOfClass(kind, new AABB(X - 60, 0, Z - 60, X + 60, 200, Z + 60))) m.discard();
				// Turned a third away, as one meets an animal.
				T m = put(moon, type, X + 0.5, Z + 0.5, 35, true);
				set.accept(m, state);
				if (i(state, 0) && type == MoonMobs.HOPPER) put(moon, type, X + 2.4, Z + 0.2, 10, true).setBaby(true);
			});
			ctx.waitTicks(wait[i]);
			ctx.takeScreenshot("life_" + name + "_" + i + "_" + states[i]);
		}
		world.getServer().runOnServer(server -> {
			for (T m : server.getLevel(MoonWorld.MOON).getEntitiesOfClass(kind, new AABB(X - 60, 0, Z - 60, X + 60, 200, Z + 60))) m.discard();
		});
	}

	/** Ready to be hurt again at once. */
	private static void soft(net.minecraft.world.entity.Entity e) {
		try {
			var f = net.minecraft.world.entity.Entity.class.getDeclaredField("invulnerableTime");
			f.setAccessible(true);
			f.set(e, 0);
		} catch (ReflectiveOperationException x) {
			throw new AssertionError(x);
		}
	}

	private static boolean i(int a, int b) {
		return a == b;
	}

	private static void camera(ClientGameTestContext ctx, TestSingleplayerContext world, double back, double up) {
		double y = Math.round(MoonTerrain.at(X, Z).height) + 1;
		world.getServer().runCommand("gamemode spectator Player0");
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in lanternring:moon run tp Player0 %.2f %.2f %.2f 180 %.1f", X + 0.5, y + up - 1.62, Z + 0.5 + back,
				Math.toDegrees(Math.atan2(up - back * 0.22, back))));
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender(false, 2400);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("difficulty normal");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("gamemode creative @a");
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(8);
				mc.options.fov().set(60);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			camera(ctx, world, 2.3, 1.2);
			gallery(ctx, world, MoonMobs.HOPPER, DustHopper.class, "hopper", 3, 1, (m, s) -> m.setState(s, 9999), new String[] {"idle", "graze", "alert", "sleep", "groom"}, new int[] {20, 25, 20, 40, 20});
			camera(ctx, world, 3.1, 1.7);
			gallery(ctx, world, MoonMobs.SHELLBACK, Shellback.class, "shellback", 4, 2, (m, s) -> m.setState(s, 9999), new String[] {"idle", "graze", "hide", "peek", "sleep"}, new int[] {20, 25, 20, 30, 40});
			camera(ctx, world, 3.8, 1.9);
			gallery(ctx, world, MoonMobs.STALKER, RilleStalker.class, "stalker", 5, 2, RilleStalker::setState, new String[] {"prowl", "lurk", "crouch", "leap", "bite", "howl", "eat"},
					new int[] {20, 40, 16, 12, 5, 20, 24});
			camera(ctx, world, 5.6, 3);
			gallery(ctx, world, MoonMobs.SENTINEL, MoonSentinel.class, "sentinel", 8, 3, MoonSentinel::setState, new String[] {"statue", "wake", "walk", "slam", "stuck", "sweep"},
					new int[] {60, 26, 24, 15, 24, 14});

			hopperAndStalker(ctx, world);
			shellback(ctx, world);
			sentinel(ctx, world);
			borer(ctx, world);
			world.getServer().runOnServer(server -> server.getLevel(MoonWorld.MOON).getEntitiesOfClass(Mob.class, new AABB(-9000, -64, -9000, 9000, 250, 9000)).forEach(Mob::discard));
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
		}
		LanternRing.LOGGER.info("MOONLIFE creatures test done");
	}

	/** Hoppers hop: long and slow. A stalker left alone with one hunts it, leaps, and eats. */
	private static void hopperAndStalker(ClientGameTestContext ctx, TestSingleplayerContext world) {
		camera(ctx, world, 9, 4);
		int[] ids = world.getServer().computeOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			DustHopper h = put(moon, MoonMobs.HOPPER, X + 4.5, Z - 3.5, 90, false);
			return new int[] {h.getId()};
		});
		ctx.waitTicks(15);
		double top = 0, low = 999, from = world.getServer().computeOnServer(s -> s.getLevel(MoonWorld.MOON).getEntity(ids[0]).getX()), far = 0;
		for (int i = 0; i < 120; i++) {
			if (i % 20 == 0) world.getServer().runOnServer(s -> {
				DustHopper h = (DustHopper) s.getLevel(MoonWorld.MOON).getEntity(ids[0]);
				h.getNavigation().moveTo(X - 7, h.getY(), Z - 3, 1.6);
			});
			ctx.waitTick();
			Vec3 p = world.getServer().computeOnServer(s -> s.getLevel(MoonWorld.MOON).getEntity(ids[0]).position());
			top = Math.max(top, p.y);
			low = Math.min(low, p.y);
			far = Math.max(far, Math.abs(p.x - from));
			if (i == 14) ctx.takeScreenshot("life_hopper_5_hop");
		}
		LanternRing.LOGGER.info("MOONLIFE hopper went {} blocks, hops {} high", far, top - low);
		yes(far > 3 && top - low > 0.5, "the hopper does not hop: " + far + " far, " + (top - low) + " high");
		int stalker = world.getServer().computeOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			RilleStalker s = put(moon, MoonMobs.STALKER, X + 8.5, Z - 8.5, 60, false);
			s.setTarget((DustHopper) moon.getEntity(ids[0]));
			return s.getId();
		});
		Set<Integer> seen = new HashSet<>();
		boolean shot = false;
		for (int i = 0; i < 1600 && !seen.contains(RilleStalker.EAT); i++) {
			ctx.waitTick();
			int now = world.getServer().computeOnServer(s -> {
				RilleStalker r = (RilleStalker) s.getLevel(MoonWorld.MOON).getEntity(stalker);
				if (r.getTarget() == null && s.getLevel(MoonWorld.MOON).getEntity(ids[0]) instanceof DustHopper h) r.setTarget(h);
				return r.state();
			});
			seen.add(now);
			if (now == RilleStalker.LEAP && !shot) {
				shot = true;
				ctx.waitTicks(6);
				ctx.takeScreenshot("life_stalker_7_hunting");
			}
		}
		LanternRing.LOGGER.info("MOONLIFE stalker went through states {}", seen);
		yes(seen.contains(RilleStalker.LEAP), "the stalker never leapt: " + seen);
		yes(seen.contains(RilleStalker.EAT), "the stalker never got its hopper: " + seen);
		ctx.waitTicks(15);
		ctx.takeScreenshot("life_stalker_8_meal");
		world.getServer().runOnServer(s -> s.getLevel(MoonWorld.MOON).getEntity(stalker).discard());
	}

	/** A pickaxe takes moonstone; a blow shuts it, and shut it hardly feels the next. */
	private static void shellback(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			ServerPlayer p = me(server);
			Shellback b = put(moon, MoonMobs.SHELLBACK, X + 0.5, Z + 0.5, 35, false);
			p.setGameMode(GameType.CREATIVE);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MoonGear.PICK));
			yes(b.stones() == 3, "a new shellback has " + b.stones() + " stones");
			b.mobInteract(p, InteractionHand.MAIN_HAND);
			yes(b.stones() == 2 && b.state() == Shellback.HIDE, "the pick took nothing");
			yes(!moon.getEntitiesOfClass(ItemEntity.class, b.getBoundingBox().inflate(4), i -> i.getItem().is(MoonGear.MOONSTONE)).isEmpty(), "no moonstone fell");
			float was = b.getHealth();
			b.hurtServer(moon, moon.damageSources().playerAttack(p), 10);
			float shut = was - b.getHealth();
			b.setState(Shellback.IDLE, 50);
			soft(b);
			was = b.getHealth();
			b.hurtServer(moon, moon.damageSources().playerAttack(p), 10);
			LanternRing.LOGGER.info("MOONLIFE shellback took {} shut and {} open", shut, was - b.getHealth());
			yes(shut < (was - b.getHealth()) * 0.4, "its shell does not help");
			yes(b.state() == Shellback.HIDE, "a blow does not shut it");
			b.discard();
			p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		});
	}

	/** Somebody comes close: it wakes, walks, slams, and is stuck with its light open. */
	private static void sentinel(ClientGameTestContext ctx, TestSingleplayerContext world) {
		double y = Math.round(MoonTerrain.at(X, Z).height) + 1;
		world.getServer().runCommand("effect give Player0 minecraft:resistance infinite 4 true");
		world.getServer().runCommand("gamemode survival Player0");
		world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + (X + 0.5) + " " + y + " " + (Z + 5.5) + " 180 -6");
		int id = world.getServer().computeOnServer(server -> put(server.getLevel(MoonWorld.MOON), MoonMobs.SENTINEL, X + 0.5, Z + 0.5, 0, false).getId());
		Set<Integer> seen = new HashSet<>();
		double high = 0;
		for (int i = 0; i < 700 && !(seen.contains(MoonSentinel.STUCK) && high > y + 1.2); i++) {
			ctx.waitTick();
			int now = world.getServer().computeOnServer(s -> ((MoonSentinel) s.getLevel(MoonWorld.MOON).getEntity(id)).state());
			if (seen.add(now)) {
				ctx.waitTicks(now == MoonSentinel.SLAM ? 11 : now == MoonSentinel.WAKE ? 24 : 2);
				ctx.takeScreenshot("life_sentinel_meets_" + now);
			}
			high = Math.max(high, ctx.computeOnClient(mc -> mc.player.getY()));
		}
		LanternRing.LOGGER.info("MOONLIFE sentinel went through states {}, threw him {} up", seen, high - y);
		yes(seen.contains(MoonSentinel.WAKE) && seen.contains(MoonSentinel.SLAM) && seen.contains(MoonSentinel.STUCK), "the sentinel only did " + seen);
		world.getServer().runOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			MoonSentinel s = (MoonSentinel) moon.getEntity(id);
			s.setState(MoonSentinel.WALK);
			float was = s.getHealth();
			s.hurtServer(moon, moon.damageSources().playerAttack(me(server)), 10);
			float closed = was - s.getHealth();
			soft(s);
			s.setState(MoonSentinel.STUCK);
			was = s.getHealth();
			s.hurtServer(moon, moon.damageSources().playerAttack(me(server)), 10);
			LanternRing.LOGGER.info("MOONLIFE sentinel took {} walking and {} stuck", closed, was - s.getHealth());
			yes(was - s.getHealth() > closed * 3, "stuck it is no weaker");
			s.discard();
		});
	}

	/** In its own tube: sneaking does not wake it, running does; it comes, lunges, and is stopped by one block he placed. */
	private static void borer(ClientGameTestContext ctx, TestSingleplayerContext world) {
		Place nest = MoonPlaces.nearest(Kind.NEST, 0, 0);
		double[] tube = MoonTerrain.tubeNear(nest.x(), nest.z());
		double ax = -tube[2], az = tube[1];
		world.getServer().runCommand("effect give Player0 minecraft:night_vision infinite 0 true");
		world.getServer().runCommand("gamemode creative Player0");
		// Stand 12 blocks up the tube, following its bends.
		double px = nest.x() + 0.5, pz = nest.z() + 0.5;
		for (int i = 0; i < 13; i++) {
			double[] t = MoonTerrain.tubeNear(px, pz);
			double tx = -t[2], tz = t[1];
			if (tx * ax + tz * az < 0) {
				tx = -tx;
				tz = -tz;
			}
			px += tx + t[1] * Math.min(0.5, t[0] / 5);
			pz += tz + t[2] * Math.min(0.5, t[0] / 5);
		}
		double fx = px, fz = pz;
		double fy = Math.floor(MoonTerrain.tubeNear(px, pz)[3] - 5.5) + 1;
		float yaw = (float) Math.toDegrees(Math.atan2(-(nest.x() + 0.5 - px), nest.z() + 0.5 - pz));
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in lanternring:moon run tp Player0 %.2f %.2f %.2f %.1f 0", fx, fy + 0.1, fz, yaw));
		ctx.waitTicks(80);
		world.getConnection().waitForChunksRender(false, 2400);
		ctx.waitTicks(30);
		int id = world.getServer().computeOnServer(server -> {
			var b = server.getLevel(MoonWorld.MOON).getEntitiesOfClass(TubeBorer.class, new AABB(nest.pos()).inflate(40));
			yes(b.size() == 1, b.size() + " borers in the nest");
			return b.getFirst().getId();
		});
		ctx.takeScreenshot("life_borer_0_sleep");
		ctx.getInput().holdKey(o -> o.keyShift);
		ctx.waitTicks(5);
		world.getServer().runCommand("gamemode survival Player0");
		ctx.waitTicks(100);
		yes(world.getServer().computeOnServer(s -> ((TubeBorer) s.getLevel(MoonWorld.MOON).getEntity(id)).state()) == TubeBorer.SLEEP, "a sneaking player woke it");
		ctx.getInput().releaseKey(o -> o.keyShift);
		Set<Integer> seen = new HashSet<>();
		double worst = 0;
		for (int i = 0; i < 900 && !(seen.contains(TubeBorer.LUNGE) && (seen.contains(TubeBorer.CHEW) || seen.contains(TubeBorer.STUNNED))); i++) {
			// Jumping on the spot: it hears every landing.
			if (i % 30 == 0) ctx.getInput().holdKeyFor(o -> o.keyJump, 2);
			ctx.waitTick();
			double[] now = world.getServer().computeOnServer(s -> {
				TubeBorer b = (TubeBorer) s.getLevel(MoonWorld.MOON).getEntity(id);
				double[] t = MoonTerrain.tubeNear(b.getX(), b.getZ());
				return new double[] {b.state(), t == null ? 99 : t[0] - t[4], b.body().size()};
			});
			worst = Math.max(worst, now[1]);
			if (seen.add((int) now[0])) {
				ctx.waitTicks(now[0] == TubeBorer.LUNGE ? 9 : now[0] == TubeBorer.HUNT ? 22 : 8);
				ctx.takeScreenshot("life_borer_" + (int) now[0] + "_" + new String[] {"sleep", "listen", "hunt", "lunge", "chew", "stunned", "dive"}[(int) now[0]]);
			}
		}
		LanternRing.LOGGER.info("MOONLIFE borer went through states {}, at most {} blocks past the tube's side", seen, worst);
		yes(seen.contains(TubeBorer.LISTEN) && seen.contains(TubeBorer.HUNT) && seen.contains(TubeBorer.LUNGE), "the borer only did " + seen);
		yes(worst < 2, "the borer left its tube by " + worst);
		// A wall he built: it stops, and the wall stands.
		double[] wall = world.getServer().computeOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			TubeBorer b = (TubeBorer) moon.getEntity(id);
			me(server).setGameMode(GameType.CREATIVE);
			b.setHealth(b.getMaxHealth());
			b.setState(TubeBorer.HUNT);
			double a = Math.toRadians(b.getYRot());
			BlockPos at = BlockPos.containing(b.getX() - Math.sin(a) * 6, b.getY(), b.getZ() + Math.cos(a) * 6);
			for (BlockPos q : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 4, 3))) if (Math.abs(q.getX() - at.getX()) == 3 || Math.abs(q.getZ() - at.getZ()) == 3) {
				moon.setBlock(q, MoonBlocks.BRICKS.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
			}
			return new double[] {at.getX(), at.getY(), at.getZ()};
		});
		ctx.waitTicks(160);
		world.getServer().runOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			BlockPos at = BlockPos.containing(wall[0], wall[1], wall[2]);
			for (BlockPos q : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 4, 3))) {
				if (Math.abs(q.getX() - at.getX()) == 3 || Math.abs(q.getZ() - at.getZ()) == 3) yes(moon.getBlockState(q).is(MoonBlocks.BRICKS), "the borer broke a wall at " + q);
			}
			// Badly hurt it dives; dead, its nest stays empty and it leaves its heart.
			TubeBorer b = (TubeBorer) moon.getEntity(id);
			b.setState(TubeBorer.HUNT);
			b.setHealth(b.getMaxHealth() * 0.42f);
			soft(b);
			b.hurtServer(moon, moon.damageSources().playerAttack(me(server)), 30);
			yes(b.state() == TubeBorer.DIVE, "hurt to " + b.getHealth() + " it does not dive but " + b.state());
		});
		ctx.waitTicks(22);
		ctx.takeScreenshot("life_borer_6_dive");
		ctx.waitTicks(100);
		world.getServer().runOnServer(server -> ((TubeBorer) server.getLevel(MoonWorld.MOON).getEntity(id)).hurtServer(server.getLevel(MoonWorld.MOON),
				server.getLevel(MoonWorld.MOON).damageSources().genericKill(), 9999));
		ctx.waitTicks(130);
		world.getServer().runOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			yes(moon.getEntity(id) == null, "it will not die");
			AABB round = new AABB(nest.pos()).inflate(70);
			yes(moon.getEntitiesOfClass(com.sparky.lanternring.moon.life.BorerSegment.class, round).isEmpty(), "rings of it are left");
			yes(moon.getEntitiesOfClass(TubeBorer.class, round).isEmpty(), "another came at once");
			yes(!moon.getEntitiesOfClass(ItemEntity.class, round, i -> i.getItem().is(MoonGear.BORER_HEART)).isEmpty(), "it left no heart");
		});
		LanternRing.LOGGER.info("MOONLIFE {} checked", MoonDwellers.class.getSimpleName());
	}
}
