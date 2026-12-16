package com.sparky.lanternring.drinks;

import com.sparky.lanternring.WhatsNew;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * 🥤 TOOLKIT drinks: a drink in its own bottle. The drinking itself (the drink pose, gulps, the effects, the empty left in the
 * hand) is the item's consumable component; this adds the opening (each bottle its own sound, heard by everybody near, played
 * by the server) and lists the effects under the name like a potion does.
 */
public class DrinkItem extends Item {
	public final Drink drink;

	public DrinkItem(Drink drink, Properties p) {
		super(p);
		this.drink = drink;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionResult r = super.use(level, player, hand);
		if (!level.isClientSide() && r.consumesAction()) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), drink.open, SoundSource.PLAYERS, 0.9f, 0.95f + level.getRandom().nextFloat() * 0.1f);
		}
		return r;
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
		if (!level.isClientSide()) WhatsNew.done(user, "toolkit.drink");
		return super.finishUsingItem(stack, level, user);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext ctx, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		PotionContents.addPotionTooltip(drink.instances(), out, 1.0f, ctx.tickRate());
		out.accept(Component.translatable("item.lanternring." + drink.id + ".desc").withStyle(ChatFormatting.DARK_GRAY));
	}
}
