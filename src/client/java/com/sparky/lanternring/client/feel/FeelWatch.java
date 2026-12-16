package com.sparky.lanternring.client.feel;

import com.sparky.lanternring.LanternCharge;
import com.sparky.lanternring.client.FastFlight;
import com.sparky.lanternring.client.FeelEvents;
import com.sparky.lanternring.client.SlideSlamClient;
import com.sparky.lanternring.client.mob.MammothRenderer;
import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.mob.Mammoth;
import com.sparky.lanternring.web.WebState;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * 🌬 FEEL: watches the local player and the creatures round them and posts the changes to {@link Feel}: sprint,
 * slide, jump and land (by height), swim (in, strokes, under, up), fly and glide, the lantern charge, hits, tall
 * creatures' footfalls, and (through WEB3's {@link FeelEvents}) every web-shooter state.
 */
public final class FeelWatch implements FeelEvents {
	private static boolean sprint, slide, ground = true, inWater, under, fly, glide, charging, chargeFull;
	private static double peakY = Double.NaN;
	private static float lastHealth = -1;
	private static int strokeTimer;
	/** Each big beast's last state (its roar and strike are felt as they start). */
	private static final Map<Integer, Integer> STATES = new HashMap<>();

	/** Each tall creature's last footfall beat. */
	private static final Map<Integer, Long> BEATS = new HashMap<>();

	private FeelWatch() {
	}

	static void register() {
		FeelEvents.add(new FeelWatch());
		ClientTickEvents.END_CLIENT_TICK.register(FeelWatch::tick);
	}

	@Override
	public void webLead(WebState from, WebState to) {
		if (to != null && to != WebState.IDLE) Feel.post("web_" + to.name().toLowerCase(), 1f);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			BEATS.clear();
			peakY = Double.NaN;
			lastHealth = -1;
			return;
		}
		if (mc.isPaused()) return;

		boolean nowSprint = p.isSprinting();
		if (nowSprint != sprint) Feel.post(nowSprint ? "sprint_start" : "sprint_stop", 1f);
		sprint = nowSprint;

		boolean nowSlide = SlideSlamClient.sliding();
		if (nowSlide != slide) Feel.post(nowSlide ? "slide_start" : "slide_end", 1f);
		slide = nowSlide;

		// Jump and land, by the height fallen from the top of the arc (flying and water reset it).
		boolean nowGround = p.onGround();
		boolean flying = p.getAbilities().flying || p.isFallFlying();
		if (flying || p.isInWater()) peakY = Double.NaN;
		else if (!nowGround) {
			if (Double.isNaN(peakY) || p.getY() > peakY) peakY = p.getY();
			if (ground && p.getDeltaMovement().y > 0.2) Feel.post("jump", 1f);
		} else if (!ground && !Double.isNaN(peakY)) {
			float fallen = (float) (peakY - p.getY());
			float s = FeelMath.fall(fallen, Feel.num("land.min_blocks", 3f), Feel.num("land.full_blocks", 24f));
			if (s > 0) Feel.post("land", s);
			peakY = Double.NaN;
		}
		ground = nowGround;

		// Swim: in, strokes while moving, under and back up.
		boolean nowIn = p.isInWater();
		boolean nowUnder = p.isUnderWater();
		if (nowIn && !inWater) Feel.post("swim_enter", FeelMath.clamp01((float) Math.abs(p.getDeltaMovement().y) * 2.5f + 0.25f));
		if (nowIn && nowUnder && !under) Feel.post("swim_dive", 1f);
		if (nowIn && !nowUnder && under) Feel.post("swim_surface", 1f);
		boolean stroking = nowIn && (p.isSwimming() || p.getDeltaMovement().horizontalDistanceSqr() > 0.002);
		if (stroking && --strokeTimer <= 0) {
			Feel.post("swim_stroke", p.isSwimming() ? 1f : 0.6f);
			strokeTimer = Math.max(4, Math.round(Feel.num("swim.stroke_every", 14f)));
			WaterRings.splash(p, 0.8f);
		}
		if (!stroking) strokeTimer = 0;
		inWater = nowIn;
		under = nowUnder;

		// Fly and glide.
		boolean nowGlide = FastFlight.isGliding(p) || p.isFallFlying();
		boolean nowFly = flying && !nowGlide;
		if (nowGlide != glide) Feel.post(nowGlide ? "glide_start" : "glide_stop", 1f);
		else if (nowFly != fly) Feel.post(nowFly ? "fly_start" : "fly_stop", 1f);
		glide = nowGlide;
		fly = nowFly;

