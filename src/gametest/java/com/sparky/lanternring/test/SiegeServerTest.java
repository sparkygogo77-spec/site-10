package com.sparky.lanternring.test;

import com.sparky.lanternring.siege.Siege;
import com.sparky.lanternring.siege.SiegeBrute;
import com.sparky.lanternring.siege.SiegeNights;
import com.sparky.lanternring.siege.SiegeSettings;
import com.sparky.lanternring.siege.SiegeSite;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🏰 SIEGENIGHT: a whole siege, with two players, on a small stone fort far from everything: the gate's bars drop at the
 * omen, the horde is bigger for two than for one, its walkers come for the wall and chip it, waves come and the brute with
 * the last, and when the defenders (the test strikes for them) have cut them all down the city is held and both players
 * are paid. Beside it: a townsman knocked down and got up by a crouching player, a lost fort that burns, a door battered
 * in, a quick barricade, and the off switch.
 */
public class SiegeServerTest {
	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** Small numbers so a siege runs in a test's time. */
	private static SiegeSettings quick() {
		SiegeSettings s = SiegeSettings.NOW.copy();
		s.enabled = true;
		s.omen_s = 0.6;
		s.waves = 2;
		s.wave_base = 2;
		s.per_player = 2;
		s.wave_growth = 0;
		s.lull_s = 0.5;
		s.runner_share = 0.2;
		s.ladder_share = 0.35;
		s.breaker_share = 0.45;
		s.ram_from_wave = 2;
		s.rams = 1;
		s.spawn_out = 8;
		s.brute_health = 60;
		s.brute_per_player = 0;
		s.heart_hold_s = 600;
		s.revive_s = 0.5;
		s.downed_s = 60;
		s.door_blows = 3;
		s.reward_emeralds = 2;
		s.burn_fires = 12;
		return s;
	}

