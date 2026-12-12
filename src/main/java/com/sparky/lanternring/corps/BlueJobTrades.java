package com.sparky.lanternring.corps;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.carriage.Carriages;
import com.sparky.lanternring.city.CityBlocks;
import com.sparky.lanternring.item.ConstructTools;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ItemLike;

/**
 * BLUEVILLAGE: what a Blue Lantern villager sells for its job, on top of what that job sells in any village: one
 * small thing from the start, and one worth saving for once it's a journeyman (level 3). The coachman sells what
 * he carries: road gear, a few finds from other villages, and a carriage of your own.
 */
final class BlueJobTrades {
	private BlueJobTrades() {
	}

	static void add(CorpsVillager v, MerchantOffers offers) {
		if (v.isCoachman()) {
			coachman(offers);
			return;
		}
		Holder<VillagerProfession> job = v.getVillagerData().profession();
		boolean journeyman = v.getVillagerData().level() >= 3;
		if (job.is(VillagerProfession.FARMER)) {
			sell(offers, 1, Items.HAY_BLOCK, 4);
			if (journeyman) sell(offers, 3, Items.GOLDEN_CARROT, 8);
		} else if (job.is(VillagerProfession.FISHERMAN)) {
			sell(offers, 1, Items.COOKED_SALMON, 8);
			if (journeyman) sell(offers, PotionContents.createItemStack(Items.POTION, Potions.LONG_WATER_BREATHING), 5);
		} else if (job.is(VillagerProfession.SHEPHERD)) {
			sell(offers, 1, Items.WOOL.blue(), 6);
			if (journeyman) sell(offers, 2, Items.BANNER.blue(), 1);
		} else if (job.is(VillagerProfession.FLETCHER)) {
			sell(offers, 1, Items.SPECTRAL_ARROW, 8);
			if (journeyman) sell(offers, 4, Items.SPECTRAL_ARROW, 48);
		} else if (job.is(VillagerProfession.LIBRARIAN)) {
			sell(offers, 1, Items.BOOKSHELF, 2);
			if (journeyman) sell(offers, 5, Items.EXPERIENCE_BOTTLE, 6);
		} else if (job.is(VillagerProfession.CARTOGRAPHER)) {
			sell(offers, 2, Items.SPYGLASS, 1);
			if (journeyman) sell(offers, 10, FlierHighway.HAWK_WHISTLE, 1);
		} else if (job.is(VillagerProfession.CLERIC)) {
			sell(offers, PotionContents.createItemStack(Items.POTION, Potions.LONG_REGENERATION), 4);
			if (journeyman) sell(offers, 6, Items.GOLDEN_APPLE, 1);
		} else if (job.is(VillagerProfession.ARMORER)) {
			sell(offers, 2, Items.SHIELD, 1);
			if (journeyman) sell(offers, 6, Items.DIAMOND_HORSE_ARMOR, 1);
		} else if (job.is(VillagerProfession.WEAPONSMITH)) {
			sell(offers, 1, Items.IRON_INGOT, 5);
			if (journeyman) hardLight(offers, 24, ConstructTools.Tool.SWORD);
		} else if (job.is(VillagerProfession.TOOLSMITH)) {
			sell(offers, 1, Items.LANTERN, 4);
			if (journeyman) hardLight(offers, 24, ConstructTools.Tool.PICKAXE);
		} else if (job.is(VillagerProfession.BUTCHER)) {
			sell(offers, 1, Items.COOKED_BEEF, 8);
			if (journeyman) sell(offers, 2, Items.RABBIT_STEW, 2);
		} else if (job.is(VillagerProfession.LEATHERWORKER)) {
			sell(offers, 1, Items.LEAD, 4);
			if (journeyman) sell(offers, 3, Items.SADDLE, 1);
		} else if (job.is(VillagerProfession.MASON)) {
			sell(offers, 1, CityBlocks.SKYSTONE_TILES, 12);
			if (journeyman) sell(offers, 2, CityBlocks.HOPE_INLAY, 6);
		}
	}

	private static void coachman(MerchantOffers offers) {
		sell(offers, 1, Items.HAY_BLOCK, 4);
		sell(offers, 1, Items.LEAD, 4);
		sell(offers, 2, Items.SADDLE, 1);
		sell(offers, 1, Items.NAME_TAG, 1);
		sell(offers, 2, CityBlocks.HOPE_LAMP, 4);
		sell(offers, 2, Items.BLUE_ICE, 4);
		sell(offers, 3, Items.ENDER_PEARL, 3);
		// A carriage and horse of your own.
		ItemStack own = new ItemStack(Carriages.CARRIAGE_ITEM);
		if (!has(offers, own)) offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 28), Optional.of(new ItemCost(Items.SADDLE, 1)), own, 1, 12, 0.02f));
	}

	/** One of the Blue Lantern's hard-light tools, for emeralds and a diamond to seat the light in. */
	private static void hardLight(MerchantOffers offers, int emeralds, ConstructTools.Tool tool) {
		Item item = ConstructTools.item(Corps.BLUE, tool);
		if (item == null) return;
		ItemStack result = new ItemStack(item);
		if (!has(offers, result)) offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), Optional.of(new ItemCost(Items.DIAMOND, 1)), result, 2, 15, 0.05f));
	}

	private static void sell(MerchantOffers offers, int emeralds, ItemLike item, int count) {
		sell(offers, new ItemStack(item, count), emeralds);
	}

	private static void sell(MerchantOffers offers, ItemStack result, int emeralds) {
		if (has(offers, result)) return;
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), result, 12, 4, 0.05f));
	}

	private static boolean has(MerchantOffers offers, ItemStack result) {
		for (MerchantOffer o : offers) {
			if (ItemStack.isSameItemSameComponents(o.getResult(), result) && o.getResult().getCount() == result.getCount()) return true;
		}
		return false;
	}
}
