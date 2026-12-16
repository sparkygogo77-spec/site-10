package com.sparky.lanternring.test;

import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGameAccess;
import com.sparky.lanternring.zombies.kino.Kino;
import com.sparky.lanternring.zombies.kino.KinoGame;
import com.sparky.lanternring.zombies.kino.KinoMap;
import com.sparky.lanternring.zombies.kino.ZmPlaces;
import com.sparky.lanternring.zombies.kino.ZmPlan;
import com.sparky.lanternring.zombies.kino.ZmQuest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEPOI: the three places of our own, each raised far from everything with a game of two players in it: with every
 * door shut only the start room can be walked to, with them open every machine, box, gun and window can; a zombie from every
 * window and riser finds its way to a player; the lifts carry both players; the Ember Bow is put together and given.
 */
public class ZmPlacesTest {
	private static int made;

	private record Placed(ZombieGame g, ServerPlayer a, ServerPlayer b) {
	}

	/** A place of its own and a quiet game with two survival stand-ins at its start. */
	private static Placed place(GameTestHelper h, String id) {
		ServerLevel level = h.getLevel();
		ZmPlan plan = ZmPlaces.plan(id);
		BlockPos o = new BlockPos(30000 + 600 * made++, 40, 30000);
		KinoMap.build(level, plan, o);
		List<ServerPlayer> who = new ArrayList<>();
		for (int n = 0; n < 2; n++) {
			ServerPlayer p = h.makeMockServerPlayerInLevel();
			p.setGameMode(GameType.SURVIVAL);
			p.getAbilities().instabuild = false;
			p.getAbilities().invulnerable = false;
			who.add(p);
		}
		ZombieGame g = Kino.ready(level, plan, o, who, 11, true);
		for (int n = 0; n < 2; n++) {
			Vec3 at = g.kino.start(n);
			who.get(n).snapTo(at.x, at.y, at.z, plan.startYaw(), 0);
		}
		return new Placed(g, who.get(0), who.get(1));
	}

	private static void fail(GameTestHelper h, String why) {
		throw h.assertionException(Component.literal(why));
	}

	private static Vec3 front(KinoGame k, ZmPlan.Spot s) {
		return s.face() == Direction.UP ? k.world(s.at().above()) : k.world(s.at().relative(s.face()));
	}

