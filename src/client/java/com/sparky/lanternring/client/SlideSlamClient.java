package com.sparky.lanternring.client;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.net.SlideSlamPayload;
import com.sparky.lanternring.slide.SlidePhysics;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The local player's side of Pass 442 (J, 6 Dec). Player movement is client-side, so here:
 * <ul>
 * <li>the Titanfall slide: crouch while sprinting drops you into a slide that keeps your speed (SlidePhysics); jump
 * out and it is kept with a push, the air does not eat it, and landing with crouch held slides on (slide-hops);</li>
 * <li>the speed slam: running or flying into a mob past the Ring Lab speed tells the server (SlideSlam.impact);</li>
 * <li>feet-first landings: a hard floor landing (three-point), a fast hit on a wall (crouch, held a moment; jump to
 * kick off) or a ceiling (hang a moment); a mob fallen onto is pin-kicked and you bounce off it.</li>
 * </ul>
 * Nothing here breaks blocks. The server's answer brings the shake and haze (the "blur") and the mob reactions.
 */
public final class SlideSlamClient {
	public enum Pose { NONE, SLIDE, FLOOR, WALL, CEILING }

	private enum State { NONE, SLIDING, AIR_CARRY, HOLD }

	/** A floor landing: falling at least this fast (blocks a tick; ~2.5 blocks of fall). */
	public static final double LAND_FALL = 0.5;
	/** A ceiling hang: going up at least this fast when you hit it (a plain jump is 0.42). */
	public static final double CEILING_UP = 0.5;
	/** How long a wall crouch and a ceiling hang hold, and a floor landing has the keys. */
	private static final int WALL_HOLD = 12, CEILING_HOLD = 14, FLOOR_HOLD = 5;
	/** How long a landing pose shows. */
	public static final int POSE_TICKS = 14;
	/** The same mob is not hit again for this many ticks. */
	private static final int AGAIN = 10;

	private static State state = State.NONE;
	private static double speed;
	private static Vec3 dir = Vec3.ZERO, wallNormal = Vec3.ZERO, lastPos = null, moved = Vec3.ZERO, before = Vec3.ZERO;
	private static int hold, carry;
	private static Pose holdPose = Pose.NONE;
	private static boolean wasShift, wasGround = true, wasSprint;
	private static final Int2LongOpenHashMap HIT = new Int2LongOpenHashMap();
	/** Landing poses by entity id: {pose ordinal, start tick}. */
	private static final Int2ObjectOpenHashMap<long[]> POSES = new Int2ObjectOpenHashMap<>();
	private static float haze, prevHaze;
	/** Counters for tests and the try list. */
	public static int slides, hops, landings, impacts;

	private SlideSlamClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SlideSlamPayload.TYPE, (payload, context) -> handle(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
		ClientTickEvents.END_CLIENT_TICK.register(SlideSlamClient::tick);
		HudElementRegistry.addFirst(LanternRing.id("slide_slam_haze"), SlideSlamClient::extract);
		ReactFx.register();
	}

	private static void reset() {
		state = State.NONE;
		lastPos = null;
		HIT.clear();
		POSES.clear();
		haze = prevHaze = 0;
	}

	/** Whether the slide or a hold has the movement keys. */
	public static boolean locked() {
		return state == State.SLIDING || state == State.HOLD;
	}

	public static boolean sliding() {
		return state == State.SLIDING;
	}

	/** The landing (or slide) pose shown on entity {@code id}, and how far through it is (0-1), or null. */
	static long[] pose(int id) {
		return POSES.get(id);
	}

	private static void handle(SlideSlamPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		switch (p.action()) {
			case SlideSlamPayload.POSE -> {
				if (mc.player == null || p.entity() != mc.player.getId()) setPose(p.entity(), surfacePose(p.surface()), mc.level.getGameTime());
			}
			case SlideSlamPayload.REACT -> ReactFx.react(p.entity(), p.surface(), (int) p.x(), (int) p.y(), (int) p.z(), mc.level.getGameTime());
			case SlideSlamPayload.SHAKE -> {
				float s = (float) p.x();
				RingShake.kick(2.5f * s, true);
				haze = Math.min(1f, haze + 0.45f * s);
			}
			default -> {
			}
		}
	}

