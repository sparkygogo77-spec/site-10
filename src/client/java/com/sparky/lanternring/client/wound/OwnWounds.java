package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.item.BandageItem;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩹 WOUNDSALL: your own wounds as you see them. A round jolts the view the way it flew and reddens the edge it came from; a
 * hurt leg dips the view on its step; a hurt arm makes the aim wander (the round still goes where the cross is); blood on the
 * arm; and beside the hotbar a small figure that shows which limbs are hurt and fades away as they heal.
 */
public final class OwnWounds {
	private static double last = Double.NaN;
	private static float jolt, joltV, joltSide, joltSideV, edge, edgeSide, edgeFront, shown, limp, shake, swayWasX, swayWasY;

	private OwnWounds() {
	}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("own_wounds"), OwnWounds::extract);
	}

	static void clear() {
		jolt = joltV = joltSide = joltSideV = edge = shown = limp = shake = swayWasX = swayWasY = 0;
	}

	/** A round met you, flying {@code dir}. */
	static void hit(WoundNet.BodyHit h, LocalPlayer p) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 d = h.dir();
		// Where it went, seen from you: ahead is +, to your right is +.
		float ahead = (float) (-d.x * Mth.sin(yaw) + d.z * Mth.cos(yaw)), right = (float) (-d.x * Mth.cos(yaw) - d.z * Mth.sin(yaw));
		float k = Math.min(1.6f, 0.6f + h.power() * 0.5f);
		joltV += ahead * -46 * k;
		joltSideV += right * 46 * k;
		edge = Math.min(1, edge + 0.75f * k);
		edgeSide = -right;
		edgeFront = -ahead;
		shake = 1;
	}

	private static float seconds() {
		double now = System.nanoTime() / 1e9, dt = Double.isNaN(last) ? 0 : now - last;
		last = now;
		return (float) Mth.clamp(dt, 0, 0.1);
	}

	/** Once a frame, before the camera is set: the springs, and the hand that will not hold still. */
	public static void frame() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		float dt = seconds();
		if (p == null || mc.isPaused()) return;
		Wounds w = Wounds.of(p);
		for (float left = dt; left > 0; left -= 0.008f) {
			float s = Math.min(0.008f, left);
			joltV += (-jolt * 190 - joltV * 15) * s;
			jolt += joltV * s;
			joltSideV += (-joltSide * 190 - joltSideV * 15) * s;
			joltSide += joltSideV * s;
		}
		edge *= (float) Math.exp(-dt * 2.6f);
		shake *= (float) Math.exp(-dt * 1.5f);
		shown += ((w.none() ? 0 : 1) - shown) * (1 - (float) Math.exp(-dt * 5));
		limp += ((w.legL + w.legR > 0 ? 1 : 0) - limp) * (1 - (float) Math.exp(-dt * 4));
		sway(p, w, dt);
	}

	/** The aim wanders while a gun is in a hurt hand: less when aiming or standing still, more when moving. It really turns you, so what you see is where the round goes. */
	private static void sway(LocalPlayer p, Wounds w, float dt) {
		boolean right = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		float hurt = (right ? w.armR : w.armL) + 0.5f * (right ? w.armL : w.armR);
		if (hurt <= 0 || Guns.of(p.getMainHandItem()) == null || Minecraft.getInstance().gui.screen() != null) {
			swayWasX = swayWasY = 0;
			return;
		}
		double t = System.nanoTime() / 1e9;
		float far = hurt * Feel.shakeScale() * (p.isUsingItem() ? 0.55f : 1) * (p.getDeltaMovement().horizontalDistanceSqr() > 0.002 ? 1.6f : 1) * (p.isCrouching() ? 0.6f : 1);
		float x = far * (float) (Math.sin(t * 1.9) * 0.75 + Math.sin(t * 3.3 + 1.1) * 0.35 + Math.sin(t * 11) * 0.06 * (1 + shake * 3));
		float y = far * (float) (Math.sin(t * 1.5 + 0.6) * 0.6 + Math.sin(t * 4.1) * 0.28 + Math.sin(t * 12.7) * 0.05 * (1 + shake * 3));
		// Only the change since the last frame, so it wanders round where he points and never pulls him away for good.
		p.setYRot(p.getYRot() + x - swayWasX);
		p.setXRot(Mth.clamp(p.getXRot() + y - swayWasY, -90, 90));
		p.yRotO += x - swayWasX;
		p.xRotO = Mth.clamp(p.xRotO + y - swayWasY, -90, 90);
		swayWasX = x;
		swayWasY = y;
	}

	/** On the step of the bad leg the view drops toward it. {@code [pitch, yaw, roll]} in degrees. */
	public static float[] view(LocalPlayer p, float partial) {
		float k = Feel.shakeScale();
		float[] out = {jolt * 0.1f * k, joltSide * 0.07f * k, joltSide * 0.12f * k};
		if (limp > 0.01f) {
			Wounds w = Wounds.of(p);
			float wave = p.walkAnimation.position(partial) * 0.6662f, going = Math.min(1, p.walkAnimation.speed(partial) * 1.6f) * limp * k;
			float l = Math.max(0, Mth.sin(wave)), r = Math.max(0, -Mth.sin(wave)), dip = l * l * w.legL + r * r * w.legR;
			out[0] += dip * 1.5f * going;
			out[2] += (r * r * w.legR - l * l * w.legL) * 1.9f * going;
		}
		return out;
	}

	/** How far a hurt arm lets the gun sink (blocks). */
	static float sink(boolean right) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return 0;
		Wounds w = Wounds.of(p);
		return (right ? w.armR : w.armL) * (0.035f + 0.006f * Mth.sin((float) (System.nanoTime() / 1e9 * 2.3 % (Math.PI * 2000))));
	}

	/** Holes on your own arm where you see it: on each side of it below the elbow. */
	public static void arm(PoseStack stack, SubmitNodeCollector collector, int light, ModelPart part, boolean right) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		Wounds w = Wounds.of(p);
		if ((right ? w.armR : w.armL) == 0) return;
		Cut.Skin skin = Cut.of(part, true);
		if (skin == null) return;
		boolean blood = w.holes.stream().anyMatch(h -> h.look() == Wounds.BLOOD);
		stack.pushPose();
		part.translateAndRotate(stack);
		collector.order(1).submitCustomGeometry(stack, RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			float[] b = skin.box();
			float mx = (b[0] + b[3]) / 2, mz = (b[2] + b[5]) / 2;
			for (int i = 0; i < 4; i++) {
				float a = i * Mth.HALF_PI, y = Mth.lerp(0.52f + 0.07f * (i % 3), b[1], b[4]);
				Vector3f d = new Vector3f(-Mth.cos(a), 0, -Mth.sin(a));
				Cut.Spot s = Cut.meet(skin, new Vector3f(mx - d.x, y, mz - d.z), d);
				if (s != null) Cut.decal(s, i % 2 == 0 ? 0.075f : 0.055f, blood ? WoundTex.HOLE_BLOOD : WoundTex.HOLE_DRY, i, 0.018f).draw(new Matrix4f(), pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
			}
		});
		stack.popPose();
	}

	/* ---------------- on the screen ---------------- */

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		int sw = g.guiWidth(), sh = g.guiHeight();
		if (edge > 0.02f) edges(g, sw, sh, HitClient.settings.blood ? 0x8A0D0A : 0x202020);
		if (shown < 0.02f) return;
		Wounds w = Wounds.of(mc.player);
		int x = sw / 2 - 91 - 29 - 24, y = sh - 36 + Math.round((1 - shown) * 40);
		boolean drips = w.bleed > 0 && mc.level.getGameTime() < w.dripsUntil;
		float beat = 0.5f + 0.5f * Mth.sin((float) (System.nanoTime() / 1e9 * (drips ? 7 : 3) % (Math.PI * 2000)));
		// Seen from behind, so your left is on the left.
		boolean head = w.head != 0 || w.neck > 0;
		part(g, x + 6, y, 8, 8, head ? 1 : 0, beat);
		part(g, x + 6, y + 9, 8, 11, Math.max(w.dentL, w.dentR) > 0 ? 1 : 0, beat);
		part(g, x + 1, y + 9, 4, 11, w.armL, beat);
		part(g, x + 15, y + 9, 4, 11, w.armR, beat);
		part(g, x + 6, y + 21, 4, 12, w.legL, beat);
		part(g, x + 10, y + 21, 4, 12, w.legR, beat);
		for (Wounds.Hole h : w.holes) {
			// Each hole where it is on you, seen from behind.
			int px = x + 10 + Math.round(Mth.clamp(h.x() * 16, -8, 8) * 1.0f), py = y + 33 - Math.round(Mth.clamp(h.y() * 18, 1, 32));
			g.fill(px - 1, py, px + 1, py + 2, HitClient.settings.blood ? 0xFF7A0808 : 0xFF141414);
		}
		if (drips) {
			int fall = (int) (mc.level.getGameTime() % 16) / 2;
			g.fill(x + 21, y + 14 + fall, x + 23, y + 17 + fall, HitClient.settings.blood ? 0xFFB01515 : 0xFF8A8A8A);
		}
		if (mc.player.getInventory().contains(s -> s.is(BandageItem.BANDAGE))) {
			g.pose().pushMatrix();
			g.pose().translate(x - 11, y + 22);
			g.pose().scale(0.7f, 0.7f);
			g.item(BandageItem.BANDAGE.getDefaultInstance(), 0, 0);
			g.pose().popMatrix();
		}
	}

	private static void part(GuiGraphicsExtractor g, int x, int y, int w, int h, int bad, float beat) {
		int colour = bad == 0 ? 0xB0C9CDD2 : bad == 1 ? mix(0xE0B8382E, 0xF0E8553F, beat) : mix(0xE0801010, 0xF0D02A20, beat);
		g.fill(x, y, x + w, y + h, 0xC0101214);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, colour);
	}

	private static int mix(int a, int b, float k) {
		int out = 0;
		for (int s = 0; s < 32; s += 8) out |= Math.round(Mth.lerp(k, a >>> s & 255, b >>> s & 255)) << s;
		return out;
	}

	/** The edge the round came from goes dark red, deepest in the middle of that side. */
	private static void edges(GuiGraphicsExtractor g, int sw, int sh, int rgb) {
		int deep = Math.min(sw, sh) / 5, steps = 14;
		float left = Math.max(0, -edgeSide), right = Math.max(0, edgeSide), front = Math.max(0, edgeFront) * 0.6f, back = Math.max(0, -edgeFront) * 0.8f;
		for (int i = 0; i < steps; i++) {
			float k = 1 - i / (float) steps;
			int a0 = deep * i / steps, a1 = deep * (i + 1) / steps;
			int l = alpha(k * k * left), r = alpha(k * k * right), t = alpha(k * k * front), b = alpha(k * k * back);
			if (l > 0) g.fill(a0, 0, a1, sh, l << 24 | rgb);
			if (r > 0) g.fill(sw - a1, 0, sw - a0, sh, r << 24 | rgb);
			if (t > 0) g.fill(0, a0, sw, a1, t << 24 | rgb);
			if (b > 0) g.fill(0, sh - a1, sw, sh - a0, b << 24 | rgb);
		}
	}

	private static int alpha(float k) {
		return Math.round(Mth.clamp(k * edge, 0, 1) * 190);
	}
}