	private static void reach(GameTestHelper h, String id) {
		Placed p = place(h, id);
		KinoGame k = p.g().kino;
		ZmPlan plan = k.plan;
		System.out.println("[zmpoi] " + id + ": floor spots " + k.floorSpots() + ", windows " + plan.windows.size() + ", doors " + plan.doors.size() + ", spots " + plan.spots.size());
		k.flowTo(p.a().position());
		List<String> wrong = new ArrayList<>();
		for (ZmPlan.Spot s : plan.spots) if (!s.zone().equals(plan.startZone()) && k.walk(front(k, s)) < 1e8) wrong.add(s.id() + " can be reached with every door shut");
		if (k.walk(front(k, k.spot(plan.showBox()))) > 1e8) wrong.add("the start room's own box cannot be reached");
		for (ZmPlan.Door d : plan.doors) if (!d.power()) k.openDoor(d);
		k.powerOn();
		h.runAfterDelay(40, () -> {
			for (int i = 0; i < 80; i++) k.tick();
			k.flowTo(p.a().position());
			Map<String, Double> far = new LinkedHashMap<>();
			for (ZmPlan.Spot s : plan.spots) {
				if (s.type().equals("trap") || s.type().equals("power") && s.face() == Direction.UP) continue;
				far.put(s.id(), k.walk(front(k, s)));
			}
			for (ZmPlan.Window w : plan.windows) far.put(w.id(), k.walk(k.world(w.at().relative(w.out().getOpposite()))));
			for (ZmPlan.Riser r : plan.risers) far.put("riser " + r.zone() + " " + r.at().toShortString(), k.walk(k.world(r.at())));
			for (var e : far.entrySet()) if (e.getValue() > 1e8) wrong.add(e.getKey() + " cannot be reached with every door open");
			StringBuilder b = new StringBuilder("[zmpoi] " + id + " blocks to walk from the start:");
			far.forEach((s, d) -> b.append(' ').append(s).append('=').append(Math.round(Math.min(d, 99999))));
			System.out.println(b);
			p.g().stop();
			if (!wrong.isEmpty()) fail(h, id + ": " + String.join("; ", wrong));
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void zmPlayhouseEveryPlaceCanBeWalkedTo(GameTestHelper h) {
		reach(h, "playhouse");
	}

	@GameTest(maxTicks = 200)
	public void zmThornholdEveryPlaceCanBeWalkedTo(GameTestHelper h) {
		reach(h, "thornhold");
	}

	@GameTest(maxTicks = 200)
	public void zmShearlineEveryPlaceCanBeWalkedTo(GameTestHelper h) {
		reach(h, "shearline");
	}

	/** A sprinter from every window and riser, two players at the start: each one gets in and comes to a player. */
	private static void comeIn(GameTestHelper h, String id, int limit) {
		Placed p = place(h, id);
		ZombieGame g = p.g();
		KinoGame k = g.kino;
		for (ZmPlan.Door d : k.plan.doors) if (!d.power()) k.openDoor(d);
		k.powerOn();
		Map<String, Rotwalker> from = new LinkedHashMap<>();
		for (ZmPlan.Window w : k.plan.windows) {
			Rotwalker z = ZombieGameAccess.make(g, k.world(w.spawn()), "sprint", 5, "zm_sprint_a", 1e6, 1, w.id(), false);
			z.bringTo(k.spawnAt(w));
			from.put(w.id(), z);
		}
		for (ZmPlan.Riser r : k.plan.risers) {
			String rid = "riser_" + r.zone() + "_" + r.at().toShortString();
			Rotwalker z = ZombieGameAccess.make(g, k.world(r.at()), "sprint", 5, "zm_sprint_a", 1e6, 1, rid, false);
			z.bringTo(new KinoGame.Spawn(k.world(r.at()), null, null));
			from.put(rid, z);
		}
		int[] t = {0};
		Map<String, Integer> came = new LinkedHashMap<>();
		h.onEachTick(() -> {
			if (g.stopped()) return;
			for (ServerPlayer w : List.of(p.a(), p.b())) g.gamer(w).ps.maxHp = g.gamer(w).ps.hp = 1e9;
			g.tick();
			t[0]++;
			for (var e : from.entrySet()) {
				Rotwalker z = e.getValue();
				if (!came.containsKey(e.getKey()) && z.isInside() && (z.distanceTo(p.a()) < 6 || z.distanceTo(p.b()) < 6)) came.put(e.getKey(), t[0]);
			}
			if (came.size() == from.size() || t[0] >= limit) {
				List<String> missing = new ArrayList<>(from.keySet());
				missing.removeAll(came.keySet());
				System.out.println("[zmpoi] " + id + " ticks from each way in: " + came + ", brought nearer " + k.relocated + ", far off " + k.farOff + ", never came " + missing);
				k.stuckAt.forEach(s -> System.out.println("[zmpoi] " + id + " stuck: " + s));
				g.stop();
				if (!missing.isEmpty()) fail(h, id + ": never came in from " + missing);
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 3200)
	public void zmPlayhouseZombiesComeIn(GameTestHelper h) {
		comeIn(h, "playhouse", 3000);
	}

	@GameTest(maxTicks = 3200)
	public void zmThornholdZombiesComeIn(GameTestHelper h) {
		comeIn(h, "thornhold", 3000);
	}

	@GameTest(maxTicks = 3200)
	public void zmShearlineZombiesComeIn(GameTestHelper h) {
		comeIn(h, "shearline", 3000);
	}

	/** Thornhold's quest: the altar wants all four parts; both players pick some up; each can then forge a bow. */
	@GameTest(maxTicks = 100)
	public void zmThornholdEmberBow(GameTestHelper h) {
		Placed p = place(h, "thornhold");
		ZombieGame g = p.g();
		KinoGame k = g.kino;
		g.gamer(p.a()).points = 10000;
		g.gamer(p.b()).points = 10000;
		if (k.useNamed(p.a(), "altar")) fail(h, "the altar gave a bow with no parts");
		k.useNamed(p.a(), "part_limb_west");
		k.useNamed(p.b(), "part_limb_east");
		k.useNamed(p.a(), "part_string");
		if (k.useNamed(p.b(), "altar")) fail(h, "the altar gave a bow with three parts");
		k.useNamed(p.b(), "part_core");
		if (k.parts.size() != ZmQuest.PARTS.size()) fail(h, "parts found " + k.parts);
		if (!k.useNamed(p.a(), "altar") || !k.useNamed(p.b(), "altar")) fail(h, "the altar did not forge a bow for each player");
		for (ServerPlayer w : List.of(p.a(), p.b())) {
			boolean has = false;
			for (var s : w.getInventory()) has |= s.is(ZmQuest.EMBER_BOW);
			if (!has) fail(h, w.getName().getString() + " has no Ember Bow");
		}
		if (k.useNamed(p.a(), "altar")) fail(h, "the altar gave a second bow");
		g.stop();
		h.succeed();
	}

	/** Shearline's lifts: with the power on, both players standing in the car ride it to the high floors. */
	@GameTest(maxTicks = 100)
	public void zmShearlineLiftCarriesBoth(GameTestHelper h) {
		Placed p = place(h, "shearline");
		ZombieGame g = p.g();
		KinoGame k = g.kino;
		ZmPlan.Spot low = k.spot("lift_west_low"), high = k.spot("lift_west_high");
		Vec3 car = k.world(low.at().relative(low.face()).relative(low.face()));
		p.a().snapTo(car.x, car.y, car.z);
		p.b().snapTo(car.x, car.y, car.z + 1);
		if (k.useNamed(p.a(), "lift_west_low")) fail(h, "the lift ran with the power off");
		k.powerOn();
		if (!k.useNamed(p.a(), "lift_west_low")) fail(h, "the lift did not run");
		double up = k.world(high.at()).y;
		for (ServerPlayer w : List.of(p.a(), p.b())) if (Math.abs(w.getY() - up) > 1.5) fail(h, w.getName().getString() + " did not ride up (at " + w.getY() + ", the high floor is " + up + ")");
		g.stop();
		h.succeed();
	}
}
