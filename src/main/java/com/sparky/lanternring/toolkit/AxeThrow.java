package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.WhatsNew;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 🪚 TOOLKIT: throwing an axe. Hold use with an axe in the main hand (not on a block it can strip): the arm goes back over the
 * shoulder (the game's spear pose, seen by everyone); let go after a moment and it flies, spinning, faster the longer it was
 * held (full at one second). It leaves your hand (in creative a copy flies and cannot be picked up).
 */
public final class AxeThrow {
	/** The use time an axe allows (long: you hold it as long as you like). */
	public static final int HOLD = 72000;
	/** Held this long at least before it flies; full speed at {@link #FULL}. */
	public static final int LEAST = 7, FULL = 20;

	private AxeThrow() {
	}

	public static boolean isAxe(ItemStack s) {
		return !s.isEmpty() && s.is(ItemTags.AXES);
	}

	public static boolean canThrow(Player p, InteractionHand hand, ItemStack s) {
		return hand == InteractionHand.MAIN_HAND && isAxe(s) && !p.isSpectator() && !AxeChops.stuck(p);
	}

	/** Let go after {@code HOLD - timeLeft} ticks: throws it (server) when held long enough. */
	public static boolean release(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
		int held = HOLD - timeLeft;
		if (held < LEAST || !(entity instanceof Player p)) return false;
		if (level.isClientSide()) return true;
		float k = Math.min(1f, held / (float) FULL);
		ThrownAxe axe = new ThrownAxe(level, p, stack.copyWithCount(1));
		axe.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 1.1f + 1.4f * k, 0.8f);
		axe.setBaseDamage(0);
		if (p.getAbilities().instabuild) axe.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		else {
			stack.hurtAndBreak(1, p, InteractionHand.MAIN_HAND);
			if (!stack.isEmpty()) {
				axe.setPickup(stack.copyWithCount(1));
				p.getInventory().removeItem(stack);
			} else axe.pickup = AbstractArrow.Pickup.DISALLOWED;
		}
		level.addFreshEntity(axe);
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), ToolSounds.AXE_WHOOSH, SoundSource.PLAYERS, 1f, 0.8f + 0.2f * k);
		if (p instanceof ServerPlayer sp) {
			ToolFx.send(sp, ToolFx.AXE_SWING, 0, sp.getEyePosition());
			WhatsNew.done(sp, "toolkit.axe_throw_start");
		}
		return true;
	}
}
