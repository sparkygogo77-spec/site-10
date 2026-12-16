package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.body.CorpseState;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Rotwalker;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;

/**
 * 🩸 BODIES: a body that stays, as it is drawn. Instead of the game's tip-over and red flash it goes down the way the server
 * says it was pushed: it starts to topple, falls faster as it goes (a body falling over, not a turn at a steady speed), hits
 * the ground with a small bounce, and while a strong round has it in the air it tumbles end over end and comes to rest flat.
 * Its limbs go slack ({@link WoundedModel}); a body that bled leaves a pool that spreads under it.
 */
public final class CorpseClient {
	/** What one body is doing, by its id. */
	private static final class Fall {
		float share, shareO, speed, tumble, tumbleO;
		boolean down;
		Vec3 was;
		int seen;
	}

	/** What goes along to the drawing: axis, angle so far, its width, its tumble, its height. */
	static final RenderStateDataKey<float[]> POSE = RenderStateDataKey.create(() -> "lanternring corpse");
	private static final Map<Integer, Fall> FALLS = new HashMap<>();

	private CorpseClient() {
	}

	static void clear() {
		FALLS.clear();
	}

	/** A body the client lies down itself (a Rotwalker plays its own death). */
	public static boolean lies(Entity e) {
		return Corpses.is(e) && !(e instanceof Rotwalker);
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		FALLS.values().removeIf(f -> ++f.seen > 40);
		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity l) || !lies(l)) continue;
			CorpseState s = CorpseState.of(l);
			Fall f = FALLS.computeIfAbsent(l.getId(), k -> {
				Fall n = new Fall();
				// One that died long before it was seen is down already.
				if (l.deathTime > 30) n.share = n.shareO = 1;
				n.down = l.deathTime > 30;
				// 🤸 BODIES2: one that was already going over goes on from there, and one slammed down starts fast.
				com.sparky.lanternring.body.SwayState sway = com.sparky.lanternring.body.SwayState.of(l);
				if (!n.down && sway != null) n.share = n.shareO = Math.min(0.95f, sway.angle() / Mth.HALF_PI);
				if (!n.down) n.speed = s.kick();
				n.was = l.position();
				return n;
			});
			f.seen = 0;
			step(f, s, l);
			if (l.deathTime % 8 == 0) pool(level, l);
		}
	}

	private static void step(Fall f, CorpseState s, LivingEntity l) {
		f.shareO = f.share;
		f.tumbleO = f.tumble;
		double moved = l.position().distanceTo(f.was);
		f.was = l.position();
		if (!f.down) {
			// Toppling: slow at first, faster the further over.
			f.speed += 0.012f + 0.05f * Mth.sin(f.share * Mth.HALF_PI);
			f.share += f.speed;
			if (f.share >= 1) {
				f.share = 1;
				f.speed = -f.speed * 0.26f;
				if (Math.abs(f.speed) < 0.012f) f.down = true;
			}
		}
		if (s.spin() > 0 && !l.onGround() && moved > 0.04) f.tumble += s.spin();
		else {
			// It comes to rest flat: the nearest whole turn.
			float rest = Math.round(f.tumble / Mth.TWO_PI) * Mth.TWO_PI;
			f.tumble += (rest - f.tumble) * 0.3f;
		}
	}

	/** 🤸 BODIES2: how far over it is so far, in its own space: {toward its right, toward its back}, radians. */
	static float[] tilt(LivingEntity e) {
		CorpseState s = CorpseState.of(e);
		Fall f = FALLS.get(e.getId());
		if (s == null) return new float[2];
		float a = s.angle() * (f == null ? 1 : f.share) + (f == null ? 0 : f.tumble * Math.signum(s.angle()));
		return s.axis() == 0 ? new float[] {0, a} : new float[] {-a, 0};
	}

	/** 🤸 BODIES2: it has come to rest on the ground. */
	static boolean landed(LivingEntity e) {
		Fall f = FALLS.get(e.getId());
		return f == null || f.down && e.onGround();
	}

	/** Its pool spreads under it while it bleeds, bigger for a bigger body and the more holes it has. */
	private static void pool(ClientLevel level, LivingEntity l) {
		Creatures.Creature made = Creatures.of(l);
		Wounds w = Wounds.of(l);
		if (!made.bleeds() || w.holes.isEmpty() || l.deathTime > 2400 || !HitClient.settings.blood) return;
		Vec3 top = l.position().add(0, 0.4, 0);
		BlockHitResult b = level.clip(new ClipContext(top, top.add(0, -2.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (b.getType() != HitResult.Type.BLOCK) return;
		float most = Mth.clamp(l.getBbWidth() * 0.45f + 0.15f, 0.3f, 1.1f) * Math.min(1, 0.45f + 0.2f * w.holes.size());
		Drops.pool(level, b, Drops.ink(made), most);
	}

	/** At the end of the game's extract: no red, no tip-over; the fall goes along. */
	public static void extract(LivingEntity e, LivingEntityRenderState state, float partial) {
		FabricRenderState fs = (FabricRenderState) state;
		if (!lies(e)) {
			if (fs.getData(POSE) != null) fs.setData(POSE, null);
			return;
		}
		CorpseState s = CorpseState.of(e);
		Fall f = FALLS.get(e.getId());
		float share = f == null ? (e.deathTime > 30 ? 1 : 0) : Mth.lerp(partial, f.shareO, f.share);
		float tumble = f == null ? 0 : Mth.lerp(partial, f.tumbleO, f.tumble);
		state.deathTime = 0;
		state.hasRedOverlay = false;
		state.walkAnimationSpeed = 0;
		fs.setData(POSE, new float[] {s.axis(), s.angle() * share, e.getType().getDimensions().width(), tumble * Math.signum(s.angle()), e.getType().getDimensions().height()});
	}

	/** At the end of the game's turns: down the way it fell, tumbling about its middle while it flies. */
	public static void lie(LivingEntityRenderState state, PoseStack stack) {
		float[] p = ((FabricRenderState) state).getData(POSE);
		if (p == null) return;
		Matrix4f m = new Matrix4f();
		float a = p[1], lift = p[2] * 0.5f * Math.abs(Mth.sin(a));
		m.translate(0, lift, 0);
		if (p[0] == 0) m.rotateX(a);
		else m.rotateZ(a);
		if (Math.abs(p[3]) > 1e-3f) {
			m.translate(0, p[4] * 0.5f, 0);
			if (p[0] == 0) m.rotateX(p[3]);
			else m.rotateZ(p[3]);
			m.translate(0, -p[4] * 0.5f, 0);
		}
		stack.mulPose(m);
	}

	/** Whether this state is of a body lying dead (its limbs go slack). */
	static boolean dead(Object state) {
		return state instanceof FabricRenderState f && f.getData(POSE) != null;
	}
}
