package com.sparky.lanternring.client.ally;

import com.sparky.lanternring.ally.ConstructAlly;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * 💚 GREENPOWER: how a hard-light ally arrives and goes. They used to appear whole in one tick and vanish the same
 * way; now their parts grow out of random places at their own moments until they meet (J, 9 Nov: "it should start
 * from random points ... and connect that way"), and in their last second the parts shrink back the same way, so the
 * light leaves piece by piece instead of flickering.
 */
public final class Forming {
	/** Ticks to form and to come apart, and how much of that one part takes. */
	private static final float FORM = 22f, LEAVE = 20f, PART = 0.45f;

	private Forming() {
	}

	/** 0 (not there) to 1 (whole) for an ally this old with this much life left. */
	public static float amount(ConstructAlly ally, float partial) {
		float in = (ally.tickCount + partial) / FORM, out = (ally.life() - partial) / LEAVE;
		return Mth.clamp(Math.min(in, out), 0f, 1f);
	}

	/**
	 * Scales every part of the model for {@code amount}, each starting at its own moment; call after the model is posed.
	 * A part's children grow with it and then on their own, so wings and tails unfold out of the body.
	 */
	public static void apply(ModelPart root, float amount, int seed) {
		if (amount >= 1f) return;
		List<ModelPart> parts = root.getAllParts();
		for (int i = 1; i < parts.size(); i++) {
			float start = (1 - PART) * Mth.frac((i * 0.61803f + seed * 0.37f));
			float t = Mth.clamp((amount - start) / PART, 0f, 1f);
			// A small overshoot as each piece locks in.
			float s = t <= 0f ? 0f : t >= 1f ? 1f : 1f + 1.9f * (float) Math.pow(t - 1, 3) + 0.9f * (t - 1) * (t - 1);
			ModelPart p = parts.get(i);
			p.xScale *= s;
			p.yScale *= s;
			p.zScale *= s;
		}
	}
}
