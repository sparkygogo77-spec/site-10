package com.sparky.lanternring.web;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.net.WebGrabPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Web globs (Pass 443, J, 28 Nov: "the shot starts small out of the hand and layers on big on contact; it becomes a
 * web cone that sticks to a target as a big glob and blurs its view on that side; it can stick down parts of a mob's
 * body: a skeleton's arrow hand stuck to its bow so it can't shoot, and a zombie's mouth webbed shut if your aim is
 * good"). Shift + click with a web-shooter fires one. Where it lands on the body decides what it does:
 * <ul>
 * <li>head: a zombie's mouth is webbed shut (it can't bite); anything else loses sight on that side (both sides when
 * hit square in the face); a player gets a web over that side of the screen;</li>
 * <li>a skeleton's bow arm: stuck to the bow, it can't shoot;</li>
 * <li>legs: slowed hard; the body: slowed a little.</li>
 * </ul>
 * The mixins ask {@link #mouth}, {@link #bowArm} and {@link #blindTo}.
 */
public final class WebGlob {
	/** How long a glob holds, ticks; how fast it flies, blocks/tick. */
	public static final int TICKS = 200;
	public static final double SPEED = 3.0;
	/** Body parts, as sent to clients. */
	public static final int HEAD = 0, MOUTH = 1, BOW_ARM = 2, LEGS = 3, BODY = 4, BLOCK = 5;
	/** Height shares of the box: the head from HEAD_AT up, the arms from ARM_AT; a hit this far off the middle is on a side. */
	public static final double HEAD_AT = 0.76, ARM_AT = 0.45, SIDE_SHARE = 0.2;
	private static final Identifier SLOW = LanternRing.id("web_glob_slow");

	/** What is webbed on an entity: game ticks each lasts until (0 = not). */
	private static final class Webbed {
		long mouth, bowArm, blindLeft, blindRight, slow;
		double slowBy;
	}

	private record Pending(ServerPlayer by, Entity target, int part, int side, long at) {
	}

	private static final Map<UUID, Webbed> WEBBED = new HashMap<>();
	private static final List<Pending> PENDING = new ArrayList<>();
	private static long now;
	/** Tests: shots a webbed bow arm stopped, bites a webbed mouth stopped, globs fired. */
	public static int shotsStopped, bitesStopped, fired;

	private WebGlob() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WebGlob::tick);
	}

	/** The body part a glob hitting {@code e} at {@code hit} webs, and the side (-1 its left, 1 its right, 0 the middle). */
	public static int[] classify(LivingEntity e, Vec3 hit) {
		AABB b = e.getBoundingBox();
		double up = (hit.y - b.minY) / Math.max(0.1, b.getYsize());
		double yaw = Math.toRadians(e instanceof Player ? e.getYRot() : e.yBodyRot);
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		double lateral = hit.subtract(b.getCenter()).dot(right);
		double edge = SIDE_SHARE * e.getBbWidth();
		int side = lateral > edge ? 1 : lateral < -edge ? -1 : 0;
		if (up >= HEAD_AT) return new int[] {e instanceof Zombie ? MOUTH : HEAD, side};
		if (up >= ARM_AT && side != 0 && e instanceof AbstractSkeleton sk) {
			int bowSide = sk.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
			if (side == bowSide) return new int[] {BOW_ARM, side};
		}
		if (up < ARM_AT) return new int[] {LEGS, side};
		return new int[] {BODY, side};
	}

	/** {@code player} fired a glob from line {@code hand} at entity {@code targetId} (or a block when -1), hitting {@code hit}. */
	public static void fire(ServerPlayer player, int hand, int targetId, Vec3 hit) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		double dist = hit.distanceTo(eye);
		if (dist > WebRope.RANGE + 8) return;
		int flight = (int) Math.max(1, Math.ceil(dist / SPEED));
		Entity target = targetId >= 0 ? level.getEntity(targetId) : null;
		int part = BLOCK, side = 0;
		double lx = hit.x, ly = hit.y, lz = hit.z;
		int sendId = -1;
		if (target instanceof LivingEntity l && l != player && l.isAlive() && l.getBoundingBox().inflate(0.6).contains(hit)) {
			int[] ps = classify(l, hit);
			part = ps[0];
			side = ps[1];
			// In the target's own frame (x right, y up from its feet, z ahead), so the glob turns with it.
			double yaw = Math.toRadians(l instanceof Player ? l.getYRot() : l.yBodyRot);
			Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
			Vec3 rel = hit.subtract(l.position());
			lx = rel.dot(right);
			ly = rel.y;
			lz = rel.dot(ahead);
			sendId = l.getId();
			PENDING.add(new Pending(player, l, part, side, now + flight));
		}
		fired++;
		level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.7f, 1.7f);
		WebGrabPayload fx = new WebGrabPayload(WebGrabPayload.GLOB, player.getId(), hand, sendId, part, TICKS + flight, lx, ly, lz);
		for (ServerPlayer viewer : PlayerLookup.around(level, hit, 96)) {
			if (ServerPlayNetworking.canSend(viewer, WebGrabPayload.TYPE)) ServerPlayNetworking.send(viewer, fx);
		}
		WhatsNew.done(player, "web_glob");
	}

	/** Webs {@code part} of {@code e} on {@code side} for {@code ticks} (also used by tests). */
	public static void apply(LivingEntity e, int part, int side, int ticks) {
		Webbed w = WEBBED.computeIfAbsent(e.getUUID(), u -> new Webbed());
		long until = now + ticks;
		switch (part) {
			case MOUTH -> w.mouth = until;
			case BOW_ARM -> w.bowArm = until;
			case HEAD -> {
				if (side <= 0) w.blindLeft = until;
				if (side >= 0) w.blindRight = until;
				if (e instanceof ServerPlayer sp && ServerPlayNetworking.canSend(sp, WebGrabPayload.TYPE)) {
					ServerPlayNetworking.send(sp, new WebGrabPayload(WebGrabPayload.BLIND, sp.getId(), 0, sp.getId(), side, ticks, 0, 0, 0));
				}
			}
			case LEGS, BODY -> {
				w.slow = until;
				w.slowBy = Math.max(part == LEGS ? 0.6 : 0.3, w.slow > now ? w.slowBy : 0);
				AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, -w.slowBy, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			default -> {
			}
		}
		e.level().playSound(null, e.getX(), e.getEyeY(), e.getZ(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.8f, 1.3f);
	}

	/** WEB6: whether any part of {@code e} is webbed now (mouth, bow arm, an eye, legs or body; the live tests). */
	public static boolean webbed(Entity e) {
		Webbed w = WEBBED.get(e.getUUID());
		return w != null && Math.max(Math.max(w.mouth, w.bowArm), Math.max(Math.max(w.blindLeft, w.blindRight), w.slow)) > now;
	}

	/** Whether a webbed mouth stops {@code e} biting. */
	public static boolean mouth(Entity e) {
		if (WEBBED.isEmpty()) return false;
		Webbed w = WEBBED.get(e.getUUID());
		return w != null && w.mouth > now;
	}

	/** Whether {@code e}'s bow arm is stuck to its bow. */
	public static boolean bowArm(Entity e) {
		if (WEBBED.isEmpty()) return false;
		Webbed w = WEBBED.get(e.getUUID());
		return w != null && w.bowArm > now;
	}

	/** Whether {@code e} can't see {@code target} because the glob covers the eye on that side. */
	public static boolean blindTo(Entity e, Entity target) {
		if (WEBBED.isEmpty()) return false;
		Webbed w = WEBBED.get(e.getUUID());
		if (w == null) return false;
		boolean left = w.blindLeft > now, right = w.blindRight > now;
		if (!left && !right) return false;
		if (left && right) return true;
		double yaw = Math.toRadians(e instanceof LivingEntity l ? l.yHeadRot : e.getYRot());
		Vec3 r = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		double side = target.position().subtract(e.position()).dot(r);
		return right ? side >= 0 : side <= 0;
	}

	private static void tick(MinecraftServer server) {
		now++;
		for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
			Pending p = it.next();
			if (p.at > now) continue;
			it.remove();
			if (p.target instanceof LivingEntity l && l.isAlive() && !l.isRemoved()) apply(l, p.part, p.side, TICKS);
		}
		if (WEBBED.isEmpty()) return;
		for (Iterator<Map.Entry<UUID, Webbed>> it = WEBBED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Webbed> en = it.next();
			Webbed w = en.getValue();
			if (w.slow != 0 && w.slow <= now) {
				w.slow = 0;
				w.slowBy = 0;
				for (ServerLevel level : server.getAllLevels()) {
					if (level.getEntity(en.getKey()) instanceof LivingEntity l) {
						AttributeInstance speed = l.getAttribute(Attributes.MOVEMENT_SPEED);
						if (speed != null) speed.removeModifier(SLOW);
					}
				}
			}
			if (Math.max(Math.max(w.mouth, w.bowArm), Math.max(Math.max(w.blindLeft, w.blindRight), w.slow)) <= now) it.remove();
		}
	}
}
