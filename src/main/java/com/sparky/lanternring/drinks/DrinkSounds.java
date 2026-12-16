package com.sparky.lanternring.drinks;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** 🥤 TOOLKIT drinks: the sounds made by {@code tools/drinks_sounds.py}: each bottle's opening, a gulp, and the vending machine's parts. */
public final class DrinkSounds {
	public static final Holder<SoundEvent> OPEN_CAN = make("drink_open_can"), OPEN_CAP = make("drink_open_cap"), OPEN_SCREW = make("drink_open_screw"),
			OPEN_VIAL = make("drink_open_vial"), OPEN_CORK = make("drink_open_cork"), OPEN_CANTEEN = make("drink_open_canteen"), GULP = make("drink_gulp");
	public static final Holder<SoundEvent> COIN = make("vend_coin"), BEEP = make("vend_beep"), REFUSE = make("vend_refuse"), WHIRR = make("vend_whirr"),
			CLUNK = make("vend_clunk"), THUD = make("vend_thud"), DEPOSIT = make("vend_deposit");

	private DrinkSounds() {
	}

	private static Holder<SoundEvent> make(String id) {
		Identifier key = LanternRing.id(id);
		return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
	}

	/** Loads the class, so every id is in the registry on both sides. */
	static void register() {
	}
}
