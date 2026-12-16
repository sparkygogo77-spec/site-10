package com.sparky.lanternring.nest;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

/**
 * The Queen's venom, in a vial. Hold a blade (a sword or an axe) in your main hand and the vial in the other, and use the
 * vial: the blade is coated. Each hit then poisons and does extra damage, for {@link NestSettings#VENOM_HITS} hits; the
 * blade's tooltip counts them down (the extra damage shows on it as a normal attack bonus).
 */
public class Venom extends Item {
	static final String HITS = "lanternring_venom";
	static final Identifier BONUS = LanternRing.id("venom_coat");

	public Venom(Properties properties) {
		super(properties);
	}

	public static boolean blade(ItemStack s) {
		return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES);
	}

	public static int hits(ItemStack s) {
		CustomData d = s.get(DataComponents.CUSTOM_DATA);
		return d == null ? 0 : d.copyTag().getIntOr(HITS, 0);
	}

	/** Coats a blade with fresh venom (or tops its coat up). */
	public static void coat(ItemStack blade) {
		CustomData.update(DataComponents.CUSTOM_DATA, blade, t -> t.putInt(HITS, NestSettings.VENOM_HITS.i()));
		ItemAttributeModifiers mods = strip(blade.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY));
		blade.set(DataComponents.ATTRIBUTE_MODIFIERS, mods.withModifierAdded(Attributes.ATTACK_DAMAGE,
				new AttributeModifier(BONUS, NestSettings.VENOM_DAMAGE.get(), AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND));
	}

	private static ItemAttributeModifiers strip(ItemAttributeModifiers m) {
		return new ItemAttributeModifiers(m.modifiers().stream().filter(e -> !e.modifier().id().equals(BONUS)).toList());
	}

	/** One hit's worth of venom used; the coat comes off when it runs out. */
	static void spend(ItemStack blade) {
		int left = hits(blade) - 1;
		if (left > 0) {
			CustomData.update(DataComponents.CUSTOM_DATA, blade, t -> t.putInt(HITS, left));
			return;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, blade, t -> t.remove(HITS));
		CustomData d = blade.get(DataComponents.CUSTOM_DATA);
		if (d != null && d.copyTag().isEmpty()) blade.remove(DataComponents.CUSTOM_DATA);
		blade.set(DataComponents.ATTRIBUTE_MODIFIERS, strip(blade.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack blade = player.getItemInHand(other);
		if (!blade(blade)) return InteractionResult.PASS;
		if (!level.isClientSide()) {
			coat(blade);
			if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1f, 0.7f);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8f, 1.4f);
			if (level instanceof ServerLevel server)
				server.sendParticles(new net.minecraft.core.particles.DustParticleOptions(0x7CF23A, 1f), player.getX(), player.getY() + 1.1, player.getZ(), 14, 0.3, 0.2, 0.3, 0);
			com.sparky.lanternring.WhatsNew.done(player, "nest.venom");
		}
		return InteractionResult.SUCCESS;
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getEntity() instanceof Player p && source.getDirectEntity() == p) {
				ItemStack blade = p.getMainHandItem();
				if (hits(blade) > 0 && entity.level() instanceof ServerLevel level) {
					entity.addEffect(new MobEffectInstance(MobEffects.POISON, NestSettings.VENOM_POISON.ticks(), 1), p);
					level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(0x7CF23A, 1.2f), entity.getX(), entity.getY(0.6), entity.getZ(), 8, 0.25, 0.3, 0.25, 0);
					spend(blade);
				}
			}
			return true;
		});
	}

	/** For tooltips: hits left on a coated blade. */
	public static String tooltip(ItemStack s) {
		int n = hits(s);
		return n > 0 ? String.valueOf(n) : null;
	}
}
