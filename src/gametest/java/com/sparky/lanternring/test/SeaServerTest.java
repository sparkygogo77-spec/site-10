package com.sparky.lanternring.test;

import com.sparky.lanternring.mob.Beast;
import com.sparky.lanternring.mob.Beasts;
import com.sparky.lanternring.mob.Kraken;
import com.sparky.lanternring.mob.Megalodon;
import com.sparky.lanternring.mob.SeaSettings;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * SEAPOLISH: the kraken and the megalodon in real block water, with two players. The kraken inks, crushes a boat and
 * drags its rider under; his own blows barely help, a friend's cut sets him free. The megalodon circles before it
 * charges, breaches at a boat and bites it apart, and comes to blood in the water. Neither floats with its back out of
 * the sea; in water shallower than its body it lies on the seabed. Every number is a setting /sea changes.
 */
public class SeaServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** A pool {@code deep} blocks deep, {@code r} round, far from everything; returns the middle of its floor. */
	private static synchronized Vec3 pool(GameTestHelper h, int r, int deep) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-46008 - 256 * made++, 150, -32008);
		for (int x = (o.getX() - r - 16) >> 4; x <= (o.getX() + r + 16) >> 4; x++)
			for (int z = (o.getZ() - r - 16) >> 4; z <= (o.getZ() + r + 16) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			level.setBlock(o.offset(x, -deep, z), Blocks.STONE.defaultBlockState(), 2);
			for (int y = -deep + 1; y <= 0; y++) level.setBlock(o.offset(x, y, z), Blocks.WATER.defaultBlockState(), 2);
			for (int y = 1; y < 30; y++) if (!level.getBlockState(o.offset(x, y, z)).isAir()) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
		}
		return Vec3.atBottomCenterOf(o.below(deep - 1));
	}

	private static void when(GameTestHelper h, Vec3 o, Runnable then, java.util.function.IntPredicate at) {
		int[] t = {0, 0};
		h.onEachTick(() -> {
			if (t[0] >= 0) {
				if (h.getLevel().isPositionEntityTicking(BlockPos.containing(o)) && ++t[0] > 3) {
					t[0] = -1;
					then.run();
				}
				return;
			}
			if (at.test(++t[1])) h.succeed();
		});
	}

	private static <T extends Entity> T put(GameTestHelper h, EntityType<T> type, Vec3 at, boolean ai) {
		T e = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		if (e instanceof Mob m) {
			m.setNoAi(!ai);
			m.setPersistenceRequired();
		}
		h.getLevel().addFreshEntity(e);
		return e;
	}

	/** What it is doing, for a failure: its target and running goals. */
	private static String mind(Mob m) {
		return " target " + m.getTarget() + " ai " + !m.isNoAi() + " goals " + m.goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList();
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = false;
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	private static AbstractBoat boat(GameTestHelper h, Vec3 at, ServerPlayer rider) {
		AbstractBoat b = put(h, EntityTypes.OAK_BOAT, at, false);
		rider.startRiding(b, true, true);
		return b;
	}

	/** Two players: A in a boat, B swimming by. The kraken inks, crushes the boat, takes A under; B cuts him free. */
	@GameTest(maxTicks = 700)
	public void krakenTakesARiderAndAFriendCutsHimFree(GameTestHelper h) {
		Vec3 o = pool(h, 22, 22);
		double surface = o.y + 22;
		Kraken[] k = new Kraken[1];
		ServerPlayer[] p = new ServerPlayer[2];
		AbstractBoat[] boat = new AbstractBoat[1];
		int[] at = {-1, -1};
		boolean[] inked = new boolean[1];
		float[] before = new float[2];
		when(h, o, () -> {
			p[0] = player(h, new Vec3(o.x + 4, surface, o.z + 6));
			boat[0] = boat(h, new Vec3(o.x + 4, surface - 0.4, o.z + 6), p[0]);
			p[1] = player(h, new Vec3(o.x - 4, surface - 2, o.z + 6));
			k[0] = put(h, (EntityType<Kraken>) (EntityType<?>) Beasts.TYPES.get("kraken"), o, true);
			k[0].setTarget(p[0]);
			before[0] = p[0].getHealth();
		}, t -> {
			ServerLevel level = h.getLevel();
			check(h, k[0].isAlive(), "the kraken died");
			inked[0] |= k[0].state() == Beast.SPECIAL;
			if (at[0] < 0 && k[0].held() == p[0]) {
				at[0] = t;
				check(h, inked[0], "it grabbed with no tell (no ink, no raised arms first)");
				check(h, boat[0].isRemoved(), "it took the rider but left his boat whole");
				check(h, p[0].getVehicle() == null, "the rider is still in a boat");
			}
			if (at[0] > 0 && t == at[0] + 60) {
				check(h, p[0].getY() < surface - 4, "it did not drag him under: his feet at " + p[0].getY() + ", the surface at " + surface);
				check(h, p[0].getHealth() < before[0], "its arm did not squeeze him");
				// his own blows only count at a share: not enough to free himself at once
				k[0].hurtServer(level, level.damageSources().playerAttack(p[0]), SeaSettings.K_CUT.f() * 0.9f);
				check(h, k[0].held() == p[0], "his own blow freed him at once: a friend's cut should be what does it");
				before[1] = k[0].getHealth();
			}
			if (at[0] > 0 && t == at[0] + 64) k[0].hurtServer(level, level.damageSources().playerAttack(p[1]), SeaSettings.K_CUT.f());
			if (at[0] > 0 && t == at[0] + 66) {
				check(h, k[0].held() == null, "the friend's cut did not free him");
				check(h, k[0].getHealth() < before[1], "the cut did not hurt the kraken");
				return true;
			}
			check(h, t < 640, "the kraken never took him: state " + k[0].state() + mind(k[0]) + ", it at " + k[0].position() + ", him at " + p[0].position());
			return false;
		});
	}

	/** The megalodon circles its prey (the tell) before its first charge and bite. */
	@GameTest(maxTicks = 700)
	public void megalodonCirclesBeforeItCharges(GameTestHelper h) {
		Vec3 o = pool(h, 34, 20);
		Megalodon[] m = new Megalodon[1];
		ServerPlayer[] p = new ServerPlayer[1];
		double[] turned = {0, Double.NaN};
		boolean[] inRing = {true};
		when(h, o, () -> {
			p[0] = player(h, o.add(0, 9, 0));
			m[0] = put(h, (EntityType<Megalodon>) (EntityType<?>) Beasts.TYPES.get("megalodon"), o.add(26, 6, 0), true);
			m[0].setTarget(p[0]);
		}, t -> {
			double a = Math.atan2(m[0].getZ() - p[0].getZ(), m[0].getX() - p[0].getX());
			if (m[0].hunt == Megalodon.CIRCLE) {
				if (!Double.isNaN(turned[1])) turned[0] += Math.abs(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(a - turned[1])));
				double flat = Math.hypot(m[0].getX() - p[0].getX(), m[0].getZ() - p[0].getZ());
				if (turned[0] > 45) inRing[0] &= flat < SeaSettings.M_CIRCLE_RADIUS.get() + 7;
			}
			turned[1] = a;
			if (m[0].hunt == Megalodon.BITE) {
				check(h, turned[0] > 90, "it charged after circling only " + (int) turned[0] + "°");
				check(h, inRing[0], "it did not keep to a ring round him while circling");
				return true;
			}
			check(h, t < 640, "it never bit: hunt " + m[0].hunt + mind(m[0]) + ", circled " + (int) turned[0] + "°, at " + m[0].position());
			return false;
		});
	}

	/** At a boat it comes from below: a breach out of the water, the boat bitten apart, and back into the sea. */
	@GameTest(maxTicks = 900)
	public void megalodonBreachesAndBitesABoat(GameTestHelper h) {
		Vec3 o = pool(h, 34, 22);
		double surface = o.y + 22;
		Megalodon[] m = new Megalodon[1];
		ServerPlayer[] p = new ServerPlayer[1];
		AbstractBoat[] boat = new AbstractBoat[1];
		boolean[] out = new boolean[1];
		float[] before = new float[1];
		when(h, o, () -> {
			p[0] = player(h, new Vec3(o.x, surface, o.z));
			boat[0] = boat(h, new Vec3(o.x, surface - 0.4, o.z), p[0]);
			m[0] = put(h, (EntityType<Megalodon>) (EntityType<?>) Beasts.TYPES.get("megalodon"), o.add(24, 8, 0), true);
			m[0].setTarget(p[0]);
			before[0] = p[0].getHealth();
		}, t -> {
			out[0] |= m[0].getY() > surface - m[0].getBbHeight() * 0.5;
			if (out[0] && boat[0].isRemoved() && m[0].hunt == Megalodon.RETREAT) {
				check(h, p[0].getHealth() < before[0], "the breach broke the boat but did not bite him");
				check(h, m[0].isInWater(), "it did not fall back into the sea");
				return true;
			}
			check(h, t < 840, "no breach through the boat: hunt " + m[0].hunt + mind(m[0]) + ", out of the water " + out[0] + ", boat whole " + !boat[0].isRemoved() + ", it at " + m[0].position());
			return false;
		});
	}

	/** Blood in the water brings it: a fish cut 55 blocks off is what it goes for. */
	@GameTest(maxTicks = 500)
	public void bloodInTheWaterDrawsTheMegalodon(GameTestHelper h) {
		Vec3 o = pool(h, 40, 14);
		Megalodon[] m = new Megalodon[1];
		LivingEntity[] fish = new LivingEntity[1];
		double[] start = new double[1];
		when(h, o, () -> {
			m[0] = put(h, (EntityType<Megalodon>) (EntityType<?>) Beasts.TYPES.get("megalodon"), o.add(-30, 3, 0), true);
			fish[0] = put(h, EntityTypes.SALMON, o.add(25, 6, 0), false);
			start[0] = m[0].distanceTo(fish[0]);
		}, t -> {
			if (t == 5) fish[0].hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 1);
			if (m[0].getTarget() == fish[0] && m[0].distanceTo(fish[0]) < start[0] - 20) return true;
			check(h, t < 460, "blood 55 blocks off did not bring it:" + mind(m[0]) + ", " + (int) m[0].distanceTo(fish[0]) + " blocks off (from " + (int) start[0] + ")");
			return false;
		});
	}

	/** Real water: in water shallower than its body it lies on the seabed; in deep water its back is held under. */
	@GameTest(maxTicks = 300)
	public void seaBeastsLieInTheWaterNotOnIt(GameTestHelper h) {
		Vec3 shallow = pool(h, 24, 5), deep = pool(h, 24, 20);
		Beast[] b = new Beast[3];
		when(h, deep, () -> {
			b[0] = put(h, Beasts.TYPES.get("kraken"), shallow.add(-8, 3, 0), true);
			b[1] = put(h, Beasts.TYPES.get("megalodon"), shallow.add(10, 3, 0), true);
			// its back four blocks out of the deep pool
			b[2] = put(h, Beasts.TYPES.get("megalodon"), deep.add(0, 20 - b[1].getBbHeight() + 4, 0), true);
		}, t -> {
			if (t < 160) return false;
			for (int i = 0; i < 2; i++) check(h, b[i].getY() - shallow.y < 0.7, b[i].kind.id + " floats in water shallower than its body: feet " + (b[i].getY() - shallow.y) + " above the seabed");
			check(h, b[2].getY() + b[2].getBbHeight() <= deep.y + 20 + 0.2, "the megalodon's back stays out of the sea: top " + (b[2].getY() + b[2].getBbHeight()) + ", surface " + (deep.y + 20));
			for (Beast x : b) check(h, x.getY() >= (x == b[2] ? deep.y : shallow.y) - 0.01, x.kind.id + " went through the seabed");
			return true;
		});
	}

	/** Every number is a setting, changed in game by /sea set. */
	@GameTest(maxTicks = 20)
	public void seaNumbersAreSettings(GameTestHelper h) {
		var server = h.getLevel().getServer();
		var v = SeaSettings.ALL.get("megaSwimSound");
		double was = v.get();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "sea set megaSwimSound 3.3");
		double now = v.get();
		v.set(was);
		SeaSettings.save();
		check(h, Math.abs(now - 3.3) < 1e-6, "/sea set did not change the setting: " + now);
		check(h, SeaSettings.ALL.size() >= 25, "only " + SeaSettings.ALL.size() + " sea settings");
		h.succeed();
	}
}
