package com.sparky.lanternring.client.boneyard;

import com.sparky.lanternring.boneyard.BoneMobs;
import com.sparky.lanternring.boneyard.MarrowHoarder;
import com.sparky.lanternring.boneyard.OssuaryLurker;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.client.moon.life.MoonMobRenderer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** BONEYARD: the skeletons' creatures on screen, and what the hoarder's roar, slam and tread do to the view. */
public final class BoneyardClient {
	private BoneyardClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(BoneMobs.PICKER, c -> new MoonMobRenderer<>(c, "bone_picker", 0.5f, 1, 0.55f, true, BoneMobModels.Picker::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.a = Mth.lerp(p, m.wingsBefore, m.wings);
		}));
		EntityRendererRegistry.register(BoneMobs.LURKER, c -> new MoonMobRenderer<>(c, "ossuary_lurker", 0.7f, 1, 0.6f, true, BoneMobModels.Lurker::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.a = Mth.lerp(p, m.tuckBefore, m.tuck);
			// Folded down its eyes are all but shut: a heap of bones does not look back.
			s.light *= 1 - 0.85f * s.w[OssuaryLurker.HIDE];
		}));
		EntityRendererRegistry.register(BoneMobs.HOARDER, c -> new MoonMobRenderer<>(c, "marrow_hoarder", 1.5f, 1, 0.5f, false, BoneMobModels.Hoarder::new, (m, s, p) -> {
			s.mood(m.mood, p);
			s.a = m.heard() / 100f;
			// Eyes shut asleep, a slit when it stirs, burning once it is up.
			s.light *= 1 - s.w[MarrowHoarder.SLEEP] - 0.6f * s.w[MarrowHoarder.STIR];
		}));
		ClientTickEvents.END_CLIENT_TICK.register(BoneyardClient::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.isPaused()) return;
		for (Entity e : mc.level.entitiesForRendering()) if (e instanceof MarrowHoarder h) hoarder(me, h);
	}

	private static void feel(LocalPlayer me, Entity from, String what, double reach, float strength) {
		double near = 1 - me.distanceTo(from) / reach;
		if (near > 0) Feel.post(what, (float) (strength * Math.min(1, near * 1.4)), from.position());
	}

	private static void hoarder(LocalPlayer me, MarrowHoarder h) {
		int now = h.state(), since = h.mood.since;
		if (now == MarrowHoarder.WAKE && since == MarrowHoarder.ROARS) feel(me, h, "moon_roar", 28, 1);
		if (now == MarrowHoarder.SLAM && since == MarrowHoarder.SLAM_HITS) feel(me, h, "moon_slam", 20, 1.3f);
		if (now == MarrowHoarder.STIR && since == 1) feel(me, h, "moon_rumble", 14, 0.35f);
		if ((now == MarrowHoarder.PROWL || now == MarrowHoarder.RETURN) && h.walkAnimation.isMoving()) {
			float a = h.walkAnimation.position(0) * 0.55f / Mth.PI, b = h.walkAnimation.position(1) * 0.55f / Mth.PI;
			if (Math.floor(a) != Math.floor(b)) feel(me, h, "moon_tread", 14, 0.7f);
		}
	}
}
