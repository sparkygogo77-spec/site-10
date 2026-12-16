package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.WhatsNew;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 🪚 TOOLKIT: the chainsaw's fuel. Four fills to a can (its bar). Use it with the chainsaw in the other hand, or sneak + use the
 * chainsaw with the can in the other hand: the tank fills with a glug. An empty can is filled again at a crafting table with two
 * coal or charcoal.
 */
public class FuelCanItem extends Item {
	public FuelCanItem(Properties p) {
		super(p);
	}

	@Override
	public InteractionResult use(Level level, Player p, InteractionHand hand) {
		ItemStack can = p.getItemInHand(hand);
		ItemStack saw = p.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		if (!(saw.getItem() instanceof ChainsawItem)) return InteractionResult.PASS;
		if (!level.isClientSide()) fill(p, saw, can);
		return InteractionResult.SUCCESS;
	}

	/** Fills the saw from the can (server). */
	public static void fill(Player p, ItemStack saw, ItemStack can) {
		if (ChainsawItem.fuel(saw) >= ChainsawItem.TANK) {
			p.sendOverlayMessage(Component.translatable("item.lanternring.chainsaw.full"));
			return;
		}
		saw.set(Toolkit.SAW_FUEL, ChainsawItem.TANK);
		p.level().playSound(null, p.getX(), p.getEyeY() - 0.3, p.getZ(), ToolSounds.FUEL_POUR, SoundSource.PLAYERS, 1f, 1f);
		p.getCooldowns().addCooldown(can, 24);
		if (!p.getAbilities().instabuild) {
			InteractionHand h = p.getMainHandItem() == can ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			can.hurtAndBreak(1, p, h);
		}
		if (p instanceof ServerPlayer sp) WhatsNew.done(sp, "toolkit.chainsaw_fuel");
	}
}
