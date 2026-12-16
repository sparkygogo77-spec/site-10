package com.sparky.lanternring.powers.wild;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * ⚡ WILDPOWERS · Meteor core: a lump of star-iron, cracked and glowing. In either hand it gives you the meteor drop
 * ({@link MeteorDrop}): from high enough, hold Shift and you dive like a meteor.
 */
public class MeteorCoreItem extends Item {
	public MeteorCoreItem(Properties p) {
		super(p);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("item.lanternring.meteor_core.how").withStyle(ChatFormatting.GRAY));
	}
}
