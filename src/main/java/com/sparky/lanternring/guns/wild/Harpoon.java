package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * ⚡ WILDPOWERS · Chain harpoon head: flies out on its chain; bites into a body (mob or player) or a block. Hooked in a body: hold
 * use to reel it to you (a heavy one comes slower); let go and the chain holds it at that length like a leash; swing your view
 * with it close and it swings round you on the chain as a flail, smashing what it meets. Hooked in a block: hold use to reel
 * yourself to it; let go and you swing from it like a rope. Shift + use lets go. The chain is drawn between your hand and the
 * head on every client, taut or sagging by the synced length.
 */
public class Harpoon extends AbstractArrow {
	public static final int FLYING = 0, IN_BODY = 1, IN_BLOCK = 2, BACK = 3;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> IN = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> HOLDER = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<org.joml.Vector3fc> SPOT = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.VECTOR3);
	/** The chain's length now (it is drawn sagging when shorter than this, taut at it). */
	private static final EntityDataAccessor<Float> LENGTH = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> REELING = SynchedEntityData.defineId(Harpoon.class, EntityDataSerializers.BOOLEAN);
	/** Each player's harpoon out (server). */
	static final Map<UUID, Harpoon> OUT = new HashMap<>();

	private long reelUntil;
	private float lastYaw = Float.NaN;
	private final Map<Integer, Long> smashed = new HashMap<>();
	private int flailTicks;

	public Harpoon(EntityType<? extends Harpoon> type, Level level) {
		super(type, level);
	}

	public Harpoon(Level level, LivingEntity owner) {
		super(Wild.HARPOON, owner, level, new ItemStack(Wild.HARPOON_HEAD), null);
		pickup = Pickup.DISALLOWED;
		entityData.set(HOLDER, owner.getId());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(STATE, FLYING);
		b.define(IN, -1);
		b.define(HOLDER, -1);
		b.define(SPOT, new Vector3f());
		b.define(LENGTH, 0f);
		b.define(REELING, false);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public int hookedId() {
		return entityData.get(IN);
	}

	public int holderId() {
		return entityData.get(HOLDER);
	}

	public float length() {
		return entityData.get(LENGTH);
	}

	public boolean reeling() {
		return entityData.get(REELING);
	}

	/** Server: the holder is holding use this tick (reel). */
	public void reel() {
		reelUntil = level().getGameTime() + 2;
	}

	public Entity hooked() {
		int id = hookedId();
		return id < 0 ? null : level().getEntity(id);
	}

	/** Server: the chain lets go and the head comes back. */
	public void letGo() {
		if (state() == BACK) return;
		entityData.set(STATE, BACK);
		entityData.set(IN, -1);
		setNoPhysics(true);
		setNoGravity(true);
		level().playSound(null, getX(), getY(), getZ(), WildSounds.CHAIN_SNAP, SoundSource.PLAYERS, 0.8f, 1.1f);
	}

	@Override
	public void tick() {
		Entity owner = getOwner();
		if (!level().isClientSide()) {
			if (!(owner instanceof LivingEntity o) || !o.isAlive() || o.level() != level() || !(o.getMainHandItem().getItem() instanceof ChainHarpoonItem)) {
				done();
				return;
			}
			entityData.set(REELING, level().getGameTime() <= reelUntil);
		}
		int st = state();
		if (st == BACK) {
			if (owner != null) {
				Vec3 to = owner.getEyePosition().subtract(0, 0.4, 0).subtract(position());
				if (to.length() < 1.6) {
					if (!level().isClientSide()) done();
					return;
				}
				setDeltaMovement(to.normalize().scale(Math.min(2.6, to.length())));
				setPos(position().add(getDeltaMovement()));
			}
			baseTick();
			return;
		}
		if (st == IN_BODY) {
			Entity e = hooked();
			if (e != null) {
				setPos(place(e, entityData.get(SPOT)));
				setDeltaMovement(Vec3.ZERO);
			}
			if (!level().isClientSide() && owner instanceof LivingEntity o) body(o, e);
			baseTick();
			return;
		}
		super.tick();
		if (level().isClientSide() || !(owner instanceof LivingEntity o)) return;
		if (st == FLYING) {
			double d = distanceTo(o);
			entityData.set(LENGTH, (float) d);
			if (d > WildSettings.harpoonRange) letGo();
		} else if (st == IN_BLOCK || isInGround()) {
			if (st != IN_BLOCK) entityData.set(STATE, IN_BLOCK);
			anchored(o);
		}
	}

	private void done() {
		Entity o = getOwner();
		if (o != null) OUT.remove(o.getUUID(), this);
		discard();
	}

	/** Hooked in a body: reel it in, hold it on the chain, or swing it round as a flail. */
	private void body(LivingEntity o, Entity e) {
		ServerLevel level = (ServerLevel) level();
		if (e == null || e.isRemoved() || e instanceof LivingEntity le && !le.isAlive() && !Corpses.is(le)) {
			letGo();
			return;
		}
		Vec3 hand = o.getEyePosition().subtract(0, 0.35, 0);
		Vec3 c = e.getBoundingBox().getCenter();
		Vec3 to = hand.subtract(c);
		double dist = to.length();
		float len = length();
		float yaw = o.getYRot();
		float turn = Float.isNaN(lastYaw) ? 0 : Mth.wrapDegrees(yaw - lastYaw);
		lastYaw = yaw;
		double weight = e instanceof LivingEntity le ? MobTraits.weight(le) : 80;
		double k = Mth.clamp(80 / Math.max(5, weight), 0.15, 2.0);
		boolean flail = dist <= WildSettings.harpoonFlailReach && Math.abs(turn) > 7f;
		if (flail) {
			flailTicks = 8;
		} else if (flailTicks > 0) flailTicks--;
		if (flailTicks > 0 && dist <= WildSettings.harpoonFlailReach + 1) {
			// The flail: it goes round you at the chain's length, off its feet, as fast as your view turns.
			double r = Mth.clamp(dist, 2.2, WildSettings.harpoonFlailReach);
			Vec3 flat = c.subtract(o.position()).multiply(1, 0, 1);
			if (flat.lengthSqr() < 1e-4) flat = o.getLookAngle().multiply(1, 0, 1);
			flat = flat.normalize();
			double ang = Math.atan2(flat.z, flat.x) + Math.toRadians(turn) * 1.15;
			Vec3 want = o.position().add(Math.cos(ang) * r, o.getBbHeight() * 0.55 - e.getBbHeight() * 0.5, Math.sin(ang) * r);
			Vec3 v = want.subtract(e.position());
			Wild.push(e, v.scale(Math.min(1, 0.55 + 0.25 * k)));
			e.resetFallDistance();
			smash(level, o, e, v.length());
			if (level.getGameTime() % 6 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), WildSounds.CHAIN_WHOOSH, SoundSource.PLAYERS, 0.9f, 0.8f + (float) Math.min(0.6, v.length() * 0.3));
			if (o instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.harpoon_flail");
			WildFx.send(o, WildFx.HARPOON_FLAIL, 4, c, (float) Math.min(1, v.length()));
			entityData.set(LENGTH, (float) r);
			return;
		}
		if (reeling()) {
			// Reel: shorten the chain and bring it in, slower the heavier it is.
			len = (float) Math.max(1.6, Math.min(len, dist) - WildSettings.harpoonReel * k);
			entityData.set(LENGTH, len);
			Vec3 v = to.normalize().scale(WildSettings.harpoonReel * k * 1.2).add(0, e.onGround() ? 0.12 : 0.04, 0);
			if (dist > 1.8) Wild.push(e, e.getDeltaMovement().scale(0.3).add(v));
			e.resetFallDistance();
			if (level.getGameTime() % 4 == 0) level.playSound(null, o.getX(), o.getEyeY(), o.getZ(), WildSounds.CHAIN_REEL, SoundSource.PLAYERS, 0.7f, 0.9f + (float) k * 0.1f);
			if (o instanceof ServerPlayer sp && dist < 3) WhatsNew.done(sp, "wild.harpoon_reel");
			return;
		}
		// Slack or taut: the chain only stops it going further than its length.
		if (len < 0.5) entityData.set(LENGTH, len = (float) dist);
		if (dist > len + 0.2) {
			Vec3 dir = to.normalize();
			Vec3 v = e.getDeltaMovement();
			double out = -v.dot(dir);
			if (out > 0) v = v.add(dir.scale(out));
			Wild.push(e, v.add(dir.scale(Math.min(0.6, (dist - len) * 0.3 * k))));
		}
	}

	/** A flailed body into others: both hurt, the struck ones thrown and turned over. */
	private void smash(ServerLevel level, LivingEntity o, Entity swung, double speed) {
		if (speed < 0.35) return;
		long now = level.getGameTime();
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, swung.getBoundingBox().inflate(0.5), t -> t != o && t != swung && t.isAlive())) {
			Long last = smashed.get(hit.getId());
			if (last != null && now - last < 10) continue;
			smashed.put(hit.getId(), now);
			float dmg = (float) (WildSettings.harpoonFlailDamage * Math.min(2.2, speed));
			hit.setInvulnerableTime(0);
			hit.hurtServer(level, level.damageSources().mobAttack(o), dmg);
			if (swung instanceof LivingEntity sl) {
				sl.setInvulnerableTime(0);
				sl.hurtServer(level, level.damageSources().mobAttack(o), dmg * 0.5f);
			}
			Vec3 away = hit.position().subtract(swung.position()).multiply(1, 0, 1);
			away = away.lengthSqr() < 1e-4 ? swung.getDeltaMovement() : away.normalize();
			Wild.push(hit, away.scale(0.9 * Math.min(2, speed)).add(0, 0.45, 0));
			WildFx.tumble(hit, away.cross(new Vec3(0, 1, 0)), 26, 20);
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), WildSounds.FLAIL_HIT, SoundSource.PLAYERS, 1.3f, 0.8f + level.getRandom().nextFloat() * 0.3f);
			level.sendParticles(ParticleTypes.CRIT, hit.getX(), hit.getY() + hit.getBbHeight() * 0.5, hit.getZ(), 10, 0.3, 0.3, 0.3, 0.3);
			if (o instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.harpoon_smash");
		}
	}

	/** Hooked in a block: reel yourself to it, or swing from it like a rope. */
	private void anchored(LivingEntity o) {
		ServerLevel level = (ServerLevel) level();
		Vec3 to = position().subtract(o.getEyePosition().subtract(0, 0.35, 0));
		double dist = to.length();
		float len = length();
		o.resetFallDistance();
		if (reeling()) {
			len = (float) Math.max(1.2, Math.min(len, dist) - WildSettings.harpoonReel);
			entityData.set(LENGTH, len);
			if (dist > 1.4) Wild.push(o, o.getDeltaMovement().scale(0.35).add(to.normalize().scale(WildSettings.harpoonReel * 1.35)).add(0, 0.06, 0));
			else Wild.push(o, Vec3.ZERO);
			if (level.getGameTime() % 4 == 0) level.playSound(null, o.getX(), o.getEyeY(), o.getZ(), WildSounds.CHAIN_REEL, SoundSource.PLAYERS, 0.7f, 1.1f);
			WildFx.send(o, WildFx.HARPOON_REEL, 3, position(), 1);
			if (o instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.harpoon_wall");
			return;
		}
		if (len < 0.5) entityData.set(LENGTH, len = (float) dist);
		if (dist > len + 0.15) {
			// A rope: whatever takes you further out is taken away, and you swing round the hook.
			Vec3 dir = to.normalize();
			Vec3 v = o.getDeltaMovement();
			double out = -v.dot(dir);
			if (out > 0) Wild.push(o, v.add(dir.scale(out + Math.min(0.4, (dist - len) * 0.25))));
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		Entity t = hit.getEntity();
		if (!(level() instanceof ServerLevel level) || t == getOwner() || state() != FLYING) return;
		Entity owner = getOwner();
		if (t instanceof LivingEntity le) {
			le.setInvulnerableTime(0);
			le.hurtServer(level, level.damageSources().thrown(this, owner), (float) WildSettings.harpoonDamage);
		}
		Vec3 in = hit.getLocation();
		entityData.set(SPOT, local(t, in));
		entityData.set(IN, t.getId());
		entityData.set(STATE, IN_BODY);
		entityData.set(LENGTH, owner == null ? 4f : (float) owner.distanceTo(t));
		setDeltaMovement(Vec3.ZERO);
		setNoGravity(true);
		level.playSound(null, in.x, in.y, in.z, WildSounds.HARPOON_HOOK, SoundSource.PLAYERS, 1.2f, 0.9f + random.nextFloat() * 0.2f);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, in.x, in.y, in.z, 4, 0.1, 0.1, 0.1, 0.1);
		if (owner != null) WildFx.send(owner, WildFx.HARPOON_HOOK, 8, in, 1);
		if (t instanceof ServerPlayer victim) WildFx.send(victim, WildFx.HARPOON_HOOK, 8, in, 0.6f);
		if (owner instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.harpoon_hook");
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (!(level() instanceof ServerLevel level)) return;
		entityData.set(STATE, IN_BLOCK);
		Entity owner = getOwner();
		entityData.set(LENGTH, owner == null ? 4f : (float) owner.distanceTo(this));
		level.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 8, 0.05, 0.05, 0.05, 0.2);
		if (owner != null) WildFx.send(owner, WildFx.HARPOON_HOOK, 6, position(), 0.5f);
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return WildSounds.HARPOON_CLANG;
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Wild.HARPOON_HEAD);
	}

	@Override
	protected boolean tryPickup(Player player) {
		return false;
	}

	@Override
	public void playerTouch(Player player) {
	}

	/** The world spot of a point in a body's own frame (as the thrown axe does it). */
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
		d = new Vec3(d.x, Mth.clamp(d.y, 0.1, e.getBbHeight() * 0.95), d.z);
		return new Vector3f((float) (d.x * rx + d.z * rz), (float) d.y, (float) (d.x * fx + d.z * fz));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		// A harpoon is never kept across a reload: its chain went with its holder.
		discard();
	}
}
