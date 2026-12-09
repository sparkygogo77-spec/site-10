package com.sparky.lanternring.item;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A web-shooter (Pass 440, J 6 Dec: "make it its own item: webshooters"). One in the main hand: right
 * click shoots its line, left click still attacks. A second one in the off hand: left click shoots the
 * left line. The lines, the swing and the nets are WebShooters (server) and WebShooterClient.
 */
public class WebShooterItem extends Item {
	public WebShooterItem(Properties properties) {
		super(properties);
	}

	public static boolean is(ItemStack stack) {
		return stack.getItem() instanceof WebShooterItem;
	}

	/** Whether {@code player} holds one in the main hand (the right line). */
	public static boolean right(Player player) {
		return is(player.getMainHandItem());
	}

	/** Whether {@code player} holds two, so left click is the left line. */
	public static boolean pair(Player player) {
		return is(player.getMainHandItem()) && is(player.getOffhandItem());
	}

	/** Whether line {@code hand} (0 = main / right click, 1 = off hand / left click) can be shot. */
	public static boolean canShoot(Player player, int hand) {
		return hand == 0 ? right(player) : pair(player);
	}
}
