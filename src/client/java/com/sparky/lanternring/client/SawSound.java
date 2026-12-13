package com.sparky.lanternring.client;

import com.sparky.lanternring.LanternRing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** 💚 GREENPOWER: the Saw's running hum, which climbs as it spins up and sinks as it winds down (it ran silent before). */
final class SawSound extends AbstractTickableSoundInstance {
	private static final SoundEvent HUM = SoundEvent.createVariableRangeEvent(LanternRing.id("lasso_hum"));

	/** The saw's speed, 0 to 1, and middle; null once it is gone. */
	private final java.util.function.Supplier<Float> speed;
	private final java.util.function.Supplier<Vec3> at;

	private SawSound(Minecraft mc, java.util.function.Supplier<Float> speed, java.util.function.Supplier<Vec3> at) {
		super(HUM, SoundSource.PLAYERS, mc.level.getRandom());
		this.speed = speed;
		this.at = at;
		this.looping = true;
		this.delay = 0;
		this.volume = 0.01f;
		this.pitch = 0.5f;
		this.attenuation = SoundInstance.Attenuation.LINEAR;
	}

	static void start(Minecraft mc, java.util.function.Supplier<Float> speed, java.util.function.Supplier<Vec3> at) {
		SawSound sound = new SawSound(mc, speed, at);
		sound.tick();
		mc.getSoundManager().play(sound);
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		Vec3 p = at.get();
		if (p == null || Minecraft.getInstance().level == null) {
			stop();
			return;
		}
		x = p.x;
		y = p.y;
		z = p.z;
		float s = speed.get();
		volume = 0.12f + 0.75f * s;
		pitch = 0.5f + 1.1f * s;
	}
}
