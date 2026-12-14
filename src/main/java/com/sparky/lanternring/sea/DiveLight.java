package com.sparky.lanternring.sea;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.RingSlot;
import com.sparky.lanternring.item.PowerRingItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * How much light you carry, 0 to 15. Both sides ask: your client lights the water round you with it, and the animals of the
 * deep answer to it (an angler comes to it, a gulper runs from it).
 */
public final class DiveLight {
	private DiveLight() {
	}

	public static int level(LivingEntity e) {
		int light = Math.max(of(e.getMainHandItem()), of(e.getOffhandItem()));
		if (e instanceof Player p) {
			ItemStack ring = RingSlot.ring(p);
			if (ring.getItem() instanceof PowerRingItem && PowerRingItem.getCharge(ring) > 0) light = Math.max(light, 8);   // a charged ring is a small lamp
			if (p.getInventory().contains(s -> s.is(SeaMobs.DEEP_STAR))) light = Math.max(light, 12);
		}
		return light;
	}

	private static int of(ItemStack s) {
		if (s.isEmpty()) return 0;
		if (s.is(SeaMobs.DEEP_STAR)) return 15;
		if (s.is(ModRegistry.POWER_BATTERY_ITEM)) return 14;
		if (s.is(Items.GLOW_BERRIES) || s.is(Items.GLOW_INK_SAC)) return 7;
		return s.getItem() instanceof BlockItem b ? b.getBlock().defaultBlockState().getLightEmission() : 0;
	}
}
