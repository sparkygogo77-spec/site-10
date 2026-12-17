package com.sparky.lanternring.client.mob;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.carriage.CubeRig;
import com.sparky.lanternring.mob.Beast;
import com.sparky.lanternring.mob.BeastKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * MODPOLISH: draws any of J's creatures (lanternring/beasts.json) from the model he rated highest: pixel-textured boxes
 * (CubeRig, packed by tools/glb_to_cuberig.py) or the packed vertex-colour model (LmobModel, tools/glb_to_lmob.py), with
 * the clip of each state eased into the next. Bullets find its parts and their holes stay on them (Carved).
 */
public class BeastRenderer extends EntityRenderer<Beast, BeastRenderer.State> implements com.sparky.lanternring.client.wound.Carved {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");
	private static final Map<String, LmobModel> LMOB = new HashMap<>();
	private final BeastKind kind;

	public static class State extends LivingEntityRenderState {
		int look, slot = -1, fromSlot = -1;
		float time, fromTime, blend;
		com.sparky.lanternring.client.wound.BodyHoles.Hurt hurt;
		/** SEAPOLISH: the kraken's catch, blocks from its feet (null: it holds nothing), and how wide the catch is. */
		org.joml.@Nullable Vector3f held;
		float heldGirth;
	}

	public BeastRenderer(EntityRendererProvider.Context context, BeastKind kind) {
		super(context);
		this.kind = kind;
		shadowRadius = Math.min(6f, kind.width * 0.5f);
	}

	private static LmobModel lmob(String file) {
		return LMOB.computeIfAbsent(file, f -> {
			LmobModel m = LmobModel.load("/assets/lanternring/lmob/" + f + ".lmob");
			m.style(1 / 2.4f, 1f, 1f, 1f);
			return m;
		});
	}

	/** The clip a state plays in one look: the row's clip, or the same move under this look's own prefix (spino_walk, carno_walk). */
	static @Nullable String clipName(BeastKind kind, String look, int slot, java.util.function.Predicate<String> has) {
		if (slot < 0) return null;
		String c = kind.clip(Beast.SLOTS[slot]);
		if (c == null) c = kind.clip("idle");
		if (c == null) return null;
		if (has.test(c)) return c;
		int bar = c.indexOf('_');
		String move = bar < 0 ? c : c.substring(bar + 1);
		String file = look.substring(look.indexOf(':') + 1);
		for (String part : file.split("_")) if (has.test(part + "_" + move)) return part + "_" + move;
		return c;
	}

	private static boolean loops(int slot) {
		return slot == Beast.S_IDLE || slot == Beast.S_WALK || slot == Beast.S_RUN || slot == Beast.S_SWIM || slot == Beast.S_EAT;
	}

	private String look(State s) {
		return kind.looks.get(Mth.clamp(s.look, 0, kind.looks.size() - 1));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Beast b, State s, float partial) {
		super.extractRenderState(b, s, partial);
		s.bodyRot = Mth.rotLerp(partial, b.yBodyRotO, b.yBodyRot);
		s.hurt = com.sparky.lanternring.client.wound.BodyHoles.of(b, partial);
		s.look = b.look();
		s.slot = b.slot;
		s.fromSlot = b.fromSlot;
		s.time = Mth.lerp(partial, b.prevClipTime, b.clipTime);
		s.fromTime = b.fromTime;
		s.blend = b.fade > 0 ? 1f - b.fade / 0.25f : 1f;
		s.held = null;
		if (b instanceof com.sparky.lanternring.mob.Kraken k && k.held() != null) {
			var h = k.held();
			var at = h.getPosition(partial).subtract(b.getPosition(partial)).add(0, h.getBbHeight() * 0.5, 0);
			s.held = new org.joml.Vector3f((float) at.x, (float) at.y, (float) at.z);
			s.heldGirth = h.getBbWidth();
		}
	}

	@Override
	protected AABB getBoundingBoxForCulling(Beast b, float partialTicks) {
		return b.getBoundingBox().inflate(Math.max(4, kind.width * 2.5), Math.max(2, kind.height * 0.3), Math.max(4, kind.width * 2.5));
	}

	private float[][] cubePose(CubeRig rig, State s) {
		String a = clipName(kind, look(s), s.slot, rig::has), b = clipName(kind, look(s), s.fromSlot, rig::has);
		float ta = s.time, tb = s.fromTime;
		// A clip that does not loop holds its last frame (death lies still); a looping one wraps in CubeRig.
		if (a != null && !loops(s.slot)) ta = Math.min(ta, rig.length(a) - 0.001f);
		else if (a != null && !rig.loops(a)) ta = ta % Math.max(0.05f, rig.length(a));
		if (b != null && !loops(s.fromSlot)) tb = Math.min(tb, rig.length(b) - 0.001f);
		return rig.pose(a, ta, b, tb, b == null ? 0 : 1f - s.blend);
	}

