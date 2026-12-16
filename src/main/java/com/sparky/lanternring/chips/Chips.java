package com.sparky.lanternring.chips;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.BlockKind;
import com.sparky.lanternring.wound.HitSettings;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL (J, 16 Dec: "gunplay that rivals the best"; his rule: nothing floats): what happens to blocks after rounds and
 * blasts cut them. Every cut or blast marks the blocks it touched; at the end of the tick {@link Settle} looks at what those
 * blocks still hang on, and whatever is no longer joined to anything solid drops as {@link FallingPiece}s that land and
 * settle. Big cuts throw real {@link Chunk}s. All of it is the server's: the entities are seen by every player.
 */
public final class Chips {
	public static final EntityType<FallingPiece> FALLING_PIECE = entity("falling_piece",
			EntityType.Builder.<FallingPiece>of(FallingPiece::new, MobCategory.MISC).sized(0.98f, 0.98f).noLootTable().noSummon().fireImmune()
					.clientTrackingRange(10).updateInterval(1));
	public static final EntityType<Chunk> CHUNK = entity("block_chunk",
			EntityType.Builder.<Chunk>of(Chunk::new, MobCategory.MISC).sized(0.25f, 0.25f).noLootTable().noSummon().fireImmune()
					.clientTrackingRange(6).updateInterval(2));

	/** Blocks marked this tick, per level. */
	private static final Map<ServerLevel, Set<BlockPos>> MARKED = new WeakHashMap<>();
	/** Most blocks looked at from one tick's marks. */
	public static final int MOST_MARKS = 4000;

	private Chips() {
	}

	private static <T extends Entity> EntityType<T> entity(String name, EntityType.Builder<T> b) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.build(key));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			synchronized (MARKED) {
				if (MARKED.isEmpty()) return;
			}
			for (ServerLevel level : server.getAllLevels()) settle(level);
		});
	}

	/** Marks a block whose hold may have changed (it and its six neighbours are looked at this tick). */
	public static void mark(ServerLevel level, BlockPos pos) {
		synchronized (MARKED) {
			Set<BlockPos> s = MARKED.computeIfAbsent(level, k -> new LinkedHashSet<>());
			if (s.size() < MOST_MARKS) s.add(pos.immutable());
		}
	}

	/** Blocks a falling piece was just put down in, with the game time: they hold for a moment, so nothing falls twice over. */
	private static final Map<ServerLevel, Map<BlockPos, Long>> LANDED = new WeakHashMap<>();
	/** Ticks a just-landed block holds whatever it rests on. */
	public static final int LANDED_HOLDS = 40;

	public static void landed(ServerLevel level, BlockPos pos) {
		synchronized (LANDED) {
			Map<BlockPos, Long> m = LANDED.computeIfAbsent(level, k -> new java.util.HashMap<>());
			long now = level.getGameTime();
			if (m.size() > 512) m.values().removeIf(t -> now - t > LANDED_HOLDS);
			m.put(pos.immutable(), now);
		}
	}

	/** Was a piece put down here in the last {@link #LANDED_HOLDS} ticks? */
	public static boolean justLanded(ServerLevel level, BlockPos pos) {
		synchronized (LANDED) {
			Map<BlockPos, Long> m = LANDED.get(level);
			Long t = m == null ? null : m.get(pos);
			return t != null && level.getGameTime() - t <= LANDED_HOLDS;
		}
	}

	/** Looks at this level's marks now: what hangs on nothing falls. Returns how many pieces fell. */
	public static int settle(ServerLevel level) {
		Set<BlockPos> marks;
		synchronized (MARKED) {
			marks = MARKED.remove(level);
		}
		if (marks == null || marks.isEmpty() || !HitSettings.SERVER.holes.falls) return 0;
		Set<BlockPos> starts = new LinkedHashSet<>();
		for (BlockPos p : marks) {
			starts.add(p);
			for (Direction d : Direction.values()) starts.add(p.relative(d));
		}
		return Settle.run(level, starts);
	}

	/**
	 * 🧱 CHIPFALL item 6: a blast (an explosion, a ring's slam) used the same cut rules: the blocks around what it broke are
	 * bitten into by rounded cuts, and then whatever hangs on nothing falls, so a wall shot to pieces collapses.
	 */
	public static void blasted(ServerLevel level, Vec3 center, float radius, List<BlockPos> broken) {
		if (broken.isEmpty()) return;
		Set<BlockPos> gone = new HashSet<>(broken);
		int cuts = 0;
		boolean holes = HitSettings.SERVER.blockHoles;
		for (BlockPos p : broken) {
			mark(level, p);
			if (!holes || cuts > 500) continue;
			Vec3 at = Vec3.atCenterOf(p);
			for (Direction d : Direction.values()) {
				BlockPos q = p.relative(d);
				if (gone.contains(q)) continue;
				BlockState s = level.getBlockState(q);
				if (s.isAir()) continue;
				BlockState real = com.sparky.lanternring.block.CarvedBlock.real(level, q, s);
				if (BlockChips.grid(level, q) == null) continue;
				// The bite is bigger nearer the middle of the blast, and rough at the edge.
				double near = Math.max(0, 1 - at.distanceTo(center) / Math.max(1, radius * 1.4));
				double r = 0.5 + 0.35 * near + level.getRandom().nextDouble() * 0.2;
				BlockKind kind = BlockKind.of(real);
				int cell = kind == BlockKind.STONE || kind == BlockKind.ICE ? 4 : 2;
				Vec3 from = at.add(d.getStepX() * 0.2, d.getStepY() * 0.2, d.getStepZ() * 0.2);
				BlockChips.cut(level, null, at, from, r, cell);
				cuts++;
			}
		}
	}
}
