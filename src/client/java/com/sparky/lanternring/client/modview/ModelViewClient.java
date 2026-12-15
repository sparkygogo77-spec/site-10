package com.sparky.lanternring.client.modview;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** 🗺 MODVIEW: key M opens the model viewer on what you look at, or on what is in your hand. */
public final class ModelViewClient {
	static KeyMapping key;

	private ModelViewClient() {
	}

	public static void register(KeyMapping.Category category) {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.model_view", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, category));
		ViewPicture.register();
		ClientTickEvents.END_CLIENT_TICK.register(ModelViewClient::tick);
	}

	private static void tick(Minecraft mc) {
		while (key.consumeClick()) if (mc.gui.screen() == null && mc.player != null) ModelViewScreen.open(mc);
	}
}