	@Override
	public List<Placed> placed(net.minecraft.client.renderer.entity.state.EntityRenderState state) {
		State s = (State) state;
		String look = look(s);
		if (look.startsWith("cube:")) {
			CubeRig rig = CubeRig.get(look.substring(5));
			return rig.placed(cubePose(rig, s));
		}
		LmobModel m = lmob(look.substring(5));
		lmobPose(m, s);
		return m.placed();
	}

	/** How far up the clip(s) now playing must be raised for their lowest point to sit on its feet (SEAPOLISH). */
	private float lift(LmobModel m, State s) {
		String a = clipName(kind, look(s), s.slot, n -> m.clipIndex(n) >= 0), b = clipName(kind, look(s), s.fromSlot, n -> m.clipIndex(n) >= 0);
		LmobModel.Clip ca = a == null || m.clipIndex(a) < 0 ? null : m.clips[m.clipIndex(a)];
		LmobModel.Clip cb = b == null || m.clipIndex(b) < 0 ? null : m.clips[m.clipIndex(b)];
		float la = m.lowest(ca), lb = cb == null ? la : m.lowest(cb);
		float low = cb == null ? la : la * s.blend + lb * (1 - s.blend);
		return Mth.clamp(-low, -kind.height, kind.height);
	}

	private void lmobPose(LmobModel m, State s) {
		String a = clipName(kind, look(s), s.slot, n -> m.clipIndex(n) >= 0), b = clipName(kind, look(s), s.fromSlot, n -> m.clipIndex(n) >= 0);
		LmobModel.Clip ca = a == null || m.clipIndex(a) < 0 ? null : m.clips[m.clipIndex(a)];
		LmobModel.Clip cb = b == null || m.clipIndex(b) < 0 ? null : m.clips[m.clipIndex(b)];
		if (ca != null) ca.loop = loops(s.slot);
		if (cb != null) cb.loop = loops(s.fromSlot);
		m.bend(null);
		m.pose(ca, s.time, cb, s.fromTime, cb == null ? 0 : 1f - s.blend);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		String look = look(s);
		int light = s.lightCoords;
		pose.pushPose();
		if (look.startsWith("cube:")) {
			CubeRig rig = CubeRig.get(look.substring(5));
			pose.rotateDegrees(Axis.YP, 180 - s.bodyRot);
			if (kind.scale != 1f) pose.scale(kind.scale, kind.scale, kind.scale);
			float[][] p = cubePose(rig, s);
			rig.render(pose, collector, p, light, CubeRig.overlay(s.hasRedOverlay));
			if (s.hurt != null) com.sparky.lanternring.client.wound.BodyHoles.submit(pose, collector, rig.placed(p), s.hurt, light);
		} else {
			LmobModel model = lmob(look.substring(5));
			RenderType type = RenderTypes.entityCutout(WHITE);
			int lit = (Math.max((light >> 4) & 15, 5) << 4) | (light & ~(15 << 4));
			if (s.held != null) {
				// SEAPOLISH: the arm from under its body to its catch (world axes, from its feet)
				float yaw = s.bodyRot * Mth.DEG_TO_RAD;
				org.joml.Vector3f root = new org.joml.Vector3f(-Mth.sin(yaw) * kind.width * 0.3f, kind.height * 0.3f, Mth.cos(yaw) * kind.width * 0.3f);
				org.joml.Vector3f to = s.held;
				float girth = s.heldGirth, time = s.ageInTicks / 20f, thick = Math.max(0.5f, kind.width * 0.07f);
				int colour = model.meanColour();
				collector.submitCustomGeometry(pose, type, (p, vc) -> KrakenArm.draw(p, vc, root, to, girth, time, colour, lit, thick));
			}
			pose.rotateDegrees(Axis.YP, -s.bodyRot);
			if (kind.scale != 1f) pose.scale(kind.scale, kind.scale, kind.scale);
			if (kind.home == BeastKind.Home.WATER) {
				// SEAPOLISH: tilt with the swim about its middle (the megalodon's breach), and lift the model by the
				// lowest its clip reaches, so arms or fins that dip under its feet rest on the seabed, never through it
				if (kind.swimPitch && s.xRot != 0) {
					pose.translate(0, kind.height * 0.5f / kind.scale, 0);
					pose.rotateDegrees(Axis.XP, Mth.clamp(s.xRot, -70f, 70f));
					pose.translate(0, -kind.height * 0.5f / kind.scale, 0);
				}
				pose.translate(0, lift(model, s), 0);
			}
			int level = LmobModel.level(Math.sqrt(s.distanceToCameraSq) / Math.max(1, kind.height / 4), Math.max(1f, Math.abs(camera.projectionMatrix.m11()) / 1.428f));
			State at = s;
			float red = s.hasRedOverlay ? 0.75f : 1.05f;
			collector.submitCustomGeometry(pose, type, (p, vc) -> {
				lmobPose(model, at);
				model.draw(p, vc, lit, red, level);
			});
			if (s.hurt != null) {
				pose.pushPose();
				pose.rotateDegrees(Axis.YP, 180);
				com.sparky.lanternring.client.wound.BodyHoles.submit(pose, collector, placed(s), s.hurt, light);
				pose.popPose();
			}
		}
		pose.popPose();
		super.submit(s, pose, collector, camera);
	}
}
