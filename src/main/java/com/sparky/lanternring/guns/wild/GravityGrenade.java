package com.sparky.lanternring.guns.wild;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.body.MobTraits;
import com.sparky.lanternring.powers.wild.Wild;
import com.sparky.lanternring.powers.wild.WildFx;
import com.sparky.lanternring.powers.wild.WildSettings;
import com.sparky.lanternring.powers.wild.WildSounds;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * ⚡ WILDPOWERS · Gravity well grenade: thrown, it flies in an arc; where it lands (or what it hits, or after three seconds in the
 * air) it lifts a little off the ground and opens. For four seconds it pulls in every mob, player, dropped item and loose block near
 * (torn up from the ground as real falling blocks) into a ball turning round it, faster as they come in, hurting the living a little
 * as they grind. Then it flings everything outward at once: bodies thrown and turned over, the blocks arcing away to land as blocks.
 */
public class GravityGrenade extends ThrowableItemProjectile {
	private static final EntityDataAccessor<Integer> ARMED = SynchedEntityData.defineId(GravityGrenade.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<org.joml.Vector3fc> CENTER = SynchedEntityData.defineId(GravityGrenade.class, EntityDataSerializers.VECTOR3);
	/** Ticks it rises before it pulls. */
	public static final int RISE = 8;
	/** Ticks of spin speed in degrees at the ball. */
	public static final float SPIN = 22f;

	private final Set<Entity> held = new LinkedHashSet<>();
	private final List<BlockPos> toTear = new ArrayList<>();
	private int torn;
	/** What the fling threw (tests). */
	public int flung = -1;

	public GravityGrenade(EntityType<? extends GravityGrenade> type, Level level) {
		super(type, level);
	}

	public GravityGrenade(Level level, LivingEntity owner, ItemStack stack) {
		super(Wild.GRAVITY_GRENADE, owner, level, stack);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(ARMED, -1);
		b.define(CENTER, new Vector3f());
	}

	@Override
	protected Item getDefaultItem() {
		return Wild.GRAVITY_GRENADE_ITEM;
	}

	/** The tick it opened at, or -1 while it flies. */
	public int armedAt() {
		return entityData.get(ARMED);
	}

	public boolean armed() {
		return armedAt() >= 0;
	}

	public Vec3 center() {
		return new Vec3(entityData.get(CENTER));
	}

	/** Ticks since it opened (0 while it flies). */
	public float open(float partial) {
		return armed() ? tickCount + partial - armedAt() : 0;
	}

	public int pullTicks() {
		return (int) (WildSettings.wellSeconds * 20);
	}

	public Set<Entity> held() {
		return held;
	}

	@Override
	public void tick() {
		if (!armed()) {
			super.tick();
			if (!level().isClientSide() && tickCount > 60) arm(position());
			return;
		}
		// Open: it hangs at its centre, rising there first.
		Vec3 c = center();
		float age = open(0);
		Vec3 hang = age < RISE ? position().lerp(c, 0.35) : c;
		setDeltaMovement(Vec3.ZERO);
		setPos(hang);
		baseTick();
		if (!(level() instanceof ServerLevel level)) return;
		int a = (int) age;
		if (a >= RISE && a < RISE + pullTicks()) pull(level, a - RISE);
		if (a == RISE + pullTicks()) burst(level);
		if (a > RISE + pullTicks() + 2) discard();
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (level().isClientSide() || armed()) return;
		Vec3 at = hit.getLocation();
		if (hit instanceof BlockHitResult b) at = at.add(Vec3.atLowerCornerOf(b.getDirection().getUnitVec3i()).scale(0.3));
		if (hit instanceof EntityHitResult e) at = e.getEntity().getBoundingBox().getCenter();
		arm(at);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		// No damage of its own: what it does is the well.
	}

	private void arm(Vec3 at) {
		if (armed()) return;
		ServerLevel level = (ServerLevel) level();
		setNoGravity(true);
		setDeltaMovement(Vec3.ZERO);
		setPos(at);
		Vec3 c = at.add(0, 1.6, 0);
		entityData.set(CENTER, c.toVector3f());
		entityData.set(ARMED, tickCount);
		level.playSound(null, c.x, c.y, c.z, WildSounds.WELL_ARM, SoundSource.PLAYERS, 1.6f, 1f);
		gatherBlocks(level, c);
		if (getOwner() instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.well_open");
	}

	/** The loose blocks round it, nearest and highest (open to the sky) first. */
	private void gatherBlocks(ServerLevel level, Vec3 c) {
		double reach = WildSettings.wellReach * 0.55;
		int n = (int) Math.ceil(reach);
		BlockPos base = BlockPos.containing(c);
		List<BlockPos> all = new ArrayList<>();
		for (int dx = -n; dx <= n; dx++)
			for (int dy = -n - 2; dy <= n; dy++)
				for (int dz = -n; dz <= n; dz++) {
					BlockPos p = base.offset(dx, dy, dz);
					if (Vec3.atCenterOf(p).distanceTo(c) <= reach && loose(level, p) && level.getBlockState(p.above()).isAir()) all.add(p);
				}
		all.sort((x, y) -> Double.compare(Vec3.atCenterOf(x).distanceTo(c), Vec3.atCenterOf(y).distanceTo(c)));
		for (BlockPos p : all) if (toTear.size() < WildSettings.wellBlocks) toTear.add(p);
	}

	private boolean loose(ServerLevel level, BlockPos p) {
		BlockState st = level.getBlockState(p);
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || !st.isCollisionShapeFullBlock(level, p)) return false;
		float h = st.getDestroySpeed(level, p);
		Entity o = getOwner();
		return h >= 0 && h <= WildSettings.wellHardness && (!(o instanceof Player pl) || level.mayInteract(pl, p));
	}

	private boolean pulls(Entity e) {
		if (e == this || e == getOwner() || !e.isAlive() && !(e instanceof LivingEntity l && Corpses.is(l)) || e.isSpectator()) return false;
		if (e instanceof Player p && p.isCreative() && p.getAbilities().flying) return false;
		return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof FallingBlockEntity;
	}

	/** One tick of pull: tears a few blocks, and steers everything onto its place on the turning ball. */
	private void pull(ServerLevel level, int age) {
		Vec3 c = center();
		RandomSource r = level.getRandom();
		// Tear the blocks over the first second.
		int want = Math.max(1, (int) Math.ceil(toTear.size() / 20.0));
		for (int i = 0; i < want && torn < toTear.size(); i++) {
			BlockPos p = toTear.get(torn++);
			if (!loose(level, p)) continue;
			FallingBlockEntity f = FallingBlockEntity.fall(level, p, level.getBlockState(p));
			f.disableDrop();
			f.setNoGravity(true);
			f.setDeltaMovement(0, 0.25, 0);
			f.needsSync = true;
			held.add(f);
		}
		double reach = WildSettings.wellReach;
		for (Entity e : level.getEntities(this, new AABB(c, c).inflate(reach), this::pulls)) {
			if (e.position().distanceTo(c) > reach && !held.contains(e)) continue;
			if (held.add(e) && e instanceof LivingEntity le) {
				WildFx.tumble(le, new Vec3(r.nextGaussian(), 1.5, r.nextGaussian()), 14, pullTicks() - age + 10);
			}
		}
		held.removeIf(e -> e.isRemoved());
		int i = 0, n = Math.max(1, held.size());
		double ball = WildSettings.wellBall;
		float spin = (float) Math.toRadians(SPIN) * Math.min(1, (age + 4) / 30f);
		for (Entity e : held) {
			// Each one's place on the ball: spread over it (golden angle), turning round the vertical.
			double y = 1 - 2 * (i + 0.5) / n;
			double rad = Math.sqrt(Math.max(0, 1 - y * y));
			double ang = i * 2.39996 + age * spin;
			Vec3 place = c.add(Math.cos(ang) * rad * ball, y * ball * 0.8 - e.getBbHeight() * 0.5, Math.sin(ang) * rad * ball);
			Vec3 to = place.subtract(e.position());
			double d = to.length();
			double k = e instanceof LivingEntity le ? Mth.clamp(Math.sqrt(80 / Math.max(5, MobTraits.weight(le))), 0.35, 1.6) : 1.2;
			double sp = Math.min(1.3 * k, 0.12 + d * 0.28);
			Wild.push(e, d < 1e-3 ? Vec3.ZERO : to.scale(sp / d));
			e.resetFallDistance();
			if (e instanceof LivingEntity le && le.isAlive() && age % 20 == 10 && d < 1.2) {
				le.setInvulnerableTime(0);
				le.hurtServer(level, level.damageSources().magic(), 1f);
			}
			i++;
		}
		if (age % 2 == 0) {
			for (int k = 0; k < 6; k++) {
				double a = r.nextDouble() * Math.PI * 2, b = r.nextDouble() * reach * 0.8 + 1;
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x + Math.cos(a) * b, c.y + (r.nextDouble() - 0.5) * 2, c.z + Math.sin(a) * b, 1, 0, 0, 0, 0.02);
			}
			level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 2, 0.15, 0.15, 0.15, 0.01);
		}
		if (age % 20 == 0) level.playSound(null, c.x, c.y, c.z, WildSounds.WELL_HUM, SoundSource.PLAYERS, 1.6f, 0.8f + age / (float) pullTicks() * 0.5f);
		if (age % 10 == 0) WildFx.near(level, WildFx.WELL_PULL, 12, c, reach * 1.5, (float) age / pullTicks());
	}

	/** The fling: everything out from the middle at once. */
	private void burst(ServerLevel level) {
		Vec3 c = center();
		RandomSource r = level.getRandom();
		int n = 0;
		for (Entity e : held) {
			if (e.isRemoved()) continue;
			Vec3 out = e.getBoundingBox().getCenter().subtract(c);
			out = out.lengthSqr() < 1e-3 ? new Vec3(r.nextGaussian(), 0.3, r.nextGaussian()).normalize() : out.normalize();
			double k = e instanceof LivingEntity le ? Mth.clamp(Math.sqrt(80 / Math.max(5, MobTraits.weight(le))), 0.35, 1.8) : 1;
			Vec3 v = out.scale(WildSettings.wellFling * k).add(0, 0.35, 0);
			if (e instanceof FallingBlockEntity f) {
				f.setNoGravity(false);
				v = out.scale(WildSettings.wellFling * 0.7).add(0, 0.4 + r.nextDouble() * 0.3, 0);
			}
			if (e instanceof LivingEntity le) {
				if (le.isAlive()) {
					le.setInvulnerableTime(0);
					le.hurtServer(level, level.damageSources().explosion(this, getOwner()), (float) WildSettings.wellDamage);
				}
				WildFx.tumble(le, out.cross(new Vec3(0, 1, 0)), 30, 26);
				if (Corpses.is(le)) Corpses.thrown(le, out, 25, false);
			}
			Wild.push(e, v);
			n++;
		}
		flung = n;
		held.clear();
		level.playSound(null, c.x, c.y, c.z, WildSounds.WELL_BURST, SoundSource.PLAYERS, 2.4f, 1f);
		level.sendParticles(ParticleTypes.SONIC_BOOM, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 60, 0.4, 0.4, 0.4, 1.2);
		WildFx.near(level, WildFx.WELL_BURST, 20, c, WildSettings.wellReach * 3, 1);
		if (getOwner() instanceof ServerPlayer sp) WhatsNew.done(sp, "wild.well_burst");
	}

	@Override
	public void remove(RemovalReason why) {
		// Whatever it still held falls as it is.
		for (Entity e : held) if (e instanceof FallingBlockEntity f) f.setNoGravity(false);
		super.remove(why);
	}
}
