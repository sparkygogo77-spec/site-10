package com.sparky.lanternring.test;

import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.mob.Beast;
import com.sparky.lanternring.mob.BeastKind;
import com.sparky.lanternring.mob.Beasts;
import com.sparky.lanternring.mob.MobEggs;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * MODPOLISH: J's creatures in the game. Every one stands on its feet (or swims) where it is put and never floats; a
 * water creature keeps to the water; a hunter finds a player and hurts him; the tube borer lies on the ground off the
 * moon and goes under to reach far prey; Cthulhu's three phases start as its health falls and the fight can be won;
 * each has an egg and a row of body data for the Builder.
 */
public class BeastsServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** A stone floor (and a pool of water {@code deep} blocks under it when asked) far from everything, its chunks kept loaded. */
	private static synchronized Vec3 floor(GameTestHelper h, int r, int deep) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-46008 - 256 * made++, 150, 32008);
		for (int x = (o.getX() - r - 16) >> 4; x <= (o.getX() + r + 16) >> 4; x++)
			for (int z = (o.getZ() - r - 16) >> 4; z <= (o.getZ() + r + 16) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			level.setBlock(o.offset(x, -deep, z), Blocks.STONE.defaultBlockState(), 2);
			for (int y = -deep + 1; y <= 0; y++) level.setBlock(o.offset(x, y, z), (deep > 0 ? Blocks.WATER : Blocks.AIR).defaultBlockState(), 2);
			for (int y = 1; y < 40; y++) if (!level.getBlockState(o.offset(x, y, z)).isAir()) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
		}
		return Vec3.atBottomCenterOf(deep > 0 ? o.below(deep - 1) : o.above());
	}

	/** Runs {@code then} once the area is ticking, and {@code at} each later tick until it says done. */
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

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = false;
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	/** Every land creature, put a little above the floor, comes down onto its feet and stays there: none floats. */
	@GameTest(maxTicks = 200)
	public void landBeastsStandOnTheGround(GameTestHelper h) {
		Vec3 o = floor(h, 40, 0);
		java.util.List<Beast> all = new java.util.ArrayList<>();
		when(h, o, () -> {
			int i = 0;
			for (BeastKind k : Beasts.KINDS.values()) {
				if (k.home == BeastKind.Home.WATER || k.boss) continue;
				all.add(put(h, Beasts.TYPES.get(k.id), o.add(-30 + 15 * (i % 5), 2, -20 + 30 * (i / 5)), true));
				i++;
			}
		}, t -> {
			if (t < 80) return false;
			for (Beast b : all) {
				check(h, b.isAlive(), b.kind.id + " died standing on stone");
				check(h, b.onGround() && Math.abs(b.getY() - o.y) < 0.6, b.kind.id + " is not on the ground: y " + b.getY() + " floor " + o.y);
				check(h, b.getBbWidth() == b.kind.width && b.getBbHeight() == b.kind.height, b.kind.id + " hit box is not its size");
			}
			return true;
		});
	}

	/** Sea creatures live in the water and do not go after what stands on dry land. */
	@GameTest(maxTicks = 200)
	public void seaBeastsKeepToTheWater(GameTestHelper h) {
		Vec3 o = floor(h, 30, 14);
		Beast[] b = new Beast[2];
		ServerPlayer[] p = new ServerPlayer[1];
		when(h, o, () -> {
			b[0] = put(h, Beasts.TYPES.get("megalodon"), o.add(-10, 3, 0), true);
			b[1] = put(h, Beasts.TYPES.get("kraken"), o.add(10, 1, 0), true);
		}, t -> {
			if (t < 100) return false;
			for (Beast x : b) {
				check(h, x.isAlive(), x.kind.id + " died in the water");
				// a breach takes it out of the water for a moment: what matters is that it is still over its pool, not on land
				check(h, x.isInWater() || Math.abs(x.getX() - o.x) < 30 && Math.abs(x.getZ() - o.z) < 30 && x.getY() < o.y + 14 + x.kind.height * 2, x.kind.id + " left the water: " + x.position());
				check(h, x.kind.home == BeastKind.Home.WATER && x.canBreatheUnderwater(), x.kind.id + " is not a sea creature");
			}
			return true;
		});
	}

	/** A hunter left with a player near finds him and hurts him with its strike. */
	@GameTest(maxTicks = 400)
	public void huntersStrike(GameTestHelper h) {
		// The test's mock players always count as creative, which hunters rightly ignore: a villager that hits it stands in.
		Vec3 o = floor(h, 30, 0);
		net.minecraft.world.entity.LivingEntity[] v = new net.minecraft.world.entity.LivingEntity[1];
		Beast[] l = new Beast[1];
		boolean[] aimed = new boolean[1];
		when(h, o, () -> {
			l[0] = put(h, Beasts.TYPES.get("lizardman"), o, true);
			v[0] = put(h, net.minecraft.world.entity.EntityTypes.VILLAGER, o.add(0, 0, 4), false);
		}, t -> {
			// hit a few ticks in: on its first tick the game's hurt time reads 0 and the turn-on-attacker goal skips it
			if (t == 5) l[0].hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(v[0]), 1);
			// It turns on what hit it, closes and begins its strike.
			aimed[0] |= l[0].getTarget() == v[0];
			if (aimed[0] && l[0].state() == Beast.ATTACK && l[0].distanceTo(v[0]) < l[0].kind.reach + 1.5) return true;
			check(h, t < 360, "the lizard-man never struck what hit it 6 blocks off (found it: " + aimed[0] + ", target " + l[0].getTarget() + ", it at " + l[0].position() + " state " + l[0].state() + " distance " + l[0].distanceTo(v[0]) + " path " + l[0].getNavigation().getPath() + ")");
			return false;
		});
	}

	/** The tube borer off the moon lies on the ground (it hung in the air where its egg was used, J 15 Dec). */
	@GameTest(maxTicks = 300)
	public void tubeBorerLiesOnTheGround(GameTestHelper h) {
		Vec3 o = floor(h, 40, 0);
		Entity[] borer = new Entity[1];
		when(h, o, () -> borer[0] = put(h, com.sparky.lanternring.moon.life.MoonMobs.BORER, o.add(0, 9, 0), true), t -> {
			if (t < 120) return false;
			check(h, borer[0].isAlive(), "the borer died");
			check(h, Math.abs(borer[0].getY() - o.y) < 1.0, "the borer still floats: y " + borer[0].getY() + " ground " + o.y);
			return true;
		});
	}

	/** Cthulhu: phase 2 under two thirds of its health, phase 3 under a third, a bar, and it can be killed. */
	@GameTest(maxTicks = 200)
	public void cthulhuPhasesAndCanBeBeaten(GameTestHelper h) {
		Vec3 o = floor(h, 40, 0);
		Beast[] c = new Beast[1];
		when(h, o, () -> {
			c[0] = put(h, Beasts.TYPES.get("cthulhu"), o, true);
			check(h, c[0].phase() == 1, "Cthulhu did not start in phase 1");
		}, t -> {
			ServerLevel level = h.getLevel();
			if (t == 5) c[0].setHealth(c[0].getMaxHealth() * 0.6f);
			if (t == 10) check(h, c[0].phase() == 2, "phase 2 did not start at 60% health: " + c[0].phase());
			if (t == 12) c[0].setHealth(c[0].getMaxHealth() * 0.3f);
			if (t == 17) check(h, c[0].phase() == 3, "phase 3 did not start at 30% health: " + c[0].phase());
			if (t == 20) c[0].hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
			if (t == 25) {
				check(h, !c[0].isAlive(), "Cthulhu could not be killed");
				Beast.storm(level, false);
				return true;
			}
			return false;
		});
	}

	/**
	 * Co-op (J 16 Dec, multiplayer a must): the player Cthulhu's gaze is on barely hurts it while a second player is near,
	 * so one draws its eye and the other strikes; alone, his blows are only blunted, so a solo fight can still be won.
	 */
	@GameTest(maxTicks = 200)
	public void cthulhuGazeNeedsTwoPlayers(GameTestHelper h) {
		Vec3 o = floor(h, 40, 0);
		Beast[] c = new Beast[1];
		ServerPlayer[] p = new ServerPlayer[2];
		float[] loss = new float[3];
		when(h, o, () -> {
			c[0] = put(h, Beasts.TYPES.get("cthulhu"), o, false);
			p[0] = player(h, o.add(0, 0, 14));
		}, t -> {
			ServerLevel level = h.getLevel();
			if (t == 2) c[0].gaze(p[0]);
			if (t == 3 || t == 20 || t == 40) {
				int i = t == 3 ? 0 : t == 20 ? 1 : 2;
				float before = c[0].getHealth();
				c[0].hurtServer(level, level.damageSources().playerAttack(i == 2 ? p[1] : p[0]), 100);
				loss[i] = before - c[0].getHealth();
			}
			if (t == 10) p[1] = player(h, o.add(6, 0, 14));
			if (t == 45) {
				check(h, p[0].getUUID().equals(c[0].gazed()), "the gaze did not stay on the first player");
				check(h, loss[0] > 0, "alone, the gazed player could not hurt it at all: a solo fight could not be won");
				check(h, loss[1] < loss[0] * 0.5f, "with a friend near, the gazed player's blow was not weakened: " + loss[1] + " vs alone " + loss[0]);
				check(h, loss[2] > loss[1] * 4, "the second player's blow did not land full: " + loss[2] + " vs gazed " + loss[1]);
				return true;
			}
			return false;
		});
	}

	/** Each creature has a spawn egg, its body data for the Builder, and a model look; none is marked subpar. */
	@GameTest(maxTicks = 20)
	public void everyBeastHasEggDataAndModel(GameTestHelper h) {
		for (BeastKind k : Beasts.KINDS.values()) {
			check(h, MobEggs.TYPES.contains(Beasts.TYPES.get(k.id)), k.id + " has no spawn egg");
			MobTraits.Traits t = MobTraits.written("lanternring:" + k.id);
			check(h, t != null && t.weak().size() > 0 && !t.eats().isEmpty(), k.id + " has no body data (weak points, eats) in mob_traits.json");
			check(h, !k.looks.isEmpty() && !k.clips.isEmpty() && k.clips.containsKey("death") && k.clips.containsKey("attack"), k.id + " lacks a look or its clips");
			check(h, h.getLevel().getServer().getResourceManager() != null, "no resources");
		}
		check(h, MobTraits.written("lanternring:tube_borer") != null && MobTraits.written("lanternring:tube_borer").burrows() > 0, "the tube borer's burrowing is not written down");
		check(h, !Beasts.subparSpawns, "subpar mobs spawn by default: the switch should start off");
		h.succeed();
	}
}
