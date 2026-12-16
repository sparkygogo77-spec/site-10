package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.CityLife;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.CitySites;
import com.sparky.lanternring.cities.CitySites.City;
import com.sparky.lanternring.cities.Townsman;
import com.sparky.lanternring.siege.Siege;
import com.sparky.lanternring.siege.SiegeBrute;
import com.sparky.lanternring.siege.SiegeNights;
import com.sparky.lanternring.siege.SiegeRam;
import com.sparky.lanternring.siege.SiegeRunner;
import com.sparky.lanternring.siege.SiegeSettings;
import com.sparky.lanternring.siege.SiegeWalker;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🏰 SIEGENIGHT: pictures from the game window of a real city's siege night, the rich city of seed 20261214, with a second
 * player (Kai) on the wall beside you: the red sky at dusk, the horde coming over the fields, ladders on the wall, the ram at
 * the gate, a Dread Runner crouched to leap, the brute's tell, the guards with their guns, and the city burning when it falls.
 */
public class SiegeShotsTest implements FabricClientGameTest {
	private City city;
	private UUID kai;
	private final List<String> missed = new ArrayList<>();

	private static void say(String s) {
		System.out.println("[SIEGE] " + s);
	}

	private Town town(ServerLevel level) {
		return CityLife.town(level, city.key());
	}

	private @org.jetbrains.annotations.Nullable Siege siege(ServerLevel level) {
		return Siege.at(level, city.key());
	}

