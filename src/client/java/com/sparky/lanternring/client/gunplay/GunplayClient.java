package com.sparky.lanternring.client.gunplay;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.gunplay.GrenadeItem;
import com.sparky.lanternring.gunplay.Gunplay;
import com.sparky.lanternring.gunplay.GunplayNet;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY, the client: grenades and the chalk wall gun drawn, the special guns' kick, the flashbang's white-out and the throw
 * arc you see while you hold a grenade with its pin out.
 */
public final class GunplayClient {
	private static float flash, flashO, flashFade = 0.02f;
	private static final DustParticleOptions ARC = new DustParticleOptions(0xF4F1E6, 0.45f), LAND = new DustParticleOptions(0xFF5040, 0.8f);

	private GunplayClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Gunplay.GRENADE, GrenadeRenderer::new);
		BlockEntityRenderers.register(Gunplay.CHALK_ENTITY, ctx -> new ChalkRenderer());
		KtmItemRenderer.register();
		ClientPlayNetworking.registerGlobalReceiver(GunplayNet.Fx.TYPE, (fx, ctx) -> {
			if (fx.kind() == GunplayNet.KICK) {
				var s = com.sparky.lanternring.client.gunbench.GunClient.spec(Minecraft.getInstance().player.getMainHandItem());
				if (s == null) s = Guns.byId(fx.what());
				if (s != null) com.sparky.lanternring.client.wound.GunKick.shot(s);
			} else if (fx.kind() == GunplayNet.FLASH) flash(fx.strength());
		});
		HudElementRegistry.addFirst(LanternRing.id("flashbang"), GunplayClient::hud);
		ClientTickEvents.END_CLIENT_TICK.register(GunplayClient::tick);
	}

	/** A flashbang in your sight: white now, fading over up to 3 s (longer the stronger). */
	public static void flash(float strength) {
		flash = Math.max(flash, Math.min(1, strength));
		flashFade = 1f / (20 + 40 * flash);
	}

	/** The tests' word: how white the screen is. */
	public static float flashNow() {
		return flash;
	}

	private static void tick(Minecraft mc) {
		flashO = flash;
		// It holds white for a moment, then fades.
		flash = Math.max(0, flash - (flash > 0.85f ? flashFade * 0.3f : flashFade));
		if (mc.player != null && mc.level != null && mc.player.isUsingItem() && mc.player.getUseItem().getItem() instanceof GrenadeItem g) arc(mc, g);
	}

	private static void hud(GuiGraphicsExtractor g, DeltaTracker delta) {
		float f = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), flashO, flash);
		if (f <= 0.004f) return;
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(255 * Mth.clamp(f * 1.05f, 0, 1)) << 24 | 0xFFFFFF);
	}

	/** The path it will fly if you let go now: small chalk-white dots, a red mark where it lands. Only you see it. */
	private static void arc(Minecraft mc, GrenadeItem g) {
		int held = GrenadeItem.held(mc.player.getUseItemRemainingTicks());
		Vec3 look = mc.player.getLookAngle();
		Vec3 p = mc.player.getEyePosition().add(look.scale(0.4)).add(0, -0.15, 0);
		Vec3 v = com.sparky.lanternring.gunplay.Grenade.throwVelocity(look, mc.player.getDeltaMovement(), GrenadeItem.power(held));
		for (int i = 0; i < 80; i++) {
			Vec3 nv = v.add(0, -0.05, 0).scale(0.99), np = p.add(nv);
			BlockHitResult hit = mc.level.clip(new ClipContext(p, np, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
			if (hit.getType() == HitResult.Type.BLOCK) {
				Vec3 at = hit.getLocation();
				for (int k = 0; k < 8; k++) {
					double a = k * Math.PI / 4 + mc.level.getGameTime() * 0.2;
					mc.level.addParticle(LAND, at.x + Math.cos(a) * 0.35, at.y + 0.05, at.z + Math.sin(a) * 0.35, 0, 0, 0);
				}
				return;
			}
			if (i % 2 == 0 && i > 1) mc.level.addParticle(ARC, np.x, np.y, np.z, 0, 0, 0);
			p = np;
			v = nv;
		}
	}
}
