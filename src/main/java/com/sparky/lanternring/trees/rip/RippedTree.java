package com.sparky.lanternring.trees.rip;

import com.sparky.lanternring.toolkit.FallingTree;
import com.sparky.lanternring.toolkit.ToolSounds;
import com.sparky.lanternring.toolkit.TreeFell;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP: a tree torn out of the ground by the roots (J, 16 Dec). One entity through its whole life, all of it the server's:
 * <ul>
 * <li>RISING: it tears up out of its crater, roots and a clump of soil hanging under it, the soil dropping off as it climbs;</li>
 * <li>HELD: the roots snap off, the torn foot becomes a sharp point (one of {@link TreePoints}), and it swings round to hover
 * about nine blocks ahead and above the aim, point toward what he aims at, beside the others he holds (a fan);</li>
 * <li>THROWN: it flies point first with its weight; it crashes through leaves, knocks standing trees over, pierces what it
 * meets and carries it, and either sticks in soil (STUCK, pinning what it carries) or splinters on stone;</li>
 * <li>DRAGGED: a massive chunk (a redwood) is too heavy to throw: held by its foot, it rests on the ground ahead and swings;</li>
 * <li>LYING: on the ground on its side, then it breaks into its drops.</li>
 * </ul>
 * Its shape (model space): the trunk's foot is the origin, the trunk runs up +y; it is turned so its point (model -y) faces
 * {@link #forward()}. Clients draw it from the synced blocks, state and turn.
 */
public class RippedTree extends Entity {
	public static final int RISING = 0, HELD = 1, THROWN = 2, STUCK = 3, DRAGGED = 4, LYING = 5;
	public static final int LOG = 0, LEAF = 1, ROOT = 2, SOIL = 3;

	/** "ox,oz,wide|stateId,dx,dy,dz,kind;..." (dx.. from the trunk's lowest corner block; ox, oz the trunk's middle). */
	private static final EntityDataAccessor<String> BLOCKS = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SINCE = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> POINT = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> MASS = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.FLOAT);
	/** The turn: the way its top leans to (degrees, as FallingTree's way) and how far over from upright (degrees). */
	private static final EntityDataAccessor<Float> WAY = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.FLOAT);
	/** DRAGGED: the swing's start (game time; -1 none). */
	private static final EntityDataAccessor<Integer> SWING = SynchedEntityData.defineId(RippedTree.class, EntityDataSerializers.INT);

	public record Piece(BlockState state, int dx, int dy, int dz, int kind) {
	}

	/** Something it pierced and carries: who, and how far back from the point it sits. */
	private record Carried(UUID id, double back) {
	}

	private List<Piece> pieces;
	private String piecesFrom;
	private float ox = 0.5f, oz = 0.5f, wide = 1;
	// The server's own
	private UUID owner;
	private Vec3 base = Vec3.ZERO;
	private final List<Carried> carried = new ArrayList<>();
	private final Set<UUID> hit = new HashSet<>();
	private int flight;
	private float swingYaw;
	/** Client: last tick's turn, for drawing between ticks. */
	public float wayO, tiltO;

	public RippedTree(EntityType<? extends RippedTree> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(BLOCKS, "");
		b.define(STATE, RISING);
		b.define(SINCE, 0);
		b.define(OWNER, -1);
		b.define(SLOT, 0);
		b.define(POINT, 0);
		b.define(MASS, 1f);
		b.define(WAY, 0f);
		b.define(TILT, 0f);
		b.define(SWING, -1);
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 2);
	}

	// ---- set up and read back ----

	/** Sets it up (server, before it is added): its blocks, the trunk's middle, who holds it, its point, its weight. */
	public void setup(List<Piece> ps, float ox, float oz, float wide, ServerPlayer by, int point, float tonnes, int slot, boolean massive) {
		StringBuilder s = new StringBuilder();
		s.append(ox).append(',').append(oz).append(',').append(wide).append('|');
		boolean first = true;
		for (Piece p : ps) {
			if (!first) s.append(';');
			first = false;
			s.append(Block.getId(p.state)).append(',').append(p.dx).append(',').append(p.dy).append(',').append(p.dz).append(',').append(p.kind);
		}
		entityData.set(BLOCKS, s.toString());
		entityData.set(OWNER, by == null ? -1 : by.getId());
		entityData.set(POINT, point);
		entityData.set(MASS, tonnes);
		entityData.set(SLOT, slot);
		entityData.set(STATE, RISING);
		entityData.set(SINCE, (int) level().getGameTime());
		owner = by == null ? null : by.getUUID();
		base = position();
		this.massive = massive;
	}

	private boolean massive;

	public boolean massive() {
		return massive || wide() >= 2;
	}

	public List<Piece> pieces() {
		String s = entityData.get(BLOCKS);
		if (pieces == null || !s.equals(piecesFrom)) {
			List<Piece> out = new ArrayList<>();
			int bar = s.indexOf('|');
			if (bar > 0) {
				String[] h = s.substring(0, bar).split(",");
				if (h.length >= 3) {
					ox = Float.parseFloat(h[0]);
					oz = Float.parseFloat(h[1]);
					wide = Float.parseFloat(h[2]);
				}
				String rest = s.substring(bar + 1);
				if (!rest.isEmpty()) for (String one : rest.split(";")) {
					String[] f = one.split(",");
					if (f.length < 5) continue;
					out.add(new Piece(Block.stateById(Integer.parseInt(f[0])), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4])));
				}
			}
			pieces = out;
			piecesFrom = s;
		}
		return pieces;
	}

	/** Keeps only the pieces of these kinds (the roots snapping off). */
	private void keepOnly(int... kinds) {
		List<Piece> keep = new ArrayList<>();
		for (Piece p : pieces()) for (int k : kinds) if (p.kind == k) keep.add(p);
		StringBuilder s = new StringBuilder();
		s.append(ox).append(',').append(oz).append(',').append(wide).append('|');
		boolean first = true;
		for (Piece p : keep) {
			if (!first) s.append(';');
			first = false;
			s.append(Block.getId(p.state)).append(',').append(p.dx).append(',').append(p.dy).append(',').append(p.dz).append(',').append(p.kind);
		}
		entityData.set(BLOCKS, s.toString());
	}

	public float ox() {
		pieces();
		return ox;
	}

	public float oz() {
		pieces();
		return oz;
	}

	public float wide() {
		pieces();
		return wide;
	}

	public int state() {
		return entityData.get(STATE);
	}

	public int since() {
		return entityData.get(SINCE);
	}

	public int ownerId() {
		return entityData.get(OWNER);
	}

	public UUID ownerUuid() {
		return owner;
	}

	public int slot() {
		return entityData.get(SLOT);
	}

	public void slot(int s) {
		entityData.set(SLOT, s);
	}

	public int point() {
		return entityData.get(POINT);
	}

	public float tonnes() {
		return entityData.get(MASS);
	}

	public float way() {
		return entityData.get(WAY);
	}

	public float tilt() {
		return entityData.get(TILT);
	}

	public int swingStart() {
		return entityData.get(SWING);
	}

	/** Ticks in this state (with the partial tick). */
	public float age(float partial) {
		return (int) level().getGameTime() - since() + partial;
	}

	private void state(int s) {
		entityData.set(STATE, s);
		entityData.set(SINCE, (int) level().getGameTime());
	}

	// ---- shape and turn ----

	/** The highest the trunk and crown reach above the foot (blocks). */
	public float top() {
		int top = 1;
		for (Piece p : pieces()) if (p.kind == LOG || p.kind == LEAF) top = Math.max(top, p.dy + 1);
		return top;
	}

	/** How far the point reaches below the foot. */
	public float tipLength() {
		return TreePoints.tip(point(), wide());
	}

	/** The middle of its weight up the trunk (model y). */
	public float middle() {
		double sum = 0, w = 0;
		for (Piece p : pieces()) {
			double m = p.kind == LOG ? 1 : p.kind == LEAF ? 0.08 : 0.6;
			sum += (p.dy + 0.5) * m;
			w += m;
		}
		return w <= 0 ? 1 : (float) (sum / w);
	}

	/** A model point (blocks, from the trunk's foot) turned by (way, tilt). */
	public static Vec3 turn(Vec3 model, float way, float tilt) {
		return FallingTree.tip(model, way, tilt);
	}

	/** Where a model point is in the world now. */
	public Vec3 world(Vec3 model) {
		return position().add(turn(model, way(), tilt()));
	}

	/** The way the point faces (unit). */
	public Vec3 forward() {
		return turn(new Vec3(0, -1, 0), way(), tilt());
	}

	/** The (way, tilt) that turns the point to face {@code fwd}. */
	public static float[] facing(Vec3 fwd, float keepWay) {
		Vec3 f = fwd.normalize();
		float tilt = (float) Math.toDegrees(Math.acos(Mth.clamp(-f.y, -1, 1)));
		double h = Math.hypot(f.x, f.z);
		float way = h < 1e-4 ? keepWay : (float) Math.toDegrees(Math.atan2(f.x, f.z)) + 180f;
		return new float[] {Mth.wrapDegrees(way), tilt};
	}

	private void face(Vec3 fwd) {
		float[] wt = facing(fwd, way());
		entityData.set(WAY, wt[0]);
		entityData.set(TILT, wt[1]);
	}

	/** Model min corner of a piece (blocks). */
	public Vec3 corner(Piece p) {
		return new Vec3(p.dx - ox() + 0, p.dy, p.dz - oz());
	}

	public Vec3 tipWorld() {
		return world(new Vec3(0, -tipLength(), 0));
	}

	public Vec3 topWorld() {
		return world(new Vec3(0, top(), 0));
	}

	// ---- life ----

	@Override
	public void tick() {
		if (level().isClientSide()) {
			wayO = way();
			tiltO = tilt();
		}
		super.tick();
		if (!(level() instanceof ServerLevel level)) return;
		if (pieces().isEmpty()) {
			discard();
			return;
		}
		switch (state()) {
			case RISING -> rising(level);
			case HELD -> held(level);
			case DRAGGED -> dragged(level);
			case THROWN -> flying(level);
			case STUCK -> stuck(level);
			case LYING -> lying(level);
			default -> discard();
		}
	}

	private ServerPlayer holder(ServerLevel level) {
		if (owner == null) return null;
		Player p = level.getPlayerByUUID(owner);
		return p instanceof ServerPlayer sp && sp.isAlive() && !sp.isSpectator() ? sp : null;
	}

	/** Torn out: the foot climbs out of the crater with an ease-out, shuddering; then the roots snap and it turns to be held. */
	private void rising(ServerLevel level) {
		int rise = Math.max(1, RipTuning.RISE.ticks() * (massive() ? 2 : 1));
		float t = age(0) / rise;
		float e = 1 - (1 - Math.min(1, t)) * (1 - Math.min(1, t));
		double up = RipTuning.RISE_HEIGHT.get() * (massive() ? 0.6 : 1) * e + tipLength() * e;
		setPos(base.x, base.y + up, base.z);
		face(new Vec3(0, -1, 0));
		if ((int) age(0) % 3 == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), base.x, base.y + 0.2, base.z, 6, 0.6 * wide(), 0.2, 0.6 * wide(), 0.12);
		}
		if (t < 1) return;
		// The roots snap off and fall; the foot is a point now.
		Vec3 foot = position();
		for (Piece p : pieces()) {
			if (p.kind != ROOT && p.kind != SOIL) continue;
			Vec3 at = world(corner(p).add(0.5, 0.5, 0.5));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), at.x, at.y, at.z, 4, 0.3, 0.3, 0.3, 0.1);
		}
		level.playSound(null, foot.x, foot.y, foot.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, massive() ? 1.4f : 0.7f, 0.6f + random.nextFloat() * 0.2f);
		level.playSound(null, foot.x, foot.y, foot.z, SoundEvents.HANGING_ROOTS_BREAK, SoundSource.BLOCKS, 1.4f, 0.6f);
		if (random.nextFloat() < 0.6f) Block.popResource(level, BlockPos.containing(foot), new ItemStack(Items.HANGING_ROOTS));
		keepOnly(LOG, LEAF);
		ServerPlayer p = holder(level);
		if (p == null) {
			fall(level, Vec3.ZERO);
			return;
		}
		state(massive() ? DRAGGED : HELD);
		TreeRip.reslot(p);
	}

	/** Where a held tree wants to be and face, for its holder now (shared with the client, which draws its own this way). */
	public static Vec3[] holdTarget(Player p, Level level, Vec3 eye, Vec3 look, int slot, int count) {
		Vec3 right = look.cross(new Vec3(0, 1, 0));
		right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
		Vec3 up = right.cross(look).normalize();
		double dist = RipTuning.HOLD_DIST.get(), raise = RipTuning.HOLD_RAISE.get();
		double off = Math.toRadians((slot - (count - 1) / 2.0) * RipTuning.FAN.get());
		// The fan bows back at its ends, so the trees sit on a curve round him.
		Vec3 hover = eye.add(look.scale(dist * Math.cos(off))).add(right.scale(dist * Math.sin(off))).add(up.scale(raise - Math.abs(off) * 1.2));
		// Never inside a wall: pulled in to stop short of it.
		BlockHitResult wall = level.clip(new ClipContext(eye, hover, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (wall.getType() == HitResult.Type.BLOCK) hover = wall.getLocation().subtract(hover.subtract(eye).normalize().scale(1.5));
		// Points at what he aims at: the block in the crosshair, or far ahead.
		Vec3 far = eye.add(look.scale(80));
		BlockHitResult aim = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 at = aim.getType() == HitResult.Type.BLOCK && aim.getLocation().distanceTo(eye) > dist + 3 ? aim.getLocation() : far;
		Vec3 fwd = at.subtract(hover).normalize();
		return new Vec3[] {hover, fwd};
	}

	private void held(ServerLevel level) {
		ServerPlayer p = holder(level);
		if (p == null || p.level() != level || p.distanceToSqr(this) > 64 * 64) {
			fall(level, Vec3.ZERO);
			return;
		}
		Vec3[] hf = holdTarget(p, level, p.getEyePosition(), p.getViewVector(1f), slot(), TreeRip.heldCount(p));
		Vec3 fwdNow = forward();
		double k = RipTuning.FOLLOW.get() / (1 + tonnes() * 0.12);
		Vec3 fwd = fwdNow.add(hf[1].subtract(fwdNow).scale(Math.min(1, k * 1.3))).normalize();
		float[] wt = facing(fwd, way());
		// The middle of its weight sits on the hover point.
		Vec3 want = hf[0].subtract(turn(new Vec3(0, middle(), 0), wt[0], wt[1]));
		Vec3 now = position().add(turn(new Vec3(0, middle(), 0), way(), tilt()));
		Vec3 mid = now.add(hf[0].subtract(now).scale(Math.min(1, k)));
		entityData.set(WAY, wt[0]);
		entityData.set(TILT, wt[1]);
		Vec3 pos = mid.subtract(turn(new Vec3(0, middle(), 0), wt[0], wt[1]));
		setDeltaMovement(pos.subtract(position()));
		setPos(pos);
		if (want.distanceToSqr(pos) > 900) setPos(want);
	}

	/** A massive chunk: held by its foot in front of him, the rest resting on the ground ahead; it swings on a left click. */
	private void dragged(ServerLevel level) {
		ServerPlayer p = holder(level);
		if (p == null || p.level() != level || p.distanceToSqr(this) > 48 * 48) {
			fall(level, Vec3.ZERO);
			return;
		}
		TreeRip.slow(p, true);
		float len = top();
		int sw = swingStart();
		float yaw = p.getYRot();
		float lift = 0.0f;
		if (sw >= 0) {
			int dur = RipTuning.SWING_TIME.ticks();
			float t = ((int) level.getGameTime() - sw) / (float) dur;
			if (t >= 1) {
				entityData.set(SWING, -1);
			} else {
				float arc = RipTuning.SWING_ARC.f();
				float e = t * t * (3 - 2 * t);
				yaw = swingYaw + arc / 2 - arc * e;
				lift = (float) Math.sin(Math.PI * t);
			}
		} else {
			// Too heavy to whip round: it follows his turn a few degrees a tick.
			float has = -way();
			float step = Mth.clamp(Mth.wrapDegrees(yaw - has), -7f, 7f);
			yaw = has + step;
		}
		double yr = Math.toRadians(yaw);
		Vec3 ahead = new Vec3(-Math.sin(yr), 0, Math.cos(yr));
		Vec3 grip = p.position().add(ahead.scale(1.6 + wide() * 0.5)).add(0, 1.1 + lift * 0.6, 0);
		// The far end rests on the ground (the lift raises it mid-swing).
		double drop = Math.max(0.2, grip.y - p.getY() - lift * 2.2);
		double down = Math.asin(Mth.clamp(drop / Math.max(2, len), 0, 0.95));
		Vec3 along = ahead.scale(Math.cos(down)).add(0, -Math.sin(down), 0);
		face(along.scale(-1));
		setPos(grip);
		if (sw >= 0) swingHits(level, p, grip, along, len);
		else if ((int) age(0) % 4 == 0) {
			// The crown ploughs: it crushes plants it is dragged over and raises dust.
			Vec3 end = grip.add(along.scale(len));
			BlockPos under = BlockPos.containing(end.x, p.getY() + 0.1, end.z);
			BlockState s = level.getBlockState(under);
			if (!s.isAir() && s.canBeReplaced() && !s.liquid()) level.destroyBlock(under, true, p);
			if (p.getDeltaMovement().horizontalDistanceSqr() > 0.002)
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(under.below())), end.x, p.getY() + 0.1, end.z, 5, 0.8, 0.1, 0.8, 0.05);
		}
	}

	/** Starts a swing (DRAGGED); false while one is going. */
	public boolean swing(ServerPlayer p) {
		if (state() != DRAGGED || swingStart() >= 0) return false;
		swingYaw = p.getYRot();
		hit.clear();
		entityData.set(SWING, (int) level().getGameTime());
		level().playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.6f, 0.45f);
		level().playSound(null, getX(), getY(), getZ(), ToolSounds.TREE_CREAK, SoundSource.PLAYERS, 1.2f, 1.3f);
		return true;
	}

	private void swingHits(ServerLevel level, ServerPlayer p, Vec3 grip, Vec3 along, float len) {
		Vec3 end = grip.add(along.scale(len));
		double r = 0.8 + wide() * 0.5;
		AABB box = new AABB(grip, end).inflate(r + 2);
		Vec3 tangent = new Vec3(along.z, 0, -along.x).normalize();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> x.isAlive() && x != p && !x.isSpectator())) {
			if (hit.contains(e.getUUID())) continue;
			Vec3 c = e.getBoundingBox().getCenter();
			if (c.distanceTo(Reactions.nearest(grip, end, c)) > r + e.getBbWidth() * 0.5) continue;
			hit.add(e.getUUID());
			e.hurtServer(level, level.damageSources().thrown(this, p), RipTuning.SWING_DAMAGE.f());
			double push = RipTuning.SWING_PUSH.get();
			e.push(tangent.x * push, 0.45 * push * 0.3 + 0.3, tangent.z * push);
			e.needsSync = true;
			level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.5f, 0.5f);
		}
		// It knocks over trees it swings through, and tears through leaves.
		for (int i = 2; i <= (int) len; i += 2) {
			Vec3 q = grip.add(along.scale(i));
			BlockPos b = BlockPos.containing(q);
			BlockState s = level.getBlockState(b);
			if (s.is(BlockTags.LEAVES)) level.destroyBlock(b, false, p);
			else if (s.is(BlockTags.LOGS) && TreeFell.find(level, b) != null) TreeFell.fell(level, b, tangent, p, ItemStack.EMPTY);
		}
		Reactions.passBy(level, this, grip, end, tonnes(), 1.6, p, null);
	}

	/** Thrown (or let go, {@code vel} zero): it flies. */
	public void fall(ServerLevel level, Vec3 vel) {
		setDeltaMovement(vel);
		state(THROWN);
		flight = 0;
		ServerPlayer p = holder(level);
		if (p != null) {
			TreeRip.slow(p, false);
			TreeRip.reslot(p);
		}
	}

	/** Throws it at {@code target} (a point) with its weight. */
	public void throwAt(ServerLevel level, ServerPlayer by, Vec3 target) {
		double speed = Math.max(0.6, RipTuning.SPEED.get() - tonnes() * RipTuning.SPEED_PER_TONNE.get());
		Vec3 tip = tipWorld();
		Vec3 dir = target.subtract(tip);
		// Aim over the drop: a little up for far targets.
		double far = dir.length();
		double t = far / speed;
		dir = dir.add(0, 0.5 * RipTuning.GRAVITY.get() * t * t * 0.9, 0).normalize();
		face(dir);
		hit.clear();
		fall(level, dir.scale(speed));
	}

	private Set<Integer> carriedIds(ServerLevel level) {
		Set<Integer> out = new HashSet<>();
		for (Carried c : carried) {
			Entity e = level.getEntity(c.id);
			if (e != null) out.add(e.getId());
		}
		return out;
	}

	/** Point first through the air: leaves, standing trees, bodies, then soil (it sticks) or stone (it splinters). */
	private void flying(ServerLevel level) {
		flight++;
		Vec3 vel = getDeltaMovement().scale(RipTuning.DRAG.get()).add(0, -RipTuning.GRAVITY.get(), 0);
		if (vel.lengthSqr() > 1e-4) {
			Vec3 f = forward();
			Vec3 want = vel.normalize();
			// A let-go tree (no speed) tips over as it drops; a thrown one turns to follow its flight.
			face(f.add(want.subtract(f).scale(vel.length() > 0.6 ? 0.35 : 0.12)).normalize());
		}
		Vec3 tip0 = tipWorld();
		Vec3 pos1 = position().add(vel);
		Vec3 tip1 = pos1.add(turn(new Vec3(0, -tipLength(), 0), way(), tilt()));
		double speed = vel.length();
		ServerPlayer by = holder(level);
		// Bodies on the way.
		AABB sweep = new AABB(tip0, tip1).inflate(0.5 + wide() * 0.35);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sweep, x -> x.isAlive() && !x.isSpectator())) {
			if (hit.contains(e.getUUID()) || (e == by && flight < 8)) continue;
			if (e instanceof Player pl && (pl.isCreative() || !RipTuning.HITS_PLAYERS.on()) && e != by) continue;
			if (e == by) continue;
			AABB box = e.getBoundingBox().inflate(0.3 + wide() * 0.3);
			if (!box.contains(tip0) && box.clip(tip0, tip1).isEmpty()) continue;
			hit.add(e.getUUID());
			pierce(level, e, by, speed);
			vel = vel.scale(Math.max(0.3, 1 - RipTuning.CARRY_SLOW.get() * Math.min(2.5, e.getBbWidth() * e.getBbWidth() * e.getBbHeight())));
		}
		// Blocks on the way, a quarter block at a time.
		Vec3 step = tip1.subtract(tip0);
		int n = Math.max(1, (int) Math.ceil(step.length() / 0.25));
		for (int i = 1; i <= n; i++) {
			Vec3 q = tip0.add(step.scale(i / (double) n));
			BlockPos b = BlockPos.containing(q);
			BlockState s = level.getBlockState(b);
			if (s.isAir()) continue;
			if (s.is(BlockTags.LEAVES)) {
				level.destroyBlock(b, false, by);
				vel = vel.scale(0.985);
				continue;
			}
			if (s.getCollisionShape(level, b).isEmpty()) {
				if (s.canBeReplaced() && !s.liquid()) level.destroyBlock(b, true, by);
				continue;
			}
			if (s.is(BlockTags.LOGS) && tonnes() * speed >= RipTuning.FELL_FORCE.get() && TreeFell.find(level, b) != null) {
				TreeFell.fell(level, b, new Vec3(vel.x, 0, vel.z), by, ItemStack.EMPTY);
				level.playSound(null, q.x, q.y, q.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 1.4f, 0.5f);
				vel = vel.scale(0.55);
				continue;
			}
			float hard = s.getDestroySpeed(level, b);
			moveTo(q.subtract(tip0).add(position()), vel);
			if (hard < 0 || hard >= RipTuning.HARD.get() || speed < 0.25) {
				if (speed < 0.5) lieDown(level);
				else splinter(level, q, vel);
			} else stick(level, q, vel);
			return;
		}
		// Its body coming down on its side (a let-go or slow tree): it lies there.
		if (flight > 2) for (float m : new float[] {middle(), top() - 0.5f}) {
			Vec3 w = pos1.add(turn(new Vec3(0, m, 0), way(), tilt()));
			BlockPos b = BlockPos.containing(w.x, w.y - 0.4, w.z);
			BlockState s = level.getBlockState(b);
			if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.getCollisionShape(level, b).isEmpty()) {
				moveTo(pos1, vel);
				lieDown(level);
				return;
			}
		}
		moveTo(pos1, vel);
		Reactions.passBy(level, this, tip0, tip1, tonnes(), speed, by, carriedIds(level));
		Reactions.passBy(level, this, tip0.add(position().subtract(tip0).scale(0.5)), topWorld(), tonnes(), speed, by, carriedIds(level));
		if (flight > 220 || getY() < level.getMinY() - 16) breakUp(level);
	}

	private void moveTo(Vec3 pos, Vec3 vel) {
		setDeltaMovement(vel);
		setPos(pos);
		carry(vel);
	}

	/** It goes through {@code e}: hurt by its weight and speed, then carried on the point (if there is room). */
	private void pierce(ServerLevel level, LivingEntity e, ServerPlayer by, double speed) {
		float dmg = (float) (RipTuning.DAMAGE.get() + RipTuning.DAMAGE_PER.get() * tonnes() * speed);
		DamageSource src = level.damageSources().thrown(this, by);
		e.hurtServer(level, src, dmg);
		Vec3 c = e.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, 6, 0.2, 0.3, 0.2, 0.1);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), c.x, c.y, c.z, 10, 0.2, 0.3, 0.2, 0.2);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.6f, 0.55f);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.2f, 0.6f);
		if (carried.size() < RipTuning.CARRY.i()) {
			double back = 0.45 + e.getBbWidth() * 0.5;
			for (Carried k : carried) back = Math.max(back, k.back + 0.9);
			carried.add(new Carried(e.getUUID(), back));
		} else {
			Vec3 v = getDeltaMovement().normalize();
			e.push(v.x * 1.2, 0.3, v.z * 1.2);
			e.needsSync = true;
		}
		if (by != null) TreeRip.fx(by, RipNet.Fx.PIERCE, 1f, c);
	}

	/** What it carries rides on the point, behind each other. */
	private void carry(Vec3 vel) {
		if (carried.isEmpty() || !(level() instanceof ServerLevel level)) return;
		Vec3 tip = tipWorld(), f = forward();
		for (int i = carried.size() - 1; i >= 0; i--) {
			Carried c = carried.get(i);
			Entity e = level.getEntity(c.id);
			if (e == null || e.isRemoved()) {
				carried.remove(i);
				continue;
			}
			Vec3 at = tip.subtract(f.scale(c.back));
			double y = at.y - e.getBbHeight() * 0.5;
			if (e instanceof ServerPlayer sp) sp.teleportTo(level, at.x, y, at.z, Set.of(), sp.getYRot(), sp.getXRot(), false);
			else e.setPos(at.x, y, at.z);
			e.setDeltaMovement(vel);
			e.resetFallDistance();
			e.needsSync = true;
		}
	}

	/** The point goes into soil and stays: what it carried is pinned. */
	private void stick(ServerLevel level, Vec3 at, Vec3 vel) {
		Vec3 f = forward();
		double depth = RipTuning.STICK_DEPTH.get() * Math.min(1.3, 0.5 + vel.length() / 3);
		setPos(position().add(f.scale(depth)));
		setDeltaMovement(Vec3.ZERO);
		state(STUCK);
		BlockState s = level.getBlockState(BlockPos.containing(at));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.3, at.z, 30, 0.6, 0.3, 0.6, 0.2);
		level.playSound(null, at.x, at.y, at.z, ToolSounds.TREE_THUD, SoundSource.BLOCKS, 1.6f, 0.9f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.BLOCKS, 1.6f, 0.5f);
		Reactions.impact(level, at, tonnes() * 0.6, this);
		carry(Vec3.ZERO);
		ServerPlayer by = holder(level);
		if (by != null) TreeRip.fx(by, RipNet.Fx.STICK, 1f, at);
	}

	/** Stone: it bursts into splinters and drops sticks and planks; what it carried is flung on. */
	private void splinter(ServerLevel level, Vec3 at, Vec3 vel) {
		for (Piece p : pieces()) {
			if (p.kind != LOG) continue;
			Vec3 w = world(corner(p).add(0.5, 0.5, 0.5));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), w.x, w.y, w.z, 14, 0.5, 0.5, 0.5, 0.35);
			BlockPos b = nearAir(level, BlockPos.containing(w));
			if (random.nextFloat() < 0.45f) Block.popResource(level, b, new ItemStack(Items.STICK, 1 + random.nextInt(3)));
			else if (random.nextFloat() < 0.4f) Block.popResource(level, b, new ItemStack(p.state.getBlock().asItem()));
		}
		for (Piece p : pieces()) {
			if (p.kind != LEAF || random.nextFloat() > 0.3f) continue;
			Vec3 w = world(corner(p).add(0.5, 0.5, 0.5));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), w.x, w.y, w.z, 3, 0.4, 0.4, 0.4, 0.15);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 2f, 0.7f);
		level.playSound(null, at.x, at.y, at.z, ToolSounds.TREE_CRASH, SoundSource.BLOCKS, 1.4f, 1.3f);
		Vec3 v = vel.normalize();
		for (Carried c : carried) {
			Entity e = level.getEntity(c.id);
			if (e == null) continue;
			e.setDeltaMovement(v.x * 0.9, 0.35, v.z * 0.9);
			e.needsSync = true;
		}
		carried.clear();
		Reactions.impact(level, at, tonnes() * 0.5, this);
		ServerPlayer by = holder(level);
		if (by != null) TreeRip.fx(by, RipNet.Fx.SPLINTER, 1f, at);
		discard();
	}

	private void lieDown(ServerLevel level) {
		setDeltaMovement(Vec3.ZERO);
		state(LYING);
		Vec3 m = world(new Vec3(0, middle(), 0));
		level.playSound(null, m.x, m.y, m.z, ToolSounds.TREE_CRASH, SoundSource.BLOCKS, Math.min(3f, 1f + tonnes() * 0.15f), 0.9f);
		level.sendParticles(ParticleTypes.POOF, m.x, m.y, m.z, 16, 1.5, 0.2, 1.5, 0.02);
		Reactions.impact(level, m, tonnes(), this);
		carried.clear();
	}

	private void stuck(ServerLevel level) {
		if (age(0) < RipTuning.PIN.ticks()) carry(Vec3.ZERO);
		else carried.clear();
		if (age(0) > RipTuning.STUCK.ticks()) breakUp(level);
	}

	private void lying(ServerLevel level) {
		if (age(0) > Math.min(RipTuning.STUCK.ticks(), 200)) breakUp(level);
	}

	/** Into its blocks' own drops where each lies. */
	public void breakUp(ServerLevel level) {
		ServerPlayer player = holder(level);
		for (Piece p : pieces()) {
			Vec3 at = world(corner(p).add(0.5, 0.5, 0.5));
			BlockPos pos = BlockPos.containing(at);
			for (ItemStack drop : Block.getDrops(p.state, level, pos, null, player, ItemStack.EMPTY))
				Block.popResource(level, pos.getY() < level.getMinY() ? blockPosition() : nearAir(level, pos), drop);
			if ((p.dx + p.dy + p.dz & 1) == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), at.x, at.y, at.z, 3, 0.3, 0.3, 0.3, 0.05);
		}
		level.playSound(null, getX(), getY(), getZ(), ToolSounds.TREE_THUD, SoundSource.BLOCKS, 1f, 0.8f);
		discard();
	}

	private static BlockPos nearAir(ServerLevel level, BlockPos pos) {
		BlockPos p = pos;
		for (int i = 0; i < 4 && !level.getBlockState(p).getCollisionShape(level, p).isEmpty(); i++) p = p.above();
		return p;
	}

	/** What it carries, as entity ids (tests). */
	public List<Entity> carrying() {
		List<Entity> out = new ArrayList<>();
		if (level() instanceof ServerLevel level) for (Carried c : carried) {
			Entity e = level.getEntity(c.id);
			if (e != null) out.add(e);
		}
		return out;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide() && level() instanceof ServerLevel level) {
			ServerPlayer p = holder(level);
			TreeRip.forget(this);
			if (p != null) {
				TreeRip.slow(p, false);
				TreeRip.reslot(p);
			}
		}
		super.remove(reason);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 192 * 192;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		entityData.set(BLOCKS, in.getStringOr("blocks", ""));
		entityData.set(POINT, in.getIntOr("point", 0));
		entityData.set(MASS, in.getFloatOr("tonnes", 1f));
		entityData.set(WAY, in.getFloatOr("way", 0f));
		entityData.set(TILT, in.getFloatOr("tilt", 90f));
		// Back from a save it lies where it was, and breaks up in time.
		entityData.set(STATE, LYING);
		entityData.set(SINCE, (int) level().getGameTime());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putString("blocks", entityData.get(BLOCKS));
		out.putInt("point", point());
		out.putFloat("tonnes", tonnes());
		out.putFloat("way", way());
		out.putFloat("tilt", tilt());
	}
}
