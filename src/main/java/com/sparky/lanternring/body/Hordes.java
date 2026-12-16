package com.sparky.lanternring.body;

import com.sparky.lanternring.zombies.ZombieGame;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES (J, note 62: "I want zombies to be plentiful everwhere and unlimited depending on the area, unless there are of
 * course, bigger threats or its daytime"; "guns [should] alert monsters from way farther than any non suppressed or non
 * combustion weapon"). Around every player in survival, at night or anywhere dark, the dead keep coming until the area has its
 * share: more in forests, more still around villages, husks in the desert, drowned in water. Daylight in the open, or something
 * bigger near (a warden, a wither, a ravager, anything with 100 health or more), and none come. A shot is heard by every
 * monster within {@link #HEARD} blocks, and they come to see.
 */
public final class Hordes {
	public static boolean enabled = true;
	/** Blocks a gunshot carries to monsters. */
	public static final double HEARD = 96;
	/** How many dead an area holds around one player, by what the area is. */
	public static final int BASE = 12, FOREST = 16, VILLAGE = 24, DARK = 8;
	private static final Map<UUID, Integer> SHOT = new HashMap<>();

	private Hordes() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> SHOT.clear());
		ServerTickEvents.END_SERVER_TICK.register(Hordes::tick);
	}

	/** Something bigger is about: the dead keep away from it. */
	public static boolean threat(ServerLevel level, Vec3 at) {
		return !level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(64), e -> e.isAlive() && (e.getType() == EntityTypes.WARDEN || e.getType() == EntityTypes.WITHER
				|| e.getType() == EntityTypes.ENDER_DRAGON || e.getType() == EntityTypes.RAVAGER || e instanceof Enemy && e.getAttributeValue(Attributes.MAX_HEALTH) >= 100)).isEmpty();
	}

	/** How many dead this place holds around a player now: none by day in the open. */
	public static int wanted(ServerLevel level, BlockPos at) {
		boolean dark = level.getMaxLocalRawBrightness(at) < 5;
		if (!level.isDarkOutside() && !dark) return 0;
		if (!level.isDarkOutside()) return DARK;
		Holder<Biome> b = level.getBiome(at);
		if (level.isVillage(at) || level.isCloseToVillage(at, 3)) return VILLAGE;
		if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_JUNGLE)) return FOREST;
		return BASE;
	}

	private static void tick(MinecraftServer server) {
		if (!enabled || server.getTickCount() % 40 != 0) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getDifficulty() == Difficulty.PEACEFUL) continue;
			if (p.isSpectator() || p.isCreative() || ZombieGame.of(p) != null) continue;
			fill(level, p.blockPosition(), p.position());
		}
	}

	/** Brings the dead around {@code at} up to the area's share, a few at a time. Returns how many came. */
	public static int fill(ServerLevel level, BlockPos at, Vec3 where) {
		int want = wanted(level, at);
		if (want == 0 || threat(level, where)) return 0;
		int have = level.getEntitiesOfClass(Zombie.class, new AABB(where, where).inflate(56, 32, 56), Zombie::isAlive).size();
		int came = 0;
		RandomSource r = level.getRandom();
		for (int tries = 0; tries < 12 && have + came < want && came < 3; tries++) {
			double a = r.nextDouble() * Mth.TWO_PI, d = 22 + r.nextDouble() * 22;
			int x = Mth.floor(where.x + Math.cos(a) * d), z = Mth.floor(where.z + Math.sin(a) * d);
			if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
			boolean underground = level.getMaxLocalRawBrightness(at) < 5 && !level.canSeeSky(at);
			int y = underground ? at.getY() : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos spot = new BlockPos(x, y, z);
			if (underground && !(level.getBlockState(spot.below()).isSolid() && level.getBlockState(spot).isAir())) continue;
			boolean wet = level.getFluidState(spot).is(FluidTags.WATER) || level.getFluidState(spot.below()).is(FluidTags.WATER);
			if (!wet && !level.getBlockState(spot.below()).isSolid()) continue;
			if (level.getMaxLocalRawBrightness(spot) > 7 && !level.isDarkOutside()) continue;
			EntityType<? extends Zombie> type = wet ? EntityTypes.DROWNED : level.getBiome(spot).is(Biomes.DESERT) ? EntityTypes.HUSK : r.nextFloat() < 0.06f ? EntityTypes.ZOMBIE_VILLAGER : EntityTypes.ZOMBIE;
			Zombie dead = type.create(level, EntitySpawnReason.NATURAL);
			if (dead == null) continue;
			dead.snapTo(x + 0.5, y, z + 0.5, r.nextFloat() * 360, 0);
			if (!level.noCollision(dead)) continue;
			dead.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.NATURAL, null);
			level.addFreshEntity(dead);
			came++;
		}
		return came;
	}

	/** A gun went off: every monster that can hear it turns toward it and comes. */
	public static int heard(ServerPlayer p) {
		if (!(p.level() instanceof ServerLevel level) || p.isCreative()) return 0;
		int now = level.getServer().getTickCount();
		Integer was = SHOT.get(p.getUUID());
		if (was != null && now - was < 10) return 0;
		SHOT.put(p.getUUID(), now);
		Vec3 at = p.position();
		List<Mob> them = level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(HEARD, HEARD / 3, HEARD), m -> m instanceof Enemy && m.isAlive() && !m.isNoAi() && m.getTarget() == null);
		int n = 0;
		for (Mob m : them) {
			if (m.distanceToSqr(at) > HEARD * HEARD) continue;
			m.getNavigation().moveTo(at.x + (m.getRandom().nextDouble() - 0.5) * 6, at.y, at.z + (m.getRandom().nextDouble() - 0.5) * 6, 1.15);
			if (m.distanceToSqr(at) < 32 * 32 && m.canAttack(p)) m.setTarget(p);
			n++;
		}
		return n;
	}
}
