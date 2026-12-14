package com.sparky.lanternring.sea;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/** The sounds of the deep (made by tools/deeplife_sounds.py; the list the game reads is assets/lanternring/sounds.json). */
public final class SeaSounds {
	/** Heard by the diver only: the weight of the water, closer the deeper you are. */
	public static final SoundEvent PRESSURE = sound("sea.pressure"), DROP = sound("sea.drop"), FAR_CALL = sound("sea.far_call"), WHISPER = sound("sea.whisper");
	public static final SoundEvent CREAK = sound("sea.creak"), SNAP = sound("sea.snap"), SLAM = sound("sea.slam"), STING = sound("sea.sting");
	public static final SoundEvent MEGALODON_NEAR = sound("sea.megalodon"), KRAKEN = sound("sea.kraken"), MOSASAUR = sound("sea.mosasaur");
	public static final SoundEvent ANGLER = sound("sea.angler"), GULPER = sound("sea.gulper"), JELLY = sound("sea.jelly"), CRAB = sound("sea.crab");
	public static final SoundEvent VENT = sound("sea.vent"), STIR = sound("sea.stir");

	private SeaSounds() {
	}

	private static SoundEvent sound(String name) {
		Identifier id = LanternRing.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	static void init() {
	}

	static @Nullable SoundEvent ambient(SeaKind k) {
		return switch (k) {
			case MEGALODON -> MEGALODON_NEAR;
			case KRAKEN -> KRAKEN;
			case GLOW_MOSASAUR -> MOSASAUR;
			case ANGLER -> ANGLER;
			case GULPER -> GULPER;
			case LIONS_MANE -> JELLY;
			case REEF_CRAB, VENT_CRAB, ISOPOD -> CRAB;
			case WRECK_CRAB -> CREAK;
			default -> null;
		};
	}

	static @Nullable SoundEvent hurt(SeaKind k) {
		return k == SeaKind.MANTA || k == SeaKind.HATCHETFISH ? net.minecraft.sounds.SoundEvents.COD_HURT : ambient(k);
	}

	static @Nullable SoundEvent of(SeaKind.Act a, SeaKind k) {
		return switch (a) {
			case LUNGE, SHAKE, GRAB, THREAT, STING -> ambient(k);
			case SETTLE -> CREAK;
			default -> null;
		};
	}
}
