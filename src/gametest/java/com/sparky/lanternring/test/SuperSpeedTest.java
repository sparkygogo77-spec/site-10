package com.sparky.lanternring.test;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.client.LanternShift;
import com.sparky.lanternring.client.SuperSpeedClient;
import com.sparky.lanternring.client.SuperSpeedScreen;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedNumbers;
import com.sparky.lanternring.speed.SuperSpeed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ SUPERSPEED (J, 16 Dec: "give me super speed attempt"): C held from a standstill builds a run, a tap toggles it, Shift + C
 * picks the feel (smooth sprint, lightning streak, time-slow), Shift at speed skids. On a runway high in the sky: a run
 * through pigs (they fly), across water, a stop without sliding through a wall, a run up a wall, the world slowing round
 * a time-slow runner, then a long run over fresh terrain to see how far and how fast chunk loading holds. Pictures (and a
 * clip, every second tick) land as superspeed_*.
 */
public class SuperSpeedTest implements FabricClientGameTest {
	private static final String P = "superspeed_";
	private static BlockPos o;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.takeScreenshot(TestScreenshotOptions.of(P + name));
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}

	private static void log(String line) {
		System.out.println("[superspeed] " + line);
	}

	/** x, y, z from o; the run's speed; the speed measured; wall; water; share of the top; the world's tick period. */
	private static double[] state(ClientGameTestContext ctx, BlockPos from) {
		return ctx.computeOnClient(mc -> new double[] {mc.player.getX() - from.getX() - 0.5, mc.player.getY() - from.getY(), mc.player.getZ() - from.getZ() - 0.5,
				SuperSpeedClient.speed(), SuperSpeedClient.measured(), SuperSpeedClient.wallRunning() ? 1 : 0, SuperSpeedClient.waterRunning() ? 1 : 0,
				SuperSpeedClient.share(), SuperSpeedClient.period()});
	}

	/** Stands the player at (x, y, z) from {@code from}, facing down the runway (north, -Z), looking a little down. */
	private static void place(ClientGameTestContext ctx, TestSingleplayerContext w, BlockPos from, double x, double y, double z) {
		w.getServer().runOnServer(s -> {
			ServerPlayer p = me(s);
			p.teleportTo(p.level(), from.getX() + 0.5 + x, from.getY() + y, from.getZ() + 0.5 + z, Set.of(), 180f, 8f, true);
			p.setDeltaMovement(Vec3.ZERO);
		});
		ctx.waitTicks(3);
		ctx.runOnClient(mc -> {
			mc.player.setYRot(180f);
			mc.player.setXRot(8f);
			mc.player.yRotO = 180f;
			mc.player.xRotO = 8f;
			mc.player.setDeltaMovement(Vec3.ZERO);
		});
		ctx.waitTicks(4);
	}

	private static void go(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> SuperSpeedClient.clearStats());
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.getInput().holdKey(o -> SuperSpeedClient.key());
	}

	private static void letGo(ClientGameTestContext ctx) {
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.getInput().releaseKey(o -> SuperSpeedClient.key());
	}

	private static void off(ClientGameTestContext ctx) {
		letGo(ctx);
		ctx.runOnClient(mc -> SuperSpeedClient.set(false));
		ctx.waitTicks(25);
	}

	private static void feel(ClientGameTestContext ctx, SpeedNumbers.Feel f) {
		ctx.runOnClient(mc -> SuperSpeedClient.setFeel(f));
	}

	private static void runway(ServerLevel level, BlockPos o) {
		BlockState air = Blocks.AIR.defaultBlockState(), floor = Blocks.SMOOTH_STONE.defaultBlockState(), stripe = Blocks.QUARTZ_BLOCK.defaultBlockState(),
				edge = Blocks.POLISHED_BLACKSTONE.defaultBlockState(), wall = Blocks.STONE_BRICKS.defaultBlockState();
		for (int z = 8; z >= -345; z--) for (int x = -4; x <= 4; x++) {
			level.setBlock(o.offset(x, -1, z), Math.abs(x) == 4 ? edge : Math.floorMod(z, 8) == 0 ? stripe : floor, 2);
			for (int y = 0; y < 16; y++) level.setBlock(o.offset(x, y, z), air, 2);
		}
		// Water across the runway, three deep, walled in.
		for (int z = -119; z >= -151; z--) for (int x = -5; x <= 5; x++) for (int y = -4; y <= -1; y++)
			level.setBlock(o.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
		for (int z = -120; z >= -150; z--) for (int x = -4; x <= 4; x++) for (int y = -3; y <= -1; y++)
			level.setBlock(o.offset(x, y, z), Blocks.WATER.defaultBlockState(), 2);
		// A wall ten high across the end, forty deep: its top is a second runway.
		for (int z = -300; z >= -340; z--) for (int x = -4; x <= 4; x++) for (int y = 0; y < 10; y++)
			level.setBlock(o.offset(x, y, z), wall, 2);
	}

	/** A glass cell (floor, four sides two high) at (x, z) from o, with a pig in it. */
	private static Entity penned(ServerLevel level, BlockPos o, int x, int z) {
		BlockPos c = o.offset(x, 0, z);
		level.setBlock(c.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			if (dx == 0 && dz == 0) continue;
			level.setBlock(c.offset(dx, -1, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
			for (int y = 0; y < 2; y++) level.setBlock(c.offset(dx, y, dz), Blocks.GLASS.defaultBlockState(), 2);
		}
		var pig = EntityTypes.PIG.create(level, EntitySpawnReason.MOB_SUMMONED);
		pig.snapTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0, 0);
		level.addFreshEntity(pig);
		return pig;
	}

	private static void ring(ServerPlayer p) {
		ItemStack ring = Corps.GREEN.ring();
		ring.set(ModComponents.CHARGE, PowerRingItem.MAX_CHARGE);
		p.setItemInHand(InteractionHand.MAIN_HAND, ring);
	}

	// The long run's runway, laid row by row ahead of the runner as the server loads each chunk (never loading one itself).
	private static volatile ServerLevel paveLevel;
	private static volatile int paveX, paveY, paveZ, paveRows;
	private static boolean paverOn;

	private static void pave(MinecraftServer server) {
		ServerLevel level = paveLevel;
		if (level == null) return;
		BlockState air = Blocks.AIR.defaultBlockState(), floor = Blocks.SMOOTH_STONE.defaultBlockState(), stripe = Blocks.QUARTZ_BLOCK.defaultBlockState();
		for (int n = 0; n < 96; n++) {
			int z = paveZ;
			// getChunkNow: loaded and whole. (hasChunk on the server is true for a chunk only wanted, and setBlock would then
			// generate it on the spot, ahead of the run: the first try of this test did that and its numbers meant nothing.)
			if (level.getChunkSource().getChunkNow((paveX - 3) >> 4, z >> 4) == null || level.getChunkSource().getChunkNow((paveX + 3) >> 4, z >> 4) == null) break;
			for (int x = -3; x <= 3; x++) {
				// UPDATE_KNOWN_SHAPE: no neighbour shape updates. Without it a row on a chunk's edge reads the block over the edge,
				// which generates that chunk on the spot (the second try of this test paved 35,000 blocks ahead that way).
				int flags = net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;
				level.setBlock(new BlockPos(paveX + x, paveY - 1, z), Math.floorMod(z, 8) == 0 ? stripe : floor, flags);
				for (int y = 0; y < 5; y++) level.setBlock(new BlockPos(paveX + x, paveY + y, z), air, flags);
			}
			paveZ = z - 1;
			paveRows++;
		}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (!paverOn) {
			paverOn = true;
			ServerTickEvents.END_SERVER_TICK.register(SuperSpeedTest::pave);
		}
		ctx.runOnClient(LanternShift::moveKeysNow);
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode survival @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false",
					"time set 5000", "effect give @a resistance infinite 10 true", "effect give @a saturation infinite 10 true"))
				server.runCommand(c);
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(12);
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
				mc.options.broadcastOptions();
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
			});
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				o = me(s).blockPosition().atY(150);
				runway(me(s).level(), o);
			});
			place(ctx, world, o, 0, 0, 4);
			ctx.waitTicks(40);

			// No charged ring: the key does nothing but say so.
			ctx.getInput().pressKey(o -> SuperSpeedClient.key());
			ctx.waitTicks(4);
			if (ctx.computeOnClient(mc -> SuperSpeedClient.on())) throw new AssertionError("SUPERSPEED came on with no ring");
			server.runOnServer(s -> ring(me(s)));
			ctx.waitTicks(4);
			// A tap: on; another: off.
			ctx.getInput().pressKey(o -> SuperSpeedClient.key());
			ctx.waitTicks(4);
			if (!ctx.computeOnClient(mc -> SuperSpeedClient.on())) throw new AssertionError("SUPERSPEED a tap of C did not turn it on");
			ctx.getInput().pressKey(o -> SuperSpeedClient.key());
			ctx.waitTicks(4);
			if (ctx.computeOnClient(mc -> SuperSpeedClient.on())) throw new AssertionError("SUPERSPEED a second tap of C did not turn it off");
			ctx.waitTicks(10);

			// The sliders page.
			ctx.setScreen(() -> new SuperSpeedScreen(null));
			ctx.waitTicks(5);
			shot(ctx, "sliders");
			ctx.setScreen(() -> null);
			ctx.waitTicks(3);

			// Run A, lightning: C and W held from a standstill; through three pigs, across the water; let go and stop.
			feel(ctx, SpeedNumbers.Feel.LIGHTNING);
			Map<Integer, Vec3> pigs = new HashMap<>();
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				double[][] at = {{0, -70}, {-0.4, -76}, {0.4, -82}};
				for (double[] a : at) {
					var pig = EntityTypes.PIG.create(level, EntitySpawnReason.MOB_SUMMONED);
					pig.snapTo(o.getX() + 0.5 + a[0], o.getY(), o.getZ() + 0.5 + a[1], 0, 0);
					level.addFreshEntity(pig);
					pigs.put(pig.getId(), pig.position());
				}
				SuperSpeed.LAUNCHED.clear();
			});
			place(ctx, world, o, 0, 0, 0);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			go(ctx);
			double top = 0, minWaterY = 99, letGoZ = 0, stepUp = 0;
			float fovTop = 1;
			int frame = 0, waterSeen = 0;
			boolean released = false;
			int still = 0, t;
			for (t = 0; t < 260; t++) {
				ctx.waitTick();
				double[] s = state(ctx, o);
				top = Math.max(top, s[4]);
				if (s[2] < -121 && s[2] > -149) {
					minWaterY = Math.min(minWaterY, s[1]);
					if (s[6] > 0) waterSeen++;
				}
				if (t >= 14 && t % 2 == 0 && frame < 32) shot(ctx, String.format("clip_%02d", frame++));
				if (!released && s[7] > 0.97) {
					fovTop = Math.max(fovTop, ctx.computeOnClient(mc -> SuperSpeedClient.fov(1f)));
					double step = world.getServer().computeOnServer(sv -> me(sv).getAttributeValue(Attributes.STEP_HEIGHT));
					stepUp = Math.max(stepUp, step);
				}
				if (!released && s[2] < -200) {
					letGo(ctx);
					released = true;
					letGoZ = s[2];
				}
				if (released) {
					still = s[4] < 0.05 ? still + 1 : 0;
					if (still >= 3) break;
				}
			}
			double[] a = state(ctx, o);
			double stop = letGoZ - a[2];
			int capTicksA = ctx.computeOnClient(mc -> SuperSpeedClient.capTicks);
			log(String.format("run A lightning: top measured %.1f b/s, fov x%.2f, step %.2f, water ticks %d (lowest y %.2f), let go at z %.1f, stopped %.1f blocks on, %d ticks, chunk cap ticks %d",
					top, fovTop, stepUp, waterSeen, minWaterY, letGoZ, stop, t, capTicksA));
			List<String> flown = world.getServer().computeOnServer(sv -> {
				List<String> out = new ArrayList<>();
				for (int id : SuperSpeed.LAUNCHED) {
					Vec3 from = pigs.get(id);
					Entity e = me(sv).level().getEntity(id);
					if (from == null) continue;
					out.add(e == null ? "gone" : String.format("%.1f blocks, %.1f up", e.position().distanceTo(from), e.getY() - from.y));
				}
				return out;
			});
			log("pigs launched: " + flown);
			if (top < 50 || top > 63) throw new AssertionError("SUPERSPEED lightning's top measured " + top + " b/s, not 60");
			if (flown.isEmpty()) throw new AssertionError("SUPERSPEED no pig was sent flying");
			if (waterSeen == 0 || minWaterY < -0.35) throw new AssertionError("SUPERSPEED did not run across the water (ticks " + waterSeen + ", lowest " + minWaterY + ")");
			if (stop > 14 || stop < 0) throw new AssertionError("SUPERSPEED took " + stop + " blocks to stop from the top");
			if (fovTop < 1.12) throw new AssertionError("SUPERSPEED the view did not widen at the top (" + fovTop + ")");
			if (stepUp < 1.0) throw new AssertionError("SUPERSPEED no step-up at speed (" + stepUp + ")");
			off(ctx);

			// Run B: the same, into the wall with wall runs off; first person on the way. No sliding through it.
			ctx.runOnClient(mc -> SuperSpeedClient.numbers().set(SpeedNumbers.Feel.LIGHTNING, SpeedNumbers.WALL_FROM, SpeedNumbers.num(SpeedNumbers.WALL_FROM).max()));
			place(ctx, world, o, 0, 0, -205);
			camera(ctx, CameraType.FIRST_PERSON);
			go(ctx);
			boolean firstShot = false, backShot = false;
			double hitSpeed = 0, minZ = 0;
			for (t = 0; t < 200; t++) {
				ctx.waitTick();
				double[] s = state(ctx, o);
				minZ = Math.min(minZ, s[2]);
				if (s[2] > -296) hitSpeed = s[4];
				if (!firstShot && s[2] < -262) {
					shot(ctx, "lightning_first");
					firstShot = true;
					camera(ctx, CameraType.THIRD_PERSON_BACK);
				}
				if (!backShot && s[2] < -284) {
					shot(ctx, "lightning_back");
					backShot = true;
				}
				if (s[2] < -297.5 && s[4] < 0.05) break;
			}
			ctx.waitTicks(6);
			shot(ctx, "wall_stop");
			boolean clear = ctx.computeOnClient(mc -> mc.level.noCollision(mc.player));
			double[] b = state(ctx, o);
			log(String.format("run B wall stop: into the wall at %.1f b/s, deepest z %.2f (wall face at -299.5 from centre), stopped at z %.2f, clear of blocks %s", hitSpeed, minZ, b[2], clear));
			if (minZ < -299.25 || !clear) throw new AssertionError("SUPERSPEED went into the wall: z " + minZ + ", clear " + clear);
			off(ctx);

			// Run C: wall runs back on; up the wall and over the top.
			ctx.runOnClient(mc -> SuperSpeedClient.numbers().reset(SpeedNumbers.Feel.LIGHTNING, SpeedNumbers.WALL_FROM));
			place(ctx, world, o, 0, 0, -205);
			go(ctx);
			boolean wallShot = false, overTop = false;
			for (t = 0; t < 200; t++) {
				ctx.waitTick();
				double[] s = state(ctx, o);
				if (!wallShot && s[5] > 0 && s[1] > 3) {
					shot(ctx, "wall_run");
					wallShot = true;
				}
				if (s[5] == 0 && s[1] > 9.9 && s[2] < -301) {
					if (!overTop) {
						overTop = true;
						ctx.getInput().releaseKey(o -> o.keyUp);
					}
				}
				if (overTop && s[4] < 0.05) break;
			}
			shot(ctx, "wall_top");
			double climbed = ctx.computeOnClient(mc -> SuperSpeedClient.wallClimbed);
			int wallRuns = ctx.computeOnClient(mc -> SuperSpeedClient.wallRuns);
			double[] c = state(ctx, o);
			log(String.format("run C wall run: %d wall run(s), climbed %.1f blocks, over the top %s, now at y %.2f z %.1f", wallRuns, climbed, overTop, c[1], c[2]));
			if (wallRuns == 0 || climbed < 3) throw new AssertionError("SUPERSPEED no run up the wall (runs " + wallRuns + ", climbed " + climbed + ")");
			off(ctx);

			// The feels: Shift + a tap of C, standing still; no crouch from that Shift.
			place(ctx, world, o, 0, 0, 0);
			camera(ctx, CameraType.FIRST_PERSON);
			SpeedNumbers.Feel[] want = {SpeedNumbers.Feel.TIME_SLOW, SpeedNumbers.Feel.SMOOTH};
			for (SpeedNumbers.Feel f : want) {
				ctx.getInput().holdKey(o -> LanternShift.key());
				ctx.waitTicks(2);
				ctx.getInput().pressKey(o -> SuperSpeedClient.key());
				ctx.waitTicks(3);
				ctx.getInput().releaseKey(o -> LanternShift.key());
				ctx.waitTicks(3);
				SpeedNumbers.Feel now = ctx.computeOnClient(mc -> SuperSpeedClient.feel());
				if (now != f) throw new AssertionError("SUPERSPEED Shift + C gave " + now + ", not " + f);
				if (ctx.computeOnClient(mc -> LanternShift.crouched())) throw new AssertionError("SUPERSPEED Shift + C also crouched");
				if (ctx.computeOnClient(mc -> SuperSpeedClient.on())) throw new AssertionError("SUPERSPEED Shift + C turned it on");
			}
			shot(ctx, "feel_switch");

			// Run D, smooth: through the water, then Shift at speed: a skid stop.
			go(ctx);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			double topD = 0, shiftZ = 0;
			boolean thirdD = false, firstD = false, skidding = false;
			for (t = 0; t < 240; t++) {
				ctx.waitTick();
				double[] s = state(ctx, o);
				topD = Math.max(topD, s[4]);
				if (!thirdD && s[2] < -80) {
					shot(ctx, "smooth_back");
					thirdD = true;
					camera(ctx, CameraType.FIRST_PERSON);
				}
				if (!firstD && s[2] < -130) {
					shot(ctx, "smooth_water_first");
					firstD = true;
					camera(ctx, CameraType.THIRD_PERSON_BACK);
				}
				if (!skidding && s[2] < -175) {
					skidding = true;
					shiftZ = s[2];
					ctx.getInput().holdKey(o -> LanternShift.key());
					ctx.waitTicks(2);
					shot(ctx, "skid");
				}
				if (skidding && s[4] < 0.05 && t > 5) break;
			}
			ctx.getInput().releaseKey(o -> LanternShift.key());
			double[] d = state(ctx, o);
			int skids = ctx.computeOnClient(mc -> SuperSpeedClient.skids);
			log(String.format("run D smooth: top measured %.1f b/s of 30, skid from z %.1f stopped %.1f blocks on (%d skid)", topD, shiftZ, shiftZ - d[2], skids));
			if (topD < 25 || topD > 32) throw new AssertionError("SUPERSPEED smooth's top measured " + topD + " b/s, not 30");
			if (shiftZ - d[2] > 10) throw new AssertionError("SUPERSPEED the skid took " + (shiftZ - d[2]) + " blocks to stop");
			if (skids == 0) throw new AssertionError("SUPERSPEED Shift at speed did not skid");
			off(ctx);

			// Run E, time-slow: two penned pigs beside the runway, one near, one far; the near one's time slows.
			feel(ctx, SpeedNumbers.Feel.TIME_SLOW);
			int[] pen = new int[2];
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				pen[0] = penned(level, o, 8, -100).getId();
				pen[1] = penned(level, o, 60, -100).getId();
			});
			place(ctx, world, o, 0, 0, 0);
			camera(ctx, CameraType.FIRST_PERSON);
			go(ctx);
			int[] before = null;
			int measureFrom = -1, fields = 0, periodTop = 1;
			boolean shotE = false, thirdE = false;
			for (t = 0; t < 260; t++) {
				ctx.waitTick();
				double[] s = state(ctx, o);
				periodTop = Math.max(periodTop, (int) s[8]);
				if (before == null && s[2] < -66 && s[8] > 1) {
					before = world.getServer().computeOnServer(sv -> new int[] {me(sv).level().getEntity(pen[0]).tickCount, me(sv).level().getEntity(pen[1]).tickCount});
					measureFrom = t;
				}
				if (before != null && t < measureFrom + 20) fields = Math.max(fields, world.getServer().computeOnServer(sv -> SpeedFields.server().size()));
				if (!shotE && s[2] < -88) {
					shot(ctx, "timeslow_first");
					shotE = true;
					camera(ctx, CameraType.THIRD_PERSON_BACK);
				}
				if (!thirdE && s[2] < -104) {
					shot(ctx, "timeslow_back");
					thirdE = true;
				}
				if (before != null && t == measureFrom + 20) break;
			}
			if (before == null) throw new AssertionError("SUPERSPEED the world never slowed (period " + periodTop + ")");
			int[] b0 = before;
			int[] grew = world.getServer().computeOnServer(sv -> new int[] {me(sv).level().getEntity(pen[0]).tickCount - b0[0], me(sv).level().getEntity(pen[1]).tickCount - b0[1]});
			log(String.format("run E time-slow: world 1 tick in %d at the top; over 20 ticks the near pig lived %d, the far one %d; %d slow field(s) on the server", periodTop, grew[0], grew[1], fields));
			if (grew[1] < 15 || grew[0] > grew[1] * 0.6) throw new AssertionError("SUPERSPEED the world did not slow round the runner (near " + grew[0] + ", far " + grew[1] + ")");
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.waitTicks(30);
			off(ctx);
			feel(ctx, SpeedNumbers.Feel.LIGHTNING);
		}

		// How far and how fast chunk loading holds: a straight run north over fresh terrain (a normal world), the runway laid
		// only in chunks the server has loaded; at the lightning feel's 60 b/s, then at the slider's 120.
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261216");
			s.setAllowCommands(true);
		}).create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode survival @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false",
					"time set 5000", "effect give @a resistance infinite 10 true", "effect give @a saturation infinite 10 true"))
				server.runCommand(c);
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(12);
				mc.options.broadcastOptions();
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
			});
			ctx.waitTicks(40);
			BlockPos[] start = new BlockPos[1];
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				start[0] = p.blockPosition().atY(210);
				ring(p);
				ServerLevel level = p.level();
				for (int z = 8; z >= -24; z--) for (int x = -3; x <= 3; x++) {
					level.setBlock(start[0].offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
					for (int y = 0; y < 5; y++) level.setBlock(start[0].offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
				}
				paveX = start[0].getX();
				paveY = start[0].getY();
				paveZ = start[0].getZ() - 25;
				paveRows = 0;
				paveLevel = level;
			});
			place(ctx, world, start[0], 0, 0, 4);
			ctx.waitTicks(60);
			feel(ctx, SpeedNumbers.Feel.LIGHTNING);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			int[] tops = {60, 120};
			for (int i = 0; i < tops.length; i++) {
				int topSpeed = tops[i];
				ctx.runOnClient(mc -> SuperSpeedClient.numbers().set(SpeedNumbers.Feel.LIGHTNING, SpeedNumbers.TOP, topSpeed));
				SuperSpeed.ticketsAhead = 0;
				double z0 = state(ctx, start[0])[2];
				go(ctx);
				long t0 = System.nanoTime();
				int ticks = 300;
				double fastest = 0;
				for (int t = 0; t < ticks; t++) {
					ctx.waitTick();
					if (t % 10 == 0) fastest = Math.max(fastest, state(ctx, start[0])[4]);
					if (t == 150) shot(ctx, "chunks_" + topSpeed);
				}
				double secs = (System.nanoTime() - t0) / 1e9;
				double[] s = state(ctx, start[0]);
				double dist = z0 - s[2];
				int capTicks = ctx.computeOnClient(mc -> SuperSpeedClient.capTicks), runTicks = ctx.computeOnClient(mc -> SuperSpeedClient.runTicks);
				double slowest = ctx.computeOnClient(mc -> SuperSpeedClient.slowestCap);
				log(String.format("chunk hold at %d b/s: %.0f blocks in %d ticks (%.1f b/s a game second, %.1f a real second over %.1f s); held back by unloaded chunks %d of %d ticks (slowest cap %.1f b/s); fastest %.1f; server tickets ahead %d; rows laid %d, runway ready %.0f blocks ahead; %d chunks loaded; y %.1f",
						topSpeed, dist, ticks, dist / (ticks / 20.0), dist / secs, secs, capTicks, runTicks, slowest == Double.POSITIVE_INFINITY ? -1 : slowest, fastest,
						SuperSpeed.ticketsAhead, paveRows, start[0].getZ() + 0.5 + s[2] - paveZ, server.computeOnServer(sv -> sv.overworld().getChunkSource().getLoadedChunksCount()), s[1]));
				if (dist < 300) throw new AssertionError("SUPERSPEED the long run at " + topSpeed + " b/s covered only " + dist + " blocks");
				letGo(ctx);
				ctx.waitTicks(20);
				ctx.runOnClient(mc -> SuperSpeedClient.set(false));
				ctx.waitTicks(10);
			}
			paveLevel = null;
			ctx.runOnClient(mc -> SuperSpeedClient.numbers().reset(SpeedNumbers.Feel.LIGHTNING, SpeedNumbers.TOP));
		}
	}
}
