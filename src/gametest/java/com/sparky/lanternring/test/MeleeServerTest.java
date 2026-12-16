package com.sparky.lanternring.test;

import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.Skinning;
import com.sparky.lanternring.body.SwordCatch;
import com.sparky.lanternring.melee.Melee;
import com.sparky.lanternring.melee.MeleeSettings;
import com.sparky.lanternring.melee.MeleeState;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🗡 SWORDARMS: every landed sword swing is told to everyone as BODIES' pattern, in order; a guard raised in time parries a
 * mob's blow (no damage, the mob reels and cannot strike) and a player's (the attacker reels); a late guard only takes some
 * off; the quick knife works only with a gun, does far more from behind, cools down and never moves the aim; skinning kneels
 * you and getting hit stands you up; the numbers are clamped, kept, and swing reach follows them.
 */
public class MeleeServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
		BlockPos o = new BlockPos(-46008 - 208 * made++, 180, -24008);
		for (int x = (o.getX() - r - 32) >> 4; x <= (o.getX() + r + 32) >> 4; x++)
			for (int z = (o.getZ() - r - 32) >> 4; z <= (o.getZ() + r + 32) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return Vec3.atBottomCenterOf(o.above());
	}

	/** Things to do later in one test, run from its one tick hook (a delay asked for inside a tick crashes the test server). */
	private static final class Clock {
		int now;
		final java.util.List<Object[]> due = new java.util.ArrayList<>();
	}

	private static final java.util.Map<GameTestHelper, Clock> CLOCKS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private static void later(GameTestHelper h, int ticks, Runnable r) {
		Clock c = CLOCKS.get(h);
		c.due.add(new Object[] {c.now + ticks, r});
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
			if (t[0] < 0) return;
			if (h.getLevel().isPositionEntityTicking(BlockPos.containing(o)) && ++t[0] > 3) {
				t[0] = -1;
				for (Entity e : h.getLevel().getEntities((Entity) null, new net.minecraft.world.phys.AABB(o, o).inflate(20))) if (!(e instanceof ServerPlayer)) e.discard();
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, float yaw) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = false;
		// A new player takes no harm until its client says it has loaded; a mock one never says so.
		p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		p.snapTo(at.x, at.y, at.z, yaw, 0);
		p.setYHeadRot(yaw);
		return p;
	}

	private static <T extends Entity> T put(GameTestHelper h, EntityType<T> type, Vec3 at, float yaw) {
		T e = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, yaw, 0);
		if (e instanceof LivingEntity l) {
			l.yBodyRot = l.yBodyRotO = yaw;
			l.setYHeadRot(yaw);
		}
		if (e instanceof Mob m) {
			m.setNoAi(true);
			m.setPersistenceRequired();
		}
		h.getLevel().addFreshEntity(e);
		return e;
	}

	/** Three landed swings: right to left, left to right, overhead, each told as it lands, the next one named after it. */
	@GameTest(maxTicks = 200)
	public void meleeSwingPatternsAreTold(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, -1.6), 0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob z = put(h, EntityTypes.ZOMBIE, o, 180);
			for (int i = 0; i < 3; i++) {
				SwordCatch.landed(p, z, 1);
				Melee.landed(p, z);
				MeleeState s = MeleeState.of(p);
				check(h, s.move() == MeleeState.SWING_RL + i, "swing " + i + " was told as move " + s.move());
				check(h, s.next() == (i + 1) % 3, "after swing " + i + " the next is " + s.next());
				check(h, s.moveAt() == h.getLevel().getGameTime() && s.moveTicks() == Melee.swingTicks(), "its timing " + s);
				check(h, s.pattern(s.moveAt() + 1) == i, "a client mid-swing would draw pattern " + s.pattern(s.moveAt() + 1));
			}
			check(h, p.getAttached(MeleeState.TYPE) != null, "nothing is attached to sync");
			h.succeed();
		});
	}

	/** A zombie's blow into a guard raised just before: nothing lands, it reels, and its next blow does not land either. */
	@GameTest(maxTicks = 200)
	public void meleeGuardParriesAMob(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, -1.2), 0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob z = put(h, EntityTypes.ZOMBIE, o, 180);
			Melee.guard(p, true);
			check(h, MeleeState.of(p).hold() == MeleeState.GUARD, "the guard did not go up");
			later(h, 2, () -> {
				float before = p.getHealth();
				z.doHurtTarget(h.getLevel(), p);
				check(h, p.getHealth() == before, "a parried blow still did " + (before - p.getHealth()));
				check(h, MeleeState.of(p).move() == MeleeState.PARRY, "no parry move: " + MeleeState.of(p));
				check(h, Melee.reeling(z), "the zombie does not reel");
				check(h, z.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "the zombie is not slowed");
				Melee.guard(p, false);
				later(h, 3, () -> {
					float b2 = p.getHealth();
					z.doHurtTarget(h.getLevel(), p);
					check(h, p.getHealth() == b2, "a reeling zombie's blow landed (" + (b2 - p.getHealth()) + ")");
					h.succeed();
				});
			});
		});
	}

	/** A guard raised long before the blow takes some of it off, but not all; no guard takes none. */
	@GameTest(maxTicks = 200)
	public void meleeLateGuardTakesSomeOff(GameTestHelper h) {
		Vec3 o = floor(h, 8);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, -1.2), 0), q = player(h, o.add(4, 0, -1.2), 0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			q.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob z = put(h, EntityTypes.ZOMBIE, o, 180), y = put(h, EntityTypes.ZOMBIE, o.add(4, 0, 0), 180);
			Melee.guard(p, true);
			later(h, (int) MeleeSettings.SERVER.get(MeleeSettings.GUARD_WINDOW) + 6, () -> {
				float a = p.getHealth(), b = q.getHealth();
				z.doHurtTarget(h.getLevel(), p);
				y.doHurtTarget(h.getLevel(), q);
				float guarded = a - p.getHealth(), open = b - q.getHealth();
				check(h, open > 0.5f, "the open player took " + open);
				check(h, guarded > 0.01f && guarded < open * 0.75f, "the late guard took " + guarded + " against " + open + " open");
				check(h, MeleeState.of(p).move() == MeleeState.BLOCKED && !Melee.reeling(z), "a late guard parried: " + MeleeState.of(p));
				h.succeed();
			});
		});
	}

	/** One player's sword into another's fresh guard: nothing lands and the attacker reels (and everyone is told). */
	@GameTest(maxTicks = 200)
	public void meleeParryStaggersAPlayer(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ready(h, o, () -> {
			ServerPlayer a = player(h, o.add(0, 0, -1.4), 0), b = player(h, o.add(0, 0, 0.2), 180);
			a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			b.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Melee.guard(b, true);
			later(h, 1, () -> {
				float before = b.getHealth();
				b.hurtServer(h.getLevel(), a.damageSources().playerAttack(a), 6);
				check(h, b.getHealth() == before, "the parried player took " + (before - b.getHealth()));
				check(h, Melee.reeling(a), "the attacker does not reel");
				check(h, MeleeState.of(a).move() == MeleeState.STAGGER, "the attacker's reel is not told: " + MeleeState.of(a));
				check(h, !Melee.guarding(a), "a reeling player keeps a guard");
				Melee.guard(a, true);
				check(h, !Melee.guarding(a), "a reeling player raised a guard");
				h.succeed();
			});
		});
	}

	/** The quick knife: nothing without a gun; with one, far more from behind; it cools down; the aim never moves. */
	@GameTest(maxTicks = 200)
	public void meleeQuickKnife(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ready(h, o, () -> {
			// Two golems facing +z: one stabbed from in front (from +z), one from behind (from -z).
			Mob front = put(h, EntityTypes.IRON_GOLEM, o, 0), back = put(h, EntityTypes.IRON_GOLEM, o.add(6, 0, 0), 0);
			ServerPlayer f = player(h, o.add(0, 0, 1.9), 180), r = player(h, o.add(6, 0, -1.9), 0);
			check(h, !Melee.knife(f), "the knife came out with no gun in hand");
			f.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(Guns.M1911));
			r.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(Guns.M1911));
			float yaw = f.getYRot(), pitch = f.getXRot();
			float fh = front.getHealth(), bh = back.getHealth();
			check(h, Melee.knife(f), "the stab from in front missed");
			check(h, Melee.knife(r), "the stab from behind missed");
			float fromFront = fh - front.getHealth(), fromBehind = bh - back.getHealth();
			check(h, fromFront > 0.5f, "a stab from in front did " + fromFront);
			check(h, fromBehind > fromFront * 1.8f, "from behind " + fromBehind + ", from in front " + fromFront);
			check(h, MeleeState.of(r).move() == MeleeState.KNIFE_BACK && MeleeState.of(f).move() == MeleeState.KNIFE, "the stabs were told as " + MeleeState.of(f).move() + ", " + MeleeState.of(r).move());
			check(h, f.getYRot() == yaw && f.getXRot() == pitch, "the stab moved the aim");
			check(h, !Melee.knife(f), "a second stab came before the cooldown");
			later(h, (int) MeleeSettings.SERVER.get(MeleeSettings.KNIFE_COOLDOWN) + 2, () -> {
				check(h, Melee.knife(f), "no stab after the cooldown");
				h.succeed();
			});
		});
	}

	/** Skinning: kneeling for as long as it lasts, everyone told; a hit stands you up again. */
	@GameTest(maxTicks = 300)
	public void meleeSkinningKneels(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 1.6), 180);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			Mob cow = put(h, EntityTypes.COW, o, 0);
			cow.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 1000);
			later(h, 25, () -> {
				check(h, Corpses.is(cow), "the cow's body went");
				check(h, Skinning.start(p, cow), "skinning would not start");
				later(h, 3, () -> {
					check(h, MeleeState.of(p).hold() == MeleeState.KNEEL, "not kneeling while skinning: " + MeleeState.of(p));
					Melee.guard(p, true);
					check(h, !Melee.guarding(p), "a guard went up while skinning");
					p.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 1);
					later(h, 3, () -> {
						check(h, !Skinning.busy(p), "a hit did not stop the skinning");
						check(h, MeleeState.of(p).hold() == MeleeState.FREE, "still kneeling after the hit: " + MeleeState.of(p));
						h.succeed();
					});
				});
			});
		});
	}

	/** The numbers: clamped to their range, and the sword's reach follows the reach set (only with a sword in hand). */
	@GameTest(maxTicks = 200)
	public void meleeSettingsAreKeptAndUsed(GameTestHelper h) {
		Vec3 o = floor(h, 6);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o, 0);
			double base = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
			var server = h.getLevel().getServer();
			// Set and put back in the one tick, so the other tests never see it.
			check(h, MeleeSettings.change(server, "knife_damage", 999), "knife_damage is not a setting");
			double clamped = MeleeSettings.SERVER.get(MeleeSettings.KNIFE_DAMAGE);
			MeleeSettings.change(server, "knife_damage", MeleeSettings.START[MeleeSettings.KNIFE_DAMAGE]);
			check(h, clamped == MeleeSettings.MOST[MeleeSettings.KNIFE_DAMAGE], "999 knife damage was kept as " + clamped);
			check(h, !MeleeSettings.change(server, "no_such_thing", 1), "an unknown setting was taken");
			check(h, MeleeSettings.SERVER.json().contains("\"guard_window\""), "the kept file has no guard_window");
			MeleeSettings.change(server, "reach", 5);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			later(h, 2, () -> {
				double with = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				MeleeSettings.change(server, "reach", MeleeSettings.START[MeleeSettings.REACH]);
				later(h, 2, () -> {
					double without = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
					check(h, Math.abs(with - without - 2) < 1e-6, "reach 5 with a sword is " + with + ", without " + without + " (2 more, from the start 3)");
					h.succeed();
				});
			});
		});
	}
}
