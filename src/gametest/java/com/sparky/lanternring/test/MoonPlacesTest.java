package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonTerrain;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonGear;
import com.sparky.lanternring.moon.life.MoonLifeSave;
import com.sparky.lanternring.moon.life.MoonMobs;
import com.sparky.lanternring.moon.life.MoonPlaces;
import com.sparky.lanternring.moon.life.MoonPlaces.Kind;
import com.sparky.lanternring.moon.life.MoonPlaces.Place;
import com.sparky.lanternring.moon.life.MoonSentinel;
import com.sparky.lanternring.moon.life.TubeBorer;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

/** Goes to the nearest of each kind of place: it stands there, it holds what it should, it counts as found, its dwellers are home. */
public class MoonPlacesTest implements FabricClientGameTest {
	private static ClientGameTestContext context;

	private static void yes(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static int count(ServerLevel moon, Place p, int r, int down, int up, Block b) {
		int n = 0;
		for (BlockPos q : BlockPos.betweenClosed(p.pos().offset(-r, -down, -r), p.pos().offset(r, up, r))) if (moon.getBlockState(q).is(b)) n++;
		return n;
	}

	/** Chests round the middle, and how many stacks they hold. */
	private static int[] chests(ServerLevel moon, Place p, int r, int down, int up) {
		int[] n = new int[2];
		for (BlockPos q : BlockPos.betweenClosed(p.pos().offset(-r, -down, -r), p.pos().offset(r, up, r))) {
			if (!(moon.getBlockEntity(q) instanceof ChestBlockEntity c)) continue;
			n[0]++;
			for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) n[1]++;
		}
		return n;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		context = ctx;
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("difficulty normal");
			world.getServer().runCommand("gamemode creative @a");
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.fov().set(80);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			Map<Kind, Place> at = new HashMap<>();
			long t = System.nanoTime();
			for (Kind k : Kind.values()) {
				Place p = MoonPlaces.nearest(k, 0, 0);
				yes(p != null, "no " + k + " within 5000 blocks");
				at.put(k, p);
				LanternRing.LOGGER.info("MOONLIFE {} at {}, {} blocks from the landing ground, r {}", k, p.pos(), Math.round(p.far(0, 0)), p.r());
			}
			LanternRing.LOGGER.info("MOONLIFE finding them took {} ms", (System.nanoTime() - t) / 1000000);

			Place lander = see(ctx, world, at.get(Kind.LANDER), "place_lander", 14, 15, 9, 16);
			check(world, lander, 18, 4, 12, MoonGear.CREW_FLAG, 1, 2);
			MoonBaseTest.shot(ctx, world, "place_lander_near", lander.x() + 9.5, lander.y() + 1.6, lander.z() + 14.5, 148, -8);
			Place probe = see(ctx, world, at.get(Kind.PROBE), "place_probe", 8, 9, 4, 18);
			check(world, probe, 8, 4, 6, Blocks.HONEYCOMB_BLOCK, 4, 1);
			Place star = see(ctx, world, at.get(Kind.STAR), "place_star", 13, 14, 7, 22);
			check(world, star, 12, 6, 6, MoonGear.STAR_ORE, 5, 0);
			// Nobody has put a creature here yet: these came with the ground, or by themselves at night.
			world.getServer().runCommand("time set 60000");
			ctx.waitTicks(400);
			world.getServer().runOnServer(server -> {
				Map<String, Integer> wild = new java.util.TreeMap<>();
				for (var e : server.getLevel(MoonWorld.MOON).getAllEntities()) if (e instanceof net.minecraft.world.entity.Mob) wild.merge(e.getType().toShortString(), 1, Integer::sum);
				LanternRing.LOGGER.info("MOONLIFE wild: {}", wild);
				yes(wild.getOrDefault("dust_hopper", 0) > 2, "no wild hoppers: " + wild);
				yes(wild.getOrDefault("shellback", 0) > 0, "no wild shellbacks: " + wild);
				yes(wild.getOrDefault("rille_stalker", 0) > 0, "no wild stalkers: " + wild);
			});
			Place garden = see(ctx, world, at.get(Kind.GARDEN), "place_garden", at.get(Kind.GARDEN).r() * 0.55, at.get(Kind.GARDEN).r() * 0.55, 20, 20);
			check(world, garden, 45, 30, 30, MoonGear.MOONSTONE_BLOCK, 40, 0);
			Place hollow = see(ctx, world, at.get(Kind.HOLLOW), "place_hollow", at.get(Kind.HOLLOW).r() * 0.6, at.get(Kind.HOLLOW).r() * 0.5, 16, 18);
			check(world, hollow, 40, 30, 8, MoonBlocks.ICE, 100, 0);

			// The nest, by night vision: it is dark down there.
			Place nest = at.get(Kind.NEST);
			world.getServer().runCommand("effect give Player0 minecraft:night_vision infinite 0 true");
			double[] tube = MoonTerrain.tubeNear(nest.x(), nest.z());
			float along = (float) Math.toDegrees(Math.atan2(tube[2], tube[1]));
			double ax = -tube[2], az = tube[1];
			MoonBaseTest.shot(ctx, world, "place_nest", nest.x() + 0.5 + ax * 12, nest.y() + 3.2, nest.z() + 0.5 + az * 12, (float) Math.toDegrees(Math.atan2(ax, -az)), 8);
			check(world, nest, 14, 3, 10, Blocks.BONE_BLOCK, 20, 1);
			world.getServer().runOnServer(server -> {
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				var borers = moon.getEntitiesOfClass(TubeBorer.class, new AABB(nest.pos()).inflate(30));
				yes(borers.size() == 1 && borers.getFirst().state() == TubeBorer.SLEEP, borers.size() + " borers in the nest");
				yes(borers.getFirst().body().size() >= 12, "its body has " + borers.getFirst().body().size() + " rings");
			});
			world.getServer().runCommand("effect clear Player0");

			Place ruin = see(ctx, world, at.get(Kind.RUIN), "place_ruin", 13, 14, 8, 20);
			check(world, ruin, 12, 6, 10, MoonBlocks.BRICKS, 40, 1);
			Place temple = see(ctx, world, at.get(Kind.TEMPLE), "place_temple", 30, 34, 20, 24);
			check(world, temple, 24, 14, 14, MoonGear.LAMP, 8, 2);
			int f = temple.y() - 3;
			MoonBaseTest.shot(ctx, world, "place_temple_court", temple.x() + 0.5, f + 2, temple.z() - 14.5, 0, -2);
			MoonBaseTest.shot(ctx, world, "place_temple_vault", temple.x() + 0.5, f + 2.2, temple.z() - 5.2, 0, 4);
			world.getServer().runCommand("effect give Player0 minecraft:night_vision infinite 0 true");
			MoonBaseTest.shot(ctx, world, "place_temple_heart", temple.x() - 1.5, f - 8.2, temple.z() + 3.6, 218, 4);
			world.getServer().runCommand("effect clear Player0");
			world.getServer().runOnServer(server -> {
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				yes(moon.getEntitiesOfClass(MoonSentinel.class, new AABB(temple.pos()).inflate(20)).size() == 2, "the temple has no two sentinels");
				for (MoonSentinel s : moon.getEntitiesOfClass(MoonSentinel.class, new AABB(temple.pos()).inflate(20))) yes(moon.noCollision(s), "a sentinel stands in a wall at " + s.blockPosition());
				// The way down is open: from the hall to the heart, a person fits on every step.
				for (int i = 1; i <= 8; i++) {
					BlockPos step = new BlockPos(temple.x() - 3, f - i + 0, temple.z() + 4 - i);
					yes(moon.getBlockState(step).getCollisionShape(moon, step).isEmpty() && moon.getBlockState(step.above()).getCollisionShape(moon, step.above()).isEmpty(),
							"the stair to the heart is blocked at step " + i + " by " + moon.getBlockState(step) + " / " + moon.getBlockState(step.above()));
				}
				MoonLifeSave.Crew me = MoonLifeSave.get(server).crew.values().iterator().next();
				LanternRing.LOGGER.info("MOONLIFE found: {}", me.found);
				for (Kind k : Kind.values()) yes(me.found.contains(at.get(k).id()), k + " was not counted as found: " + me.found);
			});
			// On the far side the earth is under the horizon; half way there it hangs lower.
			MoonBaseTest.shot(ctx, world, "far_side_no_earth", temple.x(), temple.y() + 14, temple.z() + 40, 171, -14);
			MoonBaseTest.shot(ctx, world, "half_way_low_earth", 0, MoonTerrain.at(0, 1300).height + 8, 1300, 171, -14);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
		}
		LanternRing.LOGGER.info("MOONLIFE places test done");
	}

	/** Stands back from it and takes one picture; stays a moment in creative so that it counts as found. */
	private static Place see(ClientGameTestContext ctx, TestSingleplayerContext world, Place p, String name, double dx, double dz, double up, float pitch) {
		int y = (int) Math.round(Math.max(p.y(), MoonTerrain.at(p.x() + dx, p.z() + dz).height));
		MoonBaseTest.shot(ctx, world, name, p.x() + dx, y + up, p.z() + dz, (float) Math.toDegrees(Math.atan2(dx, -dz)), pitch);
		return p;
	}

	private static void check(TestSingleplayerContext world, Place p, int r, int down, int up, Block what, int least, int chests) {
		world.getServer().runOnServer(server -> {
			ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
			me.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
			me.getAbilities().flying = true;
			me.onUpdateAbilities();
			me.teleportTo(p.x() + 0.5, p.kind() == Kind.NEST ? p.y() + 5 : p.y() + 12, p.z() + 2.5);
		});
		context.waitTicks(45);
		world.getServer().runOnServer(server -> {
			ServerLevel moon = server.getLevel(MoonWorld.MOON);
			int n = count(moon, p, r, down, up, what);
			int[] c = chests(moon, p, r, down, up);
			LanternRing.LOGGER.info("MOONLIFE {} has {} {}, {} chests with {} stacks", p.kind(), n, what.getName().getString(), c[0], c[1]);
			yes(n >= least, p.kind() + " has only " + n + " " + what.getName().getString());
			yes(c[0] >= chests, p.kind() + " has " + c[0] + " chests");
			yes(c[1] >= c[0] * 2, p.kind() + "'s chests are nearly empty");
		});
	}

	static {
		// Referenced so that a missing creature fails here and not in the dark.
		yes(MoonMobs.EGGS.size() == 5, "eggs: " + MoonMobs.EGGS.size());
	}
}
