package com.sparky.lanternring.test;

import com.sparky.lanternring.boss.BossFight;
import com.sparky.lanternring.boss.BossPlan;
import com.sparky.lanternring.boss.Bosses;
import com.sparky.lanternring.player.Downed;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * ⚔ BOSSCOOP2: the bosses you beat together (J 16 Dec: "complex bosses that require you and whoever youre playing with
 * (multiplayer compatibility is a must)"). Two players walk up to the Rage Warden: the arena closes, it scales to two,
 * one holds its rage; its seal ward holds every blow until both stand on the two seals at once; a player at zero hearts
 * goes down and his friend lifts him; a grabbed player is broken free by his friend; the last phase starts and the boss
 * is won, both sharing the reward. And for every boss: each phase starts in turn (wards broken), every move's tell winds
 * up and strikes, and it can be beaten.
 */
public class BossCoopServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** A stone floor far from everything, its chunks kept loaded, clear sky above. */
	private static synchronized Vec3 floor(GameTestHelper h, int r) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-86008 - 512 * made++, 150, 72008);
		for (int x = (o.getX() - r - 32) >> 4; x <= (o.getX() + r + 32) >> 4; x++)
			for (int z = (o.getZ() - r - 32) >> 4; z <= (o.getZ() + r + 32) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
			for (int y = 1; y < 40; y++) if (!level.getBlockState(o.offset(x, y, z)).isAir()) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
		}
		return Vec3.atBottomCenterOf(o.above());
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().invulnerable = false;
		p.getAbilities().instabuild = false;
		p.snapTo(at.x, at.y, at.z, 0, 0);
		// the boss's own blows must not decide the test: only the kit's downing does
		p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 120, 4));
		return p;
	}

	/** A small stage machine: each step runs every tick from when it starts and says when it is done. */
	private interface Step {
		boolean run(int t);
	}

	private static void steps(GameTestHelper h, Vec3 o, Runnable setUp, List<Step> steps) {
		int[] s = {-1, 0, 0};
		h.onEachTick(() -> {
			if (s[0] < 0) {
				if (h.getLevel().isPositionEntityTicking(BlockPos.containing(o)) && ++s[2] > 3) {
					setUp.run();
					s[0] = 0;
				}
				return;
			}
			if (s[0] >= steps.size()) return;
			if (steps.get(s[0]).run(s[1]++)) {
				s[0]++;
				s[1] = 0;
				if (s[0] >= steps.size()) h.succeed();
			}
		});
	}

	private static boolean hurtBy(ServerLevel level, LivingEntity boss, ServerPlayer p, float amount) {
		// 26.3 keeps the hit cooldown here: a blow within half a second of a bigger one is ignored
		boss.damageCooldownTime = 0;
		return boss.hurtServer(level, level.damageSources().playerAttack(p), amount);
	}

	private static boolean has(ServerPlayer p, ItemStack want) {
		for (ItemStack s : p.getInventory()) if (s.is(want.getItem())) return true;
		return false;
	}

	/**
	 * Two players against the Rage Warden: the arena, the seal ward broken only by both seals at once, a downed player
	 * lifted, a grabbed player broken free, the last phase, the shared win.
	 */
	@GameTest(maxTicks = 1400)
	public void twoPlayersBeatTheWarden(GameTestHelper h) {
		Vec3 o = floor(h, 40);
		ServerLevel level = h.getLevel();
		LivingEntity[] w = new LivingEntity[1];
		ServerPlayer[] p = new ServerPlayer[2];
		BossFight[] f = new BossFight[1];
		float[] held = new float[1];
		BlockPos[] seals = new BlockPos[2];
		steps(h, o, () -> {
			w[0] = Bosses.make(level, Bosses.plan("warden"));
			w[0].snapTo(o.x, o.y, o.z, 0, 0);
			level.addFreshEntity(w[0]);
			p[0] = player(h, o.add(5, 0, 0));
			p[1] = player(h, o.add(-5, 0, 0));
		}, List.of(
				// the two walk up: the arena closes round them and it scales to two
				t -> {
					f[0] = Bosses.fight(w[0]);
					if (f[0] == null || !f[0].engaged() || f[0].players() < 2) {
						check(h, t < 120, "the fight never joined with two players: " + (f[0] == null ? "no fight" : f[0].state(level)));
						return false;
					}
					check(h, f[0].arena != null && f[0].arena.inside(p[0].position()) && f[0].arena.inside(p[1].position()), "the arena did not close round both players");
					check(h, f[0].phase == 1, "it did not start in phase 1");
					check(h, w[0].getMaxHealth() > Bosses.plan("warden").health() * 1.05, "its life did not scale up for two players: " + w[0].getMaxHealth());
					return true;
				},
				// one of them holds its rage
				t -> {
					if (f[0].holder != null) return true;
					check(h, t < 60, "no one ever held its aggro");
					return false;
				},
				// phase 2: behind the seal ward
				t -> {
					w[0].setHealth(w[0].getMaxHealth() * 0.62f);
					hurtBy(level, w[0], p[1], w[0].getMaxHealth() * 0.05f);
					check(h, f[0].phase == 2, "phase 2 did not start under 60%: phase " + f[0].phase + " at " + w[0].getHealth() / w[0].getMaxHealth());
					check(h, f[0].warded && f[0].arena.seal(0) != null && f[0].arena.seal(1) != null, "phase 2 did not open behind two seals");
					held[0] = w[0].getHealth();
					hurtBy(level, w[0], p[0], 60);
					check(h, w[0].getHealth() >= held[0], "a blow went through the ward");
					return true;
				},
				// one seal is not enough; both at once break it
				t -> {
					if (t == 0) {
						seals[0] = f[0].arena.seal(0);
						seals[1] = f[0].arena.seal(1);
					}
					BlockPos a = seals[0], b = seals[1];
					if (t < 40) {
						check(h, f[0].warded, "the ward broke with one player on one seal (tick " + t + ")");
						p[0].teleportTo(a.getX() + 0.5, a.getY(), a.getZ() + 0.5);
						p[1].teleportTo(o.x, o.y, o.z + 6);
						if (t == 39) check(h, f[0].warded, "one player on one seal broke the ward");
						return false;
					}
					p[0].teleportTo(a.getX() + 0.5, a.getY(), a.getZ() + 0.5);
					p[1].teleportTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
					if (!f[0].warded) {
						check(h, f[0].phase == 2, "breaking the ward skipped phase 2");
						return true;
					}
					check(h, t < 140, "both seals held at once never broke the ward");
					return false;
				},
				// a player at zero hearts goes down, not dead
				t -> {
					p[1].teleportTo(o.x - 4, o.y, o.z + 4);
					p[1].hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
					check(h, p[1].isAlive() && Downed.is(p[1]), "a player at zero hearts in the arena died instead of going down");
					return true;
				},
				// his friend holds use on him and lifts him
				t -> {
					if (!Downed.is(p[1])) {
						check(h, p[1].isAlive() && p[1].getHealth() > 1, "the lifted player has no life");
						return true;
					}
					p[0].teleportTo(p[1].getX() + 1, p[1].getY(), p[1].getZ());
					Downed.use(p[0], p[1]);
					check(h, t < 160, "holding use on a downed friend never lifted him (lift " + Downed.lift(p[1]) + ")");
					return false;
				},
				// it grabs one; his friend breaks him free and it staggers
				t -> {
					if (t == 0) {
						f[0].grab(level, p[0]);
						check(h, p[0].getUUID().equals(f[0].grabbed), "the grab did not take hold");
						return false;
					}
					if (t <= 3) {
						f[0].use(level, p[1]);
						return false;
					}
					if (f[0].grabbed == null) {
						check(h, f[0].stagger > 0, "breaking free did not stagger it");
						return true;
					}
					check(h, t < 20, "three uses by a friend did not break the grab");
					return false;
				},
				// the last phase
				t -> {
					w[0].setHealth(w[0].getMaxHealth() * 0.32f);
					hurtBy(level, w[0], p[1], w[0].getMaxHealth() * 0.03f);
					check(h, f[0].phase == 3, "phase 3 did not start under 30%: phase " + f[0].phase);
					return true;
				},
				// it falls, and both share the reward
				t -> {
					if (t == 0) {
						hurtBy(level, w[0], p[1], 1e6f);
						return false;
					}
					if (!f[0].over()) {
						check(h, t < 40, "the Warden could not be beaten: " + f[0].state(level) + " alive " + w[0].isAlive());
						return false;
					}
					check(h, has(p[0], new ItemStack(net.minecraft.world.item.Items.ECHO_SHARD)) && has(p[1], new ItemStack(net.minecraft.world.item.Items.ECHO_SHARD)),
							"both fighters did not get the reward");
					return true;
				}));
	}

	/** One boss: it joins, each move's tell winds up and strikes, each phase starts in turn (wards broken), and it falls. */
	private static void everyPhase(GameTestHelper h, String key, double up) {
		Vec3 o = floor(h, 48);
		ServerLevel level = h.getLevel();
		BossPlan plan = Bosses.plan(key);
		LivingEntity[] b = new LivingEntity[1];
		ServerPlayer[] p = new ServerPlayer[2];
		BossFight[] f = new BossFight[1];
		int[] move = {0, 0, 0};
		steps(h, o, () -> {
			b[0] = Bosses.make(level, plan);
			b[0].snapTo(o.x, o.y + up, o.z, 0, 0);
			level.addFreshEntity(b[0]);
			p[0] = player(h, o.add(Math.min(14, plan.radius() * 0.3), 0, 0));
			p[1] = player(h, o.add(-Math.min(14, plan.radius() * 0.3), 0, 0));
		}, List.of(
				t -> {
					f[0] = Bosses.fight(b[0]);
					if (f[0] != null && f[0].engaged() && f[0].players() >= 2) return true;
					check(h, t < 120, key + ": the fight never joined with two players: " + (f[0] == null ? "no fight" : f[0].state(level)));
					return false;
				},
				// every move: its tell, then its strike
				t -> {
					List<BossPlan.Move> moves = plan.moves();
					if (move[0] >= moves.size()) return true;
					BossPlan.Move m = moves.get(move[0]);
					if (move[1] == 0) {
						if (f[0].grabbed != null) f[0].release(level, level.getPlayerByUUID(f[0].grabbed) instanceof ServerPlayer sp ? sp : null, false);
						f[0].stagger = 0;
						f[0].start(level, m);
						check(h, f[0].tell == m && f[0].tellLeft == m.windup(), key + ": " + m.id() + "'s tell did not start");
						move[1] = 1;
						move[2] = t;
						return false;
					}
					// the tell is over (struck) once it is no longer this move's
					if (f[0].tell != m) {
						move[0]++;
						move[1] = 0;
						return false;
					}
					check(h, t - move[2] < m.windup() + 10, key + ": " + m.id() + "'s tell never ended");
					return false;
				},
				// each phase in turn
				t -> {
					if (f[0].grabbed != null) f[0].release(level, null, false);
					List<BossPlan.Phase> phases = plan.phases();
					if (f[0].phase >= phases.size() && !f[0].warded) return true;
					if (f[0].warded) {
						f[0].breakWard(level);
						return false;
					}
					int before = f[0].phase;
					b[0].setHealth((float) Math.max(2, b[0].getMaxHealth() * phases.get(before - 1).until() - 2));
					float set = b[0].getHealth();
					boolean hurt = hurtBy(level, b[0], p[t % 2], 1);
					check(h, f[0].phase > before, key + ": phase " + (before + 1) + " did not start under " + phases.get(before - 1).until() + ": " + f[0].state(level)
							+ " health set " + set + " now " + b[0].getHealth() + " of " + b[0].getMaxHealth() + " hurt " + hurt);
					return false;
				},
				// it falls
				t -> {
					if (t == 0) {
						hurtBy(level, b[0], p[1], 1e7f);
						return false;
					}
					if (f[0].over()) return true;
					check(h, t < 40, key + " could not be beaten: " + f[0].state(level) + " alive " + b[0].isAlive() + " health " + b[0].getHealth());
					return false;
				}));
	}

	@GameTest(maxTicks = 1200)
	public void wardenEveryPhaseAndMove(GameTestHelper h) {
		everyPhase(h, "warden", 0);
	}

	@GameTest(maxTicks = 1200)
	public void dragonEveryPhaseAndMove(GameTestHelper h) {
		everyPhase(h, "dragon", 6);
	}

	@GameTest(maxTicks = 1400)
	public void cthulhuEveryPhaseAndMove(GameTestHelper h) {
		everyPhase(h, "cthulhu", 0);
	}
}
