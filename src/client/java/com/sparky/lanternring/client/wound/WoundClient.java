package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.client.zombies.GunInput;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.WoundNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;

/** 🩸 BULLETWOUND: ties the drawing half together: what the server says about shots and hits, a step each tick, a drawing each frame. */
public final class WoundClient {
	private static ClientLevel level;

	private WoundClient() {
	}

	public static void register() {
		GunItemRenderer.register();
		OwnWounds.register();
		ClientPlayNetworking.registerGlobalReceiver(WoundNet.Shot.TYPE, (p, ctx) -> ShotFx.shot(p));
		ClientPlayNetworking.registerGlobalReceiver(WoundNet.Stop.TYPE, (p, ctx) -> ShotFx.stop(p));
		ClientPlayNetworking.registerGlobalReceiver(WoundNet.Hole.TYPE, (p, ctx) -> {
			if (ctx.client().level != null) Holes.add(p, ctx.client().level);
		});
		ClientPlayNetworking.registerGlobalReceiver(WoundNet.BodyHit.TYPE, (p, ctx) -> {
			ClientLevel in = ctx.client().level;
			if (in == null) return;
			Drops.hit(p, in);
			if (!(in.getEntity(p.entity()) instanceof LivingEntity e)) {
				if (in.getEntity(p.entity()) != null) Gibs.crumbs(p, in.getEntity(p.entity()), 0, false);
				return;
			}
			Flinch.add(e, BodyPart.ALL[Math.floorMod(p.part(), BodyPart.ALL.length)], p.dir(), p.power());
			SwayClient.hit(e, BodyPart.ALL[Math.floorMod(p.part(), BodyPart.ALL.length)], p.dir(), p.power());
			Gibs.hit(p, e);
			if (e == ctx.client().player) OwnWounds.hit(p, ctx.client().player);
		});
		ClientTickEvents.START_CLIENT_TICK.register(GunInput::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(WoundClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(Holes::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(Drops::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(Gibs::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(ShotFx::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(com.sparky.lanternring.client.gunbench.GunLights::render);
		com.sparky.lanternring.client.gunbench.SightView.register();
		com.sparky.lanternring.gunbench.GunTuner.view = HitClient.settings;
	}

	/** Clears away what lies and flies (a new world; a test between two pictures). */
	public static void sweep() {
		BodyHoles.clear();
		Gibs.clear();
		Holes.clear();
		Drops.clear();
		CorpseClient.clear();
		ShotFx.clear();
	}

	private static void tick(Minecraft mc) {
		if (mc.level != level) {
			// Another world: nothing of the last one stays.
			level = mc.level;
			sweep();
			Flinch.clear();
			SwayClient.clear();
			GunKick.clear();
			OwnWounds.clear();
			WoundedModel.clear();
			WoundDraw.clear();
		}
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		Flinch.tick(mc.level);
		GunKick.tick(com.sparky.lanternring.client.gunbench.SightView.held(mc));
		com.sparky.lanternring.client.gunbench.GunLights.tick(mc);
		Gibs.tick(mc.level);
		Holes.tick(mc.level);
		Drops.tick(mc);
		CorpseClient.tick(mc);
		SwayClient.tick(mc.level);
		ShotFx.tick(mc);
	}
}
