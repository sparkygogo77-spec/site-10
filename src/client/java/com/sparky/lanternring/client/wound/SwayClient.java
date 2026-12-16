package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.SwayState;
import com.sparky.lanternring.wound.BodyPart;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🤸 BODIES2 (J 16 Dec: "i want arm physics to be no longer limited when things die or are shot or holding things"): how a
 * body is drawn as its balance has it. It leans, stumbles and goes over the way the server says ({@link SwayState}, smooth
 * between ticks), and its arms, head and (once dead) legs swing free on top of whatever pose it had, holding something or
 * not: each one a pendulum hung from the body, flung by the body's own jolts (a round, a stumble, the fall, the landing) and
 * by rounds into it, and thrown out wide to catch itself when it is off balance. Every player sees the same: what drives it
 * (the lean, the rounds, the fall) comes from the server to all of them alike; J's arms number sets how free.
 */
public final class SwayClient {
	/** Pendulums: left arm, right arm, head, legs; each {toward its right, toward its back}, radians. */
	static final int ARM_L = 0, ARM_R = 2, HEAD = 4, LEGS = 6, N = 8;

	private static final class Body {
		final float[] a = new float[N], ao = new float[N], v = new float[N];
		float lx, lz, lxO, lzO, reach, reachO, heat;
		/** Its tilt in its own space and how fast it went, last tick; its move last tick (own space). */
		float tx, tz, twx, twz;
		Vec3 was, moved = Vec3.ZERO;
		int quiet, phase;
		boolean dead;
	}

	/** What goes along to the drawing. */
	public record Pose(float leanX, float leanZ, float[] swing, float reach, float age, int phase, boolean dead) {
	}

	static final RenderStateDataKey<Pose> POSE = RenderStateDataKey.create(() -> "lanternring sway");
	private static final Map<Integer, Body> BODIES = new HashMap<>();

	private SwayClient() {
	}

	static void clear() {
		BODIES.clear();
	}

	/** This body swings or leans just now. */
	static boolean any(int entity) {
		return BODIES.containsKey(entity);
	}

	private static float free() {
		return (float) HitClient.settings.physics.arms;
	}

	/** A round went into it: the limb hit is flung the round's way, the rest of it jolts, more the more it has taken. */
	static void hit(LivingEntity e, BodyPart part, Vec3 dir, float power) {
		if (e instanceof Player) return;
		Body b = BODIES.computeIfAbsent(e.getId(), k -> fresh(e));
		Vector3f d = Corpses.toBody(e.yBodyRot, dir.multiply(1, 0.3, 1));
		float heat = SwayState.of(e) != null ? SwayState.of(e).heat() : 0, k = Math.min(1.6f, power) * (1 + 0.4f * heat) * 0.34f;
		int limb = part.head() || part == BodyPart.NECK ? HEAD : part.arm() ? part.left() ? ARM_L : ARM_R : part.leg() ? LEGS : -1;
		for (int i = 0; i < N; i += 2) {
			// The limb hit goes the round's way; the others are jerked the other way as the trunk is.
			float share = i == limb ? 1.4f : limb < 0 ? -0.55f : -0.3f;
			if (i == HEAD && limb != HEAD) share *= 0.8f;
			b.v[i] += d.x * k * share;
			b.v[i + 1] += d.z * k * share;
		}
		b.quiet = 0;
	}

	private static Body fresh(LivingEntity e) {
		Body b = new Body();
		b.was = e.position();
		return b;
	}

	static void tick(ClientLevel level) {
		BODIES.values().removeIf(b -> ++b.quiet > 60);
		for (Entity en : level.entitiesForRendering()) {
			if (!(en instanceof LivingEntity e) || e instanceof Player) continue;
			SwayState s = SwayState.of(e);
			boolean dead = CorpseClient.lies(e);
			Body b = BODIES.get(e.getId());
			if (b == null) {
				if (s == null && !(dead && e.deathTime < 60)) continue;
				BODIES.put(e.getId(), b = fresh(e));
			}
			step(e, b, s, dead);
		}
	}

