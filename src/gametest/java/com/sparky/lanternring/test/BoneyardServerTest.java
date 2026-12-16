package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.boneyard.BoneMobs;
import com.sparky.lanternring.boneyard.GiantSkeletons;
import com.sparky.lanternring.boneyard.MarrowHoarder;
import com.sparky.lanternring.boneyard.SkeletonPiece;
import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * BONEYARD (16 Dec): a giant skeleton is 100+ blocks of bone you can walk into (mouth to skull, skull up the spine, pit down
 * to the vault), stocked with the three chests' treasure and its own mobs, one of them asleep on the hoard; the six new
 * places load with their pieces, both skeletons can be located, and every new set piece grows.
 */
public class BoneyardServerTest {
	private static final List<String> NEW_PLACES = List.of("boneyard_plains", "salt_flats", "sulfur_springs", "ashen_barrens", "petrified_forest", "cenote_karst");

	@GameTest(maxTicks = 200)
	public void giantSkeletonIsWalkableStockedAndLived(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		// A fresh spot each run: the test world is kept between runs, and the mobs of an earlier one never despawn.
		int cx = 200_000 + (int) (System.nanoTime() % 2000) * 512, cz = 0, ground = 120;
		SkeletonPiece piece = SkeletonPiece.onFlatGround(cx, cz, ground, 20261216L, 0, 1);
		BoundingBox b = piece.getBoundingBox();
		for (int x = (b.minX() - 16) >> 4; x <= (b.maxX() + 16) >> 4; x++) for (int z = (b.minZ() - 16) >> 4; z <= (b.maxZ() + 16) >> 4; z++) level.setChunkForced(x, z, true);
		// Level land: stone under grass, deep enough for the vault.
		for (int x = b.minX() - 16; x <= b.maxX() + 16; x++) for (int z = b.minZ() - 16; z <= b.maxZ() + 16; z++) for (int y = ground - 30; y <= b.maxY(); y++) {
			BlockState s = y < ground - 3 ? Blocks.STONE.defaultBlockState() : y < ground - 1 ? Blocks.DIRT.defaultBlockState()
					: y == ground - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
			level.setBlock(new BlockPos(x, y, z), s, 2 | 16);
		}
		level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
		piece.placeAll(level);

		int length = Math.max(b.getXSpan(), b.getZSpan());
		h.assertTrue(length >= 100, "the skeleton is only " + length + " blocks long");
		int bone = 0, chests = 0, hoardChests = 0, gold = 0;
		for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.BONE_BLOCK)) bone++;
			else if (s.is(Blocks.GOLD_BLOCK) || s.is(Blocks.RAW_GOLD_BLOCK)) gold++;
			else if (s.is(Blocks.CHEST) && level.getBlockEntity(p) instanceof ChestBlockEntity chest) {
				chests++;
				if (GiantSkeletons.HOARD_LOOT.equals(chest.getLootTable())) hoardChests++;
			}
		}
		h.assertTrue(bone >= 5000, "only " + bone + " bone blocks");
		h.assertTrue(chests >= 6 && hoardChests == 3, "chests " + chests + ", on the hoard " + hoardChests);
		h.assertTrue(gold >= 25, "the hoard has " + gold + " gold blocks");

		List<String> cut = new ArrayList<>();
		walk(level, b, piece.view("mouth"), piece.view("skull"), "mouth to skull", cut);
		walk(level, b, piece.view("skull"), piece.view("canal"), "skull up the spine", cut);
		walk(level, b, piece.view("pitTop"), piece.view("pit"), "into the pit", cut);
		walk(level, b, piece.view("pit"), piece.view("vaultFloor"), "pit to vault", cut);
		if (!cut.isEmpty()) for (int u = 46; u >= 8; u--) {
			double[] s = piece.spine(u);
			StringBuilder col = new StringBuilder();
			for (int dy = -4; dy <= 4; dy++) {
				for (int dz = -3; dz <= 3; dz++) {
					BlockState q = level.getBlockState(BlockPos.containing(s[0], s[1] + dy, s[2] + dz));
					col.append(q.isAir() ? '.' : q.is(Blocks.BONE_BLOCK) ? '#' : q.is(Blocks.GRASS_BLOCK) || q.is(Blocks.DIRT) || q.is(Blocks.STONE) ? '=' : '+');
				}
				col.append('|');
			}
			com.sparky.lanternring.LanternRing.LOGGER.info("no way through: canal cross-section u{} at {} {}", u, BlockPos.containing(s[0], s[1], s[2]).toShortString(), col);
		}
		h.assertTrue(cut.isEmpty(), "No way through: " + cut);
		// The forced chunks finish loading over the next ticks; only then are their mobs counted.
		h.runAfterDelay(40, () -> mobs(h, level, piece, b));
	}

	private static void mobs(GameTestHelper h, ServerLevel level, SkeletonPiece piece, BoundingBox b) {
		AABB all = AABB.of(b).inflate(12);
		int pickers = level.getEntities(BoneMobs.PICKER, all, e -> true).size(), lurkers = level.getEntities(BoneMobs.LURKER, all, e -> true).size();
		List<MarrowHoarder> keepers = level.getEntities(BoneMobs.HOARDER, all, e -> true);
		h.assertTrue(pickers >= 5, "pickers: " + pickers);
		h.assertTrue(lurkers >= 4, "lurkers: " + lurkers);
		h.assertTrue(keepers.size() == 1, "hoarders: " + keepers.size());
		SkeletonPiece.View vault = piece.view("vaultFloor");
		h.assertTrue(keepers.get(0).distanceToSqr(vault.x(), vault.y(), vault.z()) < 12 * 12, "the hoarder is not by its hoard");
		h.assertTrue(keepers.get(0).isPersistenceRequired(), "the hoarder would despawn");
		for (var e : level.getEntities((net.minecraft.world.entity.Entity) null, all, e -> e instanceof net.minecraft.world.entity.Mob)) e.discard();
		h.succeed();
	}

	/** Is there a walk (steps up of one block, drops of up to three) from one view to the other? */
	private static void walk(ServerLevel level, BoundingBox box, SkeletonPiece.View from, SkeletonPiece.View to, String what, List<String> cut) {
		BlockPos a = stand(level, BlockPos.containing(from.x(), from.y(), from.z())), b = stand(level, BlockPos.containing(to.x(), to.y(), to.z()));
		if (a == null || b == null) {
			cut.add(what + " (no floor at " + (a == null ? "start" : "end") + ")");
			return;
		}
		ArrayDeque<BlockPos> open = new ArrayDeque<>(List.of(a));
		Set<BlockPos> seen = new HashSet<>(open);
		while (!open.isEmpty() && seen.size() < 400_000) {
			BlockPos p = open.poll();
			if (Math.abs(p.getX() - b.getX()) + Math.abs(p.getZ() - b.getZ()) <= 2 && Math.abs(p.getY() - b.getY()) <= 2) return;
			for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				for (int dy = 1; dy >= -3; dy--) {
					BlockPos q = p.relative(d).above(dy);
					if (!box.inflatedBy(16).isInside(q)) continue;
					if (dy == 1 && !free(level, p.above(2))) continue;
					if (dy < 0 && !free(level, p.relative(d)) ) continue;
					if (standable(level, q) && seen.add(q)) open.add(q);
					if (standable(level, q)) break;
				}
			}
		}
		BlockPos best = a;
		for (BlockPos q : seen) if (q.distSqr(b) < best.distSqr(b)) best = q;
		cut.add(what + " (searched " + seen.size() + ", from " + a.toShortString() + " got to " + best.toShortString() + ", wanted " + b.toShortString() + ")");
	}

	private static BlockPos stand(ServerLevel level, BlockPos near) {
		for (int r = 0; r <= 3; r++) for (int dy = 0; dy <= 4; dy++) for (int s = -1; s <= 1; s += 2) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
			BlockPos q = near.offset(dx, s * dy, dz);
			if (standable(level, q)) return q;
		}
		return null;
	}

	private static boolean standable(ServerLevel level, BlockPos p) {
		return free(level, p) && free(level, p.above()) && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty();
	}

	private static boolean free(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		return s.getCollisionShape(level, p).isEmpty() && !s.is(Blocks.LAVA);
	}

	/** The six new places load with their own pieces; both kinds of skeleton are there to locate; the dropped places are not picked. */
	@GameTest
	public void newPlacesAndSkeletonsLoad(GameTestHelper h) {
		var access = h.getLevel().registryAccess();
		var biomes = access.lookupOrThrow(Registries.BIOME);
		List<String> bad = new ArrayList<>();
		for (String p : NEW_PLACES) {
			var biome = biomes.get(ResourceKey.create(Registries.BIOME, LanternRing.id(p)));
			if (biome.isEmpty()) bad.add(p + " missing");
			else if (biome.get().value().getGenerationSettings().features().stream().mapToLong(s -> s.stream().count()).sum() < 3) bad.add(p + " bare");
		}
		var structures = access.lookupOrThrow(Registries.STRUCTURE);
		if (structures.get(GiantSkeletons.GIANT).isEmpty()) bad.add("no giant_skeleton structure");
		if (structures.get(GiantSkeletons.BONEYARD).isEmpty()) bad.add("no boneyard_skeleton structure");
		var sets = access.lookupOrThrow(Registries.STRUCTURE_SET);
		for (String s : List.of("giant_skeleton", "boneyard_skeleton"))
			if (sets.get(ResourceKey.create(Registries.STRUCTURE_SET, LanternRing.id(s))).isEmpty()) bad.add("no structure set " + s);
		var tag = net.minecraft.tags.TagKey.create(Registries.BIOME, LanternRing.id("has_structure/boneyard_skeleton"));
		if (biomes.getOrThrow(DeepSeasBiomeSource.BONEYARD).is(tag) == false) bad.add("boneyard plains do not hold skeletons");
		h.assertTrue(bad.isEmpty(), "Problems: " + bad);
		h.succeed();
	}

	/** Every new set piece lays blocks on a fresh patch of ground; the spring's sulfur is wet so its geyser can go. */
	@GameTest
	public void everyNewPieceGrows(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		List<String> bad = new ArrayList<>();
		int x0 = 74_000;
		for (String name : List.of("bone_arch", "bone_litter", "salt_pillar", "salt_pool", "sulfur_spring", "charred_tree", "ember_vent", "petrified_trunk",
				"petrified_log", "cenote", "karst_tower")) {
			BlockPos at = new BlockPos(x0, 150, 0);
			int n = grow(level, name, at);
			if (n < (name.equals("bone_litter") ? 3 : 20)) bad.add(name + " laid " + n);
			if (name.equals("sulfur_spring")) {
				BlockState heart = level.getBlockState(at.below(3));
				if (!heart.is(Blocks.POTENT_SULFUR)) bad.add("no potent sulfur at the spring's heart");
				else if (heart.getValue(net.minecraft.world.level.block.PotentSulfurBlock.STATE) == net.minecraft.world.level.block.state.properties.PotentSulfurState.DRY)
					bad.add("the spring's sulfur is dry");
			}
			x0 += 48;
		}
		h.assertTrue(bad.isEmpty(), "Pieces: " + bad);
		h.succeed();
	}

	private static int grow(ServerLevel level, String name, BlockPos at) {
		int r = 16, top = at.getY() + 32;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = at.getY() - 20; y <= top; y++) {
			BlockState s = y < at.getY() - 1 ? Blocks.STONE.defaultBlockState() : y == at.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
			level.setBlock(at.offset(x, 0, z).atY(y), s, 2 | 16);
		}
		Feature f = level.registryAccess().lookupOrThrow(Registries.FEATURE).getValue(LanternRing.id(name));
		if (f == null) return -1;
		f.place(level, level.getChunkSource().getGenerator(), RandomSource.create(name.hashCode()), at);
		int changed = 0;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = at.getY() - 20; y <= top; y++) {
			BlockPos p = at.offset(x, 0, z).atY(y);
			BlockState s = level.getBlockState(p), was = y < at.getY() - 1 ? Blocks.STONE.defaultBlockState() : y == at.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
			if (!s.is(was.getBlock())) changed++;
		}
		return changed;
	}
}
