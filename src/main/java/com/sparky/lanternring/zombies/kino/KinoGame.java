package com.sparky.lanternring.zombies.kino;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.net.ZmFeelPayload;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Perk;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZmWindowBlock;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGun;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 KINO: one game in the theatre. The rounds are {@link ZombieGame}'s; this is the map's side of it: which windows zombies
 * come by (the rooms the players are in and the ones open to them), the doors, the power, the mystery box that floats J's guns
 * up and gives one, the wall guns, the machines, the traps, the turrets and the teleporter to the upgrade room.
 */
public final class KinoGame {
	/** Box times in ticks: the guns fly by, the offer stands, the lid falls, the box flies off. */
	public static final int ROLL_TICKS = 90, OFFER_TICKS = 240, SHUT_TICKS = 12, LEAVE_TICKS = 70;
	private static final double USE_REACH = 2.7;

	/** What a right click would do. */
	public record Prompt(String kind, String what, int cost, Object target) {
		static final Prompt NONE = new Prompt("", "", 0, null);
	}

	public final ZombieGame g;
	public final ServerLevel level;
	public final BlockPos o;
	public final ZmPlan plan;
	private final KinoField field;
	private final Map<String, KinoProp> props = new HashMap<>();
	private final Set<String> open = new HashSet<>();
	private boolean power;
	private int powerTick = -1, ticks;
	private final Map<UUID, Prompt> prompts = new HashMap<>();

	/* the box */
	private KinoPlan.Spot box;
	private int boxTicks, boxUses, boxLands;
	private UUID boxFor;
	private String boxGives = "";
	private boolean boxLeaves;
	/** The next spin is the box's last where it stands (tests and pictures). */
	public boolean nextSpinLeaves;

	/* traps and turrets: ticks left running, ticks until it can run again */
	private final Map<String, int[]> traps = new HashMap<>();

	/* the teleporter */
	private int linkLeft, coolLeft, chargeLeft;
	private boolean linked;
	private final Map<UUID, int[]> away = new HashMap<>();
	private final Map<UUID, int[]> downFor = new HashMap<>();
	private final Map<UUID, Integer> winds = new HashMap<>();
	/** Perks a player can buy no more ("perk id" + player). */
	private final Set<String> sold = new HashSet<>();
	private final Map<Rotwalker, double[]> stuck = new HashMap<>();
	/** How often a zombie had to be brought nearer (tests look at it). */
	public int relocated, farOff;
	/** Where each of them was when it was (tests). */
	public final List<String> stuckAt = new ArrayList<>();

	public KinoGame(ZombieGame g, ServerLevel level, BlockPos origin) {
		this(g, level, origin, KinoMap.plan());
	}

	public KinoGame(ZombieGame g, ServerLevel level, BlockPos origin, ZmPlan plan) {
		this.g = g;
		this.level = level;
		this.o = origin;
		this.plan = plan;
		this.field = new KinoField(level, origin, plan);
		KinoMap.load(level, plan, origin);
		KinoMap.reset(level, plan, origin);
		for (KinoProp p : KinoMap.propsAt(level, plan, origin)) {
			props.put(p.spot, p);
			p.lit(false);
			if (p.kind() == KinoProp.BOX) p.state(KinoProp.AWAY);
			if (p.kind() == KinoProp.TURRET) p.state(KinoProp.QUIET);
		}
		for (KinoPlan.Window w : plan.windows) g.addWindow(origin.offset(w.at()));
		List<KinoPlan.Spot> first = spots("box");
		first.removeIf(s -> s.zone().equals(plan.startZone()) || s.id().equals(plan.showBox()));
		if (first.isEmpty()) first = spots("box");
		boxTo(first.get((int) (g.rand.getAsDouble() * first.size()) % first.size()));
		field.scan();
	}

	private List<KinoPlan.Spot> spots(String type) {
		List<KinoPlan.Spot> out = new ArrayList<>();
		for (KinoPlan.Spot s : plan.spots) if (s.type().equals(type)) out.add(s);
		return out;
	}

	public KinoPlan.Spot spot(String id) {
		for (KinoPlan.Spot s : plan.spots) if (s.id().equals(id)) return s;
		throw new IllegalArgumentException("no spot " + id);
	}

	public KinoPlan.Door door(String id) {
		for (KinoPlan.Door d : plan.doors) if (d.id().equals(id)) return d;
		throw new IllegalArgumentException("no door " + id);
	}

	public Vec3 world(BlockPos p) {
		return Vec3.atBottomCenterOf(o.offset(p));
	}

	public String zoneOf(Vec3 at) {
		BlockPos p = BlockPos.containing(at).subtract(o);
		String z = plan.zoneAt(p.getX(), p.getY(), p.getZ());
		return z.isEmpty() ? plan.zoneAt(p.getX(), p.getY() + 1, p.getZ()) : z;
	}

	public boolean power() {
		return power;
	}

	public boolean isOpen(String door) {
		return open.contains(door);
	}

	public KinoPlan.Spot boxSpot() {
		return box;
	}

	public KinoProp boxProp() {
		return props.get(box.id());
	}

	public String boxGives() {
		return boxGives;
	}

	public int floorSpots() {
		return field.nodes;
	}

	/** The lobby floor by the pad, where a game begins. */
	public Vec3 start(int n) {
		return world(plan.start(n));
	}

	/* ---------------- where zombies come from ---------------- */

	/** A way in: the spot, its window (null: out of the floor or off a roof) and the way out of that window. */
	public record Spawn(Vec3 at, BlockPos window, Vec3 outside) {
	}

	public Spawn spawnAt(KinoPlan.Window w) {
		return new Spawn(world(w.spawn()), o.offset(w.at()), new Vec3(w.out().getStepX(), 0, w.out().getStepZ()));
	}

