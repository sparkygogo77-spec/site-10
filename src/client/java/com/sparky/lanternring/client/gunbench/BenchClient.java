package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.gunbench.BenchNet;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * 🔧 GUNBENCH: the bench's keys (B the gun in hand on the bench's screen, N its lamp and laser), its screen and how the block draws its gun.
 * 🧪 GUNLAB: B is now the lab of whatever is in hand ({@link com.sparky.lanternring.client.gunlab.LabScreen}); the bench is a group in it.
 */
public final class BenchClient {
	static KeyMapping open, dark;

	private BenchClient() {
	}

	public static void register(KeyMapping.Category category) {
		open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.gun_bench", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, category));
		dark = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.gun_light", InputConstants.Type.KEYBOARD, InputConstants.KEY_N, category));
		ClientPlayNetworking.registerGlobalReceiver(BenchNet.Open.TYPE, (p, context) -> context.client().setScreenAndShow(new BenchScreen(p.pos(), false)));
		ClientTickEvents.END_CLIENT_TICK.register(BenchClient::tick);
		GunView.register();
		BenchRenderer.register();
		com.sparky.lanternring.client.gunlab.LabBadge.register();
	}

	private static void tick(Minecraft mc) {
		while (open.consumeClick()) {
			if (mc.player == null || mc.gui.screen() != null) continue;
			com.sparky.lanternring.client.gunlab.LabScreen.open(mc);
		}
		while (dark.consumeClick()) if (mc.player != null && mc.gui.screen() == null) lamp(mc);
	}

	/** B, for the lab to shut on it. */
	public static KeyMapping openKey() {
		return open;
	}

	private static void lamp(Minecraft mc) {
		ItemStack gun = mc.player.getMainHandItem();
		if (Guns.of(gun) == null) return;
		GunBuild b = GunBuild.of(gun);
		if (GunParts.byId(b.parts().getOrDefault("light", "")) == null && GunParts.byId(b.parts().getOrDefault("laser", "")) == null) {
			mc.player.sendOverlayMessage(Component.translatable("message.lanternring.gun_no_light"));
			return;
		}
		if (!ClientPlayNetworking.canSend(BenchNet.Act.TYPE)) return;
		ClientPlayNetworking.send(new BenchNet.Act(BlockPos.ZERO, true, "dark", Boolean.toString(!b.dark())));
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, b.dark() ? 1.8f : 1.4f, 0.4f));
	}
}
