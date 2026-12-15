package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.CityLife;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.CitySites;
import com.sparky.lanternring.cities.CitySites.City;
import com.sparky.lanternring.cities.CityStamp;
import com.sparky.lanternring.cities.Plot;
import com.sparky.lanternring.cities.Townsman;
import com.sparky.lanternring.cities.Wonders;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * CITIES: one whole city that a normal world made by itself, with pictures from the game window, and a day with its people:
 * they open the stalls, buy, go home to bed; and the wizard, who is made a great one here, does his three things.
 */
public class CityShotsTest implements FabricClientGameTest {
	private City city;

	private void look(TestSingleplayerContext world, double x, double y, double z, double tx, double ty, double tz) {
		world.getServer().runOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			Vec3 from = new Vec3(city.x() + x, city.y() + y, city.z() + z), d = new Vec3(tx - x, ty - y, tz - z);
			p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
		});
	}

	private static void say(String s) {
		System.out.println("[CITIES] " + s);
	}

	private Town town(ServerLevel level) {
		return CityLife.town(level, city.key());
	}

	private String count(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Town t = town(server.overworld());
			if (t == null) return "no town";
			Map<String, Integer> by = new TreeMap<>();
			for (Townsman m : t.folk()) by.merge(m.role() + "/" + m.errand() + (m.isSleeping() ? " asleep" : ""), 1, Integer::sum);
			return t.folk().size() + " people " + by + " stock " + t.stock;
		});
	}

	private void until(ClientGameTestContext ctx, TestSingleplayerContext world, int ticks, String what, java.util.function.Predicate<ServerLevel> done) {
		for (int i = 0; i < ticks; i += 10) {
			ctx.waitTicks(10);
			if (world.getServer().computeOnServer(s -> done.test(s.overworld()))) {
				say(what + " after " + i + " ticks");
				return;
			}
		}
		say("NOT " + what + " in " + ticks + " ticks: " + count(world));
		bad.add(what);
	}

	private final List<String> bad = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		CityLife.testSkill = 3;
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
				long t0 = System.nanoTime();
				for (int r = 0; r <= 6; r++) for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
					if (Math.max(Math.abs(a), Math.abs(b)) != r) continue;
					City c = CitySites.in(level.getSeed(), a, b, ch.getGenerator(), ch.randomState(), level);
					if (c != null) all.add(c);
				}
				say(all.size() + " cities in 169 regions, " + all.stream().filter(City::cathedral).count() + " with a cathedral, looks " + all.stream().map(City::look).toList() + ", found in " + (System.nanoTime() - t0) / 1000000 + " ms");
				city = all.stream().filter(City::cathedral).findFirst().orElse(null);
			});
			if (city == null) throw new AssertionError("no city with a cathedral near the spawn");
			say("looking at " + city);
			look(world, 10, 75, 105, 0, 8, 0);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			until(ctx, world, 2400, "city peopled", l -> town(l) != null && town(l).folk().size() > 20);
			ctx.waitTicks(200);
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.takeScreenshot("city_air");
			look(world, -95, 34, 80, 0, 10, 0);
			ctx.waitTicks(40);
			ctx.takeScreenshot("city_far");
			server.runCommand("time set 3000");
			until(ctx, world, 3000, "stalls open", l -> town(l).stock.keySet().stream().filter(g -> town(l).selling(g)).count() >= 4);
			say(count(world));
			look(world, 9.5, 4.2, 5.5, -4, 1.4, -9);
			ctx.waitTicks(30);
			ctx.takeScreenshot("market");
			look(world, 8.5, 2.7, 3, 12.5, 1.6, -5);
			ctx.waitTicks(30);
			ctx.takeScreenshot("stalls");
			look(world, 9, 13, 14, 0, 19, -20);
			ctx.waitTicks(30);
			ctx.takeScreenshot("cathedral_front");
			look(world, 0, 4, -21, 0, 9, -48);
			ctx.waitTicks(30);
			ctx.takeScreenshot("cathedral_inside");
			int[] coins = {server.computeOnServer(s -> town(s.overworld()).folk().stream().filter(f -> f.role().equals("stall")).mapToInt(Townsman::coins).sum())};
			until(ctx, world, 3000, "something sold", l -> town(l).folk().stream().filter(f -> f.role().equals("stall")).mapToInt(Townsman::coins).sum() > coins[0] + 4);
			say(count(world));

			// The carriages, side by side on the road outside the south gate.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				int[] g = com.sparky.lanternring.cities.CityPlan.gate(city.seed(), city.plan(), 0);
				Set<Long> seen = new java.util.HashSet<>();
				BlockPos base = new BlockPos(city.x(), city.y() + 40, city.z());
				for (int x = -14; x <= 14; x++) for (int z = -8; z <= 8; z++) level.setBlock(base.offset(x, -1, z), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
				for (int i = 0; i < 80 && seen.size() < 5; i++) {
					var c = com.sparky.lanternring.carriage.Carriages.place(level, Vec3.atBottomCenterOf(base.offset(-10 + seen.size() * 5, 0, 0)), 0, true);
					if (c == null || seen.add(Math.floorMod(c.getUUID().getLeastSignificantBits(), 5L))) continue;
					c.getPassengers().forEach(net.minecraft.world.entity.Entity::discard);
					c.discard();
				}
				say("carriage kinds placed: " + seen.size() + " gate " + g[0]);
			});
			look(world, 7, 46, 15, -1, 40.5, 0);
			ctx.waitTicks(25);
			ctx.takeScreenshot("carriages");
			server.runOnServer(s -> {
				for (int x = -14; x <= 14; x++) for (int z = -8; z <= 8; z++) s.overworld().removeBlock(new BlockPos(city.x() + x, city.y() + 39, city.z() + z), false);
				for (var e : s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(city.x() - 20, city.y() + 30, city.z() - 20, city.x() + 20, city.y() + 50, city.z() + 20))) if (!(e instanceof ServerPlayer)) e.discard();
			});

			// The well: any day whose turn it is.
			server.runOnServer(s -> {
				long day = 1;
				while (Math.floorMod(day * 31 + city.seed(), 3) != 0) day++;
				s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "time set " + (day * 24000 + 4510));
			});
			look(world, 4, 13, 36, -3, 20, -8);
			until(ctx, world, 1400, "a whale out of the well", l -> Wonders.whales > 0);
			for (int i = 0; i < 5; i++) {
				ctx.waitTicks(i == 0 ? 45 : 85);
				ctx.takeScreenshot("whale_" + i);
			}

			// Damage, and who puts it right.
			server.runCommand("time set 6000");
			BlockPos hit = server.computeOnServer(s -> {
				Plot.Spot w = town(s.overworld()).built.plan.plot.spots.stream().filter(q -> q.kind().equals("counter") && Math.hypot(q.x(), q.z()) < 45).findFirst().orElseThrow();
				BlockPos p = town(s.overworld()).pos(w).above(3);
				for (int i = 0; i < 3; i++) s.overworld().explode(null, p.getX() + i, p.getY() + i, p.getZ(), 6, Level.ExplosionInteraction.TNT);
				return p;
			});
			look(world, hit.getX() - city.x() + 2, 13, hit.getZ() - city.z() - 17, hit.getX() - city.x(), 5, hit.getZ() - city.z());
			ctx.waitTicks(60);
			ctx.takeScreenshot("broken");
			int before = server.computeOnServer(s -> holes(s.overworld(), hit));
			until(ctx, world, 3600, "the wizard at the damage", l -> Wonders.mends > 0);
			ctx.waitTicks(50);
			ctx.takeScreenshot("mending");
			ctx.waitTicks(420);
			ctx.takeScreenshot("mended");
			int after = server.computeOnServer(s -> holes(s.overworld(), hit));
			say("holes " + before + " -> " + after);
			if (before < 12 || after > before / 5) bad.add("mended, holes " + before + " -> " + after);

			// Dusk.
			server.runCommand("time set 11310");
			look(world, 12, 46, 70, 0, 4, 0);
			until(ctx, world, 1400, "the lamps", l -> Wonders.waves > 0);
			ctx.waitTicks(45);
			ctx.takeScreenshot("lamps_wave");
			ctx.waitTicks(120);
			server.runCommand("time set 13600");
			until(ctx, world, 2400, "most asleep", l -> town(l).folk().stream().filter(Townsman::isSleeping).count() * 10 >= town(l).folk().size() * 7);
			say(count(world));
			ctx.takeScreenshot("city_night");
			look(world, 2, 3.2, 20, 0, 9, -14);
			ctx.waitTicks(40);
			ctx.takeScreenshot("street_night");
			long open = server.computeOnServer(s -> town(s.overworld()).stock.keySet().stream().filter(g -> town(s.overworld()).selling(g)).count());
			if (open > 0) bad.add("stalls shut at night, " + open + " open");
		} finally {
			CityLife.testSkill = -1;
		}
		if (!bad.isEmpty()) throw new AssertionError("did not happen: " + bad);
	}

	private int holes(ServerLevel level, BlockPos at) {
		CityStamp.Built b = town(level).built;
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-12, -4, -12), at.offset(12, 14, 12))) {
			var want = b.want(p.getX(), p.getY(), p.getZ());
			if (want != null && want.isSolidRender() && level.getBlockState(p).isAir()) n++;
		}
		return n;
	}
}
