package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.LanternRing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** What he still hears: the wind that thins out below him, then only his ring's hum, or his own breath without one. */
final class SpaceSound extends AbstractTickableSoundInstance {
	enum Kind {
		WIND("space_wind", 0.75f), HUM("space_hum", 0.5f), BREATH("space_breath", 0.6f);

		final String sound;
		final float most;

		Kind(String sound, float most) {
			this.sound = sound;
			this.most = most;
		}
	}

	private final Kind kind;

	SpaceSound(Kind kind, Minecraft mc) {
		super(SoundEvent.createVariableRangeEvent(LanternRing.id(kind.sound)), SoundSource.PLAYERS, mc.level.getRandom());
		this.kind = kind;
		looping = true;
		delay = 0;
		relative = true;
		attenuation = SoundInstance.Attenuation.NONE;
		volume = 0.001f;
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		if (Minecraft.getInstance().level == null || !MoonClient.flying() && volume < 0.004f) {
			stop();
			return;
		}
		float want = MoonClient.loud(kind) * kind.most;
		volume += (want - volume) * 0.12f;
		// Thinner air, thinner wind.
		if (kind == Kind.WIND) pitch = 0.7f + 0.5f * MoonClient.loud(kind);
	}
}