	private static Pose surfacePose(int surface) {
		return switch (surface) {
			case SlideSlamPayload.WALL -> Pose.WALL;
			case SlideSlamPayload.CEILING -> Pose.CEILING;
			default -> Pose.FLOOR;
		};
	}

	private static void setPose(int id, Pose pose, long now) {
		POSES.put(id, new long[] {pose.ordinal(), now});
	}

	private static void tick(Minecraft mc) {
		prevHaze = haze;
		haze = Math.max(0f, haze - 0.08f);
		if (mc.level == null) return;
		long now = mc.level.getGameTime();
		POSES.int2ObjectEntrySet().removeIf(e -> e.getValue()[0] != Pose.SLIDE.ordinal() && now - e.getValue()[1] > POSE_TICKS + 4);
		HIT.int2LongEntrySet().removeIf(e -> now - e.getLongValue() > AGAIN);
	}

	/** LocalPlayer.aiStep, before the game moves the player: the speed you had coming in. */
	public static void beforeMove(LocalPlayer player) {
		before = player.getDeltaMovement();
	}

	/** LocalPlayer.aiStep, after the game moved the player. */
	public static void afterMove(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 pos = player.position();
		Vec3 last = moved;
		moved = lastPos == null ? Vec3.ZERO : pos.subtract(lastPos);
		lastPos = pos;
		boolean shift = mc.options.keyShift.isDown();
		boolean ground = player.onGround();
		LabSettings lab = LabSettings.get();
		boolean free = !player.getAbilities().flying && !player.isFallFlying() && !player.isInWater() && !player.isPassenger() && !player.isSpectator()
				&& !PowerSlide.locked();
		long now = player.level().getGameTime();
		if (!free) {
			end(player);
		} else {
			// The speed you came in at: last tick's move (this tick's is cut short by whatever you hit).
			Vec3 in = new Vec3(Math.abs(moved.x) > Math.abs(last.x) ? moved.x : last.x, Math.min(before.y, moved.y), Math.abs(moved.z) > Math.abs(last.z) ? moved.z : last.z);
			hits(player, lab, in, now);
			switch (state) {
				case NONE -> {
					if (landed(player, lab, ground, shift, now)) break;
					double flat = Math.hypot(moved.x, moved.z);
					if (lab.slideMove != LabSettings.SlideMove.OFF && ground && shift && !wasShift && (wasSprint || flat >= SlidePhysics.START)) {
						startSlide(player, SlidePhysics.entry(flat), moved);
					}
				}
				case SLIDING -> slide(player, shift, ground, now);
				case AIR_CARRY -> {
					if (landed(player, lab, ground, shift, now)) break;
					airCarry(player, ground, shift);
				}
				case HOLD -> holding(player, mc, now);
			}
		}
		wasShift = shift;
		wasGround = ground;
		wasSprint = player.isSprinting();
	}

	private static void end(LocalPlayer player) {
		if (state == State.SLIDING) POSES.remove(player.getId());
		state = State.NONE;
	}

	private static void startSlide(LocalPlayer player, double at, Vec3 way) {
		Vec3 flat = new Vec3(way.x, 0, way.z);
		dir = flat.lengthSqr() < 1e-4 ? look(player) : flat.normalize();
		speed = Math.min(SlidePhysics.MOST, at);
		state = State.SLIDING;
		setPose(player.getId(), Pose.SLIDE, player.level().getGameTime());
		player.setDeltaMovement(dir.x * speed, player.getDeltaMovement().y, dir.z * speed);
		slides++;
		if (ClientPlayNetworking.canSend(SlideSlamPayload.TYPE)) ClientPlayNetworking.send(new SlideSlamPayload(SlideSlamPayload.SLIDE, -1, 0, speed, 0, 0));
	}

	private static Vec3 look(LocalPlayer player) {
		Vec3 l = player.getLookAngle();
		Vec3 f = new Vec3(l.x, 0, l.z);
		return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
	}

