package com.sparky.lanternring.gunplay;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * 🎯 GUNPLAY: a grenade in the hand. Hold right click: the pin comes out (a frag's and a flash's fuse runs from now: cooking) and
 * the arc it will fly is drawn ahead of you (client ThrowArc); let go to throw. Held longer, it throws a little harder, up to
 * full in half a second. A frag held past its fuse goes off in your hand. Sticky bombs and smoke start on the throw.
 */
public class GrenadeItem extends Item {
	public final int kind;
	public static final int USE = 72000;

	public GrenadeItem(int kind, Properties p) {
		super(p);
		this.kind = kind;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		if (!level.isClientSide()) level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), kind == Grenade.STICKY ? SoundEvents.SLIME_SQUISH_SMALL : SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.7f, 1.7f);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return USE;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.SPEAR;
	}

	/** Ticks a grenade has been held with its pin out. */
	public static int held(int remaining) {
		return USE - remaining;
	}

	/** How hard it leaves the hand after being held {@code ticks}: 0.75 at once, 1.3 from half a second. */
	public static double power(int ticks) {
		return 0.75 + 0.55 * Math.min(1, ticks / 10.0);
	}

	public boolean cooks() {
		return kind == Grenade.FRAG || kind == Grenade.FLASH;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
		if (!(level instanceof ServerLevel sl) || !(user instanceof ServerPlayer p) || !cooks()) return;
		int t = held(remaining);
		if (t > 0 && t % 20 == 0) level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.PLAYERS, 0.4f, 2f);
		if (t >= Grenade.FUSE[kind]) {
			// Cooked too long: it goes off where it is, in the hand.
			p.stopUsingItem();
			Grenade g = Grenade.thrown(p, kind, 1, 0);
			g.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			sl.addFreshEntity(g);
			if (!p.getAbilities().instabuild) stack.shrink(1);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
		if (!(level instanceof ServerLevel sl) || !(user instanceof ServerPlayer p)) return true;
		int t = held(remaining), fuse = cooks() ? Math.max(1, Grenade.FUSE[kind] - t) : Grenade.FUSE[kind];
		sl.addFreshEntity(Grenade.thrown(p, kind, fuse, power(t)));
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.WITCH_THROW, SoundSource.PLAYERS, 0.8f, 0.8f);
		p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (!p.getAbilities().instabuild) stack.shrink(1);
		p.getCooldowns().addCooldown(stack, 8);
		return true;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("tooltip.lanternring.grenade_" + Grenade.KINDS[kind]).withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("tooltip.lanternring.grenade_keys").withStyle(ChatFormatting.DARK_GRAY));
	}
}
