package com.sparky.lanternring.nest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * The server's record of every nest fight: when each egg chamber was lit (the two must burn within
 * {@link NestSettings#SAC_WINDOW} of each other or the late one hatches), the webs closing the way back once the Queen is
 * roused, and the villagers saved. Kept on the server only; what players see comes through the entities.
 */
public final class NestFights {
	/** A nest's chambers: the tick each was lit (-1 not yet), and whether the rule is settled. */
	private static final class Brood {
		final long[] lit = {-1, -1};
		boolean settled, cleared;
	}

	/** Webs closing behind the players: the cells left to fill, and how many are owed. */
	private static final class Closing {
		final ServerLevel level;
		final List<BlockPos> cells;
		float owed;
		int next;

		Closing(ServerLevel level, List<BlockPos> cells) {
			this.level = level;
			this.cells = cells;
		}
	}

	private static final Map<Long, Brood> BROODS = new HashMap<>();
	private static final List<Closing> CLOSING = new ArrayList<>();
	private static final Set<Long> CLOSED = new HashSet<>();
	private static int rescued;

	private NestFights() {
	}

	/** A sac in {@code sac}'s chamber was set alight: the whole chamber burns, and the clock starts for the other one. */
	static void chamberLit(ServerLevel level, EggSac sac) {
		Brood b = BROODS.computeIfAbsent(sac.nest(), k -> new Brood());
		int c = sac.chamber() & 1;
		for (EggSac s : sacs(level, sac, c)) s.burnNow();
		if (b.lit[c] >= 0) return;
		b.lit[c] = level.getGameTime();
		int other = 1 - c;
		if (b.lit[other] >= 0 && !b.settled) {
			b.settled = true;
			b.cleared = b.lit[c] - b.lit[other] <= NestSettings.SAC_WINDOW.ticks();
			if (b.cleared) {
				tell(level, sac, Component.translatable("lanternring.nest.brood_burned"));
				level.playSound(null, sac.getX(), sac.getY(), sac.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 2f, 0.6f);
			}
		} else if (!b.settled) {
			tell(level, sac, Component.translatable("lanternring.nest.brood_clock", NestSettings.SAC_WINDOW.text()));
		}
	}

	/** Every sac of one nest's chamber near the one given. */
	private static List<EggSac> sacs(ServerLevel level, EggSac near, int chamber) {
		return level.getEntitiesOfClass(EggSac.class, near.getBoundingBox().inflate(64, 16, 64), s -> s.nest() == near.nest() && (s.chamber() & 1) == chamber);
	}

	private static void tell(ServerLevel level, EggSac near, Component what) {
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, near.getBoundingBox().inflate(72, 24, 72), p -> !p.isSpectator())) p.sendSystemMessage(what, true);
	}

	/** Whether the Queen still has a brood to call: not if both chambers were burned in time. */
	static boolean broodLeft(BroodQueen q) {
		NestPlan p = q.plan();
		if (p == null) return true;
		Brood b = BROODS.get(p.origin.asLong());
		return b == null || !b.cleared;
	}

	/** For tests and the handover: a nest's chambers burned together. */
	public static boolean cleared(long nest) {
		Brood b = BROODS.get(nest);
		return b != null && b.cleared;
	}

	/** The Queen is roused: web starts closing the tunnel behind the players (once per nest per server run). */
	static void closeBehind(ServerLevel level, NestPlan plan) {
		if (NestSettings.WEBS_CLOSE.get() <= 0 || !CLOSED.add(plan.origin.asLong())) return;
		CLOSING.add(new Closing(level, plan.wayBack()));
	}

	static void queenDead(ServerLevel level, NestPlan plan) {
		BlockPos h = plan.hall();
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(h).inflate(64, 24, 64), p -> !p.isSpectator()))
			p.sendSystemMessage(Component.translatable("lanternring.nest.queen_dead"), true);
	}

	static void rescued(ServerLevel level, SilkCocoon c, Villager v) {
		rescued++;
	}

	public static int rescuedCount() {
		return rescued;
	}

	static void tick(ServerLevel level) {
		long now = level.getGameTime();
		for (var e : BROODS.entrySet()) {
			Brood b = e.getValue();
			if (b.settled) continue;
			for (int c = 0; c < 2; c++) {
				if (b.lit[c] < 0 || b.lit[1 - c] >= 0 || now - b.lit[c] <= NestSettings.SAC_WINDOW.ticks()) continue;
				// Too slow: the other chamber's sacs split and the brood pours out.
				b.settled = true;
				int late = 1 - c;
				for (EggSac s : level.getEntitiesOfClass(EggSac.class, everywhere(level), s -> s.nest() == e.getKey() && (s.chamber() & 1) == late)) s.hatchNow();
			}
		}
		for (Iterator<Closing> it = CLOSING.iterator(); it.hasNext(); ) {
			Closing c = it.next();
			if (c.level != level) continue;
			c.owed += NestSettings.WEBS_CLOSE.f() / 20f;
			while (c.owed >= 1 && c.next < c.cells.size()) {
				BlockPos at = c.cells.get(c.next++);
				if (!level.isLoaded(at) || !level.getBlockState(at).isAir()) continue;
				c.owed -= 1;
				level.setBlock(at, Blocks.COBWEB.defaultBlockState(), 3);
				if (c.next % 4 == 0) level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.HOSTILE, 0.9f, 0.6f);
			}
			if (c.next >= c.cells.size()) it.remove();
		}
	}

	private static AABB everywhere(ServerLevel level) {
		return new AABB(-3.0e7, level.getMinY(), -3.0e7, 3.0e7, level.getMaxY(), 3.0e7);
	}

	static void clear() {
		BROODS.clear();
		CLOSING.clear();
		CLOSED.clear();
		rescued = 0;
	}

	/** Tests: forget one nest's brood record and closing. */
	public static void forget(long nest) {
		BROODS.remove(nest);
		CLOSED.remove(nest);
	}
}
