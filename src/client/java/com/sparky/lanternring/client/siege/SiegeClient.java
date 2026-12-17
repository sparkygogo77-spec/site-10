package com.sparky.lanternring.client.siege;

import com.sparky.lanternring.client.RingShake;
import com.sparky.lanternring.client.zombies.RotwalkerRenderer;
import com.sparky.lanternring.siege.SiegeNights;
import com.sparky.lanternring.siege.SiegePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 🏰 SIEGENIGHT, client side: the four siege bodies' renderers, and the sky. The server sends each player near a siege its
 * state twice a second ({@link SiegePayload}); the sky and the horizon haze turn toward blood red by its {@code red}, eased
 * every tick so it creeps in at dusk and drains at dawn, and a blow near this player (a ram hit, a brute's slam) shakes the
 * camera by how near it was. Every player in the city sees the same sky, because each is sent the same state.
 */
public final class SiegeClient {
	private SiegeClient() {
	}

	/** The siege as this client last heard it, and the red as eased now. */
	public static volatile SiegePayload state = SiegePayload.NONE;
	private static float red, redO;

	private static final Vector3f SKY = new Vector3f(0.52f, 0.05f, 0.04f);
	private static final Vector3f FOG = new Vector3f(0.36f, 0.05f, 0.035f);

	public static void init() {
		EntityRendererRegistry.register(SiegeNights.WALKER, RotwalkerRenderer::new);
		EntityRendererRegistry.register(SiegeNights.BRUTE, SiegeBruteRenderer::new);
		EntityRendererRegistry.register(SiegeNights.RUNNER, SiegeRunnerRenderer::new);
		EntityRendererRegistry.register(SiegeNights.RAM, SiegeRamRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(SiegePayload.TYPE, (payload, context) -> {
			state = payload;
			if (payload.shake() > 0.02f) RingShake.quake(Math.min(1.2f, payload.shake()), 0f);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			state = SiegePayload.NONE;
			red = redO = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			redO = red;
			float want = client.level == null ? 0 : Mth.clamp(state.red(), 0, 1);
			// In over about four seconds, out over about eight.
			red += want > red ? Math.min(0.012f, want - red) : Math.max(-0.006f, want - red);
		});
	}

	/** How red the sky is this frame, 0 to 1. */
	public static float red(float partial) {
		return Mth.lerp(partial, redO, red);
	}

	/** Called at the end of the sky's render state: the sky and the sunset band toward red. */
	public static void sky(SkyRenderState s, float partial) {
		float k = red(partial);
		if (k <= 0.001f) return;
		if (s.skyColor != null) {
			Vector3f c = new Vector3f(s.skyColor);
			// Keep night dark: the red follows how bright the sky already is, plus a floor so a night siege still glows.
			float lum = Math.max(0.18f, (c.x + c.y + c.z) / 3f * 1.4f);
			c.lerp(new Vector3f(SKY).mul(Math.min(1.2f, lum * 1.6f)), k * 0.8f);
			s.skyColor = c;
		}
		if (s.sunriseAndSunsetColor != null) {
			Vector4f b = new Vector4f(s.sunriseAndSunsetColor);
			s.sunriseAndSunsetColor = new Vector4f(Mth.lerp(k, b.x, 0.95f), Mth.lerp(k, b.y, 0.12f), Mth.lerp(k, b.z, 0.06f), Math.max(b.w, k * 0.7f));
		}
	}

	/** Called at the end of the fog colour: the horizon haze toward a dark red. */
	public static void fog(Vector4f color, float partial) {
		float k = red(partial);
		if (k <= 0.001f) return;
		float lum = Math.max(0.2f, (color.x + color.y + color.z) / 3f * 1.5f);
		color.set(Mth.lerp(k * 0.7f, color.x, FOG.x * lum * 2.2f), Mth.lerp(k * 0.7f, color.y, FOG.y * lum * 2.2f), Mth.lerp(k * 0.7f, color.z, FOG.z * lum * 2.2f), color.w);
	}
}
