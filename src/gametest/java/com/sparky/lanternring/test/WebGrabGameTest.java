package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.web.WebGlob;
import com.sparky.lanternring.web.WebGrab;
import com.sparky.lanternring.web.WebRope;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server game tests for web grab and web glob (Pass 443): no window, run with {@code gradlew runGameTest}.
 * A cow grabbed and thrown at full swing lands 60-80 blocks away; a skeleton with its bow arm webbed does not
 * shoot until the web wears off; a zombie with its mouth webbed does not bite until it wears off.
 */
public class WebGrabGameTest {
	/** The throw: a stone runway high above the test, so the cow comes down on it 60-80 blocks out. */
	@GameTest(maxTicks = 400)
	public void cowThrownSixtyToEighty(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 41, 1.5));
		int floorY = (int) Math.floor(start.y) - 1;
		for (int cx = ((int) start.x - 16) >> 4; cx <= ((int) start.x + 112) >> 4; cx++) {
			for (int cz = ((int) start.z - 16) >> 4; cz <= ((int) start.z + 16) >> 4; cz++) level.setChunkForced(cx, cz, true);
		}
		for (int x = -12; x <= 110; x++) {
			for (int z = -8; z <= 8; z++) level.setBlock(new BlockPos((int) Math.floor(start.x) + x, floorY, (int) Math.floor(start.z) + z), Blocks.STONE.defaultBlockState(), 2);
		}
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
		// Wound up facing back over the left shoulder; the swing comes round to face +X (yaw -90).
		float[] yaw = {-240f};
		player.snapTo(start.x, start.y, start.z, yaw[0], 0f);
		Cow cow = helper.spawn(EntityTypes.COW, new Vec3(1.5, 41, 4.5));
		int landedBefore = WebGrab.throwsLanded;
		helper.startSequence()
				.thenExecute(() -> {
					if (!WebGrab.grab(player, 0, cow)) helper.fail("the cow could not be grabbed");
				})
				.thenIdle(20)
				.thenExecute(() -> {
					if (WebGrab.holding(player, 0) != cow) helper.fail("the cow is not held");
					double d = cow.getBoundingBox().getCenter().distanceTo(player.getEyePosition());
					if (d > 7) helper.fail("held cow not reeled in: " + d);
				})
				// The full swing: 150 degrees in 6 ticks, lifting the aim to 40 degrees up at the end.
				.thenExecuteFor(6, () -> {
					yaw[0] += 25f;
					player.setYRot(yaw[0]);
					player.setYHeadRot(yaw[0]);
					player.setXRot(Math.max(-40f, player.getXRot() - 8f));
				})
				.thenExecute(() -> {
					player.setXRot(-40f);
					WebGrab.letGo(player, 0, true);
					if (!WebGrab.flying(cow)) helper.fail("the cow was not thrown");
					if (WebGrab.lastThrowSpeed < WebGrab.THROW_MAX * 0.95) helper.fail("not a full swing: speed " + WebGrab.lastThrowSpeed);
				})
				.thenWaitUntil(() -> {
					if (WebGrab.throwsLanded == landedBefore) helper.fail("still flying");
				})
				.thenExecute(() -> {
					double range = WebGrab.lastThrowRange;
					Vec3 land = WebGrab.lastLanding;
					System.out.println("[WebGrabGameTest] cow thrown at " + WebGrab.lastThrowSpeed + " b/t landed " + range + " blocks away at " + land);
					if (range < 60 || range > 80) helper.fail("cow landed " + range + " blocks away (want 60-80)");
					if (Math.abs(land.y - (floorY + 1)) > 1.5) helper.fail("cow came down at y " + land.y + ", not on the runway at " + (floorY + 1));
					// WEB4: if it lives through the landing, it comes down dizzy (the slide slam's dizzy).
					if (cow.isAlive() && !com.sparky.lanternring.slide.SlideSlam.dizzy(cow)) helper.fail("the thrown cow did not come down dizzy");
				})
				.thenSucceed();
	}

	/** WEB4 line 9: a zombie swung round hard on the web stays on its rope: never farther than its length (+5 %). */
	@GameTest(maxTicks = 200)
	public void swungMobKeepsRopeLength(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
		// High in open air (as the throw test), so nothing but the rope holds the zombie.
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 61, 1.5));
		float[] yaw = {0f};
		player.snapTo(start.x, start.y, start.z, yaw[0], 0f);
		player.setNoGravity(true);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new Vec3(1.5, 60.5, 6.5));
		zombie.setNoAi(true);
		double[] worst = {0};
		helper.startSequence()
				.thenExecute(() -> {
					if (!WebGrab.grab(player, 0, zombie)) helper.fail("the zombie could not be grabbed");
				})
				.thenIdle(10)
				// Swung round fast: 30 degrees a tick for two turns, the rope checked every tick.
				.thenExecuteFor(24, () -> {
					yaw[0] += 30f;
					player.setYRot(yaw[0]);
					player.setYHeadRot(yaw[0]);
					double rope = WebGrab.ropeLength(player, 0);
					if (rope <= 0) helper.fail("the zombie was dropped mid-swing");
					double d = zombie.getBoundingBox().getCenter().distanceTo(player.getEyePosition());
					worst[0] = Math.max(worst[0], WebGrab.ropeStretch(player, 0));
					if (yaw[0] % 180 == 0) System.out.println("[WebGrabGameTest] swing yaw " + yaw[0] + " rope " + rope + " seen " + d + " stretch " + WebGrab.ropeStretch(player, 0));
				})
				.thenExecute(() -> {
					System.out.println("[WebGrabGameTest] swung zombie: worst rope stretch " + worst[0]);
					if (worst[0] > 1.05) helper.fail("the rope stretched to " + worst[0] + " of its length (want 1.05 or less)");
					WebGrab.letGo(player, 0, false);
					// WEB4 carry-over: a web slam or throw leaves it dizzy, for the reactions table's time.
					com.sparky.lanternring.slide.SlideSlam.daze(player, zombie, "slam");
					if (!com.sparky.lanternring.slide.SlideSlam.dizzy(zombie)) helper.fail("the slammed zombie is not dizzy");
				})
				.thenSucceed();
	}

	/**
	 * WEB4 line 8: a web shot into water sticks to nothing (no anchor, no pull, no slam), the same shot at dry ground
	 * does; a cow in the water is grabbed by the line and reeled up out of it.
	 */
	@GameTest(maxTicks = 200)
	public void webIntoWaterOnlyPullsThingsOut(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// High in open air (no test walls over it): a stone tub, a pool 3 deep in one half, dry stone in the other.
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				for (int y = 40; y <= 43; y++) {
					boolean wet = x >= 1 && x <= 3 && z >= 1 && z <= 6 && y >= 41;
					level.setBlock(BlockPos.containing(helper.absoluteVec(new Vec3(x, y, z))), wet ? Blocks.WATER.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
				}
			}
		}
		Vec3 down = new Vec3(0, -1, 0);
		Vec3 eyeWet = helper.absoluteVec(new Vec3(2.5, 52, 3.5)), eyeDry = helper.absoluteVec(new Vec3(5.5, 52, 3.5));
		if (WebRope.water(level, eyeWet, down) == null) helper.fail("the line did not meet the water");
		if (WebRope.shoot(level, eyeWet, down, eyeWet.add(0, -0.5, 0)) != null) helper.fail("a line into water made an anchor");
		if (WebRope.water(level, eyeDry, down) != null) helper.fail("dry stone read as water");
		if (WebRope.shoot(level, eyeDry, down, eyeDry.add(0, -0.5, 0)) == null) helper.fail("the same shot at dry stone made no anchor");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
		Vec3 stand = helper.absoluteVec(new Vec3(2.5, 50.4, 3.5));
		player.snapTo(stand.x, stand.y, stand.z, 0f, 90f);
		player.setNoGravity(true);
		Cow cow = helper.spawn(EntityTypes.COW, new Vec3(2.5, 41, 3.5));
		helper.startSequence()
				.thenIdle(5)
				.thenExecute(() -> {
					if (!cow.isInWater()) helper.fail("the cow is not in the water to start");
					if (!WebGrab.grab(player, 0, cow)) helper.fail("the cow in the water could not be grabbed");
				})
				.thenIdle(30)
				.thenExecute(() -> {
					System.out.println("[WebGrabGameTest] cow pulled from the water to y " + cow.getY() + " (surface " + helper.absoluteVec(new Vec3(0, 44, 0)).y + "), in water " + cow.isInWater());
					if (cow.isInWater()) helper.fail("the cow was not pulled out of the water: feet at " + cow.getY());
					WebGrab.letGo(player, 0, false);
				})
				.thenSucceed();
	}

	/** A skeleton's bow arm webbed: no arrow for the web's 100 ticks, then it shoots again. */
	@GameTest(maxTicks = 400)
	public void webbedSkeletonCannotShoot(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Skeleton skeleton = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 1, 1.5));
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		skeleton.reassessWeaponGoal();
		skeleton.setPersistenceRequired();
		Cow cow = helper.spawn(EntityTypes.COW, new Vec3(6.5, 1, 6.5));
		cow.setNoAi(true);
		// Aimed at the bow arm: the right side of the body, at arm height.
		double yawRad = Math.toRadians(skeleton.yBodyRot);
		Vec3 right = new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad));
		AABB box = skeleton.getBoundingBox();
		Vec3 armHit = new Vec3(box.getCenter().x, box.minY + box.getYsize() * 0.62, box.getCenter().z).add(right.scale(0.28));
		int[] part = WebGlob.classify(skeleton, armHit);
		if (part[0] != WebGlob.BOW_ARM) helper.fail("a hit on the bow arm read as part " + part[0]);
		WebGlob.apply(skeleton, part[0], part[1], 100);
		int stoppedBefore = WebGlob.shotsStopped;
		Set<UUID> arrows = new HashSet<>();
		int[] webbedArrows = {-1};
		Runnable aim = () -> {
			skeleton.setTarget(cow);
			for (AbstractArrow a : level.getEntitiesOfClass(AbstractArrow.class, box.inflate(24))) {
				if (a.getOwner() == skeleton) arrows.add(a.getUUID());
			}
		};
		helper.startSequence()
				.thenExecuteFor(95, aim)
				.thenExecute(() -> {
					webbedArrows[0] = arrows.size();
					if (webbedArrows[0] > 0) helper.fail("a webbed skeleton shot " + webbedArrows[0] + " arrows");
					if (WebGlob.shotsStopped == stoppedBefore) helper.fail("the skeleton never tried to shoot (test not meaningful)");
				})
				.thenExecuteFor(120, aim)
				.thenExecute(() -> {
					if (arrows.isEmpty()) helper.fail("the skeleton did not shoot once the web wore off");
				})
				.thenSucceed();
	}

	/** A zombie's mouth webbed: the villager next to it is not bitten for the web's 100 ticks, then it is. */
	@GameTest(maxTicks = 400)
	public void webbedZombieCannotBite(GameTestHelper helper) {
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new Vec3(1.5, 1, 2.5));
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		zombie.setPersistenceRequired();
		Villager villager = helper.spawn(EntityTypes.VILLAGER, new Vec3(3.5, 1, 2.5));
		villager.setNoAi(true);
		AABB box = zombie.getBoundingBox();
		Vec3 mouth = new Vec3(box.getCenter().x, box.minY + box.getYsize() * 0.85, box.getCenter().z);
		int[] part = WebGlob.classify(zombie, mouth);
		if (part[0] != WebGlob.MOUTH) helper.fail("a hit on the zombie's face read as part " + part[0]);
		WebGlob.apply(zombie, part[0], part[1], 100);
		int stoppedBefore = WebGlob.bitesStopped;
		float full = villager.getHealth();
		Runnable chase = () -> zombie.setTarget(villager);
		helper.startSequence()
				.thenExecuteFor(95, chase)
				.thenExecute(() -> {
					if (villager.getHealth() < full) helper.fail("a webbed zombie bit: villager at " + villager.getHealth());
					if (WebGlob.bitesStopped == stoppedBefore) helper.fail("the zombie never tried to bite (test not meaningful): at " + helper.relativeVec(zombie.position()) + " baby " + zombie.isBaby() + " riding " + zombie.getVehicle() + " target " + zombie.getTarget() + " health " + zombie.getHealth() + " villager at " + helper.relativeVec(villager.position()) + " sees " + zombie.hasLineOfSight(villager) + " alive " + villager.isAlive() + " noAi " + zombie.isNoAi());
				})
				.thenExecuteFor(100, chase)
				.thenExecute(() -> {
					if (villager.getHealth() >= full) helper.fail("the zombie did not bite once the web wore off");
				})
				.thenSucceed();
	}
}
