package com.sparky.lanternring.zombies;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEMOD: the round mode's zombie, our own (no other game's names or looks): a blocky textured cube figure
 * (RotwalkerRenderer; the modelling round's six takes replace its model and texture). Every one walks at its own speed,
 * rolled by {@link ZombieRules#rollZombie} when it spawns: shamble, walk, run, sprint (and crawl once both legs are shot
 * off), at exactly that many blocks a second (its own {@link #travel}, not the vanilla speed curve), with its tier's clip.
 *
 * <p>Its life: rises out of the ground ({@code zombie.rise_s}), goes to its window and tears a board off every
 * {@code barricade.tear_every} s, climbs through once none are left, then chases the nearest player of its game and swipes
 * within {@code zombie.reach} every {@code zombie.swipe_every} s. Its health and legs are the rules' {@link ZombieRules.Body},
 * in the round's numbers (vanilla health only keeps it alive until the rules say it died). Not saved: a zombie belongs to a
 * game, and a world loaded later has no game for it.
 */
public class Rotwalker extends Monster {
	public static final int RISE = 0, WALK = 1, TEAR = 2, CLIMB = 3, SWIPE = 4, IDLE = 5;
	private static final EntityDataAccessor<Integer> TIER = SynchedEntityData.defineId(Rotwalker.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Rotwalker.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(Rotwalker.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Rotwalker.class, EntityDataSerializers.INT);
	/** 🧟 KINO: which of J's four zombie models it is (0 the Cinder he rated 8, 1 to 3 its mixes). */
	private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Rotwalker.class, EntityDataSerializers.INT);
	/** 🧟 KINO: ticks a killed one lies before it is gone (the death clips are longer than vanilla's fall). */
	public static final int DEATH_TICKS = 44;

	/* ---- server side, set by its game ---- */
	ZombieGame game;
	String name = "";
	String tier = "walk", clip = "zm_walk_a";
	/** Blocks a second, exact. */
	public double speed = 1.6;
	ZombieRules.Body body;
	int round = 1;
	boolean idle;
	BlockPos window;
	Vec3 outside;
	boolean inside = true;
	int riseLeft, swipeCd, tearTimer;
	public double lastDamage = Double.NaN;
	/** Test clocks: the game tick it started moving and the one it first got within reach. */
	int startedMoving = -1, arrived = -1;
	private final ArrayDeque<Double> steps = new ArrayDeque<>();
	/** For never_float: ticks off the ground and not falling. */
	int hangTicks;
	private Vec3 goal;
	private boolean goalDirect;
	private int repath;
	public int actionTicks;
	/** Client: the last action counter seen and the tick it changed (RotwalkerRenderer plays the move from there). */
	public int seenAction, actionAt = -1;

	/* 🩸 BULLETWOUND: the move it is drawn (and hit) in, and what its wounds do to it right now. */
	private final RotwalkerMoves moves = new RotwalkerMoves();
	private int staggerTicks, slowTicks;
	private int fell = -99;

	public RotwalkerMoves moves() {
		return moves;
	}

	public com.sparky.lanternring.wound.Rig rig() {
		return com.sparky.lanternring.wound.Rig.get(RotwalkerMoves.model(this));
	}

	/** The tick it went down to a crawl (its fall plays from there). */
	public int fellAt() {
		return fell;
	}

	@Override
	public void tick() {
		int was = fell == -99 && !crawling() ? 0 : 1;
		super.tick();
		if (was == 0 && crawling()) fell = tickCount;
		moves.tick(this);
	}

	/** A hit that stops it: it stands and sways, pushed a little along the shot. */
	public void stagger(int ticks, Vec3 dir) {
		if (riseLeft > 0) return;
		staggerTicks = Math.max(staggerTicks, ticks);
		if (level() instanceof ServerLevel) move(MoverType.SELF, new Vec3(dir.x * 0.18, 0, dir.z * 0.18));
	}

	public void slow(int ticks) {
		slowTicks = Math.max(slowTicks, ticks);
	}

	/** Its knee is gone or both its sides: down it goes, and drags itself from here on. */
	public void fall() {
		if (game == null || crawling()) return;
		if (body != null) body.crawling = true;
		loseLegs();
	}

	/** Blocks a second it makes right now, under its wounds. */
	public double speedNow() {
		if (staggerTicks > 0) return 0;
		com.sparky.lanternring.wound.Wounds w = com.sparky.lanternring.wound.Wounds.of(this);
		double s = crawling() ? w.dentL > 0 && w.dentR > 0 ? 0.7 : 1 : w.speed();
		return speed * s * (slowTicks > 0 ? 0.6 : 1);
	}

	public Rotwalker(EntityType<? extends Rotwalker> type, Level level) {
		super(type, level);
		xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 20)
				.add(Attributes.MOVEMENT_SPEED, 0.25)
				.add(Attributes.FOLLOW_RANGE, 96)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(TIER, 2);
		builder.define(STATE, RISE);
		builder.define(VARIANT, 0);
		builder.define(ACTION, 0);
		builder.define(LOOK, 0);
	}

	@Override
	protected void registerGoals() {
		/* Its game drives it (customServerAiStep); no vanilla goals. */
	}

	/* ---- what the client draws ---- */

	/** 0 crawl, 1 shamble, 2 walk, 3 run, 4 sprint, 5 super-sprint. */
	public int tierIndex() {
		return entityData.get(TIER);
	}

	public int state() {
		return entityData.get(STATE);
	}

	/** Its clip variant (a, b, c) inside the tier. */
	public int variant() {
		return entityData.get(VARIANT);
	}

	/** Counts up on every swipe or torn board, so the client plays the move once each time. */
	public int action() {
		return entityData.get(ACTION);
	}

	public int look() {
		return entityData.get(LOOK);
	}

	/** Half of them the Cinder, the rest its mixes. */
	protected void look(double r) {
		entityData.set(LOOK, r < 0.5 ? 0 : r < 0.7 ? 1 : r < 0.85 ? 2 : 3);
	}

	/** Out of the ground and alive. */
	public boolean up() {
		return riseLeft == 0 && isAlive();
	}

	/** Standing still for a reason: rising, at a window's boards, swiping, waiting. */
	public boolean busy() {
		return riseLeft > 0 || idle || state() == TEAR || state() == SWIPE || state() == IDLE;
	}

	public boolean isInside() {
		return inside;
	}

	/** 🧟 KINO: comes (again) by this way in: outside its window, or straight out of the floor or off a roof. */
	public void bringTo(com.sparky.lanternring.zombies.kino.KinoGame.Spawn s) {
		window = s.window();
		outside = s.outside();
		inside = s.window() == null;
		goal = null;
		goalDirect = false;
		tearTimer = 0;
		riseLeft = (int) Math.round(game.n.zombie.rise_s * 20);
		Vec3 at = s.at();
		if (s.window() != null) at = at.add(outside.z * (random.nextDouble() - 0.5) * 1.4, 0, outside.x * (random.nextDouble() - 0.5) * 1.4);
		snapTo(at.x, at.y, at.z, getYRot(), 0);
	}

	public boolean crawling() {
		return tierIndex() == 0;
	}

	public String tier() {
		return tier;
	}

	public String zmName() {
		return name;
	}

	public ZombieGame game() {
		return game;
	}

	public ZombieRules.Body body() {
		return body;
	}

	public boolean idle() {
		return idle;
	}

	protected void setState(int s) {
		if (entityData.get(STATE) != s) entityData.set(STATE, s);
	}

	protected void act() {
		entityData.set(ACTION, entityData.get(ACTION) + 1);
	}

	/** Takes the roll: tier, speed and clip; the synced tier and variant follow. */
	protected void setRoll(String tier, double speed, String clip) {
		this.tier = tier;
		this.speed = speed;
		this.clip = clip;
		int t = 2;
		for (int i = 0; i < ZombieRules.TIERS.length; i++) if (ZombieRules.TIERS[i].equals(tier)) t = i;
		entityData.set(TIER, t);
		char last = clip.isEmpty() ? 'a' : clip.charAt(clip.length() - 1);
		entityData.set(VARIANT, last >= 'a' && last <= 'c' ? last - 'a' : 0);
	}

	/* ---- its life ---- */

	@Override
	protected void customServerAiStep(ServerLevel level) {
		if (game == null || game.stopped()) {
			discard();
			return;
		}
		if (actionTicks > 0) actionTicks--;
		if (swipeCd > 0) swipeCd--;
		if (staggerTicks > 0) staggerTicks--;
		if (slowTicks > 0) slowTicks--;
		if (riseLeft > 0) {
			riseLeft--;
			setState(RISE);
			goal = null;
			// Earth breaks around it as it climbs out of the ground.
			if (riseLeft % 4 == 0) {
				var below = level.getBlockState(blockPosition().below());
				if (!below.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX(), getY() + 0.1, getZ(), 6, 0.3, 0.05, 0.3, 0.05);
			}
			if (riseLeft == 0) level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 0.8f, 0.7f + random.nextFloat() * 0.2f);
			return;
		}
		if (game.over()) {
			goal = null;
			setState(IDLE);
			return;
		}
		if (idle) {
			goal = null;
			setState(IDLE);
			return;
		}
		if (window != null && !inside) {
			windowStep(level);
			return;
		}
		ServerPlayer target = game.target(this);
		if (target == null) {
			goal = null;
			setState(IDLE);
			return;
		}
		double reach = game.n.zombie.reach;
		double d = horizontal(target.position());
		// 🧟 KINO: on two floors a player right over or under it, or behind a wall, is not within reach.
		if (d <= reach && (game.kino == null || Math.abs(getY() - target.getY()) < 1.9 && hasLineOfSight(target))) {
			if (arrived < 0) arrived = game.ticks;
			goal = null;
			faceToward(target.position());
			if (swipeCd <= 0 && staggerTicks == 0 && game.canSwipe(target)) {
				swipeCd = (int) Math.round(game.n.zombie.swipe_every * 20);
				setState(SWIPE);
				act();
				actionTicks = 8;
				// 🩸 With no arm that reaches and no jaw it paws at you and does nothing.
				if (com.sparky.lanternring.wound.WoundRules.canStrike(this)) game.swipe(this, target);
			} else if (actionTicks == 0) setState(WALK);
			return;
		}
		setState(WALK);
		if (game.kino != null) {
			// The theatre's own way map: the next few clear steps toward the nearest player.
			if (startedMoving < 0) startedMoving = game.ticks;
			if (d < 2.2 && Math.abs(getY() - target.getY()) < 1 && hasLineOfSight(target)) goal = target.position();
			else if (goal == null || (tickCount + getId()) % 3 == 0) goal = game.kino.step(position());
			goalDirect = true;
			return;
		}
		walkTo(level, target.position(), d > 6 ? 10 : 4);
	}

	private void windowStep(ServerLevel level) {
		int boards = ZmWindowBlock.boards(level, window);
		Vec3 wc = Vec3.atBottomCenterOf(window);
		Vec3 out = outside;
		Vec3 front = wc.add(out.scale(0.95));
		// 🧟 ZOMBIEFINISH: one at a time at a window (two side by side jammed in the frame for good); the rest stand behind it.
		int ahead = 0;
		for (Rotwalker o : game.zombies()) if (o != this && o.isAlive() && !o.inside && window.equals(o.window) && o.horizontal(wc) < 2.6 && o.getId() < getId()) ahead++;
		if (ahead > 0 && horizontal(wc) < 3.4) {
			double s = (ahead % 2 == 0 ? -1 : 1) * 0.75;
			Vec3 wait = wc.add(out.scale(2.1 + ahead / 3 * 0.8)).add(out.z * s, 0, out.x * s);
			tearTimer = 0;
			if (horizontal(wait) > 0.45) {
				setState(WALK);
				goal = wait;
				goalDirect = true;
			} else {
				goal = null;
				faceToward(wc);
				setState(IDLE);
			}
			return;
		}
		if (boards > 0) {
			if (horizontal(front) > 0.3) {
				setState(WALK);
				tearTimer = 0;
				walkTo(level, front, 6);
				return;
			}
			goal = null;
			faceToward(wc);
			setState(TEAR);
			tearTimer++;
			if (tearTimer >= Math.round(game.n.barricade.tear_every * 20)) {
				tearTimer = 0;
				act();
				actionTicks = 10;
				ZmWindowBlock.tear(level, window, this);
				game.tore(window);
			}
			return;
		}
		// No boards left: climb straight through and on in.
		setState(CLIMB);
		Vec3 in = wc.subtract(out.scale(1.3));
		goal = in;
		goalDirect = true;
		if (position().subtract(wc).dot(out) < -0.75) {
			inside = true;
			goalDirect = false;
		}
	}

	/** Heads for a spot: a path when it is far (rebuilt every {@code every} ticks), straight on when close or no path. */
	private void walkTo(ServerLevel level, Vec3 to, int every) {
		if (startedMoving < 0) startedMoving = game.ticks;
		if (goal == null || goalDirect || --repath <= 0 || goal.distanceToSqr(to) > 1) {
			goal = to;
			goalDirect = false;
			repath = every;
			getNavigation().moveTo(to.x, to.y, to.z, 1.0);
		}
	}

	/** Where it steps this tick: the path's next point, or the goal itself. */
	private Vec3 wanted() {
		if (goal == null) return null;
		if (!goalDirect) {
			Path p = getNavigation().getPath();
			if (p != null && !p.isDone() && horizontal(goal) > 1.2) return p.getNextEntityPos(this);
		}
		return goal;
	}

	/** Heard a shot or a noise: turns to it at once and comes (an idle one wakes). */
	void hear(Vec3 at) {
		faceToward(at);
		idle = false;
	}

	protected void faceToward(Vec3 at) {
		double dx = at.x - getX(), dz = at.z - getZ();
		if (dx * dx + dz * dz < 1e-6) return;
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
		setYRot(yaw);
		yBodyRot = yaw;
		yBodyRotO = yaw;
		setYHeadRot(yaw);
	}

	protected double horizontal(Vec3 p) {
		double dx = p.x - getX(), dz = p.z - getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Exactly its speed toward where it is going, with gravity, a jump when blocked, and room kept from the others. */
	@Override
	public void travel(Vec3 input) {
		if (level().isClientSide() || game == null) {
			super.travel(input);
			return;
		}
		double vy = getDeltaMovement().y;
		double hx = 0, hz = 0;
		Vec3 want = riseLeft > 0 ? null : wanted();
		double step = speedNow() / 20.0;
		if (want != null) {
			double dx = want.x - getX(), dz = want.z - getZ(), len = Math.sqrt(dx * dx + dz * dz);
			if (len > 1e-4) {
				double s = Math.min(step, len);
				hx = dx / len * s;
				hz = dz / len * s;
				if (!goalDirect || state() == CLIMB || game.kino != null) faceToward(new Vec3(want.x, getY(), want.z));
			}
		}
		// Room from the others: never inside another zombie.
		double px = 0, pz = 0;
		double room = getBbWidth() + 0.06;
		for (Rotwalker o : game.zombies()) {
			if (o == this || o.isRemoved()) continue;
			double dx = getX() - o.getX(), dz = getZ() - o.getZ(), dd = dx * dx + dz * dz;
			if (dd >= room * room || Math.abs(getY() - o.getY()) > 1.5) continue;
			double d = Math.sqrt(dd);
			if (d < 1e-4) {
				dx = (getId() % 2 == 0 ? 1 : -1) * 0.01;
				dz = 0.01;
				d = 0.0141;
			}
			double push = (room - d) * 0.5;
			px += dx / d * push;
			pz += dz / d * push;
		}
		double pl = Math.sqrt(px * px + pz * pz), cap = Math.max(step, 0.05);
		if (pl > cap) {
			px = px / pl * cap;
			pz = pz / pl * cap;
		}
		hx += px;
		hz += pz;
		// 🧟 KINO: no step ever goes deeper into another one: the part of it toward them is taken out.
		for (int pass = 0; pass < 2; pass++) for (Rotwalker o : game.zombies()) {
			if (o == this || o.isRemoved() || Math.abs(getY() - o.getY()) > 1.5) continue;
			double dx = o.getX() - getX(), dz = o.getZ() - getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d < 1e-4 || d > room + 0.4) continue;
			double toward = (hx * dx + hz * dz) / d, may = Math.max(0, (d - room) * 0.5);
			if (toward <= may) continue;
			hx -= dx / d * (toward - may);
			hz -= dz / d * (toward - may);
		}
		// 🧟 ZOMBIEFINISH: their bodies are square, the room above is round: at a corner two could still stand 0.2 into each other.
		// A step that would bring two squares closer than nearly touching keeps only the part that does not.
		if (tight(hx, hz)) {
			if (!tight(hx, 0)) hz = 0;
			else if (!tight(0, hz)) hx = 0;
			else hx = hz = 0;
		}
		if (onGround() && vy < 0) vy = 0;
		vy = (vy - 0.08) * 0.98;
		Vec3 before = position();
		move(MoverType.SELF, new Vec3(hx, vy, hz));
		Vec3 moved = position().subtract(before);
		boolean blocked = want != null && horizontalCollision && onGround();
		// 🧟 KINO: the fall carries on from this tick's own speed (it kept the jump's, so a jumping zombie rose for ever).
		setDeltaMovement(0, onGround() || verticalCollision ? 0 : vy, 0);
		if (blocked && state() != CLIMB) setDeltaMovement(0, 0.42, 0);
		double h = Math.sqrt(moved.x * moved.x + moved.z * moved.z);
		if (want != null && h > 1e-3) {
			steps.addLast(h);
			while (steps.size() > 20) steps.removeFirst();
		}
		hangTicks = !onGround() && Math.abs(moved.y) < 0.005 ? hangTicks + 1 : 0;
	}

	/** Would this step push its square deeper into another's? */
	private boolean tight(double hx, double hz) {
		double near = getBbWidth() - 0.04;
		for (Rotwalker o : game.zombies()) {
			if (o == this || o.isRemoved() || !o.isAlive() || Math.abs(getY() - o.getY()) > 1.9) continue;
			double dx = getX() - o.getX(), dz = getZ() - o.getZ();
			double was = Math.max(Math.abs(dx), Math.abs(dz)), then = Math.max(Math.abs(dx + hx), Math.abs(dz + hz));
			if (then < near && then < was - 1e-6) return true;
		}
		return false;
	}

	/** Blocks a second over its last 20 moving ticks. */
	public double measuredSpeed() {
		if (steps.isEmpty()) return 0;
		double s = 0;
		for (double d : steps) s += d;
		return s / steps.size() * 20;
	}

	/** Both legs gone: it drops to a crawl at the crawl speed (the rules' withTier). */
	void loseLegs() {
		ZombieRules.Roll r = ZombieRules.withTier("crawl", game.rand, game.n);
		setRoll("crawl", r.speed(), r.clip());
		steps.clear();
		if (level() instanceof ServerLevel s) {
			s.playSound(null, blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.5f, 1.4f);
			s.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState()), getX(), getY() + 0.4, getZ(), 14, 0.2, 0.2, 0.2, 0.1);
		}
	}

	/* ---- damage: only the game's shots (and its own kill) hurt it ---- */

	/** 🏰 SIEGENIGHT: true for a kind that is no game's and takes damage as monsters do (siege/SiegeWalker). */
	protected boolean freeBody() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
		// 🏰 SIEGENIGHT: one out of any game that lives by the world's own rules (a siege's horde) is hurt like any monster.
		if (game == null && freeBody()) return super.hurtServer(level, source, amount);
		if (game != null && source.getEntity() instanceof ServerPlayer p && game.has(p) && body != null) {
			// Other weapons count as a body hit at their own damage, through the same rules.
			game.shot(this, p, "body", amount, false);
			return true;
		}
		return false;
	}

	/** 🧟 KINO: lies there for its death clip, then goes in a puff. */
	@Override
	protected void tickDeath() {
		// 🩸 BODIES: out of a zombies game its body stays.
		if (com.sparky.lanternring.body.Corpses.hold(this)) return;
		if (++deathTime < DEATH_TICKS || !(level() instanceof ServerLevel s) || isRemoved()) return;
		s.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 12, 0.4, 0.1, 0.4, 0.02);
		remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED);
	}

	/** The rules say it died: its death clip plays from here. */
	void killByGame(ServerLevel level) {
		setState(IDLE);
		goal = null;
		setHealth(0);
		die(level.damageSources().generic());
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getAmbientSound() {
		return SoundEvents.ZOMBIE_AMBIENT;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ZOMBIE_HURT;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getDeathSound() {
		return SoundEvents.ZOMBIE_DEATH;
	}
}
