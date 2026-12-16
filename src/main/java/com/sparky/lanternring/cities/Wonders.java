package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.Plot.Spot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Three things only a great wizard does. Nobody announces them. */
public final class Wonders {
	private static final String TAG = "lanternring_wonder";

	private interface Act {
		/** False when it is over. */
		boolean tick(int age);

		default void end() {
		}
	}

	private static final List<Act> ACTS = new ArrayList<>();
	private static final List<Integer> AGES = new ArrayList<>();
	/** 🌐 MPSYNC: by UUID, not entity number. */
	private static final Set<java.util.UUID> LIVE = new HashSet<>();
	/** For tests: how many of each have been done. */
	public static int waves, whales, mends;

	private Wonders() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			for (int i = ACTS.size() - 1; i >= 0; i--) {
				int age = AGES.get(i);
				AGES.set(i, age + 1);
				if (ACTS.get(i).tick(age)) continue;
				ACTS.get(i).end();
				ACTS.remove(i);
				AGES.remove(i);
			}
		});
		// A world saved half way through one keeps no pieces of it.
		ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
			if (e instanceof Display && e.entityTags().contains(TAG) && !LIVE.contains(e.getUUID())) e.discard();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			ACTS.forEach(Act::end);
			ACTS.clear();
			AGES.clear();
			LIVE.clear();
		});
	}

	private static void start(Act a) {
		ACTS.add(a);
		AGES.add(0);
	}

	private static Display.BlockDisplay block(ServerLevel level, BlockState s, Vec3 at, int glide) {
		Display.BlockDisplay d = EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		d.addTag(TAG);
		LIVE.add(d.getUUID());
		d.setBlockState(s);
		d.setPosRotInterpolationDuration(glide);
		d.setViewRange(3f);
		d.setPos(at);
		level.addFreshEntity(d);
		return d;
	}

	private static void drop(Entity e) {
		LIVE.remove(e.getUUID());
		e.discard();
	}

	/** What an ordinary wizard manages. */
	static void fizzle(ServerLevel level, Townsman by) {
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, by.getX(), by.getY() + 2, by.getZ(), 5, 0.2, 0.2, 0.2, 0.02);
		level.sendParticles(ParticleTypes.SMOKE, by.getX(), by.getY() + 2, by.getZ(), 8, 0.1, 0.1, 0.1, 0.01);
		level.playSound(null, by.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.3f, 1.6f);
	}

	// ---- 1. dusk ------------------------------------------------------------------------------------------------------

	/** Light runs out from his hand along the ground and every lamp it passes takes fire, until the whole city is lit. */
	static void lampWave(Town town, Townsman by, List<Spot> lamps) {
		waves++;
		ServerLevel level = town.level;
		Vec3 from = by.position();
		List<Spot> near = new ArrayList<>(lamps);
		near.sort(Comparator.comparingDouble(s -> town.pos(s).distToCenterSqr(from)));
		level.playSound(null, by.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 3f, 0.7f);
		int[] next = {0};
		start(age -> {
			double r = age * 0.62;
			for (int i = 0; i < 26; i++) {
				double a = i * 0.2417 + age * 0.05, x = from.x + Math.cos(a) * r, z = from.z + Math.sin(a) * r;
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, town.city.y() + 1.15, z, 1, 0.1, 0.02, 0.1, 0.002);
			}
			while (next[0] < near.size() && Math.sqrt(town.pos(near.get(next[0])).distToCenterSqr(from)) < r) {
				Spot s = near.get(next[0]++);
				town.lamp(s, true);
				Vec3 c = Vec3.atCenterOf(town.pos(s));
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 14, 0.3, 0.5, 0.3, 0.03);
				level.playSound(null, town.pos(s), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.4f, 0.6f + next[0] % 8 * 0.1f);
			}
			return next[0] < near.size() && age < 400;
		});
	}

	// ---- 2. the well --------------------------------------------------------------------------------------------------

	private record Piece(Display.BlockDisplay e, double along, double up, double side) {
	}

	/** He pulls a whale of water out of the well. It swims once round over the roofs and comes down as rain. */
	static void whale(Town town, Townsman by, BlockPos well) {
		whales++;
		ServerLevel level = town.level;
		Vec3 w = Vec3.atCenterOf(well), mid = new Vec3(town.city.x(), town.city.y(), town.city.z());
		BlockState back = CityStamp.state("minecraft:blue_stained_glass"), side = CityStamp.state("minecraft:light_blue_stained_glass"), belly = CityStamp.state("minecraft:white_stained_glass"), eye = Blocks.SEA_LANTERN.defaultBlockState();
		List<Piece> body = new ArrayList<>();
		for (int a = -13; a <= 9; a++) {
			// Blunt at the head, long in the tail, then the flukes.
			double q = a > 5 ? 3.1 * Math.sqrt(Math.max(0, 1 - (a - 5) * (a - 5) / 20.0)) : 3.1 * Math.pow((a + 14) / 19.0, 0.8);
			for (int u = -3; u <= 3; u++) for (int s = -4; s <= 4; s++) {
				double o = Math.hypot(u * 1.15, s);
				boolean fluke = a <= -12 && u == 0 && Math.abs(s) <= 4 && (a == -13 || Math.abs(s) > 1), fin = a >= 2 && a <= 4 && u == -1 && Math.abs(s) == 4;
				if (!(o <= q && o > q - 1.25) && !fluke && !fin) continue;
				BlockState b = a == 6 && u == 0 && Math.abs(s) >= 2 ? eye : u <= -2 ? belly : u >= 1 || fluke ? back : side;
				body.add(new Piece(block(level, b, w, 3), a, u, s));
			}
		}
		level.playSound(null, well, SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.NEUTRAL, 5f, 0.5f);
		level.playSound(null, well, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.NEUTRAL, 3f, 0.6f);
		int loop = 620;
		double from = Math.atan2(w.z - mid.z, w.x - mid.x);
		start(new Act() {
			@Override
			public boolean tick(int age) {
				if (age > loop) return false;
				if (age % 2 != 0) return true;
				for (Piece p : body) {
					Vec3 c = path(age + p.along * 2.4), f = path(age + p.along * 2.4 + 2).subtract(c).normalize();
					Vec3 r = new Vec3(-f.z, 0, f.x).normalize(), up = r.cross(f).scale(-1);
					if (up.y < 0) up = up.scale(-1);
					double beat = Math.sin(age * 0.11 - p.along * 0.28) * (6 - p.along) * 0.09, grow = Mth.clamp((age + p.along * 2.4) / 46, 0.02, 1);
					Vec3 at = c.add(r.scale(p.side * grow)).add(up.scale(p.up * grow + beat)).subtract(0.5, 0.5, 0.5);
					p.e.setPos(at);
				}
				Vec3 tail = path(age - 32), head = path(age + 14);
				level.sendParticles(ParticleTypes.FALLING_WATER, head.x, head.y - 3, head.z, 14, 2, 0.5, 2, 0);
				level.sendParticles(ParticleTypes.SPLASH, tail.x, tail.y, tail.z, 10, 1, 1, 1, 0.1);
				if (age < 50) level.sendParticles(ParticleTypes.SPLASH, w.x, w.y + 1, w.z, 40, 1, 0.6, 1, 0.3);
				if (age % 150 == 60) level.playSound(null, BlockPos.containing(head), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.NEUTRAL, 6f, 0.45f);
				return true;
			}

			/** Straight up out of the well, then a wide turn over the roofs that rises to the spire's height. */
			private Vec3 path(double t) {
				double k = Mth.clamp((t - 40) / 120, 0, 1), s = k * k * (3 - 2 * k), a = from + Math.max(0, t - 40) * 0.0115;
				double r = Mth.lerp(s, Math.hypot(w.x - mid.x, w.z - mid.z), 33), y = t < 0 ? w.y - 2 + t * 0.1 : w.y - 2 + 27 * (1 - Math.exp(-t / 42)) + Math.sin(t * 0.02) * 3 * s;
				Vec3 turn = new Vec3(mid.x + Math.cos(a) * r, y, mid.z + Math.sin(a) * r);
				return new Vec3(Mth.lerp(s, w.x, turn.x), turn.y, Mth.lerp(s, w.z, turn.z));
			}

			@Override
			public void end() {
				for (Piece p : body) {
					Vec3 c = p.e.position();
					level.sendParticles(ParticleTypes.FALLING_WATER, c.x, c.y, c.z, 8, 1.4, 0.6, 1.4, 0);
					level.sendParticles(ParticleTypes.SPLASH, c.x, c.y, c.z, 6, 0.7, 0.4, 0.7, 0.1);
					drop(p.e);
				}
				level.playSound(null, well, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.NEUTRAL, 6f, 0.5f);
			}
		});
	}

	// ---- 3. what was broken -------------------------------------------------------------------------------------------

	private record Flying(Display.BlockDisplay e, BlockPos to, BlockState what, int lands) {
	}

	/** The blocks that were blown away get up off the ground and go back to where they were, lowest first. */
	static void mend(Town town, Townsman by, List<BlockPos> gone) {
		mends++;
		ServerLevel level = town.level;
		RandomSource r = level.getRandom();
		List<BlockPos> todo = new ArrayList<>(gone);
		todo.sort(Comparator.comparingInt(BlockPos::getY));
		List<Flying> air = new ArrayList<>();
		int[] next = {0};
		int rate = Math.max(1, todo.size() / 160);
		level.playSound(null, by.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.NEUTRAL, 3f, 0.6f);
		start(new Act() {
			@Override
			public boolean tick(int age) {
				for (int i = 0; i < rate && next[0] < todo.size(); i++) {
					BlockPos p = todo.get(next[0]++);
					BlockState s = town.built.want(p.getX(), p.getY(), p.getZ());
					if (s == null || !level.getBlockState(p).canBeReplaced()) continue;
					double a = r.nextDouble() * Math.PI * 2, q = 3 + r.nextDouble() * 5;
					Vec3 from = new Vec3(p.getX() + Math.cos(a) * q, Math.min(p.getY(), town.city.y() + 1), p.getZ() + Math.sin(a) * q);
					air.add(new Flying(block(level, s, from, 16), p, s, age + 20));
				}
				for (int i = air.size() - 1; i >= 0; i--) {
					Flying f = air.get(i);
					if (age == f.lands - 18) f.e.setPos(f.to.getX(), f.to.getY(), f.to.getZ());
					if (age < f.lands) continue;
					land(f);
					air.remove(i);
				}
				return next[0] < todo.size() || !air.isEmpty();
			}

			private void land(Flying f) {
				if (level.getBlockState(f.to).canBeReplaced()) level.setBlock(f.to, f.what, 2 | 16);
				level.sendParticles(ParticleTypes.END_ROD, f.to.getX() + 0.5, f.to.getY() + 0.5, f.to.getZ() + 0.5, 1, 0.4, 0.4, 0.4, 0.01);
				if (r.nextInt(3) == 0) level.playSound(null, f.to, f.what.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.8f + r.nextFloat() * 0.3f);
				drop(f.e);
			}

			@Override
			public void end() {
				air.forEach(this::land);
				air.clear();
			}
		});
	}
}