	/**
	 * A stone fort: a floor of planks inside (it can burn), walls {@code top} high on a square {@code half} out from the
	 * middle, one gate north three wide and three high. Its chunks are kept loaded. Returns the site.
	 */
	private static SiegeSite fort(GameTestHelper h, BlockPos o, int half, int top, List<? extends LivingEntity> folk) {
		ServerLevel level = h.getLevel();
		int r = half + 26;
		for (int x = (o.getX() - r) >> 4; x <= (o.getX() + r) >> 4; x++) for (int z = (o.getZ() - r) >> 4; z <= (o.getZ() + r) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			boolean in = Math.abs(x) < half && Math.abs(z) < half;
			level.setBlock(o.offset(x, 0, z), (in ? Blocks.OAK_PLANKS : Blocks.STONE).defaultBlockState(), 2);
			for (int y = 1; y < 24; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
			boolean wall = Math.max(Math.abs(x), Math.abs(z)) == half;
			if (wall) for (int y = 1; y <= top; y++) level.setBlock(o.offset(x, y, z), Blocks.COBBLESTONE.defaultBlockState(), 2);
		}
		for (int a = -1; a <= 1; a++) for (int y = 1; y <= 3; y++) level.setBlock(o.offset(a, y, -half), Blocks.AIR.defaultBlockState(), 2);
		SiegeSite.Gate gate = new SiegeSite.Gate(o.offset(0, 1, -half), Direction.NORTH, 3, 3);
		return new SiegeSite(o.asLong(), "Testhold", o.above(), half, top, false, List.of(gate), o.offset(0, 1, 2),
				() -> folk.stream().filter(f -> !f.isRemoved()).toList(), null);
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = true;
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	private static Villager villager(GameTestHelper h, Vec3 at) {
		Villager v = EntityTypes.VILLAGER.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		v.snapTo(at.x, at.y, at.z, 0, 0);
		v.setPersistenceRequired();
		h.getLevel().addFreshEntity(v);
		return v;
	}

	/** Runs {@code then} once the place is ticking, and {@code at} each tick after until it says done. */
	private static void when(GameTestHelper h, BlockPos o, Runnable then, java.util.function.IntPredicate at) {
		int[] t = {0, 0};
		h.onEachTick(() -> {
			if (t[0] >= 0) {
				if (h.getLevel().isPositionEntityTicking(o) && ++t[0] > 3) {
					t[0] = -1;
					then.run();
				}
				return;
			}
			if (at.test(++t[1])) h.succeed();
		});
	}

	private static void clear(Siege g) {
		if (g != null && !g.over()) g.end(true);
	}

	/** The whole siege with two players: bars, a bigger horde, a chipped wall, both waves, the brute, the city held, both paid. */
	@GameTest(maxTicks = 2400)
	public void twoPlayersHoldTheCity(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 41000);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 7, 4, folk);
		SiegeSettings s = quick();
		check(h, s.waveSize(1, 2) > s.waveSize(1, 1), "the horde does not grow with the players: " + s.waveSize(1, 1) + " for one, " + s.waveSize(1, 2) + " for two");
		ServerPlayer[] p = new ServerPlayer[2];
		Siege[] g = new Siege[1];
		boolean[] seen = new boolean[4]; // bars down, wall chipped, brute came, both in the bar
		int[] killer = {0};
		java.util.Map<Integer, Integer> born = new java.util.HashMap<>();
		when(h, o, () -> {
			p[0] = player(h, Vec3.atBottomCenterOf(o.offset(-2, 1, 1)));
			p[1] = player(h, Vec3.atBottomCenterOf(o.offset(2, 1, 1)));
			for (int i = 0; i < 3; i++) folk.add(villager(h, Vec3.atBottomCenterOf(o.offset(-2 + i * 2, 1, 4))));
			g[0] = Siege.start(h.getLevel(), site, true, s);
			check(h, g[0] != null, "the siege did not start");
		}, t -> {
			Siege x = g[0];
			ServerLevel level = h.getLevel();
			if (level.getBlockState(o.offset(0, 3, -7)).is(Blocks.IRON_BARS)) seen[0] = true;
			for (int dx = -7; dx <= 7 && !seen[1]; dx++) for (int y = 1; y <= 4; y++) for (int[] w : new int[][] {{dx, -7}, {dx, 7}, {-7, dx}, {7, dx}}) {
				if (Math.abs(w[0]) <= 1 && w[1] == -7 && y <= 3) continue;
				if (!level.getBlockState(o.offset(w[0], y, w[1])).is(Blocks.COBBLESTONE)) seen[1] = true;
			}
			if (x.brute() != null) seen[2] = true;
			if (x.bar().getPlayers().size() == 2) seen[3] = true;
			if (x.wave() == 1 && t < 200) check(h, x.horde().size() <= s.waveSize(1, 2) + 1, "more came than a wave for two: " + x.horde().size());
			// The defenders: anything of the horde that has been up for a while is cut down, by each player in turn.
			for (Mob m : new ArrayList<>(x.horde())) {
				int b = born.computeIfAbsent(m.getId(), k -> t);
				boolean wallOk = seen[1] || t > 1500;
				if (t - b > (m instanceof SiegeBrute ? 120 : wallOk ? 60 : 420)) {
					ServerPlayer by = p[killer[0]++ % 2];
					m.hurtServer(level, level.damageSources().playerAttack(by), 10000);
				}
			}
			if (!x.over()) return false;
			check(h, x.phase() == Siege.Phase.WON || x.phase() == Siege.Phase.ENDED, "the city was not held: " + x.status());
			check(h, seen[0], "the gate's bars never came down");
			check(h, seen[1], "nothing of the horde ever chipped the wall");
			check(h, seen[2], "no brute came with the last wave");
			check(h, seen[3], "the siege bar was not shown to both players");
			if (x.phase() != Siege.Phase.ENDED && t < 2300 && (p[0].getInventory().countItem(Items.EMERALD) == 0 || p[1].getInventory().countItem(Items.EMERALD) == 0)) return false;
			for (ServerPlayer pl : p) {
				check(h, x.fought().contains(pl.getUUID()), pl.getName().getString() + " is not counted as having fought");
				check(h, pl.getInventory().countItem(Items.EMERALD) >= s.reward_emeralds, pl.getName().getString() + " was not paid: " + pl.getInventory().countItem(Items.EMERALD) + " emeralds");
			}
			for (ServerPlayer pl : p) pl.discard();
			return true;
		});
	}

