package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.moon.MoonNet;
import com.sparky.lanternring.moon.MoonPath;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 🌙 The flight as he lives it: carries the body along the trip's line, lets him steer a little and drifts him back,
 * turns the view gently toward where he is going, and works out what the sky, the fog, the view's width and the sound
 * should be every frame. The void cannot be left because nothing in it has a place: the globes answer to the trip.
 */
public final class MoonClient {
	/** How far he can push himself off the line before the drift back wins (blocks). */
	private static final double PUSH = 0.055, DRIFT = 0.0024, DRAG = 0.94;

	private static volatile MoonNet.TripPayload trip;
	private static double p, lastP;
	private static Vec3 off = Vec3.ZERO, push = Vec3.ZERO;
	private static final Vector3f lastSlide = new Vector3f(), slideNow = new Vector3f();
	private static final Vector3f leftSun = new Vector3f(0, 1, 0), hereSun = new Vector3f(0, 1, 0);
	private static float streamNow, lastStream;
	/** The view he was last left with by the guide, and how long since he moved the mouse himself. */
	private static float guideYaw, guidePitch, stillTicks;
	private static long lastFrame;
	private static float hush, shownHush = -1, shakeNow;
	private static int age;
	private static SpaceSound wind, hum;

	private MoonClient() {
	}

