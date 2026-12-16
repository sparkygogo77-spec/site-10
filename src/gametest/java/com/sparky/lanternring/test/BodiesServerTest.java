package com.sparky.lanternring.test;

import com.sparky.lanternring.body.Bodies;
import com.sparky.lanternring.body.BodyHits;
import com.sparky.lanternring.body.CorpseState;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.Fragments;
import com.sparky.lanternring.body.Hordes;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.body.Skinning;
import com.sparky.lanternring.body.SwordCatch;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import java.nio.file.Files;
import java.nio.file.Path;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES: bodies stay and react. A killed body stays, lies down the way it was hit and is thrown by its weight; zombies live
 * through any wound but the brain; a sniper takes limbs and heads off; a skeleton loses the bone hit and a skull bursts into
 * splinters that stick in what is behind; a creeper goes up at once; a shot horse bolts, bleeds out and turns its carriage
 * over; skinning locks you in and gives +1, +2, +2; a sword catches; the dead come in the dark; every creature's sheet.
 */
public class BodiesServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-26008 - 208 * made++, 180, -22008);
		for (int x = (o.getX() - r - 32) >> 4; x <= (o.getX() + r + 32) >> 4; x++)
			for (int z = (o.getZ() - r - 48) >> 4; z <= (o.getZ() + r + 64) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return Vec3.atBottomCenterOf(o.above());
	}

