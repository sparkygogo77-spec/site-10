package com.sparky.lanternring.client.melee;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.ShaderGlow;
import com.sparky.lanternring.melee.MeleeSettings;
import com.sparky.lanternring.melee.MeleeState;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 🗡 SWORDARMS (J: "effects solid and 3D, never paper-flat"): the wake of a sword cut, a curved slab of steel-blue light with
 * real thickness (two faces and both edges), swept along the pattern's arc from the cocked blade to where it is now, the old
 * end thinning and fading. Worked out from the same {@link SwingArcs} as the arm and the pose, so it follows the blade the same
 * way on every client. Its strength is the server's {@code trail} setting.
 */
public final class SwingTrails {
	private static final Identifier TEXTURE = LanternRing.id("textures/entity/melee_trail.png");
	private static final int NO_OVERLAY = 0xA0000, SEGMENTS = 14;
	/** How much of the arc (in cut, 1 the whole cut) the trail spans behind the blade. */
	private static final float LENGTH = 0.6f;

	private SwingTrails() {
	}

	record Slab(List<Vec3> inner, List<Vec3> outer, List<Vec3> normal, List<Float> fade, float alpha) {
	}

	public static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float strength = (float) MeleeSettings.CLIENT.get(MeleeSettings.TRAIL);
		if (strength <= 0.01f) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float t = mc.level.getGameTime() + partial;
		boolean firstPerson = mc.options.getCameraType().isFirstPerson();
		List<Slab> slabs = new ArrayList<>();
		for (Player p : mc.level.players()) {
			if (!p.getMainHandItem().is(ItemTags.SWORDS) || p.isInvisible()) continue;
			float sw = p.getSwingAnimation(partial);
			float cut = SwingArcs.cut(sw);
			if (sw <= 0 || cut <= 0.02f) continue;
			boolean own = p == mc.player && firstPerson;
			Slab s = slab(p, MeleeState.of(p).pattern(t), cut, partial, own, strength * (own ? 0.55f : 1f) * fadeOut(sw));
			if (s != null) slabs.add(s);
		}
		if (slabs.isEmpty()) return;
		RenderType type = RenderTypes.entityTranslucentEmissive(TEXTURE);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), type, (pose, buffer) -> {
			for (Slab s : slabs) draw(pose, buffer, s, camera);
		});
	}

	/** Past the follow-through it fades out as a whole. */
	private static float fadeOut(float sw) {
		return sw <= SwingArcs.FOLLOW ? 1 : 1 - Mth.clamp((sw - SwingArcs.FOLLOW) / (1 - SwingArcs.FOLLOW), 0, 1);
	}

	/** The slab for player {@code p}'s pattern at {@code cut} along its arc. */
	static Slab slab(Player p, int pattern, float cut, float partial, boolean own, float alpha) {
		float[] arc = SwingArcs.arc(pattern);
		boolean upright = arc[2] > 0;
		float yaw = p.getViewYRot(partial) * Mth.DEG_TO_RAD, pitch = p.getViewXRot(partial) * 0.5f * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 right = fwd.cross(new Vec3(0, 1, 0)).normalize(), up = right.cross(fwd).normalize();
		Vec3 base = p.getPosition(partial);
		Vec3 origin = own ? p.getEyePosition(partial).add(up.scale(-0.3)).add(right.scale(0.12))
				: base.add(0, p.getBbHeight() * 0.76, 0).add(right.scale(0.3));
		double reach = MeleeSettings.CLIENT.get(MeleeSettings.REACH);
		double rIn = own ? 0.75 : 0.55, rOut = rIn + 1.15 + (reach - 3) * 0.15;
		float head = Math.min(1.25f, cut), tail = Math.max(0, head - LENGTH);
		List<Vec3> inner = new ArrayList<>(), outer = new ArrayList<>(), normal = new ArrayList<>();
		List<Float> fade = new ArrayList<>();
		for (int i = 0; i <= SEGMENTS; i++) {
			float c = Mth.lerp(i / (float) SEGMENTS, head, tail);
			float a = Mth.lerp(c / 1.25f, arc[0], arc[1]) * Mth.DEG_TO_RAD;
			Vec3 dir, n;
			if (upright) {
				// Overhead: down the upright plane through the forward line, a touch to the sword side.
				dir = fwd.scale(Mth.cos(a)).add(up.scale(Mth.sin(a))).add(right.scale(0.12)).normalize();
				n = right;
			} else {
				// Across: the right side a little higher, so a forehand cuts down and a backhand comes up.
				dir = fwd.scale(Mth.cos(a)).add(right.scale(Mth.sin(a))).add(up.scale(0.22 * Mth.sin(a) - 0.08)).normalize();
				n = up;
			}
			inner.add(origin.add(dir.scale(rIn)));
			outer.add(origin.add(dir.scale(rOut)));
			normal.add(n);
			fade.add(1 - i / (float) SEGMENTS);
		}
		return new Slab(inner, outer, normal, fade, Mth.clamp(alpha, 0, 1));
	}

	private static void draw(PoseStack.Pose pose, VertexConsumer buffer, Slab s, Vec3 camera) {
		int n = s.inner.size();
		for (int i = 0; i + 1 < n; i++) {
			float f0 = s.fade.get(i), f1 = s.fade.get(i + 1);
			float a0 = s.alpha * f0 * near(s.outer.get(i), camera), a1 = s.alpha * f1 * near(s.outer.get(i + 1), camera);
			if (a0 < 0.01f && a1 < 0.01f) continue;
			// Thick at the blade, thinning to nothing at the old end.
			double h0 = 0.045 * f0, h1 = 0.045 * f1;
			Vec3 n0 = s.normal.get(i), n1 = s.normal.get(i + 1);
			Vec3 i0 = s.inner.get(i), o0 = s.outer.get(i), i1 = s.inner.get(i + 1), o1 = s.outer.get(i + 1);
			Vec3 i0t = i0.add(n0.scale(h0 * 0.5)), i0b = i0.subtract(n0.scale(h0 * 0.5)), o0t = o0.add(n0.scale(h0)), o0b = o0.subtract(n0.scale(h0));
			Vec3 i1t = i1.add(n1.scale(h1 * 0.5)), i1b = i1.subtract(n1.scale(h1 * 0.5)), o1t = o1.add(n1.scale(h1)), o1b = o1.subtract(n1.scale(h1));
			float v0 = i / (float) (n - 1), v1 = (i + 1) / (float) (n - 1);
			// The two faces, the bright outer edge, and the inner edge.
			quad(pose, buffer, camera, i0t, o0t, o1t, i1t, v0, v1, a0, a1, 0.82f);
			quad(pose, buffer, camera, i0b, o0b, o1b, i1b, v0, v1, a0, a1, 0.82f);
			quad(pose, buffer, camera, o0b, o0t, o1t, o1b, v0, v1, a0, a1, 1f);
			quad(pose, buffer, camera, i0b, i0t, i1t, i1b, v0, v1, a0 * 0.6f, a1 * 0.6f, 0.7f);
		}
	}

	/** One quad, both ways round (seen from either side). u 0-1 across it, v along the arc. */
	private static void quad(PoseStack.Pose pose, VertexConsumer b, Vec3 camera, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float v0, float v1, float a0, float a1, float bright) {
		float r = 0.82f * bright, g = 0.9f * bright, bl = 1f * bright;
		vertex(pose, b, p0, camera, 0, v0, r, g, bl, a0);
		vertex(pose, b, p1, camera, 1, v0, r, g, bl, a0);
		vertex(pose, b, p2, camera, 1, v1, r, g, bl, a1);
		vertex(pose, b, p3, camera, 0, v1, r, g, bl, a1);
		vertex(pose, b, p3, camera, 0, v1, r, g, bl, a1);
		vertex(pose, b, p2, camera, 1, v1, r, g, bl, a1);
		vertex(pose, b, p1, camera, 1, v0, r, g, bl, a0);
		vertex(pose, b, p0, camera, 0, v0, r, g, bl, a0);
	}

	/** Fades right at the camera so your own never flashes across the view. */
	private static float near(Vec3 p, Vec3 camera) {
		return Mth.clamp((float) (p.distanceTo(camera) - 0.6) / 0.8f, 0f, 1f);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, Vec3 camera, float u, float v, float r, float g, float b, float a) {
		buffer.addVertex(pose, (float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z))
				.setColor(r, g, b, a)
				.setUv(u, v)
				.setOverlay(NO_OVERLAY)
				.setLight(ShaderGlow.light(0.7f))
				.setNormal(pose, 0, 1, 0);
	}
}
