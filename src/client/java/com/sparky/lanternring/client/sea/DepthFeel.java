package com.sparky.lanternring.client.sea;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.RingShake;
import com.sparky.lanternring.sea.DeepWater;
import com.sparky.lanternring.sea.DiveLight;
import com.sparky.lanternring.sea.SeaFxPayload;
import com.sparky.lanternring.sea.SeaSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Going down feels deep. A low weight of sound grows with depth, the edges of sight close in, the view is squeezed a
 * little and rolls with the swell, each dark zone announces itself with a drop you feel, and far things call. Your own
 * light pushes the dark back; put it out and the sea comes right up to your mask.
 */
public final class DepthFeel {
	private static final Identifier VIGNETTE = LanternRing.id("textures/misc/lantern_vignette.png");
	/** 0 at the top of the twilight to 1 on the trench floor, and how far your light holds the dark off; both eased. */
	private static float depth, depthO, light, stir, stirO;
	private static int zone, quiet = 300;
	private static Hum hum;

	private DepthFeel() {
	}

	public static void register() {
		HudElementRegistry.addFirst(LanternRing.id("deep_dark"), DepthFeel::dark);
		ClientPlayNetworking.registerGlobalReceiver(SeaFxPayload.TYPE, (fx, context) -> {
			LocalPlayer p = context.client().player;
			if (p == null) return;
			float near = (float) Mth.clamp(1.25 - p.position().distanceTo(fx.at()) / fx.range(), 0, 1);
			if (near <= 0) return;
			RingShake.quake(fx.strength() * near, 0);
			if (fx.what() == SeaFxPayload.STIR) {
				stir = Math.max(stir, near);
				RingShake.quake(fx.strength() * near * 0.7f, 1.1f);
				RingShake.quake(fx.strength() * near * 1.2f, 2.6f);
				RingShake.fovKick(-5f * near);
				play(context.client(), SeaSounds.WHISPER, 0.9f * near, 0.85f);
			}
		});
	}

	public static float depth(float partial) {
		return Mth.lerp(partial, depthO, depth);
	}

	public static void tick(Minecraft mc) {
		depthO = depth;
		stirO = stir;
		stir = Math.max(0, stir - 0.006f);
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			depth = 0;
			zone = 0;
			return;
		}
		float want = p.isUnderWater() ? DeepWater.depth(mc.level, p) : 0;
		depth += (want - depth) * 0.06f;
		light += (DiveLight.level(p) / 15f - light) * 0.08f;
		int z = want <= 0 ? 0 : want < 0.376f ? 1 : want < 0.66f ? 2 : 3;   // twilight, midnight (y 4), trench (y -20)
		if (z > zone) {
			play(mc, SeaSounds.DROP, 0.5f + 0.2f * z, 1.1f - 0.12f * z);
			RingShake.quake(0.16f * z, 0);
			RingShake.fovKick(-2.5f * z);
		}
		zone = z;
		if (depth > 0.02f && (hum == null || hum.isStopped())) mc.getSoundManager().play(hum = new Hum());
		if (z > 0 && --quiet <= 0) {
			RandomSource r = p.getRandom();
			quiet = 260 + r.nextInt(700 - z * 120);
			boolean far = r.nextInt(3) != 0;
			mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(far ? SeaSounds.FAR_CALL : SeaSounds.CREAK, SoundSource.AMBIENT, 0.25f + 0.2f * z, far ? 0.8f + r.nextFloat() * 0.35f : 0.6f, r,
					p.getX() + r.nextGaussian() * 14, p.getY() - 4, p.getZ() + r.nextGaussian() * 14));
		}
	}

	private static void play(Minecraft mc, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		if (mc.player != null) mc.player.playSound(s, volume, pitch);
	}

	private static void dark(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		float partial = delta.getGameTimeDeltaPartialTick(false), d = depth(partial), s = Mth.lerp(partial, stirO, stir);
		float close = Mth.clamp(d * 0.85f - light * 0.4f * d, 0, 0.75f) + s * 0.5f;
		if (close < 0.02f) return;
		int w = g.guiWidth(), h = g.guiHeight();
		float swell = 1 + 0.015f * Mth.sin((mc.player.tickCount + partial) * 0.05f) + 0.03f * s * Mth.sin((mc.player.tickCount + partial) * 0.35f);
		int size = Math.round(Math.max(w, h) * Mth.lerp(Math.min(1, close), 3.0f, 1.45f) * swell), alpha = Math.round(255 * Math.min(0.92f, close * 1.15f)) << 24;
		int x = w / 2 - size / 2, y = h / 2 - size / 2;
		g.blit(RenderPipelines.GUI_TEXTURED, VIGNETTE, x, y, 0f, 0f, size, size, 256, 256, 256, 256, alpha);
		if (y > 0) {
			g.fill(0, 0, w, y, alpha);
			g.fill(0, y + size, w, h, alpha);
		}
		if (x > 0) {
			g.fill(0, Math.max(0, y), x, Math.min(h, y + size), alpha);
			g.fill(x + size, Math.max(0, y), w, Math.min(h, y + size), alpha);
		}
	}

	/** The weight of the water: one long sound that swells as you sink and lets go as you rise. */
	private static final class Hum extends AbstractTickableSoundInstance {
		Hum() {
			super(SeaSounds.PRESSURE, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
			looping = true;
			delay = 0;
			relative = true;
			attenuation = Attenuation.NONE;
			volume = 0.01f;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			if (depth < 0.01f) {
				stop();
				return;
			}
			volume = Math.min(0.9f, 0.12f + depth * 0.85f);
			pitch = 1.05f - 0.22f * depth;
		}
	}
}
