package com.sparky.lanternring.drinks;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * 🥤 TOOLKIT drinks (J, 16 Dec: "new bottle variation for minecraft that are better than the existing ones"): six bottles,
 * each its own shape and its own drink. The order is the vending machine's: slot 0 is button 1, top left behind the glass.
 */
public enum Drink {
	FIZZ_CAN("fizz_can", 0x17B8AB, 1.0f, DrinkSounds.OPEN_CAN, new Effect(MobEffects.SPEED, 90 * 20, 1)),
	LONGNECK("longneck", 0xC97A20, 0.5f, DrinkSounds.OPEN_CAP, new Effect(MobEffects.STRENGTH, 90 * 20, 0)),
	HIP_FLASK("hip_flask", 0xAEB4BC, 1.0f, DrinkSounds.OPEN_SCREW, new Effect(MobEffects.FIRE_RESISTANCE, 60 * 20, 0), new Effect(MobEffects.RESISTANCE, 60 * 20, 0)),
	GLOW_VIAL("glow_vial", 0x4DFFC3, 0.5f, DrinkSounds.OPEN_VIAL, new Effect(MobEffects.NIGHT_VISION, 180 * 20, 0), new Effect(MobEffects.GLOWING, 10 * 20, 0)),
	BULB_FLASK("bulb_flask", 0xCF1F3A, 0.5f, DrinkSounds.OPEN_CORK, new Effect(MobEffects.REGENERATION, 20 * 20, 1)),
	MOON_CANTEEN("moon_canteen", 0xE07A1F, 1.0f, DrinkSounds.OPEN_CANTEEN, new Effect(MobEffects.JUMP_BOOST, 60 * 20, 1), new Effect(MobEffects.SLOW_FALLING, 60 * 20, 0));

	/** One effect a drink gives: what, how long in ticks, and its level from 0. */
	public record Effect(Holder<MobEffect> what, int ticks, int amplifier) {
		public MobEffectInstance make() {
			return new MobEffectInstance(what, ticks, amplifier);
		}
	}

	public final String id;
	/** The drink's own colour: its button on the machine, its tray light. */
	public final int color;
	/** The lowest point of its model, in model units: where it stands on a shelf. */
	public final float base;
	public final Holder<SoundEvent> open;
	public final List<Effect> effects;

	Drink(String id, int color, float base, Holder<SoundEvent> open, Effect... effects) {
		this.id = id;
		this.color = color;
		this.base = base;
		this.open = open;
		this.effects = List.of(effects);
	}

	public List<MobEffectInstance> instances() {
		return effects.stream().map(Effect::make).toList();
	}

	public static Drink of(int slot) {
		return slot >= 0 && slot < values().length ? values()[slot] : null;
	}
}
