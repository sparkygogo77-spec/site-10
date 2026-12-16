package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebLinePayload;
import com.sparky.lanternring.web.WebRope;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The local player's web-shooters (Pass 440). Right click holds the main hand's line; with a second
 * shooter in the off hand, left click holds the left line (J, 6 Dec: "left click is left hand right
 * click is right handed"). Player movement is the client's, so the swing runs here, line for line the
 * Builder's (WebRope): the rope only pulls and takes up its own slack, Shift reels it in, the air on a
 * line keeps 0.99 a tick, and the rope wraps round corners.
 * <p>
 * Pass 441 (J, 6 Dec, after playing it): no Space to be hauled. The line you shot last pulls you along it on
 * its own ({@link WebRope#AUTO_PULL}, gravity whole, so it draws you in along an arc) and lets go at the
 * anchor, flinging you on. Double-click a surface: a zip straight to it, kept after you let go, holding
 * you on it as you arrive; double-click a mob: it is thrown to you in an arc. Space mid-swing: one exit
 * boost up, more the faster you swing, then none until a new line sticks. Shot steeply down at the ground
 * while in the air: a slam line that drags you down; the server lands the slam (the old safety net is gone).
 * Holding back (S) on one or two lines stretches them (no pull, moving away slower the tighter they get);
 * letting go of S flings you in an arc over the anchor and the wall it is on and 45-100 blocks on, by the
 * tension; while flung, air streaks and a slightly wider view show the speed.
 * Lines are drawn thin and white from the hand, thinning along their length (J, 28 Nov: "a line that
 * gets thinner along its length, led by the hand").
 */
public final class WebShooterClient {
	private static final Identifier STRAND = Identifier.withDefaultNamespace("textures/block/white_wool.png");
	private static final int NO_OVERLAY = 10 << 16;

	/** The local player's lines: 0 = main hand (right click), 1 = off hand (left click). */
	private static final WebRope[] ROPES = new WebRope[2];
	private static final Vec3[] BEFORE = new Vec3[2];
	private static final boolean[] WAS = new boolean[2];
	/** Ticks since each hand last fired (the hand turns as it fires). */
	private static final int[] SHOT_AGE = {99, 99};
	private static boolean hauling;
	/** What each line is: a swing (held while the button is), a zip or a slam (both kept until they arrive). */
	public enum Mode { SWING, ZIP, SLAM }
	private static final Mode[] MODE = {Mode.SWING, Mode.SWING};
	/** The local clock, ticks: when each hand was last pressed and last shot. */
	private static long clock;
	private static final long[] PRESSED = {-99, -99}, SHOT = {-99, -99};
	/** A mob pulled by each hand: its id and ticks left to draw the line to it. */
	private static final int[] PULLED = {-1, -1}, PULL_LEFT = new int[2];
	/** One exit boost per swing; a zip's perch; Space last tick; where the body was last tick; ticks a zip or slam has pulled. */
	private static boolean boostReady, wasJump;
	private static int perch, pulling;
	private static Vec3 lastPos = Vec3.ZERO;
	/** The stretch slingshot: held back on the lines now, how tight (0..1), and flying from a fling (its own air till you land). */
	private static boolean charging, flung;
	private static double tension;
	/** The fling's plan: which way, and its speed sideways and up now, blocks/tick. */
	private static Vec3 flingDir = Vec3.ZERO;
	private static double flingSide, flingUp;
	private static final double[] TIGHT = new double[2];
	/** The rush of a fling, 0..1, last tick and now (streaks and the view's widening). */
	private static float rush, prevRush;
	/** Tests: boosts given, zips arrived, flings, the mode of the last line shot. */
	public static int boosts, zipsArrived, flings;
	public static Mode lastMode = Mode.SWING;
	/** How many lines and first-person arms were last drawn (tests). */
	public static int drawnLines, drawnArms;
	private static int haulTicks;
	/**
	 * WEBSWING2: the hand a zip perched with and whether its button is still down (held, you stay on the wall; let go,
	 * you drop and can shoot again at once); jump-swing's light-gravity ticks left; what the body meant to move this
	 * tick (the speed after beforeMove) and where it last stood clear of every block; ticks since the web last moved you.
	 */
	private static int perchHand = -1, floatTicks, webTicks = 99;
	private static boolean perchHeld;
	private static Vec3 meant = Vec3.ZERO, safePos;
	/** Tests: jump-swings given, web moves stopped by a hit, ticks pulled back out of a block, the last jump-swing's height plan. */
	public static int jumpSwings, hitsStopped, unclipped;
	public static double lastJumpHeight;
	/** Other players' lines, by entity id: {right anchor, left anchor}. */
	private static final Int2ObjectMap<Vec3[]> REMOTE = new Int2ObjectOpenHashMap<>();
	/** Where each first-person fist was last drawn, in view space at hand-view scale. */
	private static final Vector3f[] FIST_VIEW = new Vector3f[2];
	private static final long[] FIST_AT = new long[2];

	private WebShooterClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WebLinePayload.TYPE, (payload, context) -> handle(payload));
		LevelRenderEvents.COLLECT_SUBMITS.register(WebShooterClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
		ClientTickEvents.START_CLIENT_TICK.register(WebShooterClient::countClicks);
		net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addFirst(com.sparky.lanternring.LanternRing.id("web_streaks"), WebShooterClient::streaks);
		WebFeel.register();
		WebRopes.register();
	}

	/** Clicks since last tick, per hand: a click shorter than a tick is never seen as held, so they are counted here. */
	private static final int[] CLICKS = new int[2];
	private static int jumpClicks;

	/** Before the game handles its keys: the shooters' clicks are theirs (the mixin cancels them anyway). */
	private static void countClicks(Minecraft mc) {
		if (mc.player == null || mc.gui.screen() != null) return;
		while (WebShooterItem.canShoot(mc.player, 0) && mc.options.keyUse.consumeClick()) CLICKS[0]++;
		while (WebShooterItem.canShoot(mc.player, 1) && mc.options.keyAttack.consumeClick()) CLICKS[1]++;
		// Nothing else takes Space's clicks; a tap shorter than a tick still boosts.
		while (mc.options.keyJump.consumeClick()) jumpClicks++;
	}

	private static void reset() {
		ROPES[0] = ROPES[1] = null;
		WAS[0] = WAS[1] = false;
		hauling = false;
		boostReady = false;
		perch = 0;
		perchHand = -1;
		perchHeld = false;
		floatTicks = 0;
		webTicks = 99;
		safePos = null;
		charging = flung = false;
		tension = TIGHT[0] = TIGHT[1] = 0;
		PULL_LEFT[0] = PULL_LEFT[1] = 0;
		REMOTE_PULL.clear();
		REMOTE.clear();
	}

	/** Left click is the left line (two shooters held), so it neither attacks nor mines. */
	public static boolean ownsLeftClick(Minecraft mc) {
		return mc.player != null && WebShooterItem.pair(mc.player);
	}

	/** Right click is the right line (a shooter in the main hand). */
	public static boolean ownsRightClick(Minecraft mc) {
		return mc.player != null && WebShooterItem.right(mc.player);
	}

	/** The local player's line on {@code hand}, or null (tests, poses). */
	public static WebRope rope(int hand) {
		return ROPES[hand];
	}

	public static boolean hauling() {
		return hauling;
	}

	public static int haulTicks() {
		return haulTicks;
	}

	public static Mode mode(int hand) {
		return MODE[hand];
	}

	/** How strong the fling's rush is, 0..1 (the view's widening, streaks, tests). */
	public static float rush(float partial) {
		return prevRush + (rush - prevRush) * partial;
	}

	/**
	 * Air streaks while flung: fine white dashes running out from the middle of the screen towards its edges,
	 * fainter and fewer the slower you go, so they show the speed without hiding the view.
	 */
	private static void streaks(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) return;
		float a = rush(delta.getGameTimeDeltaPartialTick(false));
		if (a < 0.03f) return;
		int w = g.guiWidth(), h = g.guiHeight();
		double cx = w / 2.0, cy = h / 2.0, big = Math.hypot(cx, cy);
		double time = clock + delta.getGameTimeDeltaPartialTick(false);
		int n = 10 + Math.round(22 * a);
		for (int i = 0; i < n; i++) {
			double h1 = frac(Math.sin(i * 12.9898) * 43758.5453), h2 = frac(Math.sin(i * 78.233) * 12543.31);
			double angle = i * 2.399963 + h1 * 0.4;
			double phase = frac(time * (0.07 + 0.05 * h2) * (0.6 + a) + h1);
			double r0 = (0.42 + 0.55 * phase) * big, len = (0.05 + 0.12 * a) * big;
			int alpha = (int) Math.round(255 * a * 0.32 * Math.sin(phase * Math.PI));
			if (alpha < 4) continue;
			int colour = alpha << 24 | 0xFFFFFF;
			double c = Math.cos(angle), s = Math.sin(angle);
			for (double r = r0; r < r0 + len; r += 2) {
				int x = (int) (cx + c * r), y = (int) (cy + s * r);
				g.fill(x, y, x + 1, y + 1, colour);
			}
		}
	}

	private static double frac(double v) {
		return v - Math.floor(v);
	}

	/** How tight the lines are pulled back, 0..1 (arms, lines, tests). */
	public static double tension() {
		return charging ? tension : 0;
	}

	public static boolean flung() {
		return flung;
	}

	public static boolean boostReady() {
		return boostReady;
	}

	static int shotAge(int hand) {
		return SHOT_AGE[hand];
	}

	/** When each line last stuck, local clock ticks (the attached state's recoil). */
	private static final long[] STUCK = {-99, -99};
	/** A line counts as just attached for this many ticks after it sticks. */
	private static final int ATTACHED_TICKS = 4;

	/**
	 * Which {@link com.sparky.lanternring.web.WebState} line {@code hand} is in now (WEB3: the table every arm animation,
	 * view change and sound hangs on; WebFeel eases between them).
	 */
	public static com.sparky.lanternring.web.WebState state(int hand) {
		if (WebGrabClient.holding(hand)) return com.sparky.lanternring.web.WebState.GRAB;
		if (WebGrabClient.sinceLetGo(hand) < 6) return com.sparky.lanternring.web.WebState.THROW;
		WebRope r = ROPES[hand];
		if (r != null) {
			if (r.state != WebRope.State.HELD) return com.sparky.lanternring.web.WebState.FIRED;
			if (MODE[hand] == Mode.SLAM) return com.sparky.lanternring.web.WebState.SLAM;
			if (MODE[hand] == Mode.ZIP) return com.sparky.lanternring.web.WebState.ZIP;
			if (charging) return com.sparky.lanternring.web.WebState.pull(tension);
			if (clock - STUCK[hand] <= ATTACHED_TICKS) return com.sparky.lanternring.web.WebState.ATTACHED;
			return com.sparky.lanternring.web.WebState.SWINGING;
		}
		// A mob being drawn in is hauled like a zip.
		if (PULL_LEFT[hand] > 0) return com.sparky.lanternring.web.WebState.ZIP;
		if (flung) return com.sparky.lanternring.web.WebState.LAUNCHED;
		return com.sparky.lanternring.web.WebState.IDLE;
	}

	/** +1 when line {@code hand} is on the player's right side, -1 on the left. */
	static int side(Player player, int hand) {
		HumanoidArm arm = hand == 0 ? player.getMainArm() : player.getMainArm().getOpposite();
		return arm == HumanoidArm.RIGHT ? 1 : -1;
	}

	/** Which line a model arm shows: 0, 1, or -1 for neither. */
	static int handOf(Player player, HumanoidArm arm) {
		return arm == player.getMainArm() ? 0 : 1;
	}

	private static Vec3 hand(Player player, int hand) {
		return WebRope.hand(player.position(), player.getYRot(), side(player, hand));
	}

	/** What line {@code hand} of {@code player} points at (its last bend), or null. */
	static Vec3 target(Player player, int hand) {
		Vec3 grabbed = WebGrabClient.target(player, hand);
		if (grabbed != null) return grabbed;
		if (player == Minecraft.getInstance().player) {
			Entity mob = PULL_LEFT[hand] > 0 && player.level() != null ? player.level().getEntity(PULLED[hand]) : null;
			if (mob != null) return mob.getBoundingBox().getCenter();
			WebRope r = ROPES[hand];
			return r == null ? null : r.state == WebRope.State.HELD ? r.pivot() : r.anchor();
		}
		Vec3[] lines = REMOTE.get(player.getId());
		return lines == null ? null : lines[hand];
	}

	private static void handle(WebLinePayload p) {
		if (p.hand() != 0 && p.hand() != 1) return;
		if (p.action() == WebLinePayload.CRATER) {
			throwChunks(p);
			return;
		}
		if (p.action() == WebLinePayload.STATE) {
			// WEB5: another player's hand changed state or turned: their wrist eases to it.
			WebFeel.remote(p.entity(), p.hand(), p.state(), (float) p.x());
			return;
		}
		Vec3[] lines = REMOTE.computeIfAbsent(p.entity(), id -> new Vec3[2]);
		if (p.action() == WebLinePayload.STICK) lines[p.hand()] = new Vec3(p.x(), p.y(), p.z());
		else if (p.action() == WebLinePayload.DROP) lines[p.hand()] = null;
		else if (p.action() == WebLinePayload.PULL && Minecraft.getInstance().level != null) {
			// Another player pulled a mob: its id and until when the line shows.
			REMOTE_PULL.put(p.entity() * 2 + p.hand(), new long[] {(long) p.x(), Minecraft.getInstance().level.getGameTime() + (long) p.y()});
		}
	}

	/**
	 * WEB5: a web slam's crater: chunks of its ground thrown out of it, as the game's block bits made big, with the
	 * speed {@link com.sparky.lanternring.web.WebCrater#chunk} gives (the cracks themselves come from the server).
	 */
	private static void throwChunks(WebLinePayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		net.minecraft.world.level.block.state.BlockState ground = net.minecraft.world.level.block.Block.stateById(p.entity());
		if (ground.isAir()) return;
		double radius = p.state() / 10.0;
		net.minecraft.util.RandomSource rand = mc.level.getRandom();
		var option = new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, ground);
		int n = com.sparky.lanternring.web.WebCrater.chunks(radius);
		for (int i = 0; i < n; i++) {
			double turn = rand.nextDouble() * Math.PI * 2, dist = Math.sqrt(rand.nextDouble()) * radius;
			Vec3 away = new Vec3(Math.cos(turn), 0, Math.sin(turn));
			Vec3 v = com.sparky.lanternring.web.WebCrater.chunk(away, 1 - dist / (radius + 0.5), radius, rand.nextDouble());
			var particle = mc.particleEngine.createParticle(option, p.x() + away.x * dist, p.y() + 0.05, p.z() + away.z * dist, 0, 0, 0);
			if (particle == null) continue;
			particle.setParticleSpeed(v.x, v.y, v.z);
			particle.scale(2.2f + rand.nextFloat() * 1.4f);
			particle.setLifetime(30 + rand.nextInt(20));
		}
	}

	/** Other players' mob pulls, by player id x 2 + hand: {mob id, game time the line goes}. */
	private static final it.unimi.dsi.fastutil.ints.Int2ObjectMap<long[]> REMOTE_PULL = new Int2ObjectOpenHashMap<>();

	/** LocalPlayer.aiStep, before the move: the clicks, the lines' flight, and Space's exit boost. */
	public static void beforeMove(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		clock++;
		boolean[] down = {
				mc.options.keyUse.isDown() && WebShooterItem.canShoot(player, 0),
				mc.options.keyAttack.isDown() && WebShooterItem.canShoot(player, 1)};
		for (int h = 0; h < 2; h++) {
			int presses = Math.max(CLICKS[h], down[h] && !WAS[h] ? 1 : 0);
			CLICKS[h] = 0;
			for (int k = 0; k < Math.min(presses, 2); k++) press(player, h);
			// A swing is held with the button, and so is a zip (WEBSWING2, J 15 Dec: "the 2nd click i should have to hold in
			// order to continue on the line because once i let go i want to be able to instantly swing somewhere else");
			// a slam goes on till it lands.
			if (!down[h] && ROPES[h] != null && MODE[h] != Mode.SLAM) drop(h);
			// A zip's perch lasts while its button is held; let go and you drop off the wall.
			if (perch > 0 && perchHand == h) {
				perchHeld = down[h];
				if (!down[h]) perch = 0;
			}
			WAS[h] = down[h];
			Vec3 at = hand(player, h);
			WebRope r = ROPES[h];
			if (r != null && r.fly(at)) {
				STUCK[h] = clock;
				if (MODE[h] == Mode.SLAM) send(h, WebLinePayload.SLAM, r.anchor(), LabSettings.get().webSlam == LabSettings.WebSlam.K2 ? 1 : 0);
				else {
					send(h, WebLinePayload.STICK, r.anchor());
					boostReady = true;
				}
				player.playSound(SoundEvents.SLIME_BLOCK_STEP, 0.4f, 1.8f);
			}
			BEFORE[h] = at;
			if (SHOT_AGE[h] < 99) SHOT_AGE[h]++;
			if (PULL_LEFT[h] > 0) PULL_LEFT[h]--;
		}
		prevRush = rush;
		double speed = player.getDeltaMovement().length();
		float want = flung ? (float) Math.max(0, Math.min(1, (speed - 0.6) / 2.4)) : 0f;
		rush += (want - rush) * (want > rush ? 0.35f : 0.12f);
		boolean jump = mc.options.keyJump.isDown();
		boolean jumpPress = jumpClicks > 0 || jump && !wasJump;
		jumpClicks = 0;
		int swingLine = latest() >= 0 && MODE[latest()] == Mode.SWING ? latest() : -1;
		if (jumpPress && swingLine >= 0 && player.onGround() && !player.getAbilities().flying) jumpSwing(player, swingLine);
		else if (jumpPress && boostReady && !player.onGround() && !player.getAbilities().flying) boost(player);
		wasJump = jump;
		if (player.onGround() && !held(0) && !held(1)) boostReady = false;
		hauling = latest() >= 0 && MODE[latest()] != Mode.SWING;
		haulTicks = hauling ? haulTicks + 1 : 0;
		meant = player.getDeltaMovement();
	}

	/**
	 * WEBSWING2, Space on the ground with a swing line out: no plain jump but a swing off the ground, boosted up high
	 * enough to clear what stands round you and on toward the anchor, gravity lighter for a moment so the arc carries.
	 */
	private static void jumpSwing(LocalPlayer player, int h) {
		WebRope r = ROPES[h];
		Vec3 feet = player.position();
		double[] near = WebRope.nearbyHeights(player.level(), feet, r.pivot());
		double height = WebRope.jumpHeight(near, r.pivot().y - feet.y);
		lastJumpHeight = height;
		// The line pays out to where you are, so it pulls from here, not from where you stood when it stuck.
		r.free = Math.max(r.free, hand(player, h).distanceTo(r.pivot()));
		player.setOnGround(false);
		player.setDeltaMovement(WebRope.jumpSwing(feet, r.pivot(), height));
		floatTicks = WebRope.JUMP_FLOAT;
		boostReady = true;
		player.playSound(SoundEvents.WOOL_PLACE, 0.7f, 1.3f);
		jumpSwings++;
	}

	/** Space mid-swing: let go of the lines and rise, more the faster you swing; one a swing. */
	private static void boost(LocalPlayer player) {
		boostReady = false;
		perch = 0;
		for (int h = 0; h < 2; h++) if (ROPES[h] != null && MODE[h] != Mode.SLAM) drop(h);
		player.setDeltaMovement(WebRope.boost(player.getDeltaMovement()));
		player.playSound(SoundEvents.WOOL_PLACE, 0.6f, 1.6f);
		boosts++;
	}

	private static boolean held(int h) {
		return ROPES[h] != null && ROPES[h].state == WebRope.State.HELD;
	}

	/** The held line shot most recently (it is the one that pulls), or -1. */
	private static int latest() {
		int best = -1;
		for (int h = 0; h < 2; h++) if (held(h) && (best < 0 || SHOT[h] > SHOT[best])) best = h;
		return best;
	}

	private static void press(LocalPlayer player, int h) {
		boolean twice = clock - PRESSED[h] <= WebRope.DOUBLE_CLICK;
		// A third quick click starts afresh (a new swing), not another double.
		PRESSED[h] = twice ? -99 : clock;
		SHOT_AGE[h] = 0;
		// WEBGRAB's hook (Pass 443): Shift + click is a glob, a click on something loose grabs it.
		if (WebGrabClient.press(player, h, twice)) return;
		if (twice) {
			LivingEntity mob = aimedMob(player);
			if (mob != null) {
				drop(h);
				PULLED[h] = mob.getId();
				PULL_LEFT[h] = com.sparky.lanternring.web.WebShooters.pullTicks(mob.distanceTo(player));
				send(h, WebLinePayload.PULL, mob.position(), mob.getId());
				player.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.6f, 1.4f);
				return;
			}
		}
		WebRope r = WebRope.shoot(player.level(), player.getEyePosition(), player.getLookAngle(), hand(player, h));
		if (r == null) {
			// WEB4 line 8: into water the line just splashes and sinks, no anchor.
			Vec3 wet = WebRope.water(player.level(), player.getEyePosition(), player.getLookAngle());
			if (wet != null) {
				player.level().playLocalSound(wet.x, wet.y, wet.z, SoundEvents.GENERIC_SPLASH, net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 1.6f, false);
				for (int i = 0; i < 8; i++) player.level().addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH,
						wet.x + (Math.random() - 0.5) * 0.6, wet.y + 0.1, wet.z + (Math.random() - 0.5) * 0.6, 0, 0.1, 0);
			} else player.playSound(SoundEvents.DISPENSER_FAIL, 0.3f, 2f);
			return;
		}
		player.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.5f, 1.9f);
		drop(h);
		boolean slam = !player.onGround() && r.face == net.minecraft.core.Direction.UP
				&& player.getEyePosition().y - r.anchor().y > WebRope.SLAM_DEPTH && player.getXRot() > WebRope.SLAM_PITCH;
		ROPES[h] = r;
		MODE[h] = slam ? Mode.SLAM : twice ? Mode.ZIP : Mode.SWING;
		lastMode = MODE[h];
		SHOT[h] = clock;
		pulling = 0;
	}

	/** The living thing under the crosshair within a line's reach, before any block, or null. */
	private static LivingEntity aimedMob(LocalPlayer player) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(WebRope.RANGE));
		var block = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) end = block.getLocation();
		LivingEntity best = null;
		double nearest = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
				e -> e != player && e.isAlive() && !(e instanceof Player))) {
			var hit = e.getBoundingBox().inflate(0.3).clip(eye, end);
			if (hit.isPresent() && hit.get().distanceToSqr(eye) < nearest) {
				nearest = hit.get().distanceToSqr(eye);
				best = e;
			}
		}
		return best;
	}

	private static void drop(int h) {
		WebRope r = ROPES[h];
		ROPES[h] = null;
		if (r != null && r.state == WebRope.State.HELD) send(h, WebLinePayload.DROP, r.anchor());
	}

	private static void send(int h, int action, Vec3 at) {
		send(h, action, at, 0);
	}

	private static void send(int h, int action, Vec3 at, int entity) {
		if (ClientPlayNetworking.canSend(WebLinePayload.TYPE)) ClientPlayNetworking.send(new WebLinePayload(entity, h, action, at.x, at.y, at.z));
	}

	/** LocalPlayer.aiStep, after the game moved the player: the line's own air, the pull, the wraps and the rope. */
	public static void afterMove(LocalPlayer player) {
		boolean web = flung || held(0) || held(1) || perch > 0 || floatTicks > 0 || hauling;
		webTicks = web ? 0 : Math.min(99, webTicks + 1);
		boolean hit = false;
		if (webTicks < 10 && safePos != null && player.position().distanceToSqr(safePos) < 100) {
			// WEBSWING2 (J, 15 Dec: "the momentum keeps going even if it hit something itll just kind of glitch me through"):
			// never end a web move inside a block: back to where you last stood clear, stopped.
			if (!player.level().noCollision(player, player.getBoundingBox().deflate(1e-3))
					&& player.level().noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(safePos).deflate(1e-3))) {
				player.setPos(safePos.x, safePos.y, safePos.z);
				player.setDeltaMovement(Vec3.ZERO);
				flung = false;
				unclipped++;
				hit = true;
			} else {
				// A wall, ceiling or floor stops the web's speed along it (the fling, the slingshot off a line, a zip):
				// what the body was stopped on is taken away, and a fling ends there.
				Vec3 movedNow = player.position().subtract(safePos);
				Vec3 kept = WebRope.stopBlocked(meant, movedNow, player.getDeltaMovement());
				boolean stopped = WebRope.blocked(meant.x, movedNow.x) || WebRope.blocked(meant.z, movedNow.z)
						|| WebRope.blocked(meant.y, movedNow.y) && meant.y > 0;
				if (stopped || player.horizontalCollision || player.verticalCollision && !player.onGround()) {
					if (flung || meant.length() > 0.6) hitsStopped++;
					flung = false;
					hit = true;
				}
				player.setDeltaMovement(kept);
			}
		}
		afterMoveInner(player, hit);
		if (player.level().noCollision(player, player.getBoundingBox().deflate(1e-3))) safePos = player.position();
	}

	private static void afterMoveInner(LocalPlayer player, boolean hit) {
		Vec3 moved = player.position().subtract(lastPos);
		lastPos = player.position();
		if (floatTicks > 0) {
			// After a jump-swing gravity is lighter for a moment, while the line is held (it lets go of the ground).
			floatTicks--;
			if (!held(0) && !held(1) || player.onGround() && floatTicks < WebRope.JUMP_FLOAT - 2) floatTicks = 0;
			else player.setDeltaMovement(player.getDeltaMovement().add(0, 0.08 * 0.98 * (1 - WebRope.JUMP_WEIGHT), 0));
		}
		if (flung) {
			// A fling flies its planned arc to the letter (a brief flying moment) till you land, hit something or shoot again;
			// the game's own air would cut it short (measured: 45 past the wall, not 82).
			if (hit || player.onGround() || player.horizontalCollision || player.isInWater() || held(0) || held(1) || player.getAbilities().flying) flung = false;
			else {
				flingSide *= WebRope.DRAG;
				flingUp = (flingUp - 0.08) * 0.98;
				player.setDeltaMovement(flingDir.scale(flingSide).add(0, flingUp, 0));
				player.resetFallDistance();
			}
		}
		if (perch > 0) {
			// A zip arrived: held on the surface while its button is (WEBSWING2), else a moment.
			if (!perchHeld) perch--;
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			return;
		}
		if (!held(0) && !held(1)) return;
		Minecraft mc = Minecraft.getInstance();
		Vec3 v = player.getDeltaMovement();
		boolean air = !player.onGround() && !player.getAbilities().flying && !player.isFallFlying() && !player.isInWater();
		if (air) {
			// The game's air keeps 0.91 a tick sideways and 0.98 up and down; on a line it is the Builder's 0.99.
			v = new Vec3(v.x * WebRope.DRAG / 0.91, v.y / 0.98 * WebRope.DRAG, v.z * WebRope.DRAG / 0.91);
		}
		int h0 = latest();
		// Holding back (S) on swing lines stretches them; letting go of S flings you over the anchor.
		boolean pullBack = mc.options.keyDown.isDown() && h0 >= 0 && MODE[h0] == Mode.SWING;
		if (charging && !pullBack) {
			charging = false;
			if (tension >= WebRope.STRETCH_MIN) {
				fling(player);
				return;
			}
		}
		if (pullBack && !charging) {
			charging = true;
			tension = 0;
		}
		// WEBSWING2 (J, 15 Dec: "if im on the ground it shouldnt start swinging me"): standing on the ground a swing line
		// neither pulls nor holds you; it pays out as you walk. Space swings you off (jumpSwing).
		boolean grounded = h0 >= 0 && MODE[h0] == Mode.SWING && player.onGround() && floatTicks == 0;
		if (h0 >= 0 && !charging && !grounded) {
			WebRope r = ROPES[h0];
			Mode m = MODE[h0];
			pulling++;
			Vec3 dir = r.pivot().subtract(hand(player, h0));
			boolean stalled = m != Mode.SWING && pulling > 4 && moved.length() < 0.05;
			boolean landed = m == Mode.SLAM && player.onGround() && pulling > 1;
			if (dir.length() < WebRope.ZIP_ARRIVE || stalled || landed) {
				if (r.points.size() > 1 && !landed) r.unbend();
				else {
					// Arrived: a swing lets go and flies on (the slingshot); a zip holds you on the surface.
					drop(h0);
					if (m == Mode.ZIP) {
						perch = WebRope.PERCH;
						perchHand = h0;
						perchHeld = true;
						v = Vec3.ZERO;
						zipsArrived++;
					}
					player.setDeltaMovement(v);
					return;
				}
			} else {
				double accel = m == Mode.SWING ? WebRope.AUTO_PULL : m == Mode.ZIP ? WebRope.ZIP_PULL : WebRope.SLAM_PULL;
				double weight = m == Mode.ZIP ? WebRope.ZIP_WEIGHT : 1;
				double top = (m == Mode.SLAM ? WebRope.SLAM_TOP : WebRope.ZIP_TOP) / 20.0;
				// The pull along the line (blocks/s² to blocks/tick²), and for a zip most of gravity taken away.
				v = v.add(dir.normalize().scale(accel / 400.0)).add(0, 0.08 * 0.98 * (1 - weight), 0);
				if (v.length() > top) v = v.scale(top / v.length());
			}
		}
		boolean reel = air && com.sparky.lanternring.client.LanternShift.down();
		for (int h = 0; h < 2; h++) {
			if (!held(h)) continue;
			WebRope r = ROPES[h];
			Vec3 at = hand(player, h);
			r.wrap(player.level(), BEFORE[h], at);
			if (charging && MODE[h] == Mode.SWING) {
				// Stretched: past its length it gives, harder the tighter it is, up to its most.
				double most = Math.min(r.free * (1 + WebRope.STRETCH), r.free + WebRope.STRETCH_MOST);
				double d = at.distanceTo(r.pivot());
				Vec3 out = r.outward(at);
				TIGHT[h] = Math.max(0, Math.min(1, (d - r.free) / Math.max(1e-3, most - r.free)));
				if (d > most) player.move(MoverType.SELF, out.scale(most - d));
				double away = v.dot(out);
				if (away > 0) v = v.subtract(out.scale(away * (d > most ? 1 : TIGHT[h])));
				continue;
			}
			TIGHT[h] = 0;
			if (h != h0 || grounded) {
				// The older line pays out while the newer one pulls (it is still drawn, and pulls again once that goes).
				r.free = Math.max(r.free, at.distanceTo(r.pivot()));
				continue;
			}
			r.takeUpSlack(at);
			if (reel) r.reel(WebRope.REEL / 20.0);
			Vec3 back = r.pull(at);
			if (back.lengthSqr() > 1e-8) {
				player.move(MoverType.SELF, back);
				at = hand(player, h);
				Vec3 out = r.outward(at);
				double away = v.dot(out);
				// The rope only pulls: the speed away from it is taken away.
				if (away > 0) v = v.subtract(out.scale(away));
			}
		}
		player.setDeltaMovement(v);
		if (charging) tension = Math.max(TIGHT[0], TIGHT[1]);
	}

	/**
	 * The fling: off the stretched lines, over their anchors and the wall they are on, clearing its top by
	 * {@link WebRope#FLING_CLEAR} and more the tighter they were; two lines go higher, aimed between them.
	 */
	private static void fling(LocalPlayer player) {
		Vec3 over = Vec3.ZERO;
		double top = -1e9;
		int n = 0;
		for (int h = 0; h < 2; h++) {
			if (!held(h) || MODE[h] != Mode.SWING) continue;
			WebRope r = ROPES[h];
			over = over.add(r.anchor());
			top = Math.max(top, WebRope.wallTop(player.level(), r.anchor(), r.face));
			n++;
		}
		if (n == 0) return;
		over = over.scale(1.0 / n);
		Vec3 feet = player.position();
		Vec3 flat = new Vec3(over.x - feet.x, 0, over.z - feet.z);
		double clear = WebRope.flingClear(top, over.y, tension, n);
		// Read before the tension is let go below (it was read after, so every fling came down at the least, 45).
		double past = WebRope.flingPast(tension, n);
		for (int h = 0; h < 2; h++) if (MODE[h] == Mode.SWING) drop(h);
		charging = false;
		tension = TIGHT[0] = TIGHT[1] = 0;
		flung = true;
		boostReady = true;
		// Off the ground at once, or its first tick would lose near half the speed sideways to the ground's friction.
		player.setOnGround(false);
		Vec3 go = WebRope.slingshot(feet, over, clear, past);
		Vec3 flatGo = new Vec3(go.x, 0, go.z);
		flingSide = flatGo.length();
		flingDir = flingSide < 1e-6 ? Vec3.ZERO : flatGo.scale(1 / flingSide);
		flingUp = go.y;
		player.setDeltaMovement(go);
		player.playSound(SoundEvents.CROSSBOW_SHOOT, 0.8f, 1.3f);
		flings++;
	}

	/** The first-person fist for line {@code hand} was drawn here (view space, hand-view scale). */
	static void fistDrawn(int hand, Vector3f view) {
		FIST_VIEW[hand] = view;
		FIST_AT[hand] = System.nanoTime();
	}

	/** Where the first-person fist was last drawn, in the world, or null. */
	static Vec3 fistWorld(Minecraft mc, int hand) {
		Vector3f at = FIST_VIEW[hand];
		if (at == null || System.nanoTime() - FIST_AT[hand] > 200_000_000L) return null;
		Camera camera = mc.gameRenderer.mainCamera();
		double k = Math.tan(Math.toRadians(camera.getFov()) / 2) / Math.tan(Math.toRadians(RingFirstPerson.HAND_FOV) / 2);
		Vector3f world = camera.rotation().transform(new Vector3f((float) (at.x * k), (float) (at.y * k), at.z));
		return camera.position().add(world.x, world.y, world.z);
	}

	/** Third person: the hand at the end of an arm raised toward {@code target}. */
	static Vec3 thirdPersonHand(Player player, int hand, Vec3 target, float partial) {
		Vec3 feet = player.getPosition(partial);
		float yaw = net.minecraft.util.Mth.lerp(partial, player.yBodyRotO, player.yBodyRot);
		double rad = Math.toRadians(yaw);
		int side = side(player, hand);
		Vec3 shoulder = feet.add(-Math.cos(rad) * com.sparky.lanternring.body.ArmMap.SHOULDER_SIDE * side,
				player.isCrouching() ? com.sparky.lanternring.body.ArmMap.SHOULDER_UP_CROUCHED : com.sparky.lanternring.body.ArmMap.SHOULDER_UP, -Math.sin(rad) * com.sparky.lanternring.body.ArmMap.SHOULDER_SIDE * side);
		Vec3 dir = target.subtract(shoulder);
		return dir.lengthSqr() < 1e-6 ? shoulder : shoulder.add(dir.normalize().scale(com.sparky.lanternring.body.ArmMap.REACH));
	}

	private static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		List<Vec3[]> paths = new ArrayList<>();
		List<Double> thin = new ArrayList<>();
		LocalPlayer self = mc.player;
		boolean firstPerson = mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == self;
		for (int h = 0; h < 2; h++) {
			WebRope r = ROPES[h];
			if (r == null) continue;
			Vec3 tip = r.state == WebRope.State.HELD ? r.pivot() : r.tip(hand(self, h));
			Vec3 start = firstPerson ? fistWorld(mc, h) : null;
			if (start == null) start = thirdPersonHand(self, h, tip, partial);
			// WEB4 line 9: the free rope from the hand to where it hangs is a real rope; wrapped bends stay taut.
			List<Vec3> path = new ArrayList<>();
			long key = WebRopes.key(WebRopes.OWN, self.getId(), h);
			if (r.state == WebRope.State.HELD) {
				// The rope's free length, moved from the body's hand point to the drawn fist: taut when the swing loads it.
				double len = Math.max(WebRope.MIN_LENGTH * 0.5, r.free + start.distanceTo(tip) - hand(self, h).distanceTo(tip));
				for (Vec3 p : WebRopes.fixed(key, start, tip, len, partial)) path.add(p);
				// WEB5: let go, this rope hangs from where it is stuck for a second.
				if (r.points.size() <= 1) WebRopes.anchored(key);
				for (int i = r.points.size() - 2; i >= 0; i--) path.add(r.points.get(i));
			} else {
				// Flying out it trails a little slack, and snaps straight once it sticks and takes the weight.
				for (Vec3 p : WebRopes.fixed(key, start, tip, start.distanceTo(tip) * 1.03, partial)) path.add(p);
			}
			paths.add(path.toArray(new Vec3[0]));
			// Pulled tight: thinner and straight.
			thin.add(charging ? 1 - 0.55 * TIGHT[h] : 1);
		}
		for (Int2ObjectMap.Entry<Vec3[]> e : REMOTE.int2ObjectEntrySet()) {
			Entity entity = mc.level.getEntity(e.getIntKey());
			if (entity == null) continue;
			if (!(entity instanceof Player p) || p == self) continue;
			for (int h = 0; h < 2; h++) {
				Vec3 a = e.getValue()[h];
				if (a == null) continue;
				long key = WebRopes.key(WebRopes.REMOTE, p.getId(), h);
				paths.add(WebRopes.reeled(key, thirdPersonHand(p, h, a, partial), a, WebRope.MIN_LENGTH, WebRope.REEL, partial));
				WebRopes.anchored(key);
			}
		}
		for (int h = 0; h < 2; h++) {
			if (PULL_LEFT[h] <= 0) continue;
			Entity mob = mc.level.getEntity(PULLED[h]);
			if (mob == null) continue;
			Vec3 tip = mob.getPosition(partial).add(0, mob.getBbHeight() * 0.6, 0);
			Vec3 start = firstPerson ? fistWorld(mc, h) : null;
			if (start == null) start = thirdPersonHand(self, h, tip, partial);
			// Yanked in faster than the line winds, it goes slack and swings.
			paths.add(WebRopes.reeled(WebRopes.key(WebRopes.PULLED, mob.getId(), h), start, tip, WebRope.MIN_LENGTH, 0.6, partial));
		}
		for (var it = REMOTE_PULL.int2ObjectEntrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			long[] v = e.getValue();
			Entity who = mc.level.getEntity(e.getIntKey() / 2), mob = mc.level.getEntity((int) v[0]);
			if (mc.level.getGameTime() > v[1] || !(who instanceof Player p) || mob == null) {
				it.remove();
				continue;
			}
			int h = e.getIntKey() % 2;
			Vec3 tip = mob.getPosition(partial).add(0, mob.getBbHeight() * 0.6, 0);
			paths.add(WebRopes.reeled(WebRopes.key(WebRopes.PULLED, mob.getId(), h), thirdPersonHand(p, h, tip, partial), tip, WebRope.MIN_LENGTH, 0.6, partial));
		}
		while (thin.size() < paths.size()) thin.add(1.0);
		WebRopes.dangling(partial, paths, thin);
		drawnLines = paths.size();
		if (paths.isEmpty()) return;
		double time = self.tickCount + partial;
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(STRAND),
				(pose, buffer) -> {
					for (int i = 0; i < paths.size(); i++) line(pose, buffer, paths.get(i), camera, time, thin.get(i));
				});
	}

	/** One web line along {@code path}: a main strand thinning from the hand, and two fine strands twisted round it. */
	static void line(PoseStack.Pose pose, VertexConsumer buffer, Vec3[] path, Vec3 camera, double time, double thin) {
		double total = 0;
		for (int i = 1; i < path.length; i++) total += path[i].distanceTo(path[i - 1]);
		if (total < 1e-3) return;
		double done = 0;
		for (int i = 1; i < path.length; i++) {
			Vec3 a = path[i - 1], b = path[i];
			double len = a.distanceTo(b);
			if (len < 1e-4) continue;
			int pieces = Math.max(1, (int) Math.ceil(len / 1.5));
			for (int k = 0; k < pieces; k++) {
				double f0 = (done + len * k / pieces) / total, f1 = (done + len * (k + 1) / pieces) / total;
				Vec3 p0 = a.lerp(b, k / (double) pieces), p1 = a.lerp(b, (k + 1) / (double) pieces);
				double r0 = (0.045 - 0.028 * f0) * thin, r1 = (0.045 - 0.028 * f1) * thin;
				tube(pose, buffer, p0, p1, r0, r1, camera, 0.97f);
				// The fine strands round it, a few twists a block, fading out along the line.
				for (int s = 0; s < 2; s++) {
					double turn0 = (done + len * k / pieces) * 2.2 + s * Math.PI, turn1 = (done + len * (k + 1) / pieces) * 2.2 + s * Math.PI;
					Vec3 o0 = offset(a, b, turn0, r0 * 1.8), o1 = offset(a, b, turn1, r1 * 1.8);
					tube(pose, buffer, p0.add(o0), p1.add(o1), r0 * 0.3, r1 * 0.3, camera, 0.9f);
				}
			}
			done += len;
		}
	}

	private static Vec3 offset(Vec3 a, Vec3 b, double angle, double r) {
		Vec3 dir = b.subtract(a).normalize();
		Vec3 side = dir.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1e-6) side = dir.cross(new Vec3(1, 0, 0));
		side = side.normalize();
		Vec3 up = side.cross(dir).normalize();
		return side.scale(Math.cos(angle) * r).add(up.scale(Math.sin(angle) * r));
	}

	private static void tube(PoseStack.Pose pose, VertexConsumer buffer, Vec3 a, Vec3 b, double ra, double rb, Vec3 camera, float white) {
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1e-10) return;
		dir = dir.normalize();
		Vec3 side = dir.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1e-6) side = dir.cross(new Vec3(1, 0, 0));
		side = side.normalize();
		Vec3 up = side.cross(dir).normalize();
		final int sides = 5;
		for (int j = 0; j < sides; j++) {
			double t0 = j * Math.PI * 2 / sides, t1 = (j + 1) * Math.PI * 2 / sides;
			Vec3 n0 = side.scale(Math.cos(t0)).add(up.scale(Math.sin(t0)));
			Vec3 n1 = side.scale(Math.cos(t1)).add(up.scale(Math.sin(t1)));
			float u0 = j / (float) sides, u1 = (j + 1) / (float) sides;
			vertex(pose, buffer, a.add(n0.scale(ra)), camera, u0, 0f, n0, white);
			vertex(pose, buffer, a.add(n1.scale(ra)), camera, u1, 0f, n1, white);
			vertex(pose, buffer, b.add(n1.scale(rb)), camera, u1, 1f, n1, white);
			vertex(pose, buffer, b.add(n0.scale(rb)), camera, u0, 1f, n0, white);
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Vec3 p, Vec3 camera, float u, float v, Vec3 n, float white) {
		buffer.addVertex(pose, (float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z))
				.setColor(white, white, white, 0.92f)
				.setUv(u, v)
				.setOverlay(NO_OVERLAY)
				.setLight(ShaderGlow.light(0.55f))
				.setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
