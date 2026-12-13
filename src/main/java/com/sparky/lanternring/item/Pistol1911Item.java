package com.sparky.lanternring.item;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.RingTuning;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The 1911 (J, 2026-10-13: "I'd even like a nice 1911 added as a new item"). Left-click fires a
 * hitscan .45 round with a muzzle flash, right-click held aims, as in the Builder; the magazine holds {@link #MAGAZINE}.
 * R reloads (RingTuning.PISTOL_RELOAD), and an empty magazine reloads on the next pull.
 * The model is J's, from Blender (gun1911b B, rated 8): client GunModelRenderer and GunFirstPerson.
 */
public class Pistol1911Item extends Item {
	/** 🧟 ZOMBIEMOD: 8, as 🔫 GUN1911's card has it (zombies.json start_gun.magazine). */
	public static final int MAGAZINE = 8;
	static final double RANGE = 64;
	static final float DAMAGE = 8f;
	/** Ticks between shots (semi-automatic). */
	static final int REFIRE = 4;
	private static final DustParticleOptions TRACE = new DustParticleOptions(0xFFE9A0, 0.5f);

	public Pistol1911Item(Properties properties) {
		super(properties);
	}

	/** 🔧 GUNBENCH: how many the magazine on it holds. */
	public static int magazine(ItemStack stack) {
		var s = com.sparky.lanternring.gunbench.GunTuner.of(stack, com.sparky.lanternring.gunbench.GunTuner.view);
		return s == null ? MAGAZINE : s.magazine(false);
	}

	public static int rounds(ItemStack stack) {
		return Mth.clamp(stack.getOrDefault(ModComponents.ROUNDS, MAGAZINE), 0, magazine(stack));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		// 🧟 KINO: as in the Builder, left click fires (client GunInput) and right click held aims down the sights.
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
		return net.minecraft.world.item.ItemUseAnimation.NONE;
	}

	@Override
	public boolean canDestroyBlock(ItemStack stack, net.minecraft.world.level.block.state.BlockState state, Level level, net.minecraft.core.BlockPos pos, LivingEntity user) {
		return false;
	}

	/** R: reloads, in a zombies game or out of one (ZombieGun). */
	public static void reload(Player player, ItemStack stack) {
		if (player instanceof ServerPlayer p) com.sparky.lanternring.zombies.ZombieGun.reloadHeld(p);
	}

	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
		// A round fired is still the same gun in the same hand: no lowering and raising it again.
		return false;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return rounds(stack) < magazine(stack);
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Math.round(13f * rounds(stack) / magazine(stack));
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return 0xC8C8C8;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("message.lanternring.pistol_rounds", rounds(stack), magazine(stack)).withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("item.lanternring.pistol_1911.desc").withStyle(ChatFormatting.DARK_GRAY));
	}
}
