package com.sparky.lanternring.client.carriage;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.carriage.CarriageHorse;
import com.sparky.lanternring.carriage.CarriageMaths;
import com.sparky.lanternring.carriage.HopeCarriage;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Hope Carriage: the cube rig with its wheels turned by the road, its front axle and shafts turned to the horse,
 * its body on springs, lamps, bell and flag swinging (all worked out in HopeCarriage), and the reins to the horse's bit.
 */
public class HopeCarriageRenderer extends EntityRenderer<HopeCarriage, HopeCarriageRenderer.State> implements com.sparky.lanternring.client.wound.Carved {
	private static final RenderType REIN = RenderTypes.entityCutout(LanternRing.id("textures/entity/mob_white.png"));
	private static final int LEATHER = 0xFF5A3820;
	private static final int REIN_PIECES = 12;

	public static class State extends EntityRenderState {
		com.sparky.lanternring.client.wound.BodyHoles.Hurt wounds;
		float yaw, tilt;
		boolean hurt;
		float[][] pose;
		/** The reins' ends in the carriage's own space (right, up, back), or null with no one driving. */
		@Nullable Vec3 bit;
		float bitTurn;
		int kind;
	}

	/** Five vehicles on one set of bones (tools/cities/carriages.py); which one a carriage is never changes, it goes by its id. */
	private static final String[] KINDS = {"city_mail", "city_wagon", "city_dray", "city_omnibus", "city_cabin"};
	private final CubeRig[] rigs = java.util.Arrays.stream(KINDS).map(CubeRig::get).toArray(CubeRig[]::new);
	private final CubeRig rig = rigs[0];
	private final int body = rig.bone("body"), steer = rig.bone("steer"), shafts = rig.bone("shafts"), frontL = rig.bone("front_l"), frontR = rig.bone("front_r"),
			rearL = rig.bone("rear_l"), rearR = rig.bone("rear_r"), doorR = rig.bone("door_r"), doorL = rig.bone("door_l"), bell = rig.bone("bell"),
			flag = rig.bone("flag"), flag2 = rig.bone("flag2"), flag3 = rig.bone("flag3");
	private final int[] lamps = {rig.bone("lantern_fr"), rig.bone("lantern_fl"), rig.bone("lantern_br"), rig.bone("lantern_bl")};

