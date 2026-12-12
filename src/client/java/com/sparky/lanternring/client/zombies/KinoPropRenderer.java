package com.sparky.lanternring.client.zombies;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.kino.KinoGame;
import com.sparky.lanternring.zombies.kino.KinoProp;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * 🧟 ZOMBIEFINISH: draws the theatre's things ({@link KinoProp}): the mystery box that floats J's guns up one after another
 * and holds out the one it stopped on (or the stitched doll, and then it flies away), the wall guns on their boards, the five
 * machines, the forge and the turrets. Models by {@code tools/kino/kino_props.py}; the guns are J's own.
 */
public class KinoPropRenderer extends EntityRenderer<KinoProp, KinoPropRenderer.State> {
	private static final Identifier BEAM = LanternRing.id("textures/ktm/kino_beam.png");
	private static final int FULL = 0xF000F0, WHITE = 0xFFFFFFFF;
	/** The last gun that comes up in a spin: the one it gives. */
	private static final int LAST;

	static {
		int n = 0;
		while (KinoGame.flip(n + 1) < KinoGame.ROLL_TICKS) n++;
		LAST = n;
	}

	public static class State extends EntityRenderState {
		int kind, state, from, seed;
		String what = "";
		boolean lit;
		float yaw, turn, t, age;
	}

	public KinoPropRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(KinoProp e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.kind = e.kind();
		s.what = e.what();
		s.lit = e.lit();
		s.yaw = e.getYRot();
		s.turn = e.turnAt(partial);
		s.age = e.level().getGameTime() % 72000 + partial;
		s.seed = e.getId();
		// Between the new state's arrival and the entity's own tick it has just begun.
		boolean fresh = e.seenState != e.state();
		s.state = e.state();
		s.from = fresh ? e.seenState : e.fromState;
		s.t = fresh ? 0 : e.tickCount - e.stateAt + partial;
	}

	@Override
	protected AABB getBoundingBoxForCulling(KinoProp e, float partial) {
		return e.getBoundingBox().inflate(1.8, 0, 1.8).expandTowards(0, 8, 0);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		pose.pushPose();
		if (s.kind != KinoProp.TURRET) pose.rotateDegrees(Axis.YP, -s.yaw);
		switch (s.kind) {
			case KinoProp.BOX -> box(s, pose, out);
			case KinoProp.GUN -> wallGun(s, pose, out);
			case KinoProp.PERK -> machine("kino_perk_" + s.what, s, pose, out);
			case KinoProp.UPGRADE -> machine("kino_forge", s, pose, out);
			case KinoProp.TURRET -> turret(s, pose, out);
			default -> {
			}
		}
		pose.popPose();
		super.submit(s, pose, out, camera);
	}

	private static void machine(String id, State s, PoseStack pose, SubmitNodeCollector out) {
		TexModel.get(id).submit(pose, out, s.lit ? TexModel.Play.of("on", s.age / 20f, true) : null, glowing(s.lightCoords, s.lit ? 12 : 4), OverlayTexture.NO_OVERLAY, WHITE, s.lit);
	}

	private static void turret(State s, PoseStack pose, SubmitNodeCollector out) {
		TexModel.get("kino_turret").submit(pose, out, null, s.lightCoords, OverlayTexture.NO_OVERLAY, WHITE, s.lit);
		pose.translate(0, 11 / 16f, 0);
		pose.rotateDegrees(Axis.YP, -s.turn);
		TexModel.get("kino_turret_gun").submit(pose, out, s.state == KinoProp.FIRING ? TexModel.Play.of("fire", s.age / 20f, true) : null, s.lightCoords, OverlayTexture.NO_OVERLAY, WHITE, s.lit);
	}

