package com.sparky.lanternring.flight.slam;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.body.BodyHits;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.Wounds;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM (J, 16 Dec: "fly into a zombie close to the ground ... grab it and hold it out in front of me and be able to fly
 * into the ground at most angles and drag it forward creating like a trail of pushed over dirt ... even if its dead i still
 * have its body and it can react to every single block i hit ... in this mode i can fly through anything just not downward
 * unless maybe i go at a steep enough angle ... ill burrow them into the ground and if i stop their body is left in the
 * crater paralyzed for atleast a bit depending on the opponents strengths").
 * <p>
 * All of it runs here on the server, from where each flyer really is tick to tick (so it is the same for every player and
 * for a test's mock players): fly low and fast into a mob (or a body, or a player) and it is caught and held out in front of
 * you, head first. Its body ploughs whatever it meets by your speed against each block's hardness: soft and weak blocks are
 * thrown up and aside as falling chunks (the trail of pushed-up dirt), a tree or a wall is broken through, and every block
 * hits the body (blood, flinch, a thud, harm). Each broken block costs you speed. What will not give at your speed is a slam:
 * a pin, a crush, a splatter or the body breaking apart, by how fast you hit. Into the ground at a shallow angle you drag it
 * face down in a trench; steeper than the burrow angle you drive it into the ground. Stop, and it is left where it is,
 * paralysed by its strength. Your own box is cleared ahead of you, never below your feet. Every number is a setting
 * ({@link SlamSettings}).
 */
public final class FlySlam {
	private static final class Hold {
		ServerPlayer p;
		LivingEntity body;
		boolean hadNoGravity, hadNoAi, dragging;
		int ticks, slow, hurtCd, move;
		Vec3 centre;
		float lastSpeed;
	}

	private static final class Pin {
		LivingEntity body;
		long until;
		boolean hadNoGravity, hadNoAi;
		Vec3 at;
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Map<UUID, Vec3> LAST = new HashMap<>();
	private static final Map<LivingEntity, Pin> PINS = Collections.synchronizedMap(new IdentityHashMap<>());

	/** Counts for tests and the handover. */
	public static int grabs, chunks, crumbs, slams, burrows, releases, blockHits;
	public static int lastTier = -1;
	public static double lastBurrowDepth;

	private FlySlam() {
	}

	public static void register() {
		SlamNet.register();
		SlamSettings.load();
		ServerTickEvents.END_SERVER_TICK.register(FlySlam::tick);
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			HOLDS.clear();
			LAST.clear();
			PINS.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Hold h = HOLDS.get(handler.player.getUUID());
			if (h != null) release(h, SlamNet.PINNED, -1, false);
			LAST.remove(handler.player.getUUID());
		});
		CommandRegistrationCallback.EVENT.register((d, r, env) -> d.register(Commands.literal("flyslam")
				.executes(c -> list(c.getSource()))
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("name", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(SlamSettings.names(), b))
								.then(Commands.argument("value", StringArgumentType.word()).executes(c -> set(c.getSource(),
										StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "value"))))))
				.then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					SlamSettings.S = new SlamSettings();
					SlamSettings.save();
					c.getSource().sendSuccess(() -> Component.literal("Grab-fly: every number back to its start"), true);
					return 1;
				}))));
	}

	private static int list(CommandSourceStack s) {
		StringBuilder b = new StringBuilder("Grab-fly numbers (/flyslam set <name> <value>):");
		for (String n : SlamSettings.names()) b.append("\n ").append(n).append(" = ").append(SlamSettings.get(n));
		b.append("\n paralyseByMob = ").append(SlamSettings.S.paralyseByMob);
		s.sendSuccess(() -> Component.literal(b.toString()), false);
		return 1;
	}

	private static int set(CommandSourceStack s, String name, String value) {
		if (!SlamSettings.set(name, value)) {
			s.sendFailure(Component.literal("No number called " + name + " that takes " + value));
			return 0;
		}
		s.sendSuccess(() -> Component.literal("Grab-fly " + name + " = " + SlamSettings.get(name)), true);
		return 1;
	}

	/* ---------------- who may ---------------- */

	/** Flying with the ring (or in creative). */
	public static boolean flies(ServerPlayer p) {
		if (!SlamSettings.S.on || p.isSpectator() || !p.getAbilities().flying) return false;
		if (p.isCreative()) return true;
		ItemStack ring = RingFlight.findRing(p);
		return !ring.isEmpty() && PowerRingItem.getCharge(ring) > 0;
	}

	/** What {@code p} holds right now, or null (tests). */
	public static LivingEntity holding(ServerPlayer p) {
		Hold h = HOLDS.get(p.getUUID());
		return h == null ? null : h.body;
	}

	/** Whether {@code e} lies paralysed where it was left (tests). */
	public static boolean pinned(LivingEntity e) {
		return PINS.containsKey(e);
	}

	/** When {@code e} can move again, game time, or -1 (tests). */
	public static long pinnedUntil(LivingEntity e) {
		Pin pin = PINS.get(e);
		return pin == null ? -1 : pin.until;
	}

	private static boolean grabbable(ServerPlayer p, LivingEntity e) {
		if (e == p || e.isRemoved() || e instanceof EnderDragon || e.isSpectator()) return false;
		if (!e.isAlive() && !Corpses.is(e)) return false;
		if (e instanceof Player other) {
			if (!SlamSettings.S.grabPlayers || other.isCreative()) return false;
		} else if (!(e instanceof Mob)) return false;
		SlamNet.Held held = SlamNet.held(e);
		if (held != null && held.by() >= 0) return false;
		if (e.isPassengerOfSameVehicle(p) || e.hasPassenger(p)) return false;
		return MobTraits.weight(e) <= SlamSettings.S.heaviest;
	}

	/* ---------------- the tick ---------------- */

	static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Vec3 pos = p.position();
			Vec3 last = LAST.put(p.getUUID(), pos);
			Vec3 v = last == null ? Vec3.ZERO : pos.subtract(last);
			// A teleport is not a flight.
			if (v.lengthSqr() > 16) v = Vec3.ZERO;
			Hold h = HOLDS.get(p.getUUID());
			if (h != null) step(h, v);
			else if (flies(p)) tryGrab(p, v);
		}
		pins(server);
	}

	/** How high over the ground the feet are, up to {@code most} blocks; -1 past that. */
	private static double overGround(ServerLevel level, Vec3 feet, double most) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = 0; dy <= most + 1; dy++) {
			at.set(Mth.floor(feet.x), Mth.floor(feet.y) - dy, Mth.floor(feet.z));
			var shape = level.getBlockState(at).getCollisionShape(level, at);
			if (!shape.isEmpty()) {
				double h = feet.y - (at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y));
				return h <= most ? Math.max(0, h) : -1;
			}
		}
		return -1;
	}

	private static void tryGrab(ServerPlayer p, Vec3 v) {
		double speed = v.length();
		SlamSettings s = SlamSettings.S;
		if (speed < s.grabSpeed) return;
		ServerLevel level = p.level();
		if (overGround(level, p.position(), s.grabHeight) < 0) return;
		AABB sweep = p.getBoundingBox().expandTowards(v.scale(2)).inflate(s.grabReach * 0.5);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sweep, e -> grabbable(p, e))) {
			double d = e.distanceToSqr(p);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		if (best != null) grab(p, best, v);
	}

	/** Catches {@code e} and holds it out in front. Public for tests that set the moment up by hand. */
	public static void grab(ServerPlayer p, LivingEntity e, Vec3 v) {
		ServerLevel level = p.level();
		double speed = v.length();
		Pin pin = PINS.remove(e);
		Hold h = new Hold();
		h.p = p;
		h.body = e;
		h.hadNoGravity = pin != null ? pin.hadNoGravity : e.isNoGravity();
		h.hadNoAi = pin != null ? pin.hadNoAi : e instanceof Mob m && m.isNoAi();
		h.centre = e.position().add(0, e.getBbHeight() / 2, 0);
		e.stopRiding();
		e.ejectPassengers();
		e.setNoGravity(true);
		if (e instanceof Mob m) {
			m.setNoAi(true);
			m.getNavigation().stop();
		}
		HOLDS.put(p.getUUID(), h);
		long now = level.getGameTime();
		p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(e.getId(), SlamNet.GRAB, now, (int) (speed * 100)));
		e.setAttached(SlamNet.HELD_BY, new SlamNet.Held(p.getId(), SlamNet.HELD, now, 0, -1));
		h.move = SlamNet.GRAB;
		if (e.isAlive()) hurt(level, p, e, (float) (2 + speed * 4));
		Vec3 c = h.centre;
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2f, 0.7f);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.0f, 0.8f);
		if (e instanceof Mob m && e.isAlive()) m.playAmbientSound();
		SlamNet.send(level, new SlamNet.Fx(SlamNet.GRAB, p.getId(), e.getId(), c, (float) speed));
		bodyHit(level, e, c, v.lengthSqr() < 1e-6 ? p.getLookAngle() : v.normalize(), (float) (0.6 + speed));
		grabs++;
		WhatsNew.done(p, "flyslam.grab");
	}

	private static void hurt(ServerLevel level, ServerPlayer p, LivingEntity e, float amount) {
		if (!e.isAlive() || amount <= 0) return;
		e.setInvulnerableTime(0);
		e.hurtServer(level, level.damageSources().playerAttack(p), amount);
	}

	/** One tick of a held body. */
	private static void step(Hold h, Vec3 v) {
		ServerPlayer p = h.p;
		LivingEntity e = h.body;
		ServerLevel level = p.level();
		SlamSettings s = SlamSettings.S;
		if (p.isRemoved() || !p.isAlive() || e.isRemoved() || e.level() != level || !flies(p)) {
			release(h, SlamNet.PINNED, -1, false);
			return;
		}
		double speed = v.length();
		h.ticks++;
		if (h.hurtCd > 0) h.hurtCd--;
		h.slow = speed < s.stopSpeed ? h.slow + 1 : 0;
		if (h.slow >= s.stopTicks) {
			release(h, SlamNet.PINNED, -1, false);
			return;
		}
		Vec3 look = p.getLookAngle();
		Vec3 dir = speed > 0.05 ? v.scale(1 / speed) : look;
		Vec3 flat = new Vec3(dir.x, 0, dir.z);
		if (flat.lengthSqr() < 1e-4) flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
		double len = Math.max(e.getBbWidth(), e.getBbHeight() * 0.85), wide = e.getBbWidth(), thick = Math.max(0.35, Math.min(e.getBbHeight(), e.getBbWidth()) * 0.75);

		// Held out in front of the eyes, a little low, head first.
		Vec3 c = p.getEyePosition().add(look.scale(s.holdOut + len * 0.5)).add(0, -0.45, 0);
		double gy = groundTop(level, c, 3, 6);
		double angle = SlamMath.diveAngle(v.x, v.y, v.z);
		double bottom = c.y - thick / 2;
		if (!Double.isNaN(gy) && bottom < gy && h.ticks > 2 && SlamMath.burrows(angle, speed, s.burrowAngle, s.burrowSpeed)) {
			burrow(h, c, gy, speed, dir);
			return;
		}
		// The ground it drags along is read just ahead of the trench it is cutting (or it would sink a little deeper every
		// tick); a face higher than a block above its belly is a hill or a wall to plough through, not ground to ride up.
		double ahead = groundTop(level, c.add(flat.scale(len * 0.5 + 0.6)), 2, 4);
		if (Double.isNaN(ahead)) ahead = gy;
		boolean into = !Double.isNaN(ahead) && bottom < ahead && ahead - bottom < 1.0;
		h.dragging = into;
		if (into) c = new Vec3(c.x, Math.max(c.y, ahead - s.dragDepth + thick / 2), c.z);

		// Through whatever is between where it was and where it goes, half a block at a time.
		double budget = SlamMath.budget(speed, s.breakPower);
		double[] spent = {0};
		int[] hits = {0};
		int[] thrown = {0};
		Vec3 from = h.centre == null ? c : h.centre;
		int steps = Math.max(1, (int) Math.ceil(from.distanceTo(c) / 0.5));
		for (int i = 1; i <= steps; i++) {
			Vec3 q = from.lerp(c, i / (double) steps);
			AABB box = lying(q, flat, len, wide, thick);
			BlockPos wall = carve(level, h, box, flat, speed, budget, spent, hits, thrown, Double.NEGATIVE_INFINITY);
			if (wall != null) {
				Vec3 at = i == 1 ? from : from.lerp(c, (i - 1) / (double) steps);
				place(e, at, flat);
				h.centre = at;
				slam(h, at, wall, speed, dir);
				return;
			}
		}
		// Your own way ahead is cleared too, never below your feet.
		if (speed > 0.2) {
			AABB own = p.getBoundingBox().move(v.scale(1.5)).expandTowards(v);
			double floor = Math.floor(p.getY() + 0.01);
			carve(level, h, own, flat, speed, budget * 2, spent, hits, thrown, floor);
		}
		place(e, c, flat);
		h.centre = c;

		if (spent[0] > 0) {
			// Every block it went through cost you some of your speed.
			double keep = Mth.clamp(1 - spent[0] * s.blockDrag, 0.3, 1);
			if (keep < 0.999) push(p, v.scale(keep));
			if (e.isAlive()) hurt(level, p, e, (float) (s.blockHurt * speed * spent[0] * 0.5));
			if (h.hurtCd == 0) {
				bodyHit(level, e, c, dir, (float) Math.min(2.2, 0.4 + spent[0] * 0.3));
				h.hurtCd = 3;
			}
			level.playSound(null, c.x, c.y, c.z, speed > 0.8 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL, SoundSource.PLAYERS, (float) Math.min(1.4, 0.5 + speed), 0.6f + level.getRandom().nextFloat() * 0.2f);
			SlamNet.send(level, new SlamNet.Fx(SlamNet.Fx.BLOCK, p.getId(), e.getId(), c, (float) spent[0]));
			blockHits += hits[0];
		} else if (e.isAlive() && e instanceof Mob m && h.ticks % 28 == 0) {
			// It fights you while it can.
			m.playAmbientSound();
		}
		int move = h.dragging ? SlamNet.DRAG : h.ticks < 6 ? SlamNet.GRAB : SlamNet.HOLD;
		if (move != h.move || Math.abs(speed - h.lastSpeed) > 0.15) {
			long now = level.getGameTime();
			SlamNet.Holder was = SlamNet.holder(p);
			p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(e.getId(), move, move != h.move || was == null ? now : was.since(), (int) (speed * 100)));
			if (move != h.move && (move == SlamNet.DRAG || h.move == SlamNet.DRAG))
				e.setAttached(SlamNet.HELD_BY, new SlamNet.Held(p.getId(), move == SlamNet.DRAG ? SlamNet.DRAGGED : SlamNet.HELD, now, 0, -1));
			if (move == SlamNet.DRAG && h.move != SlamNet.DRAG) WhatsNew.done(p, "flyslam.drag");
			h.move = move;
			h.lastSpeed = (float) speed;
		}
	}

	/** The room a body lying along {@code flat} takes, about its middle {@code c}. */
	static AABB lying(Vec3 c, Vec3 flat, double len, double wide, double thick) {
		double hx = Math.abs(flat.x) * len / 2 + Math.abs(flat.z) * wide / 2, hz = Math.abs(flat.z) * len / 2 + Math.abs(flat.x) * wide / 2;
		return new AABB(c.x - hx, c.y - thick / 2, c.z - hz, c.x + hx, c.y + thick / 2, c.z + hz);
	}

	/** The top of the ground in the column under {@code c}, looked for from {@code up} above to {@code down} below; NaN with none. */
	private static double groundTop(ServerLevel level, Vec3 c, int up, int down) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int x = Mth.floor(c.x), z = Mth.floor(c.z), y0 = Mth.floor(c.y);
		for (int y = y0 + up; y >= y0 - down; y--) {
			at.set(x, y, z);
			BlockState st = level.getBlockState(at);
			var shape = st.getCollisionShape(level, at);
			if (shape.isEmpty() || !st.getFluidState().isEmpty()) continue;
			at.set(x, y + 1, z);
			if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
			return y + shape.max(net.minecraft.core.Direction.Axis.Y);
		}
		return Double.NaN;
	}

	/** Puts the body's middle at {@code c}, head along {@code flat}. */
	private static void place(LivingEntity e, Vec3 c, Vec3 flat) {
		double x = c.x, y = c.y - e.getBbHeight() / 2, z = c.z;
		float yaw = (float) Math.toDegrees(Math.atan2(-flat.x, flat.z));
		if (e instanceof ServerPlayer other) {
			other.teleportTo(x, y, z);
		} else {
			// A body that died in your hands is weightless there too (BODIES gives a new body its weight back).
			e.setNoGravity(true);
			e.setPos(x, y, z);
			e.setYRot(yaw);
			e.yBodyRot = yaw;
			e.setYHeadRot(yaw);
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.resetFallDistance();
	}

	/** Sets a flyer's own speed (their client moves them). */
	private static void push(ServerPlayer p, Vec3 v) {
		p.setDeltaMovement(v);
		try {
			if (p.connection != null) p.connection.send(new ClientboundSetEntityMotionPacket(p.getId(), v));
		} catch (RuntimeException ignored) {
			// A test's mock player has no real connection.
		}
	}

	/**
	 * Breaks the blocks in {@code box} that this tick's speed can still break (soft ones thrown up and aside as chunks,
	 * plants and leaves crumbled), adding their cost to {@code spent}. Returns the first block that will not give, or null.
	 * Nothing below {@code floor} is touched.
	 */
	private static BlockPos carve(ServerLevel level, Hold h, AABB box, Vec3 flat, double speed, double budget, double[] spent, int[] hits, int[] thrown, double floor) {
		BlockPos wall = null;
		int x0 = Mth.floor(box.minX), x1 = Mth.floor(box.maxX - 1e-6), y0 = Math.max(Mth.floor(box.minY), floor == Double.NEGATIVE_INFINITY ? Integer.MIN_VALUE : (int) floor),
				y1 = Mth.floor(box.maxY - 1e-6), z0 = Mth.floor(box.minZ), z1 = Mth.floor(box.maxZ - 1e-6);
		for (int y = y1; y >= y0; y--) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			BlockPos pos = new BlockPos(x, y, z);
			BlockState st = level.getBlockState(pos);
			if (st.isAir() || !st.getFluidState().isEmpty() && st.getCollisionShape(level, pos).isEmpty()) continue;
			boolean solid = !st.getCollisionShape(level, pos).isEmpty();
			boolean leafy = st.is(net.minecraft.tags.BlockTags.LEAVES);
			if (!solid && !leafy && !st.canBeReplaced()) continue;
			float hard = st.getDestroySpeed(level, pos);
			if (hard < 0 || st.hasBlockEntity()) {
				if (wall == null && solid) wall = pos;
				continue;
			}
			double cost = solid ? SlamMath.cost(hard) : 0.05;
			if (spent[0] + cost > budget) {
				if (wall == null && solid) wall = pos;
				continue;
			}
			spent[0] += cost;
			if (solid) hits[0]++;
			if (solid && thrown[0] < SlamSettings.S.chunksPerTick && st.isCollisionShapeFullBlock(level, pos)) {
				thrown[0]++;
				fling(level, pos, st, flat, speed, 1);
			} else {
				crumble(level, pos, st);
			}
		}
		return wall;
	}

	/** A block thrown up and aside as a falling chunk: the pushed-up trail. */
	private static void fling(ServerLevel level, BlockPos pos, BlockState st, Vec3 flat, double speed, double out) {
		RandomSource r = level.getRandom();
		FallingBlockEntity f = FallingBlockEntity.fall(level, pos, st);
		f.disableDrop();
		Vec3 side = new Vec3(-flat.z, 0, flat.x).scale((r.nextBoolean() ? 1 : -1) * (0.15 + r.nextDouble() * 0.25) * out);
		double ahead = speed * SlamSettings.S.chunkThrow * (0.4 + r.nextDouble() * 0.6);
		f.setDeltaMovement(flat.scale(ahead).add(side).add(0, 0.25 + r.nextDouble() * 0.3 + Math.min(0.3, speed * 0.15), 0));
		f.needsSync = true;
		chunks++;
	}

	private static void crumble(ServerLevel level, BlockPos pos, BlockState st) {
		level.destroyBlock(pos, false);
		crumbs++;
	}

	/** Blood, a flinch and the round's way for everyone near: the body's own BodyHit. */
	private static void bodyHit(ServerLevel level, LivingEntity e, Vec3 at, Vec3 dir, float power) {
		boolean bleeds = Creatures.of(e).bleeds();
		Wounds w = Wounds.of(e);
		WoundNet.around(level, at, 80, new WoundNet.BodyHit(e.getId(), BodyPart.CHEST.ordinal(), at, dir, w.head, w.head, 0, bleeds ? WoundNet.BLEEDS : 0, power, 0));
		if (bleeds) level.sendParticles(new DustParticleOptions(0x8A1512, 1.4f), at.x, at.y, at.z, (int) (4 + power * 6), 0.25, 0.2, 0.25, 0);
	}

	/** Into something that will not give: pin, crush, splatter or break the body on it, and you come off it. */
	private static void slam(Hold h, Vec3 at, BlockPos wall, double speed, Vec3 dir) {
		ServerPlayer p = h.p;
		LivingEntity e = h.body;
		ServerLevel level = p.level();
		SlamSettings s = SlamSettings.S;
		int tier = SlamMath.tier(speed, s.crushSpeed, s.splatterSpeed, s.breakSpeed);
		double[] harm = {s.pinHurt, s.crushHurt, s.splatterHurt, s.breakHurt};
		BlockState ws = level.getBlockState(wall);
		// The surface gives a little round where it went in, more the harder you hit.
		if (tier >= SlamMath.CRUSH) {
			int r = tier;
			int[] thrown = {0};
			for (BlockPos q : BlockPos.betweenClosed(wall.offset(-r, -r, -r), wall.offset(r, r, r))) {
				if (q.distSqr(wall) > r * r + 0.5) continue;
				BlockState st = level.getBlockState(q);
				float hard = st.getDestroySpeed(level, q);
				if (st.isAir() || hard < 0 || hard > 3 || st.hasBlockEntity() || !st.getFluidState().isEmpty()) continue;
				if (thrown[0]++ < s.chunksPerTick && st.isCollisionShapeFullBlock(level, q)) fling(level, q.immutable(), st, dir.reverse().multiply(1, 0, 1).normalize(), speed * 0.6, 1.5);
				else crumble(level, q.immutable(), st);
			}
		}
		boolean bleeds = Creatures.of(e).bleeds();
		if (tier >= SlamMath.SPLATTER && !(e instanceof Player)) {
			// Limbs come off it on the wall.
			Wounds w = Wounds.of(e).copy();
			int offWas = w.off;
			var parts = BodyMap.parts(e).keySet();
			BodyPart[] arms = {BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_ARM_RIGHT, BodyPart.UPPER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT};
			int n = tier == SlamMath.BREAK ? 3 : 1;
			RandomSource r = level.getRandom();
			for (int i = 0; i < n; i++) {
				BodyPart b = arms[r.nextInt(arms.length)];
				if (parts.contains(b)) BodyHits.limbOff(w, b, false);
			}
			if (tier == SlamMath.BREAK && parts.contains(BodyPart.FOREHEAD) && r.nextBoolean()) BodyHits.headOff(w);
			Wounds.put(e, w);
			WoundNet.around(level, at, 80, new WoundNet.BodyHit(e.getId(), BodyPart.CHEST.ordinal(), at, dir, w.head, w.head, w.off & ~offWas,
					(bleeds ? WoundNet.BLEEDS : 0) | (tier == SlamMath.BREAK ? WoundNet.KILLED : 0), (float) (2 + tier), 0));
		} else {
			bodyHit(level, e, at, dir, (float) (1.2 + tier * 0.6));
		}
		hurt(level, p, e, (float) harm[tier]);
		if (bleeds) level.sendParticles(new DustParticleOptions(0x8A1512, 2.2f), at.x, at.y, at.z, 20 + 25 * tier, 0.4 + 0.2 * tier, 0.4, 0.4 + 0.2 * tier, 0);
		if (!ws.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ws), at.x, at.y, at.z, 40, 0.6, 0.6, 0.6, 0.3);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 20, 0.4, 0.4, 0.4, 0.4);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.8f, 0.7f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.4f, 0.55f);
		if (tier >= SlamMath.SPLATTER) level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.PLAYERS, 1.5f, 0.5f);
		// You come off it.
		Vec3 back = dir.reverse().scale(Math.min(0.6, speed * 0.3)).add(0, 0.25, 0);
		push(p, back);
		SlamNet.send(level, new SlamNet.Fx(SlamNet.SLAM, p.getId(), e.getId(), at, (float) (speed * (1 + tier))));
		slams++;
		lastTier = tier;
		p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(e.getId(), SlamNet.SLAM, level.getGameTime(), (int) (speed * 100)));
		WhatsNew.done(p, "flyslam.slam");
		release(h, SlamNet.PINNED, tier, true);
	}

	/** Steep and fast into the ground: the body is driven in, the ground thrown out round it, and you come up off it. */
	private static void burrow(Hold h, Vec3 c, double gy, double speed, Vec3 dir) {
		ServerPlayer p = h.p;
		LivingEntity e = h.body;
		ServerLevel level = p.level();
		SlamSettings s = SlamSettings.S;
		double want = SlamMath.burrowDepth(speed, s.burrowDepth, s.burrowMost);
		// Sunk to the neck, head out, unless you came down at breaking speed: then it goes all the way under.
		if (speed < s.breakSpeed) want = Math.min(want, Math.max(0.6, e.getBbHeight() - 0.35));
		double half = Math.max(0.3, e.getBbWidth() / 2);
		int x0 = Mth.floor(c.x - half), x1 = Mth.floor(c.x + half - 1e-6), z0 = Mth.floor(c.z - half), z1 = Mth.floor(c.z + half - 1e-6);
		int top = Mth.floor(gy - 1e-6);
		int[] thrown = {0};
		Vec3 flat = new Vec3(dir.x, 0, dir.z);
		flat = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
		double depth = 0;
		// Down layer by layer until it is as deep as the speed takes it or meets what will not give.
		layers:
		for (int y = top; y > top - Math.ceil(want) - 1 && gy - y < want + 1; y--) {
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				BlockPos q = new BlockPos(x, y, z);
				BlockState st = level.getBlockState(q);
				if (!st.isAir() && (st.getDestroySpeed(level, q) < 0 || st.hasBlockEntity())) break layers;
			}
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				BlockPos q = new BlockPos(x, y, z);
				BlockState st = level.getBlockState(q);
				if (st.isAir()) continue;
				if (thrown[0]++ < s.chunksPerTick * 2 && st.isCollisionShapeFullBlock(level, q)) {
					Vec3 out = new Vec3(level.getRandom().nextDouble() - 0.5, 0, level.getRandom().nextDouble() - 0.5);
					fling(level, q, st, out.lengthSqr() < 1e-4 ? flat : out.normalize(), speed * 0.8, 1.6);
				} else crumble(level, q, st);
			}
			depth = Math.min(want, gy - y);
		}
		// The crater's lip: the top layer round the hole goes up and out.
		int ring = 1 + (int) Math.min(2, speed);
		BlockPos mid = BlockPos.containing(c.x, top, c.z);
		for (int dx = -ring - 1; dx <= ring + 1; dx++) for (int dz = -ring - 1; dz <= ring + 1; dz++) {
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d < 0.9 || d > ring + 0.5) continue;
			BlockPos q = mid.offset(dx, 0, dz);
			BlockState st = level.getBlockState(q);
			float hard = st.getDestroySpeed(level, q);
			if (st.isAir() || hard < 0 || hard > 2.5 || st.hasBlockEntity() || !level.getBlockState(q.above()).isAir()) continue;
			if (thrown[0]++ < s.chunksPerTick * 4 && st.isCollisionShapeFullBlock(level, q)) fling(level, q, st, new Vec3(dx / d, 0, dz / d), speed * 0.7, 0.6);
			else crumble(level, q, st);
		}
		depth = Math.max(0.5, depth);
		lastBurrowDepth = depth;
		Vec3 feet = new Vec3(c.x, gy - depth, c.z);
		if (e instanceof ServerPlayer other) other.teleportTo(feet.x, feet.y, feet.z);
		else e.setPos(feet.x, feet.y, feet.z);
		e.setDeltaMovement(Vec3.ZERO);
		h.centre = feet.add(0, e.getBbHeight() / 2, 0);
		int tier = SlamMath.tier(speed, s.crushSpeed, s.splatterSpeed, s.breakSpeed);
		hurt(level, p, e, (float) (s.crushHurt * 0.5 + speed * 4));
		Vec3 at = new Vec3(c.x, gy, c.z);
		bodyHit(level, e, at, new Vec3(0, -1, 0), (float) (1.5 + speed));
		BlockState ground = level.getBlockState(mid.below((int) Math.ceil(depth)));
		if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 80, 1.4, 0.3, 1.4, 0.35);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 2.0f, 0.55f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8f, 0.7f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.6f, 0.6f);
		// You come up off it.
		push(p, new Vec3(dir.x * 0.25, 0.65, dir.z * 0.25));
		SlamNet.send(level, new SlamNet.Fx(SlamNet.BURROW, p.getId(), e.getId(), at, (float) (speed * 2.2)));
		burrows++;
		p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(e.getId(), SlamNet.BURROW, level.getGameTime(), (int) (speed * 100)));
		WhatsNew.done(p, "flyslam.burrow");
		release(h, SlamNet.BURIED, tier, true);
	}

	/**
	 * Lets go. In the ground or on a wall the body stays where it is, paralysed by its strength ({@code pose}, {@code tier});
	 * let go in the air it drops, still going your way.
	 */
	private static void release(Hold h, int pose, int tier, boolean struck) {
		HOLDS.remove(h.p.getUUID());
		LivingEntity e = h.body;
		ServerPlayer p = h.p;
		releases++;
		long now = p.level().getGameTime();
		if (!struck) p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(-1, SlamNet.DROP, now, 0));
		else {
			SlamNet.Holder was = SlamNet.holder(p);
			// The slam or dive pose plays out, then the hands come back.
			p.setAttached(SlamNet.HOLDER, new SlamNet.Holder(-1, was == null ? SlamNet.DROP : was.move(), now, was == null ? 0 : was.speed()));
		}
		if (e.isRemoved()) return;
		boolean stays = struck || h.dragging;
		if (!stays) {
			e.setNoGravity(h.hadNoGravity);
			if (e instanceof Mob m) m.setNoAi(h.hadNoAi);
			Vec3 last = LAST.get(p.getUUID());
			e.setDeltaMovement(last == null ? Vec3.ZERO : p.position().subtract(last).scale(0.8));
			e.needsSync = true;
			e.removeAttached(SlamNet.HELD_BY);
			if (!p.isRemoved()) SlamNet.send(p.level(), new SlamNet.Fx(SlamNet.DROP, p.getId(), e.getId(), e.position(), 0.3f));
			return;
		}
		if (!struck) pose = SlamNet.PINNED;
		SlamSettings s = SlamSettings.S;
		String kind = e instanceof Player ? "minecraft:player" : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
		int ticks = SlamMath.paralyse(s.paralyse, e.getMaxHealth(), s.paralyseByMob.getOrDefault(kind, 1.0), Math.max(0, tier), s.paralyseTier);
		Pin pin = new Pin();
		pin.body = e;
		pin.until = now + Math.max(10, ticks);
		pin.hadNoGravity = h.hadNoGravity;
		pin.hadNoAi = h.hadNoAi;
		pin.at = e.position();
		PINS.put(e, pin);
		e.setAttached(SlamNet.HELD_BY, new SlamNet.Held(-1, pose, now, pin.until, tier));
		if (e instanceof Mob m) m.setNoAi(true);
		if (e instanceof ServerPlayer other) {
			int left = (int) (pin.until - now);
			other.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, left, 9, false, false));
			other.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, left, 4, false, false));
			other.addEffect(new MobEffectInstance(MobEffects.NAUSEA, Math.min(left, 80), 0, false, false));
			other.getAbilities().flying = false;
			other.onUpdateAbilities();
		}
		if (!struck) {
			Vec3 at = e.position();
			p.level().playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.2f, 0.6f);
			SlamNet.send(p.level(), new SlamNet.Fx(SlamNet.DROP, p.getId(), e.getId(), at, 0.8f));
		}
		WhatsNew.done(p, "flyslam.pin");
	}

	/** Bodies left in the ground lie still until their time is up, then get their minds and their weight back. */
	private static void pins(MinecraftServer server) {
		List<Pin> all;
		synchronized (PINS) {
			all = new ArrayList<>(PINS.values());
		}
		for (Pin pin : all) {
			LivingEntity e = pin.body;
			if (e.isRemoved()) {
				PINS.remove(e);
				continue;
			}
			long now = e.level().getGameTime();
			if (now >= pin.until) {
				PINS.remove(e);
				e.setNoGravity(pin.hadNoGravity);
				if (e instanceof Mob m) m.setNoAi(pin.hadNoAi);
				e.removeAttached(SlamNet.HELD_BY);
				if (e.isAlive() && e.level() instanceof ServerLevel level) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 0.8f, 0.8f);
				continue;
			}
			// It stays where it was left.
			if (!(e instanceof ServerPlayer)) {
				Vec3 d = e.getDeltaMovement();
				e.setDeltaMovement(0, Math.min(0, d.y), 0);
				if (e.isNoGravity() && e.position().distanceToSqr(pin.at) > 0.01) e.setPos(pin.at.x, pin.at.y, pin.at.z);
			}
		}
	}

	/** Tests: forget every hold and pin. */
	public static void clearForTest() {
		HOLDS.clear();
		PINS.clear();
	}

	/** Tests: the speed a player moved last tick as this side saw it. */
	public static Vec3 lastPosition(ServerPlayer p) {
		return LAST.get(p.getUUID());
	}

	/** Every body held right now (tests, the client draws its own). */
	public static Map<UUID, LivingEntity> held() {
		Map<UUID, LivingEntity> out = new HashMap<>();
		for (Iterator<Map.Entry<UUID, Hold>> it = HOLDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Hold> en = it.next();
			out.put(en.getKey(), en.getValue().body);
		}
		return out;
	}
}
