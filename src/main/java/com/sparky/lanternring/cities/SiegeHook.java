package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.Plot.Spot;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: the one place a siege night (package siege) meets a city. The city calls in three times: every tick of a
 * running town, when it asks whether something is an enemy, and at the top of a fighter's turn while the bell goes. The rest
 * is what a siege may read and change here: the town's shape, its helpers, its stalls, and the rebuilding of what burned.
 */
public final class SiegeHook {
	/** What a siege says about one fighter this tick. */
	public static final int NONE = 0, GUN = 1, DOWN = 2;

	public interface Listener {
		void tick(Town town);

		/** One of a siege's horde at this town: an enemy wherever it stands, outside the wall too. */
		boolean foe(Town town, LivingEntity e);

		/** {@link #GUN}, {@link #DOWN} or {@link #NONE} for this fighter now. */
		int part(Townsman t, Town town);

		/** A gunner's shot at his foe; returns the ticks until he may shoot again. */
		int fire(Townsman t, Town town, LivingEntity foe);

		/** The gun he carries, for his hands. */
		ItemStack gun(Town town);
	}

	public static volatile @Nullable Listener listener;

	private SiegeHook() {
	}

	// ---- called by the city ---------------------------------------------------------------------------------------------

	static void tick(Town town) {
		Listener l = listener;
		if (l != null) l.tick(town);
	}

	static boolean foe(Town town, LivingEntity e) {
		Listener l = listener;
		return l != null && l.foe(town, e);
	}

	/** At the top of Defence.step: true when the siege had him this tick (lying wounded, or on the wall with a gun). */
	static boolean fighter(Townsman t, Town town, ServerLevel level) {
		Listener l = listener;
		if (l == null) return false;
		int part = l.part(t, town);
		if (part == DOWN) {
			t.getNavigation().stop();
			t.foe = null;
			t.think("I'm down. Help me up...");
			return true;
		}
		if (part != GUN) return false;
		gunner(t, town, l);
		return true;
	}

	/** Up to the nearest free tower top or wall walk with the town's gun; from there he shoots whatever comes. */
	private static void gunner(Townsman t, Town town, Listener l) {
		if (!t.armed) {
			t.armed = true;
			if (t.isSleeping()) t.stopSleeping();
			t.setItemSlot(EquipmentSlot.MAINHAND, l.gun(town));
			t.setItemSlot(EquipmentSlot.HEAD, new ItemStack(town.rank >= 2 ? Items.IRON_HELMET : Items.LEATHER_HELMET));
			for (EquipmentSlot s : EquipmentSlot.values()) t.setDropChance(s, 0);
			t.think("Rifle. Up on the wall.");
		}
		if (t.guardCd > 0) t.guardCd--;
		if (t.foe == null || !t.foe.isAlive() || t.tickCount % 30 == 0) t.foe = town.foeFor(t);
		if (t.post == null && t.tickCount % 20 == 0) t.post = town.post(t);
		LivingEntity foe = t.foe;
		if (t.post != null && town.pos(t.post).distToCenterSqr(t.position()) > 2.5) {
			t.walkTo(t.post, 0.75);
			t.think("To the wall!");
		} else t.getNavigation().stop();
		if (foe == null) {
			t.think("Eyes out. They're coming.");
			return;
		}
		t.getLookControl().setLookAt(foe, 40, 40);
		if (t.guardCd == 0 && t.distanceTo(foe) < 64 && t.hasLineOfSight(foe)) {
			t.think(foe.getBbHeight() > 3 ? "The big one! Get round its back!" : "Got one in my sights.");
			t.guardCd = l.fire(t, town, foe);
		}
	}

	// ---- what a siege may read ------------------------------------------------------------------------------------------

	/** The wall's top over the paving: a stockade, a wall, a wall with battlements, a high wall (as CityPlan builds it). */
	public static int wallTop(Town town) {
		return town.rank == 0 ? 4 : town.rank == 3 ? 8 : 5;
	}