	private static void slide(LocalPlayer player, boolean shift, boolean ground, long now) {
		Vec3 v = player.getDeltaMovement();
		if (!ground) {
			// Jumped out (a slide-hop: the speed kept and a push added) or slid off an edge: the air keeps it.
			boolean jumped = v.y > 0.2;
			if (jumped) {
				speed = SlidePhysics.hop(speed);
				hops++;
			}
			player.setDeltaMovement(dir.x * speed, v.y, dir.z * speed);
			POSES.remove(player.getId());
			state = State.AIR_CARRY;
			carry = 60;
			return;
		}
		if (!shift || player.horizontalCollision) {
			end(player);
			return;
		}
		speed = SlidePhysics.step(speed, moved.y);
		if (SlidePhysics.ends(speed)) {
			end(player);
			return;
		}
		// Steer a little toward where you look (2.5 degrees a tick).
		Vec3 want = look(player);
		double cross = dir.x * want.z - dir.z * want.x;
		double turn = Math.max(-0.044, Math.min(0.044, Math.atan2(cross, dir.dot(want))));
		double c = Math.cos(turn), s = Math.sin(turn);
		dir = new Vec3(dir.x * c - dir.z * s, 0, dir.x * s + dir.z * c).normalize();
		player.setDeltaMovement(dir.x * speed, v.y, dir.z * speed);
		player.resetFallDistance();
	}

	private static void airCarry(LocalPlayer player, boolean ground, boolean shift) {
		boolean onLine = WebShooterClient.rope(0) != null || WebShooterClient.rope(1) != null;
		Vec3 v = player.getDeltaMovement();
		double flat = Math.hypot(v.x, v.z);
		if (ground) {
			double came = Math.hypot(moved.x, moved.z);
			state = State.NONE;
			// Landing with crouch held slides on at the speed you carried: hops build momentum.
			if (shift && came >= SlidePhysics.START && LabSettings.get().slideMove != LabSettings.SlideMove.OFF) startSlide(player, came, moved);
			return;
		}
		if (onLine || player.horizontalCollision || --carry <= 0) {
			state = State.NONE;
			return;
		}
		// Vanilla air keeps 0.91 a tick sideways; after a slide-hop it keeps AIR_KEEP.
		double k = Math.min(SlidePhysics.MOST / Math.max(1e-6, flat), SlidePhysics.AIR_KEEP / 0.91);
		player.setDeltaMovement(v.x * k, v.y, v.z * k);
	}

	/** A feet-first landing on the floor, a wall or a ceiling. True if one started. */
	private static boolean landed(LocalPlayer player, LabSettings lab, boolean ground, boolean shift, long now) {
		if (lab.feetLanding == LabSettings.FeetLanding.OFF) return false;
		boolean onLine = WebShooterClient.rope(0) != null || WebShooterClient.rope(1) != null;
		double slamAt = lab.speedSlam.perTick();
		if (ground && !wasGround && before.y <= -LAND_FALL) {
			double sp = new Vec3(moved.x, before.y, moved.z).length();
			land(player, SlideSlamPayload.FLOOR, -1, sp, player.fallDistance, sp >= slamAt);
			Vec3 v = player.getDeltaMovement();
			if (shift && lab.slideMove != LabSettings.SlideMove.OFF && Math.hypot(moved.x, moved.z) >= SlidePhysics.START) {
				// Land into a slide.
				startSlide(player, Math.hypot(moved.x, moved.z), moved);
			} else {
				player.setDeltaMovement(v.x * 0.3, v.y, v.z * 0.3);
				startHold(Pose.FLOOR, FLOOR_HOLD, Vec3.ZERO);
			}
			return true;
		}
		if (ground || onLine) return false;
		if (player.verticalCollision && !player.verticalCollisionBelow && before.y >= CEILING_UP) {
			land(player, SlideSlamPayload.CEILING, -1, before.length(), 0, false);
			startHold(Pose.CEILING, CEILING_HOLD, new Vec3(0, -1, 0));
			player.setDeltaMovement(Vec3.ZERO);
			return true;
		}
		double flatIn = Math.hypot(before.x, before.z);
		if (player.horizontalCollision && !player.minorHorizontalCollision && flatIn >= Math.max(0.3, slamAt * 0.8)) {
			Vec3 v = player.getDeltaMovement();
			Vec3 n = Math.abs(before.x) > 0.05 && Math.abs(v.x) < 1e-3 ? new Vec3(-Math.signum(before.x), 0, 0)
					: new Vec3(0, 0, -Math.signum(before.z));
			land(player, SlideSlamPayload.WALL, -1, before.length(), 0, false);
			startHold(Pose.WALL, WALL_HOLD, n);
			player.setDeltaMovement(Vec3.ZERO);
			return true;
		}
		return false;
	}

