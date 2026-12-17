package com.sparky.lanternring.siege;

import com.sparky.lanternring.zombies.Rotwalker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: a Rotwalker of a siege's horde (J's zombie models and clips, his wounds rules), driven by its siege, not a
 * zombies game. It rises out of the ground beyond the wall and goes to its work: claws at a gate's bars (GATE), claws a hole
 * through the wall itself, cut by cut (BREAKER), puts a ladder up the wall a rung at a time and climbs it as it goes (LADDER),
 * or pushes the ram (RAM). Once in, or when a player comes near, it hunts: the nearest player or standing townsman, through
 * any door or barricade in the way. Takes damage as any monster does; its body stays where it falls.
 */
public class SiegeWalker extends Rotwalker implements SiegeMob {
	private static final int RISE_TICKS = 30;

	@Nullable Siege siege;
	int role = Siege.HUNT;
	@Nullable SiegeRam ram;
	int slot;
	boolean rampage;
	int rise = RISE_TICKS, clawCd, swipeAt, preyCd, climbCd, checkAt;
	private @Nullable LivingEntity prey;
	private @Nullable BlockPos wall, stand, stuckOn;
	private Direction in = Direction.NORTH;
	private boolean climbing;
	private int rungY;
	private Vec3 checked = Vec3.ZERO;
	@Nullable Vec3 goal;
	private boolean goalDirect;
	private int repath;

	public SiegeWalker(EntityType<? extends SiegeWalker> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Rotwalker.createAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 64).add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected boolean freeBody() {
		return true;
	}

	@Override
	public @Nullable Siege siege() {
		return siege;
	}

	@Override
	public int role() {
		return role;
	}

	public boolean climbing() {
		return climbing;
	}

	@Override
	public void join(Siege siege, int role) {
		this.siege = siege;
		this.role = role;
		SiegeSettings s = siege.s;
		var hp = getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(s.walker_health);
		setHealth((float) s.walker_health);
		boolean runs = role != Siege.RAM && siege.rng.nextDouble() < s.run_share;
		int v = siege.rng.nextInt(3);
		setRoll(runs ? "run" : "walk", runs ? s.run_speed : s.walk_speed, runs ? "run_" + (char) ('a' + v % 2) : "walk_" + (char) ('a' + v));
		look(siege.rng.nextDouble());
		setState(RISE);
	}