	public static void register() {
		SpaceSky.init();
		ClientPlayNetworking.registerGlobalReceiver(MoonNet.TripPayload.TYPE, (payload, context) -> take(payload));
		ClientPlayNetworking.registerGlobalReceiver(MoonNet.MapPayload.TYPE, (payload, context) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) return;
			maps();
			SpaceSky.earthMap.ring(payload, mc.level);
		});
		ClientPlayNetworking.registerGlobalReceiver(MoonNet.SettingsPayload.TYPE, (payload, context) -> {
			payload.apply();
			if (payload.open()) Minecraft.getInstance().setScreenAndShow(new MoonScreen());
		});
		// At once, not in the next free moment: a trip still remembered would hide the next world's own loading screen.
		ClientPlayConnectionEvents.INIT.register((handler, mc) -> trip = null);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			trip = null;
			mc.execute(() -> {
			IrisSwitch.restore();
			IrisSwitch.forgetPack();
			SpaceSky.VIEW.off();
			hush = 0;
			if (SpaceSky.earthMap != null) {
				SpaceSky.earthMap.forget();
				SpaceSky.moonMap.forget();
			}
			});
		});
		ClientTickEvents.END_CLIENT_TICK.register(MoonClient::tick);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> IrisSwitch.restore());
		// 🌙 MOONFLIGHT2: the swap-hands key (Z on J's game) does nothing on the way, so a slip never costs him the trip.
		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			if (trip != null) while (mc.options.keySwapOffhand.consumeClick()) { }
		});
		HudElementRegistry.addLast(LanternRing.id("moon_phases"), MoonPhases::draw);
		HudElementRegistry.addFirst(LanternRing.id("sun_glare"), (graphics, delta) -> {
			float g = glare();
			if (g > 0.01f) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (int) (g * 235) << 24 | 0xFFF8EA);
		});
	}

	private static void maps() {
		if (SpaceSky.earthMap == null) {
			SpaceSky.earthMap = new PlanetMap("earth");
			SpaceSky.moonMap = new PlanetMap("moon");
		}
	}

	private static void take(MoonNet.TripPayload next) {
		boolean fresh = trip == null || trip.out() != next.out() || !trip.active();
		if (!next.active()) {
			if (trip != null && p > 0.97) {
				if (MoonSettings.SHAKE.on()) Feel.post("land", MoonSettings.HARD.on() ? 1f : 0.35f);
				if (MoonSettings.HARD.on() && MoonSettings.SHAKE.on()) impact = 1;
				Feel.post("fly_stop", 0.6f);
			}
			trip = null;
			return;
		}
		trip = next;
		if (fresh) {
			p = lastP = next.p();
			off = push = Vec3.ZERO;
			paceKeys = -1;
			stillTicks = 0;
			SpaceSky.VIEW.setOff(next.out());
			leftSun.set(hereSun);
			Feel.post("fly_start", 0.8f);
		} else if (Math.abs(next.p() - p) > 0.03) {
			p = next.p();
		} else {
			p += (next.p() - p) * 0.25;
		}
	}

	public static boolean flying() {
		return trip != null;
	}

	/** True once he is in the world the trip ends in. */
	private static boolean crossed(Level level) {
		return trip != null && MoonWorld.is(level) == trip.out();
	}

	public static double progress() {
		return trip == null ? -1 : p;
	}

	/** Hides the loading screen: the change of world happens in the black. */
	public static boolean hidesLoading() {
		return trip != null;
	}

	/** The real land, clouds and block lights are left out while the haze covers the change. */
	public static boolean landHidden() {
		return trip != null && MoonPath.landHidden(p);
	}

	/** Players on their way are drawn flying flat out, whoever they are. */
	public static boolean cruising(Player who) {
		if (who == Minecraft.getInstance().player) return trip != null && p < 0.95;
		return who.getY() > who.level().getMaxY() + 12 && !who.onGround() && (who.level().dimension() == Level.OVERWORLD || MoonWorld.is(who.level()));
	}

	// ---- each tick ----

	private static void tick(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.isPaused()) return;
		age++;
		MoonPhases.tick(trip == null ? -1 : p);
		IrisSwitch.tick(trip != null, MoonWorld.is(mc.level));
		boolean moon = MoonWorld.is(mc.level);
		if (trip != null || moon || me.getY() > mc.level.getMaxY() - 70) {
			maps();
			double mx = trip == null ? me.getX() : trip.spot().getX(), mz = trip == null ? me.getZ() : trip.spot().getZ();
			if (moon || trip != null && trip.out()) SpaceSky.moonMap.moon(mx, mz, hereSunX(moon));
		}
		lastP = p;
		lastSlide.set(slideNow);
		lastStream = streamNow;
		if (trip != null) {
			// Sprint (with or without forward) and sneak set the pace; the server is told when it changes and runs the same rule.
			int keys = (mc.options.keySprint.isDown() ? 1 : 0) | (mc.options.keyShift.isDown() ? 2 : 0);
			if (keys != paceKeys && ClientPlayNetworking.canSend(MoonNet.PacePayload.TYPE)) ClientPlayNetworking.send(new MoonNet.PacePayload(keys));
			paceKeys = keys;
			double next = p + MoonPath.pace(p, (keys & 1) != 0, (keys & 2) != 0) / trip.ticks();
			if (!crossed(mc.level)) next = Math.min(next, Math.max(p, MoonPath.SWAP + 0.004));
			if (!trip.ready()) next = Math.min(next, Math.max(p, MoonPath.HOLD));
			p = Math.min(1, next);
			streamNow = (float) (MoonPath.smooth(0.14, 0.34, p) * (1 - MoonPath.smooth(0.74, 0.86, p)));
			Vector3f way = SpaceSky.VIEW.ahead.dir;
			SpaceSky.stream.set(way);
			// The near stars come at him and slide the other way when he pushes sideways.
			Vector3f move = new Vector3f(way).mul(0.012f * streamNow).add((float) push.x * 0.035f, (float) push.y * 0.035f, (float) push.z * 0.035f);
			new org.joml.Quaternionf(SpaceSky.VIEW.stars).conjugate().transform(move);
			slideNow.add(move);
		} else {
			streamNow = 0;
			if (moon) SpaceSky.stream.set(0, 1, 0);
		}
		float wantHush = trip == null ? 0 : (float) (MoonPath.hush(p, trip.out(), !trip.out()) * MoonSettings.HUSH.get());
		hush += Mth.clamp(wantHush - hush, -0.05f, 0.05f);
		if (Math.abs(hush - shownHush) > 0.01f && age % 3 == 0) {
			shownHush = hush;
			for (net.minecraft.sounds.SoundSource s : net.minecraft.sounds.SoundSource.values()) mc.getSoundManager().refreshCategoryVolume(s);
		}
		if (trip != null) {
			if (wind == null || wind.isStopped()) mc.getSoundManager().play(wind = new SpaceSound(SpaceSound.Kind.WIND, mc));
			if (hum == null || hum.isStopped()) mc.getSoundManager().play(hum = new SpaceSound(com.sparky.lanternring.client.MoonHooks.carriesRing(me) ? SpaceSound.Kind.HUM : SpaceSound.Kind.BREATH, mc));
		}
		// The air shakes him on the way out of it and into it; there is none on the moon's side.
		float shake = 0;
		if (trip != null && MoonSettings.SHAKE.on()) {
			boolean airLeft = trip.out();
			shake = (float) (airLeft ? MoonPath.smooth(0.01, 0.06, p) * (1 - MoonPath.smooth(0.12, 0.22, p)) : MoonPath.smooth(0.8, 0.86, p) * (1 - MoonPath.smooth(0.9, 0.95, p)));
		}
		// A hard landing rumbles harder as he falls, and the hit shakes the ground under him for a second.
		if (trip != null && MoonSettings.SHAKE.on() && MoonSettings.HARD.on()) shake = Math.max(shake, (float) (0.9 * MoonPath.smooth(MoonPath.DESCENT + 0.04, 1, p)));
		shake = Math.max(shake, impact * 3f);
		impact *= 0.86f;
		shakeNow += (shake - shakeNow) * (impact > 0.5f ? 0.6f : 0.2f);
	}

	/** The pace keys last sent to the server. */
	private static int paceKeys;

	/** The hit of a hard landing, 1 at the moment of touching down. */
	private static float impact;

	private static double hereSunX(boolean moon) {
		return moon ? hereSun.x : 1;
	}

	/** Loudness of one of the flight's own sounds, 0 to 1. */
	static float loud(SpaceSound.Kind kind) {
		if (trip == null) return 0;
		if (kind == SpaceSound.Kind.WIND) {
			double left = trip.out() ? MoonPath.smooth(0, 0.03, p) * (1 - MoonPath.smooth(0.07, 0.21, p)) : 0;
			double ahead = trip.out() ? 0 : MoonPath.smooth(0.8, 0.87, p) * (1 - MoonPath.smooth(0.92, 0.995, p));
			return (float) Math.max(left, ahead);
		}
		return hush * 0.9f;
	}

	/** How much of every other sound is left. */
	public static float worldSound() {
		return 1 - 0.97f * hush;
	}

	/**
	 * Moves the body for this tick instead of the game's own flying. Pushing any way works, and more and more weakly;
	 * let go and he drifts back on line. Near the far ground the line takes over, so he always comes down on his spot.
	 */
	public static boolean carry(LocalPlayer me) {
		if (trip == null) return false;
		boolean far = crossed(me.level());
		Vec2 in = me.input.getMoveVector();
		Vec3 look = me.getLookAngle(), side = new Vec3(Math.cos(Math.toRadians(me.getYRot())), 0, Math.sin(Math.toRadians(me.getYRot())));
		Vec3 want = look.scale(in.y).add(side.scale(in.x));
		if (me.input.keyPresses.jump()) want = want.add(0, 1, 0);
		if (me.input.keyPresses.shift()) want = want.add(0, -1, 0);
		// 🌙 MOONFLIGHT2: he steers right into the last drop (was: none after 80%); only the last few seconds pull him onto his spot.
		double free = 1 - MoonPath.smooth(MoonPath.DESCENT + 0.02, 0.955, p);
		push = push.add(want.scale(PUSH * free)).subtract(off.scale(DRIFT + 0.05 * (1 - free))).scale(DRAG);
		off = off.add(push);
		if (free < 0.999) off = off.scale(0.85 + 0.15 * free);
		Vec3 to = MoonTrips.line(far, p, trip.ticks(), trip.x(), trip.y(), trip.z(), trip.spot(), trip.voidX(), trip.voidZ()).add(off);
		Vec3 step = to.subtract(me.position());
		double len = step.length();
		if (len > 60) {
			// Only after a lost moment (a slow change of world): nobody can see it, the sky has no marks.
			me.setPos(to);
			me.setOldPosAndRot();
			me.setDeltaMovement(Vec3.ZERO);
			return true;
		}
		if (len > 8) step = step.scale(8 / len);
		me.move(MoverType.SELF, step);
		me.setDeltaMovement(step);
		me.resetFallDistance();
		return true;
	}

	// ---- each frame ----

	/** Before the camera lines up: the view drifts toward where he is going, unless he is looking round himself. */
	public static void guide(LocalPlayer me) {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		if (trip == null || MoonSettings.GUIDE.get() <= 0 || Minecraft.getInstance().isPaused()) return;
		float yaw = me.getYRot(), pitch = me.getXRot();
		if (Math.abs(yaw - guideYaw) > 0.02f || Math.abs(pitch - guidePitch) > 0.02f) stillTicks = 0;
		else stillTicks += dt * 20;
		if (stillTicks > 25) {
			Vector3f at = new Vector3f(SpaceSky.VIEW.ahead.dir);
			double pull = MoonPath.smooth(0.16, 0.26, p);
			float toPitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(at.y, -1, 1))), toYaw = (float) Math.toDegrees(Math.atan2(-at.x, at.z));
			if (p > SpaceView.FLIP_IN - 0.04) {
				// Down the face of the moon, then up to its horizon for the landing, never straight at his feet.
				toPitch = Math.min(toPitch, (float) Mth.lerp(MoonPath.smooth(0.88, 0.985, p), 52, 4));
				Vector3f ahead = new Vector3f(trip.out() ? SpaceView.EARTH_HANGS : new Vector3f((float) -Math.sin(Math.toRadians(trip.yaw())), 0, (float) Math.cos(Math.toRadians(trip.yaw()))));
				if (at.y < -0.9f || p > 0.84) toYaw = p > 0.86 ? (float) Math.toDegrees(Math.atan2(-ahead.x, ahead.z)) : yaw;
			} else if (at.y > 0.97f) {
				toYaw = yaw;
			}
			float ease = (float) (1 - Math.exp(-dt * 0.9 * MoonSettings.GUIDE.get() * pull * Math.min(1, (stillTicks - 25) / 40)));
			float dy = Mth.wrapDegrees(toYaw - yaw) * ease, dx = (toPitch - pitch) * ease;
			me.setYRot(yaw + dy);
			me.yRotO += dy;
			me.setXRot(pitch + dx);
			me.xRotO += dx;
		}
		guideYaw = me.getYRot();
		guidePitch = me.getXRot();
	}

	/** Works out the sky for this frame. {@code sunAngle}: the game's own, in radians, 0 at noon. */
	public static void frame(Camera camera, float partial, float sunAngle) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		hereSun.set((float) -Math.sin(sunAngle), (float) Math.cos(sunAngle), 0);
		SpaceView v = SpaceSky.VIEW;
		boolean moon = MoonWorld.is(mc.level);
		Vec3 eye = camera.position();
		SpaceSky.clouds = (age + partial) * 0.00025f;
		if (trip != null) {
			double at = Mth.lerp(partial, lastP, p);
			boolean far = crossed(mc.level);
			if (!far) leftSun.set(hereSun);
			maps();
			v.trip(trip.out(), at, trip.ticks(), trip.ground(), trip.yaw(), MoonSettings.SHRINK.get(), leftSun, hereSun, far, SpaceSky.earthMap.ready || !trip.out(),
					trip.out() ? SpaceSky.moonMap.ready : SpaceSky.earthMap.ready);
			stretch(v);
			boolean nearLeft = !far, nearAhead = far;
			double leftX = trip.x(), leftZ = trip.z(), toX = far ? eye.x : trip.voidX(), toZ = far ? eye.z : trip.voidZ();
			if (nearLeft) {
				leftX = eye.x;
				leftZ = eye.z;
			}
			SpaceSky.onEarthX = trip.out() ? leftX : toX;
			SpaceSky.onEarthZ = trip.out() ? leftZ : toZ;
			SpaceSky.onMoonX = trip.out() ? toX : leftX;
			SpaceSky.onMoonZ = trip.out() ? toZ : leftZ;
			SpaceSky.streamSpeed = Mth.lerp(partial, lastStream, streamNow);
		} else if (moon) {
			v.standing(eye.y - MoonWorldGround(), eye.z, hereSun);
			SpaceSky.onMoonX = eye.x;
			SpaceSky.onMoonZ = eye.z;
			SpaceSky.streamSpeed = 0;
		} else {
			v.off();
		}
		SpaceSky.slide.set(lastSlide).lerp(slideNow, partial);
		float day = (float) MoonPath.smooth(-0.1, 0.25, moon ? hereSun.y : v.sun.dot(new Vector3f(v.ahead.moon ? v.ahead.dir : v.left.dir).negate()));
		float lit = Mth.lerp(day, 0.1f, 0.56f);
		SpaceSky.dustHaze.set(lit, lit * 0.995f, lit * 0.975f);
	}

	/** The land's usual height under the globe's own edge. */
	private static double MoonWorldGround() {
		return 66;
	}

	// ---- the stretch of space ----

	/** The view's width against the plain one: space slowly opens round him, then closes on the moon. */
	private static double stretchNow() {
		if (trip == null) return 1;
		double open = MoonPath.smooth(0.2, 0.5, p) * (1 - MoonPath.smooth(0.52, 0.74, p)), close = MoonPath.smooth(0.56, 0.78, p) * (1 - MoonPath.smooth(0.8, 0.9, p));
		return 1 + MoonSettings.ZOOM.get() * (0.3 * open - 0.2 * close);
	}

	public static float fov() {
		return (float) stretchNow();
	}

	/**
	 * The dolly zoom: while the view opens, the globes are held at the size they had, so only the space round them
	 * runs away. (A wider view would shrink them too, and the eye would read it as a zoom, not as distance.)
	 */
	private static void stretch(SpaceView v) {
		double k = stretchNow();
		if (Math.abs(k - 1) < 1e-3) return;
		for (SpaceView.Globe g : new SpaceView.Globe[] {v.left, v.ahead}) {
			if (g.altitude < 0.5) continue;
			double part = MoonPath.smooth(0.5, 3, g.altitude);
			double sin = Math.min(0.95, 1 / (1 + g.altitude) * (1 + (k - 1) * part));
			g.altitude = (float) (1 / sin - 1);
		}
	}

	// ---- fog, glare, shake ----

	/** The fog for this frame: thin enough to see the land from far above it, thick where the land is swapped for the globe. */
	public static void fog(FogData fog, Camera camera, float renderDistance) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
		boolean moon = MoonWorld.is(mc.level);
		if (!moon) SpaceSky.airHaze.set(fog.color.x, fog.color.y, fog.color.z);
		if (trip == null && !moon) return;
		Vector3fc c = moon ? SpaceSky.dustHaze : SpaceSky.airHaze;
		fog.color.set(c.x(), c.y(), c.z(), fog.color.w);
		fog.environmentalStart = Math.max(fog.environmentalStart, 4000);
		fog.environmentalEnd = Math.max(fog.environmentalEnd, 8000);
		if (moon) {
			fog.renderDistanceStart = renderDistance * 0.7f;
			fog.renderDistanceEnd = renderDistance;
		}
		if (trip == null) return;
		boolean far = crossed(mc.level);
		double above = far ? MoonPath.drop(p, trip.ticks()) : trip.ground() + MoonPath.rise(p, trip.ticks());
		// From high up the whole land is farther away than the edge of what is loaded: let it show.
		float see = (float) (above * 1.7);
		if (see > fog.renderDistanceEnd) {
			fog.renderDistanceStart = see * 0.8f;
			fog.renderDistanceEnd = see;
		}
		float haze = far ? SpaceSky.VIEW.ahead.haze : SpaceSky.VIEW.left.haze;
		if (haze > 0.001f) {
			// Full haze hides everything at the land's distance and nothing near him: the others stay clear.
			float near = (float) Math.min(above * 0.4, 110), end = (float) Math.max(near + 1, above * 0.75);
			float far0 = (float) above;
			fog.environmentalStart = Mth.lerp(haze, far0 * 0.9f, near);
			fog.environmentalEnd = haze > 0.995f ? end : Mth.lerp(haze, far0 * 9f, end);
		}
	}

	/** 0 to 1: how much the sun blinds him, by how straight he looks at it. */
	private static float glare() {
		SpaceView v = SpaceSky.VIEW;
		Minecraft mc = Minecraft.getInstance();
		if (!v.on || mc.level == null) return 0;
		Camera camera = mc.gameRenderer.mainCamera();
		float into = camera.forwardVector().dot(v.sun);
		if (into < 0.8f || hidden(v.left, v.sun) || hidden(v.ahead, v.sun)) return 0;
		if (trip == null && mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, camera.blockPosition()) < 12) return 0;
		// A smaller, farther sun (MOONFLIGHT2) blinds only when looked at nearly straight, and less.
		double size = MoonSettings.SUN.get(), lo = 1 - 0.14 * size;
		return (float) (Math.pow(MoonPath.smooth(lo, 1, into), 2.2) * 0.72f * v.sunlight * (0.35 + 0.65 * Math.min(1, size)));
	}

	private static boolean hidden(SpaceView.Globe g, Vector3f sun) {
		return g.alpha > 0.5f && g.dir.dot(sun) > Math.sqrt(Math.max(0, 1 - 1 / ((1.0 + g.altitude) * (1 + g.altitude))));
	}

	/** Small turns of the view while the air shakes him: 0 nod, 1 turn, 2 roll (degrees). */
	public static float shake(int axis, float partial) {
		if (shakeNow < 0.01f) return 0;
		return shakeNow * Feel.shakeScale() * new float[] {0.5f, 0.35f, 0.6f}[axis] * FeelMath.shake((age + partial) * 0.75f, 5 + axis);
	}

	/** A slow lean as the moon's edge comes round. */
	public static float roll(float partial) {
		if (trip == null) return 0;
		return (float) (7 * MoonPath.smooth(SpaceView.FLIP_IN, SpaceView.FLIP_IN + 0.07, p) * (1 - MoonPath.smooth(0.8, 0.9, p))) * Feel.tiltScale();
	}

	/** Space covers the whole sky: the game's own is not drawn at all. */
	public static boolean covers() {
		return SpaceSky.VIEW.on && SpaceSky.VIEW.space >= 0.999f;
	}
}
