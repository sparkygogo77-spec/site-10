package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 💚 GREENPOWER: where an aimed power will land, drawn as lines of hard light lying on the ground (J, 14 Oct: "beams
 * solid, readable lines with darker cores and steady glow", never faint particles; it was a cloud of motes before,
 * which Anvil, Deluge, Black Hole, Army, Hammer and Bridge each drew their own way).
 *
 * <p>Every line is a bright band with a darker core and a low curtain of light standing on it, so it still reads from
 * first person across a field, and it drapes over the land, so a ring round a hill goes up and over it. A marker forms
 * from random points that run along its lines until they meet (J, 9 Nov), glides after the crosshair every frame
 * instead of jumping when the server speaks, and closes in on itself when you let go.
 *
 * <p>The server re-sends an aim every other tick ({@link LabFx}); one not heard from in {@link #STALE} ticks goes.
 */
public final class AimLines {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");
	private static final int STALE = 5;
	private static final float FORM = 7f, LEAVE = 5f;
	/** How high the curtain of light stands on a line, and how far the ground is looked for above and below the aim. */
	private static final double CURTAIN = 0.55;
	private static final int REACH = 7;
	/** The band's bright edge and its dark core (Corps-tinted). */
	private static final float[] EDGE = {0.22f, 1f, 0.42f}, CORE = {0.02f, 0.34f, 0.13f};

	/**
	 * A line through points (x, z offsets from the aim; y too when it doesn't lie on the ground). dashes 0 is a solid
	 * line; otherwise that many dashes round it, turning by spin radians a tick.
	 */
	record Line(double[][] points, double width, int dashes, double spin, boolean ground) {
	}

	private static final class Marker {
		String shape = "";
		Corps corps;
		List<Line> lines = List.of();
		/** Each line's height above the aim at each point, last tick and now. */
		double[][] was, now;
		Vec3 target, prev, pos;
		int lastSeen, born, stale = STALE;
		float shown, prevShown;
		boolean leaving;
	}

	private static final Map<String, Marker> MARKERS = new HashMap<>();
	private static int clock;

	private AimLines() {
	}

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(AimLines::render);
		ClientTickEvents.END_CLIENT_TICK.register(AimLines::tick);
	}

	/**
	 * Shows {@code lines} at {@code at} for a moment. key says whose marker it is, so the next call moves it; a new
	 * shape name (the next level of the Anvil) forms afresh.
	 */
	static void show(String key, String shape, Vec3 at, java.util.function.Supplier<List<Line>> lines) {
		show(key, shape, at, STALE, false, lines);
	}

	/** The same for one the server speaks of every few ticks (stale), or whose lines only grow a little (grows: no forming afresh). */
	static void show(String key, String shape, Vec3 at, int stale, boolean grows, java.util.function.Supplier<List<Line>> lines) {
		Marker m = MARKERS.get(key);
		if (m == null || m.leaving || m.pos.distanceToSqr(at) > 40 * 40) {
			MARKERS.put(key, m = new Marker());
			m.prev = m.pos = at;
			m.born = clock;
		}
		if (!m.shape.equals(shape)) {
			m.shape = shape;
			m.lines = lines.get();
			// Laid on the land at once, so a ring that grows every tick is never a frame without its heights.
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) return;
			double[][] fresh = new double[m.lines.size()][];
			for (int i = 0; i < fresh.length; i++) fresh[i] = heights(level, m.lines.get(i), m.pos);
			m.was = m.now = fresh;
			if (!grows) m.shown = Math.min(m.shown, 0.25f);
		}
		m.corps = CorpsTint.current();
		m.target = at;
		m.lastSeen = clock;
		m.stale = stale;
	}

	/** A ring of light that runs out over the land (the Shockwave's foot): whole from its first tick, radius blocks wide now. */
	static void wave(String key, Vec3 at, double radius) {
		show(key, "wave" + Math.round(radius * 20), at, 1, true, () -> List.of(circle(radius, 0.34, 0, 0), circle(Math.max(0.2, radius - 0.6), 0.14, 0, 0)));
		Marker m = MARKERS.get(key);
		m.shown = m.prevShown = 1f;
	}

	/** How many markers are up (tests). */
	public static int count() {
		return MARKERS.size();
	}

	// ---- shapes -----------------------------------------------------------------------------

	/** A closed outline on the ground through points given along and across the way the bearer faces. */
	static Line outline(Vec3 along, Vec3 across, double[][] points, double width) {
		List<double[]> out = new ArrayList<>();
		for (int i = 0; i < points.length; i++) {
			double[] a = points[i], b = points[(i + 1) % points.length];
			int steps = Math.max(1, (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) * Math.max(along.length(), across.length()) / 0.5));
			for (int s = 0; s < steps; s++) {
				double u = Mth.lerp(s / (double) steps, a[0], b[0]), v = Mth.lerp(s / (double) steps, a[1], b[1]);
				Vec3 p = along.scale(u).add(across.scale(v));
				out.add(new double[] {p.x, 0, p.z});
			}
		}
		out.add(out.getFirst());
		return new Line(out.toArray(new double[0][]), width, 0, 0, true);
	}

	/** An oval on the ground; dashes and spin as in {@link Line}. */
	static Line ring(Vec3 along, Vec3 across, double a, double b, double shift, double width, int dashes, double spin, boolean ground) {
		int n = Mth.clamp((int) (Math.PI * (a + b) / 0.45), 24, 220);
		double[][] out = new double[n + 1][];
		for (int i = 0; i <= n; i++) {
			double t = i * Math.PI * 2 / n;
			Vec3 p = along.scale(Math.cos(t) * a).add(across.scale(Math.sin(t) * b + shift));
			out[i] = new double[] {p.x, 0, p.z};
		}
		return new Line(out, width, dashes, spin, ground);
	}

	static Line circle(double radius, double width, int dashes, double spin) {
		return ring(new Vec3(1, 0, 0), new Vec3(0, 0, 1), radius, radius, 0, width, dashes, spin, true);
	}

	/** The twelve edges of a cube round the aim, half h. */
	static List<Line> cube(double h, double width) {
		List<Line> out = new ArrayList<>();
		for (double s : new double[] {-h, h}) {
			out.add(new Line(new double[][] {{-h, s, -h}, {h, s, -h}, {h, s, h}, {-h, s, h}, {-h, s, -h}}, width, 0, 0, false));
			out.add(new Line(new double[][] {{s, -h, -h}, {s, h, -h}}, width, 0, 0, false));
			out.add(new Line(new double[][] {{s, -h, h}, {s, h, h}}, width, 0, 0, false));
		}
		return out;
	}

	// ---- every tick -------------------------------------------------------------------------

	private static void tick(Minecraft mc) {
		if (mc.level == null) {
			MARKERS.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		for (Iterator<Marker> it = MARKERS.values().iterator(); it.hasNext(); ) {
			Marker m = it.next();
			if (clock - m.lastSeen > m.stale) m.leaving = true;
			m.prevShown = m.shown;
			m.shown = m.leaving ? m.shown - 1 / LEAVE : Math.min(1f, m.shown + 1 / FORM);
			if (m.shown <= 0 && m.leaving) {
				it.remove();
				continue;
			}
			m.prev = m.pos;
			m.pos = m.pos.add(m.target.subtract(m.pos).scale(0.6));
			double[][] next = new double[m.lines.size()][];
			for (int i = 0; i < next.length; i++) next[i] = heights(mc.level, m.lines.get(i), m.pos);
			m.was = m.now == null ? next : m.now;
			m.now = next;
		}
	}

	/** How far above or below the aim the ground is at each of the line's points. */
	private static double[] heights(ClientLevel level, Line line, Vec3 at) {
		double[][] p = line.points;
		double[] out = new double[p.length];
		if (!line.ground) {
			for (int i = 0; i < p.length; i++) out[i] = p[i][1];
			return out;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int lastX = Integer.MIN_VALUE, lastZ = 0;
		double last = 0;
		for (int i = 0; i < p.length; i++) {
			int x = Mth.floor(at.x + p[i][0]), z = Mth.floor(at.z + p[i][2]);
			if (x != lastX || z != lastZ) {
				last = ground(level, pos, x, Mth.floor(at.y + 0.01), z) - at.y;
				lastX = x;
				lastZ = z;
			}
			out[i] = last;
		}
		// Ease the steps between blocks so the line climbs instead of breaking.
		double[] soft = out.clone();
		for (int i = 1; i < out.length - 1; i++) soft[i] = Math.max(out[i], (out[i - 1] + out[i] + out[i + 1]) / 3);
		return soft;
	}

	private static double ground(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
		boolean inside = solid(level, pos.set(x, y, z));
		for (int d = 0; d <= REACH; d++) {
			if (inside) {
				if (!solid(level, pos.set(x, y + d + 1, z))) return y + d + 1;
			} else if (solid(level, pos.set(x, y - d - 1, z))) {
				return y - d + top(level, pos) - 1;
			}
		}
		return y;
	}

	private static double top(ClientLevel level, BlockPos pos) {
		double h = level.getBlockState(pos).getCollisionShape(level, pos).max(net.minecraft.core.Direction.Axis.Y);
		return Mth.clamp(h, 0, 1);
	}

	private static boolean solid(ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
	}

	// ---- drawing ----------------------------------------------------------------------------

	private static void render(LevelRenderContext ctx) {
		if (MARKERS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float partial = ctx.levelState().worldPartialTicks;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		RenderType type = RenderTypes.entityTranslucentEmissive(WHITE);
		for (Marker m : MARKERS.values()) {
			if (m.now == null) continue;
			float shown = Mth.clamp(Mth.lerp(partial, m.prevShown, m.shown), 0f, 1f);
			if (shown <= 0) continue;
			Vec3 at = m.prev.lerp(m.pos, partial);
			float time = clock + partial;
			PoseStack pose = ctx.poseStack();
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			Vec3 eye = cam.subtract(at);
			ctx.submitNodeCollector().submitCustomGeometry(pose, type, (p, vc) -> {
				for (int i = 0; i < m.lines.size(); i++) line(p, vc, m.lines.get(i), m.was[Math.min(i, m.was.length - 1)], m.now[i], partial, m, shown, time, eye, i);
			});
			pose.popPose();
		}
	}

	private static void line(PoseStack.Pose pose, VertexConsumer vc, Line line, double[] was, double[] now, float partial, Marker m,
			float shown, float time, Vec3 eye, int index) {
		double[][] p = line.points;
		int n = p.length - 1;
		if (was.length != now.length) was = now;
		// Letting go: the lines close in on the middle and flare as they go.
		double close = m.leaving ? 0.82 + 0.18 * shown : 1;
		float flare = m.leaving ? 1f + 0.8f * (1 - shown) : 1f;
		float alpha = m.leaving ? shown : Math.min(1f, shown * 2.5f);
		float breathe = 0.92f + 0.08f * Mth.sin(time * 0.12f + index);
		float[] edge = CorpsTint.apply(m.corps, EDGE[0], EDGE[1], EDGE[2]), core = CorpsTint.apply(m.corps, CORE[0], CORE[1], CORE[2]);
		double w = line.width * flare;
		int seed = m.born * 31 + index * 7;
		for (int i = 0; i < n; i++) {
			if (!m.leaving && shown < 1 && !reached(i, n, seed, shown)) continue;
			if (line.dashes > 0) {
				double turn = (i / (double) n + time * line.spin / (Math.PI * 2)) * line.dashes;
				if (turn - Math.floor(turn) > 0.58) continue;
			}
			double ax = p[i][0] * close, az = p[i][2] * close, bx = p[i + 1][0] * close, bz = p[i + 1][2] * close;
			double ay = Mth.lerp(partial, was[i], now[i]), by = Mth.lerp(partial, was[i + 1], now[i + 1]);
			if (line.ground) {
				ground(pose, vc, ax, ay + 0.04, az, bx, by + 0.04, bz, w, edge, core, alpha * breathe, eye);
			} else {
				beam(pose, vc, new Vec3(ax, ay, az), new Vec3(bx, by, bz), w, edge, core, alpha * breathe, eye);
			}
		}
	}

	/** While it forms, the line runs out both ways from three random points until they meet. */
	private static boolean reached(int i, int n, int seed, float shown) {
		double reach = shown * shown * 0.5;
		for (int k = 0; k < 3; k++) {
			double start = Mth.frac((seed * 0.618033988749 + k * 0.381966 + Math.sin(seed + k * 12.9898) * 0.11));
			double d = Math.abs(i / (double) n - start);
			if (Math.min(d, 1 - d) <= reach) return true;
		}
		return false;
	}

	private static void ground(PoseStack.Pose pose, VertexConsumer vc, double ax, double ay, double az, double bx, double by, double bz,
			double w, float[] edge, float[] core, float alpha, Vec3 eye) {
		double dx = bx - ax, dz = bz - az, len = Math.hypot(dx, dz);
		if (len < 1e-5) return;
		// Far off, the band widens so it never thins to a shimmer.
		double far = Mth.clamp(eye.distanceTo(new Vec3(ax, ay, az)) / 11, 1.15, 3.5);
		double half = w * 0.5 * far, inner = half * 0.45;
		double sx = -dz / len, sz = dx / len;
		// Joints overlap a little, so corners close.
		double ex = dx / len * half * 0.5, ez = dz / len * half * 0.5;
		ax -= ex;
		az -= ez;
		bx += ex;
		bz += ez;
		flat(pose, vc, ax, ay, az, bx, by, bz, sx, sz, -half, -inner, edge, alpha);
		flat(pose, vc, ax, ay, az, bx, by, bz, sx, sz, -inner, inner, core, alpha * 0.85f);
		flat(pose, vc, ax, ay, az, bx, by, bz, sx, sz, inner, half, edge, alpha);
		// The curtain of light standing on it, gone at its top.
		double top = CURTAIN * far;
		v(pose, vc, ax, ay, az, edge, alpha * 0.42f);
		v(pose, vc, bx, by, bz, edge, alpha * 0.42f);
		v(pose, vc, bx, by + top, bz, edge, 0f);
		v(pose, vc, ax, ay + top, az, edge, 0f);
	}

	private static void flat(PoseStack.Pose pose, VertexConsumer vc, double ax, double ay, double az, double bx, double by, double bz,
			double sx, double sz, double from, double to, float[] c, float alpha) {
		v(pose, vc, ax + sx * from, ay, az + sz * from, c, alpha);
		v(pose, vc, ax + sx * to, ay, az + sz * to, c, alpha);
		v(pose, vc, bx + sx * to, by, bz + sz * to, c, alpha);
		v(pose, vc, bx + sx * from, by, bz + sz * from, c, alpha);
	}

	/** A line in the air: a band turned to the eye, bright at its edges with the same dark core. */
	private static void beam(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, double w, float[] edge, float[] core, float alpha, Vec3 eye) {
		Vec3 side = b.subtract(a).cross(eye.subtract(a.lerp(b, 0.5)));
		if (side.lengthSqr() < 1e-8) return;
		double far = Mth.clamp(eye.distanceTo(a) / 11, 1.15, 3.5);
		side = side.normalize().scale(w * 0.5 * far);
		Vec3 out = side.scale(0.45);
		band(pose, vc, a, b, side.scale(-1), out.scale(-1), edge, alpha);
		band(pose, vc, a, b, out.scale(-1), out, core, alpha * 0.85f);
		band(pose, vc, a, b, out, side, edge, alpha);
	}

	private static void band(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 s0, Vec3 s1, float[] c, float alpha) {
		v(pose, vc, a.x + s0.x, a.y + s0.y, a.z + s0.z, c, alpha);
		v(pose, vc, a.x + s1.x, a.y + s1.y, a.z + s1.z, c, alpha);
		v(pose, vc, b.x + s1.x, b.y + s1.y, b.z + s1.z, c, alpha);
		v(pose, vc, b.x + s0.x, b.y + s0.y, b.z + s0.z, c, alpha);
	}

	private static void v(PoseStack.Pose pose, VertexConsumer vc, double x, double y, double z, float[] c, float alpha) {
		vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(c[0], c[1], c[2], alpha).setUv(0.5f, 0.5f)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(ShaderGlow.light(0.8f)).setNormal(pose, 0, 1, 0);
	}
}
