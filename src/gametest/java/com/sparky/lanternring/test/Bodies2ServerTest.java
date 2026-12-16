package com.sparky.lanternring.test;

import com.sparky.lanternring.body.Balance;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.SwayState;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 🤸 BODIES2: every mob takes every round on its balance. Each shot rocks it more than the one before; where it goes in
 * decides which way it goes (high tips it away, the legs sweep it toward you, the side turns it over sideways); heavy ones
 * hardly rock while light ones go over; one pushed far enough goes down and gets back up; a killing pistol round slides the
 * body along the ground; two players shooting one zombie share its state and both are sent it; the Physics numbers are
 * kept and sent as text; and every living kind in the game and the mod has a balance.
 */
public class Bodies2ServerTest {
	private static int made;
	/** Test targets: one taken away by anything else before its round is reported with who took it. */
	private static final java.util.Set<Entity> TARGETS = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

	static {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((e, level) -> {
			boolean mine = TARGETS.remove(e);
			if (e.getRemovalReason() != Entity.RemovalReason.DISCARDED || !(e instanceof LivingEntity)) return;
			StringBuilder s = new StringBuilder();
			boolean byMod = false;
			for (StackTraceElement f : Thread.currentThread().getStackTrace()) if (f.getClassName().startsWith("com.sparky")) {
				byMod |= !f.getClassName().contains(".test.");
				s.append(" ").append(f.getClassName().replace("com.sparky.lanternring.", "")).append(":").append(f.getLineNumber());
			}
			if (mine) System.out.println("[BODIES2] discarded " + e.getType() + " at " + e.blockPosition() + (mine ? " (a BODIES2 target)" : "") + " by:" + s);
		});
	}

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-46008 - 240 * made++, 180, -32008);
		for (int x = (o.getX() - r - 16) >> 4; x <= (o.getX() + r + 16) >> 4; x++)
			for (int z = (o.getZ() - r - 16) >> 4; z <= (o.getZ() + r + 16) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return Vec3.atBottomCenterOf(o.above());
	}

	/** Every tick: each step's own clock, so one test's waits never cross another's. */
	private static final class Clock {
		int now;
		final List<Object[]> due = new ArrayList<>();
		final List<Runnable> each = new ArrayList<>();
	}

	private static final java.util.Map<GameTestHelper, Clock> CLOCKS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private static void later(GameTestHelper h, int ticks, Runnable r) {
		Clock c = CLOCKS.get(h);
		c.due.add(new Object[] {c.now + ticks, r});
	}

	private static void each(GameTestHelper h, Runnable r) {
		CLOCKS.get(h).each.add(r);
	}

	private static void ready(GameTestHelper h, Vec3 o, int r, Runnable test) {
		int[] t = {0};
		Clock c = new Clock();
		CLOCKS.put(h, c);
		h.onEachTick(() -> {
			c.now++;
			for (Object[] d : new ArrayList<>(c.due)) if ((int) d[0] <= c.now) {
				c.due.remove(d);
				((Runnable) d[1]).run();
			}
			for (Runnable x : new ArrayList<>(c.each)) x.run();
			if (t[0] < 0) return;
			boolean up = true;
			for (int x = -r; x <= r; x += 16) for (int z = -r; z <= r; z += 16) up &= h.getLevel().isPositionEntityTicking(BlockPos.containing(o.add(x, 0, z)));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				for (Entity e : h.getLevel().getEntities((Entity) null, new AABB(o, o).inflate(r + 8))) if (!(e instanceof ServerPlayer)) e.discard();
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, float yaw) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = true;
		p.snapTo(at.x, at.y, at.z, yaw, 0);
		return p;
	}

	private static <T extends Entity> T put(GameTestHelper h, EntityType<T> type, Vec3 at, boolean ai, boolean tough) {
		T e = type.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		e.snapTo(at.x, at.y, at.z, 0, 0);
		if (e instanceof LivingEntity l) {
			l.yBodyRot = l.yBodyRotO = 0;
			l.setYHeadRot(0);
		}
		if (e instanceof Mob m) {
			m.setNoAi(!ai);
			m.setPersistenceRequired();
			m.setSilent(true);
		}
		// Takes rounds and wounds but no harm: its balance alone is tested.
		if (tough) e.setPermanentlyInvulnerable(true);
		// A new villager has a 1 in 15 chance of being turned into a corps villager (a new entity) as it loads: not these.
		e.addTag("lanternring.corps_rolled");
		h.getLevel().addFreshEntity(e);
		TARGETS.add(e);
		return e;
	}

	/** A round into the middle of a part along {@code dir}, from a little way off. */
	private static void shoot(ServerPlayer p, LivingEntity e, BodyPart part, Vec3 dir, String gun) {
		Vec3 to = BodyMap.middle(e, part);
		int was = com.sparky.lanternring.wound.Wounds.of(e).holes.size();
		Ballistics.fire((ServerLevel) e.level(), p, Guns.byId(gun), false, 1, to.subtract(dir.scale(1.6)), dir);
		if (com.sparky.lanternring.wound.Wounds.of(e).holes.size() == was && SwayState.of(e) == null)
			System.out.println("[BODIES2] a round missed " + e.getType() + " at " + e.position() + " aimed at " + part + " " + to + " alive " + e.isAlive() + " removed " + e.getRemovalReason() + " last hurt " + (e.getLastDamageSource() == null ? "none" : e.getLastDamageSource().type().msgId() + " by " + e.getLastDamageSource().getEntity()) + " health " + e.getHealth()
					+ " loaded " + e.level().isLoaded(net.minecraft.core.BlockPos.containing(to)) + " parts " + BodyMap.parts(e).keySet());
	}

	private static float angle(LivingEntity e) {
		SwayState s = SwayState.of(e);
		return s == null ? 0 : s.angle();
	}

	/** Keeps the most it leaned, and which way, every tick from now on. */
	private static float[] watch(GameTestHelper h, LivingEntity e) {
		float[] most = {0, 0, 0, 0};
		each(h, () -> {
			SwayState s = SwayState.of(e);
			if (s == null) return;
			if (s.angle() > most[0]) {
				most[0] = s.angle();
				most[1] = s.x();
				most[2] = s.z();
			}
			most[3] = Math.max(most[3], s.phase());
		});
		return most;
	}

	private static BodyPart some(LivingEntity e, BodyPart... ones) {
		var has = BodyMap.parts(e).keySet();
		for (BodyPart b : ones) if (has.contains(b)) return b;
		return has.stream().filter(b -> !b.head() && !b.leg()).findFirst().orElse(has.iterator().next());
	}

	/** Each pistol round rocks a zombie more than the one before. */
	@GameTest(maxTicks = 300)
	public void bodies2EachShotHarder(GameTestHelper h) {
		Vec3 o = floor(h, 10);
		ready(h, o, 10, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 7), 180);
			Mob z = put(h, EntityTypes.ZOMBIE, o, false, true);
			float[][] peaks = new float[3][];
			for (int i = 0; i < 3; i++) {
				int k = i;
				later(h, 1 + 40 * i, () -> {
					peaks[k] = new float[] {0};
					shoot(p, z, BodyPart.CHEST, new Vec3(0, 0, -1), Guns.M1911);
					int[] left = {30};
					each(h, () -> {
						if (left[0]-- > 0) peaks[k][0] = Math.max(peaks[k][0], angle(z));
					});
				});
			}
			later(h, 125, () -> {
				float a = peaks[0][0], b = peaks[1][0], c = peaks[2][0];
				check(h, a > 0.02f, "the first round did not rock it: " + a);
				check(h, b > a * 1.1f && c > b, "each round should rock it more: " + a + ", " + b + ", " + c);
				h.succeed();
			});
		});
	}

	/** High in the front tips it back, in the legs sweeps it toward the shooter, from behind forward, from the side sideways; the head most. */
	@GameTest(maxTicks = 200)
	public void bodies2WhereTheRoundGoesIn(GameTestHelper h) {
		Vec3 o = floor(h, 14);
		ready(h, o, 14, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 10), 180);
			Vec3 back = new Vec3(0, 0, -1);
			Mob front = put(h, EntityTypes.VILLAGER, o.add(-8, 0, 0), false, true), legs = put(h, EntityTypes.VILLAGER, o.add(-4, 0, 0), false, true);
			Mob behind = put(h, EntityTypes.VILLAGER, o.add(0, 0, 0), false, true), head = put(h, EntityTypes.VILLAGER, o.add(4, 0, 0), false, true);
			Mob side = put(h, EntityTypes.VILLAGER, o.add(0, 0, 7), false, true);
			float[] f = watch(h, front), l = watch(h, legs), b = watch(h, behind), hd = watch(h, head), s = watch(h, side);
			later(h, 2, () -> {
				BodyPart leg = BodyMap.parts(legs).keySet().stream().filter(BodyPart::leg).findFirst().orElse(BodyPart.UPPER_LEG_LEFT);
				shoot(p, front, BodyPart.CHEST, back, "deagle");
				shoot(p, legs, leg, back, "deagle");
				shoot(p, behind, BodyPart.CHEST, new Vec3(0, 0, 1), "deagle");
				shoot(p, head, some(head, BodyPart.FOREHEAD, BodyPart.HEAD_LEFT), back, "deagle");
				shoot(p, side, BodyPart.CHEST, new Vec3(1, 0, 0), "deagle");
			});
			later(h, 40, () -> {
				String all = "front " + java.util.Arrays.toString(f) + " legs " + java.util.Arrays.toString(l) + " back " + java.util.Arrays.toString(b) + " head " + java.util.Arrays.toString(hd) + " side " + java.util.Arrays.toString(s);
				System.out.println("[BODIES2] " + all);
				check(h, f[2] < -0.05f, "shot in the chest from the front it did not tip back: " + all);
				check(h, l[2] > 0.03f, "shot in the legs it did not come toward the shooter: " + l[2]);
				check(h, b[2] > 0.05f, "shot in the back it did not tip forward: " + b[2]);
				check(h, s[1] > 0.05f && Math.abs(s[1]) > Math.abs(s[2]), "shot from the side it did not go sideways: " + s[1] + ", " + s[2]);
				check(h, hd[0] > f[0], "a head shot rocked it less than the chest: " + hd[0] + " vs " + f[0]);
				h.succeed();
			});
		});
	}

	/** One Deagle round in the middle: a golem hardly rocks, a man rocks, a chicken goes much further. */
	@GameTest(maxTicks = 200)
	public void bodies2WeightHoldsThemStill(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, 12, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 10), 180);
			Mob golem = put(h, EntityTypes.IRON_GOLEM, o.add(-5, 0, 0), false, true), man = put(h, EntityTypes.VILLAGER, o, false, true), hen = put(h, EntityTypes.CHICKEN, o.add(5, 0, 0), false, true);
			float[] g = watch(h, golem), m = watch(h, man), c = watch(h, hen);
			later(h, 2, () -> {
				for (Mob e : new Mob[] {golem, man, hen}) shoot(p, e, some(e, BodyPart.CHEST, BodyPart.BELLY), new Vec3(0, 0, -1), "deagle");
			});
			later(h, 40, () -> {
				check(h, g[0] < m[0] * 0.6f, "the golem rocked as much as a man: " + g[0] + " vs " + m[0]);
				check(h, c[0] > m[0] || c[3] >= SwayState.FALLS, "the chicken rocked less than a man: " + c[0] + " vs " + m[0]);
				h.succeed();
			});
		});
	}

	/** A sniper round knocks a villager over; it lies a moment, gets up and walks again. */
	@GameTest(maxTicks = 400)
	public void bodies2KnockedOverAndUp(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, 12, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 10), 180);
			Mob v = put(h, EntityTypes.VILLAGER, o, true, true);
			float[] most = watch(h, v);
			int[] upAt = {-1}, t = {0};
			each(h, () -> {
				t[0]++;
				SwayState s = SwayState.of(v);
				if (most[3] >= SwayState.DOWN && upAt[0] < 0 && (s == null || s.phase() == SwayState.STANDS)) upAt[0] = t[0];
			});
			later(h, 2, () -> shoot(p, v, BodyPart.CHEST, new Vec3(0, 0, -1), "awm"));
			later(h, 320, () -> {
				check(h, most[3] >= SwayState.DOWN && most[0] > 1.4f, "a sniper round did not knock it over: phase " + most[3] + " lean " + most[0]);
				check(h, upAt[0] > 0, "it never got up");
				var speed = v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
				check(h, speed.getValue() > speed.getBaseValue() * 0.5, "up again it still cannot walk: " + speed.getValue());
				h.succeed();
			});
		});
	}

	/** Killed by a pistol, a man's body slides along the ground the way the round went, and stays. */
	@GameTest(maxTicks = 200)
	public void bodies2DeathKeepsTheMomentum(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, 12, () -> {
			ServerPlayer p = player(h, o.add(0, 0, 9), 180);
			Mob v = put(h, EntityTypes.VILLAGER, o, false, false), d = put(h, EntityTypes.VILLAGER, o.add(5, 0, 0), false, false);
			StringBuilder track = new StringBuilder();
			later(h, 2, () -> {
				v.setHealth(1);
				d.setHealth(1);
				shoot(p, v, BodyPart.CHEST, new Vec3(0, 0, -1), Guns.M1911);
				shoot(p, d, BodyPart.CHEST, new Vec3(0, 0, -1), "deagle");
				check(h, !v.isAlive() && !d.isAlive(), "the rounds did not kill them");
				each(h, () -> track.append(String.format(java.util.Locale.ROOT, " %.2f/%.2f%s", o.z - d.getZ(), d.getDeltaMovement().z, d.onGround() ? "g" : "")));
			});
			later(h, 60, () -> {
				System.out.println("[BODIES2] deagle body track:" + track);
				double pistol = o.z - v.getZ(), deagle = o.z - d.getZ();
				System.out.println("[BODIES2] slid: pistol " + pistol + " deagle " + deagle);
				check(h, Corpses.is(v) && Corpses.is(d), "a body went");
				check(h, pistol > 0.9, "the pistol's body was not carried along: " + pistol + " blocks");
				check(h, deagle > pistol * 1.6, "a Deagle threw it hardly further than a pistol: " + deagle + " vs " + pistol);
				h.succeed();
			});
		});
	}

	/**
	 * Two players on one zombie: each round adds to the one state the server keeps, the second shooter's round does more for
	 * the first one's, and both players are the ones that state is sent to.
	 */
	@GameTest(maxTicks = 200)
	public void bodies2TwoPlayersOneBody(GameTestHelper h) {
		Vec3 o = floor(h, 12);
		ready(h, o, 12, () -> {
			ServerPlayer a = player(h, o.add(0, 0, 8), 180), b = player(h, o.add(8, 0, 0), 90);
			Mob z = put(h, EntityTypes.ZOMBIE, o, false, true);
			float[] heat = {0, 0};
			later(h, 10, () -> {
				shoot(a, z, BodyPart.CHEST, new Vec3(0, 0, -1), Guns.M1911);
				heat[0] = SwayState.of(z).heat();
				shoot(b, z, BodyPart.CHEST, new Vec3(-1, 0, 0), Guns.M1911);
				heat[1] = SwayState.of(z).heat();
			});
			later(h, 14, () -> {
				check(h, heat[0] > 0.5f && heat[1] > heat[0] + 0.5f, "the two players' rounds did not add up: " + heat[0] + " then " + heat[1]);
				SwayState s = SwayState.of(z);
				check(h, s != null && Math.abs(s.x()) > 0.01f && Math.abs(s.z()) > 0.01f, "it should lean from both rounds: " + s);
				// Both are in reach of what the server sends about it: every round (the flinch, the swing) and its state.
				var to = PlayerLookup.around(h.getLevel(), z.position(), 80);
				check(h, to.contains(a) && to.contains(b), "not both players are sent its rounds: " + to.size() + " of 2");
				h.succeed();
			});
		});
	}

	/** J's Physics numbers go out and come back as text, held to their limits; read afresh they start at 100. */
	@GameTest(maxTicks = 20)
	public void bodies2PhysicsNumbersKept(GameTestHelper h) {
		HitSettings a = new HitSettings(), b = new HitSettings();
		a.merge("{\"physics\":{\"push\":2.5,\"death\":99,\"arms\":0,\"knockdowns\":false}}");
		b.read(a.write());
		HitSettings.Physics p = b.physics;
		check(h, p.push == 2.5 && p.death == 3 && p.arms == 0 && !p.knockdowns && p.balance == 1, "numbers did not come back: " + p.json());
		b.read("{}");
		check(h, b.physics.fresh(), "read afresh they are not 100: " + b.physics.json());
		h.succeed();
	}

	/** Every living kind there is (the game's and the mod's) rocks when a round goes in. */
	@GameTest(maxTicks = 300)
	public void bodies2EveryMobHasBalance(GameTestHelper h) {
		Vec3 o = floor(h, 40);
		ready(h, o, 40, () -> {
			ServerLevel level = h.getLevel();
			List<LivingEntity> all = new ArrayList<>();
			List<String> skipped = new ArrayList<>();
			int i = 0;
			for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
				if (t == EntityTypes.PLAYER || t == EntityTypes.ARMOR_STAND || t == EntityTypes.ENDER_DRAGON || t == EntityTypes.WITHER) continue;
				Entity e;
				try {
					e = t.create(level, EntitySpawnReason.MOB_SUMMONED);
				} catch (RuntimeException ex) {
					skipped.add(t + " " + ex);
					continue;
				}
				if (!(e instanceof Mob m) || !Balance.has(m)) continue;
				Vec3 at = o.add(-36 + (i % 12) * 6, 1, -36 + (i / 12) * 6);
				i++;
				m.snapTo(at.x, at.y, at.z, 0, 0);
				m.setNoAi(true);
				m.setNoGravity(true);
				m.setPermanentlyInvulnerable(true);
				m.setSilent(true);
				m.setPersistenceRequired();
				level.addFreshEntity(m);
				all.add(m);
			}
			later(h, 3, () -> {
				for (LivingEntity e : all) {
					Vec3 in = e.position().add(0, e.getBbHeight() * 0.8, 0);
					Balance.hit(e, new BodyMap.Hit(null, BodyPart.CHEST, in, in, new Vector3f(), new Vector3f(), 4, 0), new Vec3(0, 0, -1), 7);
				}
			});
			java.util.Map<LivingEntity, Float> most = new java.util.IdentityHashMap<>();
			each(h, () -> {
				for (LivingEntity e : all) most.merge(e, angle(e), Math::max);
			});
			later(h, 24, () -> {
				List<String> still = new ArrayList<>();
				// One that takes itself away when it stands alone (a game's or a boss's own creature) is not counted.
				all.removeIf(Entity::isRemoved);
				// A giant of tens of tonnes (megalodon, kraken, Cthulhu) is too heavy for one pistol round to rock; the sway is not tried on it.
				for (LivingEntity e : all) if (most.getOrDefault(e, 0f) < 0.005f && com.sparky.lanternring.body.MobTraits.moves(e) >= 0.05) still.add(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString() + (e.isAlive() ? "" : " (dead)"));
				System.out.println("[BODIES2] every kind: " + all.size() + " tried, heaviest rock " + all.stream().map(e -> most.getOrDefault(e, 0f)).min(Float::compare).orElse(0f));
				for (LivingEntity e : all) e.discard();
				check(h, all.size() > 60, "only " + all.size() + " kinds were tried");
				check(h, still.isEmpty(), still.size() + " of " + all.size() + " kinds did not rock: " + still);
				h.succeed();
			});
		});
	}
}
