package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonPlaces.Kind;
import com.sparky.lanternring.moon.life.MoonPlaces.Place;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Notices who comes near which place: marks it found, and lets out what lives there. */
public final class MoonDwellers {
	private static final long NEVER = Long.MAX_VALUE;
	/** A nest is taken over by another borer after two hours of play. */
	private static final long NEST_EMPTY = 144000;

	private MoonDwellers() {
	}

	static void register() {
		// A vault opened wakes whatever guards it.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && MoonWorld.is(level) && level.getBlockState(hit.getBlockPos()).is(Blocks.CHEST)) {
				for (MoonSentinel s : server.getEntitiesOfClass(MoonSentinel.class, new AABB(hit.getBlockPos()).inflate(14))) s.disturb(player);
			}
			return InteractionResult.PASS;
		});
	}

	/** Every second, for everybody on the moon. */
	static void tick(MinecraftServer server, ServerLevel moon, ServerPlayer p) {
		if (p.isSpectator() || MoonTrips.travelling(p)) return;
		MoonLifeSave save = MoonLifeSave.get(server);
		for (Place place : MoonPlaces.near(p.getX(), p.getZ(), 200)) {
			if (place.found(p.getX(), p.getY(), p.getZ())) found(save, p, place);
			if (MoonSettings.LIFE.on() && place.far(p.getX(), p.getZ()) < 64 && loaded(moon, place)) stir(save, moon, place);
		}
	}

	private static void found(MoonLifeSave save, ServerPlayer p, Place place) {
		MoonLifeSave.Crew me = MoonBase.join(save, p);
		if (me.found.contains(place.id())) return;
		me.found.add(place.id());
		save.setDirty();
		long same = me.found.stream().filter(f -> f.startsWith(place.kind().name().toLowerCase(java.util.Locale.ROOT) + " ")).count();
		p.sendOverlayMessage(Component.literal("You found " + place.kind().name + (place.kind().single() || same < 2 ? "" : " (number " + same + ")")).withStyle(ChatFormatting.AQUA));
		p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.1f);
		p.giveExperiencePoints(place.kind().single() ? 60 : 12);
		WhatsNew.done(p, "moon.found");
		WhatsNew.done(p, "moon.found." + place.kind().name().toLowerCase(java.util.Locale.ROOT));
		LanternRing.LOGGER.info("{} found {}", p.getPlainTextName(), place.id());
	}

	private static boolean loaded(ServerLevel moon, Place p) {
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (moon.getChunkSource().getChunkNow((p.x() >> 4) + x, (p.z() >> 4) + z) == null) return false;
		return true;
	}

	private static void stir(MoonLifeSave save, ServerLevel moon, Place p) {
		if (moon.getGameTime() < save.stirred.getOrDefault(p.id(), 0L)) return;
		boolean peace = moon.getDifficulty() == Difficulty.PEACEFUL;
		switch (p.kind()) {
			case NEST -> {
				if (peace) return;
				TubeBorer b = MoonMobs.BORER.create(moon, EntitySpawnReason.STRUCTURE);
				if (b == null) return;
				b.settle(new Vec3(p.x() + 0.5, p.y(), p.z() + 0.5));
				moon.addFreshEntity(b);
			}
			case TEMPLE -> {
				for (int[] g : MoonPlaces.guards()) guard(moon, p.x() + g[0], p.y() + g[1], p.z() + g[2], g[3]);
			}
			case RUIN -> {
				if ((p.seed() & 1) == 0) guard(moon, p.x(), p.y(), p.z() - 4, 180);
				else if (!peace) for (int i = 0; i < 2; i++) boulder(moon, p, 6);
			}
			case STAR -> {
				if (!peace && p.r() > 26) boulder(moon, p, 12);
			}
			case GARDEN -> herd(moon, MoonMobs.SHELLBACK, p, 4, p.r() * 0.3);
			case HOLLOW -> herd(moon, MoonMobs.HOPPER, p, 6, p.r() * 0.4);
			default -> {
			}
		}
		save.stirred.put(p.id(), NEVER);
		save.setDirty();
	}

	private static void guard(ServerLevel moon, int x, int y, int z, float yaw) {
		MoonSentinel s = MoonMobs.SENTINEL.create(moon, EntitySpawnReason.STRUCTURE);
		if (s == null) return;
		s.snapTo(x + 0.5, y, z + 0.5, yaw, 0);
		s.yBodyRot = s.yHeadRot = yaw;
		moon.addFreshEntity(s);
	}

	/** A stalker that already lies there, one more boulder. */
	private static void boulder(ServerLevel moon, Place p, int wide) {
		RilleStalker s = MoonMobs.STALKER.create(moon, EntitySpawnReason.STRUCTURE);
		if (s == null || !set(moon, s, p, wide)) return;
		s.setPersistenceRequired();
		s.lieDown();
	}

	private static <T extends Mob> void herd(ServerLevel moon, EntityType<T> type, Place p, int n, double wide) {
		for (int i = 0; i < n; i++) {
			T m = type.create(moon, EntitySpawnReason.STRUCTURE);
			if (m == null) return;
			if (i == n - 1) m.setBaby(true);
			set(moon, m, p, wide);
		}
	}

	private static boolean set(ServerLevel moon, Mob m, Place p, double wide) {
		for (int tries = 0; tries < 12; tries++) {
			double a = moon.getRandom().nextDouble() * Math.PI * 2, d = 4 + moon.getRandom().nextDouble() * wide;
			int x = p.x() + (int) (Math.cos(a) * d), z = p.z() + (int) (Math.sin(a) * d);
			if (moon.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
			BlockPos at = MoonBase.ground(moon, x, z);
			m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, moon.getRandom().nextFloat() * 360, 0);
			if (!moon.noCollision(m)) continue;
			m.finalizeSpawn(moon, moon.getCurrentDifficultyAt(at), EntitySpawnReason.STRUCTURE, null);
			return moon.addFreshEntity(m);
		}
		return false;
	}

	/** The borer of this nest is dead: it stays empty for a good while. */
	static void gone(ServerLevel moon, BlockPos nest) {
		MoonLifeSave save = MoonLifeSave.get(moon.getServer());
		for (Place p : MoonPlaces.near(nest.getX(), nest.getZ(), 80)) {
			if (p.kind() != Kind.NEST) continue;
			save.stirred.put(p.id(), moon.getGameTime() + NEST_EMPTY);
			save.setDirty();
			return;
		}
	}
}