	/** Puts the camera (the player, flying) at a place, looking at another, both absolute. */
	private void look(TestSingleplayerContext world, Vec3 from, Vec3 at) {
		world.getServer().runOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			// Never inside the ground or a wall: up to clear air over whatever stands there.
			int top = 0;
			for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) top = Math.max(top, p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(from.x) + a, (int) Math.floor(from.z) + b));
			Vec3 eye = new Vec3(from.x, Math.max(from.y, top + 1.9), from.z);
			Vec3 d = at.subtract(eye);
			p.teleportTo(p.level(), eye.x, eye.y - 1.62, eye.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
		});
	}

	/** Waits (up to {@code ticks}) for something of the horde to show, then frames it from {@code back} away and {@code up} above. */
	private boolean frame(ClientGameTestContext ctx, TestSingleplayerContext world, int ticks, String what, Predicate<Entity> which, double back, double up, String shot) {
		for (int i = 0; i < ticks; i += 2) {
			Vec3[] cam = world.getServer().computeOnServer(s -> {
				hold(s);
				Siege g = siege(s.overworld());
				if (g == null) return null;
				Vec3 c = Vec3.atCenterOf(g.site.center());
				for (Entity e : new ArrayList<>(g.horde())) if (which.test(e)) return place(e.position(), c, back, up);
				for (Townsman t : town(s.overworld()).folk()) if (which.test(t)) return place(t.position(), c, -back, up);
				return null;
			});
			if (cam != null) {
				look(world, cam[0], cam[1]);
				ctx.waitTicks(3);
				ctx.takeScreenshot(shot);
				say(what + " after " + i + " ticks");
				return true;
			}
			ctx.waitTicks(2);
		}
		say("NO " + what + " in " + ticks + " ticks: " + status(world));
		missed.add(what);
		return false;
	}

	/** A camera {@code back} blocks from the thing on the side of the city's middle (outside it, if back is negative), up a little. */
	private static Vec3[] place(Vec3 thing, Vec3 middle, double back, double up) {
		Vec3 in = middle.subtract(thing).multiply(1, 0, 1).normalize();
		Vec3 side = new Vec3(-in.z, 0, in.x);
		Vec3 cam = thing.add(in.scale(back)).add(side.scale(Math.abs(back) * 0.45)).add(0, up, 0);
		return new Vec3[] {cam, thing.add(0, 1.2, 0)};
	}

	private String status(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(s -> {
			Siege g = siege(s.overworld());
			return g == null ? "no siege" : g.status();
		});
	}

	/** Kai has no game of his own to answer the server's pings: say he did. */
	private void hold(MinecraftServer server) {
		ServerPlayer p = kai == null ? null : server.getPlayerList().getPlayer(kai);
		if (p == null) return;
		try {
			var f = net.minecraft.server.network.ServerCommonPacketListenerImpl.class.getDeclaredField("keepAlivePending");
			f.setAccessible(true);
			f.set(p.connection, false);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void wait(ClientGameTestContext ctx, TestSingleplayerContext world, int ticks) {
		for (int i = 0; i < ticks; i += 20) {
			ctx.waitTicks(Math.min(20, ticks - i));
			world.getServer().runOnServer(this::hold);
		}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		CityLife.testSkill = 3;
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(14);
			mc.options.simulationDistance().set(12);
		});
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261214");
			s.setAllowCommands(true);
		}).create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode creative @a", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "gamerule advance_weather false", "time set 1500", "weather clear")) server.runCommand(c);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				var ch = level.getChunkSource();
				List<City> all = new ArrayList<>();
				for (int r = 0; r <= 6; r++) for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
					if (Math.max(Math.abs(a), Math.abs(b)) != r) continue;
					City c = CitySites.in(level.getSeed(), a, b, ch.getGenerator(), ch.randomState(), level);
					if (c != null) all.add(c);
				}
				city = all.stream().filter(City::cathedral).findFirst().orElse(all.isEmpty() ? null : all.get(0));
			});
			if (city == null) throw new AssertionError("no city near the spawn");
			say("the city: " + city);
			Vec3 mid = new Vec3(city.x() + 0.5, city.y(), city.z() + 0.5);
			look(world, mid.add(10, 75, 105), mid.add(0, 8, 0));
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).getAbilities().flying = true);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			for (int i = 0; i < 2400 && !server.computeOnServer(s -> town(s.overworld()) != null && town(s.overworld()).folk().size() > 20); i += 20) ctx.waitTicks(20);
			if (server.computeOnServer(s -> town(s.overworld()) == null)) throw new AssertionError("the city never came to life");

			// Dusk, a second player on the wall, and the siege called.
			server.runCommand("time set 12400");
			int[] gate = server.computeOnServer(s -> com.sparky.lanternring.cities.SiegeHook.gates(town(s.overworld())).stream().findFirst().orElse(null));
			Vec3 wall = gate == null ? mid.add(0, 10, -62) : new Vec3(gate[0] + 0.5, gate[1] + 6, gate[2] + 0.5);
			kai = server.computeOnServer(s -> {
				UUID id = MoonFlightTest.friend(s, wall.x + 3, wall.y + 2, wall.z);
				ServerPlayer k = s.getPlayerList().getPlayer(id);
				k.setGameMode(GameType.SURVIVAL);
				k.getAbilities().invulnerable = true;
				k.getAbilities().mayfly = false;
				k.getAbilities().flying = false;
				k.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, com.sparky.lanternring.zombies.Guns.stack("an94"));
				return id;
			});
			server.runOnServer(s -> {
				SiegeSettings set = SiegeSettings.NOW.copy();
				set.omen_s = 14;
				set.waves = 2;
				set.wave_base = 26;
				set.ram_from_wave = 1;
				set.runner_share = 0.2;
				set.heart_hold_s = 600;
				set.spawn_out = 22;
				Siege g = Siege.start(s.overworld(), SiegeNights.site(town(s.overworld())), true, set);
				if (g == null) throw new AssertionError("the siege did not start");
			});
			wait(ctx, world, 140);
			world.getConnection().waitForChunksRender(false, 2400);
			// From out past the gate, up high, back across the walls and roofs to the red sky.
			Vec3 outward = new Vec3(wall.x - mid.x, 0, wall.z - mid.z).normalize();
			look(world, wall.add(outward.scale(26)).add(0, 16, 0), mid.add(0, 22, 0));
			wait(ctx, world, 60);
			ctx.takeScreenshot("siege_red_sky");
			say("omen: " + status(world));
			// The wall with Kai on it, looking out at where they come from.
			look(world, wall.add(-3, 3, 0), wall.add(0, -4, 0).add(new Vec3(wall.x - mid.x, 0, wall.z - mid.z).normalize().scale(28)));
			wait(ctx, world, 30);
			ctx.takeScreenshot("siege_wall_watch");
			for (int i = 0; i < 1200 && !server.computeOnServer(s -> siege(s.overworld()) != null && siege(s.overworld()).horde().size() > 12); i += 20) wait(ctx, world, 20);
			wait(ctx, world, 120);
			frame(ctx, world, 200, "the horde coming", e -> e instanceof SiegeWalker w && !(e instanceof SiegeBrute) && w.onGround(), -9, 3.5, "siege_horde");
			frame(ctx, world, 600, "a ram at the gate", e -> e instanceof SiegeRam, -9, 4, "siege_ram");
			frame(ctx, world, 900, "a ladder going up", e -> e instanceof SiegeWalker w && w.onClimbable(), -7, 2, "siege_ladder");
			frame(ctx, world, 900, "a runner crouched to leap", e -> e instanceof SiegeRunner r && (r.mode() == SiegeRunner.CROUCH || r.mode() == SiegeRunner.BURST), -8, 2.5, "siege_runner");
			frame(ctx, world, 300, "a guard with a gun", e -> e instanceof Townsman t && !t.getMainHandItem().isEmpty() && t.getY() > city.y() + 3, 10, 5, "siege_gunners");
			// On to the last wave, and the brute's tell.
			server.runOnServer(s -> {
				Siege g = siege(s.overworld());
				if (g == null) return;
				for (var m : new ArrayList<>(g.horde())) if (!(m instanceof SiegeBrute)) m.discard();
			});
			for (int i = 0; i < 1600 && server.computeOnServer(s -> siege(s.overworld()) != null && siege(s.overworld()).brute() == null); i += 20) wait(ctx, world, 20);
			frame(ctx, world, 1400, "the brute's tell", e -> e instanceof SiegeBrute b && (b.move() == SiegeBrute.TELL_SLAM || b.move() == SiegeBrute.TELL_CHARGE), -9, 3, "siege_brute_tell");
			frame(ctx, world, 200, "the brute", e -> e instanceof SiegeBrute, -10, 3, "siege_brute");
			// The city falls and burns.
			server.runOnServer(s -> {
				Siege g = siege(s.overworld());
				if (g != null) g.end(false);
			});
			wait(ctx, world, 200);
			// Find where it burns (the fires go up roof by roof), and look at it.
			List<BlockPos> fire = server.computeOnServer(s -> {
				List<BlockPos> l = new ArrayList<>();
				ServerLevel level = s.overworld();
				for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(mid).offset(-70, -12, -70), BlockPos.containing(mid).offset(70, 40, 70))) if (level.getBlockState(b).is(net.minecraft.world.level.block.Blocks.FIRE)) l.add(b.immutable());
				return l;
			});
			say("fires burning: " + fire.size());
			if (fire.isEmpty()) missed.add("fires");
			Vec3 burn = fire.isEmpty() ? mid : Vec3.atCenterOf(fire.get(0));
			Vec3 many = burn;
			int best = 0;
			for (BlockPos b : fire) {
				int n = 0;
				for (BlockPos c : fire) if (b.distSqr(c) < 20 * 20) n++;
				if (n > best) {
					best = n;
					many = Vec3.atCenterOf(b);
				}
			}
			Vec3 away = many.subtract(mid).multiply(1, 0, 1);
			away = away.lengthSqr() < 1 ? new Vec3(1, 0, 0) : away.normalize();
			look(world, many.add(away.scale(30)).add(0, 22, 0), many);
			wait(ctx, world, 30);
			ctx.takeScreenshot("siege_city_burning");
			look(world, burn.add(away.scale(7)).add(-3, 3, 2), burn);
			wait(ctx, world, 20);
			ctx.takeScreenshot("siege_burning_street");
			say("end: " + status(world) + " missed " + missed);
			server.runOnServer(s -> {
				ServerPlayer k = s.getPlayerList().getPlayer(kai);
				if (k != null) s.getPlayerList().remove(k);   // a world with somebody else in it waits for him to leave
				Siege g = siege(s.overworld());
				if (g != null) for (var m : new ArrayList<>(g.horde())) m.discard();
				for (var e : s.overworld().getEntitiesOfClass(LivingEntity.class, new AABB(mid.x - 200, mid.y - 40, mid.z - 200, mid.x + 200, mid.y + 80, mid.z + 200), x -> x.getType() == SiegeNights.WALKER || x.getType() == SiegeNights.RUNNER || x.getType() == SiegeNights.BRUTE || x.getType() == SiegeNights.RAM)) e.discard();
			});
			ctx.waitTicks(5);
		}
		if (missed.size() > 3) throw new AssertionError("too many siege pictures missed: " + missed);
	}
}
