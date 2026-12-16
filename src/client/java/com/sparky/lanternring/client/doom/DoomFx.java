package com.sparky.lanternring.client.doom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.ShaderGlow;
import com.sparky.lanternring.doom.DoomBoss;
import com.sparky.lanternring.doom.DoomNet;
import com.sparky.lanternring.doom.DoomPowers;
import com.sparky.lanternring.doom.DoomTuning;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 🎭 DOOMGAME: what every player sees of Doom's powers, drawn from the server's Cast and Fx messages (DoomPowers):
 * beams as glow volumes (a wide soft haze, a glow, a white-green core and crackling arcs round it), the hit's flare,
 * the two rune circles turning against each other at each casting hand (J's rune: a cross with small crosses inside,
 * no star), the lightning they throw, the sphere growing and flying, the nova's ring, and the boss's tells.
 */
public final class DoomFx {
	private static final Identifier BEAM = LanternRing.id("textures/misc/doom/beam.png");
	private static final Identifier FLARE = LanternRing.id("textures/misc/doom/flare.png");
	private static final Identifier WRIST = LanternRing.id("textures/misc/doom/rune_wrist.png");
	private static final Identifier PALM = LanternRing.id("textures/misc/doom/rune_palm.png");
	private static final float GR = 0.32f, GG = 1f, GB = 0.52f, CR = 0.9f, CG = 1f, CB = 0.93f;

	private static final class CastS {
		int power, phase;
		float charge;
		Vec3 a, b, pa, pb;
		long at;
	}

	private record Bolt(Vec3 from, Vec3 to, long born, int seed) {
	}

	private static final class Ball {
		final int owner;
		Vec3 pos, prev, vel;
		float scale;
		long at;

		Ball(int owner, Vec3 pos, Vec3 vel, float scale, long at) {
			this.owner = owner;
			this.pos = pos;
			this.prev = pos;
			this.vel = vel;
			this.scale = scale;
			this.at = at;
		}
	}

	private record Ring(Vec3 at, float r, long born, int life, boolean flash) {
	}

	private static final Map<Integer, CastS> CASTS = new HashMap<>();
	private static final Map<Integer, Long> TELLS = new HashMap<>();
	private static final List<Bolt> BOLTS = new ArrayList<>();
	private static final List<Ball> BALLS = new ArrayList<>();
	private static final List<Ring> RINGS = new ArrayList<>();

	private DoomFx() {
	}

