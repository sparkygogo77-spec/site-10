package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.WoundRules;
import java.util.List;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 🪚 TOOLKIT (J, 16 Dec: "throwable axe that spins and sticks"): a thrown axe. It turns end over end as it flies (a whoosh each
 * turn), bites into wood and soft blocks blade first and stays there until you take it back (walk into it), clanks off stone and
 * drops, and into a body it goes deep: it hurts by its weight and speed, leaves a wound where it went in, and rides in the body
 * (at the spot it hit, turning with it) until the body falls or a few seconds pass. All on the server; clients draw it from the
 * synced spin start, the stuck body and the spot.
 */
public class ThrownAxe extends AbstractArrow {
	private static final EntityDataAccessor<ItemStack> AXE = SynchedEntityData.defineId(ThrownAxe.class, EntityDataSerializers.ITEM_STACK);
	/** The body it is in (entity id), or -1. */
	private static final EntityDataAccessor<Integer> IN = SynchedEntityData.defineId(ThrownAxe.class, EntityDataSerializers.INT);
	/** Where in that body (its own frame: right, up, forward from its feet, turned with its body). */
	private static final EntityDataAccessor<org.joml.Vector3fc> SPOT = SynchedEntityData.defineId(ThrownAxe.class, EntityDataSerializers.VECTOR3);
	/** The turn it stopped at (degrees), so it stays at the angle it bit in. */
	private static final EntityDataAccessor<Float> STOPPED = SynchedEntityData.defineId(ThrownAxe.class, EntityDataSerializers.FLOAT);
	/** Turns a tick (degrees) while it flies. */
	public static final float SPIN = 38f;

	private int inFor;
	private boolean clanked;

	public ThrownAxe(EntityType<? extends ThrownAxe> type, Level level) {
		super(type, level);
	}

	public ThrownAxe(Level level, LivingEntity owner, ItemStack axe) {
		super(Toolkit.THROWN_AXE, owner, level, axe, null);
		entityData.set(AXE, axe.copy());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(AXE, new ItemStack(Items.IRON_AXE));
		b.define(IN, -1);
		b.define(SPOT, new Vector3f());
		b.define(STOPPED, -1f);
	}

	/** What you get back when you take it (the axe as it is after the throw). */
	public void setPickup(ItemStack s) {
		setPickupItemStack(s);
		entityData.set(AXE, s.copy());
	}

	public ItemStack axe() {
		return entityData.get(AXE);
	}

	/** The turn it shows (degrees): spinning while it flies, still once it bit. */
	public float turn(float partial) {
		float s = entityData.get(STOPPED);
		if (s >= 0) return s;
		return (tickCount + partial) * SPIN;
	}

	public int stuckIn() {
		return entityData.get(IN);
	}

	public org.joml.Vector3fc spot() {
		return entityData.get(SPOT);
	}

	public boolean bitIn() {
		return isInGround() || stuckIn() >= 0;
	}

	@Override
	public void tick() {
		int in = stuckIn();
		if (in >= 0) {
			Entity e = level().getEntity(in);
			if (e != null) {
				Vec3 at = place(e, spot());
				setPos(at);
				setDeltaMovement(Vec3.ZERO);
			}
			if (!level().isClientSide()) {
				inFor++;
				boolean down = e == null || !e.isAlive() && !(e instanceof LivingEntity l && Corpses.is(l)) || e.isRemoved();
				if (down || inFor > 160) loose();
			}
			// Still counts its age (despawn) but no flight while in a body.
			baseTick();
			return;
		}
		super.tick();
		if (!level().isClientSide() && !isInGround() && tickCount % Math.max(1, (int) (360 / SPIN)) == 0 && getDeltaMovement().lengthSqr() > 0.2)
			level().playSound(null, getX(), getY(), getZ(), ToolSounds.AXE_SPIN, SoundSource.PLAYERS, 0.6f, 0.9f + random.nextFloat() * 0.25f);
	}

	/** The world spot of a point in a body's own frame. */
	public static Vec3 place(Entity e, org.joml.Vector3fc spot) {
		float yaw = e instanceof LivingEntity l ? l.yBodyRot : e.getYRot();
		double r = Math.toRadians(yaw);
		double fx = -Math.sin(r), fz = Math.cos(r), rx = -fz, rz = fx;
		return e.position().add(rx * spot.x() + fx * spot.z(), spot.y(), rz * spot.x() + fz * spot.z());
	}

	private static Vector3f local(Entity e, Vec3 at) {
		float yaw = e instanceof LivingEntity l ? l.yBodyRot : e.getYRot();
		double r = Math.toRadians(yaw);
		double fx = -Math.sin(r), fz = Math.cos(r), rx = -fz, rz = fx;
		Vec3 d = at.subtract(e.position());
		return new Vector3f((float) (d.x * rx + d.z * rz), (float) d.y, (float) (d.x * fx + d.z * fz));
	}

