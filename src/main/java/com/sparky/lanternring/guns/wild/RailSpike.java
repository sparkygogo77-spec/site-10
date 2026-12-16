package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * ⚡ WILDPOWERS · Rail spike: an iron spike driven into a wall or a tree. It may hold a body pinned to the wall on it: the body is
 * kept where the spike went through it (its back to the wall, at the height it was hit), a living one writhing and bleeding until
 * it tears free (sooner the heavier it is), a player for a moment, a dead one for as long as the spike stays. The hole round it
 * glows red-hot for the first seconds and smokes as it cools. Use on it to pull it out (you get the spike back).
 */
public class RailSpike extends Entity {
	private static final EntityDataAccessor<Integer> PINNED = SynchedEntityData.defineId(RailSpike.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<org.joml.Vector3fc> DIR = SynchedEntityData.defineId(RailSpike.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<org.joml.Vector3fc> FROM = SynchedEntityData.defineId(RailSpike.class, EntityDataSerializers.VECTOR3);
	/** Ticks the hole glows (it cools over them). */
	public static final int HOT = 200;
	private static final Set<RailSpike> LIVE = new HashSet<>();

	/** Where in the pinned body the spike went (from its feet), and how long it has hung. */
	private Vec3 spot = Vec3.ZERO;
	private int hung;
	private boolean wasNoGravity;

	public RailSpike(EntityType<? extends RailSpike> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	public RailSpike(Level level, Vec3 at, Vec3 dir, Vec3 from) {
		this(Wild.RAIL_SPIKE_ENTITY, level);
		setPos(at);
		entityData.set(DIR, dir.normalize().toVector3f());
		entityData.set(FROM, from.toVector3f());
		setYRot((float) (Mth.atan2(dir.x, dir.z) * Mth.RAD_TO_DEG));
		setXRot((float) (Mth.atan2(dir.y, dir.horizontalDistance()) * Mth.RAD_TO_DEG));
	}

	public static void registerTicks() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(s -> LIVE.clear());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(PINNED, -1);
		b.define(DIR, new Vector3f(0, 0, 1));
		b.define(FROM, new Vector3f());
	}

	public Vec3 dir() {
		return new Vec3(entityData.get(DIR));
	}

	/** Where the shot came from (the tracer's start). */
	public Vec3 from() {
		return new Vec3(entityData.get(FROM));
	}

	public int pinned() {
		return entityData.get(PINNED);
	}

	/** How hot the hole still is, 1 just struck, 0 cold. */
	public float heat(float partial) {
		return Mth.clamp(1 - (tickCount + partial) / HOT, 0, 1);
	}

	/** Pins {@code e} on this spike where the spike went through it ({@code at}). */
	public void pin(LivingEntity e, Vec3 at) {
		spot = new Vec3(0, Mth.clamp(at.y - e.getY(), 0.1, e.getBbHeight() * 0.9), 0);
		entityData.set(PINNED, e.getId());
		wasNoGravity = e.isNoGravity();
		e.setNoGravity(true);
		hung = 0;
		hold(e);
		if (e instanceof Player p) WildFx.send(p, WildFx.PINNED, (int) (WildSettings.railPinPlayerSeconds * 20), position(), 1);
		LIVE.add(this);
	}

	/** Where the pinned body is kept: its back to the wall, the spike through it at the height it was hit. */
	private Vec3 holdAt(LivingEntity e) {
		Vec3 d = dir();
		Vec3 back = position().subtract(d.multiply(1, 0, 1).normalize().scale(e.getBbWidth() * 0.5 + 0.06));
		return new Vec3(back.x, back.y - spot.y, back.z);
	}

	private void hold(LivingEntity e) {
		Wild.place(e, holdAt(e));
		e.setDeltaMovement(Vec3.ZERO);
		e.resetFallDistance();
	}

	/** Lets the pinned body go: it slides off the spike and drops. */
	public void unpin() {
		int id = pinned();
		if (id < 0) return;
		entityData.set(PINNED, -1);
		Entity e = level().getEntity(id);
		if (e instanceof LivingEntity le) {
			le.setNoGravity(wasNoGravity);
			Wild.push(le, dir().scale(-0.25).add(0, 0.05, 0));
			if (le instanceof Mob m && le.isAlive()) m.setNoAi(false);
		}
		LIVE.remove(this);
	}

	/** How long a living one hangs before it tears free: a heavy body tears free sooner. */
	private int hangTicks(LivingEntity e) {
		if (e instanceof Player) return (int) (WildSettings.railPinPlayerSeconds * 20);
		double k = Mth.clamp(80 / Math.max(5, MobTraits.weight(e)), 0.25, 2.5);
		return (int) (WildSettings.railPinSeconds * 20 * k);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) return;
		if (tickCount < HOT && tickCount % 4 == 0) {
			float h = heat(0);
			level.sendParticles(h > 0.5 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, getX(), getY(), getZ(), 1, 0.03, 0.03, 0.03, 0.01);
			if (tickCount % 20 == 0) level.playSound(null, getX(), getY(), getZ(), WildSounds.RAIL_SIZZLE, SoundSource.BLOCKS, 0.5f * h + 0.1f, 1f);
		}
		int id = pinned();
		if (id >= 0) {
			Entity e = level.getEntity(id);
			if (!(e instanceof LivingEntity le) || e.isRemoved() || !le.isAlive() && !Corpses.is(le)) {
				unpin();
			} else {
				hung++;
				hold(le);
				if (le.isAlive()) {
					if (le instanceof Mob m) {
						// Writhing on the spike: it twists, kicks and bleeds.
						m.setYRot(m.getYRot() + (float) random.nextGaussian() * 9f);
						m.yBodyRot = m.getYRot();
						if (hung % 30 == 0) {
							le.setInvulnerableTime(0);
							le.hurtServer(level, level.damageSources().generic(), 1f);
						}
					}
					if (hung >= hangTicks(le)) {
						level.playSound(null, le.getX(), le.getY(), le.getZ(), WildSounds.RAIL_HIT_FLESH, SoundSource.HOSTILE, 0.8f, 0.6f);
						unpin();
					}
				}
			}
		}
		if (tickCount > WildSettings.railSpikeSeconds * 20) {
			unpin();
			discard();
		}
	}

	@Override
	public InteractionResult interact(Player p, InteractionHand hand, Vec3 at) {
		if (level().isClientSide()) return InteractionResult.SUCCESS;
		unpin();
		if (!p.isCreative() && !p.getInventory().add(new ItemStack(Wild.RAIL_SPIKE))) {
			level().addFreshEntity(new ItemEntity(level(), getX(), getY(), getZ(), new ItemStack(Wild.RAIL_SPIKE)));
		}
		level().playSound(null, getX(), getY(), getZ(), WildSounds.HARPOON_CLANG, SoundSource.PLAYERS, 0.6f, 1.6f);
		discard();
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		return false;
	}

	@Override
	public void remove(RemovalReason why) {
		if (!level().isClientSide()) unpin();
		super.remove(why);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		in.read("dir", net.minecraft.world.phys.Vec3.CODEC).ifPresent(d -> entityData.set(DIR, d.toVector3f()));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.store("dir", net.minecraft.world.phys.Vec3.CODEC, dir());
	}
}
