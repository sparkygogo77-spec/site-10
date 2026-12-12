package com.sparky.lanternring.test;

import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGameAccess;
import com.sparky.lanternring.zombies.kino.Kino;
import com.sparky.lanternring.zombies.kino.KinoGame;
import com.sparky.lanternring.zombies.kino.KinoMap;
import com.sparky.lanternring.zombies.kino.KinoPlan;
import com.sparky.lanternring.zombies.kino.KinoProp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 KINO: the theatre itself, on the server. Each test raises its own theatre far from the others, with its own game:
 * every place can be walked to once its doors are open (and not before), a zombie from every window and riser finds its way
 * to the player, the box takes 950 and gives a gun, and the power, the machines and the teleporter do what they say.
 */
public class KinoGameTest {
	private static int made;

	/** A theatre of its own for a test, and a quiet game with a survival stand-in in its lobby. */
	private static ZombieGame theatre(GameTestHelper h, ServerPlayer[] who) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(6000 + 400 * made++, 120, 6000);
		KinoMap.build(level, o);
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = false;
		who[0] = p;
		ZombieGame g = Kino.ready(level, o, List.of(p), 7, true);
		Vec3 at = g.kino.start(0);
		p.snapTo(at.x, at.y, at.z, 180, 0);
		return g;
	}

	private static void fail(GameTestHelper h, String why) {
		throw h.assertionException(Component.literal(why));
	}

	@GameTest(maxTicks = 60)
	public void kinoEveryPlaceCanBeWalkedTo(GameTestHelper h) {
		ServerPlayer[] who = new ServerPlayer[1];
		ZombieGame g = theatre(h, who);
		KinoGame k = g.kino;
		System.out.println("[kino] floor spots " + k.floorSpots() + ", windows " + k.plan.windows.size() + ", doors " + k.plan.doors.size() + ", box spots "
				+ k.plan.spots.stream().filter(s -> s.type().equals("box")).count());
		k.flowTo(who[0].position());
		List<String> wrong = new ArrayList<>();
		// Shut: only the lobby can be reached.
		for (KinoPlan.Spot s : k.plan.spots) if (!s.type().equals("pad") && !s.zone().equals("booth") && !s.zone().equals("lobby") && k.walk(front(k, s)) < 1e8) wrong.add(s.id() + " can be reached with every door shut");
		for (KinoPlan.Door d : k.plan.doors) if (!d.power()) k.openDoor(d);
		k.powerOn();
		h.runAfterDelay(50, () -> {
			for (int i = 0; i < 60; i++) k.tick();
			k.flowTo(who[0].position());
			Map<String, Double> far = new LinkedHashMap<>();
			for (KinoPlan.Spot s : k.plan.spots) if (!s.zone().equals("booth")) far.put(s.id(), k.walk(front(k, s)));
			for (KinoPlan.Window w : k.plan.windows) far.put(w.id(), k.walk(k.world(w.at().relative(w.out().getOpposite()))));
			for (KinoPlan.Riser r : k.plan.risers) far.put("riser " + r.at().toShortString(), k.walk(k.world(r.at())));
			for (var e : far.entrySet()) if (e.getValue() > 1e8) wrong.add(e.getKey() + " cannot be reached with every door open");
			StringBuilder b = new StringBuilder("[kino] blocks to walk from the pad:");
			far.forEach((id, d) -> b.append(' ').append(id).append('=').append(Math.round(d)));
			System.out.println(b);
			g.stop();
			if (!wrong.isEmpty()) fail(h, String.join("; ", wrong));
			h.succeed();
		});
	}

	private static Vec3 front(KinoGame k, KinoPlan.Spot s) {
		return s.face() == net.minecraft.core.Direction.UP ? k.world(s.at().above()) : k.world(s.at().relative(s.face()));
	}

	@GameTest(maxTicks = 1500)
	public void kinoZombiesComeInEverywhere(GameTestHelper h) {
		ServerPlayer[] who = new ServerPlayer[1];
		ZombieGame g = theatre(h, who);
		KinoGame k = g.kino;
		for (KinoPlan.Door d : k.plan.doors) if (!d.power()) k.openDoor(d);
		k.powerOn();
		Map<String, Rotwalker> from = new LinkedHashMap<>();
		for (KinoPlan.Window w : k.plan.windows) {
			Rotwalker z = ZombieGameAccess.make(g, k.world(w.spawn()), "sprint", 5, "zm_sprint_a", 1e6, 1, w.id(), false);
			z.bringTo(k.spawnAt(w));
			from.put(w.id(), z);
		}
		for (KinoPlan.Riser r : k.plan.risers) {
			String id = "riser_" + r.zone() + "_" + r.at().getX();
			Rotwalker z = ZombieGameAccess.make(g, k.world(r.at()), "sprint", 5, "zm_sprint_a", 1e6, 1, id, false);
			z.bringTo(new KinoGame.Spawn(k.world(r.at()), null, null));
			from.put(id, z);
		}
		int[] t = {0};
		Map<String, Integer> came = new LinkedHashMap<>();
		h.onEachTick(() -> {
			if (g.stopped()) return;
			// The stand-in is never put down: this is about the way there.
			g.gamer(who[0]).ps.maxHp = g.gamer(who[0]).ps.hp = 1e9;
			g.tick();
			t[0]++;
			for (var e : from.entrySet()) if (!came.containsKey(e.getKey()) && e.getValue().isInside() && e.getValue().distanceTo(who[0]) < 6) came.put(e.getKey(), t[0]);
			if (came.size() == from.size()) {
				System.out.println("[kino] ticks from each way in to the player: " + came + ", stuck " + k.relocated + ", over 75 blocks off and brought nearer " + k.farOff);
				k.stuckAt.forEach(s -> System.out.println("[kino] stuck: " + s));
				int moved = k.relocated;
				g.stop();
				if (moved > 0) fail(h, moved + " zombies got stuck and had to be brought nearer");
				h.succeed();
			} else if (t[0] == 1400) {
				List<String> lost = new ArrayList<>();
				for (var e : from.entrySet()) if (!came.containsKey(e.getKey())) lost.add(e.getKey() + " at " + e.getValue().blockPosition().subtract(k.o).toShortString() + " state " + e.getValue().state() + (e.getValue().isInside() ? " inside" : " outside"));
				g.stop();
				fail(h, "never came: " + String.join("; ", lost) + " (brought nearer " + k.relocated + ")");
			}
		});
	}

	@GameTest(maxTicks = 420)
	public void kinoBoxFloatsAndGivesAGun(GameTestHelper h) {
		ServerPlayer[] who = new ServerPlayer[1];
		ZombieGame g = theatre(h, who);
		KinoGame k = g.kino;
		ServerPlayer p = who[0];
		k.give(p, g.gamer(p), Guns.M1911);
		int[] t = {0};
		h.onEachTick(() -> {
			if (g.stopped()) return;
			if (++t[0] == 1) {
				if (k.useNamed(p, k.boxSpot().id()) && g.gamer(p).points != 500) fail(h, "the box opened for 500 points");
				if (k.boxProp().state() != KinoProp.SHUT) fail(h, "the box opened without 950 points");
				g.gamer(p).points = 2000;
				k.useNamed(p, k.boxSpot().id());
				if (g.gamer(p).points != 1050) fail(h, "the box did not take 950: " + g.gamer(p).points + " left");
				if (k.boxProp().state() != KinoProp.ROLL) fail(h, "the guns are not flying by");
			}
			g.tick();
			if (t[0] == KinoGame.ROLL_TICKS + 4) {
				if (k.boxProp().state() != KinoProp.OFFER) fail(h, "no gun is offered");
				String gives = k.boxGives();
				GunSpec gun = Guns.byId(gives);
				if (gun == null) fail(h, "the box offers " + gives);
				k.useNamed(p, k.boxSpot().id());
				GunSpec held = Guns.of(p.getMainHandItem());
				if (held != gun) fail(h, "offered " + gives + ", in hand " + (held == null ? "nothing" : held.id));
				if (!g.gamer(p).holds(p, Guns.M1911)) fail(h, "the 1911 is gone");
				System.out.println("[kino] the box gave " + gives);
			}
			if (t[0] == KinoGame.ROLL_TICKS + 4 + KinoGame.SHUT_TICKS + 4) {
				if (k.boxProp().state() != KinoProp.SHUT) fail(h, "the lid is not shut again");
				g.stop();
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void kinoDoorsPowerMachines(GameTestHelper h) {
		ServerPlayer[] who = new ServerPlayer[1];
		ZombieGame g = theatre(h, who);
		KinoGame k = g.kino;
		ServerPlayer p = who[0];
		ZombieGame.Gamer m = g.gamer(p);
		if (k.useNamed(p, "lobby_lower") && k.isOpen("lobby_lower")) fail(h, "a 750 door opened for 500 points");
		m.points = 20000;
		k.useNamed(p, "lobby_lower");
		if (!k.isOpen("lobby_lower") || m.points != 19250) fail(h, "the 750 door: open " + k.isOpen("lobby_lower") + ", " + m.points + " points left");
		if (k.useNamed(p, "perk_thick_hide")) fail(h, "a machine sold without power");
		k.useNamed(p, "power");
		if (!k.power()) fail(h, "the switch did nothing");
		k.useNamed(p, "perk_thick_hide");
		if (m.ps.maxHp != 250) fail(h, "Thick Hide gave " + m.ps.maxHp + " health");
		k.give(p, m, Guns.M1911);
		double before = m.points;
		k.useNamed(p, "wall_foyer_west");
		if (Guns.of(p.getMainHandItem()) != Guns.byId("awm") || m.points != before - 1500) fail(h, "the wall gun: " + p.getMainHandItem() + ", " + (before - m.points) + " points");
		k.useNamed(p, "upgrade");
		if (!m.gun("awm").upgraded || m.gun("awm").mag != 8) fail(h, "the upgrade: magazine " + m.gun("awm").mag);
		int[] t = {0};
		h.onEachTick(() -> {
			if (g.stopped()) return;
			g.tick();
			if (++t[0] != 150) return;
			int lit = 0;
			for (BlockPos c : k.plan.lamps) if (h.getLevel().getBlockState(k.o.offset(c)).getLightEmission() > 0) lit++;
			int cloth = 0;
			for (BlockPos c : k.plan.curtain) if (!h.getLevel().getBlockState(k.o.offset(c)).isAir()) cloth++;
			g.stop();
			if (lit < k.plan.lamps.size()) fail(h, "only " + lit + " of " + k.plan.lamps.size() + " lamps came on");
			if (cloth > 0) fail(h, cloth + " blocks of the curtain still hang");
			h.succeed();
		});
	}
}