	/** Out of the body: it drops to the ground to be picked up. */
	private void loose() {
		entityData.set(IN, -1);
		entityData.set(STOPPED, -1f);
		setDeltaMovement(new Vec3(random.nextGaussian() * 0.05, 0.12, random.nextGaussian() * 0.05));
		setNoGravity(false);
		inFor = 0;
	}

	/** How hard this axe hits (its tool's speed on wood stands for its weight and edge). */
	public static double power(ItemStack axe) {
		float speed = axe.getDestroySpeed(net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
		return 0.6 + Math.min(12, speed) / 6.0;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		Entity target = hit.getEntity();
		if (!(level() instanceof ServerLevel level) || !(target instanceof LivingEntity e) || target == getOwner()) {
			super.onHitEntity(hit);
			return;
		}
		Vec3 v = getDeltaMovement();
		double speed = v.length(), p = power(axe());
		float hurt = (float) Mth.clamp((3.5 + p * 2.6) * Math.min(1.3, speed / 1.8), 2, 16);
		Entity owner = getOwner();
		e.hurtServer(level, level.damageSources().thrown(this, owner), hurt);
		// The wound where it went in (the body's own rules: blood, a limb cut, a hide that stops it).
		Vec3 from = position().subtract(v.scale(1.5)), to = position().add(v.scale(1.5));
		List<BodyMap.Hit> hits = BodyMap.trace(e, from, to);
		Vec3 in = hit.getLocation();
		if (!hits.isEmpty()) {
			in = hits.get(0).in();
			WoundRules.hit(level, owner instanceof ServerPlayer sp ? sp : null, e, hits.get(0), v.normalize(), 0.25 + p * 0.25, 0.3 + p * 0.3, 0.5);
		}
		level.playSound(null, in.x, in.y, in.z, ToolSounds.AXE_BITE, SoundSource.PLAYERS, 1f, 0.85f + random.nextFloat() * 0.2f);
		e.push(v.x * 0.15, 0.05, v.z * 0.15);
		e.needsSync = true;
		if (e.isAlive() || Corpses.is(e)) {
			// Rides in the body where it bit.
			entityData.set(STOPPED, Mth.wrapDegrees(turn(0)) + 360);
			entityData.set(SPOT, local(e, in.add(v.normalize().scale(0.15))));
			entityData.set(IN, e.getId());
			setDeltaMovement(Vec3.ZERO);
			setNoGravity(true);
			inFor = 0;
		} else {
			setDeltaMovement(v.scale(-0.08).add(0, 0.1, 0));
		}
		if (owner instanceof ServerPlayer sp) com.sparky.lanternring.WhatsNew.done(sp, "toolkit.axe_throw");
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		BlockState s = level().getBlockState(hit.getBlockPos());
		boolean soft = s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.MINEABLE_WITH_AXE) || s.is(BlockTags.MINEABLE_WITH_SHOVEL)
				|| s.is(BlockTags.LEAVES) || s.is(BlockTags.WOOL);
		if (!soft && !clanked) {
			// Stone and metal: it clanks off and tumbles down.
			clanked = true;
			Vec3 v = getDeltaMovement();
			Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
			Vec3 out = v.subtract(n.scale(2 * v.dot(n))).scale(0.25);
			setDeltaMovement(out);
			if (level() instanceof ServerLevel level) {
				level.playSound(null, getX(), getY(), getZ(), ToolSounds.AXE_CLANK, SoundSource.PLAYERS, 1f, 0.9f + random.nextFloat() * 0.2f);
				level.sendParticles(ParticleTypes.CRIT, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, 6, 0.05, 0.05, 0.05, 0.2);
			}
			return;
		}
		// Blade first into it: stays at the turn it had.
		float t = Mth.wrapDegrees(turn(0));
		entityData.set(STOPPED, t + 360);
		super.onHitBlock(hit);
		if (level() instanceof ServerLevel level) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, 10, 0.08, 0.08, 0.08, 0.12);
			if (getOwner() instanceof ServerPlayer sp) com.sparky.lanternring.WhatsNew.done(sp, "toolkit.axe_throw");
		}
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return clanked ? ToolSounds.TREE_THUD : ToolSounds.AXE_STICK;
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Items.IRON_AXE);
	}

	@Override
	protected ItemStack getPickupItem() {
		return axe().copy();
	}

	@Override
	protected boolean tryPickup(Player player) {
		return stuckIn() < 0 && super.tryPickup(player);
	}

	@Override
	public void playerTouch(Player player) {
		// Walking into it takes it back, wherever it bit (not out of a body that still walks).
		if (stuckIn() >= 0) return;
		if (isInGround() || clanked && onGround() || tickCount > 10) super.playerTouch(player);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.store("axe", ItemStack.CODEC, axe());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		in.read("axe", ItemStack.CODEC).ifPresent(a -> entityData.set(AXE, a));
	}
}
