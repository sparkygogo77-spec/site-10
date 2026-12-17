package com.sparky.lanternring.client.mob;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * SEAPOLISH: the kraken's arm round what it holds, every client alike (whom it holds is synced): a chain of blocky
 * segments from under its body to its catch, tapering, swaying in the water, pale suckers on the underside, then two
 * coils round the waist that tighten slowly. Drawn as boxes with flat shading per face, like the mod's other cube mobs.
 */
final class KrakenArm {
	private KrakenArm() {
	}

	/**
	 * @param from the arm's root, blocks from the kraken's feet (world axes)
	 * @param to   the middle of the catch, blocks from the kraken's feet
	 * @param girth the catch's width, for the coils
	 */
	static void draw(PoseStack.Pose pose, VertexConsumer vc, Vector3f from, Vector3f to, float girth, float time, int colour, int light, float thick) {
		Matrix4f m = pose.pose();
		Matrix3f nm = pose.normal();
		int segs = 16;
		Vector3f d = new Vector3f(to).sub(from);
		float len = d.length();
		// a sag under the line and a slow wave across it: the arm is heavy and in the water
		Vector3f side = new Vector3f(d).cross(0, 1, 0);
		if (side.lengthSquared() < 1e-6f) side.set(1, 0, 0);
		side.normalize();
		Vector3f prev = new Vector3f(from);
		for (int i = 1; i <= segs; i++) {
			float f = i / (float) segs;
			Vector3f p = new Vector3f(from).lerp(to, f);
			float bow = (float) Math.sin(Math.PI * f);
			p.y -= bow * len * 0.18f;
			p.add(new Vector3f(side).mul((float) Math.sin(time * 1.7f + f * 5f) * bow * len * 0.08f));
			float w = thick * (1.0f - 0.6f * f);
			box(m, nm, vc, prev, p, w, shade(colour, i % 2 == 0 ? 0.92f : 1f), shade(colour, 1.35f), light);
			prev = p;
		}
		// two coils round him, slowly tightening and turning
		float r = girth * 0.5f + thick * 0.35f;
		for (int ring = 0; ring < 2; ring++) {
			float y = to.y - 0.25f + ring * 0.45f, turn = time * 0.6f + ring * 0.7f;
			Vector3f a = null;
			for (int k = 0; k <= 10; k++) {
				double ang = turn + k * Math.PI * 2 / 10;
				Vector3f p = new Vector3f(to.x + (float) Math.cos(ang) * r, y + k * 0.02f, to.z + (float) Math.sin(ang) * r);
				if (a != null) box(m, nm, vc, a, p, thick * 0.38f, shade(colour, k % 2 == 0 ? 0.9f : 1.02f), shade(colour, 1.35f), light);
				a = p;
			}
		}
	}

	private static int shade(int argb, float k) {
		int r = Math.min(255, (int) ((argb >> 16 & 255) * k)), g = Math.min(255, (int) ((argb >> 8 & 255) * k)), b = Math.min(255, (int) ((argb & 255) * k));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** A box from a to b, w across, its underside (suckers) in {@code under}. */
	private static void box(Matrix4f m, Matrix3f nm, VertexConsumer vc, Vector3f a, Vector3f b, float w, int top, int under, int light) {
		Vector3f ax = new Vector3f(b).sub(a);
		float l = ax.length();
		if (l < 1e-4f) return;
		ax.div(l);
		Vector3f up = Math.abs(ax.y) > 0.95f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		Vector3f s = new Vector3f(ax).cross(up).normalize().mul(w * 0.5f);
		Vector3f u = new Vector3f(s).cross(ax).normalize().mul(w * 0.5f);
		if (u.y < 0) u.negate();
		// overlap the next box a little so the chain reads as one arm
		Vector3f a0 = new Vector3f(a).sub(new Vector3f(ax).mul(w * 0.15f)), b0 = new Vector3f(b).add(new Vector3f(ax).mul(w * 0.15f));
		Vector3f[] c = new Vector3f[8];
		for (int k = 0; k < 8; k++) {
			Vector3f p = new Vector3f((k & 4) == 0 ? a0 : b0);
			p.add(new Vector3f(s).mul((k & 1) == 0 ? -1 : 1)).add(new Vector3f(u).mul((k & 2) == 0 ? -1 : 1));
			c[k] = p;
		}
		Vector3f sn = new Vector3f(s).normalize(), un = new Vector3f(u).normalize();
		quad(m, nm, vc, c[2], c[3], c[7], c[6], un, top, light); // top
		quad(m, nm, vc, c[0], c[4], c[5], c[1], new Vector3f(un).negate(), under, light); // suckers
		quad(m, nm, vc, c[1], c[5], c[7], c[3], sn, shade(top, 0.85f), light);
		quad(m, nm, vc, c[0], c[2], c[6], c[4], new Vector3f(sn).negate(), shade(top, 0.8f), light);
		quad(m, nm, vc, c[4], c[6], c[7], c[5], new Vector3f(ax), shade(top, 0.9f), light);
		quad(m, nm, vc, c[0], c[1], c[3], c[2], new Vector3f(ax).negate(), shade(top, 0.9f), light);
	}

	private static void quad(Matrix4f m, Matrix3f nm, VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f n, int colour, int light) {
		Vector3f tn = nm.transform(new Vector3f(n)).normalize();
		for (Vector3f p : new Vector3f[] {a, b, c, d}) {
			Vector3f t = m.transformPosition(new Vector3f(p));
			vc.addVertex(t.x, t.y, t.z, colour, 0.5f, 0.5f, OverlayTexture.NO_OVERLAY, light, tn.x, tn.y, tn.z);
		}
	}
}