	private static long now() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0 : mc.level.getGameTime();
	}

	static void cast(DoomNet.Cast p) {
		if (p.phase() == 0) {
			CASTS.remove(p.entity());
			return;
		}
		CastS s = CASTS.get(p.entity());
		if (s == null) {
			s = new CastS();
			s.a = p.a();
			s.b = p.b();
			CASTS.put(p.entity(), s);
		}
		s.pa = s.a;
		s.pb = s.b;
		s.a = p.a();
		s.b = p.b();
		s.power = p.power();
		s.phase = p.phase();
		s.charge = p.charge();
		s.at = now();
	}

	static void fx(DoomNet.Fx p) {
		long t = now();
		switch (p.kind()) {
			case DoomNet.Fx.BOLT -> BOLTS.add(new Bolt(p.from(), p.to(), t, (int) (t * 31 + p.from().hashCode())));
			case DoomNet.Fx.SPHERE -> {
				Ball best = null;
				double bd = 9;
				for (Ball b : BALLS) {
					if (b.owner != p.entity()) continue;
					double d = b.pos.add(b.vel).distanceToSqr(p.from());
					if (d < bd) {
						bd = d;
						best = b;
					}
				}
				if (best == null) BALLS.add(new Ball(p.entity(), p.from(), p.to(), p.value(), t));
				else {
					best.prev = best.pos;
					best.pos = p.from();
					best.vel = p.to();
					best.at = t;
				}
			}
			case DoomNet.Fx.SPHERE_BURST -> {
				RINGS.add(new Ring(p.from(), p.value() * 1.6f, t, 14, true));
				BALLS.removeIf(b -> b.owner == p.entity() && b.pos.distanceToSqr(p.from()) < 16);
			}
			case DoomNet.Fx.NOVA -> {
				RINGS.add(new Ring(p.from().add(0, 0.2, 0), p.value(), t, 16, true));
				RINGS.add(new Ring(p.from().add(0, 1.2, 0), p.value() * 0.7f, t, 12, false));
			}
			case DoomNet.Fx.PHASE -> RINGS.add(new Ring(p.from().add(0, 0.2, 0), 9f, t, 24, true));
			case DoomNet.Fx.TELL -> TELLS.put(p.entity(), t);
			case DoomNet.Fx.TUMBLE -> {
				Minecraft mc = Minecraft.getInstance();
				if (mc.player != null && mc.player.getId() == p.entity()) {
					DoomTumble.begin((float) p.to().x, (float) p.to().y, (float) p.to().z);
					com.sparky.lanternring.client.RingShake.kick(3f);
				}
			}
			case DoomNet.Fx.SLICE -> {
				DoomTumble.singe(p.entity());
				DoomTumble.singe((int) p.value());
				RINGS.add(new Ring(p.from(), 0.9f, t, 8, false));
			}
			default -> {
			}
		}
	}

	/** 0 not casting, 1 charging, 2 firing (the suit's eyes brighten). */
	static int castingPhase(int entity) {
		CastS s = CASTS.get(entity);
		return s == null ? 0 : s.phase;
	}

	/** For the poses: what an entity is casting (null when nothing). */
	static int[] casting(int entity) {
		CastS s = CASTS.get(entity);
		return s == null ? null : new int[] {s.power, s.phase, Math.round(s.charge * 100)};
	}

	/**
	 * J, 16 Dec: "make sure dooms feet have the sparks under because he flys with thrusters". Everyone in the suit (and
	 * the boss) who is off the ground and not dropping fast: a short flame jet under each foot, sparks falling off it.
	 */
	static List<Entity> thrusting(Minecraft mc) {
		List<Entity> out = new ArrayList<>();
		if (mc.level == null || DoomTuning.THRUST.get() <= 0) return out;
		for (int id : DoomClient.suited()) {
			Entity e = mc.level.getEntity(id);
			if (e instanceof LivingEntity l && airborne(l) && !l.isFallFlying()) out.add(e);
		}
		for (Entity e : mc.level.entitiesForRendering()) if (e instanceof DoomBoss b && airborne(b)) out.add(e);
		return out;
	}

	private static boolean airborne(LivingEntity e) {
		return e.isAlive() && !e.onGround() && !e.isPassenger() && !e.isInWater() && !e.isSpectator() && e.getY() - e.yo > -0.35;
	}

	/** Under each foot: [left, right], from the body's turn this frame. */
	static Vec3[] feet(Entity e, float partial) {
		float yaw = (e instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot()) * Mth.DEG_TO_RAD;
		double scale = e.getBbHeight() / 1.8;
		Vec3 side = new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw)).scale(0.12 * scale);
		Vec3 at = e.getPosition(partial).add(0, 0.02, 0);
		return new Vec3[] {at.add(side), at.subtract(side)};
	}

	static void tick(Minecraft mc) {
		if (mc.level == null) return;
		long t = now();
		var rnd = mc.level.getRandom();
		for (Entity e : thrusting(mc)) {
			for (Vec3 f : feet(e, 1f)) {
				mc.level.addParticle(ParticleTypes.SMALL_FLAME, f.x, f.y - 0.1, f.z, (rnd.nextDouble() - 0.5) * 0.02, -0.12 - rnd.nextDouble() * 0.08, (rnd.nextDouble() - 0.5) * 0.02);
				if (rnd.nextInt(2) == 0) mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, f.x, f.y - 0.25, f.z, (rnd.nextDouble() - 0.5) * 0.25, -0.2 - rnd.nextDouble() * 0.2, (rnd.nextDouble() - 0.5) * 0.25);
				if (rnd.nextInt(9) == 0) mc.level.addParticle(ParticleTypes.LAVA, f.x, f.y - 0.2, f.z, 0, 0, 0);
			}
		}
		CASTS.values().removeIf(s -> t - s.at > 6);
		BOLTS.removeIf(b -> t - b.born > 7);
		BALLS.removeIf(b -> t - b.at > 4);
		RINGS.removeIf(r -> t - r.born > r.life);
		TELLS.entrySet().removeIf(e -> t - e.getValue() > 80);
		// Sparks and embers where the beams land.
		for (CastS s : CASTS.values()) {
			if (s.phase != 2 || s.power > 1) continue;
			for (Vec3 at : s.power == 1 ? new Vec3[] {s.a, s.b} : new Vec3[] {s.a}) {
				var r = mc.level.getRandom();
				mc.level.addParticle(ParticleTypes.END_ROD, at.x, at.y + 0.1, at.z, (r.nextDouble() - 0.5) * 0.3, r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.3);
				if (r.nextInt(3) == 0) mc.level.addParticle(ParticleTypes.LAVA, at.x, at.y + 0.1, at.z, 0, 0, 0);
				mc.level.addParticle(ParticleTypes.SMALL_FLAME, at.x, at.y + 0.1, at.z, (r.nextDouble() - 0.5) * 0.1, 0.05, (r.nextDouble() - 0.5) * 0.1);
			}
		}
	}

	static void clear() {
		DoomTumble.clear();
		CASTS.clear();
		TELLS.clear();
		BOLTS.clear();
		BALLS.clear();
		RINGS.clear();
	}

	// ---- drawing -------------------------------------------------------------------------------------------------------

	/** A hand, from the entity's pose this frame (the server's DoomPowers.hand, with the partial tick). */
	static Vec3 hand(Entity e, boolean right, float partial, Vec3 look) {
		Vec3 side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
		double scale = e.getBbHeight() / 1.8;
		return e.getEyePosition(partial).add(look.scale(0.55 * scale)).add(side.scale((right ? 0.36 : -0.36) * scale)).add(0, -0.38 * scale, 0);
	}

	static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		boolean tells = !TELLS.isEmpty();
		List<Entity> jets = thrusting(mc);
		if (CASTS.isEmpty() && BOLTS.isEmpty() && BALLS.isEmpty() && RINGS.isEmpty() && !tells && jets.isEmpty()) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		List<Vec3[]> jetLines = new ArrayList<>();
		float size = (float) DoomTuning.THRUST.get();
		for (Entity e : jets) {
			for (Vec3 f : feet(e, partial)) {
				float flick = 0.8f + 0.2f * Mth.sin((mc.level.getGameTime() + partial) * 2.3f + f.hashCode() % 7);
				jetLines.add(new Vec3[] {f, f.add(0, -0.55 * size * flick, 0)});
			}
		}
		Vec3 cam = context.levelState().cameraRenderState.pos;
		float time = mc.level.getGameTime() + partial;
		long t = mc.level.getGameTime();

		// What each caster's hands are doing this frame.
		List<Runes> runes = new ArrayList<>();
		List<Beam> beams = new ArrayList<>();
		List<Glow> glows = new ArrayList<>();
		List<Ring> ringsNow = new ArrayList<>();
		for (Map.Entry<Integer, CastS> en : CASTS.entrySet()) {
			Entity e = mc.level.getEntity(en.getKey());
			if (e == null) continue;
			CastS s = en.getValue();
			Vec3 look = e.getViewVector(partial);
			Vec3 a = s.pa.lerp(s.a, partial), b = s.pb.lerp(s.b, partial);
			DoomPowers.Power power = DoomPowers.Power.values()[Mth.clamp(s.power, 0, 3)];
			float open = s.phase == 2 ? 1f : Mth.clamp(s.charge * 1.2f, 0.15f, 1f);
			Vec3 hr = hand(e, true, partial, look), hl = hand(e, false, partial, look);
			switch (power) {
				case GAUNTLET -> {
					runes.add(new Runes(hr, a.subtract(hr).normalize(), open));
					if (s.phase == 2) beams.add(new Beam(hr, a, e.getId()));
				}
				case TWIN -> {
					// The twin's first beam is the left hand's, its second the right's: side by side, never crossing.
					runes.add(new Runes(hl, a.subtract(hl).normalize(), open));
					runes.add(new Runes(hr, b.subtract(hr).normalize(), open));
					if (s.phase == 2) {
						beams.add(new Beam(hl, a, e.getId()));
						beams.add(new Beam(hr, b, e.getId() + 7));
					}
				}
				case SPHERE -> {
					runes.add(new Runes(hl, look, open * 0.8f));
					runes.add(new Runes(hr, look, open * 0.8f));
					Vec3 mid = hl.add(hr).scale(0.5).add(look.scale(0.25));
					glows.add(new Glow(mid, 0.25f + 0.85f * s.charge, 1f));
					glows.add(new Glow(mid, (0.25f + 0.85f * s.charge) * 0.4f, 2f));
					for (int i = 0; i < 6; i++) {
						double ang = time * 0.25 + i * Math.PI / 3;
						Vec3 orb = mid.add(Math.cos(ang) * (0.5 + 0.3 * s.charge), Math.sin(ang * 1.3) * 0.3, Math.sin(ang) * (0.5 + 0.3 * s.charge));
						glows.add(new Glow(orb, 0.12f, 1f));
					}
				}
				case NOVA -> {
					runes.add(new Runes(hl, new Vec3(0, -1, 0), open));
					runes.add(new Runes(hr, new Vec3(0, -1, 0), open));
					Vec3 chest = e.position().add(0, e.getBbHeight() * 0.55, 0);
					glows.add(new Glow(chest, 0.6f + 1.4f * s.charge, 1f));
					ringsNow.add(new Ring(e.position().add(0, 0.15, 0), 0.8f + 4f * (1 - s.charge), t, 1, false));
				}
			}
		}
		// The boss's tells: the circles open at both hands and the hands light, before the move lands.
		if (tells) {
			for (Map.Entry<Integer, Long> en : TELLS.entrySet()) {
				if (!(mc.level.getEntity(en.getKey()) instanceof DoomBoss boss) || boss.tell() <= 0) continue;
				float open = Mth.clamp((time - en.getValue()) / 12f, 0.1f, 1f);
				Vec3 look = boss.getViewVector(partial);
				Vec3 hr = hand(boss, true, partial, look), hl = hand(boss, false, partial, look);
				runes.add(new Runes(hr, look, open));
				runes.add(new Runes(hl, look, open));
				glows.add(new Glow(hr, 0.5f * open + 0.1f * Mth.sin(time * 0.9f), 1f));
				glows.add(new Glow(hl, 0.5f * open + 0.1f * Mth.sin(time * 0.9f + 1), 1f));
			}
		}
		for (Ball ball : BALLS) {
			Vec3 p = ball.prev.lerp(ball.pos, partial);
			glows.add(new Glow(p, 1.1f * ball.scale, 1f));
			glows.add(new Glow(p, 0.45f * ball.scale, 2f));
		}

		PoseStack ps = context.poseStack();
		var collector = context.submitNodeCollector();
		collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(BEAM), (pose, buf) -> {
			for (Beam bm : beams) beam(pose, buf, bm, cam, time);
			for (Bolt bo : BOLTS) bolt(pose, buf, bo, cam, t, partial);
			for (Ball ball : BALLS) {
				Vec3 p = ball.prev.lerp(ball.pos, partial);
				ribbon(pose, buf, List.of(p.subtract(ball.vel.scale(2.5)), p), cam, 0.35f * ball.scale, GR, GG, GB, 0.6f);
			}
			for (Ring r : RINGS) flatRing(pose, buf, r, cam, t, partial);
			// The thrusters: an orange haze and a white-hot core, short, under each foot.
			for (Vec3[] j : jetLines) {
				ribbon(pose, buf, List.of(j[0], j[1]), cam, 0.13f * size, 1f, 0.45f, 0.12f, 0.7f);
				ribbon(pose, buf, List.of(j[0], j[0].lerp(j[1], 0.6)), cam, 0.05f * size, 1f, 0.92f, 0.65f, 1f);
			}
			for (Ring r : ringsNow) flatRing(pose, buf, r, cam, t, 0);
		});
		collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(FLARE), (pose, buf) -> {
			for (Beam bm : beams) {
				float f = 1f + 0.15f * Mth.sin(time * 1.7f + bm.seed);
				billboard(pose, buf, bm.to, cam, 1.5f * f, GR, GG, GB, 0.9f);
				billboard(pose, buf, bm.to, cam, 0.6f * f, CR, CG, CB, 1f);
				billboard(pose, buf, bm.to, cam, 3.5f, GR, GG, GB, 0.22f);
				billboard(pose, buf, bm.from, cam, 0.55f * f, CR, CG, CB, 0.9f);
			}
			for (Vec3[] j : jetLines) billboard(pose, buf, j[0].add(0, -0.06, 0), cam, 0.32f * size, 1f, 0.6f, 0.2f, 0.85f);
			for (Glow g : glows) {
				if (g.kind == 2f) billboard(pose, buf, g.at, cam, g.size, CR, CG, CB, 1f);
				else billboard(pose, buf, g.at, cam, g.size, GR, GG, GB, 0.85f);
			}
			for (Ring r : RINGS) {
				float k = (t - r.born + partial) / r.life;
				if (r.flash && k < 0.35f) billboard(pose, buf, r.at.add(0, 1, 0), cam, r.r * 0.9f * (1 - k), CR, CG, CB, 1 - k / 0.35f);
			}
		});
		collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(WRIST), (pose, buf) -> {
			for (Runes r : runes) disc(pose, buf, r.at.subtract(r.dir.scale(0.06)), r.dir, 0.5f * r.open, time * 0.05f, cam, GR, GG, GB, 0.95f * r.open);
		});
		collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(PALM), (pose, buf) -> {
			for (Runes r : runes) disc(pose, buf, r.at.add(r.dir.scale(0.32)), r.dir, 0.3f * r.open, -time * 0.085f, cam, CR, CG, CB, 0.95f * r.open);
		});
	}

	private record Runes(Vec3 at, Vec3 dir, float open) {
	}

	private record Beam(Vec3 from, Vec3 to, int seed) {
	}

	private record Glow(Vec3 at, float size, float kind) {
	}

	/** A beam: haze, glow, core, and three crackling arcs that change every two ticks. */
	private static void beam(PoseStack.Pose pose, VertexConsumer buf, Beam b, Vec3 cam, float time) {
		List<Vec3> line = List.of(b.from, b.to);
		float pulse = 1f + 0.08f * Mth.sin(time * 2.1f + b.seed);
		ribbon(pose, buf, line, cam, 0.95f * pulse, GR, GG, GB, 0.2f);
		ribbon(pose, buf, line, cam, 0.42f * pulse, GR, GG, GB, 0.75f);
		ribbon(pose, buf, line, cam, 0.17f, CR, CG, CB, 1f);
		Vec3 way = b.to.subtract(b.from);
		double len = way.length();
		if (len < 0.5) return;
		Vec3 dir = way.scale(1 / len);
		Vec3 u = dir.cross(new Vec3(0, 1, 0));
		u = u.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : u.normalize();
		Vec3 v = dir.cross(u);
		int beat = (int) (time / 2);
		for (int k = 0; k < 3; k++) {
			List<Vec3> arc = new ArrayList<>();
			int n = Math.max(3, (int) (len / 0.8));
			for (int i = 0; i <= n; i++) {
				double s = i / (double) n;
				double ang = hash(beat * 7 + k * 131 + i) * Math.PI * 2;
				double r = (i == 0 || i == n) ? 0 : 0.12 + 0.22 * hash(beat * 13 + k * 17 + i * 3);
				arc.add(b.from.add(way.scale(s)).add(u.scale(Math.cos(ang) * r)).add(v.scale(Math.sin(ang) * r)));
			}
			ribbon(pose, buf, arc, cam, 0.035f, CR, CG, CB, 0.9f);
		}
	}

	private static void bolt(PoseStack.Pose pose, VertexConsumer buf, Bolt b, Vec3 cam, long t, float partial) {
		float k = (t - b.born + partial) / 7f;
		if (k > 1) return;
		Vec3 way = b.to.subtract(b.from);
		double len = way.length();
		if (len < 0.1) return;
		Vec3 dir = way.scale(1 / len);
		Vec3 u = dir.cross(new Vec3(0, 1, 0));
		u = u.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : u.normalize();
		Vec3 v = dir.cross(u);
		int beat = b.seed + (int) ((t - b.born) / 2);
		List<Vec3> pts = new ArrayList<>();
		int n = Math.max(4, (int) (len / 0.6));
		for (int i = 0; i <= n; i++) {
			double s = i / (double) n;
			double r = (i == 0 || i == n) ? 0 : (hash(beat * 11 + i) - 0.5) * 0.9 * Math.sin(s * Math.PI) + 0.1;
			double r2 = (i == 0 || i == n) ? 0 : (hash(beat * 5 + i * 7) - 0.5) * 0.9 * Math.sin(s * Math.PI);
			pts.add(b.from.add(way.scale(s)).add(u.scale(r)).add(v.scale(r2)));
		}
		float a = 1 - k;
		ribbon(pose, buf, pts, cam, 0.22f, GR, GG, GB, 0.5f * a);
		ribbon(pose, buf, pts, cam, 0.05f, CR, CG, CB, a);
	}

	/** A ring on the ground growing out from the middle, fading (the nova, the burst, the boss's phase). */
	private static void flatRing(PoseStack.Pose pose, VertexConsumer buf, Ring r, Vec3 cam, long t, float partial) {
		float k = r.life <= 1 ? 1f : Mth.clamp((t - r.born + partial) / r.life, 0f, 1f);
		float ease = 1 - (1 - k) * (1 - k);
		float rad = r.life <= 1 ? r.r : Math.max(0.2f, r.r * ease);
		float w = r.life <= 1 ? 0.25f : 0.3f + 1.6f * (1 - k);
		float a = r.life <= 1 ? 0.6f : (1 - k) * 0.9f;
		int seg = 48;
		for (int i = 0; i < seg; i++) {
			double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
			Vec3 i0 = r.at.add(Math.cos(a0) * (rad - w), 0, Math.sin(a0) * (rad - w)), o0 = r.at.add(Math.cos(a0) * (rad + w), 0, Math.sin(a0) * (rad + w));
			Vec3 i1 = r.at.add(Math.cos(a1) * (rad - w), 0, Math.sin(a1) * (rad - w)), o1 = r.at.add(Math.cos(a1) * (rad + w), 0, Math.sin(a1) * (rad + w));
			quad(pose, buf, cam, i0, o0, o1, i1, 0f, 1f, GR, GG, GB, a);
			quad(pose, buf, cam, i1, o1, o0, i0, 0f, 1f, GR, GG, GB, a);
		}
	}

	/** A camera-facing strip through the points (the beam texture's falloff across it). */
	private static void ribbon(PoseStack.Pose pose, VertexConsumer buf, List<Vec3> pts, Vec3 cam, float half, float r, float g, float b, float a) {
		int n = pts.size();
		if (n < 2) return;
		Vec3[] side = new Vec3[n];
		for (int i = 0; i < n; i++) {
			Vec3 along = pts.get(Math.min(i + 1, n - 1)).subtract(pts.get(Math.max(i - 1, 0)));
			Vec3 s = along.cross(cam.subtract(pts.get(i)));
			side[i] = s.lengthSqr() < 1e-10 ? Vec3.ZERO : s.normalize().scale(half);
		}
		for (int i = 0; i + 1 < n; i++) {
			float a0 = a * near(pts.get(i), cam), a1 = a * near(pts.get(i + 1), cam);
			Vec3 p0 = pts.get(i), p1 = pts.get(i + 1);
			v(pose, buf, p0.subtract(side[i]), cam, 0, 0, r, g, b, a0);
			v(pose, buf, p0.add(side[i]), cam, 0, 1, r, g, b, a0);
			v(pose, buf, p1.add(side[i + 1]), cam, 1, 1, r, g, b, a1);
			v(pose, buf, p1.subtract(side[i + 1]), cam, 1, 0, r, g, b, a1);
		}
	}

	private static void billboard(PoseStack.Pose pose, VertexConsumer buf, Vec3 at, Vec3 cam, float size, float r, float g, float b, float a) {
		Vec3 view = at.subtract(cam);
		if (view.lengthSqr() < 1e-4) return;
		view = view.normalize();
		Vec3 u = view.cross(Math.abs(view.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize().scale(size / 2);
		Vec3 w = view.cross(u).normalize().scale(size / 2);
		float fade = near(at, cam);
		v(pose, buf, at.subtract(u).subtract(w), cam, 0, 0, r, g, b, a * fade);
		v(pose, buf, at.subtract(u).add(w), cam, 0, 1, r, g, b, a * fade);
		v(pose, buf, at.add(u).add(w), cam, 1, 1, r, g, b, a * fade);
		v(pose, buf, at.add(u).subtract(w), cam, 1, 0, r, g, b, a * fade);
	}

	/** A textured disc facing along dir, turned by rot; both faces. */
	private static void disc(PoseStack.Pose pose, VertexConsumer buf, Vec3 at, Vec3 dir, float radius, float rot, Vec3 cam, float r, float g, float b, float a) {
		if (radius < 0.01f) return;
		Vec3 u = dir.cross(Math.abs(dir.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
		Vec3 w = dir.cross(u).normalize();
		Vec3 x = u.scale(Math.cos(rot)).add(w.scale(Math.sin(rot))).scale(radius);
		Vec3 y = w.scale(Math.cos(rot)).subtract(u.scale(Math.sin(rot))).scale(radius);
		Vec3 p0 = at.subtract(x).subtract(y), p1 = at.subtract(x).add(y), p2 = at.add(x).add(y), p3 = at.add(x).subtract(y);
		quad(pose, buf, cam, p0, p1, p2, p3, 0, 1, r, g, b, a);
		v(pose, buf, p3, cam, 1, 0, r, g, b, a);
		v(pose, buf, p2, cam, 1, 1, r, g, b, a);
		v(pose, buf, p1, cam, 0, 1, r, g, b, a);
		v(pose, buf, p0, cam, 0, 0, r, g, b, a);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer buf, Vec3 cam, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float v0, float v1, float r, float g, float b, float a) {
		v(pose, buf, p0, cam, 0, v0, r, g, b, a);
		v(pose, buf, p1, cam, 0, v1, r, g, b, a);
		v(pose, buf, p2, cam, 1, v1, r, g, b, a);
		v(pose, buf, p3, cam, 1, v0, r, g, b, a);
	}

	private static void v(PoseStack.Pose pose, VertexConsumer buf, Vec3 p, Vec3 cam, float u, float vv, float r, float g, float b, float a) {
		buf.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).setColor(r, g, b, Mth.clamp(a, 0f, 1f)).setUv(u, vv)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(ShaderGlow.light()).setNormal(pose, 0, 1, 0);
	}

	/** Fades what is right at the camera, so your own beam does not fill the screen as it leaves your hand. */
	private static float near(Vec3 p, Vec3 cam) {
		return Mth.clamp((float) (p.distanceTo(cam) - 0.25) / 0.6f, 0f, 1f);
	}

	private static double hash(int i) {
		int h = i * 0x27d4eb2d;
		h ^= h >>> 15;
		h *= 0x165667b1;
		h ^= h >>> 13;
		return (h & 0xFFFF) / 65535.0;
	}

	/** Whether a living entity is casting anything right now (tests and the HUD). */
	public static boolean active(LivingEntity e) {
		return CASTS.containsKey(e.getId());
	}

	static Iterator<Map.Entry<Integer, CastS>> iterator() {
		return CASTS.entrySet().iterator();
	}
}
