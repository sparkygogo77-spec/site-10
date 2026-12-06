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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The local player's web-shooters (Pass 440). Right click holds the main hand's line; with a second
 * shooter in the off hand, left click holds the left line (J, 6 Dec: "left click is left hand right
 * click is right handed"). Player movement is the client's, so the swing runs here, line for line the
 * Builder's (WebRope): the rope only pulls and takes up its own slack, Shift reels it in, the air on a
 * line keeps 0.99 a tick, and the rope wraps round corners. Holding Space on a line in the air is the
 * self-slingshot: both hands haul you along it (the zip's pull) and let go as you arrive, flinging you on.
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
	/** How many lines and first-person arms were last drawn (tests). */
	public static int drawnLines, drawnArms;
	private static int haulTicks;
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
	}

	private static void reset() {
		ROPES[0] = ROPES[1] = null;
		WAS[0] = WAS[1] = false;
		hauling = false;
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

	static int shotAge(int hand) {
		return SHOT_AGE[hand];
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
		if (player == Minecraft.getInstance().player) {
			WebRope r = ROPES[hand];
			return r == null ? null : r.state == WebRope.State.HELD ? r.pivot() : r.anchor();
		}
		Vec3[] lines = REMOTE.get(player.getId());
		return lines == null ? null : lines[hand];
	}

	private static void handle(WebLinePayload p) {
		if (p.hand() != 0 && p.hand() != 1) return;
		Vec3[] lines = REMOTE.computeIfAbsent(p.entity(), id -> new Vec3[2]);
		if (p.action() == WebLinePayload.STICK) lines[p.hand()] = new Vec3(p.x(), p.y(), p.z());
		else if (p.action() == WebLinePayload.DROP) lines[p.hand()] = null;
	}

	/** LocalPlayer.aiStep, before the move: the clicks, the lines' flight, and the slingshot. */
	public static void beforeMove(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		boolean[] down = {
				mc.options.keyUse.isDown() && WebShooterItem.canShoot(player, 0),
				mc.options.keyAttack.isDown() && WebShooterItem.canShoot(player, 1)};
		for (int h = 0; h < 2; h++) {
			if (down[h] && !WAS[h]) shoot(mc, player, h);
			if (!down[h] && ROPES[h] != null) drop(h);
			WAS[h] = down[h];
			Vec3 at = hand(player, h);
			WebRope r = ROPES[h];
			if (r != null && r.fly(at)) {
				send(h, WebLinePayload.STICK, r.anchor());
				player.playSound(SoundEvents.SLIME_BLOCK_STEP, 0.4f, 1.8f);
			}
			BEFORE[h] = at;
			if (SHOT_AGE[h] < 99) SHOT_AGE[h]++;
		}
		boolean held = held(0) || held(1);
		hauling = held && !player.onGround() && mc.options.keyJump.isDown();
		haulTicks = hauling ? haulTicks + 1 : 0;
	}

	private static boolean held(int h) {
		return ROPES[h] != null && ROPES[h].state == WebRope.State.HELD;
	}

	private static void shoot(Minecraft mc, LocalPlayer player, int h) {
		WebRope r = WebRope.shoot(player.level(), player.getEyePosition(), player.getLookAngle(), hand(player, h));
		SHOT_AGE[h] = 0;
		if (r == null) {
			player.playSound(SoundEvents.DISPENSER_FAIL, 0.3f, 2f);
			return;
		}
		player.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.5f, 1.9f);
		// Shot down into a hole: a safety net, not a line.
		if (r.face == net.minecraft.core.Direction.UP && player.getEyePosition().y - r.anchor().y > 3 && player.getXRot() > 35) {
			send(h, WebLinePayload.NET, r.anchor());
			return;
		}
		ROPES[h] = r;
	}

	private static void drop(int h) {
		WebRope r = ROPES[h];
		ROPES[h] = null;
		if (r != null && r.state == WebRope.State.HELD) send(h, WebLinePayload.DROP, r.anchor());
	}

	private static void send(int h, int action, Vec3 at) {
		if (ClientPlayNetworking.canSend(WebLinePayload.TYPE)) ClientPlayNetworking.send(new WebLinePayload(0, h, action, at.x, at.y, at.z));
	}

	/** LocalPlayer.aiStep, after the game moved the player: the line's own air, the haul, the wraps and the rope's pull. */
	public static void afterMove(LocalPlayer player) {
		if (!held(0) && !held(1)) return;
		Minecraft mc = Minecraft.getInstance();
		Vec3 v = player.getDeltaMovement();
		boolean air = !player.onGround() && !player.getAbilities().flying && !player.isFallFlying() && !player.isInWater();
		if (air) {
			// The game's air keeps 0.91 a tick sideways and 0.98 up and down; on a line it is the Builder's 0.99.
			v = new Vec3(v.x * WebRope.DRAG / 0.91, v.y / 0.98 * WebRope.DRAG, v.z * WebRope.DRAG / 0.91);
		}
		if (hauling) {
			Vec3 target = Vec3.ZERO;
			int n = 0;
			for (int h = 0; h < 2; h++) if (held(h)) { target = target.add(ROPES[h].pivot()); n++; }
			target = target.scale(1.0 / n);
			Vec3 from = player.position().add(0, WebRope.HAND_UP, 0);
			Vec3 dir = target.subtract(from);
			if (dir.length() < WebRope.ZIP_ARRIVE) {
				// Arrived: let go and fly on (the slingshot).
				drop(0);
				drop(1);
				hauling = false;
				player.setDeltaMovement(v);
				return;
			}
			// The pull along the line, and most of gravity taken away (0.08 a tick, kept 0.98).
			v = v.add(dir.normalize().scale(WebRope.ZIP_PULL / 400.0)).add(0, 0.08 * 0.98 * (1 - WebRope.ZIP_WEIGHT), 0);
			double top = WebRope.ZIP_TOP / 20.0;
			if (v.length() > top) v = v.scale(top / v.length());
		}
		boolean reel = air && mc.options.keyShift.isDown();
		for (int h = 0; h < 2; h++) {
			if (!held(h)) continue;
			WebRope r = ROPES[h];
			Vec3 at = hand(player, h);
			r.wrap(player.level(), BEFORE[h], at);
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
	}

	/** The first-person fist for line {@code hand} was drawn here (view space, hand-view scale). */
	static void fistDrawn(int hand, Vector3f view) {
		FIST_VIEW[hand] = view;
		FIST_AT[hand] = System.nanoTime();
	}

	/** Where the first-person fist was last drawn, in the world, or null. */
	private static Vec3 fistWorld(Minecraft mc, int hand) {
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
		Vec3 shoulder = feet.add(-Math.cos(rad) * 0.37 * side, player.isCrouching() ? 1.235 : 1.375, -Math.sin(rad) * 0.37 * side);
		Vec3 dir = target.subtract(shoulder);
		return dir.lengthSqr() < 1e-6 ? shoulder : shoulder.add(dir.normalize().scale(0.735));
	}

	private static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		List<Vec3[]> paths = new ArrayList<>();
		LocalPlayer self = mc.player;
		boolean firstPerson = mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == self;
		for (int h = 0; h < 2; h++) {
			WebRope r = ROPES[h];
			if (r == null) continue;
			Vec3 tip = r.state == WebRope.State.HELD ? r.pivot() : r.tip(hand(self, h));
			Vec3 start = firstPerson ? fistWorld(mc, h) : null;
			if (start == null) start = thirdPersonHand(self, h, tip, partial);
			List<Vec3> path = new ArrayList<>();
			path.add(start);
			if (r.state == WebRope.State.HELD) {
				for (int i = r.points.size() - 1; i >= 0; i--) path.add(r.points.get(i));
			} else path.add(tip);
			paths.add(path.toArray(new Vec3[0]));
		}
		for (Int2ObjectMap.Entry<Vec3[]> e : REMOTE.int2ObjectEntrySet()) {
			Entity entity = mc.level.getEntity(e.getIntKey());
			if (!(entity instanceof Player p) || p == self) continue;
			for (int h = 0; h < 2; h++) {
				Vec3 a = e.getValue()[h];
				if (a != null) paths.add(new Vec3[] {thirdPersonHand(p, h, a, partial), a});
			}
		}
		drawnLines = paths.size();
		if (paths.isEmpty()) return;
		double time = self.tickCount + partial;
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(STRAND),
				(pose, buffer) -> {
					for (Vec3[] path : paths) line(pose, buffer, path, camera, time);
				});
	}

	/** One web line along {@code path}: a main strand thinning from the hand, and two fine strands twisted round it. */
	private static void line(PoseStack.Pose pose, VertexConsumer buffer, Vec3[] path, Vec3 camera, double time) {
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
				double r0 = 0.045 - 0.028 * f0, r1 = 0.045 - 0.028 * f1;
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