	private static void startHold(Pose pose, int ticks, Vec3 normal) {
		state = State.HOLD;
		hold = ticks;
		holdPose = pose;
		wallNormal = normal;
	}

	private static void holding(LocalPlayer player, Minecraft mc, long now) {
		player.resetFallDistance();
		boolean jump = mc.options.keyJump.isDown();
		if (holdPose == Pose.FLOOR) {
			if (--hold <= 0) state = State.NONE;
			return;
		}
		if (jump && holdPose == Pose.WALL) {
			// Kick off the wall: away from it, up, and a little where you look.
			Vec3 l = player.getLookAngle();
			player.setDeltaMovement(wallNormal.x * 0.55 + l.x * 0.25, 0.55, wallNormal.z * 0.55 + l.z * 0.25);
			state = State.NONE;
			POSES.remove(player.getId());
			return;
		}
		if (--hold <= 0 || mc.options.keyShift.isDown() && holdPose == Pose.CEILING || player.onGround()) {
			state = State.NONE;
			return;
		}
		player.setDeltaMovement(Vec3.ZERO);
	}

	private static void land(LocalPlayer player, int surface, int target, double sp, double fell, boolean slam) {
		landings++;
		setPose(player.getId(), surfacePose(surface), player.level().getGameTime());
		RingShake.kick(surface == SlideSlamPayload.FLOOR ? 1.2f + (float) sp : 0.8f, surface == SlideSlamPayload.FLOOR);
		if (ClientPlayNetworking.canSend(SlideSlamPayload.TYPE)) ClientPlayNetworking.send(new SlideSlamPayload(SlideSlamPayload.LAND, target, surface, sp, fell, slam ? 1 : 0));
	}

	/** Mobs in the way this tick: fallen onto (a pin kick), or run into past the slam speed. */
	private static void hits(LocalPlayer player, LabSettings lab, Vec3 in, long now) {
		double sp = in.length();
		boolean falling = in.y <= -0.4 && -in.y >= Math.hypot(in.x, in.z);
		boolean fast = lab.speedSlam != LabSettings.SpeedSlam.OFF && sp >= lab.speedSlam.perTick();
		if (!falling && !fast || state == State.HOLD) return;
		AABB swept = player.getBoundingBox().expandTowards(in).inflate(0.2);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, swept, e -> e != player && e.isAlive() && !(e instanceof Player) && !HIT.containsKey(e.getId()))) {
			double d = e.distanceToSqr(player);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		if (best == null) return;
		HIT.put(best.getId(), now);
		if (falling && lab.feetLanding != LabSettings.FeetLanding.OFF && player.getY() >= best.getY() + best.getBbHeight() * 0.5) {
			// Feet first onto it: the pin kick, and you spring off it.
			land(player, SlideSlamPayload.FLOOR, best.getId(), sp, player.fallDistance, false);
			player.setDeltaMovement(in.x * 0.3, 0.45, in.z * 0.3);
			player.resetFallDistance();
			startHold(Pose.FLOOR, 2, Vec3.ZERO);
			return;
		}
		if (!fast) return;
		impacts++;
		if (ClientPlayNetworking.canSend(SlideSlamPayload.TYPE)) ClientPlayNetworking.send(new SlideSlamPayload(SlideSlamPayload.IMPACT, best.getId(), 0, in.x, in.y, in.z));
		// You hit something: most of your speed goes into it.
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.4, v.y, v.z * 0.4);
		if (state == State.SLIDING) speed *= 0.4;
		RingShake.kick(1.5f);
	}

	/** The haze after a hard hit (the "blur" stand-in): a pale wash that fades in half a second. */
	private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float h = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), prevHaze, haze);
		if (h <= 0.01f) return;
		int a = Math.round(255 * Mth.clamp(h * 0.35f, 0f, 0.35f));
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), a << 24 | 0xDDE6EE);
	}
}
