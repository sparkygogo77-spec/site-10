package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModParticles;
import com.sparky.lanternring.Saws;
import com.sparky.lanternring.net.RingFxPayload;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the Saw ({@link Saws}): a big upright disc of hard light, half sunk in the ground, in the
 * bearer's corps colour. A see-through body with a bright hub, curved spokes, an inner ring and a
 * rim of hooked teeth; it spins forward (the top running the way it rolls) while left-click is
 * held and winds down when it is let go. Sparks fly off its teeth where it bites the ground.
 * The server re-sends it every tick (SAW); a saw not heard from in STALE ticks is dropped.
 */
public final class SawFx {
	private static final float FADE_IN = 6f;
	private static final float FADE_OUT = 8f;
	private static final int STALE = 20;
	/** Spin while left-click is held, in radians a tick, and how quickly it spins up and winds down. */
	private static final float SPIN = 0.55f;
	private static final float SPIN_UP = 0.06f;
	private static final float SPIN_DOWN = 0.025f;
	private static final int TEETH = 28;
	private static final int SEGMENTS = TEETH * 2;
	private static final double HALF_WIDTH = 0.28;
	private static final int GRID = HardLight.GRID;

	private static final class Saw {
		Vec3 prev;
		Vec3 cur;
		Vec3 dir = new Vec3(0, 0, 1);
		Corps corps;
		boolean spinning;
		boolean up = true;
		int lastSeen;
		float shown;
		float speed;
		float angle;
		float prevAngle;
	}

	private static final Int2ObjectMap<Saw> SAWS = new Int2ObjectOpenHashMap<>();
	private static int clock;

	private SawFx() {
	}

	/** SAW, while LabFx has the effect's corps current. */
	static void handle(RingFxPayload fx) {
		Saw s = SAWS.get(fx.variant());
		if (fx.value() < 0) {
			if (s != null) {
				s.up = false;
				LabFx.burst(s.cur, 70, 0.35);
			}
			return;
		}
		if (s == null) {
			SAWS.put(fx.variant(), s = new Saw());
			s.prev = s.cur = fx.from();
			Saw saw = s;
			int id = fx.variant();
			SawSound.start(Minecraft.getInstance(), () -> saw.speed / SPIN * saw.shown, () -> SAWS.get(id) == saw ? saw.cur : null);
		}
		s.prev = s.cur;
		s.cur = fx.from();
		Vec3 d = fx.to().subtract(fx.from());
		if (d.lengthSqr() > 1e-4) s.dir = d.normalize();
		s.spinning = fx.value() > 0.5f;
		s.corps = CorpsTint.current();
		s.lastSeen = clock;
		s.up = true;
	}

