package com.sparky.lanternring.client.feel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.feel.FeelMath;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * 🌬 FEEL: water round the legs (J's sandbox mark, 7 Dec: "swimming effects in the game around the legs not too loud
 * but ... good waves that are like framey cube water but never smaller than a block or half block"). Anything
 * standing, wading or swimming at the surface sends out rings of flat half-block water pieces that spread and fade:
 * quiet (low alpha), slow when still, quicker when moving, a bigger one on a stroke or a footfall. A first version
 * J will revise once the water physics are fixed.
 */
public final class WaterRings {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");

	private record Ring(double x, double y, double z, float radius, float strength, long start, int light) {
	}

	private static final List<Ring> RINGS = new ArrayList<>();
	private static long now;

	private WaterRings() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(WaterRings::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(WaterRings::submit);
	}

	/** The water surface's height at an entity's feet, or NaN if its legs are not at the surface. */
	static double surface(Level level, Entity e) {
		BlockPos feet = BlockPos.containing(e.getX(), e.getY() + 0.1, e.getZ());
		for (int dy = 1; dy >= -1; dy--) {
			BlockPos at = feet.above(dy);
			FluidState f = level.getFluidState(at);
			if (f.isEmpty()) continue;
			if (!level.getFluidState(at.above()).isEmpty()) return Double.NaN; // deeper than this block: not at the top
			double top = at.getY() + f.getHeight(level, at);
			// Legs in the water and the head above it.
			return top > e.getY() - 0.05 && top < e.getEyeY() ? top : Double.NaN;
		}
		return Double.NaN;
	}

	/** A ring round {@code e}'s legs, if they are at the surface. */
	public static void splash(Entity e, float strength) {
		if (e.level() == null || Feel.waterScale() <= 0f) return;
		double top = surface(e.level(), e);
		if (Double.isNaN(top)) return;
		float base = Feel.num("water.radius", 2.5f) * (0.6f + 0.4f * strength) * Math.max(1f, e.getBbWidth() / 0.6f * 0.5f);
		BlockPos at = BlockPos.containing(e.getX(), top + 0.1, e.getZ());
		// The world's light where the ring is (so it is dark at night and in caves), never full bright.
		int light = (e.level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at) << 4) | (e.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, at) << 20);
		RINGS.add(new Ring(e.getX(), top, e.getZ(), base, Math.min(1.5f, strength), now, light));
		if (RINGS.size() > 96) RINGS.remove(0);
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			RINGS.clear();
			return;
		}
		if (mc.isPaused()) return;
		now++;
		float life = Feel.num("water.life", 26f);
		RINGS.removeIf(r -> now - r.start > life);
		if (Feel.waterScale() <= 0f) return;
		int still = Math.max(4, Math.round(Feel.num("water.every_still", 22f)));
		int moving = Math.max(2, Math.round(Feel.num("water.every_moving", 6f)));
		double range = Feel.num("water.range", 24f);
		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(range))) {
			if (!e.isInWater() || !e.isAlive()) continue;
			boolean moves = e.getDeltaMovement().horizontalDistanceSqr() > 0.0009;
			int every = moves ? moving : still;
			if ((now + e.getId()) % every == 0) splash(e, moves ? 0.6f : 0.3f);
		}
	}

	private static void submit(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || RINGS.isEmpty()) return;
		float scale = Feel.waterScale();
		if (scale <= 0f) return;
		float t = now + ctx.levelState().worldPartialTicks;
		float life = Feel.num("water.life", 26f);
		float alphaMax = Feel.num("water.alpha", 0.32f) * Math.min(1f, scale);
		float height = Feel.num("water.height", 0.125f);
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		// Every ring's pieces on the half-block grid; one piece per cell, the strongest wins.
		List<float[]> pieces = new ArrayList<>();
		for (Ring r : RINGS) {
			float age = (t - r.start) / life;
			if (age < 0 || age > 1) continue;
			float radius = 0.5f + (r.radius - 0.5f) * FeelMath.smooth(age) * scale;
			float alpha = alphaMax * r.strength * (1f - age) * (age < 0.15f ? age / 0.15f : 1f);
			if (alpha < 0.02f) continue;
			Set<Long> cells = new HashSet<>();
			int steps = Math.max(8, (int) Math.ceil(radius * Math.PI * 2 / 0.5));
			for (int i = 0; i < steps; i++) {
				double a = i * Math.PI * 2 / steps;
				double gx = FeelMath.snapHalf(r.x + Math.cos(a) * radius), gz = FeelMath.snapHalf(r.z + Math.sin(a) * radius);
				if (!cells.add(Math.round(gx * 2) * 1_000_003L + Math.round(gz * 2))) continue;
				// A crest: the piece rises a touch on the ring's front edge.
				float lift = height * (1f - age);
				pieces.add(new float[] {(float) (gx - cam.x), (float) (r.y - cam.y), (float) (gz - cam.z), lift, alpha, r.light});
			}
		}
		if (pieces.isEmpty()) return;
		PoseStack pose = ctx.poseStack();
		IrisIds.cleared(() -> ctx.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.entityTranslucent(WHITE), (p, vc) -> {
			for (float[] c : pieces) slab(p, vc, c[0], c[1], c[2], FeelMath.halfBlock(0.5), Math.max(0.0625f, c[3]), c[4], (int) c[5]);
		}));
	}

	/** A flat half-block piece of water: top and four sides, pale blue, see-through. */
	private static void slab(PoseStack.Pose p, VertexConsumer vc, float x, float y, float z, float size, float h, float a, int light) {
		float x1 = x + size, z1 = z + size, y0 = y - 0.02f, y1 = y + h;
		float r = 0.70f, g = 0.86f, b = 1f;
		quad(p, vc, x, y1, z, x, y1, z1, x1, y1, z1, x1, y1, z, 0, 1, 0, r, g, b, a, light);
		float side = a * 0.7f;
		quad(p, vc, x, y0, z, x1, y0, z, x1, y1, z, x, y1, z, 0, 0, -1, r, g, b, side, light);
		quad(p, vc, x1, y0, z1, x, y0, z1, x, y1, z1, x1, y1, z1, 0, 0, 1, r, g, b, side, light);
		quad(p, vc, x, y0, z1, x, y0, z, x, y1, z, x, y1, z1, -1, 0, 0, r, g, b, side, light);
		quad(p, vc, x1, y0, z, x1, y0, z1, x1, y1, z1, x1, y1, z, 1, 0, 0, r, g, b, side, light);
	}

	private static void quad(PoseStack.Pose p, VertexConsumer vc, float ax, float ay, float az, float bx, float by, float bz,
			float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz, float r, float g, float b, float a, int light) {
		v(p, vc, ax, ay, az, 0, 0, nx, ny, nz, r, g, b, a, light);
		v(p, vc, bx, by, bz, 0, 1, nx, ny, nz, r, g, b, a, light);
		v(p, vc, cx, cy, cz, 1, 1, nx, ny, nz, r, g, b, a, light);
		v(p, vc, dx, dy, dz, 1, 0, nx, ny, nz, r, g, b, a, light);
	}

	private static void v(PoseStack.Pose p, VertexConsumer vc, float x, float y, float z, float u, float w, float nx, float ny, float nz,
			float r, float g, float b, float a, int light) {
		vc.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
	}

	/** Live rings (tests). */
	public static int count() {
		return RINGS.size();
	}
}
