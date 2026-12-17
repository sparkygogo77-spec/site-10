package com.sparky.lanternring.doom;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * 🎭 DOOMGAME: Doom's mask. Worn on the head (or put on with the mask key) it nano-spreads the whole suit at once:
 * hood, armour, cape and gauntlets, all or none (J, 16 Dec). The how-to is its tooltip.
 */
public class DoomMaskItem extends Item {
	public DoomMaskItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		out.accept(Component.translatable("item.lanternring.doom_mask.how1").withStyle(ChatFormatting.GREEN));
		for (int i = 2; i <= 9; i++) out.accept(Component.translatable("item.lanternring.doom_mask.how" + i).withStyle(ChatFormatting.GRAY));
	}
}
