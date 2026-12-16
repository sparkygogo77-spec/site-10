package com.sparky.lanternring.test;

import com.sparky.lanternring.item.BandageItem;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.BodyTable;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.WoundRules;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** WOUNDSALL: every creature takes bullets its own way: its parts, its table, its hide, its gait, its friends; players too. */
public class WoundsAllServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-26008 - 208 * made++, 180, -18008);
		for (int x = (o.getX() - r - 32) >> 4; x <= (o.getX() + r + 32) >> 4; x++)
			for (int z = (o.getZ() - r - 48) >> 4; z <= (o.getZ() + r + 64) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return Vec3.atBottomCenterOf(o.above());
	}

	private static void ready(GameTestHelper h, Vec3 o, Runnable test) {
		int[] t = {0};
		h.onEachTick(() -> {
			if (t[0] < 0) return;
			boolean up = true;
			for (int x = -16; x <= 16; x += 16) for (int z = -32; z <= 48; z += 16) up &= h.getLevel().isPositionEntityTicking(BlockPos.containing(o.add(x, 0, z)));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				// The world outlives a run: what a failed one left standing would catch the rounds.
				for (Entity e : h.getLevel().getEntities((Entity) null, new net.minecraft.world.phys.AABB(o, o).inflate(60))) if (!(e instanceof ServerPlayer)) e.discard();
				for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(o.add(-14, 0, -14)), BlockPos.containing(o.add(14, 5, 14)))) if (!h.getLevel().getBlockState(b).isAir()) h.getLevel().removeBlock(b, false);
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		return p;
	}

	/** A player the mobs may take for an enemy: the test's own one always counts as creative. */
	private static ServerPlayer foe(GameTestHelper h, Vec3 at) {
		ServerPlayer p = net.fabricmc.fabric.api.entity.FakePlayer.get(h.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Foe" + made));
		p.setGameMode(GameType.SURVIVAL);
		p.snapTo(at.x, at.y, at.z, 0, 0);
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

	/** One round of a gun straight into a part where it can be met. */
	private static void shoot(ServerPlayer p, Entity e, BodyPart part, String gun, ServerLevel level) {
		BodyMap.Aim a = BodyMap.parts(e).get(part);
		if (a == null) throw new IllegalStateException(e.getType() + " has no " + part);
		Ballistics.fire(level, p, Guns.byId(gun), false, 1, a.at().subtract(a.in().scale(1.6)), a.in());
	}

	/** Every living thing in the game and the mod: measured, written down, and a round into each of its parts leaves its mark on that part. */
	@GameTest(maxTicks = 900)
	public void woundsAllEveryPartOfEveryCreature(GameTestHelper h) {
		Vec3 o = floor(h, 2).add(0, 24, 0);
		List<EntityType<?>> types = new ArrayList<>();
		BuiltInRegistries.ENTITY_TYPE.forEach(types::add);
		int[] at = {-1}, count = {0, 0};
		List<String> wrong = new ArrayList<>();
		ready(h, o, () -> at[0] = 0);
		h.onEachTick(() -> {
			if (at[0] < 0) return;
			if (at[0] >= types.size()) {
				at[0] = -1;
				System.out.println("[wound] all: " + count[0] + " creatures, " + count[1] + " parts shot");
				check(h, wrong.isEmpty(), wrong.size() + " wrong: " + wrong.subList(0, Math.min(12, wrong.size())));
				check(h, count[0] > 75 && count[1] > 600, "only " + count[0] + " creatures and " + count[1] + " parts");
				h.succeed();
				return;
			}
			EntityType<?> t = types.get(at[0]++);
			String id = HitSettings.key(t);
			if (t == EntityTypes.PLAYER) return;
			Entity first = t.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
			if (!(first instanceof LivingEntity) && !id.equals("lanternring:hope_carriage")) return;
			count[0]++;
			if (!Creatures.known(id)) wrong.add(id + " is not written down");
			if (!id.equals("lanternring:rotwalker") && BodyTable.of(id, false) == null) wrong.add(id + " is not measured");
			first.snapTo(o.x, o.y, o.z, 0, 0);
			Map<BodyPart, BodyMap.Aim> parts = BodyMap.parts(first);
			if (parts.size() < (t == EntityTypes.SHULKER ? 1 : 2)) wrong.add(id + " has only " + parts.keySet());
			first.discard();
			for (BodyPart part : parts.keySet()) {
				Entity e = put(h, t, o, false);
				e.setNoGravity(true);
				BodyMap.Aim a = BodyMap.parts(e).get(part);
				if (a == null) {
					e.discard();
					continue;
				}
				// MODPOLISH: Cthulhu floated at the test's height reaches past the top of the world (320), where no round flies;
				// on the sea floor it stands well under it.
				if (a.at().y > h.getLevel().getMaxY() - 1) {
					e.discard();
					continue;
				}
				Vec3 from = a.at().subtract(a.in().scale(1.6));
				List<BodyMap.Hit> hit = BodyMap.trace(e, from, a.at().add(a.in().scale(0.1)));
				Ballistics.fire(h.getLevel(), null, Guns.byId("awm"), false, 1, from, a.in());
				count[1]++;
				if (hit.isEmpty() || hit.get(0).part() != part) wrong.add(id + " " + part + " aimed at meets " + (hit.isEmpty() ? "nothing" : hit.get(0).part()));
				else if (Wounds.of(e).holes.isEmpty() && Wounds.of(e).head == 0 && !e.isRemoved()) wrong.add(id + " " + part + " took no mark");
				e.discard();
			}
		});
	}

	/** Creatures still to come from the Builder already have their rules, by the words in their names. */
	@GameTest(maxTicks = 20)
	public void woundsAllKnowsTheOnesToCome(GameTestHelper h) {
		for (String s : List.of("t_rex", "trex", "theropod", "crocodile", "lizardman", "wasp", "megalodon", "kraken", "godzilla", "bigfoot", "dire_wolf")) check(h, Creatures.known("lanternring:" + s), s + " has no rules");
		check(h, Creatures.of("lanternring:wasp").plan().flies() && Creatures.of("lanternring:godzilla").hide() > 5 && Creatures.of("lanternring:megalodon").plan() == Creatures.Plan.FISH, "they have the wrong ones");
		h.succeed();
	}

	/** A pistol round stops in a mammoth's hide and it turns on him; a sniper round goes in; its belly is softer. */
	@GameTest(maxTicks = 300)
	public void woundsAllThickHideStopsSmallRounds(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, () -> {
			ServerPlayer p = foe(h, o.add(0, 0, 11));
			Mob m = put(h, com.sparky.lanternring.mob.ModMobs.MAMMOTH, o, true);
			float full = m.getHealth();
			shoot(p, m, BodyPart.SIDE_LEFT, Guns.M1911, h.getLevel());
			Wounds w = Wounds.of(m);
			check(h, w.holes.size() == 1 && w.holes.get(0).look() == Wounds.GRAZE && w.dentL == 0 && w.bleed == 0, "the pistol went in: " + w.holes);
			check(h, full - m.getHealth() < 1.5f, "the pistol took " + (full - m.getHealth()));
			check(h, m.getTarget() == p, "it did not turn on him: " + m.getTarget());
			check(h, m.getDeltaMovement().horizontalDistance() < 0.1, "a pistol pushed a mammoth");
			float was = m.getHealth();
			shoot(p, m, BodyPart.SIDE_RIGHT, "awm", h.getLevel());
			check(h, Wounds.of(m).dentR > 0 && Wounds.of(m).bleed > 0 && was - m.getHealth() > 20, "the sniper rifle did not go in: " + (was - m.getHealth()));
			m.discard();
			h.succeed();
		});
	}

	/** One leg of four: it limps; shot again it is held up and the beast goes on three; two gone and it lies down. */
	@GameTest(maxTicks = 300)
	public void woundsAllThreeLegs(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 6));
			Mob c = put(h, EntityTypes.HORSE, o, false);
			double whole = c.getAttributeValue(Attributes.MOVEMENT_SPEED);
			c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			c.setHealth(200);
			shoot(p, c, BodyPart.UPPER_ARM_LEFT, Guns.M1911, h.getLevel());
			check(h, Wounds.of(c).foreL == 1 && !Wounds.of(c).drags(), "its front leg does not limp");
			shoot(p, c, BodyPart.UPPER_ARM_LEFT, Guns.M1911, h.getLevel());
			check(h, Wounds.of(c).lame() == 1 && !Wounds.of(c).drags(), "it does not go on three legs");
			double three = c.getAttributeValue(Attributes.MOVEMENT_SPEED) / whole;
			check(h, three > 0.45 && three < 0.75, "on three legs it goes " + three);
			for (int i = 0; i < 2; i++) {
				shoot(p, c, BodyPart.UPPER_LEG_RIGHT, Guns.M1911, h.getLevel());
			}
			check(h, Wounds.of(c).drags() && c.getAttributeValue(Attributes.MOVEMENT_SPEED) / whole < 0.25, "with two gone it does not lie down");
			c.discard();
			h.succeed();
		});
	}

	/** A shot wing grounds what flies, and it stays down. */
	@GameTest(maxTicks = 400)
	public void woundsAllWingShotGrounds(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		List<Mob> all = new ArrayList<>();
		int[] t = {-1};
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 12));
			int i = 0;
			for (EntityType<? extends Mob> type : List.of(EntityTypes.PARROT, EntityTypes.BAT, EntityTypes.PHANTOM, EntityTypes.BEE)) {
				Mob m = put(h, type, o.add(-9 + 6 * i++, 9, 0), true);
				m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
				m.setHealth(100);
				shoot(p, m, BodyPart.WING_LEFT, "an94", h.getLevel());
				check(h, Wounds.of(m).grounded(), type + " still has its wing: " + Wounds.of(m).wingL);
				all.add(m);
			}
			t[0] = 0;
		});
		h.onEachTick(() -> {
			if (t[0] < 0 || ++t[0] < 70) return;
			for (Mob m : all) if (t[0] < 120) check(h, m.getY() < o.y + 1.6, m.getType() + " flies on at " + (m.getY() - o.y));
			if (t[0] < 120) return;
			all.forEach(Entity::discard);
			h.succeed();
		});
	}

	/** A shot wolf's pack comes for him; a shot cow's herd runs. */
	@GameTest(maxTicks = 400)
	public void woundsAllPackAndHerd(GameTestHelper h) {
		Vec3 o = floor(h, 24);
		Mob[] w = new Mob[3], c = new Mob[3];
		double[] far = new double[3];
		int[] t = {-1};
		ServerPlayer[] p = new ServerPlayer[1];
		ready(h, o, () -> {
			p[0] = foe(h, o.add(0, 0, 4));
			for (int i = 0; i < 3; i++) {
				w[i] = put(h, EntityTypes.WOLF, o.add(-6 - 2 * i, 0, 0), true);
				c[i] = put(h, EntityTypes.COW, o.add(5 + 2 * i, 0, 2), true);
				far[i] = c[i].distanceTo(p[0]);
			}
			shoot(p[0], w[0], BodyPart.TAIL, Guns.M1911, h.getLevel());
			shoot(p[0], c[0], BodyPart.BELLY, Guns.M1911, h.getLevel());
			t[0] = 0;
		});
		h.onEachTick(() -> {
			if (t[0] < 0 || ++t[0] != 30) return;
			check(h, w[1].getTarget() == p[0] && w[2].getTarget() == p[0], "the pack stands by: " + w[1].getTarget() + " " + w[2].getTarget());
			check(h, c[1].distanceTo(p[0]) > far[1] + 1 || c[2].distanceTo(p[0]) > far[2] + 1, "the herd stands by: " + c[1].distanceTo(p[0]) + " of " + far[1]);
			for (int i = 0; i < 3; i++) {
				w[i].discard();
				c[i].discard();
			}
			h.succeed();
		});
	}

	/** A player: a leg slows, an arm sways (and drops nothing), nothing lays him down; a bandage binds it; blood has one switch. */
	@GameTest(maxTicks = 300)
	public void woundsAllPlayerLimpsAndHeals(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 7)), q = player(h, o);
			q.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
			q.setHealth(400);
			q.yBodyRot = 0;
			double whole = q.getAttributeValue(Attributes.MOVEMENT_SPEED);
			ItemStack gun = new ItemStack(Guns.item(Guns.M1911));
			q.setItemInHand(InteractionHand.MAIN_HAND, gun);
			for (BodyPart b : List.of(BodyPart.UPPER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT, BodyPart.UPPER_LEG_LEFT, BodyPart.LOWER_ARM_RIGHT)) {
				Vec3 at = BodyMap.middle(q, b);
				Ballistics.fire(h.getLevel(), p, Guns.byId(Guns.M1911), false, 1, at.add(0, 0, 2), new Vec3(0, 0, -1));
			}
			Wounds w = Wounds.of(q);
			check(h, w.legL == 1 && w.legR == 1 && w.armR == 1, "his limbs: " + w.legL + w.legR + w.armR + " " + w.holes + " game " + com.sparky.lanternring.zombies.ZombieGame.of(p) + " pose " + q.getPose() + " seen " + h.getLevel().getEntities(p, q.getBoundingBox().inflate(3)));
			check(h, !w.drags() && q.isAlive() && !q.getMainHandItem().isEmpty(), "he lies down or lets go");
			double k = q.getAttributeValue(Attributes.MOVEMENT_SPEED) / whole;
			check(h, k > 0.35 && k < 0.6, "he goes at " + k);
			check(h, w.bleed > 0 && w.dripsUntil > 0 && w.holes.stream().allMatch(x -> x.look() == Wounds.BLOOD), "he does not bleed");
			ItemStack b = new ItemStack(BandageItem.BANDAGE, 3);
			// The test's player is always taken for a creative one: his bandages are not used up.
			for (int i = 0; i < 3; i++) b = b.getItem().finishUsingItem(b, h.getLevel(), q);
			w = Wounds.of(q);
			check(h, w.legL + w.legR + w.armR == 0 && w.bleed == 0, "three bandages left " + w.legL + w.legR + w.armR + " and " + b.getCount());
			check(h, Math.abs(q.getAttributeValue(Attributes.MOVEMENT_SPEED) / whole - 1) < 0.01, "healed, he still limps");
			h.succeed();
		});
	}

	/** J's numbers: a change for all animals reaches each one, its own change stays its own, and everything comes back from the file. */
	@GameTest(maxTicks = 40)
	public void woundsAllTablesLayer(GameTestHelper h) {
		HitSettings s = new HitSettings();
		Mob wolf = EntityTypes.WOLF.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED), bear = EntityTypes.POLAR_BEAR.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		HitProfile w0 = s.of(wolf);
		check(h, w0.mood(HitProfile.PACK) && w0.mood(HitProfile.YELP) && w0.bleeds && w0.hide == 0 && s.of(bear).hide > 0.5f, "a wolf is no wolf");
		HitProfile animals = HitProfile.fresh(HitProfile.Kind.ANIMAL);
		animals.hearts[BodyPart.BELLY.ordinal()] = 9;
		animals.bleeds = false;
		s.put("#animal", animals);
		check(h, s.of(wolf).hearts(BodyPart.BELLY) == 9 && !s.of(wolf).bleeds && s.of(wolf).mood(HitProfile.PACK) && s.of(bear).hide > 0.5f, "the kind's change did not reach the wolf, or took its own with it");
		HitProfile own = s.of(wolf).copy();
		own.moods = HitProfile.FLEE;
		own.hide = 2.5f;
		own.flinch = 0.3f;
		s.put("minecraft:wolf", own);
		s.blood = false;
		HitSettings back = new HitSettings();
		back.read(s.write());
		check(h, back.of(wolf).same(own) && !back.blood && back.of(bear).hearts(BodyPart.BELLY) == 9, "it did not come back from the file");
		back.merge(HitSettings.one("#zombie", HitProfile.fresh(HitProfile.Kind.ZOMBIE)));
		check(h, !back.blood, "one body's change turned the blood on again");
		s.put("minecraft:wolf", (HitProfile) null);
		check(h, s.saved("minecraft:wolf") == null && s.of(wolf).mood(HitProfile.PACK), "Reset did not give the wolf back");
		h.succeed();
	}

	/** Zombies and their like never bleed; with blood off nobody does; holes stay within their cap on anyone; wounds heal by steps. */
	@GameTest(maxTicks = 300)
	public void woundsAllBloodSwitchAndCaps(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		for (String id : List.of("zombie", "husk", "drowned", "zombified_piglin", "zoglin", "zombie_horse", "skeleton", "iron_golem", "phantom")) check(h, !Creatures.of("minecraft:" + id).bleeds(), id + " bleeds");
		check(h, !Creatures.of("lanternring:rotwalker").bleeds() && Creatures.of("lanternring:corps_villager").bleeds(), "the mod's own are wrong");
		ready(h, o, () -> {
			Mob c = put(h, EntityTypes.COW, o, false);
			c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			c.setHealth(1000);
			HitSettings.SERVER.blood = false;
			shoot(null, c, BodyPart.BELLY, Guns.M1911, h.getLevel());
			HitSettings.SERVER.blood = true;
			check(h, Wounds.of(c).bleed == 0 && Wounds.of(c).holes.get(0).look() != Wounds.BLOOD, "with blood off it bleeds");
			long t = System.nanoTime();
			for (int i = 0; i < 60; i++) {
				shoot(null, c, BodyPart.SIDE_LEFT, Guns.M1911, h.getLevel());
			}
			System.out.println("[wound] 60 rounds into one cow: " + (System.nanoTime() - t) / 1000000 + " ms");
			check(h, Wounds.of(c).holes.size() == Wounds.MAX_HOLES && Wounds.of(c).dentL == 2, "it has " + Wounds.of(c).holes.size() + " holes");
			for (int i = 0; i < 12; i++) WoundRules.bind(c);
			check(h, Wounds.of(c).none(), "twelve bandages do not make it whole");
			c.discard();
			h.succeed();
		});
	}

	/** The carriage takes rounds in its wood and its wheels. */
	@GameTest(maxTicks = 300)
	public void woundsAllCarriage(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ready(h, o, () -> {
			Entity c = put(h, com.sparky.lanternring.carriage.Carriages.CARRIAGE, o, false);
			Map<BodyPart, BodyMap.Aim> parts = BodyMap.parts(c);
			BodyPart wheel = parts.keySet().stream().filter(b -> b.leg() || b.arm()).findFirst().orElse(null);
			check(h, wheel != null && parts.size() >= 4, "its parts are " + parts.keySet());
			shoot(null, c, wheel, Guns.M1911, h.getLevel());
			Wounds w = Wounds.of(c);
			check(h, w.holes.size() == 1 && w.foreL + w.foreR + w.legL + w.legR == 1, "the wheel took nothing: " + wheel + " " + BodyMap.parts(c).get(wheel) + " from " + parts.get(wheel) + " at " + c.position() + " gone " + c.isRemoved() + " seen " + h.getLevel().getEntities((Entity) null, c.getBoundingBox()).size() + " " + w.holes + w.foreL + w.foreR + w.legL + w.legR);
			c.discard();
			h.succeed();
		});
	}
}