	// ---- its night ----------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		Siege g = siege;
		if (g == null || g.phase() == Siege.Phase.ENDED) {
			discard();
			return;
		}
		if (actionTicks > 0) actionTicks--;
		if (clawCd > 0) clawCd--;
		if (rise > 0) {
			rise--;
			setState(RISE);
			goal = null;
			if (rise % 4 == 0) {
				var below = level.getBlockState(blockPosition().below());
				if (!below.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX(), getY() + 0.1, getZ(), 6, 0.3, 0.05, 0.3, 0.05);
			}
			if (rise == 0) level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 0.9f, 0.6f + random.nextFloat() * 0.2f);
			return;
		}
		if (climbing) {
			climb(level, g);
			return;
		}
		// Anyone who comes near is fought, whatever its work.
		if (--preyCd <= 0) {
			preyCd = 10;
			LivingEntity near = g.prey(this, role == Siege.HUNT || rampage ? 48 : 7);
			prey = near != null && (role == Siege.HUNT || rampage || hasLineOfSight(near)) ? near : null;
		}
		if (prey != null && (role == Siege.HUNT || rampage || distanceTo(prey) < 7)) {
			hunt(level, g, prey);
			return;
		}
		switch (role) {
			case Siege.GATE -> gate(level, g);
			case Siege.BREAKER -> breach(level, g);
			case Siege.LADDER -> ladder(level, g);
			case Siege.RAM -> push(level, g);
			default -> hunt(level, g, null);
		}
	}

	/** At a gate: claws at whatever shuts it, then in. */
	private void gate(ServerLevel level, Siege g) {
		SiegeSite.Gate gate = nearestGate(g);
		if (gate == null) {
			role = Siege.BREAKER;
			return;
		}
		Direction across = gate.out().getClockWise();
		int lane = Math.floorMod(getId(), 3) - 1;
		BlockPos at = gate.ground().relative(gate.out(), 1).relative(across, lane);
		BlockPos shut = null;
		for (int k = 0; k <= 2 && shut == null; k++) for (int y = 0; y <= 1 && shut == null; y++) {
			BlockPos c = gate.ground().relative(across, lane).relative(gate.out(), -k).above(y);
			if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty()) shut = c;
		}
		if (shut == null) {
			role = Siege.HUNT;
			return;
		}
		if (horizontal(Vec3.atBottomCenterOf(at)) > 1.3 && distanceToSqr(Vec3.atCenterOf(shut)) > 2.4 * 2.4) {
			setState(WALK);
			walkTo(Vec3.atBottomCenterOf(at), 8, false);
			return;
		}
		claw(level, g, shut);
	}

	/** At its stretch of wall: a hole two high, cut by cut, through the wall and whatever stands behind it. */
	private void breach(ServerLevel level, Siege g) {
		if (wall == null) aim(g);
		if (horizontal(Vec3.atBottomCenterOf(stand)) > 1.2) {
			setState(WALK);
			walkTo(Vec3.atBottomCenterOf(stand), 10, false);
			return;
		}
		int y = blockPosition().getY();
		for (int k = 0; k <= 3; k++) {
			BlockPos c = stand.relative(in, k + 1).atY(y);
			for (int h = 0; h <= 1; h++) {
				BlockPos q = c.above(h);
				if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) {
					if (k > 0 && distanceToSqr(Vec3.atCenterOf(q)) > 2.2 * 2.2) {
						// The hole goes deeper: step into it.
						setState(WALK);
						walkTo(Vec3.atBottomCenterOf(c.relative(in.getOpposite())), 4, true);
						return;
					}
					claw(level, g, q);
					return;
				}
			}
			if (g.site.inside(c) && k >= 1) {
				g.call("They're through the wall, " + g.site.sideOf(c.getX(), c.getZ()).getName() + " side!");
				role = Siege.HUNT;
				return;
			}
		}
		role = Siege.HUNT;
	}

	/** Its ladder: at the foot of the wall, a rung at a time, climbing each as it goes up. */
	private void ladder(ServerLevel level, Siege g) {
		if (wall == null) aim(g);
		if (horizontal(Vec3.atBottomCenterOf(stand)) > 0.7) {
			setState(WALK);
			walkTo(Vec3.atBottomCenterOf(stand), 10, horizontal(Vec3.atBottomCenterOf(stand)) < 3);
			return;
		}
		climbing = true;
		rungY = blockPosition().getY();
		climbCd = 0;
		setPos(stand.getX() + 0.5, rungY, stand.getZ() + 0.5);
	}

	private void climb(ServerLevel level, Siege g) {
		goal = null;
		setDeltaMovement(Vec3.ZERO);
		BlockPos rung = stand.atY(rungY);
		BlockPos face = rung.relative(in);
		// A rung under it gone (a player broke it): it falls.
		if (rungY > stand.getY() && !level.getBlockState(rung.below()).is(Blocks.LADDER)) {
			climbing = false;
			role = Siege.BREAKER;
			return;
		}
		if (level.getBlockState(face).getCollisionShape(level, face).isEmpty() && level.getBlockState(face.above()).getCollisionShape(level, face.above()).isEmpty()) {
			// Over the top: onto the wall, then in.
			climbing = false;
			setPos(face.getX() + 0.5, face.getY(), face.getZ() + 0.5);
			role = Siege.HUNT;
			level.playSound(null, face, SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.2f, 0.7f);
			g.call("They're on the wall!");
			return;
		}
		faceToward(Vec3.atCenterOf(face));
		if (--climbCd > 0) {
			setPos(rung.getX() + 0.5 - in.getStepX() * 0.18, rungY - 1 + Math.min(1, 1 - climbCd / (double) g.s.ticks(g.s.ladder_rung_s)), rung.getZ() + 0.5 - in.getStepZ() * 0.18);
			setState(CLIMB);
			return;
		}
		// Up one: the next rung goes on, and it pulls itself onto it.
		if (!level.getBlockState(rung).isAir() && !level.getBlockState(rung).is(Blocks.LADDER)) {
			climbing = false;
			role = Siege.BREAKER;
			return;
		}
		if (!level.getBlockState(rung).is(Blocks.LADDER)) {
			level.setBlock(rung, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, in.getOpposite()), 3);
			level.playSound(null, rung, SoundEvents.LADDER_PLACE, SoundSource.HOSTILE, 1f, 0.8f);
			level.playSound(null, rung, SoundEvents.WOOD_HIT, SoundSource.HOSTILE, 0.8f, 0.6f);
			act();
			actionTicks = 6;
		}
		rungY++;
		climbCd = g.s.ticks(g.s.ladder_rung_s);
		setState(CLIMB);
	}

	/** Its place beside the ram. */
	private void push(ServerLevel level, Siege g) {
		SiegeRam r = ram;
		if (r == null || !r.isAlive()) {
			ram = null;
			role = Siege.GATE;
			return;
		}
		Vec3 at = r.slot(slot);
		if (horizontal(at) > 0.35) {
			setState(WALK);
			walkTo(at, 3, horizontal(at) < 4);
		} else {
			goal = null;
			faceToward(r.position().add(r.forward().scale(4)));
			setState(r.moving() ? WALK : IDLE);
		}
	}

	/** Goes for one, or for the well when nobody is near; anything shut in the way is clawed open. */
	void hunt(ServerLevel level, Siege g, @Nullable LivingEntity who) {
		Vec3 to = who != null ? who.position() : Vec3.atBottomCenterOf(g.site.heart());
		if (who != null) {
			double reach = 1.3 + getBbWidth() * 0.5 + who.getBbWidth() * 0.5;
			if (horizontal(to) <= reach && Math.abs(who.getY() - getY()) < 2 && hasLineOfSight(who)) {
				goal = null;
				faceToward(to);
				if (tickCount - swipeAt > 20) {
					swipeAt = tickCount;
					setState(SWIPE);
					act();
					actionTicks = 8;
					if (com.sparky.lanternring.wound.WoundRules.canStrike(this) && who.hurtServer(level, damageSources().mobAttack(this), (float) g.s.walker_damage)) {
						level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.25f, 1.6f);
					}
				} else if (actionTicks == 0) setState(IDLE);
				return;
			}
		}
		if (stuckOn != null) {
			if (level.getBlockState(stuckOn).getCollisionShape(level, stuckOn).isEmpty()) stuckOn = null;
			else {
				claw(level, g, stuckOn);
				return;
			}
		}
		setState(WALK);
		walkTo(to, horizontal(to) > 8 ? 12 : 5, false);
		// Not getting anywhere: whatever is shut in front of it goes.
		if (tickCount - checkAt >= 30) {
			boolean still = position().distanceTo(checked) < 0.6 && horizontal(to) > 2;
			checked = position();
			checkAt = tickCount;
			if (still) {
				Vec3 d = to.subtract(position()).multiply(1, 0, 1);
				Direction way = Direction.getApproximateNearest(d.x, 0, d.z);
				BlockPos f = blockPosition().relative(way);
				for (int h = 0; h <= 1 && stuckOn == null; h++) if (!level.getBlockState(f.above(h)).getCollisionShape(level, f.above(h)).isEmpty() && level.getBlockState(f.above(h)).getDestroySpeed(level, f.above(h)) >= 0) stuckOn = f.above(h).immutable();
			}
		}
	}

	/** One blow at a block when its arms are ready: the claw clip, and the block takes it (Siege.blow). */
	void claw(ServerLevel level, Siege g, BlockPos at) {
		goal = null;
		faceToward(Vec3.atCenterOf(at));
		setState(TEAR);
		if (clawCd > 0) return;
		clawCd = g.s.ticks(g.s.claw_every_s) + random.nextInt(6);
		act();
		actionTicks = 10;
		if (g.blow(at, g.s.claw_bite, this, getEyePosition())) stuckOn = null;
	}

	private void aim(Siege g) {
		BlockPos w = g.site.wallCell(blockPosition());
		in = g.site.sideOf(w.getX(), w.getZ()).getOpposite();
		// Each takes its own few blocks of wall.
		Direction along = in.getClockWise();
		w = w.relative(along, Math.floorMod(getId() * 7, 9) - 4);
		BlockPos out = w.relative(in.getOpposite());
		// The ground in front of the wall (the wall itself is in the height map, so look down from about its own height).
		BlockPos ground = out.atY(getBlockY());
		int top = Math.max(getBlockY(), g.site.center().getY()) + 12;
		for (int y = top; y > top - 40; y--) {
			BlockPos q = out.atY(y);
			if (!level().getBlockState(q).getCollisionShape(level(), q).isEmpty() && level().getBlockState(q.above()).getCollisionShape(level(), q.above()).isEmpty()
					&& level().getBlockState(q.above(2)).getCollisionShape(level(), q.above(2)).isEmpty()) {
				ground = q.above();
				break;
			}
		}
		stand = ground;
		wall = w.atY(ground.getY());
	}

	SiegeSite.@Nullable Gate nearestGate(Siege g) {
		SiegeSite.Gate best = null;
		double d = Double.MAX_VALUE;
		for (SiegeSite.Gate gate : g.site.gates()) {
			double q = gate.ground().distToCenterSqr(position());
			if (q < d) {
				d = q;
				best = gate;
			}
		}
		return best;
	}

	// ---- moving ---------------------------------------------------------------------------------------------------------

	void walkTo(Vec3 to, int every, boolean direct) {
		if (direct) {
			goal = to;
			goalDirect = true;
			return;
		}
		if (goal == null || goalDirect || --repath <= 0 || goal.distanceToSqr(to) > 1) {
			goal = to;
			goalDirect = false;
			repath = every;
			getNavigation().moveTo(to.x, to.y, to.z, 1.0);
		}
	}

	private @Nullable Vec3 wanted() {
		if (goal == null) return null;
		if (!goalDirect) {
			Path p = getNavigation().getPath();
			if (p != null && !p.isDone() && horizontal(goal) > 1.2) return p.getNextEntityPos(this);
			// No way there: straight at it, and the stuck rule opens what is shut.
		}
		return goal;
	}

	/** Exactly its speed toward where it is going, with gravity, a hop when blocked, and room kept from the rest of the horde. */
	@Override
	public void travel(Vec3 input) {
		if (level().isClientSide() || siege == null) {
			super.travel(input);
			return;
		}
		if (climbing || rise > 0) {
			setDeltaMovement(Vec3.ZERO);
			return;
		}
		double vy = getDeltaMovement().y, hx = 0, hz = 0;
		Vec3 want = state() == WALK ? wanted() : null;
		double step = speedNow() / 20.0;
		if (want != null) {
			double dx = want.x - getX(), dz = want.z - getZ(), len = Math.sqrt(dx * dx + dz * dz);
			if (len > 1e-4) {
				double s = Math.min(step, len);
				hx = dx / len * s;
				hz = dz / len * s;
				faceToward(new Vec3(want.x, getY(), want.z));
			}
		}
		double room = getBbWidth() + 0.1, px = 0, pz = 0;
		for (var o : siege.horde()) {
			if (o == this || o.isRemoved() || o instanceof SiegeRam || Math.abs(getY() - o.getY()) > 1.5) continue;
			double dx = getX() - o.getX(), dz = getZ() - o.getZ(), dd = dx * dx + dz * dz, r = (room + o.getBbWidth()) * 0.5 + 0.05;
			if (dd >= r * r) continue;
			double d = Math.max(1e-3, Math.sqrt(dd));
			px += dx / d * (r - d) * 0.4;
			pz += dz / d * (r - d) * 0.4;
		}
		double pl = Math.sqrt(px * px + pz * pz), cap = Math.max(step, 0.05);
		if (pl > cap) {
			px = px / pl * cap;
			pz = pz / pl * cap;
		}
		hx += px;
		hz += pz;
		if (onGround() && vy < 0) vy = 0;
		vy = (vy - 0.08) * 0.98;
		move(MoverType.SELF, new Vec3(hx, vy, hz));
		boolean blocked = want != null && horizontalCollision && onGround();
		setDeltaMovement(0, onGround() || verticalCollision ? 0 : vy, 0);
		if (blocked) setDeltaMovement(0, 0.42, 0);
	}

	@Override
	public boolean onClimbable() {
		return climbing || super.onClimbable();
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, net.minecraft.world.damagesource.DamageSource source) {
		// Off a wall or out of a ladder's top: it lands and goes on.
		return false;
	}
}
