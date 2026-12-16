package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.client.wound.Cut;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.client.wound.WoundTex;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🔧 GUNBENCH: the lamp and the laser on a gun, for everyone near. The lamp really lights what it points at (light blocks in this
 * client's own world, as LanternLight does it) and lays a square spot there, as wide as the lamp throws; the laser is a thin
 * line to the first thing in the way and a bright dot on it.
 */
public final class GunLights {
	private static final int MOST = 4;
	private static final double NEAR = 48;
	private static final Cut.Quads BAR = Cut.box(1, 1, 1, WoundTex.WHITE, 3);

	/** One light's end: where it starts, where it lands, on which face. */
	private record Beam(Vec3 from, Vec3 to, Direction face, int rgb, boolean laser, float half, boolean lands) {
	}

	private static final Map<BlockPos, Integer> LIT = new HashMap<>();
	private static ClientLevel litIn;

	private GunLights() {
	}

	private static List<AbstractClientPlayer> shining(Minecraft mc) {
		List<AbstractClientPlayer> out = new ArrayList<>();
		for (AbstractClientPlayer p : mc.level.players()) {
			GunBuild b = GunBuild.of(p.getMainHandItem());
			if (!b.dark() && (b.parts().containsKey("light") || b.parts().containsKey("laser")) && p.isAlive() && !p.isSpectator() && p.distanceToSqr(mc.player) < NEAR * NEAR) out.add(p);
		}
		out.sort(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(mc.player)));
		return out.size() > MOST ? out.subList(0, MOST) : out;
	}

	private static GunParts.Part part(GunBuild b, String slot) {
		return GunParts.byId(b.parts().getOrDefault(slot, ""));
	}

	/** To the first block or body in the line of sight. */
	private static HitResult meets(LivingEntity e, Vec3 eye, Vec3 look, double reach) {
		Vec3 end = eye.add(look.scale(reach));
		BlockHitResult wall = e.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
		Vec3 to = wall.getLocation();
		HitResult best = wall;
		for (Entity x : e.level().getEntities(e, new AABB(eye, to).inflate(2), x -> x instanceof LivingEntity l && l.isAlive() && !x.isSpectator())) {
			List<BodyMap.Hit> h = BodyMap.trace(x, eye, to);
			if (!h.isEmpty() && h.get(0).in().distanceToSqr(eye) < best.getLocation().distanceToSqr(eye)) best = new net.minecraft.world.phys.EntityHitResult(x, h.get(0).in());
		}
		return best;
	}

	/** Every tick: the light blocks follow the lamps. */
	public static void tick(Minecraft mc) {
		Map<BlockPos, Integer> want = new HashMap<>();
		// 🎯 GUNFEEL (J, 16 Dec: "i dont want it to light things up"): the lamp lights blocks only when the Ring Lab says so;
		// the laser never does.
		boolean lights = com.sparky.lanternring.client.LabSettings.get().lampLight == com.sparky.lanternring.client.LabSettings.LampLight.ON;
		if (lights && mc.level != null && mc.player != null) for (AbstractClientPlayer p : shining(mc)) {
			GunBuild b = GunBuild.of(p.getMainHandItem());
			GunSpec s = GunClient.spec(p.getMainHandItem());
			if (s == null || part(b, "light") == null) continue;
			Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
			Vec3 to = meets(p, eye, look, s.light_reach).getLocation();
			double far = to.distanceTo(eye);
			int strong = Mth.clamp((int) Math.round(15 - 6 * far / Math.max(1, s.light_reach)), 6, 15);
			// On what it meets, and along the way so the floor it passes over is lit too.
			for (double d = far - 0.6, n = 0; d > 1.5 && n < 4; d -= Math.max(4, far / 3.5), n++) want.merge(BlockPos.containing(eye.add(look.scale(d))), n == 0 ? strong : Math.max(5, strong - 3), Math::max);
			if (far <= 2.2) want.merge(BlockPos.containing(eye), 13, Math::max);
		}
		if (litIn != mc.level) {
			LIT.clear();
			litIn = mc.level;
		}
		if (litIn == null) return;
		LIT.entrySet().removeIf(e -> {
			if (e.getValue().equals(want.get(e.getKey()))) return false;
			if (litIn.getBlockState(e.getKey()).is(Blocks.LIGHT)) litIn.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), 3);
			return true;
		});
		want.forEach((p, l) -> {
			BlockState is = litIn.getBlockState(p);
			if (LIT.containsKey(p) || !is.isAir()) return;
			litIn.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, l), 3);
			LIT.put(p.immutable(), l);
		});
	}

	/** How many blocks a lamp lights now (for the test). */
	public static int lit() {
		return LIT.size();
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		List<Beam> beams = new ArrayList<>();
		for (AbstractClientPlayer p : shining(mc)) {
			GunBuild b = GunBuild.of(p.getMainHandItem());
			GunSpec s = GunClient.spec(p.getMainHandItem());
			if (s == null) continue;
			Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial);
			for (String slot : List.of("light", "laser")) {
				GunParts.Part part = part(b, slot);
				if (part == null) continue;
				boolean laser = slot.equals("laser");
				double reach = laser ? s.laser_reach : s.light_reach;
				HitResult hit = meets(p, eye, look, reach);
				Vec3 to = hit.getLocation();
				Direction face = hit instanceof BlockHitResult w ? w.getDirection() : Direction.getApproximateNearest(look.scale(-1));
				float half = laser ? 0.03f + (float) to.distanceTo(cam) * 0.0026f : (float) (Math.tan(Math.toRadians(s.light_wide / 2)) * to.distanceTo(eye) * 0.5);
				beams.add(new Beam(start(p, s, b, slot, eye, look).subtract(cam), to.subtract(cam), face, part.rgb(), laser, half, hit.getType() != HitResult.Type.MISS));
			}
		}
		if (beams.isEmpty()) return;
		IrisIds.cleared(() -> ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(WoundTex.ID), (pose, vc) -> {
			for (Beam l : beams) draw(pose, vc, l);
		}));
	}

	/** About where the thing sits on the gun in this one's hands. */
	private static Vec3 start(AbstractClientPlayer p, GunSpec s, GunBuild b, String slot, Vec3 eye, Vec3 look) {
		Vector3f at = GunDraw.lamp(s, b, slot);
		GunModels.Places g = GunModels.of(s);
		Vec3 right = look.cross(new Vec3(0, 1, 0));
		right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
		boolean aims = p.isUsingItem();
		double hand = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1, size = g.rifle() ? 1.15 : 2;
		double ahead = 0.5 + (at == null ? 0 : (at.x - g.grip().x) * size), down = (aims ? 0.04 : 0.22) + (at == null ? 0 : (GunDraw.sight(s, b).at().y - at.y) * size * (aims ? 1 : 0.4));
		return eye.add(look.scale(ahead)).add(right.scale((aims ? 0.01 : 0.22) * hand)).add(right.cross(look).scale(-down));
	}

	private static void draw(PoseStack.Pose pose, VertexConsumer vc, Beam l) {
		// 🎯 GUNFEEL (J, 16 Dec): no lit line through the air, only the dot where it lands.
		if (!l.lands) return;
		Vec3 n = new Vec3(l.face.getStepX(), l.face.getStepY(), l.face.getStepZ()), at = l.to.add(n.scale(0.006));
		Quaternionf flat = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), new Vector3f((float) n.x, (float) n.y, (float) n.z));
		if (l.laser) {
			// 🎯 GUNFEEL (J, 16 Dec): a bright dot of the laser's own colour on the surface, a soft glow round it on that
			// block's texture: rounds of fading colour (squares turned 45 degrees each step, so it reads round), then the dot,
			// then a hot middle a shade lighter than the colour, never white.
			for (int i = 0; i < 6; i++) {
				float r = l.half * (4.2f - i * 0.55f);
				int alpha = 0x14 + i * 0x0B;
				Quaternionf turn = new Quaternionf(flat).rotateZ(i % 2 == 0 ? 0 : Mth.PI / 4);
				bar(pose, vc, at.add(n.scale(i * 0.0006)), turn, r, r, 0.001f, alpha << 24 | l.rgb);
			}
			Quaternionf turn = new Quaternionf(flat).rotateZ(Mth.PI / 4);
			bar(pose, vc, at.add(n.scale(0.004)), flat, l.half * 1.0f, l.half * 1.0f, 0.001f, 0xF0000000 | l.rgb);
			bar(pose, vc, at.add(n.scale(0.004)), turn, l.half * 1.0f, l.half * 1.0f, 0.001f, 0xF0000000 | l.rgb);
			bar(pose, vc, at.add(n.scale(0.006)), turn, l.half * 0.5f, l.half * 0.5f, 0.001f, 0xFF000000 | lighter(l.rgb));
		} else {
			// Three steps of light on the wall: the middle brightest.
			float h = Mth.clamp(l.half, 0.15f, 3.2f);
			for (int i = 0; i < 3; i++) {
				float k = h * (1 - i * 0.28f);
				bar(pose, vc, at.add(n.scale(i * 0.003)), flat, k, k * 0.6f, 0.001f, 0x12000000 | l.rgb);
				bar(pose, vc, at.add(n.scale(i * 0.003 + 0.0015)), flat, k * 0.6f, k, 0.001f, 0x12000000 | l.rgb);
			}
		}
	}

	/** The colour halfway to white: hot, but still the laser's own. */
	private static int lighter(int rgb) {
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
		return (r + 255) / 2 << 16 | (g + 255) / 2 << 8 | (b + 255) / 2;
	}

	private static void bar(PoseStack.Pose pose, VertexConsumer vc, Vec3 at, Quaternionf way, float x, float y, float z, int tint) {
		BAR.draw(new Matrix4f().translation((float) at.x, (float) at.y, (float) at.z).rotate(way).scale(x, y, z), pose, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, tint);
	}
}
