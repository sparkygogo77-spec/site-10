package com.sparky.lanternring.testview;

import com.google.gson.GsonBuilder;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.MoveGrace;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.zombies.Guns;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🌐 MPSYNC: the two-player run (agents/testview/mp2.mjs). A dedicated server started with
 * {@code -Dlanternring.mpScenario=all} waits for two real clients, then plays them through the scenes J asked for:
 * fly together, each fires a power the other sees, shoot each other's target, a moon trip at once, one leaves in the
 * middle of a power. Every scene asks both clients for a picture ("[mpshot] name" in their chat, see client MpShots),
 * every check goes into {@code mp-result.json} in the server's folder, and the server stops when the last scene ends.
 */
public final class MpScenarios {
	private record Step(int at, String name, Runnable run) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static final Map<String, String> CHECKS = new LinkedHashMap<>();
	private static int start = -1, failed;
	private static ServerPlayer a, b;
	private static Mob targetA, targetB;

	private MpScenarios() {
	}

	public static void register() {
		String want = System.getProperty("lanternring.mpScenario", "");
		if (want.isEmpty()) return;
		ServerTickEvents.END_SERVER_TICK.register(MpScenarios::tick);
	}

	private static void check(String what, boolean ok, String detail) {
		CHECKS.put(what, (ok ? "pass" : "FAIL") + (detail.isEmpty() ? "" : ": " + detail));
		if (!ok) failed++;
		LanternRing.LOGGER.info("[mp2] {} {} {}", ok ? "PASS" : "FAIL", what, detail);
	}

	private static void shot(String name) {
		for (ServerPlayer p : List.of(a, b)) if (!p.hasDisconnected()) p.sendSystemMessage(Component.literal("[mpshot] " + name));
	}

	private static void at(int tick, String name, Runnable run) {
		STEPS.add(new Step(tick, name, run));
	}

	private static void tick(MinecraftServer server) {
		if (start < 0) {
			List<ServerPlayer> ps = server.getPlayerList().getPlayers();
			if (ps.size() < 2) return;
			a = ps.get(0);
			b = ps.get(1);
			start = server.getTickCount() + 100;   // let both clients finish loading the world
			plan(server);
			return;
		}
		int t = server.getTickCount() - start;
		for (Step s : STEPS) {
			if (s.at != t) continue;
			try {
				s.run.run();
			} catch (RuntimeException e) {
				check(s.name, false, "threw " + e);
			}
		}
		if (t == STEPS.get(STEPS.size() - 1).at + 1) finish(server);
	}

	private static void ring(ServerPlayer p) {
		ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
		PowerRingItem.setCharge(ring, PowerRingItem.MAX_CHARGE);
		p.getInventory().setItem(0, ring);
		p.getInventory().setSelectedSlot(0);
	}

	private static boolean sees(ServerPlayer viewer, net.minecraft.world.entity.Entity e) {
		return PlayerLookup.tracking(e).contains(viewer);
	}

