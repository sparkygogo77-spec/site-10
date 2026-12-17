package com.sparky.lanternring.client.siege;

import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.client.zombies.RotwalkerRenderer;
import com.sparky.lanternring.siege.SiegeBrute;
import com.sparky.lanternring.zombies.Rotwalker;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * 🏰 SIEGENIGHT: the brute leader. J's Cinder zombie, the same boxes and clips, in an iron-plated skin with blood-red cracks
 * (zm_brute, painted by tools/siege_textures.py), twice the size. Its tells are poses laid over the clip so each attack can be
 * read before it lands: for a slam both arms climb over its head and the body rears back, then everything drops at once; for a
 * charge the head goes down, the body leans and one arm paws, then it runs bent double with its arms swept back.
 */
public class SiegeBruteRenderer extends RotwalkerRenderer {
	public SiegeBruteRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 1.1f;
	}

	@Override
	public void extractRenderState(Rotwalker z, State s, float partial) {
		super.extractRenderState(z, s, partial);
		TexModel plated = TexModel.get("zm_brute");
		if (plated != null) s.model = plated;
		if (!(z instanceof SiegeBrute b) || z.deathTime > 0) return;
		int move = b.move();
		if (move == SiegeBrute.NONE) return;
		float age = z.tickCount - b.moveAt() + partial;
		var under = s.mod;
		s.mod = (node, name, trs) -> {
			if (under != null) under.apply(node, name, trs);
			float pitch = 0, roll = 0;
			switch (move) {
				case SiegeBrute.TELL_SLAM -> {
					float k = ease(Math.min(age / 18f, 1));
					float shake = Mth.sin(age * 2.1f) * 0.05f * k;
					if (name.startsWith("arm_left") || name.startsWith("arm_right")) pitch = -2.7f * k + shake;
					else if (name.equals("body")) pitch = 0.32f * k;
					else if (name.equals("head")) pitch = 0.35f * k;
				}
				case SiegeBrute.SLAM -> {
					float k = 1 - ease(Math.min(age / 4f, 1));
					float hold = age < 12 ? 1 : Math.max(0, 1 - (age - 12) / 8f);
					if (name.startsWith("arm_left") || name.startsWith("arm_right")) pitch = (-2.7f * k - 0.9f * (1 - k)) * hold;
					else if (name.equals("body")) pitch = (0.32f * k - 0.55f * (1 - k)) * hold;
					else if (name.equals("head")) pitch = -0.2f * (1 - k) * hold;
				}
				case SiegeBrute.TELL_CHARGE -> {
					float k = ease(Math.min(age / 10f, 1));
					if (name.equals("head")) pitch = -0.6f * k;
					else if (name.equals("body")) pitch = -0.5f * k;
					else if (name.startsWith("arm_right")) pitch = -0.6f * k + Mth.sin(age * 0.9f) * 0.7f * k;
					else if (name.startsWith("arm_left")) pitch = 0.5f * k;
				}
				case SiegeBrute.CHARGE -> {
					if (name.equals("head")) pitch = -0.5f;
					else if (name.equals("body")) pitch = -0.75f;
					else if (name.startsWith("arm_left") || name.startsWith("arm_right")) {
						pitch = 0.9f;
						roll = name.startsWith("arm_left") ? -0.3f : 0.3f;
					}
				}
				default -> {
				}
			}
			if (pitch == 0 && roll == 0) return;
			Quaternionf q = new Quaternionf().rotationZ(roll).rotateX(pitch).mul(trs[3], trs[4], trs[5], trs[6]);
			trs[3] = q.x;
			trs[4] = q.y;
			trs[5] = q.z;
			trs[6] = q.w;
		};
	}

	private static float ease(float t) {
		return t * t * (3 - 2 * t);
	}
}
