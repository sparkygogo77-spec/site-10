package com.sparky.lanternring.client.drinks;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.drinks.Drink;
import com.sparky.lanternring.drinks.Drinks;
import com.sparky.lanternring.drinks.VendingMachineBlock;
import com.sparky.lanternring.drinks.VendingMachineBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 🥤 TOOLKIT vending: the machine's moving parts, from the state the server sends every player. The six coils with the
 * drinks standing in them (as many as are left, up to three); the sale: the coil turns once, every drink in it steps
 * forward, the front one tips off the shelf, falls, bounces in the bin, the flap swings and it is gone (the server throws it
 * out as an item at that moment). The buttons (lit for the pick, pressed in when pushed, dark red when sold out), the
 * picked shelf's lit tag, the screen's number, a red X when it says no.
 */
public final class VendingRenderer implements BlockEntityRenderer<VendingMachineBlockEntity, VendingRenderer.State> {
	public static final class State extends BlockEntityRenderState {
		boolean upper;
		int turn;
		final int[] stock = new int[6];
		int selected = -1, vendSlot = -1, pressSlot = -1;
		/** Ticks since the sale was paid (with the partial tick), since the last press, since the last no. */
		float vend = -1, press = 99, refuse = 99, time;
		final ItemStackRenderState[] drinks = new ItemStackRenderState[6];

		State() {
			for (int i = 0; i < 6; i++) drinks[i] = new ItemStackRenderState();
		}
	}

	private static final Identifier PARTS = LanternRing.id("textures/block/vending_parts.png");
	/** A drink stands this size of its model (a 14-unit bottle is 5 pixels tall). */
	private static final float SIZE = 0.36f;
	/** Model heights (units), for the tumble. */
	private static final float[] HEIGHT = {10.75f, 13.75f, 11.75f, 14.5f, 12.5f, 13.5f};
	private static final float COIL_R = 1.9f, PITCH = 2.0f, COIL_Z = 4.0f;
	private static final ItemStack[] STACKS = new ItemStack[6];
	private static final String[][] DIGITS = {
			{"111", "101", "101", "101", "111"}, {"010", "110", "010", "010", "111"}, {"110", "001", "010", "100", "111"},
			{"110", "001", "010", "001", "110"}, {"101", "101", "111", "001", "001"}, {"111", "100", "110", "001", "110"},
			{"011", "100", "110", "101", "010"}};
	private static final String[] DASH = {"000", "000", "111", "000", "000"}, CROSS = {"101", "101", "010", "101", "101"};

	private final ItemModelResolver items;

