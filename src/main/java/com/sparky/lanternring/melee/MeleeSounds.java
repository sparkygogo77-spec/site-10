package com.sparky.lanternring.melee;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Creatures;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** 🗡 SWORDARMS: every sword, knife, guard and skinning sound (made by tools/melee_sounds.py from noise and sums, no recordings). */
public final class MeleeSounds {
	public static final SoundEvent SWING_WHOOSH = of("swing_whoosh");
	public static final SoundEvent SWING_HEAVY = of("swing_heavy");
	public static final SoundEvent HIT_FLESH = of("hit_flesh");
	public static final SoundEvent HIT_BONE = of("hit_bone");
	public static final SoundEvent HIT_METAL = of("hit_metal");
	public static final SoundEvent HIT_WOOD = of("hit_wood");
	public static final SoundEvent HIT_STONE = of("hit_stone");
	public static final SoundEvent HIT_SLIME = of("hit_slime");
	public static final SoundEvent HIT_SHELL = of("hit_shell");
	public static final SoundEvent KNIFE_OUT = of("knife_out");
	public static final SoundEvent KNIFE_STAB = of("knife_stab");
	public static final SoundEvent KNIFE_BACKSTAB = of("knife_backstab");
	public static final SoundEvent GUARD_UP = of("guard_up");
	public static final SoundEvent GUARD_BLOCK = of("guard_block");
	public static final SoundEvent PARRY = of("parry");
	public static final SoundEvent STAGGER = of("stagger");
	public static final SoundEvent SKIN_CUT = of("skin_cut");

	private MeleeSounds() {
	}

	private static SoundEvent of(String name) {
		Identifier id = LanternRing.id("melee." + name);
		ResourceKey<SoundEvent> key = ResourceKey.create(Registries.SOUND_EVENT, id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(id));
	}

	static void register() {
	}

	/** What a blade sounds like going into {@code e}: armour rings, bone cracks, a skeleton's ribs, a slime squelches. */
	public static SoundEvent hit(LivingEntity e) {
		if (!e.getItemBySlot(EquipmentSlot.CHEST).isEmpty() || !e.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && e.getRandom().nextFloat() < 0.4f) return HIT_METAL;
		return switch (Creatures.of(e).stuff()) {
			case BONE, DRY -> HIT_BONE;
			case METAL -> HIT_METAL;
			case WOOD -> HIT_WOOD;
			case STONE -> HIT_STONE;
			case SLIME -> HIT_SLIME;
			case CHITIN -> HIT_SHELL;
			case LIGHT -> HIT_METAL;
			default -> HIT_FLESH;
		};
	}
}