	static void tick(Minecraft mc) {
		if (mc.level == null) {
			SAWS.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		RandomSource r = mc.level.getRandom();
		var it = SAWS.values().iterator();
		while (it.hasNext()) {
			Saw s = it.next();
			if (clock - s.lastSeen > STALE) s.up = false;
			s.shown = s.up ? Math.min(1f, s.shown + 1f / FADE_IN) : s.shown - 1f / FADE_OUT;
			if (s.shown <= 0) {
				it.remove();
				continue;
			}
			s.speed = s.spinning && s.up ? Math.min(SPIN, s.speed + SPIN_UP) : Math.max(0f, s.speed - SPIN_DOWN);
			s.prevAngle = s.angle;
			// Rolling forward: the top runs the way it goes.
			s.angle -= s.speed;
			if (s.speed > 0.15f) {
				Corps before = CorpsTint.enter(s.corps);
				try {
					// Sparks thrown up and back off the teeth where they bite the ground.
					Vec3 bite = s.cur.add(s.dir.scale(Saws.RADIUS * 0.92)).add(0, 0.15, 0);
					for (int i = 0; i < LabFx.count(3 * s.speed / SPIN); i++) {
						Vec3 v = s.dir.scale(-0.15 - r.nextDouble() * 0.25).add(0, 0.25 + r.nextDouble() * 0.3, 0).add(LabFx.jitter(r, 0.08));
						LabFx.spawn(i % 3 == 0 ? ModParticles.SHARD : ModParticles.MOTE, bite.add(LabFx.jitter(r, 0.3)), v);
					}
				} finally {
					CorpsTint.restore(before);
				}
			}
		}
	}

	public static void render(LevelRenderContext ctx) {
		if (SAWS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float partial = ctx.levelState().worldPartialTicks;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		float now = mc.level.getGameTime() + partial;
		int frame = HardLight.frame(now);
		for (Saw s : SAWS.values()) {
			float fade = Mth.clamp(s.shown + (s.up ? partial / FADE_IN : -partial / FADE_OUT), 0f, 1f);
			if (fade <= 0) continue;
			Vec3 mid = s.prev.lerp(s.cur, partial);
			float angle = Mth.lerp(partial, s.prevAngle, s.angle);
			float blur = s.speed / SPIN;
			PoseStack pose = ctx.poseStack();
			pose.pushPose();
			pose.translate(mid.x - cam.x, mid.y - cam.y, mid.z - cam.z);
			RenderType glass = RenderTypes.entityTranslucentEmissive(HardLight.glass(s.corps));
			Vec3 fwd = s.dir;
			Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
			ctx.submitNodeCollector().submitCustomGeometry(pose, glass, (p, vc) -> disc(p, vc, fwd, side, angle, fade, blur, frame, HardLight.face(s.corps), HardLight.edge(s.corps)));
			pose.popPose();
		}
	}

	/** A point on the disc at radius r and angle a (0 = straight ahead), w across its thickness. */
	private static Vec3 at(Vec3 fwd, Vec3 side, double r, double a, double w) {
		return fwd.scale(r * Math.cos(a)).add(0, r * Math.sin(a), 0).add(side.scale(w));
	}

	/** The rim's radius at segment i: every other segment is a tooth's tip, hooked forward. */
	private static double rim(int i) {
		return i % 2 == 0 ? Saws.RADIUS + 0.45 : Saws.RADIUS - 0.05;
	}

	/**
	 * The blade: plates of the picked construct look laid flat across the disc (so the pattern turns with it), with a hub,
	 * spokes, a groove and the hooked rim in solid neon. A brighter arc runs round the groove while it spins, so the
	 * speed reads even when the teeth blur.
	 */
	private static void disc(PoseStack.Pose pose, VertexConsumer vc, Vec3 fwd, Vec3 side, float spin, float fade, float blur, int frame,
			float[] plate, float[] edge) {
		float cell = 1f / GRID;
		float fu = (frame % GRID) * cell, fv = (frame / GRID) * cell;
		double step = Math.PI * 2 / SEGMENTS;
		double r = Saws.RADIUS;
		float s = HardLight.SOLID;
		for (int face = -1; face <= 1; face += 2) {
			double w = face * HALF_WIDTH;
			Vec3 n = side.scale(face);
			for (int i = 0; i < SEGMENTS; i++) {
				// Teeth lean back against the spin, like a real blade's hooks.
				double a0 = spin + i * step + (i % 2 == 0 ? -step * 0.45 : 0), a1 = spin + (i + 1) * step + ((i + 1) % 2 == 0 ? -step * 0.45 : 0);
				double t0 = a0 - spin, t1 = a1 - spin;
				plate(pose, vc, n, fwd, side, r * 0.18, r * 0.8, a0, a1, t0, t1, w, fu, fv, cell, plate, fade * (0.62f + 0.16f * blur));
				plate(pose, vc, n, fwd, side, r * 0.84, r * 0.95, a0, a1, t0, t1, w, fu, fv, cell, plate, fade * 0.85f);
				float arc = 0.5f + 0.5f * Mth.sin((float) (t0 * 3 + spin * 1.7));
				band(pose, vc, n, fwd, side, r * 0.8, r * 0.8, r * 0.84, r * 0.84, a0, a1, w + face * 0.01, edge, fade * (0.55f + 0.4f * Mth.lerp(blur, 0.4f, arc)));
				band(pose, vc, n, fwd, side, r * 0.95, r * 0.95, rim(i), rim(i + 1), a0, a1, w, edge, fade * 0.95f);
			}
			// Six curved spokes from the hub to the groove, so the spin reads.
			for (int k = 0; k < 6; k++) {
				double base = spin + k * Math.PI / 3;
				for (int j = 0; j < 4; j++) {
					double t0 = j / 4.0, t1 = (j + 1) / 4.0;
					double r0 = Mth.lerp(t0, r * 0.18, r * 0.8), r1 = Mth.lerp(t1, r * 0.18, r * 0.8);
					double b0 = base + t0 * 0.6, b1 = base + t1 * 0.6;
					double h0 = 0.07 / Math.max(0.3, r0 / r), h1 = 0.07 / Math.max(0.3, r1 / r);
					double ws = w + face * 0.015;
					quad(pose, vc, n, at(fwd, side, r0, b0 - h0, ws), at(fwd, side, r1, b1 - h1, ws), at(fwd, side, r1, b1 + h1, ws), at(fwd, side, r0, b0 + h0, ws),
							s, s, s, s, edge[0], edge[1], edge[2], fade * (0.9f - 0.35f * blur), 1f);
				}
			}
			// The hub: a solid boss.
			for (int i = 0; i < 12; i++) {
				double a0 = spin + i * Math.PI / 6, a1 = spin + (i + 1) * Math.PI / 6;
				band(pose, vc, n, fwd, side, 0, 0, r * 0.18, r * 0.18, a0, a1, w + face * 0.03, edge, fade);
			}
		}
		// The rim's edge, joining the two faces round the teeth.
		for (int i = 0; i < SEGMENTS; i++) {
			double a0 = spin + i * step + (i % 2 == 0 ? -step * 0.45 : 0), a1 = spin + (i + 1) * step + ((i + 1) % 2 == 0 ? -step * 0.45 : 0);
			Vec3 mid = at(fwd, side, Saws.RADIUS, (a0 + a1) / 2, 0).normalize();
			quad(pose, vc, mid, at(fwd, side, rim(i), a0, -HALF_WIDTH), at(fwd, side, rim(i + 1), a1, -HALF_WIDTH), at(fwd, side, rim(i + 1), a1, HALF_WIDTH),
					at(fwd, side, rim(i), a0, HALF_WIDTH), s, s, s, s, edge[0] * 0.7f, edge[1] * 0.7f, edge[2] * 0.7f, fade * 0.95f, 1f);
		}
	}

	/** A piece of plate between two radii, the pattern laid flat over the whole disc (t0, t1: its angles on the blade itself). */
	private static void plate(PoseStack.Pose pose, VertexConsumer vc, Vec3 n, Vec3 fwd, Vec3 side, double r0, double r1, double a0, double a1,
			double t0, double t1, double w, float fu, float fv, float cell, float[] c, float alpha) {
		double[][] k = {{r0, a0, t0}, {r0, a1, t1}, {r1, a1, t1}, {r1, a0, t0}};
		for (double[] p : k) {
			double span = 0.47 / (Saws.RADIUS + 0.5);
			vertex(pose, vc, n, at(fwd, side, p[0], p[1], w), (float) (fu + cell * (0.5 + p[0] * Math.cos(p[2]) * span)),
					(float) (fv + cell * (0.5 + p[0] * Math.sin(p[2]) * span)), c[0], c[1], c[2], alpha, 0.6f);
		}
	}

	/** A piece of solid edge from radii (r0, r1) out to (s0, s1). */
	private static void band(PoseStack.Pose pose, VertexConsumer vc, Vec3 n, Vec3 fwd, Vec3 side, double r0, double r1, double s0, double s1,
			double a0, double a1, double w, float[] c, float alpha) {
		float s = HardLight.SOLID;
		quad(pose, vc, n, at(fwd, side, r0, a0, w), at(fwd, side, r1, a1, w), at(fwd, side, s1, a1, w), at(fwd, side, s0, a0, w),
				s, s, s, s, c[0], c[1], c[2], alpha, 1f);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vc, Vec3 n, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
			float u0, float v0, float u1, float v1, float red, float green, float blue, float alpha, float glow) {
		vertex(pose, vc, n, a, u0, v0, red, green, blue, alpha, glow);
		vertex(pose, vc, n, b, u1, v0, red, green, blue, alpha, glow);
		vertex(pose, vc, n, c, u1, v1, red, green, blue, alpha, glow);
		vertex(pose, vc, n, d, u0, v1, red, green, blue, alpha, glow);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, Vec3 n, Vec3 p, float u, float v,
			float red, float green, float blue, float alpha, float glow) {
		vc.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
				.setColor(red, green, blue, alpha)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(ShaderGlow.light(glow))
				.setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