	public VendingRenderer(BlockEntityRendererProvider.Context ctx) {
		this.items = ctx.itemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(VendingMachineBlockEntity be, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(be, s, partial, camera, breaking);
		s.upper = be.getBlockState().getValue(VendingMachineBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
		if (s.upper) return;
		s.turn = VendingMachineBlock.turn(be.getBlockState().getValue(VendingMachineBlock.FACING));
		float now = be.getLevel() == null ? 0 : be.getLevel().getGameTime() + partial;
		s.time = now;
		for (int i = 0; i < 6; i++) {
			s.stock[i] = be.stock(i);
			if (STACKS[i] == null) STACKS[i] = Drinks.stack(Drink.of(i));
			items.updateForTopItem(s.drinks[i], STACKS[i], ItemDisplayContext.NONE, be.getLevel(), null, i);
		}
		s.selected = be.selected();
		s.vendSlot = be.vendSlot();
		s.vend = be.vendSlot() >= 0 ? Math.max(0, now - be.vendStart()) : -1;
		s.pressSlot = be.pressSlot();
		s.press = now - be.pressAt();
		s.refuse = now - be.refuseAt();
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	private static float colX(int slot) {
		return slot % 2 == 0 ? 12.25f : 7.75f;
	}

	private static float floorY(int slot) {
		return 21 - (slot / 2) * 7;
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.upper) return;
		pose.pushPose();
		pose.translate(0.5f, 0, 0.5f);
		pose.rotateDegrees(Axis.YP, -s.turn);
		pose.translate(-0.5f, 0, -0.5f);
		pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
		int block = (s.lightCoords >> 4) & 0xF, sky = (s.lightCoords >> 20) & 0xF;
		// The cabinet is lit inside by its own lamp.
		int inside = LightCoordsUtil.pack(Math.max(12, block), sky);
		int lit = LightCoordsUtil.FULL_BRIGHT;

		int vs = s.vendSlot;
		float t = s.vend;
		float turning = vs >= 0 ? ease((t - VendingMachineBlockEntity.COIL_START) / (VendingMachineBlockEntity.COIL_END - VendingMachineBlockEntity.COIL_START)) : 0;
		boolean fallen = vs >= 0 && t >= VendingMachineBlockEntity.COIL_END;

		// Drinks in their coils.
		for (int i = 0; i < 6; i++) {
			int n = s.stock[i];
			float p = 0;
			if (i == vs) {
				p = fallen ? 0 : turning;
				if (!fallen) n += 1;
			}
			for (int k = 0; k < Math.min(n, 3 + (i == vs ? 1 : 0)); k++) {
				float z = 5 + (k - p) * PITCH;
				if (z > 10) continue;
				drink(pose, out, s, i, colX(i), floorY(i), z, 0, 0, inside);
			}
		}
		// The one sold: tipping off, falling, bouncing in the bin, until the flap pushes it out.
		if (vs >= 0 && fallen && t < VendingMachineBlockEntity.pop(vs)) {
			float fall = VendingMachineBlockEntity.fallTicks(vs), land = VendingMachineBlockEntity.land(vs);
			float h = HEIGHT[vs] * SIZE;
			float f = Mth.clamp((t - VendingMachineBlockEntity.COIL_END) / fall, 0, 1);
			float lieY = 2.5f + 1.1f, standY = floorY(vs) + h / 2;
			float y = standY + (lieY - standY) * f * f;
			if (t > land) y += 0.9f * Math.max(0, Mth.sin((t - land) / 5f * Mth.PI)) * Math.max(0, 1 - (t - land) / 5f);
			float x = colX(vs) + (10 - colX(vs)) * f;
			float z = 3.0f - 0.4f * f;
			float tilt = 90 * Math.min(1, f * 1.3f);
			drink(pose, out, s, vs, x, y, z, tilt, h / 2, inside);
		}

		out.submitCustomGeometry(pose, RenderTypes.entityCutout(PARTS), (p, vc) -> {
			// Coils: three turns of wire, a hub at the back. The selling one turns once.
			for (int i = 0; i < 6; i++) {
				float cx = colX(i), cy = floorY(i) + 2.4f, spin = i == vs ? -turning * 360 : 0;
				for (int k = 0; k < 48; k++) {
					float a = (k * 22.5f + spin) * Mth.DEG_TO_RAD, z = COIL_Z + k * (PITCH / 16);
					float x = cx + COIL_R * Mth.cos(a), y = cy + COIL_R * Mth.sin(a);
					box(p, vc, x - 0.25f, y - 0.25f, z - 0.2f, x + 0.25f, y + 0.25f, z + 0.2f, 0xFFB4BCC6, inside);
				}
				box(p, vc, cx - 0.8f, cy - 0.8f, 10.0f, cx + 0.8f, cy + 0.8f, 10.5f, 0xFF39424E, inside);
				box(p, vc, cx - 0.25f, cy - 0.25f, 9.6f, cx + 0.25f, cy + 0.25f, 10.0f, 0xFF8A939E, inside);
			}
			// Buttons.
			for (int i = 0; i < 6; i++) {
				float[] b = VendingMachineBlock.BUTTONS[i];
				boolean pressed = i == s.pressSlot && s.press < 5;
				int c = Drink.of(i).color;
				int col;
				int light = s.lightCoords;
				if (s.stock[i] <= 0) col = 0xFF5A1414;
				else if (i == s.selected || i == vs) {
					col = 0xFF000000 | c;
					light = lit;
				} else col = 0xFF000000 | dim(c, 0.5f);
				float z0 = pressed ? -0.1f : -0.45f;
				box(p, vc, b[0] - 0.5f, b[1] - 0.5f, z0, b[0] + 0.5f, b[1] + 0.5f, 0.25f, col, light);
			}
			// The picked shelf's tag glows in its drink's colour.
			int pick = vs >= 0 ? vs : s.selected;
			if (pick >= 0) {
				float x = colX(pick), y = floorY(pick);
				int c = 0xFF000000 | Drink.of(pick).color;
				box(p, vc, x - 2.0f, y - 0.8f, 3.4f, x + 2.0f, y - 0.3f, 3.5f, c, lit);
			}
			// The screen: the picked number; while selling it blinks; a red X when it says no.
			String[] g = DASH;
			int color = 0xFF7CFF9A;
			boolean on = true;
			if (s.refuse < 24) {
				g = CROSS;
				color = 0xFFFF4040;
				on = ((int) s.refuse / 4) % 2 == 0;
			} else if (vs >= 0) {
				g = DIGITS[vs + 1];
				on = ((int) t / 3) % 2 == 0;
			} else if (s.selected >= 0) g = DIGITS[s.selected + 1];
			if (on) {
				float px = 0.375f;
				for (int r = 0; r < 5; r++) for (int cI = 0; cI < 3; cI++) {
					if (g[r].charAt(cI) != '1') continue;
					// Left as seen is high x.
					float x1 = 3.5625f - cI * px, y1 = 25.9375f - r * px;
					box(p, vc, x1 - px, y1 - px, -0.06f, x1, y1, 0.0f, color, lit);
				}
			}
			// The coin slot glows as the coin goes in.
			if (vs >= 0 && t < 10) box(p, vc, 2.5f, 12f, -0.06f, 3.5f, 13f, 0f, 0xFFFFD040, lit);
		});
		// The bin's flap: smoky see-through plastic, hinged at its top, swung out when the drink is pushed through.
		float swing = 0;
		if (vs >= 0) {
			float k = (t - (VendingMachineBlockEntity.pop(vs) - 2)) / 10f;
			if (k > 0 && k < 1) swing = 70 * Mth.sin(k * Mth.PI);
		}
		pose.pushPose();
		pose.translate(0, 5.5f, 0.75f);
		pose.rotateDegrees(Axis.XP, swing);
		pose.translate(0, -5.5f, -0.75f);
		out.submitCustomGeometry(pose, RenderTypes.entityTranslucent(PARTS), (p, vc) -> {
			box(p, vc, 6f, 2f, 0.6f, 14f, 5.5f, 0.9f, 0x9A26323F, s.lightCoords);
			box(p, vc, 6f, 5.1f, 0.5f, 14f, 5.5f, 0.9f, 0xFFB9C2CC, s.lightCoords);
		});
		pose.popPose();
		pose.popPose();
	}

	private static int dim(int c, float k) {
		int r = (int) (((c >> 16) & 255) * k), g = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
		return r << 16 | g << 8 | b;
	}

	/** One drink at (x, y, z) pixels: standing on y when untilted; when tilted it turns about a point lift above y. */
	private static void drink(PoseStack pose, SubmitNodeCollector out, State s, int slot, float x, float y, float z, float tilt, float lift, int light) {
		ItemStackRenderState item = s.drinks[slot];
		if (item.isEmpty()) return;
		Drink d = Drink.of(slot);
		pose.pushPose();
		pose.translate(x, y, z);
		if (tilt != 0) {
			pose.rotateDegrees(Axis.ZP, tilt);
			pose.translate(0, -lift, 0);
		}
		// Its label to the glass.
		pose.rotateDegrees(Axis.YP, 180);
		pose.scale(16 * SIZE, 16 * SIZE, 16 * SIZE);
		pose.translate(0, 0.5f - d.base / 16, 0);
		item.submit(pose, out, light, OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
	}

	private static void box(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
		float[][][] faces = {
				{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}}, {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {0, 0, -1}},
				{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {1, 0, 0}}, {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
				{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}}, {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}}};
		for (float[][] f : faces) {
			for (int i = 0; i < 4; i++) vc.addVertex(p, f[i][0], f[i][1], f[i][2]).setColor(color).setUv(i == 1 || i == 2 ? 0.75f : 0.25f, i < 2 ? 0.75f : 0.25f)
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, f[4][0], f[4][1], f[4][2]);
		}
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}
}
