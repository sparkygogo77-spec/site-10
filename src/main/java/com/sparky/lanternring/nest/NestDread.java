package com.sparky.lanternring.nest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What makes a nest frightening while its Queen lives (J: "scary mobs"): skittering on the roof right over your head, a
 * spider dropping out of the dark on its thread, the light going out in pulses. Every player hears and sees the same thing
 * (the sounds and spiders are the server's), so friends jump together.
 */
public final class NestDread {
	/** The brood's spiders carry this tag: the nest counts them to keep from flooding. */
	public static final String BROOD = "lanternring_nest_brood";
	/** Nests built by command (world generation's are found through their structure). */
	static final List<NestPlan> BUILT = new CopyOnWriteArrayList<>();
	private static final Map<UUID, Long> NEXT_SKITTER = new HashMap<>();
	private static final Map<UUID, Long> NEXT_DARK = new HashMap<>();

	private NestDread() {
	}

	/** The nest a player stands in, if any. */
	public static @Nullable NestPlan nestAt(ServerLevel level, double x, double y, double z) {
		for (NestPlan p : BUILT) if (p.holds(x, y, z) || p.holds(x, y - 1, z)) return p;
		BlockPos at = BlockPos.containing(x, y, z);
		StructureStart s = level.structureManager().getStructureWithPieceAt(at, h -> h.is(Nest.VILLAGE_NEST) || h.is(Nest.JUNGLE_NEST));
		if (s == null || !s.isValid()) return null;
		for (StructurePiece piece : s.getPieces()) if (piece instanceof NestPiece n && (n.plan().holds(x, y, z) || n.plan().holds(x, y - 1, z))) return n.plan();
		return null;
	}

	private static boolean queenHome(ServerLevel level, NestPlan p) {
		return !level.getEntitiesOfClass(BroodQueen.class, new AABB(p.hall()).inflate(48, 24, 48), BroodQueen::isAlive).isEmpty();
	}

	static void tick(ServerLevel level) {
		long now = level.getGameTime();
		if (now % 10 != 0) return;
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) continue;
			NestPlan plan = nestAt(level, p.getX(), p.getY(), p.getZ());
			if (plan == null || !queenHome(level, plan)) continue;
			UUID id = p.getUUID();
			var r = level.getRandom();
			if (now >= NEXT_SKITTER.getOrDefault(id, 0L)) {
				NEXT_SKITTER.put(id, now + (long) (NestSettings.SKITTER.ticks() * (0.6 + r.nextDouble() * 0.8)));
				// Up on the roof, just behind and above: legs on stone, a dozen quick steps that move off.
				int roof = plan.roofY(p.getBlockX(), p.getBlockZ());
				double a = r.nextDouble() * Math.PI * 2;
				double sx = p.getX() + Math.cos(a) * 2.5, sz = p.getZ() + Math.sin(a) * 2.5, sy = Math.min(roof - 0.5, p.getY() + 5);
				for (int i = 0; i < 3; i++)
					level.playSound(null, sx + Math.cos(a) * i, sy, sz + Math.sin(a) * i, SoundEvents.SPIDER_STEP, SoundSource.HOSTILE, 0.7f, 1.4f + r.nextFloat() * 0.4f);
				level.sendParticles(ParticleTypes.WHITE_ASH, sx, sy, sz, 6, 0.8, 0.1, 0.8, 0);
				if (r.nextDouble() < NestSettings.ROOF_DROP.get()) dropSpider(level, p.getX() + r.nextGaussian() * 2, p.getZ() + r.nextGaussian() * 2, p.getY());
			}
			if (NestSettings.DARK.on() && now >= NEXT_DARK.getOrDefault(id, 0L)) {
				NEXT_DARK.put(id, now + 200 + r.nextInt(200));
				p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 70, 0, false, false));
			}
		}
	}

	/** A spider of the brood drops out of the roof over (x, z) on its line of silk. */
	public static void dropSpider(ServerLevel level, double x, double z, double y) {
		if (level.getEntitiesOfClass(CaveSpider.class, new AABB(x - 24, y - 12, z - 24, x + 24, y + 16, z + 24), c -> c.entityTags().contains(BROOD)).size() >= 12) return;
		BlockPos.MutableBlockPos at = BlockPos.containing(x, y + 1, z).mutable();
		int up = 0;
		while (up < 16 && (level.getBlockState(at.above()).isAir() || level.getBlockState(at.above()).is(Blocks.COBWEB))) {
			at.move(0, 1, 0);
			up++;
		}
		double top = at.getY() + 0.2;
		CaveSpider s = spawnSpider(level, x, top, z);
		if (s == null) return;
		level.playSound(null, x, top, z, SoundEvents.SPIDER_AMBIENT, SoundSource.HOSTILE, 1.1f, 1.3f);
		for (double h = top; h > y; h -= 0.5) level.sendParticles(ParticleTypes.WHITE_ASH, x, h, z, 1, 0.02, 0.1, 0.02, 0);
	}

	/** One of the brood (a cave spider, quick and poisonous), tagged so the nest can count them. */
	public static @Nullable CaveSpider spawnSpider(ServerLevel level, double x, double y, double z) {
		CaveSpider s = EntityTypes.CAVE_SPIDER.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (s == null) return null;
		s.snapTo(x, y, z, level.getRandom().nextFloat() * 360, 0);
		s.addTag(BROOD);
		level.addFreshEntity(s);
		return s;
	}

	static void forget(UUID id) {
		NEXT_SKITTER.remove(id);
		NEXT_DARK.remove(id);
	}
}
