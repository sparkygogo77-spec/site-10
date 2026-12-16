package com.sparky.lanternring.client;

import com.sparky.lanternring.speed.SpeedNumbers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * ⚡ SUPERSPEED's sounds, for the runner: wind that rises with the speed (the elytra's wind, louder and higher the faster;
 * {@code wind} slider), the lightning streak's crackle, the world sliding into and out of time-slow, the skid, the slap
 * onto a wall, and a thud when you hit what you cannot run through. Sounds of the slowed world play lower
 * (SoundEngineSpeedMixin, {@link #worldPitch}).
 */
public final class SpeedSounds {
	private static Wind wind;
	private static int crackle;
	private static float slowPitch = 1f;

	private SpeedSounds() {
	}

	/** The wind round your ears: follows you, louder and higher with the run. */
	static final class Wind extends AbstractTickableSoundInstance {
		private final LocalPlayer player;

		Wind(LocalPlayer player) {
			super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.player = player;
			this.looping = true;
			this.delay = 0;
			this.volume = 0.01f;
			this.relative = true;
		}

		@Override
		public void tick() {
			if (player.isRemoved() || Minecraft.getInstance().player != player) {
				stop();
				return;
			}
			double bps = SuperSpeedClient.measured();
			float k = (float) Mth.clamp((bps - 8) / 45, 0, 1) * (float) (SuperSpeedClient.num(SpeedNumbers.WIND) / 100);
			volume = Mth.lerp(0.25f, volume, Math.min(1.6f, k * 1.2f));
			pitch = 0.75f + (float) Mth.clamp(bps / 90, 0, 0.7);
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}
	}

	/** True for this file's own sounds: the slowed world does not lower them. */
	static boolean ours(SoundInstance s) {
		return s instanceof Wind;
	}

	static void tick(Minecraft mc, LocalPlayer p) {
		boolean running = SuperSpeedClient.speed() > 8;
		if (running && (wind == null || wind.isStopped())) {
			wind = new Wind(p);
			mc.getSoundManager().play(wind);
		}
		// Lightning: a crackle now and then, more at the top.
		double share = SuperSpeedClient.share();
		float bolt = (float) (SuperSpeedClient.num(SpeedNumbers.LIGHTNING) / 100);
		if (running && bolt > 0 && share > 0.3 && --crackle <= 0) {
			crackle = 4 + p.getRandom().nextInt((int) Math.round(14 - 9 * share));
			play(p, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.06f + 0.1f * bolt * (float) share, 1.6f + p.getRandom().nextFloat() * 0.4f);
		}
		// The world's sounds go low as it slows (a little, so it is felt, not muddy).
		int period = SuperSpeedClient.period();
		float goal = period <= 1 ? 1f : Math.max(0.55f, 1f - 0.12f * (period - 1));
		slowPitch += (goal - slowPitch) * 0.1f;
	}

	/** SoundEngineSpeedMixin: what the slowed world's sounds play at (1 = as normal). */
	public static float worldPitch(SoundInstance s) {
		return ours(s) || slowPitch > 0.995f ? 1f : slowPitch;
	}

	private static void play(LocalPlayer p, SoundEvent sound, float volume, float pitch) {
		p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
	}

	static void on(LocalPlayer p, boolean on) {
		play(p, on ? SoundEvents.BREEZE_JUMP : SoundEvents.BREEZE_LAND, 0.6f, on ? 1.4f : 0.9f);
	}

	static void feel(LocalPlayer p) {
		play(p, SoundEvents.AMETHYST_BLOCK_CHIME, 0.9f, 1.4f);
	}

	static void skid(LocalPlayer p, double bps) {
		play(p, SoundEvents.GRAVEL_BREAK, (float) Math.min(1, 0.4 + bps / 60), 0.7f);
		play(p, SoundEvents.BREEZE_SLIDE, 0.6f, 0.8f);
	}

	static void wall(LocalPlayer p) {
		play(p, SoundEvents.STONE_STEP, 0.9f, 0.7f);
		play(p, SoundEvents.BREEZE_JUMP, 0.5f, 0.8f);
	}

	static void bump(LocalPlayer p, double bps) {
		play(p, SoundEvents.PLAYER_ATTACK_KNOCKBACK, (float) Math.min(1, 0.3 + bps / 60), 0.6f);
	}

	static void slow(LocalPlayer p, boolean in) {
		play(p, in ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE, 0.5f, in ? 0.6f : 0.9f);
	}

	static void hit(LocalPlayer p, double bps) {
		play(p, SoundEvents.MACE_SMASH_GROUND, (float) Math.min(1, 0.4 + bps / 60), 1.2f);
	}

	static RandomSource random() {
		return RandomSource.create();
	}
}
