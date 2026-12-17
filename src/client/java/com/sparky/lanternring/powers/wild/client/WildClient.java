package com.sparky.lanternring.powers.wild.client;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS, client: the renderers, the moments the server sends (kept for the hand motion, the arm poses and the tumbles of
 * thrown bodies) and the feel of each one in your own view: the rail's narrowing charge and its kick, the harpoon's jolt and the
 * reel's strain, the meteor's roaring dive and the landing's shake (felt by everyone near), the well's pull and its burst, and a
 * spike or a flung body going past you like a car.
 */
public final class WildClient {
	private WildClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Wild.RAIL_SPIKE_ENTITY, WildRenderers.Spike::new);
		EntityRendererRegistry.register(Wild.HARPOON, WildRenderers.Hook::new);
		EntityRendererRegistry.register(Wild.GRAVITY_GRENADE, WildRenderers.Grenade::new);
		ClientPlayNetworking.registerGlobalReceiver(WildFx.Payload.TYPE, (m, ctx) -> {
			Minecraft mc = ctx.client();
			if (mc.level == null) return;
			Vec3 at = new Vec3(m.x(), m.y(), m.z());
			WildFx.Moment moment = new WildFx.Moment(m.kind(), mc.level.getGameTime(), m.ticks(), at, m.k());
			if (m.kind() == WildFx.TUMBLE) WildFx.TUMBLES.put(m.entity(), moment);
			else if (m.entity() >= 0) WildFx.HANDS.put(m.entity(), moment);
			if (mc.player == null) return;
			boolean me = m.entity() == mc.player.getId();
			float k = Math.max(0.05f, m.k());
			switch (m.kind()) {
				case WildFx.RAIL_CHARGE -> {
					if (me) Feel.post("rail_charge", 1f);
				}
				case WildFx.RAIL_FIRE -> {
					if (me) Feel.post("rail_fire", k);
				}
				case WildFx.RAIL_FIZZLE -> {
					if (me) Feel.post("rail_fizzle", 0.6f);
				}
				case WildFx.PINNED -> {
					if (me) Feel.post("rail_pinned", 1f, at);
				}
				case WildFx.NEAR_MISS -> {
					if (me) Feel.post("near_miss", k, at);
				}
				case WildFx.HARPOON_FIRE -> {
					if (me) Feel.post("harpoon_fire", 1f);
				}
				case WildFx.HARPOON_HOOK -> {
					if (me) Feel.post("harpoon_hook", k, at);
				}
				case WildFx.HARPOON_REEL -> {
					if (me) Feel.post("harpoon_reel", 0.7f);
				}
				case WildFx.HARPOON_FLAIL -> {
					if (me) Feel.post("harpoon_flail", k);
				}
				case WildFx.METEOR_DIVE -> {
					if (me) Feel.post("meteor_dive", k);
				}
				case WildFx.METEOR_LAND -> {
					if (me || m.entity() < 0) {
						double d = m.entity() < 0 ? mc.player.position().distanceTo(at) : 0;
						float near = (float) Math.max(0, 1 - d / 60);
						Feel.post("meteor_land", me ? k : k * near, at);
					}
				}
				case WildFx.WELL_PULL -> Feel.post("well_pull", 0.3f + 0.7f * k, at);
				case WildFx.WELL_BURST -> {
					double d = mc.player.position().distanceTo(at);
					Feel.post("well_burst", (float) Math.max(0.1, 1 - d / 30), at);
				}
				case WildFx.TUMBLE -> {
					if (me) Feel.post("body_thrown", Math.min(1f, k / 40f));
				}
				default -> {
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				WildFx.HANDS.clear();
				WildFx.TUMBLES.clear();
				return;
			}
			if (mc.level.getGameTime() % 200 == 0) {
				long now = mc.level.getGameTime();
				WildFx.HANDS.values().removeIf(x -> now - x.at() > 400);
				WildFx.TUMBLES.values().removeIf(x -> now - x.at() > x.ticks() + 20);
			}
		});
	}
}
