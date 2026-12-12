package com.sparky.lanternring.client.moon.life;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.moon.life.BorerSegment;
import com.sparky.lanternring.moon.life.MoonGear;
import com.sparky.lanternring.moon.life.MoonLife;
import com.sparky.lanternring.moon.life.MoonMobs;
import com.sparky.lanternring.moon.life.MoonSentinel;
import com.sparky.lanternring.moon.life.TubeBorer;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** The moon's creatures on screen, the suit's boost pack on the jump key, and what heavy things do to the view. */
public final class MoonLifeClient {
	/** The state each big creature was in last tick, to feel the moment it changes. */
	private static final Map<Integer, Integer> STATES = new HashMap<>();
	private static boolean jumpWas;
	/** Ticks off the ground: the press that began the jump is not the second one. */
	private static int aloft;
	private static double upWas;

	private MoonLifeClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(MoonMobs.HOPPER, c -> new MoonMobRenderer<>(c, "dust_hopper", 0.35f, 0.95f, 0.5f, true, MoonMobModels.Hopper::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.a = Mth.lerp(p, m.airBefore, m.air);
			s.b = Mth.lerp(p, m.liftBefore, m.lift);
		}));
		EntityRendererRegistry.register(MoonMobs.SHELLBACK, c -> new MoonMobRenderer<>(c, "shellback", 0.8f, 1.05f, 0.42f, false, MoonMobModels.Back::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.bits = (m.stone(0) ? 1 : 0) | (m.stone(1) ? 2 : 0) | (m.stone(2) ? 4 : 0);
		}));
		EntityRendererRegistry.register(MoonMobs.STALKER, c -> new MoonMobRenderer<>(c, "rille_stalker", 0.7f, 1, 0.6f, false, MoonMobModels.Stalker::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.a = Mth.lerp(p, m.rousedBefore, m.roused);
			s.b = (float) ((m.getY() - m.yo) * 3);
			// As a boulder its eyes are shut.
			s.light *= 1 - s.w[com.sparky.lanternring.moon.life.RilleStalker.LURK];
		}));
		EntityRendererRegistry.register(MoonMobs.SENTINEL, c -> new MoonMobRenderer<>(c, "moon_sentinel", 1.1f, 1, 1, false, MoonMobModels.Sentinel::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.light *= 1 - s.w[MoonSentinel.STATUE];
		}));
		EntityRendererRegistry.register(MoonMobs.BORER, c -> new MoonMobRenderer<>(c, "borer_head", 1.8f, TubeBorer.SCALE, 1, false, MoonMobModels.BorerHead::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.pitch = Mth.lerp(p, m.xRotO, m.getXRot());
			s.xRot = 0;
		}));
		EntityRendererRegistry.register(MoonMobs.SEGMENT, MoonMobRenderer.Segment::new);
		ClientTickEvents.END_CLIENT_TICK.register(MoonLifeClient::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.isPaused()) {
			STATES.clear();
			return;
		}
		boost(mc, me);
		// A launch pad under him.
		double up = me.getDeltaMovement().y;
		if (up > 0.5 && upWas < 0.25 && mc.level.getBlockState(me.blockPosition().below()).is(MoonGear.LAUNCH_PAD)) Feel.post("moon_launch", 1);
		upWas = up;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof MoonSentinel s) sentinel(me, s);
			else if (e instanceof TubeBorer b) borer(me, b);
			else if (e instanceof BorerSegment g && g.place() % 4 == 0 && g.tickCount % 12 == 0 && Math.hypot(g.getX() - g.xo, g.getZ() - g.zo) > 0.1) feel(me, g, "moon_rumble", 11, 0.6f);
		}
	}

	private static void boost(Minecraft mc, LocalPlayer me) {
		boolean jump = mc.options.keyJump.isDown() && mc.gui.screen() == null;
		aloft = me.onGround() ? 0 : aloft + 1;
		if (jump && !jumpWas && aloft > 3 && MoonLife.canBoost(me) && ClientPlayNetworking.canSend(MoonLife.BoostPayload.TYPE)) {
			me.setDeltaMovement(MoonLife.boosted(me));
			ClientPlayNetworking.send(new MoonLife.BoostPayload());
			Feel.post("moon_boost", 1);
		}
		jumpWas = jump;
	}

	private static void feel(LocalPlayer me, Entity from, String what, double reach, float strength) {
		double near = 1 - me.distanceTo(from) / reach;
		if (near > 0) Feel.post(what, (float) (strength * Math.min(1, near * 1.4)), from.position());
	}

	private static void sentinel(LocalPlayer me, MoonSentinel s) {
		int was = STATES.getOrDefault(s.getId(), -1), now = s.state();
		STATES.put(s.getId(), now);
		if (now == MoonSentinel.SLAM && s.mood.since == MoonSentinel.SLAM_HITS) feel(me, s, "moon_slam", 16, 1.2f);
		if (now == MoonSentinel.WAKE && was == MoonSentinel.STATUE) feel(me, s, "moon_roar", 18, 0.7f);
		// Each footfall: the walk turns over every half circle of its phase.
		if (now == MoonSentinel.WALK && s.walkAnimation.isMoving()) {
			float a = s.walkAnimation.position(0) * 0.8f / Mth.PI, b = s.walkAnimation.position(1) * 0.8f / Mth.PI;
			if (Math.floor(a) != Math.floor(b)) feel(me, s, "moon_tread", 13, 0.8f);
		}
	}

	private static void borer(LocalPlayer me, TubeBorer b) {
		int was = STATES.getOrDefault(b.getId(), -1), now = b.state();
		STATES.put(b.getId(), now);
		if (now != was && was >= 0) {
			if (now == TubeBorer.HUNT && was == TubeBorer.LISTEN || now == TubeBorer.LUNGE) feel(me, b, "moon_roar", 26, 1);
			if (now == TubeBorer.STUNNED || now == TubeBorer.CHEW) feel(me, b, "moon_slam", 22, 1.1f);
			if (now == TubeBorer.DIVE) feel(me, b, "moon_rumble", 24, 1);
		}
		if (now == TubeBorer.DIVE && b.mood.since % 8 == 0) feel(me, b, "moon_rumble", 26, 1);
		if (now == TubeBorer.DIVE && b.mood.since == 81) feel(me, b, "moon_slam", 24, 1.2f);
		if (now == TubeBorer.HUNT && b.tickCount % 10 == 0) feel(me, b, "moon_rumble", 18, 0.8f);
	}
}
