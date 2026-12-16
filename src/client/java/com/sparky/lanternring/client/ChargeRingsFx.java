package com.sparky.lanternring.client;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 💚 RINGLAB, J's note 56: the ring charge. On the ring itself the grooves light from the middle out
 * (BeamChargeGlow.renderGrooves); here is the green fog round it while it charges (MIST drifting in, a HALO of fog round
 * the hand, or SHAFTS of light through it) and the lab's preview: the same grooves drawn big in the air in front of you,
 * filling over three seconds, so the take can be judged without a lantern.
 */
public final class ChargeRingsFx {
	private static final int[] COUNTS = {1, 6, 10, 14, 18, 22};
	private static Vec3 previewAt;
	private static Vec3 previewFacing;
	private static int previewAge = -1;
	private static final int PREVIEW_TICKS = 70;

	private ChargeRingsFx() {
	}

	static void preview(Vec3 at, Vec3 facing) {
		previewAt = at;
		previewFacing = facing;
		previewAge = 0;
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		RandomSource r = mc.level.getRandom();
		LabSettings s = LabSettings.get();
		if (s.chargeFog != LabSettings.ChargeFog.OFF) {
			for (Player player : mc.level.players()) {
				if (player.distanceToSqr(mc.player) > 48 * 48) continue;
				float sun = LanternFlash.sun(player, 0f);
				if (sun <= 0.01f) continue;
				Vec3 ring = RingEmit.ringNow(player, 1f);
				Corps before = CorpsTint.enter(Corps.held(player));
				try {
					fog(s.chargeFog, ring, Math.min(1.3f, sun), r, player == mc.player && mc.options.getCameraType().isFirstPerson());
				} finally {
					CorpsTint.restore(before);
				}
			}
		}
		if (previewAge >= 0 && previewAt != null) {
			Corps before = CorpsTint.enter(Corps.held(mc.player));
			try {
				drawPreview(s, r);
			} finally {
				CorpsTint.restore(before);
			}
			if (++previewAge > PREVIEW_TICKS) previewAge = -1;
		}
	}

	private static void fog(LabSettings.ChargeFog style, Vec3 ring, float sun, RandomSource r, boolean ownView) {
		// Your own ring is at your eye: keep the fog thinner there so it never hides the view.
		float k = ownView ? 0.45f : 1f;
		switch (style) {
			case MIST -> {
				int n = LabFx.count(3f * sun * k);
				for (int i = 0; i < n; i++) {
					Vec3 dir = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.6, r.nextGaussian()).normalize();
					double dist = 0.8 + r.nextDouble() * 0.9;
					ConstructParticle c = LabFx.spawn(ModParticles.MOTE, ring.add(dir.scale(dist)), dir.scale(-dist / 26.0), 1.6f + 1.2f * sun);
					if (c != null) c.lasting(26).tinted(0.15f, 0.55f + 0.3f * sun, 0.22f);
				}
			}
			case HALO -> {
				int n = LabFx.count(4f * sun * k);
				double turn = (Minecraft.getInstance().level.getGameTime() % 360) * 0.12;
				for (int i = 0; i < n; i++) {
					double ang = turn + r.nextDouble() * Mth.TWO_PI;
					double rad = 0.45 + 0.15 * r.nextDouble();
					Vec3 p = ring.add(Math.cos(ang) * rad, (r.nextDouble() - 0.5) * 0.25, Math.sin(ang) * rad);
					Vec3 v = new Vec3(-Math.sin(ang), 0, Math.cos(ang)).scale(0.03);
					ConstructParticle c = LabFx.spawn(ModParticles.MOTE, p, v, 1.2f + sun);
					if (c != null) c.lasting(14).tinted(0.2f, 0.75f + 0.25f * sun, 0.3f);
				}
			}
			case SHAFTS -> {
				if (r.nextInt(2) != 0) return;
				Vec3 dir = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
				int len = 5 + r.nextInt(5);
				for (int i = 0; i < len; i++) {
					ConstructParticle c = LabFx.spawn(ModParticles.MOTE, ring.add(dir.scale(0.25 + i * 0.12 * (ownView ? 0.6 : 1))), dir.scale(0.01), 0.7f + 0.6f * sun * (1 - i / (float) len));
					if (c != null) c.lasting(5).tinted(0.45f, 1f, 0.55f);
				}
			}
			case OFF -> {
			}
		}
	}

	/** The grooves big in the air: the same fill rule as on the ring, drawn with particles a block across per ring. */
	private static void drawPreview(LabSettings s, RandomSource r) {
		float x = Mth.clamp(previewAge / (PREVIEW_TICKS * 0.8f), 0f, 1f);
		Vec3 right = previewFacing.cross(new Vec3(0, 1, 0)).normalize();
		Vec3 up = new Vec3(0, 1, 0);
		int rings = COUNTS.length;
		int total = 0;
		for (int c : COUNTS) total += c;
		int index = 0;
		LabSettings.ChargeRings style = s.chargeRings == LabSettings.ChargeRings.OFF ? LabSettings.ChargeRings.GROOVES : s.chargeRings;
		for (int k = 0; k < rings; k++) {
			int count = COUNTS[k];
			double radius = k * 0.32;
			for (int i = 0; i < count; i++, index++) {
				double ang = i * Mth.TWO_PI / count + k * 0.4;
				float lit = switch (style) {
					case GROOVES -> Mth.clamp((x * rings - k) * count - i, 0f, 1f);
					case SPIRAL -> Mth.clamp(x * total - index, 0f, 1f);
					default -> {
						float wave = (previewAge * 0.08f) % 1f;
						float near = 1f - Math.min(1f, Math.abs(wave * rings - k) * 1.2f);
						yield Mth.clamp(x * 0.8f + 0.5f * near * x, 0f, 1f);
					}
				};
				Vec3 p = previewAt.add(right.scale(Math.cos(ang) * radius)).add(up.scale(Math.sin(ang) * radius));
				ConstructParticle c = LabFx.spawn(ModParticles.MOTE, p, Vec3.ZERO, 0.9f + 0.8f * lit);
				if (c != null) c.lasting(2).tinted(0.05f + 0.5f * lit, 0.15f + 0.85f * lit, 0.08f + 0.5f * lit);
			}
		}
		if (s.chargeFog != LabSettings.ChargeFog.OFF) fog(s.chargeFog, previewAt, 0.25f + 0.75f * x, r, false);
		if (previewAge == Math.round(PREVIEW_TICKS * 0.8f)) {
			for (int i = 0; i < 40; i++) LabFx.spawn(ModParticles.SPARK, previewAt, LabFx.jitter(r, 0.8), 1f);
		}
	}
}
