package com.sparky.lanternring.zombies;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEMOD: one game of the round mode. The director is the rules' ({@link ZombieRules#stepDirector}); this turns its
 * events into the world: zombies rising at the spawners, a big round number on screen as each round starts and ends (a
 * title that fades in and out, with its own sound), points and health per player, windows, power-ups.
 *
 * <p>A game is ticked by the world ({@code /lrzombies start}) or, for a test, by the test's runner one tick per test tick
 * ({@link #driven}), so a gametest and J's watched {@code /lrtest} give the same result. Each test has its own game: no
 * numbers are shared between games (gametests run side by side).
 */
public final class ZombieGame {
	static final List<ZombieGame> GAMES = new ArrayList<>();
	private static final double DT = 0.05;

	/** One player's side of the game: points, health, the start gun. */
	public static final class Gamer {
		public final UUID id;
		public double points;
		public final ZombieRules.PlayerState ps;
		public int repairCd;
		public double boardPoints;
		double shownHp = -1;
		/** The start 1911's magazine, reserve and reload. */
		public final ZombieGun.GunState start;
		private final Map<String, ZombieGun.GunState> guns = new LinkedHashMap<>();
		/** 🧟 KINO: what the machines gave. */
		public final java.util.EnumSet<Perk> perks = java.util.EnumSet.noneOf(Perk.class);
		com.sparky.lanternring.net.ZmHudPayload shownHud;

		Gamer(UUID id, ZombieNumbers n) {
			this.id = id;
			points = n.points.start;
			ps = ZombieRules.freshPlayer(n);
			start = new ZombieGun.GunState(Guns.byId(Guns.M1911));
			guns.put(Guns.M1911, start);
		}

		public boolean has(Perk p) {
			return perks.contains(p);
		}

		/** The state of one of the guns (a full one the first time it is asked for). */
		public ZombieGun.GunState gun(String id) {
			return guns.computeIfAbsent(id, k -> new ZombieGun.GunState(Guns.byId(k)));
		}

		Iterable<ZombieGun.GunState> guns() {
			return guns.values();
		}

		/** A gun given away: the next one of its kind is a fresh one. */
		public void drop(String id) {
			if (id.equals(Guns.M1911)) start.fill(Guns.byId(id));
			else guns.remove(id);
		}

		public boolean holds(ServerPlayer p, String id) {
			for (ItemStack s : p.getInventory()) {
				GunSpec g = Guns.of(s);
				if (g != null && g.id.equals(id)) return true;
			}
			return false;
		}

		/** Magazine and reserve full again. */
		public void fill(ServerPlayer p, GunSpec s) {
			ZombieGun.GunState st = gun(s.id);
			st.fill(s);
			for (ItemStack k : p.getInventory()) if (Guns.of(k) == s) ZombieGun.sync(k, st);
		}
	}

	private record Drop(ItemEntity item, String kind) {
	}

	public final ServerLevel level;
	public final ZombieNumbers n;
	public ZombieRules.Director d;
	public final DoubleSupplier rand;
	/** Ticked by a test runner instead of the world tick. */
	public final boolean driven;
	private final List<ServerPlayer> players = new ArrayList<>();
	private final Map<UUID, Gamer> gamers = new LinkedHashMap<>();
	private final List<Rotwalker> zombies = new ArrayList<>();
	private final List<Vec3> spawners = new ArrayList<>();
	private final List<BlockPos> windows = new ArrayList<>();
	private final List<Drop> drops = new ArrayList<>();
	private boolean running, over, stopped;
	public int ticks;
	private int overTicks, doubleTicks, oneShotTicks, nextSpawner;
	/* What the tests look at. */
	public int mostAlive;
	public double leastGap = Double.POSITIVE_INFINITY;
	private int lastSpawnTick = -1;
	public final Map<BlockPos, List<Integer>> tears = new HashMap<>();
	/** 🧟 KINO: the theatre this game is played in, or null for a game out in the world. */
	public com.sparky.lanternring.zombies.kino.KinoGame kino;
	/** Called once when an ended game has been shown its end (the theatre resets itself). */
	public Runnable after;

	private ZombieGame(ServerLevel level, List<ServerPlayer> who, long seed, boolean driven) {
		this.level = level;
		this.n = ZombieNumbers.get();
		this.driven = driven;
		this.rand = ZombieRules.seeded(seed * 31 + 7);
		this.d = ZombieRules.newDirector(n, Math.max(1, who.size()), seed, 1).d();
		for (ServerPlayer p : who) join(p);
		GAMES.add(this);
	}

	/** A quiet game (no rounds yet) for these players; {@link #roundStart} sets the director going. */
	public static ZombieGame create(ServerLevel level, List<ServerPlayer> who, long seed, boolean driven) {
		for (ServerPlayer p : who) {
			ZombieGame old = of(p);
			if (old != null) old.stop();
		}
		return new ZombieGame(level, who, seed, driven);
	}

	/** The game this player is in, or null. */
	public static ZombieGame of(ServerPlayer p) {
		for (ZombieGame g : GAMES) if (!g.stopped && g.gamers.containsKey(p.getUUID())) return g;
		return null;
	}

	public void join(ServerPlayer p) {
		if (!players.contains(p)) players.add(p);
		gamers.computeIfAbsent(p.getUUID(), id -> new Gamer(id, n));
	}

	public boolean has(ServerPlayer p) {
		return gamers.containsKey(p.getUUID());
	}

	public Gamer gamer(ServerPlayer p) {
		return gamers.get(p.getUUID());
	}

	public List<Rotwalker> zombies() {
		return zombies;
	}

	public List<ServerPlayer> players() {
		return players;
	}

	/** 🧟 KINO: one player stops playing. */
	public void leave(ServerPlayer p) {
		players.remove(p);
		gamers.remove(p.getUUID());
		hideHud(p);
	}

	public boolean over() {
		return over;
	}

	public boolean stopped() {
		return stopped;
	}

	public boolean running() {
		return running;
	}

	public void addSpawner(Vec3 at) {
		spawners.add(at);
	}

	public void addWindow(BlockPos pos) {
		BlockPos p = pos.immutable();
		if (!windows.contains(p)) windows.add(p);
	}

	public List<BlockPos> windows() {
		return windows;
	}

	/** Finds the windows around the players (and makes a spawn spot outside each one when there is no spawner yet). */
	public void scanWindows(int radius) {
		for (ServerPlayer p : players) {
			BlockPos c = p.blockPosition();
			for (BlockPos q : BlockPos.betweenClosed(c.offset(-radius, -8, -radius), c.offset(radius, 8, radius)))
				if (ZmWindowBlock.is(level.getBlockState(q))) addWindow(q);
		}
		if (spawners.isEmpty() && !players.isEmpty()) {
			Vec3 from = players.get(0).position();
			for (BlockPos w : windows) spawners.add(Vec3.atBottomCenterOf(w).add(outsideOf(w, from).scale(4)));
		}
	}

	/** Starts the rounds at {@code round} (the round_start word, /lrzombies start). */
	public void roundStart(int round, int playersCount, long seed) {
		int alive = d.alive;
		ZombieRules.NewGame g = ZombieRules.newDirector(n, Math.max(1, playersCount), seed, Math.max(1, round));
		d = g.d();
		d.alive = alive;
		running = true;
		over = false;
		for (ZombieRules.Event e : g.events()) handle(e, null);
	}

	/* ---------------- the tick ---------------- */

	public void tick() {
		if (stopped) return;
		ticks++;
		players.removeIf(p -> p.isRemoved() && p.hasDisconnected());
		if (!driven && players.isEmpty()) {
			stop();
			return;
		}
		if (over) {
			if (++overTicks > 130 && !driven) {
				if (after != null) after.run();
				stop();
			}
			return;
		}
		if (running) for (ZombieRules.Event e : ZombieRules.stepDirector(d, DT, n)) handle(e, null);
		zombies.removeIf(z -> z.isRemoved());
		mostAlive = Math.max(mostAlive, d.alive);
		if (doubleTicks > 0) doubleTicks--;
		if (oneShotTicks > 0) oneShotTicks--;
		for (ServerPlayer p : players) {
			Gamer m = gamer(p);
			if (m == null) continue;
			if (m.repairCd > 0) m.repairCd--;
			ZombieRules.stepPlayer(m.ps, DT, n);
			showHealth(p, m);
			ZombieGun.tick(this, m, p);
		}
		if (kino != null) kino.tick();
		if (ticks % 4 == 0) for (ServerPlayer p : players) sendHud(p);
		tickDrops();
	}

	private void handle(ZombieRules.Event e, Vec3 at) {
		switch (e.kind()) {
			case "round_start" -> {
				for (Gamer m : gamers.values()) m.boardPoints = 0;
				title(Component.translatable("message.lanternring.zm_round", e.round()).withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
						Component.translatable("message.lanternring.zm_round_sub", e.total()).withStyle(ChatFormatting.GRAY), 10, 50, 20);
				level.playSound(null, BlockPos.containing(center()), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.2f, 0.6f);
				level.playSound(null, BlockPos.containing(center()), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.0f, 0.8f);
				scanWindowsIfReal();
			}
			case "spawn" -> spawnFromDirector(e);
			case "round_end" -> {
				title(Component.translatable("message.lanternring.zm_round_done", e.round()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
						Component.translatable("message.lanternring.zm_round_done_sub", (int) n.rounds.pause_between).withStyle(ChatFormatting.GRAY), 8, 40, 30);
				level.playSound(null, BlockPos.containing(center()), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.2f, 0.5f);
			}
			case "drop" -> spawnDrop(e.what(), at != null ? at : center());
			default -> {
			}
		}
	}

	private void scanWindowsIfReal() {
		if (!driven) scanWindows(32);
	}

	private Vec3 center() {
		return players.isEmpty() ? Vec3.ZERO : players.get(0).position();
	}

	/* ---------------- zombies ---------------- */

	private void spawnFromDirector(ZombieRules.Event e) {
		if (lastSpawnTick >= 0) leastGap = Math.min(leastGap, (ticks - lastSpawnTick) * DT);
		lastSpawnTick = ticks;
		Vec3 at;
		if (kino != null) {
			var from = kino.spawn();
			ZombieRules.Roll r = e.zombie();
			Rotwalker z = make(from.at(), r.tier(), r.speed(), r.clip(), e.hp(), d.round, "");
			if (z == null) zombieGone(null, 0);
			else z.bringTo(from);
			return;
		}
		if (!spawners.isEmpty()) {
			at = spawners.get(nextSpawner++ % spawners.size());
		} else {
			// No spawner: a spot 16 to 22 blocks from the first player, on the ground.
			Vec3 c = center();
			double a = rand.getAsDouble() * Math.PI * 2, r = 16 + rand.getAsDouble() * 6;
			int x = (int) Math.floor(c.x + Math.cos(a) * r), z = (int) Math.floor(c.z + Math.sin(a) * r);
			at = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
		}
		ZombieRules.Roll roll = e.zombie();
		Rotwalker z = make(at, roll.tier(), roll.speed(), roll.clip(), e.hp(), d.round, "");
		if (z == null) zombieGone(null, 0);
	}

	/** A zombie of this game at a spot (the director's, or a test's spawn_zombie). Null if it could not be made. */
	Rotwalker make(Vec3 at, String tier, double speed, String clip, double hp, int round, String name) {
		Rotwalker z = Zombies.ROTWALKER.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (z == null) return null;
		Vec3 face = center();
		float yaw = (float) (Math.atan2(face.z - at.z, face.x - at.x) * 180 / Math.PI) - 90f;
		z.snapTo(at.x, at.y, at.z, yaw, 0);
		z.yBodyRot = yaw;
		z.yBodyRotO = yaw;
		z.setYHeadRot(yaw);
		z.game = this;
		z.name = name;
		z.round = round;
		z.setRoll(tier, speed, clip);
		z.look(rand.getAsDouble());
		z.body = ZombieRules.freshBody(hp, n);
		z.riseLeft = (int) Math.round(n.zombie.rise_s * 20);
		z.setPersistenceRequired();
		BlockPos w = nearestWindow(at);
		if (w != null) {
			z.window = w;
			z.outside = outsideOf(w, at);
			z.inside = false;
		}
		if (!level.addFreshEntity(z)) return null;
		zombies.add(z);
		return z;
	}

	/** A test's zombie joins the director's count of the living. */
	void counted() {
		d.alive += 1;
		mostAlive = Math.max(mostAlive, d.alive);
	}

	private BlockPos nearestWindow(Vec3 at) {
		BlockPos best = null;
		double bd = 24 * 24;
		for (BlockPos w : windows) {
			double dd = Vec3.atBottomCenterOf(w).distanceToSqr(at);
			if (dd < bd) {
				bd = dd;
				best = w;
			}
		}
		// Only a zombie outside comes in through it: one already on the players' side does not.
		if (best != null && !players.isEmpty()) {
			Vec3 wc = Vec3.atBottomCenterOf(best);
			Vec3 out = outsideOf(best, at);
			if (players.get(0).position().subtract(wc).dot(out) > 0) return null;
		}
		return best;
	}

	/** The way out of a window toward {@code from}, along the wall's axis (one of ±x, ±z). */
	static Vec3 outsideOf(BlockPos w, Vec3 from) {
		Vec3 c = Vec3.atBottomCenterOf(w);
		double dx = from.x - c.x, dz = from.z - c.z;
		return Math.abs(dx) >= Math.abs(dz) ? new Vec3(Math.signum(dx) == 0 ? 1 : Math.signum(dx), 0, 0) : new Vec3(0, 0, Math.signum(dz) == 0 ? 1 : Math.signum(dz));
	}

	/** The nearest player of the game a zombie goes after: alive, not down, not watching. */
	ServerPlayer target(Rotwalker z) {
		ServerPlayer best = null;
		double bd = Double.MAX_VALUE;
		for (ServerPlayer p : players) {
			Gamer m = gamer(p);
			if (p.isRemoved() || p.isSpectator() || p.level() != level || m == null || m.ps.down || kino != null && kino.away(p)) continue;
			double dd = p.distanceToSqr(z);
			if (dd < bd) {
				bd = dd;
				best = p;
			}
		}
		return best;
	}

	boolean canSwipe(ServerPlayer p) {
		Gamer m = gamer(p);
		return m != null && !m.ps.down && !p.isSpectator() && !p.getAbilities().instabuild;
	}

	/** A swipe lands: the rules take the health; the player feels it (red flash, tilt, sound). */
	void swipe(Rotwalker z, ServerPlayer p) {
		Gamer m = gamer(p);
		if (m == null) return;
		boolean down = ZombieRules.swipe(m.ps, n);
		com.sparky.lanternring.zombies.kino.KinoGame.feel(p, "zm_swipe", 1);
		level.broadcastDamageEvent(p, level.damageSources().mobAttack(z));
		level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1f, 0.9f);
		level.playSound(null, z.blockPosition(), SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.HOSTILE, 0.4f, 1.6f);
		showHealth(p, m);
		if (down) down(p);
	}

	/** 🧟 KINO: something else hurts a player by the rules' numbers (a trap). */
	public void hurt(ServerPlayer p, double by) {
		Gamer m = gamer(p);
		if (m == null || m.ps.down || p.isSpectator() || p.getAbilities().instabuild) return;
		boolean down = ZombieRules.swipe(m.ps, n, by);
		level.broadcastDamageEvent(p, level.damageSources().generic());
		showHealth(p, m);
		if (down) down(p);
	}

	/** 🧟 KINO: on your feet again. */
	public void raise(ServerPlayer p) {
		Gamer m = gamer(p);
		if (m == null) return;
		m.ps.down = false;
		m.ps.maxHp = n.player.health;
		m.ps.hp = m.ps.maxHp;
		m.ps.sinceHit = 0;
		p.removeEffect(MobEffects.SLOWNESS);
		p.removeEffect(MobEffects.DARKNESS);
		showHealth(p, m);
	}

	private void showHealth(ServerPlayer p, Gamer m) {
		if (m.shownHp == m.ps.hp || p.isCreative() || p.isSpectator()) return;
		m.shownHp = m.ps.hp;
		p.setHealth((float) Math.max(1, p.getMaxHealth() * m.ps.hp / m.ps.maxHp));
	}

	private void down(ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20 * 30, 4, false, false));
		p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 6, 0, false, false));
		send(p, Component.translatable("message.lanternring.zm_down").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.empty(), 5, 40, 20);
		level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_DEATH, SoundSource.PLAYERS, 1f, 0.6f);
		if (kino != null && kino.savedAlone(p)) return;
		boolean all = true;
		for (Gamer m : gamers.values()) all &= m.ps.down;
		if (all) gameOver();
	}

	private void gameOver() {
		over = true;
		running = false;
		title(Component.translatable("message.lanternring.zm_over").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
				Component.translatable("message.lanternring.zm_over_sub", d.round).withStyle(ChatFormatting.GRAY), 10, 80, 30);
		level.playSound(null, BlockPos.containing(center()), SoundEvents.WITHER_DEATH, SoundSource.HOSTILE, 0.6f, 0.5f);
	}

	/** A shot (the start gun's, or another weapon's damage) on a zombie's part. */
	public void shot(Rotwalker z, ServerPlayer by, String part, double dmg, boolean heard) {
		if (!z.isAlive() || z.body == null) return;
		if (oneShotTicks > 0) dmg = Math.max(dmg, z.body.hp);
		ZombieRules.Shot s = ZombieRules.shotOn(z.body, part, dmg, n, doubleTicks > 0);
		z.lastDamage = dmg;
		Gamer m = by == null ? null : gamer(by);
		if (m != null) points(by, m, s.points());
		// The hit is felt: the zombie flinches red, blood-dark chips fly, the shooter hears the hit.
		level.broadcastDamageEvent(z, level.damageSources().generic());
		Vec3 c = z.position().add(0, z.getBbHeight() * (part.equals("head") ? 0.9 : part.startsWith("leg") ? 0.2 : 0.55), 0);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, Math.max(1, (int) Math.round(dmg / 10)), 0.15, 0.1, 0.15, 0.1);
		if (by != null) level.playSound(null, by.blockPosition(), part.equals("head") ? SoundEvents.ARROW_HIT_PLAYER : SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.5f, 1.3f);
		if (heard && by != null) noise(by.position(), n.start_gun.sound_range_blocks);
		if (s.legsLost()) z.loseLegs();
		if (s.killed()) kill(z, s.points());
	}

	/** A zombie dies as the game counts it: the director may end the round or drop a power-up where it fell. */
	public void kill(Rotwalker z, double teamPoints) {
		if (!zombies.remove(z)) return;
		Vec3 at = z.position();
		z.killByGame(level);
		zombieGone(at, teamPoints);
	}

	private void zombieGone(Vec3 at, double teamPoints) {
		for (ZombieRules.Event e : ZombieRules.zombieDied(d, n, teamPoints)) handle(e, at);
	}

	public void killAll(double teamPoints) {
		for (Rotwalker z : new ArrayList<>(zombies)) kill(z, teamPoints);
	}

	/** A sound at a spot: every zombie inside {@code range} turns to it and comes. */
	public void noise(Vec3 at, double range) {
		for (Rotwalker z : zombies) if (z.riseLeft == 0 && z.position().distanceTo(at) <= range) z.hear(at);
	}

	/* ---------------- points, boards ---------------- */

	void points(ServerPlayer p, Gamer m, double add) {
		m.points = Math.max(0, m.points + add);
		hud(p, m);
	}

	/** Spends points: false (and nothing taken) when there are not enough. */
	public boolean buy(ServerPlayer p, double cost) {
		Gamer m = gamer(p);
		if (m == null) return false;
		double left = ZombieRules.spend(m.points, cost);
		if (left < 0) {
			p.sendOverlayMessage(Component.translatable("message.lanternring.zm_cant_buy", (int) cost, (int) m.points).withStyle(ChatFormatting.RED));
			level.playSound(null, p.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.7f, 1f);
			return false;
		}
		m.points = left;
		hud(p, m);
		return true;
	}

	void hud(ServerPlayer p, Gamer m) {
		// 🧟 KINO: the client's own zombies screen shows it; the line over the hotbar is for a client without it.
		if (hasHud(p)) {
			sendHud(p);
			return;
		}
		p.sendOverlayMessage(Component.translatable("message.lanternring.zm_hud", d.round, (int) m.points, m.start.mag, m.start.reserve).withStyle(ChatFormatting.GOLD));
	}

	/** 🧟 KINO: points back (the box that flew off). */
	public void refund(ServerPlayer p, double add) {
		Gamer m = gamer(p);
		if (m != null) points(p, m, add);
	}

	public boolean mayRepair(ServerPlayer p) {
		return canRepair(p);
	}

	boolean canRepair(ServerPlayer p) {
		Gamer m = gamer(p);
		if (m == null || m.repairCd > 0) return false;
		m.repairCd = (int) Math.round(n.barricade.repair_every * 20);
		return true;
	}

	/** A board went back on: +points.board while this round's cap allows. */
	void boardBack(ServerPlayer p) {
		Gamer m = gamer(p);
		if (m == null || m.boardPoints >= n.points.board_cap_per_round) return;
		double add = ZombieRules.pointsFor("board", n, doubleTicks > 0);
		m.boardPoints += add;
		points(p, m, add);
	}

	void tore(BlockPos w) {
		tears.computeIfAbsent(w.immutable(), k -> new ArrayList<>()).add(ticks);
	}

	/* ---------------- power-ups ---------------- */

	public int dropsThisRound() {
		return d.dropsThisRound;
	}

	private void spawnDrop(String kind, Vec3 at) {
		ItemStack icon = new ItemStack(switch (kind) {
			case "clear_all" -> Items.FIRE_CHARGE;
			case "double_points" -> Items.GOLD_INGOT;
			case "one_shot" -> Items.SKELETON_SKULL;
			case "full_ammo" -> Items.IRON_NUGGET;
			case "boards_back" -> Items.OAK_PLANKS;
			default -> Items.GLOWSTONE_DUST;
		});
		ItemEntity e = new ItemEntity(level, at.x, at.y + 0.6, at.z, icon, 0, 0.25, 0);
		e.setNeverPickUp();
		e.setUnlimitedLifetime();
		e.setGlowingTag(true);
		e.setCustomName(Component.translatable("message.lanternring.zm_drop_" + kind).withStyle(ChatFormatting.GREEN));
		e.setCustomNameVisible(true);
		level.addFreshEntity(e);
		drops.add(new Drop(e, kind));
		level.playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.5f, 0.7f);
	}

	private void tickDrops() {
		int stays = (int) Math.round(n.drops.stays_s * 20);
		for (Drop dr : new ArrayList<>(drops)) {
			ItemEntity e = dr.item;
			if (e.isRemoved()) {
				drops.remove(dr);
				continue;
			}
			// It blinks for its last 5 s, then goes.
			if (e.tickCount > stays - 100) e.setGlowingTag((e.tickCount / 5) % 2 == 0);
			if (e.tickCount > stays) {
				e.discard();
				drops.remove(dr);
				continue;
			}
			for (ServerPlayer p : players) {
				if (p.distanceToSqr(e) < 1.6 * 1.6 && has(p)) {
					take(dr.kind, p);
					level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, e.getX(), e.getY() + 0.3, e.getZ(), 30, 0.3, 0.4, 0.3, 0.3);
					e.discard();
					drops.remove(dr);
					break;
				}
			}
		}
	}

	private void take(String kind, ServerPlayer by) {
		int lasts = (int) Math.round(n.drops.lasts_s * 20);
		switch (kind) {
			case "clear_all" -> {
				level.playSound(null, by.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1f, 0.6f);
				for (Rotwalker z : new ArrayList<>(zombies)) kill(z, 0);
			}
			case "double_points" -> doubleTicks = lasts;
			case "one_shot" -> oneShotTicks = lasts;
			case "full_ammo" -> {
				for (ServerPlayer p : players) {
					Gamer m = gamer(p);
					for (ZombieGun.GunState st : new ArrayList<>(m.guns.values())) m.fill(p, Guns.byId(st.id));
				}
			}
			case "boards_back" -> {
				for (BlockPos w : windows) if (ZmWindowBlock.is(level.getBlockState(w))) level.setBlock(w, level.getBlockState(w).setValue(ZmWindowBlock.BOARDS, 6), 3);
			}
			default -> {
			}
		}
		title(Component.translatable("message.lanternring.zm_drop_" + kind).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), Component.empty(), 4, 30, 16);
		level.playSound(null, by.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1.4f);
	}

	/* ---------------- screen ---------------- */

	private void title(Component big, Component small, int in, int stay, int out) {
		for (ServerPlayer p : players) send(p, big, small, in, stay, out);
	}

	private static void send(ServerPlayer p, Component big, Component small, int in, int stay, int out) {
		try {
			p.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
			p.connection.send(new ClientboundSetSubtitleTextPacket(small));
			p.connection.send(new ClientboundSetTitleTextPacket(big));
		} catch (RuntimeException ignored) {
			/* a stand-in with no connection */
		}
	}

	private static boolean hasHud(ServerPlayer p) {
		return p.connection != null && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p, com.sparky.lanternring.net.ZmHudPayload.TYPE);
	}

	private void sendHud(ServerPlayer p) {
		Gamer m = gamer(p);
		if (m == null || !hasHud(p)) return;
		int bits = 0;
		for (Perk k : m.perks) bits |= 1 << k.ordinal();
		var q = kino == null ? null : kino.prompt(p);
		var now = new com.sparky.lanternring.net.ZmHudPayload(Math.max(1, d.round), (int) m.points, bits, (doubleTicks + 19) / 20, (oneShotTicks + 19) / 20,
				q == null ? "" : q.kind(), q == null ? "" : q.what(), q == null ? 0 : q.cost());
		if (now.equals(m.shownHud)) return;
		m.shownHud = now;
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, now);
	}

	private static void hideHud(ServerPlayer p) {
		if (hasHud(p)) net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, com.sparky.lanternring.net.ZmHudPayload.NONE);
	}

	/** 🧟 KINO: a short gold title from two lines of the language file. */
	public void title(ServerPlayer p, String big, String small) {
		send(p, Component.translatable(big).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), Component.translatable(small).withStyle(ChatFormatting.GRAY), 6, 40, 16);
	}

	/** Ends the game: its zombies and power-ups go. */
	public void stop() {
		if (stopped) return;
		stopped = true;
		for (ServerPlayer p : players) hideHud(p);
		if (kino != null) kino.stop();
		running = false;
		for (Rotwalker z : zombies) z.discard();
		zombies.clear();
		for (Drop dr : drops) dr.item.discard();
		drops.clear();
		GAMES.remove(this);
	}

	/** The world's tick for every game that is not a test's. */
	static void tickAll(ServerLevel level) {
		for (ZombieGame g : new ArrayList<>(GAMES)) if (g.level == level && !g.driven) g.tick();
	}

	public String status() {
		return "round " + d.round + (running ? "" : " (not started)") + (over ? ", over" : "") + ", " + d.alive + " up, " + d.toSpawn + " to come, " + zombies.size() + " here, "
				+ windows.size() + " windows, " + spawners.size() + " spawners";
	}
}