		// The lantern charge: settling in, full, and the let-go.
		boolean nowCharging = p.isUsingItem() && LanternCharge.started(p);
		float progress = nowCharging ? LanternCharge.progress(p.getTicksUsingItem()) : 0f;
		if (nowCharging && !charging) Feel.post("charge_start", 1f);
		if (nowCharging && progress >= 0.999f && !chargeFull) Feel.post("charge_full", 1f);
		if (!nowCharging && charging) Feel.post("charge_release", chargeFull ? 1f : 0.5f);
		chargeFull = nowCharging && (chargeFull || progress >= 0.999f);
		charging = nowCharging;

		// A hit: by the health it took.
		float health = p.getHealth();
		if (lastHealth >= 0 && health < lastHealth - 0.01f && p.hurtTime > 0) Feel.post("hit", FeelMath.clamp01((lastHealth - health) / 6f + 0.2f));
		lastHealth = health;

		carriage(p);
		footfalls(mc, p);
	}

	private static boolean aboard;
	private static float carriageSpeed;

	/** A ride on a Hope Carriage: climbing on, the pull and the halt, the canter's wind, and every step and stone of the road. */
	private static void carriage(LocalPlayer p) {
		if (!(p.getVehicle() instanceof com.sparky.lanternring.carriage.HopeCarriage c)) {
			if (aboard) Feel.post("carriage_board", 0.6f);
			aboard = false;
			carriageSpeed = 0;
			return;
		}
		if (!aboard) Feel.post("carriage_board", 1f);
		aboard = true;
		float now = Math.abs(c.speed());
		if (now > 0.03f && carriageSpeed <= 0.03f) Feel.post("carriage_start", 1f);
		else if (now <= 0.03f && carriageSpeed > 0.03f) Feel.post("carriage_stop", 1f);
		if (now > 0.27f && carriageSpeed <= 0.27f) Feel.post("carriage_canter", 1f);
		carriageSpeed = now;
		if (c.jolt() > 0.035f) Feel.post("carriage_bump", FeelMath.clamp01(c.jolt() * 6));
	}

	/** Tall creatures' footfalls shake the screen of players near them, stronger closer and heavier. */
	private static void footfalls(Minecraft mc, LocalPlayer p) {
		float minH = Feel.num("footfall.min_height", 2.6f), fullH = Feel.num("footfall.full_height", 6f);
		double radius = Feel.num("footfall.radius", 28f);
		Map<Integer, Long> seen = new HashMap<>();
		Map<Integer, Integer> states = new HashMap<>();
		// MODPOLISH: the reach grows with height (a 120-block Cthulhu is felt from far off; a 3-block bear only close by)
		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius * 5))) {
			if (e == p || e.getBbHeight() < minH || !e.isAlive()) continue;
			double reach = radius * Math.max(1, Math.sqrt(e.getBbHeight() / fullH));
			if (e.distanceTo(p) > reach) continue;
			// a big creature's roar or strike: the screen takes it, as on the moon
			if (e instanceof com.sparky.lanternring.mob.Beast b) {
				int st = b.state(), was = STATES.getOrDefault(e.getId(), -1);
				states.put(e.getId(), st);
				if (st != was && (st == com.sparky.lanternring.mob.Beast.SPECIAL || st == com.sparky.lanternring.mob.Beast.ATTACK) && e.getBbHeight() >= fullH) {
					float r = FeelMath.footfall(e.distanceTo(p), reach, e.getBbHeight(), minH, fullH);
					if (r > 0.02f) Feel.post(st == com.sparky.lanternring.mob.Beast.SPECIAL ? "moon_roar" : "moon_slam", r, e.position());
				}
			}
			long beat = beat(e);
			Long last = BEATS.get(e.getId());
			seen.put(e.getId(), beat);
			if (last == null || beat <= last || beat - last > 2 || !e.onGround()) continue;
			float s = FeelMath.footfall(e.distanceTo(p), reach, e.getBbHeight(), minH, fullH);
			if (s > 0.02f) Feel.post("footfall", s, e.position());
			if (e.isInWater()) WaterRings.splash(e, 1f);
		}
		BEATS.clear();
		BEATS.putAll(seen);
		STATES.clear();
		STATES.putAll(states);
	}

	/**
	 * Which footfall a creature is on. The mammoth from its walk / charge clip (four feet a loop); anything else from
	 * vanilla's walk cycle (a foot down every half swing).
	 */
	private static long beat(LivingEntity e) {
		if (e instanceof Mammoth m && (m.clip == Mammoth.C_WALK || m.clip == Mammoth.C_CHARGE)) {
			float loop = MammothRenderer.clipDuration(m.clip);
			float beats = Math.max(1f, Feel.num("footfall.walk_beats", 4f));
			return loop > 0 ? (long) Math.floor(m.clipTime / (loop / beats)) + ((long) m.clip << 32) : 0;
		}
		if (e instanceof Mammoth) return -1;
		return (long) Math.floor(e.walkAnimation.position() / (float) (Math.PI / 0.6662));
	}
}
