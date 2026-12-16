package com.sparky.lanternring.wound;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.block.CarvedBlock;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.zombies.GunSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🕳 BLOCKHOLES: rounds cut real holes in blocks. A round bores a line as wide as its calibre through what it goes into, in
 * cuboids of 1, 2 or 4 sixteenths (a 1911 cuts fine, a rifle coarser, a .338 in quarter-block chunks; stone breaks a step coarser
 * than wood), and blows a wider crater where it goes in (and out): hits near an edge take the edge off. Every block within the
 * cut is cut, so blocks hit together open as one shape. Hard blocks (obsidian and up), glass, leaves and blocks with insides are
 * left whole; a block cut down to almost nothing goes.
 */
public final class BlockChips {
	/** Below this share left a block falls apart. */
	public static final double CRUMBLE = 0.06;
	/** Harder than this (obsidian is 50) a round does not cut. */
	public static final float HARDEST = 30;

	/** How one round cuts one kind of block: its bore and crater radius (blocks) and its cuboid size (sixteenths). */
	public record Size(double r, double crater, double exit, int cell) {
	}

	private BlockChips() {
	}

	public static Size size(GunSpec gun, BlockKind kind) {
		return size(gun, kind, HitSettings.SERVER.holes);
	}

	/** 🧱 CHIPFALL: with J's Holes numbers (bore, crater by material, exit, chip size). */
	public static Size size(GunSpec gun, BlockKind kind, HitSettings.Holes h) {
		double punch = gun == null ? 0.5 : gun.punch;
		int cell = punch < 1.2 ? 1 : punch < 2.5 ? 2 : 4;
		// Brittle things break off in bigger bits.
		if (kind == BlockKind.STONE || kind == BlockKind.ICE) cell = Math.min(4, cell * 2);
		double c = cell * h.get(HitSettings.Holes.CHIP);
		cell = c < 1.5 ? 1 : c < 3 ? 2 : 4;
		double r = (1.2 + 1.3 * punch) / 16 * h.get(HitSettings.Holes.BORE);
		double spall = switch (kind) {
			case STONE -> 1.8;
			case ICE, SAND -> 1.6;
			case DIRT -> 1.5;
			case WOOD -> 1.3;
			case METAL -> 1.1;
			default -> 1.0;
		};
		return new Size(r, r * spall * h.crater(kind), r * 1.35 * h.get(HitSettings.Holes.EXIT), cell);
	}

	/** Can rounds cut this block? {@code real} is what it is (a carved one's own block). */
	public static boolean carvable(ServerLevel level, BlockPos pos, BlockState s, BlockState real) {
		if (s.getBlock() instanceof CarvedBlock) return true;
		if (s.hasBlockEntity() || !s.getFluidState().isEmpty() || s.getBlock() instanceof com.sparky.lanternring.gunbench.TargetBlock) return false;
		// Blocks that switch (lamps, targets, anything lit or powered) keep working whole; a log's way or grass's snow is fine.
		for (var prop : s.getProperties()) if (!prop.getName().equals("axis") && !prop.getName().equals("snowy")) return false;
		BlockKind kind = BlockKind.of(real);
		if (kind == BlockKind.GLASS || kind == BlockKind.LEAVES) return false;
		float hard = s.getDestroySpeed(level, pos);
		return hard >= 0 && hard < HARDEST && s.isCollisionShapeFullBlock(level, pos);
	}

	/** What is left of the block here: its own grid, a whole one for a block not cut yet, or null if it cannot be cut. */
	public static ChipGrid grid(ServerLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		if (s.getBlock() instanceof CarvedBlock) return level.getBlockEntity(pos) instanceof CarvedBlockEntity c ? c.grid() : null;
		return carvable(level, pos, s, s) ? ChipGrid.full() : null;
	}

	/**
	 * Cuts every block that can be cut within {@code r} of the line a..b, in {@code cell}-sixteenths cuboids. Returns sixteenths
	 * taken in all. {@code by} may be null; a player only cuts where they may build.
	 */
	public static int cut(ServerLevel level, ServerPlayer by, Vec3 a, Vec3 b, double r, int cell) {
		return cut(level, by, a, b, r, cell, true);
	}

