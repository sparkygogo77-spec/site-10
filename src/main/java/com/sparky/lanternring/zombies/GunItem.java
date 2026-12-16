package com.sparky.lanternring.zombies;

import com.sparky.lanternring.ModComponents;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;

/**
 * 🧟 KINO: one of J's guns in the hand. As in the Builder: left click fires (hold it for an automatic), right click aims down
 * the sights, R reloads (see {@link ZombieGun}, client GunInput). Its model plays its own clips ({@link GunAnim}).
 */
public class GunItem extends Item {
	public final String id;

	public GunItem(String id, Properties properties) {
		super(properties);
		this.id = id;
	}

	/** Right click held: aiming. Nothing happens on the server but the pose. */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.NONE;
	}

	@Override
	public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
		return false;
	}

	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
		return false;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		GunSpec s = Guns.of(stack);
		return s != null && stack.getOrDefault(ModComponents.ROUNDS, 0) < com.sparky.lanternring.gunbench.GunTuner.of(stack, com.sparky.lanternring.gunbench.GunTuner.view).magazine;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		GunSpec s = Guns.of(stack);
		return s == null ? 0 : (int) Math.round(Math.min(1, stack.getOrDefault(ModComponents.ROUNDS, 0) / com.sparky.lanternring.gunbench.GunTuner.of(stack, com.sparky.lanternring.gunbench.GunTuner.view).magazine) * 13);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return 0xC8C8C8;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		GunSpec s = Guns.of(stack);
		if (s == null) return;
		s = com.sparky.lanternring.gunbench.GunTuner.of(stack, com.sparky.lanternring.gunbench.GunTuner.view);
		tooltip.accept(Component.translatable("tooltip.lanternring.gun", (int) s.magazine, (int) s.damage, (int) s.rpm_max).withStyle(ChatFormatting.GRAY));
		// 🎯 GUNPLAY: what a special gun does, and what the vacuum holds.
		if (s.special != null) tooltip.accept(Component.translatable("tooltip.lanternring.special_" + s.special).withStyle(ChatFormatting.LIGHT_PURPLE));
		if (com.sparky.lanternring.gunplay.SpecialGuns.VACUUM.equals(s.special))
			tooltip.accept(Component.translatable("message.lanternring.vacuum_tank", com.sparky.lanternring.gunplay.SpecialGuns.tankSize(stack), com.sparky.lanternring.gunplay.SpecialGuns.TANK_MAX).withStyle(ChatFormatting.GREEN));
		tooltip.accept(Component.translatable("tooltip.lanternring.gun_keys").withStyle(ChatFormatting.DARK_GRAY));
	}
}
