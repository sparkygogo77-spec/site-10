package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.WoundSounds;
import com.sparky.lanternring.zombies.GunSpec;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 🩸 BULLETWOUND: what a shot sounds like where it was fired: the gun's crack, then what the place answers. Rays from the
 * shooter say how open it is there, and the small room, the hall and the open air are mixed by that. From far off the crack
 * is late and soft and the rolling tail is most of what you hear; under water only a dull thump is left.
 */
public final class GunSounds {
	private static final int RAYS = 24;
	private static final double REACH = 40;
	/** Blocks a tick sound travels (343 metres a second). */
	private static final double SOUND = 17.15;
	/** Tails sounding at once: holding the trigger would fill every sound channel with them. */
	private static final int TAILS = 10;

	/** How much of each place's answer a spot gives, together 1. */
	public record Space(float room, float hall, float outdoors) {
	}

	private static final Vec3[] WAYS = new Vec3[RAYS];
	private static final ArrayDeque<SimpleSoundInstance> RINGING = new ArrayDeque<>();
	private static Vec3 askedAt = Vec3.ZERO;
	private static Level askedIn;
	private static long askedWhen;
	private static Space answer = new Space(0, 0, 1);

	static {
		// Evenly round and up: the floor is always there and says nothing about the room.
		for (int i = 0; i < RAYS; i++) {
			double y = -0.15 + 1.12 * i / (RAYS - 1), r = Math.sqrt(Math.max(0, 1 - y * y)), a = i * 2.399963;
			WAYS[i] = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r).normalize();
		}
	}

	private GunSounds() {
	}

	public static void shot(WoundNet.Shot s) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		// 🔧 What is on its muzzle changes what it sounds like.
		var held = com.sparky.lanternring.client.gunbench.GunClient.of(mc.level.getEntity(s.shooter()), s.gun());
		fire(mc, held == null ? null : held.spec(), s.from(), mc.level.getEntity(s.shooter()));
	}

	/** 🔧 GUNBENCH: the same shot fired on the bench's screen: heard where you stand, with what the place answers. */
	public static void bench(GunSpec gun) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.player != null) fire(mc, gun, mc.player.getEyePosition().add(mc.player.getLookAngle()), mc.player);
	}

	private static void fire(Minecraft mc, GunSpec gun, Vec3 at, Entity shooter) {
		String kind = gun == null ? "pistol" : gun.sound;
		float loud = gun == null ? 1 : (float) Math.sqrt(Mth.clamp(gun.sound_volume, 0.05, 1.5));
		float quiet = kind.equals("silenced") ? 0.3f : kind.equals("silenced_heavy") ? 0.45f : 1;
		Vec3 ear = mc.player.getEyePosition();
		double far = at.distanceTo(ear);
		int late = (int) (far / SOUND);
		float wobble = (0.965f + mc.level.getRandom().nextFloat() * 0.07f) * (gun == null ? 1 : (float) gun.pitch);
		if (mc.player.isUnderWater() || mc.level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER)) {
			play(mc, WoundSounds.WATER, at, 0.9f * loud * Math.max(quiet, 0.5f), 0.85f * wobble, late);
			return;
		}
		float away = (float) Mth.clamp((far - 12) / 70, 0, 1);
		play(mc, WoundSounds.crack(kind), at, loud * (1 - 0.6f * away), wobble * (1 - 0.1f * away), late);
		Space here = space(mc.level, shooter == null ? at : shooter.getEyePosition());
		float tail = loud * quiet * (0.42f + 0.55f * away);
		// The walls of a room answer at once; a hall and the open a moment later.
		tail(mc, WoundSounds.ROOM, at, tail * here.room, wobble, late);
		tail(mc, WoundSounds.HALL, at, tail * here.hall, wobble, late + 1);
		tail(mc, WoundSounds.OUTDOORS, at, tail * here.outdoors, wobble * (1 - 0.08f * away), late + 1);
	}

	/** A brass case on the floor. */
	public static void caseLands(Vec3 at) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.getEyePosition().distanceToSqr(at) > 144) return;
		play(mc, WoundSounds.CASE, at, 0.35f, 0.94f + mc.level.getRandom().nextFloat() * 0.16f, 0);
	}

	/** How open it is round a point: how many rays get away, and how far off the walls the others meet are. */
	public static Space space(Level level, Vec3 at) {
		long now = level.getGameTime();
		if (level == askedIn && Math.abs(now - askedWhen) < 10 && askedAt.distanceToSqr(at) < 1) return answer;
		int out = 0;
		double sum = 0;
		for (Vec3 way : WAYS) {
			BlockHitResult hit = level.clip(new ClipContext(at, at.add(way.scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS) out++;
			else sum += hit.getLocation().distanceTo(at);
		}
		float open = smooth(0.1f, 0.5f, out / (float) RAYS), wide = out == RAYS ? 1 : smooth(4, 12, (float) (sum / (RAYS - out)));
		askedAt = at;
		askedIn = level;
		askedWhen = now;
		return answer = new Space((1 - open) * (1 - wide), (1 - open) * wide, open);
	}

	private static float smooth(float from, float to, float v) {
		float k = Mth.clamp((v - from) / (to - from), 0, 1);
		return k * k * (3 - 2 * k);
	}

	private static void tail(Minecraft mc, SoundEvent what, Vec3 at, float volume, float pitch, int late) {
		if (volume < 0.04f) return;
		while (RINGING.size() >= TAILS) mc.getSoundManager().stop(RINGING.poll());
		RINGING.add(play(mc, what, at, volume, pitch, late));
	}

	private static SimpleSoundInstance play(Minecraft mc, SoundEvent what, Vec3 at, float volume, float pitch, int late) {
		SimpleSoundInstance s = new SimpleSoundInstance(what, SoundSource.PLAYERS, volume, pitch, net.minecraft.util.RandomSource.create(), at.x, at.y, at.z);
		if (late > 0) mc.getSoundManager().playDelayed(s, late);
		else mc.getSoundManager().play(s);
		return s;
	}
}