	/**
	 * 🧱 CHIPFALL: {@code settle} false for a cut whose falling is someone else's (an axe or chainsaw notch: the tree falls
	 * as one by TreeFell), so it neither throws chunks nor lets go what it held.
	 */
	public static int cut(ServerLevel level, ServerPlayer by, Vec3 a, Vec3 b, double r, int cell, boolean settle) {
		int taken = 0;
		BlockPos lo = BlockPos.containing(Math.min(a.x, b.x) - r, Math.min(a.y, b.y) - r, Math.min(a.z, b.z) - r);
		BlockPos hi = BlockPos.containing(Math.max(a.x, b.x) + r, Math.max(a.y, b.y) + r, Math.max(a.z, b.z) + r);
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			BlockPos pos = p.immutable();
			if (by != null && !level.mayInteract(by, pos)) continue;
			BlockState s = level.getBlockState(pos);
			if (s.isAir()) continue;
			BlockState real = CarvedBlock.real(level, pos, s);
			ChipGrid g = grid(level, pos);
			if (g == null) continue;
			g = g.copy();
			int took = g.cut(a.x - pos.getX(), a.y - pos.getY(), a.z - pos.getZ(), b.x - pos.getX(), b.y - pos.getY(), b.z - pos.getZ(), r, cell);
			if (took == 0) continue;
			taken += took;
			chips(level, real, a, b, pos, took);
			if (settle) {
				chunks(level, real, a, b, pos, took, cell);
				// 🧱 CHIPFALL: what this block held up is looked at at the end of the tick.
				com.sparky.lanternring.chips.Chips.mark(level, pos);
			}
			if (g.left() < CRUMBLE) {
				level.destroyBlock(pos, false, by, 512);
				continue;
			}
			if (!(s.getBlock() instanceof CarvedBlock)) level.setBlock(pos, ModRegistry.CARVED.defaultBlockState(), Block.UPDATE_ALL);
			if (level.getBlockEntity(pos) instanceof CarvedBlockEntity c) c.set(real, g);
		}
		return taken;
	}

	/**
	 * 🧱 CHIPFALL item 4: a big cut throws real chunks back out of the hole (the Holes page's "Chunks thrown" says how
	 * many), each a cuboid a little bigger or smaller than the cut's own, flying back the way the round came.
	 */
	private static void chunks(ServerLevel level, BlockState real, Vec3 a, Vec3 b, BlockPos pos, int took, int cell) {
		double many = HitSettings.SERVER.holes.get(HitSettings.Holes.CHUNKS);
		if (many <= 0 || took < 24) return;
		double want = took / 90.0 * many;
		var rnd = level.getRandom();
		int n = Math.min(4, (int) want + (rnd.nextDouble() < want - (int) want ? 1 : 0));
		if (n == 0) return;
		Vec3 back = a.subtract(b);
		back = back.lengthSqr() < 1e-9 ? new Vec3(0, 1, 0) : back.normalize();
		Vec3 mid = a.add(b).scale(0.5);
		Vec3 at = new Vec3(Math.max(pos.getX(), Math.min(pos.getX() + 1, mid.x)), Math.max(pos.getY(), Math.min(pos.getY() + 1, mid.y)),
				Math.max(pos.getZ(), Math.min(pos.getZ() + 1, mid.z)));
		at = at.add(back.scale(0.18));
		for (int i = 0; i < n; i++) {
			Vec3 v = back.scale(0.16 + rnd.nextDouble() * 0.2).add(rnd.nextGaussian() * 0.09, 0.08 + rnd.nextDouble() * 0.14, rnd.nextGaussian() * 0.09);
			int size = Math.clamp(cell + rnd.nextInt(3) - 1 + (cell >= 4 ? 1 : 0), 1, 6);
			if (com.sparky.lanternring.chips.Chunk.throwOut(level, real, at, v, size) == null) break;
		}
	}

	/** Bits of the block fly back out of the cut: more for more taken. */
	private static void chips(ServerLevel level, BlockState real, Vec3 a, Vec3 b, BlockPos pos, int took) {
		Vec3 mid = a.add(b).scale(0.5);
		// Where on this block the cut is.
		Vec3 at = new Vec3(Math.max(pos.getX(), Math.min(pos.getX() + 1, mid.x)), Math.max(pos.getY(), Math.min(pos.getY() + 1, mid.y)),
				Math.max(pos.getZ(), Math.min(pos.getZ() + 1, mid.z)));
		int n = Math.min(28, 3 + took / 12);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), at.x, at.y, at.z, n, 0.06, 0.06, 0.06, 0.12);
		// 🧱 CHIPFALL item 5: the crumble of the bits coming off, by material, under the hit sound.
		if (took >= 16) com.sparky.lanternring.chips.ChipSounds.crumble(level, at, real, took);
	}

	/** How far from {@code p} (block space 0..1) along the unit {@code d} until it leaves the block. */
	public static double leave(Vec3 p, Vec3 d) {
		double t = 2;
		t = Math.min(t, axis(p.x, d.x));
		t = Math.min(t, axis(p.y, d.y));
		t = Math.min(t, axis(p.z, d.z));
		return Math.max(0, t);
	}

	private static double axis(double p, double d) {
		if (d > 1e-9) return (1 - p) / d;
		if (d < -1e-9) return -p / d;
		return 2;
	}
}
