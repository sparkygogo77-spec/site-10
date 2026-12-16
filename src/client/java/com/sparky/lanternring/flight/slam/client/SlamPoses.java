package com.sparky.lanternring.flight.slam.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.body.CorpseState;
import com.sparky.lanternring.flight.slam.SlamNet;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM's moves, drawn the same on every client from the synced state ({@link SlamNet}). The flyer: both arms snap out to
 * catch (grab), hold the body out in front along the look (hold), brace down and forward against the ground (drag), drive
 * through on impact (slam), push straight down into the dive (burrow), and come back in as it lets go (drop). The body: held
 * out head first, struggling while alive and hanging limp once dead; face down and low as it is dragged; lying still in its
 * crater or on the wall, twitching less as it comes round (pinned); sunk upright in the ground (buried).
 */
public final class SlamPoses {
	private SlamPoses() {
	}

	private static final float HALF_PI = Mth.HALF_PI;

	/* ---------------- the flyer ---------------- */

	/** Ticks each move takes to come in, and how long the after-moves play once the body is let go. */
	private static final float IN = 3, AFTER = 10;

	/** Third person: the arms (and a lean of the head) for the move this player is making. */
	public static void pose(PlayerModel model, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Entity e = mc.level.getEntity(state.id);
		if (e == null) return;
		SlamNet.Holder h = SlamNet.holder(e);
		if (h == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float age = mc.level.getGameTime() - h.since() + partial;
		boolean holding = h.body() >= 0;
		float w;
		if (holding) w = Mth.clamp(age / IN, 0, 1);
		else {
			if (age > AFTER) return;
			w = 1 - Mth.clamp((age - AFTER * 0.5f) / (AFTER * 0.5f), 0, 1);
		}
		float look = state.xRot * Mth.DEG_TO_RAD;
		float speed = h.speed() / 100f;
		// Where the arms point (x about the shoulder, down is +), how far in toward each other, and a shake.
		float x, in = 0.32f, shake = 0;
		switch (h.move()) {
			case SlamNet.GRAB -> {
				// Thrown out wide and closing on it.
				float c = Mth.clamp(age / 4f, 0, 1);
				x = -HALF_PI + look - 0.15f;
				in = Mth.lerp(c, -0.5f, 0.35f);
			}
			case SlamNet.HOLD -> {
				x = -HALF_PI + look * 0.8f + 0.1f;
				shake = 0.05f + 0.04f * Math.min(1.5f, speed);
			}
			case SlamNet.DRAG -> {
				// Braced down and forward against the drag, elbows locked.
				x = -HALF_PI + 0.55f + look * 0.4f;
				in = 0.22f;
				shake = 0.09f + 0.06f * Math.min(1.5f, speed);
			}
			case SlamNet.SLAM -> {
				// The drive into it: arms punched straight out, then a recoil.
				float t = Mth.clamp(age / 3f, 0, 1);
				x = -HALF_PI + look - 0.25f * Mth.sin(t * Mth.PI);
				in = 0.12f;
			}
			case SlamNet.BURROW -> {
				// Pushed straight down after it.
				x = -0.25f;
				in = 0.18f;
			}
			default -> {
				x = -HALF_PI + 0.9f;
				in = 0.1f;
			}
		}
		float t = state.ageInTicks;
		arm(model.rightArm, w, x + shake * Mth.sin(t * 2.1f), -in, 0.06f);
		arm(model.leftArm, w, x + shake * Mth.sin(t * 2.1f + 1.3f), in, -0.06f);
	}

	private static void arm(ModelPart arm, float w, float x, float y, float z) {
		arm.xRot = Mth.lerp(w, arm.xRot, x);
		arm.yRot = Mth.lerp(w, arm.yRot, y);
		arm.zRot = Mth.lerp(w, arm.zRot, z);
	}

	/* ---------------- the body ---------------- */

	/** What the body is doing this frame, copied off the entity as it is drawn. */
	record Body(int pose, float age, boolean alive, boolean corpse, float height, float width, float left, int tier) {
	}

	static final RenderStateDataKey<Body> BODY = RenderStateDataKey.create(() -> "lanternring flyslam body");

	/**
	 * At the end of the game's extract: what the body is doing, and, while it is held, where: in front of the holder as this
	 * client sees him this frame (so it never lags behind his hands), dropped to where the server has it when that is lower
	 * in the ground.
	 */
	public static void extract(LivingEntity e, LivingEntityRenderState state, float partial) {
		FabricRenderState fs = (FabricRenderState) state;
		SlamNet.Held held = SlamNet.held(e);
		if (held == null) {
			if (fs.getData(BODY) != null) fs.setData(BODY, null);
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		float age = now - held.since() + partial;
		float left = held.until() <= 0 ? 1 : Mth.clamp((held.until() - now - partial) / Math.max(1f, held.until() - held.since()), 0, 1);
		fs.setData(BODY, new Body(held.pose(), age, e.isAlive(), CorpseState.of(e) != null, e.getBbHeight(), e.getBbWidth(), left, held.tier()));
		if (held.by() >= 0 && mc.level != null && mc.level.getEntity(held.by()) instanceof LivingEntity by && e != mc.player) {
			double len = Math.max(e.getBbWidth(), e.getBbHeight() * 0.85);
			Vec3 c = by.getEyePosition(partial).add(by.getViewVector(partial).scale(1.0 + len * 0.5)).add(0, -0.45, 0);
			double serverY = Mth.lerp(partial, e.yo, e.getY()) + e.getBbHeight() / 2;
			if (held.pose() == SlamNet.DRAGGED) c = new Vec3(c.x, Math.max(c.y, serverY), c.z);
			state.x = c.x;
			state.y = c.y - e.getBbHeight() / 2;
			state.z = c.z;
			// Head first the way the holder faces, its own head straight on its body.
			state.bodyRot = by.getViewYRot(partial);
			state.yRot = 0;
			state.xRot = 0;
		}
	}

	/** First in the game's turns (before a body lies down its own way): the held, dragged, pinned or buried body. */
	public static void lie(LivingEntityRenderState state, PoseStack stack) {
		Body b = state instanceof FabricRenderState f ? f.getData(BODY) : null;
		if (b == null) return;
		float mid = b.height() / 2;
		if (b.corpse()) {
			// A dead body lies its own way (BODIES): raise it to where the hands have it.
			if (b.pose() != SlamNet.BURIED) stack.translate(0, mid - Math.min(b.height(), b.width()) * 0.375f, 0);
			return;
		}
		float t = b.age();
		switch (b.pose()) {
			case SlamNet.HELD, SlamNet.DRAGGED -> {
				boolean drag = b.pose() == SlamNet.DRAGGED;
				// Head first along the way you fly, face down; alive it fights: kicks, twists and bucks.
				float pitch = drag ? -94f : -78f;
				float fight = b.alive() ? 1 : 0.25f;
				float buck = 9f * fight * Mth.sin(t * 1.7f) + (drag ? 4f * Mth.sin(t * 3.1f) : 0);
				float twist = 14f * fight * Mth.sin(t * 1.15f + 0.6f);
				stack.translate(0, mid, 0);
				stack.rotateDegrees(Axis.XP, pitch + buck);
				stack.rotateDegrees(Axis.YP, twist);
				stack.translate(0, -mid, 0);
			}
			case SlamNet.PINNED -> {
				// Flat where it was left; it twitches, less as it comes round, and harder after a worse slam.
				float twitch = b.alive() ? (2f + 2f * Math.max(0, b.tier())) * b.left() * (Mth.sin(t * 2.9f) * Mth.sin(t * 0.7f)) : 0;
				stack.translate(0, mid, 0);
				stack.rotateDegrees(Axis.XP, -90f + twitch);
				stack.rotateDegrees(Axis.ZP, twitch * 0.6f);
				stack.translate(0, -mid, 0);
			}
			case SlamNet.BURIED -> {
				// Upright in the hole, straining to get out.
				float strain = b.alive() ? 3f * b.left() * Mth.sin(t * 2.3f) : 0;
				stack.rotateDegrees(Axis.ZP, strain);
				stack.rotateDegrees(Axis.XP, strain * 0.5f);
			}
			default -> {
			}
		}
	}
}