	/** A townsman struck down lies wounded instead of dying; a player crouching beside him gets him up. */
	@GameTest(maxTicks = 400)
	public void downedTownsmanIsGotUp(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 41400);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 6, 3, folk);
		SiegeSettings s = quick();
		s.omen_s = 600;
		Siege[] g = new Siege[1];
		ServerPlayer[] p = new ServerPlayer[1];
		int[] at = {-1};
		when(h, o, () -> {
			folk.add(villager(h, Vec3.atBottomCenterOf(o.offset(0, 1, 2))));
			p[0] = player(h, Vec3.atBottomCenterOf(o.offset(3, 1, 2)));
			g[0] = Siege.start(h.getLevel(), site, true, s);
		}, t -> {
			Villager v = folk.get(0);
			ServerLevel level = h.getLevel();
			if (t == 5) v.hurtServer(level, level.damageSources().generic(), 1000);
			if (t == 10) {
				check(h, v.isAlive(), "the townsman died instead of going down");
				check(h, g[0].isDowned(v), "the townsman is not down");
				check(h, v.getPose() == Pose.SLEEPING, "the townsman is not lying down: " + v.getPose());
				p[0].snapTo(v.getX() + 1, v.getY(), v.getZ(), 0, 0);
				p[0].setShiftKeyDown(true);
				at[0] = t;
			}
			if (at[0] < 0 || t < at[0] + s.ticks(s.revive_s) + 4) return false;
			check(h, !g[0].isDowned(v) && v.isAlive(), "crouching beside him did not get him up");
			check(h, v.getPose() != Pose.SLEEPING, "he is still lying down");
			check(h, g[0].fought().contains(p[0].getUUID()), "getting him up did not count as fighting");
			clear(g[0]);
			p[0].discard();
			return true;
		});
	}

	/** A lost fort burns: fires catch on its floor. */
	@GameTest(maxTicks = 400)
	public void lostFortBurns(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 41800);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 6, 3, folk);
		SiegeSettings s = quick();
		Siege[] g = new Siege[1];
		ServerPlayer[] p = new ServerPlayer[1];
		when(h, o, () -> {
			p[0] = player(h, Vec3.atBottomCenterOf(o.offset(0, 1, 0)));
			g[0] = Siege.start(h.getLevel(), site, true, s);
			g[0].end(false);
		}, t -> {
			if (t < 60) return false;
			int fires = 0;
			for (BlockPos b : BlockPos.betweenClosed(o.offset(-6, 0, -6), o.offset(6, 4, 6))) if (h.getLevel().getBlockState(b).is(Blocks.FIRE)) fires++;
			if (fires == 0 && t < 200) return false;
			check(h, fires > 0, "the lost fort did not burn");
			check(h, g[0].phase() == Siege.Phase.LOST || g[0].phase() == Siege.Phase.ENDED, "the siege is not lost: " + g[0].status());
			for (BlockPos b : BlockPos.betweenClosed(o.offset(-6, 0, -6), o.offset(6, 4, 6))) if (h.getLevel().getBlockState(b).is(Blocks.FIRE)) h.getLevel().setBlock(b, Blocks.AIR.defaultBlockState(), 2);
			p[0].discard();
			return true;
		});
	}

	/** Blows: stone is chipped a bite at a time; a door takes its blows and gives. */
	@GameTest(maxTicks = 200)
	public void wallsChipAndDoorsGive(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 42200);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 6, 3, folk);
		SiegeSettings s = quick();
		s.omen_s = 600;
		Siege[] g = new Siege[1];
		ServerPlayer[] p = new ServerPlayer[1];
		BlockPos wall = o.offset(3, 1, 6), door = o.offset(-3, 1, 6);
		when(h, o, () -> {
			ServerLevel level = h.getLevel();
			p[0] = player(h, Vec3.atBottomCenterOf(o.offset(0, 1, 0)));
			level.setBlock(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
			level.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
			g[0] = Siege.start(level, site, true, s);
		}, t -> {
			ServerLevel level = h.getLevel();
			Vec3 from = Vec3.atCenterOf(wall.south(2));
			if (t == 2) {
				g[0].blow(wall, 0.6, p[0], from);
				check(h, !level.getBlockState(wall).is(Blocks.COBBLESTONE), "a claw at the wall took nothing out of it");
				for (int i = 0; i < s.door_blows; i++) g[0].blow(door, 0.6, p[0], Vec3.atCenterOf(door.south(2)));
			}
			if (t < 6) return false;
			check(h, !level.getBlockState(door).is(Blocks.OAK_DOOR) && !level.getBlockState(door.above()).is(Blocks.OAK_DOOR), "the door stood " + s.door_blows + " blows");
			clear(g[0]);
			p[0].discard();
			return true;
		});
	}

	/** Crouching with planks at a siege puts up a barricade, a block at a time, and takes the planks. */
	@GameTest(maxTicks = 200)
	public void plankBarricadeGoesUp(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 42600);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 6, 3, folk);
		SiegeSettings s = quick();
		s.omen_s = 600;
		Siege[] g = new Siege[1];
		ServerPlayer[] p = new ServerPlayer[1];
		BlockPos floor = o.offset(0, 0, -2);
		when(h, o, () -> {
			p[0] = player(h, Vec3.atBottomCenterOf(o.offset(0, 1, 1)));
			p[0].setYRot(180);
			p[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPRUCE_PLANKS, 10));
			p[0].setShiftKeyDown(true);
			g[0] = Siege.start(h.getLevel(), site, true, s);
			InteractionResult r = SiegeNights.barricade(p[0], h.getLevel(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false));
			check(h, r.consumesAction(), "the barricade was not taken up: " + r);
		}, t -> {
			if (t < s.barricade_blocks * 2 + 30) return false;
			int planks = 0;
			for (BlockPos b : BlockPos.betweenClosed(o.offset(-2, 1, -3), o.offset(2, 3, -1))) if (h.getLevel().getBlockState(b).is(Blocks.SPRUCE_PLANKS)) planks++;
			check(h, planks == s.barricade_blocks, "the barricade has " + planks + " blocks, not " + s.barricade_blocks);
			check(h, p[0].getMainHandItem().getCount() == 10 - s.barricade_blocks, "the planks were not used: " + p[0].getMainHandItem().getCount() + " left");
			clear(g[0]);
			p[0].discard();
			return true;
		});
	}

	/** The off switch: no siege starts. */
	@GameTest(maxTicks = 40)
	public void offSwitchStopsSieges(GameTestHelper h) {
		BlockPos o = new BlockPos(-71000, 150, 43000);
		List<Villager> folk = new ArrayList<>();
		SiegeSite site = fort(h, o, 6, 3, folk);
		SiegeSettings s = quick();
		s.enabled = false;
		check(h, Siege.start(h.getLevel(), site, true, s) == null, "a siege started with sieges off");
		s.enabled = true;
		Siege g = Siege.start(h.getLevel(), site, true, s);
		check(h, g != null, "a siege did not start with sieges on");
		check(h, Siege.start(h.getLevel(), site, true, s) == null, "a second siege started on the same city");
		g.end(true);
		h.succeed();
	}
}