	private static void plan(MinecraftServer server) {
		ServerLevel level = server.overworld();
		BlockPos base = new BlockPos(0, 120, 0);
		for (int x = -12; x <= 12; x++) for (int z = -12; z <= 30; z++) level.setBlock(base.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
		Vec3 o = Vec3.atBottomCenterOf(base);

		at(0, "setup", () -> {
			for (ServerPlayer p : List.of(a, b)) {
				p.setGameMode(GameType.SURVIVAL);
				ring(p);
			}
			a.teleportTo(level, o.x - 2, o.y, o.z, java.util.Set.of(), 0, 0, true);
			b.teleportTo(level, o.x + 2, o.y, o.z, java.util.Set.of(), 0, 0, true);
			check("both joined", a.connection != null && b.connection != null, a.getPlainTextName() + " and " + b.getPlainTextName());
		});

		// 1. Fly together: the server carries both 60 blocks up and forward at once, faster than walking.
		for (int i = 0; i <= 60; i++) {
			int k = i;
			at(20 + i, "fly", () -> {
				for (ServerPlayer p : List.of(a, b)) {
					MoveGrace.give(p, 40);
					p.getAbilities().mayfly = true;
					p.getAbilities().flying = true;
					p.onUpdateAbilities();
					double side = p == a ? -2 : 2;
					p.teleportTo(level, o.x + side, o.y + k * 0.6, o.z + k * 0.8, java.util.Set.of(), 180, 10, true);
				}
			});
		}
		at(60, "fly", () -> shot("fly_together"));
		at(82, "fly", () -> check("fly: each sees the other in the air", sees(a, b) && sees(b, a), "a at " + a.blockPosition() + ", b at " + b.blockPosition()));
		at(84, "fly", () -> check("fly: nobody was kicked", !a.hasDisconnected() && !b.hasDisconnected(), ""));
		at(90, "land", () -> {
			for (ServerPlayer p : List.of(a, b)) {
				p.getAbilities().flying = false;
				p.getAbilities().mayfly = false;
				p.onUpdateAbilities();
			}
			a.teleportTo(level, o.x - 2, o.y, o.z, java.util.Set.of(), 0, 0, true);
			b.teleportTo(level, o.x + 2, o.y, o.z + 4, java.util.Set.of(), 180, 0, true);
		});

		// 2. Each fires a power the other sees: a beam each way, then a bridge.
		at(120, "powers", () -> {
			boolean one = RingPowers.beam(level, a, false), two = RingPowers.beam(level, b, false);
			check("powers: both beams fired", one && two, "a " + one + ", b " + two);
			shot("powers_beams");
		});
		at(140, "powers", () -> {
			// A wall from a and a blast drill from b: powers the server sets off without a held click (a bridge needs a gap to span).
			boolean one = RingPowers.activate(RingMode.WALL, level, a), two = RingPowers.activate(RingMode.BLAST, level, b);
			check("powers: a's wall and b's blast", one && two, "wall " + one + ", blast " + two);
			shot("powers_wall_blast");
		});
		at(150, "powers", () -> {
			List<net.minecraft.world.entity.Entity> near = level.getEntities(a, a.getBoundingBox().inflate(40), e -> !(e instanceof ServerPlayer));
			long seen = near.stream().filter(e -> sees(b, e)).count();
			check("powers: b is sent what a's powers made", near.isEmpty() || seen > 0, seen + " of " + near.size() + " things near a are sent to b");
		});

		// 3. Shoot each other's target: a husk beside each, each shoots the other's.
		at(180, "shoot", () -> {
			// Past the wall a raised in the last scene, so it stands behind them.
			a.teleportTo(level, o.x - 2, o.y, o.z + 12, java.util.Set.of(), 0, 0, true);
			b.teleportTo(level, o.x + 2, o.y, o.z + 12, java.util.Set.of(), 0, 0, true);
			targetA = husk(level, o.add(-2, 0, 22));
			targetB = husk(level, o.add(2, 0, 22));
		});
		at(200, "shoot", () -> {
			fire(level, a, targetB);
			fire(level, b, targetA);
			shot("shoot_targets");
		});
		at(205, "shoot", () -> {
			check("shoot: a hit b's target", hurt(targetB), "health " + targetB.getHealth() + " alive " + targetB.isAlive());
			check("shoot: b hit a's target", hurt(targetA), "health " + targetA.getHealth() + " alive " + targetA.isAlive());
			check("shoot: both see both targets", sees(a, targetB) && sees(b, targetA), "");
			targetA.discard();
			targetB.discard();
		});

		// 4. Moon trip at once.
		at(220, "moon", () -> {
			MoonTrips.start(a);
			MoonTrips.start(b);
		});
		at(240, "moon", () -> {
			boolean both = MoonTrips.travelling(a) && MoonTrips.travelling(b);
			check("moon: both on the trip", both || server.getLevel(com.sparky.lanternring.moon.MoonWorld.MOON) == null,
					"a " + MoonTrips.travelling(a) + ", b " + MoonTrips.travelling(b));
			shot("moon_trip");
		});
		at(300, "moon", () -> check("moon: nobody was kicked on the way", !a.hasDisconnected() && !b.hasDisconnected(), ""));

		// 🔬 LABFIX: the labs on a server, for every player: both hold a gun and open B, then the ring and H; a gives his gun a
		// camo from the lab and the server keeps it.
		at(320, "labs", () -> {
			a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Guns.stack("five_seven"));
			b.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Guns.stack("deagle"));
		});
		at(326, "labs", () -> {
			for (ServerPlayer p : List.of(a, b)) p.sendSystemMessage(Component.literal("[mplab] b"));
		});
		at(334, "labs", () -> {
			com.sparky.lanternring.gunbench.BenchNet.act(a, new com.sparky.lanternring.gunbench.BenchNet.Act(net.minecraft.core.BlockPos.ZERO, true, "look:" + com.sparky.lanternring.gunbench.GunLooks.CAMO, "tiger"));
			shot("lab_b");
		});
		at(340, "labs", () -> {
			String camo = com.sparky.lanternring.gunbench.GunBuild.of(a.getMainHandItem()).parts().getOrDefault(com.sparky.lanternring.gunbench.GunLooks.CAMO, "");
			check("labs: a's camo from the B lab stays on his gun on the server", camo.equals("tiger"), "camo " + camo);
			for (ServerPlayer p : List.of(a, b)) {
				p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.sparky.lanternring.ModRegistry.POWER_RING));
				p.sendSystemMessage(Component.literal("[mplab] h"));
			}
		});
		at(350, "labs", () -> shot("lab_h"));
		at(356, "labs", () -> {
			for (ServerPlayer p : List.of(a, b)) p.sendSystemMessage(Component.literal("[mplab] shut"));
			check("labs: nobody was kicked", !a.hasDisconnected() && !b.hasDisconnected(), "");
		});

		// 5. One leaves in the middle of a power: a lasso and a beam out, then a is dropped; the server and b carry on.
		at(380, "drop", () -> {
			for (ServerPlayer p : List.of(a, b)) {
				if (MoonTrips.travelling(p)) p.teleportTo(level, o.x, o.y, o.z, java.util.Set.of(), 0, 0, true);
			}
		});
		at(400, "drop", () -> {
			RingPowers.activate(RingMode.WALL, level, a);
			RingPowers.beam(level, a, true);
			MoveGrace.give(a);
			a.connection.disconnect(Component.literal("MPSYNC: dropped in the middle of a power"));
		});
		at(440, "drop", () -> {
			check("drop: b is still on", !b.hasDisconnected(), "");
			check("drop: a's move grace is gone", !MoveGrace.active(a), "");
			check("drop: the server still ticks", server.isRunning(), "");
			shot("after_drop");
		});
		at(460, "end", () -> {
		});
	}

	private static Mob husk(ServerLevel level, Vec3 at) {
		Mob m = EntityTypes.HUSK.create(level, EntitySpawnReason.MOB_SUMMONED);
		m.snapTo(at.x, at.y, at.z, 180, 0);
		m.setNoAi(true);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
	}

	private static void fire(ServerLevel level, ServerPlayer p, LivingEntity at) {
		Vec3 from = p.getEyePosition(), to = at.position().add(0, at.getBbHeight() * 0.6, 0);
		Ballistics.fire(level, p, Guns.byId(Guns.M1911), false, 1, from, to.subtract(from).normalize());
	}

	private static boolean hurt(LivingEntity e) {
		return !e.isAlive() || e.getHealth() < e.getMaxHealth();
	}

	private static void finish(MinecraftServer server) {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("passed", failed == 0);
		out.put("failed", failed);
		out.put("checks", CHECKS);
		try {
			Files.writeString(FabricLoader.getInstance().getGameDir().resolve("mp-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(out));
		} catch (Exception e) {
			LanternRing.LOGGER.warn("[mp2] result not written: {}", e.toString());
		}
		LanternRing.LOGGER.info("[mp2] DONE {} check(s) failed", failed);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(Component.literal("[mpdone]"));
		server.halt(false);
	}
}
