package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebGrabPayload;
import com.sparky.lanternring.web.WebGlob;
import com.sparky.lanternring.web.WebGrab;
import com.sparky.lanternring.web.WebRope;
import com.sparky.lanternring.web.WebSplat;
import net.minecraft.core.Direction;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The local side of web grab and web glob (Pass 443; server: WebGrab, WebGlob). One hook in
 * {@link WebShooterClient#press}: a click aimed at something loose grabs it; Shift + click fires a glob. Let go of
 * the button to throw (where you look, as hard as you swung); Shift while holding brings it down over your head into
 * the ground. The arm reaches for what it holds (one hook in {@link WebShooterClient#target}), so the overhead slam
 * is the arm following the thing up and down (a pose made in code until WEBPOSES' takes come in).
 */
public final class WebGrabClient {
	private static final Identifier STRAND = Identifier.withDefaultNamespace("textures/block/white_wool.png");
	private static final int NO_OVERLAY = 10 << 16;

	/** What the local player holds on each line (server's word), or -1; whether its let-go was sent. */
	private static final int[] GRABBED = {-1, -1};
	private static final boolean[] LET_GO_SENT = new boolean[2];
	private static boolean wasShift;
	/** Other players' grabs: player id to {main, off} entity ids. */
	private static final Int2ObjectMap<int[]> REMOTE = new Int2ObjectOpenHashMap<>();

	private static final class Glob {
		final int shooter, hand, target, part, life, flight;
		final Vec3 local;
		final Vec3 from;
		int age;

		Glob(WebGrabPayload p, Vec3 from) {
			shooter = p.player();
			hand = p.hand();
			target = p.target();
			part = p.part();
			life = p.ticks();
			local = new Vec3(p.x(), p.y(), p.z());
			this.from = from;
			flight = Math.max(1, p.ticks() - WebGlob.TICKS);
		}
	}

	private static final List<Glob> GLOBS = new ArrayList<>();
	/** The web over the local player's own view: side (-1 left, 1 right, 0 both), ticks left and its length. */
	private static int blindSide, blindLeft, blindLength;
	/** Tests: globs drawn last frame. */
	public static int drawnGlobs;
	/** Tests: strands of block splats drawn last frame (WEB5). */
	public static int drawnSplatStrands;

	private WebGrabClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WebGrabPayload.TYPE, (p, context) -> handle(p));
		ClientTickEvents.END_CLIENT_TICK.register(WebGrabClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(WebGrabClient::render);
		HudElementRegistry.addFirst(LanternRing.id("web_glob_blind"), WebGrabClient::overlay);
		ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> {
			GRABBED[0] = GRABBED[1] = -1;
			REMOTE.clear();
			GLOBS.clear();
			blindLeft = 0;
		});
	}

	/** Whether the local player holds something on line {@code hand}. */
	public static boolean holding(int hand) {
		return GRABBED[hand] >= 0;
	}

	/** Ticks since line {@code hand} let go of what it held (the throw's arm animation; 99 = long ago). */
	private static final int[] LET_GO_AGE = {99, 99};

	public static int sinceLetGo(int hand) {
		return LET_GO_AGE[hand];
	}

	/**
	 * WebShooterClient.press, before a line is shot: a glob (Shift), or a grab of the loose thing under the
	 * crosshair. Returns true when it took the press. A double-click leaves the press to the mob pull.
	 */
	static boolean press(LocalPlayer player, int h, boolean twice) {
		Minecraft mc = Minecraft.getInstance();
		if (twice) return false;
		// WEB3 (WEBGRAB's carry-over): Shift + click in the air is a new line (Shift there reels it), a glob only on the ground.
		if (com.sparky.lanternring.client.LanternShift.down() && !holding(0) && !holding(1) && globsHere(player)) {
			glob(player, h);
			return true;
		}
		Entity e = aimed(player, false);
		if (e == null) return false;
		send(WebGrabPayload.of(WebGrabPayload.GRAB, h, e.getId(), 0, 0, 0));
		LET_GO_SENT[h] = false;
		player.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.6f, 1.5f);
		return true;
	}

	/** Whether Shift + click globs here: on the ground, in water or flying (anything but falling or swinging through the air). */
	static boolean globsHere(Player player) {
		return com.sparky.lanternring.web.WebGrab.shiftGlobs(player.onGround(), player.isInWater(), player.getAbilities().flying);
	}

	private static void glob(LocalPlayer player, int h) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(WebRope.RANGE));
		HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
		Entity e = aimed(player, true);
		Vec3 hit = end;
		int id = -1;
		if (e != null) {
			hit = e.getBoundingBox().clip(eye, eye.add(look.scale(WebRope.RANGE))).orElse(e.getBoundingBox().getCenter());
			id = e.getId();
		} else if (block.getType() == HitResult.Type.MISS) {
			player.playSound(SoundEvents.DISPENSER_FAIL, 0.3f, 2f);
			return;
		}
		send(WebGrabPayload.of(WebGrabPayload.GLOB, h, id, hit.x, hit.y, hit.z));
		player.playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.7f, 1.9f);
	}

	/** The thing under the crosshair within a line's reach, before any block: something loose, or (globs) anything living. */
	private static Entity aimed(LocalPlayer player, boolean living) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(WebRope.RANGE));
		HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
		Entity best = null;
		double nearest = Double.MAX_VALUE;
		AABB sweep = player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1);
		for (Entity e : player.level().getEntities(player, sweep, e -> living ? e instanceof LivingEntity && e.isAlive() : loose(e))) {
			var hit = e.getBoundingBox().inflate(living ? 0.1 : 0.3).clip(eye, end);
			if (hit.isPresent() && hit.get().distanceToSqr(eye) < nearest) {
				nearest = hit.get().distanceToSqr(eye);
				best = e;
			}
		}
		return best;
	}

	/** The client's view of WebGrab.grabbable. */
	private static boolean loose(Entity e) {
		if (!e.isAlive() || e instanceof Player || e.isPassenger()) return false;
		if (e instanceof BlockAttachedEntity || e instanceof Display || e instanceof Marker || e instanceof Interaction) return false;
		return !(e instanceof EnderDragon || e instanceof EnderDragonPart || e instanceof WitherBoss);
	}

	private static void send(WebGrabPayload p) {
		if (ClientPlayNetworking.canSend(WebGrabPayload.TYPE)) ClientPlayNetworking.send(p);
	}

	private static void handle(WebGrabPayload p) {
		Minecraft mc = Minecraft.getInstance();
		boolean self = mc.player != null && p.player() == mc.player.getId();
		int h = p.hand() == 1 ? 1 : 0;
		switch (p.action()) {
			case WebGrabPayload.GRABBED -> {
				if (self) {
					GRABBED[h] = p.target();
					LET_GO_SENT[h] = false;
				} else REMOTE.computeIfAbsent(p.player(), id -> new int[] {-1, -1})[h] = p.target();
			}
			case WebGrabPayload.DROPPED -> {
				if (self) {
					if (GRABBED[h] == p.target()) GRABBED[h] = -1;
				} else {
					int[] r = REMOTE.get(p.player());
					if (r != null && r[h] == p.target()) r[h] = -1;
				}
			}
			case WebGrabPayload.GLOB -> {
				if (mc.level == null) return;
				Entity shooter = mc.level.getEntity(p.player());
				Vec3 from = shooter instanceof Player pl ? WebShooterClient.thirdPersonHand(pl, h, shooter.getEyePosition(), 1f) : Vec3.ZERO;
				if (shooter == mc.player) {
					Vec3 fist = WebShooterClient.fistWorld(mc, h);
					if (fist != null) from = fist;
				}
				GLOBS.add(new Glob(p, from));
			}
			case WebGrabPayload.BLIND -> {
				if (!self) return;
				blindSide = p.part();
				blindLeft = blindLength = p.ticks();
			}
			default -> {
			}
		}
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) return;
		GLOBS.removeIf(g -> ++g.age > g.life);
		if (blindLeft > 0) blindLeft--;
		for (int h = 0; h < 2; h++) if (LET_GO_AGE[h] < 99) LET_GO_AGE[h]++;
		boolean[] down = {mc.options.keyUse.isDown(), mc.options.keyAttack.isDown()};
		boolean shift = com.sparky.lanternring.client.LanternShift.down();
		for (int h = 0; h < 2; h++) {
			if (GRABBED[h] < 0) continue;
			// WEB3: the weight on the line tugs your own body (WEBGRAB's carry-over), harder the heavier it is.
			Entity held = mc.level == null ? null : mc.level.getEntity(GRABBED[h]);
			if (held != null && !player.getAbilities().flying) {
				Vec3 moved = new Vec3(held.getX() - held.xo, held.getY() - held.yo, held.getZ() - held.zo);
				Vec3 to = held.getBoundingBox().getCenter().subtract(player.getEyePosition().add(0, -0.4, 0));
				Vec3 tug = com.sparky.lanternring.web.WebGrab.tug(com.sparky.lanternring.web.WebGrab.mass(held), to, moved);
				if (tug.lengthSqr() > 1e-8) player.setDeltaMovement(player.getDeltaMovement().add(tug));
			}
			if (!WebShooterItem.canShoot(player, h) || !down[h]) {
				if (!LET_GO_SENT[h]) {
					send(WebGrabPayload.of(WebGrabPayload.LET_GO, h, GRABBED[h], 0, 0, 0));
					LET_GO_AGE[h] = 0;
				}
				LET_GO_SENT[h] = true;
			} else if (shift && !wasShift && mc.gui.screen() == null) {
				send(WebGrabPayload.of(WebGrabPayload.SLAM, h, GRABBED[h], 0, 0, 0));
				player.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 0.7f);
			}
		}
		wasShift = shift;
	}

	/** Where line {@code hand} of {@code player} reaches to: the thing it holds, or null (the arm and the line). */
	static Vec3 target(Player player, int hand) {
		Entity e = held(player, hand);
		return e == null ? null : e.getBoundingBox().getCenter();
	}

	/** What {@code player} holds on line {@code hand}, or null. */
	static Entity held(Player player, int hand) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		int id;
		if (player == mc.player) id = GRABBED[hand];
		else {
			int[] r = REMOTE.get(player.getId());
			id = r == null ? -1 : r[hand];
		}
		if (id < 0) return null;
		return mc.level.getEntity(id);
	}

	/** The glob's place in the world now: flying from the hand, or stuck to its target in the target's frame. */
	private static Vec3 globAt(Minecraft mc, Glob g, float partial) {
		Vec3 end = g.local;
		if (g.target >= 0) {
			Entity e = mc.level.getEntity(g.target);
			if (e == null) return null;
			double yaw = Math.toRadians(e instanceof Player ? e.getYRot(partial) : e instanceof LivingEntity l ? Mth.lerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot());
			Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
			end = e.getPosition(partial).add(right.scale(g.local.x)).add(0, g.local.y, 0).add(ahead.scale(g.local.z));
		}
		float t = (g.age + partial) / g.flight;
		return t >= 1 || g.from == Vec3.ZERO ? end : g.from.lerp(end, t);
	}

	private static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		LocalPlayer self = mc.player;
		boolean firstPerson = mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == self;
		List<Vec3[]> lines = new ArrayList<>();
		// Lines to what is held, the local player's and others'.
		for (Player p : mc.level.players()) {
			for (int h = 0; h < 2; h++) {
				Entity e = held(p, h);
				if (e == null) continue;
				// WEB4 line 9: drawn where it is this frame, on a real rope wound in to the hold; swung in toward
				// you faster than it winds, the rope goes slack and whips round after it.
				Vec3 tip = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0);
				Vec3 start = p == self && firstPerson ? WebShooterClient.fistWorld(mc, h) : null;
				if (start == null) start = WebShooterClient.thirdPersonHand(p, h, tip, partial);
				double hold = WebGrab.HOLD + e.getBbWidth() / 2 - 0.6;
				lines.add(WebRopes.reeled(WebRopes.key(WebRopes.GRABBED, p.getId(), h), start, tip, hold, WebGrab.REEL, partial));
			}
		}
		List<double[]> blobs = new ArrayList<>();
		List<Vec3[]> splats = new ArrayList<>();
		for (Glob g : GLOBS) {
			Vec3 at = globAt(mc, g, partial);
			if (at == null) continue;
			float t = (g.age + partial) / g.flight;
			// Small out of the hand, layering on big on contact; it fades in its last second.
			double size = t < 1 ? 0.06 + 0.06 * t : Math.min(0.42, 0.12 + 0.1 * (g.age + partial - g.flight));
			double fade = Math.min(1, (g.life - g.age) / 20.0);
			if (t >= 1 && g.part == WebGlob.BLOCK && g.target < 0) {
				// WEB5: on a block it splats flat on the face it hit, a small web laid on the block for the glob's
				// life, spreading out on contact and shrinking away in its last second; a small lump where it struck.
				Vec3 dir = g.from == Vec3.ZERO ? new Vec3(0, -1, 0) : at.subtract(g.from);
				Direction face = WebSplat.face(at, dir);
				double spread = Math.min(0.62, 0.2 + 0.09 * (g.age + partial - g.flight)) * Math.max(0.25, fade);
				splats.addAll(WebSplat.strands(at, face, spread, g.shooter * 31L + g.life));
				Vec3 lump = at.add(face.getStepX() * 0.05, face.getStepY() * 0.05, face.getStepZ() * 0.05);
				blobs.add(new double[] {lump.x, lump.y, lump.z, Math.min(0.09, size * 0.4) * Math.max(0.3, fade), 0, g.from.x, g.from.y, g.from.z});
			} else
			blobs.add(new double[] {at.x, at.y, at.z, size * Math.max(0.3, fade), t < 1 ? 0 : 1, g.from.x, g.from.y, g.from.z});
			// The held button keeps a thinning line from the hand to the glob.
			if (g.shooter == self.getId() && t >= 1 && (g.hand == 0 ? mc.options.keyUse.isDown() : mc.options.keyAttack.isDown()) && g.age < g.flight + 60) {
				Vec3 start = firstPerson ? WebShooterClient.fistWorld(mc, g.hand) : null;
				if (start == null) start = WebShooterClient.thirdPersonHand(self, g.hand, at, partial);
				lines.add(WebRopes.reeled(WebRopes.key(WebRopes.GLOB, self.getId(), g.hand), start, at, 1, 0.3, partial));
			}
		}
		drawnGlobs = blobs.size();
		drawnSplatStrands = splats.size();
		if (lines.isEmpty() && blobs.isEmpty()) return;
		double time = self.tickCount + partial;
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(STRAND), (pose, buffer) -> {
			for (Vec3[] l : lines) WebShooterClient.line(pose, buffer, l, camera, time, 1);
			for (Vec3[] s : splats) WebShooterClient.line(pose, buffer, s, camera, 0, 0.32);
			for (double[] b : blobs) blob(pose, buffer, b, camera);
		});
	}

	/** A glob: a lumpy cluster of white boxes, and once stuck a cone of strands spreading back the way it came. */
	private static void blob(PoseStack.Pose pose, VertexConsumer buffer, double[] b, Vec3 camera) {
		Vec3 c = new Vec3(b[0], b[1], b[2]);
		double r = b[3];
		box(pose, buffer, c, r, camera);
		if (b[4] < 1) return;
		double[][] lumps = {{0.6, 0.3, 0.1}, {-0.5, 0.4, -0.2}, {0.1, -0.6, 0.4}, {-0.2, -0.1, -0.7}, {0.3, 0.5, 0.6}, {-0.6, -0.4, 0.3}};
		for (double[] l : lumps) box(pose, buffer, c.add(l[0] * r, l[1] * r, l[2] * r), r * 0.6, camera);
		Vec3 back = new Vec3(b[5] - c.x, b[6] - c.y, b[7] - c.z);
		if (back.lengthSqr() < 1e-6) return;
		back = back.normalize();
		Vec3 side = back.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1e-6) side = back.cross(new Vec3(1, 0, 0));
		side = side.normalize();
		Vec3 up = side.cross(back).normalize();
		for (int i = 0; i < 6; i++) {
			double a = i * Math.PI / 3;
			Vec3 spread = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
			Vec3 tip = c.add(back.scale(r * 2.2)).add(spread.scale(r * 1.6));
			WebShooterClient.line(pose, buffer, new Vec3[] {c.add(spread.scale(r * 0.5)), tip}, camera, 0, 0.6);
		}
	}

	private static void box(PoseStack.Pose pose, VertexConsumer buffer, Vec3 c, double r, Vec3 camera) {
		double x0 = c.x - r - camera.x, x1 = c.x + r - camera.x, y0 = c.y - r - camera.y, y1 = c.y + r - camera.y, z0 = c.z - r - camera.z, z1 = c.z + r - camera.z;
		quad(pose, buffer, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0);
		quad(pose, buffer, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0);
		quad(pose, buffer, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1);
		quad(pose, buffer, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1);
		quad(pose, buffer, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0);
		quad(pose, buffer, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer buffer, double ax, double ay, double az, double bx, double by, double bz,
			double cx, double cy, double cz, double dx, double dy, double dz, float nx, float ny, float nz) {
		vertex(pose, buffer, ax, ay, az, 0, 0, nx, ny, nz);
		vertex(pose, buffer, bx, by, bz, 0, 1, nx, ny, nz);
		vertex(pose, buffer, cx, cy, cz, 1, 1, nx, ny, nz);
		vertex(pose, buffer, dx, dy, dz, 1, 0, nx, ny, nz);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, double x, double y, double z, float u, float v, float nx, float ny, float nz) {
		buffer.addVertex(pose, (float) x, (float) y, (float) z).setColor(0.97f, 0.97f, 0.97f, 0.9f).setUv(u, v).setOverlay(NO_OVERLAY)
				.setLight(ShaderGlow.light(0.55f)).setNormal(pose, nx, ny, nz);
	}

	/** A glob on your own face: that side of the screen is webbed over, thick at the edge and thinning inward. */
	private static void overlay(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (blindLeft <= 0) return;
		float fade = Math.min(1f, blindLeft / 20f) * Math.min(1f, (blindLength - blindLeft + 1) / 3f);
		int w = g.guiWidth(), hgt = g.guiHeight();
		int strips = 32;
		for (int side = -1; side <= 1; side += 2) {
			if (blindSide != 0 && blindSide != side) continue;
			double span = blindSide == 0 ? 0.62 : 0.55;
			for (int i = 0; i < strips; i++) {
				double f = i / (double) strips;
				int x0 = (int) (w * span * f), x1 = (int) (w * span * (f + 1.0 / strips)) + 1;
				float a = fade * (float) (0.92 * (1 - f * f));
				int alpha = Math.round(255 * Mth.clamp(a, 0f, 1f));
				if (side < 0) g.fill(x0, 0, x1, hgt, alpha << 24 | 0xF2F2EE);
				else g.fill(w - x1, 0, w - x0, hgt, alpha << 24 | 0xF2F2EE);
			}
			// A few strands across it.
			int cx = side < 0 ? 0 : w, cy = hgt / 3;
			for (int k = 0; k < 7; k++) {
				double ang = Math.toRadians(-60 + k * 20) * (side < 0 ? 1 : -1);
				for (int s = 0; s < 60; s++) {
					int px = cx + (int) (Math.cos(ang) * s * w * span / 60) * (side < 0 ? 1 : -1);
					int py = cy + (int) (Math.sin(ang) * s * hgt / 90);
					g.fill(px, py, px + 2, py + 1, Math.round(200 * fade) << 24 | 0xFFFFFF);
				}
			}
		}
	}
}
