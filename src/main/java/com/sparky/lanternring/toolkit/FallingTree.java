package com.sparky.lanternring.toolkit;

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
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT (J, 16 Dec: "fells the whole tree with a fall", "trees fall by chop side"): a cut tree, every log and leaf of it,
 * tipping over as one piece about the cut. It stands where the cut was (its position is the hinge: the kerf's middle on the
 * side it falls to) and leans its blocks over that hinge by {@link #angle(float)}, a falling pole's swing (slow to start, fast
 * at the end) worked out the same way on the server and on every client from the game time it started. The server knows
 * where it lands (the first lean at which a log would sit in solid ground), hurts what it lands on, and then breaks into
 * its blocks' own drops where each one lay. All state is the server's; clients only draw it.
 */
public class FallingTree extends Entity {
	/** The blocks: "stateId,dx,dy,dz;..." from the cut block, logs first. */
	private static final EntityDataAccessor<String> BLOCKS = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.STRING);
	/** Which way it falls: degrees, the way is (sin, 0, cos). */
	private static final EntityDataAccessor<Float> WAY = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.FLOAT);
	/** The lean it lands at, degrees. */
	private static final EntityDataAccessor<Float> LAND = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.FLOAT);
	/** The game time it began to fall. */
	private static final EntityDataAccessor<Integer> START = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.INT);
	/** The cut block (the blocks are kept from it). */
	private static final EntityDataAccessor<BlockPos> CUT = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.BLOCK_POS);
	/** How long it is, blocks (sets how fast it swings). */
	private static final EntityDataAccessor<Float> TALL = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.FLOAT);

	/** Ticks it lies still after landing (the bounce) before it breaks up. */
	public static final int SETTLE = 12;
	private static final double G = 9.8;

	public record Piece(BlockState state, int dx, int dy, int dz, boolean log) {
	}

	private List<Piece> pieces;
	private String piecesFrom;
	private float[] table;
	private float tableFor = -1;
	private int landedAt = -1;
	private final Set<UUID> struck = new HashSet<>();
	private UUID by;
	private ItemStack tool = ItemStack.EMPTY;

	public FallingTree(EntityType<? extends FallingTree> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(BLOCKS, "");
		b.define(WAY, 0f);
		b.define(LAND, 90f);
		b.define(START, 0);
		b.define(CUT, BlockPos.ZERO);
		b.define(TALL, 6f);
	}

	/** Sets it up (server, before it is added). */
	public void setup(BlockPos cut, List<Piece> pieces, float wayDeg, float tall, float land, int start, ServerPlayer by, ItemStack tool) {
		StringBuilder s = new StringBuilder();
		for (Piece p : pieces) {
			if (!s.isEmpty()) s.append(';');
			s.append(Block.getId(p.state)).append(',').append(p.dx).append(',').append(p.dy).append(',').append(p.dz);
		}
		entityData.set(BLOCKS, s.toString());
		entityData.set(WAY, wayDeg);
		entityData.set(LAND, land);
		entityData.set(START, start);
		entityData.set(CUT, cut);
		entityData.set(TALL, tall);
		this.by = by == null ? null : by.getUUID();
		this.tool = tool == null ? ItemStack.EMPTY : tool.copy();
	}

	public List<Piece> pieces() {
		String s = entityData.get(BLOCKS);
		if (pieces == null || !s.equals(piecesFrom)) {
			List<Piece> out = new ArrayList<>();
			if (!s.isEmpty()) for (String one : s.split(";")) {
				String[] f = one.split(",");
				if (f.length < 4) continue;
				BlockState st = Block.stateById(Integer.parseInt(f[0]));
				out.add(new Piece(st, Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), st.is(BlockTags.LOGS)));
			}
			pieces = out;
			piecesFrom = s;
		}
		return pieces;
	}

	public float way() {
		return entityData.get(WAY);
	}

	public float land() {
		return entityData.get(LAND);
	}

	public BlockPos cut() {
		return entityData.get(CUT);
	}

	/** Ticks since it began to fall (with the partial tick). */
	public float age(float partial) {
		return (int) level().getGameTime() - entityData.get(START) + partial;
	}

	/** How far over it leans, degrees, at {@code t} ticks after it began; the same on every side. */
	public float angle(float t) {
		float land = land();
		float[] tab = table();
		int n = tab.length;
		if (t < 0) return tab[0];
		if (t < n - 1) {
			int i = (int) t;
			return Mth.lerp(t - i, tab[i], tab[i + 1]);
		}
		// Landed: a short bounce, then still.
		float after = t - (n - 1);
		float bounce = (float) (Math.exp(-after * 0.35) * Math.abs(Math.sin(after * 0.9)) * Math.min(6, 2 + entityData.get(TALL) * 0.3));
		return land - bounce;
	}

	/** Ticks from the start until it lands. */
	public int fallTicks() {
		return table().length - 1;
	}

	private float[] table() {
		float tall = Math.max(2, entityData.get(TALL)), land = land();
		float key = tall * 1000 + land;
		if (table != null && tableFor == key) return table;
		// A pole hinged at its foot: theta'' = 3g/(2L) sin(theta), from a small lean. Four steps a tick.
		List<Float> out = new ArrayList<>();
		double th = Math.toRadians(1.2), w = 0.12, k = 3 * G / (2 * tall), dt = 0.05 / 4;
		out.add((float) Math.toDegrees(th));
		while (Math.toDegrees(th) < land && out.size() < 400) {
			for (int i = 0; i < 4; i++) {
				w += k * Math.sin(th) * dt;
				th += w * dt;
			}
			out.add((float) Math.min(land, Math.toDegrees(th)));
		}
		table = new float[out.size()];
		for (int i = 0; i < table.length; i++) table[i] = out.get(i);
		tableFor = key;
		return table;
	}

	/** Where a piece's middle is at this lean (world). */
	public Vec3 placed(Piece p, float angleDeg) {
		BlockPos c = cut();
		Vec3 rel = new Vec3(c.getX() + p.dx + 0.5 - getX(), c.getY() + p.dy + 0.5 - getY(), c.getZ() + p.dz + 0.5 - getZ());
		return position().add(tip(rel, way(), angleDeg));
	}

	/** {@code v} leant over by {@code angleDeg} toward the way {@code wayDeg}. */
	public static Vec3 tip(Vec3 v, float wayDeg, float angleDeg) {
		double phi = Math.toRadians(wayDeg), th = Math.toRadians(angleDeg);
		// Turn the way onto +Z, tip about X, turn back (the renderer does the same three turns).
		double s = Math.sin(-phi), c = Math.cos(-phi);
		double x = v.x * c + v.z * s, z = -v.x * s + v.z * c, y = v.y;
		double y2 = y * Math.cos(th) - z * Math.sin(th), z2 = y * Math.sin(th) + z * Math.cos(th);
		s = Math.sin(phi);
		c = Math.cos(phi);
		return new Vec3(x * c + z2 * s, y2, -x * s + z2 * c);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) return;
		float t = age(0);
		List<Piece> ps = pieces();
		if (ps.isEmpty() || t > fallTicks() + SETTLE + 40) {
			discard();
			return;
		}
		if (t <= fallTicks()) {
			// Whatever the falling logs sweep through is struck, harder the faster it is going.
			float a0 = angle(t - 1), a1 = angle(t);
			double speed = Math.toRadians(a1 - a0) * 20;
			if (speed > 0.8) strike(level, a1, speed);
		}
		if (landedAt < 0 && t >= fallTicks()) land(level);
		if (landedAt >= 0 && t >= fallTicks() + SETTLE) breakUp(level);
	}

	private void strike(ServerLevel level, float angle, double speed) {
		AABB all = null;
		List<AABB> boxes = new ArrayList<>();
		for (Piece p : pieces()) {
			if (!p.log) continue;
			Vec3 at = placed(p, angle);
			AABB b = new AABB(at.x - 0.55, at.y - 0.55, at.z - 0.55, at.x + 0.55, at.y + 0.55, at.z + 0.55);
			boxes.add(b);
			all = all == null ? b : all.minmax(b);
		}
		if (all == null) return;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, all, x -> x.isAlive() && !struck.contains(x.getUUID()))) {
			for (AABB b : boxes) {
				if (!b.intersects(e.getBoundingBox())) continue;
				struck.add(e.getUUID());
				float hurt = (float) Math.min(30, 2 + speed * 2.2 + Math.min(14, logs() * 0.6));
				DamageSource src = level.damageSources().fallingBlock(this);
				e.hurtServer(level, src, hurt);
				Vec3 away = tip(new Vec3(0, 0, 1), way(), 0);
				e.push(away.x * 0.6, 0.25, away.z * 0.6);
				e.needsSync = true;
				break;
			}
		}
	}

	private int logs() {
		int n = 0;
		for (Piece p : pieces()) if (p.log) n++;
		return n;
	}

	private void land(ServerLevel level) {
		landedAt = (int) level.getGameTime();
		float a = land();
		strike(level, a, 6);
		Vec3 mid = null;
		int n = 0;
		for (Piece p : pieces()) {
			Vec3 at = placed(p, a);
			if (p.log) {
				mid = mid == null ? at : mid.add(at);
				n++;
			}
			if ((p.dx * 7 + p.dy * 13 + p.dz * 3 & 3) == 0 || p.log)
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), at.x, at.y, at.z, p.log ? 6 : 4, 0.4, 0.3, 0.4, 0.15);
		}
		if (mid == null) mid = position();
		else mid = mid.scale(1.0 / n);
		level.playSound(null, mid.x, mid.y, mid.z, ToolSounds.TREE_CRASH, SoundSource.BLOCKS, Math.min(3f, 1.2f + logs() * 0.08f), 0.9f + random.nextFloat() * 0.15f);
		// The ground shakes for anyone close (a small camera knock is the client's: see ToolkitClient).
		level.sendParticles(ParticleTypes.POOF, mid.x, mid.y - 0.5, mid.z, 20, 1.5, 0.2, 1.5, 0.02);
		com.sparky.lanternring.trees.rip.Reactions.felled(level, mid, logs(), this); // 🌳 TREERIP: animals run from the landing
	}

	private void breakUp(ServerLevel level) {
		float a = land();
		ServerPlayer player = by == null ? null : level.getServer().getPlayerList().getPlayer(by);
		for (Piece p : pieces()) {
			Vec3 at = placed(p, a);
			BlockPos pos = BlockPos.containing(at);
			for (ItemStack drop : Block.getDrops(p.state, level, pos, null, player, p.log ? ItemStack.EMPTY : tool)) {
				Block.popResource(level, pos.getY() < level.getMinY() ? blockPosition() : nearAir(level, pos), drop);
			}
			if (!p.log && (p.dx + p.dy + p.dz & 1) == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.state), at.x, at.y, at.z, 3, 0.3, 0.3, 0.3, 0.05);
		}
		level.playSound(null, getX(), getY(), getZ(), ToolSounds.TREE_THUD, SoundSource.BLOCKS, 1f, 0.8f);
		discard();
	}

	/** The block itself if it is free, else the first free one above it (drops never spawn inside ground). */
	private static BlockPos nearAir(ServerLevel level, BlockPos pos) {
		BlockPos p = pos;
		for (int i = 0; i < 4 && !level.getBlockState(p).getCollisionShape(level, p).isEmpty(); i++) p = p.above();
		return p;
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
		return d < 160 * 160;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		entityData.set(BLOCKS, in.getStringOr("blocks", ""));
		entityData.set(WAY, in.getFloatOr("way", 0f));
		entityData.set(LAND, in.getFloatOr("land", 90f));
		entityData.set(TALL, in.getFloatOr("tall", 6f));
		entityData.set(CUT, BlockPos.of(in.getLongOr("cut", 0L)));
		// Picked up again after a save: it falls from the start of its swing.
		entityData.set(START, (int) level().getGameTime());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putString("blocks", entityData.get(BLOCKS));
		out.putFloat("way", way());
		out.putFloat("land", land());
		out.putFloat("tall", entityData.get(TALL));
		out.putLong("cut", cut().asLong());
	}
}
