package com.sparky.lanternring.test;

import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HeadGrid;
import com.sparky.lanternring.wound.Matter;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.WoundRules;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGameAccess;
import com.sparky.lanternring.zombies.ZombieGun;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BULLETWOUND, on the server: real rounds fired at real bodies. The brain's side kills in one and the other side does not;
 * each part takes the hearts it is set to; heads lose the piece the round flew through; a flank shot gives the limp and the
 * low arm; zombies never bleed; caps hold; blocks stop, pass or break. Each test stands on its own floor far from the rest.
 */
public class BulletWoundServerTest {
	private static int made;

	private static void fail(GameTestHelper h, String why) {
		throw h.assertionException(Component.literal(why));
	}

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) fail(h, why);
	}

	/** A floor of its own, its chunks kept loaded; the middle of its top. */
	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-26008 - 208 * made++, 180, -14008);
		for (int x = (o.getX() - r - 32) >> 4; x <= (o.getX() + r + 32) >> 4; x++)
			for (int z = (o.getZ() - r - 48) >> 4; z <= (o.getZ() + r + 64) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return Vec3.atBottomCenterOf(o.above());
	}

	/** Runs the test once its chunks tick and bodies can be met there. */
	private static void ready(GameTestHelper h, Vec3 o, Runnable test) {
		int[] t = {0};
		h.onEachTick(() -> {
			if (t[0] < 0) return;
			boolean up = true;
			for (int x = -16; x <= 16; x += 16) for (int z = -32; z <= 48; z += 16) up &= h.getLevel().isPositionEntityTicking(BlockPos.containing(o.add(x, 0, z)));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	/** A body facing +z (yaw 0), standing still. */
	private static <T extends Mob> T stand(GameTestHelper h, EntityType<T> type, Vec3 at) {
		ServerLevel level = h.getLevel();
		T e = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		e.yBodyRot = e.yBodyRotO = 0;
		e.setYHeadRot(0);
		e.setNoAi(true);
		e.setPersistenceRequired();
		for (EquipmentSlot s : EquipmentSlot.values()) e.setItemSlot(s, ItemStack.EMPTY);
		level.addFreshEntity(e);
		return e;
	}

	/** Fires the 1911 at a part from {@code from} blocks away along {@code way} (the way the round flies). */
	private static void shoot(ServerPlayer p, LivingEntity e, BodyPart part, Vec3 way, double from) {
		Vec3 at = BodyMap.middle(e, part), d = way.normalize();
		if (e.tickCount >= 0) System.out.println("[wound] aim " + part + " of " + e.getType().toShortString() + " yaw " + e.yBodyRot + ": " + BodyMap.trace(e, at.subtract(d.scale(from)), at.add(d.scale(1))).stream()
				.map(x -> x.part().key() + "/" + x.vol().limb() + "@" + String.format("%.2f %.2f %.2f", x.in().x - e.getX(), x.in().y - e.getY(), x.in().z - e.getZ())).toList());
		Wounds was = Wounds.of(e);
		Ballistics.fire(p.level(), p, Guns.byId(Guns.M1911), false, 1, at.subtract(d.scale(from)), d);
		if (Wounds.of(e) == was) System.out.println("[wound] MISSED: flying " + Ballistics.flying() + ", seen " + p.level().getEntities(p, e.getBoundingBox().inflate(6)).stream().map(x -> x.getType().toShortString() + "@" + x.position().subtract(e.position())).toList()
				+ " alive " + e.isAlive() + " blocks " + p.level().getBlockState(BlockPos.containing(at.subtract(d.scale(from)))) + p.level().getFluidState(BlockPos.containing(at.subtract(d.scale(from)))) + " loaded " + p.level().isLoaded(BlockPos.containing(at.subtract(d.scale(from)))) + " tag " + e.getId());
	}

	/** Straight at its face. */
	private static final Vec3 FACE = new Vec3(0, 0, -1);

	@GameTest(maxTicks = 300)
	public void woundBrainSideKillsInOne(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		// 🌐 MPSYNC: the husk's numbers are the server's, shared by every test running at once: only this test changes
		// them (the trapdoor test shoots a zombie), and they go back even when a check fails, so no other test sees them.
		ready(h, o, () -> {
			try {
				brainSides(h, o, p);
			} finally {
				HitSettings.SERVER.put("minecraft:husk", (HitProfile) null);
			}
			h.succeed();
		});
	}

	private static void brainSides(GameTestHelper h, Vec3 o, ServerPlayer p) {
		{
			for (BodyPart brain : new BodyPart[] {BodyPart.HEAD_LEFT, BodyPart.HEAD_RIGHT}) {
				HitProfile set = HitProfile.fresh(HitProfile.Kind.ZOMBIE);
				set.brain = brain;
				HitSettings.SERVER.put("minecraft:husk", set);
				Mob a = stand(h, EntityTypes.HUSK, o), b;
				shoot(p, a, brain, FACE, 5);
				check(h, !a.isAlive(), "a shot into the brain's side (" + brain + ") left it alive on " + a.getHealth());
				a.discard();
				b = stand(h, EntityTypes.HUSK, o);
				shoot(p, b, brain.mirror(), FACE, 5);
				check(h, b.isAlive(), "a shot into the other side than " + brain + " killed it");
				float lost = b.getMaxHealth() - b.getHealth();
				// 🎯 GUNFEEL: a pistol's round takes PISTOL_X of the hearts.
				check(h, Math.abs(lost - 16 * Ballistics.PISTOL_X) < 0.05, "the other side is set to 8 hearts (x" + Ballistics.PISTOL_X + " for a pistol) and took " + lost / 2);
				b.discard();
			}
		}
	}

	@GameTest(maxTicks = 300)
	public void woundEachPartTakesItsHearts(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			HitProfile set = HitProfile.fresh(HitProfile.Kind.ZOMBIE);
			set.brain = null;
			// What people do not have (wings, a tail) is WoundsAllServerTest's.
			List<BodyPart> people = java.util.Arrays.stream(BodyPart.ALL).filter(x -> x.ordinal() <= BodyPart.FOOT_RIGHT.ordinal()).toList();
			for (BodyPart part : BodyPart.ALL) set.hearts[part.ordinal()] = 0.5f + part.ordinal() * 0.25f;
			HitSettings.SERVER.put("minecraft:drowned", set);
			List<String> wrong = new ArrayList<>();
			for (BodyPart part : people) {
				Mob e = stand(h, EntityTypes.DROWNED, o);
				e.setHealth(e.getMaxHealth());
				Vec3 way = switch (part) {
					case CROWN -> new Vec3(0, -1, 0);
					case HEAD_BACK -> new Vec3(0, 0, 1);
					// From its own side, so its raised arms are not in the way: facing +z, its left is +x.
					case SIDE_LEFT, UPPER_ARM_LEFT, LOWER_ARM_LEFT, HAND_LEFT, UPPER_LEG_LEFT, LOWER_LEG_LEFT, FOOT_LEFT -> new Vec3(-1, 0, 0);
					case SIDE_RIGHT, UPPER_ARM_RIGHT, LOWER_ARM_RIGHT, HAND_RIGHT, UPPER_LEG_RIGHT, LOWER_LEG_RIGHT, FOOT_RIGHT -> new Vec3(1, 0, 0);
					default -> FACE;
				};
				List<BodyMap.Hit> hits = BodyMap.trace(e, BodyMap.middle(e, part).subtract(way.scale(1.5)), BodyMap.middle(e, part).add(way.scale(1.5)));
				BodyMap.Hit first = hits.stream().filter(x -> x.part() == part).findFirst().orElse(null);
				if (first == null) wrong.add(part + " is not on the line aimed at it (" + hits.stream().map(x -> x.part().key()).toList() + ")");
				else {
					WoundRules.hit(h.getLevel(), p, e, first, way, 1, 1, 1);
					float lost = e.getMaxHealth() - Math.max(0, e.getHealth());
					if (Math.abs(lost / 2 - set.hearts(part)) > 0.03) wrong.add(part + " is set to " + set.hearts(part) + " hearts and took " + lost / 2);
				}
				e.discard();
			}
			HitSettings.SERVER.put("minecraft:drowned", (HitProfile) null);
			check(h, wrong.isEmpty(), String.join("; ", wrong));
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundHeadsComeApartByTrajectory(GameTestHelper h) {
		// In at the left front, out at the right back: the right back goes, the left back stays.
		long a = HeadGrid.carve(0, 0.2, 0.55, 0, 0.62, 0.05, 1, 1);
		check(h, HeadGrid.gone(a, 3, 2, 3) && !HeadGrid.gone(a, 0, 2, 3), "left front to right back took " + Long.toHexString(a));
		// Low: the jaw. Over the top: the crown, and the jaw stays.
		long low = HeadGrid.carve(0, 0.5, 0.1, 0, 0, 0.02, 1, 1), top = HeadGrid.carve(0, 0.5, 0.95, 0, 0, 0, 1, 1);
		check(h, HeadGrid.goneShare(low, BodyPart.JAW) > 0 && HeadGrid.goneShare(low, BodyPart.CROWN) == 0, "a low shot took " + Long.toHexString(low));
		check(h, HeadGrid.goneShare(top, BodyPart.CROWN) > 0.3 && HeadGrid.goneShare(top, BodyPart.JAW) == 0, "a top shot took " + Long.toHexString(top));
		// Real rounds into a real zombie: the second takes more, and the body says so.
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			Mob z = stand(h, EntityTypes.ZOMBIE, o);
			z.setHealth(z.getMaxHealth());
			HitProfile tough = HitProfile.fresh(HitProfile.Kind.ZOMBIE);
			// It faces +z: its left is +x. In through its right cheek from its right front, out at the left back.
			shoot(p, z, BodyPart.HEAD_RIGHT, new Vec3(0.75, 0, -1), 4);
			long one = Wounds.of(z).head;
			check(h, one != 0 && HeadGrid.gone(one, 0, 1, 3) | HeadGrid.gone(one, 0, 2, 3), "in at the right front, the left back is still there: " + Long.toHexString(one));
			z.setHealth(z.getMaxHealth());
			shoot(p, z, BodyPart.JAW, FACE, 4);
			long two = Wounds.of(z).head;
			check(h, Long.bitCount(two) > Long.bitCount(one) && (two & one) == one, "the second shot took nothing more");
			check(h, Wounds.of(z).off(BodyPart.JAW), "a low shot left the jaw on");
			// What is gone lets the next round through.
			check(h, Double.isNaN(HeadGrid.firstSolid(~0L, 0.5, 0.5, 0, 0, 0, 1)), "a round stops in a head that is gone");
			z.discard();
			h.succeed();
		});
	}

	/** 🧲 MODMERGE: what comes out is what was there, more of it from a bigger round, and a strong round tears a hole where it leaves. */
	@GameTest(maxTicks = 300)
	public void woundMatterByPlaceAndRound(GameTestHelper h) {
		var flesh = com.sparky.lanternring.wound.Creatures.Stuff.DRY;
		// Straight in over the eyes, out at the back: skull and brain, no teeth. Low: teeth and meat, no brain.
		org.joml.Vector3f a = new org.joml.Vector3f(0.4f, 0.7f, 0), b = new org.joml.Vector3f(0.4f, 0.7f, 1);
		int top = Matter.spill(flesh, BodyPart.FOREHEAD, a, b, false, 0, HeadGrid.carve(0, 0.4, 0.7, 0, 0, 0, 1, 1), 1);
		int low = Matter.spill(flesh, BodyPart.JAW, a, b, false, 0, HeadGrid.JAW, 1);
		check(h, Matter.BRAIN.count(top) >= 3 && Matter.BONE.count(top) > 0 && Matter.TEETH.count(top) == 0, "a high head shot threw " + Integer.toHexString(top));
		check(h, Matter.TEETH.count(low) > 0 && Matter.BRAIN.count(low) == 0, "a jaw shot threw " + Integer.toHexString(low));
		// The chest holds lungs and a heart, the belly guts, a leg bone and meat, a skeleton bone only.
		int chest = Matter.spill(flesh, BodyPart.CHEST, new org.joml.Vector3f(0.42f, 0.7f, 0), new org.joml.Vector3f(0.42f, 0.7f, 1), false, 0, 0, 1);
		int belly = Matter.spill(flesh, BodyPart.BELLY, new org.joml.Vector3f(0.42f, 0.25f, 0), new org.joml.Vector3f(0.42f, 0.25f, 1), false, 0, 0, 1);
		int leg = Matter.spill(flesh, BodyPart.UPPER_LEG_LEFT, new org.joml.Vector3f(0.5f, 0.6f, 0), new org.joml.Vector3f(0.5f, 0.6f, 1), false, 0, 0, 1);
		int bones = Matter.spill(com.sparky.lanternring.wound.Creatures.Stuff.BONE, BodyPart.CHEST, a, b, false, 0, 0, 1);
		check(h, Matter.HEART.count(chest) > 0 && Matter.LUNG.count(chest) > 0 && Matter.GUT.count(chest) == 0, "the chest threw " + Integer.toHexString(chest));
		check(h, Matter.GUT.count(belly) > 0 && Matter.HEART.count(belly) + Matter.LUNG.count(belly) == 0, "the belly threw " + Integer.toHexString(belly));
		check(h, Matter.BONE.count(leg) > 0 && Matter.MEAT.count(leg) > 0 && Matter.GUT.count(leg) == 0, "the leg threw " + Integer.toHexString(leg));
		check(h, Matter.total(bones) > 0 && Matter.total(bones) == Matter.BONE.count(bones), "a skeleton threw " + Integer.toHexString(bones));
		check(h, Matter.spill(com.sparky.lanternring.wound.Creatures.Stuff.METAL, BodyPart.CHEST, a, b, false, 0, 0, 1) == 0, "a golem has insides");
		// More from a bigger round, never more than the most.
		int was = 0;
		for (double power : new double[] {0.6, 1, 1.4, 1.65, 2.2}) {
			int n = Matter.total(Matter.spill(flesh, BodyPart.FOREHEAD, a, b, false, 0, ~0L, power));
			check(h, n > was && n <= Matter.MOST, "power " + power + " threw " + n + " after " + was);
			was = n;
		}
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			// The same belly and the same head, by a 1911 and by a Deagle.
			float[] in = new float[2];
			int[] lost = new int[2], out = new int[2];
			for (int i = 0; i < 2; i++) {
				Mob z = stand(h, EntityTypes.ZOMBIE, o);
				z.setHealth(z.getMaxHealth());
				Vec3 to = BodyMap.middle(z, BodyPart.BELLY);
				Ballistics.fire(h.getLevel(), p, Guns.byId(i == 0 ? Guns.M1911 : "deagle"), false, 1, to.subtract(FACE.scale(3)), FACE);
				Wounds w = Wounds.of(z);
				check(h, !w.holes.isEmpty(), "the round left no hole");
				in[i] = w.holes.get(0).size();
				for (Wounds.Hole x : w.holes) if (x.look() >= Wounds.EXIT) {
					out[i]++;
					check(h, (x.look() & Wounds.WET) == 0, "a zombie's torn hole is wet");
					check(h, x.size() > in[i] * 1.3, "it is no bigger where it came out");
				}
				z.discard();
				z = stand(h, EntityTypes.ZOMBIE, o);
				to = BodyMap.middle(z, BodyPart.HEAD_RIGHT);
				Ballistics.fire(h.getLevel(), p, Guns.byId(i == 0 ? Guns.M1911 : "deagle"), false, 1, to.subtract(FACE.scale(3)), FACE);
				lost[i] = Long.bitCount(Wounds.of(z).head);
				z.discard();
			}
			check(h, out[0] == 0 && out[1] == 1, "torn holes: 1911 " + out[0] + ", Deagle " + out[1]);
			check(h, in[1] > in[0] * 1.2, "the Deagle's hole is " + in[1] + ", the 1911's " + in[0]);
			check(h, lost[0] > 0 && lost[1] > lost[0], "head blocks gone: 1911 " + lost[0] + ", Deagle " + lost[1]);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundFlankLimpsAndArmHangs(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			Mob z = stand(h, EntityTypes.ZOMBIE, o);
			double whole = z.getAttributeValue(Attributes.MOVEMENT_SPEED);
			shoot(p, z, BodyPart.SIDE_LEFT, new Vec3(-1, 0, 0), 4);
			Wounds w = Wounds.of(z);
			check(h, w.dentL == 1 && w.dentR == 0, "its left side is not caved in (" + w.dentL + ", " + w.dentR + ")");
			check(h, w.legL == 1 && w.legR == 0, "it does not limp on its left");
			check(h, w.armL == 1 && w.armR == 0, "its left arm does not hang");
			z.removeAllEffects();
			double now = z.getAttributeValue(Attributes.MOVEMENT_SPEED);
			check(h, now < whole * 0.75 && now > whole * 0.4, "it walks at " + now + " of " + whole);
			z.setHealth(z.getMaxHealth());
			shoot(p, z, BodyPart.SIDE_RIGHT, new Vec3(1, 0, 0), 4);
			check(h, Wounds.of(z).drags(), "with both sides shot it does not drag itself");
			z.removeAllEffects();
			check(h, z.getAttributeValue(Attributes.MOVEMENT_SPEED) < now * 0.6, "dragging itself it is as fast as limping");
			z.discard();
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundLimbsArmsJawKnee(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			Mob z = stand(h, EntityTypes.ZOMBIE, o);
			z.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			shoot(p, z, BodyPart.LOWER_ARM_RIGHT, new Vec3(1, 0, 0), 3);
			check(h, z.getMainHandItem().isEmpty(), "it still holds its sword");
			check(h, !h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(o, o).inflate(4), i -> i.getItem().is(Items.IRON_SWORD)).isEmpty(), "its sword is not on the ground");
			check(h, WoundRules.strikes(Wounds.of(z)) < 1 && WoundRules.strikes(Wounds.of(z)) > 0, "one arm down it strikes as before");
			z.setHealth(20);
			shoot(p, z, BodyPart.LOWER_LEG_LEFT, new Vec3(-1, 0, 0), 3);
			check(h, Wounds.of(z).legL == 1, "a leg shot does not make it limp");
			z.setHealth(20);
			shoot(p, z, BodyPart.LOWER_LEG_LEFT, new Vec3(-1, 0, 0), 3);
			check(h, Wounds.of(z).legL == 2 && Wounds.of(z).off(BodyPart.LOWER_LEG_LEFT) && Wounds.of(z).drags(), "a second one does not take its knee");
			Mob y = stand(h, EntityTypes.ZOMBIE, o.add(4, 0, 0));
			Wounds w = new Wounds();
			w.armL = w.armR = 1;
			w.takeOff(BodyPart.JAW);
			Wounds.put(y, w);
			check(h, WoundRules.strikes(Wounds.of(y)) == 0, "no arms and no jaw, and it still bites");
			z.discard();
			y.discard();
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundZombiesNeverBleedPeopleDo(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ServerPlayer p = player(h, o.add(0, 0, 8));
		ready(h, o, () -> {
			for (EntityType<? extends Mob> t : List.of(EntityTypes.ZOMBIE, EntityTypes.HUSK)) {
				Mob z = stand(h, t, o);
				for (BodyPart part : new BodyPart[] {BodyPart.CHEST, BodyPart.BELLY, BodyPart.UPPER_LEG_LEFT, BodyPart.SIDE_RIGHT}) {
					z.setHealth(z.getMaxHealth());
					shoot(p, z, part, FACE, 4);
				}
				Wounds w = Wounds.of(z);
				check(h, w.bleed == 0 && w.dripsUntil == 0, "a zombie bleeds");
				check(h, !w.holes.isEmpty() && w.holes.stream().allMatch(x -> x.look() == Wounds.DRY), "a zombie's holes are not dry: " + w.holes);
				z.discard();
			}
			Mob v = stand(h, EntityTypes.VILLAGER, o);
			shoot(p, v, BodyPart.UPPER_LEG_LEFT, FACE, 4);
			Wounds w = Wounds.of(v);
			check(h, w.bleed > 0 && w.holes.size() == 1 && w.holes.get(0).look() == Wounds.BLOOD, "a villager does not bleed");
			HitProfile dry = HitProfile.fresh(HitProfile.Kind.VILLAGER);
			dry.bleeds = false;
			HitSettings.SERVER.put("minecraft:wandering_trader", dry);
			Mob q = stand(h, EntityTypes.WANDERING_TRADER, o.add(4, 0, 0));
			shoot(p, q, BodyPart.UPPER_LEG_LEFT, FACE, 4);
			check(h, Wounds.of(q).bleed == 0, "bleeding switched off, it still bleeds");
			HitSettings.SERVER.put("minecraft:wandering_trader", (HitProfile) null);
			Mob cow = stand(h, EntityTypes.COW, o.add(-4, 0, 0));
			shoot(p, cow, BodyPart.CHEST, new Vec3(1, 0, 0), 2);
			check(h, Wounds.of(cow).holes.size() == 1, "a cow takes no wound");
			v.discard();
			q.discard();
			cow.discard();
			h.succeed();
		});
	}

	@GameTest(maxTicks = 400)
	public void woundRoundZombies(GameTestHelper h) {
		// The rounds' own zombies, on their own skeleton: the brain's side kills at any round, a flank shot limps it, both knees and it crawls.
		Vec3 o = floor(h, 14);
		ServerPlayer p = player(h, o.add(0, 0, 10));
		ZombieGame g = ZombieGame.create(h.getLevel(), List.of(p), 5, true);
		Rotwalker a = ZombieGameAccess.make(g, o.add(-4, 0, 0), "walk", 1.6, "zm_walk_a", 900, 12, "a", true);
		Rotwalker b = ZombieGameAccess.make(g, o, "walk", 1.6, "zm_walk_a", 900, 12, "b", true);
		Rotwalker c = ZombieGameAccess.make(g, o.add(4, 0, 0), "walk", 1.6, "zm_walk_a", 900, 12, "c", true);
		ready(h, o, () -> h.runAfterDelay(45, () -> {
			for (Rotwalker z : List.of(a, b, c)) {
				z.yBodyRot = 0;
				z.setYRot(0);
				check(h, z.up(), "it has not risen");
			}
			shoot(p, a, BodyPart.HEAD_LEFT, FACE, 4);
			check(h, !a.isAlive(), "the brain's side did not kill a round 12 zombie (" + (a.body() == null ? "?" : a.body().hp) + " left, head " + Long.toHexString(Wounds.of(a).head) + ")");
			double hp = b.body().hp;
			shoot(p, b, BodyPart.HEAD_RIGHT, FACE, 4);
			check(h, b.isAlive() && Math.abs(hp - b.body().hp - 80 * Ballistics.PISTOL_X) < 0.5, "the other side took " + (hp - b.body().hp) + " of it, not " + 80 * Ballistics.PISTOL_X + ": " + b.getItemBySlot(EquipmentSlot.HEAD) + Wounds.of(b).holes + Long.toHexString(Wounds.of(b).head));
			check(h, Wounds.of(b).head != 0, "its head is whole");
			double whole = c.speed;
			shoot(p, c, BodyPart.SIDE_LEFT, new Vec3(-1, 0, 0), 2);
			Wounds w = Wounds.of(c);
			check(h, w.dentL > 0 && w.legL > 0 && w.armL > 0, "a flank shot: dent " + w.dentL + ", leg " + w.legL + ", arm " + w.armL);
			check(h, w.bleed == 0, "it bleeds");
			h.runAfterDelay(25, () -> {
				check(h, c.speedNow() < whole * 0.75 && c.speedNow() > 0, "it goes " + c.speedNow() + " of " + whole);
				shoot(p, c, BodyPart.LOWER_LEG_RIGHT, new Vec3(1, 0, 0), 2);
				shoot(p, c, BodyPart.LOWER_LEG_RIGHT, new Vec3(1, 0, 0), 2);
				check(h, c.crawling(), "its knee is gone and it still walks: " + Wounds.of(c).legR);
				g.stop();
				h.succeed();
			});
		}));
		h.onEachTick(() -> {
			if (!g.stopped()) g.tick();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundCapsHoldWithSixtyZombies(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		ServerPlayer p = player(h, o.add(0, 0, 12));
		ready(h, o, () -> {
			List<Mob> all = new ArrayList<>();
			for (int i = 0; i < 60; i++) all.add(stand(h, EntityTypes.ZOMBIE, o.add(i % 10 * 2 - 9, 0, i / 10 * 2 - 8)));
			long t = System.nanoTime();
			int shots = 0;
			for (int k = 0; k < 20; k++) for (Mob z : all) {
				z.setHealth(20);
				shoot(p, z, k % 2 == 0 ? BodyPart.CHEST : BodyPart.BELLY, FACE, 0.9);
				shots++;
			}
			double ms = (System.nanoTime() - t) / 1e6;
			for (Mob z : all) check(h, Wounds.of(z).holes.size() <= Wounds.MAX_HOLES && !Wounds.of(z).holes.isEmpty(), Wounds.of(z).holes.size() + " holes on one body");
			System.out.println("[wound] " + shots + " rounds into 60 zombies in " + Math.round(ms) + " ms, " + Math.round(ms / shots * 1000) + " us each");
			check(h, ms / shots < 4, "a round costs " + ms / shots + " ms");
			all.forEach(Mob::discard);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundBlocksStopPassAndBreak(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ServerLevel level = h.getLevel();
		ServerPlayer p = player(h, o.add(0, 0, 10));
		ready(h, o, () -> {
			BlockPos at = BlockPos.containing(o.add(0, 1, 3));
			// A zombie, not a husk: woundBrainSideKillsInOne changes the husk's numbers while this runs beside it.
			Mob z = stand(h, EntityTypes.ZOMBIE, o);
			z.setHealth(20);
			Vec3 from = o.add(0.02, 1.2, 8);
			Runnable fire = () -> Ballistics.fire(level, p, Guns.byId(Guns.M1911), false, 1, from, FACE);
			level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
			fire.run();
			check(h, z.getHealth() == 20, "a round came through a block of stone");
			level.setBlock(at, Blocks.OAK_PLANKS.defaultBlockState(), 2);
			fire.run();
			check(h, z.getHealth() == 20, "a 1911 round came through a whole block of planks");
			// A trapdoor is three pixels of wood: through, with less force.
			level.setBlock(at, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true), 2);
			fire.run();
			float lost = 20 - z.getHealth();
			check(h, lost > 0 && lost < 8, "through a trapdoor it took " + lost + " (8 without)");
			z.setHealth(20);
			level.setBlock(at, Blocks.GLASS.defaultBlockState(), 2);
			fire.run();
			check(h, level.getBlockState(at).is(Blocks.GLASS), "the first round broke the glass");
			z.setHealth(20);
			fire.run();
			check(h, level.getBlockState(at).isAir(), "the second round did not break the glass");
			z.discard();
			h.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void woundBulletFliesAndFalls(GameTestHelper h) {
		Vec3 o = floor(h, 40);
		ServerPlayer p = player(h, o.add(0, 0, -38));
		ready(h, o, () -> {
			Mob far = stand(h, EntityTypes.HUSK, o.add(0, 0, 36));
			float full = far.getHealth();
			// 60 blocks at 253 a second is 5 ticks; it falls 0.3 blocks on the way.
			Vec3 from = o.add(0.02, 1.35, -24);
			Ballistics.fire(h.getLevel(), p, Guns.byId(Guns.M1911), false, 1, from, new Vec3(0, 0, 1));
			check(h, far.getHealth() == full, "it crossed 60 blocks in no time");
			h.runAfterDelay(8, () -> {
				check(h, far.getHealth() < full, "it never got there");
				Wounds.Hole x = Wounds.of(far).holes.get(0);
				double fell = 1.35 - x.y();
				check(h, fell > 0.1 && fell < 0.6, "it fell " + fell + " blocks");
				far.discard();
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 160)
	public void woundRatesOfFire(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ServerPlayer p = player(h, o);
		p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Guns.stack("an94"));
		HitSettings.SERVER.put("an94", new HitSettings.Rate(300, HitSettings.AUTO));
		ItemStack gun = p.getMainHandItem();
		int[] was = new int[1];
		h.runAtTickTime(5, () -> {
			was[0] = gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			ZombieGun.input(p, ZombieGun.DOWN);
		});
		h.runAtTickTime(45, () -> {
			ZombieGun.input(p, ZombieGun.UP);
			int fired = was[0] - gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			check(h, fired >= 9 && fired <= 11, "300 a minute held for 2 s fired " + fired);
			HitSettings.SERVER.put("an94", new HitSettings.Rate(600, HitSettings.BURST));
		});
		h.runAtTickTime(60, () -> {
			was[0] = gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			ZombieGun.input(p, ZombieGun.DOWN);
		});
		h.runAtTickTime(62, () -> ZombieGun.input(p, ZombieGun.UP));
		h.runAtTickTime(80, () -> {
			int fired = was[0] - gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			check(h, fired == 2, "its burst of 2 fired " + fired);
			HitSettings.SERVER.put("an94", new HitSettings.Rate(600, HitSettings.SINGLE));
			was[0] = gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			ZombieGun.input(p, ZombieGun.DOWN);
		});
		h.runAtTickTime(110, () -> {
			int fired = was[0] - gun.getOrDefault(com.sparky.lanternring.ModComponents.ROUNDS, 0);
			check(h, fired == 1, "held on single it fired " + fired);
			ZombieGun.input(p, ZombieGun.UP);
			HitSettings.SERVER.put("an94", (HitSettings.Rate) null);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void woundSettingsSaveAndShare(GameTestHelper h) {
		HitSettings a = new HitSettings(), b = new HitSettings();
		HitProfile cow = HitProfile.fresh(HitProfile.Kind.ANIMAL);
		cow.brain = BodyPart.HEAD_BACK;
		cow.bleeds = true;
		cow.hearts[BodyPart.BELLY.ordinal()] = 7.5f;
		cow.effects[BodyPart.BELLY.ordinal()] = HitProfile.LIMP | HitProfile.SLOW;
		a.put("minecraft:cow", cow);
		a.put("deagle", new HitSettings.Rate(150, HitSettings.BURST));
		b.read(a.write());
		check(h, b.saved("minecraft:cow") != null && b.saved("minecraft:cow").same(cow), "a saved body came back different: " + b.write());
		check(h, b.rate(Guns.byId("deagle")).rpm == 150 && b.rate(Guns.byId("deagle")).mode == HitSettings.BURST, "a saved rate came back different");
		b.merge(HitSettings.one("#zombie", cow));
		check(h, b.of(HitProfile.Kind.ZOMBIE).same(cow) && b.saved("minecraft:cow") != null, "one body's change lost the others");
		b.put("#zombie", (HitProfile) null);
		check(h, b.of(HitProfile.Kind.ZOMBIE).same(HitProfile.fresh(HitProfile.Kind.ZOMBIE)), "Reset did not put the zombie back");
		b.read("{ broken");
		check(h, b.saved("minecraft:cow") == null, "a broken file kept half of itself");
		// A player who is neither the owner nor an operator changes nothing.
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		WoundNet.edit(p, new WoundNet.Edit(HitSettings.one("minecraft:bat", cow), ""));
		check(h, HitSettings.SERVER.saved("minecraft:bat") == null, "anyone may change the settings");
		h.succeed();
	}
}