/** Things to do later in one test, run from its one tick hook (a delay asked for inside a tick crashes the test server). */
	private static final class Clock {
		int now;
		final java.util.List<Object[]> due = new java.util.ArrayList<>();
		final java.util.List<Runnable> each = new java.util.ArrayList<>();
	}

	private static final java.util.Map<GameTestHelper, Clock> CLOCKS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private static void later(GameTestHelper h, int ticks, Runnable r) {
		Clock c = CLOCKS.get(h);
		c.due.add(new Object[] {c.now + ticks, r});
	}

	private static void each(GameTestHelper h, Runnable r) {
		CLOCKS.get(h).each.add(r);
	}

	private static void ready(GameTestHelper h, Vec3 o, Runnable test) {
		int[] t = {0};
		Clock c = new Clock();
		CLOCKS.put(h, c);
		h.onEachTick(() -> {
			c.now++;
			for (Object[] d : new java.util.ArrayList<>(c.due)) if ((int) d[0] <= c.now) {
				c.due.remove(d);
				((Runnable) d[1]).run();
			}
			for (Runnable r : new java.util.ArrayList<>(c.each)) r.run();
			if (t[0] < 0) return;
			boolean up = true;
			for (int x = -16; x <= 16; x += 16) for (int z = -32; z <= 48; z += 16) up &= h.getLevel().isPositionEntityTicking(BlockPos.containing(o.add(x, 0, z)));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				for (Entity e : h.getLevel().getEntities((Entity) null, new net.minecraft.world.phys.AABB(o, o).inflate(40))) if (!(e instanceof ServerPlayer)) e.discard();
				for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(o.add(-12, 0, -12)), BlockPos.containing(o.add(12, 6, 12)))) if (!h.getLevel().getBlockState(b).isAir()) h.getLevel().removeBlock(b, false);
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = false;
		p.snapTo(at.x, at.y, at.z, 180, 0);
		return p;
	}

	private static <T extends Entity> T put(GameTestHelper h, EntityType<T> type, Vec3 at, boolean ai) {
		T e = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		if (e instanceof LivingEntity l) {
			l.yBodyRot = l.yBodyRotO = 0;
			l.setYHeadRot(0);
		}
		if (e instanceof Mob m) {
			m.setNoAi(!ai);
			m.setPersistenceRequired();
		}
		h.getLevel().addFreshEntity(e);
		return e;
	}

	private static void shoot(ServerPlayer p, Entity e, BodyPart part, String gun) {
		BodyMap.Aim a = BodyMap.parts(e).get(part);
		if (a == null) throw new IllegalStateException(e.getType() + " has no " + part);
		Ballistics.fire((ServerLevel) e.level(), p, Guns.byId(gun), false, 1, a.at().subtract(a.in().scale(1.6)), a.in());
	}

	/** Killed, it stays: no puff, a lying-down box, gone over the way it was pushed, thrown by the round; and it still takes rounds. */
	@GameTest(maxTicks = 300)
	public void bodiesStayAndAreThrown(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 8));
			Mob v = put(h, EntityTypes.VILLAGER, o, false);
			float tall = v.getBbHeight();
			shoot(p, v, BodyPart.CHEST, "awm");
			check(h, !v.isAlive(), "a sniper round in the chest left a villager alive");
			later(h, 80, () -> {
				check(h, !v.isRemoved() && Corpses.is(v), "the body went: removed " + v.isRemoved());
				CorpseState s = CorpseState.of(v);
				check(h, s != null && Math.abs(Math.abs(s.angle()) - Math.PI / 2) < 1e-3, "it did not go down: " + s);
				check(h, v.getBbHeight() < tall * 0.6, "it still stands " + v.getBbHeight() + " tall");
				// The round came from +z going to -z: thrown that way.
				check(h, v.getZ() < o.z - 0.8, "it was not thrown: at " + v.position() + " from " + o);
				int holes = Wounds.of(v).holes.size();
				var lying = BodyMap.parts(v);
				check(h, !lying.isEmpty(), "a body lying there has nothing to aim at");
				shoot(p, v, lying.keySet().iterator().next(), "awm");
				check(h, Wounds.of(v).holes.size() > holes, "a body lying there takes no round");
				v.discard();
				h.succeed();
			});
		});
	}

	/** A zombie lives through every sniper round in the chest and arms; one in the head and it is down for good, and stays. */
	@GameTest(maxTicks = 300)
	public void bodiesZombiesOnlyDieByTheHead(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 7));
			Mob z = put(h, EntityTypes.ZOMBIE, o, false);
			for (BodyPart part : new BodyPart[] {BodyPart.CHEST, BodyPart.BELLY, BodyPart.UPPER_ARM_LEFT, BodyPart.SIDE_RIGHT, BodyPart.CHEST}) {
				z.snapTo(o.x, o.y, o.z, 0, 0);
				z.setDeltaMovement(Vec3.ZERO);
				shoot(p, z, part, "awm");
				check(h, z.isAlive(), "a sniper round in its " + part + " killed a zombie");
			}
			Wounds w = Wounds.of(z);
			check(h, w.off(BodyPart.UPPER_ARM_LEFT) && w.dentL + w.dentR > 0, "the sniper did not take its arm off and cave its side: " + Integer.toBinaryString(w.off));
			z.snapTo(o.x, o.y, o.z, 0, 0);
			shoot(p, z, BodyPart.FOREHEAD, "awm");
			check(h, !z.isAlive() && Wounds.of(z).head == BodyHits.NO_HEAD, "its head did not go: alive " + z.isAlive() + " head " + Long.toHexString(Wounds.of(z).head));
			later(h, 40, () -> {
				check(h, Corpses.is(z), "a zombie's body went");
				z.discard();
				h.succeed();
			});
		});
	}

	/** A skeleton loses the bone a pistol hits; a Deagle in the skull bursts it, and the splinters stick in the wall behind. */
	@GameTest(maxTicks = 200)
	public void bodiesSkeletonBonesAndSkull(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			ServerPlayer p = player(h, o.add(0, 0, 7));
			Mob s = put(h, EntityTypes.SKELETON, o, false);
			s.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			s.setHealth(200);
			shoot(p, s, BodyPart.LOWER_ARM_RIGHT, Guns.M1911);
			check(h, Wounds.of(s).off(BodyPart.LOWER_ARM_RIGHT) && Wounds.of(s).off(BodyPart.HAND_RIGHT), "a pistol did not take the skeleton's forearm off");
			// A wall behind it, two blocks back.
			for (int x = -3; x <= 3; x++) for (int y = 0; y <= 4; y++) level.setBlock(BlockPos.containing(o.add(x, y, -3)), Blocks.OAK_PLANKS.defaultBlockState(), 2);
			shoot(p, s, BodyPart.FOREHEAD, "deagle");
			check(h, Wounds.of(s).head == BodyHits.NO_HEAD, "a Deagle did not burst the skull");
			int met = Fragments.spray(level, p, s, o.add(0, 1.6, -0.3), new Vec3(0, 0, -1), 12, 0.5);
			check(h, met >= 9, "only " + met + " of 12 splinters met the wall");
			h.succeed();
		});
	}

	/** Any round into a creeper and it goes up at once. */
	@GameTest(maxTicks = 100)
	public void bodiesCreeperGoesUp(GameTestHelper h) {
		Vec3 o = floor(h, 10).add(0, 40, 0);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 9));
			p.getAbilities().invulnerable = true;
			Mob c = put(h, EntityTypes.CREEPER, o, false);
			c.setNoGravity(true);
			shoot(p, c, BodyPart.CHEST, Guns.M1911);
			check(h, c.isRemoved(), "a shot creeper did not go up");
			h.succeed();
		});
	}

	/** A sniper round takes off a cow's leg; one in a spider's leg takes it and it limps. Heavy things move less. */
	@GameTest(maxTicks = 200)
	public void bodiesSniperLimbsAndWeight(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 9));
			Mob cow = put(h, EntityTypes.COW, o, false);
			cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
			cow.setHealth(400);
			shoot(p, cow, BodyPart.UPPER_ARM_LEFT, "awm");
			check(h, Wounds.of(cow).off(BodyPart.UPPER_ARM_LEFT) && Wounds.of(cow).foreL == 2, "the cow kept its leg");
			Mob sp = put(h, EntityTypes.SPIDER, o.add(5, 0, 0), false);
			sp.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			sp.setHealth(200);
			BodyPart leg = BodyMap.parts(sp).keySet().stream().filter(BodyPart::leg).findFirst().orElse(BodyMap.parts(sp).keySet().stream().filter(BodyPart::arm).findFirst().orElse(null));
			check(h, leg != null, "a spider has no legs to shoot: " + BodyMap.parts(sp).keySet());
			shoot(p, sp, leg, "deagle");
			Wounds w = Wounds.of(sp);
			check(h, w.off(leg) && w.legL + w.legR > 0 && w.speed() < 1, "the spider kept its " + leg + ": " + Integer.toBinaryString(w.off) + " speed " + w.speed());
			check(h, MobTraits.moves(cow) < 0.4 && MobTraits.moves(p) > 0.9, "weights are wrong: cow " + MobTraits.moves(cow) + " man " + MobTraits.moves(p));
			h.succeed();
		});
	}

	/** A horse shot in the body throws its rider, bolts and is dead within its bleed; a carriage horse's carriage goes over. */
	@GameTest(maxTicks = 700)
	public void bodiesHorseBoltsAndBleedsOut(GameTestHelper h) {
		Vec3 o = floor(h, 16);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 10));
			Mob horse = put(h, EntityTypes.HORSE, o, true);
			Mob rider = put(h, EntityTypes.VILLAGER, o, false);
			rider.startRiding(horse, true, false);
			shoot(p, horse, BodyPart.BELLY, Guns.M1911);
			check(h, horse.isAlive() && !rider.isPassenger(), "it did not throw its rider (alive " + horse.isAlive() + ")");
			var carriage = com.sparky.lanternring.carriage.Carriages.CARRIAGE.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
			carriage.snapTo(o.x + 8, o.y, o.z, 0, 0);
			h.getLevel().addFreshEntity(carriage);
			int[] t = {0};
			each(h, () -> {
				if (t[0] < 0) return;
				if (++t[0] == 5) {
					var ch = carriage.horse();
					check(h, ch != null, "the carriage came without a horse");
					shoot(p, ch, BodyPart.CHEST, "deagle");
					check(h, carriage.over() != 0, "its carriage stayed up");
				}
				if (t[0] > 5 && !horse.isAlive()) {
					t[0] = -1;
					check(h, Corpses.is(horse), "the horse's body went");
					carriage.discard();
					h.succeed();
				}
			});
		});
	}

	/** Skinning a cow: locked in place, +1, +2, +2 leather by the end; getting hit stops it. */
	@GameTest(maxTicks = 700)
	public void bodiesSkinning(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 1.6));
			p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob cow = put(h, EntityTypes.COW, o, false);
			cow.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 1000);
			later(h, 25, () -> {
				check(h, Corpses.is(cow), "the cow's body went");
				check(h, Skinning.start(p, cow), "skinning would not start");
				check(h, p.getAttributeValue(Attributes.MOVEMENT_SPEED) < 1e-6, "he can still walk while skinning");
				int[] t = {0};
				each(h, () -> {
					if (t[0] < 0) return;
					t[0]++;
					if (Skinning.busy(p)) return;
					t[0] = -1;
					int leather = p.getInventory().countItem(Items.LEATHER);
					check(h, leather == 5, "skinning a cow gave " + leather + " leather, not 1 + 2 + 2");
					check(h, CorpseState.of(cow).skinned() == 3 && !Skinning.start(p, cow), "it can be skinned again");
					check(h, p.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.05, "he is still held");
					h.succeed();
				});
			});
		});
	}

	/** Swings go right, left, overhead; an early swing into a horse catches and lets go again. */
	@GameTest(maxTicks = 200)
	public void bodiesSwordCatches(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 1.5));
			p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob horse = put(h, EntityTypes.HORSE, o, false);
			check(h, SwordCatch.next(p) == SwordCatch.Swing.RIGHT_TO_LEFT, "the first swing is not right to left");
			check(h, SwordCatch.catchChance(horse, 0) >= 1 && SwordCatch.catchChance(put(h, EntityTypes.CHICKEN, o.add(3, 0, 0), false), 1) < 0.2, "catching is wrong");
			SwordCatch.landed(p, horse, 0);
			check(h, SwordCatch.stuck(p) && SwordCatch.next(p) == SwordCatch.Swing.LEFT_TO_RIGHT, "an early swing into a horse did not catch");
			later(h, 30, () -> {
				check(h, !SwordCatch.stuck(p), "the sword never came out");
				h.succeed();
			});
		});
	}

	/** The dead come in the dark and stay away from something bigger; a shot is heard far off. */
	@GameTest(maxTicks = 200)
	public void bodiesHordesInTheDark(GameTestHelper h) {
		Vec3 o = floor(h, 40);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			// A dark room under the floor.
			BlockPos c = BlockPos.containing(o.add(0, -8, 0));
			for (BlockPos b : BlockPos.betweenClosed(c.offset(-50, -1, -50), c.offset(50, 4, 50))) {
				boolean shell = b.getY() == c.getY() - 1 || b.getY() == c.getY() + 4;
				level.setBlock(b, shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
			}
			later(h, 20, () -> {
				check(h, Hordes.wanted(level, c) > 0, "no dead are wanted in the dark: light " + level.getMaxLocalRawBrightness(c));
				int came = Hordes.fill(level, c, Vec3.atBottomCenterOf(c));
				check(h, came > 0, "none came in the dark");
				Mob warden = put(h, EntityTypes.WARDEN, Vec3.atBottomCenterOf(c).add(4, 0, 0), false);
				check(h, Hordes.threat(level, Vec3.atBottomCenterOf(c)), "a warden is no threat");
				check(h, Hordes.fill(level, c, Vec3.atBottomCenterOf(c)) == 0, "they came with a warden there");
				warden.discard();
				for (Entity e : level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(c).inflate(60))) if (e instanceof net.minecraft.world.entity.monster.zombie.Zombie) e.discard();
				h.succeed();
			});
		});
	}

	/** Every creature written down for the Builder: its weight, hide, weak points, food and mind. */
	@GameTest(maxTicks = 40)
	public void bodiesMobSheet(GameTestHelper h) {
		try {
			Path root = Path.of("").toAbsolutePath();
			while (root != null && !Files.exists(root.resolve("settings.gradle"))) root = root.getParent();
			Path to = (root == null ? Path.of("").toAbsolutePath() : root.resolve("reports")).resolve("mob-sheet.json");
			int n = Bodies.write(h.getLevel(), to);
			check(h, n > 80, "only " + n + " creatures written");
			String s = Files.readString(to);
			check(h, s.contains("\"minecraft:horse\"") && s.contains("\"weight\": 500") && s.contains("\"leather\""), "the sheet is missing things");
			check(h, MobTraits.written("minecraft:creeper") != null && MobTraits.written("lanternring:t_rex_big") != null, "traits are not read");
		} catch (java.io.IOException e) {
			throw h.assertionException(Component.literal(e.toString()));
		}
		h.succeed();
	}
}
