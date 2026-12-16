package com.sparky.lanternring.client.melee;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.melee.Melee;
import com.sparky.lanternring.melee.MeleeSettings;
import com.sparky.lanternring.melee.MeleeState;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.phys.HitResult;

/**
 * 🗡 SWORDARMS, client: the quick knife key (Y; Controls), the guard (use held with a sword, not while looking at a body to
 * skin), the server's numbers, the swing trails, and the feel of each of your own moves.
 */
public final class MeleeClient {
	public static KeyMapping knifeKey;
	private static boolean guardSent;
	private static int seq;
	private static long lastMoveAt = -1;
	private static int lastMove;

	private MeleeClient() {
	}

	public static void register(KeyMapping.Category category) {
		knifeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.quick_knife", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, category));
		ClientPlayNetworking.registerGlobalReceiver(MeleeSettings.Payload.TYPE, (m, ctx) -> MeleeSettings.CLIENT.read(m.json()));
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			MeleeSettings.CLIENT.reset();
			guardSent = false;
		});
		ClientTickEvents.END_CLIENT_TICK.register(MeleeClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(SwingTrails::render);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return;
		boolean sword = p.getMainHandItem().is(ItemTags.SWORDS);
		// Guard: raised by holding use with a sword; looking at a body (to skin it) or a block to use, it stays down.
		boolean want = sword && mc.gui.screen() == null && mc.options.keyUse.isDown() && (guardSent || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.ENTITY);
		if (want != guardSent && ClientPlayNetworking.canSend(Melee.GuardInput.TYPE)) {
			ClientPlayNetworking.send(new Melee.GuardInput(want));
			guardSent = want;
		}
		while (knifeKey.consumeClick()) {
			if (MeleeSettings.CLIENT.get(MeleeSettings.QUICK_KNIFE) < 0.5 || com.sparky.lanternring.zombies.Guns.of(p.getMainHandItem()) == null) continue;
			long now = mc.level.getGameTime();
			if (now - MeleeFirstPerson.localKnife < MeleeSettings.CLIENT.get(MeleeSettings.KNIFE_COOLDOWN)) continue;
			MeleeFirstPerson.localKnife = now;
			if (ClientPlayNetworking.canSend(Melee.KnifeInput.TYPE)) ClientPlayNetworking.send(new Melee.KnifeInput(++seq));
		}
		// The feel of each new move of your own (never the aim: these only shake and roll the view, and settle back).
		MeleeState s = MeleeState.of(p);
		if (s.moveAt() != lastMoveAt || s.move() != lastMove) {
			lastMoveAt = s.moveAt();
			lastMove = s.move();
			if (mc.level.getGameTime() - s.moveAt() < 4) switch (s.move()) {
				case MeleeState.SWING_RL, MeleeState.SWING_LR -> Feel.post("sword_hit", 0.8f);
				case MeleeState.OVERHEAD -> Feel.post("sword_hit_heavy", 1f);
				case MeleeState.KNIFE -> Feel.post("knife_stab", 0.8f);
				case MeleeState.KNIFE_BACK -> Feel.post("knife_stab", 1.2f);
				case MeleeState.PARRY -> Feel.post("sword_parry", 1f);
				case MeleeState.BLOCKED -> Feel.post("sword_block", 0.9f);
				case MeleeState.STAGGER -> Feel.post("sword_stagger", 1f);
				default -> {
				}
			}
		}
	}
}
