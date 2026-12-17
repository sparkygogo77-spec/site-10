package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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

/**
 * ⚡ WILDPOWERS · Gravity well grenade: hold use to wind up (the arm goes back, as for a trident), let go to throw; the longer you
 * held (up to a second) the further it goes. See {@link GravityGrenade} for what it does when it opens.
 */
public class GravityGrenadeItem extends Item {
	public GravityGrenadeItem(Properties p) {
		super(p);
	}

	@Override
	public InteractionResult use(Level level, Player p, InteractionHand hand) {
		p.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack s, LivingEntity e) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack s) {
		return ItemUseAnimation.TRIDENT;
	}

	@Override
	public boolean releaseUsing(ItemStack s, Level level, LivingEntity e, int left) {
		int used = getUseDuration(s, e) - left;
		if (used < 3) return false;
		if (level instanceof ServerLevel sl) {
			float power = Mth.clamp(used / 20f, 0.3f, 1f);
			throwOne(sl, e, s.copyWithCount(1), 0.7f + power * 1.1f);
			if (!(e instanceof Player p && p.isCreative())) s.shrink(1);
		}
		return true;
	}

	/** Throws one along the look at {@code speed} blocks a tick (server). */
	public static GravityGrenade throwOne(ServerLevel level, LivingEntity e, ItemStack one, float speed) {
		GravityGrenade g = new GravityGrenade(level, e, one);
		g.shootFromRotation(e, e.getXRot(), e.getYRot(), 0, speed, 0.5f);
		level.addFreshEntity(g);
		level.playSound(null, e.getX(), e.getEyeY(), e.getZ(), WildSounds.CHAIN_WHOOSH, SoundSource.PLAYERS, 0.8f, 1.4f);
		if (e instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.well_throw");
		return g;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("item.lanternring.gravity_grenade.how").withStyle(ChatFormatting.GRAY));
	}
}