	/** The rooms a player is in, and every room open to one of those. */
	public Set<String> live() {
		Set<String> in = new HashSet<>();
		for (ServerPlayer p : g.players()) if (!away.containsKey(p.getUUID())) in.add(zoneOf(p.position()));
		in.remove("");
		Set<String> out = new HashSet<>(in);
		for (KinoPlan.Door d : plan.doors) if (open.contains(d.id())) {
			if (in.contains(d.a())) out.add(d.b());
			if (in.contains(d.b())) out.add(d.a());
		}
		if (out.isEmpty()) out.add(plan.startZone());
		return out;
	}

	/** The next zombie's way in: a window or a riser of a live room, the nearer the likelier. */
	public Spawn spawn() {
		Set<String> live = live();
		List<Spawn> can = new ArrayList<>();
		List<Double> weight = new ArrayList<>();
		double sum = 0;
		for (KinoPlan.Window w : plan.windows) if (live.contains(w.zone())) {
			can.add(spawnAt(w));
			weight.add(1 / (6 + nearest(world(w.at()))));
		}
		for (KinoPlan.Riser r : plan.risers) if (live.contains(r.zone())) {
			double d = nearest(world(r.at()));
			if (d < 4) continue;
			can.add(new Spawn(world(r.at()), null, null));
			weight.add(0.6 / (6 + d));
		}
		for (double w : weight) sum += w;
		double r = g.rand.getAsDouble() * sum;
		for (int i = 0; i < can.size(); i++) if ((r -= weight.get(i)) < 0) return can.get(i);
		return can.isEmpty() ? spawnAt(plan.windows.get(0)) : can.get(can.size() - 1);
	}

	private double nearest(Vec3 at) {
		double best = 1e9;
		for (ServerPlayer p : g.players()) best = Math.min(best, p.position().distanceTo(at));
		return best;
	}

	/** Where a zombie inside heads next (null: straight at its player). */
	public Vec3 step(Vec3 from) {
		return field.step(from);
	}

	/** Blocks to walk from here to the nearest player. */
	public double walk(Vec3 from) {
		return field.distance(from);
	}

	/** The way is worked out again now (tests; the game does it by itself every 8 ticks). */
	public void flowTo(Vec3 goal) {
		field.flow(List.of(goal));
	}

	public boolean away(ServerPlayer p) {
		return away.containsKey(p.getUUID());
	}

	/* ---------------- the tick ---------------- */

	public void tick() {
		ticks++;
		if (ticks % 8 == 1) {
			List<Vec3> goals = new ArrayList<>();
			for (ServerPlayer p : g.players()) {
				ZombieGame.Gamer m = g.gamer(p);
				if (m != null && !m.ps.down && !away.containsKey(p.getUUID())) goals.add(p.position());
			}
			field.flow(goals);
		}
		for (ServerPlayer p : g.players()) player(p);
		tickPower();
		tickBox();
		tickTraps();
		tickTeleporter();
		if (liftLeft > 0) liftLeft--;
		tickStuck();
	}

	private void player(ServerPlayer p) {
		ZombieGame.Gamer m = g.gamer(p);
		if (m == null) return;
		// Fell out of the theatre: back to the pad (one who only watches may look at it from outside).
		if (!p.isSpectator() && !KinoMap.box(plan, o).inflate(4).contains(p.position())) {
			Vec3 at = start(0);
			p.teleportTo(at.x, at.y, at.z);
		}
		if (ticks % 40 == 0) p.getFoodData().setFoodLevel(20);
		int[] d = downFor.get(p.getUUID());
		if (m.ps.down && !g.over()) {
			if (d == null) downFor.put(p.getUUID(), d = new int[2]);
			d[0]++;
			boolean solo = g.players().size() == 1;
			// Alone with Second Wind: up again after three seconds. With others: one of them crouches beside you.
			if (solo && m.has(Perk.SECOND_WIND)) {
				if (d[0] >= 60) {
					if (winds.merge(p.getUUID(), 1, Integer::sum) >= 3) sold.add(Perk.SECOND_WIND.id + p.getUUID());
					raise(p, m);
				}
			} else if (!solo) {
				boolean help = false;
				for (ServerPlayer q : g.players()) {
					ZombieGame.Gamer n = g.gamer(q);
					if (q != p && n != null && !n.ps.down && q.isShiftKeyDown() && q.distanceToSqr(p) < 4) {
						help = true;
						d[1] += n.has(Perk.SECOND_WIND) ? 2 : 1;
					}
				}
				if (!help) d[1] = 0;
				if (d[1] >= 80) raise(p, m);
			}
		} else if (d != null) downFor.remove(p.getUUID());
		prompts.put(p.getUUID(), m.ps.down || g.over() ? Prompt.NONE : look(p, m));
	}