	/** Every gate: {x, y, z, way out (3D data value)}, y the first air over the road in the middle of its opening. */
	public static List<int[]> gates(Town town) {
		List<int[]> out = new ArrayList<>();
		ServerLevel level = town.level;
		for (int[] g : town.built.plan.gates) {
			int x = town.city.x() + g[0], z = town.city.z() + g[1];
			// The gate's floor is its own land's: the first air over its stone, looked for from above the plan's level.
			BlockPos p = new BlockPos(x, town.city.y() + town.built.plan.level(g[0], g[1]) + 6, z);
			for (int i = 0; i < 14 && level.getBlockState(p.below()).isAir(); i++) p = p.below();
			for (int i = 0; i < 8 && !level.getBlockState(p).isAir(); i++) p = p.above();
			Direction way = g[2] > 0 ? Direction.EAST : g[2] < 0 ? Direction.WEST : g[3] > 0 ? Direction.SOUTH : Direction.NORTH;
			out.add(new int[] {p.getX(), p.getY(), p.getZ(), way.get3DDataValue()});
		}
		return out;
	}

	public static @Nullable BlockPos heart(Town town) {
		Spot w = town.first("well", "well");
		return w == null ? null : town.pos(w);
	}

	/** Players who fought beside the town (they may be taught). */
	public static Set<UUID> helpers(Town town) {
		return town.helpers;
	}

	/** The stalls are filled to the top and open: the cheapest the market ever is. */
	public static void restock(Town town) {
		for (String good : new ArrayList<>(town.stock.keySet())) {
			town.deliver(good, 12);
			town.open(good);
		}
	}

	/** Bare boards: nothing on any stall. */
	public static void strip(Town town) {
		for (String good : new ArrayList<>(town.stock.keySet())) {
			town.stock.put(good, 0);
			town.close(good);
		}
	}

	public static void think(Townsman t, String s) {
		t.think(s);
	}

	/**
	 * Puts back up to {@code n} blocks of the city as it was built (nearest the middle first), and puts out its fires.
	 * Returns how many were put back; 0 when it is whole.
	 */
	public static int rebuild(Town town, int n) {
		ServerLevel level = town.level;
		List<long[]> todo = new ArrayList<>();
		town.built.plan.plot.blocks.forEach((k, what) -> {
			BlockPos p = new BlockPos(town.city.x() + Plot.kx(k), town.city.y() + Plot.ky(k), town.city.z() + Plot.kz(k));
			if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return;
			var want = CityStamp.state(what);
			var now = level.getBlockState(p);
			if (now.is(net.minecraft.world.level.block.Blocks.FIRE)) level.removeBlock(p, false);
			if (want.isAir() || now.getBlock() == want.getBlock() || !level.getBlockState(p).canBeReplaced()) return;
			todo.add(new long[] {k, (long) Plot.kx(k) * Plot.kx(k) + (long) Plot.kz(k) * Plot.kz(k)});
		});
		todo.sort((a, b) -> Long.compare(a[1], b[1]));
		int done = 0;
		for (long[] t : todo) {
			if (done >= n) break;
			long k = t[0];
			BlockPos p = new BlockPos(town.city.x() + Plot.kx(k), town.city.y() + Plot.ky(k), town.city.z() + Plot.kz(k));
			level.setBlock(p, CityStamp.state(town.built.plan.plot.blocks.get(k)), 2);
			done++;
		}
		return done;
	}

	/** Roofs and floors that would burn: wooden blocks with air over them, for a fallen city's fires. */
	public static List<BlockPos> tinder(Town town, int most, net.minecraft.util.RandomSource r) {
		List<BlockPos> l = new ArrayList<>();
		List<Long> keys = new ArrayList<>(town.built.plan.plot.blocks.keySet());
		if (keys.isEmpty()) return l;
		for (int i = 0; i < most * 40 && l.size() < most; i++) {
			long k = keys.get(r.nextInt(keys.size()));
			String what = town.built.plan.plot.blocks.get(k);
			if (!(what.contains("planks") || what.contains("log") || what.contains("wood") || what.contains("wool") || what.contains("stairs") && !what.contains("brick"))) continue;
			BlockPos p = new BlockPos(town.city.x() + Plot.kx(k), town.city.y() + Plot.ky(k) + 1, town.city.z() + Plot.kz(k));
			if (town.level.getBlockState(p).isAir() && !l.contains(p)) l.add(p);
		}
		return l;
	}
}
