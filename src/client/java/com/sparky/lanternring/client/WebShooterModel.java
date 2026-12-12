package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.body.ArmMap;
import com.sparky.lanternring.item.WebShooterItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * The web-shooter worn on the wrist (WEB3, J 6 Dec: "I want the web shooters that are on the wrist position"): a
 * gunmetal band round the wrist with silver rims, a silver housing on the inside of the wrist (the palm side) and its
 * nozzle pointing toward the fist, a white bead of web in the nozzle, and two cartridge studs on the back. Every spot
 * comes from {@link ArmMap}, so it sits right on wide and slim arms. Drawn in arm space: in third person on every
 * player who holds one (the held item itself is not drawn), in first person on the bare arm (WebShooterFirstPerson).
 */
public final class WebShooterModel {
	private static final Identifier FLAT = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
	private static final int NO_OVERLAY = 10 << 16;
	static final int GUNMETAL = 0x2F343B, SILVER = 0xB4BBC4, BRIGHT = 0xD2D7DE, DARK = 0x1C1F24, WEB = 0xF2F2F0;

	/** One box, arm pixels, and its colour. */
	record Part(float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
	}

	private WebShooterModel() {
	}

	/** The shooter's boxes for a right or left, wide or slim arm, arm pixels (tests and drawing). */
	static List<Part> parts(boolean slim, boolean left) {
		float[] c = ArmMap.cuff(slim, false);
		List<Part> out = new ArrayList<>();
		float x0 = c[0], y0 = c[1], z0 = c[2], x1 = c[3], y1 = c[4], z1 = c[5];
		// The band, and a rim at each end standing a little prouder.
		out.add(new Part(x0, y0 + 0.4f, z0, x1, y1 - 0.4f, z1, GUNMETAL));
		float r = 0.15f;
		out.add(new Part(x0 - r, y0, z0 - r, x1 + r, y0 + 0.4f, z1 + r, SILVER));
		out.add(new Part(x0 - r, y1 - 0.4f, z0 - r, x1 + r, y1, z1 + r, SILVER));
		// The housing on the inside of the wrist and its nozzle toward the fist, with the web bead in its mouth.
		out.add(new Part(x1, y0 + 0.4f, -1.3f, x1 + 0.75f, y1 - 0.2f, 1.3f, BRIGHT));
		float tip = ArmMap.NOZZLE_TIP;
		out.add(new Part(x1 + 0.15f, y1 - 0.2f, -0.45f, x1 + ArmMap.NOZZLE_OUT, tip, 0.45f, DARK));
		out.add(new Part(x1 + 0.3f, tip, -0.3f, x1 + ArmMap.NOZZLE_OUT - 0.15f, tip + 0.15f, 0.3f, WEB));
		// Two cartridge studs on the back of the wrist.
		out.add(new Part(x0 - 0.45f, y0 + 0.8f, -0.45f, x0, y0 + 1.4f, 0.45f, SILVER));
		out.add(new Part(x0 - 0.45f, y0 + 1.7f, -0.45f, x0, y0 + 2.3f, 0.45f, SILVER));
		if (!left) return out;
		List<Part> mirrored = new ArrayList<>(out.size());
		for (Part p : out) mirrored.add(new Part(-p.x1, p.y0, p.z0, -p.x0, p.y1, p.z1, p.rgb));
		return mirrored;
	}

	/** Draws the shooter; the pose stack must already be in the arm's model space (ModelPart.translateAndRotate). */
	public static void render(PoseStack poseStack, SubmitNodeCollector collector, int light, boolean slim, boolean left) {
		List<Part> parts = parts(slim, left);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(FLAT), (pose, buffer) -> {
			for (Part p : parts) box(pose, buffer, p, light);
		});
	}

	private static void box(PoseStack.Pose pose, VertexConsumer b, Part p, int light) {
		float x0 = p.x0 / 16f, y0 = p.y0 / 16f, z0 = p.z0 / 16f, x1 = p.x1 / 16f, y1 = p.y1 / 16f, z1 = p.z1 / 16f;
		float r = (p.rgb >> 16 & 0xFF) / 255f, g = (p.rgb >> 8 & 0xFF) / 255f, bl = (p.rgb & 0xFF) / 255f;
		// Model space has y down the arm: each face wound to face out.
		quad(pose, b, light, r, g, bl, -1, 0, 0, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
		quad(pose, b, light, r, g, bl, 1, 0, 0, x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0);
		quad(pose, b, light, r, g, bl, 0, -1, 0, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0);
		quad(pose, b, light, r, g, bl, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
		quad(pose, b, light, r, g, bl, 0, 0, -1, x1, y0, z0, x1, y1, z0, x0, y1, z0, x0, y0, z0);
		quad(pose, b, light, r, g, bl, 0, 0, 1, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer b, int light, float r, float g, float bl, float nx, float ny, float nz,
			float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
		v(pose, b, light, r, g, bl, nx, ny, nz, ax, ay, az, 0, 0);
		v(pose, b, light, r, g, bl, nx, ny, nz, bx, by, bz, 0, 1);
		v(pose, b, light, r, g, bl, nx, ny, nz, cx, cy, cz, 1, 1);
		v(pose, b, light, r, g, bl, nx, ny, nz, dx, dy, dz, 1, 0);
	}

	private static void v(PoseStack.Pose pose, VertexConsumer b, int light, float r, float g, float bl, float nx, float ny, float nz,
			float x, float y, float z, float u, float vv) {
		b.addVertex(pose, x, y, z).setColor(r, g, bl, 1f).setUv(u, vv).setOverlay(NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	/** Where a line leaves the shooter in arm space, blocks (for drawing the line from the nozzle). */
	static Vector3f nozzle(boolean slim, boolean left) {
		return ArmMap.nozzle(slim, left).div(16f);
	}

	/** Third person: the shooter on each arm whose hand holds one, on every player. */
	public static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		public Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
			boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
			if (held(state.rightHandItemStack)) {
				poseStack.pushPose();
				getParentModel().rightArm.translateAndRotate(poseStack);
				render(poseStack, collector, light, slim, false);
				poseStack.popPose();
			}
			if (held(state.leftHandItemStack)) {
				poseStack.pushPose();
				getParentModel().leftArm.translateAndRotate(poseStack);
				render(poseStack, collector, light, slim, true);
				poseStack.popPose();
			}
		}

		private static boolean held(ItemStack stack) {
			return stack != null && WebShooterItem.is(stack);
		}
	}
}