	private void raise(ServerPlayer p, ZombieGame.Gamer m) {
		downFor.remove(p.getUUID());
		m.perks.clear();
		g.raise(p);
		for (Rotwalker z : new ArrayList<>(g.zombies())) if (z.distanceToSqr(p) < 25) g.kill(z, 0);
		level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 60, 0.5, 0.8, 0.5, 0.4);
		sound(p.position(), SoundEvents.TOTEM_USE, 0.8f, 1.1f);
		feel(p, "zm_raise", 1);
	}

	/** Can this player go down without the game ending (alone, with a Second Wind left)? */
	public boolean savedAlone(ServerPlayer p) {
		ZombieGame.Gamer m = g.gamer(p);
		return g.players().size() == 1 && m != null && m.has(Perk.SECOND_WIND);
	}

	/* ---------------- what is in front of you ---------------- */

	public Prompt prompt(ServerPlayer p) {
		return prompts.getOrDefault(p.getUUID(), Prompt.NONE);
	}

	/** The nearest usable thing the player faces. */
	private Prompt look(ServerPlayer p, ZombieGame.Gamer m) {
		Vec3 eye = p.getEyePosition(), dir = p.getLookAngle();
		Prompt best = Prompt.NONE;
		double bs = 1e8;
		for (KinoPlan.Door d : plan.doors) {
			if (open.contains(d.id()) || d.id().equals("curtain")) continue;
			double s = score(eye, dir, nearestCell(d.cells(), eye), USE_REACH);
			if (s < bs) {
				bs = s;
				best = new Prompt(d.power() ? "door_power" : "door", "", d.cost(), d);
			}
		}
		for (KinoPlan.Spot s : plan.spots) {
			Vec3 c = world(s.at()).add(0, s.type().equals("gun") ? 0.4 : s.face() == Direction.UP ? 1.2 : 0.9, 0);
			if (s.type().equals("box")) c = c.add(s.face().getCounterClockWise().getStepX() * 0.5, 0, s.face().getCounterClockWise().getStepZ() * 0.5);
			double d = score(eye, dir, c, s.face() == Direction.UP ? 3.2 : USE_REACH);
			if (d >= bs) continue;
			Prompt q = offer(s, p, m);
			if (q == null) continue;
			bs = d;
			best = q;
		}
		for (KinoPlan.Window w : plan.windows) {
			BlockPos at = o.offset(w.at());
			if (ZmWindowBlock.boards(level, at) >= 6) continue;
			double s = score(eye, dir, Vec3.atCenterOf(at), USE_REACH) + 0.3;
			if (s < bs) {
				bs = s;
				best = new Prompt("window", "", 0, at);
			}
		}
		return best;
	}

	/** Lower is nearer and more in front; a huge number when out of reach or behind. */
	private static double score(Vec3 eye, Vec3 dir, Vec3 at, double reach) {
		Vec3 to = at.subtract(eye);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		if (flat > reach || Math.abs(to.y) > 2.6) return 1e9;
		double dot = flat < 0.6 ? 1 : to.normalize().dot(dir);
		return dot < 0.35 ? 1e9 : flat + (1 - dot) * 2.5;
	}

	private Vec3 nearestCell(List<BlockPos> cells, Vec3 eye) {
		Vec3 best = null;
		double bd = Double.MAX_VALUE;
		for (BlockPos c : cells) {
			Vec3 v = Vec3.atCenterOf(o.offset(c));
			double d = v.distanceToSqr(eye);
			if (d < bd) {
				bd = d;
				best = v;
			}
		}
		return best;
	}

	private static final Prompt NO_POWER = new Prompt("no_power", "", 0, null);

	private Prompt offer(KinoPlan.Spot s, ServerPlayer p, ZombieGame.Gamer m) {
		switch (s.type()) {
			case "box" -> {
				if (s != box) return null;
				int st = boxProp().state();
				if (st == KinoProp.SHUT) return new Prompt("box", "", s.cost(), s);
				return st == KinoProp.OFFER && p.getUUID().equals(boxFor) && !boxLeaves ? new Prompt("take", boxGives, 0, s) : null;
			}
			case "gun" -> {
				boolean has = m.holds(p, s.what());
				return new Prompt(has ? "ammo" : "gun", s.what(), has ? s.cost() / 2 : s.cost(), s);
			}
			case "perk" -> {
				Perk k = Perk.byId(s.what());
				if (m.has(k) || sold.contains(k.id + p.getUUID())) return null;
				boolean solo = k == Perk.SECOND_WIND && g.players().size() == 1;
				return !power && !solo ? NO_POWER : new Prompt("perk", k.id, solo ? 500 : s.cost(), s);
			}
			case "upgrade" -> {
				GunSpec gun = Guns.of(p.getMainHandItem());
				return gun == null || m.gun(gun.id).upgraded ? null : new Prompt("upgrade", gun.id, (int) Guns.upgrade().cost, s);
			}
			case "power" -> {
				return power ? null : new Prompt("power", "", 0, s);
			}
			case "core" -> {
				if (!power) return NO_POWER;
				if (linkLeft > 0 || chargeLeft > 0) return null;
				return coolLeft > 0 ? new Prompt("core_cool", "", 0, null) : new Prompt(linked ? "core_go" : "core_link", "", 0, s);
			}
			case "pad" -> {
				return linkLeft > 0 ? new Prompt("pad", "", 0, s) : null;
			}
			case "trap", "turret" -> {
				if (!power) return NO_POWER;
				return traps.containsKey(s.id()) ? null : new Prompt(s.type(), s.what(), s.cost(), s);
			}
			case "lift" -> {
				if (!power) return NO_POWER;
				return liftLeft > 0 ? null : new Prompt("lift", s.what(), s.cost(), s);
			}
			case "part" -> {
				return parts.contains(s.what()) ? null : new Prompt("part", s.what(), 0, s);
			}
			case "altar" -> {
				if (bowsGiven.contains(p.getUUID())) return null;
				return parts.size() < ZmQuest.PARTS.size() ? new Prompt("altar_need", "", parts.size(), null) : new Prompt("altar", s.what(), s.cost(), s);
			}
			default -> {
				return null;
			}
		}
	}

	/** A right click: does what the prompt says. True when there was something to do here. */
	public boolean use(ServerPlayer p) {
		ZombieGame.Gamer m = g.gamer(p);
		if (m == null || m.ps.down || g.over()) return false;
		Prompt q = look(p, m);
		return q.target == null ? !q.kind.isEmpty() : act(p, m, q);
	}

	/** Uses a spot or a door by name, wherever the player stands (tests and pictures). */
	public boolean useNamed(ServerPlayer p, String id) {
		ZombieGame.Gamer m = g.gamer(p);
		for (KinoPlan.Door d : plan.doors) if (d.id().equals(id)) return !open.contains(id) && !d.power() && act(p, m, new Prompt("door", "", d.cost(), d));
		Prompt q = offer(spot(id), p, m);
		return q != null && q.target != null && act(p, m, q);
	}

	private boolean act(ServerPlayer p, ZombieGame.Gamer m, Prompt q) {
		switch (q.kind) {
			case "door_power" -> {
				return true;
			}
			case "door" -> {
				if (g.buy(p, q.cost)) openDoor((KinoPlan.Door) q.target);
			}
			case "window" -> {
				if (g.mayRepair(p)) ZmWindowBlock.repair(level, (BlockPos) q.target, p);
			}
			case "box" -> {
				if (g.buy(p, q.cost)) boxOpen(p, m);
			}
			case "take" -> boxTake(p, m);
			case "gun" -> {
				if (g.buy(p, q.cost)) {
					give(p, m, q.what);
					sound(p.position(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1f, 1.1f);
				}
			}
			case "ammo" -> {
				ZombieGun.GunState st = m.gun(q.what);
				GunSpec gun = Guns.byId(q.what);
				if (st.mag >= gun.magazine(st.upgraded) && st.reserve >= gun.reserve(st.upgraded)) return true;
				if (g.buy(p, q.cost)) {
					m.fill(p, gun);
					sound(p.position(), SoundEvents.CROSSBOW_LOADING_END.value(), 1f, 1f);
				}
			}
			case "perk" -> {
				if (g.buy(p, q.cost)) perk(p, m, Perk.byId(q.what));
			}
			case "upgrade" -> {
				if (g.buy(p, q.cost)) upgrade(p, m, Guns.byId(q.what));
			}
			case "power" -> powerOn();
			case "core_link" -> {
				linkLeft = 20 * 30;
				sound(world(spot("pad_stage").at()), SoundEvents.BEACON_ACTIVATE, 1f, 1.4f);
				feel(p, "zm_door", 0.6f);
			}
			case "pad" -> {
				linkLeft = 0;
				linked = true;
				Vec3 at = world(spot("pad_lobby").at()).add(0, 1, 0);
				sound(at, SoundEvents.BEACON_POWER_SELECT, 1.2f, 1.2f);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1, at.z, 80, 0.8, 1.2, 0.8, 0.3);
				for (ServerPlayer w : g.players()) feel(w, "zm_door", 0.8f);
			}
			case "core_go" -> {
				chargeLeft = 40;
				sound(world(spot("pad_stage").at()), SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.2f, 0.7f);
			}
			case "trap", "turret" -> {
				KinoPlan.Spot s = (KinoPlan.Spot) q.target;
				if (!g.buy(p, q.cost)) return true;
				boolean fire = s.what().equals("fire"), gun = s.type().equals("turret");
				traps.put(s.id(), new int[] {20 * (fire ? 45 : gun ? 30 : 25), 20 * 60});
				lever(s, true);
				sound(world(s.at()), SoundEvents.LEVER_CLICK, 1f, 0.6f);
				sound(world(s.at()), fire ? SoundEvents.FIRECHARGE_USE : SoundEvents.BEACON_ACTIVATE, 1f, 1.5f);
				feel(p, "zm_door", 0.5f);
			}
			case "lift" -> {
				if (!g.buy(p, q.cost)) return true;
				lift((KinoPlan.Spot) q.target);
			}
			case "part" -> {
				KinoPlan.Spot s = (KinoPlan.Spot) q.target;
				parts.add(s.what());
				level.setBlock(o.offset(s.at()), Blocks.AIR.defaultBlockState(), 2 | 16);
				Vec3 at = world(s.at()).add(0, 0.8, 0);
				sound(at, SoundEvents.ITEM_PICKUP, 1f, 0.8f);
				sound(at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.7f);
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 30, 0.3, 0.3, 0.3, 0.05);
				for (ServerPlayer w : g.players()) w.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.lanternring.zm_part", net.minecraft.network.chat.Component.translatable("message.lanternring.zm_part_" + s.what()), parts.size(), ZmQuest.PARTS.size()));
			}
			case "altar" -> {
				if (!g.buy(p, q.cost)) return true;
				bowsGiven.add(p.getUUID());
				ZmQuest.give(p);
				Vec3 at = world(((KinoPlan.Spot) q.target).at()).add(0, 1, 0);
				sound(at, SoundEvents.BLAZE_SHOOT, 1.2f, 0.6f);
				sound(at, SoundEvents.ANVIL_USE, 1f, 0.7f);
				level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.1);
				feel(p, "zm_perk", 1);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/* ---------------- lifts ---------------- */

	/** Ticks until a lift can run again. */
	private int liftLeft;
	/** Bow parts the team has found (shared by everyone in the game). */
	public final Set<String> parts = new HashSet<>();
	private final Set<UUID> bowsGiven = new HashSet<>();

	/** Everyone standing in the car rides with whoever called it: a few seconds of rumble, then out on the other floor. */
	private void lift(KinoPlan.Spot s) {
		KinoPlan.Spot to = spot(s.what());
		Vec3 from = world(s.at()), there = world(to.at()).add(to.face().getStepX() * 1.5, 0, to.face().getStepZ() * 1.5);
		liftLeft = 20 * 4;
		sound(from, SoundEvents.PISTON_EXTEND, 1.2f, 0.5f);
		sound(from, SoundEvents.CHAIN_PLACE, 1.2f, 0.6f);
		for (ServerPlayer w : g.players()) if (w.position().distanceTo(from.add(s.face().getStepX() * 1.5, 0, s.face().getStepZ() * 1.5)) < 2.8) {
			w.teleportTo(level, there.x, there.y, there.z, java.util.Set.of(), to.face().toYRot(), 0, true);
			feel(w, "zm_door", 0.7f);
		}
		sound(there, SoundEvents.ANVIL_LAND, 0.6f, 1.4f);
		sound(there, SoundEvents.NOTE_BLOCK_BELL.value(), 1f, 0.8f);
	}

	private void lever(KinoPlan.Spot s, boolean on) {
		BlockState b = level.getBlockState(o.offset(s.at()));
		if (b.hasProperty(LeverBlock.POWERED)) level.setBlock(o.offset(s.at()), b.setValue(LeverBlock.POWERED, on), 2 | 16);
	}

	/* ---------------- doors and power ---------------- */

	/** Opens a door: its blocks break loose in splinters, and the way through is read again. */
	public void openDoor(KinoPlan.Door d) {
		if (!open.add(d.id())) return;
		boolean steel = false;
		for (BlockPos c : d.cells()) {
			BlockPos at = o.offset(c);
			BlockState s = level.getBlockState(at);
			steel |= s.is(Blocks.IRON_BLOCK);
			if (s.isAir()) continue;
			Vec3 v = Vec3.atCenterOf(at);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), v.x, v.y, v.z, 22, 0.35, 0.35, 0.35, 0.12);
			level.sendParticles(ParticleTypes.CLOUD, v.x, v.y, v.z, 2, 0.3, 0.3, 0.3, 0.02);
			level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
		}
		Vec3 mid = world(d.mid());
		sound(mid, steel ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 1.2f, steel ? 0.6f : 0.8f);
		sound(mid, steel ? SoundEvents.CHAIN_BREAK : SoundEvents.WOOD_BREAK, 1.4f, 0.7f);
		sound(mid, SoundEvents.PISTON_EXTEND, 0.8f, 0.6f);
		for (ServerPlayer p : g.players()) {
			double far = p.position().distanceTo(mid);
			if (far < 20) feel(p, "zm_door", (float) (1 - far / 24));
		}
		field.scan();
	}

	/** The switch: the lamps wake outward, the curtain goes up, the theatre doors open, the machines light. */
	public void powerOn() {
		if (power) return;
		power = true;
		powerTick = ticks;
		lever(spot("power"), true);
		Vec3 at = world(spot("power").at());
		sound(at, SoundEvents.LEVER_CLICK, 1.5f, 0.5f);
		sound(at, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.2f, 0.7f);
		sound(at, SoundEvents.BEACON_ACTIVATE, 2f, 0.6f);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.5, at.z, 60, 0.4, 0.4, 0.4, 0.4);
		for (ServerPlayer p : g.players()) {
			feel(p, "zm_power", 1);
			g.title(p, "message.lanternring.zm_power", "message.lanternring.zm_power_sub");
		}
		for (KinoPlan.Door d : plan.doors) if (d.power() && !d.id().equals("curtain")) openDoor(d);
		open.add("curtain");
	}

	private static final int CURTAIN_LOW = -2, CURTAIN_HIGH = 8;

	private void tickPower() {
		if (powerTick < 0) return;
		int t = ticks - powerTick;
		Vec3 from = world(spot("power").at());
		boolean more = false;
		for (BlockPos c : plan.lamps) {
			BlockPos at = o.offset(c);
			int when = 1 + (int) (Vec3.atCenterOf(at).distanceTo(from) * 0.6);
			more |= when > t;
			if (when != t) continue;
			BlockState s = level.getBlockState(at);
			if (s.hasProperty(CopperBulbBlock.LIT)) {
				level.setBlock(at, s.setValue(CopperBulbBlock.LIT, true), 2 | 16);
				if (Math.floorMod(c.hashCode(), 3) == 0) level.playSound(null, at, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 1f, 1f);
			}
		}
		for (KinoProp p : props.values()) if (!p.lit() && p.position().distanceTo(from) * 0.6 <= t) p.lit(true);
		// The curtain goes up a row every four ticks.
		int row = CURTAIN_LOW + t / 4 - 1;
		if (t % 4 == 0 && row >= CURTAIN_LOW && row <= CURTAIN_HIGH && !plan.curtain.isEmpty()) {
			for (BlockPos c : plan.curtain) if (c.getY() == row) level.setBlock(o.offset(c), Blocks.AIR.defaultBlockState(), 2 | 16);
			Vec3 mid = world(door("curtain").mid());
			sound(mid, SoundEvents.WOOL_BREAK, 1.6f, 0.6f);
			sound(mid, SoundEvents.CHAIN_STEP, 1.2f, 0.8f);
			if (row == CURTAIN_HIGH || row == 1) field.scan();
		}
		if (!more && row > CURTAIN_HIGH) powerTick = -1;
	}

	/* ---------------- the mystery box ---------------- */

	private void boxTo(KinoPlan.Spot s) {
		if (box != null) {
			KinoProp old = props.get(box.id());
			if (old != null) old.state(KinoProp.AWAY);
			for (BlockPos c : ZmPlan.boxCells(box)) level.setBlock(o.offset(c), Blocks.AIR.defaultBlockState(), 2 | 16);
		}
		box = s;
		boxUses = 0;
		boxFor = null;
		for (BlockPos c : ZmPlan.boxCells(s)) level.setBlock(o.offset(c), Blocks.BARRIER.defaultBlockState(), 2 | 16);
		KinoProp now = props.get(s.id());
		if (now != null) now.state(KinoProp.SHUT);
	}

	/** Puts the box at a named spot (tests and pictures). */
	public void moveBox(String spot) {
		boxTo(spot(spot));
		field.scan();
	}

	private void boxOpen(ServerPlayer p, ZombieGame.Gamer m) {
		boxUses++;
		// From the fourth spin it may be its last here: then a zombie doll comes up laughing and the box flies off.
		double leave = boxUses < 4 ? 0 : boxUses < 9 ? 0.15 : boxUses < 13 ? 0.3 : 0.5;
		boxLeaves = g.rand.getAsDouble() < leave || nextSpinLeaves;
		nextSpinLeaves = false;
		Set<String> held = new HashSet<>();
		for (GunSpec s : Guns.all()) if (m.holds(p, s.id)) held.add(s.id);
		boxGives = boxLeaves ? "doll" : Guns.roll(g.rand, held).id;
		boxFor = p.getUUID();
		boxTicks = 0;
		KinoProp b = boxProp();
		b.what(boxGives);
		b.state(KinoProp.ROLL);
		sound(b.position(), SoundEvents.ENDER_CHEST_OPEN, 1.2f, 0.8f);
		feel(p, "zm_box", 0.6f);
	}

	/** Our own little rising tune, one chime a gun as they fly by. */
	private static final float[] TUNE = {0.6f, 0.75f, 0.9f, 0.75f, 1.0f, 0.9f, 1.2f, 1.0f, 1.35f, 1.2f, 1.5f, 1.35f, 1.8f};

	/** The tick of a spin at which the {@code n}th gun comes up: quick at first, slower and slower. */
	public static int flip(int n) {
		return (int) Math.round(2.2 * n + 0.21 * n * n);
	}

	private void tickBox() {
		KinoProp b = boxProp();
		if (b == null) return;
		if (boxLands > 0 && --boxLands == 0) {
			// It comes down on its next spot: heard through the rooms, felt beside it.
			Vec3 c = b.position();
			sound(c, SoundEvents.ANVIL_LAND, 2.2f, 0.6f);
			sound(c, SoundEvents.BEACON_POWER_SELECT, 2f, 1.5f);
			level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.1, c.z, 24, 0.9, 0.05, 0.5, 0.06);
			for (ServerPlayer p : g.players()) if (p.position().distanceTo(c) < 14) feel(p, "zm_box", 0.9f);
		}
		int st = b.state();
		if (st == KinoProp.AWAY || st == KinoProp.SHUT) return;
		boxTicks++;
		Vec3 at = b.position();
		switch (st) {
			case KinoProp.ROLL -> {
				for (int n = 0; flip(n) <= boxTicks; n++) if (flip(n) == boxTicks) {
					level.playSound(null, b.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.9f, TUNE[n % TUNE.length]);
					level.playSound(null, b.blockPosition(), SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.BLOCKS, 0.5f, 1.5f);
				}
				if (boxTicks % 4 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.8, at.z, 3, 0.5, 0.1, 0.2, 0.05);
				if (boxTicks < ROLL_TICKS) return;
				boxTicks = 0;
				b.state(KinoProp.OFFER);
				if (boxLeaves) {
					sound(at, SoundEvents.WITCH_CELEBRATE, 1.4f, 0.6f);
					sound(at, SoundEvents.ZOMBIE_VILLAGER_CURE, 0.4f, 1.8f);
				} else {
					sound(at, SoundEvents.PLAYER_LEVELUP, 0.8f, 1.5f);
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.5, at.z, 26, 0.5, 0.25, 0.2, 0.25);
				}
				ServerPlayer p = who(boxFor);
				if (p != null) feel(p, "zm_box", 1);
			}
			case KinoProp.OFFER -> {
				if (boxLeaves && boxTicks >= 50) {
					// The points come back, and the box goes.
					ServerPlayer p = who(boxFor);
					if (p != null) g.refund(p, box.cost());
					boxTicks = 0;
					b.state(KinoProp.LEAVING);
					sound(at, SoundEvents.ENDER_DRAGON_FLAP, 1f, 0.7f);
				} else if (boxTicks >= OFFER_TICKS) shut(b);
			}
			case KinoProp.SHUTTING -> {
				if (boxTicks >= SHUT_TICKS) b.state(KinoProp.SHUT);
			}
			case KinoProp.LEAVING -> {
				level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + boxTicks * boxTicks * 0.002, at.z, 2, 0.4, 0.1, 0.4, 0.02);
				if (boxTicks < LEAVE_TICKS) return;
				sound(at, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f, 0.8f);
				List<KinoPlan.Spot> to = spots("box");
				to.remove(box);
				boxTo(to.get((int) (g.rand.getAsDouble() * to.size()) % to.size()));
				boxLands = 10;
				field.scan();
			}
			default -> {
			}
		}
	}

	private void shut(KinoProp b) {
		boxTicks = 0;
		boxFor = null;
		b.state(KinoProp.SHUTTING);
		sound(b.position(), SoundEvents.ENDER_CHEST_CLOSE, 1.2f, 0.8f);
	}

	private void boxTake(ServerPlayer p, ZombieGame.Gamer m) {
		give(p, m, boxGives);
		sound(p.position(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1.2f, 1.2f);
		Vec3 at = boxProp().position();
		level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y + 1.5, at.z, 20, 0.3, 0.3, 0.3, 0.2);
		feel(p, "zm_box", 0.8f);
		shut(boxProp());
	}

	/** A gun into the hand: in the place of the one held when both (or with Third Arm all three) places are taken. */
	public void give(ServerPlayer p, ZombieGame.Gamer m, String id) {
		ItemStack fresh = Guns.stack(id);
		var inv = p.getInventory();
		int held = inv.getSelectedSlot(), guns = 0, last = -1, to = -1;
		for (int i = 0; i < inv.getContainerSize(); i++) if (Guns.of(inv.getItem(i)) != null) {
			guns++;
			last = i;
		}
		if (guns >= (m.has(Perk.THIRD_ARM) ? 3 : 2)) {
			to = Guns.of(inv.getItem(held)) != null ? held : last;
			m.drop(Guns.of(inv.getItem(to)).id);
		} else if (inv.getItem(held).isEmpty()) to = held;
		else {
			for (int i = 0; i < 9 && to < 0; i++) if (inv.getItem(i).isEmpty()) to = i;
			if (to < 0) {
				// No empty place in the hotbar: what is held moves into the pack (or drops, when that is full too).
				to = held;
				int free = inv.getFreeSlot();
				if (free >= 0) inv.setItem(free, inv.getItem(held));
				else level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, p.getX(), p.getY() + 1, p.getZ(), inv.getItem(held)));
			}
		}
		m.drop(id);
		inv.setItem(to, fresh);
		if (to < 9) {
			inv.setSelectedSlot(to);
			if (p.connection != null) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(to));
		}
		ZombieGun.anim(fresh, level, GunAnim.INSPECT, 50);
	}

	/* ---------------- machines ---------------- */

	private void perk(ServerPlayer p, ZombieGame.Gamer m, Perk k) {
		m.perks.add(k);
		if (k == Perk.THICK_HIDE) m.ps.hp = m.ps.maxHp = 250;
		sound(p.position(), SoundEvents.GENERIC_DRINK.value(), 1f, 0.9f);
		sound(p.position(), SoundEvents.BREWING_STAND_BREW, 1f, 1.2f);
		level.sendParticles(ParticleTypes.WITCH, p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.4, 0.5, 0.4, 0.1);
		feel(p, "zm_perk", 1);
		p.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("hud.lanternring.kino.got", net.minecraft.network.chat.Component.translatable("perk.lanternring." + k.id), net.minecraft.network.chat.Component.translatable("perk.lanternring." + k.id + ".does")));
	}

	private void upgrade(ServerPlayer p, ZombieGame.Gamer m, GunSpec gun) {
		m.gun(gun.id).upgraded = true;
		m.fill(p, gun);
		ItemStack s = p.getMainHandItem();
		s.set(ModComponents.UPGRADED, true);
		ZombieGun.anim(s, level, GunAnim.INSPECT, 64);
		Vec3 at = world(spot("upgrade").at());
		sound(at, SoundEvents.SMITHING_TABLE_USE, 1.2f, 0.7f);
		sound(at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.6f);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.2, at.z - 0.4, 80, 0.4, 0.4, 0.4, 0.15);
		feel(p, "zm_perk", 1);
	}

	/* ---------------- traps and turrets ---------------- */

	private void tickTraps() {
		for (var it = traps.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			int[] t = e.getValue();
			KinoPlan.Spot s = spot(e.getKey());
			if (t[0] <= 0) {
				if (--t[1] <= 0) it.remove();
				continue;
			}
			t[0]--;
			if (s.type().equals("turret")) turret(s, t[0]);
			else for (KinoPlan.Trap k : plan.traps) if (k.id().equals(s.what())) trap(k, t[0]);
			if (t[0] == 0) {
				lever(s, false);
				sound(world(s.at()), SoundEvents.BEACON_DEACTIVATE, 1f, 1.2f);
			}
		}
	}

	private void trap(KinoPlan.Trap k, int left) {
		AABB box = new AABB(Vec3.atLowerCornerOf(o.offset(k.from())), Vec3.atLowerCornerOf(o.offset(k.to()).offset(1, 1, 1)));
		Vec3 c = box.getCenter();
		boolean fire = k.kind().equals("fire");
		if (left % 2 == 0) {
			if (fire) {
				level.sendParticles(ParticleTypes.FLAME, c.x, box.minY + 0.4, c.z, 16, box.getXsize() / 4, 0.4, box.getZsize() / 4, 0.05);
				level.sendParticles(ParticleTypes.LAVA, c.x, box.minY + 0.2, c.z, 2, box.getXsize() / 4, 0.1, box.getZsize() / 4, 0);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, box.minY + 1.5, c.z, 4, box.getXsize() / 4, 0.5, box.getZsize() / 4, 0.02);
			} else level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 26, box.getXsize() / 4, box.getYsize() / 4, box.getZsize() / 4, 0.4);
		}
		if (left % 14 == 0) sound(c, fire ? SoundEvents.FIRE_AMBIENT : SoundEvents.BEE_LOOP, fire ? 1.6f : 0.7f, fire ? 0.8f : 0.5f);
		if (left % 5 != 0) return;
		for (Rotwalker z : new ArrayList<>(g.zombies())) if (z.getBoundingBox().intersects(box) && z.up()) {
			level.sendParticles(fire ? ParticleTypes.LAVA : ParticleTypes.ELECTRIC_SPARK, z.getX(), z.getY() + 1, z.getZ(), 12, 0.2, 0.5, 0.2, 0.2);
			g.kill(z, 0);
		}
		if (left % 20 == 0) for (ServerPlayer p : g.players()) if (p.getBoundingBox().intersects(box)) g.hurt(p, fire ? 25 : 50);
	}

	private void turret(KinoPlan.Spot s, int left) {
		KinoProp prop = props.get(s.id());
		Vec3 from = world(s.at()).add(0, 0.9, 0);
		Rotwalker best = null;
		double bd = 26;
		for (Rotwalker z : g.zombies()) {
			double d = z.position().distanceTo(from);
			if (d < bd && z.up() && level.clip(new ClipContext(from, z.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, z)).getType() == HitResult.Type.MISS) {
				bd = d;
				best = z;
			}
		}
		if (prop != null) prop.state(best == null || left <= 0 ? KinoProp.QUIET : KinoProp.FIRING);
		if (best == null) return;
		Vec3 to = best.position().add(0, 1.2, 0), d = to.subtract(from).normalize();
		if (prop != null) prop.turn((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90));
		if (left % 3 != 0) return;
		level.sendParticles(ParticleTypes.SMALL_FLAME, from.x + d.x * 0.9, from.y, from.z + d.z * 0.9, 1, 0.02, 0.02, 0.02, 0);
		level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 4, 0.15, 0.3, 0.15, 0.1);
		level.playSound(null, BlockPos.containing(from), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.35f, 2f);
		g.shot(best, null, "body", 60 + g.d.round * 25, false);
	}

	/* ---------------- the teleporter ---------------- */

	private void tickTeleporter() {
		if (!plan.hasSpot("pad_stage")) return;
		if (linkLeft > 0 && --linkLeft % 20 == 0) {
			Vec3 at = world(spot("pad_lobby").at()).add(0, 1, 0);
			sound(at, SoundEvents.NOTE_BLOCK_PLING.value(), 1.2f, linkLeft < 200 ? 1.8f : 1.2f);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.5, at.z, 12, 1, 0.5, 1, 0.1);
		}
		if (coolLeft > 0) coolLeft--;
		Vec3 c = world(spot("pad_stage").at()).add(0.5, 1, 0.5);
		if (linked && chargeLeft == 0 && ticks % 6 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + 1.5, c.z, 3, 1, 1, 1, 0.05);
		if (chargeLeft > 0) {
			chargeLeft--;
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + 1.2, c.z, 14, 1, 1.2, 1, 0.3);
			if (chargeLeft == 0) {
				linked = false;
				coolLeft = 20 * 60;
				for (ServerPlayer p : g.players()) if (p.position().distanceTo(c) < 3.2) {
					away.put(p.getUUID(), new int[] {20 * 30, 0});
					jump(p, world(plan.away()), 0);
				}
				for (Rotwalker z : new ArrayList<>(g.zombies())) if (z.position().distanceTo(c) < 3.2) g.kill(z, 0);
				level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 1, c.z, 40, 1, 1, 1, 0.2);
			}
		}
		for (var it = away.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			ServerPlayer p = who(e.getKey());
			int[] t = e.getValue();
			if (p == null) it.remove();
			else if (--t[0] <= 0) {
				if (t[1] == 0) {
					// On the way back: a few seconds in one of the four odd rooms.
					t[1] = 1;
					t[0] = 70;
					int k = (int) (g.rand.getAsDouble() * 4) % 4;
					jump(p, world(new BlockPos(-15 + k * 10, -16, -1)), 180);
				} else {
					it.remove();
					jump(p, world(new BlockPos(0, 0, 2)), 180);
				}
			}
		}
	}

	private void jump(ServerPlayer p, Vec3 to, float yaw) {
		sound(p.position(), SoundEvents.PLAYER_TELEPORT, 1f, 0.7f);
		p.teleportTo(level, to.x, to.y, to.z, Set.of(), yaw, 0, true);
		sound(to, SoundEvents.PLAYER_TELEPORT, 1f, 1.2f);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + 1, to.z, 60, 0.4, 0.8, 0.4, 0.2);
		feel(p, "zm_teleport", 1);
	}

	/* ---------------- no zombie is left behind ---------------- */

	/** A zombie that got nowhere for twelve seconds, or is very far off, comes in again nearer by. */
	private void tickStuck() {
		if (ticks % 20 != 0) return;
		// The theatre's dark corners are no place for the world's own monsters.
		for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, KinoMap.box(plan, o), e -> !(e instanceof Rotwalker))) m.discard();
		stuck.keySet().removeIf(Rotwalker::isRemoved);
		boolean anyone = away.size() < g.players().size();
		for (Rotwalker z : g.zombies()) {
			double[] s = stuck.computeIfAbsent(z, k -> new double[] {z.getX(), z.getY(), z.getZ(), 0});
			boolean still = z.position().distanceToSqr(s[0], s[1], s[2]) < 0.36 && !z.busy() && (!z.isInside() || walk(z.position()) > 5);
			boolean lost = z.isInside() && anyone && (walk(z.position()) > 75 || !KinoMap.box(plan, o).contains(z.position()));
			if (still || lost) s[3]++;
			else {
				s[3] = 0;
				s[0] = z.getX();
				s[1] = z.getY();
				s[2] = z.getZ();
			}
			if (s[3] < (lost ? 5 : 12) || !anyone) continue;
			s[3] = 0;
			if (stuckAt.size() < 40) stuckAt.add(z.zmName() + " at " + z.position().subtract(Vec3.atLowerCornerOf(o)) + (z.isInside() ? " inside" : " outside") + (lost ? " lost" : "") + " state " + z.state() + " ground " + z.onGround() + " walk " + Math.round(Math.min(999, walk(z.position()))));
			z.bringTo(spawn());
			if (lost) farOff++;
			else relocated++;
		}
	}

	/* ---------------- small things ---------------- */

	private ServerPlayer who(UUID id) {
		for (ServerPlayer p : g.players()) if (p.getUUID().equals(id)) return p;
		return null;
	}

	private void sound(Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.BLOCKS, volume, pitch);
	}

	public static void feel(ServerPlayer p, String kind, float strength) {
		if (p.connection != null && ServerPlayNetworking.canSend(p, ZmFeelPayload.TYPE)) ServerPlayNetworking.send(p, new ZmFeelPayload(kind, strength));
	}

	/** The theatre as it was, quiet, the box back on the balcony for show. */
	public void stop() {
		KinoMap.reset(level, plan, o);
		for (KinoProp p : props.values()) {
			p.lit(false);
			if (p.kind() == KinoProp.TURRET) p.state(KinoProp.QUIET);
			if (p.kind() == KinoProp.BOX) p.state(p.spot.equals(plan.showBox()) ? KinoProp.SHUT : KinoProp.AWAY);
		}
	}
}
