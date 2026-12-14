package com.sparky.lanternring.item;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.WoundRules;
import com.sparky.lanternring.wound.Wounds;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

/** 🩹 WOUNDSALL: a bandage. Held down for a second and a half it stops your bleeding and mends the worst limb; right click on an animal, a villager or a friend does it for them. */
public class BandageItem extends Item {
	public static final int TICKS = 30;
	public static final Item BANDAGE = make();

	public BandageItem(Properties p) {
		super(p);
	}

	private static Item make() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id("bandage"));
		return Registry.register(BuiltInRegistries.ITEM, key, new BandageItem(new Item.Properties().stacksTo(16).setId(key)));
	}

	public static void register() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(BANDAGE));
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.BRUSH;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return TICKS;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (Wounds.of(player).none()) return InteractionResult.PASS;
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
		if (left % 7 == 3) level.playSound(null, user.getX(), user.getY() + 1, user.getZ(), SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.7f, 1.3f);
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
		if (!level.isClientSide() && bind(user) && !(user instanceof Player p && p.isCreative())) stack.shrink(1);
		return stack;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity other, InteractionHand hand) {
		if (Wounds.of(other).none()) return InteractionResult.PASS;
		if (!player.level().isClientSide() && bind(other) && !player.isCreative()) stack.shrink(1);
		return InteractionResult.SUCCESS;
	}

	private static boolean bind(LivingEntity e) {
		if (!WoundRules.bind(e)) return false;
		e.level().playSound(null, e.getX(), e.getY() + 1, e.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1, 1.2f);
		return true;
	}
}
