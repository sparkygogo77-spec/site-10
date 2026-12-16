package com.sparky.lanternring.client;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.ModParticles;
import com.sparky.lanternring.RingMode;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.net.RingFxPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 💚 RINGLAB (J, 16 Dec 2026): every ring power remade. "i want my shield redone, drill, blast, beam, wall, saw, hammer, dome
 * blackhole portal etc ... dont assume anything is good until you get that 10 rating". Each power has three feels (F1 to F3)
 * picked in the Ring Powers lab (PowerLabScreen) and switched live; CLASSIC keeps only what it did before. A feel is an
 * animation in hard light: it builds, holds and lets go over its own time, and its size, speed and glow are J's sliders.
 *
 * <p>The real powers call in through {@link #onFx} (LabFx hands every ring effect here first); the lab plays the same
 * animations in front of the player with {@link #preview}, one feel or all three side by side.
 */
public final class PowerFeels {
	private static final Vec3 UP = new Vec3(0, 1, 0);

	/** The powers J named, in his order, each with the ring mode that makes it and two letters for its tile icon. */
	public enum Power {
		SHIELD("shield", RingMode.SHIELD, 26),
		DRILL("drill", RingMode.BLAST, 22),
		BLAST("blast", RingMode.BLAST, 18),
		BEAM("beam", RingMode.BEAM, 14),
		WALL("wall", RingMode.WALL, 34),
		SAW("saw", RingMode.SAW, 40),
		HAMMER("hammer", RingMode.HAMMER, 30),
		DOME("dome", RingMode.DOME, 40),
		BLACK_HOLE("black_hole", RingMode.BLACK_HOLE, 70),
		PORTAL("portal", RingMode.PORTAL, 60);

		public final String key;
		public final RingMode mode;
		/** How long one play of a feel lasts at 100% speed, in ticks. */
		public final int ticks;

		Power(String key, RingMode mode, int ticks) {
			this.key = key;
			this.mode = mode;
			this.ticks = ticks;
		}

		public LabSettings.PowerFeel feel() {
			LabSettings.PowerFeel f = LabSettings.get().feels.get(key);
			return f == null ? LabSettings.PowerFeel.F1 : f;
		}

		public String optionKey() {
			return "feel_" + key;
		}

		public static Power of(String key) {
			for (Power p : values()) if (p.key.equals(key)) return p;
			return null;
		}
	}

	/** One play of a feel. */
	private static final class Anim {
		final Power power;
		final LabSettings.PowerFeel feel;
		final Vec3 from;
		final Vec3 to;
		final Vec3 fwd;
		final Vec3 right;
		final Vec3 up;
		final double length;
		final float size;
		final float glow;
		final int life;
		final Corps corps;
		int delay;
		int age;
		boolean landed;

		Anim(Power power, LabSettings.PowerFeel feel, Vec3 from, Vec3 to, Vec3 facing, int delay, Corps corps) {
			LabSettings s = LabSettings.get();
			this.power = power;
			this.feel = feel;
			this.from = from;
			this.to = to;
			Vec3 d = facing.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : facing.normalize();
			this.fwd = d;
			Vec3 r = d.cross(UP);
			if (r.lengthSqr() < 1e-4) r = new Vec3(1, 0, 0);
			this.right = r.normalize();
			this.up = right.cross(fwd).normalize();
			this.length = Math.max(1, to.distanceTo(from));
			this.size = s.tune(power.key, "size") / 100f;
			this.glow = s.tune(power.key, "glow") / 100f;
			this.life = Math.max(4, Math.round(power.ticks * 100f / s.tune(power.key, "speed")));
			this.delay = delay;
			this.corps = corps;
		}

		float t() {
			return Math.min(1f, age / (float) life);
		}

		int n(float base) {
			float v = base * glow;
			int whole = (int) v;
			return whole + (Math.random() < v - whole ? 1 : 0);
		}
	}

	private static final List<Anim> ANIMS = new ArrayList<>();
	/** The lab's Loop: replays the last preview every few seconds while the lab is open. */
	private static String looping;
	private static int loopIn;
	private static final int MAX_ANIMS = 24;

	private PowerFeels() {
	}

	private static RandomSource random() {
		return Minecraft.getInstance().level.getRandom();
	}

	// ---- particles ----------------------------------------------------------------------------

	private static ConstructParticle dot(Anim a, SimpleParticleType type, Vec3 at, Vec3 vel, float size, int ticks) {
		// Twice the plain construct particle: read from a dozen blocks off (the first pictures were faint dots).
		ConstructParticle c = LabFx.spawn(type, at, vel, 2f * size * a.size);
		if (c != null) c.lasting(ticks);
		return c;
	}

	/** A bright core point: almost white green. */
	private static void hot(Anim a, Vec3 at, Vec3 vel, float size, int ticks) {
		ConstructParticle c = dot(a, ModParticles.MOTE, at, vel, size, ticks);
		if (c != null) c.tinted(0.75f, 1f, 0.8f);
	}

	private static void mote(Anim a, Vec3 at, Vec3 vel, float size, int ticks) {
		dot(a, ModParticles.MOTE, at, vel, size, ticks);
	}

	private static void spark(Anim a, Vec3 at, Vec3 vel, float size) {
		dot(a, ModParticles.SPARK, at, vel, size, 4 + random().nextInt(4));
	}

	private static void shard(Anim a, Vec3 at, Vec3 vel, float size) {
		dot(a, ModParticles.SHARD, at, vel, size, 14 + random().nextInt(12));
	}

	private static void pane(Anim a, Vec3 at, float size, float growth, int ticks) {
		ConstructParticle c = LabFx.spawn(ModParticles.PANE, at, Vec3.ZERO, 1f);
		if (c != null) c.paned(1.6f * size * a.size, 1.6f * growth * a.size, ticks);
	}

	/** A point on the circle round c in the plane of u and v. */
	private static Vec3 around(Vec3 c, Vec3 u, Vec3 v, double r, double angle) {
		return c.add(u.scale(Math.cos(angle) * r)).add(v.scale(Math.sin(angle) * r));
	}

	private static void ring(Anim a, Vec3 c, Vec3 u, Vec3 v, double r, int count, double spin, float outward, float size, int ticks, boolean bright) {
		for (int i = 0; i < count; i++) {
			double ang = spin + i * Mth.TWO_PI / count;
			Vec3 p = around(c, u, v, r, ang);
			Vec3 vel = p.subtract(c).normalize().scale(outward);
			if (bright) hot(a, p, vel, size, ticks);
			else mote(a, p, vel, size, ticks);
		}
	}

	private static void line(Anim a, Vec3 p, Vec3 q, double step, float size, int ticks, boolean bright) {
		double len = p.distanceTo(q);
		int count = Math.max(1, (int) (len / step));
		for (int i = 0; i <= count; i++) {
			Vec3 at = p.add(q.subtract(p).scale(i / (double) count));
			if (bright) hot(a, at, Vec3.ZERO, size, ticks);
			else mote(a, at, Vec3.ZERO, size, ticks);
		}
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0f, 1f);
		return 1f - (1f - x) * (1f - x) * (1f - x);
	}

	private static void kick(Anim a, float strength) {
		Player me = Minecraft.getInstance().player;
		if (me == null || me.position().distanceTo(a.to) > 24) return;
		RingShake.kick(strength * Math.min(1.5f, a.size));
	}

	// ---- starting ----------------------------------------------------------------------------

	private static void start(Power power, LabSettings.PowerFeel feel, Vec3 from, Vec3 to, Vec3 facing, int delay) {
		if (feel == LabSettings.PowerFeel.CLASSIC || Minecraft.getInstance().level == null) return;
		if (ANIMS.size() >= MAX_ANIMS) ANIMS.remove(0);
		ANIMS.add(new Anim(power, feel, from, to, facing, delay, CorpsTint.current()));
	}

	/** True when this power's feel replaces the old drawing instead of adding to it (Blast and Beam: their old lines would cross the new ones). */
	public static boolean replaces(Power power) {
		return (power == Power.BLAST || power == Power.BEAM) && power.feel() != LabSettings.PowerFeel.CLASSIC;
	}

	/** The power a construct comes from, read off the bearer's ring (the server sends every construct as CONSTRUCT). */
	private static Power constructOf(Player bearer) {
		if (bearer == null) return null;
		for (ItemStack stack : new ItemStack[] {bearer.getMainHandItem(), bearer.getOffhandItem(), com.sparky.lanternring.RingSlot.ring(bearer)}) {
			if (stack == null || !(stack.getItem() instanceof PowerRingItem)) continue;
			return switch (PowerRingItem.getMode(stack)) {
				case WALL -> Power.WALL;
				case DOME -> Power.DOME;
				case SHIELD -> Power.SHIELD;
				default -> null;
			};
		}
		return null;
	}

	/** Every ring effect from the server, in LabFx (the bearer's corps already current). */
	static void onFx(RingFxPayload fx, Player bearer, Vec3 from) {
		switch (fx.kind()) {
			case BLAST -> start(Power.BLAST, Power.BLAST.feel(), from, fx.to(), fx.to().subtract(from), 0);
			case BEAM, BEAM_CHARGED -> start(Power.BEAM, Power.BEAM.feel(), from, fx.to(), fx.to().subtract(from), 0);
			case CONSTRUCT -> {
				Power p = constructOf(bearer);
				if (p == null) return;
				Vec3 facing = bearer != null ? bearer.getViewVector(1f) : fx.to().subtract(from);
				Vec3 at = p == Power.SHIELD && bearer != null ? bearer.getEyePosition().add(bearer.getViewVector(1f).scale(1.8)).subtract(0, 0.3, 0) : fx.to();
				start(p, p.feel(), from, at, new Vec3(facing.x, p == Power.SHIELD ? facing.y : 0, facing.z), 0);
			}
			case BLAST_DRILL -> drillTick(Power.DRILL.feel(), fx.from(), fx.to().subtract(fx.from()));
			case SAW -> {
				if (fx.value() >= 0) sawTick(Power.SAW.feel(), fx.from(), fx.to().subtract(fx.from()), fx.value());
			}
			case HAMMER_LEAP -> start(Power.HAMMER, Power.HAMMER.feel(), fx.from(), fx.to(), fx.to().subtract(fx.from()), Math.max(0, (int) fx.value()));
			case BLACK_HOLE -> start(Power.BLACK_HOLE, Power.BLACK_HOLE.feel(), fx.from(), fx.from(), fx.to().subtract(fx.from()), 0);
			default -> {
			}
		}
	}

	/** A portal opened (PortalFx): its middle and the way it faces. */
	static void onPortal(Vec3 center, float yaw) {
		double r = Math.toRadians(yaw);
		Vec3 facing = new Vec3(-Math.sin(r), 0, Math.cos(r));
		start(Power.PORTAL, Power.PORTAL.feel(), center, center, facing, 0);
	}

	// ---- the lab's previews ------------------------------------------------------------------

	/**
	 * Plays a power in front of the player, nothing broken: {@code what} is "power:blast" etc. With {@code all} the three
	 * feels play side by side (F1 left, F2 middle, F3 right) so they can be told apart in one look.
	 */
	public static void preview(String what, boolean all) {
		Minecraft mc = Minecraft.getInstance();
		Player p = mc.player;
		if (p == null || mc.level == null) return;
		String key = what.startsWith("power:") ? what.substring(6) : what;
		Corps before = CorpsTint.enter(Corps.held(p));
		try {
			if (key.equals("charge")) {
				chargePreview(p);
				return;
			}
			Power power = Power.of(key);
			if (power == null) return;
			Vec3 look = p.getViewVector(1f);
			Vec3 flat = new Vec3(look.x, 0, look.z).lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : new Vec3(look.x, 0, look.z).normalize();
			Vec3 side = flat.cross(UP).normalize();
			// With the Ring Powers lab open its panel covers the left of the view: play a little to the right of centre.
			Vec3 shift = mc.gui.screen() instanceof PowerLabScreen ? side.scale(all ? 3.5 : 2.5) : Vec3.ZERO;
			LabSettings.PowerFeel[] feels = all ? new LabSettings.PowerFeel[] {LabSettings.PowerFeel.F1, LabSettings.PowerFeel.F2, LabSettings.PowerFeel.F3}
					: new LabSettings.PowerFeel[] {power.feel()};
			for (int i = 0; i < feels.length; i++) {
				double offset = all ? (i - 1) * spacing(power) : 0;
				Vec3 hand = all ? p.getEyePosition().subtract(0, 0.5, 0).add(side.scale(offset)) : RingEmit.shotOrigin(p);
				Vec3 ground = p.position().add(flat.scale(distance(power))).add(side.scale(offset));
				Vec3 from;
				Vec3 to;
				Vec3 facing;
				switch (power) {
					case BLAST, BEAM -> {
						from = hand;
						to = hand.add(flat.scale(16)).add(0, look.y * 4, 0);
						facing = to.subtract(from);
					}
					case DRILL, SAW -> {
						from = ground.add(0, 1, 0).subtract(flat.scale(6));
						to = ground.add(0, 1, 0).add(flat.scale(4));
						facing = flat;
					}
					case SHIELD -> {
						from = hand;
						to = p.getEyePosition().add(flat.scale(all ? 4 : 2.2)).add(side.scale(offset)).subtract(0, 0.3, 0);
						facing = flat;
					}
					case HAMMER -> {
						from = p.position().add(side.scale(offset));
						to = ground;
						facing = flat;
					}
					case BLACK_HOLE, PORTAL -> {
						from = ground.add(0, 2, 0);
						to = from;
						facing = flat.scale(-1);
					}
					default -> {
						from = hand;
						to = ground;
						facing = flat;
					}
				}
				start(power, feels[i], from.add(shift), to.add(shift), facing, 0);
			}
			if (!all && power.feel() == LabSettings.PowerFeel.CLASSIC) LabFx.preview(power == Power.BEAM ? "beam" : "blast");
		} finally {
			CorpsTint.restore(before);
		}
	}

	private static double distance(Power p) {
		return switch (p) {
			case DOME, BLACK_HOLE -> 12;
			case WALL, PORTAL, HAMMER -> 9;
			default -> 7;
		};
	}

	private static double spacing(Power p) {
		return switch (p) {
			case DOME -> 10;
			case BLACK_HOLE, WALL -> 7;
			case SHIELD -> 3;
			default -> 5;
		};
	}

	/** The lab's Loop switch: replay {@code what} (null stops) every few seconds. */
	public static void loop(String what) {
		looping = what;
		loopIn = 0;
	}

	public static String looping() {
		return looping;
	}

	// ---- every client tick -------------------------------------------------------------------

	public static void tick(Minecraft mc) {
		if (mc.level == null || mc.isPaused()) {
			if (mc.level == null) ANIMS.clear();
			return;
		}
		if (looping != null) {
			if (!(mc.gui.screen() instanceof PowerLabScreen)) looping = null;
			else if (--loopIn <= 0) {
				boolean all = looping.endsWith("#all");
				preview(all ? looping.substring(0, looping.length() - 4) : looping, all);
				loopIn = 60;
			}
		}
		ChargeRingsFx.tick(mc);
		for (int i = 0; i < ANIMS.size(); i++) {
			Anim a = ANIMS.get(i);
			if (a.delay > 0) {
				a.delay--;
				continue;
			}
			Corps before = CorpsTint.enter(a.corps);
			try {
				draw(a);
			} finally {
				CorpsTint.restore(before);
			}
			a.age++;
		}
		ANIMS.removeIf(a -> a.delay <= 0 && a.age > a.life);
	}

	private static void draw(Anim a) {
		switch (a.power) {
			case SHIELD -> shield(a);
			case DRILL -> drill(a);
			case BLAST -> blast(a);
			case BEAM -> beam(a);
			case WALL -> wall(a);
			case SAW -> saw(a);
			case HAMMER -> hammer(a);
			case DOME -> dome(a);
			case BLACK_HOLE -> blackHole(a);
			case PORTAL -> portal(a);
		}
	}

	// ---- SHIELD: F1 hex plates, F2 ripple lens, F3 riot slab ----------------------------------

	private static void shield(Anim a) {
		float t = a.t();
		float fade = t > 0.8f ? (1f - t) / 0.2f : 1f;
		double r = 1.3 * a.size;
		switch (a.feel) {
			case F1 -> {
				// Hexagonal plates snap into a curved cap from the middle out, then hold and shimmer.
				float grow = ease(t / 0.35f);
				for (int ring = 0; ring <= 3; ring++) {
					if (ring / 3f > grow + 0.01f) break;
					int count = ring == 0 ? 1 : ring * 6;
					double rr = r * ring / 3.0;
					for (int i = 0; i < count; i++) {
						double ang = i * Mth.TWO_PI / count + ring * 0.3;
						Vec3 c = around(a.to, a.right, a.up, rr, ang).add(a.fwd.scale(-0.35 * (rr / r) * (rr / r)));
						if (a.age % 3 != (i + ring) % 3 && t > 0.35f) continue;
						// one plate: a small hexagon outline
						double plate = r / 3.4;
						for (int k = 0; k < 6; k++) {
							mote(a, around(c, a.right, a.up, plate * 0.55, k * Mth.TWO_PI / 6 + 0.52), Vec3.ZERO, 0.6f * fade, 3);
						}
						if (Math.abs(ring / 3f - grow) < 0.2f && t < 0.4f) hot(a, c, a.fwd.scale(0.02), 1.4f, 4);
					}
				}
				if (a.age == Math.round(a.life * 0.35f)) kick(a, 0.15f);
			}
			case F2 -> {
				// A lens of light with ripples running out from the middle, like a stone in water.
				int rim = a.n(28);
				ring(a, a.to, a.right, a.up, r * ease(t / 0.25f), rim, a.age * 0.08, 0f, 0.9f * fade, 3, true);
				for (int k = 0; k < 3; k++) {
					double ph = (a.age * 0.06 + k / 3.0) % 1.0;
					double rr = r * ph;
					ring(a, a.to.add(a.fwd.scale(-0.3 * ph * ph)), a.right, a.up, rr, Math.max(6, (int) (a.n(22) * ph)), k, 0f, 0.6f * fade * (float) (1 - ph), 2, false);
				}
				if (a.age == 2) hot(a, a.to, Vec3.ZERO, 3f, 6);
			}
			case F3, CLASSIC -> {
				// A tall riot slab: its edges race up from the bottom, then the face fills in rows.
				double w = 0.8 * a.size;
				double h = 1.3 * a.size;
				float up = ease(t / 0.3f);
				Vec3 bl = a.to.add(a.right.scale(-w)).add(a.up.scale(-h));
				Vec3 br = a.to.add(a.right.scale(w)).add(a.up.scale(-h));
				line(a, bl, bl.add(a.up.scale(2 * h * up)), 0.12, 0.8f * fade, 3, true);
				line(a, br, br.add(a.up.scale(2 * h * up)), 0.12, 0.8f * fade, 3, true);
				line(a, bl, br, 0.12, 0.8f * fade, 3, true);
				if (up > 0.98f) line(a, bl.add(a.up.scale(2 * h)), br.add(a.up.scale(2 * h)), 0.12, 0.8f * fade, 3, true);
				if (t > 0.3f) {
					int row = (a.age * 2) % 12;
					Vec3 y = a.up.scale(-h + 2 * h * row / 11.0);
					line(a, bl.add(a.up.scale(h)).add(y), br.add(a.up.scale(h)).add(y), 0.25, 0.5f * fade, 6, false);
				}
				if (a.age == Math.round(a.life * 0.3f)) kick(a, 0.2f);
			}
		}
	}

	// ---- DRILL: F1 tiered bore, F2 twin helix, F3 jackhammer ----------------------------------

	/** The real drill sends its tip every tick: one frame of the feel there. */
	private static void drillTick(LabSettings.PowerFeel feel, Vec3 tip, Vec3 heading) {
		if (feel == LabSettings.PowerFeel.CLASSIC) return;
		Anim a = new Anim(Power.DRILL, feel, tip.subtract(heading), tip, heading, 0, CorpsTint.current());
		a.age = (int) (Minecraft.getInstance().level.getGameTime() % 1000);
		drillFrame(a, tip, 1f);
	}

	private static void drill(Anim a) {
		float t = a.t();
		Vec3 tip = a.from.add(a.fwd.scale(a.length * ease(t)));
		drillFrame(a, tip, t > 0.85f ? (1f - t) / 0.15f : 1f);
	}

	private static void drillFrame(Anim a, Vec3 tip, float fade) {
		double spin = a.age * 0.55;
		switch (a.feel) {
			case F1 -> {
				// Three tiers of blades turning round the bore, the front one smallest and fastest.
				for (int tier = 0; tier < 3; tier++) {
					double r = (0.25 + 0.28 * tier) * a.size;
					Vec3 c = tip.subtract(a.fwd.scale(0.55 * tier * a.size));
					int blades = 4 + tier * 2;
					for (int i = 0; i < blades; i++) {
						double ang = spin * (1.4 - tier * 0.3) + i * Mth.TWO_PI / blades;
						Vec3 p = around(c, a.right, a.up, r, ang);
						Vec3 tangent = around(Vec3.ZERO, a.right, a.up, 1, ang + Math.PI / 2).scale(0.06);
						if (i % 2 == 0) hot(a, p, tangent, 0.7f * fade, 3);
						else mote(a, p, tangent, 0.6f * fade, 3);
					}
				}
				hot(a, tip.add(a.fwd.scale(0.2)), Vec3.ZERO, 1.2f * fade, 2);
				if (random().nextInt(2) == 0) spark(a, tip, a.fwd.scale(-0.2).add(LabFx.jitter(random(), 0.4)), 0.8f);
			}
			case F2 -> {
				// Two strands winding opposite ways down the last two blocks, crossing at the tip.
				for (int s = 0; s < 2; s++) {
					for (int k = 0; k < 10; k++) {
						double back = k * 0.2 * a.size;
						double r = (0.15 + 0.05 * k) * a.size;
						double ang = (s == 0 ? 1 : -1) * (spin + k * 0.7) + s * Math.PI;
						mote(a, around(tip.subtract(a.fwd.scale(back)), a.right, a.up, r, ang), Vec3.ZERO, 0.55f * fade, 2);
					}
				}
				hot(a, tip, Vec3.ZERO, 1f * fade, 2);
			}
			case F3, CLASSIC -> {
				// A jackhammer: a ring punches forward every third tick with a spray of sparks.
				if (a.age % 3 == 0) {
					ring(a, tip, a.right, a.up, 0.45 * a.size, a.n(14), spin, 0.08f, 0.8f * fade, 5, true);
					for (int i = 0; i < a.n(6); i++) spark(a, tip, a.fwd.scale(-0.3).add(LabFx.jitter(random(), 0.6)), 0.9f);
				} else {
					ring(a, tip.subtract(a.fwd.scale(0.4)), a.right, a.up, 0.3 * a.size, 8, -spin, 0f, 0.5f * fade, 2, false);
				}
			}
		}
	}

	// ---- BLAST: F1 shock rings, F2 comet, F3 pressure wave -----------------------------------

	private static void blast(Anim a) {
		float t = a.t();
		float travel = Math.min(1f, t / 0.45f);
		Vec3 head = a.from.add(a.fwd.scale(a.length * travel));
		boolean arrived = travel >= 1f;
		switch (a.feel) {
			case F1 -> {
				if (!arrived) {
					ring(a, head, a.right, a.up, 0.35 * a.size, a.n(14), a.age * 0.4, 0.05f, 0.9f, 4, true);
					if (a.age % 2 == 0) ring(a, head, a.right, a.up, 0.2 * a.size, a.n(10), 0, 0.12f, 0.6f, 9, false);
					hot(a, head, a.fwd.scale(0.05), 1.6f, 3);
				} else if (!a.landed) {
					a.landed = true;
					for (int k = 0; k < 3; k++) ring(a, head, a.right, a.up, 0.2 + k * 0.2, a.n(24), k, 0.18f + 0.1f * k, 1f, 12, k == 0);
					for (int i = 0; i < a.n(30); i++) spark(a, head, LabFx.jitter(random(), 1.2), 1.1f);
					hot(a, head, Vec3.ZERO, 4f, 6);
					kick(a, 0.35f);
				}
			}
			case F2 -> {
				if (!arrived) {
					for (int i = 0; i < 4; i++) hot(a, head.add(LabFx.jitter(random(), 0.15 * a.size)), Vec3.ZERO, 1.8f, 3);
					for (int i = 0; i < a.n(8); i++) {
						Vec3 back = head.subtract(a.fwd.scale(random().nextDouble() * 1.5));
						shard(a, back.add(LabFx.jitter(random(), 0.3)), a.fwd.scale(-0.08).add(LabFx.jitter(random(), 0.06)), 0.7f);
					}
					line(a, head.subtract(a.fwd.scale(Math.min(3, a.length * travel))), head, 0.2, 0.5f, 3, false);
				} else if (!a.landed) {
					a.landed = true;
					for (int i = 0; i < a.n(36); i++) {
						Vec3 v = a.fwd.scale(-0.3 * random().nextDouble()).add(LabFx.jitter(random(), 0.9));
						shard(a, head, v, 1f);
					}
					hot(a, head, Vec3.ZERO, 5f, 5);
					kick(a, 0.4f);
				}
			}
			case F3, CLASSIC -> {
				if (!arrived) {
					double d = a.length * travel;
					double r = (0.25 + d * 0.06) * a.size;
					for (int i = 0; i < a.n(10); i++) {
						Vec3 p = around(head, a.right, a.up, r, random().nextDouble() * Mth.TWO_PI);
						pane(a, p, 0.12f, 0.03f, 6);
					}
					hot(a, head, Vec3.ZERO, 1.2f, 2);
				} else if (!a.landed) {
					a.landed = true;
					pane(a, a.to, 0.6f, 0.25f, 8);
					ring(a, a.to, a.right, a.up, 0.5, a.n(30), 0, 0.3f, 1.1f, 10, true);
					kick(a, 0.45f);
				}
			}
		}
	}

	// ---- BEAM: F1 laser core, F2 braid, F3 pulse train ---------------------------------------

	private static void beam(Anim a) {
		float t = a.t();
		float fade = t > 0.6f ? (1f - t) / 0.4f : 1f;
		double reach = a.length * Math.min(1f, t / 0.15f);
		Vec3 end = a.from.add(a.fwd.scale(reach));
		switch (a.feel) {
			case F1 -> {
				line(a, a.from, end, 0.12, 0.45f * fade, 2, true);
				for (int i = 0; i < a.n(12); i++) {
					double d = random().nextDouble() * reach;
					Vec3 p = around(a.from.add(a.fwd.scale(d)), a.right, a.up, 0.1 * a.size, random().nextDouble() * Mth.TWO_PI);
					mote(a, p, Vec3.ZERO, 0.5f * fade, 3);
				}
				hot(a, end, Vec3.ZERO, 2.2f * fade, 2);
				if (reach >= a.length && a.age % 2 == 0) for (int i = 0; i < a.n(4); i++) spark(a, end, LabFx.jitter(random(), 0.5), 0.8f);
			}
			case F2 -> {
				for (int s = 0; s < 3; s++) {
					int count = (int) (reach / 0.18);
					for (int k = 0; k <= count; k++) {
						double d = k * 0.18;
						double ang = d * 2.2 - a.age * 0.5 + s * Mth.TWO_PI / 3;
						Vec3 p = around(a.from.add(a.fwd.scale(d)), a.right, a.up, 0.16 * a.size, ang);
						mote(a, p, Vec3.ZERO, 0.45f * fade, 2);
					}
				}
				hot(a, end, Vec3.ZERO, 1.8f * fade, 2);
			}
			case F3, CLASSIC -> {
				// Packets of light racing down the line, four at a time.
				line(a, a.from, end, 0.5, 0.25f * fade, 2, false);
				for (int k = 0; k < 4; k++) {
					double head = ((a.age * 1.8 + k * a.length / 4) % a.length);
					if (head > reach) continue;
					Vec3 p = a.from.add(a.fwd.scale(head));
					line(a, p.subtract(a.fwd.scale(Math.min(head, 0.9 * a.size))), p, 0.1, 0.7f * fade, 2, true);
				}
				if (reach >= a.length && a.age % 3 == 0) ring(a, end, a.right, a.up, 0.3, 10, 0, 0.1f, 0.8f, 5, true);
			}
		}
	}

	// ---- WALL: F1 rise, F2 weave, F3 slam ----------------------------------------------------

	private static void wall(Anim a) {
		float t = a.t();
		float fade = t > 0.8f ? (1f - t) / 0.2f : 1f;
		Vec3 side = new Vec3(-a.fwd.z, 0, a.fwd.x).normalize();
		double w = 2.6 * a.size;
		double h = 3.2 * a.size;
		Vec3 base = new Vec3(a.to.x, Math.floor(a.to.y) - 1 + 0.02, a.to.z);
		Vec3 bl = base.add(side.scale(-w));
		Vec3 br = base.add(side.scale(w));
		switch (a.feel) {
			case F1 -> {
				// Rises out of the ground: a bright front edge climbing, columns flickering on below it.
				float rise = ease(t / 0.45f);
				Vec3 lift = UP.scale(h * rise);
				line(a, bl.add(lift), br.add(lift), 0.15, 0.9f * fade, 2, true);
				for (int i = 0; i < a.n(10); i++) {
					double u = random().nextDouble();
					double v = random().nextDouble() * h * rise;
					mote(a, bl.add(side.scale(2 * w * u)).add(0, v, 0), new Vec3(0, 0.02, 0), 0.6f * fade, 6);
				}
				if (rise < 1f) for (int i = 0; i < a.n(4); i++) shard(a, bl.add(side.scale(2 * w * random().nextDouble())), new Vec3(0, 0.2, 0).add(LabFx.jitter(random(), 0.15)), 0.7f);
				if (a.age == Math.round(a.life * 0.45f)) kick(a, 0.25f);
			}
			case F2 -> {
				// Woven: diagonal threads of light shoot across from both bottom corners and lock.
				float draw = ease(t / 0.5f);
				for (int k = 0; k <= 6; k++) {
					double u = k / 6.0;
					Vec3 s1 = bl.add(side.scale(2 * w * u));
					Vec3 e1 = s1.add(side.scale(h * 0.7)).add(0, h, 0);
					Vec3 e2 = s1.add(side.scale(-h * 0.7)).add(0, h, 0);
					if (a.age % 2 == k % 2) {
						line(a, s1, s1.add(e1.subtract(s1).scale(draw)), 0.3, 0.55f * fade, 3, k % 3 == 0);
						line(a, s1, s1.add(e2.subtract(s1).scale(draw)), 0.3, 0.55f * fade, 3, k % 3 == 0);
					}
				}
				if (draw > 0.98f) line(a, bl.add(0, h, 0), br.add(0, h, 0), 0.2, 0.8f * fade, 2, true);
			}
			case F3, CLASSIC -> {
				// Slammed down from the sky: the slab's outline falls, hits, and throws a ring of dust.
				float fall = Math.min(1f, t / 0.3f);
				double y = 6 * (1 - fall * fall);
				Vec3 dy = UP.scale(y);
				line(a, bl.add(dy), br.add(dy), 0.2, 0.8f * fade, 2, true);
				line(a, bl.add(dy).add(0, h, 0), br.add(dy).add(0, h, 0), 0.2, 0.8f * fade, 2, true);
				line(a, bl.add(dy), bl.add(dy).add(0, h, 0), 0.2, 0.8f * fade, 2, true);
				line(a, br.add(dy), br.add(dy).add(0, h, 0), 0.2, 0.8f * fade, 2, true);
				if (fall >= 1f && !a.landed) {
					a.landed = true;
					for (int i = 0; i < a.n(40); i++) {
						Vec3 p = bl.add(side.scale(2 * w * random().nextDouble()));
						Vec3 out = a.fwd.scale(random().nextBoolean() ? 0.25 : -0.25).add(0, 0.05, 0).add(LabFx.jitter(random(), 0.1));
						shard(a, p, out, 0.9f);
					}
					kick(a, 0.5f);
				}
			}
		}
	}

	// ---- SAW: F1 spark spray, F2 orbiting teeth, F3 ghost trail -------------------------------

	private static void sawTick(LabSettings.PowerFeel feel, Vec3 middle, Vec3 heading, float spinning) {
		if (feel == LabSettings.PowerFeel.CLASSIC) return;
		Vec3 flat = new Vec3(heading.x, 0, heading.z);
		Anim a = new Anim(Power.SAW, feel, middle, middle, flat, 0, CorpsTint.current());
		a.age = (int) (Minecraft.getInstance().level.getGameTime() % 1000);
		sawFrame(a, middle, Math.max(0.2f, spinning));
	}

	private static void saw(Anim a) {
		float t = a.t();
		Vec3 mid = a.from.add(a.fwd.scale(a.length * t));
		sawFrame(a, mid, t > 0.9f ? (1f - t) / 0.1f : 1f);
	}

	private static void sawFrame(Anim a, Vec3 mid, float k) {
		double r = 0.9 * a.size;
		double spin = a.age * 0.9;
		switch (a.feel) {
			case F1 -> {
				ring(a, mid, a.fwd, UP, r, a.n(18), spin, 0f, 0.6f * k, 2, true);
				Vec3 contact = mid.subtract(0, r, 0);
				for (int i = 0; i < a.n(5); i++) {
					Vec3 v = a.fwd.scale(-0.35).add(0, 0.25 * random().nextDouble(), 0).add(LabFx.jitter(random(), 0.2));
					spark(a, contact, v, 1f);
				}
			}
			case F2 -> {
				for (int i = 0; i < 12; i++) {
					double ang = spin + i * Mth.TWO_PI / 12;
					Vec3 p = around(mid, a.fwd, UP, r, ang);
					Vec3 tip = around(mid, a.fwd, UP, r + 0.25 * a.size, ang + 0.18);
					mote(a, p, Vec3.ZERO, 0.6f * k, 2);
					hot(a, tip, Vec3.ZERO, 0.5f * k, 2);
				}
				hot(a, mid, Vec3.ZERO, 1f * k, 2);
			}
			case F3, CLASSIC -> {
				ring(a, mid, a.fwd, UP, r, a.n(16), spin, 0f, 0.8f * k, 2, true);
				if (a.age % 2 == 0) ring(a, mid, a.fwd, UP, r, a.n(12), spin, 0f, 0.5f * k, 10, false);
			}
		}
	}

	// ---- HAMMER: F1 shock ring, F2 thunder, F3 crater -----------------------------------------

	private static void hammer(Anim a) {
		float t = a.t();
		Vec3 ground = new Vec3(a.to.x, Math.floor(a.to.y) + 0.05, a.to.z);
		Vec3 flatR = new Vec3(1, 0, 0);
		Vec3 flatF = new Vec3(0, 0, 1);
		switch (a.feel) {
			case F1 -> {
				if (a.age == 0) {
					hot(a, ground.add(0, 0.5, 0), Vec3.ZERO, 5f, 6);
					kick(a, 0.6f);
				}
				double r = 7 * a.size * ease(t);
				ring(a, ground, flatR, flatF, r, a.n((float) (10 + r * 8)), 0, 0f, 1f * (1 - t), 3, true);
				if (a.age < 6) for (int i = 0; i < a.n(10); i++) spark(a, ground, new Vec3(0, 0.6, 0).add(LabFx.jitter(random(), 0.5)), 1.2f);
			}
			case F2 -> {
				if (a.age < 3) {
					for (int b = 0; b < 3; b++) {
						Vec3 top = ground.add((b - 1) * 1.5 * a.size, 10, (random().nextDouble() - 0.5) * 2);
						Vec3 p = top;
						for (int seg = 0; seg < 8; seg++) {
							Vec3 q = p.add((random().nextDouble() - 0.5) * 0.9, -10 / 8.0, (random().nextDouble() - 0.5) * 0.9);
							if (seg == 7) q = ground.add((b - 1) * 0.6, 0, 0);
							line(a, p, q, 0.15, 0.8f, 4, true);
							p = q;
						}
					}
					if (a.age == 0) {
						kick(a, 0.8f);
						RingShake.quake(0.6f * a.size, 0f);
					}
				}
				if (a.age % 3 == 0) ring(a, ground, flatR, flatF, 1 + a.age * 0.25 * a.size, a.n(20), a.age, 0.05f, 0.8f * (1 - t), 8, false);
			}
			case F3, CLASSIC -> {
				if (a.age == 0) {
					for (int i = 0; i < a.n(60); i++) {
						double ang = random().nextDouble() * Mth.TWO_PI;
						Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang)).scale(0.25 + 0.25 * random().nextDouble()).add(0, 0.35 * random().nextDouble() + 0.1, 0);
						shard(a, ground.add(0, 0.2, 0), out.scale(a.size), 1.2f);
					}
					kick(a, 0.7f);
				}
				if (a.age < 12) ring(a, ground, flatR, flatF, 1.5 * a.size + a.age * 0.12, a.n(16), a.age * 0.2, 0f, 0.7f, 4, false);
			}
		}
	}

	// ---- DOME: F1 geodesic rings, F2 bubble, F3 arches ----------------------------------------

	private static void dome(Anim a) {
		float t = a.t();
		float fade = t > 0.85f ? (1f - t) / 0.15f : 1f;
		double R = 4.5 * a.size;
		Vec3 c = new Vec3(a.to.x, Math.floor(a.to.y), a.to.z);
		Vec3 ex = new Vec3(1, 0, 0);
		Vec3 ez = new Vec3(0, 0, 1);
		switch (a.feel) {
			case F1 -> {
				// Latitude rings lock in one above the other from the ground to the crown.
				int rings = 7;
				float built = ease(t / 0.6f) * rings;
				for (int k = 0; k < rings; k++) {
					if (k > built) break;
					double el = (k / (double) rings) * Math.PI / 2;
					double rr = R * Math.cos(el);
					boolean front = Math.abs(k - built) < 1;
					if (!front && (a.age + k) % 3 != 0) continue;
					ring(a, c.add(0, R * Math.sin(el), 0), ex, ez, rr, Math.max(6, a.n((float) (rr * 7))), a.age * 0.03 * (k % 2 == 0 ? 1 : -1), 0f,
							(front ? 1f : 0.6f) * fade, front ? 3 : 4, front);
				}
				if (built >= rings && !a.landed) {
					a.landed = true;
					hot(a, c.add(0, R, 0), Vec3.ZERO, 4f, 8);
					kick(a, 0.3f);
				}
			}
			case F2 -> {
				// A bubble blown from the middle: its skin swells out to the full dome, wobbling once.
				float g = ease(t / 0.4f);
				double rr = R * g * (1 + 0.06 * Math.sin(a.age * 0.6) * (1 - g));
				int count = a.n(70);
				for (int i = 0; i < count; i++) {
					double y = random().nextDouble();
					double ang = random().nextDouble() * Mth.TWO_PI;
					double ring = Math.sqrt(1 - y * y);
					Vec3 p = c.add(Math.cos(ang) * ring * rr, y * rr, Math.sin(ang) * ring * rr);
					mote(a, p, Vec3.ZERO, 0.7f * fade, 3);
				}
				if (g >= 1f && !a.landed) {
					a.landed = true;
					ring(a, c.add(0, 0.1, 0), ex, ez, R, a.n(40), 0, 0.15f, 1f, 10, true);
					kick(a, 0.25f);
				}
			}
			case F3, CLASSIC -> {
				// Arches: eight ribs spring up from the ground and meet overhead.
				float g = ease(t / 0.55f);
				for (int k = 0; k < 8; k++) {
					double ang = k * Mth.TWO_PI / 8;
					Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
					int steps = 16;
					for (int s = 0; s <= steps * g; s++) {
						double el = (s / (double) steps) * Math.PI / 2;
						Vec3 p = c.add(out.scale(R * Math.cos(el))).add(0, R * Math.sin(el), 0);
						boolean tip = s >= steps * g - 1;
						if (tip) hot(a, p, Vec3.ZERO, 1f * fade, 3);
						else if ((a.age + s) % 2 == 0) mote(a, p, Vec3.ZERO, 0.6f * fade, 3);
					}
				}
				if (g >= 1f && !a.landed) {
					a.landed = true;
					hot(a, c.add(0, R, 0), Vec3.ZERO, 5f, 8);
					kick(a, 0.3f);
				}
			}
		}
	}

	// ---- BLACK HOLE: F1 accretion disc, F2 lensing ring, F3 collapse --------------------------

	private static void blackHole(Anim a) {
		float t = a.t();
		float fade = t > 0.85f ? (1f - t) / 0.15f : Math.min(1f, t / 0.1f);
		Vec3 c = a.from;
		Vec3 ex = new Vec3(1, 0, 0);
		Vec3 ez = new Vec3(0, 0.25, 1).normalize();
		double R = 4 * a.size;
		switch (a.feel) {
			case F1 -> {
				for (int i = 0; i < a.n(30); i++) {
					double r = 0.5 + random().nextDouble() * R;
					double ang = random().nextDouble() * Mth.TWO_PI + a.age * 0.15 / r;
					Vec3 p = around(c, ex, ez, r, ang);
					Vec3 tangent = around(Vec3.ZERO, ex, ez, 1, ang + Math.PI / 2).scale(0.18 / Math.sqrt(r));
					Vec3 in = c.subtract(p).normalize().scale(0.05);
					if (r < 1.2) hot(a, p, tangent.add(in), 0.6f * fade, 6);
					else mote(a, p, tangent.add(in), 0.6f * fade, 6);
				}
				hot(a, c, Vec3.ZERO, 0.4f, 2);
			}
			case F2 -> {
				ring(a, c, a.right, a.up, 1.4 * a.size, a.n(30), a.age * 0.12, 0f, 0.9f * fade, 2, true);
				ring(a, c, a.right, a.up, 1.6 * a.size, a.n(20), -a.age * 0.08, 0f, 0.4f * fade, 2, false);
				for (int i = 0; i < a.n(6); i++) {
					Vec3 dir = LabFx.jitter(random(), 2).normalize();
					Vec3 p = c.add(dir.scale(R + 2));
					mote(a, p, dir.scale(-0.35), 0.6f * fade, 16);
				}
			}
			case F3, CLASSIC -> {
				double ph = (a.age * 0.05) % 1.0;
				double rr = R * (1 - ph);
				for (int i = 0; i < a.n(40); i++) {
					Vec3 dir = LabFx.jitter(random(), 2).normalize();
					mote(a, c.add(dir.scale(rr)), dir.scale(-0.1), 0.6f * fade, 2);
				}
				if (ph > 0.9) {
					hot(a, c, Vec3.ZERO, 2.5f * fade, 3);
					if (a.age % 20 == 18) kick(a, 0.15f);
				}
			}
		}
	}

	// ---- PORTAL: F1 iris, F2 vortex, F3 gate --------------------------------------------------

	private static void portal(Anim a) {
		float t = a.t();
		float fade = t > 0.85f ? (1f - t) / 0.15f : 1f;
		Vec3 c = a.from;
		Vec3 side = new Vec3(-a.fwd.z, 0, a.fwd.x).normalize();
		double R = 1.4 * a.size;
		switch (a.feel) {
			case F1 -> {
				// An iris: the rim lights, then eight blades pull back to open the hole.
				float open = ease((t - 0.1f) / 0.4f);
				ring(a, c, side, UP, R, a.n(32), a.age * 0.05, 0f, 0.9f * fade, 2, true);
				for (int b = 0; b < 8; b++) {
					double ang = b * Mth.TWO_PI / 8 + a.age * 0.02;
					Vec3 rim = around(c, side, UP, R, ang);
					Vec3 in = around(c, side, UP, R * open * 0.95, ang + 0.6);
					line(a, rim, in, 0.12, 0.5f * fade, 2, false);
				}
			}
			case F2 -> {
				for (int arm = 0; arm < 4; arm++) {
					for (int k = 0; k < 14; k++) {
						double f = k / 14.0;
						double ang = arm * Mth.TWO_PI / 4 + f * 4 - a.age * 0.25;
						Vec3 p = around(c, side, UP, R * (1 - f) * ease(t / 0.2f), ang);
						if (k < 3) hot(a, p, Vec3.ZERO, 0.7f * fade, 2);
						else mote(a, p, Vec3.ZERO, 0.55f * fade, 2);
					}
				}
			}
			case F3, CLASSIC -> {
				// A gate: the frame is drawn edge by edge, then sparks run round it.
				double w = R * 0.75;
				double h = R * 1.3;
				Vec3[] corner = {c.add(side.scale(-w)).add(0, -h, 0), c.add(side.scale(w)).add(0, -h, 0), c.add(side.scale(w)).add(0, h, 0),
						c.add(side.scale(-w)).add(0, h, 0)};
				float drawn = ease(t / 0.4f) * 4;
				for (int e = 0; e < 4; e++) {
					if (e > drawn) break;
					float part = Math.min(1f, drawn - e);
					Vec3 p = corner[e];
					Vec3 q = corner[(e + 1) % 4];
					line(a, p, p.add(q.subtract(p).scale(part)), 0.15, 0.8f * fade, 2, true);
				}
				if (drawn >= 4) {
					double runner = (a.age * 0.08) % 4;
					int e = (int) runner;
					Vec3 p = corner[e].add(corner[(e + 1) % 4].subtract(corner[e]).scale(runner - e));
					for (int i = 0; i < a.n(3); i++) spark(a, p, LabFx.jitter(random(), 0.2), 0.9f);
					for (int i = 0; i < a.n(6); i++) mote(a, around(c, side, UP, random().nextDouble() * w, random().nextDouble() * Mth.TWO_PI), a.fwd.scale(0.02), 0.5f * fade, 6);
				}
			}
		}
	}

	// ---- the ring charge, big in front of you (the real one is on the ring: ChargeRingsFx) ------

	private static void chargePreview(Player p) {
		Vec3 look = p.getViewVector(1f);
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		Vec3 side = flat.cross(UP).normalize();
		Vec3 shift = Minecraft.getInstance().gui.screen() instanceof PowerLabScreen ? side.scale(1.6) : Vec3.ZERO;
		ChargeRingsFx.preview(p.getEyePosition().add(flat.scale(4)).add(shift), flat);
	}
}
