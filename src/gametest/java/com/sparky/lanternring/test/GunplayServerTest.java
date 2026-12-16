package com.sparky.lanternring.test;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.gunplay.Grenade;
import com.sparky.lanternring.gunplay.Gunplay;
import com.sparky.lanternring.gunplay.SpecialGuns;
import com.sparky.lanternring.gunplay.WallChalk;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGun;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY with two players on one server: the M16 fires three to a pull; the lift gun floats a husk up and away and lifts a
 * friend a little; the pup ray makes a husk and a creeper pups that do no harm; the vacuum takes a pig in and fires it back at a
 * husk; the rift cannon pulls a husk in and bursts; a frag's pieces wound and cut a wall; a sticky bomb rides on a husk; smoke
 * hides; a flashbang dazes; the chalk wall sells to one player for emeralds, refills at half, and a builder changes its gun.
 * Each test on its own ground.
 */
public class GunplayServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	private static synchronized BlockPos ground(GameTestHelper h) {
		BlockPos o = new BlockPos(-30008 - 160 * made++, 180, -30008);
		ServerLevel level = h.getLevel();
		for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-14, 0, -30), o.offset(14, 12, 12))) if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		for (int x = -12; x <= 12; x++) for (int z = -28; z <= 8; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return o.above();
	}

	private static void ready(GameTestHelper h, BlockPos o, Runnable test) {
		int[] t = {0};
		h.onEachTick(() -> {
			if (t[0] < 0) return;
			if (h.getLevel().isPositionEntityTicking(o) && h.getLevel().isPositionEntityTicking(o.offset(0, 0, -24)) && ++t[0] > 3) {
				t[0] = -1;
				h.getLevel().getEntitiesOfClass(Entity.class, new AABB(o).inflate(40), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
				test.run();
			}
		});
	}

	/** A player at {@code at} looking north (-z), {@code pitch} down. */
	private static ServerPlayer player(GameTestHelper h, BlockPos at, GameType mode, float pitch) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(mode);
		p.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, pitch);
		p.setYHeadRot(180);
		return p;
	}

	private static <T extends Mob> T mob(GameTestHelper h, EntityType<T> type, BlockPos at) {
		T m = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		m.setNoAi(true);
		m.setPersistenceRequired();
		h.getLevel().addFreshEntity(m);
		return m;
	}

	private static void pull(ServerPlayer p) {
		ZombieGun.input(p, ZombieGun.DOWN);
	}

	private static void let(ServerPlayer p) {
		ZombieGun.input(p, ZombieGun.UP);
	}

	/* ---------------- burst ---------------- */

	@GameTest(maxTicks = 200)
	public void m16FiresThreeAPull(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			check(h, HitSettings.freshRate(Guns.byId("m16")).mode == HitSettings.BURST, "the M16 does not start in bursts");
			ServerPlayer a = player(h, o, GameType.SURVIVAL, -30), b = player(h, o.offset(3, 0, 0), GameType.SURVIVAL, -30);
			a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("m16"));
			b.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("m16"));
			pull(a);
			h.runAfterDelay(2, () -> let(a));
			h.runAfterDelay(20, () -> {
				int left = a.getMainHandItem().get(ModComponents.ROUNDS);
				check(h, left == 27, "one pull fired " + (30 - left) + ", not 3");
				check(h, b.getMainHandItem().get(ModComponents.ROUNDS) == 30, "the other player's M16 fired");
				pull(a);
				let(a);
				h.runAfterDelay(20, () -> {
					int now = a.getMainHandItem().get(ModComponents.ROUNDS);
					check(h, now == 24, "a second pull left " + now + ", not 24");
					h.succeed();
				});
			});
		});
	}

	/* ---------------- special guns ---------------- */

	@GameTest(maxTicks = 300)
	public void liftFloatsAHuskAwayAndAFriendALittle(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 0), b = player(h, o.offset(0, 0, -6), GameType.SURVIVAL, 0);
			b.snapTo(o.getX() + 0.5, o.getY(), o.getZ() - 5.5, 0, 0);
			var husk = mob(h, EntityTypes.HUSK, o.offset(4, 0, -6));
			a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("lift_gun"));
			// First the friend straight ahead.
			pull(a);
			let(a);
			h.runAfterDelay(4, () -> {
				check(h, b.hasEffect(MobEffects.LEVITATION), "the lift gun did not lift the friend");
				// Then the husk, off to the side.
				a.snapTo(a.getX(), a.getY(), a.getZ(), (float) Math.toDegrees(Math.atan2(-(husk.getX() - a.getX()), husk.getZ() - a.getZ())), 0);
				a.setYHeadRot(a.getYRot());
				husk.setNoAi(false);
				h.runAfterDelay(8, () -> {
					double y0 = husk.getY();
					pull(a);
					let(a);
					h.runAfterDelay(40, () -> {
						check(h, SpecialGuns.floating(husk) || husk.isRemoved(), "the husk is not floating");
						check(h, husk.isRemoved() || husk.getY() > y0 + 3, "the husk rose only " + (husk.getY() - y0));
						h.succeed();
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 300)
	public void pupRayMakesHarmlessPups(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 0), b = player(h, o.offset(2, 0, -3), GameType.SURVIVAL, 0);
			var husk = mob(h, EntityTypes.HUSK, o.offset(0, 0, -6));
			a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("pup_ray"));
			pull(a);
			let(a);
			h.runAfterDelay(15, () -> {
				double s = husk.getAttributeBaseValue(Attributes.SCALE);
				check(h, Math.abs(s - 0.35) < 0.02, "the husk is " + s + " of its size");
				check(h, husk.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == 0, "the pup still bites");
				check(h, SpecialGuns.harmless(husk), "the pup is not marked harmless");
				husk.discard();
				Creeper c = mob(h, EntityTypes.CREEPER, o.offset(0, 0, -6));
				h.runAfterDelay(3, () -> {
					pull(a);
					let(a);
					h.runAfterDelay(8, () -> {
						// It wakes next to the friend and would go off at once if it were still a creeper.
						c.setNoAi(false);
						c.teleportTo(b.getX() + 1, b.getY(), b.getZ());
						c.setTarget(b);
						h.runAfterDelay(80, () -> {
							check(h, !c.isRemoved() && c.isAlive(), "the pup creeper went off");
							check(h, b.getHealth() >= b.getMaxHealth(), "the friend was hurt by a pup");
							h.succeed();
						});
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 400)
	public void vacuumTakesAPigAndFiresItBack(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 0), b = player(h, o.offset(4, 0, 0), GameType.SURVIVAL, 0);
			var pig = mob(h, EntityTypes.PIG, o.offset(0, 0, -6));
			pig.setNoAi(false);
			a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("vacuum_gun"));
			pull(a);
			h.runAfterDelay(60, () -> {
				let(a);
				ItemStack gun = a.getMainHandItem();
				check(h, pig.isRemoved(), "the pig is still out, " + pig.position().distanceTo(a.position()) + " away");
				check(h, SpecialGuns.tankSize(gun) == 1, "the tank holds " + SpecialGuns.tankSize(gun));
				var husk = mob(h, EntityTypes.HUSK, o.offset(0, 0, -7));
				float hp = husk.getHealth();
				h.runAfterDelay(10, () -> {
					a.startUsingItem(InteractionHand.MAIN_HAND);
					pull(a);
					let(a);
					h.runAfterDelay(25, () -> {
						check(h, SpecialGuns.tankSize(a.getMainHandItem()) == 0, "the pig did not come out");
						check(h, !h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.pig.Pig.class, new AABB(o).inflate(20)).isEmpty(), "no pig came back out");
						check(h, husk.getHealth() < hp, "the pig hit nothing: the husk has " + husk.getHealth());
						check(h, b.getHealth() >= b.getMaxHealth(), "the friend beside was hit");
						h.succeed();
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 300)
	public void riftPullsInAndBursts(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 0), b = player(h, o.offset(6, 0, 4), GameType.SURVIVAL, 0);
			var husk = mob(h, EntityTypes.HUSK, o.offset(4, 0, -12));
			husk.setNoAi(false);
			for (int y = 0; y < 4; y++) for (int x = -2; x <= 2; x++) h.getLevel().setBlock(o.offset(x, y, -16), Blocks.DIRT.defaultBlockState(), 2);
			a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("rift_cannon"));
			pull(a);
			let(a);
			double d0 = husk.position().distanceTo(Vec3.atCenterOf(o.offset(0, 1, -15)));
			h.runAfterDelay(40, () -> {
				check(h, SpecialGuns.rifts() > 0, "no rift is open");
				double d = husk.position().distanceTo(Vec3.atCenterOf(o.offset(0, 1, -15)));
				check(h, d < d0 - 1, "the rift did not pull the husk in: " + d0 + " -> " + d);
				h.runAfterDelay(70, () -> {
					check(h, SpecialGuns.rifts() == 0, "the rift never closed");
					int dirt = 0;
					for (int y = 0; y < 4; y++) for (int x = -2; x <= 2; x++) if (h.getLevel().getBlockState(o.offset(x, y, -16)).is(Blocks.DIRT)) dirt++;
					check(h, dirt < 20, "the rift tore nothing from the dirt wall (" + dirt + " of 20 left)");
					h.succeed();
				});
			});
		});
	}

	/* ---------------- grenades ---------------- */

	private static Grenade throwIt(ServerPlayer p, int kind, int fuse, double power) {
		Grenade g = Grenade.thrown(p, kind, fuse, power);
		p.level().addFreshEntity(g);
		return g;
	}

	@GameTest(maxTicks = 300)
	public void fragWoundsAndChipsTheWall(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			ServerPlayer a = player(h, o, GameType.SURVIVAL, -10);
			for (int y = 0; y < 4; y++) for (int x = -4; x <= 4; x++) level.setBlock(o.offset(x, y, -12), Blocks.OAK_PLANKS.defaultBlockState(), 2);
			var husk = mob(h, EntityTypes.HUSK, o.offset(1, 0, -9));
			float hp = husk.getHealth();
			Grenade g = throwIt(a, Grenade.FRAG, 60, 0.9);
			h.runAfterDelay(30, () -> check(h, g.position().distanceTo(a.position()) > 4, "the frag fell at the thrower's feet"));
			h.runAfterDelay(80, () -> {
				check(h, g.isRemoved(), "the frag never went off");
				check(h, !husk.isAlive() || husk.getHealth() < hp, "the frag did not hurt the husk");
				int cut = 0;
				for (int y = 0; y < 4; y++) for (int x = -4; x <= 4; x++) {
					BlockPos p = o.offset(x, y, -12);
					if (level.getBlockEntity(p) instanceof CarvedBlockEntity || level.getBlockState(p).isAir()) cut++;
				}
				check(h, cut > 0, "no piece of the frag cut the plank wall");
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 300)
	public void stickyRidesAHuskThenBlows(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 0);
			var husk = mob(h, EntityTypes.HUSK, o.offset(0, 0, -5));
			Grenade g = throwIt(a, Grenade.STICKY, Grenade.FUSE[Grenade.STICKY], 1.0);
			h.runAfterDelay(12, () -> {
				check(h, g.stuck(), "the sticky bomb did not stick");
				husk.teleportTo(husk.getX() + 2, husk.getY(), husk.getZ() - 3);
				h.runAfterDelay(3, () -> {
					check(h, g.isRemoved() || g.position().distanceTo(husk.position()) < 1.6, "the bomb stayed behind when the husk moved");
					h.runAfterDelay(60, () -> {
						check(h, g.isRemoved(), "the sticky bomb never went off");
						check(h, !husk.isAlive() || husk.getHealth() < husk.getMaxHealth(), "the husk it rode was not hurt");
						h.succeed();
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 300)
	public void smokeHidesAndFlashDazes(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o, GameType.SURVIVAL, 20), b = player(h, o.offset(3, 0, 0), GameType.SURVIVAL, 0);
			Grenade s = throwIt(a, Grenade.SMOKE, 20, 0.6);
			var husk = mob(h, EntityTypes.HUSK, o.offset(0, 0, -8));
			h.runAfterDelay(60, () -> {
				check(h, Grenade.Clouds.inSmoke(h.getLevel(), s.position().add(0, 1, 0)), "there is no smoke where it landed");
				Grenade f = throwIt(b, Grenade.FLASH, 6, 0.4);
				h.runAfterDelay(20, () -> {
					check(h, f.isRemoved(), "the flashbang never went off");
					check(h, husk.hasEffect(MobEffects.SLOWNESS), "the husk was not dazed");
					h.succeed();
				});
			});
		});
	}

	/* ---------------- the chalk wall ---------------- */

	@GameTest(maxTicks = 200)
	public void chalkWallSellsRefillsAndChanges(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			BlockPos wall = o.offset(0, 1, -3), at = wall.south();
			level.setBlock(wall, Blocks.STONE_BRICKS.defaultBlockState(), 2);
			level.setBlock(at, Gunplay.CHALK.defaultBlockState().setValue(WallChalk.ChalkBlock.FACING, Direction.SOUTH), 3);
			WallChalk.Chalk c = (WallChalk.Chalk) level.getBlockEntity(at);
			check(h, c != null && c.gun().equals("m16"), "the chalk draws " + (c == null ? "nothing" : c.gun()));
			ServerPlayer builder = player(h, o, GameType.CREATIVE, 0), buyer = player(h, o.offset(1, 0, 0), GameType.SURVIVAL, 0);
			int price = WallChalk.emeralds(WallChalk.cost(Guns.byId("m16")));
			buyer.getInventory().setItem(8, new ItemStack(Items.EMERALD, price * 2));
			check(h, c.buy(buyer), "the buyer could not buy with " + price * 2 + " emeralds");
			check(h, buyer.getInventory().countItem(Items.EMERALD) == price, "the M16 cost " + (price * 2 - buyer.getInventory().countItem(Items.EMERALD)) + ", not " + price);
			ItemStack m16 = ItemStack.EMPTY;
			for (ItemStack s : buyer.getInventory()) if (Guns.of(s) == Guns.byId("m16")) m16 = s;
			check(h, !m16.isEmpty(), "no M16 came");
			check(h, !c.buy(buyer), "a full gun was refilled and charged");
			m16.set(ModComponents.ROUNDS, 4);
			check(h, c.buy(buyer), "the refill was refused");
			check(h, m16.get(ModComponents.ROUNDS) == 30, "the refill left " + m16.get(ModComponents.ROUNDS));
			check(h, buyer.getInventory().countItem(Items.EMERALD) == price - WallChalk.emeralds(WallChalk.cost(Guns.byId("m16")) / 2), "the refill cost the wrong amount");
			check(h, level.getGameTime() - c.soldAt() < 2, "the chalk did not shimmer");
			// The builder draws another gun on it.
			builder.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("deagle"));
			builder.setShiftKeyDown(true);
			var state = level.getBlockState(at);
			state.useItemOn(builder.getMainHandItem(), level, builder, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
			check(h, c.gun().equals("deagle"), "the builder's sneak click did not change the gun: " + c.gun());
			// Taking the wall away takes the chalk.
			level.setBlock(wall, Blocks.AIR.defaultBlockState(), 3);
			h.runAfterDelay(2, () -> {
				check(h, !level.getBlockState(at).is(Gunplay.CHALK), "the chalk stayed in the air");
				h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(10)).forEach(Entity::discard);
				h.succeed();
			});
		});
	}
}
