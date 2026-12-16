package com.sparky.lanternring.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ⚔ BOSSCOOP: the arena that closes. When the fight starts a ring of pillars grows out of the ground round the boss, a
 * block at a time with the grind of stone, a light on each top; between them a curtain of the boss's colour. While it
 * stands no fighter can walk out (he is thrown back in, with a sound). Two seals (pressure plates) can be set in it for a
 * ward. When the fight ends the pillars sink and every block they took is put back as it was.
 */
public final class Arena {
	public final BlockPos centre;
	public final double radius;
	private final List<int[]> columns = new ArrayList<>();
	/** The world's own blocks under everything the arena placed, put back at the end. */
	private final Map<BlockPos, BlockState> saved = new LinkedHashMap<>();
	private final BlockPos[] seals = new BlockPos[2];
	private int height, want, clock;
	private BlockState body, cap;

	Arena(ServerLevel level, BlockPos centre, double radius, BlockState body, BlockState cap) {
		this.centre = centre;
		this.radius = radius;
		this.body = body;
		this.cap = cap;
		double gap = Math.max(2, BossSettings.get("arenaPillarGap"));
		int n = Math.max(8, (int) Math.round(Math.PI * 2 * radius / gap));
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n;
			int x = centre.getX() + (int) Math.round(Math.cos(a) * radius), z = centre.getZ() + (int) Math.round(Math.sin(a) * radius);
			columns.add(new int[]{x, ground(level, x, z, centre.getY()), z});
		}
	}

	/** The first open block over the floor at x, z (sea floor under water), searched near the centre's height. */
	static int ground(ServerLevel level, int x, int z, int near) {
		int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
		if (Math.abs(top - near) < 24) return top;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, near + 8, z);
		for (int i = 0; i < 40; i++, p.move(0, -1, 0)) {
			if (open(level.getBlockState(p)) && !open(level.getBlockState(p.below()))) return p.getY();
		}
		return near;
	}

	private static boolean open(BlockState s) {
		return s.isAir() || s.canBeReplaced() || s.getFluidState().is(FluidTags.WATER);
	}

	public void close() {
		want = (int) BossSettings.get("arenaPillarHeight");
	}

	public void open() {
		want = 0;
	}

	public boolean closed() {
		return want > 0 && height >= want;
	}

	public boolean gone() {
		return want == 0 && height == 0 && saved.isEmpty();
	}

	public double reach(Vec3 at) {
		return Math.hypot(at.x - (centre.getX() + 0.5), at.z - (centre.getZ() + 0.5));
	}

	public boolean inside(Vec3 at) {
		return reach(at) <= radius + 1;
	}

	/** A new look for a new phase: every standing pillar block changes at once, with a crack of stone. */
	public void restyle(ServerLevel level, BlockState body, BlockState cap) {
		this.body = body;
		this.cap = cap;
		for (int[] c : columns) for (int y = 0; y < height; y++) put(level, new BlockPos(c[0], c[1] + y, c[2]), y == height - 1 ? cap : body);
		level.playSound(null, centre, SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 4f, 0.5f);
	}

	/** Raises or lowers the pillars a layer at a time, keeps fighters in, draws the curtain. */
	void tick(ServerLevel level, List<ServerPlayer> fighters, int rgb) {
		clock++;
		int every = Math.max(1, (int) BossSettings.get("arenaGrowTicks"));
		if (height != want && clock % every == 0) {
			if (height < want) {
				for (int[] c : columns) {
					if (height > 0) put(level, new BlockPos(c[0], c[1] + height - 1, c[2]), body);
					put(level, new BlockPos(c[0], c[1] + height, c[2]), cap);
				}
				height++;
			} else {
				height--;
				for (int[] c : columns) {
					restore(level, new BlockPos(c[0], c[1] + height, c[2]));
					if (height > 0) put(level, new BlockPos(c[0], c[1] + height - 1, c[2]), cap);
				}
			}
			int[] c0 = columns.get(0);
			level.playSound(null, centre.getX(), c0[1], centre.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.HOSTILE, 3f, 0.4f);
			for (int i = 0; i < columns.size(); i += 2) {
				int[] c = columns.get(i);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, body), c[0] + 0.5, c[1] + 0.2, c[2] + 0.5, 6, 0.6, 0.1, 0.6, 0.1);
			}
		}
		if (want == 0 && height == 0 && !saved.isEmpty()) {
			for (BlockPos p : new ArrayList<>(saved.keySet())) restore(level, p);
		}
		if (!closed()) return;
		// the curtain between the pillars
		if (clock % 10 == 0) {
			DustParticleOptions dust = new DustParticleOptions(rgb, 2.2f);
			int steps = (int) (Math.PI * 2 * radius / 1.5);
			for (int i = 0; i < steps; i++) {
				double a = Math.PI * 2 * (i + (clock / 10 % 2) * 0.5) / steps;
				double x = centre.getX() + 0.5 + Math.cos(a) * radius, z = centre.getZ() + 0.5 + Math.sin(a) * radius;
				double y = columns.get(i * columns.size() / steps)[1] + level.getRandom().nextDouble() * height;
				level.sendParticles(dust, x, y, z, 1, 0.1, 0.4, 0.1, 0);
			}
		}
		// no one walks out
		for (ServerPlayer p : fighters) {
			double r = reach(p.position());
			if (r < radius - 1.2) continue;
			Vec3 in = new Vec3(centre.getX() + 0.5 - p.getX(), 0, centre.getZ() + 0.5 - p.getZ()).normalize();
			p.setDeltaMovement(in.x * 0.9, Math.max(0.25, p.getDeltaMovement().y), in.z * 0.9);
			if (r > radius + 2) p.teleportTo(p.getX() + in.x * (r - radius + 2), p.getY(), p.getZ() + in.z * (r - radius + 2));
			com.sparky.lanternring.RingPowers.syncVelocity(p);
			if (clock % 10 == 0) {
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.HOSTILE, 1f, 1.4f);
				level.sendParticles(new DustParticleOptions(rgb, 3f), p.getX() - in.x, p.getY() + 1, p.getZ() - in.z, 20, 0.5, 0.8, 0.5, 0);
			}
		}
	}

	// ---- seals ----

	/** Sets the two seals (pressure plates) across the arena from each other. */
	public void placeSeals(ServerLevel level) {
		for (int i = 0; i < 2; i++) {
			int x = centre.getX() + (int) Math.round((i == 0 ? 1 : -1) * radius * 0.55), z = centre.getZ();
			BlockPos at = new BlockPos(x, ground(level, x, z, centre.getY()), z);
			put(level, at.below(), Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
			put(level, at, Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE.defaultBlockState());
			seals[i] = at;
		}
		level.playSound(null, centre, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.HOSTILE, 4f, 0.6f);
	}

	public void clearSeals(ServerLevel level) {
		for (int i = 0; i < 2; i++) {
			if (seals[i] == null) continue;
			restore(level, seals[i]);
			restore(level, seals[i].below());
			seals[i] = null;
		}
	}

	public BlockPos seal(int i) {
		return seals[i];
	}

	/** Whether a standing fighter is on seal i (or the plate is pressed). */
	public boolean pressed(ServerLevel level, int i, List<ServerPlayer> fighters) {
		BlockPos s = seals[i];
		if (s == null) return false;
		for (ServerPlayer p : fighters) {
			if (com.sparky.lanternring.player.Downed.is(p)) continue;
			if (Math.abs(p.getX() - (s.getX() + 0.5)) < 0.9 && Math.abs(p.getZ() - (s.getZ() + 0.5)) < 0.9 && Math.abs(p.getY() - s.getY()) < 1.5) return true;
		}
		BlockState st = level.getBlockState(s);
		return st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED)
				&& st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED);
	}

	// ---- blocks ----

	private void put(ServerLevel level, BlockPos p, BlockState s) {
		BlockState now = level.getBlockState(p);
		if (!saved.containsKey(p)) {
			if (!open(now) || level.getBlockEntity(p) != null) return;
			saved.put(p.immutable(), now);
		}
		level.setBlock(p, s, 3);
	}

	private void restore(ServerLevel level, BlockPos p) {
		BlockState old = saved.remove(p);
		if (old != null) level.setBlock(p, old, 3);
	}

	/** Everything back at once (the server stopping, the boss gone). */
	public void restoreAll(ServerLevel level) {
		for (BlockPos p : new ArrayList<>(saved.keySet())) restore(level, p);
		height = 0;
		want = 0;
		seals[0] = seals[1] = null;
	}

	public int height() {
		return height;
	}

	public int pillars() {
		return columns.size();
	}
}