	private static void step(LivingEntity e, Body b, SwayState s, boolean dead) {
		b.dead = dead;
		b.lxO = b.lx;
		b.lzO = b.lz;
		b.reachO = b.reach;
		System.arraycopy(b.a, 0, b.ao, 0, N);
		if (!dead && s != null) {
			b.lx = s.x();
			b.lz = s.z();
			b.heat = s.heat();
			b.phase = s.phase();
		} else {
			b.lx = b.lz = 0;
			b.phase = dead ? SwayState.DOWN : SwayState.STANDS;
		}
		// Its tilt in its own space: the lean, or the fall of a body going down dead.
		float tx, tz;
		if (dead) {
			float[] t = CorpseClient.tilt(e);
			tx = t[0];
			tz = t[1];
		} else {
			Vector3f t = Corpses.toBody(e.yBodyRot, new Vec3(b.lx, 0, b.lz));
			tx = t.x;
			tz = t.z;
		}
		float wx = tx - b.tx, wz = tz - b.tz, ax = wx - b.twx, az = wz - b.twz;
		b.tx = tx;
		b.tz = tz;
		b.twx = wx;
		b.twz = wz;
		Vector3f mv = Corpses.toBody(e.yBodyRot, e.position().subtract(b.was));
		Vec3 moved = new Vec3(mv.x, mv.y, mv.z), push = moved.subtract(b.moved);
		b.was = e.position();
		b.moved = moved;
		float tall = Math.max(0.5f, e.getBbHeight()), free = free();
		// The shoulders are jolted by the trunk tipping and by the whole body being shoved; a hanging limb lags behind.
		float jx = (float) -(ax * tall * 0.8f + push.x) / 0.6f, jz = (float) -(az * tall * 0.8f + push.z) / 0.6f;
		jx = Mth.clamp(jx, -0.9f, 0.9f);
		jz = Mth.clamp(jz, -0.9f, 0.9f);
		boolean down = dead && CorpseClient.landed(e);
		float stiff = dead ? down ? 0.12f : 0.05f : 0.22f, damp = dead ? down ? 0.26f : 0.08f : 0.18f;
		float motion = 0;
		for (int i = 0; i < N; i += 2) {
			float drive = i == HEAD ? 0.6f : i == LEGS ? dead ? 0.5f : 0 : 1;
			// Alive, gravity has the arms hang straight while the trunk leans; dead, the slack pose is where they come to rest.
			float hang = dead || i == HEAD ? 0 : 0.55f;
			for (int k = 0; k < 2; k++) {
				float tilt = k == 0 ? tx : tz, target = tilt * hang;
				b.v[i + k] += (target - b.a[i + k]) * stiff - b.v[i + k] * damp + (k == 0 ? jx : jz) * drive * free;
				b.a[i + k] = Mth.clamp(b.a[i + k] + b.v[i + k], -1.7f, 1.7f);
				motion += Math.abs(b.v[i + k]) + Math.abs(b.a[i + k] - target) * 0.1f;
			}
		}
		// Off balance it throws its arms out to catch itself; going over, wide; getting up, it pushes off.
		float off = Mth.sqrt(tx * tx + tz * tz);
		float want = dead ? 0 : switch (b.phase) {
			case SwayState.FALLS -> 1;
			case SwayState.DOWN -> 0.35f;
			case SwayState.GETS_UP -> 0.7f;
			default -> Mth.clamp((off - 0.06f) / 0.38f, 0, 1);
		};
		b.reach += (want - b.reach) * 0.35f;
		if (s != null || motion > 0.01f || b.reach > 0.01f || dead && !down) b.quiet = 0;
	}

	/** At the end of the game's extract. */
	public static void extract(LivingEntity e, LivingEntityRenderState state, float partial) {
		FabricRenderState fs = (FabricRenderState) state;
		Body b = BODIES.get(e.getId());
		if (b == null) {
			if (fs.getData(POSE) != null) fs.setData(POSE, null);
			return;
		}
		float free = free();
		float[] swing = new float[N];
		for (int i = 0; i < N; i++) swing[i] = Mth.lerp(partial, b.ao[i], b.a[i]) * Math.min(1.5f, free);
		Vector3f lean = Corpses.toBody(state.bodyRot, new Vec3(Mth.lerp(partial, b.lxO, b.lx), 0, Mth.lerp(partial, b.lzO, b.lz)));
		fs.setData(POSE, new Pose(lean.x, lean.z, swing, Mth.lerp(partial, b.reachO, b.reach) * Math.min(1, free + 0.3f), e.tickCount + partial, b.phase, b.dead));
	}

	static Pose pose(Object state) {
		return state instanceof FabricRenderState f ? f.getData(POSE) : null;
	}

	/** At the end of the game's turns: tipped over its feet as far as it leans, on its side when it is down. */
	public static void lean(LivingEntityRenderState state, PoseStack stack) {
		Pose p = pose(state);
		if (p == null || p.dead || Math.abs(p.leanX) + Math.abs(p.leanZ) < 1e-4f) return;
		stack.mulPose(SwayState.tip(new Matrix4f(), p.leanX, p.leanZ, state.boundingBoxWidth));
	}

	/** For a test: this body's swing right now, or null. */
	public static float[] swing(int entity) {
		Body b = BODIES.get(entity);
		return b == null ? null : b.a.clone();
	}
}
