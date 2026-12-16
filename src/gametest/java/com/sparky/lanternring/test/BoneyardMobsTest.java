package com.sparky.lanternring.test;

import com.sparky.lanternring.boneyard.BoneMobs;
import com.sparky.lanternring.boneyard.BonePicker;
import com.sparky.lanternring.boneyard.MarrowHoarder;
import com.sparky.lanternring.boneyard.OssuaryLurker;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * BONEYARD: the skeletons' creatures behave as they should with real (mock) players about. A lone bone picker runs, a pack of
 * three bites; an ossuary lurker keeps still while looked at and comes when you look away; a marrow hoarder sleeps through
 * creeping, wakes to sprinting, and hears two players standing about together where one alone would not wake it.
 */
public class BoneyardMobsTest {
	/** An open stone floor 40 blocks over the test, its chunks kept loaded. */
	private static Vec3 floor(GameTestHelper h, int r) {
		return floor(h, r, 40);
	}

	/** The tests stand 15 blocks apart: one that counts mobs or watchers about it gets its own floor height. */
	private static Vec3 floor(GameTestHelper h, int r, int up) {
		ServerLevel level = h.getLevel();
		// The test server starts on peaceful, where no monster may target or hurt a player.
		level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
		BlockPos c = h.absolutePos(new BlockPos(4, up, 4));
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				level.setBlock(c.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
				for (int y = 0; y < 5; y++) level.setBlock(c.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
			}
		}
		for (int x = (c.getX() - r) >> 4; x <= (c.getX() + r) >> 4; x++)
			for (int z = (c.getZ() - r) >> 4; z <= (c.getZ() + r) >> 4; z++) level.setChunkForced(x, z, true);
		return Vec3.atBottomCenterOf(c);
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, Vec3 lookAt) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = false;
		Vec3 d = lookAt.subtract(at.add(0, p.getEyeHeight(), 0));
		float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
		p.snapTo(at.x, at.y, at.z, yaw, pitch);
		p.setYHeadRot(yaw);
		return p;
	}

	private static <T extends Mob> T put(GameTestHelper h, EntityType<T> type, Vec3 at) {
		T e = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		e.setPersistenceRequired();
		h.getLevel().addFreshEntity(e);
		return e;
	}

	private static int made;

	private static ServerPlayer foe(GameTestHelper h, Vec3 at) {
		ServerPlayer p = net.fabricmc.fabric.api.entity.FakePlayer.get(h.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Prey" + made++));
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = false;
		p.setHealth(p.getMaxHealth());
		// Tell the server its game has loaded, as a real player does (stand-ins still take no damage: hurt tests use a villager).
		p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	private static void check(GameTestHelper h, boolean ok, String why) {
		h.assertTrue(ok, Component.literal(why));
	}

	@GameTest(maxTicks = 160)
	public void pickerAloneFlees(GameTestHelper h) {
		Vec3 o = floor(h, 14, 70);
		BonePicker picker = put(h, BoneMobs.PICKER, o);
		ServerPlayer p = foe(h, o.add(4, 0, 0));
		picker.setTarget(p);
		double was = picker.distanceTo(p);
		h.succeedWhen(() -> {
			check(h, picker.state() == BonePicker.FLEE, "alone, it should flee (state " + picker.state() + ")");
			check(h, picker.distanceTo(p) > was + 2.5, "alone, it should get away: " + picker.distanceTo(p) + " from " + was);
			check(h, p.getHealth() >= p.getMaxHealth(), "a lone picker bit");
		});
	}

	@GameTest(maxTicks = 500)
	public void pickerPackOfThreeBites(GameTestHelper h) {
		Vec3 o = floor(h, 14, 100);
		// Prey that stands still and can be hurt: a stand-in player never takes damage, the test player is always creative.
		Mob p = put(h, net.minecraft.world.entity.EntityTypes.VILLAGER, o);
		p.setNoAi(true);
		List<BonePicker> pack = new ArrayList<>();
		for (int i = 0; i < BonePicker.PACK; i++) {
			BonePicker b = put(h, BoneMobs.PICKER, o.add(Math.cos(i * 2.1) * 6, 0, Math.sin(i * 2.1) * 6));
			b.setTarget(p);
			pack.add(b);
		}
		h.succeedWhen(() -> {
			check(h, pack.stream().noneMatch(b -> b.state() == BonePicker.FLEE), "a pack of three should not flee");
			check(h, p.getHealth() < p.getMaxHealth(), "the pack has not bitten yet");
		});
	}

	@GameTest(maxTicks = 400)
	public void lurkerOnlyMovesUnseen(GameTestHelper h) {
		Vec3 o = floor(h, 14, 130);
		OssuaryLurker lurker = put(h, BoneMobs.LURKER, o);
		lurker.hide();
		ServerPlayer p = player(h, o.add(0, 0, 9), o);
		ServerPlayer prey = foe(h, o.add(0, 0, 9));
		lurker.setTarget(prey);
		Vec3 start = lurker.position();
		int[] phase = {0};
		h.runAtTickTime(80, () -> {
			check(h, lurker.watched(), "the player should be watching it");
			check(h, lurker.position().distanceTo(start) < 0.2, "it moved while watched: " + lurker.position().distanceTo(start));
			check(h, lurker.state() == OssuaryLurker.HIDE, "watched it should stay hidden (state " + lurker.state() + ")");
			// Turn round: now it is unseen.
			p.snapTo(p.getX(), p.getY(), p.getZ(), 0, 0);
			p.setYHeadRot(0);
			phase[0] = 1;
		});
		h.succeedWhen(() -> {
			check(h, phase[0] == 1, "not yet turned away");
			check(h, !lurker.watched(), "still watched after turning away");
			check(h, lurker.position().distanceTo(start) > 3 || lurker.state() == OssuaryLurker.POUNCE || lurker.state() == OssuaryLurker.BITE
					|| prey.getHealth() < prey.getMaxHealth(), "unseen, it should creep in and spring (state " + lurker.state() + ")");
		});
	}

	@GameTest(maxTicks = 300)
	public void hoarderSleepsThroughCreepingWakesToSprinting(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		MarrowHoarder hoarder = put(h, BoneMobs.HOARDER, o);
		hoarder.sleepOn(BlockPos.containing(o));
		ServerPlayer creeper = player(h, o.add(6, 0, 0), o);
		creeper.setShiftKeyDown(true);
		creeper.setPose(Pose.CROUCHING);
		h.runAtTickTime(150, () -> {
			check(h, hoarder.state() == MarrowHoarder.SLEEP, "creeping woke it (state " + hoarder.state() + ", heard " + hoarder.heard() + ")");
			check(h, hoarder.heard() == 0, "it heard the creeping: " + hoarder.heard());
			ServerPlayer runner = player(h, o.add(-7, 0, 0), o);
			runner.setSprinting(true);
		});
		h.runAtTickTime(160, () -> check(h, hoarder.state() == MarrowHoarder.SLEEP || hoarder.state() == MarrowHoarder.STIR, "woke too soon"));
		h.succeedWhen(() -> {
			int s = hoarder.state();
			check(h, s == MarrowHoarder.WAKE || s == MarrowHoarder.PROWL || s == MarrowHoarder.SWIPE || s == MarrowHoarder.BITE || s == MarrowHoarder.SLAM,
					"the sprinting player has not woken it (state " + s + ", heard " + hoarder.heard() + ")");
		});
	}

	@GameTest(maxTicks = 800)
	public void hoarderHearsTwoPlayersTogether(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		MarrowHoarder hoarder = put(h, BoneMobs.HOARDER, o);
		hoarder.sleepOn(BlockPos.containing(o));
		player(h, o.add(7, 0, 0), o);
		// One player standing about: it fades faster than it gathers.
		h.runAtTickTime(300, () -> {
			check(h, hoarder.state() == MarrowHoarder.SLEEP && hoarder.heard() < 5, "one player alone stirred it (state " + hoarder.state() + ", heard " + hoarder.heard() + ")");
			player(h, o.add(-7, 0, 2), o);
		});
		h.succeedWhen(() -> {
			int s = hoarder.state();
			check(h, s != MarrowHoarder.SLEEP && s != MarrowHoarder.STIR, "two players together have not woken it (state " + s + ", heard " + hoarder.heard() + ")");
		});
	}
}