	public HopeCarriageRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 1.5f;
	}

	@Override
	public java.util.List<Placed> placed(EntityRenderState s) {
		return rigs[((State) s).kind].placed(((State) s).pose);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(HopeCarriage c, float partial) {
		return c.getBoundingBox().inflate(3.5, 2, 3.5);
	}

	@Override
	public void extractRenderState(HopeCarriage c, State s, float partial) {
		super.extractRenderState(c, s, partial);
		s.yaw = Mth.rotLerp(partial, c.yRotO, c.getYRot());
		s.tilt = Mth.lerp(partial, c.xRotO, c.getXRot());
		s.hurt = c.getHurtTime() > 4;
		s.kind = (int) Math.floorMod(c.getUUID().getLeastSignificantBits(), (long) KINDS.length);
		float[][] p = s.pose = rigs[s.kind].rest();
		s.wounds = com.sparky.lanternring.client.wound.BodyHoles.of(c, partial);
		float front = Mth.lerp(partial, c.oWheelFront, c.wheelFront), rear = Mth.lerp(partial, c.oWheelRear, c.wheelRear);
		p[frontL][0] = p[frontR][0] = front;
		p[rearL][0] = p[rearR][0] = rear;
		if (s.wounds != null) {
			// 🩹 WOUNDSALL: a shot wheel runs out of true.
			var hurt = s.wounds.w();
			float f = Mth.sin(front * Mth.DEG_TO_RAD) * 5, r = Mth.sin(rear * Mth.DEG_TO_RAD) * 5;
			if (hurt.foreL > 0) p[frontL][1] = f;
			if (hurt.foreR > 0) p[frontR][1] = f;
			if (hurt.legL > 0) p[rearL][1] = r;
			if (hurt.legR > 0) p[rearR][1] = r;
		}
		p[body][0] = Mth.lerp(partial, c.oPitch, c.pitch);
		p[body][2] = -Mth.lerp(partial, c.oRoll, c.roll);
		p[body][4] = Mth.lerp(partial, c.oHeave, c.heave) * 16;
		float lx = Mth.lerp(partial, c.oLampX, c.lampX), lz = -Mth.lerp(partial, c.oLampZ, c.lampZ);
		for (int i = 0; i < lamps.length; i++) {
			// Each hangs on its own chain: not quite in step.
			p[lamps[i]][0] = lx * (0.82f + 0.12f * i) - p[body][0];
			p[lamps[i]][2] = lz * (1.1f - 0.1f * i) - p[body][2];
		}
		p[bell][0] = Mth.lerp(partial, c.oBell, c.bell) + lx * 0.5f;
		p[doorR][1] = -Mth.lerp(partial, c.oDoorRight, c.doorRight);
		p[doorL][1] = Mth.lerp(partial, c.oDoorLeft, c.doorLeft);
		float w = Mth.lerp(partial, c.oFlag, c.flag), wide = 6 + Math.min(20, Math.abs(c.speed()) * 90);
		p[flag][1] = Mth.sin(w) * wide;
		p[flag2][1] = Mth.sin(w - 0.9f) * wide * 1.3f;
		p[flag3][1] = Mth.sin(w - 1.8f) * wide * 1.6f;

		// The front axle looks at the horse as it's drawn this frame.
		CarriageHorse h = c.horse();
		s.bit = null;
		Vec3 at = c.getPosition(partial), f = CarriageMaths.forward(s.yaw), r = CarriageMaths.forward(s.yaw + 90);
		if (h != null) {
			Vec3 axle = at.add(f.scale(CarriageMaths.FRONT));
			Vec3 to = h.getPosition(partial).subtract(axle);
			float turn = Mth.wrapDegrees(CarriageMaths.yawOf(to) - s.yaw);
			p[steer][1] = Mth.clamp(turn, -80, 80);
			p[shafts][0] = Mth.clamp((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG) - s.tilt, -25, 25);
			if (c.sitter(HopeCarriage.DRIVER) != null) {
				float hy = Mth.rotLerp(partial, h.yBodyRotO, h.yBodyRot);
				Vec3 mouth = h.getPosition(partial).add(CarriageMaths.forward(hy).scale(1.95)).add(0, 2.12, 0).subtract(at);
				s.bit = new Vec3(mouth.dot(r), mouth.y, -mouth.dot(f));
				s.bitTurn = Mth.wrapDegrees(hy - s.yaw);
			}
		} else {
			// No horse: the shafts rest on the ground.
			p[shafts][0] = 17;
		}
	}

	@Override
	public void submit(State s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.rotateDegrees(Axis.YP, 180 - s.yaw);
		if (s.bit != null) {
			int light = s.lightCoords;
			Vec3 bit = s.bit;
			float side = Mth.cos(s.bitTurn * Mth.DEG_TO_RAD) * 0.19f, back = Mth.sin(s.bitTurn * Mth.DEG_TO_RAD) * 0.19f;
			for (int i = -1; i <= 1; i += 2) {
				Vec3 hand = new Vec3(i * 0.2, 2.42, -1.72), end = bit.add(i * side, 0, i * back);
				collector.submitCustomGeometry(stack, REIN, (p, vc) -> rein(p, vc, hand, end, light));
			}
		}
		stack.rotateDegrees(Axis.XP, -s.tilt);
		rigs[s.kind].render(stack, collector, s.pose, s.lightCoords, CubeRig.overlay(s.hurt));
		if (s.wounds != null) com.sparky.lanternring.client.wound.BodyHoles.submit(stack, collector, rigs[s.kind].placed(s.pose), s.wounds, s.lightCoords);
		stack.popPose();
		super.submit(s, stack, collector, camera);
	}

	/** One rein: a thin strap sagging a little from the driver's hand to the bit, seen from every side. */
	private static void rein(PoseStack.Pose p, VertexConsumer vc, Vec3 a, Vec3 b, int light) {
		Vec3 was = a;
		for (int i = 1; i <= REIN_PIECES; i++) {
			float f = i / (float) REIN_PIECES;
			Vec3 now = a.lerp(b, f).add(0, -0.22 * 4 * f * (1 - f), 0);
			strap(p, vc, was, now, 0, 0.022f, light);
			strap(p, vc, was, now, 0.016f, 0, light);
			was = now;
		}
	}

	private static void strap(PoseStack.Pose p, VertexConsumer vc, Vec3 a, Vec3 b, float dx, float dy, int light) {
		for (int s = 1; s >= -1; s -= 2) {
			corner(p, vc, a, -dx * s, -dy * s, light);
			corner(p, vc, b, -dx * s, -dy * s, light);
			corner(p, vc, b, dx * s, dy * s, light);
			corner(p, vc, a, dx * s, dy * s, light);
		}
	}

	private static void corner(PoseStack.Pose p, VertexConsumer vc, Vec3 v, float dx, float dy, int light) {
		vc.addVertex(p, (float) v.x + dx, (float) v.y + dy, (float) v.z).setColor(LEATHER).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
	}
}
