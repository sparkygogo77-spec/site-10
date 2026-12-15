package com.sparky.lanternring.cities;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.city.CityBlocks;
import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.item.ConstructTools;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ItemLike;
import org.jspecify.annotations.Nullable;

/**
 * What a townsman sells. The same trade gives plain, worn things from an ordinary man and things you have never seen from a
 * great one, and the only place that difference is told is here, in the goods.
 */
final class CityTrades {
	private CityTrades() {
	}

	static void fill(Townsman who, ServerLevel level, MerchantOffers o, @Nullable Town town) {
		if (who.role().equals("stall")) {
			int n = town == null ? 0 : town.stock.getOrDefault(who.trade(), 0);
			if (n > 0) o.add(new MerchantOffer(new ItemCost(Items.EMERALD, town.price(who.trade())), counted(town.goods(who.trade()), 4), n, 1, 0));
			return;
		}
		fill(level, o, who.trade(), who.skill(), RandomSource.create(who.getUUID().getLeastSignificantBits()));
	}

	static void fill(ServerLevel level, MerchantOffers o, String trade, int s, RandomSource r) {
		switch (trade) {
			case "smith" -> smith(level, o, s, r);
			case "wizard", "cleric" -> {
				sell(o, 1, Items.GLOWSTONE_DUST, 4);
				sell(o, 2, Items.GLASS_BOTTLE, 6);
				if (s >= 1) sell(o, 5, Items.EXPERIENCE_BOTTLE, 3);
				if (s >= 2) sell(o, 9, Items.ENDER_PEARL, 4);
				if (s == 3) {
					sell(o, 6, CityBlocks.HOPE_CRYSTAL, 8);
					sell(o, 40, Items.HEART_OF_THE_SEA, 1);
					sell(o, 48, Items.ECHO_SHARD, 3);
				}
			}
			case "butcher" -> goods(o, s, Items.COOKED_PORKCHOP, Items.COOKED_BEEF, Items.COOKED_MUTTON, Items.GOLDEN_CARROT);
			case "farmer" -> goods(o, s, Items.BREAD, Items.APPLE, Items.PUMPKIN_PIE, Items.GOLDEN_APPLE);
			case "librarian" -> goods(o, s, Items.BOOK, Items.PAPER, Items.BOOKSHELF, Items.EXPERIENCE_BOTTLE);
			case "mason" -> goods(o, s, Items.STONE_BRICKS, Items.DEEPSLATE_BRICKS, CityBlocks.SKYSTONE_BRICKS, CityBlocks.HOPE_LAMP);
			case "fletcher" -> {
				sell(o, 1, Items.ARROW, 12 + s * 8);
				ItemStack bow = new ItemStack(Items.BOW);
				worn(bow, s, r);
				if (s > 0) enchant(level, bow, Enchantments.POWER, s == 3 ? 5 : s);
				if (s == 3) enchant(level, bow, Enchantments.FLAME, 1);
				sell(o, 6 + s * 9, bow);
				if (s > 1) sell(o, 4, Items.SPECTRAL_ARROW, 8);
			}
			case "shepherd" -> goods(o, s, CityStamp.state("minecraft:blue_wool").getBlock(), Items.SHEARS, Items.PAINTING, Items.LEAD);
			case "leatherworker" -> goods(o, s, Items.LEATHER, Items.LEATHER_BOOTS, Items.SADDLE, Items.NAME_TAG);
			case "cartographer" -> goods(o, s, Items.MAP, Items.COMPASS, Items.CLOCK, Items.SPYGLASS);
			case "fisherman" -> goods(o, s, Items.COOKED_COD, Items.COOKED_SALMON, Items.FISHING_ROD, Items.NAUTILUS_SHELL);
			default -> {
			}
		}
	}

	/** Poor smiths sell chipped iron. Great ones make a blade with a name's worth of work in it, and light you can hold. */
	private static void smith(ServerLevel level, MerchantOffers o, int s, RandomSource r) {
		Item[][] by = {{Items.IRON_SWORD, Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_CHESTPLATE}, {Items.IRON_SWORD, Items.IRON_PICKAXE, Items.SHIELD, Items.IRON_CHESTPLATE},
				{Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.DIAMOND_CHESTPLATE}, {Items.NETHERITE_SWORD, Items.NETHERITE_PICKAXE, Items.NETHERITE_AXE, Items.NETHERITE_CHESTPLATE}};
		for (int i = 0; i < 4; i++) {
			if (s < 3 && r.nextInt(4) == 0) continue;
			ItemStack it = new ItemStack(by[s][i]);
			worn(it, s, r);
			if (s > 0 && it.getItem() != Items.SHIELD) {
				enchant(level, it, i == 0 ? Enchantments.SHARPNESS : i == 3 ? Enchantments.PROTECTION : Enchantments.EFFICIENCY, s == 3 ? i == 3 ? 4 : 5 : s);
				if (s > 1) enchant(level, it, Enchantments.UNBREAKING, s);
				if (s == 3) enchant(level, it, Enchantments.MENDING, 1);
			}
			sell(o, new int[] {5, 10, 26, 58}[s] + i * 2, it);
		}
		if (s < 3) return;
		for (ConstructTools.Tool t : new ConstructTools.Tool[] {ConstructTools.Tool.SWORD, ConstructTools.Tool.PICKAXE}) {
			Item light = ConstructTools.item(Corps.BLUE, t);
			if (light != null) sell(o, 64, new ItemStack(light));
		}
	}

	/** An ordinary man's tools have been used. */
	private static void worn(ItemStack it, int skill, RandomSource r) {
		if (skill == 0 && it.isDamageableItem()) it.setDamageValue(it.getMaxDamage() * (20 + r.nextInt(45)) / 100);
	}

	private static void goods(MerchantOffers o, int s, ItemLike a, ItemLike b, ItemLike c, ItemLike d) {
		sell(o, 1, a, 4 + s * 2);
		sell(o, 2, b, new ItemStack(b).getMaxStackSize() > 1 ? 4 : 1);
		if (s > 0) sell(o, 6, c, 1 + (new ItemStack(c).getMaxStackSize() > 1 ? s : 0));
		if (s > 1) sell(o, 12, d, new ItemStack(d).getMaxStackSize() > 1 ? s : 1);
	}

	private static void enchant(ServerLevel level, ItemStack it, ResourceKey<Enchantment> what, int n) {
		it.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(what), n);
	}

	private static ItemStack counted(ItemStack it, int n) {
		it.setCount(Math.min(n, it.getMaxStackSize()));
		return it;
	}

	private static void sell(MerchantOffers o, int emeralds, ItemLike item, int n) {
		sell(o, emeralds, counted(new ItemStack(item), n));
	}

	private static void sell(MerchantOffers o, int emeralds, ItemStack it) {
		o.add(new MerchantOffer(new ItemCost(Items.EMERALD, Math.min(64, emeralds)), it, it.getMaxStackSize() > 1 ? 12 : 2, 0, 0));
	}

	/** The thing carried home from each stall. */
	static final Map<String, Item> GOODS = Map.of("bread", Items.BREAD, "meat", Items.COOKED_BEEF, "fish", Items.COOKED_COD, "fruit", Items.MELON_SLICE, "cloth", CityStamp.state("minecraft:blue_wool").getBlock().asItem(), "tools", Items.COPPER_INGOT, "books", Items.BOOK,
			"pots", Items.FLOWER_POT, "lamps", Items.SOUL_LANTERN, "honey", Items.HONEY_BOTTLE);
}
