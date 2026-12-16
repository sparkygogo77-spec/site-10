package com.sparky.lanternring.client.drinks;

import com.sparky.lanternring.drinks.Drinks;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

/** 🥤 TOOLKIT drinks, client side: the vending machine's renderer. Everything else (sounds, stock, the sale) comes from the server. */
public final class DrinksClient {
	private DrinksClient() {
	}

	public static void register() {
		BlockEntityRenderers.register(Drinks.VENDING_ENTITY, VendingRenderer::new);
	}
}