	private static void wallGun(State s, PoseStack pose, SubmitNodeCollector out) {
		pose.translate(0, 0.5f, -0.495f);
		TexModel.get("kino_rack").submit(pose, out, null, glowing(s.lightCoords, 9), OverlayTexture.NO_OVERLAY, WHITE, true);
		GunSpec g = Guns.byId(s.what);
		if (g == null) return;
		pose.translate(0, 0, 0.17f);
		gun(TexModel.get(g.model), pose, out, glowing(s.lightCoords, 9), 0.8f, 1.35f);
	}

	/** The light at a spot, its block part no less than {@code least}: a thing with lamps on it lights itself. */
	private static int glowing(int light, int least) {
		return Math.max(light & 0xFFFF, least << 4) | light & 0xFFFF0000;
	}

	/** One of J's guns side on, its middle on the spot, {@code least} to {@code most} blocks long (a pistol is shown bigger). */
	private static void gun(TexModel m, PoseStack pose, SubmitNodeCollector out, int light, float least, float most) {
		float[] b = m.bounds();
		float len = Math.max(0.01f, b[3] - b[0]), k = Math.clamp(1, least / len, Math.max(least / len, most / len));
		pose.pushPose();
		pose.scale(k, k, k);
		pose.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
		m.submit(pose, out, null, light, OverlayTexture.NO_OVERLAY, WHITE);
		pose.popPose();
	}

	/* ---------------- the mystery box ---------------- */

	private static void box(State s, PoseStack pose, SubmitNodeCollector out) {
		if (s.state == KinoProp.AWAY) return;
		float t = s.t, open = 0, up = 0, spin = 0;
		TexModel.Play play = null;
		switch (s.state) {
			case KinoProp.SHUT -> {
				if (s.from == KinoProp.AWAY && t < 24) {
					// It drops out of the dark, hits the floor, hops once.
					up = t < 10 ? 5 * (1 - t * t / 100) : t < 17 ? 0.35f * Mth.sin((t - 10) / 7 * Mth.PI) : 0;
					spin = t < 10 ? (10 - t) * 18 : 0;
				}
			}
			case KinoProp.ROLL, KinoProp.OFFER -> {
				float a = s.state == KinoProp.ROLL ? t / 20 : 9;
				play = TexModel.Play.of("open", a, false);
				open = Math.min(1, a / 0.3f);
			}
			case KinoProp.SHUTTING -> {
				play = TexModel.Play.of("shut", t / 20, false);
				open = Math.max(0, 1 - t / 6);
			}
			case KinoProp.LEAVING -> {
				play = t < 8 ? TexModel.Play.of("shut", t / 20, false) : TexModel.Play.of("shake", (t - 8) / 20, true);
				float k = Math.max(0, t - 24) / (KinoGame.LEAVE_TICKS - 24f);
				up = k * k * 7;
				spin = k * k * 900;
			}
			default -> {
			}
		}
		pose.pushPose();
		pose.translate(0, up, 0);
		pose.rotateDegrees(Axis.YP, spin);
		TexModel.get("kino_box").submit(pose, out, play, glowing(s.lightCoords, open > 0 ? 13 : 10), OverlayTexture.NO_OVERLAY, WHITE);
		if (open > 0) beam(pose, out, open * (0.9f + 0.1f * Mth.sin(s.age * 0.4f)));
		pose.popPose();
		if (s.state == KinoProp.ROLL || s.state == KinoProp.OFFER) floating(s, pose, out);
		// The doll goes up with it, laughing.
		if (s.state == KinoProp.LEAVING && s.what.equals("doll") && t < 20) {
			pose.pushPose();
			pose.translate(0, 1.2f - t * 0.05f, 0.1f);
			doll(s, pose, out);
			pose.popPose();
		}
	}

