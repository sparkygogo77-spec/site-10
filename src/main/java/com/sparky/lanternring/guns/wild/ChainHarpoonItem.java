package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.ShiftKey;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * ⚡ WILDPOWERS · Chain harpoon: use fires the barbed head on its chain. With it in something, hold use to reel (them to you, or
 * you to the wall); swing your view with a hooked mob close and it flails round you; Shift + use lets go. One head out at a time.
 */
public class ChainHarpoonItem extends Item {
	public ChainHarpoonItem(Properties p) {
		super(p);
	}

	public static void registerTicks() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> Harpoon.OUT.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> {
			Harpoon out = Harpoon.OUT.remove(h.player.getUUID());
			if (out != null) out.discard();
		});
	}

	/** This player's harpoon head out, if any (server). */
	public static Harpoon out(Player p) {
		Harpoon h = Harpoon.OUT.get(p.getUUID());
		return h != null && h.isAlive() ? h : null;
	}

	@Override
	public InteractionResult use(Level level, Player p, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel sl)) {
			// The client cannot see the server's map: it starts holding (reel) and the server sorts out what that means.
			p.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		Harpoon h = out(p);
		if (h == null) {
			fire(sl, p);
			p.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (ShiftKey.held(p)) {
			h.letGo();
			return InteractionResult.SUCCESS;
		}
		p.startUsingItem(hand);
		h.reel();
		return InteractionResult.CONSUME;
	}

	/** Fires a head along the look (server). */
	public static Harpoon fire(ServerLevel level, LivingEntity p) {
		Harpoon h = new Harpoon(level, p);
		h.setPos(p.getEyePosition().add(p.getLookAngle().scale(0.6)).subtract(0, 0.2, 0));
		h.shootFromRotation(p, p.getXRot(), p.getYRot(), 0, (float) WildSettings.harpoonSpeed, 0.2f);
		level.addFreshEntity(h);
		if (p instanceof Player pl) {
			Harpoon old = Harpoon.OUT.put(pl.getUUID(), h);
			if (old != null && old != h) old.discard();
		}
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), WildSounds.HARPOON_FIRE, SoundSource.PLAYERS, 1.3f, 0.95f + level.getRandom().nextFloat() * 0.1f);
		WildFx.send(p, WildFx.HARPOON_FIRE, 8, h.position(), 1);
		if (p instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.harpoon_fire");
		return h;
	}

	@Override
	public int getUseDuration(ItemStack s, LivingEntity e) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack s) {
		return ItemUseAnimation.NONE;
	}

	@Override
	public void onUseTick(Level level, LivingEntity e, ItemStack s, int left) {
		if (level.isClientSide() || !(e instanceof Player p)) return;
		Harpoon h = out(p);
		// Held from the shot itself: no reeling until the head is in something.
		if (h != null && h.state() != Harpoon.FLYING) h.reel();
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
		tooltip.accept(Component.translatable("item.lanternring.chain_harpoon.how").withStyle(ChatFormatting.GRAY));
	}
}
