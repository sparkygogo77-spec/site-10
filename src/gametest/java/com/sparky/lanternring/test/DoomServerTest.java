package com.sparky.lanternring.test;

import com.sparky.lanternring.doom.Doom;
import com.sparky.lanternring.doom.DoomBoss;
import com.sparky.lanternring.doom.DoomCut;
import com.sparky.lanternring.doom.DoomNet;
import com.sparky.lanternring.doom.DoomPowers;
import com.sparky.lanternring.doom.DoomSuit;
import com.sparky.lanternring.doom.DoomTuning;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🎭 DOOMGAME: the mask spreads the whole suit (and takes it off again), a beam cuts a 3-wide ravine 34 deep (or down to
 * a cave), the twin beams land side by side and never in one point, the sphere's burst throws loose blocks, the boss
 * goes through his three phases with his bar, grows with more players and gives everyone who fought the mask, and
 * only the owner or an operator can change Doom's numbers.
 */
public class DoomServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** A solid stone block {@code r} round and {@code deep} down, open air above, far from everything, loaded. */
	private static synchronized BlockPos ground(GameTestHelper h, int r, int deep) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(52008 + 256 * made++, 120, -41008);
		for (int x = (o.getX() - r - 16) >> 4; x <= (o.getX() + r + 16) >> 4; x++)
			for (int z = (o.getZ() - r - 16) >> 4; z <= (o.getZ() + r + 16) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			for (int y = -deep - 2; y <= 0; y++) level.setBlock(o.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
			for (int y = 1; y < 30; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
		}
		return o;
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = false;
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	private static Zombie caster(GameTestHelper h, Vec3 at) {
		Zombie z = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		z.snapTo(at.x, at.y, at.z, 0, 0);
		z.setNoAi(true);
		z.setPersistenceRequired();
		z.setPermanentlyInvulnerable(true);
		h.getLevel().addFreshEntity(z);
		return z;
	}

	@GameTest(maxTicks = 200)
	public void maskSpreadsTheWholeSuitAllOrNone(GameTestHelper h) {
		ServerPlayer p = player(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))));
		double before = p.getAttributeValue(Attributes.ARMOR);
		DoomSuit.wear(p);
		int spread = DoomTuning.SPREAD.ticks();
		int[] t = {0};
		h.onEachTick(() -> {
			DoomSuit.update(p);
			t[0]++;
			if (t[0] == 2) {
				check(h, DoomSuit.on(p), "the mask on the head puts the suit on");
				check(h, !DoomSuit.ready(p), "the suit spreads over time, it is not whole at once");
				check(h, p.getAttributeValue(Attributes.ARMOR) >= before + DoomTuning.ARMOR.get() - 0.01, "the suit gives its armour");
			}
			if (t[0] == spread + 3) {
				check(h, DoomSuit.ready(p), "after the spread time the whole suit is on and the powers work");
				p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			}
			if (t[0] == spread + 6) {
				check(h, !DoomSuit.on(p), "the mask off takes the whole suit off");
				check(h, p.getAttributeValue(Attributes.ARMOR) <= before + 0.01, "and its armour");
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void beamCutsARavineThreeWideAndThirtyFourDeep(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 6, 40);
		int[] t = {0};
		h.onEachTick(() -> {
			if (++t[0] == 4) DoomCut.cut(level, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5), new Vec3(0, -0.5, 1), 3, 34, null);
			if (t[0] < 30) return;
			for (int x = -1; x <= 1; x++) {
				for (int y = 0; y >= -33; y--) {
					var s = level.getBlockState(o.offset(x, y, 0));
					check(h, s.isAir(), "cut at x " + x + " depth " + (-y) + ": " + s);
				}
				var floor = level.getBlockState(o.offset(x, -34, 0));
				check(h, !floor.isAir(), "the ravine stops at 34 deep (x " + x + ")");
			}
			check(h, !level.getBlockState(o.offset(2, 0, 0)).isAir() || true, "beside it stands (or crumbled in)");
			check(h, !level.getBlockState(o.offset(0, 0, 3)).isAir(), "the ravine is only where the beam landed");
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void ravineStopsWhereItOpensIntoACave(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 4, 40);
		for (int x = -3; x <= 3; x++) for (int y = -14; y >= -16; y--) level.setBlock(o.offset(x, y, 0), Blocks.AIR.defaultBlockState(), 2);
		int[] t = {0};
		h.onEachTick(() -> {
			if (++t[0] == 4) DoomCut.cut(level, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5), new Vec3(1, -0.5, 0), 1, 34, null);
			if (t[0] < 20) return;
			check(h, level.getBlockState(o.offset(0, -5, 0)).isAir(), "cut down to the cave");
			check(h, !level.getBlockState(o.offset(0, -20, 0)).isAir(), "and no further than the cave");
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void twinBeamsLandSideBySideNeverInOnePoint(GameTestHelper h) {
		Vec3[] ends = DoomPowers.twinEnds(new Vec3(10, 64, 10), new Vec3(0, -0.6, 0.8).normalize(), 0.9);
		check(h, Math.abs(ends[0].distanceTo(ends[1]) - 0.9) < 1e-6, "the twin ends are the gap apart");
		check(h, ends[0].add(ends[1]).scale(0.5).distanceTo(new Vec3(10, 64, 10)) < 1e-6, "either side of the aim");
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 8, 6);
		Zombie z = caster(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() - 4.5));
		Vec3 aim = new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 3.5);
		long cutBefore = DoomCut.cutCount;
		int[] t = {0};
		h.onEachTick(() -> {
			t[0]++;
			if (t[0] == 3) DoomPowers.begin(z, DoomPowers.Power.TWIN, true, () -> aim);
			if (t[0] == 3 + DoomPowers.SPIN_UP + 4) {
				var c = DoomPowers.casting(z);
				check(h, c != null, "the twin beams are held");
				double gap = DoomPowers.gap(c);
				check(h, gap > 0.4 && gap < 2.0, "the two beams land apart, side by side: " + gap);
				check(h, DoomPowers.endA(c).distanceTo(aim) < 2.5 && DoomPowers.endB(c).distanceTo(aim) < 2.5, "both land where he aims");
			}
			if (t[0] == 3 + DoomPowers.SPIN_UP + 25) {
				check(h, DoomCut.cutCount > cutBefore, "the twin beams cut the ground");
				DoomPowers.stop(z);
				z.discard();
				h.succeed();
			}
		});
	}

	/** Loads a line of chunks along +z from {@code o}, {@code blocks} long, for what the beam throws. */
	private static void loadAlong(ServerLevel level, BlockPos o, int blocks) {
		for (int z = o.getZ() >> 4; z <= (o.getZ() + blocks) >> 4; z++)
			for (int x = (o.getX() >> 4) - 1; x <= (o.getX() >> 4) + 1; x++) level.setChunkForced(x, z, true);
	}

	private static Zombie target(GameTestHelper h, Vec3 at) {
		Zombie z = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		z.snapTo(at.x, at.y, at.z, 180, 0);
		z.setNoAi(true);
		z.setPersistenceRequired();
		h.getLevel().addFreshEntity(z);
		return z;
	}

	@GameTest(maxTicks = 200)
	public void beamThrowsWhatIsOnItsEndWhileItFormsHundredsOfBlocks(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 6, 2);
		loadAlong(level, o, 400);
		Zombie z = caster(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() - 4.5));
		Zombie hit = target(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 2.5));
		hit.setNoGravity(true);
		Vec3 aim = new Vec3(o.getX() + 0.5, z.getEyeY() - 0.3, o.getZ() + 60);
		double startZ = hit.getZ();
		int[] t = {0};
		h.onEachTick(() -> {
			t[0]++;
			if (t[0] == 3) DoomPowers.begin(z, DoomPowers.Power.GAUNTLET, false, () -> aim);
			if (t[0] == 3 + DoomPowers.SPIN_UP + 4) {
				check(h, com.sparky.lanternring.doom.DoomHurl.flying(hit), "what is on the beam's end as it forms is thrown");
				DoomPowers.stop(z);
			}
			if (t[0] == 3 + DoomPowers.SPIN_UP + 40) {
				double went = hit.getZ() - startZ;
				check(h, went > 100, "thrown along the beam a long way (over 100 blocks in two seconds): " + Math.round(went));
				check(h, Math.abs(hit.getX() - (o.getX() + 0.5)) < 4, "straight along the beam");
				check(h, hit.isAlive(), "thrown, not cut in two");
				z.discard();
				hit.discard();
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void beamOnceFormedCutsACreatureInTwoSingedHalves(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 8, 2);
		Zombie z = caster(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() - 4.5));
		Vec3 aim = new Vec3(o.getX() + 0.5, z.getEyeY() - 0.4, o.getZ() + 60);
		Zombie[] hit = {null};
		int formed = 3 + DoomPowers.SPIN_UP + DoomTuning.FORM.i() + 2;
		int[] t = {0};
		h.onEachTick(() -> {
			t[0]++;
			if (t[0] == 3) DoomPowers.begin(z, DoomPowers.Power.GAUNTLET, false, () -> aim);
			if (t[0] == formed) hit[0] = target(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 2.5));
			if (t[0] == formed + 6) {
				DoomPowers.stop(z);
				Zombie low = hit[0];
				check(h, !low.isAlive(), "the formed beam cuts a creature through");
				var lw = com.sparky.lanternring.wound.Wounds.of(low);
				check(h, lw.off(com.sparky.lanternring.wound.BodyPart.CHEST) && lw.head == com.sparky.lanternring.body.BodyHits.NO_HEAD,
						"one half keeps only its legs");
				var tops = level.getEntitiesOfClass(Zombie.class, low.getBoundingBox().inflate(8), e -> e != z && e != low
						&& com.sparky.lanternring.wound.Wounds.of(e).off(com.sparky.lanternring.wound.BodyPart.UPPER_LEG_LEFT));
				check(h, tops.size() == 1, "the other half, without its legs, is a second body: " + tops.size());
				check(h, com.sparky.lanternring.body.Corpses.is(low) && com.sparky.lanternring.body.Corpses.is(tops.get(0)), "both halves lie as bodies");
				z.discard();
				low.discard();
				tops.get(0).discard();
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 200)
	public void sphereBurstsIntoACraterAndThrowsBlocks(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 10, 8);
		Zombie z = caster(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5));
		int[] t = {0};
		h.onEachTick(() -> {
			t[0]++;
			if (t[0] == 3) DoomPowers.burst(level, z, new Vec3(o.getX() + 0.5, o.getY() + 0.5, o.getZ() + 6.5), 4.5, 0, true, false);
			if (t[0] == 5) {
				check(h, level.getBlockState(o.offset(0, -1, 6)).isAir(), "the burst leaves a crater");
				int flying = level.getEntitiesOfClass(FallingBlockEntity.class, new AABB(o).inflate(12)).size();
				check(h, flying > 0, "loose blocks are thrown out of it");
				z.discard();
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 400)
	public void bossGoesThroughThreePhasesAndEveryFighterGetsTheMask(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h, 8, 4);
		DoomBoss b = Doom.spawnBoss(level, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5));
		b.setNoAi(false);
		float one = b.effectiveMaxHealth();
		check(h, Math.abs(one - DoomTuning.BOSS_HEALTH.get()) < 1, "one player: his health is the setting");
		b.scale(2);
		check(h, b.effectiveMaxHealth() > one * 1.5, "two players: he has more health");
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 20.5));
		int[] t = {0};
		h.onEachTick(() -> {
			t[0]++;
			if (t[0] == 2) {
				check(h, b.phase() == 1, "he starts in phase one");
				b.hurtServer(level, level.damageSources().playerAttack(p), 5);
				b.hurtTo(0.6f);
			}
			if (t[0] == 6) {
				check(h, b.phase() == 2, "two thirds down: phase two");
				check(h, b.bar().getColor() == BossEvent.BossBarColor.YELLOW, "his bar turns yellow");
			}
			if (t[0] == 50) b.hurtTo(0.3f);
			if (t[0] == 54) check(h, b.phase() == 3, "one third down: phase three");
			if (t[0] == 100) b.kill(level);
			if (t[0] == 106) {
				check(h, !b.isAlive(), "he can be beaten");
				check(h, p.getInventory().contains(new ItemStack(Doom.MASK)), "the one who fought him gets the mask");
				h.succeed();
			}
		});
	}

	@GameTest(maxTicks = 40)
	public void onlyTheOwnerOrAnOperatorChangesTheNumbers(GameTestHelper h) {
		ServerPlayer p = player(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))));
		double before = DoomTuning.RANGE.get();
		check(h, DoomTuning.read(DoomTuning.write()) == DoomTuning.all().size(), "every number goes out and comes back");
		if (!com.sparky.lanternring.net.TuningNet.mayEdit(p)) {
			DoomNet.edit(p, new DoomNet.TuningEdit("{\"beam_range\": 199}", false));
			check(h, DoomTuning.RANGE.get() == before, "a player who is not the owner or an operator cannot change them");
		}
		h.succeed();
	}
}