	private static void floating(State s, PoseStack pose, SubmitNodeCollector out) {
		boolean roll = s.state == KinoProp.ROLL;
		int n = LAST;
		if (roll) for (n = 0; n < LAST && KinoGame.flip(n + 1) <= s.t; n++) {
			/* the gun that is up now */
		}
		String what = n == LAST ? s.what : guns(s).get(n);
		float since = roll ? s.t - KinoGame.flip(n) : 99, pop = Math.min(1, 0.72f + since * 0.14f);
		// Up out of the box as they fly by, held there, and slowly back down while it waits for you.
		float y;
		if (roll) {
			float k = Math.min(1, s.t / (KinoGame.ROLL_TICKS * 0.8f));
			y = 0.5f + 0.95f * (1 - (1 - k) * (1 - k));
		} else {
			float k = Math.max(0, s.t - 60) / (KinoGame.OFFER_TICKS - 60f);
			y = 1.45f - 0.85f * Math.min(1, k * k) + 0.035f * Mth.sin(s.age * 0.12f);
		}
		pose.pushPose();
		pose.translate(0, y, 0.12f);
		pose.rotateDegrees(Axis.YP, roll ? 10 * Mth.sin(s.t * 0.12f) : 16 * Mth.sin(s.age * 0.05f));
		pose.scale(pop, pop, pop);
		if (what.equals("doll")) doll(s, pose, out);
		else {
			GunSpec g = Guns.byId(what);
			if (g != null) gun(TexModel.get(g.model), pose, out, FULL, 0.85f, 1.55f);
		}
		pose.popPose();
	}

	private static void doll(State s, PoseStack pose, SubmitNodeCollector out) {
		pose.pushPose();
		pose.translate(0, -0.45f, 0);
		pose.scale(1.1f, 1.1f, 1.1f);
		TexModel.get("kino_doll").submit(pose, out, TexModel.Play.of("laugh", s.age / 20f, true), FULL, OverlayTexture.NO_OVERLAY, WHITE);
		pose.popPose();
	}

	/** The guns a spin shows before its last: J's seven in turn, set so the one before the last is not the one it gives. */
	private static List<String> guns(State s) {
		List<String> ids = new ArrayList<>();
		for (GunSpec g : Guns.all()) if (!g.id.equals(Guns.M1911)) ids.add(g.id);
		int end = ids.indexOf(s.what), step = end < 0 ? s.seed : end - LAST;
		List<String> out = new ArrayList<>();
		for (int n = 0; n < LAST; n++) out.add(ids.get(Math.floorMod(step + n, ids.size())));
		return out;
	}

	/** The light out of the open box: crossed sheets, brightest at the foot. */
	private static void beam(PoseStack pose, SubmitNodeCollector out, float k) {
		out.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(BEAM), (p, vc) -> {
			float h = 0.2f + 2.1f * k;
			for (float z : new float[] {-0.06f, 0.12f, 0.3f}) {
				sheet(p, vc, -0.74f, z, 0.74f, z, 0.95f, h, k);
			}
			for (float x : new float[] {-0.5f, 0, 0.5f}) sheet(p, vc, x, -0.12f, x, 0.37f, 0.3f, h * 0.9f, k);
		});
	}

	private static void sheet(PoseStack.Pose p, VertexConsumer vc, float x0, float z0, float x1, float z1, float spread, float h, float k) {
		int c = (int) (120 * k) << 24 | 0xFFFFFF;
		float mx = (x0 + x1) / 2, mz = (z0 + z1) / 2, f = 1 + spread * 0.25f;
		float tx0 = mx + (x0 - mx) * f, tx1 = mx + (x1 - mx) * f, tz0 = mz + (z0 - mz) * f, tz1 = mz + (z1 - mz) * f, y0 = 0.19f;
		float[][] q = {{x0, y0, z0, 0, 1}, {x1, y0, z1, 1, 1}, {tx1, y0 + h, tz1, 1, 0}, {tx0, y0 + h, tz0, 0, 0}};
		for (int side = 0; side < 2; side++) for (int i = 0; i < 4; i++) {
			float[] v = q[side == 0 ? i : 3 - i];
			vc.addVertex(p, v[0], v[1], v[2]).setColor(c).setUv(v[3], v[4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(p, 0, 1, 0);
		}
	}
}
