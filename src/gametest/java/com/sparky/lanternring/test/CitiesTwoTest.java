package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.CityLife;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.CitySites;
import com.sparky.lanternring.cities.CitySites.City;
import com.sparky.lanternring.cities.Plot;
import com.sparky.lanternring.cities.Townsman;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.phys.Vec3;

/**
 * CITIES2: cities a normal world made by itself, on their own land. The richest one near the spawn from the air, its towers
 * and its covered bridges from the street and from on top; a poor one beside it. Then an iron golem is turned on the rich
 * town by day: the bell goes, the townsfolk arm, ring it, shoot from the towers and bridges, and bring it down.
 */
public class CitiesTwoTest implements FabricClientGameTest {
	private City city;
	private City poor;
	private final List<String> bad = new ArrayList<>();

	private static void say(String s) {
		System.out.println("[CITIES2] " + s);
	}

	/** Puts the camera at a place in the world, looking at another. */
	private void eye(TestSingleplayerContext world, Vec3 from, Vec3 at) {
		world.getServer().runOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			Vec3 d = at.subtract(from);
			p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
		});
	}

	private Vec3 rel(City c, double x, double y, double z) {
		return new Vec3(c.x() + x, c.y() + y, c.z() + z);
	}

	private Town town(ServerLevel level) {
		return CityLife.town(level, city.key());
	}

	private void until(ClientGameTestContext ctx, TestSingleplayerContext world, int ticks, String what, java.util.function.Predicate<ServerLevel> done) {
		for (int i = 0; i < ticks; i += 10) {
			ctx.waitTicks(10);
			if (world.getServer().computeOnServer(s -> done.test(s.overworld()))) {
				say(what + " after " + i + " ticks");
				return;
			}
		}
		say("NOT " + what + " in " + ticks + " ticks");
		bad.add(what);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(16);
			mc.options.simulationDistance().set(12);
		});
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261214");
			s.setAllowCommands(true);
		}).create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode spectator @a", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "gamerule advance_weather false", "time set 1500", "weather clear")) server.runCommand(c);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				var ch = level.getChunkSource();
				List<City> all = new ArrayList<>();
				for (int r = 0; r <= 6; r++) for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
					if (Math.max(Math.abs(a), Math.abs(b)) != r) continue;
					City c = CitySites.in(level.getSeed(), a, b, ch.getGenerator(), ch.randomState(), level);
					if (c != null) all.add(c);
				}
				TreeMap<Integer, Integer> ranks = new TreeMap<>();
				for (City c : all) ranks.merge(c.rank(), 1, Integer::sum);
				say(all.size() + " cities, by rank " + ranks);
				// The richest near the spawn, and of those the one on the most uneven land.
				city = all.stream().max(Comparator.comparingInt((City c) -> c.rank() * 100 + spread(c)).thenComparingInt(c -> -Math.abs(c.x()) - Math.abs(c.z()))).orElse(null);
				poor = all.stream().filter(c -> c.rank() == 0).min(Comparator.comparingInt(c -> Math.abs(c.x()) + Math.abs(c.z()))).orElse(null);
			});
			if (city == null) throw new AssertionError("no city near the spawn");
			say("rich: " + city.x() + "," + city.y() + "," + city.z() + " rank " + city.rank() + " plan " + city.plan() + " land spread " + spread(city) + (poor != null ? "; poor: " + poor.x() + "," + poor.z() : "; no poor town near"));

			eye(world, rel(city, 30, 80, 115), rel(city, 0, 4, 0));
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			until(ctx, world, 2400, "city peopled", l -> town(l) != null && town(l).folk().size() > 20);
			ctx.waitTicks(200);
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.takeScreenshot("rich_air");
			eye(world, rel(city, -110, 30, 70), rel(city, 0, 6, 0));
			ctx.waitTicks(60);
			ctx.takeScreenshot("rich_far");
			String counts = server.computeOnServer(s -> {
				Town t = town(s.overworld());
				return "bridges " + t.kind("walk").size() + ", posts " + t.kind("post").size() + ", people " + t.folk().size() + ", rank " + t.rank;
			});
			say(counts);

			// A covered bridge: from the street under it, then standing on it.
			Plot.Spot walk = server.computeOnServer(s -> town(s.overworld()).kind("walk").stream().min(Comparator.comparingDouble(w -> Math.hypot(w.x(), w.z()))).orElse(null));
			if (walk != null) {
				BlockPos w = server.computeOnServer(s -> town(s.overworld()).pos(walk));
				Vec3 on = Vec3.atBottomCenterOf(w);
				boolean ns = walk.yaw() == 90;
				eye(world, on.add(ns ? 9 : 2.5, -3.2, ns ? 2.5 : 9), on.add(0, 1, 0));
				ctx.waitTicks(40);
				ctx.takeScreenshot("bridge_street");
				eye(world, on.add(0, 1.62, 0).add(ns ? 0 : 0, 0, 0), on.add(ns ? 0 : 0, 0.5, 0).add(ns ? 0 : 6, 0, ns ? 6 : 0));
				ctx.waitTicks(30);
				ctx.takeScreenshot("bridge_on");
			} else bad.add("no bridge in the rich town");

			// A tower, from its fighting top over the town.
			Plot.Spot post = server.computeOnServer(s -> town(s.overworld()).kind("post").stream().filter(p -> Math.abs(p.x()) > 50 || Math.abs(p.z()) > 50).findFirst().orElse(null));
			if (post != null) {
				Vec3 top = Vec3.atBottomCenterOf(server.computeOnServer(s -> town(s.overworld()).pos(post)));
				eye(world, top.add(0, 1.62, 0), rel(city, 0, 4, 0));
				ctx.waitTicks(40);
				ctx.takeScreenshot("tower_top");
				Vec3 out = top.subtract(rel(city, 0, top.y - city.y(), 0)).normalize();
				eye(world, top.add(out.scale(-22)).add(0, 4, 0), top.add(0, -8, 0));
				ctx.waitTicks(30);
				ctx.takeScreenshot("tower");
			}
			// Low across the town, to see the streets climb.
			eye(world, rel(city, 70, 14, -70), rel(city, -20, 2, 20));
			ctx.waitTicks(30);
			ctx.takeScreenshot("levels");

			// The golem.
			server.runCommand("time set 6000");
			ctx.waitTicks(100);
			int golem = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				Town t = town(level);
				Plot.Spot well = t.kind("well").get(0);
				BlockPos at = t.pos(well).south(9).east(6);
				at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
				IronGolem g = EntityTypes.IRON_GOLEM.create(level, EntitySpawnReason.MOB_SUMMONED);
				g.snapTo(Vec3.atBottomCenterOf(at), 0, 0);
				level.addFreshEntity(g);
				Townsman near = t.folk().stream().min(Comparator.comparingDouble(f -> f.distanceToSqr(g))).orElseThrow();
				g.setTarget(near);
				say("golem at " + at + ", set on a " + near.role() + " " + Math.round(Math.sqrt(near.distanceToSqr(g))) + " blocks off");
				return g.getId();
			});
			until(ctx, world, 300, "the bell", l -> town(l).alarm);
			int[] shot = {0};
			long t0 = System.currentTimeMillis();
			for (int i = 0; i < 300; i++) {
				ctx.waitTicks(10);
				String state = server.computeOnServer(s -> {
					ServerLevel level = s.overworld();
					var g = level.getEntity(golem);
					Town t = town(level);
					if (!(g instanceof IronGolem ig) || !ig.isAlive()) return "dead";
					long armed = t.folk().stream().filter(Townsman::armed).count();
					return Math.round(ig.getHealth()) + " hp, " + armed + " armed, " + t.folk().size() + " people, call: " + t.lastCall() + " @" + ig.blockPosition().getX() + "," + ig.blockPosition().getY() + "," + ig.blockPosition().getZ();
				});
				if (i % 6 == 0) say("fight t+" + i * 10 + ": " + state);
				if (state.equals("dead")) {
					say("the golem is down after " + i * 10 + " ticks");
					break;
				}
				if (i == 299) bad.add("the golem still stands: " + state);
				if (i % 3 == 1 && shot[0] < 6) {
					Vec3 g = server.computeOnServer(s -> s.overworld().getEntity(golem).position());
					Vec3 from = g.add(7, 11, 6);
					eye(world, from, g.add(0, 1.2, 0));
					ctx.waitTicks(3);
					ctx.takeScreenshot("golem_" + shot[0]++);
				}
			}
			say("fight took " + (System.currentTimeMillis() - t0) / 1000 + " s real");
			String after = server.computeOnServer(s -> {
				Town t = town(s.overworld());
				long thinking = t.folk().stream().filter(f -> !f.thought().isEmpty()).count();
				return t.folk().size() + " people left, " + thinking + " with a thought, e.g. \"" + t.folk().stream().map(Townsman::thought).filter(x -> !x.isEmpty()).findFirst().orElse("") + "\"";
			});
			say(after);
			until(ctx, world, 400, "bell stops", l -> !town(l).alarm);

			if (poor != null) {
				eye(world, rel(poor, 30, 70, 105), rel(poor, 0, 4, 0));
				ctx.waitTicks(200);
				world.getConnection().waitForChunksRender(false, 2400);
				ctx.takeScreenshot("poor_air");
			}
		}
		if (!bad.isEmpty()) throw new AssertionError("did not happen: " + bad);
	}

	private static int spread(City c) {
		if (c.lift() == null) return 0;
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int v : c.lift()) {
			lo = Math.min(lo, v);
			hi = Math.max(hi, v);
		}
		return Math.min(30, hi - lo);
	}
}
